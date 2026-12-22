package com.dipash.app

import com.dipash.app.core.player.TimelineAlign
import org.junit.Test
import kotlin.random.Random

/** Not a check: prints how evidence spreads for right and wrong subtitles, to set MIN_EVIDENCE (run by hand). */
class TimelineTuneTest {
    @Test fun spread() {
        if (System.getenv("TUNE") == null) return
        val base = System.getenv("TUNE")!!.toInt()
        val scales = listOf(1.0, 25.0 / 23.976, 23.976 / 25.0, 1.001)
        for (music in listOf(0.2, 0.5)) for (mins in listOf(2, 3, 5, 8)) {
            val right = mutableListOf<Pair<Double, Boolean>>(); val wrong = mutableListOf<Double>()
            for (k in 0 until 24) {
                val seed = base + k
                val f = RealisticFilm(seed, music = music)
                val r = Random(seed)
                val scale = scales[k % scales.size]; val off = r.nextLong(-35_000, 35_000)
                val from = r.nextLong(60_000, 1_800_000)
                val st = listOf(f.heard(from, from + mins * 60_000L))
                val b = TimelineAlign.best(st, f.file(scale, off))!!
                // Right where it was heard (within 0.4 s mid-window) and the same speed family (within 0.2%).
                val mid = from + mins * 30_000L
                val f0 = (mid - off) / scale
                val good = kotlin.math.abs(b.scale / scale - 1) < 0.002 && kotlin.math.abs(f0 * b.scale + b.offsetMs - mid) <= 400
                right += b.evidence to good
                if (!good && b.evidence > 4) println("TUNEX m=$music $mins seed=$seed from=$from truth=$scale/$off got=${b.scale}/${b.offsetMs} ev=${b.evidence}")
                val other = RealisticFilm(seed + 50_000, music = music)
                wrong += TimelineAlign.best(st, other.file(scale, off))!!.evidence
            }
            val ok = right.filter { it.second }.map { it.first }.sorted(); val bad = right.filter { !it.second }.map { it.first }.sorted()
            val k = TimelineAlign.MIN_EVIDENCE
            println("CHECK m=$music ${mins}min K=$k right=${ok.count { it >= k }} wrongPlace=${bad.count { it >= k }} otherFilm=${wrong.count { it >= k }} noAnswer=${24 - ok.count { it >= k } - bad.count { it >= k }}")
            println("TUNE m=$music ${mins}min correctBest=${ok.size}/24 okEv=${ok.map { "%.1f".format(it) }} wrongBestEv=${bad.map { "%.1f".format(it) }} otherFilmEv=${wrong.sorted().map { "%.1f".format(it) }}")
        }
    }
}
