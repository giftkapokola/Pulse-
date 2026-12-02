package com.pulse.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private val LogoTop = Color(0xFFC48CFF)
private val LogoBottom = Color(0xFFA452F6)
private val SplashBg = Color(0xFF121212)

// (x0, x1, y0, y1) on a 720 x 720 canvas
private val LogoBars = listOf(
    floatArrayOf(149f, 192f, 306f, 413f),
    floatArrayOf(225f, 268f, 252f, 467f),
    floatArrayOf(301f, 344f, 211f, 555f),
    floatArrayOf(376f, 419f, 164f, 508f),
    floatArrayOf(452f, 495f, 241f, 478f),
    floatArrayOf(528f, 571f, 328f, 392f)
)

/** The Pulse logo: six rounded purple bars. [progress] 0..1 grows the bars from the centre line. */
@Composable
fun PulseLogo(modifier: Modifier = Modifier, progress: Float = 1f) {
    Canvas(modifier) {
        val k = size.minDimension / 720f
        val brush = Brush.verticalGradient(
            colors = listOf(LogoTop, LogoBottom),
            startY = 164f * k,
            endY = 555f * k
        )
        LogoBars.forEach { b ->
            val cy = (b[2] + b[3]) / 2f
            val h = (b[3] - b[2]) * progress
            val w = b[1] - b[0]
            drawRoundRect(
                brush = brush,
                topLeft = Offset(b[0] * k, (cy - h / 2f) * k),
                size = Size(w * k, h * k),
                cornerRadius = CornerRadius(w / 2f * k, w / 2f * k)
            )
        }
    }
}

/** Full-screen splash shown over the app for a moment, then fades out. */
@Composable
fun SplashOverlay(content: @Composable () -> Unit) {
    var show by remember { mutableStateOf(true) }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        grow.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        delay(350)
        show = false
    }
    Box(Modifier.fillMaxSize()) {
        content()
        AnimatedVisibility(visible = show, exit = fadeOut(tween(300))) {
            Box(Modifier.fillMaxSize().background(SplashBg), contentAlignment = Alignment.Center) {
                PulseLogo(Modifier.size(240.dp), grow.value)
            }
        }
    }
}
