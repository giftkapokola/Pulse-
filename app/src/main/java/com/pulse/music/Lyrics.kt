package com.pulse.music

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Shadow
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/** One word with its own start time (from enhanced .lrc files that carry <mm:ss.xx> tags). */
data class LrcWord(val timeMs: Long, val text: String)

data class LrcLine(val timeMs: Long, val text: String, val words: List<LrcWord> = emptyList())

/** [lrc] is the raw timed lyrics text (may be empty), [plain] the untimed text. */
data class LyricsResult(val lrc: String, val plain: String, val instrumental: Boolean) {
    val synced: List<LrcLine> by lazy { LrcLib.parseLrc(lrc) }
    val isEmpty: Boolean get() = synced.isEmpty() && plain.isBlank() && !instrumental
}

/** Lyrics from LRCLIB (free, no account). Only called when you open the lyrics screen. */
object LrcLib {
    // Put your own contact (email or website) here; LRCLIB likes apps to identify themselves.
    private const val UA = "PulseMusic/1.0 ( contact: support@mail.quotesnova.com )"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.setRequestProperty("User-Agent", UA)
            return when (c.responseCode) {
                200 -> c.inputStream.bufferedReader().use { it.readText() }
                400, 404 -> null
                else -> throw java.io.IOException("HTTP " + c.responseCode)
            }
        } finally {
            c.disconnect()
        }
    }

    private fun fromJson(o: JSONObject): LyricsResult = LyricsResult(
        lrc = o.optString("syncedLyrics", "").let { if (it == "null") "" else it },
        plain = o.optString("plainLyrics", "").let { if (it == "null") "" else it },
        instrumental = o.optBoolean("instrumental", false)
    )

    fun fetch(title: String, artist: String, album: String, durationSec: Long): LyricsResult? {
        val hasArtist = artist.isNotBlank() && !artist.startsWith("unknown", true)
        if (hasArtist) {
            var q = "track_name=" + enc(title) + "&artist_name=" + enc(artist)
            if (album.isNotBlank()) q += "&album_name=" + enc(album)
            if (durationSec > 0) q += "&duration=$durationSec"
            val body = get("https://lrclib.net/api/get?$q")
            if (body != null) {
                val r = fromJson(JSONObject(body))
                if (!r.isEmpty) return r
            }
        }
        // Fallback: a looser search, picking the result closest in length to your file.
        val body = get("https://lrclib.net/api/search?q=" + enc(if (hasArtist) "$title $artist" else title)) ?: return null
        val arr = JSONArray(body)
        var best: JSONObject? = null
        var bestDiff = Long.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val r = fromJson(o)
            if (r.isEmpty) continue
            val diff = if (durationSec > 0) abs(o.optDouble("duration", 0.0).toLong() - durationSec) else 0L
            if (diff < bestDiff) { bestDiff = diff; best = o }
        }
        if (best == null || (durationSec > 0 && bestDiff > 10)) return null
        return fromJson(best)
    }

    private val tag = Regex("\\[(\\d{1,3}):(\\d{1,2}(?:[.:]\\d{1,3})?)]")

    private val wordTag = Regex("<(\\d{1,3}):(\\d{1,2}(?:[.:]\\d{1,3})?)>")

    /** Words of an enhanced .lrc line: "<00:12.00>Hello <00:12.50>world". Empty when the line has no word tags. */
    private fun parseWords(body: String): List<LrcWord> {
        val tags = wordTag.findAll(body).toList()
        if (tags.isEmpty()) return emptyList()
        val out = ArrayList<LrcWord>()
        for ((i, m) in tags.withIndex()) {
            val min = m.groupValues[1].toLongOrNull() ?: continue
            val sec = m.groupValues[2].replace(':', '.').toDoubleOrNull() ?: continue
            val end = if (i + 1 < tags.size) tags[i + 1].range.first else body.length
            val t = body.substring(m.range.last + 1, end)
            if (t.isNotEmpty()) out.add(LrcWord(min * 60000L + (sec * 1000).toLong(), t))
        }
        return out
    }

    fun parseLrc(text: String): List<LrcLine> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<LrcLine>()
        for (raw in text.lines()) {
            val stamps = tag.findAll(raw).toList()
            if (stamps.isEmpty()) continue
            val body = raw.substring(stamps.last().range.last + 1)
            val words = parseWords(body)
            val line = if (words.isEmpty()) body.trim() else words.joinToString("") { it.text }.trim()
            for (m in stamps) {
                val min = m.groupValues[1].toLongOrNull() ?: continue
                val sec = m.groupValues[2].replace(':', '.').toDoubleOrNull() ?: continue
                out.add(LrcLine(min * 60000L + (sec * 1000).toLong(), line, words))
            }
        }
        return out.sortedBy { it.timeMs }
    }
}

