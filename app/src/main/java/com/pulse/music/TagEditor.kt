package com.pulse.music

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.images.ArtworkFactory
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

/** Which song's tag editor is open (null = none). */
object TagEditorHost { var song by mutableStateOf<Song?>(null) }

class TagValues(
    val title: String, val artist: String, val album: String,
    val albumArtist: String, val genre: String, val year: String, val track: String
)

/** Reads and writes the tags inside the music file itself (MP3, M4A, FLAC, OGG, WAV, WMA). */
object TagFile {
    private fun dir(ctx: Context) = File(ctx.cacheDir, "tags").apply { mkdirs() }

    fun cleanup(ctx: Context) { try { dir(ctx).listFiles()?.forEach { it.delete() } } catch (t: Throwable) { } }

    fun extension(song: Song): String = song.fileName.substringAfterLast('.', "").ifEmpty { "mp3" }.lowercase()

    /** Current values, read quickly from the phone (no copy of the file needed). */
    fun prefill(ctx: Context, song: Song): TagValues {
        val r = MediaMetadataRetriever()
        val artist = if (song.artist.startsWith("unknown", ignoreCase = true)) "" else song.artist
        val album = if (song.album.startsWith("unknown", ignoreCase = true)) "" else song.album
        return try {
            r.setDataSource(ctx, song.uri)
            fun m(k: Int) = r.extractMetadata(k)?.trim().orEmpty()
            val year = m(MediaMetadataRetriever.METADATA_KEY_YEAR).ifEmpty { m(MediaMetadataRetriever.METADATA_KEY_DATE).take(4) }
            TagValues(
                song.title, artist, album,
                m(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                m(MediaMetadataRetriever.METADATA_KEY_GENRE),
                year,
                m(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).substringBefore('/')
            )
        } catch (t: Throwable) {
            TagValues(song.title, artist, album, "", "", "", if (song.track > 0) song.track.toString() else "")
        } finally {
            try { r.release() } catch (t: Throwable) { }
        }
    }

    /** Both copies of the file in the cache: the untouched original and the edited one. */
    class Prepared(val original: File, val edited: File)

    /**
     * Copies the song to the cache, writes the tags there and checks the result can be read back.
     * Nothing on the phone changes until [commit] is called. Throws if the format is not supported.
     */
    fun prepare(ctx: Context, song: Song, t: TagValues, cover: File?): Prepared {
        cleanup(ctx)
        val ext = extension(song)
        val orig = File(dir(ctx), "orig.$ext")
        val work = File(dir(ctx), "work.$ext")
        val input = ctx.contentResolver.openInputStream(song.uri) ?: throw IOException("Cannot open the file")
        input.use { i -> orig.outputStream().use { o -> i.copyTo(o) } }
        orig.copyTo(work, overwrite = true)

        // The library keeps this flag private in some builds, so set it by reflection (setter first, then the field).
        try {
            val opts = TagOptionSingleton.getInstance()
            try {
                opts.javaClass.getMethod("setAndroid", Boolean::class.javaPrimitiveType).invoke(opts, true)
            } catch (e: Throwable) {
                opts.javaClass.getDeclaredField("isAndroid").apply { isAccessible = true }.setBoolean(opts, true)
            }
        } catch (e: Throwable) { /* flag not present in this build: nothing to set */ }
        val af = AudioFileIO.read(work)
        val tag = af.tagOrCreateAndSetDefault
        fun put(key: FieldKey, v: String) {
            try { if (v.isBlank()) tag.deleteField(key) else tag.setField(key, v.trim()) } catch (e: Throwable) { /* a format may not have this field */ }
        }
        put(FieldKey.TITLE, t.title)
        put(FieldKey.ARTIST, t.artist)
        put(FieldKey.ALBUM, t.album)
        put(FieldKey.ALBUM_ARTIST, t.albumArtist)
        put(FieldKey.GENRE, t.genre)
        put(FieldKey.YEAR, t.year)
        put(FieldKey.TRACK, t.track)
        if (cover != null) {
            // getNew() exists in both the desktop and the Android build of the library (createArtworkFromFile does not)
            val bytes = cover.readBytes()
            val art = ArtworkFactory.getNew()
            art.binaryData = bytes
            art.mimeType = if (bytes.size > 3 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()) "image/png" else "image/jpeg"
            art.pictureType = 3
            try { tag.deleteArtworkField() } catch (e: Throwable) { }
            tag.setField(art)
        }
        af.commit()

        // read it back: if this fails the real file is never touched
        val check = AudioFileIO.read(work).tag ?: throw IOException("The edited file has no tag")
        if (t.title.isNotBlank() && check.getFirst(FieldKey.TITLE) != t.title.trim()) throw IOException("The edited file did not keep the title")
        return Prepared(orig, work)
    }

    /** Replaces the song's file content with the edited copy. If writing fails halfway the original is put back. */
    fun commit(ctx: Context, uri: Uri, p: Prepared) {
        try {
            val out = ctx.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot write the file")
            out.use { o -> p.edited.inputStream().use { it.copyTo(o) } }
        } catch (t: Throwable) {
            try {
                ctx.contentResolver.openOutputStream(uri, "wt")?.use { o -> p.original.inputStream().use { it.copyTo(o) } }
            } catch (t2: Throwable) { /* nothing more we can do */ }
            throw t
        }
    }

    /** Path of the song's file (needed to ask the phone to re-read it). */
    fun path(ctx: Context, song: Song): String? = try {
        ctx.contentResolver.query(song.uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (t: Throwable) { null }

    /** Asks the phone to read the file's tags again; waits a few seconds at most. */
    suspend fun rescan(ctx: Context, song: Song) {
        val path = path(ctx, song) ?: run { kotlinx.coroutines.delay(1500); return }
        withTimeoutOrNull(4000L) {
            suspendCancellableCoroutine<Unit> { cont ->
                MediaScannerConnection.scanFile(ctx, arrayOf(path), null) { _, _ -> if (cont.isActive) cont.resume(Unit) }
            }
        }
    }

    /** Shrinks a picked picture to a normal cover size and saves it in the app. Returns null if it cannot be read. */
    fun saveCover(ctx: Context, src: Uri): File? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(src)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
        val bmp = ctx.contentResolver.openInputStream(src)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        if (bmp == null) null else {
            val side = maxOf(bmp.width, bmp.height)
            val scaled = if (side > 1000) {
                val f = 1000f / side
                Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt().coerceAtLeast(1), (bmp.height * f).toInt().coerceAtLeast(1), true)
            } else bmp
            val dir = File(ctx.filesDir, "covers").apply { mkdirs() }
            val f = File(dir, "cover_" + System.currentTimeMillis() + ".jpg")
            f.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            f
        }
    } catch (t: Throwable) { null }
}

// ---- permission to change a file ----------------------------------------------------------------------------

/** Android asks the person once before an app may change a music file it did not create. */
class WriteAccess(private val ctx: Context) {
    var pending: ((Boolean) -> Unit)? = null
    var sender: ((IntentSenderRequest) -> Unit)? = null
    var perm: ((String) -> Unit)? = null

