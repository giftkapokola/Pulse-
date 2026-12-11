package com.giftkapokola.pulsemusic

import androidx.compose.ui.res.stringResource
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One font the person can pick. [id] is what gets saved on the phone. */
class AppFontChoice(val id: String, val label: String, val family: FontFamily)

private val InterFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

private val PoppinsFamily = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_medium, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold)
)

private val FiraFamily = FontFamily(
    Font(R.font.firasans_regular, FontWeight.Normal),
    Font(R.font.firasans_medium, FontWeight.Medium),
    Font(R.font.firasans_semibold, FontWeight.SemiBold),
    Font(R.font.firasans_bold, FontWeight.Bold)
)

private val CrimsonFamily = FontFamily(
    Font(R.font.crimsontext_regular, FontWeight.Normal),
    Font(R.font.crimsontext_regular, FontWeight.Medium),
    Font(R.font.crimsontext_semibold, FontWeight.SemiBold),
    Font(R.font.crimsontext_bold, FontWeight.Bold)
)

private val MonoFamily = FontFamily(
    Font(R.font.anonymouspro_regular, FontWeight.Normal),
    Font(R.font.anonymouspro_regular, FontWeight.Medium),
    Font(R.font.anonymouspro_bold, FontWeight.SemiBold),
    Font(R.font.anonymouspro_bold, FontWeight.Bold)
)

private val ComicFamily = FontFamily(
    Font(R.font.comicrelief_regular, FontWeight.Normal),
    Font(R.font.comicrelief_regular, FontWeight.Medium),
    Font(R.font.comicrelief_bold, FontWeight.SemiBold),
    Font(R.font.comicrelief_bold, FontWeight.Bold)
)

/** The first one is the default. "System" follows the phone's own font and design; the last four also use phone fonts, so they cost no space. */
val FontChoices: List<AppFontChoice> = listOf(
    AppFontChoice("inter", "Inter (default)", InterFamily),
    AppFontChoice("system", "System (follow my phone)", FontFamily.Default),
    AppFontChoice("poppins", "Poppins", PoppinsFamily),
    AppFontChoice("fira", "Fira Sans", FiraFamily),
    AppFontChoice("crimson", "Crimson Text (serif)", CrimsonFamily),
    AppFontChoice("mono", "Anonymous Pro (mono)", MonoFamily),
    AppFontChoice("comic", "Comic Relief (playful)", ComicFamily),
    AppFontChoice("sys_sans", "Phone sans-serif", FontFamily.SansSerif),
    AppFontChoice("sys_serif", "Phone serif", FontFamily.Serif),
    AppFontChoice("sys_mono", "Phone monospace", FontFamily.Monospace),
    AppFontChoice("sys_hand", "Phone handwriting", FontFamily.Cursive)
)

/** Holds the chosen font. Changing it redraws the whole app straight away, no restart. */
object FontStore {
    var current by mutableStateOf(FontChoices[0].id); private set

    /** Text size multiplier (1 = normal), set in Me > Font. */
    var scale by mutableStateOf(1f); private set

    val family: FontFamily get() = (FontChoices.firstOrNull { it.id == current } ?: FontChoices[0]).family

    fun load(ctx: Context) {
        val saved = Prefs(ctx.applicationContext).fontId
        current = if (FontChoices.any { it.id == saved }) saved else FontChoices[0].id
        scale = Prefs(ctx.applicationContext).textScale.coerceIn(0.8f, 1.4f)
    }

    fun chooseScale(ctx: Context, v: Float) {
        scale = v
        Prefs(ctx.applicationContext).textScale = v
    }

    fun choose(ctx: Context, id: String) {
        if (FontChoices.none { it.id == id }) return
        current = id
        Prefs(ctx.applicationContext).fontId = id
    }
}

@Composable
fun FontPage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    PageFrame(vm, "Font", onBack) {
        // live preview: shows the chosen font and size on a song-like row
        PageCard {
            Column(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                Text("Preview", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                Text("Golden Hour", Modifier.padding(top = 6.dp), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text("Pulse Artist \u00B7 3:42", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        PageCard {
            Text(
                "Text size",
                Modifier.fillMaxWidth().padding(top = 12.dp),
                color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold
            )
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Small" to 0.9f, "Default" to 1f, "Large" to 1.15f, "Huge" to 1.3f).forEach { (label, v) ->
                    val on = kotlin.math.abs(FontStore.scale - v) < 0.01f
                    Text(
                        label,
                        Modifier.weight(1f)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                            .background(if (on) PulsePink else Color.White.copy(alpha = 0.08f))
                            .clickable { FontStore.chooseScale(ctx, v) }
                            .padding(vertical = 10.dp),
                        color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PageCard {
            Text(
                "Pick the font used across the whole app. System follows the font and text design set on your phone.",
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp
            )
            FontChoices.forEach { f ->
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                val on = f.id == FontStore.current
                Row(
                    Modifier.fillMaxWidth().clickable { FontStore.choose(ctx, f.id) }.padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        // each name is drawn in its own font so you can see it before choosing
                        Text(f.label, color = if (on) PulsePink else Color.White, fontSize = 17.sp, fontFamily = f.family, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.t_play_your_way), color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp, fontFamily = f.family)
                    }
                    if (on) Text("✓", color = PulsePink, fontSize = 16.sp)
                }
            }
        }
    }
}
