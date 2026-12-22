package com.dipash.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
fun ReadyRowsSection(
    added: Set<String>, tmdb: Boolean, onToggle: (ReadyRow) -> Unit, modifier: Modifier = Modifier, tv: Boolean = false, hiddenNow: Set<String> = emptySet(),
    /** "Popular films from…": its country, whether that's the phone's own region, and a way to pick another (null: the phone's). */
    country: String = "US", countryFromPhone: Boolean = true, onCountry: (String?) -> Unit = {},
) {
    val c = MaterialTheme.colorScheme
    var picking by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (picking) CountryPicker(country, countryFromPhone, tv, { picking = false }) { onCountry(it); picking = false }
    Column(modifier.testTag("readyRows")) {
        Text("READY-MADE ROWS", style = JournalKicker, color = c.primary)
        Text("Add a row to Home. Each one loads only once it's there.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        ReadyRows.all.map { if (it.id == ReadyRows.REGION) ReadyRows.regionRow(country) else it }.forEach { r ->
            HorizontalDivider(color = c.outline.copy(alpha = 0.5f), thickness = 0.5.dp)
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(r.name, style = MaterialTheme.typography.titleMedium, color = c.onBackground)
                    Text(r.line, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    Text(
                        if (r.source.needsKey && !tmdb) "From ${r.source.label} · needs your TMDB key" else "From ${r.source.label}",
                        style = MaterialTheme.typography.labelSmall, color = if (r.source.needsKey && !tmdb) c.primary else c.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                    if (r.id == ReadyRows.REGION) {
                        // Said plainly: TMDB's popularity is worldwide interest in a film, not a measure of viewing there.
                        Text("TMDB popularity is worldwide interest in a film, not what people in ${ReadyRows.countryName(country)} are watching.",
                            style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.8f))
                        if (r.id in added) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                            Text("Country: ${ReadyRows.countryName(country)}" + regionNote(country, countryFromPhone, tv),
                                style = MaterialTheme.typography.labelMedium, color = c.onBackground, modifier = Modifier.weight(1f, fill = false).padding(end = 10.dp))
                            JournalButton("Change", filled = false, modifier = Modifier.testTag("changeCountry")
                                .then(if (tv) Modifier.focusRing(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)) else Modifier)) { picking = true }
                        }
                    }
                    if (r.id in added && r.id in hiddenNow) Text("Hidden for now: its titles are already on Home.", style = MaterialTheme.typography.labelSmall,
                        color = c.primary, modifier = Modifier.testTag("hiddenNow:${r.id}"))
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

/** A row that needs a TMDB key says so in its place, instead of an empty row. */
@Composable
fun ReadyRowNeedsKey(r: ReadyRow, edge: Dp, onSettings: () -> Unit) {
    val c = MaterialTheme.colorScheme
    // No space of its own above: the look's own gap between rows comes before it, as for any row.
    Column(Modifier.padding(start = edge, end = edge).testTag("needsKey:${r.id}")) {
        Text(r.name, style = MaterialTheme.typography.titleLarge, color = c.onBackground)
        Text("This row comes from TMDB and needs your own TMDB key.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
        JournalButton("Add a key in Settings", filled = false, onClick = onSettings)
    }
}

/** After the country in Organise: where it came from, said truly for this device. */
internal fun regionNote(country: String, fromDevice: Boolean, tv: Boolean): String {
    if (!fromDevice) return ""
    val device = if (tv) "TV" else "phone"
    return if (ReadyRows.validCountry(ReadyRows.deviceCountry()) == country) " (this $device's region)" else " (no region set on this $device)"
}

/**
 * Picks the country for "Popular films from…": the phone's own region first, then every country by name. Nothing
 * reads the location: this is only a choice from a list.
 */
@Composable
fun CountryPicker(current: String, fromPhone: Boolean, tv: Boolean, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val c = MaterialTheme.colorScheme
    val phone = ReadyRows.validCountry(ReadyRows.deviceCountry())
    val all = androidx.compose.runtime.remember {
        java.util.Locale.getISOCountries().map { it to ReadyRows.countryName(it) }.sortedBy { it.second.lowercase() }
    }
    val first = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.background(c.surface, androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).padding(vertical = 12.dp).testTag("countryPicker")) {
            Text("Country for this row", style = MaterialTheme.typography.titleMedium, color = c.onSurface, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            val start = all.indexOfFirst { it.first == current }.coerceAtLeast(0)
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp).testTag("countryList"), state = androidx.compose.foundation.lazy.rememberLazyListState(if (fromPhone) 0 else start + 1)) {
                item("phone") {
                    val device = if (tv) "TV" else "phone"
                    CountryLine(phone?.let { "This $device's region (${ReadyRows.countryName(it)})" } ?: "This $device's region (none set: United States)", fromPhone, tv,
                        Modifier.testTag("country:phone").then(if (fromPhone) Modifier.focusRequester(first) else Modifier)) { onPick(null) }
                }
                items(all.size, key = { all[it].first }) { i ->
                    val (code, name) = all[i]
                    val on = !fromPhone && code == current
                    CountryLine(name, on, tv, Modifier.testTag("country:$code").then(if (on) Modifier.focusRequester(first) else Modifier)) { onPick(code) }
                }
            }
        }
    }
    // On TV the remote starts on the country in use.
    if (tv) androidx.compose.runtime.LaunchedEffect(Unit) { repeat(3) { androidx.compose.runtime.withFrameNanos { } }; runCatching { first.requestFocus() } }
}

