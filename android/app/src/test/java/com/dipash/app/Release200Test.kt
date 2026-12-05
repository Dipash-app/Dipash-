package com.dipash.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.metadata.CreditScenes
import com.dipash.app.core.data.metadata.TitleFacts
import com.dipash.app.core.data.moments.Moment
import com.dipash.app.core.data.moments.MomentsRepository
import com.dipash.app.core.data.passport.PassportMath
import com.dipash.app.core.data.passport.PassportRepository
import com.dipash.app.core.data.passport.Watched
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.data.sources.Chapter
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.SafeStory
import com.dipash.app.core.model.Episode
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.player.CreditsCue
import com.dipash.app.core.player.Playable
import com.dipash.app.core.player.PlayerActivity
import com.dipash.app.feature.library.LibraryContent
import com.dipash.app.feature.library.LibraryState
import com.dipash.app.feature.library.Shelf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper

/** 2.0 "Companion": moments, after-credits scenes, who's in this, Safe Story Mode, passport. */
@RunWith(AndroidJUnit4::class)
class Release200Test {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    // ---------- Moments ----------

    @Test fun momentsAreSavedEditedDeletedAndKept() = runBlocking {
        val dir = tmp.newFolder("moments")
        val repo = MomentsRepository(dir)
        val a = repo.add(Moment(key = "tt0816692", title = "Interstellar", uri = "https://x/a.mkv", origin = "Torrentio", positionMs = 3_600_000))
        val b = repo.add(Moment(key = "tt0903747:1:2", title = "Breaking Bad · S1 E2 · Cat's in the Bag", uri = "https://x/b.mkv", origin = "Torrentio", positionMs = 600_000, createdAt = a.createdAt + 1))
        // The same place again keeps one moment.
        assertEquals(a.id, repo.add(a.copy(id = "other", positionMs = 3_601_000)).id)
        repo.setNote(a.id, "  Docking scene  ")
        val again = MomentsRepository(dir).load()
        assertEquals(listOf(b.id, a.id), again.map { it.id })
        assertEquals("Docking scene", again.first { it.id == a.id }.note)
        repo.picture(b.id).writeText("jpg")
        repo.delete(b.id)
        assertEquals(listOf(a.id), MomentsRepository(dir).load().map { it.id })
        assertFalse("its picture goes too", repo.picture(b.id).exists())
    }

    @Test fun momentKnowsItsTitleAndEpisode() {
        val m = Moment(key = "tt0903747:1:2", title = "Breaking Bad · S1 E2 · Cat's in the Bag", uri = "", origin = "", positionMs = 1)
        assertEquals("tt0903747", m.imdbId)
        assertEquals(1 to 2, m.episode)
        assertEquals("Breaking Bad", m.displayName)
        assertEquals("S1 E2 · Cat's in the Bag", m.episodeLine)
        assertNull(Moment(key = "file:///x.mp4", title = "x", uri = "", origin = "", positionMs = 1).imdbId)
    }

    @Test fun momentsShelfShowsCardsAndPlays() {
        var played: Moment? = null
        val m = Moment(key = "tt0816692", title = "Interstellar", uri = "u", origin = "o", positionMs = 3_725_000, note = "Docking scene")
        compose.setContent {
            DipashTheme { LibraryContent(LibraryState(shelf = Shelf.Moments), PaddingValues(), {}, {}, {}, {}, moments = listOf(m), onMoment = { played = it }, onPassport = {}) }
        }
        compose.onAllNodesWithTag("moment").assertCountEquals(1)
        compose.onNodeWithText("“Docking scene”").assertIsDisplayed()
        compose.onNodeWithText("1:02:05").assertIsDisplayed()
        compose.onNodeWithText("Your cinema passport").assertIsDisplayed()
        compose.onNodeWithText("Interstellar").performClick()
        assertEquals(m, played)
    }

    @Test fun emptyMomentsShelfExplainsHow() {
        compose.setContent { DipashTheme { LibraryContent(LibraryState(shelf = Shelf.Moments), PaddingValues(), {}, {}, {}, {}) } }
        compose.onNodeWithText("No moments yet").assertIsDisplayed()
    }

    // ---------- After-credits scenes ----------

    @Test fun creditScenesComeOnlyFromTmdbKeywords() {
        assertNull(CreditScenes.fromKeywordIds(listOf(1, 2, 3)))
        assertEquals(CreditScenes(during = false, after = true), CreditScenes.fromKeywordIds(listOf(CreditScenes.AFTER_ID)))
        val both = CreditScenes.fromKeywordIds(listOf(CreditScenes.DURING_ID, CreditScenes.AFTER_ID))!!
        assertEquals("Scenes during and after the credits", both.line)
        assertEquals(both, CreditScenes.decode(both.encode()))
        assertNull(CreditScenes.decode(null))
        assertNull(CreditScenes.decode(""))
    }

    @Test fun creditsCardTimesWithAChapterOrNearTheEnd() {
        val hour2 = 2 * 3_600_000L
        // No chapters: 6 % before the end (7.2 min of a 2 h film).
        assertEquals(hour2 - 432_000, CreditsCue.start(hour2, emptyList()))
        // Short and long films stay within 3 and 9 minutes.
        assertEquals(1_200_000L - 180_000, CreditsCue.start(1_200_000, emptyList()))
        assertEquals(4 * 3_600_000L - 540_000, CreditsCue.start(4 * 3_600_000L, emptyList()))
        // A "credits" chapter in the second half wins.
        val chapters = listOf(Chapter(0, "Opening credits"), Chapter(3_000_000, "Act 2"), Chapter(6_900_000, "End Credits"))
        assertEquals(6_900_000L, CreditsCue.start(hour2, chapters))
        assertFalse(CreditsCue.due(6_800_000, hour2, chapters))
        assertTrue(CreditsCue.due(6_900_000, hour2, chapters))
        assertFalse("not in the very last seconds", CreditsCue.due(hour2 - 5_000, hour2, chapters))
        assertNull(CreditsCue.start(0, emptyList()))
    }

