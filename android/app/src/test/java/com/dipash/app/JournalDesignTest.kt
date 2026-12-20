package com.dipash.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeContent
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeUiState
import com.dipash.app.navigation.JournalBar
import com.dipash.app.navigation.Tab
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Cinema Journal design (Settings → Appearance), phones: Journal home, the four-section bar, Discover, search and the title pages. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class JournalDesignTest {
    @get:Rule val compose = createComposeRule()

    @Before fun warmUpNativeGraphics() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    private val names = listOf("The Long Night", "Northern Lights", "Paper Moons", "Glass City", "The Quiet Year", "Salt & Silver", "Echoes", "A Field in Winter", "Harbour Lights", "The Cartographer")
    private fun title(i: Int, type: TitleType = TitleType.Movie, year: Int = 2018 + i % 7) = Title(
        id = "tt$i", type = type, name = names[i % names.size], poster = FakeArt.poster(names[i % names.size], i), background = FakeArt.backdrop(i),
        year = year.toString(), rating = 7.0 + (i % 20) / 10.0, genres = listOf("Drama", "Thriller"),
        overview = "A lighthouse keeper's daughter finds letters hidden in the walls, and with them a version of her father she never knew.",
    )
    private val movies = (1..10).map { title(it) }
    private val older = (21..28).map { title(it, year = 1975 + it) }
    private val series = (11..18).map { title(it, TitleType.Series) }
    private val state = HomeUiState(
        HomeFeeds(loading = false, featured = movies.take(3), tonightsPick = movies[4], trendingMovies = movies, trendingSeries = series,
            newReleases = movies.takeLast(4).map { it.copy(year = "2026") }, topRated = older + movies.take(4)),
        watchlist = movies.take(4),
        continueWatching = listOf(
            PlaybackEntry("tt1234567:1:2", "https://x", "Northern Lights · S1 E2 · The Signal", "Comet | RD", 1_083_000, 3_120_000, false, 3),
            PlaybackEntry("tt7654321", "https://y", "Paper Moons", "Comet | TB", 2_900_000, 6_374_000, false, 2),
        ),
    )

    private fun journal(content: @Composable () -> Unit) =
        compose.setContent { DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true) { content() } }

    @Test @Config(qualifiers = "w411dp-h3400dp-xxhdpi") fun journalHome() {
        journal { HomeContent(state, PaddingValues(bottom = 80.dp), {}, {}, {}) }
        repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onNodeWithTag("journalHome").assertExists()
        compose.onNodeWithTag("journalFeature").assertExists()
        compose.onNodeWithTag("journalContinue").assertExists()
        compose.onNodeWithTag("journalShelf").assertExists()
        compose.onNodeWithTag("journalSpread").assertExists()
        compose.onNodeWithTag("journalArchive").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/home.png")
    }

    @Test fun watchFilmPlaysTheFeatureAndTheClassicHomeStaysWhenOff() {
        val watched = mutableListOf<String>()
        var on by androidx.compose.runtime.mutableStateOf(true)
        compose.setContent { DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = on) { HomeContent(state, PaddingValues(bottom = 80.dp), {}, {}, {}, onWatch = { watched += it.name }) } }
        compose.onNodeWithTag("journalWatch").performClick()
        assertEquals(listOf(movies[4].name), watched)
        on = false
        compose.waitForIdle()
        compose.onNodeWithTag("journalHome").assertDoesNotExist()
    }

    @Test fun fourSectionsAndCollectionHoldsYourSources() {
        val picked = mutableListOf<Tab>()
        journal { JournalBar("watch") { picked += it } }
        listOf("Journal", "Discover", "Collection", "Settings").forEach { compose.onNodeWithTag("journalTab:$it").assertExists() }
        compose.onNodeWithTag("journalTab:Watch").assertDoesNotExist()
        // On the Watch page (your sources), Collection is the section you are in.
        compose.onNodeWithTag("journalTab:Collection").assertIsSelected()
        compose.onNodeWithTag("journalTab:Journal").performClick()
        assertEquals(listOf(Tab.Home), picked)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/bar.png")
    }

    // ---------- Phase 2: Discover, search, movie and series pages ----------

    private val genres = listOf("Action", "Comedy", "Drama", "Mystery", "Sci-Fi", "Thriller")

    @Test @Config(qualifiers = "w411dp-h2600dp-xxhdpi") fun journalDiscover() {
        val picked = mutableListOf<com.dipash.app.feature.discover.CatalogChoice>()
        journal {
            com.dipash.app.feature.discover.DiscoverContent(
                com.dipash.app.feature.discover.DiscoverState(), com.dipash.app.feature.discover.BrowseState(items = movies + older),
                genres, PaddingValues(bottom = 80.dp), {}, {}, { picked += it }, {}, {}, {},
            )
        }
        repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onNodeWithTag("journalDiscover").assertExists()
        compose.onNodeWithText("Find your next\nobsession.").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/discover.png")
        // A mood opens the same mood catalogue as the Catalog menu.
        compose.onNodeWithTag("journalMood:Mysterious").performClick()
        assertEquals("mood", picked.single().kind)
        assertEquals("Mysterious", picked.single().value)
    }

    @Test fun theMoodShowingGoesBackToPopularAndClassicDiscoverStaysWhenOff() {
        val picked = mutableListOf<com.dipash.app.feature.discover.CatalogChoice>()
        var on by androidx.compose.runtime.mutableStateOf(true)
        val showing = com.dipash.app.feature.discover.DiscoverState(catalog = com.dipash.app.feature.discover.CatalogChoice("mood", "Funny", "Something funny"))
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = on) {
                com.dipash.app.feature.discover.DiscoverContent(showing, com.dipash.app.feature.discover.BrowseState(items = movies), genres, PaddingValues(), {}, {}, { picked += it }, {}, {}, {})
            }
        }
        compose.onNodeWithTag("journalMood:Funny").performClick()
        assertEquals(com.dipash.app.feature.discover.CatalogChoice.Popular, picked.single())
        on = false
        compose.waitForIdle()
        compose.onNodeWithTag("journalMoods").assertDoesNotExist()
        compose.onNodeWithTag("journalDiscover").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w411dp-h1800dp-xxhdpi") fun journalSearch() {
        journal {
            com.dipash.app.feature.discover.DiscoverContent(
                com.dipash.app.feature.discover.DiscoverState(query = "night", movieResults = movies.take(4), seriesResults = series.take(2)),
                com.dipash.app.feature.discover.BrowseState(), emptyList(), PaddingValues(bottom = 80.dp), {}, {}, {}, {}, {}, {},
            )
        }
        repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onNodeWithTag("journalResults:Films").assertExists()
        compose.onNodeWithTag("journalResults:Series").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/search.png")
    }

    private val film = title(3).copy(
        name = "The Quiet Year", genres = listOf("Drama", "Mystery", "Romance"),
        overview = "After her father's death, a lighthouse keeper's daughter returns to the island she left at sixteen. " +
            "In the walls of the keeper's cottage she finds letters he never sent, and with them a version of him she never knew. " +
            "As winter closes the harbour, she has to decide which of his secrets to keep.",
    )

    @Composable private fun filmPage(onPlay: (com.dipash.app.feature.streams.StreamTarget) -> Unit = {}) = com.dipash.app.feature.details.DetailsContent(
        com.dipash.app.feature.details.DetailsState(
            loading = false,
            details = com.dipash.app.core.model.TitleDetails(film, "2h 4m", listOf("Ava Stone", "Noah Brandt"), listOf("Mara Quinn"), emptyList(), emptyList(), "abc"),
        ),
        PaddingValues(bottom = 80.dp), {}, {}, {}, {}, { _, _ -> }, {}, onPlay = onPlay,
    )

    @Test @Config(qualifiers = "w411dp-h1500dp-xxhdpi") fun journalFilm() {
        val played = mutableListOf<String>()
        journal { filmPage { played += it.videoId } }
        repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onNodeWithText("THE FEATURE PRESENTATION").assertExists()
        compose.onNodeWithTag("journalIntro").assertExists()
        compose.onNodeWithText("WATCH FILM").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/film.png")
        compose.onNodeWithTag("detailsPlay").performClick()
        assertEquals(listOf(film.id), played)
    }

    @Test fun classicTitlePageStaysWhenOff() {
        compose.setContent { DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = false) { filmPage() } }
        compose.onNodeWithTag("journalTitle").assertDoesNotExist()
        compose.onNodeWithText("Watch now").assertExists()
    }

    @Test @Config(qualifiers = "w411dp-h2200dp-xxhdpi") fun journalSeries() {
        val show = title(12, TitleType.Series).copy(name = "Northern Lights", genres = listOf("Sci-Fi", "Drama"))
        val eps = (1..7).map {
            com.dipash.app.core.model.Episode("tt12:${if (it <= 4) 1 else 2}:$it", if (it <= 4) 1 else 2, it, listOf("The Signal", "Static", "North of Nowhere", "Whiteout", "The Long Way Round", "Ice Road", "Aurora")[it - 1],
                "The crew follows a faint signal north, past the last town on the map, where the road ends at a frozen lake and the radio starts answering in a voice they all recognise.", FakeArt.backdrop(40 + it), "2024-03-0$it")
        }
        journal {
            com.dipash.app.feature.details.DetailsContent(
                com.dipash.app.feature.details.DetailsState(
                    loading = false,
                    details = com.dipash.app.core.model.TitleDetails(show, "52 min", listOf("Ava Stone"), listOf("Mara Quinn"), emptyList(), eps, null),
                    watched = setOf(1 to 1),
                ),
                PaddingValues(bottom = 80.dp), {}, {}, {}, {}, { _, _ -> }, {},
            )
        }
        repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onNodeWithText("THE FEATURE SERIES").assertExists()
        compose.onNodeWithTag("journalSeasons").assertExists()
        compose.onNodeWithText("Season 1").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/series.png")
        compose.onNodeWithText("SEASON 2").performClick()
        compose.onNodeWithText("Season 2").assertExists()
        compose.onNodeWithText("Aurora").assertExists()
        // Episodes use the shorter link (owner); the title's own story keeps "Show complete synopsis".
        compose.onAllNodesWithText("Full synopsis").onFirst().performClick()
        compose.onNodeWithText("Show less").assertExists()
    }

    @Test fun pullQuoteIsTheFirstSentence() {
        val (q, rest) = com.dipash.app.feature.details.journalSplit("Dr. Hale wakes up on a train with no memory of boarding it. Then the lights go out.")
        assertEquals("Dr. Hale wakes up on a train with no memory of boarding it.", q)
        assertEquals("Then the lights go out.", rest)
        assertEquals("One sentence only." to "", com.dipash.app.feature.details.journalSplit("One sentence only."))
    }

    @Test fun galleryRowsAlwaysFillTheLine() {
        for (line in listOf(6, 12)) {
            var used = 0
            repeat(48) { i -> used += com.dipash.app.feature.discover.journalSpan(i, line); assert(used <= line) { "row overflows at $i" }; if (used == line) used = 0 }
            assertEquals(0, used)
        }
    }

    @Composable private fun appearance() = com.dipash.app.feature.settings.SettingsContent(
        com.dipash.app.core.data.settings.AppSettings(), "Cinemeta", "0.1.0", PaddingValues(), {}, {}, {}, openSections = setOf("Appearance"),
    )

    @Test fun theSwitchIsOfferedOnPhones() {
        compose.setContent { DipashTheme(ThemeMode.Obsidian, Accent.Signature) { appearance() } }
        compose.onNodeWithText("Cinema Journal design").assertExists()
    }

    @Test @Config(qualifiers = "w800dp-h1280dp-xhdpi") fun butNotOnTablets() {
        compose.setContent { DipashTheme(ThemeMode.Obsidian, Accent.Signature, wide = true) { appearance() } }
        compose.onNodeWithText("Theme").assertExists()
        compose.onNodeWithText("Cinema Journal design").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w411dp-h1100dp-xxhdpi") fun collectionHasFourTabsWatchingAndSourcesApart() {
        var tab by androidx.compose.runtime.mutableStateOf(com.dipash.app.navigation.CollectionTab.Watching)
        val played = state.continueWatching
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true) {
                androidx.compose.foundation.layout.Column {
                    com.dipash.app.navigation.JournalCollectionTabs(tab) { tab = it }
                    when (tab) {
                        com.dipash.app.navigation.CollectionTab.Passport ->
                            com.dipash.app.feature.passport.PassportContent(com.dipash.app.feature.passport.PassportState(loading = false), PaddingValues(), inline = true) {}
                        else -> com.dipash.app.feature.watch.WatchContent(
                            com.dipash.app.feature.watch.WatchState(played.take(1), played.drop(1)), PaddingValues(bottom = 80.dp), {}, {}, {},
                            sources = listOf(Triple("jellyfin", "Jellyfin", null), Triple("plex", "Plex", null)), playlistCount = 1,
                            section = if (tab == com.dipash.app.navigation.CollectionTab.Sources) com.dipash.app.feature.watch.WatchSection.Sources else com.dipash.app.feature.watch.WatchSection.Played,
                        )
                    }
                }
            }
        }
        listOf("Library", "Watching", "Passport", "Sources").forEach { compose.onNodeWithTag("collectionTab:$it").assertExists() }
        // The four labels fit on one line of a phone.
        val last = compose.onNodeWithTag("collectionTab:Sources").fetchSemanticsNode().boundsInRoot
        val first = compose.onNodeWithTag("collectionTab:Library").fetchSemanticsNode().boundsInRoot
        assertEquals(first.top, last.top, 0.5f)
        assert(last.right <= compose.onRoot().fetchSemanticsNode().boundsInRoot.right)
        compose.onNodeWithText("Continue Watching").assertExists()
        compose.onNodeWithText("Recently Played").assertExists()
        compose.onNodeWithText("Finished, or stopped in the first 30 seconds").assertExists()
        compose.onNodeWithText("Your sources").assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/collection_watching.png")
        compose.onNodeWithTag("collectionTab:Sources").performClick()
        compose.onNodeWithText("Your sources").assertExists()
        compose.onNodeWithText("Open a video").assertExists()
        compose.onNodeWithText("Continue Watching").assertDoesNotExist()
        compose.onNodeWithTag("collectionTab:Passport").performClick()
        compose.onNodeWithText("Stamps", substring = true).assertExists()
        // Inline as a tab: no back arrow or title of its own.
        compose.onNodeWithText("Cinema passport").assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/collection_passport.png")
    }

    @Test fun classicWatchPageKeepsEverythingInItsOrder() {
        val played = state.continueWatching
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature) {
                com.dipash.app.feature.watch.WatchContent(com.dipash.app.feature.watch.WatchState(played.take(1), played.drop(1)), PaddingValues(), {}, {}, {}, sources = listOf(Triple("plex", "Plex", null)))
            }
        }
        compose.onNodeWithText("Your sources").assertExists()
        compose.onNodeWithText("Continue Watching").assertExists()
        compose.onNodeWithText("Finished, or stopped in the first 30 seconds").assertDoesNotExist()
    }

    @Test fun moreLinksOnlyWhereThereIsMore() {
        val opened = mutableListOf<String>()
        val browsed = mutableListOf<com.dipash.app.feature.discover.BrowseSpec>()
        journal { HomeContent(state, PaddingValues(bottom = 80.dp), { opened += it.name }, {}, {}, onBrowse = { browsed += it }) }
        compose.onNodeWithText("READ MORE").assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/home_links.png")
        compose.onNodeWithTag("journalReadStory").performClick()
        assertEquals(listOf(movies[4].name), opened)
        // The curator's shelf is top-rated here, so "Discover more" opens the top-rated catalogue.
        compose.onNodeWithTag("journalHome").performScrollToNode(androidx.compose.ui.test.hasTestTag("journalShelfMore"))
        compose.onNodeWithTag("journalShelfMore").performClick()
        assertEquals("top", browsed.single().kind)
    }

    @Test @Config(qualifiers = "w411dp-h2000dp-xxhdpi") fun synopsisOpensInPlaceAndTheDirectorHasAPage() {
        val people = mutableListOf<Int>()
        val genres = mutableListOf<String>()
        val long = film.copy(overview = film.overview + " Her brother wants the cottage sold before spring; the harbourmaster, who knew her father better than anyone, " +
            "wants the letters burned. Between storms she reads them one by one, and the man who taught her to read the sea becomes a stranger, " +
            "then a friend, then someone she has to forgive. Filmed over a single winter on the northern coast, with the islanders playing themselves.")
        journal {
            com.dipash.app.feature.details.DetailsContent(
                com.dipash.app.feature.details.DetailsState(
                    loading = false,
                    details = com.dipash.app.core.model.TitleDetails(long, "2h 4m", listOf("Ava Stone"), listOf("Mara Quinn"), emptyList(), emptyList(), null),
                    extras = com.dipash.app.core.data.metadata.TmdbExtras(
                        1, crew = listOf(com.dipash.app.core.data.metadata.Person(9, "Mara Quinn", "Director", null)),
                        similar = movies.take(4),
                    ),
                ),
                PaddingValues(bottom = 80.dp), {}, {}, {}, {}, { _, g -> genres += g }, {}, onPerson = { people += it },
            )
        }
        repeat(5) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/film_links_closed.png")
        compose.onNodeWithText("Show complete synopsis").performClick()
        compose.onNodeWithText("Show less").assertExists()
        compose.onNodeWithTag("journalDirector").performClick()
        assertEquals(listOf(9), people)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/film_links.png")
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).onFirst().performScrollToNode(androidx.compose.ui.test.hasTestTag("journalDiscoverMore"))
        compose.onNodeWithTag("journalDiscoverMore").performClick()
        assertEquals(listOf("Drama"), genres)
    }

    @Test fun noSynopsisLinkWhenTheWholeTextFits() {
        journal { filmPage() }
        compose.onNodeWithText("Show complete synopsis").assertDoesNotExist()
    }

    // ---------- Beyond the Frame ----------

    private val frameArticle = com.dipash.app.core.data.metadata.FrameParsing.article(
        com.dipash.app.core.data.metadata.FrameParsing.parseFacts(BeyondTheFrameParsingTest.SPARQL)!!, BeyondTheFrameParsingTest.EXTRACT,
    )

    @Test @Config(qualifiers = "w411dp-h5200dp-xxhdpi") fun beyondTheFrame() {
        val opened = mutableListOf<String>()
        journal {
            com.dipash.app.feature.frame.BeyondTheFrameContent(
                film, com.dipash.app.feature.frame.FrameUi(loading = false, article = frameArticle, links = listOf(
                    com.dipash.app.feature.frame.FrameLink(movies[2], "Also directed by Mara Quinn"),
                    com.dipash.app.feature.frame.FrameLink(movies[5], "Also scored by Jon Vale"),
                )),
                PaddingValues(bottom = 80.dp), {}, { opened += it.name }, {},
            )
        }
        repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        listOf("frameFeature", "frameFacts", "frameQuote", "frameHonours", "frameLinks", "frameCredit").forEach { compose.onNodeWithTag(it).assertExists() }
        compose.onNodeWithText("An interpretation from critics and writers", substring = true).assertExists()
        compose.onNodeWithText("CC BY-SA 4.0", substring = true).assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/beyond_the_frame.png")
        compose.onNodeWithText(movies[2].name).performClick()
        assertEquals(listOf(movies[2].name), opened)
    }

    @Test fun beyondTheFrameSaysSoWhenThereIsTooLittle() {
        val thin = frameArticle.copy(stories = frameArticle.stories.take(1))
        journal { com.dipash.app.feature.frame.BeyondTheFrameContent(film, com.dipash.app.feature.frame.FrameUi(loading = false, article = thin), PaddingValues(), {}, {}, {}) }
        compose.onNodeWithText("There isn't enough reliable material", substring = true).assertExists()
        compose.onNodeWithTag("frameFeature").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w411dp-h1400dp-xxhdpi") fun theTitlePageOffersItOnlyWithMaterial() {
        var frame by androidx.compose.runtime.mutableStateOf<com.dipash.app.core.data.metadata.FrameArticle?>(frameArticle)
        var opened = 0
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true) {
                com.dipash.app.feature.details.DetailsContent(
                    com.dipash.app.feature.details.DetailsState(loading = false, details = com.dipash.app.core.model.TitleDetails(film, "2h 4m", emptyList(), listOf("Mara Quinn"), emptyList(), emptyList(), null)),
                    PaddingValues(), {}, {}, {}, {}, { _, _ -> }, {}, frame = frame, onFrame = { opened++ },
                )
            }
        }
        repeat(5) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/beyond_link.png")
        compose.onNodeWithTag("beyondTheFrameLink").performClick()
        assertEquals(1, opened)
        frame = null
        compose.waitForIdle()
        compose.onNodeWithTag("beyondTheFrameLink").assertDoesNotExist()
    }
}
