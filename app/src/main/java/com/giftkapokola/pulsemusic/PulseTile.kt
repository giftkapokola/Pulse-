package com.giftkapokola.pulsemusic

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.KeyEvent

/**
 * Quick Settings tile: tap to play or pause, and it shows the current song.
 * It reads the same saved song and playing state as the home-screen widget (see PulseWidget).
 */
class PulseTile : TileService() {

    override fun onStartListening() {
        active = this
        update()
    }

    override fun onStopListening() {
        if (active === this) active = null
    }

    override fun onClick() {
        val title = getSharedPreferences("pulse_widget", Context.MODE_PRIVATE).getString("title", "") ?: ""
        if (title.isEmpty()) { openApp(); return }
        try {
            // the same press a Bluetooth headset sends: the playback service handles it, even if it was not running
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        } catch (t: Throwable) {
            openApp()
        }
    }

    private fun update() {
        val tile = qsTile ?: return
        val sp = getSharedPreferences("pulse_widget", Context.MODE_PRIVATE)
        val title = sp.getString("title", "") ?: ""
        val playing = sp.getBoolean("playing", false)
        tile.label = "Pulse"
        tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_pulse)
        tile.state = if (playing && title.isNotEmpty()) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = if (title.isEmpty()) "Tap to open" else title
        tile.updateTile()
    }

    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(i)
        }
    }

    companion object {
        @Volatile private var active: PulseTile? = null

        /** Called when the song or playing state changes. Only matters while the Quick Settings panel is open. */
        fun refresh() {
            try { active?.update() } catch (t: Throwable) { /* never affect playback */ }
        }
    }
}
