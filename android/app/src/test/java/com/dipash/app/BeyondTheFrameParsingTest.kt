package com.dipash.app

import com.dipash.app.core.data.metadata.FrameCategory
import com.dipash.app.core.data.metadata.FrameParsing
import com.dipash.app.core.data.metadata.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.json.jsonObject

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
            {"kind":{"value":"location"},"val":{"value":"http://www.wikidata.org/entity/Q1"},"valLabel":{"value":"Orkney"},"coord":{"value":"Point(-3.0 59.0)"},"iso":{"value":"GB"},"img":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/Orkney%20cliffs.jpg"},"wiki":{"value":"https://en.wikipedia.org/wiki/Orkney"}},
            {"kind":{"value":"location"},"val":{"value":"http://www.wikidata.org/entity/Q2"},"valLabel":{"value":"Q2"}},
            {"kind":{"value":"award"},"val":{"value":"http://www.wikidata.org/entity/Q3"},"valLabel":{"value":"BAFTA Award for Outstanding Debut"},"date":{"value":"2022-03-13T00:00:00Z"},"cerLabel":{"value":"75th British Academy Film Awards"},"cwiki":{"value":"https://en.wikipedia.org/wiki/75th_British_Academy_Film_Awards"}},
            {"kind":{"value":"award"},"val":{"value":"http://www.wikidata.org/entity/Q9"},"valLabel":{"value":"Sutherland Trophy"},"date":{"value":"2021-10-01T00:00:00Z"}},
            {"kind":{"value":"basedOn"},"val":{"value":"http://www.wikidata.org/entity/Q7"},"valLabel":{"value":"Letters from the Light"},"olid":{"value":"OL123W"},"date":{"value":"1998-01-01T00:00:00Z"},"author":{"value":"http://www.wikidata.org/entity/Q8"},"authorLabel":{"value":"Ruth Moss"},"authorTmdb":{"value":"4242"}},
            {"kind":{"value":"soundtrack"},"val":{"value":"http://www.wikidata.org/entity/Q10"},"valLabel":{"value":"The Quiet Year (Original Score)"},"mbid":{"value":"0f1e2d3c-4b5a-6978-8a9b-0c1d2e3f4a5b"},"date":{"value":"2021-09-24T00:00:00Z"}},
            {"kind":{"value":"nominated"},"val":{"value":"http://www.wikidata.org/entity/Q4"},"valLabel":{"value":"x"}},
            {"kind":{"value":"nominated"},"val":{"value":"http://www.wikidata.org/entity/Q5"},"valLabel":{"value":"y"}},
            {"kind":{"value":"budget"},"val":{"value":"4500000"},"cur":{"value":"GBP"}},
            {"kind":{"value":"boxOffice"},"val":{"value":"1200000"},"cur":{"value":"USD"}},
            {"kind":{"value":"boxOffice"},"val":{"value":"23400000"},"cur":{"value":"USD"}},
            {"kind":{"value":"composer"},"val":{"value":"http://www.wikidata.org/entity/Q6"},"valLabel":{"value":"Jon Vale"},"tmdb":{"value":"77"},"img":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/Jon%20Vale.jpg"}},
            {"kind":{"value":"followedBy"},"val":{"value":"http://www.wikidata.org/entity/Q11"},"valLabel":{"value":"The Long Shore"},"date":{"value":"2024-05-17T00:00:00Z"},"tmdb":{"value":"502"},"wiki":{"value":"https://en.wikipedia.org/wiki/The_Long_Shore"}},
            {"kind":{"value":"followedBy"},"val":{"value":"http://www.wikidata.org/entity/Q11"},"valLabel":{"value":"The Long Shore"},"date":{"value":"2024-06-01T00:00:00Z"}},
            {"kind":{"value":"follows"},"val":{"value":"http://www.wikidata.org/entity/Q12"},"valLabel":{"value":"Q12"}},
            {"kind":{"value":"subject"},"val":{"value":"http://www.wikidata.org/entity/Q13"},"valLabel":{"value":"lighthouse keeper"}},
            {"kind":{"value":"setIn"},"val":{"value":"http://www.wikidata.org/entity/Q14"},"valLabel":{"value":"Orkney"}},
            {"kind":{"value":"release"},"date":{"value":"2021-10-22T00:00:00Z"},"cerLabel":{"value":"United Kingdom"}},
            {"kind":{"value":"release"},"date":{"value":"2021-09-03T00:00:00Z"},"cerLabel":{"value":"Venice"}},
            {"kind":{"value":"filmStart"},"date":{"value":"2020-01-14T00:00:00Z"}},
            {"kind":{"value":"filmStart"},"date":{"value":"2020-02-01T00:00:00Z"}},
            {"kind":{"value":"filmEnd"},"date":{"value":"2020-03-20T00:00:00Z"}}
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
        val a = FrameParsing.article(FrameParsing.parseFacts(SPARQL)!!, EXTRACT, "https://covers.openlibrary.org/b/id/9-L.jpg")
        assertTrue(a.worthShowing)
        val (back, t) = FrameParsing.decode(FrameParsing.encode(SPARQL, EXTRACT, "https://covers.openlibrary.org/b/id/9-L.jpg", 42L))!!
        assertEquals(a, back); assertEquals(42L, t)
        assertEquals("https://covers.openlibrary.org/b/id/9-L.jpg", back.facts.basedOn.first().cover)
        val thin = FrameParsing.article(FrameParsing.parseFacts("""{"results":{"bindings":[]}}""")!!, "== Production ==\n$long")
        assertFalse(thin.worthShowing)
    }

    @Test fun placesCarryCoordinatesFlagPhotoAndAMapLink() {
        val p = FrameParsing.parseFacts(SPARQL)!!.places.single()
        assertEquals(59.0, p.lat!!, 0.0); assertEquals(-3.0, p.lon!!, 0.0)
        assertEquals("\uD83C\uDDEC\uD83C\uDDE7", p.flag)
        assertEquals("geo:59.0,-3.0?q=59.0,-3.0(Orkney)", p.geo)
        assertTrue(p.image!!.contains("Orkney"))
        assertEquals("https://en.wikipedia.org/wiki/Orkney", p.wiki)
    }

    @Test fun awardsHaveYearCeremonyAndLinkInOrder() {
        val aw = FrameParsing.parseFacts(SPARQL)!!.awards
        assertEquals(listOf("Sutherland Trophy", "BAFTA Award for Outstanding Debut"), aw.map { it.name })
        assertEquals(2022, aw[1].year)
        assertEquals("75th British Academy Film Awards", aw[1].ceremony)
        assertEquals("https://en.wikipedia.org/wiki/75th_British_Academy_Film_Awards", aw[1].wiki)
    }

    @Test fun bookAlbumAndComposerAreLinkable() {
        val f = FrameParsing.parseFacts(SPARQL)!!
        val w = f.basedOn.single()
        assertEquals("Letters from the Light", w.name); assertEquals(1998, w.year)
        assertEquals("https://openlibrary.org/works/OL123W", w.openLibraryUrl)
        assertEquals(4242, w.authors.single().tmdbId)
        val al = f.soundtrack!!
        assertEquals("https://coverartarchive.org/release-group/0f1e2d3c-4b5a-6978-8a9b-0c1d2e3f4a5b/front-250", al.cover)
        assertEquals("https://musicbrainz.org/release-group/0f1e2d3c-4b5a-6978-8a9b-0c1d2e3f4a5b", al.page)
        assertEquals(77, f.composers.single().tmdbId)
    }

    @Test fun openLibraryCoversFromWorksAndEditions() {
        assertEquals("https://covers.openlibrary.org/b/id/8231856-L.jpg", FrameParsing.openLibraryCover("OL1W", """{"title":"x","covers":[8231856,1]}"""))
        assertEquals("https://covers.openlibrary.org/b/olid/OL5M-L.jpg", FrameParsing.openLibraryCover("OL5M", null))
        assertNull(FrameParsing.openLibraryCover("OL1W", """{"covers":[-1]}"""))
        assertNull(FrameParsing.openLibraryCover("OL1W", null))
    }

    @Test fun hooksAreTheOpeningSentence() {
        assertEquals("The director spent four winters on the island before writing a page, living with the keepers' families.", FrameParsing.hook(long))
        assertEquals("It rained. Then the crew moved the whole set to the harbour wall overnight.", FrameParsing.hook("It rained. Then the crew moved the whole set to the harbour wall overnight. More followed."))
    }

    @Test fun tmdbFrameKeepsTextlessStillsStudiosClipsAndRealReviews() {
        val root = kotlinx.serialization.json.Json.parseToJsonElement("""{
            "release_date":"2021-09-24","budget":5000000,"revenue":0,
            "production_companies":[{"id":7,"name":"North Light","logo_path":"/n.png"},{"id":8,"name":"Harbour Films","logo_path":null}],
            "images":{"backdrops":[{"file_path":"/t.jpg","iso_639_1":"en","vote_average":9},{"file_path":"/a.jpg","iso_639_1":null,"vote_average":5},{"file_path":"/b.jpg","iso_639_1":null,"vote_average":7}],
              "posters":[{"file_path":"/p.jpg","vote_average":1}]},
            "keywords":{"keywords":[{"id":1,"name":"lighthouse"},{"id":2,"name":"island"}]},
            "videos":{"results":[{"site":"YouTube","type":"Trailer","key":"tr","name":"Trailer"},{"site":"YouTube","type":"Featurette","key":"ft","name":"Making the storm"},{"site":"Vimeo","type":"Featurette","key":"v","name":"x"}]},
            "reviews":{"results":[{"author":"short","content":"Too short."},{"author":"Marion","url":"https://www.themoviedb.org/review/1","content":"A patient, generous film that trusts its audience to sit with silence and weather, and is rewarded for it.","author_details":{"rating":8}}]}
        }""").jsonObject
        val f = com.dipash.app.core.data.metadata.Tmdb.parseFrame(root)
        assertEquals(listOf("b.jpg", "a.jpg", "t.jpg"), f.backdrops.map { it.substringAfterLast('/') })
        assertEquals(listOf("North Light", "Harbour Films"), f.companies.map { it.name }); assertNull(f.companies[1].logo)
        assertEquals(5_000_000L, f.budget); assertNull(f.revenue)
        assertEquals(listOf("lighthouse", "island"), f.keywords.map { it.name })
        assertEquals(listOf("ft"), f.makingOf.map { it.key })
        assertEquals("https://www.youtube.com/watch?v=ft", f.makingOf[0].url)
        assertEquals(listOf("Marion"), f.reviews.map { it.author })
        assertEquals(2021, f.year)
    }

    @Test fun newBrowseKindsHaveTitles() {
        val m = com.dipash.app.core.model.TitleType.Movie
        assertEquals("From North Light", com.dipash.app.feature.discover.BrowseSpec(m, "company", "7|North Light").title)
        assertEquals("Biggest earners of 2021", com.dipash.app.feature.discover.BrowseSpec(m, "earners", "2021").title)
        assertTrue(com.dipash.app.feature.discover.BrowseSpec(m, "keyword", "1|lighthouse").title.startsWith("“lighthouse”"))
    }

    @Test fun theComposerIsFoundWhateverTmdbCallsTheJobAndGetsAPhoto() = kotlinx.coroutines.runBlocking {
        val root = kotlinx.serialization.json.Json.parseToJsonElement("""{"credits":{"crew":[
            {"id":1,"name":"Joe Wright","job":"Director","profile_path":"/j.jpg"},
            {"id":2,"name":"Dario Marianelli","job":"Music","profile_path":null}
        ]}}""").jsonObject
        val f = com.dipash.app.core.data.metadata.Tmdb.parseFrame(root)
        val base = com.dipash.app.feature.frame.composerOf(f, null, null)!!
        assertEquals("Dario Marianelli", base.name); assertEquals(2, base.id); assertNull(base.photo)
        // No picture on the credit: the person's own profile is asked, by id.
        val asked = mutableListOf<Int>()
        assertEquals("https://image.tmdb.org/t/p/h632/dm.jpg", com.dipash.app.feature.frame.composerPhoto(base, null) { asked += it; "https://image.tmdb.org/t/p/h632/dm.jpg" })
        assertEquals(listOf(2), asked)
        // No TMDB picture either: the Commons photo of the same person.
        val wd = com.dipash.app.core.data.metadata.FramePerson("Dario Marianelli", "https://commons.wikimedia.org/wiki/Special:FilePath/DM.jpg?width=400", 2)
        assertEquals(wd.image, com.dipash.app.feature.frame.composerPhoto(base, wd) { null })
        // Only Wikidata knows him (no TMDB key): his Commons photo, and no profile request without an id.
        val only = com.dipash.app.feature.frame.composerOf(null, null, wd.copy(tmdbId = null))!!
        assertEquals(wd.image, com.dipash.app.feature.frame.composerPhoto(only, wd.copy(tmdbId = null)) { error("no id, no request") })
        assertEquals("DM", com.dipash.app.feature.frame.initials("Dario Marianelli"))
        assertEquals("V", com.dipash.app.feature.frame.initials("Vangelis"))
    }

    @Test fun commonsPhotosAreAskedAsSizedThumbnails() {
        val f = FrameParsing.parseFacts(SPARQL)!!
        val urls = listOfNotNull(f.places.single().image) + f.composers.mapNotNull { it.image } + f.basedOn.flatMap { it.authors }.mapNotNull { it.image }
        assertTrue(urls.isNotEmpty())
        urls.forEach { assertTrue(it, Regex("""^https://commons\.wikimedia\.org/wiki/Special:FilePath/[^?]+\?width=\d+$""").matches(it)) }
        assertTrue(f.places.single().image!!.endsWith("?width=800"))
    }

    private val MB = """{"releases":[
        {"id":"r1","relations":[{"type":"discogs","url":{"resource":"https://www.discogs.com/release/1"}}]},
        {"id":"r2","relations":[
            {"type":"free streaming","url":{"resource":"https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy"}},
            {"type":"streaming","url":{"resource":"https://itunes.apple.com/gb/album/the-quiet-year-original-score/1440000001"}}
        ]}
    ]}"""
    private val ITUNES = """{"resultCount":3,"results":[
        {"wrapperType":"collection","collectionName":"Quiet Year Blues","collectionViewUrl":"https://music.apple.com/us/album/quiet-year-blues/1?uo=4","releaseDate":"2021-01-01T08:00:00Z"},
        {"wrapperType":"collection","collectionName":"The Quiet Year (Original Motion Picture Soundtrack)","collectionViewUrl":"https://music.apple.com/us/album/the-quiet-year/2?uo=4","releaseDate":"2021-09-24T07:00:00Z"},
        {"wrapperType":"collection","collectionName":"The Quiet Year","collectionViewUrl":"https://music.apple.com/us/album/the-quiet-year/3?uo=4","releaseDate":"2015-01-01T08:00:00Z"}
    ]}"""

    @Test fun musicBrainzLinksGiveExactAlbumPages() {
        val l = FrameParsing.musicBrainzListen(MB)
        assertEquals("https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy", l.spotify)
        assertEquals("https://music.apple.com/gb/album/the-quiet-year-original-score/1440000001", l.apple)
        assertEquals(com.dipash.app.core.data.metadata.FrameListen(), FrameParsing.musicBrainzListen("""{"releases":[]}"""))
        assertEquals(com.dipash.app.core.data.metadata.FrameListen(), FrameParsing.musicBrainzListen("not json"))
    }

    @Test fun applesSearchPicksTheFilmsSoundtrack() {
        assertEquals("https://music.apple.com/us/album/the-quiet-year/2", FrameParsing.itunesAlbum(ITUNES, "The Quiet Year", null, 2021))
        // The soundtrack's exact name wins outright.
        assertEquals("https://music.apple.com/us/album/the-quiet-year/3", FrameParsing.itunesAlbum(ITUNES, null, "The Quiet Year", null))
        // Nothing carrying the film's name: no album, rather than a wrong one.
        assertNull(FrameParsing.itunesAlbum(ITUNES, "Northern Lights", null, null))
    }

    @Test fun listenOpensAlbumPagesOrSaysItsASearch() {
        val exact = FrameParsing.listenLinks(FrameParsing.musicBrainzListen(MB), "The Quiet Year (Original Score)")
        assertEquals(listOf("Spotify", "YouTube Music", "Apple Music"), exact.map { it.label })
        assertEquals(listOf("https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy"), exact[0].uris)
        val search = FrameParsing.listenLinks(com.dipash.app.core.data.metadata.FrameListen(), "Pride & Prejudice soundtrack")
        assertEquals(listOf("Spotify (search)", "YouTube Music", "Apple Music (search)"), search.map { it.label })
        assertEquals(listOf("spotify:search:Pride%20%26%20Prejudice%20soundtrack", "https://open.spotify.com/search/Pride%20%26%20Prejudice%20soundtrack"), search[0].uris)
        assertEquals("https://music.youtube.com/search?q=Pride+%26+Prejudice+soundtrack", search[1].uris.single())
        assertEquals("https://music.apple.com/search?term=Pride+%26+Prejudice+soundtrack", search[2].uris.single())
    }

    @Test fun resolvedListenLinksAreCachedWithTheRest() {
        val body = FrameParsing.encode(SPARQL, EXTRACT, null, 7L, MB, ITUNES)
        val (a, _) = FrameParsing.decode(body)!!
        assertEquals("https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy", a.listen.spotify)
        assertEquals("https://music.apple.com/gb/album/the-quiet-year-original-score/1440000001", a.listen.apple)
        // Without MusicBrainz's Apple link, Apple's search answer fills it in.
        val (b, _) = FrameParsing.decode(FrameParsing.encode(SPARQL, EXTRACT, null, 7L, null, ITUNES))!!
        assertNull(b.listen.spotify)
        assertEquals("https://music.apple.com/us/album/the-quiet-year/2", b.listen.apple)
        assertEquals("The Quiet Year", b.filmName)
    }
}
