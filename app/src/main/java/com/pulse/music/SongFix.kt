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
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/** One suggestion from the online music database. */
data class SongMatch(
    val title: String, val artist: String, val album: String, val lengthMs: Long,
    val releaseId: String = "",
    /** A direct cover picture address (Deezer / iTunes). Empty for MusicBrainz, which uses releaseId. */
    val artUrl: String = "",
    val source: String = ""
)

/** MusicBrainz kept answering "too many requests" (503/429) even after waiting. */
class RateLimitedException : java.io.IOException("MusicBrainz is busy")

/** Looks songs up on MusicBrainz (free, no account). */
object MusicBrainz {
    // MusicBrainz asks apps to identify themselves. Put your own contact (email or website) here.
    private const val USER_AGENT = "PulseMusic/1.0 ( contact: support@mail.quotesnova.com )"

    private val gate = Any()
    private var lastCall = 0L

    /** One request per second for the whole app (manual search and Auto-fix share this), as MusicBrainz requires. */
    private fun throttle() {
        synchronized(gate) {
            val wait = 1050L - (System.currentTimeMillis() - lastCall)
            if (wait > 0) Thread.sleep(wait)
            lastCall = System.currentTimeMillis()
        }
    }

    private fun clean(s: String) = s.replace("\"", " ").replace("\\", " ").replace(Regex("[\\[\\]()+!^~*?:{}/]"), " ").trim()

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
        val url = URL("https://musicbrainz.org/ws/2/recording?query=" + URLEncoder.encode(q, "UTF-8") + "&fmt=json&limit=25")
        var attempt = 0
        while (true) {
            throttle()
            val c = url.openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10000
                c.readTimeout = 10000
                c.setRequestProperty("User-Agent", USER_AGENT)
                c.setRequestProperty("Accept", "application/json")
                val code = c.responseCode
                if (code == 503 || code == 429) {
                    // too many requests: wait a little and try again instead of giving up
                    attempt++
                    if (attempt >= 3) throw RateLimitedException()
                    Thread.sleep(2000L * attempt)
                    continue
                }
                if (code != 200) throw java.io.IOException("HTTP $code")
                val body = c.inputStream.bufferedReader().use { it.readText() }
                return parse(body, durationMs)
            } finally {
                c.disconnect()
            }
        }
    }

    /** Prefers the normal album release over compilations / live / remix releases. */
    private fun releaseScore(r: JSONObject): Int {
        var s = 0
        if (r.optString("status").equals("Official", true)) s += 2
        val g = r.optJSONObject("release-group")
        val primary = g?.optString("primary-type") ?: ""
        val sec = g?.optJSONArray("secondary-types")
        if (primary.equals("Album", true)) s += 2
        else if (primary.equals("Single", true) || primary.equals("EP", true)) s += 1
        if (sec == null || sec.length() == 0) s += 2
        return s
    }

    private fun parse(body: String, durationMs: Long): List<SongMatch> {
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
            var best: JSONObject? = null
            var bestScore = -1
            if (rel != null) for (j in 0 until rel.length()) {
                val rr = rel.getJSONObject(j)
                val sc = releaseScore(rr)
                if (sc > bestScore) { best = rr; bestScore = sc }
            }
            val album = best?.optString("title") ?: ""
            val releaseId = best?.optString("id") ?: ""
            if (!seen.add((t + "|" + artistName + "|" + album).lowercase())) continue
            out.add(SongMatch(t, artistName, album, r.optLong("length", 0L), releaseId))
        }
        // closest in length to your file first
        return out.sortedBy { if (it.lengthMs > 0) abs(it.lengthMs - durationMs) else Long.MAX_VALUE / 2 }.take(10)
    }
}


/** Small helper shared by the extra sources. */
private fun httpGet(url: String, timeoutMs: Int = 10000): String {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "PulseMusic/1.0 ( contact: support@mail.quotesnova.com )")
        c.setRequestProperty("Accept", "application/json")
        val code = c.responseCode
        if (code == 429 || code == 503) throw RateLimitedException()
        if (code != 200) throw java.io.IOException("HTTP $code")
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}

