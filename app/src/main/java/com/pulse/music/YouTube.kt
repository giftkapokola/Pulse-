package com.pulse.music

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * YouTube discovery (phase 5 of the feature spec). Videos are found with the official YouTube Data API
 * and opened in YouTube itself (its app or the browser). Pulse never extracts audio, never downloads,
 * and never plays YouTube inside its own queue or in the background.
 */

object YouTubeKey {
    /** Read from the generated BuildConfig by name; empty if the YOUTUBE_API_KEY secret was not set. */
    val value: String = try {
        Class.forName("com.pulse.music.BuildConfig").getField("YOUTUBE_API_KEY").get(null) as? String ?: ""
    } catch (t: Throwable) { "" }.trim()
}

data class YouTubeVideo(val id: String, val title: String, val channel: String, val thumb: String, val durationMs: Long)

object YouTubeClient {
    private const val BASE = "https://www.googleapis.com/youtube/v3"
    const val PAGE = 25

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun get(url: String): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            val code = c.responseCode
            if (code !in 200..299) {
                // Google explains the problem in the body: show it instead of guessing
                val body = try { c.errorStream?.bufferedReader()?.use { it.readText() } ?: "" } catch (t: Throwable) { "" }
                val err = try { JSONObject(body).optJSONObject("error") } catch (t: Throwable) { null }
                val reason = err?.optJSONArray("errors")?.optJSONObject(0)?.optString("reason") ?: ""
                val msg = err?.optString("message") ?: ""
                if (reason == "quotaExceeded" || reason == "dailyLimitExceeded") throw IOException("YouTube search is out of quota for today. Try again tomorrow.")
                throw IOException("YouTube error $code" + (if (reason.isNotEmpty()) " ($reason)" else "") + (if (msg.isNotEmpty()) ": ${msg.take(160)}" else "."))
            }
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }

    /** "PT3M45S" -> milliseconds. */
    private fun iso(d: String): Long {
        val m = Regex("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").matchEntire(d) ?: return 0L
        val (h, mi, s) = m.destructured
        return ((h.toLongOrNull() ?: 0) * 3600 + (mi.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)) * 1000
    }

    private fun thumbOf(sn: JSONObject): String {
        val t = sn.optJSONObject("thumbnails") ?: return ""
        return (t.optJSONObject("medium") ?: t.optJSONObject("default"))?.optString("url") ?: ""
    }

    /** Popular music videos for the phone's country. Costs 1 quota unit (search costs 100). */
    suspend fun popular(region: String, pageToken: String?): Pair<List<YouTubeVideo>, String?> = withContext(Dispatchers.IO) {
        var u = "$BASE/videos?part=snippet,contentDetails&chart=mostPopular&videoCategoryId=10&maxResults=$PAGE&key=${enc(YouTubeKey.value)}"
        if (region.length == 2) u += "&regionCode=${enc(region)}"
        if (pageToken != null) u += "&pageToken=${enc(pageToken)}"
        val o = try { get(u) } catch (e: IOException) {
            // some countries have no popular chart: fall back to the worldwide one
            if (region.length == 2 && !(e.message ?: "").contains("quota")) get(u.replace("&regionCode=${enc(region)}", "")) else throw e
        }
        val arr = o.optJSONArray("items")
        val out = ArrayList<YouTubeVideo>()
        if (arr != null) for (i in 0 until arr.length()) {
            val v = arr.optJSONObject(i) ?: continue
            val sn = v.optJSONObject("snippet") ?: continue
            out.add(YouTubeVideo(v.optString("id"), sn.optString("title"), sn.optString("channelTitle"), thumbOf(sn),
                iso(v.optJSONObject("contentDetails")?.optString("duration") ?: "")))
        }
        out to o.optString("nextPageToken").ifEmpty { null }
    }

    suspend fun search(query: String, pageToken: String?): Pair<List<YouTubeVideo>, String?> = withContext(Dispatchers.IO) {
        var u = "$BASE/search?part=snippet&type=video&videoCategoryId=10&maxResults=$PAGE&q=${enc(query)}&key=${enc(YouTubeKey.value)}"
        if (pageToken != null) u += "&pageToken=${enc(pageToken)}"
        val o = get(u)
        val arr = o.optJSONArray("items")
        val out = ArrayList<YouTubeVideo>()
        if (arr != null) for (i in 0 until arr.length()) {
            val v = arr.optJSONObject(i) ?: continue
            val id = v.optJSONObject("id")?.optString("videoId") ?: continue
            val sn = v.optJSONObject("snippet") ?: continue
            out.add(YouTubeVideo(id, sn.optString("title"), sn.optString("channelTitle"), thumbOf(sn), 0L))
        }
        out to o.optString("nextPageToken").ifEmpty { null }
    }
}

