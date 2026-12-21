package com.dipash.app

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.metadata.Feed
import com.dipash.app.core.data.metadata.MetadataProvider
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.data.settings.LookMirror
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.components.ArtworkFallback
import com.dipash.app.core.design.components.ArtworkLoaded
import com.dipash.app.core.design.components.ArtworkPrefetch
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.network.DnsChoice
import com.dipash.app.core.network.DnsChoiceStore
import com.dipash.app.core.network.SwitchableDns
import com.dipash.app.core.security.MemorySecretStore
import com.dipash.app.core.security.SecretStore
import com.dipash.app.feature.home.HeroLogic
import com.dipash.app.feature.home.HomeFeedCache
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.nio.file.Files
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** First launch and covers: saved Home, rows as they arrive, the banner not waiting on TMDB, covers, DNS, look. */
@RunWith(AndroidJUnit4::class)
class StartupSpeedTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
    private val tmp: File = Files.createTempDirectory("startup").toFile()
    private val today = LocalDate.of(2026, 12, 21)
    private var server: MockWebServer? = null
    private val collectors = mutableListOf<kotlinx.coroutines.Job>()

    @After fun tearDown() {
        collectors.forEach { it.cancel() }
        server?.shutdown()
        db.close()
        tmp.deleteRecursively()
    }

    // ---------- helpers ----------

    private fun t(id: String, type: TitleType = TitleType.Movie, art: Boolean = true) = Title(
        id, type, "Title $id", poster = "https://images.metahub.space/poster/medium/$id/img",
        background = if (art) "https://images.metahub.space/background/medium/$id/img" else null, year = "2020",
        genres = listOf("Drama"), overview = "x".repeat(500),
    )
    private fun list(prefix: String, n: Int, type: TitleType = TitleType.Movie) = (1..n).map { t("tt$prefix$it", type) }

    /** Each catalogue answers only when the test lets it ([open]); a null answer is a failure. */
    private class GatedMetadata : MetadataProvider {
        override val name = "Fake"
        override val genres = emptyList<String>()
        private val gates = ConcurrentHashMap<String, CompletableDeferred<List<Title>?>>()
        val asked = ConcurrentHashMap.newKeySet<String>()
        fun gate(key: String): CompletableDeferred<List<Title>?> = gates.getOrPut(key) { CompletableDeferred() }
        fun open(key: String, items: List<Title>?) { gate(key).complete(items) }
        override suspend fun feed(feed: Feed, skip: Int): List<Title> {
            val key = when (feed) {
                is Feed.Popular -> if (feed.type == TitleType.Movie) "popM" else "popS"
                is Feed.TopRated -> if (feed.type == TitleType.Movie) "top" else "topS"
                is Feed.Year -> "new"
                is Feed.Genre -> "genre"
            }
            asked += key
            return gate(key).await() ?: throw IOException("offline")
        }
        override suspend fun search(type: TitleType, query: String) = emptyList<Title>()
        override suspend fun details(type: TitleType, id: String): TitleDetails = throw IOException("not here")
    }

    private fun vm(meta: MetadataProvider, cache: HomeFeedCache? = null, tmdb: Tmdb? = null, capMs: Long = HomeViewModel.TRENDING_CAP_MS): HomeViewModel {
        val vm = HomeViewModel(meta, LibraryRepository(db.library()), PlaybackRepository(db.playback()), null, tmdb, cache, capMs) { today }
        collectors += CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        return vm
    }

    private fun feeds(vm: HomeViewModel): HomeFeeds = vm.state.value.feeds

    /** Runs the main looper until [cond] holds (Robolectric runs the test on the main thread). */
    private fun waitUntil(what: String, timeoutMs: Long = 8_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (cond()) return
            if (System.currentTimeMillis() > end) fail("Timed out waiting for: $what")
            Thread.sleep(5)
        }
    }

    private fun settle(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
    }

    // ---------- saved Home ----------

    @Test fun savedFeedsRoundTripCompactly() {
        var now = 1_000_000L
        val cache = HomeFeedCache(File(tmp, "home/feeds.json")) { now }
        val f = HomeFeeds(loading = false, featured = list("f", 3), tonightsPick = t("tt9"), trendingMovies = list("m", 70),
            trendingSeries = list("s", 5, TitleType.Series), newReleases = list("n", 4), topRated = list("t", 6))
        cache.write(f, today.toEpochDay())
        now += 60_000
        val back = cache.read()!!
        assertEquals(today.toEpochDay(), back.day)
        assertFalse(back.feeds.loading)
        assertEquals(f.featured.map { it.id }, back.feeds.featured.map { it.id })
        assertEquals("tt9", back.feeds.tonightsPick?.id)
        assertEquals("rows are capped", HomeFeedCache.MAX_PER_ROW, back.feeds.trendingMovies.size)
        assertEquals(TitleType.Series, back.feeds.trendingSeries.first().type)
        val one = back.feeds.topRated.first()
        assertEquals(f.topRated.first().copy(overview = "x".repeat(HomeFeedCache.MAX_OVERVIEW)), one)
    }

    @Test fun corruptOrOldSavedFeedsAreIgnoredAndRemoved() {
        var now = 1_000_000L
        val file = File(tmp, "home/feeds.json")
        val cache = HomeFeedCache(file) { now }
        file.parentFile!!.mkdirs(); file.writeText("{not json")
        assertNull(cache.read())
        assertFalse("a broken copy is deleted", file.exists())

        cache.write(HomeFeeds(loading = false, trendingMovies = list("m", 3)), today.toEpochDay())
        assertNotNull(cache.read())
        now += HomeFeedCache.MAX_AGE_MS + 1
        assertNull("older than two weeks", cache.read())
        assertFalse(file.exists())

        // An empty Home is never saved.
        cache.write(HomeFeeds(loading = false), today.toEpochDay())
        assertFalse(file.exists())
    }

    @Test fun savedHomeShowsAtOnceThenFreshRowsReplaceIt() {
        val cache = HomeFeedCache(File(tmp, "home/feeds.json"))
        val oldMovies = list("old", 8)
        val pick = t("ttpick")
        cache.write(HomeFeeds(loading = false, featured = listOf(t("tthero")) + list("h", 4), tonightsPick = pick,
            trendingMovies = oldMovies, topRated = listOf(pick) + list("ot", 5)), today.toEpochDay())
        val meta = GatedMetadata()
        val vm = vm(meta, cache)
        waitUntil("saved rows") { feeds(vm).trendingMovies.isNotEmpty() }
        assertFalse("not loading: the saved Home is up", feeds(vm).loading)
        assertEquals(oldMovies.map { it.id }, feeds(vm).trendingMovies.map { it.id })
        assertEquals("tthero", feeds(vm).featured.first().id)

        val fresh = list("new", 10)
        meta.open("popM", fresh); meta.open("popS", list("s", 6, TitleType.Series))
        waitUntil("fresh movies") { feeds(vm).trendingMovies.any { it.id.startsWith("ttnew") } }
        assertFalse(feeds(vm).loading)
        assertEquals("the slide on screen stays", "tthero", feeds(vm).featured.first().id)
        meta.open("new", list("n", 5)); meta.open("top", listOf(pick) + list("t", 30)); meta.open("topS", list("ts", 5, TitleType.Series))
        waitUntil("all rows") { feeds(vm).topRated.any { it.id.startsWith("ttt") } }
        assertEquals("Tonight's pick kept while still a choice (the Journal isn't rebuilt)", "ttpick", feeds(vm).tonightsPick?.id)
        waitUntil("saved for next time") { cache.read()?.feeds?.trendingMovies?.any { it.id.startsWith("ttnew") } == true }
    }

    @Test fun rowsArriveOnTheirOwnAndASlowCatalogueBlocksNothing() {
        val meta = GatedMetadata()
        val vm = vm(meta)
        waitUntil("all five asked at once") { meta.asked.size == 5 }
        assertTrue(feeds(vm).loading)
        meta.open("popM", list("m", 12))
        waitUntil("movies row") { feeds(vm).trendingMovies.isNotEmpty() }
        assertTrue("still loading the others", feeds(vm).loading)
        assertTrue(feeds(vm).topRated.isEmpty())
        meta.open("popS", list("s", 6, TitleType.Series))
        waitUntil("banner from Cinemeta") { feeds(vm).featured.isNotEmpty() }
        meta.open("top", list("t", 30))
        meta.open("new", null) // a failed catalogue just leaves its row out
        waitUntil("top row") { feeds(vm).topRated.isNotEmpty() }
        assertTrue("TopSeries is still out", feeds(vm).loading)
        meta.open("topS", list("ts", 5, TitleType.Series))
        waitUntil("done") { !feeds(vm).loading }
        assertTrue(feeds(vm).newReleases.isEmpty())
        assertNotNull(feeds(vm).tonightsPick)
        assertNull(feeds(vm).error)
    }

    @Test fun nothingArrivingShowsTheErrorOnlyWithoutASavedHome() {
        val meta = GatedMetadata()
        listOf("popM", "popS", "new", "top", "topS").forEach { meta.open(it, null) }
        val vm = vm(meta)
        waitUntil("error") { feeds(vm).error != null }
        assertFalse(feeds(vm).loading)
    }

    // ---------- the banner and TMDB ----------

    private fun tmdbServer(trendingDelayMs: Long): Tmdb {
        val s = MockWebServer()
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("trending/movie") -> MockResponse().setBody("""{"results":[{"id":603,"title":"The Matrix","backdrop_path":"/m.jpg","poster_path":"/p.jpg"}]}""")
                        .setBodyDelay(trendingDelayMs, TimeUnit.MILLISECONDS)
                    path.contains("trending/tv") -> MockResponse().setBody("""{"results":[]}""").setBodyDelay(trendingDelayMs, TimeUnit.MILLISECONDS)
                    path.contains("movie/603/external_ids") -> MockResponse().setBody("""{"imdb_id":"tt0133093"}""")
                    else -> MockResponse().setResponseCode(404).setBody("{}")
                }
            }
        }
        s.start(); server = s
        val secrets = MemorySecretStore().apply { put("tmdb_key", "0123456789abcdef0123456789abcdef") }
        return Tmdb(OkHttpClient(), secrets, s.url("/3").toString().trimEnd('/'))
    }

    @Test fun bannerDoesNotWaitForSlowTmdb() {
        val api = tmdbServer(trendingDelayMs = 5_000)
        val meta = GatedMetadata()
        val vm = vm(meta, tmdb = api, capMs = 300)
        waitUntil("asked") { meta.asked.size == 5 }
        val opened = System.currentTimeMillis()
        meta.open("popM", list("m", 12)); meta.open("popS", list("s", 6, TitleType.Series))
        waitUntil("banner", timeoutMs = 2_000) { feeds(vm).featured.isNotEmpty() }
        assertTrue("shown without waiting on TMDB", System.currentTimeMillis() - opened < 2_000)
        listOf("new", "top", "topS").forEach { meta.open(it, list(it, 3)) }
        waitUntil("done") { !feeds(vm).loading }
        settle(500) // past the cap
        assertFalse("trending that missed the cap isn't swapped in", feeds(vm).featured.any { it.id == "tt0133093" })
    }

    @Test fun quickTmdbJoinsTheBannerKeepingTheSlideOnScreen() {
        val api = tmdbServer(trendingDelayMs = 0)
        val meta = GatedMetadata()
        val vm = vm(meta, tmdb = api, capMs = 5_000)
        // Few enough titles that every one fits in the banner (its order is shuffled each launch).
        meta.open("popM", list("m", 3)); meta.open("popS", list("s", 2, TitleType.Series))
        waitUntil("banner") { feeds(vm).featured.isNotEmpty() }
        val first = feeds(vm).featured.first().id
        waitUntil("trending joined") { feeds(vm).featured.any { it.id == "tt0133093" } }
        assertEquals(first, feeds(vm).featured.first().id)
        assertEquals("https://images.metahub.space/logo/medium/tt0133093/img", feeds(vm).featured.first { it.id == "tt0133093" }.logo)
    }

    @Test fun heroLogicKeepsTheFirstSlideAndTheDaysPick() = runBlocking {
        val next = list("n", 9)
        val kept = HeroLogic.keepFirst(t("ttold"), next, emptySet())
        assertEquals("ttold", kept.first().id)
        assertEquals(7, kept.size)
        assertEquals("a finished film isn't kept", next, HeroLogic.keepFirst(t("ttold"), next, setOf("ttold")))
        val top = list("t", 30)
        assertEquals("ttt5", HeroLogic.tonightsPick(top, emptyList(), emptySet(), today, keep = t("ttt5"))?.id)
        assertEquals(top[today.dayOfYear % 30].id, HeroLogic.tonightsPick(top, emptyList(), emptySet(), today, keep = t("ttgone"))?.id)
        val hero = HeroLogic.pick(list("m", 12), list("s", 4, TitleType.Series), emptyList(), null, null, emptySet(), today, 1L) { _, _ -> null }
        assertEquals(7, hero.size)
    }

    // ---------- covers ----------

    @Test fun missingCoverStopsRetryingAfter404AndAfterAFewTries() {
        assertNull(ArtworkFallback.nextRetryMs(0, 404))
        assertNull(ArtworkFallback.nextRetryMs(0, 410))
        assertEquals(1500L, ArtworkFallback.nextRetryMs(0, 503))
        assertEquals(1500L, ArtworkFallback.nextRetryMs(0, null))
        assertEquals(12_000L, ArtworkFallback.nextRetryMs(3, null))
        assertNull("stops after four tries", ArtworkFallback.nextRetryMs(ArtworkFallback.MAX_RETRIES, null))
        val notFound = coil3.network.HttpException(coil3.network.NetworkResponse(code = 404))
        assertEquals(404, ArtworkFallback.httpCode(notFound))
        assertNull(ArtworkFallback.httpCode(IOException("timeout")))
    }

    @Test fun prefetchSkipsCoversTheCardsOnScreenLoad() {
        val movies = list("m", 20); val top = list("t", 20)
        val urls = ArtworkPrefetch.homePosters(listOf("movies" to movies, "top" to top), onScreen = setOf("movies"), visiblePerRow = 4, ahead = 6)
        val visible = movies.take(4).map { it.poster }
        assertTrue("nothing the visible cards fetch", urls.none { it in visible })
        assertEquals(movies.subList(4, 10).map { it.poster }, urls.take(6))
        assertEquals("a row below the screen starts at its first cover", top.take(6).map { it.poster }, urls.drop(6))
    }

    @Test fun pageGlowWaitsForTheBannerPictureInsteadOfFetchingItTwice() = runBlocking {
        val url = "https://images.metahub.space/background/medium/tt1/img"
        ArtworkLoaded.started(url)
        val waiting = async(Dispatchers.Default) { ArtworkLoaded.await(url, 5_000); System.currentTimeMillis() }
        Thread.sleep(150)
        assertFalse("still waiting on the banner", waiting.isCompleted)
        val before = ArtworkLoaded.arrived.value
        val done = System.currentTimeMillis()
        ArtworkLoaded.finished(url, shown = true)
        assertTrue(waiting.await() >= done)
        assertEquals(before + 1, ArtworkLoaded.arrived.value)
        // Nobody loading it: no wait at all.
        val start = System.currentTimeMillis()
        ArtworkLoaded.await("https://example.com/none.jpg", 5_000)
        assertTrue(System.currentTimeMillis() - start < 1_000)
    }

    // ---------- encrypted DNS ----------

    @Test fun dnsCheckUsesTheLookupResolverThenWarmsTheMainHosts() {
        val asked = mutableListOf<String>()
        val addr = InetAddress.getByAddress("x", byteArrayOf(93, 184.toByte(), 216.toByte(), 34))
        val resolver = object : Dns { override fun lookup(hostname: String): List<InetAddress> { asked += hostname; return listOf(addr) } }
        var made = 0
        val store = object : DnsChoiceStore { override fun load() = DnsChoice.Cloudflare; override fun save(choice: DnsChoice) {} }
        val dns = SwitchableDns(store, Dns.SYSTEM, { made++; resolver }, { 1_000L }, runInBackground = { it.run() })
        assertEquals(DnsChoice.Cloudflare, dns.inUse)
        assertEquals("one resolver: the check's connection is the lookups' connection", 1, made)
        assertEquals(listOf(SwitchableDns.PROBE_HOST) + SwitchableDns.WARM_HOSTS, asked)
        dns.lookup("images.metahub.space")
        assertEquals("already looked up in the background", 1 + SwitchableDns.WARM_HOSTS.size, asked.size)
    }

    // ---------- TMDB key off the main thread ----------

    @Test fun tmdbKnowsItIsConnectedWithoutReadingTheKey() {
        val secrets = object : SecretStore {
            var reads = 0
            override fun get(key: String): String? { reads++; return "0123456789abcdef0123456789abcdef" }
            override fun has(key: String) = key == "tmdb_key"
            override fun put(key: String, value: String) {}
            override fun remove(key: String) {}
        }
        val api = Tmdb(OkHttpClient(), secrets)
        assertTrue(api.isConnected)
        assertEquals("no Keystore read while it is made", 0, secrets.reads)
        assertFalse(Tmdb(OkHttpClient(), MemorySecretStore()).isConnected)
    }

    // ---------- the look at start-up ----------

    @Test fun lookIsMirroredAndReadAtStart() {
        assertEquals("nothing saved yet: the defaults", AppSettings(), LookMirror.initial(ctx))
        val mine = AppSettings(themeMode = ThemeMode.Lumiere, accent = Accent.entries.last(), journal = true, journalPalette = JournalPalette.Noir)
        LookMirror.remember(ctx, mine)
        val first = LookMirror.initial(ctx)
        assertEquals(ThemeMode.Lumiere, first.themeMode)
        assertEquals(Accent.entries.last(), first.accent)
        assertTrue(first.journal)
        assertEquals(JournalPalette.Noir, first.journalPalette)
        assertEquals("the mode and both palettes come back too", mine.look, first.look)
        assertEquals("only the look is mirrored", AppSettings().player, first.player)
        assertEquals(mapOf("theme" to "Lumiere", "accent" to Accent.entries.last().name, "journal" to "true", "journalPalette" to "Noir", "look" to mine.look.encode()), LookMirror.snapshot(mine))
    }
}
