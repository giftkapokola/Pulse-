package com.pulse.music

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Copyright
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// =====================================================================================================
// Shared pieces for the Settings and About pages: a dark page, big title, small CAPS section names,
// outline icons, a title with a grey line under it, and a thin arrow on the right.
// The font is not set here, so the font picked in Settings > Font applies to all of it.
// =====================================================================================================

internal const val PULSE_SITE = "https://www.quotesnova.com/page/pulse"
internal const val PULSE_PRIVACY_URL = "https://privacy.pulsemusic.quotesnova.com"
internal const val PULSE_TERMS_URL = "https://terms.pulsemusic.quotesnova.com"

private val SetGrey = Color.White.copy(alpha = 0.6f)
private val SetLine = Color.White.copy(alpha = 0.12f)

/** Page with a back arrow, a big title, an optional 3-dot menu, a grey line, then the content. */
@Composable
internal fun SetScaffold(
    title: String,
    onBack: () -> Unit,
    menu: List<Pair<String, () -> Unit>> = emptyList(),
    content: @Composable ColumnScope.() -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(title, Modifier.weight(1f).padding(start = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
            if (menu.isNotEmpty()) {
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Color.White) }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        menu.forEach { (label, action) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { menuOpen = false; action() })
                        }
                    }
                }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 28.dp), color = SetLine)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            content()
            Spacer(Modifier.height(96.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
internal fun SetHeader(text: String) {
    Text(
        text.uppercase(), Modifier.padding(start = 28.dp, end = 28.dp, top = 18.dp, bottom = 6.dp),
        fontSize = 13.sp, fontWeight = FontWeight.Normal, color = Color.White.copy(alpha = 0.55f)
    )
}

@Composable
internal fun SetDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 28.dp, vertical = 10.dp), color = SetLine)
}

@Composable
private fun SetIcon(icon: ImageVector?, iconRes: Int?) {
    Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
        if (iconRes != null) Icon(painterResource(iconRes), null, tint = Color.White, modifier = Modifier.size(22.dp))
        else if (icon != null) Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

/**
 * One settings row: outline icon, title, grey line of help text, and on the right an optional value
 * (like "Dark") plus an arrow, or an "open in browser" icon when [external] is true.
 */
@Composable
internal fun SetRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconRes: Int? = null,
    value: String? = null,
    external: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 28.dp, end = 24.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SetIcon(icon, iconRes)
        Spacer(Modifier.width(2.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Normal, color = Color.White)
            if (!subtitle.isNullOrEmpty()) Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = SetGrey)
        }
        if (!value.isNullOrEmpty()) {
            Text(value, fontSize = 13.sp, color = SetGrey)
            Spacer(Modifier.width(4.dp))
        }
        if (external) Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
        else Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(26.dp))
    }
}

/** Same look as [SetRow] but with an on/off switch on the right. */
@Composable
internal fun SetSwitchRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(start = 28.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SetIcon(icon, null)
        Spacer(Modifier.width(2.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Normal, color = Color.White)
            if (!subtitle.isNullOrEmpty()) Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = SetGrey)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = PulsePink, checkedThumbColor = Color.White)
        )
    }
}

// ---- About -------------------------------------------------------------------------------------------

// Pages that About opens (numbers are the page numbers used by MeScreen in Me.kt).
internal const val PAGE_ABOUT_INFO = 30
internal const val PAGE_WHATS_NEW = 31
internal const val PAGE_FEATURES = 32
internal const val PAGE_OSS = 33
internal const val PAGE_COPYRIGHT = 34
internal const val PAGE_LEGAL = 35

private fun versionName(ctx: android.content.Context): String =
    try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (t: Throwable) { "" }

