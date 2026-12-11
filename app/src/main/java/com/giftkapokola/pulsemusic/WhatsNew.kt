package com.giftkapokola.pulsemusic

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * The release notes shown on Settings > About > What's New. They are the text of the newest GitHub release
 * (the same public repo the in-app updater downloads from), saved on the phone so the page also works offline.
 */
internal object ReleaseNotes {
    private const val API = "https://api.github.com/repos/giftkapokola/pulse/releases?per_page=1"
    private const val PREFS = "pulse_whats_new"

    /** (release name, notes text) saved from the last successful download, or null. */
    fun cached(ctx: Context): Pair<String, String>? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val body = p.getString("body", null) ?: return null
        return (p.getString("name", "") ?: "") to body
    }

    /** Downloads the newest release notes. Returns null when offline or the repo has no release yet. */
    suspend fun refresh(ctx: Context): Pair<String, String>? = withContext(Dispatchers.IO) {
        try {
            val c = URL(API).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "PulseMusic")
            if (c.responseCode != 200) return@withContext null
            val arr = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
            if (arr.length() == 0) return@withContext null
            val o = arr.getJSONObject(0)
            val name = o.optString("name").ifBlank { o.optString("tag_name") }
            val body = o.optString("body")
            if (body.isBlank()) return@withContext null
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("name", name).putString("body", body).apply()
            name to body
        } catch (t: Throwable) {
            null
        }
    }

    private fun String.clean() = replace("**", "").replace("__", "").replace("`", "")

    /** Turns the release text (simple Markdown: # headings, - bullets) into heading/body pairs for the page. */
    fun sections(body: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        var head = ""
        val sb = StringBuilder()
        fun flush() {
            val t = sb.toString().trim()
            if (head.isNotEmpty() || t.isNotEmpty()) out.add(head to t)
            sb.clear()
        }
        for (raw in body.replace("\r", "").lines()) {
            val line = raw.trim()
            if (line.startsWith("#")) {
                flush()
                head = line.trimStart('#').trim().clean()
            } else {
                val l = if (line.startsWith("- ") || line.startsWith("* ")) "• " + line.drop(2) else line
                sb.appendLine(l.clean())
            }
        }
        flush()
        return out
    }
}
