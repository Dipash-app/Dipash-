package com.dipash.app

import com.dipash.app.core.player.StartStep
import com.dipash.app.core.player.StartStep.Kind
import com.dipash.app.core.player.Stagger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 2.4.2: the start label's real steps (same wording as iOS) and the rating plate's stagger. */
class StartStepTest {
    private fun now(finding: Boolean = false, playerOpen: Boolean = false, opened: Boolean = false, picture: Boolean = false, failed: Boolean = false) =
        StartStep.now(finding, playerOpen, opened, picture, failed)

    @Test fun nothingStartingShowsNothing() {
        assertNull(now())
    }

    @Test fun findingIsLooking() {
        assertEquals(StartStep.LOOKING, now(finding = true))
    }

    @Test fun playerOpeningIsConnecting() {
        assertEquals(StartStep.CONNECTING, now(playerOpen = true))
        // Once the player has the stream, finding no longer matters.
        assertEquals(StartStep.CONNECTING, now(finding = true, playerOpen = true))
    }

    @Test fun openedWithoutPictureIsRolling() {
        assertEquals(StartStep.ROLLING, now(playerOpen = true, opened = true))
        assertEquals(StartStep.ROLLING, now(finding = true, playerOpen = true, opened = true))
    }

    @Test fun openedOnlyCountsWithThePlayerOpen() {
        assertNull(now(opened = true))
        assertEquals(StartStep.LOOKING, now(finding = true, opened = true))
    }

    @Test fun pictureHidesEveryStep() {
        assertNull(now(playerOpen = true, opened = true, picture = true))
        assertNull(now(playerOpen = true, picture = true))
        assertNull(now(finding = true, picture = true))
    }

    @Test fun failureHidesEveryStep() {
        assertNull(now(playerOpen = true, opened = true, failed = true))
        assertNull(now(playerOpen = true, failed = true))
        assertNull(now(finding = true, failed = true))
        assertNull(now(finding = true, playerOpen = true, opened = true, picture = true, failed = true))
    }

    @Test fun wordingMatchesIos() {
        assertEquals("Hunting for sources…", StartStep.LOOKING.text(Kind.MOVIE))
        assertEquals("Hunting for sources…", StartStep.LOOKING.text(Kind.VIDEO))
        assertEquals("Got one · warming it up", StartStep.CONNECTING.text(Kind.EPISODE))
        assertEquals("Here we go · rolling the movie", StartStep.ROLLING.text(Kind.MOVIE))
        assertEquals("Here we go · starting the episode", StartStep.ROLLING.text(Kind.EPISODE))
        assertEquals("Here we go", StartStep.ROLLING.text(Kind.VIDEO))
    }

    @Test fun kindFromTitle() {
        assertEquals(Kind.EPISODE, StartStep.kind(isMovie = false, episode = true))
        assertEquals(Kind.EPISODE, StartStep.kind(isMovie = null, episode = true))
        assertEquals(Kind.MOVIE, StartStep.kind(isMovie = true, episode = false))
        assertEquals(Kind.VIDEO, StartStep.kind(isMovie = false, episode = false))
        assertEquals(Kind.VIDEO, StartStep.kind(isMovie = null, episode = false))
    }

    @Test fun kindFromPlayerKey() {
        assertEquals(Kind.MOVIE, StartStep.kindForKey("tt0111161"))
        assertEquals(Kind.EPISODE, StartStep.kindForKey("tt0903747:1:4"))
        assertEquals(Kind.VIDEO, StartStep.kindForKey("file:///storage/emulated/0/Movies/clip.mp4"))
        assertEquals(Kind.VIDEO, StartStep.kindForKey("https://example.com/video.m3u8"))
        assertEquals(Kind.VIDEO, StartStep.kindForKey(""))
    }

    @Test fun staggerSteps180ms() {
        assertEquals(180, Stagger.STEP_MS)
        assertEquals(0, Stagger.delayMs(0, reduceMotion = false))
        assertEquals(180, Stagger.delayMs(1, reduceMotion = false))
        assertEquals(360, Stagger.delayMs(2, reduceMotion = false))
        assertEquals(1080, Stagger.delayMs(6, reduceMotion = false))
        assertEquals(0, Stagger.delayMs(-3, reduceMotion = false))
    }

    @Test fun staggerOffWithReduceMotion() {
        for (i in -1..6) assertEquals(0, Stagger.delayMs(i, reduceMotion = true))
    }
}
