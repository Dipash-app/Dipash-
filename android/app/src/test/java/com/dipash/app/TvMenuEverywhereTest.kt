package com.dipash.app

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Owner, 2.13.2 TV: "Back does goes back one step a time and I dont know how to go to home, it takes multiple clicks,
 * the left button in the remote should open it". The whole app with the remote: Discover → a title → a person, then
 * Left until the side menu, then OK on Home lands on Home with nothing left behind to Back through.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class TvMenuEverywhereTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun warmUpNativeGraphics() {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
    }

    private fun settle() { repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }

    private fun press(code: Int) {
        compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        settle()
    }

    /** Discover → a title page → a person's page, opened the way cards and the cast row open them. */
    private fun openPersonFromDiscover() {
        settle()
        compose.onNodeWithTag("tvHome").assertExists()
        compose.runOnIdle { compose.activity.container.pendingSearch.value = "" }
        settle()
        compose.onNodeWithTag("tvRailItem:discover").assertExists()
        compose.runOnIdle { compose.activity.container.pendingRoute.value = "details/movie/tt0000101" }
        settle()
        compose.onNodeWithTag("tvDetails").assertExists()
        compose.runOnIdle { compose.activity.container.pendingRoute.value = "person/31" }
        settle()
        compose.onNodeWithTag("tvPerson").assertExists()
        // The menu stays away while the remote is on the page.
        compose.onNodeWithTag("tvRail").assertDoesNotExist()
    }

    private fun leftUntilTheMenu() {
        var n = 0
        while (n < 8 && !compose.onNodeWithTag("tvRail").isDisplayedSafely()) { press(KeyEvent.KEYCODE_DPAD_LEFT); n++ }
        compose.onNodeWithTag("tvRail").assertExists()
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.isDisplayedSafely() =
        runCatching { assertExists(); true }.getOrDefault(false)

    @Test fun leftFromAPersonPageOpensTheMenuAndHomeIsOnePress() {
        openPersonFromDiscover()
        leftUntilTheMenu()
        // It opens at the tab the pages came from.
        compose.onNodeWithTag("tvRailItem:discover").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP)
        compose.onNodeWithTag("tvRailItem:home").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.onNodeWithTag("tvHome").assertExists()
        compose.onNodeWithTag("tvPerson").assertDoesNotExist()
        compose.onNodeWithTag("tvRailItem:home").assertIsFocused()
        // Nothing behind Home: Back from the menu asks to leave instead of stepping back through old pages.
        press(KeyEvent.KEYCODE_BACK)
        assertEquals("Press Back again to leave Dipash", ShadowToast.getTextOfLatestToast())
        compose.onNodeWithTag("tvHome").assertExists()
        compose.onNodeWithTag("tvDetails").assertDoesNotExist()
        compose.onNodeWithTag("tvPerson").assertDoesNotExist()
    }

    @Test fun backWithTheMenuOpenOnADeepPageGoesHome() {
        openPersonFromDiscover()
        leftUntilTheMenu()
        press(KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("tvHome").assertExists()
        compose.onNodeWithTag("tvPerson").assertDoesNotExist()
        compose.onNodeWithTag("tvRailItem:home").assertIsFocused()
    }

    @Test fun rightOutOfTheMenuClosesItOverADeepPage() {
        openPersonFromDiscover()
        leftUntilTheMenu()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithTag("tvPerson").assertExists()
        compose.onNodeWithTag("tvRail").assertDoesNotExist()
        compose.onNodeWithTag("tvPersonRetry").assertIsFocused()
    }

    @Test fun theCurrentTabFromADeepPageGoesBackToThatTab() {
        openPersonFromDiscover()
        leftUntilTheMenu()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.onNodeWithTag("tvPerson").assertDoesNotExist()
        compose.onNodeWithTag("tvDetails").assertDoesNotExist()
        compose.onNodeWithTag("tvSearch").assertExists()
    }
}
