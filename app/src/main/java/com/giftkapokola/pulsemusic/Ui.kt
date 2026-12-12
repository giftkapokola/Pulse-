package com.giftkapokola.pulsemusic

import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.util.Size
import android.os.Build
import android.media.MediaMetadataRetriever
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.content.Context
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.foundation.combinedClickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Edit
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import java.util.Locale

// ---- small helpers -----------------------------------------------------------------------------------

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

private val MediaItem.titleText: String get() = mediaMetadata.title?.toString().orEmpty()
private val MediaItem.artistText: String get() = mediaMetadata.artist?.toString().orEmpty()

@Composable
fun Art(model: Any?, modifier: Modifier, radius: Dp = 10.dp) {
    Box(
        modifier.clip(RoundedCornerShape(radius))
            .background(Brush.verticalGradient(listOf(Color(0xFF5E7BFF), Color(0xFF4DA8FF)))),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Filled.MusicNote, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.fillMaxSize(0.6f))
        if (model != null) {
            AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Keys of songs that have lyrics, so every list can show the "Lyric" badge. */
val LocalLyricKeys = compositionLocalOf<Set<String>> { emptySet() }

/** The sharpest cover we can get: the picture inside the file, then a big thumbnail, then the small one. */
private fun loadBigArt(ctx: Context, uri: Uri): Bitmap? {
    try {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            val b = r.embeddedPicture
            if (b != null) {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(b, 0, b.size, o)
                var s = 1
                while (o.outWidth / s > 1600 && o.outWidth > 0) s *= 2
                val bmp = BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = s })
                if (bmp != null) return bmp
            }
        } finally {
            r.release()
        }
    } catch (t: Throwable) { }
    if (Build.VERSION.SDK_INT >= 29) {
        try { return ctx.contentResolver.loadThumbnail(uri, Size(1080, 1080), null) } catch (t: Throwable) { }
    }
    return null
}

/** A colour from the cover: the most saturated, bright pixels win; then darkened so white text stays readable. */
private fun dominantColor(ctx: Context, song: Song): Color? {
    try {
        val bmp: Bitmap? = if (song.artOverride.isNotEmpty())
            BitmapFactory.decodeFile(Uri.parse(song.artOverride).path ?: "", BitmapFactory.Options().apply { inSampleSize = 4 })
        else loadBigArt(ctx, song.uri)
        if (bmp == null) return null
        val small = Bitmap.createScaledBitmap(bmp, 24, 24, true)
        var r = 0.0; var g = 0.0; var b = 0.0; var total = 0.0
        var ar = 0.0; var ag = 0.0; var ab = 0.0
        val hsv = FloatArray(3)
        for (x in 0 until 24) for (y in 0 until 24) {
            val p = small.getPixel(x, y)
            val pr = android.graphics.Color.red(p); val pg = android.graphics.Color.green(p); val pb = android.graphics.Color.blue(p)
            ar += pr; ag += pg; ab += pb
            android.graphics.Color.RGBToHSV(pr, pg, pb, hsv)
            val w = (hsv[1] * hsv[2]).toDouble() + 0.001
            r += pr * w; g += pg * w; b += pb * w; total += w
        }
        if (total <= 0.0) return null
        val col = android.graphics.Color.rgb((r / total).toInt(), (g / total).toInt(), (b / total).toInt())
        android.graphics.Color.colorToHSV(col, hsv)
        if (hsv[1] < 0.08f) { // a grey cover: use the plain average
            val n = 24 * 24
            android.graphics.Color.colorToHSV(android.graphics.Color.rgb((ar / n).toInt(), (ag / n).toInt(), (ab / n).toInt()), hsv)
        }
        hsv[2] = minOf(hsv[2], 0.55f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    } catch (t: Throwable) { return null }
}

@Composable
private fun rememberBigArt(vm: PlayerVM): Any? {
    val ctx = LocalContext.current.applicationContext
    val item = vm.current
    val id = item?.mediaId
    val song = remember(id, vm.songs) { vm.songs.firstOrNull { it.id.toString() == id } }
    val fallback: Any? = song?.artUri ?: item?.mediaMetadata?.artworkUri
    var model by remember(id, song?.artOverride) { mutableStateOf(fallback) }
    LaunchedEffect(id, song?.artOverride) {
        if (song == null || song.artOverride.isNotEmpty()) return@LaunchedEffect // a downloaded cover is already sharp
        val bmp = withContext(Dispatchers.IO) { loadBigArt(ctx, song.uri) }
        if (bmp != null) model = bmp
    }
    return model
}

// ---- entry: permission, then the app ------------------------------------------------------------------

@Composable
fun Root(vm: PlayerVM) {
    val ctx = LocalContext.current
    val rootView = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(vm.hideNav) { applyNavBar(rootView, vm.hideNav) }
    var granted by remember { mutableStateOf(hasAudioPermission(ctx)) }
    // New installs (no music permission yet, welcome never shown) get the welcome and permissions screen first.
    var welcomeDone by remember { mutableStateOf(Onboarding.welcomeDone(ctx) || granted) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasAudioPermission(ctx)
    }
    LaunchedEffect(granted) { if (granted) vm.refresh() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (!welcomeDone) {
            WelcomeFlow { welcomeDone = true; granted = hasAudioPermission(ctx) }
        } else if (!granted) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Filled.LibraryMusic, null, modifier = Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(16.dp))
                Text("Pulse Music", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.allow_access_msg),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = { launcher.launch(requestedPermissions()) }) { Text(stringResource(R.string.allow_access)) }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                }) { Text(stringResource(R.string.open_app_settings)) }
            }
        } else {
            CompositionLocalProvider(LocalLyricKeys provides vm.lyricKeys, LocalIsPlaying provides vm.isPlaying) { Shell(vm) }
            if (!Tour.active) UpdatePrompt()   // never on top of the feature tour
        }
    }
}

