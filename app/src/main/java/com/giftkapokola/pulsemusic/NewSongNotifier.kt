package com.giftkapokola.pulsemusic

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Settings for the "new song added" notification, kept on the phone. */
object NewSongSettings {
    private const val SP = "pulse_new_songs"
    private fun sp(ctx: Context) = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)

    fun enabled(ctx: Context): Boolean = sp(ctx).getBoolean("on", false)
    fun setEnabled(ctx: Context, on: Boolean) { sp(ctx).edit().putBoolean("on", on).apply() }

    /** DATE_ADDED (seconds) of the newest song we have already seen; -1 = not set yet. */
    fun lastSeen(ctx: Context): Long = sp(ctx).getLong("last", -1L)
    fun setLastSeen(ctx: Context, v: Long) { sp(ctx).edit().putLong("last", v).apply() }

    /** For the Check now button: when the background job last ran and what it found. */
    fun lastRun(ctx: Context): Long = sp(ctx).getLong("run", 0L)
    fun lastStatus(ctx: Context): String = sp(ctx).getString("status", "") ?: ""
    fun setRun(ctx: Context, status: String) { sp(ctx).edit().putLong("run", System.currentTimeMillis()).putString("status", status).apply() }
}

/**
 * Tells you when a new song shows up on the phone (downloaded, copied over USB, received...).
 * Android wakes a small job whenever the music library changes, even when Pulse is closed.
 */
object NewSongNotifier {
    private const val CHANNEL = "new_songs"
    private const val JOB_ID = 7301
    private const val JOB_BACKUP_ID = 7302
    private const val NOTIF_ID = 4002

    /** True while Pulse is on screen: the list refreshes itself then, so no notification. */
    @Volatile var appVisible = false

    /** Call after turning the option on: songs that are already there must not be announced. */
    fun resetBaseline(ctx: Context) {
        NewSongSettings.setLastSeen(ctx, newestDateAdded(ctx))
    }

    private var observer: ContentObserver? = null
    private var watchThread: HandlerThread? = null

