package com.giftkapokola.pulsemusic

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The Pro EQ: ten bands from 31 Hz to 16 kHz (one per octave), +/-12 dB each, a preamp, and automatic headroom.
 * It runs in the playback service on Android's DynamicsProcessing effect (Android 9 and newer), ahead of a safety limiter.
 */
object ProEq {
    const val BANDS = 10
    const val MAX_DB = 12f
    const val MIN_PRE = -12f
    const val MAX_PRE = 6f

    val FREQS = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

    /** Upper edge of every band in Hz (a band reaches from the edge below it up to its own edge). */
    val EDGES = floatArrayOf(44f, 88f, 177f, 354f, 707f, 1414f, 2828f, 5657f, 11314f, 20000f)

    /**
     * Smoothness: the 10 bands you drag are expanded into 20 narrow sub-bands (log-spaced, 20 Hz to 20 kHz) that follow a
     * monotone cubic curve through your points. The response is a smooth curve with no steps between bands and no overshoot.
     */
    const val SUB = 20
    val SUB_EDGES = FloatArray(SUB) { k -> (20.0 * Math.pow(1000.0, (k + 1) / SUB.toDouble())).toFloat().coerceAtMost(20000f) }
    private val SUB_T = FloatArray(SUB) { k ->
        val lo = if (k == 0) 20.0 else SUB_EDGES[k - 1].toDouble()
        val centre = Math.sqrt(lo * SUB_EDGES[k])
        (Math.log(centre / FREQS[0]) / Math.log(2.0)).toFloat().coerceIn(0f, (BANDS - 1).toFloat())
    }

    private fun tangent(g: FloatArray, k: Int): Float {
        val n = g.size
        if (k == 0) return g[1] - g[0]
        if (k == n - 1) return g[n - 1] - g[n - 2]
        val d0 = g[k] - g[k - 1]
        val d1 = g[k + 1] - g[k]
        return if (d0 * d1 <= 0f) 0f else 2f * d0 * d1 / (d0 + d1)
    }

    /** Gain (dB) of the smooth curve at band position [t] (0 = first band, 9 = last, fractions in between). */
    fun curveAt(g: FloatArray, t: Float): Float {
        val n = g.size
        if (n < 2) return g.firstOrNull() ?: 0f
        val tt = t.coerceIn(0f, (n - 1).toFloat())
        val i = tt.toInt().coerceAtMost(n - 2)
        val s = tt - i
        val s2 = s * s
        val s3 = s2 * s
        return (2 * s3 - 3 * s2 + 1) * g[i] + (s3 - 2 * s2 + s) * tangent(g, i) +
            (-2 * s3 + 3 * s2) * g[i + 1] + (s3 - s2) * tangent(g, i + 1)
    }

    /** The 20 sub-band gains for the 10 band gains. */
    fun expand(g: FloatArray): FloatArray = FloatArray(SUB) { k -> curveAt(g, SUB_T[k]).coerceIn(-MAX_DB, MAX_DB) }

    class Preset(val name: String, val gains: FloatArray)

    val presets = listOf(
        Preset("Flat", FloatArray(BANDS)),
        Preset("Clear", floatArrayOf(1.5f, 1f, 0f, -1f, -0.5f, 0f, 1f, 1.5f, 2f, 2f)),
        Preset("Vocal", floatArrayOf(-2f, -1.5f, -1f, 0f, 1f, 2.5f, 3f, 2f, 1f, 0f)),
        Preset("Bass", floatArrayOf(5f, 4.5f, 3.5f, 2f, 0.5f, 0f, 0f, 0f, 0f, 0f)),
        Preset("Treble", floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 3.5f, 4.5f, 5f)),
        Preset("Loudness", floatArrayOf(4f, 3f, 1f, 0f, -0.5f, 0f, 0f, 1f, 3f, 3.5f)),
        Preset("Rock", floatArrayOf(4f, 3f, 2f, 0.5f, -1f, -1f, 0.5f, 2.5f, 3.5f, 4f)),
        Preset("Pop", floatArrayOf(-1f, 0.5f, 2f, 3f, 3f, 1.5f, 0f, -0.5f, -0.5f, -1f)),
        Preset("Hip-Hop", floatArrayOf(5f, 4.5f, 3f, 1.5f, 0f, -0.5f, 1f, 0f, 1.5f, 2f)),
        Preset("Electronic", floatArrayOf(4f, 3.5f, 1f, 0f, -1f, 1f, 0.5f, 2f, 3.5f, 4f)),
        Preset("Jazz", floatArrayOf(2.5f, 1.5f, 0.5f, 1.5f, -1f, -1f, 0f, 1f, 2f, 3f)),
        Preset("Classical", floatArrayOf(2f, 1.5f, 1f, 0.5f, 0f, 0f, 0f, 0.5f, 1.5f, 2f)),
        Preset("Acoustic", floatArrayOf(2.5f, 2f, 1.5f, 0.5f, 1f, 1f, 1.5f, 2f, 2.5f, 1.5f))
    )

    fun label(hz: Int) = if (hz >= 1000) (if (hz % 1000 == 0) "${hz / 1000}k" else String.format(Locale.US, "%.1fk", hz / 1000.0)) else "$hz"
    fun db(v: Float) = String.format(Locale.US, "%+.1f", v)
}

