package com.dipash.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.compose.composable
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.platform.testTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Owner, 2.13.1 TV: "from movie page, back button doesnt take to home screen..how to go back to side menu". The whole
 * app on a Google TV (leanback on): a title page opened from Home, then the remote's Back.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class TvBackTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun warmUpNativeGraphics() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    private fun settle() { repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }

    private fun back() {
        compose.activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
        compose.activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK))
        settle()
    }

    @Test fun backFromATitlePageGoesHomeAndThenToTheMenu() {
        settle()
        compose.onNodeWithTag("tvHome").assertExists()
        // Open a title page the way a card does.
        compose.runOnIdle { compose.activity.container.pendingRoute.value = "details/movie/tt0000101" }
        settle()
        compose.onNodeWithTag("tvDetails").assertExists()
        back()
        compose.onNodeWithTag("tvHome").assertExists()
        compose.onNodeWithTag("tvDetails").assertDoesNotExist()
    }

}

/** The loaded title page inside a real back stack, Watch now focused: the remote's Back must go to the page before. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class TvTitleBackTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Before fun warmUpNativeGraphics() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    private fun settle() { repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }

    @Test fun backFromALoadedTitlePageWithWatchNowFocused() {
        val movie = com.dipash.app.core.model.Title("tt0000101", com.dipash.app.core.model.TitleType.Movie, "The Long Night", year = "2023", rating = 7.9,
            genres = listOf("Drama"), overview = "A lighthouse keeper's daughter finds letters hidden in the walls.")
        val state = com.dipash.app.feature.details.DetailsState(
            loading = false,
            details = com.dipash.app.core.model.TitleDetails(movie, "2h 14m", listOf("Asha Rao"), listOf("Ritu Kapoor"), emptyList(), emptyList(), "yt123"),
        )
        lateinit var nav: androidx.navigation.NavHostController
        compose.setContent {
            nav = androidx.navigation.compose.rememberNavController()
            com.dipash.app.core.design.DipashTheme(tv = true) {
                androidx.compose.runtime.CompositionLocalProvider(com.dipash.app.core.design.components.LocalTv provides true) {
                    androidx.navigation.compose.NavHost(nav, startDestination = "home") {
                        composable("home") { androidx.compose.material3.Text("Home", androidx.compose.ui.Modifier.testTag("home")) }
                        composable("details") {
                            com.dipash.app.feature.tv.TvDetails(state, onRetry = {}, onPlay = {}, onSources = {}, onToggleWatchlist = {}, onToggleFavourite = {},
                                onTrailer = {}, onPerson = {}, onOpen = {}, onToggleWatched = {})
                        }
                    }
                }
            }
        }
        settle()
        compose.runOnIdle { nav.navigate("details") }
        settle()
        compose.onNodeWithTag("tvPlay").assertIsFocused()
        compose.activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
        compose.activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK))
        settle()
        compose.onNodeWithTag("home").assertExists()
        compose.onNodeWithTag("tvDetails").assertDoesNotExist()
    }
}
