package app.dipash.pipstudio.edit

import app.dipash.pipstudio.audio.AudioDecoder
import app.dipash.pipstudio.audio.Biquad
import app.dipash.pipstudio.audio.FloatBuilder
import app.dipash.pipstudio.audio.Resampler
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Narration editing: the voice-over is a list of pieces of take files, played in order. */
object Voice {
    const val RATE = 44100

    /* ---------- pure list operations (tested) ---------- */

    /** Total narration length. */
    fun length(segments: List<VoiceSegment>) = segments.sumOf { it.length }

    /** Remove the narration between [a] and [b] seconds and put [insert] there (re-record one sentence). */
    fun replaceRange(segments: List<VoiceSegment>, a: Double, b: Double, insert: List<VoiceSegment>): List<VoiceSegment> {
        val out = mutableListOf<VoiceSegment>()
        var t = 0.0
        var inserted = false
        for (s in segments) {
            val s0 = t; val s1 = t + s.length
            when {
                s1 <= a || s0 >= b -> {
                    if (s0 >= b && !inserted) { out += insert; inserted = true }
                    out += s
                }
                else -> {
                    if (s0 < a) out += s.copy(outSec = s.inSec + (a - s0))
                    if (!inserted) { out += insert; inserted = true }
                    if (s1 > b) out += s.copy(inSec = s.inSec + (b - s0))
                }
            }
            t = s1
        }
        if (!inserted) out += insert
        return out.filter { it.length > 0.005 }
    }

    /**
     * Shorten pauses: [silences] are silent stretches of the segment's file (seconds in the file). Any pause longer
     * than [maxPause] is cut down to [maxPause] (half kept on each side). The edges of the take are trimmed to
     * a short lead-in and tail.
     */
    fun shortenPauses(seg: VoiceSegment, silences: List<ClosedFloatingPointRange<Double>>, maxPause: Double, edge: Double = 0.15): List<VoiceSegment> {
        if (maxPause <= 0) return listOf(seg)
        val cuts = mutableListOf<Pair<Double, Double>>() // ranges to drop
        for (r in silences) {
            val s = max(r.start, seg.inSec); val e = min(r.endInclusive, seg.outSec)
            if (e <= s) continue
            when {
                s <= seg.inSec + 0.001 -> if (e - s > edge) cuts += s to (e - edge)               // leading silence
                e >= seg.outSec - 0.001 -> if (e - s > edge) cuts += (s + edge) to e             // trailing silence
                e - s > maxPause -> cuts += (s + maxPause / 2) to (e - maxPause / 2)
            }
        }
        if (cuts.isEmpty()) return listOf(seg)
        val out = mutableListOf<VoiceSegment>()
        var from = seg.inSec
        for ((c0, c1) in cuts.sortedBy { it.first }) {
            if (c0 > from) out += seg.copy(inSec = from, outSec = c0)
            from = max(from, c1)
        }
        if (seg.outSec > from) out += seg.copy(inSec = from)
        return out.filter { it.length > 0.02 }
    }

    /** Silent stretches (seconds) in a mono signal, from frame loudness relative to the speech level. */
    fun silences(samples: FloatArray, rate: Int, minLen: Double = 0.25): List<ClosedFloatingPointRange<Double>> {
        val hop = rate / 50 // 20 ms
        val frames = samples.size / hop
        if (frames == 0) return emptyList()
        val db = FloatArray(frames) { f ->
            var s = 0.0
            for (k in f * hop until min(samples.size, (f + 1) * hop)) s += samples[k] * samples[k]
            (10 * log10(s / hop + 1e-10)).toFloat()
        }
        val sorted = db.sortedArray()
        val floor = sorted[(frames * 0.1).toInt()]
        val peak = sorted[min(frames - 1, (frames * 0.95).toInt())]
        val thr = floor + 0.22f * (peak - floor)
        val out = mutableListOf<ClosedFloatingPointRange<Double>>()
        var start = -1
        for (f in 0..frames) {
            val quiet = f < frames && db[f] < thr
            if (quiet && start < 0) start = f
            if (!quiet && start >= 0) {
                val len = (f - start) * hop.toDouble() / rate
                if (len >= minLen) out += (start * hop.toDouble() / rate)..(f * hop.toDouble() / rate)
                start = -1
            }
        }
        return out
    }

    /* ---------- audio ---------- */

    /** A take file as mono floats at 44.1 kHz. */
    fun decodeMono(file: File, cancelled: () -> Boolean = { false }): FloatArray {
        val out = FloatBuilder(1 shl 20)
        var r: Resampler? = null
        AudioDecoder.decode(file, cancelled) { pcm, count, rate, ch ->
            val rs = r?.takeIf { it.inRate == rate } ?: Resampler(rate, RATE).also { r = it }
            var k = 0
            while (k + ch <= count) {
                var s = 0f
                for (c in 0 until ch) s += pcm[k + c]
                rs.push(s / (ch * 32768f), out)
                k += ch
            }
        }
        return out.toArray()
    }

