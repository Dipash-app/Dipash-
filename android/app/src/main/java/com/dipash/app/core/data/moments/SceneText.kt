package com.dipash.app.core.data.moments

import com.dipash.app.core.player.DialogueIndex

/**
 * Batch G: the words of a saved moment, taken from subtitle lines the player already has (no download of its own).
 * Pure Kotlin, tested in BatchGTest.
 */
object SceneText {
    const val LINE_MAX = 140
    const val WINDOW_MS = 10_000L
    const val SCENE_MAX = 12
    /** Between lines: the one that started at most this long before still counts as "on screen". */
    const val NEAREST_MS = 4_000L

    /**
     * The line on screen at [atMs] (the cue covering it, else the nearest one that started within the previous 4 s)
     * and the scene around it: lines starting from 10 s before to 10 s after, at most 12 (the closest to [atMs]),
     * in time order. Texts are cleaned ([clean]); the line is empty and the scene empty when there's nothing.
     */
    fun capture(cues: List<DialogueIndex.Cue>, atMs: Long): Pair<String, List<SceneLine>> {
        val covering = cues.filter { it.startMs <= atMs && atMs <= it.endMs && clean(it.text).isNotEmpty() }.maxByOrNull { it.startMs }
        val recent = covering ?: cues.filter { it.startMs <= atMs && it.startMs >= atMs - NEAREST_MS && clean(it.text).isNotEmpty() }.maxByOrNull { it.startMs }
        val line = recent?.let { clean(it.text) }.orEmpty()
        val scene = cues.asSequence()
            .filter { it.startMs in (atMs - WINDOW_MS)..(atMs + WINDOW_MS) }
            .map { SceneLine(it.startMs, clean(it.text)) }
            .filter { it.text.isNotEmpty() }
            .toList()
            .sortedBy { kotlin.math.abs(it.ms - atMs) }
            .take(SCENE_MAX)
            .sortedBy { it.ms }
        return line to scene
    }

    /**
     * Subtitle text as plain words: markup (<i>, <font …>), override blocks ({\an8}, {\i1}, any {…}) and ASS line
     * breaks (\N) removed, newlines as spaces, single spaces, at most 140 characters (cut with "…").
     */
    // Closing braces escaped: Android's regex engine (ICU) rejects a bare "}" that the desktop JVM accepts.
    private val OVERRIDE = Regex("\\{[^}]*\\}")

    fun clean(text: String): String {
        val plain = text
            .replace(Regex("<[^>]*>"), "")
            .replace(OVERRIDE, "")
            .replace("\\N", " ").replace("\\n", " ").replace("\\h", " ")
            .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (plain.length <= LINE_MAX) plain else plain.take(LINE_MAX - 1).trimEnd() + "…"
    }

    /** "1:42:10" or "4:05", for cards and the scene list. */
    fun time(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }
}
