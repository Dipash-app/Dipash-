package app.dipash.pipstudio.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Open models (Gemma) run on the phone with Google's MediaPipe LLM Inference, from a model file the owner downloaded
 * themselves (the licence has to be accepted by them). Fully offline. The file is copied into the app's private
 * storage once.
 */
object Gemma {
    private var engine: LlmInference? = null
    private var engineFile: String? = null
    private val lock = Mutex()
    /** Which processor the model ended up on ("GPU" or "CPU"), for Settings. */
    var backend: String? = null; private set

    private fun dir(context: Context) = File(context.filesDir, "models").apply { mkdirs() }

    /** The installed model file, if any. */
    fun modelFile(context: Context): File? = dir(context).listFiles()?.firstOrNull { it.isFile && !it.name.endsWith(".part") }

    /** Copy the chosen model file in, reporting bytes copied. Replaces any earlier model. */
    suspend fun install(context: Context, uri: Uri, progress: (Long, Long) -> Unit): File = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        var name = "model.task"
        var size = -1L
        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) { c.getString(0)?.let { name = it }; if (!c.isNull(1)) size = c.getLong(1) }
        }
        val lower = name.lowercase()
        require(lower.endsWith(".task") || lower.endsWith(".bin") || lower.endsWith(".litertlm")) {
            "That doesn't look like a model file. Choose the file ending in .task."
        }
        val free = context.filesDir.usableSpace
        if (size > 0 && size + 200_000_000L > free) error("Not enough space: the model needs ${size / 1_000_000} MB, the phone has ${free / 1_000_000} MB free.")
        close()
        val d = dir(context)
        val part = File(d, "$name.part")
        cr.openInputStream(uri)!!.use { input ->
            part.outputStream().use { out ->
                val buf = ByteArray(1 shl 20)
                var total = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); total += n
                    progress(total, size)
                }
            }
        }
        d.listFiles()?.filter { it != part }?.forEach { it.delete() }
        val target = File(d, name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        part.renameTo(target)
        target
    }

    fun remove(context: Context) { close(); dir(context).listFiles()?.forEach { it.delete() } }

    private fun open(context: Context): LlmInference {
        val file = modelFile(context) ?: error("No model file chosen yet. Add one in Settings › AI scene director.")
        engine?.takeIf { engineFile == file.absolutePath }?.let { return it }
        close()
        fun build(b: LlmInference.Backend) = LlmInference.createFromOptions(context,
            LlmInference.LlmInferenceOptions.builder().setModelPath(file.absolutePath).setMaxTokens(2048).setMaxTopK(40)
                .setPreferredBackend(b).build())
        // the phone's GPU is much faster; some model files only run on the CPU
        val e = runCatching { build(LlmInference.Backend.GPU).also { backend = "GPU" } }
            .getOrElse { runCatching { build(LlmInference.Backend.CPU).also { backend = "CPU" } }
                .getOrElse { err -> throw IllegalStateException("The model file couldn't be opened: ${err.message}", err) } }
        engine = e; engineFile = file.absolutePath
        return e
    }

    /** One answer. The system text goes first in the same turn (small open models have no separate system role). */
    suspend fun generate(context: Context, system: String, prompt: String): String = lock.withLock {
        withContext(Dispatchers.Default) {
            val e = open(context)
            val opts = LlmInferenceSession.LlmInferenceSessionOptions.builder().setTemperature(0.2f).setTopK(16).setTopP(0.9f).build()
            LlmInferenceSession.createFromOptions(e, opts).use { s ->
                s.addQueryChunk("$system\n\n$prompt")
                s.generateResponse()
            }
        }
    }

    fun close() { runCatching { engine?.close() }; engine = null; engineFile = null }
}

/** Which engine the director uses, and whether it's ready. */
data class AiEngine(val name: String, val ready: Boolean, val detail: String)

object Brains {
    /** Gemini Nano when the phone offers it to apps, otherwise Gemma from a model file. */
    suspend fun engine(context: Context): AiEngine {
        val nano = Nano.state()
        if (nano == AiState.Ready) return AiEngine("Gemini Nano", true, "Built into this phone, works offline")
        val file = Gemma.modelFile(context)
        if (file != null) return AiEngine("Gemma", true, "${file.name} (${file.length() / 1_000_000} MB), works offline")
        return when (nano) {
            AiState.NeedsDownload, AiState.Downloading -> AiEngine("Gemini Nano", false, nano.label)
            else -> AiEngine("none", false, "Gemini Nano isn't offered on this phone. Add a Gemma model file in Settings.")
        }
    }

    suspend fun generate(context: Context, system: String, prompt: String, maxTokens: Int): String =
        if (Nano.state() == AiState.Ready) Nano.generate(system, prompt, maxTokens)
        else Gemma.generate(context, system, prompt)
}
