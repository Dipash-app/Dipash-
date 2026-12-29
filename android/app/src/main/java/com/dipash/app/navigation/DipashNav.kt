package com.dipash.app.navigation

import kotlinx.coroutines.flow.map

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import com.dipash.app.core.design.components.LocalNavScope
import com.dipash.app.core.design.components.LocalSharedScope
import com.dipash.app.core.design.components.SharedArt
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.getValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.dipash.app.feature.person.PersonContent
import com.dipash.app.feature.person.PersonViewModel
import com.dipash.app.feature.settings.TmdbContent
import com.dipash.app.feature.settings.TmdbViewModel
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.dipash.app.container
import kotlinx.coroutines.flow.first
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.dipash.app.core.data.debrid.DebridAccount
import com.dipash.app.feature.addons.AddonsContent
import com.dipash.app.feature.addons.AddonsViewModel
import com.dipash.app.feature.debrid.RealDebridContent
import com.dipash.app.feature.debrid.RealDebridViewModel
import com.dipash.app.feature.debrid.TorBoxContent
import com.dipash.app.feature.debrid.TorBoxViewModel
import com.dipash.app.feature.streams.StreamEvent
import com.dipash.app.feature.streams.StreamsContent
import com.dipash.app.core.player.DolbyVisionFallbackRenderer
import com.dipash.app.feature.streams.StreamsViewModel
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.details.DetailsContent
import com.dipash.app.feature.details.DetailsViewModel
import com.dipash.app.feature.discover.BrowseContent
import com.dipash.app.feature.discover.BrowseSpec
import com.dipash.app.feature.discover.BrowseViewModel
import com.dipash.app.feature.discover.DiscoverContent
import com.dipash.app.feature.discover.DiscoverViewModel
import com.dipash.app.feature.home.HomeContent
import com.dipash.app.feature.home.HomeViewModel
import com.dipash.app.feature.home.hiddenByRepeats
import com.dipash.app.feature.home.readyTitles
import com.dipash.app.feature.library.LibraryContent
import com.dipash.app.feature.library.LibraryViewModel
import com.dipash.app.feature.settings.SettingsContent
import com.dipash.app.feature.settings.SettingsViewModel
import com.dipash.app.feature.watch.WatchContent
import com.dipash.app.feature.watch.WatchViewModel
import com.dipash.app.feature.watch.toPlayable
import com.dipash.app.core.player.Playable
import com.dipash.app.core.player.PlayerActivity

enum class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Home("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Discover("discover", "Discover", Icons.Outlined.Search, Icons.Filled.Search),
    Watch("watch", "Watch", Icons.Outlined.PlayArrow, Icons.Filled.PlayArrow),
    Library("library", "Library", Icons.AutoMirrored.Outlined.List, Icons.AutoMirrored.Filled.List),
    Settings("settings", "Settings", Icons.Outlined.Settings, Icons.Filled.Settings),
}

private fun detailsRoute(t: Title) = "details/${t.type.key}/${Uri.encode(t.id)}"
private fun browseRoute(b: BrowseSpec) = "browse/${b.type.key}/${b.kind}/${Uri.encode(b.value.ifEmpty { "-" })}"

/** Screens with full-bleed artwork at the top, which need light status-bar icons whatever the theme. */
fun isArtworkScreen(route: String?) = route == Tab.Home.route || route?.startsWith("details/") == true || route == "streams"

@OptIn(ExperimentalSharedTransitionApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun DipashNav(version: String, onRouteChange: (String?) -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    LaunchedEffect(route) { onRouteChange(route) }
    val showBar = Tab.entries.any { it.route == route }
    val container = LocalContext.current.container
    // Screens the player asks for ("Who's in this" → an actor's page).
    LaunchedEffect(container) {
        container.pendingRoute.collect { r -> if (r != null) { container.pendingRoute.value = null; runCatching { nav.navigate(r) } } }
    }
    // Search asked for from outside the screen (remote's search key, system search): the Discover tab takes the text.
    LaunchedEffect(container) {
        container.pendingSearch.collect { q -> if (q != null && nav.currentDestination?.route != Tab.Discover.route) runCatching { switchTab(nav, Tab.Discover) } }
    }
    val uri = LocalUriHandler.current
    val open: (Title) -> Unit = { nav.navigate(detailsRoute(it)) }
    // Batch F: a capsule's page, or the title page when there's no capsule yet.
    val openCapsule: (String, TitleType) -> Unit = { key, type -> nav.navigate("capsule/${type.key}/${Uri.encode(key)}") }
    val openExhibit: (String, TitleType) -> Unit = { id, type ->
        if (container.capsules.get(id) != null) openCapsule(id, type) else nav.navigate("details/${type.key}/${Uri.encode(id)}")
    }
    val browse: (BrowseSpec) -> Unit = { nav.navigate(browseRoute(it)) }
    val context = LocalContext.current
    val play: (Playable) -> Unit = { PlayerActivity.start(context, it) }

    // Tablets and wide screens get a side rail instead of the bottom bar, so posters use the full height.
    val rail = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= RAIL_MIN_WIDTH_DP
    // Chromecast: a mini bar while casting, the full controls on tap.
    val castState by container.cast.state.collectAsStateWithLifecycle()
    var castOpen by remember { mutableStateOf(false) }
    val appSettings by container.settings.settings.collectAsStateWithLifecycle(com.dipash.app.core.data.settings.AppSettings())
    val silentTrailerMode = appSettings.silentTrailer
    val zoomedTrailerSetting = appSettings.zoomedTrailer
    if (castState != null) LaunchedEffect(castOpen) { while (true) { container.cast.refresh(); kotlinx.coroutines.delay(if (castOpen) 1_000 else 5_000) } }
    if (castState == null) castOpen = false
    // One-tap Play finding a stream, by stream host: drives the "Hunting for sources…" line at the lower centre.
    val looking = remember { androidx.compose.runtime.mutableStateMapOf<Any, Boolean>() }
    CompositionLocalProvider(LocalStartLooking provides looking) {
    // TV: Back from a tab's content goes to the side menu (at the tab you are on); Back from the menu leaves as usual.
    val tv = com.dipash.app.core.design.components.LocalTv.current
    val journal = com.dipash.app.core.design.LocalJournal.current
    // Journal design: which part of Collection the Watch page shows (Watching, Passport or Sources); Library is its own page.
    var collectionTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(CollectionTab.Watching) }
    val pickCollection: (CollectionTab) -> Unit = { tab ->
        if (tab == CollectionTab.Library) switchTab(nav, Tab.Library)
        else { collectionTab = tab; if (nav.currentDestination?.route != Tab.Watch.route) switchTab(nav, Tab.Watch) }
    }
    // Journal design, phones: a section reached by a swipe slides in from the side it was swiped from (route, forward).
    var swipedTo by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    LaunchedEffect(route) { if (swipedTo?.first != route) swipedTo = null }
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val swipeGo: (JournalStop, Boolean) -> Unit = { stop, forward ->
        val here = nav.currentDestination?.route
        stop.collection?.takeIf { stop.tab == Tab.Watch }?.let { collectionTab = it }
        if (here != stop.tab.route) { swipedTo = stop.tab.route to forward; switchTab(nav, stop.tab) }
    }
    val railRequesters = remember { Tab.entries.associateWith { androidx.compose.ui.focus.FocusRequester() } }
    var railFocused by remember { mutableStateOf(false) }
    val currentTab = Tab.entries.firstOrNull { it.route == route }
    // TV: the side menu can be reached from every page, not only the tabs (owner: "I dont know how to go to home, it
    // takes multiple clicks, the left button in the remote should open it"). On a page that isn't a tab the menu is
    // drawn over the page only while the remote is in it, and it marks the tab the page was opened from.
    var lastTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Tab.Home) }
    LaunchedEffect(currentTab) { currentTab?.let { lastTab = it } }
    var railOpen by remember { mutableStateOf(false) }
    // The page as one group that remembers where the remote was, so Right out of the menu goes back there.
    val pageFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val openMenu: () -> Unit = {
        if (showBar) runCatching { railRequesters.getValue(lastTab).requestFocus() }
        else { runCatching { pageFocus.saveFocusedChild() }; railOpen = true }
    }
    if (railOpen) LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        if (runCatching { railRequesters.getValue(lastTab).requestFocus() }.isFailure) railOpen = false
    }
    // TV, Back from the side menu: from any other page Home comes first; on Home, Back twice within 2 s leaves the
    // app, so one Back too many never closes it by surprise (owner: Back from Settings exited the app).
    val context = androidx.compose.ui.platform.LocalContext.current
    var exitArmedAt by remember { mutableStateOf(0L) }
    val backFromRail: () -> Unit = {
        if (route != Tab.Home.route) {
            goToTab(nav, Tab.Home, fromTab = showBar)
            runCatching { railRequesters.getValue(Tab.Home).requestFocus() }
        } else if (System.currentTimeMillis() - exitArmedAt < 2_000) {
            (context as? android.app.Activity)?.finish()
        } else {
            exitArmedAt = System.currentTimeMillis()
            android.widget.Toast.makeText(context, "Press Back again to leave Dipash", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    androidx.activity.compose.BackHandler(enabled = tv && rail && showBar && !railFocused && currentTab != null) {
        currentTab?.let { runCatching { railRequesters.getValue(it).requestFocus() } }
    }
    // TV: its own menu (TvRail), drawn over the page below; phones and tablets keep this one.
    if (rail && showBar && !tv) SideRail(route, nav, railRequesters) { railFocused = it }
    Scaffold(
        modifier = Modifier.weight(1f).then(if (tv && showBar) Modifier.padding(start = TV_RAIL_WIDTH) else Modifier)
            // TV: Left that finds nothing more to the left on the page (the leftmost card, button or row) opens the
            // side menu. Whatever uses Left itself (a text field, a seek bar, a row's own cards) has it first.
            .then(if (tv) Modifier.onKeyEvent { e ->
                if (e.key != androidx.compose.ui.input.key.Key.DirectionLeft || railFocused) false
                else {
                    if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown &&
                        !focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Left)) openMenu()
                    e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown
                }
            }.focusRequester(pageFocus).focusGroup() else Modifier),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0.dp),
        bottomBar = {
            Column {
                castState?.let { cs -> com.dipash.app.feature.cast.CastMiniBar(cs, onOpen = { castOpen = true }, onToggle = container.cast::togglePlay) }
                if (showBar && !rail) {
                    if (com.dipash.app.core.design.LocalJournal.current) JournalBar(route) { switchTab(nav, it) } else BottomBar(route, nav)
                }
            }
        },
    ) { scaffoldPadding ->
        val padding = if (showBar) scaffoldPadding else WindowInsets.navigationBars.asPaddingValues()
        SharedTransitionLayout {
        CompositionLocalProvider(LocalSharedScope provides this, com.dipash.app.core.design.components.LocalSafeStory provides appSettings.safeStory) {
        // Journal, phones: which way the section reached by a swipe slides (true: the new page comes in from the right).
        fun androidx.compose.animation.AnimatedContentTransitionScope<NavBackStackEntry>.swipeSide(): Boolean? =
            swipedTo?.takeIf { !tv && it.first == targetState.destination.route }?.let { it.second != rtl }
        val enter: androidx.compose.animation.AnimatedContentTransitionScope<NavBackStackEntry>.() -> androidx.compose.animation.EnterTransition = {
            swipeSide()?.let { fromRight -> androidx.compose.animation.slideInHorizontally(tween(SWIPE_SLIDE_MS, easing = FastOutSlowInEasing)) { w -> if (fromRight) w else -w } }
                ?: fadeIn(tween(if (tv) 150 else 320, easing = FastOutSlowInEasing))
        }
        val exit: androidx.compose.animation.AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
            swipeSide()?.let { fromRight -> androidx.compose.animation.slideOutHorizontally(tween(SWIPE_SLIDE_MS, easing = FastOutSlowInEasing)) { w -> if (fromRight) -w else w } }
                ?: if (tv) ExitTransition.None else fadeOut(tween(200))
        }
        NavHost(
            nav, startDestination = Tab.Home.route,
            // Journal, phones: a sideways swipe on a section moves to the next one (never on pages opened from a section).
            modifier = Modifier.journalSwipe(rail, stop = { journalStop(nav.currentDestination?.route, collectionTab) }, onGo = swipeGo),
            // TV: a quick fade in and the old page goes at once. Cross-fading two full pages (each with its glow and
            // picture) for 320 ms was too much for weaker TV boxes.
            enterTransition = enter, exitTransition = exit, popEnterTransition = enter, popExitTransition = exit,
        ) {
            screen(Tab.Home.route) {
                val vm = viewModel { HomeViewModel(container.metadata, container.library, container.playback, container.addons, container.tmdb, container.homeFeeds,
                    layoutFlow = container.settings.settings.map { it.homeLayout }, yearCard = container.yearOffer.year, readyRows = container.readyRows,
                    tonightStore = container.tonightStore, leadStore = container.dailyLeads) }
                // A key added (or removed) changes what TMDB's ready-made rows can show: ask them again.
                val tmdbOn by container.tmdb.connected.collectAsStateWithLifecycle()
                LaunchedEffect(tmdbOn) { vm.retryReady() }
                // Back online: rows that couldn't load try again (they said they would).
                val netBack by container.networkReturns.collectAsStateWithLifecycle()
                val netAtStart = remember { netBack }
                LaunchedEffect(netBack) { if (netBack != netAtStart) vm.retryReady() }
                val yearCard = remember { com.dipash.app.feature.memories.YearCardUi({ nav.navigate("year/$it") }, container.yearOffer::dismiss) }
                val state by vm.state.collectAsStateWithLifecycle()
                // Back in front (a TV left on overnight): One film tonight checks whether a new evening has begun, and
                // past midnight the Daily Edition turns to the new day (its lead and its date together).
                androidx.lifecycle.compose.LifecycleResumeEffect(vm) { vm.onResume(); onPauseOrDispose { } }
                // Organise Home rows says when an added row is hidden for now (its titles are all on Home already).
                LaunchedEffect(state) {
                    val t = state.readyTitles(state.order(tv).map { it.id })
                    container.readyHiddenNow.value = t.keys.filter { state.hiddenByRepeats(it, t) }.toSet()
                }
                // Owned by this entry so the stream page (pushed on top) shares it, as from a title page.
                val streamsVm = viewModel { StreamsViewModel(container.addons, container.debrid, container.settings, container.streamPrefetch, container.downloads) }
                val homeStreams by streamsVm.state.collectAsStateWithLifecycle()
                StreamHost(streamsVm, onShowList = { nav.navigate("streams") })
                // Batch G: Your scenes (saved moments, read from this device only).
                val homeMoments by container.moments.moments.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) { container.moments.load() }
                val homeScope = rememberCoroutineScope()
                // Cinema Journal (phones, and TVs with their own Journal): blocks from your own films, built once a day
                // from cached facts. Today's, if already built, show at once (TV: Back lands on the same block).
                val tvJournal = com.dipash.app.core.design.LocalTvJournal.current
                val journalOn = (journal && !tv) || tvJournal
                val journalFeature = state.feeds.featured.firstOrNull()
                // The edition's day is the banner's (see HomeFeeds.day), so its blocks change with the day's film.
                val journalDay = state.feeds.day ?: java.time.LocalDate.now()
                val journalExtras by androidx.compose.runtime.produceState(
                    if (journalOn) container.journalEditions.peek(state.watchlist, journalFeature, journalDay) else null,
                    journalOn, state.watchlist.size, journalFeature?.id, state.feeds.loading, journalDay,
                ) {
                    value = if (journalOn && !state.feeds.loading) runCatching { container.journalEditions.load(state.watchlist, journalFeature, journalDay) }.getOrNull() else null
                }
                // TV: its own Home, made for the remote (feature/tv); phones and tablets keep theirs.
                if (tv) CompositionLocalProvider(com.dipash.app.feature.tv.LocalTvMenu provides openMenu) {
                    com.dipash.app.feature.tv.TvHome(
                        state, onOpen = open, onResume = { play(it.toPlayable()) }, onUpNext = { streamsVm.autoPlay(it.target) },
                        onWatch = { t -> streamsVm.autoPlay(com.dipash.app.feature.streams.StreamTarget.forMovie(t)) },
                        onToggleSave = vm::toggleWatchlist,
                        extras = if (tvJournal) journalExtras else null,
                        onPerson = { nav.navigate("person/$it") },
                        onOrganise = { nav.navigate("home/rows") },
                        onYear = { y, openIt -> if (openIt) yearCard.onOpen(y) else yearCard.onDismiss(y) },
                        onNeedReady = vm::needReady, onTmdbSettings = { nav.navigate("tmdb") },
                        onAnother = vm::anotherTonight,
                    )
                } else {
                // The theme dice (phones): the same roll, Undo and long-press as in Settings → Appearance, saved the same way.
                // Only the theme changes: Home's view model, rows, daily film and scroll position stay as they are.
                val diceScope = rememberCoroutineScope()
                val homeDice = com.dipash.app.core.design.components.rememberThemeDice(
                    appSettings, androidx.compose.foundation.isSystemInDarkTheme(),
                    onLook = { l, a -> diceScope.launch { container.settings.chooseLook(l, a) } },
                    onRestoreLook = { l, a, j -> diceScope.launch { container.settings.restoreLook(l, a, j) } },
                )
                CompositionLocalProvider(com.dipash.app.feature.streams.LocalStartingId provides homeStreams.starting, com.dipash.app.core.design.components.LocalCoverPlay provides { t -> streamsVm.autoPlay(com.dipash.app.feature.streams.StreamTarget.forMovie(t)) }) {
                    HomeContent(
                        state, padding, open, vm::toggleWatchlist, vm::refresh, onPlay = { play(it.toPlayable()) },
                        onUpNext = { streamsVm.autoPlay(it.target) },
                        onWatch = { t ->
                            if (homeStreams.starting == t.id) streamsVm.cancelAuto()
                            else streamsVm.autoPlay(com.dipash.app.feature.streams.StreamTarget.forMovie(t))
                        },
                        topCards = com.dipash.app.feature.capsules.rememberHomeCards(openExhibit, openCapsule),
                        onBrowse = browse,
                        journalExtras = journalExtras,
                        onOrganise = { nav.navigate("home/rows") },
                        yearCard = yearCard,
                        onNeedReady = vm::needReady, onTmdbSettings = { nav.navigate("tmdb") },
                        onAnother = vm::anotherTonight,
                        onPerson = { nav.navigate("person/$it") },
                        dice = homeDice,
                        scenes = com.dipash.app.feature.home.ScenesUi(
                            moments = homeMoments,
                            picture = { container.moments.picture(it) },
                            onPlay = { m -> playMoment(m, streamsVm, play) },
                            onDelete = { m -> homeScope.launch { container.moments.delete(m.id) } },
                            onSeeAll = {
                                com.dipash.app.feature.library.LibraryShelfRequest.shelf.value = com.dipash.app.feature.library.Shelf.Moments
                                switchTab(nav, Tab.Library)
                            },
                        ),
                    )
                }
                }
            }
            screen(Tab.Discover.route) {
                val vm = viewModel { DiscoverViewModel(container.metadata, container.tmdb, container.addons, container.settings, seenTitles(container)) }
                val state by vm.state.collectAsStateWithLifecycle()
                val results by vm.results.collectAsStateWithLifecycle()
                val catalogs by container.addons.catalogs.collectAsStateWithLifecycle(emptyList())
                var focusSearch by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                LaunchedEffect(vm) {
                    container.pendingSearch.collect { q ->
                        if (q == null) return@collect
                        container.pendingSearch.value = null
                        // With text (a system search) the results show; without (the search key) the field takes the focus.
                        if (q.isNotEmpty()) vm.setQuery(q) else focusSearch++
                    }
                }
                if (tv) com.dipash.app.feature.tv.TvSearch(
                    state, results, vm.genres, vm::setQuery, vm::setType, vm::setGenre, vm::loadMore, open,
                    onPerson = { nav.navigate("person/$it") }, focusSearch = focusSearch,
                    addonCatalogs = catalogs, onCatalog = vm::setCatalog, onRegion = vm::setRegion, onYear = vm::setYear,
                ) else DiscoverContent(
                    state, results, vm.genres, padding, vm::setQuery, vm::setType, vm::setCatalog, vm::setGenre, vm::loadMore, open, catalogs,
                    onPerson = { nav.navigate("person/$it") }, onRegion = vm::setRegion, onYear = vm::setYear, focusSearch = focusSearch,
                )
            }
            screen(Tab.Watch.route) {
                val vm = viewModel { WatchViewModel(container.playback) }
                val state by vm.state.collectAsStateWithLifecycle()
                val playlists by container.playlists.playlists.collectAsStateWithLifecycle()
                val sourceTiles = container.sources.sources.map { src ->
                    val st by src.status.collectAsStateWithLifecycle()
                    Triple(src.id, src.title, st)
                }
                if (tv) com.dipash.app.feature.tv.TvWatch(
                    state, play, vm::remove, { switchTab(nav, Tab.Discover) },
                    sources = sourceTiles, playlistCount = playlists.size,
                    onSource = { nav.navigate("source/$it") }, onPlaylists = { nav.navigate("playlists") },
                ) else CollectionFrame(journal, collectionTab, pickCollection) { CollectionSlide(journal, collectionTab) { collectionTab ->
                    if (journal && collectionTab == CollectionTab.Passport) {
                        val passportVm = viewModel { com.dipash.app.feature.passport.PassportViewModel(container.playback, container.passport, container.tmdb.isConnected) }
                        val passport by passportVm.state.collectAsStateWithLifecycle()
                        com.dipash.app.feature.passport.PassportContent(passport, padding, inline = true) {}
                    } else WatchContent(
                        state, padding, play, vm::remove, { switchTab(nav, Tab.Discover) },
                        sources = sourceTiles, playlistCount = playlists.size,
                        onSource = { nav.navigate("source/$it") }, onPlaylists = { nav.navigate("playlists") },
                        section = when {
                            !journal -> com.dipash.app.feature.watch.WatchSection.All
                            collectionTab == CollectionTab.Sources -> com.dipash.app.feature.watch.WatchSection.Sources
                            else -> com.dipash.app.feature.watch.WatchSection.Played
                        },
                    )
                } }
            }
            screen(Tab.Library.route) {
                val vm = viewModel { LibraryViewModel(container.library) }
                val state by vm.state.collectAsStateWithLifecycle()
                // Batch G: "See all" on Home's Your scenes opens the Moments shelf.
                val askedShelf by com.dipash.app.feature.library.LibraryShelfRequest.shelf.collectAsStateWithLifecycle()
                LaunchedEffect(askedShelf) { askedShelf?.let { vm.setShelf(it); com.dipash.app.feature.library.LibraryShelfRequest.shelf.value = null } }
                // Moments play through one-tap Play (a fresh link) at their exact place; files and server videos directly.
                val streamsVm = viewModel { StreamsViewModel(container.addons, container.debrid, container.settings, container.streamPrefetch, container.downloads) }
                StreamHost(streamsVm, onShowList = { nav.navigate("streams") })
                val moments by container.moments.moments.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) { container.moments.load() }
                var yearInFilm by remember { mutableStateOf<com.dipash.app.core.data.capsules.Museum.YearInFilm?>(null) }
                var cardFor by remember { mutableStateOf<com.dipash.app.core.data.moments.Moment?>(null) }
                val scope = rememberCoroutineScope()
                CompositionLocalProvider(com.dipash.app.core.design.components.LocalCoverPlay provides { t -> streamsVm.autoPlay(com.dipash.app.feature.streams.StreamTarget.forMovie(t)) }) {
                if (tv) com.dipash.app.feature.tv.TvLibrary(
                    state, vm::setShelf, vm::setFilter, open, onDiscover = { switchTab(nav, Tab.Discover) },
                    moments = moments,
                    momentPicture = { container.moments.picture(it) },
                    onMoment = { m -> playMoment(m, streamsVm, play) },
                    onMomentNote = { id, note -> scope.launch { container.moments.setNote(id, note) } },
                    onMomentDelete = { id -> scope.launch { container.moments.delete(id) } },
                    onPassport = { nav.navigate("passport") },
                    onYearInFilm = { nav.navigate("year/" + com.dipash.app.feature.memories.YearOffer.latest(java.time.LocalDate.now())) },
                    onMomentCard = { cardFor = it },
                    openCard = cardFor?.id,
                    museum = com.dipash.app.feature.capsules.rememberMuseum(state.shelf == com.dipash.app.feature.library.Shelf.Museum),
                    onExhibit = openExhibit,
                    onYear = { g -> yearInFilm = com.dipash.app.core.data.capsules.Museum.yearInFilm(g, container.capsules.capsules.value, System.currentTimeMillis()) },
                ) else CollectionFrame(journal, CollectionTab.Library, pickCollection) { LibraryContent(
                    state, padding, vm::setShelf, vm::setFilter, open, onDiscover = { switchTab(nav, Tab.Discover) },
                    moments = moments,
                    momentPicture = { container.moments.picture(it) },
                    onMoment = { m -> playMoment(m, streamsVm, play) },
                    onMomentNote = { id, note -> scope.launch { container.moments.setNote(id, note) } },
                    onMomentDelete = { id -> scope.launch { container.moments.delete(id) } },
                    // Journal: the passport is its own Collection tab, so no card for it here.
                    onPassport = if (journal) null else ({ nav.navigate("passport") }),
                    onYearInFilm = { nav.navigate("year/" + com.dipash.app.feature.memories.YearOffer.latest(java.time.LocalDate.now())) },
                    onMomentCard = { cardFor = it },
                    openCard = cardFor?.id,
                    museum = com.dipash.app.feature.capsules.rememberMuseum(state.shelf == com.dipash.app.feature.library.Shelf.Museum),
                    onExhibit = openExhibit,
                    onYear = { g -> yearInFilm = com.dipash.app.core.data.capsules.Museum.yearInFilm(g, container.capsules.capsules.value, System.currentTimeMillis()) },
                ) }
                yearInFilm?.let { y -> com.dipash.app.feature.capsules.YearInFilmDialog(y) { yearInFilm = null } }
                cardFor?.let { m -> com.dipash.app.feature.memories.MomentCardSheet(m, container.moments.picture(m.id), onDismiss = { cardFor = null },
                    yearOf = { id -> container.library.get(id)?.year }) }
                }
            }
            screen("year/{year}") { e ->
                val year = e.arguments?.getString("year")?.toIntOrNull() ?: java.time.LocalDate.now().year
                val vm = viewModel { com.dipash.app.feature.memories.YearViewModel(year, container.playback, container.library, container.moments, container.yearFacts, { container.tmdb.isConnected }) }
                val ui by vm.state.collectAsStateWithLifecycle()
                com.dipash.app.feature.memories.YearScreen(
                    ui, padding, tv,
                    onTitle = { t -> open(Title(t.id, t.type, t.name, t.poster, t.backdrop, null, t.year)) },
                    onPerson = { nav.navigate("person/$it") },
                    onYear = vm::show,
                    onBack = { nav.popBackStack() },
                )
            }
            screen("passport") {
                val vm = viewModel { com.dipash.app.feature.passport.PassportViewModel(container.playback, container.passport, container.tmdb.isConnected) }
                val state by vm.state.collectAsStateWithLifecycle()
                com.dipash.app.feature.passport.PassportContent(state, padding) { nav.popBackStack() }
            }
            screen(Tab.Settings.route) {
                var dnsChoice by remember { mutableStateOf(container.dns.choice) }
                // Updates while the screen is open: checking → the service in use (or the phone's DNS).
                val dnsStatus by container.dns.status.collectAsStateWithLifecycle()
                var learned by remember { mutableStateOf(container.assistant.summary()) }
                val vm = viewModel { SettingsViewModel(container.settings, container.library, container.playback, container.http, container.backup, container.dns) }
                val traktUser by container.trakt.user.collectAsStateWithLifecycle()
                val backupMessage by vm.backupMessage.collectAsStateWithLifecycle()
                val resolver = androidx.compose.ui.platform.LocalContext.current.contentResolver
                val state by vm.state.collectAsStateWithLifecycle()
                val diagnostic by vm.diagnostic.collectAsStateWithLifecycle()
                val account by container.realDebrid.account.collectAsStateWithLifecycle()
                val tbAccount by container.torBox.account.collectAsStateWithLifecycle()
                val adAccount by container.allDebrid.account.collectAsStateWithLifecycle()
                val pmAccount by container.premiumize.account.collectAsStateWithLifecycle()
                val tmdbConnected by container.tmdb.connected.collectAsStateWithLifecycle()
                val mdbConnected by container.mdbList.connected.collectAsStateWithLifecycle()
                val osConnected by container.openSubtitles.connected.collectAsStateWithLifecycle()
                val addons by container.addons.addons.collectAsStateWithLifecycle(emptyList())
                val device by androidx.compose.runtime.produceState<com.dipash.app.core.connect.DeviceProfile?>(null) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.dipash.app.core.connect.DeviceProfile.read(context) }
                }
                SettingsContent(
                    state, container.metadata.name, version, padding, vm::setTheme, vm::setAccent, vm::clearLibrary,
                    vm::clearHistory, diagnostic, vm::testImages, vm::dismissDiagnostic,
                    debridStatus = when (val a = account) {
                        is DebridAccount.Connected -> a.user?.let { "Connected as ${it.username}" } ?: "Connected"
                        DebridAccount.Disconnected -> "Not connected"
                    },
                    torBoxStatus = when (val a = tbAccount) {
                        is DebridAccount.Connected -> a.user?.let { "Connected as ${it.username}" } ?: "Connected"
                        DebridAccount.Disconnected -> "Not connected"
                    },
                    onTorBox = { nav.navigate("torbox") },
                    allDebridStatus = adAccount.statusLine(),
                    onAllDebrid = { nav.navigate("alldebrid") },
                    premiumizeStatus = pmAccount.statusLine(),
                    onPremiumize = { nav.navigate("premiumize") },
                    connectedDebrid = listOf(account to ("rd" to "Real-Debrid"), tbAccount to ("tb" to "TorBox"), adAccount to ("ad" to "AllDebrid"), pmAccount to ("pm" to "Premiumize"))
                        .filter { it.first is DebridAccount.Connected }.map { it.second },
                    onPreferredDebrid = vm::setPreferredDebrid,
                    onLook = vm::setLook,
                    onRestoreLook = vm::restoreLook,
                    onOneTapOrder = vm::setOneTapOrder,
                    onOneTapRemux = vm::setOneTapRemux,
                    onOneTap4K = vm::setOneTap4K,
                    onOneTapWebOnRd = vm::setOneTapWebOnRd,
                    onStreamFilter = vm::setStreamFilter,
                    dns = dnsChoice,
                    onDns = { vm.setDns(it); dnsChoice = it },
                    dnsStatus = dnsStatus,
                    onSafeStory = vm::setSafeStory,
                    onFrameMeter = vm::setFrameMeter,
                    onJournal = vm::setJournal,
                    onJournalPalette = vm::setJournalPalette,
                    onSilentTrailer = vm::setSilentTrailer,
                    onZoomedTrailer = vm::setZoomedTrailer,
                    learned = learned,
                    onForgetLearned = { container.assistant.forget(); learned = emptyList() },
                    addonCount = addons.size,
                    onDebrid = { nav.navigate("debrid") },
                    onAddons = { nav.navigate("addons") },
                    onSubtitles = vm::setSubtitles,
                    tmdbConnected = tmdbConnected,
                    mdbListConnected = mdbConnected,
                    onMdbList = { nav.navigate("mdblist") },
                    onTmdb = { nav.navigate("tmdb") },
                    onHomeRows = { nav.navigate("home/rows") },
                    onAudioLanguages = vm::setAudioLanguages,
                    onAutoSubtitles = vm::setAutoSubtitles,
                    openSubtitlesConnected = osConnected,
                    onOpenSubtitles = { nav.navigate("opensubtitles") },
                    onPlayer = vm::setPlayer,
                    onAudio = vm::setAudio,
                    traktUser = traktUser,
                    onTrakt = { nav.navigate("trakt") },
                    onConnect = { nav.navigate("connect") },
                    onReceiveSetup = { nav.navigate("setup/receive") }, onSendSetup = { nav.navigate("setup/send") },
                    onBackup = { uri, include, pictures -> vm.backupTo(resolver, uri, include, pictures) },
                    momentPictureBytes = vm::momentPictureBytes,
                    momentsLeftOut = vm::momentsLeftOut,
                    onRestore = { uri -> vm.restoreFrom(resolver, uri) },
                    backupMessage = backupMessage,
                    onDismissBackupMessage = vm::dismissBackupMessage,
                    device = device,
                    tvPane = tv,
                )
            }
            screen("details/{type}/{id}") { e ->
                val type = TitleType.from(e.arguments?.getString("type").orEmpty())
                val id = e.arguments?.getString("id").orEmpty()
                val vm = viewModel { DetailsViewModel(container.metadata, container.library, type, id, container.addons, container.tmdb, container.playback, container.mdbList, container.traktSync, container.wikidata, container.keywords) }
                val state by vm.state.collectAsStateWithLifecycle()
                // Owned by the details entry so the stream page (pushed on top) can share it.
                val streamsVm = viewModel { StreamsViewModel(container.addons, container.debrid, container.settings, container.streamPrefetch, container.downloads) }
                val appSettings by container.settings.settings.collectAsStateWithLifecycle(null)
                val detailStreams by streamsVm.state.collectAsStateWithLifecycle()
                StreamHost(streamsVm, onShowList = { nav.navigate("streams") })
                val capsule = com.dipash.app.feature.capsules.rememberTitleCapsule(state.details, state.watched, openCapsule)
                // Cinema Journal: Beyond the Frame (Wikipedia + Wikidata), looked up only in the Journal design (phones, and
                // TVs with their own Journal), cached a week.
                val tvJournal = com.dipash.app.core.design.LocalTvJournal.current
                val frameId = state.details?.title?.id?.takeIf { ((journal && !tv) || tvJournal) && it.startsWith("tt") }
                val frame by androidx.compose.runtime.produceState<com.dipash.app.core.data.metadata.FrameArticle?>(null, frameId) {
                    value = frameId?.let { fid -> runCatching { container.frame.load(fid) }.getOrNull() }
                }
                // Watched means finished or 90% played (After the Credits); Before You Watch is for films not watched yet.
                val filmWatched by androidx.compose.runtime.produceState(false, frameId) {
                    value = frameId?.let { fid -> runCatching { container.playback.get(fid) }.getOrNull() }?.let { it.finished || it.progress >= 0.9f } == true
                }
                val director = state.extras?.crew?.firstOrNull { it.role == "Director" }
                val signature by androidx.compose.runtime.produceState<com.dipash.app.core.data.metadata.DirectorSignature?>(null, director?.id, frameId) {
                    value = if (frameId != null && director != null) runCatching { container.tmdb.takeIf { it.isConnected }?.directorSignature(director.id, director.name, full = false) }.getOrNull() else null
                }
                val beforeYouWatch = androidx.compose.runtime.remember(state.details, state.extras, state.ratings, frame, signature, filmWatched) {
                    val d = state.details
                    if (frameId == null || filmWatched || d == null || d.title.type != TitleType.Movie) null
                    else com.dipash.app.core.data.metadata.BeforeYouWatch.build(d.title, d.runtime, state.extras, state.ratings, frame, signature).takeIf { it.worthShowing }
                }
                if (tv) {
                    // TV: the title page made for the remote (stage 2), not the phone page.
                    com.dipash.app.feature.tv.TvDetails(
                        state, onRetry = vm::load,
                        onPlay = { target -> if (detailStreams.starting == target.videoId) streamsVm.cancelAuto() else streamsVm.autoPlay(target) },
                        onSources = { target -> streamsVm.open(target); nav.navigate("streams") },
                        onToggleWatchlist = vm::toggleWatchlist, onToggleFavourite = vm::toggleFavourite,
                        onTrailer = { yt -> uri.openUri("https://www.youtube.com/watch?v=$yt") },
                        onPerson = { nav.navigate("person/$it") },
                        onOpen = open,
                        onToggleWatched = vm::toggleWatched,
                        startingId = detailStreams.starting,
                        onPrefetch = streamsVm::prefetch,
                        onShowConnections = vm::showConnections,
                        onLinkSearch = vm::searchLink, onLinkPick = vm::pickLink, onLinkReset = vm::resetLink,
                        capsuleMenu = capsule.menu,
                        onCapsule = { capsule.key?.let { openCapsule(it, type) } },
                        // Cinema Journal on TV: the same material and ways on as the phone's title page.
                        frame = frame?.takeIf { it.worthShowing },
                        frameWatched = filmWatched,
                        beforeYouWatch = beforeYouWatch,
                        onFrame = {
                            com.dipash.app.feature.frame.FrameHandoff.title = state.details?.title
                            com.dipash.app.feature.frame.FrameHandoff.extras = state.extras
                            com.dipash.app.feature.frame.FrameHandoff.ratings = state.ratings
                            com.dipash.app.feature.frame.FrameHandoff.watched = filmWatched
                            frameId?.let { nav.navigate("frame/$it") }
                        },
                        onRabbitHole = {
                            state.details?.title?.let { t ->
                                com.dipash.app.feature.universe.RabbitHandoff.title = t
                                com.dipash.app.feature.universe.RabbitHandoff.extras = state.extras
                                nav.navigate("rabbit")
                            }
                        },
                    )
                } else
                CompositionLocalProvider(com.dipash.app.core.design.components.LocalCoverPlay provides { t -> streamsVm.autoPlay(com.dipash.app.feature.streams.StreamTarget.forMovie(t)) }) {
                // Silent trailer (phones): the setting, battery saver and Wi-Fi are read once as the page opens, so the
                // layout never changes under the reader. Needs TMDB (the official-trailer rule).
                val trailerContext = androidx.compose.ui.platform.LocalContext.current
                val phoneWidth = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp <= 600
                val silentTrailer = remember(id, silentTrailerMode) {
                    container.tmdb.isConnected && com.dipash.app.feature.trailer.SilentTrailer.allowed(
                        silentTrailerMode, tv = false, phone = phoneWidth,
                        powerSave = com.dipash.app.feature.trailer.TrailerConditions.powerSave(trailerContext),
                        unmeteredWifi = silentTrailerMode == com.dipash.app.feature.trailer.SilentTrailerMode.WifiOnly &&
                            com.dipash.app.feature.trailer.TrailerConditions.unmeteredWifi(trailerContext),
                    )
                }
                DetailsContent(
                    state, padding, onBack = { nav.popBackStack() }, onRetry = vm::load,
                    onToggleWatchlist = vm::toggleWatchlist, onToggleFavourite = vm::toggleFavourite,
                    onGenre = { t, g -> browse(BrowseSpec(t, "genre", g)) },
                    onTrailer = { yt -> uri.openUri("https://www.youtube.com/watch?v=$yt") },
                    onPlay = { target -> if (detailStreams.starting == target.videoId) streamsVm.cancelAuto() else streamsVm.autoPlay(target) },
                    startingId = detailStreams.starting,
                    onPrefetch = streamsVm::prefetch,
                    onSources = { target -> streamsVm.open(target); nav.navigate("streams") },
                    onPerson = { nav.navigate("person/$it") },
                    onOpen = open,
                    onToggleWatched = vm::toggleWatched,
                    sharedKey = SharedArt.key(id),
                    silentTrailer = silentTrailer,
                    // Read as the page opens, like the rest of the trailer's settings, so the layout never changes under the reader.
                    zoomedTrailer = remember(id) { zoomedTrailerSetting },
                    onShowConnections = vm::showConnections,
                    onLinkSearch = vm::searchLink,
                    onLinkPick = vm::pickLink,
                    onLinkReset = vm::resetLink,
                    capsuleMenu = capsule.menu,
                    onCapsule = { capsule.key?.let { openCapsule(it, type) } },
                    capsulePrompt = capsule.prompt,
                    frame = frame?.takeIf { it.worthShowing },
                    beforeYouWatch = beforeYouWatch,
                    onRabbitHole = {
                        state.details?.title?.let { t ->
                            com.dipash.app.feature.universe.RabbitHandoff.title = t
                            com.dipash.app.feature.universe.RabbitHandoff.extras = state.extras
                            nav.navigate("rabbit")
                        }
                    },
                    frameWatched = filmWatched,
                    onFrame = {
                        com.dipash.app.feature.frame.FrameHandoff.title = state.details?.title
                        com.dipash.app.feature.frame.FrameHandoff.extras = state.extras
                        com.dipash.app.feature.frame.FrameHandoff.ratings = state.ratings
                        com.dipash.app.feature.frame.FrameHandoff.watched = filmWatched
                        frameId?.let { nav.navigate("frame/$it") }
                    },
                )
                }
            }
            screen("capsule/{type}/{key}") { e ->
                val type = TitleType.from(e.arguments?.getString("type").orEmpty())
                val key = e.arguments?.getString("key").orEmpty()
                val streamsVm = viewModel { StreamsViewModel(container.addons, container.debrid, container.settings, container.streamPrefetch, container.downloads) }
                StreamHost(streamsVm, onShowList = { nav.navigate("streams") })
                com.dipash.app.feature.capsules.CapsuleScreen(
                    key, type, padding, onBack = { nav.popBackStack() },
                    onOpenTitle = { nav.navigate("details/${type.key}/${Uri.encode(key)}") },
                    // Films play from the line's time through one-tap Play (like a saved moment); series open their page.
                    onPlayAt = if (type == TitleType.Movie && key.startsWith("tt")) { ms ->
                        val c = container.capsules.get(key)
                        streamsVm.autoPlay(
                            com.dipash.app.feature.streams.StreamTarget(TitleType.Movie, key, c?.title ?: key, null, showName = c?.title, backdrop = "https://images.metahub.space/background/medium/$key/img"),
                            startMs = ms,
                        )
                    } else null,
                )
            }
            screen("frame/{id}") { e ->
                val fid = e.arguments?.getString("id").orEmpty()
                val handed = com.dipash.app.feature.frame.FrameHandoff.title?.takeIf { it.id == fid }
                val extras = if (handed != null) com.dipash.app.feature.frame.FrameHandoff.extras else null
                val vm = viewModel { com.dipash.app.feature.frame.FrameViewModel(container.frame, container.tmdb, fid, handed, extras, if (handed != null) com.dipash.app.feature.frame.FrameHandoff.ratings else emptyList(), handed != null && com.dipash.app.feature.frame.FrameHandoff.watched) }
                val state by vm.state.collectAsStateWithLifecycle()
                val toRabbit = handed?.let { t ->
                    {
                        com.dipash.app.feature.universe.RabbitHandoff.title = t
                        com.dipash.app.feature.universe.RabbitHandoff.extras = extras
                        nav.navigate("rabbit")
                    }
                }
                // TV: the issue made for the remote, with no outside links (feature/tv).
                if (tv) com.dipash.app.feature.tv.TvBeyondTheFrame(
                    handed, state, open, vm::load, onPerson = { nav.navigate("person/$it") }, onBrowse = browse, onRabbitHole = toRabbit,
                ) else com.dipash.app.feature.frame.BeyondTheFrameContent(
                    handed, state, padding, { nav.popBackStack() }, open, vm::load,
                    onPerson = { nav.navigate("person/$it") }, onBrowse = browse,
                    onRabbitHole = toRabbit,
                )
            }
            screen("rabbit") {
                val start = com.dipash.app.feature.universe.RabbitHandoff.title
                if (start == null) { LaunchedEffect(Unit) { nav.popBackStack() }; return@screen }
                val startExtras = com.dipash.app.feature.universe.RabbitHandoff.extras
                val vm = viewModel { com.dipash.app.feature.universe.RabbitHoleViewModel(container.tmdb, container.frame, container.wikidata, start, startExtras) }
                val state by vm.state.collectAsStateWithLifecycle()
                // TV: the chain down the left, the doors as large rows; Back goes up the chain a step.
                if (tv) com.dipash.app.feature.tv.TvRabbitHole(state, vm::go, vm::backTo, vm::retry, open, onPerson = { nav.navigate("person/$it") })
                else com.dipash.app.feature.universe.RabbitHoleContent(
                    state, padding, { nav.popBackStack() }, vm::go, vm::backTo, vm::retry, open, onPerson = { nav.navigate("person/$it") },
                )
            }
            screen("person/{id}") { e ->
                val pid = e.arguments?.getString("id")?.toIntOrNull() ?: 0
                val vm = viewModel { PersonViewModel(container.tmdb, pid, container.wikidata) }
                val state by vm.state.collectAsStateWithLifecycle()
                if (tv) com.dipash.app.feature.tv.TvPerson(state, vm::load, open) else PersonContent(state, padding, { nav.popBackStack() }, vm::load, open)
            }
            screen("home/rows") {
                val settings by container.settings.settings.collectAsStateWithLifecycle(null)
                val catalogs by container.addons.catalogs.collectAsStateWithLifecycle(emptyList())
                val tmdbOn by container.tmdb.connected.collectAsStateWithLifecycle()
                val hiddenNow by container.readyHiddenNow.collectAsStateWithLifecycle()
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                settings?.let { st ->
                    com.dipash.app.feature.home.OrganiseRowsContent(
                        st.homeLayout,
                        com.dipash.app.core.data.home.HomeLayout.builtIn(tv) + catalogs.map { com.dipash.app.feature.home.rowInfoOf(it) } +
                            com.dipash.app.core.data.home.ReadyRows.all.filter { r -> st.homeLayout.rows.any { it.id == r.id } }.map { it.info() },
                        { l -> scope.launch { container.settings.setHomeLayout(l) } },
                        padding, onBack = { nav.popBackStack() }, tmdb = tmdbOn, readyHiddenNow = hiddenNow,
                    )
                }
            }
            screen("tmdb") {
                val vm = viewModel { TmdbViewModel(container.tmdb) }
                val state by vm.state.collectAsStateWithLifecycle()
                TmdbContent(state, padding, { nav.popBackStack() }, vm::connect, vm::test, vm::remove)
            }
            screen("source/{id}") { e ->
                val src = container.sources.byId(e.arguments?.getString("id").orEmpty())
                if (src == null) { LaunchedEffect(Unit) { nav.popBackStack() }; return@screen }
                val vm = viewModel(key = "source-${src.id}") { com.dipash.app.feature.sources.SourceBrowserViewModel(src) }
                val state by vm.state.collectAsStateWithLifecycle()
                androidx.activity.compose.BackHandler(enabled = state.stack.isNotEmpty()) { vm.back() }
                LaunchedEffect(vm) {
                    vm.events.collect { ev ->
                        when (ev) {
                            is com.dipash.app.feature.sources.SourceEvent.Play -> play(ev.playable)
                            is com.dipash.app.feature.sources.SourceEvent.OpenUrl -> runCatching { uri.openUri(ev.url) }
                        }
                    }
                }
                com.dipash.app.feature.sources.SourceBrowserContent(src, state, padding, { if (!vm.back()) nav.popBackStack() }, vm)
            }
            screen("playlists") {
                val vm = viewModel { com.dipash.app.feature.sources.PlaylistsViewModel(container.playlists, container.epg) }
                val state by vm.state.collectAsStateWithLifecycle()
                androidx.activity.compose.BackHandler(enabled = state.open != null) { vm.back() }
                com.dipash.app.feature.sources.PlaylistsContent(
                    state, padding, { if (!vm.back()) nav.popBackStack() }, vm::add, vm::remove, vm::open, vm::setQuery,
                    { e -> play(vm.playable(e)) }, onGuide = vm::loadGuide,
                )
            }
            screen("connect") {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val vm = viewModel { com.dipash.app.feature.connect.ConnectViewModel(container.connect, container.syncFile) }
                val local by vm.local.collectAsStateWithLifecycle()
                val c = container.connect
                val enabled by c.enabled.collectAsStateWithLifecycle()
                val pairing by c.pairing.collectAsStateWithLifecycle()
                val nearby by c.nearby.collectAsStateWithLifecycle()
                val paired by c.paired.collectAsStateWithLifecycle()
                com.dipash.app.feature.connect.ConnectContent(
                    local.copy(enabled = enabled, deviceName = c.identity.name, pairing = pairing, nearby = nearby, paired = paired),
                    padding, { nav.popBackStack() }, c::setEnabled, c::openPairing, c::closePairing, vm::pair, vm::submitCode, vm::cancelCode,
                    onRemote = { nav.navigate("remote/${Uri.encode(it)}") }, onSync = vm::sync, onForget = c::forget,
                    onSetUpFile = vm::setUpFile, onSyncFile = vm::syncFileNow, onTurnOffFile = vm::turnOffFile,
                    onFileKeys = vm::setKeys, onDropboxStart = vm::dropboxStart, onDropboxFinish = vm::dropboxFinish, onDropboxCancel = vm::dropboxCancel,
                    onRestart = { com.dipash.app.feature.connect.restartApp(ctx) },
                    onSetUpFileKeys = { f, u, p, ph, k, done -> vm.setUpFile(f, u, p, ph, k, done) },
                )
            }
            screen("setup/receive") {
                val c = container.connect
                val ctx = androidx.compose.ui.platform.LocalContext.current
                androidx.compose.runtime.DisposableEffect(Unit) { c.awaitSetup(); onDispose { c.stopAwaitingSetup() } }
                val setup by c.setupState.collectAsStateWithLifecycle()
                val pairing by c.pairing.collectAsStateWithLifecycle()
                LaunchedEffect(setup) { if (setup is com.dipash.app.core.connect.SetupState.Done) { kotlinx.coroutines.delay(4_000); com.dipash.app.feature.connect.restartApp(ctx) } }
                com.dipash.app.feature.connect.ReceiveSetupContent(setup, pairing, c.identity.name, padding, { nav.popBackStack() }) { com.dipash.app.feature.connect.restartApp(ctx) }
            }
            screen("setup/send") {
                val vm = viewModel { com.dipash.app.feature.connect.SendSetupViewModel(container.connect) }
                val ui by vm.ui.collectAsStateWithLifecycle()
                com.dipash.app.feature.connect.SendSetupContent(ui, padding, { nav.popBackStack() }, vm::send, vm::submitCode, vm::cancelCode)
            }
            screen("remote/{id}") { e ->
                val id = e.arguments?.getString("id").orEmpty()
                val vm = viewModel { com.dipash.app.feature.connect.RemoteViewModel(container.connect, id) }
                val ui by vm.ui.collectAsStateWithLifecycle()
                val st by container.settings.settings.collectAsStateWithLifecycle(com.dipash.app.core.data.settings.AppSettings())
                com.dipash.app.feature.connect.RemoteContent(vm.name, ui.session, ui.error, st.player.seekStepSec * 1000L, { nav.popBackStack() }, vm::command)
            }
            screen("trakt") {
                val vm = viewModel { com.dipash.app.feature.settings.TraktViewModel(container.trakt, container.traktSync) }
                val state by vm.state.collectAsStateWithLifecycle()
                com.dipash.app.feature.settings.TraktContent(state, padding, { nav.popBackStack() }, vm::saveApp, vm::signIn, vm::cancelSignIn, vm::importNow, vm::signOut, vm::forgetApp)
            }
            screen("opensubtitles") {
                val vm = viewModel { com.dipash.app.feature.settings.OpenSubtitlesViewModel(container.openSubtitles) }
                val state by vm.state.collectAsStateWithLifecycle()
                com.dipash.app.feature.settings.OpenSubtitlesContent(state, padding, { nav.popBackStack() }, vm::connect, vm::test, vm::remove)
            }
            screen("mdblist") {
                val vm = viewModel { com.dipash.app.feature.settings.MdbListViewModel(container.mdbList) }
                val state by vm.state.collectAsStateWithLifecycle()
                com.dipash.app.feature.settings.MdbListContent(state, padding, { nav.popBackStack() }, vm::connect, vm::test, vm::remove)
            }
            screen("streams") { e ->
                val owner = remember(e) { nav.previousBackStackEntry }
                if (owner == null) { LaunchedEffect(Unit) { nav.popBackStack() }; return@screen }
                val streamsVm = viewModel(owner) { StreamsViewModel(container.addons, container.debrid, container.settings, container.streamPrefetch, container.downloads) }
                streamsVm.deviceSupportsDolbyVision = DolbyVisionFallbackRenderer.deviceSupportsDolbyVision
                val streams by streamsVm.state.collectAsStateWithLifecycle()
                StreamHost(streamsVm, onShowList = {})
                val downloadSource: (com.dipash.app.core.data.addons.AddonStream) -> Unit = { s ->
                    streams.target?.let { t ->
                        val why = container.downloads.add(s, com.dipash.app.core.data.downloads.DownloadManager.target(t, null))
                        streamsVm.setNotice(why ?: "Downloading ${com.dipash.app.feature.streams.StreamPicker.describe(s.info(), s.addonName)}. It's in Library → Downloads.")
                    }
                }
                if (tv) com.dipash.app.feature.tv.TvSources(
                    streams,
                    onPick = streamsVm::pick, onFilter = streamsVm::setFilter, onRefresh = streamsVm::refresh,
                    onCancelResolve = streamsVm::cancelResolve,
                    onManageAddons = { nav.navigate("addons") },
                    onConnectDebrid = { nav.navigate("debrid") },
                    deviceSupportsDolbyVision = DolbyVisionFallbackRenderer.deviceSupportsDolbyVision,
                    onDownload = downloadSource,
                ) else
                StreamsContent(
                    streams, padding,
                    onBack = { nav.popBackStack() },
                    onPick = streamsVm::pick, onFilter = streamsVm::setFilter, onRefresh = streamsVm::refresh,
                    onCancelResolve = streamsVm::cancelResolve,
                    onManageAddons = { nav.navigate("addons") },
                    onConnectDebrid = { nav.navigate("debrid") },
                    deviceSupportsDolbyVision = DolbyVisionFallbackRenderer.deviceSupportsDolbyVision,
                    onDownload = { s ->
                        streams.target?.let { t ->
                            val why = container.downloads.add(s, com.dipash.app.core.data.downloads.DownloadManager.target(t, null))
                            streamsVm.setNotice(why ?: "Downloading ${com.dipash.app.feature.streams.StreamPicker.describe(s.info(), s.addonName)}. It's in Library → Downloads.")
                        }
                    },
                )
            }
            screen("addons") {
                val vm = viewModel { AddonsViewModel(container.addons) }
                val state by vm.state.collectAsStateWithLifecycle()
                AddonsContent(state, padding, { nav.popBackStack() }, vm::install, vm::remove, vm::setEnabled, vm::move)
            }
            screen("debrid") {
                val vm = viewModel { RealDebridViewModel(container.realDebrid) }
                val state by vm.state.collectAsStateWithLifecycle()
                val clipboard = LocalClipboardManager.current
                RealDebridContent(
                    state, padding, { nav.popBackStack() }, vm::startLogin, vm::cancelLogin,
                    onOpenUrl = { runCatching { uri.openUri(it) } },
                    onCopy = { clipboard.setText(AnnotatedString(it)) },
                    onUseToken = vm::useToken, onSignOut = vm::signOut,
                )
            }
            screen("torbox") {
                val vm = viewModel { TorBoxViewModel(container.torBox) }
                val state by vm.state.collectAsStateWithLifecycle()
                TorBoxContent(state, padding, { nav.popBackStack() }, vm::connect, vm::signOut)
            }
            screen("alldebrid") {
                val vm = viewModel { com.dipash.app.feature.debrid.AllDebridViewModel(container.allDebrid) }
                val state by vm.state.collectAsStateWithLifecycle()
                com.dipash.app.feature.debrid.AllDebridContent(
                    state, padding, { nav.popBackStack() },
                    onStartPin = { vm.startPin { url -> runCatching { uri.openUri(url) } } }, onCancelPin = vm::cancelPin,
                    onConnect = vm::connect, onSignOut = vm::signOut,
                )
            }
            screen("premiumize") {
                val vm = viewModel { com.dipash.app.feature.debrid.PremiumizeViewModel(container.premiumize) }
                val state by vm.state.collectAsStateWithLifecycle()
                com.dipash.app.feature.debrid.PremiumizeContent(state, padding, { nav.popBackStack() }, vm::connect, vm::signOut)
            }
            screen("browse/{type}/{kind}/{value}") { e ->
                val spec = BrowseSpec(
                    TitleType.from(e.arguments?.getString("type").orEmpty()),
                    e.arguments?.getString("kind").orEmpty(),
                    e.arguments?.getString("value").orEmpty().let { if (it == "-") "" else it },
                )
                val vm = viewModel { BrowseViewModel(container.metadata, spec, container.addons, container.tmdb, seenTitles(container)) }
                val state by vm.state.collectAsStateWithLifecycle()
                if (tv) com.dipash.app.feature.tv.TvBrowse(spec.title, state, open, vm::loadMore, vm::loadMore)
                else BrowseContent(spec.title, state, padding, { nav.popBackStack() }, open, vm::loadMore, vm::loadMore)
            }
        }
        }
        }
    }
    }
    // TV: the side menu, closed to icons, opening over the page when the remote moves into it.
    // On a page that isn't a tab it shows only while the remote is in it; choosing a tab there leaves the pages
    // opened on the way (Home from a person page is one press, with nothing left behind to Back through).
    if (tv && (showBar || railOpen)) TvRail(
        lastTab.route,
        onTab = { t ->
            when {
                t.route == route -> Unit
                !showBar && t == lastTab && nav.popBackStack(t.route, inclusive = false) -> Unit
                else -> goToTab(nav, t, fromTab = showBar)
            }
        },
        requesters = railRequesters,
        onFocus = { f -> if (!f && railFocused) railOpen = false; railFocused = f },
        onBack = backFromRail,
        // Over a page that isn't a tab the page spans the screen behind the menu, so Right goes back into it here.
        onRight = if (showBar) null else ({
            // Back to the part of the page the remote left (its list or row), then into it.
            if (!runCatching { pageFocus.restoreFocusedChild() }.getOrDefault(false)) runCatching { pageFocus.requestFocus() }
            var steps = 0
            while (steps++ < 4 && focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Enter)) Unit
        }),
    )
    // Screen Handoff: another device asked this one to continue a title.
    val handoff by container.connect.incoming.collectAsStateWithLifecycle()
    val handoffVm = viewModel(key = "handoff") { StreamsViewModel(container.addons, container.debrid, container.settings, container.streamPrefetch, container.downloads) }
    StreamHost(handoffVm, onShowList = {
        handoffVm.state.value.target?.let { t -> nav.navigate(detailsRoute(Title(t.videoId.substringBefore(':'), t.type, t.showName ?: t.title))) }
    })
    handoff?.let { h ->
        com.dipash.app.feature.connect.HandoffCard(h.session.title, h.fromName, onCancel = container.connect::clearIncoming) {
            if (container.connect.incoming.value == null) return@HandoffCard
            container.connect.clearIncoming()
            val s = h.session
            val target = if (s.season != null && s.episode != null) com.dipash.app.feature.streams.StreamTarget(
                TitleType.Series, s.contentId, s.title, s.season!! to s.episode!!, showName = s.title.substringBefore(" · "),
            ) else com.dipash.app.feature.streams.StreamTarget(TitleType.Movie, s.contentId, s.title, showName = s.title)
            handoffVm.autoPlay(target)
        }
    }
    // The player opens only once a stream is found, so the first start step ("looking") shows here, over the screen
    // the Play button is on; the button's own spinner stays. The player takes over with "Got one · warming it up".
    com.dipash.app.core.player.StartLabel(
        com.dipash.app.core.player.StartStep.now(finding = looking.values.any { it }, playerOpen = false, opened = false, picture = false, failed = false),
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            .padding(bottom = 64.dp + if (showBar && !rail) 62.dp else 0.dp),
    )
    val cs = castState
    if (castOpen && cs != null) com.dipash.app.feature.cast.CastController(
        cs, appSettings.player.seekStepSec * 1000L, onClose = { castOpen = false }, onToggle = container.cast::togglePlay,
        onSeekBy = container.cast::seekBy, onSeekTo = container.cast::seekTo, onStop = { container.cast.stop(); castOpen = false },
    )
    }
    }
}

