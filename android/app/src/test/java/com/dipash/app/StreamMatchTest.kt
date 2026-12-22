package com.dipash.app

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.feature.streams.StreamMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Streams for another title (owner's Incredible Hulk example). */
class StreamMatchTest {
    private fun s(file: String, desc: String = "") = AddonStream("Comet", "Comet 1080p", desc, null, "abc", null, file, null, null, emptyMap(), emptyList())
    private val hulk = StreamMatch.Expected("The Incredible Hulk", 2008, "tt0800080", movie = true)

    @Test fun hulkExample() {
        assertNull(StreamMatch.mismatch(s("The.Incredible.Hulk.2008.PROPER.2160p.BluRay.REMUX.HEVC.DTS-X.7.1-FGT.mkv"), hulk))
        assertNotNull(StreamMatch.mismatch(s("Werewolf by Night (2022) {imdb-tt15318872} [DSNP][WEBDL-2160p][DV HDR10][EAC3 Atmos 5.1][h265]-CRFW.mkv"), hulk))
        assertEquals("From 1977, not 2008", StreamMatch.mismatch(s("The.Incredible.Hulk.Movie.02.The Return.of.the.Incredible.Hulk.[A Death in the Family].1977.1080p.10bit.BRRip.2CH.x265.HEVC-Tomoya.mkv"), hulk))
        assertEquals("The title doesn't match", StreamMatch.mismatch(s("Werewolf.by.Night.WEBDL-2160p.mkv"), hulk))
        assertNotNull(StreamMatch.mismatch(s("", "📄 Werewolf.by.Night.2022.WEBDL-2160p.mkv"), hulk)) // file name in the description
    }

    @Test fun noFalseAlarms() {
        assertNull(StreamMatch.mismatch(s("1917.1080p.BluRay.x264.mkv"), StreamMatch.Expected("1917", 2019, "tt8579674", true)))
        assertNull(StreamMatch.mismatch(s("Blade.Runner.2049.2017.2160p.mkv"), StreamMatch.Expected("Blade Runner 2049", 2017, "tt1856101", true)))
        assertNull(StreamMatch.mismatch(s("Some.Film.2009.1080p.mkv"), StreamMatch.Expected("Some Film", 2008, null, true))) // a year off is fine
        assertNull(StreamMatch.mismatch(s("Amelie.2001.1080p.mkv"), StreamMatch.Expected("Amélie", 2001, null, true))) // accents
        assertNull(StreamMatch.mismatch(s("Show.S01E02.1080p.mkv"), StreamMatch.Expected("Show", 2015, "tt1", movie = false))) // series: no year check
        assertNull(StreamMatch.mismatch(s("Film.2008.mkv", "{imdb-tt0800080}"), hulk.copy(name = "Film")))
        assertNull(StreamMatch.mismatch(s("anything.mkv"), StreamMatch.Expected("दंगल", 2016, null, true))) // no Latin words: can't tell
        val noFile = AddonStream("AIO", "AIO 4K", "4K HDR | 12 GB | 2024 remaster", null, "abc", null, null, null, null, emptyMap(), emptyList())
        assertNull(StreamMatch.mismatch(noFile, hulk)) // no file name: not judged
    }

    @Test fun screenKeepsSomething() {
        val good = s("The.Incredible.Hulk.2008.1080p.mkv")
        val bad = s("Werewolf.by.Night.2022.mkv")
        assertEquals(listOf(good), StreamMatch.screen(listOf(AddonStreams("A", false, listOf(bad, good))), hulk).flatMap { it.streams })
        // Everything lacks the title's words (files under another name): those are kept for one-tap Play...
        val renamed = s("Werewolf.by.Night.mkv")
        assertEquals(listOf(renamed), StreamMatch.screen(listOf(AddonStreams("A", false, listOf(renamed))), hulk).flatMap { it.streams })
        // ...but a file that is clearly another title (here a year off) never is: the list opens instead.
        assertEquals(emptyList<AddonStream>(), StreamMatch.screen(listOf(AddonStreams("A", false, listOf(bad))), hulk).flatMap { it.streams })
        assertEquals(true, StreamMatch.onlyOtherTitles(listOf(AddonStreams("A", false, listOf(bad))), hulk))
    }
}
