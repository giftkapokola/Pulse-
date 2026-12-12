package com.giftkapokola.pulsemusic

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_TEXT = 500      // characters allowed in the description
private const val MIN_TEXT = 10       // characters needed before Submit turns on
private const val MAX_SHOTS = 4       // screenshots
private val FieldBg = Color(0xFF262626)

private val Faq = listOf(
    "Some of my songs are missing" to
        "Pulse lists audio files that Android marks as music and that are 10 seconds or longer. Open Me > Scan songs to look again, " +
        "and check Me > Settings > Hide short songs if a short track is missing.",
    "Titles, artists or covers are wrong" to
        "Open Me > Fix songs. Auto-fix looks up the right title, artist and cover online. You can also edit a song's details by hand.",
    "Does Pulse upload my music?" to
        "No. Your music, playlists and listening history stay on this phone, unless you connect ListenBrainz or Last.fm under Scrobbling to send your plays there. If you sign in with Google, only your Google name, email and photo are stored in your Pulse account.",
    "Google sign-in does not work" to
        "Check that your phone has an internet connection and a Google account added in Android Settings. Update Google Play services and the Play Store, then try again. " +
        "If you still see an error code, send it to us in Feedback.",
    "There are no controls in the notification" to
        "On Android 13 and newer, allow notifications for Pulse in Android Settings > Apps > Pulse Music > Notifications. Music still plays without it.",
    "The equalizer has no bands or presets" to
        "Pulse uses the equalizer built into your phone. Some phones do not offer one for the current audio session. Start a song first, then open the equalizer again.",
    "How do I delete my account?" to
        "Open Me, tap your name, then tap Delete my account. Your Pulse account and its cloud data are removed. Music, playlists and backups on the phone stay."
)

@Composable
fun HelpFeedbackPage(startTab: Int = 0, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    Column(Modifier.fillMaxSize().background(AppBg)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text("Help & Feedback", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            HelpTab("FAQ", tab == 0, Modifier.weight(1f)) { tab = 0 }
            HelpTab("Feedback", tab == 1, Modifier.weight(1f)) { tab = 1 }
            HelpTab("Survey", tab == 2, Modifier.weight(1f)) { tab = 2 }
        }
        when (tab) {
            0 -> FaqTab()
            1 -> FeedbackTab()
            else -> SurveyTab()
        }
    }
}

@Composable
private fun HelpTab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = if (selected) Color.White else Color.White.copy(alpha = 0.45f))
        Spacer(Modifier.height(6.dp))
        Box(Modifier.size(width = 36.dp, height = 3.dp).clip(RoundedCornerShape(2.dp)).background(if (selected) Color.White else Color.Transparent))
    }
}

