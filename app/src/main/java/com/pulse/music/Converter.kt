package com.pulse.music

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileDescriptor
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * Takes the sound out of a video and saves it as an audio file (.m4a) in Music/Pulse.
 * The sound is copied as it is, so there is no quality loss and it is quick.
 */
object AudioExtract {
    /** Returns null when it worked, otherwise a short message for the person. */
    fun extract(ctx: Context, src: Uri, baseName: String): String? {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(ctx, src, null)
            var track = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) { track = i; fmt = f; break }
            }
            if (track < 0 || fmt == null) return "This video has no sound."
            ex.selectTrack(track)
            val format: MediaFormat = fmt
            val fileName = baseName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "audio" } + ".m4a"
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Pulse")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val out = ctx.contentResolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                    ?: return "Could not create the file."
                try {
                    val pfd = ctx.contentResolver.openFileDescriptor(out, "rw") ?: throw IllegalStateException("no file")
                    pfd.use { mux(ex, format, it.fileDescriptor) }
                    val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
                    ctx.contentResolver.update(out, done, null, null)
                } catch (t: Throwable) {
                    try { ctx.contentResolver.delete(out, null, null) } catch (_: Throwable) {}
                    return "Could not convert. This sound format is not supported."
                }
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Pulse")
                dir.mkdirs()
                var file = File(dir, fileName)
                var n = 1
                while (file.exists()) { file = File(dir, fileName.removeSuffix(".m4a") + " (" + n + ").m4a"); n++ }
                try {
                    RandomAccessFile(file, "rw").use { mux(ex, format, it.fd) }
                    MediaScannerConnection.scanFile(ctx, arrayOf(file.absolutePath), arrayOf("audio/mp4"), null)
                } catch (t: Throwable) {
                    file.delete()
                    return "Could not convert. This sound format is not supported."
                }
            }
            return null
        } catch (t: Throwable) {
            return "Could not read this video."
        } finally {
            try { ex.release() } catch (_: Throwable) {}
        }
    }

    private fun mux(ex: MediaExtractor, fmt: MediaFormat, fd: FileDescriptor) {
        val mux = MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        try {
            val t = mux.addTrack(fmt)
            mux.start()
            started = true
            val buf = ByteBuffer.allocate(1 shl 20)
            val info = MediaCodec.BufferInfo()
            while (true) {
                buf.clear()
                val size = ex.readSampleData(buf, 0)
                if (size < 0) break
                val key = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0, size, ex.sampleTime, key)
                mux.writeSampleData(t, buf, info)
                ex.advance()
            }
        } finally {
            try { if (started) mux.stop() } catch (_: Throwable) {}
            try { mux.release() } catch (_: Throwable) {}
        }
    }
}

private class ConvertItem(val uri: Uri, val name: String) {
    /** 0 = waiting, 1 = converting, 2 = done, 3 = failed */
    var state by mutableStateOf(0)
    var message by mutableStateOf("")
}

private fun displayName(ctx: Context, uri: Uri): String {
    val raw = try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) { null }
    return raw ?: "video"
}

/** Video to audio: pick videos, the sound is saved to Music/Pulse and shows up in the library. */
@Composable
fun ConverterPage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val items = remember { mutableStateListOf<ConvertItem>() }
    var busy by remember { mutableStateOf(false) }

    fun run() {
        if (busy) return
        busy = true
        scope.launch {
            for (item in items.toList()) {
                if (item.state != 0) continue
                item.state = 1
                val err = withContext(Dispatchers.IO) { AudioExtract.extract(ctx, item.uri, item.name.substringBeforeLast('.')) }
                if (err == null) item.state = 2 else { item.state = 3; item.message = err }
            }
            busy = false
            vm.refresh()
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { items.add(ConvertItem(it, displayName(ctx, it))) }
            run()
        }
    }

    PageFrame(vm, "Audio Converter", onBack) {
        if (items.isEmpty()) {
            Spacer(Modifier.height(90.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(96.dp).clip(CircleShape).background(AppCard), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.MusicNote, null, tint = PulsePink, modifier = Modifier.size(48.dp))
                }
                Spacer(Modifier.height(24.dp))
                Text("Add videos, convert video to audio", fontSize = 17.sp, color = Color.White, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text("Saved to Music/Pulse as .m4a", fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f), textAlign = TextAlign.Center)
                Spacer(Modifier.height(28.dp))
                Button(
                    onClick = { pick.launch(arrayOf("video/*")) },
                    colors = ButtonDefaults.buttonColors(containerColor = PulsePink),
                    modifier = Modifier.fillMaxWidth(0.6f).height(52.dp)
                ) { Text("Add file", color = Color.White, fontSize = 16.sp) }
            }
        } else {
            Spacer(Modifier.height(8.dp))
            items.forEach { item ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(16.dp)).background(AppCard).padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            when (item.state) {
                                0 -> "Waiting"
                                1 -> "Converting..."
                                2 -> "Saved to Music/Pulse"
                                else -> item.message
                            },
                            fontSize = 12.sp, color = if (item.state == 3) Color(0xFFFF6B6B) else Color.White.copy(alpha = 0.55f)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    when (item.state) {
                        1 -> CircularProgressIndicator(color = PulsePink, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                        2 -> Icon(Icons.Filled.Check, null, tint = PulsePink, modifier = Modifier.size(22.dp))
                        3 -> Icon(Icons.Filled.Close, null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(22.dp))
                        else -> {}
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { pick.launch(arrayOf("video/*")) }, enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = PulsePink),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(if (busy) "Converting..." else "Add more files", color = Color.White, fontSize = 16.sp) }
            if (!busy && items.any { it.state == 2 }) {
                Spacer(Modifier.height(10.dp))
                Text("Converted songs now appear in your library.", fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
