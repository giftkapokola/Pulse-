package com.giftkapokola.pulsemusic

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---- tab order: For you, Songs, Playlists, Videos, Albums, ... (page index -> tab id) -------------------

/** Pager page index -> tab id. Ids: 0 For you, 1 Songs, 2 Albums, 3 Artists, 4 Playlists, 5 Folders, 6 Genres, 7 QuotesNova, 8 Cloud, 9 Videos. */
val TAB_ORDER = listOf(0, 1, 4, 9, 2, 3, 5, 6, 7, 8)

/** Fine concentric rings on a record. */
fun Modifier.vinylGrooves(): Modifier = this.drawBehind {
    val r = size.minDimension / 2f
    for (k in 0..4) {
        drawCircle(
            Color.White.copy(alpha = 0.07f), radius = r * (0.55f + k * 0.09f), center = center,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f)
        )
    }
}

// ---- compact rows ---------------------------------------------------------------------------------------

object RowDensity {
    var compact by mutableStateOf(false)
        private set

    fun load(ctx: Context) {
        compact = ctx.applicationContext.getSharedPreferences("pulse_rows", Context.MODE_PRIVATE).getBoolean("compact", false)
    }

    fun set(ctx: Context, value: Boolean) {
        compact = value
        ctx.applicationContext.getSharedPreferences("pulse_rows", Context.MODE_PRIVATE).edit().putBoolean("compact", value).apply()
    }
}

/** True while the music is playing, so the current song's bars move and stop when paused. */
val LocalIsPlaying = compositionLocalOf { false }

/** Three little bars that bounce while [playing], and rest low when paused. */
@Composable
fun PlayingBars(playing: Boolean, modifier: Modifier = Modifier, color: Color = PulsePink) {
    val t = rememberInfiniteTransition(label = "bars")
    val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(560, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    val c by t.animateFloat(0.2f, 1f, infiniteRepeatable(tween(340, easing = LinearEasing), RepeatMode.Reverse), label = "c")
    Canvas(modifier) {
        val gap = size.width * 0.12f
        val w = (size.width - gap * 2) / 3f
        val hs = if (playing) listOf(a, b, c) else listOf(0.3f, 0.3f, 0.3f)
        hs.forEachIndexed { i, f ->
            val h = size.height * f
            drawRoundRect(color, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(w / 2f))
        }
    }
}

// ---- videos ---------------------------------------------------------------------------------------------

class VideoItem(val id: Long, val title: String, val durationMs: Long, val size: Long, val uri: Uri)

private fun loadVideos(ctx: Context): List<VideoItem> {
    val out = ArrayList<VideoItem>()
    val proj = arrayOf(
        MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE
    )
    try {
        ctx.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null, MediaStore.Video.Media.DATE_ADDED + " DESC"
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: c.getString(2).orEmpty()
                out.add(
                    VideoItem(
                        id, title, c.getLong(3), c.getLong(4),
                        Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id.toString())
                    )
                )
            }
        }
    } catch (t: Throwable) { }
    return out
}

private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, sec) else String.format("%d:%02d", m, sec)
}

private fun sizeText(b: Long): String = when {
    b >= 1_000_000_000L -> String.format("%.1f GB", b / 1_000_000_000.0)
    b >= 1_000_000L -> String.format("%.0f MB", b / 1_000_000.0)
    else -> String.format("%.0f KB", b / 1000.0)
}

@Suppress("DEPRECATION")
@Composable
private fun VideoThumb(v: VideoItem, modifier: Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, v.id) {
        value = withContext(Dispatchers.IO) {
            try {
                val b = if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.loadThumbnail(v.uri, android.util.Size(320, 180), null)
                else MediaStore.Video.Thumbnails.getThumbnail(ctx.contentResolver, v.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
                b?.asImageBitmap()
            } catch (t: Throwable) { null }
        }
    }
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF1E1E1E)), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Filled.Movie, null, tint = Color.White.copy(alpha = 0.4f))
        Text(
            clock(v.durationMs), fontSize = 10.sp, color = Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(4.dp))
                .background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

@Composable
fun VideosTab(vm: PlayerVM, q: String) {
    val ctx = LocalContext.current
    val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var videos by remember { mutableStateOf<List<VideoItem>?>(null) }
    var open by remember { mutableStateOf<VideoItem?>(null) }
    LaunchedEffect(granted) { if (granted) videos = withContext(Dispatchers.IO) { loadVideos(ctx) } }

    if (!granted) {
        Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Icons.Filled.Movie, null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(12.dp))
            Text("Allow access to your videos to watch them here.", color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { launcher.launch(perm) }, colors = ButtonDefaults.buttonColors(containerColor = PulsePink)) { Text("Allow", color = Color.White) }
        }
        return
    }
    val all = videos
    if (all == null) {
        Text("Loading videos\u2026", Modifier.padding(24.dp), color = Color.White.copy(alpha = 0.6f))
        return
    }
    val list = if (q.isBlank()) all else all.filter { it.title.contains(q, ignoreCase = true) }
    if (list.isEmpty()) {
        Text(if (all.isEmpty()) "No videos found on this phone." else "No videos match your search.", Modifier.padding(24.dp), color = Color.White.copy(alpha = 0.6f))
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(list, key = { it.id }) { v ->
            Row(
                Modifier.fillMaxWidth().clickable { open = v }.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VideoThumb(v, Modifier.width(112.dp).height(64.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, color = Color.White)
                    Spacer(Modifier.height(2.dp))
                    Text(clock(v.durationMs) + " \u00B7 " + sizeText(v.size), fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))
                }
            }
        }
        item { Spacer(Modifier.height(120.dp)) }
    }
    open?.let { VideoPlayerDialog(vm, it) { open = null } }
}

@Composable
private fun VideoPlayerDialog(vm: PlayerVM, v: VideoItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val player = remember(v.id) {
        ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(v.uri)); prepare(); playWhenReady = true }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(v.id) { if (vm.isPlaying) vm.togglePlay() } // the music pauses while a video plays
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { c -> PlayerView(c).apply { this.player = player; useController = true; keepScreenOn = true } },
                modifier = Modifier.fillMaxSize()
            )
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding()) {
                Icon(Icons.Filled.Close, "Close", tint = Color.White)
            }
        }
    }
}
