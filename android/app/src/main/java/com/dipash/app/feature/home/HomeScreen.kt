package com.dipash.app.feature.home

import com.dipash.app.core.data.home.HomeLayout
import com.dipash.app.core.data.home.readyRow

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import com.dipash.app.core.design.components.initialFocus
import com.dipash.app.core.design.components.focusRing
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.dipash.app.core.design.components.focusRow
import androidx.compose.foundation.background
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.sp
import com.dipash.app.core.design.components.ProgressPosterCard
import com.dipash.app.core.design.components.rememberArtworkGlow
import com.dipash.app.core.design.components.AmbientGlow
import com.dipash.app.core.design.components.fadeOutBottom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import com.dipash.app.core.design.components.pressable
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.design.components.ContinueCard
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import com.dipash.app.core.design.components.Button
import androidx.compose.material3.ButtonDefaults
import com.dipash.app.core.design.components.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import coil3.request.allowHardware
import coil3.toBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import coil3.request.ImageRequest
import coil3.SingletonImageLoader
import com.dipash.app.core.design.Dipash
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.ErrorState
import com.dipash.app.core.design.components.PosterRow
import com.dipash.app.core.design.components.PosterRowPlaceholder
import com.dipash.app.core.design.components.SectionHeader
import com.dipash.app.core.design.components.Shimmer
import com.dipash.app.core.design.components.ThemeDiceButton
import com.dipash.app.core.design.components.ThemeDiceMessage
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.delay

@Composable
fun HomeContent(
    state: HomeUiState,
    contentPadding: PaddingValues,
    onOpen: (Title) -> Unit,
    onToggleWatchlist: (Title) -> Unit,
    onRetry: () -> Unit,
    onPlay: (PlaybackEntry) -> Unit = {},
    onUpNext: (UpNext) -> Unit = {},
    /** Films: open the stream page straight away. */
    onWatch: (Title) -> Unit = onOpen,
    /** Batch F: small cards at the top of the rows (On this day, Save a memory), only when they exist. */
    topCards: (@Composable () -> Unit)? = null,
    /** Batch G: "Your scenes", saved moments after Continue Watching (only when there are some). */
    scenes: ScenesUi = ScenesUi(),
    /** Cinema Journal: "Discover more" opens a full catalogue page. */
    onBrowse: (com.dipash.app.feature.discover.BrowseSpec) -> Unit = {},
    /** Cinema Journal: blocks made from your own films (null until loaded, or off). */
    journalExtras: com.dipash.app.core.data.journal.JournalExtras? = null,
    onPerson: (Int) -> Unit = {},
    /** Organise Home rows, offered at the end of Home. */
    onOrganise: (() -> Unit)? = null,
    /** Your Year in Film's card (December and January), where the user placed it in Organise Home rows. */
    yearCard: com.dipash.app.feature.memories.YearCardUi? = null,
    /** A ready-made row came near the screen: load it (once). */
    onNeedReady: (String) -> Unit = {},
    /** A ready-made row needs a TMDB key: open where it's added. */
    onTmdbSettings: () -> Unit = {},
    /** One film tonight's "Another". */
    onAnother: () -> Unit = {},
    /** The theme dice (phones; never on TV): beside the wordmark, its message floating over the page above the bar. */
    dice: com.dipash.app.core.design.components.ThemeDiceControl? = null,
) {
    val homeDice = dice?.takeUnless { com.dipash.app.core.design.components.LocalTv.current }
    Box(Modifier.fillMaxSize()) {
        HomeBody(state, contentPadding, onOpen, onToggleWatchlist, onRetry, onPlay, onUpNext, onWatch, topCards, scenes, onBrowse, journalExtras,
            onPerson, onOrganise, yearCard, onNeedReady, onTmdbSettings, onAnother, homeDice)
        // Over the page, not in it: nothing moves down when it shows. Above the bottom bar, or the system's own bar.
        if (homeDice != null) {
            val bar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ThemeDiceMessage(
                homeDice,
                Modifier.align(Alignment.BottomCenter).padding(bottom = maxOf(contentPadding.calculateBottomPadding(), bar) + 12.dp)
                    .padding(horizontal = 16.dp).widthIn(max = 560.dp).fillMaxWidth(),
                floating = true,
            )
        }
    }
}

