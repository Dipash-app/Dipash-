package app.dipash.pipstudio.edit

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** A media library the hunter can search. */
interface MediaSource {
    val name: String
    /** Needs a key the owner hasn't added yet. */
    fun ready(): Boolean
    suspend fun search(query: String, kind: AssetKind, count: Int): List<Candidate>
}

internal val http: OkHttpClient = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
private val json = Json { ignoreUnknownKeys = true }
private const val AGENT = "PipStudio/0.3 (Android; faceless video maker)"

private operator fun JsonElement?.get(k: String): JsonElement? = (this as? JsonObject)?.get(k)
private val JsonElement?.str get() = (this as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull ?: ""
private val JsonElement?.int get() = (this as? kotlinx.serialization.json.JsonPrimitive)?.intOrNull ?: 0
private val JsonElement?.dbl get() = (this as? kotlinx.serialization.json.JsonPrimitive)?.doubleOrNull ?: 0.0
private val JsonElement?.arr get() = (this as? JsonArray) ?: JsonArray(emptyList())

private suspend fun getJson(url: String, headers: Map<String, String> = emptyMap()): JsonElement = withContext(Dispatchers.IO) {
    val rb = Request.Builder().url(url).header("User-Agent", AGENT)
    headers.forEach { (k, v) -> rb.header(k, v) }
    http.newCall(rb.build()).execute().use { r ->
        when {
            r.code == 401 || r.code == 403 -> error("the key was refused (check it in Settings)")
            r.code == 429 -> error("too many searches this hour; try again later")
            !r.isSuccessful -> error("error ${r.code}")
        }
        json.parseToJsonElement(r.body!!.string())
    }
}

class Pexels(private val key: () -> String?) : MediaSource {
    override val name = "Pexels"
    override fun ready() = key() != null
    override suspend fun search(query: String, kind: AssetKind, count: Int): List<Candidate> {
        val k = key() ?: return emptyList()
        return if (kind == AssetKind.video) {
            val url = "https://api.pexels.com/videos/search".toHttpUrl().newBuilder()
                .addQueryParameter("query", query).addQueryParameter("per_page", "$count").addQueryParameter("orientation", "landscape").build()
            parseVideos(getJson(url.toString(), mapOf("Authorization" to k)), query)
        } else {
            val url = "https://api.pexels.com/v1/search".toHttpUrl().newBuilder()
                .addQueryParameter("query", query).addQueryParameter("per_page", "$count").addQueryParameter("orientation", "landscape").build()
            parsePhotos(getJson(url.toString(), mapOf("Authorization" to k)), query)
        }
    }

    fun parseVideos(root: JsonElement, query: String) = root["videos"].arr.mapNotNull { v ->
                val files = v["video_files"].arr.filter { it["file_type"].str == "video/mp4" && it["width"].int in 960..1920 }
                val f = files.minByOrNull { kotlin.math.abs(it["width"].int - 1280) } ?: v["video_files"].arr.firstOrNull() ?: return@mapNotNull null
                Candidate(name, v["id"].str, AssetKind.video, v["image"].str, f["link"].str, f["width"].int, f["height"].int,
                    v["duration"].dbl, tags = v["url"].str.substringAfter("/video/").replace('-', ' '),
                    pageUrl = v["url"].str, creator = v["user"]["name"].str, creatorUrl = v["user"]["url"].str, licence = Licence.pexels, query = query)
            }

    fun parsePhotos(root: JsonElement, query: String) = root["photos"].arr.map { p ->
                Candidate(name, p["id"].str, AssetKind.image, p["src"]["medium"].str, p["src"]["large2x"].str.ifEmpty { p["src"]["original"].str },
                    p["width"].int, p["height"].int, tags = p["alt"].str, title = p["alt"].str, pageUrl = p["url"].str,
                    creator = p["photographer"].str, creatorUrl = p["photographer_url"].str, licence = Licence.pexels, query = query)
            }
}

class Pixabay(private val key: () -> String?) : MediaSource {
    override val name = "Pixabay"
    override fun ready() = key() != null
    override suspend fun search(query: String, kind: AssetKind, count: Int): List<Candidate> {
        val k = key() ?: return emptyList()
        val base = if (kind == AssetKind.video) "https://pixabay.com/api/videos/" else "https://pixabay.com/api/"
        val b = base.toHttpUrl().newBuilder().addQueryParameter("key", k).addQueryParameter("q", query.take(100))
            .addQueryParameter("per_page", "${count.coerceIn(3, 200)}").addQueryParameter("safesearch", "true")
        if (kind != AssetKind.video) b.addQueryParameter("image_type", "photo").addQueryParameter("orientation", "horizontal")
        return parse(getJson(b.build().toString()), kind, query)
    }

    fun parse(root: JsonElement, kind: AssetKind, query: String) = root["hits"].arr.mapNotNull { h ->
            if (kind == AssetKind.video) {
                val vids = h["videos"]
                val f = listOf("medium", "large", "small").map { vids[it] }.firstOrNull { it["url"].str.isNotEmpty() && it["width"].int <= 1920 }
                    ?: return@mapNotNull null
                Candidate(name, h["id"].str, AssetKind.video, f["thumbnail"].str.ifEmpty { vids["tiny"]["thumbnail"].str }, f["url"].str,
                    f["width"].int, f["height"].int, h["duration"].dbl, tags = h["tags"].str, pageUrl = h["pageURL"].str,
                    creator = h["user"].str, licence = Licence.pixabay, query = query)
            } else Candidate(name, h["id"].str, AssetKind.image, h["webformatURL"].str, h["largeImageURL"].str, h["imageWidth"].int,
                h["imageHeight"].int, tags = h["tags"].str, pageUrl = h["pageURL"].str, creator = h["user"].str, licence = Licence.pixabay, query = query)
        }
}

class Unsplash(private val key: () -> String?) : MediaSource {
    override val name = "Unsplash"
    override fun ready() = key() != null
    /** Set when Unsplash says the hourly limit is used up (free "demo" apps get 50 searches an hour). */
    @Volatile var limitedUntil = 0L
    val limited get() = System.currentTimeMillis() < limitedUntil
    override suspend fun search(query: String, kind: AssetKind, count: Int): List<Candidate> {
        if (kind == AssetKind.video) return emptyList()
        val k = key() ?: return emptyList()
        if (limited) return emptyList()
        return try { searchNow(k, query, count) } catch (e: IllegalStateException) {
            if ("too many" in (e.message ?: "")) { limitedUntil = System.currentTimeMillis() + 60 * 60_000L; emptyList() } else throw e
        }
    }

    private suspend fun searchNow(k: String, query: String, count: Int): List<Candidate> {
        val url = "https://api.unsplash.com/search/photos".toHttpUrl().newBuilder().addQueryParameter("query", query)
            .addQueryParameter("per_page", "$count").addQueryParameter("orientation", "landscape").build()
        return getJson(url.toString(), mapOf("Authorization" to "Client-ID $k", "Accept-Version" to "v1"))["results"].arr.map { p ->
            val desc = p["alt_description"].str.ifEmpty { p["description"].str }
            Candidate(name, p["id"].str, AssetKind.image, p["urls"]["small"].str, p["urls"]["raw"].str + "&w=1920&q=82&fm=jpg",
                p["width"].int, p["height"].int, tags = desc + " " + p["tags"].arr.joinToString(" ") { it["title"].str }, title = desc,
                pageUrl = p["links"]["html"].str + "?utm_source=pip_studio&utm_medium=referral", creator = p["user"]["name"].str,
                creatorUrl = p["user"]["links"]["html"].str + "?utm_source=pip_studio&utm_medium=referral", licence = Licence.unsplash,
                trackUrl = p["links"]["download_location"].str, query = query)
        }
    }

    /** Unsplash's rule: tell them when a photo is used. */
    suspend fun track(c: Candidate) {
        val k = key() ?: return
        if (c.trackUrl.isNotBlank()) runCatching { getJson(c.trackUrl, mapOf("Authorization" to "Client-ID $k")) }
    }
}

/** Wikimedia Commons: historical photos, maps and documents, each with its own licence (checked per file). */
class Wikimedia : MediaSource {
    override val name = "Wikimedia Commons"
    override fun ready() = true
    override suspend fun search(query: String, kind: AssetKind, count: Int): List<Candidate> {
        if (kind == AssetKind.video) return emptyList()
        val url = "https://commons.wikimedia.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query").addQueryParameter("format", "json").addQueryParameter("generator", "search")
            .addQueryParameter("gsrnamespace", "6").addQueryParameter("gsrsearch", "$query filetype:bitmap")
            .addQueryParameter("gsrlimit", "$count").addQueryParameter("prop", "imageinfo")
            .addQueryParameter("iiprop", "url|size|extmetadata|mime").addQueryParameter("iiurlwidth", "1920").build()
        return parse(getJson(url.toString()), query)
    }

    fun parse(root: JsonElement, query: String): List<Candidate> {
        val pages = root["query"]["pages"] as? JsonObject ?: return emptyList()
        return pages.values.mapNotNull { pg ->
            val ii = pg["imageinfo"].arr.firstOrNull() ?: return@mapNotNull null
            if (!ii["mime"].str.startsWith("image/")) return@mapNotNull null
            val meta = ii["extmetadata"]
            val lic = meta["LicenseShortName"]["value"].str
            val artist = meta["Artist"]["value"].str.replace(Regex("<[^>]+>"), "").trim()
            val desc = meta["ImageDescription"]["value"].str.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
            val thumb = ii["thumburl"].str.ifEmpty { ii["url"].str }
            Candidate(name, pg["pageid"].str, AssetKind.image, thumb.replace("/1920px-", "/320px-"), thumb, ii["width"].int, ii["height"].int,
                tags = pg["title"].str.removePrefix("File:").substringBeforeLast('.') + " " + desc.take(200),
                title = pg["title"].str.removePrefix("File:").substringBeforeLast('.'), pageUrl = ii["descriptionurl"].str,
                creator = artist.take(80), licence = licenceOf(lic), licenceNote = lic, query = query)
        }
    }

    companion object {
        fun licenceOf(short: String): Licence {
            val s = short.lowercase()
            return when {
                "nc" in s.split(Regex("[^a-z]+")) -> Licence.ccByNc
                "-nd" in s || " nd" in s -> Licence.ccByNd
                "public domain" in s || s.startsWith("pd") || "cc0" in s -> Licence.cc0
                "by-sa" in s || "by sa" in s -> Licence.ccBySa
                "cc by" in s || "cc-by" in s -> Licence.ccBy
                else -> Licence.unknown
            }
        }
    }
}
