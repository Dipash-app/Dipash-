package com.dipash.app.feature.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dipash.app.core.data.metadata.BeforeYouWatch
import com.dipash.app.core.data.metadata.FrameArticle
import com.dipash.app.core.data.metadata.Person
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.details.AgeBadge
import com.dipash.app.feature.details.journalSplit

/*
 * The TV title page in the Cinema Journal design (TV Settings → Appearance → Cinema Journal design). The parts the
 * classic TV page doesn't have; TvDetails keeps its focus, buttons, rows and Back handling and swaps these in.
 */

/** The kicker over the title: THE FEATURE PRESENTATION, or THE FEATURE SERIES. */
internal fun tvJournalKicker(t: Title) = if (t.type == TitleType.Series) "THE FEATURE SERIES" else "THE FEATURE PRESENTATION"

/** The main button's words in small capitals: WATCH FILM, RESUME S1 E2, PLAY S1 E3 (the same choice as the classic page). */
internal fun tvJournalPlayLabel(t: Title, up: com.dipash.app.core.data.playback.NextUp.Pick?, starting: Boolean): String = when {
    starting -> "STARTING…"
    t.type == TitleType.Movie || up == null -> if (t.type == TitleType.Movie) "WATCH FILM" else "WATCH NOW"
    up.resume -> "RESUME S${up.episode.season} E${up.episode.number}"
    else -> "PLAY S${up.episode.season} E${up.episode.number}"
}

/** The top of the Journal title page: the kicker, the title in the display face (no logo), genres in small capitals, the facts. */
@Composable
internal fun TvJournalTitleBlock(t: Title, d: TitleDetails, certification: com.dipash.app.core.data.metadata.ContentRating?) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.testTag("tvJournalTitle")) {
        Text(tvJournalKicker(t), style = Kicker, color = c.primary)
        Text(
            t.name, style = MaterialTheme.typography.displaySmall, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp).testTag("tvJournalTitleName"),
        )
        val genres = t.genres.take(3).joinToString(" · ").uppercase()
        if (genres.isNotBlank()) Text(genres, style = Kicker.copy(letterSpacing = 1.4.sp), color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        val facts = listOfNotNull(
            t.year, d.runtime,
            if (t.type == TitleType.Series && d.seasons.isNotEmpty()) d.seasons.count { it > 0 }.let { "$it season" + if (it == 1) "" else "s" } else null,
        )
        if (facts.isNotEmpty() || certification != null) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), style = MaterialTheme.typography.titleSmall, color = c.onBackground.copy(alpha = 0.85f))
            certification?.let { AgeBadge(it, false) }
        }
    }
}

/**
 * Under the buttons: the story set as an article's opening (its first sentence as the pull quote beside a brass rule,
 * the rest under it; "Full story" opens the whole of it in place), DIRECTED BY with names that open their pages, and
 * on the right Before You Watch and the way into Beyond the Frame. Each part shows only with real material.
 */
