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

    /**
     * The resolvers tried in turn: the chosen one, then the other encrypted ones (Cloudflare, Google, OpenDNS);
     * empty for the phone's own. Only when none of them answers does the app use the phone's own DNS.
     * Same order as iOS (`DnsChoice.tryOrder`).
     */
    val tryOrder: List<DnsChoice>
        get() = if (this == System) emptyList() else listOf(this) + listOf(Cloudflare, Google, OpenDns).filter { it != this }
}

/**
 * What the app's DNS is doing right now, for Settings → Network.
 * [inUse] is the encrypted service answering lookups (null: the phone's own DNS); [checking] is true while
 * the services are being tried (the phone's DNS is used meanwhile).
 */
data class DnsStatus(val wanted: DnsChoice, val inUse: DnsChoice?, val checking: Boolean) {
    /** Shown under "In use now" when something other than the chosen service answers. */
    val note: String?
        get() = when {
            wanted == DnsChoice.System || checking -> null
            inUse == wanted -> null
            inUse != null -> "${wanted.label} couldn't be reached on this network, so Dipash is using ${inUse.label} (also encrypted). It tries ${wanted.label} again when the network changes."
            else -> "None of the encrypted DNS services could be reached on this network, so Dipash is using the phone's own DNS. It tries again when the network changes."
        }

    val inUseLabel: String
        get() = when {
            wanted == DnsChoice.System -> "Phone's own DNS"
            checking -> "Phone's own DNS, while ${wanted.label} is checked"
            inUse != null -> "${inUse.label} (encrypted)"
            else -> "Phone's own DNS"
        }
}

/**
 * What counts as a DNS answer over HTTPS (RFC 8484): the wire question for example.com and the checks on a reply.
 * The app's own check now asks through the resolver lookups use ([SwitchableDns]), so its connection is reused.
 */
object DnsProbe {
    /** The DNS wire query for example.com A, ID 0, recursion desired. */
    val QUESTION: ByteArray = run {
        val b = mutableListOf<Byte>(0, 0, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0)
        for (label in listOf("example", "com")) { b.add(label.length.toByte()); label.forEach { b.add(it.code.toByte()) } }
        b.addAll(listOf<Byte>(0, 0, 1, 0, 1))
        b.toByteArray()
    }

    /** [QUESTION] as base64url without padding, the `dns` parameter of an RFC 8484 GET. */
    val QUESTION_PARAM: String = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(QUESTION)

    /**
     * True for an HTTP 200 whose body is a DNS response to our question: at least a full header, the same ID (0),
     * the response bit set, and no server failure or refusal (rcode 2 or 5).
     */
    fun accepts(code: Int, body: ByteArray?): Boolean {
        if (code != 200 || body == null || body.size < 12) return false
        if (body[0].toInt() != 0 || body[1].toInt() != 0) return false
        if (body[2].toInt() and 0x80 == 0) return false
        val rcode = body[3].toInt() and 0x0F
        return rcode != 2 && rcode != 5
    }

