package com.giftkapokola.pulsemusic

import androidx.compose.ui.res.stringResource
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------------------------------
// Genres
// ---------------------------------------------------------------------------------------------------

data class GenreInfo(val name: String, val songs: List<Song>)

/** The last genre list that was read, so the detail page and search can use it without reading again. */
object GenreCache {
    var list: List<GenreInfo> = emptyList()
}

object Genres {
    /** Reads the phone's genre table and groups your songs by genre. Call from a background thread. */
    fun load(ctx: Context, songs: List<Song>): List<GenreInfo> {
        val byId = songs.associateBy { it.id }
        val out = ArrayList<GenreInfo>()
        try {
            ctx.contentResolver.query(
                MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME), null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val gid = c.getLong(0)
                    val name = c.getString(1)?.trim().orEmpty()
                    if (name.isEmpty() || name == "<unknown>") continue
                    val members = ArrayList<Song>()
                    ctx.contentResolver.query(
                        MediaStore.Audio.Genres.Members.getContentUri("external", gid),
                        arrayOf(MediaStore.Audio.Media._ID), null, null, null
                    )?.use { m ->
                        while (m.moveToNext()) byId[m.getLong(0)]?.let { members.add(it) }
                    }
                    if (members.isNotEmpty()) out.add(GenreInfo(name, members))
                }
            }
        } catch (t: Throwable) {
            // no permission or a store problem: show what we have
        }
        return out.groupBy { it.name.lowercase() }
            .map { (_, l) -> GenreInfo(l.first().name, l.flatMap { it.songs }.distinctBy { it.id }.sortedBy { it.title.lowercase() }) }
            .sortedBy { it.name.lowercase() }
    }
}

// ---------------------------------------------------------------------------------------------------
// Smart playlists: they fill themselves from what you play
// ---------------------------------------------------------------------------------------------------

object SmartLists {
    val names = listOf("Recently added", "Most played", "Never played")

    fun songs(vm: PlayerVM, name: String): List<Song> = when (name) {
        "Recently added" -> vm.songs.sortedByDescending { it.dateAdded }.take(50)
        "Most played" -> vm.songs.filter { (vm.playCounts[it.key] ?: 0) > 0 }
            .sortedByDescending { vm.playCounts[it.key] ?: 0 }.take(25)
        "Never played" -> vm.songs.filter { (vm.playCounts[it.key] ?: 0) == 0 }
        else -> emptyList()
    }
}

// ---------------------------------------------------------------------------------------------------
// Pulse Replay: plays counted month by month, kept on the phone
// ---------------------------------------------------------------------------------------------------

object ReplayLog {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("pulse_replay", Context.MODE_PRIVATE)

    fun record(ctx: Context, song: Song) {
        try {
            val prefs = sp(ctx)
            val k = "m:" + SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
            val o = JSONObject(prefs.getString(k, "{}") ?: "{}")
            o.put(song.key, o.optInt(song.key, 0) + 1)
            prefs.edit().putString(k, o.toString()).apply()
        } catch (t: Throwable) {
        }
    }

    /** Months that have plays, newest first (like "2026-12"). */
    fun months(ctx: Context): List<String> =
        sp(ctx).all.keys.filter { it.startsWith("m:") }.map { it.removePrefix("m:") }.sortedDescending()

