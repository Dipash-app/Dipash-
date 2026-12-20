package com.dipash.app.feature.frame

import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dipash.app.core.data.metadata.DirectorSignature
import com.dipash.app.core.data.metadata.FrameArticle
import com.dipash.app.core.data.metadata.FrameFilm
import com.dipash.app.core.data.metadata.FrameStory
import com.dipash.app.core.data.metadata.Milestone
import com.dipash.app.core.data.metadata.TitleCollection
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.ImageUrls
import com.dipash.app.core.design.components.JournalEdge
import com.dipash.app.core.design.components.JournalKicker
import com.dipash.app.core.design.components.JournalLink
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType

/** The chapter number a block's headline carries ("03 / THE MONEY"), set by Beyond the Frame for each numbered block. */
internal val LocalChapter = compositionLocalOf<Int?> { null }

/** "03 / " for chapter 3, nothing outside a numbered block. */
@Composable
internal fun chapterPrefix(): String = LocalChapter.current?.let { "%02d / ".format(it) }.orEmpty()

/** A small brass label inside a block ("THE ENDING", "WHAT THEY MAKE"). */
@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = JournalKicker.copy(fontSize = 10.sp, letterSpacing = 1.2.sp), color = MaterialTheme.colorScheme.primary, modifier = modifier)
}

/**
 * A photo filling the screen, with a real headline set over it: words quoted in the film's Wikipedia article,
 * credited and linked to their section.
 */
@Composable
internal fun PhotoMoment(img: String, headline: String, credit: String, url: String?, openUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.padding(top = Gap).fillMaxWidth().testTag("framePhotoMoment")) {
        Artwork(img, "", Modifier.fillMaxSize(), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.15f), 0.45f to Color.Black.copy(alpha = 0.2f), 1f to Color.Black.copy(alpha = 0.86f))))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = JournalEdge, vertical = 30.dp)) {
            Text("“", style = Serif.copy(fontSize = 64.sp, lineHeight = 52.sp), color = MaterialTheme.colorScheme.primary)
            Text(headline, style = Serif.copy(fontSize = 30.sp, lineHeight = 38.sp), color = Color.White)
            val style = JournalKicker.copy(fontSize = 10.sp, letterSpacing = 0.8.sp)
            Text(
                "— $credit" + if (url != null) "  ↗" else "", style = style, color = Color.White.copy(alpha = 0.78f),
                modifier = Modifier.padding(top = 12.dp).then(if (url != null) Modifier.clip(RoundedCornerShape(2.dp)).clickable(role = Role.Button) { openUrl(url) } else Modifier).padding(vertical = 6.dp),
            )
        }
    }
}

/**
 * Director's Signature: the director's films counted from TMDB, set as an editorial spread. Numbers, the genres they
 * return to, recurring keywords, the people they keep working with, and the filmography. No opinions, only counts.
 */
