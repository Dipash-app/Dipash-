package com.dipash.app.feature.capsules

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dipash.app.container
import com.dipash.app.core.data.capsules.Capsule
import com.dipash.app.core.data.capsules.CapsuleRules
import com.dipash.app.core.data.capsules.Museum
import com.dipash.app.core.data.moments.Moment
import com.dipash.app.core.design.Dipash
import com.dipash.app.core.design.components.Artwork
import com.dipash.app.core.design.components.Button
import com.dipash.app.core.design.components.EmptyState
import com.dipash.app.core.design.components.IconButton
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.core.design.components.OutlinedButton
import com.dipash.app.core.design.components.TextButton
import com.dipash.app.core.design.components.focusRow
import com.dipash.app.core.design.components.initialFocus
import com.dipash.app.core.design.components.pressable
import com.dipash.app.core.design.components.tvAction
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.player.DialogueIndex
import kotlinx.coroutines.launch

private fun backdropOf(key: String) = key.takeIf { it.startsWith("tt") }?.let { "https://images.metahub.space/background/medium/$it/img" }

private fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

// ---------- the small prompt after finishing ----------

/** "Save a memory of <Title>?": small, dismissible, never a pop-up. */
@Composable
fun CapsulePromptCard(title: String, onSave: () -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surface).padding(horizontal = 16.dp, vertical = 12.dp).testTag("capsulePrompt"),
    ) {
        Text("Save a memory of $title?", style = MaterialTheme.typography.titleSmall, color = c.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onNotNow) { Text("Not now") }
            Spacer(Modifier.width(4.dp))
            TextButton(onClick = onSave) { Text("Save a memory") }
        }
    }
}

// ---------- On this day ----------

