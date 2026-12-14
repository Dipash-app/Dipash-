package com.dipash.app

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.data.addons.PreparedLinks
import com.dipash.app.core.player.StartWatchdog
import com.dipash.app.feature.streams.StreamPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner on 2.13.1 TV: "on lot of videos requested stream not found, it plays when select source manually". One-tap
 * Play took debrid links the add-on hadn't marked ready, and the add-on answered with a short clip saying so.
 */
class OneTapClipTest {
    private fun s(name: String, desc: String) = AddonStream("Comet", name, desc, "https://addon/playback/${desc.hashCode()}", null, null, null, null, null, emptyMap(), emptyList())
    private fun g(vararg x: AddonStream) = listOf(AddonStreams("Comet", false, x.toList()))

    @Test fun anUnmarkedLinkFromAnAddonThatMarksReadyOnesIsNotReady() {
        val notReady = s("[TB] Comet 1080p", "Film.1080p.WEB-DL.x264 💾 4 GB")
        val ready = s("[TB⚡] Comet 720p", "Film.720p.WEB-DL.x264 💾 2 GB")
        assertEquals(ready, StreamPicker.best(g(notReady, ready), null, true, false, "TB")!!.stream)
        // Alone, it is not taken either (the list opens instead of playing a "not found" clip).
        assertNull(StreamPicker.best(g(notReady, s("[TB⚡] Comet 480p CAM", "Film.CAM.mkv")), null, true, false, "TB"))
    }

    @Test fun waitingAndDownloadMarksMeanNotReady() {
        for (name in listOf("[TB⏳] 1080p", "[TB⬇️] 1080p", "[TB] 1080p uncached", "[TB] 1080p download")) {
            assertNull(name, StreamPicker.best(g(s(name, "Film.1080p.WEB-DL.x264 💾 4 GB")), null, true, false, "TB"))
        }
    }

    @Test fun anAddonThatMarksNothingStillPlays() {
        // Some add-ons list only ready links and mark none: those still count as ready.
        val plain = s("[TB] 1080p", "Film.1080p.WEB-DL.x264 💾 4 GB")
        assertTrue(StreamPicker.best(g(plain), null, true, false, "TB")!!.instant)
    }

    @Test fun aShortClipInsteadOfTheVideoIsAFailedSource() {
        assertTrue(StartWatchdog.isPlaceholder(8_000, 0))
        assertTrue(StartWatchdog.isPlaceholder(30_000, 110 * 60_000L))
        assertFalse(StartWatchdog.isPlaceholder(0, 0)) // length not known yet
        assertFalse(StartWatchdog.isPlaceholder(42 * 60_000L, 45 * 60_000L)) // the real episode
        assertFalse(StartWatchdog.isPlaceholder(40_000, 60_000)) // a title that really is under a minute
    }

    @Test fun aPreparedLinkIsForOneEpisodeOnly() {
        val links = PreparedLinks { 1_000L }
        // A season pack listed without a file index: the link made for S1 E3 must not play for S1 E4.
        links.put("abc", null, "https://cdn/e3", 1 to 3)
        assertEquals("https://cdn/e3", links.get("abc", null, 1 to 3))
        assertNull(links.get("abc", null, 1 to 4))
        assertNull(links.get("abc", null))
        assertEquals("abc|-1|S1E3", PreparedLinks.key("ABC", null, 1 to 3))
    }

    @Test fun playbackInfoSaysWhyThisStream() {
        assertEquals("Chosen by Dipash · Comet · link marked ready · [TB⚡] Comet 1080p",
            StreamPicker.why(s("[TB⚡] Comet\n1080p", "Film.1080p.WEB-DL"), oneTap = true))
        assertEquals("Picked by you · Comet · link not marked ready · [TB] 1080p", StreamPicker.why(s("[TB] 1080p", "Film.1080p"), oneTap = false))
        val torrent = AddonStream("Torrentio", "Torrentio\n1080p", "Film.1080p", null, "abc", 1, null, null, null, emptyMap(), emptyList())
        assertEquals("Chosen by Dipash · Torrentio · torrent through the service · Torrentio 1080p", StreamPicker.why(torrent, oneTap = true))
    }
}
