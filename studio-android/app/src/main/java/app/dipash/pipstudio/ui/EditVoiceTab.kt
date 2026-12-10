package app.dipash.pipstudio.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.dipash.pipstudio.JobKind
import app.dipash.pipstudio.Studio
import app.dipash.pipstudio.core.endsSentence
import app.dipash.pipstudio.edit.Voice
import app.dipash.pipstudio.model.Language
import app.dipash.pipstudio.model.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** A record button that writes one take to [target]() and hands it back when stopped. */
@Composable
fun TakeRecorder(label: String, target: () -> File, enabled: Boolean = true, onDone: (File) -> Unit) {
    val context = LocalContext.current
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var started by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    fun start() {
        error = null
        runCatching {
            val f = target()
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100); r.setAudioEncodingBitRate(160_000); r.setAudioChannels(1)
            r.setOutputFile(f.absolutePath)
            r.prepare(); r.start()
            recorder = r; file = f; started = System.currentTimeMillis()
        }.onFailure { error = "Couldn't start recording: ${it.message}" }
    }
    fun stop() {
        val r = recorder ?: return
        recorder = null
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        val f = file
        if (ok && f != null && f.exists()) onDone(f) else error = "That take was too short."
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) start() else error = "The microphone is needed to record." }
    DisposableEffect(Unit) { onDispose { recorder?.let { runCatching { it.stop() }; it.release() } } }
    LaunchedEffect(recorder) { while (recorder != null) { elapsed = System.currentTimeMillis() - started; delay(250) } }
    if (recorder == null) {
        SecondaryButton(label, Modifier.fillMaxWidth(), enabled = enabled) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    } else Row(verticalAlignment = Alignment.CenterVertically) {
        Badge("● REC ${fmtTime(elapsed / 1000.0)}", Bad); WGap(12)
        PrimaryButton("Stop and keep", Modifier.weight(1f)) { stop() }
    }
    error?.let { Hint(it, Bad) }
}

