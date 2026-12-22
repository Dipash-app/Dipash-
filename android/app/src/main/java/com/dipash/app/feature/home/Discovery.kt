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
import com.dipash.app.feature.memories.YearArt
import com.dipash.app.feature.memories.defaultArt

/** Where a ready-made row's titles come from. Named on the row, so it's never a mystery. */
enum class ReadySource(val label: String, val needsKey: Boolean) { Cinemeta("Cinemeta", false), Tmdb("TMDB", true) }

/** A ready-made Home row: off until the user adds it in Organise Home rows. */
data class ReadyRow(val id: String, val name: String, val line: String, val source: ReadySource)

/**
 * The ready-made rows (DRAFT list for the owner to react to). Ten need nothing; six use the user's own TMDB key.
 * Each is a single listing call to a source the app already uses; nothing is scraped.
 */
object ReadyRows {
    const val PREFIX = "ready:"
    val all: List<ReadyRow> = listOf(
        ReadyRow("${PREFIX}comedy", "Comedy classics", "The highest-rated comedies on IMDb.", ReadySource.Cinemeta),
        ReadyRow("${PREFIX}thriller", "Popular thrillers", "Thrillers high on Cinemeta's popular list.", ReadySource.Cinemeta),
        ReadyRow("${PREFIX}animation", "Animated favourites", "The best-rated animated films.", ReadySource.Cinemeta),
        ReadyRow("${PREFIX}scifi", "Science fiction landmarks", "The best-rated science fiction films.", ReadySource.Cinemeta),
        ReadyRow("${PREFIX}docs", "Documentaries", "Highly rated documentaries.", ReadySource.Cinemeta),
        ReadyRow("${PREFIX}horror", "Popular horror", "Horror high on Cinemeta's popular list.", ReadySource.Cinemeta),
        ReadyRow("${PREFIX}family", "Family night", "Popular family films.", ReadySource.Cinemeta),
        ReadyRow("${PREFIX}crime-series", "Crime series", "Popular crime series.", ReadySource.Cinemeta),
        ReadyRow("${PREFIX}top-series", "Series to start", "The highest-rated series on IMDb.", ReadySource.Cinemeta),
        ReadyRow("${PREFIX}short", "Under 90 minutes", "Well-rated films that finish within 90 minutes.", ReadySource.Tmdb),
        ReadyRow("${PREFIX}gems", "Well loved, little seen", "Rated 7.3 or more by a few hundred to a few thousand people.", ReadySource.Tmdb),
        ReadyRow("${PREFIX}1990s", "The 1990s", "The best-rated films of the nineties.", ReadySource.Tmdb),
        ReadyRow("${PREFIX}1980s", "The 1980s", "The best-rated films of the eighties.", ReadySource.Tmdb),
        ReadyRow("${PREFIX}true", "Based on a true story", "Well-known films drawn from real events.", ReadySource.Tmdb),
        ReadyRow("${PREFIX}limited", "Limited series", "Series made to end in one season.", ReadySource.Tmdb),
    )

    /**
     * The same title doesn't fill several rows: each ready-made row drops what an earlier shown row already has.
     * A row left with fewer than [MIN] titles isn't shown.
     */
    fun dedupe(rows: List<Pair<String, List<Title>>>, alreadyShown: Set<String> = emptySet()): List<Pair<String, List<Title>>> {
        val seen = HashSet(alreadyShown)
        return rows.mapNotNull { (id, titles) ->
            val fresh = titles.filter { it.id !in seen }
            if (fresh.size < MIN) null else { seen += fresh.map { it.id }; id to fresh }
        }
    }
    const val MIN = 6
}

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
                JournalButton(if (on) "Remove" else "Add", filled = !on,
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
