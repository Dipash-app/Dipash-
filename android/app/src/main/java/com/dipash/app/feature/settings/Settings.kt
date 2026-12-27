package com.dipash.app.feature.settings

import com.dipash.app.core.design.components.sliderKeys
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.alpha
import com.dipash.app.core.design.black
import kotlinx.coroutines.flow.first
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

    /** What the moments' pictures would add to a backup file, in bytes (0 when there are none). */
    suspend fun momentPictureBytes(): Long = backup?.momentPictureBytes() ?: 0L
    suspend fun momentsLeftOut(): Int = backup?.momentsLeftOut() ?: 0

    fun backupTo(resolver: android.content.ContentResolver, uri: android.net.Uri, includeAddresses: Boolean, pictures: Boolean = true) {
        val b = backup ?: return
        viewModelScope.launch {
            backupMessage.value = try {
                val text = b.export(includeAddresses, pictureBudget = if (pictures) Long.MAX_VALUE else 0L)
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
                    resolver.openInputStream(uri)?.use { com.dipash.app.core.data.sync.Backup.read(it) } ?: error("Couldn't open the file")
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
    // The user's own choices: with the Journal on, they also switch its colours to "Your theme" (see LookPick).
    fun setTheme(m: ThemeMode) { viewModelScope.launch { settings.setThemeMode(m, SettingsRepository.LookPick.Chosen) } }
    fun setLook(look: com.dipash.app.core.design.Look, accent: Accent?) { viewModelScope.launch { settings.setLook(look, accent, SettingsRepository.LookPick.Chosen) } }
    /** The dice's Undo and long-press: the look, accent and Journal colours from before the roll. */
    fun restoreLook(look: com.dipash.app.core.design.Look, accent: Accent, journal: com.dipash.app.core.data.settings.JournalPalette?) {
        viewModelScope.launch { settings.setLook(look, accent, journal?.let { SettingsRepository.LookPick.Restore(it) } ?: SettingsRepository.LookPick.Keep) }
    }
    fun setDns(choice: com.dipash.app.core.network.DnsChoice) { dns?.select(choice) }
    fun setAccent(a: Accent) { viewModelScope.launch { settings.setAccent(a, SettingsRepository.LookPick.Chosen) } }
    fun setAutoSubtitles(on: Boolean) { viewModelScope.launch { settings.setAutoSubtitles(on) } }
    fun setSafeStory(on: Boolean) { viewModelScope.launch { settings.setSafeStory(on) } }
    fun setFrameMeter(on: Boolean) { viewModelScope.launch { settings.setFrameMeter(on) } }
    fun setJournal(on: Boolean) { viewModelScope.launch { settings.setJournal(on) } }
    fun setJournalPalette(p: com.dipash.app.core.data.settings.JournalPalette) { viewModelScope.launch { settings.setJournalPalette(p) } }
    fun setSilentTrailer(m: com.dipash.app.feature.trailer.SilentTrailerMode) { viewModelScope.launch { settings.setSilentTrailer(m) } }
    fun setZoomedTrailer(on: Boolean) { viewModelScope.launch { settings.setZoomedTrailer(on) } }
    fun setAudioLanguages(codes: List<String>) { viewModelScope.launch { settings.setAudioLanguages(codes) } }
    fun setPreferredDebrid(id: String) { viewModelScope.launch { settings.setPreferredDebrid(id) } }
    fun setOneTapOrder(codes: List<String>) { viewModelScope.launch { settings.setOneTapOrder(codes) } }
    fun setOneTapRemux(on: Boolean) { viewModelScope.launch { settings.setOneTapRemux(on) } }
    fun setOneTap4K(on: Boolean) { viewModelScope.launch { settings.setOneTap4K(on) } }
    fun setOneTapWebOnRd(on: Boolean) { viewModelScope.launch { settings.setOneTapWebOnRd(on) } }
    fun setStreamFilter(f: com.dipash.app.feature.streams.StreamFilter) { viewModelScope.launch { settings.setStreamFilter(f) } }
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
    onStreamFilter: (com.dipash.app.feature.streams.StreamFilter) -> Unit = {},
    addonCount: Int = 0,
    onDebrid: () -> Unit = {},
    onAddons: () -> Unit = {},
    onSubtitles: (SubtitleStyle) -> Unit = {},
    tmdbConnected: Boolean = false,
    onTmdb: () -> Unit = {},
    /** Organise Home rows (a screen of its own). */
    onHomeRows: () -> Unit = {},
    mdbListConnected: Boolean = false,
    onMdbList: () -> Unit = {},
    onAudioLanguages: (List<String>) -> Unit = {},
    onAutoSubtitles: (Boolean) -> Unit = {},
    traktUser: String? = null,
    onTrakt: () -> Unit = {},
    onBackup: (android.net.Uri, Boolean, Boolean) -> Unit = { _, _, _ -> },
    /** Bytes the saved moments' pictures would add to a backup, so the choice can show it. */
    momentPictureBytes: suspend () -> Long = { 0L },
    /** Saved moments of the user's own files and playlists, which a backup can't include. */
    momentsLeftOut: suspend () -> Int = { 0 },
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
    /** Appearance (phones): the silent trailer on title pages. */
    onSilentTrailer: (com.dipash.app.feature.trailer.SilentTrailerMode) -> Unit = {},
    /** Appearance (phones): the opt-in zoomed trailer, shown only while the silent trailer isn't Off. */
    onZoomedTrailer: (Boolean) -> Unit = {},
    /** Appearance: a new look (mode and palettes), with the accent that comes with it when there is one. */
    onLook: (com.dipash.app.core.design.Look, Accent?) -> Unit = { _, _ -> },
    /** The dice's Undo: the look, accent and Journal colours from before the roll. */
    onRestoreLook: (com.dipash.app.core.design.Look, Accent, com.dipash.app.core.data.settings.JournalPalette?) -> Unit = { l, a, _ -> onLook(l, a) },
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
    var includePictures by remember { mutableStateOf(true) }
    var pictureBytes by remember { mutableStateOf(0L) }
    var leftOut by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(askBackup) { if (askBackup) { pictureBytes = momentPictureBytes(); leftOut = momentsLeftOut() } }
    val backupLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> if (uri != null) onBackup(uri, includeAddresses, includePictures && pictureBytes > 0) }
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
                val hiddenRows = state.homeLayout.rows.count { it.hidden }
                NavRow(
                    "Organise Home rows",
                    if (state.homeLayout.isDefault) "Move, rename or hide Home's rows" else "Your own order" + if (hiddenRows > 0) " · $hiddenRows hidden" else "",
                    onHomeRows,
                )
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
                                JournalPaletteTile(p, p == state.journalPalette, state.look, state.accent, Modifier.weight(1f)) { onJournalPalette(p) }
                            }
                        }
                        Text(
                            if (state.journalPalette == com.dipash.app.core.data.settings.JournalPalette.Yours) "The Journal uses the theme and accent below."
                            else "${state.journalPalette.line}. Pick a theme, accent or mode below, or roll the dice, and the Journal takes it (“Your theme”).",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    Divider()
                }
                // Under Ink, Paper or Noir no theme is in use, so none shows as chosen until one is picked.
                val journalOwnColours = state.journal && state.journalPalette != com.dipash.app.core.data.settings.JournalPalette.Yours &&
                    (tvPane || androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp < 600)
                AppearanceLooks(state, onLook, onRestoreLook, inUse = !journalOwnColours)
                Divider()
                ToggleRow("Safe Story Mode", "Hides the names, descriptions and pictures of episodes past where you are", state.safeStory, onSafeStory)
                // Phones only (never on TV or tablets), kept on this device only like the Journal.
                if (!tvPane && androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp < 600) {
                    Divider()
                    SilentTrailerRow(state.silentTrailer, onSilentTrailer)
                    if (ZoomedTrailerSetting.shown(state.silentTrailer)) ZoomedTrailerRow(state.zoomedTrailer, onZoomedTrailer)
                }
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
                StreamFilters(state.streamFilter, onStreamFilter)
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
                    Text("Saves your library, watch history, saved moments and settings. API keys, logins and stream addresses are never included.")
                    if (pictureBytes > 0) Row(Modifier.padding(top = 12.dp).clickable { includePictures = !includePictures }, verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(includePictures, { includePictures = it })
                        Text("Include the moments' pictures (adds about ${backupSize(pictureBytes * 4 / 3)}). Without them, moments show the film's artwork.", style = MaterialTheme.typography.bodySmall)
                    }
                    if (leftOut > 0) Text(momentsLeftOutText(leftOut), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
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

/**
 * Stream filters: words to hide, words to put first and a largest file size. Kept on this device only (not in
 * backups, the sync file or Send my setup), because what plays well differs between a phone and a TV.
 */
@Composable
private fun StreamFilters(f: com.dipash.app.feature.streams.StreamFilter, onChange: (com.dipash.app.feature.streams.StreamFilter) -> Unit) {
    val sf = com.dipash.app.feature.streams.StreamFilter
    val c = MaterialTheme.colorScheme
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp).testTag("streamFiltersRow"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Stream filters", style = MaterialTheme.typography.bodyLarge, color = c.onSurface)
            Text(
                if (f.isEmpty) "Off · hide words like CAM, put words like Hindi first, or cap the file size"
                else listOfNotNull(
                    f.hide.takeIf { it.isNotEmpty() }?.let { "Hide " + it.joinToString(", ") },
                    f.prefer.takeIf { it.isNotEmpty() }?.let { "First " + it.joinToString(", ") },
                    f.maxGb?.let { "Up to " + sf.gb(it) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
            )
        }
        Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, if (open) "Close" else "Open", tint = c.onSurfaceVariant)
    }
    if (!open) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("streamFiltersEditor")) {
        var hide by remember(f.hide) { mutableStateOf(f.hide.joinToString(", ")) }
        var prefer by remember(f.prefer) { mutableStateOf(f.prefer.joinToString(", ")) }
        androidx.compose.material3.OutlinedTextField(
            hide, { hide = it }, label = { Text("Hide sources with") }, placeholder = { Text("CAM, HDTS, HDCAM") },
            modifier = Modifier.fillMaxWidth().testTag("filterHide"), singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        androidx.compose.material3.OutlinedTextField(
            prefer, { prefer = it }, label = { Text("Put first") }, placeholder = { Text("Hindi, AMZN") },
            modifier = Modifier.fillMaxWidth().testTag("filterPrefer"), singleLine = true,
        )
        val changed = sf.parseWords(hide) != f.hide || sf.parseWords(prefer) != f.prefer
        TextButton(onClick = { onChange(f.copy(hide = sf.parseWords(hide), prefer = sf.parseWords(prefer))) }, enabled = changed, modifier = Modifier.testTag("filterSave")) {
            Text(if (changed) "Save words" else "Words saved")
        }
        Text(
            "Separate words with commas. Whole words only, in the release name, never the film's own title: hiding “Hindi” keeps “Hindi Medium”. A word put first also matches the add-on's language flags.",
            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
        )
        Label("Largest file")
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sf.SIZES.forEach { gb ->
                androidx.compose.material3.FilterChip(
                    selected = f.maxGb == gb, onClick = { onChange(f.copy(maxGb = gb)) },
                    label = { Text(gb?.let { sf.gb(it) } ?: "Any size") },
                )
            }
        }
        Text(
            "Applies to one-tap Play, prepared links, downloads and the source list, which says how many it hides and can show them. Kept on this device only: backups, the sync file and Send my setup leave it alone. Files with no size shown are kept.",
            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp),
        )
        if (!f.isEmpty) TextButton(onClick = { onChange(com.dipash.app.feature.streams.StreamFilter()) }) { Text("Turn filters off") }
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

