package com.pulse.music

import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------- Edit these ----------------
// Link people get when they share the app (your APK download page or Play Store page). Leave "" to share text only.
internal const val APP_SHARE_URL = "https://github.com/giftkapokola/pulse/releases/latest/download/PulseMusic.apk"
// Where "Send feedback" emails go.
const val FEEDBACK_EMAIL = "support@mail.quotesnova.com"
// Social links. A row with an empty link is not shown. Fill the link in and it appears.
val SocialLinks = listOf(
    Triple("Boomplay profile", "https://www.boomplay.com/share/artist/EQJNtKfmb_Yzrgs386qgQ0ZM?share_platform=an&srList=ANDROID&srModel=COPYLINK&share_channel=copylink&share_content=artist", Icons.Filled.MusicNote),
    Triple("Audiomack profile", "", Icons.Filled.MusicNote),
    Triple("YouTube channel", "https://youtube.com/@quotesnova", Icons.Filled.PlayArrow),
    Triple("Facebook page", "https://www.facebook.com/QuotesNova", Icons.Filled.Language),
    Triple("Instagram", "https://www.instagram.com/quotesnovas", Icons.Filled.Language),
    Triple("TikTok", "https://www.tiktok.com/@quotesnovas", Icons.Filled.MusicNote)
)

// Pages of the QuotesNova website shown on Me > QuotesNova website. Change a link here if a page moves.
private val QuotesNovaLinks = listOf(
    Triple("Explore quotes", "https://www.quotesnova.com/explore", Icons.Filled.Language),
    Triple("Submit a quote", "https://www.quotesnova.com/submit", Icons.Filled.Add),
    Triple("Saved quotes", "https://www.quotesnova.com/saved", Icons.Filled.Star),
    Triple("Notifications", "https://www.quotesnova.com/notifications", Icons.Filled.Notifications),
    Triple("Books", "https://www.quotesnova.com/books", Icons.Filled.Language),
    Triple("Community", "https://community.quotesnova.com", Icons.Filled.Language),
    Triple("QuotesNova Plus", "https://plus.quotesnova.com", Icons.Filled.Star),
    Triple("Help and support", "https://help.quotesnova.com", Icons.Filled.Info)
)

fun openUrl(ctx: android.content.Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
    }
}

internal fun shareApp(ctx: android.content.Context) {
    val text = "Pulse Music, an offline music player for Android." + if (APP_SHARE_URL.isBlank()) "" else "\n" + APP_SHARE_URL
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        ctx.startActivity(Intent.createChooser(send, "Share Pulse Music").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
    }
}

fun sendFeedback(ctx: android.content.Context, subject: String = "Pulse Music feedback") {
    val version = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    val body = "\n\n\n---\nPulse Music " + version + "\nAndroid " + android.os.Build.VERSION.RELEASE + ", " + android.os.Build.MODEL
    val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .putExtra(Intent.EXTRA_TEXT, body)
    try {
        ctx.startActivity(mail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
    }
}

private const val UPDATE_API = "https://api.github.com/repos/giftkapokola/pulse/releases?per_page=10"

/** The build number of the installed app (versionName is 1.0.<build>). */
internal fun currentBuild(ctx: android.content.Context): Int {
    val v = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { null }
    return v?.substringAfterLast('.')?.toIntOrNull() ?: 0
}

/** Newest build number among the published releases. The list is used (not /releases/latest) so builds marked as pre-release are seen too. */
internal suspend fun latestBuild(): Int? = withContext(Dispatchers.IO) {
    val conn = URL(UPDATE_API).openConnection() as HttpURLConnection
    try {
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        if (conn.responseCode !in 200..299) return@withContext null
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val arr = org.json.JSONArray(body)
        var best: Int? = null
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            if (r.optBoolean("draft")) continue
            val n = r.optString("tag_name").trimStart('v', 'V').substringAfterLast('.').toIntOrNull() ?: continue
            if (best == null || n > best) best = n
        }
        best
    } catch (e: Exception) {
        null
    } finally {
        conn.disconnect()
    }
}

