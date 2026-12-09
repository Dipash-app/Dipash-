package com.dipash.app.core.data.capsules

import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Memory Capsule (Batch F): a private keepsake for one title. Field names and meanings are identical on iPhone and
 * Android (times are epoch milliseconds), so the "capsules" array travels in backups, setup transfer and the sync file.
 * One capsule per title key: films "tt123", series the show key "tt123" (never per episode).
 */
data class Capsule(
    val key: String,
    val title: String,
    /** "movie" or "series". */
    val type: String = "movie",
    val year: String? = null,
    val poster: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val watchedAt: Long? = null,
    val momentId: String? = null,
    val momentMs: Long? = null,
    val line: String? = null,
    val lineMs: Long? = null,
    val feelings: List<String> = emptyList(),
    val rating: Int? = null,
    val note: String? = null,
    val sealedUntil: Long? = null,
) {
    val titleType: TitleType get() = if (type == "series") TitleType.Series else TitleType.Movie
    /** At least one of the optional parts is filled (what Save needs). */
    val hasContent: Boolean
        get() = momentId != null || !line.isNullOrBlank() || feelings.isNotEmpty() || rating != null || !note.isNullOrBlank()
}

/** The capsule's rules, kept pure so they're tested on their own (BatchFTest). */
object CapsuleRules {
    /** "How it made you feel": the order shown, the same on both platforms. */
    val FEELINGS = listOf("Moved", "Thrilled", "Haunted", "Joyful", "Thoughtful", "Tense", "Comforted", "Heartbroken", "Amazed", "Inspired", "Unsettled", "Nostalgic")
    const val MAX_FEELINGS = 3
    const val NOTE_MAX = 1000

    /** The capsule key for a history or library key: an episode "tt123:1:2" belongs to the show "tt123". */
    fun keyFor(libraryKey: String): String {
        val parts = libraryKey.split(':')
        return if (parts.size == 3 && parts[0].startsWith("tt") && parts[1].toIntOrNull() != null && parts[2].toIntOrNull() != null) parts[0] else libraryKey
    }

    /** Taps a feeling chip: off if on; on if fewer than three are picked (a fourth tap does nothing). Kept in chip order. */
    fun toggleFeeling(current: List<String>, feeling: String): List<String> = when {
        feeling in current -> current - feeling
        current.size >= MAX_FEELINGS || feeling !in FEELINGS -> current
        else -> FEELINGS.filter { it in current || it == feeling }
    }

    fun isSealed(c: Capsule, now: Long): Boolean = c.sealedUntil != null && c.sealedUntil > now
    /** A sealed capsule can't be edited (it can be deleted). */
    fun canEdit(c: Capsule, now: Long): Boolean = !isSealed(c, now)

    /** "Until a year from now": the same calendar day next year. */
    fun yearFromNow(now: Long, zone: TimeZone = TimeZone.getDefault()): Long =
        Calendar.getInstance(zone).apply { timeInMillis = now; add(Calendar.YEAR, 1) }.timeInMillis

    /** A picked date seals until the start of that day; past or present dates don't seal. */
    fun sealFromDate(dayStart: Long, now: Long): Long? = dayStart.takeIf { it > now }

    fun formatDate(ms: Long, zone: TimeZone = TimeZone.getDefault(), locale: Locale = Locale.getDefault()): String =
        SimpleDateFormat("d MMMM yyyy", locale).apply { timeZone = zone }.format(Date(ms))

    fun sealedLabel(until: Long, zone: TimeZone = TimeZone.getDefault()) = "Sealed until ${formatDate(until, zone)}"
    fun opensOn(until: Long, zone: TimeZone = TimeZone.getDefault()) = "This capsule opens on ${formatDate(until, zone)}."

    /** Merge: by key, the copy with the newer updatedAt wins (a tie keeps this device's). */
    fun merge(local: List<Capsule>, incoming: List<Capsule>): List<Capsule> {
        val out = LinkedHashMap<String, Capsule>()
        local.forEach { c -> val o = out[c.key]; if (o == null || c.updatedAt > o.updatedAt) out[c.key] = c }
        incoming.forEach { c -> val o = out[c.key]; if (o == null || c.updatedAt > o.updatedAt) out[c.key] = c }
        return out.values.sortedByDescending { it.updatedAt }
    }

