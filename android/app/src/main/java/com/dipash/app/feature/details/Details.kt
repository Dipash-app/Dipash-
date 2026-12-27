package com.dipash.app.feature.details

import coil3.request.allowHardware
import coil3.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.toArgb
import com.dipash.app.core.design.components.menuKey
import androidx.compose.ui.platform.testTag
import com.dipash.app.core.design.components.initialFocus
import com.dipash.app.core.design.components.focusRing
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.design.components.focusRow
import com.dipash.app.core.data.metadata.ExternalRating
import com.dipash.app.core.data.metadata.MdbList
import com.dipash.app.core.data.metadata.RatingSource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import com.dipash.app.core.design.components.AmbientGlow
import com.dipash.app.core.design.components.fadeOutBottom
import com.dipash.app.core.design.components.rememberArtworkGlow
import com.dipash.app.core.design.components.barColor
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.heightIn
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import com.dipash.app.core.data.metadata.SeasonInfo
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.data.metadata.TmdbExtras
import com.dipash.app.core.data.playback.NextUp
import com.dipash.app.core.data.playback.PlaybackRepository


import com.dipash.app.core.design.components.PosterRow
import com.dipash.app.core.design.components.pressable
import com.dipash.app.core.design.components.SectionHeader
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.dipash.app.R
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.dipash.app.feature.home.RoundIcon
import com.dipash.app.core.design.components.sharedArt
import com.dipash.app.core.design.components.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import com.dipash.app.core.design.components.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import com.dipash.app.core.design.components.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dipash.app.core.data.addons.AddonRepository
import com.dipash.app.core.data.library.LibraryEntry
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.metadata.MetadataProvider
import com.dipash.app.core.design.Dipash
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.ErrorState
import com.dipash.app.core.design.components.Pill
import com.dipash.app.core.design.components.Shimmer
import com.dipash.app.core.model.Episode
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HeroLogo
import com.dipash.app.feature.streams.StreamTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.onFocusChanged