private fun playingTime(ms: Long): String {
    val totalMin = ms / 60000
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "${h}h ${m}min" else "${m}min"
}

/** Pages opened from Settings go back to Settings, pages opened from About go back to About, everything else goes back to Me. */
private val SETTINGS_SUBPAGES = setOf(1, 2, 4, 5, 8, 10, 11, 12, 14, 15, 16, 17, 20, 23, 24, 25, 26, 27, 28, 29)
private val ABOUT_SUBPAGES = setOf(PAGE_ABOUT_INFO, PAGE_WHATS_NEW, PAGE_FEATURES, PAGE_OSS, PAGE_COPYRIGHT, PAGE_LEGAL)
private fun backTarget(page: Int, from: Int = 0) = when {
    from == 18 && (page == 9 || page == 10 || page == 14) -> 18 // opened from the Account page: go back there
    page in ABOUT_SUBPAGES -> 3
    page in SETTINGS_SUBPAGES -> 19
    (page == 3 || page == 9 || page == 21) && from == 19 -> 19
    else -> 0
}

@Composable
fun MeScreen(vm: PlayerVM, onBack: () -> Unit) {
    // 0 = Me, 1 = playback, 2 = equalizer, 3 = about, 4 = language, 5 = sleep timer, 6 = style, 7 = scan, 8 = hide short songs,
    // 9 = backup, 10 = stats, 11 = quotes, 12 = QuotesNova, 13 = follow, 14 = replay, 15 = font, 16 = dark theme, 17 = drive,
    // 18 = account, 19 = settings, 20 = personalization, 21 = help and feedback, 22 = audio converter,
    // 23..29 = parts of the playback options (audio quality, audio output, behaviour, crossfade and gapless, notifications,
    // lock screen, Bluetooth), 30..35 = About sub pages (see SettingsUi.kt)
    var page by rememberSaveable { mutableIntStateOf(0) }
    var from by rememberSaveable { mutableIntStateOf(0) }
    var helpTab by rememberSaveable { mutableIntStateOf(0) }
    var helpFromAbout by rememberSaveable { mutableStateOf(false) }
    fun go(p: Int) { from = page; page = p; if (p == 21) { helpTab = 0; helpFromAbout = false } }
    fun back(p: Int): Int = if (p == 21 && helpFromAbout) { helpFromAbout = false; 3 } else backTarget(p, from)
    BackHandler(enabled = page != 0) { page = back(page) }
    when (page) {
        1 -> PlaybackSettingsPage(vm, { page = back(1) })
        2 -> EqualizerPage(vm) { page = back(2) }
        3 -> AboutPage(vm, onOpen = { page = it }, onHelp = { t -> helpTab = t; helpFromAbout = true; page = 21 }) { page = back(3) }
        4 -> LanguagePage(vm) { page = back(4) }
        5 -> SleepTimerPage(vm, vm.sleepActive()) { page = back(5) }
        6 -> StylePage(vm) { page = 0 }
        7 -> ScanPage(vm) { page = 0 }
        8 -> MinDurationPage(vm) { page = back(8) }
        9 -> BackupPage(vm) { page = back(9) }
        10 -> StatsPage(vm) { page = back(10) }
        11 -> QuotesPage { page = back(11) }
        12 -> QuotesNovaSitePage { page = back(12) }
        13 -> FollowPage { page = back(13) }
        14 -> ReplayPage(vm) { page = back(14) }
        15 -> FontPage(vm) { page = back(15) }
        16 -> AppearancePage(vm) { page = back(16) }
        17 -> DrivePage(vm) { page = back(17) }
        18 -> AccountPage(vm, onBackup = { go(9) }, onReplay = { go(14) }, onStats = { go(10) }) { page = 0 }
        19 -> SettingsHubPage(vm, onOpen = { go(it) }) { page = 0 }
        20 -> PersonalizationPage(vm) { page = back(20) }
        21 -> HelpFeedbackPage(startTab = helpTab) { page = back(21) }
        22 -> ConverterPage(vm) { page = 0 }
        in 23..29 -> PlaybackSettingsPage(vm, { page = back(page) }, section = page - 22)
        PAGE_ABOUT_INFO -> AboutInfoPage { page = 3 }
        PAGE_WHATS_NEW -> WhatsNewPage { page = 3 }
        PAGE_FEATURES -> FeaturesPage { page = 3 }
        PAGE_OSS -> OpenSourcePage { page = 3 }
        PAGE_COPYRIGHT -> CopyrightPage { page = 3 }
        PAGE_LEGAL -> LegalInfoPage { page = 3 }
        else -> MeMain(vm, onBack) { go(it) }
    }
}

