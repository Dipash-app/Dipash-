package com.dipash.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.moments.Moment
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalSafeStory
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.feature.memories.MomentCardSheetContent
import com.dipash.app.feature.memories.MomentCards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.onRoot

/** The Moment card sheet with a TV remote (plain graphics mode, where Compose focus behaves as on a device). */
@RunWith(AndroidJUnit4::class)
class MomentCardTvTest {
    @get:Rule val compose = createComposeRule()

    private val film = Moment(id = "m1", key = "tt0000001", title = "A Quiet Harbour", uri = "https://x/y", origin = "Add-on", positionMs = 5_464_000, note = "The pier at dusk", line = "I keep thinking about that summer.")
    private val episode = Moment(id = "m2", key = "tt0000002:1:10", title = "Twelve Gates · S1 E10 · The Crossing", uri = "https://x/y", origin = "Add-on", positionMs = 2_493_000, line = "Most of life is letting go.")

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun onTvTheRemoteReachesEveryControl() {
        compose.setContent { DipashTheme(tv = true) { CompositionLocalProvider(LocalTv provides true) { MomentCardSheetContent(film, null, {}, poster = null, canShare = true) } } }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("momentCard").assertExists() }.isSuccess }
        // A key press puts the app in remote (non-touch) mode, as on a TV.
        compose.waitForIdle()
        // The sheet opens with the remote on Tall.
        compose.onNodeWithTag("shape:Tall").assertIsFocused()
        compose.onNodeWithTag("cardSheet").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionRight) }
        compose.onNodeWithTag("shape:Square").assertIsFocused()
        compose.onNodeWithTag("cardSheet").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionDown) }
        compose.onNodeWithTag("cardWords").assertIsFocused()
        compose.onNodeWithTag("cardSheet").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionDown) }
        compose.onNodeWithTag("cardClose").assertIsFocused()
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun onTvBackClosesTheCardAndTheRemoteIsBackOnThatMoment() {
        compose.setContent {
            DipashTheme(tv = true) { CompositionLocalProvider(LocalTv provides true) {
                var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Moment?>(null) }
                androidx.compose.foundation.layout.Column {
                    listOf(film, episode).forEach { m -> com.dipash.app.feature.library.MomentCard(m, null, {}, {}, {}, onCard = { open = m }, cardOpen = open?.id == m.id) }
                }
                open?.let { m -> com.dipash.app.feature.memories.MomentCardSheet(m, null, { open = null }, poster = null, canShare = true) }
            } }
        }
        val second = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("momentCardButton"))[1]
        second.requestFocus(); second.assertIsFocused()
        second.performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionCenter) }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("cardSheet").assertExists() }.isSuccess }
        androidx.test.espresso.Espresso.pressBack()
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("cardSheet").assertDoesNotExist() }.isSuccess }
        compose.waitForIdle()
        compose.onAllNodes(androidx.compose.ui.test.hasTestTag("momentCardButton"))[1].assertIsFocused()
    }
}
