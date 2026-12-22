package com.dipash.app

import com.dipash.app.core.player.SpeechMeter
import com.dipash.app.core.player.SpeechStretch
import com.dipash.app.core.player.TimelineAlign
import com.dipash.app.core.player.TimelineSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Key window, owner: "auto sync subtitle doesnt work". Real OpenSubtitles files for one film fell into two groups 4.27%
 * apart (25 vs 23.976 fps): a fixed shift can't fix those. These films are made up (no real film audio was available).
 */
class TimelineSyncTest {
    /** Speech loudness over [minutes] of video and, in video time, when each line is spoken. */
    private fun film(seed: Int, minutes: Int = 30): Pair<FloatArray, List<Pair<Long, Long>>> {
        val r = Random(seed)
        val frames = minutes * 600
        val e = FloatArray(frames) { (-4.0 + r.nextDouble() * 0.6).toFloat() }
        val lines = mutableListOf<Pair<Long, Long>>()
        var t = 20
        while (t < frames - 40) {
            if (r.nextDouble() < 0.25) {
                val len = 30 + r.nextInt(80)
                for (i in t until minOf(frames, t + len)) e[i] = (-2.6 + r.nextDouble()).toFloat()
                t += len + 5; continue
            }
            val len = 12 + r.nextInt(30)
            for (i in t until minOf(frames, t + len)) e[i] = (-2.0 + r.nextDouble() * 0.9).toFloat()
            lines += ((t - 1) * 100L) to ((t + len + 6) * 100L)
            t += len + 8 + r.nextInt(40)
        }
        return e to lines
    }

    /** The subtitle file's times when the video's line at p is written as (p − offset) / scale. */
    private fun file(lines: List<Pair<Long, Long>>, scale: Double, offset: Long) =
        lines.map { (a, b) -> ((a - offset) / scale).toLong() to ((b - offset) / scale).toLong() }

    private fun stretch(e: FloatArray, fromMs: Long, toMs: Long) =
        SpeechStretch(fromMs, e.copyOfRange((fromMs / 100).toInt(), (toMs / 100).toInt()))

    /**
     * Right: the same speed (or one 0.1% from it, as 25/24 and 25/23.976, which a few minutes can't tell apart) and lines
     * within 0.4 s of where they belong at [atMs].
     */
    private fun check(r: TimelineAlign.Result?, scale: Double, offset: Long, label: String, atMs: Long = 1_350_000) {
        assertNotNull(label, r)
        assertTrue("$label scale ${r!!.scale} vs $scale", kotlin.math.abs(r.scale / scale - 1) < 0.002)
        val f = (atMs - offset) / scale
        assertTrue("$label placed ${f * r.scale + r.offsetMs - atMs} ms off", kotlin.math.abs(f * r.scale + r.offsetMs - atMs) <= 400)
    }

    @Test fun fastAndSlowSubtitlesWithAnOffset() {
        val cases = listOf(
            Triple(1, 25.0 / 23.976, 1_200L), Triple(2, 23.976 / 25.0, -3_500L), Triple(3, 25.0 / 24.0, 0L),
            Triple(4, 24.0 / 25.0, 8_000L), Triple(5, 1.0, 2_300L), Triple(6, 1.0, 0L),
        )
        for ((seed, scale, offset) in cases) {
            val (e, lines) = film(seed)
            // Three minutes heard from 20:00, as after a seek into the film: right, or not sure yet (never wrong).
            val f = file(lines, scale, offset)
            TimelineAlign.align(listOf(stretch(e, 1_200_000, 1_380_000)), f)?.let { check(it, scale, offset, "seed $seed, 3 min") }
            // Five minutes: an answer.
            check(TimelineAlign.align(listOf(stretch(e, 1_200_000, 1_500_000)), f), scale, offset, "seed $seed, 5 min")
        }
    }