private data class Detail(val kind: Int, val key: String) // 0 album (key = album id), 1 artist, 2 playlist, 3 folder, 4 genre, 5 auto playlist

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Shell(vm: PlayerVM) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // The tabs are pages of a pager: swiping slides them, tapping a tab name animates there.
    val pagerState = rememberPagerState(initialPage = tab, pageCount = { TAB_ORDER.size })
    val tabScope = rememberCoroutineScope()
    LaunchedEffect(pagerState) { snapshotFlow { pagerState.currentPage }.collect { tab = it } }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    val sortCtx = LocalContext.current
    val sortPrefs = remember { Prefs(sortCtx.applicationContext) }
    var sortBy by remember { mutableIntStateOf(sortPrefs.sortBy.coerceIn(0, 4)) }
    var ascending by remember { mutableStateOf(sortPrefs.sortAsc) }
    var showSort by remember { mutableStateOf(false) }
    var detailKind by rememberSaveable { mutableIntStateOf(-1) }
    var detailKey by rememberSaveable { mutableStateOf("") }
    val detail: Detail? = if (detailKind >= 0) Detail(detailKind, detailKey) else null
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    // "Open Now Playing when a song starts": open the player each time a new request arrives (not again after a rotation)
    var handledNowPlaying by remember { mutableStateOf(vm.nowPlayingRequest) }
    LaunchedEffect(vm.nowPlayingRequest) {
        if (vm.nowPlayingRequest != handledNowPlaying) {
            handledNowPlaying = vm.nowPlayingRequest
            showPlayer = true
        }
    }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showMe by rememberSaveable { mutableStateOf(false) }
    var pickSong by remember { mutableStateOf<Song?>(null) }

    BackHandler(enabled = showPlayer) { showPlayer = false }
    BackHandler(enabled = !showPlayer && showMe) { showMe = false }
    BackHandler(enabled = !showPlayer && !showMe && searching) { query = ""; searching = false }
    BackHandler(enabled = !showPlayer && !showMe && detail != null) { detailKind = -1 }
    val (styleWash, styleFade) = headerBrushes(vm.style)
    val coverCtx = LocalContext.current.applicationContext
    val coverId = vm.current?.mediaId
    LaunchedEffect(coverId, vm.songs) {
        val song = vm.currentSong()
        vm.coverColor = if (song == null) null else withContext(Dispatchers.IO) { dominantColor(coverCtx, song) }
    }
    val cc = vm.coverColor
    val washBrush: Brush = if (cc != null && vm.coverHeader) Brush.verticalGradient(listOf(cc, cc.copy(alpha = 0.35f))) else styleWash
    val fadeBrush: Brush = if (cc != null && vm.coverHeader) SolidColor(Color.Transparent) else styleFade

    val songsState = rememberLazyListState()
    var controlsShown by remember { mutableStateOf(true) }
    val atTop by remember {
        derivedStateOf { songsState.firstVisibleItemIndex == 0 && songsState.firstVisibleItemScrollOffset == 0 }
    }
    LaunchedEffect(atTop) { if (atTop) controlsShown = true }
    val hideOnScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -8f) controlsShown = false      // scrolling down the list
                else if (available.y > 8f) controlsShown = true   // scrolling back up
                return Offset.Zero
            }
        }
    }

    val q = query.trim().lowercase()
    val visibleSongs = remember(vm.songs, q, ascending, sortBy) {
        val base = if (q.isEmpty()) vm.songs else vm.songs.filter {
            it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) || it.album.lowercase().contains(q)
        }
        val cmp: Comparator<Song> = when (sortBy) {
            1 -> compareBy<Song>({ it.artist.lowercase() }, { it.title.lowercase() })
            2 -> compareBy<Song>({ it.album.lowercase() }, { it.track }, { it.title.lowercase() })
            3 -> compareBy<Song>({ it.durationMs }, { it.title.lowercase() })
            4 -> compareBy<Song>({ it.dateAdded }, { it.title.lowercase() })
            else -> compareBy<Song> { it.title.lowercase() }
        }
        val sorted = base.sortedWith(cmp)
        if (ascending) sorted else sorted.reversed()
    }

    // On the home tabs the mini player floats over the list (like Muso); other screens keep it in the bottom bar.
    val homeScreen = !showMe && !searching && detail == null
    // the floating mini player reports its own height (nav bar included), and the lists leave exactly that much room
    var miniPx by remember { mutableIntStateOf(0) }
    val miniInset = if (homeScreen) with(androidx.compose.ui.platform.LocalDensity.current) { miniPx.toDp() } else 0.dp

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = AppBg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!homeScreen) Column(Modifier.navigationBarsPadding()) {
                    if (vm.current != null) MiniPlayer(vm, onOpen = { showPlayer = true }, onQueue = { showQueue = true })
                }
            }
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize().nestedScroll(hideOnScroll)) {
                val d = detail
                // Pages fade and slide a little instead of cutting: Home <-> Me, Search and the album / artist / playlist pages.
                val screenKind = if (showMe) 1 else if (searching) 2 else if (d != null) 3 else 0
                AnimatedContent(
                    targetState = ScreenTarget(screenKind, d),
                    modifier = Modifier.fillMaxSize(),
                    contentKey = { it.kind },
                    label = "screen",
                    transitionSpec = {
                        val spec = if (targetState.kind != 0) {
                            (slideInHorizontally(androidx.compose.animation.core.tween(260)) { it / 8 } + fadeIn(androidx.compose.animation.core.tween(240))) togetherWith
                                fadeOut(androidx.compose.animation.core.tween(120))
                        } else {
                            fadeIn(androidx.compose.animation.core.tween(240)) togetherWith
                                (slideOutHorizontally(androidx.compose.animation.core.tween(220)) { it / 8 } + fadeOut(androidx.compose.animation.core.tween(180)))
                        }
                        spec.using(SizeTransform(clip = false))
                    }
                ) { cur ->
                when (cur.kind) {
                1 -> {
                    MeScreen(vm, onBack = { showMe = false })
                }
                2 -> {
                    SearchScreen(
                        vm, query, { query = it }, visibleSongs, onClose = { query = ""; searching = false }, onAdd = { pickSong = it },
                        onOpenAlbum = { query = ""; searching = false; detailKind = 0; detailKey = it.toString() },
                        onOpenArtist = { query = ""; searching = false; detailKind = 1; detailKey = it },
                        onOpenPlaylist = { query = ""; searching = false; detailKind = 2; detailKey = it },
                        onOpenGenre = { query = ""; searching = false; detailKind = 4; detailKey = it }
                    )
                }
                3 -> {
                    val dd = cur.detail
                    if (dd != null) Column(Modifier.statusBarsPadding().fillMaxSize()) {
                        DetailScreen(vm, dd, onBack = { detailKind = -1 }, onAdd = { pickSong = it }, onRenamed = { detailKey = it })
                    }
                }
                else -> Column(Modifier.fillMaxSize()) {
                    // gradient header: title, search, tabs, play / shuffle / count / sort
                    Column(Modifier.fillMaxWidth().background(washBrush).background(fadeBrush).statusBarsPadding().padding(bottom = 0.dp)) {
                        run {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Pulse", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Music", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
                                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.25f)).padding(horizontal = 9.dp, vertical = 2.dp)
                                )
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { searching = true }, modifier = Modifier.tourTarget("search")) { Icon(Icons.Outlined.Search, "Search", tint = Color.White, modifier = Modifier.size(24.dp)) }
                                IconButton(onClick = { showMe = true }, modifier = Modifier.tourTarget("me")) { Icon(Icons.Outlined.AccountCircle, "Me", tint = Color.White, modifier = Modifier.size(26.dp)) }
                            }
                        }
                        HeaderTabs(tab) { page -> detailKind = -1; tabScope.launch { pagerState.animateScrollToPage(page) } }
                        AnimatedVisibility(
                            visible = tab == 1 && vm.songs.isNotEmpty() && controlsShown,
                            enter = expandVertically(), exit = shrinkVertically()
                        ) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 0.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(30.dp).border(1.5.dp, Color.White, CircleShape).clip(CircleShape)
                                        .clickable(enabled = visibleSongs.isNotEmpty()) { vm.play(visibleSongs, 0) },
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Filled.PlayArrow, "Play all", tint = Color.White, modifier = Modifier.size(20.dp)) }
                                Spacer(Modifier.width(14.dp))
                                IconButton(onClick = { if (visibleSongs.isNotEmpty()) vm.shuffleAll(visibleSongs) }) {
                                    Icon(Icons.Outlined.Shuffle, "Shuffle", tint = Color.White, modifier = Modifier.size(22.dp))
                                }
                                Spacer(Modifier.weight(1f))
                                Text(
                                    stringResource(R.string.songs_count, visibleSongs.size),
                                    fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = Color.White.copy(alpha = 0.75f)
                                )
                                IconButton(onClick = { showSort = true }) {
                                    Icon(Icons.Outlined.SwapVert, "Sort", tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(22.dp))
                                }
                            }
                        }
                    }
                    if (!vm.loaded) {
                        Text(stringResource(R.string.loading_music), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (vm.songs.isEmpty() && TAB_ORDER.getOrNull(tab) !in listOf(8, 9)) {
                        Text(
                            stringResource(R.string.no_music),
                            Modifier.padding(24.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        // swipe left / right: the pages slide with your finger
                        androidx.compose.runtime.CompositionLocalProvider(LocalMiniInset provides miniInset) {
                        HorizontalPager(pagerState, Modifier.fillMaxSize()) { page ->
                            when (TAB_ORDER[page]) {
                                9 -> Box(Modifier.padding(bottom = miniInset)) { VideosTab(vm, q) }
                                0 -> ForYouTab(vm, onAdd = { pickSong = it })
                                1 -> SongsTab(vm, visibleSongs, songsState, onAdd = { pickSong = it })
                                2 -> AlbumsTab(vm, q) { detailKind = 0; detailKey = it.toString() }
                                3 -> ArtistsTab(vm, q) { detailKind = 1; detailKey = it }
                                4 -> PlaylistsTab(vm, { detailKind = 5; detailKey = it }, { detailKind = 6; detailKey = it }) { detailKind = 2; detailKey = it }
                                5 -> FoldersTab(vm, q) { detailKind = 3; detailKey = it }
                                6 -> GenresTab(vm, q) { detailKind = 4; detailKey = it }
                                7 -> Box(Modifier.padding(bottom = miniInset)) { QuotesNovaTab() }
                                else -> Box(Modifier.padding(bottom = miniInset)) { DrivePage(vm) }
                            }
                        }
                        }
                    }
                }
                }
                }
            }
        }

        if (homeScreen) {
            Box(Modifier.align(Alignment.BottomCenter).onSizeChanged { miniPx = it.height }.navigationBarsPadding().tourTarget("mini")) {
                if (vm.current != null) MiniPlayer(vm, onOpen = { showPlayer = true }, onQueue = { showQueue = true })
            }
        }

        AnimatedVisibility(
            visible = showPlayer,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            PlayerScreen(vm) { showPlayer = false }
        }

        // points at tabs and buttons; only while the plain home screen is showing
        if (homeScreen && !showPlayer && !showQueue && vm.loaded && !SelectionHost.active) {
            FeatureTour(hasMiniPlayer = vm.current != null)
        }

        RuleEditorHost.open?.let { draft ->
            Surface(Modifier.fillMaxSize(), color = AppBg) {
                RuleEditorScreen(vm, draft, RuleEditorHost.oldName) { RuleEditorHost.close() }
            }
        }
        if (FixSongsHost.open) {
            Surface(Modifier.fillMaxSize(), color = AppBg) { FixSongsScreen(vm) { FixSongsHost.open = false } }
        }
    }

    if (showSort) {
        SortSheet(
            sortBy, ascending,
            onBy = { sortBy = it; sortPrefs.sortBy = it },
            onAsc = { ascending = it; sortPrefs.sortAsc = it },
            onClose = { showSort = false }
        )
    }
    if (SelectionHost.active) {
        Box(Modifier.fillMaxWidth()) { SelectionBar(vm, visibleSongs) }
    }
    SongFixHost.song?.let { SongFixSheet(vm, it) }
    TagEditorHost.song?.let { TagEditorSheet(vm, it) }
    DetailsHost.song?.let { SongDetailsDialog(vm, it) { DetailsHost.song = null } }
    if (showQueue) QueueDialog(vm) { showQueue = false }
    val song = pickSong
    if (song != null) AddToPlaylistDialog(vm, song) { pickSong = null }
}