/** Which stream hosts have one-tap Play finding a stream right now (see [StreamHost]). */
private val LocalStartLooking = androidx.compose.runtime.staticCompositionLocalOf<MutableMap<Any, Boolean>?> { null }

/**
 * Runs what a stream view model asks for: opens the player (keeping "Next episode" and "Sources" working
 * when it returns), opens web links, and shows the source list when one-tap Play couldn't start anything.
 */
@Composable
private fun StreamHost(streamsVm: StreamsViewModel, onShowList: () -> Unit) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    streamsVm.deviceSupportsDolbyVision = DolbyVisionFallbackRenderer.deviceSupportsDolbyVision
    val showList by androidx.compose.runtime.rememberUpdatedState(onShowList)
    // Tells the app-wide start line while this host's one-tap Play is finding a stream (and its link). Real state:
    // StreamsState.starting is set when Play is tapped and cleared when the player is handed a stream or it gives up.
    val looking = LocalStartLooking.current
    val finding = streamsVm.state.collectAsStateWithLifecycle().value.starting != null
    LaunchedEffect(looking, finding) { looking?.put(streamsVm, finding) }
    androidx.compose.runtime.DisposableEffect(looking, streamsVm) { onDispose { looking?.remove(streamsVm) } }
    val playerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val target = streamsVm.state.value.target ?: return@rememberLauncherForActivityResult
        when (r.resultCode) {
            // "Next episode" starts the next one straight away, the same way as Play.
            PlayerActivity.RESULT_NEXT -> target.next()?.let { streamsVm.autoPlay(it) }
            PlayerActivity.RESULT_SOURCES -> { streamsVm.open(target); showList() }
            // The link expired: a fresh one from the same source, resuming at the same second.
            PlayerActivity.RESULT_RELINK -> streamsVm.relink(target, r.data?.getLongExtra(PlayerActivity.EXTRA_POSITION, 0L) ?: 0L)
            // One-tap Play's stream showed no picture in time: the next best source, once.
            PlayerActivity.RESULT_SLOW_START -> streamsVm.slowStart(target, r.data?.getLongExtra(PlayerActivity.EXTRA_POSITION, 0L) ?: 0L)
            // It played the add-on's short "not available" clip ("requested stream not found"): the next best source.
            PlayerActivity.RESULT_PLACEHOLDER -> streamsVm.slowStart(target, r.data?.getLongExtra(PlayerActivity.EXTRA_POSITION, 0L) ?: 0L, clip = true)
        }
    }
    LaunchedEffect(streamsVm) {
        streamsVm.events.collect { ev ->
            when (ev) {
                is StreamEvent.Play -> playerLauncher.launch(PlayerActivity.intent(context, ev.playable))
                is StreamEvent.Open -> runCatching { uri.openUri(ev.url) }
                StreamEvent.ShowList -> showList()
            }
        }
    }
}

