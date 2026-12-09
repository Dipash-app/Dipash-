package com.dipash.app

import android.content.pm.PackageManager
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.player.TvKey
import com.dipash.app.core.player.TvKeys
import com.dipash.app.core.player.TvScrub
import com.dipash.app.core.tv.NextEpisode
import com.dipash.app.core.tv.TvDeepLink
import com.dipash.app.core.tv.TvRemote
import com.dipash.app.core.tv.VoiceSearch
import com.dipash.app.core.tv.WatchNext
import com.dipash.app.core.tv.WatchNextAction
import com.dipash.app.core.tv.WatchNextKind
import com.dipash.app.core.tv.WatchNextRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** 2.5.0: Android TV home screen (Watch Next), voice and system search, Fire TV remote keys. */
@RunWith(AndroidJUnit4::class)
class TvLauncherTest {
    private fun entry(key: String, position: Long, duration: Long = 3_000_000, finished: Boolean = false, title: String = "Film", uri: String = "https://x/v.mkv") =
        PlaybackEntry(key, uri, title, "Torrentio", position, duration, finished, updatedAt = 1_700_000_000_000)

    // ---------- Watch Next ----------

    @Test fun oneCardPerTitle() {
        assertEquals("tt0903747", WatchNextRules.programKey("tt0903747:2:5"))
        assertEquals("tt0111161", WatchNextRules.programKey("tt0111161"))
        assertEquals("content://media/1", WatchNextRules.programKey("content://media/1"))
        assertEquals("not an episode key", "tt0903747:x:5", WatchNextRules.programKey("tt0903747:x:5"))
    }

    @Test fun partWatchedFilmIsContinue() {
        val a = WatchNextRules.decide(entry("tt0111161", 600_000, title = "The Shawshank Redemption"), null, null) as WatchNextAction.Publish
        assertEquals(WatchNextKind.Continue, a.kind)
        assertEquals("tt0111161", a.programKey)
        assertEquals("The Shawshank Redemption", a.title)
        assertEquals(600_000, a.positionMs)
        assertEquals(3_000_000, a.durationMs)
        assertEquals(1_700_000_000_000, a.engagedAt)
        assertEquals("https://images.metahub.space/poster/medium/tt0111161/img", a.artwork)
        assertFalse(a.wideArtwork)
        assertNull(a.season)
        assertEquals(TvDeepLink.Target.Resume("tt0111161"), TvDeepLink.parse(a.link))
    }

    @Test fun partWatchedEpisodeIsContinueWithEpisodeLine() {
        val a = WatchNextRules.decide(entry("tt0903747:2:5", 400_000, title = "Breaking Bad · S2 E5 · Breakage"), null, null) as WatchNextAction.Publish
        assertEquals(WatchNextKind.Continue, a.kind)
        assertEquals("tt0903747", a.programKey)
        assertEquals("tt0903747:2:5", a.entryKey)
        assertEquals("Breaking Bad", a.title)
        assertEquals("Breakage", a.episodeTitle)
        assertEquals(2, a.season)
        assertEquals(5, a.episode)
        assertTrue(a.wideArtwork)
        assertEquals(TvDeepLink.Target.Resume("tt0903747:2:5"), TvDeepLink.parse(a.link))
    }

    @Test fun finishedEpisodeWithNextIsNext() {
        val next = NextEpisode(2, 6, "Peekaboo", "https://img/s2e6.jpg")
        val a = WatchNextRules.decide(entry("tt0903747:2:5", 0, finished = true, title = "Breaking Bad · S2 E5 · Breakage"), next, "tt0903747:2:5") as WatchNextAction.Publish
        assertEquals(WatchNextKind.Next, a.kind)
        assertEquals("tt0903747", a.programKey)
        assertEquals("tt0903747:2:6", a.entryKey)
        assertEquals("Peekaboo", a.episodeTitle)
        assertEquals(6, a.episode)
        assertEquals(0, a.positionMs)
        assertEquals("https://img/s2e6.jpg", a.artwork)
        assertEquals("the next episode opens the show's page: nothing plays by itself", TvDeepLink.Target.Title("series", "tt0903747"), TvDeepLink.parse(a.link))
    }

    @Test fun finishedWithoutNextRemoves() {
        assertEquals(WatchNextAction.Remove("tt0111161"), WatchNextRules.decide(entry("tt0111161", 0, finished = true), null, "tt0111161"))
        assertEquals("caught up on a show", WatchNextAction.Remove("tt0903747"), WatchNextRules.decide(entry("tt0903747:5:16", 0, finished = true), null, "tt0903747:5:16"))
    }

    @Test fun briefOpenOnlyRemovesItsOwnCard() {
        assertEquals("rewound to the start: off the row, like Continue Watching", WatchNextAction.Remove("tt0111161"), WatchNextRules.decide(entry("tt0111161", 10_000), null, "tt0111161"))
        assertEquals("a peek at another episode leaves the show's card", WatchNextAction.Keep, WatchNextRules.decide(entry("tt0903747:3:1", 10_000), null, "tt0903747:2:5"))
        assertEquals(WatchNextAction.Keep, WatchNextRules.decide(entry("tt0111161", 30_000), null, null))
        assertEquals("no link to resume (marked by hand)", WatchNextAction.Keep, WatchNextRules.decide(entry("tt0111161", 600_000, uri = ""), null, null))
    }

    @Test fun removedFromContinueWatching() {
        assertTrue(WatchNextRules.removeOnDelete("tt0111161", "tt0111161"))
        assertFalse(WatchNextRules.removeOnDelete("tt0903747:2:5", "tt0903747:2:6"))
        assertFalse(WatchNextRules.removeOnDelete("tt0111161", null))
    }