    /** Live watcher: reacts within seconds while Pulse's process is alive (playing, or recently used). */
    @Synchronized fun startWatching(ctx: Context) {
        val app = ctx.applicationContext
        if (!NewSongSettings.enabled(app) || !hasAudioPermission(app)) { stopWatching(app); return }
        if (observer != null) return
        try {
            val t = HandlerThread("pulse-new-songs").also { it.start() }
            val h = Handler(t.looper)
            val run = Runnable {
                try { NewSongSettings.setRun(app, "live: " + check(app)) } catch (e: Throwable) { }
            }
            val o = object : ContentObserver(h) {
                override fun onChange(selfChange: Boolean) {
                    h.removeCallbacks(run)
                    h.postDelayed(run, 4000)   // wait for a copy or download to settle
                }
            }
            app.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, o)
            watchThread = t
            observer = o
        } catch (e: Throwable) {
        }
    }

    @Synchronized fun stopWatching(ctx: Context) {
        try { observer?.let { ctx.applicationContext.contentResolver.unregisterContentObserver(it) } } catch (e: Throwable) { }
        observer = null
        try { watchThread?.quitSafely() } catch (e: Throwable) { }
        watchThread = null
    }

    /** Starts (or stops) watching the music library. Safe to call as often as you like. */
    fun schedule(ctx: Context) {
        try {
            val app = ctx.applicationContext
            val js = app.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (!NewSongSettings.enabled(app) || !hasAudioPermission(app)) {
                stopWatching(app)
                js.cancel(JOB_ID)
                js.cancel(JOB_BACKUP_ID)
                return
            }
            startWatching(app)
            if (NewSongSettings.lastSeen(app) < 0) resetBaseline(app)
            val job = JobInfo.Builder(JOB_ID, ComponentName(app, NewSongJobService::class.java))
                .addTriggerContentUri(
                    JobInfo.TriggerContentUri(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS
                    )
                )
                .setTriggerContentUpdateDelay(4000)   // wait for a copy to settle
                .setTriggerContentMaxDelay(20000)
                .build()
            js.schedule(job)

            // Backup: some phones are slow to deliver library-change triggers, so also look every ~15 minutes.
            if (js.getPendingJob(JOB_BACKUP_ID) == null) {
                val backup = JobInfo.Builder(JOB_BACKUP_ID, ComponentName(app, NewSongJobService::class.java))
                    .setPeriodic(15 * 60 * 1000L)
                    .setPersisted(true)
                    .build()
                js.schedule(backup)
            }
        } catch (t: Throwable) {
        }
    }

    /** Newest DATE_ADDED, 0 for an empty library, -1 if it could not be read (no permission): then we try again later. */
    private fun newestDateAdded(ctx: Context): Long {
        if (!hasAudioPermission(ctx)) return -1L
        return try {
            ctx.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media.DATE_ADDED),
                baseSelection(ctx), null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: -1L
        } catch (t: Throwable) {
            -1L
        }
    }

    private fun baseSelection(ctx: Context): String =
        "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ${MinDuration.get(ctx) * 1000L}"

    /** Looks for songs added since the last check and shows one notification for them. Returns what happened. */
    @Synchronized fun check(ctx: Context, ignoreVisible: Boolean = false): String {
        val app = ctx.applicationContext
        if (!NewSongSettings.enabled(app)) return "The option is off"
        if (!hasAudioPermission(app)) return "Pulse has no permission to read your music"
        val last = NewSongSettings.lastSeen(app)
        if (last < 0) { resetBaseline(app); return "Started watching, no new songs yet" }

        val titles = ArrayList<String>()
        var newest = last
        try {
            app.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.DATE_ADDED
                ),
                baseSelection(app) + " AND ${MediaStore.Audio.Media.DATE_ADDED} > $last",
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val title = (c.getString(0) ?: "").trim().ifEmpty { "Unknown title" }
                    val artist = (c.getString(1) ?: "").trim().let { if (it.isEmpty() || it == "<unknown>") "" else it }
                    titles.add(if (artist.isEmpty()) title else "$title \u2014 $artist")
                    newest = maxOf(newest, c.getLong(2))
                }
            }
        } catch (t: Throwable) {
            return "Could not read the music library"
        }
        if (titles.isEmpty()) return "No new songs found"
        NewSongSettings.setLastSeen(app, newest)
        if (appVisible && !ignoreVisible) return "Found ${titles.size} new, no notification because Pulse is open"
        return if (show(app, titles)) "Found ${titles.size} new, notification sent"
        else "Found ${titles.size} new, but notifications are blocked for Pulse"
    }

    /** For the Send test notification button. */
    fun showTest(ctx: Context): Boolean = show(ctx.applicationContext, listOf("Test song \u2014 Pulse"))

    private fun show(ctx: Context, titles: List<String>): Boolean {
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return false
        val channel = NotificationChannel(CHANNEL, ctx.getString(R.string.new_songs_channel), NotificationManager.IMPORTANCE_DEFAULT)
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val open = PendingIntent.getActivity(
            ctx, 11, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val single = titles.size == 1
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle(if (single) ctx.getString(R.string.new_song_added) else ctx.getString(R.string.new_songs_added, titles.size))
            .setContentText(if (single) titles[0] else titles.take(3).joinToString(", "))
            .setContentIntent(open)
            .setAutoCancel(true)
        if (!single) {
            val style = NotificationCompat.InboxStyle()
            titles.take(5).forEach { style.addLine(it) }
            if (titles.size > 5) style.setSummaryText("+" + (titles.size - 5))
            b.setStyle(style)
        }
        return try { nm.notify(NOTIF_ID, b.build()); true } catch (e: SecurityException) { false }
    }
}

/** Android starts this when the music library changes. It checks, then asks to be woken again. */
class NewSongJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread {
            try {
                NewSongSettings.setRun(app, NewSongNotifier.check(app))
            } catch (t: Throwable) {
            } finally {
                jobFinished(params, false)
                NewSongNotifier.schedule(app)
            }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