@Composable
fun EditVoiceTab(studio: Studio, p: Project, next: () -> Unit) {
    val scope = rememberCoroutineScope()
    val jobs by studio.jobs.state.collectAsState()
    val sync = jobs["${p.id}/${JobKind.sync}"]
    var title by remember(p.id) { mutableStateOf(p.title) }
    var script by remember(p.id) { mutableStateOf(p.script) }
    var busy by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(title, script) {
        delay(600)
        if (title != p.title || script != p.script) studio.store.update(p.id) { it.copy(title = title.ifBlank { "Untitled video" }, script = script) }
    }
    fun work(msg: String, block: suspend () -> Unit) {
        busy = msg
        scope.launch { runCatching { withContext(Dispatchers.Default) { block() } }.onFailure { busy = "Couldn't do that: ${it.message}" }.onSuccess { busy = null } }
    }

    Card(title = "Title") { OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true) }
    Card(title = "Script") {
        Hint("Write or paste your narration. Leave a blank line between paragraphs: you can record one paragraph at a time.")
        OutlinedTextField(script, { script = it }, Modifier.fillMaxWidth().heightIn(min = 200.dp), textStyle = MaterialTheme.typography.bodyLarge)
        Chips(Language.entries, p.language, { it.label }) { l -> studio.store.update(p.id) { it.copy(language = l) } }
    }

    val paragraphs = studio.voice.paragraphs(p.copy(script = script))
    val whole = p.edit.voice.any { it.paragraph < 0 }
    val importWhole = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Importing and tidying your recording…") {
            val (name, _) = studio.store.importAudio(p.id, uri)
            studio.voice.setWholeNarration(p.id, name)
        }
    }
    Card(title = "Your narration") {
        Hint("Record each paragraph here (redo any one as often as you like), or import one recording of the whole script.")
        paragraphs.forEachIndexed { i, para ->
            val pieces = p.edit.voice.filter { it.paragraph == i }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Raised).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${i + 1}. ${para.take(140)}${if (para.length > 140) "…" else ""}", style = MaterialTheme.typography.bodyMedium)
                if (pieces.isNotEmpty()) Hint("Recorded · ${fmtTime(pieces.sumOf { it.length })}", Good)
                TakeRecorder(if (pieces.isEmpty()) "Record paragraph ${i + 1}" else "Redo paragraph ${i + 1}", { studio.voice.newTakeFile(p.id) },
                    enabled = busy == null && !whole) { f ->
                    work("Tidying the take…") { studio.voice.addParagraphTake(p.id, i, "voice/${f.name}") }
                }
            }
        }
        if (whole) Hint("Using one imported recording for the whole script. Import a different one, or delete it to record by paragraph.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(if (whole) "Import a different recording" else "Import one recording", Modifier.weight(1f), enabled = busy == null) {
                importWhole.launch(arrayOf("audio/*", "video/*"))
            }
            if (p.edit.voice.isNotEmpty()) SecondaryButton("Delete narration", Modifier.weight(1f), enabled = busy == null) {
                studio.store.update(p.id) { it.copy(edit = it.edit.copy(voice = emptyList())) }
            }
        }
        busy?.let { Hint(it, if (it.startsWith("Couldn't")) Bad else TextLo) }
    }

    val vs = p.edit.voiceSettings
    Card(title = "Clean-up") {
        Text(if (vs.maxPause <= 0) "Keep every pause" else "Shorten pauses longer than ${"%.1f".format(vs.maxPause)} s", style = MaterialTheme.typography.bodyMedium)
        Slider(vs.maxPause.toFloat(), { v -> studio.store.update(p.id) { it.copy(edit = it.edit.copy(voiceSettings = it.edit.voiceSettings.copy(maxPause = (v * 10).toInt() / 10.0))) } },
            valueRange = 0f..1.5f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Reduce background noise and rumble", Modifier.weight(1f))
            Switch(vs.reduceNoise, { v -> studio.store.update(p.id) { it.copy(edit = it.edit.copy(voiceSettings = it.edit.voiceSettings.copy(reduceNoise = v))) } })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Even out the volume", Modifier.weight(1f))
            Switch(vs.normalise, { v -> studio.store.update(p.id) { it.copy(edit = it.edit.copy(voiceSettings = it.edit.voiceSettings.copy(normalise = v))) } })
        }
        if (p.edit.voice.isNotEmpty()) SecondaryButton("Apply the pause setting to all takes", Modifier.fillMaxWidth(), enabled = busy == null) {
            work("Shortening pauses…") { studio.voice.reshortenAll(p.id) }
        }
    }

    Card(title = "Build and sync") {
        if (p.edit.voice.isNotEmpty()) Hint("Narration: ${fmtTime(Voice.length(p.edit.voice))} in ${p.edit.voice.size} pieces")
        p.syncMethod?.takeIf { p.isSynced }?.let { Hint(it, if (it.startsWith("Matched")) Good else Coral) }
        JobBar(sync, onStop = { studio.jobs.cancel(p.id, JobKind.sync) }, onDismiss = { studio.jobs.clear(p.id, JobKind.sync) })
        PrimaryButton("Build narration and sync captions", Modifier.fillMaxWidth(),
            enabled = p.edit.voice.isNotEmpty() && script.isNotBlank() && sync?.running != true && busy == null) { studio.rebuildVoice(p.id) }
        Hint("Your shots follow the sentences, so after a re-record everything after it moves on its own.")
        if (p.isSynced && sync?.running != true) SecondaryButton("Next: find visuals", Modifier.fillMaxWidth()) { next() }
    }

    if (p.isSynced) Card(title = "Re-record one sentence") {
        Hint("Only that sentence is replaced; nothing else is rebuilt by hand.")
        val starts = buildList { add(0); p.words.forEachIndexed { i, w -> if (endsSentence(w.text) && i + 1 < p.words.size) add(i + 1) } }
        starts.forEachIndexed { k, s ->
            val e = (starts.getOrNull(k + 1) ?: p.words.size) - 1
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Raised).padding(10.dp)) {
                Text(p.words.subList(s, e + 1).joinToString(" ") { it.text }, style = MaterialTheme.typography.bodyMedium)
                Hint("${fmtTime(p.words[s].start)} – ${fmtTime(p.words[e].end)}")
                TakeRecorder("Re-record this sentence", { studio.voice.newTakeFile(p.id) }, enabled = busy == null && sync?.running != true) { f ->
                    work("Splicing it in…") { studio.voice.replaceSentence(p.id, s, e, "voice/${f.name}"); studio.rebuildVoice(p.id) }
                }
            }
        }
    }
}
