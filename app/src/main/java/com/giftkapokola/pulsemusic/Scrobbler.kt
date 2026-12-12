package com.giftkapokola.pulsemusic

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Sends your plays to ListenBrainz and/or Last.fm ("scrobbling").
 *
 * - Nothing is sent until you connect a service on the Scrobbling page.
 * - A play is sent after Pulse counts it (30 seconds, or half of a short song). Songs under 30 seconds are never sent.
 * - Plays are kept in a queue on the phone, so nothing is lost when you are offline. They are sent on the next play
 *   and when the app opens.
 * - Pulse stores only a ListenBrainz token or a Last.fm session key. A Last.fm password is used once to sign in and never saved.
 */
object Scrobbler {
    // Last.fm needs an API key, and Last.fm now requires an active Last.fm Pro subscription to create and use API keys.
    // Until you have one, leave these empty: Last.fm stays switched off and ListenBrainz works on its own.
    // Paste the key and the shared secret here to turn Last.fm on. ListenBrainz does not need either.
    const val LASTFM_API_KEY = ""
    const val LASTFM_API_SECRET = ""
    val lastfmAvailable: Boolean get() = LASTFM_API_KEY.isNotEmpty() && LASTFM_API_SECRET.isNotEmpty()

    private const val LB = "lb"
    private const val FM = "fm"
    private const val MAX_QUEUE = 1000
    private const val UA = "PulseMusic/1.0"

    // what the Scrobbling page shows
    var lbUser by mutableStateOf("")
        private set
    var lfmUser by mutableStateOf("")
        private set
    var pending by mutableIntStateOf(0)
        private set
    var notice by mutableStateOf("")
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("pulse_scrobble", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        val p = sp(ctx)
        // the name can be empty, so a connected account always shows something
        lbUser = if ((p.getString("lb_token", "") ?: "").isNotEmpty()) (p.getString("lb_user", "") ?: "").ifEmpty { "your account" } else ""
        lfmUser = if ((p.getString("fm_sk", "") ?: "").isNotEmpty()) (p.getString("fm_user", "") ?: "").ifEmpty { "your account" } else ""
        pending = readQueue(p).length()
    }

    private fun connected(p: android.content.SharedPreferences, svc: String): Boolean = when (svc) {
        LB -> (p.getString("lb_token", "") ?: "").isNotEmpty()
        else -> lastfmAvailable && (p.getString("fm_sk", "") ?: "").isNotEmpty()
    }

    // ---- called by the player ----------------------------------------------------------------------

    /** A play was counted. Adds it to the queue (for each connected service) and tries to send. */
    fun onPlay(ctx: Context, song: Song) {
        val app = ctx.applicationContext
        val p = sp(app)
        if (!connected(p, LB) && !connected(p, FM)) return
        if (song.durationMs < 30_000L) return
        if (song.title.isBlank() || song.artist.isBlank() || song.artist.contains("<unknown>", ignoreCase = true)) return
        // the play started about 30 seconds (or half a short song) before it was counted
        val startedAt = System.currentTimeMillis() / 1000 - minOf(30L, song.durationMs / 2000L)
        scope.launch {
            mutex.withLock {
                val need = JSONArray()
                if (connected(p, LB)) need.put(LB)
                if (connected(p, FM)) need.put(FM)
                val e = JSONObject()
                    .put("a", song.artist).put("t", song.title)
                    .put("al", if (song.album.contains("<unknown>", ignoreCase = true)) "" else song.album)
                    .put("d", song.durationMs).put("ts", startedAt).put("need", need)
                val q = readQueue(p)
                q.put(e)
                writeQueue(p, trim(q))
                sendAll(app)
            }
        }
    }

    /** Tries to send what is waiting (when the app opens, or from the page's Send now button). */
    fun flush(ctx: Context) {
        val app = ctx.applicationContext
        val p = sp(app)
        if (!connected(p, LB) && !connected(p, FM)) return
        scope.launch { mutex.withLock { sendAll(app) } }
    }

    // ---- connecting --------------------------------------------------------------------------------

    /** Checks a ListenBrainz user token and saves it. Returns null when it worked, or a message for the person. */
    suspend fun connectListenBrainz(ctx: Context, token: String): String? = withContext(Dispatchers.IO) {
        val t = token.trim()
        if (t.isEmpty()) return@withContext "Paste your ListenBrainz user token first."
        try {
            val (code, body) = http(
                "https://api.listenbrainz.org/1/validate-token", "GET",
                mapOf("Authorization" to "Token $t"), null, null
            )
            if (code != 200) return@withContext "Could not check the token (error $code). Try again later."
            val o = JSONObject(body)
            if (!o.optBoolean("valid", false)) return@withContext "ListenBrainz says this token is not valid."
            sp(ctx).edit().putString("lb_token", t).putString("lb_user", o.optString("user_name", "")).apply()
            load(ctx)
            notice = ""
            flush(ctx)
            null
        } catch (e: Throwable) {
            "Could not reach ListenBrainz. Check your internet connection."
        }
    }

