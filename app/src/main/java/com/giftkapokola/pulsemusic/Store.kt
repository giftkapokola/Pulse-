package com.giftkapokola.pulsemusic

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Playlists, kept on the phone. */
class PlaylistStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("pulse_playlists", Context.MODE_PRIVATE)

    fun load(): List<Playlist> {
        val raw = sp.getString("all", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<Playlist>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val ids = o.getJSONArray("ids")
                val list = ArrayList<Long>()
                for (j in 0 until ids.length()) list.add(ids.getLong(j))
                val ka = o.optJSONArray("keys")
                val keys = ArrayList<String>()
                for (j in 0 until list.size) keys.add(ka?.optString(j, "") ?: "")
                out.add(Playlist(o.getString("name"), list, keys))
            }
            out
        } catch (t: Throwable) {
            emptyList()
        }
    }

    fun save(all: List<Playlist>) {
        val arr = JSONArray()
        for (p in all) {
            val o = JSONObject()
            o.put("name", p.name)
            val ids = JSONArray()
            for (id in p.ids) ids.put(id)
            o.put("ids", ids)
            val keys = JSONArray()
            for (i in p.ids.indices) keys.put(p.keys.getOrElse(i) { "" })
            o.put("keys", keys)
            arr.put(o)
        }
        sp.edit().putString("all", arr.toString()).apply()
    }
}

/** Small settings and stats kept on the phone: header look and total playing time. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("pulse_prefs", Context.MODE_PRIVATE)
    var style: Int
        get() = sp.getInt("style", 0)
        set(v) { sp.edit().putInt("style", v).apply() }
    var sortBy: Int
        get() = sp.getInt("sort_by", 0)
        set(v) { sp.edit().putInt("sort_by", v).apply() }
    var sortAsc: Boolean
        get() = sp.getBoolean("sort_asc", true)
        set(v) { sp.edit().putBoolean("sort_asc", v).apply() }
    var language: String
        get() = sp.getString("language", "") ?: ""
        set(v) { sp.edit().putString("language", v).apply() }
    var dynamicColor: Boolean
        get() = sp.getBoolean("dynamic_color", false)
        set(v) { sp.edit().putBoolean("dynamic_color", v).apply() }
    var hideNav: Boolean
        get() = sp.getBoolean("hide_nav", false)
        set(v) { sp.edit().putBoolean("hide_nav", v).apply() }
    var playerAutoHide: Boolean
        get() = sp.getBoolean("player_auto_hide", false)
        set(v) { sp.edit().putBoolean("player_auto_hide", v).apply() }
    var openNowPlaying: Boolean
        get() = sp.getBoolean("open_now_playing", false)
        set(v) { sp.edit().putBoolean("open_now_playing", v).apply() }
    var eqCustom: String
        get() = sp.getString("eq_custom", "[]") ?: "[]"
        set(v) { sp.edit().putString("eq_custom", v).apply() }
    var proEqCustom: String
        get() = sp.getString("pro_eq_custom", "[]") ?: "[]"
        set(v) { sp.edit().putString("pro_eq_custom", v).apply() }
    var styleName: String
        get() = sp.getString("style_name", "") ?: ""
        set(v) { sp.edit().putString("style_name", v).apply() }
    var coverHeader: Boolean
        get() = sp.getBoolean("cover_header", false)
        set(v) { sp.edit().putBoolean("cover_header", v).apply() }
    var lyricsScale: Float
        get() = sp.getFloat("lyrics_scale", 1f)
        set(v) { sp.edit().putFloat("lyrics_scale", v).apply() }
    var themeId: String
        get() = sp.getString("theme_id", "amoled") ?: "amoled"
        set(v) { sp.edit().putString("theme_id", v).apply() }
    var fontId: String
        get() = sp.getString("font_id", "inter") ?: "inter"
        set(v) { sp.edit().putString("font_id", v).apply() }
    var textScale: Float
        get() = sp.getFloat("text_scale", 1f)
        set(v) { sp.edit().putFloat("text_scale", v).apply() }
    var playerStyle: String
        get() = sp.getString("player_style", "cover") ?: "cover"
        set(v) { sp.edit().putString("player_style", v).apply() }
    var waveform: Boolean
        get() = sp.getBoolean("waveform", false)
        set(v) { sp.edit().putBoolean("waveform", v).apply() }
    var widgetStyle: Int
        get() = sp.getInt("widget_style", 0)
        set(v) { sp.edit().putInt("widget_style", v).apply() }
    var playedMs: Long
        get() = sp.getLong("played_ms", 0L)
        set(v) { sp.edit().putLong("played_ms", v).apply() }
}

/** Favorite songs (by stable key) and the recently played history, kept on the phone. */
class FavStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("pulse_favs", Context.MODE_PRIVATE)

    fun loadFavs(): Set<String> = try {
        val a = JSONArray(sp.getString("favs", "[]") ?: "[]")
        (0 until a.length()).map { a.getString(it) }.toSet()
    } catch (t: Throwable) { emptySet() }

    fun saveFavs(s: Set<String>) { sp.edit().putString("favs", JSONArray(s.toList()).toString()).apply() }

    /** Newest first. */
    fun loadHistory(): List<String> = try {
        val a = JSONArray(sp.getString("history", "[]") ?: "[]")
        (0 until a.length()).map { a.getString(it) }
    } catch (t: Throwable) { emptyList() }

    fun loadDays(): Map<String, Long> = try {
        val o = JSONObject(sp.getString("days", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getLong(it) }
    } catch (t: Throwable) { emptyMap() }

    fun saveDays(m: Map<String, Long>) {
        // keep about a year
        val keep = m.entries.sortedByDescending { it.key }.take(400).associate { it.key to it.value }
        sp.edit().putString("days", JSONObject(keep as Map<*, *>).toString()).apply()
    }

    fun saveHistory(l: List<String>) { sp.edit().putString("history", JSONArray(l).toString()).apply() }
}