@Composable
private fun MeMain(vm: PlayerVM, onBack: () -> Unit, openPage: (Int) -> Unit) {
    val ctx = LocalContext.current
    val (wash, fade) = headerBrushes(vm.style)
    AccountState.ensureLoaded(ctx.applicationContext)
    val acct = AccountState.profile

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // gradient top: back, avatar, name (tap to open the account)
        Column(Modifier.fillMaxWidth().background(wash).background(fade).statusBarsPadding().padding(bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Text(stringResource(R.string.me), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
            Row(
                Modifier.fillMaxWidth().clickable { openPage(18) }.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AccountAvatar(acct, 64.dp, Modifier.border(2.dp, Color.White, CircleShape))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (acct.signedIn) acct.name else "Sign in",
                        fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (acct.signedIn) acct.email.ifEmpty { stringResource(R.string.songs_on_phone, vm.songs.size) }
                        else "Add your name and photo",
                        fontSize = 13.sp, color = Color.White.copy(alpha = 0.75f), maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.8f))
            }
        }
        Spacer(Modifier.height(12.dp))

        // playing time card
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF14040F))
                .border(1.dp, Brush.horizontalGradient(listOf(PulsePink, Color(0xFF7A3FD0))), RoundedCornerShape(16.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Text(stringResource(R.string.playing_time), fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
            Spacer(Modifier.height(4.dp))
            Text(playingTime(vm.playedMs), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = PulsePink)
        }
        Spacer(Modifier.height(12.dp))

        // three tiles
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(stringResource(R.string.style_center), Icons.Filled.Checkroom, Color(0xFF4A3550), Color(0xFFFF8A5C), Modifier.weight(1f)) { openPage(6) }
            Tile(stringResource(R.string.scan_songs), Icons.Filled.Refresh, Color(0xFF2E4A3C), Color(0xFF5CE08A), Modifier.weight(1f)) { openPage(7) }
            Tile("Convert", Icons.Filled.MusicNote, Color(0xFF2F3E55), Color(0xFF5CA8FF), Modifier.weight(1f)) { openPage(22) }
        }
        Spacer(Modifier.height(12.dp))

        // one clean card. Everything else lives under Settings.
        MenuCard {
            MenuRow("Settings", Icons.Filled.Settings) { openPage(19) }
            MenuRow(stringResource(R.string.fix_songs), Icons.Filled.Build) { FixSongsHost.open = true }
        }
        Spacer(Modifier.height(96.dp))
        Spacer(Modifier.navigationBarsPadding())
    }
}