/** Off / Wi-Fi only / Always, with what it does and what YouTube receives, in plain words. */
@Composable
internal fun SilentTrailerRow(mode: com.dipash.app.feature.trailer.SilentTrailerMode, onChange: (com.dipash.app.feature.trailer.SilentTrailerMode) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("silentTrailerSetting")) {
        Label("Silent trailer on title pages")
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.dipash.app.feature.trailer.SilentTrailerMode.entries.forEach { m ->
                androidx.compose.material3.FilterChip(selected = m == mode, onClick = { onChange(m) }, label = { Text(m.label) })
            }
        }
        Text(
            SILENT_TRAILER_NOTE,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        )
    }
}

/** The opt-in zoomed trailer: only offered while the silent trailer isn't Off; off by default. */
object ZoomedTrailerSetting {
    const val DEFAULT = false
    fun shown(mode: com.dipash.app.feature.trailer.SilentTrailerMode) = mode != com.dipash.app.feature.trailer.SilentTrailerMode.Off
}

@Composable
internal fun ZoomedTrailerRow(on: Boolean, onChange: (Boolean) -> Unit) {
    Box(Modifier.testTag("zoomedTrailerSetting")) { ToggleRow("Zoomed trailer", ZOOMED_TRAILER_NOTE, on, onChange) }
}

