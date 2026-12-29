package com.dipash.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.AppPalette
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.Look
import com.dipash.app.core.design.LookMode
import com.dipash.app.core.design.ThemeDice
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.design.components.ThemeDiceControl
import com.dipash.app.core.design.components.rememberThemeDice
import com.dipash.app.core.design.journalPaletteFor
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HomeContent
import com.dipash.app.feature.home.HomeFeeds
import com.dipash.app.feature.home.HomeUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Owner: "the theme dice like Audioyam can be there on home screen". The dice on both phone Homes: a tap rolls and
 * names the look (with Undo), Undo and a long-press bring back the look, accent and Journal palette, the message floats
 * over the page above the bar, the masthead never crowds the date, and rolling keeps the page where it was. Not on TV.
 */
@RunWith(AndroidJUnit4::class)
class HomeThemeDiceTest {
    @get:Rule val compose = createComposeRule()

    @Before fun clean() { ThemeDice.forget() }

    private fun films(from: Int, n: Int) = (0 until n).map { Title("tt${8000 + from + it}", TitleType.Movie, "Film ${from + it}", year = "${1960 + it}") }

    private val state = HomeUiState(
        feeds = HomeFeeds(
            loading = false, featured = films(0, 3), trendingMovies = films(10, 10), trendingSeries = films(30, 10).map { it.copy(type = TitleType.Series) },
            topRated = films(50, 10), newReleases = films(70, 10), day = LocalDate.of(2026, 9, 30),
        ),
        watchlist = films(90, 6),
    )

    private var background = Color.Unspecified
    private lateinit var dice: ThemeDiceControl
    private val bar = 80.dp

    /** Home as the app shows it, saving each roll and Undo the way SettingsRepository.chooseLook / restoreLook do. */
    private fun home(start: AppSettings, tv: Boolean = false, fontScale: Float = 1f, withDice: Boolean = true): () -> AppSettings {
        var settings by mutableStateOf(start)
        compose.setContent {
            DipashTheme(settings.themeMode, settings.accent, tv = tv, journal = settings.journal, journalPalette = settings.journalPalette, look = settings.look) {
                background = MaterialTheme.colorScheme.background
                val d = LocalDensity.current
                CompositionLocalProvider(LocalTv provides tv, LocalDensity provides Density(d.density, fontScale)) {
                    dice = rememberThemeDice(
                        settings, systemDark = false,
                        onLook = { l, a -> settings = settings.copy(look = l, accent = a ?: settings.accent, themeMode = l.legacy(), journalPalette = if (settings.journal) JournalPalette.Yours else settings.journalPalette) },
                        onRestoreLook = { l, a, j -> settings = settings.copy(look = l, accent = a, themeMode = l.legacy(), journalPalette = j ?: settings.journalPalette) },
                    )
                    if (tv) com.dipash.app.feature.tv.TvHome(state, {}, {}, {})
                    else HomeContent(state, PaddingValues(bottom = bar), {}, {}, {}, onOrganise = {}, dice = if (withDice) dice else null)
                }
            }
        }
        settle()
        return { settings }
    }

