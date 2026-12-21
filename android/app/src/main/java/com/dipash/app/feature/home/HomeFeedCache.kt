package com.dipash.app.feature.home

import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/**
 * The last Home that loaded, kept in the app's own folder so the next launch shows it at once while fresh rows load.
 * Catalogue data only (ids, names, artwork addresses, year, rating, genres, a short overview), nothing sent anywhere.
 * A copy that can't be read, or is older than [MAX_AGE_MS], is thrown away.
 *
 * Blocking file access: call off the main thread.
 */
class HomeFeedCache(private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val json = Json { ignoreUnknownKeys = true }

    /** The saved Home with when it was saved (epoch day), or null when there is none worth showing. */
    fun read(): Saved? {
        if (!file.isFile) return null
        val saved = runCatching { decode(file.readText()) }.getOrNull()
        val age = saved?.let { clock() - it.savedAt }
        if (saved == null || age == null || age < 0 || age > MAX_AGE_MS || !saved.feeds.hasRows) {
            runCatching { file.delete() }
            return null
        }
        return saved
    }

    fun write(feeds: HomeFeeds, day: Long) {
        if (!feeds.hasRows) return
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(encode(feeds, clock(), day))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }

    data class Saved(val feeds: HomeFeeds, val savedAt: Long, val day: Long)

    private fun encode(f: HomeFeeds, savedAt: Long, day: Long): String = buildJsonObject {
        put("v", VERSION)
        put("savedAt", savedAt)
        put("day", day)
        put("featured", f.featured.toJson())
        put("pick", f.tonightsPick?.toJson() ?: JsonNull)
        put("movies", f.trendingMovies.toJson())
        put("series", f.trendingSeries.toJson())
        put("new", f.newReleases.toJson())
        put("top", f.topRated.toJson())
    }.toString()

    private fun decode(text: String): Saved? {
        val o = json.parseToJsonElement(text).jsonObject
        if ((o["v"] as? JsonPrimitive)?.longOrNull != VERSION.toLong()) return null
        val savedAt = (o["savedAt"] as? JsonPrimitive)?.longOrNull ?: return null
        val day = (o["day"] as? JsonPrimitive)?.longOrNull ?: return null
        fun list(k: String) = (o[k] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.toTitle() }
        val feeds = HomeFeeds(
            loading = false,
            featured = list("featured"),
            tonightsPick = (o["pick"] as? JsonObject)?.toTitle(),
            trendingMovies = list("movies"),
            trendingSeries = list("series"),
            newReleases = list("new"),
            topRated = list("top"),
        )
        return Saved(feeds, savedAt, day)
    }

    private fun List<Title>.toJson(): JsonArray = buildJsonArray { take(MAX_PER_ROW).forEach { add(it.toJson()) } }

    private fun Title.toJson(): JsonObject = buildJsonObject {
        put("id", id); put("type", type.key); put("name", name)
        poster?.let { put("poster", it) }; background?.let { put("background", it) }; logo?.let { put("logo", it) }
        year?.let { put("year", it) }; rating?.let { put("rating", it) }
        if (genres.isNotEmpty()) put("genres", buildJsonArray { genres.take(4).forEach { add(JsonPrimitive(it)) } })
        overview?.let { put("overview", it.take(MAX_OVERVIEW)) }
    }

    private fun JsonObject.toTitle(): Title? {
        fun s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
        val id = s("id") ?: return null
        val name = s("name") ?: return null
        return Title(
            id = id, type = TitleType.from(s("type") ?: return null), name = name,
            poster = s("poster"), background = s("background"), logo = s("logo"), year = s("year"),
            rating = (this["rating"] as? JsonPrimitive)?.doubleOrNull,
            genres = (this["genres"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
            overview = s("overview"),
        )
    }

    companion object {
        const val VERSION = 1
        const val MAX_AGE_MS = 14L * 24 * 60 * 60 * 1000
        const val MAX_PER_ROW = 50
        const val MAX_OVERVIEW = 320
    }
}

/** Whether there is anything to show beyond the hero. */
val HomeFeeds.hasRows: Boolean
    get() = featured.isNotEmpty() || trendingMovies.isNotEmpty() || trendingSeries.isNotEmpty() || newReleases.isNotEmpty() || topRated.isNotEmpty()

