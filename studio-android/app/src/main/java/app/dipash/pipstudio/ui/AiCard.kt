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
        AiState.Unavailable -> Hint("This phone doesn't offer Gemini Nano to apps right now, so scenes use the built-in planner " +
            "(it still brings in people from the script and acts out tickles, hugs and so on). On a Galaxy S24 this usually needs the " +
            "latest system update and the \"AICore\" app updated from the Play Store.")
        else -> {}
    }
}