data class DetailsState(
    val loading: Boolean = true,
    val error: String? = null,
    val details: TitleDetails? = null,
    val entry: LibraryEntry? = null,
    /** Cast photos, recommendations, collection and season info: only with a TMDB key. */
    val extras: TmdbExtras? = null,
    /** Episodes (season to number) watched to the end or marked watched. */
    val watched: Set<Pair<Int, Int>> = emptySet(),
    /** What the main button plays: resume, next or first episode. */
    val nextUp: NextUp.Pick? = null,
    /** Scores from rating sites via MDBList (only with a key). */
    val ratings: List<ExternalRating> = emptyList(),
    /** The film's franchise in release order with what's been watched (TMDB collection). */
    val universe: com.dipash.app.feature.universe.Universe? = null,
    /** Batch E: Connections (fetched only when the user taps "Show connections"). */
    val connections: ConnectionsUi = ConnectionsUi(),
    /** Batch E: "How are these two connected?". */
    val link: LinkUi = LinkUi(),
    /** Batch E: Déjà vu, "Why you might like it" (only with real keyword overlap). */
    val why: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DetailsViewModel(
    private val metadata: MetadataProvider,
    private val library: LibraryRepository,
    private val type: TitleType,
    private val id: String,
    private val addons: AddonRepository? = null,
    private val tmdb: Tmdb? = null,
    private val playback: PlaybackRepository? = null,
    private val mdbList: MdbList? = null,
    private val traktSync: com.dipash.app.core.data.sync.TraktSync? = null,
    private val wikidata: com.dipash.app.core.data.metadata.Wikidata? = null,
    private val keywords: com.dipash.app.core.data.metadata.KeywordStore? = null,
) : ViewModel() {
    private val loaded = MutableStateFlow(DetailsState())
    /** Ids from TMDB ("tmdb:movie:603") become IMDb ids once resolved, so library and playback use one key. */
    private val resolvedId = MutableStateFlow(id)
    private val history = resolvedId.flatMapLatest { rid ->
        if (playback != null && type == TitleType.Series && rid.startsWith("tt")) playback.forShow(rid) else flowOf(emptyList())
    }
    val state: StateFlow<DetailsState> = combine(loaded, resolvedId.flatMapLatest { library.state(it) }, history) { s, e, h ->
        val episodes = s.details?.episodes.orEmpty()
        s.copy(entry = e, watched = NextUp.watched(h), nextUp = if (episodes.isEmpty()) null else NextUp.pick(episodes, h))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailsState())

    init { load() }

    fun load() {
        loaded.value = DetailsState(loading = true)
        viewModelScope.launch {
            // Ratings don't wait for the details: with an IMDb id they're asked at the same moment.
            var ratings: List<ExternalRating>? = null
            val early = if (resolvedId.value.startsWith("tt")) launch {
                ratings = fetchRatings()
                if (!loaded.value.loading) loaded.value = loaded.value.copy(ratings = ratings.orEmpty())
            } else null
            val details = try {
                fetch()
            } catch (e: Exception) {
                early?.cancel()
                loaded.value = DetailsState(loading = false, error = e.message ?: "Network error"); return@launch
            }
            loaded.value = DetailsState(loading = false, details = details, ratings = ratings.orEmpty())
            coroutineScope {
                if (early == null) launch { loadRatings() }
                loadExtras(details)
            }
        }
    }

    private suspend fun loadRatings() {
        val list = fetchRatings() ?: return
        loaded.value = loaded.value.copy(ratings = list)
    }

    private suspend fun fetchRatings(): List<ExternalRating>? {
        val api = mdbList?.takeIf { it.isConnected } ?: return null
        val rid = resolvedId.value.takeIf { it.startsWith("tt") } ?: return null
        return runCatching { api.ratings(type, rid) }.getOrDefault(emptyList())
    }

    /** Cinemeta knows IMDb ids; titles from add-on catalogs (e.g. kitsu:…) get details from the add-on itself. */
    private suspend fun fetch(): TitleDetails {
        Tmdb.parseTitleId(id)?.let { (t, tmdbId) ->
            val api = tmdb ?: throw IllegalStateException("Add your TMDB key in Settings → Metadata to open this title")
            val imdb = runCatching { api.imdbId(t, tmdbId) }.getOrNull()
            if (imdb == null) return api.details(t, tmdbId)
            resolvedId.value = imdb
            return try { metadata.details(type, imdb) } catch (e: Exception) { api.details(t, tmdbId) }
        }
        if (id.startsWith("tt")) {
            return try { metadata.details(type, id) } catch (e: Exception) { addons?.details(type, id) ?: throw e }
        }
        return addons?.details(type, id) ?: throw IllegalStateException("None of your add-ons provides details for this title")
    }

    /** With a TMDB key: cast, recommendations, collection, and episode pictures/descriptions Cinemeta lacks. */
    private suspend fun loadExtras(details: TitleDetails) {
        val api = tmdb?.takeIf { it.isConnected } ?: return
        val rid = resolvedId.value
        val tmdbId = Tmdb.parseTitleId(id)?.second ?: (if (rid.startsWith("tt")) runCatching { api.findByImdb(type, rid) }.getOrNull() else null) ?: return
        val extras = runCatching { api.extras(type, tmdbId) }.getOrNull() ?: return
        loaded.value = loaded.value.copy(extras = extras)
        viewModelScope.launch { fillPhotos(extras) }
        viewModelScope.launch { loadWhy(extras) }
        extras.collection?.takeIf { it.parts.size > 1 && type == TitleType.Movie }?.let { col ->
            // Shown at once in release order; watched ticks follow once each film's IMDb id is known.
            val current = setOf(Tmdb.tmdbTitleId(TitleType.Movie, tmdbId), rid)
            val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            loaded.value = loaded.value.copy(universe = com.dipash.app.feature.universe.Universe.build(col, emptyMap(), emptySet(), current, year))
            viewModelScope.launch { loadUniverse(api, col, current, year) }
        }
        if (type != TitleType.Series || details.episodes.isEmpty()) return
        val seasons = details.episodes.map { it.season }.distinct().filter { it > 0 }.take(40)
        val fromTmdb = coroutineScope { seasons.map { n -> async { runCatching { api.season(tmdbId, n) }.getOrDefault(emptyList()) } }.awaitAll() }
            .flatten().associateBy { it.season to it.number }
        if (fromTmdb.isEmpty()) return
        val merged = details.episodes.map { e ->
            val t = fromTmdb[e.season to e.number] ?: return@map e
            e.copy(
                name = if (e.name.isBlank() || e.name.startsWith("Episode ")) t.name else e.name,
                overview = e.overview?.takeIf { it.isNotBlank() } ?: t.overview,
                thumbnail = e.thumbnail ?: t.thumbnail,
                released = e.released ?: t.released,
            )
        }
        loaded.value = loaded.value.copy(details = loaded.value.details?.copy(episodes = merged))
    }

    private suspend fun loadUniverse(api: Tmdb, col: com.dipash.app.core.data.metadata.TitleCollection, current: Set<String>, year: Int) {
        val imdbOf = coroutineScope {
            col.parts.take(30).map { t ->
                async {
                    val imdb = if (t.id.startsWith("tt")) t.id
                    else Tmdb.parseTitleId(t.id)?.let { (tt, n) -> runCatching { api.imdbId(tt, n) }.getOrNull() }
                    imdb?.let { t.id to it }
                }
            }.awaitAll().filterNotNull().toMap()
        }
        val watched = imdbOf.values.filter { playback?.get(it)?.finished == true }.toSet()
        loaded.value = loaded.value.copy(universe = com.dipash.app.feature.universe.Universe.build(col, imdbOf, watched, current, year))
    }

    // ---------- Batch E ----------

    /** People without a TMDB photo get one from Wikidata/Commons when it has one (one request, cached 30 days). */
    private suspend fun fillPhotos(extras: TmdbExtras) {
        val wd = wikidata ?: return
        val missing = (extras.cast + extras.crew).filter { it.photo == null }.map { it.id }.distinct()
        if (missing.isEmpty()) return
        val found = runCatching { wd.photos(missing) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return
        val ex = loaded.value.extras ?: return
        fun List<com.dipash.app.core.data.metadata.Person>.fill() = map { p -> if (p.photo == null) found[p.id]?.let { p.copy(photo = it) } ?: p else p }
        loaded.value = loaded.value.copy(extras = ex.copy(cast = ex.cast.fill(), crew = ex.crew.fill()))
    }

    /** Déjà vu on this page: only for a title the user hasn't finished, only with a qualifying overlap. */
    private suspend fun loadWhy(extras: TmdbExtras) {
        val store = keywords ?: return
        val repo = playback ?: return
        if (extras.keywords.isEmpty()) return
        val rid = resolvedId.value
        val finished = com.dipash.app.core.data.metadata.DejaVu.finishedTitles(runCatching { repo.portable() }.getOrDefault(emptyList()))
        if (finished.isEmpty() || finished.any { it.imdbId == rid }) return
        runCatching { store.backfill(finished) }
        val line = com.dipash.app.core.data.metadata.DejaVu.reason(extras.keywords, store.withKeywords(finished), rid) ?: return
        loaded.value = loaded.value.copy(why = line)
    }

    /** "Show connections": the picked people's credits (at most 8, in parallel, cached), then the rules. */
    fun showConnections() {
        val ex = loaded.value.extras ?: return
        val api = tmdb ?: return
        if (loaded.value.connections.loading) return
        loaded.value = loaded.value.copy(connections = ConnectionsUi(loading = true))
        viewModelScope.launch {
            val people = com.dipash.app.core.data.metadata.Connections.pickPeople(ex.cast, ex.crew)
            val credits = com.dipash.app.core.data.metadata.ConnectionFinder(api).creditsFor(people)
            if (credits.isEmpty()) {
                loaded.value = loaded.value.copy(connections = ConnectionsUi(error = "Couldn't reach TMDB. Check your connection."))
                return@launch
            }
            val exclude = setOf(com.dipash.app.core.data.metadata.Connections.key(type, ex.tmdbId))
            val together = com.dipash.app.core.data.metadata.Connections.togetherIn(credits, exclude)
            val finished = com.dipash.app.core.data.metadata.DejaVu.finishedTitles(runCatching { playback?.portable() }.getOrNull().orEmpty())
            val refs = if (finished.isEmpty()) emptyList() else keywords?.refs(finished).orEmpty()
            val history = com.dipash.app.core.data.metadata.Connections.fromHistory(credits, refs, exclude)
            loaded.value = loaded.value.copy(connections = ConnectionsUi(loaded = true, together = together, history = history))
        }
    }

    fun searchLink(query: String) {
        val api = tmdb ?: return
        val q = query.trim().takeIf { it.isNotEmpty() } ?: return
        val self = loaded.value.extras?.tmdbId
        loaded.value = loaded.value.copy(link = LinkUi(searching = true, query = q))
        viewModelScope.launch {
            val found = runCatching { api.searchTitles(q) }
            loaded.value = loaded.value.copy(link = found.fold(
                { list -> LinkUi(query = q, results = list.filterNot { t -> Tmdb.parseTitleId(t.id)?.let { (tt, n) -> tt == type && n == self } == true }, searched = true) },
                { LinkUi(query = q, error = it.message ?: "Couldn't search TMDB.") },
            ))
        }
    }

    fun pickLink(other: Title) {
        val api = tmdb ?: return
        val ex = loaded.value.extras ?: return
        val me = loaded.value.details?.title ?: return
        val (bType, bId) = Tmdb.parseTitleId(other.id) ?: return
        loaded.value = loaded.value.copy(link = loaded.value.link.copy(picked = other, working = true, lines = emptyList(), error = null))
        viewModelScope.launch {
            val result = runCatching {
                coroutineScope {
                    val a = async { api.credits(type, ex.tmdbId) }
                    val b = async { api.credits(bType, bId) }
                    val (aCast, aCrew) = a.await(); val (bCast, bCrew) = b.await()
                    com.dipash.app.core.data.metadata.ConnectionFinder(api).link(
                        me.name, com.dipash.app.core.data.metadata.Connections.key(type, ex.tmdbId), aCast, aCrew,
                        other.name, com.dipash.app.core.data.metadata.Connections.key(bType, bId), bCast, bCrew,
                    )
                }
            }
            loaded.value = loaded.value.copy(link = loaded.value.link.copy(working = false, lines = result.getOrDefault(emptyList()), error = result.exceptionOrNull()?.let { it.message ?: "Couldn't reach TMDB." }))
        }
    }

    fun resetLink() { loaded.value = loaded.value.copy(link = LinkUi()) }

    fun toggleWatchlist() {
        val t = state.value.details?.title ?: return
        val listed = state.value.entry?.watchlist != true
        viewModelScope.launch {
            library.toggleWatchlist(t)
            traktSync?.watchlistChanged(t.id, t.type, listed)
        }
    }
    fun toggleFavourite() { state.value.details?.title?.let { viewModelScope.launch { library.toggleFavourite(it) } } }

    fun toggleWatched(e: Episode) {
        val t = state.value.details?.title ?: return
        val watched = (e.season to e.number) in state.value.watched
        val target = StreamTarget.forEpisode(t, e, emptyList())
        viewModelScope.launch {
            playback?.setWatched(target.videoId, target.title, !watched)
            traktSync?.watchedChanged(target.videoId, !watched)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailsContent(
    state: DetailsState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleFavourite: () -> Unit,
    onGenre: (TitleType, String) -> Unit,
    onTrailer: (String) -> Unit,
    onPlay: (StreamTarget) -> Unit = {},
    /** Opens the full list of sources to choose from by hand. */
    onSources: (StreamTarget) -> Unit = {},
    /** Video id one-tap Play is starting: the button shows a spinner (tap again to stop). */
    startingId: String? = null,
    /** Called once the Play target is known, so streams are fetched before the tap. */
    onPrefetch: (StreamTarget) -> Unit = {},
    onPerson: (Int) -> Unit = {},
    onOpen: (Title) -> Unit = {},
    onToggleWatched: (Episode) -> Unit = {},
    sharedKey: String? = null,
    /** Batch E. */
    onShowConnections: () -> Unit = {},
    onLinkSearch: (String) -> Unit = {},
    onLinkPick: (Title) -> Unit = {},
    onLinkReset: () -> Unit = {},
    /** Batch F: "Memory capsule" in the ⋯ menu (titles finished or with any history). */
    capsuleMenu: Boolean = false,
    onCapsule: () -> Unit = {},
    /** Batch F: the small "Save a memory of <Title>?" card, when it applies. */
    capsulePrompt: (@Composable () -> Unit)? = null,
    /** Cinema Journal: Beyond the Frame material, when there is enough of it (else null and no link). */
    frame: com.dipash.app.core.data.metadata.FrameArticle? = null,
    onFrame: () -> Unit = {},
    /** Cinema Journal: the Rabbit Hole from this film (under the Universe Navigator row). */
    onRabbitHole: (() -> Unit)? = null,
    /** Cinema Journal: spoiler-free facts for a film not watched yet (null when watched or too thin). */
    beforeYouWatch: com.dipash.app.core.data.metadata.BeforeYouWatch? = null,
    /** Watched (finished or 90% played): the Beyond the Frame link mentions After the Credits. */
    frameWatched: Boolean = false,
    /**
     * Silent trailer allowed on this page (setting, battery saver and Wi-Fi read as it opened; phones only): after the
     * cover's 5 seconds YouTube's player sits directly under the status bar, over the blurred cover (see [TallCover]).
     */
    silentTrailer: Boolean = false,
    /**
     * Previews only (tests): the trailer's phase to draw. Playing draws a labelled placeholder where YouTube's player
     * would be (Robolectric can't draw a WebView), with the back and mute buttons under it; Done draws the cover after it.
     */
    previewTrailerPhase: com.dipash.app.feature.trailer.TrailerPhase? = null,
    /**
     * Settings → Appearance → "Zoomed trailer" (opt-in, off by default; it knowingly departs from YouTube's rules at the
     * owner's request): the video fills the tall header from the top edge, sides cut off, fading into the page.
     */
    zoomedTrailer: Boolean = false,
) {
    val s = Dipash.spacing
    val c = MaterialTheme.colorScheme
    val d = state.details
    val art = d?.title?.let { it.background ?: it.poster }
    val wash = rememberArtworkGlow(art)
    com.dipash.app.core.design.components.GlowInk(wash) {
    // The colours as GlowInk leaves them (quieter words lean toward the main text over a glow).
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize()) {
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        val tv = LocalTv.current
        // Phones held upright: the tall cover from the very top, behind the status bar, melting into the glow (TallCover).
        val config = androidx.compose.ui.platform.LocalConfiguration.current
        val tall = TallCover.applies(tv, config.screenWidthDp, config.screenHeightDp)
        val density = androidx.compose.ui.platform.LocalDensity.current
        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val cover = TallCover.layout(config.screenWidthDp.toFloat(), statusBar.value)
        val playerPx = with(density) { cover.playerDp.dp.roundToPx() }
        val boxWidthPx = with(density) { config.screenWidthDp.dp.roundToPx() }
        // The opt-in zoomed trailer: the video fills the whole header (from the top edge, behind the status bar).
        val zoom = if (tall && zoomedTrailer && (silentTrailer || previewTrailerPhase != null)) TallCover.zoom(config.screenWidthDp.toFloat(), cover) else null
        val headerPx = with(density) { cover.headerDp.dp.roundToPx() }
        val trailerId = officialTrailer(state.extras?.videos, null)?.takeIf {
            tall && silentTrailer && previewTrailerPhase == null && com.dipash.app.feature.trailer.SilentTrailer.validId(it) &&
                com.dipash.app.feature.trailer.SilentTrailer.bigEnough(boxWidthPx, if (zoom != null) headerPx else playerPx)
        }
        val trailer = com.dipash.app.feature.trailer.rememberTrailerState(trailerId)
        // YouTube's more-than-half rule is measured on the player itself (at the top of the first item), not the header.
        com.dipash.app.feature.trailer.TrailerDriver(trailer, trailerId) {
            val info = list.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == "backdrop" }
            if (item == null) 0f
            // Zoomed: the whole header is the video's window.
            else com.dipash.app.feature.trailer.SilentTrailer.visibleFraction(item.offset, if (zoom != null) item.size else playerPx, info.viewportStartOffset, info.viewportEndOffset)
        }
        // Watch stops the trailer and destroys the player (the page going to the background does too, see TrailerDriver).
        LaunchedEffect(startingId) { if (startingId != null) trailer.send(com.dipash.app.feature.trailer.TrailerEvent.Watch) }
        com.dipash.app.core.design.components.ReportStatusBarArt(list, hasArt = !tv)
        val previewPlaying = previewTrailerPhase == com.dipash.app.feature.trailer.TrailerPhase.Playing
        val playerShown = previewPlaying || com.dipash.app.feature.trailer.TrailerMachine.playerShown(trailer.phase)
        // The back button floats at the top left over the cover; while the player is shown (or about to be) it sits in the row under it.
        // (Zoomed: it stays at the top left, over the video.)
        val backOnTop = zoom != null || if (previewTrailerPhase != null) !previewPlaying else trailer.backOnTop
        // Cinema Journal (Settings → Appearance; never on TV): the same page and functions, set like a film journal.
        val journal = com.dipash.app.core.design.LocalJournal.current && !tv
        val glowShare = remember(zoom != null) { if (zoom != null) com.dipash.app.core.design.components.GlowShare() else null }
        AmbientGlow(wash, moving = !list.isScrollInProgress && !playerShown, editorial = journal, share = glowShare)
        if (tall) {
            // A textless poster (the title is written below), else the backdrop, else the poster. TMDB's textless poster
            // comes with the extras; it takes over (crossfading) only once its picture has loaded.
            val context = androidx.compose.ui.platform.LocalContext.current
            val textless = state.extras?.textlessPoster
            var readyTextless by remember(d?.title?.id) { mutableStateOf<String?>(null) }
            LaunchedEffect(textless) {
                if (textless == null) return@LaunchedEffect
                val ok = coil3.SingletonImageLoader.get(context).execute(coil3.request.ImageRequest.Builder(context).data(textless).build()) is coil3.request.SuccessResult
                if (ok) readyTextless = textless
            }
            val pick = TallCover.pick(readyTextless, d?.title?.background, d?.title?.poster)
            val sample = rememberCoverSample(pick.url, pick.biasY)
            // The words on the end of the fade read at 4.5:1 on the cover's own colours there, sharp or blurred: until
            // that is checked the fade ends before the title starts.
            val behind = com.dipash.app.core.design.components.glowBehind(wash, journal)
            val inks = listOf(c.onBackground, c.onSurfaceVariant, c.primary)
            var fadeEnd by remember(pick.url) { mutableStateOf(cover.textFrom.coerceAtMost(1f)) }
            LaunchedEffect(sample, behind, inks, cover.textFrom) {
                val sm = sample ?: return@LaunchedEffect
                fadeEnd = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    TallCover.guard(sm.pixels, sm.w, sm.h, cover.textFrom, behind, inks).end
                }
            }
            val end by animateFloatAsState(fadeEnd, androidx.compose.animation.core.tween(600), label = "coverFadeEnd")
            val blur by animateFloatAsState(if (playerShown && zoom == null) 1f else 0f, androidx.compose.animation.core.tween(700), label = "coverBlur")
            // Zoomed: the video covers the header, so the cover eases away (its faint tail would show below the video's fade).
            val coverShown by animateFloatAsState(if (playerShown && zoom != null) 0f else 1f, androidx.compose.animation.core.tween(500), label = "coverShown")
            // The clock and icons: light or dark, whichever reads on the cover's top (darker while the trailer plays).
            val iconsOwner = remember { Any() }
            val light = sample?.let { sm ->
                val until = if (cover.statusBarDp > 0f) cover.statusBarDp / cover.coverDp else 0.06f
                TallCover.topColour(sm.pixels, sm.w, sm.h, until, dimmed = playerShown)?.let(TallCover::lightIcons)
            }.let { if (zoom != null && playerShown) true else it }
            LaunchedEffect(light) { com.dipash.app.core.design.components.StatusBarArt.setLightIcons(iconsOwner, light) }
            androidx.compose.runtime.DisposableEffect(iconsOwner) { onDispose { com.dipash.app.core.design.components.StatusBarArt.clearLightIcons(iconsOwner) } }
            val itemPx = with(density) { (if (zoom != null) cover.headerDp else cover.itemDp).dp.toPx() }
            TallCoverLayer(
                d?.title, pick, sample, blur = { blur }, fadeEnd = { end }, coverHeight = cover.coverDp.dp, sharedKey = sharedKey, shown = { coverShown },
                // It scrolls with the page (the list's first item is the header).
                offset = {
                    when (list.firstVisibleItemIndex) {
                        0 -> -list.firstVisibleItemScrollOffset.toFloat()
                        1 -> -(itemPx + list.firstVisibleItemScrollOffset)
                        else -> null
                    }
                },
            )
        }
        // TV: the picture stays behind the page on the right, fading into it on the left and bottom, and the title, buttons
        // and story sit in a left column over it (owner: the phone layout stretched across the TV).
        if (tv) TvBackdrop(d?.title, scrolled = list.firstVisibleItemIndex > 1)
        val scope = rememberCoroutineScope()
        // With the tall cover the list stays below the status bar (the cover behind it runs under the bar), so nothing,
        // not even the clock, is ever over the player.
        // (The zoomed trailer is the exception: its video runs behind the status bar, so its list starts at the top edge.)
        LazyColumn(Modifier.fillMaxSize().then(if (tall && zoom == null) Modifier.statusBarsPadding() else Modifier), state = list, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl)) {
            item("backdrop") {
                if (tv) Spacer(Modifier.height(TV_TOP))
                else if (zoom != null) ZoomedHeader(
                    zoom, cover.statusBarDp, trailer, trailerId, previewTrailerPhase, playerShown, glowShare!!,
                    itemTop = { list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "backdrop" }?.offset?.toFloat() ?: 0f },
                    previewPicture = d?.title?.background,
                )
                else if (tall) TallHeader(cover, trailer, trailerId, onBack, previewTrailerPhase, playerShown)
                else Backdrop(d?.title, sharedKey)
            }
            when {
                state.error != null -> item { ErrorState(state.error, onRetry) }
                d == null -> item { DetailsPlaceholder() }
                else -> {
                    val t = d.title
                    item("head") {
                        // Wide screens (tablets): the title, buttons and story on the left, the people beside them.
                        // TV: one left column of at most TV_COLUMN; while the remote is in it the page stays at the top.
                        BoxWithConstraints(Modifier.fillMaxWidth().then(if (tv) Modifier.onFocusChanged { f ->
                            if (f.hasFocus && list.firstVisibleItemIndex > 0) scope.launch { list.animateScrollToItem(0) }
                        } else Modifier)) {
                        val split = maxWidth >= SPLIT_MIN_WIDTH && !tv
                        Row(Modifier.padding(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.section)) {
                        // Phones: the title block is centred under the artwork, like Home; the story below stays left-aligned.
                        val centre = !split && !tv && !journal
                        Column(if (split) Modifier.weight(1.2f) else if (tv) Modifier.widthIn(max = TV_COLUMN) else Modifier.fillMaxWidth()) {
                            // Logo and genres over the bottom of the artwork.
                            if (journal) JournalTitleBlock(t)
                            else Column(Modifier.fillMaxWidth(), horizontalAlignment = if (centre) Alignment.CenterHorizontally else Alignment.Start) {
                                HeroLogo(t, centered = centre)
                                val genreLine = t.genres.take(3).joinToString("  •  ")
                                if (genreLine.isNotBlank()) {
                                    Spacer(Modifier.height(12.dp))
                                    Text(genreLine, style = MaterialTheme.typography.titleSmall, color = c.onBackground.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                            val haptics = LocalHapticFeedback.current
                            val up = state.nextUp
                            val playTarget = when {
                                t.type == TitleType.Movie -> StreamTarget.forMovie(t)
                                up != null -> StreamTarget.forEpisode(t, up.episode, d.episodes)
                                else -> null
                            }?.copy(rating = state.extras?.certification, creditScenes = state.extras?.creditScenes)
                            val inList = state.entry?.watchlist == true
                            val fav = state.entry?.favourite == true
                            // A wide white Play button with ⋯ beside it (all sources, favourite, trailer).
                            Row(if (tv) Modifier else Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (playTarget != null) {
                                    androidx.compose.runtime.LaunchedEffect(playTarget.videoId) { onPrefetch(playTarget) }
                                    val starting = startingId == playTarget.videoId
                                    Button(
                                        onClick = { trailer.send(com.dipash.app.feature.trailer.TrailerEvent.Watch); onPlay(playTarget) },
                                        // TV: a normal-width button (owner: a pill across the whole screen), with the focus ring.
                                        modifier = (if (tv) Modifier.focusRing(RoundedCornerShape(50)).widthIn(min = 240.dp) else Modifier.weight(1f)).height(54.dp).initialFocus().testTag("detailsPlay"),
                                        // Journal: a brass button with square corners, its words in small capitals.
                                        shape = if (journal) RoundedCornerShape(2.dp) else androidx.compose.material3.ButtonDefaults.shape,
                                        colors = if (journal) androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = com.dipash.app.core.design.components.LocalButtonBrass.current ?: c.primary, contentColor = c.onPrimary)
                                            else androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                                    ) {
                                        if (starting) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = if (journal) c.onPrimary else Color.Black)
                                        else Icon(Icons.Filled.PlayArrow, null, Modifier.size(24.dp))
                                        Spacer(Modifier.width(8.dp))
                                        val label = when {
                                            starting -> "Starting…"
                                            journal && t.type == TitleType.Movie -> "Watch film"
                                            t.type == TitleType.Movie || up == null -> "Watch now"
                                            up.resume -> "Resume S${up.episode.season} E${up.episode.number}"
                                            else -> "Play S${up.episode.season} E${up.episode.number}"
                                        }
                                        Text(
                                            if (journal) label.uppercase() else label,
                                            style = if (journal) com.dipash.app.core.design.components.JournalKicker.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                else MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                } else if (!tv) {
                                    Spacer(Modifier.weight(1f))
                                }
                                Box {
                                    var menu by remember { mutableStateOf(false) }
                                    var linkOpen by rememberSaveable { mutableStateOf(false) }
                                    if (linkOpen) LinkDialog(t.name, state.link, onLinkSearch, onLinkPick, onBack = onLinkReset, onDismiss = { linkOpen = false; onLinkReset() })
                                    Box(
                                        Modifier.focusRing(CircleShape, grow = 1.1f).size(54.dp).clip(CircleShape).background(c.onBackground.copy(alpha = 0.14f)).clickable(onClickLabel = "More") { menu = true },
                                        contentAlignment = Alignment.Center,
                                    ) { Icon(Icons.Filled.MoreVert, "More", tint = c.onBackground, modifier = Modifier.rotate(90f)) }
                                    androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        if (playTarget != null) androidx.compose.material3.DropdownMenuItem(text = { Text("All sources") }, onClick = { menu = false; onSources(playTarget) })
                                        androidx.compose.material3.DropdownMenuItem(
                                            text = { Text(if (fav) "Remove from favourites" else "Add to favourites") },
                                            onClick = { menu = false; onToggleFavourite() },
                                        )
                                        officialTrailer(state.extras?.videos, d.trailerYoutubeId)?.let { yt -> androidx.compose.material3.DropdownMenuItem(text = { Text("Trailer") }, onClick = { menu = false; onTrailer(yt) }) }
                                        // Batch E: needs TMDB (same condition as the Cast/Makers rows from TMDB).
                                        if (state.extras != null) androidx.compose.material3.DropdownMenuItem(text = { Text("How are these two connected?") }, onClick = { menu = false; onLinkReset(); linkOpen = true })
                                        if (capsuleMenu) androidx.compose.material3.DropdownMenuItem(text = { Text("Memory capsule") }, onClick = { menu = false; onCapsule() })
                                    }
                                }
                            }
                            capsulePrompt?.let { Spacer(Modifier.height(14.dp)); it() }
                            Spacer(Modifier.height(18.dp))
                            // Labelled round buttons.
                            // TV: the buttons side by side at their own width, not spread across the screen.
                            val each = if (tv) Modifier.width(88.dp) else null
                            Row(if (tv) Modifier else Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = if (tv) Arrangement.spacedBy(8.dp) else Arrangement.Start) {
                                LabelledAction(if (inList) "In My List" else "My List", each ?: Modifier.weight(1f)) {
                                    RoundIcon(
                                        if (inList) Icons.Filled.Check else Icons.Filled.Add,
                                        if (inList) "Remove from Watchlist" else "Add to Watchlist",
                                        tint = if (inList) c.primary else c.onBackground,
                                    ) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onToggleWatchlist() }
                                }
                                if (playTarget != null) LabelledAction("Download", each ?: Modifier.weight(1f)) {
                                    com.dipash.app.feature.downloads.DownloadButton(playTarget, t, onSources)
                                }
                                if (playTarget != null) LabelledAction("Sources", each ?: Modifier.weight(1f)) {
                                    RoundIcon(Icons.AutoMirrored.Filled.List, "All sources") { onSources(playTarget) }
                                }
                                officialTrailer(state.extras?.videos, d.trailerYoutubeId)?.let { yt ->
                                    LabelledAction("Trailer", each ?: Modifier.weight(1f)) { RoundIcon(ImageVector.vectorResource(R.drawable.ic_trailer), "Trailer") { onTrailer(yt) } }
                                }
                                LabelledAction("Favourite", each ?: Modifier.weight(1f)) {
                                    RoundIcon(
                                        if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                        if (fav) "Remove from favourites" else "Add to favourites",
                                        tint = if (fav) c.primary else c.onBackground,
                                    ) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onToggleFavourite() }
                                }
                            }
                            // Facts in bold: year, length, seasons, age rating.
                            Spacer(Modifier.height(22.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                listOfNotNull(
                                    t.year, d.runtime,
                                    if (t.type == TitleType.Series && d.seasons.isNotEmpty()) d.seasons.count { it > 0 }.let { "$it season" + if (it == 1) "" else "s" } else null,
                                ).forEach { Text(it, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = c.onBackground) }
                                state.extras?.certification?.let { cert -> AgeBadge(cert, false) }
                            }
                            // Cinemeta's score is IMDb's; TMDB's comes from the extras (or the title itself for TMDB-only ids).
                            val imdb = t.rating?.takeIf { t.id.startsWith("tt") }
                            val tmdbScore = state.extras?.rating ?: t.rating?.takeIf { !t.id.startsWith("tt") }
                            val scores = state.ratings.ifEmpty {
                                listOfNotNull(
                                    imdb?.let { ExternalRating(RatingSource.Imdb, it, "%.1f".format(it)) },
                                    tmdbScore?.let { ExternalRating(RatingSource.Tmdb, it, "${(it * 10).roundToInt()}%") },
                                )
                            }
                            if (scores.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                RatingBadges(scores, false, RatingInk.behind(c.background, wash, com.dipash.app.core.design.Dipash.palette.dark))
                            }
                            state.why?.let { WhyLine(it) }
                            if (journal && !t.overview.isNullOrBlank()) JournalIntro(t.id, t.overview)
                            if (journal && beforeYouWatch != null) BeforeYouWatchCard(beforeYouWatch, onOpen)
                            if (journal && frame != null) BeyondTheFrameLink(frame, onFrame, frameWatched)
                            if (journal && d.directors.isNotEmpty()) JournalDirector(
                                d.directors, state.extras?.crew?.firstOrNull { it.role?.contains("Director") == true && it.name in d.directors }?.id, onPerson,
                            )
                            if (d.directors.isNotEmpty() && !journal) {
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    androidx.compose.ui.text.buildAnnotatedString {
                                        withStyle(androidx.compose.ui.text.SpanStyle(color = c.onBackground.copy(alpha = 0.55f))) { append(if (d.directors.size > 1) "Directors  " else "Director  ") }
                                        withStyle(androidx.compose.ui.text.SpanStyle(color = c.onBackground.copy(alpha = 0.9f))) { append(d.directors.take(3).joinToString(", ")) }
                                    },
                                    style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!t.overview.isNullOrBlank() && !journal) {
                                var open by rememberSaveable(t.id) { mutableStateOf(false) }
                                Spacer(Modifier.height(12.dp))
                                // TV: four lines and no stop for the remote (a focus with no ring looked like the cursor vanishing).
                                Column(if (tv) Modifier else Modifier.clickable { open = !open }) {
                                    Text(
                                        t.overview, style = MaterialTheme.typography.bodyLarge, color = c.onBackground.copy(alpha = 0.9f),
                                        maxLines = if (tv) 4 else if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                                    )
                                    if (t.overview.length > 160 && !tv) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(if (open) "Show less" else "Show more", style = MaterialTheme.typography.labelLarge, color = c.onBackground.copy(alpha = 0.6f))
                                    }
                                }
                            }
                            if (t.genres.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    t.genres.forEach { g -> Pill(g, onClick = { onGenre(t.type, g) }) }
                                }
                            }
                        }
                        }
                        }
                    }
                    val ex = state.extras
                    // Directors and makers in one row, the cast in another; each row swipes sideways.
                    val makers = if (ex != null && ex.crew.isNotEmpty()) {
                        ex.crew.groupBy { it.id }.values.map { jobs -> CrewItem(jobs.mapNotNull { it.role }.distinct().joinToString(" · "), jobs.first().name, jobs.first().id, jobs.firstNotNullOfOrNull { it.photo }) }
                    } else {
                        d.directors.map { CrewItem("Director", it, null) } + d.writers.take(4).map { CrewItem("Writer", it, null) }
                    }
                    val cast = if (ex != null && ex.cast.isNotEmpty()) ex.cast.take(20).map { CrewItem(it.role.orEmpty(), it.name, it.id, it.photo, cast = true) }
                        else d.cast.take(8).map { CrewItem("", it, null, cast = true) }
                    // Anyone without a photo goes last; the director leads the crew row (PeopleOrder).
                    fun photosFirst(list: List<CrewItem>) = com.dipash.app.core.data.metadata.PeopleOrder.sorted(list, crew = list.none { it.cast }, role = { it.role }, hasPhoto = { it.photo != null })
                    if (makers.isNotEmpty()) item("makers") {
                        Column(Modifier.padding(top = s.section)) {
                            SectionHeader("Directors & makers")
                            PeopleRow(photosFirst(makers), onPerson, "makersRow")
                        }
                    }
                    if (cast.isNotEmpty()) item("cast") {
                        Column(Modifier.padding(top = s.section)) {
                            SectionHeader("Cast")
                            PeopleRow(photosFirst(cast), onPerson, "castRow")
                        }
                    }
                    // Batch E: Connections (TMDB key, like the rows above).
                    if (ex != null && com.dipash.app.core.data.metadata.Connections.pickPeople(ex.cast, ex.crew).size >= 2) item("connections") {
                        ConnectionsSection(state.connections, onShowConnections, onOpen)
                    }
                    if (d.episodes.isNotEmpty()) item("episodes") {
                        Episodes(
                            d, state.watched, ex?.seasons.orEmpty(),
                            { onPlay(StreamTarget.forEpisode(t, it, d.episodes).copy(rating = ex?.certification)) },
                            onToggleWatched,
                            onFiles = { onSources(StreamTarget.forEpisode(t, it, d.episodes).copy(rating = ex?.certification)) },
                        )
                    }
                    if (ex != null && ex.videos.isNotEmpty()) item("videos") {
                        Column(Modifier.padding(top = s.section)) {
                            SectionHeader("Trailers & teasers", subtitle = if (ex.videos.size > 1) "${ex.videos.size} videos" else null)
                            VideoRow(ex.videos, onTrailer)
                        }
                    }
                    val universe = state.universe
                    if (universe != null) item("collection") { com.dipash.app.feature.universe.UniverseRow(universe, onRabbitHole.takeIf { journal }, onOpen) }
                    else ex?.collection?.takeIf { it.parts.size > 1 }?.let { col ->
                        item("collection") { TitleRow(col.name, col.parts, onOpen, "${col.parts.size} films") }
                    }
                    if (ex != null && ex.recommendations.isNotEmpty()) item("recs") { TitleRow("Recommendations", ex.recommendations, onOpen) }
                    if (ex != null && ex.similar.isNotEmpty()) item("similar") { TitleRow("More like this", ex.similar, onOpen) }
                    // Journal: under the last row of similar films, the genre's own page (Discover with that genre).
                    val genre = t.genres.firstOrNull()
                    if (journal && genre != null && ex != null && (ex.similar.isNotEmpty() || ex.recommendations.isNotEmpty())) item("discoverMore") {
                        com.dipash.app.core.design.components.JournalLink("Discover more $genre", "→", Modifier.padding(start = s.screen, top = 6.dp).testTag("journalDiscoverMore")) { onGenre(t.type, genre) }
                    }
                }
            }
        }
        // Past the artwork, a solid bar keeps the list from running under the clock and the back button.
        // (The header, and so the player, has scrolled away by then.)
        val scrolled by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex >= 2 || (list.firstVisibleItemIndex == 1 && list.firstVisibleItemScrollOffset > 160) } }
        androidx.compose.animation.AnimatedVisibility(scrolled, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
            // The logo in the middle, back on the left, My List on the right, on the page's own colour.
            Box(
                Modifier.fillMaxWidth().background(if (com.dipash.app.core.design.Dipash.palette.dark) wash?.barColor() ?: c.background else c.background)
                    .statusBarsPadding().height(56.dp).padding(horizontal = 8.dp),
            ) {
                IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.onBackground) }
                d?.title?.let { t ->
                    HeroLogo(t, Modifier.align(Alignment.Center).padding(horizontal = 64.dp).heightIn(max = 34.dp).widthIn(max = 170.dp), centered = true, compact = true)
                    val inList = state.entry?.watchlist == true
                    IconButton(onClick = onToggleWatchlist, modifier = Modifier.align(Alignment.CenterEnd)) {
                        Icon(if (inList) Icons.Filled.Check else Icons.Filled.Add, if (inList) "Remove from Watchlist" else "Add to Watchlist", tint = if (inList) c.primary else c.onBackground)
                    }
                }
            }
        }
        // Over the artwork, the back button floats, clear of the status bar. With the tall cover it fades out before the
        // player is shown where it sits, and fades back in only once the player is hidden or gone (it is never over it).
        androidx.compose.animation.AnimatedVisibility(
            !scrolled && (!tall || backOnTop),
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(BACK_FADE_OUT_MS)),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.statusBarsPadding().padding(start = 8.dp, top = 4.dp).testTag("coverBack").clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
        }
    }
    }
}