/** Settings: one list in clear groups, same look as the About page. Everything the app can do is reachable from here. */
@Composable
private fun SettingsHubPage(vm: PlayerVM, onOpen: (Int) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var upd by remember { mutableIntStateOf(0) } // 0 none, 1 checking, 2 up to date, 3 new version, 4 error
    var latestFound by remember { mutableIntStateOf(0) }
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

    SetScaffold(
        stringResource(R.string.t_settings), onBack,
    ) {
        SetHeader("Playback")
        SetRow("Audio Quality", "Volume levelling and silence skipping.", Icons.Outlined.GraphicEq) { onOpen(23) }
        SetRow(stringResource(R.string.equalizer), "Customize your sound experience.", Icons.Outlined.Tune) { onOpen(2) }
        SetRow("Audio Output", "Headphones and Bluetooth behaviour.", Icons.Outlined.Headphones) { onOpen(24) }
        SetRow("Playback Behaviour", "Control how songs are played.", Icons.Filled.PlayCircle) { onOpen(25) }
        SetRow("Crossfade & Gapless", "Configure transitions between songs.", Icons.Outlined.QueueMusic) { onOpen(26) }
        SetRow(stringResource(R.string.sleep_timer), "Stop the music after a set time.", Icons.Outlined.Bedtime) { onOpen(5) }
        SetDivider()

        SetHeader("Music Library")
        SetRow(stringResource(R.string.scan_songs), "Find newly added songs.", Icons.Outlined.Sync) { onOpen(7) }
        SetRow("Hide Short Songs", "Skip very short audio files.", Icons.Outlined.VisibilityOff) { onOpen(8) }
        SetRow(stringResource(R.string.fix_songs), "Correct titles, artists and covers.", Icons.Outlined.Build) { FixSongsHost.open = true }
        SetRow("Audio Converter", "Save the sound of a video as audio.", Icons.Outlined.SwapHoriz) { onOpen(22) }
        LyricsDownloadRow(vm)
        SetDivider()

        SetHeader("Appearance")
        SetRow("Theme", "Choose your preferred appearance.", Icons.Outlined.Palette, value = ThemeMode.look.label) { onOpen(16) }
        SetRow("Personalization", "Player style, widget and app icon.", Icons.Outlined.Dashboard) { onOpen(20) }
        SetRow(stringResource(R.string.style_center), "Choose your header colours.", Icons.Outlined.Checkroom) { onOpen(6) }
        SetRow("Font", "Choose the app font and text size.", Icons.Outlined.TextFields) { onOpen(15) }
        SetRow(stringResource(R.string.language), "Choose the app language.", Icons.Outlined.Language) { onOpen(4) }
        SetDivider()

        SetHeader("Notifications & Controls")
        SetRow("Notifications", "Manage music notifications.", Icons.Outlined.Notifications) { onOpen(27) }
        SetRow("Lock Screen Controls", "Control music from your lock screen.", Icons.Outlined.Lock) { onOpen(28) }
        SetRow("Bluetooth Controls", "Manage supported Bluetooth controls.", Icons.Outlined.Bluetooth) { onOpen(29) }
        SetDivider()

        SetHeader("Storage & Data")
        SetRow("Backup and Restore", "Save and bring back your playlists and settings.", Icons.Outlined.Backup) { onOpen(9) }
        SetRow("Google Drive (optional)", "Back up to your own Google Drive.", Icons.Outlined.Cloud) { onOpen(17) }
        SetRow(stringResource(R.string.app_settings), "Permissions, storage and battery in Android.", Icons.Outlined.Storage) {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
        }
        SetDivider()

        SetHeader("Insights")
        SetRow("Pulse Replay", "Replay your listening highlights.", Icons.Outlined.Replay) { onOpen(14) }
        SetRow("Listening Stats", "See how much you listen.", Icons.Outlined.BarChart) { onOpen(10) }
        SetDivider()

        SetHeader("Account & More")
        SetRow("Account", if (acct.signedIn) acct.name else "Add your name and photo.", Icons.Outlined.AccountCircle) { onOpen(18) }
        SetRow("Daily Quote and Widget", "Quotes on your home screen.", Icons.Outlined.FormatQuote) { onOpen(11) }
        SetRow("QuotesNova Website", "Explore quotes, books and community.", Icons.Outlined.Public) { onOpen(12) }
        SetRow("Check for Updates", "See if a newer version is available.", Icons.Outlined.SystemUpdate) { checkUpdates() }
        SetDivider()

        SetHeader("About & Support")
        SetRow("About Pulse", "Application information and legal pages.", Icons.Outlined.Info) { onOpen(3) }
        SetRow("Share Pulse", "Tell a friend about Pulse Music.", Icons.Outlined.Share) { shareApp(ctx) }
        SetRow("Follow Us", "Our music and social pages.", Icons.Outlined.FavoriteBorder) { onOpen(13) }
        SetRow("Privacy Policy", "How we handle your information.", Icons.Outlined.VerifiedUser) { openUrl(ctx, PULSE_PRIVACY_URL) }
        SetRow("Terms & Conditions", "Terms governing application usage.", Icons.Outlined.Description) { openUrl(ctx, PULSE_TERMS_URL) }
        SetRow("Help & Feedback", "Get assistance or send feedback.", Icons.Outlined.ChatBubbleOutline) { onOpen(21) }
        SetDivider()

        Column(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Pulse Music \u00B7 Version $version", fontSize = 15.sp, color = Color.White.copy(alpha = 0.5f))
            Spacer(Modifier.height(4.dp))
            Text("Your Music. Your Experience.", fontSize = 15.sp, color = Color.White.copy(alpha = 0.5f))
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

@Composable
private fun Tile(label: String, icon: ImageVector, bg: Color, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.height(92.dp).clip(RoundedCornerShape(16.dp)).background(bg).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(32.dp))
        Spacer(Modifier.height(8.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1, textAlign = TextAlign.Center)
    }
}

@Composable
private fun MenuRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Normal, color = Color.White)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(20.dp))
    }
}

