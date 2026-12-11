package com.giftkapokola.pulsemusic

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// ---------------------------------------------------------------------------------------------------
// Extra profile details (username and bio), kept on this phone
// ---------------------------------------------------------------------------------------------------

object AccountPlus {
    private const val SP = "pulse_account_plus"
    private val usernameRule = Regex("^[A-Za-z0-9_.]{3,20}$")

    var username by mutableStateOf(""); private set
    var bio by mutableStateOf(""); private set
    var autoOn by mutableStateOf(false); private set
    var autoDays by mutableStateOf(7); private set
    var autoFolder by mutableStateOf(""); private set
    var autoLast by mutableStateOf(0L); private set
    private var loaded = false

    fun validUsername(s: String) = s.isEmpty() || usernameRule.matches(s)

    fun ensureLoaded(ctx: Context) {
        if (loaded) return
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        username = sp.getString("username", "") ?: ""
        bio = sp.getString("bio", "") ?: ""
        autoOn = sp.getBoolean("auto_on", false)
        autoDays = sp.getInt("auto_days", 7)
        autoFolder = sp.getString("auto_folder", "") ?: ""
        autoLast = sp.getLong("auto_last", 0L)
        loaded = true
    }

    fun saveText(ctx: Context, newUsername: String, newBio: String) {
        username = newUsername.trim(); bio = newBio.trim()
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().putString("username", username).putString("bio", bio).apply()
        loaded = true
    }

    fun setAuto(ctx: Context, on: Boolean? = null, days: Int? = null, folder: String? = null, last: Long? = null) {
        ensureLoaded(ctx)
        on?.let { autoOn = it }; days?.let { autoDays = it }; folder?.let { autoFolder = it }; last?.let { autoLast = it }
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
            .putBoolean("auto_on", autoOn).putInt("auto_days", autoDays)
            .putString("auto_folder", autoFolder).putLong("auto_last", autoLast).apply()
    }

    /** Called when the profile is signed out: the bio and username go with it (the backup settings stay). */
    fun clearProfileText(ctx: Context) {
        username = ""; bio = ""
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().remove("username").remove("bio").apply()
    }
}

// ---------------------------------------------------------------------------------------------------
// Stats and badges
// ---------------------------------------------------------------------------------------------------

data class AccStats(
    val totalMs: Long, val plays: Int, val streak: Int, val bestStreak: Int,
    val topArtist: String?, val topArtistPlays: Int, val artistsPlayed: Int
)

private fun epochDay(key: String): Long? = try {
    val f = SimpleDateFormat("yyyy-MM-dd", Locale.US); f.timeZone = TimeZone.getTimeZone("UTC")
    f.parse(key)!!.time / 86_400_000L
} catch (t: Throwable) { null }

fun computeStats(vm: PlayerVM): AccStats {
    val days = vm.dayMs.filter { it.value > 0 }.keys.mapNotNull { epochDay(it) }.toSortedSet()
    val today = epochDay(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) ?: 0L
    // current streak: back from today (or from yesterday when nothing was played yet today)
    var d = if (today in days) today else today - 1
    var streak = 0
    while (d in days) { streak++; d-- }
    var best = 0; var run = 0; var prev = Long.MIN_VALUE
    for (x in days) { run = if (x == prev + 1) run + 1 else 1; if (run > best) best = run; prev = x }
    val played = vm.songs.filter { (vm.playCounts[it.key] ?: 0) > 0 }
    val byArtist = played.groupBy { it.artist }.map { (a, l) -> a to l.sumOf { vm.playCounts[it.key] ?: 0 } }.sortedByDescending { it.second }
    return AccStats(
        totalMs = vm.playedMs, plays = vm.playCounts.values.sum(), streak = streak, bestStreak = best,
        topArtist = byArtist.firstOrNull()?.first, topArtistPlays = byArtist.firstOrNull()?.second ?: 0, artistsPlayed = byArtist.size
    )
}

data class AccBadge(val name: String, val how: String, val earned: Boolean)

fun badgesFor(vm: PlayerVM, s: AccStats): List<AccBadge> {
    val h = s.totalMs / 3_600_000L
    return listOf(
        AccBadge("Warm-up", "Listen for 1 hour", h >= 1),
        AccBadge("10 Hours", "Listen for 10 hours", h >= 10),
        AccBadge("100 Hours", "Listen for 100 hours", h >= 100),
        AccBadge("3-Day Streak", "Listen 3 days in a row", s.bestStreak >= 3),
        AccBadge("7-Day Streak", "Listen 7 days in a row", s.bestStreak >= 7),
        AccBadge("30-Day Streak", "Listen 30 days in a row", s.bestStreak >= 30),
        AccBadge("Curator", "Make 3 playlists", vm.playlists.size >= 3),
        AccBadge("Collector", "Favorite 25 songs", vm.favorites.size >= 25),
        AccBadge("Explorer", "Play 25 different artists", s.artistsPlayed >= 25)
    )
}

