package com.dipash.app.feature.tv

import com.dipash.app.core.data.home.HomeLayout
import com.dipash.app.feature.home.HomeViewModel
import com.dipash.app.feature.home.readyTitles

import com.dipash.app.core.design.components.AmbientGlow
import com.dipash.app.core.design.components.rememberArtworkGlow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.home.HeroLogo
import com.dipash.app.feature.home.HomeUiState
import com.dipash.app.feature.home.UpNext
import kotlinx.coroutines.delay
import coil3.request.crossfade
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.key
import kotlinx.coroutines.launch

/**
 * The TV Home screen, made for a remote from the sofa (owner: "a perfect TV app, not patch work").
 *
 * The top of the screen shows the title the remote is on: its picture on the right, fading into the page, and its
 * logo, facts and story on the left. Below, rows of cards, Continue Watching first. Moving down brings the next row up
 * to the same place, so the eye never chases the focus around the screen. The picture changes only once the remote
 * has rested on a card for a moment, with one soft fade, and nothing moves by itself (owner: the sliding carousel's
 * flicker could set off a migraine).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvHome(
    state: HomeUiState,
    onOpen: (Title) -> Unit,
    onResume: (PlaybackEntry) -> Unit,
    onUpNext: (UpNext) -> Unit,
    modifier: Modifier = Modifier,
    /** One-tap Play for a film (the Journal's "Watch film"); null opens the title page instead. */
    onWatch: ((Title) -> Unit)? = null,
    /** Save to or remove from your list (the Journal's "Save"); null hides the button. */
    onToggleSave: ((Title) -> Unit)? = null,
    /** The Journal's blocks from your own films (Cinema Journal on TV only). */
    extras: com.dipash.app.core.data.journal.JournalExtras? = null,
    onPerson: (Int) -> Unit = {},
    onOrganise: () -> Unit = {},
    /** Your Year in Film's card: (year, open) — open it, or dismiss it for that year. */
    onYear: (Int, Boolean) -> Unit = { _, _ -> },
    /** A ready-made row came near the screen: load it (once). */
    onNeedReady: (String) -> Unit = {},
    /** A ready-made row needs a TMDB key: open Settings. */
    onTmdbSettings: () -> Unit = {},
    /** One film tonight's "Another". */
    onAnother: () -> Unit = {},
) {
    // Cinema Journal on TV (Settings → Appearance): its own Home, read like an edition. Off: this classic Home, unchanged.
    if (com.dipash.app.core.design.LocalTvJournal.current) {
        TvJournalHome(state, onOpen, onResume, onUpNext, onWatch, onToggleSave, extras, onPerson, modifier, onOrganise = onOrganise, onYear = onYear,
            onNeedReady = onNeedReady, onTmdbSettings = onTmdbSettings, onAnother = onAnother)
    } else {
        TvClassicHome(state, onOpen, onResume, onUpNext, modifier, onOrganise, onYear, onNeedReady, onTmdbSettings, onWatch, onAnother)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvClassicHome(
    state: HomeUiState,
    onOpen: (Title) -> Unit,
    onResume: (PlaybackEntry) -> Unit,
    onUpNext: (UpNext) -> Unit,
    modifier: Modifier,
    onOrganise: () -> Unit = {},
    onYear: (Int, Boolean) -> Unit = { _, _ -> },
    onNeedReady: (String) -> Unit = {},
    onTmdbSettings: () -> Unit = {},
    onWatch: ((Title) -> Unit)? = null,
    onAnother: () -> Unit = {},
) {
    val rows = remember(state) { tvRows(state) }
    val bg = MaterialTheme.colorScheme.background
    // Where the remote was (row, card), kept with the screen so Back from a title page lands on the same card.
    // Plain fields, not observed state: a remote press must not recompose the whole screen (owner: "it hangs").
    val spot = rememberSaveable(saver = TvSpot.Saver) { TvSpot() }
    // The card the remote is on, and the title shown at the top. Only the hero parts read them.
    val focused = remember { mutableStateOf<TvCardItem?>(null) }
    // The hero follows the focus after it rests for a moment, so flicking along a row doesn't flash pictures past.
    val hero = remember { mutableStateOf<TvCardItem?>(null) }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { focused.value }.collectLatest { f ->
            if (f == null) return@collectLatest
            if (hero.value != null) delay(HERO_SETTLE_MS)
            hero.value = f
        }
    }
    LaunchedEffect(rows) { if (hero.value == null) hero.value = rows.firstOrNull()?.items?.firstOrNull() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = spot.row.coerceAtMost((rows.size - 1).coerceAtLeast(0)))
    val scope = rememberCoroutineScope()
    val restore = remember { FocusRequester() }
    var restored by remember { mutableStateOf(false) }
    // When the focused card goes away (a "Loading…" card replaced by posters, or a ready-made row hidden because its
    // titles are already on Home), the remote moves to the same place in that row, or to the next row: never nowhere.
    var refocus by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // Only when the rows really held the focus as they changed (read while composing the change, before the old card
    // is removed): with the remote in the side menu, a row updating in the background must not pull it back.
    val inRows = remember { TvFocusHeld() }
    val heldAtChange = remember(rows) { inRows.held }
    LaunchedEffect(rows) {
        val key = focused.value?.key ?: return@LaunchedEffect
        if (!heldAtChange || !restored || rows.isEmpty() || rows.any { r -> r.items.any { it.key == key } }) return@LaunchedEffect
        val r = spot.row.coerceIn(0, rows.lastIndex)
        val i = spot.item.coerceIn(0, rows[r].items.lastIndex)
        spot.row = r; spot.item = i
        refocus = r to i
        // The row may be off the screen (not composed): bring it into view first, as moving there by remote would.
        if (list.layoutInfo.visibleItemsInfo.none { it.index == r }) list.scrollToItem(r)
        for (f in 0 until 8) {
            androidx.compose.runtime.withFrameNanos { }
            if (f >= 1 && runCatching { restore.requestFocus() }.isSuccess) break
        }
        refocus = null
    }

    Box(modifier.fillMaxSize().background(bg).testTag("tvHome")) {
        // The colours of the focused title's picture spread over the whole page as a soft glow, as on the phone Home.
        TvHeroGlow(hero)
        // The glow eases in from the side menu's dark edge instead of starting at a hard line.
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to bg, 0.09f to bg.copy(alpha = 0f))))
        TvHeroBackdrop(hero)
        Column(Modifier.fillMaxSize()) {
            TvHeroInfo(hero, Modifier.padding(start = TvDims.edge, top = 30.dp, end = TvDims.edge, bottom = 22.dp).height(TvDims.heroInfo))
            if (rows.isEmpty()) {
                Text(
                    if (state.feeds.loading) "Loading…" else state.feeds.error ?: "Nothing to show yet. Add a catalogue in Settings → Add-ons.",
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    modifier = Modifier.padding(start = TvDims.edge, top = 24.dp),
                )
            }
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxWidth().weight(1f).onFocusChanged { inRows.held = it.hasFocus }.testTag("tvRows"),
                contentPadding = PaddingValues(bottom = 200.dp),
                verticalArrangement = Arrangement.spacedBy(TvDims.rowGap),
            ) {
                val rowKeys = com.dipash.app.core.design.components.uniqueKeys(rows) { it.key }
                itemsIndexed(rows, key = { i, _ -> rowKeys[i] }) { rowIndex, row ->
                    // A ready-made row loads once its place is composed (on or near the screen).
                    if (com.dipash.app.core.data.home.ReadyRows.isReady(row.key)) {
                        val notAsked = state.ready[row.key] == null
                        LaunchedEffect(row.key, notAsked) { if (notAsked) onNeedReady(row.key) }
                    }
                    TvCardRow(
                        row = row,
                        restoreAt = refocus?.let { (r, i) -> if (r == rowIndex) i else -1 } ?: if (!restored && rowIndex == spot.row) spot.item else -1,
                        restore = restore,
                        onFocused = { itemIndex, item ->
                            focused.value = item
                            spot.row = rowIndex; spot.item = itemIndex
                            // The focused row moves up to the top of the rows area.
                            if (list.firstVisibleItemIndex != rowIndex || list.firstVisibleItemScrollOffset != 0) {
                                scope.launch { list.animateScrollToItem(rowIndex) }
                            }
                        },
                        onClick = { item ->
                            when (val a = item.action) {
                                is TvCardAction.Open -> onOpen(a.title)
                                is TvCardAction.Resume -> onResume(a.entry)
                                is TvCardAction.Next -> onUpNext(a.upNext)
                                TvCardAction.Organise -> onOrganise()
                                is TvCardAction.Year -> onYear(a.year, a.open)
                                is TvCardAction.ReadyNote -> if (a.needsKey) onTmdbSettings()
                                is TvCardAction.Play -> onWatch?.invoke(a.title) ?: onOpen(a.title)
                                TvCardAction.Another -> onAnother()
                            }
                        },
                    )
                }
            }
        }
        // Start on the card the remote was on (the first card the first time), once the rows exist.
        LaunchedEffect(rows.isNotEmpty()) {
            if (rows.isNotEmpty() && !restored) {
                // Two drawn frames, so the rows are laid out and the card exists (frames, not a fixed wait).
                repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                runCatching { restore.requestFocus() }
                restored = true
            }
        }
    }
}

