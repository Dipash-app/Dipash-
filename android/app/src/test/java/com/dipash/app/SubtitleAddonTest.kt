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

    /** The real OpenSubtitles v3 answer shape (key window, 2026-12-22): 3-letter codes, links with no extension. */
    private fun item(id: Int, lang: String, release: String, fpsMilli: Int = 23976) =
        """{"id":"$id","url":"https://subs5.strem.io/en/download/subencoding-stremio-utf8/src-api/file/$id","SubEncoding":"UTF-8",""" +
            """"lang":"$lang","m":"i","g":"2","fpsMilli":$fpsMilli,"movieReleaseName":"$release","releaseFormat":"BluRay",""" +
            """"releaseGroup":"${release.substringAfterLast('-')}","subtitleFileName":"$release.srt","season":0,"episode":0}"""

    private val answer = """{"subtitles":[""" + listOf(
        item(1, "eng", "Harry.Potter.and.the.Chamber.of.Secrets.2002.1080p.BluRay.x264-SPARKS"),
        item(2, "hin", "Harry.Potter.2.2002.Hindi.720p-HDHub"),
        item(3, "spa", "Harry.Potter.y.la.camara.secreta.2002.DVDRip-ESP"),
        item(4, "eng", "Harry.Potter.And.The.Chamber.of.Secrets.2002.PROPER.2160p.BluRay.REMUX.HEVC.DTS-X.7.1-FGT"),
        item(5, "eng", "Harry.Potter.and.the.Chamber.of.Secrets.2002.DVDRip.XviD-PAL", fpsMilli = 25000),
        item(6, "eng", "Harry.Potter.2.2002.WEB-DL-NOGRP"),
        item(8, "ces", "Harry.Potter.a.Tajemna.komnata.2002-CZ"),
        item(9, "eng", "Harry.Potter.and.the.Chamber.of.Secrets.2002.DVDRip.XviD.CD1-ARROW"),
    ).joinToString(",") + ""","""+"""{"id":"7","url":"not-a-link","lang":"eng"}]}"""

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
                assertEquals(8, movie.results.size) // the one without a link is skipped
                assertEquals(listOf("en", "en", "en", "en", "en", "hi", "es", "cs"), movie.results.map { it.lang })
                assertEquals("Czech", com.dipash.app.core.data.subtitles.SubLang.name(movie.results.last().lang))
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

    @Test fun realAnswerShapeShowsReleasesAndRanksTheOneInStep() {
        val list = AddonRepository(Dao(), OkHttpClient()).parseSubtitles("OpenSubtitles v3", answer)
        // The release each subtitle was made for, not just "English" over and over.
        assertEquals("Harry.Potter.and.the.Chamber.of.Secrets.2002.1080p.BluRay.x264-SPARKS", list.first().label)
        assertEquals(23.976, list.first().fps!!, 0.0001)
        assertTrue(list.first().url!!.endsWith("/file/1"))
        val playing = "Harry.Potter.And.The.Chamber.of.Secrets.2002.PROPER.2160p.BluRay.REMUX.HEVC.DTS-X.7.1-FGT.mkv"
        val ranked = SubtitleFinder.rank(list, listOf("en"), playing, fps = 23.976)
        assertEquals("4", ranked.first().url!!.substringAfterLast('/')) // made for the playing FGT release
        assertEquals(listOf("5", "9"), ranked.filter { it.lang == "en" }.takeLast(2).map { it.url!!.substringAfterLast('/') }) // 25 fps, then half a film (CD1)
    }

    @Test fun sideSubtitlesShowTheLinesDue() {
        val side = com.dipash.app.core.player.SideSubtitles(listOf(
            com.dipash.app.core.player.DialogueIndex.Cue(5_000, 7_000, "Second"),
            com.dipash.app.core.player.DialogueIndex.Cue(1_000, 3_000, "First"),
            com.dipash.app.core.player.DialogueIndex.Cue(2_500, 9_000, "Long overlap"),
            com.dipash.app.core.player.DialogueIndex.Cue(10_000, 10_000, "Empty time"),
        ), "English", "en")
        assertEquals(emptyList<String>(), side.at(500).map { it.text })
        assertEquals(listOf("First"), side.at(1_000).map { it.text })
        assertEquals(listOf("First", "Long overlap"), side.at(2_700).map { it.text })
        assertEquals(listOf("Long overlap", "Second"), side.at(6_000).map { it.text })
        assertEquals(listOf("Long overlap"), side.at(8_000).map { it.text })
        assertEquals(emptyList<String>(), side.at(9_000).map { it.text })
        assertEquals(3, side.cues.size) // zero-length lines dropped
    }

    /** fpsMilli labels are often wrong: a subtitle made for the playing release comes first whatever its label says. */
    @Test fun releaseMatchBeatsAFrameRateLabel() {
        val list = AddonRepository(Dao(), OkHttpClient()).parseSubtitles("OpenSubtitles v3", """{"subtitles":[""" +
            item(1, "eng", "Film.2002.1080p.BluRay.x264-OTHER") + "," +
            item(2, "eng", "Film.2002.1080p.BluRay.x264-SPARKS", fpsMilli = 30000) + "]}")
        val ranked = SubtitleFinder.rank(list, listOf("en"), "Film.2002.1080p.BluRay.x264-SPARKS.mkv", fps = 23.976)
        assertEquals(listOf("2", "1"), ranked.map { it.url!!.substringAfterLast('/') })
    }

    /** "Obsession": web releases from different services are seconds apart; the same service ranks first. */
    @Test fun sameStreamingServiceRanksFirst() {
        val list = AddonRepository(Dao(), OkHttpClient()).parseSubtitles("OpenSubtitles v3", """{"subtitles":[""" +
            item(1, "eng", "Obsession.2025.1080p.AMZN.WEB-DL.DDP5.1.H.264-FLUX") + "," +
            item(2, "eng", "Obsession.2025.1080p.MA.WEB-DL.DDP5.1.H.264-KyoGo") + "," +
            item(3, "eng", "Obsession.2025.2160p.UHD.BluRay.x265-SURCODE") + "]}")
        val ranked = SubtitleFinder.rank(list, listOf("en"), "Obsession.2025.1080p.MA.WEB-DL.DDP5.1.H.264-NTb.mkv")
        assertEquals("2", ranked.first().url!!.substringAfterLast('/'))
        assertEquals("3", SubtitleFinder.rank(list, listOf("en"), "Obsession.2025.2160p.UHD.BluRay.REMUX.HDR-FGT.mkv").first().url!!.substringAfterLast('/'))
        // A name ending in "WEB-DL" has no group: "dl" must not pull every WEB-DL subtitle first; the service decides.
        assertEquals(false, SubtitleFinder.sameGroup("Obsession.2026.1080p.AMZN.WEB-DL.DDP5.1.H.264-KyoGo", "Obsession.2025.1080p.MA.WEB-DL.mkv"))
        assertEquals("2", SubtitleFinder.rank(list, listOf("en"), "Obsession.2025.1080p.MA.WEB-DL.mkv").first().url!!.substringAfterLast('/'))
    }
}
