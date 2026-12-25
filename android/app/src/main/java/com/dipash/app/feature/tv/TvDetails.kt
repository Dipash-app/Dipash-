package com.dipash.app.feature.tv

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import com.dipash.app.R
import com.dipash.app.core.data.metadata.ExternalRating
import com.dipash.app.core.data.metadata.PeopleOrder
import com.dipash.app.core.data.metadata.RatingSource
import com.dipash.app.core.design.components.AmbientGlow
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.FaceAlignment
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.design.components.LocalSafeStory
import com.dipash.app.core.design.components.SafeStory
import com.dipash.app.core.design.components.menuKey
import com.dipash.app.core.design.components.personBrush
import com.dipash.app.core.design.components.rememberArtworkGlow
import com.dipash.app.core.model.Episode
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.details.AgeBadge
import com.dipash.app.feature.details.DetailsState
import com.dipash.app.feature.details.RatingBadges
import com.dipash.app.feature.details.officialTrailer
import com.dipash.app.feature.home.HeroLogo
import com.dipash.app.feature.streams.StreamTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The TV title page (stage 2), made for the remote rather than the phone page stretched.
 *
 * The title's picture fills the right of the screen and melts into a glow in its own colours; the logo, facts, story
 * and buttons sit on the left. Play has the focus first. Below: seasons and episodes (series), the cast, then the
 * film's collection, recommendations and similar titles, each a sideways row. Moving down brings each row up under
 * the top of the screen; Back from the sources or a person returns to the same button, episode or card.
 */