/** A clean list row: just the text and an arrow. No icon, no card. Used on the pages after Me. */
@Composable
private fun PlainRow(label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Normal, color = Color.White)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(22.dp))
    }
}

/** Switch for downloading the lyrics of the whole library in the background. */
@Composable
private fun LyricsDownloadRow(vm: PlayerVM) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(AutoLyrics.enabled(ctx)) }
    SetSwitchRow(
        stringResource(R.string.t_download_all_lyrics),
        if (AutoLyrics.status.isNotEmpty()) AutoLyrics.status else "Saved on the phone before you play a song. Uses internet.",
        Icons.Outlined.Subtitles, on
    ) { v ->
        on = v
        AutoLyrics.setEnabled(ctx, v)
        if (v) vm.startLyricsDownload()
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, Modifier.padding(start = 32.dp, top = 14.dp, bottom = 6.dp),
        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.5f)
    )
}

/** A small grey title above a rounded card, so the long settings list reads in clear groups. */
@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        title, Modifier.padding(start = 28.dp, top = 16.dp, bottom = 8.dp),
        fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.55f)
    )
    MenuCard(content)
}

@Composable
private fun MenuCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp))
            .background(AppCard).padding(vertical = 4.dp),
        content = content
    )
}

@Composable
private fun FollowPage(onBack: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(stringResource(R.string.t_follow_us), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
            SocialLinks.filter { it.second.isNotBlank() }.forEach { (label, url, _) ->
                PlainRow(label) { openUrl(ctx, url) }
            }
            Spacer(Modifier.height(24.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun QuotesNovaSitePage(onBack: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text("QuotesNova", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
            Text(
                "These open quotesnova.com in your browser.",
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp), fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f)
            )
            Spacer(Modifier.height(6.dp))
            QuotesNovaLinks.forEach { (label, url, _) -> PlainRow(label) { openUrl(ctx, url) } }
            Spacer(Modifier.height(24.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun QuotesPage(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var notify by remember { mutableStateOf(QuoteSettings.notifyEnabled(ctx)) }
    var hour by remember { mutableIntStateOf(QuoteSettings.hour(ctx)) }
    var minute by remember { mutableIntStateOf(QuoteSettings.minute(ctx)) }
    var onPlayer by remember { mutableStateOf(QuoteSettings.showOnPlayer(ctx)) }
    val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }
    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(stringResource(R.string.t_quotes), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.t_daily_quote_notif), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Color.White)
                    Text(stringResource(R.string.t_daily_quote_notif_sub), fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f))
                }
                Switch(
                    checked = notify,
                    onCheckedChange = {
                        notify = it
                        QuoteSettings.setNotify(ctx, it)
                        QuoteReminder.schedule(ctx)
                        if (it && android.os.Build.VERSION.SDK_INT >= 33) askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = PulsePink, checkedThumbColor = Color.White)
                )
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AppCard)
                    .clickable {
                        android.app.TimePickerDialog(ctx, { _, h, m ->
                            hour = h; minute = m
                            QuoteSettings.setTime(ctx, h, m)
                            QuoteReminder.schedule(ctx)
                        }, hour, minute, true).show()
                    }
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.t_time), Modifier.weight(1f), fontSize = 17.sp, color = Color.White)
                Text(String.format("%02d:%02d", hour, minute), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = PulsePink)
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.t_quote_on_player), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Color.White)
                    Text(stringResource(R.string.t_quote_on_player_sub), fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f))
                }
                Switch(
                    checked = onPlayer,
                    onCheckedChange = { onPlayer = it; QuoteSettings.setShowOnPlayer(ctx, it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = PulsePink, checkedThumbColor = Color.White)
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "Widget: press and hold an empty spot on your home screen, tap Widgets, and choose the Pulse Music quote widget.",
                fontSize = 14.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.6f)
            )
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun StylePage(vm: PlayerVM, onBack: () -> Unit) {
    var downloading by remember { mutableStateOf(false) }
    var themeMsg by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    if (creating) CreateThemeDialog(vm) { creating = false }
    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(stringResource(R.string.personalization), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Column(Modifier.padding(start = 20.dp, top = 14.dp)) {
            Text(stringResource(R.string.theme), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(4.dp))
            Box(Modifier.width(26.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White))
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.t_colors_from_cover), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White)
                    Text(stringResource(R.string.t_colors_from_cover_sub), fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f))
                }
                Switch(
                    checked = vm.coverHeader, onCheckedChange = { vm.chooseCoverHeader(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = PulsePink, checkedThumbColor = Color.White)
                )
            }
            // get more themes / make your own
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        downloading = true; themeMsg = ""
                        vm.downloadThemes { n ->
                            downloading = false
                            themeMsg = if (n != null) "Downloaded $n themes." else "Could not download. Check your internet."
                        }
                    },
                    enabled = !downloading, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = PulsePink)
                ) { Text(if (downloading) "Downloading..." else "Get online themes", color = Color.White, fontSize = 13.sp) }
                Button(onClick = { creating = true }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.t_make_your_own), fontSize = 13.sp) }
            }
            if (themeMsg.isNotEmpty()) Text(themeMsg, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            Spacer(Modifier.height(10.dp))

            val all = HeaderStyles.withIndex().toList()
            listOf(2 to "My themes", 1 to "Online themes", 0 to "Built-in").forEach { (src, title) ->
                val group = all.filter { it.value.source == src }
                if (group.isNotEmpty()) {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(bottom = 10.dp))
                    group.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { (i, st) ->
                                Column(Modifier.weight(1f).clickable { vm.chooseStyle(i) }) {
                                    Box(
                                        Modifier.fillMaxWidth().height(if (src == 0) 190.dp else 140.dp).clip(RoundedCornerShape(14.dp))
                                            .background(Brush.linearGradient(st.colors))
                                            .border(if (vm.style == i) 2.dp else 0.dp, if (vm.style == i) PulsePink else Color.Transparent, RoundedCornerShape(14.dp)),
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        if (src == 2) {
                                            IconButton(onClick = { vm.deleteTheme(st.name) }, modifier = Modifier.align(Alignment.TopEnd).size(34.dp)) {
                                                Icon(Icons.Filled.Close, "Delete theme", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Box(Modifier.padding(bottom = 12.dp).size(26.dp).clip(CircleShape).background(if (vm.style == i) PulsePink else Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                                            if (vm.style == i) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(st.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun ScanPage(vm: PlayerVM, onBack: () -> Unit) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refresh(); started = true }
    val scanning = !started || vm.loading
    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(stringResource(R.string.scan_songs), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            if (scanning) {
                CircularProgressIndicator(color = PulsePink, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(24.dp))
                Text(stringResource(R.string.scanning), fontSize = 17.sp, color = Color.White, textAlign = TextAlign.Center)
            } else {
                Box(Modifier.size(72.dp).clip(CircleShape).background(PulsePink), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(40.dp))
                }
                Spacer(Modifier.height(24.dp))
                Text(stringResource(R.string.songs_found, vm.songs.size), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.library_uptodate), fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f))
                Spacer(Modifier.height(28.dp))
                Button(onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = PulsePink)) { Text(stringResource(R.string.done), color = Color.White) }
            }
        }
    }
}

@Composable
private fun MinDurationPage(vm: PlayerVM, onBack: () -> Unit) {
    fun label(sec: Int) = if (sec < 60) "$sec seconds" else if (sec % 60 == 0) "${sec / 60} min" else "${sec / 60} min ${sec % 60} s"
    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(stringResource(R.string.t_hide_short), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Text(
            "Songs shorter than this are hidden from all lists. Your files are not touched.",
            Modifier.padding(horizontal = 20.dp, vertical = 12.dp), fontSize = 15.sp, lineHeight = 21.sp, color = Color.White.copy(alpha = 0.6f)
        )
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            MinDuration.options.forEach { sec ->
                val selected = vm.minDurationSec == sec
                Row(
                    Modifier.fillMaxWidth().clickable { vm.chooseMinDuration(sec) }.padding(horizontal = 22.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (sec == MinDuration.DEFAULT_SEC) label(sec) + " (default)" else label(sec),
                        Modifier.weight(1f), fontSize = 17.sp, color = if (selected) PulsePink else Color.White
                    )
                    if (selected) Icon(Icons.Filled.Check, null, tint = PulsePink, modifier = Modifier.size(22.dp))
                }
            }
            Text(
                stringResource(R.string.songs_on_phone, vm.songs.size),
                Modifier.padding(horizontal = 22.dp, vertical = 16.dp), fontSize = 14.sp, color = Color.White.copy(alpha = 0.5f)
            )
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun BackupPage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var message by remember { mutableStateOf("") }
    val export = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            message = try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(vm.exportBackup().toByteArray()) }
                "Backup saved."
            } catch (t: Throwable) { "Could not save the backup." }
        }
    }
    val import = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            message = try {
                val text = ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes()) } ?: ""
                if (vm.importBackup(text)) "Backup restored." else "That file is not a Pulse backup."
            } catch (t: Throwable) { "Could not read the file." }
        }
    }
    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(stringResource(R.string.t_backup_restore), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Text(
            "Saves your playlists, song fixes, play counts, favorites and history in one file. Restoring replaces what is on this phone now. Custom cover pictures are not included.",
            Modifier.padding(horizontal = 20.dp, vertical = 12.dp), fontSize = 15.sp, lineHeight = 21.sp, color = Color.White.copy(alpha = 0.6f)
        )
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { export.launch("pulse-backup.json") }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = PulsePink)) {
                Text(stringResource(R.string.t_save_backup_file), color = Color.White)
            }
            Button(onClick = { import.launch(arrayOf("application/json", "text/plain", "*/*")) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.t_restore_from_file))
            }
            if (message.isNotEmpty()) Text(message, color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp)
        }
    }
}

