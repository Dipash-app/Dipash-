package com.dipash.app

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.player.StartMemory
import com.dipash.app.core.player.StartWatchdog
import com.dipash.app.feature.streams.BingeMatch
import com.dipash.app.feature.streams.StreamPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BingeAndStartTest {
    private fun s(name: String, file: String, url: String = "https://x/$file") =
        AddonStream("Comet", name, "$file\n💾 2.1 GB", url, null, null, file, null, null, emptyMap(), emptyList())

    @Test fun releaseGroups() {
        assertEquals("NTb", BingeMatch.releaseGroup("Show.S01E02.1080p.WEB-DL.DDP5.1.H.264-NTb.mkv"))
        assertEquals("FLUX", BingeMatch.releaseGroup("Show.S01E03.1080p.AMZN.WEB-DL.DDP5.1.H.265-FLUX"))
        assertEquals("SubsPlease", BingeMatch.releaseGroup("[SubsPlease] Show - 05 (1080p) [ABCD1234].mkv"))
        assertNull(BingeMatch.releaseGroup("Show.S01E02.1080p.WEB-DL"))
        assertNull(BingeMatch.releaseGroup("Show.S01E02.1080p.x264.mkv"))
        assertNull(BingeMatch.releaseGroup("A plain sentence about this file - nothing"))
        assertNull(BingeMatch.releaseGroup(null))
    }

    @Test fun sameReleaseWinsOnlyAsTieBreak() {
        val a = s("[TB+] Comet 1080p", "Show.S01E05.1080p.WEB-DL.DDP5.1.H.264-NTb.mkv")
        val b = s("[TB+] Comet 1080p", "Show.S01E05.1080p.WEB-DL.DDP5.1.H.264-FLUX.mkv")
        val groups = listOf(AddonStreams("Comet", false, listOf(a, b)))
        // No memory: add-on order.
        assertEquals(a, StreamPicker.best(groups, null, true, false)!!.stream)
        val like = BingeMatch.Like("FLUX", "1080p")
        assertEquals(b, StreamPicker.best(groups, null, true, false, like = like)!!.stream)
        assertEquals(b, StreamPicker.ideal(groups, null, true, false, like = like)!!.stream)
        // A better step in the order still wins over the same release at a lower one.
        val c = s("[TB+] Comet 720p", "Show.S01E05.720p.WEB-DL.DDP5.1.H.264-FLUX.mkv")
        val groups2 = listOf(AddonStreams("Comet", false, listOf(a, c)))
        assertEquals(a, StreamPicker.best(groups2, null, true, false, like = BingeMatch.Like("FLUX", "720p"))!!.stream)
    }

    @Test fun memoryPerShow() {
        val f = s("[TB+] Comet 1080p", "Show.S01E05.1080p.WEB-DL.DDP5.1.H.264-FLUX.mkv")
        BingeMatch.played("tt-test-show", f)
        assertEquals(BingeMatch.Like("FLUX", "1080p"), BingeMatch.likeFor("tt-test-show"))
        assertNull(BingeMatch.likeFor("tt-other"))
        BingeMatch.played("tt-test-show", s("[TB+] Comet 1080p", "Show.S01E06.1080p.WEB-DL"))
        assertNull(BingeMatch.likeFor("tt-test-show"))
    }

    @Test fun watchdog() {
        assertTrue(StartWatchdog.shouldSwitch(pictureUp = false, wantsToPlay = true, ready = false, userBusy = false))
        assertFalse(StartWatchdog.shouldSwitch(pictureUp = true, wantsToPlay = true, ready = false, userBusy = false))
        assertFalse(StartWatchdog.shouldSwitch(pictureUp = false, wantsToPlay = false, ready = false, userBusy = false))
        assertFalse(StartWatchdog.shouldSwitch(pictureUp = false, wantsToPlay = true, ready = true, userBusy = false))
        assertFalse(StartWatchdog.shouldSwitch(pictureUp = false, wantsToPlay = true, ready = false, userBusy = true))
        assertEquals("Comet took over 15 s to start · playing 1080p · TorBox", StartWatchdog.note("Comet", "1080p · TorBox"))
    }

    @Test fun startMemory() {
        var t = emptyList<Double>()
        repeat(10) { t = StartMemory.add(t, it.toDouble()) }
        assertEquals(StartMemory.KEEP, t.size)
        assertEquals(9.0, t.last(), 0.0)
        assertEquals(3.0, StartMemory.usual(listOf(1.0, 3.0, 40.0))!!, 0.0)
        assertEquals(2.5, StartMemory.usual(listOf(1.0, 2.0, 3.0, 40.0))!!, 0.0)
        assertNull(StartMemory.usual(emptyList()))
        assertEquals(listOf(1.5, 2.25), StartMemory.decode(StartMemory.encode(listOf(1.5, 2.25))))
        assertEquals("Comet | TB 2.0 s (this one), AIO 6.0 s",
            StartMemory.line(mapOf("AIO" to listOf(6.0), "Comet | TB" to listOf(2.0)), "Comet | TB"))
        assertNull(StartMemory.line(emptyMap(), null))
    }
}
