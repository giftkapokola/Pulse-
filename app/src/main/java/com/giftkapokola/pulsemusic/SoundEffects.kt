package com.giftkapokola.pulsemusic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A one-tap sound look: an equalizer shape (5 anchor points, low to high, in dB, stretched over however many bands
 * the phone has) plus bass boost, surround and reverb. [reverb] uses the same numbers as the Reverb chips
 * (0 off, 1 small room, 2 medium room, 3 large room, 4 medium hall, 5 large hall, 6 plate).
 */
data class SoundEffect(
    val name: String,
    val curve: List<Float>,
    val bass: Int = 0,      // 0..1000
    val surround: Int = 0,  // 0..1000
    val reverb: Int = 0
)

val SoundEffects = listOf(
    // Clean and natural, no bass boost, surround or reverb (those colour the sound): a touch of low-end warmth,
    // a small dip in the muddy low-mids, and gentle presence and air so vocals and detail come through.
    SoundEffect("Clear", listOf(1f, -0.5f, 0f, 1f, 1.5f)),
    SoundEffect("Spatial Effect", listOf(1f, 0f, 0f, 1f, 2f), bass = 200, surround = 800),
    SoundEffect("HiFi", listOf(2f, 1f, 0f, 1f, 3f), bass = 150),
    SoundEffect("Recording Studio", listOf(0f, 0f, 1f, 2f, 1f), reverb = 1),
    SoundEffect("Live Concert", listOf(2f, 0f, 0f, 1f, 2f), surround = 500, reverb = 5),
    SoundEffect("HD Vocals", listOf(-2f, -1f, 2f, 3f, 1f)),
    SoundEffect("Electronic Rock", listOf(4f, 2f, -1f, 2f, 4f), bass = 300),
    SoundEffect("Subwoofer", listOf(6f, 3f, 0f, -1f, -1f), bass = 800),
    SoundEffect("Bass", listOf(5f, 3f, 0f, 0f, 0f), bass = 600),
    SoundEffect("Jazz", listOf(3f, 2f, -1f, 2f, 3f), reverb = 2),
    SoundEffect("Treble", listOf(-2f, -1f, 0f, 3f, 5f)),
    SoundEffect("Countryside", listOf(1f, 2f, 2f, 1f, 0f), reverb = 2),
    SoundEffect("Soft", listOf(1f, 0f, -1f, -2f, -3f)),
    SoundEffect("Blues", listOf(3f, 2f, 0f, 1f, 2f)),
    SoundEffect("Dance", listOf(5f, 2f, 0f, 2f, 3f), bass = 400),
    SoundEffect("Classic", listOf(3f, 2f, 0f, 1f, 3f), reverb = 4)
)

/** Stretches the 5-point curve over [bands] bands and converts dB to millibels inside the phone's allowed range. */
private fun levelsFor(e: SoundEffect, bands: Int, minL: Int, maxL: Int): List<Int> {
    if (bands <= 0) return emptyList()
    val pts = e.curve
    return List(bands) { i ->
        val p = if (bands == 1) 0f else i.toFloat() / (bands - 1)
        val x = p * (pts.size - 1)
        val lo = x.toInt().coerceIn(0, pts.size - 1)
        val hi = (lo + 1).coerceAtMost(pts.size - 1)
        val db = pts[lo] + (pts[hi] - pts[lo]) * (x - lo)
        (db * 100f).toInt().coerceIn(minL, maxL)
    }
}

fun applySoundEffect(vm: PlayerVM, e: SoundEffect, bands: Int, minL: Int, maxL: Int) {
    vm.setEqOn(true)
    levelsFor(e, bands, minL, maxL).forEachIndexed { i, l -> vm.setEqBand(i, l) }
    vm.setFx("bass", e.bass)
    vm.setFx("virt", e.surround)
    vm.setFx("reverb", e.reverb)
    // the loudness boost adds distortion on top of the clean look, so the clear look turns it off
    if (e.name == "Clear") vm.setFx("loud", 0)
}

/** The "Sound effects" tab of the equalizer page. */
@Composable
fun ColumnScope.SoundEffectsList(vm: PlayerVM, bands: Int, minL: Int, maxL: Int) {
    var applied by remember { mutableStateOf("") }
    if (bands <= 0) {
        PageCard { Text(stringResource(R.string.eq_unavailable), color = Color.Gray, modifier = Modifier.padding(vertical = 16.dp)) }
        return
    }
    Text(
        "Tap Apply to set the equalizer, bass, surround and reverb in one go. You can still fine-tune them afterwards.",
        color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
    SoundEffects.forEach { e ->
        val on = applied == e.name
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(AppCard)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Equalizer, null, tint = if (on) PulsePink else Color.LightGray, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(12.dp))
            Text(e.name, Modifier.weight(1f), color = if (on) PulsePink else Color.White, fontSize = 16.sp)
            TextButton(onClick = { applySoundEffect(vm, e, bands, minL, maxL); applied = e.name }) {
                Text(if (on) "Applied" else stringResource(R.string.apply), color = PulsePink)
            }
        }
    }
    TextButton(onClick = {
        vm.resetEq(); vm.setFx("bass", 0); vm.setFx("virt", 0); vm.setFx("reverb", 0); applied = ""
    }) { Text(stringResource(R.string.t_reset_effects), color = Color.White.copy(alpha = 0.7f)) }
    Spacer(Modifier.height(8.dp))
}