/** Per-song timing nudge (ms, kept by song key) for lyrics that are slightly early or late. */
object LyricsPrefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("pulse_lyrics_prefs", Context.MODE_PRIVATE)
    private fun all(ctx: Context): JSONObject = try { JSONObject(sp(ctx).getString("offsets", "{}") ?: "{}") } catch (t: Throwable) { JSONObject() }
    fun offset(ctx: Context, key: String): Long = all(ctx).optLong(key, 0L)
    fun setOffset(ctx: Context, key: String, ms: Long) {
        val o = all(ctx)
        if (ms == 0L) o.remove(key) else o.put(key, ms)
        sp(ctx).edit().putString("offsets", o.toString()).apply()
    }
}

/** Lyrics already found are kept on the phone, so that song works offline afterwards. */
class LyricsStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "lyrics").apply { mkdirs() }
    private fun file(key: String) = File(dir, key.hashCode().toUInt().toString(16) + ".json")

    fun load(key: String): LyricsResult? = try {
        val f = file(key)
        if (!f.exists()) null else {
            val o = JSONObject(f.readText())
            LyricsResult(o.optString("lrc"), o.optString("plain"), o.optBoolean("instrumental"))
        }
    } catch (t: Throwable) { null }

    /** True when this song has real lyrics saved (not just "instrumental"). */
    fun hasLyrics(key: String): Boolean {
        val r = load(key) ?: return false
        return r.synced.isNotEmpty() || r.plain.isNotBlank()
    }

    fun keysWithLyrics(songs: List<Song>): Set<String> = songs.mapNotNull { s -> s.key.takeIf { hasLyrics(it) } }.toSet()

    fun save(key: String, r: LyricsResult) {
        try {
            file(key).writeText(JSONObject().put("lrc", r.lrc).put("plain", r.plain).put("instrumental", r.instrumental).toString())
        } catch (t: Throwable) { }
    }
}

/**
 * Downloads the lyrics of the whole library in the background, so they are ready before a song is ever played
 * and lists can show the Lyric badge. It has its own switch (Settings), no 200-song limit, and songs with no
 * lyrics found are tried again after two weeks.
 */
object AutoLyrics {
    private const val SP = "pulse_auto_lyrics"
    private const val MISS_RETRY_MS = 14L * 24 * 60 * 60 * 1000

    // keys forgotten while a run is going, so that run does not write them back
    private val forgotten: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Shown in Settings while the download runs. Empty = idle. */
    var status by mutableStateOf("")
        private set

    fun enabled(ctx: Context) = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).getBoolean("on", true)
    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
        if (!on) status = ""
    }

    /** Call after a song was fixed: its lyrics get looked up again with the new name. */
    fun forget(ctx: Context, key: String) {
        forgotten.add(key)
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        val tried = HashSet(sp.getStringSet("tried", emptySet()) ?: emptySet())
        if (tried.remove(key)) sp.edit().putStringSet("tried", tried).apply()
    }

    suspend fun run(ctx: Context, songs: List<Song>, onFound: (String) -> Unit) {
        if (!enabled(ctx)) { status = ""; return }
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - sp.getLong("reset_at", 0L) > MISS_RETRY_MS) {
            sp.edit().remove("tried").putLong("reset_at", now).apply() // songs with no match get another chance
        }
        val tried = HashSet(sp.getStringSet("tried", emptySet()) ?: emptySet())
        val store = LyricsStore(ctx)
        val todo = withContext(Dispatchers.IO) {
            songs.filter { !it.title.startsWith("Unknown title", true) && it.key !in tried && !store.hasLyrics(it.key) }
        }
        if (todo.isEmpty()) { status = ""; return }
        var done = 0
        try {
            for (s in todo) {
                if (!enabled(ctx)) return
                status = "Downloading lyrics " + (done + 1) + " / " + todo.size
                val r = try {
                    withContext(Dispatchers.IO) { LrcLib.fetch(s.title, s.artist, s.album, s.durationMs / 1000) }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    return // offline or blocked: try again next launch
                }
                if (r != null) {
                    withContext(Dispatchers.IO) { store.save(s.key, r) }
                    if (r.synced.isNotEmpty() || r.plain.isNotBlank()) onFound(s.key)
                }
                tried.add(s.key)
                done++
                if (forgotten.isNotEmpty()) { tried.removeAll(forgotten); forgotten.clear() }
                if (done % 20 == 0) sp.edit().putStringSet("tried", HashSet(tried)).apply()
                delay(400)
            }
        } finally {
            sp.edit().putStringSet("tried", HashSet(tried)).apply()
            status = ""
        }
    }
}