/** A destination that hands its transition scope to shared artwork. */
private fun NavGraphBuilder.screen(route: String, content: @Composable (NavBackStackEntry) -> Unit) =
    composable(route) { entry ->
        // Each screen remembers where the remote was, for Back on TV.
        val memory = com.dipash.app.core.design.components.rememberFocusMemory()
        CompositionLocalProvider(LocalNavScope provides this, com.dipash.app.core.design.components.LocalFocusMemory provides memory) {
            // TV: account, setup and list screens sit in the TV page layout (stage 5).
            val page = if (com.dipash.app.core.design.components.LocalTv.current) com.dipash.app.feature.tv.tvPageFor(route) else null
            if (page != null) com.dipash.app.feature.tv.TvPage(page) { content(entry) } else content(entry)
        }
    }

/**
 * TV: a tab chosen in the side menu. From a tab it keeps each tab's place as usual; from a page that isn't a tab
 * (a title, a person, a list) the pages opened on the way are dropped, so the tab opens clean and Back has nothing
 * old to step through.
 */
private fun goToTab(nav: NavHostController, tab: Tab, fromTab: Boolean) {
    if (fromTab) return switchTab(nav, tab)
    nav.navigate(tab.route) {
        popUpTo(nav.graph.findStartDestination().id)
        launchSingleTop = true
    }
}