/** The About page. [onOpen] opens an info page, [onHelp] opens Help and feedback on tab 0 (FAQ) or 1 (Feedback). */
@Composable
fun AboutPage(vm: PlayerVM, onOpen: (Int) -> Unit, onHelp: (Int) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val version = versionName(ctx)
    var buildInfo by remember { mutableStateOf(false) }
    val glow = Color(0xFF9B5CFF)
    // Privacy Policy / Terms open here, inside the app, showing the same page as the website.
    var web by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    web?.let { (t, u) ->
        WebPage(t, u) { web = null }
        return
    }

    SetScaffold(
        "About Pulse", onBack
    ) {
        // header: icon, name, tagline, version pill, short description
        Column(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(68.dp).clip(RoundedCornerShape(18.dp))
                    .background(Brush.radialGradient(listOf(glow.copy(alpha = 0.30f), Color(0xFF1B1B1B)))),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.Image(painterResource(R.mipmap.ic_launcher_foreground), null, Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(18.dp))
            Text("Pulse Music", fontSize = 30.sp, fontWeight = FontWeight.Normal, color = Color.White)
            Spacer(Modifier.height(8.dp))
            Text("YOUR MUSIC. YOUR EXPERIENCE.", fontSize = 14.sp, color = SetGrey)
            Spacer(Modifier.height(12.dp))
            Text(
                "Version $version", Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF262626)).padding(horizontal = 16.dp, vertical = 6.dp),
                fontSize = 15.sp, fontWeight = FontWeight.Normal, color = Color.White
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "A modern music player built to bring your music experience together in one place.",
                Modifier.padding(horizontal = 40.dp), fontSize = 17.sp, lineHeight = 24.sp, textAlign = TextAlign.Center,
                color = Color.White.copy(alpha = 0.8f)
            )
        }
        SetDivider()

        SetHeader("Application")
        SetRow("About Pulse", "Learn more about our application.", Icons.Outlined.Info) { onOpen(PAGE_ABOUT_INFO) }
        SetRow("What's New", "Explore the latest updates and improvements.", Icons.Outlined.AutoAwesome) { onOpen(PAGE_WHATS_NEW) }
        SetRow("App Features", "Discover what Pulse Music offers.", Icons.Outlined.Layers) { onOpen(PAGE_FEATURES) }
        SetRow("Open Source Licenses", "Third-party libraries and acknowledgements.", Icons.Outlined.Code) { onOpen(PAGE_OSS) }
        SetDivider()

        SetHeader("Website")
        SetRow("Official Website", "Visit the Pulse Music website.", Icons.Outlined.Public, external = true) { openUrl(ctx, PULSE_SITE) }
        SetDivider()

        SetHeader("Legal")
        SetRow("Privacy Policy", "How we collect, use and protect information.", Icons.Outlined.VerifiedUser) { web = "Privacy Policy" to PULSE_PRIVACY_URL }
        SetRow("Terms & Conditions", "Rules and conditions for using Pulse.", Icons.Outlined.Description) { web = "Terms & Conditions" to PULSE_TERMS_URL }
        SetRow("Copyright Notice", "Intellectual property and content rights.", Icons.Outlined.Copyright) { onOpen(PAGE_COPYRIGHT) }
        SetRow("Licenses & Legal Information", "Legal notices and third-party licenses.", Icons.Outlined.Gavel) { onOpen(PAGE_LEGAL) }
        SetDivider()

        SetHeader("Support")
        SetRow("Help & Feedback", "Get assistance or send feedback.", Icons.AutoMirrored.Outlined.HelpOutline) { onHelp(0) }
        SetDivider()

        // footer
        Column(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Made with care for music lovers.", fontSize = 16.sp, color = SetGrey)
            Spacer(Modifier.height(6.dp))
            Text("\u00A9 2026 Pulse Music. All rights reserved.", fontSize = 14.sp, color = Color.White.copy(alpha = 0.45f))
            Spacer(Modifier.height(4.dp))
            Row {
                Text("Version $version \u00B7 ", fontSize = 14.sp, color = Color.White.copy(alpha = 0.45f))
                Text(
                    "Build information", Modifier.clickable { buildInfo = true },
                    fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f)
                )
            }
        }
    }

    if (buildInfo) {
        AlertDialog(
            onDismissRequest = { buildInfo = false },
            title = { Text("Build information") },
            text = {
                Text(
                    "Pulse Music $version\nPackage: ${ctx.packageName}\nAndroid ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})\nDevice: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
                )
            },
            confirmButton = { TextButton(onClick = { buildInfo = false }) { Text("OK") } }
        )
    }
}

// ---- Info pages (plain text) -------------------------------------------------------------------------

/** A page of headings with paragraphs under them. Used for the About sub pages. */
@Composable
private fun InfoPage(
    title: String,
    onBack: () -> Unit,
    parts: List<Pair<String, String>>,
    extra: @Composable ColumnScope.() -> Unit = {}
) {
    SetScaffold(title, onBack) {
        Column(Modifier.padding(horizontal = 28.dp, vertical = 8.dp)) {
            parts.forEach { (head, body) ->
                if (head.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Text(head, fontSize = 18.sp, fontWeight = FontWeight.Normal, color = Color.White)
                    Spacer(Modifier.height(6.dp))
                }
                Text(body, fontSize = 15.sp, lineHeight = 22.sp, color = Color.White.copy(alpha = 0.75f))
            }
        }
        extra()
    }
}

/** About Pulse: the full text of assets/about-pulse, shown like the font licenses. */
@Composable
fun AboutInfoPage(onBack: () -> Unit) = TextFilePage("About Pulse", "about-pulse", monospace = false, onBack = onBack)

