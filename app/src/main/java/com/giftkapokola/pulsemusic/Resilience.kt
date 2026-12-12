package com.giftkapokola.pulsemusic

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.RequiresApi
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Tells small, low-memory phones apart so Pulse can keep its background work light there. */
object DeviceTier {
    /** True for phones with little memory ("Go" phones and similar). This is a guess based on the app's memory limit. */
    fun isLowMemory(ctx: Context): Boolean = try {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        am.isLowRamDevice || am.memoryClass <= 128
    } catch (t: Throwable) {
        false
    }

    /** How many things may run at the same time: [normal] on a regular phone, at most 2 on a low-memory phone. */
    fun workers(ctx: Context, normal: Int): Int = if (isLowMemory(ctx)) minOf(2, normal) else normal
}

/** Helpers for the "Keep Pulse running" page: battery restrictions are the most common reason music stops. */
object KeepAlive {
    /** True when the phone's battery manager is told not to restrict Pulse. */
    fun isUnrestricted(ctx: Context): Boolean = try {
        (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName)
    } catch (t: Throwable) {
        false
    }

    /** Opens the phone's battery optimization list, where Pulse can be set to "Don't optimize". */
    fun openBatterySettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (t: Throwable) {
            openAppDetails(ctx)
        }
    }

    /** Opens Pulse's own page in the phone settings (permissions, battery and autostart are usually in there). */
    fun openAppDetails(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (t: Throwable) {
            // nothing else to try
        }
    }
}

/**
 * A short list of the times Android closed Pulse and why (Android 11 and newer).
 * It is only kept on the phone and shown on the "Keep Pulse running" page, so a stop can be explained instead of guessed.
 */
object ExitLog {
    private const val SP = "pulse_exit_log"
    private const val MAX = 8

    class Entry(val time: Long, val text: String)

    /** Reads what Android knows about earlier closes of Pulse and remembers the ones that were not the person's own doing. */
    fun record(ctx: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        try { read(ctx.applicationContext) } catch (t: Throwable) { /* only a diagnostic */ }
    }

    @RequiresApi(30)
    private fun read(ctx: Context) {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        val saved = try { JSONArray(sp.getString("list", "[]") ?: "[]") } catch (t: Throwable) { JSONArray() }
        val seen = HashSet<Long>()
        for (i in 0 until saved.length()) seen.add(saved.getJSONObject(i).optLong("t"))
        var changed = false
        for (info in am.getHistoricalProcessExitReasons(ctx.packageName, 0, MAX)) {
            val label = label(info.reason) ?: continue
            if (info.timestamp in seen) continue
            val o = JSONObject().put("t", info.timestamp).put("x", label)
            val d = info.description
            if (!d.isNullOrBlank()) o.put("d", d.take(60))
            saved.put(o)
            seen.add(info.timestamp)
            changed = true
        }
        if (!changed) return
        // newest last; keep only the latest few
        val all = ArrayList<JSONObject>()
        for (i in 0 until saved.length()) all.add(saved.getJSONObject(i))
        all.sortBy { it.optLong("t") }
        val out = JSONArray()
        for (o in all.takeLast(MAX)) out.put(o)
        sp.edit().putString("list", out.toString()).apply()
    }

    private fun label(reason: Int): String? = when (reason) {
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Android closed Pulse because the phone ran low on memory"
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "Pulse crashed"
        ApplicationExitInfo.REASON_ANR -> "Pulse stopped responding"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Android closed Pulse for using too many resources"
        ApplicationExitInfo.REASON_FREEZER -> "Android froze Pulse to save battery"
        ApplicationExitInfo.REASON_SIGNALED -> "The phone force-stopped Pulse (often a battery manager)"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "Pulse was closed because a part of the system it needs stopped"
        ApplicationExitInfo.REASON_OTHER -> "The phone closed Pulse (no reason given)"
        else -> null // closed by you, restarted by an update, or a normal exit
    }

    /** The saved closes, newest first. */
    fun entries(ctx: Context): List<Entry> {
        val sp = ctx.applicationContext.getSharedPreferences(SP, Context.MODE_PRIVATE)
        val arr = try { JSONArray(sp.getString("list", "[]") ?: "[]") } catch (t: Throwable) { return emptyList() }
        val fmt = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault())
        val out = ArrayList<Entry>()
        for (i in arr.length() - 1 downTo 0) {
            val o = arr.getJSONObject(i)
            out.add(Entry(o.optLong("t"), fmt.format(Date(o.optLong("t"))) + "  ·  " + o.optString("x")))
        }
        return out
    }
}
