package com.dipash.app.core.data.downloads

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.streams.StreamPicker
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.util.Locale

/*
 * Offline downloads: the rules and the saved list. The transfer itself (a WorkManager job in the foreground) is in
 * DownloadManager.kt and DownloadWorker.kt; this part is plain logic, tested on the JVM.
 *
 * Rules (owner's): a download only starts when the user taps Download; nothing is fetched by itself. Only debrid
 * sources (TorBox, Real-Debrid, AllDebrid, Premiumize) can be downloaded: those services exist to hand you the
 * file. Other add-on links are refused with a reason. Same rules as Dipash for iPhone (Core/Downloads.swift).
 */

/** Where a download's file comes from, kept so a stopped download can get a fresh link (debrid links expire). */
data class DownloadSource(
    /** A link from the add-on (often an add-on address that forwards to the debrid file). */
    val url: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val filename: String? = null,
    /** The debrid tag: "TB", "RD", "AD", "PM". */
    val debrid: String? = null,
    val addonName: String,
    val headers: Map<String, String> = emptyMap(),
)

enum class DownloadState { Queued, Downloading, Paused, Failed, Done }

/** What is being downloaded: a film, or one episode of a series. */
data class DownloadTarget(
    /** The library / history key ("tt123" or "tt123:1:2"): one download per film or episode. */
    val key: String,
    val titleId: String,
    val type: TitleType,
    val name: String,
    val year: String? = null,
    val poster: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeName: String? = null,
    /** The title saved with playback history ("Show · S1 E2 · Name"). */
    val playTitle: String = name,
)

data class DownloadItem(
    val target: DownloadTarget,
    /** What was picked, for the list ("1080p · BluRay · 4.2 GB · TorBox"). */
    val line: String,
    val source: DownloadSource,
    val state: DownloadState = DownloadState.Queued,
    val bytesTotal: Long = 0,
    val bytesDone: Long = 0,
    /** The file's name inside the downloads folder, once it is known. */
    val fileName: String? = null,
    val error: String? = null,
    val added: Long = System.currentTimeMillis(),
    /** Wi-Fi only when it was started (the setting at that moment). */
    val wifiOnly: Boolean = true,
) {
    val id: String get() = target.key
    val fraction: Double get() = if (bytesTotal > 0) minOf(1.0, bytesDone.toDouble() / bytesTotal) else 0.0
    val episodeLabel: String? get() = if (target.season != null && target.episode != null) "S${target.season} E${target.episode}" else null
    val displayName: String get() = episodeLabel?.let { "${target.name} · $it" } ?: target.name
    val episodeLine: String? get() = episodeLabel?.let { l -> target.episodeName?.takeIf { it.isNotBlank() }?.let { "$l · $it" } ?: l }
}

enum class DownloadCheck(val message: String?) {
    Ok(null),
    /** A torrent, and no debrid account is connected. */
    NeedsDebrid("Connect TorBox, Real-Debrid, AllDebrid or Premiumize in Settings to download."),
    /** A plain add-on link that isn't from a debrid service. */
    NotDebrid("Downloads work with debrid sources (TorBox, Real-Debrid, AllDebrid, Premiumize). Pick one of those."),
    /** Not a file at all (YouTube, an outside link, an add-on action). */
    NotAFile("This source can't be downloaded."),
}

object DownloadRules {
    /** Two at a time; the rest wait their turn. */
    const val MAX_PARALLEL = 2

    /** Whether a stream may be downloaded. */
    fun check(s: AddonStream, debridConnected: Boolean): DownloadCheck {
        if (s.isAction || s.ytId != null || s.externalUrl != null || (s.url == null && s.infoHash == null)) return DownloadCheck.NotAFile
        if (s.url == null) return if (debridConnected) DownloadCheck.Ok else DownloadCheck.NeedsDebrid
        return if (s.info().debrid != null) DownloadCheck.Ok else DownloadCheck.NotDebrid
    }

    fun source(s: AddonStream) = DownloadSource(s.url, s.infoHash, s.fileIdx, s.filename, s.info().debrid, s.addonName, s.headers)

