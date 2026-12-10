package app.dipash.pipstudio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.JobKind
import app.dipash.pipstudio.Studio
import app.dipash.pipstudio.edit.AssetKind
import app.dipash.pipstudio.edit.Candidate
import app.dipash.pipstudio.edit.EditTiming
import app.dipash.pipstudio.edit.Look
import app.dipash.pipstudio.edit.Motion
import app.dipash.pipstudio.edit.Secrets
import app.dipash.pipstudio.edit.Shot
import app.dipash.pipstudio.edit.Transition
import app.dipash.pipstudio.model.Project
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StoryboardTab(studio: Studio, p: Project) {
    val jobs by studio.jobs.state.collectAsState()
    val hunt = jobs["${p.id}/${JobKind.hunt}"]
    var open by remember { mutableStateOf<String?>(null) }
    if (p.words.isEmpty()) {
        Card { Text("No narration yet", style = MaterialTheme.typography.titleMedium); Hint("Record or import your voice and press Build on the first tab: shots follow your sentences.") }
        return
    }
    val noKeys = !studio.secrets.has(Secrets.PEXELS) && !studio.secrets.has(Secrets.PIXABAY) && !studio.secrets.has(Secrets.UNSPLASH)
    val unsplashOnly = !studio.secrets.has(Secrets.PEXELS) && !studio.secrets.has(Secrets.PIXABAY) && studio.secrets.has(Secrets.UNSPLASH)
    Card(title = "Visual hunter") {
        if (unsplashOnly) Hint("Searching Unsplash (photos) and Wikimedia Commons. Unsplash's free limit is 50 searches an hour, " +
            "so long videos may need two goes; finished shots are kept. Video clips need a Pexels or Pixabay key.", TextLo)
        if (noKeys) Hint("Add a free Unsplash, Pexels or Pixabay key in Settings › Media sources for photos and video clips. " +
            "Without them only Wikimedia Commons (historical photos and maps) is searched.", Coral)
        JobBar(hunt, onStop = { studio.jobs.cancel(p.id, JobKind.hunt) }, onDismiss = { studio.jobs.clear(p.id, JobKind.hunt) })
        PrimaryButton(if (p.edit.shots.any { it.assetId != null }) "Find visuals for empty shots" else "Lay out shots and find visuals", Modifier.fillMaxWidth(),
            enabled = hunt?.running != true) { studio.findVisuals(p.id) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Use the on-phone AI for search words", style = MaterialTheme.typography.bodyMedium)
                Hint("Slower, but understands meaning better (needs the AI set up in Settings).")
            }
            Switch(p.edit.aiSearchWords, { v -> studio.history.edit(p.id) { it.copy(aiSearchWords = v) } })
        }
        if (p.edit.shots.isNotEmpty()) TextButton(onClick = { studio.findVisuals(p.id, redoAll = true) }, enabled = hunt?.running != true) { Text("Search again for every shot") }
        val review = p.edit.shots.count { it.assetId == null || it.needsReview }
        if (p.edit.shots.isNotEmpty()) Hint("${p.edit.shots.size} shots · ${p.edit.shots.size - review} matched · $review to review",
            if (review == 0) Good else Coral)
    }
    val times = EditTiming.shots(p)
    times.forEach { st ->
        val asset = p.edit.asset(st.shot.assetId)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Charcoal).border(1.dp, Line, RoundedCornerShape(16.dp))
            .clickable { open = st.shot.id }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(124.dp).aspectRatio(16f / 9).clip(RoundedCornerShape(10.dp))) {
                RemoteImage(null, Modifier.fillMaxWidth().aspectRatio(16f / 9), asset?.file?.let { studio.store.file(p.id, it) })
                if (asset?.kind == AssetKind.video) Badge("▶ clip", Cyan)
            }
            WGap(10)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Shot ${st.index + 1} · ${fmtTime(st.start)}–${fmtTime(st.end)}", style = MaterialTheme.typography.labelLarge)
                Text("“${st.text.take(110)}”", style = MaterialTheme.typography.bodySmall, color = TextLo)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    when {
                        asset == null -> Badge("Needs a visual", Coral)
                        st.shot.needsReview -> Badge("Needs review", Coral)
                        else -> Badge("Matched", Good)
                    }
                    if (asset != null && !asset.licence.safe) Badge("Check licence", Bad)
                }
            }
        }
    }
    open?.let { sid -> p.edit.shots.firstOrNull { it.id == sid }?.let { ShotSheet(studio, p, it) { open = null } } }
}

