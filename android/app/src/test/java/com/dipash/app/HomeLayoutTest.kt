package com.dipash.app

import com.dipash.app.core.data.home.HomeLayout
import com.dipash.app.core.data.home.RowInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    private val builtIn = HomeLayout.builtIn(tv = false)
    private fun addon(k: String) = RowInfo(HomeLayout.addonId(k), "Catalog $k", "Add-on")
    private val rows = builtIn + listOf(addon("a"), addon("b"))

    @Test fun defaultIsHomesOwnOrder() {
        assertEquals(rows.map { it.id }, HomeLayout().shown(rows))
        assertTrue(HomeLayout().isDefault)
    }

    @Test fun moveHideRenameAndReset() {
        var l = HomeLayout().move(rows, HomeLayout.TOP, -100) // to the top
        assertEquals(HomeLayout.TOP, l.shown(rows).first())
        l = l.hide(rows, HomeLayout.MOVIES, true)
        assertFalse(HomeLayout.MOVIES in l.shown(rows))
        assertTrue(l.isHidden(HomeLayout.MOVIES))
        l = l.rename(rows, HomeLayout.WATCHLIST, "  My list  ")
        assertEquals("My list", l.arrange(rows).first { it.id == HomeLayout.WATCHLIST }.title)
        assertEquals("Your Watchlist", l.rename(rows, HomeLayout.WATCHLIST, " ").arrange(rows).first { it.id == HomeLayout.WATCHLIST }.title)
        assertEquals(l, HomeLayout.decode(l.encode())) // kept as text
        assertEquals(HomeLayout(), HomeLayout.decode("not json"))
        assertTrue(HomeLayout().isDefault) // reset is the empty layout
    }

    @Test fun newAddonRowsComeLastAndRemovedOnesLeaveNoGap() {
        val l = HomeLayout().move(rows, HomeLayout.addonId("b"), -100).hide(rows, HomeLayout.NEW, true)
        // Add-on "a" removed, "c" installed.
        val now = builtIn + listOf(addon("b"), addon("c"))
        val shown = l.shown(now)
        assertEquals(HomeLayout.addonId("b"), shown.first())
        assertEquals(HomeLayout.addonId("c"), shown.last())
        assertFalse(HomeLayout.NEW in shown)
        // Moving a row while "a" is gone keeps a's stored place: it comes back where it was.
        val moved = l.move(now, HomeLayout.TOP, 1)
        val back = moved.shown(rows + addon("c"))
        assertEquals(l.shown(rows).indexOf(HomeLayout.addonId("a")), back.indexOf(HomeLayout.addonId("a")))
    }

    @Test fun tvAndPhoneShareOneLayout() {
        val l = HomeLayout().hide(rows, HomeLayout.SCENES, true).move(rows, HomeLayout.TOP, -100)
        val tv = HomeLayout.builtIn(tv = true)
        // The phone-only row is ignored on TV; the order chosen on the phone still applies there.
        assertEquals(HomeLayout.TOP, l.shown(tv).first())
        assertTrue(HomeLayout.FEATURED in l.shown(tv))
    }
}
