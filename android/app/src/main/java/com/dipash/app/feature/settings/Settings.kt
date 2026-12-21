package com.dipash.app.feature.settings

import com.dipash.app.core.design.components.sliderKeys
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.dipash.app.core.design.components.TextButton
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.data.settings.SettingsRepository
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.data.settings.SubtitleColor
import com.dipash.app.core.data.settings.SubtitleEdge
import com.dipash.app.core.data.settings.SubtitleSize
import com.dipash.app.core.data.settings.SubtitleStyle
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.Dipash
import com.dipash.app.core.design.components.ScreenTitle
import com.dipash.app.core.design.components.Segmented
import com.dipash.app.core.design.components.SettingsCard
import com.dipash.app.core.design.isDark
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.network.Http
import okhttp3.OkHttpClient
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settings: SettingsRepository,
    private val library: LibraryRepository,
    private val playback: PlaybackRepository,
    private val http: OkHttpClient,
    private val backup: com.dipash.app.core.data.sync.Backup? = null,
    private val dns: com.dipash.app.core.network.SwitchableDns? = null,
) : ViewModel() {
    /** The last backup or restore result, shown once. */
    val backupMessage = MutableStateFlow<String?>(null)

    fun backupTo(resolver: android.content.ContentResolver, uri: android.net.Uri, includeAddresses: Boolean) {
        val b = backup ?: return
        viewModelScope.launch {
            backupMessage.value = try {
                val text = b.export(includeAddresses)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    resolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: error("Couldn't open the file")
                }
                "Backup saved. Keep it somewhere safe" + if (includeAddresses) ": it includes add-on and playlist addresses, which can contain your keys." else "."
            } catch (e: Exception) { "Couldn't save the backup: ${e.message ?: "unknown error"}" }
        }
    }

    fun restoreFrom(resolver: android.content.ContentResolver, uri: android.net.Uri) {
        val b = backup ?: return
        backupMessage.value = "Restoring…"
        viewModelScope.launch {
            backupMessage.value = try {
                val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    resolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("Couldn't open the file")
                }
                b.restore(text).summary()
            } catch (e: Exception) { e.message ?: "Couldn't restore that file" }
        }
    }

    fun dismissBackupMessage() { backupMessage.value = null }
    val state: StateFlow<AppSettings> = settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val diagnostic = MutableStateFlow<String?>(null)
    fun clearHistory() { viewModelScope.launch { playback.clear() } }
    fun dismissDiagnostic() { diagnostic.value = null }

    /** Fetches sample artwork from each image host and reports what came back, hop by hop. */
    fun testImages() {
        diagnostic.value = "Testing…"
        viewModelScope.launch {
            val samples = listOf(
                "Poster" to "https://images.metahub.space/poster/medium/tt0111161/img",
                "Backdrop" to "https://images.metahub.space/background/medium/tt0111161/img",
                "Episode still" to "https://episodes.metahub.space/tt0903747/1/1/w780.jpg",
            )
            val report = StringBuilder()
            dns?.let { report.append("DNS: ").append(it.choice.label).append(" · in use now: ").append(it.status.value.inUseLabel).append('\n') }
            for ((label, url) in samples) {
                report.append(label).append('\n').append(Http.probe(http, url))
                val host = runCatching { java.net.URI(url).host }.getOrNull()
                dns?.answeredBy?.get(host)?.let { report.append("Address from ").append(it).append('\n') }
                report.append('\n')
            }
            diagnostic.value = report.toString().trim()
        }
    }
    fun setTheme(m: ThemeMode) { viewModelScope.launch { settings.setThemeMode(m) } }
    fun setDns(choice: com.dipash.app.core.network.DnsChoice) { dns?.select(choice) }
    fun setAccent(a: Accent) { viewModelScope.launch { settings.setAccent(a) } }
    fun setAutoSubtitles(on: Boolean) { viewModelScope.launch { settings.setAutoSubtitles(on) } }
    fun setSafeStory(on: Boolean) { viewModelScope.launch { settings.setSafeStory(on) } }
    fun setFrameMeter(on: Boolean) { viewModelScope.launch { settings.setFrameMeter(on) } }
    fun setJournal(on: Boolean) { viewModelScope.launch { settings.setJournal(on) } }
    fun setJournalPalette(p: com.dipash.app.core.data.settings.JournalPalette) { viewModelScope.launch { settings.setJournalPalette(p) } }
    fun setAudioLanguages(codes: List<String>) { viewModelScope.launch { settings.setAudioLanguages(codes) } }
    fun setPreferredDebrid(id: String) { viewModelScope.launch { settings.setPreferredDebrid(id) } }
    fun setOneTapOrder(codes: List<String>) { viewModelScope.launch { settings.setOneTapOrder(codes) } }
    fun setOneTapRemux(on: Boolean) { viewModelScope.launch { settings.setOneTapRemux(on) } }
    fun setOneTap4K(on: Boolean) { viewModelScope.launch { settings.setOneTap4K(on) } }
    fun setOneTapWebOnRd(on: Boolean) { viewModelScope.launch { settings.setOneTapWebOnRd(on) } }
    fun setSubtitles(st: SubtitleStyle) { viewModelScope.launch { settings.setSubtitleStyle(st) } }
    fun clearLibrary() { viewModelScope.launch { library.clear() } }
    fun setPlayer(pp: com.dipash.app.core.data.settings.PlayerPrefs) { viewModelScope.launch { settings.setPlayer(pp) } }
    fun setAudio(a: com.dipash.app.core.data.settings.AudioPrefs) { viewModelScope.launch { settings.setAudio(a) } }
}

