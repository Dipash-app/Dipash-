package app.dipash.pipstudio

import app.dipash.pipstudio.edit.AssetKind
import app.dipash.pipstudio.edit.Candidate
import app.dipash.pipstudio.edit.Licence
import app.dipash.pipstudio.edit.Pexels
import app.dipash.pipstudio.edit.Pixabay
import app.dipash.pipstudio.edit.Queries
import app.dipash.pipstudio.edit.Wikimedia
import app.dipash.pipstudio.model.Word
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HunterTest {
    @Test fun searchWordsFromASentence() {
        val p = Queries.plan("The city of San Francisco was devastated by an earthquake in 1906.")
        println(p)
        assertTrue(p.queries.first().contains("San Francisco"))
        assertTrue(p.queries.any { "1906" in it })
        assertEquals(1906, p.year)
        assertTrue(p.historical)
        assertTrue("earthquake" in p.terms && "francisco" in p.terms)
        val q = Queries.plan("Doctors are working through the night in a busy hospital.")
        assertTrue(q.action && !q.historical)
        assertTrue(q.queries.first().contains("hospital") || q.queries.first().contains("doctors"))
    }

    private fun cand(provider: String, id: String, kind: AssetKind, tags: String, w: Int = 1920, h: Int = 1080, lic: Licence = Licence.pexels) =
        Candidate(provider, id, kind, "", "", w, h, if (kind == AssetKind.video) 12.0 else 0.0, tags, licence = lic)

    @Test fun rankingPrefersMatchesSourcesAndLicences() {
        val plan = Queries.plan("The city of San Francisco was devastated by an earthquake in 1906.")
        val archive = cand("Wikimedia Commons", "1", AssetKind.image, "San Francisco earthquake 1906 ruins", lic = Licence.cc0)
        val stock = cand("Pexels", "2", AssetKind.image, "golden gate bridge sunset")
        val nc = cand("Wikimedia Commons", "3", AssetKind.image, "San Francisco earthquake 1906", lic = Licence.ccByNc)
        val tiny = cand("Pixabay", "4", AssetKind.image, "earthquake damage", 400, 300, Licence.pixabay)
        val order = listOf(stock, nc, tiny, archive).sortedByDescending { Queries.score(it, plan) }
        assertEquals("1", order.first().providerId)        // the matching archive photo wins
        assertTrue(Queries.score(nc, plan) < Queries.score(archive, plan))  // non-commercial is pushed down
    }

    @Test fun variedPicks() {
        val a = cand("Pexels", "a", AssetKind.image, "x").copy(score = 0.9f)
        val v = cand("Pexels", "v", AssetKind.video, "x").copy(score = 0.8f)
        val picks = Queries.pickVaried(listOf(listOf(a), listOf(a, v), listOf(a, v), listOf(a.copy(providerId = "b", score = 0.85f), v.copy(providerId = "w", score = 0.75f))))
        assertEquals("a", picks[0]!!.providerId)
        assertEquals("v", picks[1]!!.providerId)            // never the same result twice
        assertEquals(null, picks[2])                        // nothing unused left there
        assertEquals("b", picks[3]!!.providerId)
    }

    @Test fun shotsFollowSentences() {
        fun w(t: String, s: Double, e: Double) = Word(t, s, e, "narrator", 0)
        val words = listOf(w("Imagine", 0.0, 0.5), w("this.", 0.5, 1.0), w("Short.", 1.1, 1.4),
            w("Then", 1.6, 2.0), w("a", 2.0, 2.1), w("long,", 2.1, 6.0), w("slow", 6.1, 9.0), w("sentence", 9.1, 12.0), w("follows.", 12.1, 14.0))
        val starts = Queries.shotStarts(words)
        println(starts)
        assertEquals(0, starts.first())
        assertTrue(3 in starts)                               // a new sentence
        assertTrue(2 !in starts)                              // "Short." is too short to be its own shot
        assertTrue(starts.size >= 3)                          // the long sentence is split
    }

    private val j = Json { ignoreUnknownKeys = true }

    @Test fun parsesPexels() {
        val photos = Pexels { "k" }.parsePhotos(j.parseToJsonElement("""{"photos":[{"id":2014422,"width":3024,"height":3024,
            "url":"https://www.pexels.com/photo/brown-rocks-2014422/","photographer":"Joey Farina","photographer_url":"https://www.pexels.com/@joey",
            "alt":"Brown Rocks During Golden Hour","src":{"original":"https://images.pexels.com/o.jpeg","large2x":"https://images.pexels.com/l2.jpeg","medium":"https://images.pexels.com/m.jpeg"}}]}"""), "rocks")
        assertEquals(1, photos.size)
        assertEquals("https://images.pexels.com/l2.jpeg", photos[0].mediaUrl)
        assertEquals("Joey Farina", photos[0].creator)
        val videos = Pexels { "k" }.parseVideos(j.parseToJsonElement("""{"videos":[{"id":1093662,"width":1920,"height":1080,"duration":8,
            "url":"https://www.pexels.com/video/water-crashing-over-the-rocks-1093662/","image":"https://images.pexels.com/v.jpeg","user":{"name":"Peter Fowler","url":"https://www.pexels.com/@peter"},
            "video_files":[{"quality":"hd","file_type":"video/mp4","width":1920,"height":1080,"link":"https://player.vimeo.com/1080.mp4"},
                           {"quality":"hd","file_type":"video/mp4","width":1280,"height":720,"link":"https://player.vimeo.com/720.mp4"},
                           {"quality":"sd","file_type":"video/mp4","width":640,"height":360,"link":"https://player.vimeo.com/360.mp4"}]}]}"""), "waves")
        assertEquals("https://player.vimeo.com/720.mp4", videos[0].mediaUrl)    // the 1280-wide rendition
        assertTrue("crashing" in videos[0].tags)
    }

    @Test fun parsesPixabayAndWikimedia() {
        val px = Pixabay { "k" }.parse(j.parseToJsonElement("""{"hits":[{"id":195893,"pageURL":"https://pixabay.com/en/blossom-195893/","tags":"blossom, bloom, flower",
            "webformatURL":"https://pixabay.com/w.jpg","largeImageURL":"https://pixabay.com/l.jpg","imageWidth":4000,"imageHeight":2250,"user":"Josch13"}]}"""), AssetKind.image, "flower")
        assertEquals("https://pixabay.com/l.jpg", px[0].mediaUrl)
        assertEquals(Licence.pixabay, px[0].licence)
        val wm = Wikimedia().parse(j.parseToJsonElement("""{"query":{"pages":{"123":{"pageid":123,"title":"File:San Francisco 1906 fire.jpg",
            "imageinfo":[{"mime":"image/jpeg","width":3000,"height":2000,"thumburl":"https://upload.wikimedia.org/thumb/a/ab/x.jpg/1920px-x.jpg",
              "url":"https://upload.wikimedia.org/a/ab/x.jpg","descriptionurl":"https://commons.wikimedia.org/wiki/File:x.jpg",
              "extmetadata":{"LicenseShortName":{"value":"Public domain"},"Artist":{"value":"<a href='x'>Arnold Genthe</a>"},"ImageDescription":{"value":"The city burning"}}}]}}}}"""), "sf 1906")
        assertEquals(Licence.cc0, wm[0].licence)
        assertEquals("Arnold Genthe", wm[0].creator)
        assertTrue(wm[0].thumbUrl.contains("/320px-"))
        assertEquals(Licence.ccByNc, Wikimedia.licenceOf("CC BY-NC-SA 2.0"))
        assertEquals(Licence.ccBySa, Wikimedia.licenceOf("CC BY-SA 4.0"))
        assertEquals(Licence.ccBy, Wikimedia.licenceOf("CC BY 3.0"))
        assertEquals(Licence.ccByNd, Wikimedia.licenceOf("CC BY-ND 2.0"))
    }
}

class UnsplashLimitTest {
    @Test fun limitedUnsplashReturnsNothingWithoutCalling() = kotlinx.coroutines.runBlocking {
        val u = app.dipash.pipstudio.edit.Unsplash { "dummy-key-123" }
        u.limitedUntil = System.currentTimeMillis() + 60_000
        assertTrue(u.limited)
        assertEquals(0, u.search("mountain", AssetKind.image, 6).size)
        assertEquals(0, u.search("mountain", AssetKind.video, 6).size)
    }
}
