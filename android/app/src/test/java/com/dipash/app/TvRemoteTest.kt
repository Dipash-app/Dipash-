package com.dipash.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.Button
import com.dipash.app.core.design.components.LocalFocusMemory
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.design.components.pressable
import com.dipash.app.core.design.components.rememberFocusMemory
import com.dipash.app.core.design.components.sliderKeys
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeContent
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeUiState
import com.dipash.app.feature.settings.SettingsContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 1.9.1: the TV app driven only by a remote (D-pad, OK, Back, Menu). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TvRemoteTest {
    @get:Rule val compose = createComposeRule()

    private val heroes = listOf("Hero One", "Hero Two", "Hero Three").mapIndexed { i, n ->
        Title(id = "tt9$i", type = TitleType.Movie, name = n, year = "2024", genres = listOf("Drama"))
    }
    private val rows = (1..8).map { Title(id = "tt$it", type = TitleType.Movie, name = "Row $it", year = "2023") }

    private fun tv(content: @Composable () -> Unit) = compose.setContent {
        DipashTheme {
            CompositionLocalProvider(LocalTv provides true, LocalFocusMemory provides rememberFocusMemory()) { content() }
        }
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun home(onWatch: (Title) -> Unit = {}) = tv {
        HomeContent(HomeUiState(HomeFeeds(loading = false, featured = heroes, trendingMovies = rows)), PaddingValues(), {}, {}, {}, onWatch = onWatch)
    }

    @Test fun homeStartsOnWatchNow() {
        home()
        compose.onNodeWithTag("heroWatch").assertIsFocused()
    }

    @Test fun okPressesTheFocusedButton() {
        var watched: Title? = null
        home { watched = it }
        press(Key.DirectionCenter)
        assertEquals("Hero One", watched?.name)
    }

    @Test fun carouselHoldsStillWhileFocused() {
        home()
        compose.mainClock.advanceTimeBy(20_000)
        compose.waitForIdle()
        compose.onNodeWithText("Hero One").assertIsDisplayed()
        compose.onNodeWithTag("heroWatch").assertIsFocused()
    }

    @Test fun leftAndRightMoveBetweenHeroButtonsThenToTheNextTitle() {
        home()
        press(Key.DirectionRight) // watchlist
        compose.onNode(isFocused()).assertExists()
        compose.onNodeWithTag("heroWatch").assertExists()
        press(Key.DirectionRight) // details
        press(Key.DirectionRight) // edge: next title
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        compose.onNodeWithText("Hero Two").assertIsDisplayed()
        compose.onNodeWithTag("heroWatch").assertIsFocused()
    }

    @Test fun downGoesIntoTheRowAndUpComesBack() {
        home()
        press(Key.DirectionDown)
        val focusedText = compose.onNode(isFocused()).fetchSemanticsNode().config
        assertTrue("a card in the row is focused", focusedText.toString().contains("Row"))
        press(Key.DirectionUp)
        compose.onNodeWithTag("heroWatch").assertIsFocused()
    }

    @Test fun settingsStartsOnTheFirstSection() {
        tv { SettingsContent(AppSettings(), "Cinemeta", "1.9.1", PaddingValues(), {}, {}, {}, openSections = emptySet()) }
        compose.onNode(isFocused()).assertExists()
        assertTrue(compose.onNode(isFocused()).fetchSemanticsNode().config.toString().contains("Appearance"))
    }

    @Test fun menuKeyDoesTheLongPress() {
        var long = 0
        tv { Box(Modifier.size(100.dp).testTag("card").pressable({}, { long++ })) }
        compose.onNodeWithTag("card").requestFocus()
        press(Key.Menu)
        assertEquals(1, long)
    }

    @Test fun backReturnsToTheCardYouOpened() {
        val restore = StateRestorationTester(compose)
        restore.setContent {
            DipashTheme {
                CompositionLocalProvider(LocalTv provides true, LocalFocusMemory provides rememberFocusMemory()) {
                    Row { (1..4).forEach { i -> Box(Modifier.size(80.dp).testTag("c$i").pressable {}) { Text("$i") } } }
                }
            }
        }
        compose.onNodeWithTag("c3").requestFocus()
        compose.onNodeWithTag("c3").assertIsFocused()
        // Same as leaving for a title page and pressing Back: the screen is rebuilt from saved state.
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("c3").assertIsFocused()
    }

    @Test fun slidersUseLeftRightAndLetUpDownLeave() {
        var value by mutableFloatStateOf(0.5f)
        tv {
            Column {
                Button(onClick = {}, modifier = Modifier.testTag("above")) { Text("Above") }
                Slider(value = value, onValueChange = { value = it }, modifier = Modifier.testTag("slider").sliderKeys(value, 0f..1f, 0.1f) { value = it })
                Button(onClick = {}, modifier = Modifier.testTag("below")) { Text("Below") }
            }
        }
        compose.onNodeWithTag("slider").requestFocus()
        press(Key.DirectionRight)
        assertTrue("Right raises the value", value > 0.5f)
        press(Key.DirectionDown)
        compose.onNodeWithTag("below").assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        compose.onNodeWithTag("above").assertIsFocused()
    }

    @Test fun detailsStartsOnPlay() {
        val t = heroes[0]
        tv {
            com.dipash.app.feature.details.DetailsContent(
                com.dipash.app.feature.details.DetailsState(loading = false, details = com.dipash.app.core.model.TitleDetails(t, "2h", emptyList(), emptyList(), emptyList(), emptyList(), null)),
                PaddingValues(), {}, {}, {}, {}, { _, _ -> }, {},
            )
        }
        compose.onNodeWithTag("detailsPlay").assertIsFocused()
    }
}
