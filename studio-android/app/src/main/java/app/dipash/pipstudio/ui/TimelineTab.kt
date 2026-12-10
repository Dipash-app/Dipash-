package app.dipash.pipstudio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.Studio
import app.dipash.pipstudio.edit.AudioItem
import app.dipash.pipstudio.edit.EditFrame
import app.dipash.pipstudio.edit.EditTiming
import app.dipash.pipstudio.edit.Overlay
import app.dipash.pipstudio.edit.OverlayKind
import app.dipash.pipstudio.edit.OverlayPos
import app.dipash.pipstudio.model.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Word index at a time on the narration. */
fun wordAtTime(p: Project, t: Double): Int = p.words.indexOfFirst { it.end >= t }.let { if (it < 0) (p.words.size - 1).coerceAtLeast(0) else it }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimelineTab(studio: Studio, p: Project, playhead: Playhead) {
    if (p.words.isEmpty()) { Card { Text("Build your narration first", style = MaterialTheme.typography.titleMedium) }; return }
    val tick by studio.history.tick.collectAsState()
    val brand by studio.store.brand.collectAsState()
    var now by remember { mutableDoubleStateOf(0.0) }
    val source = remember(p, brand) { EditFrame(p, studio.store.dir(p.id), p.aspect, 540, forExport = false, if (p.endCard) brand else null, studio.store.characters.value.firstOrNull { it.id == "pip" }) }
    FramePlayer(source, p.audioFile?.let { studio.store.file(p.id, it) }, playhead, onTime = { now = it })

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        @Suppress("UNUSED_EXPRESSION") tick
        TextButton(onClick = { studio.history.undo(p.id) }, enabled = studio.history.canUndo(p.id)) { Text("Undo") }
        TextButton(onClick = { studio.history.redo(p.id) }, enabled = studio.history.canRedo(p.id)) { Text("Redo") }
        var versions by remember { mutableStateOf(false) }
        TextButton(onClick = { versions = true }) { Text("Versions (${p.versions.size})") }
        if (versions) VersionsDialog(studio, p) { versions = false }
    }

    // ---- tracks ----
    var pps by remember { mutableFloatStateOf(36f) }   // dp per second
    val total = source.duration
    val width = (total * pps).dp + 40.dp
    var editShot by remember { mutableStateOf<String?>(null) }
    var editOverlay by remember { mutableStateOf<String?>(null) }
    var editAudio by remember { mutableStateOf<String?>(null) }
    val waveform by produceWaveform(studio, p)
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Timeline", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Chips(listOf(18f, 36f, 72f), pps, { when (it) { 18f -> "Fit"; 36f -> "1×"; else -> "2×" } }) { pps = it }
        }
        Row {
            Column(Modifier.width(30.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("V1" to 54.dp, "T1" to 30.dp, "A1" to 34.dp, "A2" to 26.dp, "A3" to 26.dp).forEach { (n, h) ->
                    Box(Modifier.height(h), contentAlignment = Alignment.CenterStart) { Text(n, style = MaterialTheme.typography.labelMedium, color = TextLo) }
                }
            }
            Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // V1: shots
                    Box(Modifier.fillMaxWidth().height(54.dp)) {
                        EditTiming.shots(p).forEach { st ->
                            val a = p.edit.asset(st.shot.assetId)
                            Box(Modifier.offset(x = (st.start * pps).dp).width(((st.length) * pps).dp - 2.dp).fillMaxHeight()
                                .clip(RoundedCornerShape(6.dp)).border(1.dp, if (st.shot.needsReview || a == null) Coral else Line, RoundedCornerShape(6.dp))
                                .clickable { editShot = st.shot.id; playhead.seekTo = st.start }) {
                                RemoteImage(null, Modifier.fillMaxWidth().fillMaxHeight(), a?.file?.let { studio.store.file(p.id, it) })
                            }
                        }
                    }
                    // T1: overlays
                    Box(Modifier.fillMaxWidth().height(30.dp).background(Charcoal)) {
                        p.edit.overlays.forEach { o ->
                            val s = EditTiming.wordTime(p, o.firstWord); val e = EditTiming.wordEnd(p, o.lastWord)
                            Block(s, e, pps, Violet, when (o.kind) { OverlayKind.text -> o.text; OverlayKind.title -> "Title: ${o.text}"; else -> o.kind.name }) { editOverlay = o.id }
                        }
                    }
                    // A1: voice waveform
                    Canvas(Modifier.fillMaxWidth().height(34.dp).background(Charcoal)) {
                        val step = 0.1f * pps * density
                        waveform.forEachIndexed { i, v ->
                            val h = v * size.height
                            drawLine(Cyan, Offset(i * step, size.height / 2 - h / 2), Offset(i * step, size.height / 2 + h / 2), strokeWidth = maxOf(1f, step * 0.6f))
                        }
                    }
                    // A2: music, A3: sound effects
                    listOf(false, true).forEach { sfx ->
                        Box(Modifier.fillMaxWidth().height(26.dp).background(Charcoal)) {
                            p.edit.audio.filter { it.sfx == sfx }.forEach { a ->
                                val s = EditTiming.wordTime(p, a.firstWord)
                                val e = a.lastWord?.let { EditTiming.wordEnd(p, it) } ?: if (sfx) s + (p.edit.asset(a.assetId)?.duration ?: 1.0).coerceAtLeast(0.5) else total
                                Block(s, e, pps, if (sfx) Coral else Good, p.edit.asset(a.assetId)?.title ?: "audio") { editAudio = a.id }
                            }
                        }
                    }
                }
                // playhead
                Box(Modifier.offset(x = (now * pps).dp).width(2.dp).height(200.dp).background(Color.White))
            }
        }
        Hint("Tap a block to edit it. Everything is tied to your words, so it moves with the narration.")
    }

    // ---- add things at the playhead ----
    val at = wordAtTime(p, now)
    val span = (at + 6).coerceAtMost(p.words.size - 1)
    fun addOverlay(kind: OverlayKind, text: String = "", assetId: String? = null, pos: OverlayPos = OverlayPos.lowerThird) {
        val o = Overlay("ov${System.nanoTime().toString(36)}", kind, at, span, text, assetId, pos, if (kind == OverlayKind.arrow || kind == OverlayKind.circle) "#E8532B" else "#FFFFFF")
        studio.history.edit(p.id) { it.copy(overlays = it.overlays + o) }
        editOverlay = o.id
    }
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { studio.hunter.importPhone(p.id, uri) }.onSuccess { addOverlay(OverlayKind.picture, assetId = it.id, pos = OverlayPos.topRight) }
    }
    val pickMusic = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { studio.hunter.importPhone(p.id, uri) }.onSuccess { a ->
            studio.history.edit(p.id) { it.copy(audio = it.audio + AudioItem("au${System.nanoTime().toString(36)}", a.id, firstWord = 0, volume = 0.22f)) }
        }
    }
    val pickSfx = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { studio.hunter.importPhone(p.id, uri) }.onSuccess { a ->
            studio.history.edit(p.id) { it.copy(audio = it.audio + AudioItem("au${System.nanoTime().toString(36)}", a.id, firstWord = at, volume = 0.6f, duck = false, sfx = true)) }
        }
    }
    Card(title = "Add at ${fmtTime(now)}") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Text label", false) { addOverlay(OverlayKind.text, "Label") }
            Chip("Title card", false) { addOverlay(OverlayKind.title, "Chapter title", pos = OverlayPos.centre) }
            Chip("Picture-in-picture", false) { pickPicture.launch(arrayOf("image/*")) }
            Chip("Arrow", false) { addOverlay(OverlayKind.arrow, pos = OverlayPos.centre) }
            Chip("Circle", false) { addOverlay(OverlayKind.circle, pos = OverlayPos.centre) }
            Chip("Music", false) { pickMusic.launch(arrayOf("audio/*")) }
            Chip("Sound effect", false) { pickSfx.launch(arrayOf("audio/*")) }
        }
        Hint("Music: import tracks you downloaded (for example from the YouTube Audio Library or Pixabay Music). It gets quieter while you speak.")
    }

    editShot?.let { sid -> p.edit.shots.firstOrNull { it.id == sid }?.let { ShotSheet(studio, p, it) { editShot = null } } }
    editOverlay?.let { oid -> p.edit.overlays.firstOrNull { it.id == oid }?.let { OverlayDialog(studio, p, it) { editOverlay = null } } }
    editAudio?.let { aid -> p.edit.audio.firstOrNull { it.id == aid }?.let { AudioDialog(studio, p, it) { editAudio = null } } }
}

