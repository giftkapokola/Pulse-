package com.giftkapokola.pulsemusic

import androidx.compose.ui.res.stringResource
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A-B loop controls on the player: tap A at the start, B at the end, and that part repeats until you clear it. */
@Composable
fun AbLoopBar(vm: PlayerVM, position: Long) {
    val ctx = LocalContext.current
    val a = vm.abA
    val b = vm.abB
    val looping = a >= 0 && b > a

    @Composable
    fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
        Text(
            label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = if (on) Color.White else Color.White.copy(alpha = 0.8f),
            modifier = Modifier.clip(RoundedCornerShape(50))
                .background(if (on) PulsePink else Color.White.copy(alpha = 0.16f))
                .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Chip(if (a >= 0) "A  " + fmt(a) else "A", a >= 0) {
            // a new start point; keep B only if it is still after it
            vm.setAb(position, if (b > position) b else -1L)
        }
        Spacer(Modifier.width(10.dp))
        Chip(if (b >= 0) "B  " + fmt(b) else "B", b >= 0) {
            val start = if (a >= 0) a else 0L
            if (position - start < 500L) {
                Toast.makeText(ctx, "Pick a point after A", Toast.LENGTH_SHORT).show()
            } else {
                vm.setAb(start, position)
            }
        }
        if (a >= 0 || b >= 0) {
            IconButton(onClick = { vm.clearAb() }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Filled.Close, "Clear loop", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
            }
        }
        if (looping) {
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.t_looping), fontSize = 12.sp, color = PulsePink, fontWeight = FontWeight.Medium)
        }
    }
}
