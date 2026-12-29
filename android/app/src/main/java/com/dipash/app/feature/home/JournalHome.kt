package com.dipash.app.feature.home

import com.dipash.app.core.data.home.HomeLayout
import com.dipash.app.core.data.home.readyRow

import com.dipash.app.core.design.components.fadeToBottom
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.design.SerifDisplay
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.ErrorState
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.design.components.JournalButton
import com.dipash.app.core.design.components.JournalLink
import com.dipash.app.core.design.components.JournalKicker as Kicker
import com.dipash.app.core.design.components.journalMeta as meta
import com.dipash.app.core.design.components.PosterCard
import com.dipash.app.core.design.components.Shimmer
import com.dipash.app.core.design.components.focusRow
import com.dipash.app.core.design.components.rememberArtworkGlow
import com.dipash.app.core.design.components.uniqueKeys
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Home in the Cinema Journal design: read like an edition of a film journal rather than rows of posters. A masthead
 * with today's date, the day's one feature, your stories in progress, a curated shelf, three films laid out like a
 * magazine spread, older greats, this year's films as an editorial list, and smaller rows only where a row is the
 * natural shape (series, your saved titles, add-on catalogues). Everything shown is the same data as the usual Home:
 * no invented reviews or ratings; the headings are the journal's voice, the words under films are their own stories.
 */
