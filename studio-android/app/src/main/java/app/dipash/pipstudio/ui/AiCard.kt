package app.dipash.pipstudio.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.ai.AiState
import app.dipash.pipstudio.ai.Nano
import com.google.mlkit.genai.common.DownloadStatus
import kotlinx.coroutines.launch

/** The on-phone AI's state, with the one-time download when the phone needs it. Returns the current state. */
@Composable
fun rememberAiState(): AiState {
    var state by remember { mutableStateOf(AiState.Checking) }
    LaunchedEffect(Unit) { state = Nano.state() }
    return state
}

@Composable
fun AiStatus(onState: (AiState) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(AiState.Checking) }
    var progress by remember { mutableStateOf<String?>(null) }
    var model by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { state = Nano.state(); onState(state); if (state == AiState.Ready) model = Nano.modelName() }
    Text("On-phone AI (Gemini Nano): ${state.label}", style = MaterialTheme.typography.bodyMedium,
        color = when (state) { AiState.Ready -> Good; AiState.Unavailable -> Coral; else -> TextHi })
    model?.let { Hint("Model: $it") }
    when (state) {
        AiState.NeedsDownload, AiState.Downloading -> {
            progress?.let { Hint(it) }
            SecondaryButton(if (state == AiState.Downloading) "Show download progress" else "Download it now (once, Wi-Fi)", Modifier.fillMaxWidth()) {
                scope.launch {
                    runCatching {
                        Nano.download().collect { s ->
                            progress = when (s) {
                                is DownloadStatus.DownloadStarted -> "Download started…"
                                is DownloadStatus.DownloadProgress -> "Downloaded ${s.totalBytesDownloaded / 1_000_000} MB…"
                                is DownloadStatus.DownloadCompleted -> "Downloaded."
                                is DownloadStatus.DownloadFailed -> "Download failed: ${s.e.message}"
                                else -> progress
                            }
                        }
                        state = Nano.state(); onState(state)
                    }.onFailure { progress = "Download failed: ${it.message}" }
                }
            }
        }
        AiState.Unavailable -> Hint("Google offers Gemini Nano to apps only on some phones (such as the Galaxy S25 and Pixel 9); " +
            "this phone isn't one of them. Use Gemma below instead: it runs offline on the phone too.")
        else -> {}
    }
}

/** Which engine plans scenes, for the Scenes tab. */
@Composable
fun rememberEngine(refresh: Int = 0): app.dipash.pipstudio.ai.AiEngine? {
    val context = androidx.compose.ui.platform.LocalContext.current
    var engine by remember { mutableStateOf<app.dipash.pipstudio.ai.AiEngine?>(null) }
    LaunchedEffect(refresh) { engine = app.dipash.pipstudio.ai.Brains.engine(context) }
    return engine
}

/** Settings: install a Gemma model file, test it, remove it. */
@Composable
fun GemmaSetup() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var file by remember { mutableStateOf(app.dipash.pipstudio.ai.Gemma.modelFile(context)) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            status = runCatching {
                app.dipash.pipstudio.ai.Gemma.install(context, uri) { done, total ->
                    status = "Copying… ${done / 1_000_000} MB" + if (total > 0) " of ${total / 1_000_000} MB" else ""
                }
                file = app.dipash.pipstudio.ai.Gemma.modelFile(context)
                "Model added. Press Test it."
            }.getOrElse { it.message }
            busy = false
        }
    }
    Text("Gemma (open AI model, from a file)", style = MaterialTheme.typography.titleMedium)
    if (file == null) {
        Hint("For phones where Gemini Nano isn't offered to apps (like the Galaxy S24). One-time setup on the phone:")
        Text("1. In Chrome, open huggingface.co/litert-community and sign in (free).\n" +
            "2. Open a Gemma 3 1B IT model, accept Google's Gemma licence, and download a file ending in .task " +
            "(the int4 one, about 500–600 MB). For better plans on a strong phone, Gemma 3n E2B (about 3 GB) should also work.\n" +
            "3. Come back here and choose that file.", style = MaterialTheme.typography.bodyMedium)
    } else {
        Text("Installed: ${file!!.name} (${file!!.length() / 1_000_000} MB)", style = MaterialTheme.typography.bodyMedium, color = Good)
        app.dipash.pipstudio.ai.Gemma.backend?.let { Hint("Running on the phone's $it") }
    }
    status?.let { Hint(it) }
    SecondaryButton(if (file == null) "Choose the model file" else "Choose a different model file", Modifier.fillMaxWidth(), enabled = !busy) {
        pick.launch(arrayOf("*/*"))
    }
    if (file != null) {
        SecondaryButton("Test it", Modifier.fillMaxWidth(), enabled = !busy) {
            busy = true; status = "Thinking… (the first answer loads the model, which can take a minute)"
            scope.launch {
                val t0 = System.currentTimeMillis()
                status = runCatching {
                    val base = app.dipash.pipstudio.model.Scene("t", 0.0, 4.0, "But if anyone else tickles you, you burst out laughing.")
                    val cast = app.dipash.pipstudio.model.BUILT_IN_CHARACTERS.take(1)
                    val answer = app.dipash.pipstudio.ai.Gemma.generate(context, app.dipash.pipstudio.ai.SceneForm.SCENE_SYSTEM,
                        app.dipash.pipstudio.ai.SceneForm.scenePrompt(base.text, "", "", "", "", cast, "Pip"))
                    val parsed = app.dipash.pipstudio.ai.SceneForm.parseScene(answer, base, cast, "pip")
                    val secs = (System.currentTimeMillis() - t0) / 1000
                    val who = parsed.scene.cast.joinToString(", ") { m ->
                        val n = (cast + parsed.newCharacters).firstOrNull { it.id == m.characterId }?.name ?: m.characterId
                        "$n ${m.action}" + (m.target?.let { " → " + ((cast + parsed.newCharacters).firstOrNull { c -> c.id == it }?.name ?: it) } ?: "")
                    }
                    if (parsed.understood) "Works ($secs s): $who" else "It answered in $secs s, but not in the needed format:\n${answer.take(300)}"
                }.getOrElse { "Couldn't run the model: ${it.message}" }
                busy = false
            }
        }
        SecondaryButton("Remove the model (frees ${file!!.length() / 1_000_000} MB)", Modifier.fillMaxWidth(), enabled = !busy) {
            app.dipash.pipstudio.ai.Gemma.remove(context); file = null; status = null
        }
    }
}

