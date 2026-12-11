package com.giftkapokola.pulsemusic

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.KeyEvent
import android.widget.RemoteViews

/** Home-screen widget: song, artist, previous / play-pause / next. The service keeps it up to date. */
class PulseWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        render(context)
    }

    companion object {
        private const val SP = "pulse_widget"

        /** Called by the playback service whenever the song or the playing state changes. */
        fun save(ctx: Context, title: String, artist: String, playing: Boolean) {
            ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
                .putString("title", title).putString("artist", artist).putBoolean("playing", playing).apply()
            render(ctx)
            PulseTile.refresh()
        }

        fun render(ctx: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(ctx)
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, PulseWidget::class.java))
                if (ids.isEmpty()) return
                val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
                val title = sp.getString("title", "") ?: ""
                val artist = sp.getString("artist", "") ?: ""
                val playing = sp.getBoolean("playing", false)

                val rv = RemoteViews(ctx.packageName, WidgetStyles.layout(ctx))
                rv.setTextViewText(R.id.widget_title, title.ifEmpty { "Pulse Music" })
                rv.setTextViewText(R.id.widget_artist, if (title.isEmpty()) "Tap to open" else artist)
                rv.setImageViewResource(R.id.widget_play, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)

                val open = PendingIntent.getActivity(
                    ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                rv.setOnClickPendingIntent(R.id.widget_info, open)
                rv.setOnClickPendingIntent(R.id.widget_prev, key(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS, 1))
                rv.setOnClickPendingIntent(R.id.widget_play, key(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 2))
                rv.setOnClickPendingIntent(R.id.widget_next, key(ctx, KeyEvent.KEYCODE_MEDIA_NEXT, 3))
                mgr.updateAppWidget(ids, rv)
            } catch (t: Throwable) {
                // a widget problem must never affect playback
            }
        }

        /** A media-button press sent straight to the playback service. */
        private fun key(ctx: Context, code: Int, req: Int): PendingIntent {
            val i = Intent(Intent.ACTION_MEDIA_BUTTON).setClass(ctx, PlaybackService::class.java)
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, code))
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            return if (Build.VERSION.SDK_INT >= 26) PendingIntent.getForegroundService(ctx, req, i, flags)
            else PendingIntent.getService(ctx, req, i, flags)
        }
    }
}