internal const val ZOOMED_TRAILER_NOTE =
    "Fills the top of the page and fades into it, like a cover. The sides are cut off and YouTube's controls are hidden. " +
        "This goes against YouTube's rules for its player, so YouTube could stop trailers from playing. Turn it off if you see black strips."

internal const val SILENT_TRAILER_NOTE =
    "Plays the studio's official trailer once, without sound, at the top of a title page, in YouTube's own player. " +
        "A button under it turns the sound on. When a trailer plays by itself, YouTube receives viewing data as the page opens. " +
        "Never in battery saver. Wi-Fi only skips mobile data and hotspots. Kept on this phone only."

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

/** A small preview of a Journal palette: its page, a serif "Aa" in its ink and a brass rule. */
@Composable
private fun JournalPaletteTile(p: com.dipash.app.core.data.settings.JournalPalette, selected: Boolean, look: com.dipash.app.core.design.Look, accent: Accent, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val pal = com.dipash.app.core.design.journalPaletteFor(p) ?: look.palette(androidx.compose.foundation.isSystemInDarkTheme())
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

/**
 * Appearance's looks: the mode (Light, Dark, Black, Auto), the dark and light palettes as swatches (the side on
 * screen first), the accents, and the theme dice. Every choice changes the look at once.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AppearanceLooks(
    state: AppSettings,
    onLook: (com.dipash.app.core.design.Look, Accent?) -> Unit,
    onRestoreLook: (com.dipash.app.core.design.Look, Accent, com.dipash.app.core.data.settings.JournalPalette?) -> Unit = { l, a, _ -> onLook(l, a) },
    /** False while the Journal shows its own colours: then no mode, palette or accent is marked as chosen. */
    inUse: Boolean = true,
) {
    val c = MaterialTheme.colorScheme
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val look = state.look
    val shown = look.palette(systemDark)
    val lightNow = look.isLight(systemDark)
    Label("Theme")
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        com.dipash.app.core.design.LookMode.entries.forEach { m ->
            ModeTile(m, look, inUse && m == look.mode, Modifier.weight(1f)) { onLook(look.copy(mode = m), null) }
        }
    }
    Text(
        look.mode.line + if (look.mode == com.dipash.app.core.design.LookMode.Auto) ": ${look.light.label} by day, ${look.dark.label} at night." else ".",
        style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
    )
    val sides = if (lightNow) listOf(true, false) else listOf(false, true)
    sides.forEach { light ->
        Label(if (light) "Light palettes" else "Dark palettes")
        val list = if (light) com.dipash.app.core.design.AppPalette.light else com.dipash.app.core.design.AppPalette.dark
        val scroll = androidx.compose.foundation.rememberScrollState()
        // The palette kept for this side starts in view (it can be far along the row).
        val step = with(androidx.compose.ui.platform.LocalDensity.current) { 92.dp.roundToPx() }
        val kept = list.indexOf(if (light) look.light else look.dark)
        androidx.compose.runtime.LaunchedEffect(Unit) {
            if (kept > 2) { androidx.compose.runtime.snapshotFlow { scroll.maxValue }.first { it in 1 until Int.MAX_VALUE }; scroll.scrollTo((kept - 1) * step) }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(scroll)
                .padding(horizontal = 12.dp, vertical = 8.dp).testTag(if (light) "palettes:light" else "palettes:dark"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            list.forEach { p ->
                val chosen = inUse && (if (light) look.light == p else look.dark == p)
                PaletteSwatch(p, light, chosen, onScreen = chosen && light == lightNow, black = !light && look.mode == com.dipash.app.core.design.LookMode.Black) {
                    onLook(look.choose(p, light), p.ownAccent)
                }
            }
        }
    }
    Divider()
    Label("Accent")
    val ownOnly = shown.ownAccentOnly
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp).testTag("accents"),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Accent.entries.forEach { a -> Swatch(a, shown, inUse && a == state.accent, a.offeredOn(shown)) { onLook(look, a) } }
    }
    val note = when {
        ownOnly -> "${look.active(systemDark).label} keeps its own accent; your accent returns with the other palettes."
        !shown.dark -> "On light palettes the accents take a deeper tone, so text stays readable. The greyed ones are for dark palettes" +
            (if (!state.accent.offeredOn(shown)) "; until then the palette's own accent is used." else ".")
        else -> null
    }
    note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) }
    Divider()
    ThemeDiceRow(state, systemDark, onLook, onRestoreLook)
}

