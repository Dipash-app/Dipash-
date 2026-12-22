package com.dipash.app.feature.streams

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.data.addons.StreamInfo

/**
 * "Smaller file" in the player: lighter files of the same film or episode that are ready to play now, for a slow
 * connection. Never another title ([StreamMatch]), never what the stream filters hide, the same audio language first,
 * and only files clearly smaller (at least a quarter) than the one playing, whose size is known. The user chooses;
 * nothing switches by itself. The app leaves an [Offer] here when a stream starts; the player reads it.
 */
object LighterFile {
    data class Option(val stream: AddonStream, val info: StreamInfo, val gb: Double, val sameLanguage: Boolean) {
        /** "720p · 1.4 GB": what the user compares first. */
        fun label(): String = listOfNotNull(info.resolution, "%.1f GB".format(gb)).joinToString(" · ")
        /** "WEB · TorBox": the rest. */
        fun detail(): String = listOfNotNull(info.source, stream.addonName.takeIf { it.isNotBlank() }).joinToString(" · ")
    }

    /** A playable link for a chosen option. */
    data class Link(val uri: String, val headers: Map<String, String>, val release: String?, val origin: String, val note: String, val subtitles: List<Pair<String, String?>>)

    class Offer(
        val videoId: String,
        val current: AddonStream,
        val currentGb: Double?,
        val options: List<Option>,
        /** Gets the chosen option's link (a debrid link for a torrent); throws with a reason when it can't. */
        val resolve: suspend (AddonStream) -> Link,
    ) {
        val currentLabel: String get() = listOfNotNull(current.info().resolution, currentGb?.let { "%.1f GB".format(it) }).joinToString(" · ")

        /** After switching to [chosen]: what's lighter than it now, the file left behind included if it qualifies. */
        fun after(chosen: Option): Offer = Offer(videoId, chosen.stream, chosen.gb, options.filter { it.gb <= chosen.gb * RATIO && it.stream != chosen.stream }, resolve)
    }

    /** At least this much smaller (by size) to count as lighter. */
    const val RATIO = 0.75
    const val MAX_OPTIONS = 3
    private val TITLE_STOP = setOf("the", "a", "an", "of", "and")

    @Volatile var offer: Offer? = null

    /** The offer for [videoId], if one is waiting. */
    fun offerFor(videoId: String): Offer? = offer?.takeIf { it.videoId == videoId && it.options.isNotEmpty() }

    /**
     * Lighter files for [current], best first: same language, then the largest of the lighter ones (the least loss of
     * quality). [ready]: the picker's ready-now candidates for this title (already screened, filtered and in order).
     */
    fun options(current: AddonStream, ready: List<StreamPicker.Choice>): List<Option> {
        val now = StreamPicker.sizeGb(current.info().size) ?: return emptyList()
        val langs = current.info().languages
        fun sameLanguage(i: StreamInfo) = (langs.isEmpty() && (i.languages.isEmpty() || "en" in i.languages)) ||
            langs.any { it in i.languages } || (i.multiAudio && langs.isNotEmpty())
        return ready.asSequence()
            .filter { it.instant && !same(it.stream, current) && it.stream.headers == current.headers }
            .mapNotNull { c -> StreamPicker.sizeGb(c.info.size)?.takeIf { it <= now * RATIO && it >= 0.2 }?.let { Option(c.stream, c.info, it, sameLanguage(c.info)) } }
            .distinctBy { it.stream.infoHash?.let { h -> "$h:${it.stream.fileIdx}" } ?: it.stream.url }
            .sortedWith(compareBy({ if (it.sameLanguage) 0 else 1 }, { -it.gb }))
            .take(MAX_OPTIONS)
            .toList()
    }

    /** The ready, right-title candidates the picker would use, with no order or quality limits beyond the user's filters. */
    fun ready(groups: List<AddonStreams>, match: StreamMatch.Expected, cached: Set<String>?, debridConnected: Boolean, dv: Boolean, torrentService: String?, rules: StreamPicker.Rules): List<StreamPicker.Choice> {
        // Stricter than the source list: switching mid-film, a file must name the title itself, so an unnamed file or
        // another film is never offered.
        val title = StreamFilter.words(match.name).filter { it !in TITLE_STOP }.ifEmpty { StreamFilter.words(match.name) }
        fun namesTitle(st: AddonStream): Boolean {
            val w = StreamFilter.words(listOfNotNull(st.name, st.description, st.filename).joinToString(" ")).toSet()
            return title.isNotEmpty() && title.all { it in w }
        }
        val right = StreamMatch.screen(groups, match).map { g -> g.copy(streams = g.streams.filter { StreamMatch.mismatch(it, match) == null && namesTitle(it) }) }
        // Smaller files only: 4K and REMUX are never lighter, and the 10 GB limit doesn't matter here.
        return StreamPicker.top(200, right, cached, debridConnected, dv, torrentService, rules.copy(allowRemux = false, allow4K = false))
    }

    private fun same(a: AddonStream, b: AddonStream) =
        a == b || (a.infoHash != null && a.infoHash.equals(b.infoHash, ignoreCase = true) && a.fileIdx == b.fileIdx) || (a.url != null && a.url == b.url)

    /**
     * Re-buffering often enough to offer a smaller file: [stalls] times (after the video had started, not after a
     * seek) within [windowMs].
     */
    class StallCounter(private val stalls: Int = 3, private val windowMs: Long = 120_000) {
        private val times = ArrayDeque<Long>()
        var offered = false; private set
        /** Records a stall at [now]; true once, when it's time to offer. */
        fun stall(now: Long): Boolean {
            times.addLast(now)
            while (times.isNotEmpty() && now - times.first() > windowMs) times.removeFirst()
            if (!offered && times.size >= stalls) { offered = true; return true }
            return false
        }
        fun reset() { times.clear(); offered = false }
    }
}