// ---- lists ---------------------------------------------------------------------------------------------

@Composable
private fun menuFor(vm: PlayerVM, song: Song, onAdd: (Song) -> Unit, extra: List<Pair<String, () -> Unit>> = emptyList()): List<Pair<String, () -> Unit>> {
    val ctx = LocalContext.current
    return listOf<Pair<String, () -> Unit>>(
        stringResource(R.string.menu_play_next) to { vm.playNext(song) },
        stringResource(R.string.menu_add_queue) to { vm.addToQueue(song) },
        stringResource(R.string.menu_add_playlist) to { onAdd(song) },
        stringResource(R.string.edit_song) to { SongFixHost.song = song },
        "Edit tags (in file)" to { TagEditorHost.song = song },
        (if (vm.isFavorite(song)) "Remove from favorites" else "Add to favorites") to { vm.toggleFavorite(song) },
        "Song details" to { DetailsHost.song = song },
        "Share" to { shareSong(ctx, song) },
        "Set as ringtone" to { setRingtone(ctx, song) }
    ) + extra
}

object DetailsHost { var song by mutableStateOf<Song?>(null) }

/** Which full page is showing (0 Home, 1 Me, 2 Search, 3 detail). The detail travels with it so the old page can finish animating out. */
private data class ScreenTarget(val kind: Int, val detail: Detail?)

/** The songs picked by long-pressing a row. While any are picked, taps add / remove songs instead of playing. */
object SelectionHost {
    var ids by mutableStateOf<Set<Long>>(emptySet())
    val active: Boolean get() = ids.isNotEmpty()
    fun toggle(id: Long) { ids = if (id in ids) ids - id else ids + id }
    fun clear() { ids = emptySet() }
}

/** Bar shown over the top of the screen while songs are selected: select all, play, queue, delete. */
@Composable
fun SelectionBar(vm: PlayerVM, visible: List<Song>) {
    val ctx = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) vm.afterDelete()
    }
    BackHandler(enabled = SelectionHost.active) { SelectionHost.clear() }
    Row(
        Modifier.fillMaxWidth().background(AppCardAlt).statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { SelectionHost.clear() }) { Icon(Icons.Filled.Close, "Cancel", tint = Color.White) }
        Text("${SelectionHost.ids.size} selected", Modifier.weight(1f), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        IconButton(onClick = { SelectionHost.ids = visible.map { it.id }.toSet() }) { Icon(Icons.Filled.SelectAll, "Select all", tint = Color.White) }
        IconButton(onClick = { vm.playSelected() }) { Icon(Icons.Filled.PlayArrow, "Play selected", tint = Color.White) }
        IconButton(onClick = { vm.queueSelected() }) { Icon(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue", tint = Color.White) }
        IconButton(onClick = { confirm = true }) { Icon(Icons.Filled.Delete, "Delete selected", tint = Color.White) }
    }
    if (confirm) {
        val n = SelectionHost.ids.size
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete $n song(s)?") },
            text = { Text(stringResource(R.string.t_delete_files_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    try {
                        vm.deleteRequest(vm.selectedSongs())?.let { deleteLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(it).build()) }
                    } catch (t: Throwable) {
                        android.widget.Toast.makeText(ctx, "Could not delete these songs.", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.t_cancel)) } }
        )
    }
}

/** Makes the song the phone's ringtone. Android asks once for permission to change system settings. */
private fun setRingtone(ctx: Context, song: Song) {
    try {
        if (!android.provider.Settings.System.canWrite(ctx)) {
            android.widget.Toast.makeText(ctx, "Allow Pulse Music to change system settings, then try again.", android.widget.Toast.LENGTH_LONG).show()
            ctx.startActivity(
                Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        android.media.RingtoneManager.setActualDefaultRingtoneUri(ctx, android.media.RingtoneManager.TYPE_RINGTONE, song.uri)
        android.widget.Toast.makeText(ctx, "Ringtone set: " + song.title, android.widget.Toast.LENGTH_SHORT).show()
    } catch (t: Throwable) {
        android.widget.Toast.makeText(ctx, "Could not set the ringtone.", android.widget.Toast.LENGTH_SHORT).show()
    }
}

/** Sends the audio file itself through the Android share sheet. */
private fun shareSong(ctx: Context, song: Song) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "audio/*"
        putExtra(Intent.EXTRA_STREAM, song.uri)
        putExtra(Intent.EXTRA_SUBJECT, song.title + " - " + song.artist)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try { ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (t: Throwable) { }
}

@Composable
private fun SongDetailsDialog(vm: PlayerVM, song: Song, onDone: () -> Unit) {
    val date = if (song.dateAdded > 0) java.text.DateFormat.getDateInstance().format(java.util.Date(song.dateAdded * 1000)) else "-"
    val rows = listOf(
        "Title" to song.title, "Artist" to song.artist, "Album" to song.album,
        "Length" to fmt(song.durationMs), "Folder" to song.folder.ifEmpty { "-" },
        "Added" to date, "Plays" to (vm.playCounts[song.key] ?: 0).toString()
    )
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.t_song_details)) },
        text = {
            Column {
                rows.forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(k, Modifier.width(72.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(v, Modifier.weight(1f), fontSize = 14.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.close)) } }
    )
}

// Song menu: thin outlined icons, one per action, in groups separated by a divider (like Muso).
// Entries 0..8 come from menuFor(): play next, queue, playlist, edit, edit tags, favourite, details, share, ringtone.
private fun menuIcon(index: Int, label: String) = when (index) {
    0 -> Icons.Outlined.SkipNext
    1 -> Icons.AutoMirrored.Outlined.QueueMusic
    2 -> Icons.Outlined.AddBox
    3 -> Icons.Outlined.Edit
    4 -> Icons.Outlined.EditNote
    5 -> if (label.startsWith("Remove")) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder
    6 -> Icons.Outlined.Info
    7 -> Icons.Outlined.Share
    8 -> Icons.Outlined.NotificationsNone
    else -> if (label.contains("remove", true) || label.contains("delete", true)) Icons.Outlined.Delete else Icons.Outlined.MoreHoriz
}