@Composable
fun TvDetails(
    state: DetailsState,
    onRetry: () -> Unit,
    onPlay: (StreamTarget) -> Unit,
    onSources: (StreamTarget) -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleFavourite: () -> Unit,
    onTrailer: (String) -> Unit,
    onPerson: (Int) -> Unit,
    onOpen: (Title) -> Unit,
    onToggleWatched: (Episode) -> Unit,
    modifier: Modifier = Modifier,
    /** Video id one-tap Play is starting: Play shows a spinner (OK again stops). */
    startingId: String? = null,
    /** Called once the Play target is known, so streams are fetched before OK. */
    onPrefetch: (StreamTarget) -> Unit = {},
    /** Connections: load them (called when the row is first built), and "How are these two connected?". */
    onShowConnections: () -> Unit = {},
    onLinkSearch: (String) -> Unit = {},
    onLinkPick: (Title) -> Unit = {},
    onLinkReset: () -> Unit = {},
    /** "Memory capsule" (titles finished or with history): a button among the others. */
    capsuleMenu: Boolean = false,
    onCapsule: () -> Unit = {},
    /** Cinema Journal on TV: Beyond the Frame material, when there is enough of it (else null and no entry). */
    frame: com.dipash.app.core.data.metadata.FrameArticle? = null,
    onFrame: () -> Unit = {},
    /** Watched (finished or 90% played): the Beyond the Frame entry mentions After the Credits. */
    frameWatched: Boolean = false,
    /** Cinema Journal on TV: spoiler-free facts for a film not watched yet (null when watched or too thin). */
    beforeYouWatch: com.dipash.app.core.data.metadata.BeforeYouWatch? = null,
    /** Cinema Journal on TV: the Rabbit Hole from this film (under the collection row, as under the phone's Universe row). */
    onRabbitHole: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    // Cinema Journal on TV (TV Settings → Appearance): the same page, buttons and rows, set like a film journal.
    val journal = com.dipash.app.core.design.LocalTvJournal.current
    val d = state.details
    val t = d?.title
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val keys = remember { TvFocusKeys() }
    var saved by rememberSaveable { mutableStateOf<String?>(null) }
    fun Modifier.tvKey(k: String) = focusRequester(keys[k]).onFocusChanged { if (it.isFocused) saved = k }
    // The row the remote moves into comes up to the top of the screen. Started a moment after the focus move, so the
    // list's own "scroll just enough to show it" (which starts with the move) doesn't cancel it.
    // One at a time: a newer move cancels an older one still waiting, so a quick pass through a row never scrolls
    // back to it after the remote has gone on.
    val rowJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    fun rowToTop(index: Int) {
        rowJob[0]?.cancel()
        rowJob[0] = scope.launch {
            delay(40)
            if (list.firstVisibleItemIndex != index || list.firstVisibleItemScrollOffset != 0) list.animateScrollToItem(index)
        }
    }

    Box(modifier.fillMaxSize().background(c.background).testTag("tvDetails")) {
        val wash = rememberArtworkGlow(t?.background ?: t?.poster)
        // The Journal's tint is one still picture (no drifting glow on TV).
        if (journal) AmbientGlow(wash, editorial = true, moving = false) else AmbientGlow(wash)
        val dim by animateFloatAsState(if (list.firstVisibleItemIndex > 0) 0.3f else 1f, label = "tvDetailsDim")
        TvDetailsBackdrop(t?.background ?: t?.poster, Modifier.graphicsLayer { alpha = dim })
        when {
            state.error != null && d == null -> TvMessage(state.error, "Try again", onRetry)
            d == null || t == null -> TvDetailsLoading()
            else -> {
                val ex = state.extras
                val up = state.nextUp
                val playTarget = when {
                    t.type == TitleType.Movie -> StreamTarget.forMovie(t)
                    up != null -> StreamTarget.forEpisode(t, up.episode, d.episodes)
                    else -> null
                }?.copy(rating = ex?.certification, creditScenes = ex?.creditScenes)
                playTarget?.let { p -> LaunchedEffect(p.videoId) { onPrefetch(p) } }
                fun episodeTarget(e: Episode) = StreamTarget.forEpisode(t, e, d.episodes).copy(rating = ex?.certification)

                val seasons = d.seasons
                var season by rememberSaveable(t.id) { mutableStateOf(up?.episode?.season ?: seasons.firstOrNull { it > 0 } ?: seasons.firstOrNull() ?: 1) }
                val cast = ex?.cast?.takeIf { it.isNotEmpty() }?.take(20)?.map { TvPerson(it.id, it.name, it.role.orEmpty(), it.photo) }
                    ?: d.cast.take(10).map { TvPerson(null, it, "", null) }
                val castSorted = remember(cast) { PeopleOrder.sorted(cast, crew = false, role = { it.role }, hasPhoto = { it.photo != null }) }
                val rows = buildList {
                    ex?.collection?.takeIf { it.parts.size > 1 }?.let { add(Triple("collection", it.name, it.parts)) }
                    ex?.recommendations?.takeIf { it.isNotEmpty() }?.let { add(Triple("recs", "Recommendations", it)) }
                    ex?.similar?.takeIf { it.isNotEmpty() }?.let { add(Triple("similar", "More like this", it)) }
                }

                val connections = ex != null && com.dipash.app.core.data.metadata.Connections.pickPeople(ex.cast, ex.crew).size >= 2
                val videos = ex?.videos.orEmpty()
                // The rows in order, so each knows its place when it comes up to the top.
                // Journal: the story, director, Before You Watch and Beyond the Frame under the buttons (real material only).
                // Beyond the Frame only with enough real material (as on phones); Before You Watch only with a few real lines.
                val frameOk = frame?.takeIf { it.worthShowing }
                val before = beforeYouWatch?.takeIf { it.worthShowing }
                val journalPart = journal && (!t.overview.isNullOrBlank() || d.directors.isNotEmpty() || before != null || frameOk != null)
                val rabbit = if (journal && state.universe != null) onRabbitHole else null
                val order = buildList {
                    add("head")
                    if (journalPart) add("journal")
                    if (d.episodes.isNotEmpty()) { add("seasons"); add("episodes") }
                    if (castSorted.isNotEmpty()) add("cast")
                    if (videos.isNotEmpty()) add("videos")
                    if (connections) add("connections")
                    rows.forEach { add(it.first) }
                }
                fun at(k: String) = order.indexOf(k)
                var linkOpen by rememberSaveable { mutableStateOf(false) }

                LazyColumn(Modifier.fillMaxSize().testTag("tvDetailsList"), state = list,
                    // Room below the last row, so every row can come up to the top of the screen.
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 300.dp)) {
                    item("head") {
                        TvDetailsHead(
                            ratingsBehind = com.dipash.app.feature.details.RatingInk.behind(c.background, wash, com.dipash.app.core.design.Dipash.palette.dark),
                            state, playTarget, startingId == playTarget?.videoId,
                            onPlay = { playTarget?.let(onPlay) }, onSources = { playTarget?.let(onSources) },
                            onToggleWatchlist = onToggleWatchlist, onToggleFavourite = onToggleFavourite, onTrailer = onTrailer,
                            onCapsule = if (capsuleMenu) onCapsule else null,
                            journal = journal,
                            keyed = { k -> Modifier.tvKey(k) }, enterAction = { k -> keys[k] },
                            // A moment after the focus move, so the list's own "bring it into view" doesn't undo it.
                            onFocused = { rowJob[0]?.cancel(); rowJob[0] = scope.launch { delay(40); showHead(list, wholeHead = false) } },
                            onUpFromActions = { rowJob[0]?.cancel(); rowJob[0] = scope.launch { showHead(list, wholeHead = true) } },
                        )
                    }
                    if (journalPart) item("journal") {
                        // The remote landing here stops a row's scroll still waiting to start.
                        Box(Modifier.onFocusChanged { if (it.hasFocus) { rowJob[0]?.cancel(); rowJob[0] = null } }) {
                        TvJournalArticle(
                            t, d, ex?.crew.orEmpty(), before, frameOk, frameWatched, onFrame, onPerson, onOpen,
                            keyed = { k -> Modifier.tvKey(k) },
                        )
                        }
                    }
                    if (d.episodes.isNotEmpty()) {
                        item("seasons") {
                            val index = at("seasons")
                            Column(Modifier.padding(top = 4.dp)) {
                                if (journal) TvJournalEpisodesHeading(season) else TvRowHeading("Episodes")
                                TvFocusRow(seasons, key = { it }, tag = "tvSeasons", startAt = seasons.indexOf(season).coerceAtLeast(0), spacing = 10.dp,
                                    onRowFocused = { rowToTop(index) }) { _, n, m ->
                                    TvSeasonChip(if (n == 0) "Specials" else "Season $n", selected = n == season, m.tvKey("season:$n"), journal = journal) { season = n }
                                }
                                // The season's own story, when TMDB has one.
                                ex?.seasons?.firstOrNull { it.number == season }?.overview?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = TvDims.edge, end = 240.dp, top = 6.dp).testTag("tvSeasonStory"))
                                }
                            }
                        }
                        item("episodes") {
                            val episodes = d.episodes.filter { it.season == season }
                            val safe = LocalSafeStory.current
                            val hidden = remember(safe, d.episodes, state.watched) { if (safe) SafeStory.hidden(d.episodes, state.watched) else emptySet() }
                            val start = episodes.indexOfFirst { up != null && it.season == up.episode.season && it.number == up.episode.number }.coerceAtLeast(0)
                            Column {
                                TvFocusRow(episodes, key = { "${it.season}:${it.number}" }, tag = "tvEpisodes:$season", startAt = start,
                                    onRowFocused = { rowToTop(at("seasons")) }) { _, e, m ->
                                    val k = e.season to e.number
                                    TvEpisodeCard(
                                        e, watched = k in state.watched, hidden = k in hidden,
                                        badge = if (up != null && up.episode.season == e.season && up.episode.number == e.number) (if (up.resume) "Resume" else "Next") else null,
                                        modifier = m.tvKey("ep:${e.season}:${e.number}").menuKey { onToggleWatched(e) },
                                        onClick = { onPlay(episodeTarget(e)) }, onLongClick = { onSources(episodeTarget(e)) },
                                    )
                                }
                                Text(
                                    "OK plays · hold OK for all sources · Menu button marks watched",
                                    style = MaterialTheme.typography.labelMedium, color = c.onBackground.copy(alpha = 0.55f),
                                    modifier = Modifier.padding(start = TvDims.edge, top = 2.dp),
                                )
                            }
                        }
                    }
                    if (castSorted.isNotEmpty()) item("cast") {
                        val index = at("cast")
                        Column(Modifier.padding(top = 18.dp)) {
                            TvRowHeading("Cast")
                            TvFocusRow(castSorted, key = { it.name + it.role }, tag = "tvCast", spacing = 10.dp,
                                onRowFocused = { rowToTop(index) }) { i, p, m ->
                                TvPersonCard(p, m.tvKey("cast:$i")) { p.id?.let(onPerson) }
                            }
                        }
                    }
                    if (videos.isNotEmpty()) item("videos") {
                        Column(Modifier.padding(top = 18.dp)) {
                            TvRowHeading(if (videos.size > 1) "Trailers & teasers · ${videos.size}" else "Trailers & teasers")
                            TvFocusRow(videos, key = { it.key }, tag = "tvVideos", onRowFocused = { rowToTop(at("videos")) }) { i, v, m ->
                                TvVideoCard(v, m.tvKey("video:$i")) { onTrailer(v.key) }
                            }
                        }
                    }
                    if (connections) item("connections") {
                        TvConnections(state.connections, onShowConnections, onOpen, onLink = { linkOpen = true },
                            keyed = { k -> Modifier.tvKey(k) }, onRowFocused = { rowToTop(at("connections")) })
                    }
                    rows.forEachIndexed { _, (rowKey, heading, titles) ->
                        item(rowKey) {
                            val index = at(rowKey)
                            Column(Modifier.padding(top = 18.dp)) {
                                TvRowHeading(heading)
                                val cards = remember(titles) { titles.map { it.toCard(rowKey) } }
                                TvFocusRow(cards, key = { it.key }, tag = "tvRow:$rowKey",
                                    onRowFocused = { rowToTop(index) }) { i, card, m ->
                                    TvCard(card, m.tvKey("$rowKey:$i")) { titles.getOrNull(i)?.let(onOpen) }
                                }
                                // Journal: from this franchise, out along every other real connection.
                                if (rowKey == "collection" && rabbit != null) {
                                    JButton("DOWN THE RABBIT HOLE  →", filled = false, Modifier.tvKey("rabbit").padding(start = TvDims.edge).testTag("tvJournalRabbitHole"), link = true, onClick = rabbit)
                                }
                            }
                        }
                    }
                }
                if (linkOpen) com.dipash.app.feature.details.LinkDialog(
                    t.name, state.link, onLinkSearch, onLinkPick, onBack = onLinkReset,
                    onDismiss = { linkOpen = false; onLinkReset() },
                )
                // The first time: Play (or the first button). After Back: the button, episode or card the remote left.
                LaunchedEffect(t.id) {
                    delay(60)
                    val want = saved?.takeIf { keys.has(it) } ?: if (playTarget != null) "play" else "action:list"
                    // Without Play (no episode known yet) the first button that exists takes it.
                    listOf(want, "play", "action:list", "action:trailer", "action:watchlist").distinct()
                        .firstOrNull { k -> keys.has(k) && runCatching { keys[k].requestFocus() }.isSuccess }
                }
            }
        }
    }
}

