package com.dipash.app.feature.memories

import com.dipash.app.core.data.library.LibraryEntry
import com.dipash.app.core.data.moments.Moment
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Someone in a title's credits; [id] is TMDB's (their page needs it), null without a TMDB key. */
data class FactPerson(val id: Int?, val name: String, val photo: String?)

/** What the year page needs to know about one title beyond the history: kept on the phone once looked up. */
data class YearFacts(
    val name: String? = null,
    val genres: List<String> = emptyList(),
    val poster: String? = null,
    val backdrop: String? = null,
    val runtimeMin: Int? = null,
    val directors: List<FactPerson> = emptyList(),
    val cast: List<FactPerson> = emptyList(),
    /** True when TMDB was asked too (so its people are known, even if none). */
    val withPeople: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().put("name", name).put("genres", JSONArray(genres)).put("poster", poster).put("backdrop", backdrop)
        .put("runtime", runtimeMin ?: JSONObject.NULL).put("people", withPeople)
        .put("directors", people(directors)).put("cast", people(cast))

    companion object {
        private fun people(l: List<FactPerson>) = JSONArray().apply { l.forEach { put(JSONObject().put("id", it.id ?: JSONObject.NULL).put("name", it.name).put("photo", it.photo)) } }
        private fun peopleOf(a: JSONArray?) = (0 until (a?.length() ?: 0)).mapNotNull { i ->
            a!!.optJSONObject(i)?.let { o -> o.optString("name").takeIf { it.isNotBlank() }?.let { FactPerson(if (o.isNull("id")) null else o.optInt("id"), it, o.optString("photo").takeIf { p -> p.isNotBlank() && p != "null" }) } }
        }
        private fun JSONObject.str(k: String) = if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() }
        fun fromJson(o: JSONObject) = YearFacts(
            o.str("name"), o.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
            o.str("poster"), o.str("backdrop"), if (o.isNull("runtime")) null else o.optInt("runtime"),
            peopleOf(o.optJSONArray("directors")), peopleOf(o.optJSONArray("cast")), o.optBoolean("people"),
        )
    }
}

/** One finished title or episode, as the year counts it. */
data class Finished(val key: String, val imdbId: String, val episode: Boolean, val name: String, val minutes: Int, val at: Long)

/**
 * Works out a [YearReview] from this device's own history. Pure: no network, no clock, no Android, so every rule is
 * tested. Rules:
 * - Only finished titles count, once each (a rewatch moves it to when it was last finished, never twice).
 * - Titles marked watched by hand or imported from Trakt ("Marked watched") are left out: their date isn't the day
 *   they were watched.
 * - The year's edges are midnight in [zone], the device's own time zone.
 */
object YearCalc {
    const val MARKED = "Marked watched"
    private val IMDB = Regex("tt\\d{5,}")

    /** The record of finishes (each time a title was played to the end), keyed by IMDb id. */
    fun fromFinishes(list: List<com.dipash.app.core.data.playback.Finish>): List<Finished> = list.mapNotNull { f ->
        val id = f.key.substringBefore(':').takeIf { IMDB.matches(it) } ?: return@mapNotNull null
        if (f.at <= 0) return@mapNotNull null
        Finished(f.key, id, f.key.count { it == ':' } == 2, f.title.substringBefore(" · "), f.minutes, f.at)
    }

    /** History entries that count: finished, keyed by IMDb id, with a real date (how the record was seeded). */
    fun finished(entries: List<PlaybackEntry>): List<Finished> = entries.mapNotNull { e ->
        val id = e.key.substringBefore(':').takeIf { IMDB.matches(it) } ?: return@mapNotNull null
        if (!e.finished || e.origin == MARKED || e.updatedAt <= 0) return@mapNotNull null
        Finished(e.key, id, e.episode != null, e.displayName, (e.durationMs / 60_000).toInt(), e.updatedAt)
    }

    fun yearOf(at: Long, zone: ZoneId) = Instant.ofEpochMilli(at).atZone(zone).year

