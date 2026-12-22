package com.dipash.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.focusable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.home.HomeLayout
import com.dipash.app.core.data.home.ReadyQuery
import com.dipash.app.core.data.home.ReadyRows
import com.dipash.app.core.data.home.ReadyRowsRepository
import com.dipash.app.core.data.home.ReadySource
import com.dipash.app.core.data.home.ReadyState
import com.dipash.app.core.data.home.addReady
import com.dipash.app.core.data.home.readyAdded
import com.dipash.app.core.data.home.removeReady
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeContent
import com.dipash.app.feature.home.regionNote
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeUiState
import com.dipash.app.feature.home.OrganiseRowsContent
import com.dipash.app.feature.home.readyTitles
import com.dipash.app.feature.tv.TvCardAction
import com.dipash.app.feature.tv.tvRows
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Discovery (a): ready-made Home rows. */
@RunWith(AndroidJUnit4::class)
class ReadyRowsTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    private fun film(n: Int, name: String = "Film $n", year: String = "${1990 + n % 30}", id: String = "tt${1000 + n}") =
        Title(id, TitleType.Movie, name, poster = "https://img/$n.jpg", year = year)
    private fun films(from: Int, count: Int = 12) = (from until from + count).map { film(it) }
    private val av = HomeLayout.builtIn(false)
    private val comedy = ReadyRows.of("ready:comedy")!!
    private val short = ReadyRows.of("ready:short")!!

    // ---------- the list ----------

    @Test fun sixteenRowsEachWithALineAndAnHonestName() {
        assertEquals(16, ReadyRows.all.size)
        assertEquals(16, ReadyRows.all.map { it.id }.toSet().size)
        ReadyRows.all.forEach { r ->
            assertTrue(r.id, r.line.isNotBlank() && r.line.length <= 80)
            val q = r.query
            // The name says only what the catalog's order gives: "Top-rated" is IMDb rating, "Popular" the popular list.
            if (q is ReadyQuery.Cinemeta) {
                if (r.name.startsWith("Top-rated")) assertEquals(r.id, "imdbRating", q.catalog)
                if (r.name.startsWith("Popular")) assertEquals(r.id, "top", q.catalog)
                assertFalse(r.id, r.name.contains("classic", true) || r.name.contains("landmark", true))
                assertEquals(ReadySource.Cinemeta, r.source)
            } else assertEquals(r.id, ReadySource.Tmdb, r.source)
        }
        // No adult titles from any TMDB query.
        ReadyRows.all.mapNotNull { it.query as? ReadyQuery.TmdbDiscover }.forEach { q -> assertTrue(q.params.none { it.first == "include_adult" && it.second == "true" }) }
    }

    @Test fun offByDefaultAndAddedFromOrganise() {
        val none = HomeUiState()
        assertTrue(none.order(tv = false).none { ReadyRows.isReady(it.id) })
        assertTrue(HomeLayout.builtIn(false).none { ReadyRows.isReady(it.id) } && HomeLayout.builtIn(true).none { ReadyRows.isReady(it.id) })
        val added = HomeLayout().addReady(av, comedy.id).addReady(av, short.id).addReady(av, comedy.id)
        assertEquals(listOf(comedy.id, short.id), added.readyAdded())
        val order = HomeUiState(layout = added).order(tv = false).map { it.id }
        // At the end of Home, after every row already there.
        assertEquals(listOf(comedy.id, short.id), order.takeLast(2))
        assertEquals(HomeUiState().order(false).map { it.id }, order.dropLast(2))
        // Kept in backups and Send my setup (the layout's JSON).
        assertEquals(listOf(comedy.id, short.id), HomeLayout.decode(added.encode()).readyAdded())
        // Removing takes it away completely; hiding keeps it, as for any row.
        assertTrue(added.removeReady(comedy.id).readyAdded() == listOf(short.id))
        assertTrue(HomeUiState(layout = added.hide(HomeUiState(layout = added).arranged(false).map { it.info }, comedy.id, true)).order(false).none { it.id == comedy.id })
        assertEquals(HomeLayout().addReady(av, "ready:nope").rows, emptyList<Any>())
    }

    // ---------- loading ----------

    private class Calls { var cinemeta = 0; var tmdb = 0 }

    private fun repo(now: () -> Long, key: Boolean = false, fail: Boolean = false, calls: Calls = Calls(), list: List<Title> = films(1)) =
        ReadyRowsRepository(tmp.root.resolve("ready"),
            { _, _, _ -> calls.cinemeta++; if (fail) error("offline") else list },
            { key }, { calls.tmdb++; if (fail) error("offline") else list }, now)

    @Test fun aTmdbRowWithoutAKeySaysSoAndAsksNothing() = runBlocking {
        val calls = Calls()
        assertEquals(ReadyState.NeedsKey, repo({ 0L }, key = false, calls = calls).load(short))
        assertEquals(0, calls.tmdb)
        assertTrue(repo({ 0L }, key = true, calls = calls).load(short) is ReadyState.Loaded)
        assertEquals(1, calls.tmdb); Unit
    }

    @Test fun aRowIsKeptForADaySoHomeDoesntAskAgain() = runBlocking {
        var t = 1_000L; val calls = Calls()
        val r = repo({ t }, calls = calls)
        assertEquals(12, (r.load(comedy) as ReadyState.Loaded).titles.size)
        t += ReadyRowsRepository.DAY_MS - 1
        r.load(comedy); assertEquals(1, calls.cinemeta)
        t += 2
        r.load(comedy); assertEquals(2, calls.cinemeta); Unit
    }

    @Test fun offlineShowsWhatWasKeptOrSaysItCouldntLoad() = runBlocking {
        var t = 0L
        repo({ t }).load(comedy)
        t += 3 * ReadyRowsRepository.DAY_MS
        assertTrue(repo({ t }, fail = true).load(comedy) is ReadyState.Loaded)
        assertEquals(ReadyState.Unavailable, repo({ t }, fail = true).load(ReadyRows.of("ready:horror")!!)); Unit
    }

    @Test fun titlesWithoutAPosterAreLeftOut() = runBlocking {
        val list = films(1, 8) + Title("tt9", TitleType.Movie, "No picture")
        assertTrue((repo({ 0L }, list = list).load(comedy) as ReadyState.Loaded).titles.none { it.poster == null }); Unit
    }

    // ---------- the same title doesn't fill several rows ----------

    @Test fun readyRowsLeaveOutWhatHomeAlreadyShows() {
        val pick = film(1)
        val trending = films(2, 4)
        // The same film under a TMDB id counts as the same film (name and year).
        val tmdbTwin = film(3, id = "tmdb:movie:77")
        val layout = HomeLayout().addReady(av, comedy.id).addReady(av, "ready:thriller")
        val s = HomeUiState(
            // One film tonight is on Home: ready-made rows leave it out too.
            feeds = HomeFeeds(loading = false, trendingMovies = trending), layout = layout,
            tonight = com.dipash.app.core.data.home.TonightFilm(pick, "On your watchlist, and not watched yet.", 0),
            ready = mapOf(comedy.id to ReadyState.Loaded(listOf(pick, tmdbTwin) + films(20, 8)), "ready:thriller" to ReadyState.Loaded(films(20, 8) + films(40, 3))),
        )
        val got = s.readyTitles(s.order(false).map { it.id })
        val c = got[comedy.id]!!
        assertTrue(c.none { it.id == pick.id || it.name == tmdbTwin.name })
        assertEquals(8, c.size)
        // The second row would only repeat the first, bar three: too few to show.
        assertNull(got["ready:thriller"])
        // The Journal also leaves out its Unexpected Pick.
        val withGem = s.readyTitles(s.order(false).map { it.id }, listOf(films(20, 1).first()))
        assertEquals(7, withGem[comedy.id]!!.size)
    }

    // ---------- on Home ----------

    private fun home(state: HomeUiState, need: MutableList<String> = mutableListOf(), settings: () -> Unit = {}, journal: Boolean = false) {
        compose.setContent {
            DipashTheme(journal = journal) { HomeContent(state, PaddingValues(), {}, {}, {}, onNeedReady = { need += it }, onTmdbSettings = settings) }
        }
    }

    private val base = HomeUiState(feeds = HomeFeeds(loading = false, trendingMovies = films(100, 10)))

    private fun scrollTo(m: androidx.compose.ui.test.SemanticsMatcher) =
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).onFirst().performScrollToNode(m)

    @Test fun aRowLoadsOnlyOnceItsPlaceIsOnScreen() {
        val need = mutableListOf<String>()
        // Many rows above it: nothing is asked until the user scrolls down to it.
        val busy = base.copy(feeds = base.feeds.copy(trendingSeries = films(200), newReleases = films(300), topRated = films(400)), watchlist = films(500))
        home(busy.copy(layout = HomeLayout().addReady(av, comedy.id)), need)
        compose.waitForIdle()
        assertTrue("not asked while far below: $need", need.isEmpty())
        scrollTo(hasTestTag("readyPlace:${comedy.id}"))
        compose.waitForIdle()
        assertEquals(listOf(comedy.id), need)
    }

    @Test fun aRowNeverAddedIsNeverAskedFor() {
        val none = mutableListOf<String>()
        home(base, none); compose.waitForIdle()
        assertTrue(none.isEmpty())
    }

    @Test fun phoneShowsTheRowTheNoKeyStateAndOffline() {
        var settings = 0
        val layout = HomeLayout().addReady(av, comedy.id).addReady(av, short.id).addReady(av, "ready:horror")
        home(base.copy(layout = layout, ready = mapOf(comedy.id to ReadyState.Loaded(films(1)), short.id to ReadyState.NeedsKey, "ready:horror" to ReadyState.Unavailable)), settings = { settings++ })
        scrollTo(hasText("Top-rated comedies"))
        compose.onNodeWithText("Comedies, highest IMDb rating first. From Cinemeta.").assertExists()
        scrollTo(hasTestTag("needsKey:${short.id}"))
        compose.onNodeWithText("Add a key in Settings").performClick()
        assertEquals(1, settings)
        scrollTo(hasTestTag("readyUnavailable"))
        compose.onNodeWithTag("readyUnavailable").assertExists()
    }

    @Test fun theJournalShowsReadyRowsToo() {
        home(base.copy(layout = HomeLayout().addReady(av, comedy.id), ready = mapOf(comedy.id to ReadyState.Loaded(films(1)))), journal = true)
        scrollTo(hasText("Top-rated comedies"))
        compose.onNodeWithText("Top-rated comedies").assertExists()
        compose.onNodeWithText("Comedies, highest IMDb rating first.").assertExists()
    }

    // ---------- TV ----------

    @Test fun tvShowsRowsAndNoteCardsTheRemoteCanReach() {
        val layout = HomeLayout().addReady(av, comedy.id).addReady(av, short.id).addReady(av, "ready:horror").addReady(av, "ready:docs")
        val rows = tvRows(base.copy(layout = layout, ready = mapOf(comedy.id to ReadyState.Loaded(films(1)), short.id to ReadyState.NeedsKey, "ready:horror" to ReadyState.Unavailable)))
        assertEquals(12, rows.first { it.key == comedy.id }.items.size)
        assertEquals(TvCardAction.ReadyNote(short.id, needsKey = true), rows.first { it.key == short.id }.items.single().action)
        assertEquals("Couldn't load this row", rows.first { it.key == "ready:horror" }.items.single().title)
        assertEquals("Loading…", rows.first { it.key == "ready:docs" }.items.single().title)
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun tvHomeOpensSettingsFromANoKeyRowAndLoadsRowsNearTheScreen() {
        var settings = 0; val need = mutableListOf<String>()
        val state = base.copy(layout = HomeLayout().addReady(av, short.id), ready = mapOf(short.id to ReadyState.NeedsKey))
        compose.setContent {
            DipashTheme(tv = true) { CompositionLocalProvider(LocalTv provides true) {
                com.dipash.app.feature.tv.TvHome(state, {}, {}, {}, onNeedReady = { need += it }, onTmdbSettings = { settings++ })
            } }
        }
        compose.onNodeWithTag("tvRows").performScrollToNode(hasTestTag("tvRow:${short.id}"))
        // With the remote: focus the card and press OK.
        compose.onNodeWithTag("tvCard:${short.id}:note").requestFocus()
        compose.onNodeWithTag("tvCard:${short.id}:note").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(1, settings)
        // It already knows it needs a key: it isn't asked again until a retry clears that.
        assertTrue(need.isEmpty())
    }

    @Test fun tvAsksForARowWithNothingYetOnceItIsNearTheScreen() {
        val need = mutableListOf<String>()
        val state = base.copy(layout = HomeLayout().addReady(av, comedy.id))
        compose.setContent {
            DipashTheme(tv = true) { CompositionLocalProvider(LocalTv provides true) { com.dipash.app.feature.tv.TvHome(state, {}, {}, {}, onNeedReady = { need += it }) } }
        }
        compose.onNodeWithTag("tvRows").performScrollToNode(hasTestTag("tvRow:${comedy.id}"))
        compose.waitForIdle()
        assertEquals(listOf(comedy.id), need)
    }

    // ---------- Organise Home rows ----------

    @Test fun organiseListsTheRowsAndAddingOneWithoutAKeyIsAClearChoice() {
        var layout = HomeLayout()
        compose.setContent { DipashTheme { OrganiseRowsContent(layout, HomeLayout.builtIn(false), { layout = it }, tmdb = false) } }
        compose.onNodeWithTag("organiseRows").performScrollToNode(hasTestTag("ready:${comedy.id}"))
        compose.onNodeWithTag("ready:${comedy.id}").performClick()
        assertEquals(listOf(comedy.id), layout.readyAdded())
        compose.onNodeWithTag("organiseRows").performScrollToNode(hasTestTag("ready:${short.id}"))
        compose.onNodeWithTag("ready:${short.id}").assertExists()
        compose.onNode(hasTestTag("ready:${short.id}").and(hasText("Add, needs key", substring = true)), useUnmergedTree = false).assertExists()
    }

    // ---------- review round 2 ----------

    @Test fun aRetryKeepsLoadingRowsAndForgetsFailures() {
        val m = mapOf("a" to ReadyState.Loading, "b" to ReadyState.Loaded(films(1)), "c" to ReadyState.Unavailable, "d" to ReadyState.NeedsKey)
        assertEquals(setOf("a", "b"), ReadyRows.keepOnRetry(m).keys)
    }

    @Test fun aRowKeepsUpToSixtyTitlesSoItCanRefill() = runBlocking {
        val got = repo({ 0L }, list = films(1, 90)).load(comedy) as ReadyState.Loaded
        assertEquals(ReadyRowsRepository.MAX, got.titles.size)
        assertEquals(60, ReadyRowsRepository.MAX); Unit
    }

    @Test fun offlineThenOnlineWithTheRowOnScreenAsksAgain() {
        val need = mutableListOf<String>()
        var st by androidx.compose.runtime.mutableStateOf(base.copy(layout = HomeLayout().addReady(av, comedy.id), ready = mapOf(comedy.id to ReadyState.Unavailable)))
        compose.setContent { DipashTheme { HomeContent(st, PaddingValues(), {}, {}, {}, onNeedReady = { need += it }) } }
        scrollTo(hasTestTag("readyUnavailable"))
        compose.waitForIdle()
        assertTrue("a failed row isn't asked again by itself", need.isEmpty())
        // The network comes back: the screen's retry forgets the failure, and the row on screen asks again.
        st = st.copy(ready = ReadyRows.keepOnRetry(st.ready))
        compose.waitForIdle()
        assertEquals(listOf(comedy.id), need)
    }

    @Test fun aKeyAddedWhileTheRowIsVisibleLoadsIt() {
        val need = mutableListOf<String>()
        var st by androidx.compose.runtime.mutableStateOf(base.copy(layout = HomeLayout().addReady(av, short.id), ready = mapOf(short.id to ReadyState.NeedsKey)))
        compose.setContent { DipashTheme { HomeContent(st, PaddingValues(), {}, {}, {}, onNeedReady = { need += it }) } }
        scrollTo(hasTestTag("needsKey:${short.id}"))
        st = st.copy(ready = ReadyRows.keepOnRetry(st.ready))
        compose.waitForIdle()
        assertEquals(listOf(short.id), need)
    }

    @Test fun aRowHiddenByRepeatsTakesNoSpaceAndOrganiseSaysWhy() {
        val shown = films(1)
        val st = base.copy(feeds = base.feeds.copy(trendingMovies = shown), layout = HomeLayout().addReady(av, comedy.id), ready = mapOf(comedy.id to ReadyState.Loaded(shown)))
        compose.setContent { DipashTheme { HomeContent(st, PaddingValues(), {}, {}, {}) } }
        scrollTo(hasTestTag("readyPlace:${comedy.id}"))
        assertEquals(0, compose.onNodeWithTag("readyPlace:${comedy.id}").fetchSemanticsNode().size.height)
    }

    @Test fun organiseSaysWhenAnAddedRowIsHiddenForNow() {
        val layout = HomeLayout().addReady(av, comedy.id)
        compose.setContent { DipashTheme { OrganiseRowsContent(layout, av + comedy.info(), {}, tmdb = true, readyHiddenNow = setOf(comedy.id)) } }
        compose.onNodeWithTag("organiseRows").performScrollToNode(hasTestTag("hiddenNow:${comedy.id}"))
        compose.onNodeWithText("Hidden for now: its titles are already on Home.").assertExists()
    }

    private fun tvFocused(): String? = runCatching {
        // With a dialog open each window has its own focused node: the dialog's (the newest window) is the one in use.
        val c = compose.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes().last().config
        c[androidx.compose.ui.semantics.SemanticsProperties.TestTag]
    }.getOrNull()

    // The TV Home in either look, with a stand-in for the side menu beside it (a focusable box, as the menu is).
    private fun tvHomeWithMenu(st: () -> HomeUiState, journal: Boolean) = compose.setContent {
        DipashTheme(tv = true, journal = journal) { CompositionLocalProvider(LocalTv provides true) {
            androidx.compose.foundation.layout.Row {
                androidx.compose.foundation.layout.Box(Modifier.size(40.dp).testTag("menu").focusable())
                com.dipash.app.feature.tv.TvHome(st(), {}, {}, {})
            }
        } }
    }
    private fun list(journal: Boolean) = if (journal) "tvJournalList" else "tvRows"
    private fun loadingState() = base.copy(feeds = HomeFeeds(loading = false), layout = HomeLayout().addReady(av, comedy.id)
        .hide(HomeLayout.builtIn(true), HomeLayout.MOVIES, true), ready = mapOf(comedy.id to ReadyState.Loading))

    private fun loadingCardReplaced(journal: Boolean) {
        var st by androidx.compose.runtime.mutableStateOf(loadingState())
        tvHomeWithMenu({ st }, journal)
        compose.waitForIdle()
        compose.onNodeWithTag(list(journal)).performScrollToNode(hasTestTag("tvCard:${comedy.id}:note"))
        compose.onNodeWithTag("tvCard:${comedy.id}:note").requestFocus()
        compose.waitForIdle()
        assertEquals("tvCard:${comedy.id}:note", tvFocused())
        st = st.copy(ready = mapOf(comedy.id to ReadyState.Loaded(films(1))))
        compose.waitForIdle()
        assertEquals("tvCard:${comedy.id}:tt1001", tvFocused())
    }

    private fun rowHidden(journal: Boolean) {
        val thriller = "ready:thriller"
        var st by androidx.compose.runtime.mutableStateOf(base.copy(feeds = HomeFeeds(loading = false), layout = HomeLayout().addReady(av, comedy.id).addReady(av, thriller)
            .hide(HomeLayout.builtIn(true), HomeLayout.MOVIES, true), ready = mapOf(comedy.id to ReadyState.Loaded(films(1)), thriller to ReadyState.Loaded(films(50)))))
        tvHomeWithMenu({ st }, journal)
        compose.waitForIdle()
        compose.onNodeWithTag(list(journal)).performScrollToNode(hasTestTag("tvCard:${comedy.id}:tt1003"))
        compose.onNodeWithTag("tvCard:${comedy.id}:tt1003").requestFocus()
        compose.waitForIdle()
        // The comedy row's titles all land on Home elsewhere (the watchlist): it's hidden, and the remote moves on.
        st = st.copy(watchlist = films(1))
        compose.waitForIdle()
        val f = tvFocused()
        assertNotNull("focus never vanishes", f)
        assertTrue("on another row: $f", f!!.startsWith("tvCard:") && !f.startsWith("tvCard:${comedy.id}:"))
    }

    private fun menuKeepsFocus(journal: Boolean) {
        var st by androidx.compose.runtime.mutableStateOf(loadingState())
        tvHomeWithMenu({ st }, journal)
        compose.waitForIdle()
        compose.onNodeWithTag(list(journal)).performScrollToNode(hasTestTag("tvCard:${comedy.id}:note"))
        compose.onNodeWithTag("tvCard:${comedy.id}:note").requestFocus()
        compose.waitForIdle()
        // The remote goes to the side menu; then the row behind it finishes loading, and Continue watching changes.
        compose.onNodeWithTag("menu").requestFocus()
        compose.waitForIdle()
        st = st.copy(ready = mapOf(comedy.id to ReadyState.Loaded(films(1))))
        compose.waitForIdle()
        st = st.copy(watchlist = films(30, 6))
        compose.waitForIdle()
        assertEquals("menu", tvFocused())
    }

    @Test fun tvFocusMovesToThePostersWhenTheLoadingCardIsReplaced() = loadingCardReplaced(journal = false)
    @Test fun tvJournalFocusMovesToThePostersWhenTheLoadingCardIsReplaced() = loadingCardReplaced(journal = true)
    @Test fun tvFocusMovesToTheNextRowWhenARowIsHidden() = rowHidden(journal = false)
    @Test fun tvJournalFocusMovesToTheNextRowWhenARowIsHidden() = rowHidden(journal = true)
    @Test fun tvFocusInTheMenuStaysWhenRowsChange() = menuKeepsFocus(journal = false)
    @Test fun tvJournalFocusInTheMenuStaysWhenRowsChange() = menuKeepsFocus(journal = true)

    @Test fun aNetworkReturnCountsOnceWhenItReallyWorks() {
        var n = 0
        val cb = com.dipash.app.core.network.NetworkReturns { n++ }
        cb.changed(false); assertEquals(0, n)       // connected, not yet reaching the internet
        cb.changed(true); assertEquals(1, n)        // validated: one return
        cb.changed(true); assertEquals(1, n)        // details change while working: not again
        cb.onLost(org.robolectric.shadows.ShadowNetwork.newInstance(1))
        cb.changed(true); assertEquals(2, n)        // back after losing it
    }

    @Test fun aLaterPageFailingKeepsWhatCameButAsksAgainNextTime() = runBlocking {
        var calls = 0
        var t = 0L
        val r = ReadyRowsRepository(tmp.root.resolve("p"), null, { true }, { calls++; if (calls == 1) throw ReadyRowsRepository.Partial(films(1, 20)) else films(1, 60) }, { t })
        val first = r.load(short) as ReadyState.Loaded
        assertEquals(20, first.titles.size)
        t = 1000L
        val second = r.load(short) as ReadyState.Loaded
        assertEquals("not kept for the whole day", 2, calls)
        assertEquals(60, second.titles.size); Unit
    }

    // ---------- Popular in your country (Discovery c) ----------

    private fun <T> withRegion(code: String, block: () -> T): T {
        val before = ReadyRows.deviceCountry
        ReadyRows.deviceCountry = { code }
        try { return block() } finally { ReadyRows.deviceCountry = before }
    }

    @Test fun theCountryComesFromThePhonesRegionAndCanBeChanged() = withRegion("IN") {
        val base = HomeLayout().addReady(av, ReadyRows.REGION)
        assertEquals("IN", ReadyRows.countryOf(base))
        assertEquals("Popular films from India", ReadyRows.regionRow("IN").name)
        assertEquals("Made in India, most popular on TMDB first.", ReadyRows.regionRow("IN").line)
        val jp = base.withArg(ReadyRows.REGION, "JP")
        assertEquals("JP", ReadyRows.countryOf(jp))
        assertEquals("Popular films from Japan", HomeUiState(layout = jp).arranged(false).last().title)
        // A made-up code falls back to the phone's region; no region at all to the United States.
        assertEquals("IN", ReadyRows.countryOf(base.withArg(ReadyRows.REGION, "ZZ")))
        withRegion("") { assertEquals("US", ReadyRows.countryOf(base)) }
        // Kept in backups and Send my setup, and through moving or hiding the row.
        val back = HomeLayout.decode(jp.encode())
        assertEquals("JP", back.argOf(ReadyRows.REGION))
        val moved = back.move(HomeUiState(layout = back).arranged(false).map { it.info }, ReadyRows.REGION, -2)
        assertEquals("JP", moved.argOf(ReadyRows.REGION))
        assertEquals("JP", moved.hide(HomeUiState(layout = moved).arranged(false).map { it.info }, ReadyRows.REGION, true).argOf(ReadyRows.REGION))
    }

    @Test fun itAsksTmdbForFilmsMadeInThatCountryAndKeepsEachCountryApart() = runBlocking {
        val asked = mutableListOf<ReadyQuery>()
        val r = ReadyRowsRepository(tmp.root.resolve("ready"), null, { true }, { q -> asked += q; films(1) }, { 0L })
        val row = ReadyRows.regionRow("IN")
        r.load(row, "IN"); r.load(row, "IN")
        assertEquals(1, asked.size)
        val q = asked.single() as ReadyQuery.TmdbDiscover
        assertTrue(q.params.contains("with_origin_country" to "IN"))
        assertTrue(q.params.contains("sort_by" to "popularity.desc"))
        r.load(row, "JP")
        assertEquals(2, asked.size)
        assertTrue((asked.last() as ReadyQuery.TmdbDiscover).params.contains("with_origin_country" to "JP"))
        // It needs the user's TMDB key like the other TMDB rows.
        assertEquals(ReadyState.NeedsKey, ReadyRowsRepository(tmp.root.resolve("r2"), null, { false }, { films(1) }, { 0L }).load(row, "IN")); Unit
    }

    @Test fun noLocationPermissionIsAskedFor() {
        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
        assertFalse(manifest.contains("ACCESS_FINE_LOCATION") || manifest.contains("ACCESS_COARSE_LOCATION"))
    }

    @Test fun organisePicksAnotherCountryOrGoesBackToThePhones() = withRegion("IN") {
        var layout by androidx.compose.runtime.mutableStateOf(HomeLayout().addReady(av, ReadyRows.REGION))
        compose.setContent { DipashTheme { OrganiseRowsContent(layout, av + ReadyRows.regionRow("IN").info(), { layout = it }, tmdb = true) } }
        compose.onNodeWithTag("organiseRows").performScrollToNode(hasTestTag("changeCountry"))
        compose.onNodeWithText("Country: India (this phone's region)").assertExists()
        compose.onNodeWithText("TMDB popularity is worldwide interest in a film, not what people in India are watching.").assertExists()
        // The button sits under the list's bottom edge after scrolling; its click action is what a tap or OK runs.
        compose.onNodeWithTag("changeCountry").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onNodeWithTag("countryPicker").assertExists()
        compose.onNodeWithTag("countryList").performScrollToNode(hasTestTag("country:JP"))
        compose.onNodeWithTag("country:JP").performClick()
        compose.waitForIdle()
        assertEquals("JP", layout.argOf(ReadyRows.REGION))
        compose.onNodeWithText("Country: Japan").assertExists()
        compose.onNodeWithTag("changeCountry").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        // It opens on the country in use; the phone's own region is at the top.
        compose.onNodeWithTag("country:JP").assertExists()
        compose.onNodeWithTag("countryList").performScrollToNode(hasTestTag("country:phone"))
        compose.onNodeWithTag("country:phone").performClick()
        compose.waitForIdle()
        assertNull(layout.argOf(ReadyRows.REGION))
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun onTvTheRemoteOpensThePickerOnTheCountryInUseAndPicksWithOk() = withRegion("IN") {
        var layout by androidx.compose.runtime.mutableStateOf(HomeLayout().addReady(av, ReadyRows.REGION).withArg(ReadyRows.REGION, "FR"))
        compose.setContent { DipashTheme(tv = true) { CompositionLocalProvider(LocalTv provides true) {
            OrganiseRowsContent(layout, av + ReadyRows.regionRow("FR").info(), { layout = it }, tmdb = true)
        } } }
        compose.onNodeWithTag("organiseRows").performScrollToNode(hasTestTag("changeCountry"))
        compose.onNodeWithTag("changeCountry").requestFocus()
        compose.onNodeWithTag("changeCountry").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionCenter) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame(); compose.mainClock.advanceTimeByFrame(); compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        assertEquals("country:FR", tvFocused())
        compose.onNodeWithTag("country:FR").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionDown) }
        compose.waitForIdle()
        val next = tvFocused()!!
        compose.onNodeWithTag(next).performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(next.removePrefix("country:"), layout.argOf(ReadyRows.REGION))
        compose.onNodeWithTag("countryPicker").assertDoesNotExist()
    }

    @Test fun theCountryLineSaysTrulyWhereItCameFrom() {
        withRegion("IN") {
            assertEquals(" (this phone's region)", regionNote("IN", true, tv = false))
            assertEquals(" (this TV's region)", regionNote("IN", true, tv = true))
            assertEquals("", regionNote("JP", false, tv = false))
        }
        withRegion("") {
            assertEquals("US", ReadyRows.countryOf(HomeLayout()))
            assertEquals(" (no region set on this phone)", regionNote("US", true, tv = false))
            assertEquals(" (no region set on this TV)", regionNote("US", true, tv = true))
        }
    }

    @Test fun onTvThePickerSaysThisTvsRegion() = withRegion("IN") {
        compose.setContent { DipashTheme(tv = true) { CompositionLocalProvider(LocalTv provides true) {
            OrganiseRowsContent(HomeLayout().addReady(av, ReadyRows.REGION), av + ReadyRows.regionRow("IN").info(), {}, tmdb = true)
        } } }
        compose.onNodeWithTag("organiseRows").performScrollToNode(hasTestTag("changeCountry"))
        compose.onNodeWithText("Country: India (this TV's region)").assertExists()
        compose.onNodeWithTag("changeCountry").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onNodeWithText("This TV's region (India)").assertExists(); Unit
    }

    @Test fun theCountryRowSaysTmdbOnceOnHome() = withRegion("IN") {
        val st = base.copy(layout = HomeLayout().addReady(av, ReadyRows.REGION), ready = mapOf(ReadyRows.REGION to ReadyState.Loaded(films(1))))
        compose.setContent { DipashTheme { HomeContent(st, PaddingValues(), {}, {}, {}) } }
        scrollTo(hasTestTag("readyPlace:${ReadyRows.REGION}"))
        compose.onNodeWithText("Made in India, most popular on TMDB first.").assertExists()
        compose.onNodeWithText("Made in India, most popular on TMDB first. From TMDB.").assertDoesNotExist(); Unit
    }
}
