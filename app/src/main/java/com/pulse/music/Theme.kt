package com.pulse.music

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val PulsePink = Color(0xFFFF2D78)

private val PulseScheme = darkColorScheme(
    primary = PulsePink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF5A1033),
    onPrimaryContainer = Color(0xFFFFD9E4),
    secondary = Color(0xFFB0B0B0),
    secondaryContainer = Color(0xFF222222),
    onSecondaryContainer = Color(0xFFBBBBBB),
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1E1E1E),
    onSurfaceVariant = Color(0xFF9A9A9A),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF121212),
    surfaceContainer = Color(0xFF1A1A1A),
    surfaceContainerHigh = Color(0xFF222222),
    surfaceContainerHighest = Color(0xFF2A2A2A),
    outline = Color(0xFF555555)
)

@Composable
fun PulseTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = PulseScheme, content = content)
}