/** Deezer's public search (free, no account or key). Very good for African, Amapiano, Afrobeats and other popular music. */
object Deezer {
    private val gate = Any()
    private var lastCall = 0L

    /** Deezer allows about 50 requests per 5 seconds; stay well under it. */
    private fun throttle() {
        synchronized(gate) {
            val wait = 120L - (System.currentTimeMillis() - lastCall)
            if (wait > 0) Thread.sleep(wait)
            lastCall = System.currentTimeMillis()
        }
    }

    private fun clean(s: String) = s.replace("\"", " ").replace("\\", " ").replace(Regex("\\s+"), " ").trim()

    /** [loose] = plain words ("artist title") instead of the exact track/artist fields. */
    fun search(title: String, artist: String, loose: Boolean = false): List<SongMatch> {
        val t = clean(title)
        val a = clean(artist)
        val hasA = a.isNotEmpty() && !a.startsWith("unknown", true)
        val q = when {
            loose -> (if (hasA) "$a " else "") + t
            hasA -> "artist:\"$a\" track:\"$t\""
            else -> "track:\"$t\""
        }
        throttle()
        val body = httpGet("https://api.deezer.com/search?limit=25&q=" + URLEncoder.encode(q, "UTF-8"))
        val root = JSONObject(body)
        if (root.has("error")) throw RateLimitedException() // Deezer reports "quota exceeded" inside a normal 200 answer
        val arr = root.optJSONArray("data") ?: return emptyList()
        val out = ArrayList<SongMatch>()
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            val name = r.optString("title")
            val artistName = r.optJSONObject("artist")?.optString("name") ?: ""
            if (name.isEmpty() || artistName.isEmpty()) continue
            val alb = r.optJSONObject("album")
            val albumName = alb?.optString("title") ?: ""
            val cover = alb?.optString("cover_xl").orEmpty().ifEmpty { alb?.optString("cover_big").orEmpty() }
            if (!seen.add((name + "|" + artistName + "|" + albumName).lowercase())) continue
            out.add(SongMatch(name, artistName, albumName, r.optLong("duration", 0L) * 1000L, "", cover, "deezer"))
        }
        return out
    }
}

/** Apple's iTunes Search (free, no account or key). Used last: it allows only about 20 requests a minute. */
object ITunes {
    private val gate = Any()
    private var lastCall = 0L

    private fun throttle() {
        synchronized(gate) {
            val wait = 2000L - (System.currentTimeMillis() - lastCall)
            if (wait > 0) Thread.sleep(wait)
            lastCall = System.currentTimeMillis()
        }
    }

    fun search(title: String, artist: String): List<SongMatch> {
        val a = artist.trim()
        val hasA = a.isNotEmpty() && !a.startsWith("unknown", true)
        val term = (if (hasA) "$a " else "") + title.trim()
        throttle()
        val body = httpGet("https://itunes.apple.com/search?media=music&entity=song&limit=25&term=" + URLEncoder.encode(term, "UTF-8"))
        val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
        val out = ArrayList<SongMatch>()
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            val name = r.optString("trackName")
            val artistName = r.optString("artistName")
            if (name.isEmpty() || artistName.isEmpty()) continue
            val albumName = r.optString("collectionName")
            val cover = r.optString("artworkUrl100").replace("100x100bb", "600x600bb")
            if (!seen.add((name + "|" + artistName + "|" + albumName).lowercase())) continue
            out.add(SongMatch(name, artistName, albumName, r.optLong("trackTimeMillis", 0L), "", cover, "itunes"))
        }
        return out
    }
}