/** The top back button's fade-out, shorter than SilentTrailer.BACK_OUT_MS, so it is gone before the player shows. */
private const val BACK_FADE_OUT_MS = 150

/**
 * Phones held upright: the list's first item over the tall cover. It keeps one height in every state, so the title and
 * buttons under it never move. With the silent trailer, YouTube's player sits at its top (directly under the status bar,
 * full width, 16:9), and the row under it holds the back button at the left and the mute button at the right, on the
 * blurred cover. In this (normal, default) mode nothing is drawn over any part of the player (the opt-in zoomed trailer,
 * [ZoomedHeader], is the exception): no fade, gradient, title or button, and nothing above it
 * has an alpha, layer or shared transition (the cover is a separate layer behind the list).
 */
@Composable
private fun TallHeader(
    layout: TallCover.Layout, trailer: com.dipash.app.feature.trailer.TrailerState, videoId: String?, onBack: () -> Unit,
    preview: com.dipash.app.feature.trailer.TrailerPhase?, playerShown: Boolean,
) {
    val phase = trailer.phase
    val previewPlaying = preview == com.dipash.app.feature.trailer.TrailerPhase.Playing
    Box(Modifier.fillMaxWidth().height(layout.itemDp.dp).testTag("tallHeader")) {
        if (previewPlaying) Box(Modifier.fillMaxWidth().height(layout.playerDp.dp).testTag("trailerBox")) { TrailerPreviewPlaceholder() }
        else if (videoId != null && com.dipash.app.feature.trailer.TrailerMachine.hasPlayer(phase)) {
            Box(Modifier.fillMaxWidth().height(layout.playerDp.dp).testTag("trailerBox")) {
                com.dipash.app.feature.trailer.TrailerWebView(trailer, videoId, Modifier.fillMaxSize())
            }
        }
        Box(Modifier.padding(top = layout.playerDp.dp).fillMaxWidth().height(TallCover.BUTTON_ROW_DP.dp).padding(horizontal = 8.dp)) {
            // The back button comes here (fading in) only while the player is shown; it leaves when the cover comes back.
            androidx.compose.animation.AnimatedVisibility(
                playerShown, Modifier.align(Alignment.CenterStart),
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(BACK_FADE_OUT_MS)),
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("trailerBack").clip(CircleShape).background(Color.Black.copy(alpha = 0.35f))) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                }
            }
            if (previewPlaying || com.dipash.app.feature.trailer.TrailerMachine.showsMute(phase)) {
                val muted = trailer.muted
                IconButton(
                    onClick = { if (preview == null) trailer.toggleSound() },
                    modifier = Modifier.align(Alignment.CenterEnd).testTag("trailerMute").clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
                ) {
                    Icon(
                        ImageVector.vectorResource(if (muted) R.drawable.ic_volume_off else R.drawable.ic_volume_on),
                        if (muted) "Turn trailer sound on" else "Turn trailer sound off", tint = Color.White,
                    )
                }
            }
        }
    }
}

