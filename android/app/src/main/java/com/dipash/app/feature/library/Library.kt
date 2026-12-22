package com.dipash.app.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.feature.capsules.museumItems
import com.dipash.app.core.design.Dipash
import com.dipash.app.core.design.components.EmptyState
import com.dipash.app.core.design.components.Pill
import com.dipash.app.core.design.components.PosterCard
import com.dipash.app.core.design.components.ScreenTitle
import com.dipash.app.core.design.components.Segmented
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class Shelf(val label: String) { Watchlist("Watchlist"), Favourites("Favourites"), Moments("Moments"), Museum("Museum") }

/** Batch G: a shelf another screen asks Library to open (Home's "See all" on Your scenes → Moments). */
object LibraryShelfRequest { val shelf = kotlinx.coroutines.flow.MutableStateFlow<Shelf?>(null) }

data class LibraryState(
    val shelf: Shelf = Shelf.Watchlist,
    val filter: TitleType? = null,
    val watchlist: List<Title> = emptyList(),
    val favourites: List<Title> = emptyList(),
) {
    val visible: List<Title>
        get() = when (shelf) {
            Shelf.Watchlist -> watchlist
            Shelf.Favourites -> favourites
            Shelf.Moments, Shelf.Museum -> emptyList()
        }.filter { filter == null || it.type == filter }
}

class LibraryViewModel(library: LibraryRepository) : ViewModel() {
    private val ui = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = combine(ui, library.watchlist, library.favourites) { u, w, f -> u.copy(watchlist = w, favourites = f) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState())

    fun setShelf(s: Shelf) { ui.value = ui.value.copy(shelf = s) }
    fun setFilter(t: TitleType?) { ui.value = ui.value.copy(filter = t) }
}

@Composable
fun LibraryContent(
    state: LibraryState,
    contentPadding: PaddingValues,
    onShelf: (Shelf) -> Unit,
    onFilter: (TitleType?) -> Unit,
    onOpen: (Title) -> Unit,
    onDiscover: () -> Unit,
    /** Saved moments (scene bookmarks), newest first. */
    moments: List<com.dipash.app.core.data.moments.Moment> = emptyList(),
    /** The moment's frame picture, when one was saved. */
    momentPicture: (String) -> java.io.File? = { null },
    onMoment: (com.dipash.app.core.data.moments.Moment) -> Unit = {},
    onMomentNote: (String, String) -> Unit = { _, _ -> },
    onMomentDelete: (String) -> Unit = {},
    onPassport: (() -> Unit)? = null,
    /** Your Year in Film (always offered here, all year). */
    onYearInFilm: (() -> Unit)? = null,
    /** Opens a moment's card (preview, then Share). */
    onMomentCard: ((com.dipash.app.core.data.moments.Moment) -> Unit)? = null,
    /** The moment whose card is open (focus returns to it when it closes). */
    openCard: String? = null,
    /** Batch F: the Museum shelf (galleries per year from local history). */
    museum: com.dipash.app.feature.capsules.MuseumUi = com.dipash.app.feature.capsules.MuseumUi(),
    onExhibit: (String, TitleType) -> Unit = { _, _ -> },
    onYear: (com.dipash.app.core.data.capsules.Museum.Gallery) -> Unit = {},
) {
    val s = Dipash.spacing
    LazyVerticalGrid(
        columns = GridCells.Adaptive(s.poster - 14.dp),
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = s.screen, end = s.screen, bottom = contentPadding.calculateBottomPadding() + s.xl),
        horizontalArrangement = Arrangement.spacedBy(s.md),
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                ScreenTitle("Library", inset = false)
                if (onPassport != null) PassportEntry(onPassport, Modifier.padding(bottom = s.md))
                if (onYearInFilm != null) YearEntry(onYearInFilm, Modifier.padding(bottom = s.md))
                Segmented(Shelf.entries, state.shelf, { it.label }, onShelf, Modifier.fillMaxWidth())
                if (state.shelf != Shelf.Moments && state.shelf != Shelf.Museum) Row(Modifier.padding(top = s.md), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("All", state.filter == null, { onFilter(null) })
                    TitleType.entries.forEach { t -> Pill(t.label, state.filter == t, { onFilter(t) }) }
                }
                // Offline downloads (shown only when there are some), above the shelf.
                if (state.shelf != Shelf.Moments && state.shelf != Shelf.Museum) com.dipash.app.feature.downloads.DownloadsSection(state.filter, Modifier.padding(top = s.lg))
            }
        }
        if (state.shelf == Shelf.Museum) {
            museumItems(museum, System.currentTimeMillis(), onExhibit, onYear)
            return@LazyVerticalGrid
        }
        if (state.shelf == Shelf.Moments) {
            if (moments.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(Icons.Filled.Favorite, "No moments yet", "While watching, tap Moment under the timeline in the player to save a moment: a line you love, a beautiful shot, something to show someone.")
            }
            items(moments, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { m ->
                MomentCard(m, momentPicture(m.id), { onMoment(m) }, { onMomentNote(m.id, it) }, { onMomentDelete(m.id) }, onMomentCard?.let { { it(m) } }, cardOpen = openCard == m.id)
            }
            return@LazyVerticalGrid
        }
        if (state.visible.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (state.shelf == Shelf.Watchlist) {
                    EmptyState(Icons.Filled.Add, "Your watchlist is empty", "Tap “Add to Watchlist” on any title to keep it here.", actionLabel = "Discover", onAction = onDiscover)
                } else {
                    EmptyState(Icons.Filled.Favorite, "No favourites yet", "Tap the heart on a title you love.", actionLabel = "Discover", onAction = onDiscover)
                }
            }
        }
        items(state.visible, key = { it.id }) { PosterCard(it, onClick = { onOpen(it) }) }
    }
}
