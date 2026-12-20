package com.dipash.app.core.data.metadata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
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
import java.util.Locale

/*
 * Beyond the Frame (Cinema Journal): a magazine page per film built only from real, openly licensed sources.
 * - Wikipedia (English), through the official Action API: the film article's own sections (Production, Music,
 *   Reception, Themes …), quoted or trimmed at sentence ends, each linked back to its section. CC BY-SA 4.0.
 * - Wikidata (CC0): the article's name, filming locations, awards won and nominated, what it's based on, composer,
 *   cinematographer, budget and box office.
 * Nothing is written for a film: if a category has no real material, it isn't shown. Only the IMDb id being viewed
 * is sent (no account, nothing about the user). Answers are cached on disk for a week.
 */

/** One of the magazine's sections, in the order they appear. */
enum class FrameCategory(val title: String, val kicker: String) {
    BehindTheScenes("Behind the scenes", "How it was made"),
    People("The people behind it", "Casting and crew"),
    WorldOfTheFilm("The world of the film", "Places and design"),
    SoundAndVision("Sound & vision", "Music, pictures, effects"),
    FactOrFiction("Fact or fiction?", "The real story behind it"),
    HiddenInPlainSight("Hidden in plain sight", "References and homages"),
    LookAgain("Look again", "A reading, not a confirmed fact"),
    Legacy("The legacy", "Reception and influence"),
}

/** A story: a section of the article, trimmed at a sentence end, with the heading it came from. */
data class FrameStory(val category: FrameCategory, val heading: String, val text: String, val anchor: String)

/** Facts from Wikidata. Money is kept with its ISO currency code, never assumed. */
data class FrameFacts(
    val article: String? = null,
    val locations: List<String> = emptyList(),
    val awards: List<String> = emptyList(),
    val nominations: Int = 0,
    val basedOn: List<String> = emptyList(),
    val composers: List<String> = emptyList(),
    val cinematographers: List<String> = emptyList(),
    val budget: Money? = null,
    val boxOffice: Money? = null,
)

data class Money(val amount: Double, val currency: String) {
    /** "$165 million", "₹2.5 billion", "€900,000". */
    val label: String get() {
        val sign = when (currency) { "USD" -> "$"; "EUR" -> "€"; "GBP" -> "£"; "INR" -> "₹"; "JPY" -> "¥"; else -> "" }
        val num = when {
            amount >= 1e9 -> trim(amount / 1e9) + " billion"
            amount >= 1e6 -> trim(amount / 1e6) + " million"
            else -> String.format(Locale.US, "%,.0f", amount)
        }
        return if (sign.isNotEmpty()) sign + num else "$num $currency"
    }
    private fun trim(v: Double) = String.format(Locale.US, "%.1f", v).removeSuffix(".0")
}

/** The whole page's material. [quote] is a real sentence from the article (a critic's words in quotation marks). */
data class FrameArticle(
    val articleTitle: String?,
    val articleUrl: String?,
    val stories: List<FrameStory>,
    val quote: FrameStory?,
    val facts: FrameFacts,
) {
    /** Fact cards worth showing (each a real Wikidata value). */
    val factCards: List<Pair<String, String>> get() = listOfNotNull(
        facts.budget?.let { "Budget" to it.label },
        facts.boxOffice?.let { "Box office" to it.label },
        facts.awards.size.takeIf { it > 0 }?.let { "Awards won" to it.toString() },
        facts.nominations.takeIf { it > 0 }?.let { "Nominations" to it.toString() },
        facts.basedOn.firstOrNull()?.let { "Based on" to it },
        facts.composers.firstOrNull()?.let { "Music by" to it },
        facts.cinematographers.firstOrNull()?.let { "Shot by" to it },
        facts.locations.takeIf { it.isNotEmpty() }?.let { "Filmed in" to it.take(3).joinToString(", ") },
    )

    /** Real items on the page: stories, the facts block (at least two facts), the honours list. */
    val items: Int get() = stories.size + (if (factCards.size >= 2) 1 else 0) + (if (facts.awards.isNotEmpty()) 1 else 0)

    /** "Beyond the Frame" is offered only with enough real material: at least three items, two of them stories. */
    val worthShowing: Boolean get() = items >= MIN_ITEMS && stories.size >= 2

    companion object { const val MIN_ITEMS = 3 }
}

