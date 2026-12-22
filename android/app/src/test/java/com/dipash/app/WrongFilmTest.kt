package com.dipash.app

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.data.addons.PreparedLinks
import com.dipash.app.core.data.debrid.DebridFile
import com.dipash.app.core.data.debrid.DebridFiles
import com.dipash.app.feature.streams.StreamMatch
import com.dipash.app.feature.streams.StreamPicker
import com.dipash.app.core.data.addons.StreamInfo
import com.dipash.app.feature.streams.StreamMatch.Expected
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Owner on 2.13.13: "Wrong results, infact it played wrong file only". Harry Potter and the Sorcerer's Stone (2001)
 * was listed, unmarked, for Chamber of Secrets (2002): a year off passed, and "harry"/"potter" alone passed the title.
 */
class WrongFilmTest {
    private fun s(file: String?, desc: String? = null, idx: Int? = null) =
        AddonStream("Comet", "Comet | TB", desc, null, "abc", idx, file, null, null, emptyMap(), emptyList())

    private val chamber = Expected("Harry Potter and the Chamber of Secrets", 2002, "tt0295297", movie = true)

    private data class Film(val e: Expected, val file: String)

    private val potter = listOf(
        Film(Expected("Harry Potter and the Sorcerer's Stone", 2001, null, true), "Harry.Potter.and.the.Sorcerers.Stone.2001.1080p.BluRay.x264.mkv"),
        Film(chamber.copy(imdbId = null), "Harry.Potter.and.the.Chamber.of.Secrets.2002.1080p.BluRay.x264.mkv"),
        Film(Expected("Harry Potter and the Prisoner of Azkaban", 2004, null, true), "Harry Potter and the Prisoner of Azkaban (2004) 1080p WEB-DL.mkv"),
        Film(Expected("Harry Potter and the Goblet of Fire", 2005, null, true), "Harry.Potter.and.the.Goblet.of.Fire.2005.2160p.UHD.mkv"),
        Film(Expected("Harry Potter and the Order of the Phoenix", 2007, null, true), "Harry.Potter.and.the.Order.of.the.Phoenix.2007.1080p.mkv"),
        Film(Expected("Harry Potter and the Half-Blood Prince", 2009, null, true), "Harry.Potter.and.the.Half-Blood.Prince.2009.1080p.mkv"),
        Film(Expected("Harry Potter and the Deathly Hallows: Part 1", 2010, null, true), "Harry.Potter.and.the.Deathly.Hallows.Part.1.2010.1080p.mkv"),
        Film(Expected("Harry Potter and the Deathly Hallows: Part 2", 2011, null, true), "Harry.Potter.and.the.Deathly.Hallows.Part.2.2011.1080p.mkv"),
    )

    private val rings = listOf(
        Film(Expected("The Lord of the Rings: The Fellowship of the Ring", 2001, null, true), "The.Lord.of.the.Rings.The.Fellowship.of.the.Ring.2001.EXTENDED.1080p.BluRay.x264.mkv"),
        Film(Expected("The Lord of the Rings: The Two Towers", 2002, null, true), "The Lord of the Rings - The Two Towers (2002) 2160p UHD.mkv"),
        Film(Expected("The Lord of the Rings: The Return of the King", 2003, null, true), "The.Lord.Of.The.Rings.The.Return.Of.The.King.2003.1080p.mkv"),
    )

    @Test fun theScreenshot() {
        val sorcerer = "Harry Potter and the Sorcerer's Stone (2001) 1080p AMZN WEB-DL x264 Dual Audio [English DDP 5.1 + Hindi DDP 2.0] MSubs-THOR.mkv"
        assertNotNull(StreamMatch.mismatch(s(sorcerer), chamber))
        assertNotNull(StreamMatch.mismatch(s(null, "Harry Potter Collection\n📄 $sorcerer\n💾 12.2 GB"), chamber)) // name in the description
        assertNull(StreamMatch.mismatch(s("Harry Potter and the Chamber of Secrets (2002) 1080p AMZN WEB-DL x264 Dual Audio [English DDP 5.1 + Hindi DDP 2.0] MSubs-THOR.mkv"), chamber))
    }

    @Test fun noFilmAcceptsAnother() {
        for (series in listOf(potter, rings)) for (want in series) for (file in series) {
            val m = StreamMatch.mismatch(s(file.file), want.e)
            if (want === file) assertNull("${file.file} for ${want.e.name}", m)
            else assertNotNull("${file.file} accepted for ${want.e.name}", m)
            // Without the year written in the file, too.
            val noYear = file.file.replace(Regex("[ .(]*(19|20)[0-9]{2}\\)?"), "")
            val m2 = StreamMatch.mismatch(s(noYear), want.e)
            if (want === file) assertNull("$noYear for ${want.e.name}", m2)
            else assertNotNull("$noYear accepted for ${want.e.name}", m2)
        }
    }

