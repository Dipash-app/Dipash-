package com.dipash.app.feature.discover

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.dipash.app.core.design.components.LocalTv
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import com.dipash.app.core.data.addons.AddonRepository
import com.dipash.app.core.data.metadata.WatchProvider
import com.dipash.app.core.data.settings.SettingsRepository
import kotlinx.coroutines.flow.first
import com.dipash.app.core.design.components.ErrorState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import com.dipash.app.core.data.metadata.PersonResult
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.design.components.PeopleRow
import com.dipash.app.core.design.components.PersonItem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import com.dipash.app.core.design.components.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dipash.app.core.data.addons.AddonCatalog
import com.dipash.app.core.data.metadata.MetadataProvider
import com.dipash.app.core.design.Dipash
import com.dipash.app.core.design.components.EmptyState
import com.dipash.app.core.design.components.Pill
import com.dipash.app.core.design.components.PosterCard
import com.dipash.app.core.design.components.ScreenTitle
import com.dipash.app.core.design.components.SectionHeader
import com.dipash.app.core.design.components.Segmented
import com.dipash.app.core.design.components.Shimmer
import com.dipash.app.core.design.components.pressable
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class Mood(val title: String, val line: String, val genres: List<String>, val from: Color, val to: Color) {
    Thrilling("Something thrilling", "Pulse-racing and tense", listOf("Thriller", "Action"), Color(0xFF7A1F1F), Color(0xFF1A0B0B)),
    Peaceful("Something peaceful", "Gentle, warm, unhurried", listOf("Family", "Animation"), Color(0xFF2E5B4A), Color(0xFF0D1A15)),
    Emotional("Something emotional", "Stories that stay with you", listOf("Drama", "Romance"), Color(0xFF5B2E4F), Color(0xFF190D16)),
    Extraordinary("Something extraordinary", "Other worlds, big ideas", listOf("Sci-Fi", "Fantasy"), Color(0xFF243A73), Color(0xFF0A1022)),
    Funny("Something funny", "Pure, easy joy", listOf("Comedy"), Color(0xFF8A6417), Color(0xFF1F1606)),
    Mysterious("Something mysterious", "Secrets and slow reveals", listOf("Mystery", "Crime"), Color(0xFF3B3355), Color(0xFF0F0D17)),
}

data class DiscoverState(
    val type: TitleType = TitleType.Movie,
    val query: String = "",
    val searching: Boolean = false,
    val movieResults: List<Title> = emptyList(),
    val seriesResults: List<Title> = emptyList(),
    val searchError: String? = null,
    /** Actors and directors matching the search (TMDB key only). */
    val people: List<PersonResult> = emptyList(),
    /** Language browsing needs TMDB; hidden without a key. */
    val languagesAvailable: Boolean = false,
    /** What the grid below the filters shows. */
    val catalog: CatalogChoice = CatalogChoice.Popular,
    val genre: String? = null,
    /** Streaming services for [region] (TMDB key only). */
    val providers: List<WatchProvider> = emptyList(),
    val region: String = "US",
    /** "Best of" a year ("2025") or a decade ("2010s"); overrides [catalog] while set. */
    val year: String? = null,
) {
    /** Popular, Top Rated, streaming services and Best of can be narrowed by genre; other catalogs can't. */
    val genreEnabled: Boolean get() = year != null || catalog.kind == "popular" || catalog.kind == "top" || catalog.kind == "provider"
    val yearLabel: String get() = year?.let { BestOf.parse(it)?.label } ?: "Any year"
    val spec: BrowseSpec get() = if (year != null) BrowseSpec(type, "best", BestOf(year, 0, 0, genre).encoded) else when (catalog.kind) {
        "provider" -> BrowseSpec(type, "provider", "${catalog.value}|$region|${genre.orEmpty()}|${catalog.label}")
        else -> BrowseSpec(type, catalog.kind, if (genreEnabled) genre.orEmpty() else catalog.value)
    }
}

