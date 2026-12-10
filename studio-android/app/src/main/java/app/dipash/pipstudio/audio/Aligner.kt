package app.dipash.pipstudio.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * Word-level forced alignment of a known script to a narration recording (a port of studio/align/align.py).
 *  1. A reference reading of the script, with known word boundaries (from the phone's text-to-speech).
 *  2. MFCC + delta + energy features for both.
 *  3. Banded dynamic time warping maps reference frames to the real recording.
 *  4. Each word's boundaries are carried through the warp and snapped to the recording's speech/silence edges.
 * The script text is never changed: only the timing comes from the audio.
 */

const val SR = 16000
const val HOP = 320               // 20 ms frames
const val FPS = SR.toDouble() / HOP
private const val NFFT = 512
private const val NMELS = 40
private const val NMFCC = 14

/** Reference speech with the sample range of every word inside it. */
class Reference(val audio: FloatArray, val bounds: List<IntRange>)

data class Timing(val start: Double, val end: Double)

object Features {
    private val window = FloatArray(NFFT) { (0.5 - 0.5 * cos(2 * PI * it / NFFT)).toFloat() }
    private val melBank: Array<FloatArray> by lazy { melFilters() }
    private val dct: Array<FloatArray> by lazy {
        Array(NMFCC) { k -> FloatArray(NMELS) { n ->
            val s = if (k == 0) sqrt(1.0 / NMELS) else sqrt(2.0 / NMELS)
            (s * cos(PI / NMELS * (n + 0.5) * k)).toFloat()
        } }
    }

    private fun hzToMel(f: Double) = 2595 * log10(1 + f / 700)
    private fun melToHz(m: Double) = 700 * (Math.pow(10.0, m / 2595) - 1)

    private fun melFilters(): Array<FloatArray> {
        val bins = NFFT / 2 + 1
        val lo = hzToMel(0.0); val hi = hzToMel(SR / 2.0)
        val pts = DoubleArray(NMELS + 2) { melToHz(lo + (hi - lo) * it / (NMELS + 1)) }
        val freqs = DoubleArray(bins) { it * SR.toDouble() / NFFT }
        return Array(NMELS) { m ->
            FloatArray(bins) { b ->
                val f = freqs[b]
                val l = pts[m]; val c = pts[m + 1]; val r = pts[m + 2]
                val v = when { f < l || f > r -> 0.0; f <= c -> (f - l) / (c - l); else -> (r - f) / (r - c) }
                (v * 2 / (r - l)).toFloat() // Slaney-style area normalisation
            }
        }
    }

    fun frameCount(n: Int) = 1 + n / HOP

    /** Frame energy (RMS) with centred frames, like librosa. */
    fun rms(audio: FloatArray): FloatArray {
        val frames = frameCount(audio.size)
        return FloatArray(frames) { f ->
            val c = f * HOP
            var s = 0.0
            for (k in -NFFT / 2 until NFFT / 2) {
                val idx = reflect(c + k, audio.size)
                val x = if (idx >= 0) audio[idx] else 0f
                s += x * x
            }
            sqrt(s / NFFT).toFloat()
        }
    }

    private fun reflect(i: Int, n: Int): Int {
        if (n <= 1) return if (n == 1) 0 else -1
        var k = i
        while (k < 0 || k >= n) k = if (k < 0) -k else 2 * (n - 1) - k
        return k
    }

    /** 13 MFCCs (c0 dropped: that's loudness) + their deltas, normalised per dimension, + 1.5 × normalised log energy. */
    fun compute(audio: FloatArray): Array<FloatArray> {
        val frames = frameCount(audio.size)
        val re = DoubleArray(NFFT); val im = DoubleArray(NFFT)
        val mel = DoubleArray(NMELS)
        val mfcc = Array(frames) { FloatArray(NMFCC - 1) }
        for (f in 0 until frames) {
            val c = f * HOP
            for (k in 0 until NFFT) {
                val idx = reflect(c + k - NFFT / 2, audio.size)
                re[k] = (if (idx >= 0) audio[idx] else 0f).toDouble() * window[k]
                im[k] = 0.0
            }
            fft(re, im)
            for (m in 0 until NMELS) {
                var s = 0.0
                val w = melBank[m]
                for (b in 0..NFFT / 2) if (w[b] != 0f) s += w[b] * (re[b] * re[b] + im[b] * im[b])
                mel[m] = 10 * log10(max(s, 1e-10))
            }
            // top_db = 80 like librosa's power_to_db
            val top = mel.max()
            for (m in 0 until NMELS) mel[m] = max(mel[m], top - 80)
            for (k in 1 until NMFCC) {
                var s = 0.0
                val d = dct[k]
                for (m in 0 until NMELS) s += d[m] * mel[m]
                mfcc[f][k - 1] = s.toFloat()
            }
        }
        val dims = NMFCC - 1
        val out = Array(frames) { FloatArray(dims * 2 + 1) }
        for (f in 0 until frames) {
            for (d in 0 until dims) {
                out[f][d] = mfcc[f][d]
                // regression delta over ±4 frames (librosa's default width 9)
                var num = 0f
                for (n in 1..4) num += n * (mfcc[min(frames - 1, f + n)][d] - mfcc[max(0, f - n)][d])
                out[f][dims + d] = num / 60f
            }
        }
        for (d in 0 until dims * 2) normalise(out, d, 1f)
        val e = rms(audio)
        for (f in 0 until frames) out[f][dims * 2] = ln(e[min(f, e.size - 1)] + 1e-5f)
        normalise(out, dims * 2, 1.5f)
        return out
    }

    private fun normalise(a: Array<FloatArray>, d: Int, scale: Float) {
        var mean = 0.0
        for (r in a) mean += r[d]
        mean /= a.size
        var v = 0.0
        for (r in a) v += (r[d] - mean) * (r[d] - mean)
        val sd = sqrt(v / a.size) + 1e-6
        for (r in a) r[d] = (scale * (r[d] - mean) / sd).toFloat()
    }

    /** In-place iterative radix-2 FFT. */
    fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang); val wi = kotlin.math.sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val ur = re[i + k]; val ui = im[i + k]
                    val xr = re[i + k + len / 2]; val xi = im[i + k + len / 2]
                    val vr = xr * cr - xi * ci; val vi = xr * ci + xi * cr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr; cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }
}

