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

/** "Behind the film": what Wikidata records about a title. Lists are deduped, in the order Wikidata gave them. */
data class FilmFacts(
    val basedOn: List<String> = emptyList(),
    val inspiredBy: List<String> = emptyList(),
    val filmedIn: List<String> = emptyList(),
    val setIn: List<String> = emptyList(),
    val about: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    /** Country of origin (P495): parsed, but the spec names no line for it, so it isn't shown. */
    val countries: List<String> = emptyList(),
    val wikipedia: String? = null,
) {
    /** The lines shown, only those with data, in this order. */
    val lines: List<Pair<String, String>>
        get() = listOfNotNull(
            basedOn.takeIf { it.isNotEmpty() }?.let { "Based on" to it.joinToString(", ") },
            inspiredBy.takeIf { it.isNotEmpty() }?.let { "Inspired by" to it.joinToString(", ") },
            filmedIn.takeIf { it.isNotEmpty() }?.let { "Filmed in" to it.take(5).joinToString(", ") },
            setIn.takeIf { it.isNotEmpty() }?.let { "Set in" to it.take(5).joinToString(", ") },
            about.takeIf { it.isNotEmpty() }?.let { "About" to it.take(5).joinToString(", ") },
            languages.takeIf { it.isNotEmpty() }?.let { "Original language" to it.joinToString(", ") },
        )
    val isEmpty: Boolean get() = lines.isEmpty()
}

/**
 * Batch E · Wikidata queries and parsing (pure, testable; same as iOS). One SPARQL request per use; ids are
 * validated before they go into a query, so nothing else can be injected.
 */
object WikidataQueries {
    const val ENDPOINT = "https://query.wikidata.org/sparql"
    const val MAX_PHOTO_IDS = 30
    const val FACTS_STORE_MS = 7 * 24 * 3_600_000L
    const val PHOTO_STORE_MS = 30 * 24 * 3_600_000L
    const val PHOTO_CREDIT = "Photo: Wikimedia Commons"
    const val NOTHING = "Nothing recorded for this title yet."

    private val IMDB = Regex("tt\\d+")
    private val QID = Regex("Q\\d+")
    private val DIGITS = Regex("\\d+")
    private const val WDT = "http://www.wikidata.org/prop/direct/"

    fun userAgent(version: String) = "Dipash/$version (movie app)"
    fun isImdbId(id: String) = IMDB.matches(id)

    /** The facts query for an IMDb id (P345), or IllegalArgumentException for anything that isn't tt + digits. */
    fun factsQuery(imdbId: String): String {
        require(isImdbId(imdbId)) { "Not an IMDb id" }
        return """
            SELECT ?item ?prop ?value ?valueLabel ?ownLabel ?author ?authorLabel ?article WHERE {
              ?item wdt:P345 "$imdbId" .
              {
                VALUES ?prop { wdt:P144 wdt:P941 wdt:P915 wdt:P840 wdt:P921 wdt:P364 wdt:P495 }
                ?item ?prop ?value .
                OPTIONAL { ?value wdt:P50 ?author . }
                OPTIONAL { ?item wdt:P364/wdt:P424 ?code . ?value rdfs:label ?ownLabel . FILTER(LANG(?ownLabel) = ?code) }
              } UNION {
                ?article schema:about ?item ; schema:isPartOf <https://en.wikipedia.org/> .
              }
              SERVICE wikibase:label { bd:serviceParam wikibase:language "en,mul" . }
            }
            LIMIT 400
        """.trimIndent()
    }

