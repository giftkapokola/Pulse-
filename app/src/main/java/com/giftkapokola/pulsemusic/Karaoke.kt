package com.giftkapokola.pulsemusic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

private val DIM = Color.White.copy(alpha = 0.35f)

/** Start/end (absolute ms) of every word of [line]. Uses real word tags when the file has them, otherwise spreads the words over the line. */
internal fun wordSpans(line: LrcLine, offset: Long, nextStart: Long?): List<Triple<String, Long, Long>> {
    val start = line.timeMs + offset
    val lineEnd = run {
        val natural = max(1500L, line.text.length * 95L)
        val capped = if (nextStart != null) min(nextStart - 80L, start + natural) else start + natural
        max(capped, start + 600L)
    }
    if (line.words.isNotEmpty()) {
        return line.words.mapIndexed { i, w ->
            val s = w.timeMs + offset
            val e = if (i + 1 < line.words.size) line.words[i + 1].timeMs + offset else lineEnd
            Triple(w.text, s, max(e, s + 150L))
        }
    }
    // estimated: each word gets time in proportion to its length
    val parts = Regex("\\S+\\s*").findAll(line.text).map { it.value }.toList()
    if (parts.isEmpty()) return emptyList()
    val weights = parts.map { it.trim().length + 1 }
    val total = weights.sum().toFloat()
    var t = start.toFloat()
    val span = (lineEnd - start).toFloat()
    return parts.mapIndexed { i, p ->
        val s = t
        t += span * weights[i] / total
        Triple(p, s.toLong(), t.toLong())
    }
}

@Composable
private fun SingingLine(line: LrcLine, offset: Long, nextStart: Long?, pos: Long, size: Float) {
    val words = remember(line, offset, nextStart) { wordSpans(line, offset, nextStart) }
    val text = buildAnnotatedString {
        for ((w, s, e) in words) {
            val p = ((pos - s).toFloat() / (e - s).toFloat()).coerceIn(0f, 1f)
            withStyle(SpanStyle(color = lerp(Color.White.copy(alpha = 0.55f), PulsePink, p), fontWeight = FontWeight.ExtraBold)) { append(w) }
        }
    }
    Text(text, Modifier.fillMaxWidth(), fontSize = size.sp, lineHeight = (size * 1.28f).sp, textAlign = TextAlign.Center)
}

/**
 * Full-screen karaoke: the current line fills word by word, the next lines wait below it, a 3-2-1 dot
 * countdown shows before a line that comes after a pause, and a slider turns the lead vocal down.
 */
@Composable
fun KaraokeView(vm: PlayerVM, ui: LyricsUi, modifier: Modifier = Modifier) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    var pos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { pos = vm.position(); delay(40) } }

    val lines = ui.result?.synced ?: emptyList()
    val vocalPct = vm.extras.getInt("fx_vocal", 0)
    var drag by remember { mutableStateOf<Float?>(null) }

    Column(modifier.padding(horizontal = 24.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (lines.isEmpty()) {
                Text(
                    "Karaoke needs timed lyrics. Open the lyrics screen and wait for them to load, or import an .lrc file.",
                    color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, textAlign = TextAlign.Center
                )
            } else {
                val off = ui.offsetMs
                val cur = lines.indexOfLast { it.timeMs + off <= pos }
                val curLine = lines.getOrNull(cur)
                val next = lines.getOrNull(cur + 1)
                val nextStart = next?.let { it.timeMs + off }
                val ends = curLine?.let { wordSpans(it, off, nextStart).lastOrNull()?.third } ?: Long.MIN_VALUE
                val upcoming = next ?: if (cur < 0) lines.firstOrNull() else null
                val upStart = upcoming?.let { it.timeMs + off }
                val remaining = if (upStart != null) upStart - pos else Long.MAX_VALUE
                val resting = curLine == null || curLine.text.isBlank() || pos > ends + 400L
                val dots = if (resting && remaining in 1..3000L) ceil(remaining / 1000f).toInt().coerceIn(1, 3) else 0

                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    val prev = lines.getOrNull(cur - 1)
                    Text(prev?.text.orEmpty(), Modifier.fillMaxWidth().height(34.dp), color = Color.White.copy(alpha = 0.18f), fontSize = 17.sp, textAlign = TextAlign.Center, maxLines = 1)
                    Spacer(Modifier.height(18.dp))
                    Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
                        if (curLine != null && curLine.text.isNotBlank() && !(dots > 0)) {
                            SingingLine(curLine, off, nextStart, pos, 34f * ui.fontScale)
                        } else if (dots > 0) {
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                for (i in 1..3) Text("\u25CF", fontSize = 30.sp, color = if (i <= dots) PulsePink else Color.White.copy(alpha = 0.15f))
                            }
                        } else {
                            Text("\u266A", fontSize = 40.sp, color = DIM)
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    for (k in 1..2) {
                        val l = lines.getOrNull(cur + k)
                        Text(
                            l?.text.orEmpty(), Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            color = Color.White.copy(alpha = if (k == 1) 0.5f else 0.28f), fontSize = (if (k == 1) 22f else 19f).sp,
                            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2
                        )
                    }
                }
            }
        }
        // vocal reduction + play/pause
        val shown = drag ?: vocalPct.toFloat()
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (shown < 1f) "Vocals: original" else "Vocals reduced ${shown.toInt()}%",
                    color = if (shown < 1f) Color.White.copy(alpha = 0.7f) else PulsePink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { vm.togglePlay() }) { Text(if (vm.isPlaying) "Pause" else "Play", color = Color.White) }
            }
            Slider(
                value = shown, onValueChange = { drag = it },
                onValueChangeFinished = { drag?.let { vm.setFx("vocal", it.toInt()) }; drag = null },
                valueRange = 0f..100f,
                colors = SliderDefaults.colors(thumbColor = PulsePink, activeTrackColor = PulsePink, inactiveTrackColor = Color.White.copy(alpha = 0.2f))
            )
            Text(
                "Removes the centre of the stereo mix, where most lead vocals sit. Works best on pop and studio recordings.",
                color = Color.White.copy(alpha = 0.4f), fontSize = 12.sp, lineHeight = 16.sp
            )
        }
    }
}
