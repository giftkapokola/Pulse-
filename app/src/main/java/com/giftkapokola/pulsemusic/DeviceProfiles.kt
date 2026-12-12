package com.giftkapokola.pulsemusic

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun outputLabel(cat: String) = when (cat) {
    "wired" -> "Wired headphones"
    "bluetooth" -> "Bluetooth"
    else -> "Speaker"
}

/**
 * Sound profile per output. When on, Pulse remembers the equalizers and effects separately for the phone speaker,
 * wired headphones and Bluetooth, and loads the saved sound whenever the output changes.
 */
@Composable
fun DeviceProfileCard(vm: PlayerVM) {
    val on = vm.extras.getInt("fx_dev_eq", 0) == 1
    val cur = vm.devCurrent
    val saved = vm.devSaved
    PageCard {
        Row(
            Modifier.fillMaxWidth().clickable { vm.setFx("dev_eq", if (on) 0 else 1) }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Sound profile per output", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(
                    "Remembers your equalizer and effects separately for the speaker, wired headphones and Bluetooth, and loads them when the output changes. An output with no saved profile keeps the current sound.",
                    color = Color.Gray, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 3.dp, end = 12.dp)
                )
            }
            Switch(checked = on, onCheckedChange = { vm.setFx("dev_eq", if (it) 1 else 0) }, colors = pinkSwitch())
        }
        if (on) {
            Text("Playing through: ${outputLabel(cur)}", color = Color.White.copy(alpha = .8f), fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { vm.saveDeviceProfile(cur) }) {
                    Text(if (cur in saved) "Update ${outputLabel(cur)}" else "Save for ${outputLabel(cur)}")
                }
            }
            if (saved.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                for (cat in saved) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(outputLabel(cat), Modifier.weight(1f), color = Color.White, fontSize = 15.sp)
                        Text(
                            "Remove", color = PulsePink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { vm.deleteDeviceProfile(cat) }.padding(8.dp)
                        )
                    }
                }
            } else {
                Text("Set your equalizer and effects the way you like for this output, then tap Save.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(6.dp))
        }
    }
    Spacer(Modifier.height(12.dp))
}