@Composable
fun OnThisDayCard(otd: Museum.OnThisDay, onOpen: () -> Unit, modifier: Modifier = Modifier, onDismiss: (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val first = otd.titles.first()
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surface).pressable(onOpen).padding(10.dp).testTag("onThisDay"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(first.poster, first.title, Modifier.width(44.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("On this day", style = MaterialTheme.typography.labelMedium, color = c.primary)
            Text(otd.text, style = MaterialTheme.typography.bodyMedium, color = c.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (onDismiss != null) IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Hide for today", tint = c.onSurfaceVariant, modifier = Modifier.size(18.dp)) }
    }
}

// ---------- Museum (a Library shelf) ----------

data class MuseumUi(
    val loading: Boolean = true,
    val galleries: List<Museum.Gallery> = emptyList(),
    val onThisDay: Museum.OnThisDay? = null,
    val capsules: Map<String, Capsule> = emptyMap(),
)

/** The Museum shelf's rows inside the Library grid. */
fun LazyGridScope.museumItems(ui: MuseumUi, now: Long, onExhibit: (id: String, type: TitleType) -> Unit, onYear: (Museum.Gallery) -> Unit) {
    ui.onThisDay?.let { otd ->
        item(span = { GridItemSpan(maxLineSpan) }) { OnThisDayCard(otd, { onExhibit(otd.titles.first().id, otd.titles.first().type) }) }
    }
    if (!ui.loading && ui.galleries.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            EmptyState(Icons.Filled.Star, "Cinema Museum", "Your museum fills up as you finish films and series.")
        }
        return
    }
    ui.galleries.forEach { g ->
        item(key = "gallery-${g.year}", span = { GridItemSpan(maxLineSpan) }) {
            val c = MaterialTheme.colorScheme
            Column {
                Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).pressable { onYear(g) }.padding(vertical = 6.dp)) {
                    Text("${g.year}", style = MaterialTheme.typography.headlineSmall, color = c.onBackground)
                    Text(g.stats, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(Modifier.focusRow(), horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                    items(g.exhibits, key = { "${g.year}-${it.id}" }) { ex ->
                        ExhibitCard(ex, ui.capsules[ex.id], now) { onExhibit(ex.id, ex.type) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExhibitCard(ex: Museum.Exhibit, capsule: Capsule?, now: Long, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.width(112.dp).pressable(onClick).testTag("exhibit")) {
        Box {
            Artwork(ex.poster, ex.title, Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small))
            if (capsule != null) Box(
                Modifier.align(Alignment.TopEnd).padding(5.dp).size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center,
            ) {
                val sealed = CapsuleRules.isSealed(capsule, now)
                Icon(if (sealed) Icons.Filled.Lock else Icons.Filled.Star, if (sealed) "Sealed memory capsule" else "Memory capsule", tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
        Text(ex.title, style = MaterialTheme.typography.labelMedium, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    }
}

/** "Your <year> in film": only lines with data. */
@Composable
fun YearInFilmDialog(y: Museum.YearInFilm, onDismiss: () -> Unit) {
    val c = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text("Your ${y.year} in film") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (y.feelings.isNotEmpty()) Line("Favourite feelings", y.feelings.joinToString(" · "))
                if (y.topRated.isNotEmpty()) Line("Highest rated", y.topRated.joinToString("\n") { "${it.title} · ${it.rating}/10" })
                y.firstFilm?.let { Line("First film of the year", it.title) }
                y.lastFilm?.let { Line("Last film of the year", it.title) }
                if (y.isEmpty) Text("Finish a film this year and save a memory to see more here.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.initialFocus()) { Text("Close") } },
    )
}

@Composable
private fun Line(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

// ---------- the capsule screen: view and edit ----------

/**
 * One capsule: the card when it exists, the editor when it doesn't yet (or Edit was tapped). On TV the card is
 * read-only ("Edit on your phone"); typing notes with a remote is poor.
 */
@Composable
fun CapsuleScreen(
    key: String,
    type: TitleType,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onOpenTitle: () -> Unit,
    /** Plays the film from a time; null when that isn't possible (series, non-IMDb titles). */
    onPlayAt: ((Long) -> Unit)?,
) {
    val container = LocalContext.current.container
    val repo = container.capsules
    val tv = LocalTv.current
    val scope = rememberCoroutineScope()
    val all by repo.capsules.collectAsState()
    val loaded by produceState(false) { repo.load(); container.moments.load(); value = true }
    val capsule = all.firstOrNull { it.key == key }
    val moments by container.moments.moments.collectAsState()
    val mine = moments.filter { it.key == key || it.key.startsWith("$key:") }
    var editing by rememberSaveable { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    if (!loaded) return
    if ((capsule == null || editing) && !tv) {
        val base = capsule ?: repo.seedFor(key) ?: Capsule(key, key, type.key, createdAt = 0, updatedAt = 0)
        CapsuleEditor(
            base, isNew = capsule == null, moments = mine, picture = { container.moments.picture(it) }, contentPadding = contentPadding,
            loadCues = { repo.cuesFor(key) },
            onCancel = { if (capsule == null) onBack() else editing = false },
            onSave = { draft ->
                scope.launch {
                    val history = runCatching { container.playback.portable() }.getOrDefault(emptyList())
                    val fallbackTitle = history.firstOrNull { it.key == key || it.key.startsWith("$key:") }?.displayName
                    val t = System.currentTimeMillis()
                    repo.save(draft.copy(
                        title = draft.title.takeIf { it != key } ?: fallbackTitle ?: key,
                        poster = draft.poster ?: key.takeIf { it.startsWith("tt") }?.let { "https://images.metahub.space/poster/medium/$it/img" },
                        createdAt = capsule?.createdAt ?: t, updatedAt = t,
                        watchedAt = draft.watchedAt ?: Museum.watchedAt(key, history),
                    ))
                    editing = false
                }
            },
        )
        return
    }
    if (capsule == null) {
        // TV without a capsule: nothing to show but where to make one.
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(Dipash.spacing.screen)) {
            BackRow("Memory capsule", onBack)
            Text("Edit on your phone", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 24.dp))
        }
        return
    }
    CapsuleView(
        capsule, now, mine.firstOrNull { it.id == capsule.momentId }, picture = { container.moments.picture(it) }, contentPadding = contentPadding,
        tv = tv, onBack = onBack,
        onLine = { ms -> if (onPlayAt != null) onPlayAt(ms) else onOpenTitle() },
        onMoment = { ms -> if (onPlayAt != null) onPlayAt(ms) else onOpenTitle() },
        onEdit = { editing = true },
        onDelete = { scope.launch { repo.delete(key); onBack() } },
    )
}

@Composable
private fun BackRow(title: String, onBack: () -> Unit) {
    if (com.dipash.app.feature.tv.LocalInTvPage.current) {
        // TV page layout: the title alone (Back works without an arrow).
        Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        return
    }
    Row(Modifier.statusBarsPadding().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground) }
        Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CapsuleView(
    c: Capsule,
    now: Long,
    moment: Moment?,
    picture: (String) -> java.io.File,
    contentPadding: PaddingValues,
    tv: Boolean,
    onBack: () -> Unit,
    onLine: (Long) -> Unit,
    onMoment: (Long) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val s = Dipash.spacing
    var deleting by remember { mutableStateOf(false) }
    var opensNote by remember { mutableStateOf(false) }
    val sealed = CapsuleRules.isSealed(c, now)
    Box(Modifier.fillMaxSize().background(cs.background)) {
        // The poster/backdrop wash behind the card.
        Artwork(backdropOf(c.key) ?: c.poster, c.title, Modifier.fillMaxWidth().height(360.dp), showFallbackText = false)
        Box(Modifier.fillMaxWidth().height(360.dp).background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 1f to cs.background)))
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = s.screen, end = s.screen, bottom = contentPadding.calculateBottomPadding() + s.xl),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { BackRow("Memory capsule", onBack) }
            item {
                Row(Modifier.padding(top = 80.dp), verticalAlignment = Alignment.Bottom) {
                    Artwork(c.poster, c.title, Modifier.width(96.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(listOfNotNull(c.title, c.year).joinToString(" · "), style = MaterialTheme.typography.headlineSmall, color = cs.onBackground)
                        c.watchedAt?.let { Text("Watched ${CapsuleRules.formatDate(it)}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) }
                    }
                }
            }
            if (sealed) {
                item {
                    Column(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(cs.surface).pressable { opensNote = !opensNote }.padding(20.dp).initialFocus(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Filled.Lock, null, tint = cs.primary, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(CapsuleRules.sealedLabel(c.sealedUntil!!), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                        if (opensNote) Text(CapsuleRules.opensOn(c.sealedUntil), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            } else {
                if (c.momentMs != null || moment != null) item {
                    val ms = moment?.positionMs ?: c.momentMs ?: 0L
                    val pic = moment?.let { picture(it.id) }?.takeIf { it.exists() }?.toURI()?.toString() ?: moment?.backdrop ?: backdropOf(c.key)
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.medium).pressable { onMoment(ms) }) {
                        Artwork(pic, c.title, Modifier.fillMaxSize())
                        Row(
                            Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, Modifier.size(14.dp), tint = Color.White)
                            Text(clock(ms), style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                    }
                }
                c.line?.let { line ->
                    item {
                        Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).pressable { onLine(c.lineMs ?: 0L) }.padding(vertical = 8.dp)) {
                            Text("“$line”", style = MaterialTheme.typography.headlineSmall, color = cs.onBackground)
                            c.lineMs?.let { Text(clock(it), style = MaterialTheme.typography.labelMedium, color = cs.primary, modifier = Modifier.padding(top = 4.dp)) }
                        }
                    }
                }
                if (c.feelings.isNotEmpty()) item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        c.feelings.forEach { f -> Chip(f, true) {} }
                    }
                }
                c.rating?.let { r ->
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            repeat(10) { i -> Icon(Icons.Filled.Star, null, tint = if (i < r) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.3f), modifier = Modifier.size(18.dp)) }
                            Text("  $r/10", style = MaterialTheme.typography.titleSmall, color = cs.onBackground)
                        }
                    }
                }
                c.note?.let { n ->
                    item {
                        Text(
                            n, style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic),
                            color = cs.onBackground,
                            modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(cs.surface).padding(16.dp),
                        )
                    }
                }
            }
            item {
                if (tv) Text("Edit on your phone", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!sealed) Button(onClick = onEdit) { Text("Edit") }
                    OutlinedButton(onClick = { deleting = true }) { Text("Delete", color = cs.error) }
                }
            }
        }
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        containerColor = cs.surface,
        title = { Text("Delete this memory capsule?") },
        text = { Text(c.title) },
        confirmButton = { TextButton(onClick = { deleting = false; onDelete() }) { Text("Delete", color = cs.error) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = if (selected) c.onPrimary else c.onSurface,
        modifier = Modifier.clip(CircleShape).background(if (selected) c.primary else c.surface)
            .border(1.dp, if (selected) c.primary else c.outline.copy(alpha = 0.5f), CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun CapsuleEditor(
    base: Capsule,
    isNew: Boolean,
    moments: List<Moment>,
    picture: (String) -> java.io.File,
    contentPadding: PaddingValues,
    loadCues: suspend () -> List<DialogueIndex.Cue>,
    onCancel: () -> Unit,
    onSave: (Capsule) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val s = Dipash.spacing
    var momentId by rememberSaveable { mutableStateOf(base.momentId) }
    var momentMs by rememberSaveable { mutableStateOf(base.momentMs) }
    var line by rememberSaveable { mutableStateOf(base.line.orEmpty()) }
    var lineMs by rememberSaveable { mutableStateOf(base.lineMs) }
    var feelings by remember { mutableStateOf(base.feelings) }
    var rating by rememberSaveable { mutableStateOf(base.rating) }
    var note by rememberSaveable { mutableStateOf(base.note.orEmpty()) }
    var sealedUntil by rememberSaveable { mutableStateOf(base.sealedUntil) }
    var sealOn by rememberSaveable { mutableStateOf(base.sealedUntil != null) }
    var picking by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    val cues by produceState<List<DialogueIndex.Cue>>(emptyList()) { value = runCatching { loadCues() }.getOrDefault(emptyList()) }
    val now = System.currentTimeMillis()
    val draft = base.copy(
        momentId = momentId, momentMs = momentMs, line = line.trim().ifEmpty { null }, lineMs = if (line.isBlank()) null else lineMs,
        feelings = feelings, rating = rating, note = note.trim().ifEmpty { null }, sealedUntil = if (sealOn) sealedUntil else null,
    )
    LazyColumn(
        Modifier.fillMaxSize().background(cs.background),
        contentPadding = PaddingValues(start = s.screen, end = s.screen, bottom = contentPadding.calculateBottomPadding() + s.xl),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item { BackRow(if (isNew) "Memory capsule" else "Edit memory capsule", onCancel) }
        item { Text(listOfNotNull(base.title.takeIf { it != base.key }, base.year).joinToString(" · "), style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant) }
        item {
            Section("Favourite moment")
            if (moments.isEmpty()) Hint("Save a moment while watching (Moment, under the timeline in the player, or Time Machine → Save this moment) and it will appear here.")
            else LazyRow(Modifier.focusRow(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(moments, key = { it.id }) { m ->
                    val on = m.id == momentId
                    Column(
                        Modifier.width(150.dp).clip(MaterialTheme.shapes.small)
                            .border(if (on) 2.dp else 0.dp, if (on) cs.primary else Color.Transparent, MaterialTheme.shapes.small)
                            .pressable { if (on) { momentId = null; momentMs = null } else { momentId = m.id; momentMs = m.positionMs } },
                    ) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                            Artwork(picture(m.id).takeIf { it.exists() }?.toURI()?.toString() ?: m.backdrop, m.displayName, Modifier.fillMaxSize())
                        }
                        Text(listOfNotNull(clock(m.positionMs), m.episodeLine).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(6.dp))
                    }
                }
            }
        }
        item {
            Section("A line to remember")
            OutlinedTextField(
                value = line, onValueChange = { line = it.take(300); lineMs = null }, modifier = Modifier.fillMaxWidth(), maxLines = 3,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions().tvAction(androidx.compose.ui.text.input.ImeAction.Done),
                supportingText = lineMs?.let { { Text(clock(it)) } },
            )
            // Only when this title's subtitle lines are on the phone already (read while watching).
            if (cues.isNotEmpty()) TextButton(onClick = { finding = true }) { Text("Find the line") }
        }
        item {
            Section("How it made you feel")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CapsuleRules.FEELINGS.forEach { f -> Chip(f, f in feelings) { feelings = CapsuleRules.toggleFeeling(feelings, f) } }
            }
        }
        item {
            Section("Your rating")
            Row(verticalAlignment = Alignment.CenterVertically) {
                (1..10).forEach { i ->
                    Box(Modifier.size(30.dp).clip(CircleShape).clickable { rating = i }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Star, "$i", tint = if ((rating ?: 0) >= i) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.3f), modifier = Modifier.size(22.dp))
                    }
                }
                if (rating != null) TextButton(onClick = { rating = null }) { Text("Clear") }
            }
        }
        item {
            Section("Note to your future self")
            OutlinedTextField(
                value = note, onValueChange = { note = it.take(CapsuleRules.NOTE_MAX) }, modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                supportingText = { Text("${note.length} / ${CapsuleRules.NOTE_MAX}") },
            )
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Seal it", style = MaterialTheme.typography.titleSmall, color = cs.onBackground, modifier = Modifier.weight(1f))
                Switch(sealOn, { on -> sealOn = on; if (on && sealedUntil == null) sealedUntil = CapsuleRules.yearFromNow(now) })
            }
            if (sealOn) {
                val yearOn = sealedUntil != null && kotlin.math.abs(sealedUntil!! - CapsuleRules.yearFromNow(now)) < 86_400_000L * 2
                Row(Modifier.fillMaxWidth().clickable { sealedUntil = CapsuleRules.yearFromNow(now) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(yearOn, { sealedUntil = CapsuleRules.yearFromNow(now) })
                    Text("Until a year from now", style = MaterialTheme.typography.bodyMedium, color = cs.onBackground)
                }
                Row(Modifier.fillMaxWidth().clickable { picking = true }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(!yearOn, { picking = true })
                    Text(if (!yearOn && sealedUntil != null) "Until ${CapsuleRules.formatDate(sealedUntil!!)}" else "Pick a date", style = MaterialTheme.typography.bodyMedium, color = cs.onBackground)
                }
                Hint("Sealing just hides it from you until the date; it isn't encrypted.")
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { onSave(draft) }, enabled = draft.hasContent && (!sealOn || (sealedUntil ?: 0) > now)) { Text("Save") }
                OutlinedButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    }
    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = sealedUntil ?: CapsuleRules.yearFromNow(now))
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    picking = false
                    // The picker answers midnight UTC of the day; seal until the start of that day here.
                    state.selectedDateMillis?.let { utc ->
                        val day = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = utc }
                        val local = java.util.Calendar.getInstance().apply { clear(); set(day.get(java.util.Calendar.YEAR), day.get(java.util.Calendar.MONTH), day.get(java.util.Calendar.DAY_OF_MONTH)) }
                        CapsuleRules.sealFromDate(local.timeInMillis, now)?.let { sealedUntil = it }
                    }
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
    if (finding) FindLineDialog(cues, onDismiss = { finding = false }) { cue -> line = cue.text; lineMs = cue.startMs; finding = false }
}

/** "Find the line": the player's Find a line search (DialogueIndex) over this title's kept subtitle lines. */
@Composable
private fun FindLineDialog(cues: List<DialogueIndex.Cue>, onDismiss: () -> Unit, onPick: (DialogueIndex.Cue) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var q by remember { mutableStateOf("") }
    val prepared = remember(cues) { DialogueIndex.prepare(cues) }
    val hits = remember(q, prepared) { DialogueIndex.search(prepared, q, 30) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surface,
        title = { Text("Find the line") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("A few words you remember") })
                LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                    items(hits) { h ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(h.cue) }.padding(vertical = 8.dp)) {
                            Text(clock(h.cue.startMs), style = MaterialTheme.typography.labelMedium, color = cs.primary, modifier = Modifier.width(56.dp))
                            Text(h.cue.text, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(bottom = 8.dp))
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Loads what the Museum shelf shows, from local history and capsules only. */
@Composable
fun rememberMuseum(active: Boolean): MuseumUi {
    val container = LocalContext.current.container
    val caps by container.capsules.capsules.collectAsState()
    val ui by produceState(MuseumUi(), active, caps) {
        if (!active) return@produceState
        container.capsules.load()
        val history = runCatching { container.playback.portable() }.getOrDefault(emptyList())
        val now = System.currentTimeMillis()
        value = MuseumUi(false, Museum.galleries(history), Museum.onThisDay(history, now), container.capsules.capsules.value.associateBy { it.key })
    }
    return ui
}
