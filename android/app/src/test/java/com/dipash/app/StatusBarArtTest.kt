package com.dipash.app

import com.dipash.app.core.design.components.StatusBarArt
import com.dipash.app.navigation.isArtworkScreen
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner (via the key window): a white clock on the pale Sources page once the header picture scrolled away. */
class StatusBarArtTest {
    @Test fun iconsTurnDarkOnceTheHeaderPictureScrollsAway() {
        assertTrue(StatusBarArt.overArt(hasArt = true, firstIndex = 0, firstOffset = 0, firstSize = 780)) // at the top
        assertTrue(StatusBarArt.overArt(true, 0, 300, 780)) // most of the picture still behind the bar
        assertFalse(StatusBarArt.overArt(true, 0, 500, 780)) // past half: the pale page is behind it
        assertFalse(StatusBarArt.overArt(true, 3, 0, 0)) // scrolled into the list
        assertFalse(StatusBarArt.overArt(hasArt = false, firstIndex = 0, firstOffset = 0, firstSize = 400)) // Journal Home: no picture
        // Pages with header art (Home, title page, Sources) are the ones that report it.
        assertTrue(isArtworkScreen("streams") && isArtworkScreen("details/tt1") && !isArtworkScreen("settings"))
    }
}