/** Kept outside the pager so results survive a tab switch. */
object YouTubeStore {
    var videos by mutableStateOf(emptyList<YouTubeVideo>())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    private var next: String? = null
    private var more = true

    suspend fun load(region: String, newQuery: String?) {
        if (loading) return
        if (YouTubeKey.value.isEmpty()) { error = "YouTube is not set up yet. Add the YOUTUBE_API_KEY secret and rebuild."; return }
        if (newQuery != null) { query = newQuery; videos = emptyList(); next = null; more = true }
        else if (!more) return
        loading = true
        error = null
        try {
            val (page, token) = if (query.isEmpty()) YouTubeClient.popular(region, next) else YouTubeClient.search(query, next)
            val seen = videos.map { it.id }.toSet()
            videos = videos + page.filter { it.id !in seen }
            next = token
            if (token == null) more = false
        } catch (t: Throwable) {
            error = if (t is IOException && t.message?.startsWith("YouTube") == true) t.message
            else "Can't reach YouTube. Check your connection. Your own songs still work offline."
        } finally {
            loading = false
        }
    }
}

private fun fmtYt(ms: Long): String {
    if (ms <= 0) return ""
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun YouTubeSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val region = ctx.resources.configuration.locales[0].country
    var text by rememberSaveable { mutableStateOf(YouTubeStore.query) }
    val videos = YouTubeStore.videos

    LaunchedEffect(Unit) { if (YouTubeStore.videos.isEmpty() && !YouTubeStore.loading && YouTubeStore.error == null) YouTubeStore.load(region, "") }
    fun run(q: String) { scope.launch { YouTubeStore.load(region, q.trim()) } }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            placeholder = { Text("Search YouTube music") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { run(text) }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Text(
            "Opens in YouTube. Songs from YouTube can't be downloaded or played in the Pulse queue.",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
        )
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxSize()) {
            when {
                videos.isEmpty() && YouTubeStore.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = PulsePink)
                videos.isEmpty() && YouTubeStore.error != null -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(YouTubeStore.error ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { run(YouTubeStore.query) }) { Text("Try again", color = PulsePink) }
                }
                videos.isEmpty() -> Text("No results. Try another search.", Modifier.align(Alignment.Center).padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(videos, key = { _, v -> v.id }) { i, v ->
                        if (i >= videos.size - 5) LaunchedEffect(videos.size) { YouTubeStore.load(region, null) }
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                try {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${v.id}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                } catch (t: Throwable) { }
                            }.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(width = 88.dp, height = 50.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                                if (v.thumb.isNotEmpty()) AsyncImage(v.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(
                                    listOf(v.channel, "YouTube", fmtYt(v.durationMs)).filter { it.isNotEmpty() }.joinToString(" · "),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            when {
                                YouTubeStore.loading -> CircularProgressIndicator(Modifier.size(24.dp), color = PulsePink, strokeWidth = 2.dp)
                                YouTubeStore.error != null -> TextButton(onClick = { scope.launch { YouTubeStore.load(region, null) } }) { Text("Couldn't load more. Tap to retry", color = PulsePink) }
                            }
                        }
                    }
                }
            }
        }
    }
}
