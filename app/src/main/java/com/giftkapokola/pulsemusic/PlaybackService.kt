package com.giftkapokola.pulsemusic

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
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
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.SettableFuture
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
class PlaybackService : MediaLibraryService() {

    companion object {
        const val CMD_SLEEP = "pulse.sleep"
        const val CMD_EQ_ON = "pulse.eq.on"
        const val CMD_EQ_BAND = "pulse.eq.band"
        const val CMD_EQ_PRESET = "pulse.eq.preset"
        const val CMD_FX = "pulse.fx"
        const val CMD_PRO = "pulse.pro"
        const val CMD_SPEED = "pulse.speed"
        const val CMD_PITCH = "pulse.pitch"
        const val CMD_DEV = "pulse.dev"
        const val CMD_KEEP_PITCH = "pulse.keep_pitch"
        const val CMD_AB = "pulse.ab"
        const val CMD_FAV = "pulse.fav"
        const val CMD_REPEAT = "pulse.repeat"
    }

    private var mediaSession: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer
    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())

    private var sleepEnd = 0L
    private var sleepAfterSong = false
    private var eq: Equalizer? = null
    private var eqOn = false
    private var errorStreak = 0
    private var retryId: String? = null
    private var retryCount = 0
    @Volatile private var pressureUntil = 0L

    // sound effects and playback settings
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    private var loud: LoudnessEnhancer? = null
    private var reverb: PresetReverb? = null
    private var dyn: DynamicsProcessing? = null
    // Pro EQ: 10 bands (gain in dB), a preamp, and automatic headroom so boosts never clip
    private var proOn = false
    private var proAuto = true
    // pitch in semitones (-6..6) and whether a speed change keeps the pitch (the default) or moves it, like a record
    private var pitchSt = 0
    private var keepPitch = true
    private var proPre = 0f
    private val proGains = FloatArray(ProEq.BANDS)
    private var dynHasEq = false
    // gains currently sent to the effect, so changes can glide instead of jump (no clicks or zipper noise)
    private var sentSub = FloatArray(ProEq.SUB)
    private var sentInput = 0f
    private val rampHandler = Handler(Looper.getMainLooper())
    private var ramp: Runnable? = null
    private var fxSession = 0
    private lateinit var audioAttrs: AudioAttributes
    private fun fx(key: String, def: Int = 0) = prefs.getInt("fx_$key", def)

    private lateinit var crossfader: Crossfader

    // ---- A-B loop: repeats the part of the song between two points --------------------------------
    private var abA = -1L
    private var abB = -1L
    private var abItem: String? = null
    private val abRun = object : Runnable {
        override fun run() {
            if (abA >= 0 && abB > abA) {
                if (player.isPlaying && player.currentPosition >= abB) player.seekTo(abA)
                handler.postDelayed(this, 60L)
            }
        }
    }

    private fun setAb(a: Long, b: Long) {
        handler.removeCallbacks(abRun)
        abA = a
        abB = b
        abItem = if (a >= 0 || b >= 0) player.currentMediaItem?.mediaId else null
        if (abA >= 0 && abB > abA) handler.post(abRun)
        publish()
    }

    // ---- auto pause / resume rules (headphones and Bluetooth) --------------------------------------
    private var devReady = false
    private var pausedByDisconnectAt = 0L
    private val devCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            scheduleOutputCheck()
        }

        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            scheduleOutputCheck()
            if (!devReady) return // Android also reports the devices that were already connected
            var bt = false
            var any = false
            for (d in addedDevices) {
                val t = d.type
                if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) { bt = true; any = true }
                else if (t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_USB_HEADSET) any = true
                else if (Build.VERSION.SDK_INT >= 31 && t == AudioDeviceInfo.TYPE_BLE_HEADSET) { bt = true; any = true }
            }
            if (!any) return
            try {
                val now = System.currentTimeMillis()
                val windowMs = fx("resume_win", 10).coerceIn(1, 60) * 60_000L
                val canPlay = !player.isPlaying && player.mediaItemCount > 0
                if (canPlay && fx("resume_dev") == 1 && pausedByDisconnectAt > 0 && now - pausedByDisconnectAt <= windowMs) {
                    pausedByDisconnectAt = 0L
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                    player.play()
                    return
                }
                if (canPlay && bt && fx("start_bt") == 1) {
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                    player.play()
                }
            } catch (t: Throwable) {
                // Android may not allow starting from the background on this phone: ignore
            }
        }
    }

    // ---- sound profile per output (speaker, wired headphones, Bluetooth) ---------------------------
    private var lastOutput = ""
    private val outputRun = Runnable { checkOutput() }

    /** Android needs a moment to settle its routing after a device appears or goes away. */
    private fun scheduleOutputCheck() {
        handler.removeCallbacks(outputRun)
        handler.postDelayed(outputRun, 700L)
    }

    private fun outputKind(d: AudioDeviceInfo): String? = when (d.type) {
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET -> "wired"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_HEARING_AID -> "bluetooth"
        else -> if (Build.VERSION.SDK_INT >= 31 && d.type == AudioDeviceInfo.TYPE_BLE_HEADSET) "bluetooth" else null
    }

    /** Where music goes now: "speaker", "wired" or "bluetooth". */
    private fun currentOutput(): String {
        return try {
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            val kinds = HashSet<String>()
            if (Build.VERSION.SDK_INT >= 33) {
                // Android tells us the exact device it would use for music
                val attrs = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build()
                for (d in am.getAudioDevicesForAttributes(attrs)) outputKind(d)?.let { kinds.add(it) }
            } else {
                for (d in am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) outputKind(d)?.let { kinds.add(it) }
            }
            when {
                "wired" in kinds -> "wired"
                "bluetooth" in kinds -> "bluetooth"
                else -> "speaker"
            }
        } catch (t: Throwable) { "speaker" }
    }

    private fun checkOutput() {
        val cur = currentOutput()
        if (cur == lastOutput) return
        lastOutput = cur
        if (fx("dev_eq") == 1) applyProfile(cur)
        publish()
    }

    private fun profiles(): org.json.JSONObject =
        try { org.json.JSONObject(prefs.getString("dev_profiles", "{}") ?: "{}") } catch (t: Throwable) { org.json.JSONObject() }

    private fun savedProfileKeys(): String {
        val keys = profiles().keys()
        val out = ArrayList<String>()
        while (keys.hasNext()) out.add(keys.next())
        return out.sorted().joinToString(",")
    }

    /** Keeps the equalizers and effects as they are now, for this output. */
    private fun saveProfile(cat: String) {
        saveEqLevels()
        val o = org.json.JSONObject()
        o.put("eq_on", eqOn)
        o.put("eq_levels", prefs.getString("eq_levels", "") ?: "")
        o.put("pro_on", proOn)
        o.put("pro_gains", proGains.joinToString(","))
        o.put("pro_pre", proPre.toDouble())
        o.put("pro_auto", proAuto)
        for (k in listOf("bass", "virt", "loud", "reverb")) o.put(k, fx(k))
        val all = profiles()
        all.put(cat, o)
        prefs.edit().putString("dev_profiles", all.toString()).apply()
    }

    private fun deleteProfile(cat: String) {
        val all = profiles()
        all.remove(cat)
        prefs.edit().putString("dev_profiles", all.toString()).apply()
    }

    /** Loads the saved sound for an output. An output with no saved profile keeps the current sound. */
    private fun applyProfile(cat: String) {
        val o = profiles().optJSONObject(cat) ?: return
        try {
            eqOn = o.optBoolean("eq_on", false)
            proOn = o.optBoolean("pro_on", false)
            if (eqOn && proOn) eqOn = false // the two equalizers must not stack
            proPre = o.optDouble("pro_pre", 0.0).toFloat().coerceIn(ProEq.MIN_PRE, ProEq.MAX_PRE)
            proAuto = o.optBoolean("pro_auto", true)
            o.optString("pro_gains", "").split(",").let { parts ->
                if (parts.size == ProEq.BANDS) parts.forEachIndexed { i, v -> proGains[i] = (v.toFloatOrNull() ?: 0f).coerceIn(-ProEq.MAX_DB, ProEq.MAX_DB) }
            }
            val levels = o.optString("eq_levels", "")
            val ed = prefs.edit()
                .putBoolean("eq_on", eqOn)
                .putBoolean("pro_on", proOn)
            if (levels.isNotEmpty()) ed.putString("eq_levels", levels)
            for (k in listOf("bass", "virt", "loud", "reverb")) ed.putInt("fx_$k", o.optInt(k, 0))
            ed.apply()
            saveProState()
            eq?.let { e ->
                if (levels.isNotEmpty()) {
                    val parts = levels.split(",")
                    if (parts.size == e.numberOfBands.toInt()) parts.forEachIndexed { i, v ->
                        v.toIntOrNull()?.let { try { e.setBandLevel(i.toShort(), it.toShort()) } catch (t: Throwable) { } }
                    }
                }
                try { e.enabled = eqOn && !proOn } catch (t: Throwable) { }
            }
            applyFx() // bass, surround, loudness and reverb, then the Pro EQ
        } catch (t: Throwable) {
            // a profile that cannot be read must never affect playback
        }
        publish()
    }

    // ---- lock screen / notification buttons (favorite and repeat) -----------------------------------
    private var idKeys: Map<Long, String> = emptyMap()
    private var idKeysAt = 0L
    private val favListener = SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k == "favs") refreshLayout() }
    private lateinit var favPrefs: SharedPreferences

    // Lock-screen lyric metadata. Android owns the lock-screen UI; we publish the current
    // timed line as media-session subtitle/description so supported system players can show it.
    private var activeLyricLines: List<LrcLine> = emptyList()
    private var activeLyricOffset = 0L
    private var activeLyricText = ""
    private var lyricSongId: String? = null
    private val lockLyricsRun = object : Runnable {
        override fun run() {
            updateLockScreenLyric()
            if (::player.isInitialized && player.isPlaying && fx("lock_lyrics", 0) == 1) {
                handler.postDelayed(this, 700L)
            }
        }
    }

    /** Finds the stable song key for a media id (reads the library once, off the main thread). */
    private fun withKey(id: Long, then: (String?) -> Unit) {
        if (System.currentTimeMillis() - idKeysAt < 60_000L) idKeys[id]?.let { then(it); return }
        try {
            ioThread.execute {
                val m = try { SongFixStore(this).applyAll(Library.load(this)).associate { it.id to it.key } } catch (t: Throwable) { emptyMap() }
                handler.post { idKeys = m; idKeysAt = System.currentTimeMillis(); then(m[id]) }
            }
        } catch (t: Throwable) {
            then(null)
        }
    }

    private fun layout(fav: Boolean): ImmutableList<CommandButton> {
        if (fx("lock_btn", 1) != 1) return ImmutableList.of()
        val favBtn = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setDisplayName(if (fav) "Remove from favorites" else "Add to favorites")
            .setCustomIconResId(if (fav) R.drawable.ic_fav_on else R.drawable.ic_fav_off)
            .setSessionCommand(SessionCommand(CMD_FAV, Bundle.EMPTY))
            .build()
        val repBtn = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setDisplayName("Repeat")
            .setCustomIconResId(
                when (player.repeatMode) {
                    Player.REPEAT_MODE_ONE -> R.drawable.ic_repeat_one
                    Player.REPEAT_MODE_ALL -> R.drawable.ic_repeat_on
                    else -> R.drawable.ic_repeat_off
                }
            )
            .setSessionCommand(SessionCommand(CMD_REPEAT, Bundle.EMPTY))
            .build()
        return ImmutableList.of(favBtn, repBtn)
    }

    private fun refreshLayout() {
        val s = mediaSession ?: return
        if (fx("lock_btn", 1) != 1) { s.setCustomLayout(ImmutableList.of()); return }
        val id = player.currentMediaItem?.mediaId?.toLongOrNull()
        if (id == null) { s.setCustomLayout(layout(false)); return }
        withKey(id) { key ->
            val fav = key != null && key in FavStore(this).loadFavs()
            mediaSession?.setCustomLayout(layout(fav))
        }
    }

    private val sleepRun = Runnable {
        sleepEnd = 0L
        player.pause()
        publish()
    }
    private val ioThread = Executors.newSingleThreadExecutor()
    private val vocalReducer = VocalReducer()
    // lowers the level before Android's effects so the basic equalizer and bass boost cannot clip
    private val gainProc = GainProcessor()
    // volume normalization: each song is measured once (and remembered), then moved toward -16 LUFS
    private var normGainDb = 0f
    private val scanning = HashSet<String>()
    private val scanThread = Executors.newSingleThreadExecutor(java.util.concurrent.ThreadFactory { r ->
        Thread {
            try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) } catch (t: Throwable) { }
            r.run()
        }.apply { name = "pulse-loudness" }
    })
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
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider(this).apply {
                setSmallIcon(R.drawable.ic_stat_pulse)
            }
        )
        NewSongNotifier.startWatching(this)
        prefs = getSharedPreferences("pulse_state", MODE_PRIVATE)
        favPrefs = getSharedPreferences("pulse_favs", MODE_PRIVATE)
        favPrefs.registerOnSharedPreferenceChangeListener(favListener)
        eqOn = prefs.getBoolean("eq_on", false)
        proOn = prefs.getBoolean("pro_on", false)
        proAuto = prefs.getBoolean("pro_auto", true)
        pitchSt = prefs.getInt("pitch_st", 0).coerceIn(-6, 6)
        keepPitch = prefs.getBoolean("keep_pitch", true)
        proPre = prefs.getFloat("pro_pre", 0f)
        prefs.getString("pro_gains", null)?.split(",")?.let { parts ->
            if (parts.size == ProEq.BANDS) parts.forEachIndexed { i, v -> proGains[i] = v.toFloatOrNull() ?: 0f }
        }

        audioAttrs = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
        // Float output keeps every song in the same PCM format, so the audio track is not rebuilt between songs (no gap).
        // Same audio output as before, plus the karaoke vocal reducer in the processing chain.
        val renderers = object : androidx.media3.exoplayer.DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean
            ): androidx.media3.exoplayer.audio.AudioSink =
                androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setAudioProcessors(arrayOf<androidx.media3.common.audio.AudioProcessor>(gainProc, vocalReducer))
                    .build()
        }
            .setEnableAudioFloatOutput(true)
        vocalReducer.strength = fx("vocal") / 100f
        // Google Drive songs are streamed over https; the sign-in token is added only for Google's API address.
        val httpFactory = androidx.media3.datasource.DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        val baseFactory = androidx.media3.datasource.DefaultDataSource.Factory(this, httpFactory)
        val dataFactory = androidx.media3.datasource.ResolvingDataSource.Factory(baseFactory) { spec ->
            if (spec.uri.host == "www.googleapis.com") {
                val t = DriveAuth.blocking(applicationContext)
                if (t != null) spec.withAdditionalHeaders(mapOf("Authorization" to "Bearer $t")) else spec
            } else spec
        }
        player = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataFactory))
            .setAudioAttributes(audioAttrs, fx("focus") == 0)
            .setHandleAudioBecomingNoisy(fx("noisy", 1) == 1)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.setSkipSilenceEnabled(fx("skip") == 1)
        applyPlayback()
        crossfader = Crossfader(
            this, player, handler, dataFactory, audioAttrs,
            { if (underMemoryPressure()) 0 else fx("xfade") },
            { sleepAfterSong || abA >= 0 || abB >= 0 },
            tailEffects = { id -> buildTailEffects(id) },
            tailRenderers = {
                // the fading-out song gets the same level stage (and the vocal reducer when it is on)
                val g = GainProcessor().also { it.setGain(totalPreGainDb()); it.jumpToTarget() }
                val procs: Array<androidx.media3.common.audio.AudioProcessor> =
                    if (fx("vocal") <= 0) arrayOf(g)
                    else arrayOf(g, VocalReducer().also { it.strength = fx("vocal") / 100f })
                object : androidx.media3.exoplayer.DefaultRenderersFactory(applicationContext) {
                    override fun buildAudioSink(
                        context: android.content.Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean
                    ): androidx.media3.exoplayer.audio.AudioSink =
                        androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                            .setEnableFloatOutput(enableFloatOutput)
                            .setAudioProcessors(procs)
                            .build()
                }.setEnableAudioFloatOutput(true)
            }
        )
        if (fx("xfade") > 0) crossfader.start()

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateWidget()
                handler.removeCallbacks(lockLyricsRun)
                if (isPlaying && fx("lock_lyrics", 0) == 1) handler.post(lockLyricsRun)
                handler.removeCallbacks(saveRun)
                saveState()
                if (isPlaying) {
                    errorStreak = 0
                    handler.postDelayed(saveRun, 5000L)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // remember that the phone paused because the headphones went away (for the resume rule)
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) pausedByDisconnectAt = System.currentTimeMillis()
                else if (playWhenReady) pausedByDisconnectAt = 0L
                // "end of current song" sleep timer: the player paused itself at the end of the song
                if (sleepAfterSong && !playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    sleepAfterSong = false
                    player.setPauseAtEndOfMediaItems(false)
                    publish()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                retryId = null // a new song starts with a clean slate
                updateWakeMode()
                updateWidget()
                loadLockScreenLyrics(mediaItem?.mediaId)
                saveState()
                // a new song ends the A-B loop (repeat-one keeps it)
                if ((abA >= 0 || abB >= 0) && mediaItem?.mediaId != abItem) setAb(-1L, -1L)
                refreshLayout()
                updateNorm(300)
                prefetchNorm()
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
                refreshLayout()
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                setupEq(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                // A busy phone or a weak connection causes short errors. Try the same song again, from where it stopped,
                // before giving up on it.
                val id = player.currentMediaItem?.mediaId
                if (isTransient(error)) {
                    if (id != retryId) { retryId = id; retryCount = 0 }
                    if (retryCount < 3) {
                        retryCount++
                        handler.postDelayed({
                            if (player.currentMediaItem?.mediaId == id && player.playbackState == Player.STATE_IDLE) player.prepare()
                        }, 1500L * retryCount)
                        return
                    }
                }
                retryId = null
                retryCount = 0
                // A file that cannot be played (deleted or damaged): skip to the next one, but never loop forever.
                errorStreak++
                if (errorStreak <= 5 && player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                } else {
                    errorStreak = 0
                    player.pause()
                    showNote("Playback stopped: Pulse could not play several songs in a row.")
                }
            }
        })

        restoreQueue()
        updateWakeMode()
        setupEq(player.audioSessionId)
        updateNorm(40)
        prefetchNorm()

        // tapping the notification (or the lock-screen player) opens the app
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        mediaSession = MediaLibrarySession.Builder(this, player, SessionCallback()).setSessionActivity(openApp).build()
        loadLockScreenLyrics(player.currentMediaItem?.mediaId)
        publish()
        updateWidget()
        refreshLayout()

        // auto pause / resume rules listen for headphones and Bluetooth being connected
        try {
            (getSystemService(AUDIO_SERVICE) as AudioManager).registerAudioDeviceCallback(devCallback, handler)
            handler.post { devReady = true; checkOutput() }
        } catch (t: Throwable) { /* rules just do nothing */ }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    /** Resolve the cached, on-device LRC for the current song without blocking playback. */
    private fun loadLockScreenLyrics(mediaId: String?) {
        handler.removeCallbacks(lockLyricsRun)
        activeLyricLines = emptyList()
        activeLyricOffset = 0L
        activeLyricText = ""
        lyricSongId = mediaId
        if (fx("lock_lyrics", 0) != 1 || mediaId.isNullOrBlank()) {
            publishLockScreenLyric("")
            return
        }
        val id = mediaId.toLongOrNull()
        if (id == null) {
            publishLockScreenLyric("")
            return
        }
        withKey(id) { key ->
            if (key.isNullOrBlank() || lyricSongId != mediaId || fx("lock_lyrics", 0) != 1) {
                publishLockScreenLyric("")
                return@withKey
            }
            try {
                ioThread.execute {
                    val result = LyricsStore(this).load(key)
                    val lines = result?.synced.orEmpty()
                    val offset = LyricsPrefs.offset(this, key)
                    handler.post {
                        if (lyricSongId != mediaId || fx("lock_lyrics", 0) != 1) return@post
                        activeLyricLines = lines
                        activeLyricOffset = offset
                        updateLockScreenLyric()
                        if (player.isPlaying) {
                            handler.removeCallbacks(lockLyricsRun)
                            handler.post(lockLyricsRun)
                        }
                    }
                }
            } catch (_: Throwable) { }
        }
    }

    /** Find the active timed line using the same LRC timestamps and per-song offset as the lyrics screen. */
    private fun updateLockScreenLyric() {
        if (fx("lock_lyrics", 0) != 1 || activeLyricLines.isEmpty()) {
            if (activeLyricText.isNotEmpty()) {
                activeLyricText = ""
                publishLockScreenLyric("")
            }
            return
        }
        val position = player.currentPosition - activeLyricOffset
        val line = activeLyricLines.lastOrNull { it.timeMs <= position }?.text.orEmpty()
        if (line != activeLyricText) {
            activeLyricText = line
            publishLockScreenLyric(line)
        }
    }

    /** Publish lyrics through standard media metadata; Android decides how much the lock screen displays. */
    private fun publishLockScreenLyric(line: String) {
        if (!::player.isInitialized || player.mediaItemCount == 0) return
        val index = player.currentMediaItemIndex
        if (index !in 0 until player.mediaItemCount) return
        val current = player.getMediaItemAt(index)
        val base = current.mediaMetadata
        val metadata = base.buildUpon()
            .setSubtitle(line.takeIf { it.isNotBlank() })
            .setDescription(line.takeIf { it.isNotBlank() })
            .build()
        player.replaceMediaItem(index, current.buildUpon().setMediaMetadata(metadata).build())
    }

    private fun updateWidget() {
        val md = player.mediaMetadata
        PulseWidget.save(this, md.title?.toString() ?: "", md.artist?.toString() ?: "", player.isPlaying)
    }

    /** Errors that usually pass: a connection that dropped, or the audio output or decoder being busy. */
    private fun isTransient(e: PlaybackException): Boolean = when (e.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_UNSPECIFIED -> true
        else -> false
    }

    private fun showNote(text: String) {
        handler.post {
            try { android.widget.Toast.makeText(applicationContext, text, android.widget.Toast.LENGTH_LONG).show() } catch (t: Throwable) { }
        }
    }

    /** Songs streamed from Google Drive also need the Wi-Fi radio kept awake. Local files only need the CPU. */
    private fun updateWakeMode() {
        val streamed = (player.currentMediaItem?.localConfiguration?.uri?.scheme ?: "").startsWith("http")
        player.setWakeMode(if (streamed) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL)
    }

    private fun underMemoryPressure() = android.os.SystemClock.elapsedRealtime() < pressureUntil

    /**
     * Android calls this when the phone is running short of memory. Crossfade needs a second player, so it is switched
     * off for ten minutes: music keeps playing, and the memory it used goes back to the phone.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        val low = level in android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW until android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        if (!low) return
        pressureUntil = android.os.SystemClock.elapsedRealtime() + 10 * 60 * 1000L
        handler.post {
            try {
                crossfader.stop()
                if (fx("xfade") > 0) crossfader.start()
            } catch (t: Throwable) { }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiped away while paused: stop. While playing: keep playing.
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        try { (getSystemService(AUDIO_SERVICE) as AudioManager).unregisterAudioDeviceCallback(devCallback) } catch (t: Throwable) { }
        try { favPrefs.unregisterOnSharedPreferenceChangeListener(favListener) } catch (t: Throwable) { }
        try { crossfader.stop() } catch (t: Throwable) { }
        handler.removeCallbacksAndMessages(null)
        if (queueDirty) writeQueue(snapshotQueue()) // flush a pending change before the player goes away
        ioThread.shutdown()
        saveState()
        eq?.release()
        eq = null
        releaseFx()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    // ---- session callback -------------------------------------------------------------------------

    private inner class SessionCallback : MediaLibrarySession.Callback {

        // ---- browse tree for Android Auto: Songs, Albums, Artists ----------------------------------

        private fun folder(id: String, title: String) = MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()
            ).build()

        private var songCache: List<Song> = emptyList()

        private fun loadSongs(): List<Song> {
            val raw = Library.load(this@PlaybackService)
            songCache = SongFixStore(this@PlaybackService).applyAll(raw)
            return songCache
        }

        private fun children(parent: String): List<MediaItem> {
            if (parent == "root") return listOf(folder("songs", "Songs"), folder("albums", "Albums"), folder("artists", "Artists"))
            val all = if (parent == "songs") loadSongs() else if (songCache.isEmpty()) loadSongs() else songCache
            return when {
                parent == "songs" -> all.map { it.toMediaItem() }
                parent == "albums" -> Library.albums(all).map { folder("album:" + it.id, it.name) }
                parent == "artists" -> Library.artists(all).map { folder("artist:" + it.name, it.name) }
                parent.startsWith("album:") -> {
                    val id = parent.removePrefix("album:").toLongOrNull()
                    all.filter { it.albumId == id }.sortedBy { it.track }.map { it.toMediaItem() }
                }
                parent.startsWith("artist:") -> {
                    val name = parent.removePrefix("artist:")
                    all.filter { it.artist == name }.sortedBy { it.title.lowercase() }.map { it.toMediaItem() }
                }
                else -> emptyList()
            }
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: MediaLibraryService.LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(folder("root", "Pulse Music"), params))

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
            page: Int, pageSize: Int, params: MediaLibraryService.LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val f = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            val work = Runnable {
                try {
                    val from = (page.toLong() * pageSize.toLong()).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    val list = children(parentId).drop(from).take(pageSize.coerceAtLeast(1))
                    f.set(LibraryResult.ofItemList(ImmutableList.copyOf(list), params))
                } catch (t: Throwable) {
                    f.set(LibraryResult.ofError(LibraryResult.RESULT_ERROR_UNKNOWN))
                }
            }
            try { ioThread.execute(work) } catch (t: Throwable) { work.run() }
            return f
        }

        override fun onGetItem(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            if (mediaId == "root") return Futures.immediateFuture(LibraryResult.ofItem(folder("root", "Pulse Music"), null))
            val id = mediaId.toLongOrNull()
            val s = songCache.firstOrNull { it.id == id }
            return Futures.immediateFuture(
                if (s != null) LibraryResult.ofItem(s.toMediaItem(), null)
                else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
            )
        }

        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(CMD_SLEEP, Bundle.EMPTY))
                .add(SessionCommand(CMD_EQ_ON, Bundle.EMPTY))
                .add(SessionCommand(CMD_EQ_BAND, Bundle.EMPTY))
                .add(SessionCommand(CMD_EQ_PRESET, Bundle.EMPTY))
                .add(SessionCommand(CMD_FX, Bundle.EMPTY))
                .add(SessionCommand(CMD_PRO, Bundle.EMPTY))
                .add(SessionCommand(CMD_SPEED, Bundle.EMPTY))
                .add(SessionCommand(CMD_PITCH, Bundle.EMPTY))
                .add(SessionCommand(CMD_DEV, Bundle.EMPTY))
                .add(SessionCommand(CMD_KEEP_PITCH, Bundle.EMPTY))
                .add(SessionCommand(CMD_AB, Bundle.EMPTY))
                .add(SessionCommand(CMD_FAV, Bundle.EMPTY))
                .add(SessionCommand(CMD_REPEAT, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(cmds)
                .setCustomLayout(layout(false))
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
                    sleepAfterSong = minutes < 0 // -1 = stop when the current song ends
                    player.setPauseAtEndOfMediaItems(sleepAfterSong)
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
                    // the two equalizers must not stack: switching the basic one on switches Pro off
                    if (eqOn && proOn) { proOn = false; prefs.edit().putBoolean("pro_on", false).apply(); applyNorm() }
                    try { eq?.enabled = eqOn && !proOn } catch (t: Throwable) { /* ignore */ }
                    publish()
                }
                CMD_PRO -> handlePro(args)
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
                CMD_SPEED -> {
                    val sp = args.getFloat("speed", 1f).coerceIn(0.5f, 2f)
                    prefs.edit().putFloat("speed", sp).apply()
                    applyPlayback()
                    publish()
                }
                CMD_DEV -> {
                    val cat = args.getString("cat") ?: lastOutput.ifEmpty { "speaker" }
                    when (args.getString("op")) {
                        "save" -> saveProfile(cat)
                        "delete" -> deleteProfile(cat)
                    }
                    publish()
                }
                CMD_PITCH -> {
                    pitchSt = args.getInt("st", 0).coerceIn(-6, 6)
                    prefs.edit().putInt("pitch_st", pitchSt).apply()
                    applyPlayback()
                    publish()
                }
                CMD_KEEP_PITCH -> {
                    keepPitch = args.getBoolean("keep", true)
                    prefs.edit().putBoolean("keep_pitch", keepPitch).apply()
                    applyPlayback()
                    publish()
                }
                CMD_FX -> setFx(args.getString("key") ?: "", args.getInt("value", 0))
                CMD_AB -> setAb(args.getLong("a", -1L), args.getLong("b", -1L))
                CMD_REPEAT -> player.repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                CMD_FAV -> {
                    val id = player.currentMediaItem?.mediaId?.toLongOrNull()
                    if (id != null) withKey(id) { key ->
                        if (key != null) {
                            val fs = FavStore(this@PlaybackService)
                            val cur = fs.loadFavs()
                            fs.saveFavs(if (key in cur) cur - key else cur + key) // the listener refreshes the heart
                        }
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
        fxSession = sessionId
        FxSession.id = if (sessionId == C.AUDIO_SESSION_ID_UNSET) 0 else sessionId
        setupFx()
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
            e.enabled = eqOn && !proOn
            eq = e
        } catch (t: Throwable) {
            eq = null // not supported on this device
        }
        publish()
    }

    // ---- sound effects (bass, surround, loudness, reverb, normalization) ---------------------------

    private fun releaseFx() {
        try { bass?.release() } catch (t: Throwable) { }
        try { virt?.release() } catch (t: Throwable) { }
        try { loud?.release() } catch (t: Throwable) { }
        try { reverb?.release() } catch (t: Throwable) { }
        try { dyn?.release() } catch (t: Throwable) { }
        bass = null; virt = null; loud = null; reverb = null; dyn = null
    }

    private fun setupFx() {
        releaseFx()
        val id = fxSession
        if (id == C.AUDIO_SESSION_ID_UNSET || id == 0) return
        try { bass = BassBoost(0, id) } catch (t: Throwable) { bass = null }
        try { virt = Virtualizer(0, id) } catch (t: Throwable) { virt = null }
        try { loud = LoudnessEnhancer(id) } catch (t: Throwable) { loud = null }
        try { reverb = PresetReverb(0, id) } catch (t: Throwable) { reverb = null }
        applyFx()
    }

    private fun applyFx() {
        try { bass?.let { it.setStrength(fx("bass").toShort()); it.enabled = fx("bass") > 0 } } catch (t: Throwable) { }
        try { virt?.let { it.setStrength(fx("virt").toShort()); it.enabled = fx("virt") > 0 } } catch (t: Throwable) { }
        try { loud?.let { it.setTargetGain(fx("loud")); it.enabled = fx("loud") > 0 } } catch (t: Throwable) { }
        try { reverb?.let { it.preset = fx("reverb").toShort(); it.enabled = fx("reverb") > 0 } } catch (t: Throwable) { }
        applyNorm()
    }

    /** Volume normalization and the Pro EQ share one DynamicsProcessing effect (a session can only run one cleanly). */
    private fun applyNorm() {
        try { dyn?.release() } catch (t: Throwable) { }
        dyn = null
        dynHasEq = false
        val normOn = fx("norm") != 0
        if ((!normOn && !proOn) || Build.VERSION.SDK_INT < 28) { publish(); return }
        val id = fxSession
        if (id == C.AUDIO_SESSION_ID_UNSET || id == 0) return
        try {
            val withEq = proOn
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION, 2,
                withEq, if (withEq) ProEq.SUB else 0, false, 0, false, 0, true
            ).build()
            val d = DynamicsProcessing(0, id, cfg)
            ramp?.let { rampHandler.removeCallbacks(it) }
            val sub = ProEq.expand(proGains)
            if (withEq) for (i in 0 until ProEq.SUB) {
                d.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, ProEq.SUB_EDGES[i], sub[i]))
            }
            sentSub = sub
            sentInput = totalInputGainDb()
            d.setInputGainAllChannelsTo(sentInput)
            // a safety limiter just below full scale: it only acts on peaks, so clear music is left alone
            d.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 120f, 20f, -1.5f, 0f))
            d.enabled = true
            dyn = d
            dynHasEq = withEq
        } catch (t: Throwable) {
            dyn = null
        }
        publish()
    }

    /** Glides the effect from what it plays now to the current settings in a few short steps (about 100 ms). */
    private fun glide() {
        val d = dyn ?: return
        if (!proOn || !dynHasEq) return
        ramp?.let { rampHandler.removeCallbacks(it) }
        val fromSub = sentSub.copyOf()
        val fromIn = sentInput
        val toSub = ProEq.expand(proGains)
        val toIn = totalInputGainDb()
        val steps = 6
        var n = 0
        val r = object : Runnable {
            override fun run() {
                n++
                val f = n / steps.toFloat()
                val sub = FloatArray(ProEq.SUB) { fromSub[it] + (toSub[it] - fromSub[it]) * f }
                val inp = fromIn + (toIn - fromIn) * f
                try {
                    for (i in 0 until ProEq.SUB) d.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, ProEq.SUB_EDGES[i], sub[i]))
                    d.setInputGainAllChannelsTo(inp)
                    sentSub = sub
                    sentInput = inp
                } catch (t: Throwable) { applyNorm(); return }
                if (n < steps) rampHandler.postDelayed(this, 16L)
            }
        }
        ramp = r
        r.run()
    }

    /** How far the overall level is pulled down so the biggest boost cannot clip (dB, 0 or negative). */
    private fun headroomDb(): Float = if (proOn && proAuto) -(proGains.maxOrNull() ?: 0f).coerceAtLeast(0f) else 0f

    /**
     * How far the song is lowered before Android's basic effects (equalizer, bass boost) so their boosts cannot clip
     * (dB, 0 or negative). The Pro EQ keeps its own headroom, so this is 0 while it is on. The bass part is an estimate:
     * phones differ in how much a full bass boost adds. The loudness boost is not compensated on purpose: it exists to be louder.
     */
    private fun legacyHeadroomDb(): Float {
        if (proOn) return 0f
        var boost = 0f
        if (eqOn) {
            prefs.getString("eq_levels", null)?.split(",")?.forEach { v ->
                val mb = v.toIntOrNull() ?: return@forEach
                boost = maxOf(boost, mb / 100f)
            }
        }
        boost += fx("bass") / 1000f * 6f
        return -boost.coerceIn(0f, 12f)
    }

    private fun totalInputGainDb(): Float = if (proOn) proPre + headroomDb() else 0f

    // ---- volume normalization ---------------------------------------------------------------------

    /** Everything the front-of-chain level stage does: headroom for the basic effects, plus this song's normalization. */
    private fun totalPreGainDb(): Float = legacyHeadroomDb() + normGainDb

    private fun itemUri(item: MediaItem?): Uri? =
        item?.localConfiguration?.uri?.takeIf { it.scheme == "content" || it.scheme == "file" }

    /** Sets the normalization for the song playing now: from its saved measurement, or (first time) measures it in the background. */
    private fun updateNorm(glideMs: Int) {
        val item = player.currentMediaItem
        val id = item?.mediaId
        var g = 0f
        if (fx("norm") != 0 && id != null) {
            if (LoudnessCache.known(this, id)) g = LoudnessCache.get(this, id)?.let { loudnessGainDb(it) } ?: 0f
            else scanLoudness(item)
        }
        if (g != normGainDb) {
            normGainDb = g
            gainProc.setGain(totalPreGainDb(), glideMs)
            publish()
        }
    }

    /** Measures the next song ahead of time so it starts at the right level. */
    private fun prefetchNorm() {
        if (fx("norm") == 0) return
        val i = player.nextMediaItemIndex
        if (i != C.INDEX_UNSET && i < player.mediaItemCount) scanLoudness(player.getMediaItemAt(i))
    }

    private fun scanLoudness(item: MediaItem?) {
        val id = item?.mediaId ?: return
        val uri = itemUri(item) ?: return
        if (LoudnessCache.known(this, id) || !scanning.add(id)) return
        scanThread.execute {
            val l = try { LoudnessScanner.measure(applicationContext, uri) } catch (t: Throwable) { null }
            LoudnessCache.put(applicationContext, id, l)
            handler.post {
                scanning.remove(id)
                // a late result eases in over 1.5 s instead of jumping in the middle of the song
                if (fx("norm") != 0 && player.currentMediaItem?.mediaId == id) updateNorm(1500)
            }
        }
    }

    private fun handlePro(args: Bundle) {
        when (args.getString("op")) {
            "on" -> {
                proOn = args.getBoolean("on", false)
                prefs.edit().putBoolean("pro_on", proOn).apply()
                if (proOn) { // switch the basic equalizer off so the two do not stack
                    eqOn = false
                    prefs.edit().putBoolean("eq_on", false).apply()
                    try { eq?.enabled = false } catch (t: Throwable) { }
                }
                applyNorm()
            }
            "band" -> {
                val b = args.getInt("band", -1)
                if (b in 0 until ProEq.BANDS) {
                    proGains[b] = args.getFloat("gain", 0f).coerceIn(-ProEq.MAX_DB, ProEq.MAX_DB)
                    saveProState()
                    if (proOn && dyn != null && dynHasEq) glide() else if (proOn) applyNorm()
                    publish()
                }
            }
            "all" -> {
                val g = args.getFloatArray("gains")
                if (g != null && g.size == ProEq.BANDS) {
                    for (i in 0 until ProEq.BANDS) proGains[i] = g[i].coerceIn(-ProEq.MAX_DB, ProEq.MAX_DB)
                    proPre = args.getFloat("pre", proPre).coerceIn(ProEq.MIN_PRE, ProEq.MAX_PRE)
                    saveProState()
                    if (proOn && dyn != null && dynHasEq) { glide(); publish() } else applyNorm()
                }
            }
            "pre" -> {
                proPre = args.getFloat("pre", 0f).coerceIn(ProEq.MIN_PRE, ProEq.MAX_PRE)
                saveProState()
                if (dyn != null && dynHasEq) glide() else try { dyn?.setInputGainAllChannelsTo(totalInputGainDb()) } catch (t: Throwable) { }
                publish()
            }
            "auto" -> {
                proAuto = args.getBoolean("on", true)
                saveProState()
                if (dyn != null && dynHasEq) glide() else try { dyn?.setInputGainAllChannelsTo(totalInputGainDb()) } catch (t: Throwable) { }
                publish()
            }
        }
    }

    private fun saveProState() {
        prefs.edit()
            .putString("pro_gains", proGains.joinToString(","))
            .putFloat("pro_pre", proPre)
            .putBoolean("pro_auto", proAuto)
            .apply()
    }

    private fun setFx(key: String, value: Int) {
        if (key.isEmpty()) return
        prefs.edit().putInt("fx_$key", value).apply()
        when (key) {
            "focus" -> player.setAudioAttributes(audioAttrs, value == 0)
            "noisy" -> player.setHandleAudioBecomingNoisy(value == 1)
            "skip" -> player.setSkipSilenceEnabled(value == 1)
            "vocal" -> vocalReducer.strength = value.coerceIn(0, 100) / 100f
            "xfade" -> {
                // crossfade and gapless are opposites: a fade always dips the volume at the song change
                prefs.edit().putInt("fx_gapless", if (value > 0) 0 else 1).apply()
                if (value > 0) crossfader.start() else crossfader.stop()
            }
            "gapless" -> if (value == 1) {
                prefs.edit().putInt("fx_xfade", 0).apply()
                crossfader.stop()
            } else if (fx("xfade") == 0) {
                prefs.edit().putInt("fx_xfade", 3).apply()
                crossfader.start()
            }
            "lock_btn" -> refreshLayout()
            "lock_lyrics" -> {
                handler.removeCallbacks(lockLyricsRun)
                activeLyricText = ""
                if (value == 1) {
                    loadLockScreenLyrics(player.currentMediaItem?.mediaId)
                    if (player.isPlaying) handler.post(lockLyricsRun)
                } else publishLockScreenLyric("")
            }
            "norm" -> { applyNorm(); updateNorm(400); prefetchNorm() }
            else -> applyFx()
        }
        publish()
    }

    /**
     * The same sound effects as the main player, on the crossfade tail player's audio session. Without them
     * the song that is fading out would suddenly play louder (no normalization, no limiter, no EQ).
     */
    private fun buildTailEffects(id: Int): List<android.media.audiofx.AudioEffect> {
        val list = ArrayList<android.media.audiofx.AudioEffect>()
        if (id == C.AUDIO_SESSION_ID_UNSET || id == 0) return list
        try { if (fx("bass") > 0) { val e = BassBoost(0, id); e.setStrength(fx("bass").toShort()); e.enabled = true; list.add(e) } } catch (t: Throwable) { }
        try { if (fx("virt") > 0) { val e = Virtualizer(0, id); e.setStrength(fx("virt").toShort()); e.enabled = true; list.add(e) } } catch (t: Throwable) { }
        try { if (fx("loud") > 0) { val e = LoudnessEnhancer(id); e.setTargetGain(fx("loud")); e.enabled = true; list.add(e) } } catch (t: Throwable) { }
        try { if (fx("reverb") > 0) { val e = PresetReverb(0, id); e.preset = fx("reverb").toShort(); e.enabled = true; list.add(e) } } catch (t: Throwable) { }
        try {
            if (eqOn && !proOn) {
                val e = Equalizer(0, id)
                val parts = prefs.getString("eq_levels", null)?.split(",")
                if (parts != null && parts.size == e.numberOfBands.toInt()) {
                    for (i in parts.indices) { val v = parts[i].toIntOrNull() ?: continue; e.setBandLevel(i.toShort(), v.toShort()) }
                }
                e.enabled = true
                list.add(e)
            }
        } catch (t: Throwable) { }
        try {
            if (Build.VERSION.SDK_INT >= 28 && (fx("norm") != 0 || proOn)) {
                val withEq = proOn
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION, 2,
                    withEq, if (withEq) ProEq.SUB else 0, false, 0, false, 0, true
                ).build()
                val d = DynamicsProcessing(0, id, cfg)
                if (withEq) {
                    val sub = ProEq.expand(proGains)
                    for (i in 0 until ProEq.SUB) d.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, ProEq.SUB_EDGES[i], sub[i]))
                }
                d.setInputGainAllChannelsTo(totalInputGainDb())
                d.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 120f, 20f, -1.5f, 0f))
                d.enabled = true
                list.add(d)
            }
        } catch (t: Throwable) { }
        return list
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

    /** Speed and pitch together. The player stretches time on its own, so by default only the speed changes. */
    private fun applyPlayback() {
        val sp = prefs.getFloat("speed", 1f).coerceIn(0.5f, 2f)
        val semis = Math.pow(2.0, pitchSt / 12.0).toFloat()
        val pitch = semis * (if (keepPitch) 1f else sp)
        player.playbackParameters = androidx.media3.common.PlaybackParameters(sp, pitch)
    }

    /** Sleep timer and equalizer state, shown by the app through the session extras. */
    private fun publish() {
        gainProc.setGain(totalPreGainDb())
        val b = Bundle()
        b.putFloat("fx_headroom", legacyHeadroomDb())
        b.putLong("sleep_end", sleepEnd)
        b.putBoolean("sleep_song", sleepAfterSong)
        b.putFloat("speed", player.playbackParameters.speed)
        b.putString("dev_current", lastOutput.ifEmpty { "speaker" })
        b.putString("dev_saved", savedProfileKeys())
        b.putInt("pitch_st", pitchSt)
        b.putBoolean("keep_pitch", keepPitch)
        b.putBoolean("eq_on", eqOn)
        b.putBoolean("pro_on", proOn)
        b.putBoolean("pro_ok", Build.VERSION.SDK_INT >= 28)
        b.putBoolean("pro_auto", proAuto)
        b.putFloat("pro_pre", proPre)
        b.putFloat("pro_headroom", headroomDb())
        b.putFloatArray("pro_gains", proGains.copyOf())
        for (k in listOf("xfade", "bass", "virt", "loud", "reverb", "norm", "focus", "skip", "vocal", "lock_lyrics", "dev_eq")) b.putInt("fx_$k", fx(k))
        b.putInt("fx_noisy", fx("noisy", 1))
        b.putInt("fx_gapless", fx("gapless", if (fx("xfade") > 0) 0 else 1))
        b.putInt("fx_lock_btn", fx("lock_btn", 1))
        b.putInt("fx_resume_dev", fx("resume_dev"))
        b.putInt("fx_start_bt", fx("start_bt"))
        b.putInt("fx_resume_win", fx("resume_win", 10))
        b.putLong("ab_a", abA)
        b.putLong("ab_b", abB)
        b.putBoolean("fx_bass_ok", bass != null)
        b.putBoolean("fx_virt_ok", virt != null)
        b.putBoolean("fx_loud_ok", loud != null)
        b.putBoolean("fx_reverb_ok", reverb != null)
        b.putBoolean("fx_norm_ok", Build.VERSION.SDK_INT >= 28)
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
