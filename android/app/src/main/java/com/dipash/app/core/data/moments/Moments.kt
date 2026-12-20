package com.dipash.app.core.data.moments

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * A saved moment: one exact place in a film or episode, with an optional note
 * ("Favourite dialogue"). Kept on this device only.
 */
data class Moment(
    val id: String = UUID.randomUUID().toString(),
    /** Same key as watch history: "tt123" or "tt123:season:episode" for add-on titles, else the file address. */
    val key: String,
    /** "Show · S1 E2 · Episode name" or the film's name. */
    val title: String,
    /** The link it was saved from; add-on titles get a fresh link when played again. */
    val uri: String,
    val origin: String,
    val positionMs: Long,
    val durationMs: Long = 0,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    /** Batch G: the subtitle line on screen when it was saved (cleaned, at most 140 characters); empty without subtitles. */
    val line: String = "",
    /** Batch G: the subtitle lines from 10 s before to 10 s after (at most 12), for "Show the scene". */
    val scene: List<SceneLine> = emptyList(),
    /** The file it was saved in (its release name), so replaying picks the same file; empty in older moments. */
    val release: String = "",
    /** The film's or show's year, so replaying doesn't take a sequel or remake; empty in older moments. */
    val year: String = "",
) {
    val imdbId: String? get() = key.substringBefore(':').takeIf { IMDB.matches(it) }
    val episode: Pair<Int, Int>? get() = key.split(':').takeIf { imdbId != null && it.size == 3 }
        ?.let { p -> p[1].toIntOrNull()?.let { s -> p[2].toIntOrNull()?.let { e -> s to e } } }
    val displayName: String get() = title.substringBefore(" · ")
    val episodeLine: String? get() = title.substringAfter(" · ", "").ifEmpty { null }
    /** Artwork when there's no frame picture: the title's backdrop. */
    val backdrop: String? get() = imdbId?.let { "https://images.metahub.space/background/medium/$it/img" }
    /** The film's or show's poster, for the split cover on "Your scenes". */
    val poster: String? get() = imdbId?.let { "https://images.metahub.space/poster/medium/$it/img" }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("key", key).put("title", title).put("uri", uri).put("origin", origin)
        .put("positionMs", positionMs).put("durationMs", durationMs).put("note", note).put("createdAt", createdAt)
        .put("line", line).put("release", release).put("year", year)
        .put("scene", JSONArray().apply { scene.forEach { put(JSONObject().put("ms", it.ms).put("text", it.text)) } })

    companion object {
        private val IMDB = Regex("tt\\d{5,10}")
        fun fromJson(o: JSONObject): Moment? = runCatching {
            Moment(
                id = o.getString("id"), key = o.getString("key"), title = o.optString("title"), uri = o.optString("uri"),
                origin = o.optString("origin"), positionMs = o.getLong("positionMs"), durationMs = o.optLong("durationMs"),
                note = o.optString("note"), createdAt = o.optLong("createdAt"),
                // Older files have neither field: an empty line and no scene.
                line = o.optString("line"), release = o.optString("release"), year = o.optString("year"),
                scene = o.optJSONArray("scene")?.let { a ->
                    (0 until a.length()).mapNotNull { i ->
                        a.optJSONObject(i)?.let { e -> e.optString("text").takeIf { it.isNotBlank() }?.let { SceneLine(e.optLong("ms"), it) } }
                    }
                }.orEmpty(),
            )
        }.getOrNull()
    }
}

/** One subtitle line of a saved scene: when it starts (ms into the video) and its text. */
data class SceneLine(val ms: Long, val text: String)

/** All saved moments, newest first, in one small file. Frame pictures sit beside it as <id>.jpg. */
class MomentsRepository(private val dir: File) {
    private val file = File(dir, "moments.json")
    private val lock = Mutex()
    private val _moments = MutableStateFlow<List<Moment>>(emptyList())
    val moments: StateFlow<List<Moment>> = _moments.asStateFlow()
    @Volatile private var loaded = false

    suspend fun load(): List<Moment> = lock.withLock { ensureLoaded(); _moments.value }

    private suspend fun ensureLoaded() {
        if (loaded) return
        _moments.value = withContext(Dispatchers.IO) {
            runCatching {
                val a = JSONArray(file.readText())
                (0 until a.length()).mapNotNull { Moment.fromJson(a.getJSONObject(it)) }
            }.getOrDefault(emptyList())
        }.sortedByDescending { it.createdAt }
        loaded = true
    }

    private suspend fun write(list: List<Moment>) {
        _moments.value = list.sortedByDescending { it.createdAt }
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            val tmp = File(dir, "moments.json.tmp")
            tmp.writeText(JSONArray().apply { _moments.value.forEach { put(it.toJson()) } }.toString())
            tmp.renameTo(file)
        }
    }

    suspend fun add(m: Moment): Moment = lock.withLock {
        ensureLoaded()
        // Saving twice within two seconds of the same place keeps one moment.
        val same = _moments.value.firstOrNull { it.key == m.key && kotlin.math.abs(it.positionMs - m.positionMs) < 2_000 }
        if (same != null) return same
        write(_moments.value + m)
        m
    }

    suspend fun setNote(id: String, note: String) = lock.withLock {
        ensureLoaded()
        write(_moments.value.map { if (it.id == id) it.copy(note = note.trim().take(NOTE_MAX)) else it })
    }

    suspend fun delete(id: String) = lock.withLock {
        ensureLoaded()
        write(_moments.value.filterNot { it.id == id })
        withContext(Dispatchers.IO) { picture(id).delete() }
    }

    /** Where a moment's frame picture is kept (may not exist: DRM, no picture yet, or capture failed). */
    fun picture(id: String) = File(dir, "$id.jpg")

    companion object { const val NOTE_MAX = 120 }
}