@Composable
private fun HomeBody(
    state: HomeUiState,
    contentPadding: PaddingValues,
    onOpen: (Title) -> Unit,
    onToggleWatchlist: (Title) -> Unit,
    onRetry: () -> Unit,
    onPlay: (PlaybackEntry) -> Unit = {},
    onUpNext: (UpNext) -> Unit = {},
    /** Films: open the stream page straight away. */
    onWatch: (Title) -> Unit = onOpen,
    /** Batch F: small cards at the top of the rows (On this day, Save a memory), only when they exist. */
    topCards: (@Composable () -> Unit)? = null,
    /** Batch G: "Your scenes", saved moments after Continue Watching (only when there are some). */
    scenes: ScenesUi = ScenesUi(),
    /** Cinema Journal: "Discover more" opens a full catalogue page. */
    onBrowse: (com.dipash.app.feature.discover.BrowseSpec) -> Unit = {},
    /** Cinema Journal: blocks made from your own films (null until loaded, or off). */
    journalExtras: com.dipash.app.core.data.journal.JournalExtras? = null,
    onPerson: (Int) -> Unit = {},
    /** Organise Home rows, offered at the end of Home. */
    onOrganise: (() -> Unit)? = null,
    /** Your Year in Film's card (December and January), where the user placed it in Organise Home rows. */
    yearCard: com.dipash.app.feature.memories.YearCardUi? = null,
    /** A ready-made row came near the screen: load it (once). */
    onNeedReady: (String) -> Unit = {},
    /** A ready-made row needs a TMDB key: open where it's added. */
    onTmdbSettings: () -> Unit = {},
    /** One film tonight's "Another". */
    onAnother: () -> Unit = {},
    dice: com.dipash.app.core.design.components.ThemeDiceControl? = null,
) {
    if (com.dipash.app.core.design.LocalJournal.current) {
        PrefetchArtwork(state.feeds, visiblePerRow = 6) { JournalRows }
        JournalHome(state, contentPadding, onOpen, onToggleWatchlist, onRetry, onPlay, onUpNext, onWatch, topCards, scenes, onBrowse = onBrowse, extras = journalExtras, onPerson = onPerson, onOrganise = onOrganise, yearCard = yearCard,
            onNeedReady = onNeedReady, onTmdbSettings = onTmdbSettings, onAnother = onAnother, dice = dice)
        return
    }
    val s = Dipash.spacing
    val f = state.feeds
    val c = MaterialTheme.colorScheme
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    com.dipash.app.core.design.components.ReportStatusBarArt(list)
    // Covers a row shows without scrolling: the screen's width over a card's width (plus its gap), rounded up.
    val screenDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val perRow = (((screenDp - s.screen.value) / (s.poster.value + s.md.value)).toInt() + 1).coerceAtLeast(1)
    PrefetchArtwork(f, perRow) { list.layoutInfo.visibleItemsInfo.mapNotNullTo(HashSet()) { it.key as? String } }
    // Soft glow in the colour of the banner artwork, fading into the page.
    var heroArt by remember { mutableStateOf<String?>(null) }
    val wash = rememberArtworkGlow(heroArt)
    // The banner's veil fades to black on the dark wash (so it deepens the colour instead of greying it).
    val glow by animateColorAsState(if (Dipash.palette.dark) Color.Black else wash?.let { lerp(c.background, it.top, 0.10f) } ?: c.background, tween(700), label = "glow")
    com.dipash.app.core.design.components.GlowInk(wash) {
    // The colours as GlowInk leaves them (quieter words lean toward the main text over a glow).
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize()) {
    // Slowly drifting light in the banner's colour behind the whole page.
    AmbientGlow(wash, moving = !list.isScrollInProgress)
    LazyColumn(
        Modifier.fillMaxSize(), state = list,
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl),
    ) {
        item("hero") {
            Box {
                when {
                    f.featured.isNotEmpty() -> Hero(f.featured, state.watchlistIds, glow, onOpen, onWatch, onToggleWatchlist) { heroArt = it }
                    f.loading -> HeroPlaceholder()
                    else -> Spacer(Modifier.statusBarsPadding().height(if (dice != null) maxOf(s.xl, 48.dp) else s.xl))
                }
                // The theme dice, at the top beside the DIPASH wordmark and clear of the clock. Over the cover it is white
                // on a soft dark disc (the wordmark's own veil, made sure of), so it reads on the brightest picture.
                if (dice != null) {
                    val overArt = f.featured.isNotEmpty()
                    ThemeDiceButton(
                        dice, tint = if (overArt) Color.White else c.primary,
                        modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = s.screen - 12.dp).testTag("homeThemeDice"),
                        backdrop = if (overArt) Color.Black.copy(alpha = 0.34f) else null, iconSize = 18.dp,
                    )
                }
            }
        }
        if (topCards != null) item("topCards") { Column(Modifier.padding(start = s.screen, end = s.screen, top = s.lg), verticalArrangement = Arrangement.spacedBy(10.dp)) { topCards() } }
        if (f.error != null) {
            item("error") { ErrorState(f.error, onRetry) }
            return@LazyColumn
        }
        // Rows in the order the user chose (Organise Home rows); hidden ones are skipped (and weren't fetched).
        var first = true
        fun top() = (if (first) s.xl else s.section).also { first = false }
        val loadingRows = f.loading
        val order = state.order(tv = false)
        val readyTitles = state.readyTitles(order.map { it.id })
        order.forEach { r ->
            when (r.id) {
                HomeLayout.CONTINUE -> if (state.continueWatching.isNotEmpty()) {
                    val pad = top()
                    item("continue") {
                        Column(Modifier.padding(top = pad)) {
                            SectionHeader(r.title)
                            LazyRow(Modifier.focusRow(), contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                                items(state.continueWatching, key = { it.key }) { e -> ContinueCard(e, { onPlay(e) }, poster = e.imdbId?.let { state.posters[it] } ?: e.poster) }
                            }
                        }
                    }
                }
                HomeLayout.SCENES -> if (scenes.moments.isNotEmpty()) { val pad = top(); item("scenes") { YourScenesRow(scenes, Modifier.padding(top = pad)) } }
                HomeLayout.YEAR -> { val y = state.yearCard; if (y != null && yearCard != null) { val pad = top(); item("year") {
                    com.dipash.app.feature.memories.YearHomeCard(y, { yearCard.onOpen(y) }, { yearCard.onDismiss(y) }, Modifier.padding(start = s.screen, end = s.screen, top = pad))
                } } }
                HomeLayout.UP_NEXT -> if (state.upNext.isNotEmpty()) {
                    val pad = top()
                    item("upnext") {
                        Column(Modifier.padding(top = pad)) {
                            SectionHeader(r.title)
                            LazyRow(Modifier.focusRow(), contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                                items(state.upNext, key = { it.target.videoId }) { u ->
                                    ProgressPosterCard(
                                        u.show.poster, u.show.name, "Next · S${u.episode.season} E${u.episode.number}", null,
                                        u.episode.name, { onUpNext(u) },
                                    )
                                }
                            }
                        }
                    }
                }
                HomeLayout.PICK -> state.tonight?.let { t ->
                    val pad = top()
                    item("pick") {
                        Column(Modifier.padding(top = pad)) {
                            OneFilmTonight(t, r.title, onPlay = { onWatch(t.title) }, onOpen = { onOpen(t.title) }, onAnother = onAnother, edge = s.screen, journal = false)
                        }
                    }
                }
                HomeLayout.PICKED -> state.because.filter { it.heading == HomeViewModel.PICKED_HEADING }.forEach { b -> row("because-" + b.heading, r.title, b.items, onOpen, top()) }
                HomeLayout.BECAUSE -> state.because.filter { it.heading != HomeViewModel.PICKED_HEADING }.forEach { b -> row("because-" + b.heading, b.heading, b.items, onOpen, top()) }
                HomeLayout.WATCHLIST -> if (state.watchlist.isNotEmpty()) row("watchlist", r.title, state.watchlist, onOpen, top())
                HomeLayout.MOVIES -> if (f.trendingMovies.isNotEmpty()) row("movies", r.title, f.trendingMovies, onOpen, top())
                    else if (loadingRows) placeholder("ph-movies", top())
                HomeLayout.SERIES -> if (f.trendingSeries.isNotEmpty()) row("series", r.title, f.trendingSeries, onOpen, top())
                    else if (loadingRows) placeholder("ph-series", top())
                HomeLayout.NEW -> if (f.newReleases.isNotEmpty()) row("new", r.title, f.newReleases, onOpen, top())
                    else if (loadingRows) placeholder("ph-new", top())
                HomeLayout.TOP -> if (f.topRated.isNotEmpty()) row("top", r.title, f.topRated, onOpen, top(), "The highest rated films")
                    else if (loadingRows) placeholder("ph-top", top())
                else -> if (com.dipash.app.core.data.home.ReadyRows.isReady(r.id)) {
                    // Hidden by repeats: still composed (so it can refill), but no space at all.
                    val hidden = state.hiddenByRepeats(r.id, readyTitles)
                    val pad = if (hidden) 0.dp else top()
                    item(r.id) {
                        Column(Modifier.padding(top = pad).testTag("readyPlace:${r.id}")) {
                            ReadyRowPlace(r.id, r.title, state.ready[r.id], readyTitles[r.id], s.screen, onNeedReady, onTmdbSettings,
                                loading = { Shimmer(Modifier.padding(horizontal = s.screen).size(160.dp, 20.dp)); Spacer(Modifier.height(s.md)); PosterRowPlaceholder() }) { titles ->
                                SectionHeader(r.title, subtitle = state.layout.readyRow(r.id)?.let { if (it.id == com.dipash.app.core.data.home.ReadyRows.REGION) it.line else "${it.line} From ${it.source.label}." })
                                PosterRow(titles, onOpen)
                            }
                        }
                    }
                } else state.addonRows.firstOrNull { HomeLayout.addonId(it.catalog.key) == r.id }?.let { a ->
                    row("addon-" + a.catalog.key, r.title, a.items, onOpen, top(), "From ${a.catalog.addonName}")
                }
            }
        }
        if (onOrganise != null && !f.loading) item("organise") { OrganiseLink(onOrganise, Modifier.padding(top = s.section)) }
    }
    }
    }
}

