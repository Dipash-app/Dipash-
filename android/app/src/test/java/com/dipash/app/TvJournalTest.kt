package com.dipash.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.journal.Anniversary
import com.dipash.app.core.data.journal.DoubleFeature
import com.dipash.app.core.data.journal.JournalExtras
import com.dipash.app.core.data.journal.OwnFilm
import com.dipash.app.core.data.journal.PlaceSpot
import com.dipash.app.core.data.journal.Reason
import com.dipash.app.core.data.journal.ThreeReasons
import com.dipash.app.core.data.metadata.FramePlace
import com.dipash.app.core.data.metadata.Gem
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.LocalJournal
import com.dipash.app.core.design.LocalTvJournal
import com.dipash.app.core.design.Palettes
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeUiState
import com.dipash.app.feature.settings.SettingsContent
import com.dipash.app.feature.tv.TvHome
import com.dipash.app.feature.tv.TvJournalBlock
import com.dipash.app.feature.tv.tvJournalBlocks
import com.dipash.app.navigation.TV_RAIL_WIDTH
import com.dipash.app.navigation.Tab
import com.dipash.app.navigation.TvRail
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Cinema Journal on TV, stage 1: the switch in TV Settings, the Journal palette and serif headings on TV, the side
 * menu in words, and the TV Journal Home with the phase 2 blocks, at 1920 × 1080, driven with the remote.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TvJournalTest {
    @get:Rule val compose = createComposeRule()

    @Before fun warmUpNativeGraphics() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    private val names = listOf("The Long Night", "Northern Lights", "Paper Moons", "Glass City", "The Quiet Year", "Salt & Silver", "Echoes", "A Field in Winter", "Harbour Lights", "The Cartographer")
    private fun film(i: Int, year: Int = 2008 + i) = Title(
        "tt000000$i", TitleType.Movie, names[i % names.size], FakeArt.poster(names[i % names.size], i), FakeArt.backdrop(i), year = year.toString(), rating = 7.4,
        genres = listOf("Drama"), overview = "A lighthouse keeper's daughter finds letters hidden in the walls. With them comes a version of her father she never knew.",
    )
    private val movies = (1..9).map { film(it) }
    private val old = (1..4).map { film(it + 10, 1960 + it * 5).copy(id = "tt0000100$it", name = "Archive ${it}") }
    private val fresh = (1..3).map { film(it + 20, 2026).copy(id = "tt0000200$it", name = "New ${it}") }
    private val cw = listOf(PlaybackEntry("tt2000001", "https://x/a.mkv", "James and the Giant Peach", "Comet", 1_800_000, 4_740_000, false, 1))
    private val home = HomeUiState(
        HomeFeeds(loading = false, featured = listOf(movies[4]), trendingMovies = movies, topRated = movies + old, newReleases = fresh,
            trendingSeries = (1..5).map { film(it + 30).copy(id = "tt0000300$it", name = "Series $it", type = TitleType.Series) }),
        watchlist = movies.take(3), continueWatching = cw,
    )

    private val extras = JournalExtras(
        doubleFeature = DoubleFeature(film(3).copy(year = "2009"), film(4).copy(year = "2021"), "Both directed by Mara Quinn", 9),
        unexpected = Gem(Title("tmdb:movie:7", TitleType.Movie, "Small Hours", FakeArt.poster("Small Hours", 31), FakeArt.backdrop(31), year = "2016", rating = 7.9,
            overview = "Two night-shift workers at a seaside radio station keep each other awake through one long winter. Neither expects the other to stay."), 1240, 3.1),
        reasons = ThreeReasons(
            film(7),
            listOf(
                Reason("It won 2 awards, including the Sutherland Trophy", "Wikidata"),
                Reason("Rated 8.1 out of 10 by 23,000 people on TMDB", "TMDB"),
                Reason("Directed by Mara Quinn, who also made Glass City, which you've watched", "TMDB and your history"),
            ),
        ),
        places = listOf(
            PlaceSpot(FramePlace("Orkney", FakeArt.backdrop(41), 59.0, -3.0, "GB", "https://en.wikipedia.org/wiki/Orkney"), film(4)),
            PlaceSpot(FramePlace("Reykjavík", FakeArt.backdrop(42), 64.1, -21.9, "IS", "https://en.wikipedia.org/wiki/Reykjav%C3%ADk"), movies[1]),
            PlaceSpot(FramePlace("Lisbon", null, 38.7, -9.1, "PT", null), movies[5]),
        ),
        anniversaries = listOf(Anniversary(OwnFilm(film(1).copy(year = "2001"), watched = true), LocalDate.of(2001, 12, 21), 25)),
    )

    private val opened = mutableListOf<String>()
    private val watched = mutableListOf<String>()
    private val saved = mutableListOf<String>()
    private val people = mutableListOf<Int>()
    private val urls = mutableListOf<String>()
    private var tab by mutableStateOf(Tab.Home)
    private var sawJournal: Boolean? = null
    private var sawTvJournal: Boolean? = null

    private fun shell(journal: Boolean, palette: JournalPalette = JournalPalette.Ink, x: JournalExtras? = extras) = compose.setContent {
        DipashTheme(ThemeMode.Obsidian, Accent.Signature, tv = true, journal = journal, journalPalette = palette) {
            CompositionLocalProvider(LocalTv provides true, androidx.compose.ui.platform.LocalUriHandler provides object : androidx.compose.ui.platform.UriHandler {
                override fun openUri(uri: String) { urls += uri }
            }) {
                sawJournal = LocalJournal.current
                sawTvJournal = LocalTvJournal.current
                // The page colour behind the menu, as DipashNav's own row has.
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    val requesters = remember { Tab.entries.associateWith { androidx.compose.ui.focus.FocusRequester() } }
                    CompositionLocalProvider(com.dipash.app.feature.tv.LocalTvMenu provides { requesters.getValue(tab).requestFocus() }) {
                        TvHome(
                            home, onOpen = { opened += it.name }, onResume = {}, onUpNext = {}, modifier = Modifier.padding(start = TV_RAIL_WIDTH),
                            onWatch = { watched += it.name }, onToggleSave = { saved += it.name }, extras = x, onPerson = { people += it },
                        )
                    }
                    TvRail(tab.route, { tab = it }, requesters, {})
                }
            }
        }
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun settle() { repeat(6) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }

    private fun focusedTag(): String = runCatching {
        compose.onNode(isFocused()).fetchSemanticsNode().config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { "?" }
    }.getOrElse { "none" }

    private fun shot(name: String) {
        repeat(12) { compose.mainClock.advanceTimeBy(250); Thread.sleep(60); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tv/$name.png")
    }

    // ---------- the switch ----------

    @Test fun theSwitchIsInTvSettings() {
        val switched = mutableListOf<Boolean>()
        val palettes = mutableListOf<JournalPalette>()
        var settings by mutableStateOf(AppSettings())
        compose.setContent {
            DipashTheme(tv = true) {
                CompositionLocalProvider(LocalTv provides true) {
                    SettingsContent(settings, "Cinemeta", "2.13.11", PaddingValues(), {}, {}, {}, openSections = emptySet(), tvPane = true,
                        onJournal = { switched += it; settings = settings.copy(journal = it) }, onJournalPalette = { palettes += it })
                }
            }
        }
        settle()
        compose.onNodeWithText("Cinema Journal design").assertExists().performClick()
        assertEquals(listOf(true), switched)
        settle()
        compose.onNodeWithText("Journal colours").assertExists()
        compose.onNodeWithTag("journalPalette:Paper").performClick()
        assertEquals(listOf(JournalPalette.Paper), palettes)
    }

    // ---------- off: the classic TV, unchanged ----------

    @Test fun offIsTheClassicTvHome() {
        shell(journal = false)
        settle()
        compose.onNodeWithTag("tvHome").assertExists()
        compose.onNodeWithTag("tvJournalHome").assertDoesNotExist()
        compose.onNodeWithTag("tvRailJournal").assertDoesNotExist()
        compose.onNodeWithTag("tvCard:continue:tt2000001").assertIsFocused()
        assertEquals(false, sawTvJournal)
    }

    @Test fun offKeepsTheClassicTvTheme() {
        var heading: androidx.compose.ui.text.font.FontFamily? = null
        var background: androidx.compose.ui.graphics.Color? = null
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, tv = true, journal = false) {
                heading = MaterialTheme.typography.headlineSmall.fontFamily
                background = MaterialTheme.colorScheme.background
            }
        }
        compose.waitForIdle()
        assertEquals(com.dipash.app.core.design.Manrope, heading)
        assertEquals(Palettes.Obsidian.background, background)
    }

    // ---------- on: the TV Journal ----------

    @Test fun onShowsTheTvJournalHomeAndKeepsPhoneLayoutsOff() {
        shell(journal = true)
        settle()
        compose.onNodeWithTag("tvJournalHome").assertExists()
        compose.onNodeWithTag("tvHome").assertDoesNotExist()
        assertEquals(true, sawTvJournal)
        assertEquals(false, sawJournal) // phone screens that check LocalJournal keep their TV versions
        compose.onNodeWithText("THE DAILY EDITION · Nº", substring = true).assertExists()
        compose.onNodeWithText("THE FEATURE PRESENTATION").assertExists()
        compose.onNodeWithTag("tvJournalWatch").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("Salt & Silver"), watched)
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvJournalSave").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("Salt & Silver"), saved)
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvJournalStory").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("Salt & Silver"), opened)
    }

    @Test fun onUsesTheJournalPaletteAndTvSizedSerifHeadings() {
        var heading: androidx.compose.ui.text.font.FontFamily? = null
        var size = 0f
        var background: androidx.compose.ui.graphics.Color? = null
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, tv = true, journal = true, journalPalette = JournalPalette.Paper) {
                heading = MaterialTheme.typography.headlineSmall.fontFamily
                size = MaterialTheme.typography.headlineSmall.fontSize.value
                background = MaterialTheme.colorScheme.background
            }
        }
        compose.waitForIdle()
        assertEquals(com.dipash.app.core.design.SerifDisplay, heading)
        assertTrue("TV-sized serif headings", size > 25f)
        repeat(5) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        assertEquals(Palettes.JournalPaper.background, background)
    }

    @Test fun blocksInReadingOrderAndHiddenWhenEmpty() {
        val keys = tvJournalBlocks(home, extras, LocalDate.of(2026, 12, 21)).map { it.key }
        assertEquals(
            listOf("top", "anniversary", "row:continue", "row:shelf", "double", "row:archive", "unexpected", "fresh", "reasons", "earth"),
            keys.take(10),
        )
        assertTrue(keys.contains("row:series"))
        assertEquals("end", keys.last())
        val none = tvJournalBlocks(home, JournalExtras(), LocalDate.of(2026, 12, 21)).map { it.key }
        listOf("anniversary", "double", "unexpected", "reasons", "earth").forEach { assertFalse(it, it in none) }
        // A film given a place isn't repeated lower down: the feature is in no row.
        val rows = tvJournalBlocks(home, extras, LocalDate.of(2026, 12, 21)).filterIsInstance<TvJournalBlock.Cards>()
        assertTrue(rows.none { r -> r.row.items.any { it.title == "Salt & Silver" } })
    }

    @Test fun theMenuSpeaksTheJournalsWords() {
        shell(journal = true)
        settle()
        compose.onNodeWithTag("tvRailJournal").assertExists()
        listOf("JOURNAL", "SEARCH", "WATCH", "LIBRARY", "SETTINGS").forEach { compose.onNodeWithText(it, useUnmergedTree = true).assertExists() }
        press(Key.DirectionLeft) // from the feature's first button into the menu
        compose.onNodeWithTag("tvRailItem:home").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvRailItem:discover").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(Tab.Discover, tab)
    }

    /** Down through the page with the remote: every phase 2 block takes focus, and OK opens what it shows. */
    @Test fun phaseTwoBlocksTakeFocusAndOpenRealThings() {
        shell(journal = true)
        settle()
        compose.onNodeWithTag("tvJournalWatch").assertIsFocused()
        val seen = mutableListOf<String>()
        repeat(16) { press(Key.DirectionDown); settle(); seen += focusedTag() }
        fun reach(tag: String) {
            var n = 0
            while (focusedTag() != tag && n < 20) { press(Key.DirectionUp); settle(); n++ }
            compose.onNodeWithTag(tag).assertIsFocused()
        }
        listOf("tvJournalAnniversary", "tvJournalBill:I", "tvJournalUnexpected", "tvJournalFresh:0", "tvJournalThreeReasons", "tvJournalEarthLead")
            .forEach { assertTrue("$it in $seen", it in seen) }

        reach("tvJournalEarthLead")
        press(Key.DirectionCenter)
        assertEquals("The Quiet Year", opened.last())
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvJournalPlace:0").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals("Paper Moons", opened.last())

        reach("tvJournalThreeReasons"); press(Key.DirectionCenter); assertEquals("A Field in Winter", opened.last())
        reach("tvJournalUnexpected"); press(Key.DirectionCenter); assertEquals("Small Hours", opened.last())
        reach("tvJournalBill:I"); press(Key.DirectionCenter); assertEquals("Glass City", opened.last())
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvJournalBill:II").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvJournalDirector").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf(9), people)
        reach("tvJournalAnniversary"); press(Key.DirectionCenter); assertEquals("Northern Lights", opened.last())
        assertTrue("nothing opened a web page or map", urls.isEmpty())
    }

    @Test fun somewhereOnEarthHasNoMapsOrWebLinksOnTv() {
        shell(journal = true)
        settle()
        compose.onNodeWithTag("tvJournalList").performScrollToKey("earth")
        settle()
        compose.onNodeWithTag("tvJournalEarth").assertExists()
        compose.onNodeWithText("Orkney", substring = true).assertExists()
        compose.onNodeWithText("Open in Maps").assertDoesNotExist()
        compose.onNodeWithText("Wikipedia").assertDoesNotExist()
        compose.onNodeWithTag("journalEarthMap", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("tvJournalPlace:1").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals("Echoes", opened.last())
        assertTrue(urls.isEmpty())
    }

    @Test fun withoutExtrasNoneOfTheBlocksShow() {
        shell(journal = true, x = JournalExtras())
        settle()
        listOf("anniversary", "double", "unexpected", "reasons", "earth").forEach { k ->
            assertTrue(runCatching { compose.onNodeWithTag("tvJournalList").performScrollToKey(k) }.isFailure)
        }
        compose.onNodeWithTag("tvJournalList").performScrollToKey("fresh")
        compose.onNode(hasTestTag("tvJournalFresh")).assertExists()
    }

    // ---------- pictures ----------

    private fun shots(palette: JournalPalette, name: String) {
        shell(journal = true, palette = palette)
        settle()
        shot("journal_${name}_top")
        listOf("anniversary", "double", "unexpected", "reasons", "earth").forEach { key ->
            compose.onNodeWithTag("tvJournalList").performScrollToKey(key)
            shot("journal_${name}_$key")
        }
    }

    @Test fun picturesInk() = shots(JournalPalette.Ink, "ink")
    @Test fun picturesPaper() = shots(JournalPalette.Paper, "paper")

    // ---------- the day's feature can always be reached again ----------
    private fun topOf(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top

    @Test fun upFromDeepDownBringsTheWholeFeatureBack() {
        shell(journal = true)
        settle()
        compose.onNodeWithTag("tvJournalWatch").assertIsFocused()
        val featureTop = topOf("tvJournalFeature")
        repeat(8) { press(Key.DirectionDown); settle() }
        assertTrue("went down (${focusedTag()})", focusedTag() != "tvJournalWatch")
        repeat(12) { press(Key.DirectionUp); settle() }
        assertTrue("the remote is back on the feature (${focusedTag()})", focusedTag() in setOf("tvJournalWatch", "tvJournalSave", "tvJournalStory"))
        compose.onNodeWithTag("tvJournalFeature").assertIsDisplayed()
        assertEquals("the feature is where it started, not cut off", featureTop, topOf("tvJournalFeature"), 1f)
        compose.onNodeWithText("THE DAILY EDITION · Nº", substring = true).assertIsDisplayed()
    }
}
