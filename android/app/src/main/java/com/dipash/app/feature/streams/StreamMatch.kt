package com.dipash.app.feature.streams

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams

/**
 * Spots streams an add-on sent that are probably another title: add-ons match torrents by name and sometimes accept
 * a loose match (owner: "Werewolf by Night" and a 1977 Hulk TV film listed for The Incredible Hulk, 2008). Three
 * signs, from the file name and description: a different IMDb id written in it; for films, a year written in it that
 * is more than a year off (years that are part of the title itself don't count); none of the title's words in it.
 * Such streams are never picked by one-tap Play or Prepare links (unless every stream looks like that, e.g. a title
 * whose files use another name), and the source list marks them "Probably another title".
 */
object StreamMatch {
    data class Expected(val name: String, val year: Int?, val imdbId: String?, val movie: Boolean)

    private val STOP = setOf("the", "a", "an", "of", "and", "by", "in", "on", "to", "at", "for", "part", "de", "la", "le", "el")
    private val IMDB = Regex("tt\\d{7,9}")
    private val FILE = Regex("\\.(mkv|mp4|avi|m4v|ts|webm|mov)\\b", RegexOption.IGNORE_CASE)
    private val ROMAN = setOf("ii", "iii", "iv", "vi", "vii", "viii", "ix")
    private val YEAR = Regex("(?<![0-9])(19[2-9][0-9]|20[0-9][0-9])(?![0-9])")

    fun expected(t: StreamTarget): Expected = Expected(
        name = t.showName ?: t.title,
        year = t.year?.take(4)?.toIntOrNull(),
        imdbId = t.videoId.substringBefore(':').takeIf { it.startsWith("tt") },
        movie = t.episode == null,
    )

    private fun words(s: String): List<String> =
        java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
            .replace("&", " and ").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

    /** Why [s] is probably another title, or null when it looks right (or can't be told). */
    fun mismatch(s: AddonStream, e: Expected): String? {
        val text = listOfNotNull(s.filename, s.description, s.name).joinToString(" ")
        if (text.isBlank()) return null
        val other = IMDB.findAll(text).map { it.value }.toSet()
        if (e.imdbId != null && other.isNotEmpty() && e.imdbId !in other) return "A different IMDb title"
        // The year and title checks need a file name to judge by; some add-ons only describe quality and size.
        val fileText = listOfNotNull(s.filename, s.description?.takeIf { FILE.containsMatchIn(it) }).joinToString(" ")
        if (fileText.isBlank()) return null
        val titleWords = words(e.name)
        if (e.movie && e.year != null) {
            val inTitle = titleWords.mapNotNull { it.toIntOrNull() }.toSet()
            val years = YEAR.findAll(fileText).map { it.value.toInt() }.filter { it !in inTitle }.toList()
            if (years.isNotEmpty() && years.none { kotlin.math.abs(it - e.year) <= 1 }) return "From ${years.first()}, not ${e.year}"
        }
        if (e.movie && titleWords.none { it.toIntOrNull() != null || it in ROMAN }) {
            // A sequel whose name starts with the film's: "Insidious Chapter 2" or "Insidious 2" listed for Insidious (2010).
            val fw = words(listOfNotNull(s.filename).joinToString(" ").ifBlank { fileText })
            if (titleWords.isNotEmpty() && fw.size > titleWords.size && fw.take(titleWords.size) == titleWords) {
                val next = fw[titleWords.size]
                val n = next.toIntOrNull()
                if (n != null && n in 2..12 || next in ROMAN || next == "chapter") return "Probably a sequel"
            }
        }
        val significant = titleWords.filter { it !in STOP && (it.length > 1 || it.toIntOrNull() != null) }
        if (significant.isNotEmpty()) {
            val have = words(fileText).toSet()
            if (significant.none { it in have }) return "The title doesn't match"
        }
        return null
    }

    /** [groups] without the probable other titles, unless that would leave nothing. */
    fun screen(groups: List<AddonStreams>, e: Expected): List<AddonStreams> {
        val kept = groups.map { g -> g.copy(streams = g.streams.filter { mismatch(it, e) == null }) }
        return if (kept.any { it.streams.isNotEmpty() } || groups.all { it.streams.isEmpty() }) kept else groups
    }
}

/** Whether an add-on's stream is the file a moment was saved in: the same release name (case and separators ignored). */
object MomentFile {
    private fun norm(t: String) = t.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
    fun release(s: AddonStream): String? = s.filename ?: s.description?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
    fun same(s: AddonStream, saved: String): Boolean = release(s)?.let { norm(it) == norm(saved) && norm(saved).length >= 8 } == true
}