@Composable
internal fun JournalHome(
    state: HomeUiState,
    contentPadding: PaddingValues,
    onOpen: (Title) -> Unit,
    onToggleWatchlist: (Title) -> Unit,
    onRetry: () -> Unit,
    onPlay: (PlaybackEntry) -> Unit,
    onUpNext: (UpNext) -> Unit,
    onWatch: (Title) -> Unit,
    topCards: (@Composable () -> Unit)?,
    scenes: ScenesUi,
    /** The edition's date; null: the day the banner was made for (so the date and the day's film always agree). */
    today: LocalDate? = null,
    onBrowse: (com.dipash.app.feature.discover.BrowseSpec) -> Unit = {},
    extras: com.dipash.app.core.data.journal.JournalExtras? = null,
    onPerson: (Int) -> Unit = {},
    onOrganise: (() -> Unit)? = null,
    yearCard: com.dipash.app.feature.memories.YearCardUi? = null,
    onNeedReady: (String) -> Unit = {},
    onTmdbSettings: () -> Unit = {},
    onAnother: () -> Unit = {},
    /** The theme dice in the masthead, beside the date (phones). */
    dice: com.dipash.app.core.design.components.ThemeDiceControl? = null,
) {
    val f = state.feeds
    val today = today ?: f.day ?: LocalDate.now()
    val c = MaterialTheme.colorScheme
    val feature = f.featured.firstOrNull()
    // Films already given a place on the page aren't repeated lower down.
    val used = HashSet<String>().apply { feature?.let { add(it.id) }; state.tonight?.let { add(it.title.id) } }
    val shelf = state.because.firstOrNull()?.let { it.heading to it.items } ?: f.topRated.takeIf { it.isNotEmpty() && !state.layout.isHidden(HomeLayout.TOP) }?.let { "The art of the essential" to it }
    // "Discover more" only where a full page stands behind the shelf: the top-rated catalogue.
    val shelfMore = if (state.because.isEmpty()) com.dipash.app.feature.discover.BrowseSpec(TitleType.Movie, "top", "") else null
    val shelfItems = shelf?.second.orEmpty().filter { it.id !in used }.take(6).also { l -> l.forEach { used += it.id } }
    val spread = (if (state.layout.isHidden(HomeLayout.MOVIES)) emptyList() else f.trendingMovies).filter { it.id !in used }.take(3).also { l -> l.forEach { used += it.id } }
    val currentYear = today.year
    val archive = (if (state.layout.isHidden(HomeLayout.TOP)) emptyList() else f.topRated).filter { it.id !in used && (it.year?.take(4)?.toIntOrNull() ?: currentYear) <= currentYear - 15 }.take(6)
        .also { l -> l.forEach { used += it.id } }
    val fresh = (if (state.layout.isHidden(HomeLayout.NEW)) emptyList() else f.newReleases).filter { it.id !in used }.take(5)
    // The page takes a faint colour from the day's feature, behind the masthead only.
    val glow = rememberArtworkGlow(feature?.background?.let { ImageUrls.sized(it, ImageUrls.BACKDROP) })

    // The day feature's colours drifting slowly behind the whole page, quieter than the classic look's
    // (AmbientGlow's battery rules: still while scrolling, after two minutes, in the background or with animations off).
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    // No header picture: the masthead is on the page, so a light Journal page gets dark status-bar icons.
    com.dipash.app.core.design.components.ReportStatusBarArt(list, hasArt = false)
    com.dipash.app.core.design.components.GlowInk(glow) {
    // The colours as GlowInk leaves them (quieter words lean toward the main text over a glow).
    val c = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    com.dipash.app.core.design.components.AmbientGlow(glow, moving = !list.isScrollInProgress, editorial = true)
    LazyColumn(
        Modifier.fillMaxSize().testTag("journalHome"), state = list,
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 32.dp),
    ) {
        item("masthead") { Masthead(today, dice) }
        if (topCards != null) item("topCards") { Column(Modifier.padding(start = Edge, end = Edge, top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { topCards() } }
        // Your Year in Film (December and January): near the top, as an invitation; hidden in Organise Home rows hides it.
        state.yearCard?.let { y -> if (yearCard != null) item("year") {
            com.dipash.app.feature.memories.YearHomeCard(y, { yearCard.onOpen(y) }, { yearCard.onDismiss(y) }, Modifier.padding(start = Edge, end = Edge, top = 12.dp))
        } }
        if (f.error != null && feature == null) {
            item("error") { ErrorState(f.error, onRetry) }
            return@LazyColumn
        }
        when {
            feature != null -> item("feature") { DailyEdition(feature, feature.id in state.watchlistIds, onOpen, onWatch, onToggleWatchlist) }
            f.loading -> item("featurePh") { Column(Modifier.padding(horizontal = Edge)) { Shimmer(Modifier.fillMaxWidth().aspectRatio(16f / 10f)); Spacer(Modifier.height(16.dp)); Shimmer(Modifier.size(220.dp, 28.dp)) } }
        }
        extras?.anniversaries?.firstOrNull()?.let { a -> item("anniversary") { SpecialEdition(a, onOpen) } }
        // Organise Home rows: the edition's pieces leave out what the user hid; the plain rows below follow their order.
        val story = state.copy(
            continueWatching = if (state.layout.isHidden(HomeLayout.CONTINUE)) emptyList() else state.continueWatching,
            upNext = if (state.layout.isHidden(HomeLayout.UP_NEXT)) emptyList() else state.upNext,
        )
        if (story.continueWatching.isNotEmpty() || story.upNext.isNotEmpty()) item("continue") { ContinueStory(story, onPlay, onUpNext) }
        if (scenes.moments.isNotEmpty() && !state.layout.isHidden(HomeLayout.SCENES)) item("scenes") { YourScenesRow(scenes, Modifier.padding(top = Gap)) }
        if (shelf != null && shelfItems.isNotEmpty()) item("shelf") { CuratorsShelf(shelf.first, shelfItems, onOpen, shelfMore?.let { m -> { onBrowse(m) } }) }
        if (spread.size == 3) item("spread") { Spread(spread, onOpen) }
        extras?.doubleFeature?.let { d -> item("double") { DoubleFeatureBlock(d, onOpen, onPerson) } }
        if (archive.isNotEmpty()) item("archive") { Archive(archive, onOpen) }
        extras?.unexpected?.let { g -> item("unexpected") { UnexpectedPick(g, onOpen) } }
        if (fresh.isNotEmpty()) item("fresh") { FreshList(fresh, onOpen) }
        extras?.reasons?.let { r -> item("reasons") { ThreeReasonsBlock(r, onOpen) } }
        extras?.places?.takeIf { it.isNotEmpty() }?.let { p -> item("earth") { SomewhereOnEarth(p, onOpen) } }
        val shelfRow = state.because.firstOrNull()?.heading
        val journalOrder = state.order(tv = false)
        // Ready-made rows leave out what the edition already shows, The Unexpected Pick included.
        val readyTitles = state.readyTitles(journalOrder.map { it.id }, listOfNotNull(extras?.unexpected?.title, feature))
        journalOrder.forEach { r ->
            when (r.id) {
                // One film tonight, where Tonight's pick's row stands in the user's order.
                HomeLayout.PICK -> state.tonight?.let { t ->
                    item("pick") {
                        Column(Modifier.padding(top = Gap)) {
                            OneFilmTonight(t, r.title, onPlay = { onWatch(t.title) }, onOpen = { onOpen(t.title) }, onAnother = onAnother, edge = Edge, journal = true)
                        }
                    }
                }
                HomeLayout.SERIES -> if (f.trendingSeries.isNotEmpty()) row("series", state.nameOf(r.id, "On the small screen"), "Series people are watching now", f.trendingSeries, onOpen)
                HomeLayout.WATCHLIST -> if (state.watchlist.isNotEmpty()) row("saved", state.nameOf(r.id, "Saved for later"), null, state.watchlist, onOpen)
                HomeLayout.PICKED, HomeLayout.BECAUSE -> state.because
                    .filter { b -> (b.heading == HomeViewModel.PICKED_HEADING) == (r.id == HomeLayout.PICKED) && b.heading != shelfRow }
                    .forEach { b -> row("because-" + b.heading, if (r.id == HomeLayout.PICKED) r.title else b.heading, null, b.items, onOpen) }
                else -> if (com.dipash.app.core.data.home.ReadyRows.isReady(r.id)) item(r.id) {
                    Column(Modifier.padding(top = if (state.hiddenByRepeats(r.id, readyTitles)) 0.dp else Gap).testTag("readyPlace:${r.id}")) {
                        ReadyRowPlace(r.id, r.title, state.ready[r.id], readyTitles[r.id], Edge, onNeedReady, onTmdbSettings,
                            loading = { Column(Modifier.padding(horizontal = Edge)) { Shimmer(Modifier.size(180.dp, 22.dp)); Spacer(Modifier.height(12.dp)); Shimmer(Modifier.fillMaxWidth().height(160.dp)) } }) { titles ->
                            val spec = state.layout.readyRow(r.id)
                            // The country row's line already names TMDB, so its kicker doesn't say it again.
                            Heading(spec?.let { if (it.id == com.dipash.app.core.data.home.ReadyRows.REGION) "Ready-made row" else "From ${it.source.label}" } ?: "From the collection", r.title, spec?.line)
                            val keys = uniqueKeys(titles) { it.id }
                            LazyRow(Modifier.focusRow(), contentPadding = PaddingValues(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(titles.size, key = { keys[it] }) { i -> val t = titles[i]; PosterCard(t, onClick = { onOpen(t) }, width = 116.dp) }
                            }
                        }
                    }
                } else state.addonRows.firstOrNull { HomeLayout.addonId(it.catalog.key) == r.id }?.let { a ->
                    row("addon-" + a.catalog.key, r.title, "From ${a.catalog.addonName}", a.items, onOpen)
                }
            }
        }
        if (f.loading && feature != null) item("loadingMore") { Column(Modifier.padding(Edge)) { Shimmer(Modifier.size(180.dp, 22.dp)); Spacer(Modifier.height(12.dp)); Shimmer(Modifier.fillMaxWidth().height(160.dp)) } }
        if (onOrganise != null && !f.loading) item("organise") { OrganiseLink(onOrganise, Modifier.padding(top = Gap)) }
        item("colophon") {
            Text(
                "— End of today's edition —", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                color = c.onSurfaceVariant.copy(alpha = 0.55f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = Gap),
            )
        }
    }
    }
    }
}

internal val Edge = 22.dp
internal val Gap = 44.dp

/**
 * "SUNDAY, 20 DECEMBER" over a thin rule; the edition number is the day of the year. With [dice], a quiet die in the
 * accent colour ends the "Dipash." line; a long date on a narrow screen or with large text wraps (two lines at most)
 * rather than running into it or the name.
 */
@Composable
private fun Masthead(today: LocalDate, dice: com.dipash.app.core.design.components.ThemeDiceControl? = null) {
    val c = MaterialTheme.colorScheme
    val date = remember(today) { today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())).uppercase() }
    Column(
        Modifier.fillMaxWidth()
            .statusBarsPadding().padding(start = Edge, end = Edge, top = 18.dp, bottom = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Dipash", style = TextStyle(fontFamily = SerifDisplay, fontSize = 34.sp, lineHeight = 36.sp), color = c.onBackground,
                maxLines = 1, softWrap = false, modifier = Modifier.testTag("mastheadName"))
            Text(".", style = TextStyle(fontFamily = SerifDisplay, fontSize = 34.sp, lineHeight = 36.sp), color = c.primary, maxLines = 1, softWrap = false)
            Spacer(Modifier.width(12.dp))
            Text(
                date, style = Kicker, color = c.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.End,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(bottom = 6.dp).testTag("mastheadDate"),
            )
            if (dice != null) {
                // The 48 dp target reaches past the text's edge, so the die itself lines up with the page's margin.
                com.dipash.app.core.design.components.ThemeDiceButton(
                    dice, tint = c.primary, iconSize = 18.dp,
                    modifier = Modifier.padding(start = 2.dp).offset(x = 15.dp, y = 9.dp).testTag("homeThemeDice"),
                )
            }
        }
        HorizontalDivider(Modifier.padding(top = 12.dp), color = c.outline, thickness = 0.5.dp)
        Text("THE DAILY EDITION · Nº ${today.dayOfYear.toString().padStart(3, '0')}", style = Kicker, color = c.primary, modifier = Modifier.padding(top = 12.dp))
        Text("Tonight deserves\na good story.", style = MaterialTheme.typography.displaySmall, color = c.onBackground, modifier = Modifier.padding(top = 10.dp))
    }
}


