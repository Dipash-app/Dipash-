package com.dipash.app.feature.memories

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalDensity
import com.dipash.app.core.design.components.JournalButton
import com.dipash.app.core.design.components.focusRing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.focusable
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dipash.app.core.design.SerifDisplay
import com.dipash.app.core.design.components.JournalKicker
import com.dipash.app.core.model.TitleType

/** A title the year page names: tappable, with its poster and backdrop when there are any. */
data class YearTitle(
    val id: String, val type: TitleType, val name: String, val year: String? = null,
    val poster: String? = null, val backdrop: String? = null, val minutes: Int? = null,
)

/** A person the year page names (director or actor), with how many of the year's titles they're in. */
data class YearPerson(val name: String, val count: Int, val role: String, val photo: String? = null, val tmdbId: Int? = null)

/** A saved moment as the year page shows it; [picture] is its saved frame, if there is one. */
data class YearMoment(val id: String, val title: String, val time: String, val words: String, val picture: String? = null)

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
    /** True when genres are known for most of the year's titles (looked up once online, then kept). */
    val hasDetails: Boolean,
    /** True without a TMDB key: the people chapter needs one. */
    val peopleNeedKey: Boolean = false,
    /** The opening picture: a favourite's or the last title's backdrop, or a saved moment's frame. */
    val cover: String? = null,
    /** The cover colour of the year's posters (worked out once, from the posters already on the phone). */
    val glow: Color? = null,
    /** How bright the cover is behind the type (sets the scrim's strength); null until read: the strong scrim. */
    val coverTone: CoverTone? = null,
) {
    val titles get() = films + shows
    val busiest: Int? get() = months.withIndex().maxByOrNull { it.value }?.takeIf { it.value >= 2 && films + episodes >= 6 }?.index
    /** Chapters with enough in them to be worth a page. */
    val showGenres get() = hasDetails && genres.isNotEmpty() && titles >= 5
    val showPeople get() = people.any { it.count >= 2 }
    val empty get() = films == 0 && episodes == 0
    val showMonths get() = busiest != null
    val showBookends get() = first != null && last != null && first.id != last.id && !small
    val small get() = titles <= 5
}

private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
private fun count(n: Int, one: String, many: String = one + "s") = "$n " + if (n == 1) one else many
private fun spelled(n: Int) = listOf("no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").getOrElse(n) { n.toString() }
private fun hm(min: Int) = "${min / 60} h ${min % 60} min"

