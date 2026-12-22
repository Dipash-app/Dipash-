package com.dipash.app.core.data.home

import com.dipash.app.core.data.metadata.CinemetaProvider
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/** Where a ready-made row's titles come from. Named on the row, so it's never a mystery. */
enum class ReadySource(val label: String, val needsKey: Boolean) { Cinemeta("Cinemeta", false), Tmdb("TMDB", true) }

/** How a ready-made row asks its source for titles: one listing call, nothing scraped. */
sealed interface ReadyQuery {
    /** A Cinemeta catalog ("top": Cinemeta's popular list; "imdbRating": by IMDb rating) in one genre. */
    data class Cinemeta(val type: TitleType, val catalog: String, val genre: String?) : ReadyQuery
    /** TMDB discover with these filters, on the user's own key. */
    data class TmdbDiscover(val type: TitleType, val params: List<Pair<String, String>>) : ReadyQuery
    /** TMDB's well-rated, little-seen films (the same query as The Unexpected Pick). */
    data object TmdbGems : ReadyQuery
    /** TMDB's best-rated films of a span of years. */
    data class TmdbBestOf(val from: Int, val to: Int) : ReadyQuery
    /** Films made in a country (TMDB origin country), most popular on TMDB first. The country is the row's setting. */
    data object TmdbFromCountry : ReadyQuery
}

/** A ready-made Home row: off until the user adds it in Organise Home rows. */
data class ReadyRow(val id: String, val name: String, val line: String, val source: ReadySource, val query: ReadyQuery) {
    fun info() = RowInfo(id, name, source.label)
}

/** What a ready-made row has to show. */
sealed interface ReadyState {
    data object Loading : ReadyState
    data class Loaded(val titles: List<Title>) : ReadyState
    /** A TMDB row with no key: it says so instead of showing empty. */
    data object NeedsKey : ReadyState
    /** Couldn't load (offline, or the source failed) and nothing was kept from before. */
    data object Unavailable : ReadyState
}

/**
 * The ready-made rows (owner, via the key window: off by default, added from Organise Home rows, each with a one-line
 * description). Names say only what the source's ordering guarantees: "Top-rated" is Cinemeta's IMDb-rating catalog,
 * "Popular" is Cinemeta's popular list.
 */
object ReadyRows {
    const val PREFIX = "ready:"
    /** A row left with fewer titles than this (after dropping ones shown above it) isn't shown. */
    const val MIN = 6
    private const val TRUE_STORY_KEYWORD = "9672" // TMDB keyword "based on true story"
    private val M = TitleType.Movie
    private val S = TitleType.Series

