package com.giftkapokola.pulsemusic

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One thing to point at. [key] matches a Modifier.tourTarget(key) on screen.
 * To announce a NEW feature: add a step here with a new key and put tourTarget on its button.
 * People who already finished the tour will only be shown the new step.
 */
private class TourStep(val key: String, val title: String, val text: String, val tab: Int? = null)

private fun tabStep(id: Int, title: String, text: String) = TourStep("tab_$id", title, text, id)

// tabs are listed in the order they appear on screen (TAB_ORDER)
private val STEPS = listOf(
    tabStep(0, "For You", "Your home page, with music picked from your library."),
    tabStep(1, "Songs", "Every song on your phone. Long-press to select several."),
    tabStep(4, "Playlists", "Your own playlists and the smart ones that fill themselves."),
    tabStep(9, "Videos", "The videos on your phone."),
    tabStep(2, "Albums", "Your music grouped by album."),
    tabStep(3, "Artists", "Your music grouped by artist."),
    tabStep(5, "Folders", "Browse by the folders on your phone."),
    tabStep(6, "Genres", "Browse by genre."),
    tabStep(7, "QuotesNova", "Quotes to read while you listen."),
    tabStep(8, "Cloud", "Play music from your Google Drive."),
    TourStep("search", "Search", "Find songs, albums, artists and playlists."),
    TourStep("me", "Me", "Your account, settings and listening stats."),
    TourStep("mini", "Mini player", "Tap it to open the full player.")
)

/** Where each target is on screen, and what the tour is doing. */
object Tour {
    val bounds = mutableStateMapOf<String, Rect>()
    var focusTab by mutableStateOf<Int?>(null)   // the tab row scrolls to this one
    var active by mutableStateOf(false)
}

fun Modifier.tourTarget(key: String): Modifier = onGloballyPositioned { Tour.bounds[key] = it.boundsInRoot() }

private fun tourPrefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("pulse_feature_tour", Context.MODE_PRIVATE)

/** Dims the screen, leaves a hole over one button or tab at a time and explains it. */
@Composable
fun FeatureTour(hasMiniPlayer: Boolean) {
    val ctx = LocalContext.current
    var seen by remember { mutableStateOf(tourPrefs(ctx).getStringSet("seen", emptySet())!!.toSet()) }
    var index by remember { mutableStateOf(0) }
    val steps = remember(seen, hasMiniPlayer) { STEPS.filter { it.key !in seen && (it.key != "mini" || hasMiniPlayer) } }
    val step = steps.getOrNull(index)

    LaunchedEffect(step?.key) {
        Tour.active = step != null
        Tour.focusTab = step?.tab
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { Tour.active = false; Tour.focusTab = null } }
    if (step == null) return

    fun finish(keys: List<String>) {
        seen = seen + keys
        tourPrefs(ctx).edit().putStringSet("seen", seen).apply()
        index = 0
    }
    // "seen" is saved at the end, so closing the app halfway shows the tour again
    fun next() { if (index < steps.lastIndex) index++ else finish(steps.map { it.key }) }
    fun skip() = finish(STEPS.map { it.key })

    BackHandler { skip() }

    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        val target = Tour.bounds[step.key]
        val accent = PulsePink
        Canvas(Modifier.fillMaxSize()) {
            val path = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                if (target != null) addRoundRect(RoundRect(target, CornerRadius(14.dp.toPx())))
            }
            drawPath(path, Color.Black.copy(alpha = 0.78f))
            if (target != null) drawRoundRect(accent, target.topLeft, target.size, CornerRadius(14.dp.toPx()), style = Stroke(2.dp.toPx()))
        }

        // the card sits under targets in the top half of the screen and above targets in the bottom half
        val below = target == null || target.center.y < constraints.maxHeight / 2f
        val gap = with(LocalDensity.current) {
            if (target == null) 120.dp
            else if (below) target.bottom.toDp() + 14.dp
            else (constraints.maxHeight - target.top).toDp() + 14.dp
        }
        Column(
            Modifier.align(if (below) Alignment.TopCenter else Alignment.BottomCenter)
                .padding(start = 20.dp, end = 20.dp, top = if (below) gap else 0.dp, bottom = if (below) 0.dp else gap)
                .fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF1E1E1E)).padding(20.dp)
        ) {
            Text(step.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text(step.text, fontSize = 15.sp, lineHeight = 21.sp, color = Color.White.copy(alpha = 0.8f))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${index + 1} of ${steps.size}", fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.weight(1f))
                TextButton(onClick = { skip() }) { Text("Skip", color = Color.White.copy(alpha = 0.7f)) }
                Button(onClick = { next() }, colors = ButtonDefaults.buttonColors(containerColor = accent)) {
                    Text(if (index == steps.lastIndex) "Done" else "Next", color = Color.White)
                }
            }
        }
    }
}
