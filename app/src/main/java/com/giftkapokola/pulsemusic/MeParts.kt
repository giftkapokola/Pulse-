package com.giftkapokola.pulsemusic

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Playing time, with the top artist and the number of favourites under it. */
@Composable
internal fun MeStatsCard(vm: PlayerVM) {
    val s = remember(vm.dayMs, vm.playCounts, vm.playedMs, vm.songs) { computeStats(vm) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF14040F))
            .border(1.dp, Brush.horizontalGradient(listOf(PulsePink, Color(0xFF7A3FD0))), RoundedCornerShape(16.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Text(stringResource(R.string.playing_time), fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
        Spacer(Modifier.height(4.dp))
        Text(playingTime(vm.playedMs), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = PulsePink)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("Top artist", s.topArtist ?: "None yet", Modifier.weight(1f))
            MiniStat("Favorites", vm.favorites.size.toString() + (if (vm.favorites.size == 1) " song" else " songs"), Modifier.weight(1f))
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.06f)).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(label, fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The quote of the day (from the QuotesNova cache), with a share button. Nothing is shown until a quote is available. */
@Composable
internal fun MeQuoteCard() {
    val ctx = LocalContext.current
    var quote by remember { mutableStateOf<DailyQuote?>(null) }
    LaunchedEffect(Unit) { quote = cachedQuote() }
    val q = quote ?: return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp)).background(AppCard)
            .clickable(enabled = q.link.isNotBlank()) { openUrl(ctx, q.link) }
            .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Quote of the day", Modifier.weight(1f), fontSize = 13.sp, color = Color.White.copy(alpha = 0.65f))
            IconButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "\u201C" + q.text + "\u201D \u2014 " + q.author)
                ctx.startActivity(Intent.createChooser(send, "Share quote"))
            }) { Icon(Icons.Outlined.Share, "Share quote", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp)) }
        }
        Text(
            "\u201C" + q.text + "\u201D", Modifier.padding(end = 12.dp), fontSize = 15.sp, lineHeight = 22.sp,
            fontStyle = FontStyle.Italic, color = Color.White.copy(alpha = 0.9f), maxLines = 4, overflow = TextOverflow.Ellipsis
        )
        Text(q.author, Modifier.padding(top = 6.dp), fontSize = 13.sp, color = PulsePink)
    }
}