private fun timeText(ms: Long): String {
    val min = ms / 60_000L
    return if (min >= 60) "${min / 60}h ${min % 60}m" else "${min}m"
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp))
}

@Composable
private fun Tile(value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(AppCard).padding(horizontal = 12.dp, vertical = 14.dp)) {
        Text(value, color = PulsePink, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Listening stats, a shortcut to Replay and the badges. */
@Composable
fun StatsAndBadges(vm: PlayerVM, onReplay: () -> Unit, onStats: () -> Unit) {
    val s = remember(vm.dayMs, vm.playCounts, vm.playedMs, vm.songs) { computeStats(vm) }
    val badges = remember(s, vm.playlists, vm.favorites) { badgesFor(vm, s) }
    var openBadge by remember { mutableStateOf<AccBadge?>(null) }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(timeText(s.totalMs), "Listening time", Modifier.weight(1f))
        Tile("${s.streak} day" + (if (s.streak == 1) "" else "s"), "Current streak", Modifier.weight(1f))
        Tile(s.plays.toString(), "Plays", Modifier.weight(1f))
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(AppCard).padding(14.dp)) {
        Text("Top artist", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
        Text(s.topArtist ?: "Play some music to see it here", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        if (s.topArtist != null) Text("${s.topArtistPlays} plays", color = PulsePink, fontSize = 13.sp)
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onReplay, modifier = Modifier.weight(1f)) { Text("Pulse Replay", color = Color.White) }
        OutlinedButton(onClick = onStats, modifier = Modifier.weight(1f)) { Text("All stats", color = Color.White) }
    }

    SectionLabel("Badges  ·  ${badges.count { it.earned }} of ${badges.size}")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        badges.sortedByDescending { it.earned }.forEach { b ->
            Text(
                (if (b.earned) "\u2605 " else "\uD83D\uDD12 ") + b.name,
                Modifier.clip(CircleShape).background(if (b.earned) PulsePink else Color(0xFF252525))
                    .clickable { openBadge = b }.padding(horizontal = 14.dp, vertical = 9.dp),
                color = if (b.earned) Color.White else Color.Gray, fontSize = 13.sp
            )
        }
    }
    openBadge?.let { b ->
        AlertDialog(
            onDismissRequest = { openBadge = null },
            title = { Text(b.name) },
            text = { Text(if (b.earned) "Earned. ${b.how}." else "Locked. ${b.how}.") },
            confirmButton = { TextButton(onClick = { openBadge = null }) { Text("OK", color = PulsePink) } }
        )
    }
}

// ---------------------------------------------------------------------------------------------------
// Shareable profile card (a picture)
// ---------------------------------------------------------------------------------------------------

object ProfileCard {
    fun share(ctx: Context, p: Profile, username: String, bio: String, s: AccStats, badges: List<AccBadge>) {
        try {
            val bmp = render(p, username, bio, s, badges.filter { it.earned }.map { it.name })
            val dir = File(ctx.cacheDir, "share"); dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, "profile_" + System.currentTimeMillis() + ".png")
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(send, "Share my Pulse card").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (t: Throwable) {
            android.widget.Toast.makeText(ctx, "Could not make the picture.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun render(p: Profile, username: String, bio: String, s: AccStats, earned: List<String>): Bitmap {
        val w = 1080; val h = 1350; val cx = w / 2f
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val pink = 0xFFFF2D78.toInt()
        val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        bg.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0xFF2A0A1A.toInt(), 0xFF0B0B0B.toInt(), 0xFF000000.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        glow.shader = RadialGradient(cx, 300f, 520f, 0x66FF2D78, 0x00FF2D78, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), glow)

        // avatar
        val r = 150f; val cy = 330f
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pink; style = Paint.Style.STROKE; strokeWidth = 10f }
        val photo = try { Uri.parse(p.photo).path?.let { BitmapFactory.decodeFile(it) } } catch (t: Throwable) { null }
        if (photo != null) {
            val side = minOf(photo.width, photo.height)
            val sq = Bitmap.createBitmap(photo, (photo.width - side) / 2, (photo.height - side) / 2, side, side)
            val scaled = Bitmap.createScaledBitmap(sq, (r * 2).toInt(), (r * 2).toInt(), true)
            val pp = Paint(Paint.ANTI_ALIAS_FLAG)
            pp.shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            c.save(); c.translate(cx - r, cy - r); c.drawCircle(r, r, r, pp); c.restore()
        } else {
            val pp = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, pink, 0xFF7A3FD0.toInt(), Shader.TileMode.CLAMP) }
            c.drawCircle(cx, cy, r, pp)
            val lp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 150f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
            c.drawText(p.name.trim().take(1).uppercase(), cx, cy + 52f, lp)
        }
        c.drawCircle(cx, cy, r + 8f, ring)

        fun text(t: String, size: Float, color: Int, bold: Boolean, y: Float, maxW: Float = 900f) {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; textSize = size; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT; textAlign = Paint.Align.CENTER }
            c.drawText(TextUtils.ellipsize(t, tp, maxW, TextUtils.TruncateAt.END).toString(), cx, y, tp)
        }
        text(p.name, 68f, 0xFFFFFFFF.toInt(), true, 565f)
        var y = 565f
        if (username.isNotBlank()) { y += 58f; text("@$username", 40f, pink, false, y) }
        if (bio.isNotBlank()) {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xBBFFFFFF.toInt(); textSize = 36f }
            val lay = StaticLayout.Builder.obtain(bio, 0, bio.length, tp, 820).setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(0f, 1.15f).build()
            c.save(); c.translate(cx - 410f, y + 28f); lay.draw(c); c.restore()
        }

        // stats
        val colW = w / 3f; val sy = 905f
        listOf(timeText(s.totalMs) to "LISTENING", s.streak.toString() to "DAY STREAK", s.plays.toString() to "PLAYS").forEachIndexed { i, (v, l) ->
            val x = colW * i + colW / 2f
            val vp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = pink; textSize = 62f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
            val lp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt(); textSize = 28f; letterSpacing = 0.12f; textAlign = Paint.Align.CENTER }
            c.drawText(v, x, sy, vp); c.drawText(l, x, sy + 46f, lp)
        }
        if (s.topArtist != null) {
            text("TOP ARTIST", 28f, 0x99FFFFFF.toInt(), false, 1060f)
            text(s.topArtist, 50f, 0xFFFFFFFF.toInt(), true, 1122f)
        }
        if (earned.isNotEmpty()) text(earned.take(3).joinToString("   \u00B7   "), 32f, 0xCCFFFFFF.toInt(), false, 1200f)
        val fp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = pink; textSize = 30f; letterSpacing = 0.25f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        c.drawText("PULSE MUSIC", cx, 1295f, fp)
        return bmp
    }
}

