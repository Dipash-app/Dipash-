package com.dipash.app.feature.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import com.dipash.app.core.data.metadata.PersonResult
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.FaceAlignment
import com.dipash.app.core.design.components.personBrush
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.discover.BrowseState
import com.dipash.app.feature.discover.DiscoverState
import kotlinx.coroutines.delay

/**
 * The TV Search screen (stage 3). At the top, the search box: OK on it opens the TV's keyboard (the box doesn't grab
 * the keyboard just because the remote passes over it), and the microphone button searches by voice when the TV can.
 * With nothing typed: Movies or Series, the genres, and a grid of posters to browse (more load near the end). With
 * two letters or more: rows of matching films, series and people.
 */
@Composable
fun TvSearch(
    state: DiscoverState,
    results: BrowseState,
    genres: List<String>,
    onQuery: (String) -> Unit,
    onType: (TitleType) -> Unit,
    onGenre: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onOpen: (Title) -> Unit,
    onPerson: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Bumped by the remote's search key: open the keyboard. */
    focusSearch: Int = 0,
    /** The add-ons' own catalogues, offered under Catalog. */
    addonCatalogs: List<com.dipash.app.core.data.addons.AddonCatalog> = emptyList(),
    onCatalog: (com.dipash.app.feature.discover.CatalogChoice) -> Unit = {},
    onRegion: (String) -> Unit = {},
    onYear: (String?) -> Unit = {},
) {
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    val c = MaterialTheme.colorScheme
    val searching = state.query.trim().length >= 2
    val grid = rememberLazyGridState()
    val nearEnd by remember { derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= grid.layoutInfo.totalItemsCount - 10 } }
    LaunchedEffect(nearEnd, results.items.size, searching) { if (!searching && nearEnd && results.items.isNotEmpty() && !results.endReached) onLoadMore() }
    val box = remember { FocusRequester() }
    var editing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(focusSearch) { if (focusSearch > 0) editing = true }
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    // Cinema Journal on TV: the Discover heading over the box, results as editorial entries in two columns, the moods
    // as numbered lines. Off: the classic TV Search.
    val journal = com.dipash.app.core.design.LocalTvJournal.current

    Box(modifier.fillMaxSize().background(c.background).testTag("tvSearch")) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (journal && searching) 2 else 7),
            state = grid,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = TvDims.edge, end = TvDims.edge, top = 28.dp, bottom = 60.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item("box", span = full) {
                if (journal) Column(Modifier.testTag("tvJournalDiscover")) {
                    Text("DISCOVER", style = Kicker, color = c.primary)
                    Text("Find your next obsession.", style = MaterialTheme.typography.displaySmall, color = c.onBackground, modifier = Modifier.padding(top = 6.dp))
                    Text(
                        "A title, an actor or a director, or begin with a mood.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, bottom = 16.dp),
                    )
                    TvSearchBox(state.query, onQuery, editing, { editing = it }, box)
                } else TvSearchBox(state.query, onQuery, editing, { editing = it }, box)
            }
            if (searching) {
                when {
                    state.searching -> item("searching", span = full) { TvHint("Searching…") }
                    state.searchError != null -> item("error", span = full) { TvHint(state.searchError) }
                    state.movieResults.isEmpty() && state.seriesResults.isEmpty() && state.people.isEmpty() ->
                        item("none", span = full) { TvHint("Nothing found for “${state.query.trim()}”.") }
                }
                if (journal) journalResults(state, onOpen, onPerson)
                else if (state.movieResults.isNotEmpty()) item("films", span = full) { TvResultRow("Movies", "films", state.movieResults, onOpen) }
                if (!journal && state.seriesResults.isNotEmpty()) item("series", span = full) { TvResultRow("Series", "series", state.seriesResults, onOpen) }
                if (!journal && state.people.isNotEmpty()) item("people", span = full) {
                    Column(Modifier.padding(start = 0.dp)) {
                        TvGridHeading("People")
                        TvFocusRow(state.people, key = { it.id }, tag = "tvSearchPeople", modifier = Modifier.tvBleed(TvDims.edge), spacing = 10.dp) { _, p, m ->
                            TvSearchPerson(p, m) { onPerson(p.id) }
                        }
                    }
                }
            } else {
                item("filters", span = full) {
                    Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TitleType.entries.map { it to it.label }.forEach { (t, label) ->
                                TvChip(label, state.type == t, Modifier.testTag("tvType:$label")) { onType(t) }
                            }
                            Spacer(Modifier.width(14.dp))
                            TvChip((if (state.year != null) "Catalog" else state.catalog.label) + "  ▾", state.year == null && state.catalog != com.dipash.app.feature.discover.CatalogChoice.Popular,
                                Modifier.testTag("tvCatalog")) { picker = "catalog" }
                            TvChip((state.year?.let { state.yearLabel } ?: "Any year") + "  ▾", state.year != null, Modifier.testTag("tvYear")) { picker = "year" }
                        }
                        Spacer(Modifier.height(12.dp))
                        val all = listOf<String?>(null) + genres
                        TvFocusRow(all, key = { it ?: "all" }, tag = "tvGenres", modifier = Modifier.tvBleed(TvDims.edge), startAt = all.indexOf(state.genre).coerceAtLeast(0), spacing = 8.dp) { _, g, m ->
                            TvChip(g ?: "All genres", state.genre == g, m.testTag("tvGenre:${g ?: "all"}"), enabled = state.genreEnabled) { onGenre(g) }
                        }
                    }
                }
                if (journal) item("moods", span = full) { JMoods(state, onCatalog) }
                item("heading", span = full) {
                    if (journal) JGridHeading(
                        state.type.label, if (state.genreEnabled) state.spec.title else state.catalog.label, modifier = Modifier.padding(top = 6.dp),
                    ) else Text(
                        if (state.genreEnabled) state.spec.title else "${state.catalog.label} · ${state.type.label}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground,
                    )
                }
                val keys = com.dipash.app.core.design.components.uniqueKeys(results.items) { "r:" + it.id }
                itemsIndexed(results.items, key = { i, _ -> keys[i] }) { i, t ->
                    TvCard(t.toCard("browse").copy(key = "browse:${t.id}"), Modifier.testTag("tvBrowse:$i")) { onOpen(t) }
                }
                when {
                    results.loading -> item("loading", span = full) { TvHint("Loading…") }
                    results.error != null && results.items.isEmpty() -> item("browseError", span = full) { TvHint(results.error) }
                }
            }
        }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { box.requestFocus() } }
    when (picker) {
        "catalog" -> TvPicker("Catalog", com.dipash.app.feature.discover.catalogEntries(state, addonCatalogs, onCatalog, onRegion)) { picker = null }
        "year" -> TvPicker("Year", com.dipash.app.feature.discover.yearEntries(state, onYear)) { picker = null }
    }
}

