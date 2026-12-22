package com.dipash.app

import com.dipash.app.core.data.addons.AddonDao
import com.dipash.app.core.data.addons.AddonEntry
import com.dipash.app.core.data.addons.AddonRepository
import com.dipash.app.core.data.subtitles.OpenSubtitles
import com.dipash.app.core.data.subtitles.SubtitleExtras
import com.dipash.app.core.data.subtitles.SubtitleFile
import com.dipash.app.core.data.subtitles.SubtitleFinder
import com.dipash.app.core.data.subtitles.SubtitleQuery
import com.dipash.app.core.data.subtitles.SubtitleResult
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.security.MemorySecretStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** Owner on 2.13.13: "It only supports stream add ons, open subtitles addon doesnt work". */
class SubtitleAddonTest {
    private class Dao : AddonDao {
        val rows = MutableStateFlow<List<AddonEntry>>(emptyList())
        override fun all() = rows
        override suspend fun get(url: String) = rows.value.firstOrNull { it.manifestUrl == url }
        override suspend fun maxPosition() = rows.value.maxOfOrNull { it.position } ?: -1
        override suspend fun upsert(entry: AddonEntry) { rows.value = rows.value.filter { it.manifestUrl != entry.manifestUrl } + entry }
        override suspend fun upsertAll(entries: List<AddonEntry>) = entries.forEach { upsert(it) }
        override suspend fun delete(url: String) { rows.value = rows.value.filter { it.manifestUrl != url } }
    }

    private val paths = CopyOnWriteArrayList<String>()

    /** A subtitles-only add-on; [answer] decides how /subtitles/… replies. */
    private fun server(manifestResources: String, answer: (String) -> MockResponse): MockWebServer = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path!!
                return when {
                    p.endsWith("manifest.json") -> MockResponse().setBody(
                        """{"id":"org.stremio.opensubtitlesv3","name":"OpenSubtitles v3","version":"1.0.0","types":["movie","series"],"idPrefixes":["tt"],"resources":$manifestResources,"catalogs":[]}""",
                    )
                    p.startsWith("/subtitles/") -> { paths += p; answer(p) }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        start()
    }

    private val answer = """{"subtitles":[
        {"id":"1","url":"https://subs.example/dl/1","lang":"eng"},
        {"id":"2","url":"https://subs.example/dl/2","lang":"hin"},
        {"id":"3","url":"https://subs.example/dl/3","lang":"spa"},
        {"id":"4","url":"https://subs.example/dl/4","lang":"eng"},
        {"id":"5","url":"https://subs.example/dl/5","lang":"eng"},
        {"id":"6","url":"https://subs.example/dl/6","lang":"eng"},
        {"id":"7","url":"not-a-link","lang":"eng"}]}"""

    private fun finder(addons: AddonRepository) = SubtitleFinder(addons, OpenSubtitles(OkHttpClient(), MemorySecretStore()))

    @Test fun subtitlesOnlyAddonAnswersForMoviesAndEpisodes() = runBlocking {
        for (resources in listOf("""["subtitles"]""", """[{"name":"subtitles","types":["movie","series"],"idPrefixes":["tt"]}]""")) {
            paths.clear()
            val srv = server(resources) { MockResponse().setBody(answer) }
            try {
                val addons = AddonRepository(Dao(), OkHttpClient())
                addons.install(srv.url("/manifest.json").toString())
                assertTrue(addons.hasSubtitleAddons())
                val f = finder(addons)
                assertTrue(f.available())
                val movie = f.search(SubtitleQuery.fromKey("tt0295297")!!, listOf("en", "hi"), extras = SubtitleExtras("Harry Potter 2002 1080p.mkv", 12_345))
                assertNull(movie.problem)
                assertEquals(6, movie.results.size) // the one without a link is skipped
                assertEquals(listOf("en", "en", "en", "en", "hi", "es"), movie.results.map { it.lang })
                f.search(SubtitleQuery.fromKey("tt0944947:1:2")!!, listOf("en"))
                assertEquals("/subtitles/movie/tt0295297/filename=Harry%20Potter%202002%201080p.mkv&videoSize=12345.json", paths[0])
                assertEquals("/subtitles/series/tt0944947:1:2.json", paths[1])
            } finally { srv.shutdown() }
        }
    }

