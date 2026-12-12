package com.giftkapokola.pulsemusic

import android.app.Application
import android.os.Build
import android.content.ComponentName
import android.content.SharedPreferences
import android.os.Bundle
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** How many times you really listened to each song (kept on the phone, by the song's stable key). */
class PlayStats(ctx: android.content.Context) {
    private val sp = ctx.getSharedPreferences("pulse_play_counts", android.content.Context.MODE_PRIVATE)

    fun load(): Map<String, Int> = try {
        val o = JSONObject(sp.getString("all", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getInt(it) }
    } catch (t: Throwable) { emptyMap() }

    fun save(m: Map<String, Int>) { sp.edit().putString("all", JSONObject(m as Map<*, *>).toString()).apply() }
}

/** Builds the command Bundle with the platform Bundle API (replaces the deprecated androidx bundleOf). */
private fun cmdBundle(vararg pairs: Pair<String, Any?>): Bundle {
    val b = Bundle()
    for ((k, v) in pairs) when (v) {
        is String -> b.putString(k, v)
        is Boolean -> b.putBoolean(k, v)
        is Int -> b.putInt(k, v)
        is Long -> b.putLong(k, v)
        is Float -> b.putFloat(k, v)
        is FloatArray -> b.putFloatArray(k, v)
        else -> throw IllegalArgumentException("Unsupported Bundle value for key $k")
    }
    return b
}

class PlayerVM(app: Application) : AndroidViewModel(app) {

    private val store = PlaylistStore(app)
    private val prefs = Prefs(app)
    private var byId: Map<Long, Song> = emptyMap()
    private var byKey: Map<String, Song> = emptyMap()

    // library
    var songs by mutableStateOf<List<Song>>(emptyList()); private set
    var albums by mutableStateOf<List<AlbumInfo>>(emptyList()); private set
    var artists by mutableStateOf<List<ArtistInfo>>(emptyList()); private set
    val folders: List<FolderInfo> get() = Library.folders(songs)
    var loading by mutableStateOf(false); private set
    /** Keys of songs that have lyrics saved (drives the "Lyric" badge in lists). */
    var lyricKeys by mutableStateOf<Set<String>>(emptySet()); private set
    fun markLyrics(key: String) { if (key !in lyricKeys) lyricKeys = lyricKeys + key }
    var loaded by mutableStateOf(false); private set

    /** Songs shorter than this many seconds are hidden (voice notes, ringtones, clips). */
    var minDurationSec by mutableStateOf(MinDuration.get(app)); private set
    fun chooseMinDuration(sec: Int) {
        minDurationSec = sec
        MinDuration.set(getApplication(), sec)
        viewModelScope.launch {
            while (loading) delay(100) // a scan is running: wait, then scan again with the new length
            refresh()
        }
    }

    private val playStats = PlayStats(app)
    /** Plays per song key; a play counts after 30 seconds of listening (or half of a short song). */
    var playCounts by mutableStateOf(playStats.load()); private set
    private fun countPlay(song: Song) {
        playCounts = playCounts + (song.key to ((playCounts[song.key] ?: 0) + 1))
        playStats.save(playCounts)
        ReplayLog.record(getApplication(), song)
        Scrobbler.onPlay(getApplication(), song)
    }
    var playlists by mutableStateOf(store.load()); private set

    // favorites and recently played (by song key)
    private val favStore = FavStore(app)
    var favorites by mutableStateOf(favStore.loadFavs()); private set
    var history by mutableStateOf(favStore.loadHistory()); private set

    // the lock-screen heart button changes favorites from the service: pick that up here
    private val favListener = SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
        if (k == "favs") favorites = favStore.loadFavs()
    }
    init { app.getSharedPreferences("pulse_favs", android.content.Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(favListener) }

    fun isFavorite(song: Song) = song.key in favorites

    fun toggleFavorite(song: Song) {
        favorites = if (song.key in favorites) favorites - song.key else favorites + song.key
        favStore.saveFavs(favorites)
    }

    fun toggleFavoriteCurrent() { currentSong()?.let { toggleFavorite(it) } }

    fun currentSong(): Song? = current?.mediaId?.toLongOrNull()?.let { byId[it] }

    private fun addHistory(song: Song) {
        history = (listOf(song.key) + history.filter { it != song.key }).take(60)
        favStore.saveHistory(history)
    }

    /** Listening time per day (key yyyy-MM-dd), for the weekly chart. */
    var dayMs by mutableStateOf(favStore.loadDays()); private set
    private fun todayKey(): String = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    /** Last 7 days, oldest first: (short weekday name, ms). */
    fun lastWeek(): List<Pair<String, Long>> {
        val cal = java.util.Calendar.getInstance()
        val keyFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val nameFmt = java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault())
        val out = ArrayList<Pair<String, Long>>()
        for (i in 6 downTo 0) {
            val c = cal.clone() as java.util.Calendar
            c.add(java.util.Calendar.DAY_OF_YEAR, -i)
            out.add(nameFmt.format(c.time) to (dayMs[keyFmt.format(c.time)] ?: 0L))
        }
        return out
    }

    // colour taken from the cover of the song that is playing (null = none yet)
    var coverColor by mutableStateOf<androidx.compose.ui.graphics.Color?>(null)
    var coverHeader by mutableStateOf(prefs.coverHeader); private set
    fun chooseCoverHeader(on: Boolean) { coverHeader = on; prefs.coverHeader = on }

    val favoriteSongs: List<Song> get() = songs.filter { it.key in favorites }
    val recentSongs: List<Song> get() = history.mapNotNull { byKey[it] }

    // player
    private var controller: MediaController? = null
    // (a file opened from another app before the player was ready is started once it connects)
    var current by mutableStateOf<MediaItem?>(null); private set
    var isPlaying by mutableStateOf(false); private set
    var shuffle by mutableStateOf(false); private set
    var repeat by mutableStateOf(Player.REPEAT_MODE_OFF); private set
    var queue by mutableStateOf<List<MediaItem>>(emptyList()); private set
    var queueIndex by mutableStateOf(0); private set
    var extras by mutableStateOf(Bundle.EMPTY); private set

    // look and stats (the Me screen)
    var style by mutableStateOf(initialStyle(app)); private set

    private fun initialStyle(app: Application): Int {
        ThemeStore.load(app)
        return resolveStyle()
    }

    /** The saved theme is found by name, so adding or removing themes never changes which one is picked. */
    private fun resolveStyle(): Int {
        val n = prefs.styleName
        val i = if (n.isEmpty()) -1 else HeaderStyles.indexOfFirst { it.name == n }
        return if (i >= 0) i else prefs.style.coerceIn(0, HeaderStyles.lastIndex)
    }

    fun downloadThemes(onDone: (Int?) -> Unit) {
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { ThemeStore.download(getApplication()) }
            if (n != null) { ThemeStore.load(getApplication()); style = resolveStyle() }
            onDone(n)
        }
    }

    fun createTheme(name: String, colors: List<androidx.compose.ui.graphics.Color>): Boolean {
        if (!ThemeStore.addDiy(getApplication(), name, colors)) return false
        chooseStyle(HeaderStyles.indexOfFirst { it.name == name.trim() }.coerceAtLeast(0))
        return true
    }

    fun deleteTheme(name: String) {
        ThemeStore.deleteDiy(getApplication(), name)
        style = resolveStyle()
    }
    var playedMs by mutableStateOf(prefs.playedMs); private set

    fun chooseStyle(i: Int) { style = i; prefs.style = i; prefs.styleName = HeaderStyles.getOrNull(i)?.name ?: "" }

    var hideNav by mutableStateOf(prefs.hideNav); private set
    fun chooseHideNav(on: Boolean) { hideNav = on; prefs.hideNav = on }
    var playerAutoHide by mutableStateOf(prefs.playerAutoHide); private set
    fun choosePlayerAutoHide(on: Boolean) { playerAutoHide = on; prefs.playerAutoHide = on }

    // "Open Now Playing when a song starts" (Settings > Playback Behaviour). Off by default, as before.
    var openNowPlaying by mutableStateOf(prefs.openNowPlaying); private set
    fun chooseOpenNowPlaying(on: Boolean) { openNowPlaying = on; prefs.openNowPlaying = on }
    /** Goes up each time the person starts a song while the setting is on; the screen opens Now Playing when it changes. */
    var nowPlayingRequest by mutableStateOf(0); private set
    private fun requestNowPlaying() { if (openNowPlaying) nowPlayingRequest++ }

    /** Re-reads the display settings from the phone after they were changed by a sync. */
    fun reloadSettings() {
        coverHeader = prefs.coverHeader
        hideNav = prefs.hideNav
        playerAutoHide = prefs.playerAutoHide
        openNowPlaying = prefs.openNowPlaying
        style = resolveStyle()
    }

    // equalizer presets the user saved (name + one level per band)
    var customPresets by mutableStateOf(loadCustomPresets()); private set

    private fun loadCustomPresets(): List<Pair<String, List<Int>>> = try {
        val arr = JSONArray(prefs.eqCustom)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val l = o.getJSONArray("levels")
            o.getString("name") to (0 until l.length()).map { l.getInt(it) }
        }
    } catch (t: Throwable) { emptyList() }

    private fun storeCustomPresets(list: List<Pair<String, List<Int>>>) {
        customPresets = list
        val arr = JSONArray()
        for ((n, lv) in list) {
            val o = JSONObject()
            o.put("name", n)
            o.put("levels", JSONArray(lv))
            arr.put(o)
        }
        prefs.eqCustom = arr.toString()
    }

    fun saveCustomPreset(name: String, levels: List<Int>) =
        storeCustomPresets(customPresets.filter { !it.first.equals(name, ignoreCase = true) } + (name to levels))

    fun deleteCustomPreset(name: String) = storeCustomPresets(customPresets.filter { it.first != name })

    // ---- Pro EQ (10-band, runs in the service) ----------------------------------------------------
    val proOn: Boolean get() = extras.getBoolean("pro_on", false)
    val proOk: Boolean get() = extras.getBoolean("pro_ok", false)
    val proGains: FloatArray get() = extras.getFloatArray("pro_gains") ?: FloatArray(ProEq.BANDS)
    val proPre: Float get() = extras.getFloat("pro_pre", 0f)
    val proAuto: Boolean get() = extras.getBoolean("pro_auto", true)
    val proHeadroom: Float get() = extras.getFloat("pro_headroom", 0f)
    fun setProOn(on: Boolean) = command(PlaybackService.CMD_PRO, cmdBundle("op" to "on", "on" to on))
    fun setProBand(band: Int, db: Float) = command(PlaybackService.CMD_PRO, cmdBundle("op" to "band", "band" to band, "gain" to db))
    fun setProAll(gains: FloatArray, pre: Float? = null) =
        command(PlaybackService.CMD_PRO, cmdBundle("op" to "all", "gains" to gains, "pre" to (pre ?: proPre)))
    fun setProPre(db: Float) = command(PlaybackService.CMD_PRO, cmdBundle("op" to "pre", "pre" to db))
    fun setProAuto(on: Boolean) = command(PlaybackService.CMD_PRO, cmdBundle("op" to "auto", "on" to on))

    var proPresets by mutableStateOf(loadProPresets()); private set

    private fun loadProPresets(): List<Pair<String, List<Float>>> = try {
        val arr = JSONArray(prefs.proEqCustom)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val l = o.getJSONArray("gains")
            o.getString("name") to (0 until l.length()).map { l.getDouble(it).toFloat() }
        }
    } catch (t: Throwable) { emptyList() }

    private fun storeProPresets(list: List<Pair<String, List<Float>>>) {
        proPresets = list
        val arr = JSONArray()
        for ((n, g) in list) {
            val o = JSONObject()
            o.put("name", n)
            o.put("gains", JSONArray(g.map { it.toDouble() }))
            arr.put(o)
        }
        prefs.proEqCustom = arr.toString()
    }

    fun saveProPreset(name: String, gains: List<Float>) =
        storeProPresets(proPresets.filter { !it.first.equals(name, ignoreCase = true) } + (name to gains))

    fun deleteProPreset(name: String) = storeProPresets(proPresets.filter { it.first != name })

    init {
        // count the time music is actually playing (saved every 10 seconds)
        viewModelScope.launch {
            var ticks = 0
            var lastId: String? = null
            var listened = 0L
            var counted = false
            while (true) {
                delay(1000)
                if (isPlaying) {
                    playedMs += 1000
                    dayMs = dayMs + (todayKey() to ((dayMs[todayKey()] ?: 0L) + 1000L))
                    if (++ticks % 10 == 0) { prefs.playedMs = playedMs; favStore.saveDays(dayMs) }
                    // count a play once per song, after you listened long enough
                    val id = current?.mediaId
                    if (id != lastId) { lastId = id; listened = 0L; counted = false }
                    listened += 1000
                    val song = id?.toLongOrNull()?.let { byId[it] }
                    if (!counted && song != null && listened >= (song.durationMs / 2).coerceIn(5000L, 30000L)) {
                        counted = true
                        countPlay(song)
                        addHistory(song)
                    }
                }
            }
        }
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token)
            .setListener(object : MediaController.Listener {
                override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                    this@PlayerVM.extras = extras
                }
            })
            .buildAsync()
        future.addListener({
            try {
                val c = future.get()
                controller = c
                c.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        sync(c, events.contains(Player.EVENT_TIMELINE_CHANGED))
                    }
                })
                sync(c, true)
                extras = c.sessionExtras
                pendingOpen?.let { playExternal(it) }
                tryShortcut()
            } catch (t: Throwable) {
                // the service could not be reached; the library still shows
            }
        }, ContextCompat.getMainExecutor(app))
    }

    private var lyricsPrefetchId: String? = null

    /** Starts looking up the lyrics of the playing song and the next two, without waiting for the player screen. */
    private fun prefetchLyrics(c: MediaController) {
        val app = getApplication<Application>()
        val ids = ArrayList<String>()
        val i = c.currentMediaItemIndex
        for (k in 0..2) {
            val idx = i + k
            if (idx >= 0 && idx < c.mediaItemCount) ids.add(c.getMediaItemAt(idx).mediaId)
        }
        if (ids.isEmpty()) return
        viewModelScope.launch {
            for (id in ids) {
                val s = id.toLongOrNull()?.let { byId[it] } ?: continue
                LyricsPrefetch.ensure(app, s) { key -> markLyrics(key) }
            }
        }
    }

    private fun sync(c: MediaController, rebuildQueue: Boolean) {
        current = c.currentMediaItem
        val nowId = c.currentMediaItem?.mediaId
        // only once per song, and only when the library already knows it (otherwise refresh() starts it)
        if (nowId != null && nowId != lyricsPrefetchId && nowId.toLongOrNull()?.let { byId.containsKey(it) } == true) {
            lyricsPrefetchId = nowId
            prefetchLyrics(c)
        }
        isPlaying = c.isPlaying
        shuffle = c.shuffleModeEnabled
        repeat = c.repeatMode
        queueIndex = c.currentMediaItemIndex
        if (rebuildQueue) queue = (0 until c.mediaItemCount).map { c.getMediaItemAt(it) }
    }

    override fun onCleared() {
        getApplication<Application>().getSharedPreferences("pulse_favs", android.content.Context.MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(favListener)
        prefs.playedMs = playedMs
        controller?.release()
        controller = null
        super.onCleared()
    }

    // ---- library ------------------------------------------------------------------------------

    private var refreshAgain = false

    fun refresh() {
        // A refresh asked for while one is running is not lost: it runs again right after.
        if (loading) { refreshAgain = true; return }
        loading = true
        viewModelScope.launch {
            try {
                val (raw, withLyrics) = withContext(Dispatchers.IO) {
                    val r = Library.load(getApplication())
                    r to LyricsStore(getApplication()).keysWithLyrics(SongFixStore(getApplication()).applyAll(r))
                }
                // Apply the fixes again here, on the main thread: a fix saved while the library was loading is not lost.
                val list = SongFixStore(getApplication()).applyAll(raw)
                lyricKeys = withLyrics
                byId = list.associateBy { it.id }
                byKey = list.associateBy { it.key }
                controller?.let { c -> if (lyricsPrefetchId == null) { lyricsPrefetchId = c.currentMediaItem?.mediaId; prefetchLyrics(c) } }
                migratePlaylistKeys()
                songs = list
                albums = Library.albums(list)
                artists = Library.artists(list)
                loaded = true
                tryShortcut()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                // a failed scan must never leave the app stuck on "loading"
            } finally {
                loading = false
            }
            if (loaded) {
                autoFixSongs()
                startLyricsDownload()
            }
            if (refreshAgain) { refreshAgain = false; refresh() }
        }
    }

    private var autoJob: Job? = null

    /** Looks up songs with missing info by itself, a few per second, and applies confident matches. */
    fun autoFixSongs() {
        if (autoJob?.isActive == true) return
        val app = getApplication<Application>()
        if (!AutoFix.enabled(app)) return
        autoJob = viewModelScope.launch {
            AutoFix.run(app, songs) { id, m, art ->
                val cur = byId[id] ?: return@run
                if (cur.fixKey.isNotEmpty()) return@run // you edited it meanwhile
                fixSong(cur, m.title, m.artist, m.album.ifEmpty { cur.album }, art)
            }
            // covers only: keeps the text as it is and fills in missing pictures
            AutoCovers.run(app, songs) { song, art ->
                val cur = byId[song.id] ?: return@run
                if (cur.artOverride.isNotEmpty()) return@run // you picked one meanwhile
                fixSong(cur, cur.title, cur.artist, cur.album, art)
            }
        }
    }

    private var lyricsAllJob: Job? = null

    /** Downloads the lyrics of every song in the background. Runs on its own, not behind Auto-fix. */
    fun startLyricsDownload() {
        if (lyricsAllJob?.isActive == true) return
        val app = getApplication<Application>()
        if (!AutoLyrics.enabled(app) || songs.isEmpty()) return
        lyricsAllJob = viewModelScope.launch {
            AutoLyrics.run(app, songs) { key -> markLyrics(key) }
        }
    }

    /** Saves a correction (kept in the app only) and updates every list right away. */
    fun fixSong(song: Song, title: String, artist: String, album: String, art: String = song.artOverride) {
        val orig = song.key
        SongFixStore(getApplication()).put(
            orig, title, artist, album, art,
            if (song.fixKey.isEmpty()) song.title else null,
            if (song.fixKey.isEmpty()) song.artist else null,
            if (song.fixKey.isEmpty()) song.album else null
        )
        val updated = song.copy(title = title, artist = artist, album = album, fixKey = orig, artOverride = art)
        songs = songs.map { if (it.id == updated.id) updated else it }
        byId = songs.associateBy { it.id }
        byKey = songs.associateBy { it.key }
        albums = Library.albums(songs)
        artists = Library.artists(songs)
        AutoLyrics.forget(getApplication(), orig) // new name: let auto-lyrics try this song again
        autoFixSongs()                           // does nothing if a run is already going
    }

    fun resetSongFix(song: Song) {
        SongFixStore(getApplication()).remove(song.key)
        CoverArt.delete(song.artOverride)
        refresh()
    }

    // ---- playback -----------------------------------------------------------------------------

    /** Starts [list] at [index]. [openPlayer] is false when the song only starts because the queue was empty ("Add to queue"). */
    fun play(list: List<Song>, index: Int, openPlayer: Boolean = true) {
        val c = controller ?: return
        if (list.isEmpty()) return
        c.setMediaItems(list.map { it.toMediaItem() }, index.coerceIn(0, list.size - 1), 0L)
        c.prepare()
        c.play()
        if (openPlayer) requestNowPlaying()
    }

    /** Plays ready-made items (Google Drive songs stream from their https address). */
    fun playItems(items: List<MediaItem>, index: Int) {
        val c = controller ?: return
        if (items.isEmpty()) return
        c.setMediaItems(items, index.coerceIn(0, items.size - 1), 0L)
        c.prepare()
        c.play()
        requestNowPlaying()
    }

    /** A song opened from another app ("Open with"): plays it now, using the library entry if the phone knows the file. */
    private var pendingOpen: android.net.Uri? = null
    fun playExternal(uri: android.net.Uri) {
        val c = controller
        if (c == null) { pendingOpen = uri; return }
        pendingOpen = null
        var title = ""; var artist = ""
        try {
            val r = android.media.MediaMetadataRetriever()
            try {
                r.setDataSource(getApplication<Application>(), uri)
                title = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE) ?: ""
                artist = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: ""
            } finally { try { r.release() } catch (t: Throwable) { } }
        } catch (t: Throwable) { }
        if (title.isEmpty()) title = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Audio"
        val item = MediaItem.Builder()
            .setMediaId(uri.toString())
            .setUri(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).setIsPlayable(true).build())
            .build()
        c.setMediaItems(listOf(item), 0, 0L)
        c.prepare()
        c.play()
        requestNowPlaying()
    }

    /** Deletes the selected songs from the phone. Android 11+ shows its own confirmation; older versions delete directly. */
    fun deleteRequest(songs: List<Song>): android.content.IntentSender? {
        if (Build.VERSION.SDK_INT >= 30) {
            return android.provider.MediaStore.createDeleteRequest(getApplication<Application>().contentResolver, songs.map { it.uri }).intentSender
        }
        var failed = 0
        for (s in songs) {
            try { if (getApplication<Application>().contentResolver.delete(s.uri, null, null) == 0) failed++ } catch (t: Throwable) { failed++ }
        }
        if (failed > 0) toast("Could not delete $failed song(s)")
        afterDelete()
        return null
    }
    /** Like [deleteRequest], but on Android 11+ the songs go to the phone's trash instead of being deleted for good. */
    fun trashRequest(songs: List<Song>): android.content.IntentSender? {
        if (Build.VERSION.SDK_INT >= 30) {
            return android.provider.MediaStore.createTrashRequest(getApplication<Application>().contentResolver, songs.map { it.uri }, true).intentSender
        }
        return deleteRequest(songs)
    }
    fun afterDelete() { SelectionHost.clear(); refresh() }

    // ---- selecting several songs ----------------------------------------------------------------
    fun selectedSongs(): List<Song> = songs.filter { it.id in SelectionHost.ids }
    fun playSelected() { val l = selectedSongs(); if (l.isNotEmpty()) play(l, 0); SelectionHost.clear() }
    fun queueSelected() {
        val l = selectedSongs(); val c = controller
        if (l.isEmpty() || c == null) return
        if (c.mediaItemCount == 0) play(l, 0, openPlayer = false) else { c.addMediaItems(l.map { it.toMediaItem() }); toast("Added ${l.size} to queue") }
        SelectionHost.clear()
    }

    fun shuffleAll(list: List<Song>) {
        val c = controller ?: return
        if (list.isEmpty()) return
        c.shuffleModeEnabled = true
        c.setMediaItems(list.map { it.toMediaItem() }, Random.nextInt(list.size), 0L)
        c.prepare()
        c.play()
        requestNowPlaying()
    }

    fun playNext(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) { play(listOf(song), 0, openPlayer = false); return }
        c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
        toast("Plays next")
    }

    fun addToQueue(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) { play(listOf(song), 0, openPlayer = false); return }
        c.addMediaItem(song.toMediaItem())
        toast("Added to queue")
    }

    // ---- app icon shortcuts ----------------------------------------------------------------------
    // A shortcut can arrive before the library has loaded or the player has connected, so it waits here.
    private var pendingShortcut: String? = null

    fun queueShortcut(action: String) { pendingShortcut = action; tryShortcut() }

    private fun tryShortcut() {
        val a = pendingShortcut ?: return
        val c = controller ?: return
        if (!loaded) return
        pendingShortcut = null
        when (a) {
            AppShortcuts.SHUFFLE_ALL -> shuffleAll(songs)
            AppShortcuts.SHUFFLE_FAVORITES -> {
                val f = favoriteSongs
                if (f.isEmpty()) toast("No favorites yet") else shuffleAll(f)
            }
            AppShortcuts.RESUME -> {
                if (c.mediaItemCount == 0) shuffleAll(songs)
                else if (!c.isPlaying) {
                    if (c.playbackState == Player.STATE_IDLE) c.prepare()
                    c.play()
                }
            }
        }
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() { controller?.seekToNextMediaItem() }
    fun previous() { controller?.seekToPrevious() }
    /** Always goes to the previous song (seekToPrevious would only restart the current one after 3 seconds). */
    fun previousSong() { controller?.let { if (it.hasPreviousMediaItem()) it.seekToPreviousMediaItem() else it.seekTo(0L) } }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }
    fun skipTo(index: Int) { controller?.seekTo(index, 0L) }
    fun removeFromQueue(index: Int) { controller?.removeMediaItem(index) }
    fun moveQueueItem(from: Int, to: Int) {
        val c = controller ?: return
        if (from == to || from !in 0 until c.mediaItemCount || to !in 0 until c.mediaItemCount) return
        c.moveMediaItem(from, to)
    }
    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun position(): Long = controller?.currentPosition ?: 0L

    fun duration(): Long {
        val d = controller?.duration ?: C.TIME_UNSET
        return if (d < 0) 0L else d
    }

    // ---- sleep timer and equalizer (handled by the service) ----------------------------------------

    private fun command(action: String, args: Bundle) {
        controller?.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), args)
    }

    // A-B loop (-1 = not set)
    val abA: Long get() = extras.getLong("ab_a", -1L)
    val abB: Long get() = extras.getLong("ab_b", -1L)
    fun setAb(a: Long, b: Long) = command(PlaybackService.CMD_AB, cmdBundle("a" to a, "b" to b))
    fun clearAb() = setAb(-1L, -1L)

    fun setSleep(minutes: Int) = command(PlaybackService.CMD_SLEEP, cmdBundle("minutes" to minutes))
    fun setSleepEndOfSong() = setSleep(-1)
    val speed: Float get() = extras.getFloat("speed", 1f)
    fun setSpeed(v: Float) = command(PlaybackService.CMD_SPEED, cmdBundle("speed" to v))
    val pitchSt: Int get() = extras.getInt("pitch_st", 0)
    val keepPitch: Boolean get() = extras.getBoolean("keep_pitch", true)
    /** The output music plays through now ("speaker", "wired" or "bluetooth") and the outputs with a saved sound profile. */
    val devCurrent: String get() = extras.getString("dev_current", "speaker") ?: "speaker"
    val devSaved: List<String> get() = (extras.getString("dev_saved", "") ?: "").split(",").filter { it.isNotEmpty() }
    fun saveDeviceProfile(cat: String) = command(PlaybackService.CMD_DEV, cmdBundle("op" to "save", "cat" to cat))
    fun deleteDeviceProfile(cat: String) = command(PlaybackService.CMD_DEV, cmdBundle("op" to "delete", "cat" to cat))
    fun setPitch(st: Int) = command(PlaybackService.CMD_PITCH, cmdBundle("st" to st.coerceIn(-6, 6)))
    fun setKeepPitch(keep: Boolean) = command(PlaybackService.CMD_KEEP_PITCH, cmdBundle("keep" to keep))
    fun cycleSpeed() {
        val steps = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
        val i = steps.indexOfFirst { kotlin.math.abs(it - speed) < 0.01f }
        setSpeed(steps[(i + 1) % steps.size])
    }
    fun sleepActive(now: Long = System.currentTimeMillis()) = extras.getLong("sleep_end", 0L) > now || extras.getBoolean("sleep_song", false)
    fun setEqOn(on: Boolean) = command(PlaybackService.CMD_EQ_ON, cmdBundle("on" to on))
    fun setEqBand(band: Int, level: Int) = command(PlaybackService.CMD_EQ_BAND, cmdBundle("band" to band, "level" to level))
    fun setEqPreset(preset: Int) = command(PlaybackService.CMD_EQ_PRESET, cmdBundle("preset" to preset))
    fun setFx(key: String, value: Int) = command(PlaybackService.CMD_FX, cmdBundle("key" to key, "value" to value))

    fun applyCustomPreset(levels: List<Int>) {
        setEqOn(true)
        levels.forEachIndexed { i, l -> setEqBand(i, l) }
    }

    fun resetEq() {
        val n = extras.getInt("eq_bands", 0)
        for (i in 0 until n) setEqBand(i, 0)
    }

    // ---- playlists ----------------------------------------------------------------------------

    private fun savePlaylists(list: List<Playlist>) {
        playlists = list
        store.save(list)
    }

    fun createPlaylist(name: String): Boolean {
        val n = name.trim()
        if (n.isEmpty() || playlists.any { it.name.equals(n, ignoreCase = true) }) return false
        savePlaylists(playlists + Playlist(n, emptyList()))
        return true
    }

    fun deletePlaylist(name: String) = savePlaylists(playlists.filter { it.name != name })

    private fun Playlist.entries(): List<Pair<Long, String>> =
        ids.mapIndexed { i, id -> id to keys.getOrElse(i) { "" } }

    private fun build(name: String, e: List<Pair<Long, String>>) =
        Playlist(name, e.map { it.first }, e.map { it.second })

    /** The song an entry points to: by id when it still matches, otherwise by title/artist/length. */
    private fun resolve(id: Long, key: String): Song? {
        val s = byId[id]
        if (s != null && (key.isEmpty() || s.key == key)) return s
        return if (key.isNotEmpty()) byKey[key] else null
    }

    /** Older playlists were saved with ids only: add the stable key once the library is known. */
    private fun migratePlaylistKeys() {
        var changed = false
        val updated = playlists.map { p ->
            if (p.keys.size == p.ids.size && p.keys.none { it.isEmpty() }) p
            else {
                changed = true
                build(p.name, p.entries().map { (id, k) -> id to (k.ifEmpty { byId[id]?.key ?: "" }) })
            }
        }
        if (changed) savePlaylists(updated)
    }

    fun addToPlaylist(name: String, song: Song) {
        savePlaylists(playlists.map { p ->
            if (p.name == name && p.entries().none { (id, k) -> id == song.id || k == song.key })
                build(p.name, p.entries() + (song.id to song.key))
            else p
        })
        toast("Added to $name")
    }

    fun removeFromPlaylist(name: String, song: Song) {
        savePlaylists(playlists.map { p ->
            if (p.name == name) build(p.name, p.entries().filter { (id, k) -> id != song.id && k != song.key }) else p
        })
    }

    fun renamePlaylist(old: String, new: String): Boolean {
        val n = new.trim()
        if (n.isEmpty()) return false
        if (!old.equals(n, ignoreCase = true) && playlists.any { it.name.equals(n, ignoreCase = true) }) return false
        savePlaylists(playlists.map { if (it.name == old) it.copy(name = n) else it })
        return true
    }

    /** Moves the song at [from] to position [to] inside a playlist (positions in the resolved song list). */
    fun movePlaylistSong(name: String, from: Int, to: Int) {
        savePlaylists(playlists.map { p ->
            if (p.name != name) p else {
                val e = p.entries().toMutableList()
                // entries whose song is missing from the library are not shown, so map shown positions to entry positions
                val shown = e.indices.filter { resolve(e[it].first, e[it].second) != null }
                if (from !in shown.indices || to !in shown.indices) p else {
                    val item = e.removeAt(shown[from])
                    e.add(shown[to], item)
                    build(p.name, e)
                }
            }
        })
    }

    /** Saves what is in the queue right now as a new playlist. Returns false if the name is taken or the queue is empty. */
    fun saveQueueAsPlaylist(name: String): Boolean {
        val n = name.trim()
        if (n.isEmpty() || playlists.any { it.name.equals(n, ignoreCase = true) }) return false
        val list = queue.mapNotNull { m -> m.mediaId.toLongOrNull()?.let { byId[it] } }
        if (list.isEmpty()) return false
        savePlaylists(playlists + build(n, list.map { it.id to it.key }))
        toast("Saved as $n")
        return true
    }

    // ---- playlists made of rules ----------------------------------------------------------------

    private val ruleStore = RuleStore(app)
    var ruleLists by mutableStateOf(ruleStore.load()); private set

    /** Adds a rule playlist, or replaces the one called [oldName]. Returns false if the name is empty or taken. */
    fun saveRuleList(oldName: String?, p: RulePlaylist): Boolean {
        val n = p.name.trim()
        if (n.isEmpty()) return false
        if (ruleLists.any { it.name.equals(n, ignoreCase = true) && !it.name.equals(oldName, ignoreCase = true) }) return false
        val fixed = p.copy(name = n)
        ruleLists = if (oldName != null && ruleLists.any { it.name == oldName })
            ruleLists.map { if (it.name == oldName) fixed else it } else ruleLists + fixed
        ruleStore.save(ruleLists)
        return true
    }

    fun deleteRuleList(name: String) {
        ruleLists = ruleLists.filter { it.name != name }
        ruleStore.save(ruleLists)
    }

    fun ruleSongs(name: String): List<Song> = ruleLists.firstOrNull { it.name == name }?.let { SmartRules.songs(this, it) } ?: emptyList()

    // ---- playlist import ------------------------------------------------------------------------

    /** Creates a playlist from songs found by the importer. Returns the name it got (a number is added if the name is taken). */
    fun createPlaylistFrom(name: String, list: List<Song>): String {
        val base = name.trim().ifEmpty { "Imported playlist" }
        var n = base
        var i = 2
        while (playlists.any { it.name.equals(n, ignoreCase = true) }) { n = "$base ($i)"; i++ }
        savePlaylists(playlists + build(n, list.distinctBy { it.id }.map { it.id to it.key }))
        return n
    }

    // ---- tag editor helpers ---------------------------------------------------------------------

    /** Waits until the library has been read again from the phone. */
    suspend fun reloadAndWait() {
        while (loading) delay(50)
        refresh()
        delay(50)
        while (loading) delay(50)
    }

    fun songById(id: Long): Song? = byId[id]

    /**
     * A song got new title/artist: its stable key changes, so favorites, playlists, play counts and lyrics
     * are moved to the new key and nothing is lost.
     */
    fun rekeySong(old: String, new: String) {
        if (old == new || old.isEmpty() || new.isEmpty()) return
        savePlaylists(playlists.map { p -> build(p.name, p.entries().map { (id, k) -> id to (if (k == old) new else k) }) })
        if (old in favorites) { favorites = favorites - old + new; favStore.saveFavs(favorites) }
        history = history.map { if (it == old) new else it }.distinct()
        favStore.saveHistory(history)
        playCounts[old]?.let { c ->
            playCounts = (playCounts - old) + (new to (c + (playCounts[new] ?: 0)))
            playStats.save(playCounts)
        }
        val ls = LyricsStore(getApplication())
        ls.load(old)?.let { ls.save(new, it); markLyrics(new) }
        SongFixStore(getApplication()).remove(old)
    }

    // ---- backup and restore ---------------------------------------------------------------------

    fun exportBackup(): String {
        // make sure everything in memory is on disk first
        playStats.save(playCounts)
        return Backup.export(getApplication())
    }

    fun importBackup(text: String): Boolean {
        val ok = Backup.import(getApplication(), text)
        if (ok) {
            playlists = store.load()
            ruleLists = ruleStore.load()
            playCounts = playStats.load()
            dayMs = favStore.loadDays()
            ThemeStore.load(getApplication()); style = resolveStyle()
            favorites = favStore.loadFavs()
            history = favStore.loadHistory()
            refresh() // re-applies the song fixes
        }
        return ok
    }

    fun playlistSongs(name: String): List<Song> {
        val p = playlists.firstOrNull { it.name == name } ?: return emptyList()
        return p.entries().mapNotNull { (id, k) -> resolve(id, k) }
    }

    private fun toast(msg: String) {
        Toast.makeText(getApplication<Application>(), msg, Toast.LENGTH_SHORT).show()
    }
}