/** Settings: the free media library keys, stored encrypted on the phone. */
@Composable
fun MediaKeys(studio: app.dipash.pipstudio.Studio) {
    val scope = rememberCoroutineScope()
    data class K(val id: String, val name: String, val where: String)
    val keys = listOf(
        K(app.dipash.pipstudio.edit.Secrets.PEXELS, "Pexels", "pexels.com/api → sign in → Your API key (free, about 200 searches an hour)"),
        K(app.dipash.pipstudio.edit.Secrets.PIXABAY, "Pixabay", "pixabay.com/api/docs → sign in → your key is shown on that page (free)"),
        K(app.dipash.pipstudio.edit.Secrets.UNSPLASH, "Unsplash", "unsplash.com/developers → Your apps → New application → Access Key (free, 50 searches an hour)"),
    )
    Hint("Free keys let the visual hunter search these libraries. They're stored encrypted on this phone and only sent to their own service. " +
        "Any one key is enough. Wikimedia Commons needs no key. Unsplash has photos only (no video clips) and its free limit is " +
        "50 searches an hour; the hunter uses one search per shot and keeps finished shots if the limit is reached.")
    keys.forEach { k ->
        var value by remember { mutableStateOf("") }
        var has by remember { mutableStateOf(studio.secrets.has(k.id)) }
        var status by remember { mutableStateOf<String?>(null) }
        Text(k.name + if (has) " · key saved" else "", style = MaterialTheme.typography.titleMedium, color = if (has) Good else TextHi)
        Hint("Get one: ${k.where}")
        androidx.compose.material3.OutlinedTextField(value, { value = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(if (has) "Paste a new key to replace it" else "Paste your ${k.name} key") },
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Save", Modifier.weight(1f), enabled = value.length >= 8) { studio.secrets.set(k.id, value); value = ""; has = true; status = null }
            SecondaryButton("Test", Modifier.weight(1f), enabled = has) {
                status = "Testing…"
                scope.launch {
                    status = runCatching {
                        val src = when (k.id) { app.dipash.pipstudio.edit.Secrets.PEXELS -> studio.hunter.pexels
                            app.dipash.pipstudio.edit.Secrets.PIXABAY -> studio.hunter.pixabay; else -> studio.hunter.unsplash }
                        val n = src.search("ocean waves", app.dipash.pipstudio.edit.AssetKind.image, 3).size
                        if (n > 0) "Works: found $n photos." else "The key works but nothing came back."
                    }.getOrElse { "Didn't work: ${it.message}" }
                }
            }
            if (has) SecondaryButton("Remove", Modifier.weight(1f)) { studio.secrets.set(k.id, null); has = false; status = null }
        }
        status?.let { Hint(it, if (it.startsWith("Works")) Good else if (it.startsWith("Didn't")) Bad else TextLo) }
    }
}
