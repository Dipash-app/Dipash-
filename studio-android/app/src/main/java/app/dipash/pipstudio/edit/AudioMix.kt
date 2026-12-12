package app.dipash.pipstudio.edit

import app.dipash.pipstudio.audio.AudioDecoder
import app.dipash.pipstudio.audio.Resampler
import app.dipash.pipstudio.audio.FloatBuilder
import app.dipash.pipstudio.model.Project
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Mixes the soundtrack: your narration in the middle, music beds that get quieter while you speak (and fade in and
 * out), and sound effects. Works in one-second blocks from files on disk, so a 7-minute video needs little memory.
 * Output: 44.1 kHz stereo WAV.
 */
object AudioMix {
    private const val RATE = 44100

    /** Narration loudness every 10 ms, and which of those frames are speech. */
    fun speechFrames(narration: ShortArray): BooleanArray {
        val hop = RATE / 100
        val n = narration.size / hop
        val rms = FloatArray(n) { f -> var s = 0.0; for (k in f * hop until (f + 1) * hop) { val v = narration[k] / 32768.0; s += v * v }; sqrt(s / hop).toFloat() }
        if (n == 0) return BooleanArray(0)
        val sorted = rms.sortedArray()
        val floor = sorted[(n * 0.1).toInt()]; val peak = sorted[min(n - 1, (n * 0.95).toInt())]
        val thr = floor + 0.2f * (peak - floor)
        // hold speech on through short gaps so the music doesn't pump between words
        val raw = BooleanArray(n) { rms[it] > thr }
        val out = BooleanArray(n)
        var hold = 0
        for (f in 0 until n) { if (raw[f]) hold = 35; out[f] = hold > 0; if (hold > 0) hold-- }
        return out
    }

    /** Gain for the music under speech: down to [duckTo] while you talk, 80 ms down, 600 ms back up. */
    fun duckEnvelope(speech: BooleanArray, duckTo: Float = 0.3f): FloatArray {
        val env = FloatArray(speech.size)
        var g = 1f
        for (f in speech.indices) {
            val target = if (speech[f]) duckTo else 1f
            g += (target - g) * (if (target < g) 0.12f else 0.017f)
            env[f] = g
        }
        return env
    }

    /** The samples of a 16-bit mono WAV, read straight into one array (the file itself is not loaded first). */
    private fun readWavShorts(f: File): ShortArray = RandomAccessFile(f, "r").use { raf ->
        val hdr = ByteArray(8)
        val hb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
        val len = raf.length()
        var pos = 12L
        while (pos + 8 <= len) {
            raf.seek(pos); raf.readFully(hdr)
            val id = String(hdr, 0, 4, Charsets.US_ASCII); val size = hb.getInt(4).toLong() and 0xFFFFFFFFL
            if (id == "data") {
                val n = (min(size, len - pos - 8) / 2).toInt()
                val out = ShortArray(n)
                val buf = ByteArray(1 shl 16)
                val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
                var i = 0
                while (i < n) {
                    val m = min(buf.size / 2, n - i)
                    raf.readFully(buf, 0, m * 2)
                    for (j in 0 until m) out[i + j] = bb.getShort(j * 2)
                    i += m
                }
                return@use out
            }
            pos += 8 + size + (size and 1L)
        }
        ShortArray(0)
    }

