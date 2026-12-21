package com.dipash.app.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Cinema Journal design: four sections. Watch (your own sources and history) lives inside Collection. */
internal val JournalTabs = listOf(Tab.Home, Tab.Discover, Tab.Library, Tab.Settings)

internal val Tab.journalLabel: String get() = when (this) {
    Tab.Home -> "Journal"
    Tab.Library -> "Collection"
    else -> label
}

/** The tab a route belongs to in the Journal design (Watch is part of Collection). */
internal fun journalSelected(tab: Tab, route: String?) =
    route == tab.route || (tab == Tab.Library && route == Tab.Watch.route)

/**
 * The Journal's section bar: words, not icons, in spaced small capitals; the section you are in is in paper white with
 * a thin brass rule above it. Same height and tap areas as the usual bar.
 */
@Composable
internal fun JournalBar(route: String?, onTab: (Tab) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(c.background).testTag("journalBar")) {
        HorizontalDivider(color = c.outline.copy(alpha = 0.5f), thickness = 0.5.dp)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(58.dp), verticalAlignment = Alignment.CenterVertically) {
            JournalTabs.forEach { tab ->
                val selected = journalSelected(tab, route)
                val tint by animateColorAsState(if (selected) c.onBackground else c.onSurfaceVariant.copy(alpha = 0.75f), tween(180), label = "journalTab")
                val rule by animateDpAsState(if (selected) 22.dp else 0.dp, tween(220), label = "journalRule")
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(role = Role.Tab) { if (route != tab.route) onTab(tab) }
                        .semantics { this.selected = selected }
                        .testTag("journalTab:" + tab.journalLabel),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.width(rule).height(1.5.dp).background(c.primary))
                    Text(
                        tab.journalLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 1.6.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold),
                        color = tint, modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

/** Journal design: the four parts of Collection (owner: "Library, Watching, Passport and Sources"). */
enum class CollectionTab(val label: String) { Library("Library"), Watching("Watching"), Passport("Passport"), Sources("Sources") }

/** Journal design: Collection's four parts as small-capital words, a short brass line under the one shown; one line on a phone. */
@Composable
internal fun JournalCollectionTabs(current: CollectionTab, onPick: (CollectionTab) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 12.dp, top = 14.dp).testTag("journalCollection"),
        horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        CollectionTab.entries.forEach { tab ->
            val on = tab == current
            // The brass line grows under the tab coming in and shrinks under the one going, so it follows a swipe.
            val line by animateDpAsState(if (on) 18.dp else 0.dp, tween(220), label = "collectionLine")
            Column(
                Modifier.clickable(role = Role.Tab) { if (!on) onPick(tab) }.semantics { selected = on }
                    .padding(vertical = 6.dp).testTag("collectionTab:${tab.name}"),
            ) {
                Text(
                    tab.label.uppercase(), style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp), maxLines = 1, softWrap = false,
                    color = if (on) c.onBackground else c.onSurfaceVariant.copy(alpha = 0.7f),
                )
                Box(Modifier.padding(top = 6.dp).width(line).height(1.5.dp).background(c.primary))
            }
        }
    }
}

/**
 * Journal design, phones: the sideways order a swipe walks through. The four sections, with Collection's four tabs
 * standing in for Collection, so a swipe past Collection's first or last tab carries on to Discover or Settings.
 */
internal enum class JournalStop(val tab: Tab, val collection: CollectionTab?) {
    Journal(Tab.Home, null),
    Discover(Tab.Discover, null),
    Library(Tab.Library, CollectionTab.Library),
    Watching(Tab.Watch, CollectionTab.Watching),
    Passport(Tab.Watch, CollectionTab.Passport),
    Sources(Tab.Watch, CollectionTab.Sources),
    Settings(Tab.Settings, null);

    /** The stop a swipe lands on: [forward] is a swipe to the left (the next page comes in from the right). */
    fun step(forward: Boolean): JournalStop? = entries.getOrNull(ordinal + if (forward) 1 else -1)
}

/** Where a route is in the swipe order, or null on a page that isn't a section (a title, a person, a setting's page). */
internal fun journalStop(route: String?, collectionTab: CollectionTab): JournalStop? = when (route) {
    Tab.Home.route -> JournalStop.Journal
    Tab.Discover.route -> JournalStop.Discover
    Tab.Library.route -> JournalStop.Library
    Tab.Watch.route -> when (collectionTab) {
        CollectionTab.Passport -> JournalStop.Passport
        CollectionTab.Sources -> JournalStop.Sources
        else -> JournalStop.Watching
    }
    Tab.Settings.route -> JournalStop.Settings
    else -> null
}

/** Distance a swipe must travel to change the page, unless it is flung. */
internal val JOURNAL_SWIPE_DISTANCE = 72.dp

