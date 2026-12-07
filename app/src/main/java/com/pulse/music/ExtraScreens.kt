package com.pulse.music

import androidx.compose.ui.res.stringResource
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/** Hides (or shows) the system navigation bar. Swiping from the bottom brings it back for a moment. */
fun applyNavBar(view: View, hide: Boolean) {
    var c: Context = view.context
    while (c is ContextWrapper && c !is Activity) c = c.baseContext
    val w = (c as? Activity)?.window ?: return
    val ctl = WindowCompat.getInsetsController(w, view)
    if (hide) {
        ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctl.hide(WindowInsetsCompat.Type.navigationBars())
    } else {
        ctl.show(WindowInsetsCompat.Type.navigationBars())
    }
}

// ---- shared page pieces --------------------------------------------------------------------------------

@Composable
internal fun PageFrame(vm: PlayerVM, title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val (wash, fade) = headerBrushes(vm.style)
    Column(Modifier.fillMaxSize().background(AppBg)) {
        Row(
            Modifier.fillMaxWidth().background(wash).background(fade).statusBarsPadding().padding(start = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(top = 8.dp),
            content = {
                content()
                Spacer(Modifier.height(24.dp))
                Spacer(Modifier.navigationBarsPadding())
            }
        )
    }
}

@Composable
internal fun PageCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(AppCard).padding(horizontal = 18.dp, vertical = 8.dp),
        content = content
    )
}

private val HairLine = Color.White.copy(alpha = 0.08f)

@Composable
private fun pinkSlider() = SliderDefaults.colors(
    thumbColor = PulsePink, activeTrackColor = PulsePink, inactiveTrackColor = Color.White.copy(alpha = 0.2f),
    disabledThumbColor = Color.Gray, disabledActiveTrackColor = Color.Gray, disabledInactiveTrackColor = Color.White.copy(alpha = 0.1f)
)

@Composable
private fun pinkSwitch() = SwitchDefaults.colors(checkedTrackColor = PulsePink, checkedThumbColor = Color.White)

/** A slider that sends its value to the player while you drag, and follows the player's value otherwise. */
@Composable
private fun LiveSlider(value: Int, max: Int, enabled: Boolean, steps: Int = 0, onValue: (Int) -> Unit) {
    var v by remember { mutableFloatStateOf(value.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(value) { if (!dragging) v = value.toFloat() }
    Slider(
        value = v,
        onValueChange = { dragging = true; v = it; onValue(it.roundToInt()) },
        onValueChangeFinished = { dragging = false; onValue(v.roundToInt()) },
        valueRange = 0f..max.toFloat(), steps = steps, enabled = enabled, colors = pinkSlider()
    )
}

@Composable
private fun SwitchRow(title: String, body: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(body, color = Color.Gray, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 3.dp, end = 12.dp))
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled, colors = pinkSwitch())
    }
}

// ---- settings ------------------------------------------------------------------------------------------