/**
 * A list of choices sliding in from the right (Catalog, Year), with headings between groups. The remote starts on the
 * current choice; OK picks and closes, Back closes.
 */
@Composable
internal fun TvPicker(title: String, entries: List<com.dipash.app.feature.discover.MenuEntry>, onClose: () -> Unit) {
    val c = MaterialTheme.colorScheme
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.CenterEnd) {
            val start = entries.indexOfFirst { it.selected && !it.header }.coerceAtLeast(entries.indexOfFirst { !it.header }.coerceAtLeast(0))
            val list = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = (start - 3).coerceAtLeast(0))
            val first = remember { FocusRequester() }
            androidx.compose.foundation.lazy.LazyColumn(
                Modifier.width(380.dp).fillMaxSize().background(c.surface).testTag("tvPicker"),
                state = list,
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item("title") { Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), color = c.onSurface, modifier = Modifier.padding(start = 14.dp, bottom = 12.dp)) }
                entries.forEachIndexed { i, e ->
                    item("e$i") {
                        if (e.header) Text(e.label, style = MaterialTheme.typography.labelLarge, color = c.primary, modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 4.dp))
                        else TvPaneItem(e.label, if (e.selected) "✓" else null, e.selected, (if (i == start) Modifier.focusRequester(first) else Modifier).testTag("tvPick:${e.label}"), caps = false) { e.onClick(); onClose() }
                    }
                }
            }
            LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
        }
    }
}

