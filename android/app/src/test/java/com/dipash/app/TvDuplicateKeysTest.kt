package com.dipash.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.design.components.uniqueKeys
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.streams.StreamTarget
import com.dipash.app.feature.streams.StreamsState
import com.dipash.app.feature.tv.TvBrowse
import com.dipash.app.feature.tv.TvSources
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Owner, 2.13.3 TV: "It crashed when clicked on show links button". Comet listed one StremThru link twice with the
 * same text (no torrent hash), and the TV source list used that text as the list key: "Key … was already used".
 * Every TV list now makes its keys unique, so add-on or catalogue data that repeats can't close the app.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class TvDuplicateKeysTest {
    @get:Rule val compose = createComposeRule()

    @Before fun warmUpNativeGraphics() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    private fun settle() { repeat(6) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    /** The owner's link: a debrid (StremThru) url, no info hash, the same text twice. */
    private fun ramayana(addon: String) = AddonStream(
        addon, "Comet | TB\n[TB⚡] Comet 1080p",
        "📄 www.1TamilMV.de - Ramayana (2026) Tamil TRUE WEB-DL - 1080p - AVC - (DD+5.1 ATMOS - 768Kbps and AAC) - 6.5GB - ESub.mkv\n💾 6.5 GB 🔎 StremThru",
        "https://example.invalid/stremthru/ramayana.mkv", null, null,
        "www.1TamilMV.de - Ramayana (2026) Tamil TRUE WEB-DL - 1080p - AVC - ESub.mkv", null, null, emptyMap(), emptyList(), null,
    )

    @Test fun keysThatRepeatGetACounterAndTheFirstStaysAsItIs() {
        assertEquals(listOf("a", "b", "a\u00012", "a\u00013"), uniqueKeys(listOf("a", "b", "a", "a")) { it })
        val keys = uniqueKeys(listOf(1, 1, 2)) { it }
        assertEquals(3, keys.toSet().size)
        assertEquals(1, keys[0])
    }

    @Test fun twoIdenticalLinksFromOneAddOnAndTwoAddOnsWithOneName() {
        val picked = mutableListOf<Int>()
        val one = ramayana("Comet")
        val state = StreamsState(
            target = StreamTarget.forMovie(Title("tt0000777", TitleType.Movie, "Ramayana", year = "2026")),
            groups = listOf(
                AddonStreams("Comet", false, listOf(one, one.copy())),
                AddonStreams("Comet", false, listOf(one.copy())),
            ),
            debridName = "TorBox",
        )
        compose.setContent {
            DipashTheme(tv = true) {
                CompositionLocalProvider(LocalTv provides true) {
                    TvSources(
                        state, onPick = { s -> picked += System.identityHashCode(s) }, onFilter = {}, onRefresh = {}, onCancelResolve = {},
                        onManageAddons = {}, onConnectDebrid = {},
                    )
                }
            }
        }
        settle()
        assertEquals(3, compose.onAllNodesWithTag("tvSource").fetchSemanticsNodes().size)
        compose.onAllNodesWithTag("tvSource")[0].assertIsFocused()
        // The remote moves through all three, each its own place in the list.
        press(Key.DirectionDown)
        compose.onAllNodesWithTag("tvSource")[1].assertIsFocused()
        press(Key.DirectionDown)
        compose.onAllNodesWithTag("tvSource")[2].assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, picked.size)
    }

    @Test fun aCatalogueListingTheSameTitleTwice() {
        val t = Title("tt0000888", TitleType.Movie, "Twice Listed", year = "2024")
        val state = com.dipash.app.feature.discover.BrowseState(items = listOf(t, t.copy(), Title("tt0000889", TitleType.Movie, "Other")))
        compose.setContent {
            DipashTheme(tv = true) {
                CompositionLocalProvider(LocalTv provides true) { TvBrowse("Catalogue", state, {}, {}, {}) }
            }
        }
        settle()
        assertEquals(3, compose.onAllNodesWithTag("tvBrowseItem:0").fetchSemanticsNodes().size +
            compose.onAllNodesWithTag("tvBrowseItem:1").fetchSemanticsNodes().size +
            compose.onAllNodesWithTag("tvBrowseItem:2").fetchSemanticsNodes().size)
    }
}
