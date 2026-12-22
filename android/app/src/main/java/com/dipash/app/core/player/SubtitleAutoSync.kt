package com.dipash.app.core.player

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/** A stretch of measured dialogue loudness: [frames] every [SubtitleAlign.FRAME_MS] from [startMs] (video time). */
class SpeechStretch(val startMs: Long, val frames: FloatArray)

/**
 * How loud the dialogue is, 10 times a second, measured on the sound the player already decodes (no extra data, no
 * extra decoding). Fed by [SoundProcessor] on the audio thread (before any speed change, so frames are in video
 * time): the centre channel for 5.1/7.1 (where voices sit), otherwise the mix, filtered to the voice band (about
 * 250 Hz to 3.5 kHz).
 *
 * Positions: the sound after a seek starts at the seek position, so the main thread says where it seeks
 * ([anchorAt]) and the stretch is counted from there. Stretches from before a seek are kept ([stretches]), so a
 * seek no longer throws away what was heard. Sound with no known start (an audio track switch, a cut with no seek)
 * waits for [anchorAt] or [reanchor].
 */
class SpeechMeter {
    /** Set on the main thread just before (or as) the player starts from a position. */
    @Volatile private var pendingAnchorMs: Long? = null
    private var pendingUsed = false
    private var pendingFedAt = 0L
    private var sampleRate = 48_000
    /** When the sound was last cut with no position given (System.nanoTime). */
    private var cutAtNs = 0L

    private val lock = Any()
    private var anchorMs: Long? = null
    /** The sound was cut with no position given: the next [anchorAt] applies to what follows the cut. */
    private var awaitingAnchor = false
    private var energies = FloatArray(MAX_FRAMES)
    private var count = 0
    private val closed = ArrayDeque<SpeechStretch>()
    private var closedFrames = 0

    /** Samples measured since the player opened; stays 0 when the sound can't be read (passthrough, not 16-bit). */
    @Volatile var samplesFed: Long = 0L; private set
    /** Set when the sound format can't be measured (passthrough to a receiver, float or 24-bit sound). */
    @Volatile var unsupportedFormat = false

    // Audio thread only.
    private var frameLen = 4_800
    private var acc = 0.0
    private var accN = 0
    private var hpPrevIn = 0f
    private var hpPrevOut = 0f
    private var lp = 0f
    private var hpA = 0.97f
    private var lpA = 0.37f

    /**
     * The player starts from [positionMs] (a seek). Called before or after the player is told: if the audio thread
     * already cut the sound without a position, the stretch since that cut is counted from here.
     */
    fun anchorAt(positionMs: Long) {
        synchronized(lock) {
            val now = System.nanoTime()
            // The audio thread cut the sound a moment ago (it got there first): what followed starts here.
            pendingUsed = awaitingAnchor && now - cutAtNs < RECENT_NS
            if (pendingUsed) { anchorMs = positionMs; awaitingAnchor = false; pendingFedAt = samplesFed }
            // Kept for the cut too, if it is still to come (or comes again with no sound between).
            pendingAnchorMs = positionMs
        }
    }

    /**
     * No known start for a while (an audio track or speed change cut the sound): start a new stretch from the player's
     * position now. Accurate to the audio buffer (a few tenths of a second), so used only when nothing better is known.
     */
    fun reanchor(positionMs: Long) {
        synchronized(lock) { closeCurrent(); anchorMs = positionMs; awaitingAnchor = false; pendingAnchorMs = null }
    }

    /** Whether the sound since the last cut has no known start. */
    val unanchored: Boolean get() = synchronized(lock) { anchorMs == null }

    fun configure(sampleRate: Int) {
        unsupportedFormat = false
        this.sampleRate = sampleRate
        frameLen = (sampleRate / (1000 / SubtitleAlign.FRAME_MS)).coerceAtLeast(100)
        val dt = 1f / sampleRate
        hpA = (1f / (2f * Math.PI.toFloat() * 250f)).let { rc -> rc / (rc + dt) }
        lpA = (1f / (2f * Math.PI.toFloat() * 3500f)).let { rc -> dt / (rc + dt) }
    }

