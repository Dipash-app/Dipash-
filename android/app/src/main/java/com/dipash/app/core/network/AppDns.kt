package com.dipash.app.core.network

import android.content.Context
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.Inet4Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Who answers Dipash's address lookups. Encrypted (DNS over HTTPS), so the internet provider can't slow
 * down, change or block the answers. The bootstrap addresses are the services' own public resolver
 * addresses, so finding the DNS service doesn't itself need a lookup.
 */
enum class DnsChoice(val label: String, val url: String?, val bootstrap: List<String>) {
    OpenDns("OpenDNS", "https://doh.opendns.com/dns-query", listOf("146.112.41.2", "2620:119:fc::2")),
    Cloudflare("Cloudflare", "https://cloudflare-dns.com/dns-query", listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111")),
    Google("Google", "https://dns.google/dns-query", listOf("8.8.8.8", "8.8.4.4", "2001:4860:4860::8888")),
    System("Phone", null, emptyList());

    companion object {
        val DEFAULT = OpenDns
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** Where the choice is kept: read synchronously at start, so the first request already uses it. */
interface DnsChoiceStore {
    fun load(): DnsChoice
    fun save(choice: DnsChoice)
}

class PrefsDnsChoiceStore(context: Context) : DnsChoiceStore {
    private val prefs = context.getSharedPreferences("dipash_network", Context.MODE_PRIVATE)
    override fun load() = DnsChoice.of(prefs.getString("dns", null))
    override fun save(choice: DnsChoice) { prefs.edit().putString("dns", choice.name).apply() }
}

/**
 * The app's DNS: the chosen encrypted service, with answers remembered for a while, and the phone's own
 * DNS as a quiet fallback. Names on the home network (Jellyfin, Plex, shared folders) always go to the
 * phone's DNS, because a public service can't know them.
 */
class SwitchableDns(
    private val store: DnsChoiceStore,
    private val system: Dns = Dns.SYSTEM,
    private val resolverFor: (DnsChoice) -> Dns? = ::dohFor,
    private val now: () -> Long = { android.os.SystemClock.elapsedRealtime() },
) : Dns {
    @Volatile var choice: DnsChoice = store.load()
        private set

    private class Entry(val addresses: List<InetAddress>, val expires: Long)
    private val cache = ConcurrentHashMap<String, Entry>()
    private val resolvers = ConcurrentHashMap<DnsChoice, Dns>()
    /** After the service fails, use the phone's DNS for a minute instead of waiting on it again for every name. */
    @Volatile private var downUntil = 0L

    /** Which service answered the last lookup of each name, for the diagnostic. */
    val answeredBy = ConcurrentHashMap<String, String>()

    fun select(next: DnsChoice) {
        if (next == choice) return
        choice = next
        store.save(next)
        cache.clear(); downUntil = 0L
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val current = choice
        if (current == DnsChoice.System || isLocal(hostname)) return phone(hostname)
        val t = now()
        cache[hostname]?.let { if (it.expires > t) return it.addresses }
        if (t < downUntil) return phone(hostname)
        val resolver = resolvers.getOrPut(current) { resolverFor(current) ?: return phone(hostname) }
        val found = try {
            resolver.lookup(hostname)
        } catch (e: UnknownHostException) {
            // No cause: the service answered "no such name" (e.g. a name only the home network knows).
            // With a cause: the service couldn't be reached, so rest it for a minute.
            if (e.cause != null) downUntil = t + FALLBACK_MS
            emptyList()
        } catch (e: Exception) {
            downUntil = t + FALLBACK_MS
            emptyList()
        }
        if (found.isEmpty()) return phone(hostname)
        // IPv4 first: some networks hand out IPv6 addresses they can't actually reach.
        val ordered = found.sortedBy { if (it is Inet4Address) 0 else 1 }
        cache[hostname] = Entry(ordered, t + CACHE_MS)
        answeredBy[hostname] = current.label
        return ordered
    }

    private fun phone(hostname: String): List<InetAddress> {
        val list = system.lookup(hostname)
        answeredBy[hostname] = DnsChoice.System.label
        return list
    }

    companion object {
        const val CACHE_MS = 10 * 60_000L
        const val FALLBACK_MS = 60_000L

        private val LOCAL_SUFFIXES = listOf(".local", ".lan", ".home", ".internal", ".home.arpa", ".localdomain")

        fun isLocal(host: String): Boolean {
            val h = host.lowercase().trimEnd('.')
            return '.' !in h || h == "localhost" || LOCAL_SUFFIXES.any { h.endsWith(it) }
        }

        private val bootstrapClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .callTimeout(5, TimeUnit.SECONDS)
                .build()
        }

        fun dohFor(choice: DnsChoice): Dns? {
            val url = choice.url ?: return null
            return DnsOverHttps.Builder()
                .client(bootstrapClient)
                .url(url.toHttpUrl())
                .bootstrapDnsHosts(choice.bootstrap.map { InetAddress.getByName(it) })
                .includeIPv6(true)
                .resolvePrivateAddresses(true)
                .build()
        }
    }
}