/** One card on TV Home: what it shows and what OK does. */
@Stable
data class TvCardItem(
    val key: String,
    val title: String,
    /** Under the title on the info side: "2024 · Drama · ★ 7.9", or "S2 E3 · 24 min left". */
    val facts: String,
    val story: String?,
    val poster: String?,
    val backdrop: String?,
    /** For the logo in the info area. */
    val heroTitle: Title?,
    val progress: Float? = null,
    val wide: Boolean = false,
    val action: TvCardAction,
)

sealed interface TvCardAction {
    data class Open(val title: Title) : TvCardAction
    data class Resume(val entry: PlaybackEntry) : TvCardAction
    data class Next(val upNext: UpNext) : TvCardAction
    /** Opens Organise Home rows (the last card on TV Home). */
    data object Organise : TvCardAction
    /** Your Year in Film's card: open it, or dismiss it for that year. */
    data class Year(val year: Int, val open: Boolean) : TvCardAction
    /** A ready-made row's note card (loading, offline, or needs a TMDB key: OK opens Settings). */
    data class ReadyNote(val id: String, val needsKey: Boolean) : TvCardAction
    /** One film tonight's Play card: starts the film only when the user presses OK (the normal Play path). */
    data class Play(val title: Title) : TvCardAction
    /** One film tonight's Another card (there only while others are left). */
    data object Another : TvCardAction
}