    /**
     * The sound was cut (seek, new track): what follows starts at the pending anchor, if one was given. A cut with no
     * sound since the last one changes nothing (media3 often cuts twice for one seek: the sink, then its new setup).
     */
    fun flush() {
        synchronized(lock) {
            // A position already applied to sound that has played on for a while belongs to no cut now.
            val pending = pendingAnchorMs?.takeUnless { pendingUsed && samplesFed - pendingFedAt > sampleRate / 2 }
            pendingUsed = false
            if (count == 0 && accN == 0) {
                // No sound since the last cut or anchor: the start already known (or just given) still holds.
                if (pending != null) { anchorMs = pending; awaitingAnchor = false }
                else if (anchorMs == null) { awaitingAnchor = true; cutAtNs = System.nanoTime() }
            } else {
                closeCurrent()
                anchorMs = pending
                awaitingAnchor = pending == null
                if (pending == null) cutAtNs = System.nanoTime()
            }
            pendingAnchorMs = null
        }
        acc = 0.0; accN = 0; hpPrevIn = 0f; hpPrevOut = 0f; lp = 0f
    }

    /** Keeps the current stretch (if it has a start and enough sound) and starts an empty one. Holding [lock]. */
    private fun closeCurrent() {
        val a = anchorMs
        if (a != null && count >= MIN_STRETCH_FRAMES) {
            closed.addLast(SpeechStretch(a, energies.copyOf(count)))
            closedFrames += count
            while (closedFrames > MAX_FRAMES && closed.isNotEmpty()) closedFrames -= closed.removeFirst().frames.size
        }
        count = 0
        anchorMs = null
    }