/** Journal design: Library and Watch shown as one Collection, with its four tabs on top. */
@Composable
private fun CollectionFrame(journal: Boolean, current: CollectionTab, onPick: (CollectionTab) -> Unit, content: @Composable () -> Unit) {
    if (!journal) return content()
    Column(Modifier.fillMaxSize()) {
        JournalCollectionTabs(current, onPick)
        Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.statusBars)) { content() }
    }
}

/** Length of the sideways slide between Journal sections and Collection's tabs. */
private const val SWIPE_SLIDE_MS = 240

/**
 * Journal design: Watching, Passport and Sources slide sideways into place (tapped or swiped), each keeping its own
 * place in its list while another is shown. Classic look: the page as it was.
 */
@Composable
internal fun CollectionSlide(journal: Boolean, current: CollectionTab, content: @Composable (CollectionTab) -> Unit) {
    if (!journal) return content(current)
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    androidx.compose.animation.AnimatedContent(
        current, Modifier.fillMaxSize(), label = "collectionTab",
        transitionSpec = {
            val fromRight = (targetState.ordinal > initialState.ordinal) != rtl
            val spec = tween<androidx.compose.ui.unit.IntOffset>(SWIPE_SLIDE_MS, easing = FastOutSlowInEasing)
            androidx.compose.animation.slideInHorizontally(spec) { w -> if (fromRight) w else -w } togetherWith
                androidx.compose.animation.slideOutHorizontally(spec) { w -> if (fromRight) -w else w }
        },
    ) { tab -> holder.SaveableStateProvider(tab.name) { content(tab) } }
}