/** One film tonight's row on TV: the film (OK opens its page), Play, and Another while any are left. */
const val TONIGHT_ROW = "pick"

data class TvRowModel(val key: String, val heading: String, val items: List<TvCardItem>)

const val ORGANISE_ROW = "organise"
const val YEAR_ROW = "year"

/** The rows in the user's order (by default: Continue Watching, Continue Series, Featured, Your Watchlist, then the catalogues). */
fun tvRows(state: HomeUiState): List<TvRowModel> {
    val f = state.feeds
    val out = mutableListOf<TvRowModel>()
    fun titles(key: String, heading: String, list: List<Title>) {
        if (list.isNotEmpty()) out += TvRowModel(key, heading, list.distinctBy { it.id }.map { it.toCard(key) })
    }
    // In the order the user chose (Organise Home rows); hidden rows are skipped (and weren't fetched).
    val readyTitles = state.readyTitles(state.order(tv = true).map { it.id })
    fun note(id: String, heading: String, title: String, facts: String, story: String, needsKey: Boolean = false) {
        out += TvRowModel(id, heading, listOf(TvCardItem("$id:note", title, facts, story, null, null, null, action = TvCardAction.ReadyNote(id, needsKey))))
    }
    state.order(tv = true).forEach { r ->
        when (r.id) {
            HomeLayout.CONTINUE -> if (state.continueWatching.isNotEmpty()) out += TvRowModel("continue", r.title, state.continueWatching.map { e ->
                val poster = e.imdbId?.let { state.posters[it] } ?: e.poster
                val left = e.remainingMs / 60_000
                TvCardItem(
                    key = "continue:" + e.key, title = e.displayName,
                    facts = listOfNotNull(e.episode?.let { (s, n) -> "S$s E$n" }, if (left > 0) "$left min left" else null).joinToString("  ·  "),
                    story = e.episodeLine?.substringAfter(" · ", "")?.ifEmpty { null },
                    poster = poster, backdrop = e.artwork, heroTitle = e.imdbId?.let { Title(it, if (e.episode != null) TitleType.Series else TitleType.Movie, e.displayName) },
                    progress = e.progress, wide = true, action = TvCardAction.Resume(e),
                )
            })
            HomeLayout.UP_NEXT -> if (state.upNext.isNotEmpty()) out += TvRowModel("upnext", r.title, state.upNext.map { u ->
                TvCardItem(
                    key = "upnext:" + u.target.videoId, title = u.show.name,
                    facts = "Next  ·  S${u.episode.season} E${u.episode.number}  ·  ${u.episode.name}",
                    story = u.show.overview, poster = u.show.poster, backdrop = u.show.background, heroTitle = u.show,
                    action = TvCardAction.Next(u),
                )
            })
            HomeLayout.YEAR -> state.yearCard?.let { y -> out += TvRowModel(YEAR_ROW, r.title, listOf(
                TvCardItem(key = "year:open", title = "Open your $y", facts = "Your Year in Film", story = "What you finished, who you kept coming back to, and the moments you saved. Made on this TV.",
                    poster = null, backdrop = null, heroTitle = null, action = TvCardAction.Year(y, open = true)),
                TvCardItem(key = "year:dismiss", title = "Not now", facts = "Hide this card for $y", story = "It's always in Collection.",
                    poster = null, backdrop = null, heroTitle = null, action = TvCardAction.Year(y, open = false)),
            )) }
            HomeLayout.PICK -> state.tonight?.let { t -> out += TvRowModel(TONIGHT_ROW, r.title, listOfNotNull(
                TvCardItem(key = "$TONIGHT_ROW:${t.title.id}", title = t.title.name, facts = listOfNotNull(t.title.year, "Film").joinToString("  ·  "),
                    story = t.reason, poster = t.title.poster, backdrop = t.title.background, heroTitle = t.title, action = TvCardAction.Open(t.title)),
                TvCardItem(key = "$TONIGHT_ROW:play", title = "Play", facts = t.title.name, story = t.reason,
                    poster = null, backdrop = t.title.background, heroTitle = t.title, action = TvCardAction.Play(t.title)),
                if (t.anotherLeft > 0) TvCardItem(key = "$TONIGHT_ROW:another", title = "Another", facts = "${t.anotherLeft} left tonight",
                    story = t.anotherLine, poster = null, backdrop = null, heroTitle = null, action = TvCardAction.Another) else null,
            )) }
            HomeLayout.FEATURED -> titles("featured", r.title, f.featured)
            HomeLayout.WATCHLIST -> titles("watchlist", r.title, state.watchlist)
            HomeLayout.PICKED -> state.because.filter { it.heading == HomeViewModel.PICKED_HEADING }.forEach { titles("because-" + it.heading, r.title, it.items) }
            HomeLayout.BECAUSE -> state.because.filter { it.heading != HomeViewModel.PICKED_HEADING }.forEach { titles("because-" + it.heading, it.heading, it.items) }
            HomeLayout.MOVIES -> titles("movies", r.title, f.trendingMovies)
            HomeLayout.SERIES -> titles("series", r.title, f.trendingSeries)
            HomeLayout.NEW -> titles("new", r.title, f.newReleases)
            HomeLayout.TOP -> titles("top", r.title, f.topRated)
            else -> if (com.dipash.app.core.data.home.ReadyRows.isReady(r.id)) when (state.ready[r.id]) {
                null, com.dipash.app.core.data.home.ReadyState.Loading -> note(r.id, r.title, "Loading…", "", "")
                com.dipash.app.core.data.home.ReadyState.NeedsKey -> note(r.id, r.title, "Needs a TMDB key", "Select to open Settings",
                    "This row comes from TMDB and needs your own TMDB key.", needsKey = true)
                com.dipash.app.core.data.home.ReadyState.Unavailable -> note(r.id, r.title, "Couldn't load this row", "Offline",
                    "It will try again when you're back online.")
                is com.dipash.app.core.data.home.ReadyState.Loaded -> readyTitles[r.id]?.let { titles(r.id, r.title, it) }
            } else state.addonRows.firstOrNull { HomeLayout.addonId(it.catalog.key) == r.id }?.let { titles("addon-" + it.catalog.key, r.title, it.items) }
        }
    }
    // Organise Home rows from Home itself (also in Settings → Appearance), reachable with the remote.
    if (out.isNotEmpty()) out += TvRowModel(ORGANISE_ROW, "Your Home", listOf(TvCardItem(
        key = "organise", title = "Organise Home rows", facts = "Move, rename or hide these rows",
        story = "Hidden rows aren't loaded, so Home opens faster.", poster = null, backdrop = null, heroTitle = null,
        action = TvCardAction.Organise,
    )))
    return out
}

