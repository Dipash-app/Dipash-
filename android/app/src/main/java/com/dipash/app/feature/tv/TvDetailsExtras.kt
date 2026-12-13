package com.dipash.app.feature.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import com.dipash.app.core.data.metadata.TmdbVideo
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.model.Title
import com.dipash.app.feature.details.ConnectionsUi

/** A trailer or teaser: its 16:9 picture with a play mark and its kind, the name under it. OK opens it. */
@Composable
internal fun TvVideoCard(v: TmdbVideo, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.width(TvDims.wide)) {
        Card(
            onClick = onClick,
            modifier = modifier.fillMaxWidth().aspectRatio(16f / 9f).testTag("tvVideo:${v.key}"),
            shape = CardDefaults.shape(shape),
            scale = CardDefaults.scale(focusedScale = 1.08f),
            border = CardDefaults.border(focusedBorder = Border(BorderStroke(2.5.dp, c.primary), shape = shape)),
            colors = CardDefaults.colors(containerColor = c.surfaceVariant),
        ) {
            Box(Modifier.fillMaxSize()) {
                Artwork(v.thumbnail, v.name, Modifier.fillMaxSize(), showFallbackText = false)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)))))
                Box(Modifier.align(Alignment.Center).size(38.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
                Text(
                    v.type.uppercase(), style = MaterialTheme.typography.labelSmall, color = Color.White,
                    modifier = Modifier.align(Alignment.TopStart).padding(7.dp).clip(CircleShape)
                        .background(if (v.type == "Trailer") c.primary.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.55f)).padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        Text(v.name, style = MaterialTheme.typography.labelLarge, color = c.onBackground.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp, start = 2.dp))
    }
}

/**
 * Connections on the TV title page: they load by themselves when the row is built (as on phones). Titles where two of
 * these people worked together are a poster row with who, then lines from your history, then a button for
 * "How are these two connected?".
 */
@Composable
internal fun TvConnections(
    ui: ConnectionsUi,
    onShow: () -> Unit,
    onOpen: (Title) -> Unit,
    onLink: () -> Unit,
    keyed: (String) -> Modifier,
    onRowFocused: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { if (!ui.loaded && !ui.loading && ui.error == null) onShow() }
    Column(Modifier.padding(top = 18.dp).testTag("tvConnections")) {
        TvRowHeading("Connections")
        when {
            ui.loading -> Text("Looking at who worked together…", style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.65f),
                modifier = Modifier.padding(start = TvDims.edge, top = 4.dp))
            !ui.loaded -> Row(Modifier.padding(start = TvDims.edge, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TvChip(if (ui.error != null) "Try again" else "Show connections", false, keyed("conn:retry").testTag("tvConnRetry"), onClick = onShow)
                ui.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(start = 14.dp)) }
            }
            else -> {
                if (ui.together.isNotEmpty()) {
                    Text("Also together in…", style = MaterialTheme.typography.labelLarge, color = c.onBackground.copy(alpha = 0.7f), modifier = Modifier.padding(start = TvDims.edge, bottom = 6.dp))
                    TvFocusRow(ui.together, key = { it.entry.mediaType + it.entry.tmdbId }, tag = "tvTogether", onRowFocused = onRowFocused) { i, tg, m ->
                        val title = tg.entry.toTitle()
                        Column(Modifier.width(TvDims.poster)) {
                            TvCard(title.toCard("together"), keyed("conn:$i").then(m)) { onOpen(title) }
                            Text(tg.line, style = MaterialTheme.typography.labelSmall, color = c.primary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
                if (ui.history.isNotEmpty()) {
                    Text("From your history", style = MaterialTheme.typography.labelLarge, color = c.onBackground.copy(alpha = 0.7f), modifier = Modifier.padding(start = TvDims.edge, top = 12.dp))
                    ui.history.take(6).forEach { line ->
                        Text(line, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.9f), modifier = Modifier.padding(start = TvDims.edge, end = 200.dp, top = 3.dp))
                    }
                }
                if (ui.together.isEmpty() && ui.history.isEmpty()) {
                    Text("No other titles found where two of these people worked together.", style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.65f),
                        modifier = Modifier.padding(start = TvDims.edge, top = 4.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        TvChip("How are these two connected?", false, keyed("conn:link").padding(start = TvDims.edge).testTag("tvConnLink"), onClick = onLink)
    }
}
