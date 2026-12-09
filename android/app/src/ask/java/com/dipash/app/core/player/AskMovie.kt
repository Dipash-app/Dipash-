package com.dipash.app.core.player

import com.dipash.app.core.player.DialogueIndex.Cue
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.common.StreamingCallback
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Ask the Movie, on the phone only: Google's Gemini Nano through ML Kit's Prompt API (the phone's AICore service).
 * Nothing here talks to a server; the model runs on the device. What it is given comes from [AskContext].
 *
 * Earlier chunks' summaries are kept per video (in memory, and in the app's cache folder, which Android may clear),
 * so asking again later in the film only summarises what's new. The model only works while an answer is being made.
 */
class AskMovie(private val cacheDir: File) {
    private var client: GenerativeModel? = null
    private fun model(): GenerativeModel = client ?: Generation.getClient().also { client = it }

    private val memory = HashMap<String, String>()
    private var loadedFor: String? = null
    private var tokenLimit: Int? = null

    /** An [AskStatus] value; UNAVAILABLE on phones and TVs without AICore or when anything goes wrong. */
    suspend fun status(): Int = try {
        when (model().checkStatus()) {
            FeatureStatus.AVAILABLE -> AskStatus.AVAILABLE
            FeatureStatus.DOWNLOADABLE -> AskStatus.DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> AskStatus.DOWNLOADING
            else -> AskStatus.UNAVAILABLE
        }
    } catch (_: Throwable) { AskStatus.UNAVAILABLE }

    /** Starts the one-time model download; only ever called when the user asks for it. */
    fun download(): Flow<AskDownload> = model().download().map { s ->
        when (s) {
            is DownloadStatus.DownloadCompleted -> AskDownload.Completed
            is DownloadStatus.DownloadFailed -> AskDownload.Failed(s.e)
            else -> AskDownload.Progress
        }
    }

    /**
     * Answers [question] from the dialogue seen by [nowMs]. [recentOnly]: only the last few minutes (quicker, for
     * "what just happened"). [onText] gets the answer as it's written (main thread).
     */
    suspend fun answer(videoKey: String, cues: List<Cue>, nowMs: Long, question: String, recentOnly: Boolean, onText: (String) -> Unit): String {
        val limit = tokenLimit ?: runCatching { model().getTokenLimit() }.getOrNull()?.takeIf { it > 500 }.also { tokenLimit = it } ?: AskContext.DEFAULT_TOKEN_LIMIT
        val (chunkChars, recentChars) = AskContext.sizesFor(limit)
        val plan = withContext(Dispatchers.Default) { AskContext.plan(cues, nowMs, chunkChars, recentChars) }
        if (plan.recent.isBlank() && plan.earlier.isEmpty()) return AskContext.UNKNOWN
        val summaries = ArrayList<String>()
        if (!recentOnly) {
            load(videoKey)
            plan.earlier.forEachIndexed { i, chunk ->
                currentCoroutineContext().ensureActive()
                val key = "$i:${hash(chunk)}"
                summaries += memory[key] ?: generate(AskContext.summaryPrompt(chunk), 200).also { memory[key] = it; save(videoKey) }
            }
        }
        var recent = plan.recent
        var prompt = AskContext.prompt(summaries, recent, question)
        // Too long for the model: merge the oldest summaries, then, if still too long, keep less recent dialogue.
        while (!AskContext.fits(prompt, limit) && summaries.size >= 2) {
            currentCoroutineContext().ensureActive()
            val merged = generate(AskContext.mergePrompt(summaries.take(2)), 220)
            summaries.removeAt(0); summaries[0] = merged
            prompt = AskContext.prompt(summaries, recent, question)
        }
        while (!AskContext.fits(prompt, limit) && recent.length > 400) {
            recent = recent.takeLast(recent.length * 3 / 4).substringAfter('\n')
            prompt = AskContext.prompt(summaries, recent, question)
        }
        return generate(prompt, 220, onText)
    }

    private suspend fun generate(prompt: String, maxTokens: Int, onText: ((String) -> Unit)? = null): String {
        val request = generateContentRequest(TextPart(prompt)) {
            temperature = 0.2f
            topK = 16
            maxOutputTokens = maxTokens
        }
        val sb = StringBuilder()
        val response = if (onText == null) model().generateContent(request)
        else model().generateContent(request, object : StreamingCallback {
            override fun onNewText(text: String) { sb.append(text); val s = sb.toString(); android.os.Handler(android.os.Looper.getMainLooper()).post { onText(s) } }
        })
        return response.candidates.firstOrNull()?.text?.trim()?.takeIf { it.isNotEmpty() } ?: sb.toString().trim()
    }

    /** Releases the model (the player is closing). */
    fun close() { runCatching { client?.close() }; client = null }

    // ---------- Summary cache ----------

    private fun file(videoKey: String) = File(cacheDir, "ask/${hash(videoKey)}.txt")

    private suspend fun load(videoKey: String) {
        if (loadedFor == videoKey) return
        memory.clear(); loadedFor = videoKey
        withContext(Dispatchers.IO) {
            runCatching {
                file(videoKey).takeIf { it.exists() }?.readLines()?.forEach { line ->
                    val k = line.substringBefore('\t'); val v = line.substringAfter('\t', "")
                    if (k.isNotEmpty() && v.isNotEmpty()) memory[k] = v.replace("\\n", "\n")
                }
            }
        }
    }

    private suspend fun save(videoKey: String) {
        val snapshot = memory.toMap()
        withContext(Dispatchers.IO) {
            runCatching {
                val f = file(videoKey); f.parentFile?.mkdirs()
                f.writeText(snapshot.entries.joinToString("\n") { "${it.key}\t${it.value.replace("\n", "\\n")}" })
            }
        }
    }

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    companion object {
        /** What to tell the viewer when the model couldn't answer. */
        fun message(e: Throwable): String = when ((e as? GenAiException)?.errorCode) {
            GenAiException.ErrorCode.BUSY -> "The on-device model is busy. Try again in a moment."
            GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> "The phone has paused the on-device model to save battery. Try again later."
            GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> "The on-device model only works while the app is on screen."
            GenAiException.ErrorCode.NOT_AVAILABLE, GenAiException.ErrorCode.FEATURE_NOT_FOUND -> "The on-device model isn't ready on this phone."
            else -> "Couldn't work out an answer on this phone."
        }
    }
}
