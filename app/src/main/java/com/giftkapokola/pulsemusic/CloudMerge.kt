package com.giftkapokola.pulsemusic

import org.json.JSONArray
import org.json.JSONObject

/**
 * Three-way merge of the Backup JSON. [base] is what this phone had after its last successful sync
 * (null on the first sync), so a removal can be told apart from something never seen.
 * Playlists in the result carry song keys only; phone ids are added back by [withLocalIds].
 * Display settings sync (see CloudSync); sound and equalizer settings are not synced: they stay per phone.
 */
object CloudMerge {

    fun merge(base: JSONObject?, local: JSONObject, remote: JSONObject?): JSONObject {
        val r = remote ?: JSONObject()
        val out = JSONObject().put("version", 1)
        for (name in listOf("fixes", "lyric_offsets"))
            out.put(name, map(base?.optJSONObject(name), local.optJSONObject(name), r.optJSONObject(name)))
        for (name in listOf("counts", "days"))
            out.put(name, totals(base?.optJSONObject(name), local.optJSONObject(name), r.optJSONObject(name)))
        // display settings: one value per key; only keys the person actually changed are present, so a fresh phone's defaults never overwrite the cloud
        out.put("settings", map(base?.optJSONObject("settings"), local.optJSONObject("settings"), r.optJSONObject("settings")))
        out.put("favs", JSONArray(list(strings(base, "favs"), strings(local, "favs"), strings(r, "favs"))))
        out.put("history", JSONArray(list(strings(base, "history"), strings(local, "history"), strings(r, "history")).take(60)))
        for (name in listOf("themes_diy", "rule_playlists"))
            out.put(name, named(base, local, r, name) { _, l, _ -> l })
        out.put("playlists", named(base, local, r, "playlists") { b, l, other ->
            val keys = list(b?.let { keysOf(it) } ?: emptyList(), keysOf(l), keysOf(other))
            JSONObject().put("name", l.getString("name")).put("keys", JSONArray(keys))
        })
        return out
    }

    /** Turns merged playlists back into the phone's format. -1 means "find this song by its key". */
    fun withLocalIds(merged: JSONObject, local: JSONObject): JSONObject {
        val copy = JSONObject(merged.toString())
        val mine = byName(local.optJSONArray("playlists"))
        val all = copy.optJSONArray("playlists") ?: return copy
        for (i in 0 until all.length()) {
            val p = all.getJSONObject(i)
            val old = mine[p.getString("name").lowercase()]
            val oldIds = old?.optJSONArray("ids")
            val oldKeys = old?.optJSONArray("keys")
            val idFor = HashMap<String, Long>()
            val ids = JSONArray()
            val keys = JSONArray()
            if (oldIds != null) for (j in 0 until oldIds.length()) {
                val k = oldKeys?.optString(j, "") ?: ""
                // entries with no key yet cannot sync, but must not be lost on this phone
                if (k.isEmpty()) { ids.put(oldIds.getLong(j)); keys.put("") } else idFor[k] = oldIds.getLong(j)
            }
            for (k in strings(p, "keys")) { ids.put(idFor[k] ?: -1L); keys.put(k) }
            p.put("ids", ids).put("keys", keys)
        }
        return copy
    }

    private fun strings(o: JSONObject?, name: String): List<String> {
        val a = o?.optJSONArray(name) ?: return emptyList()
        return (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() }
    }

    private fun keysOf(p: JSONObject) = strings(p, "keys")

    /** Keeps additions from both sides and applies removals from either. Local order comes first. */
    private fun list(base: List<String>, local: List<String>, remote: List<String>): List<String> {
        val removed = base.filter { it !in local || it !in remote }.toSet()
        return (local + remote).distinct().filter { it !in removed }
    }

    /** One value changed on one side or both. A removal loses to an edit; two edits: this phone wins. */
    private fun <T : Any> pick(b: T?, l: T?, r: T?): T? = when {
        same(l, b) -> r
        same(r, b) -> l
        else -> l ?: r
    }

    private fun map(b: JSONObject?, l: JSONObject?, r: JSONObject?): JSONObject {
        val out = JSONObject()
        for (k in names(l) + names(r)) pick(b?.opt(k), l?.opt(k), r?.opt(k))?.let { out.put(k, it) }
        return out
    }

    /** Counters: add what each side gained since the last sync. First sync takes the larger value. */
    private fun totals(b: JSONObject?, l: JSONObject?, r: JSONObject?): JSONObject {
        val out = JSONObject()
        for (k in names(l) + names(r)) {
            val lv = l?.optLong(k) ?: 0L
            val rv = r?.optLong(k) ?: 0L
            val bv = b?.optLong(k) ?: 0L
            val v = when {
                b == null -> maxOf(lv, rv)
                else -> lv + rv - bv
            }
            if (v > 0) out.put(k, v)
        }
        return out
    }

    private fun names(o: JSONObject?): Set<String> = o?.keys()?.asSequence()?.toSet() ?: emptySet()

    private fun byName(a: JSONArray?): Map<String, JSONObject> {
        val out = LinkedHashMap<String, JSONObject>()
        if (a != null) for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out[o.getString("name").lowercase()] = o
        }
        return out
    }

    private fun named(
        base: JSONObject?, local: JSONObject, remote: JSONObject, name: String,
        both: (JSONObject?, JSONObject, JSONObject) -> JSONObject
    ): JSONArray {
        val b = byName(base?.optJSONArray(name))
        val l = byName(local.optJSONArray(name))
        val r = byName(remote.optJSONArray(name))
        // compare and store playlists without phone ids
        fun clean(o: JSONObject?) = o?.let { JSONObject(it.toString()).apply { remove("ids") } }
        val out = JSONArray()
        for (k in l.keys + r.keys) {
            val bv = clean(b[k])
            val lv = clean(l[k])
            val rv = clean(r[k])
            val v = if (lv != null && rv != null) {
                if (name == "playlists") both(bv, lv, rv) else pick(bv, lv, rv)
            } else pick(bv, lv, rv)
            if (v != null) out.put(v)
        }
        return out
    }

    fun same(a: Any?, b: Any?): Boolean = canon(a) == canon(b)

    /** The database may reorder object keys, so compare in a fixed order. */
    private fun canon(v: Any?): String = when (v) {
        null -> "null"
        is JSONObject -> names(v).sorted().joinToString(",", "{", "}") { JSONObject.quote(it) + ":" + canon(v.opt(it)) }
        is JSONArray -> (0 until v.length()).joinToString(",", "[", "]") { canon(v.opt(it)) }
        is String -> JSONObject.quote(v)
        else -> v.toString()
    }
}