object Dtw {
    /** DTW between a (N × d) and b (M × d) inside a band around the diagonal.
     *  Returns, for every frame of b, the first frame of a it was matched to. */
    fun banded(a: Array<FloatArray>, b: Array<FloatArray>, band: Int, cancelled: () -> Boolean = { false }): IntArray {
        val n = a.size; val m = b.size
        val width = 2 * band + 1
        val inf = Float.MAX_VALUE
        var prev = FloatArray(width) { inf }
        var cur = FloatArray(width) { inf }
        val move = ByteArray(n.toLong().times(width).toInt())
        val centre = IntArray(n) { ((it.toLong() * m) / n).toInt() }
        val dims = a[0].size
        for (i in 0 until n) {
            if (i % 256 == 0 && cancelled()) throw InterruptedException()
            java.util.Arrays.fill(cur, inf)
            val c0 = centre[i]
            val ai = a[i]
            val pc = if (i > 0) centre[i - 1] else 0
            for (k in 0 until width) {
                val j = c0 - band + k
                if (j < 0 || j >= m) continue
                val bj = b[j]
                var d = 0f
                for (t in 0 until dims) { val x = ai[t] - bj[t]; d += x * x }
                d = sqrt(d)
                if (i == 0 && j == 0) { cur[k] = d; continue }
                var best = inf
                var mv = 0
                if (i > 0) {
                    val kd = j - 1 - (pc - band)
                    if (kd in 0 until width && prev[kd] < best) { best = prev[kd]; mv = 0 }
                    val ku = j - (pc - band)
                    if (ku in 0 until width && prev[ku] < best) { best = prev[ku]; mv = 1 }
                }
                if (k > 0 && cur[k - 1] < best) { best = cur[k - 1]; mv = 2 }
                if (best < inf) { cur[k] = best + d; move[i * width + k] = mv.toByte() }
            }
            val t = prev; prev = cur; cur = t
        }
        val firstA = IntArray(m) { -1 }
        var i = n - 1; var j = m - 1
        while (true) {
            firstA[j] = i
            if (i == 0 && j == 0) break
            val k = j - (centre[i] - band)
            if (k < 0 || k >= width) break
            when (move[i * width + k].toInt()) { 0 -> { i--; j-- }; 1 -> i--; else -> j-- }
            if (i < 0 || j < 0) break
        }
        var last = 0
        for (q in 0 until m) { if (firstA[q] < 0) firstA[q] = last; last = firstA[q] }
        return firstA
    }
}

object Aligner {
    /** Frames that are speech: louder than a quarter of the way from the quiet floor to the loud peak. */
    fun voicedMask(audio: FloatArray): BooleanArray {
        val rms = Features.rms(audio)
        if (rms.isEmpty()) return BooleanArray(0)
        val db = FloatArray(rms.size) { 20 * log10(rms[it] + 1e-6f) }
        val sorted = db.sortedArray()
        val floor = sorted[(sorted.size * 0.10).toInt().coerceAtMost(sorted.size - 1)]
        val peak = sorted[(sorted.size * 0.95).toInt().coerceAtMost(sorted.size - 1)]
        val thr = floor + 0.25f * (peak - floor)
        return BooleanArray(db.size) { db[it] > thr }
    }

