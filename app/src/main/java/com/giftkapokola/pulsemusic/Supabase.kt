package com.giftkapokola.pulsemusic

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Supabase project settings. The publishable key and the Google client ID are meant to be public
 * (they are safe inside an app). NEVER put the "secret" or "service_role" key, or the Google client secret, here.
 */
object SupabaseConfig {
    const val URL = "https://sunbngwwbzjoqvhgghpl.supabase.co"
    const val KEY = "sb_publishable_TjL4JmJ3Bg91ZfPp3106Fg_FhPcBAC3"

    /** The *Web application* OAuth client ID from Google Cloud (ends with .apps.googleusercontent.com). */
    const val GOOGLE_WEB_CLIENT_ID = "733792999495-fi1ckfagokhjb0ftnl2ff0p05oi8glpq.apps.googleusercontent.com"
}

/** Outcome of an account action. [error] is a message that is safe to show to the person. */
class AuthResult(val ok: Boolean, val error: String = "", val code: String = "")

/** Outcome of "Continue with Google": the details Google gave us about the person. */
class GoogleResult(
    val ok: Boolean,
    val error: String = "",
    val name: String = "",
    val email: String = "",
    val photoUrl: String = ""
)

private class HttpReply(val status: Int, val body: String)

/**
 * Pulse account (optional), signed in with Google through Supabase Auth.
 * Talks to Supabase over plain HTTPS, so no extra Supabase library is needed.
 * Functions marked "blocks" touch the network: call them off the main thread.
 */
object SupabaseAuth {
    private const val SP = "pulse_supabase"

    var signedIn by mutableStateOf(false)
        private set
    var email by mutableStateOf("")
        private set

    private var access = ""
    private var refresh = ""
    private var expiresAt = 0L
    private var loaded = false

    fun ensureLoaded(ctx: Context) {
        if (loaded) return
        val sp = ctx.applicationContext.getSharedPreferences(SP, Context.MODE_PRIVATE)
        access = sp.getString("access", "") ?: ""
        refresh = sp.getString("refresh", "") ?: ""
        expiresAt = sp.getLong("expires", 0L)
        email = sp.getString("email", "") ?: ""
        signedIn = refresh.isNotBlank()
        loaded = true
    }

    /**
     * Shows Google's account chooser, then trades Google's ID token for a Pulse (Supabase) session.
     * Call from the main thread (it needs the Activity to show the chooser); the network part moves itself to IO.
     */
    suspend fun signInWithGoogle(activityCtx: Context): GoogleResult {
        if (SupabaseConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) {
            return GoogleResult(false, "Google sign-in is not set up yet (missing Web client ID).")
        }
        // Google gets the SHA-256 of the nonce, Supabase gets the raw value and hashes it itself.
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val rawNonce = bytes.joinToString("") { "%02x".format(it) }
        val hashedNonce = MessageDigest.getInstance("SHA-256").digest(rawNonce.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        val google: GoogleIdTokenCredential = try {
            val option = GetSignInWithGoogleOption.Builder(SupabaseConfig.GOOGLE_WEB_CLIENT_ID)
                .setNonce(hashedNonce)
                .build()
            val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
            val cred = CredentialManager.create(activityCtx).getCredential(activityCtx, request).credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                GoogleIdTokenCredential.createFrom(cred.data)
            } else {
                return GoogleResult(false, "Google sign-in returned something unexpected. Please try again.")
            }
        } catch (e: GetCredentialCancellationException) {
            android.util.Log.e("PulseAuth", "Google sign-in cancelled", e)
            return GoogleResult(false, "Sign-in was cancelled. [" + e.type + "] " + (e.message ?: "no details") + " (If you did not tap cancel, the Android OAuth client / SHA-1 does not match this APK.)")
        } catch (e: NoCredentialException) {
            return GoogleResult(false, "No Google account found on this phone. Add one in Settings, then try again.")
        } catch (e: GetCredentialException) {
            android.util.Log.e("PulseAuth", "Google sign-in failed", e)
            return GoogleResult(false, "Google sign-in failed [" + e.type + "]: " + (e.message ?: "unknown error"))
        } catch (e: Exception) {
            android.util.Log.e("PulseAuth", "Google sign-in exception", e)
            return GoogleResult(false, "Google sign-in failed: " + e.javaClass.simpleName + " " + (e.message ?: ""))
        }

        val r = withContext(Dispatchers.IO) { exchangeGoogle(activityCtx, google.idToken, rawNonce, google.id) }
        if (!r.ok) return GoogleResult(false, r.error)
        return GoogleResult(
            true,
            name = google.displayName.orEmpty(),
            email = google.id,
            photoUrl = google.profilePictureUri?.toString().orEmpty()
        )
    }

    /** Used by the classic Google sign-in (no nonce). Trades Google's ID token for a Pulse session. */
    suspend fun completeGoogle(ctx: Context, idToken: String, email: String, name: String, photoUrl: String): GoogleResult {
        val r = withContext(Dispatchers.IO) { exchangeGoogle(ctx, idToken, "", email) }
        if (!r.ok) return GoogleResult(false, r.error)
        return GoogleResult(true, name = name, email = email, photoUrl = photoUrl)
    }

