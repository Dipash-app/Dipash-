package app.dipash.pipstudio.core

import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.MouthCue
import app.dipash.pipstudio.model.Viseme
import app.dipash.pipstudio.model.Word
import kotlin.math.max
import kotlin.math.roundToLong

/** A script word before its timing is known. */
data class ScriptWord(var text: String, val speaker: String, val line: Int, val paragraph: Int)

/** Stage directions in (round) or [square] brackets: never spoken, never captioned. */
data class Direction(val atWord: Int, val text: String)

data class ParsedScript(val words: List<ScriptWord>, val directions: List<Direction>)

/** Find the character a "NAME:" prefix means: full name, id, or any single word of the name. */
fun matchSpeaker(label: String, characters: List<Character>): String? {
    val l = label.trim().lowercase()
    if (l.isEmpty()) return null
    if (l == "narrator" || l == "narration" || l == "vo") return "narrator"
    characters.firstOrNull { it.name.lowercase() == l || it.id == l }?.let { return it.id }
    characters.firstOrNull { l in it.name.lowercase().split(Regex("\\s+")) }?.let { return it.id }
    return null
}

private val LEAD_DIRECTIONS = Regex("^((?:\\s*(?:\\([^)]*\\)|\\[[^\\]]*\\]))+)\\s*(.*)$")
private val SPEAKER = Regex("^([A-Za-z\\u0900-\\u097F][\\w\\u0900-\\u097F .'-]{0,30}):\\s*(.*)$")
private val DASH = Regex("^[-–—]\\s*")
private val DIRECTION = Regex("\\(([^)]*)\\)|\\[([^\\]]*)\\]")
private val HAS_LETTER = Regex("[\\p{L}\\p{N}]")

/**
 * Parse a script.
 *   Pip: Hello there!            -> spoken by Pip
 *   Professor Max: Good question -> spoken by Max
 *   Plain lines                  -> spoken by the narrator setting
 *   - more                       -> continues the previous speaker
 *   (Pip waves) / [park]         -> directions for the planner, not spoken
 */
fun parseScript(script: String, characters: List<Character>, narrator: String): ParsedScript {
    val words = mutableListOf<ScriptWord>()
    val directions = mutableListOf<Direction>()
    var paragraph = 0
    var lastSpeaker = narrator
    script.replace(Regex("\\r\\n?"), "\n").split("\n").forEachIndexed { lineNo, raw ->
        var line = raw.trim()
        if (line.isEmpty()) { paragraph++; return@forEachIndexed }
        var speaker = narrator
        var lead = ""
        LEAD_DIRECTIONS.find(line)?.let { m ->
            if (m.groupValues[2].isNotEmpty()) { lead = m.groupValues[1] + " "; line = m.groupValues[2] }
        }
        val sm = SPEAKER.find(line)
        if (sm != null) {
            val who = matchSpeaker(sm.groupValues[1], characters)
            if (who != null) { speaker = who; line = sm.groupValues[2] }
        } else if (DASH.containsMatchIn(line)) {
            speaker = lastSpeaker
            line = line.replace(DASH, "")
        }
        lastSpeaker = speaker
        line = lead + line
        val rest = StringBuilder()
        var idx = 0
        for (m in DIRECTION.findAll(line)) {
            val inner = m.groups[1]?.value ?: m.groups[2]?.value ?: ""
            rest.append(line, idx, m.range.first).append(" \u0000").append(inner.replace(Regex("\\s+"), "\u0001")).append(' ')
            idx = m.range.last + 1
        }
        rest.append(line.substring(idx))
        for (tok in rest.split(Regex("\\s+"))) {
            if (tok.isEmpty()) continue
            if (tok.startsWith("\u0000")) {
                directions += Direction(words.size, tok.substring(1).replace('\u0001', ' ').trim())
                continue
            }
            if (!HAS_LETTER.containsMatchIn(tok)) {
                words.lastOrNull()?.let { it.text += " $tok" }
                continue
            }
            words += ScriptWord(tok, speaker, lineNo, paragraph)
        }
    }
    return ParsedScript(words, directions)
}