/** Countries offered for streaming-service lists. */
val WatchRegions = listOf(
    "IN" to "India", "US" to "United States", "GB" to "United Kingdom", "CA" to "Canada", "AU" to "Australia",
    "AE" to "UAE", "SG" to "Singapore", "DE" to "Germany", "FR" to "France", "ES" to "Spain", "IT" to "Italy",
    "NL" to "Netherlands", "JP" to "Japan", "KR" to "South Korea", "BR" to "Brazil", "MX" to "Mexico",
)

/** One entry of the catalog menu: a Cinemeta list, a mood, a decade, a language or an add-on catalog. */
data class CatalogChoice(val kind: String, val value: String, val label: String) {
    companion object {
        val Popular = CatalogChoice("popular", "", "Popular")
        val TopRated = CatalogChoice("top", "", "Top Rated")
        val New = CatalogChoice("new", "", "New this year")
    }
}

@OptIn(FlowPreview::class)
class DiscoverViewModel(
    private val metadata: MetadataProvider,
    private val tmdb: Tmdb? = null,
    private val addons: AddonRepository? = null,
    private val settings: SettingsRepository? = null,
    private val seen: (suspend () -> Set<String>)? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(DiscoverState(
        languagesAvailable = tmdb?.isConnected == true,
        region = java.util.Locale.getDefault().country.takeIf { it.length == 2 } ?: "US",
    ))
    val state: StateFlow<DiscoverState> = _state
    val genres: List<String> get() = metadata.genres
    private val pager = MutableStateFlow(newPager(_state.value.spec))
    /** The filtered grid. A new pager starts whenever the filters change. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val results: StateFlow<BrowseState> = pager.flatMapLatest { it.state }.stateIn(viewModelScope, SharingStarted.Eagerly, BrowseState(loading = true))

    private fun newPager(spec: BrowseSpec) = BrowsePager(viewModelScope, metadata, spec, addons, tmdb, seen).also { it.loadMore() }

    private fun update(f: (DiscoverState) -> DiscoverState) {
        val before = _state.value.spec
        _state.value = f(_state.value)
        if (_state.value.spec != before) pager.value = newPager(_state.value.spec)
    }

    fun setCatalog(c: CatalogChoice) = update { it.copy(catalog = c, year = null) }
    /** Picking a year shows the best of it; "Any year" goes back to the catalog. */
    fun setYear(y: String?) = update { it.copy(year = y) }
    fun setRegion(code: String) {
        update { it.copy(region = code) }
        viewModelScope.launch { settings?.setWatchRegion(code) }
    }

    private fun loadProviders() {
        val api = tmdb?.takeIf { it.isConnected } ?: return
        val st = _state.value
        viewModelScope.launch {
            val list = runCatching { api.providers(st.type, st.region) }.getOrDefault(emptyList())
            if (_state.value.type == st.type && _state.value.region == st.region) _state.value = _state.value.copy(providers = list)
        }
    }
    fun setGenre(g: String?) = update { it.copy(genre = g) }
    fun loadMore() = pager.value.loadMore()

    init {
        tmdb?.let { t -> viewModelScope.launch { t.connected.collect { c -> _state.value = _state.value.copy(languagesAvailable = c); loadProviders() } } }
        settings?.let { st -> viewModelScope.launch { st.settings.first().watchRegion?.let { if (it != _state.value.region) { update { s -> s.copy(region = it) } } } } }
        viewModelScope.launch { _state.map { it.type to it.region }.distinctUntilChanged().collect { loadProviders() } }
        viewModelScope.launch {
            _state.map { it.query.trim() }.distinctUntilChanged().debounce(350).collectLatest { q ->
                if (q.length < 2) {
                    _state.value = _state.value.copy(searching = false, movieResults = emptyList(), seriesResults = emptyList(), people = emptyList(), searchError = null)
                    return@collectLatest
                }
                _state.value = _state.value.copy(searching = true, searchError = null)
                try {
                    val (m, s, p) = coroutineScope {
                        val m = async { runCatching { metadata.search(TitleType.Movie, q) } }
                        val s = async { runCatching { metadata.search(TitleType.Series, q) } }
                        val p = async { if (tmdb?.isConnected == true) runCatching { tmdb.searchPeople(q) }.getOrDefault(emptyList()) else emptyList() }
                        Triple(m.await(), s.await(), p.await())
                    }
                    val error = if (m.isFailure && s.isFailure && p.isEmpty()) "Search is unavailable right now." else null
                    _state.value = _state.value.copy(
                        searching = false, movieResults = m.getOrDefault(emptyList()), seriesResults = s.getOrDefault(emptyList()),
                        people = p.filter { it.photo != null || it.knownFor != null }.take(20), searchError = error,
                    )
                } catch (e: Exception) {
                    _state.value = _state.value.copy(searching = false, searchError = e.message)
                }
            }
        }
    }

    fun setQuery(q: String) { _state.value = _state.value.copy(query = q) }
    fun setType(t: TitleType) = update { st ->
        // An add-on catalog belongs to one type; switching type goes back to Popular.
        st.copy(type = t, catalog = if (st.catalog.kind == "addon") CatalogChoice.Popular else st.catalog, providers = if (t == st.type) st.providers else emptyList())
    }
}