/** The search box: a button showing what's typed; OK turns it into the text field with the keyboard up. */
@Composable
private fun TvSearchBox(query: String, onQuery: (String) -> Unit, editing: Boolean, onEditing: (Boolean) -> Unit, box: FocusRequester) {
    val c = MaterialTheme.colorScheme
    val context = androidx.compose.ui.platform.LocalContext.current
    val voiceIntent = remember {
        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Search movies, series, people")
            .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 3)
    }
    val voiceAvailable = remember { runCatching { voiceIntent.resolveActivity(context.packageManager) != null }.getOrDefault(false) }
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) {
            com.dipash.app.core.tv.VoiceSearch.best(r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS))?.let(onQuery)
        }
    }
    val field = remember { FocusRequester() }
    // The field reports "not focused" once before it takes the focus; only a real loss closes it.
    var fieldHadFocus by remember { mutableStateOf(false) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.width(560.dp).height(52.dp)) {
            if (editing) {
                LaunchedEffect(Unit) { delay(30); runCatching { field.requestFocus(); keyboard?.show() } }
                Row(
                    Modifier.fillMaxSize().clip(CircleShape).background(Color.White).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Search, null, tint = Color.Black, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    BasicTextField(
                        query, onQuery, singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium.copy(color = Color.Black),
                        cursorBrush = SolidColor(Color.Black),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onEditing(false) }),
                        modifier = Modifier.weight(1f).focusRequester(field).testTag("tvSearchField")
                            .onFocusChanged { if (it.isFocused) fieldHadFocus = true else if (fieldHadFocus && editing) { fieldHadFocus = false; onEditing(false) } }
                            // Down or Back leaves the box for the results; the keyboard closes with it.
                            .onPreviewKeyEvent { if (it.key == Key.DirectionDown || it.key == Key.Back) { keyboard?.hide(); onEditing(false); false } else false },
                    )
                }
            } else {
                Surface(
                    onClick = { onEditing(true) },
                    modifier = Modifier.fillMaxSize().focusRequester(box).testTag("tvSearchBox"),
                    shape = ClickableSurfaceDefaults.shape(CircleShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = c.onBackground.copy(alpha = 0.1f), contentColor = c.onBackground.copy(alpha = 0.8f),
                        focusedContainerColor = Color.White, focusedContentColor = Color.Black,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                ) {
                    TvContent {
                        Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Search, null, Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(query.ifEmpty { "Search movies, series and people" }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (voiceAvailable) Surface(
            onClick = { runCatching { voice.launch(voiceIntent) } },
            modifier = Modifier.size(52.dp).testTag("tvVoice"),
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = c.onBackground.copy(alpha = 0.1f), contentColor = c.onBackground,
                focusedContainerColor = Color.White, focusedContentColor = Color.Black,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        ) { TvContent { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(com.dipash.app.feature.discover.MicIcon, "Search by voice", Modifier.size(22.dp)) } } }
    }
}

@Composable
private fun TvResultRow(heading: String, key: String, titles: List<Title>, onOpen: (Title) -> Unit) {
    Column {
        TvGridHeading(heading)
        val cards = remember(titles) { titles.map { it.toCard(key) } }
        TvFocusRow(cards, key = { it.key }, tag = "tvSearchRow:$key", modifier = Modifier.tvBleed(TvDims.edge)) { i, card, m ->
            TvCard(card, m) { titles.getOrNull(i)?.let(onOpen) }
        }
    }
}

@Composable
private fun TvSearchPerson(p: PersonResult, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.width(104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            modifier = modifier.size(84.dp).testTag("tvSearchPerson:${p.name}"),
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.5.dp, c.primary), shape = CircleShape)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
        ) {
            Box(Modifier.fillMaxSize().clip(CircleShape).background(personBrush(p.name)), contentAlignment = Alignment.Center) {
                Text(p.name.split(' ').mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""), style = MaterialTheme.typography.titleLarge, color = Color.White.copy(alpha = 0.92f))
                if (p.photo != null) Artwork(p.photo, p.name, Modifier.fillMaxSize(), showFallbackText = false, alignment = FaceAlignment)
            }
        }
        Text(p.name, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        (p.knownFor ?: p.department)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = c.onBackground.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
    }
}

/** A pill to pick one of a few (Films / Series, a genre, a shelf). The chosen one is lighter; the focused one white. */
@Composable
internal fun TvChip(text: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(38.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) c.onBackground.copy(alpha = 0.22f) else c.onBackground.copy(alpha = 0.08f),
            contentColor = if (selected) c.onBackground else c.onBackground.copy(alpha = 0.7f),
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
            disabledContainerColor = c.onBackground.copy(alpha = 0.04f), disabledContentColor = c.onBackground.copy(alpha = 0.35f),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        TvContent {
            Box(Modifier.height(38.dp).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1)
            }
        }
    }
}

@Composable
internal fun TvHint(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f), modifier = Modifier.padding(vertical = 6.dp))
}

@Composable
private fun TvGridHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
}

/**
 * Search results in the Journal, as the phone prints them, laid out for the remote: the people first (their faces in a
 * row), then the films and the series, each under its heading with the number of matches, as editorial entries in two
 * columns. Every entry opens its page.
 */
private fun androidx.compose.foundation.lazy.grid.LazyGridScope.journalResults(state: DiscoverState, onOpen: (Title) -> Unit, onPerson: (Int) -> Unit) {
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    if (state.people.isNotEmpty()) item("people", span = full) {
        Column(Modifier.testTag("tvJournalPeople")) {
            JGridHeading("People", "${state.people.size} ${if (state.people.size == 1) "match" else "matches"}")
            TvFocusRow(state.people, key = { it.id }, tag = "tvSearchPeople", modifier = Modifier.tvBleed(TvDims.edge), spacing = 10.dp) { _, p, m ->
                TvSearchPerson(p, m) { onPerson(p.id) }
            }
        }
    }
    fun group(key: String, heading: String, titles: List<Title>) {
        if (titles.isEmpty()) return
        item("j:$key", span = full) {
            JGridHeading(heading, "${titles.size} ${if (titles.size == 1) "match" else "matches"}", modifier = Modifier.padding(top = 6.dp).testTag("tvJournalResults:$key"))
        }
        val keys = com.dipash.app.core.design.components.uniqueKeys(titles) { "j:$key:" + it.id }
        itemsIndexed(titles, key = { i, _ -> keys[i] }) { i, t ->
            JResult(t, Modifier.testTag("tvJournalResult:$key:$i")) { onOpen(t) }
        }
    }
    group("films", "Films", state.movieResults)
    group("series", "Series", state.seriesResults)
}
