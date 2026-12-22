package com.dipash.app

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.player.DialogueIndex
import com.dipash.app.core.player.PlayerActivity
import com.dipash.app.feature.streams.LighterFile
import com.dipash.app.feature.streams.StreamFilter
import com.dipash.app.feature.streams.StreamMatch
import com.dipash.app.feature.streams.StreamPicker
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlinx.coroutines.launch
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Smaller file: lighter files of the same title only, same language first, and a switch that keeps the film playing. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
class LighterFileTest {
    private fun s(name: String, desc: String) = AddonStream("A", name, desc, "https://x/${desc.hashCode()}", null, null, null, null, null, emptyMap(), emptyList())
    private val match = StreamMatch.Expected("Obsession", 2024, null, movie = true)

    @After fun clear() { LighterFile.offer = null }

    private fun ready(vararg st: AddonStream, rules: StreamPicker.Rules = StreamPicker.Rules(title = "Obsession")) =
        LighterFile.ready(listOf(AddonStreams("A", false, st.toList())), match, null, true, false, "TB", rules)

    @Test fun onlyClearlySmallerFilesOfTheSameTitleSameLanguageFirst() {
        val now = s("[TB⚡] 1080p", "Obsession.2024.1080p.BluRay.x264 💾 9.0 GB")
        val opts = LighterFile.options(now, ready(
            now,
            s("[TB⚡] 1080p", "Obsession.2024.1080p.WEB.x264 💾 8.0 GB"), // not a quarter smaller
            s("[TB⚡] 720p", "Obsession.2024.720p.WEB.x264.HINDI 💾 1.9 GB"), // smaller, another language
            s("[TB⚡] 720p", "Obsession.2024.720p.BluRay.x264 💾 2.6 GB"),
            s("[TB⚡] 1080p", "Obsession.2024.1080p.WEB.HEVC 💾 3.9 GB"),
            s("[TB⚡] 720p", "Twisters.2024.720p.WEB.x264 💾 1.2 GB"), // another film: never
            s("[TB⚡] 1080p", "Obsession.2024.1080p.WEB.x264 no size"), // size unknown: can't promise smaller
        ))
        assertEquals(listOf("Obsession.2024.1080p.WEB.HEVC 💾 3.9 GB", "Obsession.2024.720p.BluRay.x264 💾 2.6 GB", "Obsession.2024.720p.WEB.x264.HINDI 💾 1.9 GB"), opts.map { it.stream.description })
        assertTrue(opts[0].sameLanguage); assertFalse(opts[2].sameLanguage)
        assertEquals("1080p · 3.9 GB", opts[0].label()); assertEquals("WEB · A", opts[0].detail())
        // Unknown size for the file playing: nothing is offered.
        assertTrue(LighterFile.options(s("[TB⚡] 1080p", "Obsession.2024.1080p.WEB"), ready(s("[TB⚡] 720p", "Obsession.2024.720p 💾 1 GB"))).isEmpty())
    }

    @Test fun streamFiltersApplyHere() {
        val now = s("[TB⚡] 1080p", "Obsession.2024.1080p.BluRay.x264 💾 9.0 GB")
        val rules = StreamPicker.Rules(filter = StreamFilter(hide = listOf("HEVC")), title = "Obsession")
        val opts = LighterFile.options(now, ready(now, s("[TB⚡] 1080p", "Obsession.2024.1080p.WEB.HEVC 💾 3.9 GB"), s("[TB⚡] 720p", "Obsession.2024.720p.WEB 💾 2 GB"), rules = rules))
        assertEquals(listOf("Obsession.2024.720p.WEB 💾 2 GB"), opts.map { it.stream.description })
    }

    @Test fun offeredAfterRepeatedStallsOnceItsReallyShown() {
        val c = LighterFile.StallCounter()
        assertFalse(c.stall(0)); assertFalse(c.stall(200_000)); assertFalse(c.stall(230_000)) // spread out: no
        assertTrue(c.stall(260_000)) // three within two minutes
        // Key window: not shown (no offer yet, a panel open, PiP): still due on the next stall.
        assertTrue(c.stall(270_000))
        c.shown()
        assertFalse(c.stall(280_000)) // shown once per file
    }

    /** Key window: slower add-ons answer after the video starts; a lighter file arriving then must still be offered. */
    @Test fun aLighterFileArrivingAfterPlaybackStartsIsOffered() = kotlinx.coroutines.runBlocking {
        val now = s("[TB⚡] 1080p", "Obsession.2024.1080p.BluRay.x264 💾 9.0 GB")
        val light = s("[TB⚡] 720p", "Obsession.2024.720p.WEB.x264 💾 2.0 GB")
        val lighter = s("[TB⚡] 720p", "Obsession.2024.720p.HEVC 💾 1.0 GB")
        val updates = kotlinx.coroutines.flow.MutableSharedFlow<List<StreamPicker.Choice>>(replay = 1)
        val job = launch(kotlinx.coroutines.Dispatchers.Unconfined) {
            LighterFile.follow("tt9001", now, updates) { LighterFile.Link("file:///x", emptyMap(), null, "A", "", emptyList()) }
        }
        updates.emit(ready(now)) // only the file playing has answered so far
        assertEquals(null, LighterFile.offerFor("tt9001"))
        updates.emit(ready(now, light)) // a slower add-on answers mid-film
        assertEquals(listOf(light), LighterFile.offerFor("tt9001")!!.options.map { it.stream })
        // The player switched to the 2 GB file: what arrives next is measured from it, and a refused file never returns.
        LighterFile.offer = LighterFile.offerFor("tt9001")!!.after(LighterFile.offerFor("tt9001")!!.options.single())
        LighterFile.refuse("tt9001", lighter)
        updates.emit(ready(now, light, lighter))
        assertEquals(light, LighterFile.offer!!.current)
        assertEquals(null, LighterFile.offerFor("tt9001")) // 1 GB is lighter than 2 GB, but it failed before
        job.cancel()
    }

