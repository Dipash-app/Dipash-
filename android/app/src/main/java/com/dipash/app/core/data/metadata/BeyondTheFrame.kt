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
import java.util.Locale

/*
 * Beyond the Frame (Cinema Journal): a magazine page per film built only from real, openly licensed sources.
 * - Wikipedia (English), through the official Action API: the film article's own sections (Production, Music,
 *   Reception, Themes …), quoted or trimmed at sentence ends, each linked back to its exact section. CC BY-SA 4.0.
 * - Wikidata (CC0): filming locations (with coordinates, country and photo), awards won (year, ceremony) and
 *   nominations, the work it's based on (Open Library id, author, photos), composer and cinematographer (photos,
 *   TMDB ids), the soundtrack album (MusicBrainz id), budget and box office.
 * - Wikimedia Commons: the photos Wikidata names (each file under its own licence; credited on the page).
 * - Open Library: the book's cover. Cover Art Archive: the soundtrack's cover (built from the MusicBrainz id).
 * - TMDB pictures, studios, money, keywords, clips and reviews come from Tmdb.frame, not from here.
 * Nothing is written for a film: if a category has no real material, it isn't shown. Only the IMDb id being viewed
 * (and the ids the answers name) are sent: no account, nothing about the user. Raw answers are cached for a week.
 */

/** Album pages that open on the album itself in the music apps (null: only a search is possible). */
data class FrameListen(val spotify: String? = null, val apple: String? = null)

/** One listen link: its label and the addresses to try in order (an app's own address first, then the web). */
data class ListenLink(val label: String, val uris: List<String>, val exact: Boolean)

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

/**
 * A story: a section of the article, trimmed at a sentence end, with the heading it came from. [hook] is its first
 * sentence or two, shown first; the rest opens in place.
 */
data class FrameStory(val category: FrameCategory, val heading: String, val text: String, val anchor: String) {
    val hook: String get() = FrameParsing.hook(text)
    val hasMore: Boolean get() = text.length > hook.length + 20
}

/** A filming location: its Commons photo, its place on the map, its country (ISO code, for the flag), its article. */
data class FramePlace(val name: String, val image: String?, val lat: Double?, val lon: Double?, val country: String?, val wiki: String?) {
    /** 🇬🇧 from "GB". */
    val flag: String? get() = country?.takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } }?.let { cc -> cc.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") }
    val geo: String? get() = if (lat != null && lon != null) "geo:$lat,$lon?q=$lat,$lon(${java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")})" else null
}

/** An award won: the award, the year, the ceremony, and the Wikipedia page to open (the ceremony's when known). */
data class FrameAward(val name: String, val year: Int?, val ceremony: String?, val wiki: String?)

/** A person from Wikidata (composer, cinematographer, author): Commons photo and TMDB id when Wikidata has them. */
data class FramePerson(val name: String, val image: String?, val tmdbId: Int?)

/** What the film is based on: the work, its authors, when it came out, its Open Library id and cover. */
data class FrameWork(val name: String, val authors: List<FramePerson>, val year: Int?, val openLibrary: String?, val cover: String?, val image: String?, val wiki: String?) {
    val openLibraryUrl: String? get() = openLibrary?.let { id -> if (id.endsWith("W")) "https://openlibrary.org/works/$id" else "https://openlibrary.org/books/$id" }
}

/** The soundtrack album: MusicBrainz release group (for the Cover Art Archive picture and the page). */
data class FrameAlbum(val name: String, val musicBrainz: String?, val year: Int?) {
    val cover: String? get() = musicBrainz?.let { "https://coverartarchive.org/release-group/$it/front-250" }
    val page: String? get() = musicBrainz?.let { "https://musicbrainz.org/release-group/$it" }
}

/** Facts from Wikidata. Money is kept with its ISO currency code, never assumed. */
/** A film Wikidata links to this one (the one it follows or the one that follows it). */
data class FrameFilm(val name: String, val year: Int?, val tmdbId: Int?, val wiki: String?)

/** What a film is about (P921 main subject) or where its story is set (P840), with its Wikidata id: Rabbit Hole doors. */
data class FrameTopic(val label: String, val qid: String, val setting: Boolean)

/** A dated release from Wikidata (P577), with the country or place when given. */
data class FrameDate(val date: String, val place: String?)