    /** The first and last speech frame, padded, so music intros or long tails don't pull the warp off course. */
    fun speechSpan(voiced: BooleanArray): IntRange {
        val first = voiced.indexOfFirst { it }
        val last = voiced.indexOfLast { it }
        if (first < 0) return 0 until voiced.size
        return max(0, first - 5) until min(voiced.size, last + 6)
    }

    /** Align a reference reading to the real recording. Both at 16 kHz mono. */
    fun align(real16k: FloatArray, ref: Reference, cancelled: () -> Boolean = { false }): List<Timing> {
        val duration = real16k.size.toDouble() / SR
        val voiced = voicedMask(real16k)
        val span = speechSpan(voiced)
        val lead = span.first
        val real = real16k.copyOfRange(lead * HOP, min(real16k.size, (span.last + 1) * HOP))
        val fa = Features.compute(real)
        val fb = Features.compute(ref.audio)
        // band: at least 5 s, 8 % of the length; capped so the move table stays under ~40 MB on long videos
        var band = max((5 * FPS).toInt(), (0.08 * max(fa.size, fb.size)).toInt())
        band = min(band, max((5 * FPS).toInt(), 20_000_000 / max(1, fa.size)))
        val firstA = Dtw.banded(fa, fb, band, cancelled)

        val rv = voiced.copyOfRange(lead, min(voiced.size, span.last + 1))
        val lim = (0.3 * FPS).toInt()
        val out = ref.bounds.map { r ->
            val js = min(firstA.size - 1, r.first / HOP)
            val je = min(firstA.size - 1, max(js, (r.last + 1) / HOP - 1))
            var a0 = firstA[js]; var a1 = firstA[je] + 1
            var k = 0
            while (k < lim && a0 + 1 < a1 && a0 < rv.size && !rv[a0]) { a0++; k++ }
            k = 0
            while (k < lim && a1 - 1 > a0 && a1 - 1 < rv.size && !rv[a1 - 1]) { a1--; k++ }
            doubleArrayOf((a0 + lead) / FPS, (a1 + lead) / FPS)
        }
        for (i in out.indices) {
            if (i > 0 && out[i][0] < out[i - 1][1]) {
                val mid = (out[i][0] + out[i - 1][1]) / 2
                out[i - 1][1] = max(out[i - 1][0] + 0.04, mid)
                out[i][0] = out[i - 1][1]
            }
            if (out[i][1] < out[i][0] + 0.06) out[i][1] = out[i][0] + 0.06
        }
        return out.map { Timing(round3(it[0]), round3(min(it[1], duration))) }
    }

    /** No voice engine: spread the words over the speech in the recording, weighted by length, pausing at
     *  punctuation. Rough, so the app labels it and the owner can nudge lines. */
    fun estimate(real16k: FloatArray, words: List<String>): List<Timing> {
        val voiced = voicedMask(real16k)
        val span = speechSpan(voiced)
        val start = span.first / FPS
        val end = (span.last + 1) / FPS
        val weights = words.map { w -> w.count { it.isLetterOrDigit() }.coerceAtLeast(1) + 2.0 }
        val pauses = words.map { pauseAfter(it) }
        val total = weights.sum() + pauses.dropLast(1).sum() * 8
        val scale = (end - start) / max(1e-6, total)
        var t = start
        return words.indices.map { i ->
            val s = t
            val e = s + weights[i] * scale
            t = e + if (i < words.size - 1) pauses[i] * 8 * scale else 0.0
            Timing(round3(s), round3(e))
        }
    }

    fun pauseAfter(word: String): Double {
        val w = word.trimEnd('"', '\'', '”', '’', ')')
        return when {
            w.endsWith(".") || w.endsWith("!") || w.endsWith("?") || w.endsWith("।") || w.endsWith("…") -> 0.32
            w.endsWith(",") || w.endsWith(";") || w.endsWith(":") || w.endsWith("—") || w.endsWith("–") -> 0.16
            else -> 0.025
        }
    }

    private fun round3(v: Double) = Math.round(v * 1000) / 1000.0
}

/** Trim leading and trailing silence from a clip (like librosa.effects.trim, top_db 32). */
fun trimSilence(audio: FloatArray, topDb: Float = 32f): FloatArray {
    if (audio.isEmpty()) return audio
    val rms = Features.rms(audio)
    val db = FloatArray(rms.size) { 20 * log10(rms[it] + 1e-9f) }
    val peak = db.max()
    val first = db.indexOfFirst { it > peak - topDb }
    val last = db.indexOfLast { it > peak - topDb }
    if (first < 0) return audio
    val s = first * HOP
    val e = min(audio.size, (last + 1) * HOP)
    val t = audio.copyOfRange(s, max(s, e))
    return if (t.size > SR * 0.03) t else audio
}
