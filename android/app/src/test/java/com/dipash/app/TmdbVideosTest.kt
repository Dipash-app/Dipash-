package com.dipash.app

import com.dipash.app.core.data.metadata.Tmdb
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Trailers & teasers: only the studio's own (official) YouTube trailers and teasers, trailers first, newest first. */
class TmdbVideosTest {
    private fun root(vararg v: String) = Json.parseToJsonElement("""{"videos":{"results":[${v.joinToString(",")}]}}""").jsonObject
    private fun v(key: String, type: String, official: Boolean = true, date: String = "2024-01-01", site: String = "YouTube") =
        """{"key":"$key","name":"$key name","type":"$type","official":$official,"published_at":"${date}T10:00:00.000Z","site":"$site"}"""

    @Test fun ordersAndFilters() {
        val list = Tmdb.videos(root(
            v("teaser1", "Teaser", date = "2024-05-01"),
            v("clip", "Clip"),
            v("vimeo", "Trailer", site = "Vimeo"),
            v("fan", "Trailer", official = false, date = "2024-09-01"),
            v("old", "Trailer", date = "2023-01-01"),
            v("new", "Trailer", date = "2024-03-01"),
            v("new", "Trailer", date = "2024-03-01"),
        ))
        assertEquals(listOf("new", "old", "teaser1"), list.map { it.key })
        assertEquals("https://i.ytimg.com/vi/new/mqdefault.jpg", list.first().thumbnail)
        assertEquals("Teaser", list.last().type)
    }

    @Test fun fanUploadsOnlyShowNothing() {
        assertTrue(Tmdb.videos(root(v("fan1", "Trailer", official = false), v("fan2", "Teaser", official = false))).isEmpty())
    }

    @Test fun emptyOrMissing() {
        assertTrue(Tmdb.videos(Json.parseToJsonElement("{}").jsonObject).isEmpty())
        assertTrue(Tmdb.videos(root()).isEmpty())
        assertEquals(20, Tmdb.videos(root(*Array(30) { v("k$it", "Trailer") })).size)
    }
}