    @Test fun noFalseAlarms() {
        val sorcerer = Expected("Harry Potter and the Sorcerer's Stone", 2001, "tt0241527", true)
        // The British title.
        assertNull(StreamMatch.mismatch(s("Harry.Potter.and.the.Philosophers.Stone.2001.1080p.BluRay.mkv"), sorcerer))
        assertNull(StreamMatch.mismatch(s("Harry Potter and the Philosopher's Stone 1080p BluRay.mkv"), sorcerer))
        // Numbered names for the right film.
        assertNull(StreamMatch.mismatch(s("Harry.Potter.2.2002.1080p.mkv"), chamber))
        assertNull(StreamMatch.mismatch(s("Harry Potter 2 Chamber of Secrets 1080p.mkv"), chamber))
        assertNull(StreamMatch.mismatch(s("Harry Potter 7 Part 2 Deathly Hallows 2011 1080p.mkv"), potter[7].e))
        // The right title with its year one off.
        assertNull(StreamMatch.mismatch(s("Harry.Potter.and.the.Chamber.of.Secrets.2003.1080p.mkv"), chamber))
        // A collection (the right film is chosen inside it).
        assertNull(StreamMatch.mismatch(s(null, "Harry Potter Complete Collection 2001-2011 1080p BluRay\n💾 98 GB"), chamber))
        assertNull(StreamMatch.mismatch(s("Harry.Potter.Complete.Collection.2001-2011.1080p.mkv"), chamber))
        assertNull(StreamMatch.mismatch(s("Harry Potter 1-8 Collection 1080p.mkv"), potter[7].e))
        // Titles with numbers of their own.
        assertNull(StreamMatch.mismatch(s("2001.A.Space.Odyssey.1968.2160p.UHD.mkv"), Expected("2001: A Space Odyssey", 1968, null, true)))
        assertNull(StreamMatch.mismatch(s("Apollo.13.1995.1080p.mkv"), Expected("Apollo 13", 1995, null, true)))
        assertNull(StreamMatch.mismatch(s("Toy.Story.3.2010.1080p.mkv"), Expected("Toy Story 3", 2010, null, true)))
        assertNull(StreamMatch.mismatch(s("Oceans.8.2018.1080p.mkv"), Expected("Ocean's 8", 2018, null, true)))
        assertNull(StreamMatch.mismatch(s("Malcolm.X.1992.1080p.x264.mkv"), Expected("Malcolm X", 1992, null, true)))
        assertNull(StreamMatch.mismatch(s("V.for.Vendetta.2005.1080p.mkv"), Expected("V for Vendetta", 2005, null, true)))
        assertNull(StreamMatch.mismatch(s("Blade.Runner.2049.2017.2160p.mkv"), Expected("Blade Runner 2049", 2017, null, true)))
        // Other parts are caught even a year apart.
        assertNotNull(StreamMatch.mismatch(s("Kill.Bill.Vol.2.2004.1080p.mkv"), Expected("Kill Bill: Vol. 1", 2003, null, true)))
        assertNotNull(StreamMatch.mismatch(s("Toy.Story.2.1999.1080p.mkv"), Expected("Toy Story 3", 2000, null, true)))
        // Series are not judged by these rules.
        assertNull(StreamMatch.mismatch(s("Show.S01E02.1080p.mkv"), Expected("Show", 2015, "tt1", movie = false)))
    }

    @Test fun oneTapNeverPlaysOnlyWrongFilms() {
        val wrong = s("Harry.Potter.and.the.Sorcerers.Stone.2001.1080p.mkv")
        val groups = listOf(AddonStreams("Comet", false, listOf(wrong)))
        assertEquals(emptyList<AddonStream>(), StreamMatch.screen(groups, chamber).flatMap { it.streams })
        assertEquals(true, StreamMatch.onlyOtherTitles(groups, chamber))
        val right = s("Harry.Potter.and.the.Chamber.of.Secrets.2002.1080p.mkv")
        assertEquals(listOf(right), StreamMatch.screen(listOf(AddonStreams("Comet", false, listOf(wrong, right))), chamber).flatMap { it.streams })
    }

    private val pack = listOf(
        DebridFile(0, "Harry Potter Collection/1. Harry Potter and the Sorcerer's Stone (2001).mkv", 12_000),
        DebridFile(1, "Harry Potter Collection/2. Harry Potter and the Chamber of Secrets (2002).mkv", 11_000),
        DebridFile(2, "Harry Potter Collection/7. Harry Potter and the Deathly Hallows Part 1 (2010).mkv", 10_000),
        DebridFile(3, "Harry Potter Collection/8. Harry Potter and the Deathly Hallows Part 2 (2011).mkv", 13_000),
        DebridFile(4, "Harry Potter Collection/Extras/sample.mkv", 50),
    )