/**
 * The tall cover, a layer behind the list (a sibling behind YouTube's player, never around it): the picture cropped to
 * fill the screen's width and [coverHeight], fading into the glow with a long cosine fade ending at [fadeEnd], scrolled
 * with the page by [offset] (null: scrolled away). While the trailer plays ([blur] towards 1) a tiny copy of the picture
 * stretched over it (soft as a blur, the same on every Android version, nothing computed per frame) and a black veil ease
 * in over it. All easing happens on this layer.
 */
@Composable
private fun TallCoverLayer(
    title: Title?, pick: TallCover.Pick, sample: CoverSample?, blur: () -> Float, fadeEnd: () -> Float, coverHeight: androidx.compose.ui.unit.Dp,
    sharedKey: String?, offset: () -> Float?, shown: () -> Float = { 1f },
) {
    Box(
        Modifier.fillMaxWidth().height(coverHeight).sharedArt(sharedKey)
            .graphicsLayer {
                val o = offset()
                if (o == null) alpha = 0f else { translationY = o; alpha = shown() }
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
            }
            .then(Modifier.drawWithCache {
                val fade = Brush.verticalGradient(*TallCover.stops(fadeEnd()), startY = 0f, endY = size.height)
                onDrawWithContent {
                    drawContent()
                    drawRect(fade, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                }
            })
            .testTag("tallCover"),
    ) {
        androidx.compose.animation.Crossfade(pick, animationSpec = androidx.compose.animation.core.tween(450), label = "coverPick") { p ->
            when {
                title == null -> Shimmer(Modifier.fillMaxSize())
                p.url != null -> Artwork(p.url, title.name, Modifier.fillMaxSize(), alignment = androidx.compose.ui.BiasAlignment(0f, p.biasY), showFallbackText = false)
                else -> Box(Modifier.fillMaxSize())
            }
        }
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val t = blur()
            if (t <= 0f) return@Canvas
            if (sample != null) drawImage(
                sample.blur, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()), alpha = t,
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
            )
            drawRect(Color.Black, alpha = TallCover.DIM * t)
        }
    }
}

