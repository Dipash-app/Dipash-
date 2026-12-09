package com.dipash.app.core.player

import com.dipash.app.core.player.DialogueIndex.Cue

/**
 * Ask the Movie: what the on-device model is given. Spoiler-proof by construction: only lines that have started by
 * now are ever used. Long films are split into chunks on line boundaries; earlier chunks are summarised (and the
 * summaries kept), the last few minutes go in as they are. Pure Kotlin, tested on its own (DialogueTest).
 */
object AskContext {
    const val CHUNK_CHARS = 5_000
    const val RECENT_CHARS = 3_500
    /** Gemini Nano's input limit when the API doesn't say, and a cautious characters-per-token rate. */
    const val DEFAULT_TOKEN_LIMIT = 4_000
    const val CHARS_PER_TOKEN = 3.5
    /** Kept free for the answer itself and the model's own framing. */
    const val ANSWER_TOKENS = 300

    const val SUMMARY_PROMPT = "Summarise this film dialogue in 3–5 sentences: who appears, what happens. Use only the text."
    const val UNKNOWN = "The dialogue so far doesn't say."

    val INSTRUCTIONS = """
        You answer questions about a film the viewer is watching, using only the dialogue given below (what has been said up to now).
        Answer only from the given dialogue. If it doesn't tell you, say "$UNKNOWN"
        Never guess about later events. Keep the answer under 120 words. Use names exactly as they appear in the dialogue.
    """.trimIndent()

    /** Lines that have started by [nowMs], in time order. Nothing later is ever used. */
    fun before(cues: List<Cue>, nowMs: Long): List<Cue> = cues.filter { it.startMs <= nowMs }.sortedBy { it.startMs }

    /** One line per cue. */
    fun text(cues: List<Cue>): String = cues.joinToString("\n") { it.text }

    /**
     * Groups lines into chunks of at most [maxChars], never splitting a line (one line longer than that is cut).
     * Greedy from the start, so earlier chunks stay the same as more of the film is seen.
     */
    fun chunks(cues: List<Cue>, maxChars: Int = CHUNK_CHARS): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (c in cues) {
            val t = c.text.take(maxChars)
            if (sb.isNotEmpty() && sb.length + 1 + t.length > maxChars) { out += sb.toString(); sb.setLength(0) }
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(t)
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out
    }

    /** How many lines at the end fit in [maxChars] (at least the last one, cut if it must be). */
    fun recentCount(cues: List<Cue>, maxChars: Int = RECENT_CHARS): Int {
        var total = 0
        var n = 0
        for (c in cues.asReversed()) {
            val add = c.text.length + if (n > 0) 1 else 0
            if (n > 0 && total + add > maxChars) break
            total += add; n++
        }
        return n
    }

    /** The last few minutes of dialogue, up to [maxChars]. */
    fun recent(cues: List<Cue>, maxChars: Int = RECENT_CHARS): String = text(cues.takeLast(recentCount(cues, maxChars))).takeLast(maxChars)

    /** What to send: [earlier] chunks to be summarised (in order), and the [recent] dialogue as it is. */
    data class Plan(val earlier: List<String>, val recent: String)

    /** Splits what has been seen by [nowMs] into earlier chunks and the recent window. */
    fun plan(cues: List<Cue>, nowMs: Long, chunkChars: Int = CHUNK_CHARS, recentChars: Int = RECENT_CHARS): Plan {
        val seen = before(cues, nowMs)
        val n = recentCount(seen, recentChars)
        return Plan(chunks(seen.dropLast(n), chunkChars), recent(seen, recentChars))
    }

    /** The full prompt: instructions, summaries of what came earlier, the recent dialogue, then the question. */
    fun prompt(summaries: List<String>, recent: String, question: String): String = buildString {
        append(INSTRUCTIONS)
        if (summaries.isNotEmpty()) {
            append("\n\nWhat happened earlier (summaries, in order):\n")
            summaries.forEachIndexed { i, s -> append(i + 1).append(". ").append(s.trim()).append('\n') }
        }
        append("\nThe most recent dialogue:\n").append(recent.ifBlank { "(none yet)" })
        append("\n\nQuestion: ").append(question.trim())
    }

    /** The prompt that summarises one chunk of dialogue. */
    fun summaryPrompt(chunk: String): String = "$SUMMARY_PROMPT\n\n$chunk"

    /** The prompt that merges several summaries into one (when there are too many to fit). */
    fun mergePrompt(summaries: List<String>): String = "$SUMMARY_PROMPT\n\n" + summaries.joinToString("\n\n") { it.trim() }

    fun tokens(text: String): Int = Math.ceil(text.length / CHARS_PER_TOKEN).toInt()

    /** Characters that fit in the model's input, leaving room for the answer. */
    fun budgetChars(tokenLimit: Int): Int = ((tokenLimit - ANSWER_TOKENS).coerceAtLeast(500) * CHARS_PER_TOKEN).toInt()

    fun fits(prompt: String, tokenLimit: Int): Boolean = prompt.length <= budgetChars(tokenLimit)

    /** Chunk and recent sizes for a model whose input is smaller than usual (both shrink together). */
    fun sizesFor(tokenLimit: Int): Pair<Int, Int> {
        val budget = budgetChars(tokenLimit)
        val scale = (budget / (CHUNK_CHARS + 1_000.0)).coerceAtMost(1.0)
        return (CHUNK_CHARS * scale).toInt().coerceAtLeast(800) to (RECENT_CHARS * scale).toInt().coerceAtLeast(500)
    }
}