/** "41:33" under an hour, "1:30:04" from an hour: how the page and the cards write a moment's place. */
fun momentTime(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** The opening line: short, warm and specific to what's there. */
fun headline(r: YearReview): String = when {
    r.empty -> "A quiet year at the pictures"
    r.small -> "${spelled(r.titles).replaceFirstChar { it.uppercase() }} ${if (r.titles == 1) "story" else "stories"}, chosen well"
    r.films >= 50 -> "A year spent in the dark, happily"
    else -> "Your ${r.year} at the pictures"
}

/** Draws a picture by its address, or [fallback]'s designed stand-in when there is none. The app passes Artwork. */
typealias YearArt = @Composable (url: String?, name: String, modifier: Modifier) -> Unit

internal val defaultArt: YearArt = { url, name, m ->
    if (url == null) DesignedPanel(name, m) else com.dipash.app.core.design.components.Artwork(url, name, m, showFallbackText = false)
}

/**
 * Your Year in Film: a magazine-style look back. Works in the classic look and the Journal (it reads the theme's
 * colours and the serif face), and on TV with the remote ([tv]: wider pages and rows). Nothing moves: the cover
 * glow is a still gradient, so the page costs no battery while it's open.
 */
@Composable
fun YearInFilmPage(
    r: YearReview,
    onTitle: (YearTitle) -> Unit,
    onPerson: (YearPerson) -> Unit,
    modifier: Modifier = Modifier,
    tv: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(),
    art: YearArt = defaultArt,
    /** Other years with history, newest first (this one left out), and how to open one. */
    years: List<Int> = emptyList(),
    onYear: (Int) -> Unit = {},
    /** True while genres and people are being looked up (the first time the page opens). */
    lookingUp: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    val edge = if (tv) 64.dp else 22.dp
    CompositionLocalProvider(LocalYearTv provides tv) {
    LazyColumn(
        modifier.fillMaxSize().background(c.background).testTag("yearPage"),
        contentPadding = PaddingValues(top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding() + 48.dp),
    ) {
        item { Cover(r, edge, tv, art) }
        item { Numbers(r, edge, tv) }
        if (r.empty) item {
            Chapter("STILL TO COME", "Nothing finished on this device in ${r.year} yet", edge) {
                Text(modifier = Modifier.yearStop(), text = "When you watch a film or an episode to the end, it starts here. Your year is kept on this device.",
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (r.small && r.all.isNotEmpty()) item { Chapter("THE SHORT LIST", if (r.titles == 1) "The one you watched" else "Every one of them", edge) { Spread(r.all, onTitle, art, tv) } }
        if (r.showBookends) item {
            Chapter("BOOKENDS", "How the year opened and closed", edge) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    PosterTile(r.first!!, "FIRST", onTitle, art, Modifier.weight(1f))
                    PosterTile(r.last!!, "LAST", onTitle, art, Modifier.weight(1f))
                    if (tv) { Spacer(Modifier.weight(1f)); Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (r.showMonths) item { Chapter("THE CALENDAR", "${MONTHS[r.busiest!!]} was your busiest month", edge) { Box(Modifier.yearStop()) { MonthStrip(r.months, r.busiest!!) } } }
        if (r.showGenres) item { Chapter("WHAT YOU REACHED FOR", genreLine(r), edge) { Box(Modifier.yearStop()) { Genres(r.genres.take(5)) } } }
        if (r.showPeople) item { Chapter("FAMILIAR FACES", "The people you kept coming back to", edge) { People(r.people.filter { it.count >= 2 }.take(if (tv) 6 else 4), onPerson, art, tv) } }
        if (!r.small && r.longest != null && (r.longest.minutes ?: 0) >= 150) item {
            Chapter("THE LONG HAUL", "The longest sitting of your year", edge) { Wide(r.longest, hm(r.longest.minutes!!), onTitle, art, tv) }
        }
        if (!r.small && r.favourites.isNotEmpty()) item { Chapter("KEPT CLOSE", "Favourited this year", edge) { Shelf(r.favourites.take(if (tv) 6 else 6), onTitle, art, if (tv) 6 else 3) } }
        if (r.moments.isNotEmpty()) item {
            Chapter("MOMENTS", if (r.moments.size == 1) "The one moment you saved" else "${spelled(r.moments.size).replaceFirstChar { it.uppercase() }} moments you saved", edge) { Moments(r.moments.take(3), art, tv) }
        }
        val others = years.filter { it != r.year }
        if (others.isNotEmpty()) item {
            Chapter("EARLIER YEARS", "Your history goes back further", edge) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    others.forEach { y -> JournalButton(y.toString(), filled = false, modifier = Modifier.testTag("year:$y").yearFocus(RoundedCornerShape(50)), onClick = { onYear(y) }) }
                }
            }
        }
        item { Colophon(r, edge, lookingUp) }
    }
    }
}

/** True on the TV: every block takes the remote's focus (with a visible ring), so a long page scrolls to its end. */
private val LocalYearTv = staticCompositionLocalOf { false }

/** On TV, a gold ring while focused (no grow for wide blocks). */
@Composable private fun Modifier.yearFocus(shape: Shape = RectangleShape, grow: Float = 1.03f): Modifier =
    if (LocalYearTv.current) focusRing(shape, grow) else this

/** On TV, a block with nothing to press still takes focus, so the remote can read every chapter. */
@Composable private fun Modifier.yearStop(): Modifier =
    if (LocalYearTv.current) focusRing(RectangleShape, 1f).focusable() else this

private fun genreLine(r: YearReview): String {
    val (g, n) = r.genres.first()
    return if (n * 2 >= r.titles) "$g, more than anything else" else "Mostly $g, with room for others"
}

/**
 * A picture from the year, clear across its upper part, fading into the page only behind the type (a phone: the
 * lower part; TV: from the left). The scrim is as light as the picture allows: strong only for bright or busy ones,
 * so the kicker and type keep 4.5:1.
 */
@Composable private fun Cover(r: YearReview, edge: Dp, tv: Boolean, art: YearArt) {
    val c = MaterialTheme.colorScheme
    val glow = r.glow ?: c.primary
    val bg = c.background
    val a = if (r.cover == null) 1f else CoverScrim.alpha(r.coverTone, bg, c.primary, c.onBackground)
    val h = if (tv) 440.dp else 560.dp
    Box(Modifier.fillMaxWidth().height(h).testTag("yearCover")) {
        if (r.cover != null) art(r.cover, "", Modifier.fillMaxSize())
        if (tv) {
            // Behind the type on the left; the right of the picture stays clear. Then a soft edge into the page.
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to bg.copy(alpha = a), 0.42f to bg.copy(alpha = a), 0.7f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.72f to Color.Transparent, 1f to bg)))
        } else {
            // The upper 55% stays clear; the scrim starts just above the kicker and ends in the page's colour.
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 0.62f to bg.copy(alpha = a), 0.88f to bg.copy(alpha = maxOf(a, 0.9f)), 1f to bg)))
        }
        // The posters' colour, a faint glow low behind the type.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 0.9f to glow.copy(alpha = 0.14f), 1f to Color.Transparent)))
        Column(Modifier.align(Alignment.BottomStart).then(if (tv) Modifier.fillMaxWidth(0.46f) else Modifier).padding(horizontal = edge).padding(bottom = 22.dp)) {
            Text("YOUR YEAR IN FILM", style = JournalKicker, color = c.primary)
            Text(r.year.toString(), fontFamily = SerifDisplay, fontSize = if (tv) 120.sp else 96.sp, lineHeight = if (tv) 120.sp else 96.sp, color = c.onBackground, modifier = Modifier.padding(top = 4.dp))
            Text(headline(r), fontFamily = SerifDisplay, fontStyle = FontStyle.Italic, fontSize = if (tv) 34.sp else 26.sp, lineHeight = if (tv) 40.sp else 31.sp, color = c.onBackground)
        }
    }
}