private fun switchTab(nav: NavHostController, tab: Tab) {
    nav.navigate(tab.route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Width from which the tabs move to a side rail (tablets, foldables open, landscape tablets). */
const val RAIL_MIN_WIDTH_DP = 720

/** The tab bar as a slim side rail for wide screens: same icons and accent, a marker beside the selected tab. */
@Composable
internal fun SideRail(
    route: String?,
    nav: NavHostController,
    requesters: Map<Tab, androidx.compose.ui.focus.FocusRequester> = remember { Tab.entries.associateWith { androidx.compose.ui.focus.FocusRequester() } },
    onFocus: (Boolean) -> Unit = {},
) {
    val c = MaterialTheme.colorScheme
    // TVs can cut off the screen's edges: keep the menu in from the left and off the top and bottom.
    val tv = com.dipash.app.core.design.components.LocalTv.current
    Row(Modifier.fillMaxHeight().background(c.background).then(if (tv) Modifier.padding(start = 20.dp, top = 27.dp, bottom = 27.dp) else Modifier)) {
        // A remote moving Left into the menu lands on the tab you are on, not the top one.
        val current = Tab.entries.firstOrNull { it.route == route }
        val journal = com.dipash.app.core.design.LocalJournal.current
        Column(
            Modifier.fillMaxHeight().width(88.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(androidx.compose.foundation.layout.WindowInsetsSides.Start + androidx.compose.foundation.layout.WindowInsetsSides.Vertical))
                .onFocusChanged { onFocus(it.hasFocus) }
                .railEnter(current?.let { requesters[it] })
                .testTag("sideRail"),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            (if (journal) JournalTabs else Tab.entries).forEach { tab ->
                val selected = if (journal) journalSelected(tab, route) else route == tab.route
                val tint by animateColorAsState(if (selected) c.primary else c.onSurfaceVariant, tween(180), label = "rail")
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(64.dp)
                        .focusRequester(requesters.getValue(tab))
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = androidx.compose.ui.semantics.Role.Tab) { if (route != tab.route) switchTab(nav, tab) }
                        .semantics { this.selected = selected },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val h by animateDpAsState(if (selected) 18.dp else 0.dp, tween(220), label = "railMarker")
                    Box(Modifier.size(2.dp, h).clip(CircleShape).background(c.primary))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(if (selected) tab.selectedIcon else tab.icon, null, tint = tint, modifier = Modifier.size(24.dp))
                        Text(if (journal) tab.journalLabel else tab.label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp), color = tint, modifier = Modifier.padding(top = 3.dp))
                    }
                }
            }
        }
        androidx.compose.material3.VerticalDivider(color = c.outline.copy(alpha = 0.45f), thickness = 0.5.dp)
    }
}

