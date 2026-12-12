package com.giftkapokola.pulsemusic

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The extra player tools (speed, sleep timer, A-B loop, 10-second skips, sound effects, lyrics settings and the
 * quote) live here so the player itself only shows the cover and the main controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerMoreSheet(
    vm: PlayerVM,
    position: Long,
    sleepOn: Boolean,
    quote: String,
    onSkip: (Long) -> Unit,
    onSleep: () -> Unit,
    onEq: () -> Unit,
    onLyricsSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val speedText = (if (vm.speed % 1f == 0f) vm.speed.toInt().toString() else vm.speed.toString().trimEnd('0')) + "x"
    val speedOn = kotlin.math.abs(vm.speed - 1f) >= 0.01f

    @Composable
    fun ToolRow(icon: ImageVector, label: String, value: String = "", on: Boolean = false, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onClick() }.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = if (on) PulsePink else Color.White.copy(alpha = .9f), modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
            Text(label, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
            if (value.isNotEmpty()) Text(value, color = if (on) PulsePink else Color.White.copy(alpha = .6f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedSheetState(),
        containerColor = Color(0xFF1E1E1E),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        androidx.activity.compose.BackHandler { onDismiss() }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            ToolRow(Icons.Filled.Speed, "Playback speed", speedText, speedOn) { vm.cycleSpeed() }
            PitchRow(vm)
            ToolRow(Icons.Filled.Bedtime, "Sleep timer", if (sleepOn) "On" else "Off", sleepOn) { onDismiss(); onSleep() }
            ToolRow(Icons.Filled.Equalizer, "Sound effects", "") { onDismiss(); onEq() }
            ToolRow(Icons.Filled.Lyrics, "Lyrics settings and karaoke", "") { onDismiss(); onLyricsSettings() }

            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Repeat, null, tint = Color.White.copy(alpha = .9f), modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
                Text("A-B loop", color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            AbLoopBar(vm, position)

            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onSkip(-10_000L) }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Filled.Replay10, "Back 10 seconds", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.width(28.dp))
                IconButton(onClick = { onSkip(10_000L) }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Filled.Forward10, "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }

            if (quote.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    quote, color = Color.White.copy(alpha = .75f), fontSize = 14.sp, fontStyle = FontStyle.Italic, lineHeight = 20.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .07f)).padding(16.dp)
                )
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}


/** Pitch in semitones, and whether changing the speed also changes the pitch. */
@Composable
private fun PitchRow(vm: PlayerVM) {
    val st = vm.pitchSt
    val on = st != 0
    val label = if (st > 0) "+$st" else "$st"
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.MusicNote, null, tint = if (on) PulsePink else Color.White.copy(alpha = .9f), modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Text("Pitch", color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
        IconButton(onClick = { vm.setPitch(st - 1) }, enabled = st > -6) {
            Icon(Icons.Filled.Remove, "Lower pitch", tint = Color.White)
        }
        Text(
            label,
            color = if (on) PulsePink else Color.White.copy(alpha = .6f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(34.dp).clickable(enabled = on) { vm.setPitch(0) },
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        IconButton(onClick = { vm.setPitch(st + 1) }, enabled = st < 6) {
            Icon(Icons.Filled.Add, "Raise pitch", tint = Color.White)
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { vm.setKeepPitch(!vm.keepPitch) }.padding(start = 52.dp, end = 12.dp, top = 2.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Keep pitch when speed changes", color = Color.White.copy(alpha = .75f), fontSize = 14.sp, modifier = Modifier.weight(1f))
        androidx.compose.material3.Switch(checked = vm.keepPitch, onCheckedChange = { vm.setKeepPitch(it) })
    }
}