    fun request(uri: Uri, cb: (Boolean) -> Unit) {
        when {
            Build.VERSION.SDK_INT >= 30 -> try {
                val ps = MediaStore.createWriteRequest(ctx.contentResolver, listOf(uri))
                pending = cb
                sender?.invoke(IntentSenderRequest.Builder(ps.intentSender).build())
            } catch (t: Throwable) { cb(false) }
            Build.VERSION.SDK_INT == 29 -> askQ(uri, cb)
            else -> {
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) cb(true)
                else { pending = cb; perm?.invoke(Manifest.permission.WRITE_EXTERNAL_STORAGE) }
            }
        }
    }

    @RequiresApi(29)
    private fun askQ(uri: Uri, cb: (Boolean) -> Unit) {
        try {
            ctx.contentResolver.openFileDescriptor(uri, "rw")?.close() // "rw" does not empty the file
            cb(true)
        } catch (e: RecoverableSecurityException) {
            pending = cb
            sender?.invoke(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
        } catch (t: Throwable) {
            cb(false)
        }
    }
}

@Composable
fun rememberWriteAccess(): WriteAccess {
    val ctx = LocalContext.current
    val wa = remember { WriteAccess(ctx) }
    val sender = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val cb = wa.pending
        wa.pending = null
        cb?.invoke(r.resultCode == Activity.RESULT_OK)
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val cb = wa.pending
        wa.pending = null
        cb?.invoke(ok)
    }
    wa.sender = { sender.launch(it) }
    wa.perm = { perm.launch(it) }
    return wa
}