    /** The first stream one-tap Play would pick among those that can be downloaded (same size limit and order). */
    fun pick(
        groups: List<AddonStreams>, cached: Set<String>?, debridConnected: Boolean, dv: Boolean,
        torrentService: String? = null, rules: StreamPicker.Rules = StreamPicker.Rules(),
    ): StreamPicker.Choice? {
        val ok = groups.map { g -> g.copy(streams = g.streams.filter { check(it, debridConnected) == DownloadCheck.Ok }) }
        return StreamPicker.best(ok, cached, debridConnected, dv, torrentService, rules)
    }

    private val BAD = setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|', '\u0000')
    private val VIDEO_EXTS = setOf("mkv", "mp4", "m4v", "avi", "mov", "webm", "ts", "m2ts", "wmv", "mpg", "mpeg")

    /**
     * A safe file name: "Title (2021).mkv", "Show S01E02.mp4". The extension comes from the release's file name or
     * the link, else .mkv.
     */
    fun fileName(target: DownloadTarget, source: DownloadSource, url: String?): String {
        var base = target.name
        if (target.season != null && target.episode != null) base += String.format(Locale.US, " S%02dE%02d", target.season, target.episode)
        else target.year?.take(4)?.takeIf { it.isNotEmpty() }?.let { base += " ($it)" }
        val cleaned = base.map { if (it in BAD || it.isISOControl()) '_' else it }.joinToString("").trim()
        return "${cleaned.ifEmpty { "Video" }.take(120)}.${fileExtension(source, url)}"
    }

    fun fileExtension(source: DownloadSource, url: String?): String {
        for (s in listOf(source.filename, lastPathComponent(url), lastPathComponent(source.url))) {
            val dot = s?.lastIndexOf('.') ?: -1
            if (s != null && dot >= 0) {
                val e = s.substring(dot + 1).lowercase(Locale.US)
                if (e in VIDEO_EXTS) return e
            }
        }
        return "mkv"
    }

    private fun lastPathComponent(url: String?): String? =
        url?.let { runCatching { java.net.URI(it).path }.getOrNull() ?: it.substringBefore('?') }?.trimEnd('/')?.substringAfterLast('/')

    /** Answers that mean the link itself is dead or expired, so a fresh one is needed (not a network blip). */
    fun needsFreshLink(status: Int) = status in setOf(401, 403, 404, 410, 451)

    /** "1.2 GB", "640 MB". */
    fun bytes(n: Long): String {
        val gb = n / 1_073_741_824.0
        if (gb >= 1) return String.format(Locale.US, "%.1f GB", gb)
        return "${maxOf(0, Math.round(n / 1_048_576.0))} MB"
    }

    /** Room the finished downloads take. */
    fun storageUsed(items: List<DownloadItem>): Long =
        items.filter { it.state == DownloadState.Done }.sumOf { maxOf(it.bytesDone, it.bytesTotal) }

    /** A line for the Downloads list. */
    fun status(d: DownloadItem): String = when (d.state) {
        DownloadState.Queued -> if (d.wifiOnly) "Waiting for Wi-Fi or a free slot" else "Waiting to start"
        DownloadState.Downloading ->
            if (d.bytesTotal > 0) "${bytes(d.bytesDone)} of ${bytes(d.bytesTotal)} · ${(d.fraction * 100).toInt()}%" else bytes(d.bytesDone)
        DownloadState.Paused -> if (d.bytesTotal > 0) "Paused · ${(d.fraction * 100).toInt()}%" else "Paused"
        DownloadState.Failed -> d.error ?: "Stopped"
        DownloadState.Done -> "Downloaded · ${bytes(maxOf(d.bytesDone, d.bytesTotal))}"
    }

    /** Total size from a 206 answer's Content-Range ("bytes 100-999/1000"), or null. */
    fun totalFromContentRange(header: String?): Long? = header?.substringAfterLast('/', "")?.trim()?.toLongOrNull()
}

/** The saved list of downloads (a JSON file in the app's own files folder). Safe to use from several threads. */
class DownloadStore(private val file: File) {
    private val lock = Any()
    private var list: List<DownloadItem> = load()

    val items: List<DownloadItem> get() = synchronized(lock) { list }

    fun item(id: String): DownloadItem? = synchronized(lock) { list.firstOrNull { it.id == id } }

    fun upsert(d: DownloadItem) = synchronized(lock) {
        val i = list.indexOfFirst { it.id == d.id }
        list = if (i >= 0) list.toMutableList().also { it[i] = d } else listOf(d) + list
        save()
    }

