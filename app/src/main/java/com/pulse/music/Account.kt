package com.pulse.music

import androidx.compose.ui.res.stringResource
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.Scopes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The person using the app. It lives on this phone: Pulse has no server, so nothing here is uploaded.
 * [google] = the name, email and photo came from "Continue with Google".
 */
data class Profile(val name: String = "", val email: String = "", val photo: String = "", val google: Boolean = false) {
    val signedIn: Boolean get() = name.isNotBlank()
}

object AccountState {
    private const val SP = "pulse_account"

    var profile by mutableStateOf(Profile())
        private set

    private var loaded = false

    /** Reads the saved profile once. Safe to call from any screen. */
    fun ensureLoaded(ctx: Context): Boolean {
        if (loaded) return true
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        profile = Profile(
            sp.getString("name", "") ?: "", sp.getString("email", "") ?: "",
            sp.getString("photo", "") ?: "", sp.getBoolean("google", false)
        )
        loaded = true
        return true
    }

    fun save(ctx: Context, p: Profile) {
        val old = profile.photo
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
            .putString("name", p.name).putString("email", p.email)
            .putString("photo", p.photo).putBoolean("google", p.google).apply()
        profile = p
        loaded = true
        if (old.isNotEmpty() && old != p.photo) deletePhoto(old)
    }

    /** Signs out of the profile only. Songs, playlists, fixes and backups stay on the phone. */
    fun signOut(ctx: Context) {
        val old = profile.photo
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().clear().apply()
        profile = Profile()
        loaded = true
        if (old.isNotEmpty()) deletePhoto(old)
    }

    private fun deletePhoto(uri: String) {
        try { Uri.parse(uri).path?.let { File(it).delete() } } catch (t: Throwable) { }
    }
}

/** Copies a picture the person chose into the app's own folder, shrunk so it stays small. */
private fun savePhoto(ctx: Context, uri: Uri): String? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / sample > 1024 || bounds.outHeight / sample > 1024) sample *= 2
    val bmp = ctx.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
    if (bmp == null) null else {
        val f = File(ctx.filesDir, "avatar_" + System.currentTimeMillis() + ".jpg")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        Uri.fromFile(f).toString()
    }
} catch (t: Throwable) {
    null
}

private fun downloadPhoto(ctx: Context, url: String): String? {
    if (url.isBlank()) return null
    return try {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.instanceFollowRedirects = true
            if (c.responseCode != 200) return null
            val f = File(ctx.filesDir, "avatar_" + System.currentTimeMillis() + ".jpg")
            c.inputStream.use { input -> f.outputStream().use { input.copyTo(it) } }
            if (f.length() < 200) { f.delete(); null } else Uri.fromFile(f).toString()
        } finally {
            c.disconnect()
        }
    } catch (t: Throwable) {
        null
    }
}

private fun googleRequest(): AuthorizationRequest =
    AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(Scopes.PROFILE), Scope(Scopes.EMAIL))).build()

/** Reads name, email and picture of the signed-in Google account. Blocks: call off the main thread. */
private fun fetchGoogleProfile(ctx: Context, token: String): Profile? = try {
    val c = URL("https://www.googleapis.com/oauth2/v3/userinfo").openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10000
        c.readTimeout = 10000
        c.setRequestProperty("Authorization", "Bearer $token")
        if (c.responseCode != 200) null else {
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val email = o.optString("email")
            val name = o.optString("name").ifBlank { email.substringBefore('@') }
            if (name.isBlank()) null else Profile(name, email, downloadPhoto(ctx, o.optString("picture")) ?: "", true)
        }
    } finally {
        c.disconnect()
    }
} catch (t: Throwable) {
    null
}