/**
 * The opt-in zoomed trailer's header (it knowingly departs from YouTube's rules at the owner's request): YouTube's player,
 * larger than the header and clipped by a plain rectangular FrameLayout to it, from the top edge, centred, sides cut off.
 * Over it, as siblings: a shield so taps never reach YouTube's hidden controls, the page's own glow fading in over its
 * bottom ([GlowFade], an ordinary picture with an alpha ramp ending in the glow behind), the mute button just above the
 * fade at the right, and a "YouTube" label in the top right corner that opens the trailer on YouTube, outside the app.
 * No scale, alpha, layer, offscreen or rounded clip, or shared transition on the player or anything around it.
 */
@Composable
private fun ZoomedHeader(
    zoom: TallCover.Zoom, statusBarDp: Float, trailer: com.dipash.app.feature.trailer.TrailerState, videoId: String?,
    preview: com.dipash.app.feature.trailer.TrailerPhase?, playerShown: Boolean, share: com.dipash.app.core.design.components.GlowShare,
    itemTop: () -> Float, previewPicture: String? = null,
) {
    val phase = trailer.phase
    val previewPlaying = preview == com.dipash.app.feature.trailer.TrailerPhase.Playing
    val density = androidx.compose.ui.platform.LocalDensity.current
    val context = androidx.compose.ui.platform.LocalContext.current
    Box(Modifier.fillMaxWidth().height(zoom.windowH.dp).testTag("tallHeader")) {
        if (previewPlaying) Box(Modifier.fillMaxSize().testTag("trailerBox")) { ZoomPreviewPlaceholder(zoom, previewPicture) }
        else if (videoId != null && com.dipash.app.feature.trailer.TrailerMachine.hasPlayer(phase)) {
            val px = with(density) {
                com.dipash.app.feature.trailer.TrailerZoomPx(zoom.videoW.dp.roundToPx(), zoom.videoH.dp.roundToPx(), zoom.left.dp.roundToPx(), zoom.top.dp.roundToPx())
            }
            Box(Modifier.fillMaxSize().testTag("trailerBox")) {
                com.dipash.app.feature.trailer.TrailerWebView(trailer, videoId, Modifier.fillMaxSize(), zoom = px)
            }
        }
        if (playerShown) {
            // Taps on the video never reach YouTube's hidden controls (the page still scrolls from here).
            Box(Modifier.matchParentSize().testTag("zoomShield").pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent() }
            })
            // A plain shade at the top, so the white clock, the back button and the label read on bright scenes.
            val shadeH = statusBarDp + TallCover.CLOCK_SHADE_BELOW_DP
            val k = TallCover.CLOCK_SHADE_TOP
            Box(
                Modifier.fillMaxWidth().height(shadeH.dp).testTag("zoomClockShade").background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = k),
                        (statusBarDp / shadeH) to Color.Black.copy(alpha = k * 0.82f),
                        ((statusBarDp + 24f) / shadeH) to Color.Black.copy(alpha = k * 0.5f),
                        ((statusBarDp + 44f) / shadeH) to Color.Black.copy(alpha = k * 0.18f),
                        1f to Color.Transparent,
                    ),
                ),
            )
            val fadePx = with(density) { zoom.fadeDp.dp.toPx() }
            val windowPx = with(density) { zoom.windowH.dp.toPx() }
            com.dipash.app.core.design.components.GlowFade(
                share, Modifier.align(Alignment.BottomStart).fillMaxWidth().height(zoom.fadeDp.dp).testTag("zoomFade"),
                top = { itemTop() + windowPx - fadePx },
            )
            val url = videoId?.let { com.dipash.app.feature.trailer.SilentTrailer.watchUrl(it) }
            Row(
                Modifier.align(Alignment.TopEnd).padding(top = statusBarDp.dp + 8.dp, end = 12.dp).testTag("youtubeLabel")
                    .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f))
                    .clickable(onClickLabel = "Open this trailer on YouTube") {
                        url?.let { runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(it)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp))
                Text("YouTube", color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp))
            }
        }
        if (previewPlaying || com.dipash.app.feature.trailer.TrailerMachine.showsMute(phase)) {
            val muted = trailer.muted
            IconButton(
                onClick = { if (preview == null) trailer.toggleSound() },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = zoom.muteTopDp.dp, end = 8.dp).testTag("trailerMute").clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
            ) {
                Icon(
                    ImageVector.vectorResource(if (muted) R.drawable.ic_volume_off else R.drawable.ic_volume_on),
                    if (muted) "Turn trailer sound on" else "Turn trailer sound off", tint = Color.White,
                )
            }
        }
    }
}