@Composable
private fun Block(s: Double, e: Double, pps: Float, color: Color, label: String, onClick: () -> Unit) {
    Box(Modifier.offset(x = (s * pps).dp).width(((e - s) * pps).dp.coerceAtLeast(14.dp)).fillMaxHeight()
        .clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.55f)).clickable(onClick = onClick).padding(horizontal = 4.dp),
        contentAlignment = Alignment.CenterStart) {
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/** Loudness of the narration every 0.1 s, for the voice track. */
@Composable
private fun produceWaveform(studio: Studio, p: Project) = androidx.compose.runtime.produceState(FloatArray(0), p.audioFile, p.duration) {
    val f = p.audioFile?.let { studio.store.file(p.id, it) } ?: return@produceState
    value = withContext(Dispatchers.Default) {
        runCatching {
            val x = app.dipash.pipstudio.audio.AudioDecoder.decodeMono16k(f)
            val hop = 1600
            val raw = FloatArray(x.size / hop) { k -> var s = 0f; for (i in k * hop until (k + 1) * hop) s = maxOf(s, kotlin.math.abs(x[i])); s }
            val peak = raw.maxOrNull()?.coerceAtLeast(1e-4f) ?: 1f
            FloatArray(raw.size) { raw[it] / peak }
        }.getOrDefault(FloatArray(0))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverlayDialog(studio: Studio, p: Project, o: Overlay, close: () -> Unit) {
    fun update(change: (Overlay) -> Overlay) = studio.history.edit(p.id) { tl -> tl.copy(overlays = tl.overlays.map { if (it.id == o.id) change(it) else it }) }
    var text by remember(o.id) { mutableStateOf(o.text) }
    LaunchedEffect(text) { kotlinx.coroutines.delay(400); if (text != o.text) update { it.copy(text = text) } }
    AlertDialog(onDismissRequest = close, title = { Text(o.kind.name.replaceFirstChar { it.uppercase() }) }, text = {
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (o.kind == OverlayKind.text || o.kind == OverlayKind.title) OutlinedTextField(text, { text = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Text") })
            Text("Shows from “${p.words.getOrNull(o.firstWord)?.text}” for ${o.lastWord - o.firstWord + 1} words", style = MaterialTheme.typography.bodySmall)
            Slider((o.lastWord - o.firstWord + 1).toFloat(), { v -> update { it.copy(lastWord = (it.firstWord + v.toInt() - 1).coerceIn(it.firstWord, p.words.size - 1)) } },
                valueRange = 1f..40f)
            if (o.kind != OverlayKind.title) Chips(OverlayPos.entries, o.pos, { it.label }) { v -> update { it.copy(pos = v) } }
            ColorChips(listOf("#FFFFFF", "#FFD166", "#E8532B", "#5CE1E6", "#111111"), o.color) { v -> update { it.copy(color = v) } }
            SecondaryButton("Delete", Modifier.fillMaxWidth()) { studio.history.edit(p.id) { tl -> tl.copy(overlays = tl.overlays.filter { it.id != o.id }) }; close() }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("Done") } })
}

@Composable
private fun AudioDialog(studio: Studio, p: Project, a: AudioItem, close: () -> Unit) {
    fun update(change: (AudioItem) -> AudioItem) = studio.history.edit(p.id) { tl -> tl.copy(audio = tl.audio.map { if (it.id == a.id) change(it) else it }) }
    val asset = p.edit.asset(a.assetId)
    AlertDialog(onDismissRequest = close, title = { Text(if (a.sfx) "Sound effect" else "Music") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Hint(asset?.title ?: "")
            Text("Volume ${(a.volume * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
            Slider(a.volume, { v -> update { it.copy(volume = v) } }, valueRange = 0f..1f)
            if (!a.sfx) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Quieter while I speak", Modifier.weight(1f)); Switch(a.duck, { v -> update { it.copy(duck = v) } })
            }
            Text("Starts at “${p.words.getOrNull(a.firstWord)?.text}” (${fmtTime(EditTiming.wordTime(p, a.firstWord))})", style = MaterialTheme.typography.bodySmall)
            Slider(a.firstWord.toFloat(), { v -> update { it.copy(firstWord = v.toInt()) } }, valueRange = 0f..(p.words.size - 1).coerceAtLeast(1).toFloat())
            SecondaryButton("Delete", Modifier.fillMaxWidth()) { studio.history.edit(p.id) { tl -> tl.copy(audio = tl.audio.filter { it.id != a.id }) }; close() }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("Done") } })
}

@Composable
private fun VersionsDialog(studio: Studio, p: Project, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = close, title = { Text("Versions") }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Name this version") })
            SecondaryButton("Save the current edit", Modifier.fillMaxWidth()) { studio.history.saveVersion(p.id, name); name = "" }
            p.versions.forEach { v ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(v.name, style = MaterialTheme.typography.bodyMedium)
                        Hint(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(v.at)))
                    }
                    TextButton(onClick = { studio.history.restore(p.id, v); close() }) { Text("Restore") }
                }
            }
            Hint("Restoring can be undone.")
        }
    }, confirmButton = { TextButton(onClick = close) { Text("Close") } })
}

