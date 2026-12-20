package com.dipash.app.core.data.metadata

import com.dipash.app.core.model.Title
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Cinema Journal facts built only from data already fetched (Wikidata, Wikipedia, TMDB): Beyond the Frame's timeline and
 * the title page's Before You Watch. Nothing is guessed: a line with no real value is left out.
 */

/** One dated point in a film's life. [date] is yyyy-MM-dd (Jan 1 or Dec 31 when only the year is known; [dateText] is then the year). */
data class Milestone(
    val date: String,
    val dateText: String,
    val label: String,
    /** The magazine section whose passage opens under it, if the article has one. */
    val category: FrameCategory? = null,
    val image: String? = null,
    val link: String? = null,
) {
    val year: Int get() = date.take(4).toIntOrNull() ?: 0
}

object Timeline {
    /** The smallest number of dated points worth a timeline. */
    const val MIN = 3

    /** A year with no day sorts at its start, or at its end for things that come after a release (awards, sequels). */
    private fun yearOnly(y: Int, late: Boolean = false) = if (late) "%04d-12-31".format(y) else "%04d-01-01".format(y)

    private fun tmdbDate(iso: String): String = runCatching {
        LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))
    }.getOrDefault(iso.take(4))

    private fun country(code: String): String = Locale("", code).getDisplayCountry(Locale.ENGLISH).ifEmpty { code }

    /** The film's dated milestones, oldest first, or empty when there are fewer than [MIN]. */
    fun build(a: FrameArticle?, releases: List<TmdbRelease>, still: (Int) -> String? = { null }): List<Milestone> {
        val f = a?.facts
        val out = ArrayList<Milestone>()
        f?.basedOn?.firstOrNull()?.let { w ->
            w.year?.let { y -> out += Milestone(yearOnly(y), y.toString(), "${w.name} is published" + (w.authors.firstOrNull()?.let { " (${it.name})" } ?: ""), null, w.cover ?: w.image, w.openLibraryUrl ?: w.wiki) }
        }
        f?.filmingStart?.let { out += Milestone(it, FrameParsing.dateLabel(it), "Filming begins", FrameCategory.BehindTheScenes) }
        f?.filmingEnd?.let { out += Milestone(it, FrameParsing.dateLabel(it), "Filming wraps", FrameCategory.BehindTheScenes) }
        // Premieres: TMDB's festival notes first, else Wikidata's first dated release with its place.
        val premiere = releases.filter { it.type == 1 }.minByOrNull { it.date }
        val cinemas = releases.filter { it.type == 3 || it.type == 2 }.minByOrNull { it.date }
        premiere?.let { p -> out += Milestone(p.date, tmdbDate(p.date), p.note?.let { "Premieres at $it" } ?: "World premiere in ${country(p.country)}", FrameCategory.Legacy) }
        cinemas?.takeIf { c -> premiere == null || c.date != premiere.date }?.let { c ->
            out += Milestone(c.date, tmdbDate(c.date), "Opens in cinemas in ${country(c.country)}", FrameCategory.Legacy)
        }
        if (premiere == null && cinemas == null) f?.releases?.firstOrNull()?.let { r ->
            out += Milestone(r.date, FrameParsing.dateLabel(r.date), "First released" + (r.place?.let { " in $it" } ?: ""), FrameCategory.Legacy)
        }
        f?.soundtrack?.year?.let { y -> out += Milestone(yearOnly(y, late = true), y.toString(), "The soundtrack album ${f.soundtrack.name} is released", FrameCategory.SoundAndVision, f.soundtrack.cover, f.soundtrack.page) }
        // Awards: one point per ceremony, with how many it won there.
        f?.awards.orEmpty().filter { it.year != null }.groupBy { it.ceremony ?: it.year.toString() }.values
            .sortedBy { it.first().year }.take(4).forEach { g ->
                val aw = g.first()
                val what = if (g.size == 1) "Wins the ${aw.name}" else "Wins ${g.size} awards, including the ${aw.name}"
                out += Milestone(yearOnly(aw.year!!, late = true), aw.year.toString(), what + (aw.ceremony?.let { " at the $it" } ?: ""), FrameCategory.Legacy, null, aw.wiki)
            }
        f?.followedBy?.forEach { n -> n.year?.let { y -> out += Milestone(yearOnly(y, late = true), y.toString(), "Followed by ${n.name}", null, null, n.wiki) } }
        val sorted = out.distinctBy { it.label }.sortedBy { it.date }
            .mapIndexed { i, m -> if (m.image == null && m.category != null) m.copy(image = still(i)) else m }
        return if (sorted.size >= MIN) sorted else emptyList()
    }
}