private data class TvPerson(val id: Int?, val name: String, val role: String, val photo: String?)

/** The top of the page: logo, facts, scores, story, and the buttons. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvDetailsHead(
    /** What the rating numbers sit on (see RatingInk). */
    ratingsBehind: androidx.compose.ui.graphics.Color,
    state: DetailsState,
    playTarget: StreamTarget?,
    starting: Boolean,
    onPlay: () -> Unit,
    onSources: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleFavourite: () -> Unit,
    onTrailer: (String) -> Unit,
    onCapsule: (() -> Unit)?,
    journal: Boolean = false,
    keyed: (String) -> Modifier,
    /** The focus requester for a key given to [keyed], to come back into the row there. */
    enterAction: (String) -> androidx.compose.ui.focus.FocusRequester,
    onFocused: () -> Unit,
    /** Up on the buttons (nothing to focus above): show the top of the page. */
    onUpFromActions: () -> Unit = {},
) {
    val c = MaterialTheme.colorScheme
    val d = state.details ?: return
    val t = d.title
    val ex = state.extras
    val up = state.nextUp
    // TV text is already sized for the sofa: a larger system text size is followed only up to 1.15×, so the head
    // still fits one screen (owner: the page opened with the logo and year above the screen).
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, density.fontScale.coerceAtMost(1.15f)),
    ) {
    Column(
        // At least the usual height, and taller when a title has more to say (several ratings, a long story, larger
        // system text): with a fixed height the top spilled off the screen (owner's photo: the logo and year cut off).
        Modifier.fillMaxWidth().heightIn(min = TV_HEAD).padding(start = TvDims.edge + 8.dp, top = 40.dp, end = TvDims.edge),
        verticalArrangement = Arrangement.Bottom,
    ) {
        if (journal) Column(Modifier.widthIn(max = 560.dp)) {
            // Journal: kicker, the title in the display face (no logo), genres in small capitals, the facts and scores.
            TvJournalTitleBlock(t, d, ex?.certification)
            val imdbJ = t.rating?.takeIf { t.id.startsWith("tt") }
            val tmdbJ = ex?.rating ?: t.rating?.takeIf { !t.id.startsWith("tt") }
            val scoresJ = state.ratings.ifEmpty {
                listOfNotNull(
                    imdbJ?.let { ExternalRating(RatingSource.Imdb, it, "%.1f".format(it)) },
                    tmdbJ?.let { ExternalRating(RatingSource.Tmdb, it, "${(it * 10).roundToInt()}%") },
                )
            }
            if (scoresJ.isNotEmpty()) { Spacer(Modifier.height(10.dp)); RatingBadges(scoresJ.take(5), false, ratingsBehind) }
            state.why?.let { why ->
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = c.primary)); append("Why you might like it  "); pop()
                        append(why)
                    },
                    style = MaterialTheme.typography.labelLarge, color = c.onBackground.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp).testTag("tvWhy"),
                )
            }
        } else Column(Modifier.widthIn(max = 520.dp)) {
            HeroLogo(t, Modifier.heightIn(max = 80.dp).widthIn(max = 400.dp))
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                listOfNotNull(
                    t.year, d.runtime,
                    if (t.type == TitleType.Series && d.seasons.isNotEmpty()) d.seasons.count { it > 0 }.let { "$it season" + if (it == 1) "" else "s" } else null,
                ).forEach { Text(it, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground) }
                ex?.certification?.let { AgeBadge(it, false) }
            }
            val imdb = t.rating?.takeIf { t.id.startsWith("tt") }
            val tmdbScore = ex?.rating ?: t.rating?.takeIf { !t.id.startsWith("tt") }
            val scores = state.ratings.ifEmpty {
                listOfNotNull(
                    imdb?.let { ExternalRating(RatingSource.Imdb, it, "%.1f".format(it)) },
                    tmdbScore?.let { ExternalRating(RatingSource.Tmdb, it, "${(it * 10).roundToInt()}%") },
                )
            }
            if (scores.isNotEmpty()) { Spacer(Modifier.height(10.dp)); RatingBadges(scores.take(5), false, ratingsBehind) }
            // Genres and the director share one line.
            val director = d.directors.take(2).takeIf { it.isNotEmpty() }?.let { (if (d.directors.size > 1) "Directors " else "Director ") + it.joinToString(", ") }
            val genres = listOfNotNull(t.genres.take(3).joinToString("  ·  ").ifBlank { null }, director).joinToString("   |   ")
            if (genres.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(genres, style = MaterialTheme.typography.titleSmall, color = c.onBackground.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!t.overview.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(t.overview, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.85f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            // "Why you might like it" (only with real overlap with what you watched).
            state.why?.let { why ->
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = c.primary)); append("Why you might like it  "); pop()
                        append(why)
                    },
                    style = MaterialTheme.typography.labelLarge, color = c.onBackground.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp).testTag("tvWhy"),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        // The buttons. Play is a white pill with its words; the rest are round icons, and the one the remote is on is
        // named under the row (owner: icons are enough, names only where they help).
        var label by remember { mutableStateOf<String?>(null) }
        // Up from the rows below comes back to the button last used here (Play the first time).
        var lastAction by rememberSaveable { mutableStateOf(if (playTarget != null) "play" else "action:watchlist") }
        val inList = state.entry?.watchlist == true
        val fav = state.entry?.favourite == true
        val trailer = officialTrailer(ex?.videos, d.trailerYoutubeId)
        val actions = buildList {
            if (playTarget != null) add(TvAction("list", "All sources", Icons.AutoMirrored.Filled.List, null, onSources))
            if (trailer != null) add(TvAction("trailer", "Trailer", null, R.drawable.ic_trailer, onClick = { onTrailer(trailer) }))
            add(TvAction("watchlist", if (inList) "In My List" else "Add to My List", if (inList) Icons.Filled.Check else Icons.Filled.Add, null, onToggleWatchlist, on = inList))
            add(TvAction("favourite", if (fav) "Favourite" else "Add to favourites", if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null, onToggleFavourite, on = fav))
            if (onCapsule != null) add(TvAction("capsule", "Memory capsule", Icons.Filled.Star, null, onCapsule))
        }
        Row(
            Modifier.focusProperties { enter = { enterAction(lastAction) } }
                .onFocusChanged { if (it.hasFocus) onFocused() else label = null }
                .onPreviewKeyEvent { if (it.key == Key.DirectionUp && it.type == KeyEventType.KeyDown) onUpFromActions(); false }
                .focusGroup().testTag("tvActions"),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (playTarget != null) {
                androidx.tv.material3.Button(
                    onClick = onPlay,
                    modifier = keyed("play").onFocusChanged { if (it.isFocused) { label = null; lastAction = "play" } }.height(46.dp).testTag("tvPlay"),
                    // Journal: brass with square corners, its words in small capitals.
                    shape = ButtonDefaults.shape(RoundedCornerShape(if (journal) 3 else 50)),
                    colors = ButtonDefaults.colors(
                        containerColor = if (journal) c.primary else Color.White.copy(alpha = 0.9f), contentColor = if (journal) c.onPrimary else Color.Black,
                        focusedContainerColor = Color.White, focusedContentColor = Color.Black,
                    ),
                    scale = ButtonDefaults.scale(focusedScale = 1.06f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 26.dp),
                ) { TvContent { Row(verticalAlignment = Alignment.CenterVertically) {
                    if (starting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = androidx.tv.material3.LocalContentColor.current)
                    else Icon(Icons.Filled.PlayArrow, null, Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    if (journal) Text(tvJournalPlayLabel(t, up, starting), style = Kicker.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp), maxLines = 1)
                    else Text(
                        when {
                            starting -> "Starting…"
                            t.type == TitleType.Movie || up == null -> "Watch now"
                            up.resume -> "Resume S${up.episode.season} E${up.episode.number}"
                            else -> "Play S${up.episode.season} E${up.episode.number}"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp), maxLines = 1,
                    )
                } } }
            }
            actions.forEach { a ->
                Surface(
                    onClick = a.onClick,
                    modifier = keyed("action:${a.key}").onFocusChanged { if (it.isFocused) { label = a.label; lastAction = "action:${a.key}" } }.size(46.dp).testTag("tvAction:${a.key}"),
                    shape = ClickableSurfaceDefaults.shape(if (journal) RoundedCornerShape(3.dp) else CircleShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = c.onBackground.copy(alpha = if (journal) 0.08f else 0.14f), contentColor = if (a.on) c.primary else c.onBackground,
                        focusedContainerColor = Color.White, focusedContentColor = Color.Black,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
                ) {
                    TvContent {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            val icon = a.icon ?: ImageVector.vectorResource(a.drawable!!)
                            Icon(icon, a.label, Modifier.size(22.dp))
                        }
                    }
                }
            }
        }
        Text(
            label.orEmpty(), style = MaterialTheme.typography.labelLarge, color = c.onBackground.copy(alpha = 0.75f),
            modifier = Modifier.padding(top = 8.dp, start = 4.dp).height(18.dp).testTag("tvActionLabel"),
        )
    }
    }
}