private val Decades = listOf(2020, 2010, 2000, 1990, 1980, 1970, 1960)

@Composable
fun DiscoverContent(
    state: DiscoverState,
    results: BrowseState,
    genres: List<String>,
    contentPadding: PaddingValues,
    onQuery: (String) -> Unit,
    onType: (TitleType) -> Unit,
    onCatalog: (CatalogChoice) -> Unit,
    onGenre: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onOpen: (Title) -> Unit,
    addonCatalogs: List<AddonCatalog> = emptyList(),
    onPerson: (Int) -> Unit = {},
    onRegion: (String) -> Unit = {},
    onYear: (String?) -> Unit = {},
    /** Bumped to put the focus (and the keyboard) in the search field, e.g. after the remote's search key. */
    focusSearch: Int = 0,
) {
    val s = Dipash.spacing
    val c = MaterialTheme.colorScheme
    val searching = state.query.trim().length >= 2
    val grid = rememberLazyGridState()
    // Cinema Journal (Settings → Appearance; never on TV): an editorial header, moods as a list, a gallery of mixed sizes.
    val journal = com.dipash.app.core.design.LocalJournal.current && !LocalTv.current
    val nearEnd by remember { derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= grid.layoutInfo.totalItemsCount - 9 } }
    LaunchedEffect(nearEnd, results.items.size, searching) { if (!searching && nearEnd && results.items.isNotEmpty()) onLoadMore() }
    PrefetchPosters(results.items) { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }

    LazyVerticalGrid(
        columns = if (journal) JournalCells else GridCells.Adaptive(s.poster - 14.dp),
        state = grid,
        modifier = Modifier.fillMaxSize().background(c.background),
        contentPadding = PaddingValues(start = s.screen, end = s.screen, bottom = contentPadding.calculateBottomPadding() + s.xl),
        horizontalArrangement = Arrangement.spacedBy(s.md),
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        item(span = full) {
            if (journal) JournalDiscoverHeader { SearchField(state.query, onQuery, focusSearch = focusSearch) }
            else Column {
                ScreenTitle("Discover", inset = false)
                SearchField(state.query, onQuery, focusSearch = focusSearch)
            }
        }
        if (searching) {
            item(span = full) {
                Column(Modifier.bleed(s.screen)) {
                    Spacer(Modifier.height(s.md))
                    when {
                        state.searching -> ResultGridPlaceholder()
                        state.searchError != null -> EmptyState(Icons.Filled.Search, "Search unavailable", state.searchError)
                        state.movieResults.isEmpty() && state.seriesResults.isEmpty() && state.people.isEmpty() ->
                            EmptyState(Icons.Filled.Search, "No matches", "Try a different title or spelling.")
                        else -> {
                            if (state.people.isNotEmpty()) {
                                PeopleRow("People", state.people.map { PersonItem(it.id, it.name, it.knownFor ?: it.department, it.photo) }, onPerson, Modifier.padding(bottom = s.xl))
                            }
                            if (journal) {
                                if (state.movieResults.isNotEmpty()) JournalResultList("Films", state.movieResults, onOpen)
                                if (state.seriesResults.isNotEmpty()) JournalResultList("Series", state.seriesResults, onOpen)
                            } else {
                                if (state.movieResults.isNotEmpty()) ResultGrid("Movies", state.movieResults, onOpen)
                                if (state.seriesResults.isNotEmpty()) ResultGrid("Series", state.seriesResults, onOpen)
                            }
                        }
                    }
                }
            }
            return@LazyVerticalGrid
        }
        if (journal) item(span = full) { JournalMoods(state, onCatalog) }
        item(span = full) {
            Column {
                // Four dropdowns sharing the row evenly: type, catalog, genre, year.
                Row(Modifier.fillMaxWidth().padding(top = s.lg), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // The catalog names are the longest, so its pill gets the most room.
                    FilterMenu(state.type.label, TitleType.entries.map { MenuEntry(it.label, it == state.type) { onType(it) } }, modifier = Modifier.weight(0.9f))
                    FilterMenu(
                        if (state.year != null) "Catalog" else state.catalog.label, catalogEntries(state, addonCatalogs, onCatalog, onRegion),
                        modifier = Modifier.weight(1.35f), active = state.year == null,
                    )
                    FilterMenu(
                        state.genre?.takeIf { state.genreEnabled } ?: "Genre",
                        listOf(MenuEntry("All genres", state.genre == null) { onGenre(null) }) + genres.map { g -> MenuEntry(g, g == state.genre) { onGenre(g) } },
                        enabled = state.genreEnabled, modifier = Modifier.weight(1f),
                    )
                    FilterMenu(
                        state.year ?: "Year",
                        yearEntries(state, onYear),
                        modifier = Modifier.weight(0.85f), active = state.year != null,
                    )
                }
                val caption = if (state.genreEnabled) state.spec.title else "${state.catalog.label} · ${state.type.label}"
                if (journal) Text(caption, style = MaterialTheme.typography.headlineSmall, color = c.onBackground, modifier = Modifier.padding(top = s.lg))
                else Text(caption, style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant, modifier = Modifier.padding(top = s.md))
            }
        }
        val keys = com.dipash.app.core.design.components.uniqueKeys(results.items) { it.id }
        if (journal) {
            items(results.items.size, key = { keys[it] }, span = { i -> GridItemSpan(journalSpan(i, maxLineSpan)) }) { i -> JournalTile(results.items[i], onOpen) }
            if (results.loading && results.items.isEmpty()) items(6, span = { GridItemSpan(maxLineSpan / 2) }) { Shimmer(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) }
        } else {
            items(results.items.size, key = { keys[it] }) { i -> val t = results.items[i]; PosterCard(t, onClick = { onOpen(t) }) }
            if (results.loading && results.items.isEmpty()) items(12) { Shimmer(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) }
        }
        if (results.loading && results.items.isNotEmpty()) item(span = full) {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp) }
        }
        if (results.error != null) item(span = full) { ErrorState(results.error, onLoadMore) }
        if (!results.loading && results.error == null && results.items.isEmpty()) item(span = full) {
            EmptyState(Icons.Filled.Search, "Nothing here", "Try another catalog or genre.")
        }
    }
}

