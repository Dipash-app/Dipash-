package com.dipash.app

import com.dipash.app.core.data.metadata.FrameCategory
import com.dipash.app.core.data.metadata.FrameParsing
import com.dipash.app.core.data.metadata.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Beyond the Frame: Wikipedia sections → magazine stories, Wikidata answers → facts. Sample text is made up for tests. */
class BeyondTheFrameParsingTest {
    companion object {
        private val long = "The director spent four winters on the island before writing a page, living with the keepers' families. " +
            "She cast local fishermen in most speaking parts, and only two of the actors had worked in film before. " +
            "Shooting stopped twice when storms cut the island off, and the crew lived in the lighthouse for eleven days. "
        private val dev = "The director spent four winters on the island before writing a page, living with the keepers' families. " +
            "The first draft followed the brother; it became the daughter's story after the director found a box of real letters in a cottage she rented. " +
            "Financing took six years, and the film was made for less than its lead actor had earned on her previous picture."
        private val cast = "Ava Stone was cast after sending a recording of herself reading one of the letters aloud on a beach at night. " +
            "Most of the islanders in the film play versions of themselves, and only two of the speaking parts went to trained actors. " +
            "The harbourmaster is played by the man who held the job for thirty years."
        private val music = "The score was written by Jon Vale, who recorded much of it inside the lighthouse, using the tower's echo instead of studio reverb. " +
            "Foghorns, rigging and the keeper's radio were sampled and tuned into the strings. " +
            "Cinematographer Lena Ito shot on 16 mm film to keep the grain of the winter light."
        private val themes = "Several critics read the letters as a portrait of grief that is never spoken aloud, and the lighthouse as the father himself. " +
            "Others argued that the film is really about the island, a place that keeps its own calendar and asks something of everyone who stays. " +
            "The director has declined to say which reading she intended."
        private val box = "Released in a handful of cinemas, the film stayed in the British top ten for nine weeks on word of mouth. " +
            "It earned more than five times its budget worldwide, and its success led the regional film fund to double its support for first features."
        val EXTRACT = """
            The Quiet Year is a 2021 drama film.

            == Plot ==
            $long

            == Cast ==
            Ava Stone as Mara

            == Production ==
            === Development ===
            $dev
            === Casting ===
            $cast
            === Filming ===
            $long
            == Music ==
            $music
            == Themes ==
            $themes
            == Release ==
            === Box office ===
            $box
            == Reception ==
            Critics praised the film. One reviewer called it “a film that listens to the sea as closely as to its people” and named it the year's best debut. $long
            == References ==
            $long
        """.trimIndent()

        val SPARQL = """{"results":{"bindings":[
            {"kind":{"value":"article"},"val":{"value":"https://en.wikipedia.org/wiki/The_Quiet_Year_(film)"}},
            {"kind":{"value":"location"},"val":{"value":"http://www.wikidata.org/entity/Q1"},"valLabel":{"value":"Orkney"}},
            {"kind":{"value":"location"},"val":{"value":"http://www.wikidata.org/entity/Q2"},"valLabel":{"value":"Q2"}},
            {"kind":{"value":"award"},"val":{"value":"http://www.wikidata.org/entity/Q3"},"valLabel":{"value":"BAFTA Award for Outstanding Debut"}},
            {"kind":{"value":"nominated"},"val":{"value":"http://www.wikidata.org/entity/Q4"},"valLabel":{"value":"x"}},
            {"kind":{"value":"nominated"},"val":{"value":"http://www.wikidata.org/entity/Q5"},"valLabel":{"value":"y"}},
            {"kind":{"value":"budget"},"val":{"value":"4500000"},"cur":{"value":"GBP"}},
            {"kind":{"value":"boxOffice"},"val":{"value":"1200000"},"cur":{"value":"USD"}},
            {"kind":{"value":"boxOffice"},"val":{"value":"23400000"},"cur":{"value":"USD"}},
            {"kind":{"value":"composer"},"val":{"value":"http://www.wikidata.org/entity/Q6"},"valLabel":{"value":"Jon Vale"}}
        ]}}"""
    }

    @Test fun sectionsBecomeStoriesAndPlotCastReferencesStayOut() {
        val secs = FrameParsing.sections(EXTRACT)
        val stories = FrameParsing.stories(secs)
        val cats = stories.map { it.category }
        assertEquals(listOf(FrameCategory.BehindTheScenes, FrameCategory.People, FrameCategory.SoundAndVision, FrameCategory.LookAgain, FrameCategory.Legacy), cats)
        assertEquals("Casting", stories.first { it.category == FrameCategory.People }.heading)
        assertTrue(stories.none { it.heading == "Plot" || it.heading == "References" || it.heading == "Cast" })
    }

    @Test fun headingsMapToTheRightSection() {
        assertEquals(FrameCategory.WorldOfTheFilm, FrameParsing.categoryOf("Production", "Filming locations"))
        assertEquals(FrameCategory.SoundAndVision, FrameParsing.categoryOf("Production", "Visual effects"))
        assertEquals(FrameCategory.FactOrFiction, FrameParsing.categoryOf("Historical accuracy", null))
        assertEquals(FrameCategory.Legacy, FrameParsing.categoryOf("Release", "Box office"))
        assertNull(FrameParsing.categoryOf("Plot", null))
        assertNull(FrameParsing.categoryOf("Release", null))
    }

    @Test fun storiesEndAtASentenceEnd() {
        val t = FrameParsing.trimToSentences(long + long + long, max = 300)
        assertTrue(t.endsWith("."))
        assertTrue(t.length <= 300)
    }

    @Test fun pullQuoteIsARealSentenceWithTheCriticsWords() {
        val q = FrameParsing.pullQuote(FrameParsing.sections(EXTRACT))!!
        assertTrue(q.text.startsWith("One reviewer called it “a film that listens"))
        assertEquals("Reception", q.heading)
    }

    @Test fun wikidataFactsKeepTheirCurrencyAndDropUnlabelledItems() {
        val f = FrameParsing.parseFacts(SPARQL)!!
        assertEquals(listOf("Orkney"), f.locations)
        assertEquals(2, f.nominations)
        assertEquals("£4.5 million", f.budget!!.label)
        assertEquals("$23.4 million", f.boxOffice!!.label)
        assertEquals("The Quiet Year (film)", FrameParsing.articleTitle(f.article!!))
        assertEquals("1,200 SEK", Money(1200.0, "SEK").label)
    }

    @Test fun onlyImdbIdsGoIntoTheQuery() {
        assertTrue(FrameParsing.factsQuery("tt0816692")!!.contains("\"tt0816692\""))
        assertNull(FrameParsing.factsQuery("tt1\" } ?x ?y ?z { \""))
        assertNull(FrameParsing.factsQuery("tmdb:movie:5"))
    }

    @Test fun enoughMaterialOrNoLinkAndTheCacheRoundTrips() {
        val a = FrameParsing.article(FrameParsing.parseFacts(SPARQL)!!, EXTRACT)
        assertTrue(a.worthShowing)
        val (back, t) = FrameParsing.decode(FrameParsing.encode(a, 42L))!!
        assertEquals(a, back); assertEquals(42L, t)
        val thin = FrameParsing.article(FrameParsing.parseFacts("""{"results":{"bindings":[]}}""")!!, "== Production ==\n$long")
        assertFalse(thin.worthShowing)
    }
}