/** The cover as the box shows it, small: [pixels] ([w] by [h]) for the checks, [blur] for the blurred layer. */
private class CoverSample(val pixels: IntArray, val w: Int, val h: Int, val blur: androidx.compose.ui.graphics.ImageBitmap)

/** Loads a 64-pixel copy of the cover (the disk copy the picture itself used) and cuts it as the box shows it. */
@Composable
private fun rememberCoverSample(url: String?, biasY: Float): CoverSample? {
    val context = androidx.compose.ui.platform.LocalContext.current
    var sample by remember(url, biasY) { mutableStateOf<CoverSample?>(null) }
    LaunchedEffect(url, biasY) {
        if (url == null) return@LaunchedEffect
        val loader = coil3.SingletonImageLoader.get(context)
        fun request(cachedOnly: Boolean) = coil3.request.ImageRequest.Builder(context).data(url).size(coil3.size.Size(64, 64))
            .allowHardware(false)
            .apply { if (cachedOnly) networkCachePolicy(coil3.request.CachePolicy.DISABLED) }.build()
        var result = loader.execute(request(cachedOnly = true))
        if (result !is coil3.request.SuccessResult) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.dipash.app.core.design.components.ArtworkLoaded.await(url, timeoutMs = 6_000) }
            result = loader.execute(request(cachedOnly = false))
        }
        val bitmap = (result as? coil3.request.SuccessResult)?.image?.toBitmap() ?: return@LaunchedEffect
        sample = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { coverSample(bitmap, biasY) }.getOrNull() }
    }
    return sample
}

private fun coverSample(src: android.graphics.Bitmap, biasY: Float): CoverSample {
    val win = TallCover.window(src.width, src.height, 1f, TallCover.HEIGHT, biasY)
    val x = (win[0] * src.width).toInt().coerceIn(0, src.width - 1)
    val y = (win[1] * src.height).toInt().coerceIn(0, src.height - 1)
    val cw = ((win[2] - win[0]) * src.width).toInt().coerceIn(1, src.width - x)
    val ch = ((win[3] - win[1]) * src.height).toInt().coerceIn(1, src.height - y)
    val crop = android.graphics.Bitmap.createBitmap(src, x, y, cw, ch)
    val w = 24; val h = (w * TallCover.HEIGHT).toInt()
    val small = android.graphics.Bitmap.createScaledBitmap(crop, w, h, true)
    val pixels = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
    // The blur: down to a few pixels, up to a small size, smoothed twice (so the stretch shows no creases).
    val bw = TallCover.BLUR_PX; val bh = (bw * TallCover.HEIGHT).toInt()
    val tiny = android.graphics.Bitmap.createScaledBitmap(small, bw, bh, true)
    val up = android.graphics.Bitmap.createScaledBitmap(tiny, bw * 4, bh * 4, true)
    val uw = up.width; val uh = up.height
    var px = IntArray(uw * uh).also { up.getPixels(it, 0, uw, 0, 0, uw, uh) }
    repeat(2) { px = boxBlur(px, uw, uh) }
    val blurred = android.graphics.Bitmap.createBitmap(px, uw, uh, android.graphics.Bitmap.Config.ARGB_8888)
    return CoverSample(pixels, w, h, blurred.asImageBitmap())
}

/** A 3 by 3 box blur (edges clamped). */
private fun boxBlur(src: IntArray, w: Int, h: Int): IntArray {
    val out = IntArray(src.size)
    for (y in 0 until h) for (x in 0 until w) {
        var r = 0; var g = 0; var b = 0
        for (dy in -1..1) for (dx in -1..1) {
            val p = src[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
            r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
        }
        out[y * w + x] = (0xFF shl 24) or ((r / 9) shl 16) or ((g / 9) shl 8) or (b / 9)
    }
    return out
}

/**
 * Previews only: where the zoomed WebView would be, at its real size and offsets, clipped to the window, showing
 * [picture] (the title's backdrop in previews) stretched over the 16:9 frame as YouTube would draw a frame of the trailer.
 */
@Composable
private fun ZoomPreviewPlaceholder(zoom: TallCover.Zoom, picture: String?) {
    Box(Modifier.fillMaxSize().drawWithContent { val scope = this; scope.clipRect(0f, 0f, size.width, size.height) { scope.drawContent() } }) {
        Box(Modifier.layout { m, _ ->
                val w = zoom.videoW.dp.roundToPx(); val h = zoom.videoH.dp.roundToPx()
                val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
                layout(zoom.windowW.dp.roundToPx(), zoom.windowH.dp.roundToPx()) { p.place(zoom.left.dp.roundToPx(), zoom.top.dp.roundToPx()) }
            }.background(Color(0xFF0E0E0E))) {
            if (picture != null) Artwork(picture, "", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.FillBounds, showFallbackText = false)
            Text("YouTube video, zoomed (preview only)", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.Center))
        }
    }
}

/** Previews only: Robolectric can't draw a WebView, so the previews mark where YouTube's player would be. Never in the app. */
@Composable
private fun TrailerPreviewPlaceholder(zoomed: Boolean = false) {
    Box(Modifier.fillMaxSize().background(Color(0xFF0E0E0E)), contentAlignment = Alignment.Center) {
        Text(if (zoomed) "YouTube video, zoomed\n(preview only)" else "YouTube player area\n(preview only)", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Content width from which the title page puts the cast and crew beside the story. */
private val SPLIT_MIN_WIDTH = 760.dp
/** TV: room above the title for the picture to show, and the width of the left column. */
private val TV_TOP = 150.dp
private val TV_COLUMN = 560.dp

/**
 * TV: the title's picture behind the page, on the right two thirds, fading into the page on the left and at the bottom
 * so the text in the left column stays readable. It dims once the page has scrolled down to the rows.
 */
@Composable
private fun TvBackdrop(title: Title?, scrolled: Boolean) {
    val bg = MaterialTheme.colorScheme.background
    val dim by androidx.compose.animation.core.animateFloatAsState(if (scrolled) 0.35f else 1f, label = "tvBackdropDim")
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = dim }) {
        Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.72f).aspectRatio(16f / 9f)) {
            if (title != null) Artwork(title.background ?: title.poster, title.name, Modifier.fillMaxSize(), showFallbackText = false)
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to bg, 0.38f to bg.copy(alpha = 0.55f), 0.7f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to bg)))
        }
    }
}

@Composable
private fun Backdrop(title: Title?, sharedKey: String?) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Phones: the whole 16:9 picture, edge to edge from the very top (the status bar sits over it on a light shade),
        // nothing cropped (owner: no strip above it, and no picture cut off at the sides); wide screens as before.
        val phone = maxWidth <= 600.dp
        val h = if (!phone) (maxWidth * 0.45f).coerceAtMost(520.dp) else maxWidth * (9f / 16f)
        // The artwork fades out at the bottom into the glowing page behind.
        Box(Modifier.fillMaxWidth().height(h).sharedArt(sharedKey)) {
            Box(Modifier.fillMaxSize().fadeOutBottom(if (phone) 0.25f else 0.5f)) {
                if (title != null) Artwork(title.background ?: title.poster, title.name, Modifier.fillMaxSize(), showFallbackText = false)
                else Shimmer(Modifier.fillMaxSize())
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.25f to Color.Transparent)))
        }
    }
}

/** Each rating site's score in that site's own colours. */
@OptIn(ExperimentalLayoutApi::class)
/** The official age rating as an outlined plate, with the board's reasons beside it ("Violence · Language"). */
@Composable
internal fun AgeBadge(r: com.dipash.app.core.data.metadata.ContentRating, centre: Boolean) {
    val c = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text(
            r.code, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = c.onBackground,
            modifier = Modifier.border(1.dp, c.onBackground.copy(alpha = 0.55f), RoundedCornerShape(4.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
        )
        r.reasonLine?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = if (centre) androidx.compose.ui.text.style.TextAlign.Center else null, modifier = Modifier.weight(1f, fill = false))
        }
    }
}

@Composable
internal fun RatingBadges(
    scores: List<ExternalRating>, centre: Boolean = false,
    /** What the numbers sit on (the page, with the cover's tint on light pages: see [RatingInk.behind]). */
    behind: Color = MaterialTheme.colorScheme.background,
) {
    // One line, centred when it fits; when a title has more scores than fit it scrolls sideways, and the edges fade so a
    // badge is never simply cut off.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val scroll = androidx.compose.foundation.rememberScrollState()
    val fade = Modifier.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val w = 28.dp.toPx()
        if (scroll.value > 0) drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = w), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        if (scroll.value < scroll.maxValue) drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - w, endX = size.width), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
    }
    // Shrink everything together just enough to fit the line (down to 72%); only past that does it scroll.
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold)
    val valueStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val k = androidx.compose.runtime.remember(scores, maxWidth, labelStyle, valueStyle) {
        with(density) {
            val natural = scores.sumOf { r ->
                (measurer.measure(ratingStyle(r).label, labelStyle).size.width + measurer.measure(r.display, valueStyle).size.width).toDouble() + (10 + 6).dp.toPx()
            } + 12.dp.toPx() * (scores.size - 1).coerceAtLeast(0)
            RatingFit.scale(natural.toFloat(), maxWidth.toPx())
        }
    }
    Row(fade.horizontalScroll(scroll).widthIn(min = maxWidth), horizontalArrangement = Arrangement.spacedBy(12.dp * k, if (centre) Alignment.CenterHorizontally else Alignment.Start), verticalAlignment = Alignment.CenterVertically) {
        scores.forEach { r ->
            val (label, labelBg, labelInk, brandInk) = ratingStyle(r)
            val valueInk = RatingInk.readable(brandInk, behind)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label, style = labelStyle.copy(fontSize = labelStyle.fontSize * k), color = labelInk, maxLines = 1, softWrap = false,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(labelBg).padding(horizontal = 5.dp * k, vertical = 1.dp),
                )
                Spacer(Modifier.width(6.dp * k))
                Text(r.display, style = valueStyle.copy(fontSize = valueStyle.fontSize * k), color = valueInk, maxLines = 1, softWrap = false)
            }
        }
    }
    }
}

/**
 * The colour of a rating's number. The badge keeps its brand colours; the number beside it is drawn on the page,
 * where a brand colour like IMDb's yellow is faint on a light theme (owner). On light pages it is darkened, same
 * hue, until it reads at 4.5:1 or better; dark pages keep the brand colours as they are.
 */
object RatingInk {
    const val MIN_CONTRAST = 4.5

