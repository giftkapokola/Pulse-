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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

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


// ---- full-screen pages ---------------------------------------------------------------------------------

@Composable
private fun PageFrame(vm: PlayerVM, title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val (wash, fade) = headerBrushes(vm.style)
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(
            Modifier.fillMaxWidth().background(wash).background(fade).statusBarsPadding().padding(start = 4.dp, top = 8.dp, bottom = 22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(top = 8.dp),
            content = {
                content()
                Spacer(Modifier.height(24.dp))
                Spacer(Modifier.navigationBarsPadding())
            }
        )
    }
}

@Composable
private fun PageCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF1C1C1C)).padding(horizontal = 18.dp, vertical = 8.dp),
        content = content
    )
}

@Composable
fun PlaybackSettingsPage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    PageFrame(vm, "Settings", onBack) {
        PageCard {
            SettingLine("Background playback", "Music continues when the app is in the background.", "ON")
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            SettingLine("Media notification", "Android provides playback controls in the notification shade.", "SYSTEM")
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            SettingLine("Audio focus", "Playback responds to audio interruptions from other apps.", "ON")
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            SettingLine("Crossfade", "Not yet supported by the current playback engine.", "COMING SOON")
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            SettingLine("Volume normalization", "Not yet supported by the current playback engine.", "COMING SOON")
        }
        Spacer(Modifier.height(16.dp))
        PageCard {
            Row(
                Modifier.fillMaxWidth().clickable {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                }.padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Open system app settings", Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.6f))
            }
        }
        Text(
            "Advanced options are shown as unavailable until their audio-engine support is implemented.",
            color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp, start = 4.dp)
        )
    }
}

@Composable
fun AboutPage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val version = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (t: Throwable) { "" }
    PageFrame(vm, "About us", onBack) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(96.dp).clip(CircleShape).background(Brush.linearGradient(HeaderStyles[vm.style.coerceIn(0, HeaderStyles.lastIndex)].colors)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.MusicNote, null, tint = Color.White, modifier = Modifier.size(56.dp)) }
            Spacer(Modifier.height(14.dp))
            Text("Pulse Music", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(4.dp))
            Text("Version $version", fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f))
        }
        Spacer(Modifier.height(8.dp))
        PageCard {
            Text(
                "An offline music player. It plays the songs on your phone.",
                color = Color.White, fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(vertical = 12.dp)
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Text(
                "No account, nothing leaves your device.",
                color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(vertical = 12.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        PageCard {
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Version", Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
                Text(version ?: "", color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp)
            }
        }
    }
}

@Composable
fun EqualizerPage(vm: PlayerVM, onBack: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val ex = vm.extras
    val bands = ex.getInt("eq_bands", 0)
    val freqs = ex.getIntArray("eq_freqs")
    val levels = ex.getIntArray("eq_levels")
    val minL = ex.getInt("eq_min", -1500)
    val maxL = ex.getInt("eq_max", 1500)
    val presets = ex.getStringArray("eq_presets") ?: emptyArray()
    val on = ex.getBoolean("eq_on", false)
    val sliderColors = SliderDefaults.colors(
        thumbColor = PulsePink, activeTrackColor = PulsePink, inactiveTrackColor = Color.White.copy(alpha = 0.2f)
    )

    PageFrame(vm, "Equalizer & sound effects", onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)) {
            listOf("Equalizer", "Sound Effects").forEachIndexed { i, label ->
                Column(Modifier.clickable { tab = i }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, color = if (tab == i) PulsePink else Color.Gray, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.width(42.dp).height(3.dp).clip(CircleShape).background(if (tab == i) PulsePink else Color.Transparent))
                }
            }
        }
        if (bands == 0 || freqs == null) {
            PageCard {
                Text(
                    "The device equalizer is unavailable. Start playing a song and reopen this screen.",
                    color = Color.Gray, modifier = Modifier.padding(vertical = 16.dp)
                )
            }
        } else if (tab == 0) {
            PageCard {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Apply Setting", Modifier.weight(1f), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Switch(
                        checked = on, onCheckedChange = { vm.setEqOn(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = PulsePink, checkedThumbColor = Color.White)
                    )
                }
            }
            if (presets.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEachIndexed { i, name ->
                        Text(
                            name,
                            Modifier.clip(CircleShape).background(Color(0xFF252525)).clickable(enabled = on) { vm.setEqPreset(i) }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            color = if (on) Color.White else Color.Gray, fontSize = 13.sp
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            PageCard {
                for (b in 0 until bands) {
                    val hz = freqs.getOrNull(b) ?: 0
                    val label = if (hz >= 1000) String.format(Locale.US, "%.1f kHz", hz / 1000.0) else "$hz Hz"
                    val level = levels?.getOrNull(b) ?: 0
                    Spacer(Modifier.height(8.dp))
                    Row {
                        Text(label, Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                        Text(String.format(Locale.US, "%+.1f dB", level / 100.0), color = Color.Gray, fontSize = 13.sp)
                    }
                    Slider(
                        value = level.toFloat().coerceIn(minL.toFloat(), maxL.toFloat()),
                        onValueChange = { vm.setEqBand(b, it.toInt()) },
                        valueRange = minL.toFloat()..maxL.toFloat(),
                        enabled = on, colors = sliderColors
                    )
                }
            }
        } else {
            presets.forEachIndexed { i, name ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1C1C1C)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Equalizer, null, tint = Color.LightGray, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp)); Text(name, Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
                    TextButton(onClick = { vm.setEqOn(true); vm.setEqPreset(i) }) { Text("Apply", color = PulsePink) }
                }
            }
        }
    }
}

@Composable
fun LanguagePage(vm: PlayerVM, onBack: () -> Unit) {
    val langs = listOf("English", "हिन्दी", "বাংলা", "தமிழ்", "తెలుగు", "Español", "العربية", "Português", "Français", "Indonesia", "ಕನ್ನಡ", "日本語", "한국어", "ภาษาไทย")
    PageFrame(vm, "Language", onBack) {
        PageCard {
            langs.forEachIndexed { i, name ->
                if (i > 0) HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Row(Modifier.fillMaxWidth().padding(vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), color = Color.White, fontSize = 17.sp)
                    Text(if (i == 0) "✓" else "Coming soon", color = if (i == 0) PulsePink else Color.Gray, fontSize = 12.sp)
                }
            }
        }
        Text(
            "English is currently the available interface language. More translations will be added in a future update.",
            color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp, start = 4.dp)
        )
    }
}

@Composable
fun SleepTimerPage(vm: PlayerVM, active: Boolean, onBack: () -> Unit) {
    PageFrame(vm, "Sleep timer", onBack) {
        PageCard {
            listOf(15, 30, 45, 60, 90).forEachIndexed { i, m ->
                if (i > 0) HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Text(
                    "$m minutes",
                    Modifier.fillMaxWidth().clickable { vm.setSleep(m); onBack() }.padding(vertical = 16.dp),
                    color = Color.White, fontSize = 17.sp
                )
            }
        }
        if (active) {
            Spacer(Modifier.height(16.dp))
            PageCard {
                Text(
                    "Turn off timer",
                    Modifier.fillMaxWidth().clickable { vm.setSleep(0); onBack() }.padding(vertical = 16.dp),
                    color = MaterialTheme.colorScheme.error, fontSize = 17.sp
                )
            }
        }
    }
}