    @Test fun collectionPackPlaysTheRightFilm() {
        // No file index: the right film, not the largest file.
        assertEquals(1, DebridFiles.pick(pack, null, null, null, chamber) { it }!!.id)
        assertEquals(2, DebridFiles.pick(pack, null, null, null, potter[6].e) { it }!!.id)
        assertEquals(3, DebridFiles.pick(pack, null, null, null, potter[7].e) { it }!!.id)
        assertEquals(0, DebridFiles.pick(pack, null, null, null, potter[0].e) { it }!!.id)
        // With the add-on's file index, that file.
        assertEquals(1, DebridFiles.pick(pack, 1, null, null, chamber) { it }!!.id)
        // A film the pack doesn't have: nothing, rather than another film.
        val sorcererOnly = pack.filter { it.id == 0 || it.id == 3 }
        assertNull(DebridFiles.pick(sorcererOnly, null, null, null, chamber) { it })
        // No film given (old callers, episodes): the largest, as before.
        assertEquals(3, DebridFiles.pick(pack, null, null, null) { it }!!.id)
        // A single-file torrent plays its file.
        assertEquals(0, DebridFiles.pick(pack.take(1), null, null, null, chamber) { it }!!.id)
    }

    @Test fun preparedLinksAreKeptPerTitle() {
        val links = PreparedLinks { 0L }
        links.put("ABC", null, "https://link/chamber", video = "tt0295297")
        assertEquals("https://link/chamber", links.get("abc", null, video = "tt0295297"))
        assertNull(links.get("abc", null, video = "tt0241527")) // the same collection torrent, another film
        assertNotEquals(PreparedLinks.key("abc", null, video = "tt1"), PreparedLinks.key("abc", null, video = "tt2"))
    }

    @Test fun keyWindowNames() {
        val part2 = potter[7].e
        val part1 = potter[6].e
        val loki = "8. Harry Potter and the Deathly Hallows Part 2 2011 720p BluRay Hindi English - LOKI - M2Tv.mkv"
        val french = "Harry.Potter.Et.Les.Reliques.De.la.Mort.2eme.Partie.2011.MULTI.1080p.BluRay.HDLight.AC3.x264-gismo65.mkv"
        val fgt = "Harry.Potter.And.The.Chamber.of.Secrets.2002.PROPER.2160p.BluRay.REMUX.HEVC.DTS-X.7.1-FGT.mkv"
        val tasted = "Harry Potter And The Chamber of Secrets 2002 2160p BluRay REMUX HEVC DTS-X 7 1-TASTED mkv"
        assertNull(StreamMatch.mismatch(s(loki), part2))
        assertNotNull(StreamMatch.mismatch(s(loki), part1))
        assertNotNull(StreamMatch.mismatch(s(loki), chamber))
        assertNull(StreamMatch.mismatch(s(french), part2)) // the French title, same year
        assertNotNull(StreamMatch.mismatch(s(french), chamber))
        assertNull(StreamMatch.mismatch(s(fgt), chamber))
        assertNotNull(StreamMatch.mismatch(s(fgt), potter[0].e))
        assertNull(StreamMatch.mismatch(s(tasted), chamber))
        assertNull(StreamMatch.mismatch(s(null, tasted), chamber)) // no ".mkv": not judged from the description alone
        assertNotNull(StreamMatch.mismatch(s(tasted), potter[0].e))
        // The French MULTI file is "Multi audio", not one guessed language (it showed GERMAN, likely from a flag).
        assertEquals("Multi audio", StreamInfo.parse("Comet | TB", "$french\n🇩🇪 💾 9 GB").languageLabel())
        assertEquals("Multi audio", StreamInfo.parse("Comet | TB", french).languageLabel())
        assertEquals("Eng + Hin", StreamInfo.parse("x", "Movie 2020 1080p Dual Audio [English DDP 5.1 + Hindi DDP 2.0].mkv").languageLabel())
    }

    @Test fun onlyLargeRightFilesSayWhyAndPlayNothing() {
        fun st(file: String, gb: String) = AddonStream("Comet", "Comet | TB ⚡", "📄 $file\n💾 $gb GB", "https://tb/$gb", null, null, file, null, null, emptyMap(), emptyList())
        val groups = listOf(AddonStreams("Comet", false, listOf(
            st("Harry.Potter.And.The.Chamber.of.Secrets.2002.PROPER.2160p.BluRay.REMUX.HEVC.DTS-X.7.1-FGT.mkv", "73.5"),
            st("Harry Potter and the Chamber of Secrets 2002 2160p UHD BluRay REMUX.mkv", "84.5"),
            st("Harry Potter and the Chamber of Secrets (2002) 2160p WEB-DL x265.mkv", "11.6"),
            st("Harry.Potter.and.the.Sorcerers.Stone.2001.1080p.BluRay.x264.mkv", "8.2"),
        )))
        val rules = StreamPicker.Rules()
        val screened = StreamMatch.screen(groups, chamber)
        assertEquals(3, screened.flatMap { it.streams }.size) // Sorcerer's Stone is gone
        assertNull(StreamPicker.best(screened, null, true, dv = false, rules = rules)) // nothing plays
        assertEquals(
            "Only large files found for this film (over 10 GB, 4K or REMUX), so nothing played. Pick one below.",
            StreamPicker.whyNothing(groups, chamber, hasStreamAddons = true, debridConnected = true, rules = rules),
        )
        // Before the fix the small wrong film was what one-tap Play could choose.
        assertNotNull(StreamPicker.best(groups, null, true, dv = false, rules = rules))
    }
}