    /** Years that have at least one finished title, newest first. */
    fun years(f: List<Finished>, zone: ZoneId) = f.map { yearOf(it.at, zone) }.distinct().sortedDescending()

    fun review(
        year: Int,
        zone: ZoneId,
        all: List<Finished>,
        library: List<LibraryEntry>,
        moments: List<Moment>,
        facts: Map<String, YearFacts>,
        oldest: Long?,
        tmdb: Boolean,
        /** Moments' saved pictures, by id (file addresses), when they exist. */
        momentPicture: (String) -> String? = { null },
        locale: Locale = Locale.getDefault(),
    ): YearReview {
        // Each film or episode once a year, however often it was finished: its last finish that year.
        val inYear = all.filter { yearOf(it.at, zone) == year }.groupBy { it.key }.map { (_, l) -> l.maxBy { it.at } }.sortedBy { it.at }
        val films = inYear.filter { !it.episode }
        val episodes = inYear.filter { it.episode }
        val showIds = episodes.map { it.imdbId }.distinct()
        // A title is a film or a show: its first and last finish in the year.
        val titleIds = (films.map { it.imdbId } + showIds).distinct()
        val firstAt = inYear.groupBy { it.imdbId }.mapValues { (_, l) -> l.minOf { it.at } }
        val lastAt = inYear.groupBy { it.imdbId }.mapValues { (_, l) -> l.maxOf { it.at } }
        fun title(id: String): YearTitle {
            val f = facts[id]
            val isShow = id in showIds && films.none { it.imdbId == id }
            val name = f?.name ?: inYear.first { it.imdbId == id }.name
            val lib = library.firstOrNull { it.id == id }
            return YearTitle(
                id, if (isShow) TitleType.Series else TitleType.Movie, name, lib?.year,
                poster = f?.poster ?: lib?.poster ?: "https://images.metahub.space/poster/medium/$id/img",
                backdrop = f?.backdrop ?: lib?.background ?: "https://images.metahub.space/background/medium/$id/img",
                minutes = films.filter { it.imdbId == id }.maxOfOrNull { it.minutes }?.takeIf { it > 0 } ?: f?.runtimeMin,
            )
        }
        val ordered = titleIds.sortedBy { firstAt[it] }.map(::title)
        val minutes = inYear.sumOf { e -> e.minutes.takeIf { it > 0 } ?: (if (!e.episode) facts[e.imdbId]?.runtimeMin ?: 0 else 0) }
        val months = MutableList(12) { 0 }.also { m -> inYear.forEach { m[Instant.ofEpochMilli(it.at).atZone(zone).monthValue - 1]++ } }
        val first = titleIds.minByOrNull { firstAt[it]!! }?.let(::title)
        val last = titleIds.maxByOrNull { lastAt[it]!! }?.let(::title)
        val longest = films.filter { it.minutes > 0 }.maxByOrNull { it.minutes }?.let { title(it.imdbId).copy(minutes = it.minutes) }

        val known = titleIds.mapNotNull { facts[it] }
        val genres = titleIds.flatMap { facts[it]?.genres.orEmpty().distinct() }.groupingBy { it }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key to it.value }
        // People of the year's films (directors and the first five actors), counted once per film; only with TMDB.
        val people = if (!tmdb) emptyList() else {
            val counts = LinkedHashMap<String, Triple<FactPerson, String, Int>>()
            films.map { it.imdbId }.distinct().forEach { id ->
                val f = facts[id] ?: return@forEach
                (f.directors.map { it to "Director" } + f.cast.take(5).map { it to "Actor" }).distinctBy { it.first.name }.forEach { (p, role) ->
                    val k = p.name
                    val old = counts[k]
                    counts[k] = Triple(old?.first ?: p, old?.second ?: role, (old?.third ?: 0) + 1)
                }
            }
            counts.values.filter { it.first.id != null }.sortedWith(compareByDescending<Triple<FactPerson, String, Int>> { it.third }.thenBy { if (it.second == "Director") 0 else 1 })
                .map { (p, role, n) -> YearPerson(p.name, n, role, p.photo, p.id) }
        }
        val favourites = library.filter { it.favourite && it.id in titleIds }.map { title(it.id) }
        val yearMoments = moments.filter { yearOf(it.createdAt, zone) == year }.sortedByDescending { it.createdAt }
        val momentRows = yearMoments.map { m ->
            YearMoment(m.id, m.title, momentTime(m.positionMs), m.line.ifBlank { m.note }, momentPicture(m.id))
        }
        val since = oldest?.let { o -> Instant.ofEpochMilli(o).atZone(zone) }?.takeIf { it.year == year && it.dayOfYear > 1 }
            ?.format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale))
        // The opening picture: a favourite's backdrop, else a saved moment's frame, else the last title's.
        val cover = favourites.lastOrNull()?.backdrop ?: momentRows.firstNotNullOfOrNull { it.picture } ?: last?.backdrop
        return YearReview(
            year = year, historySince = since, films = films.map { it.imdbId }.distinct().size, episodes = episodes.size, shows = showIds.size,
            hours = (minutes + 30) / 60, hoursFromRuntime = true, all = ordered, first = first, last = last, longest = longest,
            genres = genres, people = people, months = months, favourites = favourites, moments = momentRows,
            hasDetails = known.size * 2 >= titleIds.size && known.isNotEmpty(), peopleNeedKey = !tmdb, cover = cover,
        )
    }
}