internal fun Title.toCard(row: String) = TvCardItem(
    key = "$row:$id", title = name,
    facts = listOfNotNull(year, genres.take(2).joinToString(" · ").ifEmpty { null }, if (type == TitleType.Series) "Series" else null, rating?.let { "★ %.1f".format(it) })
        .joinToString("  ·  "),
    story = overview, poster = poster ?: background, backdrop = background ?: poster, heroTitle = this,
    action = TvCardAction.Open(this),
)

/** Moves the remote into the TV side menu, at the tab that is open; null outside the TV app. */
val LocalTvMenu = androidx.compose.runtime.compositionLocalOf<(() -> Unit)?> { null }

/** Sizes for a 1080p TV (960 × 540 dp), kept inside the screen's safe area. */
object TvDims {
    val edge = 48.dp
    val heroInfo = 236.dp
    val rowGap = 18.dp
    val poster = 98.dp
    val wide = 200.dp
}

private const val HERO_SETTLE_MS = 380L

/** Where the remote was on Home: plain fields, saved with the screen, never observed. */
/** Whether a part of the page holds the remote's focus (a plain field: written on focus changes, read when composing). */
internal class TvFocusHeld { var held = false }

/**
 * For the first row of buttons on a page whose top (a cover picture or a heading) can't take the remote: when the
 * remote lands here, the page goes back to its very top, so moving up always brings the whole top back instead of
 * stopping with it cut off. A moment after the focus move, so the list's own "bring it into view" doesn't undo it.
 */
