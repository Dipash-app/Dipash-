package com.dipash.app.core.data.metadata

import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/** A title the user finished (local history), newest first when listed. */
data class FinishedTitle(val imdbId: String, val type: TitleType, val name: String, val at: Long)

/** A finished title with its stored TMDB keywords. */
data class FinishedKeywords(val imdbId: String, val name: String, val at: Long, val keywords: List<Keyword>)

/**
 * Batch E · Déjà vu: "why you'll like this", from keywords a title shares with titles the user finished.
 * Pure rules (same as iOS); the reason is worked out on the device.
 */
object DejaVu {
    /** Keywords too general to be a reason. Extend here. */
    val STOP = setOf(
        "based on novel or book", "sequel", "duringcreditsstinger", "aftercreditsstinger", "woman director",
        "remake", "biography", "3d", "anime", "live action",
    )
    const val BACKFILL = 20

    fun isStop(k: Keyword) = k.name.trim().lowercase() in STOP

    /** Finished titles from history: finished films, and series with a finished episode; newest first. */
    fun finishedTitles(history: List<PlaybackEntry>): List<FinishedTitle> =
        history.filter { it.finished && it.imdbId != null }
            .groupBy { it.imdbId!! }
            .map { (id, list) ->
                val latest = list.maxBy { it.updatedAt }
                FinishedTitle(id, if (list.any { it.episode != null }) TitleType.Series else TitleType.Movie, latest.displayName, list.maxOf { it.updatedAt })
            }
            .sortedByDescending { it.at }

    /**
     * The reason line, or null when there's no real overlap: at least one finished title must share two or more
     * (non-generic) keywords. The two rarest shared keywords are named (fewest finished titles having them), with up
     * to two finished titles that have both, those sharing the most first. [exclude] is the candidate's own IMDb id.
     */
    fun reason(candidate: List<Keyword>, finished: List<FinishedKeywords>, exclude: String? = null): String? {
        val wanted = candidate.filterNot(::isStop).associateBy { it.id }
        if (wanted.size < 2) return null
        val others = finished.filter { it.imdbId != exclude }.distinctBy { it.imdbId }
        val shared = others.associateWith { f -> f.keywords.map { it.id }.filter { it in wanted }.toSet() }.filterValues { it.size >= 2 }
        if (shared.isEmpty()) return null
        val rarity = others.flatMap { f -> f.keywords.map { it.id }.distinct() }.groupingBy { it }.eachCount()
        val pool = shared.values.flatten().distinct()
            .sortedWith(compareBy<Int> { rarity[it] ?: 0 }.thenBy { wanted.getValue(it).name })
        for (i in pool.indices) for (j in i + 1 until pool.size) {
            val k1 = pool[i]; val k2 = pool[j]
            val titles = shared.filterValues { k1 in it && k2 in it }.keys
                .sortedWith(compareByDescending<FinishedKeywords> { shared.getValue(it).size }.thenByDescending { it.at })
            if (titles.isEmpty()) continue
            return line(wanted.getValue(k1).name, wanted.getValue(k2).name, titles.take(2).map { it.name })
        }
        return null
    }

    fun line(k1: String, k2: String, titles: List<String>) =
        "Shares $k1 and $k2 with ${titles.joinToString(" and ")}, which you finished"
}

/**
 * Keywords of finished titles, kept on this device forever (one small JSON file). Each title is looked up once:
 * TMDB find (IMDb → TMDB id) plus its keywords. Also gives Connections the TMDB keys of finished titles.
 */
