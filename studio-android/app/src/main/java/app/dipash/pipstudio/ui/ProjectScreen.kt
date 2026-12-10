package app.dipash.pipstudio.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.dipash.pipstudio.JobKind
import app.dipash.pipstudio.Studio
import app.dipash.pipstudio.audio.AudioDecoder
import app.dipash.pipstudio.model.Aspect
import app.dipash.pipstudio.model.Language
import app.dipash.pipstudio.model.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val TABS = listOf("Script & audio", "Captions", "Scenes", "Video", "Thumbnail", "Publish")
private val EDIT_TABS = listOf("Script & voice", "Storyboard", "Timeline", "Captions", "Video", "Thumbnail", "Publish")

@Composable
fun ProjectScreen(studio: Studio, id: String, back: () -> Unit) {
    val projects by studio.store.projects.collectAsState()
    val p = projects.firstOrNull { it.id == id } ?: return
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val playhead = remember { Playhead() }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextHi) }
            Text(p.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.weight(1f))
        }
        ScrollableTabRow(selectedTabIndex = tab, edgePadding = 12.dp, containerColor = Navy, contentColor = TextHi) {
            (if (p.kind == app.dipash.pipstudio.edit.ProjectKind.edit) EDIT_TABS else TABS).forEachIndexed { i, name ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(name, style = MaterialTheme.typography.labelLarge) })
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (p.kind == app.dipash.pipstudio.edit.ProjectKind.edit) when (tab) {
                0 -> EditVoiceTab(studio, p) { tab = 1 }
                1 -> StoryboardTab(studio, p)
                2 -> TimelineTab(studio, p, playhead)
                3 -> EditCaptionsTab(studio, p, playhead)
                4 -> EditVideoTab(studio, p)
                5 -> ThumbnailTab(studio, p)
                6 -> PublishTab(studio, p)
            } else when (tab) {
                0 -> ScriptTab(studio, p) { tab = 1 }
                1 -> CaptionsTab(studio, p, playhead)
                2 -> ScenesTab(studio, p)
                3 -> VideoTab(studio, p)
                4 -> ThumbnailTab(studio, p)
                5 -> PublishTab(studio, p)
            }
            Gap(60)
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ScriptTab(studio: Studio, p: Project, synced: () -> Unit) {
    val scope = rememberCoroutineScope()
    val jobs by studio.jobs.state.collectAsState()
    val sync = jobs["${p.id}/${JobKind.sync}"]
    val cast by studio.store.characters.collectAsState()

    var title by remember(p.id) { mutableStateOf(p.title) }
    var script by remember(p.id) { mutableStateOf(p.script) }
    LaunchedEffect(title, script) {
        delay(600)
        if (title != p.title || script != p.script) studio.store.update(p.id) { it.copy(title = title.ifBlank { "Untitled video" }, script = script) }
    }

    var audioError by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            audioError = withContext(Dispatchers.IO) {
                runCatching {
                    val (file, name) = studio.store.importAudio(p.id, uri)
                    val info = AudioDecoder.info(studio.store.file(p.id, file))
                    studio.store.update(p.id) { it.copy(audioFile = file, audioName = name, duration = info.durationUs / 1e6) }
                    null
                }.getOrElse { "That file can't be read: ${it.message}" }
            }
        }
    }

    Card(title = "Title") {
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true)
    }
    Card(title = "Script") {
        Hint("Start a line with a name to choose who says it: \"Pip: Hello!\". A line starting with \"-\" continues the same speaker. " +
            "Notes in ( ) or [ ] aren't spoken; a place like [park] or [classroom] sets the scene. A blank line starts a new paragraph.")
        OutlinedTextField(script, { script = it }, Modifier.fillMaxWidth().heightIn(min = 220.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Default),
            placeholder = { Text("Pip: Professor Max, why is the sky blue?\nMax: Great question!") })
        if (p.words.isNotEmpty() && p.syncedScript != p.script) Hint("The script changed since the last sync: sync again to update the captions.", Coral)
    }
    Card(title = "Language and shape") {
        Chips(Language.entries, p.language, { it.label }) { l -> studio.store.update(p.id) { it.copy(language = l) } }
        Chips(Aspect.entries, p.aspect, { if (it == Aspect.wide) "16:9 video" else "9:16 Short" }) { a -> studio.store.update(p.id) { it.copy(aspect = a) } }
    }
    Card(title = "Cast") {
        Hint("Who can appear. Anyone who speaks in the script appears even if not ticked.")
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (c in cast) Chip(c.name, c.id in p.cast) {
                studio.store.update(p.id) { it.copy(cast = if (c.id in it.cast) it.cast - c.id else it.cast + c.id) }
            }
        }
        Picker("Lines without a name are read by", listOf("narrator") + cast.map { it.id }, p.narrator,
            { id -> if (id == "narrator") "An off-screen narrator" else cast.firstOrNull { it.id == id }?.name ?: id }) { n ->
            studio.store.update(p.id) { it.copy(narrator = n) }
        }
    }
    Card(title = "Your audio") {
        if (p.audioFile != null) {
            Text("${p.audioName ?: p.audioFile} · ${fmtTime(p.duration)}", style = MaterialTheme.typography.bodyMedium)
        } else Hint("Record your narration in any app, or right here. It should say the script's words in order.")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(if (p.audioFile == null) "Choose a file" else "Replace", Modifier.weight(1f)) { pick.launch(arrayOf("audio/*", "video/*")) }
        }
        Recorder(studio, p)
        audioError?.let { Hint(it, Bad) }
    }
    Card(title = "Sync") {
        p.syncMethod?.let { if (p.isSynced) Hint(it, if (it.startsWith("Matched")) Good else Coral) }
        JobBar(sync, onStop = { studio.jobs.cancel(p.id, JobKind.sync) }, onDismiss = { studio.jobs.clear(p.id, JobKind.sync) })
        PrimaryButton("Sync captions and plan the scenes", Modifier.fillMaxWidth(),
            enabled = p.audioFile != null && p.script.isNotBlank() && sync?.running != true) { studio.sync(p.id) }
        if (sync != null && !sync.running && sync.error == null) {
            SecondaryButton("See the captions", Modifier.fillMaxWidth()) { studio.jobs.clear(p.id, JobKind.sync); synced() }
        }
    }
}