private fun menuGroup(index: Int) = when (index) {
    0, 1, 2, 5 -> 0
    3, 4 -> 1
    6, 7, 8 -> 2
    else -> 3
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SongRow(song: Song, current: Boolean, menu: List<Pair<String, () -> Unit>>, onClick: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val picked = song.id in SelectionHost.ids
    val selecting = SelectionHost.active
    val compact = RowDensity.compact
    val artSize = if (compact) 46.dp else 56.dp
    val isPlaying = LocalIsPlaying.current
    Row(
        Modifier.fillMaxWidth()
            .background(if (picked) PulsePink.copy(alpha = 0.18f) else Color.Transparent)
            .combinedClickable(
                onClick = { if (selecting) SelectionHost.toggle(song.id) else onClick() },
                onLongClick = { SelectionHost.toggle(song.id) }
            )
            .padding(start = 16.dp, end = 4.dp, top = if (compact) 3.dp else 6.dp, bottom = if (compact) 3.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(artSize)) {
            Art(song.artUri, Modifier.size(artSize))
            if (current) {
                // the song that is playing: dimmed cover with moving bars
                Box(Modifier.matchParentSize().clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                    PlayingBars(isPlaying, Modifier.size(if (compact) 18.dp else 22.dp))
                }
            }
        }
        Spacer(Modifier.width(if (compact) 12.dp else 14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = if (compact) 14.sp else 16.sp, lineHeight = if (compact) 17.sp else 20.sp, letterSpacing = (-0.2).sp,
                color = if (current) PulsePink else Color.White
            )
            Spacer(Modifier.height(if (compact) 0.dp else 3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (song.key in LocalLyricKeys.current) {
                    Text(
                        stringResource(R.string.lyric_badge), fontSize = if (compact) 8.sp else 10.sp, lineHeight = if (compact) 10.sp else 12.sp, color = PulsePink, maxLines = 1,
                        modifier = Modifier.border(0.8.dp, PulsePink, RoundedCornerShape(3.dp)).padding(horizontal = 3.dp, vertical = 1.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = if (compact) 11.sp else 13.sp, lineHeight = if (compact) 13.sp else 16.sp, letterSpacing = (-0.1).sp,
                    color = if (current) PulsePink.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (selecting) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(
                    if (picked) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                    tint = if (picked) PulsePink else Color.White.copy(alpha = 0.5f)
                )
            }
        } else IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, "More", tint = if (current) PulsePink else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (open) {
        ModalBottomSheet(
            onDismissRequest = { open = false },
            sheetState = rememberExpandedSheetState(),
            containerColor = AppCardAlt,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            androidx.activity.compose.BackHandler { open = false }
            Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Art(song.artUri, Modifier.size(56.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 18.sp, color = Color.White)
                        Spacer(Modifier.height(2.dp))
                        Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, color = Color.White.copy(alpha = 0.55f))
                    }
                }
                HorizontalDivider(Modifier.padding(top = 8.dp), color = Color.White.copy(alpha = 0.1f))
                var lastGroup = -1
                menu.mapIndexed { idx, m -> Triple(idx, menuGroup(idx), m) }.sortedBy { it.second }.forEach { (idx, group, m) ->
                    if (lastGroup != -1 && group != lastGroup) {
                        HorizontalDivider(Modifier.padding(start = 22.dp, top = 6.dp, bottom = 6.dp), color = Color.White.copy(alpha = 0.1f))
                    }
                    lastGroup = group
                    Row(
                        Modifier.fillMaxWidth().clickable { open = false; m.second() }.padding(horizontal = 22.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val liked = idx == 5 && m.first.startsWith("Remove")
                        Icon(menuIcon(idx, m.first), null, tint = if (liked) PulsePink else Color.White.copy(alpha = 0.6f), modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(18.dp))
                        Text(m.first, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

private fun sortLabelRes(i: Int) = when (i) {
    1 -> R.string.sort_artist
    2 -> R.string.sort_album
    3 -> R.string.sort_duration
    4 -> R.string.sort_date
    else -> R.string.sort_title
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortSheet(by: Int, asc: Boolean, onBy: (Int) -> Unit, onAsc: (Boolean) -> Unit, onClose: () -> Unit) {
    @Composable
    fun Option(label: String, selected: Boolean, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, Modifier.weight(1f), fontSize = 17.sp, color = if (selected) PulsePink else Color.White)
            if (selected) Icon(Icons.Filled.Check, null, tint = PulsePink, modifier = Modifier.size(22.dp))
        }
    }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberExpandedSheetState(),
        containerColor = AppCardAlt,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        androidx.activity.compose.BackHandler { onClose() }
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Text(stringResource(R.string.sort_by), Modifier.padding(start = 22.dp, bottom = 4.dp), fontSize = 14.sp, color = Color.White.copy(alpha = 0.55f))
            for (i in 0..4) Option(stringResource(sortLabelRes(i)), by == i) { onBy(i) }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Color.White.copy(alpha = 0.1f))
            Text(stringResource(R.string.order), Modifier.padding(start = 22.dp, top = 6.dp, bottom = 4.dp), fontSize = 14.sp, color = Color.White.copy(alpha = 0.55f))
            Option(stringResource(R.string.ascending), asc) { onAsc(true) }
            Option(stringResource(R.string.descending), !asc) { onAsc(false) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

// ---- search page: slim bar, empty until you type ---------------------------------------------------------
@Composable
private fun SearchScreen(
    vm: PlayerVM, query: String, onQuery: (String) -> Unit, results: List<Song>,
    onClose: () -> Unit, onAdd: (Song) -> Unit,
    onOpenAlbum: (Long) -> Unit, onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit, onOpenGenre: (String) -> Unit
) {
    val focus = remember { FocusRequester() }
    val fm = LocalFocusManager.current
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(24.dp)) }
            Box(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp)).background(AppCard).padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) Text(stringResource(R.string.search_hint), color = Color.White.copy(alpha = 0.4f), fontSize = 14.sp, maxLines = 1)
                BasicTextField(
                    value = query, onValueChange = onQuery, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                    cursorBrush = SolidColor(PulsePink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { fm.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.search), color = PulsePink, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clickable { fm.clearFocus() })
        }
        if (query.isNotBlank()) {
            val q = query.trim().lowercase()
            val artistHits = remember(vm.artists, q) { vm.artists.filter { it.name.lowercase().contains(q) }.take(5) }
            val albumHits = remember(vm.albums, q) { vm.albums.filter { it.name.lowercase().contains(q) || it.artist.lowercase().contains(q) }.take(5) }
            val playlistHits = remember(vm.playlists, q) { vm.playlists.filter { it.name.lowercase().contains(q) }.take(5) }
            val genreList = rememberGenres(vm)
            val genreHits = remember(genreList, q) { genreList.filter { it.name.lowercase().contains(q) }.take(5) }
            val currentId = vm.current?.mediaId
            if (results.isEmpty() && artistHits.isEmpty() && albumHits.isEmpty() && playlistHits.isEmpty() && genreHits.isEmpty()) {
                Text(stringResource(R.string.no_match), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(Modifier.fillMaxSize(), state = listState) {
                    if (artistHits.isNotEmpty()) {
                        item { SearchHeader("Artists") }
                        items(artistHits, key = { "ar-" + it.name }) { a ->
                            Row(Modifier.fillMaxWidth().clickable { onOpenArtist(a.name) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF2A2A2A)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.Person, null, tint = Color.White.copy(alpha = 0.8f))
                                }
                                Spacer(Modifier.width(14.dp))
                                Column {
                                    Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, color = Color.White)
                                    Text(stringResource(R.string.n_songs, a.songs.size), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (albumHits.isNotEmpty()) {
                        item { SearchHeader("Albums") }
                        items(albumHits, key = { "al-" + it.id }) { a ->
                            Row(Modifier.fillMaxWidth().clickable { onOpenAlbum(a.id) }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Art(a.songs.first().artUri, Modifier.size(52.dp))
                                Spacer(Modifier.width(14.dp))
                                Column {
                                    Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, color = Color.White)
                                    Text(a.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (playlistHits.isNotEmpty()) {
                        item { SearchHeader("Playlists") }
                        items(playlistHits, key = { "pl-" + it.name }) { p ->
                            Row(Modifier.fillMaxWidth().clickable { onOpenPlaylist(p.name) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.PlaylistPlay, null, tint = PulsePink, modifier = Modifier.size(32.dp))
                                Spacer(Modifier.width(16.dp))
                                Column {
                                    Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, color = Color.White)
                                    Text(stringResource(R.string.n_songs, p.ids.size), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (genreHits.isNotEmpty()) {
                        item { SearchHeader("Genres") }
                        items(genreHits, key = { "ge-" + it.name }) { g ->
                            Row(Modifier.fillMaxWidth().clickable { onOpenGenre(g.name) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.LibraryMusic, null, tint = PulsePink, modifier = Modifier.size(32.dp))
                                Spacer(Modifier.width(16.dp))
                                Column {
                                    Text(g.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, color = Color.White)
                                    Text(stringResource(R.string.n_songs, g.songs.size), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (results.isNotEmpty()) {
                        item { SearchHeader("Songs") }
                        itemsIndexed(results, key = { _, s -> "so-" + s.id }) { i, s ->
                            SongRow(s, s.id.toString() == currentId, menuFor(vm, s, onAdd)) { vm.play(results, i) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchHeader(text: String) {
    Text(text, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
}

// ---- For you tab ---------------------------------------------------------------------------------------

/** One horizontal row of covers with a title and a small Play pill. */
@Composable
private fun Shelf(title: String, songs: List<Song>, onPlay: (Int) -> Unit) {
    Row(Modifier.padding(start = 16.dp, top = 18.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.width(10.dp))
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f))
                .clickable { onPlay(0) }.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
            Text(stringResource(R.string.play), fontSize = 12.sp, color = Color.White)
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        songs.forEachIndexed { i, s ->
            Column(Modifier.width(112.dp).clickable { onPlay(i) }) {
                Art(s.artUri, Modifier.size(112.dp), 8.dp)
                Spacer(Modifier.height(6.dp))
                Text(s.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, color = Color.White)
                Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
private fun ForYouTab(vm: PlayerVM, onAdd: (Song) -> Unit) {
    val currentId = vm.current?.mediaId

    // most played: songs you really listened to, most plays first
    val mostPlayed = remember(vm.songs, vm.playCounts) {
        vm.songs.filter { (vm.playCounts[it.key] ?: 0) > 0 }
            .sortedByDescending { vm.playCounts[it.key] ?: 0 }.take(12)
    }
    // recently added: newest files on the phone
    val newest = remember(vm.songs) { vm.songs.sortedByDescending { it.dateAdded } }
    val recent = remember(newest) { newest.take(12) }
    // recommended for you: songs by artists you play, plus a few surprises. Changes once a day.
    val recommended = remember(vm.songs, vm.playCounts, vm.favorites) {
        val rnd = java.util.Random(System.currentTimeMillis() / 86_400_000L)
        val mostKeys = mostPlayed.map { it.key }.toSet()
        val pool = vm.songs.filter { it.key !in mostKeys }
        val artists = vm.songs.filter { ((vm.playCounts[it.key] ?: 0) > 0 || it.key in vm.favorites) && !it.artist.startsWith("unknown", true) }.map { it.artist }.toSet()
        val liked = pool.filter { it.artist in artists }.shuffled(rnd).take(8)
        val likedKeys = liked.map { it.key }.toSet()
        val fill = pool.filter { it.key !in likedKeys }.shuffled(rnd).take(12 - liked.size)
        (liked + fill).shuffled(rnd)
    }
    val favs = remember(vm.songs, vm.favorites) { vm.favoriteSongs.take(30) }
    val recentlyPlayed = remember(vm.songs, vm.history) { vm.recentSongs.take(20) }
    // last added: the next newest songs as a list
    val lastAdded = remember(newest) { newest.take(30) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = miniListPad(16.dp)) {
        if (favs.isNotEmpty()) item { Shelf("Favorites", favs) { vm.play(favs, it) } }
        if (recentlyPlayed.isNotEmpty()) item { Shelf("Recently played", recentlyPlayed) { vm.play(recentlyPlayed, it) } }
        if (mostPlayed.isNotEmpty()) item { Shelf("Most played", mostPlayed) { vm.play(mostPlayed, it) } }
        if (recent.isNotEmpty()) item { Shelf("Recently added", recent) { vm.play(recent, it) } }
        if (recommended.isNotEmpty()) item { Shelf(stringResource(R.string.recommended), recommended) { vm.play(recommended, it) } }
        if (lastAdded.isNotEmpty()) {
            item { Text(stringResource(R.string.t_last_added), Modifier.padding(start = 16.dp, top = 22.dp, bottom = 6.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White) }
            itemsIndexed(lastAdded, key = { _, s -> "last-" + s.id }) { i, s ->
                SongRow(s, s.id.toString() == currentId, menuFor(vm, s, onAdd)) { vm.play(lastAdded, i) }
            }
        }
    }
}

@Composable
private fun PlayButtons(onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onPlay, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.play))
        }
        OutlinedButton(onClick = onShuffle, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.Shuffle, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.shuffle))
        }
    }
}

@Composable
fun SongsTab(vm: PlayerVM, list: List<Song>, state: LazyListState, onAdd: (Song) -> Unit) {
    val currentId = vm.current?.mediaId
    if (list.isEmpty()) {
        Text(stringResource(R.string.no_match), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val scope = rememberCoroutineScope()
    val currentIndex = remember(list, currentId) {
        if (currentId == null) -1 else list.indexOfFirst { it.id.toString() == currentId }
    }
    // the "locate" button only shows while the playing song is scrolled out of view
    val currentOffscreen by remember(currentIndex) {
        derivedStateOf {
            currentIndex >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == currentIndex }
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = miniListPad()) {
            itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
                SongRow(s, s.id.toString() == currentId, menuFor(vm, s, onAdd)) { vm.play(list, i) }
            }
        }
        FastScrollHandle(state, list.size, Modifier.align(Alignment.CenterEnd))
        if (currentOffscreen) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 60.dp, bottom = 104.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC202020))
                    .clickable { scope.launch { state.animateScrollToItem((currentIndex - 3).coerceAtLeast(0)) } },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.MyLocation, contentDescription = stringResource(R.string.locate_current_song), tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/**
 * Draggable scroll handle on the right edge of a long list. It appears while the list moves (or is dragged)
 * and fades after a moment. Only the handle itself takes touches, so the song menus underneath keep working.
 */
@Composable
fun FastScrollHandle(state: LazyListState, count: Int, modifier: Modifier = Modifier) {
    if (count < 25) return
    val scope = rememberCoroutineScope()
    var trackPx by remember { mutableStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf(0f) }
    val scrolling = state.isScrollInProgress
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) visible = true else { kotlinx.coroutines.delay(1500); visible = false }
    }
    val thumbPx = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
    Box(modifier.fillMaxHeight().width(32.dp).onHeightChanged { trackPx = it }) {
        if (visible && trackPx > thumbPx) {
            val track = trackPx - thumbPx
            val fraction = if (dragging) dragFraction else (state.firstVisibleItemIndex.toFloat() / (count - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { androidx.compose.ui.unit.IntOffset(0, (fraction * track).toInt()) }
                    .padding(end = 4.dp)
                    .size(width = 26.dp, height = 56.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color(0xCC333333))
                    .pointerInput(count, track) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragFraction = (state.firstVisibleItemIndex.toFloat() / (count - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
                                dragging = true
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false }
                        ) { change, dy ->
                            change.consume()
                            dragFraction = (dragFraction + dy / track).coerceIn(0f, 1f)
                            scope.launch { state.scrollToItem((dragFraction * (count - 1)).toInt()) }
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Filled.KeyboardArrowUp, null, tint = Color(0xFFB0B0B0), modifier = Modifier.size(18.dp))
                Icon(Icons.Filled.KeyboardArrowDown, null, tint = Color(0xFFB0B0B0), modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun Modifier.onHeightChanged(onHeight: (Int) -> Unit): Modifier =
    this.then(Modifier.onSizeChanged { onHeight(it.height) })

@Composable
fun AlbumsTab(vm: PlayerVM, q: String, onOpen: (Long) -> Unit) {
    val list = if (q.isEmpty()) vm.albums else vm.albums.filter { it.name.lowercase().contains(q) || it.artist.lowercase().contains(q) }
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp, 12.dp, 12.dp, 12.dp + LocalMiniInset.current)) {
        items(list, key = { it.id }) { a ->
            Column(Modifier.padding(6.dp).clickable { onOpen(a.id) }) {
                Art(a.songs.first().artUri, Modifier.fillMaxWidth().aspectRatio(1f), 12.dp)
                Spacer(Modifier.height(6.dp))
                Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text(a.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun ArtistsTab(vm: PlayerVM, q: String, onOpen: (String) -> Unit) {
    val list = if (q.isEmpty()) vm.artists else vm.artists.filter { it.name.lowercase().contains(q) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = miniListPad()) {
        items(list, key = { it.name }) { a ->
            Row(Modifier.fillMaxWidth().clickable { onOpen(a.name) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.n_songs, a.songs.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** The phone's genres, read once off the main thread and kept for the detail page and search. */
@Composable
fun rememberGenres(vm: PlayerVM): List<GenreInfo> {
    val ctx = LocalContext.current.applicationContext
    val genres by produceState(GenreCache.list, vm.songs) {
        val songs = vm.songs
        value = withContext(Dispatchers.IO) { Genres.load(ctx, songs) }
        GenreCache.list = value
    }
    return genres
}

@Composable
fun GenresTab(vm: PlayerVM, q: String, onOpen: (String) -> Unit) {
    val all = rememberGenres(vm)
    val list = if (q.isEmpty()) all else all.filter { it.name.lowercase().contains(q) }
    if (all.isEmpty()) {
        Text(stringResource(R.string.t_no_genres), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = miniListPad()) {
        items(list, key = { it.name }) { g ->
            Row(Modifier.fillMaxWidth().clickable { onOpen(g.name) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LibraryMusic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(g.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.n_songs, g.songs.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun FoldersTab(vm: PlayerVM, q: String, onOpen: (String) -> Unit) {
    val all = remember(vm.songs) { vm.folders }
    val list = if (q.isEmpty()) all else all.filter { it.path.lowercase().contains(q) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = miniListPad()) {
        items(list, key = { it.path }) { f ->
            Row(Modifier.fillMaxWidth().clickable { onOpen(f.path) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LibraryMusic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(f.path.ifEmpty { "/" } + " \u00B7 " + stringResource(R.string.n_songs, f.songs.size), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun PlaylistsTab(vm: PlayerVM, onOpenSmart: (String) -> Unit, onOpenRule: (String) -> Unit, onOpen: (String) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var deletingRule by remember { mutableStateOf<String?>(null) }
    rememberGenres(vm) // rule playlists can match on genre, so make sure the genres are loaded
    Column(Modifier.fillMaxSize()) {
        PlaylistActions(vm, onNew = { creating = true })
        if (vm.playlists.isEmpty() && vm.ruleLists.isEmpty()) {
            Text(stringResource(R.string.no_playlists), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = miniListPad()) {
            items(SmartLists.names, key = { "smart:" + it }) { n ->
                Row(Modifier.fillMaxWidth().clickable { onOpenSmart(n) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LibraryMusic, null, tint = PulsePink, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text("Auto playlist \u00B7 " + stringResource(R.string.n_songs, SmartLists.songs(vm, n).size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            items(vm.ruleLists, key = { "rule:" + it.name }) { rp ->
                val count = remember(rp, vm.songs, vm.playCounts, vm.favorites, vm.lyricKeys, GenreCache.list) { SmartRules.songs(vm, rp).size }
                Row(Modifier.fillMaxWidth().clickable { onOpenRule(rp.name) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LibraryMusic, null, tint = PulsePink, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(rp.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text("Rules \u00B7 " + stringResource(R.string.n_songs, count), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { deletingRule = rp.name }) { Icon(Icons.Filled.Delete, "Delete rule playlist") }
                }
            }
            items(vm.playlists, key = { it.name }) { p ->
                Row(Modifier.fillMaxWidth().clickable { onOpen(p.name) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PlaylistPlay, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.n_songs, p.ids.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { deleting = p.name }) { Icon(Icons.Filled.Delete, "Delete playlist") }
                }
            }
        }
    }
    if (creating) NewPlaylistDialog(vm, onDone = { creating = false })
    val delRule = deletingRule
    if (delRule != null) {
        AlertDialog(
            onDismissRequest = { deletingRule = null },
            title = { Text(stringResource(R.string.t_delete_rule_playlist_q)) },
            text = { Text("\"$delRule\" will be removed. Your songs are not deleted.") },
            confirmButton = { TextButton(onClick = { vm.deleteRuleList(delRule); deletingRule = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deletingRule = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    val del = deleting
    if (del != null) {
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_playlist_q)) },
            text = { Text(stringResource(R.string.delete_playlist_body, del)) },
            confirmButton = { TextButton(onClick = { vm.deletePlaylist(del); deleting = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
fun NewPlaylistDialog(vm: PlayerVM, onDone: () -> Unit, onCreated: (String) -> Unit = {}) {
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val nameError = stringResource(R.string.name_error)
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.new_playlist)) },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it; error = "" }, singleLine = true, placeholder = { Text(stringResource(R.string.name)) })
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (vm.createPlaylist(name)) { onCreated(name.trim()); onDone() } else error = nameError
            }) { Text(stringResource(R.string.create)) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun RenamePlaylistDialog(vm: PlayerVM, old: String, onDone: () -> Unit, onRenamed: (String) -> Unit) {
    var name by remember { mutableStateOf(old) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.t_rename_playlist)) },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it; error = false }, singleLine = true)
                if (error) Text(stringResource(R.string.name_error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (vm.renamePlaylist(old, name)) { onRenamed(name.trim()); onDone() } else error = true
            }) { Text(stringResource(R.string.t_save)) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun AddToPlaylistDialog(vm: PlayerVM, song: Song, onDone: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NewPlaylistDialog(vm, onDone = { creating = false }, onCreated = { vm.addToPlaylist(it, song); onDone() })
        return
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.t_add_to_playlist)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(vm.playlists, key = { it.name }) { p ->
                    Text(
                        p.name,
                        Modifier.fillMaxWidth().clickable { vm.addToPlaylist(p.name, song); onDone() }.padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { creating = true }) { Text(stringResource(R.string.new_playlist)) } },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun DetailScreen(vm: PlayerVM, d: Detail, onBack: () -> Unit, onAdd: (Song) -> Unit, onRenamed: (String) -> Unit) {
    var reordering by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val title: String
    val list: List<Song>
    when (d.kind) {
        0 -> {
            val a = vm.albums.firstOrNull { it.id.toString() == d.key }
            title = a?.name ?: "Album"; list = a?.songs ?: emptyList()
        }
        1 -> {
            val a = vm.artists.firstOrNull { it.name == d.key }
            title = d.key; list = a?.songs ?: emptyList()
        }
        3 -> {
            val f = vm.folders.firstOrNull { it.path == d.key }
            title = f?.name ?: "Folder"; list = f?.songs ?: emptyList()
        }
        4 -> {
            val g = GenreCache.list.firstOrNull { it.name == d.key }
            title = d.key; list = g?.songs ?: emptyList()
        }
        5 -> { title = d.key; list = SmartLists.songs(vm, d.key) }
        6 -> { title = d.key; list = remember(d.key, vm.ruleLists, vm.songs, vm.playCounts, vm.favorites, vm.lyricKeys, GenreCache.list) { vm.ruleSongs(d.key) } }
        else -> { title = d.key; list = vm.playlistSongs(d.key) }
    }
    val currentId = vm.current?.mediaId
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (d.kind == 6) {
            PlaylistExportButton(list, title)
            IconButton(onClick = { RuleEditorHost.edit(vm.ruleLists.firstOrNull { it.name == d.key }) }) { Icon(Icons.Filled.Edit, "Edit rules") }
        }
        if (d.kind == 2) {
            PlaylistExportButton(list, title)
            IconButton(onClick = { renaming = true }) { Icon(Icons.Filled.Edit, "Rename playlist") }
            IconButton(onClick = { reordering = !reordering }, enabled = list.size > 1) {
                Icon(if (reordering) Icons.Filled.Check else Icons.Filled.SwapVert, if (reordering) "Done" else "Reorder", tint = if (reordering) PulsePink else Color.White)
            }
        }
    }
    if (renaming) RenamePlaylistDialog(vm, d.key, onDone = { renaming = false }, onRenamed = onRenamed)
    if (list.isEmpty()) {
        Text(if (d.kind == 2) "This playlist is empty. Add songs from the \u22EE menu on any song." else "No songs.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    if (reordering && d.kind == 2) {
        Text(stringResource(R.string.t_use_arrows_hint), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f))
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Art(s.artUri, Modifier.size(48.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, color = Color.White)
                        Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { vm.movePlaylistSong(d.key, i, i - 1) }, enabled = i > 0) { Icon(Icons.Filled.KeyboardArrowUp, "Move up") }
                    IconButton(onClick = { vm.movePlaylistSong(d.key, i, i + 1) }, enabled = i < list.size - 1) { Icon(Icons.Filled.KeyboardArrowDown, "Move down") }
                }
            }
        }
        return
    }
    PlayButtons(onPlay = { vm.play(list, 0) }, onShuffle = { vm.shuffleAll(list) })
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
            val extra = if (d.kind == 2) listOf<Pair<String, () -> Unit>>(stringResource(R.string.menu_remove_playlist) to { vm.removeFromPlaylist(d.key, s) }) else emptyList()
            SongRow(s, s.id.toString() == currentId, menuFor(vm, s, onAdd, extra)) { vm.play(list, i) }
        }
    }
}

// ---- header tabs -------------------------------------------------------------------------

/** Big scrolling tab names in the gradient header. The open tab is white with a short underline, the others are dimmed. */
@Composable
private fun HeaderTabs(selected: Int, onSelect: (Int) -> Unit) {
    val labels = mapOf(
        0 to stringResource(R.string.tab_for_you),
        1 to stringResource(R.string.tab_songs),
        2 to stringResource(R.string.tab_albums),
        3 to stringResource(R.string.tab_artists),
        4 to stringResource(R.string.tab_playlists),
        5 to "Folders",
        6 to "Genres",
        7 to "QuotesNova",
        8 to "Cloud",
        9 to "Videos"
    )
    val tabs = TAB_ORDER.mapIndexed { page, id -> page to labels.getValue(id) }
    val list = rememberLazyListState()
    // keep the open tab in view, with the one before it peeking in from the left
    val shown = Tour.focusTab?.let { TAB_ORDER.indexOf(it) } ?: selected
    LaunchedEffect(shown) { list.animateScrollToItem((shown - 1).coerceIn(0, tabs.lastIndex)) }
    LazyRow(state = list, contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.fillMaxWidth()) {
        items(tabs.size) { i ->
            val page = tabs[i].first
            val label = tabs[i].second
            val on = page == selected
            Column(
                Modifier.tourTarget("tab_" + TAB_ORDER[page]).clip(RoundedCornerShape(12.dp)).clickable { onSelect(page) }.padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    label, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    color = Color.White.copy(alpha = if (on) 1f else 0.8f)
                )
                Spacer(Modifier.height(4.dp))
                Box(Modifier.width(28.dp).height(4.dp).clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.Transparent))
            }
        }
    }
}

// Space the home lists leave at the bottom so the floating mini player never hides the last song.
val LocalMiniInset = androidx.compose.runtime.compositionLocalOf { 0.dp }

@Composable
fun miniListPad(extra: Dp = 0.dp) = androidx.compose.foundation.layout.PaddingValues(bottom = LocalMiniInset.current + extra)

// ---- mini player --------------------------------------------------------------------------------------

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MiniPlayer(vm: PlayerVM, onOpen: () -> Unit, onQueue: () -> Unit) {
    val item = vm.current ?: return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            .clip(CircleShape).background(Color(0xFF1E1E1E)).clickable(onClick = onOpen)
            .padding(start = 2.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Vinyl record: black disc with grooves, the cover as its label and a spindle hole; it turns while playing.
        val spin = rememberInfiniteTransition(label = "disc")
        val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(5000, easing = LinearEasing), RepeatMode.Restart), label = "a")
        Box(
            Modifier.size(44.dp).rotate(if (vm.isPlaying) angle else 0f).clip(CircleShape).background(Color(0xFF0B0B0B))
                .vinylGrooves(),
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(PulsePink), contentAlignment = Alignment.Center) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF0B0B0B)))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            item.titleText + " - " + item.artistText,
            modifier = Modifier.weight(1f)
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // fade the text out at the right edge, like Muso
                    drawRect(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                            listOf(Color.Black, Color.Transparent),
                            startX = size.width - 24.dp.toPx(), endX = size.width
                        ),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                    )
                }
                .basicMarquee(), maxLines = 1,
            fontSize = 16.sp, color = Color.White
        )
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(26.dp).border(1.2.dp, Color.White, CircleShape).clip(CircleShape).clickable { vm.togglePlay() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                if (vm.isPlaying) "Pause" else "Play", tint = Color.White, modifier = Modifier.size(18.dp)
            )
        }
        IconButton(onClick = onQueue, modifier = Modifier.size(44.dp)) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(24.dp)) }
    }
}

// ---- full player --------------------------------------------------------------------------------------

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PlayerScreen(vm: PlayerVM, onClose: () -> Unit) {
    var showQueue by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showEq by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var coverOnly by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val quoteCtx = LocalContext.current
    var quoteLine by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        if (QuoteSettings.showOnPlayer(quoteCtx)) {
            val q = cachedQuote()
            if (q != null) quoteLine = "\u201C" + q.text + "\u201D \u2014 " + q.author
        }
    }

    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(0f) }
    var controlsHidden by remember { mutableStateOf(false) }
    var touchTick by remember { mutableIntStateOf(0) }
    // with "Auto-hide player controls" on, the buttons fade out after a few seconds without a touch
    LaunchedEffect(controlsHidden, vm.playerAutoHide) {
        if (vm.playerAutoHide && !controlsHidden) {
            // every touch restarts the countdown; reading touchTick only here keeps the player from recomposing on each pointer event
            snapshotFlow { touchTick }.collectLatest {
                delay(PLAYER_HIDE_AFTER_MS)
                controlsHidden = true
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            position = vm.position()
            duration = vm.duration()
            now = System.currentTimeMillis()
            delay(400)
        }
    }

    val item = vm.current
    val lyricsUi = rememberLyricsUi(vm)
    // lyrics are always on: they fill the player whenever the song has some; with none, the cover shows instead
    val hasLyrics = lyricsUi.loading || (lyricsUi.result?.let { it.synced.isNotEmpty() || it.plain.isNotBlank() } == true)
    val lyricsOn = hasLyrics && !coverOnly
    val dim by animateFloatAsState(if (lyricsOn) 0.78f else 0f, label = "lyricsDim")
    val lyricBlur by androidx.compose.animation.core.animateDpAsState(if (lyricsOn) 28.dp else 0.dp, label = "lyricsBlur")
    val sleepEnd = vm.extras.getLong("sleep_end", 0L)
    val sleepLeft = if (sleepEnd > now) sleepEnd - now else 0L
    PersonalizeState.ensure(quoteCtx)
    val pStyle = PersonalizeState.playerStyle
    val bigArt = rememberBigArt(vm)

    Surface(Modifier.fillMaxSize(), color = AppBg) {
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            touchTick++
                        }
                    }
                }
                .then(
                    if (controlsHidden) Modifier.hiddenPlayerGestures(
                        onNext = { vm.next() }, onPrevious = { vm.previousSong() }, onTap = { controlsHidden = false }
                    ) else Modifier
                )
        ) {
            // Full-screen artwork backdrop inspired by the reference player. The other player styles blur it and show the cover on top.
            if (pStyle == "cover") Art(bigArt, Modifier.fillMaxSize().blur(lyricBlur), 0.dp)
            else Art(bigArt, Modifier.fillMaxSize().blur(48.dp), 0.dp)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to Color.Black.copy(alpha = .50f),
                .22f to Color.Black.copy(alpha = .06f),
                .50f to Color.Black.copy(alpha = .10f),
                .78f to Color.Black.copy(alpha = .62f),
                1f to Color.Black.copy(alpha = .94f)
            )))
            if (pStyle != "cover") Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .45f)))
            // darkens the cover a little while the full lyrics page is showing
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
            vm.coverColor?.let { cc ->
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(cc.copy(alpha = 0.55f), Color.Transparent, cc.copy(alpha = 0.50f)))))
            }
            if (PersonalizeState.waveform) {
                WaveformOverlay(vm.isPlaying, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp).alpha(0.55f))
            }
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                // top bar: just close and hide, nothing else competes with the cover
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Close player", tint = Color.White, modifier = Modifier.size(32.dp)) }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { controlsHidden = true }) {
                        Icon(Icons.Filled.VisibilityOff, stringResource(R.string.hide_controls), tint = Color.White.copy(alpha = .85f), modifier = Modifier.size(24.dp))
                    }
                }
                // lyrics are always shown on a darkened, blurred cover; songs without lyrics show the cover instead
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    if (lyricsOn) {
                        LyricsBody(vm, lyricsUi, Modifier.fillMaxSize(), fontSize = 24.sp, bottomPad = 40.dp, lead = 2)
                    } else if (pStyle != "cover") {
                        PlayerArtwork(pStyle, bigArt, vm.isPlaying, vm.coverColor,
                            Modifier.align(Alignment.Center).fillMaxWidth(0.86f))
                    }
                }
                AnimatedVisibility(visible = controlsHidden, enter = fadeIn(androidx.compose.animation.core.tween(180)), exit = fadeOut(androidx.compose.animation.core.tween(120))) {
                    PetWaveSeek(
                        progress = (if (dragging) dragValue else position.toFloat()) / (if (duration > 0) duration.toFloat() else 1f),
                        playing = vm.isPlaying,
                        seed = (item?.mediaId ?: "").hashCode(),
                        onSeek = { f -> dragging = true; dragValue = f * (if (duration > 0) duration.toFloat() else 1f) },
                        onSeekDone = { vm.seekTo(dragValue.toLong()); position = dragValue.toLong(); dragging = false },
                        modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
                    )
                }
                AnimatedVisibility(visible = !controlsHidden, enter = fadeIn(androidx.compose.animation.core.tween(180)), exit = fadeOut(androidx.compose.animation.core.tween(120))) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(12.dp))
                // title, artist, favourite and the "more" menu
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item?.titleText ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(item?.artistText ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontSize = 16.sp, color = Color.White.copy(alpha = .72f))
                    }
                    val fav = vm.currentSong()?.let { vm.isFavorite(it) } == true
                    IconButton(onClick = { vm.toggleFavoriteCurrent() }, modifier = Modifier.size(48.dp)) {
                        Icon(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorite", tint = if (fav) PulsePink else Color.White.copy(alpha = .9f), modifier = Modifier.size(26.dp))
                    }
                    IconButton(onClick = { showMore = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.MoreVert, "More", tint = if (vm.sleepActive(now) || kotlin.math.abs(vm.speed - 1f) >= 0.01f || vm.pitchSt != 0 || vm.abA >= 0) PulsePink else Color.White.copy(alpha = .9f), modifier = Modifier.size(26.dp))
                    }
                }
                val shown = if (dragging) dragValue else position.toFloat()
                val max = if (duration > 0) duration.toFloat() else 1f
                Slider(value = shown.coerceIn(0f, max), onValueChange = { dragging = true; dragValue = it },
                    onValueChangeFinished = { vm.seekTo(dragValue.toLong()); position = dragValue.toLong(); dragging = false },
                    valueRange = 0f..max, colors = androidx.compose.material3.SliderDefaults.colors(
                        thumbColor = PulsePink, activeTrackColor = PulsePink, inactiveTrackColor = Color.White.copy(alpha = .3f)))
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmt(shown.toLong()), color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.bodySmall)
                    Text(fmt(duration), color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(10.dp))
                // the main controls, big and close together for one-handed use
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.toggleShuffle() }, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (vm.shuffle) PulsePink else Color.White) }
                    IconButton(onClick = { vm.previous() }, modifier = Modifier.size(64.dp)) { Icon(Icons.Filled.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(42.dp)) }
                    FilledIconButton(onClick = { vm.togglePlay() }, modifier = Modifier.size(80.dp), colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(containerColor = PulsePink)) {
                        Icon(if (vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (vm.isPlaying) "Pause" else "Play", tint = Color.White, modifier = Modifier.size(46.dp))
                    }
                    IconButton(onClick = { vm.next() }, modifier = Modifier.size(64.dp)) { Icon(Icons.Filled.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(42.dp)) }
                    IconButton(onClick = { vm.cycleRepeat() }, modifier = Modifier.size(48.dp)) {
                        Icon(if (vm.repeat == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repeat",
                            tint = if (vm.repeat == Player.REPEAT_MODE_OFF) Color.White else PulsePink)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    // lyrics stay on by default; this switches to the cover and back
                    IconButton(onClick = { coverOnly = !coverOnly }) {
                        Icon(Icons.Filled.Lyrics, stringResource(R.string.lyrics), tint = if (lyricsOn) PulsePink else Color.White.copy(alpha = .85f))
                    }
                    IconButton(onClick = { showQueue = true }) { Icon(Icons.AutoMirrored.Filled.QueueMusic, "Queue", tint = Color.White.copy(alpha = .85f)) }
                }
                Spacer(Modifier.height(6.dp))
                }
                }
            }
        }
    }

    if (showQueue) QueueDialog(vm) { showQueue = false }
    if (showMore) {
        PlayerMoreSheet(
            vm = vm, position = position, sleepOn = vm.sleepActive(now), quote = quoteLine,
            onSkip = { d ->
                val t = (position + d).coerceAtLeast(0L).let { if (duration > 0) it.coerceAtMost(duration) else it }
                vm.seekTo(t); position = t
            },
            onSleep = { showSleep = true }, onEq = { showEq = true }, onLyricsSettings = { showLyrics = true },
            onDismiss = { showMore = false }
        )
    }
    if (showSleep) {
        BackHandler { showSleep = false }
        Surface(Modifier.fillMaxSize(), color = AppBg) { SleepTimerPage(vm, vm.sleepActive(now)) { showSleep = false } }
    }
    if (showLyrics) {
        Surface(Modifier.fillMaxSize(), color = AppBg) { LyricsPage(vm) { showLyrics = false } }
    }
    if (showEq) {
        BackHandler { showEq = false }
        Surface(Modifier.fillMaxSize(), color = AppBg) { EqualizerPage(vm) { showEq = false } }
    }
}

@Composable
fun QueueDialog(vm: PlayerVM, onDone: () -> Unit) {
    var saving by remember { mutableStateOf(false) }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = vm.queueIndex.coerceAtLeast(0))
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.queue_title, vm.queue.size)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp), state = state) {
                itemsIndexed(vm.queue) { i, m ->
                    Row(Modifier.fillMaxWidth().clickable { vm.skipTo(i) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                m.titleText, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (i == vm.queueIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Text(m.artistText, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { vm.moveQueueItem(i, i - 1) }, enabled = i > 0, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.KeyboardArrowUp, "Move up") }
                        IconButton(onClick = { vm.moveQueueItem(i, i + 1) }, enabled = i < vm.queue.size - 1, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.KeyboardArrowDown, "Move down") }
                        IconButton(onClick = { vm.removeFromQueue(i) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Close, "Remove from queue") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.close)) } },
        dismissButton = { if (vm.queue.isNotEmpty()) TextButton(onClick = { saving = true }) { Text(stringResource(R.string.t_save_as_playlist)) } }
    )
    if (saving) {
        var name by remember { mutableStateOf("") }
        var error by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { saving = false },
            title = { Text(stringResource(R.string.t_save_queue_as_playlist)) },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it; error = false }, singleLine = true, placeholder = { Text(stringResource(R.string.name)) })
                    if (error) Text(stringResource(R.string.name_error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { if (vm.saveQueueAsPlaylist(name)) { saving = false; onDone() } else error = true }) { Text(stringResource(R.string.t_save)) } },
            dismissButton = { TextButton(onClick = { saving = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
