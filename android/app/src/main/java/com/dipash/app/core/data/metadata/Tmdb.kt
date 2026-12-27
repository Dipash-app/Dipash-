package com.dipash.app.core.data.metadata

import com.dipash.app.core.model.Episode
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleDetails
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class TmdbException(message: String) : IOException(message)

/** Someone in the cast or crew. `role` is the character for cast, the job for crew. */
data class Person(val id: Int, val name: String, val role: String?, val photo: String?)

data class TitleCollection(val id: Int, val name: String, val backdrop: String?, val parts: List<Title>)

data class SeasonInfo(val number: Int, val name: String, val poster: String?, val overview: String?, val episodeCount: Int, val airDate: String?)

/** What TMDB adds to a title page on top of the basic details. */
data class WatchProvider(val id: Int, val name: String, val logo: String?)

data class TmdbExtras(
    val tmdbId: Int,
    val cast: List<Person> = emptyList(),
    val crew: List<Person> = emptyList(),
    val recommendations: List<Title> = emptyList(),
    val similar: List<Title> = emptyList(),
    val collection: TitleCollection? = null,
    val seasons: List<SeasonInfo> = emptyList(),
    val rating: Double? = null,
    /** The official age rating (India first, then the US, then the UK), with the board's reasons where given. */
    val certification: ContentRating? = null,
    /** Films only, and only when TMDB marks it: scenes during and/or after the credits. */
    val creditScenes: CreditScenes? = null,
    /** YouTube trailers and teasers, trailers first, official ones first, newest first. */
    val videos: List<TmdbVideo> = emptyList(),
    /** TMDB keywords (ids and names, lower case as TMDB gives them), for Déjà vu. */
    val keywords: List<Keyword> = emptyList(),
    /** The language it was made in (ISO 639-1, e.g. "ko"). */
    val originalLanguage: String? = null,
    /** Films: each country's release dates (premieres with their festival note, cinemas, digital …). */
    val releases: List<TmdbRelease> = emptyList(),
    /** A poster with no words on it (TMDB language "none" or "xx"), for the tall cover on phones; null if TMDB has none. */
    val textlessPoster: String? = null,
)

/** One release from TMDB's release_dates: type 1 premiere, 2 limited, 3 cinemas, 4 digital, 5 physical, 6 TV. */
data class TmdbRelease(val country: String, val type: Int, val date: String, val note: String?)

/** A person who worked with a director on two or more of their films. */
data class Collaborator(val id: Int, val name: String, val role: String, val photo: String?, val films: Int)

/**
 * A director's signature, counted from TMDB: their films as director (released ones), the years, the genres and
 * keywords that come back most, who keeps working with them, and the average TMDB score. Statistics only, no prose.
 */
data class DirectorSignature(
    val id: Int,
    val name: String,
    val films: List<Title>,
    val firstYear: Int?,
    val lastYear: Int?,
    val genres: List<Pair<String, Int>>,
    val keywords: List<Pair<String, Int>>,
    val collaborators: List<Collaborator>,
    val averageRating: Double?,
    val stills: List<String>,
) {
    /** "Mara Quinn's 7th feature · mostly drama and thriller · since 2009": only what the numbers say. */
    fun styleLine(currentTmdbId: Int?): String? {
        if (films.size < 2) return null
        val sorted = films.sortedBy { it.year ?: "9999" }
        val index = currentTmdbId?.let { id -> sorted.indexOfFirst { Tmdb.parseTitleId(it.id)?.second == id } }?.takeIf { it >= 0 }
        val nth = index?.let { "${name.substringAfterLast(' ').ifEmpty { name }}'s ${ordinal(it + 1)} film" } ?: "${films.size} films as director"
        val g = genres.take(2).map { it.first.lowercase(java.util.Locale.ROOT) }.takeIf { it.isNotEmpty() }?.let { "mostly ${it.joinToString(" and ")}" }
        val since = firstYear?.let { "since $it" }
        return listOfNotNull(nth, g, since).joinToString(" · ")
    }

    companion object {
        fun ordinal(n: Int): String = n.toString() + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }
    }
}

/** A production company, with its logo when TMDB has one. */
data class TmdbCompany(val id: Int, val name: String, val logo: String?)

/** A making-of clip on YouTube (TMDB video types "Featurette" and "Behind the Scenes"). */
data class TmdbMakingOf(val key: String, val name: String, val type: String) {
    val thumbnail: String get() = "https://i.ytimg.com/vi/$key/hqdefault.jpg"
    val url: String get() = "https://www.youtube.com/watch?v=$key"
}

/** A review posted on TMDB, credited to its author. */
data class TmdbReview(val author: String, val text: String, val url: String?, val rating: Double?)

/** Beyond the Frame's share of TMDB: pictures, companies, money (films only), keywords, making-of clips, reviews. */
data class TmdbFrame(
    val backdrops: List<String> = emptyList(),
    val posters: List<String> = emptyList(),
    val companies: List<TmdbCompany> = emptyList(),
    val budget: Long? = null,
    val revenue: Long? = null,
    val keywords: List<Keyword> = emptyList(),
    val makingOf: List<TmdbMakingOf> = emptyList(),
    val reviews: List<TmdbReview> = emptyList(),
    val year: Int? = null,
    /** Who wrote the music, from the full credits whatever TMDB calls the job ("Original Music Composer", "Music" …). */
    val composers: List<Person> = emptyList(),
)

/** A TMDB keyword ("heist", "dream"). */
data class Keyword(val id: Int, val name: String)

/** A trailer or teaser on YouTube. */
data class TmdbVideo(val key: String, val name: String, val type: String, val official: Boolean, val published: String?) {
    /** 16:9 picture from YouTube (no black bars). */
    val thumbnail: String get() = "https://i.ytimg.com/vi/$key/mqdefault.jpg"
}

/** TMDB's "during credits stinger" / "after credits stinger" keywords. Absence means unknown, not "none". */
data class CreditScenes(val during: Boolean, val after: Boolean) {
    val line: String get() = when {
        during && after -> "Scenes during and after the credits"
        after -> "Scene after the credits"
        else -> "Scene during the credits"
    }
    fun encode() = listOfNotNull("during".takeIf { during }, "after".takeIf { after }).joinToString(",")
    companion object {
        const val DURING_ID = 179431
        const val AFTER_ID = 179430
        fun fromKeywordIds(ids: Collection<Int>): CreditScenes? {
            val d = DURING_ID in ids; val a = AFTER_ID in ids
            return if (d || a) CreditScenes(d, a) else null
        }
        fun decode(s: String?): CreditScenes? = s?.split(',')?.map { it.trim() }?.let { fromFlags("during" in it, "after" in it) }
        private fun fromFlags(d: Boolean, a: Boolean) = if (d || a) CreditScenes(d, a) else null
    }
}