@Composable private fun Numbers(r: YearReview, edge: Dp, tv: Boolean) {
    val c = MaterialTheme.colorScheme
    val cells = buildList {
        if (r.films > 0) add(r.films.toString() to if (r.films == 1) "film" else "films")
        if (r.episodes > 0) add(r.episodes.toString() to (if (r.episodes == 1) "episode" else "episodes") + if (r.shows > 0) " of ${count(r.shows, "show")}" else "")
        if (r.hours > 0) add(r.hours.toString() to (if (r.hours == 1) "hour" else "hours") + if (r.hoursFromRuntime) ", estimated" else "")
    }
    if (cells.isEmpty()) return
    Column(Modifier.padding(horizontal = edge).padding(bottom = 8.dp).yearStop()) {
        HorizontalDivider(color = c.outline, thickness = 0.5.dp)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 18.dp)) {
            cells.forEachIndexed { i, (n, label) ->
                if (i > 0) Box(Modifier.padding(horizontal = 12.dp).width(0.5.dp).fillMaxHeight().background(c.outline))
                Column(Modifier.weight(1f)) {
                    Text(n, fontFamily = SerifDisplay, fontSize = if (tv) 52.sp else 40.sp, lineHeight = if (tv) 56.sp else 44.sp, color = c.onBackground)
                    Text(label, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2)
                }
            }
        }
        HorizontalDivider(color = c.outline, thickness = 0.5.dp)
    }
}

@Composable private fun Chapter(kicker: String, title: String, edge: Dp, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = edge).padding(top = 32.dp)) {
        Text(kicker, style = JournalKicker, color = c.primary)
        Text(title, fontFamily = SerifDisplay, fontSize = 24.sp, lineHeight = 29.sp, color = c.onBackground, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
        content()
    }
}

