package com.dipash.app.core.data.journal

import com.dipash.app.core.data.metadata.BeyondTheFrame
import com.dipash.app.core.data.metadata.FrameArticle
import com.dipash.app.core.data.metadata.FramePlace
import com.dipash.app.core.data.metadata.Gem
import com.dipash.app.core.data.metadata.TitleFacts
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.data.passport.PassportMath
import com.dipash.app.core.data.passport.PassportRepository
import com.dipash.app.core.data.passport.Watched
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A film of yours: finished, or on your list. */
data class OwnFilm(val title: Title, val watched: Boolean) {
    val imdbId: String get() = title.id
}

/** Two films and the one real thing that links them ("Both directed by …"), in release order. */
data class DoubleFeature(val first: Title, val second: Title, val link: String, val personId: Int?)

/** A film of yours released on this day in an earlier year. */
data class Anniversary(val film: OwnFilm, val released: LocalDate, val years: Int) {
    val releasedText: String get() = released.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))
}

/** One real reason (a fact) and where it comes from. */
data class Reason(val text: String, val source: String)

data class ThreeReasons(val film: Title, val reasons: List<Reason>)

/** A filming location from one of your films. */
data class PlaceSpot(val place: FramePlace, val film: Title)

/** What the Journal's Home adds from your own films (all optional; each block hides when it has nothing real). */
data class JournalExtras(
    val doubleFeature: DoubleFeature? = null,
    val unexpected: Gem? = null,
    val reasons: ThreeReasons? = null,
    val places: List<PlaceSpot> = emptyList(),
    val anniversaries: List<Anniversary> = emptyList(),
)

/** The pure part (tested): every block from facts already known. */
object JournalEditionsMath {
    /** Films whose release day is today in an earlier year (29 February counts on 28 February in other years). */
    fun anniversaries(films: List<OwnFilm>, facts: Map<String, TitleFacts>, today: LocalDate): List<Anniversary> = films.mapNotNull { f ->
        val d = facts[f.imdbId]?.release?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
        val years = today.year - d.year
        val sameDay = (d.month == today.month && d.dayOfMonth == today.dayOfMonth) ||
            (d.monthValue == 2 && d.dayOfMonth == 29 && !today.isLeapYear && today.monthValue == 2 && today.dayOfMonth == 28)
        if (sameDay && years >= 1) Anniversary(f, d, years) else null
    }.distinctBy { it.film.imdbId }.sortedWith(compareByDescending<Anniversary> { it.years % 5 == 0 }.thenByDescending { it.years })

    /**
     * Two of your films by the same director, one you've watched and one you haven't if possible. [day] turns the
     * choice daily among the pairs there are.
     */
    fun doubleFeature(films: List<OwnFilm>, facts: Map<String, TitleFacts>, day: Int): DoubleFeature? {
        val byDirector = films.flatMap { f -> facts[f.imdbId]?.directors.orEmpty().map { it to f } }.groupBy({ it.first }, { it.second })
            .filterValues { it.distinctBy { f -> f.imdbId }.size >= 2 }
        if (byDirector.isEmpty()) return null
        val pairs = byDirector.entries.sortedBy { it.key.second }.map { (d, list) ->
            val l = list.distinctBy { it.imdbId }
            val a = l.firstOrNull { it.watched } ?: l[0]
            val b = l.firstOrNull { !it.watched && it.imdbId != a.imdbId } ?: l.first { it.imdbId != a.imdbId }
            d to listOf(a.title, b.title).sortedBy { t -> facts[t.id]?.release ?: t.year ?: "9999" }
        }
        val (d, two) = pairs[Math.floorMod(day, pairs.size)]
        return DoubleFeature(two[0], two[1], "Both directed by ${d.second}", d.first)
    }

    /** The feature and another film its director made (from their TMDB credits), when your own films give no pair. */
    fun doubleFeatureFromCredits(feature: Title, director: Pair<Int, String>, others: List<Title>): DoubleFeature? {
        val other = others.firstOrNull { it.name != feature.name } ?: return null
        val two = listOf(feature, other).sortedBy { it.year ?: "9999" }
        return DoubleFeature(two[0], two[1], "Both directed by ${director.second}", director.first)
    }

