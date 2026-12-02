package com.pulse.music

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

val PulsePink = Color(0xFFFF2D78)

/** Inter: the closest free font to the one ChatGPT uses (Sohne is a paid font and cannot be bundled). */
val AppFont = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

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
    MaterialTheme(
        colorScheme = PulseScheme,
        typography = Typography().withFont(AppFont),
        content = content
    )
}

// ---- header looks (Style Center) -----------------------------------------------------------------------

/** source: 0 = built in, 1 = downloaded, 2 = made by the person. */
class HeaderStyle(val name: String, val colors: List<Color>, val source: Int = 0)

private val BuiltInStyles = listOf(
    HeaderStyle("Sunset", listOf(Color(0xFFE8731A), Color(0xFFE5235A), Color(0xFFA020C0), Color(0xFF3A1478))),
    HeaderStyle("Ocean", listOf(Color(0xFF16A6C9), Color(0xFF2F6BE0), Color(0xFF5A2FC0), Color(0xFF221060))),
    HeaderStyle("Forest", listOf(Color(0xFFB8C21A), Color(0xFF2FA862), Color(0xFF127A6A), Color(0xFF0B3A44))),
    HeaderStyle("Berry", listOf(Color(0xFFFF5C8A), Color(0xFFD1239E), Color(0xFF7A1FB8), Color(0xFF2E1065))),
    HeaderStyle("Midnight", listOf(Color(0xFF4A5568), Color(0xFF2D3748), Color(0xFF1A202C), Color(0xFF0B0E14)))
)

/** Built-in themes, then downloaded ones, then the person's own. */
val HeaderStyles: List<HeaderStyle> get() = BuiltInStyles + ThemeStore.online + ThemeStore.diy

/** Diagonal colour wash that fades to black at the bottom, like the Muso header. */
fun headerBrushes(style: Int): Pair<Brush, Brush> {
    val s = HeaderStyles[style.coerceIn(0, HeaderStyles.lastIndex)]
    return Brush.linearGradient(s.colors) to Brush.verticalGradient(
        0f to Color.Transparent, 0.45f to Color.Transparent, 1f to Color.Black
    )
}