/** Stands for a catalogue still on its way. */
private fun androidx.compose.foundation.lazy.LazyListScope.placeholder(key: String, top: androidx.compose.ui.unit.Dp) {
    item(key) {
        val s = Dipash.spacing
        Column(Modifier.padding(top = top)) { Shimmer(Modifier.padding(horizontal = s.screen).size(160.dp, 20.dp)); Spacer(Modifier.height(s.md)); PosterRowPlaceholder() }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.row(
    key: String, title: String, titles: List<Title>, onOpen: (Title) -> Unit, top: androidx.compose.ui.unit.Dp, subtitle: String? = null,
) {
    item(key) {
        Column(Modifier.padding(top = top)) {
            SectionHeader(title, subtitle = subtitle)
            PosterRow(titles, onOpen)
        }
    }
}

/**
 * Fetches ahead the banner's next backdrops and the covers the user will reach next: in rows on screen, the ones just
 * past the visible cards (the cards load their own; fetching those too downloaded them twice on first run), and the
 * first covers of rows not on screen yet. It starts once the first covers on screen have arrived (or after 1.5 s),
 * so it never competes with them.
 */
@Composable
private fun PrefetchArtwork(f: HomeFeeds, visiblePerRow: Int, onScreen: () -> Set<String>) {
    val context = LocalContext.current
    LaunchedEffect(f.featured, f.trendingMovies, f.trendingSeries, f.newReleases, f.topRated) {
        com.dipash.app.core.design.components.ArtworkLoaded.awaitArrivals(count = 3, timeoutMs = 1_500)
        val backdrops = f.featured.drop(1).take(4).mapNotNull { com.dipash.app.core.design.components.ImageUrls.sized(it.background, com.dipash.app.core.design.components.ImageUrls.BACKDROP) }
        val posters = com.dipash.app.core.design.components.ArtworkPrefetch.homePosters(
            listOf("movies" to f.trendingMovies, "series" to f.trendingSeries, "new" to f.newReleases, "top" to f.topRated),
            onScreen(), visiblePerRow,
        )
        com.dipash.app.core.design.components.ArtworkPrefetch.fetch(context, (backdrops + posters).distinct())
    }
}

/** Journal: every row counts as on screen and skips the first six covers, which the page's own blocks show. */
private val JournalRows = setOf("movies", "series", "new", "top")

@Composable
private fun Hero(
    featured: List<Title>,
    watchlistIds: Set<String>,
    fadeTo: Color,
    onOpen: (Title) -> Unit,
    onWatch: (Title) -> Unit,
    onToggleWatchlist: (Title) -> Unit,
    onArtwork: (String?) -> Unit,
) {
    if (com.dipash.app.core.design.components.LocalTv.current) {
        TvHero(featured, watchlistIds, fadeTo, onOpen, onWatch, onToggleWatchlist, onArtwork); return
    }
    val pager = rememberPagerState { featured.size }
    // Auto-advance only from a settled page, and never while a finger is on the pager: restarting the
    // animation mid-drag is what left the carousel stuck between two slides.
    val dragging by pager.interactionSource.collectIsDraggedAsState()
    // On TV the carousel holds still while the remote is on it, so the buttons don't slide away.
    var focused by remember { mutableStateOf(false) }
    val tv = com.dipash.app.core.design.components.LocalTv.current
    val scope = rememberCoroutineScope()
    // Page whose Watch button should take the focus once it is on screen (after Right at the last button).
    var focusPage by remember { mutableStateOf(-1) }
    val context = LocalContext.current
    val still = remember { runCatching { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false) }
    LaunchedEffect(pager.settledPage, featured.size, dragging, focused) {
        if (featured.size > 1 && !dragging && !focused && !still) {
            delay(8000)
            if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.settledPage + 1) % featured.size)
        }
    }
    LaunchedEffect(pager.settledPage, featured) { onArtwork(featured.getOrNull(pager.settledPage)?.background) }
    // A new day's lead (Home left open past midnight): the banner starts again from it, rather than staying on
    // yesterday's lead wherever the pager followed it to. The other slides keep their order.
    val lead = featured.firstOrNull()?.id
    var shownLead by remember { mutableStateOf(lead) }
    LaunchedEffect(lead) { if (lead != shownLead) { shownLead = lead; if (featured.isNotEmpty()) pager.scrollToPage(0) } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth > 600.dp
        // TV: a lower banner, so the first row already peeks in from the bottom of the screen.
        val height = if (tv) (maxWidth * 0.42f).coerceIn(300.dp, 440.dp)
            else if (wide) (maxWidth * 0.5f).coerceIn(380.dp, 560.dp)
            // Phones: the picture edge to edge from the top of the screen, melting into the page (owner's reference picture).
            else (maxWidth * 1.28f).coerceIn(440.dp, 600.dp)
        Box(Modifier.fillMaxWidth().height(height).onFocusChanged { focused = it.hasFocus }) {
            // On TV only the visible page exists, so Left from Watch now goes to the menu, not to a hidden slide.
            HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = if (tv) 0 else 1, key = { featured[it].id }) { page ->
                HeroPage(
                    featured[page], featured[page].id in watchlistIds, wide, fadeTo, onOpen, onWatch, onToggleWatchlist,
                    first = page == 0, takeFocus = focusPage == page, onFocusTaken = { focusPage = -1 },
                    onNext = if (featured.size > 1) ({
                        val next = (pager.currentPage + 1) % featured.size
                        focusPage = next
                        scope.launch { pager.animateScrollToPage(next) }
                    }) else null,
                )
            }
            // Brand mark, kept clear of the status bar.
            Text(
                "DIPASH",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 4.sp),
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.statusBarsPadding().padding(start = Dipash.spacing.screen, top = 12.dp + Dipash.spacing.safeTop),
            )
            if (featured.size > 1) {
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(featured.size) { i ->
                        val active = i == pager.currentPage
                        val w by animateDpAsState(if (active) 16.dp else 5.dp, tween(250), label = "dot")
                        Box(
                            Modifier.size(w, 3.dp).clip(CircleShape)
                                .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.25f)),
                        )
                    }
                }
            }
        }
    }
}

