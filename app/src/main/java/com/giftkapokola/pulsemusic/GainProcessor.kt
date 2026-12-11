package com.giftkapokola.pulsemusic

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * A level control at the very start of the audio chain, before Android's equalizer, bass boost and other effects.
 *
 * It does two jobs with one gain: it lowers the level to give those effects headroom (so their boosts cannot clip, which
 * is what makes music sound harsh), and it moves each song toward the same loudness (volume normalization). Doing it here
 * works the same whatever order Android runs its effects in.
 *
 * [setGain] can be called from any thread. The level glides to a new value over the time you give it, so changes never
 * click: about 40 ms for a quick change, longer for a slow correction. Any channel count, 16-bit or float; anything else
 * passes through untouched.
 */
class GainProcessor : BaseAudioProcessor() {
    private class Cmd(val db: Float, val glideMs: Int)

    @Volatile private var cmd = Cmd(0f, 40)
    @Volatile private var snap = false

    private var seen: Cmd? = null
    private var encoding = C.ENCODING_INVALID
    private var channels = 2
    private var sampleRate = 44100
    private var current = 1f   // linear level being played right now (playback thread only)
    private var rampTo = 1f
    private var step = 0f      // linear change per frame while gliding

    val gainDb: Float get() = cmd.db

    /** Sets the level in dB (-24 to +12). Setting the level it already has changes nothing, so a glide in progress is not restarted. */
    fun setGain(db: Float, glideMs: Int = 40) {
        val d = db.coerceIn(-24f, 12f)
        if (d != cmd.db) cmd = Cmd(d, glideMs.coerceAtLeast(1))
    }

    /** Skips the glide: the next audio plays at the current level straight away (for a player that has not started yet). */
    fun jumpToTarget() { snap = true }

    private fun lin(db: Float): Float = if (db == 0f) 1f else 10.0.pow(db / 20.0).toFloat()

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            return AudioFormat.NOT_SET
        }
        encoding = inputAudioFormat.encoding
        channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        val c = cmd
        current = lin(c.db)
        rampTo = current
        step = 0f
        seen = c
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)

        val c = cmd
        val target = lin(c.db)
        if (snap) {
            snap = false
            current = target; rampTo = target; step = 0f; seen = c
        }
        if (c !== seen) {
            seen = c
            rampTo = target
            step = abs(target - current) / max(1f, sampleRate * c.glideMs / 1000f)
        }
        if (current == 1f && rampTo == 1f) { // nothing to do: pass the audio through
            out.put(inputBuffer)
            out.flip()
            return
        }

        val is16 = encoding == C.ENCODING_PCM_16BIT
        val frameBytes = (if (is16) 2 else 4) * channels
        while (inputBuffer.remaining() >= frameBytes) {
            if (current < rampTo) current = min(current + step, rampTo)
            else if (current > rampTo) current = max(current - step, rampTo)
            for (k in 0 until channels) {
                if (is16) {
                    val s = inputBuffer.short.toInt()
                    out.putShort((s * current).roundToInt().coerceIn(-32768, 32767).toShort())
                } else {
                    out.putFloat(inputBuffer.float * current)
                }
            }
        }
        // any partial frame left over is passed on unchanged so no bytes are lost
        out.put(inputBuffer)
        out.flip()
    }
}
