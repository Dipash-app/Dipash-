package com.dipash.app

import com.dipash.app.core.player.AutoSyncSession
import com.dipash.app.core.player.SpeechMeter
import com.dipash.app.core.player.SubtitleAlign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SubtitleAutoSyncTest {
    /** A made-up film: lines of dialogue with gaps, music and noise in between. Returns speech frames and line times. */
    private fun film(seed: Int, minutes: Int = 4, music: Double = 0.25): Pair<FloatArray, List<Pair<Long, Long>>> {
        val r = Random(seed)
        val frames = minutes * 600
        val e = FloatArray(frames) { (-4.0 + r.nextDouble() * 0.6).toFloat() } // quiet room
        val lines = mutableListOf<Pair<Long, Long>>()
        var t = 20
        while (t < frames - 40) {
            if (r.nextDouble() < music) { // a stretch of loud music, no dialogue
                val len = 30 + r.nextInt(80)
                for (i in t until minOf(frames, t + len)) e[i] = (-2.6 + r.nextDouble()).toFloat()
                t += len + 5; continue
            }
            val len = 12 + r.nextInt(30)
            for (i in t until minOf(frames, t + len)) e[i] = (-2.0 + r.nextDouble() * 0.9).toFloat()
            // The line shows a little before and stays a little after the voice, as subtitles do.
            lines += ((t - 1) * 100L) to ((t + len + 6) * 100L)
            t += len + 8 + r.nextInt(40)
        }
        return e to lines
    }

    private fun shifted(l: List<Pair<Long, Long>>, ms: Long) = l.map { (a, b) -> (a + ms) to (b + ms) }

    @Test fun findsLateAndEarlySubtitles() {
        for ((seed, late) in listOf(1 to 2300L, 2 to -4100L, 3 to 12_000L, 4 to -800L, 5 to 17_500L)) {
            val (speech, lines) = film(seed)
            val r = SubtitleAlign.align(speech, 0, shifted(lines, late), 0, speech.size * 100L)
            assertNotNull("seed $seed", r)
            assertTrue("seed $seed got ${r!!.correctionMs}", kotlin.math.abs(r.correctionMs + late) <= 200)
        }
    }

    @Test fun inStepStaysPut() {
        val (speech, lines) = film(7)
        val r = SubtitleAlign.align(speech, 0, lines, 0, speech.size * 100L)!!
        assertTrue(kotlin.math.abs(r.correctionMs) <= 200)
    }

    @Test fun wrongSubtitleGivesNoAnswer() {
        var answered = 0
        for (seed in 10..19) {
            val (speech, _) = film(seed)
            val (_, other) = film(seed + 100)
            if (SubtitleAlign.align(speech, 0, other, 0, speech.size * 100L) != null) answered++
        }
        assertTrue("answered $answered of 10 for unrelated subtitles", answered <= 1)
    }

    @Test fun needsEnough() {
        val (speech, lines) = film(8, minutes = 4)
        assertNull(SubtitleAlign.align(speech, 0, lines, 0, 90_000)) // only 1.5 minutes seen
        assertNull(SubtitleAlign.align(speech, 0, lines.take(10), 0, speech.size * 100L)) // too few lines
    }

    @Test fun speechStartingLaterOnTheTimeline() {
        val (speech, lines) = film(9)
        // The sound was measured from 30:00 (after a seek), subtitles 1.5 s late.
        val start = 1_800_000L
        val r = SubtitleAlign.align(speech, start, shifted(lines, start + 1500), start, start + speech.size * 100L)!!
        assertTrue("${r.correctionMs}", kotlin.math.abs(r.correctionMs + 1500) <= 200)
    }

    @Test fun sessionFlow() {
        val (speech, lines) = film(11)
        val s = AutoSyncSession()
        s.newTrack(0)
        for ((a, b) in shifted(lines, 3000)) { s.cues(true, a); s.cues(false, b) }
        assertNull(s.decide(null to speech, 200_000)) // sound start unknown
        val fix = s.decide(0L to speech, speech.size * 100L)
        assertNotNull(fix)
        assertTrue("$fix", kotlin.math.abs(fix!! + 3000) <= 200)
        assertTrue(s.done)
        assertNull(s.decide(0L to speech, speech.size * 100L)) // once per track
        s.newTrack(0)
        s.restart(0, manual = true)
        assertTrue(s.done)
    }

    @Test fun meterFramesAndAnchors() {
        val m = SpeechMeter()
        m.configure(48_000)
        m.anchorAt(5_000)
        m.flush()
        repeat(48_000) { m.feed(if (it % 48 < 24) 0.3f else -0.3f) } // 1 s of a 1 kHz tone
        val (anchor, frames) = m.snapshot()
        assertEquals(5_000L, anchor)
        assertEquals(10, frames.size)
        // A cut with no position given: what follows has no known start.
        m.flush()
        repeat(4_800) { m.feed(0.1f) }
        assertNull(m.snapshot().first)
        m.anchorAt(60_000); m.flush()
        assertEquals(60_000L, m.snapshot().first)
        assertEquals(0, m.snapshot().second.size)
    }
}

class TimeLabelAndLanguagesTest {
    @org.junit.Test fun timeLabel() {
        val t = com.dipash.app.core.player.TimeLabel
        org.junit.Assert.assertEquals(com.dipash.app.core.player.TimeLabel.Total, com.dipash.app.core.player.TimeLabel.Remaining.next)
        org.junit.Assert.assertEquals(com.dipash.app.core.player.TimeLabel.Remaining, com.dipash.app.core.player.TimeLabel.EndsAt.next)
        org.junit.Assert.assertEquals(com.dipash.app.core.player.TimeLabel.Remaining, t.parse("nonsense"))
        org.junit.Assert.assertEquals(30 * 60_000L, t.leftMs(60 * 60_000L, 120 * 60_000L, 2f)) // 1 h left at 2× is 30 min
        org.junit.Assert.assertEquals(0L, t.leftMs(130 * 60_000L, 120 * 60_000L, 1f))
        val c = java.util.Calendar.getInstance().apply { set(2026, 11, 8, 22, 5, 0) }
        org.junit.Assert.assertEquals("22:05", t.clock(c.timeInMillis, true))
        org.junit.Assert.assertEquals("10:05 PM", t.clock(c.timeInMillis, false))
        org.junit.Assert.assertEquals("Ends 23:42", t.endsAt(c.timeInMillis, 0, 97 * 60_000L, 1f, true))
        c.set(java.util.Calendar.HOUR_OF_DAY, 0)
        org.junit.Assert.assertEquals("12:05 AM", t.clock(c.timeInMillis, false))
    }

    @org.junit.Test fun subtitleLanguages() {
        val l = com.dipash.app.core.player.SubtitleLanguages
        val pref = listOf("en", "hi")
        org.junit.Assert.assertTrue(l.preferred("en", null, pref))
        org.junit.Assert.assertTrue(l.preferred("eng", null, pref))
        org.junit.Assert.assertTrue(l.preferred("en-US", null, pref))
        org.junit.Assert.assertTrue(l.preferred("hin", null, pref))
        org.junit.Assert.assertTrue(l.preferred("English", null, pref))
        org.junit.Assert.assertTrue(l.preferred(null, null, pref)) // a loaded file
        org.junit.Assert.assertTrue(l.preferred("und", null, pref))
        org.junit.Assert.assertFalse(l.preferred("fr", null, pref))
        org.junit.Assert.assertFalse(l.preferred("spa", null, pref))
        org.junit.Assert.assertTrue(l.preferred("fr", null, emptyList()))
    }
}