    /**
     * Whether a finished title should prompt "Save a memory of <Title>?": a film, or a series whose finished episode
     * is the last episode of its latest season ([episodes]: season to episode numbers; specials, season 0, ignored).
     */
    fun promptsFor(finishedKey: String, episodes: List<Pair<Int, Int>>?): Boolean {
        val parts = finishedKey.split(':')
        if (parts.size != 3) return true
        val s = parts[1].toIntOrNull() ?: return false
        val e = parts[2].toIntOrNull() ?: return false
        val list = episodes?.filter { it.first > 0 }.orEmpty()
        if (list.isEmpty()) return false
        val latest = list.maxOf { it.first }
        return s == latest && e == list.filter { it.first == latest }.maxOf { it.second }
    }
}

/** The capsule JSON both platforms read and write. Unknown fields are ignored; malformed entries are skipped. */
object CapsuleJson {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun encode(c: Capsule): JsonObject = buildJsonObject {
        put("key", c.key); put("title", c.title); put("type", c.type); put("year", c.year); put("poster", c.poster)
        put("createdAt", c.createdAt); put("updatedAt", c.updatedAt); put("watchedAt", c.watchedAt)
        put("momentId", c.momentId); put("momentMs", c.momentMs); put("line", c.line); put("lineMs", c.lineMs)
        putJsonArray("feelings") { c.feelings.forEach { add(JsonPrimitive(it)) } }
        put("rating", c.rating); put("note", c.note); put("sealedUntil", c.sealedUntil)
    }

    fun encode(list: List<Capsule>): JsonArray = buildJsonArray { list.forEach { add(encode(it)) } }

    fun decode(text: String): List<Capsule> = runCatching { decode(json.parseToJsonElement(text)) }.getOrDefault(emptyList())

    fun decode(e: JsonElement?): List<Capsule> {
        val arr = (e as? JsonArray) ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let(::decodeOne) }
    }

    fun decodeOne(o: JsonObject): Capsule? {
        val key = o.s("key")?.takeIf { it.isNotBlank() } ?: return null
        val now = System.currentTimeMillis()
        val created = o.l("createdAt") ?: o.l("updatedAt") ?: now
        val feelings = (o["feelings"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            ?.filter { it in CapsuleRules.FEELINGS }?.distinct()?.let { f -> CapsuleRules.FEELINGS.filter { it in f } }?.take(CapsuleRules.MAX_FEELINGS).orEmpty()
        return Capsule(
            key = key,
            title = o.s("title")?.takeIf { it.isNotBlank() } ?: key,
            type = if (o.s("type") == "series") "series" else "movie",
            year = o.s("year")?.takeIf { it.isNotBlank() } ?: o.l("year")?.toString(),
            poster = o.s("poster")?.takeIf { it.isNotBlank() },
            createdAt = created,
            updatedAt = o.l("updatedAt") ?: created,
            watchedAt = o.l("watchedAt"),
            momentId = o.s("momentId")?.takeIf { it.isNotBlank() },
            momentMs = o.l("momentMs"),
            line = o.s("line")?.takeIf { it.isNotBlank() },
            lineMs = o.l("lineMs"),
            feelings = feelings,
            rating = o.l("rating")?.toInt()?.takeIf { it in 1..10 },
            note = o.s("note")?.takeIf { it.isNotBlank() }?.take(CapsuleRules.NOTE_MAX),
            sealedUntil = o.l("sealedUntil"),
        )
    }

    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.contentOrNull
    /** Numbers as integers or doubles (another platform may write 1.7e12); strings of digits too. */
    private fun JsonObject.l(k: String): Long? {
        val p = this[k] as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        return p.longOrNull ?: p.doubleOrNull?.takeIf { !it.isNaN() && !it.isInfinite() }?.toLong()
    }

    /** Subtitle lines kept for "Find the line": [{"s":start,"e":end,"t":text}]. */
    fun encodeCues(cues: List<com.dipash.app.core.player.DialogueIndex.Cue>): String = buildJsonArray {
        cues.forEach { c -> add(buildJsonObject { put("s", c.startMs); put("e", c.endMs); put("t", c.text) }) }
    }.toString()

    fun decodeCues(text: String): List<com.dipash.app.core.player.DialogueIndex.Cue> = runCatching {
        json.parseToJsonElement(text).jsonArray.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val s = o.l("s") ?: return@mapNotNull null
            com.dipash.app.core.player.DialogueIndex.Cue(s, o.l("e") ?: s, o.s("t") ?: return@mapNotNull null)
        }
    }.getOrDefault(emptyList())
}

