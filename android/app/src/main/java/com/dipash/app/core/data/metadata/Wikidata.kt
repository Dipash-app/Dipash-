package com.dipash.app.core.data.metadata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder

class WikidataException(message: String) : IOException(message)

/**
 * Batch E · Wikidata queries and parsing (pure, testable; same as iOS). One SPARQL request per use; ids are
 * validated before they go into a query, so nothing else can be injected.
 */
object WikidataQueries {
    const val ENDPOINT = "https://query.wikidata.org/sparql"
    const val MAX_PHOTO_IDS = 30
    const val PHOTO_STORE_MS = 30 * 24 * 3_600_000L
    const val PHOTO_CREDIT = "Photo: Wikimedia Commons"

    private val DIGITS = Regex("\\d+")

    fun userAgent(version: String) = "Dipash/$version (movie app)"

    /** The photo query for TMDB person ids (P4985, as strings): numeric ids only, at most 30; null when none are left. */
    fun photoQuery(ids: List<String>): String? {
        val clean = ids.map { it.trim() }.filter { DIGITS.matches(it) }.distinct().take(MAX_PHOTO_IDS)
        if (clean.isEmpty()) return null
        return "SELECT ?tmdb ?img WHERE { VALUES ?tmdb { ${clean.joinToString(" ") { "\"$it\"" }} } ?p wdt:P4985 ?tmdb ; wdt:P18 ?img . }"
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val QID = Regex("Q\\d+")
    private val IMDB = Regex("tt\\d{5,}")

    /** Films whose main subject (P921) or story setting (P840) is [qid], with IMDb ids; null for a bad id. */
    fun filmsAboutQuery(qid: String, setting: Boolean): String? {
        if (!QID.matches(qid)) return null
        val prop = if (setting) "P840" else "P921"
        return "SELECT ?film ?filmLabel ?imdb (MIN(?d) AS ?date) WHERE { ?film wdt:$prop wd:$qid ; wdt:P31 wd:Q11424 ; wdt:P345 ?imdb . " +
            "OPTIONAL { ?film wdt:P577 ?d } SERVICE wikibase:label { bd:serviceParam wikibase:language \"en\". } } GROUP BY ?film ?filmLabel ?imdb LIMIT 24"
    }

    /** The films query's answer → titles (IMDb ids, artwork from Cinemeta's image host), oldest first. */
    fun parseFilmsAbout(body: String): List<com.dipash.app.core.model.Title>? = bindings(body)?.mapNotNull { r ->
        val imdb = r["imdb"]?.takeIf { IMDB.matches(it) } ?: return@mapNotNull null
        val name = r["filmLabel"]?.takeIf { it.isNotBlank() && !QID.matches(it) } ?: return@mapNotNull null
        com.dipash.app.core.model.Title(
            imdb, com.dipash.app.core.model.TitleType.Movie, name, poster = "https://images.metahub.space/poster/medium/$imdb/img",
            background = "https://images.metahub.space/background/medium/$imdb/img", year = r["date"]?.removePrefix("+")?.take(4),
        )
    }?.distinctBy { it.id }?.sortedBy { it.year ?: "9999" }

    /** SPARQL JSON results: each binding as variable → value. Null when the body isn't SPARQL JSON. */
    fun bindings(body: String): List<Map<String, String>>? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val list = ((root["results"] as? JsonObject)?.get("bindings") as? JsonArray) ?: return null
        return list.mapNotNull { b ->
            (b as? JsonObject)?.mapNotNull { (k, v) -> ((v as? JsonObject)?.get("value") as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap()
        }
    }

    /** TMDB person id → photo URL from the photo query's answer (the first picture per person). */
    fun parsePhotos(body: String): Map<String, String>? {
        val rows = bindings(body) ?: return null
        val out = LinkedHashMap<String, String>()
        rows.forEach { r ->
            val id = r["tmdb"]?.takeIf { DIGITS.matches(it) } ?: return@forEach
            val file = r["img"]?.let(::commonsFileName) ?: return@forEach
            out.putIfAbsent(id, commonsUrl(file))
        }
        return out
    }

    /** "http://commons.wikimedia.org/wiki/Special:FilePath/Foo%20Bar.jpg" → "Foo Bar.jpg". */
    fun commonsFileName(img: String): String? {
        val raw = img.substringAfter("Special:FilePath/", "").ifEmpty { return null }
        return runCatching { URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun commonsUrl(fileName: String): String =
        "https://commons.wikimedia.org/wiki/Special:FilePath/${URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")}?width=300"

    /** Cache rules: an entry (photo or "none") counts for 30 days. */
    fun isFresh(savedAt: Long, now: Long, maxAge: Long = PHOTO_STORE_MS) = savedAt in 0..now && now - savedAt < maxAge

    /** Which ids still need asking: numeric, not freshly cached (a cached "none" counts), at most 30. */
    fun idsToFetch(ids: List<Int>, savedAt: Map<String, Long>, now: Long): List<String> =
        ids.filter { it > 0 }.map { it.toString() }.distinct().filter { k -> savedAt[k]?.let { !isFresh(it, now) } ?: true }.take(MAX_PHOTO_IDS)
}

