package com.dipash.app.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dipash.app.core.data.metadata.FilmFacts
import com.dipash.app.core.data.metadata.Together
import com.dipash.app.core.data.metadata.WikidataQueries
import com.dipash.app.core.design.Dipash
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.OutlinedButton
import com.dipash.app.core.design.components.SectionHeader
import com.dipash.app.core.design.components.TextButton
import com.dipash.app.core.design.components.focusRow
import com.dipash.app.core.design.components.pressable
import com.dipash.app.core.design.components.focusRing
import com.dipash.app.core.model.Title

/** Batch E · Connections section state. */
data class ConnectionsUi(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val together: List<Together> = emptyList(),
    val history: List<String> = emptyList(),
    val error: String? = null,
)

/** Batch E · Behind the film state. */
data class BehindUi(val loading: Boolean = false, val facts: FilmFacts? = null, val error: String? = null)

/** Batch E · "How are these two connected?" state. */
data class LinkUi(
    val query: String = "",
    val searching: Boolean = false,
    val searched: Boolean = false,
    val results: List<Title> = emptyList(),
    val picked: Title? = null,
    val working: Boolean = false,
    /** Each line with an optional second line (roles). */
    val lines: List<Pair<String, String?>> = emptyList(),
    val error: String? = null,
)

/** "Why you might like it" under the facts (Déjà vu). */
@Composable
internal fun WhyLine(line: String) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 14.dp).testTag("whyLine")) {
        Text("Why you might like it", style = MaterialTheme.typography.labelMedium, color = c.onBackground.copy(alpha = 0.55f))
        Text(line, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.9f))
    }
}

/**
 * Connections load by themselves once the section comes near the screen (owner: no tap needed); the page's list builds
 * it only then, so titles opened and left at the top cost nothing. A failed try offers Try again.
 */
@Composable
internal fun ConnectionsSection(ui: ConnectionsUi, onShow: () -> Unit, onOpen: (Title) -> Unit) {
    val s = Dipash.spacing
    val c = MaterialTheme.colorScheme
    androidx.compose.runtime.LaunchedEffect(Unit) { if (!ui.loaded && !ui.loading && ui.error == null) onShow() }
    Column(Modifier.padding(top = s.section).testTag("connections")) {
        SectionHeader("Connections")
        when {
            ui.loading -> Row(Modifier.padding(horizontal = s.screen), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Looking at who worked together…", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
            !ui.loaded -> {
                OutlinedButton(onClick = onShow, modifier = Modifier.padding(horizontal = s.screen).testTag("showConnections")) { Text(if (ui.error != null) "Try again" else "Show connections") }
                ui.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(horizontal = s.screen, vertical = 6.dp)) }
            }
            else -> {
                if (ui.together.isNotEmpty()) {
                    Text("Also together in…", style = MaterialTheme.typography.titleSmall, color = c.onBackground, modifier = Modifier.padding(horizontal = s.screen))
                    Spacer(Modifier.height(10.dp))
                    LazyRow(Modifier.focusRow().testTag("togetherRow"), contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(ui.together) { t -> TogetherCard(t) { onOpen(t.entry.toTitle()) } }
                    }
                }
                if (ui.history.isNotEmpty()) {
                    Text(
                        "From your history", style = MaterialTheme.typography.titleSmall, color = c.onBackground,
                        modifier = Modifier.padding(start = s.screen, end = s.screen, top = if (ui.together.isNotEmpty()) 16.dp else 0.dp),
                    )
                    ui.history.forEach { line ->
                        Text(line, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.9f), modifier = Modifier.padding(horizontal = s.screen, vertical = 3.dp))
                    }
                }
                if (ui.together.isEmpty() && ui.history.isEmpty()) {
                    Text("No other titles found where two of these people worked together.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = s.screen))
                }
            }
        }
    }
}