/** No picture: the title set in the serif face on a quiet panel with a brass rule. Never an empty frame. */
@Composable fun DesignedPanel(name: String, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Box(modifier.background(Brush.verticalGradient(listOf(c.surfaceVariant, c.surface))).border(0.5.dp, c.outline).padding(10.dp), contentAlignment = Alignment.BottomStart) {
        if (name.isNotBlank()) Column {
            Box(Modifier.width(18.dp).height(2.dp).background(c.primary))
            Text(name, fontFamily = SerifDisplay, fontSize = 15.sp, lineHeight = 18.sp, color = c.onSurface, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** A poster at an exact 2:3 (same height for every poster in a row), with its name once: under it only if there's art. */
@Composable private fun Poster(t: YearTitle, width: Dp, onTitle: (YearTitle) -> Unit, art: YearArt, caption: Boolean = true) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.width(width).yearFocus().clickable(role = Role.Button, onClickLabel = "Open ${t.name}") { onTitle(t) }) {
        art(t.poster, if (t.poster == null) t.name else "", Modifier.width(width).height(width * 1.5f))
        if (caption) Box(Modifier.height(captionHeight())) {
            if (t.poster != null) Text(t.name, style = MaterialTheme.typography.bodyMedium, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** Room for one line of name under a poster; grows with the phone's text size, so large text is never cut. */
@Composable private fun captionHeight(): Dp = 28.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)

/** A short year's titles, large: one big poster beside two (or one) smaller, like a magazine spread. */
@Composable private fun Spread(items: List<YearTitle>, onTitle: (YearTitle) -> Unit, art: YearArt, tv: Boolean) {
    val caption = captionHeight()
    BoxWithConstraints {
        val gap = 12.dp
        when {
            tv -> Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                // On TV the row fills the width with wide pictures, so three titles aren't lost in a corner.
                items.forEach { Box(Modifier.weight(1f)) { Wide(it, it.year.orEmpty(), onTitle, art, tv = false) } }
                repeat((3 - items.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
            }
            items.size > 3 -> Shelf(items, onTitle, art, 3)
            items.size == 1 -> Poster(items[0], maxWidth * 0.62f, onTitle, art)
            items.size == 2 -> { val half = (maxWidth - gap) / 2; Row(horizontalArrangement = Arrangement.spacedBy(gap)) { items.forEach { Poster(it, half, onTitle, art) } } }
            else -> {
                // Both columns end together: big poster + caption = two small posters + captions + the gap between.
                val small = (maxWidth - gap - (caption + gap) / 1.5f) / 3
                val big = maxWidth - gap - small
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    Poster(items[0], big, onTitle, art)
                    Column(verticalArrangement = Arrangement.spacedBy(gap)) { items.drop(1).forEach { Poster(it, small, onTitle, art) } }
                }
            }
        }
    }
}

@Composable private fun Shelf(items: List<YearTitle>, onTitle: (YearTitle) -> Unit, art: YearArt, per: Int) {
    BoxWithConstraints {
        val gap = 12.dp
        val w = (maxWidth - gap * (per - 1)) / per
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items.chunked(per).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(gap)) { row.forEach { Poster(it, w, onTitle, art) } } }
        }
    }
}

@Composable private fun PosterTile(t: YearTitle, label: String, onTitle: (YearTitle) -> Unit, art: YearArt, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    BoxWithConstraints(modifier) {
        val w = maxWidth
        Column {
            Text(label, style = JournalKicker, color = c.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
            Poster(t, w, onTitle, art)
        }
    }
}

/** A wide backdrop with the title over its lower edge. */
@Composable private fun Wide(t: YearTitle, label: String, onTitle: (YearTitle) -> Unit, art: YearArt, tv: Boolean) {
    val c = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().yearFocus(grow = 1f).clickable(role = Role.Button, onClickLabel = "Open ${t.name}") { onTitle(t) }) {
        val w = if (tv) maxWidth * 0.6f else maxWidth
        Box(Modifier.width(w).height(w * 9f / 16f)) {
            art(t.backdrop ?: t.poster, if (t.backdrop == null && t.poster == null) t.name else "", Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))))
            Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                Text(label.uppercase(), style = JournalKicker, color = c.primary)
                Text(t.name, fontFamily = SerifDisplay, fontSize = 22.sp, lineHeight = 26.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Twelve quiet columns on one baseline, the busiest in the accent with its count above. */
@Composable private fun MonthStrip(months: List<Int>, busiest: Int) {
    val c = MaterialTheme.colorScheme
    val max = months.max().coerceAtLeast(1)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        months.forEachIndexed { i, n ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.BottomCenter) {
                    val barH = (60f * n / max).dp.coerceAtLeast(2.dp)
                    Box(Modifier.fillMaxWidth().height(barH).background(if (i == busiest) c.primary else c.onBackground.copy(alpha = 0.18f)))
                    if (i == busiest) Text(n.toString(), style = MaterialTheme.typography.labelSmall, color = c.primary, modifier = Modifier.offset(y = -barH - 2.dp))
                }
                Text(MONTHS[i].take(1), style = MaterialTheme.typography.labelSmall, color = if (i == busiest) c.primary else c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable private fun Genres(genres: List<Pair<String, Int>>) {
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

@Composable private fun People(people: List<YearPerson>, onPerson: (YearPerson) -> Unit, art: YearArt, tv: Boolean) {
    val c = MaterialTheme.colorScheme
    // Large text: three to a row, so every name and role still fits.
    val per = if (tv) 6 else if (LocalDensity.current.fontScale >= 1.3f) 3 else 4
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        people.take(per).forEach { p ->
            Column(Modifier.weight(1f).yearFocus(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Open ${p.name}") { onPerson(p) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(if (tv) 96.dp else 72.dp).clip(CircleShape).border(1.dp, c.primary.copy(alpha = 0.6f), CircleShape)) {
                    if (p.photo != null) art(p.photo, "", Modifier.fillMaxSize())
                    else Box(Modifier.fillMaxSize().background(com.dipash.app.core.design.components.personBrush(p.name)), contentAlignment = Alignment.Center) {
                        Text(p.name.split(' ').mapNotNull { it.firstOrNull() }.take(2).joinToString(""), fontFamily = SerifDisplay, fontSize = 24.sp, color = Color.White)
                    }
                }
                Text(p.name, fontFamily = SerifDisplay, fontSize = 15.sp, lineHeight = 18.sp, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                // Role and count on their own lines, so large text wraps between words, never inside one.
                Text(p.role, style = MaterialTheme.typography.labelSmall, color = c.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (p.count == 1) "1 title" else "${p.count} titles", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 1)
            }
        }
        repeat(per - people.size.coerceAtMost(per)) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable private fun Moments(moments: List<YearMoment>, art: YearArt, tv: Boolean) {
    val c = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        moments.forEach { m ->
            Row(Modifier.yearStop(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(if (tv) 200.dp else 128.dp).height(if (tv) 112.dp else 72.dp)) {
                    art(m.picture, if (m.picture == null) m.time else "", Modifier.fillMaxSize())
                }
                Column(Modifier.padding(start = 14.dp)) {
                    if (m.words.isNotBlank()) Text("\u201C${m.words}\u201D", fontFamily = SerifDisplay, fontStyle = FontStyle.Italic, fontSize = 17.sp, lineHeight = 22.sp, color = c.onBackground, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text("${m.title} · ${m.time}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

@Composable private fun Colophon(r: YearReview, edge: Dp, lookingUp: Boolean = false) {
    val c = MaterialTheme.colorScheme
    val lines = buildList {
        add("Counted from this device's watch history" + (r.historySince?.let { ", which starts on $it" } ?: "") + ". Rewatches count once; titles you didn't finish aren't counted.")
        if (r.hoursFromRuntime) add("Hours are worked out from running times.")
        if (!r.hasDetails && !r.empty) add(if (lookingUp) "Looking up genres…" else "Genres appear once Dipash has been online with this page open; they're kept on the phone after that.")
        if (r.peopleNeedKey && r.films >= 4) add("With a TMDB key (Settings) this page also shows the directors and actors you watched most.")
        add("Your history stays on this device. Only the titles are looked up, for genres and people.")
    }
    Column(Modifier.padding(horizontal = edge).padding(top = 36.dp).yearStop()) {
        HorizontalDivider(color = c.outline, thickness = 0.5.dp)
        lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp)) }
    }
}
