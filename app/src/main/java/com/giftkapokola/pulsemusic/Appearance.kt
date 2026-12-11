package com.giftkapokola.pulsemusic

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One dark look. [bg] is the page, [card] is cards and fields, [cardAlt] is menus, dialogs and top bars. */
class DarkLook(
    val id: String, val label: String, val note: String,
    val bg: Color, val card: Color, val cardAlt: Color, val container: Color, val containerHigh: Color,
    /** When set, the headers (Me and the library) are this one plain colour instead of the Style Center gradient. */
    val header: Color? = null
)

val DarkLooks = listOf(
    DarkLook("amoled", "AMOLED black", "Pure black. Saves battery on OLED screens.",
        Color.Black, Color(0xFF1C1C1C), Color(0xFF202020), Color(0xFF1A1A1A), Color(0xFF222222)),
    DarkLook("charcoal", "Dark", "Soft dark grey, easier on the eyes at night.",
        Color(0xFF121212), Color(0xFF1E1E1E), Color(0xFF262626), Color(0xFF1E1E1E), Color(0xFF2A2A2A)),
    DarkLook("midnight", "Midnight blue", "Deep blue-black.",
        Color(0xFF0B0E14), Color(0xFF161B26), Color(0xFF1C2230), Color(0xFF151A24), Color(0xFF1F2636)),
    DarkLook("black_all", "All black (header too)", "Pure black everywhere, including the header. No colour gradient.",
        Color.Black, Color(0xFF1C1C1C), Color(0xFF202020), Color(0xFF1A1A1A), Color(0xFF222222), header = Color.Black),
    DarkLook("navy_all", "Dark blue (header too)", "Deep dark blue everywhere, including the header. No colour gradient.",
        Color(0xFF0A1226), Color(0xFF142042), Color(0xFF1A2850), Color(0xFF111B38), Color(0xFF1C2A52), header = Color(0xFF0A1226))
)

/** Holds the chosen dark look. Changing it redraws the app straight away. */
object ThemeMode {
    var current by mutableStateOf(DarkLooks[0].id); private set

    val look: DarkLook get() = DarkLooks.firstOrNull { it.id == current } ?: DarkLooks[0]

    fun load(ctx: Context) {
        val saved = Prefs(ctx.applicationContext).themeId
        current = if (DarkLooks.any { it.id == saved }) saved else DarkLooks[0].id
    }

    fun choose(ctx: Context, id: String) {
        if (DarkLooks.none { it.id == id }) return
        current = id
        Prefs(ctx.applicationContext).themeId = id
    }
}

// Used everywhere instead of fixed colours, so the chosen look applies to every screen.
val AppBg: Color get() = ThemeMode.look.bg
val AppCard: Color get() = ThemeMode.look.card
val AppCardAlt: Color get() = ThemeMode.look.cardAlt

@Composable
fun AppearancePage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    PageFrame(vm, "Dark theme", onBack) {
        if (AccentMode.supported) {
            PageCard {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Match wallpaper colors", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text("Highlights, buttons and selected items follow the colors of your wallpaper. Backgrounds stay as chosen below.", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
                    }
                    androidx.compose.material3.Switch(checked = AccentMode.dynamic, onCheckedChange = { AccentMode.set(ctx, it) })
                }
            }
        }
        PageCard {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Compact song list", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Smaller rows so more songs fit on the screen.", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
                }
                androidx.compose.material3.Switch(checked = RowDensity.compact, onCheckedChange = { RowDensity.set(ctx, it) })
            }
        }
        PageCard {
            DarkLooks.forEachIndexed { i, l ->
                if (i > 0) HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                val on = l.id == ThemeMode.current
                Row(
                    Modifier.fillMaxWidth().clickable { ThemeMode.choose(ctx, l.id) }.padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // small preview: page colour with a card on it
                    Box(
                        Modifier.size(54.dp, 40.dp).clip(RoundedCornerShape(10.dp)).background(l.bg)
                            .border(1.5.dp, if (on) PulsePink else Color.White.copy(alpha = 0.2f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(Modifier.padding(bottom = 6.dp).size(40.dp, 14.dp).clip(RoundedCornerShape(5.dp)).background(l.card))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.label, color = if (on) PulsePink else Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(l.note, color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
                    }
                    if (on) Text("✓", color = PulsePink, fontSize = 16.sp)
                }
            }
        }
    }
}