@Composable
internal fun TvJournalArticle(
    t: Title,
    d: TitleDetails,
    crew: List<Person>,
    beforeYouWatch: BeforeYouWatch?,
    frame: FrameArticle?,
    frameWatched: Boolean,
    onFrame: () -> Unit,
    onPerson: (Int) -> Unit,
    onOpen: (Title) -> Unit,
    keyed: (String) -> Modifier,
) {
    val c = MaterialTheme.colorScheme
    val overview = t.overview?.takeIf { it.isNotBlank() }
    val directors = d.directors.take(3)
    val right = beforeYouWatch != null || frame != null
    Row(Modifier.fillMaxWidth().padding(start = TvDims.edge + 8.dp, end = TvDims.edge, top = 4.dp).testTag("tvJournalArticle"), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1.2f).padding(end = if (right) 40.dp else 220.dp)) {
            if (overview != null) {
                val (quote, rest) = remember(overview) { journalSplit(overview) }
                var open by rememberSaveable(t.id) { mutableStateOf(false) }
                var longer by remember(overview) { mutableStateOf(false) }
                Row(Modifier.height(IntrinsicSize.Min).testTag("tvJournalQuote")) {
                    Box(Modifier.width(2.dp).fillMaxHeight().background(c.primary))
                    Text(quote, style = Serif.copy(fontSize = 24.sp, lineHeight = 32.sp), color = c.onBackground, modifier = Modifier.padding(start = 16.dp))
                }
                if (rest.isNotBlank()) {
                    Text(
                        rest, style = MaterialTheme.typography.bodyLarge, color = c.onBackground.copy(alpha = 0.86f),
                        maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                        onTextLayout = { if (!open) longer = it.hasVisualOverflow },
                        modifier = Modifier.padding(top = 14.dp).testTag("tvJournalRest"),
                    )
                    // Only when there is more than shows: the rest opens here, on the page.
                    if (longer || open) JButton(if (open) "LESS  ↑" else "FULL STORY  ↓", filled = false, keyed("j:story").padding(top = 10.dp).testTag("tvJournalFullStory"), link = true) { open = !open }
                }
            }
            if (directors.isNotEmpty()) {
                Text("DIRECTED BY", style = Kicker, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 22.dp))
                Row(Modifier.padding(top = 2.dp).focusGroup(), verticalAlignment = Alignment.CenterVertically) {
                    directors.forEachIndexed { i, name ->
                        val id = crew.firstOrNull { it.name == name && it.role?.contains("Director") == true }?.id
                        if (i > 0) Text(",", style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.padding(end = 4.dp))
                        // A name opens the person's page when TMDB knows who they are; otherwise it just reads.
                        if (id != null) JBlock(keyed("j:dir:$i").testTag("tvJournalDirector:$i"), { onPerson(id) }) {
                            Text(name, style = MaterialTheme.typography.titleLarge, color = c.onBackground, maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        } else Text(name, style = MaterialTheme.typography.titleLarge, color = c.onBackground, maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
            }
        }
        if (right) Column(Modifier.weight(1f).widthIn(max = 440.dp)) {
            beforeYouWatch?.let { TvBeforeYouWatch(it, onOpen, keyed("j:start")) }
            frame?.let { TvFrameEntry(it, frameWatched, keyed("j:frame"), onFrame) }
        }
    }
}

/** Before You Watch, for the sofa: what's worth knowing before pressing play, without a word of plot (as on phones). */
@Composable
internal fun TvBeforeYouWatch(b: BeforeYouWatch, onOpen: (Title) -> Unit, startModifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp).testTag("tvJournalBeforeYouWatch")) {
        HorizontalDivider(color = c.outline, thickness = 0.5.dp)
        Text("BEFORE YOU WATCH", style = Kicker, color = c.primary, modifier = Modifier.padding(top = 12.dp))
        Text("Spoiler-free. Facts only.", style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
        @Composable
        fun line(label: String, value: String, serif: Boolean = false) {
            Row(Modifier.padding(top = 7.dp).fillMaxWidth()) {
                Text(label.uppercase(), style = Kicker.copy(fontSize = 10.sp, letterSpacing = 1.sp), color = c.onSurfaceVariant, modifier = Modifier.width(128.dp).padding(top = 3.dp))
                Text(
                    value, style = if (serif) Serif.copy(fontSize = 17.sp, lineHeight = 23.sp, fontStyle = FontStyle.Italic) else MaterialTheme.typography.bodyMedium,
                    color = c.onBackground, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        b.runtimeMinutes?.let { m ->
            val len = if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
            line("Running time", len + (b.endsAround?.let { " · over around $it if you start now" } ?: ""))
        }
        b.certification?.let { line("Certificate", it + (b.advice?.let { a -> " · $a" } ?: "")) }
        if (b.mood.isNotEmpty()) line("Mood", b.mood.joinToString("  ·  "), serif = true)
        b.ratings?.let { line("Ratings", it) }
        b.collection?.let { line("Series", it) }
        b.startWith?.let { first ->
            JButton("IT BEGINS WITH ${first.name.uppercase()}  →", filled = false, startModifier.padding(start = 120.dp, top = 2.dp).testTag("tvJournalStartWith"), link = true) { onOpen(first) }
        }
        b.basedOn?.let { line("Based on", it) }
        b.subject?.let { line("About", it.replaceFirstChar { ch -> ch.uppercase() }) }
        b.language?.let { line("Original language", it) }
        b.style?.let { line("Director", it) }
    }
}

/** The way into Beyond the Frame: shown only with enough real material (the caller passes null otherwise). */
@Composable
internal fun TvFrameEntry(frame: FrameArticle, watched: Boolean, modifier: Modifier, onOpen: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = c.outline, thickness = 0.5.dp)
        JBlock(modifier.padding(top = 6.dp).fillMaxWidth().testTag("tvJournalFrameEntry"), onOpen) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                Text("BEYOND THE FRAME", style = Kicker, color = c.primary)
                Text("Every film has another story.", style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.padding(top = 2.dp))
                val n = frame.stories.size
                val after = watched && (frame.ending != null || frame.interpretations.isNotEmpty())
                Text(
                    (if (after) "Now you've seen it: After the Credits" else "$n ${if (n == 1) "story" else "stories"}, facts and more") + "  →",
                    style = MaterialTheme.typography.labelLarge, color = c.primary, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** The episodes' heading in the Journal: a rule, THE EPISODES in small capitals, the season in the display face. */
@Composable
internal fun TvJournalEpisodesHeading(season: Int) {
    Heading("The episodes", if (season == 0) "Specials" else "Season $season")
}
