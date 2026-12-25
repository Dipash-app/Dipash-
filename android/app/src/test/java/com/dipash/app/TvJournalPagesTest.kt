package com.dipash.app

import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.focusable
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.metadata.BeforeYouWatch
import com.dipash.app.core.data.metadata.Collaborator
import com.dipash.app.core.data.metadata.ContentRating
import com.dipash.app.core.data.metadata.DirectorSignature
import com.dipash.app.core.data.metadata.ExternalRating
import com.dipash.app.core.data.metadata.FrameArticle
import com.dipash.app.core.data.metadata.FrameCategory
import com.dipash.app.core.data.metadata.FrameParsing
import com.dipash.app.core.data.metadata.FramePlace
import com.dipash.app.core.data.metadata.FrameStory
import com.dipash.app.core.data.metadata.FrameTopic
import com.dipash.app.core.data.metadata.Keyword
import com.dipash.app.core.data.metadata.Person
import com.dipash.app.core.data.metadata.RabbitDoor
import com.dipash.app.core.data.metadata.RabbitNode
import com.dipash.app.core.data.metadata.RabbitStep
import com.dipash.app.core.data.metadata.RatingSource
import com.dipash.app.core.data.metadata.TitleCollection
import com.dipash.app.core.data.metadata.TmdbCompany
import com.dipash.app.core.data.metadata.TmdbExtras
import com.dipash.app.core.data.metadata.TmdbFrame
import com.dipash.app.core.data.metadata.TmdbRelease
import com.dipash.app.core.data.metadata.TmdbReview
import com.dipash.app.core.data.playback.NextUp
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.Episode
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.details.DetailsState
import com.dipash.app.feature.discover.BrowseSpec
import com.dipash.app.feature.frame.FrameLink
import com.dipash.app.feature.frame.FrameUi
import com.dipash.app.feature.tv.TvBeyondTheFrame
import com.dipash.app.feature.tv.TvDetails
import com.dipash.app.feature.tv.TvRabbitHole
import com.dipash.app.feature.universe.RabbitUi
import com.dipash.app.feature.universe.Universe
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

