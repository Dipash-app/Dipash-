package com.dipash.app.feature.library

import com.dipash.app.core.design.components.tvAction
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dipash.app.core.data.moments.Moment
import com.dipash.app.core.data.moments.MomentsRepository
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.IconButton
import com.dipash.app.core.design.components.TextButton
import com.dipash.app.core.design.components.pressable
import java.io.File

/** One saved moment: the frame (or the title's artwork), where it is, and your note. Tap to play from there. */
@Composable
fun MomentCard(m: Moment, picture: File?, onPlay: () -> Unit, onNote: (String) -> Unit, onDelete: () -> Unit, onCard: (() -> Unit)? = null, cardOpen: Boolean = false) {
    // When this moment's card closes (Back on TV), the remote returns to the button that opened it.
    val cardButton = remember { androidx.compose.ui.focus.FocusRequester() }
    var wasOpen by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(cardOpen) {
        if (cardOpen) wasOpen = true
        else if (wasOpen) { wasOpen = false; androidx.compose.runtime.withFrameNanos { }; runCatching { cardButton.requestFocus() } }
    }
    val c = MaterialTheme.colorScheme
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surface).pressable(onPlay).padding(10.dp).testTag("moment"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(136.dp).aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small)) {
            Artwork(picture?.takeIf { it.exists() }?.toURI()?.toString() ?: m.backdrop, m.displayName, Modifier.fillMaxSize())
            Row(
                Modifier.align(Alignment.BottomStart).padding(5.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 7.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(12.dp), tint = Color.White)
                Text(time(m.positionMs), style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(m.displayName, style = MaterialTheme.typography.titleSmall, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            m.episodeLine?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (m.note.isNotBlank()) Text("“${m.note}”", style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic), color = c.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        // A card of this moment: previewed first, shared only from there (on TV, shown without sharing).
        if (onCard != null) IconButton(onClick = onCard, modifier = Modifier.focusRequester(cardButton).testTag("momentCardButton")) {
            Icon(Icons.Filled.Share, if (com.dipash.app.core.design.components.LocalTv.current) "Show as a card" else "Make a card to share", tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, if (m.note.isBlank()) "Add a note" else "Edit note", tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
        IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, "Delete moment", tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
    }
    if (editing) {
        var text by remember { mutableStateOf(m.note) }
        AlertDialog(
            onDismissRequest = { editing = false },
            containerColor = c.surface,
            title = { Text("Note for this moment") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(MomentsRepository.NOTE_MAX) }, singleLine = false, maxLines = 3,
                    placeholder = { Text("Favourite dialogue, beautiful shot…") }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions().tvAction(androidx.compose.ui.text.input.ImeAction.Done),
                )
            },
            confirmButton = { TextButton(onClick = { editing = false; onNote(text) }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        containerColor = c.surface,
        title = { Text("Delete this moment?") },
        text = { Text("${m.displayName} at ${time(m.positionMs)}") },
        confirmButton = { TextButton(onClick = { deleting = false; onDelete() }) { Text("Delete", color = c.error) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
}

/** The Passport's door at the top of Library. */
@Composable
fun PassportEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surface).pressable(onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Your cinema passport", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
            Text("Countries, languages and decades you've watched", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.primary)
    }
}

/** Your Year in Film from Collection. */
@Composable
fun YearEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surface).pressable(onClick).padding(horizontal = 16.dp, vertical = 14.dp)
            .then(Modifier.testTag("yearEntry")),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Your Year in Film", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
            Text("What you finished, month by month, with the moments you saved", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.primary)
    }
}

internal fun time(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
