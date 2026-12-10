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
            items(ui.moments.take(MAX), key = { it.id }) { m -> SceneCard(m, ui.picture(m.id), { ui.onPlay(m) }, { ui.onDelete(m) }) }
        }
    }
}

@Composable
private fun SceneCard(m: Moment, picture: File?, onPlay: () -> Unit, onDelete: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val tv = LocalTv.current
    val haptics = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    var showScene by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier.width(if (tv) 300.dp else 240.dp).testTag("scene")
                .pressable(onPlay) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small)) {
                Artwork(picture?.takeIf { it.exists() }?.toURI()?.toString() ?: m.backdrop, m.displayName, Modifier.fillMaxSize())
                Box(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                        .padding(start = 10.dp, end = 10.dp, top = 20.dp, bottom = 7.dp),
                ) {
                    Text(m.displayName, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                sceneTitle(m), style = MaterialTheme.typography.titleSmall, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(sceneDetail(m), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1)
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
