package com.dipash.app.feature.streams

import com.dipash.app.core.data.addons.AddonStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Binge match: when the next episode of a show starts, one-tap Play prefers the same release as the episode
 * before (same release group, same quality), so audio, subtitles and picture stay the same across a season.
 * Only a tie-break inside [StreamPicker]: the one-tap order, the rules and "ready at once" always come first.
 * Remembered while the app runs, per show.
 */
object BingeMatch {
    /** What made the last episode's release: its group ("NTb", "FLUX") and resolution ("1080p"). */
    data class Like(val group: String, val resolution: String?)

    private val last = ConcurrentHashMap<String, Like>()

    /** The release last played for this show, or null. */
    fun likeFor(showId: String?): Like? = showId?.let { last[it] }

    /** Notes the stream that started for an episode of [showId]. A release with no group clears it. */
    fun played(showId: String?, stream: AddonStream) {
        showId ?: return
        val g = group(stream)
        if (g == null) last.remove(showId) else last[showId] = Like(g, stream.info().resolution)
    }

    /** True when [stream] is the same release group (and quality, when known) as [like]. */
    fun same(stream: AddonStream, like: Like?): Boolean {
        like ?: return false
        val g = group(stream) ?: return false
        if (!g.equals(like.group, ignoreCase = true)) return false
        val r = stream.info().resolution
        return like.resolution == null || r == null || r == like.resolution
    }

    fun group(s: AddonStream): String? =
        releaseGroup(s.filename) ?: s.description?.lineSequence()?.mapNotNull { releaseGroup(it.trim()) }?.firstOrNull()

    /** Words that end a release name but aren't a group ("WEB-DL", "DD5.1", "x264"…). */
    private val NOT_GROUPS = setOf(
        "dl", "rip", "web", "webdl", "webrip", "hdtv", "bluray", "remux", "x264", "x265", "h264", "h265", "hevc", "avc", "av1",
        "aac", "ac3", "dts", "ddp", "atmos", "hdr", "hdr10", "dv", "sdr", "1080p", "720p", "2160p", "480p", "4k", "uhd",
        "mkv", "mp4", "avi", "multi", "dual", "proper", "repack", "eng", "hin", "sub", "subs", "esub", "esubs", "audio",
    )

    private val TAIL = Regex("-([A-Za-z0-9][A-Za-z0-9_]{1,15})(?:\\[[^\\]]*\\])?(?:\\.(?:mkv|mp4|avi|m4v|ts|webm))?\\s*$", RegexOption.IGNORE_CASE)
    private val LEAD = Regex("^\\[([A-Za-z0-9][A-Za-z0-9 ._-]{1,20})\\]")

    /**
     * The release group of a release name: "Show.S01E02.1080p.WEB-DL.DDP5.1.H.264-NTb.mkv" → "NTb", or the
     * leading "[Group]" used for anime. Null when there is none or it's only a format word.
     */
    fun releaseGroup(name: String?): String? {
        val n = name?.trim()?.substringAfterLast('/')?.takeIf { it.isNotEmpty() } ?: return null
        // A release name has no spaces between words (dots instead); a sentence isn't one.
        if (n.count { it == ' ' } > 2 && !n.startsWith("[")) return null
        TAIL.find(n)?.groupValues?.get(1)?.takeIf { it.lowercase() !in NOT_GROUPS && !it.all(Char::isDigit) }?.let { return it }
        return LEAD.find(n)?.groupValues?.get(1)?.trim()?.takeIf { it.lowercase() !in NOT_GROUPS }
    }
}