    /** Signs in to Last.fm. The password is sent once and not saved. Returns null on success, or a message. */
    suspend fun connectLastFm(ctx: Context, user: String, password: String): String? = withContext(Dispatchers.IO) {
        if (!lastfmAvailable) return@withContext "Last.fm is not set up in this version of Pulse."
        if (user.isBlank() || password.isEmpty()) return@withContext "Enter your Last.fm username and password."
        try {
            val params = linkedMapOf(
                "method" to "auth.getMobileSession",
                "username" to user.trim(),
                "password" to password,
                "api_key" to LASTFM_API_KEY
            )
            val (code, body) = lastfmCall(params)
            val o = try { JSONObject(body) } catch (e: Throwable) { null }
            if (o == null) return@withContext "Could not reach Last.fm (error $code)."
            if (o.has("error")) return@withContext o.optString("message", "Last.fm refused the sign in.")
            val s = o.optJSONObject("session") ?: return@withContext "Last.fm sent an unexpected answer."
            sp(ctx).edit().putString("fm_sk", s.optString("key")).putString("fm_user", s.optString("name", user.trim())).apply()
            load(ctx)
            notice = ""
            flush(ctx)
            null
        } catch (e: Throwable) {
            "Could not reach Last.fm. Check your internet connection."
        }
    }

    fun disconnectListenBrainz(ctx: Context) {
        sp(ctx).edit().remove("lb_token").remove("lb_user").apply()
        scope.launch { mutex.withLock { dropService(ctx.applicationContext, LB) } }
        load(ctx)
    }

    fun disconnectLastFm(ctx: Context) {
        sp(ctx).edit().remove("fm_sk").remove("fm_user").apply()
        scope.launch { mutex.withLock { dropService(ctx.applicationContext, FM) } }
        load(ctx)
    }

    // ---- queue -------------------------------------------------------------------------------------

    private fun readQueue(p: android.content.SharedPreferences): JSONArray =
        try { JSONArray(p.getString("queue", "[]") ?: "[]") } catch (e: Throwable) { JSONArray() }

    private fun writeQueue(p: android.content.SharedPreferences, q: JSONArray) {
        p.edit().putString("queue", q.toString()).apply()
        pending = q.length()
    }

    private fun trim(q: JSONArray): JSONArray {
        if (q.length() <= MAX_QUEUE) return q
        val out = JSONArray()
        for (i in q.length() - MAX_QUEUE until q.length()) out.put(q.get(i))
        return out
    }

    /** After disconnecting, plays that were only waiting for that service are not needed any more. */
    private fun dropService(app: Context, svc: String) {
        val p = sp(app)
        val q = readQueue(p)
        val out = JSONArray()
        for (i in 0 until q.length()) {
            val e = q.getJSONObject(i)
            val need = e.optJSONArray("need") ?: JSONArray()
            val keep = JSONArray()
            for (j in 0 until need.length()) if (need.getString(j) != svc) keep.put(need.getString(j))
            if (keep.length() > 0) { e.put("need", keep); out.put(e) }
        }
        writeQueue(p, out)
    }

    /** Marks the plays in [ts] (see idOf) as sent to [svc]; a play with no service left to send to is removed. */
    private fun markSent(p: android.content.SharedPreferences, svc: String, ts: Set<String>) {
        val q = readQueue(p)
        val out = JSONArray()
        for (i in 0 until q.length()) {
            val e = q.getJSONObject(i)
            val id = e.optLong("ts").toString() + "|" + e.optString("t")
            if (id in ts) {
                val need = e.optJSONArray("need") ?: JSONArray()
                val keep = JSONArray()
                for (j in 0 until need.length()) if (need.getString(j) != svc) keep.put(need.getString(j))
                if (keep.length() == 0) continue
                e.put("need", keep)
            }
            out.put(e)
        }
        writeQueue(p, out)
    }

    private fun waitingFor(p: android.content.SharedPreferences, svc: String, max: Int): List<JSONObject> {
        val q = readQueue(p)
        val list = ArrayList<JSONObject>()
        for (i in 0 until q.length()) {
            if (list.size >= max) break
            val e = q.getJSONObject(i)
            val need = e.optJSONArray("need") ?: continue
            for (j in 0 until need.length()) if (need.getString(j) == svc) { list.add(e); break }
        }
        return list
    }