/** Everything about one shot: alternatives, search, your own media, and its motion, look and timing. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShotSheet(studio: Studio, p: Project, shot: Shot, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val i = p.edit.shots.indexOfFirst { it.id == shot.id }
    val st = EditTiming.shots(p).getOrNull(i) ?: return
    var query by remember(shot.id) { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var link by remember { mutableStateOf("") }
    fun update(change: (Shot) -> Shot) = studio.history.edit(p.id) { tl -> tl.copy(shots = tl.shots.map { if (it.id == shot.id) change(it) else it }) }
    fun choose(c: Candidate) {
        status = "Downloading…"
        scope.launch { status = runCatching { studio.hunter.choose(p.id, i, c); null }.getOrElse { "Download failed: ${it.message}" } }
    }
    val phone = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { studio.hunter.importPhone(p.id, uri) }.onSuccess { a -> update { it.copy(assetId = a.id, needsReview = false, clipIn = 0.0) } }
            .onFailure { status = it.message }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Shot ${i + 1} · ${fmtTime(st.start)}–${fmtTime(st.end)}") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("“${st.text}”", style = MaterialTheme.typography.bodySmall, color = TextLo)
                val asset = p.edit.asset(shot.assetId)
                asset?.let { a ->
                    Hint("Using: ${a.credit}")
                    Hint("Licence: ${a.licence.label}" + if (a.licenceNote.isNotBlank()) " (${a.licenceNote})" else "", if (a.licence.safe) Good else Bad)
                }
                Text("Alternatives", style = MaterialTheme.typography.titleMedium)
                if (shot.candidates.isEmpty()) Hint("No options yet: search below or run the visual hunter.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shot.candidates.forEach { c ->
                        Box(Modifier.width(118.dp).aspectRatio(16f / 10).clip(RoundedCornerShape(8.dp))
                            .border(if (asset?.id?.endsWith(c.providerId) == true) 3.dp else 0.dp, Cyan, RoundedCornerShape(8.dp)).clickable { choose(c) }) {
                            RemoteImage(c.thumbUrl, Modifier.fillMaxWidth().aspectRatio(16f / 10))
                            Text((if (c.kind == AssetKind.video) "▶ " else "") + c.provider.substringBefore(' '), style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.background(androidx.compose.ui.graphics.Color(0xAA000000)).padding(horizontal = 4.dp))
                        }
                    }
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search with your own words") })
                SecondaryButton("Search everywhere", Modifier.fillMaxWidth(), enabled = status != "Searching…") {
                    status = "Searching…"
                    scope.launch {
                        status = runCatching {
                            val (plan, opts) = studio.hunter.options(st.text, "", p.edit.aiSearchWords, everywhere = true, extraQuery = query.ifBlank { null })
                            update { it.copy(candidates = opts, query = plan.queries.firstOrNull() ?: "") }
                            if (opts.isEmpty()) "Nothing found; try other words." else null
                        }.getOrElse { it.message }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("From your phone", Modifier.weight(1f)) { phone.launch(arrayOf("image/*", "video/*")) }
                }
                OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("…or paste an image link") })
                if (link.isNotBlank()) SecondaryButton("Use this link", Modifier.fillMaxWidth()) {
                    status = "Downloading…"
                    scope.launch {
                        status = runCatching { val a = studio.hunter.importLink(p.id, link.trim()); update { it.copy(assetId = a.id, needsReview = true) }; link = ""
                            "Added. Its licence is unknown: check the source page before publishing." }.getOrElse { it.message }
                    }
                }
                status?.let { Hint(it) }

                Text("Motion and look", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Picker("Camera", Motion.entries, shot.motion, { it.label }) { v -> update { it.copy(motion = v) } }
                    Picker("Look", Look.entries, shot.look, { it.label }) { v -> update { it.copy(look = v) } }
                    if (i > 0) Picker("Into this shot", Transition.entries, shot.transition, { it.label }) { v -> update { it.copy(transition = v) } }
                }
                Text("Zoom ${"%.2f".format(shot.zoom)}×", style = MaterialTheme.typography.bodySmall, color = TextLo)
                Slider(shot.zoom, { v -> update { it.copy(zoom = v) } }, valueRange = 1f..2.5f)
                if (shot.zoom > 1.01f) {
                    Text("Frame left / right", style = MaterialTheme.typography.bodySmall, color = TextLo)
                    Slider(shot.cx, { v -> update { it.copy(cx = v) } }, valueRange = -1f..1f)
                    Text("Frame up / down", style = MaterialTheme.typography.bodySmall, color = TextLo)
                    Slider(shot.cy, { v -> update { it.copy(cy = v) } }, valueRange = -1f..1f)
                }
                if (asset?.kind == AssetKind.video) {
                    Text("Clip starts at ${"%.1f".format(shot.clipIn)} s", style = MaterialTheme.typography.bodySmall, color = TextLo)
                    Slider(shot.clipIn.toFloat(), { v -> update { it.copy(clipIn = v.toDouble()) } }, valueRange = 0f..asset.duration.toFloat().coerceAtLeast(0.1f))
                    Chips(listOf(0.5f, 0.75f, 1f, 1.5f, 2f), shot.speed, { "${it}×" }) { v -> update { it.copy(speed = v) } }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Looks right", Modifier.weight(1f))
                    Switch(!shot.needsReview, { v -> update { it.copy(needsReview = !v) } })
                }

                Text("Timing", style = MaterialTheme.typography.titleMedium)
                Hint("Shots follow your words. Split this one to change picture mid-sentence, or join it with the next.")
                val words = p.words
                val last = (p.edit.shots.getOrNull(i + 1)?.firstWord ?: words.size) - 1
                if (last - shot.firstWord >= 2) {
                    var at by remember(shot.id) { mutableStateOf((shot.firstWord + last + 1) / 2) }
                    Text("Split before “${words[at].text}” (${fmtTime(words[at].start)})", style = MaterialTheme.typography.bodySmall)
                    Slider(at.toFloat(), { at = it.toInt() }, valueRange = (shot.firstWord + 1).toFloat()..last.toFloat())
                    SecondaryButton("Split here", Modifier.fillMaxWidth()) {
                        studio.history.edit(p.id) { tl ->
                            val k = tl.shots.indexOfFirst { it.id == shot.id }
                            val new = Shot("sh${System.nanoTime().toString(36)}", at, transition = Transition.cut)
                            tl.copy(shots = tl.shots.toMutableList().apply { add(k + 1, new) })
                        }
                    }
                }
                if (i < p.edit.shots.size - 1) SecondaryButton("Join with the next shot", Modifier.fillMaxWidth()) {
                    studio.history.edit(p.id) { tl -> tl.copy(shots = tl.shots.filterIndexed { k, _ -> k != i + 1 }) }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Done") } },
    )
}

@Suppress("unused") private val keep = Modifier.size(1.dp)