    /** Changes one item; [persist] false keeps the change in memory only (progress between saves). */
    fun update(id: String, persist: Boolean = true, change: (DownloadItem) -> DownloadItem): DownloadItem? = synchronized(lock) {
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return null
        val new = change(list[i])
        list = list.toMutableList().also { it[i] = new }
        if (persist) save()
        new
    }

    fun remove(id: String) = synchronized(lock) {
        list = list.filterNot { it.id == id }
        save()
    }

    private fun load(): List<DownloadItem> {
        val text = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        val arr = runCatching { Json.parseToJsonElement(text).jsonArray }.getOrNull() ?: return emptyList()
        // After a restart nothing is mid-transfer from this list's point of view until its job reports in.
        return arr.mapNotNull { runCatching { decode(it.jsonObject) }.getOrNull() }
            .map { if (it.state == DownloadState.Downloading) it.copy(state = DownloadState.Queued) else it }
    }

    private fun save() {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(buildJsonArray { list.forEach { add(encode(it)) } }.toString())
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }

    companion object {
        fun encode(d: DownloadItem): JsonObject = buildJsonObject {
            val t = d.target
            put("id", t.key); put("titleId", t.titleId); put("type", t.type.key); put("name", t.name)
            t.year?.let { put("year", it) }; t.poster?.let { put("poster", it) }
            t.season?.let { put("season", it) }; t.episode?.let { put("episode", it) }
            t.episodeName?.let { put("episodeName", it) }; put("playTitle", t.playTitle)
            put("line", d.line)
            val s = d.source
            put("source", buildJsonObject {
                s.url?.let { put("url", it) }; s.infoHash?.let { put("infoHash", it) }; s.fileIdx?.let { put("fileIdx", it) }
                s.filename?.let { put("filename", it) }; s.debrid?.let { put("debrid", it) }; put("addonName", s.addonName)
                if (s.headers.isNotEmpty()) put("headers", buildJsonObject { s.headers.forEach { (k, v) -> put(k, v) } })
            })
            put("state", d.state.name); put("bytesTotal", d.bytesTotal); put("bytesDone", d.bytesDone)
            d.fileName?.let { put("fileName", it) }; d.error?.let { put("error", it) }
            put("added", d.added); put("wifiOnly", d.wifiOnly)
        }

        fun decode(o: JsonObject): DownloadItem {
            fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
            val src = o["source"]?.jsonObject ?: JsonObject(emptyMap())
            val name = o.str("name") ?: "Video"
            return DownloadItem(
                target = DownloadTarget(
                    key = o.str("id")!!, titleId = o.str("titleId") ?: o.str("id")!!.substringBefore(':'),
                    type = TitleType.from(o.str("type").orEmpty()), name = name, year = o.str("year"), poster = o.str("poster"),
                    season = o["season"]?.jsonPrimitive?.intOrNull, episode = o["episode"]?.jsonPrimitive?.intOrNull,
                    episodeName = o.str("episodeName"), playTitle = o.str("playTitle") ?: name,
                ),
                line = o.str("line").orEmpty(),
                source = DownloadSource(
                    url = src.str("url"), infoHash = src.str("infoHash"), fileIdx = src["fileIdx"]?.jsonPrimitive?.intOrNull,
                    filename = src.str("filename"), debrid = src.str("debrid"), addonName = src.str("addonName").orEmpty(),
                    headers = (src["headers"] as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap().orEmpty(),
                ),
                state = DownloadState.entries.firstOrNull { it.name == o.str("state") } ?: DownloadState.Queued,
                bytesTotal = o["bytesTotal"]?.jsonPrimitive?.longOrNull ?: 0,
                bytesDone = o["bytesDone"]?.jsonPrimitive?.longOrNull ?: 0,
                fileName = o.str("fileName"), error = o.str("error"),
                added = o["added"]?.jsonPrimitive?.longOrNull ?: 0,
                wifiOnly = o["wifiOnly"]?.jsonPrimitive?.booleanOrNull ?: true,
            )
        }
    }
}


/** What [com.dipash.app.feature.streams.StreamMatch] checks a download's files against. */
fun DownloadTarget.expected() = com.dipash.app.feature.streams.StreamMatch.Expected(
    name, year?.take(4)?.toIntOrNull(), titleId.takeIf { it.startsWith("tt") }, movie = season == null,
)