@Composable
fun WhatsNewPage(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var notes by remember { mutableStateOf(ReleaseNotes.cached(ctx)) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        ReleaseNotes.refresh(ctx)?.let { notes = it }
    }
    val n = notes
    val parts: List<Pair<String, String>> = if (n != null) {
        listOf("" to "Installed version ${versionName(ctx)}", "" to "Latest release: ${n.first}") + ReleaseNotes.sections(n.second)
    } else {
        // no release notes downloaded yet (first start offline): show the built-in summary
        listOf(
            "" to "Version ${versionName(ctx)}",
            "A new Settings and About" to "Settings is now grouped into Playback, Music Library, Appearance, Notifications & Controls, Storage & Data and About & Support. About has a clear list of links, legal pages and support.",
            "Sound" to "Crossfade, gapless playback, volume levelling, skip silence and an equalizer with sound effects and presets.",
            "Library" to "Fix songs (titles, artists and covers), tag editing, hide short songs, smart playlists and a video-to-audio converter.",
            "Personalise" to "Player styles, widgets, app icon colours, themes and fonts.",
            "Backup" to "Backup and restore on the phone, and optional Google Drive backup.",
            "" to "Connect to the internet and open this page again to see the notes for the newest release."
        )
    }
    InfoPage("What's New", onBack, parts)
}

@Composable
fun FeaturesPage(onBack: () -> Unit) = InfoPage(
    "App Features", onBack, listOf(
        "Playback" to "Play, pause, previous, next, seek, shuffle and repeat. A queue that is kept with your last position. Sleep timer. A-B loop. Crossfade and gapless playback. Continues with the screen off.",
        "Sound" to "Equalizer, bass boost, surround, reverb and one-tap sound looks. Volume levelling and skip silence.",
        "Library" to "Songs, albums, artists, genres and playlists with search. Smart playlists that fill themselves from rules. Hide short songs. Scan for new songs.",
        "Lyrics" to "Synced and plain lyrics, saved on the phone so they work offline afterwards.",
        "Tools" to "Fix songs, tag editor, and a converter that saves the sound of a video as an audio file.",
        "Insights" to "Pulse Replay and listening stats.",
        "Personalisation" to "Player styles, home screen widgets, app icon colours, themes, fonts and the Style Center.",
        "Controls" to "Notification and lock screen controls, Bluetooth and headset buttons, and optional new-song notifications.",
        "Backup" to "Backup and restore, plus optional Google Drive backup."
    )
)

@Composable
fun OpenSourcePage(onBack: () -> Unit) {
    var fontTexts by rememberSaveable { mutableStateOf(false) }
    if (fontTexts) {
        FontLicensesPage { fontTexts = false }
        return
    }
    InfoPage(
        "Open Source Licenses", onBack, listOf(
            "" to "Pulse Music is built with the open-source software below. Thank you to everyone who makes it.",
            "Libraries" to "AndroidX Media3 (ExoPlayer, Session, Common) - Apache License 2.0\nAndroidX Core, Activity, Lifecycle - Apache License 2.0\nJetpack Compose and Material 3 and Material icons - Apache License 2.0\nCoil - Apache License 2.0\nGoogle Play services Auth, Credentials and Google ID - Google APIs terms\njaudiotagger - GNU LGPL 2.1 or later",
            "Fonts" to "Inter, Poppins, Fira Sans, Crimson Text, Anonymous Pro, Comic Relief, Bitter, DM Sans, Lora, Montserrat, Open Sans, Roboto and Source Sans 3 - SIL Open Font License 1.1",
            "Lyrics" to "Lyrics are looked up from LRCLIB, a free community lyrics service, only when you open the lyrics screen or switch on lyrics download."
        )
    ) {
        Spacer(Modifier.height(10.dp))
        SetRow("Font licenses", "Full license text for every bundled font.", Icons.Outlined.Description) { fontTexts = true }
        Column(Modifier.padding(horizontal = 28.dp, vertical = 8.dp)) {
            Text(
                "The full text of each library license is available from the project that publishes it.",
                fontSize = 15.sp, lineHeight = 22.sp, color = Color.White.copy(alpha = 0.75f)
            )
        }
    }
}

/** Shows assets/font-licenses: the copyright notice and SIL Open Font License text for each bundled font. */
@Composable
private fun FontLicensesPage(onBack: () -> Unit) {
    // Back goes to Open Source Licenses, not all the way out of About.
    BackHandler(onBack = onBack)
    TextFilePage("Font licenses", "font-licenses", monospace = true, onBack = onBack)
}