    /** A well-rated film few have found that isn't watched or listed; [day] turns the choice. */
    fun unexpected(gems: List<Gem>, exclude: Set<Int>, day: Int): Gem? {
        val fresh = gems.filter { g -> Tmdb.parseTitleId(g.title.id)?.second !in exclude && g.title.background != null }
        return fresh.takeIf { it.isNotEmpty() }?.let { it[Math.floorMod(day, it.size)] }
    }

    /** Three real facts for a film, or null when fewer than three are known. */
    fun threeReasons(film: Title, facts: TitleFacts?, article: FrameArticle?, watchedByDirector: Map<Int, Title>): ThreeReasons? {
        val out = ArrayList<Reason>()
        article?.facts?.awards?.takeIf { it.isNotEmpty() }?.let { aw ->
            val first = aw.first()
            out += Reason(
                if (aw.size == 1) "It won the ${first.name}" + (first.year?.let { " ($it)" } ?: "") else "It won ${aw.size} awards, including the ${first.name}",
                "Wikidata",
            )
        }
        if (facts?.vote != null && (facts.votes ?: 0) >= 100) {
            out += Reason("Rated %.1f out of 10 by %,d people on TMDB".format(Locale.US, facts.vote, facts.votes), "TMDB")
        }
        val link = facts?.directors.orEmpty().firstNotNullOfOrNull { d -> watchedByDirector[d.first]?.takeIf { it.id != film.id }?.let { d to it } }
        when {
            link != null -> out += Reason("Directed by ${link.first.second}, who also made ${link.second.name}, which you've watched", "TMDB and your history")
            article?.facts?.basedOn?.firstOrNull() != null -> article.facts.basedOn.first().let { w ->
                out += Reason("Based on ${w.name}" + (w.authors.firstOrNull()?.let { " by ${it.name}" } ?: ""), "Wikidata")
            }
            facts?.directors?.isNotEmpty() == true -> out += Reason("Directed by ${facts.directors.joinToString(" and ") { it.second }}", "TMDB")
        }
        article?.facts?.composers?.firstOrNull()?.takeIf { out.size < 3 }?.let { out += Reason("Music by ${it.name}", "Wikidata") }
        return if (out.size >= 3) ThreeReasons(film, out.take(3)) else null
    }

    /** Filming locations across your films, with pictures first; [day] turns which one leads. */
    fun places(films: List<Pair<Title, FrameArticle?>>, day: Int): List<PlaceSpot> {
        val all = films.flatMap { (t, a) -> a?.facts?.places.orEmpty().map { PlaceSpot(it, t) } }.distinctBy { it.place.name }
        val pictured = all.filter { it.place.image != null }
        if (pictured.isEmpty()) return emptyList()
        val lead = pictured[Math.floorMod(day, pictured.size)]
        return listOf(lead) + (pictured + all).filter { it != lead }.distinctBy { it.place.name }.take(5)
    }

    /** Your films as titles: finished films and listed films, IMDb ids only, artwork from Cinemeta's image host. */
    fun ownFilms(watched: List<Watched>, listed: List<Title>, facts: Map<String, TitleFacts>): List<OwnFilm> {
        val seen = watched.filter { it.type == TitleType.Movie }.map { w ->
            val f = facts[w.imdbId]
            OwnFilm(Title(w.imdbId, TitleType.Movie, f?.name ?: w.name, poster(w.imdbId), f?.backdrop ?: background(w.imdbId), year = f?.year?.toString()), true)
        }
        val ids = seen.map { it.imdbId }.toSet()
        return seen + listed.filter { it.type == TitleType.Movie && it.id.startsWith("tt") && it.id !in ids }.map { OwnFilm(it, false) }
    }

    fun poster(imdb: String) = "https://images.metahub.space/poster/medium/$imdb/img"
    fun background(imdb: String) = "https://images.metahub.space/background/medium/$imdb/img"
}

/**
 * Builds the Journal's extra Home blocks once a day (kept in memory; facts and Beyond the Frame material are
 * cached on disk). Network: a few TMDB lookups for films not seen before, one discover page, the feature's director's
 * credits when needed, and Beyond the Frame for at most three films a day. Phones and TVs with the Journal on only.
 */
