package com.dipash.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.journal.Anniversary
import com.dipash.app.core.data.journal.DoubleFeature
import com.dipash.app.core.data.journal.JournalExtras
import com.dipash.app.core.data.journal.OwnFilm
import com.dipash.app.core.data.journal.PlaceSpot
import com.dipash.app.core.data.journal.Reason
import com.dipash.app.core.data.journal.ThreeReasons
import com.dipash.app.core.data.metadata.FramePlace
import com.dipash.app.core.data.metadata.FrameTopic
import com.dipash.app.core.data.metadata.Gem
import com.dipash.app.core.data.metadata.RabbitDoor
import com.dipash.app.core.data.metadata.RabbitNode
import com.dipash.app.core.data.metadata.RabbitStep
import com.dipash.app.core.data.passport.CollectedStamp
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeContent
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeUiState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Cinema Journal phase 2 on a phone: the new Home blocks, collected stamps and the Rabbit Hole, in Ink and Paper. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h1300dp-xhdpi")
class JournalPhaseTwoDesignTest {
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
    private val home = HomeUiState(HomeFeeds(loading = false, featured = listOf(movies[4]), trendingMovies = movies, topRated = movies), watchlist = movies.take(3))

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
            PlaceSpot(FramePlace("Reykjavík", FakeArt.backdrop(42), 64.1, -21.9, "IS", null), movies[1]),
            PlaceSpot(FramePlace("Lisbon", null, 38.7, -9.1, "PT", null), movies[5]),
        ),
        anniversaries = listOf(Anniversary(OwnFilm(film(1).copy(year = "2001"), watched = true), LocalDate.of(2001, 12, 20), 25)),
    )

    private fun homeIn(palette: JournalPalette, shot: String) {
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true, journalPalette = palette) {
                HomeContent(home, PaddingValues(bottom = 80.dp), {}, {}, {}, journalExtras = extras)
            }
        }
        repeat(8) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        listOf("anniversary", "double", "unexpected", "reasons", "earth").forEach { key ->
            compose.onNodeWithTag("journalHome").performScrollToKey(key)
            repeat(4) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/phase2_${shot}_$key.png")
        }
    }

    @Test fun homeInk() = homeIn(JournalPalette.Ink, "ink")
    @Test fun homePaper() = homeIn(JournalPalette.Paper, "paper")

    @Test @Config(qualifiers = "w411dp-h9000dp-xxhdpi") fun homeBlocksOpenRealThings() {
        val opened = mutableListOf<String>()
        val people = mutableListOf<Int>()
        val urls = mutableListOf<String>()
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true) {
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalUriHandler provides object : androidx.compose.ui.platform.UriHandler {
                    override fun openUri(uri: String) { urls += uri }
                }) {
                    HomeContent(home, PaddingValues(), { opened += it.name }, {}, {}, journalExtras = extras, onPerson = { people += it })
                }
            }
        }
        repeat(5) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onNodeWithText("25 years ago today").assertExists()
        compose.onNodeWithTag("journalAnniversary").performClick()
        assertEquals("Northern Lights", opened.last())
        compose.onNodeWithText("Mara Quinn's page", substring = true).performClick()
        assertEquals(listOf(9), people)
        compose.onNodeWithTag("journalUnexpected").performClick()
        assertEquals("Small Hours", opened.last())
        compose.onNodeWithTag("journalEarthMap", useUnmergedTree = true).performClick()
        assertTrue(urls.last().startsWith("geo:59.0,-3.0"))
    }

    @Test fun withoutExtrasNoneOfTheBlocksShow() {
        compose.setContent { DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true) { HomeContent(home, PaddingValues(), {}, {}, {}, journalExtras = JournalExtras()) } }
        listOf("journalAnniversary", "journalDoubleFeature", "journalUnexpected", "journalThreeReasons", "journalEarth").forEach { compose.onNodeWithTag(it).assertDoesNotExist() }
    }

    private val day = 86_400_000L
    private val stamps = listOf(
        CollectedStamp("world10", "10", "Ten films not in English", "A Field in Winter", 1_797_740_000_000, CollectedStamp.Kind.World),
        CollectedStamp("director:9", "5", "Five by Mara Quinn", "The Quiet Year", 1_797_740_000_000 - 3 * day, CollectedStamp.Kind.Director),
        CollectedStamp("country:JP", "JP", "First from Japan", "Paper Moons", 1_797_740_000_000 - 20 * day, CollectedStamp.Kind.Country),
        CollectedStamp("decade:1970", "’70s", "First from the 1970s", "The Long Night", 1_797_740_000_000 - 41 * day, CollectedStamp.Kind.Decade),
        CollectedStamp("language:ko", "KO", "First in Korean", "Glass City", 1_797_740_000_000 - 60 * day, CollectedStamp.Kind.Language),
        CollectedStamp("country:FR", "FR", "First from France", "Salt & Silver", 1_797_740_000_000 - 90 * day, CollectedStamp.Kind.Country),
    )

    private fun passportIn(palette: JournalPalette, shot: String) {
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true, journalPalette = palette) {
                com.dipash.app.feature.passport.PassportContent(
                    com.dipash.app.feature.passport.PassportState(
                        loading = false,
                        summary = com.dipash.app.core.data.passport.PassportSummary(films = 42, series = 6,
                            stamps = listOf(
                                com.dipash.app.core.data.passport.Stamp("films10", "Regular", "Finish 10 films", 42, 10),
                                com.dipash.app.core.data.passport.Stamp("films50", "Cinephile", "Finish 50 films", 42, 50),
                                com.dipash.app.core.data.passport.Stamp("countries3", "Traveller", "Titles from 3 countries", 3, 3),
                            ), countries = listOf("GB" to 20, "FR" to 8, "JP" to 3), languages = listOf("en" to 30, "fr" to 8, "ko" to 2)),
                        collected = stamps,
                    ),
                    PaddingValues(bottom = 80.dp), inline = true,
                ) {}
            }
        }
        repeat(5) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onAllNodesWithTag("inkStamp").onFirst().assertExists()
        compose.onNodeWithTag("passportCollected").performScrollToNodeSelf()
        repeat(3) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/phase2_${shot}_stamps.png")
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performScrollToNodeSelf() = apply {
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).onFirst().performScrollToNode(androidx.compose.ui.test.hasTestTag("passportCollected"))
    }

    @Test fun stampsInk() = passportIn(JournalPalette.Ink, "ink")
    @Test fun stampsPaper() = passportIn(JournalPalette.Paper, "paper")

    private val quiet = film(4)
    private val glass = film(3)
    private val rabbit = com.dipash.app.feature.universe.RabbitUi(
        steps = listOf(
            RabbitStep(RabbitNode.Film(quiet), null),
            RabbitStep(RabbitNode.Person(9, "Mara Quinn", FakeArt.face(1), "Director"), "Mara Quinn directed The Quiet Year"),
            RabbitStep(RabbitNode.Film(glass), "Also directed by Mara Quinn"),
            RabbitStep(RabbitNode.Topic(FrameTopic("Orkney", "Q14", true)), "Glass City is set in Orkney"),
        ),
        doors = listOf(
            RabbitDoor(RabbitNode.Film(film(8, 1998)), "Also set in Orkney"),
            RabbitDoor(RabbitNode.Film(film(9, 2004)), "Also set in Orkney"),
            RabbitDoor(RabbitNode.Film(film(6, 2019)), "Also set in Orkney"),
        ),
        loading = false,
    )

    private fun rabbitIn(palette: JournalPalette, shot: String) {
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true, journalPalette = palette) {
                com.dipash.app.feature.universe.RabbitHoleContent(rabbit, PaddingValues(bottom = 80.dp), {}, {}, {}, {}, {}, {})
            }
        }
        repeat(5) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/phase2_${shot}_rabbit.png")
    }

    @Test fun rabbitInk() = rabbitIn(JournalPalette.Ink, "ink")
    @Test fun rabbitPaper() = rabbitIn(JournalPalette.Paper, "paper")

    @Test fun rabbitDoorsGoOnAndStepsGoBack() {
        val went = mutableListOf<RabbitDoor>()
        val back = mutableListOf<Int>()
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true) {
                com.dipash.app.feature.universe.RabbitHoleContent(rabbit, PaddingValues(), {}, { went += it }, { back += it }, {}, {}, {})
            }
        }
        compose.onNodeWithTag("rabbitHole").performScrollToNode(androidx.compose.ui.test.hasTestTag("rabbitDoor"))
        compose.onAllNodesWithTag("rabbitDoor").onFirst().performClick()
        assertEquals("Harbour Lights", went.single().node.label)
        compose.onNodeWithTag("rabbitHole").performScrollToKey("step1:person:9")
        compose.onNodeWithText("Mara Quinn", useUnmergedTree = true).performClick()
        assertEquals(listOf(1), back)
    }
}
