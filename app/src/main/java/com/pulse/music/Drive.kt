package com.pulse.music

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Google Drive, optional. "drive.readonly" lets Pulse list and stream the music already in the user's Drive;
 * "drive.file" lets it upload into its own "Pulse Music" folder. Pulse never edits or deletes other files.
 * The Android OAuth client is matched by package name + signing key, so no client id is needed in code.
 */
object DriveAuth {
    private const val SCOPE_FILE = "https://www.googleapis.com/auth/drive.file"
    private const val SCOPE_READ = "https://www.googleapis.com/auth/drive.readonly"

    @Volatile private var token: String? = null
    @Volatile private var tokenAt = 0L

    fun request(): AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE_FILE), Scope(SCOPE_READ))).build()

    fun accept(r: AuthorizationResult) {
        token = r.accessToken
        tokenAt = System.currentTimeMillis()
    }

    /** A valid access token, or null if the user has to sign in again. Blocks: call it off the main thread. */
    fun blocking(ctx: Context): String? {
        val t = token
        if (t != null && System.currentTimeMillis() - tokenAt < 45 * 60_000L) return t
        return try {
            val r = Tasks.await(Identity.getAuthorizationClient(ctx).authorize(request()), 20, TimeUnit.SECONDS)
            if (r.hasResolution() || r.accessToken == null) null else { accept(r); r.accessToken }
        } catch (e: Exception) {
            null
        }
    }
}

data class DriveFile(val id: String, val name: String, val size: Long) {
    val title: String get() = name.substringBeforeLast('.')
    fun toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId("drive:$id")
        .setUri("https://www.googleapis.com/drive/v3/files/$id?alt=media")
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setArtist("Google Drive").setIsPlayable(true).build()
        )
        .build()
}

object DriveApi {
    private const val API = "https://www.googleapis.com/drive/v3/files"
    private const val FOLDER_NAME = "Pulse Music"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun get(url: String, token: String): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("Authorization", "Bearer $token")
            if (c.responseCode !in 200..299) throw java.io.IOException("Drive error " + c.responseCode)
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }

    /** The "Pulse Music" folder (made on first use). */
    fun folder(token: String, sp: android.content.SharedPreferences): String {
        sp.getString("folder", null)?.let { return it }
        val q = "name='$FOLDER_NAME' and mimeType='application/vnd.google-apps.folder' and trashed=false"
        val found = get("$API?q=${enc(q)}&fields=${enc("files(id)")}&pageSize=1", token).optJSONArray("files")
        var id = found?.optJSONObject(0)?.optString("id").orEmpty()
        if (id.isEmpty()) {
            val c = URL("$API?fields=id").openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Authorization", "Bearer $token")
                c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                val body = JSONObject().put("name", FOLDER_NAME).put("mimeType", "application/vnd.google-apps.folder")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                if (c.responseCode !in 200..299) throw java.io.IOException("Drive error " + c.responseCode)
                id = JSONObject(c.inputStream.bufferedReader().use { it.readText() }).getString("id")
            } finally {
                c.disconnect()
            }
        }
        sp.edit().putString("folder", id).apply()
        return id
    }

    /** Every audio file in the user's Drive (not in the bin). */
    fun list(token: String): List<DriveFile> {
        val out = ArrayList<DriveFile>()
        var page: String? = null
        do {
            val q = "trashed=false and mimeType contains 'audio/'"
            var url = "$API?q=${enc(q)}&fields=${enc("nextPageToken,files(id,name,size)")}&pageSize=200&orderBy=name"
            if (page != null) url += "&pageToken=" + enc(page)
            val j = get(url, token)
            val arr = j.optJSONArray("files")
            if (arr != null) for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(DriveFile(o.getString("id"), o.optString("name", "Song"), o.optString("size", "0").toLongOrNull() ?: 0L))
            }
            page = j.optString("nextPageToken", "").ifEmpty { null }
        } while (page != null)
        return out
    }

    /** Uploads one song from the phone into the Pulse Music folder, streaming (no big copy in memory). */
    fun upload(ctx: Context, token: String, folderId: String, uri: Uri) {
        val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "song.mp3"
        val mime = ctx.contentResolver.getType(uri)?.takeIf { it.startsWith("audio/") } ?: "audio/mpeg"
        val boundary = "pulse" + System.currentTimeMillis()
        val meta = JSONObject().put("name", name).put("parents", org.json.JSONArray().put(folderId)).toString()
        val c = URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 15000
            c.readTimeout = 120000
            c.setChunkedStreamingMode(256 * 1024)
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
            c.outputStream.use { os ->
                os.write(("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$boundary\r\nContent-Type: $mime\r\n\r\n").toByteArray())
                ctx.contentResolver.openInputStream(uri)?.use { it.copyTo(os, 64 * 1024) }
                os.write("\r\n--$boundary--".toByteArray())
            }
            if (c.responseCode !in 200..299) throw java.io.IOException("Upload failed (" + c.responseCode + ")")
        } finally {
            c.disconnect()
        }
    }
}

