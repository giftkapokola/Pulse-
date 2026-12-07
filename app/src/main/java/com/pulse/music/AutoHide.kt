package com.pulse.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** How long the mini player stays open with no touch before it shrinks to the disc. */
private const val HIDE_AFTER_MS = 4000L

/**
 * The mini player with an optional auto-hide. When the setting is off it is the normal [MiniPlayer].
 * When it is on, the bar shrinks to a small spinning disc after [HIDE_AFTER_MS]; tap the disc to bring the bar back,
 * swipe it up for the next song, swipe it down for the previous song.
 */
@Composable
fun AutoHideMiniPlayer(vm: PlayerVM, onOpen: () -> Unit, onQueue: () -> Unit) {
    if (!vm.miniAutoHide) {
        MiniPlayer(vm, onOpen, onQueue)
        return
    }
    var collapsed by remember { mutableStateOf(false) }
    var touches by remember { mutableIntStateOf(0) }

    // every touch on the open bar restarts the countdown
    LaunchedEffect(collapsed, touches) {
        if (!collapsed) {
            delay(HIDE_AFTER_MS)
            collapsed = true
        }
    }

    AnimatedContent(
        targetState = collapsed,
        transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.85f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.85f)) },
        label = "miniHide"
    ) { hidden ->
        if (hidden) {
            HiddenDisc(vm, onExpand = { collapsed = false; touches++ })
        } else {
            Box(
                Modifier.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            touches++
                        }
                    }
                }
            ) { MiniPlayer(vm, onOpen, onQueue) }
        }
    }
}

@Composable
private fun HiddenDisc(vm: PlayerVM, onExpand: () -> Unit) {
    val item = vm.current ?: return
    val haptic = LocalHapticFeedback.current
    val threshold = with(LocalDensity.current) { 40.dp.toPx() }
    val spin = rememberInfiniteTransition(label = "hiddenDisc")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart), label = "a")

    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.CenterEnd) {
        Box(
            Modifier.size(52.dp)
                .rotate(if (vm.isPlaying) angle else 0f)
                .clip(CircleShape).background(Color(0xFF111111))
                .clickable(onClick = onExpand)
                .pointerInput(Unit) {
                    var drag = 0f
                    detectVerticalDragGestures(
                        onDragStart = { drag = 0f },
                        onVerticalDrag = { change, amount -> change.consume(); drag += amount },
                        onDragEnd = {
                            if (drag <= -threshold) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.next() }       // swipe up = next
                            else if (drag >= threshold) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.previous() } // swipe down = previous
                            drag = 0f
                        },
                        onDragCancel = { drag = 0f }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Art(item.mediaMetadata.artworkUri, Modifier.size(38.dp), 19.dp)
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color.Black))
        }
    }
}