    fun readable(brand: Color, behind: Color): Color {
        val light = com.dipash.app.core.design.contrast(behind, Color.Black) > com.dipash.app.core.design.contrast(behind, Color.White)
        if (!light || com.dipash.app.core.design.contrast(brand, behind) >= MIN_CONTRAST) return brand
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(brand.toArgb(), hsv)
        var v = hsv[2]
        while (v > 0f) {
            v = (v - 0.02f).coerceAtLeast(0f)
            val c = Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], v)))
            if (com.dipash.app.core.design.contrast(c, behind) >= MIN_CONTRAST) return c
        }
        return Color.Black
    }

    /**
     * The darkest the page gets under the numbers: on light pages the cover's colours drift over the page in two
     * pools, so the darkest spot of that glow (at full strength) is what the number must read on. Dark pages: the page.
     */
    fun behind(page: Color, glow: com.dipash.app.core.design.components.ArtworkGlow?, dark: Boolean): Color {
        if (dark || glow == null) return page
        val (top, bottom) = com.dipash.app.core.design.components.washTargets(page, glow, dark = false)
        // The Journal's paper glow is the stronger of the two light ones, so it stands for both.
        return com.dipash.app.core.design.components.glowSpots(page, top, bottom, dark = false, editorial = true, sTop = 1f)
            .maxBy { com.dipash.app.core.design.contrast(it, Color.White) }
    }
}

/** How much the rating badges shrink to fit one line: never below [MIN], never above 1. */
object RatingFit {
    const val MIN = 0.72f
    /** A few percent spare, for rounding and font hinting. */
    fun scale(natural: Float, available: Float): Float =
        if (natural <= 0f || natural * 1.03f <= available) 1f else (available / (natural * 1.03f)).coerceIn(MIN, 1f)
}

internal data class RatingStyle(val label: String, val labelBg: Color, val labelInk: Color, val valueInk: Color)

internal fun ratingStyle(r: ExternalRating): RatingStyle = when (r.source) {
    RatingSource.Imdb -> RatingStyle("IMDb", Color(0xFFF5C518), Color.Black, Color(0xFFF5C518))
    RatingSource.Tmdb -> RatingStyle("TMDB", Color(0xFF0D253F), Color(0xFF01B4E4), Color(0xFF01B4E4))
    RatingSource.Tomatoes -> {
        val fresh = (if (r.value <= 10) r.value * 10 else r.value) >= 60
        RatingStyle(if (fresh) "Fresh" else "Rotten", Color(0xFFFA320A), Color.White, if (fresh) Color(0xFFFA5A3C) else Color(0xFF7FB800))
    }
    RatingSource.Audience -> RatingStyle("Audience", Color(0xFFFFB400), Color.Black, Color(0xFFFFB400))
    RatingSource.Metacritic -> {
        val c = when { r.value >= 61 -> Color(0xFF66CC33); r.value >= 40 -> Color(0xFFFFCC33); else -> Color(0xFFFF4C4C) }
        RatingStyle("Metacritic", c, Color.Black, c)
    }
    RatingSource.Letterboxd -> RatingStyle("Letterboxd", Color(0xFF14181C), Color(0xFF00E054), Color(0xFF40BCF4))
    RatingSource.Trakt -> RatingStyle("Trakt", Color(0xFFED1C24), Color.White, Color(0xFFFF5A5F))
    RatingSource.Mal -> RatingStyle("MAL", Color(0xFF2E51A2), Color.White, Color(0xFF6E8FD8))
}

private data class CrewItem(val role: String, val name: String, val personId: Int?, val photo: String? = null, val cast: Boolean = false)

