package com.dipash.app

import com.dipash.app.feature.trailer.SilentTrailer
import com.dipash.app.feature.trailer.SilentTrailerMode
import com.dipash.app.feature.trailer.TrailerEvent
import com.dipash.app.feature.trailer.TrailerMachine
import com.dipash.app.feature.trailer.TrailerPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The silent trailer's pure rules: the setting, YouTube's visibility rule, the player page, and the phases. */
class SilentTrailerTest {
    private fun allowed(mode: SilentTrailerMode, tv: Boolean = false, phone: Boolean = true, powerSave: Boolean = false, wifi: Boolean = false) =
        SilentTrailer.allowed(mode, tv, phone, powerSave, wifi)

    @Test fun defaultIsWifiOnly() {
        assertEquals(SilentTrailerMode.WifiOnly, SilentTrailerMode.DEFAULT)
        assertEquals(SilentTrailerMode.WifiOnly, SilentTrailerMode.parse(null))
        assertEquals(SilentTrailerMode.WifiOnly, SilentTrailerMode.parse("nonsense"))
        assertEquals(SilentTrailerMode.Always, SilentTrailerMode.parse("Always"))
        assertEquals(listOf("Off", "Wi-Fi only", "Always"), SilentTrailerMode.entries.map { it.label })
    }

    @Test fun settingRules() {
        assertFalse(allowed(SilentTrailerMode.Off, wifi = true))
        assertTrue(allowed(SilentTrailerMode.WifiOnly, wifi = true))
        assertFalse(allowed(SilentTrailerMode.WifiOnly, wifi = false))
        assertTrue(allowed(SilentTrailerMode.Always, wifi = false))
    }

    @Test fun batterySaverCountsAsOff() {
        assertFalse(allowed(SilentTrailerMode.Always, powerSave = true))
        assertFalse(allowed(SilentTrailerMode.WifiOnly, wifi = true, powerSave = true))
    }

    @Test fun neverOnTvOrWideLayouts() {
        assertFalse(allowed(SilentTrailerMode.Always, tv = true))
        assertFalse(allowed(SilentTrailerMode.Always, phone = false))
    }

    @Test fun visibleFraction() {
        // A 200 px player in a 1000 px viewport.
        assertEquals(1f, SilentTrailer.visibleFraction(56, 200, 0, 1000), 0.001f)
        assertEquals(0.5f, SilentTrailer.visibleFraction(-100, 200, 0, 1000), 0.001f)
        assertEquals(0.25f, SilentTrailer.visibleFraction(-150, 200, 0, 1000), 0.001f)
        assertEquals(0f, SilentTrailer.visibleFraction(-300, 200, 0, 1000), 0.001f)
        assertEquals(0.5f, SilentTrailer.visibleFraction(900, 200, 0, 1000), 0.001f)
        assertEquals(0f, SilentTrailer.visibleFraction(0, 0, 0, 1000), 0.001f)
    }

    @Test fun playsOnlyWhenMoreThanHalfVisible() {
        assertTrue(SilentTrailer.mayPlay(1f))
        assertTrue(SilentTrailer.mayPlay(0.51f))
        assertFalse(SilentTrailer.mayPlay(0.5f))
        assertFalse(SilentTrailer.mayPlay(0f))
    }

    @Test fun minimumSize() {
        assertTrue(SilentTrailer.bigEnough(1080, 607))
        assertFalse(SilentTrailer.bigEnough(320, 180))
    }

    @Test fun pageIdentifiesTheAppAndKeepsYouTubesControls() {
        val html = SilentTrailer.page("dQw4w9WgXcQ")!!
        assertEquals("https://com.dipash.app", SilentTrailer.ORIGIN)
        assertTrue(html.contains("https://www.youtube.com/iframe_api"))
        assertTrue(html.contains("videoId:'dQw4w9WgXcQ'"))
        assertTrue(html.contains("enablejsapi:1"))
        assertTrue(html.contains("origin:'https://com.dipash.app'"))
        assertTrue(html.contains("mute:1"))
        assertTrue(html.contains("autoplay:0"))
        assertFalse(html.contains("controls"))
        assertFalse(html.contains("pointer-events"))
        assertFalse(html.contains("opacity"))
        assertFalse(html.contains("transform"))
        assertTrue(html.contains("player.unMute()") && html.contains("player.mute()"))
        assertTrue(html.contains("strict-origin-when-cross-origin"))
    }

