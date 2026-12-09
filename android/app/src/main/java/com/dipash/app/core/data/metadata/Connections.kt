package com.dipash.app.core.data.metadata

import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** One title in a person's TMDB combined_credits (already filtered to real work). `role` is the character or job. */
data class CreditEntry(
    val mediaType: String,
    val tmdbId: Int,
    val name: String,
    val poster: String?,
    val year: String?,
    val popularity: Double,
    val voteCount: Int,
    val role: String?,
) {
    /** "movie:603" / "tv:1396": how titles are matched across people. */
    val key: String get() = Connections.key(mediaType, tmdbId)
    val type: TitleType get() = if (mediaType == "tv") TitleType.Series else TitleType.Movie
    fun toTitle() = Title(Tmdb.tmdbTitleId(type, tmdbId), type, name, poster = poster, year = year)
}

/** A person and their credits. */
data class PersonCredits(val id: Int, val name: String, val credits: List<CreditEntry>)

/** "Also together in…": a title and the people from this one who worked on it, in the order they were picked. */
data class Together(val entry: CreditEntry, val people: List<String>) {
    val line: String get() = people.joinToString(" · ")
}

/** A title the user finished, matched to its TMDB key ("movie:603"). */
data class FinishedRef(val key: String, val name: String)

/** Someone in both titles, with what they did on each. */
data class SharedPerson(val name: String, val roleA: String?, val roleB: String?)

/** A one-step link: [a] (from title A, credited on [aTitle]) and [b] (from title B) were both in [third]. */
data class OneStepLink(val a: String, val aTitle: String, val b: String, val bTitle: String, val third: CreditEntry) {
    val line: String get() = "$a ($aTitle) and $b ($bTitle) were both in ${third.name}"
}

/**
 * Batch E · Connections: pure rules, computed on the device from TMDB credits (same rules as iOS).
 * Nothing about the user leaves the phone; "From your history" uses local history only.
 */
object Connections {
    const val MAX_PEOPLE = 8
    const val MAX_TOGETHER = 10
    const val MAX_HISTORY = 5
    const val MAX_LINK_REQUESTS = 16
    const val NO_LINK = "No direct link found between these two."

    private val WRITER_JOBS = setOf("Screenplay", "Writer", "Novel")
    private const val COMPOSER = "Original Music Composer"
    private const val CINEMATOGRAPHER = "Director of Photography"

    fun key(mediaType: String, tmdbId: Int) = "${if (mediaType == "tv") "tv" else "movie"}:$tmdbId"
    fun key(type: TitleType, tmdbId: Int) = key(if (type == TitleType.Series) "tv" else "movie", tmdbId)

    /**
     * Who to look up: the director, the top 6 cast, then a writer, the composer and the cinematographer;
     * each person once, at most [MAX_PEOPLE].
     */
    fun pickPeople(cast: List<Person>, crew: List<Person>, max: Int = MAX_PEOPLE): List<Person> {
        fun crewWith(match: (String) -> Boolean) = crew.firstOrNull { p -> p.role.orEmpty().split(" · ").any { match(it.trim()) } }
        val picked = listOfNotNull(crewWith { it == "Director" }) + cast.take(6) +
            listOfNotNull(crewWith { it in WRITER_JOBS }, crewWith { it == COMPOSER }, crewWith { it == CINEMATOGRAPHER })
        return picked.distinctBy { it.id }.take(max)
    }

    /**
     * Other titles where at least two of [people] worked together, most shared people first, then the more
     * popular (then more voted). [exclude] holds this title's key.
     */
    fun togetherIn(people: List<PersonCredits>, exclude: Set<String>, limit: Int = MAX_TOGETHER): List<Together> {
        val byTitle = LinkedHashMap<String, MutableList<Pair<PersonCredits, CreditEntry>>>()
        people.distinctBy { it.id }.forEach { p ->
            p.credits.distinctBy { it.key }.forEach { c -> if (c.key !in exclude) byTitle.getOrPut(c.key) { mutableListOf() } += p to c }
        }
        return byTitle.values.filter { it.size >= 2 }
            .map { hits ->
                val best = hits.maxBy { it.second.popularity }.second
                Together(best.copy(popularity = hits.maxOf { it.second.popularity }, voteCount = hits.maxOf { it.second.voteCount }), hits.map { it.first.name })
            }
            .sortedWith(compareByDescending<Together> { it.people.size }.thenByDescending { it.entry.popularity }.thenByDescending { it.entry.voteCount }.thenBy { it.entry.name })
            .take(limit)
    }

    /**
     * "Cillian Murphy was also in Peaky Blinders, which you finished": people in this title with credits on titles
     * the user finished (other than this one). One line per person, at most two titles named, [MAX_HISTORY] lines.
     */
    fun fromHistory(people: List<PersonCredits>, finished: List<FinishedRef>, exclude: Set<String>, limit: Int = MAX_HISTORY): List<String> {
        val names = finished.filter { it.key !in exclude }.associate { it.key to it.name }
        if (names.isEmpty()) return emptyList()
        return people.distinctBy { it.id }.mapNotNull { p ->
            val hits = p.credits.map { it.key }.distinct().filter { it in names }.mapNotNull { names[it] }
            if (hits.isEmpty()) null else historyLine(p.name, hits.take(2))
        }.take(limit)
    }

