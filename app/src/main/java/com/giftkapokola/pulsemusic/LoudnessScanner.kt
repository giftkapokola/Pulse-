package com.giftkapokola.pulsemusic

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan

/** How loud one song is: integrated loudness in LUFS, and its highest sample in dBFS. */
class Loudness(val lufs: Float, val peakDb: Float)

/** The level change (dB) that moves a song to [target] LUFS. A quiet song is only lifted as far as its loudest sample allows (to -1 dBFS), so lifting never clips. */
fun loudnessGainDb(l: Loudness, target: Float = -16f): Float {
    val want = target - l.lufs
    if (want <= 0f) return want.coerceAtLeast(-24f)
    val room = (-1f - l.peakDb).coerceAtLeast(0f)
    return min(want, room)
}

/** Measured loudness, remembered per song so each song is only decoded once. */
object LoudnessCache {
    private const val VERSION = 1
    private fun prefs(c: Context) = c.getSharedPreferences("pulse_loudness", Context.MODE_PRIVATE)
    private fun key(id: String) = "v$VERSION:$id"

    /** True once a song has been tried, whether or not it could be measured (so a file that cannot be decoded is not retried every play). */
    fun known(c: Context, id: String) = prefs(c).contains(key(id))

    fun get(c: Context, id: String): Loudness? {
        val p = prefs(c).getString(key(id), null)?.split(",") ?: return null
        if (p.size != 2) return null
        val a = p[0].toFloatOrNull() ?: return null
        val b = p[1].toFloatOrNull() ?: return null
        return Loudness(a, b)
    }

    fun put(c: Context, id: String, l: Loudness?) {
        prefs(c).edit().putString(key(id), if (l == null) "none" else "${l.lufs},${l.peakDb}").apply()
    }
}

/**
 * Measures a song the way streaming services do: the ITU-R BS.1770 / EBU R128 integrated loudness (K-weighting, 400 ms
 * blocks, an absolute gate at -70 LUFS and a relative gate 10 LU below the average). Runs on a background thread;
 * decodes at most the first 15 minutes of a song. Only for songs on the phone (content: or file: addresses).
 */
object LoudnessScanner {
    private const val MAX_SECONDS = 15 * 60

    fun measure(context: Context, uri: Uri): Loudness? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(context, uri, null)
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { ex.selectTrack(i); fmt = f; break }
            }
            if (fmt == null) return null
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()

            var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var isFloat = false
            val meter = LoudMeter()
            meter.configure(fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch)

            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var idle = 0
            while (!outDone) {
                if (!inDone) {
                    val ii = c.dequeueInputBuffer(5000)
                    if (ii >= 0) {
                        val buf = c.getInputBuffer(ii)
                        val n = if (buf != null) ex.readSampleData(buf, 0) else -1
                        if (n < 0) {
                            c.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            c.queueInputBuffer(ii, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val oi = c.dequeueOutputBuffer(info, 5000)
                if (oi >= 0) {
                    idle = 0
                    val ob = c.getOutputBuffer(oi)
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset)
                        ob.limit(info.offset + info.size)
                        ob.order(ByteOrder.nativeOrder())
                        if (isFloat) {
                            val fb = ob.asFloatBuffer()
                            val frames = fb.remaining() / ch
                            for (f in 0 until frames) {
                                for (k in 0 until ch) meter.sample(k, fb.get())
                                meter.endFrame()
                            }
                        } else {
                            val sb = ob.asShortBuffer()
                            val frames = sb.remaining() / ch
                            for (f in 0 until frames) {
                                for (k in 0 until ch) meter.sample(k, sb.get() / 32768f)
                                meter.endFrame()
                            }
                        }
                    }
                    c.releaseOutputBuffer(oi, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                    if (meter.seconds >= MAX_SECONDS) outDone = true
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = c.outputFormat
                    ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    isFloat = of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    meter.configure(of.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch)
                } else if (inDone && ++idle > 200) {
                    outDone = true // the decoder stopped answering: use what we have
                }
            }
            return meter.result()
        } catch (t: Throwable) {
            return null
        } finally {
            try { codec?.stop() } catch (t: Throwable) { }
            try { codec?.release() } catch (t: Throwable) { }
            try { ex.release() } catch (t: Throwable) { }
        }
    }
}

