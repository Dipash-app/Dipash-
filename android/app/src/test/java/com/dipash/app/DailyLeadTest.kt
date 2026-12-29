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
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.DailyLead
import com.dipash.app.feature.home.DailyLeadStore
import com.dipash.app.feature.home.HomeFeedCache
import com.dipash.app.feature.home.Lead
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.LocalDate

/** The Daily Edition's lead (the banner's first slide): one per calendar day, a different one the next. */
@RunWith(AndroidJUnit4::class)
class DailyLeadTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
    private val tmp: File = Files.createTempDirectory("lead").toFile()
    private var today = LocalDate.of(2026, 12, 29)
    private val collectors = mutableListOf<kotlinx.coroutines.Job>()
    private val vms = mutableListOf<HomeViewModel>()

    @After fun tearDown() {
        collectors.forEach { it.cancel() }
        db.close()
        tmp.deleteRecursively()
    }

    private fun t(id: String, type: TitleType = TitleType.Movie, art: Boolean = true) = Title(
        id, type, "Title $id", poster = "https://img/poster/$id", background = if (art) "https://img/bg/$id" else null, year = "2020",
    )
    private fun list(prefix: String, n: Int, type: TitleType = TitleType.Movie) = (1..n).map { t("tt$prefix$it", type) }

    /** Catalogues that answer at once ([online]) or fail (offline). */
    private class Meta(var movies: List<Title>, var series: List<Title>, var online: Boolean = true) : MetadataProvider {
        override val name = "Fake"
        override val genres = emptyList<String>()
        override suspend fun feed(feed: Feed, skip: Int): List<Title> {
            if (!online) throw IOException("offline")
            return when (feed) {
                is Feed.Popular -> if (feed.type == TitleType.Movie) movies else series
                else -> emptyList()
            }
        }
        override suspend fun search(type: TitleType, query: String) = emptyList<Title>()
        override suspend fun details(type: TitleType, id: String): TitleDetails = throw IOException("not here")
    }

    private val cache = HomeFeedCache(File(tmp, "home/feeds.json"))

    private val leadFile = File(tmp, "home/leads.json")

    /** A new Home, as after the app was closed and opened again (the lead store reads its file afresh). */
    private fun vm(meta: MetadataProvider): HomeViewModel {
        val vm = HomeViewModel(meta, LibraryRepository(db.library()), PlaybackRepository(db.playback()), null, null, cache, 50,
            today = { today }, leadStore = DailyLeadStore(leadFile))
        collectors += CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        vms += vm
        return vm
    }

    private fun feeds(vm: HomeViewModel): HomeFeeds = vm.state.value.feeds

    private fun waitUntil(what: String, timeoutMs: Long = 8_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (cond()) return
            if (System.currentTimeMillis() > end) fail("Timed out waiting for: $what")
            Thread.sleep(5)
        }
    }

    // ---------- the owner's report: the same film led every day ----------

    @Test fun yesterdaysLeadDoesNotLeadAgainToday() {
        val a = t("ttA")
        val movies = listOf(a) + list("m", 12)
        cache.write(HomeFeeds(loading = false, featured = listOf(a) + list("m", 6), trendingMovies = movies), today.minusDays(1).toEpochDay())
        val meta = Meta(movies, list("s", 4, TitleType.Series))
        val vm = vm(meta)
        waitUntil("saved banner") { feeds(vm).featured.isNotEmpty() }
        assertNotEquals("the saved copy is drawn with a new lead", "ttA", feeds(vm).featured.first().id)
        waitUntil("fresh rows") { !feeds(vm).loading && feeds(vm).trendingSeries.isNotEmpty() }
        assertNotEquals("fresh rows (which hold A) don't bring A back to the lead", "ttA", feeds(vm).featured.first().id)
    }

    /** Waits for a load to finish and be saved (the copy and the lead) for [today]. */
    private fun loaded(vm: HomeViewModel): String {
        waitUntil("loaded") { !feeds(vm).loading && feeds(vm).featured.isNotEmpty() && feeds(vm).trendingSeries.isNotEmpty() }
        val lead = feeds(vm).featured.first().id
        waitUntil("saved") { cache.read()?.day == today.toEpochDay() && DailyLead.of(DailyLeadStore(leadFile).read(), today.toEpochDay()) == lead }
        return lead
    }

    private val popularM = list("m", 30)
    private val popularS = list("s", 15, TitleType.Series)

    @Test fun theSameDayKeepsItsLeadAcrossReloads() {
        val meta = Meta(popularM, popularS)
        val first = loaded(vm(meta))
        repeat(3) { i ->
            val vm = vm(meta)
            waitUntil("saved banner") { feeds(vm).featured.isNotEmpty() }
            assertEquals("reload $i: the saved copy keeps the day's lead", first, feeds(vm).featured.first().id)
            assertEquals("reload $i: fresh rows keep it too", first, loaded(vm))
            vm.refresh()
            waitUntil("refreshed") { !feeds(vm).loading }
            assertEquals("a refresh keeps it", first, feeds(vm).featured.first().id)
        }
        // Even without the saved copy (cleared by the system), the day's lead returns if it's among the fresh titles.
        File(tmp, "home/feeds.json").delete()
        assertEquals(first, loaded(vm(meta)))
    }

    @Test fun twentyDaysWithTheSameListRepeatNoLeadWithinFourteenDays() {
        val meta = Meta(popularM, popularS)
        val leads = ArrayList<String>()
        repeat(20) {
            val vm = vm(meta)
            waitUntil("banner") { feeds(vm).featured.isNotEmpty() }
            val drawn = feeds(vm).featured.first().id
            val lead = loaded(vm)
            assertEquals("day $it: the lead drawn first is the day's lead (no swap)", if (leads.isEmpty()) lead else drawn, lead)
            leads += lead
            today = today.plusDays(1)
        }
        leads.forEachIndexed { i, id ->
            val window = leads.subList(maxOf(0, i - DailyLead.REMEMBER + 1), i)
            assertFalse("day $i ($id) led again within ${DailyLead.REMEMBER} days: $leads", id in window)
        }
    }

    @Test fun leftOpenPastMidnightTurnsTheLeadAndTheDateTogether() {
        val meta = Meta(popularM, popularS)
        val vm = vm(meta)
        val old = loaded(vm)
        val oldDay = today
        today = today.plusDays(1)
        vm.onResume()
        waitUntil("new day") {
            val f = feeds(vm)
            val lead = f.featured.first().id
            // Never the new date over the old film, or the old date over a new one.
            assertTrue("date and film agree: ${f.day} $lead", (f.day == oldDay && lead == old) || (f.day == today && lead != old))
            f.day == today
        }
        val turned = feeds(vm).featured.first().id
        assertEquals("the quiet reload that follows keeps the new lead", turned, loaded(vm))
        // Back in front again the same day: nothing changes.
        vm.onResume()
        Thread.sleep(100)
        assertEquals(turned, loaded(vm))
    }

    @Test fun offlineOnANewDayStillChangesTheLead() {
        val a = t("ttA")
        val banner = listOf(a) + list("m", 6)
        cache.write(HomeFeeds(loading = false, featured = banner, trendingMovies = list("r", 10)), today.minusDays(1).toEpochDay())
        val meta = Meta(popularM, popularS, online = false)
        val vm = vm(meta)
        waitUntil("offline load settled") { feeds(vm).featured.isNotEmpty() && !feeds(vm).loading }
        Thread.sleep(200); shadowOf(Looper.getMainLooper()).idle()
        val lead = feeds(vm).featured.first().id
        assertNotEquals("ttA", lead)
        assertTrue("from the saved banner's other titles", lead in banner.drop(1).map { it.id })
        assertNull(feeds(vm).error)
        assertEquals(today, feeds(vm).day)
        // Left open offline past midnight: the lead changes again, from what's on screen.
        today = today.plusDays(1)
        vm.onResume()
        waitUntil("turned offline") { feeds(vm).day == today }
        assertNotEquals(lead, feeds(vm).featured.first().id)
    }

    @Test fun aSavedCopyFromTheFutureDoesNotHoldTheLead() {
        // The clock (or time zone) went back: the saved copy and a lead are dated after today.
        val a = t("ttA")
        cache.write(HomeFeeds(loading = false, featured = listOf(a) + list("m", 6), trendingMovies = list("r", 10)), today.plusDays(2).toEpochDay())
        DailyLeadStore(leadFile).write(listOf(Lead(today.minusDays(1).toEpochDay(), "ttm1"), Lead(today.plusDays(2).toEpochDay(), "ttA")))
        val vm = vm(Meta(popularM, popularS, online = false))
        waitUntil("drawn") { feeds(vm).featured.isNotEmpty() && !feeds(vm).loading }
        val lead = feeds(vm).featured.first().id
        assertNotEquals("made for another day: a new lead", "ttA", lead)
        assertNotEquals("yesterday's lead is still skipped", "ttm1", lead)
        assertEquals(today, feeds(vm).day)
        waitUntil("future leads forgotten") { DailyLeadStore(leadFile).read().none { it.day > today.toEpochDay() } }
        // And going back past midnight the other way (today is earlier than the page's day) turns the page too.
        today = today.minusDays(1)
        vm.onResume()
        waitUntil("turned back") { feeds(vm).day == today }
    }

    // ---------- the choice itself ----------

    @Test fun chooseSkipsRecentFinishedTonightAndArtlessTitles() {
        val day = 100L
        val history = (1..5).map { Lead(day - it, "ttm$it") }
        val tier = list("m", 8)
        val noArt = t("ttbare", art = false)
        assertEquals("ttm6", DailyLead.choose(listOf(listOf(noArt) + tier), emptyList(), history, day, emptySet())?.id)
        assertEquals("ttm8", DailyLead.choose(listOf(tier), emptyList(), history, day, setOf("ttm6", "ttm7"))?.id)
        assertEquals("a later tier when the first is all recent", "ttx1",
            DailyLead.choose(listOf(tier.take(5), list("x", 2)), emptyList(), history, day, emptySet())?.id)
        // Days more than REMEMBER ago don't count.
        val old = listOf(Lead(day - DailyLead.REMEMBER - 1, "ttm1"))
        assertEquals("ttm1", DailyLead.choose(listOf(tier), emptyList(), old, day, emptySet())?.id)
    }

    @Test fun everythingRecentFallsBackOnTheLeastRecentNeverNothing() {
        val day = 50L
        val tier = list("m", 3)
        val history = listOf(Lead(day - 3, "ttm2"), Lead(day - 2, "ttm3"), Lead(day - 1, "ttm1"))
        assertEquals("ttm2", DailyLead.choose(listOf(tier), tier, history, day, emptySet())?.id)
        assertEquals("ttm3", DailyLead.choose(listOf(tier), tier, history, day, setOf("ttm2"))?.id)
        assertNull("nothing with wide art: no lead (the banner stays as it is)",
            DailyLead.choose(listOf(listOf(t("ttbare", art = false))), emptyList(), history, day, emptySet()))
        // Recording keeps one lead a day, drops days after it, and stays small.
        var h = emptyList<Lead>()
        (1..40).forEach { h = DailyLead.record(h, it.toLong(), "tt$it") }
        assertTrue(h.size <= DailyLead.REMEMBER + 6)
        h = DailyLead.record(h, 40, "ttagain")
        assertEquals("ttagain", DailyLead.of(h, 40))
        assertEquals(1, h.count { it.day == 40L })
        h = DailyLead.record(h, 30, "ttback")
        assertTrue(h.none { it.day > 30 })
        assertNotNull(DailyLead.of(h, 30))
    }
}
