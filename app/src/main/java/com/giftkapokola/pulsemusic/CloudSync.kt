package com.giftkapokola.pulsemusic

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
    fun enabled(ctx: Context) = sp(ctx).getBoolean("on", true)
    fun setEnabled(ctx: Context, on: Boolean) { sp(ctx).edit().putBoolean("on", on).apply() }

    suspend fun sync(ctx: Context, vm: PlayerVM, allowOtherAccount: Boolean = false, force: Boolean = false) = lock.withLock {
        if (!enabled(ctx) || !vm.loaded) return@withLock
        status = "Syncing..."
        status = try {
            withContext(Dispatchers.Main) { run(ctx, vm, allowOtherAccount, force) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Sync failed. It will try again later."
        }
    }

    private suspend fun run(ctx: Context, vm: PlayerVM, allow: Boolean, force: Boolean): String {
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
            val local = coversToCloud(ctx, token, uid, withSettings(ctx, JSONObject(vm.exportBackup())))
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
                val nowRaw = JSONObject(vm.exportBackup())
                val now = coversToCloud(ctx, token, uid, withSettings(ctx, nowRaw))
                val result = CloudMerge.merge(local, now, merged)
                // a cover that could not be downloaded earlier is retried once per app run
                val retry = !retriedCovers && hasCloudCovers(nowRaw)
                if (retry || !CloudMerge.same(CloudMerge.merge(null, now, null), result)) {
                    retriedCovers = true
                    val restored = coversToLocal(ctx, token, uid, result)
                    check(vm.importBackup(CloudMerge.withLocalIds(restored, nowRaw).toString()))
                    // settings from another phone: save them, then redraw with the new look right away
                    // (language and list sorting take effect the next time the app opens)
                    if (applySettings(ctx, result.optJSONObject("settings"))) {
                        FontStore.load(ctx); ThemeMode.load(ctx); RowDensity.load(ctx)
                        PersonalizeState.reload(ctx); vm.reloadSettings()
                        try { PulseWidget.render(ctx) } catch (t: Throwable) { }
                    }
                }
                baseFile.writeText(merged.toString())
                sp(ctx).edit().putString("owner", uid).apply()
                // lyrics are synced after the library; a problem here must not make the whole sync fail
                try { syncLyrics(ctx, token, uid, vm, force) } catch (e: CancellationException) { throw e } catch (e: Exception) { }
                return "Synced just now."
            }
        }
        return "Another phone is syncing. Try again."
    }

    // ---- display settings -----------------------------------------------------------------------
    // Look and layout choices (theme, font, text size, player style, sorting, language ...). Only keys the person
    // has actually set are sent, so a new phone's defaults never overwrite what is saved in the cloud.
    // Sound and equalizer settings are NOT included: they stay on each phone.

    private val intKeys = listOf("style", "sort_by", "widget_style")
    private val boolKeys = listOf("sort_asc", "hide_nav", "player_auto_hide", "cover_header", "waveform")
    private val floatKeys = listOf("lyrics_scale", "text_scale")
    private val stringKeys = listOf("language", "style_name", "theme_id", "font_id", "player_style")

    private fun withSettings(ctx: Context, data: JSONObject): JSONObject {
        val out = JSONObject(data.toString())
        val s = JSONObject()
        val p = ctx.getSharedPreferences("pulse_prefs", Context.MODE_PRIVATE)
        try {
            for (k in intKeys) if (p.contains(k)) s.put(k, p.getInt(k, 0))
            for (k in boolKeys) if (p.contains(k)) s.put(k, p.getBoolean(k, false))
            for (k in floatKeys) if (p.contains(k)) s.put(k, Math.round(p.getFloat(k, 1f) * 100) / 100.0)
            for (k in stringKeys) if (p.contains(k)) s.put(k, p.getString(k, "") ?: "")
            val rows = ctx.getSharedPreferences("pulse_rows", Context.MODE_PRIVATE)
            if (rows.contains("compact")) s.put("rows_compact", rows.getBoolean("compact", false))
        } catch (t: ClassCastException) { }
        out.put("settings", s)
        return out
    }

    /** Writes the synced settings to this phone. Returns true when something changed (the caller then reloads the screens). */
    private fun applySettings(ctx: Context, s: JSONObject?): Boolean {
        if (s == null) return false
        val p = ctx.getSharedPreferences("pulse_prefs", Context.MODE_PRIVATE)
        val e = p.edit()
        var changed = false
        try {
            for (k in intKeys) if (s.has(k)) { val v = s.optInt(k); if (!p.contains(k) || p.getInt(k, 0) != v) { e.putInt(k, v); changed = true } }
            for (k in boolKeys) if (s.has(k)) { val v = s.optBoolean(k); if (!p.contains(k) || p.getBoolean(k, false) != v) { e.putBoolean(k, v); changed = true } }
            for (k in floatKeys) if (s.has(k)) { val v = s.optDouble(k).toFloat(); if (!p.contains(k) || Math.abs(p.getFloat(k, 1f) - v) > 0.005f) { e.putFloat(k, v); changed = true } }
            for (k in stringKeys) if (s.has(k)) { val v = s.optString(k); if (!p.contains(k) || p.getString(k, "") != v) { e.putString(k, v); changed = true } }
            if (s.has("rows_compact")) {
                val rows = ctx.getSharedPreferences("pulse_rows", Context.MODE_PRIVATE)
                val v = s.optBoolean("rows_compact")
                if (!rows.contains("compact") || rows.getBoolean("compact", false) != v) { rows.edit().putBoolean("compact", v).apply(); changed = true }
            }
        } catch (t: ClassCastException) { return false }
        if (changed) e.apply()
        return changed
    }

    // ---- lyrics ---------------------------------------------------------------------------------
    // All saved lyrics travel as ONE compressed file (user-lyrics/<user id>/lyrics.json.gz) instead of one
    // request per song. Both sides are merged: songs missing on one side are added, and when the same song
    // differs (for example lyrics you imported yourself) the newer one wins. Runs at most every 10 minutes,
    // or at once when you tap "Sync now".

    private const val LYRICS_BUCKET = "user-lyrics"
    private var lyricsAt = 0L

    private suspend fun syncLyrics(ctx: Context, token: String, uid: String, vm: PlayerVM, force: Boolean) {
        val started = System.currentTimeMillis()
        if (!force && started - lyricsAt < 10 * 60_000L) return
        val songs = vm.songs
        val added = ArrayList<String>()
        var reached = false
        withContext(Dispatchers.IO) {
            val store = LyricsStore(ctx)
            val local = HashMap<String, LyricsResult>()
            val localTime = HashMap<String, Long>()
            for (s in songs) {
                val r = store.load(s.key) ?: continue
                if (r.isEmpty) continue
                local[s.key] = r
                localTime[s.key] = store.modified(s.key)
            }
            val path = "$LYRICS_BUCKET/$uid/lyrics.json.gz"
            val got = storage(token, "GET", "authenticated/$path", null)
            val remote = when {
                got.first in 200..299 ->
                    JSONObject(java.util.zip.GZIPInputStream(got.second.inputStream()).bufferedReader().use { it.readText() })
                got.first == 400 || got.first == 404 -> JSONObject() // nothing saved yet
                else -> return@withContext
            }
            reached = true

            fun sameAs(o: JSONObject, r: LyricsResult) =
                o.optString("lrc") == r.lrc && o.optString("plain") == r.plain && o.optBoolean("i") == r.instrumental

            // this phone -> cloud: songs the cloud lacks, or where this phone's copy is newer
            var upload = false
            for ((k, mine) in local) {
                val theirs = remote.optJSONObject(k)
                if (theirs != null && sameAs(theirs, mine)) continue
                val t = localTime[k] ?: 0L
                if (theirs == null || t > theirs.optLong("t")) {
                    remote.put(k, JSONObject().put("lrc", mine.lrc).put("plain", mine.plain).put("i", mine.instrumental).put("t", t))
                    upload = true
                }
            }
            // cloud -> this phone: songs this phone lacks, or where the cloud copy is newer
            for (k in remote.keys().asSequence().toList()) {
                val theirs = remote.optJSONObject(k) ?: continue
                val cur = local[k] ?: store.load(k)?.takeIf { !it.isEmpty }
                val identical = cur != null && sameAs(theirs, cur)
                val curT = if (cur == null) 0L else (localTime[k] ?: store.modified(k))
                if (cur == null || (!identical && theirs.optLong("t") > curT)) {
                    store.save(k, LyricsResult(theirs.optString("lrc"), theirs.optString("plain"), theirs.optBoolean("i")), theirs.optLong("t"))
                    added.add(k)
                }
            }
            if (upload) {
                val bytes = java.io.ByteArrayOutputStream().also { b ->
                    java.util.zip.GZIPOutputStream(b).use { it.write(remote.toString().toByteArray(Charsets.UTF_8)) }
                }.toByteArray()
                val r = storage(token, "POST", path, bytes, "application/gzip")
                if (r.first !in 200..299) reached = false // try again next time
            }
        }
        if (reached) lyricsAt = started
        added.forEach { vm.markLyrics(it) } // shows the Lyric badge on restored songs
    }

    // ---- cover pictures -------------------------------------------------------------------------
    // Covers are files inside the app, so they are copied to a private Storage bucket (user-covers/<user id>/)
    // and the synced data refers to them as "cloud:<file name>" instead of a path on this phone.

    private const val BUCKET = "user-covers"
    private var retriedCovers = false

    private fun storage(token: String, method: String, path: String, body: ByteArray?, contentType: String = "image/jpeg"): Pair<Int, ByteArray> {
        val c = URL(SupabaseConfig.URL + "/storage/v1/object/" + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("apikey", SupabaseConfig.KEY)
            c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                c.setRequestProperty("Content-Type", contentType)
                c.setRequestProperty("x-upsert", "true")
                c.doOutput = true
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            val stream = if (code >= 400) c.errorStream else c.inputStream
            return Pair(code, stream?.use { it.readBytes() } ?: ByteArray(0))
        } finally {
            c.disconnect()
        }
    }

    private fun hasCloudCovers(data: JSONObject): Boolean {
        val fixes = data.optJSONObject("fixes") ?: return false
        return fixes.keys().asSequence().any { fixes.optJSONObject(it)?.optString("art", "")?.startsWith("cloud:") == true }
    }

    /** Uploads this phone's cover files and swaps their paths for "cloud:<name>". A failed upload keeps the path and retries next sync. */
    private suspend fun coversToCloud(ctx: Context, token: String, uid: String, data: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val out = JSONObject(data.toString())
        val fixes = out.optJSONObject("fixes") ?: return@withContext out
        val prefs = sp(ctx)
        val done = HashSet(prefs.getStringSet("covers_$uid", emptySet()) ?: emptySet())
        var changed = false
        for (key in fixes.keys().asSequence().toList()) {
            val fix = fixes.optJSONObject(key) ?: continue
            val art = fix.optString("art", "")
            if (!art.startsWith("file://")) continue
            val file = File(android.net.Uri.parse(art).path ?: continue)
            if (!file.exists()) { fix.put("art", ""); continue } // the picture is gone (e.g. after a reinstall)
            val name = file.name
            if (name !in done) {
                val r = try { storage(token, "POST", "$BUCKET/$uid/$name", file.readBytes()) } catch (e: java.io.IOException) { null }
                if (r == null || r.first !in 200..299) continue
                done.add(name); changed = true
            }
            fix.put("art", "cloud:$name")
        }
        if (changed) prefs.edit().putStringSet("covers_$uid", done).apply()
        out
    }

    /** Downloads any cover this phone does not have yet and turns "cloud:<name>" back into a file path. */
    private suspend fun coversToLocal(ctx: Context, token: String, uid: String, data: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val out = JSONObject(data.toString())
        val fixes = out.optJSONObject("fixes") ?: return@withContext out
        val dir = File(ctx.filesDir, "covers").apply { mkdirs() }
        val prefs = sp(ctx)
        val done = HashSet(prefs.getStringSet("covers_$uid", emptySet()) ?: emptySet())
        for (key in fixes.keys().asSequence().toList()) {
            val fix = fixes.optJSONObject(key) ?: continue
            val art = fix.optString("art", "")
            if (!art.startsWith("cloud:")) continue
            val name = art.removePrefix("cloud:")
            if (name.isEmpty() || name.contains("/") || name.contains("..")) continue
            val file = File(dir, name)
            if (!file.exists()) {
                val r = try { storage(token, "GET", "authenticated/$BUCKET/$uid/$name", null) } catch (e: java.io.IOException) { null }
                if (r == null || r.first !in 200..299 || r.second.size < 500) continue // keep the cloud reference, try again later
                file.writeBytes(r.second)
            }
            done.add(name)
            fix.put("art", android.net.Uri.fromFile(file).toString())
        }
        prefs.edit().putStringSet("covers_$uid", done).apply()
        out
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
                on, { on = it; CloudSync.setEnabled(ctx, it); if (it) scope.launch { CloudSync.sync(ctx, vm, force = true) } },
                colors = SwitchDefaults.colors(checkedTrackColor = PulsePink, checkedThumbColor = Color.White)
            )
        }
        if (on) androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = 6.dp)) {
            TextButton(onClick = { scope.launch { CloudSync.sync(ctx, vm, force = true) } }) { Text("Sync now", color = PulsePink) }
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
