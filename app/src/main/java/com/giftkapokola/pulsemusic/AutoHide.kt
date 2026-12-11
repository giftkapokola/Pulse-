package com.giftkapokola.pulsemusic

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** How long the player controls stay with no touch before they fade out (only when "Auto-hide player controls" is on). */
const val PLAYER_HIDE_AFTER_MS = 1200L

/**
 * Swipe up = next song, swipe down = previous song. Add this to the player while the controls are hidden. Tap shows the controls again.
 * The swipe is watched on the Initial pass, so the pager and the lyrics list cannot take the touch first, and it counts every
 * movement since the finger went down (not only what is left after the touch slop).
 */
fun Modifier.hiddenPlayerGestures(onNext: () -> Unit, onPrevious: () -> Unit, onTap: () -> Unit): Modifier = this
    .pointerInput(Unit) {
        val trigger = 40.dp.toPx()
        val slop = viewConfiguration.touchSlop
        // the seek bar sits at the bottom; a tap there seeks and must not bring the controls back
        val seekZone = 140.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val inSeekZone = down.position.y > size.height - seekZone
            var total = Offset.Zero
            var fired = false
            var moved = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    // finger lifted without moving much = a tap. Seen on the Initial pass (and not consumed), so lyric lines or the pager cannot swallow it.
                    if (!fired && !moved && !inSeekZone) onTap()
                    break
                }
                total += change.positionChange()
                if (abs(total.x) > slop || abs(total.y) > slop) moved = true
                // mostly vertical and far enough: up = next, down = previous, once per swipe
                if (!fired && abs(total.y) >= trigger && abs(total.y) > abs(total.x) * 1.5f) {
                    fired = true
                    if (total.y < 0f) onNext() else onPrevious()
                }
                if (fired) event.changes.forEach { it.consume() }
            }
        }
    }

/**
 * The seek bar shown while the controls are hidden: a row of dots and short bars like a waveform. The part already played is
 * coloured, and the pet stands on the bar at the current position. Drag or tap the bar to seek.
 * [seed] makes every song get its own (fixed) bar pattern.
 */
@Composable
fun PetWaveSeek(
    progress: Float,
    playing: Boolean,
    seed: Int,
    onSeek: (Float) -> Unit,
    onSeekDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val petRes = remember { ctx.resources.getIdentifier("pet_dog", "drawable", ctx.packageName) }
    val density = LocalDensity.current
    var widthPx by remember { mutableIntStateOf(1) }
    val petSize = 64.dp

    // the pet bobs up and down a little while the music plays
    val bob = rememberInfiniteTransition(label = "petBob")
    val bobY by bob.animateFloat(0f, 1f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "bob")
    val lift = if (playing) -6f * bobY else 0f

    val bars = 64
    val heights = remember(seed) {
        FloatArray(bars) { i -> 0.22f + 0.78f * abs(sin((i + 1) * 12.9898 + seed * 0.37).toFloat() * 0.5f + 0.5f * sin(i * 0.31f)) }
    }
    val p = progress.coerceIn(0f, 1f)

    Box(modifier.fillMaxWidth().height(96.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(40.dp).align(Alignment.BottomCenter)
                .pointerInput(Unit) { detectTapGestures { o -> onSeek((o.x / widthPx).coerceIn(0f, 1f)); onSeekDone() } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> onSeek((o.x / widthPx).coerceIn(0f, 1f)) },
                        onHorizontalDrag = { change, _ -> onSeek((change.position.x / widthPx).coerceIn(0f, 1f)) },
                        onDragEnd = { onSeekDone() },
                        onDragCancel = { onSeekDone() }
                    )
                }
        ) {
            widthPx = size.width.roundToInt().coerceAtLeast(1)
            val step = size.width / bars
            val w = step * 0.42f
            for (i in 0 until bars) {
                val x = i * step + step / 2f
                val played = (i + 0.5f) / bars <= p
                val h = size.height * heights[i] * (if (played) 0.9f else 0.55f)
                val dotOnly = !played && i % 2 == 0
                val barH = if (dotOnly) w else h.coerceAtLeast(w)
                drawRoundRect(
                    color = if (played) Color(0xFFFFB199) else Color(0xFFFFB199).copy(alpha = 0.55f),
                    topLeft = Offset(x - w / 2f, (size.height - barH) / 2f),
                    size = Size(w, barH),
                    cornerRadius = CornerRadius(w / 2f, w / 2f)
                )
            }
        }
        // the pet: a picture named pet_dog in res/drawable if there is one, otherwise a dog emoji
        val petX = with(density) { (p * widthPx).roundToInt() - (petSize.toPx() / 2f).roundToInt() }
        Box(Modifier.align(Alignment.TopStart).size(petSize).offset { IntOffset(petX, lift.dp.roundToPx()) }, contentAlignment = Alignment.Center) {
            if (petRes != 0) Image(painterResource(petRes), null, Modifier.size(petSize), contentScale = ContentScale.Fit)
            else Text("\uD83D\uDC36", fontSize = 40.sp)
        }
    }
}
