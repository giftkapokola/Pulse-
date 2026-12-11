package com.giftkapokola.pulsemusic

import androidx.compose.ui.res.stringResource
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Google Drive, optional. Only the "drive.file" permission is requested: Pulse can use the songs the user
 * picks with Google's file picker, and the "Pulse Music" folder it creates itself. Nothing else in the Drive.
 * The Android OAuth client is matched by package name + signing key, so no client id is needed in code.
 */
object DriveAuth {
    private const val SCOPE_FILE = "https://www.googleapis.com/auth/drive.file"

    @Volatile private var token: String? = null
    @Volatile private var tokenAt = 0L

    fun request(): AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE_FILE))).build()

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
    fun folder(token: String, sp: android.content.SharedPreferences, create: Boolean = true): String? {
        sp.getString("folder", null)?.let { return it }
        val q = "name='$FOLDER_NAME' and mimeType='application/vnd.google-apps.folder' and trashed=false"
        val found = get("$API?q=${enc(q)}&fields=${enc("files(id)")}&pageSize=1", token).optJSONArray("files")
        var id = found?.optJSONObject(0)?.optString("id").orEmpty()
        if (id.isEmpty()) {
            if (!create) return null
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

    /** Songs in the Pulse Music folder (the ones uploaded from this app). */
    fun list(token: String, folderId: String): List<DriveFile> {
        val out = ArrayList<DriveFile>()
        var page: String? = null
        do {
            val q = "'$folderId' in parents and trashed=false and mimeType contains 'audio/'"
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

/** Songs the user picked with Google's picker, kept on the phone. */
object PickedStore {
    fun load(sp: android.content.SharedPreferences): List<DriveFile> = try {
        val arr = JSONArray(sp.getString("picked", "[]"))
        (0 until arr.length()).map { val o = arr.getJSONObject(it); DriveFile(o.getString("id"), o.optString("name", "Song"), o.optLong("size", 0L)) }
    } catch (e: Exception) { emptyList() }

    fun save(sp: android.content.SharedPreferences, list: List<DriveFile>) {
        val arr = JSONArray()
        for (f in list) arr.put(JSONObject().put("id", f.id).put("name", f.name).put("size", f.size))
        sp.edit().putString("picked", arr.toString()).apply()
    }
}

/**
 * Google's own file picker, shown in a web view. Files the user ticks there become available to Pulse
 * (drive.file). Needs an API key and the project number from the Google Cloud project.
 */
private const val PICKER_API_KEY = "AIzaSyBjeplfRXJhq9Mcq59FEaK09CW7XJWO3zA"
private const val PROJECT_NUMBER = "733792999495"

private class PickerBridge(val onDone: (String) -> Unit, val onCancel: () -> Unit) {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    @android.webkit.JavascriptInterface fun done(json: String) { main.post { onDone(json) } }
    @android.webkit.JavascriptInterface fun cancel() { main.post { onCancel() } }
}

private fun pickerHtml(token: String): String = """
<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;height:100%;background:#14040F;color:#fff;font-family:sans-serif}</style>
<script src="https://apis.google.com/js/api.js"></script></head><body><p style="padding:16px">Loading Google Drive...</p>
<script>
var TOKEN=%TOKEN%, KEY=%KEY%, APP=%APP%;
function boot(){
  gapi.load('picker', function(){
    var audio = new google.picker.DocsView(google.picker.ViewId.DOCS)
      .setIncludeFolders(true)
      .setMimeTypes('audio/mpeg,audio/mp4,audio/x-m4a,audio/m4a,audio/aac,audio/flac,audio/x-flac,audio/ogg,audio/wav,audio/x-wav,audio/webm,audio/opus,audio/3gpp,audio/amr');
    var all = new google.picker.DocsView(google.picker.ViewId.DOCS).setIncludeFolders(true);
    var picker = new google.picker.PickerBuilder()
      .addView(audio).addView(all)
      .enableFeature(google.picker.Feature.MULTISELECT_ENABLED)
      .setOAuthToken(TOKEN).setDeveloperKey(KEY).setAppId(APP)
      .setCallback(function(d){
        if (d.action == google.picker.Action.PICKED) {
          Pulse.done(JSON.stringify(d.docs.map(function(x){ return {id:x.id, name:x.name, size:x.sizeBytes||0}; })));
        } else if (d.action == google.picker.Action.CANCEL) { Pulse.cancel(); }
      }).build();
    picker.setVisible(true);
  });
}
if (window.gapi) boot(); else window.onload = boot;
</script></body></html>
""".trimIndent()
    .replace("%TOKEN%", JSONObject.quote(token))
    .replace("%KEY%", JSONObject.quote(PICKER_API_KEY))
    .replace("%APP%", JSONObject.quote(PROJECT_NUMBER))

@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
fun DrivePickerDialog(token: String, onPicked: (List<DriveFile>) -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF14040F)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    android.webkit.WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        // Google's picker lives in an iframe and needs cookies to work inside a web view
                        val cm = android.webkit.CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)
                        webViewClient = android.webkit.WebViewClient()
                        addJavascriptInterface(PickerBridge(
                            onDone = { json ->
                                val list = try {
                                    val arr = JSONArray(json)
                                    (0 until arr.length()).map {
                                        val o = arr.getJSONObject(it)
                                        DriveFile(o.getString("id"), o.optString("name", "Song"), o.optLong("size", 0L))
                                    }
                                } catch (e: Exception) { emptyList() }
                                onPicked(list)
                            },
                            onCancel = onClose
                        ), "Pulse")
                        loadDataWithBaseURL("https://pulse-music.app/", pickerHtml(token), "text/html", "utf-8", null)
                    }
                },
                onRelease = { it.destroy() }
            )
        }
    }
}

