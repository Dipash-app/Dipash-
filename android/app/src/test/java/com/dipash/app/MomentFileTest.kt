package com.dipash.app

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.player.MomentLength
import com.dipash.app.feature.streams.MomentFile
import com.dipash.app.feature.streams.StreamMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner: a saved Insidious scene replayed in another Insidious film. */
class MomentFileTest {
    private fun s(file: String?, desc: String = "") = AddonStream("Comet", "Comet 1080p", desc, null, "abc", null, file, null, null, emptyMap(), emptyList())
    private val insidious = StreamMatch.Expected("Insidious", null, "tt1591095", movie = true)

    @Test fun sequelsAreNotTheFilm() {
        assertEquals("Probably a sequel", StreamMatch.mismatch(s("Insidious.Chapter.2.2013.1080p.BluRay.x264.mkv"), insidious))
        assertEquals("Probably a sequel", StreamMatch.mismatch(s("Insidious 3 (2015) 1080p.mkv"), insidious))
        assertEquals("Probably a sequel", StreamMatch.mismatch(s("Insidious.II.1080p.mkv"), insidious))
        assertNull(StreamMatch.mismatch(s("Insidious.2010.1080p.BluRay.x264.mkv"), insidious))
        assertNull(StreamMatch.mismatch(s("Insidious.1080p.WEB.mkv"), insidious))
        // The sequel itself is fine for the sequel, and numbered titles aren't judged.
        assertNull(StreamMatch.mismatch(s("Insidious.Chapter.2.2013.1080p.mkv"), StreamMatch.Expected("Insidious: Chapter 2", 2013, null, true)))
        assertNull(StreamMatch.mismatch(s("1917.2.1080p.mkv"), StreamMatch.Expected("1917", 2019, null, true)))
        // Series aren't judged this way (episode numbers follow the name).
        assertNull(StreamMatch.mismatch(s("Insidious.2.mkv"), insidious.copy(movie = false)))
    }

    @Test fun sameFileByReleaseName() {
        val rel = "Insidious.2010.1080p.BluRay.x264-SPARKS.mkv"
        assertTrue(MomentFile.same(s("insidious 2010 1080p bluray x264 sparks mkv"), rel))
        assertTrue(MomentFile.same(s(null, "Insidious.2010.1080p.BluRay.x264-SPARKS.mkv\n💾 8 GB"), rel))
        assertFalse(MomentFile.same(s("Insidious.Chapter.2.2013.1080p.mkv"), rel))
        assertFalse(MomentFile.same(s("abc"), "abc"))
    }

    @Test fun lengthCheck() {
        assertNull(MomentLength.differenceMinutes(0, 6_000_000))
        assertNull(MomentLength.differenceMinutes(6_180_000, 6_240_000)) // a minute apart: same film
        assertEquals(17L, MomentLength.differenceMinutes(6_180_000, 6_180_000 - 17 * 60_000))
    }
}
