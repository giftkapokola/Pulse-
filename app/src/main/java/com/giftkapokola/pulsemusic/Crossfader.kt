package com.giftkapokola.pulsemusic

import android.content.Context
import android.media.audiofx.AudioEffect
import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real crossfade: the end of one song and the start of the next play together while one fades out and
 * the other fades in.
 *
 * How it works (the main player stays the only player the media session, notification and lock screen know):
 *  1. A few seconds before the end of the current song, a second "tail" player is created, loaded with the
 *     same song and parked at the hand-over point.
 *  2. At the hand-over point the tail player starts playing the rest of the current song (fading out) and
 *     the main player jumps to the next song at volume 0 (fading in).
 *  3. When the fade is over the tail player is released.
 *
 * Crossfade is skipped (the song simply plays on as normal) when: repeat-one is on, there is no next song,
 * the song length is unknown, an A-B loop or the "end of this song" sleep timer is active, or anything goes wrong.
 * The fading-out tail gets the same sound effects, level stage and vocal reducer as the main player (see the tail* builders).
 */
class Crossfader(
    private val context: Context,
    private val main: ExoPlayer,
    private val handler: Handler,
    private val dataFactory: DataSource.Factory,
    private val audioAttrs: AudioAttributes,
    private val seconds: () -> Int,
    private val blocked: () -> Boolean,
    // diagnostics: short messages about what the crossfade is doing (shown as small toasts)
    private val onNote: (String) -> Unit = {},
    // builds the same sound effects (equalizer, normalization, limiter...) on the tail player's audio session,
    // so the fading-out song is not louder than it was a moment before
    private val tailEffects: (Int) -> List<AudioEffect> = { emptyList() },
    // renderers for the tail player (used to run the vocal reducer on it too); null = plain player
    private val tailRenderers: () -> androidx.media3.exoplayer.RenderersFactory? = { null }
) {
    private var tail: ExoPlayer? = null
    private var tailFx: List<AudioEffect> = emptyList()
    private var tailItemId: String? = null
    private var fading = false
    private var fadeMs = 0L
    private var fadeStart = 0L
    private var nextId: String? = null
    private var skippedId: String? = null
    private var reportedId: String? = null
    private var lastError: String? = null

    private val loop = object : Runnable {
        override fun run() {
            try {
                step()
            } catch (t: Throwable) {
                val m = "${t.javaClass.simpleName}: ${t.message}"
                if (m != lastError) { lastError = m; onNote("Crossfade error: $m") }
                abort()
            }
            handler.postDelayed(this, 100L)
        }
    }

    fun start() {
        handler.removeCallbacks(loop)
        handler.post(loop)
    }

    fun stop() {
        handler.removeCallbacks(loop)
        abort()
    }

    private fun releaseTail() {
        for (e in tailFx) { try { e.release() } catch (t: Throwable) { } }
        tailFx = emptyList()
        try { tail?.release() } catch (t: Throwable) { }
        tail = null
        tailItemId = null
    }

    private fun abort() {
        releaseTail()
        fading = false
        nextId = null
        try { main.volume = 1f } catch (t: Throwable) { }
    }

    private fun step() {
        if (seconds() <= 0) { abort(); return }
        val id = main.currentMediaItem?.mediaId

        if (fading) {
            // user skipped or paused during the fade: end it at once
            if (!main.playWhenReady || id != nextId) { abort(); return }
            ramp()
            return
        }

        // the song changed (skip, queue change) while the tail player was waiting
        if (tail != null && tailItemId != id) releaseTail()

        // diagnostics: once per song, say why crossfade will not happen at the end of it
        if (main.isPlaying && id != null && reportedId != id) {
            val d = main.duration
            if (d != C.TIME_UNSET && d > 0L) {
                val l = minOf(seconds() * 1000L, d / 3).coerceAtLeast(1000L)
                if (d - main.currentPosition <= l + 3000L) {
                    val why = when {
                        blocked() -> "an A-B loop or the end-of-song sleep timer is on"
                        main.repeatMode == Player.REPEAT_MODE_ONE -> "repeat-one is on"
                        !main.hasNextMediaItem() -> "there is no next song in the queue"
                        else -> null
                    }
                    if (why != null) { reportedId = id; onNote("Crossfade skipped: $why") }
                }
            }
        }

        if (!main.isPlaying || blocked() || main.repeatMode == Player.REPEAT_MODE_ONE || !main.hasNextMediaItem()) return
        val dur = main.duration
        if (dur == C.TIME_UNSET || dur <= 0L || id == null) return
        val len = minOf(seconds() * 1000L, dur / 3).coerceAtLeast(1000L)
        val remaining = dur - main.currentPosition

        if (remaining <= len + 3000L && remaining > len + 300L && tail == null && skippedId != id) {
            prepareTail(len, dur)
        } else if (remaining <= len && remaining > 150L) {
            val t = tail
            if (t != null && tailItemId == id && t.playbackState == Player.STATE_READY) {
                begin(t, len)
            } else if (skippedId != id) {
                skippedId = id // tail player was not ready in time: no crossfade for this song
                onNote("Crossfade skipped: the second player was not ready in time")
            }
        }
    }

    private fun prepareTail(len: Long, dur: Long) {
        val item = main.currentMediaItem ?: return
        val rf = tailRenderers()
        val p = (if (rf != null) ExoPlayer.Builder(context, rf) else ExoPlayer.Builder(context))
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataFactory))
            .build()
        p.setAudioAttributes(audioAttrs, false) // never take audio focus: the main player owns it
        p.volume = 1f
        p.playWhenReady = false
        tailFx = try { tailEffects(p.audioSessionId) } catch (t: Throwable) { emptyList() }
        p.setMediaItem(item, (dur - len).coerceAtLeast(0L))
        p.prepare()
        tail = p
        tailItemId = item.mediaId
        onNote("Crossfade: loading the next part (${len / 1000}s)")
    }

    private fun begin(t: ExoPlayer, len: Long) {
        t.playbackParameters = main.playbackParameters // same speed and pitch, so the two songs blend
        t.seekTo(main.currentPosition)
        t.volume = 1f
        main.volume = 0f
        t.playWhenReady = true
        main.seekToNextMediaItem()
        nextId = main.currentMediaItem?.mediaId
        fadeMs = len
        fadeStart = SystemClock.elapsedRealtime()
        fading = true
        onNote("Crossfade: started, ${len / 1000}s overlap")
    }

    private fun ramp() {
        val t = tail ?: run { abort(); return }
        val speed = main.playbackParameters.speed
        val done = ((SystemClock.elapsedRealtime() - fadeStart) * speed / fadeMs).coerceIn(0f, 1f)
        if (done >= 1f || t.playbackState == Player.STATE_ENDED) {
            abort()
            return
        }
        // equal-power curve: constant loudness through the middle of the fade
        main.volume = sin(done * PI / 2).toFloat()
        t.volume = cos(done * PI / 2).toFloat()
    }
}
