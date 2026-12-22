package com.dipash.app.core.player

import java.text.Normalizer

/**
 * Find a line: the lines of a subtitle file (SRT, WebVTT or ASS/SSA), and a forgiving search over them.
 * Pure Kotlin, tested on its own (DialogueTest). The player hands it the text of a subtitle file it already has.
 *
 * Matching: case- and accent-insensitive, punctuation ignored ("dont" finds "Don't"), and every word of the query
 * must be in the line, in any order.
 */
object DialogueIndex {
    data class Cue(val startMs: Long, val endMs: Long, val text: String)

    /** A found line; [ranges] are the matched parts of [Cue.text], for highlighting. [ahead]: after the current moment. */
    data class Hit(val cue: Cue, val ranges: List<IntRange>, val ahead: Boolean)

    /** A line prepared for searching: its normalised text and, for each normalised character, where it came from. */
    class Line internal constructor(val cue: Cue, internal val norm: String, internal val origin: IntArray)

    const val MIN_QUERY = 2
    const val LIMIT = 50

    // ---------- Parsing ----------

    /** Every line in [text], in time order; empty when it isn't a subtitle format this reads. */
    fun parse(text: String): List<Cue> {
        val clean = text.removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n')
        val cues = if (Regex("(?im)^\\s*\\[events]").containsMatchIn(clean) || Regex("(?m)^Dialogue:").containsMatchIn(clean)) parseAss(clean)
        else parseSrtVtt(clean)
        return cues.filter { it.text.isNotBlank() && it.endMs >= it.startMs }.sortedBy { it.startMs }
    }

    private val TIMING = Regex("((?:\\d+:)?\\d{1,2}:\\d{2}(?:[.,]\\d{1,3})?)\\s*-->\\s*((?:\\d+:)?\\d{1,2}:\\d{2}(?:[.,]\\d{1,3})?)")

    /** SRT and WebVTT: a timing line ("00:01:02,500 --> 00:01:04,000"), then the text up to a blank line. */
    private fun parseSrtVtt(text: String): List<Cue> {
        val lines = text.split('\n')
        val out = ArrayList<Cue>()
        var i = 0
        while (i < lines.size) {
            val m = TIMING.find(lines[i])
            if (m == null) { i++; continue }
            val start = clock(m.groupValues[1]); val end = clock(m.groupValues[2])
            i++
            val body = StringBuilder()
            while (i < lines.size && lines[i].isNotBlank() && TIMING.find(lines[i]) == null) {
                if (body.isNotEmpty()) body.append(' ')
                body.append(lines[i].trim())
                i++
            }
            if (start != null && end != null) out += Cue(start, end, stripTags(body.toString()))
        }
        return out
    }

    /** ASS/SSA: "Dialogue:" lines, read through the [Events] Format line (Start, End and Text columns). */
    private fun parseAss(text: String): List<Cue> {
        var fields = listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text")
        var inEvents = false
        val out = ArrayList<Cue>()
        for (raw in text.split('\n')) {
            val line = raw.trim()
            if (line.startsWith("[")) { inEvents = line.equals("[Events]", ignoreCase = true); continue }
            if (inEvents && line.startsWith("Format:", ignoreCase = true)) {
                fields = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                continue
            }
            if (!line.startsWith("Dialogue:", ignoreCase = true)) continue
            val parts = line.substringAfter(':').split(',', limit = fields.size)
            if (parts.size < fields.size) continue
            val start = clock(parts[fields.indexOf("start").coerceAtLeast(0)].trim()) ?: continue
            val end = clock(parts[fields.indexOf("end").coerceAtLeast(0)].trim()) ?: continue
            val body = parts[fields.indexOf("text").takeIf { it >= 0 } ?: (fields.size - 1)]
                .replace(ASS_OVERRIDE, "")
                .replace("\\N", " ").replace("\\n", " ").replace("\\h", " ")
            out += Cue(start, end, stripTags(body))
        }
        return out
    }