@Composable
private fun StatsPage(vm: PlayerVM, onBack: () -> Unit) {
    val week = vm.lastWeek()
    val weekTotal = week.sumOf { it.second }
    val maxDay = (week.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    val topSongs = vm.songs.filter { (vm.playCounts[it.key] ?: 0) > 0 }.sortedByDescending { vm.playCounts[it.key] ?: 0 }.take(5)
    val topArtists = vm.songs.filter { (vm.playCounts[it.key] ?: 0) > 0 }
        .groupBy { it.artist }.map { (a, l) -> a to l.sumOf { vm.playCounts[it.key] ?: 0 } }
        .sortedByDescending { it.second }.take(5)
    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(stringResource(R.string.t_listening_stats), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppCard).padding(18.dp)) {
                Text(stringResource(R.string.t_last_7_days), fontSize = 15.sp, color = Color.White.copy(alpha = 0.6f))
                Text(playingTime(weekTotal), fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = PulsePink)
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth().height(130.dp), verticalAlignment = Alignment.Bottom) {
                    week.forEach { (day, ms) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                            Box(Modifier.width(18.dp).height(maxOf(3f, 100f * ms / maxDay).dp).clip(RoundedCornerShape(4.dp)).background(PulsePink))
                            Spacer(Modifier.height(4.dp))
                            Text(day, fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f))
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(stringResource(R.string.t_top_songs), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            if (topSongs.isEmpty()) Text(stringResource(R.string.t_play_some_music), color = Color.White.copy(alpha = 0.55f), fontSize = 14.sp)
            topSongs.forEachIndexed { i, s ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", Modifier.width(26.dp), color = Color.White.copy(alpha = 0.5f), fontSize = 16.sp)
                    Art(s.artUri, Modifier.size(44.dp), 8.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, maxLines = 1, color = Color.White, fontSize = 15.sp, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(s.artist, maxLines = 1, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    Text("${vm.playCounts[s.key] ?: 0}\u00D7", color = PulsePink, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(stringResource(R.string.t_top_artists), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            topArtists.forEachIndexed { i, (name, n) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", Modifier.width(26.dp), color = Color.White.copy(alpha = 0.5f), fontSize = 16.sp)
                    Text(name, Modifier.weight(1f), maxLines = 1, color = Color.White, fontSize = 15.sp, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("$n plays", color = PulsePink, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(24.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

private val SwatchColors = listOf(
    0xFFFF2D78, 0xFFE5235A, 0xFFE8731A, 0xFFF5B335, 0xFFB8C21A, 0xFF2FA862,
    0xFF127A6A, 0xFF16A6C9, 0xFF2F6BE0, 0xFF5A2FC0, 0xFF7A1FB8, 0xFFD1239E,
    0xFFFF8A5C, 0xFFFFC857, 0xFF7ED957, 0xFF4DD0C8, 0xFF5CA8FF, 0xFF8F7CFF,
    0xFFB06CFF, 0xFFFF7EB6, 0xFF4A5568, 0xFF2D3748, 0xFF1A202C, 0xFF000000
).map { Color(it) }

/** Pick 3 colors and a name: the theme is saved on the phone. A dark end color is added so the header fades nicely. */
@Composable
private fun CreateThemeDialog(vm: PlayerVM, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var slot by remember { mutableIntStateOf(0) }
    var colors by remember { mutableStateOf(listOf(Color(0xFFFF5C8A), Color(0xFF7A1FB8), Color(0xFF2E1065))) }
    fun full(): List<Color> {
        val last = colors.last()
        return colors + Color(last.red * 0.35f, last.green * 0.35f, last.blue * 0.35f)
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.t_make_own_theme)) },
        text = {
            Column {
                Box(Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(full())))
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    colors.forEachIndexed { i, c ->
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(c)
                                .border(if (slot == i) 3.dp else 1.dp, if (slot == i) Color.White else Color.White.copy(alpha = 0.3f), CircleShape)
                                .clickable { slot = i }
                        )
                    }
                    Text(stringResource(R.string.t_tap_circle_color), fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f))
                }
                Spacer(Modifier.height(10.dp))
                SwatchColors.chunked(6).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                        row.forEach { c ->
                            Box(Modifier.size(32.dp).clip(CircleShape).background(c).border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                                .clickable { colors = colors.toMutableList().also { it[slot] = c } })
                        }
                    }
                }
                androidx.compose.material3.OutlinedTextField(
                    value = name, onValueChange = { name = it; error = "" }, singleLine = true, placeholder = { Text(stringResource(R.string.t_theme_name)) }
                )
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (vm.createTheme(name, full())) onDone() else error = "Enter a name that is not used yet." }) { Text(stringResource(R.string.t_save)) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.t_cancel)) } }
    )
}
