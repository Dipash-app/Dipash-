package com.dipash.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dipash.app.core.design.components.JournalButton
import com.dipash.app.core.design.components.JournalKicker
import com.dipash.app.core.design.components.focusRing
import com.dipash.app.core.design.components.focusRow
import com.dipash.app.core.model.Title
import com.dipash.app.core.data.home.ReadyRow
import com.dipash.app.core.data.home.ReadyRows
import com.dipash.app.feature.memories.YearArt
import com.dipash.app.feature.memories.defaultArt

/** In Organise Home rows: the ready-made rows, each with its one line and where it comes from, to add or remove. */
@Composable
fun ReadyRowsSection(added: Set<String>, tmdb: Boolean, onToggle: (ReadyRow) -> Unit, modifier: Modifier = Modifier, tv: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Column(modifier.testTag("readyRows")) {
        Text("READY-MADE ROWS", style = JournalKicker, color = c.primary)
        Text("Add a row to Home. Each one loads only once it's there.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        ReadyRows.all.forEach { r ->
            HorizontalDivider(color = c.outline.copy(alpha = 0.5f), thickness = 0.5.dp)
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(r.name, style = MaterialTheme.typography.titleMedium, color = c.onBackground)
                    Text(r.line, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    Text(
                        if (r.source.needsKey && !tmdb) "From ${r.source.label} · needs your TMDB key" else "From ${r.source.label}",
                        style = MaterialTheme.typography.labelSmall, color = if (r.source.needsKey && !tmdb) c.primary else c.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                }
                val on = r.id in added
                val keyless = r.source.needsKey && !tmdb
                // Adding a row that can't load yet is the user's clear choice: the button says so.
                JournalButton(if (on) "Remove" else if (keyless) "Add, needs key" else "Add", filled = !on && !keyless,
                    modifier = Modifier.testTag("ready:${r.id}").then(if (tv) Modifier.focusRing(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)) else Modifier)) { onToggle(r) }
            }
        }
    }
}

/** A ready-made row on Home: its name, its one line, and the titles. */
@Composable
fun ReadyRowShelf(r: ReadyRow, titles: List<Title>, onOpen: (Title) -> Unit, edge: Dp, posterWidth: Dp = 112.dp, art: YearArt = defaultArt) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 22.dp).testTag("shelf:${r.id}")) {
        Text(r.name, style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.padding(horizontal = edge))
        Text("${r.line} From ${r.source.label}.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = edge, vertical = 2.dp))
        LazyRow(Modifier.focusRow().padding(top = 8.dp), contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(titles, key = { it.id }) { t ->
                Column(Modifier.width(posterWidth)) {
                    art(t.poster, t.name, Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
                    Text(t.name, style = MaterialTheme.typography.bodySmall, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

/** A row that needs a TMDB key says so in its place, instead of an empty row. */
@Composable
fun ReadyRowNeedsKey(r: ReadyRow, edge: Dp, onSettings: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 22.dp, start = edge, end = edge).testTag("needsKey:${r.id}")) {
        Text(r.name, style = MaterialTheme.typography.titleLarge, color = c.onBackground)
        Text("This row comes from TMDB and needs your own TMDB key.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
        JournalButton("Add a key in Settings", filled = false, onClick = onSettings)
    }
}

/** A row that couldn't load and has nothing kept from before (offline, or the source failed). */
@Composable
fun ReadyRowUnavailable(name: String, edge: Dp) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 22.dp, start = edge, end = edge).testTag("readyUnavailable")) {
        Text(name, style = MaterialTheme.typography.titleLarge, color = c.onBackground)
        Text("Couldn't load this row. It will try again when you're back online.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
    }
}

/**
 * A ready-made row's place on Home, in any look: asks for its titles once it's composed (on or near the screen),
 * shows the no-key and offline states, and hands the titles to the look's own row ([loaded]). [titles] is null when
 * the row's titles are all shown elsewhere on Home already, and then nothing is drawn.
 */
@Composable
fun ReadyRowPlace(
    id: String, name: String, state: com.dipash.app.core.data.home.ReadyState?, titles: List<Title>?, edge: Dp,
    onNeed: (String) -> Unit, onSettings: () -> Unit, loading: @Composable () -> Unit, loaded: @Composable (List<Title>) -> Unit,
) {
    androidx.compose.runtime.LaunchedEffect(id) { onNeed(id) }
    val row = ReadyRows.of(id) ?: return
    when (state) {
        null, com.dipash.app.core.data.home.ReadyState.Loading -> loading()
        com.dipash.app.core.data.home.ReadyState.NeedsKey -> ReadyRowNeedsKey(row.copy(name = name), edge, onSettings)
        com.dipash.app.core.data.home.ReadyState.Unavailable -> ReadyRowUnavailable(name, edge)
        is com.dipash.app.core.data.home.ReadyState.Loaded -> titles?.let { loaded(it) }
    }
}

/** What Home already shows (banner, pick, built-in and add-on rows): ready-made rows leave these out. */
fun HomeUiState.shownKeys(also: List<Title> = emptyList()): MutableSet<String> {
    val f = feeds
    val all = f.featured + listOfNotNull(f.tonightsPick) + f.trendingMovies + f.trendingSeries + f.newReleases + f.topRated +
        watchlist + because.flatMap { it.items } + addonRows.flatMap { it.items } + also
    return all.mapTo(HashSet()) { ReadyRows.sameKey(it) }
}

/** The titles each shown ready-made row keeps, in Home's order, after leaving out what's shown above it. */
fun HomeUiState.readyTitles(order: List<String>, also: List<Title> = emptyList()): Map<String, List<Title>?> {
    val shown = shownKeys(also)
    return order.filter { ReadyRows.isReady(it) }.associateWith { id ->
        (ready[id] as? com.dipash.app.core.data.home.ReadyState.Loaded)?.let { ReadyRows.fresh(it.titles, shown) }
    }
}

/** One film tonight: a single pick from the user's own lists, with the true reason it was chosen. */
data class TonightChoice(val title: Title, val reason: String, val runtime: String?, val anotherLeft: Int)

@Composable
fun OneFilmTonight(p: TonightChoice, onPlay: () -> Unit, onOpen: () -> Unit, onAnother: () -> Unit, edge: Dp, art: YearArt = defaultArt, tv: Boolean = false) {
    val c = MaterialTheme.colorScheme
    val ring = if (tv) Modifier.focusRing(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)) else Modifier
    Column(Modifier.padding(horizontal = edge, vertical = 12.dp).testTag("oneFilmTonight")) {
        Text("ONE FILM TONIGHT", style = JournalKicker, color = c.primary)
        Box(Modifier.padding(top = 10.dp).fillMaxWidth().aspectRatio(if (tv) 2.6f else 16f / 9f).clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp))) {
            art(p.title.background, p.title.name, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))))
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text(p.title.name, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Text(listOfNotNull(p.title.year, p.runtime).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
            }
        }
        Text(p.reason, style = MaterialTheme.typography.bodyLarge, color = c.onBackground, modifier = Modifier.padding(top = 10.dp).testTag("tonightReason"))
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            JournalButton("Play", filled = true, modifier = ring.testTag("tonightPlay"), onClick = onPlay)
            JournalButton("Details", filled = false, modifier = ring, onClick = onOpen)
            if (p.anotherLeft > 0) JournalButton("Another (${p.anotherLeft} left)", filled = false, modifier = ring.testTag("tonightAnother"), onClick = onAnother)
        }
    }
}
