package com.pulse.music

import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/** One suggestion from the online music database. */
data class SongMatch(val title: String, val artist: String, val album: String, val lengthMs: Long, val releaseId: String = "")

/** Looks songs up on MusicBrainz (free, no account). Only called when the user taps "Search online". */
object MusicBrainz {
    // MusicBrainz asks apps to identify themselves. Put your own contact (email or website) here.
    private const val USER_AGENT = "PulseMusic/1.0 ( contact: support@mail.quotesnova.com )"

    private fun clean(s: String) = s.replace("\"", " ").replace("\\", " ").trim()

    /** [loose] = no exact-phrase quotes, for titles that still carry a little noise. Results are still checked by the caller. */
    fun search(title: String, artist: String, durationMs: Long, loose: Boolean = false): List<SongMatch> {
        val q = buildString {
            val t = clean(title)
            val a = clean(artist)
            val hasA = a.isNotEmpty() && !a.startsWith("unknown", true)
            if (loose) {
                append("recording:(").append(t.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" AND ")).append(")")
                if (hasA) append(" AND artist:(").append(a.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" AND ")).append(")")
            } else {
                append("recording:\"").append(t).append("\"")
                if (hasA) append(" AND artist:\"").append(a).append("\"")
            }
        }
        val url = URL("https://musicbrainz.org/ws/2/recording?query=" + URLEncoder.encode(q, "UTF-8") + "&fmt=json&limit=15")
        val c = url.openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10000
            c.readTimeout = 10000
            c.setRequestProperty("User-Agent", USER_AGENT)
            c.setRequestProperty("Accept", "application/json")
            if (c.responseCode != 200) throw java.io.IOException("HTTP " + c.responseCode)
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONObject(body).optJSONArray("recordings") ?: return emptyList()
            val out = ArrayList<SongMatch>()
            val seen = HashSet<String>()
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                val t = r.optString("title")
                if (t.isEmpty()) continue
                val credits = r.optJSONArray("artist-credit")
                val artistName = buildString {
                    if (credits != null) for (j in 0 until credits.length()) {
                        val ac = credits.getJSONObject(j)
                        append(ac.optString("name")); append(ac.optString("joinphrase"))
                    }
                }.trim()
                val rel = r.optJSONArray("releases")
                val first = if (rel != null && rel.length() > 0) rel.getJSONObject(0) else null
                val album = first?.optString("title") ?: ""
                val releaseId = first?.optString("id") ?: ""
                if (!seen.add((t + "|" + artistName + "|" + album).lowercase())) continue
                out.add(SongMatch(t, artistName, album, r.optLong("length", 0L), releaseId))
            }
            // closest in length to your file first
            return out.sortedBy { if (it.lengthMs > 0) abs(it.lengthMs - durationMs) else Long.MAX_VALUE / 2 }.take(8)
        } finally {
            c.disconnect()
        }
    }
}

/** Downloads cover pictures from the Cover Art Archive (free) into the app's private folder. */
object CoverArt {
    fun url(releaseId: String, size: Int) = "https://coverartarchive.org/release/$releaseId/front-$size"

    /** Returns a file:// address, or null when this release has no cover. */
    fun download(ctx: Context, releaseId: String): String? {
        if (releaseId.isEmpty()) return null
        return try {
            val c = URL(url(releaseId, 500)).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10000
                c.readTimeout = 15000
                c.instanceFollowRedirects = true
                c.setRequestProperty("User-Agent", "PulseMusic/1.0 ( contact: support@mail.quotesnova.com )")
                if (c.responseCode != 200) return null
                val dir = java.io.File(ctx.filesDir, "covers").apply { mkdirs() }
                val file = java.io.File(dir, "cover_" + System.currentTimeMillis() + ".jpg")
                c.inputStream.use { input -> file.outputStream().use { input.copyTo(it) } }
                if (file.length() < 500) { file.delete(); null } else android.net.Uri.fromFile(file).toString()
            } finally {
                c.disconnect()
            }
        } catch (t: Throwable) {
            null
        }
    }

    fun delete(art: String) {
        if (art.isEmpty()) return
        try { android.net.Uri.parse(art).path?.let { java.io.File(it).delete() } } catch (t: Throwable) { }
    }
}

