package com.dipash.app

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.player.PlayerErrors
import com.dipash.app.feature.streams.sourceKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Release211Test {
    private fun s(url: String?, hash: String? = null, name: String = "AIOStreams 1080p", desc: String = "Film.1080p.WEB 4 GB") =
        AddonStream("AIOStreams", name, desc, url, hash, null, null, null, null, emptyMap(), emptyList())

    @Test fun error400FetchesAFreshLink() {
        val p = PlayerErrors.forHttp(400)
        assertTrue(p.relink)
        assertTrue(p.message.contains("400"))
    }

    @Test fun sameSourceAcrossFreshLinks() {
        // AIOStreams gives a new playback link each time; the source is the same.
        assertEquals(sourceKey(s("https://aio/playback/a")), sourceKey(s("https://aio/playback/b")))
        assertNotEquals(sourceKey(s("https://aio/1")), sourceKey(s("https://aio/1", desc = "Film.720p 2 GB")))
        assertEquals(sourceKey(s(null, hash = "ABC")), sourceKey(s(null, hash = "abc")))
    }
}
