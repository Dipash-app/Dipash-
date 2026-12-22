package com.dipash.app.feature.streams

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams

/**
 * Spots streams an add-on sent that are probably another title: add-ons match torrents by name and sometimes accept
 * a loose match (owner: "Werewolf by Night" and a 1977 Hulk TV film listed for The Incredible Hulk, 2008; later a
 * Sorcerer's Stone file listed, and played, for Chamber of Secrets). Signs, from the file name and description:
 * - a different IMDb id written in it;
 * - for films, a year written in it that is more than a year off (years that are part of the title itself don't count);
 * - for films, a different part or sequel number ("Part 1" for Part 2, "2" for 3), even a year apart;
 * - for films whose year isn't written exactly: the file's own title (before the year or quality tags) lacks the
 *   title's distinguishing words (2 or more, or half of them) and has other title words instead (Sorcerer's Stone,
 *   2001, for Chamber of Secrets, 2002). Collections ("Complete Collection 2001-2011") are left alone: the right film
 *   is chosen inside them ([fileMismatch], used by the debrid services);
 * - none of the title's words in it.
 * Such streams are never picked by one-tap Play, Prepare links or downloads, and the source list marks them "Probably
 * another title". Only when every stream lacks the title's words (files under another name, a foreign title) does
 * one-tap Play still choose among those; a stream that is clearly another film is never played without a tap.
 */
object StreamMatch {
    data class Expected(val name: String, val year: Int?, val imdbId: String?, val movie: Boolean)

    private class Verdict(val reason: String, val strong: Boolean)