/** The day's one feature: the whole picture, the title in the display face, its own story, and what you can do. */
@Composable
private fun DailyEdition(t: Title, saved: Boolean, onOpen: (Title) -> Unit, onWatch: (Title) -> Unit, onToggleWatchlist: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("journalFeature")) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 10f).clickable(role = Role.Button) { onOpen(t) },
        ) {
            Artwork(t.background ?: t.poster, t.name, Modifier.fillMaxSize().fadeToBottom(0.55f to 1f, 1f to 0f), requestWidth = ImageUrls.BACKDROP)
        }
        Column(Modifier.padding(horizontal = Edge)) {
            Text(if (t.type == TitleType.Series) "THE FEATURE SERIES" else "THE FEATURE PRESENTATION", style = Kicker, color = c.primary)
            Text(t.name, style = MaterialTheme.typography.displayMedium, color = c.onBackground, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            meta(t)?.let { Text(it, style = Kicker.copy(letterSpacing = 1.2.sp), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp)) }
            t.overview?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Normal), color = c.onBackground.copy(alpha = 0.86f), maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
            }
            Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                JournalButton(if (t.type == TitleType.Series) "SEE EPISODES" else "WATCH FILM", filled = true, Modifier.testTag("journalWatch")) {
                    if (t.type == TitleType.Series) onOpen(t) else onWatch(t)
                }
                JournalButton(if (saved) "SAVED ✓" else "SAVE", filled = false) { onToggleWatchlist(t) }
            }
            // The title's own page: its whole story, cast, trailers and Behind the film.
            JournalLink("Read the full story", "→", Modifier.padding(top = 10.dp).testTag("journalReadStory")) { onOpen(t) }
        }
    }
}