private fun mb(bytes: Long) = if (bytes <= 0) "" else String.format("%.1f MB", bytes / 1048576.0)

@Composable
fun DrivePage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sp = remember { ctx.applicationContext.getSharedPreferences("pulse_drive", Context.MODE_PRIVATE) }
    var connected by remember { mutableStateOf(sp.getBoolean("on", false) && sp.getBoolean("ro", false)) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var files by remember { mutableStateOf<List<DriveFile>>(emptyList()) }

    fun load() {
        scope.launch {
            busy = true
            status = ""
            try {
                files = withContext(Dispatchers.IO) {
                    val t = DriveAuth.blocking(ctx) ?: throw IllegalStateException("Please sign in again.")
                    DriveApi.list(t)
                }
                if (files.isEmpty()) status = "No audio files found in your Drive."
            } catch (e: Exception) {
                if (e.message == "Please sign in again.") connected = false
                status = e.message ?: "Could not load your Drive."
            }
            busy = false
        }
    }

    val signInLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        try {
            DriveAuth.accept(Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(res.data))
            sp.edit().putBoolean("on", true).putBoolean("ro", true).apply()
            connected = true
            load()
        } catch (e: Exception) {
            status = "Sign-in was cancelled or failed."
        }
    }

    fun connect() {
        status = ""
        Identity.getAuthorizationClient(ctx).authorize(DriveAuth.request())
            .addOnSuccessListener { r ->
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) {
                    signInLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                } else {
                    DriveAuth.accept(r)
                    sp.edit().putBoolean("on", true).putBoolean("ro", true).apply()
                    connected = true
                    load()
                }
            }
            .addOnFailureListener { status = "Sign-in failed: " + (it.message ?: "unknown error") }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            var done = 0
            try {
                withContext(Dispatchers.IO) {
                    val t = DriveAuth.blocking(ctx) ?: throw IllegalStateException("Please sign in again.")
                    val fid = DriveApi.folder(t, sp)
                    for (u in uris) { DriveApi.upload(ctx, t, fid, u); done++ }
                }
                status = "Uploaded $done song" + if (done == 1) "." else "s."
            } catch (e: Exception) {
                status = (e.message ?: "Upload failed.") + " ($done of ${uris.size} uploaded)"
            }
            busy = false
            load()
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) { if (connected) load() }

    PageFrame(vm, "Google Drive", onBack) {
        PageCard {
            Text(
                "Optional. Connect your own Google account to play the music already in your Drive. " +
                    "Pulse only reads audio files (and uploads into a \"Pulse Music\" folder if you choose). Local music keeps working without this.",
                color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, modifier = Modifier.padding(vertical = 10.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        if (!connected) {
            Button(onClick = { connect() }, modifier = Modifier.fillMaxWidth()) { Text("Connect Google Drive") }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { picker.launch(arrayOf("audio/*")) }, enabled = !busy) { Text("Upload songs") }
                TextButton(onClick = { load() }, enabled = !busy) { Text("Refresh") }
                TextButton(onClick = {
                    sp.edit().putBoolean("on", false).putBoolean("ro", false).remove("folder").apply()
                    connected = false
                    files = emptyList()
                    status = ""
                }) { Text("Disconnect") }
            }
        }
        if (busy) {
            Spacer(Modifier.height(12.dp))
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        if (status.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(status, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
        }
        if (connected && files.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            PageCard {
                files.forEachIndexed { i, f ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.playItems(files.map { it.toMediaItem() }, i) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.MusicNote, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(22.dp))
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.title, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val s = mb(f.size)
                            if (s.isNotEmpty()) Text(s, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