/** The BS.1770 meter: two K-weighting filters per channel, then the energy of every 100 ms. */
private class LoudMeter {
    private var rate = 0
    private var ch = 0
    private var w = DoubleArray(0)               // channel weights
    private var z = Array(0) { DoubleArray(4) }  // filter memory per channel (stage 1: z1 z2, stage 2: z1 z2)
    private val c1 = DoubleArray(5)              // high-shelf filter: b0 b1 b2 a1 a2
    private val c2 = DoubleArray(5)              // high-pass filter
    private var hop = 1
    private var hopFrames = 0
    private var hopSum = 0.0
    private var frameEnergy = 0.0
    private val hops = ArrayList<Double>()       // weighted mean-square energy of each 100 ms
    private var peak = 0f
    private var frames = 0L

    val seconds: Int get() = if (rate > 0) (frames / rate).toInt() else 0

    fun configure(sampleRate: Int, channels: Int) {
        if (sampleRate == rate && channels == ch) return
        rate = sampleRate
        ch = channels
        hop = max(1, sampleRate / 10)
        hopFrames = 0; hopSum = 0.0; frameEnergy = 0.0
        // 5.1 and wider: the low-frequency channel does not count, the rear channels count a little more
        w = DoubleArray(channels) { i -> if (channels >= 6 && i == 3) 0.0 else if (channels >= 6 && i >= 4) 1.41 else 1.0 }
        z = Array(channels) { DoubleArray(4) }
        val pi = Math.PI
        run {
            val f0 = 1681.974450955533
            val g = 3.999843853973347
            val q = 0.7071752369554196
            val k = tan(pi * f0 / sampleRate)
            val vh = 10.0.pow(g / 20.0)
            val vb = vh.pow(0.4996667741545416)
            val a0 = 1.0 + k / q + k * k
            c1[0] = (vh + vb * k / q + k * k) / a0
            c1[1] = 2.0 * (k * k - vh) / a0
            c1[2] = (vh - vb * k / q + k * k) / a0
            c1[3] = 2.0 * (k * k - 1.0) / a0
            c1[4] = (1.0 - k / q + k * k) / a0
        }
        run {
            val f0 = 38.13547087602444
            val q = 0.5003270373238773
            val k = tan(pi * f0 / sampleRate)
            val a0 = 1.0 + k / q + k * k
            c2[0] = 1.0; c2[1] = -2.0; c2[2] = 1.0
            c2[3] = 2.0 * (k * k - 1.0) / a0
            c2[4] = (1.0 - k / q + k * k) / a0
        }
    }

    fun sample(c: Int, x: Float) {
        val a = abs(x)
        if (a > peak) peak = a
        val s = z[c]
        val xd = x.toDouble()
        val y1 = c1[0] * xd + s[0]
        s[0] = c1[1] * xd - c1[3] * y1 + s[1]
        s[1] = c1[2] * xd - c1[4] * y1
        val y2 = c2[0] * y1 + s[2]
        s[2] = c2[1] * y1 - c2[3] * y2 + s[3]
        s[3] = c2[2] * y1 - c2[4] * y2
        frameEnergy += w[c] * y2 * y2
    }

    fun endFrame() {
        hopSum += frameEnergy
        frameEnergy = 0.0
        frames++
        if (++hopFrames >= hop) {
            hops.add(hopSum / hopFrames)
            hopFrames = 0
            hopSum = 0.0
        }
    }

    fun result(): Loudness? {
        if (hops.size < 4) return null // shorter than one 400 ms block
        val blocks = DoubleArray(hops.size - 3) { (hops[it] + hops[it + 1] + hops[it + 2] + hops[it + 3]) / 4.0 }
        fun lk(e: Double) = -0.691 + 10.0 * log10(e)
        val loud = blocks.filter { it > 0.0 && lk(it) > -70.0 }
        if (loud.isEmpty()) return null
        val relative = lk(loud.average()) - 10.0
        val gated = loud.filter { lk(it) > relative }
        if (gated.isEmpty()) return null
        val lufs = lk(gated.average())
        val peakDb = if (peak > 0f) 20.0 * log10(peak.toDouble()) else -120.0
        return Loudness(lufs.toFloat(), peakDb.toFloat())
    }
}
