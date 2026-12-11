package com.giftkapokola.pulsemusic

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads the new APK inside the app and hands it to Android's installer.
 * Android always asks the person to confirm the install, and the new APK must be signed with the same key.
 */
internal object AppUpdater {
    private const val RELEASES = "https://github.com/giftkapokola/pulse/releases/download/"

    private fun apkFile(ctx: Context): File = File(File(ctx.cacheDir, "updates").apply { mkdirs() }, "PulseMusic.apk")

    /** Downloads build [build]. Returns null when it worked, or a short error message. [onProgress] gets 0..1, or -1 when the size is unknown. */
    suspend fun download(ctx: Context, build: Int, onProgress: (Float) -> Unit): String? = withContext(Dispatchers.IO) {
        val out = apkFile(ctx)
        val tmp = File(out.parentFile, "PulseMusic.part")
        var conn: HttpURLConnection? = null
        try {
            tmp.delete()
            // by tag, so it also works when the release is marked as a pre-release
            conn = URL(RELEASES + "v1.0." + build + "/PulseMusic.apk").openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.instanceFollowRedirects = true
            if (conn.responseCode !in 200..299) return@withContext "Download failed (code ${conn.responseCode})."
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var last = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        ensureActive()
                        output.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - last > 150) {
                            last = now
                            onProgress(if (total > 0) done.toFloat() / total else -1f)
                        }
                    }
                }
            }
            if (tmp.length() < 1_000_000 || !looksLikeApk(tmp)) {
                tmp.delete()
                return@withContext "The downloaded file is not a valid update."
            }
            out.delete()
            if (!tmp.renameTo(out)) return@withContext "Could not save the update."
            onProgress(1f)
            null
        } catch (e: CancellationException) {
            tmp.delete()
            throw e
        } catch (e: Exception) {
            tmp.delete()
            "Download failed. Check your internet connection."
        } finally {
            conn?.disconnect()
        }
    }

    /** An APK is a zip file, so it starts with "PK". */
    private fun looksLikeApk(f: File): Boolean = try {
        f.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }
    } catch (e: Exception) { false }

    fun canInstall(ctx: Context): Boolean = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** Opens the Android screen where the person lets Pulse install apps (needed once). */
    fun openInstallPermission(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) { }
    }

    /** Opens Android's installer for the downloaded file. */
    fun install(ctx: Context): Boolean = try {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", apkFile(ctx))
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (e: Exception) { false }
}

/** "Update available" dialog: Update downloads inside the app with a progress bar, then opens the installer. */
@Composable
fun UpdateDialog(latest: Int, onClose: () -> Unit, onLater: () -> Unit = onClose) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableIntStateOf(0) }          // 0 ask, 1 downloading, 2 ready, 3 failed
    var progress by remember { mutableFloatStateOf(-1f) }
    var error by remember { mutableStateOf("") }
    var needPermission by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun tryInstall() {
        if (!AppUpdater.canInstall(ctx)) {
            needPermission = true
            AppUpdater.openInstallPermission(ctx)
            return
        }
        needPermission = false
        if (!AppUpdater.install(ctx)) { error = "Could not open the installer."; phase = 3 }
    }

    fun start() {
        phase = 1
        progress = 0f
        job = scope.launch {
            val err = AppUpdater.download(ctx, latest) { progress = it }
            if (err == null) { phase = 2; tryInstall() } else { error = err; phase = 3 }
        }
    }

    AlertDialog(
        onDismissRequest = { if (phase != 1) onLater() },
        title = {
            Text(
                when (phase) {
                    1 -> "Downloading update"
                    2 -> "Ready to install"
                    3 -> "Update failed"
                    else -> "Update available"
                }
            )
        },
        text = {
            Column {
                Text(
                    when (phase) {
                        1 -> "Pulse Music 1.0.$latest is downloading. Please keep the app open."
                        2 -> if (needPermission) "Allow Pulse to install updates in the screen that opened, then come back and tap Install."
                             else "The update is downloaded. Tap Install to finish."
                        3 -> error
                        else -> "Pulse Music 1.0.$latest is ready. Update now to get the latest improvements and fixes."
                    }
                )
                if (phase == 1) {
                    Spacer(Modifier.height(16.dp))
                    if (progress < 0f) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            when (phase) {
                1 -> TextButton(onClick = { job?.cancel(); phase = 0 }) { Text("Cancel") }
                2 -> TextButton(onClick = { tryInstall() }) { Text("Install") }
                3 -> TextButton(onClick = { start() }) { Text("Try again") }
                else -> TextButton(onClick = { start() }) { Text("Update") }
            }
        },
        dismissButton = {
            when (phase) {
                1 -> {}
                2 -> TextButton(onClick = onClose) { Text("Close") }
                3 -> TextButton(onClick = { openUrl(ctx, APP_SHARE_URL); onClose() }) { Text("Open in browser") }
                else -> TextButton(onClick = onLater) { Text("Later") }
            }
        }
    )
}
