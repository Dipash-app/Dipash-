package com.dipash.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dipash.app.core.data.journal.Anniversary
import com.dipash.app.core.data.journal.DoubleFeature
import com.dipash.app.core.data.journal.PlaceSpot
import com.dipash.app.core.data.journal.ThreeReasons
import com.dipash.app.core.data.metadata.FrameParsing
import com.dipash.app.core.data.metadata.Gem
import com.dipash.app.core.design.SerifDisplay
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.design.components.JournalKicker
import com.dipash.app.core.design.components.JournalLink
import com.dipash.app.core.model.Title
import java.util.Locale

private val Serif = TextStyle(fontFamily = SerifDisplay)

/** A film of yours released on this day: the journal prints a special edition for it. */
@Composable
internal fun SpecialEdition(a: Anniversary, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    val t = a.film.title
    Column(
        Modifier.padding(start = Edge, end = Edge, top = Gap).fillMaxWidth().border(1.dp, c.primary, RoundedCornerShape(2.dp)).padding(4.dp)
            .border(0.5.dp, c.primary.copy(alpha = 0.6f), RoundedCornerShape(1.dp)).clickable(role = Role.Button) { onOpen(t) }.testTag("journalAnniversary"),
    ) {
        Text(
            "SPECIAL EDITION  ·  ${a.years} ${if (a.years == 1) "YEAR" else "YEARS"}", style = JournalKicker, color = c.primary, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        )
        Artwork(t.background ?: t.poster, t.name, Modifier.fillMaxWidth().aspectRatio(16f / 9f), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
        Column(Modifier.padding(horizontal = 18.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (a.years == 1) "A year ago today" else "${a.years} years ago today", style = Serif.copy(fontSize = 34.sp, lineHeight = 40.sp),
                color = c.primary, textAlign = TextAlign.Center,
            )
            Text(t.name, style = MaterialTheme.typography.headlineMedium, color = c.onBackground, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
            Text(
                "Released ${a.releasedText} · ${if (a.film.watched) "You've watched it" else "On your list"}",
                style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
            )
            JournalLink("Open the film", "→", Modifier.padding(top = 6.dp)) { onOpen(t) }
            Text("Release date from TMDB", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.7f))
        }
    }
}

/** Two films and the real link between them, shown as a programme for the evening. */
@Composable
internal fun DoubleFeatureBlock(d: DoubleFeature, onOpen: (Title) -> Unit, onPerson: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("journalDoubleFeature")) {
        Heading("The double feature", d.link.replace("Both directed by ", "Two by "), "${d.link}. Watch them in the order they were made.")
        Row(Modifier.padding(horizontal = Edge).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Bill("I", d.first, Modifier.weight(1f), onOpen)
            Text("&", style = Serif.copy(fontSize = 40.sp), color = c.primary, modifier = Modifier.padding(horizontal = 12.dp))
            Bill("II", d.second, Modifier.weight(1f), onOpen)
        }
        d.personId?.let { id ->
            JournalLink(d.link.removePrefix("Both directed by ") + "'s page", "→", Modifier.padding(start = Edge, top = 10.dp)) { onPerson(id) }
        }
    }
}

@Composable
private fun Bill(n: String, t: Title, modifier: Modifier, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(modifier.clickable(role = Role.Button) { onOpen(t) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp))) { Artwork(t.poster, t.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER) }
        Text("$n.  ${t.year?.take(4).orEmpty()}", style = JournalKicker.copy(fontSize = 10.sp), color = c.primary, modifier = Modifier.padding(top = 8.dp))
        Text(t.name, style = MaterialTheme.typography.titleMedium, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A film scored well by enough people that few have found; the facts say so, nothing more. */
@Composable
internal fun UnexpectedPick(g: Gem, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    val t = g.title
    Column(Modifier.padding(top = Gap).clickable(role = Role.Button) { onOpen(t) }.testTag("journalUnexpected")) {
        Heading("The unexpected pick", t.name + (t.year?.let { " (${it.take(4)})" } ?: ""))
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            Artwork(t.background, t.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))
            Row(Modifier.align(Alignment.BottomStart).padding(horizontal = Edge, vertical = 14.dp), verticalAlignment = Alignment.Bottom) {
                Text(t.rating?.let { String.format(Locale.US, "%.1f", it) } ?: "", style = Serif.copy(fontSize = 44.sp, lineHeight = 46.sp), color = Color.White)
                Text(
                    "on TMDB from %,d votes".format(Locale.US, g.votes),
                    style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(start = 12.dp, bottom = 6.dp),
                )
            }
        }
        t.overview?.let {
            Text(FrameParsing.hook(it), style = Serif.copy(fontSize = 18.sp, lineHeight = 25.sp), color = c.onBackground, modifier = Modifier.padding(start = Edge, end = Edge, top = 12.dp))
        }
        Text("Picked for a high TMDB rating from relatively few voters; not on your list or watched", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(start = Edge, top = 6.dp))
    }
}