private data class TvAction(
    val key: String, val label: String, val icon: ImageVector?, val drawable: Int?, val onClick: () -> Unit, val on: Boolean = false,
)

/** How tall the top of the page is: the next row's heading peeks in under it, inviting the remote down. */
private val TV_HEAD = 452.dp

/**
 * Brings the title's head into view. When it fits on the screen the page goes to the very top. When it is taller,
 * the buttons stay on screen with as much above them as fits ([wholeHead]: the very top, for Up on the buttons).
 */
private suspend fun showHead(list: androidx.compose.foundation.lazy.LazyListState, wholeHead: Boolean) {
    val info = list.layoutInfo
    val head = info.visibleItemsInfo.firstOrNull { it.index == 0 }
    val viewport = info.viewportEndOffset - info.viewportStartOffset
    val target = if (wholeHead || head == null || head.size <= viewport) 0 else head.size - viewport
    if (list.firstVisibleItemIndex != 0 || list.firstVisibleItemScrollOffset != target) list.animateScrollToItem(0, target)
}

@Composable
internal fun TvRowHeading(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
        color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(start = TvDims.edge, top = 10.dp, bottom = 4.dp),
    )
}

/** The picture on the right, melting into the page to the left and at the bottom (a mask, so the glow shows through). */
@Composable
private fun TvDetailsBackdrop(url: String?, modifier: Modifier) {
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier.align(Alignment.TopEnd).fillMaxWidth(0.74f).aspectRatio(16f / 9f)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.38f to Color.Black.copy(alpha = 0.45f), 0.7f to Color.Black), blendMode = BlendMode.DstIn)
                    drawRect(Brush.verticalGradient(0.45f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        ) {
            if (url != null) Artwork(url, "", Modifier.fillMaxSize(), showFallbackText = false, requestWidth = ImageUrls.BACKDROP)
        }
    }
}