/** Solid, quiet tab bar: line icons, accent for the selected tab and a small marker under it. */
@Composable
private fun BottomBar(route: String?, nav: NavHostController) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(c.background)) {
        HorizontalDivider(color = c.outline.copy(alpha = 0.45f), thickness = 0.5.dp)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(62.dp), verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEach { tab ->
                val selected = route == tab.route
                val tint by animateColorAsState(if (selected) c.primary else c.onSurfaceVariant, tween(180), label = "tab")
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(role = androidx.compose.ui.semantics.Role.Tab) { if (!selected) switchTab(nav, tab) }
                        .semantics { this.selected = selected },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Icon(if (selected) tab.selectedIcon else tab.icon, null, tint = tint, modifier = Modifier.size(23.dp))
                    Text(tab.label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp), color = tint, modifier = Modifier.padding(top = 3.dp))
                    val w by animateDpAsState(if (selected) 14.dp else 0.dp, tween(220), label = "marker")
                    Box(Modifier.padding(top = 4.dp).size(w, 2.dp).clip(CircleShape).background(c.primary))
                }
            }
        }
    }
}

/** IMDb ids of titles finished in Dipash, so mood pages don't suggest them again. */
private fun seenTitles(container: com.dipash.app.AppContainer): suspend () -> Set<String> = {
    container.playback.recent.first().filter { it.finished && it.episode == null }.mapNotNull { it.imdbId }.toSet()
}

