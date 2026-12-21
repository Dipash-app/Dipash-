package com.dipash.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.navigation.CollectionSlide
import com.dipash.app.navigation.CollectionTab
import com.dipash.app.navigation.JournalCollectionTabs
import com.dipash.app.navigation.JournalStop
import com.dipash.app.navigation.Tab
import com.dipash.app.navigation.journalStop
import com.dipash.app.navigation.journalSwipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Journal design, phones: swiping sideways between the sections and Collection's tabs, without fighting the page. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class JournalSwipeTest {
    @get:Rule val compose = createComposeRule()

    private var route by mutableStateOf(Tab.Home.route)
    private var tab by mutableStateOf(CollectionTab.Watching)
    private lateinit var row: LazyListState

    /** The app's sections as DipashNav moves between them: a poster row on top, a long list below. */
    private fun sections(journal: Boolean = true, rail: Boolean = false) = compose.setContent {
        DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = journal) {
            row = rememberLazyListState()
            Box(
                Modifier.fillMaxSize().testTag("page").journalSwipe(rail, stop = { journalStop(route, tab) }) { stop, _ ->
                    stop.collection?.takeIf { stop.tab == Tab.Watch }?.let { tab = it }
                    route = stop.tab.route
                },
            ) {
                Column(Modifier.fillMaxSize()) {
                    if (route == Tab.Library.route || route == Tab.Watch.route) {
                        JournalCollectionTabs(if (route == Tab.Library.route) CollectionTab.Library else tab) { picked ->
                            if (picked == CollectionTab.Library) route = Tab.Library.route else { tab = picked; route = Tab.Watch.route }
                        }
                    }
                    LazyRow(Modifier.testTag("row"), state = row) {
                        items(20) { i -> Box(Modifier.size(110.dp, 160.dp).padding(4.dp).background(Color.DarkGray).clickable {}) }
                    }
                    val list: @Composable (String) -> Unit = { name ->
                        LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                            items(60) { i -> Text("$name line $i", Modifier.fillMaxWidth().clickable {}.padding(16.dp)) }
                        }
                    }
                    if (route == Tab.Watch.route) CollectionSlide(journal, tab) { list(it.label) } else list(route)
                }
            }
        }
    }

    private fun swipeOnList(fromX: Float, toX: Float, ms: Long = 250, dy: Float = 0f) = compose.onNodeWithTag("page").performTouchInput {
        val y = height * 0.75f
        swipe(Offset(width * fromX, y), Offset(width * toX, y + dy), ms)
    }
    private fun left() = swipeOnList(0.8f, 0.2f)
    private fun right() = swipeOnList(0.2f, 0.8f)
    private fun at() = journalStop(route, tab)

    @Test fun theOrderWalksTheSectionsWithCollectionsTabsInPlaceOfCollection() {
        assertEquals(JournalStop.entries.toList(), generateSequence(JournalStop.Journal) { it.step(true) }.toList())
        assertEquals(JournalStop.Discover, journalStop("library", CollectionTab.Library)?.step(false))
        assertEquals(JournalStop.Settings, journalStop("watch", CollectionTab.Sources)?.step(true))
        assertNull(JournalStop.Journal.step(false))
        assertNull(JournalStop.Settings.step(true))
        assertNull(journalStop("details/movie/tt1", CollectionTab.Watching))
        assertNull(journalStop("person/12", CollectionTab.Watching))
    }

    @Test fun swipesWalkCollectionsTabsAndCarryOnPastItsEnds() {
        route = Tab.Library.route
        sections()
        left(); assertEquals(JournalStop.Watching, at())
        compose.onNodeWithText("Watching line 0").assertExists()
        left(); assertEquals(JournalStop.Passport, at())
        left(); assertEquals(JournalStop.Sources, at())
        compose.onNodeWithText("Sources line 0").assertExists()
        left(); assertEquals(JournalStop.Settings, at())
        right(); assertEquals(JournalStop.Sources, at())
        right(); right(); right(); assertEquals(JournalStop.Library, at())
        right(); assertEquals(JournalStop.Discover, at())
    }

    @Test fun swipesMoveBetweenTheSections() {
        sections()
        right(); assertEquals(JournalStop.Journal, at()) // nothing before the Journal
        left(); assertEquals(JournalStop.Discover, at())
        left(); assertEquals(JournalStop.Library, at())
        route = Tab.Settings.route
        compose.waitForIdle()
        left(); assertEquals(JournalStop.Settings, at()) // nothing after Settings
        route = Tab.Discover.route
        compose.waitForIdle()
        right(); assertEquals(JournalStop.Journal, at())
    }

    @Test fun aSwipeOnAPosterRowScrollsTheRowEvenAtItsEnd() {
        route = Tab.Discover.route
        sections()
        // At its start, the row can't go further back: the swipe is still the row's, not a way back to the Journal.
        compose.onNodeWithTag("row").performTouchInput { swipe(Offset(width * 0.2f, centerY), Offset(width * 0.8f, centerY), 250) }
        assertEquals(JournalStop.Discover, at())
        compose.onNodeWithTag("row").performTouchInput { swipe(Offset(width * 0.8f, centerY), Offset(width * 0.2f, centerY), 250) }
        assertTrue(row.firstVisibleItemIndex > 0 || row.firstVisibleItemScrollOffset > 0)
        assertEquals(JournalStop.Discover, at())
        // A new swipe off the row moves on.
        left(); assertEquals(JournalStop.Library, at())
    }

    @Test fun upAndDownStaysTheList() {
        route = Tab.Discover.route
        sections()
        compose.onNodeWithTag("page").performTouchInput { swipe(Offset(width * 0.5f, height * 0.9f), Offset(width * 0.62f, height * 0.4f), 300) }
        assertEquals(JournalStop.Discover, at())
        compose.onNodeWithText("discover line 0").assertDoesNotExist() // the list scrolled
    }

    @Test fun shortSlowDragsDontChangeButAFlingDoes() {
        route = Tab.Discover.route
        sections()
        compose.onNodeWithTag("page").performTouchInput { swipe(Offset(width * 0.6f, height * 0.75f), Offset(width * 0.6f - 40.dp.toPx(), height * 0.75f), 900) }
        assertEquals(JournalStop.Discover, at())
        compose.onNodeWithTag("page").performTouchInput { swipe(Offset(width * 0.6f, height * 0.75f), Offset(width * 0.6f - 50.dp.toPx(), height * 0.75f), 40) }
        assertEquals(JournalStop.Library, at())
    }

    @Test fun theEdgesAreLeftToBack() {
        route = Tab.Discover.route
        sections()
        compose.onNodeWithTag("page").performTouchInput { swipe(Offset(10.dp.toPx(), height * 0.75f), Offset(width * 0.8f, height * 0.75f), 250) }
        assertEquals(JournalStop.Discover, at())
        compose.onNodeWithTag("page").performTouchInput { swipe(Offset(width - 10.dp.toPx(), height * 0.75f), Offset(width * 0.2f, height * 0.75f), 250) }
        assertEquals(JournalStop.Discover, at())
    }

    @Test fun pagesOpenedFromASectionDontReact() {
        route = "details/movie/tt1"
        sections()
        left(); right()
        assertEquals("details/movie/tt1", route)
    }

    @Test fun classicLookAndTheSideRailAreUnchanged() {
        route = Tab.Discover.route
        var journal by mutableStateOf(false)
        var rail by mutableStateOf(false)
        compose.setContent {
            DipashTheme(ThemeMode.Obsidian, Accent.Signature, journal = journal) {
                Box(Modifier.fillMaxSize().testTag("page").journalSwipe(rail, stop = { journalStop(route, tab) }) { stop, _ -> route = stop.tab.route })
            }
        }
        left(); assertEquals(Tab.Discover.route, route)
        journal = true; rail = true
        compose.waitForIdle()
        left(); assertEquals(Tab.Discover.route, route)
        rail = false
        compose.waitForIdle()
        left(); assertEquals(Tab.Library.route, route)
    }

    @Test fun collectionTabsStayTappable() {
        route = Tab.Watch.route
        sections()
        compose.onNodeWithTag("collectionTab:Sources").performTouchInput { down(center); up() }
        assertEquals(JournalStop.Sources, at())
        compose.onNodeWithTag("collectionTab:Library").performTouchInput { down(center); up() }
        assertEquals(JournalStop.Library, at())
    }
}