/** A section's heading: a small brass kicker above a serif line. */
@Composable
internal fun Heading(kicker: String, title: String, sub: String? = null) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(start = Edge, end = Edge, bottom = 14.dp)) {
        HorizontalDivider(Modifier.padding(bottom = 14.dp), color = c.outline, thickness = 0.5.dp)
        Text(kicker.uppercase(), style = Kicker, color = c.primary)
        Text(title, style = MaterialTheme.typography.headlineSmall, color = c.onBackground, modifier = Modifier.padding(top = 6.dp))
        sub?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
    }
}

/** Your stories in progress: landscape pictures, a thin brass line for how far you are, the episode named. */
@Composable
private fun ContinueStory(state: HomeUiState, onPlay: (PlaybackEntry) -> Unit, onUpNext: (UpNext) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("journalContinue")) {
        Heading("Continue your story", "Where you left off")
        val entries = state.continueWatching
        val keys = uniqueKeys(entries) { it.key }
        val nextKeys = uniqueKeys(state.upNext) { "n:" + it.target.videoId }
        LazyRow(Modifier.focusRow(), contentPadding = PaddingValues(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(entries.size, key = { keys[it] }) { i ->
                val e = entries[i]
                Landscape(e.artwork ?: e.poster, e.displayName, e.episodeLine, "${(e.progress * 100).toInt()}% WATCHED", e.progress) { onPlay(e) }
            }
            items(state.upNext.size, key = { nextKeys[it] }) { i ->
                val u = state.upNext[i]
                Landscape(u.episode.thumbnail ?: u.show.background, u.show.name, "Next · S${u.episode.season} E${u.episode.number} · ${u.episode.name}", "UP NEXT", null) { onUpNext(u) }
            }
        }
    }
}

