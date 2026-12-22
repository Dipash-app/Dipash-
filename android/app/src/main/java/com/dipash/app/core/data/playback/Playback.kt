package com.dipash.app.core.data.playback

import androidx.room.Dao
import androidx.room.OnConflictStrategy
import androidx.room.Insert
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** One played item and where the user stopped. `key` is stable per item (a content URI or URL). */
@Entity(tableName = "playback")
data class PlaybackEntry(
    @PrimaryKey val key: String,
    val uri: String,
    val title: String,
    val origin: String,          // "Local file", "Link", later a source name
    val positionMs: Long,
    val durationMs: Long,
    val finished: Boolean,
    val updatedAt: Long,
) {
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    /** Streams from add-ons are keyed by IMDb id ("tt123" or "tt123:season:episode"), which gives us artwork. */
    val imdbId: String? get() = key.substringBefore(':').takeIf { IMDB.matches(it) }
    val episode: Pair<Int, Int>? get() = key.split(':').takeIf { imdbId != null && it.size == 3 }
        ?.let { p -> p[1].toIntOrNull()?.let { s -> p[2].toIntOrNull()?.let { e -> s to e } } }
    val artwork: String? get() = imdbId?.let { "https://images.metahub.space/background/medium/$it/img" }
    val poster: String? get() = imdbId?.let { "https://images.metahub.space/poster/medium/$it/img" }
    /** The show or film name, without the " · S1 E2 · Episode name" part added for episodes. */
    val displayName: String get() = title.substringBefore(" · ")
    val episodeLine: String? get() = title.substringAfter(" · ", "").ifEmpty { null }
    val remainingMs: Long get() = (durationMs - positionMs).coerceAtLeast(0)

    private companion object { val IMDB = Regex("tt\\d{5,}") }
}

@Dao
interface PlaybackDao {
    @Query("SELECT * FROM playback WHERE finished = 0 AND positionMs > 30000 ORDER BY updatedAt DESC LIMIT 20")
    fun continueWatching(): Flow<List<PlaybackEntry>>

    /** Entries marked watched by hand have no uri and can't be replayed, so they're left out. */
    @Query("SELECT * FROM playback WHERE uri != '' ORDER BY updatedAt DESC LIMIT 50")
    fun recent(): Flow<List<PlaybackEntry>>

    /** Every episode entry of one show ("tt123:1:2" keys). */
    @Query("SELECT * FROM playback WHERE `key` LIKE :prefix || ':%'")
    fun forShow(prefix: String): Flow<List<PlaybackEntry>>

    /** Episode entries of all shows, newest first, for Continue Series. */
    @Query("SELECT * FROM playback WHERE `key` LIKE 'tt%:%:%' ORDER BY updatedAt DESC LIMIT 400")
    fun episodes(): Flow<List<PlaybackEntry>>

    @Query("SELECT * FROM playback WHERE `key` = :key")
    suspend fun get(key: String): PlaybackEntry?

    @Upsert
    suspend fun upsert(entry: PlaybackEntry)

    @Query("DELETE FROM playback WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM playback")
    suspend fun clear()

    /** Keys finished, marked watched by hand or imported from Trakt (episodes too; [filmKey] picks the films). */
    @Query("SELECT `key` FROM playback WHERE finished = 1")
    fun finishedFilms(): Flow<List<String>>

    /** Finished entries, for Your Year in Film. */
    @Query("SELECT * FROM playback WHERE finished = 1")
    suspend fun finished(): List<PlaybackEntry>

    /** When this device's history starts (the oldest change), or null when it's empty. */
    @Query("SELECT MIN(updatedAt) FROM playback WHERE updatedAt > 0")
    suspend fun oldest(): Long?

        /** Entries keyed by IMDb id: the ones that mean the same thing on another device. */
    @Query("SELECT * FROM playback WHERE `key` LIKE 'tt%'")
    suspend fun portable(): List<PlaybackEntry>
}

/**
 * One time a film or episode was played to the end, for Your Year in Film. History keeps one row per title, which
 * starting it again or marking it by hand rewrites; this keeps each real finish, so a past year never changes.
 */
@Entity(tableName = "finishes", primaryKeys = ["key", "at"])
data class Finish(val key: String, val at: Long, val title: String, val minutes: Int)

@Dao
interface FinishDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(f: Finish)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(f: List<Finish>)

    @Query("SELECT * FROM finishes")
    suspend fun all(): List<Finish>

    @Query("DELETE FROM finishes WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM finishes")
    suspend fun clear()

    @Query("SELECT MIN(at) FROM finishes")
    suspend fun oldest(): Long?

    /** Every key ever played to the end (history's row can say otherwise once it's started again). */
    @Query("SELECT DISTINCT `key` FROM finishes")
    fun keys(): Flow<List<String>>
}

/**
 * A film's key, not an episode's: "tt123" or "tmdb:movie:603" (episodes are "tt123:1:2" and "tmdb:series:1399:1:2").
 * Other keys (local files, links) aren't in any list, so they don't matter here.
 */