/**
 * The TV banner holds still: no sliding and no moving by itself (owner: the sliding carousel flickered hard
 * enough to risk a migraine). Right from the last button, or Left from Watch now when there's a previous one,
 * changes the title with one slow, soft fade; the next backdrop is fetched first, so it never flashes in empty.
 */
@Composable
private fun TvHero(
    featured: List<Title>,
    watchlistIds: Set<String>,
    fadeTo: Color,
    onOpen: (Title) -> Unit,
    onWatch: (Title) -> Unit,
    onToggleWatchlist: (Title) -> Unit,
    onArtwork: (String?) -> Unit,
) {
    var index by remember(featured) { mutableStateOf(0) }
    var takeFocus by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val title = featured.getOrNull(index) ?: return
    LaunchedEffect(title.id) { onArtwork(title.background) }
    // The one after this is already loading, so the fade never shows an empty frame.
    LaunchedEffect(index, featured) {
        val next = featured.getOrNull((index + 1) % featured.size) ?: return@LaunchedEffect
        com.dipash.app.core.design.components.ImageUrls.sized(next.background, com.dipash.app.core.design.components.ImageUrls.BACKDROP)
            ?.let { com.dipash.app.core.design.components.ArtworkPrefetch.fetch(context, listOf(it)) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val height = (maxWidth * 0.42f).coerceIn(300.dp, 440.dp)
        Box(Modifier.fillMaxWidth().height(height)) {
            Crossfade(title, animationSpec = tween(700), label = "tvHero") { t ->
                HeroPage(
                    t, t.id in watchlistIds, wide = true, fadeTo = fadeTo, onOpen = onOpen, onWatch = onWatch, onToggleWatchlist = onToggleWatchlist,
                    first = t.id == featured.first().id && !takeFocus, takeFocus = takeFocus && t.id == title.id, onFocusTaken = { takeFocus = false },
                    onNext = if (featured.size > 1) ({ takeFocus = true; index = (index + 1) % featured.size }) else null,
                )
            }
            Text(
                "DIPASH",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 4.sp),
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.padding(start = Dipash.spacing.screen, top = 12.dp + Dipash.spacing.safeTop),
            )
            if (featured.size > 1) {
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(featured.size) { i ->
                        Box(
                            Modifier.size(if (i == index) 16.dp else 5.dp, 3.dp).clip(CircleShape)
                                .background(if (i == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.25f)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroPage(
    title: Title, inWatchlist: Boolean, wide: Boolean, fadeTo: Color,
    onOpen: (Title) -> Unit, onWatch: (Title) -> Unit, onToggleWatchlist: (Title) -> Unit,
    first: Boolean = false, takeFocus: Boolean = false, onFocusTaken: () -> Unit = {}, onNext: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    val watchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    if (takeFocus) LaunchedEffect(Unit) { runCatching { watchFocus.requestFocus() }; onFocusTaken() }
    val s = Dipash.spacing
    val haptics = LocalHapticFeedback.current
    Box(Modifier.fillMaxSize()) {
        // The artwork melts at the bottom into the glowing page; a light veil keeps the text legible.
        Box(Modifier.fillMaxSize().fadeOutBottom(0.45f)) {
            Artwork(title.background, title.name, Modifier.fillMaxSize(), showFallbackText = false, requestWidth = com.dipash.app.core.design.components.ImageUrls.BACKDROP)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.2f to Color.Transparent)))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to fadeTo.copy(alpha = 0.55f))))
        // Title, details and buttons over the lower artwork: centred on TV and tablets, from the left on phones.
        Column(
            Modifier.align(if (wide) Alignment.BottomCenter else Alignment.BottomStart).padding(start = s.screen, end = s.screen, bottom = 26.dp)
                .then(if (wide) Modifier.widthIn(max = 560.dp) else Modifier.fillMaxWidth()),
            horizontalAlignment = if (wide) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            HeroLogo(title, centered = wide)
            Spacer(Modifier.height(12.dp))
            val meta = listOfNotNull(
                title.year,
                title.genres.take(2).joinToString(" · ").ifEmpty { null },
                if (title.type == TitleType.Series) "Series" else null,
                title.rating?.let { "★ %.1f".format(it) },
            ).joinToString("   ·   ")
            Text(meta, style = MaterialTheme.typography.labelMedium, color = c.onBackground.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (wide) androidx.compose.ui.text.style.TextAlign.Center else null)
            if (wide && title.overview != null) {
                Spacer(Modifier.height(8.dp))
                Text(title.overview, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.85f), maxLines = if (com.dipash.app.core.design.components.LocalTv.current) 2 else 3, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            Spacer(Modifier.height(18.dp))
            // Coming back Up from a row always lands on Watch now.
            Row(Modifier.enterAt(watchFocus), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val movie = title.type == TitleType.Movie
                Button(
                    onClick = { if (movie) onWatch(title) else onOpen(title) },
                    modifier = Modifier.focusRequester(watchFocus).initialFocus(first).testTag("heroWatch"),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 13.dp),
                ) {
                    val starting = movie && com.dipash.app.feature.streams.LocalStartingId.current == title.id
                    if (starting) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = c.onPrimary)
                    else Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(if (starting) "Starting…" else if (movie) "Watch now" else "Episodes", style = MaterialTheme.typography.labelLarge)
                }
                RoundIcon(if (inWatchlist) Icons.Filled.Check else Icons.Filled.Add, if (inWatchlist) "Remove from watchlist" else "Add to watchlist") {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress); onToggleWatchlist(title)
                }
                // Right from the last button shows the next title (the carousel no longer moves by itself here).
                RoundIcon(
                    Icons.Outlined.Info, "Details",
                    modifier = Modifier.onPreviewKeyEvent {
                        if (onNext != null && it.key == Key.DirectionRight) { if (it.type == KeyEventType.KeyDown) onNext(); true } else false
                    },
                ) { onOpen(title) }
            }
        }
    }
}