/** A full-text page that shows a text file from app/src/main/assets. */
@Composable
private fun TextFilePage(title: String, asset: String, monospace: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val text = remember(asset) {
        try {
            ctx.assets.open(asset).bufferedReader().use { it.readText() }
        } catch (t: Throwable) {
            "This page could not be opened."
        }
    }
    SetScaffold(title, onBack) {
        SelectionContainer {
            Text(
                text, Modifier.padding(horizontal = if (monospace) 20.dp else 28.dp, vertical = 14.dp),
                fontSize = if (monospace) 12.sp else 15.sp,
                lineHeight = if (monospace) 17.sp else 22.sp,
                fontFamily = if (monospace) FontFamily.Monospace else null,
                color = Color.White.copy(alpha = if (monospace) 0.8f else 0.85f)
            )
        }
    }
}

/**
 * Shows a page of the Pulse website inside the app (Privacy Policy, Terms), so the app always shows
 * exactly what the website says. Links to other sites and email links open outside the app.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebPage(title: String, url: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val host = remember(url) { Uri.parse(url).host ?: "" }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    // Back steps back inside the page first, then closes it.
    BackHandler { val w = webView; if (w != null && w.canGoBack()) w.goBack() else onBack() }

    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(title, Modifier.weight(1f).padding(start = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
            IconButton(onClick = { openUrl(ctx, url) }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open in browser", tint = Color.White) }
        }
        HorizontalDivider(Modifier.padding(horizontal = 28.dp), color = SetLine)
        Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    WebView(c).apply {
                        setBackgroundColor(android.graphics.Color.parseColor("#121212"))
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val u = request.url
                                val web = u.scheme == "https" || u.scheme == "http"
                                // the page's own site (and its redirects) stay inside; anything else opens outside
                                val same = web && (u.host == host || request.isRedirect)
                                if (!same) openUrl(c, u.toString())
                                return !same
                            }
                            override fun onPageStarted(view: WebView, u: String?, favicon: android.graphics.Bitmap?) { loading = true; failed = false }
                            override fun onPageFinished(view: WebView, u: String?) { loading = false }
                            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                if (request.isForMainFrame) { failed = true; loading = false }
                            }
                        }
                        loadUrl(url)
                        webView = this
                    }
                },
                onRelease = { it.destroy() }
            )
            if (loading && !failed) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            }
            if (failed) {
                Column(
                    Modifier.fillMaxSize().background(AppBg).padding(32.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Could not load this page", fontSize = 18.sp, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Connect to the internet and try again. This page is the same as the one on our website.",
                        fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center, color = SetGrey
                    )
                    Spacer(Modifier.height(16.dp))
                    TextButton(onClick = { failed = false; loading = true; webView?.reload() }) { Text("Try again") }
                }
            }
        }
    }
}

@Composable
fun CopyrightPage(onBack: () -> Unit) = InfoPage(
    "Copyright Notice", onBack, listOf(
        "" to "\u00A9 2026 Pulse Music. All rights reserved.",
        "The app" to "The Pulse Music name, logo, design and app code belong to their owners and may not be copied or sold without permission.",
        "Your music" to "The songs on your phone belong to their artists and rights holders. Pulse only plays files you already have and never uploads them. Backup files hold your playlists and settings, not your music.",
        "Third-party content" to "Lyrics, covers and song details come from third-party services and belong to their owners.",
        "Reporting a problem" to "If you think something in Pulse breaks your rights, email $FEEDBACK_EMAIL with the details."
    )
)

@Composable
fun LegalInfoPage(onBack: () -> Unit) {
    var web by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    web?.let { (t, u) ->
        WebPage(t, u) { web = null }
        return
    }
    SetScaffold("Licenses & Legal Information", onBack) {
        Column(Modifier.padding(top = 8.dp)) {
            SetRow("Privacy Policy", "How we collect, use and protect information.", Icons.Outlined.VerifiedUser) { web = "Privacy Policy" to PULSE_PRIVACY_URL }
            SetRow("Terms & Conditions", "Rules and conditions for using Pulse.", Icons.Outlined.Description) { web = "Terms & Conditions" to PULSE_TERMS_URL }
        }
        Column(Modifier.padding(horizontal = 28.dp, vertical = 8.dp)) {
            Spacer(Modifier.height(14.dp))
            Text("Notices", fontSize = 18.sp, fontWeight = FontWeight.Normal, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text(
                "Pulse Music is provided as it is, without warranty. Android, Google, Google Drive and other names are trademarks of their owners and are used only to say what Pulse works with. Open-source libraries and fonts are listed under Open Source Licenses.",
                fontSize = 15.sp, lineHeight = 22.sp, color = Color.White.copy(alpha = 0.75f)
            )
        }
    }
}