@Composable
fun SettingsContent(
    state: AppSettings,
    metadataProvider: String,
    version: String,
    contentPadding: PaddingValues,
    onTheme: (ThemeMode) -> Unit,
    onAccent: (Accent) -> Unit,
    onClearLibrary: () -> Unit,
    onClearHistory: () -> Unit = {},
    diagnostic: String? = null,
    onTestImages: () -> Unit = {},
    onDismissDiagnostic: () -> Unit = {},
    debridStatus: String = "Not connected",
    torBoxStatus: String = "Not connected",
    onTorBox: () -> Unit = {},
    allDebridStatus: String = "Not connected",
    onAllDebrid: () -> Unit = {},
    premiumizeStatus: String = "Not connected",
    onPremiumize: () -> Unit = {},
    /** Connected services (id to name); a choice appears when there are two or more. */
    connectedDebrid: List<Pair<String, String>> = emptyList(),
    onPreferredDebrid: (String) -> Unit = {},
    /** One-tap order: step codes ("TB:1080p"), empty for the default order; and its rules. */
    onOneTapOrder: (List<String>) -> Unit = {},
    onOneTapRemux: (Boolean) -> Unit = {},
    onOneTap4K: (Boolean) -> Unit = {},
    onOneTapWebOnRd: (Boolean) -> Unit = {},
    addonCount: Int = 0,
    onDebrid: () -> Unit = {},
    onAddons: () -> Unit = {},
    onSubtitles: (SubtitleStyle) -> Unit = {},
    tmdbConnected: Boolean = false,
    onTmdb: () -> Unit = {},
    mdbListConnected: Boolean = false,
    onMdbList: () -> Unit = {},
    onAudioLanguages: (List<String>) -> Unit = {},
    onAutoSubtitles: (Boolean) -> Unit = {},
    traktUser: String? = null,
    onTrakt: () -> Unit = {},
    onBackup: (android.net.Uri, Boolean) -> Unit = { _, _ -> },
    onRestore: (android.net.Uri) -> Unit = {},
    backupMessage: String? = null,
    onDismissBackupMessage: () -> Unit = {},
    openSubtitlesConnected: Boolean = false,
    onOpenSubtitles: () -> Unit = {},
    onPlayer: (com.dipash.app.core.data.settings.PlayerPrefs) -> Unit = {},
    onAudio: (com.dipash.app.core.data.settings.AudioPrefs) -> Unit = {},
    /** What this device can play, as Android reports it; null while it is being read. */
    device: com.dipash.app.core.connect.DeviceProfile? = null,
    /** One line about Dipash Connect (devices and sync); opens its screen. */
    connectSummary: String = "Phone as remote, handoff and sync between your devices",
    onConnect: () -> Unit = {},
    onReceiveSetup: () -> Unit = {},
    onSendSetup: () -> Unit = {},
    /** Who answers address lookups (Settings → Network). */
    dns: com.dipash.app.core.network.DnsChoice = com.dipash.app.core.network.DnsChoice.DEFAULT,
    onDns: (com.dipash.app.core.network.DnsChoice) -> Unit = {},
    /** Which service answers right now (after the reachability check); null hides the line. */
    dnsStatus: com.dipash.app.core.network.DnsStatus? = null,
    onSafeStory: (Boolean) -> Unit = {},
    onFrameMeter: (Boolean) -> Unit = {},
    onJournal: (Boolean) -> Unit = {},
    onJournalPalette: (com.dipash.app.core.data.settings.JournalPalette) -> Unit = {},
    /** What the Invisible Assistant has learned, as plain lines; and forgetting it. */
    learned: List<String> = emptyList(),
    onForgetLearned: () -> Unit = {},
    /** Sections to show open (screenshots and tests); null uses what the user opened last time. */
    openSections: Set<String>? = null,
    /** TV: two panes, the sections on the left (moving over one shows it) and its settings on the right. */
    tvPane: Boolean = false,
) {
    val s = Dipash.spacing
    // Sections start closed; the ones you open stay open next time (kept on this device).
    val uiPrefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("dipash_ui", android.content.Context.MODE_PRIVATE)
    val open = remember { androidx.compose.runtime.mutableStateListOf<String>().apply { addAll(openSections ?: uiPrefs.getStringSet("settings_open", emptySet()).orEmpty()) } }
    val toggle: (String) -> Unit = { name ->
        if (name in open) open.remove(name) else open.add(name)
        if (openSections == null) uiPrefs.edit().putStringSet("settings_open", open.toSet()).apply()
    }
    var tvSection by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(openSections?.firstOrNull() ?: "Appearance") }
    @Composable fun Section(name: String, summary: String, content: @Composable () -> Unit) {
        if (tvPane) { if (tvSection == name) com.dipash.app.feature.tv.TvSettingsCard(content) }
        else com.dipash.app.core.design.components.CollapsibleCard(name, summary, name in open, { toggle(name) }, startsFocused = name == "Appearance", content = content)
    }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmHistory by remember { mutableStateOf(false) }
    var askBackup by remember { mutableStateOf(false) }
    var includeAddresses by remember { mutableStateOf(false) }
    val backupLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> if (uri != null) onBackup(uri, includeAddresses) }
    val restoreLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onRestore(uri) }
    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    if (tvPane) com.dipash.app.feature.tv.TvSettingsPane(tvSection, device != null) { tvSection = it }
    LazyColumn(
        Modifier.weight(1f).fillMaxHeight().testTag("settingsList"),
        contentPadding = PaddingValues(top = if (tvPane) 32.dp else 0.dp, end = if (tvPane) 24.dp else 0.dp, bottom = contentPadding.calculateBottomPadding() + s.xl),
        verticalArrangement = Arrangement.spacedBy(if (tvPane) 0.dp else 12.dp),
    ) {
        item { if (tvPane) com.dipash.app.feature.tv.TvSettingsHeading(tvSection) else ScreenTitle("Settings") }
        item {
            Section("Appearance", "Theme, accent colour and spoilers") {
                // Cinema Journal on phones and TVs (owner): not offered on tablets. Kept on this device only. The TV
                // gets its own Journal (feature/tv), made for the remote.
                if (tvPane || androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp < 600) {
                    ToggleRow(
                        "Cinema Journal design",
                        if (tvPane) "Try the editorial look on TV: serif headlines, a Journal home and the menu in words, in the colours you pick below."
                        else "Try the new editorial look: serif headlines, a Journal home and four sections, in the colours you pick below.",
                        state.journal, onJournal,
                    )
                    if (state.journal) {
                        Label("Journal colours")
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            com.dipash.app.core.data.settings.JournalPalette.entries.forEach { p ->
                                JournalPaletteTile(p, p == state.journalPalette, state.themeMode, state.accent, Modifier.weight(1f)) { onJournalPalette(p) }
                            }
                        }
                        Text(
                            if (state.journalPalette == com.dipash.app.core.data.settings.JournalPalette.Yours) "The Journal uses the theme and accent below."
                            else "${state.journalPalette.line}. The theme and accent below apply when the Journal palette is “Your theme” or the Journal is off.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    Divider()
                }
                Label("Theme")
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { m -> ThemeTile(m, m == state.themeMode, Modifier.weight(1f)) { onTheme(m) } }
                }
                Divider()
                Label("Accent")
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Accent.entries.forEach { a -> Swatch(a, a == state.accent) { onAccent(a) } }
                }
                Divider()
                ToggleRow("Safe Story Mode", "Hides the names, descriptions and pictures of episodes past where you are", state.safeStory, onSafeStory)
            }
        }
        item {
            Section("Streaming", "Debrid services, one-tap order and add-ons") {
                NavRow("Real-Debrid", debridStatus, onDebrid)
                Divider()
                NavRow("TorBox", torBoxStatus, onTorBox)
                Divider()
                NavRow("AllDebrid", allDebridStatus, onAllDebrid)
                Divider()
                NavRow("Premiumize", premiumizeStatus, onPremiumize)
                if (connectedDebrid.size >= 2) {
                    Divider()
                    Label("Use for torrents")
                    val chosen = connectedDebrid.firstOrNull { it.first == state.preferredDebrid }?.first ?: connectedDebrid.first().first
                    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    ) {
                        connectedDebrid.forEach { (id, name) ->
                            androidx.compose.material3.FilterChip(selected = id == chosen, onClick = { onPreferredDebrid(id) }, label = { Text(name) })
                        }
                    }
                }
                Divider()
                var orderOpen by remember { mutableStateOf(false) }
                val steps = com.dipash.app.feature.streams.StreamPicker.parseOrder(state.oneTapOrder.split(','))
                Row(
                    Modifier.fillMaxWidth().clickable { orderOpen = !orderOpen }.padding(16.dp).testTag("oneTapOrder"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("One-tap order", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            (if (state.oneTapOrder.isEmpty()) "Default" else "Your own") + " · Play picks " + steps.joinToString(", then ") { it.label },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        if (orderOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        if (orderOpen) "Close" else "Open", tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (orderOpen) OneTapOrder(state, steps, onOneTapOrder, onOneTapRemux, onOneTap4K, onOneTapWebOnRd)
                Divider()
                NavRow("Add-ons", if (addonCount == 0) "Stremio & Nuvio compatible · none installed" else "$addonCount installed", onAddons)
            }
        }
        item {
            if (!tvPane) com.dipash.app.feature.downloads.DownloadsSettingsSection("Downloads" in open) { toggle("Downloads") }
            else if (tvSection == "Downloads") com.dipash.app.feature.tv.TvSettingsCard { com.dipash.app.feature.downloads.DownloadsSettingsBody() }
        }
        item {
            Section("Language", "Audio and subtitle languages") {
                val langs = state.audioLanguages
                LanguageRow("Preferred audio", "Streams in this language come first, and the player starts with it", langs.getOrNull(0) ?: "en") { code ->
                    onAudioLanguages(listOf(code) + langs.drop(1).filter { it != code })
                }
                Divider()
                LanguageRow("Dubbed fallback", "Used when there's no audio in the preferred language", langs.getOrNull(1), allowNone = true) { code ->
                    val first = langs.getOrNull(0) ?: "en"
                    onAudioLanguages(listOfNotNull(first, code.takeIf { it.isNotEmpty() && it != first }))
                }
            }
        }
        item {
            val st = state.subtitles
            Section("Subtitles", "Size, font, colour, edge and spacing") {
                Label("Size")
                Segmented(SubtitleSize.entries, st.size, { it.label }, { onSubtitles(st.copy(size = it)) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
                Label("Colour")
                Segmented(SubtitleColor.entries, st.color, { it.label }, { onSubtitles(st.copy(color = it)) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
                Label("Font")
                Segmented(com.dipash.app.core.data.settings.SubtitleFont.entries, st.font, { it.label }, { onSubtitles(st.copy(font = it)) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
                Label("Edge")
                Segmented(SubtitleEdge.entries, st.edge, { it.label }, { onSubtitles(st.copy(edge = it)) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
                if (st.edge == SubtitleEdge.Box) {
                    Label("Box colour")
                    Segmented(com.dipash.app.core.data.settings.SubtitleBox.entries, st.box, { it.label }, { onSubtitles(st.copy(box = it)) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
                    SliderRow("Box darkness", st.boxOpacity.toFloat(), 10f..100f, 17, "${st.boxOpacity}%") { onSubtitles(st.copy(boxOpacity = it.roundToInt())) }
                }
                Label("Weight")
                Segmented(listOf(true, false), st.bold, { if (it) "Bold" else "Regular" }, { onSubtitles(st.copy(bold = it)) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
                Label("Line spacing")
                Segmented(com.dipash.app.core.data.settings.SubtitleSpacing.entries, st.spacing, { it.label }, { onSubtitles(st.copy(spacing = it)) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
                SliderRow("Height", st.position.toFloat(), 0f..SubtitleStyle.MAX_POSITION.toFloat(), SubtitleStyle.MAX_POSITION - 1, if (st.position == 0) "Bottom" else "${st.position}%") {
                    onSubtitles(st.copy(position = it.roundToInt()))
                }
                SubtitlePreview(st)
                Divider()
                Row(
                    Modifier.fillMaxWidth().clickable { onAutoSubtitles(!state.autoSubtitles) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Turn on automatically", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text("When a video has subtitles in your languages (Settings → Language)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.material3.Switch(checked = state.autoSubtitles, onCheckedChange = onAutoSubtitles)
                }
                Divider()
                NavRow("OpenSubtitles", if (openSubtitlesConnected) "Connected · search subtitles from the player" else "Optional: add your own key to search subtitles", onOpenSubtitles)
            }
        }
        item {
            val a = state.audio
            Section("Sound", "Dialogue, night mode and surround") {
                ToggleRow("Dialogue Focus", "Voices lifted over music and effects", a.dialogue) { onAudio(a.copy(dialogue = it)) }
                ToggleRow("Night mode", "Loud scenes softer, whispers clearer", a.night) { onAudio(a.copy(night = it)) }
                Divider()
                Label("Equaliser")
                Segmented(com.dipash.app.core.data.settings.EqPreset.entries, a.eq, { it.label }, { onAudio(a.copy(eq = it)) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
                SliderRow("Bass", a.bass.toFloat(), 0f..100f, 19, if (a.bass == 0) "Off" else "+${(a.bass * 0.08f).roundToInt()} dB") { onAudio(a.copy(bass = it.roundToInt())) }
                SliderRow("Loudness boost", a.boost.toFloat(), 0f..100f, 19, if (a.boost == 0) "Off" else "+${a.boost / 10} dB") { onAudio(a.copy(boost = it.roundToInt())) }
                Divider()
                ToggleRow("Surround to stereo", "5.1 and 7.1 mixed for headphones with dialogue kept clear", a.downmix) { onAudio(a.copy(downmix = it)) }
                ToggleRow("Skip silence", "Jumps over long quiet stretches", a.skipSilence) { onAudio(a.copy(skipSilence = it)) }
                ToggleRow("Remember tracks", "Each series keeps its audio language and subtitle choice", a.rememberTracks) { onAudio(a.copy(rememberTracks = it)) }
            }
        }
        item {
            val pp = state.player
            Section("Player", "Seek step, buttons, gestures, headphones, screens") {
                Label("Seek step")
                Segmented(
                    com.dipash.app.core.data.settings.PlayerPrefs.SEEK_STEPS, pp.seekStepSec, { "$it s" }, { onPlayer(pp.copy(seekStepSec = it)) },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
                Text(
                    "Double-tap and the back and forward buttons jump this far",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
                Label("Player buttons")
                val mode = com.dipash.app.core.player.ControlMode.parse(pp.controls)
                Segmented(
                    com.dipash.app.core.player.ControlMode.entries, mode, { it.label }, { onPlayer(pp.copy(controls = it.name)) },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
                Text(
                    mode.detail,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
                ToggleRow("Immersive Cinema Mode", "No title bar, controls hide sooner, no info notes on screen", pp.immersive) { onPlayer(pp.copy(immersive = it)) }
                ToggleRow("Clock in the player", "The current time at the top. Tap the time by the timeline for when the video ends", pp.showClock) { onPlayer(pp.copy(showClock = it)) }
                ToggleRow("Auto-sync added subtitles", "Lines up subtitles from add-ons, online or files with the dialogue, after about 2 minutes of playing", pp.autoSyncSubtitles) { onPlayer(pp.copy(autoSyncSubtitles = it)) }
                ToggleRow("Picture-in-picture when leaving", "A playing video keeps going in a small window, with back, pause and forward", pp.pipOnLeave) { onPlayer(pp.copy(pipOnLeave = it)) }
                ToggleRow("Resume when headphones reconnect", "Unplugging pauses; the same video carries on if they come back within 10 minutes", pp.resumeOnHeadphones) { onPlayer(pp.copy(resumeOnHeadphones = it)) }
                ToggleRow("Offer a connected screen", "With a USB-C or HDMI screen plugged in, offer to show the video there while the phone keeps the controls", pp.secondScreen) { onPlayer(pp.copy(secondScreen = it)) }
                ToggleRow("Next episode countdown", "At the credits, counts down 10 seconds and then plays the next episode. Off: you choose", pp.autoNext) { onPlayer(pp.copy(autoNext = it)) }
                Divider()
                ToggleRow("Swipe sideways to seek", "A full swipe moves 90 seconds", pp.swipeSeek) { onPlayer(pp.copy(swipeSeek = it)) }
                ToggleRow("Hold for 2× speed", "Plays faster while your finger is down", pp.holdBoost) { onPlayer(pp.copy(holdBoost = it)) }
                ToggleRow("Brightness and volume swipes", "Swipe up or down on the left or right half", pp.brightnessVolume) { onPlayer(pp.copy(brightnessVolume = it)) }
                ToggleRow("Pinch to zoom", "Pinch and drag with two fingers to frame the picture", pp.pinchZoom) { onPlayer(pp.copy(pinchZoom = it)) }
                ToggleRow("Two-finger tap to pause", null, pp.twoFingerPause) { onPlayer(pp.copy(twoFingerPause = it)) }
                ToggleRow("Three-finger tap for subtitles", "Turns subtitles on or off", pp.threeFingerSubtitles) { onPlayer(pp.copy(threeFingerSubtitles = it)) }
                Label("Swipe down in the middle")
                val swipe = com.dipash.app.core.player.SwipeDownAction.parse(pp.swipeDown)
                Segmented(
                    com.dipash.app.core.player.SwipeDownAction.entries, swipe, { it.short },
                    { onPlayer(pp.copy(swipeDown = it.name)) },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
                Text(
                    swipe.label + ": " + swipe.line.replaceFirstChar { it.lowercase() } + if (swipe != com.dipash.app.core.player.SwipeDownAction.Off) ". Brightness and volume keep the left and right thirds" else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
                Divider()
                Label("Who's who on screen")
                val who = com.dipash.app.core.player.WhoCardsMode.parse(pp.whoCards)
                Segmented(
                    com.dipash.app.core.player.WhoCardsMode.entries, who, { it.label }, { onPlayer(pp.copy(whoCards = it.key)) },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
                Text(
                    who.detail + if (who != com.dipash.app.core.player.WhoCardsMode.Off) ". Needs subtitles on and a TMDB key (Metadata) for character names" else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
                Divider()
                Label("Buffer")
                val buffer = com.dipash.app.core.player.BufferSize.parse(pp.buffer)
                Segmented(
                    com.dipash.app.core.player.BufferSize.entries, buffer, { it.label }, { onPlayer(pp.copy(buffer = it.name)) },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
                Text(
                    buffer.line.replaceFirstChar { it.uppercase() } + ". Applies from the next video",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
                Divider()
                ToggleRow(
                    "Invisible Assistant",
                    "Learns your audio language, speed and intro skipping, on this phone only. It always says on screen when it acts",
                    pp.assistant,
                ) { onPlayer(pp.copy(assistant = it)) }
                if (pp.assistant) {
                    Text(
                        if (learned.isEmpty()) "Nothing learned yet. It starts after the same audio language or speed in three titles in a row, or skipping a show's intro twice in a row."
                        else "What it does now:\n" + learned.joinToString("\n") { "• $it" },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("learned"),
                    )
                    if (learned.isNotEmpty()) TextButton(onClick = onForgetLearned, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Forget what it learned") }
                }
                Divider()
                ToggleRow("Remember speed", "Each series or film keeps its speed; off starts every episode at 1×", pp.rememberSpeed) { onPlayer(pp.copy(rememberSpeed = it)) }
                ToggleRow("Software decoder", "Slower and uses more battery; for files the phone's hardware decoder shows wrongly", pp.softwareDecoder) { onPlayer(pp.copy(softwareDecoder = it)) }
            }
        }
        item {
            Section("Metadata", "TMDB, MDBList and artwork") {
                NavRow("TMDB", if (tmdbConnected) "Connected · cast, recommendations, languages" else "Add your own key for cast, recommendations and more", onTmdb)
                Divider()
                NavRow("MDBList ratings", if (mdbListConnected) "Connected · Rotten Tomatoes, Metacritic, Letterboxd and more" else "Add your own key for more rating sites", onMdbList)
                Divider()
                Row(Modifier.padding(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Artwork & details", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(if (tmdbConnected) "From $metadataProvider, with extra details from TMDB" else "Provided by $metadataProvider · no account or key needed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Section("Network", "DNS: ${dns.label}") {
                Label("DNS")
                Segmented(
                    com.dipash.app.core.network.DnsChoice.entries, dns, { it.label }, onDns,
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
                Text(
                    if (dns == com.dipash.app.core.network.DnsChoice.System)
                        "Dipash uses the phone's own DNS, like other apps."
                    else
                        "Dipash finds servers through ${dns.label}, encrypted, so covers, streams and add-ons aren't slowed or blocked by your internet provider. Only this app is affected. ${dns.label} is checked first, with the phone's DNS in use meanwhile; if it doesn't answer, the other encrypted services are tried, then the phone's DNS. Home servers always use the phone's DNS.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (dnsStatus == null) 12.dp else 4.dp),
                )
                if (dnsStatus != null) {
                    Text(
                        "In use now: ${dnsStatus.inUseLabel}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (dnsStatus.note == null) 12.dp else 4.dp),
                    )
                    dnsStatus.note?.let {
                        Text(
                            it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                        )
                    }
                }
            }
        }
        item {
            Section("Sync & backup", "Your devices, Trakt, back up and restore") {
                NavRow("Set up from another device", "New phone or tablet? Bring all keys, add-ons, settings and library across", onReceiveSetup)
                Divider()
                NavRow("Send my setup to another device", "Copy everything from here to a new device on this Wi-Fi", onSendSetup)
                Divider()
                NavRow("Dipash Connect", connectSummary, onConnect)
                Divider()
                NavRow("Trakt", traktUser?.let { "Signed in as $it · history and watchlist sync" } ?: "Optional: sync watched history and watchlist", onTrakt)
                Divider()
                Row(Modifier.fillMaxWidth().clickable { askBackup = true }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Back up to a file", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text("Library, watch history and settings. Never your keys or logins.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Divider()
                Row(Modifier.fillMaxWidth().clickable { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Restore from a file", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text("Adds a backup to what's here; nothing is deleted", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Section("Privacy", "What Dipash stores and clears") {
                Text(
                    "No account, no analytics. Your library stays on this device. Dipash only contacts the add-ons, debrid services and servers you've connected, including a library sync and progress updates to your own servers. Server addresses are looked up through the DNS service chosen under Network.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
                Divider()
                Text(
                    "Clear library", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().clickable { confirmClear = true }.padding(16.dp),
                )
                Divider()
                Text(
                    "Clear watch history", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().clickable { confirmHistory = true }.padding(16.dp),
                )
            }
        }
        item {
            Section("Diagnostics", "Artwork servers and the frame meter") {
                ToggleRow("Frame meter", "Shows how smoothly this device draws Dipash (frames, slow frames) in a corner, for checking speed", state.frameMeter, onFrameMeter)
                Row(Modifier.fillMaxWidth().clickable(onClick = onTestImages).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Test image loading", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text("Checks the artwork servers and shows what they return", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Run", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (device != null) item {
            Section("This device", "What this device can play") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("What this ${device.kind.label.lowercase()} can play, as Android reports it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DeviceLine("Name", "${device.name} · ${device.kind.label}")
                    DeviceLine("Picture", device.pictureLine)
                    DeviceLine("Hardware video", device.decoderLine)
                    DeviceLine("Screens", device.screensLine)
                }
            }
        }
        item {
            // A quiet footer instead of a card.
            Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Dipash $version", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text("Your Personal Cinema.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    }
    if (diagnostic != null) {
        AlertDialog(
            onDismissRequest = onDismissDiagnostic,
            title = { Text("Image servers") },
            text = { Text(diagnostic, style = MaterialTheme.typography.bodySmall) },
            confirmButton = { TextButton(onClick = onDismissDiagnostic) { Text("Close") } },
        )
    }
    if (askBackup) {
        AlertDialog(
            onDismissRequest = { askBackup = false },
            title = { Text("Back up to a file") },
            text = {
                Column {
                    Text("Saves your library, watch history and settings. API keys, logins and stream addresses are never included.")
                    Row(Modifier.padding(top = 12.dp).clickable { includeAddresses = !includeAddresses }, verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(includeAddresses, { includeAddresses = it })
                        Text("Also include add-on and playlist addresses. These can contain your own keys (for example a configured debrid add-on), so keep the file private.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { askBackup = false; backupLauncher.launch("dipash-backup-${java.time.LocalDate.now()}.json") }) { Text("Choose where to save") } },
            dismissButton = { TextButton(onClick = { askBackup = false }) { Text("Cancel") } },
        )
    }
    if (backupMessage != null) {
        AlertDialog(
            onDismissRequest = onDismissBackupMessage,
            title = { Text("Backup") },
            text = { Text(backupMessage) },
            confirmButton = { TextButton(onClick = onDismissBackupMessage) { Text("OK") } },
        )
    }
    if (confirmHistory) {
        AlertDialog(
            onDismissRequest = { confirmHistory = false },
            title = { Text("Clear watch history?") },
            text = { Text("This forgets what you've watched and where you stopped, on this device. Continue Watching and resume points start fresh.") },
            confirmButton = { TextButton(onClick = { confirmHistory = false; onClearHistory() }) { Text("Clear", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmHistory = false }) { Text("Cancel") } },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear your library?") },
            text = { Text("This removes every title from your watchlist and favourites on this device.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; onClearLibrary() }) { Text("Clear", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DeviceLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(118.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
    }
}

/** Shows the chosen style over a dark frame, roughly as the player draws it. */
@Composable
private fun SubtitlePreview(st: SubtitleStyle) {
    val color = androidx.compose.ui.graphics.Color(st.color.argb)
    Box(
        Modifier.padding(16.dp).fillMaxWidth().height(110.dp).clip(MaterialTheme.shapes.medium)
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(0xFF2A3346), androidx.compose.ui.graphics.Color(0xFF0D0F14)))),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val base = MaterialTheme.typography.titleMedium
        val family = when (st.font) {
            com.dipash.app.core.data.settings.SubtitleFont.Sans -> androidx.compose.ui.text.font.FontFamily.SansSerif
            com.dipash.app.core.data.settings.SubtitleFont.Rounded -> base.fontFamily
            com.dipash.app.core.data.settings.SubtitleFont.Serif -> androidx.compose.ui.text.font.FontFamily.Serif
            com.dipash.app.core.data.settings.SubtitleFont.Condensed -> androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD))
        }
        val style = base.copy(
            fontSize = base.fontSize * st.size.scale,
            fontFamily = family,
            fontWeight = if (st.bold) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal,
            lineHeight = base.fontSize * st.size.scale * (1.25f + st.spacing.extra),
            shadow = when (st.edge) {
                SubtitleEdge.Box, SubtitleEdge.None -> null
                SubtitleEdge.Outline -> androidx.compose.ui.graphics.Shadow(androidx.compose.ui.graphics.Color.Black, androidx.compose.ui.geometry.Offset(0f, 0f), 4f)
                SubtitleEdge.Raised -> androidx.compose.ui.graphics.Shadow(androidx.compose.ui.graphics.Color.Black, androidx.compose.ui.geometry.Offset(-1.5f, -1.5f), 2f)
                SubtitleEdge.Shadow -> androidx.compose.ui.graphics.Shadow(androidx.compose.ui.graphics.Color.Black, androidx.compose.ui.geometry.Offset(2f, 2f), 6f)
            },
        )
        // The preview box stands for a phone screen: the height setting moves the line up as on the video.
        val lift = (110 * st.position / 100f).dp
        Text(
            "The signal came from the north.\nWe followed it.", color = color, style = style, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(bottom = 6.dp + lift).then(
                if (st.edge == SubtitleEdge.Box) Modifier.background(androidx.compose.ui.graphics.Color(0xFF000000.toInt() or st.box.rgb).copy(alpha = st.boxOpacity / 100f)).padding(horizontal = 6.dp, vertical = 2.dp) else Modifier
            ),
        )
    }
}

@Composable
private fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, valueLabel: String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Text(valueLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        // Smooth track without step dots; values snap to the step in code.
        val stepSize = (range.endInclusive - range.start) / (steps + 1)
        androidx.compose.material3.Slider(value = value, onValueChange = { v -> onChange(range.start + Math.round((v - range.start) / stepSize) * stepSize) }, valueRange = range, modifier = Modifier.sliderKeys(value, range, stepSize, onChange).semantics { contentDescription = title })
    }
}

/**
 * One-tap Play: the order of services and qualities to try (numbered, with move up / move down / remove),
 * adding a step, and the rules every pick must follow. The same choices as the iPhone app.
 */
@Composable
private fun OneTapOrder(
    state: AppSettings,
    steps: List<com.dipash.app.feature.streams.StreamPicker.Step>,
    onOrder: (List<String>) -> Unit,
    onRemux: (Boolean) -> Unit,
    on4K: (Boolean) -> Unit,
    onWebOnRd: (Boolean) -> Unit,
) {
    val picker = com.dipash.app.feature.streams.StreamPicker
    val stepInfo = com.dipash.app.feature.streams.StreamPicker.Step
    val c = MaterialTheme.colorScheme
    // The default order is stored as empty, so a later change to the default reaches people who never changed it.
    fun save(new: List<com.dipash.app.feature.streams.StreamPicker.Step>) {
        val codes = new.map { it.code }
        onOrder(if (new.isEmpty() || codes == picker.DEFAULT_ORDER.map { it.code }) emptyList() else codes)
    }
    Column(Modifier.fillMaxWidth().testTag("oneTapOrderEditor")) {
        Label("Try in this order")
        steps.forEachIndexed { i, step ->
            val canUp = i > 0
            val canDown = i < steps.lastIndex
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", style = MaterialTheme.typography.titleSmall, color = c.primary, modifier = Modifier.width(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(step.label, style = MaterialTheme.typography.bodyLarge, color = c.onSurface)
                    if (step.quality == "2160p" && !state.oneTap4K) {
                        Text("Skipped until Allow 4K is on", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                }
                com.dipash.app.core.design.components.IconButton(onClick = { save(steps.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = canUp) {
                    Icon(Icons.Filled.KeyboardArrowUp, "Move ${step.label} up", tint = c.onSurface.copy(alpha = if (canUp) 0.9f else 0.25f))
                }
                com.dipash.app.core.design.components.IconButton(onClick = { save(steps.toMutableList().apply { add(i + 1, removeAt(i)) }) }, enabled = canDown) {
                    Icon(Icons.Filled.KeyboardArrowDown, "Move ${step.label} down", tint = c.onSurface.copy(alpha = if (canDown) 0.9f else 0.25f))
                }
                com.dipash.app.core.design.components.IconButton(onClick = { save(steps - step) }) {
                    Icon(Icons.Filled.Close, "Remove ${step.label}", tint = c.error)
                }
            }
        }
        Text(
            "Streams that match none of these can still be picked after them, as long as they follow the rules below. Ready-to-play streams always come before ones that need downloading. Removing every step goes back to the default order.",
            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Divider()
        Label("Add a step")
        var addService by remember { mutableStateOf("TB") }
        var chosenQuality by remember { mutableStateOf("1080p") }
        // A 4K step can only be added while Allow 4K is on.
        val addQuality = if (chosenQuality == "2160p" && !state.oneTap4K) "1080p" else chosenQuality
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            stepInfo.SERVICES.forEach { sv ->
                androidx.compose.material3.FilterChip(selected = sv == addService, onClick = { addService = sv }, label = { Text(stepInfo.serviceName(sv)) })
            }
        }
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            stepInfo.QUALITIES.filter { it != "2160p" || state.oneTap4K }.forEach { q ->
                androidx.compose.material3.FilterChip(selected = q == addQuality, onClick = { chosenQuality = q }, label = { Text(stepInfo.qualityName(q)) })
            }
        }
        val new = com.dipash.app.feature.streams.StreamPicker.Step(addService, addQuality)
        TextButton(onClick = { save(steps + new) }, enabled = new !in steps, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(if (new in steps) "${new.label} is already in the order" else "Add ${new.label}")
        }
        if (!state.oneTap4K) {
            Text(
                "Turn on Allow 4K below to add a 4K step.",
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
        Divider()
        Label("Rules")
        ToggleRow("Allow REMUX", null, state.oneTapRemux, onRemux)
        ToggleRow("Allow 4K", null, state.oneTap4K, on4K)
        ToggleRow("Allow WEB releases on Real-Debrid", null, state.oneTapWebOnRd, onWebOnRd)
        Text(
            "Nothing over 10 GB is ever picked. REMUX and 4K files are large and slow to start; Real-Debrid often refuses WEB releases. CAM and TS copies are never picked.",
            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        TextButton(onClick = { onOrder(emptyList()) }, enabled = state.oneTapOrder.isNotEmpty(), modifier = Modifier.padding(horizontal = 8.dp)) {
            Text("Back to the default order")
        }
    }
}

@Composable
private fun NavRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = checked, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

/** A small preview of a Journal palette: its page, a serif "Aa" in its ink and a brass rule. */
@Composable
private fun JournalPaletteTile(p: com.dipash.app.core.data.settings.JournalPalette, selected: Boolean, theme: ThemeMode, accent: Accent, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val pal = com.dipash.app.core.design.journalPaletteFor(p) ?: com.dipash.app.core.design.paletteFor(theme, androidx.compose.foundation.isSystemInDarkTheme())
    val brass = if (p == com.dipash.app.core.data.settings.JournalPalette.Yours) accent.on(pal) else pal.accent
    Column(
        modifier.clip(MaterialTheme.shapes.medium).selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp).testTag("journalPalette:${p.name}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(3.dp)).background(pal.background)
                .border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c.primary else c.outline), RoundedCornerShape(3.dp)).padding(8.dp),
        ) {
            Text("Aa", style = androidx.compose.ui.text.TextStyle(fontFamily = com.dipash.app.core.design.SerifDisplay, fontSize = androidx.compose.ui.unit.TextUnit(22f, androidx.compose.ui.unit.TextUnitType.Sp)), color = pal.text, modifier = Modifier.align(Alignment.TopStart))
            Box(Modifier.align(Alignment.BottomStart).size(26.dp, 2.dp).background(brass))
        }
        Spacer(Modifier.height(6.dp))
        Text(p.label, style = MaterialTheme.typography.labelLarge, color = if (selected) c.onSurface else c.onSurfaceVariant, maxLines = 1)
    }
}

/** A small preview of a theme: its background, a card and its accent. */
@Composable
private fun ThemeTile(mode: ThemeMode, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val p = com.dipash.app.core.design.paletteFor(mode, androidx.compose.foundation.isSystemInDarkTheme())
    Column(modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().height(64.dp).clip(MaterialTheme.shapes.small)
                .then(if (mode == ThemeMode.System) Modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(com.dipash.app.core.design.Palettes.Obsidian.background, com.dipash.app.core.design.Palettes.Lumiere.background))) else Modifier.background(p.background))
                .border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c.primary else c.outline), MaterialTheme.shapes.small)
                .padding(8.dp),
        ) {
            Box(Modifier.align(Alignment.TopStart).size(22.dp, 30.dp).clip(RoundedCornerShape(4.dp)).background(p.elevated))
            Box(Modifier.align(Alignment.BottomEnd).size(26.dp, 8.dp).clip(CircleShape).background(p.accent))
        }
        Spacer(Modifier.height(6.dp))
        Text(mode.label, style = MaterialTheme.typography.labelLarge, color = if (selected) c.onSurface else c.onSurfaceVariant)
    }
}

@Composable
private fun Swatch(accent: Accent, selected: Boolean, onClick: () -> Unit) {
    val color = accent.on(com.dipash.app.core.design.Dipash.palette)
    // The whole swatch and its label is one 48 dp+ target, read out as "Champagne, selected".
    Column(
        Modifier.clip(MaterialTheme.shapes.small)
            .selectable(selected = selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(color)
                .border(BorderStroke(if (selected) 2.dp else 0.dp, MaterialTheme.colorScheme.onSurface), CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (selected) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.background, modifier = Modifier.size(18.dp)) }
        Spacer(Modifier.height(4.dp))
        Text(accent.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A setting row that opens a list of languages. */
@Composable
private fun LanguageRow(title: String, subtitle: String, selected: String?, allowNone: Boolean = false, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val names = com.dipash.app.core.data.addons.StreamInfo.LANGUAGE_NAMES
    Box {
        Row(
            Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(selected?.let { names[it] ?: it } ?: "None", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        androidx.compose.material3.DropdownMenu(open, { open = false }, Modifier.heightIn(max = 380.dp)) {
            if (allowNone) androidx.compose.material3.DropdownMenuItem(text = { Text("None") }, onClick = { open = false; onSelect("") })
            names.forEach { (code, name) ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(name, color = if (code == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                    onClick = { open = false; onSelect(code) },
                )
            }
        }
    }
}
