package com.dipash.app.core.player

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import kotlin.math.abs
import kotlin.math.roundToInt

/** Playback speed: presets, fine steps and labels. Media3 keeps the pitch natural at any speed. */
object Speed {
    val presets = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
    const val MIN = 0.25f
    const val MAX = 3f
    const val STEP = 0.05f
    /** Held-down speed boost. */
    const val BOOST = 2f

    fun clamp(v: Float): Float = ((v / STEP).roundToInt() * STEP).coerceIn(MIN, MAX).let { (it * 100).roundToInt() / 100f }

    fun label(v: Float): String {
        val r = (v * 100).roundToInt() / 100f
        val tenths = (r * 100).roundToInt() % 10 == 0
        return (if (tenths) "%.1f×" else "%.2f×").format(java.util.Locale.US, r)
    }
}

/** Swipe-to-seek: a full-width swipe moves 90 seconds (or the whole video if shorter), never past either end. */
object SwipeSeek {
    const val FULL_WIDTH_MS = 90_000L

    fun offset(dxFraction: Float, durationMs: Long): Long {
        val span = if (durationMs in 1 until FULL_WIDTH_MS) durationMs else FULL_WIDTH_MS
        return (dxFraction * span).toLong()
    }

    fun target(startMs: Long, offsetMs: Long, durationMs: Long): Long {
        val t = startMs + offsetMs
        return if (durationMs > 0) t.coerceIn(0, durationMs) else t.coerceAtLeast(0)
    }

    /** "+0:45" / "−1:10". */
    fun label(offsetMs: Long): String {
        val s = abs(offsetMs) / 1000
        return (if (offsetMs < 0) "−" else "+") + "%d:%02d".format(s / 60, s % 60)
    }
}

/** The last few places visited in this video, newest first, so a complicated scene is one tap away. */
class SeekHistory(private val max: Int = 8) {
    private val list = ArrayDeque<Long>()
    val positions: List<Long> get() = list.toList()

    /** Remembers [fromMs] when a jump of at least 15 s leaves it; near-duplicates (within 5 s) are merged. */
    fun record(fromMs: Long, toMs: Long) {
        if (abs(toMs - fromMs) < 15_000 || fromMs < 0) return
        list.removeAll { abs(it - fromMs) < 5_000 }
        list.addFirst(fromMs)
        while (list.size > max) list.removeLast()
    }
}

/** How the picture fills the screen. */
enum class PictureMode(val label: String, val line: String) {
    Fit("Fit", "The whole picture"),
    Fill("Fill", "Fills the screen, trims edges"),
    Zoom("Zoom", "Enlarged a little"),
    Stretch("Stretch", "Stretched to the screen"),
    Wide("16:9", "Shown as 16:9"),
    Classic("4:3", "Shown as 4:3"),
    Original("Original size", "One video pixel per screen pixel"),
    Custom("Custom", "Your pinch and position");

    companion object {
        fun parse(s: String?) = entries.firstOrNull { it.name == s } ?: Fit
        /** What the Fit button cycles through (Custom comes from pinching). */
        val cycle = listOf(Fit, Fill, Zoom, Stretch)
        const val ZOOM_SCALE = 1.25f
        const val MAX_SCALE = 4f
    }
}

/** A playback problem, worded for the user, with what can sensibly be offered. */
data class PlaybackProblem(
    val title: String,
    val message: String,
    /** Worth retrying by itself (the connection dropped). */
    val transient: Boolean = false,
    /** The link probably expired: fetching a fresh one from the source is likely to work. */
    val relink: Boolean = false,
)

object PlayerErrors {
    fun describe(e: PlaybackException): PlaybackProblem {
        val http = generateSequence<Throwable>(e) { it.cause }.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        if (http != null) return forHttp(http.responseCode)
        return when (e.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                PlaybackProblem("Connection lost", "The stream stopped answering. Dipash will keep trying while you're connected.", transient = true)
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                PlaybackProblem("File not found", "The file isn't there any more.", relink = true)
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                PlaybackProblem("No access", "Dipash isn't allowed to read this file. Open it again from your files.")
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                PlaybackProblem("Can't read this file", "The file is damaged or in a format Dipash can't open. Another source or another player may work.")
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                PlaybackProblem("This phone can't decode it", "The video or sound format is beyond this phone's decoders. A WEB-DL or 1080p version usually works; switching the decoder in Cinema Tools may help.")
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ->
                PlaybackProblem("Sound problem", "The phone's audio output refused this sound format. Try another audio track.")
            PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW ->
                PlaybackProblem("Fell behind the live stream", "Rejoining at the live point.", transient = true)
            else -> PlaybackProblem("Can't play this", e.errorCodeName.removePrefix("ERROR_CODE_").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() })
        }
    }

    /**
     * True when an error may come from the colour pipeline rather than the file: decoder errors (the decoder now
     * writes into the GPU pipeline, which some phones refuse for HEVC) and frame-processing errors.
     */
    fun mayBeColourPipeline(e: PlaybackException): Boolean = when (e.errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> true
        else -> e.errorCode in 7000..7999
    }

    fun forHttp(code: Int): PlaybackProblem = when (code) {
        401 -> PlaybackProblem("Sign-in needed", "The server asks for a sign-in. Sign in again under Watch → Your sources.")
        400 -> PlaybackProblem("The link was refused", "The server wouldn't serve this link (400). Add-ons like AIOStreams answer this when the debrid service can't hand over the file.", relink = true)
        403, 404, 410 -> PlaybackProblem("The link has expired", "The service no longer serves this link ($code). A fresh one can be fetched.", relink = true)
        429 -> PlaybackProblem("Too many requests", "The service is limiting requests. Wait a minute and try again.", transient = true)
        in 500..599 -> PlaybackProblem("The server had a problem", "It answered $code. Trying again in a moment may work.", transient = true)
        else -> PlaybackProblem("Can't play this", "The server answered $code.")
    }

    /** Wait before automatic retry [n] (0-based): 2, 4, 8, 16, 30 s; null when it's time to stop and ask. */
    fun retryDelayMs(n: Int): Long? = if (n >= 5) null else minOf(2_000L shl n, 30_000L)
}

