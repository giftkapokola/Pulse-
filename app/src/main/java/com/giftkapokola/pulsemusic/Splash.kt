package com.giftkapokola.pulsemusic

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Ember = Color(0xFFFF6A4D)
private val Magenta = Color(0xFFD81E7C)
private val SplashBg = Color(0xFF0B0B10)

/**
 * The Pulse logo: a gradient tile with a "P" whose bowl is two sound-wave arcs.
 * [progress] 0..1 draws it in: the stem grows from its centre, then the arcs sweep out.
 */
@Composable
fun PulseLogo(modifier: Modifier = Modifier, progress: Float = 1f) {
    Canvas(modifier) {
        val k = size.minDimension / 200f
        drawRoundRect(
            brush = Brush.linearGradient(listOf(Ember, Magenta), start = Offset.Zero, end = Offset(size.width, size.height)),
            cornerRadius = CornerRadius(46f * k, 46f * k)
        )
        val sw = 14f * k
        val stemP = (progress / 0.5f).coerceIn(0f, 1f)
        val arcP = ((progress - 0.4f) / 0.6f).coerceIn(0f, 1f)
        val x = 84f * k
        drawLine(
            Color.White,
            Offset(x, (101f - 55f * stemP) * k),
            Offset(x, (101f + 55f * stemP) * k),
            strokeWidth = sw, cap = StrokeCap.Round
        )
        // (radius, alpha) of the two arcs, both centred at (84, 84)
        listOf(38f to 0.55f, 20f to 1f).forEach { (r, a) ->
            drawArc(
                color = Color.White.copy(alpha = a),
                startAngle = -90f, sweepAngle = 180f * arcP, useCenter = false,
                topLeft = Offset((84f - r) * k, (84f - r) * k),
                size = Size(2f * r * k, 2f * r * k),
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
        }
    }
}

/** Full-screen splash shown over the app for a moment, then fades out. */
@Composable
fun SplashOverlay(content: @Composable () -> Unit) {
    var show by remember { mutableStateOf(true) }
    val grow = remember { Animatable(0f) }
    val ripple = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { ripple.animateTo(1f, tween(1100, easing = LinearOutSlowInEasing)) }
        grow.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        delay(450)
        show = false
    }
    Box(Modifier.fillMaxSize()) {
        content()
        AnimatedVisibility(visible = show, exit = fadeOut(tween(300))) {
            Box(Modifier.fillMaxSize().background(SplashBg), contentAlignment = Alignment.Center) {
                // pulse rings spreading out from behind the logo
                Canvas(Modifier.fillMaxSize()) {
                    for (i in 0..2) {
                        val p = (ripple.value - i * 0.15f).coerceIn(0f, 1f)
                        if (p > 0f) {
                            drawCircle(
                                color = Ember.copy(alpha = (1f - p) * 0.35f),
                                radius = 70.dp.toPx() + p * size.maxDimension * 0.45f,
                                center = center,
                                style = Stroke(2.dp.toPx())
                            )
                        }
                    }
                }
                PulseLogo(Modifier.size(132.dp), grow.value)
            }
        }
    }
}
