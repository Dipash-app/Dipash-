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
        val db = FloatArray(frames) { f ->
            var s = 0.0
            for (k in f * hop until min(samples.size, (f + 1) * hop)) s += samples[k] * samples[k]
            (10 * log10(s / hop + 1e-10)).toFloat()
        }
        return silencesFromDb(db, hop.toDouble() / rate, minLen)
    }

    /** Silent stretches of a take file, measured while it is decoded (the whole take is never held in memory). */
    fun silences(file: File, cancelled: () -> Boolean = { false }, minLen: Double = 0.25): List<ClosedFloatingPointRange<Double>> {
        val hop = RATE / 50
        val db = FloatBuilder(1 shl 14)
        var acc = 0.0; var n = 0
        decodeMonoBlocks(file, cancelled) { x, count ->
            for (i in 0 until count) {
                acc += x[i] * x[i]
                if (++n == hop) { db.add((10 * log10(acc / hop + 1e-10)).toFloat()); acc = 0.0; n = 0 }
            }
        }
        return silencesFromDb(db.toArray(), hop.toDouble() / RATE, minLen)
    }

    /** Silences from per-frame loudness in dB; [frameSec] is the length of one frame. */
    fun silencesFromDb(db: FloatArray, frameSec: Double, minLen: Double = 0.25): List<ClosedFloatingPointRange<Double>> {
        val frames = db.size
        if (frames == 0) return emptyList()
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
                val len = (f - start) * frameSec
                if (len >= minLen) out += (start * frameSec)..(f * frameSec)
                start = -1
            }
        }
        return out
    }

    /* ---------- audio ---------- */

    /** A take file as mono floats at 44.1 kHz. Holds the whole take: only for short clips. */
    fun decodeMono(file: File, cancelled: () -> Boolean = { false }): FloatArray {
        val out = FloatBuilder(1 shl 16)
        decodeMonoBlocks(file, cancelled) { x, n -> for (i in 0 until n) out.add(x[i]) }
        return out.toArray()
    }

    /** Streams a take file as mono 44.1 kHz floats, a few thousand samples at a time. */
    fun decodeMonoBlocks(file: File, cancelled: () -> Boolean = { false }, onBlock: (FloatArray, Int) -> Unit) {
        val out = FloatBuilder(1 shl 14)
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
            if (out.size > 0) { onBlock(out.raw(), out.size); out.clear() }
        }
        if (cancelled()) throw java.util.concurrent.CancellationException()
    }

    private const val CACHE = ".voice-cache"

    /** A take decoded once to raw 16-bit mono 44.1 kHz on disk, so pieces can be read without holding the take. */
    private fun pcmCache(projectDir: File, rel: String, cancelled: () -> Boolean): File {
        val src = File(projectDir, rel)
        val out = File(projectDir, "$CACHE/${rel.replace('/', '_')}.pcm")
        if (out.length() > 0 && out.lastModified() >= src.lastModified()) return out
        out.parentFile?.mkdirs()
        val tmp = File(out.path + ".part")
        try {
            tmp.outputStream().buffered(1 shl 16).use { os ->
                var bytes = ByteArray(0)
                decodeMonoBlocks(src, cancelled) { x, n ->
                    if (bytes.size < n * 2) bytes = ByteArray(n * 2)
                    for (i in 0 until n) {
                        val v = (x[i].coerceIn(-1f, 1f) * 32767).toInt()
                        bytes[i * 2] = v.toByte(); bytes[i * 2 + 1] = (v shr 8).toByte()
                    }
                    os.write(bytes, 0, n * 2)
                }
            }
        } catch (e: Throwable) { tmp.delete(); throw e }
        if (!tmp.renameTo(out)) { tmp.delete(); error("Could not save the decoded narration.") }
        return out
    }

    /**
     * Build the narration file from the pieces: joined with 10 ms fades (no clicks), low rumble removed, quiet hiss
     * between words pushed down, and the speech brought to an even level. Writes 16-bit mono WAV.
     *
     * Works from files on disk in blocks (decoded takes, then a float work file), so memory use stays small however
     * long the narration is. A 7-minute narration held in memory as floats needs well over 100 MB while it grows,
     * which ran phones out of memory.
     */
    fun build(projectDir: File, segments: List<VoiceSegment>, settings: VoiceSettings, out: File, cancelled: () -> Boolean = { false }) {
        out.parentFile?.mkdirs()
        val work = File(out.parentFile, out.name + ".f32")
        val files = HashMap<String, RandomAccessFile>()
        val fade = RATE / 100
        val hop10 = RATE / 100; val hop20 = RATE / 50
        val block = 1 shl 14
        val bytes = ByteArray(block * 4)
        val io = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        try {
            /* pass 1: join the pieces (and take out rumble) into the work file; loudness every 10 ms for the gate */
            val rms10 = FloatBuilder(1 shl 14)
            var acc = 0.0; var accN = 0
            var total = 0L
            val hp1 = highPass(80.0); val hp2 = highPass(80.0)
            RandomAccessFile(work, "rw").use { w ->
                w.setLength(0)
                val inBytes = ByteArray(block * 2)
                val inBuf = ByteBuffer.wrap(inBytes).order(ByteOrder.LITTLE_ENDIAN)
                io.clear()
                for (s in segments) {
                    if (cancelled()) throw java.util.concurrent.CancellationException()
                    val src = files.getOrPut(s.file) { RandomAccessFile(pcmCache(projectDir, s.file, cancelled), "r") }
                    val len = src.length() / 2
                    val a = (s.inSec * RATE).toLong().coerceIn(0, len); val b = (s.outSec * RATE).toLong().coerceIn(a, len)
                    val n = (b - a).toInt()
                    src.seek(a * 2)
                    var i = 0
                    while (i < n) {
                        val m = min(block, n - i)
                        src.readFully(inBytes, 0, m * 2)
                        for (j in 0 until m) {
                            val k = i + j
                            val g = min(1f, min(k, n - 1 - k).toFloat() / fade)
                            var v = inBuf.getShort(j * 2) / 32768f * g
                            if (settings.reduceNoise) v = hp2.run(hp1.run(v))
                            io.putFloat(v)
                            if (!io.hasRemaining()) { w.write(bytes); io.clear() }
                            acc += v * v
                            if (++accN == hop10) { rms10.add(sqrt(acc / hop10).toFloat()); acc = 0.0; accN = 0 }
                        }
                        i += m
                    }
                    total += n
                }
                w.write(bytes, 0, io.position())
            }

            /* pass 2: gate the hiss between words (in place); loudness every 20 ms and the peak for levelling */
            var gain = 1f
            if (settings.reduceNoise || settings.normalise) {
                val gate = if (settings.reduceNoise) Gate(rms10.toArray(), hop10) else null
                val rms20 = FloatBuilder(1 shl 14)
                var peak = 0f; acc = 0.0; accN = 0
                RandomAccessFile(work, "rw").use { w ->
                    var pos = 0L
                    while (pos < total) {
                        if (cancelled()) throw java.util.concurrent.CancellationException()
                        val m = min(block.toLong(), total - pos).toInt()
                        w.seek(pos * 4); w.readFully(bytes, 0, m * 4)
                        for (j in 0 until m) {
                            var v = io.getFloat(j * 4)
                            if (gate != null) { v = gate.next(v); io.putFloat(j * 4, v) }
                            peak = max(peak, kotlin.math.abs(v))
                            acc += v * v
                            if (++accN == hop20) { rms20.add(sqrt(acc / hop20).toFloat()); acc = 0.0; accN = 0 }
                        }
                        if (gate != null) { w.seek(pos * 4); w.write(bytes, 0, m * 4) }
                        pos += m
                    }
                }
                if (settings.normalise) gain = levelGain(rms20.toArray(), peak)
            }

            /* pass 3: the WAV */
            val tmp = File(out.parentFile, out.name + ".part")
            RandomAccessFile(work, "r").use { w ->
                RandomAccessFile(tmp, "rw").use { f ->
                    f.setLength(0)
                    f.write(wavHeader(total * 2, RATE, 1))
                    val ob = ByteArray(block * 2)
                    val obb = ByteBuffer.wrap(ob).order(ByteOrder.LITTLE_ENDIAN)
                    var pos = 0L
                    while (pos < total) {
                        if (cancelled()) throw java.util.concurrent.CancellationException()
                        val m = min(block.toLong(), total - pos).toInt()
                        w.readFully(bytes, 0, m * 4)
                        for (j in 0 until m) obb.putShort(j * 2, ((io.getFloat(j * 4) * gain).coerceIn(-1f, 1f) * 32767).toInt().toShort())
                        f.write(ob, 0, m * 2)
                        pos += m
                    }
                }
            }
            out.delete()
            if (!tmp.renameTo(out)) error("Could not save the narration.")
        } finally {
            files.values.forEach { runCatching { it.close() } }
            work.delete()
            // forget decoded takes that are no longer used
            val keep = segments.map { "${it.file.replace('/', '_')}.pcm" }.toSet()
            File(projectDir, CACHE).listFiles()?.forEach { if (it.name !in keep) it.delete() }
        }
    }

    /** Downward expander: frames near the noise floor are turned down by up to 12 dB, smoothly; one sample at a time. */
    private class Gate(private val rms: FloatArray, private val hop: Int) {
        private val frames = rms.size
        private val floor = if (frames < 10) 0f else rms.sortedArray()[(frames * 0.1).toInt()].coerceAtLeast(1e-5f)
        private val open = floor * 4
        private var g = 1f
        private var k = 0L
        fun next(v: Float): Float {
            val f = (k++ / hop).toInt()
            if (frames < 10 || f >= frames) return v   // too short to judge, or the last part-frame: untouched
            val target = if (rms[f] >= open) 1f else (0.25f + 0.75f * ((rms[f] - floor) / (open - floor)).coerceIn(0f, 1f))
            g += (target - g) * (if (target > g) 0.02f else 0.002f)   // fast open, slow close
            return v * g
        }
    }

    /** Gain that brings speech to about -18 dBFS (voiced frames' RMS), never above -1 dBFS peak. */
    private fun levelGain(rms: FloatArray, peak: Float): Float {
        if (rms.isEmpty()) return 1f
        val voiced = rms.sortedArray().let { it.copyOfRange((it.size * 0.6).toInt(), it.size) }
        val level = voiced.average().toFloat().coerceAtLeast(1e-4f)
        val gain = 10f.pow(-18f / 20) / level
        return min(gain, 10f.pow(-1f / 20) / peak.coerceAtLeast(1e-4f))
    }

    private fun wavHeader(dataBytes: Long, rate: Int, channels: Int): ByteArray {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt((36 + dataBytes).toInt()).put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate).putInt(rate * channels * 2)
            .putShort((channels * 2).toShort()).putShort(16)
        h.put("data".toByteArray()).putInt(dataBytes.toInt())
        return h.array()
    }

    private fun highPass(cut: Double): Biquad {
        val w = 2 * PI * cut / RATE
        val alpha = sin(w) / (2 * sqrt(0.5)); val c = cos(w); val a0 = 1 + alpha
        return Biquad((1 + c) / 2 / a0, -(1 + c) / a0, (1 + c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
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
