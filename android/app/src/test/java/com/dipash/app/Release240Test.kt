package com.dipash.app

import android.view.KeyEvent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.design.Dipash
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.player.TvKey
import com.dipash.app.core.player.TvKeys
import com.dipash.app.core.player.TvScrub
import com.dipash.app.feature.streams.StreamTarget
import com.dipash.app.feature.streams.StreamsContent
import com.dipash.app.feature.streams.StreamsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 2.4.0: the 10-foot TV layout, remote scrubbing and prompts in the player. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class Release240Test {
    @get:Rule val compose = createComposeRule()

    @Test fun scrubSpeedsUpWhileHeld() {
        val film = 2 * 60 * 60_000L
        assertEquals(10_000L, TvScrub.stepMs(0, film))
        assertEquals(10_000L, TvScrub.stepMs(9, film))
        assertEquals(30_000L, TvScrub.stepMs(10, film))
        assertEquals(60_000L, TvScrub.stepMs(30, film))
        assertEquals(60_000L, TvScrub.stepMs(500, film))
    }

    @Test fun shortVideosKeepFineSteps() {
        // A 3-minute clip: never more than a twentieth (9 s), even when held.
        assertEquals(9_000L, TvScrub.stepMs(40, 3 * 60_000L))
        // A 30-second clip: never under 5 s.
        assertEquals(5_000L, TvScrub.stepMs(0, 30_000L))
        // Live or unknown length: the plain steps.
        assertEquals(30_000L, TvScrub.stepMs(12, 0L))
    }

    @Test fun okPressesSkipIntroOrNextEpisode() {
        assertEquals(TvKey.PressPrompt, TvKeys.action(KeyEvent.KEYCODE_DPAD_CENTER, controlsShowing = false, locked = false, panelOpen = false, promptShowing = true))
        assertEquals(TvKey.PressPrompt, TvKeys.action(KeyEvent.KEYCODE_ENTER, false, false, false, promptShowing = true))
        assertEquals("space still pauses", TvKey.TogglePlay, TvKeys.action(KeyEvent.KEYCODE_SPACE, false, false, false, promptShowing = true))
        assertEquals("without a prompt OK pauses", TvKey.TogglePlay, TvKeys.action(KeyEvent.KEYCODE_DPAD_CENTER, false, false, false))
        assertEquals("with the controls up OK presses the focused control", TvKey.PassThrough, TvKeys.action(KeyEvent.KEYCODE_DPAD_CENTER, true, false, false, promptShowing = true))
        assertEquals(TvKey.SeekForward, TvKeys.action(KeyEvent.KEYCODE_DPAD_RIGHT, false, false, false, promptShowing = true))
        assertTrue(TvKeys.isScrubKey(KeyEvent.KEYCODE_DPAD_LEFT))
        assertFalse(TvKeys.isScrubKey(KeyEvent.KEYCODE_DPAD_UP))
    }

    @Test fun tvGetsWiderMarginsLargerPostersAndType() {
        var tv = 0.dp to 0.dp
        var phone = 0.dp to 0.dp
        var tvBody = 0.sp
        var phoneBody = 0.sp
        compose.setContent {
            DipashTheme(tv = true) { tv = Dipash.spacing.screen to Dipash.spacing.poster; tvBody = MaterialTheme.typography.bodyMedium.fontSize }
            DipashTheme { phone = Dipash.spacing.screen to Dipash.spacing.poster; phoneBody = MaterialTheme.typography.bodyMedium.fontSize }
        }
        compose.waitForIdle()
        assertEquals(48.dp, tv.first)
        assertEquals(168.dp, tv.second)
        assertEquals("phones keep their margins", 20.dp, phone.first)
        assertEquals(120.dp, phone.second)
        assertTrue(tvBody.value > phoneBody.value)
        assertEquals(14f, phoneBody.value, 0.001f)
    }

    @Test fun streamListStartsOnTheFirstSource() {
        fun s(name: String, desc: String, url: String) = AddonStream("Add-on", name, desc, url, null, null, null, null, null, emptyMap(), emptyList())
        val state = StreamsState(
            StreamTarget(TitleType.Movie, "tt1", "Northern Lights"),
            listOf(AddonStreams("Torrentio", false, listOf(s("Torrentio\n1080p", "First.Source.1080p.WEB-DL", "https://x/1"), s("Torrentio\n720p", "Second.Source.720p", "https://x/2")))),
            hasStreamAddons = true,
        )
        compose.setContent {
            DipashTheme(tv = true) {
                CompositionLocalProvider(LocalTv provides true) {
                    StreamsContent(state, PaddingValues(), {}, {}, {}, {}, {}, {}, {})
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("firstSource").assertIsFocused()
    }
}
