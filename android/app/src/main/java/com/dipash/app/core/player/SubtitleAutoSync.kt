package com.dipash.app.core.player

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * How loud the dialogue is, 10 times a second, measured on the sound the player already decodes (no extra data, no
 * extra decoding). Fed by [SoundProcessor] on the audio thread: the centre channel for 5.1/7.1 (where voices sit),
 * otherwise the mix, filtered to the voice band (about 250 Hz to 3.5 kHz).
 *
 * Positions: the sound after a seek starts at the seek position, so the main thread says where it seeks
 * ([anchorAt]) and the next stretch of sound is counted from there. Sound with no known start (an audio track
 * switch) isn't used until the next seek.
 */
class SpeechMeter {
    /** Set on the main thread just before the player is told to start from a position. */
    @Volatile private var pendingAnchorMs: Long? = null

    private val lock = Any()
    private var anchorMs: Long? = null
    private var energies = FloatArray(MAX_FRAMES)
    private var count = 0

    // Audio thread only.
    private var frameLen = 4_800
    private var acc = 0.0
    private var accN = 0
    private var hpPrevIn = 0f
    private var hpPrevOut = 0f
    private var lp = 0f
    private var hpA = 0.97f
    private var lpA = 0.37f

    fun anchorAt(positionMs: Long) { pendingAnchorMs = positionMs }

    fun configure(sampleRate: Int) {
        frameLen = (sampleRate / (1000 / SubtitleAlign.FRAME_MS)).coerceAtLeast(100)
        val dt = 1f / sampleRate
        hpA = (1f / (2f * Math.PI.toFloat() * 250f)).let { rc -> rc / (rc + dt) }
        lpA = (1f / (2f * Math.PI.toFloat() * 3500f)).let { rc -> dt / (rc + dt) }
    }

    /** The sound was cut (seek, new track): what follows starts at the last anchor, if one was given. */
    fun flush() {
        synchronized(lock) {
            val pending = pendingAnchorMs
            if (count == 0 && accN == 0) {
                if (pending != null) anchorMs = pending
            } else {
                anchorMs = pending
                count = 0
            }
            pendingAnchorMs = null
        }
        acc = 0.0; accN = 0; hpPrevIn = 0f; hpPrevOut = 0f; lp = 0f
    }

    /** One sample (−1..1) of the voice signal. */
    fun feed(x: Float) {
        val hp = hpA * (hpPrevOut + x - hpPrevIn)
        hpPrevIn = x; hpPrevOut = hp
        lp += lpA * (hp - lp)
        acc += (lp * lp).toDouble()
        if (++accN >= frameLen) {
            val e = log10(acc / accN + 1e-10).toFloat()
            acc = 0.0; accN = 0
            synchronized(lock) { if (count < MAX_FRAMES) energies[count++] = e }
        }
    }

    /** Where the measured stretch starts (null: unknown) and its loudness frames. */
    fun snapshot(): Pair<Long?, FloatArray> = synchronized(lock) { anchorMs to energies.copyOf(count) }

    companion object {
        /** 20 minutes of frames at most. */
        const val MAX_FRAMES = 12_000
    }
}

/**
 * Finds how far a subtitle is out of step by sliding its lines over the dialogue: the shift where lines show while
 * people speak (and not while they don't) is the right one. Pure maths, tested on its own.
 */
object SubtitleAlign {
    const val FRAME_MS = 100
    /** Furthest shift tried each way. */
    const val MAX_SHIFT_MS = 20_000L
    /** At least this much played with the subtitle on, and this many lines in it, before deciding. */
    const val MIN_SEEN_MS = 120_000L
    const val MIN_LINES = 20

    /** [correctionMs]: what to add to the subtitle delay (negative shows lines earlier). */
    data class Result(val correctionMs: Long, val score: Double, val runnerUp: Double)

