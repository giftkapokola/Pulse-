package com.pulse.music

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
    var hideNav: Boolean
        get() = sp.getBoolean("hide_nav", false)
        set(v) { sp.edit().putBoolean("hide_nav", v).apply() }
    var eqCustom: String
        get() = sp.getString("eq_custom", "[]") ?: "[]"
        set(v) { sp.edit().putString("eq_custom", v).apply() }
    var playedMs: Long
        get() = sp.getLong("played_ms", 0L)
        set(v) { sp.edit().putLong("played_ms", v).apply() }
}