@Composable
private fun Landscape(art: String?, name: String, line: String?, kicker: String, progress: Float?, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.width(250.dp).clickable(role = Role.Button, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))) {
            Artwork(art, name, Modifier.fillMaxSize(), requestWidth = ImageUrls.WIDE_CARD)
        }
        if (progress != null) {
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(1.5.dp).background(c.onBackground.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).height(1.5.dp).background(c.primary))
            }
        }
        Text(kicker, style = Kicker.copy(fontSize = 10.sp), color = c.primary, modifier = Modifier.padding(top = 8.dp))
        Text(name, style = MaterialTheme.typography.titleMedium, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        line?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** One large poster with two beside it, then the rest of the shelf as numbered lines, like a magazine's contents. */
@Composable
private fun CuratorsShelf(title: String, items: List<Title>, onOpen: (Title) -> Unit, onMore: (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("journalShelf")) {
        Heading("The curator's shelf", title)
        Row(Modifier.padding(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1.35f)) {
                Poster(items[0], Modifier.fillMaxWidth(), onOpen)
                items[0].overview?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items.getOrNull(1)?.let { Poster(it, Modifier.fillMaxWidth().padding(end = 18.dp), onOpen) }
                items.getOrNull(2)?.let { Poster(it, Modifier.fillMaxWidth().padding(start = 18.dp), onOpen) }
            }
        }
        items.drop(3).forEachIndexed { i, t ->
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(t) }.padding(horizontal = Edge, vertical = 12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text((i + 4).toString().padStart(2, '0'), style = TextStyle(fontFamily = SerifDisplay, fontSize = 22.sp), color = c.primary, modifier = Modifier.width(40.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.name, style = MaterialTheme.typography.titleLarge, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    meta(t)?.let { Text(it, style = Kicker.copy(fontSize = 10.sp), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
        }
        if (onMore != null) JournalLink("Discover more", "→", Modifier.padding(start = Edge, top = 4.dp).testTag("journalShelfMore"), onClick = onMore)
    }
}

/** A poster without a card around it: the picture, then its name beneath in the display face. */
@Composable
private fun Poster(t: Title, modifier: Modifier, onOpen: (Title) -> Unit, showName: Boolean = true) {
    val c = MaterialTheme.colorScheme
    Column(modifier.clickable(role = Role.Button) { onOpen(t) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp))) {
            Artwork(t.poster, t.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
        }
        if (showName) Text(t.name, style = MaterialTheme.typography.titleMedium, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
    }
}

/** Three films, three different worlds: one wide picture across the page, two posters under it, off-centre. */
@Composable
private fun Spread(films: List<Title>, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("journalSpread")) {
        Heading("A world worth exploring", "Three films. Three different worlds.")
        val first = films[0]
        Column(Modifier.padding(horizontal = Edge).clickable(role = Role.Button) { onOpen(first) }) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp))) {
                Artwork(first.background ?: first.poster, first.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.BACKDROP)
            }
            Text(first.name, style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.padding(top = 10.dp))
            first.overview?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
        }
        Row(Modifier.padding(start = Edge, end = Edge, top = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Poster(films[1], Modifier.weight(1f), onOpen)
            Poster(films[2], Modifier.weight(1f).padding(top = 36.dp), onOpen)
        }
    }
}

/** Older greats in two staggered columns, the right one set lower, like a gallery wall. */
@Composable
private fun Archive(films: List<Title>, onOpen: (Title) -> Unit) {
    Column(Modifier.padding(top = Gap).testTag("journalArchive")) {
        Heading("From the archive", "Films that have earned their place", "Highly rated, and at least fifteen years old")
        Row(Modifier.padding(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                films.filterIndexed { i, _ -> i % 2 == 0 }.forEach { Poster(it, Modifier.fillMaxWidth(), onOpen) }
            }
            Column(Modifier.weight(1f).padding(top = 48.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                films.filterIndexed { i, _ -> i % 2 == 1 }.forEach { Poster(it, Modifier.fillMaxWidth(), onOpen) }
            }
        }
    }
}

/** This year's films as an editorial list: a small poster, the name, the first lines of its story. */
@Composable
private fun FreshList(films: List<Title>, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("journalFresh")) {
        Heading("Recently released", "New this year")
        films.forEach { t ->
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(t) }.padding(horizontal = Edge, vertical = 10.dp)) {
                Box(Modifier.width(72.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(4.dp))) {
                    Artwork(t.poster, t.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(t.name, style = MaterialTheme.typography.titleLarge, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    meta(t)?.let { Text(it, style = Kicker.copy(fontSize = 10.sp), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
                    t.overview?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onBackground.copy(alpha = 0.75f), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
                }
            }
        }
    }
}

/** Where a row is the natural shape (many series, your saved titles, an add-on's catalogue): posters, quietly. */
private fun LazyListScope.row(key: String, title: String, sub: String?, titles: List<Title>, onOpen: (Title) -> Unit, top: Dp = Gap) {
    item(key) {
        Column(Modifier.padding(top = top)) {
            Heading(sub ?: "From the collection", title)
            val keys = uniqueKeys(titles) { it.id }
            LazyRow(Modifier.focusRow(), contentPadding = PaddingValues(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(titles.size, key = { keys[it] }) { i -> val t = titles[i]; PosterCard(t, onClick = { onOpen(t) }, width = 116.dp) }
            }
        }
    }
}
