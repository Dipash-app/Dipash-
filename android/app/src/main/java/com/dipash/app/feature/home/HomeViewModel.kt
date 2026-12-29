package com.dipash.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.metadata.Feed
import com.dipash.app.core.data.metadata.MetadataProvider
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.dipash.app.core.data.addons.AddonCatalog
import com.dipash.app.core.data.addons.AddonRepository
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.LocalDate
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.data.playback.NextUp
import com.dipash.app.core.model.Episode
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.feature.streams.StreamTarget
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.dipash.app.core.data.home.HomeLayout
import com.dipash.app.core.data.home.readyInfos
import com.dipash.app.core.data.home.readyRow

data class HomeFeeds(
    val loading: Boolean = true,
    val error: String? = null,
    val featured: List<Title> = emptyList(),
    val trendingMovies: List<Title> = emptyList(),
    val trendingSeries: List<Title> = emptyList(),
    val newReleases: List<Title> = emptyList(),
    val topRated: List<Title> = emptyList(),
    /**
     * The edition's day (the phone's local date) these rows, and the banner's first slide, were made for: the Journal's
     * masthead shows this date and number, so the date never changes without the film, or the film without the date.
     * Null: nothing to show yet.
     */
    val day: LocalDate? = null,
)

/** The next episode of a show the user is watching. */
data class UpNext(val show: Title, val episode: Episode, val target: StreamTarget)

/** "Because you watched …" row from TMDB recommendations. */
data class BecauseRow(val seed: String, val items: List<Title>, val heading: String = "Because you watched $seed")

/** A row from an installed add-on's catalog. */
data class AddonRow(val catalog: AddonCatalog, val items: List<Title>)

private val HIDDEN_ELSEWHERE = emptySet<String>()

fun AddonCatalog.rowInfo() = com.dipash.app.core.data.home.RowInfo(HomeLayout.addonId(key), name, addonName)
fun rowInfoOf(c: AddonCatalog) = c.rowInfo()

data class HomeUiState(
    val feeds: HomeFeeds = HomeFeeds(),
    val watchlist: List<Title> = emptyList(),
    val continueWatching: List<PlaybackEntry> = emptyList(),
    val addonRows: List<AddonRow> = emptyList(),
    val upNext: List<UpNext> = emptyList(),
    val because: List<BecauseRow> = emptyList(),
    /** Poster artwork for played titles, by IMDb id, taken from their metadata. */
    val posters: Map<String, String> = emptyMap(),
    /** Organise Home rows: the user's order, names and hidden rows. */
    val layout: HomeLayout = HomeLayout(),
    /** Every enabled add-on catalog, loaded or not (Organise Home rows lists hidden ones too). */
    val catalogs: List<AddonCatalog> = emptyList(),
    /** Your Year in Film: the year its Home card offers (December: this year; January: the one just ended), or null. */
    val yearCard: Int? = null,
    /** Ready-made rows the user added: what each has to show (absent: not asked for yet, i.e. not near the screen). */
    val ready: Map<String, com.dipash.app.core.data.home.ReadyState> = emptyMap(),
    /** One film tonight (in Tonight's pick's old place), or null when nothing fits. */
    val tonight: com.dipash.app.core.data.home.TonightFilm? = null,
) {
    /** The rows this Home can show ([tv]: the TV's), in the user's order, hidden ones included. */
    fun arranged(tv: Boolean): List<com.dipash.app.core.data.home.ArrangedRow> =
        layout.arrange(HomeLayout.builtIn(tv) + catalogs.filter { it.key !in HIDDEN_ELSEWHERE }.map { it.rowInfo() } + layout.readyInfos())

    /** The shown rows, in order. */
    fun order(tv: Boolean): List<com.dipash.app.core.data.home.ArrangedRow> = arranged(tv).filter { !it.hidden }

    /** A row's name as the user set it. */
    fun nameOf(id: String, fallback: String): String = layout.rows.firstOrNull { it.id == id }?.name?.takeIf { it.isNotBlank() } ?: fallback

    val watchlistIds: Set<String> = watchlist.mapTo(HashSet()) { it.id }
}