/**
 * Looks up the lyrics of the song that is playing (and the next two) as soon as it starts, so they are
 * already saved on the phone when you open the player. Before, nothing was looked up until the player screen opened.
 */
object LyricsPrefetch {
    private val inFlight: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    suspend fun ensure(ctx: Context, s: Song, onFound: (String) -> Unit) {
        if (!inFlight.add(s.key)) return
        try {
            val store = LyricsStore(ctx)
            val have = withContext(Dispatchers.IO) { store.load(s.key) }
            if (have != null) {
                if (have.synced.isNotEmpty() || have.plain.isNotBlank()) onFound(s.key)
                return
            }
            val r = try {
                withContext(Dispatchers.IO) { LrcLib.fetch(s.title, s.artist, s.album, s.durationMs / 1000) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                null // offline: the player tries again when it opens
            }
            if (r != null) {
                withContext(Dispatchers.IO) { store.save(s.key, r) }
                if (r.synced.isNotEmpty() || r.plain.isNotBlank()) onFound(s.key)
            }
        } finally {
            inFlight.remove(s.key)
        }
    }
}

class LyricsUi(
    val result: LyricsResult?, val loading: Boolean, val failed: Boolean, val retry: () -> Unit,
    val key: String = "",
    /** Added to every line's time: positive = lyrics show later, negative = earlier. */
    val offsetMs: Long = 0L,
    val setOffset: (Long) -> Unit = {},
    val fontScale: Float = 1f,
    val setFontScale: (Float) -> Unit = {},
    /** Use a lyrics file the person picked (.lrc timed text, or plain text). Returns false if the file has no text. */
    val importText: (String) -> Boolean = { false }
)

/** Finds the lyrics of the song that is playing (saved copy first, then online). */
@Composable
fun rememberLyricsUi(vm: PlayerVM): LyricsUi {
    val ctx = LocalContext.current.applicationContext
    val item = vm.current
    val mediaId = item?.mediaId
    val song = remember(mediaId, vm.songs) { vm.songs.firstOrNull { it.id.toString() == mediaId } }
    // Prefer the library copy: it has your fixes, while the queued MediaItem keeps the name it was queued with.
    val title = song?.title ?: item?.mediaMetadata?.title?.toString().orEmpty()
    val artist = song?.artist ?: item?.mediaMetadata?.artist?.toString().orEmpty()
    val album = song?.album ?: item?.mediaMetadata?.albumTitle?.toString().orEmpty()

    var result by remember(mediaId) { mutableStateOf<LyricsResult?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var failed by remember(mediaId) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(mediaId, attempt, title, artist) {
        if (item == null) return@LaunchedEffect
        loading = true; failed = false; result = null
        val durSec = (song?.durationMs ?: vm.duration()) / 1000
        val key = song?.key ?: (title.lowercase() + "|" + artist.lowercase() + "|" + durSec)
        val store = LyricsStore(ctx)
        val cached = withContext(Dispatchers.IO) { store.load(key) }
        if (cached != null) {
            result = cached; loading = false
            if (cached.synced.isNotEmpty() || cached.plain.isNotBlank()) vm.markLyrics(key)
            return@LaunchedEffect
        }
        try {
            val r = withContext(Dispatchers.IO) { LrcLib.fetch(title, artist, album, durSec) }
            if (r != null) {
                withContext(Dispatchers.IO) { store.save(key, r) }
                if (r.synced.isNotEmpty() || r.plain.isNotBlank()) vm.markLyrics(key)
            }
            result = r ?: LyricsResult("", "", false)
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            failed = true
        }
        loading = false
    }
    val keyNow = song?.key ?: (title.lowercase() + "|" + artist.lowercase() + "|" + (vm.duration() / 1000))
    var offset by remember(mediaId) { mutableLongStateOf(LyricsPrefs.offset(ctx, keyNow)) }
    val prefs = remember { Prefs(ctx) }
    var scale by remember { mutableFloatStateOf(prefs.lyricsScale) }
    return LyricsUi(
        result, loading, failed, { attempt++ },
        key = keyNow,
        offsetMs = offset,
        setOffset = { offset = it; LyricsPrefs.setOffset(ctx, keyNow, it) },
        fontScale = scale,
        setFontScale = { scale = it.coerceIn(0.7f, 1.6f); prefs.lyricsScale = scale },
        importText = { text ->
            val t = text.trim()
            if (t.isEmpty()) false else {
                val timed = LrcLib.parseLrc(t).isNotEmpty()
                val r = if (timed) LyricsResult(t, "", false) else LyricsResult("", t, false)
                LyricsStore(ctx).save(keyNow, r)
                vm.markLyrics(keyNow)
                result = r; loading = false; failed = false
                true
            }
        }
    )
}

@Composable
private fun rememberPosition(vm: PlayerVM): Long {
    var pos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { pos = vm.position(); delay(250) } }
    return pos
}

/** The timed lyrics list (or plain text, or a message). Tap a line to jump there. */
@Composable
fun LyricsBody(vm: PlayerVM, ui: LyricsUi, modifier: Modifier = Modifier, fontSize: androidx.compose.ui.unit.TextUnit = 22.sp, bottomPad: androidx.compose.ui.unit.Dp = 240.dp, lead: Int = 2) {
    val r = ui.result
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            ui.loading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = PulsePink, modifier = Modifier.size(40.dp))
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.lyrics_loading), color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
            }
            ui.failed -> Message(stringResource(R.string.no_internet), true) { ui.retry() }
            r == null || r.isEmpty -> Message(stringResource(R.string.lyrics_none), true) { ui.retry() }
            r.instrumental && r.synced.isEmpty() && r.plain.isBlank() -> Message(stringResource(R.string.lyrics_instrumental), false) { }
            r.synced.isNotEmpty() -> {
                val lines = r.synced
                val pos = rememberPosition(vm)
                val off = ui.offsetMs
                val current = remember(pos, lines, off) { lines.indexOfLast { it.timeMs + off <= pos + 150 } }
                val fs = fontSize * ui.fontScale
                val listState = rememberLazyListState()
                LaunchedEffect(current) { if (current >= 0) listState.animateScrollToItem(maxOf(0, current - lead)) }
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 24.dp, bottom = bottomPad)) {
                    itemsIndexed(lines) { i, l ->
                        Text(
                            l.text.ifEmpty { "\u266A" },
                            Modifier.fillMaxWidth().clickable { vm.seekTo((l.timeMs + off).coerceAtLeast(0L)) }.padding(vertical = 10.dp),
                            fontSize = fs, lineHeight = fs * 1.36f,
                            fontWeight = if (i == current) FontWeight.Bold else FontWeight.Medium,
                            color = if (i == current) Color.White else Color.White.copy(alpha = 0.4f)
                        )
                    }
                }
            }
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)) {
                Text(r.plain, fontSize = 20.sp * ui.fontScale, lineHeight = 30.sp * ui.fontScale, color = Color.White.copy(alpha = 0.9f))
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

/** The line being sung and the next two, shown right on the cover while playing. Nothing for songs without timed lyrics. */
@Composable
fun LyricsPreview(vm: PlayerVM, ui: LyricsUi, modifier: Modifier = Modifier) {
    val lines = ui.result?.synced ?: emptyList()
    if (lines.isEmpty()) return
    val pos = rememberPosition(vm)
    val cur = lines.indexOfLast { it.timeMs + ui.offsetMs <= pos + 150 }
    val shadow = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.75f), Offset(0f, 2f), 12f))
    Column(modifier) {
        if (cur >= 0) Text(lines[cur].text.ifEmpty { "\u266A" }, maxLines = 2, overflow = TextOverflow.Ellipsis, style = shadow, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, color = Color.White)
        for (k in 1..2) {
            val l = lines.getOrNull(cur + k) ?: continue
            Text(l.text.ifEmpty { "\u266A" }, maxLines = 2, overflow = TextOverflow.Ellipsis, style = shadow, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = if (k == 1) 0.6f else 0.4f))
        }
    }
}