/** Speed (per second) that changes the page however short the swipe. */
internal val JOURNAL_SWIPE_FLING = 700.dp

/** Strips at the left and right edges left to Android's back gesture, at least this wide. */
internal val JOURNAL_SWIPE_EDGE = 24.dp

/**
 * Journal design, phones (owner: "cant go swiping from journal to discover to collection and settings"): a sideways
 * swipe on a section page moves to the neighbouring section, and on Collection to the neighbouring tab.
 *
 * It never fights the page:
 * - Whatever scrolls sideways inside the page (poster rows, the carousel, chips, a search field, a slider) has the
 *   gesture first. Changes are read only after the page has seen them (the Final pass); once anything in the page
 *   consumes a move, or a scroller below reports a scroll of the finger, the whole gesture is left alone until the
 *   finger lifts. So a row that reaches its end stays a row: changing the page takes a new swipe that starts off the row.
 * - Swipes that start in the edge strips (the system's gesture insets, at least [JOURNAL_SWIPE_EDGE]) are Back's.
 * - Only a clearly sideways drag is claimed (past the touch slop, at least twice as wide as tall); a mostly up-and-down
 *   drag is the page's from the start. Once claimed, the moves are taken before the page sees them, so the list can't
 *   start scrolling half way through.
 * - The page changes only after [JOURNAL_SWIPE_DISTANCE] or a fling.
 * Classic look, TVs and tablets (the side rail): nothing is added.
 */
@Composable
internal fun Modifier.journalSwipe(rail: Boolean, stop: () -> JournalStop?, onGo: (JournalStop, Boolean) -> Unit): Modifier {
    val journal = com.dipash.app.core.design.LocalJournal.current
    val tv = com.dipash.app.core.design.components.LocalTv.current
    if (!journal || tv || rail) return this
    val density = androidx.compose.ui.platform.LocalDensity.current
    val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
    val gestures = WindowInsets.systemGestures
    val minEdge = with(density) { JOURNAL_SWIPE_EDGE.toPx() }
    val edgeLeft = maxOf(minEdge, gestures.getLeft(density, dir).toFloat())
    val edgeRight = maxOf(minEdge, gestures.getRight(density, dir).toFloat())
    val currentStop by androidx.compose.runtime.rememberUpdatedState(stop)
    val go by androidx.compose.runtime.rememberUpdatedState(onGo)
    val edges by androidx.compose.runtime.rememberUpdatedState(edgeLeft to edgeRight)
    val rtl = dir == androidx.compose.ui.unit.LayoutDirection.Rtl
    // A scroller inside the page moved by the finger during this gesture (a backup to the consumed check).
    val childScrolled = androidx.compose.runtime.remember { booleanArrayOf(false) }
    val connection = androidx.compose.runtime.remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) childScrolled[0] = true
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    return this
        .nestedScroll(connection)
        .pointerInput(Unit) {
            val distance = JOURNAL_SWIPE_DISTANCE.toPx()
            val fling = JOURNAL_SWIPE_FLING.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                childScrolled[0] = false
                val (left, right) = edges
                if (down.position.x < left || down.position.x > size.width - right || currentStop() == null) return@awaitEachGesture
                val slop = viewConfiguration.touchSlop
                val velocity = androidx.compose.ui.input.pointer.util.VelocityTracker()
                var dx = 0f
                var dy = 0f
                var claimed = false
                while (true) {
                    val event = awaitPointerEvent(if (claimed) PointerEventPass.Initial else PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    // A second finger (a pinch) or the finger gone some other way: not a swipe.
                    if (change == null || event.changes.count { it.pressed } > 1) break
                    if (!change.pressed) {
                        if (claimed) {
                            velocity.addPointerInputChange(change)
                            val vx = velocity.calculateVelocity().x
                            val far = kotlin.math.abs(dx) >= distance
                            val flung = kotlin.math.abs(vx) >= fling && kotlin.math.sign(vx) == kotlin.math.sign(dx)
                            if (far || flung) {
                                // Towards the left = forward (in a right-to-left layout, the other way).
                                val forward = (dx < 0) != rtl
                                currentStop()?.step(forward)?.let { go(it, forward) }
                            }
                        }
                        break
                    }
                    if (!claimed) {
                        if (change.isConsumed || childScrolled[0]) break
                        val delta = change.positionChange()
                        dx += delta.x
                        dy += delta.y
                        if (kotlin.math.abs(dy) > slop && kotlin.math.abs(dy) * 2 > kotlin.math.abs(dx)) break
                        if (kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 2) {
                            claimed = true
                            velocity.addPointerInputChange(change)
                            change.consume()
                        }
                    } else {
                        dx += change.positionChangeIgnoreConsumed().x
                        velocity.addPointerInputChange(change)
                        change.consume()
                    }
                }
            }
        }
}
