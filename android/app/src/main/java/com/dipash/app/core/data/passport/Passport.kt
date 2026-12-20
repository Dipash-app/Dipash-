package com.dipash.app.core.data.passport

import com.dipash.app.core.data.metadata.TitleFacts
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** One title you watched, as the Passport counts it: a finished film, or a series with a finished episode. */
data class Watched(val imdbId: String, val type: TitleType, val name: String, val at: Long = 0)

/**
 * A collected stamp: a first (country, decade, language) or a milestone (five by one director, ten not in English),
 * with the film that earned it and when. Only earned stamps exist; nothing to chase, nothing childish.
 */
data class CollectedStamp(
    val id: String,
    /** What the stamp's centre shows: "JP", "’70s", "KO", "5", "10". */
    val mark: String,
    val title: String,
    val film: String,
    val at: Long,
    val kind: Kind,
) {
    enum class Kind { Country, Decade, Language, Director, World }
}

/** A stamp: earned, or how far along you are. */
data class Stamp(val id: String, val title: String, val line: String, val have: Int, val need: Int) {
    val earned get() = have >= need
}

data class PassportSummary(
    val films: Int = 0,
    val series: Int = 0,
    /** ISO country code to titles, most first. */
    val countries: List<Pair<String, Int>> = emptyList(),
    /** ISO language code to titles, most first. */
    val languages: List<Pair<String, Int>> = emptyList(),
    /** Decade (1990, 2000…) to titles, oldest first. */
    val decades: List<Pair<Int, Int>> = emptyList(),
    val stamps: List<Stamp> = emptyList(),
    /** Titles not looked up yet (no TMDB key, or still loading); counted but without country or language. */
    val unknown: Int = 0,
)

object PassportMath {
    /** Distinct titles from watch history: finished films, and series with at least one finished episode. */
    fun watched(history: List<PlaybackEntry>): List<Watched> {
        val films = history.filter { it.finished && it.episode == null }.mapNotNull { e -> e.imdbId?.let { Watched(it, TitleType.Movie, e.displayName, e.updatedAt) } }
        val shows = history.filter { it.finished && it.episode != null }.sortedBy { it.updatedAt }
            .mapNotNull { e -> e.imdbId?.let { Watched(it, TitleType.Series, e.displayName, e.updatedAt) } }
        return (films + shows).distinctBy { it.imdbId }
    }

    /**
     * The stamps collected so far, newest first: the first film (finished) from each country, decade and language,
     * five films by one director, and ten films not in English. Films only; each stamp names the film that earned it.
     */
    fun collected(watched: List<Watched>, facts: Map<String, TitleFacts>): List<CollectedStamp> {
        val films = watched.filter { it.type == TitleType.Movie }.mapNotNull { w -> facts[w.imdbId]?.let { w to it } }.sortedBy { it.first.at }
        val out = ArrayList<CollectedStamp>()
        val seenCountry = HashSet<String>(); val seenDecade = HashSet<Int>(); val seenLang = HashSet<String>()
        val byDirector = HashMap<Int, Int>()
        var world = 0
        for ((w, f) in films) {
            f.countries.forEach { c ->
                if (seenCountry.add(c)) out += CollectedStamp("country:$c", c.uppercase(), "First from ${countryName(c)}", w.name, w.at, CollectedStamp.Kind.Country)
            }
            f.year?.let { y ->
                val d = y / 10 * 10
                if (seenDecade.add(d)) out += CollectedStamp("decade:$d", "’" + (d % 100).toString().padStart(2, '0') + "s", "First from the ${d}s", w.name, w.at, CollectedStamp.Kind.Decade)
            }
            f.language?.takeIf { it != "xx" }?.let { l ->
                if (seenLang.add(l)) out += CollectedStamp("language:$l", l.uppercase(), "First in ${languageName(l)}", w.name, w.at, CollectedStamp.Kind.Language)
                if (l != "en" && ++world == 10) out += CollectedStamp("world10", "10", "Ten films not in English", w.name, w.at, CollectedStamp.Kind.World)
            }
            f.directors.forEach { (id, name) ->
                val n = (byDirector[id] ?: 0) + 1
                byDirector[id] = n
                if (n == 5) out += CollectedStamp("director:$id", "5", "Five by $name", w.name, w.at, CollectedStamp.Kind.Director)
            }
        }
        return out.sortedByDescending { it.at }
    }