@Composable
fun PlaybackSettingsPage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val ex = vm.extras
    val xfade = ex.getInt("fx_xfade", 0)

    val pm = remember { ctx.getSystemService(Context.POWER_SERVICE) as PowerManager }
    var unrestricted by remember { mutableStateOf(pm.isIgnoringBatteryOptimizations(ctx.packageName)) }
    LaunchedEffect(Unit) {
        while (true) { unrestricted = pm.isIgnoringBatteryOptimizations(ctx.packageName); delay(800) }
    }

    var newSongNotif by remember { mutableStateOf(NewSongSettings.enabled(ctx)) }
    val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }

    PageFrame(vm, stringResource(R.string.playback_settings), onBack) {
        PageCard {
            Column(Modifier.padding(vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.crossfade), Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text(if (xfade == 0) stringResource(R.string.off) else "${xfade}s", color = PulsePink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    stringResource(R.string.crossfade_body),
                    color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp)
                )
                LiveSlider(xfade, 12, true, steps = 11) { vm.setFx("xfade", it) }
                Row(Modifier.fillMaxWidth()) {
                    Text("0s", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text("12s", color = Color.Gray, fontSize = 12.sp)
                }
            }
            HorizontalDivider(color = HairLine)

            SwitchRow(
                "Gapless playback",
                "Songs flow into each other with no pause, good for live albums and mixes. Turning it off switches crossfade on (3s).",
                ex.getInt("fx_gapless", 1) == 1
            ) { vm.setFx("gapless", if (it) 1 else 0) }
            HorizontalDivider(color = HairLine)

            Row(
                Modifier.fillMaxWidth().clickable {
                    try {
                        // Opens the system battery list (no special permission needed, Google Play friendly)
                        ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    } catch (t: Throwable) {
                        try { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (t2: Throwable) { }
                    }
                }.padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.bg_permission), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (unrestricted) stringResource(R.string.bg_allowed)
                        else stringResource(R.string.bg_tap),
                        color = Color.Gray, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 3.dp, end = 12.dp)
                    )
                }
                Text(if (unrestricted) "✓" else stringResource(R.string.allow), color = PulsePink, fontSize = if (unrestricted) 22.sp else 14.sp, fontWeight = FontWeight.SemiBold)
            }
            HorizontalDivider(color = HairLine)

            SwitchRow(
                stringResource(R.string.sim_playback), stringResource(R.string.sim_playback_body),
                ex.getInt("fx_focus", 0) == 1
            ) { vm.setFx("focus", if (it) 1 else 0) }
            HorizontalDivider(color = HairLine)

            SwitchRow(
                stringResource(R.string.skip_silence), stringResource(R.string.skip_silence_body),
                ex.getInt("fx_skip", 0) == 1
            ) { vm.setFx("skip", if (it) 1 else 0) }
            HorizontalDivider(color = HairLine)

            SwitchRow(
                stringResource(R.string.hide_nav), stringResource(R.string.hide_nav_body),
                vm.hideNav
            ) { vm.chooseHideNav(it) }
            HorizontalDivider(color = HairLine)

            SwitchRow(
                stringResource(R.string.player_auto_hide), stringResource(R.string.player_auto_hide_body),
                vm.playerAutoHide
            ) { vm.choosePlayerAutoHide(it) }
            HorizontalDivider(color = HairLine)

            SwitchRow(
                stringResource(R.string.vol_norm), stringResource(R.string.vol_norm_body),
                ex.getInt("fx_norm", 0) == 1, enabled = ex.getBoolean("fx_norm_ok", true)
            ) { vm.setFx("norm", if (it) 1 else 0) }
            HorizontalDivider(color = HairLine)

            SwitchRow(
                stringResource(R.string.t_new_song_notif), stringResource(R.string.t_new_song_notif_sub),
                newSongNotif
            ) {
                newSongNotif = it
                NewSongSettings.setEnabled(ctx, it)
                if (it) {
                    NewSongNotifier.resetBaseline(ctx)
                    if (android.os.Build.VERSION.SDK_INT >= 33) askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
                NewSongNotifier.schedule(ctx)
            }
            if (newSongNotif) {
                HorizontalDivider(color = HairLine)
                Row(
                    Modifier.fillMaxWidth().clickable {
                        val ok = NewSongNotifier.showTest(ctx)
                        android.widget.Toast.makeText(
                            ctx,
                            if (ok) "Test notification sent" else "Notifications are blocked for Pulse. Allow them in Android settings.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }.padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Send test notification", Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text("Test", color = PulsePink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(color = HairLine)
                Row(
                    Modifier.fillMaxWidth().clickable {
                        val now = NewSongNotifier.check(ctx, ignoreVisible = true)
                        val run = NewSongSettings.lastRun(ctx)
                        val bg = if (run == 0L) "never" else java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(run)) + " (" + NewSongSettings.lastStatus(ctx) + ")"
                        android.widget.Toast.makeText(ctx, now + ". Background check last ran: " + bg, android.widget.Toast.LENGTH_LONG).show()
                    }.padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Check for new songs now", Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text("Check", color = PulsePink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.t_auto_pause_resume), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        PageCard {
            SwitchRow(
                stringResource(R.string.pause_unplug), stringResource(R.string.pause_unplug_body),
                ex.getInt("fx_noisy", 1) == 1
            ) { vm.setFx("noisy", if (it) 1 else 0) }
            HorizontalDivider(color = HairLine)

            val resumeOn = ex.getInt("fx_resume_dev", 0) == 1
            val win = ex.getInt("fx_resume_win", 10).coerceIn(1, 60)
            SwitchRow(
                "Resume when headphones reconnect",
                "Continues the music if it paused because headphones or Bluetooth disconnected and you reconnect within the time below. A song you paused yourself stays paused.",
                resumeOn
            ) { vm.setFx("resume_dev", if (it) 1 else 0) }
            if (resumeOn) {
                Column(Modifier.padding(bottom = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.t_reconnect_within), Modifier.weight(1f), color = Color.White, fontSize = 15.sp)
                        Text("$win min", color = PulsePink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    LiveSlider(win, 60, true) { vm.setFx("resume_win", it.coerceAtLeast(1)) }
                }
            }
            HorizontalDivider(color = HairLine)

            SwitchRow(
                "Start music when Bluetooth connects",
                "Starts your last queue when a car or Bluetooth speaker connects. Works while Pulse is still running in the background (Android may block it after the app was fully closed).",
                ex.getInt("fx_start_bt", 0) == 1
            ) { vm.setFx("start_bt", if (it) 1 else 0) }
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.t_lock_screen), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        PageCard {
            SwitchRow(
                "Favorite and repeat buttons",
                "Adds a heart and a repeat button to the notification and the lock screen player.",
                ex.getInt("fx_lock_btn", 1) == 1
            ) { vm.setFx("lock_btn", if (it) 1 else 0) }
        }
        Spacer(Modifier.height(16.dp))
        PageCard {
            Row(
                Modifier.fillMaxWidth().clickable {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                }.padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.app_info), Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.6f))
            }
        }
    }
}