// ---------------------------------------------------------------------------------------------------
// Settings file: playlists, favorites, history and the sound (equalizer and effects) settings
// ---------------------------------------------------------------------------------------------------

object SettingsFile {
    private val soundPrefix = listOf("eq_", "pro_", "fx_")

    fun export(ctx: Context, vm: PlayerVM): String {
        val o = JSONObject(vm.exportBackup()) // playlists, favorites, history, fixes, play counts
        val sound = JSONObject()
        ctx.getSharedPreferences("pulse_state", Context.MODE_PRIVATE).all.forEach { (k, v) ->
            if (soundPrefix.none { k.startsWith(it) }) return@forEach
            val typed = when (v) {
                is Boolean -> JSONArray().put("b").put(v)
                is Int -> JSONArray().put("i").put(v)
                is Long -> JSONArray().put("l").put(v)
                is Float -> JSONArray().put("f").put(v.toDouble())
                is String -> JSONArray().put("s").put(v)
                else -> null
            }
            if (typed != null) sound.put(k, typed)
        }
        o.put("sound", sound)
        o.put("kind", "pulse-settings")
        return o.toString()
    }

    /** Returns a short message for the person. */
    fun import(ctx: Context, vm: PlayerVM, text: String): String {
        val o = try { JSONObject(text) } catch (t: Throwable) { return "That file is not a Pulse settings file." }
        if (!vm.importBackup(text)) return "That file is not a Pulse settings file."
        val sound = o.optJSONObject("sound")
        if (sound != null) {
            val e = ctx.getSharedPreferences("pulse_state", Context.MODE_PRIVATE).edit()
            sound.keys().forEach { k ->
                if (soundPrefix.none { k.startsWith(it) }) return@forEach
                val a = sound.optJSONArray(k) ?: return@forEach
                when (a.optString(0)) {
                    "b" -> e.putBoolean(k, a.optBoolean(1))
                    "i" -> e.putInt(k, a.optInt(1))
                    "l" -> e.putLong(k, a.optLong(1))
                    "f" -> e.putFloat(k, a.optDouble(1).toFloat())
                    "s" -> e.putString(k, a.optString(1))
                }
            }
            e.apply()
            return "Settings restored. Close and reopen Pulse to apply the sound settings."
        }
        return "Settings restored."
    }
}