/** Quiet circular button on artwork: translucent, no border. */
@Composable
fun RoundIcon(icon: ImageVector, description: String, tint: Color = MaterialTheme.colorScheme.onBackground, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.focusRing(CircleShape, grow = 1.1f).size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)).clickable(
            interactionSource = null, indication = androidx.compose.material3.ripple(),
            onClickLabel = description, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(icon, label = "icon") { Icon(it, description, tint = tint, modifier = Modifier.size(20.dp)) }
    }
}

/** The title's logo artwork when there is one, otherwise its name in display type. */
@Composable
fun HeroLogo(title: Title, modifier: Modifier = Modifier, centered: Boolean = false, compact: Boolean = false) {
    var failed by remember(title.logo) { mutableStateOf(title.logo == null) }
    var loaded by remember(title.logo) { mutableStateOf(false) }
    // Logos are usually drawn for dark backgrounds; if one has too little contrast with the page, draw it in the text colour.
    var logoLuminance by remember(title.logo) { mutableStateOf<Float?>(null) }
    val bg = MaterialTheme.colorScheme.background
    val ink = MaterialTheme.colorScheme.onBackground
    val context = LocalContext.current
    val request = remember(title.logo) { ImageRequest.Builder(context).data(title.logo).allowHardware(false).build() }
    Box(modifier, contentAlignment = if (centered) Alignment.BottomCenter else Alignment.BottomStart) {
        if (!loaded) {
            Text(title.name, style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.displaySmall, color = ink,
                maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
                textAlign = if (centered) androidx.compose.ui.text.style.TextAlign.Center else null)
        }
        if (!failed) {
            val tint = logoLuminance?.let { if (LogoContrast.needsTint(it, bg.luminance())) ColorFilter.tint(ink) else null }
            AsyncImage(
                model = request, contentDescription = title.name, contentScale = ContentScale.Fit,
                alignment = if (centered) Alignment.BottomCenter else Alignment.BottomStart,
                colorFilter = tint,
                onSuccess = { s ->
                    loaded = s.result.image.width > 4 && s.result.image.height > 4
                    logoLuminance = runCatching { LogoContrast.luminance(s.result.image.toBitmap()) }.getOrNull()
                },
                onError = { failed = true },
                modifier = if (compact) Modifier.fillMaxWidth() else Modifier.heightIn(max = 96.dp).widthIn(max = 300.dp).fillMaxWidth(),
            )
        }
    }
}