    /** Decode any audio file to raw 44.1 kHz stereo 16-bit in a temp file; returns frames. */
    private fun toRawStereo(src: File, out: File, cancelled: () -> Boolean): Long {
        var frames = 0L
        DataOutputStream(out.outputStream().buffered(1 shl 16)).use { os ->
            var rl: Resampler? = null; var rr: Resampler? = null
            val bl = FloatBuilder(8192); val br = FloatBuilder(8192)
            AudioDecoder.decode(src, cancelled) { pcm, count, rate, ch ->
                if (rl?.inRate != rate) { rl = Resampler(rate, RATE); rr = Resampler(rate, RATE) }
                var k = 0
                while (k + ch <= count) {
                    val l = pcm[k] / 32768f; val r = pcm[k + if (ch > 1) 1 else 0] / 32768f
                    rl!!.push(l, bl); rr!!.push(r, br)
                    k += ch
                }
                val a = bl.toArray(); val b = br.toArray()
                val n = min(a.size, b.size)
                val buf = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until n) { buf.putShort((a[i].coerceIn(-1f, 1f) * 32767).toInt().toShort()); buf.putShort((b[i].coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
                os.write(buf.array())
                frames += n
                bl.clear(); br.clear()
            }
        }
        return frames
    }

    fun mix(p: Project, dir: File, totalSec: Double, out: File, cancelled: () -> Boolean, progress: (Float) -> Unit) {
        val narration = p.audioFile?.let { File(dir, it) }?.takeIf { it.exists() }?.let {
            if (it.name.endsWith(".wav")) readWavShorts(it) else {
                // any other format: decode to mono 44.1 kHz
                val f = Voice.decodeMono(it, cancelled); ShortArray(f.size) { i -> (f[i].coerceIn(-1f, 1f) * 32767).toInt().toShort() }
            }
        } ?: ShortArray(0)
        val env = duckEnvelope(speechFrames(narration))
        val total = (totalSec * RATE).toLong()
        val tmp = File(dir, "mix-tmp").apply { mkdirs() }
        // each music bed / effect as raw stereo on disk, with where it plays
        class Bed(val raw: RandomAccessFile, val frames: Long, val start: Long, val end: Long, val item: AudioItem)
        val beds = p.edit.audio.mapNotNull { item ->
            val asset = p.edit.asset(item.assetId) ?: return@mapNotNull null
            val src = File(dir, asset.file ?: return@mapNotNull null)
            if (!src.exists()) return@mapNotNull null
            val raw = File(tmp, "${item.id}.raw")
            val frames = toRawStereo(src, raw, cancelled)
            val start = (EditTiming.wordTime(p, item.firstWord) * RATE).toLong()
            val end = item.lastWord?.let { (EditTiming.wordEnd(p, it) * RATE).toLong() } ?: if (item.sfx) start + frames else total
            Bed(RandomAccessFile(raw, "r"), frames, start, min(end, total), item)
        }
        try {
            RandomAccessFile(out, "rw").use { f ->
                f.setLength(0)
                val data = total * 4
                val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                h.put("RIFF".toByteArray()).putInt((36 + data).toInt()).put("WAVE".toByteArray())
                h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(RATE).putInt(RATE * 4).putShort(4).putShort(16)
                h.put("data".toByteArray()).putInt(data.toInt())
                f.write(h.array())
                val block = RATE
                val bedBuf = ByteArray(block * 4)
                val mixL = FloatArray(block); val mixR = FloatArray(block)
                var t = 0L
                while (t < total) {
                    if (cancelled()) throw InterruptedException()
                    val n = min(block.toLong(), total - t).toInt()
                    for (i in 0 until n) {
                        val v = if (t + i < narration.size) narration[(t + i).toInt()] / 32768f else 0f
                        mixL[i] = v; mixR[i] = v
                    }
                    for (b in beds) {
                        val s = max(t, b.start); val e = min(t + n, b.end)
                        if (e <= s) continue
                        // read the bed's samples for [s, e) in one or two runs (music loops; effects play once)
                        var pos = s
                        while (pos < e && b.frames > 0) {
                            var src = pos - b.start
                            if (src >= b.frames) { if (b.item.sfx) break; src %= b.frames }
                            val run = min(e - pos, b.frames - src).toInt()
                            b.raw.seek(src * 4)
                            b.raw.readFully(bedBuf, ((pos - t) * 4).toInt(), run * 4)
                            pos += run
                        }
                        for (pos in s until e) {
                            val i = (pos - t).toInt()
                            val l = ((bedBuf[i * 4].toInt() and 0xFF) or (bedBuf[i * 4 + 1].toInt() shl 8)).toShort() / 32768f
                            val r = ((bedBuf[i * 4 + 2].toInt() and 0xFF) or (bedBuf[i * 4 + 3].toInt() shl 8)).toShort() / 32768f
                            // fades: 1 s in, 1.5 s out (music), 10 ms for effects
                            val fadeIn = if (b.item.sfx) 441 else RATE
                            val fadeOut = if (b.item.sfx) 441 else RATE * 3 / 2
                            val fi = min(1f, (pos - b.start).toFloat() / fadeIn); val fo = min(1f, (b.end - pos).toFloat() / fadeOut)
                            val duck = if (b.item.duck && !b.item.sfx) env.getOrElse((pos / (RATE / 100)).toInt()) { 1f } else 1f
                            val g = b.item.volume * fi * fo * duck
                            mixL[i] += l * g; mixR[i] += r * g
                        }
                        java.util.Arrays.fill(bedBuf, 0)
                    }
                    val buf = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until n) {
                        // gentle limiter so music + voice never clip
                        buf.putShort((softClip(mixL[i]) * 32767).toInt().toShort()); buf.putShort((softClip(mixR[i]) * 32767).toInt().toShort())
                    }
                    f.write(buf.array())
                    t += n
                    progress(t.toFloat() / total)
                }
            }
        } finally {
            beds.forEach { runCatching { it.raw.close() } }
            tmp.deleteRecursively()
        }
    }

    private fun softClip(x: Float) = if (x > 0.9f) 0.9f + 0.1f * kotlin.math.tanh((x - 0.9f) / 0.1f) else if (x < -0.9f) -0.9f + 0.1f * kotlin.math.tanh((x + 0.9f) / 0.1f) else x
}