    private val STOP = setOf("the", "a", "an", "of", "and", "by", "in", "on", "to", "at", "for", "part", "de", "la", "le", "el")
    private val IMDB = Regex("tt\\d{7,9}")
    private val FILE = Regex("\\.(mkv|mp4|avi|m4v|ts|webm|mov)\\b", RegexOption.IGNORE_CASE)
    private val ROMAN = setOf("ii", "iii", "iv", "vi", "vii", "viii", "ix")
    private val ROMAN_VALUE = mapOf("ii" to 2, "iii" to 3, "iv" to 4, "v" to 5, "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9, "x" to 10)
    private val YEAR = Regex("(?<![0-9])(19[2-9][0-9]|20[0-9][0-9])(?![0-9])")
    /** A year range or "1-8" in a name: a collection. */
    private val RANGE = Regex("(?<![0-9])(?:(?:19|20)[0-9]{2}\\s*[-–]\\s*(?:19|20)?[0-9]{2}|[1-9]\\s*[-–]\\s*[1-9][0-9]?)(?![0-9])")
    private val PACK = setOf("collection", "complete", "pack", "saga", "trilogy", "duology", "quadrilogy", "pentalogy", "hexalogy",
        "anthology", "boxset", "box", "filmography", "franchise", "integrale", "movies", "films")
    /** Where a release name's title ends: quality, source, codec and edition tags. */
    private val TAGS = setOf("480p", "576p", "720p", "1080p", "1080i", "2160p", "4k", "uhd", "hd", "fhd", "bluray", "blu", "bdrip",
        "brrip", "bdremux", "remux", "web", "webdl", "webrip", "hdrip", "dvdrip", "dvd", "hdtv", "hdr", "hdr10", "dv", "x264",
        "x265", "h264", "h265", "hevc", "avc", "xvid", "aac", "ac3", "eac3", "dts", "ddp", "dd", "atmos", "truehd", "amzn", "nf",
        "dsnp", "hmax", "atvp", "proper", "repack", "extended", "unrated", "remastered", "imax", "directors", "theatrical",
        "multi", "dual", "dubbed", "subbed", "msubs", "esubs", "10bit", "8bit", "mkv", "mp4", "avi")

    fun expected(t: StreamTarget): Expected = Expected(
        name = t.showName ?: t.title,
        year = t.year?.take(4)?.toIntOrNull(),
        imdbId = t.videoId.substringBefore(':').takeIf { it.startsWith("tt") },
        movie = t.episode == null,
    )

    private fun words(s: String): List<String> =
        java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
            .replace("&", " and ").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

    private fun significant(titleWords: List<String>) = titleWords.filter { it !in STOP && (it.length > 1 || it.toIntOrNull() != null) }

    /** Part or sequel numbers in [w]: 1–12 and roman numerals, not years. */
    private fun partNumbers(w: List<String>): Set<Int> =
        w.mapNotNull { x -> x.toIntOrNull()?.takeIf { it in 1..12 } ?: ROMAN_VALUE[x] }.toSet()

    /** The file's own title: its words before the first year that isn't part of the title, or the first tag. */
    private fun ownTitle(name: String, titleYears: Set<Int>): List<String> {
        val w = words(name.replace(FILE, " "))
        val end = w.indexOfFirst { x ->
            x in TAGS || (YEAR.matches(x) && x.toInt() !in titleYears) || x.matches(Regex("s[0-9]{1,2}e[0-9]{1,3}"))
        }
        return if (end < 0) w else w.take(end)
    }

    private fun isPack(name: String, own: List<String>) = RANGE.containsMatchIn(name) || own.any { it in PACK }

    /** The line of the file name: the add-on's filename, else a description line naming a video file. */
    private fun fileLine(s: AddonStream): String? = s.filename?.takeIf { it.isNotBlank() }
        ?: s.description?.lineSequence()?.firstOrNull { FILE.containsMatchIn(it) }

    /** Why [s] is probably another title, or null when it looks right (or can't be told). */
    fun mismatch(s: AddonStream, e: Expected): String? = verdict(s, e)?.reason

    /**
     * Why a file inside a torrent (its path or name) is probably not this film, or null. For the debrid services, which
     * choose the file to play when the add-on didn't name one: a collection's other films are skipped.
     */
    fun fileMismatch(path: String, e: Expected): String? {
        val name = path.substringAfterLast('/')
        return verdict(AddonStream("", null, null, null, null, null, name, null, null, emptyMap(), emptyList()), e)?.reason
    }

    private fun verdict(s: AddonStream, e: Expected): Verdict? {
        val text = listOfNotNull(s.filename, s.description, s.name).joinToString(" ")
        if (text.isBlank()) return null
        val other = IMDB.findAll(text).map { it.value }.toSet()
        if (e.imdbId != null && other.isNotEmpty() && e.imdbId !in other) return Verdict("A different IMDb title", true)
        // The year and title checks need a file name to judge by; some add-ons only describe quality and size.
        val fileText = listOfNotNull(s.filename, s.description?.takeIf { FILE.containsMatchIn(it) }).joinToString(" ")
        if (fileText.isBlank()) return null
        val titleWords = words(e.name)
        val titleYears = titleWords.mapNotNull { it.toIntOrNull() }.toSet()
        val significant = significant(titleWords)
        var exactYear = false
        if (e.movie && e.year != null) {
            val years = YEAR.findAll(fileText).map { it.value.toInt() }.filter { it !in titleYears }.toList()
            if (years.isNotEmpty() && years.none { kotlin.math.abs(it - e.year) <= 1 }) return Verdict("From ${years.first()}, not ${e.year}", true)
            exactYear = e.year in years
        }
        if (e.movie && titleWords.none { it.toIntOrNull() != null || it in ROMAN }) {
            // A sequel whose name starts with the film's: "Insidious Chapter 2" or "Insidious 2" listed for Insidious (2010).
            val fw = words(listOfNotNull(s.filename).joinToString(" ").ifBlank { fileText })
            if (titleWords.isNotEmpty() && fw.size > titleWords.size && fw.take(titleWords.size) == titleWords) {
                val next = fw[titleWords.size]
                val n = next.toIntOrNull()
                if (n != null && n in 2..12 || next in ROMAN || next == "chapter") return Verdict("Probably a sequel", true)
            }
        }
        val line = fileLine(s)
        if (e.movie && line != null && significant.isNotEmpty()) {
            val own = ownTitle(line, titleYears)
            if (own.isNotEmpty() && !isPack(line, own)) {
                // "Deathly Hallows Part 1" for Part 2, "Toy Story 2" for Toy Story 3.
                val want = partNumbers(titleWords)
                val got = partNumbers(own)
                if (want.isNotEmpty() && got.isNotEmpty() && want.none { it in got }) return Verdict("Another part (${got.min()}, not ${want.min()})", true)
                if (!exactYear) {
                    val ownSet = own.toSet()
                    val missing = significant.filter { it !in ownSet }
                    val extra = own.filter { it !in STOP && it !in titleWords && (it.length > 1 || it.toIntOrNull() != null) }
                    // Only when some title words are there (a shared franchise name); with none, the weak check below
                    // applies, so a file under a foreign title can still play when nothing else does.
                    if (extra.isNotEmpty() && missing.size < significant.size &&
                        (missing.size >= 2 || missing.isNotEmpty() && missing.size * 2 >= significant.size)) {
                        return Verdict("Probably another film", true)
                    }
                }
            }
        }
        if (significant.isNotEmpty()) {
            val have = words(fileText).toSet()
            // Weak: the file may simply use another name (a foreign or alternate title).
            if (significant.none { it in have }) return Verdict("The title doesn't match", false)
        }
        return null
    }

    /**
     * [groups] without the probable other titles. When nothing is left, streams that only lack the title's words are
     * kept (files under another name); streams that are clearly another title never are, so one-tap Play opens the
     * list instead of playing the wrong film.
     */
    fun screen(groups: List<AddonStreams>, e: Expected): List<AddonStreams> {
        val v = groups.map { g -> g.streams.map { it to verdict(it, e) } }
        val kept = groups.mapIndexed { i, g -> g.copy(streams = v[i].filter { it.second == null }.map { it.first }) }
        if (kept.any { it.streams.isNotEmpty() } || groups.all { it.streams.isEmpty() }) return kept
        return groups.mapIndexed { i, g -> g.copy(streams = v[i].filter { it.second?.strong == false }.map { it.first }) }
    }

    /** Whether [screen] left nothing although add-ons did send streams: every one looked like another title. */
    fun onlyOtherTitles(groups: List<AddonStreams>, e: Expected): Boolean =
        groups.any { it.streams.isNotEmpty() } && screen(groups, e).all { it.streams.isEmpty() }
}

/** Whether an add-on's stream is the file a moment was saved in: the same release name (case and separators ignored). */
object MomentFile {
    private fun norm(t: String) = t.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
    fun release(s: AddonStream): String? = s.filename ?: s.description?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
    fun same(s: AddonStream, saved: String): Boolean = release(s)?.let { norm(it) == norm(saved) && norm(saved).length >= 8 } == true
}