    fun historyLine(person: String, titles: List<String>): String =
        "$person was also in ${titles.joinToString(" and ")}, which you finished"

    /** People in both titles (direct link), with their roles in each; A's order. */
    fun shared(a: List<Person>, b: List<Person>): List<SharedPerson> {
        val bById = b.groupBy { it.id }
        return a.groupBy { it.id }.mapNotNull { (id, inA) ->
            val inB = bById[id] ?: return@mapNotNull null
            SharedPerson(inA.first().name, roles(inA), roles(inB))
        }
    }

    private fun roles(list: List<Person>) = list.mapNotNull { it.role?.takeIf(String::isNotBlank) }.distinct().joinToString(" · ").ifEmpty { null }

    fun sharedLine(p: SharedPerson) = "${p.name} was in both"

    /** "Alfred Pennyworth in Batman Begins · Nigel in Children of Men", only for the roles known. */
    fun rolesLine(p: SharedPerson, titleA: String, titleB: String): String? =
        listOfNotNull(p.roleA?.let { "$it in $titleA" }, p.roleB?.let { "$it in $titleB" }).joinToString(" · ").ifEmpty { null }

    /**
     * One-step links: a person from A and a different person from B who both worked on some third title (not A,
     * not B). [aKeys]/[bKeys] are the two titles' keys. Each third title once; the most popular first.
     */
    fun oneStep(aPeople: List<PersonCredits>, bPeople: List<PersonCredits>, aKey: String, bKey: String, limit: Int = 5): List<OneStepLink> {
        val exclude = setOf(aKey, bKey)
        val bIds = bPeople.map { it.id }.toSet()
        val aIds = aPeople.map { it.id }.toSet()
        val links = mutableListOf<OneStepLink>()
        for (pa in aPeople.distinctBy { it.id }) {
            if (pa.id in bIds) continue // in both: that's a direct link, not one step
            val aTitle = pa.credits.firstOrNull { it.key == aKey }?.name ?: continue
            val aThird = pa.credits.filter { it.key !in exclude }.associateBy { it.key }
            for (pb in bPeople.distinctBy { it.id }) {
                if (pb.id in aIds || pb.id == pa.id) continue
                val bTitle = pb.credits.firstOrNull { it.key == bKey }?.name ?: continue
                pb.credits.forEach { c -> aThird[c.key]?.let { t -> links += OneStepLink(pa.name, aTitle, pb.name, bTitle, t.copy(popularity = maxOf(t.popularity, c.popularity))) } }
            }
        }
        return links.sortedWith(compareByDescending<OneStepLink> { it.third.popularity }.thenByDescending { it.third.voteCount }.thenBy { it.third.name })
            .distinctBy { it.third.key }.take(limit)
    }

    /**
     * The answer to "How are these two connected?": direct links first; only when there are none, one-step links;
     * else [NO_LINK]. Every line is true from the data given.
     */
    fun linkLines(shared: List<SharedPerson>, oneStep: List<OneStepLink>, titleA: String, titleB: String): List<Pair<String, String?>> = when {
        shared.isNotEmpty() -> shared.map { sharedLine(it) to rolesLine(it, titleA, titleB) }
        oneStep.isNotEmpty() -> oneStep.map { it.line to null }
        else -> listOf(NO_LINK to null)
    }
}

/** Fetches what Connections needs from TMDB: people's credits in parallel, each cached by [Tmdb.combinedCredits]. */
class ConnectionFinder(private val tmdb: Tmdb) {
    /** Credits for up to [Connections.MAX_PEOPLE] people at once; someone TMDB fails on is left out. */
    suspend fun creditsFor(people: List<Person>, max: Int = Connections.MAX_PEOPLE): List<PersonCredits> = coroutineScope {
        people.distinctBy { it.id }.take(max).map { p ->
            async { runCatching { PersonCredits(p.id, p.name, tmdb.combinedCredits(p.id)) }.getOrNull() }
        }.awaitAll().filterNotNull()
    }

    /** Direct links, else one-step links (A's and B's top 8 people: at most 16 credit requests, all cached). */
    suspend fun link(
        aTitle: String, aKey: String, aCast: List<Person>, aCrew: List<Person>,
        bTitle: String, bKey: String, bCast: List<Person>, bCrew: List<Person>,
    ): List<Pair<String, String?>> {
        val shared = Connections.shared(aCast + aCrew, bCast + bCrew)
        if (shared.isNotEmpty()) return Connections.linkLines(shared, emptyList(), aTitle, bTitle)
        val half = Connections.MAX_LINK_REQUESTS / 2
        val (aPeople, bPeople) = coroutineScope {
            val a = async { creditsFor(Connections.pickPeople(aCast, aCrew), half) }
            val b = async { creditsFor(Connections.pickPeople(bCast, bCrew), half) }
            a.await() to b.await()
        }
        return Connections.linkLines(emptyList(), Connections.oneStep(aPeople, bPeople, aKey, bKey), aTitle, bTitle)
    }
}
