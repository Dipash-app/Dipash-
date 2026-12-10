package app.dipash.pipstudio.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * Reads the script aloud with the phone's own text-to-speech engine, into files (nothing is played), to make the
 * reference track the aligner compares the owner's recording against.
 *
 * Sentence mode: each sentence is spoken in one go and the engine reports where every word starts
 * (onRangeStart). Engines that don't report that fall back to word mode: each word spoken separately and joined
 * with short pauses, like the web studio's aligner.
 */
class ReferenceVoice private constructor(private val tts: TextToSpeech, private val dir: File) {

    private val waiting = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val ranges = ConcurrentHashMap<String, MutableList<IntArray>>()

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {}
            override fun onDone(utteranceId: String) { waiting.remove(utteranceId)?.complete(Unit) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) { waiting.remove(utteranceId)?.completeExceptionally(IllegalStateException("speech failed")) }
            override fun onError(utteranceId: String, errorCode: Int) {
                waiting.remove(utteranceId)?.completeExceptionally(IllegalStateException("speech failed ($errorCode)"))
            }
            override fun onRangeStart(utteranceId: String, start: Int, end: Int, frame: Int) {
                ranges.getOrPut(utteranceId) { java.util.Collections.synchronizedList(mutableListOf()) }.add(intArrayOf(start, end, frame))
            }
        })
    }

    fun close() { runCatching { tts.shutdown() } }

    /** Speak [text] into a WAV file and return it as 16 kHz mono, plus the engine's word ranges. */
    private suspend fun synth(text: String, id: String): Pair<FloatArray, List<IntArray>> {
        val file = File(dir, "$id.wav")
        val done = CompletableDeferred<Unit>()
        waiting[id] = done
        ranges.remove(id)
        val r = tts.synthesizeToFile(text, Bundle(), file, id)
        if (r != TextToSpeech.SUCCESS) { waiting.remove(id); error("The voice engine refused the text.") }
        withTimeout(120_000) { done.await() }
        val wav = readWav(file)
        file.delete()
        val scale = AudioDecoder.ANALYSIS_RATE.toDouble() / wav.rate
        val mapped = (ranges.remove(id) ?: emptyList<IntArray>()).map { intArrayOf(it[0], it[1], (it[2] * scale).toInt()) }
        val audio = if (wav.rate == AudioDecoder.ANALYSIS_RATE) wav.samples else Resampler(wav.rate, AudioDecoder.ANALYSIS_RATE).resampleAll(wav.samples)
        return audio to mapped
    }

    /**
     * Build the reference reading of [words] (the script's spoken words, punctuation kept) at [rate]
     * (1.0 = the engine's normal speed). [progress] gets 0..1.
     */
    suspend fun build(words: List<String>, rate: Float, progress: (Float) -> Unit = {}): Reference {
        tts.setSpeechRate(rate)
        val out = FloatBuilder()
        val bounds = ArrayList<IntRange>(words.size)
        val chunks = sentenceChunks(words)
        var wordMode = false
        var n = 0
        for ((ci, chunk) in chunks.withIndex()) {
            progress(ci.toFloat() / chunks.size)
            val texts = chunk.map { words[it] }
            var placed = false
            if (!wordMode) {
                val text = texts.joinToString(" ")
                val (audio, rs) = synth(text, "s${n++}")
                // character offset of every word in the sentence text
                val offsets = IntArray(texts.size)
                var p = 0
                texts.forEachIndexed { i, t -> offsets[i] = p; p += t.length + 1 }
                val startFrame = IntArray(texts.size) { -1 }
                for (r in rs) {
                    val wi = offsets.indexOfLast { it <= r[0] }
                    if (wi >= 0 && startFrame[wi] < 0) startFrame[wi] = r[2]
                }
                val found = startFrame.count { it >= 0 }
                if (found >= max(1, (texts.size * 0.6).toInt()) && startFrame[0] >= 0) {
                    fillGaps(startFrame, texts, audio.size)
                    val voiced = clipVoiced(audio)
                    // cut the leading silence the engine puts before the first word
                    val lead = min(startFrame[0], voiced.first).coerceAtLeast(0)
                    val base = out.size
                    for (k in lead until audio.size) out.add(audio[k])
                    for (i in texts.indices) {
                        val s = startFrame[i] - lead
                        val e = (if (i + 1 < texts.size) startFrame[i + 1] - lead else voiced.last - lead).coerceAtLeast(s + 160)
                        bounds += (base + s) until (base + e)
                    }
                    out.addSilence((0.25 * AudioDecoder.ANALYSIS_RATE).toInt())
                    placed = true
                } else if (ci == 0) {
                    wordMode = true // this engine doesn't report word positions
                }
            }
            if (!placed) {
                for (t in texts) {
                    val (audio, _) = synth(stripPunct(t).ifEmpty { t }, "w${n++}")
                    val clip = trimSilence(audio)
                    bounds += out.size until (out.size + clip.size)
                    out.addAll(clip)
                    out.addSilence((Aligner.pauseAfter(t) * AudioDecoder.ANALYSIS_RATE).toInt())
                }
            }
        }
        progress(1f)
        return Reference(out.toArray(), bounds)
    }

    companion object {
        /** Start the engine for [language] ("en-US", "hi-IN"). Returns null with a reason when it can't. */
        suspend fun open(context: Context, language: String): Result<ReferenceVoice> {
            val ready = CompletableDeferred<Int>()
            val tts = TextToSpeech(context.applicationContext) { ready.complete(it) }
            // the first start of an engine can take a while on slow phones
            val status = runCatching { withTimeout(60_000) { ready.await() } }.getOrNull()
            if (status != TextToSpeech.SUCCESS) {
                val engines = tts.engines.size
                tts.shutdown()
                return Result.failure(IllegalStateException(when {
                    engines == 0 -> "No text-to-speech engine is installed."
                    status == null -> "The phone's voice engine didn't start in time."
                    else -> "The phone's voice engine couldn't start."
                }))
            }
            val locale = Locale.forLanguageTag(language)
            val avail = tts.isLanguageAvailable(locale)
            if (avail < TextToSpeech.LANG_AVAILABLE) {
                tts.shutdown()
                return Result.failure(IllegalStateException("The phone's voice engine has no ${locale.displayLanguage} voice."))
            }
            tts.language = locale
            // an offline voice if there is one, so syncing works without internet
            // prefer a voice that's already installed, for this exact country, that works offline
            val installed = tts.voices.orEmpty().filter {
                it.locale.language == locale.language && !it.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
            }
            (installed.filter { it.locale.country == locale.country }.ifEmpty { installed })
                .maxByOrNull { it.quality }?.let { tts.voice = it }
            val dir = File(context.cacheDir, "tts").apply { mkdirs() }
            return Result.success(ReferenceVoice(tts, dir))
        }

        fun stripPunct(w: String) = w.trim { it in ".,!?;:\"'()[]{}…—–-“”‘’।" }

        /** Groups of word indices, split at sentence ends, at most 40 words each. */
        fun sentenceChunks(words: List<String>): List<List<Int>> {
            val out = mutableListOf<List<Int>>()
            var cur = mutableListOf<Int>()
            words.forEachIndexed { i, w ->
                cur += i
                if (app.dipash.pipstudio.core.endsSentence(w) || cur.size >= 40) { out += cur; cur = mutableListOf() }
            }
            if (cur.isNotEmpty()) out += cur
            return out
        }

        /** Words the engine didn't report get a start shared out by letter count between their neighbours. */
        fun fillGaps(start: IntArray, texts: List<String>, total: Int) {
            var i = 0
            while (i < start.size) {
                if (start[i] >= 0) { i++; continue }
                val a = i - 1
                var b = i
                while (b < start.size && start[b] < 0) b++
                val from = start[a]
                val to = if (b < start.size) start[b] else total
                val weights = (a until b).map { texts[it].length + 1 }
                val sum = weights.sum().toDouble()
                var acc = 0.0
                for (k in a + 1 until b) { acc += weights[k - a - 1]; start[k] = from + ((to - from) * acc / sum).toInt() }
                i = b
            }
        }

        /** Sample range that holds speech (first to last loud frame). */
        private fun clipVoiced(audio: FloatArray): IntRange {
            val rms = Features.rms(audio)
            val peak = rms.maxOrNull() ?: 0f
            val thr = peak * 0.03f
            val f = rms.indexOfFirst { it > thr }.coerceAtLeast(0)
            val l = rms.indexOfLast { it > thr }.coerceAtLeast(f)
            return (f * HOP) until min(audio.size, (l + 1) * HOP)
        }
    }
}

