package com.pulse.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun PlaybackSettingsDialog(onDone: () -> Unit) {
    AlertDialog(onDismissRequest = onDone, title = { Text("Playback Setting") }, text = {
        Column(Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState())) {
            SettingLine("Background playback", "Music continues when the app is in the background.", "ON")
            SettingLine("Media notification", "Android provides playback controls in the notification shade.", "SYSTEM")
            SettingLine("Audio focus", "Playback responds to audio interruptions from other apps.", "ON")
            SettingLine("Crossfade", "Not yet supported by the current playback engine.", "COMING SOON")
            SettingLine("Volume normalization", "Not yet supported by the current playback engine.", "COMING SOON")
            Text("Advanced options are shown as unavailable until their audio-engine support is implemented.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
        }
    }, confirmButton = { TextButton(onClick = onDone) { Text("Close") } })
}

@Composable
fun LanguageDialog(onDone: () -> Unit) {
    val langs = listOf("English", "हिन्दी", "বাংলা", "தமிழ்", "తెలుగు", "Español", "العربية", "Português", "Français", "Indonesia", "ಕನ್ನಡ", "日本語", "한국어", "ภาษาไทย")
    AlertDialog(onDismissRequest = onDone, title = { Text("Language") }, text = {
        Column(Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState())) {
            langs.forEachIndexed { i, name ->
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), color = Color.White, fontSize = 17.sp)
                    Text(if (i == 0) "✓" else "Coming soon", color = if (i == 0) PulsePink else Color.Gray, fontSize = 12.sp)
                }
            }
            Text("English is currently the available interface language. More translations will be added in a future update.", color = Color.Gray, fontSize = 12.sp)
        }
    }, confirmButton = { TextButton(onClick = onDone) { Text("Close") } })
}

@Composable
fun SoundEffectsDialog(vm: PlayerVM, onDone: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val ex = vm.extras
    val bands = ex.getInt("eq_bands", 0)
    val freqs = ex.getIntArray("eq_freqs")
    val levels = ex.getIntArray("eq_levels")
    val minL = ex.getInt("eq_min", -1500)
    val maxL = ex.getInt("eq_max", 1500)
    val presets = ex.getStringArray("eq_presets") ?: emptyArray()
    val on = ex.getBoolean("eq_on", false)
    AlertDialog(onDismissRequest = onDone, title = {
        Column {
            Text("Sound & Effects")
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(top = 12.dp)) {
                listOf("Equalizer", "Sound Effects").forEachIndexed { i, label ->
                    Column(Modifier.clickable { tab = i }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, color = if (tab == i) PulsePink else Color.Gray, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp)); Box(Modifier.width(42.dp).height(3.dp).clip(CircleShape).background(if (tab == i) PulsePink else Color.Transparent))
                    }
                }
            }
        }
    }, text = {
        Column(Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState())) {
            if (bands == 0 || freqs == null) {
                Text("The device equalizer is unavailable. Start playing a song and reopen this screen.", color = Color.Gray)
            } else if (tab == 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Apply Setting", Modifier.weight(1f), color = Color.White)
                    Switch(checked = on, onCheckedChange = { vm.setEqOn(it) })
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    presets.forEachIndexed { i, name ->
                        Text(name, Modifier.clip(CircleShape).background(Color(0xFF252525)).clickable(enabled = on) { vm.setEqPreset(i) }.padding(horizontal = 11.dp, vertical = 8.dp), color = Color.White, fontSize = 12.sp)
                    }
                }
                for (b in 0 until bands) {
                    val hz = freqs.getOrNull(b) ?: 0
                    val label = if (hz >= 1000) String.format(Locale.US, "%.1f kHz", hz / 1000.0) else "$hz Hz"
                    val level = levels?.getOrNull(b) ?: 0
                    Text("$label  ${String.format(Locale.US, "%+.1f dB", level / 100.0)}", color = Color.Gray, fontSize = 12.sp)
                    Slider(value = level.toFloat().coerceIn(minL.toFloat(), maxL.toFloat()), onValueChange = { vm.setEqBand(b, it.toInt()) }, valueRange = minL.toFloat()..maxL.toFloat(), enabled = on)
                }
            } else {
                presets.forEachIndexed { i, name ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(13.dp)).background(Color(0xFF202020)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Equalizer, null, tint = Color.LightGray, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp)); Text(name, Modifier.weight(1f), color = Color.White)
                        TextButton(onClick = { vm.setEqOn(true); vm.setEqPreset(i) }) { Text("Apply", color = PulsePink) }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDone) { Text("Close") } })
}

@Composable
private fun SettingLine(title: String, body: String, status: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), color = Color.White, fontSize = 15.sp)
            Text(status, color = if (status == "ON") PulsePink else Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Text(body, color = Color.Gray, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 4.dp))
    }
}
