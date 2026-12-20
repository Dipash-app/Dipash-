package com.dipash.app

import com.dipash.app.core.data.journal.JournalEditionsMath
import com.dipash.app.core.data.journal.OwnFilm
import com.dipash.app.core.data.metadata.CreditEntry
import com.dipash.app.core.data.metadata.FramePlace
import com.dipash.app.core.data.metadata.FrameParsing
import com.dipash.app.core.data.metadata.FrameTopic
import com.dipash.app.core.data.metadata.Gem
import com.dipash.app.core.data.metadata.Keyword
import com.dipash.app.core.data.metadata.Person
import com.dipash.app.core.data.metadata.RabbitDoors
import com.dipash.app.core.data.metadata.RabbitNode
import com.dipash.app.core.data.metadata.TitleCollection
import com.dipash.app.core.data.metadata.TitleFacts
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.data.metadata.TmdbExtras
import com.dipash.app.core.data.metadata.WikidataQueries
import com.dipash.app.core.data.passport.CollectedStamp
import com.dipash.app.core.data.passport.PassportMath
import com.dipash.app.core.data.passport.PassportRepository
import com.dipash.app.core.data.passport.Watched
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate

/** Cinema Journal phase 2: facts kept per film, stamps, the Home blocks and the Rabbit Hole's doors. Sample data is made up. */
@org.junit.runner.RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class JournalPhaseTwoDataTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun film(i: Int, name: String = "Film $i") = Title("tt000000$i", TitleType.Movie, name, poster = "p$i", background = "b$i", year = "20${10 + i}")

    @Test fun tmdbFactsKeepReleaseDirectorsAndVotes() {
        val root = Json.parseToJsonElement(
            """{"title":"The Quiet Year","release_date":"2001-12-20","original_language":"en","production_countries":[{"iso_3166_1":"GB"}],
               "vote_average":7.6,"vote_count":2400,"backdrop_path":"/b.jpg",
               "credits":{"crew":[{"id":9,"name":"Mara Quinn","job":"Director"},{"id":9,"name":"Mara Quinn","job":"Director"},{"id":78,"name":"Lena Ito","job":"Director of Photography"}]}}""",
        ).jsonObject
        val f = Tmdb.parseFacts(TitleType.Movie, 501, root)
        assertEquals(listOf("GB"), f.countries)
        assertEquals(2001, f.year)
        assertEquals("2001-12-20", f.release)
        assertEquals(listOf(9 to "Mara Quinn"), f.directors)
        assertEquals(501, f.tmdbId)
        assertEquals(7.6, f.vote!!, 0.0)
        assertEquals(2400, f.votes)
        assertEquals("The Quiet Year", f.name)
        assertTrue(f.backdrop!!.endsWith("/w1280/b.jpg"))
    }

    @Test fun hiddenGemsKeepTheirVoteCounts() {
        val g = Tmdb.parseGems(Json.parseToJsonElement("""{"results":[{"id":7,"title":"Small Hours","vote_average":7.9,"vote_count":1240,"popularity":3.1,"backdrop_path":"/s.jpg","release_date":"2016-02-01"},{"id":8}]}""").jsonObject).single()
        assertEquals("tmdb:movie:7", g.title.id)
        assertEquals(1240, g.votes)
        assertEquals("2016", g.title.year)
    }

    @Test fun passportFactsAreLookedUpAgainWhenOldOrStale() = runBlocking {
        var now = 1_000L
        var calls = 0
        val dir = tmp.newFolder("passport")
        // A copy written by an older version (no "v"): looked up again for its release date and directors.
        java.io.File(dir, "passport.json").writeText("""{"tt0000001":{"countries":["FR"],"language":"fr","year":1960}}""")
        val repo = PassportRepository(dir, { now }) { _, _ -> calls++; TitleFacts(listOf("FR"), "fr", 1960, "1960-05-11", listOf(3 to "Agnès Varda"), 33) }
        val w = listOf(Watched("tt0000001", TitleType.Movie, "Cléo"))
        assertEquals(listOf(3 to "Agnès Varda"), repo.fill(w)["tt0000001"]!!.directors)
        assertEquals(1, calls)
        repo.fill(w)
        assertEquals("fresh copies aren't asked again", 1, calls)
        now += PassportRepository.REFRESH_MS + 1
        repo.fill(w)
        assertEquals("after 60 days the copy is refreshed", 2, calls)
        assertEquals("1960-05-11", repo.cached()["tt0000001"]!!.release)
    }

    @Test fun stampsAreFirstsAndMilestonesNamedByTheirFilm() {
        val facts = HashMap<String, TitleFacts>()
        val watched = (1..12).map { i ->
            val id = "tt00000%02d".format(i)
            facts[id] = TitleFacts(
                if (i == 1) listOf("JP") else listOf("FR"), if (i <= 10) "fr" else "en", if (i == 3) 1975 else 2010,
                directors = if (i <= 5) listOf(9 to "Agnès Varda") else emptyList(),
            )
            Watched(id, TitleType.Movie, "Film $i", at = i * 1000L)
        } + Watched("tt0000099", TitleType.Series, "A Show", at = 99_000)
        val s = PassportMath.collected(watched, facts)
        val byId = s.associateBy { it.id }
        assertEquals("Film 1", byId["country:JP"]!!.film)
        assertEquals("First from Japan", byId["country:JP"]!!.title)
        assertEquals("Film 2", byId["country:FR"]!!.film)
        assertEquals("’70s", byId["decade:1970"]!!.mark)
        assertEquals("Film 3", byId["decade:1970"]!!.film)
        assertEquals("First in French", byId["language:fr"]!!.title)
        assertEquals("Film 11", byId["language:en"]!!.film)
        assertEquals("Five by Agnès Varda", byId["director:9"]!!.title)
        assertEquals("Film 5", byId["director:9"]!!.film)
        assertEquals("Film 10", byId["world10"]!!.film)
        assertEquals(CollectedStamp.Kind.World, byId["world10"]!!.kind)
        assertEquals("newest first", "Film 11", s.first().film)
        assertTrue("series don't collect stamps", s.none { it.film == "A Show" })
    }

    private val films = listOf(OwnFilm(film(1), watched = true), OwnFilm(film(2), watched = false), OwnFilm(film(3), watched = false), OwnFilm(film(4), watched = true))
    private val facts = mapOf(
        "tt0000001" to TitleFacts(emptyList(), "en", 2001, "2001-12-20", listOf(9 to "Mara Quinn"), 101, 7.8, 5000),
        "tt0000002" to TitleFacts(emptyList(), "en", 2014, "2014-03-01", listOf(9 to "Mara Quinn"), 102, 8.1, 23000),
        "tt0000003" to TitleFacts(emptyList(), "en", 2016, "2016-02-29", listOf(5 to "Jon Lee"), 103, 6.0, 40),
        "tt0000004" to TitleFacts(emptyList(), "en", 2020, "2020-12-20", emptyList(), 104),
    )

    @Test fun anniversariesAreTodayInAnEarlierYearRoundNumbersFirst() {
        val a = JournalEditionsMath.anniversaries(films, facts, LocalDate.of(2026, 12, 20))
        assertEquals(listOf("tt0000001" to 25, "tt0000004" to 6), a.map { it.film.imdbId to it.years })
        assertEquals("20 December 2001", a.first().releasedText)
        // 29 February is remembered on 28 February in other years.
        assertEquals(listOf(10), JournalEditionsMath.anniversaries(films, facts, LocalDate.of(2026, 2, 28)).map { it.years })
        assertTrue(JournalEditionsMath.anniversaries(films, facts, LocalDate.of(2001, 12, 20)).none { it.years < 1 })
    }

    @Test fun theDoubleFeatureIsTwoOfYourFilmsBySameDirectorInOrder() {
        val d = JournalEditionsMath.doubleFeature(films, facts, day = 3)!!
        assertEquals(listOf("Film 1", "Film 2"), listOf(d.first.name, d.second.name))
        assertEquals("Both directed by Mara Quinn", d.link)
        assertEquals(9, d.personId)
        assertNull(JournalEditionsMath.doubleFeature(films.take(1), facts, 0))
        val fb = JournalEditionsMath.doubleFeatureFromCredits(film(5, "Tonight"), 9 to "Mara Quinn", listOf(film(5, "Tonight"), film(0, "Earlier")))!!
        assertEquals(listOf("Earlier", "Tonight"), listOf(fb.first.name, fb.second.name))
    }

    @Test fun theUnexpectedPickSkipsYourFilms() {
        fun gem(id: Int) = Gem(Title("tmdb:movie:$id", TitleType.Movie, "G$id", background = "b"), 900, 2.0)
        assertEquals("G105", JournalEditionsMath.unexpected(listOf(gem(101), gem(105)), setOf(101, 102), day = 7)!!.title.name)
        assertNull(JournalEditionsMath.unexpected(listOf(gem(101)), setOf(101), 0))
    }

    @Test fun threeReasonsNeedThreeRealFacts() {
        val article = FrameParsing.article(FrameParsing.parseFacts(BeyondTheFrameParsingTest.SPARQL)!!, BeyondTheFrameParsingTest.EXTRACT)
        val r = JournalEditionsMath.threeReasons(film(2), facts["tt0000002"], article, mapOf(9 to film(1)))!!
        assertEquals(
            listOf(
                "It won 2 awards, including the Sutherland Trophy",
                "Rated 8.1 out of 10 by 23,000 people on TMDB",
                "Directed by Mara Quinn, who also made Film 1, which you've watched",
            ),
            r.reasons.map { it.text },
        )
        assertNull("a thin film gets no block", JournalEditionsMath.threeReasons(film(3), facts["tt0000003"], null, emptyMap()))
    }

    @Test fun somewhereOnEarthLeadsWithAPicture() {
        val a = FrameParsing.article(FrameParsing.parseFacts(BeyondTheFrameParsingTest.SPARQL)!!, BeyondTheFrameParsingTest.EXTRACT)
        val pictured = a.copy(facts = a.facts.copy(places = listOf(FramePlace("Orkney", "img", 59.0, -3.0, "GB", null), FramePlace("Stromness", null, null, null, "GB", null))))
        val spots = JournalEditionsMath.places(listOf(film(1) to pictured, film(2) to null), day = 0)
        assertEquals(listOf("Orkney", "Stromness"), spots.map { it.place.name })
        assertEquals("Film 1", spots.first().film.name)
        assertTrue(JournalEditionsMath.places(listOf(film(1) to a.copy(facts = a.facts.copy(places = listOf(FramePlace("x", null, null, null, null, null))))), 0).isEmpty())
    }

    @Test fun yourFilmsAreFinishedAndListedFilmsOnce() {
        val own = JournalEditionsMath.ownFilms(
            listOf(Watched("tt0000001", TitleType.Movie, "One"), Watched("tt0000009", TitleType.Series, "Show")),
            listOf(film(1), film(2), Title("tmdb:movie:5", TitleType.Movie, "No IMDb")), facts,
        )
        assertEquals(listOf("tt0000001" to true, "tt0000002" to false), own.map { it.imdbId to it.watched })
    }

    private val extras = TmdbExtras(
        501,
        crew = listOf(Person(9, "Mara Quinn", "Director", "f"), Person(77, "Jon Vale", "Original Music Composer", null), Person(78, "Lena Ito", "Director of Photography", null), Person(80, "Sam Key", "Producer", null)),
        collection = TitleCollection(3, "The Island Trilogy", null, listOf(film(1), film(2))),
    )

    @Test fun aFilmsDoorsAreItsMakersSourceSubjectsCollectionAndRarerKeywords() {
        val a = FrameParsing.article(FrameParsing.parseFacts(BeyondTheFrameParsingTest.SPARQL)!!, BeyondTheFrameParsingTest.EXTRACT)
        val doors = RabbitDoors.fromFilm("The Quiet Year", extras, a, listOf(Keyword(1, "lighthouse"), Keyword(2, "duringcreditsstinger"), Keyword(3, "grief")))
        assertEquals(
            listOf(
                "Mara Quinn directed The Quiet Year", "Jon Vale scored The Quiet Year", "Lena Ito shot The Quiet Year",
                "Ruth Moss wrote Letters from the Light, which The Quiet Year is based on",
                "The Quiet Year is about lighthouse keeper", "The Quiet Year is set in Orkney",
                "The Quiet Year is part of The Island Trilogy",
                "The Quiet Year is tagged “lighthouse” on TMDB", "The Quiet Year is tagged “grief” on TMDB",
            ),
            doors.map { it.why },
        )
        assertEquals("Q14", (doors.first { it.node is RabbitNode.Topic && (it.node as RabbitNode.Topic).topic.setting }.node as RabbitNode.Topic).topic.qid)
    }

    @Test fun aPersonsDoorsAreTheirOtherWorkSayingWhatTheyDid() {
        val p = RabbitNode.Person(9, "Mara Quinn", null, "Director")
        val credits = listOf(
            CreditEntry("movie", 1, "Glass City", null, "2009", 30.0, 900, "Director"),
            CreditEntry("tv", 2, "Harbour", null, "2012", 50.0, 400, "Director"),
            CreditEntry("movie", 3, "Cameo", null, "2015", 10.0, 300, "Herself at the bar"),
            CreditEntry("movie", 4, "Unseen", null, "2016", 99.0, 3, "Director"),
            CreditEntry("movie", 501, "The Quiet Year", null, "2021", 40.0, 2400, "Director"),
        )
        val doors = RabbitDoors.fromPerson(p, credits, visited = setOf("film:tmdb501"))
        assertEquals(listOf("Glass City", "Cameo", "Harbour"), doors.map { it.node.label })
        assertEquals(listOf("Also directed by Mara Quinn", "Mara Quinn plays Herself at the bar", "Also directed by Mara Quinn"), doors.map { it.why })
    }

    @Test fun topicFilmsComeFromWikidataWithImdbIds() {
        assertNull(WikidataQueries.filmsAboutQuery("Q1 } DROP", false))
        assertTrue(WikidataQueries.filmsAboutQuery("Q14", true)!!.contains("wdt:P840 wd:Q14"))
        val body = """{"results":{"bindings":[
            {"film":{"value":"x"},"filmLabel":{"value":"Island Song"},"imdb":{"value":"tt0123456"},"date":{"value":"1998-04-01T00:00:00Z"}},
            {"film":{"value":"y"},"filmLabel":{"value":"Q99"},"imdb":{"value":"tt0999999"}},
            {"film":{"value":"z"},"filmLabel":{"value":"Older"},"imdb":{"value":"tt0011111"},"date":{"value":"1950-01-01T00:00:00Z"}}
        ]}}"""
        val films = WikidataQueries.parseFilmsAbout(body)!!
        assertEquals(listOf("Older", "Island Song"), films.map { it.name })
        assertEquals("1998", films[1].year)
        val doors = RabbitDoors.fromTopic(FrameTopic("Orkney", "Q14", true), films, emptySet())
        assertEquals("Also set in Orkney", doors.first().why)
    }
}