/** Before You Watch: spoiler-free facts for a film not watched yet. */
data class BeforeYouWatch(
    val runtimeMinutes: Int?,
    /** "10:42 pm" if started now. */
    val endsAround: String?,
    val certification: String?,
    val advice: String?,
    val mood: List<String>,
    val ratings: String?,
    /** "Part 2 of The Island Trilogy" and the film it begins with (to open), when it isn't the first. */
    val collection: String?,
    val startWith: Title?,
    val basedOn: String?,
    val subject: String?,
    val language: String?,
    val style: String?,
) {
    /** Worth a card only with a few real lines. */
    val worthShowing: Boolean get() = listOfNotNull(runtimeMinutes, certification, ratings, collection, basedOn, subject, language, style).size + (if (mood.isNotEmpty()) 1 else 0) >= 3

    companion object {
        private val HM = Regex("""(?:(\d+)\s*h)?\s*(?:(\d+)\s*m)?""")

        /** "2h 4m", "124 min", "1 h" → minutes. */
        fun minutes(runtime: String?): Int? {
            val r = runtime?.trim()?.lowercase(Locale.ROOT) ?: return null
            Regex("""^(\d+)\s*min""").find(r)?.let { return it.groupValues[1].toIntOrNull()?.takeIf { m -> m > 0 } }
            val m = HM.matchEntire(r) ?: return null
            val total = (m.groupValues[1].toIntOrNull() ?: 0) * 60 + (m.groupValues[2].toIntOrNull() ?: 0)
            return total.takeIf { it > 0 }
        }

        fun build(
            title: Title,
            runtime: String?,
            extras: TmdbExtras?,
            ratings: List<ExternalRating>,
            frame: FrameArticle?,
            signature: DirectorSignature?,
            now: LocalTime = LocalTime.now(),
        ): BeforeYouWatch {
            val mins = minutes(runtime)
            val ends = mins?.let { now.plusMinutes(it.toLong()).format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)).lowercase(Locale.ENGLISH) }
            val cert = extras?.certification
            val col = extras?.collection?.takeIf { it.parts.size > 1 }
            val selfId = extras?.tmdbId
            val parts = col?.parts.orEmpty()
            val index = parts.indexOfFirst { Tmdb.parseTitleId(it.id)?.second == selfId || it.id == title.id }
            val collection = if (col != null && index >= 0) "Part ${index + 1} of ${parts.size} in ${col.name}" else null
            val startWith = if (index > 0) parts.first() else null
            val work = frame?.facts?.basedOn?.firstOrNull()
            val basedOn = work?.let { w -> w.name + (w.year?.let { " ($it)" } ?: "") + (w.authors.firstOrNull()?.let { " by ${it.name}" } ?: "") }
            val lang = extras?.originalLanguage?.takeIf { it.isNotBlank() && it != "xx" }?.let { Locale(it).getDisplayLanguage(Locale.ENGLISH).takeIf { n -> n.isNotBlank() && n != it } }
            val scores = ratings.take(3).joinToString(" · ") { "${it.source.label} ${it.display}" }.ifEmpty { title.rating?.let { "%.1f".format(Locale.US, it) + " on Cinemeta" } }
            return BeforeYouWatch(
                runtimeMinutes = mins, endsAround = ends,
                certification = cert?.code, advice = cert?.reasons?.takeIf { it.isNotEmpty() }?.joinToString(" · "),
                mood = (title.genres + extras?.keywords.orEmpty().map { it.name }).map { it.lowercase(Locale.ROOT) }.distinct().take(8),
                ratings = scores, collection = collection, startWith = startWith, basedOn = basedOn,
                subject = frame?.facts?.subjects?.firstOrNull(), language = lang, style = signature?.styleLine(selfId),
            )
        }
    }
}