data class FrameFacts(
    val article: String? = null,
    val places: List<FramePlace> = emptyList(),
    val awards: List<FrameAward> = emptyList(),
    val nominations: Int = 0,
    val basedOn: List<FrameWork> = emptyList(),
    val composers: List<FramePerson> = emptyList(),
    val cinematographers: List<FramePerson> = emptyList(),
    val soundtrack: FrameAlbum? = null,
    val budget: Money? = null,
    val boxOffice: Money? = null,
    val follows: List<FrameFilm> = emptyList(),
    val followedBy: List<FrameFilm> = emptyList(),
    /** Main subjects (P921): the real event, person or idea it's about. */
    val subjects: List<String> = emptyList(),
    /** Subjects and story settings with their ids (subjects first). */
    val topics: List<FrameTopic> = emptyList(),
    val releases: List<FrameDate> = emptyList(),
    /** Filming began / ended (P580/P582 on the film or on its filming locations). */
    val filmingStart: String? = null,
    val filmingEnd: String? = null,
) {
    val locations: List<String> get() = places.map { it.name }
}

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

/** The page's material from Wikipedia and Wikidata. [quote] is a real sentence from the article quoting a critic. */
data class FrameArticle(
    val articleTitle: String?,
    val articleUrl: String?,
    val stories: List<FrameStory>,
    val quote: FrameStory?,
    val facts: FrameFacts,
    /** Exact album pages on Spotify and Apple Music, when MusicBrainz or Apple's own search found them. */
    val listen: FrameListen = FrameListen(),
    /** After the Credits: the last paragraphs of the article's Plot section (a spoiler, shown only on request). */
    val ending: FrameStory? = null,
    /** Every Themes / Analysis / Interpretation section, each one interpretation as the article reports it. */
    val interpretations: List<FrameStory> = emptyList(),
    /** The article's Sequel / Future / Follow-up section. */
    val sequel: FrameStory? = null,
) {
    /** The film's name without Wikipedia's "(film)" / "(2005 film)". */
    val filmName: String? get() = articleTitle?.replace(Regex("\\s*\\([^)]*\\)$"), "")?.takeIf { it.isNotBlank() }

    /** Fact cards worth showing (each a real Wikidata value). */
    val factCards: List<Pair<String, String>> get() = listOfNotNull(
        facts.budget?.let { "Budget" to it.label },
        facts.boxOffice?.let { "Box office" to it.label },
        facts.awards.size.takeIf { it > 0 }?.let { "Awards won" to it.toString() },
        facts.nominations.takeIf { it > 0 }?.let { "Nominations" to it.toString() },
        facts.basedOn.firstOrNull()?.let { "Based on" to it.name },
        facts.composers.firstOrNull()?.let { "Music by" to it.name },
        facts.cinematographers.firstOrNull()?.let { "Shot by" to it.name },
        facts.places.takeIf { it.isNotEmpty() }?.let { "Filmed in" to it.take(3).joinToString(", ") { p -> p.name } },
    )

    /** Real items on the page: stories, the facts block (at least two facts), the honours, the places, the book, the album. */
    val items: Int get() = stories.size + (if (factCards.size >= 2) 1 else 0) + (if (facts.awards.isNotEmpty()) 1 else 0) +
        (if (facts.places.isNotEmpty()) 1 else 0) + (if (facts.basedOn.isNotEmpty()) 1 else 0) + (if (facts.soundtrack != null) 1 else 0)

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
        val enwiki = "schema:isPartOf <https://en.wikipedia.org/>"
        return """
            SELECT ?kind ?val ?valLabel ?cur ?img ?coord ?iso ?tmdb ?olid ?date ?wiki ?mbid ?author ?authorLabel ?authorImg ?authorTmdb ?cerLabel ?cwiki WHERE {
              ?film wdt:P345 "$imdbId" .
              { ?val schema:about ?film ; $enwiki . BIND("article" AS ?kind) }
              UNION { ?film wdt:P915 ?val . BIND("location" AS ?kind)
                OPTIONAL { ?val wdt:P18 ?img } OPTIONAL { ?val wdt:P625 ?coord } OPTIONAL { ?val wdt:P17/wdt:P297 ?iso }
                OPTIONAL { ?wiki schema:about ?val ; $enwiki } }
              UNION { ?film p:P166 ?st . ?st ps:P166 ?val . BIND("award" AS ?kind)
                OPTIONAL { ?st pq:P585 ?date } OPTIONAL { ?wiki schema:about ?val ; $enwiki }
                OPTIONAL { ?st pq:P805 ?cer . OPTIONAL { ?cwiki schema:about ?cer ; $enwiki } } }
              UNION { ?film wdt:P1411 ?val . BIND("nominated" AS ?kind) }
              UNION { ?film wdt:P144 ?val . BIND("basedOn" AS ?kind)
                OPTIONAL { ?val wdt:P648 ?olid } OPTIONAL { ?val wdt:P577 ?date } OPTIONAL { ?val wdt:P18 ?img }
                OPTIONAL { ?wiki schema:about ?val ; $enwiki }
                OPTIONAL { ?val wdt:P50 ?author . OPTIONAL { ?author wdt:P18 ?authorImg } OPTIONAL { ?author wdt:P4985 ?authorTmdb } } }
              UNION { ?film wdt:P86 ?val . BIND("composer" AS ?kind) OPTIONAL { ?val wdt:P18 ?img } OPTIONAL { ?val wdt:P4985 ?tmdb } }
              UNION { ?film wdt:P344 ?val . BIND("cinematographer" AS ?kind) OPTIONAL { ?val wdt:P18 ?img } OPTIONAL { ?val wdt:P4985 ?tmdb } }
              UNION { ?film wdt:P406 ?val . BIND("soundtrack" AS ?kind) OPTIONAL { ?val wdt:P436 ?mbid } OPTIONAL { ?val wdt:P577 ?date } }
              UNION { ?film wdt:P155 ?val . BIND("follows" AS ?kind) OPTIONAL { ?val wdt:P577 ?date } OPTIONAL { ?val wdt:P4947 ?tmdb } OPTIONAL { ?wiki schema:about ?val ; $enwiki } }
              UNION { ?film wdt:P156 ?val . BIND("followedBy" AS ?kind) OPTIONAL { ?val wdt:P577 ?date } OPTIONAL { ?val wdt:P4947 ?tmdb } OPTIONAL { ?wiki schema:about ?val ; $enwiki } }
              UNION { ?film wdt:P921 ?val . BIND("subject" AS ?kind) }
              UNION { ?film wdt:P840 ?val . BIND("setIn" AS ?kind) }
              UNION { ?film p:P577 ?st . ?st ps:P577 ?date . BIND("release" AS ?kind) OPTIONAL { ?st pq:P291 ?cer } }
              UNION { { ?film wdt:P580 ?date } UNION { ?film p:P915/pq:P580 ?date } BIND("filmStart" AS ?kind) }
              UNION { { ?film wdt:P582 ?date } UNION { ?film p:P915/pq:P582 ?date } BIND("filmEnd" AS ?kind) }
              UNION { ?film p:P2130/psv:P2130 [ wikibase:quantityAmount ?val ; wikibase:quantityUnit ?u ] . ?u wdt:P498 ?cur . BIND("budget" AS ?kind) }
              UNION { ?film p:P2142/psv:P2142 [ wikibase:quantityAmount ?val ; wikibase:quantityUnit ?u ] . ?u wdt:P498 ?cur . BIND("boxOffice" AS ?kind) }
              SERVICE wikibase:label { bd:serviceParam wikibase:language "en". ?val rdfs:label ?valLabel . ?author rdfs:label ?authorLabel . ?cer rdfs:label ?cerLabel . }
            } LIMIT 800
        """.trimIndent()
    }

    private val QID = Regex("Q\\d+")
    private val DAY = Regex("^\\+?(\\d{4}-\\d{2}-\\d{2})")
    private val POINT = Regex("""Point\(([-\d.]+) ([-\d.]+)\)""")
    private fun label(l: String?) = l?.takeIf { it.isNotBlank() && !QID.matches(it) }
    private fun year(d: String?) = d?.let { Regex("""^\+?(\d{4})""").find(it)?.groupValues?.get(1)?.toIntOrNull() }
    private fun commons(img: String?, width: Int) = img?.let(WikidataQueries::commonsFileName)?.let { WikidataQueries.commonsUrl(it).replace("width=300", "width=$width") }
    private fun wiki(u: String?) = u?.takeIf { it.startsWith("https://en.wikipedia.org/wiki/") }

    /** Wikidata's answer → facts. Items with no English label are left out; each item once, with its first picture. */
    fun parseFacts(body: String): FrameFacts? {
        val rows = WikidataQueries.bindings(body) ?: return null
        fun of(kind: String) = rows.filter { it["kind"] == kind }.groupBy { it["val"] }.values.filter { label(it.first()["valLabel"]) != null }
        fun first(g: List<Map<String, String>>, k: String) = g.firstNotNullOfOrNull { it[k] }
        fun people(kind: String) = of(kind).map { g -> FramePerson(label(g.first()["valLabel"])!!, commons(first(g, "img"), 400), first(g, "tmdb")?.toIntOrNull()) }
        fun money(kind: String) = rows.filter { it["kind"] == kind }.mapNotNull { r ->
            val v = r["val"]?.toDoubleOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            val c = r["cur"]?.takeIf { Regex("[A-Z]{3}").matches(it) } ?: return@mapNotNull null
            Money(v, c)
        }.let { list -> list.filter { it.currency == "USD" }.maxByOrNull { it.amount } ?: list.maxByOrNull { it.amount } }
        val places = of("location").map { g ->
            val p = first(g, "coord")?.let { POINT.find(it) }
            FramePlace(label(g.first()["valLabel"])!!, commons(first(g, "img"), 800), p?.groupValues?.get(2)?.toDoubleOrNull(), p?.groupValues?.get(1)?.toDoubleOrNull(), first(g, "iso"), wiki(first(g, "wiki")))
        }
        val awards = rows.filter { it["kind"] == "award" && label(it["valLabel"]) != null }
            .groupBy { it["val"] to year(it["date"]) }.values.map { g ->
                FrameAward(label(g.first()["valLabel"])!!, year(first(g, "date")), label(first(g, "cerLabel")), wiki(first(g, "cwiki")) ?: wiki(first(g, "wiki")))
            }.sortedWith(compareBy({ it.year ?: 9999 }, { it.name }))
        val works = of("basedOn").map { g ->
            val authors = g.filter { label(it["authorLabel"]) != null }.groupBy { it["author"] }.values.map { a ->
                FramePerson(label(a.first()["authorLabel"])!!, commons(first(a, "authorImg"), 400), first(a, "authorTmdb")?.toIntOrNull())
            }
            FrameWork(label(g.first()["valLabel"])!!, authors, g.mapNotNull { year(it["date"]) }.minOrNull(), first(g, "olid")?.takeIf { Regex("OL\\d+[WM]").matches(it) }, null, commons(first(g, "img"), 500), wiki(first(g, "wiki")))
        }
        val album = of("soundtrack").firstOrNull()?.let { g ->
            FrameAlbum(label(g.first()["valLabel"])!!, first(g, "mbid")?.takeIf { Regex("[0-9a-f-]{36}").matches(it) }, g.mapNotNull { year(it["date"]) }.minOrNull())
        }
        val article = rows.firstOrNull { it["kind"] == "article" }?.get("val")?.let(::wiki)
        fun films(kind: String) = of(kind).map { g ->
            FrameFilm(label(g.first()["valLabel"])!!, g.mapNotNull { year(it["date"]) }.minOrNull(), first(g, "tmdb")?.toIntOrNull(), wiki(first(g, "wiki")))
        }
        fun day(d: String?) = d?.let { DAY.find(it)?.groupValues?.get(1) }
        val releases = rows.filter { it["kind"] == "release" }.mapNotNull { r -> day(r["date"])?.let { FrameDate(it, label(r["cerLabel"])) } }
            .distinct().sortedBy { it.date }
        return FrameFacts(
            follows = films("follows"), followedBy = films("followedBy"),
            subjects = of("subject").map { label(it.first()["valLabel"])!! },
            topics = listOf("subject" to false, "setIn" to true).flatMap { (k, setting) ->
                of(k).mapNotNull { g -> g.first()["val"]?.substringAfterLast('/')?.takeIf { it.matches(QID) }?.let { FrameTopic(label(g.first()["valLabel"])!!, it, setting) } }
            },
            releases = releases,
            filmingStart = rows.filter { it["kind"] == "filmStart" }.mapNotNull { day(it["date"]) }.minOrNull(),
            filmingEnd = rows.filter { it["kind"] == "filmEnd" }.mapNotNull { day(it["date"]) }.maxOrNull(),
            article = article, places = places, awards = awards,
            nominations = rows.filter { it["kind"] == "nominated" }.mapNotNull { it["val"] }.distinct().size,
            basedOn = works, composers = people("composer"), cinematographers = people("cinematographer"), soundtrack = album,
            budget = money("budget"), boxOffice = money("boxOffice"),
        )
    }

    private val SPOTIFY_ALBUM = Regex("^https://open\\.spotify\\.com/(?:intl-[a-z]{2}/)?album/([A-Za-z0-9]{10,})")
    private val APPLE_ALBUM = Regex("^https://(?:music|itunes)\\.apple\\.com/[a-z]{2}/album/[^?#\\s]+")

    /**
     * MusicBrainz releases (browsed by release group with inc=url-rels) → the first exact Spotify and Apple Music album
     * pages among their links ("streaming", "free streaming", "purchase for download" …).
     */
    fun musicBrainzListen(body: String?): FrameListen = runCatching {
        val root = Json.parseToJsonElement(body ?: return FrameListen()).jsonObject
        val holders = listOf(root) + ((root["releases"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject })
        val urls = holders.flatMap { h -> (h["relations"] as? JsonArray).orEmpty().mapNotNull { r ->
            (((r as? JsonObject)?.get("url") as? JsonObject)?.get("resource") as? JsonPrimitive)?.contentOrNull
        } }
        FrameListen(
            spotify = urls.firstNotNullOfOrNull { u -> SPOTIFY_ALBUM.find(u)?.let { "https://open.spotify.com/album/${it.groupValues[1]}" } },
            apple = urls.firstNotNullOfOrNull { u -> APPLE_ALBUM.find(u)?.value?.replace("://itunes.apple.com/", "://music.apple.com/") },
        )
    }.getOrDefault(FrameListen())

    private fun words(s: String) = s.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    /**
     * Apple's own search (iTunes Search API, entity=album) → the album page for this film's soundtrack, or null. The
     * album must carry the film's name (or the soundtrack's exact name); soundtrack/score albums and the right year win.
     */
    fun itunesAlbum(body: String?, film: String?, album: String?, year: Int?): String? = runCatching {
        val results = (Json.parseToJsonElement(body ?: return null).jsonObject["results"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val f = film?.let(::words)?.takeIf { it.isNotEmpty() }
        val a = album?.let(::words)?.takeIf { it.isNotEmpty() }
        results.mapNotNull { r ->
            fun str(k: String) = (r[k] as? JsonPrimitive)?.contentOrNull
            val name = str("collectionName")?.let(::words) ?: return@mapNotNull null
            val url = str("collectionViewUrl")?.takeIf { APPLE_ALBUM.containsMatchIn(it) } ?: return@mapNotNull null
            val matches = (a != null && name == a) || (f != null && (" $name ").contains(" $f "))
            if (!matches) return@mapNotNull null
            var score = 0
            if (a != null && name == a) score += 4
            if (Regex("soundtrack|score|motion picture|music from").containsMatchIn(name)) score += 2
            if (year != null && str("releaseDate")?.take(4)?.toIntOrNull() == year) score += 1
            score to url.substringBefore('?').replace("://itunes.apple.com/", "://music.apple.com/")
        }.maxByOrNull { it.first }?.second
    }.getOrNull()

    /**
     * What the Listen links open: exact album pages when known. Otherwise Spotify's own search address (its app lands on
     * the results, unlike a web search address), then the web search; Apple Music's web search; YouTube Music's search.
     */
    fun listenLinks(listen: FrameListen, query: String): List<ListenLink> {
        val web = java.net.URLEncoder.encode(query, "UTF-8")
        val app = web.replace("+", "%20")
        return listOf(
            listen.spotify?.let { ListenLink("Spotify", listOf(it), true) }
                ?: ListenLink("Spotify (search)", listOf("spotify:search:$app", "https://open.spotify.com/search/$app"), false),
            ListenLink("YouTube Music", listOf("https://music.youtube.com/search?q=$web"), false),
            listen.apple?.let { ListenLink("Apple Music", listOf(it), true) }
                ?: ListenLink("Apple Music (search)", listOf("https://music.apple.com/search?term=$web"), false),
        )
    }

    /** Open Library: a work's JSON → its first cover picture (edition ids go straight to the cover service). */
    fun openLibraryCover(olid: String, workJson: String?): String? {
        if (olid.endsWith("M")) return "https://covers.openlibrary.org/b/olid/$olid-L.jpg"
        val id = runCatching { ((Json.parseToJsonElement(workJson ?: return null).jsonObject["covers"] as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.contentOrNull?.toLongOrNull() }.getOrNull()
        return id?.takeIf { it > 0 }?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" }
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

    /** The first sentence, or the first two when the first is short: the story's opening line. */
    fun hook(text: String): String {
        val parts = text.split(SENTENCE_END)
        val one = parts.first()
        return if (one.length < 80 && parts.size > 1 && one.length + parts[1].length < 240) "$one ${parts[1]}" else one
    }

    /** The Plot section's last one or two paragraphs: how it ends, in the article's words. */
    fun ending(sections: List<Section>): FrameStory? {
        val plot = sections.filter { it.h2.lowercase(Locale.ROOT) in listOf("plot", "synopsis", "plot summary", "story") }
        val paras = plot.flatMap { it.text.split("\n").map { p -> p.trim() }.filter { p -> p.length > 40 } }
        if (paras.isEmpty()) return null
        val two = paras.takeLast(2).joinToString("\n")
        val text = if (two.length <= 1400) two else paras.last().let { if (it.length <= 1400) it else trimToSentences(it, 1400) }
        return FrameStory(FrameCategory.Legacy, plot.first().h2, text, plot.first().h2.replace(' ', '_'))
    }

    /** Each Themes / Analysis / Interpretation section (not only the fullest), for After the Credits. */
    fun interpretations(sections: List<Section>): List<FrameStory> = sections
        .filter { categoryOf(it.h2, it.h3) == FrameCategory.LookAgain && it.text.replace(Regex("\\s+"), " ").length >= 200 }
        .map { val h = it.h3 ?: it.h2; FrameStory(FrameCategory.LookAgain, h, trimToSentences(it.text, 1400), h.replace(' ', '_')) }
        .take(4)

    /** A Sequel / Prequel / Future / Follow-up section. */
    fun sequel(sections: List<Section>): FrameStory? = sections.firstOrNull { s ->
        val h = (s.h3 ?: s.h2).lowercase(Locale.ROOT)
        listOf("sequel", "prequel", "follow-up", "future", "franchise", "spin-off").any { h.contains(it) } && s.text.length >= 120
    }?.let { val h = it.h3 ?: it.h2; FrameStory(FrameCategory.Legacy, h, trimToSentences(it.text, 1400), h.replace(' ', '_')) }

    /** A Wikidata date for people: "16 September 2005", or only the year when Wikidata gives 1 January (year precision). */
    fun dateLabel(iso: String): String {
        val d = runCatching { java.time.LocalDate.parse(iso.take(10)) }.getOrNull() ?: return iso.take(4)
        if (d.monthValue == 1 && d.dayOfMonth == 1) return d.year.toString()
        return d.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))
    }

    /** One story per section kind, the fullest one; at least [minChars] of real text. */
    fun stories(sections: List<Section>, minChars: Int = 220): List<FrameStory> {
        val byCat = LinkedHashMap<FrameCategory, FrameStory>()
        sections.forEach { s ->
            val cat = categoryOf(s.h2, s.h3) ?: return@forEach
            val clean = s.text.replace(Regex("\\s+"), " ").trim()
            if (clean.length < minChars) return@forEach
            val heading = s.h3 ?: s.h2
            val story = FrameStory(cat, heading, trimToSentences(s.text, 1400), heading.replace(' ', '_'))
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

    fun article(facts: FrameFacts, extract: String?, cover: String? = null, musicBrainz: String? = null, itunes: String? = null): FrameArticle {
        val secs = extract?.let(::sections).orEmpty()
        val title = facts.article?.let(::articleTitle)
        val f = if (cover != null) facts.copy(basedOn = facts.basedOn.mapIndexed { i, w -> if (i == 0) w.copy(cover = cover) else w }) else facts
        val base = FrameArticle(title, facts.article, stories(secs), pullQuote(secs), f, ending = ending(secs), interpretations = interpretations(secs), sequel = sequel(secs))
        val mb = musicBrainzListen(musicBrainz)
        val apple = mb.apple ?: itunesAlbum(itunes, base.filmName, f.soundtrack?.name, f.soundtrack?.year)
        return base.copy(listen = mb.copy(apple = apple))
    }

    // ---------- the cache file: the services' own answers, parsed again on reading ----------

    fun encode(sparql: String, extract: String?, cover: String?, savedAt: Long, musicBrainz: String? = null, itunes: String? = null): String = buildJsonObject {
        put("t", savedAt); put("s", sparql); extract?.let { put("x", it) }; cover?.let { put("c", it) }
        musicBrainz?.let { put("m", it) }; itunes?.let { put("i", it) }
    }.toString()

    fun decode(body: String): Pair<FrameArticle, Long>? = runCatching {
        val o = Json.parseToJsonElement(body).jsonObject
        fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
        article(parseFacts(s("s")!!)!!, s("x"), s("c"), s("m"), s("i")) to ((o["t"] as? JsonPrimitive)?.longOrNull ?: 0L)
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
    private val openLibrary: String = "https://openlibrary.org",
    private val musicBrainz: String = "https://musicbrainz.org",
    private val itunes: String = "https://itunes.apple.com",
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
        val sparql = get(sparqlEndpoint.toHttpUrl().newBuilder().addQueryParameter("query", query).addQueryParameter("format", "json").build().toString(), "application/sparql-results+json")
        val facts = FrameParsing.parseFacts(sparql) ?: throw IOException("Wikidata gave an answer Dipash can't read.")
        val extract = facts.article?.let(FrameParsing::articleTitle)?.let { title ->
            val url = wikipediaApi.toHttpUrl().newBuilder()
                .addQueryParameter("action", "query").addQueryParameter("prop", "extracts").addQueryParameter("explaintext", "1")
                .addQueryParameter("exsectionformat", "wiki").addQueryParameter("redirects", "1").addQueryParameter("titles", title)
                .addQueryParameter("format", "json").addQueryParameter("formatversion", "2").build().toString()
            runCatching { FrameParsing.extract(get(url, "application/json")) }.getOrNull()
        }
        // The book's cover from Open Library (open, no key): one small request for a work id, none for an edition id.
        val cover = facts.basedOn.firstOrNull()?.openLibrary?.let { olid ->
            val json = if (olid.endsWith("W")) runCatching { get("$openLibrary/works/$olid.json", "application/json") }.getOrNull() else null
            FrameParsing.openLibraryCover(olid, json)
        }
        // Exact album pages for the Listen links: MusicBrainz's own links for the soundtrack (open, no key), then Apple's
        // public search for the album when MusicBrainz has no Apple Music link. Only the album's or film's name is sent.
        val mbid = facts.soundtrack?.musicBrainz
        val mb = mbid?.let { id ->
            runCatching { get("$musicBrainz/ws/2/release?release-group=$id&inc=url-rels&fmt=json&limit=25", "application/json") }.getOrNull()
        }
        val film = FrameParsing.article(facts, null).filmName
        val term = facts.soundtrack?.name ?: film?.let { "$it soundtrack" }
        val it = if (FrameParsing.musicBrainzListen(mb).apple == null && term != null) runCatching {
            get(itunes.toHttpUrl().newBuilder().addPathSegment("search").addQueryParameter("term", term).addQueryParameter("entity", "album")
                .addQueryParameter("media", "music").addQueryParameter("limit", "10").build().toString(), "application/json")
        }.getOrNull() else null
        val article = FrameParsing.article(facts, extract, cover, mb, it)
        lock.withLock { memory[imdbId] = article }
        withContext(Dispatchers.IO) { runCatching { file(imdbId)?.let { f -> f.parentFile?.mkdirs(); f.writeText(FrameParsing.encode(sparql, extract, cover, clock(), mb, it)) } } }
        return article
    }

    private suspend fun get(url: String, accept: String): String = withContext(Dispatchers.IO) {
        val (code, body) = try {
            client.newCall(Request.Builder().url(url).header("Accept", accept).build()).execute().use { it.code to it.body?.string().orEmpty() }
        } catch (e: IOException) { throw IOException("Couldn't reach Wikipedia. Check your connection.") }
        if (code !in 200..299) throw IOException("Wikipedia error ($code)")
        body
    }

    // "frame3_": the query gained connections, subjects, settings, releases and filming dates; older copies are fetched again.
    private fun file(id: String) = dir?.let { File(it, "frame3_$id.json") }

    private suspend fun readDisk(id: String): FrameArticle? = withContext(Dispatchers.IO) {
        val f = file(id)?.takeIf { it.exists() } ?: return@withContext null
        val (a, t) = runCatching { FrameParsing.decode(f.readText()) }.getOrNull() ?: return@withContext null
        a.takeIf { WikidataQueries.isFresh(t, clock(), STORE_MS) }
    }

    companion object { const val STORE_MS = 7 * 24 * 3_600_000L }
}