    fun summarize(watched: List<Watched>, facts: Map<String, TitleFacts>): PassportSummary {
        val known = watched.mapNotNull { w -> facts[w.imdbId]?.let { w to it } }
        val countries = known.flatMap { it.second.countries }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }
        val languages = known.mapNotNull { it.second.language }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }
        val decades = known.mapNotNull { it.second.year?.let { y -> y / 10 * 10 } }.groupingBy { it }.eachCount().toList().sortedBy { it.first }
        val films = watched.count { it.type == TitleType.Movie }
        val series = watched.count { it.type == TitleType.Series }
        val nonEnglish = known.count { it.second.language != null && it.second.language != "en" }
        val classics = known.count { (it.second.year ?: 9999) < 1970 }
        val stamps = listOf(
            Stamp("first", "First ticket", "Finish your first film", films, 1),
            Stamp("films10", "Regular", "Finish 10 films", films, 10),
            Stamp("films50", "Cinephile", "Finish 50 films", films, 50),
            Stamp("films100", "Centurion", "Finish 100 films", films, 100),
            Stamp("series5", "Binge", "Watch 5 series", series, 5),
            Stamp("countries3", "Traveller", "Titles from 3 countries", countries.size, 3),
            Stamp("countries10", "Globetrotter", "Titles from 10 countries", countries.size, 10),
            Stamp("countries25", "World citizen", "Titles from 25 countries", countries.size, 25),
            Stamp("languages3", "Polyglot", "Titles in 3 languages", languages.size, 3),
            Stamp("languages6", "Babel", "Titles in 6 languages", languages.size, 6),
            Stamp("world", "Beyond English", "5 titles not in English", nonEnglish, 5),
            Stamp("decades4", "Time traveller", "Titles from 4 decades", decades.size, 4),
            Stamp("classic", "Golden age", "A title from before 1970", classics, 1),
        )
        return PassportSummary(films, series, countries, languages, decades, stamps, watched.size - known.size)
    }

    fun countryName(code: String): String = Locale("", code).getDisplayCountry(Locale.ENGLISH).ifEmpty { code }
    fun languageName(code: String): String = Locale(code).getDisplayLanguage(Locale.ENGLISH).ifEmpty { code }

    /** The country's flag as emoji (regional indicator letters). */
    fun flag(code: String): String =
        if (code.length == 2 && code.all { it.isLetter() }) code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") else "🌐"
}

/** What's kept per title. [v] 2 adds release date, directors, votes and pictures; older entries are looked up again. */
internal data class CachedFacts(val facts: TitleFacts, val v: Int, val savedAt: Long)

/**
 * Looks up where each watched (or listed) title comes from (TMDB, needs the user's key) and keeps the answers in a
 * small file, so the Passport and the Journal open instantly next time and each title is looked up only once (again
 * after [REFRESH_MS], so changed release dates come through).
 */
class PassportRepository(
    private val dir: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val lookup: suspend (TitleType, String) -> TitleFacts?,
) {
    private val file = File(dir, "passport.json")

    private suspend fun read(): MutableMap<String, CachedFacts> = withContext(Dispatchers.IO) {
        runCatching { PassportStore.decode(file.readText()) }.getOrDefault(mutableMapOf())
    }

    private suspend fun write(map: Map<String, CachedFacts>) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val tmp = File(dir, "passport.json.tmp")
        tmp.writeText(PassportStore.encode(map))
        tmp.renameTo(file)
    }

    /** Facts known so far, without network. */
    suspend fun cached(): Map<String, TitleFacts> = read().mapValues { it.value.facts }

    /** Looks up up to [max] titles not seen before (or stale), a few at a time, saves them, and returns everything known. */
    suspend fun fill(watched: List<Watched>, max: Int = 80): Map<String, TitleFacts> {
        val cache = read()
        val now = clock()
        val missing = watched.filter { w -> cache[w.imdbId].let { it == null || it.v < PassportStore.VERSION || now - it.savedAt !in 0..REFRESH_MS } }
            .distinctBy { it.imdbId }.take(max)
        if (missing.isNotEmpty()) {
            val gate = Semaphore(4)
            val found = coroutineScope {
                missing.map { w -> async { gate.withPermit { w.imdbId to runCatching { lookup(w.type, w.imdbId) }.getOrNull() } } }.awaitAll()
            }
            found.forEach { (id, f) -> if (f != null) cache[id] = CachedFacts(f, PassportStore.VERSION, now) }
            if (found.any { it.second != null }) write(cache)
        }
        return cache.mapValues { it.value.facts }
    }

    companion object {
        const val REFRESH_MS = 60L * 24 * 60 * 60 * 1000
    }
}

/** The Passport file's format (pure, tested). */
internal object PassportStore {
    const val VERSION = 2

    fun encode(map: Map<String, CachedFacts>): String {
        val root = JSONObject()
        map.forEach { (k, c) ->
            val f = c.facts
            root.put(k, JSONObject().put("countries", JSONArray(f.countries)).put("v", c.v).put("at", c.savedAt).apply {
                f.language?.let { put("language", it) }; f.year?.let { put("year", it) }; f.release?.let { put("release", it) }
                f.tmdbId?.let { put("tmdb", it) }; f.vote?.let { put("vote", it) }; f.votes?.let { put("votes", it) }
                f.backdrop?.let { put("backdrop", it) }; f.name?.let { put("name", it) }
                if (f.directors.isNotEmpty()) put("directors", JSONArray(f.directors.map { (id, n) -> JSONObject().put("id", id).put("name", n) }))
            })
        }
        return root.toString()
    }

    fun decode(text: String): MutableMap<String, CachedFacts> {
        val root = JSONObject(text)
        return root.keys().asSequence().associateWith { k ->
            val o = root.getJSONObject(k)
            val c = o.optJSONArray("countries") ?: JSONArray()
            val d = o.optJSONArray("directors") ?: JSONArray()
            CachedFacts(
                TitleFacts(
                    (0 until c.length()).map { c.getString(it) },
                    o.optString("language").ifEmpty { null },
                    if (o.has("year")) o.getInt("year") else null,
                    o.optString("release").ifEmpty { null },
                    (0 until d.length()).map { d.getJSONObject(it).let { j -> j.getInt("id") to j.getString("name") } },
                    if (o.has("tmdb")) o.getInt("tmdb") else null,
                    if (o.has("vote")) o.getDouble("vote") else null,
                    if (o.has("votes")) o.getInt("votes") else null,
                    o.optString("backdrop").ifEmpty { null },
                    o.optString("name").ifEmpty { null },
                ),
                o.optInt("v", 1), o.optLong("at", 0),
            )
        }.toMutableMap()
    }
}