/** One tap: a random readable look, at once, named in a message with Undo. Long-press: back to the look before. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ThemeDiceRow(
    state: AppSettings, systemDark: Boolean,
    onLook: (com.dipash.app.core.design.Look, Accent?) -> Unit,
    onRestoreLook: (com.dipash.app.core.design.Look, Accent, com.dipash.app.core.data.settings.JournalPalette?) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var message by remember { mutableStateOf<String?>(null) }
    var undoable by remember { mutableStateOf(false) }
    val back = {
        com.dipash.app.core.design.ThemeDice.previous?.let { onRestoreLook(it.look, it.accent, it.journal); message = "Back to your previous look"; undoable = false }
    }
    androidx.compose.runtime.LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(6_000); message = null } }
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(
                onClickLabel = "Roll a random theme", onLongClickLabel = "Back to the previous theme",
                onLongClick = { back() },
                onClick = {
                    val roll = com.dipash.app.core.design.ThemeDice.roll(state.look, state.accent, systemDark, journal = state.journalPalette.takeIf { state.journal })
                    onLook(roll.look, roll.accent); message = roll.name; undoable = true
                },
            )
            .padding(horizontal = 16.dp, vertical = 12.dp).testTag("themeDice"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DiceIcon(c.primary, Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Theme dice", style = MaterialTheme.typography.bodyLarge, color = c.onSurface)
            Text("A random readable look: palette and accent. Long-press to go back.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
    }
    message?.let { m ->
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(MaterialTheme.shapes.small)
                .background(c.surfaceVariant).padding(start = 14.dp, end = 4.dp).testTag("themeDiceMessage"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(m, style = MaterialTheme.typography.bodyMedium, color = c.onSurface, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
            if (undoable) TextButton(onClick = { back() }, modifier = Modifier.testTag("themeDiceUndo")) { Text("Undo") }
        }
    }
}

/** A die showing five, drawn in [color]. */
@Composable
private fun DiceIcon(color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.minDimension
        drawRoundRect(color, cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.22f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.09f))
        val r = w * 0.085f
        listOf(0.3f to 0.3f, 0.7f to 0.3f, 0.5f to 0.5f, 0.3f to 0.7f, 0.7f to 0.7f).forEach { (x, y) ->
            drawCircle(color, r, androidx.compose.ui.geometry.Offset(w * x, w * y))
        }
    }
}