    @Test fun failuresSayWhich() = runBlocking {
        suspend fun problem(reply: (String) -> MockResponse, timeoutMs: Long = 15_000): String? {
            val srv = server("""["subtitles"]""", reply)
            try {
                val addons = AddonRepository(Dao(), OkHttpClient.Builder().readTimeout(10, TimeUnit.SECONDS).build())
                addons.install(srv.url("/manifest.json").toString())
                val answers = addons.subtitleAnswers(TitleType.Movie, "tt1", timeoutMs = timeoutMs)
                return SubtitleFinder.explain(answers)
            } finally { srv.shutdown() }
        }
        assertEquals("OpenSubtitles v3 answered with an error (500).", problem({ MockResponse().setResponseCode(500) }))
        assertEquals("OpenSubtitles v3 has no subtitles for this title.", problem({ MockResponse().setBody("""{"subtitles":[]}""") }))
        assertEquals("OpenSubtitles v3 sent an answer Dipash couldn't read.", problem({ MockResponse().setBody("<html>oops</html>") }))
        assertEquals("OpenSubtitles v3 didn't answer within 0 s.", problem({ MockResponse().setBody(answer).setBodyDelay(2, TimeUnit.SECONDS) }, timeoutMs = 300))
        assertEquals(SubtitleFinder.NO_SOURCES, SubtitleFinder.explain(emptyList()))
        // Nothing installed: the finder says so rather than "nothing found".
        val none = finder(AddonRepository(Dao(), OkHttpClient()))
        assertTrue(!none.available())
    }

    @Test fun panelShowsPreferredLanguagesFirst() {
        fun r(id: Int, lang: String?) = SubtitleResult("s$id", lang, "OpenSubtitles v3", url = "https://x/$id")
        val ranked = SubtitleFinder.rank(listOf(r(1, "es"), r(2, "en"), r(3, "hi"), r(4, "en"), r(5, "en"), r(6, "en"), r(7, null)), listOf("hi", "en"))
        val (shown, more) = SubtitleFinder.forPanel(ranked, listOf("hi", "en"))
        assertEquals(listOf("hi", "en", "en", "en"), shown.map { it.lang })
        assertEquals(3, more) // one more English, Spanish and the unknown one: behind "More"
        assertEquals(0, SubtitleFinder.forPanel(ranked, listOf("fr")).first.size)
    }

    @Test fun extensionlessGzippedAndOldFilesAreRead() {
        val srt = "1\r\n00:00:01,000 --> 00:00:02,000\r\nHello\r\n"
        assertEquals("application/x-subrip", SubtitleFile.prepare(srt.toByteArray(), "/dl/1")!!.mime)
        assertEquals("text/vtt", SubtitleFile.prepare("WEBVTT\n\n00:01.000 --> 00:02.000\nHi\n".toByteArray(), "/dl/2")!!.mime)
        assertEquals("text/x-ssa", SubtitleFile.prepare("[Script Info]\nTitle: x\n".toByteArray(), "/dl/3")!!.mime)
        val gz = java.io.ByteArrayOutputStream().also { o -> java.util.zip.GZIPOutputStream(o).use { it.write(srt.toByteArray()) } }.toByteArray()
        assertEquals("Hello", SubtitleFile.prepare(gz, "/dl/4.gz")!!.text.lines()[2].trim())
        val latin = "1\n00:00:01,000 --> 00:00:02,000\nCaf\u00e9 cr\u00e8me br\u00fbl\u00e9e, d\u00e9j\u00e0 vu\n".toByteArray(charset("windows-1252"))
        assertTrue(SubtitleFile.prepare(latin, null)!!.text.contains("Café crème brûlée"))
        val bom16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + srt.toByteArray(Charsets.UTF_16LE)
        assertEquals("application/x-subrip", SubtitleFile.prepare(bom16, null)!!.mime)
        assertNull(SubtitleFile.prepare("<html>not a subtitle</html>".toByteArray(), "/dl/9"))
        assertEquals("text/vtt", SubtitleFile.prepare("garbled".toByteArray(), "/dl/x.vtt")!!.mime) // the name decides when the content can't
    }

    @Test fun tmdbOnlyTitlesUseTheirImdbId() = runBlocking {
        val q = SubtitleQuery.resolve("tmdb:movie:603") { t, id -> if (t == TitleType.Movie && id == 603) "tt0133093" else null }
        assertEquals("tt0133093", q!!.imdbId)
        val ep = SubtitleQuery.resolve("tmdb:series:1399:1:2") { _, _ -> "tt0944947" }
        assertEquals("tt0944947:1:2", ep!!.videoId)
        assertNull(SubtitleQuery.resolve("tmdb:movie:1") { _, _ -> null })
        assertNotNull(SubtitleQuery.resolve("tt0133093") { _, _ -> error("not asked") })
        assertEquals(null, SubtitleExtras().path())
        assertEquals("videoSize=10", SubtitleExtras(videoSize = 10).path())
    }
}