/**
 * Wikidata over the app's own HTTP client (same DNS settings), with the descriptive User-Agent Wikimedia asks for.
 * Sends only the ids being looked up. Answers are cached on disk: facts 7 days per IMDb id, photos 30 days per person.
 */
class Wikidata(
    http: OkHttpClient,
    version: String,
    private val dir: File?,
    private val endpoint: String = WikidataQueries.ENDPOINT,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val agent = WikidataQueries.userAgent(version)
    // A network interceptor runs after the app's own User-Agent interceptor, so this one is what Wikimedia sees.
    private val client = http.newBuilder().addNetworkInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", agent).build()) }.build()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val photoLock = Mutex()
    private var photos: MutableMap<String, Pair<String?, Long>>? = null

    /** A photo already known for a person (null when none or not looked up). No network. */
    suspend fun cachedPhoto(personId: Int): String? = photoLock.withLock { loadPhotos()[personId.toString()]?.first }

    /**
     * Photos for TMDB person ids that have none on TMDB: one request for the ids not cached (at most 30), "none"
     * cached too. Returns every known photo among [ids].
     */
    suspend fun photos(ids: List<Int>): Map<Int, String> {
        val now = clock()
        val todo = photoLock.withLock { val m = loadPhotos(); WikidataQueries.idsToFetch(ids, m.mapValues { it.value.second }, now) }
        val query = WikidataQueries.photoQuery(todo)
        if (query != null) {
            val found = WikidataQueries.parsePhotos(sparql(query)) ?: throw WikidataException("Wikidata gave an answer Dipash can't read.")
            photoLock.withLock {
                val m = loadPhotos()
                todo.forEach { id -> m[id] = found[id] to now }
                savePhotos(m)
            }
        }
        return photoLock.withLock { val m = loadPhotos(); ids.mapNotNull { id -> m[id.toString()]?.takeIf { WikidataQueries.isFresh(it.second, now) }?.first?.let { id to it } }.toMap() }
    }

    private suspend fun loadPhotos(): MutableMap<String, Pair<String?, Long>> = photos ?: withContext(Dispatchers.IO) {
        val f = dir?.let { File(it, "photos.json") }
        runCatching {
            json.parseToJsonElement(f!!.readText()).jsonObject.mapValues { (_, v) ->
                val o = v as JsonObject
                (o["u"] as? JsonPrimitive)?.contentOrNull to ((o["t"] as? JsonPrimitive)?.longOrNull ?: 0L)
            }.toMutableMap()
        }.getOrNull() ?: mutableMapOf()
    }.also { photos = it }

    private suspend fun savePhotos(m: Map<String, Pair<String?, Long>>) {
        val f = dir?.let { File(it, "photos.json") } ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                f.parentFile?.mkdirs()
                f.writeText(buildJsonObject { m.forEach { (k, v) -> put(k, buildJsonObject { v.first?.let { put("u", it) }; put("t", v.second) }) } }.toString())
            }
        }
    }

    private val topicFilms = HashMap<String, List<com.dipash.app.core.model.Title>>()

    /** Films about [qid] (or set there), kept for the session: The Rabbit Hole. */
    suspend fun filmsAbout(qid: String, setting: Boolean): List<com.dipash.app.core.model.Title> {
        val key = "$qid:$setting"
        photoLock.withLock { topicFilms[key] }?.let { return it }
        val q = WikidataQueries.filmsAboutQuery(qid, setting) ?: return emptyList()
        val list = WikidataQueries.parseFilmsAbout(sparql(q)) ?: throw WikidataException("Wikidata gave an answer Dipash can't read.")
        photoLock.withLock { topicFilms[key] = list }
        return list
    }

    private suspend fun sparql(query: String): String {
        val url = endpoint.toHttpUrl().newBuilder().addQueryParameter("query", query).addQueryParameter("format", "json").build()
        val request = Request.Builder().url(url).header("Accept", "application/sparql-results+json").build()
        return withContext(Dispatchers.IO) {
            val (code, body) = try {
                client.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
            } catch (e: IOException) {
                throw WikidataException("Couldn't reach Wikidata. Check your connection.")
            }
            when {
                code == 429 -> throw WikidataException("Wikidata is busy. Try again in a moment.")
                code !in 200..299 -> throw WikidataException("Wikidata error ($code)")
                else -> body
            }
        }
    }
}
