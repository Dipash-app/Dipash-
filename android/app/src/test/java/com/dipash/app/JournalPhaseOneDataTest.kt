package com.dipash.app

import com.dipash.app.core.data.metadata.BeforeYouWatch
import com.dipash.app.core.data.metadata.ContentRating
import com.dipash.app.core.data.metadata.ExternalRating
import com.dipash.app.core.data.metadata.FrameParsing
import com.dipash.app.core.data.metadata.Keyword
import com.dipash.app.core.data.metadata.Person
import com.dipash.app.core.data.metadata.RatingSource
import com.dipash.app.core.data.metadata.Timeline
import com.dipash.app.core.data.metadata.TitleCollection
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.data.metadata.TmdbExtras
import com.dipash.app.core.data.metadata.TmdbRelease
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

/** Cinema Journal phase 1: the new Wikidata kinds, After the Credits text, the timeline, Before You Watch and the signature. */
class JournalPhaseOneDataTest {
    private val facts = FrameParsing.parseFacts(BeyondTheFrameParsingTest.SPARQL)!!
    private val article = FrameParsing.article(facts, BeyondTheFrameParsingTest.EXTRACT)

    @Test fun wikidataGivesConnectionsSubjectsReleasesAndFilmingDates() {
        val next = facts.followedBy.single()
        assertEquals("The Long Shore", next.name)
        assertEquals(2024, next.year)
        assertEquals(502, next.tmdbId)
        assertEquals("https://en.wikipedia.org/wiki/The_Long_Shore", next.wiki)
        assertTrue("unlabelled items are dropped", facts.follows.isEmpty())
        assertEquals(listOf("lighthouse keeper"), facts.subjects)
        assertEquals(listOf("2021-09-03", "2021-10-22"), facts.releases.map { it.date })
        assertEquals("Venice", facts.releases.first().place)
        assertEquals("2020-01-14", facts.filmingStart)
        assertEquals("2020-03-20", facts.filmingEnd)
    }

    @Test fun theEndingIsThePlotsLastParagraphsAndInterpretationsAreThemes() {
        val ending = article.ending!!
        assertEquals("Plot", ending.heading)
        assertTrue(ending.text.startsWith("The director spent four winters"))
        assertEquals(listOf("Themes"), article.interpretations.map { it.heading })
        assertNull("no sequel section in the sample", article.sequel)
    }

    @Test fun aSequelSectionIsFoundAndOnlyTheLastTwoPlotParagraphsAreKept() {
        val p1 = "Mara comes back to the island in the first week of winter and opens the cottage for the first time in years."
        val p2 = "She reads the letters in the order they were written, and learns her father had kept a second family on the mainland."
        val p3 = "In the last scene she leaves the lamp burning and takes the ferry, the letters left unread in the drawer for her brother."
        val sequel = "A sequel, The Long Shore, was announced in 2022 with Quinn returning to write and direct. It follows Mara's brother on the mainland and was released in 2024."
        val text = "Intro.\n\n== Plot ==\n$p1\n$p2\n$p3\n\n== Sequel ==\n$sequel\n"
        val secs = FrameParsing.sections(text)
        val ending = FrameParsing.ending(secs)!!
        assertFalse(ending.text.contains("first week of winter"))
        assertTrue(ending.text.startsWith("She reads the letters") && ending.text.endsWith("for her brother."))
        assertEquals("Sequel", FrameParsing.sequel(secs)!!.heading)
    }

    @Test fun datesReadLikeAJournal() {
        assertEquals("14 January 2020", FrameParsing.dateLabel("2020-01-14"))
        assertEquals("1998", FrameParsing.dateLabel("1998-01-01"))
    }

    @Test fun tmdbReleaseDatesKeepTypeAndFestivalNote() {
        val root = Json.parseToJsonElement(
            """{"release_dates":{"results":[
                {"iso_3166_1":"IT","release_dates":[{"type":1,"release_date":"2021-09-03T00:00:00.000Z","note":"Venice Film Festival"}]},
                {"iso_3166_1":"GB","release_dates":[{"type":3,"release_date":"2021-10-22T00:00:00.000Z","note":""},{"type":4,"release_date":"bad"}]}
            ]}}""",
        ).jsonObject
        assertEquals(
            listOf(TmdbRelease("IT", 1, "2021-09-03", "Venice Film Festival"), TmdbRelease("GB", 3, "2021-10-22", null)),
            Tmdb.parseReleases(root),
        )
    }

    private val releases = listOf(TmdbRelease("IT", 1, "2021-09-03", "Venice Film Festival"), TmdbRelease("GB", 3, "2021-10-22", null), TmdbRelease("US", 4, "2022-01-10", null))

    @Test fun theTimelineHasOnlyRealDatesInOrder() {
        val t = Timeline.build(article, releases)
        assertEquals(
            listOf(
                "Letters from the Light is published (Ruth Moss)", "Filming begins", "Filming wraps", "Premieres at Venice Film Festival",
                "Opens in cinemas in United Kingdom", "The soundtrack album The Quiet Year (Original Score) is released",
                "Wins the Sutherland Trophy", "Wins the BAFTA Award for Outstanding Debut at the 75th British Academy Film Awards", "Followed by The Long Shore",
            ),
            t.map { it.label },
        )
        assertEquals("3 September 2021", t[3].dateText)
        assertEquals("1998", t[0].dateText)
    }

    @Test fun withoutTmdbTheTimelineUsesWikidatasFirstRelease() {
        val t = Timeline.build(article, emptyList())
        assertTrue(t.any { it.label == "First released in Venice" && it.date == "2021-09-03" })
    }

