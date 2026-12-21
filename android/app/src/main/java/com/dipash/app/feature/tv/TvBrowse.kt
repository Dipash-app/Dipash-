package com.dipash.app.feature.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dipash.app.core.model.Title
import com.dipash.app.feature.discover.BrowseState
import kotlinx.coroutines.delay

/** A full list of titles on a TV ("See all", a genre, a catalogue): its name, then posters; more load near the end. */
@Composable
fun TvBrowse(title: String, state: BrowseState, onOpen: (Title) -> Unit, onLoadMore: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val grid = rememberLazyGridState()
    val nearEnd by remember { derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= grid.layoutInfo.totalItemsCount - 10 } }
    LaunchedEffect(nearEnd, state.items.size) { if (nearEnd && state.items.isNotEmpty() && !state.endReached) onLoadMore() }
    val first = remember { FocusRequester() }
    // After Back from a title: the poster you left (the first one the first time).
    var last by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(8),
        state = grid,
        modifier = modifier.fillMaxSize().background(c.background).testTag("tvBrowse"),
        contentPadding = PaddingValues(start = TvDims.edge, end = TvDims.edge, top = 32.dp, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item("title", span = { GridItemSpan(maxLineSpan) }) {
            // Cinema Journal on TV: the list's name under a brass kicker, in the display face. Off: the classic line.
            if (com.dipash.app.core.design.LocalTvJournal.current) JGridHeading("Discover", title, modifier = Modifier.testTag("tvJournalBrowseHeading"))
            else Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, modifier = Modifier.padding(bottom = 4.dp))
        }
        val keys = com.dipash.app.core.design.components.uniqueKeys(state.items) { it.id }
        itemsIndexed(state.items, key = { i, _ -> keys[i] }) { i, t ->
            TvCard(t.toCard("browse"), (if (i == last) Modifier.focusRequester(first) else Modifier)
                .onFocusChanged { if (it.isFocused) last = i }.testTag("tvBrowseItem:$i")) { onOpen(t) }
        }
        when {
            state.loading -> item("loading", span = { GridItemSpan(maxLineSpan) }) { TvHint("Loading…") }
            state.error != null && state.items.isEmpty() -> item("error", span = { GridItemSpan(maxLineSpan) }) {
                androidx.compose.foundation.layout.Column {
                    TvHint(state.error)
                    TvChip("Try again", false, Modifier.focusRequester(first).testTag("tvBrowseRetry"), onClick = onRetry)
                }
            }
            state.items.isEmpty() -> item("empty", span = { GridItemSpan(maxLineSpan) }) { TvHint("Nothing here.") }
        }
    }
    LaunchedEffect(state.items.isNotEmpty(), state.error) {
        if (last >= state.items.size) last = 0
        if (last > 0) grid.scrollToItem(last + 1)
        delay(80); runCatching { first.requestFocus() }
    }
}