    fun plays(ctx: Context, month: String): Map<String, Int> = try {
        val o = JSONObject(sp(ctx).getString("m:$month", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getInt(it) }
    } catch (t: Throwable) {
        emptyMap()
    }
}

private fun monthLabel(m: String): String = try {
    val d = SimpleDateFormat("yyyy-MM", Locale.US).parse(m)
    SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(d!!)
} catch (t: Throwable) {
    m
}

private fun listenTime(ms: Long): String {
    val min = ms / 60000
    return if (min >= 60) "${min / 60}h ${min % 60}min" else "${min}min"
}

@Composable
fun ReplayPage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val months = remember { ReplayLog.months(ctx) }
    val year = remember { SimpleDateFormat("yyyy", Locale.US).format(Date()) }
    val options = remember(months) { listOf("This year") + months.map { monthLabel(it) } }
    var sel by remember { mutableIntStateOf(0) }
    val counts: Map<String, Int> = remember(sel, months) {
        if (sel == 0) {
            val all = HashMap<String, Int>()
            months.filter { it.startsWith(year) }.forEach { m -> ReplayLog.plays(ctx, m).forEach { (k, v) -> all[k] = (all[k] ?: 0) + v } }
            all
        } else ReplayLog.plays(ctx, months[sel - 1])
    }
    val byKey = remember(vm.songs) { vm.songs.associateBy { it.key } }
    val rows = remember(counts, byKey) {
        counts.entries.mapNotNull { e -> byKey[e.key]?.let { it to e.value } }.sortedByDescending { it.second }
    }
    val artistRows = remember(rows) {
        rows.groupBy { it.first.artist }.map { (a, l) -> a to l.sumOf { it.second } }.sortedByDescending { it.second }
    }
    val totalPlays = rows.sumOf { it.second }
    val totalMs = rows.sumOf { it.first.durationMs * it.second }

    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text("Pulse Replay", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (months.isEmpty() || rows.isEmpty()) {
                Text(
                    "Replay is empty for now. It counts every song you listen to from this version on. Play some music and come back to see your top songs and artists.",
                    color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEachIndexed { i, label ->
                        Text(
                            label, fontSize = 14.sp, color = Color.White,
                            modifier = Modifier.clip(RoundedCornerShape(50))
                                .background(if (i == sel) PulsePink else AppCard)
                                .clickable { sel = i }.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ReplayStat("Plays", totalPlays.toString(), Modifier.weight(1f))
                    ReplayStat("Listening time", listenTime(totalMs), Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                val top = rows.first()
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF14040F)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Art(top.first.artUri, Modifier.size(72.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.t_top_song), fontSize = 13.sp, color = PulsePink)
                        Text(top.first.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(top.first.artist + " \u00B7 " + top.second + " plays", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
                    }
                }
                if (artistRows.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF14040F)).padding(14.dp)) {
                        Text(stringResource(R.string.t_top_artist), fontSize = 13.sp, color = PulsePink)
                        Text(artistRows.first().first, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(artistRows.first().second.toString() + " plays", fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.t_top_songs), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.height(6.dp))
                rows.take(10).forEachIndexed { i, (song, n) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((i + 1).toString(), Modifier.width(28.dp), fontSize = 15.sp, color = Color.White.copy(alpha = 0.5f))
                        Art(song.artUri, Modifier.size(44.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, color = Color.White)
                            Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = Color.White.copy(alpha = 0.5f))
                        }
                        Text("$n", fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.t_top_artists), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.height(6.dp))
                artistRows.take(5).forEachIndexed { i, (artist, n) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((i + 1).toString(), Modifier.width(28.dp), fontSize = 15.sp, color = Color.White.copy(alpha = 0.5f))
                        Text(artist, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, color = Color.White)
                        Text("$n", fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun ReplayStat(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(AppCard).padding(16.dp)) {
        Text(label, fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = PulsePink)
    }
}

// ---------------------------------------------------------------------------------------------------
// Share cards: a quote or a lyric line as a picture
// ---------------------------------------------------------------------------------------------------

object ShareCards {

    fun quote(ctx: Context, text: String, author: String) =
        share(ctx, text, "\u2014 " + author, "QUOTESNOVA.COM", 0xFFF86D2A.toInt())

    fun lyric(ctx: Context, line: String, title: String, artist: String) =
        share(ctx, line, title + " \u00B7 " + artist, "PULSE MUSIC", 0xFFFF4D8D.toInt())

    private fun share(ctx: Context, text: String, sub: String, footer: String, accent: Int) {
        try {
            val bmp = render(text, sub, footer, accent)
            val dir = File(ctx.cacheDir, "share")
            dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, "card_" + System.currentTimeMillis() + ".png")
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (t: Throwable) {
            android.widget.Toast.makeText(ctx, "Could not make the picture.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun layoutFor(text: String, paint: TextPaint, size: Float, width: Int): StaticLayout {
        paint.textSize = size
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.15f)
            .build()
    }

    private fun render(text: String, sub: String, footer: String, accent: Int): Bitmap {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        bg.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(0xFF140A24.toInt(), 0xFF2B1248.toInt(), 0xFF0E0E14.toInt()), null, Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)

        val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        glow.shader = RadialGradient(w * 0.85f, h * 0.12f, 520f, (accent and 0x00FFFFFF) or 0x55000000, 0x00000000, Shader.TileMode.CLAMP)
        c.drawCircle(w * 0.85f, h * 0.12f, 520f, glow)

        val mark = TextPaint(Paint.ANTI_ALIAS_FLAG)
        mark.color = accent
        mark.textSize = 240f
        mark.typeface = Typeface.SERIF
        c.drawText("\u201C", 90f, 340f, mark)

        val pad = 96
        val maxW = w - 2 * pad
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        tp.color = 0xFFFFFFFF.toInt()
        tp.typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        var size = 72f
        var layout = layoutFor(text, tp, size, maxW)
        while (layout.height > 640 && size > 30f) {
            size -= 4f
            layout = layoutFor(text, tp, size, maxW)
        }
        c.save()
        c.translate(pad.toFloat(), 400f + (640 - layout.height) / 2f)
        layout.draw(c)
        c.restore()

        val sp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        sp.color = 0xCCFFFFFF.toInt()
        sp.textSize = 42f
        sp.textAlign = Paint.Align.CENTER
        c.drawText(TextUtils.ellipsize(sub, sp, maxW.toFloat(), TextUtils.TruncateAt.END).toString(), w / 2f, 1130f, sp)

        val line = Paint(Paint.ANTI_ALIAS_FLAG)
        line.color = accent
        c.drawRect(w / 2f - 40f, 1175f, w / 2f + 40f, 1181f, line)

        val fp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        fp.color = accent
        fp.textSize = 36f
        fp.typeface = Typeface.DEFAULT_BOLD
        fp.letterSpacing = 0.15f
        fp.textAlign = Paint.Align.CENTER
        c.drawText(footer, w / 2f, 1250f, fp)
        return bmp
    }
}
