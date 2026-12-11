package com.giftkapokola.pulsemusic

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

// ---- state ---------------------------------------------------------------------------------------------

/** The audio session the playback service is using. The waveform needs it; the service sets it. */
object FxSession {
    var id by mutableIntStateOf(0)
}

class PlayerStyleInfo(val id: String, val label: String, val note: String)

val PLAYER_STYLES = listOf(
    PlayerStyleInfo("cover", "Full cover", "The cover fills the screen"),
    PlayerStyleInfo("card", "Card", "A cover card on a soft backdrop"),
    PlayerStyleInfo("vinyl", "Spin vinyl", "A record that turns while playing"),
    PlayerStyleInfo("pulse", "Dynamic", "The cover gently pulses and glows")
)

class WidgetStyleInfo(val label: String, val bg: Brush, val text: Color)

val WIDGET_STYLES = listOf(
    WidgetStyleInfo("Classic", Brush.horizontalGradient(listOf(Color(0xFF202020), Color(0xFF202020))), Color.White),
    WidgetStyleInfo("Pink", Brush.horizontalGradient(listOf(Color(0xFFFF2D78), Color(0xFF7A3FD0))), Color.White),
    WidgetStyleInfo("Light", Brush.horizontalGradient(listOf(Color(0xFFF4F4F4), Color(0xFFF4F4F4))), Color(0xFF202020))
)

/** Remembers the personalization choices. Changing one redraws the app straight away. */
object PersonalizeState {
    var playerStyle by mutableStateOf("cover"); private set
    var waveform by mutableStateOf(false); private set
    var widgetStyle by mutableIntStateOf(0); private set
    private var loaded = false

    /** Reads the saved choices again (after a sync brought new ones). */
    fun reload(ctx: Context) { loaded = false; ensure(ctx) }

    fun ensure(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = Prefs(ctx.applicationContext)
        playerStyle = if (PLAYER_STYLES.any { it.id == p.playerStyle }) p.playerStyle else "cover"
        waveform = p.waveform
        widgetStyle = p.widgetStyle.coerceIn(0, WIDGET_STYLES.size - 1)
    }

    fun setPlayerStyle(ctx: Context, id: String) {
        if (PLAYER_STYLES.none { it.id == id }) return
        playerStyle = id
        Prefs(ctx.applicationContext).playerStyle = id
    }

    fun setWaveform(ctx: Context, on: Boolean) {
        waveform = on
        Prefs(ctx.applicationContext).waveform = on
    }

    fun setWidgetStyle(ctx: Context, i: Int) {
        widgetStyle = i.coerceIn(0, WIDGET_STYLES.size - 1)
        Prefs(ctx.applicationContext).widgetStyle = widgetStyle
        PulseWidget.render(ctx.applicationContext)
    }
}

/** The widget layout for the chosen style. */
object WidgetStyles {
    fun layout(ctx: Context): Int = when (Prefs(ctx.applicationContext).widgetStyle) {
        1 -> R.layout.widget_player_pink
        2 -> R.layout.widget_player_light
        else -> R.layout.widget_player
    }
}

// ---- app icons -----------------------------------------------------------------------------------------

class AppIconInfo(val id: String, val label: String, val alias: String, val bg: Color)

val APP_ICONS = listOf(
    AppIconInfo("classic", "Classic", "IconClassic", Color(0xFF121212)),
    AppIconInfo("pink", "Pink", "IconPink", Color(0xFFFF2D78)),
    AppIconInfo("purple", "Purple", "IconPurple", Color(0xFF7A3FD0)),
    AppIconInfo("blue", "Blue", "IconBlue", Color(0xFF2F6BFF)),
    AppIconInfo("green", "Green", "IconGreen", Color(0xFF1FAE6B)),
    AppIconInfo("sunset", "Sunset", "IconSunset", Color(0xFFFF7A3D))
)

private fun aliasName(ctx: Context, i: AppIconInfo) = ComponentName(ctx.packageName, "com.giftkapokola.pulsemusic." + i.alias)

