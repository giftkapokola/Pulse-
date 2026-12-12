package com.giftkapokola.pulsemusic

import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Help for music that stops when the phone is busy: battery settings, and a list of why Android closed Pulse. */
@Composable
fun KeepRunningPage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    // check again every second, so the status is right when the person comes back from the phone settings
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }
    val unrestricted = remember(tick) { KeepAlive.isUnrestricted(ctx) }
    val exits = remember(tick) { ExitLog.entries(ctx) }
    val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }

    PageFrame(vm, "Keep Pulse running", onBack) {
        PageCard {
            Text(
                "Some phones close music apps to save battery or memory, especially when other apps are busy. " +
                    "Letting Pulse run in the background stops most of these cuts.",
                color = Color.Gray, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 12.dp)
            )
        }
        Spacer(Modifier.height(12.dp))

        PageCard {
            Text("Battery restrictions", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 12.dp))
            Text(
                if (unrestricted) "Pulse is allowed to run in the background." else "Your phone may close Pulse in the background.",
                color = if (unrestricted) PulsePink else Color(0xFFFFB74D), fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { KeepAlive.openBatterySettings(ctx) },
                colors = ButtonDefaults.buttonColors(containerColor = PulsePink, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open battery settings") }
            Spacer(Modifier.height(10.dp))
            Text(
                "On your $maker phone:\n" +
                    "1. Find Pulse in the list and choose \"Don't optimize\" or \"Unrestricted\".\n" +
                    "2. In the phone's app settings for Pulse, allow Autostart or Background activity if you see them.\n" +
                    "3. Open the recent apps screen and lock Pulse (press and hold its card, then choose Lock) so cleaners skip it.",
                color = Color.White.copy(alpha = .8f), fontSize = 13.sp, lineHeight = 19.sp
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { KeepAlive.openAppDetails(ctx) }) { Text("Open Pulse app settings") }
            Spacer(Modifier.height(12.dp))
        }
        Spacer(Modifier.height(12.dp))

        PageCard {
            Text("Why did Pulse stop?", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 12.dp))
            if (Build.VERSION.SDK_INT < 30) {
                Text("This list needs Android 11 or newer.", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            } else if (exits.isEmpty()) {
                Text(
                    "Nothing recorded yet. If Android closes Pulse, the reason appears here the next time you open the app.",
                    color = Color.Gray, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                )
            } else {
                Spacer(Modifier.height(6.dp))
                for (e in exits) {
                    Text(e.text, color = Color.White.copy(alpha = .85f), fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 4.dp))
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        if (DeviceTier.isLowMemory(ctx)) {
            Spacer(Modifier.height(12.dp))
            PageCard {
                Text(
                    "This phone has little memory. Pulse keeps its online lookups small here, and it switches crossfade off for a while when memory gets very low.",
                    color = Color.Gray, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