/** One-file backup of everything personal: playlists, song fixes, play counts, favorites, history. */
object Backup {
    private fun prefsJson(ctx: Context, name: String, key: String): String? =
        ctx.getSharedPreferences(name, Context.MODE_PRIVATE).getString(key, null)

    fun export(ctx: Context): String {
        val o = JSONObject()
        o.put("version", 1)
        prefsJson(ctx, "pulse_playlists", "all")?.let { o.put("playlists", JSONArray(it)) }
        prefsJson(ctx, "pulse_song_fixes", "all")?.let { o.put("fixes", JSONObject(it)) }
        prefsJson(ctx, "pulse_play_counts", "all")?.let { o.put("counts", JSONObject(it)) }
        prefsJson(ctx, "pulse_favs", "favs")?.let { o.put("favs", JSONArray(it)) }
        prefsJson(ctx, "pulse_favs", "history")?.let { o.put("history", JSONArray(it)) }
        prefsJson(ctx, "pulse_themes", "diy")?.let { o.put("themes_diy", JSONArray(it)) }
        prefsJson(ctx, "pulse_favs", "days")?.let { o.put("days", JSONObject(it)) }
        prefsJson(ctx, "pulse_lyrics_prefs", "offsets")?.let { o.put("lyric_offsets", JSONObject(it)) }
        prefsJson(ctx, "pulse_rule_playlists", "all")?.let { o.put("rule_playlists", JSONArray(it)) }
        return o.toString()
    }

    /** Replaces the saved data with the backup. Returns false if the text is not a Pulse backup. */
    fun import(ctx: Context, text: String): Boolean {
        val o = try { JSONObject(text) } catch (t: Throwable) { return false }
        if (!o.has("version")) return false
        fun put(name: String, key: String, v: Any?) {
            if (v != null) ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().putString(key, v.toString()).apply()
        }
        put("pulse_playlists", "all", o.optJSONArray("playlists"))
        put("pulse_song_fixes", "all", o.optJSONObject("fixes"))
        put("pulse_play_counts", "all", o.optJSONObject("counts"))
        put("pulse_favs", "favs", o.optJSONArray("favs"))
        put("pulse_favs", "history", o.optJSONArray("history"))
        put("pulse_favs", "days", o.optJSONObject("days"))
        put("pulse_themes", "diy", o.optJSONArray("themes_diy"))
        put("pulse_lyrics_prefs", "offsets", o.optJSONObject("lyric_offsets"))
        put("pulse_rule_playlists", "all", o.optJSONArray("rule_playlists"))
        return true
    }
}