/** People as photo boxes in a row that scrolls sideways; with TMDB, each opens the person's page. */
@Composable
private fun PeopleRow(items: List<CrewItem>, onPerson: (Int) -> Unit, tag: String) {
    val c = MaterialTheme.colorScheme
    val s = Dipash.spacing
    LazyRow(Modifier.focusRow().testTag(tag), contentPadding = PaddingValues(horizontal = s.screen - 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(items.size) { i ->
            val item = items[i]
            val id = item.personId
            Column(
                // No box around each person (owner): a larger photo with the name under it.
                Modifier.width(104.dp).then(if (id != null) Modifier.focusRing(MaterialTheme.shapes.small) else Modifier).clip(MaterialTheme.shapes.small)
                    .then(if (id != null) Modifier.clickable { onPerson(id) } else Modifier)
                    .padding(horizontal = 2.dp, vertical = 6.dp)
                    .testTag("personBox"),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(88.dp).clip(CircleShape).background(com.dipash.app.core.design.components.personBrush(item.name)), contentAlignment = Alignment.Center) {
                    // No photo: a soft colour picked from the name with the initials, instead of a flat dark circle.
                    Text(item.name.split(' ').mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""), style = MaterialTheme.typography.titleLarge, color = Color.White.copy(alpha = 0.92f))
                    if (item.photo != null) Artwork(item.photo, item.name, Modifier.fillMaxSize(), showFallbackText = false, alignment = com.dipash.app.core.design.components.FaceAlignment)
                }
                Spacer(Modifier.height(8.dp))
                Text(item.name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                if (item.role.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(if (item.cast) item.role else item.role.uppercase(), style = MaterialTheme.typography.labelSmall, color = if (item.cast) c.onSurfaceVariant else c.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

/** Trailers and teasers as 16:9 pictures with a play mark; a tap opens the video on YouTube. */
@Composable
private fun VideoRow(videos: List<com.dipash.app.core.data.metadata.TmdbVideo>, onTrailer: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    val s = Dipash.spacing
    LazyRow(Modifier.focusRow().testTag("videosRow"), contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(videos.size) { i ->
            val v = videos[i]
            Column(Modifier.width(236.dp).pressable { onTrailer(v.key) }) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small)) {
                    Artwork(v.thumbnail, v.name, Modifier.fillMaxSize(), showFallbackText = false)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)))))
                    Box(Modifier.align(Alignment.Center).size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.PlayArrow, "Play ${v.type.lowercase()}", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Text(
                        v.type.uppercase(), style = MaterialTheme.typography.labelSmall, color = Color.White,
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(CircleShape)
                            .background(if (v.type == "Trailer") c.primary.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.55f)).padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                Text(v.name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                v.published?.take(10)?.let { d -> Text(d.take(4), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant) }
            }
        }
    }
}

@Composable
private fun Credits(label: String, names: List<String>) {
    if (names.isEmpty()) return
    Spacer(Modifier.height(14.dp))
    Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(3.dp))
    Text(names.take(8).joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
}

@Composable
private fun TitleRow(title: String, titles: List<Title>, onOpen: (Title) -> Unit, subtitle: String? = null) {
    Column(Modifier.padding(top = Dipash.spacing.section)) {
        SectionHeader(title, subtitle = subtitle)
        PosterRow(titles, onOpen)
    }
}

@Composable
private fun Episodes(d: TitleDetails, watched: Set<Pair<Int, Int>>, seasonInfo: List<SeasonInfo>, onEpisode: (Episode) -> Unit, onToggleWatched: (Episode) -> Unit, onFiles: (Episode) -> Unit) {
    val s = Dipash.spacing
    val c = MaterialTheme.colorScheme
    val seasons = d.seasons
    var season by rememberSaveable(d.title.id) { mutableStateOf(seasons.firstOrNull() ?: 1) }
    // Cinema Journal: a kicker and the season in the display face, the seasons as words with a brass line under the one shown.
    val journal = com.dipash.app.core.design.LocalJournal.current && !LocalTv.current
    Column(Modifier.padding(top = s.section)) {
        if (journal) {
            com.dipash.app.core.design.components.JournalHeading("The episodes", if (season == 0) "Specials" else "Season $season", edge = s.screen)
            LazyRow(Modifier.focusRow().testTag("journalSeasons"), contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                items(seasons) { n ->
                    val on = n == season
                    Column(Modifier.clickable(role = androidx.compose.ui.semantics.Role.Tab) { season = n }.padding(vertical = 6.dp)) {
                        Text(
                            if (n == 0) "SPECIALS" else "SEASON $n", style = com.dipash.app.core.design.components.JournalKicker.copy(fontSize = 12.sp),
                            color = if (on) c.onBackground else c.onSurfaceVariant,
                        )
                        Box(Modifier.padding(top = 6.dp).width(28.dp).height(1.5.dp).background(if (on) c.primary else Color.Transparent))
                    }
                }
            }
        } else {
            Text("Episodes", style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.padding(horizontal = s.screen))
            Spacer(Modifier.height(s.md))
            LazyRow(Modifier.focusRow(), contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(seasons) { n -> Pill(if (n == 0) "Specials" else "Season $n", selected = n == season, onClick = { season = n }) }
            }
        }
        val episodes = d.episodes.filter { it.season == season }
        val info = seasonInfo.firstOrNull { it.number == season }
        if (info != null && (info.poster != null || !info.overview.isNullOrBlank())) {
            Row(Modifier.padding(start = s.screen, end = s.screen, top = s.lg)) {
                if (info.poster != null) {
                    Artwork(info.poster, info.name, Modifier.width(72.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small))
                    Spacer(Modifier.width(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(info.name, style = MaterialTheme.typography.titleSmall, color = c.onBackground)
                    val seen = episodes.count { (it.season to it.number) in watched }
                    Text(
                        listOfNotNull(info.airDate?.take(4), "${episodes.size} episodes", if (seen > 0) "$seen watched" else null).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant,
                    )
                    if (!info.overview.isNullOrBlank()) {
                        Text(info.overview, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(s.lg))
        Text(
            "Tap to play · list button for all files · hold to mark watched.", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = s.screen, vertical = 2.dp),
        )
        // Safe Story Mode: nothing about episodes past the next one to watch.
        val safe = com.dipash.app.core.design.components.LocalSafeStory.current
        val hidden = remember(safe, d.episodes, watched) { if (safe) com.dipash.app.core.design.components.SafeStory.hidden(d.episodes, watched) else emptySet() }
        episodes.forEach { e -> EpisodeRow(e, (e.season to e.number) in watched, { onEpisode(e) }, { onToggleWatched(e) }, { onFiles(e) }, hidden = (e.season to e.number) in hidden, journal = journal) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EpisodeRow(e: Episode, watched: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, onFiles: () -> Unit, hidden: Boolean = false, journal: Boolean = false) {
    val s = Dipash.spacing
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().focusRing(MaterialTheme.shapes.small, grow = 1f).menuKey(onLongClick).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = s.screen, vertical = 8.dp)) {
        Box(Modifier.width(132.dp).aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small)) {
            if (hidden) {
                // Picture withheld (Safe Story Mode), not just blurred, so nothing leaks on older phones either.
                Box(Modifier.fillMaxSize().background(c.surfaceVariant), contentAlignment = Alignment.Center) {
                    Text("E${e.number}", style = MaterialTheme.typography.titleMedium, color = c.onSurfaceVariant)
                }
            } else Artwork(e.thumbnail, "E${e.number}", Modifier.fillMaxSize())
            if (watched) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
                Icon(
                    Icons.Filled.Check, "Watched", tint = Color.Black,
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(20.dp).clip(CircleShape).background(c.primary).padding(2.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            if (journal) {
                // Journal: "EPISODE 3 · 2019-05-01" in small capitals over the name in the display face.
                Text(
                    listOfNotNull("EPISODE ${e.number}", e.released, if (watched) "WATCHED" else null).joinToString(" · "),
                    style = com.dipash.app.core.design.components.JournalKicker.copy(fontSize = 10.sp), color = if (watched) c.primary else c.onSurfaceVariant,
                )
                Text(
                    if (hidden) "Episode ${e.number}" else e.name, style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 22.sp),
                    color = if (watched) c.onSurfaceVariant else c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp),
                )
            } else {
            Text(if (hidden) "Episode ${e.number}" else "${e.number}. ${e.name}", style = MaterialTheme.typography.titleSmall, color = if (watched) c.onSurfaceVariant else c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val line = listOfNotNull(e.released, if (watched) "Watched" else null).joinToString(" · ")
            if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = if (watched) c.primary else c.onSurfaceVariant)
            }
            if (hidden) Text("Hidden until you get here", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
            else if (!e.overview.isNullOrBlank()) {
                if (journal) com.dipash.app.core.design.components.JournalExpandableText(e.overview, "ep:${e.id}", 2, MaterialTheme.typography.bodySmall, c.onSurfaceVariant, Modifier.padding(top = 2.dp), more = "Full synopsis")
                else Text(e.overview, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
        // Every file for this episode, with sizes, instead of the one-tap pick.
        Box(
            Modifier.padding(start = 6.dp).align(Alignment.CenterVertically).focusRing(CircleShape, grow = 1.1f).size(40.dp).clip(CircleShape)
                .background(c.surfaceVariant.copy(alpha = 0.7f)).clickable(onClickLabel = "Choose a file", onClick = onFiles),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.List, "Files for episode ${e.number}", Modifier.size(20.dp), tint = c.onBackground) }
    }
}

@Composable
private fun DetailsPlaceholder() {
    val s = Dipash.spacing
    Column(Modifier.padding(horizontal = s.screen)) {
        Shimmer(Modifier.size(240.dp, 56.dp)); Spacer(Modifier.height(14.dp))
        Shimmer(Modifier.size(200.dp, 14.dp)); Spacer(Modifier.height(20.dp))
        Shimmer(Modifier.size(260.dp, 46.dp)); Spacer(Modifier.height(20.dp))
        repeat(4) { Shimmer(Modifier.fillMaxWidth().height(14.dp)); Spacer(Modifier.height(8.dp)) }
    }
}

/** A round button with a small label under it (the row under Play). */
@Composable
private fun LabelledAction(label: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        content()
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The Trailer button: the studio's own trailer from TMDB when there is one, else the catalogue's trailer. */
internal fun officialTrailer(videos: List<com.dipash.app.core.data.metadata.TmdbVideo>?, fallback: String?): String? =
    videos?.firstOrNull { it.type == "Trailer" }?.key ?: videos?.firstOrNull()?.key ?: fallback

/**
 * Journal: a brass kicker ("THE FEATURE PRESENTATION"), the title in the display face rather than the logo, and the
 * genres in small capitals. The facts, ratings and buttons follow as on the usual page.
 */
@Composable
private fun JournalTitleBlock(t: Title) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("journalTitle")) {
        Text(
            if (t.type == TitleType.Series) "THE FEATURE SERIES" else "THE FEATURE PRESENTATION",
            style = com.dipash.app.core.design.components.JournalKicker, color = c.primary,
        )
        Text(t.name, style = MaterialTheme.typography.displayMedium, color = c.onBackground, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        val genres = t.genres.take(3).joinToString(" · ").uppercase()
        if (genres.isNotBlank()) {
            Text(genres, style = com.dipash.app.core.design.components.JournalKicker.copy(letterSpacing = 1.2.sp), color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

/**
 * Journal: the title's own story set like an article's opening. Its first sentence is the pull quote, in the display
 * face beside a brass rule; the rest follows as body text (Show more). Nothing is written for the film, only laid out.
 */
@Composable
private fun JournalIntro(id: String, overview: String) {
    val c = MaterialTheme.colorScheme
    val (quote, rest) = remember(overview) { journalSplit(overview) }
    Column(Modifier.padding(top = 22.dp).testTag("journalIntro")) {
        Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(c.primary))
            Text(
                quote, style = androidx.compose.ui.text.TextStyle(fontFamily = com.dipash.app.core.design.SerifDisplay, fontSize = 21.sp, lineHeight = 28.sp),
                color = c.onBackground, modifier = Modifier.padding(start = 14.dp),
            )
        }
        if (rest.isNotBlank()) {
            com.dipash.app.core.design.components.JournalExpandableText(rest, "intro:$id", 4, MaterialTheme.typography.bodyLarge, c.onBackground.copy(alpha = 0.86f), Modifier.padding(top = 14.dp))
        }
    }
}

/** First sentence of [overview] and the rest; a long first sentence (or none) keeps the whole text as the quote. */
internal fun journalSplit(overview: String): Pair<String, String> {
    val text = overview.trim()
    // The first stop at least 30 characters in, so "Dr. " or "Mr. " doesn't end the quote.
    val end = Regex("""[.!?…]["”’)]?\s+(?=\S)""").findAll(text).map { it.range.first + it.value.trimEnd().length }.firstOrNull { it >= 30 }
    if (end == null || end > 240) return text to ""
    return text.substring(0, end).trim() to text.substring(end).trim()
}

/** Journal: "DIRECTED BY" in small capitals over the names in the display face. */
@Composable
private fun JournalDirector(directors: List<String>, personId: Int?, onPerson: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 20.dp)) {
        Text("DIRECTED BY", style = com.dipash.app.core.design.components.JournalKicker, color = c.onSurfaceVariant)
        // The name opens their page when TMDB knows who they are (owner: no separate "more" link here).
        Text(
            directors.take(3).joinToString(", "), style = MaterialTheme.typography.titleLarge, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp).then(if (personId != null) Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { onPerson(personId) }.testTag("journalDirector") else Modifier),
        )
    }
}

/**
 * Journal: the way into Beyond the Frame, shown only when the film's Wikipedia article and Wikidata gave enough real
 * material. A rule, a brass kicker, a serif line and a link; never a button.
 */
@Composable
private fun BeyondTheFrameLink(frame: com.dipash.app.core.data.metadata.FrameArticle, onOpen: () -> Unit, watched: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 24.dp).fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onOpen).testTag("beyondTheFrameLink")) {
        androidx.compose.material3.HorizontalDivider(color = c.outline, thickness = 0.5.dp)
        Text("BEYOND THE FRAME", style = com.dipash.app.core.design.components.JournalKicker, color = c.primary, modifier = Modifier.padding(top = 14.dp))
        Text("Every film has another story.", style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.padding(top = 4.dp))
        val n = frame.stories.size
        val after = watched && (frame.ending != null || frame.interpretations.isNotEmpty())
        com.dipash.app.core.design.components.JournalLink(
            if (after) "Now you've seen it: After the Credits" else "$n ${if (n == 1) "story" else "stories"}, facts and more", "→", Modifier.padding(top = 2.dp), onClick = onOpen,
        )
    }
}

/**
 * Before You Watch: what's worth knowing before pressing play, without a word of plot. Facts only (TMDB, Wikidata,
 * the scores the page shows); a line with no real value is left out.
 */
@Composable
internal fun BeforeYouWatchCard(b: com.dipash.app.core.data.metadata.BeforeYouWatch, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    val kicker = com.dipash.app.core.design.components.JournalKicker
    Column(Modifier.padding(top = 24.dp).fillMaxWidth().testTag("journalBeforeYouWatch")) {
        androidx.compose.material3.HorizontalDivider(color = c.outline, thickness = 0.5.dp)
        Text("BEFORE YOU WATCH", style = kicker, color = c.primary, modifier = Modifier.padding(top = 14.dp))
        Text("Spoiler-free. Facts only.", style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
        @Composable
        fun line(label: String, value: String, extra: (@Composable () -> Unit)? = null) {
            Row(Modifier.padding(top = 10.dp).fillMaxWidth()) {
                Text(label.uppercase(), style = kicker.copy(fontSize = 9.sp, letterSpacing = 1.sp), color = c.onSurfaceVariant, modifier = Modifier.width(104.dp).padding(top = 3.dp))
                Column(Modifier.weight(1f)) {
                    Text(value, style = MaterialTheme.typography.bodyMedium, color = c.onBackground)
                    extra?.invoke()
                }
            }
        }
        b.runtimeMinutes?.let { m ->
            val len = if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
            line("Running time", len + (b.endsAround?.let { " · over around $it if you start now" } ?: ""))
        }
        b.certification?.let { line("Certificate", it + (b.advice?.let { a -> " · $a" } ?: "")) }
        if (b.mood.isNotEmpty()) Row(Modifier.padding(top = 10.dp).fillMaxWidth()) {
            Text("MOOD", style = kicker.copy(fontSize = 9.sp, letterSpacing = 1.sp), color = c.onSurfaceVariant, modifier = Modifier.width(104.dp).padding(top = 3.dp))
            Text(
                b.mood.joinToString("  ·  "), style = MaterialTheme.typography.bodyLarge.copy(fontFamily = com.dipash.app.core.design.SerifDisplay, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                color = c.onBackground, modifier = Modifier.weight(1f),
            )
        }
        b.ratings?.let { line("Ratings", it) }
        b.collection?.let { col ->
            line("Series", col, b.startWith?.let { first ->
                { com.dipash.app.core.design.components.JournalLink("It begins with ${first.name}", "→", Modifier.testTag("journalStartWith")) { onOpen(first) } }
            })
        }
        b.basedOn?.let { line("Based on", it) }
        b.subject?.let { line("About", it.replaceFirstChar { ch -> ch.uppercase() }) }
        b.language?.let { line("Original language", it) }
        b.style?.let { line("Director", it) }
    }
}