class Wav(val samples: FloatArray, val rate: Int)

/** Minimal WAV reader for the engine's output (16-bit PCM, any rate, mono or stereo). */
fun readWav(file: File): Wav {
    val bytes = file.readBytes()
    val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    require(bytes.size >= 12 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE") { "not a WAV file" }
    var pos = 12
    var rate = 22050; var channels = 1; var bits = 16
    while (pos + 8 <= bytes.size) {
        val id = String(bytes, pos, 4)
        var size = bb.getInt(pos + 4)
        val body = pos + 8
        if (size < 0 || body + size > bytes.size) size = bytes.size - body // engines sometimes leave the size unset
        if (id == "fmt ") {
            channels = bb.getShort(body + 2).toInt()
            rate = bb.getInt(body + 4)
            bits = bb.getShort(body + 14).toInt()
        } else if (id == "data") {
            require(bits == 16) { "unsupported WAV ($bits-bit)" }
            val frames = size / (2 * channels)
            val out = FloatArray(frames)
            for (f in 0 until frames) {
                var s = 0f
                for (c in 0 until channels) s += bb.getShort(body + (f * channels + c) * 2)
                out[f] = s / (channels * 32768f)
            }
            return Wav(out, rate)
        }
        pos = body + size + (size and 1)
    }
    return Wav(FloatArray(0), rate)
}