/** Queries and parsing: pure and tested. */
object FrameParsing {
    const val WIKIPEDIA_API = "https://en.wikipedia.org/w/api.php"
    private val IMDB = Regex("tt\\d{5,10}")

    /** One SPARQL query for the film with this IMDb id; null when the id isn't an IMDb id (nothing else goes in). */
    fun factsQuery(imdbId: String): String? {
        if (!IMDB.matches(imdbId)) return null
        return """
            SELECT ?kind ?val ?valLabel ?cur WHERE {
              ?film wdt:P345 "$imdbId" .
              { ?val schema:about ?film ; schema:isPartOf <https://en.wikipedia.org/> . BIND("article" AS ?kind) }
              UNION { ?film wdt:P915 ?val . BIND("location" AS ?kind) }
              UNION { ?film wdt:P166 ?val . BIND("award" AS ?kind) }
              UNION { ?film wdt:P1411 ?val . BIND("nominated" AS ?kind) }
              UNION { ?film wdt:P144 ?val . BIND("basedOn" AS ?kind) }
              UNION { ?film wdt:P86 ?val . BIND("composer" AS ?kind) }
              UNION { ?film wdt:P344 ?val . BIND("cinematographer" AS ?kind) }
              UNION { ?film p:P2130/psv:P2130 [ wikibase:quantityAmount ?val ; wikibase:quantityUnit ?u ] . ?u wdt:P498 ?cur . BIND("budget" AS ?kind) }
              UNION { ?film p:P2142/psv:P2142 [ wikibase:quantityAmount ?val ; wikibase:quantityUnit ?u ] . ?u wdt:P498 ?cur . BIND("boxOffice" AS ?kind) }
              SERVICE wikibase:label { bd:serviceParam wikibase:language "en". }
            } LIMIT 400
        """.trimIndent()
    }

    /** Wikidata's answer → facts. Labels that are only an item id (no English label) are left out. */
    fun parseFacts(body: String): FrameFacts? {
        val rows = WikidataQueries.bindings(body) ?: return null
        fun labels(kind: String) = rows.filter { it["kind"] == kind }.mapNotNull { r ->
            r["valLabel"]?.takeIf { l -> l.isNotBlank() && !Regex("Q\\d+").matches(l) }
        }.distinct()
        fun money(kind: String) = rows.filter { it["kind"] == kind }.mapNotNull { r ->
            val v = r["val"]?.toDoubleOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            val c = r["cur"]?.takeIf { Regex("[A-Z]{3}").matches(it) } ?: return@mapNotNull null
            Money(v, c)
        }.let { list -> list.filter { it.currency == "USD" }.maxByOrNull { it.amount } ?: list.maxByOrNull { it.amount } }
        val article = rows.firstOrNull { it["kind"] == "article" }?.get("val")?.takeIf { it.startsWith("https://en.wikipedia.org/wiki/") }
        return FrameFacts(
            article = article,
            locations = labels("location"), awards = labels("award"),
            nominations = rows.filter { it["kind"] == "nominated" }.mapNotNull { it["val"] }.distinct().size,
            basedOn = labels("basedOn"), composers = labels("composer"), cinematographers = labels("cinematographer"),
            budget = money("budget"), boxOffice = money("boxOffice"),
        )
    }

    /** "https://en.wikipedia.org/wiki/Interstellar_(film)" → "Interstellar (film)". */
    fun articleTitle(url: String): String? =
        url.substringAfter("/wiki/", "").ifEmpty { null }?.let { runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrNull() }?.replace('_', ' ')