private fun mb(bytes: Long) = if (bytes <= 0) "" else String.format("%.1f MB", bytes / 1048576.0)

@Composable
fun DrivePage(vm: PlayerVM, onBack: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sp = remember { ctx.applicationContext.getSharedPreferences("pulse_drive", Context.MODE_PRIVATE) }
    var connected by remember { mutableStateOf(sp.getBoolean("on", false) && sp.getBoolean("v3", false)) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(PickedStore.load(sp)) }
    var cloud by remember { mutableStateOf<List<DriveFile>>(emptyList()) }
    var pickerToken by remember { mutableStateOf<String?>(null) }
    val files = (picked + cloud).distinctBy { it.id }

    fun load() {
        scope.launch {
            busy = true
            status = ""
            try {
                cloud = withContext(Dispatchers.IO) {
                    val t = DriveAuth.blocking(ctx) ?: throw IllegalStateException("Please sign in again.")
                    val fid = DriveApi.folder(t, sp, create = false)
                    if (fid == null) emptyList() else DriveApi.list(t, fid)
                }
                if (files.isEmpty()) status = "No songs yet. Tap \"Add songs from Drive\" or upload some from this phone."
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
            sp.edit().putBoolean("on", true).putBoolean("v3", true).apply()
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
                    sp.edit().putBoolean("on", true).putBoolean("v3", true).apply()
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
                    val fid = DriveApi.folder(t, sp) ?: throw IllegalStateException("Could not open your Pulse folder on Google Drive.")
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

    pickerToken?.let { tk ->
        DrivePickerDialog(
            token = tk,
            onPicked = { list ->
                picked = (picked + list).distinctBy { it.id }
                PickedStore.save(sp, picked)
                pickerToken = null
                status = "Added ${list.size} song" + if (list.size == 1) "." else "s."
            },
            onClose = { pickerToken = null }
        )
    }

    val body: @Composable ColumnScope.() -> Unit = {
        PageCard {
            Text(
                "Optional. Connect your own Google account, then pick songs from your Drive to stream them in Pulse. " +
                    "Pulse can only use the songs you pick (and a \"Pulse Music\" folder it creates for uploads). Local music keeps working without this.",
                color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, modifier = Modifier.padding(vertical = 10.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        if (!connected) {
            Button(onClick = { connect() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.t_connect_drive)) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = {
                    if (PICKER_API_KEY.startsWith("PASTE")) {
                        status = "The Google API key is not set yet."
                    } else {
                        scope.launch {
                            val t = withContext(Dispatchers.IO) { DriveAuth.blocking(ctx) }
                            if (t == null) { connected = false; status = "Please sign in again." } else pickerToken = t
                        }
                    }
                }, enabled = !busy) { Text(stringResource(R.string.t_add_from_drive)) }
                TextButton(onClick = { picker.launch(arrayOf("audio/*")) }, enabled = !busy) { Text(stringResource(R.string.t_upload)) }
                TextButton(onClick = { load() }, enabled = !busy) { Text(stringResource(R.string.t_refresh)) }
                TextButton(onClick = {
                    sp.edit().putBoolean("on", false).putBoolean("v3", false).remove("folder").apply()
                    connected = false
                    cloud = emptyList()
                    picked = emptyList()
                    PickedStore.save(sp, emptyList())
                    status = ""
                }) { Text(stringResource(R.string.t_disconnect)) }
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
                        if (picked.any { it.id == f.id }) {
                            IconButton(onClick = {
                                picked = picked.filter { it.id != f.id }
                                PickedStore.save(sp, picked)
                            }) { Icon(Icons.Filled.Close, "Remove from Pulse", tint = Color.White.copy(alpha = 0.6f)) }
                        }
                    }
                }
            }
        }
    }
    if (onBack != null) {
        PageFrame(vm, "Google Drive", onBack, body)
    } else {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            content = { body(); Spacer(Modifier.height(24.dp)) }
        )
    }
}
