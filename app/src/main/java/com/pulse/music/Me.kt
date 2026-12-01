package com.pulse.music

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun playingTime(ms: Long): String {
    val totalMin = ms / 60000
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "${h}h ${m}min" else "${m}min"
}

@Composable
fun MeScreen(vm: PlayerVM, onBack: () -> Unit) {
    // 0 = Me, 1 = settings, 2 = equalizer, 3 = about, 4 = language, 5 = sleep timer
    var page by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = page != 0) { page = 0 }
    when (page) {
        1 -> PlaybackSettingsPage(vm) { page = 0 }
        2 -> EqualizerPage(vm) { page = 0 }
        3 -> AboutPage(vm) { page = 0 }
        4 -> LanguagePage(vm) { page = 0 }
        5 -> SleepTimerPage(vm, vm.extras.getLong("sleep_end", 0L) > System.currentTimeMillis()) { page = 0 }
        else -> MeMain(vm, onBack) { page = it }
    }
}

@Composable
private fun MeMain(vm: PlayerVM, onBack: () -> Unit, openPage: (Int) -> Unit) {
    val ctx = LocalContext.current
    val (wash, fade) = headerBrushes(vm.style)
    var showStyle by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // gradient top: back, avatar, name
        Column(Modifier.fillMaxWidth().background(wash).background(fade).statusBarsPadding().padding(bottom = 28.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Text("Me", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(84.dp).border(3.dp, Color.White, CircleShape).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.MusicNote, null, tint = Color.White, modifier = Modifier.size(52.dp)) }
                Spacer(Modifier.width(18.dp))
                Column {
                    Text("Pulse Music", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.height(4.dp))
                    Text("${vm.songs.size} songs on this phone", fontSize = 14.sp, color = Color.White.copy(alpha = 0.75f))
                }
            }
        }

        // playing time card
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF14040F))
                .border(1.dp, Brush.horizontalGradient(listOf(PulsePink, Color(0xFF7A3FD0))), RoundedCornerShape(16.dp))
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Text("Playing Time", fontSize = 16.sp, color = Color.White.copy(alpha = 0.7f))
            Spacer(Modifier.height(6.dp))
            Text(playingTime(vm.playedMs), fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = PulsePink)
        }
        Spacer(Modifier.height(16.dp))

        // three tiles
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile("Style Center", Icons.Filled.Checkroom, Color(0xFF4A3550), Color(0xFFFF8A5C), Modifier.weight(1f)) { showStyle = true }
            Tile("Scan Songs", Icons.Filled.Refresh, Color(0xFF2E4A3C), Color(0xFF5CE08A), Modifier.weight(1f)) { vm.refresh() }
            Tile("Equalizer", Icons.Filled.Equalizer, Color(0xFF2F3E55), Color(0xFF5CA8FF), Modifier.weight(1f)) { openPage(2) }
        }
        Spacer(Modifier.height(16.dp))

        // menu list
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF1C1C1C)).padding(vertical = 6.dp)
        ) {
            MenuRow("Playback settings", Icons.Filled.Settings) { openPage(1) }
            MenuRow("Equalizer & sound effects", Icons.Filled.Equalizer) { openPage(2) }
            MenuRow("Language", Icons.Filled.Info) { openPage(4) }
            MenuRow("Sleep timer", Icons.Filled.Bedtime) { openPage(5) }
            MenuRow("App settings", Icons.Filled.Settings) {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
            }
            MenuRow("About us", Icons.Filled.Info) { openPage(3) }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showStyle) StyleDialog(vm) { showStyle = false }
}

@Composable
private fun Tile(label: String, icon: ImageVector, bg: Color, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(bg).clickable(onClick = onClick).padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(8.dp))
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White)
    }
}

@Composable
private fun MenuRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 17.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Color.White)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.6f))
    }
}

@Composable
private fun StyleDialog(vm: PlayerVM, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Style Center") },
        text = {
            Column {
                HeaderStyles.forEachIndexed { i, s ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.chooseStyle(i); onDone() }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(40.dp)
                                .border(if (vm.style == i) 3.dp else 0.dp, Color.White, CircleShape)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(s.colors))
                        )
                        Spacer(Modifier.width(16.dp))
                        Text(s.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Close") } }
    )
}
