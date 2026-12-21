package com.dipash.app.feature.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** The TV settings' sections, in the phone's order, with what each holds. */
internal val TvSettingsSections = listOf(
    "Appearance" to "Cinema Journal, theme, accent colour and spoilers",
    "Streaming" to "Debrid services, one-tap order and add-ons",
    "Downloads" to "Wi-Fi only and space used",
    "Language" to "Audio and subtitle languages",
    "Subtitles" to "Size, font, colour, edge and spacing",
    "Sound" to "Dialogue, night mode and surround",
    "Player" to "Seek step, buttons, gestures, headphones, screens",
    "Metadata" to "TMDB, MDBList and artwork",
    "Network" to "DNS",
    "Sync & backup" to "Your devices, Trakt, back up and restore",
    "Privacy" to "What Dipash stores and clears",
    "Diagnostics" to "Check the artwork servers",
    "This device" to "What this device can play",
)

/**
 * The TV settings' left pane (stage 3): moving over a section shows it on the right, Right goes into it, and Left
 * from there comes back to the same section.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvSettingsPane(selected: String, hasDevice: Boolean, onSelect: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    val names = TvSettingsSections.map { it.first }.filter { hasDevice || it != "This device" }
    // Keyed by the list: "This device" joins it once the device is known (2.13.1 crashed opening Settings).
    val focus = remember(names) { names.associateWith { FocusRequester() } }
    Column(
        Modifier.width(236.dp).fillMaxHeight().background(c.onBackground.copy(alpha = 0.04f))
            .focusProperties { enter = { focus[selected] ?: FocusRequester.Default } }.focusGroup()
            .verticalScroll(rememberScrollState()).padding(start = 28.dp, end = 18.dp, top = 32.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Cinema Journal on TV: a kicker over the serif name, sections in small capitals. Off: the classic pane.
        if (com.dipash.app.core.design.LocalTvJournal.current) JPaneHeading("Preferences", "Settings", Modifier.padding(start = 14.dp, bottom = 14.dp))
        else Text("Settings", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground,
            modifier = Modifier.padding(start = 14.dp, bottom = 14.dp))
        names.forEach { n ->
            TvPaneItem(n, null, n == selected, Modifier.focusRequester(focus[n] ?: return@forEach).testTag("tvSettings:$n"), onFocus = { if (n != selected) onSelect(n) }) { onSelect(n) }
        }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { focus[selected]?.requestFocus() } }
}

@Composable
internal fun TvSettingsHeading(section: String) {
    val c = MaterialTheme.colorScheme
    if (com.dipash.app.core.design.LocalTvJournal.current) {
        Column(Modifier.padding(start = 32.dp, end = 32.dp, bottom = 16.dp).testTag("tvJournalSettingsHeading")) {
            Text("SETTINGS", style = Kicker, color = c.primary)
            Text(section, style = MaterialTheme.typography.headlineSmall, color = c.onBackground, modifier = Modifier.padding(top = 4.dp))
            TvSettingsSections.firstOrNull { it.first == section }?.let {
                Text(it.second, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
            }
        }
        return
    }
    Column(Modifier.padding(start = 32.dp, bottom = 16.dp)) {
        Text(section, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground)
        TvSettingsSections.firstOrNull { it.first == section }?.let {
            Text(it.second, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.6f))
        }
    }
}

/** One section's settings, open, in a plain card (no fold: the left pane already chose it). */
@Composable
internal fun TvSettingsCard(content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.padding(start = 32.dp).fillMaxWidth().clip(MaterialTheme.shapes.large).background(c.surface)
            .border(1.dp, c.outline.copy(alpha = 0.5f), MaterialTheme.shapes.large).padding(vertical = 6.dp).testTag("tvSettingsCard"),
    ) { content() }
}