    /**
     * [speech]: loudness frames from [speechStartMs]; [lines]: when lines were on screen (start to end, as played);
     * [seenFromMs]..[seenToMs]: the stretch the subtitle was on for. Null when there's too little to go on or no
     * clear answer.
     */
    fun align(speech: FloatArray, speechStartMs: Long, lines: List<Pair<Long, Long>>, seenFromMs: Long, seenToMs: Long, maxShiftMs: Long = MAX_SHIFT_MS): Result? {
        if (seenToMs - seenFromMs < MIN_SEEN_MS || speech.size < MIN_SEEN_MS / FRAME_MS) return null
        val sorted = lines.filter { it.second > it.first && it.second > seenFromMs && it.first < seenToMs }.sortedBy { it.first }
        if (sorted.size < MIN_LINES) return null
        val z = normalise(speech)
        val maxShift = (maxShiftMs / FRAME_MS).toInt()
        // Subtitle on/off at frame k of the speech grid (time speechStartMs + k·100 + 50), or -1 where not seen.
        val kFrom = -maxShift
        val kTo = speech.size + maxShift
        val sub = IntArray(kTo - kFrom) { idx ->
            val t = speechStartMs + (idx + kFrom).toLong() * FRAME_MS + FRAME_MS / 2
            if (t < seenFromMs || t >= seenToMs) -1 else if (visible(sorted, t)) 1 else 0
        }
        val scores = DoubleArray(2 * maxShift + 1)
        for (si in scores.indices) {
            val s = si - maxShift
            var n = 0; var sx = 0.0; var sy = 0.0; var sxx = 0.0; var syy = 0.0; var sxy = 0.0
            for (i in z.indices) {
                val y = sub[i + s - kFrom]
                if (y < 0) continue
                val x = z[i].toDouble()
                n++; sx += x; sy += y; sxx += x * x; syy += y; sxy += x * y
            }
            scores[si] = if (n < MIN_SEEN_MS / FRAME_MS) Double.NaN else {
                val vx = sxx - sx * sx / n
                val vy = syy - sy * sy / n
                if (vx <= 1e-9 || vy <= 1e-9) Double.NaN else (sxy - sx * sy / n) / sqrt(vx * vy)
            }
        }
        val best = scores.indices.filter { !scores[it].isNaN() }.maxByOrNull { scores[it] } ?: return null
        val top = scores[best]
        val window = 1_500 / FRAME_MS
        val runnerUp = scores.indices.filter { !scores[it].isNaN() && abs(it - best) > window }.maxOfOrNull { scores[it] } ?: 0.0
        if (top < MIN_SCORE || top - runnerUp < MIN_MARGIN || (runnerUp > 0 && top < runnerUp * MIN_RATIO)) return null
        // Lines stay up a little after the voice stops, so matching whole lines leaves a flat top a few tenths of a
        // second wide. Within it, the shift where lines start as speech starts is the right one.
        var lo = best; var hi = best
        while (lo - 1 >= 0 && !scores[lo - 1].isNaN() && scores[lo - 1] >= top * (1 - PLATEAU)) lo--
        while (hi + 1 < scores.size && !scores[hi + 1].isNaN() && scores[hi + 1] >= top * (1 - PLATEAU)) hi++
        val onset = FloatArray(z.size) { i -> if (i == 0 || i == z.size - 1) 0f else maxOf(0f, z[i + 1] - z[i - 1]) }
        val starts = IntArray(sub.size) { idx ->
            val k = idx + kFrom
            val t0 = speechStartMs + k.toLong() * FRAME_MS
            if (sub[idx] < 0) -1 else if (sorted.any { it.first >= t0 && it.first < t0 + FRAME_MS }) 1 else 0
        }
        var pick = best; var pickScore = Double.NEGATIVE_INFINITY
        for (si in (lo - 2).coerceAtLeast(0)..(hi + 2).coerceAtMost(scores.size - 1)) {
            val c = correlation(onset, starts, si - maxShift - kFrom)
            if (!c.isNaN() && c > pickScore) { pickScore = c; pick = si }
        }
        // Lines late by s (they match speech s earlier) are moved s earlier.
        val shiftMs = (pick - maxShift).toLong() * FRAME_MS
        return Result(-shiftMs, top, runnerUp)
    }