@Composable
private fun TvSeasonChip(text: String, selected: Boolean, modifier: Modifier, journal: Boolean = false, onSelect: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onSelect,
        // The season follows the remote: resting on a chip shows its episodes below, OK isn't needed.
        modifier = modifier.onFocusChanged { if (it.isFocused) onSelect() }.height(38.dp).testTag("tvSeason:$text"),
        // Journal: the seasons as words in small capitals, square corners.
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(if (journal) 3 else 50)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) c.onBackground.copy(alpha = 0.22f) else c.onBackground.copy(alpha = 0.08f),
            contentColor = if (selected) c.onBackground else c.onBackground.copy(alpha = 0.7f),
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        TvContent {
            Box(Modifier.height(38.dp).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                if (journal) Text(text.uppercase(), style = Kicker.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold))
                else Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal))
            }
        }
    }
}

/** An episode: its picture (watched ones dimmed with a tick, the next one marked), number and name, a line of story. */
@Composable
private fun TvEpisodeCard(
    e: Episode, watched: Boolean, hidden: Boolean, badge: String?, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.width(TV_EPISODE)) {
        Card(
            onClick = onClick, onLongClick = onLongClick,
            modifier = modifier.fillMaxWidth().aspectRatio(16f / 9f).testTag("tvEpisode:${e.season}:${e.number}"),
            shape = CardDefaults.shape(shape),
            scale = CardDefaults.scale(focusedScale = 1.06f),
            border = CardDefaults.border(focusedBorder = Border(BorderStroke(2.5.dp, c.primary), shape = shape)),
            colors = CardDefaults.colors(containerColor = c.surfaceVariant),
        ) {
            Box(Modifier.fillMaxSize()) {
                if (hidden) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("E${e.number}", style = MaterialTheme.typography.titleLarge, color = c.onSurfaceVariant)
                    }
                } else Artwork(e.thumbnail, "E${e.number}", Modifier.fillMaxSize(), requestWidth = ImageUrls.WIDE_CARD)
                if (watched) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
                    Icon(
                        Icons.Filled.Check, "Watched", tint = Color.Black,
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(c.primary).padding(3.dp),
                    )
                }
                badge?.let {
                    Text(
                        it.uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.Black,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(4.dp)).background(c.primary).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Text(
            if (hidden) "Episode ${e.number}" else "${e.number}. ${e.name}",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = if (watched) c.onBackground.copy(alpha = 0.6f) else c.onBackground,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, start = 2.dp),
        )
        val line = when {
            hidden -> "Hidden until you get here"
            !e.overview.isNullOrBlank() -> e.overview
            else -> e.released.orEmpty()
        }
        if (line.isNotBlank()) Text(
            line, style = MaterialTheme.typography.labelMedium, color = c.onBackground.copy(alpha = 0.6f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp, start = 2.dp),
        )
    }
}