/** Lets a full-width grid item reach the screen edges, for rows that bring their own side padding. */
private fun Modifier.bleed(side: Dp) = layout { m, cons ->
    val extra = (side * 2).roundToPx()
    val w = cons.maxWidth + extra
    val p = m.measure(cons.copy(minWidth = w, maxWidth = w))
    layout(cons.maxWidth, p.height) { p.place(-extra / 2, 0) }
}

internal class MenuEntry(val label: String, val selected: Boolean, val header: Boolean = false, val onClick: () -> Unit = {})

/** Year menu: Any year, then Best of each year, then Best of each decade. */
internal fun yearEntries(state: DiscoverState, onYear: (String?) -> Unit): List<MenuEntry> =
    listOf(MenuEntry("Any year", state.year == null) { onYear(null) }, MenuEntry("Best of the year", false, header = true)) +
        BestOf.choices().map { y -> MenuEntry(BestOf.parse(y)!!.label, y == state.year) { onYear(y) } }
            .let { all -> val split = all.indexOfFirst { it.label.startsWith("Best of the ") }; if (split < 0) all else all.take(split) + MenuEntry("Best of the decade", false, header = true) + all.drop(split) }

internal fun catalogEntries(state: DiscoverState, addonCatalogs: List<AddonCatalog>, onCatalog: (CatalogChoice) -> Unit, onRegion: (String) -> Unit): List<MenuEntry> {
    fun e(choice: CatalogChoice) = MenuEntry(choice.label, state.year == null && choice == state.catalog) { onCatalog(choice) }
    val out = ArrayList<MenuEntry>()
    out += listOf(CatalogChoice.Popular, CatalogChoice.TopRated, CatalogChoice.New).map(::e)
    if (state.providers.isNotEmpty()) {
        val regionName = WatchRegions.firstOrNull { it.first == state.region }?.second ?: state.region
        out += MenuEntry("Streaming services · $regionName", false, header = true)
        out += state.providers.map { e(CatalogChoice("provider", it.id.toString(), it.name)) }
    }
    val fromAddons = addonCatalogs.filter { it.type == state.type }
    if (fromAddons.isNotEmpty()) {
        out += MenuEntry("Your add-ons", false, header = true)
        out += fromAddons.map { e(CatalogChoice("addon", it.key, "${it.name} · ${it.addonName}")) }
    }
    out += MenuEntry("Moods", false, header = true)
    out += Mood.entries.map { e(CatalogChoice("mood", it.name, it.title)) }
    out += MenuEntry("Decades", false, header = true)
    out += Decades.map { e(CatalogChoice("decade", it.toString(), "${it}s")) }
    if (state.languagesAvailable) {
        out += MenuEntry("Languages", false, header = true)
        out += Tmdb.LANGUAGES.map { (code, name) -> e(CatalogChoice("language", code, name)) }
        out += MenuEntry("Streaming region", false, header = true)
        out += WatchRegions.map { (code, name) -> MenuEntry(name, code == state.region) { onRegion(code) } }
    }
    return out
}