    val all: List<ReadyRow> = listOf(
        ReadyRow("${PREFIX}comedy", "Top-rated comedies", "Comedies, highest IMDb rating first.", ReadySource.Cinemeta, ReadyQuery.Cinemeta(M, "imdbRating", "Comedy")),
        ReadyRow("${PREFIX}thriller", "Popular thrillers", "Thrillers, most popular on Cinemeta first.", ReadySource.Cinemeta, ReadyQuery.Cinemeta(M, "top", "Thriller")),
        ReadyRow("${PREFIX}animation", "Top-rated animation", "Animated films, highest IMDb rating first.", ReadySource.Cinemeta, ReadyQuery.Cinemeta(M, "imdbRating", "Animation")),
        ReadyRow("${PREFIX}scifi", "Top-rated science fiction", "Science fiction, highest IMDb rating first.", ReadySource.Cinemeta, ReadyQuery.Cinemeta(M, "imdbRating", "Sci-Fi")),
        ReadyRow("${PREFIX}docs", "Top-rated documentaries", "Documentaries, highest IMDb rating first.", ReadySource.Cinemeta, ReadyQuery.Cinemeta(M, "imdbRating", "Documentary")),
        ReadyRow("${PREFIX}horror", "Popular horror", "Horror, most popular on Cinemeta first.", ReadySource.Cinemeta, ReadyQuery.Cinemeta(M, "top", "Horror")),
        ReadyRow("${PREFIX}family", "Popular family films", "Family films, most popular on Cinemeta first.", ReadySource.Cinemeta, ReadyQuery.Cinemeta(M, "top", "Family")),
        ReadyRow("${PREFIX}crime-series", "Popular crime series", "Crime series, most popular on Cinemeta first.", ReadySource.Cinemeta, ReadyQuery.Cinemeta(S, "top", "Crime")),
        ReadyRow("${PREFIX}top-series", "Top-rated series", "Series, highest IMDb rating first.", ReadySource.Cinemeta, ReadyQuery.Cinemeta(S, "imdbRating", null)),
        ReadyRow("${PREFIX}short", "Under 90 minutes", "Films rated 7 or more that run 60 to 90 minutes.", ReadySource.Tmdb, ReadyQuery.TmdbDiscover(M, listOf(
            "with_runtime.gte" to "60", "with_runtime.lte" to "90", "vote_average.gte" to "7", "vote_count.gte" to "300", "sort_by" to "popularity.desc"))),
        ReadyRow("${PREFIX}gems", "Well loved, little seen", "Rated 7.3 or more by a few hundred to a few thousand people.", ReadySource.Tmdb, ReadyQuery.TmdbGems),
        ReadyRow("${PREFIX}1990s", "Best of the 1990s", "The best-rated films released 1990 to 1999.", ReadySource.Tmdb, ReadyQuery.TmdbBestOf(1990, 1999)),
        ReadyRow("${PREFIX}1980s", "Best of the 1980s", "The best-rated films released 1980 to 1989.", ReadySource.Tmdb, ReadyQuery.TmdbBestOf(1980, 1989)),
        ReadyRow("${PREFIX}true", "Based on a true story", "Films TMDB tags as based on a true story, most voted first.", ReadySource.Tmdb, ReadyQuery.TmdbDiscover(M, listOf(
            "with_keywords" to TRUE_STORY_KEYWORD, "vote_count.gte" to "500", "sort_by" to "vote_count.desc"))),
        ReadyRow(REGION, "Popular films from your country", "Made in your country, most popular on TMDB first.", ReadySource.Tmdb, ReadyQuery.TmdbFromCountry),
        ReadyRow("${PREFIX}limited", "Limited series", "Miniseries rated 7 or more, most popular first.", ReadySource.Tmdb, ReadyQuery.TmdbDiscover(S, listOf(
            "with_type" to "2", "vote_average.gte" to "7", "vote_count.gte" to "100", "sort_by" to "popularity.desc"))),
    )
    /** "Popular films from …": the country comes from the phone's region setting unless the user picks another. */
    const val REGION = "${PREFIX}region"
    /** The phone's region (Settings → Languages & region), never its location. Replaced in tests. */
    var deviceCountry: () -> String = { java.util.Locale.getDefault().country }
    private val countries: Set<String> by lazy { java.util.Locale.getISOCountries().toSet() }
    fun validCountry(code: String?): String? = code?.uppercase()?.takeIf { it.length == 2 && it in countries }
    /** The row's country: the user's pick, else the phone's region, else the United States (said so in Organise). */
    fun countryOf(layout: HomeLayout): String = validCountry(layout.argOf(REGION)) ?: validCountry(deviceCountry()) ?: "US"
    fun countryName(code: String): String = java.util.Locale("", code).getDisplayCountry(java.util.Locale.getDefault()).ifBlank { code }
    /** Named for what TMDB gives: films made there, by TMDB's (worldwide) popularity, not what people there watch. */
    fun regionRow(country: String): ReadyRow = all.first { it.id == REGION }.let { r ->
        val n = countryName(country)
        r.copy(name = "Popular films from $n", line = "Made in $n, most popular on TMDB first.")
    }

    private val byId = all.associateBy { it.id }
    fun of(id: String): ReadyRow? = byId[id]
    fun isReady(id: String) = id.startsWith(PREFIX)

