package app.dipash.pipstudio.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Decodes any audio file Android can read (mp3, m4a, wav, ogg, opus, flac, the audio track of a video). */
object AudioDecoder {

    class Info(val sampleRate: Int, val channels: Int, val durationUs: Long, val mime: String)

    fun info(file: File): Info {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.absolutePath)
            val track = audioTrack(ex) ?: error("This file has no audio track.")
            val f = ex.getTrackFormat(track)
            return Info(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) else 0L,
                f.getString(MediaFormat.KEY_MIME) ?: "")
        } finally { ex.release() }
    }

    private fun audioTrack(ex: MediaExtractor): Int? =
        (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }

    /**
     * Streams 16-bit PCM to [onPcm] (interleaved samples, count, sample rate, channels). Nothing is held in memory
     * beyond one codec buffer, so hour-long files are fine. [onPcm] may be called with a new rate/channel count
     * if the decoder changes its output format.
     */
    fun decode(file: File, cancelled: () -> Boolean = { false }, onPcm: (ShortArray, Int, Int, Int) -> Unit) {
        val ex = MediaExtractor()
        ex.setDataSource(file.absolutePath)
        val track = audioTrack(ex) ?: run { ex.release(); error("This file has no audio track.") }
        ex.selectTrack(track)
        val format = ex.getTrackFormat(track)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var pcmFloat = false
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var buf = ShortArray(0)
        try {
            while (!cancelled()) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = codec.outputFormat
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    pcmFloat = of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        of.getInteger(MediaFormat.KEY_PCM_ENCODING) == android.media.AudioFormat.ENCODING_PCM_FLOAT
                } else if (o >= 0) {
                    if (info.size > 0) {
                        val bb = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                        bb.position(info.offset); bb.limit(info.offset + info.size)
                        val count: Int
                        if (pcmFloat) {
                            val fb = bb.asFloatBuffer()
                            count = fb.remaining()
                            if (buf.size < count) buf = ShortArray(count)
                            for (k in 0 until count) buf[k] = (fb.get().coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                        } else {
                            val sb = bb.asShortBuffer()
                            count = sb.remaining()
                            if (buf.size < count) buf = ShortArray(count)
                            sb.get(buf, 0, count)
                        }
                        onPcm(buf, count, rate, channels)
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            ex.release()
        }
    }

    /** The whole file as mono float samples at 16 kHz, for analysis. 10 minutes is about 38 MB. */
    fun decodeMono16k(file: File, cancelled: () -> Boolean = { false }): FloatArray {
        // sized from the file's length up front, so the array isn't regrown (and copied) while decoding
        val expected = runCatching { info(file).durationUs * ANALYSIS_RATE / 1_000_000 + ANALYSIS_RATE }.getOrDefault(0L)
        val out = FloatBuilder(expected.coerceIn(1L shl 16, Int.MAX_VALUE / 2L).toInt())
        var resampler: Resampler? = null
        decode(file, cancelled) { pcm, count, rate, channels ->
            val r = resampler?.takeIf { it.inRate == rate } ?: Resampler(rate, ANALYSIS_RATE).also { resampler = it }
            var k = 0
            while (k + channels <= count) {
                var s = 0f
                for (c in 0 until channels) s += pcm[k + c]
                r.push(s / (channels * 32768f), out)
                k += channels
            }
        }
        return out.toArray()
    }

    const val ANALYSIS_RATE = 16000
}

/** Growable float array without boxing. */
class FloatBuilder(capacity: Int = 1 shl 16) {
    private var a = FloatArray(capacity)
    var size = 0; private set
    fun add(v: Float) {
        if (size == a.size) a = a.copyOf(a.size + max(a.size shr 1, 1024))
        a[size++] = v
    }
    fun addAll(v: FloatArray) { for (x in v) add(x) }
    fun addSilence(n: Int) { repeat(n) { add(0f) } }
    fun toArray(): FloatArray = if (size == a.size) a else a.copyOf(size)
    /** The backing array (valid up to [size]); for handing a block on without copying. */
    fun raw(): FloatArray = a
    fun clear() { size = 0 }
}

/** Streaming sample-rate converter: a low-pass (two cascaded biquads) to stop aliasing, then linear interpolation.
 *  Plenty for speech analysis; not meant for music playback. */
class Resampler(val inRate: Int, private val outRate: Int) {
    private val step = inRate.toDouble() / outRate
    private var pos = 0.0
    private var prev = 0f
    private var have = false
    private val lp1 = Biquad.lowPass(inRate, 0.45 * outRate)
    private val lp2 = Biquad.lowPass(inRate, 0.45 * outRate)

    fun push(x: Float, out: FloatBuilder) {
        val y = if (inRate > outRate) lp2.run(lp1.run(x)) else x
        if (!have) { prev = y; have = true; out.add(y); pos = step; return }
        // output samples falling between prev (index 0) and y (index 1)
        while (pos <= 1.0) {
            out.add((prev + (y - prev) * pos).toFloat())
            pos += step
        }
        pos -= 1.0
        prev = y
    }

    fun resampleAll(input: FloatArray): FloatArray {
        val out = FloatBuilder(input.size * outRate / inRate + 16)
        for (x in input) push(x, out)
        return out.toArray()
    }
}

class Biquad(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double) {
    private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
    fun run(x: Float): Float {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x.toDouble(); y2 = y1; y1 = y
        return y.toFloat()
    }
    companion object {
        fun lowPass(rate: Int, cutoff: Double, q: Double = 1 / sqrt(2.0)): Biquad {
            val w = 2 * PI * cutoff.coerceAtMost(rate * 0.49) / rate
            val alpha = sin(w) / (2 * q)
            val c = cos(w)
            val a0 = 1 + alpha
            return Biquad((1 - c) / 2 / a0, (1 - c) / a0, (1 - c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
        }
    }
}