@Composable
private fun CountryLine(text: String, on: Boolean, tv: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Text(text, style = MaterialTheme.typography.bodyLarge, color = if (on) c.primary else c.onSurface,
        modifier = modifier.fillMaxWidth().then(if (tv) Modifier.focusRing(androidx.compose.foundation.shape.RoundedCornerShape(2.dp), grow = 1f) else Modifier)
            .androidx_clickable(onClick).padding(horizontal = 20.dp, vertical = 10.dp))
}

private fun Modifier.androidx_clickable(onClick: () -> Unit) = this.then(Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick))

/** A row that couldn't load and has nothing kept from before (offline, or the source failed). */
@Composable
fun ReadyRowUnavailable(name: String, edge: Dp) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(start = edge, end = edge).testTag("readyUnavailable")) {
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
    // Asked whenever this row has nothing yet: on first showing, and again after a retry cleared a failure.
    androidx.compose.runtime.LaunchedEffect(id, state == null) { if (state == null) onNeed(id) }
    val row = ReadyRows.of(id) ?: return
    when (state) {
        null, com.dipash.app.core.data.home.ReadyState.Loading -> loading()
        com.dipash.app.core.data.home.ReadyState.NeedsKey -> ReadyRowNeedsKey(row.copy(name = name), edge, onSettings)
        com.dipash.app.core.data.home.ReadyState.Unavailable -> ReadyRowUnavailable(name, edge)
        is com.dipash.app.core.data.home.ReadyState.Loaded -> titles?.let { loaded(it) }
    }
}

/** A ready-made row that has loaded but whose titles are all on Home already: it draws nothing, not even space. */
fun HomeUiState.hiddenByRepeats(id: String, titles: Map<String, List<Title>?>): Boolean =
    ready[id] is com.dipash.app.core.data.home.ReadyState.Loaded && titles[id] == null

/** What Home already shows (banner, pick, built-in and add-on rows): ready-made rows leave these out. */
fun HomeUiState.shownKeys(also: List<Title> = emptyList()): MutableSet<String> {
    val f = feeds
    val all = f.featured + listOfNotNull(tonight?.title) + f.trendingMovies + f.trendingSeries + f.newReleases + f.topRated +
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

/**
 * One film tonight (phone, classic and Journal looks): one film with the true reason it was chosen. Play starts it
 * only when tapped (the normal Play path), Details opens its page, and Another (while any are left) shows the next.
 * No plot is shown, so Safe Story Mode has nothing to hide; nothing moves on its own.
 */
@Composable
fun OneFilmTonight(
    film: com.dipash.app.core.data.home.TonightFilm, heading: String, onPlay: () -> Unit, onOpen: () -> Unit, onAnother: () -> Unit,
    edge: Dp, journal: Boolean, art: YearArt = defaultArt,
) {
    val c = MaterialTheme.colorScheme
    val t = film.title
    Column(Modifier.padding(horizontal = edge).testTag("oneFilmTonight")) {
        if (journal) Text(heading.uppercase(), style = JournalKicker, color = c.primary)
        else Text(heading, style = MaterialTheme.typography.titleLarge, color = c.onBackground)
        Box(Modifier.padding(top = 10.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(androidx.compose.foundation.shape.RoundedCornerShape(if (journal) 2.dp else 12.dp))
            .clickable(onClickLabel = "Details", onClick = onOpen)) {
            art(t.background ?: t.poster, t.name, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))))
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text(t.name, style = MaterialTheme.typography.headlineSmall, color = Color.White, modifier = Modifier.testTag("tonightTitle"))
                t.year?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f)) }
            }
        }
        Text(film.reason, style = MaterialTheme.typography.bodyLarge, color = c.onBackground, modifier = Modifier.padding(top = 10.dp).testTag("tonightReason"))
        // Wraps onto a second line on a narrow phone or with large text, rather than squeezing a button.
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 12.dp).testTag("tonightButtons"),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            JournalButton("Play", filled = true, modifier = Modifier.testTag("tonightPlay"), onClick = onPlay)
            JournalButton("Details", filled = false, modifier = Modifier.testTag("tonightDetails"), onClick = onOpen)
            if (film.anotherLeft > 0) JournalButton("Another (${film.anotherLeft} left)", filled = false, modifier = Modifier.testTag("tonightAnother"), onClick = onAnother)
        }
    }
}
