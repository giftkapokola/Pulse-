package com.pulse.music

import android.content.ContentUris
import android.content.Intent
import android.content.SharedPreferences
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Plays music in the background. The notification, lock-screen controls and Bluetooth/headset buttons come from the media session.
 * It also keeps the queue and position (restored on the next start), the sleep timer and the equalizer, so they keep working
 * when the screen is off or the app is closed.
 */
class PlaybackService : MediaSessionService() {

    companion object {
        const val CMD_SLEEP = "pulse.sleep"
        const val CMD_EQ_ON = "pulse.eq.on"
        const val CMD_EQ_BAND = "pulse.eq.band"
        const val CMD_EQ_PRESET = "pulse.eq.preset"
    }

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())

    private var sleepEnd = 0L
    private var eq: Equalizer? = null
    private var eqOn = false
    private var errorStreak = 0

    private val sleepRun = Runnable {
        sleepEnd = 0L
        player.pause()
        publish()
    }
    private val ioThread = Executors.newSingleThreadExecutor()
    private var queueDirty = false
    private val queueRun = Runnable { saveQueueNow() }
    private val saveRun = object : Runnable {
        override fun run() {
            saveState()
            handler.postDelayed(this, 5000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences("pulse_state", MODE_PRIVATE)
        eqOn = prefs.getBoolean("eq_on", false)

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                handler.removeCallbacks(saveRun)
                saveState()
                if (isPlaying) {
                    errorStreak = 0
                    handler.postDelayed(saveRun, 5000L)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                saveState()
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                scheduleQueueSave()
                saveState()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                saveState()
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                saveState()
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                setupEq(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                // A file that cannot be played (deleted or damaged): skip to the next one, but never loop forever.
                errorStreak++
                if (errorStreak <= 5 && player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                } else {
                    errorStreak = 0
                    player.pause()
                }
            }
        })

        restoreQueue()
        setupEq(player.audioSessionId)

        mediaSession = MediaSession.Builder(this, player).setCallback(SessionCallback()).build()
        publish()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiped away while paused: stop. While playing: keep playing.
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (queueDirty) writeQueue(snapshotQueue()) // flush a pending change before the player goes away
        ioThread.shutdown()
        saveState()
        eq?.release()
        eq = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    // ---- session callback -------------------------------------------------------------------------

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(CMD_SLEEP, Bundle.EMPTY))
                .add(SessionCommand(CMD_EQ_ON, Bundle.EMPTY))
                .add(SessionCommand(CMD_EQ_BAND, Bundle.EMPTY))
                .add(SessionCommand(CMD_EQ_PRESET, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(cmds)
                .build()
        }

        // Controllers send items without a file address; build it from the song id.
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            val out = ArrayList<MediaItem>()
            for (m in mediaItems) {
                val id = m.mediaId.toLongOrNull()
                if (id != null) {
                    out.add(m.buildUpon().setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)).build())
                } else if (m.localConfiguration != null) {
                    out.add(m)
                }
            }
            return Futures.immediateFuture(out)
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CMD_SLEEP -> {
                    val minutes = args.getInt("minutes", 0)
                    handler.removeCallbacks(sleepRun)
                    if (minutes > 0) {
                        sleepEnd = System.currentTimeMillis() + minutes * 60_000L
                        handler.postDelayed(sleepRun, minutes * 60_000L)
                    } else {
                        sleepEnd = 0L
                    }
                    publish()
                }
                CMD_EQ_ON -> {
                    eqOn = args.getBoolean("on", false)
                    prefs.edit().putBoolean("eq_on", eqOn).apply()
                    try { eq?.enabled = eqOn } catch (t: Throwable) { /* ignore */ }
                    publish()
                }
                CMD_EQ_BAND -> {
                    val band = args.getInt("band", -1)
                    val level = args.getInt("level", 0)
                    val e = eq
                    if (e != null && band >= 0 && band < e.numberOfBands) {
                        try { e.setBandLevel(band.toShort(), level.toShort()) } catch (t: Throwable) { /* ignore */ }
                        saveEqLevels()
                        publish()
                    }
                }
                CMD_EQ_PRESET -> {
                    val preset = args.getInt("preset", -1)
                    val e = eq
                    if (e != null && preset >= 0 && preset < e.numberOfPresets) {
                        try { e.usePreset(preset.toShort()) } catch (t: Throwable) { /* ignore */ }
                        saveEqLevels()
                        publish()
                    }
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    // ---- equalizer --------------------------------------------------------------------------------

    private fun setupEq(sessionId: Int) {
        try { eq?.release() } catch (t: Throwable) { /* ignore */ }
        eq = null
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) return
        try {
            val e = Equalizer(0, sessionId)
            val saved = prefs.getString("eq_levels", null)
            if (saved != null) {
                val parts = saved.split(",")
                if (parts.size == e.numberOfBands.toInt()) {
                    for (i in parts.indices) {
                        val v = parts[i].toIntOrNull() ?: continue
                        e.setBandLevel(i.toShort(), v.toShort())
                    }
                }
            }
            e.enabled = eqOn
            eq = e
        } catch (t: Throwable) {
            eq = null // not supported on this device
        }
        publish()
    }

    private fun saveEqLevels() {
        val e = eq ?: return
        val sb = StringBuilder()
        for (i in 0 until e.numberOfBands.toInt()) {
            if (i > 0) sb.append(',')
            sb.append(e.getBandLevel(i.toShort()).toInt())
        }
        prefs.edit().putString("eq_levels", sb.toString()).apply()
    }

    /** Sleep timer and equalizer state, shown by the app through the session extras. */
    private fun publish() {
        val b = Bundle()
        b.putLong("sleep_end", sleepEnd)
        b.putBoolean("eq_on", eqOn)
        val e = eq
        if (e != null) {
            try {
                val n = e.numberOfBands.toInt()
                val range = e.bandLevelRange
                b.putInt("eq_bands", n)
                b.putInt("eq_min", range[0].toInt())
                b.putInt("eq_max", range[1].toInt())
                b.putIntArray("eq_freqs", IntArray(n) { e.getCenterFreq(it.toShort()) / 1000 })
                b.putIntArray("eq_levels", IntArray(n) { e.getBandLevel(it.toShort()).toInt() })
                b.putStringArray("eq_presets", Array(e.numberOfPresets.toInt()) { e.getPresetName(it.toShort()) })
            } catch (t: Throwable) {
                // leave the equalizer out
            }
        }
        mediaSession?.setSessionExtras(b)
    }

    // ---- queue and position kept on the phone ---------------------------------------------------------

    private fun saveState() {
        if (player.mediaItemCount == 0) return
        prefs.edit()
            .putInt("index", player.currentMediaItemIndex)
            .putLong("pos", player.currentPosition)
            .putBoolean("shuffle", player.shuffleModeEnabled)
            .putInt("repeat", player.repeatMode)
            .apply()
    }

    /** Queue changes come in bursts (adding a whole list): wait a moment, then save once. */
    private fun scheduleQueueSave() {
        queueDirty = true
        handler.removeCallbacks(queueRun)
        handler.postDelayed(queueRun, 1500L)
    }

    private class QueueEntry(val id: String, val title: String, val artist: String, val album: String, val art: String)

    /** Cheap copy of the queue, taken on the main thread (the player may only be read there). */
    private fun snapshotQueue(): List<QueueEntry> = (0 until player.mediaItemCount).map { i ->
        val m = player.getMediaItemAt(i)
        QueueEntry(
            m.mediaId,
            m.mediaMetadata.title?.toString() ?: "",
            m.mediaMetadata.artist?.toString() ?: "",
            m.mediaMetadata.albumTitle?.toString() ?: "",
            m.mediaMetadata.artworkUri?.toString() ?: ""
        )
    }

    private fun saveQueueNow() {
        queueDirty = false
        val snap = snapshotQueue()
        try { ioThread.execute { writeQueue(snap) } } catch (t: Throwable) { writeQueue(snap) }
    }

    /** Building the text and writing it can be slow for a big queue, so this runs off the main thread. */
    private fun writeQueue(snap: List<QueueEntry>) {
        if (snap.isEmpty()) {
            prefs.edit().remove("queue").apply()
            return
        }
        val arr = JSONArray()
        for (e in snap) {
            val o = JSONObject()
            o.put("id", e.id)
            o.put("title", e.title)
            o.put("artist", e.artist)
            o.put("album", e.album)
            o.put("art", e.art)
            arr.put(o)
        }
        prefs.edit().putString("queue", arr.toString()).apply()
    }

    private fun restoreQueue() {
        val raw = prefs.getString("queue", null) ?: return
        try {
            val arr = JSONArray(raw)
            val items = ArrayList<MediaItem>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.getString("id").toLongOrNull() ?: continue
                val art = o.optString("art", "")
                val md = MediaMetadata.Builder()
                    .setTitle(o.optString("title", ""))
                    .setArtist(o.optString("artist", ""))
                    .setAlbumTitle(o.optString("album", ""))
                    .setIsPlayable(true)
                if (art.isNotEmpty()) md.setArtworkUri(Uri.parse(art))
                items.add(
                    MediaItem.Builder()
                        .setMediaId(id.toString())
                        .setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id))
                        .setMediaMetadata(md.build())
                        .build()
                )
            }
            if (items.isEmpty()) return
            val index = prefs.getInt("index", 0).coerceIn(0, items.size - 1)
            player.setMediaItems(items, index, prefs.getLong("pos", 0L))
            player.shuffleModeEnabled = prefs.getBoolean("shuffle", false)
            player.repeatMode = prefs.getInt("repeat", Player.REPEAT_MODE_OFF)
            player.prepare() // ready, but it does not start by itself
        } catch (t: Throwable) {
            // a damaged saved queue is ignored
        }
    }
}