    @Test fun episodeNames() {
        assertEquals("Pilot", WatchNextRules.episodeName("S1 E1 · Pilot"))
        assertNull(WatchNextRules.episodeName("S1 E1"))
        assertEquals("Part 2", WatchNextRules.episodeName("Part 2"))
        assertNull(WatchNextRules.episodeName(null))
    }

    @Test fun offOnPhonesAndFireTv() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val wn = WatchNext(context, CoroutineScope(Dispatchers.Unconfined), { error("not used") }, { error("not used") })
        assertFalse("a phone", wn.enabled)
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        val fire = WatchNext(context, CoroutineScope(Dispatchers.Unconfined), { error("not used") }, { error("not used") })
        assertTrue(WatchNext.isTv(context))
        assertFalse("a TV without the launcher's provider (Fire TV)", fire.enabled)
        fire.onProgressSaved("tt0111161") // does nothing, never touches history
        fire.onHistoryCleared()
    }

    // ---------- deep links ----------

    @Test fun deepLinksRoundTrip() {
        for (key in listOf("tt0111161", "tt0903747:2:5", "content://com.android.providers/document/primary%3AMovies%2Fa b.mkv", "https://host/v.m3u8?x=1&y=2", "a+b c")) {
            assertEquals(key, (TvDeepLink.parse(TvDeepLink.play(key)) as TvDeepLink.Target.Resume).key)
        }
        assertEquals(TvDeepLink.Target.Title("movie", "tt0111161"), TvDeepLink.parse(TvDeepLink.title("movie", "tt0111161")))
    }

    @Test fun deepLinksRejectAnythingElse() {
        assertNull(TvDeepLink.parse(null))
        assertNull(TvDeepLink.parse("dipash://play/"))
        assertNull(TvDeepLink.parse("dipash://install?url=https%3A%2F%2Fa.b%2Fmanifest.json"))
        assertNull(TvDeepLink.parse("https://play/tt0111161"))
        assertNull(TvDeepLink.parse("dipash://title/game/tt0111161"))
        assertNull(TvDeepLink.parse("dipash://title/movie/../../etc"))
        assertNull(TvDeepLink.parse("dipash://title/movie/tt0111161/extra"))
        assertNull(TvDeepLink.parse("dipash://play/%0Abad"))
        assertNull(TvDeepLink.parse("dipash://play/" + "a".repeat(5000)))
    }

    // ---------- voice and system search ----------

    @Test fun voiceResults() {
        assertEquals("the dark knight", VoiceSearch.best(listOf("  the dark knight ", "the dark night")))
        assertEquals("second", VoiceSearch.best(listOf(" ", "second")))
        assertNull(VoiceSearch.best(null))
        assertNull(VoiceSearch.best(emptyList()))
    }

    @Test fun searchTextIsCleaned() {
        assertEquals("breaking bad", VoiceSearch.clean("breaking\nbad\u0000"))
        assertEquals(VoiceSearch.MAX_QUERY, VoiceSearch.clean("x".repeat(500))!!.length)
        assertNull(VoiceSearch.clean("   "))
        assertNull(VoiceSearch.clean(null))
    }

    @Test fun searchKeyOpensSearch() {
        assertTrue(TvRemote.opensSearch(KeyEvent.KEYCODE_SEARCH))
        assertFalse(TvRemote.opensSearch(KeyEvent.KEYCODE_MENU))
    }

    // ---------- Fire TV remote in the player ----------

    @Test fun mediaKeysWorkWhateverIsShowing() {
        for ((controls, panel) in listOf(false to false, true to false, false to true)) {
            assertEquals(TvKey.TogglePlay, TvKeys.action(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, controls, false, panel))
            assertEquals(TvKey.Play, TvKeys.action(KeyEvent.KEYCODE_MEDIA_PLAY, controls, false, panel))
            assertEquals(TvKey.Pause, TvKeys.action(KeyEvent.KEYCODE_MEDIA_PAUSE, controls, false, panel))
            assertEquals(TvKey.ScrubBack, TvKeys.action(KeyEvent.KEYCODE_MEDIA_REWIND, controls, false, panel))
            assertEquals(TvKey.ScrubForward, TvKeys.action(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, controls, false, panel))
        }
        assertEquals("locked: left alone", TvKey.PassThrough, TvKeys.action(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, false, locked = true, panelOpen = false))
    }

    @Test fun menuKeyStepsThroughControlsAndTools() {
        assertEquals(TvKey.ShowControls, TvKeys.action(KeyEvent.KEYCODE_MENU, controlsShowing = false, locked = false, panelOpen = false))
        assertEquals(TvKey.OpenTools, TvKeys.action(KeyEvent.KEYCODE_MENU, controlsShowing = true, locked = false, panelOpen = false))
        assertEquals(TvKey.ClosePanel, TvKeys.action(KeyEvent.KEYCODE_MENU, controlsShowing = false, locked = false, panelOpen = true))
        assertEquals(TvKey.PassThrough, TvKeys.action(KeyEvent.KEYCODE_BACK, true, false, true))
    }

    @Test fun holdingFastForwardSpeedsUp() {
        val hour = 3_600_000L
        assertEquals(TvScrub.FINE_MS, TvScrub.stepMs(0, hour))
        assertEquals(TvScrub.FAST_MS, TvScrub.stepMs(TvScrub.FAST_AFTER, hour))
        assertEquals(TvScrub.FASTEST_MS, TvScrub.stepMs(TvScrub.FASTEST_AFTER, hour))
    }
}