private fun DebridAccount.statusLine() = when (this) {
    is DebridAccount.Connected -> user?.let { "Connected as ${it.username}" } ?: "Connected"
    DebridAccount.Disconnected -> "Not connected"
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.railEnter(target: androidx.compose.ui.focus.FocusRequester?): Modifier =
    if (target == null) this
    else focusProperties { enter = { target } }.focusGroup()

@Suppress("unused")
private val NoPadding = PaddingValues(0.dp)

/** Moments play through one-tap Play (a fresh link) at their exact place; files and server videos directly. */
private fun playMoment(
    m: com.dipash.app.core.data.moments.Moment,
    streamsVm: StreamsViewModel,
    play: (Playable) -> Unit,
) {
    if (m.imdbId != null) streamsVm.autoPlay(
        com.dipash.app.feature.streams.StreamTarget(
            if (m.episode != null) com.dipash.app.core.model.TitleType.Series else com.dipash.app.core.model.TitleType.Movie,
            m.key, m.title, m.episode, showName = m.displayName, episodeName = m.episodeLine, backdrop = m.backdrop,
            year = m.year.ifEmpty { null }, release = m.release.ifEmpty { null }, expectDurationMs = m.durationMs,
        ),
        startMs = m.positionMs,
    ) else play(Playable(m.uri, m.title, m.key, m.origin, startMs = m.positionMs, expectDurationMs = m.durationMs))
}