/** A small preview of a mode: the page of the palette it shows, a card and its accent. */
@Composable
private fun ModeTile(mode: com.dipash.app.core.design.LookMode, look: com.dipash.app.core.design.Look, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val dark = look.dark.darkVariant ?: com.dipash.app.core.design.Palettes.Obsidian
    val light = look.light.lightVariant ?: com.dipash.app.core.design.Palettes.Lumiere
    val p = when (mode) {
        com.dipash.app.core.design.LookMode.Light -> light
        com.dipash.app.core.design.LookMode.Black -> dark.black()
        else -> dark
    }
    Column(
        modifier.clip(MaterialTheme.shapes.medium).selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp).testTag("mode:${mode.name}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().height(56.dp).clip(MaterialTheme.shapes.small)
                .then(if (mode == com.dipash.app.core.design.LookMode.Auto) Modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(0.5f to light.background, 0.5f to dark.background)) else Modifier.background(p.background))
                .border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c.primary else c.outline), MaterialTheme.shapes.small)
                .padding(8.dp),
        ) {
            Box(Modifier.align(Alignment.TopStart).size(20.dp, 26.dp).clip(RoundedCornerShape(4.dp)).background(if (mode == com.dipash.app.core.design.LookMode.Auto) light.elevated else p.elevated))
            Box(Modifier.align(Alignment.BottomEnd).size(22.dp, 7.dp).clip(CircleShape).background(if (mode == com.dipash.app.core.design.LookMode.Auto) dark.accent else p.accent))
        }
        Spacer(Modifier.height(6.dp))
        Text(mode.label, style = MaterialTheme.typography.labelLarge, color = if (selected) c.onSurface else c.onSurfaceVariant)
    }
}

