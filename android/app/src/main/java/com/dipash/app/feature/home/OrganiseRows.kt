package com.dipash.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dipash.app.core.data.home.ArrangedRow
import com.dipash.app.core.data.home.HomeLayout
import com.dipash.app.core.data.home.RowInfo
import com.dipash.app.core.data.home.addReady
import com.dipash.app.core.data.home.readyAdded
import com.dipash.app.core.data.home.removeReady

/**
 * Organise Home rows: every row Home can show, in order, each with Move up and down, Rename and Show/Hide, and Reset
 * to default. Buttons only (no dragging), so the TV remote does all of it. Hidden rows aren't fetched at all.
 */
@Composable
fun OrganiseRowsContent(
    layout: HomeLayout,
    available: List<RowInfo>,
    onChange: (HomeLayout) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    /** A TMDB key is set (ready-made rows from TMDB can load). */
    tmdb: Boolean = false,
    /** Added ready-made rows Home isn't showing for now (their titles are all on Home already). */
    readyHiddenNow: Set<String> = emptySet(),
) {
    val c = MaterialTheme.colorScheme
    val tv = com.dipash.app.core.design.components.LocalTv.current
    val rows = layout.arrange(available)
    var renaming by remember { mutableStateOf<ArrangedRow?>(null) }
    val shownAddons = rows.count { it.info.isAddon && !it.hidden }
    LazyColumn(
        modifier.fillMaxSize().then(androidx.compose.ui.Modifier.background(c.background)).testTag("organiseRows"),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
    ) {
        if (onBack != null) item("header") { com.dipash.app.core.design.components.BackHeader("Organise Home rows", onBack) }
        item("intro") {
            Text(
                "Choose the order of Home's rows, rename them, or hide the ones you don't use. Hidden rows aren't loaded, " +
                    "so Home opens faster and uses less data and battery.",
                style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
            if (shownAddons > HomeViewModel.MAX_ADDON_ROWS) {
                Text(
                    "Home loads the first ${HomeViewModel.MAX_ADDON_ROWS} add-on rows you show; ${shownAddons - HomeViewModel.MAX_ADDON_ROWS} lower down won't load until you hide some above them.",
                    style = MaterialTheme.typography.bodySmall, color = c.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("addonLimit"),
                )
            }
        }
        itemsIndexed(rows, key = { _, r -> r.id }) { i, r ->
            Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp).testTag("row:" + r.id),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        r.title, style = MaterialTheme.typography.bodyLarge,
                        color = if (r.hidden) c.onSurfaceVariant.copy(alpha = 0.6f) else c.onSurface,
                    )
                    val line = listOfNotNull(
                        r.info.from?.let { "From $it" },
                        if (r.name != null) "Was “${r.info.defaultName}”" else null,
                        if (r.hidden) "Hidden · not loaded" else null,
                    ).joinToString(" · ")
                    if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                com.dipash.app.core.design.components.IconButton(onClick = { onChange(layout.move(available, r.id, -1)) }, enabled = i > 0) {
                    Icon(Icons.Filled.KeyboardArrowUp, "Move ${r.title} up", tint = c.onSurface.copy(alpha = if (i > 0) 0.9f else 0.25f))
                }
                com.dipash.app.core.design.components.IconButton(onClick = { onChange(layout.move(available, r.id, 1)) }, enabled = i < rows.lastIndex) {
                    Icon(Icons.Filled.KeyboardArrowDown, "Move ${r.title} down", tint = c.onSurface.copy(alpha = if (i < rows.lastIndex) 0.9f else 0.25f))
                }
                // "Because you watched" rows are named after each film; only the group can be moved or hidden.
                if (r.id != HomeLayout.BECAUSE) {
                    com.dipash.app.core.design.components.IconButton(onClick = { renaming = if (renaming?.id == r.id) null else r }) {
                        Icon(Icons.Filled.Edit, "Rename ${r.title}", tint = c.onSurface.copy(alpha = 0.9f))
                    }
                } else Spacer(Modifier.width(48.dp))
                TextButton(onClick = { onChange(layout.hide(available, r.id, !r.hidden)) }, modifier = Modifier.width(76.dp)) {
                    Text(if (r.hidden) "Show" else "Hide", color = if (r.hidden) c.primary else c.onSurfaceVariant)
                }
            }
            if (renaming?.id == r.id) {
                // Inline, under the row: easy to reach with the remote, and no dialog to dismiss.
                var text by remember(r.id) { mutableStateOf(r.title) }
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    OutlinedTextField(
                        text, { text = it.take(HomeLayout.MAX_NAME) }, singleLine = true,
                        label = { Text("Name (empty for “${r.info.defaultName}”)") },
                        modifier = Modifier.fillMaxWidth().testTag("renameField"),
                    )
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { renaming = null }) { Text("Cancel") }
                        TextButton(onClick = { onChange(layout.rename(available, r.id, text)); renaming = null }, modifier = Modifier.testTag("renameSave")) { Text("Save") }
                    }
                }
            }
            }
        }
        item("ready") {
            ReadyRowsSection(
                added = layout.readyAdded().toSet(), tmdb = tmdb, tv = tv, hiddenNow = readyHiddenNow,
                country = com.dipash.app.core.data.home.ReadyRows.countryOf(layout),
                countryFromPhone = com.dipash.app.core.data.home.ReadyRows.validCountry(layout.argOf(com.dipash.app.core.data.home.ReadyRows.REGION)) == null,
                onCountry = { code -> onChange(layout.withArg(com.dipash.app.core.data.home.ReadyRows.REGION, code)) },
                onToggle = { r ->
                    onChange(if (layout.rows.any { it.id == r.id }) layout.removeReady(r.id)
                        else layout.addReady(available, r.id))
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
            )
        }
        item("reset") {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onChange(HomeLayout()) }, enabled = !layout.isDefault, modifier = Modifier.testTag("resetRows")) {
                    Text("Reset to default")
                }
                Text(
                    "Rows from add-ons you install later appear at the end. This order is kept on this device, in backups, and " +
                        "in Send my setup; a phone and a TV set up from each other share it.",
                    style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}