fun currentAppIcon(ctx: Context): String {
    val pm = ctx.packageManager
    for (i in APP_ICONS) {
        try {
            if (pm.getComponentEnabledSetting(aliasName(ctx, i)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return i.id
        } catch (t: Throwable) { /* ignore */ }
    }
    return "classic"
}

/** Turns the chosen icon on first, then the others off, so the launcher never ends up with no icon. */
fun setAppIcon(ctx: Context, id: String) {
    val target = APP_ICONS.firstOrNull { it.id == id } ?: return
    val pm = ctx.packageManager
    try {
        pm.setComponentEnabledSetting(aliasName(ctx, target), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        for (o in APP_ICONS) if (o.id != id) {
            pm.setComponentEnabledSetting(aliasName(ctx, o), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    } catch (t: Throwable) { /* ignore */ }
    // shortcuts belong to the enabled launcher icon, so publish them again
    AppShortcuts.publish(ctx)
}

// ---- player artwork styles and waveform ----------------------------------------------------------------

/** The cover area of the full player, drawn in the chosen style (every style except "cover"). */
@Composable
fun PlayerArtwork(style: String, art: Any?, playing: Boolean, glow: Color?, modifier: Modifier = Modifier) {
    when (style) {
        "vinyl" -> {
            var angle by remember { mutableFloatStateOf(0f) }
            LaunchedEffect(playing) {
                if (playing) {
                    var last = withFrameNanos { it }
                    while (true) {
                        val now = withFrameNanos { it }
                        angle = (angle + (now - last) / 1_000_000_000f * 40f) % 360f
                        last = now
                    }
                }
            }
            Box(
                modifier.aspectRatio(1f).rotate(angle).clip(CircleShape).background(Color(0xFF0D0D0D)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2f
                    var rr = r * 0.97f
                    while (rr > r * 0.62f) {
                        drawCircle(Color.White.copy(alpha = 0.06f), rr, style = Stroke(1.dp.toPx()))
                        rr -= 6.dp.toPx()
                    }
                }
                Art(art, Modifier.fillMaxWidth(0.58f).aspectRatio(1f), 400.dp)
                Box(Modifier.size(14.dp).clip(CircleShape).background(Color.Black))
            }
        }
        "pulse" -> {
            val t = rememberInfiniteTransition(label = "dyn")
            val s by t.animateFloat(1f, 1.05f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
            val k = if (playing) s else 1f
            Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.fillMaxSize(0.96f).scale(k * 1.06f).clip(RoundedCornerShape(32.dp))
                        .background((glow ?: PulsePink).copy(alpha = 0.40f))
                )
                Art(art, Modifier.fillMaxSize(0.88f).scale(k), 26.dp)
            }
        }
        else -> { // "card"
            Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
                Art(
                    art,
                    Modifier.fillMaxSize(0.9f).border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(26.dp)),
                    26.dp
                )
            }
        }
    }
}

/**
 * A live waveform of what is playing. It needs the microphone permission because Android guards its
 * waveform reader that way; nothing is recorded. Draws a flat line while paused or when not allowed.
 */
@Composable
fun WaveformOverlay(playing: Boolean, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val sid = FxSession.id
    val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var wave by remember { mutableStateOf(ByteArray(0)) }

    DisposableEffect(sid, granted) {
        var viz: Visualizer? = null
        if (granted && sid > 0) {
            try {
                val v = Visualizer(sid)
                val range = Visualizer.getCaptureSizeRange()
                v.setCaptureSize(512.coerceIn(range[0], range[1]))
                v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int) {
                        if (waveform != null) wave = waveform.copyOf()
                    }
                    override fun onFftDataCapture(visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int) {}
                }, Visualizer.getMaxCaptureRate() / 2, true, false)
                v.setEnabled(true)
                viz = v
            } catch (t: Throwable) {
                viz = null
            }
        }
        onDispose {
            try { viz?.setEnabled(false); viz?.release() } catch (t: Throwable) { /* ignore */ }
        }
    }

    val brush = Brush.horizontalGradient(listOf(Color(0xFF7A5CFF), PulsePink))
    Canvas(modifier) {
        val w = wave
        val mid = size.height / 2f
        val n = 96
        val path = Path()
        for (i in 0 until n) {
            val v = if (!playing || w.size < 2) 0f else {
                val idx = (i * (w.size - 1)) / (n - 1)
                ((w[idx].toInt() and 0xFF) - 128) / 128f
            }
            val x = size.width * i / (n - 1)
            val y = mid - v * mid * 0.95f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, brush, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

// ---- the Personalization page --------------------------------------------------------------------------

@Composable
fun PersonalizationPage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    PersonalizeState.ensure(ctx)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val names = listOf("Player style", "Widget", "App icon")
    PageFrame(vm, "Personalization", onBack) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp)) {
            names.forEachIndexed { i, n ->
                Column(
                    Modifier.weight(1f).clickable { tab = i }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(n, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (tab == i) Color.White else Color.White.copy(alpha = 0.5f))
                    Spacer(Modifier.height(5.dp))
                    Box(Modifier.width(26.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (tab == i) PulsePink else Color.Transparent))
                }
            }
        }
        when (tab) {
            0 -> PlayerStyleTab(ctx)
            1 -> WidgetTab(ctx)
            else -> AppIconTab(ctx)
        }
    }
}