/** One film from your list and three real facts about it. */
@Composable
internal fun ThreeReasonsBlock(r: ThreeReasons, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("journalThreeReasons")) {
        Heading("One film, three reasons", r.film.name, "From your list")
        Row(Modifier.padding(horizontal = Edge).fillMaxWidth().clickable(role = Role.Button) { onOpen(r.film) }) {
            Box(Modifier.width(112.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp))) { Artwork(r.film.poster, r.film.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER) }
            Column(Modifier.padding(start = 16.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                r.reasons.forEachIndexed { i, reason ->
                    Row {
                        Text("${i + 1}", style = Serif.copy(fontSize = 26.sp, lineHeight = 28.sp), color = c.primary, modifier = Modifier.width(24.dp))
                        Column {
                            Text(reason.text, style = Serif.copy(fontSize = 16.sp, lineHeight = 21.sp), color = c.onBackground)
                            Text(reason.source.uppercase(), style = JournalKicker.copy(fontSize = 9.sp, letterSpacing = 1.sp), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Where your films were made: a photo from Wikimedia Commons, the place, the film, and a map. */
@Composable
internal fun SomewhereOnEarth(spots: List<PlaceSpot>, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    val lead = spots.first()
    Column(Modifier.padding(top = Gap).testTag("journalEarth")) {
        Heading("Somewhere on Earth", "Where your films were made")
        Artwork(lead.place.image, lead.place.name, Modifier.fillMaxWidth().aspectRatio(4f / 3f), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
        Column(Modifier.padding(start = Edge, end = Edge, top = 14.dp)) {
            Text((lead.place.flag?.let { "$it  " } ?: "") + lead.place.name, style = Serif.copy(fontSize = 30.sp, lineHeight = 36.sp), color = c.onBackground)
            Text(
                "A filming location of ${lead.film.name}" + (lead.film.year?.let { " (${it.take(4)})" } ?: ""),
                style = Serif.copy(fontSize = 17.sp, fontStyle = FontStyle.Italic), color = c.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp).clickable(role = Role.Button) { onOpen(lead.film) },
            )
            Row(Modifier.padding(top = 4.dp)) {
                lead.place.geo?.let { g -> JournalLink("Open in Maps", "↗", Modifier.testTag("journalEarthMap")) { runCatching { uri.openUri(g) } } }
                lead.place.wiki?.let { w -> JournalLink("Wikipedia", "↗", Modifier.padding(start = 16.dp)) { runCatching { uri.openUri(w) } } }
            }
            spots.drop(1).forEach { s ->
                HorizontalDivider(Modifier.padding(top = 10.dp), color = c.outline, thickness = 0.5.dp)
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { s.place.geo?.let { g -> runCatching { uri.openUri(g) } } ?: onOpen(s.film) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text((s.place.flag?.let { "$it  " } ?: "") + s.place.name, style = MaterialTheme.typography.bodyLarge, color = c.onBackground, modifier = Modifier.weight(1f))
                    Text(s.film.name, style = MaterialTheme.typography.labelMedium, color = c.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp).width(140.dp), textAlign = TextAlign.End)
                }
            }
            Text(
                "Places: Wikidata · Photos: Wikimedia Commons, under each file's own licence",
                style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
