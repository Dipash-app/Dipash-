package com.dipash.app.feature.universe

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dipash.app.core.data.metadata.TitleCollection
import com.dipash.app.core.design.components.focusRow
import com.dipash.app.core.model.Title

/** One film of a franchise, in release order. */
data class UniverseItem(val title: Title, val number: Int, val watched: Boolean, val current: Boolean, val released: Boolean)

/**
 * Universe Navigator: a TMDB collection in release order (the only order TMDB publishes; story order isn't
 * available reliably), with what the user has finished and the next film to watch.
 */
data class Universe(val name: String, val items: List<UniverseItem>) {
    val released get() = items.count { it.released }
    val watched get() = items.count { it.watched }
    /** The first released film not finished yet; null once all released ones are watched. */
    val next: UniverseItem? get() = items.firstOrNull { it.released && !it.watched }
    val line: String get() = when {
        watched == 0 -> "Release order · ${items.size} films"
        next == null -> "Release order · all $released watched"
        else -> "Release order · $watched of $released watched"
    }

    companion object {
        /**
         * [imdbOf] maps a part's id to its IMDb id where known; [watchedImdb] are finished IMDb ids; [currentIds]
         * are the ids of the page's own film (its TMDB-style id and IMDb id). Films without a year, or from a later
         * year than [thisYear], count as not out yet.
         */
        fun build(col: TitleCollection, imdbOf: Map<String, String>, watchedImdb: Set<String>, currentIds: Set<String>, thisYear: Int): Universe {
            val items = col.parts.sortedBy { it.year?.take(4)?.toIntOrNull() ?: 9999 }.mapIndexed { i, t ->
                val imdb = imdbOf[t.id] ?: t.id.takeIf { it.startsWith("tt") }
                val year = t.year?.take(4)?.toIntOrNull()
                UniverseItem(
                    title = if (imdb != null) t.copy(id = imdb) else t,
                    number = i + 1,
                    watched = imdb != null && imdb in watchedImdb,
                    current = t.id in currentIds || (imdb != null && imdb in currentIds),
                    released = year != null && year <= thisYear,
                )
            }
            return Universe(col.name, items)
        }
    }
}

@androidx.compose.runtime.Composable
fun UniverseRow(u: Universe, onRabbitHole: (() -> Unit)? = null, onOpen: (Title) -> Unit) {
    val s = com.dipash.app.core.design.Dipash.spacing
    val c = androidx.compose.material3.MaterialTheme.colorScheme
    val next = u.next
    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(top = s.section).testTagUniverse()) {
        com.dipash.app.core.design.components.SectionHeader(u.name, subtitle = u.line)
        if (u.watched > 0 && u.released > 0) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = { u.watched.toFloat() / u.released },
                modifier = androidx.compose.ui.Modifier.padding(start = s.screen, end = s.screen, bottom = s.md).fillMaxWidth().height(3.dp),
                color = c.primary, trackColor = c.surfaceVariant, gapSize = 0.dp, drawStopIndicator = {},
            )
        }
        androidx.compose.foundation.lazy.LazyRow(
            androidx.compose.ui.Modifier.focusRow().testTag("universeRow"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = s.screen),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        ) {
            items(u.items.size) { i -> UniverseCard(u.items[i], isNext = u.items[i] == next) { onOpen(u.items[i].title) } }
        }
        // Cinema Journal: from this franchise, out along every other real connection.
        onRabbitHole?.let {
            com.dipash.app.core.design.components.JournalLink(
                "Down the rabbit hole", "→", androidx.compose.ui.Modifier.padding(start = s.screen, top = 6.dp).testTag("universeRabbitHole"), onClick = it,
            )
        }
    }
}

@androidx.compose.runtime.Composable
private fun UniverseCard(item: UniverseItem, isNext: Boolean, onClick: () -> Unit) {
    val c = androidx.compose.material3.MaterialTheme.colorScheme
    val shape = androidx.compose.material3.MaterialTheme.shapes.small
    androidx.compose.foundation.layout.Column(
        androidx.compose.ui.Modifier.width(112.dp).clip(shape).clickable(onClick = onClick).testTagCard(),
    ) {
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(shape)
                .then(if (isNext || item.current) androidx.compose.ui.Modifier.border(2.dp, c.primary, shape) else androidx.compose.ui.Modifier),
        ) {
            com.dipash.app.core.design.components.Artwork(
                item.title.poster, item.title.name,
                androidx.compose.ui.Modifier.fillMaxSize().alpha(if (item.released) 1f else 0.45f),
            )
            Badge(item.number.toString(), androidx.compose.ui.Alignment.TopStart, androidx.compose.ui.graphics.Color(0xCC101116), androidx.compose.ui.graphics.Color.White)
            if (item.watched) Badge("✓", androidx.compose.ui.Alignment.TopEnd, c.primary, c.onPrimary)
        }
        androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(6.dp))
        androidx.compose.material3.Text(
            item.title.name, style = androidx.compose.material3.MaterialTheme.typography.bodySmall, color = c.onBackground,
            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        val (line, strong) = when {
            item.current && isNext -> "This film · next" to true
            item.current -> "This film" to true
            isNext -> "Next to watch" to true
            !item.released -> (item.title.year?.take(4)?.let { "Coming $it" } ?: "Coming") to false
            item.watched -> "Watched" to false
            else -> (item.title.year?.take(4) ?: "") to false
        }
        if (line.isNotEmpty()) androidx.compose.material3.Text(
            line, style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
            color = if (strong) c.primary else c.onSurfaceVariant, maxLines = 1,
        )
    }
}

@androidx.compose.runtime.Composable
private fun androidx.compose.foundation.layout.BoxScope.Badge(text: String, at: androidx.compose.ui.Alignment, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.layout.Box(
        androidx.compose.ui.Modifier.align(at).padding(6.dp).size(24.dp).clip(androidx.compose.foundation.shape.CircleShape).background(bg),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) { androidx.compose.material3.Text(text, style = androidx.compose.material3.MaterialTheme.typography.labelMedium, color = fg) }
}

private fun androidx.compose.ui.Modifier.testTagUniverse() = this.testTag("universe")
private fun androidx.compose.ui.Modifier.testTagCard() = this.testTag("universeCard")
