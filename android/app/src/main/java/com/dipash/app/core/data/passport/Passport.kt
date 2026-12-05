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
data class Watched(val imdbId: String, val type: TitleType, val name: String)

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
        val films = history.filter { it.finished && it.episode == null }.mapNotNull { e -> e.imdbId?.let { Watched(it, TitleType.Movie, e.displayName) } }
        val shows = history.filter { it.finished && it.episode != null }.mapNotNull { e -> e.imdbId?.let { Watched(it, TitleType.Series, e.displayName) } }
        return (films + shows).distinctBy { it.imdbId }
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

private data class CachedFacts(val countries: List<String> = emptyList(), val language: String? = null, val year: Int? = null)

/**
 * Looks up where each watched title comes from (TMDB, needs the user's key) and keeps the answers in a small
 * file, so the Passport opens instantly next time and each title is looked up only once.
 */
class PassportRepository(private val dir: File, private val lookup: suspend (TitleType, String) -> TitleFacts?) {
    private val file = File(dir, "passport.json")

    private suspend fun read(): MutableMap<String, CachedFacts> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(file.readText())
            root.keys().asSequence().associateWith { k ->
                val o = root.getJSONObject(k)
                val c = o.optJSONArray("countries") ?: JSONArray()
                CachedFacts(
                    (0 until c.length()).map { c.getString(it) },
                    o.optString("language").ifEmpty { null },
                    if (o.has("year")) o.getInt("year") else null,
                )
            }.toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private suspend fun write(map: Map<String, CachedFacts>) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val tmp = File(dir, "passport.json.tmp")
        val root = JSONObject()
        map.forEach { (k, f) ->
            root.put(k, JSONObject().put("countries", JSONArray(f.countries)).apply {
                f.language?.let { put("language", it) }; f.year?.let { put("year", it) }
            })
        }
        tmp.writeText(root.toString())
        tmp.renameTo(file)
    }

    /** Facts known so far, without network. */
    suspend fun cached(): Map<String, TitleFacts> = read().mapValues { (_, f) -> TitleFacts(f.countries, f.language, f.year) }

    /** Looks up up to [max] titles not seen before (a few at a time), saves them, and returns everything known. */
    suspend fun fill(watched: List<Watched>, max: Int = 80): Map<String, TitleFacts> {
        val cache = read()
        val missing = watched.filter { it.imdbId !in cache }.take(max)
        if (missing.isNotEmpty()) {
            val gate = Semaphore(4)
            val found = coroutineScope {
                missing.map { w -> async { gate.withPermit { w.imdbId to runCatching { lookup(w.type, w.imdbId) }.getOrNull() } } }.awaitAll()
            }
            found.forEach { (id, f) -> if (f != null) cache[id] = CachedFacts(f.countries, f.language, f.year) }
            if (found.any { it.second != null }) write(cache)
        }
        return cache.mapValues { (_, f) -> TitleFacts(f.countries, f.language, f.year) }
    }
}