    /** Pearson correlation of x[i] with y[i + offset], skipping unseen frames (y < 0). */
    private fun correlation(x: FloatArray, y: IntArray, offset: Int): Double {
        var n = 0; var sx = 0.0; var sy = 0.0; var sxx = 0.0; var syy = 0.0; var sxy = 0.0
        for (i in x.indices) {
            val j = i + offset
            if (j < 0 || j >= y.size || y[j] < 0) continue
            val a = x[i].toDouble(); val b = y[j].toDouble()
            n++; sx += a; sy += b; sxx += a * a; syy += b * b; sxy += a * b
        }
        if (n < 10) return Double.NaN
        val vx = sxx - sx * sx / n; val vy = syy - sy * sy / n
        return if (vx <= 1e-9 || vy <= 1e-9) Double.NaN else (sxy - sx * sy / n) / sqrt(vx * vy)
    }

    private const val PLATEAU = 0.12

    private const val MIN_SCORE = 0.12
    private const val MIN_MARGIN = 0.04
    private const val MIN_RATIO = 1.2

    /** Loudness as how far above or below usual, capped, so a few very loud moments don't decide it. */
    private fun normalise(e: FloatArray): FloatArray {
        val mean = e.average()
        val sd = sqrt(e.sumOf { (it - mean) * (it - mean) } / e.size).coerceAtLeast(1e-6)
        return FloatArray(e.size) { (((e[it] - mean) / sd).coerceIn(-2.5, 2.5)).toFloat() }
    }

    private fun visible(sorted: List<Pair<Long, Long>>, t: Long): Boolean {
        var lo = 0; var hi = sorted.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val (a, b) = sorted[mid]
            when {
                t < a -> hi = mid - 1
                t >= b -> lo = mid + 1
                else -> return true
            }
        }
        return false
    }
}

/**
 * Collects what the subtitle shows while it plays and asks [SubtitleAlign] once there's enough. One run per subtitle
 * track: it either moves the subtitle once, finds it in step, or gives up quietly after [GIVE_UP_MS] of trying.
 */
class AutoSyncSession {
    private val lines = mutableListOf<Pair<Long, Long>>()
    private var openAt: Long? = null
    var seenFromMs: Long = -1L; private set
    var done = false; private set

    /** A new subtitle track, or the user changed the timing by hand: [manual] stops trying for this track. */
    fun restart(positionMs: Long, manual: Boolean = false) {
        lines.clear(); openAt = null; seenFromMs = positionMs
        if (manual) done = true
    }

    fun newTrack(positionMs: Long) { done = false; restart(positionMs) }

    /** A seek: what was seen before can't be lined up with the new stretch of sound. */
    fun seeked(positionMs: Long) { if (!done) restart(positionMs) }

    /** Lines on screen changed (empty: none showing). */
    fun cues(showing: Boolean, positionMs: Long) {
        if (done || seenFromMs < 0) return
        val open = openAt
        if (showing && open == null) openAt = positionMs
        if (!showing && open != null) { if (positionMs > open) lines += open to positionMs; openAt = null }
    }

    /**
     * Tries to decide at [positionMs]. Returns the correction to apply (ms), 0 when in step, or null to keep listening.
     */
    fun decide(meter: Pair<Long?, FloatArray>, positionMs: Long): Long? {
        if (done || seenFromMs < 0) return null
        val (anchor, speech) = meter
        if (anchor == null) return null
        val from = maxOf(seenFromMs, anchor)
        if (positionMs - from > GIVE_UP_MS) { done = true; return null }
        val r = SubtitleAlign.align(speech, anchor, lines.toList(), from, positionMs) ?: return null
        done = true
        return if (abs(r.correctionMs) < SMALL_MS) 0L else r.correctionMs
    }

    companion object {
        const val GIVE_UP_MS = 8 * 60_000L
        /** Shifts below this are left alone: no one notices them. */
        const val SMALL_MS = 300L
    }
}
