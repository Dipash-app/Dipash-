package com.dipash.app.core.data.subtitles

import com.dipash.app.core.data.addons.AddonRepository
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class SubtitleException(message: String) : IOException(message)

/** A subtitle found online. Either [url] is ready, or [fileId] must be exchanged for one (OpenSubtitles). */
data class SubtitleResult(
    val label: String,
    /** Two-letter language code when known ("en", "hi"). */
    val lang: String?,
    val source: String,
    val url: String? = null,
    val fileId: Long? = null,
    val downloads: Int = 0,
    /** Frames per second the subtitle was timed for (OpenSubtitles' fpsMilli), when known. */
    val fps: Double? = null,
)

/** The playing file's details that Stremio subtitle add-ons use to match subtitles to the release. */
data class SubtitleExtras(val filename: String? = null, val videoSize: Long? = null) {
    /** "filename=…&videoSize=…" for the add-on path, or null with nothing to send. */
    fun path(): String? {
        fun e(v: String) = java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        val parts = listOfNotNull(
            filename?.trim()?.takeIf { it.isNotEmpty() && '\n' !in it }?.let { "filename=${e(it)}" },
            videoSize?.takeIf { it > 0 }?.let { "videoSize=$it" },
        )
        return parts.takeIf { it.isNotEmpty() }?.joinToString("&")
    }
}

/** One subtitle add-on's answer: its subtitles, or why there are none ([error]: "didn't answer within 15 s"). */
data class SubtitleAnswer(val addon: String, val results: List<SubtitleResult>, val error: String?)

/** A search across every subtitle source, with a plain reason when it found nothing. */
data class SubtitleSearch(val results: List<SubtitleResult>, val problem: String?)

object SubLang {
    private val three = mapOf(
        "eng" to "en", "hin" to "hi", "tam" to "ta", "tel" to "te", "mal" to "ml", "kan" to "kn", "ben" to "bn", "mar" to "mr",
        "guj" to "gu", "pan" to "pa", "urd" to "ur", "spa" to "es", "fre" to "fr", "fra" to "fr", "ger" to "de", "deu" to "de",
        "ita" to "it", "por" to "pt", "pob" to "pt", "rus" to "ru", "jpn" to "ja", "kor" to "ko", "chi" to "zh", "zho" to "zh",
        "ara" to "ar", "tur" to "tr", "dut" to "nl", "nld" to "nl", "pol" to "pl", "swe" to "sv", "ind" to "id", "tha" to "th", "vie" to "vi",
        "spn" to "es", "ces" to "cs", "cze" to "cs", "slk" to "sk", "slo" to "sk", "slv" to "sl", "ell" to "el", "gre" to "el",
        "srp" to "sr", "scc" to "sr", "ron" to "ro", "rum" to "ro", "hun" to "hu", "dan" to "da", "fin" to "fi", "nor" to "no",
        "nob" to "no", "heb" to "he", "bul" to "bg", "hrv" to "hr", "scr" to "hr", "ukr" to "uk", "est" to "et", "lav" to "lv",
        "lit" to "lt", "per" to "fa", "fas" to "fa", "msa" to "ms", "may" to "ms", "cat" to "ca", "bos" to "bs", "mac" to "mk",
        "mkd" to "mk", "alb" to "sq", "sqi" to "sq", "ice" to "is", "isl" to "is", "sin" to "si", "nep" to "ne", "tgl" to "tl",
        "fil" to "tl", "chi_hans" to "zh", "zht" to "zh", "zhe" to "zh", "por_br" to "pt",
    )
    private val names = mapOf(
        "en" to "English", "hi" to "Hindi", "ta" to "Tamil", "te" to "Telugu", "ml" to "Malayalam", "kn" to "Kannada", "bn" to "Bengali",
        "mr" to "Marathi", "gu" to "Gujarati", "pa" to "Punjabi", "ur" to "Urdu", "es" to "Spanish", "fr" to "French", "de" to "German",
        "it" to "Italian", "pt" to "Portuguese", "ru" to "Russian", "ja" to "Japanese", "ko" to "Korean", "zh" to "Chinese", "ar" to "Arabic",
        "tr" to "Turkish", "nl" to "Dutch", "pl" to "Polish", "sv" to "Swedish", "id" to "Indonesian", "th" to "Thai", "vi" to "Vietnamese",
        "cs" to "Czech", "sk" to "Slovak", "sl" to "Slovenian", "el" to "Greek", "sr" to "Serbian", "ro" to "Romanian",
        "hu" to "Hungarian", "da" to "Danish", "fi" to "Finnish", "no" to "Norwegian", "he" to "Hebrew", "bg" to "Bulgarian",
        "hr" to "Croatian", "uk" to "Ukrainian", "et" to "Estonian", "lv" to "Latvian", "lt" to "Lithuanian", "fa" to "Persian",
        "ms" to "Malay", "ca" to "Catalan", "bs" to "Bosnian", "mk" to "Macedonian", "sq" to "Albanian", "is" to "Icelandic",
        "si" to "Sinhala", "ne" to "Nepali", "tl" to "Filipino",
    )

