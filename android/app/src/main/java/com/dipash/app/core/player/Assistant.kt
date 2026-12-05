package com.dipash.app.core.player

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Invisible Assistant: learns a few habits from what the user does in the player, on this phone only.
 * - Audio language: the same language chosen by hand in the last three different titles becomes the first choice
 *   for titles that have no choice of their own yet.
 * - Speed: the same speed (not 1×) set in the last three different titles becomes the starting speed for new titles.
 * - Intro and recap: skipped by hand in two episodes of a show in a row, they are skipped for that show from then on
 *   (only where the user's server marks them). Going back into one right after it was skipped stops that.
 * Every action it takes is announced on screen, and Settings shows what it has learned, with Forget.
 */
object Habits {
    const val TITLES_NEEDED = 3
    const val SKIPS_NEEDED = 2
    const val KEEP = 12

    data class Pick(val title: String, val value: String)

    /** Records [value] for [title], replacing that title's earlier pick, newest last, at most [KEEP]. */
    fun record(picks: List<Pick>, title: String, value: String): List<Pick> =
        (picks.filterNot { it.title == title } + Pick(title, value)).takeLast(KEEP)

    /** The value picked in each of the last [TITLES_NEEDED] different titles, if it's the same one. */
    fun learned(picks: List<Pick>): String? {
        val last = picks.takeLast(TITLES_NEEDED)
        if (last.size < TITLES_NEEDED) return null
        val v = last.first().value
        return v.takeIf { last.all { it.value == v } }
    }
}

class AssistantStore(private val file: File) {
    data class State(
        val audio: List<Habits.Pick> = emptyList(),
        val speed: List<Habits.Pick> = emptyList(),
        /** "show|Intro" → skips by hand in a row. */
        val skips: Map<String, Int> = emptyMap(),
    )

    @Volatile var state: State = read(); private set

    fun learnedAudio(): String? = Habits.learned(state.audio)
    fun learnedSpeed(): Float? = Habits.learned(state.speed)?.toFloatOrNull()?.takeIf { kotlin.math.abs(it - 1f) > 0.001f }
    fun autoSkip(show: String, kind: String): Boolean = show.isNotBlank() && (state.skips[key(show, kind)] ?: 0) >= Habits.SKIPS_NEEDED

    fun recordAudio(title: String, language: String?) {
        if (title.isBlank() || language.isNullOrBlank() || language.equals("und", true)) return
        update { it.copy(audio = Habits.record(it.audio, title, language.substringBefore('-').lowercase())) }
    }

    fun recordSpeed(title: String, speed: Float) {
        if (title.isBlank()) return
        update { it.copy(speed = Habits.record(it.speed, title, "%.2f".format(java.util.Locale.US, Speed.clamp(speed)))) }
    }

    /** A skip by hand: one more in a row for this show. */
    fun recordSkip(show: String, kind: String) {
        if (show.isBlank()) return
        update { it.copy(skips = it.skips + (key(show, kind) to ((it.skips[key(show, kind)] ?: 0) + 1))) }
    }

    /** The user watched one (didn't skip it, or went back to it): start counting again. */
    fun resetSkip(show: String, kind: String) {
        if (state.skips[key(show, kind)] == null) return
        update { it.copy(skips = it.skips - key(show, kind)) }
    }

    fun forget() = update { State() }

    /** Plain lines for Settings: what it does now. */
    fun summary(): List<String> = buildList {
        learnedAudio()?.let { add("Audio: ${languageName(it)} first, for titles without a choice of their own") }
        learnedSpeed()?.let { add("Speed: new titles start at ${Speed.label(it)}") }
        state.skips.filterValues { it >= Habits.SKIPS_NEEDED }.keys.sorted().forEach { k ->
            val (show, kind) = k.substringBefore('|') to k.substringAfter('|')
            add("${show}: ${kind.lowercase()} skipped")
        }
    }

    private fun key(show: String, kind: String) = show.trim() + "|" + kind

    @Synchronized private fun update(change: (State) -> State) {
        state = change(state)
        runCatching { write(state) }
    }

    private fun read(): State = runCatching {
        if (!file.exists()) return State()
        val o = JSONObject(file.readText())
        fun picks(name: String) = o.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Habits.Pick(it.getString("t"), it.getString("v")) } }.orEmpty()
        val skips = o.optJSONObject("skips")?.let { s -> s.keys().asSequence().associateWith { s.getInt(it) } }.orEmpty()
        State(picks("audio"), picks("speed"), skips)
    }.getOrDefault(State())

    private fun write(s: State) {
        fun arr(list: List<Habits.Pick>) = JSONArray().apply { list.forEach { put(JSONObject().put("t", it.title).put("v", it.value)) } }
        val o = JSONObject().put("audio", arr(s.audio)).put("speed", arr(s.speed)).put("skips", JSONObject(s.skips))
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(o.toString())
        if (!tmp.renameTo(file)) { file.writeText(o.toString()); tmp.delete() }
    }

    companion object {
        fun languageName(code: String): String =
            java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.ENGLISH).ifBlank { code }
    }
}