    /** What a retry keeps: rows already loaded, and rows still loading (so a retry never starts a second request). */
    fun keepOnRetry(m: Map<String, ReadyState>): Map<String, ReadyState> = m.filterValues { it is ReadyState.Loaded || it is ReadyState.Loading }

    /** The same film under a Cinemeta id and a TMDB id: name and year, the way people see them. */
    fun sameKey(t: Title): String = t.name.lowercase().filter { it.isLetterOrDigit() } + "|" + (t.year?.take(4) ?: "")

    /**
     * Drops what's already shown above the row ([shown]: [sameKey]s of the hero, picks and earlier rows) and adds what's
     * left to [shown]. Null when fewer than [MIN] remain, so a ready-made row never just repeats Home.
     */
    fun fresh(titles: List<Title>, shown: MutableSet<String>): List<Title>? {
        val out = titles.filter { sameKey(it) !in shown }.distinctBy { sameKey(it) }
        if (out.size < MIN) return null
        out.forEach { shown += sameKey(it) }
        return out
    }
}

/** Ready-made rows added to Home, in the order they were added. */
fun HomeLayout.readyAdded(): List<String> = rows.map { it.id }.filter { ReadyRows.of(it) != null }

/** Adds a ready-made row at the end of Home, after every row shown now ([available]). */
fun HomeLayout.addReady(available: List<RowInfo>, id: String): HomeLayout = if (ReadyRows.of(id) == null) this else append(available, id)

/** Removes a ready-made row from Home entirely (it doesn't keep a place, unlike a hidden row). */
fun HomeLayout.removeReady(id: String): HomeLayout = HomeLayout(rows.filter { it.id != id })

/** An added ready-made row as Home shows it (the country row named after its country). */
fun HomeLayout.readyRow(id: String): ReadyRow? = if (id == ReadyRows.REGION) ReadyRows.regionRow(ReadyRows.countryOf(this)) else ReadyRows.of(id)

/** The added ready-made rows, as Home rows. */
fun HomeLayout.readyInfos(): List<RowInfo> = readyAdded().mapNotNull { readyRow(it)?.info() }

/**
 * Loads a ready-made row on demand and keeps it on the phone for [maxAgeMs] (a day), so Home opens at the same speed
 * and an offline Home still shows what was there. At most one load per row per day: one call for a Cinemeta row, up to
 * three page calls for a TMDB row.
 */