    @Test fun stretchesFromBeforeAndAfterASeekCombine() {
        val (e, lines) = film(21)
        val f = file(lines, 25.0 / 23.976, 600)
        // 50 s, then a seek, then 50 s: neither is enough alone, together they are.
        val a = stretch(e, 120_000, 170_000); val b = stretch(e, 900_000, 950_000)
        assertNull(TimelineAlign.align(listOf(a), f))
        check(TimelineAlign.align(listOf(a, b), f), 25.0 / 23.976, 600, "combined", atMs = 900_000)
    }

    @Test fun wrongSubtitleGivesNoAnswer() {
        var answered = 0
        for (seed in 30..39) {
            val (e, _) = film(seed)
            val (_, other) = film(seed + 100)
            if (TimelineAlign.align(listOf(stretch(e, 300_000, 480_000)), other) != null) answered++
        }
        assertTrue("answered $answered of 10 for unrelated subtitles (3 min)", answered == 0)
        for (seed in 40..49) {
            val (e, _) = film(seed)
            val (_, other) = film(seed + 100)
            if (TimelineAlign.align(listOf(stretch(e, 300_000, 900_000)), other) != null) answered++
        }
        assertTrue("answered $answered of 20 for unrelated subtitles", answered == 0)
    }

    @Test fun alwaysEndsWithAnAnswer() {
        val (e, lines) = film(41)
        val f = file(lines, 25.0 / 23.976, 0)
        // Fixed: speed and shift.
        val s = TimelineSync(f, startedAtMs = 0)
        val st = listOf(stretch(e, 60_000, 200_000))
        val more = listOf(stretch(e, 60_000, 230_000))
        // A first answer only counts once a later check, with more heard, agrees.
        assertTrue(s.decide(st, 140_000, 1.0, 0, soundReadable = true) is TimelineSync.Outcome.Listening)
        val out = s.decide(more, 170_000, 1.0, 0, soundReadable = true)
        assertTrue("$out", out is TimelineSync.Outcome.Fixed && kotlin.math.abs(out.scale - 25.0 / 23.976) < 1e-6)
        // "Sync now" takes the first clear answer.
        assertTrue(TimelineSync(f, 0).decide(st, 140_000, 1.0, 0, true, force = true) is TimelineSync.Outcome.Fixed)
        // In step already.
        val inStepSync = TimelineSync(file(lines, 1.0, 0), 0)
        inStepSync.decide(st, 140_000, 1.0, 0, true)
        assertEquals(TimelineSync.Outcome.InStep, inStepSync.decide(more, 170_000, 1.0, 0, true))
        // Too little heard: keeps listening, then "Sync now" after enough says why, and so does the time limit.
        val short = listOf(stretch(e, 60_000, 100_000))
        val wait = TimelineSync(f, 0)
        assertTrue(wait.decide(short, 40_000, 1.0, 0, true) is TimelineSync.Outcome.Listening)
        val late = wait.decide(short, TimelineSync.GIVE_UP_MS + 1, 1.0, 0, true)
        assertTrue("$late", late is TimelineSync.Outcome.GaveUp && "Not enough dialogue" in late.reason)
        // Another film's subtitle: "Sync now" with plenty heard says it couldn't match.
        val (_, other) = film(141)
        val wrong = TimelineSync(other, 0).decide(listOf(stretch(e, 0, 400_000)), 400_000, 1.0, 0, true, force = true)
        assertEquals(TimelineSync.Outcome.GaveUp(TimelineSync.NO_MATCH), wrong)
        // No sound to measure (passthrough to a receiver, or not 16-bit): said at once.
        assertEquals(TimelineSync.Outcome.GaveUp(TimelineSync.NO_SOUND), TimelineSync(f, 0).decide(emptyList(), 1_000, 1.0, 0, soundReadable = false))
    }

    /** Feeds [ms] of sound to the meter: a 1 kHz tone where e is loud, near silence where it isn't. */
    private fun play(m: SpeechMeter, e: FloatArray, fromMs: Long, ms: Long, rate: Int = 8_000) {
        val per = rate / 10
        for (f in (fromMs / 100).toInt() until ((fromMs + ms) / 100).toInt()) {
            val amp = Math.pow(10.0, e[f] / 2.0).toFloat().coerceAtMost(0.9f)
            repeat(per) { i -> m.feed(if (i % 8 < 4) amp else -amp) }
        }
    }