    private fun idOf(e: JSONObject) = e.optLong("ts").toString() + "|" + e.optString("t")

    // ---- sending -----------------------------------------------------------------------------------

    private fun sendAll(app: Context) {
        val p = sp(app)
        try {
            if (connected(p, LB)) sendListenBrainz(p)
            if (connected(p, FM)) sendLastFm(p)
        } catch (e: Throwable) {
            // sending is best effort: the plays stay in the queue
        }
        pending = readQueue(p).length()
    }

    private fun sendListenBrainz(p: android.content.SharedPreferences) {
        val token = p.getString("lb_token", "") ?: return
        while (true) {
            val batch = waitingFor(p, LB, 100)
            if (batch.isEmpty()) return
            val payload = JSONArray()
            for (e in batch) {
                val meta = JSONObject()
                    .put("artist_name", e.optString("a"))
                    .put("track_name", e.optString("t"))
                if (e.optString("al").isNotEmpty()) meta.put("release_name", e.optString("al"))
                meta.put("additional_info", JSONObject()
                    .put("media_player", "Pulse Music")
                    .put("submission_client", "Pulse Music")
                    .put("duration_ms", e.optLong("d")))
                payload.put(JSONObject().put("listened_at", e.optLong("ts")).put("track_metadata", meta))
            }
            val root = JSONObject()
                .put("listen_type", if (batch.size == 1) "single" else "import")
                .put("payload", payload)
            val (code, _) = http(
                "https://api.listenbrainz.org/1/submit-listens", "POST",
                mapOf("Authorization" to "Token $token"), root.toString(), "application/json"
            )
            when {
                code == 200 -> markSent(p, LB, batch.map { idOf(it) }.toSet())
                code == 401 -> { notice = "ListenBrainz rejected your token. Connect again on the Scrobbling page."; return }
                code == 400 -> markSent(p, LB, batch.map { idOf(it) }.toSet()) // bad data would never be accepted: drop it
                else -> return // busy or offline: try again later
            }
        }
    }

    private fun sendLastFm(p: android.content.SharedPreferences) {
        val sk = p.getString("fm_sk", "") ?: return
        while (true) {
            val batch = waitingFor(p, FM, 50)
            if (batch.isEmpty()) return
            val params = linkedMapOf("method" to "track.scrobble", "api_key" to LASTFM_API_KEY, "sk" to sk)
            batch.forEachIndexed { i, e ->
                params["artist[$i]"] = e.optString("a")
                params["track[$i]"] = e.optString("t")
                params["timestamp[$i]"] = e.optLong("ts").toString()
                if (e.optString("al").isNotEmpty()) params["album[$i]"] = e.optString("al")
                params["duration[$i]"] = (e.optLong("d") / 1000L).toString()
            }
            val (code, body) = lastfmCall(params)
            val o = try { JSONObject(body) } catch (e: Throwable) { null }
            when {
                o != null && o.has("error") -> {
                    val c = o.optInt("error")
                    when (c) {
                        4, 9, 10, 14, 15, 26 -> { notice = "Last.fm needs you to sign in again on the Scrobbling page."; return }
                        11, 16, 29 -> return // Last.fm is busy or limiting requests: try again later
                        else -> markSent(p, FM, batch.map { idOf(it) }.toSet()) // would never be accepted: drop it
                    }
                }
                code == 200 && o != null -> markSent(p, FM, batch.map { idOf(it) }.toSet())
                else -> return
            }
        }
    }

    // ---- network -----------------------------------------------------------------------------------

    private fun lastfmCall(params: Map<String, String>): Pair<Int, String> {
        val signed = LinkedHashMap(params)
        val sb = StringBuilder()
        for ((k, v) in params.toSortedMap()) sb.append(k).append(v)
        sb.append(LASTFM_API_SECRET)
        signed["api_sig"] = md5(sb.toString())
        signed["format"] = "json"
        val body = signed.entries.joinToString("&") { URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8") }
        return http("https://ws.audioscrobbler.com/2.0/", "POST", emptyMap(), body, "application/x-www-form-urlencoded")
    }

    private fun md5(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun http(url: String, method: String, headers: Map<String, String>, body: String?, contentType: String?): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", UA)
            for ((k, v) in headers) c.setRequestProperty(k, v)
            if (body != null) {
                c.doOutput = true
                if (contentType != null) c.setRequestProperty("Content-Type", contentType)
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code >= 400) c.errorStream else c.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return code to text
        } finally {
            c.disconnect()
        }
    }
}