    // ---------- Safe Story Mode ----------

    private fun ep(s: Int, n: Int) = Episode("e$s$n", s, n, "Name $s.$n", "Story", null, null)

    @Test fun safeStoryHidesEverythingPastTheNextEpisode() {
        val eps = (1..2).flatMap { s -> (1..4).map { ep(s, it) } } + ep(0, 1)
        // Nothing watched: S1 E1 shows, the rest is hidden.
        val fresh = SafeStory.hidden(eps, emptySet())
        assertFalse(1 to 1 in fresh)
        assertTrue(1 to 2 in fresh)
        assertTrue(2 to 4 in fresh)
        // Watched up to S1 E3: S1 E4 (next) shows, season 2 is hidden.
        val watched = setOf(1 to 1, 1 to 2, 1 to 3)
        val h = SafeStory.hidden(eps, watched)
        assertFalse(1 to 4 in h)
        assertTrue(2 to 1 in h)
        assertTrue(watched.none { it in h })
    }

    // ---------- Passport ----------

    private fun entry(key: String, title: String, finished: Boolean = true) =
        PlaybackEntry(key, "u", title, "o", 1, 1, finished, 0)

    @Test fun passportCountsFinishedFilmsAndSeriesOnce() {
        val w = PassportMath.watched(listOf(
            entry("tt1000001", "Film A"),
            entry("tt1000002", "Film B", finished = false),
            entry("tt2000001:1:1", "Show · S1 E1 · Pilot"),
            entry("tt2000001:1:2", "Show · S1 E2 · Two"),
            entry("file:///x.mp4", "Home video"),
        ))
        assertEquals(listOf("tt1000001", "tt2000001"), w.map { it.imdbId })
        assertEquals(TitleType.Series, w[1].type)
        assertEquals("Show", w[1].name)
    }

    @Test fun passportSummarisesCountriesLanguagesDecadesAndStamps() {
        val w = listOf(Watched("tt1", TitleType.Movie, "A"), Watched("tt2", TitleType.Movie, "B"), Watched("tt3", TitleType.Series, "C"), Watched("tt4", TitleType.Movie, "D"))
        val facts = mapOf(
            "tt1" to TitleFacts(listOf("US"), "en", 1994),
            "tt2" to TitleFacts(listOf("IN"), "hi", 2001),
            "tt3" to TitleFacts(listOf("KR", "US"), "ko", 2019),
        )
        val s = PassportMath.summarize(w, facts)
        assertEquals(3, s.films); assertEquals(1, s.series)
        assertEquals("US" to 2, s.countries.first())
        assertEquals(3, s.countries.size)
        assertEquals(3, s.languages.size)
        assertEquals(listOf(1990 to 1, 2000 to 1, 2010 to 1), s.decades)
        assertEquals(1, s.unknown)
        assertTrue(s.stamps.first { it.id == "first" }.earned)
        assertTrue(s.stamps.first { it.id == "countries3" }.earned)
        assertTrue(s.stamps.first { it.id == "languages3" }.earned)
        assertFalse(s.stamps.first { it.id == "classic" }.earned)
        assertEquals("India", PassportMath.countryName("IN"))
        assertEquals("Hindi", PassportMath.languageName("hi"))
        assertEquals("🇮🇳", PassportMath.flag("IN"))
    }

    @Test fun passportLooksEachTitleUpOnce() = runBlocking {
        var calls = 0
        val repo = PassportRepository(tmp.newFolder("passport")) { _, id -> calls++; if (id == "tt9") null else TitleFacts(listOf("FR"), "fr", 1960) }
        val w = listOf(Watched("tt1", TitleType.Movie, "A"), Watched("tt9", TitleType.Movie, "Unknown"))
        assertEquals(setOf("tt1"), repo.fill(w).keys)
        assertEquals(2, calls)
        repo.fill(w)
        assertEquals("only the unknown one is asked again", 3, calls)
        assertEquals(1960, repo.cached()["tt1"]?.year)
    }

    // ---------- Player ----------

    @Test fun playerNoLongerShowsTheFileInTheMiddleAndHasMomentAndCastButtons() {
        val app = ApplicationProvider.getApplicationContext<DipashApp>()
        val p = Playable("file:///nonexistent.mp4", "Interstellar", "tt0816692", "Torrentio", note = "720p · BluRay · 1.5 GB · TorBox")
        ActivityScenario.launch<PlayerActivity>(PlayerActivity.intent(app, p)).use { sc ->
            repeat(10) { ShadowLooper.idleMainLooper(); Thread.sleep(30) }
            sc.onActivity { a ->
                val f = PlayerActivity::class.java.getDeclaredField("indicator").apply { isAccessible = true }
                val indicator = f.get(a) as android.widget.TextView
                assertFalse("no file line in the middle", indicator.visibility == android.view.View.VISIBLE && indicator.text.contains("BluRay"))
                val descriptions = mutableListOf<CharSequence>()
                fun walk(v: android.view.View) { v.contentDescription?.let { descriptions += it }; if (v is android.view.ViewGroup) (0 until v.childCount).forEach { walk(v.getChildAt(it)) } }
                walk(a.window.decorView)
                assertTrue(descriptions.any { it == "Save this moment" })
                assertTrue(descriptions.any { it == "Who's in this" })
            }
        }
    }
}