/**
 * Cinema Journal on TV, stage 2: the title page's Journal branch, Beyond the Frame and the Rabbit Hole, at 1920 × 1080,
 * driven with the remote. Off, the classic TV title page is unchanged.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TvJournalPagesTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Before fun warmUpNativeGraphics() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    // ---------- data (made up for tests; pictures drawn on the spot) ----------

    private val names = listOf("The Long Night", "Northern Lights", "Paper Moons", "Glass City", "The Quiet Year", "Salt & Silver", "Echoes", "A Field in Winter", "Harbour Lights", "The Cartographer")
    private fun film(i: Int, year: Int = 2008 + i) = Title(
        "tt000000$i", TitleType.Movie, names[i % names.size], FakeArt.poster(names[i % names.size], i), FakeArt.backdrop(i), year = year.toString(), rating = 7.4,
        genres = listOf("Drama"), overview = "A lighthouse keeper's daughter finds letters hidden in the walls.",
    )
    private val movies = (1..9).map { film(it) }
    private val story = "On a winter island off the Scottish coast, a lighthouse keeper's daughter finds letters hidden in the walls of the cottage. " +
        "With them comes a version of her father she never knew, and a choice he made that the island has kept quiet for thirty years. " +
        "As the last ferry of the season approaches, she has to decide whether to stay and finish reading, or leave with what she already knows."
    private val quiet = Title(
        "tt0000104", TitleType.Movie, "The Quiet Year", FakeArt.poster("The Quiet Year", 4), FakeArt.backdrop(4), year = "2021", rating = 7.6,
        genres = listOf("Drama", "Mystery"), overview = story,
    )
    private val crew = listOf(
        Person(9, "Mara Quinn", "Director", FakeArt.face(1)),
        Person(77, "Jon Vale", "Original Music Composer", FakeArt.face(2)),
        Person(78, "Lena Ito", "Director of Photography", FakeArt.face(3)),
        Person(79, "Ruth Moss", "Novel", FakeArt.face(64)),
    )
    private val cast = listOf("Ava Stone", "Noah Brandt", "Ines Varga", "Tom Hale").mapIndexed { i, n -> Person(100 + i, n, listOf("Mara", "Ewan", "Kirsty", "The Keeper")[i], FakeArt.face(10 + i)) }
    private val collection = TitleCollection(3, "The Island Trilogy", FakeArt.backdrop(70), listOf(quiet.copy(id = "tmdb:movie:501"), movies[6], movies[7]))
    private val extras = TmdbExtras(
        tmdbId = 501, cast = cast, crew = crew, rating = 7.6, collection = collection,
        certification = ContentRating("12A", "GB", listOf("Moderate threat")),
        recommendations = movies.take(6),
        releases = listOf(TmdbRelease("IT", 1, "2021-09-03", "Venice Film Festival"), TmdbRelease("GB", 3, "2021-10-22", null)),
    )
    private val movieState = DetailsState(
        loading = false,
        details = TitleDetails(quiet, "2h 4m", cast.map { it.name }, listOf("Mara Quinn"), listOf("Ruth Moss"), emptyList(), null),
        extras = extras,
        ratings = listOf(ExternalRating(RatingSource.Imdb, 7.6, "7.6"), ExternalRating(RatingSource.Tomatoes, 94.0, "94%")),
        universe = Universe.build(collection, emptyMap(), emptySet(), setOf("tmdb:movie:501"), 2026),
    )
    private val show = Title("tt0000202", TitleType.Series, "Harbour Lights", FakeArt.poster("Harbour Lights", 8), FakeArt.backdrop(8), year = "2021", rating = 8.3, genres = listOf("Crime", "Drama"), overview = story)
    private val episodes = (1..6).map { Episode("tt0000202:1:$it", 1, it, listOf("Pilot", "The Tide", "Lantern", "Cold Water", "Two Shores", "Ash")[it - 1], "Elena returns to the harbour as the first storm of winter arrives.", FakeArt.thumb(it), "2021-0${it}-01") } +
        (1..3).map { Episode("tt0000202:2:$it", 2, it, "Chapter $it", "A new keeper arrives.", FakeArt.thumb(it + 10), "2023-01-0$it") }
    private val showState = DetailsState(
        loading = false,
        details = TitleDetails(show, "52 min", cast.map { it.name }, listOf("Mara Quinn"), emptyList(), episodes, null),
        extras = TmdbExtras(tmdbId = 2, cast = cast, crew = crew.take(1), rating = 8.1),
        watched = setOf(1 to 1, 1 to 2),
        nextUp = NextUp.Pick(episodes[2], resume = true),
    )

    private val frameArticle = FrameParsing.article(FrameParsing.parseFacts(BeyondTheFrameParsingTest.SPARQL)!!, BeyondTheFrameParsingTest.EXTRACT)
    private val richArticle = frameArticle.copy(
        facts = frameArticle.facts.copy(
            places = frameArticle.facts.places.map { it.copy(image = FakeArt.backdrop(61)) } + FramePlace("Stromness harbour", FakeArt.backdrop(62), 58.96, -3.3, "GB", "https://en.wikipedia.org/wiki/Stromness"),
            basedOn = frameArticle.facts.basedOn.map { w -> w.copy(cover = FakeArt.poster("Letters from the Light", 63), authors = w.authors.map { it.copy(image = FakeArt.face(64), tmdbId = 79) }) },
        ),
        ending = FrameStory(
            FrameCategory.Legacy, "Plot",
            "On the last night before the ferry stops for winter, Mara climbs the tower and reads the final letter aloud, the one addressed to her. " +
                "It tells her that her father chose the island over the family on the mainland.\nIn the morning she does not take the ferry.",
            "Plot",
        ),
    )
    private val thinArticle = FrameArticle("The Quiet Year (film)", "https://en.wikipedia.org/wiki/The_Quiet_Year", frameArticle.stories.take(1), null, com.dipash.app.core.data.metadata.FrameFacts())
    private val signature = DirectorSignature(
        id = 9, name = "Mara Quinn",
        films = listOf(movies[1].copy(year = "2009"), movies[4].copy(year = "2013"), movies[5].copy(year = "2017"), quiet.copy(id = "tmdb:movie:501")),
        firstYear = 2009, lastYear = 2021,
        genres = listOf("Drama" to 4, "Mystery" to 2, "Romance" to 1),
        keywords = listOf("island" to 3, "grief" to 3, "letters" to 2, "the sea" to 2),
        collaborators = listOf(Collaborator(77, "Jon Vale", "Music", FakeArt.face(2), 4), Collaborator(31, "Ava Stone", "Actor", FakeArt.face(5), 3)),
        averageRating = 7.4, stills = listOf(FakeArt.backdrop(81), FakeArt.backdrop(82), FakeArt.backdrop(83)),
    )
    private val tmdbFrame = TmdbFrame(
        backdrops = (51..56).map { FakeArt.backdrop(it) }, posters = listOf(quiet.poster!!),
        companies = listOf(TmdbCompany(7, "North Light Pictures", null), TmdbCompany(8, "Harbour Films", null)),
        budget = 6_100_000, revenue = 31_400_000,
        keywords = listOf("lighthouse", "island", "grief", "letters").mapIndexed { i, k -> Keyword(i + 1, k) },
        makingOf = listOf(com.dipash.app.core.data.metadata.TmdbMakingOf("ft1", "Making the storm", "Featurette")),
        reviews = listOf(TmdbReview("Marion", "A patient, generous film that trusts its audience to sit with silence and weather. It is rewarded for it.", "https://www.themoviedb.org/review/1", 8.0)),
        year = 2021,
    )
    private fun frameUi(watched: Boolean) = FrameUi(
        loading = false, article = richArticle, tmdb = tmdbFrame, extras = extras, ratings = movieState.ratings,
        links = listOf(FrameLink(movies[2], "Also directed by Mara Quinn"), FrameLink(movies[5], "Also scored by Jon Vale")),
        signature = signature, watched = watched,
    )
    private val before = BeforeYouWatch.build(quiet, "2h 4m", extras, movieState.ratings, richArticle, signature, java.time.LocalTime.of(20, 38))

    // ---------- recording ----------

    private val played = mutableListOf<String>()
    private val sources = mutableListOf<String>()
    private val opened = mutableListOf<String>()
    private val persons = mutableListOf<Int>()
    private val browsed = mutableListOf<BrowseSpec>()
    private val urls = mutableListOf<String>()
    private var frames = 0
    private var rabbits = 0

    private fun tv(journal: Boolean, palette: JournalPalette = JournalPalette.Ink, content: @Composable () -> Unit) = compose.setContent {
        DipashTheme(ThemeMode.Obsidian, Accent.Signature, tv = true, journal = journal, journalPalette = palette) {
            CompositionLocalProvider(LocalTv provides true, androidx.compose.ui.platform.LocalUriHandler provides object : androidx.compose.ui.platform.UriHandler {
                override fun openUri(uri: String) { urls += uri }
            }) { content() }
        }
    }

    private fun title(state: DetailsState, journal: Boolean, frame: FrameArticle? = richArticle, b: BeforeYouWatch? = before, palette: JournalPalette = JournalPalette.Ink, watched: Boolean = false) = tv(journal, palette) {
        TvDetails(
            state, onRetry = {}, onPlay = { played += it.videoId }, onSources = { sources += it.videoId },
            onToggleWatchlist = {}, onToggleFavourite = {}, onTrailer = { urls += it }, onPerson = { persons += it },
            onOpen = { opened += it.name }, onToggleWatched = {},
            frame = frame, onFrame = { frames++ }, frameWatched = watched, beforeYouWatch = b, onRabbitHole = { rabbits++ },
        )
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun settle() { repeat(6) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun tagsOf(n: SemanticsNode): List<String> {
        val out = ArrayList<String>()
        var node: SemanticsNode? = n
        while (node != null) {
            if (SemanticsProperties.TestTag in node.config) out += node.config[SemanticsProperties.TestTag]
            node = node.parent
        }
        return out
    }
    private fun focusedTags(): List<String> = runCatching { tagsOf(compose.onNode(isFocused()).fetchSemanticsNode()) }.getOrDefault(emptyList())
    private fun focusedTag(): String = focusedTags().firstOrNull() ?: "none"

    private fun shot(name: String) {
        repeat(12) { compose.mainClock.advanceTimeBy(250); Thread.sleep(60); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tv/$name.png")
    }

    // ---------- the title page ----------

    @Test fun offTheTitlePageIsTheClassicOne() {
        title(movieState, journal = false)
        settle()
        compose.onNodeWithTag("tvPlay").assertIsFocused()
        compose.onNodeWithText("Watch now").assertExists()
        listOf("tvJournalTitle", "tvJournalArticle", "tvJournalBeforeYouWatch", "tvJournalFrameEntry", "tvJournalRabbitHole").forEach { compose.onNodeWithTag(it).assertDoesNotExist() }
        compose.onNodeWithText("THE FEATURE PRESENTATION").assertDoesNotExist()
        compose.onNodeWithText("Episodes").assertDoesNotExist()
    }

    @Test fun journalTitlePageWatchFilmPlaysTheSameWay() {
        title(movieState, journal = true)
        settle()
        compose.onNodeWithText("THE FEATURE PRESENTATION").assertExists()
        compose.onNodeWithTag("tvJournalTitleName").assertExists()
        compose.onNodeWithText("DRAMA · MYSTERY").assertExists()
        compose.onNodeWithText("WATCH FILM").assertExists()
        compose.onNodeWithTag("tvPlay").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("tt0000104"), played)
        // The other buttons are the classic ones (all sources first).
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvAction:list").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("tt0000104"), sources)
        // The story as an article: the first sentence is the pull quote, the rest follows.
        compose.onNodeWithTag("tvJournalQuote").assertExists()
        compose.onNodeWithText("On a winter island off the Scottish coast", substring = true).assertExists()
    }

    @Test fun journalStoryDirectorBeforeYouWatchAndFrameTakeTheRemote() {
        title(movieState, journal = true)
        settle()
        val seen = mutableListOf<String>()
        repeat(6) { press(Key.DirectionDown); settle(); seen += focusedTag() }
        assertTrue("$seen", seen.any { it.startsWith("tvJournalDirector") || it == "tvJournalFullStory" })
        // The director's name opens their page.
        compose.onNodeWithTag("tvDetailsList").performScrollToKey("journal")
        settle()
        compose.onNodeWithTag("tvJournalDirector:0").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals(listOf(9), persons)
        compose.onNodeWithTag("tvJournalBeforeYouWatch").assertExists()
        compose.onNodeWithText("Spoiler-free. Facts only.").assertExists()
        compose.onNodeWithTag("tvJournalFrameEntry").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals(1, frames)
        assertTrue("nothing opened a web page", urls.isEmpty())
    }

    @Test fun beforeYouWatchIsHiddenWhenEmpty() {
        title(movieState, journal = true, b = null)
        settle()
        compose.onNodeWithTag("tvJournalBeforeYouWatch").assertDoesNotExist()
        compose.onNodeWithTag("tvJournalFrameEntry").assertExists()
    }

    @Test fun theFrameEntryNeedsEnoughMaterial() {
        assertFalse(thinArticle.worthShowing)
        title(movieState, journal = true, frame = thinArticle)
        settle()
        compose.onNodeWithTag("tvJournalFrameEntry").assertDoesNotExist()
        compose.onNodeWithText("BEYOND THE FRAME").assertDoesNotExist()
    }

    @Test fun theFrameEntryMentionsAfterTheCreditsOnceWatched() {
        title(movieState, journal = true, watched = true, b = null)
        settle()
        compose.onNodeWithText("Now you've seen it: After the Credits", substring = true).assertExists()
    }

    @Test fun downTheRabbitHoleIsUnderTheCollection() {
        title(movieState, journal = true)
        settle()
        compose.onNodeWithTag("tvDetailsList").performScrollToKey("collection")
        settle()
        compose.onNodeWithTag("tvJournalRabbitHole").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals(1, rabbits)
    }

    @Test fun seriesResumeAndTheEpisodesHeading() {
        title(showState, journal = true, frame = null, b = null)
        settle()
        compose.onNodeWithText("THE FEATURE SERIES").assertExists()
        compose.onNodeWithText("RESUME S1 E3").assertExists()
        compose.onNodeWithTag("tvPlay").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("tt0000202:1:3"), played)
        // Down reaches the seasons and the episodes as on the classic page.
        repeat(3) { press(Key.DirectionDown); settle() }
        assertTrue(focusedTag(), focusedTag().startsWith("tvSeason:") || focusedTag().startsWith("tvEpisode:"))
        compose.onNodeWithText("THE EPISODES").assertExists()
        compose.onNodeWithText("Season 1").assertExists()
        compose.onNodeWithTag("tvSeason:Season 1").assertExists()
    }

    // ---------- Beyond the Frame ----------

    private fun frame(watched: Boolean = false, palette: JournalPalette = JournalPalette.Ink, ui: FrameUi = frameUi(watched)) = tv(true, palette) {
        TvBeyondTheFrame(quiet, ui, onOpen = { opened += it.name }, onRetry = {}, onPerson = { persons += it }, onBrowse = { browsed += it }, onRabbitHole = { rabbits++ })
    }

    @Test fun everyFrameSectionTakesTheRemote() {
        frame(watched = true)
        settle()
        compose.onNodeWithTag("tvFrameChapter:0").assertIsFocused()
        val sections = HashSet<String>()
        var n = 0
        while (n < 120 && "tvFrameCredit" !in sections) {
            press(Key.DirectionDown); settle()
            sections += focusedTags().filter { it.startsWith("tvFrame") }
            n++
        }
        listOf(
            "tvFrameStory:BehindTheScenes", "tvFrameMoney", "tvFramePeople", "tvFrameSignature", "tvFrameSound", "tvFrameBook", "tvFrameWorld",
            "tvFrameTimeline", "tvFrameQuote", "tvFrameVerdict", "tvFrameReview", "tvFrameHonours", "tvFrameAfter", "tvFrameCollection",
            "tvFrameCompanies", "tvFrameKeywords", "tvFrameLinks", "tvFrameRabbit", "tvFrameCredit",
        ).forEach { assertTrue("$it in $sections", it in sections) }
        assertTrue("nothing opened a web page", urls.isEmpty())
    }

    @Test fun theFramePageHasNoOutsideLinks() {
        frame(watched = true)
        settle()
        listOf("lead", "money", "people", "signature", "sound", "book", "world", "timeline", "quote", "honours", "after", "companies", "keywords", "links", "credit").forEach { key ->
            compose.onNodeWithTag("tvFrameList").performScrollToKey(key)
            settle()
            assertEquals("no link arrow at $key", 0, compose.onAllNodes(hasText("↗", substring = true)).fetchSemanticsNodes().size)
            listOf("Open in Maps", "Spotify", "Apple Music", "MusicBrainz  ", "Open Library  ", "YouTube", "Read the whole article").forEach { word ->
                assertEquals("$word at $key", 0, compose.onAllNodes(hasText(word, substring = true)).fetchSemanticsNodes().size)
            }
        }
        // Making-of clips are YouTube links: left out on TV.
        assertTrue(runCatching { compose.onNodeWithTag("tvFrameList").performScrollToKey("making") }.isFailure)
        // The credit lines stay, with the TMDB notice.
        compose.onNodeWithText("This product uses the TMDB API but is not endorsed or certified by TMDB", substring = true).assertExists()
        compose.onNodeWithText("Text: the Wikipedia article", substring = true).assertExists()
    }

    @Test fun fullStoryOpensTheWholeTextAndBackCloses() {
        frame()
        settle()
        compose.onNodeWithTag("tvFrameList").performScrollToKey("lead")
        settle()
        press(Key.DirectionDown)
        settle()
        compose.onNodeWithTag("tvFrameFull:BehindTheScenes").assertIsFocused()
        press(Key.DirectionCenter)
        settle()
        compose.onNodeWithTag("tvFrameReader").assertIsFocused()
        compose.onNodeWithText("Financing took six years", substring = true).assertExists()
        press(Key.DirectionDown) // reads on; the remote stays in the story
        compose.onNodeWithTag("tvFrameReader").assertIsFocused()
        back()
        compose.onNodeWithTag("tvFrameReader").assertDoesNotExist()
        compose.onNodeWithTag("tvFrameFull:BehindTheScenes").assertIsFocused()
    }

    @Test fun afterTheCreditsIsLockedUntilWatched() {
        frame(watched = false)
        settle()
        compose.onNodeWithTag("tvFrameList").performScrollToKey("after")
        settle()
        compose.onNodeWithTag("tvFrameAfterLocked").assertExists()
        compose.onNodeWithTag("tvFrameReveal").assertDoesNotExist()
        compose.onNodeWithText("In the morning she does not take the ferry", substring = true).assertDoesNotExist()
    }

    @Test fun afterTheCreditsWarnsFirstThenReveals() {
        frame(watched = true)
        settle()
        compose.onNodeWithTag("tvFrameList").performScrollToKey("after")
        settle()
        compose.onNodeWithTag("tvFrameSpoiler").assertExists()
        compose.onNodeWithText("In the morning she does not take the ferry", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("tvFrameReveal").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle()
        compose.onNodeWithTag("tvFrameAfterOpen").assertExists()
        compose.onNodeWithText("In the morning she does not take the ferry", substring = true).assertExists()
    }

    @Test fun framePeopleFilmsStudiosAndKeywordsOpenTvPages() {
        frame(watched = true)
        settle()
        compose.onNodeWithTag("tvFrameList").performScrollToKey("people")
        settle()
        compose.onNodeWithTag("tvFramePerson:77").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals(listOf(77), persons)
        compose.onNodeWithTag("tvFrameList").performScrollToKey("companies")
        settle()
        compose.onNodeWithTag("tvFrameStudio:0").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals("company", browsed.last().kind)
        compose.onNodeWithTag("tvFrameList").performScrollToKey("keywords")
        settle()
        compose.onNodeWithTag("tvFrameKeyword:0").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals(BrowseSpec(TitleType.Movie, "keyword", "1|lighthouse"), browsed.last())
        compose.onNodeWithTag("tvFrameList").performScrollToKey("links")
        settle()
        compose.onNodeWithTag("tvFrameLoved:0").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals("Glass City", opened.last())
        assertTrue(urls.isEmpty())
    }

    @Test fun inThisIssueTakesTheRemoteToItsChapter() {
        frame()
        settle()
        val i = 3 // the fourth chapter: Director's signature (lead, money, people, signature)
        compose.onNodeWithTag("tvFrameChapter:$i").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle()
        assertTrue(focusedTags().toString(), "tvFrameSignature" in focusedTags())
    }

    @Test fun aThinFramePageSaysSo() {
        frame(ui = FrameUi(loading = false, article = thinArticle))
        settle()
        compose.onNodeWithText("There isn't enough reliable material", substring = true).assertExists()
    }

    // ---------- the Rabbit Hole ----------

    private val glass = film(3)
    private val startUi = RabbitUi(
        steps = listOf(RabbitStep(RabbitNode.Film(quiet), null)),
        doors = listOf(
            RabbitDoor(RabbitNode.Person(9, "Mara Quinn", FakeArt.face(1), "Director"), "Mara Quinn directed The Quiet Year"),
            RabbitDoor(RabbitNode.Person(77, "Jon Vale", FakeArt.face(2), "Original Music Composer"), "Jon Vale scored The Quiet Year"),
            RabbitDoor(RabbitNode.Topic(FrameTopic("Orkney", "Q14", true)), "The Quiet Year is set in Orkney"),
        ),
        loading = false,
    )
    private val throughJon = listOf(
        RabbitDoor(RabbitNode.Film(glass), "Also scored by Jon Vale"),
        RabbitDoor(RabbitNode.Film(film(6)), "Also scored by Jon Vale"),
    )
    private var rabbit by mutableStateOf(startUi)
    private val went = mutableListOf<String>()
    private val backs = mutableListOf<Int>()

    private fun rabbitHole(palette: JournalPalette = JournalPalette.Ink) = tv(true, palette) {
        TvRabbitHole(
            rabbit,
            onGo = { d -> went += d.node.label; rabbit = rabbit.copy(steps = rabbit.steps + RabbitStep(d.node, d.why), doors = throughJon) },
            onBackTo = { i -> backs += i; rabbit = rabbit.copy(steps = rabbit.steps.take(i + 1), doors = startUi.doors) },
            onRetry = {}, onOpen = { opened += it.name }, onPerson = { persons += it },
        )
    }

    @Test fun rabbitDoorsGoOnAndBackGoesBack() {
        rabbitHole()
        settle()
        compose.onNodeWithTag("tvRabbitDoor:0").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvRabbitDoor:1").assertIsFocused()
        press(Key.DirectionCenter)
        settle()
        assertEquals(listOf("Jon Vale"), went)
        assertEquals(2, rabbit.steps.size)
        compose.onNodeWithText("01  ·  JON VALE SCORED THE QUIET YEAR").assertExists()
        compose.onNodeWithTag("tvRabbitDoor:0").assertIsFocused()
        press(Key.DirectionCenter)
        settle()
        assertEquals(listOf("Jon Vale", "Glass City"), went)
        // Back goes up the chain one step.
        back()
        assertEquals(listOf(1), backs)
        assertEquals(2, rabbit.steps.size)
        // An earlier step: OK goes back to it.
        compose.onNodeWithTag("tvRabbitBack:0").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle()
        assertEquals(listOf(1, 0), backs)
        assertEquals(1, rabbit.steps.size)
    }

    @Test fun rabbitStepsAreReachedWithTheRemote() {
        rabbitHole()
        settle()
        press(Key.DirectionCenter) // through Mara Quinn
        settle()
        compose.onNodeWithTag("tvRabbitDoor:0").assertIsFocused()
        press(Key.DirectionLeft)
        settle()
        // Left goes to the chain: the earlier step or the current one's page.
        val tag = focusedTag()
        assertTrue(tag, tag == "tvRabbitBack:0" || tag == "tvRabbitOpen")
        if (tag == "tvRabbitOpen") press(Key.DirectionUp)
        compose.onNodeWithTag("tvRabbitBack:0").assertIsFocused()
        press(Key.DirectionCenter)
        settle()
        assertEquals(listOf(0), backs)
    }

    @Test fun rabbitOpenGoesToTheTvPages() {
        rabbitHole()
        settle()
        compose.onNodeWithTag("tvRabbitOpen").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals(listOf("The Quiet Year"), opened)
        compose.onNodeWithTag("tvRabbitDoor:0").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle()
        compose.onNodeWithText("THEIR PAGE", substring = true).assertExists()
        compose.onNodeWithTag("tvRabbitOpen").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals(listOf(9), persons)
    }

    @Test fun rabbitWithoutTmdbSaysSoAndCredits() {
        rabbit = RabbitUi(steps = startUi.steps, doors = emptyList(), loading = false, tmdb = false)
        rabbitHole()
        settle()
        compose.onNodeWithText("Add your TMDB key", substring = true).assertExists()
        compose.onNodeWithText("This product uses the TMDB API but is not endorsed or certified by TMDB", substring = true).assertExists()
        compose.onNodeWithTag("tvRabbitOpen").assertIsFocused()
    }

    // ---------- pictures ----------

    private fun titleShots(palette: JournalPalette, name: String) {
        title(movieState, journal = true, palette = palette)
        settle()
        shot("journal_title_${name}_top")
        press(Key.DirectionDown); settle()
        shot("journal_title_${name}_article")
    }

    private fun seriesShots(palette: JournalPalette, name: String) {
        title(showState, journal = true, frame = null, b = null, palette = palette)
        settle()
        var n = 0
        while (!focusedTag().startsWith("tvSeason:") && !focusedTag().startsWith("tvEpisode:") && n < 6) { press(Key.DirectionDown); settle(); n++ }
        shot("journal_title_${name}_episodes")
    }

    private fun frameShots(palette: JournalPalette, name: String) {
        frame(watched = true, palette = palette)
        settle()
        shot("journal_frame_${name}_top")
        listOf("signature", "sound", "timeline", "after").forEach { key ->
            compose.onNodeWithTag("tvFrameList").performScrollToKey(key)
            shot("journal_frame_${name}_$key")
        }
    }

    private fun rabbitShots(palette: JournalPalette, name: String) {
        rabbit = startUi
        rabbitHole(palette)
        settle()
        press(Key.DirectionDown); press(Key.DirectionCenter); settle()
        shot("journal_rabbit_${name}")
    }

    @Test fun picturesTitleInk() = titleShots(JournalPalette.Ink, "ink")
    @Test fun picturesTitlePaper() = titleShots(JournalPalette.Paper, "paper")
    @Test fun picturesSeriesInk() = seriesShots(JournalPalette.Ink, "ink")
    @Test fun picturesSeriesPaper() = seriesShots(JournalPalette.Paper, "paper")
    @Test fun picturesFrameInk() = frameShots(JournalPalette.Ink, "ink")
    @Test fun picturesFramePaper() = frameShots(JournalPalette.Paper, "paper")
    @Test fun picturesRabbitInk() = rabbitShots(JournalPalette.Ink, "ink")
    @Test fun picturesRabbitPaper() = rabbitShots(JournalPalette.Paper, "paper")

    // ---------- moving up always brings the top of the page back ----------
    /** Where an element's top is, or null once it has scrolled off (no longer on the page). */
    private fun topOf(tag: String): Float? = runCatching { compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top }.getOrNull()

    private fun upAndBack(tag: String, downs: Int, ups: Int) {
        settle()
        val start = topOf(tag)
        repeat(downs) { press(Key.DirectionDown); settle() }
        assertTrue("went down", topOf(tag) != start)
        repeat(ups) { press(Key.DirectionUp); settle() }
        assertEquals("the top of the page is back where it started", start!!, topOf(tag) ?: -1f, 1f)
    }

    @Test fun upBringsBeyondTheFramesCoverBack() {
        frame(watched = true)
        upAndBack("tvFrameChapter:0", 10, 20)
        compose.onNodeWithTag("tvFrameChapter:0").assertIsFocused()
    }

    @Test fun upBringsTheTitlePagesTopBack() {
        title(movieState, journal = true)
        upAndBack("tvJournalTitle", 8, 14)
    }

    @Test fun upBringsASeriesPagesTopBack() {
        title(showState, journal = true)
        upAndBack("tvJournalTitle", 8, 14)
    }

    @Test fun theTopRowsScrollStopsIfTheRemoteMovesOnWithin40ms() {
        var toTop = 0
        val inRow = androidx.compose.ui.focus.FocusRequester()
        val below = androidx.compose.ui.focus.FocusRequester()
        tv(true) {
            androidx.compose.foundation.layout.Column {
                androidx.compose.foundation.layout.Box(with(com.dipash.app.feature.tv.TopWhenFocusedProbe) { Modifier.probe { toTop++ } }) {
                    androidx.compose.foundation.layout.Box(Modifier.size(20.dp).focusRequester(inRow).focusable())
                }
                androidx.compose.foundation.layout.Box(Modifier.size(20.dp).focusRequester(below).focusable())
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { inRow.requestFocus() }
        compose.mainClock.advanceTimeBy(16)
        compose.runOnIdle { below.requestFocus() }
        compose.mainClock.advanceTimeBy(500)
        assertEquals("left within 40 ms: no scroll to the top", 0, toTop)
        compose.runOnIdle { inRow.requestFocus() }
        compose.mainClock.advanceTimeBy(500)
        assertEquals("stayed: the page goes to the top", 1, toTop)
        compose.mainClock.autoAdvance = true
    }
}
