package com.giftkapokola.pulsemusic

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/** Long-press the app icon: Shuffle all, Shuffle favorites, Resume. MainActivity hands the action to the PlayerVM. */
object AppShortcuts {
    const val SHUFFLE_ALL = "com.giftkapokola.pulsemusic.action.SHUFFLE_ALL"
    const val SHUFFLE_FAVORITES = "com.giftkapokola.pulsemusic.action.SHUFFLE_FAVORITES"
    const val RESUME = "com.giftkapokola.pulsemusic.action.RESUME"
    val ACTIONS = setOf(SHUFFLE_ALL, SHUFFLE_FAVORITES, RESUME)

    private fun item(ctx: Context, id: String, action: String, label: String, longLabel: String, icon: Int) =
        ShortcutInfoCompat.Builder(ctx, id)
            .setShortLabel(label)
            .setLongLabel(longLabel)
            .setIcon(IconCompat.createWithResource(ctx, icon))
            .setIntent(Intent(ctx, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
            .build()

    /** Publishes the shortcuts. Call on start and after the app icon is switched (shortcuts follow the enabled icon). */
    fun publish(ctx: Context) {
        try {
            val app = ctx.applicationContext
            ShortcutManagerCompat.setDynamicShortcuts(
                app,
                listOf(
                    item(app, "shuffle_all", SHUFFLE_ALL, "Shuffle all", "Shuffle all songs", R.drawable.ic_sc_shuffle),
                    item(app, "shuffle_favorites", SHUFFLE_FAVORITES, "Favorites", "Shuffle favorites", R.drawable.ic_sc_heart),
                    item(app, "resume", RESUME, "Resume", "Resume playing", R.drawable.ic_sc_play)
                )
            )
        } catch (t: Throwable) {
            // shortcuts are a convenience and must never affect the app
        }
    }
}