object LogoContrast {
    /** Average relative luminance of the visible (non-transparent) pixels, or null if there are none. */
    fun luminance(bitmap: android.graphics.Bitmap): Float? {
        val small = android.graphics.Bitmap.createScaledBitmap(bitmap, 48, (48f * bitmap.height / bitmap.width).toInt().coerceIn(1, 48), true)
        var sum = 0.0; var weight = 0.0
        for (y in 0 until small.height) for (x in 0 until small.width) {
            val p = small.getPixel(x, y)
            val a = (p ushr 24 and 0xFF) / 255.0
            if (a < 0.2) continue
            sum += Color(p).luminance() * a; weight += a
        }
        return if (weight > 0) (sum / weight).toFloat() else null
    }

    /** WCAG contrast below 2.5:1 between logo and background. */
    fun needsTint(logo: Float, background: Float): Boolean {
        val hi = maxOf(logo, background) + 0.05f; val lo = minOf(logo, background) + 0.05f
        return hi / lo < 2.5f
    }
}

@Composable
private fun HeroPlaceholder() {
    val s = Dipash.spacing
    Column(Modifier.fillMaxWidth().height(480.dp).statusBarsPadding().padding(s.screen), verticalArrangement = Arrangement.Bottom) {
        Shimmer(Modifier.size(220.dp, 56.dp)); Spacer(Modifier.height(12.dp))
        Shimmer(Modifier.size(180.dp, 14.dp)); Spacer(Modifier.height(18.dp))
        Shimmer(Modifier.size(240.dp, 44.dp))
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.enterAt(target: androidx.compose.ui.focus.FocusRequester): Modifier =
    focusProperties { enter = { target } }.focusGroup()

/** "Organise Home rows" at the end of Home (also in Settings → Appearance). */
@Composable
internal fun OrganiseLink(onClick: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        androidx.compose.material3.TextButton(onClick = onClick, modifier = Modifier.testTag("organiseHomeRows")) {
            Text("Organise Home rows", color = MaterialTheme.colorScheme.primary)
        }
    }
}
