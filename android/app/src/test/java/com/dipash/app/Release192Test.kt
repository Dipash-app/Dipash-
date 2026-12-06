package com.dipash.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.network.DnsChoice
import com.dipash.app.core.network.DnsChoiceStore
import com.dipash.app.core.network.PrefsDnsChoiceStore
import com.dipash.app.core.network.SwitchableDns
import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException

/** 1.9.2: Dipash's own DNS (OpenDNS by default, encrypted), with the phone's DNS as fallback. */
@RunWith(AndroidJUnit4::class)
class Release192Test {
    private class MemoryStore(var value: DnsChoice = DnsChoice.DEFAULT) : DnsChoiceStore {
        override fun load() = value
        override fun save(choice: DnsChoice) { value = choice }
    }

    private val v4 = InetAddress.getByAddress("cdn.example", byteArrayOf(93, 184.toByte(), 216.toByte(), 34))
    private val v6 = InetAddress.getByAddress("cdn.example", ByteArray(16).also { it[0] = 0x26; it[15] = 1 })
    private val phoneAddress = InetAddress.getByAddress("cdn.example", byteArrayOf(10, 0, 0, 9))

    private var clock = 1_000L
    private var dohCalls = 0
    private var phoneCalls = 0
    private var dohAnswer: (String) -> List<InetAddress> = { listOf(v6, v4) }
    private val phone = object : Dns { override fun lookup(hostname: String): List<InetAddress> { phoneCalls++; return listOf(phoneAddress) } }
    private fun dns(store: MemoryStore = MemoryStore()) =
        SwitchableDns(store, phone, { object : Dns { override fun lookup(hostname: String): List<InetAddress> { dohCalls++; return dohAnswer(hostname) } } }, { clock },
            probe = { true }, runInBackground = { it.run() })

    @Test fun openDnsIsTheDefault() {
        assertEquals(DnsChoice.OpenDns, DnsChoice.DEFAULT)
        assertEquals(DnsChoice.OpenDns, DnsChoice.of(null))
        assertEquals(DnsChoice.OpenDns, DnsChoice.of("Nonsense"))
        assertEquals(DnsChoice.Cloudflare, DnsChoice.of("Cloudflare"))
        assertEquals(DnsChoice.OpenDns, dns().choice)
    }

    @Test fun encryptedAnswerIsUsedIpv4FirstAndRemembered() {
        val d = dns()
        assertEquals(listOf(v4, v6), d.lookup("cdn.example"))
        assertEquals(listOf(v4, v6), d.lookup("cdn.example"))
        assertEquals("looked up once, then remembered", 1, dohCalls)
        assertEquals(0, phoneCalls)
        assertEquals("OpenDNS", d.answeredBy["cdn.example"])
        clock += SwitchableDns.CACHE_MS + 1
        d.lookup("cdn.example")
        assertEquals("asked again once the answer is old", 2, dohCalls)
    }

    @Test fun phoneChoiceUsesThePhoneDns() {
        val d = dns(MemoryStore(DnsChoice.System))
        assertEquals(listOf(phoneAddress), d.lookup("cdn.example"))
        assertEquals(0, dohCalls)
        assertEquals("Phone", d.answeredBy["cdn.example"])
    }

    @Test fun homeNetworkNamesAlwaysUseThePhoneDns() {
        val d = dns()
        listOf("nas", "jellyfin.local", "plex.lan", "server.home", "box.home.arpa", "localhost").forEach { d.lookup(it) }
        assertEquals(0, dohCalls)
        assertEquals(6, phoneCalls)
        assertTrue(SwitchableDns.isLocal("NAS.LOCAL."))
        assertFalse(SwitchableDns.isLocal("images.metahub.space"))
    }

    @Test fun unreachableServiceFallsBackAndRestsForAMinute() {
        dohAnswer = { throw UnknownHostException("failed").apply { initCause(IOException("timeout")) } }
        val d = dns()
        assertEquals(listOf(phoneAddress), d.lookup("a.example"))
        assertEquals(listOf(phoneAddress), d.lookup("b.example"))
        assertEquals("no second wait on a failing service", 1, dohCalls)
        clock += SwitchableDns.FALLBACK_MS + 1
        dohAnswer = { listOf(v4) }
        assertEquals(listOf(v4), d.lookup("c.example"))
        assertEquals(2, dohCalls)
    }

    @Test fun unknownNameFallsBackWithoutRestingTheService() {
        dohAnswer = { host -> if (host == "only-at-home.example") throw UnknownHostException("$host: NXDOMAIN") else listOf(v4) }
        val d = dns()
        assertEquals(listOf(phoneAddress), d.lookup("only-at-home.example"))
        assertEquals(listOf(v4), d.lookup("cdn.example"))
        assertEquals(2, dohCalls)
    }

    @Test fun changingTheChoiceIsSavedAndForgetsOldAnswers() {
        val store = MemoryStore()
        val d = dns(store)
        d.lookup("cdn.example")
        d.select(DnsChoice.Cloudflare)
        assertEquals(DnsChoice.Cloudflare, store.value)
        d.lookup("cdn.example")
        assertEquals(2, dohCalls)
        assertEquals("Cloudflare", d.answeredBy["cdn.example"])
    }

    @Test fun choiceSurvivesARestart() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        PrefsDnsChoiceStore(ctx).save(DnsChoice.Google)
        assertEquals(DnsChoice.Google, SwitchableDns(PrefsDnsChoiceStore(ctx)).choice)
    }

    @Test fun eachServiceHasAnEncryptedAddressAndBootstrap() {
        DnsChoice.entries.filter { it != DnsChoice.System }.forEach {
            assertTrue(it.url!!.startsWith("https://"))
            assertTrue(it.bootstrap.isNotEmpty())
            assertNotNull(SwitchableDns.dohFor(it))
        }
        assertNull(SwitchableDns.dohFor(DnsChoice.System))
    }

    @Test fun appTrafficAndVideoUseTheAppDns() {
        val c = AppContainer(ApplicationProvider.getApplicationContext())
        assertSame(c.dns, c.http.dns)
        assertSame(c.dns, c.imageHttp.dns)
        assertSame(c.dns, c.playerHttp.dns)
        assertNull("no disk cache for video", c.playerHttp.cache)
    }
}