    /** "eng", "en", "en-US", "pt-BR" → "en", "pt". */
    fun norm(code: String?): String? {
        val c = code?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        val base = c.substringBefore('-').substringBefore('_')
        return when {
            base.length == 2 -> base
            base in three -> three[base]
            else -> names.entries.firstOrNull { it.value.equals(c, true) }?.key ?: base
        }
    }

    fun name(code: String?): String = norm(code)?.let { names[it] ?: it.uppercase() } ?: "Unknown language"
}

/** What a playback key ("tt0133093" or "tt0944947:1:2") means for subtitle searches. */
data class SubtitleQuery(val type: TitleType, val videoId: String, val imdbId: String, val season: Int?, val episode: Int?) {
    companion object {
        /**
         * Like [fromKey], also for titles only TMDB knows ("tmdb:movie:603", "tmdb:series:1399:1:2"): their IMDb id is
         * looked up with [imdbFor] (TMDB's external ids). Null when the title has no IMDb id.
         */
        suspend fun resolve(key: String, imdbFor: suspend (TitleType, Int) -> String?): SubtitleQuery? {
            fromKey(key)?.let { return it }
            val p = key.split(':')
            if (p.size < 3 || p[0] != "tmdb") return null
            val type = TitleType.from(p[1])
            val id = p[2].toIntOrNull() ?: return null
            val imdb = runCatching { imdbFor(type, id) }.getOrNull()?.takeIf { it.startsWith("tt") } ?: return null
            return fromKey(if (p.size == 5) "$imdb:${p[3]}:${p[4]}" else imdb)
        }

        fun fromKey(key: String): SubtitleQuery? {
            val parts = key.split(':')
            val imdb = parts[0].takeIf { Regex("tt\\d{5,10}").matches(it) } ?: return null
            return if (parts.size == 3) {
                val s = parts[1].toIntOrNull() ?: return null
                val e = parts[2].toIntOrNull() ?: return null
                SubtitleQuery(TitleType.Series, key, imdb, s, e)
            } else SubtitleQuery(TitleType.Movie, imdb, imdb, null, null)
        }
    }
}

/**
 * OpenSubtitles.com REST API, with the user's own API key (free at opensubtitles.com → API consumers).
 * The key is stored Keystore-encrypted and sent as a header. Without an account the site allows a few
 * downloads a day.
 */