// ---- about ---------------------------------------------------------------------------------------------

@Composable
private fun AboutRow(label: String, value: String = "", onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
        if (value.isNotEmpty()) Text(value, color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp)
        if (onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.6f))
    }
}

@Composable
fun AboutPage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val version = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (t: Throwable) { "" }
    PageFrame(vm, "About", onBack) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(96.dp).clip(CircleShape).background(Brush.linearGradient(HeaderStyles[vm.style.coerceIn(0, HeaderStyles.lastIndex)].colors)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.MusicNote, null, tint = Color.White, modifier = Modifier.size(56.dp)) }
            Spacer(Modifier.height(14.dp))
            Text("Pulse Music", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.t_about_tagline), fontSize = 15.sp, color = Color.White.copy(alpha = 0.7f))
            Spacer(Modifier.height(2.dp))
            Text(stringResource(R.string.version_fmt, version ?: ""), fontSize = 13.sp, color = Color.White.copy(alpha = 0.5f))
        }
        Spacer(Modifier.height(8.dp))
        PageCard {
            Text(
                "Pulse Music is a music player for Android. It plays the songs already on your phone, with no account and no internet needed.",
                color = Color.White, fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(vertical = 12.dp)
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Text(
                "Equalizer and sound effects, lyrics, playlists, sleep timer, themes, home-screen widgets and a daily quote from QuotesNova.",
                color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(vertical = 12.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        PageCard {
            Text(stringResource(R.string.t_privacy), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
            Text(
                stringResource(R.string.about_privacy),
                color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        PageCard {
            AboutRow("QuotesNova website") { openUrl(ctx, "https://www.quotesnova.com") }
            SocialLinks.filter { it.second.isNotBlank() }.forEach { (label, url, _) ->
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                AboutRow(label) { openUrl(ctx, url) }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            AboutRow("Send feedback", FEEDBACK_EMAIL) { sendFeedback(ctx) }
        }
        Spacer(Modifier.height(16.dp))
        PageCard {
            AboutRow(stringResource(R.string.version_label), version ?: "")
        }
        Text(
            "\u00A9 2026 QuotesNova",
            Modifier.fillMaxWidth().padding(vertical = 20.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = Color.White.copy(alpha = 0.4f), fontSize = 13.sp
        )
    }
}


// ---- equalizer -----------------------------------------------------------------------------------------

private val ReverbNames = listOf(R.string.off, R.string.rev_small, R.string.rev_medium, R.string.rev_large, R.string.rev_mhall, R.string.rev_lhall, R.string.rev_plate)

@Composable
private fun EqTabs(tab: Int, onTab: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 4.dp, bottom = 10.dp)) {
        listOf(stringResource(R.string.equalizer), "Sound effects", stringResource(R.string.eq_effects), stringResource(R.string.eq_presets)).forEachIndexed { i, label ->
            Column(Modifier.clickable { onTab(i) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, color = if (tab == i) PulsePink else Color.Gray, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.width(36.dp).height(3.dp).clip(CircleShape).background(if (tab == i) PulsePink else Color.Transparent))
            }
        }
    }
}

/** Smooth curve of the current band levels. */
@Composable
private fun EqCurve(levels: List<Int>, minL: Int, maxL: Int, modifier: Modifier) {
    Canvas(modifier) {
        val n = levels.size
        if (n < 2) return@Canvas
        val range = (maxL - minL).coerceAtLeast(1).toFloat()
        val w = size.width
        val h = size.height
        fun xAt(i: Int) = w * (i + 0.5f) / n
        fun yAt(l: Int) = h - (l - minL) / range * h
        drawLine(Color.White.copy(alpha = 0.15f), Offset(0f, yAt(0)), Offset(w, yAt(0)), strokeWidth = 1.dp.toPx())
        val line = Path()
        line.moveTo(xAt(0), yAt(levels[0]))
        for (i in 1 until n) {
            val mx = (xAt(i - 1) + xAt(i)) / 2f
            line.cubicTo(mx, yAt(levels[i - 1]), mx, yAt(levels[i]), xAt(i), yAt(levels[i]))
        }
        val fill = Path()
        fill.addPath(line)
        fill.lineTo(xAt(n - 1), h)
        fill.lineTo(xAt(0), h)
        fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(PulsePink.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(line, PulsePink, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** One vertical band slider: drag up to boost, down to cut. */
@Composable
private fun BandSlider(level: Int, minL: Int, maxL: Int, enabled: Boolean, modifier: Modifier, onChange: (Int) -> Unit) {
    var drag by remember { mutableStateOf<Int?>(null) }
    val shown = drag ?: level
    val range = (maxL - minL).coerceAtLeast(1)
    Box(
        modifier.pointerInput(enabled, minL, maxL) {
            if (!enabled) return@pointerInput
            val padPx = 12.dp.toPx()
            fun toLevel(y: Float): Int {
                val f = 1f - ((y - padPx) / (size.height - 2 * padPx)).coerceIn(0f, 1f)
                return (minL + f * range).roundToInt()
            }
            detectVerticalDragGestures(
                onDragStart = { o -> val l = toLevel(o.y); drag = l; onChange(l) },
                onDragEnd = { drag = null },
                onDragCancel = { drag = null }
            ) { change, _ ->
                change.consume()
                val l = toLevel(change.position.y)
                drag = l
                onChange(l)
            }
        }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val pad = 12.dp.toPx()
            val top = pad
            val bot = size.height - pad
            fun yOf(l: Int) = bot - (l - minL).toFloat() / range * (bot - top)
            val y0 = yOf(0)
            val y = yOf(shown)
            val accent = if (enabled) PulsePink else Color.Gray
            drawLine(Color.White.copy(alpha = 0.15f), Offset(cx, top), Offset(cx, bot), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            drawLine(accent, Offset(cx, y0), Offset(cx, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            drawLine(Color.White.copy(alpha = 0.3f), Offset(cx - 14.dp.toPx(), y0), Offset(cx + 14.dp.toPx(), y0), strokeWidth = 1.dp.toPx())
            drawCircle(accent, 9.dp.toPx(), Offset(cx, y))
        }
    }
}

@Composable
private fun FxSlider(title: String, body: String, value: Int, max: Int, ok: Boolean, label: (Int) -> String, onValue: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(if (ok) label(value) else stringResource(R.string.not_on_device), color = if (ok) PulsePink else Color.Gray, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(body, color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp))
        LiveSlider(value, max, ok, onValue = onValue)
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        Modifier.clip(CircleShape)
            .background(if (selected) PulsePink else Color(0xFF252525))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        color = if (selected) Color.White else if (enabled) Color.White else Color.Gray, fontSize = 13.sp
    )
}

@Composable
private fun SavePresetDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.save_preset)) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { Text(stringResource(R.string.preset_name)) }) },
        confirmButton = { TextButton(onClick = { if (name.isNotBlank()) onSave(name.trim()) }) { Text(stringResource(R.string.save), color = PulsePink) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun EqualizerPage(vm: PlayerVM, onBack: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    val ex = vm.extras
    val bands = ex.getInt("eq_bands", 0)
    val freqs = ex.getIntArray("eq_freqs")
    val levels = ex.getIntArray("eq_levels")
    val minL = ex.getInt("eq_min", -1500)
    val maxL = ex.getInt("eq_max", 1500)
    val presets = ex.getStringArray("eq_presets") ?: emptyArray()
    val on = ex.getBoolean("eq_on", false)
    val eqReady = bands > 0 && freqs != null && levels != null

    PageFrame(vm, stringResource(R.string.equalizer), onBack) {
        EqTabs(tab) { tab = it }

        if (tab == 1) {
            SoundEffectsList(vm, bands, minL, maxL)
        } else if (tab == 0) {
            if (!eqReady) {
                PageCard { Text(stringResource(R.string.eq_unavailable), color = Color.Gray, modifier = Modifier.padding(vertical = 16.dp)) }
            } else {
                PageCard {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.apply_setting), Modifier.weight(1f), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        Switch(checked = on, onCheckedChange = { vm.setEqOn(it) }, colors = pinkSwitch())
                    }
                }
                Spacer(Modifier.height(12.dp))
                PageCard {
                    Spacer(Modifier.height(10.dp))
                    EqCurve(levels!!.toList(), minL, maxL, Modifier.fillMaxWidth().height(90.dp))
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        for (b in 0 until bands) {
                            val lv = levels.getOrElse(b) { 0 }
                            val hz = freqs!!.getOrElse(b) { 0 }
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(String.format(Locale.US, "%+.0f", lv / 100.0), color = Color.White, fontSize = 12.sp)
                                BandSlider(lv, minL, maxL, on, Modifier.height(190.dp).width(44.dp)) { vm.setEqBand(b, it) }
                                Text(
                                    if (hz >= 1000) (if (hz % 1000 == 0) "${hz / 1000}k" else String.format(Locale.US, "%.1fk", hz / 1000.0)) else "$hz",
                                    color = Color.Gray, fontSize = 12.sp
                                )
                            }
                        }
                    }
                    Text(stringResource(R.string.db_per_band), color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp).align(Alignment.CenterHorizontally))
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEachIndexed { i, name -> Chip(name, false, on) { vm.setEqPreset(i) } }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { vm.resetEq() }, enabled = on) { Text(stringResource(R.string.reset_flat)) }
                    Button(
                        onClick = { saving = true }, enabled = on,
                        colors = ButtonDefaults.buttonColors(containerColor = PulsePink, contentColor = Color.White)
                    ) { Text(stringResource(R.string.save_as_preset)) }
                }
                if (!on) Text(stringResource(R.string.turn_on_apply), color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
            }
        } else if (tab == 2) {
            PageCard {
                FxSlider(
                    stringResource(R.string.bass_boost), stringResource(R.string.bass_body),
                    ex.getInt("fx_bass", 0), 1000, ex.getBoolean("fx_bass_ok", false), { "${it / 10}%" }
                ) { vm.setFx("bass", it) }
                HorizontalDivider(color = HairLine)
                FxSlider(
                    stringResource(R.string.surround), stringResource(R.string.surround_body),
                    ex.getInt("fx_virt", 0), 1000, ex.getBoolean("fx_virt_ok", false), { "${it / 10}%" }
                ) { vm.setFx("virt", it) }
                HorizontalDivider(color = HairLine)
                FxSlider(
                    stringResource(R.string.loud_boost), stringResource(R.string.loud_body),
                    ex.getInt("fx_loud", 0), 1000, ex.getBoolean("fx_loud_ok", false), { String.format(Locale.US, "+%.1f dB", it / 100.0) }
                ) { vm.setFx("loud", it) }
            }
            Spacer(Modifier.height(12.dp))
            PageCard {
                val reverbOk = ex.getBoolean("fx_reverb_ok", false)
                Column(Modifier.padding(vertical = 12.dp)) {
                    Row {
                        Text(stringResource(R.string.reverb), Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        if (!reverbOk) Text(stringResource(R.string.not_on_device), color = Color.Gray, fontSize = 13.sp)
                    }
                    Text(stringResource(R.string.reverb_body), color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp, bottom = 10.dp))
                    val cur = ex.getInt("fx_reverb", 0)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReverbNames.forEachIndexed { i, n -> Chip(stringResource(n), cur == i, reverbOk) { vm.setFx("reverb", i) } }
                    }
                }
            }
            Text(
                stringResource(R.string.effects_note),
                color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp, start = 4.dp)
            )
        } else {
            if (presets.isNotEmpty()) {
                Text(stringResource(R.string.builtin), color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                presets.forEachIndexed { i, name ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(AppCard).padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Equalizer, null, tint = Color.LightGray, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(12.dp)); Text(name, Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
                        TextButton(onClick = { vm.setEqOn(true); vm.setEqPreset(i) }) { Text(stringResource(R.string.apply), color = PulsePink) }
                    }
                }
            } else {
                PageCard { Text(stringResource(R.string.load_presets), color = Color.Gray, modifier = Modifier.padding(vertical = 16.dp)) }
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.your_presets), color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
            if (vm.customPresets.isEmpty()) {
                PageCard { Text(stringResource(R.string.none_yet), color = Color.Gray, fontSize = 14.sp, modifier = Modifier.padding(vertical = 14.dp)) }
            }
            vm.customPresets.forEach { (name, lv) ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(AppCard).padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Equalizer, null, tint = PulsePink, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(12.dp)); Text(name, Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
                    TextButton(onClick = { if (lv.size == bands) vm.applyCustomPreset(lv) }, enabled = lv.size == bands) { Text(stringResource(R.string.apply), color = PulsePink) }
                    IconButton(onClick = { vm.deleteCustomPreset(name) }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete), tint = Color.Gray) }
                }
            }
        }
    }

    if (saving) {
        SavePresetDialog(
            onSave = { name -> vm.saveCustomPreset(name, levels?.toList() ?: emptyList()); saving = false; tab = 3 },
            onDismiss = { saving = false }
        )
    }
}