    /** The Action API's plain-text extract from its JSON answer. */
    fun extract(body: String): String? = runCatching {
        val root = Json.parseToJsonElement(body).jsonObject
        val pages = (root["query"] as? JsonObject)?.get("pages") as? JsonArray
        ((pages?.firstOrNull() as? JsonObject)?.get("extract") as? JsonPrimitive)?.contentOrNull
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /** A heading path and the text under it. */
    data class Section(val h2: String, val h3: String?, val text: String)

    private val HEADING = Regex("^(={2,4})\\s*(.+?)\\s*\\1\\s*$")

    /** Splits a plain-text extract ("== Production ==" headings) into sections with their text. */
    fun sections(extract: String): List<Section> {
        val out = ArrayList<Section>()
        var h2 = ""; var h3: String? = null
        val buf = StringBuilder()
        fun flush() { val t = buf.toString().trim(); if (t.isNotEmpty() && h2.isNotEmpty()) out += Section(h2, h3, t); buf.clear() }
        extract.lines().forEach { line ->
            val m = HEADING.matchEntire(line.trim())
            if (m != null) {
                flush()
                when (m.groupValues[1].length) { 2 -> { h2 = m.groupValues[2]; h3 = null } else -> h3 = m.groupValues[2] }
            } else buf.append(line).append('\n')
        }
        flush()
        return out
    }

    private val SKIP = listOf("plot", "synopsis", "premise", "cast", "see also", "references", "notes", "external links", "further reading", "bibliography", "sources", "citations", "footnotes", "episodes")

    /** Which magazine section a heading belongs to (the subheading first, then its section); null to leave it out. */
    fun categoryOf(h2: String, h3: String?): FrameCategory? {
        fun of(h: String): FrameCategory? {
            val s = h.lowercase(Locale.ROOT)
            return when {
                s in SKIP -> null
                listOf("historical accuracy", "scientific accuracy", "accuracy", "historical basis", "historical context", "real-life", "real life", "factual basis", "science").any { s.contains(it) } -> FrameCategory.FactOrFiction
                listOf("easter egg", "homage", "allusion", "cultural reference", "in-joke", "intertextual").any { s.contains(it) } -> FrameCategory.HiddenInPlainSight
                listOf("theme", "analysis", "interpretation", "symbolism", "style", "motif").any { s.contains(it) } -> FrameCategory.LookAgain
                listOf("music", "soundtrack", "score", "visual effect", "special effect", "effects", "cinematography", "sound design", "animation").any { s.contains(it) } -> FrameCategory.SoundAndVision
                listOf("location", "setting", "production design", "set design", "costume", "design").any { s.contains(it) } -> FrameCategory.WorldOfTheFilm
                listOf("casting").any { s.contains(it) } -> FrameCategory.People
                listOf("reception", "critical response", "box office", "accolade", "award", "legacy", "influence", "impact", "audience response").any { s.contains(it) } -> FrameCategory.Legacy
                listOf("development", "production", "filming", "photography", "writing", "screenplay", "pre-production", "post-production", "conception", "origins").any { s.contains(it) } -> FrameCategory.BehindTheScenes
                else -> null
            }
        }
        val top = h2.lowercase(Locale.ROOT)
        if (top in SKIP) return null
        return h3?.let(::of) ?: of(h2)
    }

    private val SENTENCE_END = Regex("""(?<=[.!?]["”’)]?)\s+(?=[A-Z“"(])""")

    /** The first sentences of [text] up to about [max] characters, ending at a sentence end (never mid-sentence). */
    fun trimToSentences(text: String, max: Int = 620): String {
        val para = text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        if (para.length <= max) return para
        val parts = para.split(SENTENCE_END)
        val sb = StringBuilder()
        for (p in parts) { if (sb.isNotEmpty() && sb.length + p.length + 1 > max) break; if (sb.isNotEmpty()) sb.append(' '); sb.append(p) }
        return sb.toString()
    }

    /** One story per section kind, the fullest one; at least [minChars] of real text. */
    fun stories(sections: List<Section>, minChars: Int = 220): List<FrameStory> {
        val byCat = LinkedHashMap<FrameCategory, FrameStory>()
        sections.forEach { s ->
            val cat = categoryOf(s.h2, s.h3) ?: return@forEach
            val clean = s.text.replace(Regex("\\s+"), " ").trim()
            if (clean.length < minChars) return@forEach
            val heading = s.h3 ?: s.h2
            val story = FrameStory(cat, heading, trimToSentences(s.text), heading.replace(' ', '_'))
            val have = byCat[cat]
            if (have == null || (have.text.length < 300 && story.text.length > have.text.length)) byCat[cat] = story
        }
        return FrameCategory.entries.mapNotNull { byCat[it] }
    }

    private val QUOTED = Regex("""[“"]([^”"]{25,200})[”"]""")

    /** A critic's words in quotation marks from Reception/Legacy, as the whole real sentence they appear in. */
    fun pullQuote(sections: List<Section>): FrameStory? {
        sections.filter { categoryOf(it.h2, it.h3) == FrameCategory.Legacy }.forEach { s ->
            val text = s.text.split("\n").joinToString(" ")
            text.split(SENTENCE_END).forEach { sentence ->
                if (sentence.length in 50..260 && QUOTED.containsMatchIn(sentence)) {
                    val heading = s.h3 ?: s.h2
                    return FrameStory(FrameCategory.Legacy, heading, sentence.trim(), heading.replace(' ', '_'))
                }
            }
        }
        return null
    }

    fun article(facts: FrameFacts, extract: String?): FrameArticle {
        val secs = extract?.let(::sections).orEmpty()
        val title = facts.article?.let(::articleTitle)
        return FrameArticle(title, facts.article, stories(secs), pullQuote(secs), facts)
    }

    // ---------- the cache file (our own small JSON) ----------

    fun encode(a: FrameArticle, savedAt: Long): String = buildJsonObject {
        put("t", savedAt)
        a.articleTitle?.let { put("title", it) }
        a.articleUrl?.let { put("url", it) }
        fun story(s: FrameStory) = buildJsonObject { put("c", s.category.name); put("h", s.heading); put("x", s.text); put("a", s.anchor) }
        put("stories", buildJsonArray { a.stories.forEach { add(story(it)) } })
        a.quote?.let { put("quote", story(it)) }
        val f = a.facts
        put("facts", buildJsonObject {
            f.article?.let { put("article", it) }
            fun list(k: String, l: List<String>) = put(k, buildJsonArray { l.forEach { add(it) } })
            list("loc", f.locations); list("aw", f.awards); put("nom", f.nominations); list("bo", f.basedOn); list("co", f.composers); list("ci", f.cinematographers)
            f.budget?.let { put("bud", it.amount); put("budc", it.currency) }
            f.boxOffice?.let { put("box", it.amount); put("boxc", it.currency) }
        })
    }.toString()

    fun decode(body: String): Pair<FrameArticle, Long>? = runCatching {
        val o = Json.parseToJsonElement(body).jsonObject
        fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
        fun JsonObject.l(k: String) = (this[k] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        fun story(x: JsonObject) = FrameStory(FrameCategory.valueOf(x.s("c")!!), x.s("h")!!, x.s("x")!!, x.s("a")!!)
        val f = o["facts"] as JsonObject
        fun money(a: String, c: String) = f.s(a)?.toDoubleOrNull()?.let { amt -> f.s(c)?.let { Money(amt, it) } }
        FrameArticle(
            o.s("title"), o.s("url"),
            (o["stories"] as JsonArray).map { story(it as JsonObject) },
            (o["quote"] as? JsonObject)?.let(::story),
            FrameFacts(f.s("article"), f.l("loc"), f.l("aw"), f.s("nom")?.toIntOrNull() ?: 0, f.l("bo"), f.l("co"), f.l("ci"), money("bud", "budc"), money("box", "boxc")),
        ) to ((o["t"] as? JsonPrimitive)?.longOrNull ?: 0L)
    }.getOrNull()
}

/**
 * Fetches and caches Beyond the Frame material: one Wikidata query and, when there is an English article, one
 * Wikipedia request for its plain text. Cached a week per IMDb id, so opening a film again costs nothing.
 */
class BeyondTheFrame(
    http: OkHttpClient,
    version: String,
    private val dir: File?,
    private val sparqlEndpoint: String = WikidataQueries.ENDPOINT,
    private val wikipediaApi: String = FrameParsing.WIKIPEDIA_API,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val agent = WikidataQueries.userAgent(version)
    private val client = http.newBuilder().addNetworkInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", agent).build()) }.build()
    private val memory = HashMap<String, FrameArticle>()
    private val lock = Mutex()

    /** Already-known material for this id (memory or a fresh disk copy), without the network. */
    suspend fun cached(imdbId: String): FrameArticle? = lock.withLock { memory[imdbId] } ?: readDisk(imdbId)?.also { lock.withLock { memory[imdbId] = it } }

    /** The material for this IMDb id: from the cache, else fetched. Null for ids that aren't IMDb ids. */
    suspend fun load(imdbId: String): FrameArticle? {
        cached(imdbId)?.let { return it }
        val query = FrameParsing.factsQuery(imdbId) ?: return null
        val facts = FrameParsing.parseFacts(get(sparqlEndpoint.toHttpUrl().newBuilder().addQueryParameter("query", query).addQueryParameter("format", "json").build().toString(), "application/sparql-results+json"))
            ?: throw IOException("Wikidata gave an answer Dipash can't read.")
        val extract = facts.article?.let(FrameParsing::articleTitle)?.let { title ->
            val url = wikipediaApi.toHttpUrl().newBuilder()
                .addQueryParameter("action", "query").addQueryParameter("prop", "extracts").addQueryParameter("explaintext", "1")
                .addQueryParameter("exsectionformat", "wiki").addQueryParameter("redirects", "1").addQueryParameter("titles", title)
                .addQueryParameter("format", "json").addQueryParameter("formatversion", "2").build().toString()
            runCatching { FrameParsing.extract(get(url, "application/json")) }.getOrNull()
        }
        val article = FrameParsing.article(facts, extract)
        lock.withLock { memory[imdbId] = article }
        writeDisk(imdbId, article)
        return article
    }

    private suspend fun get(url: String, accept: String): String = withContext(Dispatchers.IO) {
        val (code, body) = try {
            client.newCall(Request.Builder().url(url).header("Accept", accept).build()).execute().use { it.code to it.body?.string().orEmpty() }
        } catch (e: IOException) { throw IOException("Couldn't reach Wikipedia. Check your connection.") }
        if (code !in 200..299) throw IOException("Wikipedia error ($code)")
        body
    }

    private fun file(id: String) = dir?.let { File(it, "frame_$id.json") }

    private suspend fun readDisk(id: String): FrameArticle? = withContext(Dispatchers.IO) {
        val f = file(id)?.takeIf { it.exists() } ?: return@withContext null
        val (a, t) = runCatching { FrameParsing.decode(f.readText()) }.getOrNull() ?: return@withContext null
        a.takeIf { WikidataQueries.isFresh(t, clock(), STORE_MS) }
    }

    private suspend fun writeDisk(id: String, a: FrameArticle) = withContext(Dispatchers.IO) {
        runCatching { file(id)?.let { it.parentFile?.mkdirs(); it.writeText(FrameParsing.encode(a, clock())) } }
    }

    companion object { const val STORE_MS = 7 * 24 * 3_600_000L }
}