/** For tests: the same modifier, reachable from the test sources. */
internal object TopWhenFocusedProbe {
    @Composable fun Modifier.probe(toTop: suspend () -> Unit): Modifier = tvTopWhenFocused(toTop)
}

@Composable
internal fun Modifier.tvTopWhenFocused(toTop: suspend () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val go = androidx.compose.runtime.rememberUpdatedState(toTop)
    // The wait and the scroll stop if the remote has already moved on (a held button, or two presses at once):
    // the page must never jump to the top under a card further down.
    val job = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    return onFocusChanged { f ->
        job[0]?.cancel()
        job[0] = if (f.hasFocus) scope.launch { delay(40); go.value() } else null
    }
}

internal class TvSpot(var row: Int = 0, var item: Int = 0) {
    companion object {
        val Saver = androidx.compose.runtime.saveable.listSaver<TvSpot, Int>({ listOf(it.row, it.item) }, { TvSpot(it[0], it[1]) })
    }
}

@Composable
private fun TvHeroGlow(hero: androidx.compose.runtime.State<TvCardItem?>) {
    val h = hero.value
    AmbientGlow(rememberArtworkGlow(h?.backdrop ?: h?.poster))
}

@Composable
private fun TvHeroBackdrop(hero: androidx.compose.runtime.State<TvCardItem?>) {
    Box(Modifier.fillMaxSize()) {
        // The picture melts away to the left and bottom (a mask, not a painted fade), so the glow shows through
        // instead of a dark band. The masked layer is kept as one picture, so it costs nothing while it stays put.
        Box(
            Modifier.align(Alignment.TopEnd).fillMaxWidth(0.70f).aspectRatio(16f / 9f)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.35f to Color.Black.copy(alpha = 0.4f), 0.7f to Color.Black), blendMode = BlendMode.DstIn)
                    drawRect(Brush.verticalGradient(0.4f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        ) {
            TvBackdropImage(hero.value?.backdrop)
        }
    }
}

