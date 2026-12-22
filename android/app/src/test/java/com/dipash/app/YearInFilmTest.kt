package com.dipash.app

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.home.HomeLayout
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryEntry
import com.dipash.app.core.data.moments.Moment
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeUiState
import com.dipash.app.feature.memories.DesignedPanel
import com.dipash.app.feature.memories.FactPerson
import com.dipash.app.feature.memories.YearCalc
import com.dipash.app.feature.memories.YearFacts
import com.dipash.app.feature.memories.YearFactsStore
import com.dipash.app.feature.memories.YearInFilmPage
import com.dipash.app.feature.memories.YearOffer
import com.dipash.app.feature.memories.YearReview
import com.dipash.app.feature.tv.TvCardAction
import com.dipash.app.feature.tv.YEAR_ROW
import com.dipash.app.feature.tv.tvRows
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class YearInFilmTest {
    @get:Rule val compose = createComposeRule()

    private val kolkata = ZoneId.of("Asia/Kolkata")
    private fun at(y: Int, m: Int, d: Int, h: Int = 21, min: Int = 0, zone: ZoneId = kolkata) =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    private fun film(id: String, name: String, at: Long, minutes: Int = 120, finished: Boolean = true, origin: String = "Torrentio") =
        PlaybackEntry(id, "https://x/$id", name, origin, 0, minutes * 60_000L, finished, at)

    private fun ep(id: String, s: Int, e: Int, at: Long) = PlaybackEntry("$id:$s:$e", "", "Show $id · S$s E$e · Ep", "Torrentio", 0, 45 * 60_000L, true, at)

    private fun review(year: Int, entries: List<PlaybackEntry>, facts: Map<String, YearFacts> = emptyMap(), tmdb: Boolean = false,
                       library: List<LibraryEntry> = emptyList(), moments: List<Moment> = emptyList(), zone: ZoneId = kolkata): YearReview =
        YearCalc.review(year, zone, YearCalc.finished(entries), library, moments, facts, entries.minOfOrNull { it.updatedAt }, tmdb)

    // ---------- the numbers ----------

    @Test fun noTitlesIsAQuietYearWithNoChapters() {
        val r = review(2026, emptyList())
        assertTrue(r.empty); assertEquals(0, r.films); assertEquals(0, r.hours)
        assertFalse(r.showBookends); assertFalse(r.showMonths); assertFalse(r.showGenres); assertFalse(r.showPeople)
        assertNull(r.historySince)
    }

    @Test fun oneTwoAndFiveTitles() {
        val one = review(2026, listOf(film("tt0000001", "Alpha", at(2026, 3, 2))))
        assertEquals(1, one.films); assertEquals(2, one.hours); assertTrue(one.small); assertFalse(one.showBookends); assertNull(one.busiest)
        val two = review(2026, listOf(film("tt0000001", "Alpha", at(2026, 3, 2)), film("tt0000002", "Beta", at(2026, 5, 2))))
        assertEquals(2, two.films); assertFalse(two.showBookends)
        val five = review(2026, (1..5).map { film("tt000000$it", "F$it", at(2026, it, 10)) })
        assertEquals(5, five.films); assertTrue(five.small)
        assertFalse("a short list already shows every title: no bookends to repeat them", five.showBookends)
        assertEquals("F1", five.first!!.name); assertEquals("F5", five.last!!.name)
        assertTrue(review(2026, (1..6).map { film("tt000000$it", "F$it", at(2026, it, 10)) }).showBookends)
        assertFalse("5 films over 5 months has no busiest month", five.showMonths)
    }

    @Test fun aYearOfEpisodesOnly() {
        val r = review(2026, (1..8).map { ep("tt0000009", 1, it, at(2026, 2, it)) } + ep("tt0000010", 2, 1, at(2026, 6, 1)))
        assertEquals(0, r.films); assertEquals(9, r.episodes); assertEquals(2, r.shows)
        assertEquals(7, r.hours) // 9 × 45 min = 6¾ hours, rounded
        assertNull("no films: no long haul", r.longest)
        assertTrue(r.all.all { it.type == TitleType.Series }); assertEquals(2, r.all.size)
        assertEquals(1, r.busiest) // February
    }

    @Test fun halfWatchedMarkedAndUndatedTitlesAreLeftOut() {
        val r = review(2026, listOf(
            film("tt0000001", "Finished", at(2026, 4, 1)),
            film("tt0000002", "Half", at(2026, 4, 2), finished = false),
            film("tt0000003", "Marked by hand or from Trakt", at(2026, 4, 3), origin = YearCalc.MARKED),
            film("tt0000004", "No date", 0),
            film("/storage/file.mkv", "A file", at(2026, 4, 4)),
        ))
        assertEquals(listOf("Finished"), r.all.map { it.name })
    }

    @Test fun aRewatchCountsOnceAndKeepsItsLastDate() {
        // One row per title in history: watching it again moves it, never doubles it.
        val r = review(2026, listOf(film("tt0000001", "Again", at(2026, 9, 1))))
        assertEquals(1, r.films); assertEquals(1, r.all.size); assertEquals(8, r.months.indexOfFirst { it > 0 })
    }

    @Test fun yearEdgesFollowTheLocalTimeZone() {
        // 31 Dec 23:30 and 1 Jan 00:30 in Kolkata: both are still 31 Dec in UTC (18:00 and 19:00).
        val lateNye = at(2025, 12, 31, 23, 30)
        val earlyNy = at(2026, 1, 1, 0, 30)
        val entries = listOf(film("tt0000001", "Last of 2025", lateNye), film("tt0000002", "First of 2026", earlyNy))
        assertEquals(listOf("Last of 2025"), review(2025, entries).all.map { it.name })
        assertEquals(listOf("First of 2026"), review(2026, entries).all.map { it.name })
        // The same moments counted in UTC fall elsewhere: the zone is the device's, not the server's.
        assertEquals(listOf("Last of 2025", "First of 2026"), review(2025, entries, zone = ZoneId.of("UTC")).all.map { it.name })
        assertEquals(11, review(2025, entries).months.indexOfFirst { it > 0 })
    }

    @Test fun historyThatStartsMidYearSaysSo() {
        val r = review(2026, listOf(film("tt0000001", "A", at(2026, 3, 14))))
        assertEquals("14 March 2026", r.historySince)
        assertNull(review(2026, listOf(film("tt0000001", "A", at(2026, 1, 1, 9)))).historySince)
        assertNull("older history covers the whole year", review(2026, listOf(film("tt0000001", "A", at(2025, 6, 1)), film("tt0000002", "B", at(2026, 6, 1)))).historySince)
    }

    @Test fun withoutFactsThereAreNoGenresAndWithoutAKeyNoPeople() {
        val films = (1..6).map { film("tt000000$it", "F$it", at(2026, 2 + it % 3, 3)) }
        val noFacts = review(2026, films)
        assertFalse(noFacts.hasDetails); assertFalse(noFacts.showGenres); assertTrue(noFacts.peopleNeedKey)
        val dir = FactPerson(7, "Same Director", null)
        val facts = films.associate { it.key to YearFacts(genres = listOf("Drama"), directors = listOf(dir), withPeople = true) }
        val noKey = review(2026, films, facts, tmdb = false)
        assertTrue(noKey.hasDetails); assertTrue(noKey.showGenres); assertEquals("Drama" to 6, noKey.genres.first())
        assertFalse("people need a TMDB key", noKey.showPeople)
        val withKey = review(2026, films, facts, tmdb = true)
        assertTrue(withKey.showPeople); assertEquals(6, withKey.people.first().count); assertEquals(7, withKey.people.first().tmdbId)
    }

    @Test fun favouritesAndMomentsBelongToTheirYear() {
        val films = listOf(film("tt0000001", "Kept", at(2026, 2, 1)), film("tt0000002", "Other", at(2026, 3, 1)))
        val lib = listOf(LibraryEntry("tt0000001", "movie", "Kept", null, null, "1999", null, false, true, at(2026, 2, 2)))
        val moments = listOf(
            Moment(key = "tt0000001", title = "Kept", uri = "", origin = "x", positionMs = 2_493_000, createdAt = at(2026, 2, 1), line = "Here's looking at you."),
            Moment(key = "tt0000002", title = "Other", uri = "", origin = "x", positionMs = 1_000, createdAt = at(2025, 12, 1)),
        )
        val r = review(2026, films, library = lib, moments = moments)
        assertEquals(listOf("Kept"), r.favourites.map { it.name })
        assertEquals(listOf("41:33"), r.moments.map { it.time })
        assertEquals("Here's looking at you.", r.moments.single().words)
        assertEquals("1999", r.all.first { it.id == "tt0000001" }.year)
    }

    @Test fun yearsListsOnlyYearsWithHistory() {
        val f = YearCalc.finished(listOf(film("tt0000001", "A", at(2024, 5, 1)), film("tt0000002", "B", at(2026, 5, 1))))
        assertEquals(listOf(2026, 2024), YearCalc.years(f, kolkata))
    }

    // ---------- Home card ----------

    @Test fun homeOffersTheCardInDecemberAndJanuaryOnly() {
        assertEquals(2026, YearOffer.offered(LocalDate.of(2026, 12, 1)))
        assertEquals(2026, YearOffer.offered(LocalDate.of(2026, 12, 31)))
        assertEquals("January shows the year just ended", 2026, YearOffer.offered(LocalDate.of(2027, 1, 1)))
        assertEquals(2026, YearOffer.offered(LocalDate.of(2027, 1, 31)))
        assertNull(YearOffer.offered(LocalDate.of(2027, 2, 1)))
        assertNull(YearOffer.offered(LocalDate.of(2026, 11, 30)))
        assertEquals(2026, YearOffer.latest(LocalDate.of(2027, 1, 5))); assertEquals(2027, YearOffer.latest(LocalDate.of(2027, 6, 5)))
    }

    @Test fun homeCardNeedsHistoryAndStaysDismissedForThatYear() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
        val playback = PlaybackRepository(db.playback(), db.finishes())
        val prefs = ctx.getSharedPreferences("year_test", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        var today = LocalDate.of(2026, 12, 20)
        val offer = YearOffer(prefs, playback, { today }, { kolkata })
        assertNull("no history, no card", offer.compute())
        db.finishes().insert(com.dipash.app.core.data.playback.Finish("tt0000001", at(2026, 6, 1), "A", 120))
        assertEquals(2026, offer.compute())
        today = LocalDate.of(2027, 1, 10)
        assertEquals("January: the year just ended", 2026, offer.compute())
        offer.dismiss(2026)
        assertNull(offer.compute())
        assertNull("still dismissed after a restart", YearOffer(prefs, playback, { today }, { kolkata }).compute())
        today = LocalDate.of(2027, 12, 5)
        db.finishes().insert(com.dipash.app.core.data.playback.Finish("tt0000002", at(2027, 3, 1), "B", 120))
        assertEquals("a new year asks again", 2027, offer.compute())
        db.close(); Unit
    }

    @Test fun theYearRowFitsOrganiseHomeRowsAndTheTvRow() {
        assertTrue(HomeLayout.builtIn(false).any { it.id == HomeLayout.YEAR })
        assertTrue(HomeLayout.builtIn(true).any { it.id == HomeLayout.YEAR })
        val rows = tvRows(HomeUiState(yearCard = 2026))
        val year = rows.single { it.key == YEAR_ROW }
        assertEquals(listOf(TvCardAction.Year(2026, true), TvCardAction.Year(2026, false)), year.items.map { it.action })
        assertTrue(tvRows(HomeUiState()).none { it.key == YEAR_ROW })
    }

    // ---------- facts cache ----------

    @Test fun factsAreLookedUpOnceAndOfflineKeepsWhatItHas() = runBlocking {
        val file = File.createTempFile("year", ".json").also { it.delete() }
        var calls = 0
        var online = true
        val details: suspend (TitleType, String) -> YearFacts? = { _, id -> calls++; if (!online) throw IOException("offline"); YearFacts(name = id, genres = listOf("Drama"), runtimeMin = 100) }
        val store = YearFactsStore(file, details)
        val got = store.fill(listOf(TitleType.Movie to "tt0000001"), withPeople = false)
        assertEquals(listOf("Drama"), got["tt0000001"]!!.genres)
        store.fill(listOf(TitleType.Movie to "tt0000001"), withPeople = false)
        assertEquals("kept, not asked again", 1, calls)
        online = false
        val again = YearFactsStore(file, details)
        val off = again.fill(listOf(TitleType.Movie to "tt0000001", TitleType.Movie to "tt0000002"), withPeople = false)
        assertEquals(100, off["tt0000001"]!!.runtimeMin); assertNull(off["tt0000002"])
        file.delete(); Unit
    }

    // ---------- the page ----------

    private val plainArt: com.dipash.app.feature.memories.YearArt = { _, name, m -> DesignedPanel(name, m) }

    @Test fun pageOpensWithLargeTextAndTitlesAreTappable() {
        val films = (1..12).map { film("tt00000${10 + it}", "Film $it", at(2026, 1 + it % 12, 5)) }
        val r = review(2026, films)
        var opened: String? = null
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                DipashTheme { Box(Modifier.fillMaxSize()) { YearInFilmPage(r, { opened = it.name }, {}, art = plainArt, years = listOf(2026, 2025)) } }
            }
        }
        compose.onNodeWithTag("yearPage").performScrollToNode(hasText("Your history stays on this device. Only the titles are looked up, for genres and people."))
        compose.onNodeWithTag("yearPage").performScrollToNode(hasTestTag("year:2025"))
        // The year opened with Film 12 (January): its poster in Bookends opens it.
        compose.onNodeWithTag("yearPage").performScrollToNode(hasText("Film 12"))
        compose.onNodeWithText("Film 12").performClick()
        assertEquals("Film 12", opened)
    }

    @Test fun whileLookingUpThePageSaysSo() {
        val r = review(2026, (1..6).map { film("tt000000$it", "F$it", at(2026, it, 10)) })
        compose.setContent { DipashTheme { YearInFilmPage(r, {}, {}, art = plainArt, lookingUp = true) } }
        compose.onNodeWithTag("yearPage").performScrollToNode(hasText("Looking up genres…"))
        compose.onNodeWithText("Genres appear", substring = true).assertDoesNotExist()
    }

    @Test fun factsAlreadyLookedUpAreKeptWhenThePageIsLeftPartWay() = runBlocking {
        val file = File.createTempFile("year", ".json").also { it.delete() }
        val ids = (1..20).map { TitleType.Movie to "tt00001%02d".format(it) }
        var done = 0
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val store = YearFactsStore(file, { _, id -> if (++done > 12) { gate.complete(Unit); kotlinx.coroutines.awaitCancellation() }; YearFacts(name = id, genres = listOf("Drama")) })
        val job = launch(kotlinx.coroutines.Dispatchers.Default) { store.fill(ids, withPeople = false) }
        gate.await(); job.cancelAndJoin()
        val kept = YearFactsStore(file, { _, _ -> null }).cached()
        assertTrue("the first group of 8 was saved (${kept.size})", kept.size >= 8)
        file.delete(); Unit
    }

    @Test fun emptyYearSaysSoHonestly() {
        compose.setContent { DipashTheme { YearInFilmPage(review(2026, emptyList()), {}, {}, art = plainArt) } }
        compose.onNodeWithTag("yearPage").performScrollToNode(hasText("Nothing finished on this device in 2026 yet"))
        compose.onNodeWithText("Nothing finished on this device in 2026 yet").assertExists()
    }

    @Test fun onTvTheRemoteReachesTheEndOfALongPage() {
        val films = (1..40).map { film("tt0001${100 + it}", "Film $it", at(2026, 1 + it % 12, 5)) }
        val r = review(2026, films, films.associate { it.key to YearFacts(genres = listOf("Drama", "Comedy").take(1 + it.key.last().code % 2)) })
        compose.setContent {
            DipashTheme(tv = true) { CompositionLocalProvider(LocalTv provides true) {
                YearInFilmPage(r, {}, {}, tv = true, art = plainArt, years = listOf(2026, 2024))
            } }
        }
        // Down from the top, one press at a time, until the last block (the colophon) has focus: never stuck, never skipped.
        compose.onNodeWithTag("yearPage").performKeyInput { pressKey(Key.Tab) }
        var reached = false
        repeat(40) {
            if (!reached) {
                compose.onNodeWithTag("yearPage").performKeyInput { pressKey(Key.DirectionDown) }
                compose.waitForIdle()
                reached = runCatching { compose.onNodeWithTag("year:2024").assertIsFocused() }.isSuccess
            }
        }
        assertTrue("the remote reached Earlier years at the end of the page", reached)
    }

    // ---------- cover scrim ----------

    @Test fun theScrimIsLightOverADarkPictureAndStrongOverABrightOne() {
        val page = androidx.compose.ui.graphics.Color(0xFF0B0B10); val gold = androidx.compose.ui.graphics.Color(0xFFE6C27A); val white = androidx.compose.ui.graphics.Color(0xFFF5F1EA)
        val dark = com.dipash.app.feature.memories.CoverScrim.alpha(com.dipash.app.feature.memories.CoverTone(0.03f, 0.08f), page, gold, white)
        val bright = com.dipash.app.feature.memories.CoverScrim.alpha(com.dipash.app.feature.memories.CoverTone(0.7f, 0.98f), page, gold, white)
        assertTrue("dark picture: light scrim ($dark)", dark <= 0.45f)
        assertTrue("bright or busy picture: strong scrim ($bright)", bright >= 0.85f)
        assertEquals("unknown picture: the strong scrim", 0.92f, com.dipash.app.feature.memories.CoverScrim.alpha(null, page, gold, white), 0.001f)
        // Whatever it picks, the kicker keeps 4.5:1 over the brightest tenth of the picture.
        listOf(0.05f, 0.3f, 0.6f, 1f).forEach { b ->
            val a = com.dipash.app.feature.memories.CoverScrim.alpha(com.dipash.app.feature.memories.CoverTone(b / 2, b), page, gold, white)
            val behind = b * (1 - a) + page.luminance() * a
            assertTrue("kicker over $b", com.dipash.app.feature.memories.CoverScrim.contrast(gold.luminance(), behind) >= 4.5f)
        }
        // A light page (Lumière, Paper): the scrim lightens a dark picture instead.
        val paper = androidx.compose.ui.graphics.Color(0xFFF3EEE4); val ink = androidx.compose.ui.graphics.Color(0xFF1C1A17); val brass = androidx.compose.ui.graphics.Color(0xFF7A5A1E)
        val a = com.dipash.app.feature.memories.CoverScrim.alpha(com.dipash.app.feature.memories.CoverTone(0.02f, 0.05f), paper, brass, ink)
        assertTrue(com.dipash.app.feature.memories.CoverScrim.contrast(brass.luminance(), 0.05f * (1 - a) + paper.luminance() * a) >= 4.5f)
    }

    // ---------- the record of finishes ----------

    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private fun memDb() = androidx.room.Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
    private suspend fun yearOf(repo: PlaybackRepository, year: Int) =
        YearCalc.review(year, kolkata, YearCalc.fromFinishes(repo.finishes()), emptyList(), emptyList(), emptyMap(), null, false).all.map { it.name }

    @Test fun aRewatchNeverErasesOrMovesAPastYear() = runBlocking {
        val db = memDb()
        var now = at(2026, 12, 20)
        val repo = PlaybackRepository(db.playback(), db.finishes()) { now }
        repo.save("tt0000001", "https://x", "Kept", "Torrentio", 7_000_000, 7_200_000, ended = true)
        // Started again in January, not finished: history says unfinished, but December still counts it.
        now = at(2027, 1, 5)
        repo.save("tt0000001", "https://x", "Kept", "Torrentio", 600_000, 7_200_000, ended = false)
        assertFalse(db.playback().get("tt0000001")!!.finished)
        assertEquals(listOf("Kept"), yearOf(repo, 2026)); assertEquals(emptyList<String>(), yearOf(repo, 2027))
        // Finished again in January: in both years, once each.
        now = at(2027, 1, 9)
        repo.save("tt0000001", "https://x", "Kept", "Torrentio", 7_200_000, 7_200_000, ended = true)
        assertEquals(listOf("Kept"), yearOf(repo, 2026)); assertEquals(listOf("Kept"), yearOf(repo, 2027))
        // Played to the end twice in one year: still once.
        now = at(2027, 3, 1)
        repo.save("tt0000001", "https://x", "Kept", "Torrentio", 100_000, 7_200_000, ended = false)
        now = at(2027, 3, 2)
        repo.save("tt0000001", "https://x", "Kept", "Torrentio", 7_200_000, 7_200_000, ended = true)
        assertEquals(1, YearCalc.review(2027, kolkata, YearCalc.fromFinishes(repo.finishes()), emptyList(), emptyList(), emptyMap(), null, false).films)
        // Progress saved again after the end (credits rolling) adds nothing.
        repo.save("tt0000001", "https://x", "Kept", "Torrentio", 7_200_000, 7_200_000, ended = true)
        assertEquals(3, repo.finishes().size)
        db.close(); Unit
    }

    @Test fun markingWatchedByHandNeverCountsOrMovesAFinish() = runBlocking {
        val db = memDb()
        var now = at(2026, 5, 1)
        val repo = PlaybackRepository(db.playback(), db.finishes()) { now }
        // Half-watched, then marked watched (by hand or a Trakt import): not a finish.
        repo.save("tt0000002", "https://x", "Half", "Torrentio", 1_000_000, 7_200_000, ended = false)
        repo.setWatched("tt0000002", "Half", true)
        repo.setWatched("tt0000003", "Never played", true)
        assertEquals(emptyList<String>(), yearOf(repo, 2026))
        // A film finished in May, marked watched again in a later year: still May's.
        repo.save("tt0000004", "https://x", "May film", "Torrentio", 7_200_000, 7_200_000, ended = true)
        now = at(2027, 2, 1)
        repo.setWatched("tt0000004", "May film", true)
        assertEquals(listOf("May film"), yearOf(repo, 2026)); assertEquals(emptyList<String>(), yearOf(repo, 2027))
        db.close(); Unit
    }

    @Test fun removingAndClearingHistoryForgetsFinishes() = runBlocking {
        val db = memDb()
        val repo = PlaybackRepository(db.playback(), db.finishes()) { at(2026, 4, 1) }
        repo.save("tt0000005", "https://x", "Gone", "Torrentio", 7_200_000, 7_200_000, ended = true)
        repo.save("tt0000006", "https://x", "Stays", "Torrentio", 7_200_000, 7_200_000, ended = true)
        repo.remove("tt0000005")
        assertEquals(listOf("Stays"), yearOf(repo, 2026))
        repo.clear()
        assertTrue(repo.finishes().isEmpty())
        db.close(); Unit
    }

    @Test fun finishesTravelInABackupAndRestoringTwiceAddsNothing() = runBlocking {
        val a = memDb()
        var now = at(2026, 3, 1)
        val repoA = PlaybackRepository(a.playback(), a.finishes()) { now }
        repoA.save("tt0000007", "https://secret/link", "Twice", "Torrentio", 7_200_000, 7_200_000, ended = true)
        now = at(2027, 1, 2)
        repoA.save("tt0000007", "https://secret/link", "Twice", "Torrentio", 100_000, 7_200_000, ended = false)
        repoA.save("/storage/home.mkv", "file:///storage/home.mkv", "Home video", "Local file", 60_000, 60_000, ended = true)
        val text = com.dipash.app.core.data.sync.Backup(com.dipash.app.core.data.library.LibraryRepository(a.library()), repoA, null, null, null).export(includeAddresses = false)
        assertFalse(text.contains("secret")); assertFalse(text.contains("home.mkv"))
        val b = memDb()
        val repoB = PlaybackRepository(b.playback(), b.finishes())
        val backupB = com.dipash.app.core.data.sync.Backup(com.dipash.app.core.data.library.LibraryRepository(b.library()), repoB, null, null, null)
        backupB.restore(text); backupB.restore(text)
        assertEquals(1, repoB.finishes().size)
        assertEquals("the 2026 finish survives though history says unfinished", listOf("Twice"), yearOf(repoB, 2026))
        a.close(); b.close(); Unit
    }

    @Test fun anOlderBackupWithoutFinishesStandsInFromHistory() = runBlocking {
        val b = memDb()
        val repo = PlaybackRepository(b.playback(), b.finishes())
        val old = """{"app":"Dipash","format":1,"library":[],"history":[
            {"key":"tt0000008","title":"Played","positionMs":0,"durationMs":7200000,"finished":true,"updatedAt":${at(2025, 8, 1)}},
            {"key":"tt0000009","title":"Marked","positionMs":0,"durationMs":0,"finished":true,"updatedAt":${at(2025, 8, 2)}},
            {"key":"tt0000010","title":"Half","positionMs":100,"durationMs":7200000,"finished":false,"updatedAt":${at(2025, 8, 3)}}]}"""
        com.dipash.app.core.data.sync.Backup(com.dipash.app.core.data.library.LibraryRepository(b.library()), repo, null, null, null).restore(old)
        assertEquals(listOf("Played"), yearOf(repo, 2025))
        b.close(); Unit
    }

    @Test fun updatingTheAppKeepsAllHistoryAndSeedsFinishes() = runBlocking {
        val name = "migrate_test.db"
        ctx.deleteDatabase(name)
        // A database as the current version (3) leaves it.
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(ctx.getDatabasePath(name).also { it.parentFile?.mkdirs() }, null).use { db ->
            db.execSQL("CREATE TABLE IF NOT EXISTS `library` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, `name` TEXT NOT NULL, `poster` TEXT, `background` TEXT, `year` TEXT, `rating` REAL, `watchlist` INTEGER NOT NULL, `favourite` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            db.execSQL("CREATE TABLE IF NOT EXISTS `playback` (`key` TEXT NOT NULL, `uri` TEXT NOT NULL, `title` TEXT NOT NULL, `origin` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `finished` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))")
            db.execSQL("CREATE TABLE IF NOT EXISTS `addons` (`manifestUrl` TEXT NOT NULL, `manifestJson` TEXT NOT NULL, `position` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, `installedAt` INTEGER NOT NULL, PRIMARY KEY(`manifestUrl`))")
            db.execSQL("INSERT INTO library VALUES ('tt0000011','movie','Saved',NULL,NULL,'2001',NULL,1,0,5)")
            db.execSQL("INSERT INTO addons VALUES ('https://addon/manifest.json','{}',0,1,5)")
            db.execSQL("INSERT INTO playback VALUES ('tt0000012','https://x','Played','Torrentio',0,7200000,1,${at(2026, 2, 1)})")
            db.execSQL("INSERT INTO playback VALUES ('tt0000013','','Marked','Marked watched',0,0,1,${at(2026, 2, 2)})")
            db.execSQL("INSERT INTO playback VALUES ('tt0000014','https://x','Half','Torrentio',99,7200000,0,${at(2026, 2, 3)})")
            db.execSQL("INSERT INTO playback VALUES ('tt0000015:1:2','https://x','Show · S1 E2 · Ep','Torrentio',0,2700000,1,${at(2026, 2, 4)})")
            db.version = 3
        }
        val room = androidx.room.Room.databaseBuilder(ctx, DipashDatabase::class.java, name).addMigrations(DipashDatabase.ADD_FINISHES).allowMainThreadQueries().build()
        assertEquals(4, room.playback().portable().size)
        assertEquals(1, room.library().all().size)
        assertEquals(listOf("tt0000012", "tt0000015:1:2"), room.finishes().all().map { it.key }.sorted())
        assertEquals(120, room.finishes().all().first { it.key == "tt0000012" }.minutes)
        room.close(); ctx.deleteDatabase(name); Unit
    }
}