/** The manual "Search online" button: asks every source and merges the answers. */
object SongLookup {
    fun searchAll(title: String, artist: String, durationMs: Long): List<SongMatch> {
        val out = ArrayList<SongMatch>()
        var error: Throwable? = null
        val sources = listOf<() -> List<SongMatch>>(
            { Deezer.search(title, artist, false).ifEmpty { Deezer.search(title, artist, true) } },
            { MusicBrainz.search(title, artist, durationMs) },
            { ITunes.search(title, artist) }
        )
        for (src in sources) {
            try { out.addAll(src()) } catch (t: Throwable) { error = t }
        }
        if (out.isEmpty() && error != null) throw error
        val seen = HashSet<String>()
        return out.filter { seen.add((it.title + "|" + it.artist).lowercase()) }
            .sortedBy { if (it.lengthMs > 0) abs(it.lengthMs - durationMs) else Long.MAX_VALUE / 2 }
            .take(15)
    }
}

/** Downloads cover pictures from the Cover Art Archive (free) into the app's private folder. */
object CoverArt {
    fun url(releaseId: String, size: Int) = "https://coverartarchive.org/release/$releaseId/front-$size"

    /** Returns a file:// address of the saved cover, or null. */
    fun download(ctx: Context, releaseId: String, artUrl: String = ""): String? {
        if (releaseId.isEmpty() && artUrl.isEmpty()) return null
        val link = if (artUrl.isNotEmpty()) artUrl else url(releaseId, 500)
        return try {
            val c = URL(link).openConnection() as HttpURLConnection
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

/** Checks songs with missing or messy info on MusicBrainz and applies matches it is confident about. */
object AutoFix {
    private const val SP = "pulse_song_autofix"
    private const val MISS_RETRY_MS = 7L * 24 * 60 * 60 * 1000 // songs with no match are tried again after a week

    /** Shown on the Fix songs screen while the background check runs. Empty = idle. */
    var status by mutableStateOf("")
        private set

    fun enabled(ctx: Context) = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).getBoolean("on", true)
    fun setEnabled(ctx: Context, on: Boolean) { ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply() }

    /** Raise this when the matching gets better: every song then gets one more automatic try. */
    private const val LOGIC_VERSION = 4

    private fun loadChecked(ctx: Context): MutableSet<String> {
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        if (sp.getInt("logic", 1) < LOGIC_VERSION) {
            sp.edit().remove("checked").remove("miss").putInt("logic", LOGIC_VERSION).apply()
            return HashSet()
        }
        return HashSet(sp.getStringSet("checked", emptySet()) ?: emptySet())
    }

    private fun saveChecked(ctx: Context, set: Set<String>) {
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().putStringSet("checked", HashSet(set)).apply()
    }

    private fun loadMiss(ctx: Context): MutableMap<String, Long> {
        val out = HashMap<String, Long>()
        try {
            val o = JSONObject(ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).getString("miss", "{}") ?: "{}")
            for (k in o.keys()) out[k] = o.optLong(k)
        } catch (t: Throwable) {
        }
        return out
    }

    private fun saveMiss(ctx: Context, miss: Map<String, Long>) {
        val o = JSONObject()
        for ((k, v) in miss) o.put(k, v)
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().putString("miss", o.toString()).apply()
    }

    private val ext = Regex("""\.(mp3|m4a|flac|ogg|wav|aac|opus|wma)$""", RegexOption.IGNORE_CASE)
    private val lead = Regex("""^\s*\d{1,3}\s*[-._)]\s*""")
    private val junk = Regex("""\s*[\(\[](official|lyric|lyrics|audio|video|music video|hd|hq|free download|full song)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE)
    // unbracketed "Official Music Video ...", "(48k)" / "(320kbps)" and a trailing date/number like 080816
    private val tail = Regex("""\s*[\(\[]?\s*(official\s+(music\s+|lyric\s+)?|music\s+|lyric\s+)(video|audio)\b.*$|\s*[\(\[]\s*\d+\s*k(bps)?\s*[\)\]]|\s+\d{5,8}$""", RegexOption.IGNORE_CASE)
    private val spaces = Regex("""\s+""")

    // noise that should not stop a match: "(feat. X)", "ft. X", "(Remastered 2011)", "- 2011 Remaster", "(Lyrics)" ...
    private val noiseBracket = Regex("""\s*[\(\[][^\)\]]*\b(feat|ft|featuring|official|lyrics?|audio|video|visuali[sz]er|hd|hq|remaster(ed)?|explicit|clean|bonus( track)?|deluxe)\b[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE)
    private val featTail = Regex("""\s+(feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
    private val remasterTail = Regex("""\s+-\s+(\d{4}\s+)?remaster(ed)?.*$""", RegexOption.IGNORE_CASE)
    private val accents = Regex("\\p{M}+")
    private val nonWord = Regex("[^\\p{L}\\p{N}]+")

    private fun fold(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(accents, "").lowercase()
    private fun norm(s: String) = fold(s).filter { it.isLetterOrDigit() }
    private fun words(s: String) = fold(s).split(nonWord).filter { it.isNotEmpty() }.toSet()
    private fun core(s: String) = s.replace(noiseBracket, "").replace(featTail, "").replace(remasterTail, "").replace(spaces, " ").trim()
    private fun isUnknown(s: String) = s.isBlank() || s.startsWith("unknown", true)
    private fun looksLikeFile(t: String) = ext.containsMatchIn(t) || t.contains('_') || lead.containsMatchIn(t)

    // Android fills the album with the folder name when the file has no album tag ("Download", "WhatsApp Audio" ...)
    private val weakAlbums = setOf(
        "download", "downloads", "music", "audio", "sounds", "whatsapp audio", "bluetooth", "0", "media", "songs",
        "my music", "telegram", "telegram audio", "recordings", "documents"
    )
    private fun weakAlbum(s: Song) = s.album.trim().lowercase() in weakAlbums

    private fun needsFix(s: Song) = s.fixKey.isEmpty() && !s.title.startsWith("Unknown title", true) &&
        (isUnknown(s.artist) || isUnknown(s.album) || weakAlbum(s) || looksLikeFile(s.title) || s.title.contains(" - ") ||
            junk.containsMatchIn(s.title) || tail.containsMatchIn(s.title))

    /** Title similarity, 0.0 to 1.0. 1.0 = same after removing feat./remaster/lyrics noise. */
    private fun sim(a: String, b: String): Double {
        val na = norm(core(a)); val nb = norm(core(b))
        if (na.isNotEmpty() && na == nb) return 1.0
        val x = words(core(a)); val y = words(core(b))
        if (x.isEmpty() || y.isEmpty()) return 0.0
        return x.intersect(y).size.toDouble() / x.union(y).size
    }

    private fun artistOk(candidate: String, artist: String): Boolean {
        val c = norm(candidate); val a = norm(artist)
        if (c.isEmpty() || a.isEmpty()) return false
        if (c.contains(a) || a.contains(c)) return true
        val x = words(candidate); val y = words(artist)
        if (x.isEmpty() || y.isEmpty()) return false
        return x.intersect(y).size.toDouble() / minOf(x.size, y.size) >= 0.6
    }

    /** Guesses of (artist, title) from what the file says, best first, e.g. "03_Artist - Song.mp3". */
    private fun guesses(s: Song): List<Pair<String, String>> {
        // order matters: strip "76_" BEFORE the underscores turn into spaces, then remove noise
        var t = s.title.replace(ext, "").replace(lead, "").replace('_', ' ')
            .replace(junk, "").replace(tail, "").replace(spaces, " ").trim()
        var a = if (isUnknown(s.artist)) "" else s.artist
        val out = ArrayList<Pair<String, String>>()
        val i = t.indexOf(" - ")
        if (i > 0) {
            val left = t.substring(0, i).trim()
            val right = t.substring(i + 3).trim()
            if (a.isEmpty()) {
                out.add(left to right)            // "Artist - Title"
                out.add(right to left)            // or "Title - Artist"
                return out.filter { it.second.isNotBlank() }
            }
            if (norm(left) == norm(a)) t = right
            else if (norm(right) == norm(a)) t = left
        }
        out.add(a to t)
        return out.filter { it.second.isNotBlank() }
    }

    internal fun pick(list: List<SongMatch>, title: String, artist: String, durMs: Long): SongMatch? {
        val scored = list.mapNotNull { m ->
            if (m.artist.isBlank()) return@mapNotNull null
            val ts = sim(m.title, title)
            if (ts < 0.8) return@mapNotNull null
            if (artist.isNotEmpty() && !artistOk(m.artist, artist)) return@mapNotNull null
            val diff = if (m.lengthMs > 0) abs(m.lengthMs - durMs) else -1L
            // A known artist plus an identical title is strong evidence by itself, so the length may differ
            // more (radio edit, extended mix, trimmed silence). Without an artist we stay strict.
            val maxDiff = when {
                artist.isEmpty() -> 6000L
                ts >= 1.0 -> 25000L
                else -> 10000L
            }
            if (diff > maxDiff) return@mapNotNull null
            // the source has no length for it: only trust an exact title with a known artist
            if (diff < 0 && (artist.isEmpty() || ts < 1.0)) return@mapNotNull null
            Triple(m, ts, diff)
        }
        if (scored.isEmpty()) return null
        if (artist.isEmpty()) {
            // Same title by different artists: only go on when one artist is clearly the closest in length.
            val byArtist = scored.groupBy { norm(it.first.artist) }
            if (byArtist.size > 1) {
                val bests = byArtist.values.map { g -> g.minOf { if (it.third < 0) Long.MAX_VALUE else it.third } }.sorted()
                if (bests[0] > 3000L || bests[1] - bests[0] < 3000L) return null
            }
        }
        return scored.sortedWith(
            compareByDescending<Triple<SongMatch, Double, Long>> { it.second }
                .thenBy { if (it.third < 0) Long.MAX_VALUE else it.third }
        ).first().first
    }

    /**
     * Checks songs one by one. The one-request-per-second rule is enforced inside MusicBrainz.search, so there are no extra
     * fixed pauses. Cover pictures download in the background while the next song is being looked up.
     * A network problem pauses and retries the same song; it no longer stops the whole run on the first error.
     */
    suspend fun run(ctx: Context, songs: List<Song>, onFix: suspend (songId: Long, match: SongMatch, art: String) -> Unit) {
        if (!enabled(ctx)) return
        val done = loadChecked(ctx)
        val miss = loadMiss(ctx)
        val now = System.currentTimeMillis()
        val todo = songs.filter { s ->
            needsFix(s) && s.key !in done && (miss[s.key]?.let { now - it > MISS_RETRY_MS } ?: true)
        }
        if (todo.isEmpty()) { status = ""; return }
        val lock = Any()
        val cache = java.util.concurrent.ConcurrentHashMap<String, List<SongMatch>>()
        val finished = java.util.concurrent.atomic.AtomicInteger(0)
        val netFails = java.util.concurrent.atomic.AtomicInteger(0)
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val workers = kotlinx.coroutines.sync.Semaphore(8) // eight songs are looked up at the same time
        val total = todo.size
        val slowQueue = java.util.concurrent.ConcurrentLinkedQueue<Song>() // songs Deezer could not find

        fun tick() { if (!stop.get()) status = "Fixing songs: " + finished.incrementAndGet() + " / " + total }

        /** Looks one song up. [slow] = the rate-limited sources (iTunes, MusicBrainz); otherwise Deezer only. */
        suspend fun look(s: Song, slow: Boolean): Pair<SongMatch?, Int> {
            var m: SongMatch? = null
            var okSteps = 0
            attempts@ for ((ti, g) in guesses(s).withIndex()) {
                val steps = ArrayList<Pair<String, () -> List<SongMatch>>>()
                if (!slow) {
                    if (ti == 0) steps.add("dz1" to { Deezer.search(g.second, g.first, false) })
                    steps.add("dz2" to { Deezer.search(g.second, g.first, true) })
                } else if (ti == 0) {
                    steps.add("it" to { ITunes.search(g.second, g.first) })
                    steps.add("mb" to { MusicBrainz.search(g.second, g.first, s.durationMs, true) })
                }
                for ((id, step) in steps) {
                    // the same title/artist/length asked twice is answered from memory
                    val ck = id + "|" + norm(g.first) + "|" + norm(g.second) + "|" + (s.durationMs / 1000)
                    val results = cache[ck] ?: try {
                        withContext(Dispatchers.IO) { step() }.also { cache[ck] = it }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        continue // this source is down or busy: the others may still answer
                    }
                    okSteps++
                    m = pick(results, g.second, g.first, s.durationMs)
                    if (m != null) break@attempts
                }
            }
            return Pair(m, okSteps)
        }

        try {
            coroutineScope {
                val outer = this

                suspend fun pass(list: List<Song>, slow: Boolean) {
                    coroutineScope {
                        for (s in list) {
                            launch {
                                workers.withPermit {
                                    if (stop.get() || !enabled(ctx)) return@withPermit
                                    if (!slow && guesses(s).isEmpty()) {
                                        synchronized(lock) { done.add(s.key); saveChecked(ctx, done) }
                                        tick()
                                        return@withPermit
                                    }
                                    val (m, ok) = look(s, slow)
                                    if (m == null && ok == 0) {
                                        // every source failed: a network problem, not a miss. Leave the song for the next run.
                                        if (netFails.incrementAndGet() >= 8) {
                                            stop.set(true)
                                            status = "Paused: cannot reach the online song databases. It will try again later."
                                        }
                                        return@withPermit
                                    }
                                    netFails.set(0)
                                    if (m != null) {
                                        // the cover downloads on its own, so this worker can start the next song right away
                                        outer.launch {
                                            val art = withContext(Dispatchers.IO) { CoverArt.download(ctx, m.releaseId, m.artUrl) } ?: ""
                                            onFix(s.id, m, art)
                                            synchronized(lock) { done.add(s.key); saveChecked(ctx, done) }
                                        }
                                        tick()
                                    } else if (!slow) {
                                        slowQueue.add(s) // second chance with the slower sources, after everything else
                                    } else {
                                        synchronized(lock) { miss[s.key] = System.currentTimeMillis(); saveMiss(ctx, miss) }
                                        tick()
                                    }
                                }
                            }
                        }
                    }
                }

                pass(todo, false)
                if (!stop.get() && enabled(ctx)) pass(slowQueue.toList(), true)
            }
        } finally {
            if (!stop.get()) status = ""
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
    var pickedArt by remember(song.id) { mutableStateOf("") }
    var saving by remember(song.id) { mutableStateOf(false) }
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val noMatches = stringResource(R.string.no_matches)
    val noNet = stringResource(R.string.no_internet)
    val unchanged = releaseId == null && pickedArt.isEmpty() && title.trim() == song.title &&
        artist.trim().ifEmpty { "Unknown artist" } == song.artist && album.trim().ifEmpty { song.album } == song.album

    ModalBottomSheet(
        onDismissRequest = { SongFixHost.song = null },
        sheetState = rememberBottomSheetState(SheetValue.Hidden),
        containerColor = Color(0xFF202020),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Art(if (pickedArt.isNotEmpty()) pickedArt else (releaseId?.let { CoverArt.url(it, 250) } ?: song.artUri), Modifier.size(64.dp))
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
                                val r = withContext(Dispatchers.IO) { SongLookup.searchAll(title, artist, song.durationMs) }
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
                            if (rid != null || pickedArt.isNotEmpty()) {
                                val got = withContext(Dispatchers.IO) { CoverArt.download(ctx, rid ?: "", pickedArt) }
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
                            releaseId = m.releaseId.ifEmpty { null }; pickedArt = m.artUrl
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
                if (AutoFix.status.isNotEmpty()) {
                    Text(AutoFix.status, Modifier.padding(horizontal = 20.dp, vertical = 4.dp), fontSize = 14.sp, color = PulsePink)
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