@Composable
fun SettingsTransferCard(vm: PlayerVM) {
    val ctx = LocalContext.current
    var message by remember { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) message = try {
            val text = SettingsFile.export(ctx, vm)
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
            "Settings file saved."
        } catch (t: Throwable) { "Could not save the file." }
    }
    var pending by remember { mutableStateOf<String?>(null) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) message = try {
            pending = ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes()) } ?: ""
            ""
        } catch (t: Throwable) { "Could not read the file." }
    }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(16.dp)).background(AppCard).padding(14.dp)) {
        Text("Export or import settings", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text(
            "One file with your playlists, favorites, history, equalizer (including Pro EQ) and sound settings. Move it to a new phone or keep it safe.",
            color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp, bottom = 10.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { export.launch("pulse-settings.json") }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = PulsePink)) { Text("Export", color = Color.White) }
            OutlinedButton(onClick = { import.launch(arrayOf("application/json", "text/plain", "*/*")) }, modifier = Modifier.weight(1f)) { Text("Import", color = Color.White) }
        }
        if (message.isNotEmpty()) Text(message, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    }
    pending?.let { text ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Import settings?") },
            text = { Text("This replaces the playlists, favorites and sound settings on this phone with the ones in the file.") },
            confirmButton = { TextButton(onClick = { message = SettingsFile.import(ctx, vm, text); pending = null }) { Text("Import", color = PulsePink) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } }
        )
    }
}

// ---------------------------------------------------------------------------------------------------
// Auto backup: a rolling backup file in a folder you choose. It runs when Pulse opens and a backup is due.
// ---------------------------------------------------------------------------------------------------

object AutoBackup {
    private const val NAME = "pulse-auto-backup.json"

    /** Blocks (call from a background thread). Returns true when a backup was written. */
    fun runNow(ctx: Context, vm: PlayerVM): Boolean {
        AccountPlus.ensureLoaded(ctx)
        val folder = AccountPlus.autoFolder
        if (folder.isBlank()) return false
        return try {
            val tree = Uri.parse(folder)
            val docId = DocumentsContract.getTreeDocumentId(tree)
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
            val resolver = ctx.contentResolver
            // remove the previous file so only one rolling backup stays
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cur ->
                while (cur.moveToNext()) {
                    if (cur.getString(1) == NAME) DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, cur.getString(0)))
                }
            }
            val file = DocumentsContract.createDocument(resolver, parent, "application/json", NAME) ?: return false
            resolver.openOutputStream(file)?.use { it.write(SettingsFile.export(ctx, vm).toByteArray()) } ?: return false
            AccountPlus.setAuto(ctx, last = System.currentTimeMillis())
            true
        } catch (t: Throwable) { false }
    }

    fun runIfDue(ctx: Context, vm: PlayerVM) {
        AccountPlus.ensureLoaded(ctx)
        if (!AccountPlus.autoOn || AccountPlus.autoFolder.isBlank()) return
        val due = AccountPlus.autoLast + AccountPlus.autoDays * 86_400_000L
        if (System.currentTimeMillis() >= due) runNow(ctx, vm)
    }
}