@Composable
private fun PlayerStyleTab(ctx: Context) {
    var msg by remember { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { PersonalizeState.setWaveform(ctx, true); msg = "" }
        else msg = "Waveform needs the microphone permission. Nothing is recorded, Android just guards the reader that way."
    }
    PageCard {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.t_waveform), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.t_waveform_sub), color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
            }
            Switch(
                checked = PersonalizeState.waveform,
                onCheckedChange = { on ->
                    if (!on) { PersonalizeState.setWaveform(ctx, false); msg = "" }
                    else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        PersonalizeState.setWaveform(ctx, true); msg = ""
                    } else launcher.launch(Manifest.permission.RECORD_AUDIO)
                },
                colors = SwitchDefaults.colors(checkedTrackColor = PulsePink, checkedThumbColor = Color.White)
            )
        }
    }
    if (msg.isNotEmpty()) Text(msg, color = Color(0xFFFFB3B3), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    Spacer(Modifier.height(16.dp))
    PLAYER_STYLES.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            row.forEach { s ->
                val on = PersonalizeState.playerStyle == s.id
                Column(Modifier.weight(1f).clickable { PersonalizeState.setPlayerStyle(ctx, s.id) }) {
                    StylePreview(s.id, on)
                    Spacer(Modifier.height(6.dp))
                    Text(s.label, color = if (on) PulsePink else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(s.note, color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** A small drawing of what each player style looks like. */
@Composable
private fun StylePreview(id: String, selected: Boolean) {
    val shape = RoundedCornerShape(16.dp)
    val bg = if (id == "cover") Brush.verticalGradient(listOf(Color(0xFFFF8A3D), Color(0xFFB0306A), Color(0xFF220A22)))
    else Brush.verticalGradient(listOf(Color(0xFF2A1A33), Color(0xFF0B0B0B)))
    Box(
        Modifier.fillMaxWidth().aspectRatio(0.72f).clip(shape).background(bg)
            .border(if (selected) 2.dp else 1.dp, if (selected) PulsePink else Color.White.copy(alpha = 0.15f), shape),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(10.dp))
            when (id) {
                "card" -> Box(Modifier.fillMaxWidth(0.7f).aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFFFF8A3D), Color(0xFFFF2D78)))))
                "vinyl" -> Box(Modifier.fillMaxWidth(0.72f).aspectRatio(1f).clip(CircleShape).background(Color(0xFF050505)), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxWidth(0.5f).aspectRatio(1f).clip(CircleShape).background(PulsePink))
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Color.Black))
                }
                "pulse" -> Box(Modifier.fillMaxWidth(0.76f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(PulsePink.copy(alpha = 0.4f)))
                    Box(Modifier.fillMaxSize(0.82f).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFF7A5CFF), Color(0xFFFF2D78)))))
                }
                else -> Spacer(Modifier.fillMaxWidth(0.7f).aspectRatio(1f))
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth(0.6f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.7f)))
            Spacer(Modifier.height(5.dp))
            Box(Modifier.fillMaxWidth(0.4f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.35f)))
            Spacer(Modifier.height(10.dp))
            Box(Modifier.size(22.dp).clip(CircleShape).background(PulsePink))
        }
    }
}

@Composable
private fun WidgetTab(ctx: Context) {
    var msg by remember { mutableStateOf("") }
    Text(stringResource(R.string.t_widget_look), color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, modifier = Modifier.padding(bottom = 12.dp))
    WIDGET_STYLES.forEachIndexed { i, w ->
        val on = PersonalizeState.widgetStyle == i
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(18.dp)).background(w.bg)
                    .border(if (on) 2.dp else 1.dp, if (on) PulsePink else Color.White.copy(alpha = 0.15f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Shape of You", color = w.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("Ed Sheeran", color = w.text.copy(alpha = 0.7f), fontSize = 11.sp, maxLines = 1)
                }
                Text("\u23EE  \u25B6  \u23ED", color = w.text, fontSize = 14.sp)
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(if (on) Color.White.copy(alpha = 0.12f) else PulsePink)
                    .clickable { PersonalizeState.setWidgetStyle(ctx, i) }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) { Text(if (on) "In use" else "Apply", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        }
        Text(w.label, color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp, bottom = 12.dp))
    }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(PulsePink).clickable {
            try {
                val mgr = AppWidgetManager.getInstance(ctx)
                if (mgr.isRequestPinAppWidgetSupported) {
                    mgr.requestPinAppWidget(ComponentName(ctx, PulseWidget::class.java), null, null)
                    msg = ""
                } else msg = "Press and hold your home screen, then open Widgets and pick Pulse Music."
            } catch (t: Throwable) {
                msg = "Press and hold your home screen, then open Widgets and pick Pulse Music."
            }
        }.padding(vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) { Text(stringResource(R.string.t_add_home_screen), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
    if (msg.isNotEmpty()) Text(msg, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun AppIconTab(ctx: Context) {
    var current by remember { mutableStateOf(currentAppIcon(ctx)) }
    var changed by remember { mutableStateOf(false) }
    Text(stringResource(R.string.t_change_icon_sub), color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, modifier = Modifier.padding(bottom = 14.dp))
    APP_ICONS.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { ic ->
                val on = current == ic.id
                Column(
                    Modifier.weight(1f).clickable { setAppIcon(ctx, ic.id); current = ic.id; changed = true },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(68.dp).clip(RoundedCornerShape(20.dp)).background(ic.bg)
                            .border(if (on) 2.5.dp else 1.dp, if (on) Color.White else Color.White.copy(alpha = 0.15f), RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.MusicNote, null, tint = Color.White, modifier = Modifier.size(38.dp)) }
                    Spacer(Modifier.height(6.dp))
                    Text(ic.label, color = if (on) PulsePink else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    if (changed) Text(
        "Done. Your launcher can take a few seconds to show the new icon.",
        color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp
    )
}