class ReadyRowsRepository(
    private val dir: File,
    private val cinemeta: (suspend (TitleType, String, List<String>) -> List<Title>)?,
    /** The user has added a TMDB key. */
    private val hasKey: () -> Boolean,
    /** Runs a TMDB query on the user's key (see [tmdbQuery]). */
    private val tmdbFetch: suspend (ReadyQuery) -> List<Title>,
    private val now: () -> Long = System::currentTimeMillis,
    private val maxAgeMs: Long = DAY_MS,
) {
    /** [country]: the country row's country (each country is kept apart). */
    suspend fun load(row: ReadyRow, country: String? = null): ReadyState = withContext(Dispatchers.IO) {
        val key = if (row.query is ReadyQuery.TmdbFromCountry) row.id + "-" + (country ?: "US").lowercase() else row.id
        if (row.source.needsKey && !hasKey()) return@withContext ReadyState.NeedsKey
        val kept = read(key)
        if (kept != null && now() - kept.first < maxAgeMs) return@withContext ReadyState.Loaded(kept.second)
        // A later page failing keeps what the earlier pages gave, but it's kept as already old, so the next load asks
        // again instead of keeping a short row for the whole day (offline, it is still there to show).
        var partial = false
        val fetched = runCatching { fetch(row.query, country ?: "US") }
            .recoverCatching { e -> if (e is Partial) { partial = true; e.titles } else throw e }
            .getOrNull()?.filter { it.poster != null }
        when {
            !fetched.isNullOrEmpty() -> fetched.take(MAX).let { runCatching { write(key, it, if (partial) now() - maxAgeMs else now()) }; ReadyState.Loaded(it) }
            kept != null -> ReadyState.Loaded(kept.second)
            else -> ReadyState.Unavailable
        }
    }

    private suspend fun fetch(q: ReadyQuery, country: String): List<Title> = when (q) {
        is ReadyQuery.Cinemeta -> cinemeta?.invoke(q.type, q.catalog, listOfNotNull(q.genre?.let { "genre=" + java.net.URLEncoder.encode(it, "UTF-8") })).orEmpty()
        ReadyQuery.TmdbFromCountry -> tmdbFetch(ReadyQuery.TmdbDiscover(TitleType.Movie, listOf(
            "with_origin_country" to country, "vote_count.gte" to "50", "sort_by" to "popularity.desc")))
        else -> tmdbFetch(q)
    }

    /** Forget kept rows (Settings → clear cache, or a removed row). */
    fun forget(id: String) { file(id).delete() }

    private fun file(id: String) = File(dir, id.removePrefix(ReadyRows.PREFIX).filter { it.isLetterOrDigit() || it == '-' } + ".json")

    private fun read(id: String): Pair<Long, List<Title>>? = runCatching {
        val o = json.parseToJsonElement(file(id).takeIf { it.exists() }?.readText() ?: return null) as JsonObject
        val at = (o["at"] as? JsonPrimitive)?.longOrNull ?: return null
        at to (o["titles"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.toTitle() }.takeIf { it.isNotEmpty() }!!
    }.getOrNull()

    private fun write(id: String, titles: List<Title>, at: Long) {
        dir.mkdirs()
        val text = buildJsonObject {
            put("at", at)
            put("titles", buildJsonArray {
                titles.take(MAX).forEach { t -> add(buildJsonObject {
                    put("id", t.id); put("type", t.type.key); put("name", t.name)
                    t.poster?.let { put("poster", it) }; t.background?.let { put("background", it) }; t.year?.let { put("year", it) }; t.rating?.let { put("rating", it) }
                }) }
            })
        }.toString()
        val tmp = File(dir, file(id).name + ".tmp"); tmp.writeText(text); tmp.renameTo(file(id))
    }

    private fun JsonObject.toTitle(): Title? {
        fun s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
        return Title(s("id") ?: return null, TitleType.from(s("type") ?: return null), s("name") ?: return null,
            poster = s("poster"), background = s("background"), year = s("year"), rating = (this["rating"] as? JsonPrimitive)?.doubleOrNull)
    }

    companion object {
        /** A TMDB ready-made row's query, on [api] (the user's key). */
        suspend fun tmdbQuery(api: Tmdb, q: ReadyQuery): List<Title> {
            // Three pages (about 60 titles), so a row can still fill after leaving out what Home already shows.
            val out = ArrayList<Title>()
            for (page in 1..PAGES) {
                val got = try { when (q) {
                    is ReadyQuery.TmdbDiscover -> api.discoverWith(q.type, q.params, page)
                    ReadyQuery.TmdbGems -> api.hiddenGems(page).map { it.title }
                    is ReadyQuery.TmdbBestOf -> api.bestOf(TitleType.Movie, q.from, q.to, page)
                    is ReadyQuery.Cinemeta, ReadyQuery.TmdbFromCountry -> emptyList()
                } } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException || out.isEmpty()) throw e
                    throw Partial(out)
                }
                if (got.isEmpty()) break
                out += got
            }
            return out
        }
        const val PAGES = 3
        const val DAY_MS = 24L * 60 * 60 * 1000
        /** Titles kept per row: enough to refill it after leaving out what Home already shows. */
        const val MAX = 60
        private val json = Json { ignoreUnknownKeys = true }
    }

    /** Some pages loaded, then one failed: [titles] are what came before it. */
    class Partial(val titles: List<Title>) : Exception("partial")
}