/**
 * A big backdrop that changes in one short fade from the old picture to the new (the old one stays up while the new
 * one loads), with a single image on screen: no second picture kept alive, no placeholder flash.
 */
@Composable
internal fun TvBackdropImage(url: String?, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var shown by remember { mutableStateOf<coil3.memory.MemoryCache.Key?>(null) }
    // As with other artwork: if Cinemeta's image server has no picture, another source (TMDB, with the user's key) is asked once.
    var alternative by remember(url) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val model = remember(url, alternative) {
        (alternative ?: url)?.let {
            coil3.request.ImageRequest.Builder(context).data(ImageUrls.sized(it, ImageUrls.BACKDROP))
                .placeholderMemoryCacheKey(shown)
                .crossfade(TV_BACKDROP_FADE_MS)
                .build()
        }
    }
    if (model != null) coil3.compose.AsyncImage(
        model = model, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = modifier.fillMaxSize(),
        onSuccess = { shown = it.result.memoryCacheKey },
        onError = {
            if (alternative == null && com.dipash.app.core.design.components.ArtworkFallback.parse(url) != null) scope.launch {
                com.dipash.app.core.design.components.ArtworkFallback.alternative(url)?.let { alternative = it }
            }
        },
    )
}

private const val TV_BACKDROP_FADE_MS = 250

