package com.pulse.music

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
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
 * Online music (phase 3 of the feature spec): Audius discovery, search and streaming.
 * Nothing here touches the local library or the local player; if the network fails, only this tab shows an error.
 */

/** Keys come from the build: set the GitHub secret AUDIUS_API_KEY (free at https://api.audius.co/plans). Empty still works, with lower rate limits. Never use a bearer token or secret here. */
object ApiKeys {
    /** Read from the generated BuildConfig by name, so the app still builds (with no key) if that setting is missing. */
    val AUDIUS_API_KEY: String = try {
        Class.forName("com.pulse.music.BuildConfig").getField("AUDIUS_API_KEY").get(null) as? String ?: ""
    } catch (t: Throwable) { "" }
    const val APP_NAME = "PulseMusic"
}

/** One online result, normalised so more providers can be added later. */
data class OnlineTrack(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val artworkUrl: String,
    val source: String,
    val streamUrl: String,
    val genre: String
) {
    val mediaId: String get() = "${source.lowercase()}:$id"

    fun toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(mediaId)
        .setUri(streamUrl)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(source)
                .apply { if (artworkUrl.isNotEmpty()) setArtworkUri(Uri.parse(artworkUrl)) }
                .setIsPlayable(true)
                .build()
        )
        .build()
}

object AudiusClient {
    private const val BASE = "https://api.audius.co/v1"
    const val PAGE = 25

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun withKey(u: String): String {
        val key = if (ApiKeys.AUDIUS_API_KEY.isNotEmpty()) "&api_key=${enc(ApiKeys.AUDIUS_API_KEY)}" else ""
        return u + "&app_name=${enc(ApiKeys.APP_NAME)}" + key
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("Accept", "application/json")
            val code = c.responseCode
            if (code == 429) throw IOException("Audius is busy right now (rate limit). Try again in a minute.")
            if (code !in 200..299) throw IOException("Audius answered with error $code.")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun parse(body: String): List<OnlineTrack> {
        val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
        val out = ArrayList<OnlineTrack>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (!o.optBoolean("is_streamable", true)) continue // never show a button that cannot work
            val id = o.optString("id")
            if (id.isEmpty()) continue
            val art = o.optJSONObject("artwork")
            val image = art?.optString("480x480")?.takeIf { it.isNotEmpty() } ?: art?.optString("150x150") ?: ""
            out.add(
                OnlineTrack(
                    id = id,
                    title = o.optString("title").ifEmpty { "Unknown title" },
                    artist = o.optJSONObject("user")?.optString("name")?.ifEmpty { null } ?: "Unknown artist",
                    durationMs = o.optLong("duration", 0L) * 1000L,
                    artworkUrl = image,
                    source = "Audius",
                    streamUrl = withKey("$BASE/tracks/$id/stream?x=1"),
                    genre = o.optString("genre")
                )
            )
        }
        return out
    }

    suspend fun trending(offset: Int): List<OnlineTrack> = withContext(Dispatchers.IO) {
        parse(get(withKey("$BASE/tracks/trending?time=week&limit=$PAGE&offset=$offset")))
    }

    suspend fun search(query: String, offset: Int): List<OnlineTrack> = withContext(Dispatchers.IO) {
        parse(get(withKey("$BASE/tracks/search?query=${enc(query)}&limit=$PAGE&offset=$offset")))
    }
}

/** Lives outside the pager so scrolling to another tab does not throw the results away. */
object OnlineStore {
    var tracks by mutableStateOf(emptyList<OnlineTrack>())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var endReached by mutableStateOf(false)
    /** Empty = trending. */
    var query by mutableStateOf("")

    private var offset = 0

    suspend fun load(newQuery: String?) {
        if (loading) return
        if (newQuery != null) {
            query = newQuery
            tracks = emptyList()
            offset = 0
            endReached = false
        } else if (endReached) return
        loading = true
        error = null
        try {
            val page = if (query.isEmpty()) AudiusClient.trending(offset) else AudiusClient.search(query, offset)
            val seen = tracks.map { it.mediaId }.toSet()
            tracks = tracks + page.filter { it.mediaId !in seen }
            offset += AudiusClient.PAGE
            if (page.isEmpty()) endReached = true
        } catch (t: Throwable) {
            error = if (t is IOException && t.message?.startsWith("Audius") == true) t.message
            else "Can't reach online music. Check your connection. Your own songs still work offline."
        } finally {
            loading = false
        }
    }
}

private val OnlineChips = listOf(
    "Trending" to "", "Afrobeats" to "afrobeats", "Amapiano" to "amapiano", "Zambian" to "zambian",
    "Gospel" to "gospel", "Hip-Hop" to "hip hop", "R&B" to "r&b", "Pop" to "pop", "Dance" to "dance",
    "Electronic" to "electronic", "Rock" to "rock", "Jazz" to "jazz"
)

private fun fmtOnline(ms: Long): String {
    if (ms <= 0) return ""
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun AudiusSection(vm: PlayerVM) {
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf(OnlineStore.query) }
    val tracks = OnlineStore.tracks
    val currentId = vm.current?.mediaId

    LaunchedEffect(Unit) { if (OnlineStore.tracks.isEmpty() && !OnlineStore.loading) OnlineStore.load("") }

    fun run(q: String) { scope.launch { OnlineStore.load(q.trim()) } }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            placeholder = { Text("Search song, artist or album") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { run(text) }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(OnlineChips) { (label, q) ->
                val sel = OnlineStore.query == q
                Text(
                    label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = if (sel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(if (sel) PulsePink else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { text = q; run(q) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxSize()) {
            when {
                tracks.isEmpty() && OnlineStore.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = PulsePink)
                tracks.isEmpty() && OnlineStore.error != null -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(OnlineStore.error ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { run(OnlineStore.query) }) { Text("Try again", color = PulsePink) }
                }
                tracks.isEmpty() -> Text("No results. Try another search.", Modifier.align(Alignment.Center).padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(tracks, key = { _, t -> t.mediaId }) { i, t ->
                        // near the end: load the next page (no scanning of the whole catalogue)
                        if (i >= tracks.size - 5) LaunchedEffect(tracks.size) { OnlineStore.load(null) }
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.playOnline(tracks.map { it.toMediaItem() }, i) }.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                                if (t.artworkUrl.isNotEmpty()) AsyncImage(t.artworkUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
                                    color = if (t.mediaId == currentId) PulsePink else MaterialTheme.colorScheme.onSurface)
                                Text(
                                    listOf(t.artist, t.source, fmtOnline(t.durationMs)).filter { it.isNotEmpty() }.joinToString(" · "),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            when {
                                OnlineStore.loading -> CircularProgressIndicator(Modifier.size(24.dp), color = PulsePink, strokeWidth = 2.dp)
                                OnlineStore.error != null -> TextButton(onClick = { scope.launch { OnlineStore.load(null) } }) { Text("Couldn't load more. Tap to retry", color = PulsePink) }
                                else -> Text("Powered by Audius", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The Online tab: pick a source. Audius plays inside Pulse; YouTube opens in YouTube. */
@Composable
fun OnlineTab(vm: PlayerVM) {
    var source by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Audius", "YouTube").forEachIndexed { i, name ->
                val sel = source == i
                Text(
                    name, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    color = if (sel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(if (sel) PulsePink else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { source = i }
                        .padding(horizontal = 18.dp, vertical = 8.dp)
                )
            }
        }
        if (source == 0) AudiusSection(vm) else YouTubeSection()
    }
}