/** Where a title comes from, for the Passport: countries (ISO codes), original language, year. */
data class TitleFacts(
    val countries: List<String>,
    val language: String?,
    val year: Int?,
    /** Release date (films) or first air date (series), yyyy-MM-dd: anniversaries. */
    val release: String? = null,
    /** Films: their directors (TMDB person id and name): Double Feature, "5 by one director". */
    val directors: List<Pair<Int, String>> = emptyList(),
    val tmdbId: Int? = null,
    val vote: Double? = null,
    val votes: Int? = null,
    val backdrop: String? = null,
    val name: String? = null,
)

/** A film found by [Tmdb.hiddenGems], with how many TMDB votes it has. */
data class Gem(val title: Title, val votes: Int, val popularity: Double)

/** An official age rating: "UA 16+" (IN), "R" (US), "TV-MA", "15" (GB)… with reasons such as "Violence". */
data class ContentRating(
    val code: String,
    val country: String,
    val reasons: List<String> = emptyList(),
    /** Set when the reasons were borrowed from another country's board (this one listed none). */
    val reasonsCountry: String? = null,
) {
    val reasonLine get() = reasons.joinToString(" · ").ifEmpty { null }
    /** The form the player carries (see [com.dipash.app.core.player.AgeRating]). */
    fun encoded() = com.dipash.app.core.player.AgeRating.encode(code, reasons, country, reasonsCountry)
}

/** One credit on a person's page: the title, what they did on it, and when. */
data class PersonCredit(val title: Title, val role: String?, val department: String, val year: String?, val popularity: Double)

data class PersonDetails(
    val id: Int,
    val name: String,
    val photo: String?,
    val department: String?,
    val biography: String?,
    val birthday: String?,
    val placeOfBirth: String?,
    val credits: List<Title>,
    val deathday: String? = null,
    /** Every credit, newest first, for the filmography tabs. */
    val filmography: List<PersonCredit> = emptyList(),
    /** Their most popular titles. */
    val knownFor: List<Title> = emptyList(),
)

data class PersonResult(val id: Int, val name: String, val photo: String?, val department: String?, val knownFor: String?)

/**
 * TMDB API v3 with the user's own key (a v3 API key, or a v4 read access token). The key is stored
 * Keystore-encrypted and sent in a header or query parameter only; it is never logged or shown in errors.
 *
 * Dipash's titles are keyed by IMDb id, which stream add-ons need. Titles that only TMDB knows (from
 * recommendations, collections, people) use ids like "tmdb:movie:603", resolved to IMDb ids when opened.
 */
