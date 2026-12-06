package com.pulse.music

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

    /** Starts (or stops) watching the music library. Safe to call as often as you like. */
    fun schedule(ctx: Context) {
        try {
            val app = ctx.applicationContext
            val js = app.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (!NewSongSettings.enabled(app) || !hasAudioPermission(app)) {
                js.cancel(JOB_ID)
                js.cancel(JOB_BACKUP_ID)
                return
            }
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

    private fun newestDateAdded(ctx: Context): Long {
        return try {
            ctx.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media.DATE_ADDED),
                baseSelection(ctx), null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L
        } catch (t: Throwable) {
            0L
        }
    }

    private fun baseSelection(ctx: Context): String =
        "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ${MinDuration.get(ctx) * 1000L}"

    /** Looks for songs added since the last check and shows one notification for them. */
    fun check(ctx: Context) {
        val app = ctx.applicationContext
        if (!NewSongSettings.enabled(app) || !hasAudioPermission(app)) return
        val last = NewSongSettings.lastSeen(app)
        if (last < 0) { resetBaseline(app); return }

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
            return
        }
        if (titles.isEmpty()) return
        NewSongSettings.setLastSeen(app, newest)
        if (!appVisible) show(app, titles)
    }

    private fun show(ctx: Context, titles: List<String>) {
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        val channel = NotificationChannel(CHANNEL, ctx.getString(R.string.new_songs_channel), NotificationManager.IMPORTANCE_DEFAULT)
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val open = PendingIntent.getActivity(
            ctx, 11, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val single = titles.size == 1
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_note)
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
        try { nm.notify(NOTIF_ID, b.build()) } catch (e: SecurityException) { }
    }
}

/** Android starts this when the music library changes. It checks, then asks to be woken again. */
class NewSongJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread {
            try {
                NewSongNotifier.check(app)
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