    /** The photo query for TMDB person ids (P4985, as strings): numeric ids only, at most 30; null when none are left. */
    fun photoQuery(ids: List<String>): String? {
        val clean = ids.map { it.trim() }.filter { DIGITS.matches(it) }.distinct().take(MAX_PHOTO_IDS)
        if (clean.isEmpty()) return null
        return "SELECT ?tmdb ?img WHERE { VALUES ?tmdb { ${clean.joinToString(" ") { "\"$it\"" }} } ?p wdt:P4985 ?tmdb ; wdt:P18 ?img . }"
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** SPARQL JSON results: each binding as variable → value. Null when the body isn't SPARQL JSON. */
    fun bindings(body: String): List<Map<String, String>>? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val list = ((root["results"] as? JsonObject)?.get("bindings") as? JsonArray) ?: return null
        return list.mapNotNull { b ->
            (b as? JsonObject)?.mapNotNull { (k, v) -> ((v as? JsonObject)?.get("value") as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap()
        }
    }

    /** Facts from the facts query's answer, for its first item only. Null when the body isn't SPARQL JSON. */
    fun parseFacts(body: String): FilmFacts? {
        val rows = bindings(body) ?: return null
        val item = rows.firstNotNullOfOrNull { it["item"] }
        val mine = rows.filter { it["item"] == item }
        val values = LinkedHashMap<String, LinkedHashMap<String, MutableList<String>>>() // prop -> value id -> authors
        val labels = HashMap<String, String>()
        mine.forEach { r ->
            val prop = r["prop"]?.removePrefix(WDT) ?: return@forEach
            val value = r["value"] ?: return@forEach
            label(r["valueLabel"], r["ownLabel"])?.let { labels.putIfAbsent(value, it) }
            val authors = values.getOrPut(prop) { LinkedHashMap() }.getOrPut(value) { mutableListOf() }
            label(r["authorLabel"], null)?.let { if (it !in authors) authors += it }
        }
        fun list(prop: String, withAuthors: Boolean = false) = values[prop].orEmpty().mapNotNull { (v, authors) ->
            val name = labels[v] ?: return@mapNotNull null
            if (withAuthors && authors.isNotEmpty()) "$name by ${authors.joinToString(" and ")}" else name
        }.distinct()
        val article = rows.firstNotNullOfOrNull { r -> r["article"]?.takeIf { it.startsWith("https://en.wikipedia.org/") } }
        return FilmFacts(
            basedOn = list("P144", withAuthors = true), inspiredBy = list("P941", withAuthors = true),
            filmedIn = list("P915"), setIn = list("P840"), about = list("P921"),
            languages = list("P364"), countries = list("P495"), wikipedia = article,
        )
    }

    /** The English label, else the label in the title's own language; never a bare Q-id. */
    private fun label(en: String?, own: String?): String? =
        en?.trim()?.takeIf { it.isNotEmpty() && !QID.matches(it) } ?: own?.trim()?.takeIf { it.isNotEmpty() && !QID.matches(it) }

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
    private val factsMemory = java.util.concurrent.ConcurrentHashMap<String, FilmFacts>()
    private val photoLock = Mutex()
    private var photos: MutableMap<String, Pair<String?, Long>>? = null

    /** Behind the film for an IMDb id: one request, or none within 7 days of the last. */
    suspend fun facts(imdbId: String): FilmFacts {
        val query = WikidataQueries.factsQuery(imdbId)
        factsMemory[imdbId]?.let { return it }
        val file = dir?.let { File(it, "facts_$imdbId.json") }
        if (file != null) withContext(Dispatchers.IO) {
            if (file.exists() && clock() - file.lastModified() < WikidataQueries.FACTS_STORE_MS) runCatching { WikidataQueries.parseFacts(file.readText()) }.getOrNull() else null
        }?.let { factsMemory[imdbId] = it; return it }
        val body = sparql(query)
        val facts = WikidataQueries.parseFacts(body) ?: throw WikidataException("Wikidata gave an answer Dipash can't read.")
        factsMemory[imdbId] = facts
        if (file != null) withContext(Dispatchers.IO) { runCatching { file.parentFile?.mkdirs(); file.writeText(body); file.setLastModified(clock()) } }
        return facts
    }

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
