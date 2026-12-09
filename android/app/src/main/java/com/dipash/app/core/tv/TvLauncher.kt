package com.dipash.app.core.tv

import android.view.KeyEvent
import com.dipash.app.core.data.playback.PlaybackEntry
import java.net.URLDecoder
import java.net.URLEncoder

/** What the TV home screen's "Watch Next" (Continue watching) row shows for one title. */
enum class WatchNextKind { Continue, Next }

/** The episode after one that was just finished, from the show's episode list. */
data class NextEpisode(val season: Int, val number: Int, val name: String?, val thumbnail: String?)

sealed interface WatchNextAction {
    /** Add or update the title's card. [programKey] is one per title (a show's episodes share one card). */
    data class Publish(
        val kind: WatchNextKind,
        val programKey: String,
        /** The playback entry (or, for [WatchNextKind.Next], the episode) the card stands for. */
        val entryKey: String,
        val title: String,
        val episodeTitle: String?,
        val season: Int?,
        val episode: Int?,
        val positionMs: Long,
        val durationMs: Long,
        val engagedAt: Long,
        val artwork: String?,
        /** 16:9 artwork (episode stills, backdrops) rather than a 2:3 poster. */
        val wideArtwork: Boolean,
        val link: String,
    ) : WatchNextAction

    data class Remove(val programKey: String) : WatchNextAction
    data object Keep : WatchNextAction
}

/**
 * When a saved playback position becomes, changes or loses a card in the TV launcher's Watch Next row.
 * Same threshold as the in-app Continue Watching row (more than 30 s in, not finished).
 */
object WatchNextRules {
    const val MIN_POSITION_MS = 30_000L
    private val EPISODE_LINE = Regex("^S\\d+ E\\d+$")

    /** One card per title: "tt123:1:2" (an episode) shares the show's card "tt123"; anything else is its own. */
    fun programKey(entryKey: String): String {
        val parts = entryKey.split(':')
        return if (parts.size == 3 && parts[0].matches(Regex("tt\\d{5,}")) && parts[1].toIntOrNull() != null && parts[2].toIntOrNull() != null) parts[0] else entryKey
    }

    /**
     * [storedEntryKey] is the entry the title's card currently stands for (null: no card).
     * - Part-way through (past 30 s): a Continue card that resumes it.
     * - A show's episode finished and a next episode is out: a Next card that opens the show.
     * - Finished otherwise (a film, or the last episode): the card goes.
     * - Opened but stopped in the first 30 s: the card goes only if it was for this same entry.
     */
    fun decide(entry: PlaybackEntry, next: NextEpisode?, storedEntryKey: String?): WatchNextAction {
        val programKey = programKey(entry.key)
        val episode = entry.episode
        if (entry.finished) {
            val imdb = entry.imdbId
            if (episode == null || imdb == null || next == null) return WatchNextAction.Remove(programKey)
            return WatchNextAction.Publish(
                kind = WatchNextKind.Next, programKey = programKey, entryKey = "$imdb:${next.season}:${next.number}",
                title = entry.displayName, episodeTitle = next.name?.takeIf { it.isNotBlank() },
                season = next.season, episode = next.number, positionMs = 0, durationMs = 0, engagedAt = entry.updatedAt,
                artwork = next.thumbnail ?: entry.artwork, wideArtwork = true, link = TvDeepLink.title("series", imdb),
            )
        }
        if (entry.uri.isNotEmpty() && entry.positionMs > MIN_POSITION_MS && entry.durationMs > entry.positionMs) {
            val wide = episode != null || entry.poster == null
            return WatchNextAction.Publish(
                kind = WatchNextKind.Continue, programKey = programKey, entryKey = entry.key,
                title = entry.displayName, episodeTitle = episodeName(entry.episodeLine),
                season = episode?.first, episode = episode?.second,
                positionMs = entry.positionMs, durationMs = entry.durationMs, engagedAt = entry.updatedAt,
                artwork = if (episode != null) entry.artwork else entry.poster, wideArtwork = wide, link = TvDeepLink.play(entry.key),
            )
        }
        return if (storedEntryKey == entry.key) WatchNextAction.Remove(programKey) else WatchNextAction.Keep
    }

    /** Taken off Continue Watching (or its history deleted): the card goes only if it stood for that entry. */
    fun removeOnDelete(deletedKey: String, storedEntryKey: String?): Boolean = storedEntryKey != null && storedEntryKey == deletedKey

    /** "S1 E2 · Pilot" → "Pilot"; "S1 E2" alone → null (the numbers are shown anyway); anything else as is. */
    fun episodeName(line: String?): String? {
        val l = line?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val head = l.substringBefore(" · ")
        if (!EPISODE_LINE.matches(head)) return l
        return l.substringAfter(" · ", "").trim().ifEmpty { null }
    }
}

/**
 * Links the TV launcher's cards open (always sent to MainActivity by class name, never through a browser):
 *  - dipash://play/<key>: resume a playback entry, only if it is in this device's history.
 *  - dipash://title/<movie|series>/<imdb id>: open a title's page (nothing plays until the user picks).
 */
object TvDeepLink {
    sealed interface Target {
        data class Resume(val key: String) : Target
        data class Title(val type: String, val id: String) : Target
    }

    private const val PLAY = "dipash://play/"
    private const val TITLE = "dipash://title/"
    private const val MAX_KEY = 2048
    private val IMDB = Regex("tt\\d{5,12}")

    fun play(key: String) = PLAY + encode(key)
    fun title(type: String, id: String) = "$TITLE$type/${encode(id)}"

    fun parse(link: String?): Target? {
        val l = link?.trim() ?: return null
        val lower = l.lowercase()
        return when {
            lower.startsWith(PLAY) -> {
                val raw = l.substring(PLAY.length).substringBefore('?').substringBefore('#')
                if (raw.isEmpty() || raw.length > MAX_KEY * 3) return null
                val key = decode(raw) ?: return null
                if (key.isBlank() || key.length > MAX_KEY || key.any { it.isISOControl() }) null else Target.Resume(key)
            }
            lower.startsWith(TITLE) -> {
                val parts = l.substring(TITLE.length).substringBefore('?').substringBefore('#').split('/')
                if (parts.size != 2) return null
                val type = parts[0].lowercase().takeIf { it == "movie" || it == "series" } ?: return null
                val id = decode(parts[1])?.takeIf { IMDB.matches(it) } ?: return null
                Target.Title(type, id)
            }
            else -> null
        }
    }

    private fun encode(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun decode(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrNull()
}

/** Voice search results and search text handed to the app from outside (the remote's mic, the system search). */
object VoiceSearch {
    const val MAX_QUERY = 100

    /** The recogniser's best guess, cleaned; null when it heard nothing usable. */
    fun best(results: List<String>?): String? = results.orEmpty().firstNotNullOfOrNull { clean(it) }

    /** Trimmed, single line, no control characters, at most [MAX_QUERY] characters; null when empty. */
    fun clean(query: String?): String? = query
        ?.map { if (it.isISOControl()) ' ' else it }?.joinToString("")
        ?.replace(Regex("\\s+"), " ")?.trim()?.take(MAX_QUERY)?.trim()
        ?.takeIf { it.isNotEmpty() }
}

/** Remote keys handled by the app outside the player. */
object TvRemote {
    /** The remote's dedicated search key (and a keyboard's) opens Search. */
    fun opensSearch(keyCode: Int) = keyCode == KeyEvent.KEYCODE_SEARCH
}
