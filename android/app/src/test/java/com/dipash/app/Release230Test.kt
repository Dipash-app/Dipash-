package com.dipash.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.addons.AddonDao
import com.dipash.app.core.data.addons.AddonEntry
import com.dipash.app.core.data.addons.AddonRepository
import com.dipash.app.core.data.addons.StreamPrefetch
import com.dipash.app.core.data.debrid.DebridRegistry
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.settings.SettingsRepository
import com.dipash.app.core.data.sync.Backup
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.network.DnsChoice
import com.dipash.app.core.network.DnsChoiceStore
import com.dipash.app.core.network.DnsNetworkWatcher
import com.dipash.app.core.network.DnsProbe
import com.dipash.app.core.network.DnsStatus
import com.dipash.app.core.network.SwitchableDns
import com.dipash.app.core.player.StartTiming
import com.dipash.app.feature.streams.StreamPicker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress

/** 2.3.0: encrypted DNS checked before use with fallback, the start-time breakdown, and one-tap settings in backups. */
@RunWith(AndroidJUnit4::class)
class Release230Test {
    // ---------- Encrypted DNS ----------

    private class MemoryStore(var value: DnsChoice = DnsChoice.DEFAULT) : DnsChoiceStore {
        override fun load() = value
        override fun save(choice: DnsChoice) { value = choice }
    }

    private val doh = InetAddress.getByAddress("cdn.example", byteArrayOf(93, 184.toByte(), 216.toByte(), 34))
    private val phoneAddress = InetAddress.getByAddress("cdn.example", byteArrayOf(10, 0, 0, 9))
    private val phone = object : Dns { override fun lookup(hostname: String) = listOf(phoneAddress) }
    private val asked = mutableListOf<DnsChoice>()
    private val pending = ArrayDeque<Runnable>()

    private fun dns(store: MemoryStore = MemoryStore(), reachable: Set<DnsChoice>) = SwitchableDns(
        store, phone, { object : Dns { override fun lookup(hostname: String) = listOf(doh) } }, { 1_000L },
        probe = { asked += it; it in reachable },
        runInBackground = { pending.addLast(it) },
    )

    private fun runChecks() { while (pending.isNotEmpty()) pending.removeFirst().run() }

    @Test fun tryOrderIsChosenThenCloudflareGoogleOpenDns() {
        assertEquals(listOf(DnsChoice.OpenDns, DnsChoice.Cloudflare, DnsChoice.Google), DnsChoice.OpenDns.tryOrder)
        assertEquals(listOf(DnsChoice.Cloudflare, DnsChoice.Google, DnsChoice.OpenDns), DnsChoice.Cloudflare.tryOrder)
        assertEquals(listOf(DnsChoice.Google, DnsChoice.Cloudflare, DnsChoice.OpenDns), DnsChoice.Google.tryOrder)
        assertEquals(emptyList<DnsChoice>(), DnsChoice.System.tryOrder)
    }

    @Test fun phoneDnsIsUsedWhileCheckingThenTheServiceThatAnswers() {
        val d = dns(reachable = setOf(DnsChoice.OpenDns))
        assertTrue(d.status.value.checking)
        assertEquals("not blocked while checking", listOf(phoneAddress), d.lookup("cdn.example"))
        runChecks()
        assertEquals(DnsStatus(DnsChoice.OpenDns, DnsChoice.OpenDns, false), d.status.value)
        assertNull(d.status.value.note)
        assertEquals(listOf(doh), d.lookup("cdn.example"))
        assertEquals(listOf(DnsChoice.OpenDns), asked)
    }

    @Test fun blockedChoiceFallsBackToTheNextEncryptedService() {
        val d = dns(reachable = setOf(DnsChoice.Google))
        runChecks()
        assertEquals(listOf(DnsChoice.OpenDns, DnsChoice.Cloudflare, DnsChoice.Google), asked)
        assertEquals(DnsChoice.Google, d.inUse)
        assertEquals("Google (encrypted)", d.status.value.inUseLabel)
        assertTrue(d.status.value.note!!.startsWith("OpenDNS couldn't be reached"))
        assertEquals(listOf(doh), d.lookup("cdn.example"))
        assertEquals("Google", d.answeredBy["cdn.example"])
    }

    @Test fun noServiceAnsweringLeavesThePhoneDns() {
        val d = dns(reachable = emptySet())
        runChecks()
        assertNull(d.inUse)
        assertFalse(d.status.value.checking)
        assertTrue(d.status.value.note!!.startsWith("None of the encrypted DNS services"))
        assertEquals(listOf(phoneAddress), d.lookup("cdn.example"))
    }

    @Test fun phoneChoiceNeverChecks() {
        val d = dns(MemoryStore(DnsChoice.System), reachable = DnsChoice.entries.toSet())
        assertTrue(pending.isEmpty())
        assertEquals(DnsStatus(DnsChoice.System, null, false), d.status.value)
        assertEquals("Phone's own DNS", d.status.value.inUseLabel)
        assertNull(d.status.value.note)
    }