@Composable
private fun FaqTab() {
    var open by rememberSaveable { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp)) {
        Faq.forEachIndexed { i, (q, a) ->
            Column(
                Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(16.dp)).background(AppCard)
                    .clickable { open = if (open == i) -1 else i }.padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(q, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    Icon(if (open == i) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = Color.White.copy(alpha = 0.7f))
                }
                if (open == i) {
                    Spacer(Modifier.height(8.dp))
                    Text(a, fontSize = 14.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.75f))
                }
            }
        }
        Text(
            "Still stuck? Open the Feedback tab and tell us what happened.",
            Modifier.padding(vertical = 12.dp), fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f)
        )
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun FeedbackTab() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    val scope = rememberCoroutineScope()
    AccountState.ensureLoaded(app)

    var text by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf(AccountState.profile.email) }
    val shots = remember { mutableStateListOf<File>() }
    var note by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val room = MAX_SHOTS - shots.size
            for (u in uris.take(room)) {
                val f = withContext(Dispatchers.IO) { copyShot(app, u) }
                if (f != null) shots.add(f) else note = "Could not use one of the pictures."
            }
        }
    }

    val mailOk = email.isBlank() || (email.contains("@") && email.contains("."))
    val canSend = text.trim().length >= MIN_TEXT && mailOk

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 16.dp)) {
        Text(buildLabel(), fontSize = 17.sp, color = Color.White.copy(alpha = 0.7f), lineHeight = 22.sp)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(6.dp)).background(FieldBg).padding(14.dp)) {
            BasicTextField(
                value = text, onValueChange = { text = it.take(MAX_TEXT) },
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(PulsePink),
                modifier = Modifier.fillMaxSize().padding(bottom = 22.dp),
                decorationBox = { inner ->
                    if (text.isEmpty()) Text("Please input", fontSize = 16.sp, color = Color.White.copy(alpha = 0.3f))
                    inner()
                }
            )
            Text(
                text.length.toString() + "/" + MAX_TEXT, Modifier.align(Alignment.BottomEnd),
                fontSize = 14.sp, color = Color.White.copy(alpha = 0.5f)
            )
        }

        Spacer(Modifier.height(22.dp))
        Text("Please upload a screenshot of the problem", fontSize = 17.sp, color = Color.White.copy(alpha = 0.7f), lineHeight = 22.sp)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(FieldBg).padding(14.dp)) {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    shots.forEachIndexed { i, f ->
                        Box(Modifier.size(70.dp)) {
                            AsyncImage(
                                model = f, contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp))
                            )
                            Box(
                                Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.7f))
                                    .clickable { f.delete(); shots.removeAt(i) },
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Filled.Close, "Remove", tint = Color.White, modifier = Modifier.size(14.dp)) }
                        }
                    }
                    if (shots.size < MAX_SHOTS) {
                        Box(
                            Modifier.size(70.dp).clip(RoundedCornerShape(6.dp))
                                .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)), RoundedCornerShape(6.dp))
                                .clickable { picker.launch("image/*") },
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Filled.Add, "Add screenshot", tint = Color.White) }
                    }
                }
                Text(
                    shots.size.toString() + "/" + MAX_SHOTS, Modifier.align(Alignment.End).padding(top = 8.dp),
                    fontSize = 14.sp, color = Color.White.copy(alpha = 0.5f)
                )
            }
        }

        Spacer(Modifier.height(22.dp))
        Text("Please leave your email so that we can keep you posted on the improvement", fontSize = 17.sp, color = Color.White.copy(alpha = 0.7f), lineHeight = 22.sp)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(FieldBg).padding(horizontal = 14.dp, vertical = 16.dp)) {
            BasicTextField(
                value = email, onValueChange = { email = it.trim().take(120) }, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(PulsePink),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (email.isEmpty()) Text("Please input", fontSize = 16.sp, color = Color.White.copy(alpha = 0.3f))
                    inner()
                }
            )
        }
        if (!mailOk) Text("That email does not look right.", Modifier.padding(top = 6.dp), fontSize = 13.sp, color = Color(0xFFFF8A8A))

        if (note.isNotEmpty()) Text(note, Modifier.padding(top = 12.dp), fontSize = 14.sp, color = Color.White.copy(alpha = 0.75f))

        Spacer(Modifier.height(28.dp))
        Button(
            onClick = {
                sending = true
                failed = false
                note = ""
                val (version, os, device) = deviceInfo(ctx)
                val msg = text.trim()
                val mail = email.trim()
                val files = shots.toList()
                scope.launch {
                    val r = withContext(Dispatchers.IO) { FeedbackApi.send(app, msg, mail, files, version, os, device) }
                    sending = false
                    if (r.ok) {
                        files.forEach { it.delete() }
                        shots.clear()
                        text = ""
                        note = "Thank you! Your feedback was sent."
                    } else {
                        failed = true
                        note = r.error
                    }
                }
            },
            enabled = canSend && !sending,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(27.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = PulsePink, contentColor = Color.White,
                disabledContainerColor = Color(0xFF6A1530), disabledContentColor = Color.White.copy(alpha = 0.4f)
            )
        ) { Text(if (sending) "Sending..." else "Submit", fontSize = 18.sp, fontWeight = FontWeight.Medium) }
        if (failed) {
            TextButton(
                onClick = {
                    if (!submitFeedbackByEmail(ctx, text.trim(), email.trim(), shots.toList())) note = "No email app was found. Please write to " + FEEDBACK_EMAIL + "."
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Send by email instead", color = PulsePink) }
        }
        Spacer(Modifier.height(24.dp))
        Spacer(Modifier.navigationBarsPadding())
    }
}

/** "Describe your situation as detailed as possible *" with the pink star. */
private fun buildLabel() = androidx.compose.ui.text.buildAnnotatedString {
    append("Describe your situation as detailed as possible ")
    pushStyle(androidx.compose.ui.text.SpanStyle(color = PulsePink))
    append("*")
    pop()
}

/** Copies a picked picture into the app's share folder as a shrunk JPEG (small to upload, readable by the email app). */
private fun copyShot(ctx: Context, uri: Uri): File? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
    val bmp = ctx.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
    if (bmp == null) null else {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val out = File(dir, "feedback_" + System.currentTimeMillis() + "_" + (0..999).random() + ".jpg")
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bmp.recycle()
        out
    }
} catch (t: Throwable) {
    null
}

/** App version, Android version and phone model, for the feedback. */
private fun deviceInfo(ctx: Context): Triple<String, String, String> {
    val version = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    return Triple(version, "Android " + android.os.Build.VERSION.RELEASE, android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL)
}

/** Fallback: opens the person's email app with the message, device details and screenshots attached. Returns false if there is none. */
private fun submitFeedbackByEmail(ctx: Context, text: String, email: String, files: List<File>): Boolean {
    val version = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    val body = text + "\n\n---\nReply to: " + email.ifBlank { "(not given)" } +
        "\nPulse Music " + version + "\nAndroid " + android.os.Build.VERSION.RELEASE + ", " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
    return try {
        val intent: Intent
        if (files.isEmpty()) {
            intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        } else {
            val uris = ArrayList(files.map { FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", it) })
            intent = Intent(Intent.ACTION_SEND_MULTIPLE).setType("message/rfc822")
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val clip = ClipData.newRawUri("screenshots", uris[0])
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            intent.clipData = clip
        }
        intent.putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
            .putExtra(Intent.EXTRA_SUBJECT, "Pulse Music feedback")
            .putExtra(Intent.EXTRA_TEXT, body)
        ctx.startActivity(Intent.createChooser(intent, "Send feedback").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        false
    }
}
