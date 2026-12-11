package com.giftkapokola.pulsemusic

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.exp
import kotlin.math.PI

/**
 * Karaoke "vocal reduction". Lead vocals sit in the middle of most stereo mixes, so this removes the
 * centre (L+R) signal only inside the voice band (about 120 Hz to 7 kHz). Bass, kick and cymbals that
 * are also centred stay, and so does everything that is panned left or right.
 *
 * [strength] 0 = off (audio passes through untouched), 1 = strongest. Stereo 16-bit or float songs only;
 * anything else is skipped. It is an approximation: songs with wide-stereo vocals reduce less.
 */
class VocalReducer : BaseAudioProcessor() {
    @Volatile var strength: Float = 0f

    private var encoding = C.ENCODING_INVALID
    private var c1 = 0f   // one-pole low-pass coefficient at ~120 Hz
    private var c2 = 0f   // one-pole low-pass coefficient at ~7 kHz
    private var lp1 = 0f
    private var lp2 = 0f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val ok = inputAudioFormat.channelCount == 2 &&
            (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT)
        if (!ok) return AudioFormat.NOT_SET
        encoding = inputAudioFormat.encoding
        val fs = inputAudioFormat.sampleRate.toDouble()
        c1 = (1.0 - exp(-2.0 * PI * 120.0 / fs)).toFloat()
        c2 = (1.0 - exp(-2.0 * PI * 7000.0 / fs)).toFloat()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val s = strength.coerceIn(0f, 1f)
        if (s < 0.01f) {
            lp1 = 0f; lp2 = 0f
            out.put(inputBuffer)
            out.flip()
            return
        }
        if (encoding == C.ENCODING_PCM_16BIT) {
            while (inputBuffer.remaining() >= 4) {
                val l = inputBuffer.short / 32768f
                val r = inputBuffer.short / 32768f
                val o = process(l, r, s)
                out.putShort((o.first.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
                out.putShort((o.second.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            }
        } else {
            while (inputBuffer.remaining() >= 8) {
                val l = inputBuffer.float
                val r = inputBuffer.float
                val o = process(l, r, s)
                out.putFloat(o.first.coerceIn(-1f, 1f))
                out.putFloat(o.second.coerceIn(-1f, 1f))
            }
        }
        // any partial frame left over is passed on unchanged so no bytes are lost
        out.put(inputBuffer)
        out.flip()
    }

    private fun process(l: Float, r: Float, s: Float): Pair<Float, Float> {
        val mid = (l + r) * 0.5f
        val side = (l - r) * 0.5f
        lp1 += c1 * (mid - lp1)
        lp2 += c2 * (mid - lp2)
        val voiceBand = lp2 - lp1
        val mid2 = mid - s * voiceBand
        return Pair(mid2 + side, mid2 - side)
    }

    override fun onFlush() { lp1 = 0f; lp2 = 0f }
    override fun onReset() { lp1 = 0f; lp2 = 0f }
}
