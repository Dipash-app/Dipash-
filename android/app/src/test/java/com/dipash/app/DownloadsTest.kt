package com.dipash.app

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.data.downloads.DownloadCheck
import com.dipash.app.core.data.downloads.DownloadItem
import com.dipash.app.core.data.downloads.DownloadRules
import com.dipash.app.core.data.downloads.DownloadSource
import com.dipash.app.core.data.downloads.DownloadState
import com.dipash.app.core.data.downloads.DownloadStore
import com.dipash.app.core.data.downloads.DownloadTarget
import com.dipash.app.core.model.TitleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Offline downloads: what can be downloaded, the pick, file names, links and the saved list (mirrors iOS DownloadsTests). */
class DownloadsTest {
    private fun stream(
        addon: String, name: String?, desc: String?, url: String? = null, hash: String? = null, fileIdx: Int? = null,
        filename: String? = null, yt: String? = null, external: String? = null,
    ) = AddonStream(addon, name, desc, url, hash, fileIdx, filename, external, yt, emptyMap(), emptyList())

    private val torrent = stream("Torrentio", "1080p", "Film.2021.1080p.BluRay 4 GB", hash = "abc", fileIdx = 1, filename = "Film.2021.1080p.BluRay.mkv")
    private val rdLink = stream("Torrentio", "[RD+] Torrentio\n1080p", "Film.1080p.BluRay 4 GB", url = "https://torrentio/resolve/rd/abc")
    private val plain = stream("Free", "1080p", "Film 2 GB", url = "https://free.example/film.mp4")

    private val film = DownloadTarget("tt1", "tt1", TitleType.Movie, "Venom: Let There Be Carnage", year = "2021")
    private val show = DownloadTarget("tt2:1:2", "tt2", TitleType.Series, "Andor", season = 1, episode = 2, episodeName = "That Would Be Me")

    @Test fun whatCanBeDownloaded() {
        assertEquals(DownloadCheck.Ok, DownloadRules.check(torrent, debridConnected = true))
        assertEquals(DownloadCheck.NeedsDebrid, DownloadRules.check(torrent, debridConnected = false))
        assertEquals(DownloadCheck.Ok, DownloadRules.check(rdLink, debridConnected = true))
        assertEquals(DownloadCheck.NotDebrid, DownloadRules.check(plain, debridConnected = true))
        assertEquals(DownloadCheck.NotAFile, DownloadRules.check(stream("YT", null, null, yt = "x"), debridConnected = true))
        assertEquals(DownloadCheck.NotAFile, DownloadRules.check(stream("Web", null, null, external = "https://site"), debridConnected = true))
        // An add-on action (library sync) is not a file either.
        assertEquals(DownloadCheck.NotAFile, DownloadRules.check(stream("Comet", "Sync debrid account library", null, url = "https://comet/sync"), debridConnected = true))
        assertTrue(DownloadCheck.NotDebrid.message!!.contains("debrid"))
        assertNull(DownloadCheck.Ok.message)
    }

    @Test fun pickSkipsPlainLinksEvenWhenTheyRankHigher() {
        val groups = listOf(AddonStreams("T", false, listOf(plain, rdLink)))
        assertEquals(rdLink.url, DownloadRules.pick(groups, null, true, false, "RD")?.stream?.url)
        assertNull(DownloadRules.pick(listOf(AddonStreams("T", false, listOf(plain))), null, true, false, "RD"))
    }

    @Test fun pickFollowsTheOneTapRules() {
        // Over 10 GB is never picked, as with one-tap Play.
        val huge = stream("Torrentio", "[TB+] 1080p", "Film.1080p.BluRay 💾 24 GB", url = "https://tb/huge")
        val ok = stream("Torrentio", "[TB+] 720p", "Film.720p.BluRay 💾 3 GB", url = "https://tb/ok")
        assertEquals("https://tb/ok", DownloadRules.pick(listOf(AddonStreams("T", false, listOf(huge, ok))), null, true, false)?.stream?.url)
    }

    @Test fun fileNames() {
        val src = DownloadRules.source(torrent)
        assertEquals("Venom_ Let There Be Carnage (2021).mkv", DownloadRules.fileName(film, src, null))
        val mp4 = src.copy(filename = null)
        assertEquals("Andor S01E02.mp4", DownloadRules.fileName(show, mp4, "https://cdn/x/file.MP4?token=1"))
        assertEquals("mkv", DownloadRules.fileExtension(DownloadSource(addonName = "x"), "https://cdn/download"))
        assertTrue(DownloadRules.fileName(DownloadTarget("x", "x", TitleType.Movie, "a/b\\c"), mp4, null).startsWith("a_b_c"))
        assertEquals("Video.mkv", DownloadRules.fileName(DownloadTarget("x", "x", TitleType.Movie, "  "), DownloadSource(addonName = "x"), null))
    }

    @Test fun linksSizesAndStatus() {
        assertTrue(DownloadRules.needsFreshLink(403) && DownloadRules.needsFreshLink(410) && DownloadRules.needsFreshLink(451))
        assertFalse(DownloadRules.needsFreshLink(500))
        assertEquals("4.2 GB", DownloadRules.bytes(4_509_715_660))
        assertEquals("5 MB", DownloadRules.bytes(5_242_880))
        assertEquals(1000L, DownloadRules.totalFromContentRange("bytes 100-999/1000"))
        assertNull(DownloadRules.totalFromContentRange("bytes 0-99/*"))
        val d = DownloadItem(film, "TorBox 1080p", DownloadRules.source(torrent), state = DownloadState.Downloading, bytesTotal = 1000, bytesDone = 250)
        assertTrue(DownloadRules.status(d).contains("25%"))
        assertEquals("Waiting for Wi-Fi or a free slot", DownloadRules.status(d.copy(state = DownloadState.Queued)))
        assertEquals("Waiting to start", DownloadRules.status(d.copy(state = DownloadState.Queued, wifiOnly = false)))
        assertEquals("Paused · 25%", DownloadRules.status(d.copy(state = DownloadState.Paused)))
        val done = d.copy(state = DownloadState.Done, bytesDone = 1000)
        assertEquals(1000L, DownloadRules.storageUsed(listOf(d, done)))
        assertEquals("Andor · S1 E2", DownloadItem(show, "", DownloadSource(addonName = "x")).displayName)
        assertEquals("S1 E2 · That Would Be Me", DownloadItem(show, "", DownloadSource(addonName = "x")).episodeLine)
    }

    @Test fun storeSavesLoadsAndRemoves() {
        val dir = Files.createTempDirectory("dl-test").toFile()
        try {
            val file = File(dir, "downloads.json")
            val store = DownloadStore(file)
            val src = DownloadRules.source(torrent).copy(headers = mapOf("X-Test" to "1"))
            store.upsert(DownloadItem(show, "TorBox 1080p", src, state = DownloadState.Downloading, bytesTotal = 1000, bytesDone = 250))
            store.update("tt2:1:2") { it.copy(bytesDone = 600) }
            val again = DownloadStore(file)
            assertEquals(1, again.items.size)
            val back = again.item("tt2:1:2")!!
            assertEquals(600L, back.bytesDone)
            assertEquals(show, back.target)
            assertEquals(src, back.source)
            // Mid-transfer becomes queued after a restart.
            assertEquals(DownloadState.Queued, back.state)
            // In-memory changes aren't written until asked.
            again.update("tt2:1:2", persist = false) { it.copy(bytesDone = 900) }
            assertEquals(600L, DownloadStore(file).item("tt2:1:2")!!.bytesDone)
            again.remove("tt2:1:2")
            assertTrue(DownloadStore(file).items.isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