/**
 * All capsules in one small file (like Moments), plus the local-only prompt state: which titles may still show
 * "Save a memory of <Title>?" and which were already asked ("capsulePromptsDismissed", never synced).
 */
class CapsuleRepository(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val file = File(dir, "capsules.json")
    private val promptsFile = File(dir, "prompts.json")
    private val cuesDir = File(dir, "lines")
    private val lock = Mutex()
    private val _capsules = MutableStateFlow<List<Capsule>>(emptyList())
    val capsules: StateFlow<List<Capsule>> = _capsules.asStateFlow()
    private val _pending = MutableStateFlow<Set<String>>(emptySet())
    /** Finished keys waiting to ask (film key or episode key). */
    val pending: StateFlow<Set<String>> = _pending.asStateFlow()
    private var dismissed: Set<String> = emptySet()
    private var onThisDayHidden: String? = null
    @Volatile private var loaded = false
    /** Title facts handed over by the title page (name, year, poster) for a capsule not made yet. */
    private val seeds = java.util.concurrent.ConcurrentHashMap<String, Capsule>()

    suspend fun load(): List<Capsule> = lock.withLock { ensureLoaded(); _capsules.value }

    fun get(key: String): Capsule? = _capsules.value.firstOrNull { it.key == key }

    private suspend fun ensureLoaded() {
        if (loaded) return
        withContext(Dispatchers.IO) {
            _capsules.value = runCatching { CapsuleJson.decode(file.readText()) }.getOrDefault(emptyList()).sortedByDescending { it.updatedAt }
            runCatching {
                val o = Json.parseToJsonElement(promptsFile.readText()) as JsonObject
                fun set(k: String) = (o[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.toSet().orEmpty()
                dismissed = set("capsulePromptsDismissed")
                _pending.value = set("pending")
                onThisDayHidden = (o["onThisDayHidden"] as? JsonPrimitive)?.contentOrNull
            }
        }
        loaded = true
    }

    private suspend fun write(list: List<Capsule>) {
        _capsules.value = list.sortedByDescending { it.updatedAt }
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            val tmp = File(dir, "capsules.json.tmp")
            tmp.writeText(CapsuleJson.encode(_capsules.value).toString())
            tmp.renameTo(file)
        }
    }

    private suspend fun writePrompts() = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val o = buildJsonObject {
            putJsonArray("capsulePromptsDismissed") { dismissed.sorted().forEach { add(JsonPrimitive(it)) } }
            putJsonArray("pending") { _pending.value.sorted().forEach { add(JsonPrimitive(it)) } }
            put("onThisDayHidden", onThisDayHidden)
        }
        val tmp = File(dir, "prompts.json.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(promptsFile)
    }

    suspend fun save(c: Capsule) = lock.withLock {
        ensureLoaded()
        write(_capsules.value.filterNot { it.key == c.key } + c)
        // A saved capsule ends any prompt for that title.
        dismissed = dismissed + c.key
        _pending.value = _pending.value.filterNot { CapsuleRules.keyFor(it) == c.key }.toSet()
        writePrompts()
    }

    suspend fun delete(key: String) = lock.withLock {
        ensureLoaded()
        write(_capsules.value.filterNot { it.key == key })
    }

    /** From a backup, setup transfer or the sync file: merged by key, the newer updatedAt wins. Returns how many changed. */
    suspend fun import(incoming: List<Capsule>): Int = lock.withLock {
        ensureLoaded()
        val before = _capsules.value.associateBy { it.key }
        val merged = CapsuleRules.merge(_capsules.value, incoming)
        val changed = merged.count { before[it.key] != it }
        if (changed > 0) write(merged)
        changed
    }

    suspend fun all(): List<Capsule> = load()

    // ---------- the "Save a memory" prompt (local only) ----------

    /** Called when an item becomes finished. Asks later only if this title was never asked and has no capsule. */
    suspend fun onFinished(key: String) = lock.withLock {
        ensureLoaded()
        val ck = CapsuleRules.keyFor(key)
        if (!ck.startsWith("tt") || ck in dismissed || _capsules.value.any { it.key == ck }) return@withLock
        _pending.value = _pending.value.filterNot { CapsuleRules.keyFor(it) == ck }.toSet() + key
        writePrompts()
    }

    /** The prompt was shown (or found not to apply): it is never shown again for this title. */
    suspend fun markAsked(capsuleKey: String, hide: Boolean = true) = lock.withLock {
        ensureLoaded()
        if (hide) dismissed = dismissed + capsuleKey
        _pending.value = _pending.value.filterNot { CapsuleRules.keyFor(it) == capsuleKey }.toSet()
        writePrompts()
    }

    fun isDismissed(capsuleKey: String) = capsuleKey in dismissed

    /** "On this day" on Home: hidden for the rest of [day] ("2026-12-09"). */
    fun onThisDayHiddenFor(day: String) = onThisDayHidden == day
    suspend fun hideOnThisDay(day: String) = lock.withLock { ensureLoaded(); onThisDayHidden = day; writePrompts() }

    fun seed(c: Capsule) { seeds[c.key] = c }
    fun seedFor(key: String): Capsule? = seeds[key]

    // ---------- subtitle lines for "Find the line" ----------

    /** Keeps the lines the player already read for [key] (no download of its own); at most 40 titles are kept. */
    fun keepCues(key: String, cues: List<com.dipash.app.core.player.DialogueIndex.Cue>) {
        if (cues.isEmpty() || !key.startsWith("tt")) return
        runCatching {
            cuesDir.mkdirs()
            File(cuesDir, safe(key) + ".json").writeText(CapsuleJson.encodeCues(cues))
            cuesDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(40)?.forEach { it.delete() }
        }
    }

    /** Lines kept for a capsule's title: the film's, or the most recently watched episode's of a series. */
    suspend fun cuesFor(capsuleKey: String): List<com.dipash.app.core.player.DialogueIndex.Cue> = withContext(Dispatchers.IO) {
        val prefix = safe(capsuleKey)
        val f = cuesDir.listFiles()?.filter { it.name == "$prefix.json" || it.name.startsWith("${prefix}_") }?.maxByOrNull { it.lastModified() }
        f?.let { CapsuleJson.decodeCues(it.readText()) }.orEmpty()
    }

    private fun safe(key: String) = key.replace(Regex("[^A-Za-z0-9]"), "_")
}

/** Cinema Museum (Batch F): galleries per year from local watch history only. Pure, tested on its own. */
object Museum {
    data class Exhibit(val id: String, val title: String, val type: TitleType, val finishedAt: Long) {
        val poster: String get() = "https://images.metahub.space/poster/medium/$id/img"
    }

    data class Gallery(val year: Int, val exhibits: List<Exhibit>, val films: Int, val series: Int, val watchedMs: Long) {
        /** "3 films · 1 series · 7 hours" (hours left out when nothing recorded a length). */
        val stats: String get() = buildList {
            add(plural(films, "film", "films")); add(plural(series, "series", "series"))
            if (watchedMs > 0) add(plural(((watchedMs + 1_800_000) / 3_600_000).coerceAtLeast(1).toInt(), "hour", "hours"))
        }.joinToString(" · ")
    }

    data class OnThisDay(val yearsAgo: Int, val titles: List<Exhibit>) {
        val text: String get() {
            val head = if (yearsAgo == 1) "A year ago today" else "$yearsAgo years ago today"
            val more = titles.size - 1
            return "$head you watched ${titles.first().title}" + if (more > 0) " …and $more more" else ""
        }
    }

    data class YearInFilm(
        val year: Int,
        val feelings: List<String>,
        val topRated: List<Capsule>,
        val firstFilm: Exhibit?,
        val lastFilm: Exhibit?,
    ) {
        val isEmpty get() = feelings.isEmpty() && topRated.isEmpty() && firstFilm == null
    }

    private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

    private fun yearOf(ms: Long, zone: TimeZone) = Calendar.getInstance(zone).apply { timeInMillis = ms }.get(Calendar.YEAR)

    /** Every finished title per year: films by when they finished; series once per year they had a finished episode. */
    private fun exhibitsByYear(history: List<PlaybackEntry>, zone: TimeZone): Map<Int, List<Exhibit>> {
        val finished = history.filter { it.finished && it.imdbId != null && it.updatedAt > 0 }
        val out = HashMap<Int, MutableList<Exhibit>>()
        finished.filter { it.episode == null }.forEach { e ->
            out.getOrPut(yearOf(e.updatedAt, zone)) { mutableListOf() } += Exhibit(e.imdbId!!, e.displayName, TitleType.Movie, e.updatedAt)
        }
        finished.filter { it.episode != null }.groupBy { it.imdbId!! to yearOf(it.updatedAt, zone) }.forEach { (k, eps) ->
            val last = eps.maxBy { it.updatedAt }
            out.getOrPut(k.second) { mutableListOf() } += Exhibit(k.first, last.displayName, TitleType.Series, last.updatedAt)
        }
        return out.mapValues { (_, v) -> v.distinctBy { it.id }.sortedBy { it.finishedAt } }
    }

    /** Galleries, newest year first; exhibits in the order they were finished. */
    fun galleries(history: List<PlaybackEntry>, zone: TimeZone = TimeZone.getDefault()): List<Gallery> {
        val byYear = exhibitsByYear(history, zone)
        // Time watched that year: whole lengths of finished items, positions of unfinished ones (as recorded).
        val watched = history.filter { it.updatedAt > 0 }.groupBy { yearOf(it.updatedAt, zone) }
            .mapValues { (_, l) -> l.sumOf { if (it.finished) it.durationMs.coerceAtLeast(0) else it.positionMs.coerceAtLeast(0) } }
        return byYear.entries.sortedByDescending { it.key }.map { (y, ex) ->
            Gallery(y, ex, ex.count { it.type == TitleType.Movie }, ex.count { it.type == TitleType.Series }, watched[y] ?: 0L)
        }
    }

    /** Something finished on this calendar day in an earlier year: the most recent such year, newest first that day. */
    fun onThisDay(history: List<PlaybackEntry>, now: Long, zone: TimeZone = TimeZone.getDefault()): OnThisDay? {
        val today = Calendar.getInstance(zone).apply { timeInMillis = now }
        val y = today.get(Calendar.YEAR); val m = today.get(Calendar.MONTH); val d = today.get(Calendar.DAY_OF_MONTH)
        val cal = Calendar.getInstance(zone)
        val hits = history.filter { it.finished && it.imdbId != null && it.updatedAt > 0 }.mapNotNull { e ->
            cal.timeInMillis = e.updatedAt
            val ey = cal.get(Calendar.YEAR)
            if (ey < y && cal.get(Calendar.MONTH) == m && cal.get(Calendar.DAY_OF_MONTH) == d) ey to e else null
        }
        if (hits.isEmpty()) return null
        val year = hits.maxOf { it.first }
        val titles = hits.filter { it.first == year }.map { it.second }.sortedByDescending { it.updatedAt }
            .map { Exhibit(it.imdbId!!, it.displayName, if (it.episode != null) TitleType.Series else TitleType.Movie, it.updatedAt) }
            .distinctBy { it.id }
        return OnThisDay(y - year, titles)
    }

    /** "Your <year> in film": only parts that have data. Sealed capsules stay hidden, so they don't count. */
    fun yearInFilm(gallery: Gallery, capsules: List<Capsule>, now: Long, zone: TimeZone = TimeZone.getDefault()): YearInFilm {
        val open = capsules.filter { !CapsuleRules.isSealed(it, now) && yearOf(it.watchedAt ?: it.createdAt, zone) == gallery.year }
        val counts = open.flatMap { it.feelings }.groupingBy { it }.eachCount()
        val feelings = counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { CapsuleRules.FEELINGS.indexOf(it.key) })
            .take(3).map { it.key }
        val rated = open.filter { it.rating != null }.sortedWith(compareByDescending<Capsule> { it.rating }.thenByDescending { it.updatedAt }).take(3)
        val films = gallery.exhibits.filter { it.type == TitleType.Movie }.sortedBy { it.finishedAt }
        return YearInFilm(gallery.year, feelings, rated, films.firstOrNull(), films.lastOrNull()?.takeIf { films.size > 1 })
    }

    /** When the title was watched, for a new capsule: the film's finish, or a series' latest finished episode. */
    fun watchedAt(capsuleKey: String, history: List<PlaybackEntry>): Long? =
        history.filter { it.finished && it.updatedAt > 0 && (it.key == capsuleKey || it.key.startsWith("$capsuleKey:")) }.maxOfOrNull { it.updatedAt }

    /** The capsule menu shows for titles finished or with any history. */
    fun hasHistory(capsuleKey: String, history: List<PlaybackEntry>): Boolean =
        history.any { it.key == capsuleKey || it.key.startsWith("$capsuleKey:") }
}
