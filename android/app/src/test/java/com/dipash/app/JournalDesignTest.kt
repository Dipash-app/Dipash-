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
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.toArgb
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
import org.junit.Assert.assertTrue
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
        HomeFeeds(loading = false, featured = movies.take(3), trendingMovies = movies, trendingSeries = series,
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
        // The day feature is the first banner title (One film tonight replaced Tonight's pick).
        assertEquals(listOf(movies[0].name), watched)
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
        // The day feature is the first banner title (One film tonight replaced Tonight's pick).
        assertEquals(listOf(movies[0].name), opened)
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

    /** A full issue: the sample article with pictures standing in for Commons/Open Library/TMDB images (the sandbox can't reach them). */
    private val richArticle = frameArticle.copy(
        facts = frameArticle.facts.copy(
            places = frameArticle.facts.places.map { it.copy(image = FakeArt.backdrop(61)) } +
                com.dipash.app.core.data.metadata.FramePlace("Stromness harbour", FakeArt.backdrop(62), 58.96, -3.3, "GB", null),
            basedOn = frameArticle.facts.basedOn.map { w -> w.copy(cover = FakeArt.poster("Letters from the Light", 63), authors = w.authors.map { it.copy(image = FakeArt.face(64)) }) },
        ),
    )
    private val richTmdb = com.dipash.app.core.data.metadata.TmdbFrame(
        backdrops = (51..55).map { FakeArt.backdrop(it) }, posters = listOf(film.poster!!),
        companies = listOf(
            com.dipash.app.core.data.metadata.TmdbCompany(7, "North Light Pictures", null),
            com.dipash.app.core.data.metadata.TmdbCompany(8, "Harbour Films", null),
            com.dipash.app.core.data.metadata.TmdbCompany(9, "Screen Scotland", null),
        ),
        budget = 6_100_000, revenue = 31_400_000,
        keywords = listOf("lighthouse", "island", "grief", "letters", "father daughter relationship", "winter", "scotland").mapIndexed { i, k -> com.dipash.app.core.data.metadata.Keyword(i + 1, k) },
        makingOf = listOf(com.dipash.app.core.data.metadata.TmdbMakingOf("ft1", "Making the storm", "Featurette")),
        reviews = listOf(com.dipash.app.core.data.metadata.TmdbReview("Marion", "A patient, generous film that trusts its audience to sit with silence and weather. It is rewarded for it.", "https://www.themoviedb.org/review/1", 8.0)),
        year = 2021,
    )
    private val richExtras = com.dipash.app.core.data.metadata.TmdbExtras(
        tmdbId = 501,
        crew = listOf(
            com.dipash.app.core.data.metadata.Person(9, "Mara Quinn", "Director", FakeArt.face(1)),
            com.dipash.app.core.data.metadata.Person(77, "Jon Vale", "Original Music Composer", FakeArt.face(2)),
            com.dipash.app.core.data.metadata.Person(78, "Lena Ito", "Director of Photography", FakeArt.face(3)),
            com.dipash.app.core.data.metadata.Person(79, "Ruth Moss", "Novel", FakeArt.face(64)),
        ),
        collection = com.dipash.app.core.data.metadata.TitleCollection(3, "The Island Trilogy", FakeArt.backdrop(70), listOf(film, movies[6], movies[7])),
    )
    private val richUi = com.dipash.app.feature.frame.FrameUi(
        loading = false, article = richArticle, tmdb = richTmdb, extras = richExtras,
        ratings = listOf(
            com.dipash.app.core.data.metadata.ExternalRating(com.dipash.app.core.data.metadata.RatingSource.Imdb, 7.6, "7.6"),
            com.dipash.app.core.data.metadata.ExternalRating(com.dipash.app.core.data.metadata.RatingSource.Tomatoes, 94.0, "94%"),
            com.dipash.app.core.data.metadata.ExternalRating(com.dipash.app.core.data.metadata.RatingSource.Metacritic, 82.0, "82"),
        ),
        links = listOf(
            com.dipash.app.feature.frame.FrameLink(movies[2], "Also directed by Mara Quinn"),
            com.dipash.app.feature.frame.FrameLink(movies[5], "Also scored by Jon Vale"),
        ),
    )

    // ---------- Cinema Journal phase 1 ----------

    private val richSignature = com.dipash.app.core.data.metadata.DirectorSignature(
        id = 9, name = "Mara Quinn",
        films = listOf(movies[1].copy(year = "2009"), movies[4].copy(year = "2013"), movies[5].copy(year = "2017"), film.copy(id = "tmdb:movie:501", year = "2021")),
        firstYear = 2009, lastYear = 2021,
        genres = listOf("Drama" to 4, "Mystery" to 2, "Romance" to 1),
        keywords = listOf("island" to 3, "grief" to 3, "letters" to 2, "the sea" to 2),
        collaborators = listOf(
            com.dipash.app.core.data.metadata.Collaborator(77, "Jon Vale", "Music", FakeArt.face(2), 4),
            com.dipash.app.core.data.metadata.Collaborator(31, "Ava Stone", "Actor", FakeArt.face(5), 3),
            com.dipash.app.core.data.metadata.Collaborator(78, "Lena Ito", "Cinematography", FakeArt.face(3), 3),
            com.dipash.app.core.data.metadata.Collaborator(32, "Noah Brandt", "Actor", null, 2),
        ),
        averageRating = 7.4, stills = listOf(FakeArt.backdrop(81), FakeArt.backdrop(82), FakeArt.backdrop(83)),
    )
    private val phaseOneUi = richUi.copy(
        watched = true, signature = richSignature,
        article = richArticle.copy(
            ending = com.dipash.app.core.data.metadata.FrameStory(
                com.dipash.app.core.data.metadata.FrameCategory.Legacy, "Plot",
                "On the last night before the ferry stops for winter, Mara climbs the tower and reads the final letter aloud, the one addressed to her. " +
                    "It tells her that her father chose the island over the family on the mainland, and that he never stopped writing to the daughter he left behind.\n" +
                    "In the morning she does not take the ferry. The film ends with the lamp turning over the empty harbour, the letters sealed again in the cottage wall.",
                "Plot",
            ),
            sequel = com.dipash.app.core.data.metadata.FrameStory(
                com.dipash.app.core.data.metadata.FrameCategory.Legacy, "Sequel",
                "A sequel, The Long Shore, was announced in 2022 with Quinn returning to write and direct. It follows Mara's brother on the mainland, and was released in May 2024 to warmer reviews than the first film.",
                "Sequel",
            ),
        ),
        extras = richExtras.copy(
            releases = listOf(
                com.dipash.app.core.data.metadata.TmdbRelease("IT", 1, "2021-09-03", "Venice Film Festival"),
                com.dipash.app.core.data.metadata.TmdbRelease("GB", 3, "2021-10-22", null),
            ),
        ),
    )

    /** Each new Beyond the Frame block, a stretch at a time (with the reading line, chapter numbers and the photo moment). */
    private fun phaseOneIn(palette: com.dipash.app.core.data.settings.JournalPalette, shot: String) {
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true, journalPalette = palette) {
                com.dipash.app.feature.frame.BeyondTheFrameContent(film, phaseOneUi, PaddingValues(bottom = 80.dp), {}, {}, {})
            }
        }
        repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        fun shoot(key: String, name: String, before: () -> Unit = {}) {
            compose.onNodeWithTag("beyondTheFrame").performScrollToKey(key)
            before()
            repeat(4) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/${shot}_$name.png")
        }
        shoot("signature", "signature")
        shoot("timeline", "timeline") {
            compose.onAllNodesWithText("Filming begins").onFirst().performClick()
        }
        shoot("quote", "photo_moment")
        shoot("after", "after_the_credits_warning")
        shoot("after", "after_the_credits") {
            compose.onNodeWithTag("frameReveal").performClick()
        }
    }

    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun phaseOneInk() {
        phaseOneIn(com.dipash.app.core.data.settings.JournalPalette.Ink, "phase1_ink")
        compose.onNodeWithText("INTERPRETATION · THEMES", substring = true).assertExists()
        compose.onNodeWithTag("frameProgress").assertExists()
    }

    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun phaseOnePaper() = phaseOneIn(com.dipash.app.core.data.settings.JournalPalette.Paper, "phase1_paper")

    @Test @Config(qualifiers = "w411dp-h9000dp-xxhdpi") fun phaseOneBlocksOpenRealThingsAndChaptersAreNumbered() {
        val people = mutableListOf<Int>()
        val opened = mutableListOf<Title>()
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true) {
                com.dipash.app.feature.frame.BeyondTheFrameContent(film, phaseOneUi, PaddingValues(), {}, { opened += it }, {}, onPerson = { people += it })
            }
        }
        repeat(5) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onNodeWithText("01 / HOW IT WAS MADE").assertExists()
        compose.onNodeWithText("Quinn's 4th film · mostly drama and mystery · since 2009").assertExists()
        compose.onNodeWithText("2009–21").assertExists()
        compose.onNodeWithText("MUSIC\n4 FILMS", useUnmergedTree = true).performClick()
        assertEquals(listOf(77), people)
        compose.onNodeWithTag("beyondTheFrame").performScrollToNode(androidx.compose.ui.test.hasTestTag("frameReveal"))
        compose.onNodeWithTag("frameReveal").performClick()
        compose.onNodeWithTag("frameAfterOpen").assertExists()
        compose.onNodeWithTag("beyondTheFrame").performScrollToNode(androidx.compose.ui.test.hasTestTag("frameConnection"))
        compose.onNodeWithTag("frameConnection", useUnmergedTree = true).performClick()
        assertEquals("tmdb:movie:502", opened.last().id)
        compose.onNodeWithText("Part 1 of 3 in The Island Trilogy").assertDoesNotExist()
    }

    @Test fun withoutAWatchAfterTheCreditsStaysShut() {
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true) {
                com.dipash.app.feature.frame.BeyondTheFrameContent(film, phaseOneUi.copy(watched = false), PaddingValues(), {}, {}, {})
            }
        }
        compose.onNodeWithTag("beyondTheFrame").performScrollToNode(androidx.compose.ui.test.hasTestTag("frameAfterLocked"))
        compose.onNodeWithTag("frameReveal").assertDoesNotExist()
        compose.onNodeWithTag("frameAfterOpen").assertDoesNotExist()
    }

    private val beforeYouWatch = com.dipash.app.core.data.metadata.BeforeYouWatch.build(
        film, "2h 4m",
        richExtras.copy(
            certification = com.dipash.app.core.data.metadata.ContentRating("15", "GB", listOf("strong language", "suicide references")),
            keywords = richTmdb.keywords.take(4), originalLanguage = "en",
            collection = richExtras.collection!!.copy(parts = listOf(movies[6], film, movies[7])),
        ),
        richUi.ratings, richArticle, richSignature, java.time.LocalTime.of(20, 38),
    )

    private fun beforeYouWatchIn(palette: com.dipash.app.core.data.settings.JournalPalette, shot: String, opened: MutableList<Title> = mutableListOf()) {
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true, journalPalette = palette) {
                com.dipash.app.feature.details.DetailsContent(
                    com.dipash.app.feature.details.DetailsState(
                        loading = false,
                        details = com.dipash.app.core.model.TitleDetails(film, "2h 4m", listOf("Ava Stone"), listOf("Mara Quinn"), emptyList(), emptyList(), null),
                        extras = richExtras, ratings = richUi.ratings,
                    ),
                    PaddingValues(bottom = 80.dp), {}, {}, {}, {}, { _, _ -> }, {}, onOpen = { opened += it },
                    frame = richArticle, beforeYouWatch = beforeYouWatch,
                )
            }
        }
        repeat(5) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).onFirst().performScrollToNode(androidx.compose.ui.test.hasTestTag("beyondTheFrameLink"))
        repeat(4) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/${shot}.png")
    }

    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun beforeYouWatchInk() {
        val opened = mutableListOf<Title>()
        beforeYouWatchIn(com.dipash.app.core.data.settings.JournalPalette.Ink, "before_you_watch_ink", opened)
        compose.onNodeWithText("2 h 4 min · over around 10:42 pm if you start now").assertExists()
        compose.onNodeWithText("Part 2 of 3 in The Island Trilogy").assertExists()
        compose.onNodeWithTag("journalStartWith", useUnmergedTree = true).performClick()
        assertEquals(listOf(movies[6]), opened)
    }

    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun beforeYouWatchPaper() = beforeYouWatchIn(com.dipash.app.core.data.settings.JournalPalette.Paper, "before_you_watch_paper")

    private fun frameIn(palette: com.dipash.app.core.data.settings.JournalPalette, mode: ThemeMode = ThemeMode.Obsidian, accent: Accent = Accent.Signature, shot: String) {
        compose.setContent {
            DipashTheme(mode, accent, journal = true, journalPalette = palette) {
                com.dipash.app.feature.frame.BeyondTheFrameContent(film, richUi, PaddingValues(bottom = 80.dp), {}, {}, {})
            }
        }
        repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        // A phone-wide page is too tall for one picture, so it's taken a stretch at a time from each section's top.
        listOf("hero", "money", "sound", "book", "world", "timeline", "quote", "verdict", "honours", "companies").forEachIndexed { i, key ->
            compose.onNodeWithTag("beyondTheFrame").performScrollToKey(key)
            repeat(3) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/${shot}_$i.png")
        }
    }

    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun beyondTheFrameInk() {
        frameIn(com.dipash.app.core.data.settings.JournalPalette.Ink, shot = "beyond_the_frame_ink")
        listOf("frameFeature", "frameMoney", "framePeople", "frameSound", "frameAlbum", "frameBook", "frameWorld", "frameMaking", "frameQuote",
            "frameVerdict", "frameReview", "frameHonours", "frameCollection", "frameCompanies", "frameKeywords", "frameLinks", "frameCredit").forEach {
            compose.onNodeWithTag("beyondTheFrame").performScrollToNode(androidx.compose.ui.test.hasTestTag(it))
            compose.onNodeWithTag(it).assertExists()
        }
        compose.onNodeWithText("not endorsed or certified by TMDB", substring = true).assertExists()
        compose.onNodeWithTag("beyondTheFrame").performScrollToNode(androidx.compose.ui.test.hasText("×5.1", substring = true))
        // Interpretations can spoil the ending: with After the Credits they wait there, shut until the film is watched.
        compose.onNodeWithTag("beyondTheFrame").performScrollToNode(androidx.compose.ui.test.hasTestTag("frameAfterLocked"))
        compose.onNodeWithTag("frameReveal").assertDoesNotExist()
        compose.onNodeWithText("An interpretation from critics and writers", substring = true).assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun beyondTheFramePaper() = frameIn(com.dipash.app.core.data.settings.JournalPalette.Paper, shot = "beyond_the_frame_paper")

    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun beyondTheFrameNoir() = frameIn(com.dipash.app.core.data.settings.JournalPalette.Noir, shot = "beyond_the_frame_noir")

    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun beyondTheFrameInYourLightTheme() =
        frameIn(com.dipash.app.core.data.settings.JournalPalette.Yours, ThemeMode.Lumiere, Accent.entries.last(), shot = "beyond_the_frame_yours_lumiere")

    @Test @Config(qualifiers = "w411dp-h9000dp-xxhdpi") fun everythingOnThePageOpensSomethingReal() {
        val urls = mutableListOf<String>()
        val people = mutableListOf<Int>()
        val browsed = mutableListOf<com.dipash.app.feature.discover.BrowseSpec>()
        val opened = mutableListOf<String>()
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true) {
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalUriHandler provides object : androidx.compose.ui.platform.UriHandler {
                    override fun openUri(uri: String) { urls += uri }
                }) {
                    com.dipash.app.feature.frame.BeyondTheFrameContent(film, richUi, PaddingValues(), {}, { opened += it.name }, {}, onPerson = { people += it }, onBrowse = { browsed += it })
                }
            }
        }
        repeat(5) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        // The lead story opens in place, and its source is its exact Wikipedia section.
        compose.onAllNodesWithText("Full story", substring = true).onFirst().performClick()
        compose.onNodeWithText("Wikipedia · Development", substring = true).performClick()
        assertEquals("https://en.wikipedia.org/wiki/The_Quiet_Year_(film)#Development", urls.last())
        compose.onNodeWithTag("frameEarners").performClick()
        assertEquals(com.dipash.app.feature.discover.BrowseSpec(TitleType.Movie, "earners", "2021"), browsed.last())
        compose.onNodeWithText("Lena Ito").performClick()
        assertEquals(78, people.last())
        compose.onNodeWithTag("frameAlbum").performClick()
        assertTrue(urls.last().startsWith("https://musicbrainz.org/release-group/"))
        // No exact album known in the sample: Spotify's own search address, and the label says it's a search.
        compose.onNodeWithText("Spotify (search)", substring = true).performClick()
        assertEquals("spotify:search:The%20Quiet%20Year%20%28Original%20Score%29", urls.last())
        compose.onNodeWithText("Letters from the Light").performClick()
        assertEquals("https://openlibrary.org/works/OL123W", urls.last())
        compose.onAllNodes(androidx.compose.ui.test.hasTestTag("framePlace")).onFirst().performClick()
        assertTrue(urls.last().startsWith("geo:59.0,-3.0"))
        compose.onNodeWithText("Making the storm").performClick()
        assertEquals("https://www.youtube.com/watch?v=ft1", urls.last())
        compose.onNodeWithTag("beyondTheFrame").performScrollToNode(androidx.compose.ui.test.hasText("BAFTA Award for Outstanding Debut"))
        compose.onNodeWithText("BAFTA Award for Outstanding Debut").performClick()
        assertEquals("https://en.wikipedia.org/wiki/75th_British_Academy_Film_Awards", urls.last())
        compose.onAllNodes(androidx.compose.ui.test.hasTestTag("frameCompany")).onFirst().performClick()
        assertEquals(com.dipash.app.feature.discover.BrowseSpec(TitleType.Movie, "company", "7|North Light Pictures"), browsed.last())
        compose.onNodeWithText("lighthouse").performClick()
        assertEquals(com.dipash.app.feature.discover.BrowseSpec(TitleType.Movie, "keyword", "1|lighthouse"), browsed.last())
        compose.onNodeWithText(movies[6].name).performClick()
        assertEquals(listOf(movies[6].name), opened)
    }

    @Test fun journalColoursHaveTwoOwnPalettesAndYourTheme() {
        val pal = com.dipash.app.core.data.settings.JournalPalette.entries
        assertEquals(listOf("Ink", "Paper", "Noir", "Yours"), pal.map { it.name })
        assertEquals(com.dipash.app.core.data.settings.JournalPalette.Ink, com.dipash.app.core.data.settings.JournalPalette.from(null))
        assertEquals(false, com.dipash.app.core.design.journalPaletteFor(com.dipash.app.core.data.settings.JournalPalette.Paper)!!.dark)
        assertEquals(null, com.dipash.app.core.design.journalPaletteFor(com.dipash.app.core.data.settings.JournalPalette.Yours))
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

    @Test @Config(qualifiers = "w411dp-h2000dp-xhdpi") fun aComposerWithoutAPhotoGetsInitialsNotAnEmptyCircle() {
        val noPhoto = richUi.copy(extras = null, composer = com.dipash.app.core.data.metadata.Person(2, "Dario Marianelli", "Music", null))
        journal { com.dipash.app.feature.frame.BeyondTheFrameContent(film, noPhoto, PaddingValues(), {}, {}, {}) }
        compose.onNodeWithTag("beyondTheFrame").performScrollToNode(androidx.compose.ui.test.hasTestTag("frameSound"))
        compose.onNodeWithText("DM", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Dario Marianelli", useUnmergedTree = true).assertExists()
    }

    // ---------- The artwork glow on the Journal title page ----------

    /** A saturated blue-teal cover, like the owner's (deep blue sky over teal water). */
    private val blueCover: String by lazy {
        val w = 1280; val h = 720
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0xFF0B3D91.toInt(), 0xFF1478C8.toInt(), 0xFF0E8C8C.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
        }
        cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        val f = java.io.File(System.getProperty("java.io.tmpdir"), "blue-cover.png")
        f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        android.net.Uri.fromFile(f).toString()
    }

    private fun titlePageIn(palette: com.dipash.app.core.data.settings.JournalPalette) {
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = true, journalPalette = palette) {
                com.dipash.app.feature.details.DetailsContent(
                    com.dipash.app.feature.details.DetailsState(loading = false, details = com.dipash.app.core.model.TitleDetails(
                        film.copy(name = "The Deep Blue", background = blueCover), "2h 4m", listOf("Ava Stone"), listOf("Mara Quinn"), emptyList(), emptyList(), null)),
                    PaddingValues(), {}, {}, {}, {}, { _, _ -> }, {},
                )
            }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
    }

    /** The page colour well below the picture (behind the story), where the owner saw plain paper. */
    private fun pageSample(path: String): Int {
        // Always written (forced record), so the pixels can be read back with or without -Proborazzi.test.record.
        // (captureToImage would wait forever: the glow keeps drawing.)
        compose.onRoot().captureRoboImage(path, roborazziOptions = com.github.takahirom.roborazzi.RoborazziOptions(taskType = com.github.takahirom.roborazzi.RoborazziTaskType.Record))
        val b = android.graphics.BitmapFactory.decodeFile(path) ?: error("no screenshot at $path")
        return b.getPixel((b.width * 0.93f).toInt(), (b.height * 0.42f).toInt()) and 0xFFFFFF
    }

    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun theTitlePageGlowsInTheCoversColourOnPaper() {
        titlePageIn(com.dipash.app.core.data.settings.JournalPalette.Paper)
        val p = pageSample("build/outputs/roborazzi/journal/glow_title_paper.png")
        val r = p shr 16 and 0xFF; val g = p shr 8 and 0xFF; val bl = p and 0xFF
        // Paper is warm (red above blue); under a blue cover the page has to lean visibly blue.
        assertTrue("page colour #${Integer.toHexString(p)} isn't tinted by the cover", bl > r + 6)
        assertTrue(g > 0)
    }

    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun theTitlePageGlowsInInkAndDrifts() {
        titlePageIn(com.dipash.app.core.data.settings.JournalPalette.Ink)
        val before = pageSample("build/outputs/roborazzi/journal/glow_title_ink.png")
        val r = before shr 16 and 0xFF; val bl = before and 0xFF
        assertTrue("page colour #${Integer.toHexString(before)} isn't tinted by the cover", bl > r + 10)
        // Left alone, the light drifts: the same spot changes colour over a few seconds (10 frames a second).
        repeat(60) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        assertTrue("the glow didn't move", pageSample("build/tmp/glow_ink_later.png") != before)
    }

    // ---------- Your scenes: split covers ----------

    private val sceneMoments = listOf(
        com.dipash.app.core.data.moments.Moment(id = "m1", key = "tt0000005", title = "The Quiet Year", uri = "x", origin = "o", positionMs = 6_130_000, line = "You kept every one of them."),
        com.dipash.app.core.data.moments.Moment(id = "m2", key = "tt0000002:1:2", title = "Northern Lights · S1 E2 · The Signal", uri = "x", origin = "o", positionMs = 1_083_000, line = "Turn the radio off. Now."),
        com.dipash.app.core.data.moments.Moment(id = "m3", key = "file:///x.mkv", title = "Holiday 2024", uri = "x", origin = "o", positionMs = 75_000, note = "The harbour at dusk"),
    )
    private val sceneUi = com.dipash.app.feature.home.ScenesUi(
        moments = sceneMoments,
        picture = { id -> java.io.File(java.net.URI(FakeArt.thumb(id.hashCode() and 15))) },
        poster = { m -> if (m.imdbId != null) FakeArt.poster(m.displayName, m.displayName.length) else null },
    )

    @Test @Config(qualifiers = "w411dp-h1400dp-xhdpi") fun yourScenesSplitCoversInEveryJournalColour() {
        var palette by androidx.compose.runtime.mutableStateOf(com.dipash.app.core.data.settings.JournalPalette.Ink)
        var mode by androidx.compose.runtime.mutableStateOf(ThemeMode.Obsidian)
        compose.setContent {
            DipashTheme(mode, Accent.Signature, journal = true, journalPalette = palette) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)) {
                    com.dipash.app.feature.home.YourScenesRow(sceneUi, androidx.compose.ui.Modifier.padding(top = 24.dp))
                }
            }
        }
        val shots = listOf(
            Triple(com.dipash.app.core.data.settings.JournalPalette.Ink, ThemeMode.Obsidian, "ink"),
            Triple(com.dipash.app.core.data.settings.JournalPalette.Paper, ThemeMode.Obsidian, "paper"),
            Triple(com.dipash.app.core.data.settings.JournalPalette.Noir, ThemeMode.Obsidian, "noir"),
            Triple(com.dipash.app.core.data.settings.JournalPalette.Yours, ThemeMode.Lumiere, "yours_lumiere"),
        )
        shots.forEach { (p, md, name) ->
            palette = p; mode = md
            repeat(5) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
            compose.onAllNodes(androidx.compose.ui.test.hasTestTag("sceneCover"), useUnmergedTree = true).onFirst().assertExists()
            compose.onNodeWithText("1:42:10", useUnmergedTree = true).assertExists()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/scenes_$name.png")
        }
    }

    @Test fun theClassicHomeUsesTheSameSplitCover() {
        compose.setContent { DipashTheme(ThemeMode.Obsidian, Accent.Signature) { com.dipash.app.feature.home.YourScenesRow(sceneUi) } }
        compose.onAllNodes(androidx.compose.ui.test.hasTestTag("sceneCover"), useUnmergedTree = true).onFirst().assertExists()
        compose.onNodeWithText("“You kept every one of them.”", useUnmergedTree = true).assertExists()
    }

    // ---------- "Your theme": the Journal in the user's own theme (owner: "themes doesnt change anything") ----------

    /** Ink's own page colours: under "Your theme" none of them may be left on screen. */
    private val inkColours = com.dipash.app.core.design.Palettes.Journal.let { listOf(it.background, it.surface, it.elevated, it.floating) }.map { it.toArgb() }.toSet()

    private fun assertNoInk(what: String) {
        val root = (compose as androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>).activity.window.decorView
        val px = android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnIdle { root.draw(android.graphics.Canvas(px)) }
        val all = IntArray(px.width * px.height).also { px.getPixels(it, 0, px.width, 0, 0, px.width, px.height) }
        val ink = all.count { it in inkColours }
        // Pictures are drawn on the spot and could share a colour by chance; the page and cards would be thousands.
        assert(ink < all.size / 1000) { "$what: $ink pixels still in Ink's colours" }
    }

    private fun yours(look: com.dipash.app.core.design.Look, accent: Accent, content: @Composable () -> Unit) = compose.setContent {
        DipashTheme(look.legacy(), accent, journal = true, journalPalette = com.dipash.app.core.data.settings.JournalPalette.Yours, look = look) { content() }
    }

    private fun settleShots() = repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }

    private fun journalInYourTheme(look: com.dipash.app.core.design.Look, accent: Accent, shot: String) {
        yours(look, accent) {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) { HomeContent(state, PaddingValues(bottom = 8.dp), {}, {}, {}) }
                JournalBar("home") {}
            }
        }
        settleShots()
        assertNoInk("$shot home")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/yours_${shot}_home.png")
    }

    private fun titleInYourTheme(look: com.dipash.app.core.design.Look, accent: Accent, shot: String) {
        yours(look, accent) { filmPage() }
        settleShots()
        assertNoInk("$shot title page")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/yours_${shot}_film.png")
    }

    private fun frameInYourTheme(look: com.dipash.app.core.design.Look, accent: Accent, shot: String) {
        yours(look, accent) { com.dipash.app.feature.frame.BeyondTheFrameContent(film, richUi, PaddingValues(bottom = 80.dp), {}, {}, {}) }
        settleShots()
        listOf("hero", "sound", "verdict").forEach { key ->
            compose.onNodeWithTag("beyondTheFrame").performScrollToKey(key)
            repeat(3) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
            assertNoInk("$shot Beyond the Frame ($key)")
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal/yours_${shot}_frame.png")
    }

    @Test @Config(qualifiers = "w411dp-h1400dp-xhdpi") fun yourThemeForestDark() =
        journalInYourTheme(com.dipash.app.core.design.Look(com.dipash.app.core.design.LookMode.Dark, com.dipash.app.core.design.AppPalette.Forest), Accent.Signature, "forest")

    @Test @Config(qualifiers = "w411dp-h1400dp-xhdpi") fun yourThemeVioletDark() =
        journalInYourTheme(com.dipash.app.core.design.Look(com.dipash.app.core.design.LookMode.Dark, com.dipash.app.core.design.AppPalette.Violet), Accent.Signature, "violet")

    @Test @Config(qualifiers = "w411dp-h1400dp-xhdpi") fun yourThemeBlossomLight() =
        journalInYourTheme(com.dipash.app.core.design.Look(com.dipash.app.core.design.LookMode.Light, com.dipash.app.core.design.AppPalette.Obsidian, com.dipash.app.core.design.AppPalette.Blossom), Accent.Signature, "blossom")

    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun yourThemeTitleDark() = titleInYourTheme(com.dipash.app.core.design.Look(com.dipash.app.core.design.LookMode.Dark, com.dipash.app.core.design.AppPalette.Forest), Accent.Signature, "forest")
    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun yourThemeFrameDark() = frameInYourTheme(com.dipash.app.core.design.Look(com.dipash.app.core.design.LookMode.Dark, com.dipash.app.core.design.AppPalette.Forest), Accent.Signature, "forest")

    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun yourThemeTitleLight() = titleInYourTheme(com.dipash.app.core.design.Look(com.dipash.app.core.design.LookMode.Light, com.dipash.app.core.design.AppPalette.Obsidian, com.dipash.app.core.design.AppPalette.Blossom), Accent.Signature, "blossom")
    @Test @Config(qualifiers = "w411dp-h1300dp-xhdpi") fun yourThemeFrameLight() = frameInYourTheme(com.dipash.app.core.design.Look(com.dipash.app.core.design.LookMode.Light, com.dipash.app.core.design.AppPalette.Obsidian, com.dipash.app.core.design.AppPalette.Blossom), Accent.Signature, "blossom")
}
