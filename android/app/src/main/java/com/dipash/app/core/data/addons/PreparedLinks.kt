package com.dipash.app.core.data.addons

/**
 * Links made ready while a title page was open (Prepare links, always on, no setting): the playable debrid link of
 * the top [COUNT] ready-to-play torrents, by info hash (lowercase) and file index. Only torrents the service already
 * has (cached) are prepared, never an uncached one. Preparing can add the torrent to the user's TorBox or Real-Debrid
 * account before Play is tapped (that is how the service hands out a link); nothing is downloaded to the phone.
 * Debrid links last hours; 20 minutes is kept well inside that, and a link that is refused anyway goes through the
 * player's relink as usual.
 * Kept in memory only (one per process, held by [StreamPrefetch]); links are never logged or saved.
 */
class PreparedLinks(private val clock: () -> Long = System::currentTimeMillis) {
    private class Link(val url: String, val at: Long)

    private val links = HashMap<String, Link>()
    private val runs = HashMap<String, Long>()

    /** When a video last started playing, so a preparing run that began earlier stops. */
    @Volatile var lastPlayStart: Long = 0L
        private set

    fun now(): Long = clock()

    /** A fresh prepared link for this torrent file, or null. */
    fun get(infoHash: String, fileIdx: Int?, episode: Pair<Int, Int>? = null, video: String? = null): String? = synchronized(links) {
        links[key(infoHash, fileIdx, episode, video)]?.takeIf { clock() - it.at < LIFE_MS }?.url
    }

    fun put(infoHash: String, fileIdx: Int?, url: String, episode: Pair<Int, Int>? = null, video: String? = null): Unit = synchronized(links) {
        val now = clock()
        links.entries.removeAll { now - it.value.at >= LIFE_MS }
        links[key(infoHash, fileIdx, episode, video)] = Link(url, now)
    }

    /** Drops a prepared link (it was refused, so the relink must ask the service again). */
    fun forget(infoHash: String, fileIdx: Int?, episode: Pair<Int, Int>? = null, video: String? = null) { synchronized(links) { links.remove(key(infoHash, fileIdx, episode, video)) } }

    /** True once per video per 20 minutes: whether a preparing run may start now for [videoKey]. */
    fun claimRun(videoKey: String): Boolean = synchronized(runs) {
        val now = clock()
        val last = runs[videoKey]
        if (last != null && now - last < LIFE_MS) return false
        runs.entries.removeAll { now - it.value >= LIFE_MS }
        runs[videoKey] = now
        true
    }

    /** Called when a video starts playing. */
    fun notePlayStarted() { lastPlayStart = clock() }

    companion object {
        const val LIFE_MS = 20 * 60_000L
        /** How many of one-tap Play's top choices are prepared. */
        const val COUNT = 2
        /** Longest wait for the answers the choice would use before preparing. */
        const val WAIT_MS = 8_000L

        /**
         * "hash|fileIdx", hash lowercased; no file index is -1. For an episode, "|S2E5" is added: a season pack listed
         * without a file index holds every episode, so a link made for one episode must never play for another. The
         * title ([video]) is added too: a film collection listed without a file index holds several films, and the
         * link made for one must never play for another.
         */
        fun key(infoHash: String, fileIdx: Int?, episode: Pair<Int, Int>? = null, video: String? = null): String =
            "${infoHash.lowercase()}|${fileIdx ?: -1}" + (episode?.let { (s, e) -> "|S${s}E$e" } ?: "") +
                (video?.let { "|${it.substringBefore(':')}" } ?: "")
    }
}