/* ------------------------------- captions --------------------------------- */

data class CaptionLine(val words: List<Word>, val start: Double, var end: Double, val text: String, val speaker: String)

private val END_SENTENCE = Regex("[.!?।…][\"'”’)]*$")
private val END_CLAUSE = Regex("[,;:—–][\"'”’)]*$")
fun endsSentence(t: String) = END_SENTENCE.containsMatchIn(t)
fun endsClause(t: String) = END_CLAUSE.containsMatchIn(t)

/** Group words into caption lines: break at sentence ends, speaker changes, long pauses, or when too long. */
fun captionLines(words: List<Word>, maxChars: Int = 38, maxWords: Int = 7): List<CaptionLine> {
    val lines = mutableListOf<CaptionLine>()
    var cur = mutableListOf<Word>()
    fun flush() {
        if (cur.isEmpty()) return
        lines += CaptionLine(cur, cur.first().start, cur.last().end, cur.joinToString(" ") { it.text }, cur.first().speaker)
        cur = mutableListOf()
    }
    words.forEachIndexed { i, w ->
        val prev = words.getOrNull(i - 1)
        if (cur.isNotEmpty() && prev != null) {
            val len = cur.joinToString(" ") { it.text }.length + 1 + w.text.length
            if (w.speaker != prev.speaker || w.start - prev.end > 0.6 || len > maxChars || cur.size >= maxWords ||
                endsSentence(prev.text) || (endsClause(prev.text) && cur.size >= 3)) flush()
        }
        cur += w
    }
    flush()
    // keep a line up until the next one starts when the gap is short, so captions don't flicker
    for (i in 0 until lines.size - 1) {
        val gap = lines[i + 1].start - lines[i].end
        if (gap > 0 && gap < 0.5) lines[i].end = lines[i + 1].start
    }
    return lines
}

private fun stamp(t: Double, sep: Char): String {
    val ms = max(0L, (t * 1000).roundToLong())
    val h = ms / 3_600_000; val m = (ms % 3_600_000) / 60_000; val s = (ms % 60_000) / 1000
    return "%02d:%02d:%02d%c%03d".format(h, m, s, sep, ms % 1000)
}

fun toSrt(words: List<Word>): String = captionLines(words).mapIndexed { i, l ->
    "${i + 1}\n${stamp(l.start, ',')} --> ${stamp(l.end, ',')}\n${l.text}\n"
}.joinToString("\n")

fun toVtt(words: List<Word>): String = "WEBVTT\n\n" + captionLines(words).joinToString("\n") { l ->
    "${stamp(l.start, '.')} --> ${stamp(l.end, '.')}\n${l.text}\n"
}

/** Binary searches (lists are sorted by start). */
fun wordAt(t: Double, words: List<Word>, slack: Double = 0.0): Word? {
    var lo = 0; var hi = words.size - 1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val w = words[mid]
        when {
            t < w.start - slack -> hi = mid - 1
            t > w.end + slack -> lo = mid + 1
            else -> return w
        }
    }
    return null
}

fun cueAt(t: Double, cues: List<MouthCue>): MouthCue? {
    var lo = 0; var hi = cues.size - 1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val c = cues[mid]
        when {
            t < c.start -> hi = mid - 1
            t >= c.end -> lo = mid + 1
            else -> return c
        }
    }
    return null
}

/** Mouth shape at time t for one character: only when that character is the one speaking. */
fun visemeAt(t: Double, characterId: String, words: List<Word>, cues: List<MouthCue>): Viseme {
    val w = wordAt(t, words, 0.12)
    if (w == null || w.speaker != characterId) return Viseme.X
    return cueAt(t, cues)?.value ?: Viseme.X
}

fun isSpeaking(t: Double, characterId: String, words: List<Word>): Boolean =
    wordAt(t, words, 0.25)?.speaker == characterId
