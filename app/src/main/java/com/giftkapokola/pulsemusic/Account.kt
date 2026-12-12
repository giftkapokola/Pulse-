package com.giftkapokola.pulsemusic

import androidx.compose.ui.res.stringResource
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Storage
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
import androidx.compose.runtime.LaunchedEffect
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
import coil3.compose.AsyncImage
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The person using the app. The name and photo live on this phone. [cloud] = also signed in to a Pulse account (Google, via Supabase).
 * [google] = the name, email and photo came from "Continue with Google".
 */
data class Profile(val name: String = "", val email: String = "", val photo: String = "", val google: Boolean = false, val cloud: Boolean = false) {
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
            sp.getString("photo", "") ?: "", sp.getBoolean("google", false), sp.getBoolean("cloud", false)
        )
        loaded = true
        return true
    }

    fun save(ctx: Context, p: Profile) {
        val old = profile.photo
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
            .putString("name", p.name).putString("email", p.email)
            .putString("photo", p.photo).putBoolean("google", p.google).putBoolean("cloud", p.cloud).apply()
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
fun AccountPage(vm: PlayerVM, onBackup: () -> Unit, onReplay: () -> Unit = {}, onStats: () -> Unit = {}, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    AccountState.ensureLoaded(app)
    SupabaseAuth.ensureLoaded(app)
    AccountPlus.ensureLoaded(app)
    val p = AccountState.profile
    val cloud = SupabaseAuth.signedIn
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var nameField by remember { mutableStateOf(p.name) }
    var photoField by remember { mutableStateOf(p.photo) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    var confirmOut by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmAll by remember { mutableStateOf(false) }
    var userField by remember { mutableStateOf(AccountPlus.username) }
    var bioField by remember { mutableStateOf(AccountPlus.bio) }

    // Make sure the saved session is still valid; if the server ended it, drop the "cloud" flag too.
    LaunchedEffect(Unit) {
        if (SupabaseAuth.signedIn) withContext(Dispatchers.IO) { SupabaseAuth.validToken(app) }
        if (!SupabaseAuth.signedIn && AccountState.profile.cloud) AccountState.signOut(app)
    }

    fun finishGoogle(g: GoogleResult) {
        scope.launch {
            if (!g.ok) {
                status = g.error
            } else {
                val cur = AccountState.profile
                val mail = g.email.ifBlank { SupabaseAuth.email }
                // keep a name/photo the person already set on this phone; otherwise take Google's
                val photo = if (cur.photo.isNotEmpty()) cur.photo else withContext(Dispatchers.IO) { downloadPhoto(app, g.photoUrl) } ?: ""
                val name = if (cur.signedIn) cur.name else g.name.ifBlank { mail.substringBefore('@') }
                AccountState.save(app, Profile(name, mail, photo, true, true))
                nameField = AccountState.profile.name
                photoField = AccountState.profile.photo
                editing = false
            }
            busy = false
        }
    }

    // Classic Google sign-in: reports a clear numeric error code instead of a vague "cancelled".
    val googleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        try {
            val acct = GoogleSignIn.getSignedInAccountFromIntent(res.data).getResult(ApiException::class.java)
            val token = acct.idToken
            if (token.isNullOrBlank()) {
                status = "Google gave no ID token. Check the Web client ID in Supabase.kt."
                busy = false
            } else {
                scope.launch {
                    val g = SupabaseAuth.completeGoogle(app, token, acct.email.orEmpty(), acct.displayName.orEmpty(), acct.photoUrl?.toString().orEmpty())
                    finishGoogle(g)
                }
            }
        } catch (e: ApiException) {
            val hint = when (e.statusCode) {
                10 -> " DEVELOPER_ERROR: the Android OAuth client (package + SHA-1) or Web client ID does not match this app."
                12500 -> " Sign-in failed: check the OAuth consent screen (support email, branding) and Google Play services."
                12501 -> " The account chooser was closed."
                12502 -> " Sign-in already in progress."
                7 -> " Network error."
                else -> ""
            }
            android.util.Log.e("PulseAuth", "Google sign-in ApiException " + e.statusCode, e)
            status = "Google sign-in failed (code " + e.statusCode + ": " + CommonStatusCodes.getStatusCodeString(e.statusCode) + ")." + hint
            busy = false
        } catch (e: Exception) {
            android.util.Log.e("PulseAuth", "Google sign-in exception", e)
            status = "Google sign-in failed: " + e.javaClass.simpleName + " " + (e.message ?: "")
            busy = false
        }
    }

    fun google() {
        busy = true
        status = ""
        info = ""
        try {
            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(SupabaseConfig.GOOGLE_WEB_CLIENT_ID)
                .requestEmail()
                .requestProfile()
                .build()
            val client = GoogleSignIn.getClient(ctx, gso)
            // sign out first so the account chooser always shows
            client.signOut().addOnCompleteListener { googleLauncher.launch(client.signInIntent) }
        } catch (e: Exception) {
            status = "Could not start Google sign-in: " + e.javaClass.simpleName + " " + (e.message ?: "")
            busy = false
        }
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
        Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (p.signedIn && !editing) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { editing = true }) { Text(stringResource(R.string.t_edit_profile), color = PulsePink) }
                }
            }
            AccountAvatar(if (editing) p.copy(name = nameField, photo = photoField) else p, 96.dp)
            Spacer(Modifier.height(12.dp))
            if (p.signedIn && !editing) {
                Text(p.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                if (AccountPlus.username.isNotBlank()) Text("@" + AccountPlus.username, fontSize = 15.sp, color = PulsePink)
                if (AccountPlus.bio.isNotBlank()) Text(
                    AccountPlus.bio, Modifier.padding(top = 6.dp, start = 16.dp, end = 16.dp), fontSize = 14.sp, lineHeight = 20.sp,
                    textAlign = TextAlign.Center, color = Color.White.copy(alpha = 0.8f)
                )
                if (p.email.isNotEmpty()) Text(p.email, fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f))
                Text(
                    if (cloud) "Signed in with Google" else "Profile on this phone",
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
                OutlinedTextField(
                    userField, { userField = it.take(20).filter { c -> c.isLetterOrDigit() && c.code < 128 || c == '_' || c == '.' } },
                    Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                    label = { Text("Username (optional)") }, prefix = { Text("@") },
                    isError = !AccountPlus.validUsername(userField),
                    supportingText = { Text(if (AccountPlus.validUsername(userField)) "Letters, numbers, _ and . only. Shown on your profile card." else "Use 3 to 20 letters, numbers, _ or .") }
                )
                OutlinedTextField(
                    bioField, { bioField = it.take(120) }, Modifier.fillMaxWidth().padding(top = 4.dp), maxLines = 3,
                    label = { Text("Bio (optional)") }, supportingText = { Text("${bioField.length}/120") }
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
                enabled = nameField.isNotBlank() && AccountPlus.validUsername(userField),
                onClick = {
                    AccountState.save(app, p.copy(name = nameField.trim(), photo = photoField))
                    AccountPlus.saveText(app, userField, bioField)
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
                    nameField = p.name; photoField = p.photo; userField = AccountPlus.username; bioField = AccountPlus.bio; editing = false
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.t_cancel), color = Color.White.copy(alpha = 0.7f)) }
        } else if (!p.signedIn) {
            PageCard {
                Text(
                    "Sign in with Google to get a Pulse account and unlock future premium features, or just add a name and photo on this phone. " +
                        "Your account only stores your Google name, email and photo. Your music, playlists and listening history are never uploaded to your Pulse account. Plays are shared only if you turn on scrobbling.",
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
            AccountStatChips(vm)
            Spacer(Modifier.height(10.dp))
            AccountQuickActions(
                onShare = {
                    val st = computeStats(vm)
                    ProfileCard.share(ctx, p, AccountPlus.username, AccountPlus.bio, st, badgesFor(vm, st))
                },
                onReplay = onReplay
            )
            if (!cloud) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(enabled = !busy, onClick = { google() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.t_continue_google), color = Color.White)
                }
            }
            Spacer(Modifier.height(14.dp))
            AccountBadges(vm)

            AccountSection("Backup and sync")
            AccGroupCard {
                CloudSyncCard(vm)
                AccExpandRow(
                    Icons.Outlined.Cloud, "Auto backup",
                    if (AccountPlus.autoOn) "On" else "Off", if (AccountPlus.autoOn) Color(0xFF5CE08A) else Color.White.copy(alpha = 0.55f)
                ) { AutoBackupCard(vm) }
                AccExpandRow(Icons.Outlined.FileUpload, "Export or import settings") { SettingsTransferCard(vm) }
                AccActionRow(Icons.Outlined.Backup, stringResource(R.string.t_backup_restore_data), arrow = true, onClick = onBackup)
            }

            AccountSection("Devices and storage")
            AccGroupCard {
                AccExpandRow(Icons.Outlined.PhoneAndroid, "Linked devices") { DevicesCard(cloud) { confirmAll = true } }
                AccExpandRow(Icons.Outlined.Storage, "Cache and app data") { StorageCard() }
            }

            Spacer(Modifier.height(14.dp))
            AccGroupCard {
                AccActionRow(Icons.AutoMirrored.Outlined.Logout, stringResource(R.string.t_sign_out)) { confirmOut = true }
                if (cloud) AccActionRow(Icons.Outlined.DeleteOutline, "Delete my account", danger = true) { confirmDelete = true }
            }
        }

        if (busy) {
            Row2 {
                CircularProgressIndicator(Modifier.size(18.dp), color = PulsePink, strokeWidth = 2.dp)
                Spacer(Modifier.size(10.dp))
                Text(stringResource(R.string.t_please_wait), fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
            }
        }
        if (info.isNotEmpty()) {
            Text(info, Modifier.padding(top = 14.dp).fillMaxWidth(), fontSize = 14.sp, textAlign = TextAlign.Center, color = Color.White.copy(alpha = 0.8f))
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
                TextButton(onClick = {
                    SupabaseAuth.signOut(app)
                    AccountState.signOut(app)
                    AccountPlus.clearProfileText(app)
                    nameField = ""; photoField = ""; userField = ""; bioField = ""; confirmOut = false
                }) { Text(stringResource(R.string.t_sign_out)) }
            },
            dismissButton = { TextButton(onClick = { confirmOut = false }) { Text(stringResource(R.string.t_cancel)) } }
        )
    }

    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text("Sign out everywhere?") },
            text = { Text("This ends your Pulse sign-in on every phone, including this one. Your music, playlists and settings on each phone are not affected.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmAll = false
                    scope.launch {
                        busy = true; status = ""; info = ""
                        val r = withContext(Dispatchers.IO) { SupabaseAuth.signOutEverywhere(app) }
                        busy = false
                        if (r.ok) {
                            AccountState.signOut(app); AccountPlus.clearProfileText(app)
                            nameField = ""; photoField = ""; userField = ""; bioField = ""
                            info = "You were signed out everywhere."
                        } else status = r.error
                    }
                }) { Text("Sign out everywhere", color = MaterialThemeError()) }
            },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text(stringResource(R.string.t_cancel)) } }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete your account?") },
            text = { Text("This permanently deletes your Pulse account and everything stored with it. Music and playlists on this phone are not affected. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        busy = true
                        status = ""
                        info = ""
                        val r = withContext(Dispatchers.IO) { SupabaseAuth.deleteAccount(app) }
                        busy = false
                        if (r.ok) {
                            AccountState.signOut(app)
                            AccountPlus.clearProfileText(app)
                            nameField = ""; photoField = ""; userField = ""; bioField = ""
                            info = "Your account was deleted."
                        } else {
                            status = r.error
                        }
                    }
                }) { Text("Delete", color = MaterialThemeError()) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.t_cancel)) } }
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