@Composable
private fun TogetherCard(t: Together, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.width(132.dp).pressable(onClick)) {
        Artwork(t.entry.poster, t.entry.name, Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small))
        Text(t.entry.name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        t.entry.year?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant) }
        Text(t.line, style = MaterialTheme.typography.labelSmall, color = c.primary, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/** Behind the film: a collapsed row that asks Wikidata only when opened. */
@Composable
internal fun BehindTheFilm(ui: BehindUi, onLoad: () -> Unit) {
    val s = Dipash.spacing
    val c = MaterialTheme.colorScheme
    var open by rememberSaveable { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    Column(Modifier.padding(top = s.section).testTag("behindTheFilm")) {
        Row(
            Modifier.fillMaxWidth().focusRing(MaterialTheme.shapes.small, grow = 1f).clickable { open = !open; if (open) onLoad() }.padding(horizontal = s.screen, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Behind the film", style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.weight(1f))
            Text(if (open) "Hide" else "Show", style = MaterialTheme.typography.labelLarge, color = c.primary)
        }
        if (!open) return@Column
        val f = ui.facts
        when {
            ui.loading -> Row(Modifier.padding(horizontal = s.screen), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Asking Wikidata…", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
            ui.error != null -> Column(Modifier.padding(horizontal = s.screen)) {
                Text(ui.error, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                TextButton(onClick = onLoad) { Text("Try again") }
            }
            f != null -> Column(Modifier.padding(horizontal = s.screen)) {
                if (f.isEmpty) Text(WikidataQueries.NOTHING, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                f.lines.forEach { (label, value) ->
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = c.onBackground.copy(alpha = 0.55f))); append("$label: "); pop()
                            append(value)
                        },
                        style = MaterialTheme.typography.bodyMedium, color = c.onBackground, modifier = Modifier.padding(vertical = 3.dp),
                    )
                }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("From Wikidata", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                    f.wikipedia?.let { link ->
                        Spacer(Modifier.width(12.dp))
                        TextButton(onClick = { runCatching { uri.openUri(link) } }, modifier = Modifier.testTag("readOnWikipedia")) { Text("Read on Wikipedia") }
                    }
                }
            }
        }
    }
}

/** "How are these two connected?": pick a second title with TMDB search, then the answer. */
@Composable
internal fun LinkDialog(
    title: String,
    ui: LinkUi,
    onSearch: (String) -> Unit,
    onPick: (Title) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf(ui.query) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("How are these two connected?") },
        text = {
            Column(Modifier.heightIn(max = 460.dp)) {
                val picked = ui.picked
                if (picked == null) {
                    Text("Pick a second title to compare with $title.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true, label = { Text("Search films and series") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                        modifier = Modifier.fillMaxWidth().testTag("linkSearch"),
                    )
                    TextButton(onClick = { onSearch(query) }, enabled = query.isNotBlank() && !ui.searching) { Text("Search") }
                    when {
                        ui.searching -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        ui.error != null -> Text(ui.error, style = MaterialTheme.typography.bodySmall, color = c.error)
                        ui.searched && ui.results.isEmpty() -> Text("No titles found.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    LazyColumn {
                        items(ui.results) { t ->
                            Row(
                                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onPick(t) }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Artwork(t.poster, t.name, Modifier.width(36.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.extraSmall))
                                Spacer(Modifier.width(10.dp))
                                Text(listOfNotNull(t.name, t.year).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else {
                    Text("$title and ${picked.name}", style = MaterialTheme.typography.titleSmall, color = c.onBackground)
                    Spacer(Modifier.height(10.dp))
                    when {
                        ui.working -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Comparing the people in both…", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                        }
                        ui.error != null -> Text(ui.error, style = MaterialTheme.typography.bodyMedium, color = c.error)
                        else -> LazyColumn(Modifier.testTag("linkResult")) {
                            items(ui.lines) { (line, roles) ->
                                Column(Modifier.padding(vertical = 4.dp)) {
                                    Text(line, style = MaterialTheme.typography.bodyMedium, color = c.onBackground)
                                    roles?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = if (ui.picked != null && !ui.working) ({ TextButton(onClick = onBack) { Text("Pick another") } }) else null,
        containerColor = c.surface,
    )
}