    /** "01:02:03,450", "02:03.45", "1:02:03.4" → milliseconds. */
    private fun clock(s: String): Long? {
        val main = s.substringBefore(',').substringBefore('.')
        val frac = s.substringAfter(',', s.substringAfter('.', "")).takeIf { it != s }.orEmpty()
        val parts = main.split(':').map { it.toLongOrNull() ?: return null }
        val secs = when (parts.size) { 3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]; 2 -> parts[0] * 60 + parts[1]; else -> return null }
        val ms = if (frac.isEmpty()) 0L else (frac.padEnd(3, '0').take(3).toLongOrNull() ?: 0L)
        return secs * 1000 + ms
    }

    // Closing braces escaped: Android's regex engine (ICU) rejects a bare "}" that the desktop JVM accepts.
    private val ASS_OVERRIDE = Regex("\\{[^}]*\\}")
    private val TAG_OVERRIDE = Regex("\\{\\\\[^}]*\\}")

    /** Drops markup (<i>, <font …>, {\an8}, VTT voice tags) and squeezes spaces. */
    private fun stripTags(s: String): String =
        s.replace(Regex("<[^>]*>"), "").replace(TAG_OVERRIDE, "")
            .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ").trim()

    // ---------- Normalising ----------

    private val APOSTROPHES = setOf('\'', '’', '‘', 'ʼ', '`', '´')

    /** Lower case, no accents, no punctuation (apostrophes vanish so "don't" = "dont"), single spaces. */
    fun normalize(s: String): String = normalizeMapped(s).first

    /** As [normalize], plus the index in [s] of each character of the result. */
    private fun normalizeMapped(s: String): Pair<String, IntArray> {
        val out = StringBuilder(s.length)
        val map = ArrayList<Int>(s.length)
        var lastSpace = true
        for ((i, ch) in s.withIndex()) {
            if (ch in APOSTROPHES) continue
            val base = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
            for (c in base) {
                if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) continue
                if (Character.isLetterOrDigit(c)) {
                    for (l in c.lowercase()) { out.append(l); map += i }
                    lastSpace = false
                } else if (!lastSpace) {
                    out.append(' '); map += i; lastSpace = true
                }
            }
        }
        while (out.isNotEmpty() && out.last() == ' ') { out.setLength(out.length - 1); map.removeAt(map.size - 1) }
        return out.toString() to map.toIntArray()
    }

    // ---------- Searching ----------

    /** Normalises every line once, so each keystroke's search is quick. */
    fun prepare(cues: List<Cue>): List<Line> = cues.map { c -> normalizeMapped(c.text).let { (n, m) -> Line(c, n, m) } }

    fun search(cues: List<Cue>, query: String, limit: Int = LIMIT, nowMs: Long = Long.MAX_VALUE): List<Hit> =
        search(prepare(cues), query, limit, nowMs)

    /**
     * Lines containing every word of [query], in time order, at most [limit]. Lines starting after [nowMs] are marked
     * [Hit.ahead]. Fewer than [MIN_QUERY] letters: nothing.
     */
    @JvmName("searchPrepared")
    fun search(lines: List<Line>, query: String, limit: Int = LIMIT, nowMs: Long = Long.MAX_VALUE): List<Hit> {
        val q = normalize(query)
        if (q.replace(" ", "").length < MIN_QUERY) return emptyList()
        val words = q.split(' ').filter { it.isNotEmpty() }.distinct()
        val out = ArrayList<Hit>()
        for (line in lines.sortedBy { it.cue.startMs }) {
            val ranges = ArrayList<IntRange>(words.size)
            var all = true
            for (w in words) {
                val at = line.norm.indexOf(w)
                if (at < 0) { all = false; break }
                ranges += line.origin[at]..line.origin[at + w.length - 1]
            }
            if (!all) continue
            out += Hit(line.cue, merge(ranges), line.cue.startMs > nowMs)
            if (out.size >= limit) break
        }
        return out
    }

    private fun merge(ranges: List<IntRange>): List<IntRange> {
        val sorted = ranges.sortedBy { it.first }
        val out = ArrayList<IntRange>()
        for (r in sorted) {
            val last = out.lastOrNull()
            if (last != null && r.first <= last.last + 1) out[out.size - 1] = last.first..maxOf(last.last, r.last) else out += r
        }
        return out
    }
}
