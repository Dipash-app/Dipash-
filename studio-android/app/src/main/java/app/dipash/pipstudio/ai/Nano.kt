package app.dipash.pipstudio.ai

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the on-phone AI can do right now. */
enum class AiState(val label: String) {
    Checking("Checking…"),
    Ready("Ready, works offline"),
    NeedsDownload("Needs a one-time download (Wi-Fi)"),
    Downloading("Downloading…"),
    Unavailable("Not available on this phone"),
}

/**
 * Gemini Nano through ML Kit's Prompt API. Runs entirely on the phone (Android's AICore); nothing is sent anywhere.
 * One request at a time.
 */
object Nano {
    private var model: GenerativeModel? = null
    private val lock = Mutex()
    private var systemPrompts: Boolean? = null

    private fun client(): GenerativeModel = model ?: Generation.getClient().also { model = it }

    suspend fun state(): AiState = runCatching {
        when (client().checkStatus()) {
            FeatureStatus.AVAILABLE -> AiState.Ready
            FeatureStatus.DOWNLOADABLE -> AiState.NeedsDownload
            FeatureStatus.DOWNLOADING -> AiState.Downloading
            else -> AiState.Unavailable
        }
    }.getOrDefault(AiState.Unavailable)

    /** Starts (or follows) the model download that Android manages. */
    fun download(): Flow<DownloadStatus> = client().download()

    suspend fun modelName(): String? = runCatching { client().getBaseModelName() }.getOrNull()

    /** One answer from the model. */
    suspend fun generate(system: String, prompt: String, maxTokens: Int = 200): String = lock.withLock {
        val m = client()
        val sys = systemPrompts ?: runCatching { m.isSystemPromptAvailable() }.getOrDefault(false).also { systemPrompts = it }
        val request = if (sys) {
            generateContentRequest(SystemInstruction(system), TextPart(prompt)) { temperature = 0.2f; topK = 16; maxOutputTokens = maxTokens }
        } else {
            generateContentRequest(TextPart(system + "\n\n" + prompt)) { temperature = 0.2f; topK = 16; maxOutputTokens = maxTokens }
        }
        try {
            m.generateContent(request).candidates.firstOrNull()?.text ?: ""
        } catch (e: GenAiException) {
            throw IllegalStateException("The on-phone AI couldn't answer (${e.errorCode}): ${e.message}", e)
        }
    }

    fun close() { model?.close(); model = null }
}