/**
 * Fixes songs with missing or messy info by itself, in the background.
 * Only songs that look incomplete are checked, only confident matches are applied
 * (same title, length within 3 seconds), and each song is tried once. Manual edits are never overwritten.
 * Sends only the title, artist and length to MusicBrainz. Turn off with AutoFix.setEnabled(ctx, false).
 */
object AutoFix {
    private const val SP = "pulse_song_autofix"
    private const val MAX_PER_RUN = 150

    fun enabled(ctx: Context) = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).getBoolean("on", true)
    fun setEnabled(ctx: Context, on: Boolean) { ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply() }

    /** Raise this when the matching gets better: every song then gets one more automatic try. */
    private const val LOGIC_VERSION = 2

    private fun loadChecked(ctx: Context): MutableSet<String> {
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        if (sp.getInt("logic", 1) < LOGIC_VERSION) {
            sp.edit().remove("checked").putInt("logic", LOGIC_VERSION).apply()
            return HashSet()
        }
        return HashSet(sp.getStringSet("checked", emptySet()) ?: emptySet())
    }

    private fun saveChecked(ctx: Context, set: Set<String>) {
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().putStringSet("checked", HashSet(set)).apply()
    }

    private val ext = Regex("""\.(mp3|m4a|flac|ogg|wav|aac|opus|wma)$""", RegexOption.IGNORE_CASE)
    private val lead = Regex("""^\s*\d{1,3}\s*[-._)]\s*""")
    private val junk = Regex("""\s*[\(\[](official|lyric|lyrics|audio|video|music video|hd|hq|free download|full song)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE)
    // unbracketed "Official Music Video ...", "(48k)" / "(320kbps)" and a trailing date/number like 080816
    private val tail = Regex("""\s*[\(\[]?\s*(official\s+(music\s+|lyric\s+)?|music\s+|lyric\s+)(video|audio)\b.*$|\s*[\(\[]\s*\d+\s*k(bps)?\s*[\)\]]|\s+\d{5,8}$""", RegexOption.IGNORE_CASE)
    private val spaces = Regex("""\s+""")

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    private fun isUnknown(s: String) = s.isBlank() || s.startsWith("unknown", true)
    private fun looksLikeFile(t: String) = ext.containsMatchIn(t) || t.contains('_') || lead.containsMatchIn(t)

    private fun needsFix(s: Song) = s.fixKey.isEmpty() && !s.title.startsWith("Unknown title", true) &&
        (isUnknown(s.artist) || isUnknown(s.album) || looksLikeFile(s.title))

    /** Best guess of (artist, title) from what the file says, e.g. "03_Artist - Song.mp3". */
    private fun guess(s: Song): Pair<String, String> {
        // order matters: strip "76_" BEFORE the underscores turn into spaces, then remove noise
        var t = s.title.replace(ext, "").replace(lead, "").replace('_', ' ')
            .replace(junk, "").replace(tail, "").replace(spaces, " ").trim()
        var a = if (isUnknown(s.artist)) "" else s.artist
        val i = t.indexOf(" - ")
        if (i > 0) {
            if (a.isEmpty()) { a = t.substring(0, i).trim(); t = t.substring(i + 3).trim() }
            else if (norm(t.substring(0, i)) == norm(a)) t = t.substring(i + 3).trim()
        }
        return a to t
    }

    private fun pick(list: List<SongMatch>, title: String, artist: String, durMs: Long): SongMatch? {
        val good = list.filter {
            it.lengthMs > 0 && abs(it.lengthMs - durMs) <= 3000 && norm(it.title) == norm(title) && it.artist.isNotBlank() &&
                (artist.isEmpty() || norm(it.artist).contains(norm(artist)) || norm(artist).contains(norm(it.artist)))
        }
        if (good.isEmpty()) return null
        // same title and length but different artists: not sure which one, so skip
        if (artist.isEmpty() && good.map { norm(it.artist) }.toSet().size > 1) return null
        return good.first()
    }

    /** Checks songs one by one (MusicBrainz allows about one request per second). Stops quietly if offline or blocked. */
    suspend fun run(ctx: Context, songs: List<Song>, onFix: suspend (songId: Long, match: SongMatch, art: String) -> Unit) {
        if (!enabled(ctx)) return
        val done = loadChecked(ctx)
        val todo = songs.filter { needsFix(it) && it.key !in done }.take(MAX_PER_RUN)
        for (s in todo) {
            if (!enabled(ctx)) return
            val (a, t) = guess(s)
            if (t.isBlank()) { done.add(s.key); saveChecked(ctx, done); continue }
            val results = try {
                withContext(Dispatchers.IO) { MusicBrainz.search(t, a, s.durationMs) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                return // offline or blocked: leave the rest for next time
            }
            var m = pick(results, t, a, s.durationMs)
            if (m == null) {
                delay(1100) // MusicBrainz: about one request per second
                val loose = try {
                    withContext(Dispatchers.IO) { MusicBrainz.search(t, a, s.durationMs, loose = true) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    return
                }
                m = pick(loose, t, a, s.durationMs)
            }
            if (m != null) {
                val art = withContext(Dispatchers.IO) { CoverArt.download(ctx, m.releaseId) } ?: ""
                onFix(s.id, m, art)
            }
            done.add(s.key); saveChecked(ctx, done)
            delay(1200)
        }
    }
}

data class FixEntry(val title: String, val artist: String, val album: String, val art: String, val oTitle: String, val oArtist: String, val oAlbum: String)

/** Corrections you made, kept on the phone. Your music files are never touched. */
class SongFixStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("pulse_song_fixes", Context.MODE_PRIVATE)

    private fun all(): JSONObject = try { JSONObject(sp.getString("all", "{}") ?: "{}") } catch (t: Throwable) { JSONObject() }

    fun applyAll(list: List<Song>): List<Song> {
        val m = all()
        if (m.length() == 0) return list
        var dirty = false
        val out = list.map { s ->
            val o = m.optJSONObject(s.key)
            if (o == null) s else {
                // older entries have no "original": the raw value from the phone is the original
                if (o.optString("o_title", "").isEmpty()) { o.put("o_title", s.title); dirty = true }
                if (o.optString("o_artist", "").isEmpty()) { o.put("o_artist", s.artist); dirty = true }
                if (o.optString("o_album", "").isEmpty()) { o.put("o_album", s.album); dirty = true }
                val art = o.optString("art", "")
                val artOk = art.isNotEmpty() && java.io.File(android.net.Uri.parse(art).path ?: "").exists()
                s.copy(
                    title = o.optString("title", s.title),
                    artist = o.optString("artist", s.artist),
                    album = o.optString("album", s.album),
                    fixKey = s.key,
                    artOverride = if (artOk) art else ""
                )
            }
        }
        if (dirty) sp.edit().putString("all", m.toString()).apply()
        return out
    }

    fun put(
        key: String, title: String, artist: String, album: String, art: String = "",
        origTitle: String? = null, origArtist: String? = null, origAlbum: String? = null
    ) {
        val m = all()
        val old = m.optJSONObject(key)
        val o = JSONObject().put("title", title).put("artist", artist).put("album", album).put("art", art)
        // the first values we saw are the originals; keep them across later edits
        val ot = old?.optString("o_title", "")?.ifEmpty { null } ?: origTitle
        val oa = old?.optString("o_artist", "")?.ifEmpty { null } ?: origArtist
        val ob = old?.optString("o_album", "")?.ifEmpty { null } ?: origAlbum
        if (ot != null) o.put("o_title", ot)
        if (oa != null) o.put("o_artist", oa)
        if (ob != null) o.put("o_album", ob)
        m.put(key, o)
        sp.edit().putString("all", m.toString()).apply()
    }

    /** What a fixed song looked like before and after, for the Fix songs screen. */
    fun entry(key: String): FixEntry? {
        val o = all().optJSONObject(key) ?: return null
        val parts = key.split('|')
        return FixEntry(
            title = o.optString("title"), artist = o.optString("artist"), album = o.optString("album"), art = o.optString("art"),
            oTitle = o.optString("o_title", "").ifEmpty { parts.getOrElse(0) { "" } },
            oArtist = o.optString("o_artist", "").ifEmpty { parts.getOrElse(1) { "" } },
            oAlbum = o.optString("o_album", "")
        )
    }

    fun remove(key: String) {
        val m = all()
        m.remove(key)
        sp.edit().putString("all", m.toString()).apply()
    }
}

/** Which song's "fix info" sheet is open (null = none). */
object SongFixHost {
    var song by mutableStateOf<Song?>(null)
}

private fun fmtLen(ms: Long) = String.format(java.util.Locale.US, "%d:%02d", ms / 60000, (ms / 1000) % 60)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongFixSheet(vm: PlayerVM, song: Song) {
    var title by remember(song.id) { mutableStateOf(song.title) }
    var artist by remember(song.id) { mutableStateOf(if (song.artist.startsWith("unknown", true)) "" else song.artist) }
    var album by remember(song.id) { mutableStateOf(song.album) }
    var results by remember(song.id) { mutableStateOf<List<SongMatch>>(emptyList()) }
    var busy by remember(song.id) { mutableStateOf(false) }
    var message by remember(song.id) { mutableStateOf("") }
    var releaseId by remember(song.id) { mutableStateOf<String?>(null) }
    var saving by remember(song.id) { mutableStateOf(false) }
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val noMatches = stringResource(R.string.no_matches)
    val noNet = stringResource(R.string.no_internet)
    val unchanged = releaseId == null && title.trim() == song.title &&
        artist.trim().ifEmpty { "Unknown artist" } == song.artist && album.trim().ifEmpty { song.album } == song.album

    ModalBottomSheet(
        onDismissRequest = { SongFixHost.song = null },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF202020),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Art(releaseId?.let { CoverArt.url(it, 250) } ?: song.artUri, Modifier.size(64.dp))
                Spacer(Modifier.width(14.dp))
                Text(stringResource(R.string.fix_song_title), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.field_title)) })
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(artist, { artist = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.sort_artist)) })
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(album, { album = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.sort_album)) })
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    enabled = !busy && title.isNotBlank(),
                    onClick = {
                        busy = true; message = ""
                        scope.launch {
                            try {
                                val r = withContext(Dispatchers.IO) { MusicBrainz.search(title, artist, song.durationMs) }
                                results = r
                                message = if (r.isEmpty()) noMatches else ""
                            } catch (t: Throwable) {
                                results = emptyList(); message = noNet
                            }
                            busy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.14f), contentColor = Color.White)
                ) { Text(stringResource(R.string.search_online)) }
                Button(
                    enabled = title.isNotBlank() && !saving && !unchanged,
                    onClick = {
                        saving = true
                        scope.launch {
                            var art = song.artOverride
                            val rid = releaseId
                            if (rid != null) {
                                val got = withContext(Dispatchers.IO) { CoverArt.download(ctx, rid) }
                                if (got != null) { CoverArt.delete(song.artOverride); art = got }
                            }
                            vm.fixSong(song, title.trim(), artist.trim().ifEmpty { "Unknown artist" }, album.trim().ifEmpty { song.album }, art)
                            SongFixHost.song = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PulsePink, contentColor = Color.White)
                ) { Text(stringResource(R.string.save)) }
            }
            if (busy) {
                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = PulsePink, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.searching), fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
                }
            }
            if (message.isNotEmpty()) Text(message, Modifier.padding(top = 14.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.error)
            if (results.isNotEmpty()) {
                Text(stringResource(R.string.tap_match), Modifier.padding(top = 16.dp, bottom = 4.dp), fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f))
                results.forEach { m ->
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    Column(
                        Modifier.fillMaxWidth().clickable {
                            title = m.title; artist = m.artist
                            if (m.album.isNotEmpty()) album = m.album
                            releaseId = m.releaseId.ifEmpty { null }
                        }.padding(vertical = 10.dp)
                    ) {
                        Text(m.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, color = Color.White)
                        val sub = listOf(m.artist, m.album, if (m.lengthMs > 0) fmtLen(m.lengthMs) else "").filter { it.isNotEmpty() }.joinToString(" \u00B7 ")
                        Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f))
                    }
                }
            }
            if (song.fixKey.isNotEmpty()) {
                TextButton(onClick = { vm.resetSongFix(song); SongFixHost.song = null }, Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.reset_original), color = Color.White.copy(alpha = 0.7f))
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** Opened from the Me screen's "Fix songs" row: set FixSongsHost.open = true. */
object FixSongsHost {
    var open by mutableStateOf(false)
}

@Composable
fun FixSongsScreen(vm: PlayerVM, onBack: () -> Unit) {
    BackHandler { onBack() }
    val ctx = LocalContext.current.applicationContext
    var auto by remember { mutableStateOf(AutoFix.enabled(ctx)) }
    val store = remember { SongFixStore(ctx) }
    val fixed = remember(vm.songs) {
        vm.songs.filter { s ->
            val e = if (s.fixKey.isEmpty()) null else store.entry(s.fixKey)
            e != null && (e.art.isNotEmpty() || !e.title.equals(e.oTitle, true) || !e.artist.equals(e.oArtist, true) ||
                (e.oAlbum.isNotEmpty() && !e.album.equals(e.oAlbum, true)))
        }
    }
    val card = Color(0xFF2A0C16)

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(stringResource(R.string.fix_song_title), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.auto_fix), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.auto_fix_desc), fontSize = 16.sp, lineHeight = 22.sp, color = Color.White.copy(alpha = 0.55f))
                    }
                    Spacer(Modifier.width(16.dp))
                    Switch(
                        checked = auto,
                        onCheckedChange = { on ->
                            auto = on; AutoFix.setEnabled(ctx, on)
                            if (on) vm.autoFixSongs()
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = PulsePink)
                    )
                }
                Text(
                    stringResource(R.string.song_fix_n, fixed.size),
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
                    fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White
                )
                if (fixed.isEmpty()) {
                    Text(stringResource(R.string.fix_none), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), fontSize = 15.sp, color = Color.White.copy(alpha = 0.55f))
                }
            }
            items(fixed, key = { it.id }) { song ->
                val e = remember(song.fixKey, song.title, song.artist, song.album, song.artOverride) { store.entry(song.fixKey) }
                if (e != null) {
                    val tags = buildList {
                        if (e.art.isNotEmpty()) add(stringResource(R.string.fix_tag_cover))
                        if (e.oAlbum.isNotEmpty() && !e.oAlbum.equals(e.album, true)) add(stringResource(R.string.fix_tag_album))
                    }
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                            .background(card, RoundedCornerShape(16.dp)).padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.after_fix), Modifier.weight(1f), fontSize = 18.sp, color = Color.White.copy(alpha = 0.5f))
                            Text(
                                stringResource(R.string.undo_fix), fontSize = 15.sp, color = PulsePink,
                                modifier = Modifier.border(1.dp, PulsePink, RoundedCornerShape(50)).clickable { vm.resetSongFix(song) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        FixLine(stringResource(R.string.fix_lbl_song), e.title, Color.White)
                        FixLine(stringResource(R.string.fix_lbl_artist), e.artist, Color.White)
                        if (tags.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(tags.joinToString("  |  "), fontSize = 18.sp, color = PulsePink)
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(stringResource(R.string.original), fontSize = 18.sp, color = Color.White.copy(alpha = 0.5f))
                        Spacer(Modifier.height(6.dp))
                        val dim = Color.White.copy(alpha = 0.6f)
                        FixLine(stringResource(R.string.fix_lbl_song), e.oTitle, dim)
                        if (!e.oArtist.equals(e.artist, true)) FixLine(stringResource(R.string.fix_lbl_artist), e.oArtist, dim)
                        if (e.oAlbum.isNotEmpty() && !e.oAlbum.equals(e.album, true)) FixLine(stringResource(R.string.fix_lbl_album), e.oAlbum, dim)
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun FixLine(label: String, value: String, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, fontSize = 18.sp, color = color)
        Spacer(Modifier.width(6.dp))
        Text(value, Modifier.weight(1f), fontSize = 18.sp, lineHeight = 24.sp, color = color)
    }
}