fun filmKey(key: String): Boolean =
    if (key.startsWith("tmdb:")) Regex("tmdb:movie:\\d+").matches(key) else !(key.startsWith("tt") && ':' in key)

const val WATCHED_FRACTION = 0.9

/** Told when the user changes history by hand (e.g. the TV launcher's Watch Next row follows it). */
interface PlaybackListener {
    fun onEntryChanged(key: String, deleted: Boolean)
    fun onHistoryCleared()
}

class PlaybackRepository(private val dao: PlaybackDao, private val finishDao: FinishDao? = null, private val clock: () -> Long = System::currentTimeMillis) {
    var listener: PlaybackListener? = null
    /** Told when an item becomes finished (by playing to the end or by hand), e.g. to keep its keywords (Déjà vu). */
    var onFinished: ((key: String, title: String) -> Unit)? = null
    /** Told only when playback itself reaches the end (not marking by hand or an import), e.g. for the memory prompt. */
    var onPlayedToEnd: ((key: String) -> Unit)? = null
    val continueWatching = dao.continueWatching()
    val recent = dao.recent()
    /**
     * Film keys that count as watched: finished, marked by hand or from Trakt, or ever played to the end here (a
     * finished film started again is still watched). Marking a film not watched by hand forgets its finishes too.
     */
    val watchedFilms: Flow<Set<String>> = kotlinx.coroutines.flow.combine(dao.finishedFilms(), finishDao?.keys() ?: kotlinx.coroutines.flow.flowOf(emptyList())) { a, b ->
        (a + b).filterTo(HashSet()) { filmKey(it) }
    }
    suspend fun get(key: String) = dao.get(key)
    /** Removing a title from history removes its finishes too (Your Year in Film forgets it). */
    suspend fun remove(key: String) { dao.delete(key); finishDao?.delete(key); listener?.onEntryChanged(key, deleted = true) }
    suspend fun clear() { dao.clear(); finishDao?.clear(); listener?.onHistoryCleared() }
    /** Every real finish (played to the end on this device, or restored from a backup that had them). */
    suspend fun finishes(): List<Finish> = finishDao?.all().orEmpty()
    /** Finishes from a backup; one already here (same title, same moment) isn't added twice. */
    suspend fun importFinishes(list: List<Finish>) { if (list.isNotEmpty()) finishDao?.insertAll(list) }
    suspend fun oldestFinish(): Long? = finishDao?.oldest()
    suspend fun portable(): List<PlaybackEntry> = dao.portable()
    suspend fun finished(): List<PlaybackEntry> = dao.finished()
    suspend fun oldest(): Long? = dao.oldest()

    /** Restores an entry from a backup (without its stream address), keeping whichever copy changed last. */
    suspend fun import(entry: PlaybackEntry) {
        val old = dao.get(entry.key)
        if (old == null || old.updatedAt < entry.updatedAt) dao.upsert(entry.copy(uri = old?.uri ?: ""))
    }
    fun forShow(imdbId: String) = dao.forShow(imdbId)
    val episodes = dao.episodes()

    /** Marks an item watched (or not) by hand, keeping any real playback entry's link. */
    suspend fun setWatched(key: String, title: String, watched: Boolean) {
        val old = dao.get(key)
        if (!watched) {
            // "Not watched" by hand: its finishes go too (as removing it from history does), so nothing still
            // counts it as watched (One film tonight, Your Year in Film).
            finishDao?.delete(key)
            if (old == null) return
            if (old.uri.isEmpty()) dao.delete(key) else dao.upsert(old.copy(finished = false, positionMs = 0, updatedAt = System.currentTimeMillis()))
            listener?.onEntryChanged(key, deleted = old.uri.isEmpty())
            return
        }
        dao.upsert(
            (old ?: PlaybackEntry(key, "", title, "Marked watched", 0, 0, true, 0))
                .copy(finished = true, positionMs = 0, updatedAt = System.currentTimeMillis())
        )
        listener?.onEntryChanged(key, deleted = false)
        if (old?.finished != true) onFinished?.invoke(key, title)
    }

    /** Records progress. Only reaching 90% (where credits usually start) marks an item finished: opening it never does. */
    suspend fun save(key: String, uri: String, title: String, origin: String, positionMs: Long, durationMs: Long, ended: Boolean) {
        if (durationMs <= 0 && positionMs <= 0) return
        val finished = ended || (durationMs > 0 && positionMs >= durationMs * WATCHED_FRACTION)
        val wasFinished = finished && dao.get(key)?.finished == true
        val now = clock()
        dao.upsert(PlaybackEntry(key, uri, title, origin, if (finished) 0 else positionMs, durationMs, finished, now))
        if (finished && !wasFinished) {
            // Only here, where playback reached the end: marking by hand or a Trakt import never adds a finish.
            finishDao?.insert(Finish(key, now, title, (durationMs / 60_000).toInt()))
            onFinished?.invoke(key, title); onPlayedToEnd?.invoke(key)
        }
    }
}