/** A pill that opens a menu of choices, like a compact dropdown. */
@Composable
private fun FilterMenu(label: String, entries: List<MenuEntry>, enabled: Boolean = true, modifier: Modifier = Modifier, active: Boolean = true) {
    val c = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().clip(CircleShape).background(c.surfaceVariant).alpha(if (enabled) 1f else 0.45f)
                .clickable(enabled = enabled) { open = true }.padding(start = 10.dp, end = 0.dp).height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                label, style = MaterialTheme.typography.labelLarge, color = if (active) c.onSurface else c.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            Icon(Icons.Filled.ArrowDropDown, null, tint = c.onSurfaceVariant)
        }
        DropdownMenu(
            expanded = open, onDismissRequest = { open = false },
            modifier = Modifier.heightIn(max = 420.dp), shape = MaterialTheme.shapes.medium, containerColor = c.surfaceContainerHighest,
        ) {
            entries.forEach { e ->
                if (e.header) {
                    Text(e.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
                } else DropdownMenuItem(
                    text = { Text(e.label, color = if (e.selected) c.primary else c.onSurface) },
                    trailingIcon = if (e.selected) ({ Icon(Icons.Filled.Check, null, tint = c.primary) }) else null,
                    onClick = { open = false; e.onClick() },
                )
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier, focusSearch: Int = 0) {
    val c = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val tv = LocalTv.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val field = remember { FocusRequester() }
    LaunchedEffect(focusSearch) { if (focusSearch > 0) runCatching { field.requestFocus(); keyboard?.show() } }
    // TV: the remote's microphone through the system speech recogniser; hidden when the TV has none.
    val context = androidx.compose.ui.platform.LocalContext.current
    val voiceIntent = remember {
        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Search movies, series, people")
            .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 3)
    }
    val voiceAvailable = remember(tv) { tv && runCatching { voiceIntent.resolveActivity(context.packageManager) != null }.getOrDefault(false) }
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) {
            com.dipash.app.core.tv.VoiceSearch.best(r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS))?.let(onQuery)
        }
    }
    Row(
        modifier.fillMaxWidth().clip(CircleShape).background(c.surfaceVariant).padding(start = 18.dp, end = 4.dp).height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, null, tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text("Movies, series, people…", style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
            BasicTextField(
                value = query, onValueChange = onQuery, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.onSurface),
                cursorBrush = SolidColor(c.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                // TV: the keyboard closes and the remote moves on to the results instead of being left nowhere.
                keyboardActions = KeyboardActions(onSearch = {
                    if (tv) { keyboard?.hide(); if (!focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)) focus.clearFocus() } else focus.clearFocus()
                }),
                modifier = Modifier.fillMaxWidth().focusRequester(field),
            )
        }
        if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Clear, "Clear search", tint = c.onSurfaceVariant) }
        if (voiceAvailable) IconButton(onClick = { runCatching { voice.launch(voiceIntent) } }) { Icon(MicIcon, "Search by voice", tint = c.onSurfaceVariant) }
    }
}