@Suppress("unused") private val keepDp: Dp = 0.dp

/** Captions for edited videos: one-tap personalities, then the usual style controls, with the edit's own preview. */
@Composable
fun EditCaptionsTab(studio: Studio, p: Project, playhead: Playhead) {
    if (p.words.isEmpty()) { Card { Text("Build your narration first", style = MaterialTheme.typography.titleMedium) }; return }
    Card(title = "Caption personality") {
        Chips(app.dipash.pipstudio.edit.EditRules.PERSONALITIES.keys.toList(), p.edit.captionPersonality, { it.replaceFirstChar { c -> c.uppercase() } }) { k ->
            studio.store.update(p.id) { it.copy(captions = app.dipash.pipstudio.edit.EditRules.PERSONALITIES.getValue(k), edit = it.edit.copy(captionPersonality = k)) }
        }
        Hint("Each one sets the font, size, highlight and placement together. Fine-tune below.")
    }
    val brand by studio.store.brand.collectAsState()
    CaptionsTab(studio, p, playhead) {
        val source = remember(p, brand) { EditFrame(p, studio.store.dir(p.id), p.aspect, 540, false, if (p.endCard) brand else null, null) }
        FramePlayer(source, p.audioFile?.let { studio.store.file(p.id, it) }, playhead)
    }
}

@Composable
fun EditVideoTab(studio: Studio, p: Project) {
    if (p.words.isEmpty()) { Card { Text("Build your narration first", style = MaterialTheme.typography.titleMedium) }; return }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Channel end card", style = MaterialTheme.typography.bodyMedium)
                Hint("Your logo and tagline (Settings) for a few seconds at the end.")
            }
            Switch(p.endCard, { v -> studio.store.update(p.id) { it.copy(endCard = v) } })
        }
    }
    VideoTab(studio, p, edit = true)
}
