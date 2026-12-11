package com.giftkapokola.pulsemusic

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.runBlocking
import java.util.Calendar

/** Settings for the quote features, kept on the phone. */
object QuoteSettings {
    private const val SP = "pulse_quotes"
    private fun sp(ctx: Context) = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)

    fun notifyEnabled(ctx: Context): Boolean = sp(ctx).getBoolean("notify", false)
    fun setNotify(ctx: Context, on: Boolean) { sp(ctx).edit().putBoolean("notify", on).apply() }
    fun hour(ctx: Context): Int = sp(ctx).getInt("hour", 8)
    fun minute(ctx: Context): Int = sp(ctx).getInt("minute", 0)
    fun setTime(ctx: Context, h: Int, m: Int) { sp(ctx).edit().putInt("hour", h).putInt("minute", m).apply() }
    fun showOnPlayer(ctx: Context): Boolean = sp(ctx).getBoolean("player", true)
    fun setShowOnPlayer(ctx: Context, on: Boolean) { sp(ctx).edit().putBoolean("player", on).apply() }
}

/** Daily quote notification: one alarm at the chosen time; each time it fires it sets the next one. */
object QuoteReminder {
    private const val CHANNEL = "daily_quote"
    private const val ACTION = "com.giftkapokola.pulsemusic.DAILY_QUOTE"

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 20, Intent(ctx, DailyQuoteReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun schedule(ctx: Context) {
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = pending(ctx)
            am.cancel(pi)
            if (!QuoteSettings.notifyEnabled(ctx)) return
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, QuoteSettings.hour(ctx))
            cal.set(Calendar.MINUTE, QuoteSettings.minute(ctx))
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            if (cal.timeInMillis <= System.currentTimeMillis() + 1000) cal.add(Calendar.DAY_OF_YEAR, 1)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        } catch (t: Throwable) {
        }
    }

    fun show(ctx: Context, q: DailyQuote) {
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        val channel = NotificationChannel(CHANNEL, ctx.getString(R.string.daily_quote_channel), NotificationManager.IMPORTANCE_DEFAULT)
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val open = PendingIntent.getActivity(
            ctx, 10, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = "\u201C" + q.text + "\u201D"
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle(ctx.getString(R.string.quote_of_the_day))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text + "\n\u2014 " + q.author))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(4001, n) } catch (e: SecurityException) { }
    }
}

class DailyQuoteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                if (QuoteSettings.notifyEnabled(app)) {
                    val q = runBlocking { fetchQuoteOfTheDay() }
                    if (q != null) QuoteReminder.show(app, q)
                }
            } catch (t: Throwable) {
            } finally {
                QuoteReminder.schedule(app)
                pending.finish()
            }
        }.start()
    }
}

/** Puts the alarm back after a restart or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        QuoteReminder.schedule(context.applicationContext)
        NewSongNotifier.schedule(context.applicationContext)
    }
}

/** Home-screen widget with the quote of the day. */
class QuoteWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        render(context)
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                val q = runBlocking { fetchQuoteOfTheDay() }
                if (q != null) {
                    app.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
                        .putString("text", q.text).putString("author", q.author).apply()
                    render(app)
                }
            } catch (t: Throwable) {
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        private const val SP = "pulse_quote_widget"

        fun render(ctx: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(ctx)
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, QuoteWidget::class.java))
                if (ids.isEmpty()) return
                val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
                val text = sp.getString("text", "") ?: ""
                val author = sp.getString("author", "") ?: ""
                val rv = RemoteViews(ctx.packageName, R.layout.widget_quote)
                rv.setTextViewText(R.id.widget_quote_text, if (text.isEmpty()) ctx.getString(R.string.quote_of_the_day) else "\u201C" + text + "\u201D")
                rv.setTextViewText(R.id.widget_quote_author, if (text.isEmpty()) ctx.getString(R.string.quote_loading) else "\u2014 " + author)
                val open = PendingIntent.getActivity(
                    ctx, 11, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                rv.setOnClickPendingIntent(R.id.widget_quote_root, open)
                mgr.updateAppWidget(ids, rv)
            } catch (t: Throwable) {
            }
        }
    }
}