/** A palette's swatch: its page, a card, a line of its text and its accent; ringed when it is the one kept for its side. */
@Composable
private fun PaletteSwatch(p: com.dipash.app.core.design.AppPalette, light: Boolean, selected: Boolean, onScreen: Boolean, black: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val pal = (p.variant(light) ?: return).let { if (black) it.black() else it }
    Column(
        Modifier.width(84.dp).clip(MaterialTheme.shapes.medium)
            .selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp).testTag("palette:${if (light) "light" else "dark"}:${p.name}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().height(58.dp).clip(MaterialTheme.shapes.small).background(pal.background)
                .border(BorderStroke(if (selected) 2.5.dp else 1.dp, if (selected) c.primary else c.outline.copy(alpha = 0.7f)), MaterialTheme.shapes.small)
                .padding(7.dp),
        ) {
            Box(Modifier.align(Alignment.TopStart).fillMaxWidth(0.62f).height(24.dp).clip(RoundedCornerShape(4.dp)).background(pal.elevated).padding(4.dp)) {
                Box(Modifier.align(Alignment.TopStart).fillMaxWidth(0.8f).height(3.dp).background(pal.text))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.5f).height(3.dp).background(pal.textSecondary))
            }
            Box(Modifier.align(Alignment.BottomEnd).size(20.dp, 7.dp).clip(CircleShape).background(pal.accent))
            if (onScreen) Icon(Icons.Filled.Check, null, tint = pal.text, modifier = Modifier.align(Alignment.TopEnd).size(14.dp))
        }
        Spacer(Modifier.height(5.dp))
        Text(p.label, style = MaterialTheme.typography.labelMedium, color = if (selected) c.onSurface else c.onSurfaceVariant, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@Composable
private fun Swatch(accent: Accent, on: com.dipash.app.core.design.CinemaPalette, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val color = if (accent == Accent.Signature) on.accent else (if (on.dark) accent.dark else accent.light) ?: accent.dark ?: on.accent
    // The whole swatch and its label is one 48 dp+ target, read out as "Champagne, selected".
    Column(
        Modifier.width(62.dp).clip(MaterialTheme.shapes.small)
            .selectable(selected = selected, enabled = enabled, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp).testTag("accent:${accent.name}")
            .then(if (enabled) Modifier else Modifier.alpha(0.35f)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(color)
                .border(BorderStroke(if (selected) 2.dp else 0.dp, MaterialTheme.colorScheme.onSurface), CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (selected) Icon(Icons.Filled.Check, null, tint = com.dipash.app.core.design.onAccentFor(on, color), modifier = Modifier.size(16.dp)) }
        Spacer(Modifier.height(4.dp))
        Text(accent.label, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified), color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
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

/** "40 KB", "1.2 MB": the size a backup choice adds. */
internal fun backupSize(bytes: Long): String = when {
    bytes < 1_000_000 -> "${maxOf(1, (bytes + 999) / 1000)} KB"
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1_000_000.0)
}

/** Said in the Back up dialog, so nothing is left out silently. */
internal fun momentsLeftOutText(n: Int) =
    (if (n == 1) "1 moment from your own files or playlists can't be included" else "$n moments from your own files or playlists can't be included") +
        ": their addresses can contain your keys."
