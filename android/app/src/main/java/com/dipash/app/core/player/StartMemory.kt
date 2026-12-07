package com.dipash.app.core.player

import android.content.Context
import java.util.Locale

/**
 * Start-time memory: how long each add-on's streams usually take to show a picture once chosen (link + video),
 * from the last [KEEP] starts on this phone. Shown in Playback info so add-ons can be compared and ordered.
 * Kept on the phone only; nothing but add-on names and seconds.
 */
object StartMemory {
    const val KEEP = 8
    private const val PREFS = "start_memory"

    /** [past] with [seconds] added, newest last, at most [KEEP]. */
    fun add(past: List<Double>, seconds: Double): List<Double> = (past + seconds).takeLast(KEEP)

    /** The middle value (half the starts were quicker): one slow start doesn't swing it. */
    fun usual(times: List<Double>): Double? {
        if (times.isEmpty()) return null
        val s = times.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2
    }

    /** "Comet | TB 2.4 s, AIOStreams 6.1 s (this one)", quickest first, at most 4; null with nothing known. */
    fun line(all: Map<String, List<Double>>, current: String?): String? =
        all.mapNotNull { (name, t) -> usual(t)?.let { name to it } }
            .sortedBy { it.second }
            .let { list -> (list.take(4) + list.drop(4).filter { it.first == current }) }
            .takeIf { it.isNotEmpty() }
            ?.joinToString(", ") { (name, s) -> "$name ${StartTiming.secs(s)}" + if (name == current) " (this one)" else "" }

    fun encode(t: List<Double>) = t.joinToString(",") { String.format(Locale.US, "%.2f", it) }
    fun decode(s: String?): List<Double> = s?.split(',')?.mapNotNull { it.toDoubleOrNull() }.orEmpty()

    fun load(context: Context): Map<String, List<Double>> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.mapNotNull { (k, v) -> (v as? String)?.let { k to decode(it) } }.toMap()

    fun record(context: Context, addon: String, seconds: Double) {
        if (addon.isBlank() || seconds <= 0 || seconds > 120) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putString(addon, encode(add(decode(p.getString(addon, null)), seconds))).apply()
    }
}
