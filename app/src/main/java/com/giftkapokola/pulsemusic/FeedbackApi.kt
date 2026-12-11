package com.giftkapokola.pulsemusic

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Sends feedback straight to your Supabase project (table "feedback" + private bucket "feedback",
 * created by supabase_feedback.sql). Works signed in or not. Blocks, so call it from a background thread.
 */
object FeedbackApi {
    class Result(val ok: Boolean, val error: String = "")

    private const val SP = "pulse_feedback"
    private const val COOLDOWN_MS = 60_000L

    fun send(ctx: Context, message: String, email: String, files: List<File>, version: String, osName: String, device: String): Result {
        val sp = ctx.applicationContext.getSharedPreferences(SP, Context.MODE_PRIVATE)
        val wait = COOLDOWN_MS - (System.currentTimeMillis() - sp.getLong("last", 0L))
        if (wait > 0) return Result(false, "Please wait " + (wait / 1000 + 1) + " seconds before sending again.")
        return try {
            // a signed-in person's token links the feedback to their account; otherwise it is sent anonymously
            val token = try { SupabaseAuth.validToken(ctx.applicationContext) } catch (t: Throwable) { null }
            val folder = UUID.randomUUID().toString()
            val paths = JSONArray()
            for ((i, f) in files.withIndex()) {
                val path = folder + "/" + (i + 1) + ".jpg"
                val r = http("POST", "/storage/v1/object/feedback/" + path, "image/jpeg", f.readBytes(), token, mapOf("x-upsert" to "false"))
                if (r.first !in 200..299) return Result(false, "Could not upload a screenshot (code " + r.first + "). Remove it or try again.")
                paths.put(path)
            }
            val row = JSONObject()
                .put("message", message.take(1000))
                .put("contact_email", email.ifBlank { JSONObject.NULL })
                .put("screenshots", paths)
                .put("app_version", version.take(40))
                .put("android", osName.take(40))
                .put("device", device.take(80))
            val r = http("POST", "/rest/v1/feedback", "application/json", row.toString().toByteArray(Charsets.UTF_8), token, mapOf("Prefer" to "return=minimal"))
            if (r.first in 200..299) {
                sp.edit().putLong("last", System.currentTimeMillis()).apply()
                Result(true)
            } else {
                Result(false, "Could not send feedback (code " + r.first + "). Is the feedback SQL set up in Supabase?")
            }
        } catch (t: java.io.IOException) {
            Result(false, "No internet connection. Please try again.")
        } catch (t: Throwable) {
            Result(false, "Something went wrong. Please try again.")
        }
    }

    private fun http(method: String, path: String, contentType: String, body: ByteArray, token: String?, extra: Map<String, String> = emptyMap()): Pair<Int, String> {
        val c = URL(SupabaseConfig.URL + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("apikey", SupabaseConfig.KEY)
            c.setRequestProperty("Content-Type", contentType)
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            extra.forEach { (k, v) -> c.setRequestProperty(k, v) }
            c.doOutput = true
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
            val status = c.responseCode
            val stream = if (status >= 400) c.errorStream else c.inputStream
            return Pair(status, stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            c.disconnect()
        }
    }
}
