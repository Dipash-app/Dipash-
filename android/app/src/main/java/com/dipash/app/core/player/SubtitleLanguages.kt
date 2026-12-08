package com.dipash.app.core.player

import java.util.Locale

/** Which subtitle tracks the menu lists straight away: the user's languages, and anything it can't tell. */
object SubtitleLanguages {
    /**
     * True for a track in one of [preferred] ("en", "hi"…; the audio languages in Settings), and for tracks with no
     * language (most loaded files). With no preference, every track.
     */
    fun preferred(language: String?, @Suppress("UNUSED_PARAMETER") id: String?, preferred: List<String>): Boolean {
        if (preferred.isEmpty()) return true
        val l = language?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "und" && it != "unknown" } ?: return true
        val code = key(l) ?: return true
        return preferred.any { key(it.lowercase()) == code }
    }

    /** "en", "eng", "en-US", "English" → "eng"; null when it isn't a language. */
    private fun key(s: String): String? {
        val base = s.substringBefore('-').substringBefore('_').trim()
        if (base.length in 2..3) return runCatching { Locale(base).isO3Language }.getOrNull()?.ifEmpty { null } ?: base
        // A name such as "English" (some add-ons send names).
        return Locale.getAvailableLocales().firstOrNull { it.getDisplayLanguage(Locale.ENGLISH).equals(base, true) }
            ?.let { runCatching { it.isO3Language }.getOrNull() }
    }
}