/** Record narration straight into the project (AAC, 44.1 kHz). */
@Composable
private fun Recorder(studio: Studio, p: Project) {
    val context = LocalContext.current
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    val target = remember(p.id) { File(studio.store.dir(p.id), "recording.m4a") }

    fun start() {
        error = null
        runCatching {
            target.delete()
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(128_000)
            r.setAudioChannels(1)
            r.setOutputFile(target.absolutePath)
            r.prepare(); r.start()
            recorder = r; startedAt = System.currentTimeMillis()
        }.onFailure { error = "Couldn't start recording: ${it.message}" }
    }

    fun stop() {
        val r = recorder ?: return
        recorder = null
        runCatching { r.stop() }.onFailure { error = "The recording was too short." }
        r.release()
        if (error == null && target.exists()) {
            val name = "voice.m4a"
            studio.store.dir(p.id).listFiles()?.filter { it.name.startsWith("voice.") }?.forEach { it.delete() }
            target.renameTo(studio.store.file(p.id, name))
            val dur = runCatching { AudioDecoder.info(studio.store.file(p.id, name)).durationUs / 1e6 }.getOrDefault(0.0)
            studio.store.update(p.id) { it.copy(audioFile = name, audioName = "Recorded in the app", duration = dur) }
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) start() else error = "Pip Studio needs the microphone to record."
    }
    DisposableEffect(Unit) { onDispose { recorder?.let { runCatching { it.stop() }; it.release() } } }
    LaunchedEffect(recorder) {
        while (recorder != null) { elapsed = System.currentTimeMillis() - startedAt; delay(250) }
    }

    if (recorder == null) {
        SecondaryButton("Record in the app", Modifier.fillMaxWidth()) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Badge("● REC ${fmtTime(elapsed / 1000.0)}", Bad)
            WGap(12)
            PrimaryButton("Stop and use it", Modifier.weight(1f)) { stop() }
        }
    }
    error?.let { Hint(it, Bad) }
}