class KeywordStore(private val file: File, private val tmdb: () -> Tmdb) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val lock = Mutex()
    private var cache: MutableMap<String, Stored>? = null
    @Volatile private var backfilled = false

    data class Stored(val type: TitleType, val tmdbId: Int?, val name: String, val keywords: List<Keyword>)

    private suspend fun all(): MutableMap<String, Stored> = cache ?: withContext(Dispatchers.IO) {
        runCatching { decode(json.parseToJsonElement(file.readText()).jsonObject) }.getOrNull() ?: mutableMapOf()
    }.also { cache = it }

    private suspend fun save(map: Map<String, Stored>) = withContext(Dispatchers.IO) {
        runCatching { file.parentFile?.mkdirs(); file.writeText(encode(map).toString()) }
    }

    /** Called when a title is finished (from a history key "tt123" or "tt123:1:2"). Needs the TMDB key. */
    suspend fun recordFinished(key: String, name: String) {
        val imdb = key.substringBefore(':').takeIf { it.matches(Regex("tt\\d+")) } ?: return
        val type = if (key.count { it == ':' } == 2) TitleType.Series else TitleType.Movie
        fetch(listOf(FinishedTitle(imdb, type, name.substringBefore(" · "), 0)))
    }

    /**
     * When the reason is first needed and fewer than [DejaVu.BACKFILL] finished titles have keywords, fetches the
     * missing ones among the 20 most recently finished (once per app session; results kept forever).
     */
    suspend fun backfill(finished: List<FinishedTitle>) {
        if (backfilled) return
        backfilled = true
        val have = lock.withLock { all() }
        if (finished.count { have[it.imdbId]?.keywords?.isNotEmpty() == true } >= DejaVu.BACKFILL) return
        fetch(finished.take(DejaVu.BACKFILL).filter { it.imdbId !in have })
    }

    private suspend fun fetch(titles: List<FinishedTitle>) {
        val api = tmdb().takeIf { it.isConnected } ?: return
        val todo = lock.withLock { all().keys.let { k -> titles.filter { it.imdbId !in k } } }
        if (todo.isEmpty()) return
        val gate = Semaphore(4)
        val found = coroutineScope {
            todo.map { t ->
                async {
                    gate.withPermit {
                        runCatching {
                            val id = api.findByImdb(t.type, t.imdbId)
                            // Not on TMDB: remembered as such, so it isn't asked again.
                            t.imdbId to Stored(t.type, id, t.name, if (id == null) emptyList() else api.keywords(t.type, id))
                        }.getOrNull()
                    }
                }
            }.awaitAll().filterNotNull()
        }
        if (found.isEmpty()) return
        lock.withLock { val map = all(); found.forEach { (k, v) -> map[k] = v }; save(map) }
    }

    /** Finished titles that have keywords stored, in the order given. */
    suspend fun withKeywords(finished: List<FinishedTitle>): List<FinishedKeywords> {
        val map = lock.withLock { all() }
        return finished.mapNotNull { f -> map[f.imdbId]?.takeIf { it.keywords.isNotEmpty() }?.let { FinishedKeywords(f.imdbId, f.name, f.at, it.keywords) } }
    }

    /** Finished titles whose TMDB id is known, as Connections keys ("movie:603"). */
    suspend fun refs(finished: List<FinishedTitle>): List<FinishedRef> {
        val map = lock.withLock { all() }
        return finished.mapNotNull { f -> map[f.imdbId]?.tmdbId?.let { FinishedRef(Connections.key(f.type, it), f.name) } }
    }

    companion object {
        fun encode(map: Map<String, Stored>): JsonObject = buildJsonObject {
            map.forEach { (k, v) ->
                put(k, buildJsonObject {
                    put("type", v.type.key)
                    v.tmdbId?.let { put("tmdb", it) }
                    put("name", v.name)
                    put("kw", buildJsonArray { v.keywords.forEach { kw -> add(buildJsonObject { put("id", kw.id); put("name", kw.name) }) } })
                })
            }
        }

        fun decode(root: JsonObject): MutableMap<String, Stored> {
            val out = mutableMapOf<String, Stored>()
            root.forEach { (k, v) ->
                val o = v as? JsonObject ?: return@forEach
                val type = TitleType.from((o["type"] as? JsonPrimitive)?.contentOrNull.orEmpty())
                val kws = (o["kw"] as? JsonArray).orEmpty().mapNotNull { e ->
                    val ko = e as? JsonObject ?: return@mapNotNull null
                    Keyword((ko["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null, (ko["name"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null)
                }
                out[k] = Stored(type, (o["tmdb"] as? JsonPrimitive)?.longOrNull?.toInt(), (o["name"] as? JsonPrimitive)?.contentOrNull.orEmpty(), kws)
            }
            return out
        }
    }
}
