package com.giftkapokola.pulsemusic

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * "Match wallpaper colors" (Material You, Android 12 and newer).
 *
 * Only the accent follows the wallpaper: highlights, buttons, selected items and the Material containers.
 * Backgrounds and cards stay as chosen under Dark theme, so every look keeps working.
 * On Android 8 to 11, or with the switch off, the accent is the usual Pulse pink.
 */
object AccentMode {
    private val PINK_CONTAINER = Color(0xFF5A1033)
    private val PINK_ON_CONTAINER = Color(0xFFFFD9E4)

    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    var dynamic by mutableStateOf(false); private set
    var accent by mutableStateOf(PulsePinkBase); private set
    var container by mutableStateOf(PINK_CONTAINER); private set
    var onContainer by mutableStateOf(PINK_ON_CONTAINER); private set

    fun load(ctx: Context) {
        dynamic = supported && Prefs(ctx.applicationContext).dynamicColor
        refresh(ctx)
    }

    fun set(ctx: Context, on: Boolean) {
        Prefs(ctx.applicationContext).dynamicColor = on
        dynamic = on && supported
        refresh(ctx)
    }

    /** Reads the wallpaper colors again. Called on start, so a new wallpaper shows up when the app is opened. */
    fun refresh(ctx: Context) {
        if (dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try { applyWallpaper(ctx); return } catch (t: Throwable) { /* fall back to pink */ }
        }
        accent = PulsePinkBase
        container = PINK_CONTAINER
        onContainer = PINK_ON_CONTAINER
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun applyWallpaper(ctx: Context) {
        val d = dynamicDarkColorScheme(ctx)
        val l = dynamicLightColorScheme(ctx)
        // The dark scheme's primary is a pale tint and the light scheme's is deep. Pulse draws the accent as text on
        // dark pages and as a fill behind white icons, so use the middle of the two, and darken it if it is still bright.
        var c = lerp(d.primary, l.primary, 0.5f)
        if (c.luminance() > 0.33f) c = lerp(c, Color.Black, 0.25f)
        accent = c
        container = d.primaryContainer
        onContainer = d.onPrimaryContainer
    }
}