    /** Blocks. */
    private fun exchangeGoogle(ctx: Context, idToken: String, rawNonce: String, mail: String): AuthResult = guard {
        val r = call(
            "POST", "/auth/v1/token?grant_type=id_token",
            JSONObject().put("provider", "google").put("id_token", idToken).also { if (rawNonce.isNotBlank()) it.put("nonce", rawNonce) }
        )
        if (r.status !in 200..299) return@guard fail(r)
        if (storeSession(ctx, parse(r.body), mail)) AuthResult(true) else AuthResult(false, "Could not start your session.")
    }

    /** Signs out on this phone straight away; the server is told in the background. Safe on the main thread. */
    fun signOut(ctx: Context) {
        val token = access
        clear(ctx)
        if (token.isNotBlank()) {
            Thread {
                try { call("POST", "/auth/v1/logout?scope=local", JSONObject(), token) } catch (t: Throwable) { }
            }.start()
        }
    }

    /** Blocks. Ends every session of this account on every phone, this one included. */
    fun signOutEverywhere(ctx: Context): AuthResult = guard {
        val token = validToken(ctx) ?: return@guard AuthResult(false, "Please sign in again, then retry.")
        val r = call("POST", "/auth/v1/logout?scope=global", JSONObject(), token)
        if (r.status in 200..299) {
            clear(ctx)
            AuthResult(true)
        } else {
            fail(r)
        }
    }

    /** Blocks. Permanently deletes the account and its cloud data (needs delete_my_account from the SQL file). */
    fun deleteAccount(ctx: Context): AuthResult = guard {
        val token = validToken(ctx) ?: return@guard AuthResult(false, "Please sign in again, then retry.")
        val r = call("POST", "/rest/v1/rpc/delete_my_account", JSONObject(), token)
        if (r.status in 200..299) {
            clear(ctx)
            AuthResult(true)
        } else {
            fail(r)
        }
    }

    /**
     * Blocks. A usable access token, refreshed if it is about to expire. Returns null when signed out.
     * If the server says the session is no longer valid, the person is signed out on this phone.
     * A network problem keeps the session and returns null.
     */
    fun validToken(ctx: Context): String? {
        ensureLoaded(ctx)
        if (refresh.isBlank()) return null
        val now = System.currentTimeMillis() / 1000
        if (access.isNotBlank() && now < expiresAt - 60) return access
        return try {
            val r = call("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refresh))
            if (r.status in 200..299 && storeSession(ctx, parse(r.body), email)) {
                access
            } else {
                if (r.status == 400 || r.status == 401 || r.status == 403) clear(ctx)
                null
            }
        } catch (t: Throwable) {
            null
        }
    }

    // ---------- internals ----------

    private fun guard(block: () -> AuthResult): AuthResult = try {
        block()
    } catch (t: java.io.IOException) {
        AuthResult(false, "No internet connection. Please try again.")
    } catch (t: Throwable) {
        AuthResult(false, "Something went wrong. Please try again.")
    }

    private fun storeSession(ctx: Context, o: JSONObject, fallbackMail: String): Boolean {
        val at = o.optString("access_token")
        val rt = o.optString("refresh_token")
        if (at.isBlank() || rt.isBlank()) return false
        val mail = o.optJSONObject("user")?.optString("email").orEmpty().ifBlank { fallbackMail }
        val exp = System.currentTimeMillis() / 1000 + o.optLong("expires_in", 3600L)
        ctx.applicationContext.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
            .putString("access", at).putString("refresh", rt).putLong("expires", exp).putString("email", mail).apply()
        access = at
        refresh = rt
        expiresAt = exp
        email = mail
        signedIn = true
        loaded = true
        return true
    }

    private fun clear(ctx: Context) {
        ctx.applicationContext.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().clear().apply()
        access = ""
        refresh = ""
        expiresAt = 0L
        email = ""
        signedIn = false
        loaded = true
    }

    private fun parse(text: String): JSONObject = try { JSONObject(text) } catch (t: Throwable) { JSONObject() }

    private fun fail(r: HttpReply): AuthResult {
        val o = parse(r.body)
        val code = o.optString("error_code")
        val raw = o.optString("msg").ifBlank { o.optString("message") }
            .ifBlank { o.optString("error_description") }.ifBlank { o.optString("error") }
        val text = when (code) {
            "over_request_rate_limit" -> "Too many attempts. Please wait a few minutes and try again."
            "signup_disabled" -> "New accounts are turned off right now."
            "provider_disabled" -> "Google sign-in is turned off in the Supabase project."
            else -> raw.ifBlank { "Something went wrong (code ${r.status})." }
        }
        return AuthResult(false, text, code)
    }

    private fun call(method: String, path: String, body: JSONObject?, token: String? = null): HttpReply {
        val c = URL(SupabaseConfig.URL + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.setRequestProperty("apikey", SupabaseConfig.KEY)
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Accept", "application/json")
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = c.responseCode
            val stream = if (status >= 400) c.errorStream else c.inputStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            return HttpReply(status, text)
        } finally {
            c.disconnect()
        }
    }
}