    /**
     * Build the narration file from the pieces: joined with 10 ms fades (no clicks), low rumble removed, quiet hiss
     * between words pushed down, and the speech brought to an even level. Writes 16-bit mono WAV.
     */
    fun build(projectDir: File, segments: List<VoiceSegment>, settings: VoiceSettings, out: File, cancelled: () -> Boolean = { false }) {
        val cache = HashMap<String, FloatArray>()
        val joined = FloatBuilder(1 shl 22)
        val fade = RATE / 100
        for (s in segments) {
            val src = cache.getOrPut(s.file) { decodeMono(File(projectDir, s.file), cancelled) }
            val a = (s.inSec * RATE).toInt().coerceIn(0, src.size); val b = (s.outSec * RATE).toInt().coerceIn(a, src.size)
            val n = b - a
            for (i in 0 until n) {
                val g = min(1f, min(i, n - 1 - i).toFloat() / fade)
                joined.add(src[a + i] * g)
            }
        }
        val x = joined.toArray()
        if (settings.reduceNoise) {
            val hp1 = highPass(80.0); val hp2 = highPass(80.0)
            for (i in x.indices) x[i] = hp2.run(hp1.run(x[i]))
            gate(x)
        }
        if (settings.normalise) normalise(x)
        writeWav(out, x, RATE)
    }

    private fun highPass(cut: Double): Biquad {
        val w = 2 * PI * cut / RATE
        val alpha = sin(w) / (2 * sqrt(0.5)); val c = cos(w); val a0 = 1 + alpha
        return Biquad((1 + c) / 2 / a0, -(1 + c) / a0, (1 + c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
    }

    /** Downward expander: frames near the noise floor are turned down by up to 12 dB, smoothly. */
    private fun gate(x: FloatArray) {
        val hop = RATE / 100
        val frames = x.size / hop
        if (frames < 10) return
        val rms = FloatArray(frames) { f -> var s = 0.0; for (k in f * hop until (f + 1) * hop) s += x[k] * x[k]; sqrt(s / hop).toFloat() }
        val floor = rms.sortedArray()[(frames * 0.1).toInt()].coerceAtLeast(1e-5f)
        val open = floor * 4
        var g = 1f
        for (f in 0 until frames) {
            val target = if (rms[f] >= open) 1f else (0.25f + 0.75f * ((rms[f] - floor) / (open - floor)).coerceIn(0f, 1f))
            for (k in f * hop until (f + 1) * hop) {
                g += (target - g) * (if (target > g) 0.02f else 0.002f)   // fast open, slow close
                x[k] *= g
            }
        }
    }

    /** Speech to about -18 dBFS (voiced frames' RMS), never above -1 dBFS peak. */
    private fun normalise(x: FloatArray) {
        val hop = RATE / 50
        val frames = x.size / hop
        if (frames == 0) return
        val rms = FloatArray(frames) { f -> var s = 0.0; for (k in f * hop until (f + 1) * hop) s += x[k] * x[k]; sqrt(s / hop).toFloat() }
        val voiced = rms.sortedArray().let { it.copyOfRange((it.size * 0.6).toInt(), it.size) }
        val level = voiced.average().toFloat().coerceAtLeast(1e-4f)
        var gain = 10f.pow(-18f / 20) / level
        var peak = 0f
        for (v in x) peak = max(peak, kotlin.math.abs(v))
        gain = min(gain, 10f.pow(-1f / 20) / peak.coerceAtLeast(1e-4f))
        for (i in x.indices) x[i] *= gain
    }

    fun writeWav(out: File, x: FloatArray, rate: Int, channels: Int = 1) {
        out.parentFile?.mkdirs()
        val tmp = File(out.parentFile, out.name + ".part")
        RandomAccessFile(tmp, "rw").use { f ->
            f.setLength(0)
            val dataBytes = x.size * 2
            val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
            h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate).putInt(rate * channels * 2)
                .putShort((channels * 2).toShort()).putShort(16)
            h.put("data".toByteArray()).putInt(dataBytes)
            f.write(h.array())
            val buf = ByteBuffer.allocate(1 shl 16).order(ByteOrder.LITTLE_ENDIAN)
            for (v in x) {
                if (buf.remaining() < 2) { f.write(buf.array(), 0, buf.position()); buf.clear() }
                buf.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
            }
            f.write(buf.array(), 0, buf.position())
        }
        tmp.renameTo(out)
    }
}
