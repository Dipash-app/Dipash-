package com.dipash.app.core.data.home

import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.time.LocalDateTime

/**
 * One film tonight (Home): a single film, from the user's own lists when there is one, with the true reason it was
 * chosen. It stays the same all evening, a restart included; "Another" gives at most [Tonight.ANOTHER] others.
 */
data class TonightFilm(val title: Title, val reason: String, val anotherLeft: Int, val anotherLine: String = "Shows a different film.")

/** Why a film can be tonight's: each is a fact the app holds, never a guess. */
enum class TonightWhy(val line: String) {
    Watchlist("On your watchlist, and not watched yet."),
    Favourite("One of your favourites, and not watched here yet."),
    /** Nothing in the lists fits (a new user): a highly rated film from Home's own top-rated row. */
    TopRated("Highly rated on IMDb, and not watched yet."),
}

data class TonightCandidate(val title: Title, val why: TonightWhy)

/** The evening's choice as kept on this device: the film shown, and the few others "Another" can give. */
data class TonightSaved(val evening: Long, val current: TonightCandidate, val next: List<TonightCandidate>)

object Tonight {
    /** How many others "Another" can give in one evening. */
    const val ANOTHER = 3
    /** An evening runs until this hour of the next morning, so a film chosen at 11 pm is still tonight's at 1 am. */
    const val MORNING_HOUR = 5L

    fun evening(now: LocalDateTime): Long = now.minusHours(MORNING_HOUR).toLocalDate().toEpochDay()

    /**
     * Films that can be tonight's: films only, never ones finished, marked watched by hand or imported from Trakt
     * ([finished], by IMDb id). The watchlist first, then favourites; only when neither has one, Home's top-rated row.
     */
    fun candidates(watchlist: List<Title>, favourites: List<Title>, finished: Set<String>, topRated: List<Title>): List<TonightCandidate> {
        fun List<Title>.fit() = filter { it.type == TitleType.Movie && it.id !in finished }.distinctBy { it.id }
        val saved = watchlist.fit().map { TonightCandidate(it, TonightWhy.Watchlist) }
        val loved = favourites.fit().filter { f -> saved.none { it.title.id == f.id } }.map { TonightCandidate(it, TonightWhy.Favourite) }
        val own = saved + loved
        if (own.isNotEmpty()) return own
        val listed = (watchlist + favourites).mapTo(HashSet()) { it.id }
        return topRated.take(40).fit().filter { it.id !in listed }.map { TonightCandidate(it, TonightWhy.TopRated) }
    }

    /** Whether a kept choice is still true now (still in its list, still not watched). */
    fun stillTrue(c: TonightCandidate, watchlistIds: Set<String>, favouriteIds: Set<String>, finished: Set<String>): Boolean =
        c.title.id !in finished && when (c.why) {
            TonightWhy.Watchlist -> c.title.id in watchlistIds
            TonightWhy.Favourite -> c.title.id in favouriteIds
            TonightWhy.TopRated -> true
        }

    /**
     * Tonight's film. The evening's kept choice stays while it is still true; if it stopped being true (watched, or
     * taken off its list), the next kept one takes its place. A new evening, or nothing kept, chooses afresh from
     * [cands]: one film and up to [ANOTHER] others, in an order fixed by the evening.
     */
    fun choose(
        saved: TonightSaved?, cands: List<TonightCandidate>, evening: Long, ok: (TonightCandidate) -> Boolean,
        okNext: (TonightCandidate) -> Boolean = { true },
    ): TonightSaved? {
        if (saved != null && saved.evening == evening) {
            // The film shown stays while it's true (even once started); the others must also not have been started
            // since (okNext), so "Another" never offers a part-watched film and its count stays true.
            val others = saved.next.filter { ok(it) && okNext(it) }
            if (ok(saved.current)) return TonightSaved(evening, saved.current, others)
            if (others.isNotEmpty()) return TonightSaved(evening, others.first(), others.drop(1))
        }
        val fresh = cands.filter(ok).shuffled(kotlin.random.Random(evening)).take(1 + ANOTHER)
        return fresh.firstOrNull()?.let { TonightSaved(evening, it, fresh.drop(1)) }
    }

    /** "Another": the next kept film; null when none is left. */
    fun another(saved: TonightSaved): TonightSaved? = saved.next.firstOrNull()?.let { TonightSaved(saved.evening, it, saved.next.drop(1)) }

    /** What "Another" gives, said truly: from the lists, or (a new user) another highly rated film. */
    fun anotherLine(s: TonightSaved): String = when {
        s.next.isEmpty() -> "No others tonight."
        s.next.all { it.why == TonightWhy.TopRated } -> "Shows another highly rated film."
        s.next.none { it.why == TonightWhy.TopRated } -> "Shows another film from your lists."
        else -> "Shows a different film."
    }

    fun film(s: TonightSaved) = TonightFilm(s.current.title, s.current.why.line, s.next.size, anotherLine(s))
}

/** Keeps the evening's choice in one small file on this device (not in backups or sync: it's only tonight's). */
class TonightStore(private val file: File?) {
    private val json = Json { ignoreUnknownKeys = true }

    fun read(): TonightSaved? = runCatching {
        val f = file?.takeIf { it.exists() } ?: return null
        val o = json.parseToJsonElement(f.readText()) as JsonObject
        val evening = (o["evening"] as JsonPrimitive).longOrNull ?: return null
        fun cand(e: Any?): TonightCandidate? = (e as? JsonObject)?.let { c ->
            val why = (c["why"] as? JsonPrimitive)?.contentOrNull?.let { w -> TonightWhy.entries.firstOrNull { it.name == w } } ?: return@let null
            (c["title"] as? JsonObject)?.toTitle()?.let { TonightCandidate(it, why) }
        }
        TonightSaved(evening, cand(o["current"]) ?: return null, (o["next"] as? JsonArray).orEmpty().mapNotNull { cand(it) })
    }.getOrNull()

    fun write(s: TonightSaved) {
        val f = file ?: return
        runCatching {
            fun cand(c: TonightCandidate) = buildJsonObject { put("why", c.why.name); put("title", c.title.toJson()) }
            val text = buildJsonObject {
                put("evening", s.evening)
                put("current", cand(s.current))
                put("next", buildJsonArray { s.next.forEach { add(cand(it)) } })
            }.toString()
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(f)) { f.writeText(text); tmp.delete() }
        }
    }
}

private fun Title.toJson(): JsonObject = buildJsonObject {
    put("id", id); put("type", type.key); put("name", name)
    poster?.let { put("poster", it) }; background?.let { put("background", it) }; year?.let { put("year", it) }; rating?.let { put("rating", it) }
}

private fun JsonObject.toTitle(): Title? {
    fun s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    return Title(s("id") ?: return null, TitleType.from(s("type") ?: return null), s("name") ?: return null,
        poster = s("poster"), background = s("background"), year = s("year"), rating = (this["rating"] as? JsonPrimitive)?.doubleOrNull)
}
