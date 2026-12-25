package com.dipash.app.feature.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import com.dipash.app.core.data.moments.Moment
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.capsules.MuseumUi
import com.dipash.app.feature.capsules.museumItems
import com.dipash.app.feature.library.LibraryState
import com.dipash.app.feature.library.MomentCard
import com.dipash.app.feature.library.Shelf
import kotlinx.coroutines.delay
import java.io.File

/**
 * The TV Library (stage 3), two panes. Left: the shelves; moving over one shows it (no OK needed), then Right goes
 * into it. Right: Films / Series to narrow it, downloads, and the posters; or your saved moments, or the museum.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvLibrary(
    state: LibraryState,
    onShelf: (Shelf) -> Unit,
    onFilter: (TitleType?) -> Unit,
    onOpen: (Title) -> Unit,
    onDiscover: () -> Unit,
    modifier: Modifier = Modifier,
    moments: List<Moment> = emptyList(),
    momentPicture: (String) -> File? = { null },
    onMoment: (Moment) -> Unit = {},
    onMomentNote: (String, String) -> Unit = { _, _ -> },
    onMomentDelete: (String) -> Unit = {},
    onPassport: (() -> Unit)? = null,
    onYearInFilm: (() -> Unit)? = null,
    onMomentCard: ((com.dipash.app.core.data.moments.Moment) -> Unit)? = null,
    /** The moment whose card is open (focus returns to it when it closes). */
    openCard: String? = null,
    museum: MuseumUi = MuseumUi(),
    onExhibit: (String, TitleType) -> Unit = { _, _ -> },
    onYear: (com.dipash.app.core.data.capsules.Museum.Gallery) -> Unit = {},
    /** Offline downloads above the posters (shown only when there are some). */
    downloads: @Composable (TitleType?) -> Unit = { com.dipash.app.feature.downloads.DownloadsSection(it, Modifier.fillMaxWidth(0.72f)) },
) {
    val c = MaterialTheme.colorScheme
    val shelfFocus = remember { Shelf.entries.associateWith { FocusRequester() } }
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    // Cinema Journal on TV: the panes' headings as kicker and serif line, shelves in small capitals, the passport
    // under its own rule. Off: the classic TV Library.
    val journal = com.dipash.app.core.design.LocalTvJournal.current
    Row(modifier.fillMaxSize().background(c.background).testTag("tvLibrary")) {
        // Left: the shelves. Coming back from the right lands on the shelf that is open.
        Column(
            Modifier.width(236.dp).fillMaxHeight().background(c.onBackground.copy(alpha = 0.04f))
                .padding(start = 28.dp, end = 18.dp, top = 32.dp)
                .focusProperties { enter = { shelfFocus.getValue(state.shelf) } }.focusGroup(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (journal) JPaneHeading("The collection", "Library", Modifier.padding(start = 14.dp, bottom = 14.dp))
            else Text("Library", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground,
                modifier = Modifier.padding(start = 14.dp, bottom = 14.dp))
            Shelf.entries.forEach { s ->
                val count = when (s) {
                    Shelf.Watchlist -> state.watchlist.size
                    Shelf.Favourites -> state.favourites.size
                    Shelf.Moments -> moments.size
                    Shelf.Museum -> null
                }
                TvPaneItem(s.label, count?.toString(), state.shelf == s, Modifier.focusRequester(shelfFocus.getValue(s)).testTag("tvShelf:${s.label}"),
                    onFocus = { if (state.shelf != s) onShelf(s) }) { onShelf(s) }
            }
            if (onPassport != null) {
                Spacer(Modifier.height(14.dp))
                if (journal) {
                    androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 14.dp, bottom = 10.dp), color = c.outline, thickness = 0.5.dp)
                    Text("PASSPORT", style = Kicker, color = c.primary, modifier = Modifier.padding(start = 14.dp, bottom = 4.dp))
                }
                TvPaneItem("Film passport", null, false, Modifier.testTag("tvShelf:Passport"), onClick = onPassport)
            }
            if (onYearInFilm != null) {
                if (onPassport == null) Spacer(Modifier.height(14.dp))
                TvPaneItem("Your Year in Film", null, false, Modifier.testTag("tvShelf:Year"), onClick = onYearInFilm)
            }
        }
        // Right: what's on the shelf.
        val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Fixed(6),
            modifier = Modifier.weight(1f).fillMaxHeight().testTag("tvShelfGrid"),
            contentPadding = PaddingValues(start = 32.dp, end = 40.dp, top = 32.dp, bottom = 60.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item("head", span = full) {
                if (journal) JPaneHeading("Library", state.shelf.label)
                else Text(state.shelf.label, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground)
            }
            when (state.shelf) {
                Shelf.Museum -> museumItems(museum, System.currentTimeMillis(), onExhibit, onYear)
                Shelf.Moments -> {
                    if (moments.isEmpty()) item("empty", span = full) {
                        TvEmpty("No moments yet", "While watching, press the bookmark in the player to save a moment: a line you love, a beautiful shot, something to show someone.")
                    }
                    val momentKeys = com.dipash.app.core.design.components.uniqueKeys(moments) { it.id }
                    itemsIndexed(moments, key = { i, _ -> momentKeys[i] }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { _, m ->
                        Box(Modifier.fillMaxWidth(0.72f)) { MomentCard(m, momentPicture(m.id), { onMoment(m) }, { onMomentNote(m.id, it) }, { onMomentDelete(m.id) }, onMomentCard?.let { { it(m) } }, cardOpen = openCard == m.id) }
                    }
                }
                Shelf.Watchlist, Shelf.Favourites -> {
                    item("filters", span = full) {
                        // Up to the filters brings the shelf's heading back too.
                        Row(Modifier.tvTopWhenFocused { if (grid.firstVisibleItemIndex != 0 || grid.firstVisibleItemScrollOffset != 0) grid.animateScrollToItem(0) },
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvChip("All", state.filter == null, Modifier.testTag("tvShelfFilter:All")) { onFilter(null) }
                            TitleType.entries.forEach { t -> TvChip(t.label, state.filter == t, Modifier.testTag("tvShelfFilter:${t.label}")) { onFilter(t) } }
                        }
                    }
                    item("downloads", span = full) { downloads(state.filter) }
                    if (state.visible.isEmpty()) item("empty", span = full) {
                        if (state.shelf == Shelf.Watchlist) TvEmpty("Your watchlist is empty", "Press “Add to watchlist” on any title to keep it here.", "Find something", onDiscover)
                        else TvEmpty("No favourites yet", "Press the heart on a title you love.", "Find something", onDiscover)
                    }
                    val keys = com.dipash.app.core.design.components.uniqueKeys(state.visible) { it.id }
                    itemsIndexed(state.visible, key = { i, _ -> keys[i] }) { i, t ->
                        TvCard(t.toCard("shelf"), Modifier.testTag("tvShelfItem:$i")) { onOpen(t) }
                    }
                }
            }
        }
    }
    // Opening Library puts the remote on the open shelf.
    LaunchedEffect(Unit) { delay(60); runCatching { shelfFocus.getValue(state.shelf).requestFocus() } }
}