    const val RETRY_PAUSE_MS = 1_000L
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
 *
 * Check first, then switch: at start, after a change of choice and when the network changes, the phone's own
 * DNS answers while the services in [DnsChoice.tryOrder] are asked a real DNS question in the background; the
 * first that answers properly is used from then on. If none answers, the phone's DNS stays. Lookups never wait
 * on the check.
 */
class SwitchableDns(
    private val store: DnsChoiceStore,
    private val system: Dns = Dns.SYSTEM,
    private val resolverFor: (DnsChoice) -> Dns? = ::dohFor,
    private val now: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    /**
     * The reachability check. Null (the app): the check is asked through the very resolver lookups will use, so its
     * encrypted connection is already open for the first real lookup, and the app's main hosts are looked up
     * straight after it passes ([warmHosts]).
     */
    private val probe: ((DnsChoice) -> Boolean)? = null,
    private val runInBackground: (Runnable) -> Unit = { checkExecutor.execute(it) },
    /** Names looked up in the background once a service passes the check, so the first covers don't wait on DNS. */
    private val warmHosts: List<String> = if (probe == null) WARM_HOSTS else emptyList(),
) : Dns {
    @Volatile var choice: DnsChoice = store.load()
        private set

    private val generation = java.util.concurrent.atomic.AtomicInteger()
    private val _status = kotlinx.coroutines.flow.MutableStateFlow(DnsStatus(choice, null, choice != DnsChoice.System))
    /** Which service is answering right now; Settings → Network shows it. */
    val status: kotlinx.coroutines.flow.StateFlow<DnsStatus> = _status

    /** The encrypted service answering lookups right now; null: the phone's own DNS. */
    val inUse: DnsChoice? get() = _status.value.inUse

    private class Entry(val addresses: List<InetAddress>, val expires: Long)
    private val cache = ConcurrentHashMap<String, Entry>()
    private val resolvers = ConcurrentHashMap<DnsChoice, Dns>()
    /** After the service fails, use the phone's DNS for a minute instead of waiting on it again for every name. */
    @Volatile private var downUntil = 0L

    /** Which service answered the last lookup of each name, for the diagnostic. */
    val answeredBy = ConcurrentHashMap<String, String>()

    init { recheck() }

    /** Tries the services again (the phone's DNS is used meanwhile). Called on start, on a new choice and when the network changes. */
    fun recheck() {
        val mine = generation.incrementAndGet()
        val wanted = choice
        val order = wanted.tryOrder
        if (order.isEmpty()) { _status.value = DnsStatus(wanted, null, false); return }
        _status.value = DnsStatus(wanted, null, true)
        runInBackground(Runnable {
            for (candidate in order) {
                val ok = runCatching { probe?.invoke(candidate) ?: viaResolver(candidate) }.getOrDefault(false)
                if (generation.get() != mine) return@Runnable
                if (ok) {
                    downUntil = 0L
                    _status.value = DnsStatus(wanted, candidate, false)
                    // Still on the check's thread: look up the app's main hosts now, over the connection the check
                    // just opened. Lookups never wait on this; a name asked meanwhile is simply looked up as usual.
                    for (host in warmHosts) {
                        if (generation.get() != mine) return@Runnable
                        runCatching { lookup(host) }
                    }
                    return@Runnable
                }
            }
            if (generation.get() == mine) _status.value = DnsStatus(wanted, null, false)
        })
    }

    /**
     * The check through [candidate]'s own resolver (the one lookups use): a real question for example.com, answered
     * with addresses, with one retry. A captive portal or block page fails, since it is no DNS answer.
     */
    private fun viaResolver(candidate: DnsChoice): Boolean {
        val resolver = resolvers.getOrPut(candidate) { resolverFor(candidate) ?: return false }
        for (attempt in 0 until 2) {
            if (runCatching { resolver.lookup(PROBE_HOST).isNotEmpty() }.getOrDefault(false)) return true
            if (attempt == 0) try { Thread.sleep(DnsProbe.RETRY_PAUSE_MS) } catch (_: InterruptedException) { Thread.currentThread().interrupt(); return false }
        }
        return false
    }

    fun select(next: DnsChoice) {
        if (next == choice) return
        choice = next
        store.save(next)
        cache.clear(); downUntil = 0L
        recheck()
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val current = inUse
        if (current == null || isLocal(hostname)) return phone(hostname)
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
        /** One background thread for the checks; daemon, so it never keeps the process alive. */
        private val checkExecutor by lazy {
            java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "dipash-dns-check").apply { isDaemon = true } }
        }

        const val CACHE_MS = 10 * 60_000L
        const val PROBE_HOST = "example.com"
        /** Catalogue, covers and (with a key) TMDB: what the first screen asks for. Only names; nothing about the user. */
        val WARM_HOSTS = listOf("images.metahub.space", "v3-cinemeta.strem.io", "image.tmdb.org", "api.themoviedb.org")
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

/**
 * Tells the app's DNS to check the services again when the phone moves to another network (Wi-Fi ↔ mobile data,
 * another Wi-Fi). The first report, the network at launch, is skipped: the start-up check already covers it.
 */
class DnsNetworkWatcher(private val dns: SwitchableDns) {
    private var last: String? = null

    /** Feeds one default-network report (null: offline); returns true when it started a new check. */
    @Synchronized fun onNetwork(key: String?): Boolean {
        val previous = last
        if (key == null) return false
        last = key
        if (previous == null || previous == key) return false
        dns.recheck()
        return true
    }

    fun start(context: Context) {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) { onNetwork(network.toString()) }
            })
        }
    }
}
