package com.pulse.music

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.filled.Album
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
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import coil.compose.AsyncImage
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

// ---- entry: permission, then the app ------------------------------------------------------------------

@Composable
fun Root(vm: PlayerVM) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(hasAudioPermission(ctx)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasAudioPermission(ctx)
    }
    LaunchedEffect(granted) { if (granted) vm.refresh() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (!granted) {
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
                    "Allow access to the music on your phone. Nothing leaves your device.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = { launcher.launch(requestedPermissions()) }) { Text("Allow access") }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                }) { Text("Open app settings") }
            }
        } else {
            Shell(vm)
        }
    }
}

private class Detail(val kind: Int, val key: String) // 0 album (key = album id), 1 artist, 2 playlist

@Composable
fun Shell(vm: PlayerVM) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var ascending by rememberSaveable { mutableStateOf(true) }
    var detail by remember { mutableStateOf<Detail?>(null) }
    var showPlayer by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showMe by remember { mutableStateOf(false) }
    var pickSong by remember { mutableStateOf<Song?>(null) }

    BackHandler(enabled = showPlayer) { showPlayer = false }
    BackHandler(enabled = !showPlayer && showMe) { showMe = false }
    BackHandler(enabled = !showPlayer && !showMe && detail != null) { detail = null }
    val (washBrush, fadeBrush) = headerBrushes(vm.style)

    val q = query.trim().lowercase()
    val visibleSongs = remember(vm.songs, q, ascending) {
        val base = if (q.isEmpty()) vm.songs else vm.songs.filter {
            it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) || it.album.lowercase().contains(q)
        }
        if (ascending) base else base.reversed()
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Black,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                Column(Modifier.navigationBarsPadding()) {
                    if (vm.current != null) MiniPlayer(vm, onOpen = { showPlayer = true }, onQueue = { showQueue = true })
                }
            }
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                val d = detail
                if (showMe) {
                    MeScreen(vm, onBack = { showMe = false })
                } else if (d != null) {
                    Column(Modifier.statusBarsPadding().fillMaxSize()) {
                        DetailScreen(vm, d, onBack = { detail = null }, onAdd = { pickSong = it })
                    }
                } else {
                    // gradient header: title, search, tabs, play / shuffle / count / sort
                    Column(Modifier.fillMaxWidth().background(washBrush).background(fadeBrush).statusBarsPadding().padding(bottom = 4.dp)) {
                        if (searching) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                placeholder = { Text("Search") },
                                leadingIcon = { Icon(Icons.Filled.Search, null) },
                                trailingIcon = {
                                    IconButton(onClick = { query = ""; searching = false }) { Icon(Icons.Filled.Close, "Close search") }
                                },
                                shape = RoundedCornerShape(28.dp),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        } else {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Pulse", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "Music", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White,
                                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.25f)).padding(horizontal = 12.dp, vertical = 3.dp)
                                )
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { searching = true }) { Icon(Icons.Outlined.Search, "Search", tint = Color.White, modifier = Modifier.size(30.dp)) }
                                IconButton(onClick = { showMe = true }) { Icon(Icons.Outlined.AccountCircle, "Me", tint = Color.White, modifier = Modifier.size(32.dp)) }
                            }
                        }
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                            listOf("Songs", "Albums", "Artists", "Playlists").forEachIndexed { i, name ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.clickable { tab = i; detail = null }.padding(vertical = 10.dp)
                                ) {
                                    Text(
                                        name, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                                        color = if (tab == i) Color.White else Color.White.copy(alpha = 0.55f)
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Box(
                                        Modifier.width(32.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                                            .background(if (tab == i) Color.White else Color.Transparent)
                                    )
                                }
                            }
                        }
                        if (tab == 0 && vm.songs.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(42.dp).border(2.dp, Color.White, CircleShape).clip(CircleShape)
                                        .clickable(enabled = visibleSongs.isNotEmpty()) { vm.play(visibleSongs, 0) },
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Filled.PlayArrow, "Play all", tint = Color.White, modifier = Modifier.size(28.dp)) }
                                Spacer(Modifier.width(14.dp))
                                IconButton(onClick = { if (visibleSongs.isNotEmpty()) vm.shuffleAll(visibleSongs) }) {
                                    Icon(Icons.Filled.Shuffle, "Shuffle", tint = Color.White, modifier = Modifier.size(28.dp))
                                }
                                Spacer(Modifier.weight(1f))
                                Text("${visibleSongs.size} Songs", fontSize = 18.sp, color = Color.White.copy(alpha = 0.6f))
                                IconButton(onClick = { ascending = !ascending }) {
                                    Icon(Icons.Filled.SwapVert, "Sort", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(28.dp))
                                }
                            }
                        }
                    }
                    if (!vm.loaded) {
                        Text("Loading your music\u2026", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (vm.songs.isEmpty()) {
                        Text(
                            "No music found on this phone. Songs you add show up here the next time you open the app.",
                            Modifier.padding(24.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        when (tab) {
                            0 -> SongsTab(vm, visibleSongs, onAdd = { pickSong = it })
                            1 -> AlbumsTab(vm, q) { detail = Detail(0, it.toString()) }
                            2 -> ArtistsTab(vm, q) { detail = Detail(1, it) }
                            else -> PlaylistsTab(vm) { detail = Detail(2, it) }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showPlayer,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            PlayerScreen(vm) { showPlayer = false }
        }
    }

    if (showQueue) QueueDialog(vm) { showQueue = false }
    val song = pickSong
    if (song != null) AddToPlaylistDialog(vm, song) { pickSong = null }
}

// ---- lists ---------------------------------------------------------------------------------------------

private fun menuFor(vm: PlayerVM, song: Song, onAdd: (Song) -> Unit, extra: List<Pair<String, () -> Unit>> = emptyList()): List<Pair<String, () -> Unit>> =
    listOf<Pair<String, () -> Unit>>(
        "Play next" to { vm.playNext(song) },
        "Add to queue" to { vm.addToQueue(song) },
        "Add to playlist" to { onAdd(song) }
    ) + extra

@Composable
fun SongRow(song: Song, current: Boolean, menu: List<Pair<String, () -> Unit>>, onClick: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Art(song.artUri, Modifier.size(56.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 18.sp,
                color = if (current) PulsePink else Color.White
            )
            Spacer(Modifier.height(2.dp))
            Text(
                song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp,
                color = if (current) PulsePink.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            IconButton(onClick = { open = true }) {
                Icon(Icons.Filled.MoreVert, "More", tint = if (current) PulsePink else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                menu.forEach { m ->
                    DropdownMenuItem(text = { Text(m.first) }, onClick = { open = false; m.second() })
                }
            }
        }
    }
}

@Composable
private fun PlayButtons(onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onPlay, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Play")
        }
        OutlinedButton(onClick = onShuffle, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Shuffle")
        }
    }
}

@Composable
fun SongsTab(vm: PlayerVM, list: List<Song>, onAdd: (Song) -> Unit) {
    val currentId = vm.current?.mediaId
    if (list.isEmpty()) {
        Text("Nothing matches your search.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
            SongRow(s, s.id.toString() == currentId, menuFor(vm, s, onAdd)) { vm.play(list, i) }
        }
    }
}

@Composable
fun AlbumsTab(vm: PlayerVM, q: String, onOpen: (Long) -> Unit) {
    val list = if (q.isEmpty()) vm.albums else vm.albums.filter { it.name.lowercase().contains(q) || it.artist.lowercase().contains(q) }
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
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
    LazyColumn(Modifier.fillMaxSize()) {
        items(list, key = { it.name }) { a ->
            Row(Modifier.fillMaxWidth().clickable { onOpen(a.name) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text("${a.songs.size} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun PlaylistsTab(vm: PlayerVM, onOpen: (String) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        OutlinedButton(onClick = { creating = true }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("New playlist")
        }
        if (vm.playlists.isEmpty()) {
            Text("No playlists yet. Make one, then add songs from the \u22EE menu on any song.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(vm.playlists, key = { it.name }) { p ->
                Row(Modifier.fillMaxWidth().clickable { onOpen(p.name) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PlaylistPlay, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text("${p.ids.size} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { deleting = p.name }) { Icon(Icons.Filled.Delete, "Delete playlist") }
                }
            }
        }
    }
    if (creating) NewPlaylistDialog(vm, onDone = { creating = false })
    val del = deleting
    if (del != null) {
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete playlist?") },
            text = { Text("\u201C$del\u201D will be removed. Your songs stay on the phone.") },
            confirmButton = { TextButton(onClick = { vm.deletePlaylist(del); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun NewPlaylistDialog(vm: PlayerVM, onDone: () -> Unit, onCreated: (String) -> Unit = {}) {
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("New playlist") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it; error = "" }, singleLine = true, placeholder = { Text("Name") })
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (vm.createPlaylist(name)) { onCreated(name.trim()); onDone() } else error = "Enter a name that is not used yet."
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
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
        title = { Text("Add to playlist") },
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
        confirmButton = { TextButton(onClick = { creating = true }) { Text("New playlist") } },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
    )
}

@Composable
private fun DetailScreen(vm: PlayerVM, d: Detail, onBack: () -> Unit, onAdd: (Song) -> Unit) {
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
        else -> { title = d.key; list = vm.playlistSongs(d.key) }
    }
    val currentId = vm.current?.mediaId
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (list.isEmpty()) {
        Text(if (d.kind == 2) "This playlist is empty. Add songs from the \u22EE menu on any song." else "No songs.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    PlayButtons(onPlay = { vm.play(list, 0) }, onShuffle = { vm.shuffleAll(list) })
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
            val extra = if (d.kind == 2) listOf<Pair<String, () -> Unit>>("Remove from playlist" to { vm.removeFromPlaylist(d.key, s.id) }) else emptyList()
            SongRow(s, s.id.toString() == currentId, menuFor(vm, s, onAdd, extra)) { vm.play(list, i) }
        }
    }
}

// ---- mini player --------------------------------------------------------------------------------------

@Composable
fun MiniPlayer(vm: PlayerVM, onOpen: () -> Unit, onQueue: () -> Unit) {
    val item = vm.current ?: return
    val spin = rememberInfiniteTransition(label = "spin")
    val angle by spin.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(5000, easing = LinearEasing), RepeatMode.Restart),
        label = "angle"
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(CircleShape).background(Color(0xFF222222)).clickable(onClick = onOpen)
            .padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Album artwork thumbnail, matching the reference mini-player.
        Art(item.mediaMetadata.artworkUri, Modifier.size(52.dp), 12.dp)
        Spacer(Modifier.width(14.dp))
        Text(
            item.titleText + " - " + item.artistText,
            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontSize = 17.sp, color = Color.White
        )
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(40.dp).border(2.dp, Color.White, CircleShape).clip(CircleShape).clickable { vm.togglePlay() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                if (vm.isPlaying) "Pause" else "Play", tint = Color.White, modifier = Modifier.size(26.dp)
            )
        }
        IconButton(onClick = onQueue) { Icon(Icons.Filled.QueueMusic, "Queue", tint = Color.White, modifier = Modifier.size(28.dp)) }
    }
}

// ---- full player --------------------------------------------------------------------------------------

@Composable
fun PlayerScreen(vm: PlayerVM, onClose: () -> Unit) {
    var showQueue by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showEq by remember { mutableStateOf(false) }

    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(0f) }

    LaunchedEffect(Unit) {
        while (true) {
            position = vm.position()
            duration = vm.duration()
            now = System.currentTimeMillis()
            delay(400)
        }
    }

    val item = vm.current
    val sleepEnd = vm.extras.getLong("sleep_end", 0L)
    val sleepLeft = if (sleepEnd > now) sleepEnd - now else 0L

    Surface(Modifier.fillMaxSize(), color = Color.Black) {
        Box(Modifier.fillMaxSize()) {
            // Full-screen artwork backdrop inspired by the reference player.
            Art(item?.mediaMetadata?.artworkUri, Modifier.fillMaxSize(), 0.dp)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to Color.Black.copy(alpha = .62f),
                .38f to Color.Black.copy(alpha = .25f),
                1f to Color.Black.copy(alpha = .94f)
            )))
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Close player", tint = Color.White, modifier = Modifier.size(32.dp)) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(item?.titleText ?: "Now playing", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                        Text(item?.artistText ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = Color.White.copy(alpha = .68f), fontSize = 14.sp)
                    }
                    IconButton(onClick = { showEq = true }) { Icon(Icons.Filled.Equalizer, "Sound effects", tint = Color.White) }
                }
                Spacer(Modifier.weight(1f, fill = true))
                // A restrained artwork tile keeps the track identifiable over the immersive backdrop.
                Art(item?.mediaMetadata?.artworkUri, Modifier.fillMaxWidth(.78f).aspectRatio(1f), 18.dp)
                Spacer(Modifier.height(26.dp))
                Text(item?.titleText ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.headlineSmall, color = Color.White, textAlign = TextAlign.Center)
                Text(item?.artistText ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = Color.White.copy(alpha = .72f), textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                val shown = if (dragging) dragValue else position.toFloat()
                val max = if (duration > 0) duration.toFloat() else 1f
                Slider(value = shown.coerceIn(0f, max), onValueChange = { dragging = true; dragValue = it },
                    onValueChangeFinished = { vm.seekTo(dragValue.toLong()); position = dragValue.toLong(); dragging = false },
                    valueRange = 0f..max, colors = androidx.compose.material3.SliderDefaults.colors(
                        thumbColor = PulsePink, activeTrackColor = PulsePink, inactiveTrackColor = Color.White.copy(alpha = .3f)))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmt(shown.toLong()), color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.bodySmall)
                    Text(fmt(duration), color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.toggleShuffle() }) { Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (vm.shuffle) PulsePink else Color.White) }
                    IconButton(onClick = { vm.previous() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Filled.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(36.dp)) }
                    FilledIconButton(onClick = { vm.togglePlay() }, modifier = Modifier.size(74.dp), colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(containerColor = PulsePink)) {
                        Icon(if (vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (vm.isPlaying) "Pause" else "Play", tint = Color.White, modifier = Modifier.size(42.dp))
                    }
                    IconButton(onClick = { vm.next() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Filled.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(36.dp)) }
                    IconButton(onClick = { vm.cycleRepeat() }) {
                        Icon(if (vm.repeat == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repeat",
                            tint = if (vm.repeat == Player.REPEAT_MODE_OFF) Color.White else PulsePink)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = { showSleep = true }) { Icon(Icons.Filled.Bedtime, null, tint = Color.White); Spacer(Modifier.width(6.dp)); Text(if (sleepLeft > 0) "Sleep " + fmt(sleepLeft) else "Sleep timer", color = Color.White) }
                    TextButton(onClick = { showQueue = true }) { Icon(Icons.Filled.QueueMusic, null, tint = Color.White); Spacer(Modifier.width(6.dp)); Text("Queue", color = Color.White) }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    if (showQueue) QueueDialog(vm) { showQueue = false }
    if (showSleep) SleepDialog(vm, sleepLeft > 0) { showSleep = false }
    if (showEq) EqDialog(vm) { showEq = false }
}

@Composable
fun QueueDialog(vm: PlayerVM, onDone: () -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = vm.queueIndex.coerceAtLeast(0))
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Queue (${vm.queue.size})") },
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
                        IconButton(onClick = { vm.removeFromQueue(i) }) { Icon(Icons.Filled.Close, "Remove from queue") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Close") } }
    )
}

