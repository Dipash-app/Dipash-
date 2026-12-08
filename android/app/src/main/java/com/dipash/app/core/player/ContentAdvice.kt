package com.dipash.app.core.player

/**
 * Per-category content advice from a rating board's own words (TMDB "descriptors"): "Strong violence" becomes
 * Violence · Strong, "Language" becomes Language with no level. A level is shown only when the board's text has one
 * of the listed words; nothing is guessed. The same rules are in Dipash for iPhone (Core/ContentAdvice.swift).
 */
object ContentAdvice {
    data class Item(val category: String, val level: String?)

    /** Level words, longest first, and how they're shown. */
    private val LEVELS = listOf(
        "very strong" to "Very strong", "extreme" to "Extreme", "graphic" to "Graphic", "intense" to "Intense",
        "strong" to "Strong", "moderate" to "Moderate", "mild" to "Mild",
    )

    /** Weakest to strongest, for keeping the stronger of two and ordering the list. */
    private val STRENGTH = listOf("Mild", "Moderate", "Strong", "Intense", "Very strong", "Graphic", "Extreme")

    private val CATEGORIES = listOf(
        "Language" to listOf("bad language", "language", "profanity", "swearing", "swear", "coarse", "linguagem", "palavr"),
        "Sex & nudity" to listOf("sexual", "sexo", "sex", "nudity", "nude", "nudez"),
        "Violence" to listOf("violen", "violên", "gore", "blood"),
        "Frightening" to listOf("threat", "horror", "fear", "frighten", "scary", "scare", "menace", "terror", "medo"),
        "Drugs & alcohol" to listOf("drug", "alcohol", "smok", "substance", "droga"),
        "Themes" to listOf("discriminat", "self-harm", "suicid", "theme", "temas"),
    )

    const val MAX = 5

    fun parse(reasons: List<String>): List<Item> {
        val found = LinkedHashMap<String, String?>()
        for (raw in reasons) {
            val text = raw.trim().lowercase()
            if (text.isEmpty()) continue
            var level: String? = null
            var rest = text
            for ((word, shown) in LEVELS) {
                val m = Regex("(^|[^\\p{L}])" + Regex.escape(word) + "($|[^\\p{L}])").find(text) ?: continue
                level = shown
                rest = (text.substring(0, m.range.first) + " " + text.substring(m.range.last + 1)).replace(Regex("\\s+"), " ").trim()
                break
            }
            rest = rest.trim(' ', ',', '-', '·')
            // A level word on its own says nothing about what kind of content: keep the board's word, no level.
            if (rest.isEmpty()) { level = null; rest = text }
            val category = CATEGORIES.firstOrNull { (_, keys) -> keys.any { rest.contains(it) } }?.first ?: capitalised(rest)
            if (found.containsKey(category)) {
                if (strength(level) > strength(found[category])) found[category] = level
            } else found[category] = level
        }
        val items = found.map { (c, l) -> Item(c, l) }
        val withLevel = items.filter { it.level != null }.sortedByDescending { strength(it.level) }
        return (withLevel + items.filter { it.level == null }).take(MAX)
    }

    /** -1 for no level, so any level beats none. */
    private fun strength(level: String?) = level?.let { STRENGTH.indexOf(it) } ?: -1

    private fun capitalised(s: String) = s.replaceFirstChar { it.uppercase() }

    /** The board that gives ratings in a country, for the line with the code; null when unknown or several. */
    fun board(country: String?, code: String? = null): String? = when (country?.uppercase()) {
        "IN" -> "CBFC"
        "GB" -> "BBFC"
        "US" -> if (code?.uppercase()?.startsWith("TV-") == true) "TV Parental Guidelines" else "MPA"
        "AU" -> "ACB"
        "NZ" -> "OFLC"
        "IE" -> "IFCO"
        "DE" -> "FSK"
        "BR" -> "ClassInd"
        "FR" -> "CNC"
        "NL" -> "Kijkwijzer"
        else -> null
    }
}
