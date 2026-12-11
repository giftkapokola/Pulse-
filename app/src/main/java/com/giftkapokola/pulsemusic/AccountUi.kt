package com.giftkapokola.pulsemusic

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun hoursText(ms: Long): String {
    val min = ms / 60000
    val h = min / 60
    return if (h > 0) "${h}h" else "${min}m"
}

/** Three small stats under the profile: time listened, songs on the phone, top artist. */
@Composable
internal fun AccountStatChips(vm: PlayerVM) {
    val s = remember(vm.dayMs, vm.playCounts, vm.playedMs, vm.songs) { computeStats(vm) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(hoursText(s.totalMs), "Listened", Modifier.weight(1f))
        Chip(vm.songs.size.toString(), "Songs", Modifier.weight(1f))
        Chip(s.topArtist ?: "None yet", "Top artist", Modifier.weight(1f))
    }
}

@Composable
private fun Chip(value: String, label: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(AppCard).padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f))
    }
}

/** Share card and Pulse Replay side by side. */
@Composable
internal fun AccountQuickActions(onShare: () -> Unit, onReplay: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuickAction(Icons.Outlined.Share, "Share card", Modifier.weight(1f), onShare)
        QuickAction(Icons.Outlined.PlayCircleOutline, "Pulse Replay", Modifier.weight(1f), onReplay)
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(AppCard).clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = PulsePink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 14.sp, color = Color.White)
    }
}

/** Badges in one sideways row; locked ones are dimmed. Tap one to see how to earn it. */
@Composable
internal fun AccountBadges(vm: PlayerVM) {
    val s = remember(vm.dayMs, vm.playCounts, vm.playedMs, vm.songs) { computeStats(vm) }
    val badges = remember(s, vm.playlists, vm.favorites) { badgesFor(vm, s) }
    var open by remember { mutableStateOf<AccBadge?>(null) }
    AccountSection("Badges  \u00B7  ${badges.count { it.earned }} of ${badges.size}")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        badges.sortedByDescending { it.earned }.forEach { b ->
            Column(
                Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).background(AppCard).clickable { open = b }
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    if (b.earned) Icons.Filled.Star else Icons.Filled.Lock, null,
                    tint = if (b.earned) PulsePink else Color.White.copy(alpha = 0.35f), modifier = Modifier.size(22.dp)
                )
                Text(
                    b.name, Modifier.padding(top = 4.dp), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (b.earned) Color.White else Color.White.copy(alpha = 0.45f), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
    open?.let { b ->
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(b.name) },
            text = { Text(if (b.earned) "Earned. ${b.how}." else "Locked. ${b.how}.") },
            confirmButton = { TextButton(onClick = { open = null }) { Text("OK", color = PulsePink) } }
        )
    }
}

/** A rounded card that holds a group of rows. */
@Composable
internal fun AccGroupCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppCard).padding(vertical = 4.dp), content = content)
}

/** A row that opens to show more underneath it (used for the existing backup, storage and device cards). */
@Composable
internal fun AccExpandRow(icon: ImageVector, title: String, value: String = "", valueColor: Color = Color.White.copy(alpha = 0.55f), content: @Composable () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, Modifier.weight(1f), fontSize = 15.sp, color = Color.White)
        if (value.isNotEmpty()) { Text(value, fontSize = 12.sp, color = valueColor); Spacer(Modifier.width(6.dp)) }
        Icon(
            if (open) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
            tint = Color.White.copy(alpha = 0.4f), modifier = Modifier.size(20.dp)
        )
    }
    if (open) Box(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp)) { Column { content() } }
}

/** A plain tappable row (arrow optional); [danger] paints it red. */
@Composable
internal fun AccActionRow(icon: ImageVector, title: String, danger: Boolean = false, arrow: Boolean = false, onClick: () -> Unit) {
    val c = if (danger) Color(0xFFF09595) else Color.White
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (danger) c else Color.White.copy(alpha = 0.75f), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, Modifier.weight(1f), fontSize = 15.sp, color = c)
        if (arrow) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.4f), modifier = Modifier.size(20.dp))
    }
}
