package com.dipash.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dipash.app.core.data.moments.Moment
import com.dipash.app.core.data.moments.SceneText
import com.dipash.app.core.design.Dipash
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.design.components.TextButton
import com.dipash.app.core.design.components.focusRow
import com.dipash.app.core.design.components.pressable
import java.io.File

/** Batch G: what the Home row needs from saved moments (they stay on this device). */
data class ScenesUi(
    val moments: List<Moment> = emptyList(),
    val picture: (String) -> File? = { null },
    val onPlay: (Moment) -> Unit = {},
    val onDelete: (Moment) -> Unit = {},
    val onSeeAll: () -> Unit = {},
    /** The poster beside the scene (the catalogue's, by IMDb id). */
    val poster: (Moment) -> String? = { it.poster },
)

/** The card's title: the saved line in quotes, else the note, else the time. */
fun sceneTitle(m: Moment): String = when {
    m.line.isNotBlank() -> "“${m.line}”"
    m.note.isNotBlank() -> m.note
    else -> SceneText.time(m.positionMs)
}

/** "1:42:10 · S1 E2" (the episode part only for episodes). */
fun sceneDetail(m: Moment): String = SceneText.time(m.positionMs) + (m.episode?.let { (s, e) -> " · S$s E$e" } ?: "")

/** "Your scenes" on Home: newest moments first, up to 20, after Continue Watching. Nothing when there are none. */
@Composable
fun YourScenesRow(ui: ScenesUi, modifier: Modifier = Modifier) {
    if (ui.moments.isEmpty()) return
    val s = Dipash.spacing
    val c = MaterialTheme.colorScheme
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = s.screen, end = s.screen - 8.dp, bottom = s.md - 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Your scenes", style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.weight(1f))
            TextButton(onClick = ui.onSeeAll) { Text("See all") }
        }
        LazyRow(Modifier.focusRow(), contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.md)) {
            items(ui.moments.take(MAX), key = { it.id }) { m -> SceneCard(m, ui.picture(m.id), ui.poster(m), { ui.onPlay(m) }, { ui.onDelete(m) }) }
        }
    }
}

@Composable
private fun SceneCard(m: Moment, picture: File?, poster: String?, onPlay: () -> Unit, onDelete: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val tv = LocalTv.current
    val haptics = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    var showScene by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier.width(if (tv) 320.dp else 280.dp).testTag("scene")
                .pressable(onPlay) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
        ) {
            SplitCover(m, picture, Modifier.fillMaxWidth().height(if (tv) 170.dp else 150.dp), poster = poster)
            Text(
                sceneTitle(m), style = MaterialTheme.typography.titleSmall, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                m.displayName + (m.episode?.let { (s, e) -> " · S$s E$e" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Play from here") }, onClick = { menu = false; onPlay() })
            if (m.scene.isNotEmpty()) DropdownMenuItem({ Text("Show the scene") }, onClick = { menu = false; showScene = true })
            DropdownMenuItem({ Text("Delete", color = c.error) }, onClick = { menu = false; deleting = true })
        }
    }
    if (showScene) AlertDialog(
        onDismissRequest = { showScene = false },
        containerColor = c.surface,
        title = { Text(m.displayName + (m.episode?.let { (s, e) -> " · S$s E$e" } ?: "")) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(m.scene) { l ->
                    Row {
                        Text(SceneText.time(l.ms), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, modifier = Modifier.width(64.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(l.text, style = MaterialTheme.typography.bodyMedium, color = if (l.text == m.line) c.primary else c.onSurface)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showScene = false; onPlay() }) { Text("Play from here") } },
        dismissButton = { TextButton(onClick = { showScene = false }) { Text("Close") } },
    )
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        containerColor = c.surface,
        title = { Text("Delete this moment?") },
        text = { Text("${m.displayName} at ${SceneText.time(m.positionMs)}") },
        confirmButton = { TextButton(onClick = { deleting = false; onDelete() }) { Text("Delete", color = c.error) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
}

private const val MAX = 20

/**
 * The split cover: the title's poster on one side, the scene itself (the saved frame, else the backdrop) on the other,
 * a thin seam between them, rounded outside corners, a soft shadow and the time as a small accent tag on the scene.
 * Without a poster (files that aren't from a catalogue) the scene fills the card.
 */
@Composable
fun SplitCover(m: Moment, picture: File?, modifier: Modifier = Modifier, poster: String? = m.poster, backdrop: String? = m.backdrop) {
    val c = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val scene = picture?.takeIf { it.exists() }?.toURI()?.toString() ?: backdrop
    Row(modifier.shadow(6.dp, shape, clip = false).clip(shape).background(c.background).testTag("sceneCover")) {
        poster?.let { p ->
            Box(Modifier.fillMaxHeight().aspectRatio(2f / 3f).background(c.surface)) { Artwork(p, m.displayName, Modifier.fillMaxSize()) }
            Box(Modifier.fillMaxHeight().width(2.dp).background(c.background))
        }
        Box(Modifier.weight(1f).fillMaxHeight().background(c.surface)) {
            Artwork(scene, m.displayName, Modifier.fillMaxSize(), showFallbackText = poster == null)
            Text(
                SceneText.time(m.positionMs), style = MaterialTheme.typography.labelSmall, color = c.onPrimary,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(2.dp)).background(c.primary)
                    .padding(horizontal = 6.dp, vertical = 2.dp).testTag("sceneTime"),
            )
        }
    }
}
