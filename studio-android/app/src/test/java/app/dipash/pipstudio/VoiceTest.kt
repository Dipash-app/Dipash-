package app.dipash.pipstudio

import app.dipash.pipstudio.edit.Voice
import app.dipash.pipstudio.edit.VoiceSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class VoiceTest {
    private val take = VoiceSegment("a.m4a", 0.0, 10.0)

    @Test fun replaceASentenceInTheMiddle() {
        val segs = listOf(take, VoiceSegment("b.m4a", 0.0, 5.0))
        val out = Voice.replaceRange(segs, 4.0, 6.0, listOf(VoiceSegment("new.m4a", 0.2, 3.2)))
        // a[0,4) + new(3 s) + a[6,10) + b
        assertEquals(listOf("a.m4a", "new.m4a", "a.m4a", "b.m4a"), out.map { it.file })
        assertEquals(4.0, out[0].outSec, 1e-9)
        assertEquals(6.0, out[2].inSec, 1e-9)
        assertEquals(10.0 - 2 + 3 + 5, Voice.length(out), 1e-9)   // only the replaced stretch changed length
    }

    @Test fun replaceAcrossTwoPieces() {
        val segs = listOf(VoiceSegment("a", 0.0, 3.0), VoiceSegment("b", 1.0, 4.0))   // narration 0–3 a, 3–6 b
        val out = Voice.replaceRange(segs, 2.0, 4.0, listOf(VoiceSegment("n", 0.0, 1.0)))
        assertEquals(listOf("a", "n", "b"), out.map { it.file })
        assertEquals(2.0, out[0].outSec, 1e-9)
        assertEquals(2.0, out[2].inSec, 1e-9)                       // b's file time 1 + (4 − 3)
        assertEquals(5.0, Voice.length(out), 1e-9)
    }

    @Test fun shortenLongPausesOnly() {
        val sil = listOf(0.0..1.0, 3.0..3.3, 5.0..7.0, 9.5..10.0)
        val out = Voice.shortenPauses(take, sil, maxPause = 0.6)
        // leading silence trimmed to 0.15 s, the 0.3 s pause kept, the 2 s pause cut to 0.6 s, the tail trimmed to 0.15 s
        assertEquals(0.85, out.first().inSec, 1e-9)
        assertEquals(9.65, out.last().outSec, 1e-9)
        val total = Voice.length(out)
        assertEquals(10.0 - 0.85 - 1.4 - 0.35, total, 1e-6)
    }

    @Test fun findsSilences() {
        val rate = 16000
        val x = FloatArray(rate * 3)
        for (i in 0 until rate) x[i] = (0.4 * sin(i * 0.07)).toFloat()            // 0–1 s speech
        for (i in 2 * rate until 3 * rate) x[i] = (0.4 * sin(i * 0.05)).toFloat()  // 2–3 s speech
        val s = Voice.silences(x, rate)
        assertEquals(1, s.size)
        assertTrue(s[0].start in 0.95..1.05 && s[0].endInclusive in 1.95..2.05)
    }
}
