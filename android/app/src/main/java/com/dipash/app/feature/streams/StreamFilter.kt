package com.dipash.app.feature.streams

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams

/**
 * Stream filters (Settings → Streaming, kept on this device): words to hide (CAM, HDTS), words to put first (Hindi,
 * AMZN) and an optional largest file size. Words match whole words, or phrases of whole words, in the release text
 * (the add-on's name, description and file name) with the film's or show's own title taken out first, so hiding
 * "Hindi" doesn't hide "Hindi Medium" and preferring "Amazon" doesn't pick a film called "Amazon". A preferred
 * language word also matches a stream whose add-on lists that language (a flag or a code). Files with no size are
 * kept: a filter never hides what it can't read.
 */
data class StreamFilter(
    val hide: List<String> = emptyList(),
    val prefer: List<String> = emptyList(),
    /** Largest file to use, in GB; null: any size. */
    val maxGb: Double? = null,
) {
    val isEmpty: Boolean get() = hide.isEmpty() && prefer.isEmpty() && maxGb == null

    private val hidePhrases = hide.map(::words).filter { it.isNotEmpty() }
    private val preferPhrases = prefer.map(::words).filter { it.isNotEmpty() }

    /** The release text's words, without the title's own words where they appear in order. */
    fun releaseWords(s: AddonStream, title: String?): List<String> {
        val w = words(listOfNotNull(s.name, s.description, s.filename).joinToString(" "))
        val t = title?.let(::words).orEmpty()
        if (t.isEmpty()) return w
        val out = ArrayList<String>(w.size)
        var i = 0
        while (i < w.size) {
            if (i + t.size <= w.size && w.subList(i, i + t.size) == t) i += t.size else { out += w[i]; i++ }
        }
        return out
    }

    /** Why this filter hides [s] ("CAM", "over 4 GB"), or null to keep it. */
    fun hides(s: AddonStream, title: String?): String? {
        maxGb?.let { max -> if (over(s, max) == true) return "over ${gb(max)}" }
        if (hidePhrases.isEmpty()) return null
        val w = releaseWords(s, title)
        val i = hidePhrases.indexOfFirst { contains(w, it) }
        return if (i >= 0) hide[i] else null
    }

    /** Place of the first preferred word [s] has (0 is best), or [prefer]'s size when it has none. */
    fun preferRank(s: AddonStream, title: String?): Int {
        if (preferPhrases.isEmpty()) return 0
        val w = releaseWords(s, title)
        val langs = s.info().languages.mapNotNull(::languageWord).toSet()
        val i = preferPhrases.indexOfFirst { contains(w, it) || (it.size == 1 && it[0] in langs) }
        return if (i >= 0) i else preferPhrases.size
    }

    /** Whether [s] has one of the preferred words (always true with none set). */
    fun preferred(s: AddonStream, title: String?) = preferRank(s, title) < preferPhrases.size || preferPhrases.isEmpty()

    /** [groups] without hidden streams, preferred ones first within each add-on, and how many were hidden. */
    fun apply(groups: List<AddonStreams>, title: String?): Pair<List<AddonStreams>, Int> {
        if (isEmpty) return groups to 0
        var hidden = 0
        val out = groups.map { g ->
            val kept = g.streams.filter { s -> (s.isAction || hides(s, title) == null).also { if (!it) hidden++ } }
            g.copy(streams = if (preferPhrases.isEmpty()) kept else kept.withIndex().sortedWith(compareBy({ preferRank(it.value, title) }, { it.index })).map { it.value })
        }
        return out to hidden
    }

    companion object {
        private val PACK = Regex("(?i)(?<![a-z0-9])(?:s\\d{1,2}(?![ ._-]?e\\d)(?:[ ._-]?-[ ._-]?s?\\d{1,2})?|season[ ._-]?\\d{1,2}(?![ ._-]?(?:e|episode)[ ._-]?\\d)|complete|seasons?[ ._-]\\d+[ ._-]?-[ ._-]?\\d+)(?![a-z0-9])")
        private val EPISODE_ONLY = Regex("(?i)s\\d{1,2}[ ._-]?e\\d{1,3}")

        /**
         * The size of the file itself in GB, or null when it isn't known. The add-on's exact file size (videoSize)
         * counts; a size read from the text of a season pack ("Show S01 1080p", "Complete") is often the whole pack's,
         * so it counts as unknown and a size limit never hides a good episode for it.
         */
        fun fileGb(s: AddonStream): Double? {
            s.videoSize?.let { return it / 1_073_741_824.0 }
            if (packListed(s)) return null
            return StreamPicker.sizeGb(s.info().size)
        }

        /** Whether the text has a season-pack line, so a size read from it may be the whole pack's. */
        fun packListed(s: AddonStream): Boolean =
            listOfNotNull(s.name, s.description, s.filename).joinToString("\n").lineSequence()
                .any { line -> PACK.containsMatchIn(line) && !EPISODE_ONLY.containsMatchIn(line) }

        /**
         * Whether [s] is over [limitGb]: true, false, or null when it can't be told. A pack's size is an upper bound for
         * the episode, so a shown size within the limit means the file is within it too; only a pack-listed size over
         * the limit (with no exact file size from the add-on) is unknown.
         */
        fun over(s: AddonStream, limitGb: Double): Boolean? {
            s.videoSize?.let { return it / 1_073_741_824.0 > limitGb }
            val shown = StreamPicker.sizeGb(s.info().size) ?: return null
            if (shown <= limitGb) return false
            return if (packListed(s)) null else true
        }

        /** Largest-size choices offered in Settings (null: any size). */
        val SIZES: List<Double?> = listOf(null, 2.0, 4.0, 8.0, 15.0)

        fun gb(v: Double) = if (v % 1.0 == 0.0) "${v.toInt()} GB" else "$v GB"

        /** "CAM, HDTS ,hdts" → ["CAM", "HDTS"]: trimmed, case-insensitive duplicates and empty entries dropped. */
        fun parseWords(text: String): List<String> =
            text.split(',', '\n').map { it.trim().take(30) }.filter { words(it).isNotEmpty() }.distinctBy { words(it) }.take(20)

        internal fun words(s: String): List<String> =
            java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
                .split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

        private fun contains(w: List<String>, phrase: List<String>): Boolean {
            if (phrase.size > w.size) return false
            for (i in 0..w.size - phrase.size) if (w.subList(i, i + phrase.size) == phrase) return true
            return false
        }

        /** "hi" → "hindi": the English name of a language code, for matching a preferred word. */
        private fun languageWord(code: String): String? =
            runCatching { java.util.Locale(code).getDisplayLanguage(java.util.Locale.ENGLISH) }.getOrNull()
                ?.takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }?.let { words(it).firstOrNull() }
    }
}
