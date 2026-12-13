package com.dipash.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.metadata.ContentRating
import com.dipash.app.core.data.metadata.CreditEntry
import com.dipash.app.core.data.metadata.Person
import com.dipash.app.core.data.metadata.SeasonInfo
import com.dipash.app.core.data.metadata.TmdbExtras
import com.dipash.app.core.data.metadata.TmdbVideo
import com.dipash.app.core.data.metadata.Together
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.Episode
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.details.ConnectionsUi
import com.dipash.app.feature.details.DetailsState
import com.dipash.app.feature.discover.BrowseState
import com.dipash.app.feature.settings.TmdbContent
import com.dipash.app.feature.settings.TmdbState
import com.dipash.app.feature.tv.TvBrowse
import com.dipash.app.feature.tv.TvDetails
import com.dipash.app.feature.tv.TvPage
import com.dipash.app.feature.tv.tvPageFor
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The TV app, stage 5: the rest of the title page, the page layout for account and setup screens, and full lists. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class TvStage5Test {
    @get:Rule val compose = createComposeRule()

    /** See TvStage3Test: the native graphics library must look up its buffer classes on the test thread first. */
    @org.junit.Before fun warmUpNativeGraphics() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    private val names = listOf("Paper Moon", "Salt Road", "Glass Harbour", "Blue Hour", "The Quiet Year", "Night Train", "Monsoon", "Far Shore", "Lantern", "Cold Water")
    private fun film(i: Int) = Title("tt60$i", TitleType.Movie, names[i % names.size], poster = FakeArt.poster(names[i % names.size], i), background = FakeArt.backdrop(i), year = "${2008 + i}", rating = 7.0)

    private fun tv(content: @Composable () -> Unit) = compose.setContent {
        DipashTheme(tv = true) { CompositionLocalProvider(LocalTv provides true) { content() } }
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        repeat(12) { compose.mainClock.advanceTimeBy(250); Thread.sleep(60); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tv/$name.png")
    }

    private fun settle() { repeat(6) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }

    // ---------- Title page: the rest ----------

    private val people = listOf("Asha Rao", "Vikram Sen", "Meera Iyer", "Tom Hale", "Lena Park").mapIndexed { i, n -> Person(100 + i, n, "Role $i", FakeArt.face(i)) }
    private val show = Title("tt0000303", TitleType.Series, "Harbour Lights", poster = FakeArt.poster("Harbour Lights", 1), background = FakeArt.backdrop(1),
        year = "2021", rating = 8.3, genres = listOf("Crime", "Drama"), overview = "Elena returns to the harbour town she left, as the first storm of winter arrives and old letters surface.")
    private val episodes = (1..6).map { Episode("tt0000303:1:$it", 1, it, "Chapter $it", "The storm comes in.", FakeArt.thumb(it), "2021-01-0$it") }
    private fun entry(i: Int) = CreditEntry("movie", 900 + i, names[i], FakeArt.poster(names[i], i + 20), "${2001 + i}", 5.0, 100, null)
    private val showState = DetailsState(
        loading = false,
        details = TitleDetails(show, "52 min", people.map { it.name }, listOf("Ritu Kapoor"), emptyList(), episodes, null),
        extras = TmdbExtras(
            tmdbId = 3, cast = people, rating = 8.1, certification = ContentRating("A", "IN", emptyList()),
            seasons = listOf(SeasonInfo(1, "Season 1", null, "The first winter: Elena finds the letters and the town closes ranks.", 6, "2021-01-01")),
            videos = listOf(TmdbVideo("yt1", "Official Trailer", "Trailer", true, "2021-01-01"), TmdbVideo("yt2", "Teaser", "Teaser", true, "2020-11-01")),
        ),
        connections = ConnectionsUi(loaded = true, together = (0..3).map { Together(entry(it), listOf("Asha Rao", "Vikram Sen")) }, history = listOf("Asha Rao was also in Night Train, which you finished.")),
        why = "Coastal mystery, family secrets, like Glass Harbour.",
        nextUp = com.dipash.app.core.data.playback.NextUp.Pick(episodes[0], resume = false),
    )
    private val trailers = mutableListOf<String>()
    private var capsules = 0

    @Test fun titlePageHasTrailersConnectionsSeasonStoryWhyAndCapsule() {
        tv {
            TvDetails(
                showState, onRetry = {}, onPlay = {}, onSources = {}, onToggleWatchlist = {}, onToggleFavourite = {},
                onTrailer = { trailers += it }, onPerson = {}, onOpen = {}, onToggleWatched = {},
                capsuleMenu = true, onCapsule = { capsules++ },
            )
        }
        settle()
        compose.onNodeWithTag("tvWhy").assertExists()
        compose.onNodeWithTag("tvSeasonStory").assertExists()
        shot("title_why")
        compose.onNodeWithTag("tvPlay").assertIsFocused()
        press(Key.DirectionRight, 5) // All sources, Trailer, My List, Favourite, Memory capsule
        compose.onNodeWithTag("tvAction:capsule").assertIsFocused()
        compose.onNodeWithTag("tvActionLabel").assertExists()
        press(Key.DirectionCenter)
        assertEquals(1, capsules)
        press(Key.DirectionLeft, 5)
        press(Key.DirectionDown, 3) // seasons, episodes, cast
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvVideo:yt1").assertIsFocused()
        shot("title_trailers")
        press(Key.DirectionCenter)
        assertEquals(listOf("yt1"), trailers)
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCard:together:tmdb:movie:900").assertIsFocused()
        shot("title_connections")
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvConnLink").assertIsFocused()
        // OK opens the phone's "How are these two connected?" dialog, which never settles under Robolectric (its
        // text field), so it isn't opened here.
    }

    // ---------- Page layout ----------

    @Test fun accountScreensUseThePageLayoutWithTheRemoteOnTheirFirstControl() {
        val info = tvPageFor("tmdb")
        assertNotNull(info)
        tv { TvPage(info!!) { TmdbContent(TmdbState(), PaddingValues(), {}, {}, {}, {}) } }
        settle()
        compose.onNodeWithTag("tvPageTitle").assertExists()
        compose.onNodeWithText("Back", useUnmergedTree = true).assertDoesNotExist() // no phone back arrow
        compose.onNode(isFocused() and hasSetTextAction()).assertExists() // the key field, ready for OK
        shot("page_tmdb")
    }

    @Test fun everyAccountAndSetupRouteHasPageWords() {
        listOf("passport", "tmdb", "mdblist", "opensubtitles", "trakt", "debrid", "torbox", "alldebrid", "premiumize", "addons", "connect",
            "setup/receive", "setup/send", "remote/{id}", "source/{id}", "playlists", "capsule/{type}/{key}").forEach { assertNotNull(it, tvPageFor(it)) }
    }

    // ---------- Browse ----------

    private val openedTitles = mutableListOf<String>()

    @Test fun browseIsAPosterGridStartingOnTheFirst() {
        tv { TvBrowse("Something thrilling · Movies", BrowseState(items = (0 until 20).map { film(it) }), { openedTitles += it.name }, {}, {}) }
        settle()
        compose.onNodeWithTag("tvBrowseItem:0").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvBrowseItem:8").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("Lantern"), openedTitles)
        shot("browse")
    }
}