    @Test fun badIdsNeverReachThePage() {
        assertNull(SilentTrailer.page("x'});alert(1)//"))
        assertNull(SilentTrailer.page("short"))
        assertFalse(SilentTrailer.validId(null))
        assertTrue(SilentTrailer.validId("a-b_c123XYZ"))
    }

    private fun run(vararg events: TrailerEvent) = events.fold(TrailerPhase.Waiting) { p, e -> TrailerMachine.next(p, e) }

    @Test fun stillThenPlayingThenEndedBackToStill() {
        assertEquals(TrailerPhase.Loading, run(TrailerEvent.Load))
        assertTrue(TrailerMachine.showsStill(TrailerPhase.Loading))
        assertFalse(TrailerMachine.playerShown(TrailerPhase.Loading))
        // Ready but hidden until the cover's 5 seconds are over; only Show makes the player visible.
        assertEquals(TrailerPhase.Cued, run(TrailerEvent.Load, TrailerEvent.Ready))
        assertTrue(TrailerMachine.hasPlayer(TrailerPhase.Cued))
        assertFalse(TrailerMachine.playerShown(TrailerPhase.Cued))
        assertFalse(TrailerMachine.blursCover(TrailerPhase.Cued))
        assertEquals(TrailerPhase.Cued, run(TrailerEvent.Load, TrailerEvent.Ready, TrailerEvent.State(1)))
        assertEquals(TrailerPhase.Starting, run(TrailerEvent.Load, TrailerEvent.Ready, TrailerEvent.Show))
        assertTrue(TrailerMachine.blursCover(TrailerPhase.Starting))
        assertEquals(TrailerPhase.Waiting, run(TrailerEvent.Show))
        assertEquals(TrailerPhase.Starting, run(TrailerEvent.Load, TrailerEvent.Ready, TrailerEvent.Show, TrailerEvent.State(3)))
        val playing = run(TrailerEvent.Load, TrailerEvent.Ready, TrailerEvent.Show, TrailerEvent.State(1))
        assertEquals(TrailerPhase.Playing, playing)
        assertTrue(TrailerMachine.showsMute(playing))
        assertFalse(TrailerMachine.showsStill(playing))
        val ended = TrailerMachine.next(playing, TrailerEvent.State(0))
        assertEquals(TrailerPhase.Done, ended)
        assertTrue(TrailerMachine.showsStill(ended))
        assertFalse(TrailerMachine.hasPlayer(ended))
        // Once: nothing starts it again on this page.
        assertEquals(TrailerPhase.Done, TrailerMachine.next(ended, TrailerEvent.Load))
    }

    @Test fun errorsLeaveTheStill() {
        assertEquals(TrailerPhase.Done, run(TrailerEvent.Load, TrailerEvent.Failed))
        assertEquals(TrailerPhase.Done, run(TrailerEvent.Load, TrailerEvent.Ready, TrailerEvent.Failed))
        assertEquals(TrailerPhase.Done, run(TrailerEvent.Load, TrailerEvent.Ready, TrailerEvent.Show, TrailerEvent.State(1), TrailerEvent.Failed))
    }

