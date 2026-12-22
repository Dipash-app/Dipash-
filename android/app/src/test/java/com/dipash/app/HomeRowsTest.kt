package com.dipash.app

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.addons.AddonCatalog
import com.dipash.app.core.data.home.HomeLayout
import com.dipash.app.core.data.home.readyAdded
import com.dipash.app.core.data.home.addReady
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.metadata.Feed
import com.dipash.app.core.data.metadata.MetadataProvider
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.settings.SettingsRepository
import com.dipash.app.core.data.sync.Backup
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeViewModel
import com.dipash.app.feature.tv.tvRows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.ConcurrentHashMap

/** Organise Home rows: hidden rows aren't fetched, the add-on limit counts shown rows, backups and TV. */
@RunWith(AndroidJUnit4::class)
class HomeRowsTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
    private val jobs = mutableListOf<kotlinx.coroutines.Job>()

    @After fun tearDown() { jobs.forEach { it.cancel() }; db.close() }

    private fun t(id: String) = Title(id, TitleType.Movie, "Title $id", background = "https://images.metahub.space/background/medium/$id/img")

    private class Meta : MetadataProvider {
        override val name = "Fake"
        override val genres = emptyList<String>()
        val asked: MutableSet<String> = ConcurrentHashMap.newKeySet()
        override suspend fun feed(feed: Feed, skip: Int): List<Title> {
            val key = when (feed) {
                is Feed.Popular -> if (feed.type == TitleType.Movie) "popM" else "popS"
                is Feed.TopRated -> if (feed.type == TitleType.Movie) "top" else "topS"
                is Feed.Year -> "new"
                is Feed.Genre -> "genre"
            }
            asked += key
            return (1..8).map { Title("tt$key$it", feed.type, "T $key $it", background = "https://x/$key$it.jpg") }
        }
        override suspend fun search(type: TitleType, query: String) = emptyList<Title>()
        override suspend fun details(type: TitleType, id: String): TitleDetails = throw java.io.IOException("not here")
    }

    private fun waitUntil(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 8_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (cond()) return
            if (System.currentTimeMillis() > end) fail("Timed out waiting for: $what")
            Thread.sleep(5)
        }
    }

    @Test fun hiddenRowsArentFetchedAndComeBackWhenShown() {
        val meta = Meta()
        val all = HomeLayout.builtIn(false)
        val layout = MutableStateFlow(HomeLayout().hide(all, HomeLayout.NEW, true).hide(all, HomeLayout.TOP, true).hide(all, HomeLayout.PICK, true))
        val vm = HomeViewModel(meta, LibraryRepository(db.library()), PlaybackRepository(db.playback()), null, null, null, layoutFlow = layout)
        jobs += CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        waitUntil("rows") { vm.state.value.feeds.trendingMovies.isNotEmpty() && !vm.state.value.feeds.loading }
        assertEquals(setOf("popM", "popS"), meta.asked.toSet()) // New This Year, All-Time Greats and Tonight's pick: never asked
        assertFalse(vm.state.value.order(tv = false).any { it.id == HomeLayout.NEW })
        // Shown again: Home loads it, quietly.
        layout.value = layout.value.hide(all, HomeLayout.NEW, false)
        waitUntil("new row") { vm.state.value.feeds.newReleases.isNotEmpty() }
        assertTrue("new" in meta.asked)
    }

    @Test fun addonLimitCountsShownRowsInTheUsersOrder() {
        val cats = (1..15).map { AddonCatalog("https://a.example/manifest.json", "Add-on", TitleType.Movie, "c$it", "Catalog $it", true) }
        val rows = HomeLayout.builtIn(false) + cats.map { com.dipash.app.feature.home.rowInfoOf(it) }
        var l = HomeLayout()
        assertEquals(cats.take(12), HomeViewModel.catalogsToLoad(cats, l))
        l = l.hide(rows, HomeLayout.addonId(cats[0].key), true).hide(rows, HomeLayout.addonId(cats[1].key), true)
            .move(rows, HomeLayout.addonId(cats[14].key), -100)
        val load = HomeViewModel.catalogsToLoad(cats, l)
        assertEquals(12, load.size)
        assertEquals(cats[14], load.first()) // moved to the top: loads first
        assertFalse(cats[0] in load || cats[1] in load) // hidden: never loaded
        assertEquals(listOf(cats[14]) + cats.subList(2, 13), load) // the two hidden ones made room: 2…12 load, 13 is the 13th shown
    }

    private class AddonDb : com.dipash.app.core.data.addons.AddonDao {
        val rows = kotlinx.coroutines.flow.MutableStateFlow<List<com.dipash.app.core.data.addons.AddonEntry>>(emptyList())
        override fun all() = rows
        override suspend fun get(url: String) = rows.value.firstOrNull { it.manifestUrl == url }
        override suspend fun maxPosition() = rows.value.maxOfOrNull { it.position } ?: -1
        override suspend fun upsert(entry: com.dipash.app.core.data.addons.AddonEntry) { rows.value = rows.value.filter { it.manifestUrl != entry.manifestUrl } + entry }
        override suspend fun upsertAll(entries: List<com.dipash.app.core.data.addons.AddonEntry>) = entries.forEach { upsert(it) }
        override suspend fun delete(url: String) { rows.value = rows.value.filter { it.manifestUrl != url } }
    }

    /** Key window: changing the layout while a row loads, or one failed fetch, used to lose that row until a reload. */
    @Test fun aRowLoadingDuringALayoutChangeOrAFailedOneComesBack() = runBlocking {
        val server = okhttp3.mockwebserver.MockWebServer()
        val flakyCalls = java.util.concurrent.atomic.AtomicInteger()
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): okhttp3.mockwebserver.MockResponse {
                val p = request.path!!
                fun json(b: String) = okhttp3.mockwebserver.MockResponse().setHeader("Content-Type", "application/json").setBody(b)
                fun metas(id: String) = json("""{"metas":[{"id":"tt$id","type":"movie","name":"Film $id","poster":"https://x/$id.jpg"}]}""")
                return when {
                    p.endsWith("manifest.json") -> json("""{"id":"rows","name":"Rows","version":"1","types":["movie"],"resources":["catalog"],
                        "catalogs":[{"type":"movie","id":"slow","name":"Slow"},{"type":"movie","id":"flaky","name":"Flaky"}]}""")
                    p.startsWith("/catalog/movie/slow") -> metas("101").setBodyDelay(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
                    p.startsWith("/catalog/movie/flaky") -> if (flakyCalls.incrementAndGet() == 1) okhttp3.mockwebserver.MockResponse().setResponseCode(500) else metas("202")
                    else -> okhttp3.mockwebserver.MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val repo = com.dipash.app.core.data.addons.AddonRepository(AddonDb(), okhttp3.OkHttpClient())
            repo.install(server.url("/manifest.json").toString())
            val cats = repo.catalogs.first()
            val all = HomeLayout.builtIn(false) + cats.map { com.dipash.app.feature.home.rowInfoOf(it) }
            val layout = MutableStateFlow(HomeLayout())
            val vm = HomeViewModel(Meta(), LibraryRepository(db.library()), PlaybackRepository(db.playback()), repo, null, null, layoutFlow = layout)
            jobs += CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
            fun names() = vm.state.value.addonRows.map { it.catalog.id }.toSet()
            // The flaky row fails at once; the slow one is still loading when the user moves a row.
            waitUntil("flaky tried") { flakyCalls.get() >= 1 }
            layout.value = layout.value.move(all, HomeLayout.addonId(cats.first { it.id == "flaky" }.key), -1)
            // Both arrive: the slow one wasn't stored as empty, and the failed one was asked again.
            waitUntil("both rows") { names() == setOf("slow", "flaky") }
            assertTrue(flakyCalls.get() >= 2)
        } finally { server.shutdown() }
    }

    @Test fun travelsInBackupsAndSetupButNotTheSyncFile() = runBlocking {
        val settings = SettingsRepository(ctx)
        val all = HomeLayout.builtIn(false)
        val mine = HomeLayout().move(all, HomeLayout.TOP, -100).hide(all, HomeLayout.SCENES, true).rename(all, HomeLayout.WATCHLIST, "My list")
        settings.setHomeLayout(mine)
        val library = LibraryRepository(db.library()); val playback = PlaybackRepository(db.playback())
        val full = Backup(library, playback, settings, null, null).export(includeAddresses = true)
        assertTrue("homeRows" in (Json.parseToJsonElement(full) as JsonObject))
        assertFalse("homeRows" in ((Json.parseToJsonElement(full) as JsonObject)["settings"] as JsonObject)) // the sync file copies "settings" only
        assertFalse("homeRows" in (Json.parseToJsonElement(Backup(library, playback, settings, null, null).exportSync()) as JsonObject))
        settings.setHomeLayout(HomeLayout())
        assertTrue(settings.settings.first().homeLayout.isDefault)
        Backup(library, playback, settings, null, null).restore(full)
        assertEquals(mine, settings.settings.first().homeLayout)
        // A backup without the field (older files) leaves this device's order alone.
        Backup(library, playback, settings, null, null).restore("""{"app":"Dipash","format":1,"settings":{"theme":"Obsidian"}}""")
        assertEquals(mine, settings.settings.first().homeLayout)
        settings.setHomeLayout(HomeLayout())
    }

    @Test fun tvRowsFollowTheLayout() {
        val all = HomeLayout.builtIn(true)
        val state = com.dipash.app.feature.home.HomeUiState(
            feeds = com.dipash.app.feature.home.HomeFeeds(loading = false, featured = listOf(t("tt1")), trendingMovies = listOf(t("tt2")), topRated = listOf(t("tt3"))),
            layout = HomeLayout().move(all, HomeLayout.TOP, -100).rename(all, HomeLayout.TOP, "Greats").hide(all, HomeLayout.MOVIES, true),
        )
        val keys = tvRows(state).map { it.key to it.heading }
        assertEquals("top" to "Greats", keys.first())
        assertFalse(keys.any { it.first == "movies" })
        assertEquals(com.dipash.app.feature.tv.ORGANISE_ROW, keys.last().first) // Organise Home rows, reachable from Home
    }

    @Test fun aLateAnswerForTheOldCountryIsIgnored() {
        val before = com.dipash.app.core.data.home.ReadyRows.deviceCountry
        com.dipash.app.core.data.home.ReadyRows.deviceCountry = { "IN" }
        try {
            val region = com.dipash.app.core.data.home.ReadyRows.REGION
            val answers = ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<List<Title>>>()
            val asked = java.util.concurrent.atomic.AtomicInteger()
            val repo = com.dipash.app.core.data.home.ReadyRowsRepository(java.io.File(ctx.cacheDir, "late-${System.nanoTime()}"), null, { true }, { q ->
                asked.incrementAndGet()
                val c = (q as com.dipash.app.core.data.home.ReadyQuery.TmdbDiscover).params.first { it.first == "with_origin_country" }.second
                answers.getOrPut(c) { kotlinx.coroutines.CompletableDeferred() }.await()
            })
            val all = HomeLayout.builtIn(false)
            val layout = MutableStateFlow(HomeLayout().addReady(all, region))
            val vm = HomeViewModel(Meta(), LibraryRepository(db.library()), PlaybackRepository(db.playback()), null, null, null, layoutFlow = layout, readyRows = repo)
            jobs += CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
            waitUntil("layout") { vm.state.value.layout.readyAdded().contains(region) }
            vm.needReady(region)
            waitUntil("India asked") { answers.containsKey("IN") }
            // The country changes while India is loading: the row asks again, for Japan.
            layout.value = layout.value.withArg(region, "JP")
            waitUntil("cleared") { vm.state.value.ready[region] == null }
            vm.needReady(region)
            waitUntil("Japan asked") { answers.containsKey("JP") }
            fun films(p: String) = (1..8).map { Title("tt$p$it", TitleType.Movie, "$p $it", poster = "https://x/$p$it.jpg") }
            answers.getValue("JP").complete(films("jp"))
            waitUntil("Japan shown") { (vm.state.value.ready[region] as? com.dipash.app.core.data.home.ReadyState.Loaded)?.titles?.first()?.id == "ttjp1" }
            // India's answer arrives late: ignored, Japan's titles stay, and no third request.
            answers.getValue("IN").complete(films("in"))
            repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            assertEquals("ttjp1", (vm.state.value.ready[region] as com.dipash.app.core.data.home.ReadyState.Loaded).titles.first().id)
            assertEquals(2, asked.get())
        } finally { com.dipash.app.core.data.home.ReadyRows.deviceCountry = before }
    }
}
