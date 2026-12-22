package com.dipash.app.feature.memories

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dipash.app.core.design.SerifDisplay
import com.dipash.app.core.design.components.JournalKicker
import com.dipash.app.core.model.TitleType

/** A title the year page names: tappable, with its poster when there is one. */
data class YearTitle(val id: String, val type: TitleType, val name: String, val year: String? = null, val poster: String? = null, val minutes: Int? = null)

/** A person the year page names (director or actor), with how many of the year's titles they're in. */
data class YearPerson(val name: String, val count: Int, val role: String)

/** A saved moment as the year page shows it. */
data class YearMoment(val id: String, val title: String, val time: String, val words: String)

/**
 * One year of this device's history, as worked out by the year's calculator. Every field is a real count; a chapter
 * whose field is empty or too thin is left out of the page rather than padded.
 */
data class YearReview(
    val year: Int,
    /** The first day this device's history has anything for, if it starts inside the year. */
    val historySince: String?,
    val films: Int,
    val episodes: Int,
    val shows: Int,
    val hours: Int,
    /** True when hours come from running times (only "finished" is known), not from time really watched. */
    val hoursFromRuntime: Boolean,
    val all: List<YearTitle>,
    val first: YearTitle?,
    val last: YearTitle?,
    val longest: YearTitle?,
    val genres: List<Pair<String, Int>>,
    val people: List<YearPerson>,
    /** Titles finished per month, January first (12 numbers). */
    val months: List<Int>,
    val favourites: List<YearTitle>,
    val moments: List<YearMoment>,
    /** False without a TMDB key: genres and people need it. */
    val hasDetails: Boolean,
) {
    val titles get() = films + shows
    val busiest: Int? get() = months.withIndex().maxByOrNull { it.value }?.takeIf { it.value >= 2 && films + episodes >= 6 }?.index
    /** Chapters with enough in them to be worth a page. */
    val showGenres get() = hasDetails && genres.isNotEmpty() && films + shows >= 5
    val showPeople get() = hasDetails && people.any { it.count >= 2 }
    val showMonths get() = busiest != null
    val showBookends get() = first != null && last != null && first.id != last.id && titles >= 4
    val small get() = titles <= 5
}

private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
private fun count(n: Int, one: String, many: String = one + "s") = "$n " + if (n == 1) one else many
private fun spelled(n: Int) = listOf("no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").getOrElse(n) { n.toString() }

/** The opening line: short, warm and specific to what's there. */
fun headline(r: YearReview): String = when {
    r.titles == 0 -> "A quiet year at the pictures"
    r.small -> "${spelled(r.titles).replaceFirstChar { it.uppercase() }} ${if (r.titles == 1) "story" else "stories"}, chosen well"
    r.films >= 50 -> "A year spent in the dark, happily"
    else -> "Your ${r.year} at the pictures"
}

/**
 * Your Year in Film: a magazine-style look back. Works in the classic look and the Journal (it reads the theme's
 * colours and the serif face), and on TV with the remote ([tv]: wider pages, two columns, focusable titles).
 */
@Composable
fun YearInFilmPage(
    r: YearReview,
    onTitle: (YearTitle) -> Unit,
    onPerson: (YearPerson) -> Unit,
    modifier: Modifier = Modifier,
    tv: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(),
    poster: @Composable (YearTitle, Modifier) -> Unit = { t, m -> PosterFallback(t, m) },
    smallPoster: @Composable (YearTitle, Modifier) -> Unit = { t, m -> PosterFallback(t, m, compact = true) },
) {
    val c = MaterialTheme.colorScheme
    val edge = if (tv) 64.dp else 22.dp
    LazyColumn(
        modifier.fillMaxSize().background(c.background).testTag("yearPage"),
        contentPadding = PaddingValues(top = contentPadding.calculateTopPadding() + if (tv) 40.dp else 12.dp, bottom = contentPadding.calculateBottomPadding() + 48.dp),
    ) {
        item { Cover(r, edge, tv) }
        item { Numbers(r, edge, tv) }
        if (r.small) item { Chapter("THE SHORT LIST", if (r.titles == 1) "The one you watched" else "Every one of them", edge) { Shelf(r.all, onTitle, poster, tv, big = true) } }
        if (r.showBookends) item {
            Chapter("BOOKENDS", "How the year opened and closed", edge) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Bookend("FIRST", r.first!!, onTitle, smallPoster, Modifier.weight(1f))
                    Bookend("LAST", r.last!!, onTitle, smallPoster, Modifier.weight(1f))
                }
            }
        }
        if (r.showMonths) item { Chapter("THE CALENDAR", "${MONTHS[r.busiest!!]} was your busiest month", edge) { MonthStrip(r.months, r.busiest!!) } }
        if (r.showGenres) item { Chapter("WHAT YOU REACHED FOR", genreLine(r), edge) { Genres(r.genres.take(5), tv) } }
        if (r.showPeople) item { Chapter("FAMILIAR FACES", "The people you kept coming back to", edge) { People(r.people.filter { it.count >= 2 }.take(if (tv) 6 else 4), onPerson, tv) } }
        if (!r.small && r.longest != null && (r.longest.minutes ?: 0) >= 150) item {
            Chapter("THE LONG HAUL", "The longest sitting of your year", edge) { Bookend(hm(r.longest.minutes!!).uppercase(), r.longest, onTitle, smallPoster, Modifier) }
        }
        if (!r.small && r.favourites.isNotEmpty()) item { Chapter("KEPT CLOSE", "Favourited this year", edge) { Shelf(r.favourites.take(if (tv) 8 else 6), onTitle, poster, tv, big = false) } }
        if (r.moments.isNotEmpty()) item { Chapter("MOMENTS", if (r.moments.size == 1) "The one moment you saved" else "${spelled(r.moments.size).replaceFirstChar { it.uppercase() }} moments you saved", edge) { Moments(r.moments.take(3)) } }
        item { Colophon(r, edge) }
    }
}