@Composable
fun AutoBackupCard(vm: PlayerVM) {
    val ctx = LocalContext.current.applicationContext
    AccountPlus.ensureLoaded(ctx)
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (t: Throwable) { }
            AccountPlus.setAuto(ctx, on = true, folder = uri.toString())
            scope.launch {
                busy = true
                val ok = withContext(Dispatchers.IO) { AutoBackup.runNow(ctx, vm) }
                busy = false
                message = if (ok) "Folder set. First backup saved." else "Could not write to that folder. Pick another one."
            }
        }
    }
    val last = AccountPlus.autoLast
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(16.dp)).background(AppCard).padding(14.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Auto backup", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (last > 0) "Last backup: " + SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(last)) else "No backup yet",
                    color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp)
                )
            }
            Switch(
                checked = AccountPlus.autoOn && AccountPlus.autoFolder.isNotBlank(),
                onCheckedChange = { on ->
                    if (on && AccountPlus.autoFolder.isBlank()) pick.launch(null) else AccountPlus.setAuto(ctx, on = on)
                },
                colors = pinkSwitch()
            )
        }
        if (AccountPlus.autoOn && AccountPlus.autoFolder.isNotBlank()) {
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1 to "Daily", 7 to "Weekly").forEach { (d, label) ->
                    Chip(label, AccountPlus.autoDays == d, true) { AccountPlus.setAuto(ctx, days = d) }
                }
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        val ok = withContext(Dispatchers.IO) { AutoBackup.runNow(ctx, vm) }
                        busy = false
                        message = if (ok) "Backup saved." else "Could not save the backup. Check the folder."
                    }
                }, modifier = Modifier.weight(1f)) { Text(if (busy) "Saving..." else "Back up now", color = Color.White) }
                OutlinedButton(onClick = { pick.launch(null) }, modifier = Modifier.weight(1f)) { Text("Change folder", color = Color.White) }
            }
        }
        Text(
            "Saves one rolling file (pulse-auto-backup.json) to a folder you choose. It runs when you open Pulse and a backup is due. Restore it with Import above.",
            color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp)
        )
        if (message.isNotEmpty()) Text(message, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

// ---------------------------------------------------------------------------------------------------
// Storage and cache
// ---------------------------------------------------------------------------------------------------

private fun dirSize(f: File?): Long =
    if (f == null || !f.exists()) 0L else if (f.isFile) f.length() else (f.listFiles() ?: emptyArray()).sumOf { dirSize(it) }

private fun sizeText(b: Long): String = when {
    b >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", b / 1_073_741_824.0)
    b >= 1_048_576L -> String.format(Locale.US, "%.1f MB", b / 1_048_576.0)
    b >= 1024L -> String.format(Locale.US, "%d KB", b / 1024L)
    else -> "$b B"
}

@Composable
fun StorageCard() {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var cache by remember { mutableLongStateOf(-1L) }
    var data by remember { mutableLongStateOf(-1L) }
    var message by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    fun measure() {
        scope.launch {
            withContext(Dispatchers.IO) {
                cache = dirSize(ctx.cacheDir) + dirSize(ctx.externalCacheDir)
                data = dirSize(ctx.filesDir) + dirSize(File(ctx.applicationInfo.dataDir, "shared_prefs")) + dirSize(File(ctx.applicationInfo.dataDir, "databases"))
            }
        }
    }
    LaunchedEffect(Unit) { measure() }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppCard).padding(14.dp)) {
        Row {
            Text("Cache", Modifier.weight(1f), color = Color.White, fontSize = 15.sp)
            Text(if (cache < 0) "..." else sizeText(cache), color = PulsePink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(Modifier.padding(top = 6.dp)) {
            Text("App data (settings, playlists, photos)", Modifier.weight(1f), color = Color.White, fontSize = 15.sp)
            Text(if (data < 0) "..." else sizeText(data), color = PulsePink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            "The cache holds pictures and temporary files that Pulse can make again. Clearing it never touches your music, playlists or settings.",
            color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
        )
        OutlinedButton(onClick = { confirm = true }, enabled = cache != 0L, modifier = Modifier.fillMaxWidth()) { Text("Clear cache", color = Color.White) }
        if (message.isNotEmpty()) Text(message, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Clear cache?") },
            text = { Text("Pictures will load again the next time you need them. Your music and data are not affected.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    scope.launch {
                        val before = cache.coerceAtLeast(0L)
                        withContext(Dispatchers.IO) {
                            listOfNotNull(ctx.cacheDir, ctx.externalCacheDir).forEach { d -> d.listFiles()?.forEach { it.deleteRecursively() } }
                        }
                        measure()
                        message = "Freed " + sizeText(before) + "."
                    }
                }) { Text("Clear", color = PulsePink) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
        )
    }
}

// ---------------------------------------------------------------------------------------------------
// Devices
// ---------------------------------------------------------------------------------------------------

@Composable
fun DevicesCard(cloud: Boolean, onSignOutEverywhere: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppCard).padding(14.dp)) {
        Text("Linked devices", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.padding(top = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text((Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + Build.MODEL).trim(), color = Color.White, fontSize = 15.sp)
                Text("This phone", color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
            }
            Text(if (cloud) "Signed in" else "Local profile", color = PulsePink, fontSize = 13.sp)
        }
        if (cloud) {
            Text(
                "Signed in on another phone you no longer use? Sign out everywhere ends every Pulse session, including this one.",
                color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp)
            )
            OutlinedButton(onClick = onSignOutEverywhere, modifier = Modifier.fillMaxWidth()) { Text("Sign out everywhere", color = Color.White) }
        } else {
            Text("Sign in with Google to manage your sessions across phones.", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
fun AccountSection(text: String) = SectionLabel(text)