private val TV_EPISODE = 236.dp

/** A cast member: round photo (or initials on a colour from the name), name and role. OK opens their page. */
@Composable
private fun TvPersonCard(p: TvPerson, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.width(104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            enabled = p.id != null,
            modifier = modifier.size(84.dp).testTag("tvPerson:${p.name}"),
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
        if (p.role.isNotBlank()) Text(p.role, style = MaterialTheme.typography.labelMedium, color = c.onBackground.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun TvDetailsLoading() {
    Column(Modifier.padding(start = TvDims.edge + 8.dp, top = 260.dp)) {
        repeat(3) { i ->
            Box(Modifier.width(if (i == 0) 320.dp else 460.dp).height(if (i == 0) 44.dp else 14.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)))
            Spacer(Modifier.height(14.dp))
        }
    }
}

/** A message in the middle of a TV screen with one button (focused), e.g. "Try again". */
@Composable
internal fun TvMessage(message: String, button: String, onClick: () -> Unit) {
    val requester = remember { androidx.compose.ui.focus.FocusRequester() }
    Column(Modifier.fillMaxSize().padding(64.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        androidx.tv.material3.Button(onClick = onClick, modifier = Modifier.focusRequester(requester)) { TvContent { Text(button) } }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { requester.requestFocus() } }
}