@Composable
fun SleepDialog(vm: PlayerVM, active: Boolean, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Sleep timer") },
        text = {
            Column {
                listOf(15, 30, 45, 60, 90).forEach { m ->
                    Text(
                        "$m minutes",
                        Modifier.fillMaxWidth().clickable { vm.setSleep(m); onDone() }.padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                if (active) {
                    HorizontalDivider()
                    Text(
                        "Turn off timer",
                        Modifier.fillMaxWidth().clickable { vm.setSleep(0); onDone() }.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Close") } }
    )
}

@Composable
fun EqDialog(vm: PlayerVM, onDone: () -> Unit) {
    val ex = vm.extras
    val bands = ex.getInt("eq_bands", 0)
    val freqs = ex.getIntArray("eq_freqs")
    val minL = ex.getInt("eq_min", -1500)
    val maxL = ex.getInt("eq_max", 1500)
    val presets = ex.getStringArray("eq_presets")
    val on = ex.getBoolean("eq_on", false)
    var presetMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Equalizer") },
        text = {
            if (bands == 0 || freqs == null) {
                Text("The equalizer is not available on this device.")
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("On", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = on, onCheckedChange = { vm.setEqOn(it) })
                    }
                    if (presets != null && presets.isNotEmpty()) {
                        Box {
                            OutlinedButton(onClick = { presetMenu = true }) { Text("Presets") }
                            DropdownMenu(expanded = presetMenu, onDismissRequest = { presetMenu = false }) {
                                presets.forEachIndexed { i, name ->
                                    DropdownMenuItem(text = { Text(name) }, onClick = { presetMenu = false; vm.setEqPreset(i) })
                                }
                            }
                        }
                    }
                    val levels = ex.getIntArray("eq_levels")
                    for (b in 0 until bands) {
                        val hz = freqs[b]
                        val label = if (hz >= 1000) String.format(Locale.US, "%.1f kHz", hz / 1000.0) else "$hz Hz"
                        val lv = levels?.getOrNull(b) ?: 0
                        Text("$label   ${String.format(Locale.US, "%+.1f dB", lv / 100.0)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Slider(
                            value = lv.toFloat().coerceIn(minL.toFloat(), maxL.toFloat()),
                            onValueChange = { vm.setEqBand(b, it.toInt()) },
                            valueRange = minL.toFloat()..maxL.toFloat(),
                            enabled = on
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Close") } }
    )
}