    @Test fun aNewChoiceDuringACheckWins() {
        val d = dns(reachable = setOf(DnsChoice.OpenDns, DnsChoice.Cloudflare))
        d.select(DnsChoice.Cloudflare) // the first check hasn't run yet
        runChecks()
        assertEquals(DnsStatus(DnsChoice.Cloudflare, DnsChoice.Cloudflare, false), d.status.value)
    }

    @Test fun networkChangeChecksAgainButNotTheFirstReport() {
        val d = dns(reachable = setOf(DnsChoice.OpenDns))
        runChecks()
        val w = DnsNetworkWatcher(d)
        assertFalse("launch network skipped", w.onNetwork("wifi-1"))
        assertFalse("same network", w.onNetwork("wifi-1"))
        assertFalse("offline", w.onNetwork(null))
        assertTrue(d.status.value.inUse == DnsChoice.OpenDns)
        assertTrue(w.onNetwork("cell-2"))
        assertTrue(d.status.value.checking)
        assertNull("phone's DNS while re-checking", d.inUse)
        runChecks()
        assertEquals(DnsChoice.OpenDns, d.inUse)
    }

    @Test fun probeQuestionIsExampleComTypeA() {
        val q = DnsProbe.QUESTION
        assertEquals(29, q.size)
        assertEquals("AAABAAABAAAAAAAAB2V4YW1wbGUDY29tAAABAAE", DnsProbe.QUESTION_PARAM)
        assertFalse(DnsProbe.QUESTION_PARAM.contains('=') || DnsProbe.QUESTION_PARAM.contains('+') || DnsProbe.QUESTION_PARAM.contains('/'))
    }

    @Test fun onlyAProperDnsAnswerCounts() {
        // A real answer: our question echoed with the response bit, NOERROR, one A record.
        val answer = DnsProbe.QUESTION.copyOf().also { it[2] = 0x81.toByte(); it[3] = 0x80.toByte(); it[7] = 1 } +
            byteArrayOf(0xC0.toByte(), 12, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 93, 184.toByte(), 216.toByte(), 34)
        assertTrue(DnsProbe.accepts(200, answer))
        // NXDOMAIN is still the service answering.
        assertTrue(DnsProbe.accepts(200, answer.copyOf().also { it[3] = 0x83.toByte() }))
        assertFalse("SERVFAIL", DnsProbe.accepts(200, answer.copyOf().also { it[3] = 0x82.toByte() }))
        assertFalse("REFUSED", DnsProbe.accepts(200, answer.copyOf().also { it[3] = 0x85.toByte() }))
        assertFalse("not a 200", DnsProbe.accepts(403, answer))
        assertFalse("no body", DnsProbe.accepts(200, null))
        assertFalse("too short", DnsProbe.accepts(200, ByteArray(11)))
        assertFalse("question, not answer", DnsProbe.accepts(200, DnsProbe.QUESTION))
        assertFalse("a block page", DnsProbe.accepts(200, "<!DOCTYPE html><html>Blocked</html>".toByteArray()))
        assertFalse("other id", DnsProbe.accepts(200, answer.copyOf().also { it[1] = 7 }))
    }

    // ---------- Start-time breakdown ----------

    @Test fun startLineAndTotal() {
        val t = StartTiming(streams = 2.6, link = 1.1, video = 3.4)
        assertEquals("Streams 2.6 s · Link 1.1 s · Video 3.4 s · Total 7.1 s", t.line)
        assertEquals(7.1, t.total!!, 0.0001)
        assertEquals("Video …", StartTiming().line)
        assertEquals("Streams 0.0 s · Video …", StartTiming(streams = 0.0).line)
        assertEquals("Video 1.2 s · Total 1.2 s", StartTiming(video = 1.2).line)
    }

    @Test fun slowestStepOnlyWhenOverFiveSeconds() {
        assertNull(StartTiming(streams = 1.0, link = 1.0, video = 2.0).slowest)
        assertNull("not until the picture is up", StartTiming(streams = 9.0).slowest)
        val addons = StartTiming.sortedAddons(mapOf("Comet" to (1_000L to false), "Torrentio" to (4_200L to true)))
        val slow = StartTiming(streams = 4.3, link = 1.0, video = 1.0, addons = addons)
        assertEquals("Most of the wait: finding a stream (4.3 s); slowest add-on Torrentio 4.2 s, no answer", slow.slowest)
        assertEquals("Most of the wait: the player opening the video (6.0 s)", StartTiming(streams = 0.0, video = 6.0).slowest)
        assertEquals("Most of the wait: getting the link from the debrid service (4.0 s)", StartTiming(0.0, 4.0, 2.0).slowest)
    }

    @Test fun addonTimesSlowestFirst() {
        val addons = StartTiming.sortedAddons(mapOf("A" to (500L to false), "B" to (4_200L to true), "C" to (1_000L to false), "D" to (100L to false), "E" to (50L to false)))
        assertEquals(listOf("B", "C", "A", "D", "E"), addons.map { it.name })
        assertEquals("B 4.2 s ✕, C 1.0 s, A 0.5 s, D 0.1 s", StartTiming(addons = addons).addonLine)
        assertNull(StartTiming().addonLine)
    }