private val Languages = listOf(
    "en" to "English", "hi" to "हिन्दी", "bn" to "বাংলা", "ta" to "தமிழ்", "te" to "తెలుగు", "es" to "Español",
    "ar" to "العربية", "pt" to "Português", "fr" to "Français", "id" to "Indonesia", "kn" to "ಕನ್ನಡ",
    "ja" to "日本語", "ko" to "한국어", "th" to "ภาษาไทย"
)

@Composable
fun LanguagePage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { Prefs(ctx.applicationContext) }
    val saved = prefs.language
    val selected = if (saved.isNotEmpty()) saved
        else java.util.Locale.getDefault().language.takeIf { c -> Languages.any { it.first == c } } ?: "en"
    PageFrame(vm, stringResource(R.string.language), onBack) {
        PageCard {
            Languages.forEachIndexed { i, (code, name) ->
                if (i > 0) HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Row(
                    Modifier.fillMaxWidth().clickable {
                        if (code != selected) {
                            prefs.language = code
                            (ctx as? android.app.Activity)?.recreate()
                        }
                    }.padding(vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(name, Modifier.weight(1f), color = if (code == selected) PulsePink else Color.White, fontSize = 17.sp)
                    if (code == selected) Text("✓", color = PulsePink, fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
fun SleepTimerPage(vm: PlayerVM, active: Boolean, onBack: () -> Unit) {
    PageFrame(vm, stringResource(R.string.sleep_timer), onBack) {
        PageCard {
            Text(
                "End of current song",
                Modifier.fillMaxWidth().clickable { vm.setSleepEndOfSong(); onBack() }.padding(vertical = 16.dp),
                color = Color.White, fontSize = 17.sp
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            listOf(15, 30, 45, 60, 90).forEachIndexed { i, m ->
                if (i > 0) HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Text(
                    stringResource(R.string.minutes_n, m),
                    Modifier.fillMaxWidth().clickable { vm.setSleep(m); onBack() }.padding(vertical = 16.dp),
                    color = Color.White, fontSize = 17.sp
                )
            }
        }
        if (active) {
            Spacer(Modifier.height(16.dp))
            PageCard {
                Text(
                    stringResource(R.string.turn_off_timer),
                    Modifier.fillMaxWidth().clickable { vm.setSleep(0); onBack() }.padding(vertical = 16.dp),
                    color = MaterialTheme.colorScheme.error, fontSize = 17.sp
                )
            }
        }
    }
}