/**
 * The year's extra facts (genres from Cinemeta, no key; directors and cast from TMDB with the user's key), looked
 * up once per title and kept in one small file, so the page opens from the phone the next time.
 */
class YearFactsStore(
    private val file: File,
    private val details: suspend (TitleType, String) -> YearFacts?,
    private val people: (suspend (String) -> Pair<List<FactPerson>, List<FactPerson>>?)? = null,
) {
    private val lock = Mutex()
    private var memory: MutableMap<String, YearFacts>? = null

    private suspend fun load(): MutableMap<String, YearFacts> = memory ?: withContext(Dispatchers.IO) {
        runCatching { JSONObject(file.readText()).let { o -> o.keys().asSequence().associateWith { YearFacts.fromJson(o.getJSONObject(it)) }.toMutableMap() } }
            .getOrDefault(mutableMapOf())
    }.also { memory = it }

    suspend fun cached(): Map<String, YearFacts> = lock.withLock { load().toMap() }

    private fun save(map: Map<String, YearFacts>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(JSONObject().apply { map.forEach { (k, v) -> put(k, v.toJson()) } }.toString())
        tmp.renameTo(file)
    }

    /** Looks up up to [max] titles not known yet (films get their people when [withPeople]); offline, keeps what it has. */
    suspend fun fill(titles: List<Pair<TitleType, String>>, withPeople: Boolean, max: Int = 120): Map<String, YearFacts> = lock.withLock {
        val map = load()
        val missing = titles.distinctBy { it.second }.filter { (t, id) ->
            val f = map[id]; f == null || (withPeople && t == TitleType.Movie && !f.withPeople && people != null)
        }.take(max)
        if (missing.isEmpty()) return@withLock map.toMap()
        // In small groups, each saved as it's done: leaving the page part-way keeps what was already looked up.
        val gate = Semaphore(4)
        for (group in missing.chunked(8)) {
            val found = coroutineScope {
                group.map { (t, id) ->
                    async {
                        gate.withPermit {
                            val base = map[id] ?: runCatching { details(t, id) }.getOrNull() ?: return@withPermit null
                            val withP = if (withPeople && t == TitleType.Movie && people != null) runCatching { people.invoke(id) }.getOrNull() else null
                            id to if (withP != null) base.copy(directors = withP.first, cast = withP.second, withPeople = true) else base
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            if (found.isNotEmpty()) {
                found.forEach { (id, f) -> map[id] = f }
                withContext(NonCancellable + Dispatchers.IO) { save(map) }
            }
        }
        map.toMap()
    }
}