    private fun launch(): ActivityScenario<PlayerActivity> {
        val app = ApplicationProvider.getApplicationContext<DipashApp>()
        val intent = Intent(app, PlayerActivity::class.java).putExtra("uri", "file:///nonexistent-big.mp4").putExtra("title", "Obsession")
            .putExtra("key", "tt9001").putExtra("switch", true).putExtra("release", "Obsession.2024.1080p.BluRay.x264-GRP")
        return ActivityScenario.launch<PlayerActivity>(intent)
    }

    private fun idle() = repeat(10) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }

    /** The first (missing) file's error can restart the player; wait until there is one. */
    private fun waitForPlayer(sc: ActivityScenario<PlayerActivity>) {
        val f = PlayerActivity::class.java.getDeclaredField("player").apply { isAccessible = true }
        repeat(50) {
            var ready = false
            sc.onActivity { a -> ready = f.get(a) != null }
            if (ready) return
            Thread.sleep(50); idle() // the saved place is read on another thread first
        }
    }

    private fun offer(): Pair<LighterFile.Offer, LighterFile.Option> {
        val now = s("[TB⚡] 1080p", "Obsession.2024.1080p.BluRay.x264-GRP 💾 9.0 GB")
        val light = s("[TB⚡] 720p", "Obsession.2024.720p.WEB.x264-OTHER 💾 1.9 GB")
        val opts = LighterFile.options(now, ready(now, light))
        val o = LighterFile.Offer("tt9001", now, 9.0, opts) {
            LighterFile.Link("file:///nonexistent-light.mp4", emptyMap(), "Obsession.2024.720p.WEB.x264-OTHER", "A", "720p", emptyList())
        }
        LighterFile.offer = o
        return o to opts.single()
    }

    @Test fun aFailedSwitchKeepsTheFilmPlaying() {
        launch().use { sc ->
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(30) }
            val (o, opt) = offer()
            waitForPlayer(sc)
            sc.onActivity { a -> a.holdSwitchErrors = true; a.switchToLighter(o, opt) }
            idle()
            sc.onActivity { a ->
                assertTrue(a.switching)
                assertEquals("file:///nonexistent-light.mp4", a.playingUri)
                a.switchBack() // the new file didn't open
                assertEquals("file:///nonexistent-big.mp4", a.playingUri) // back on the file that was playing
                assertFalse(a.switching)
                assertTrue(LighterFile.offerFor("tt9001") == null) // the file that failed isn't offered again
            }
        }
    }

    /** Key window: a lighter file that connects but never gets going must not leave the viewer stuck; a paused film stays paused. */
    @Test fun aSwitchThatHangsGoesBackAndKeepsThePause() {
        launch().use { sc ->
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(30) }
            waitForPlayer(sc)
            val f = PlayerActivity::class.java.getDeclaredField("player").apply { isAccessible = true }
            val (o, opt) = offer()
            sc.onActivity { a -> (f.get(a) as androidx.media3.common.Player).playWhenReady = false; a.holdSwitchErrors = true; a.switchToLighter(o, opt) }
            idle()
            sc.onActivity { a -> assertTrue(a.switching) }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(PlayerActivity.SWITCH_LIMIT_MS + 1_000))
            sc.onActivity { a ->
                assertFalse(a.switching) // given up after the time limit
                assertEquals("file:///nonexistent-big.mp4", a.playingUri)
                assertFalse((f.get(a) as androidx.media3.common.Player).playWhenReady) // still paused
            }
        }
    }

    @Test fun anAddedSubtitleIsCheckedAgainAfterASwitch() {
        launch().use { sc ->
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(30) }
            sc.onActivity { a ->
                a.testPosition = 1_000
                a.showSideSubtitle(listOf(DialogueIndex.Cue(0, 60_000, "We followed it.")), "English", "en", key = "sub-1")
                a.applyTimelineFix(1.0, 1_200) // saved for this subtitle with the 1080p file
            }
            val (o, opt) = offer()
            waitForPlayer(sc)
            sc.onActivity { a -> a.holdSwitchErrors = true; a.switchToLighter(o, opt) }
            idle()
            sc.onActivity { a ->
                assertTrue(a.switching)
                a.switchDone() // the new file started
                assertEquals("file:///nonexistent-light.mp4", a.playingUri)
                assertTrue(a.autoSyncState!!.startsWith("New file")) // no fix saved for this file yet: listening again
                a.undoAutoSync() // nothing to undo from before the switch
                assertEquals(1_200L, a.sideAutoMs) // the old fix stays as the starting guess
            }
        }
    }
}
