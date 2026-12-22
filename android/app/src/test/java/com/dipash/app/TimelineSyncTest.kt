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

    private fun check(r: TimelineAlign.Result?, scale: Double, offset: Long, label: String) {
        assertNotNull(label, r)
        assertEquals("$label scale", scale, r!!.scale, 1e-6)
        assertTrue("$label offset ${r.offsetMs} vs $offset", kotlin.math.abs(r.offsetMs - offset) <= 300)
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
        check(TimelineAlign.align(listOf(a, b), f), 25.0 / 23.976, 600, "combined")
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
        val out = s.decide(st, 140_000, 1.0, 0, soundReadable = true)
        assertTrue("$out", out is TimelineSync.Outcome.Fixed && kotlin.math.abs(out.scale - 25.0 / 23.976) < 1e-6)
        // In step already.
        val inStep = TimelineSync(file(lines, 1.0, 0), 0).decide(st, 140_000, 1.0, 0, true)
        assertEquals(TimelineSync.Outcome.InStep, inStep)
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
        check(TimelineAlign.align(st, file(lines, 23.976 / 25.0, -1_000)), 23.976 / 25.0, -1_000, "meter")
    }
}