class HomeViewModel(
    private val metadata: MetadataProvider,
    private val library: LibraryRepository,
    private val playback: PlaybackRepository,
    private val addons: AddonRepository? = null,
    private val tmdb: Tmdb? = null,
    /** The last Home, shown at once on the next launch (null: nothing kept, e.g. in tests). */
    private val feedCache: HomeFeedCache? = null,
    /** How long the banner may wait for TMDB's trending titles before it settles on Cinemeta's. */
    private val trendingCapMs: Long = TRENDING_CAP_MS,
    /** Organise Home rows (Settings); hidden rows aren't fetched at all. */
    private val layoutFlow: kotlinx.coroutines.flow.Flow<HomeLayout> = kotlinx.coroutines.flow.flowOf(HomeLayout()),
    /** Your Year in Film's Home card (see [com.dipash.app.feature.memories.YearOffer]); worked out off the main thread. */
    private val yearCard: kotlinx.coroutines.flow.Flow<Int?> = kotlinx.coroutines.flow.flowOf(null),
    /** Ready-made rows (Organise Home rows), each loaded only once it's added and near the screen. */
    private val readyRows: com.dipash.app.core.data.home.ReadyRowsRepository? = null,
    private val today: () -> LocalDate = LocalDate::now,
    /** One film tonight's choice for the evening, kept on this device (null keeps it only while the app runs). */
    private val tonightStore: com.dipash.app.core.data.home.TonightStore = com.dipash.app.core.data.home.TonightStore(null),
    private val clock: () -> java.time.LocalDateTime = java.time.LocalDateTime::now,
    /** The Daily Edition's recent leads, kept on this device (null file: only while the app runs). */
    private val leadStore: DailyLeadStore = DailyLeadStore(null),
) : ViewModel() {
    /** The Daily Edition's lead history is written one write at a time, in order (an older one never wins). */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val leadWrites = kotlinx.coroutines.Dispatchers.IO.limitedParallelism(1)
    private val layout = MutableStateFlow(HomeLayout())
    private val catalogs = MutableStateFlow<List<AddonCatalog>>(emptyList())
    private val feeds = MutableStateFlow(HomeFeeds())
    private val addonRows = MutableStateFlow<List<AddonRow>>(emptyList())
    private val upNext = MutableStateFlow<List<UpNext>>(emptyList())
    private val because = MutableStateFlow<List<BecauseRow>>(emptyList())
    private val showCache = HashMap<String, TitleDetails>()
    /** TMDB scores for titles Cinemeta left unrated (only with a TMDB key). */
    private val ratings = MutableStateFlow<Map<String, Double>>(emptyMap())
    private val posters = MutableStateFlow<Map<String, String>>(emptyMap())
    private val ready = MutableStateFlow<Map<String, com.dipash.app.core.data.home.ReadyState>>(emptyMap())
    private val tonight = MutableStateFlow<com.dipash.app.core.data.home.TonightFilm?>(null)
    /** The evening's kept choice (read once from the store, then kept here). */
    private var tonightSaved: com.dipash.app.core.data.home.TonightSaved? = null
    private var tonightRead = false
    /** Done once the first choice was made (or found impossible): a banner built from the network waits for it. */
    private val tonightFirst = kotlinx.coroutines.CompletableDeferred<Unit>()
    /** What the choice is checked against: the lists, what's watched, and Home's top-rated row (for new users). */
    private var tonightFacts: TonightFacts? = null
    private class TonightFacts(
        val watchlist: List<Title>, val favourites: List<Title>, val finished: Set<String>, val inProgress: Set<String>,
        val topRated: List<Title>, val banner: Set<String>,
    )

    val state: StateFlow<HomeUiState> = combine(
        combine(feeds, library.watchlist, playback.continueWatching, addonRows) { f, w, c, a -> HomeUiState(f, w, c, a) },
        upNext, because, ratings, posters,
    ) { s, u, b, r, p -> s.copy(upNext = u, because = b, posters = p).withRatings(r) }
        .combine(combine(layout, catalogs) { l, c -> l to c }) { s, (l, c) ->
            // A hidden recommendation row is gone from every look (the Journal's shelf included).
            s.copy(layout = l, catalogs = c, because = s.because.filter { b ->
                !l.isHidden(if (b.heading == PICKED_HEADING) HomeLayout.PICKED else HomeLayout.BECAUSE)
            })
        }
        .combine(yearCard.onStart { emit(null) }) { s, y -> s.copy(yearCard = y?.takeIf { !s.layout.isHidden(HomeLayout.YEAR) }) }
        .combine(ready) { s, r -> s.copy(ready = r) }
        .combine(tonight) { s, t -> s.copy(tonight = t?.takeIf { !s.layout.isHidden(HomeLayout.PICK) }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        // One film tonight: from the lists on this device (no network call; Home never waits for it). Home's top-rated
        // row only matters to a new user with nothing in their lists, and is used once it has arrived.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val inProgress = playback.continueWatching.map { l -> l.map { it.key }.filterTo(HashSet()) { com.dipash.app.core.data.playback.filmKey(it) } }
            val home = feeds.map { it.topRated to it.featured.mapTo(HashSet()) { t -> t.id } }.distinctUntilChanged()
            combine(library.watchlist, library.favourites, playback.watchedFilms, inProgress, home) { w, f, d, p, (t, b) ->
                TonightFacts(w, f, d, p, t, b)
            }.collectLatest { facts -> tonightFacts = facts; updateTonight() }
        }
        // Covers for Continue Watching come from each title's metadata, the same source as every other row.
        viewModelScope.launch {
            playback.continueWatching.map { list -> list.mapNotNull { e -> e.imdbId?.let { it to (e.episode != null) } }.distinct() }
                .distinctUntilChanged()
                .collectLatest { ids ->
                    val missing = ids.filter { it.first !in posters.value }
                    val found = coroutineScope {
                        missing.map { (id, series) ->
                            async {
                                runCatching {
                                    if (series) showDetails(id).title.poster else metadata.details(TitleType.Movie, id).title.poster
                                }.getOrNull()?.let { id to it }
                            }
                        }.awaitAll()
                    }.filterNotNull()
                    if (found.isNotEmpty()) posters.value = posters.value + found
                }
        }
        // Fill in missing ratings whenever rows change (and once a TMDB key is added).
        viewModelScope.launch {
            combine(feeds, library.watchlist, addonRows, tmdb?.connected ?: kotlinx.coroutines.flow.flowOf(false)) { f, w, a, c ->
                if (!c) emptyList() else f.featured + f.trendingMovies + f.trendingSeries + f.newReleases + f.topRated + w + a.flatMap { it.items }
            }.collect { fillRatings(it) }
        }
        // Continue Series: for each show with history, the next unwatched episode (part-watched ones are in Continue Watching).
        viewModelScope.launch {
            playback.episodes.distinctUntilChanged().collectLatest { entries ->
                val byShow = entries.groupBy { it.imdbId }.filterKeys { it != null }.entries.take(MAX_SHOWS)
                val picks = coroutineScope {
                    byShow.map { (imdb, list) ->
                        async {
                            val d = runCatching { showDetails(imdb!!) }.getOrNull() ?: return@async null
                            val pick = NextUp.pick(d.episodes, list, requireStarted = true) ?: return@async null
                            if (pick.resume) null else UpNext(d.title, pick.episode, StreamTarget.forEpisode(d.title, pick.episode, d.episodes))
                        }
                    }.awaitAll()
                }
                upNext.value = picks.filterNotNull()
            }
        }
        // Because you watched: TMDB recommendations for the latest titles watched or saved (only with a key).
        tmdb?.let { api ->
            viewModelScope.launch {
                combine(api.connected, playback.recent, library.watchlist, layout) { c, r, w, l -> Triple(c && !(l.isHidden(HomeLayout.PICKED) && l.isHidden(HomeLayout.BECAUSE)), r, w) }
                    .map { (c, r, w) -> if (!c) emptyList() else seeds(r, w) }
                    .distinctUntilChanged()
                    .collectLatest { seeds ->
                        val rows = coroutineScope {
                            seeds.map { (type, id, name) -> async { runCatching { BecauseRow(name, api.recommendationsFor(type, id)) }.getOrNull() } }.awaitAll()
                        }
                        val found = rows.filterNotNull()
                        val picks = picksFor(found)
                        val seen = picks.mapTo(HashSet()) { it.id }
                        val rest = found.map { r -> r.copy(items = r.items.filter { seen.add(it.id) }) }.filter { it.items.size >= 4 }
                        because.value = (if (picks.size >= 4) listOf(BecauseRow("", picks, heading = PICKED_HEADING)) else emptyList()) + rest
                    }
            }
        }
    }

    private fun HomeUiState.withRatings(r: Map<String, Double>): HomeUiState {
        if (r.isEmpty()) return this
        fun List<Title>.fill() = map { t -> if (t.rating == null) r[t.id]?.let { t.copy(rating = it) } ?: t else t }
        val f = feeds
        return copy(
            feeds = f.copy(
                featured = f.featured.fill(),
                trendingMovies = f.trendingMovies.fill(), trendingSeries = f.trendingSeries.fill(),
                newReleases = f.newReleases.fill(), topRated = f.topRated.fill(),
            ),
            watchlist = watchlist.fill(),
            addonRows = addonRows.map { it.copy(items = it.items.fill()) },
        )
    }

    /** Looks up TMDB scores for unrated IMDb titles on screen, a few at a time. */
    private fun fillRatings(titles: List<Title>) {
        val api = tmdb?.takeIf { it.isConnected } ?: return
        val missing = titles.filter { it.rating == null && it.id.startsWith("tt") && it.id !in ratings.value }.distinctBy { it.id }.take(80)
        if (missing.isEmpty()) return
        viewModelScope.launch {
            val gate = Semaphore(6)
            val found = coroutineScope {
                missing.map { t -> async { gate.withPermit { runCatching { api.rating(t.type, t.id) }.getOrNull()?.let { t.id to it } } } }.awaitAll()
            }.filterNotNull()
            if (found.isNotEmpty()) ratings.value = ratings.value + found
        }
    }

    private suspend fun showDetails(imdb: String): TitleDetails =
        synchronized(showCache) { showCache[imdb] } ?: metadata.details(TitleType.Series, imdb).also { synchronized(showCache) { showCache[imdb] = it } }

    /** Up to three distinct titles: the two most recently played, then the newest watchlist entry. */
    private fun seeds(recent: List<PlaybackEntry>, watchlist: List<Title>): List<Triple<TitleType, String, String>> {
        val out = LinkedHashMap<String, Triple<TitleType, String, String>>()
        recent.forEach { e ->
            val id = e.imdbId ?: return@forEach
            if (out.size < 3 && id !in out) out[id] = Triple(if (e.episode != null) TitleType.Series else TitleType.Movie, id, e.displayName)
        }
        watchlist.filter { it.id.startsWith("tt") && it.id !in out }.take(2).forEach { out[it.id] = Triple(it.type, it.id, it.name) }
        return out.values.toList()
    }

    /** Chooses (or keeps) tonight's film from the latest facts, and keeps the choice for the evening. */
    private fun updateTonight(change: ((com.dipash.app.core.data.home.TonightSaved) -> com.dipash.app.core.data.home.TonightSaved?)? = null) = synchronized(tonight) {
        val facts = tonightFacts ?: return
        if (!tonightRead) { tonightSaved = tonightStore.read(); tonightRead = true }
        val T = com.dipash.app.core.data.home.Tonight
        val wl = facts.watchlist.mapTo(HashSet()) { it.id }
        val fav = facts.favourites.mapTo(HashSet()) { it.id }
        val ok = { c: com.dipash.app.core.data.home.TonightCandidate -> T.stillTrue(c, wl, fav, facts.finished) }
        // A new choice leaves out films part-watched (they're in Continue watching, not "not watched yet") and the
        // banner's films (so the same film isn't twice at the top). A choice already made stays all evening, even
        // once the user starts watching it.
        val cands = T.candidates(facts.watchlist, facts.favourites, facts.finished + facts.inProgress, facts.topRated)
            .filter { it.title.id !in facts.banner }
        var next = T.choose(tonightSaved, cands, T.evening(clock()), ok) { it.title.id !in facts.inProgress }
        if (change != null && next != null) next = change(next)?.let { T.choose(it, emptyList(), it.evening, ok) } ?: next
        if (next != tonightSaved) { tonightSaved = next; next?.let { tonightStore.write(it) } }
        tonight.value = next?.let { T.film(it) }
        tonightFirst.complete(Unit); Unit
    }

    /**
     * A banner built from fresh rows (after the network answered) first lets tonight's film be chosen, from the lists
     * on this device: a local read, bounded, so the two never pick the same film at once. The saved Home never waits.
     */
    private suspend fun tonightKnown() { kotlinx.coroutines.withTimeoutOrNull(TONIGHT_WAIT_MS) { tonightFirst.await() } }

    /**
     * Films a newly built banner leaves out: tonight's film (so it isn't twice at the top). Only a banner still to be
     * drawn leaves it out; the slide already on screen is never pulled away (no jump).
     */
    private fun notInBanner(): Set<String> = if (layout.value.isHidden(HomeLayout.PICK)) emptySet() else setOfNotNull(tonight.value?.title?.id)

    /** Home is back in front (or refreshed): a new evening may have begun while the app stayed open. */
    fun recheckTonight() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) { updateTonight() }
    }

    /**
     * Home is back in front. Left open (or in memory) past midnight, the page turns to the new day's edition: its new
     * lead and its date together, chosen from what is on screen (so it works offline too), then rows load again quietly.
     */
    fun onResume() {
        recheckTonight()
        viewModelScope.launch {
            val day = today()
            val shown = feeds.value.day ?: return@launch
            if (shown == day) return@launch
            turnTheDay(day, finishedSoon())
            refresh()
        }
    }

    /** "Another": the next of the evening's few others (the button is gone when none is left). */
    fun anotherTonight() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) { updateTonight { com.dipash.app.core.data.home.Tonight.another(it) } }
    }

    /**
     * A ready-made row's place on Home was composed (it's on or near the screen): load it once, from the phone's copy
     * when it's under a day old. Rows never added, or hidden, are never asked for.
     */
    fun needReady(id: String) {
        val repo = readyRows ?: return
        val row = layout.value.readyRow(id) ?: return
        if (ready.value[id] != null) return
        val country = com.dipash.app.core.data.home.ReadyRows.countryOf(layout.value)
        ready.update { it + (id to com.dipash.app.core.data.home.ReadyState.Loading) }
        viewModelScope.launch {
            val r = runCatching { repo.load(row, country) }.getOrDefault(com.dipash.app.core.data.home.ReadyState.Unavailable)
            // A country changed while it loaded: this answer is for the old one, so it's simply ignored. The change
            // already cleared the row, which asks again for the new country; this must not touch that answer.
            if (id == com.dipash.app.core.data.home.ReadyRows.REGION && com.dipash.app.core.data.home.ReadyRows.countryOf(layout.value) != country) return@launch
            ready.update { it + (id to r) }
        }
    }

    /**
     * After a key is added, the network comes back, or a refresh: forget rows that couldn't load or needed a key, so
     * the ones on screen ask again. Rows still loading keep their one request.
     */
    fun retryReady() {
        ready.update { com.dipash.app.core.data.home.ReadyRows.keepOnRetry(it) }
    }

    companion object {
        /** Add-on rows loaded at most: the first ones the user shows (Organise Home rows decides which). */
        const val MAX_ADDON_ROWS = 12
        const val PICKED_HEADING = "Picked for you"
        /** Rows whose catalogue isn't fetched while hidden. */
        private val SLOT_ROWS = listOf(HomeLayout.NEW, HomeLayout.TOP, HomeLayout.PICK)

        /** The add-on catalogs to load: shown ones, in the user's order, up to [MAX_ADDON_ROWS]. Hidden ones never load. */
        fun catalogsToLoad(all: List<AddonCatalog>, layout: HomeLayout, tv: Boolean = false): List<AddonCatalog> {
            val byId = all.associateBy { HomeLayout.addonId(it.key) }
            return layout.shown(HomeLayout.builtIn(tv) + all.map { it.rowInfo() }).mapNotNull { byId[it] }.take(MAX_ADDON_ROWS)
        }
        private const val MAX_SHOWS = 10
        const val TRENDING_CAP_MS = 1_500L
        /** How long a banner built from fresh rows lets One film tonight be chosen first (a local read; usually instant). */
        const val TONIGHT_WAIT_MS = 300L

        /**
         * "Picked for you": titles recommended for more than one of the things you watched or saved, the most
         * shared first, then by how high they ranked. Titles you've seeded from are left out.
         */
        fun picksFor(rows: List<BecauseRow>): List<Title> {
            if (rows.size < 2) return emptyList()
            val score = LinkedHashMap<String, Pair<Title, Double>>()
            rows.forEach { r ->
                r.items.forEachIndexed { rank, t ->
                    val (title, sc) = score[t.id] ?: (t to 0.0)
                    score[t.id] = title to (sc + 1.0 + (20 - rank).coerceAtLeast(0) / 40.0)
                }
            }
            val seedNames = rows.map { it.seed }.toSet()
            return score.values.filter { it.second >= 2.0 && it.first.name !in seedNames }.sortedByDescending { it.second }.map { it.first }.take(20)
        }
    }

    init {
        // Add-on rows follow the installed/enabled add-ons; each row loads on its own and empty ones are hidden.
        addons?.let { repo ->
            viewModelScope.launch {
                // Rows already loaded are kept when only the order or names change (no fetching again).
                // Only successes are kept: a failed fetch is tried again next time, and a fetch cut short by a layout
                // change (collectLatest) is cancelled, not stored as empty.
                val loadedRows = java.util.concurrent.ConcurrentHashMap<String, AddonRow>()
                repo.catalogs.distinctUntilChanged().onEach { catalogs.value = it }
                    .combine(layout) { all, l -> catalogsToLoad(all, l) }
                    .distinctUntilChanged()
                    .collectLatest { wanted ->
                        val loaded = coroutineScope {
                            wanted.map { c -> async { loadedRows[c.key] ?: loadRow(repo, c)?.also { loadedRows[c.key] = it } } }.awaitAll()
                        }
                        addonRows.value = loaded.filterNotNull().filter { it.items.isNotEmpty() }
                    }
            }
        }
    }

    /** One add-on row, or null if the add-on failed; cancellation is passed on, never swallowed. */
    private suspend fun loadRow(repo: com.dipash.app.core.data.addons.AddonRepository, c: AddonCatalog): AddonRow? =
        try { AddonRow(c, repo.catalogPage(c, 0)) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { null }

    init {
        // The layout first (a stored setting, read at once), then Home loads without the rows the user hid.
        viewModelScope.launch {
            var first = true
            layoutFlow.distinctUntilChanged().collect { l ->
                val before = layout.value
                layout.value = l
                // Another country picked for "Popular films from…": its titles are another country's, so ask again.
                if (com.dipash.app.core.data.home.ReadyRows.countryOf(before) != com.dipash.app.core.data.home.ReadyRows.countryOf(l)) {
                    ready.update { it - com.dipash.app.core.data.home.ReadyRows.REGION }
                }
                if (first) { first = false; start() }
                // A catalogue that was hidden (and so never fetched) is shown again: load Home again, quietly.
                else if (SLOT_ROWS.any { row -> before.isHidden(row) && !l.isHidden(row) }) refresh()
            }
        }
    }

    /** Home's five catalogues, by where they go. Popular first: they are the top of the page and the banner. */
    private enum class Slot { Movies, Series, Fresh, Top }

    /** One load's rows as they arrive (main thread only); null: not arrived yet (or failed). */
    private class Rows {
        val got = HashMap<Slot, List<Title>?>()
        fun settled(slot: Slot) = slot in got
        operator fun get(slot: Slot): List<Title>? = got[slot]
    }

    /** The saved Home from the last launch, shown until fresh rows replace it; null when there is none. */
    private var saved: HomeFeeds? = null

    /** The Daily Edition's recent leads (read once off the main thread, then kept here; main thread only). */
    private var leadHistory: List<Lead>? = null

    private suspend fun leads(): List<Lead> =
        leadHistory ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { leadStore.read() }.also { leadHistory = it }

    /** Remembers [id] as [day]'s lead (on this device), unless it already is. */
    private suspend fun keepLead(day: Long, id: String) {
        val history = leads()
        if (DailyLead.of(history, day) == id) return
        val next = DailyLead.record(history, day, id)
        leadHistory = next
        viewModelScope.launch(leadWrites) { leadStore.write(next) }
    }

    /** Films finished, for choosing a lead before anything is drawn: a local read, bounded (empty if it's slow). */
    private suspend fun finishedSoon(): Set<String> =
        kotlinx.coroutines.withTimeoutOrNull(TONIGHT_WAIT_MS) { finishedFilms() }.orEmpty()

    private suspend fun finishedFilms(): Set<String> =
        runCatching { playback.portable() }.getOrDefault(emptyList()).filter { it.finished && ':' !in it.key }.map { it.key }.toSet()

    /**
     * [f] (made for [fromDay], an epoch day) as [day]'s edition. Its lead is [day]'s lead if one was already chosen and
     * is here; else, made for that same day, its first slide stays; else (made on an earlier day, or a later one after
     * the clock went back) a new lead from its banner's other titles (then its popular rows), skipping recent leads.
     * Titles in [exclude] (finished, tonight's film) never lead. The choice is remembered for the rest of the day.
     */
    private suspend fun forToday(f: HomeFeeds, fromDay: Long?, day: LocalDate, exclude: Set<String>): HomeFeeds {
        val d = day.toEpochDay()
        val history = leads()
        val banner = f.featured
        val more = f.trendingMovies + f.trendingSeries
        fun ok(t: Title) = t.background != null && t.id !in exclude
        val lead = DailyLead.of(history, d)?.let { id -> (banner + more).firstOrNull { it.id == id && ok(it) } }
            ?: banner.firstOrNull()?.takeIf { fromDay == d && ok(it) }
            ?: DailyLead.choose(listOf(banner.drop(1), more), banner, history, d, exclude)
            ?: return f.copy(day = day)
        keepLead(d, lead.id)
        return f.copy(
            day = day, featured = DailyLead.lead(banner, lead),
            trendingMovies = f.trendingMovies.filter { it.id != lead.id }, trendingSeries = f.trendingSeries.filter { it.id != lead.id },
        )
    }

    /** What's on screen (and the saved copy still waiting under it), made for another day, becomes [day]'s edition. */
    private suspend fun turnTheDay(day: LocalDate, exclude: Set<String>) {
        leads() // read first, so what's on screen is taken as it is now
        val shown = feeds.value
        if (shown.hasRows && shown.day != null && shown.day != day) feeds.value = forToday(shown, shown.day.toEpochDay(), day, exclude + notInBanner())
        saved?.let { s -> if (s.day != day) saved = forToday(s, s.day?.toEpochDay(), day, exclude + notInBanner()) }
    }
    private var loadJob: kotlinx.coroutines.Job? = null

    private fun start() {
        loadJob = viewModelScope.launch {
            // The saved copy and the catalogues are asked for at once; the copy (a small local file) wins easily.
            val savedRead = async(kotlinx.coroutines.Dispatchers.IO) { feedCache?.let { runCatching { it.read() }.getOrNull() } }
            loadFresh(savedRead)
        }
    }

    /**
     * Loads Home again. Rows already on screen stay until fresh ones replace them (a quiet refresh); with nothing to
     * show yet (first run, or after an error) the placeholders return.
     */
    fun refresh() {
        retryReady()
        recheckTonight()
        loadJob?.cancel()
        val shown = feeds.value
        feeds.value = if (shown.hasRows) shown.copy(loading = false, error = null) else HomeFeeds(loading = true)
        loadJob = viewModelScope.launch { loadFresh(null) }
    }

    /**
     * Each catalogue's row is shown as soon as it arrives, instead of waiting for all five. The banner comes from
     * Cinemeta's popular rows at once; TMDB's trending titles (with a key, asked at the very start) join it only if
     * they are ready within [trendingCapMs] of the banner appearing, and the slide on screen is kept, so nothing
     * jumps under the user. When everything has settled, the result is saved for the next launch.
     */
    private suspend fun loadFresh(savedRead: kotlinx.coroutines.Deferred<HomeFeedCache.Saved?>?) = coroutineScope {
        val day = today()
        val api = tmdb?.takeIf { it.isConnected }
        val trending = async { if (api == null) null else coroutineScope {
            val m = async { runCatching { api.trending(TitleType.Movie) }.getOrNull().orEmpty() }
            val s = async { runCatching { api.trending(TitleType.Series) }.getOrNull().orEmpty() }
            m.await() to s.await()
        } }
        val finished = async { finishedFilms() }
        val feedsFor = mapOf(
            Slot.Movies to Feed.Popular(TitleType.Movie), Slot.Series to Feed.Popular(TitleType.Series),
            Slot.Fresh to Feed.Year(TitleType.Movie, day.year), Slot.Top to Feed.TopRated(TitleType.Movie),
        )
        // Rows the user hid aren't fetched (the banner's popular rows always are; One film tonight falls back on the
        // top-rated films for a user with nothing in their lists).
        val l = layout.value
        val skip = buildSet {
            if (l.isHidden(HomeLayout.NEW)) add(Slot.Fresh)
            if (l.isHidden(HomeLayout.TOP) && l.isHidden(HomeLayout.PICK)) add(Slot.Top)
        }
        val pending = feedsFor.filterKeys { it !in skip }.mapValues { (_, feed) -> async { load(feed) } }

        // A refresh on a new day (or left open past midnight): the page turns to today's edition before new rows land.
        if (savedRead == null) turnTheDay(day, kotlinx.coroutines.withTimeoutOrNull(TONIGHT_WAIT_MS) { finished.await() }.orEmpty())
        // The saved copy first, if nothing newer is on screen.
        savedRead?.await()?.let { copy ->
            // Before it's drawn: tonight's film isn't also a banner slide, and a copy from another day gets today's lead
            // (so the Daily Edition changes every day, and nothing is swapped under the user).
            val out = notInBanner()
            val exclude = kotlinx.coroutines.withTimeoutOrNull(TONIGHT_WAIT_MS) { finished.await() }.orEmpty() + out
            val shown = forToday(copy.feeds.let { f -> f.copy(featured = f.featured.filter { it.id !in out }) }, copy.day, day, exclude)
            saved = shown
            if (!feeds.value.hasRows) feeds.value = shown
        }
        // What stays on screen until each fresh row replaces it: the saved copy, or (a refresh) the rows shown now.
        val base = saved ?: feeds.value.takeIf { it.hasRows }
        val rows = Rows()
        skip.forEach { rows.got[it] = emptyList() }
        var hero: List<Title>? = null

        fun publish(loading: Boolean) {
            val h = hero ?: base?.featured.orEmpty()
            val ids = h.mapTo(HashSet()) { it.id }
            feeds.value = HomeFeeds(
                loading = loading && base == null,
                featured = h,
                trendingMovies = (rows[Slot.Movies] ?: base?.trendingMovies.orEmpty()).filter { it.id !in ids },
                trendingSeries = (rows[Slot.Series] ?: base?.trendingSeries.orEmpty()).filter { it.id !in ids },
                newReleases = rows[Slot.Fresh] ?: base?.newReleases.orEmpty(),
                topRated = rows[Slot.Top] ?: base?.topRated.orEmpty(),
                day = day,
            )
        }

        /**
         * A banner made from fresh titles ([next]) with today's lead first: the slide on screen when it is today's (so
         * nothing jumps), else today's lead already chosen (if it's here), else the first title not led recently.
         */
        suspend fun withLead(next: List<Title>): List<Title> {
            val d = day.toEpochDay()
            val fin = finished.await()
            val shown = feeds.value
            val first = shown.featured.firstOrNull()
            val out = if (first != null && shown.day == day) HeroLogic.keepFirst(first, next, fin)
            else {
                val history = leads()
                val exclude = fin + notInBanner()
                val more = rows[Slot.Movies].orEmpty() + rows[Slot.Series].orEmpty()
                val lead = DailyLead.of(history, d)?.let { id -> (next + more).firstOrNull { it.id == id && it.background != null && it.id !in exclude } }
                    ?: DailyLead.choose(listOf(next), next, history, d, exclude)
                if (lead == null) next else DailyLead.lead(next, lead)
            }
            out.firstOrNull()?.let { keepLead(d, it.id) }
            return out
        }

        suspend fun cinemetaHero(): List<Title> = tonightKnown().let { withLead(
            HeroLogic.pick(rows[Slot.Movies].orEmpty(), rows[Slot.Series].orEmpty(), rows[Slot.Fresh].orEmpty(), null, null, finished.await() + notInBanner(), day, openSeed) { _, _ -> null },
        ) }

        var upgrade: kotlinx.coroutines.Job? = null
        // Rows land in the order they arrive (each catalogue is its own request).
        val order = kotlinx.coroutines.channels.Channel<Slot>(Slot.entries.size)

        pending.forEach { (slot, d) -> launch { d.join(); order.send(slot) } }
        repeat(pending.size) {
            val slot = order.receive()
            rows.got[slot] = pending.getValue(slot).await()
            if (hero == null && rows.settled(Slot.Movies) && rows.settled(Slot.Series) && (rows[Slot.Movies] != null || rows[Slot.Series] != null)) {
                // The banner at once from Cinemeta; never waiting on TMDB.
                hero = cinemetaHero()
                if (api != null) upgrade = launch {
                    // TMDB's trending titles (asked at the start) join within the cap, the slide on screen kept.
                    val better = kotlinx.coroutines.withTimeoutOrNull(trendingCapMs) { trending.await()?.let { withTrending(it, rows, finished.await() + notInBanner(), day) } }
                    if (!better.isNullOrEmpty()) {
                        hero = withLead(better)
                        publish(loading = feeds.value.loading)
                    }
                }
            }
            publish(loading = it < pending.size - 1)
        }
        upgrade?.join()
        trending.cancel()

        if (Slot.entries.all { rows[it].isNullOrEmpty() }) {
            // Nothing arrived: keep the saved Home if there is one, or say what's wrong.
            feeds.value = base?.copy(loading = false, error = null)
                ?: HomeFeeds(loading = false, error = "Check your internet connection and try again.")
            return@coroutineScope
        }
        if (hero.isNullOrEmpty()) { hero = cinemetaHero(); publish(loading = false) }
        val result = feeds.value
        saved = null
        feedCache?.let { c -> launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { c.write(result, day.toEpochDay()) } } }
    }

    /** The banner with TMDB's trending titles mixed in (their IMDb ids looked up), or null if none could be used. */
    private suspend fun withTrending(t: Pair<List<Title>, List<Title>>, rows: Rows, finished: Set<String>, day: LocalDate): List<Title>? {
        val api = tmdb ?: return null
        return HeroLogic.pick(rows[Slot.Movies].orEmpty(), rows[Slot.Series].orEmpty(), rows[Slot.Fresh].orEmpty(), t.first, t.second, finished, day, openSeed) { type, id ->
            runCatching { api.imdbId(type, id) }.getOrNull()
        }.takeIf { it.isNotEmpty() }
    }

    /** Changes the carousel's order each time the app opens; which titles it holds changes once a day. */
    private val openSeed = System.nanoTime()

    fun toggleWatchlist(title: Title) { viewModelScope.launch { library.toggleWatchlist(title) } }

    private suspend fun load(feed: Feed): List<Title>? = runCatching { metadata.feed(feed) }.getOrNull()
}