    @Test fun fewerThanThreePointsMeansNoTimeline() {
        val thin = article.copy(facts = article.facts.copy(basedOn = emptyList(), awards = emptyList(), soundtrack = null, followedBy = emptyList(), filmingEnd = null, releases = emptyList()))
        assertTrue(Timeline.build(thin, emptyList()).isEmpty())
        assertTrue(Timeline.build(null, emptyList()).isEmpty())
    }

    private val film = Title("tt0000003", TitleType.Movie, "The Quiet Year", year = "2021", genres = listOf("Drama", "Mystery"))
    private val first = Title("tmdb:movie:500", TitleType.Movie, "The Lamp Room", year = "2017")

    @Test fun beforeYouWatchIsFactsOnly() {
        val extras = TmdbExtras(
            501, certification = ContentRating("15", "GB", listOf("strong language", "suicide references")),
            keywords = listOf(Keyword(1, "lighthouse"), Keyword(2, "grief")), originalLanguage = "gd",
            collection = TitleCollection(3, "The Island Trilogy", null, listOf(first, film, Title("tmdb:movie:502", TitleType.Movie, "The Long Shore"))),
        )
        val ratings = listOf(ExternalRating(RatingSource.Imdb, 7.6, "7.6"), ExternalRating(RatingSource.Tomatoes, 94.0, "94%"))
        val b = BeforeYouWatch.build(film, "2h 4m", extras, ratings, article, null, LocalTime.of(20, 38))
        assertEquals(124, b.runtimeMinutes)
        assertEquals("10:42 pm", b.endsAround)
        assertEquals("15", b.certification)
        assertEquals("strong language · suicide references", b.advice)
        assertEquals(listOf("drama", "mystery", "lighthouse", "grief"), b.mood)
        assertEquals("IMDb 7.6 · Rotten Tomatoes 94%", b.ratings)
        assertEquals("Part 2 of 3 in The Island Trilogy", b.collection)
        assertEquals(first, b.startWith)
        assertEquals("Letters from the Light (1998) by Ruth Moss", b.basedOn)
        assertEquals("lighthouse keeper", b.subject)
        assertEquals("Scottish Gaelic", b.language)
        assertTrue(b.worthShowing)
    }

    @Test fun runtimesInEveryShape() {
        assertEquals(124, BeforeYouWatch.minutes("2h 4m"))
        assertEquals(98, BeforeYouWatch.minutes("98 min"))
        assertEquals(60, BeforeYouWatch.minutes("1h"))
        assertNull(BeforeYouWatch.minutes("unknown"))
        assertNull(BeforeYouWatch.minutes(null))
    }

    @Test fun aThinFilmGetsNoCard() {
        assertFalse(BeforeYouWatch.build(film.copy(genres = emptyList()), null, null, emptyList(), null, null).worthShowing)
    }

    @Test fun theSignatureCountsOnlyWhatTmdbSays() {
        fun film(id: Int, date: String, genres: String, vote: Double, votes: Int, job: String = "Director") =
            """{"id":$id,"title":"Film $id","media_type":"movie","job":"$job","release_date":"$date","genre_ids":[$genres],"vote_average":$vote,"vote_count":$votes,"popularity":$id,"backdrop_path":"/b$id.jpg","poster_path":"/p$id.jpg"}"""
        val credits = Json.parseToJsonElement(
            """{"crew":[${film(1, "2009-05-01", "18", 7.0, 300)},${film(2, "2014-03-01", "18,9648", 8.0, 900)},${film(3, "2021-09-03", "18,10749", 7.6, 400)},
               ${film(4, "2030-01-01", "18", 0.0, 0)},${film(5, "2012-01-01", "35", 6.0, 20)},${film(6, "2016-01-01", "18", 9.0, 999, job = "Writer")}]}""",
        ).jsonObject
        fun details(kw: String, extra: String) = Json.parseToJsonElement(
            """{"keywords":{"keywords":[$kw]},"credits":{"cast":[{"id":31,"name":"Ava Stone","profile_path":"/a.jpg"}$extra],
               "crew":[{"id":77,"name":"Jon Vale","job":"Original Music Composer"},{"id":9,"name":"Mara Quinn","job":"Screenplay"}]}}""",
        ).jsonObject
        val island = """{"id":1,"name":"island"}"""
        val grief = """{"id":2,"name":"grief"}"""
        val d = listOf(details("$island,$grief", ""), details(island, ""), details(grief, """,{"id":32,"name":"Noah Brandt"}"""))
        val sig = Tmdb.signature(9, "Mara Quinn", credits, d, today = "2026-12-20")
        assertEquals("unreleased and non-directing credits are left out", listOf("Film 1", "Film 5", "Film 2", "Film 3"), sig.films.map { it.name })
        assertEquals(2009, sig.firstYear)
        assertEquals(2021, sig.lastYear)
        assertEquals("Drama" to 3, sig.genres.first())
        assertEquals("only films with 50+ votes are averaged", 7.533, sig.averageRating!!, 0.01)
        assertEquals(listOf("island" to 2, "grief" to 2), sig.keywords)
        assertEquals(listOf("Ava Stone", "Jon Vale"), sig.collaborators.map { it.name })
        assertEquals(listOf(3, 3), sig.collaborators.map { it.films })
        assertTrue("the director isn't their own collaborator", sig.collaborators.none { it.id == 9 })
        assertEquals("Quinn's 4th film · mostly drama and mystery · since 2009", sig.styleLine(3))
        assertEquals("4 films as director · mostly drama and mystery · since 2009", sig.styleLine(null))
    }
}