    @Test fun meterKeepsStretchesAcrossSeeksAndTrackSwitches() {
        val (e, lines) = film(51)
        val m = SpeechMeter(); m.configure(8_000)
        m.anchorAt(0); m.flush()
        play(m, e, 0, 60_000)
        // An audio track switch: the sound is cut with no position. It used to stay unknown until the next seek.
        m.flush()
        play(m, e, 60_000, 2_000)
        assertTrue(m.unanchored)
        m.reanchor(62_000) // the player's position, a moment later
        play(m, e, 62_000, 40_000)
        // A seek where the audio thread cuts the sound before the main thread says where to.
        m.flush(); m.anchorAt(600_000)
        play(m, e, 600_000, 60_000)
        val st = m.stretches()
        assertEquals(listOf(0L, 62_000L, 600_000L), st.map { it.startMs })
        assertEquals(listOf(600, 400, 600), st.map { it.frames.size })
        check(TimelineAlign.align(st, file(lines, 23.976 / 25.0, -1_000)), 23.976 / 25.0, -1_000, "meter", atMs = 300_000)
    }

    /** Key window: anchorAt, then two cuts (media3 cuts twice for one seek), or a slow start, lost the position. */
    @Test fun seekPositionSurvivesDoubleCutsAndSlowStarts() {
        val m = SpeechMeter(); m.configure(8_000)
        m.anchorAt(5_000); m.flush(); m.flush()
        assertEquals(5_000L, m.snapshot().first)
        repeat(64_000) { m.feed(0.2f) } // 8 s
        assertEquals(5_000L, m.snapshot().first)
        m.anchorAt(90_000)
        Thread.sleep(2_300) // a slow start on a large file
        m.flush()
        assertEquals(90_000L, m.snapshot().first)
        assertEquals(listOf(5_000L), m.stretches().filter { it.frames.isNotEmpty() && it.startMs != 90_000L }.map { it.startMs })
    }

    /**
     * Denser, more realistic films (RealisticFilm), separate from those MIN_EVIDENCE was set on (seeds 1000 and 2000):
     * never a wrong place, never another film's subtitle, and most right ones answered within 8 minutes.
     */
    @Test fun realisticFilmsNeverWrong() {
        var right = 0; var wrongPlace = 0; var otherFilm = 0
        val speeds = listOf(1.0, 25.0 / 23.976, 23.976 / 25.0, 1.0)
        for (k in 0 until 16) {
            val f = RealisticFilm(3_000 + k)
            val scale = speeds[k % 4]; val off = listOf(-24_000L, -9_500L, 0L, 38_000L)[k / 4]
            val from = 300_000L + k * 60_000
            val st = listOf(f.heard(from, from + 480_000))
            TimelineAlign.align(st, f.file(scale, off))?.let { r ->
                val at = from + 240_000; val p = (at - off) / scale * r.scale + r.offsetMs
                if (kotlin.math.abs(r.scale / scale - 1) < 0.002 && kotlin.math.abs(p - at) <= 400) right++ else wrongPlace++
            }
            if (TimelineAlign.align(st, RealisticFilm(9_000 + k).file(scale, off)) != null) otherFilm++
        }
        println("REALISTIC right=$right wrongPlace=$wrongPlace otherFilm=$otherFilm noAnswer=${16 - right - wrongPlace}")
        assertEquals(0, wrongPlace)
        assertEquals(0, otherFilm)
        assertTrue("right $right of 16", right >= 10)
    }

    /** "Obsession": releases 24 s apart (WEB-DL vs UHD Blu-ray), outside the old ±20 s. */
    @Test fun findsShiftsUpTo40Seconds() {
        for ((seed, off) in listOf(61 to -24_000L, 62 to 39_000L, 63 to -9_500L)) {
            val (e, lines) = film(seed)
            check(TimelineAlign.align(listOf(stretch(e, 1_200_000, 1_500_000)), file(lines, 1.0, off)), 1.0, off, "seed $seed")
        }
    }
}