/** The banner, apart from where its titles come from, so it is tested directly. */
object HeroLogic {
    /**
     * The banner from Cinemeta's popular rows and new films, with TMDB's trending titles first when given ([trendM],
     * [trendS]). Trending titles carry TMDB ids: [imdbOf] finds their IMDb ids, so streams, logos and the page all
     * work; those it can't are left out. Films you've finished are left out.
     */
    suspend fun pick(
        movies: List<Title>, series: List<Title>, fresh: List<Title>, trendM: List<Title>?, trendS: List<Title>?,
        finished: Set<String>, day: LocalDate, seed: Long, imdbOf: suspend (TitleType, Int) -> String?,
    ): List<Title> = coroutineScope {
        val picks = HeroPicker.pick(
            movies = trendM.orEmpty() + movies + fresh.take(10), series = trendS.orEmpty() + series,
            exclude = finished, day = day.toEpochDay(), seed = seed, count = HeroPicker.COUNT + 3,
        )
        picks.map { t ->
            async {
                val (type, id) = Tmdb.parseTitleId(t.id) ?: return@async t
                val imdb = imdbOf(type, id) ?: return@async null
                t.copy(id = imdb, logo = "https://images.metahub.space/logo/medium/$imdb/img")
            }
        }.awaitAll().filterNotNull().filter { it.id !in finished }.distinctBy { it.id }.take(HeroPicker.COUNT)
    }