// ---- the editor ----------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagEditorSheet(vm: PlayerVM, song: Song) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val access = rememberWriteAccess()

    var title by remember(song.id) { mutableStateOf(song.title) }
    var artist by remember(song.id) { mutableStateOf(if (song.artist.startsWith("unknown", true)) "" else song.artist) }
    var album by remember(song.id) { mutableStateOf(if (song.album.startsWith("unknown", true)) "" else song.album) }
    var albumArtist by remember(song.id) { mutableStateOf("") }
    var genre by remember(song.id) { mutableStateOf("") }
    var year by remember(song.id) { mutableStateOf("") }
    var track by remember(song.id) { mutableStateOf(if (song.track > 0) song.track.toString() else "") }
    var cover by remember(song.id) { mutableStateOf<File?>(null) }
    var busy by remember(song.id) { mutableStateOf(false) }
    var message by remember(song.id) { mutableStateOf("") }

    LaunchedEffect(song.id) {
        val v = withContext(Dispatchers.IO) { TagFile.prefill(ctx, song) }
        albumArtist = v.albumArtist; genre = v.genre; year = v.year
        if (v.track.isNotEmpty()) track = v.track
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val f = withContext(Dispatchers.IO) { TagFile.saveCover(ctx, uri) }
            if (f != null) { cover?.delete(); cover = f } else message = "That picture could not be read."
        }
    }

    // closing without saving: throw away a picture that was picked but not used
    fun close() { cover?.delete(); TagEditorHost.song = null }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) close() },
        sheetState = rememberBottomSheetState(SheetValue.Hidden),
        containerColor = AppCardAlt,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Art(cover?.let { Uri.fromFile(it) } ?: song.artUri, Modifier.size(72.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.t_edit_tags), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        "Saved inside the music file, so other apps see the change too.",
                        fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.t_tag_title)) })
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(artist, { artist = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.t_tag_artist)) })
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(album, { album = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.t_tag_album)) })
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(albumArtist, { albumArtist = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.t_tag_album_artist)) })
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(genre, { genre = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.t_tag_genre)) })
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    year, { year = it.filter { c -> c.isDigit() }.take(4) }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.t_tag_year)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(
                    track, { track = it.filter { c -> c.isDigit() }.take(3) }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.t_tag_track)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { picker.launch("image/*") }, enabled = !busy) {
                    Text(if (cover == null) "Choose cover picture" else "Change cover picture", color = Color.White)
                }
                if (cover != null) Text(stringResource(R.string.t_new_cover_ready), fontSize = 13.sp, color = PulsePink)
            }
            Spacer(Modifier.height(14.dp))
            Button(
                enabled = title.isNotBlank() && !busy,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = PulsePink, contentColor = Color.White),
                onClick = {
                    busy = true; message = ""
                    val values = TagValues(title, artist, album, albumArtist, genre, year, track)
                    val coverFile = cover
                    scope.launch {
                        val prepared = try {
                            withContext(Dispatchers.IO) { TagFile.prepare(ctx, song, values, coverFile) }
                        } catch (t: Throwable) {
                            null
                        }
                        if (prepared == null) {
                            TagFile.cleanup(ctx)
                            message = "This file could not be edited (the format may not support tags)."
                            busy = false
                        } else {
                            access.request(song.uri) { granted ->
                                if (!granted) {
                                    TagFile.cleanup(ctx)
                                    message = "Android did not allow changing this file."
                                    busy = false
                                } else scope.launch {
                                    val ok = try { withContext(Dispatchers.IO) { TagFile.commit(ctx, song.uri, prepared); true } } catch (t: Throwable) { false }
                                    TagFile.cleanup(ctx)
                                    if (!ok) {
                                        message = "Writing the file failed. The original was kept."
                                        busy = false
                                    } else {
                                        finishWrite(ctx, vm, song, values, coverFile)
                                        TagEditorHost.song = null
                                    }
                                }
                            }
                        }
                    }
                }
            ) { Text(stringResource(R.string.t_save_to_file)) }
            if (busy) {
                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = PulsePink, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.t_working), fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
                }
            }
            if (message.isNotEmpty()) Text(message, Modifier.padding(top = 14.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(20.dp))
        }
    }
}

/**
 * After the file was written: show the new info at once, let the phone read the file again, and move the song's
 * favorites / playlists / play counts to its new key so nothing is lost.
 */
private suspend fun finishWrite(ctx: Context, vm: PlayerVM, song: Song, v: TagValues, cover: File?) {
    val oldKey = song.key
    val newArt = cover?.let { Uri.fromFile(it).toString() } ?: song.artOverride
    if (cover != null && song.artOverride.isNotEmpty()) CoverArt.delete(song.artOverride)
    // right away: the app shows the new values (the key stays the same through the existing "fix" mechanism)
    vm.fixSong(
        song, v.title.trim(), v.artist.trim().ifEmpty { "Unknown artist" },
        v.album.trim().ifEmpty { "Unknown album" }, newArt
    )
    TagFile.rescan(ctx, song)
    vm.reloadAndWait()
    val fresh = vm.songById(song.id) ?: return
    if (fresh.key != oldKey) {
        // the phone now reports the new tags: the in-app fix is no longer needed, only a cover picture is kept
        vm.rekeySong(oldKey, fresh.key)
        if (newArt.isNotEmpty()) {
            SongFixStore(ctx).put(fresh.key, fresh.title, fresh.artist, fresh.album, newArt)
        }
        vm.reloadAndWait()
    }
}
