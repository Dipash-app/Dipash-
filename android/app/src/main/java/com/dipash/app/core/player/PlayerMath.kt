package com.dipash.app.core.player

import androidx.media3.common.MimeTypes

/** Small pure helpers for the player, kept apart so they can be unit-tested. */
object PlayerMath {
    /** Where a relative seek lands, kept inside the video (duration <= 0 means unknown/live). */
    fun seekTarget(position: Long, deltaMs: Long, duration: Long): Long {
        val target = (position + deltaMs).coerceAtLeast(0)
        return if (duration > 0) target.coerceAtMost(duration - 500).coerceAtLeast(0) else target
    }

    /** Whether [name] looks like a video file's name ("Film.2020.1080p.mkv"). */
    fun isVideoFileName(name: String): Boolean =
        Regex("\\.(mkv|mp4|m4v|avi|mov|webm|ts|m2ts|wmv)$", RegexOption.IGNORE_CASE).containsMatchIn(name.substringBefore('?'))

    /** Subtitle MIME type from a file name or URL path, or null if the player can't read it. */
    fun subtitleMime(name: String): String? {
        val n = name.substringBefore('?').lowercase()
        return when {
            n.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            n.endsWith(".vtt") || n.endsWith(".webvtt") -> MimeTypes.TEXT_VTT
            n.endsWith(".ass") || n.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            n.endsWith(".ttml") || n.endsWith(".dfxp") || n.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            else -> null
        }
    }

    /** "Hindi · AC3 5.1" style label for an audio track; falls back to "Track 2". */
    fun audioLabel(f: androidx.media3.common.Format, index: Int): String {
        val lang = f.language?.takeIf { it != "und" }?.let { code ->
            java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.ENGLISH).takeIf { it.isNotEmpty() && it != code } ?: code
        }
        val codec = when (f.sampleMimeType) {
            MimeTypes.AUDIO_AC3 -> "Dolby Digital"; MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "DD+"
            MimeTypes.AUDIO_TRUEHD -> "TrueHD"; MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS -> "DTS"
            MimeTypes.AUDIO_AAC -> "AAC"; MimeTypes.AUDIO_OPUS -> "Opus"; MimeTypes.AUDIO_FLAC -> "FLAC"; MimeTypes.AUDIO_MPEG -> "MP3"
            else -> null
        }
        val ch = when (f.channelCount) { 1 -> "Mono"; 2 -> "Stereo"; 6 -> "5.1"; 8 -> "7.1"; in 3..16 -> "${f.channelCount} ch"; else -> null }
        val parts = listOfNotNull(f.label?.takeIf { it.isNotBlank() && it != lang }, lang, listOfNotNull(codec, ch).joinToString(" ").ifEmpty { null })
        return parts.joinToString(" · ").ifEmpty { "Track ${index + 1}" }
    }

    /** Label for an accumulated double-tap seek, e.g. "+30 s" or "−10 s". */
    fun seekLabel(totalMs: Long): String = (if (totalMs < 0) "−" else "+") + "${kotlin.math.abs(totalMs) / 1000} s"

    /** What an auto-sync speed change means, in frame rates people see on releases; null when unchanged. */
    fun subtitleSpeedLabel(scale: Double): String? = when {
        kotlin.math.abs(scale - 1.0) < 1e-6 -> null
        kotlin.math.abs(scale - 25.0 / 23.976) < 1e-4 -> "speed fixed (timed for 25 fps, film 23.976)"
        kotlin.math.abs(scale - 23.976 / 25.0) < 1e-4 -> "speed fixed (timed for 23.976 fps, film 25)"
        kotlin.math.abs(scale - 25.0 / 24.0) < 1e-4 -> "speed fixed (timed for 25 fps, film 24)"
        kotlin.math.abs(scale - 24.0 / 25.0) < 1e-4 -> "speed fixed (timed for 24 fps, film 25)"
        else -> "speed fixed (%.2f%%)".format((scale - 1) * 100)
    }
}
