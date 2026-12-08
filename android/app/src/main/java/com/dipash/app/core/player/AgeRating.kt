package com.dipash.app.core.player

/**
 * The age rating as the player carries it: "UA 16+|Violence|Language", with the country at the end when known
 * ("UA 16+|Violence|Language|~IN", or "~US~GB" when the reasons were borrowed from another country's board).
 * Kept as one string so it fits an Intent extra and a settings value; "|" can't appear in a rating code or a reason,
 * and a reason never starts with "~". Values saved before the country was added decode as before.
 */
data class AgeRating(
    val code: String,
    val reasons: List<String>,
    /** Where the code comes from ("IN"). */
    val country: String? = null,
    /** Where the reasons come from, when another country's board gave them (the code's board listed none). */
    val reasonsCountry: String? = null,
) {
    val reasonLine get() = reasons.joinToString(" · ").ifEmpty { null }
    /** Category and level, from the board's own words (see [ContentAdvice]). */
    val advice get() = ContentAdvice.parse(reasons)
    val board get() = ContentAdvice.board(country, code)
    /** "Warnings from BBFC" when the reasons came from a different board than the code. */
    val adviceSource get() = reasonsCountry?.takeIf { it != country && reasons.isNotEmpty() }
        ?.let { "Warnings from " + (ContentAdvice.board(it) ?: it) }

    companion object {
        /** How long the rating stays in the corner once the picture is up. */
        const val SHOW_MS = 6_000L

        fun encode(code: String, reasons: List<String>, country: String? = null, reasonsCountry: String? = null): String {
            val parts = (listOf(code) + reasons).map { it.replace("|", "/").trim().trimStart('~').trim() }.filter { it.isNotEmpty() }
            val place = country?.trim()?.takeIf { it.isNotEmpty() && parts.isNotEmpty() }?.let { c ->
                "~" + c + (reasonsCountry?.trim()?.takeIf { it.isNotEmpty() && it != c }?.let { "~$it" } ?: "")
            }
            return (parts + listOfNotNull(place)).joinToString("|")
        }

        fun decode(text: String?): AgeRating? {
            var parts = text?.split('|')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            var country: String? = null
            var reasonsCountry: String? = null
            if (parts.size > 1 && parts.last().startsWith("~")) {
                val place = parts.last().split('~').filter { it.isNotEmpty() }
                country = place.getOrNull(0)
                reasonsCountry = place.getOrNull(1)
                parts = parts.dropLast(1)
            }
            if (parts.isEmpty() || parts[0].startsWith("~")) return null
            return AgeRating(parts[0], parts.drop(1).take(8), country, reasonsCountry)
        }

        /** The IMDb id a player key belongs to ("tt0944947:3:9" → "tt0944947"), or null for files and server items. */
        fun titleOf(key: String): String? = key.takeIf { it.startsWith("tt") }?.substringBefore(':')
    }
}

/**
 * When the age rating is on screen: only once the picture is up and playing, never under the controls, and if the
 * controls cover it early it comes back for the time it had left (if at least [minLeft] remains). Times are passed in.
 */
class AgeSchedule(total: Long = AgeRating.SHOW_MS, private val minLeft: Long = 1_500) {
    private var left = total
    private var since = -1L
    val visible get() = since >= 0
    val remaining get() = left

    /** How long to keep it showing from [now], or 0 to hide it. */
    fun update(now: Long, canShow: Boolean): Long {
        val wasVisible = visible
        if (wasVisible) { left -= now - since; since = -1 }
        if (!canShow || left <= 0 || (!wasVisible && left < minLeft)) return 0
        since = now
        return left
    }
}