private fun hm(min: Int) = "${min / 60} h ${min % 60} min"
private fun genreLine(r: YearReview): String {
    val (g, n) = r.genres.first()
    return if (n * 2 >= r.titles) "$g, more than anything else" else "Mostly $g, with room for others"
}

@Composable private fun Cover(r: YearReview, edge: androidx.compose.ui.unit.Dp, tv: Boolean) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = edge).padding(bottom = 28.dp)) {
        Text("YOUR YEAR IN FILM", style = JournalKicker, color = c.primary)
        Text(r.year.toString(), fontFamily = SerifDisplay, fontSize = if (tv) 120.sp else 96.sp, lineHeight = if (tv) 120.sp else 96.sp, color = c.onBackground, modifier = Modifier.padding(top = 4.dp))
        Text(headline(r), fontFamily = SerifDisplay, fontStyle = FontStyle.Italic, fontSize = if (tv) 34.sp else 26.sp, lineHeight = if (tv) 40.sp else 31.sp, color = c.onBackground)
    }
}

@Composable private fun Numbers(r: YearReview, edge: androidx.compose.ui.unit.Dp, tv: Boolean) {
    val c = MaterialTheme.colorScheme
    val cells = buildList {
        if (r.films > 0) add(r.films.toString() to if (r.films == 1) "film" else "films")
        if (r.episodes > 0) add(r.episodes.toString() to (if (r.episodes == 1) "episode" else "episodes") + if (r.shows > 0) " of ${count(r.shows, "show")}" else "")
        if (r.hours > 0) add(r.hours.toString() to if (r.hours == 1) "hour" else "hours")
    }
    if (cells.isEmpty()) return
    Column(Modifier.padding(horizontal = edge).padding(bottom = 8.dp)) {
        HorizontalDivider(color = c.outline, thickness = 0.5.dp)
        Row(Modifier.fillMaxWidth().padding(vertical = 18.dp)) {
            cells.forEachIndexed { i, (n, label) ->
                if (i > 0) Box(Modifier.padding(horizontal = 12.dp).width(0.5.dp).height(if (tv) 72.dp else 56.dp).background(c.outline))
                Column(Modifier.weight(1f)) {
                    Text(n, fontFamily = SerifDisplay, fontSize = if (tv) 52.sp else 40.sp, lineHeight = if (tv) 56.sp else 44.sp, color = c.onBackground)
                    Text(label, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2)
                }
            }
        }
        HorizontalDivider(color = c.outline, thickness = 0.5.dp)
    }
}

@Composable private fun Chapter(kicker: String, title: String, edge: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = edge).padding(top = 28.dp)) {
        Text(kicker, style = JournalKicker, color = c.primary)
        Text(title, fontFamily = SerifDisplay, fontSize = 24.sp, lineHeight = 29.sp, color = c.onBackground, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
        content()
    }
}

/** A designed stand-in when there's no poster: the title set in the serif face on a quiet panel. Never an empty frame. */
@Composable fun PosterFallback(t: YearTitle, modifier: Modifier = Modifier, compact: Boolean = false) {
    val c = MaterialTheme.colorScheme
    if (compact) {
        Box(modifier.background(c.surfaceVariant).border(0.5.dp, c.outline), contentAlignment = Alignment.Center) {
            Text(t.name.trimStart('T', 'h', 'e', ' ').take(1).ifEmpty { t.name.take(1) }, fontFamily = SerifDisplay, fontSize = 26.sp, color = c.primary)
        }
        return
    }
    Box(modifier.background(c.surfaceVariant).border(0.5.dp, c.outline).padding(10.dp), contentAlignment = Alignment.BottomStart) {
        Column {
            Box(Modifier.width(18.dp).height(2.dp).background(c.primary))
            Text(t.name, fontFamily = SerifDisplay, fontSize = 15.sp, lineHeight = 18.sp, color = c.onSurface, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            t.year?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant) }
        }
    }
}