@Composable
fun LyricsPage(vm: PlayerVM, onClose: () -> Unit) {
    var karaoke by remember { mutableStateOf(false) }
    BackHandler { if (karaoke) karaoke = false else onClose() }
    val item = vm.current
    val title = item?.mediaMetadata?.title?.toString().orEmpty()
    val artist = item?.mediaMetadata?.artist?.toString().orEmpty()
    val ui = rememberLyricsUi(vm)

    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(title.ifEmpty { stringResource(R.string.lyrics) }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                if (artist.isNotEmpty()) Text(artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f))
            }
        }
        // timing, size, import and share
        val ctx = LocalContext.current
        val picker = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) {
                val text = try { ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes()) } ?: "" } catch (t: Throwable) { "" }
                val ok = ui.importText(text)
                android.widget.Toast.makeText(ctx, if (ok) "Lyrics imported" else "That file has no lyrics", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        val pos = rememberPosition(vm)
        val lines = ui.result?.synced ?: emptyList()
        val curLine = lines.indexOfLast { it.timeMs + ui.offsetMs <= pos + 150 }
        if (karaoke) {
            KaraokeView(vm, ui, Modifier.weight(1f).fillMaxWidth())
            return@Column
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { karaoke = true }) { Text("Karaoke", color = PulsePink, fontWeight = FontWeight.Bold) }
            TextButton(onClick = { ui.setOffset(ui.offsetMs - 500) }) { Text("\u22120.5 s", color = Color.White) }
            Text(
                if (ui.offsetMs == 0L) "timing" else String.format(java.util.Locale.US, "%+.1f s", ui.offsetMs / 1000f),
                color = if (ui.offsetMs == 0L) Color.White.copy(alpha = 0.5f) else PulsePink, fontSize = 13.sp,
                modifier = Modifier.clickable { ui.setOffset(0L) }
            )
            TextButton(onClick = { ui.setOffset(ui.offsetMs + 500) }) { Text("+0.5 s", color = Color.White) }
            TextButton(onClick = { ui.setFontScale(ui.fontScale - 0.1f) }) { Text("A\u2212", color = Color.White) }
            TextButton(onClick = { ui.setFontScale(ui.fontScale + 0.1f) }) { Text("A+", color = Color.White) }
            TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.t_import_lrc), color = Color.White) }
            TextButton(
                enabled = curLine >= 0 || ui.result?.plain?.isNotBlank() == true,
                onClick = {
                    val line = if (curLine >= 0) lines[curLine].text else ""
                    val body = if (line.isNotBlank()) line else ui.result?.plain?.lines()?.firstOrNull { it.isNotBlank() }.orEmpty()
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, "\u201C$body\u201D\n\u2014 $artist, $title")
                    }
                    ctx.startActivity(android.content.Intent.createChooser(send, null))
                }
            ) { Text(stringResource(R.string.t_share_line), color = Color.White) }
            TextButton(
                enabled = curLine >= 0 || ui.result?.plain?.isNotBlank() == true,
                onClick = {
                    val line = if (curLine >= 0) lines[curLine].text else ""
                    val body = if (line.isNotBlank()) line else ui.result?.plain?.lines()?.firstOrNull { it.isNotBlank() }.orEmpty()
                    ShareCards.lyric(ctx, body, title, artist)
                }
            ) { Text(stringResource(R.string.t_share_image), color = Color.White) }
        }
        LyricsBody(vm, ui, Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable
private fun Message(text: String, retry: Boolean, onRetry: () -> Unit) {
    Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = Color.White.copy(alpha = 0.75f), fontSize = 16.sp, textAlign = TextAlign.Center)
        if (retry) {
            Spacer(Modifier.height(20.dp))
            Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = PulsePink, contentColor = Color.White)) {
                Text(stringResource(R.string.retry))
            }
        }
    }
}
