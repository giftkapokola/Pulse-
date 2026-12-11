package com.giftkapokola.pulsemusic

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily

/** The built-in accent. The live accent is [PulsePink], which follows the wallpaper when "Match wallpaper colors" is on. */
val PulsePinkBase = Color(0xFFFF2D78)

/** The accent used across the app. Reads state, so screens redraw when it changes. */
val PulsePink: Color get() = AccentMode.accent

// The font is chosen in Me > Font (see Fonts.kt). Inter is the default.

private fun Typography.withFont(f: FontFamily) = copy(
    displayLarge = displayLarge.copy(fontFamily = f),
    displayMedium = displayMedium.copy(fontFamily = f),
    displaySmall = displaySmall.copy(fontFamily = f),
    headlineLarge = headlineLarge.copy(fontFamily = f),
    headlineMedium = headlineMedium.copy(fontFamily = f),
    headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f),
    titleMedium = titleMedium.copy(fontFamily = f),
    titleSmall = titleSmall.copy(fontFamily = f),
    bodyLarge = bodyLarge.copy(fontFamily = f),
    bodyMedium = bodyMedium.copy(fontFamily = f),
    bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f),
    labelMedium = labelMedium.copy(fontFamily = f),
    labelSmall = labelSmall.copy(fontFamily = f)
)

private fun pulseScheme(l: DarkLook) = darkColorScheme(
    primary = AccentMode.accent,
    onPrimary = Color.White,
    primaryContainer = AccentMode.container,
    onPrimaryContainer = AccentMode.onContainer,
    secondary = Color(0xFFB0B0B0),
    secondaryContainer = Color(0xFF222222),
    onSecondaryContainer = Color(0xFFBBBBBB),
    background = l.bg,
    onBackground = Color.White,
    surface = l.bg,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1E1E1E),
    onSurfaceVariant = Color(0xFF9A9A9A),
    surfaceContainerLowest = l.bg,
    surfaceContainerLow = l.card,
    surfaceContainer = l.container,
    surfaceContainerHigh = l.containerHigh,
    surfaceContainerHighest = l.cardAlt,
    outline = Color(0xFF555555)
)

@Composable
fun PulseTheme(content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val fontId = FontStore.current
    val typography = remember(fontId) { Typography().withFont(FontStore.family) }
    // Text size from Me > Font, on top of the phone's own font size setting
    val density = Density(base.density, base.fontScale * FontStore.scale)
    CompositionLocalProvider(LocalDensity provides density) {
        MaterialTheme(
            colorScheme = pulseScheme(ThemeMode.look),
            typography = typography
        ) {
            // Every Text that does not set its own font (Settings, About, dialogs...) uses the chosen font.
            ProvideTextStyle(TextStyle(fontFamily = FontStore.family)) { content() }
        }
    }
}

// ---- header looks (Style Center) -----------------------------------------------------------------------

/** source: 0 = built in, 1 = downloaded, 2 = made by the person. */
class HeaderStyle(val name: String, val colors: List<Color>, val source: Int = 0)

private val BuiltInStyles = listOf(
    HeaderStyle("Sunset", listOf(Color(0xFFD9631F), Color(0xFFC2306F), Color(0xFF7A2AA8), Color(0xFF2E1260))),
    HeaderStyle("Ocean", listOf(Color(0xFF16A6C9), Color(0xFF2F6BE0), Color(0xFF5A2FC0), Color(0xFF221060))),
    HeaderStyle("Forest", listOf(Color(0xFFB8C21A), Color(0xFF2FA862), Color(0xFF127A6A), Color(0xFF0B3A44))),
    HeaderStyle("Berry", listOf(Color(0xFFFF5C8A), Color(0xFFD1239E), Color(0xFF7A1FB8), Color(0xFF2E1065))),
    HeaderStyle("Midnight", listOf(Color(0xFF4A5568), Color(0xFF2D3748), Color(0xFF1A202C), Color(0xFF0B0E14)))
)

/** Built-in themes, then downloaded ones, then the person's own. */
val HeaderStyles: List<HeaderStyle> get() = BuiltInStyles + ThemeStore.online + ThemeStore.diy

/** Diagonal colour wash that fades to black at the bottom, as the header fade. */
fun headerBrushes(style: Int): Pair<Brush, Brush> {
    // All black / dark blue themes: one plain colour, no gradient, no fade
    ThemeMode.look.header?.let { c -> return SolidColor(c) to SolidColor(Color.Transparent) }
    val s = HeaderStyles[style.coerceIn(0, HeaderStyles.lastIndex)]
    return Brush.linearGradient(s.colors) to Brush.verticalGradient(
        0f to Color.Transparent, 0.32f to Color.Transparent, 1f to AppBg
    )
}