class OpenSubtitles(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    private val version: String = "1",
    private val base: String = "https://api.opensubtitles.com/api/v1",
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _connected = MutableStateFlow(secrets.get(K_KEY) != null)
    val connected: StateFlow<Boolean> = _connected
    val isConnected get() = _connected.value

    suspend fun connect(key: String) {
        val clean = key.trim()
        if (clean.length < 16 || clean.any { it.isWhitespace() }) throw SubtitleException("That doesn't look like an OpenSubtitles API key")
        call(Request.Builder().url("$base/infos/formats"), clean)
        secrets.put(K_KEY, clean)
        _connected.value = true
    }

    fun signOut() { secrets.remove(K_KEY); _connected.value = false }

    suspend fun search(q: SubtitleQuery, languages: List<String>): List<SubtitleResult> {
        val url = "$base/subtitles".toHttpUrl().newBuilder().apply {
            if (q.season != null) {
                addQueryParameter("parent_imdb_id", q.imdbId.removePrefix("tt").trimStart('0'))
                addQueryParameter("season_number", q.season.toString())
                addQueryParameter("episode_number", q.episode.toString())
            } else addQueryParameter("imdb_id", q.imdbId.removePrefix("tt").trimStart('0'))
            if (languages.isNotEmpty()) addQueryParameter("languages", languages.map { it.lowercase() }.distinct().sorted().joinToString(","))
            addQueryParameter("order_by", "download_count")
        }.build()
        val root = call(Request.Builder().url(url))
        return (root["data"] as? JsonArray).orEmpty().mapNotNull { e ->
            val a = (e as? JsonObject)?.get("attributes") as? JsonObject ?: return@mapNotNull null
            val file = (a["files"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@mapNotNull null
            SubtitleResult(
                label = a.s("release")?.takeIf { it.isNotBlank() } ?: file.s("file_name") ?: "Subtitle",
                lang = SubLang.norm(a.s("language")), source = "OpenSubtitles",
                fileId = (file["file_id"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null,
                downloads = (a["download_count"] as? JsonPrimitive)?.intOrNull ?: 0,
            )
        }
    }

    /** Exchanges a file id for a temporary download address. */
    suspend fun link(fileId: Long): String {
        val body = buildJsonObject { put("file_id", fileId) }.toString().toRequestBody("application/json".toMediaType())
        val root = call(Request.Builder().url("$base/download").post(body))
        return root.s("link") ?: throw SubtitleException(root.s("message") ?: "OpenSubtitles didn't give a download")
    }

    private suspend fun call(b: Request.Builder, key: String? = secrets.get(K_KEY)): JsonObject {
        val k = key ?: throw SubtitleException("Add your OpenSubtitles API key in Settings → Subtitles")
        val req = b.header("Api-Key", k).header("User-Agent", "Dipash v$version").header("Accept", "application/json").build()
        val (code, text) = withContext(Dispatchers.IO) {
            try { http.newCall(req).execute().use { it.code to (it.body?.string() ?: "") } }
            catch (e: IOException) { throw SubtitleException("Couldn't reach OpenSubtitles") }
        }
        val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        when {
            code == 401 || code == 403 -> throw SubtitleException("OpenSubtitles rejected the API key")
            code == 406 || code == 429 -> throw SubtitleException(o?.s("message") ?: "OpenSubtitles' daily download limit is reached. Try again tomorrow.")
            code !in 200..299 -> throw SubtitleException(o?.s("message") ?: "OpenSubtitles answered $code")
        }
        return o ?: throw SubtitleException("OpenSubtitles' answer wasn't readable")
    }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()

    private companion object { const val K_KEY = "os_key" }
}

/** Looks for subtitles in the user's subtitle add-ons and, with a key, on OpenSubtitles. */
class SubtitleFinder(private val addons: AddonRepository, private val os: OpenSubtitles) {
    /** Whether any source can be asked. */
    suspend fun available(): Boolean = os.isConnected || addons.hasSubtitleAddons()

    /** Results in the preferred languages first (in that order), then the rest; most downloaded first within a language. */
    suspend fun find(q: SubtitleQuery, languages: List<String>, release: String? = null): List<SubtitleResult> =
        search(q, languages, release).results

    /** Every source asked in parallel; when nothing comes back, [SubtitleSearch.problem] says why. */
    suspend fun search(q: SubtitleQuery, languages: List<String>, release: String? = null, extras: SubtitleExtras? = null, fps: Double? = null): SubtitleSearch = coroutineScope {
        val fromAddons = async { addons.subtitleAnswers(q.type, q.videoId, extras) }
        val fromOs = async {
            if (!os.isConnected) null
            else try { SubtitleAnswer("OpenSubtitles", os.search(q, languages), null) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { SubtitleAnswer("OpenSubtitles", emptyList(), e.message ?: "couldn't be reached") }
        }
        val answers = fromAddons.await() + listOfNotNull(fromOs.await())
        val results = rank(answers.flatMap { it.results }, languages, release, fps)
        SubtitleSearch(results, if (results.isEmpty()) explain(answers) else null)
    }

    suspend fun resolve(r: SubtitleResult): String = r.url ?: r.fileId?.let { os.link(it) } ?: throw SubtitleException("No download for this subtitle")

    companion object {
        const val NO_SOURCES = "No subtitle add-on is installed. Add one (such as OpenSubtitles v3) in Settings → Add-ons, or your own OpenSubtitles key in Settings → Subtitles."
        const val NO_IMDB = "This title has no IMDb id, which subtitle add-ons need to find its subtitles."

        /** Why a search found nothing: no source, which sources failed and why, or none had subtitles for this title. */
        fun explain(answers: List<SubtitleAnswer>): String {
            if (answers.isEmpty()) return NO_SOURCES
            val failed = answers.filter { it.error != null }
            val empty = answers.filter { it.error == null }
            val parts = mutableListOf<String>()
            if (failed.isNotEmpty()) parts += failed.joinToString(". ") { "${it.addon} ${it.error}" } + "."
            if (empty.isNotEmpty()) parts += "${empty.joinToString(", ") { it.addon }} ${if (empty.size == 1) "has" else "have"} no subtitles for this title."
            return parts.joinToString(" ")
        }

        /**
         * What the Subtitles panel lists: up to [perLanguage] per preferred language, in that order (the list is already
         * ranked); everything else is behind "More". Returns the shown ones and how many more there are.
         */
        fun forPanel(ranked: List<SubtitleResult>, languages: List<String>, perLanguage: Int = 3): Pair<List<SubtitleResult>, Int> {
            val pref = languages.mapNotNull { SubLang.norm(it) }.distinct()
            val shown = pref.flatMap { l -> ranked.filter { it.lang == l }.take(perLanguage) }
            return shown to (ranked.size - shown.size)
        }

        /**
         * Preferred languages first; within a language, subtitles made for the same release as the playing file
         * (same group, source and resolution: these are usually in sync), then the most downloaded.
         */
        private val CD_PART = Regex("""(?i)(\b|[._-])(cd ?[1-4]|[12] ?of ?2|disc ?[12])(\b|[._-])""")

        fun rank(list: List<SubtitleResult>, languages: List<String>, release: String? = null, fps: Double? = null): List<SubtitleResult> {
            val pref = languages.map { SubLang.norm(it) }
            return list.sortedWith(compareBy<SubtitleResult>(
                { pref.indexOf(it.lang).let { i -> if (i < 0) pref.size else i } },
                // Made for the playing release (its group named): first, whatever its frame-rate label says. Those labels
                // are often wrong (key window: one marked 23.976 ran at 25, one marked 30 at 23.976).
                { if (sameGroup(it.label, release)) 0 else 1 },
                // Timed for another frame rate (25 vs 23.976): those drift out of step, so they come after.
                // Half a film (CD1 or CD2 of a two-disc release): its second half is missing or restarts its clock.
                { if (CD_PART.containsMatchIn(it.label)) 1 else 0 },
                { if (fps != null && fps > 0 && it.fps != null && kotlin.math.abs(it.fps - fps) > 0.05) 1 else 0 },
                { -releaseMatch(it.label, release) },
                { -it.downloads },
            ))
        }

        private val SOURCES = listOf("remux", "bluray|blu-ray|bdrip|brrip", "web-dl|webdl", "webrip|web-rip", "hdtv", "dvdrip")
        private val RES = listOf("2160p", "1080p", "720p", "480p")
        private val NOT_GROUPS = setOf("dl", "rip", "ray", "web", "hd", "sd", "dvd", "tv", "cam", "ts", "hdr", "uhd", "x264", "x265", "h264", "h265", "hevc", "avc", "aac", "ac3", "dts", "dd", "ddp", "atmos", "remux", "proper", "repack")
        private val SERVICES = listOf("amzn", "ma", "nf", "dsnp", "hmax|max", "atvp", "pcok", "hulu", "pmtp", "itunes|it")

        /** How closely a subtitle's name matches the playing release: group 3, source 2, resolution 1. */
        /** The playing file's release group (the "-SPARKS" at the end) is named in [label]. */
        fun sameGroup(label: String, release: String?): Boolean {
            if (release.isNullOrBlank()) return false
            val group = Regex("-([a-z0-9]{2,12})(?:\\.[a-z0-9]{2,4})?$").find(release.lowercase().substringBefore('\n').trim())?.groupValues?.get(1)
            // "WEB-DL" or "Blu-ray" at the end is a source, not a group: "dl" would match every WEB-DL subtitle.
            if (group == null || group in NOT_GROUPS) return false
            return Regex("(?<![a-z0-9])$group(?![a-z0-9])").containsMatchIn(label.lowercase())
        }

        fun releaseMatch(label: String, release: String?): Int {
            if (release.isNullOrBlank()) return 0
            val a = label.lowercase(); val b = release.lowercase()
            var score = 0
            if (sameGroup(label, release)) score += 3
            SOURCES.firstOrNull { Regex(it).containsMatchIn(b) }?.let { if (Regex(it).containsMatchIn(a)) score += 2 }
            RES.firstOrNull { it in b }?.let { if (it in a) score += 1 }
            // Web releases of one film differ by service ("Obsession": MA 0 s, AMZN −9.5 s, UHD Blu-ray −24 s).
            SERVICES.firstOrNull { Regex("(?<![a-z0-9])($it)(?![a-z0-9])").containsMatchIn(b) }
                ?.let { if (Regex("(?<![a-z0-9])($it)(?![a-z0-9])").containsMatchIn(a)) score += 2 else if (SERVICES.any { o -> o != it && Regex("(?<![a-z0-9])($o)(?![a-z0-9])").containsMatchIn(a) }) score -= 1 }
            if (Regex("(?<![a-z0-9])(uhd|2160p)").containsMatchIn(b) && "bluray" in b.replace("-", "") && Regex("(?<![a-z0-9])uhd").containsMatchIn(a)) score += 1
            return score
        }
    }
}

/**
 * Turns a downloaded subtitle into text the player can read: unzipped when gzipped, decoded from UTF-8, UTF-16 or
 * older Windows-1252 files, and its format told from the content (subtitle links often have no file extension).
 */
object SubtitleFile {
    data class Ready(val text: String, val mime: String, val extension: String)

    fun prepare(bytes: ByteArray, nameHint: String? = null): Ready? {
        val raw = if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            runCatching { java.util.zip.GZIPInputStream(bytes.inputStream()).use { it.readBytes() } }.getOrNull() ?: return null
        } else bytes
        val text = decode(raw).removePrefix("\uFEFF")
        if (text.isBlank()) return null
        val head = text.trimStart().take(200).lowercase()
        val (mime, ext) = when {
            head.startsWith("webvtt") -> "text/vtt" to "vtt"
            head.startsWith("[script info]") || "[v4+ styles]" in head || "[v4 styles]" in head -> "text/x-ssa" to "ass"
            head.startsWith("<?xml") || head.startsWith("<tt") -> "application/ttml+xml" to "ttml"
            Regex("\\d+\\s*\\r?\\n\\s*\\d{1,2}:\\d{2}:\\d{2}[,.]\\d{1,3}\\s*-->").containsMatchIn(text.take(2000)) -> "application/x-subrip" to "srt"
            else -> byName(nameHint) ?: return null
        }
        return Ready(text, mime, ext)
    }

    private fun byName(name: String?): Pair<String, String>? {
        val n = name?.lowercase()?.substringBefore('?') ?: return null
        return when {
            n.endsWith(".vtt") -> "text/vtt" to "vtt"
            n.endsWith(".ass") || n.endsWith(".ssa") -> "text/x-ssa" to "ass"
            n.endsWith(".ttml") || n.endsWith(".xml") || n.endsWith(".dfxp") -> "application/ttml+xml" to "ttml"
            n.endsWith(".srt") -> "application/x-subrip" to "srt"
            else -> null
        }
    }

    /** UTF-8 (or UTF-16 with a byte-order mark); older files in Windows-1252. */
    fun decode(b: ByteArray): String {
        if (b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16LE)
        if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16BE)
        val utf = String(b, Charsets.UTF_8)
        return if (utf.count { it == '\uFFFD' } > 3) String(b, charset("windows-1252")) else utf
    }
}
