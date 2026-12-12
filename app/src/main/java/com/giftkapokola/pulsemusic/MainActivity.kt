package com.giftkapokola.pulsemusic

import kotlinx.coroutines.flow.collectLatest
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: PlayerVM by viewModels()

    override fun attachBaseContext(base: Context) {
        val code = Prefs(base).language
        if (code.isEmpty()) { super.attachBaseContext(base); return }
        val loc = java.util.Locale.forLanguageTag(code)
        java.util.Locale.setDefault(loc)
        val cfg = android.content.res.Configuration(base.resources.configuration)
        cfg.setLocale(loc)
        cfg.setLayoutDirection(loc)
        super.attachBaseContext(base.createConfigurationContext(cfg))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Crash log: saved to Downloads (Android 10+) so it can be read without a computer
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val appContext = applicationContext
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "pulse-crash-${System.currentTimeMillis()}.txt")
                        put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                    }
                    val resolver = appContext.contentResolver
                    resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)?.let { uri ->
                        resolver.openOutputStream(uri)?.use { it.write(error.stackTraceToString().toByteArray()) }
                    }
                }
            } catch (t: Throwable) { }
            previous?.uncaughtException(thread, error)
        }
        super.onCreate(savedInstanceState)
        FontStore.load(this)
        ThemeMode.load(this)
        AccentMode.load(this)
        Thread { ExitLog.record(applicationContext) }.start() // why Android closed Pulse earlier, for the Keep Pulse running page
        RowDensity.load(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            PulseTheme {
                SplashOverlay { Root(vm) }
                // invites people to the running survey (Survey.kt), at most once per app start
                SurveyPrompt()
            }
        }
        handleOpenIntent(intent)
        AppShortcuts.publish(this)
        NewSongNotifier.schedule(this)
        // Cloud sync: shortly after opening, and 20 seconds after the last library change
        // create the view model BEFORE snapshotFlow: state first created inside it cannot be read later
        val model = vm
        lifecycleScope.launch {
            androidx.compose.runtime.snapshotFlow {
                listOf(
                    model.loaded, model.playlists, model.favorites, model.playCounts, model.history, model.ruleLists, SupabaseAuth.signedIn,
                    // display settings: a change here is synced too
                    ThemeMode.current, FontStore.current, FontStore.scale, RowDensity.compact, model.style, model.hideNav,
                    model.playerAutoHide, model.coverHeader, PersonalizeState.playerStyle, PersonalizeState.waveform, PersonalizeState.widgetStyle
                )
            }.collectLatest {
                delay(20_000)
                CloudSync.sync(applicationContext, vm)
            }
        }
        // Auto backup (Account page): when a backup is due, save it a little after the app has opened
        lifecycleScope.launch(Dispatchers.IO) {
            delay(15_000)
            AutoBackup.runIfDue(applicationContext, vm)
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpenIntent(intent)
    }

    /** "Open with Pulse" from a file manager, browser, chat app... */
    private fun handleOpenIntent(i: android.content.Intent?) {
        if (i == null) return
        // long-press app icon shortcuts (see Shortcuts.kt)
        val act = i.action
        if (act != null && act in AppShortcuts.ACTIONS) {
            i.action = null // handled: a rotation must not start it again
            vm.queueShortcut(act)
            return
        }
        if (act != android.content.Intent.ACTION_VIEW) return
        val uri = i.data ?: return
        i.action = null // handled: a rotation must not start it again
        vm.playExternal(uri)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyNavBar(window.decorView, vm.hideNav)
    }

    override fun onStop() {
        super.onStop()
        NewSongNotifier.appVisible = false
    }

    override fun onStart() {
        super.onStart()
        AccentMode.refresh(this) // the wallpaper may have changed while the app was away
        Scrobbler.flush(this) // send plays that were waiting (nothing happens unless an account is connected)
        NewSongNotifier.appVisible = true
        // pick up songs added while the app was away
        if (hasAudioPermission(this)) { vm.refresh(); NewSongNotifier.schedule(this) }
    }
}

fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

fun hasAudioPermission(ctx: Context): Boolean =
    ContextCompat.checkSelfPermission(ctx, audioPermission()) == PackageManager.PERMISSION_GRANTED

fun requestedPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
