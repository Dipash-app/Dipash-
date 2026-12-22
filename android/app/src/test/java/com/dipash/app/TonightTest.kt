package com.dipash.app

import android.content.Context
import android.os.Looper
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.home.HomeLayout
import com.dipash.app.core.data.home.Tonight
import com.dipash.app.core.data.home.TonightCandidate
import com.dipash.app.core.data.home.TonightFilm
import com.dipash.app.core.data.home.TonightSaved
import com.dipash.app.core.data.home.TonightStore
import com.dipash.app.core.data.home.TonightWhy
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.metadata.Feed
import com.dipash.app.core.data.metadata.MetadataProvider
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeContent
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeUiState
import com.dipash.app.feature.home.HomeViewModel
import com.dipash.app.feature.home.OrganiseRowsContent
import com.dipash.app.feature.home.shownKeys
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate
import java.time.LocalDateTime

/** Discovery (b): One film tonight, in Tonight's pick's place. */
@RunWith(AndroidJUnit4::class)
class TonightTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
    private val jobs = mutableListOf<kotlinx.coroutines.Job>()
    @After fun tearDown() { jobs.forEach { it.cancel() }; db.close() }

    private fun film(n: Int, type: TitleType = TitleType.Movie) =
        Title("tt${1000 + n}", type, "Film $n", poster = "https://img/p$n.jpg", background = "https://img/b$n.jpg", year = "${1990 + n % 30}",
            overview = "SECRET PLOT $n")
    private val evening = Tonight.evening(LocalDateTime.of(2026, 12, 22, 20, 0))
    private val ok: (TonightCandidate) -> Boolean = { true }

    // ---------- 2) and 3): what can be tonight's ----------

    @Test fun filmsOnlyFromTheListsWithATrueReasonAndNothingWatched() {
        val series = film(1, TitleType.Series)
        val watched = film(2)
        val c = Tonight.candidates(watchlist = listOf(series, watched, film(3)), favourites = listOf(film(3), film(4)), finished = setOf(watched.id), topRated = listOf(film(9)))
        assertEquals(listOf(film(3).id to TonightWhy.Watchlist, film(4).id to TonightWhy.Favourite), c.map { it.title.id to it.why })
        assertEquals("On your watchlist, and not watched yet.", TonightWhy.Watchlist.line)
        // No guessed links: no reason names a director, a date or anything else the app doesn't hold.
        TonightWhy.entries.forEach { w -> assertFalse(w.line, Regex("director|since|added|same", RegexOption.IGNORE_CASE).containsMatchIn(w.line)) }
    }

    // ---------- 7): a new user ----------

    @Test fun withNothingInTheListsItFallsBackOnTopRatedFilmsHonestly() {
        val c = Tonight.candidates(emptyList(), emptyList(), setOf(film(8).id), listOf(film(7), film(8), film(9, TitleType.Series)))
        assertEquals(listOf(film(7).id), c.map { it.title.id })
        assertEquals("Highly rated on IMDb, and not watched yet.", c.single().why.line)
        // Nothing at all (offline first run): no film, so no card.
        assertNull(Tonight.choose(null, Tonight.candidates(emptyList(), emptyList(), emptySet(), emptyList()), evening, ok))
    }

    // ---------- 4): the same all evening; Another ----------

    @Test fun theChoiceIsFixedForTheEveningAndAnotherGivesAFewOthers() {
        val cands = (1..10).map { TonightCandidate(film(it), TonightWhy.Watchlist) }
        val first = Tonight.choose(null, cands, evening, ok)!!
        assertEquals(Tonight.ANOTHER, first.next.size)
        assertEquals("the same again", first, Tonight.choose(first, cands.shuffled(), evening, ok))
        // Until five in the morning it's still the same evening.
        assertEquals(evening, Tonight.evening(LocalDateTime.of(2026, 12, 23, 4, 59)))
        assertNotEquals(evening, Tonight.evening(LocalDateTime.of(2026, 12, 23, 5, 0)))
        var s: TonightSaved = first
        val seen = mutableListOf(s.current.title.id)
        repeat(Tonight.ANOTHER) { i ->
            assertEquals(Tonight.ANOTHER - i, Tonight.film(s).anotherLeft)
            s = Tonight.another(s)!!
            seen += s.current.title.id
        }
        assertEquals(0, Tonight.film(s).anotherLeft)
        assertNull("none left", Tonight.another(s))
        assertEquals(seen.size, seen.toSet().size)
    }

    @Test fun aFilmWatchedOrTakenOffItsListGivesWayAndTheCountStaysTrue() {
        val cands = (1..10).map { TonightCandidate(film(it), TonightWhy.Watchlist) }
        val s = Tonight.choose(null, cands, evening, ok)!!
        val gone = s.current.title.id
        val after = Tonight.choose(s, cands, evening, { Tonight.stillTrue(it, cands.map { c -> c.title.id }.toSet(), emptySet(), setOf(gone)) })!!
        assertEquals(s.next.first().title.id, after.current.title.id)
        assertEquals(s.next.size - 1, Tonight.film(after).anotherLeft)
    }

    @Test fun theStoreKeepsItThroughARestart() {
        val store = TonightStore(tmp.root.resolve("tonight.json"))
        val s = TonightSaved(evening, TonightCandidate(film(1), TonightWhy.Watchlist), listOf(TonightCandidate(film(2), TonightWhy.TopRated)))
        store.write(s)
        val back = TonightStore(tmp.root.resolve("tonight.json")).read()!!
        assertEquals(evening, back.evening)
        assertEquals(film(1).id, back.current.title.id)
        assertEquals(TonightWhy.TopRated, back.next.single().why)
        // The plot isn't kept (nothing to hide in Safe Story Mode).
        assertFalse(tmp.root.resolve("tonight.json").readText().contains("SECRET"))
    }

    // ---------- the view model: lists on this device, no network, a restart ----------

    /** Metadata that never answers: Home's rows never arrive. */
    private class NoNetwork : MetadataProvider {
        override val name = "Fake"
        override val genres = emptyList<String>()
        val never = CompletableDeferred<List<Title>>()
        override suspend fun feed(feed: Feed, skip: Int): List<Title> = never.await()
        override suspend fun search(type: TitleType, query: String) = emptyList<Title>()
        override suspend fun details(type: TitleType, id: String): TitleDetails = throw java.io.IOException("not here")
    }

    private fun waitUntil(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 8_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (cond()) return
            if (System.currentTimeMillis() > end) fail("Timed out waiting for: $what")
            Thread.sleep(5)
        }
    }

    private fun vm(store: TonightStore, now: LocalDateTime = LocalDateTime.of(2026, 12, 22, 20, 0), clock: (() -> LocalDateTime)? = null,
                   meta: MetadataProvider = NoNetwork()): HomeViewModel {
        val vm = HomeViewModel(meta, LibraryRepository(db.library()), PlaybackRepository(db.playback(), db.finishes()), null, null, null,
            today = { LocalDate.of(2026, 12, 22) }, tonightStore = store, clock = clock ?: { now })
        jobs += CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        return vm
    }

    @Test fun itComesFromTheListsWithoutWaitingForHomeAndSkipsWatchedFilms() = runBlocking {
        val lib = LibraryRepository(db.library())
        val play = PlaybackRepository(db.playback(), db.finishes())
        (1..6).forEach { lib.toggleWatchlist(film(it)) }
        lib.toggleWatchlist(film(20, TitleType.Series))
        // Watched three ways: played to the end, marked by hand (as Trakt imports are too).
        play.save(film(1).id, "u", "Film 1", "Link", 9_900, 10_000, true)
        play.setWatched(film(2).id, "Film 2", true)
        play.setWatched(film(3).id, "Film 3", true)
        val vm = vm(TonightStore(tmp.root.resolve("t.json")))
        waitUntil("tonight") { vm.state.value.tonight != null }
        assertTrue("Home is still loading its rows: it didn't wait", vm.state.value.feeds.loading)
        val t = vm.state.value.tonight!!
        assertTrue(t.title.id in setOf(film(4).id, film(5).id, film(6).id))
        assertEquals(TitleType.Movie, t.title.type)
        assertEquals("On your watchlist, and not watched yet.", t.reason)
        assertEquals("two others left", 2, t.anotherLeft)
    }

    @Test fun theSameFilmAfterARestartAndAnotherCountsDown() = runBlocking {
        val lib = LibraryRepository(db.library())
        (1..8).forEach { lib.toggleWatchlist(film(it)) }
        val file = tmp.root.resolve("t.json")
        val first = vm(TonightStore(file))
        waitUntil("tonight") { first.state.value.tonight != null }
        val picked = first.state.value.tonight!!
        assertEquals(Tonight.ANOTHER, picked.anotherLeft)
        // A restart later that evening: the same film.
        val again = vm(TonightStore(file), LocalDateTime.of(2026, 12, 23, 1, 30))
        waitUntil("tonight again") { again.state.value.tonight != null }
        assertEquals(picked.title.id, again.state.value.tonight!!.title.id)
        again.anotherTonight()
        waitUntil("another") { again.state.value.tonight?.title?.id != picked.title.id }
        assertEquals(Tonight.ANOTHER - 1, again.state.value.tonight!!.anotherLeft)
        // ...and that one is kept too.
        val third = vm(TonightStore(file), LocalDateTime.of(2026, 12, 23, 2, 0))
        waitUntil("kept") { third.state.value.tonight != null }
        assertEquals(again.state.value.tonight!!.title.id, third.state.value.tonight!!.title.id)
    }

    @Test fun hiddenInOrganiseItIsGone() = runBlocking {
        LibraryRepository(db.library()).toggleWatchlist(film(1))
        val vm = HomeViewModel(NoNetwork(), LibraryRepository(db.library()), PlaybackRepository(db.playback()), null, null, null,
            layoutFlow = kotlinx.coroutines.flow.flowOf(HomeLayout().hide(HomeLayout.builtIn(false), HomeLayout.PICK, true)),
            tonightStore = TonightStore(null))
        jobs += CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        waitUntil("layout") { vm.state.value.layout.isHidden(HomeLayout.PICK) }
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertNull(vm.state.value.tonight)
    }

    // ---------- 1), 5), 8): on screen ----------

    private val tonight = TonightFilm(film(1), "On your watchlist, and not watched yet.", 2)
    private val base = HomeUiState(HomeFeeds(loading = false, trendingMovies = (30..40).map { film(it) }), tonight = tonight)

    private fun scrollTo(m: androidx.compose.ui.test.SemanticsMatcher) =
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).onFirst().performScrollToNode(m)

    @Test fun inTonightsPicksPlaceWithItsNameAndNoPlot() {
        // A user who renamed Tonight's pick keeps their name (the same row id).
        val renamed = HomeLayout().rename(HomeLayout.builtIn(false), HomeLayout.PICK, "Our film")
        var played = 0; var opened = 0
        compose.setContent { DipashTheme { HomeContent(base.copy(layout = renamed), PaddingValues(), { opened++ }, {}, {}, onWatch = { played++ }) } }
        scrollTo(hasTestTag("oneFilmTonight"))
        compose.onNodeWithText("Our film").assertExists()
        compose.onNodeWithText("On your watchlist, and not watched yet.").assertExists()
        compose.onNodeWithText("SECRET PLOT 1", substring = true).assertDoesNotExist()
        assertEquals("nothing plays by itself", 0, played)
        compose.onNodeWithTag("tonightPlay").performClick()
        assertEquals(1, played)
        compose.onNodeWithTag("tonightDetails").performClick()
        assertEquals(1, opened)
        compose.onNodeWithText("Another (2 left)").assertExists()
    }

    @Test fun noAnotherButtonWhenNoneIsLeftAndNoCardWithoutAFilm() {
        var st by mutableStateOf(base.copy(tonight = tonight.copy(anotherLeft = 0)))
        compose.setContent { DipashTheme { HomeContent(st, PaddingValues(), {}, {}, {}) } }
        scrollTo(hasTestTag("oneFilmTonight"))
        compose.onNodeWithTag("tonightAnother").assertDoesNotExist()
        st = st.copy(tonight = null)
        compose.waitForIdle()
        compose.onNodeWithTag("oneFilmTonight").assertDoesNotExist()
    }

    @Test fun inTheJournalToo() {
        var another = 0
        compose.setContent { DipashTheme(journal = true) { HomeContent(base, PaddingValues(), {}, {}, {}, onAnother = { another++ }) } }
        compose.onNodeWithTag("journalHome").performScrollToNode(hasTestTag("oneFilmTonight"))
        compose.onNodeWithText("ONE FILM TONIGHT").assertExists()
        compose.onNodeWithTag("tonightAnother").performClick()
        assertEquals(1, another)
    }

    @Test fun organiseNamesItAndTheTvHasIt() {
        assertEquals("One film tonight", HomeLayout.builtIn(false).first { it.id == HomeLayout.PICK }.defaultName)
        assertTrue(HomeLayout.builtIn(true).any { it.id == HomeLayout.PICK })
        compose.setContent { DipashTheme { OrganiseRowsContent(HomeLayout(), HomeLayout.builtIn(false), {}) } }
        compose.onNodeWithText("One film tonight").assertExists()
        compose.onNodeWithText("Tonight’s pick").assertDoesNotExist()
    }

    @Test fun readyMadeRowsLeaveItOut() {
        assertTrue(com.dipash.app.core.data.home.ReadyRows.sameKey(film(1)) in base.shownKeys())
    }

    // ---------- TV: the card patterns, and Another keeps the remote ----------

    private fun tvFocused(): String? = runCatching {
        compose.onAllNodes(isFocused()).fetchSemanticsNodes().last().config[SemanticsProperties.TestTag]
    }.getOrNull()

    @OptIn(ExperimentalTestApi::class)
    private fun tvAnother(journal: Boolean) {
        var st by mutableStateOf(base.copy(tonight = tonight.copy(anotherLeft = 1), layout = HomeLayout()))
        compose.setContent { DipashTheme(tv = true, journal = journal) { CompositionLocalProvider(LocalTv provides true) {
            com.dipash.app.feature.tv.TvHome(st, {}, {}, {}, onAnother = {
                st = st.copy(tonight = st.tonight!!.let { it.copy(title = film(it.title.year!!.takeLast(1).toInt() + 50), anotherLeft = it.anotherLeft - 1) })
            })
        } } }
        compose.waitForIdle()
        val list = if (journal) "tvJournalList" else "tvRows"
        compose.onNodeWithTag(list).performScrollToNode(hasTestTag("tvCard:pick:another"))
        compose.onNodeWithTag("tvCard:pick:another").requestFocus()
        compose.waitForIdle()
        assertEquals("tvCard:pick:another", tvFocused())
        compose.onNodeWithTag("tvCard:pick:another").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionCenter) }
        compose.waitForIdle()
        // None left: the Another card goes, and the remote moves to Play (never nowhere).
        compose.onNodeWithTag("tvCard:pick:another").assertDoesNotExist()
        assertEquals("tvCard:pick:play", tvFocused())
    }

    @OptIn(ExperimentalTestApi::class) @Test fun tvAnotherKeepsTheRemote() = tvAnother(journal = false)
    @OptIn(ExperimentalTestApi::class) @Test fun tvJournalAnotherKeepsTheRemote() = tvAnother(journal = true)

    @OptIn(ExperimentalTestApi::class)
    @Test fun tvPlayStartsOnlyOnOk() {
        var played: Title? = null
        compose.setContent { DipashTheme(tv = true) { CompositionLocalProvider(LocalTv provides true) {
            com.dipash.app.feature.tv.TvHome(base, {}, {}, {}, onWatch = { played = it })
        } } }
        compose.onNodeWithTag("tvRows").performScrollToNode(hasTestTag("tvCard:pick:play"))
        compose.waitForIdle()
        assertNull(played)
        compose.onNodeWithTag("tvCard:pick:play").requestFocus()
        compose.onNodeWithTag("tvCard:pick:play").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionCenter) }
        assertEquals(film(1).id, played?.id)
    }

    // ---------- review round 2 ----------

    private suspend fun watched(play: PlaybackRepository) = play.watchedFilms.first()

    @Test fun aFinishedFilmStartedAgainIsStillWatchedUntilMarkedNotWatched() = runBlocking {
        val play = PlaybackRepository(db.playback(), db.finishes())
        val id = film(1).id
        play.save(id, "u", "Film 1", "Link", 6_000_000, 6_000_000, true)
        // Started again for five minutes: history's row says not finished, but it was played to the end.
        play.save(id, "u", "Film 1", "Link", 300_000, 6_000_000, false)
        assertFalse(db.playback().get(id)!!.finished)
        assertTrue(id in watched(play))
        assertTrue(Tonight.candidates(listOf(film(1)), emptyList(), watched(play), emptyList()).isEmpty())
        // Marked not watched by hand: offered again.
        play.setWatched(id, "Film 1", false)
        assertFalse(id in watched(play))
        assertEquals(listOf(id), Tonight.candidates(listOf(film(1)), emptyList(), watched(play), emptyList()).map { it.title.id })
    }

    @Test fun tmdbFilmKeysCountButEpisodeKeysDont() = runBlocking {
        assertTrue(com.dipash.app.core.data.playback.filmKey("tt0133093"))
        assertTrue(com.dipash.app.core.data.playback.filmKey("tmdb:movie:603"))
        assertFalse(com.dipash.app.core.data.playback.filmKey("tt1234567:1:2"))
        assertFalse(com.dipash.app.core.data.playback.filmKey("tmdb:series:1399:1:2"))
        assertFalse(com.dipash.app.core.data.playback.filmKey("tmdb:series:1399"))
        val play = PlaybackRepository(db.playback(), db.finishes())
        play.setWatched("tmdb:movie:603", "The Matrix", true)
        play.setWatched("tt7654321:1:2", "A show · S1 E2", true)
        assertEquals(setOf("tmdb:movie:603"), watched(play))
        val matrix = Title("tmdb:movie:603", TitleType.Movie, "The Matrix")
        assertTrue(Tonight.candidates(listOf(matrix), emptyList(), watched(play), emptyList()).isEmpty())
    }

    @Test fun aHalfWatchedFilmIsntOfferedAsNotWatched() = runBlocking {
        val lib = LibraryRepository(db.library())
        lib.toggleWatchlist(film(1)); lib.toggleWatchlist(film(2))
        PlaybackRepository(db.playback(), db.finishes()).save(film(1).id, "u", "Film 1", "Link", 60_000, 6_000_000, false)
        val vm = vm(TonightStore(null))
        waitUntil("tonight") { vm.state.value.tonight != null }
        assertEquals(film(2).id, vm.state.value.tonight!!.title.id)
        assertEquals(0, vm.state.value.tonight!!.anotherLeft)
    }

    @Test fun anAppLeftOpenOvernightGetsTheNewEveningWhenHomeIsBack() = runBlocking {
        val lib = LibraryRepository(db.library())
        (1..8).forEach { lib.toggleWatchlist(film(it)) }
        var now = LocalDateTime.of(2026, 12, 22, 23, 0)
        val vm = vm(TonightStore(tmp.root.resolve("t.json")), clock = { now })
        waitUntil("tonight") { vm.state.value.tonight != null }
        vm.anotherTonight()
        waitUntil("another") { vm.state.value.tonight?.anotherLeft == Tonight.ANOTHER - 1 }
        // Still the same evening at 04:59; a new one once it's past 05:00 and Home comes back.
        now = LocalDateTime.of(2026, 12, 23, 4, 59)
        vm.recheckTonight()
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertEquals(Tonight.ANOTHER - 1, vm.state.value.tonight!!.anotherLeft)
        now = LocalDateTime.of(2026, 12, 23, 5, 1)
        vm.recheckTonight()
        waitUntil("a new evening") { vm.state.value.tonight?.anotherLeft == Tonight.ANOTHER }
    }

    @Test fun anotherSaysTrulyWhatItGives() {
        fun s(vararg w: TonightWhy) = TonightSaved(evening, TonightCandidate(film(1), w.first()), w.drop(1).mapIndexed { i, x -> TonightCandidate(film(2 + i), x) })
        assertEquals("Shows another highly rated film.", Tonight.film(s(TonightWhy.TopRated, TonightWhy.TopRated)).anotherLine)
        assertEquals("Shows another film from your lists.", Tonight.film(s(TonightWhy.Watchlist, TonightWhy.Favourite)).anotherLine)
    }

    /** Answers at once: Home's rows and banner arrive. Popular films are tt8001…tt8008. */
    private class Quick : MetadataProvider {
        override val name = "Fake"
        override val genres = emptyList<String>()
        override suspend fun feed(feed: Feed, skip: Int): List<Title> = when (feed) {
            is Feed.Popular -> if (feed.type == TitleType.Movie) (1..8).map { Title("tt${8000 + it}", TitleType.Movie, "Pop $it", background = "https://b/$it.jpg") }
                else (1..4).map { Title("tt${8100 + it}", TitleType.Series, "Show $it", background = "https://s/$it.jpg") }
            else -> emptyList()
        }
        override suspend fun search(type: TitleType, query: String) = emptyList<Title>()
        override suspend fun details(type: TitleType, id: String): TitleDetails = throw java.io.IOException("not here")
    }

    @Test fun theBannerAndTonightNeverShowTheSameFilm() = runBlocking {
        val lib = LibraryRepository(db.library())
        (1..8).forEach { lib.toggleWatchlist(Title("tt${8000 + it}", TitleType.Movie, "Pop $it", background = "https://b/$it.jpg")) }
        lib.toggleWatchlist(film(1))
        val vm = vm(TonightStore(null), meta = Quick())
        waitUntil("both") { vm.state.value.tonight != null && vm.state.value.feeds.featured.isNotEmpty() && !vm.state.value.feeds.loading }
        val t = vm.state.value.tonight!!.title.id
        assertFalse("tonight's film $t is also in the banner", vm.state.value.feeds.featured.any { it.id == t })
    }

    @org.robolectric.annotation.Config(qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun theButtonsFitOnANarrowPhoneWithLargeText() {
        compose.setContent {
            val d = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, 1.3f)) {
                DipashTheme { HomeContent(base, PaddingValues(), {}, {}, {}) }
            }
        }
        scrollTo(hasTestTag("tonightButtons"))
        val width = compose.onNodeWithTag("oneFilmTonight").fetchSemanticsNode().boundsInRoot.right
        listOf("tonightPlay", "tonightDetails", "tonightAnother").forEach { tag ->
            val b = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag fits ($b within $width)", b.right <= width + 0.5f && b.width > 0f)
        }
        // Even larger text: they wrap onto another line rather than run past the edge.
        assertTrue(compose.onNodeWithTag("tonightButtons").fetchSemanticsNode().boundsInRoot.right <= width + 0.5f)
    }

    @Test fun anotherSkipsFilmsStartedThisEveningAndTheShownFilmStays() = runBlocking {
        val lib = LibraryRepository(db.library())
        (1..8).forEach { lib.toggleWatchlist(film(it)) }
        val store = TonightStore(tmp.root.resolve("t2.json"))
        val vm = vm(store)
        waitUntil("tonight") { vm.state.value.tonight?.anotherLeft == Tonight.ANOTHER }
        val shown = vm.state.value.tonight!!.title.id
        val firstOther = store.read()!!.next.first().title.id
        val play = PlaybackRepository(db.playback(), db.finishes())
        // The shown film is started: it stays (its reason still true). One of the others is started: it's skipped.
        play.save(shown, "u", "x", "Link", 300_000, 6_000_000, false)
        play.save(firstOther, "u", "y", "Link", 300_000, 6_000_000, false)
        waitUntil("count drops") { vm.state.value.tonight?.anotherLeft == Tonight.ANOTHER - 1 }
        assertEquals(shown, vm.state.value.tonight!!.title.id)
        vm.anotherTonight()
        waitUntil("another") { vm.state.value.tonight?.title?.id != shown }
        assertTrue(vm.state.value.tonight!!.title.id != firstOther)
        assertEquals(Tonight.ANOTHER - 2, vm.state.value.tonight!!.anotherLeft)
    }

    @Test fun theFallbackReasonStaysTrueOnceStarted() {
        assertFalse(TonightWhy.TopRated.line.contains("history"))
        assertEquals("Highly rated on IMDb, and not watched yet.", TonightWhy.TopRated.line)
    }
}
