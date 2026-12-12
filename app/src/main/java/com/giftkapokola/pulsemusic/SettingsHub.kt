package com.giftkapokola.pulsemusic

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private class SetItem(
    val cat: Int, val title: String, val sub: String, val icon: ImageVector,
    val value: String = "", val onClick: () -> Unit
)

private class SetCat(val title: String, val summary: String, val icon: ImageVector, val bg: Color, val tint: Color)

private val SET_CATS = listOf(
    SetCat("Playback", "Sound, crossfade, sleep timer, keep running", Icons.Outlined.PlayArrow, Color(0xFF3A1A2A), Color(0xFFFF2D78)),
    SetCat("Music library", "Scan, short songs, fix songs, duplicates", Icons.Outlined.LibraryMusic, Color(0xFF2E4A3C), Color(0xFF5CE08A)),
    SetCat("Appearance", "Theme, player style, font", Icons.Outlined.Palette, Color(0xFF4A3550), Color(0xFFFF8A5C)),
    SetCat("Notifications and controls", "Lock screen, Bluetooth", Icons.Outlined.Notifications, Color(0xFF2F3E55), Color(0xFF5CA8FF)),
    SetCat("Backup and storage", "Restore, Google Drive", Icons.Outlined.Cloud, Color(0xFF4A4020), Color(0xFFF2C14E)),
    SetCat("Insights", "Pulse Replay, listening stats, scrobbling", Icons.Outlined.BarChart, Color(0xFF3A2A5A), Color(0xFFB08CFF)),
    SetCat("Quotes", "Daily quote, widget, QuotesNova", Icons.Outlined.FormatQuote, Color(0xFF3A1A2A), Color(0xFFFF2D78)),
    SetCat("About and support", "Updates, help, share", Icons.Outlined.Info, Color(0xFF2A2A2E), Color(0xCCFFFFFF))
)

private const val CAT_APPEARANCE = 2

/**
 * Settings: a search box, the account card and eight groups. Each group opens its own list ([cat] is kept by MeScreen,
 * so coming back from a sub page returns to the same group).
 */