class Tmdb(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    private val base: String = "https://api.themoviedb.org/3",
    /** Where people's credits are kept between launches (Connections), or null for memory only. */
    private val dir: java.io.File? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    // Only whether a key is stored (no Keystore decryption), so making this object on the main thread never waits
    // on the secrets lock while other parts read their secrets in the background. The key itself is read on IO.
    private val _connected = MutableStateFlow(secrets.has(K_KEY))
    val connected: StateFlow<Boolean> = _connected
    val isConnected: Boolean get() = _connected.value
    private val imdbCache = HashMap<String, Int>()
    private val ratingCache = HashMap<String, Double?>()
    private val artCache = HashMap<String, Pair<String?, String?>>()

    /** Checks the key with TMDB before saving it. */
    suspend fun connect(key: String) {
        val clean = key.trim()
        if (clean.length < 20 || clean.any { it.isWhitespace() }) throw TmdbException("That doesn't look like a TMDB API key or read access token")
        get("configuration", key = clean)
        secrets.put(K_KEY, clean)
        _connected.value = true
    }

    fun signOut() { secrets.remove(K_KEY); _connected.value = false; synchronized(imdbCache) { imdbCache.clear() } }

    /** TMDB id for an IMDb id, or null if TMDB doesn't know it. */
    suspend fun findByImdb(type: TitleType, imdbId: String): Int? {
        synchronized(imdbCache) { imdbCache["$type:$imdbId"] }?.let { return it }
        val root = get("find/$imdbId", "external_source" to "imdb_id")
        val list = root.arr(if (type == TitleType.Movie) "movie_results" else "tv_results")
        val first = list.firstOrNull() as? JsonObject
        synchronized(imdbCache) {
            ratingCache["$type:$imdbId"] = first?.ratingOrNull()
            artCache["$type:$imdbId"] = img(first?.str("poster_path"), "w500") to img(first?.str("backdrop_path"), "w1280")
        }
        val id = first?.int("id") ?: return null
        synchronized(imdbCache) { imdbCache["$type:$imdbId"] = id }
        return id
    }

    /** TMDB's poster or backdrop for an IMDb id (movie first, then series), for covers Cinemeta has none of. */
    suspend fun artworkFor(imdbId: String, kind: String): String? {
        if (!isConnected) return null
        for (t in listOf(TitleType.Movie, TitleType.Series)) {
            synchronized(imdbCache) { artCache["$t:$imdbId"] } ?: runCatching { findByImdb(t, imdbId) }
            val art = synchronized(imdbCache) { artCache["$t:$imdbId"] } ?: continue
            (if (kind == "background") art.second else art.first)?.let { return it }
        }
        return null
    }

    /** TMDB's audience score (0–10) for an IMDb id, for cards Cinemeta left without a rating. */
    suspend fun rating(type: TitleType, imdbId: String): Double? {
        synchronized(imdbCache) { if (ratingCache.containsKey("$type:$imdbId")) return ratingCache["$type:$imdbId"] }
        findByImdb(type, imdbId)
        return synchronized(imdbCache) { ratingCache["$type:$imdbId"] }
    }

    /** Ignore scores based on a handful of votes. */
    private fun JsonObject.ratingOrNull(): Double? = dbl("vote_average")?.takeIf { it > 0 && (int("vote_count") ?: 0) >= 10 }

    /** The IMDb id for a TMDB title, or null when TMDB has none. */
    suspend fun imdbId(type: TitleType, tmdbId: Int): String? {
        val k = "${path(type)}/$tmdbId"
        externalIds[k]?.let { return it }
        return get("$k/external_ids").str("imdb_id")?.takeIf { it.startsWith("tt") }?.also { if (externalIds.size < 2_000) externalIds[k] = it }
    }
    /** IMDb ids never change, so lookups are kept for the session (franchise rows ask for several at once). */
    private val externalIds = java.util.concurrent.ConcurrentHashMap<String, String>()

    suspend fun extras(type: TitleType, tmdbId: Int): TmdbExtras {
        val ratings = if (type == TitleType.Movie) "release_dates" else "content_ratings"
        // Trailers in English, Hindi or with no language set (TMDB otherwise lists only the request language's).
        // Keywords ride along in the same request (credit scenes for films, Déjà vu for both).
        // Textless posters ride along too (images limited to pictures without a language), for the phone's tall cover.
        val root = get(
            "${path(type)}/$tmdbId", "append_to_response" to "credits,recommendations,similar,videos,$ratings,keywords,images",
            "include_video_language" to "en,hi,null", "include_image_language" to "xx,null",
        )
        val recs = root.obj("recommendations")?.arr("results").orEmpty().mapNotNull { (it as? JsonObject)?.toTitle(type) }.filter { it.poster != null }
        val credits = root.obj("credits")
        val cast = credits?.arr("cast").orEmpty().mapNotNull { (it as? JsonObject)?.toPerson("character") }.take(20)
        val creators = root.arr("created_by").mapNotNull { (it as? JsonObject)?.toPerson(null)?.copy(role = "Creator") }
        val crew = creators + credits?.arr("crew").orEmpty().mapNotNull { it as? JsonObject }
            .filter { it.str("job") in KEY_JOBS }
            .sortedBy { KEY_JOBS.indexOf(it.str("job")) }
            .mapNotNull { it.toPerson("job") }
        val collection = root.obj("belongs_to_collection")?.int("id")?.let { id -> runCatching { collection(id) }.getOrNull() }
        return TmdbExtras(
            tmdbId = tmdbId,
            cast = cast,
            crew = crew.distinctBy { it.id to it.role }.take(12),
            // Only titles with a poster (as on iPhone): TMDB lists unreleased or empty entries with no artwork or date,
            // which showed as blank cards. "More like this" leaves out what Recommendations already shows.
            recommendations = recs,
            similar = root.obj("similar")?.arr("results").orEmpty().mapNotNull { (it as? JsonObject)?.toTitle(type) }
                .filter { it.poster != null && it.id !in recs.map(Title::id).toSet() },
            collection = collection,
            rating = root.ratingOrNull(),
            certification = contentRating(root),
            videos = videos(root),
            creditScenes = if (type == TitleType.Movie) creditScenesOf(root) else null,
            keywords = root.obj("keywords")?.let { parseKeywords(it) }.orEmpty(),
            originalLanguage = root.str("original_language"),
            releases = if (type == TitleType.Movie) parseReleases(root) else emptyList(),
            textlessPoster = textlessPoster(root),
            seasons = root.arr("seasons").mapNotNull { it as? JsonObject }.map { s ->
                SeasonInfo(
                    number = s.int("season_number") ?: 0, name = s.str("name") ?: "Season", poster = img(s.str("poster_path"), "w342"),
                    overview = s.str("overview"), episodeCount = s.int("episode_count") ?: 0, airDate = s.str("air_date"),
                )
            },
        )
    }

    /** Beyond the Frame: one request for a title's pictures, companies, money, keywords, making-of clips and reviews. */
    suspend fun frame(type: TitleType, tmdbId: Int): TmdbFrame = parseFrame(
        get("${path(type)}/$tmdbId", "append_to_response" to "images,keywords,videos,reviews,credits", "include_image_language" to "en,null", "include_video_language" to "en,null"),
    )

    private val signatures = java.util.concurrent.ConcurrentHashMap<String, DirectorSignature>()

    /**
     * A director's signature. [full] also reads up to eight of their best-known films (credits and keywords in one
     * request each) for collaborators and keywords; without it, one request (their credits) gives films, years, genres
     * and the average score. Kept for the session.
     */
    suspend fun directorSignature(personId: Int, name: String, full: Boolean): DirectorSignature {
        val k = "$personId:$full"
        signatures[k]?.let { return it }
        val credits = get("person/$personId/combined_credits")
        val films = directedFilms(credits)
        val details = if (!full) emptyList() else coroutineScope {
            films.sortedByDescending { it.dbl("popularity") ?: 0.0 }.take(8).mapNotNull { it.int("id") }
                .map { id -> async { runCatching { get("movie/$id", "append_to_response" to "credits,keywords") }.getOrNull() } }.awaitAll().filterNotNull()
        }
        return signature(personId, name, credits, details, java.time.LocalDate.now().toString()).also { signatures[k] = it }
    }

    /**
     * Discover with one extra filter, most popular first (or highest earning for [sort] "revenue.desc"): titles with
     * a TMDB keyword, from a production company, or the year's biggest earners.
     */
    suspend fun discover(type: TitleType, page: Int, filter: Pair<String, String>?, sort: String = "popularity.desc"): List<Title> = get(
        "discover/${path(type)}", "sort_by" to sort, "include_adult" to "false", "page" to page.toString(),
        *(if (filter != null) arrayOf(filter) else emptyArray()),
    ).arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }

    /** Discover with the given filters (ready-made Home rows). Adult titles are never included. */
    suspend fun discoverWith(type: TitleType, params: List<Pair<String, String>>, page: Int = 1): List<Title> = get(
        "discover/${path(type)}", *params.filter { it.first != "include_adult" }.toTypedArray(), "include_adult" to "false", "page" to page.toString(),
    ).arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }

    /** What's trending on TMDB this week (films or series), for the home carousel. Ids are TMDB ids until resolved. */
    suspend fun trending(type: TitleType): List<Title> =
        get("trending/${path(type)}/week").arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }

    /** Just the age rating for an IMDb id, for a player started without one (Watch tab, Continue watching, handoff). */
    suspend fun certificationFor(type: TitleType, imdbId: String): ContentRating? {
        if (!isConnected) return null
        val id = findByImdb(type, imdbId) ?: return null
        val ratings = if (type == TitleType.Movie) "release_dates" else "content_ratings"
        return contentRating(get("${path(type)}/$id", "append_to_response" to ratings))
    }

    /** After-credits scenes for a film started without its title page (Continue watching, moments). */
    suspend fun creditScenesFor(imdbId: String): CreditScenes? {
        if (!isConnected) return null
        val id = findByImdb(TitleType.Movie, imdbId) ?: return null
        return creditScenesOf(get("movie/$id", "append_to_response" to "keywords"))
    }

    private fun creditScenesOf(root: JsonObject): CreditScenes? =
        CreditScenes.fromKeywordIds(root.obj("keywords")?.arr("keywords").orEmpty().mapNotNull { (it as? JsonObject)?.int("id") })

    /**
     * Who's in this: the film's cast, or for an episode its regular cast plus that episode's guests,
     * with character names and photos.
     */
    suspend fun castFor(type: TitleType, imdbId: String, episode: Pair<Int, Int>? = null): List<Person> {
        if (!isConnected) return emptyList()
        val id = findByImdb(type, imdbId) ?: return emptyList()
        val root = if (type == TitleType.Movie || episode == null) get("${path(type)}/$id/credits")
        else get("tv/$id/season/${episode.first}/episode/${episode.second}/credits")
        val people = (root.arr("cast") + root.arr("guest_stars")).mapNotNull { (it as? JsonObject)?.toPerson("character") }
        return people.distinctBy { it.id }.take(40)
    }

    /** Countries, original language and year of a title, for the Passport. */
    suspend fun factsFor(type: TitleType, imdbId: String): TitleFacts? {
        if (!isConnected) return null
        val id = findByImdb(type, imdbId) ?: return null
        val root = get("${path(type)}/$id", *(if (type == TitleType.Movie) arrayOf("append_to_response" to "credits") else emptyArray()))
        return parseFacts(type, id, root)
    }

    /**
     * Films well rated by enough people that few have found (TMDB discover: average 7.3+, 300 to 4000 votes,
     * best rated first). For The Unexpected Pick.
     */
    suspend fun hiddenGems(page: Int): List<Gem> = parseGems(
        get(
            "discover/movie", "sort_by" to "vote_average.desc", "include_adult" to "false", "page" to page.toString(),
            "vote_average.gte" to "7.3", "vote_count.gte" to "300", "vote_count.lte" to "4000", "without_genres" to "99,10770",
        ),
    )

    suspend fun collection(id: Int): TitleCollection {
        val root = get("collection/$id")
        val parts = root.arr("parts").mapNotNull { (it as? JsonObject)?.toTitle(TitleType.Movie) }.sortedBy { it.year ?: "9999" }
        return TitleCollection(id, root.str("name") ?: "Collection", img(root.str("backdrop_path"), "w780"), parts)
    }

    /** Episode details for one season, used to fill in pictures, descriptions and air dates. */
    suspend fun season(tvId: Int, number: Int): List<Episode> =
        get("tv/$tvId/season/$number").arr("episodes").mapNotNull { it as? JsonObject }.map { e ->
            val s = e.int("season_number") ?: number
            val n = e.int("episode_number") ?: 0
            Episode(
                id = "", season = s, number = n, name = e.str("name") ?: "Episode $n", overview = e.str("overview"),
                thumbnail = img(e.str("still_path"), "w300"), released = e.str("air_date"),
            )
        }

    /** Basic details for a title only TMDB knows (no IMDb id): enough for the page, though streams can't be found. */
    suspend fun details(type: TitleType, tmdbId: Int): TitleDetails {
        val root = get("${path(type)}/$tmdbId", "append_to_response" to "videos")
        val title = root.toTitle(type) ?: throw TmdbException("Title not found")
        val runtime = (root.int("runtime") ?: root.arr("episode_run_time").firstOrNull()?.let { (it as? JsonPrimitive)?.intOrNull })?.takeIf { it > 0 }?.let { "$it min" }
        val trailer = root.obj("videos")?.arr("results").orEmpty().mapNotNull { it as? JsonObject }
            .firstOrNull { it.str("site") == "YouTube" && it.str("type") == "Trailer" && it["official"]?.toString() == "true" }?.str("key")
        return TitleDetails(title, runtime, emptyList(), emptyList(), emptyList(), emptyList(), trailer)
    }

    suspend fun person(id: Int): PersonDetails {
        val root = get("person/$id", "append_to_response" to "combined_credits")
        val credits = root.obj("combined_credits")
        val cast = credits?.arr("cast").orEmpty().mapNotNull { it as? JsonObject }.map { it to "Acting" }
        val crew = credits?.arr("crew").orEmpty().mapNotNull { it as? JsonObject }.map { it to (it.str("department") ?: "Crew") }
        // Every real credit. Older films (Hindi classics especially) often have few TMDB votes, so votes don't decide;
        // talk shows, news, reality, award shows and appearances as themselves are what's left out.
        val real = (cast + crew).filter { (o, _) -> PersonFilter.keep(o.str("media_type"), o.ints("genre_ids"), o.str("character")) }
        val credited = real.mapNotNull { (o, dept) ->
            val t = o.toTitle(if (o.str("media_type") == "tv") TitleType.Series else TitleType.Movie) ?: return@mapNotNull null
            PersonCredit(t, o.str("character") ?: o.str("job"), dept, t.year, o.dbl("popularity") ?: 0.0)
        }
        val filmography = PersonFilter.merge(credited)
        val all = filmography.map { it.title }.distinctBy { it.id }
        return PersonDetails(
            id = id, name = root.str("name") ?: "Unknown", photo = img(root.str("profile_path"), "h632"),
            department = root.str("known_for_department"), biography = root.str("biography"),
            birthday = root.str("birthday"), placeOfBirth = root.str("place_of_birth"), credits = all,
            deathday = root.str("deathday"), filmography = filmography,
            knownFor = credited.sortedByDescending { it.popularity }.map { it.title }.distinctBy { it.id }.take(12),
        )
    }

    suspend fun searchPeople(query: String): List<PersonResult> =
        get("search/person", "query" to query, "include_adult" to "false").arr("results").mapNotNull { it as? JsonObject }.mapNotNull { p ->
            val id = p.int("id") ?: return@mapNotNull null
            PersonResult(
                id, p.str("name") ?: return@mapNotNull null, img(p.str("profile_path"), "w185"), p.str("known_for_department"),
                p.arr("known_for").mapNotNull { (it as? JsonObject)?.let { k -> k.str("title") ?: k.str("name") } }.take(2).joinToString(", ").ifEmpty { null },
            )
        }

    /** Popular titles originally in a language (ISO 639-1, e.g. "hi"). `page` starts at 1. */
    suspend fun byLanguage(type: TitleType, language: String, page: Int): List<Title> =
        get(
            "discover/${path(type)}", "with_original_language" to language, "sort_by" to "popularity.desc",
            "vote_count.gte" to "10", "include_adult" to "false", "page" to page.toString(),
        ).arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }

    private val providerCache = HashMap<String, List<WatchProvider>>()

    /** Streaming services TMDB (via JustWatch) knows for a region, most prominent first. */
    suspend fun providers(type: TitleType, region: String): List<WatchProvider> {
        val key = "$type:$region"
        synchronized(providerCache) { providerCache[key] }?.let { return it }
        val list = get("watch/providers/${path(type)}", "watch_region" to region).arr("results").mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.int("provider_id") ?: return@mapNotNull null
            val priority = o.obj("display_priorities")?.int(region) ?: o.int("display_priority") ?: 999
            priority to WatchProvider(id, o.str("provider_name") ?: return@mapNotNull null, img(o.str("logo_path"), "w92"))
        }.sortedBy { it.first }.map { it.second }.distinctBy { it.name }.take(24)
        synchronized(providerCache) { providerCache[key] = list }
        return list
    }

    /** Popular titles available on a streaming service in a region, optionally narrowed by genre. */
    suspend fun byProvider(type: TitleType, providerId: Int, region: String, page: Int, genre: String? = null): List<Title> {
        val genreId = genre?.let { GENRES[type]?.get(it) }
        return get(
            "discover/${path(type)}", "with_watch_providers" to providerId.toString(), "watch_region" to region,
            "with_watch_monetization_types" to "flatrate|free|ads", "sort_by" to "popularity.desc",
            "include_adult" to "false", "page" to page.toString(),
            *(if (genreId != null) arrayOf("with_genres" to genreId.toString()) else emptyArray()),
        ).arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }
    }

    /**
     * "Best of" a year or a decade: the highest-rated titles released in [fromYear]..[toYear], counting only titles
     * enough people rated (so one five-star vote doesn't top the list), optionally in one genre.
     */
    suspend fun bestOf(type: TitleType, fromYear: Int, toYear: Int, page: Int, genre: String? = null): List<Title> {
        val genreId = genre?.let { GENRES[type]?.get(it) }
        val date = if (type == TitleType.Movie) "primary_release_date" else "first_air_date"
        return get(
            "discover/${path(type)}", "sort_by" to "vote_average.desc",
            "vote_count.gte" to if (type == TitleType.Movie) "${BEST_MIN_VOTES}" else "${BEST_MIN_VOTES / 2}",
            "$date.gte" to "$fromYear-01-01", "$date.lte" to "$toYear-12-31",
            "include_adult" to "false", "page" to page.toString(),
            *(if (genreId != null) arrayOf("with_genres" to genreId.toString()) else emptyArray()),
        ).arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }
    }

    /**
     * Mood Cinema 2.0: well-liked titles in any of the mood's genres (rated 6.8+ by enough people),
     * most popular first, so a mood page is a short list of good picks rather than everything in a genre.
     */
    suspend fun byMood(type: TitleType, genres: List<String>, page: Int): List<Title> {
        val ids = genres.mapNotNull { GENRES[type]?.get(it) }.distinct()
        return get(
            "discover/${path(type)}", "with_genres" to ids.joinToString("|"), "sort_by" to "popularity.desc",
            "vote_average.gte" to "6.8", "vote_count.gte" to if (type == TitleType.Movie) "300" else "150",
            "include_adult" to "false", "page" to page.toString(),
        ).arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }
    }

    /** Recommendations for an IMDb-keyed title, for "Because you watched" rows. */
    suspend fun recommendationsFor(type: TitleType, imdbId: String): List<Title> {
        val id = findByImdb(type, imdbId) ?: return emptyList()
        return get("${path(type)}/$id/recommendations").arr("results").mapNotNull { (it as? JsonObject)?.toTitle(type) }.filter { it.poster != null }
    }

    // ---------- Batch E: Connections and Déjà vu ----------

    /** A title's keywords (Déjà vu): movie "keywords", series "results". One request. */
    suspend fun keywords(type: TitleType, tmdbId: Int): List<Keyword> = parseKeywords(get("${path(type)}/$tmdbId/keywords"))

    /** Full cast and the key crew of a title (for "How are these two connected?"). One request. */
    suspend fun credits(type: TitleType, tmdbId: Int): Pair<List<Person>, List<Person>> {
        val root = get("${path(type)}/$tmdbId/credits")
        val cast = root.arr("cast").mapNotNull { (it as? JsonObject)?.toPerson("character") }.distinctBy { it.id }.take(60)
        val crew = root.arr("crew").mapNotNull { it as? JsonObject }.filter { it.str("job") in KEY_JOBS }
            .sortedBy { KEY_JOBS.indexOf(it.str("job")) }.mapNotNull { it.toPerson("job") }
        return cast to crew
    }

    /** Films and series by name (TMDB multi search), for picking a second title. One request per search. */
    suspend fun searchTitles(query: String): List<Title> =
        get("search/multi", "query" to query, "include_adult" to "false").arr("results").mapNotNull { it as? JsonObject }
            .filter { it.str("media_type") == "movie" || it.str("media_type") == "tv" }
            .mapNotNull { it.toTitle(TitleType.Movie) }.take(20)

    private val creditCache = java.util.concurrent.ConcurrentHashMap<Int, List<CreditEntry>>()

    /**
     * A person's real credits (TMDB combined_credits; talk shows, "Self" appearances and award shows left out).
     * Kept for the session and on disk for [CREDITS_STORE_MS], so a person is asked for at most once a week.
     */
    suspend fun combinedCredits(personId: Int): List<CreditEntry> {
        creditCache[personId]?.let { return it }
        val file = dir?.let { java.io.File(it, "credits_$personId.json") }
        if (file != null) withContext(Dispatchers.IO) {
            if (file.exists() && clock() - file.lastModified() < CREDITS_STORE_MS) runCatching { parseCombinedCredits(json.parseToJsonElement(file.readText()).jsonObject) }.getOrNull() else null
        }?.let { creditCache[personId] = it; return it }
        val root = get("person/$personId/combined_credits")
        val list = parseCombinedCredits(root)
        if (creditCache.size < 500) creditCache[personId] = list
        if (file != null) withContext(Dispatchers.IO) {
            // TMDB's answer only (it holds no key): titles, roles, popularity.
            runCatching { file.parentFile?.mkdirs(); file.writeText(root.toString()); file.setLastModified(clock()) }
        }
        return list
    }

    // ---------- plumbing ----------

    private suspend fun get(endpoint: String, vararg query: Pair<String, String>, key: String? = null): JsonObject {
        val k = key ?: withContext(Dispatchers.IO) { secrets.get(K_KEY) } ?: run {
            // A stored key that can't be read any more (e.g. restored on another device) means not connected.
            _connected.value = false
            throw TmdbException("Add your TMDB key in Settings → Metadata")
        }
        val url: HttpUrl = "$base/$endpoint".toHttpUrl().newBuilder().apply {
            query.forEach { (n, v) -> addQueryParameter(n, v) }
            if (!k.isBearer()) addQueryParameter("api_key", k)
        }.build()
        val request = Request.Builder().url(url).apply { if (k.isBearer()) header("Authorization", "Bearer $k") }.header("Accept", "application/json").build()
        return withContext(Dispatchers.IO) {
            val (code, body) = try {
                http.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
            } catch (e: IOException) {
                // Don't pass e.message through: some network errors include the request URL, which can hold the key.
                throw TmdbException("Couldn't reach TMDB. Check your connection.")
            }
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            when {
                code == 401 -> throw TmdbException("TMDB didn't accept this key. Check it in Settings → Metadata.")
                code == 404 -> throw TmdbException("Not found on TMDB")
                code == 429 -> throw TmdbException("TMDB is limiting requests. Try again in a moment.")
                code !in 200..299 || root == null -> throw TmdbException(root?.str("status_message") ?: "TMDB error ($code)")
                else -> root
            }
        }
    }

    private fun String.isBearer() = startsWith("eyJ")
    private fun path(type: TitleType) = if (type == TitleType.Movie) "movie" else "tv"

    private fun JsonObject.toTitle(type: TitleType): Title? {
        val id = int("id") ?: return null
        val name = str("title") ?: str("name") ?: return null
        val actualType = when (str("media_type")) { "tv" -> TitleType.Series; "movie" -> TitleType.Movie; else -> type }
        val imdb = str("imdb_id")?.takeIf { it.startsWith("tt") }
        return Title(
            id = imdb ?: tmdbTitleId(actualType, id),
            type = actualType,
            name = name,
            poster = img(str("poster_path"), "w342"),
            background = img(str("backdrop_path"), "w1280"),
            year = (str("release_date") ?: str("first_air_date"))?.take(4),
            rating = dbl("vote_average")?.takeIf { it > 0 && (int("vote_count") ?: 1) > 0 },
            genres = arr("genres").mapNotNull { (it as? JsonObject)?.str("name") },
            overview = str("overview"),
        )
    }

    private fun JsonObject.toPerson(roleKey: String?): Person? {
        val id = int("id") ?: return null
        return Person(id, str("name") ?: return null, roleKey?.let { str(it) }, img(str("profile_path"), "w185"))
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.dbl(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull
    private fun JsonObject.obj(k: String) = this[k] as? JsonObject
    private fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray).orEmpty()
    private fun JsonObject.ints(k: String): List<Int> = arr(k).mapNotNull { (it as? JsonPrimitive)?.intOrNull }

    companion object {
        /** Cinemeta's genre names mapped to TMDB genre ids (series use TMDB's combined TV genres). */
        /** Votes a film needs to count for "Best of" lists (series need half). */
        const val BEST_MIN_VOTES = 200

        val GENRES: Map<TitleType, Map<String, Int>> = mapOf(
            TitleType.Movie to mapOf(
                "Action" to 28, "Adventure" to 12, "Animation" to 16, "Comedy" to 35, "Crime" to 80, "Documentary" to 99,
                "Drama" to 18, "Family" to 10751, "Fantasy" to 14, "History" to 36, "Horror" to 27, "Mystery" to 9648,
                "Romance" to 10749, "Sci-Fi" to 878, "Thriller" to 53, "War" to 10752, "Western" to 37,
            ),
            TitleType.Series to mapOf(
                "Action" to 10759, "Adventure" to 10759, "Animation" to 16, "Comedy" to 35, "Crime" to 80, "Documentary" to 99,
                "Drama" to 18, "Family" to 10751, "Fantasy" to 10765, "Sci-Fi" to 10765, "Mystery" to 9648, "War" to 10768,
                "Western" to 37,
            ),
        )
        private const val K_KEY = "tmdb_key"
        const val CREDITS_STORE_MS = 7 * 24 * 3_600_000L

        /** release_dates → one entry per country and release (dates as yyyy-MM-dd). */
        /** A title's details (films with credits) → the facts the Passport and the Journal keep (pure, tested). */
        fun parseFacts(type: TitleType, id: Int, root: JsonObject): TitleFacts {
            val countries = if (type == TitleType.Movie)
                (root["production_countries"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.sv("iso_3166_1") }
            else (root["origin_country"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            val date = root.sv(if (type == TitleType.Movie) "release_date" else "first_air_date")?.takeIf { it.length >= 10 }?.take(10)
            val directors = ((root["credits"] as? JsonObject)?.get("crew") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                .filter { it.sv("job") == "Director" }.mapNotNull { o -> (o["id"] as? JsonPrimitive)?.intOrNull?.let { i -> o.sv("name")?.let { i to it } } }.distinctBy { it.first }
            return TitleFacts(
                countries.distinct(), root.sv("original_language"), date?.take(4)?.toIntOrNull(), date, directors, id,
                (root["vote_average"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 }, (root["vote_count"] as? JsonPrimitive)?.intOrNull,
                img(root.sv("backdrop_path"), "w1280"), root.sv("title") ?: root.sv("name"),
            )
        }

        /** discover results → films with their vote counts (pure, tested). */
        fun parseGems(root: JsonObject): List<Gem> = (root["results"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { o ->
            val id = (o["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            val name = o.sv("title") ?: return@mapNotNull null
            Gem(
                Title(tmdbTitleId(TitleType.Movie, id), TitleType.Movie, name, img(o.sv("poster_path"), "w342"), img(o.sv("backdrop_path"), "w1280"),
                    year = o.sv("release_date")?.take(4), rating = (o["vote_average"] as? JsonPrimitive)?.doubleOrNull, overview = o.sv("overview")),
                (o["vote_count"] as? JsonPrimitive)?.intOrNull ?: 0, (o["popularity"] as? JsonPrimitive)?.doubleOrNull ?: 0.0,
            )
        }

        fun parseReleases(root: JsonObject): List<TmdbRelease> =
            ((root["release_dates"] as? JsonObject)?.get("results") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.flatMap { c ->
                val country = (c["iso_3166_1"] as? JsonPrimitive)?.contentOrNull ?: return@flatMap emptyList()
                (c["release_dates"] as? JsonArray).orEmpty().mapNotNull { r ->
                    val o = r as? JsonObject ?: return@mapNotNull null
                    val date = (o["release_date"] as? JsonPrimitive)?.contentOrNull?.take(10)?.takeIf { it.length == 10 } ?: return@mapNotNull null
                    TmdbRelease(country, (o["type"] as? JsonPrimitive)?.intOrNull ?: 0, date, (o["note"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() })
                }
            }

        private fun JsonObject.sv(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

        /** Films they directed that are already out (a person's combined_credits). */
        fun directedFilms(credits: JsonObject, today: String = java.time.LocalDate.now().toString()): List<JsonObject> =
            (credits["crew"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                .filter { it.sv("job") == "Director" && it.sv("media_type") == "movie" && (it.sv("release_date") ?: "9999") <= today }
                .distinctBy { it.sv("id") }

        /** The signature from a person's combined_credits and, optionally, some of their films' details (pure, tested). */
        fun signature(personId: Int, name: String, credits: JsonObject, details: List<JsonObject>, today: String): DirectorSignature {
            val films = directedFilms(credits, today)
            val genreNames = GENRES[TitleType.Movie].orEmpty().entries.associate { (n, id) -> id to n }
            val genres = films.flatMap { f -> (f["genre_ids"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.intOrNull?.let(genreNames::get) } }
                .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }
            val years = films.mapNotNull { it.sv("release_date")?.take(4)?.toIntOrNull() }
            val rated = films.filter { ((it["vote_count"] as? JsonPrimitive)?.intOrNull ?: 0) >= 50 }.mapNotNull { (it["vote_average"] as? JsonPrimitive)?.doubleOrNull }
            val keywords = details.flatMap { d -> (d["keywords"] as? JsonObject)?.let { parseKeywords(it) }.orEmpty().map { it.name }.distinct() }
                .groupingBy { it }.eachCount().filter { it.value >= 2 }.entries.sortedByDescending { it.value }.take(8).map { it.key to it.value }
            // Who keeps coming back: top-billed actors and the composer, cinematographer, editor and writers.
            data class Credit(val id: Int, val name: String, val role: String, val photo: String?)
            val perFilm = details.map { d ->
                val c = d["credits"] as? JsonObject
                val cast = (c?.get("cast") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.take(10).mapNotNull { o ->
                    Credit((o["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null, o.sv("name") ?: return@mapNotNull null, "Actor", img(o.sv("profile_path"), "w185"))
                }
                val crew = (c?.get("crew") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { o ->
                    val role = when (o.sv("job")) {
                        "Original Music Composer", "Music" -> "Music"; "Director of Photography" -> "Cinematography"; "Editor" -> "Editing"
                        "Screenplay", "Writer" -> "Writing"; else -> return@mapNotNull null
                    }
                    Credit((o["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null, o.sv("name") ?: return@mapNotNull null, role, img(o.sv("profile_path"), "w185"))
                }
                (cast + crew).filter { it.id != personId }.distinctBy { it.id to it.role }
            }
            val collaborators = perFilm.flatten().groupBy { it.id to it.role }.mapNotNull { (_, list) ->
                val films = list.size.takeIf { it >= 2 } ?: return@mapNotNull null
                Collaborator(list[0].id, list[0].name, list[0].role, list.firstNotNullOfOrNull { it.photo }, films)
            }.sortedWith(compareByDescending<Collaborator> { it.films }.thenBy { it.role != "Actor" }).distinctBy { it.id }.take(10)
            val titles = films.sortedBy { it.sv("release_date") }.mapNotNull { f ->
                val id = (f["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
                Title(tmdbTitleId(TitleType.Movie, id), TitleType.Movie, f.sv("title") ?: return@mapNotNull null, img(f.sv("poster_path"), "w342"),
                    img(f.sv("backdrop_path"), "w1280"), year = f.sv("release_date")?.take(4), rating = (f["vote_average"] as? JsonPrimitive)?.doubleOrNull)
            }
            return DirectorSignature(
                personId, name, titles, years.minOrNull(), years.maxOrNull(), genres.take(5), keywords, collaborators,
                rated.takeIf { it.isNotEmpty() }?.average(), films.sortedByDescending { it.dbl0("popularity") }.mapNotNull { img(it.sv("backdrop_path"), "w1280") }.take(6),
            )
        }
        private fun JsonObject.dbl0(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull ?: 0.0

        /** TMDB's answer for [frame] → its parts (pure, tested). */
        fun parseFrame(root: JsonObject): TmdbFrame {
            fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
            fun JsonObject.o(k: String) = this[k] as? JsonObject
            fun JsonObject.a(k: String) = (this[k] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            fun JsonObject.d(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull
            val images = root.o("images")
            // Pictures without text first (language null), then the best rated; a handful is plenty for a page.
            val backdrops = images?.a("backdrops").orEmpty().sortedWith(compareBy<JsonObject>({ it.s("iso_639_1") != null }, { -(it.d("vote_average") ?: 0.0) }))
                .mapNotNull { img(it.s("file_path"), "w1280") }.distinct().take(8)
            val posters = images?.a("posters").orEmpty().sortedByDescending { it.d("vote_average") ?: 0.0 }.mapNotNull { img(it.s("file_path"), "w500") }.distinct().take(4)
            val companies = root.a("production_companies").mapNotNull { c ->
                val id = (c["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
                TmdbCompany(id, c.s("name") ?: return@mapNotNull null, img(c.s("logo_path"), "w300"))
            }
            val making = root.o("videos")?.a("results").orEmpty().filter { it.s("site") == "YouTube" && it.s("type") in listOf("Featurette", "Behind the Scenes") }
                .mapNotNull { v -> TmdbMakingOf(v.s("key") ?: return@mapNotNull null, v.s("name") ?: "Featurette", v.s("type")!!) }.take(6)
            val reviews = root.o("reviews")?.a("results").orEmpty().mapNotNull { r ->
                val text = r.s("content")?.replace(Regex("\\s+"), " ")?.takeIf { it.length >= 80 } ?: return@mapNotNull null
                TmdbReview(r.s("author") ?: return@mapNotNull null, text, r.s("url"), r.o("author_details")?.d("rating"))
            }
            fun money(k: String) = (root[k] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }
            val composers = root.o("credits")?.a("crew").orEmpty().filter { it.s("job") in COMPOSER_JOBS }
                .sortedBy { COMPOSER_JOBS.indexOf(it.s("job")) }
                .mapNotNull { c -> Person((c["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null, c.s("name") ?: return@mapNotNull null, "Music", img(c.s("profile_path"), "w185")) }
                .distinctBy { it.id }
            return TmdbFrame(
                backdrops = backdrops, posters = posters, companies = companies, budget = money("budget"), revenue = money("revenue"),
                keywords = root.o("keywords")?.let { parseKeywords(it) }.orEmpty(), makingOf = making, reviews = reviews,
                year = (root.s("release_date") ?: root.s("first_air_date"))?.take(4)?.toIntOrNull(),
                composers = composers,
            )
        }

        /** Keywords from a keywords answer: films use "keywords", series "results". */
        fun parseKeywords(root: JsonObject): List<Keyword> {
            val list = ((root["keywords"] ?: root["results"]) as? JsonArray).orEmpty()
            return list.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val id = (o["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
                val name = (o["name"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                Keyword(id, name)
            }.distinctBy { it.id }
        }

        /**
         * A person's credits from a combined_credits answer: only real work (see [PersonFilter]), one entry per title
         * with the roles joined.
         */
        fun parseCombinedCredits(root: JsonObject): List<CreditEntry> {
            fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
            val all = listOf("cast" to "character", "crew" to "job").flatMap { (k, role) ->
                (root[k] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map { it to role }
            }
            val entries = all.mapNotNull { (o, roleKey) ->
                val media = o.s("media_type") ?: return@mapNotNull null
                val genres = (o["genre_ids"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.intOrNull }
                if (!PersonFilter.keep(media, genres, o.s("character"))) return@mapNotNull null
                val id = (o["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
                val name = o.s("title") ?: o.s("name") ?: return@mapNotNull null
                if (PersonFilter.isAwardShow(name)) return@mapNotNull null
                CreditEntry(
                    media, id, name, img(o.s("poster_path"), "w342"), (o.s("release_date") ?: o.s("first_air_date"))?.take(4),
                    (o["popularity"] as? JsonPrimitive)?.doubleOrNull ?: 0.0, (o["vote_count"] as? JsonPrimitive)?.intOrNull ?: 0, o.s(roleKey),
                )
            }
            return entries.groupBy { it.key }.map { (_, same) ->
                same.first().copy(role = same.mapNotNull { it.role }.distinct().joinToString(" · ").ifEmpty { null })
            }
        }
        /** TMDB's names for the composer's job, preferred first. */
        val COMPOSER_JOBS = listOf("Original Music Composer", "Composer", "Music", "Music Director")
        private val KEY_JOBS = listOf("Director", "Screenplay", "Writer", "Novel", "Original Music Composer", "Director of Photography")

        /** Countries whose rating is shown, in order of preference. */
        val RATING_COUNTRIES = listOf("IN", "US", "GB")

        /**
         * The age rating from a movie's `release_dates` or a series' `content_ratings` (appended to the details call).
         * For films, theatrical and digital releases are preferred over premieres, which often have no rating.
         */
        fun contentRating(root: JsonObject): ContentRating? {
            fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            fun JsonObject.reasons() = (this["descriptors"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { d -> d.isNotEmpty() } }
            val candidates = mutableListOf<ContentRating>()
            (root["release_dates"] as? JsonObject)?.let { rd ->
                (rd["results"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.forEach { c ->
                    val country = c.s("iso_3166_1") ?: return@forEach
                    val dates = (c["release_dates"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.filter { it.s("certification") != null }
                    // 3 theatrical, 4 digital, 5 physical, 6 TV, 2 limited, 1 premiere.
                    val best = dates.minByOrNull { listOf(3, 4, 5, 6, 2, 1).indexOf((it["type"] as? JsonPrimitive)?.intOrNull ?: 1).let { i -> if (i < 0) 9 else i } } ?: return@forEach
                    candidates += ContentRating(best.s("certification")!!, country, best.reasons())
                }
            }
            (root["content_ratings"] as? JsonObject)?.let { cr ->
                (cr["results"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.forEach { c ->
                    val code = c.s("rating") ?: return@forEach
                    candidates += ContentRating(code, c.s("iso_3166_1") ?: return@forEach, c.reasons())
                }
            }
            val chosen = RATING_COUNTRIES.firstNotNullOfOrNull { country -> candidates.firstOrNull { it.country == country } } ?: return null
            // Many boards (US TV ratings especially) list no reasons on TMDB: borrow the content warnings another country gives.
            if (chosen.reasons.isNotEmpty()) return chosen
            val borrowed = (RATING_COUNTRIES.mapNotNull { c -> candidates.firstOrNull { it.country == c } } + candidates).firstOrNull { it.reasons.isNotEmpty() }
            return borrowed?.let { chosen.copy(reasons = it.reasons, reasonsCountry = it.country) } ?: chosen
        }

        fun img(path: String?, size: String): String? = path?.let { "https://image.tmdb.org/t/p/$size$it" }

        /**
         * The best-rated poster with no words on it (TMDB's language null or "xx"), from `images` appended to the details
         * request, so it costs no extra request. Null when there is none.
         */
        fun textlessPoster(root: JsonObject): String? {
            val posters = ((root["images"] as? JsonObject)?.get("posters") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
            return posters.filter { it.s("iso_639_1").let { l -> l == null || l == "xx" } && it.s("file_path") != null }
                .sortedWith(compareByDescending<JsonObject> { (it["vote_average"] as? JsonPrimitive)?.doubleOrNull ?: 0.0 }
                    .thenByDescending { (it["vote_count"] as? JsonPrimitive)?.intOrNull ?: 0 })
                .firstOrNull()?.let { img(it.s("file_path"), "w780") }
        }

        fun tmdbTitleId(type: TitleType, id: Int) = "tmdb:${type.key}:$id"

        /** (type, TMDB id) from a "tmdb:movie:603" id, or null for other ids. */
        /**
         * The studio's own trailers and teasers on YouTube from a "videos" answer (TMDB's "official"; fan uploads and
         * re-cuts are left out, owner): trailers first, then newest; at most 20. None official: none shown.
         */
        fun videos(root: JsonObject): List<TmdbVideo> {
            fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
            val list = ((root["videos"] as? JsonObject)?.get("results") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            return list.mapNotNull { v ->
                val key = v.s("key") ?: return@mapNotNull null
                val type = v.s("type")?.takeIf { it == "Trailer" || it == "Teaser" } ?: return@mapNotNull null
                if (v.s("site") != "YouTube" || v.s("official") != "true") return@mapNotNull null
                TmdbVideo(key, v.s("name") ?: type, type, true, v.s("published_at"))
            }
                .distinctBy { it.key }
                .sortedWith(compareBy<TmdbVideo> { if (it.type == "Trailer") 0 else 1 }.thenByDescending { it.published.orEmpty() })
                .take(20)
        }

        fun parseTitleId(id: String): Pair<TitleType, Int>? {
            val p = id.split(':')
            if (p.size != 3 || p[0] != "tmdb") return null
            return p[2].toIntOrNull()?.let { TitleType.from(p[1]) to it }
        }

        val LANGUAGES = listOf(
            "hi" to "Hindi", "ta" to "Tamil", "te" to "Telugu", "ml" to "Malayalam", "bn" to "Bengali", "mr" to "Marathi",
            "ko" to "Korean", "ja" to "Japanese", "zh" to "Chinese", "es" to "Spanish", "fr" to "French", "de" to "German",
            "it" to "Italian", "tr" to "Turkish", "en" to "English",
        )
    }
}