    /** Keeps the slide already on screen ([first]) where it is, so a newer banner never swaps it under the user. */
    fun keepFirst(first: Title?, next: List<Title>, finished: Set<String>): List<Title> =
        if (first == null || first.id in finished || next.isEmpty()) next
        else listOf(first) + next.filter { it.id != first.id }.take(HeroPicker.COUNT - 1)
}

/**
 * Chooses the home carousel: films and series that have wide artwork, from the top of each list, a different set every
 * day ([day] seeds the pick) and in a new order every time the app opens ([seed]). Pure, so it is tested directly.
 */
object HeroPicker {
    const val COUNT = 7
    private const val SERIES = 2

    fun pick(movies: List<Title>, series: List<Title>, exclude: Set<String>, day: Long, seed: Long, count: Int = COUNT): List<Title> {
        fun List<Title>.eligible(top: Int) = filter { it.background != null && it.id !in exclude }.distinctBy { it.id }.take(top)
        val m = movies.eligible(30).shuffled(kotlin.random.Random(day))
        val s = series.eligible(15).shuffled(kotlin.random.Random(day * 31 + 7))
        val wantSeries = minOf(SERIES, s.size)
        val chosen = (s.take(wantSeries) + m.take(count - wantSeries)).let { c ->
            // Not enough films: fill from series (and the other way round).
            c + (s.drop(wantSeries) + m.drop(count - wantSeries)).take((count - c.size).coerceAtLeast(0))
        }.distinctBy { it.id }
        return chosen.shuffled(kotlin.random.Random(seed))
    }
}