/** A microphone (material-icons-core has none; the extended set would add megabytes for one icon). */
internal val MicIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder("Mic", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            androidx.compose.ui.graphics.vector.PathParser().parsePathString(
                "M12,14c1.66,0 3,-1.34 3,-3V5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3zM17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11H5c0,3.41 2.72,6.23 6,6.72V21h2v-3.28c3.28,-0.48 6,-3.3 6,-6.72h-1.7z"
            ).toNodes(),
            fill = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black),
        )
    }.build()
}

@Composable
private fun ResultGrid(title: String, items: List<Title>, onOpen: (Title) -> Unit) {
    val s = Dipash.spacing
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ((maxWidth - s.screen * 2 + s.md) / (s.poster - 14.dp + s.md)).toInt().coerceAtLeast(3)
        Column(Modifier.padding(bottom = s.xl)) {
            SectionHeader(title)
            items.chunked(columns).forEach { row ->
                Row(Modifier.padding(horizontal = s.screen, vertical = s.sm), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                    row.forEach { PosterCard(it, onClick = { onOpen(it) }, modifier = Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ResultGridPlaceholder() {
    val s = Dipash.spacing
    Row(Modifier.padding(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.md)) {
        repeat(3) { Shimmer(Modifier.weight(1f).aspectRatio(2f / 3f)) }
    }
}

/** Journal: six columns on phones, twelve from 600dp, so the gallery can mix wide, half and third-width pictures. */
private object JournalCells : GridCells {
    override fun androidx.compose.ui.unit.Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val density = this
        val fixed = GridCells.Fixed(if (availableSize.toDp() >= 600.dp) 12 else 6)
        return with(fixed) { density.calculateCrossAxisCellSizes(availableSize, spacing) }
    }
}

/**
 * Journal gallery rhythm: one picture across the page, then two side by side, then three (phones); on wide screens one
 * across, three, then four. Every row adds up to the full line, so nothing is left ragged.
 */
internal fun journalSpan(index: Int, line: Int): Int {
    val pattern = if (line >= 12) intArrayOf(12, 4, 4, 4, 3, 3, 3, 3) else intArrayOf(6, 3, 3, 2, 2, 2)
    return pattern[index % pattern.size].coerceAtMost(line)
}

private val JournalSerifSmall = androidx.compose.ui.text.TextStyle(fontFamily = com.dipash.app.core.design.SerifDisplay, fontSize = 18.sp, lineHeight = 22.sp)

/** "DISCOVER" and "Find your next obsession." in the display face, with the search field under them. */
@Composable
private fun JournalDiscoverHeader(search: @Composable () -> Unit) {
    val s = Dipash.spacing
    val c = MaterialTheme.colorScheme
    Column(Modifier.statusBarsPadding().padding(top = s.lg, bottom = s.sm).testTag("journalDiscover")) {
        Text("DISCOVER", style = com.dipash.app.core.design.components.JournalKicker, color = c.primary)
        Text("Find your next\nobsession.", style = MaterialTheme.typography.displaySmall, color = c.onBackground, modifier = Modifier.padding(top = 8.dp))
        Text(
            "A title, an actor or a director, or begin with a mood.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 18.dp),
        )
        search()
    }
}

/**
 * The six moods as a numbered list rather than coloured tiles. Each one opens the same mood catalogue as the Catalog
 * menu (its genres, good ratings only, nothing you've finished); tapping the one showing goes back to Popular.
 */
@Composable
private fun JournalMoods(state: DiscoverState, onCatalog: (CatalogChoice) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 26.dp).testTag("journalMoods")) {
        androidx.compose.material3.HorizontalDivider(color = c.outline, thickness = 0.5.dp)
        Text("TONIGHT I WANT", style = com.dipash.app.core.design.components.JournalKicker, color = c.primary, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
        Mood.entries.forEachIndexed { i, m ->
            val on = state.year == null && state.catalog.kind == "mood" && state.catalog.value == m.name
            Row(
                Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button) {
                    onCatalog(if (on) CatalogChoice.Popular else CatalogChoice("mood", m.name, m.title))
                }.padding(vertical = 9.dp).testTag("journalMood:${m.name}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text((i + 1).toString().padStart(2, '0'), style = JournalSerifSmall, color = c.primary, modifier = Modifier.width(38.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.title, style = MaterialTheme.typography.titleLarge, color = if (on) c.primary else c.onBackground)
                    Text(m.line, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                if (on) Text("SHOWING", style = com.dipash.app.core.design.components.JournalKicker, color = c.primary)
            }
        }
    }
}

/** One picture of the gallery: across the page it shows the wide artwork, the name and the first lines of its story. */
@Composable
private fun JournalTile(t: Title, onOpen: (Title) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 320.dp) PosterCard(t, onClick = { onOpen(t) })
        else {
            val c = MaterialTheme.colorScheme
            var menu by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().pressable({ onOpen(t) }) { menu = true }.padding(bottom = 6.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp))) {
                    com.dipash.app.core.design.components.Artwork(
                        t.background ?: t.poster, t.name, Modifier.fillMaxSize(), requestWidth = com.dipash.app.core.design.components.ImageUrls.BACKDROP,
                    )
                }
                com.dipash.app.core.design.components.journalMeta(t)?.let {
                    Text(it, style = com.dipash.app.core.design.components.JournalKicker.copy(fontSize = 10.sp), color = c.primary, modifier = Modifier.padding(top = 10.dp))
                }
                Text(t.name, style = MaterialTheme.typography.titleLarge, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                t.overview?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                }
            }
            com.dipash.app.core.design.components.TitleMenu(t, menu, { menu = false }, { onOpen(t) })
        }
    }
}

/** Search results in the journal: a small poster, the name in the display face, its meta and the start of its story. */
@Composable
private fun JournalResultList(title: String, items: List<Title>, onOpen: (Title) -> Unit) {
    val s = Dipash.spacing
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(bottom = s.xl).testTag("journalResults:$title")) {
        com.dipash.app.core.design.components.JournalHeading(title, "${items.size} ${if (items.size == 1) "match" else "matches"}", edge = s.screen)
        items.forEach { t ->
            Row(Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button) { onOpen(t) }.padding(horizontal = s.screen, vertical = 9.dp)) {
                Box(Modifier.width(64.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(4.dp))) {
                    com.dipash.app.core.design.components.Artwork(t.poster, t.name, Modifier.fillMaxSize(), requestWidth = com.dipash.app.core.design.components.ImageUrls.POSTER)
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(t.name, style = MaterialTheme.typography.titleLarge, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    com.dipash.app.core.design.components.journalMeta(t)?.let {
                        Text(it, style = com.dipash.app.core.design.components.JournalKicker.copy(fontSize = 10.sp), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                    t.overview?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = c.onBackground.copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
                    }
                }
            }
        }
    }
}