private fun same(a: FloatArray, b: FloatArray) = a.size == b.size && a.indices.all { abs(a[it] - b[it]) < 0.05f }

/** The "Pro EQ" tab of the equalizer page. */
@Composable
fun ProEqTab(vm: PlayerVM) {
    val on = vm.proOn
    val gains = vm.proGains
    val ok = vm.proOk
    var saving by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    val shown = FloatArray(ProEq.BANDS) { i -> drag?.takeIf { it.first == i }?.second ?: gains.getOrElse(i) { 0f } }

    PageCard {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Pro EQ", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (ok) "10 bands on a smooth 20-point curve, preamp and a safety limiter. Changes glide with no clicks." else "Needs Android 9 or newer.",
                    color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp)
                )
            }
            Switch(checked = on && ok, onCheckedChange = { vm.setProOn(it) }, enabled = ok, colors = pinkSwitch())
        }
    }
    Spacer(Modifier.height(12.dp))

    PageCard {
        val active = on && ok
        Spacer(Modifier.height(8.dp))
        // Drag anywhere on the graph: the nearest band follows your finger.
        Canvas(
            Modifier.fillMaxWidth().height(230.dp)
                .pointerInput(active) {
                    if (!active) return@pointerInput
                    val padX = 18.dp.toPx()
                    val padTop = 12.dp.toPx()
                    val padBot = 12.dp.toPx()
                    fun bandAt(x: Float) = (((x - padX) / (size.width - 2 * padX)) * (ProEq.BANDS - 1)).roundToInt().coerceIn(0, ProEq.BANDS - 1)
                    fun dbAt(y: Float): Float {
                        val f = 1f - ((y - padTop) / (size.height - padTop - padBot)).coerceIn(0f, 1f)
                        return (((f * 2f - 1f) * ProEq.MAX_DB) * 2f).roundToInt() / 2f // snap to 0.5 dB
                    }
                    var band = 0
                    detectDragGestures(
                        onDragStart = { o ->
                            band = bandAt(o.x)
                            val g = dbAt(o.y); drag = band to g; vm.setProBand(band, g)
                        },
                        onDragEnd = { drag = null },
                        onDragCancel = { drag = null }
                    ) { change, _ ->
                        change.consume()
                        val g = dbAt(change.position.y)
                        drag = band to g
                        vm.setProBand(band, g)
                    }
                }
        ) {
            val padX = 18.dp.toPx()
            val padTop = 12.dp.toPx()
            val padBot = 12.dp.toPx()
            val h = size.height - padTop - padBot
            fun yOf(db: Float) = padTop + (1f - (db / ProEq.MAX_DB + 1f) / 2f) * h
            fun xOf(i: Int) = padX + i.toFloat() / (ProEq.BANDS - 1) * (size.width - 2 * padX)
            val accent = if (active) PulsePink else Color.Gray

            // grid: every 6 dB, the 0 dB line a little stronger
            for (d in listOf(-12f, -6f, 0f, 6f, 12f)) {
                drawLine(Color.White.copy(alpha = if (d == 0f) 0.28f else 0.09f), Offset(padX, yOf(d)), Offset(size.width - padX, yOf(d)), strokeWidth = 1.dp.toPx())
            }
            for (i in 0 until ProEq.BANDS) {
                drawLine(Color.White.copy(alpha = 0.06f), Offset(xOf(i), padTop), Offset(xOf(i), size.height - padBot), strokeWidth = 1.dp.toPx())
            }

            // smooth response curve: the same monotone cubic the audio engine uses
            val steps = 96
            fun tAt(k: Int) = k.toFloat() / steps * (ProEq.BANDS - 1)
            fun xAtT(t: Float) = padX + t / (ProEq.BANDS - 1) * (size.width - 2 * padX)
            val curve = Path()
            curve.moveTo(xAtT(0f), yOf(ProEq.curveAt(shown, 0f)))
            for (k in 1..steps) curve.lineTo(xAtT(tAt(k)), yOf(ProEq.curveAt(shown, tAt(k)).coerceIn(-ProEq.MAX_DB, ProEq.MAX_DB)))
            val fill = Path().apply {
                addPath(curve)
                lineTo(xOf(ProEq.BANDS - 1), yOf(0f))
                lineTo(xOf(0), yOf(0f))
                close()
            }
            drawPath(fill, Brush.verticalGradient(listOf(accent.copy(alpha = 0.35f), accent.copy(alpha = 0.02f))))
            drawPath(curve, accent, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))

            for (i in 0 until ProEq.BANDS) {
                val hot = drag?.first == i
                drawCircle(Color.Black.copy(alpha = 0.5f), (if (hot) 12 else 8).dp.toPx(), Offset(xOf(i), yOf(shown[i])))
                drawCircle(accent, (if (hot) 9 else 6).dp.toPx(), Offset(xOf(i), yOf(shown[i])))
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            for (i in 0 until ProEq.BANDS) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        String.format(Locale.US, "%+.1f", shown[i]).replace("+0.0", "0").replace("-0.0", "0"),
                        color = if (active && shown[i] != 0f) Color.White else Color.Gray, fontSize = 10.sp, maxLines = 1
                    )
                    Text(ProEq.label(ProEq.FREQS[i]), color = Color.Gray, fontSize = 11.sp)
                }
            }
        }
        Text(
            "Drag the curve to shape the sound. dB per band, Hz along the bottom.",
            color = Color.Gray, fontSize = 11.sp,
            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp).align(Alignment.CenterHorizontally)
        )
    }
    Spacer(Modifier.height(12.dp))

    PageCard {
        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Preamp", Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(ProEq.db(vm.proPre) + " dB", color = if (on) PulsePink else Color.Gray, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Text("Overall level before the bands. Lower it if a preset sounds harsh or distorted.", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp))
            var pre by remember { mutableStateOf<Float?>(null) }
            Slider(
                value = pre ?: vm.proPre,
                onValueChange = { pre = (it * 2f).roundToInt() / 2f; vm.setProPre(pre!!) },
                onValueChangeFinished = { pre = null },
                valueRange = ProEq.MIN_PRE..ProEq.MAX_PRE,
                enabled = on && ok,
                colors = SliderDefaults.colors(thumbColor = PulsePink, activeTrackColor = PulsePink)
            )
        }
        androidx.compose.material3.HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Auto headroom", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (vm.proAuto && on) "Turned the volume down by " + String.format(Locale.US, "%.1f", -vm.proHeadroom) + " dB so boosts cannot clip."
                    else "Lowers the volume by your biggest boost so peaks never clip. Recommended.",
                    color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp)
                )
            }
            Switch(checked = vm.proAuto, onCheckedChange = { vm.setProAuto(it) }, enabled = on && ok, colors = pinkSwitch())
        }
    }
    Spacer(Modifier.height(12.dp))

    Text("Presets", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ProEq.presets.forEach { p ->
            Chip(p.name, on && same(gains, p.gains), ok) { vm.setProOn(true); vm.setProAll(p.gains) }
        }
        vm.proPresets.forEach { (n, g) ->
            Chip(n, on && same(gains, g.toFloatArray()), ok && g.size == ProEq.BANDS) { vm.setProOn(true); vm.setProAll(g.toFloatArray()) }
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = { vm.setProAll(FloatArray(ProEq.BANDS), 0f) }, enabled = on && ok) { Text("Reset flat") }
        Button(
            onClick = { saving = true }, enabled = on && ok,
            colors = ButtonDefaults.buttonColors(containerColor = PulsePink, contentColor = Color.White)
        ) { Text("Save as preset") }
    }
    if (!on && ok) Text("Turn Pro EQ on to hear your changes.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp))

    if (vm.proPresets.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        Text("Your presets", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        vm.proPresets.forEach { (n, g) ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(AppCard).padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Equalizer, null, tint = PulsePink, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(12.dp))
                Text(n, Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
                androidx.compose.material3.TextButton(
                    onClick = { vm.setProOn(true); vm.setProAll(g.toFloatArray()) }, enabled = ok && g.size == ProEq.BANDS
                ) { Text(androidx.compose.ui.res.stringResource(R.string.apply), color = PulsePink) }
                IconButton(onClick = { vm.deleteProPreset(n) }) { Icon(Icons.Filled.Delete, androidx.compose.ui.res.stringResource(R.string.delete), tint = Color.Gray) }
            }
        }
    }

    if (saving) {
        SavePresetDialog(
            onSave = { name -> vm.saveProPreset(name, gains.toList()); saving = false },
            onDismiss = { saving = false }
        )
    }
}
