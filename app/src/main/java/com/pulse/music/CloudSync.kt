package com.pulse.music

import android.content.Context
import android.net.ConnectivityManager
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.ui.unit.sp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

object CloudSync {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val lock = Mutex()
    var status by mutableStateOf("")
        private set
    var otherAccount by mutableStateOf(false)
        private set
    var backupStatus by mutableStateOf("")
        private set
    private var backingUp = false

    private fun sp(ctx: Context) = ctx.getSharedPreferences("pulse_sync", Context.MODE_PRIVATE)
    fun enabled(ctx: Context) = sp(ctx).getBoolean("on", false)
    fun setEnabled(ctx: Context, on: Boolean) { sp(ctx).edit().putBoolean("on", on).apply() }

    suspend fun sync(ctx: Context, vm: PlayerVM, allowOtherAccount: Boolean = false) = lock.withLock {
        if (!enabled(ctx) || !vm.loaded) return@withLock
        status = "Syncing..."
        status = try {
            withContext(Dispatchers.Main) { run(ctx, vm, allowOtherAccount) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Sync failed. It will try again later."
        }
    }

    private suspend fun run(ctx: Context, vm: PlayerVM, allow: Boolean): String {
        val token = withContext(Dispatchers.IO) { SupabaseAuth.validToken(ctx) } ?: return "Sign in with Google to sync."
        val uid = JSONObject(String(Base64.decode(token.split(".")[1], Base64.URL_SAFE))).getString("sub")
        val owner = sp(ctx).getString("owner", "") ?: ""
        otherAccount = owner.isNotEmpty() && owner != uid && !allow
        if (otherAccount) return "This library was synced with a different account."
        val baseFile = File(ctx.filesDir, "sync_base.json")
        if (owner != uid) baseFile.delete()

        repeat(3) {
            val rows = JSONArray(withContext(Dispatchers.IO) { http(token, "GET", "?select=data,revision", null) })
            val row = rows.optJSONObject(0)
            val remote = row?.getJSONObject("data")
            // no cloud row: never treat that as "everything was deleted"
            val base = if (remote != null && baseFile.exists()) JSONObject(baseFile.readText()) else null
            val local = JSONObject(vm.exportBackup())
            val merged = CloudMerge.merge(base, local, remote)
            val saved = withContext(Dispatchers.IO) {
                if (remote != null && CloudMerge.same(CloudMerge.merge(null, remote, null), merged)) true
                else if (row == null) {
                    http(token, "POST", "", JSONObject().put("data", merged)); true
                } else {
                    val rev = row.getLong("revision")
                    val body = JSONObject().put("data", merged).put("revision", rev + 1)
                    JSONArray(http(token, "PATCH", "?revision=eq.$rev", body)).length() == 1
                }
            }
            if (saved) {
                // keep anything changed on this phone while the network was busy
                val now = JSONObject(vm.exportBackup())
                val result = CloudMerge.merge(local, now, merged)
                if (!CloudMerge.same(CloudMerge.merge(null, now, null), result))
                    check(vm.importBackup(CloudMerge.withLocalIds(result, now).toString()))
                baseFile.writeText(merged.toString())
                sp(ctx).edit().putString("owner", uid).apply()
                return "Synced just now."
            }
        }
        return "Another phone is syncing. Try again."
    }

    private fun http(token: String, method: String, query: String, body: JSONObject?): String {
        val c = URL(SupabaseConfig.URL + "/rest/v1/user_library" + query).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.setRequestProperty("apikey", SupabaseConfig.KEY)
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Prefer", "return=representation")
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            check(c.responseCode in 200..299) { "HTTP ${c.responseCode}" }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** Copies songs to the person's own Drive. Skips files with the same name and size. */
    fun backUpSongs(ctx: Context, songs: List<Song>, mobileData: Boolean) {
        if (backingUp) return
        backingUp = true
        backupStatus = "Checking Drive..."
        scope.launch {
            var done = 0
            var failed = 0
            backupStatus = try {
                withContext(Dispatchers.IO) {
                    val net = ctx.getSystemService(ConnectivityManager::class.java)
                    fun token() = DriveAuth.blocking(ctx) ?: error("Open the Drive page and connect first.")
                    fun waitForWifi() = check(mobileData || !net.isActiveNetworkMetered) { "Paused: connect to Wi-Fi." }
                    waitForWifi()
                    val prefs = ctx.getSharedPreferences("pulse_drive_backup", Context.MODE_PRIVATE)
                    prefs.edit().clear().apply()
                    val folder = DriveApi.folder(token(), prefs) ?: error("No Drive folder.")
                    val have = DriveApi.list(token(), folder).map { it.name to it.size }.toHashSet()
                    for ((i, song) in songs.withIndex()) {
                        waitForWifi()
                        backupStatus = "Song ${i + 1} of ${songs.size}"
                        try {
                            val info = ctx.contentResolver.query(song.uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                                ?.use { if (it.moveToFirst()) it.getString(0) to it.getLong(1) else null }
                            if (info != null && info in have) continue
                            DriveApi.upload(ctx, token(), folder, song.uri)
                            done++
                        } catch (e: java.io.IOException) {
                            failed++
                        }
                    }
                }
                "Uploaded $done, failed $failed."
            } catch (e: Exception) {
                (e.message ?: "Backup failed.") + " Uploaded $done."
            }
            backingUp = false
        }
    }
}

@Composable
fun CloudSyncCard(vm: PlayerVM) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(CloudSync.enabled(ctx)) }
    var mobile by remember { mutableStateOf(false) }
    var songs by remember { mutableStateOf(false) }
    val grey = Color.White.copy(alpha = 0.55f)
    Column(Modifier.fillMaxWidth()) {
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Outlined.Sync, null,
                tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(20.dp)
            )
            androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Sync across phones", color = Color.White, fontSize = 15.sp)
                val status = CloudSync.status.ifEmpty { if (on) "On" else "Off" }
                Text(status, color = if (on && status.startsWith("Synced")) Color(0xFF5CE08A) else grey, fontSize = 12.sp)
            }
            Switch(
                on, { on = it; CloudSync.setEnabled(ctx, it); if (it) scope.launch { CloudSync.sync(ctx, vm) } },
                colors = SwitchDefaults.colors(checkedTrackColor = PulsePink, checkedThumbColor = Color.White)
            )
        }
        if (on) androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = 6.dp)) {
            TextButton(onClick = { scope.launch { CloudSync.sync(ctx, vm) } }) { Text("Sync now", color = PulsePink) }
            if (CloudSync.otherAccount)
                TextButton(onClick = { scope.launch { CloudSync.sync(ctx, vm, true) } }) { Text("Merge into this account anyway", color = PulsePink) }
        }
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().clickable { songs = !songs }.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Outlined.CloudUpload, null,
                tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(20.dp)
            )
            androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
            Text("Back up songs to Drive", Modifier.weight(1f), color = Color.White, fontSize = 15.sp)
            androidx.compose.material3.Icon(
                if (songs) androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown
                else androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight,
                null, tint = Color.White.copy(alpha = 0.4f), modifier = Modifier.size(20.dp)
            )
        }
        if (songs) Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp)) {
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Allow mobile data for song backup", Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                Switch(mobile, { mobile = it }, colors = SwitchDefaults.colors(checkedTrackColor = PulsePink, checkedThumbColor = Color.White))
            }
            OutlinedButton(onClick = { CloudSync.backUpSongs(ctx, vm.songs, mobile) }) { Text("Back up songs to Drive") }
            Text(CloudSync.backupStatus, color = grey, fontSize = 12.sp)
        }
    }
}