@Composable
private fun TvHeroInfo(hero: androidx.compose.runtime.State<TvCardItem?>, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    // The text changes at once: a cross-fade kept two copies of it drawing for 400 ms after every move.
    Column(modifier.widthIn(max = 470.dp).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
        val h = hero.value ?: return@Column
        key(h.key) {
            val t = h.heroTitle
            if (t?.logo != null) HeroLogo(t)
            else Text(h.title, style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (h.facts.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(h.facts, style = MaterialTheme.typography.titleSmall, color = c.onBackground.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            h.story?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.72f), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvCardRow(
    row: TvRowModel,
    restoreAt: Int,
    restore: FocusRequester,
    onFocused: (Int, TvCardItem) -> Unit,
    onClick: (TvCardItem) -> Unit,
    /** Names under the posters too (the Journal, which has no picture-and-story area above the rows). */
    named: Boolean = false,
    /** The row's heading; null keeps the classic one. */
    heading: (@Composable () -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = restoreAt.coerceAtLeast(0))
    // Coming into a row lands on the card last focused in it, or its first card the first time (not whichever card
    // happens to sit below the focus). Only a card on screen can take it; otherwise the usual search decides.
    val requesters = remember(row.key) { HashMap<Int, FocusRequester>() }
    // When cards go away (a "Loading…" card, One film tonight's Another), their requesters go too: entering the row
    // must never be sent to a card that's no longer there (that throws). Read when the focus enters, not composed.
    // A card counts only once it's really on the page (its effect runs after it's attached) and until it leaves.
    val items = androidx.compose.runtime.rememberUpdatedState(row.items)
    val attached = remember(row.key) { HashSet<String>() }
    requesters.keys.retainAll { it < row.items.size }
    var last by rememberSaveable(row.key) { mutableStateOf(restoreAt.coerceAtLeast(0)) }
    val menu = LocalTvMenu.current
    val rowScope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth()) {
        if (heading != null) heading() else Text(
            row.heading, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp), color = c.onBackground,
            modifier = Modifier.padding(start = TvDims.edge, bottom = 10.dp),
        )
        LazyRow(
            state = rowState,
            // Coming back into a row lands on the card last focused in it, not the first one.
            modifier = Modifier.fillMaxWidth()
                .focusProperties {
                    enter = {
                        val now = items.value
                        fun ready(i: Int) = now.getOrNull(i)?.key in attached && requesters[i] != null
                        val target = last.takeIf { i -> ready(i) && rowState.layoutInfo.visibleItemsInfo.any { it.index == i } }
                            ?: rowState.firstVisibleItemIndex.takeIf { ready(it) }
                        target?.let { requesters[it] } ?: FocusRequester.Default
                    }
                }
                .focusGroup()
                .testTag("tvRow:" + row.key),
            contentPadding = PaddingValues(horizontal = TvDims.edge, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val keys = com.dipash.app.core.design.components.uniqueKeys(row.items) { it.key }
            itemsIndexed(row.items, key = { i, _ -> keys[i] }) { i, item ->
                androidx.compose.runtime.DisposableEffect(item.key) { attached += item.key; onDispose { attached -= item.key } }
                TvCard(
                    item,
                    named = named,
                    modifier = Modifier.then(if (i == restoreAt) Modifier.focusRequester(restore) else Modifier)
                        .focusRequester(requesters.getOrPut(i) { FocusRequester() })
                        .onFocusChanged { if (it.isFocused) { last = i; onFocused(i, item) } }
                        // Left from the first card opens the side menu.
                        .then(if (i == 0 && menu != null) Modifier.onPreviewKeyEvent {
                            // After the key has been handled: a focus move asked for in the middle of one is dropped.
                            if (it.key == Key.DirectionLeft) { if (it.type == KeyEventType.KeyDown) rowScope.launch { menu() }; true } else false
                        } else Modifier),
                ) { onClick(item) }
            }
        }
    }
}

/** A poster (2:3) or, for Continue Watching, a wide picture with the progress under it. Focus: grows, gold edge, soft glow. */
@Composable
fun TvCard(item: TvCardItem, modifier: Modifier = Modifier, named: Boolean = false, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    val width: Dp = if (item.wide) TvDims.wide else TvDims.poster
    Column(Modifier.width(width)) {
        Card(
            onClick = onClick,
            modifier = modifier.fillMaxWidth().aspectRatio(if (item.wide) 16f / 9f else 2f / 3f).testTag("tvCard:" + item.key),
            shape = CardDefaults.shape(shape),
            scale = CardDefaults.scale(focusedScale = 1.08f),
            border = CardDefaults.border(focusedBorder = Border(BorderStroke(2.5.dp, c.primary), shape = shape)),
            colors = CardDefaults.colors(containerColor = c.surfaceVariant),
        ) {
            Box(Modifier.fillMaxSize()) {
                // Ask for a copy near the card's size: some catalogues link 2000 px originals (1-2 MB each).
                Artwork(if (item.wide) item.backdrop ?: item.poster else item.poster, item.title, Modifier.fillMaxSize(),
                    requestWidth = if (item.wide) ImageUrls.WIDE_CARD else ImageUrls.POSTER)
                item.progress?.let { p ->
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.5f)))
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(p.coerceIn(0.02f, 1f)).height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.primary))
                }
            }
        }
        if (item.wide || named) {
            Text(item.title, style = MaterialTheme.typography.labelLarge, color = c.onBackground.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, start = 2.dp))
        }
    }
}

