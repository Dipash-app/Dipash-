package com.dipash.app

import com.dipash.app.core.player.SpeechStretch
import kotlin.math.log10
import kotlin.math.pow
import kotlin.random.Random

/**
 * A made-up film closer to real ones than evenly spaced lines (key window: real dialogue is denser, so the runner-up
 * is higher): scenes of dense talk (bursts of 0.8 to 4 s, gaps of 0.15 to 1.2 s) between stretches with no talk;
 * subtitle lines that join two short bursts or split a long one, start up to 0.3 s early and stay up 0.2 to 1.2 s;
 * 12% of lines with no voice (signs, lyrics, whispers) and 8% of speech with no line; music under a share of the film.
 */
class RealisticFilm(seed: Int, minutes: Int = 40, music: Double = 0.2) {
    /** Dialogue loudness every 100 ms of video. */
    val loudness: FloatArray
    /** When each line is up, in video time (a subtitle exactly in step). */
    val lines: List<Pair<Long, Long>>

    init {
        val r = Random(seed)
        val n = minutes * 600
        val e = FloatArray(n) { (-4.0 + r.nextDouble() * 0.6).toFloat() }
        val out = mutableListOf<Pair<Long, Long>>()
        var t = 50 // frames
        while (t < n - 100) {
            if (r.nextDouble() < 0.3) { t += 100 + r.nextInt(500); continue } // no talk: action, a song, silence
            val sceneEnd = minOf(n - 50, t + 600 + r.nextInt(1200))
            val bursts = mutableListOf<IntRange>()
            while (t < sceneEnd) {
                val len = 8 + r.nextInt(33)
                bursts += t until t + len
                t += len + 2 + r.nextInt(11)
            }
            var i = 0
            while (i < bursts.size) {
                val b = bursts[i]
                val voiced = r.nextDouble() >= 0.12
                if (voiced) for (k in b) if (k < n) e[k] = (-2.4 + r.nextDouble() * 0.9 - if (r.nextDouble() < 0.15) 0.8 else 0.0).toFloat()
                if (r.nextDouble() < 0.08 && voiced) { i++; continue } // spoken, not subtitled
                val pieces = when {
                    b.count() > 30 && r.nextDouble() < 0.6 -> listOf(b.first until b.first + b.count() / 2, b.first + b.count() / 2..b.last)
                    i + 1 < bursts.size && b.count() + bursts[i + 1].count() < 45 && r.nextDouble() < 0.35 -> listOf(b.first..bursts[++i].last)
                    else -> listOf(b)
                }
                for (p in pieces) {
                    val a = (p.first * 100L + r.nextLong(-300, 200)).coerceAtLeast(0)
                    val z = p.last * 100L + 100 + r.nextLong(200, 1200)
                    out += a to maxOf(z, a + 1000)
                }
                i++
            }
            t = sceneEnd
        }
        // Lines don't overlap: each ends before the next starts.
        val sorted = out.sortedBy { it.first }
        lines = sorted.mapIndexed { k, (a, b) -> a to if (k + 1 < sorted.size) minOf(b, sorted[k + 1].first - 50).coerceAtLeast(a + 300) else b }
        // Music under a share of the film, in blocks of 20 s to 2 min, as loud as quiet speech.
        var m = 0
        while (m < n) {
            val len = 200 + r.nextInt(1000)
            if (r.nextDouble() < music) for (k in m until minOf(n, m + len)) {
                val level = -2.6 + r.nextDouble() * 0.7
                e[k] = log10(10.0.pow(e[k].toDouble()) + 10.0.pow(level)).toFloat()
            }
            m += len
        }
        loudness = e
    }

    fun heard(fromMs: Long, toMs: Long) = SpeechStretch(fromMs, loudness.copyOfRange((fromMs / 100).toInt(), (toMs / 100).toInt()))

    /** The subtitle file's times for a release [offset] ms later at [scale] speed: video p = f·scale + offset. */
    fun file(scale: Double = 1.0, offset: Long = 0) = lines.map { (a, b) -> ((a - offset) / scale).toLong() to ((b - offset) / scale).toLong() }
}
