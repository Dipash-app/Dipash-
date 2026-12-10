package app.dipash.pipstudio.audio

import app.dipash.pipstudio.model.MouthCue
import app.dipash.pipstudio.model.Viseme
import app.dipash.pipstudio.model.Word
import kotlin.math.max
import kotlin.math.min

/**
 * Mouth shapes from the timed words: each word's letters become rough mouth shapes, spread over the word's
 * time, and quiet moments inside a word close the mouth. (The web studio uses Rhubarb, which doesn't run on
 * Android.) Shapes: A closed (m b p), B slightly open (most consonants), C open (e i), D wide (a),
 * E rounded (o), F puckered (u w oo), G teeth on lip (f v), H tongue (l), X rest.
 */
object LipSync {

    private data class Seg(val v: Viseme, val weight: Double)

    private val DEV_LABIAL = "पफबभम".toSet()
    private val DEV_A = "ाआअ".toSet()
    private val DEV_I = "िीइईेएैऐ".toSet()
    private val DEV_U = "ुूउऊ".toSet()
    private val DEV_O = "ोौओऔ".toSet()
    private const val VIRAMA = '्'

    /** Rough mouth-shape sequence for one written word. */
    fun shapesFor(word: String): List<Pair<Viseme, Double>> {
        val w = word.lowercase().filter { it.isLetter() || it in "्ािीुूृेैोौंँः़" }
        val units = mutableListOf<Seg>()
        if (w.any { it in 'ऀ'..'ॿ' }) devanagari(w, units) else latin(w, units)
        if (units.isEmpty()) units += Seg(Viseme.C, 1.0)
        // merge repeats
        val merged = mutableListOf<Seg>()
        for (u in units) if (merged.lastOrNull()?.v == u.v) merged[merged.size - 1] = Seg(u.v, merged.last().weight + u.weight) else merged += u
        return merged.map { it.v to it.weight }
    }

    private fun latin(w: String, out: MutableList<Seg>) {
        var i = 0
        fun at(k: Int) = w.getOrNull(k) ?: ' '
        while (i < w.length) {
            val c = w[i]; val n = at(i + 1)
            val two = "$c$n"
            when {
                two == "oo" || two == "ou" || two == "ew" -> { out += Seg(Viseme.F, 2.0); i += 2; continue }
                two == "ow" || two == "oa" || two == "aw" -> { out += Seg(Viseme.E, 2.0); i += 2; continue }
                two == "th" -> { out += Seg(Viseme.B, 1.0); i += 2; continue }
                two == "ph" -> { out += Seg(Viseme.G, 1.0); i += 2; continue }
                two == "sh" || two == "ch" -> { out += Seg(Viseme.F, 1.0); i += 2; continue }
                two == "ee" || two == "ea" || two == "ai" || two == "ay" -> { out += Seg(Viseme.C, 2.0); i += 2; continue }
            }
            out += when (c) {
                'm', 'b', 'p' -> Seg(Viseme.A, 1.0)
                'f', 'v' -> Seg(Viseme.G, 1.0)
                'l' -> Seg(Viseme.H, 1.0)
                'w', 'q' -> Seg(Viseme.F, 1.0)
                'a' -> Seg(Viseme.D, 2.0)
                'e', 'i', 'y' -> if (c == 'e' && i == w.length - 1 && w.length > 2) { i++; continue } else Seg(Viseme.C, 1.6)
                'o' -> Seg(Viseme.E, 2.0)
                'u' -> Seg(Viseme.F, 1.6)
                'h' -> if (i == 0) Seg(Viseme.C, 0.6) else { i++; continue }
                else -> Seg(Viseme.B, 1.0)
            }
            i++
        }
    }

    private fun devanagari(w: String, out: MutableList<Seg>) {
        var i = 0
        while (i < w.length) {
            val c = w[i]
            val next = w.getOrNull(i + 1)
            when {
                c in DEV_A -> out += Seg(Viseme.D, 2.0)
                c in DEV_I -> out += Seg(Viseme.C, 1.8)
                c in DEV_U -> out += Seg(Viseme.F, 1.8)
                c in DEV_O -> out += Seg(Viseme.E, 2.0)
                c == 'ं' || c == 'ँ' || c == 'ः' || c == '़' || c == VIRAMA || c == 'ृ' -> {}
                c in 'क'..'ह' || c in 'क़'..'य़' -> {
                    out += when (c) {
                        in DEV_LABIAL -> Seg(Viseme.A, 1.0)
                        'व' -> Seg(Viseme.G, 1.0)
                        'ल' -> Seg(Viseme.H, 1.0)
                        'श', 'ष', 'च', 'छ', 'ज', 'झ' -> Seg(Viseme.F, 1.0)
                        else -> Seg(Viseme.B, 1.0)
                    }
                    // a consonant with no vowel sign carries the inherent "a" (except at the end of a word)
                    val hasSign = next != null && (next in DEV_A || next in DEV_I || next in DEV_U || next in DEV_O || next == VIRAMA || next == 'ृ')
                    if (!hasSign && i < w.length - 1) out += Seg(Viseme.C, 1.4)
                }
                else -> {}
            }
            i++
        }
    }

    /**
     * Cues for the whole video. [energy] is the recording's frame RMS at [FPS] frames a second (or empty).
     */
    fun cues(words: List<Word>, energy: FloatArray, duration: Double): List<MouthCue> {
        val out = mutableListOf<MouthCue>()
        val quiet = if (energy.isEmpty()) 0f else {
            val sorted = energy.sortedArray()
            val floor = sorted[(sorted.size * 0.1).toInt()]
            val peak = sorted[(sorted.size * 0.95).toInt().coerceAtMost(sorted.size - 1)]
            floor + 0.18f * (peak - floor)
        }
        fun loud(t: Double): Boolean {
            if (energy.isEmpty()) return true
            val f = (t * FPS).toInt()
            return f in energy.indices && energy[f] > quiet
        }
        fun add(s: Double, e: Double, v: Viseme) {
            if (e - s < 0.005) return
            val last = out.lastOrNull()
            if (last != null && last.value == v && abs(last.end - s) < 0.01) out[out.size - 1] = last.copy(end = e)
            else out += MouthCue(s, e, v)
        }
        var t = 0.0
        for (w in words) {
            if (w.start > t) add(t, w.start, Viseme.X)
            val dur = max(0.04, w.end - w.start)
            val shapes = shapesFor(w.text)
            val total = shapes.sumOf { it.second }
            var s = w.start
            for ((k, sh) in shapes.withIndex()) {
                val e = if (k == shapes.size - 1) w.start + dur else s + dur * sh.second / total
                // close the mouth in silent stretches inside the word (pauses the aligner folded in)
                val mid = (s + e) / 2
                add(s, e, if (loud(mid) || e - s < 0.06) sh.first else Viseme.X)
                s = e
            }
            t = max(t, w.start + dur)
        }
        if (duration > t) add(t, duration, Viseme.X)
        // very short shapes look like flicker: fold anything under 40 ms into its neighbour
        val cleaned = mutableListOf<MouthCue>()
        for (c in out) {
            val last = cleaned.lastOrNull()
            if (last != null && c.end - c.start < 0.04) cleaned[cleaned.size - 1] = last.copy(end = c.end)
            else cleaned += c
        }
        return cleaned.map { it.copy(start = min(it.start, it.end)) }
    }

    private fun abs(x: Double) = if (x < 0) -x else x
}