@Composable
fun AccountAvatar(p: Profile, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(PulsePink, Color(0xFF7A3FD0)))),
        contentAlignment = Alignment.Center
    ) {
        if (p.signedIn) {
            Text(p.name.trim().take(1).uppercase(), fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold, color = Color.White)
        } else {
            Icon(Icons.Filled.Person, null, tint = Color.White, modifier = Modifier.size(size * 0.55f))
        }
        if (p.photo.isNotEmpty()) {
            AsyncImage(model = p.photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
fun AccountPage(vm: PlayerVM, onBackup: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    AccountState.ensureLoaded(app)
    val p = AccountState.profile
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var nameField by remember { mutableStateOf(p.name) }
    var photoField by remember { mutableStateOf(p.photo) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var confirmOut by remember { mutableStateOf(false) }

    fun finishGoogle(r: AuthorizationResult) {
        val token = r.accessToken
        if (token == null) { status = "Google sign-in failed."; return }
        scope.launch {
            busy = true
            val got = withContext(Dispatchers.IO) { fetchGoogleProfile(app, token) }
            if (got == null) {
                status = "Could not read your Google profile. Check your internet connection."
            } else {
                AccountState.save(app, got)
                nameField = got.name
                photoField = got.photo
                status = ""
                editing = false
            }
            busy = false
        }
    }

    val signInLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        try {
            finishGoogle(Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(res.data))
        } catch (e: Exception) {
            status = "Sign-in was cancelled or failed."
        }
    }

    fun google() {
        status = ""
        busy = true
        Identity.getAuthorizationClient(ctx).authorize(googleRequest())
            .addOnSuccessListener { r ->
                busy = false
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) signInLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                else finishGoogle(r)
            }
            .addOnFailureListener { busy = false; status = "Google sign-in failed: " + (it.message ?: "unknown error") }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) { savePhoto(app, uri) }
                if (saved == null) {
                    status = "Could not use that picture."
                } else {
                    // a picture picked but not saved yet is only a draft: remove the previous draft file
                    if (photoField.isNotEmpty() && photoField != AccountState.profile.photo) {
                        try { Uri.parse(photoField).path?.let { File(it).delete() } } catch (t: Throwable) { }
                    }
                    photoField = saved
                }
            }
        }
    }

    PageFrame(vm, "Account", onBack) {
        Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AccountAvatar(if (editing) p.copy(name = nameField, photo = photoField) else p, 96.dp)
            Spacer(Modifier.height(12.dp))
            if (p.signedIn && !editing) {
                Text(p.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                if (p.email.isNotEmpty()) Text(p.email, fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f))
                Text(
                    if (p.google) "Signed in with Google" else "Profile on this phone",
                    Modifier.padding(top = 4.dp), fontSize = 13.sp, color = PulsePink
                )
            } else if (!p.signedIn && !editing) {
                Text(stringResource(R.string.t_not_signed_in), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
        }
        Spacer(Modifier.height(16.dp))

        if (editing) {
            PageCard {
                OutlinedTextField(
                    nameField, { nameField = it.take(40) }, Modifier.fillMaxWidth().padding(top = 8.dp),
                    singleLine = true, label = { Text(stringResource(R.string.t_your_name)) }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { photoPicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (photoField.isEmpty()) "Choose a photo" else "Change photo", color = Color.White)
                }
                if (photoField.isNotEmpty()) {
                    TextButton(onClick = { photoField = "" }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.t_remove_photo), color = Color.White.copy(alpha = 0.7f))
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(12.dp))
            Button(
                enabled = nameField.isNotBlank(),
                onClick = {
                    AccountState.save(app, Profile(nameField.trim(), p.email, photoField, p.google))
                    editing = false
                    status = ""
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = PulsePink)
            ) { Text(stringResource(R.string.t_save), color = Color.White) }
            TextButton(
                onClick = {
                    if (photoField.isNotEmpty() && photoField != p.photo) {
                        try { Uri.parse(photoField).path?.let { File(it).delete() } } catch (t: Throwable) { }
                    }
                    nameField = p.name; photoField = p.photo; editing = false
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.t_cancel), color = Color.White.copy(alpha = 0.7f)) }
        } else if (!p.signedIn) {
            PageCard {
                Text(
                    "Add your name and photo so Pulse feels like yours. Sign in with Google to fill them in automatically. " +
                        "Your profile stays on this phone: your music, playlists and listening history are never uploaded.",
                    Modifier.padding(vertical = 10.dp), fontSize = 14.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.75f)
                )
            }
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    enabled = !busy, onClick = { google() }, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = PulsePink)
                ) { Text(stringResource(R.string.t_continue_google), color = Color.White) }
                OutlinedButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.t_create_profile_phone), color = Color.White)
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { editing = true }, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = PulsePink)
                ) { Text(stringResource(R.string.t_edit_profile), color = Color.White) }
                OutlinedButton(onClick = onBackup, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.t_backup_restore_data), color = Color.White)
                }
                OutlinedButton(onClick = { confirmOut = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.t_sign_out), color = Color.White)
                }
            }
        }

        if (busy) {
            Row2 {
                CircularProgressIndicator(Modifier.size(18.dp), color = PulsePink, strokeWidth = 2.dp)
                Spacer(Modifier.size(10.dp))
                Text(stringResource(R.string.t_please_wait), fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
            }
        }
        if (status.isNotEmpty()) {
            Text(status, Modifier.padding(top = 14.dp).fillMaxWidth(), fontSize = 14.sp, textAlign = TextAlign.Center, color = MaterialThemeError())
        }
    }

    if (confirmOut) {
        AlertDialog(
            onDismissRequest = { confirmOut = false },
            title = { Text(stringResource(R.string.t_sign_out_q)) },
            text = { Text(stringResource(R.string.t_sign_out_msg)) },
            confirmButton = {
                TextButton(onClick = { AccountState.signOut(app); nameField = ""; photoField = ""; confirmOut = false }) { Text(stringResource(R.string.t_sign_out)) }
            },
            dismissButton = { TextButton(onClick = { confirmOut = false }) { Text(stringResource(R.string.t_cancel)) } }
        )
    }
}

@Composable
private fun Row2(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(top = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun MaterialThemeError(): Color = androidx.compose.material3.MaterialTheme.colorScheme.error