@Composable
internal fun SignatureSpread(sig: DirectorSignature, currentTmdbId: Int?, onPerson: (Int) -> Unit, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = Gap).testTag("frameSignature")) {
        Head("Director's signature", sig.name)
        sig.styleLine(currentTmdbId)?.let {
            Text(it, style = Serif.copy(fontSize = 19.sp, lineHeight = 26.sp, fontStyle = FontStyle.Italic), color = c.onSurfaceVariant, modifier = Modifier.padding(start = JournalEdge, end = JournalEdge, top = 8.dp))
        }
        Row(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 18.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Numeral(sig.films.size.toString(), if (sig.films.size == 1) "Film" else "Films", Modifier.weight(1f))
            val years = when {
                sig.firstYear == null -> null
                sig.lastYear == null || sig.lastYear == sig.firstYear -> sig.firstYear.toString()
                else -> "${sig.firstYear}–${sig.lastYear.toString().takeLast(2)}"
            }
            years?.let { Numeral(it, "Years", Modifier.weight(1.4f)) }
            sig.averageRating?.let { Numeral(String.format(java.util.Locale.US, "%.1f", it), "Average · TMDB", Modifier.weight(1f)) }
        }
        if (sig.stills.isNotEmpty()) {
            LazyRow(Modifier.padding(top = 22.dp), contentPadding = PaddingValues(horizontal = JournalEdge), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sig.stills.size) { i ->
                    Artwork(sig.stills[i], "", Modifier.width(if (i == 0) 300.dp else 220.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(2.dp)), requestWidth = ImageUrls.BACKDROP, showFallbackText = false)
                }
            }
            Text("Stills from ${sig.name.substringAfterLast(' ')}'s films · TMDB", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(start = JournalEdge, top = 6.dp))
        }
        if (sig.genres.isNotEmpty()) {
            Label("What they make", Modifier.padding(start = JournalEdge, top = 22.dp))
            val total = sig.films.size.coerceAtLeast(1)
            sig.genres.take(4).forEach { (g, n) ->
                Row(Modifier.padding(start = JournalEdge, end = JournalEdge, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(g, style = MaterialTheme.typography.bodyMedium, color = c.onBackground, modifier = Modifier.width(112.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BoxWithConstraints(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.outline.copy(alpha = 0.35f))) {
                        Box(Modifier.width(maxWidth * (n.toFloat() / total).coerceIn(0.04f, 1f)).height(6.dp).background(c.primary))
                    }
                    Text("$n of $total", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp).width(48.dp))
                }
            }
        }
        if (sig.keywords.isNotEmpty()) {
            Label("Ideas they return to", Modifier.padding(start = JournalEdge, top = 22.dp))
            Text(
                sig.keywords.take(6).joinToString("  ·  ") { it.first },
                style = Serif.copy(fontSize = 18.sp, lineHeight = 26.sp, fontStyle = FontStyle.Italic), color = c.onBackground,
                modifier = Modifier.padding(start = JournalEdge, end = JournalEdge, top = 6.dp),
            )
        }
        if (sig.collaborators.isNotEmpty()) {
            Label("The company they keep", Modifier.padding(start = JournalEdge, top = 22.dp))
            LazyRow(Modifier.padding(top = 8.dp), contentPadding = PaddingValues(horizontal = JournalEdge - 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                items(sig.collaborators.size) { i ->
                    val p = sig.collaborators[i]
                    Face(p.name, "${p.role.replace("Cinematography", "Camera")}\n${p.films} films", p.photo, { onPerson(p.id) }, size = 72.dp)
                }
            }
        }
        if (sig.films.size > 1) {
            Label("The filmography", Modifier.padding(start = JournalEdge, top = 18.dp))
            val films = sig.films.sortedBy { it.year ?: "9999" }
            LazyRow(Modifier.padding(top = 10.dp), contentPadding = PaddingValues(horizontal = JournalEdge), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(films.size) { i ->
                    val f = films[i]
                    val here = Tmdb.parseTitleId(f.id)?.second == currentTmdbId
                    Column(Modifier.width(92.dp).clickable(role = Role.Button, enabled = !here) { onOpen(f) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp)).then(if (here) Modifier.border(2.dp, c.primary, RoundedCornerShape(2.dp)) else Modifier)) {
                            Artwork(f.poster, f.name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
                        }
                        Text(f.year?.take(4).orEmpty() + if (here) "  · THIS" else "", style = JournalKicker.copy(fontSize = 9.sp), color = c.primary, modifier = Modifier.padding(top = 5.dp))
                        Text(f.name, style = MaterialTheme.typography.labelMedium, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Text("Counted from TMDB: films as director, their genres, keywords and credits", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(start = JournalEdge, end = JournalEdge, top = 10.dp))
    }
}

@Composable
private fun Numeral(value: String, label: String, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier) {
        val big = value.length <= 4
        Text(value, style = Serif.copy(fontSize = if (big) 44.sp else 32.sp, lineHeight = 46.sp), color = c.primary, maxLines = 1, softWrap = false)
        Text(label.uppercase(), style = JournalKicker.copy(fontSize = 9.sp, letterSpacing = 1.sp), color = c.onSurfaceVariant)
    }
}

/**
 * The film's life in real dates (Wikidata and TMDB). A point with a matching article passage or a picture opens to
 * show it; the others are plain lines, never pretend buttons.
 */
@Composable
internal fun TimelineBlock(points: List<Milestone>, a: FrameArticle, section: (String?) -> String?, openUrl: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    val stories = a.stories.associateBy { it.category }
    Column(Modifier.padding(top = Gap).testTag("frameTimeline")) {
        Head("A life in dates", "The timeline")
        Column(Modifier.padding(top = 16.dp)) {
            points.forEachIndexed { i, m ->
                val story = m.category?.let { stories[it] }
                val expandable = story != null || m.image != null
                var open by rememberSaveable(m.label) { mutableStateOf(false) }
                val line = c.outline
                val dot = c.primary
                val last = i == points.lastIndex
                Row(
                    Modifier.fillMaxWidth()
                        .then(if (expandable) Modifier.clickable(role = Role.Button) { open = !open } else Modifier)
                        .drawBehind {
                            val x = JournalEdge.toPx() + 62.dp.toPx()
                            val top = 14.dp.toPx()
                            if (!last) drawLine(line, Offset(x, top), Offset(x, size.height + 2.dp.toPx()), strokeWidth = 1.dp.toPx())
                            drawCircle(dot, radius = 4.dp.toPx(), center = Offset(x, top))
                        }
                        .padding(start = JournalEdge, end = JournalEdge, bottom = 18.dp)
                        .animateContentSize()
                        .testTag("milestone"),
                ) {
                    Text(m.year.toString(), style = Serif.copy(fontSize = 22.sp, lineHeight = 26.sp), color = c.primary, modifier = Modifier.width(52.dp))
                    Spacer(Modifier.width(26.dp))
                    Column(Modifier.weight(1f)) {
                        if (m.dateText != m.year.toString()) Text(m.dateText.uppercase(), style = JournalKicker.copy(fontSize = 9.sp, letterSpacing = 1.sp), color = c.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.Top) {
                            Text(m.label, style = MaterialTheme.typography.bodyLarge, color = c.onBackground, modifier = Modifier.weight(1f))
                            if (expandable) Text(if (open) "↑" else "↓", style = MaterialTheme.typography.bodyMedium, color = c.primary, modifier = Modifier.padding(start = 8.dp))
                        }
                        if (open) {
                            m.image?.let { img -> Artwork(img, "", Modifier.padding(top = 10.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(2.dp)), requestWidth = ImageUrls.BACKDROP, showFallbackText = false) }
                            story?.let { s ->
                                Text(s.hook, style = Serif.copy(fontSize = 17.sp, lineHeight = 24.sp), color = c.onBackground.copy(alpha = 0.9f), modifier = Modifier.padding(top = 10.dp))
                                SourceLink("Wikipedia · ${s.heading}", section(s.anchor), openUrl)
                            }
                            if (story == null) m.link?.let { SourceLink("Read more", it, openUrl) }
                        }
                    }
                }
            }
        }
        Text("Dates from Wikidata and TMDB", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(start = JournalEdge))
    }
}

/** What After the Credits has to show for this film, or null when there is nothing. */
internal fun afterTheCredits(a: FrameArticle, legacyAnchor: String?): AfterCredits? {
    val sequel = a.sequel?.takeIf { it.anchor != legacyAnchor }
    val after = AfterCredits(a.ending, a.interpretations, sequel, a.facts.follows, a.facts.followedBy)
    return after.takeIf { it.ending != null || it.interpretations.isNotEmpty() || it.sequel != null || it.follows.isNotEmpty() || it.followedBy.isNotEmpty() }
}

internal data class AfterCredits(
    val ending: FrameStory?,
    val interpretations: List<FrameStory>,
    val sequel: FrameStory?,
    val follows: List<FrameFilm>,
    val followedBy: List<FrameFilm>,
)

/**
 * After the Credits: the ending, interpretations and what came next. Shut until the film is watched (finished, or
 * 90% played), then opened only by a tap past a spoiler warning.
 */
@Composable
internal fun AfterTheCreditsBlock(
    after: AfterCredits, watched: Boolean, name: String, collection: TitleCollection?, selfTmdbId: Int?,
    section: (String?) -> String?, openUrl: (String) -> Unit, onOpen: (Title) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var revealed by rememberSaveable(name) { mutableStateOf(false) }
    Column(Modifier.padding(top = Gap).testTag("frameAfter")) {
        Head("After the credits", if (watched) "The ending, and what it means" else "Opens once you've seen it")
        when {
            !watched -> Text(
                "This chapter holds the ending of $name. It opens after you finish the film (or play 90% of it) in Dipash, so nothing here can spoil it.",
                style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(start = JournalEdge, end = JournalEdge, top = 10.dp).testTag("frameAfterLocked"),
            )
            !revealed -> Column(
                Modifier.padding(start = JournalEdge, end = JournalEdge, top = 14.dp).fillMaxWidth().border(0.5.dp, c.primary.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
                    .padding(18.dp),
            ) {
                Label("Spoiler warning")
                Text(
                    listOfNotNull(
                        "how it ends".takeIf { after.ending != null },
                        "${after.interpretations.size} reading${if (after.interpretations.size == 1) "" else "s"} of it".takeIf { after.interpretations.isNotEmpty() },
                        "what came next".takeIf { after.sequel != null || after.followedBy.isNotEmpty() },
                    ).joinToString(", ").replaceFirstChar { it.uppercase() }.ifEmpty { "Where the story goes" } + ".",
                    style = Serif.copy(fontSize = 19.sp, lineHeight = 26.sp), color = c.onBackground, modifier = Modifier.padding(top = 6.dp),
                )
                JournalLink("Reveal", "↓", Modifier.padding(top = 4.dp).testTag("frameReveal")) { revealed = true }
            }
            else -> Column(Modifier.padding(start = JournalEdge, end = JournalEdge).testTag("frameAfterOpen")) {
                after.ending?.let { s ->
                    Label("The ending", Modifier.padding(top = 16.dp))
                    Text(s.text, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp), color = c.onBackground.copy(alpha = 0.9f), modifier = Modifier.padding(top = 6.dp))
                    SourceLink("Wikipedia · ${s.heading} (its last paragraphs)", section(s.anchor), openUrl)
                }
                after.interpretations.forEach { s ->
                    HorizontalDivider(Modifier.padding(top = 14.dp), color = c.outline, thickness = 0.5.dp)
                    Label("Interpretation · ${s.heading}", Modifier.padding(top = 14.dp))
                    Text(
                        "How critics and writers read it, as the article reports; not confirmed by the filmmakers.",
                        style = MaterialTheme.typography.bodySmall, color = c.primary.copy(alpha = 0.9f), modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                    )
                    StoryText(s, section(s.anchor), openUrl)
                }
                after.sequel?.let { s ->
                    HorizontalDivider(Modifier.padding(top = 14.dp), color = c.outline, thickness = 0.5.dp)
                    Label("What came next", Modifier.padding(top = 14.dp))
                    StoryText(s, section(s.anchor), openUrl)
                }
                val links = after.follows.map { "Comes after" to it } + after.followedBy.map { "Followed by" to it }
                if (links.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(top = 14.dp), color = c.outline, thickness = 0.5.dp)
                    Label("The connections", Modifier.padding(top = 14.dp))
                    links.forEach { (rel, film) -> Connection(rel, film, openUrl, onOpen) }
                }
                collection?.takeIf { it.parts.size > 1 }?.let { col ->
                    val i = col.parts.indexOfFirst { Tmdb.parseTitleId(it.id)?.second == selfTmdbId }
                    if (i >= 0) Text("Part ${i + 1} of ${col.parts.size} in ${col.name}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
                Text("From the film's Wikipedia article (CC BY-SA 4.0) and Wikidata", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
}

/** "Followed by The Long Shore (2019)": opens its title page by TMDB id, else its Wikipedia page, else just reads. */
@Composable
private fun Connection(rel: String, film: FrameFilm, openUrl: (String) -> Unit, onOpen: (Title) -> Unit) {
    val c = MaterialTheme.colorScheme
    val action: (() -> Unit)? = when {
        film.tmdbId != null -> { { onOpen(Title(Tmdb.tmdbTitleId(TitleType.Movie, film.tmdbId), TitleType.Movie, film.name, year = film.year?.toString())) } }
        film.wiki != null -> { { openUrl(film.wiki) } }
        else -> null
    }
    Row(
        Modifier.fillMaxWidth().then(if (action != null) Modifier.clickable(role = Role.Button, onClick = action) else Modifier).padding(vertical = 8.dp).testTag("frameConnection"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(rel.uppercase(), style = JournalKicker.copy(fontSize = 9.sp, letterSpacing = 1.sp), color = c.onSurfaceVariant, modifier = Modifier.width(96.dp))
        Text(film.name + (film.year?.let { " ($it)" } ?: ""), style = Serif.copy(fontSize = 19.sp), color = c.onBackground, modifier = Modifier.weight(1f))
        if (action != null) Text(if (film.tmdbId != null) "→" else "↗", color = c.primary)
    }
}
