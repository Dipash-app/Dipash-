package com.dipash.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeUiState
import com.dipash.app.feature.tv.TvHome
import com.dipash.app.feature.tv.tvRows
import com.dipash.app.navigation.TV_RAIL_WIDTH
import com.dipash.app.navigation.Tab
import com.dipash.app.navigation.TvRail
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The TV app, stage 1 (side menu and Home), on a 1080p TV (960 × 540 dp at xhdpi = 1920 × 1080 px), driven only with
 * the remote's arrows and OK. Pictures go to build/outputs/roborazzi/tv/ for a look before anything reaches a TV.
 * Artwork is drawn on the spot ([FakeArt]); Continue Watching keeps its placeholders (its pictures come from the server).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class TvAppTest {
    @get:Rule val compose = createComposeRule()

    private fun movie(i: Int, name: String, story: String? = null) = Title(
        id = "tt10$i", type = TitleType.Movie, name = name, year = "${2015 + i % 10}", genres = listOf("Drama", "Thriller"), rating = 6.5 + (i % 30) / 10.0,
        poster = FakeArt.poster(name, i), background = FakeArt.backdrop(i),
        overview = story ?: "A quiet town keeps a secret for thirty years, until a stranger arrives asking the one question nobody wants answered.",
    )
    private val featured = listOf(movie(1, "The Long Night"), movie(2, "Harbour Lights"), movie(3, "Paper Moon Road"))
    private val trending = (10..19).map { movie(it, "Trending $it") }
    private val series = (20..27).map { movie(it, "Series $it").copy(type = TitleType.Series) }
    private val cw = listOf(
        PlaybackEntry("tt2000001", "https://x/a.mkv", "James and the Giant Peach", "Comet", 1_800_000, 4_740_000, false, 1),
        PlaybackEntry("tt2000002:1:3", "https://x/b.mkv", "The Body · S1 E3 · Chapter Three", "Comet", 600_000, 2_700_000, false, 2),
        PlaybackEntry("tt2000003", "https://x/c.mkv", "Sholay", "Comet", 5_000_000, 12_000_000, false, 3),
    )
    private val state = HomeUiState(
        feeds = HomeFeeds(loading = false, featured = featured, trendingMovies = trending, trendingSeries = series),
        continueWatching = cw,
    )

    private val opened = mutableListOf<String>()
    private val resumed = mutableListOf<String>()
    private var tab by mutableStateOf(Tab.Home)

    private fun shell() = compose.setContent {
        DipashTheme(tv = true) {
            CompositionLocalProvider(LocalTv provides true) {
                Box(Modifier.fillMaxSize()) {
                    val requesters = remember { Tab.entries.associateWith { androidx.compose.ui.focus.FocusRequester() } }
                    CompositionLocalProvider(com.dipash.app.feature.tv.LocalTvMenu provides { requesters.getValue(tab).requestFocus() }) {
                        TvHome(state, onOpen = { opened += it.name }, onResume = { resumed += it.title }, onUpNext = {}, modifier = Modifier.padding(start = TV_RAIL_WIDTH))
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

    private fun shot(name: String) {
        // Coil loads the drawn pictures on its own threads: give it real time as well as frames.
        repeat(12) { compose.mainClock.advanceTimeBy(250); Thread.sleep(60); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tv/$name.png")
    }

    @Test fun rowsInOrder() {
        // Ends with Organise Home rows, so the remote reaches it from Home.
        assertEquals(listOf("continue", "featured", "movies", "series", "organise"), tvRows(state).map { it.key })
    }

    @Test fun startsOnContinueWatchingAndOkResumes() {
        shell()
        compose.waitForIdle()
        compose.onNodeWithTag("tvCard:continue:tt2000001").assertIsFocused()
        shot("home_start")
        press(Key.DirectionCenter)
        assertEquals(listOf("James and the Giant Peach"), resumed)
    }

    @Test fun rightMovesAlongTheRowAndTheTopFollows() {
        shell()
        compose.waitForIdle()
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvCard:continue:tt2000002:1:3").assertIsFocused()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("S1 E3", substring = true).assertExists()
        shot("home_continue_second")
    }

    @Test fun downGoesRowByRowAndUpComesBackToTheSameCard() {
        shell()
        compose.waitForIdle()
        press(Key.DirectionRight, 2)
        compose.onNodeWithTag("tvCard:continue:tt2000003").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCard:featured:tt101").assertIsFocused()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodesWithText("The Long Night").assertCountEquals(2) // the card and the top of the screen
        shot("home_featured")
        press(Key.DirectionRight, 3)
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvRow:movies").assertExists()
        shot("home_trending_row")
        press(Key.DirectionDown)
        compose.onNodeWithTag("tvCard:series:tt1020").assertIsFocused()
        shot("home_series_row")
        press(Key.DirectionUp, 3)
        // Back in Continue Watching on the card left there.
        compose.onNodeWithTag("tvCard:continue:tt2000003").assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        // The featured row remembers its last card (Paper Moon Road, where Right stopped at the end of the row).
        assertEquals(listOf("Paper Moon Road"), opened)
    }

    /** A picture made on the spot (sunset colours), so the glow can be seen without the artwork server. */
    private fun sunset(): String {
        val w = 640; val h = 360
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0xFFE8743B.toInt(), 0xFFB0324A.toInt(), 0xFF3A1F5C.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        val f = java.io.File.createTempFile("sunset", ".png")
        f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        return android.net.Uri.fromFile(f).toString()
    }

    @Test fun theCoverColoursGlowOverThePage() {
        val art = sunset()
        val glowing = state.copy(continueWatching = emptyList(), feeds = state.feeds.copy(featured = featured.map { it.copy(background = art, poster = art) }))
        compose.setContent {
            DipashTheme(tv = true) {
                CompositionLocalProvider(LocalTv provides true) {
                    Box(Modifier.fillMaxSize()) {
                        val requesters = remember { Tab.entries.associateWith { androidx.compose.ui.focus.FocusRequester() } }
                        TvHome(glowing, onOpen = {}, onResume = {}, onUpNext = {}, modifier = Modifier.padding(start = TV_RAIL_WIDTH))
                        TvRail(tab.route, { tab = it }, requesters, {})
                    }
                }
            }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(500); Thread.sleep(100); compose.waitForIdle() }
        shot("home_glow")
    }

    @Test fun leftOpensTheMenuOnTheCurrentTabAndRightGoesBack() {
        shell()
        compose.waitForIdle()
        press(Key.DirectionLeft)
        compose.onNodeWithTag("tvRailItem:home").assertIsFocused()
        compose.onNodeWithText("Library").assertDoesNotExist() // icons only, no names
        shot("menu_open")
        press(Key.DirectionDown, 3)
        compose.onNodeWithTag("tvRailItem:library").assertIsFocused()
        shot("menu_library_focused")
        press(Key.DirectionUp, 3)
        press(Key.DirectionRight)
        compose.onNodeWithTag("tvCard:continue:tt2000001").assertIsFocused()
        compose.onNodeWithText("Library").assertDoesNotExist()
    }
}
