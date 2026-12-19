package com.dipash.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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

/** The Cinema Journal design (Settings → Appearance), phones: the Journal home and the four-section bar. */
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
}
