package com.dipash.app

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.data.addons.PreparedLinks
import com.dipash.app.feature.streams.StreamPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prepare links (2.3.1): one-tap Play's top choices in [StreamPicker.best]'s order, and the prepared-link cache. */
class PrepareLinksTest {
    private fun link(name: String, desc: String) =
        AddonStream("A", name, desc, "https://x/${desc.hashCode()}", null, null, null, null, null, emptyMap(), emptyList())
    private fun torrent(name: String, desc: String, hash: String, fileIdx: Int? = null) =
        AddonStream("A", name, desc, null, hash, fileIdx, null, null, null, emptyMap(), emptyList())
    private fun g(vararg streams: AddonStream) = listOf(AddonStreams("A", false, streams.toList()))

    private val tb1080 = link("[TB⚡] 1080p", "Film.1080p.BluRay.x264 💾 8.1 GB")
    private val tb720 = link("[TB⚡] 720p", "Film.720p.BluRay.x264 💾 4.0 GB")
    private val rd1080 = link("[RD⚡] 1080p", "Film.1080p.BluRay.x264 💾 7.2 GB")
    private val rd720 = link("[RD⚡] 720p", "Film.720p.BluRay.x264 💾 3.1 GB")

    @Test fun topFollowsBestsOrder() {
        val groups = g(rd720, rd1080, tb720, tb1080)
        val top = StreamPicker.top(4, groups, null, true, false)
        assertEquals(listOf(tb1080, tb720, rd1080, rd720), top.map { it.stream })
        assertEquals(StreamPicker.best(groups, null, true, false)!!.stream, StreamPicker.top(2, groups, null, true, false).first().stream)
        assertEquals(2, StreamPicker.top(2, groups, null, true, false).size)
        assertTrue(StreamPicker.top(0, groups, null, true, false).isEmpty())
        assertTrue(StreamPicker.top(-1, groups, null, true, false).isEmpty())
        assertEquals(4, StreamPicker.top(9, groups, null, true, false).size)
    }

    @Test fun topPutsCachedTorrentsFirstAndMarksUncached() {
        // TorBox can say what's cached: the cached torrent is instant, the uncached one isn't offered at all.
        val cached = torrent("Torrentio 1080p", "Film.1080p.BluRay.x264 💾 6 GB", "ABCDEF")
        val uncached = torrent("Torrentio 1080p", "Film.1080p.WEB-DL.x264 💾 5 GB", "123456")
        val top = StreamPicker.top(2, g(uncached, cached), setOf("abcdef"), true, false, "TB")
        assertEquals(listOf(cached), top.map { it.stream })
        assertTrue(top.single().instant)
        // A service that can't tell (cached == null): torrents are a last resort and never instant, so never prepared.
        val unknown = StreamPicker.top(2, g(uncached, cached), null, true, false, "RD")
        assertTrue(unknown.none { it.instant })
    }

    @Test fun preparedLinkKeyAndFreshness() {
        var now = 1_000_000L
        val links = PreparedLinks { now }
        assertEquals("abcdef|3", PreparedLinks.key("ABCdef", 3))
        assertEquals("abcdef|-1", PreparedLinks.key("abcdef", null))
        links.put("ABCDEF", 3, "https://cdn/one")
        assertEquals("https://cdn/one", links.get("abcdef", 3)) // hash case doesn't matter
        assertNull(links.get("abcdef", 4)) // another file of the same torrent
        assertNull(links.get("abcdef", null))
        now += PreparedLinks.LIFE_MS - 1
        assertEquals("https://cdn/one", links.get("abcdef", 3))
        now += 1
        assertNull(links.get("abcdef", 3)) // 20 minutes old: no longer used
        links.put("abcdef", 3, "https://cdn/two")
        links.forget("ABCDEF", 3)
        assertNull(links.get("abcdef", 3)) // refused link: the relink asks the service again
    }

    @Test fun oncePerVideoPerTwentyMinutes() {
        var now = 0L
        val links = PreparedLinks { now }
        assertTrue(links.claimRun("movie:tt1"))
        assertFalse(links.claimRun("movie:tt1"))
        assertTrue(links.claimRun("movie:tt2"))
        now += PreparedLinks.LIFE_MS - 1
        assertFalse(links.claimRun("movie:tt1"))
        now += 1
        assertTrue(links.claimRun("movie:tt1"))
    }

    @Test fun playStartIsNoted() {
        var now = 5L
        val links = PreparedLinks { now }
        assertEquals(0L, links.lastPlayStart)
        now = 42L
        links.notePlayStarted()
        assertEquals(42L, links.lastPlayStart)
        assertEquals(2, PreparedLinks.COUNT)
        assertEquals(8_000L, PreparedLinks.WAIT_MS)
    }
}