    @Test fun timingSurvivesThePlayerIntent() {
        val t = StartTiming(2.5, null, null, listOf(StartTiming.AddonTime("Odd; name|x", 1.5, true), StartTiming.AddonTime("Comet", 0.4, false)))
        assertEquals(t, StartTiming.decode(t.encode()))
        assertEquals(StartTiming(), StartTiming.decode(StartTiming().encode()))
        assertNull(StartTiming.decode(null))
        assertNull(StartTiming.decode("garbage"))
    }

    @Test fun prefetchNotesEachAddonsAnswerTime() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path!!
                fun json(b: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(b)
                return when {
                    p.endsWith("manifest.json") -> json("""{"id":"quick","name":"Quick","version":"1","types":["movie"],"resources":["stream"],"catalogs":[]}""")
                    p.startsWith("/stream/movie/tt1") -> json("""{"streams":[{"name":"1080p","description":"Film.1080p.mkv","url":"https://cdn.example/v.mkv"}]}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dao = object : AddonDao {
                val rows = MutableStateFlow<List<AddonEntry>>(emptyList())
                override fun all() = rows
                override suspend fun get(url: String) = rows.value.firstOrNull { it.manifestUrl == url }
                override suspend fun maxPosition() = rows.value.maxOfOrNull { it.position } ?: -1
                override suspend fun upsert(entry: AddonEntry) { rows.value = rows.value.filter { it.manifestUrl != entry.manifestUrl } + entry }
                override suspend fun upsertAll(entries: List<AddonEntry>) = entries.forEach { upsert(it) }
                override suspend fun delete(url: String) { rows.value = rows.value.filter { it.manifestUrl != url } }
            }
            val addons = AddonRepository(dao, OkHttpClient())
            addons.install(server.url("/").toString())
            val prefetch = StreamPrefetch(addons, DebridRegistry(emptyList()), SettingsRepository(ApplicationProvider.getApplicationContext()), scope)
            val r = withTimeout(20_000) { prefetch.get(TitleType.Movie, "tt1").first { it.done } }
            val quick = r.answerTimes["Quick"]
            assertNotNull(quick)
            assertFalse(quick!!.second)
            assertTrue(quick.first >= 0)
        } finally {
            scope.cancel(); server.shutdown()
        }
    }

    // ---------- Backup: one-tap settings ----------

    @Test fun oneTapSettingsTravelInABackup() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
        val library = LibraryRepository(db.library()); val playback = PlaybackRepository(db.playback())
        val settings = SettingsRepository(ctx)
        settings.setOneTapOrder(listOf("RD:1080p", "TB:720p"))
        settings.setOneTapRemux(true); settings.setOneTap4K(true); settings.setOneTapWebOnRd(false)
        val text = Backup(library, playback, settings, null, null).export(includeAddresses = false)
        val s = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
        val portable = s["settings"] as kotlinx.serialization.json.JsonObject
        assertEquals("""["RD:1080p","TB:720p"]""", portable["oneTapOrder"].toString())
        assertEquals("true", portable["oneTapRemux"].toString())
        assertEquals("true", portable["oneTap4K"].toString())
        assertEquals("false", portable["oneTapWebOnRd"].toString())

        // Restore on a device with other choices.
        settings.setOneTapOrder(emptyList()); settings.setOneTapRemux(false); settings.setOneTap4K(false); settings.setOneTapWebOnRd(true)
        Backup(library, playback, settings, null, null).restore(text)
        val rules = StreamPicker.rules(settings.settings.first())
        assertEquals(listOf(StreamPicker.Step("RD", "1080p"), StreamPicker.Step("TB", "720p")), rules.order)
        assertTrue(rules.allowRemux); assertTrue(rules.allow4K); assertFalse(rules.webOnRealDebrid)

        // An older backup (no one-tap fields) leaves the device's choices alone.
        Backup(library, playback, settings, null, null).restore("""{"app":"Dipash","format":1,"settings":{"theme":"Obsidian"}}""")
        assertEquals("RD:1080p,TB:720p", settings.settings.first().oneTapOrder)
        assertTrue(settings.settings.first().oneTapRemux)

        // A comma-separated order (and unknown codes) is accepted too; an empty list means the default order.
        Backup(library, playback, settings, null, null).restore("""{"app":"Dipash","format":1,"settings":{"oneTapOrder":"TB:1080p, XX:9p ,PM:720p"}}""")
        assertEquals("TB:1080p,PM:720p", settings.settings.first().oneTapOrder)
        Backup(library, playback, settings, null, null).restore("""{"app":"Dipash","format":1,"settings":{"oneTapOrder":[]}}""")
        assertEquals(StreamPicker.DEFAULT_ORDER, StreamPicker.rules(settings.settings.first()).order)
        db.close()
    }
}