    private fun settle() = repeat(8) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
    private fun bounds(tag: String): Rect = compose.onAllNodesWithTag(tag, useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot
    private val inkBackground = journalPaletteFor(JournalPalette.Ink)!!.background
    private val dark = AppSettings(look = Look(LookMode.Dark, AppPalette.Obsidian), accent = Accent.Rose)

    @Test @Config(qualifiers = "w411dp-h900dp-xhdpi") fun journalHomeRollsNamesItAndUndoBringsBackTheJournal() {
        val now = home(dark.copy(journal = true, journalPalette = JournalPalette.Ink))
        assertEquals(inkBackground, background)
        compose.onNodeWithTag("homeThemeDice").performClick(); settle()
        // The Journal switches to "Your theme", so the roll shows.
        assertEquals(JournalPalette.Yours, now().journalPalette)
        assertNotEquals(inkBackground, background)
        assertEquals(now().look.palette(false).background, background)
        val name = dice.message.orEmpty()
        assertTrue("names the palette: $name", AppPalette.entries.any { name.startsWith(it.label) })
        compose.onNodeWithText(name).assertExists()

        compose.onNodeWithTag("themeDiceUndo").performClick(); settle()
        assertEquals(dark.look, now().look); assertEquals(Accent.Rose, now().accent); assertEquals(JournalPalette.Ink, now().journalPalette)
        assertEquals(inkBackground, background)

        // Long-press goes back too, with the Journal's exact palette.
        compose.onNodeWithTag("homeThemeDice").performClick(); settle()
        assertEquals(JournalPalette.Yours, now().journalPalette)
        compose.onNodeWithTag("homeThemeDice").performTouchInput { longClick() }; settle()
        assertEquals(dark.look, now().look); assertEquals(Accent.Rose, now().accent); assertEquals(JournalPalette.Ink, now().journalPalette)
        compose.onNodeWithTag("themeDiceUndo").assertDoesNotExist()
        // The message goes by itself after about 6 s.
        repeat(65) { compose.mainClock.advanceTimeBy(100) }; compose.waitForIdle()
        compose.onNodeWithTag("themeDiceMessage").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w411dp-h900dp-xhdpi") fun classicHomeRollsAndTheMessageFloatsAboveTheBar() {
        val now = home(dark)
        val heroBefore = bounds("heroWatch")
        compose.onNodeWithTag("homeThemeDice").performClick(); settle()
        assertNotEquals(dark.look to dark.accent, now().look to now().accent)
        assertEquals(now().look.palette(false).background, background)
        val msg = bounds("themeDiceMessage")
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        with(Density(compose.onRoot().fetchSemanticsNode().layoutInfo.density.density)) {
            assertTrue("above the bar: $msg in $root", msg.bottom <= root.bottom - bar.toPx())
        }
        // Over the page, not in it: nothing moved.
        assertEquals(heroBefore, bounds("heroWatch"))
        compose.onNodeWithTag("homeThemeDice").performTouchInput { longClick() }; settle()
        assertEquals(dark.look, now().look); assertEquals(Accent.Rose, now().accent)
    }

    @Test @Config(qualifiers = "w411dp-h900dp-xhdpi") fun theButtonIsA48dpTargetWithSpokenLabels() {
        home(dark.copy(journal = true))
        val node = compose.onNodeWithTag("homeThemeDice").fetchSemanticsNode()
        assertEquals("Roll a random theme", node.config[SemanticsActions.OnClick].label)
        assertEquals("Back to the previous theme", node.config[SemanticsActions.OnLongClick].label)
        assertEquals(listOf("Theme dice"), node.config[SemanticsProperties.ContentDescription])
        val b = node.boundsInRoot
        with(Density(node.layoutInfo.density.density)) { assertTrue(b.width >= 48.dp.toPx() - 1 && b.height >= 48.dp.toPx() - 1) }
    }

    @Test @Config(qualifiers = "w960dp-h540dp-mdpi") fun notOnTheTvHome() {
        home(dark, tv = true)
        compose.onNodeWithTag("homeThemeDice").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w960dp-h540dp-mdpi") fun notOnTheTvJournalHome() {
        home(dark.copy(journal = true), tv = true)
        compose.onNodeWithTag("homeThemeDice").assertDoesNotExist()
    }

    /** The phone Home drawn on a TV (it never is) leaves it out as well, even when handed the dice. */
    @Test @Config(qualifiers = "w960dp-h540dp-mdpi") fun phoneHomeOnATvLeavesItOut() {
        compose.setContent { CompositionLocalProvider(LocalTv provides true) { DipashTheme(tv = true) { HomeContent(state, PaddingValues(), {}, {}, {}, dice = rememberThemeDice(AppSettings(), false, { _, _ -> }, { _, _, _ -> })) } } }
        settle()
        compose.onNodeWithTag("homeThemeDice").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w360dp-h740dp-xxhdpi") fun noOverlapOnASmallPhoneWithLargeTextAndALongDate() {
        home(dark.copy(journal = true), fontScale = 1.3f)
        val name = bounds("mastheadName"); val date = bounds("mastheadDate"); val die = bounds("homeThemeDice")
        assertFalse("name $name / date $date", name.overlaps(date))
        assertFalse("date $date / dice $die", date.overlaps(die))
        assertFalse("name $name / dice $die", name.overlaps(die))
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("dice on screen: $die", die.right <= root.right + 0.5f)
    }

    @Test @Config(qualifiers = "w360dp-h740dp-xxhdpi") fun classicDiceStaysOnScreenOnASmallPhoneWithLargeText() {
        home(dark, fontScale = 1.3f)
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val d = bounds("homeThemeDice")
        assertTrue("$d in $root", d.right <= root.right + 0.5f && d.top >= 0f)
        // The DIPASH wordmark is at the other side of the line.
        val mark = compose.onNodeWithText("DIPASH").fetchSemanticsNode().boundsInRoot
        assertFalse("$mark / $d", mark.overlaps(d))
    }

    @Test @Config(qualifiers = "w411dp-h900dp-xhdpi") fun rollingKeepsTheJournalScrollPosition() = keepsScroll(journal = true)
    @Test @Config(qualifiers = "w411dp-h900dp-xhdpi") fun rollingKeepsTheClassicScrollPosition() = keepsScroll(journal = false)

    /** A roll and its Undo change only colours: the page stays where it was scrolled to and shows the same daily film. */
    private fun keepsScroll(journal: Boolean) {
        home(dark.copy(journal = journal, journalPalette = JournalPalette.Paper))
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag("organiseHomeRows"))
        settle()
        val before = bounds("organiseHomeRows")
        dice.roll(); settle()
        compose.onNodeWithTag("themeDiceMessage").assertExists()
        assertEquals(before, bounds("organiseHomeRows"))
        dice.back(); settle()
        assertEquals(before, bounds("organiseHomeRows"))
        // Back at the top, the same lead as before the rolls.
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(if (journal) "journalFeature" else "heroWatch"))
        compose.onAllNodesWithText(state.feeds.featured.first().name).onFirst().assertExists()
    }
}