@Composable private fun Shelf(items: List<YearTitle>, onTitle: (YearTitle) -> Unit, poster: @Composable (YearTitle, Modifier) -> Unit, tv: Boolean, big: Boolean) {
    val c = MaterialTheme.colorScheme
    BoxWithConstraints {
        val per = when { big && items.size <= 3 -> items.size.coerceAtLeast(2); tv -> 6; else -> 3 }
        val gap = 12.dp
        val w = (maxWidth - gap * (per - 1)) / per
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items.chunked(per).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { t ->
                        Column(Modifier.width(w).clickable(role = Role.Button, onClickLabel = "Open ${t.name}") { onTitle(t) }) {
                            poster(t, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                            Text(t.name, style = MaterialTheme.typography.bodyMedium, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Bookend(label: String, t: YearTitle, onTitle: (YearTitle) -> Unit, poster: @Composable (YearTitle, Modifier) -> Unit, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Row(modifier.clickable(role = Role.Button, onClickLabel = "Open ${t.name}") { onTitle(t) }, verticalAlignment = Alignment.CenterVertically) {
        poster(t, Modifier.width(56.dp).aspectRatio(2f / 3f))
        Column(Modifier.padding(start = 10.dp)) {
            Text(label, style = JournalKicker, color = c.onSurfaceVariant)
            Text(t.name, fontFamily = SerifDisplay, fontSize = 17.sp, lineHeight = 20.sp, color = c.onBackground, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Twelve quiet columns, the busiest one in the accent. */
@Composable private fun MonthStrip(months: List<Int>, busiest: Int) {
    val c = MaterialTheme.colorScheme
    val max = months.max().coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        months.forEachIndexed { i, n ->
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                if (i == busiest) Text(n.toString(), style = MaterialTheme.typography.labelSmall, color = c.primary)
                Box(Modifier.fillMaxWidth().height((60f * n / max).dp.coerceAtLeast(2.dp)).background(if (i == busiest) c.primary else c.onBackground.copy(alpha = 0.18f)))
                Text(MONTHS[i].take(1), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable private fun Genres(genres: List<Pair<String, Int>>, tv: Boolean) {
    val c = MaterialTheme.colorScheme
    Column {
        genres.forEachIndexed { i, (g, n) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Bottom) {
                Text("${i + 1}", style = JournalKicker, color = c.primary, modifier = Modifier.width(22.dp))
                Text(g, fontFamily = SerifDisplay, fontSize = if (i == 0) 30.sp else 20.sp, lineHeight = if (i == 0) 34.sp else 24.sp, color = c.onBackground, modifier = Modifier.weight(1f))
                Text(count(n, "title"), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
            if (i < genres.lastIndex) HorizontalDivider(color = c.outline.copy(alpha = 0.5f), thickness = 0.5.dp)
        }
    }
}

@Composable private fun People(people: List<YearPerson>, onPerson: (YearPerson) -> Unit, tv: Boolean) {
    val c = MaterialTheme.colorScheme
    Column {
        people.chunked(if (tv) 3 else 2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { p ->
                    Column(Modifier.weight(1f).border(0.5.dp, c.outline).clickable(role = Role.Button, onClickLabel = "Open ${p.name}") { onPerson(p) }.padding(12.dp)) {
                        Text(p.role.uppercase(), style = JournalKicker, color = c.onSurfaceVariant)
                        Text(p.name, fontFamily = SerifDisplay, fontSize = 19.sp, lineHeight = 23.sp, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                        Text(count(p.count, "title") + " this year", style = MaterialTheme.typography.bodySmall, color = c.primary)
                    }
                }
                if (row.size < (if (tv) 3 else 2)) repeat((if (tv) 3 else 2) - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable private fun Moments(moments: List<YearMoment>) {
    val c = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        moments.forEach { m ->
            Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                Box(Modifier.width(2.dp).fillMaxHeight().background(c.primary))
                Column(Modifier.padding(start = 12.dp)) {
                    if (m.words.isNotBlank()) Text("\u201C${m.words}\u201D", fontFamily = SerifDisplay, fontStyle = FontStyle.Italic, fontSize = 18.sp, lineHeight = 23.sp, color = c.onBackground, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text("${m.title} · ${m.time}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

@Composable private fun Colophon(r: YearReview, edge: androidx.compose.ui.unit.Dp) {
    val c = MaterialTheme.colorScheme
    val lines = buildList {
        add("Counted from this device's watch history" + (r.historySince?.let { ", which starts on $it" } ?: "") + ". Rewatches count once; titles you didn't finish aren't counted.")
        if (r.hoursFromRuntime) add("Hours are worked out from running times.")
        if (!r.hasDetails) add("Add a TMDB key in Settings to see your genres and the people you watched most.")
        add("Nothing here leaves your device.")
    }
    Column(Modifier.padding(horizontal = edge).padding(top = 36.dp)) {
        HorizontalDivider(color = c.outline, thickness = 0.5.dp)
        lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp)) }
    }
}
