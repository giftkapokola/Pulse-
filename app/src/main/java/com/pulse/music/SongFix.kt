package com.pulse.music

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

    fun search(title: String, artist: String, durationMs: Long): List<SongMatch> {
        val q = buildString {
            append("recording:\"").append(clean(title)).append("\"")
            val a = clean(artist)
            if (a.isNotEmpty() && !a.startsWith("unknown", true)) append(" AND artist:\"").append(a).append("\"")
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

    private fun loadChecked(ctx: Context): MutableSet<String> =
        HashSet(ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).getStringSet("checked", emptySet()) ?: emptySet())

    private fun saveChecked(ctx: Context, set: Set<String>) {
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().putStringSet("checked", HashSet(set)).apply()
    }

    private val ext = Regex("""\.(mp3|m4a|flac|ogg|wav|aac|opus|wma)$""", RegexOption.IGNORE_CASE)
    private val lead = Regex("""^\s*\d{1,3}\s*[-._)]\s*""")
    private val junk = Regex("""\s*[\(\[](official|lyric|lyrics|audio|video|music video|hd|hq|free download|full song)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE)

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    private fun isUnknown(s: String) = s.isBlank() || s.startsWith("unknown", true)
    private fun looksLikeFile(t: String) = ext.containsMatchIn(t) || t.contains('_') || lead.containsMatchIn(t)

    private fun needsFix(s: Song) = s.fixKey.isEmpty() && !s.title.startsWith("Unknown title", true) &&
        (isUnknown(s.artist) || isUnknown(s.album) || looksLikeFile(s.title))

    /** Best guess of (artist, title) from what the file says, e.g. "03_Artist - Song.mp3". */
    private fun guess(s: Song): Pair<String, String> {
        var t = s.title.replace(ext, "").replace('_', ' ').replace(lead, "").replace(junk, "").trim()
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
            val m = pick(results, t, a, s.durationMs)
            if (m != null) {
                val art = withContext(Dispatchers.IO) { CoverArt.download(ctx, m.releaseId) } ?: ""
                onFix(s.id, m, art)
            }
            done.add(s.key); saveChecked(ctx, done)
            delay(1200)
        }
    }
}

/** Corrections you made, kept on the phone. Your music files are never touched. */
class SongFixStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("pulse_song_fixes", Context.MODE_PRIVATE)

    private fun all(): JSONObject = try { JSONObject(sp.getString("all", "{}") ?: "{}") } catch (t: Throwable) { JSONObject() }

    fun applyAll(list: List<Song>): List<Song> {
        val m = all()
        if (m.length() == 0) return list
        return list.map { s ->
            val o = m.optJSONObject(s.key)
            if (o == null) s else {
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
    }

    fun put(key: String, title: String, artist: String, album: String, art: String = "") {
        val m = all()
        m.put(key, JSONObject().put("title", title).put("artist", artist).put("album", album).put("art", art))
        sp.edit().putString("all", m.toString()).apply()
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
                    enabled = title.isNotBlank() && !saving,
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
