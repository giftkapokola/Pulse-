package com.pulse.music

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.SwipeLeft
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Remembers what the person has already seen: the welcome screen, the lyrics hint and when we last looked for an update. */
object Onboarding {
    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("pulse_onboarding", Context.MODE_PRIVATE)

    fun welcomeDone(ctx: Context) = sp(ctx).getBoolean("welcome_done", false)
    fun setWelcomeDone(ctx: Context) { sp(ctx).edit().putBoolean("welcome_done", true).apply() }

    fun lyricsHintShown(ctx: Context) = sp(ctx).getBoolean("lyrics_hint", false)
    fun setLyricsHintShown(ctx: Context) { sp(ctx).edit().putBoolean("lyrics_hint", true).apply() }

    /** Look for a new version at most once a day. */
    private const val DAY_MS = 24L * 60 * 60 * 1000
    fun updateCheckDue(ctx: Context) = System.currentTimeMillis() - sp(ctx).getLong("update_checked", 0L) > DAY_MS
    fun markUpdateChecked(ctx: Context) { sp(ctx).edit().putLong("update_checked", System.currentTimeMillis()).apply() }
}

// ---- welcome and permissions (new users only) -------------------------------------------------------

/**
 * Shown the first time the app opens on a new install. It explains each permission and asks for it,
 * one step at a time. Every step can be skipped; skipped things can be turned on later in Settings.
 */
@Composable
fun WelcomeFlow(onFinished: () -> Unit) {
    val ctx = LocalContext.current
    // 0 = music access, 1 = notifications (Android 13+ only), 2 = keep playing in the background
    val steps = remember { buildList { add(0); if (Build.VERSION.SDK_INT >= 33) add(1); add(2) } }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[index.coerceIn(0, steps.lastIndex)]

    fun next() {
        if (index >= steps.lastIndex) { Onboarding.setWelcomeDone(ctx); onFinished() } else index++
    }

    val askAudio = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { next() }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { next() }

    val icon = when (step) { 0 -> Icons.Filled.LibraryMusic; 1 -> Icons.Filled.Notifications; else -> Icons.Filled.BatteryChargingFull }
    val title = when (step) { 0 -> "Find your music"; 1 -> "Stay in control"; else -> "Keep the music playing" }
    val body = when (step) {
        0 -> "Pulse needs access to the audio files on your phone so it can list and play your songs. Your music is never uploaded."
        1 -> "Allow notifications to control playback from the notification bar and the lock screen, and to hear about new songs."
        else -> "Allow Pulse to keep running in the background so Android does not stop your music when the screen is off."
    }
    val allow = when (step) { 0 -> "Allow music access"; 1 -> "Allow notifications"; else -> "Open battery settings" }

    Column(
        Modifier.fillMaxSize().background(AppBg).statusBarsPadding().navigationBarsPadding().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            steps.indices.forEach { i ->
                Box(Modifier.size(width = if (i == index) 22.dp else 8.dp, height = 8.dp).clip(CircleShape).background(if (i == index) PulsePink else Color.White.copy(alpha = 0.25f)))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(104.dp).clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = PulsePink, modifier = Modifier.size(52.dp))
            }
            Spacer(Modifier.height(32.dp))
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(body, fontSize = 16.sp, lineHeight = 23.sp, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
        }
        Button(
            onClick = {
                when (step) {
                    0 -> askAudio.launch(audioPermission())
                    1 -> if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS) else next()
                    else -> {
                        try { ctx.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (t: Throwable) { }
                        next()
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(26.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PulsePink)
        ) { Text(allow, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
        TextButton(onClick = { next() }, modifier = Modifier.padding(top = 4.dp, bottom = 20.dp)) {
            Text(if (index >= steps.lastIndex) "Skip and finish" else "Not now", color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp)
        }
    }
}

// ---- update prompt --------------------------------------------------------------------------------

/** Looks for a new version when the app opens (at most once a day) and asks the person to update. */
@Composable
fun UpdatePrompt() {
    val ctx = LocalContext.current
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!Onboarding.updateCheckDue(ctx)) return@LaunchedEffect
        val latest = latestBuild() ?: return@LaunchedEffect   // no internet: try again next time
        Onboarding.markUpdateChecked(ctx)
        if (latest > currentBuild(ctx)) show = true
    }
    if (show) {
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Text("Update available") },
            text = { Text("A new version of Pulse Music is available. Update now to get the latest improvements and fixes.") },
            confirmButton = { TextButton(onClick = { openUrl(ctx, APP_SHARE_URL); show = false }) { Text("Update") } },
            dismissButton = { TextButton(onClick = { show = false }) { Text("Later") } }
        )
    }
}

// ---- first-time hint on the player ------------------------------------------------------------------

/** "Swipe left to view lyrics" with a Got it button. It does not block swiping, only the button takes touches. */
@Composable
fun SwipeLyricsHint(modifier: Modifier = Modifier, onDismiss: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 28.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Filled.SwipeLeft, null, tint = Color.White, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(10.dp))
        Text("Swipe left to view lyrics", fontSize = 16.sp, color = Color.White, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onDismiss, shape = RoundedCornerShape(22.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PulsePink)
        ) { Text("Got it", color = Color.White, fontWeight = FontWeight.SemiBold) }
    }
}