class JournalEditions(
    private val tmdb: Tmdb?,
    private val frame: BeyondTheFrame,
    private val passport: PassportRepository,
    private val playback: PlaybackRepository,
) {
    private val lock = Mutex()
    @Volatile private var memo: Pair<String, JournalExtras>? = null

    /**
     * Today's blocks if they were already built for these films (in memory only; nothing is fetched). Lets a page
     * coming back (TV: Back from a title page) show them at once, so the remote returns to the same block.
     */
    fun peek(listed: List<Title>, feature: Title?, today: LocalDate = LocalDate.now()): JournalExtras? =
        memo?.takeIf { it.first == "$today|${listed.size}|${feature?.id}" }?.second

    suspend fun load(listed: List<Title>, feature: Title?, today: LocalDate = LocalDate.now()): JournalExtras {
        val key = "$today|${listed.size}|${feature?.id}"
        lock.withLock { memo?.takeIf { it.first == key }?.let { return it.second } }
        val day = today.dayOfYear
        val api = tmdb?.takeIf { it.isConnected }
        val watched = PassportMath.watched(playback.portable())
        val listedFilms = listed.filter { it.type == TitleType.Movie && it.id.startsWith("tt") }
        val toLook = watched.filter { it.type == TitleType.Movie } + listedFilms.map { Watched(it.id, TitleType.Movie, it.name) } +
            listOfNotNull(feature?.takeIf { it.type == TitleType.Movie && it.id.startsWith("tt") }?.let { Watched(it.id, TitleType.Movie, it.name) })
        val facts = if (api != null) runCatching { passport.fill(toLook, max = 12) }.getOrElse { passport.cached() } else passport.cached()
        val films = JournalEditionsMath.ownFilms(watched, listed, facts)

        var double = JournalEditionsMath.doubleFeature(films, facts, day)
        if (double == null && feature != null && api != null) {
            facts[feature.id]?.directors?.firstOrNull()?.let { d ->
                val others = runCatching { api.combinedCredits(d.first) }.getOrDefault(emptyList())
                    .filter { it.mediaType == "movie" && it.role == "Director" && it.voteCount >= 100 }.sortedByDescending { it.popularity }.map { it.toTitle() }
                double = JournalEditionsMath.doubleFeatureFromCredits(feature, d, others)
            }
        }

        val exclude = films.mapNotNull { facts[it.imdbId]?.tmdbId }.toSet()
        val gem = api?.let { runCatching { it.hiddenGems(Math.floorMod(day, 5) + 1) }.getOrNull() }?.let { JournalEditionsMath.unexpected(it, exclude, day) }

        val articles = HashMap<String, FrameArticle?>()
        suspend fun article(id: String, fetch: Boolean): FrameArticle? = articles.getOrPut(id) {
            runCatching { frame.cached(id) ?: if (fetch) frame.load(id) else null }.getOrNull()
        }
        var fetches = 0
        val watchedByDirector = films.filter { it.watched }.flatMap { f -> facts[f.imdbId]?.directors.orEmpty().map { it.first to f.title } }.toMap()
        val candidates = films.filter { !it.watched }.let { l -> if (l.isEmpty()) l else l.drop(Math.floorMod(day, l.size)) + l.take(Math.floorMod(day, l.size)) }
        var reasons: ThreeReasons? = null
        for (f in candidates.take(3)) {
            val a = article(f.imdbId, fetch = fetches < 1).also { if (it != null) fetches++ }
            reasons = JournalEditionsMath.threeReasons(f.title, facts[f.imdbId], a, watchedByDirector)
            if (reasons != null) break
        }

        films.forEach { article(it.imdbId, fetch = false) }
        var places = JournalEditionsMath.places(films.map { it.title to articles[it.imdbId] }, day)
        if (places.isEmpty()) {
            films.filter { articles[it.imdbId] == null }.take(2).forEach { f -> articles[f.imdbId] = runCatching { frame.load(f.imdbId) }.getOrNull() }
            places = JournalEditionsMath.places(films.map { it.title to articles[it.imdbId] }, day)
        }

        val out = JournalExtras(double, gem, reasons, places, JournalEditionsMath.anniversaries(films, facts, today))
        lock.withLock { memo = key to out }
        return out
    }
}