/**
 * Holding the back or forward button: the target runs faster the longer it's held (2, then 6, then 18 seek steps a
 * second), and the player seeks once, on release, so a network stream isn't asked for dozens of positions.
 */
object HoldSeek {
    const val TICK_MS = 250L

    /** How far one tick moves after holding for [heldMs], with the user's seek step [stepMs]. */
    fun tick(heldMs: Long, stepMs: Long): Long = when {
        heldMs < 2_000 -> stepMs / 2
        heldMs < 5_000 -> stepMs * 3 / 2
        else -> stepMs * 9 / 2
    }
}

/**
 * Sync subtitles by ear: tap when a line is spoken and when its subtitle appears, in either order. The difference is
 * how far the subtitles move ([SubtitleDelay]: positive shows them later). Taps over 30 s apart aren't the same line.
 */
class SyncByEar {
    var speechMs: Long? = null; private set
    var subtitleMs: Long? = null; private set

    fun speech(positionMs: Long) { speechMs = positionMs }
    fun subtitle(positionMs: Long) { subtitleMs = positionMs }
    fun clear() { speechMs = null; subtitleMs = null }

    /** The change to the delay once both taps are in, or null (not both yet, or too far apart). */
    fun correctionMs(): Long? {
        val s = speechMs ?: return null
        val t = subtitleMs ?: return null
        return (s - t).takeIf { kotlin.math.abs(it) <= MAX_MS }
    }

    val bothTapped get() = speechMs != null && subtitleMs != null

    companion object { const val MAX_MS = 30_000L }
}

/**
 * When to show the after-credits card: at the start of a chapter called "credits" in the second half of
 * the film if there is one, otherwise a little before the end (6 % of the running time, 3 to 9 minutes).
 */
object CreditsCue {
    private val CREDITS = Regex("(?i)\\bcredits?\\b")

    fun start(durationMs: Long, chapters: List<com.dipash.app.core.data.sources.Chapter>): Long? {
        if (durationMs <= 0) return null
        chapters.lastOrNull { CREDITS.containsMatchIn(it.title) && it.startMs > durationMs / 2 }?.let { return it.startMs }
        val lead = (durationMs * 0.06).toLong().coerceIn(180_000L, 540_000L)
        return (durationMs - lead).coerceAtLeast(0)
    }

    fun due(positionMs: Long, durationMs: Long, chapters: List<com.dipash.app.core.data.sources.Chapter>): Boolean {
        val s = start(durationMs, chapters) ?: return false
        return positionMs >= s && positionMs < durationMs - 15_000
    }
}

/** Up to three speeds of the user's own, shown first on the Speed page; a long press on Speed steps through them. */
object SpeedPresets {
    const val MAX = 3
    fun decode(s: String?): List<Float> = s.orEmpty().split(',').mapNotNull { it.trim().toFloatOrNull() }
        .map { Speed.clamp(it) }.filter { kotlin.math.abs(it - 1f) > 0.001f }.distinct().sorted().take(MAX)
    fun encode(list: List<Float>): String = list.joinToString(",") { "%.2f".format(java.util.Locale.US, it) }
    fun has(list: List<Float>, v: Float) = list.any { kotlin.math.abs(it - v) < 0.001f }
    /** Adds [v] (never 1×, which is always there); null when it's already saved, is 1× or the list is full. */
    fun add(list: List<Float>, v: Float): List<Float>? {
        val c = Speed.clamp(v)
        if (kotlin.math.abs(c - 1f) < 0.001f || has(list, c) || list.size >= MAX) return null
        return (list + c).sorted()
    }
    fun remove(list: List<Float>, v: Float) = list.filterNot { kotlin.math.abs(it - v) < 0.001f }
    /** The long-press cycle: 1×, then each saved speed, then back to 1×. */
    fun next(list: List<Float>, current: Float): Float {
        val cycle = listOf(1f) + list
        val i = cycle.indexOfFirst { kotlin.math.abs(it - current) < 0.001f }
        return if (i < 0) 1f else cycle[(i + 1) % cycle.size]
    }
}

/** What a downward swipe in the middle of the picture does (Settings → Player). Off by default. */
enum class SwipeDownAction(val label: String, val short: String, val line: String) {
    Off("Off", "Off", "Nothing happens"),
    Hide("Hide controls", "Hide", "Hides the controls, or closes an open panel"),
    Rotation("Lock rotation", "Rotation", "Keeps the picture the way it is now; swipe again to let it turn"),
    Pip("Picture-in-picture", "PiP", "Shrinks the video into a small window");
    companion object { fun parse(s: String?) = entries.firstOrNull { it.name == s } ?: Off }
}

/** How far ahead the player reads. Large rides out slow connections at the cost of memory and some battery. */
enum class BufferSize(val label: String, val line: String, val minMs: Int, val maxMs: Int, val targetBytes: Int) {
    Normal("Normal", "30 to 90 seconds ahead", 30_000, 90_000, -1),
    Large("Large", "1 to 4 minutes ahead, for slow connections; uses more memory", 60_000, 240_000, 192 * 1024 * 1024);
    companion object { fun parse(s: String?) = entries.firstOrNull { it.name == s } ?: Normal }
}