    @Test fun scrollingAwayOrLeavingStopsIt() {
        val playing = run(TrailerEvent.Load, TrailerEvent.Ready, TrailerEvent.Show, TrailerEvent.State(1))
        assertEquals(TrailerPhase.Done, TrailerMachine.next(playing, TrailerEvent.Hidden))
        // A hidden, ready player is stopped and destroyed the same way.
        assertEquals(TrailerPhase.Done, run(TrailerEvent.Load, TrailerEvent.Ready, TrailerEvent.Hidden))
        assertEquals(TrailerPhase.Done, run(TrailerEvent.Load, TrailerEvent.Ready, TrailerEvent.Leave))
        assertEquals(TrailerPhase.Done, TrailerMachine.next(playing, TrailerEvent.Leave))
        assertEquals(TrailerPhase.Done, TrailerMachine.next(playing, TrailerEvent.Watch))
        assertEquals(TrailerPhase.Done, run(TrailerEvent.Load, TrailerEvent.Hidden))
        // Not started yet: scrolling or a moment in the background just waits; Watch cancels it for good.
        assertEquals(TrailerPhase.Waiting, run(TrailerEvent.Hidden))
        assertEquals(TrailerPhase.Waiting, run(TrailerEvent.Leave))
        assertEquals(TrailerPhase.Done, run(TrailerEvent.Watch))
    }

    @Test fun userPauseKeepsThePlayer() {
        val paused = run(TrailerEvent.Load, TrailerEvent.Ready, TrailerEvent.Show, TrailerEvent.State(1), TrailerEvent.State(2))
        assertEquals(TrailerPhase.Playing, paused)
    }

    @Test fun aMissingWebViewFailsQuietly() {
        // Android System WebView missing, disabled or updating: creating it throws. The page keeps its cover.
        var failed = 0
        val made = com.dipash.app.feature.trailer.TrailerGuard.build(onFailed = { failed++ }) { throw RuntimeException("No WebView installed") }
        assertNull(made)
        assertEquals(1, failed)
        assertEquals(TrailerPhase.Done, TrailerMachine.next(TrailerPhase.Loading, TrailerEvent.Failed))
        // Also errors that aren't exceptions (a broken WebView package can fail to link).
        assertNull(com.dipash.app.feature.trailer.TrailerGuard.build(onFailed = { failed++ }) { throw UnsatisfiedLinkError("libwebviewchromium") })
        assertEquals(2, failed)
        // Created fine: no failure.
        assertEquals("ok", com.dipash.app.feature.trailer.TrailerGuard.build(onFailed = { failed++ }) { "ok" })
        assertEquals(2, failed)
        // Running out of memory isn't swallowed.
        try { com.dipash.app.feature.trailer.TrailerGuard.build(onFailed = { failed++ }) { throw OutOfMemoryError() }; org.junit.Assert.fail() } catch (_: OutOfMemoryError) {}
        assertEquals(2, failed)
    }

    @Test fun zoomedTrailerSetting() {
        assertFalse(com.dipash.app.core.data.settings.AppSettings().zoomedTrailer)
        assertFalse(com.dipash.app.feature.settings.ZoomedTrailerSetting.DEFAULT)
        // Offered only while the silent trailer can play.
        assertFalse(com.dipash.app.feature.settings.ZoomedTrailerSetting.shown(SilentTrailerMode.Off))
        assertTrue(com.dipash.app.feature.settings.ZoomedTrailerSetting.shown(SilentTrailerMode.WifiOnly))
        assertTrue(com.dipash.app.feature.settings.ZoomedTrailerSetting.shown(SilentTrailerMode.Always))
        assertTrue(com.dipash.app.feature.settings.ZOOMED_TRAILER_NOTE.contains("This goes against YouTube's rules for its player"))
    }

    @Test fun onlyTheZoomedTrailerHidesYouTubesControls() {
        val normal = SilentTrailer.playerVars().toMap()
        assertFalse(normal.containsKey("controls"))
        val zoomed = SilentTrailer.playerVars(zoomed = true).toMap()
        assertEquals("0", zoomed["controls"])
        // Everything that identifies the app and keeps it muted and once stays the same.
        for (k in listOf("origin", "enablejsapi", "mute", "autoplay", "playsinline")) assertEquals(normal[k], zoomed[k])
        assertTrue(SilentTrailer.page("abcdefghijk")!!.let { !it.contains("controls:0") })
        assertTrue(SilentTrailer.page("abcdefghijk", zoomed = true)!!.contains("controls:0"))
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk", SilentTrailer.watchUrl("abcdefghijk"))
        assertNull(SilentTrailer.watchUrl("bad id"))
    }
}