/** A line in a TV left pane (a shelf, a settings section). Focus: white; the open one: tinted, with a gold bar. */
@Composable
internal fun TvPaneItem(
    text: String, trailing: String?, selected: Boolean, modifier: Modifier = Modifier, onFocus: () -> Unit = {},
    /** With the TV Journal on, the words in small capitals (a pane's sections); off for free text such as add-on names. */
    caps: Boolean = true,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val journal = caps && com.dipash.app.core.design.LocalTvJournal.current
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(44.dp).onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(if (journal) 3.dp else 10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) c.onBackground.copy(alpha = if (journal) 0.07f else 0.12f) else Color.Transparent,
            contentColor = if (selected) c.onBackground else c.onBackground.copy(alpha = 0.7f),
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        TvContent {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(4.dp).height(20.dp).background(if (selected) c.primary else Color.Transparent, RoundedCornerShape(2.dp)))
                if (journal) Text(text.uppercase(), style = Kicker.copy(fontSize = 13.sp, letterSpacing = 1.4.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 10.dp))
                else Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 10.dp))
                if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 14.dp))
            }
        }
    }
}

@Composable
private fun TvEmpty(title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 40.dp).fillMaxWidth(0.6f)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.onBackground)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = c.onBackground.copy(alpha = 0.65f))
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            TvChip(action, false, Modifier.testTag("tvEmptyAction"), onClick = onAction)
        }
    }
}