    /** One sample (−1..1) of the voice signal. */
    fun feed(x: Float) {
        samplesFed++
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

    /** Where the current stretch starts (null: unknown) and its loudness frames. */
    fun snapshot(): Pair<Long?, FloatArray> = synchronized(lock) { anchorMs to energies.copyOf(count) }

    /** Every stretch with a known start, oldest first, the current one last. */
    fun stretches(): List<SpeechStretch> = synchronized(lock) {
        closed.toList() + listOfNotNull(anchorMs?.takeIf { count > 0 }?.let { SpeechStretch(it, energies.copyOf(count)) })
    }

    companion object {
        /** 20 minutes of frames at most. */
        const val MAX_FRAMES = 12_000
        /** Stretches shorter than 5 s aren't kept (a quick skip through). */
        const val MIN_STRETCH_FRAMES = 50
        private const val RECENT_NS = 500_000_000L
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
        // The time limit applies even when the sound has no known start (it used to wait forever on "Listening").
        if (positionMs - seenFromMs > GIVE_UP_MS) { done = true; return null }
        if (anchor == null) return null
        val from = maxOf(seenFromMs, anchor)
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

/**
 * Lines a whole subtitle file up with the dialogue, finding both how far it is out of step and whether it runs at
 * another speed: files timed for 25 frames a second play 4.3% fast against a 23.976 film (owner: "auto sync subtitle
 * doesnt work"; half of the 14 English OpenSubtitles files for one film were like that), and releases of one film can
 * be 24 s apart (key window, "Obsession": WEB-DL vs UHD Blu-ray). A video moment p shows the file's line at
 * f = (p − offset) / scale. Pure maths, tested on its own.
 *
 * Each candidate is scored on two things together: lines are up while people speak, and lines start where speech
 * starts. It is accepted when it beats every different candidate by a clear margin, measured against how much was
 * heard ((top − runner-up) × √frames): dense real dialogue makes a high runner-up normal, so a plain ratio turned
 * right answers down.
 */
object TimelineAlign {
    /** Speeds tried: in step, 25↔23.976 and 24↔25 (PAL speed-up) both ways, and 1.001 (NTSC 24 vs 23.976) both ways. */
    val SCALES = listOf(1.0, 25.0 / 23.976, 23.976 / 25.0, 25.0 / 24.0, 24.0 / 25.0, 1.001, 1 / 1.001)
    const val MAX_SHIFT_MS = 45_000L
    /** At least this much dialogue measured, with this many lines in it, before deciding. */
    const val MIN_HEARD_MS = 90_000L
    const val MIN_LINES = 15
    /** (top − runner-up) × √frames needed to accept. Set on one set of made-up films, checked on another. */
    const val MIN_EVIDENCE = 6.0

    /** [scale] and [offsetMs]: line f shows at f·scale + offset. [evidence]: (top − runnerUp) × √frames. */
    data class Result(val scale: Double, val offsetMs: Long, val score: Double, val runnerUp: Double, val evidence: Double = 0.0)

    /** How much of [stretches] counts (ms). */
    fun heardMs(stretches: List<SpeechStretch>) = stretches.sumOf { it.frames.size.toLong() } * SubtitleAlign.FRAME_MS

    /** Null when there's too little to go on or no clear answer (e.g. the subtitle is for another film). */
    fun align(stretches: List<SpeechStretch>, fileLines: List<Pair<Long, Long>>, scales: List<Double> = SCALES,
              maxShiftMs: Long = MAX_SHIFT_MS, minEvidence: Double = MIN_EVIDENCE): Result? =
        best(stretches, fileLines, scales, maxShiftMs)?.takeIf { it.evidence >= minEvidence && it.score > 0.1 }

    /** The best candidate whatever its margin (null only when there's too little to go on). */
    fun best(stretches: List<SpeechStretch>, fileLines: List<Pair<Long, Long>>, scales: List<Double> = SCALES, maxShiftMs: Long = MAX_SHIFT_MS): Result? {
        val parts = stretches.filter { it.frames.isNotEmpty() }
        if (heardMs(parts) < MIN_HEARD_MS) return null
        val lines = fileLines.filter { it.second > it.first }.sortedBy { it.first }
        if (lines.size < MIN_LINES) return null
        val fr = SubtitleAlign.FRAME_MS
        val heard = FloatArray(parts.sumOf { it.frames.size }).also { a -> var i = 0; parts.forEach { p -> p.frames.copyInto(a, i); i += p.frames.size } }
        val eMean = heard.average()
        val eSd = sqrt(heard.sumOf { (it - eMean) * (it - eMean) } / heard.size).coerceAtLeast(1e-6)
        val z = parts.map { p -> FloatArray(p.frames.size) { (((p.frames[it] - eMean) / eSd).coerceIn(-2.5, 2.5)).toFloat() } }
        // Speech starting: loudness rising over the next 0.2 s.
        val onsets = z.map { zz -> FloatArray(zz.size) { i -> if (i == 0 || i >= zz.size - 2) 0f else maxOf(0f, maxOf(zz[i + 1], zz[i + 2]) - zz[i - 1]) } }
        val starts = parts.map { ((it.startMs + fr / 2) / fr).toInt() }
        val maxShift = (maxShiftMs / fr).toInt()
        val gridEnd = parts.indices.maxOf { starts[it] + parts[it].frames.size } + maxShift + 2
        val all = scales.map { scale ->
            val on = IntArray(gridEnd + maxShift + 1)
            val st = IntArray(on.size)
            for ((a, b) in lines) {
                val from = ((a * scale) / fr).toInt()
                val to = ((b * scale) / fr).toInt().coerceAtMost(on.size - 1)
                for (k in from.coerceAtLeast(0)..to) on[k] = 1
                if (from in st.indices) st[from] = 1
            }
            val c1 = correlations(z, starts, maxShift, on)
            val c2 = correlations(onsets, starts, maxShift, st)
            scale to DoubleArray(c1.size) { if (c1[it].isNaN() || c2[it].isNaN()) Double.NaN else c1[it] + c2[it] }
        }
        var bestScale = 1.0; var bestSi = -1; var top = Double.NEGATIVE_INFINITY
        for ((scale, sc) in all) for (si in sc.indices) if (!sc[si].isNaN() && sc[si] > top) { top = sc[si]; bestScale = scale; bestSi = si }
        if (bestSi < 0) return null
        // Two candidates that put the line heard in the middle within 1.5 s of each other are the same answer.
        val midMs = parts.sumOf { (it.startMs + it.frames.size * fr / 2.0) * it.frames.size } / parts.sumOf { it.frames.size }
        val fileMid = (midMs - (bestSi - maxShift) * fr) / bestScale
        var runnerUp = 0.0
        for ((scale, sc) in all) for (si in sc.indices) {
            val v = sc[si]; if (v.isNaN()) continue
            if (abs(fileMid * scale + (si - maxShift) * fr - midMs) > 1_500 && v > runnerUp) runnerUp = v
        }
        // Speeds 0.1% apart (1 and 1.001, 25/23.976 and 25/24) put lines in the same place over a few minutes: among
        // those, the more usual speed (earlier in [scales]) wins unless another is clearly better than chance.
        val noise = 2.0 / sqrt(heard.size.toDouble())
        var pickScale = bestScale; var pickSi = bestSi
        for ((scale, sc) in all) {
            if (scales.indexOf(scale) >= scales.indexOf(pickScale)) continue
            for (si in sc.indices) {
                val v = sc[si]; if (v.isNaN() || v < top - noise) continue
                if (abs(fileMid * scale + (si - maxShift) * fr - midMs) <= 1_500 && (pickSi == bestSi && pickScale == bestScale || v > sc[pickSi].takeIf { pickScale == scale } ?: Double.NEGATIVE_INFINITY)) {
                    pickScale = scale; pickSi = si
                }
            }
        }
        if (pickScale != bestScale) {
            val sc = all.first { it.first == pickScale }.second
            for (si in sc.indices) if (!sc[si].isNaN() && sc[si] > sc[pickSi] && abs(si - pickSi) <= 15) pickSi = si
        }
        return Result(pickScale, (pickSi - maxShift).toLong() * fr, top, runnerUp, (top - runnerUp) * sqrt(heard.size.toDouble()))
    }

    /** Pearson correlation of x with y (0/1 on the video grid) for every shift (lines moved later by shift frames). */
    private fun correlations(x: List<FloatArray>, starts: List<Int>, maxShift: Int, y: IntArray): DoubleArray =
        DoubleArray(2 * maxShift + 1) { si ->
            val shift = si - maxShift
            var n = 0; var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0
            for (pi in x.indices) {
                val xx = x[pi]; val k0 = starts[pi] - shift
                val iFrom = maxOf(0, -k0); val iTo = minOf(xx.size, y.size - k0)
                for (i in iFrom until iTo) {
                    val a = xx[i].toDouble(); val b = y[k0 + i]
                    n++; sx += a; sxx += a * a
                    if (b != 0) { sy += 1.0; sxy += a }
                }
            }
            if (n < MIN_HEARD_MS / SubtitleAlign.FRAME_MS) Double.NaN else {
                val vx = sxx - sx * sx / n; val vy = sy - sy * sy / n
                if (vx <= 1e-9 || vy <= 1e-9) Double.NaN else (sxy - sx * sy / n) / sqrt(vx * vy)
            }
        }
}

/**
 * Auto-sync for an added subtitle whose whole file is known: listens across seeks (every stretch heard counts), and
 * always ends with an answer: moved (shift and speed), in step, or why it couldn't tell.
 */
class TimelineSync(private val fileLines: List<Pair<Long, Long>>, private val startedAtMs: Long) {
    sealed interface Outcome {
        /** Still listening: [heardMs] of dialogue so far. */
        data class Listening(val heardMs: Long) : Outcome
        data class Fixed(val scale: Double, val offsetMs: Long) : Outcome
        data object InStep : Outcome
        data class GaveUp(val reason: String) : Outcome
    }

    var done = false; private set
    /** An answer seen once: it moves the subtitle only when a later check, with more heard, agrees. */
    private var candidate: TimelineAlign.Result? = null
    private var candidateHeardMs = 0L

    /**
     * [nowMs]: elapsed time (any clock that moves while playing). [currentScale]/[currentOffsetMs]: the timing now.
     * [force]: "Sync now" (answer now if there's enough, else say how much more is needed).
     */
    fun decide(stretches: List<SpeechStretch>, nowMs: Long, currentScale: Double, currentOffsetMs: Long, soundReadable: Boolean, force: Boolean = false): Outcome {
        if (done) return Outcome.GaveUp("Already checked")
        if (!soundReadable) { done = true; return Outcome.GaveUp(NO_SOUND) }
        val heard = TimelineAlign.heardMs(stretches)
        val found = TimelineAlign.align(stretches, fileLines)
        val prev = candidate
        // A wrong move is worse than none: an answer counts once a check with 20 s more heard agrees ("Sync now":
        // the first clear answer counts).
        val r = found?.takeIf { force || (prev != null && heard - candidateHeardMs >= 20_000 && agree(prev, it)) }
        if (found != null && r == null && (prev == null || !agree(prev, found))) { candidate = found; candidateHeardMs = heard }
        if (r != null) {
            done = true
            val sameSpeed = kotlin.math.abs(r.scale - currentScale) < 1e-6
            return if (sameSpeed && kotlin.math.abs(r.offsetMs - currentOffsetMs) < AutoSyncSession.SMALL_MS) Outcome.InStep
            else Outcome.Fixed(r.scale, r.offsetMs)
        }
        if (nowMs - startedAtMs > GIVE_UP_MS || (force && heard >= ENOUGH_MS)) {
            done = true
            return Outcome.GaveUp(if (heard < TimelineAlign.MIN_HEARD_MS) "Not enough dialogue heard to tell · use Sync by ear" else NO_MATCH)
        }
        return Outcome.Listening(heard)
    }

    private fun agree(a: TimelineAlign.Result, b: TimelineAlign.Result) =
        abs(a.scale / b.scale - 1) < 0.002 && abs(a.offsetMs - b.offsetMs) <= 400

    companion object {
        const val GIVE_UP_MS = 8 * 60_000L
        /** With this much heard, "Sync now" gives a final answer instead of asking to keep watching. */
        const val ENOUGH_MS = 5 * 60_000L
        const val NO_SOUND = "Can't listen to this sound format · use Sync by ear"
        const val NO_MATCH = "Couldn't match it to the dialogue (it may be for another release) · use Sync by ear"
    }
}
