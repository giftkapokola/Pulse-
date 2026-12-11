package com.giftkapokola.pulsemusic

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloadable themes and the ones people make themselves.
 *
 * Online themes come from one JSON file: {"themes":[{"name":"Ruby Glow","colors":["#EE2B2B","#D43211"]}]}
 * Put that file in your GitHub repo and change THEMES_URL below to its "raw" address. Downloaded themes are kept on the phone.
 */
object ThemeStore {
    // CHANGE THIS: your GitHub user name, repo and branch.
    const val THEMES_URL = "https://raw.githubusercontent.com/YOUR_GITHUB_USERNAME/Pulse-/main/themes.json"

    var online by mutableStateOf<List<HeaderStyle>>(emptyList()); private set
    var diy by mutableStateOf<List<HeaderStyle>>(emptyList()); private set

    private fun sp(ctx: Context) = ctx.getSharedPreferences("pulse_themes", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        online = parse(sp(ctx).getString("online", "") ?: "", 1)
        diy = parse(sp(ctx).getString("diy", "") ?: "", 2)
    }

    /** Accepts either {"themes":[...]} or a bare [...] list. Bad entries are skipped. */
    fun parse(text: String, source: Int): List<HeaderStyle> {
        if (text.isBlank()) return emptyList()
        return try {
            val arr = if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text).getJSONArray("themes")
            val out = ArrayList<HeaderStyle>()
            for (i in 0 until arr.length()) {
                try {
                    val o = arr.getJSONObject(i)
                    val name = o.getString("name").trim()
                    val ca = o.getJSONArray("colors")
                    val cols = (0 until ca.length()).map { Color(android.graphics.Color.parseColor(ca.getString(it))) }
                    if (name.isNotEmpty() && cols.size >= 2) out.add(HeaderStyle(name, cols.take(5), source))
                } catch (t: Throwable) { /* skip this one */ }
            }
            out
        } catch (t: Throwable) { emptyList() }
    }

    /** Downloads the theme list (call off the main thread). Returns how many themes came back, or null if it failed. */
    fun download(ctx: Context): Int? = try {
        val c = URL(THEMES_URL).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10000
            c.readTimeout = 15000
            if (c.responseCode != 200) null else {
                val text = c.inputStream.bufferedReader().use { it.readText() }
                val list = parse(text, 1)
                if (list.isEmpty()) null else {
                    sp(ctx).edit().putString("online", text).apply()
                    list.size
                }
            }
        } finally { c.disconnect() }
    } catch (t: Throwable) { null }

    private fun toJson(list: List<HeaderStyle>): String {
        val arr = JSONArray()
        for (t in list) {
            val o = JSONObject().put("name", t.name)
            o.put("colors", JSONArray(t.colors.map { String.format("#%06X", t.colorsRgb(it)) }))
            arr.put(o)
        }
        return arr.toString()
    }

    private fun HeaderStyle.colorsRgb(c: Color) = c.toArgb() and 0xFFFFFF

    /** False if the name is empty or already used by any theme. */
    fun addDiy(ctx: Context, name: String, colors: List<Color>): Boolean {
        val n = name.trim()
        if (n.isEmpty() || colors.size < 2 || HeaderStyles.any { it.name.equals(n, ignoreCase = true) }) return false
        diy = diy + HeaderStyle(n, colors, 2)
        sp(ctx).edit().putString("diy", toJson(diy)).apply()
        return true
    }

    fun deleteDiy(ctx: Context, name: String) {
        diy = diy.filter { it.name != name }
        sp(ctx).edit().putString("diy", toJson(diy)).apply()
    }
}