@Composable
internal fun SettingsHubPage(vm: PlayerVM, cat: Int, onCat: (Int) -> Unit, onOpen: (Int) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var upd by remember { mutableIntStateOf(0) } // 0 none, 1 checking, 2 up to date, 3 new version, 4 error
    var latestFound by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val version = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    AccountState.ensureLoaded(ctx.applicationContext)
    val acct = AccountState.profile

    fun checkUpdates() {
        upd = 1
        scope.launch {
            val latest = latestBuild()
            if (latest != null && latest > currentBuild(ctx)) latestFound = latest
            upd = when {
                latest == null -> 4
                latest > currentBuild(ctx) -> 3
                else -> 2
            }
        }
    }

    val items = listOf(
        SetItem(0, "Audio Quality", "Volume levelling and silence skipping.", Icons.Outlined.GraphicEq) { onOpen(23) },
        SetItem(0, stringResource(R.string.equalizer), "Customize your sound experience.", Icons.Outlined.Tune) { onOpen(2) },
        SetItem(0, "Audio Output", "Headphones and Bluetooth behaviour.", Icons.Outlined.Headphones) { onOpen(24) },
        SetItem(0, "Keep Pulse running", "Stop your phone from closing Pulse.", Icons.Outlined.BatteryChargingFull) { onOpen(38) },
        SetItem(0, "Playback Behaviour", "Control how songs are played.", Icons.Filled.PlayCircle) { onOpen(25) },
        SetItem(0, "Crossfade & Gapless", "Configure transitions between songs.", Icons.AutoMirrored.Outlined.QueueMusic) { onOpen(26) },
        SetItem(0, stringResource(R.string.sleep_timer), "Stop the music after a set time.", Icons.Outlined.Bedtime) { onOpen(5) },

        SetItem(1, stringResource(R.string.scan_songs), "Find newly added songs.", Icons.Outlined.Sync) { onOpen(7) },
        SetItem(1, "Hide Short Songs", "Skip very short audio files.", Icons.Outlined.VisibilityOff) { onOpen(8) },
        SetItem(1, stringResource(R.string.fix_songs), "Correct titles, artists and covers.", Icons.Outlined.Build) { FixSongsHost.open = true },
        SetItem(1, "Duplicate Finder", "Find and remove extra copies of songs.", Icons.Outlined.ContentCopy) { onOpen(36) },
        SetItem(1, "Audio Converter", "Save the sound of a video as audio.", Icons.Outlined.SwapHoriz) { onOpen(22) },

        SetItem(2, "Theme", "Choose your preferred appearance.", Icons.Outlined.Palette, ThemeMode.look.label) { onOpen(16) },
        SetItem(2, "Personalization", "Player style, widget and app icon.", Icons.Outlined.Dashboard) { onOpen(20) },
        SetItem(2, stringResource(R.string.style_center), "Choose your header colours.", Icons.Outlined.Checkroom) { onOpen(6) },
        SetItem(2, "Font", "Choose the app font and text size.", Icons.Outlined.TextFields) { onOpen(15) },
        SetItem(2, stringResource(R.string.language), "Choose the app language.", Icons.Outlined.Language) { onOpen(4) },

        SetItem(3, "Notifications", "Manage music notifications.", Icons.Outlined.Notifications) { onOpen(27) },
        SetItem(3, "Lock Screen Controls", "Control music from your lock screen.", Icons.Outlined.Lock) { onOpen(28) },
        SetItem(3, "Bluetooth Controls", "Manage supported Bluetooth controls.", Icons.Outlined.Bluetooth) { onOpen(29) },

        SetItem(4, "Backup and Restore", "Save and bring back your playlists and settings.", Icons.Outlined.Backup) { onOpen(9) },
        SetItem(4, "Google Drive (optional)", "Back up to your own Google Drive.", Icons.Outlined.Cloud) { onOpen(17) },
        SetItem(4, stringResource(R.string.app_settings), "Permissions, storage and battery in Android.", Icons.Outlined.Storage) {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
        },

        SetItem(5, "Pulse Replay", "Replay your listening highlights.", Icons.Outlined.Replay) { onOpen(14) },
        SetItem(5, "Listening Stats", "See how much you listen.", Icons.Outlined.BarChart) { onOpen(10) },
        SetItem(5, "Scrobbling", "Send your plays to ListenBrainz or Last.fm.", Icons.Outlined.CloudUpload) { onOpen(37) },

        SetItem(6, "Daily Quote and Widget", "Quotes on your home screen.", Icons.Outlined.FormatQuote) { onOpen(11) },
        SetItem(6, "QuotesNova Website", "Explore quotes, books and community.", Icons.Outlined.Public) { onOpen(12) },

        SetItem(7, "About Pulse", "Application information and legal pages.", Icons.Outlined.Info) { onOpen(3) },
        SetItem(7, "Check for Updates", "See if a newer version is available.", Icons.Outlined.SystemUpdate) { checkUpdates() },
        SetItem(7, "Share Pulse", "Tell a friend about Pulse Music.", Icons.Outlined.Share) { shareApp(ctx) },
        SetItem(7, "Follow Us", "Our music and social pages.", Icons.Outlined.FavoriteBorder) { onOpen(13) },
        SetItem(7, "Help & Feedback", "Get assistance or send feedback.", Icons.Outlined.ChatBubbleOutline) { onOpen(21) }
    )

    val searching = query.isNotBlank()
    if (cat in SET_CATS.indices && !searching) {
        SetScaffold(SET_CATS[cat].title, { onCat(-1) }) {
            Spacer(Modifier.height(6.dp))
            items.filter { it.cat == cat }.forEach { SetRow(it.title, it.sub, it.icon, value = it.value.ifEmpty { null }, onClick = it.onClick) }
            if (cat == 1) LyricsDownloadRow(vm)
        }
    } else {
        SetScaffold(stringResource(R.string.t_settings), onBack) {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                singleLine = true, shape = RoundedCornerShape(14.dp),
                placeholder = { Text("Search settings") },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Color.White.copy(alpha = 0.6f)) }
            )
            if (searching) {
                val found = items.filter { it.title.contains(query.trim(), true) || it.sub.contains(query.trim(), true) }
                if (found.isEmpty()) {
                    Text("Nothing matches that.", Modifier.padding(28.dp), fontSize = 15.sp, color = Color.White.copy(alpha = 0.6f))
                }
                found.forEach { SetRow(it.title, it.sub, it.icon, value = it.value.ifEmpty { null }, onClick = it.onClick) }
            } else {
                // account card
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp))
                        .background(AppCard).clickable { onOpen(18) }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (acct.signedIn) AccountAvatar(acct, 40.dp)
                    else Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.AccountCircle, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(36.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (acct.signedIn) acct.name else "Sign in", fontSize = 16.sp, fontWeight = FontWeight.Normal, color = Color.White, maxLines = 1)
                        Text(
                            if (acct.signedIn) "Account and cloud backup" else "Add your name and photo",
                            fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f)
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(24.dp))
                }
                // the eight groups
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp))
                        .background(AppCard).padding(vertical = 4.dp)
                ) {
                    SET_CATS.forEachIndexed { i, c ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onCat(i) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(c.bg), contentAlignment = Alignment.Center) {
                                Icon(c.icon, null, tint = c.tint, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.title, fontSize = 16.sp, fontWeight = FontWeight.Normal, color = Color.White)
                                Text(c.summary, fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f))
                            }
                            if (i == CAT_APPEARANCE) {
                                Text(ThemeMode.look.label, fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f))
                                Spacer(Modifier.width(4.dp))
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(22.dp))
                        }
                    }
                }
                Text(
                    "Pulse Music \u00B7 Version $version", Modifier.fillMaxWidth().padding(top = 10.dp),
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.45f), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }

    if (upd == 3) UpdateDialog(latestFound, onClose = { upd = 0 })
    else if (upd != 0) {
        AlertDialog(
            onDismissRequest = { upd = 0 },
            title = { Text(stringResource(R.string.t_updates)) },
            text = {
                Text(
                    when (upd) {
                        1 -> "Checking..."
                        2 -> "You have the latest version."
                        3 -> "A new version of Pulse Music is available."
                        else -> "Could not check. Check your internet connection."
                    }
                )
            },
            confirmButton = {
                if (upd == 3) TextButton(onClick = { openUrl(ctx, APP_SHARE_URL); upd = 0 }) { Text(stringResource(R.string.t_download)) }
                else TextButton(onClick = { upd = 0 }) { Text(stringResource(R.string.t_ok)) }
            },
            dismissButton = { if (upd == 3) TextButton(onClick = { upd = 0 }) { Text(stringResource(R.string.t_later)) } }
        )
    }
}
