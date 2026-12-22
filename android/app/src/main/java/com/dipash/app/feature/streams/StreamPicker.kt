package com.dipash.app.feature.streams

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.data.addons.StreamInfo

/**
 * Chooses a stream for one-tap Play, by default in this order (the owner's rule; the order and the rules
 * can be changed in Settings → Streaming → One-tap order, see [Rules]):
 *  1. TorBox, 1080p, 10 GB or less
 *  2. TorBox, 720p (10 GB or less)
 *  3. Real-Debrid, 1080p, 10 GB or less, not a WEB release (Real-Debrid blocks those)
 *  4. Real-Debrid, 720p, not WEB
 *  then the same for other services and plain links.
 * Never: anything over 10 GB; REMUX, 4K and WEB on Real-Debrid unless allowed in [Rules]; cam or telesync copies, Dolby Vision–only files on phones that can't
 * show them, YouTube or web links. When nothing fits, the source list opens so the user chooses.
 * A TorBox 1080p stream that is ready at once is taken the moment it arrives; anything lower waits for the
 * short wait in [StreamsViewModel.autoPlay], in case a better one is on its way.
 */
object StreamPicker {
    data class Choice(val stream: AddonStream, val info: StreamInfo, val instant: Boolean)

    const val MAX_GB = 10.0

    /** "4.2 GB" / "830 MB" → gigabytes. */
    fun sizeGb(size: String?): Double? {
        val m = Regex("([\\d.]+)\\s?(GB|MB)").find(size ?: return null) ?: return null
        val n = m.groupValues[1].toDoubleOrNull() ?: return null
        return if (m.groupValues[2] == "MB") n / 1024 else n
    }

    /** Real-Debrid refuses WEB releases. */
    fun blockedOnRealDebrid(info: StreamInfo) = info.source == "WEB-DL" || info.source == "WEBRip" || info.source == "WEB"

    /** Which service will serve this stream: its tag, or for a torrent, the service that resolves torrents. */
    fun serviceOf(s: AddonStream, info: StreamInfo, torrentService: String?): String? =
        info.debrid ?: if (s.infoHash != null) torrentService else null

    /** One step of the one-tap order: a service ("TB", "RD", "AD", "PM" or "ANY") at a quality ("1080p", "720p", "2160p"). */
    data class Step(val service: String, val quality: String) {
        val code: String get() = "$service:$quality"
        val label: String get() = "${serviceName(service)} ${qualityName(quality)}"

        companion object {
            val SERVICES = listOf("TB", "RD", "AD", "PM", "ANY")
            val QUALITIES = listOf("1080p", "720p", "2160p")
            fun parse(code: String): Step? {
                val p = code.trim().split(':')
                return if (p.size == 2 && p[0] in SERVICES && p[1] in QUALITIES) Step(p[0], p[1]) else null
            }
            fun serviceName(s: String) = when (s) { "TB" -> "TorBox"; "RD" -> "Real-Debrid"; "AD" -> "AllDebrid"; "PM" -> "Premiumize"; else -> "Any source" }
            fun qualityName(q: String) = if (q == "2160p") "4K" else q
        }
    }

    /** The owner's order: TorBox 1080p, TorBox 720p, Real-Debrid 1080p, Real-Debrid 720p. */
    val DEFAULT_ORDER = listOf(Step("TB", "1080p"), Step("TB", "720p"), Step("RD", "1080p"), Step("RD", "720p"))

    /** The user's one-tap settings (Settings → Streaming → One-tap order). The defaults are the owner's rule above. */
    data class Rules(
        val order: List<Step> = DEFAULT_ORDER,
        val allowRemux: Boolean = false,
        val allow4K: Boolean = false,
        val webOnRealDebrid: Boolean = false,
        /** Stream filters (Settings → Streaming); words match the release text without [title]'s own words. */
        val filter: StreamFilter = StreamFilter(),
        val title: String? = null,
    )

    /** Reads a saved order, dropping unknown or repeated steps; an empty result means the default order. */
    fun parseOrder(codes: List<String>): List<Step> = codes.mapNotNull(Step::parse).distinct().ifEmpty { DEFAULT_ORDER }

    /** The rules saved in Settings. */
    fun rules(s: com.dipash.app.core.data.settings.AppSettings, title: String? = null) =
        Rules(parseOrder(s.oneTapOrder.split(',')), s.oneTapRemux, s.oneTap4K, s.oneTapWebOnRd, s.streamFilter, title)

    /** The service that resolves torrents ("TorBox", from DebridService.name) as a stream tag ("TB"). */
    fun serviceTag(debridName: String?): String? = when (debridName) {
        "TorBox" -> "TB"; "Real-Debrid" -> "RD"; "AllDebrid" -> "AD"; "Premiumize" -> "PM"; else -> null
    }

    /**
     * Place in the order (lower is better), or null if one-tap Play must not pick it. The first step that matches
     * gives the rank; anything else that passes the rules comes after every step (1080p before 720p before 4K).
     * With the default rules: TorBox 1080p 0, TorBox 720p 1, Real-Debrid 1080p 2, Real-Debrid 720p 3, others 4 and 5.
     */
    fun rank(info: StreamInfo, service: String?, rules: Rules = Rules(), ignoreLimits: Boolean = false, gb: Double? = sizeGb(info.size)): Int? {
        if (info.source == "REMUX" && !rules.allowRemux && !ignoreLimits) return null
        if (gb != null && gb > MAX_GB && !ignoreLimits) return null
        val res = when (info.resolution) {
            "1080p" -> 0
            "720p" -> 1
            "2160p" -> if (rules.allow4K || ignoreLimits) 2 else return null
            else -> return null
        }
        // Real-Debrid refuses many WEB releases: skipped there unless the user allows them.
        if (service == "RD" && blockedOnRealDebrid(info) && !rules.webOnRealDebrid) return null
        val i = rules.order.indexOfFirst { it.quality == info.resolution && (it.service == "ANY" || it.service == service) }
        return if (i >= 0) i else rules.order.size + res
    }

    /**
     * Why one-tap Play found nothing to play, for the line above the source list (null: say nothing). Clearly wrong
     * films ([StreamMatch]) are left out first; if the right title's files are all over 10 GB, 4K or REMUX (one-tap's
     * limits), it says so instead of starting a doubtful file (owner: Chamber of Secrets had only 4K REMUX files, and
     * a smaller Sorcerer's Stone file played).
     */
    fun whyNothing(groups: List<AddonStreams>, match: StreamMatch.Expected, hasStreamAddons: Boolean, debridConnected: Boolean, rules: Rules): String? {
        val what = if (match.movie) "film" else "episode"
        val right = StreamMatch.screen(groups, match)
        fun playable(s: com.dipash.app.core.data.addons.AddonStream) =
            !s.isAction && s.ytId == null && s.externalUrl == null && s.info().source != "CAM" && s.info().source != "TS"
        val files = right.flatMap { it.streams }.filter(::playable)
        return when {
            !hasStreamAddons -> null
            groups.all { it.streams.isEmpty() } -> "No streams were found for this title."
            StreamMatch.onlyOtherTitles(groups, match) ->
                "Every file found looks like another title (marked “Probably another title”), so nothing played. Pick one only if you're sure."
            !debridConnected && groups.any { g -> g.streams.any { it.infoHash != null } } -> "These streams need a debrid account. Connect one in Settings → Streaming."
            !rules.filter.isEmpty && files.isNotEmpty() && files.all { rules.filter.hides(it, rules.title) != null } ->
                "Your stream filters hide every file for this $what, so nothing played. Show them below, or change them in Settings → Streaming."
            files.isNotEmpty() && files.none { rank(it.info(), it.info().debrid, rules) != null } &&
                files.any { rank(it.info(), it.info().debrid, rules, ignoreLimits = true) != null } ->
                "Only large files found for this $what (over 10 GB, 4K or REMUX), so nothing played. Pick one below."
            else -> "No TorBox or Real-Debrid stream in 1080p or 720p under 10 GB. Pick one from the list."
        }
    }

    private class Candidate(val choice: Choice, val englishOk: Boolean, val rank: Int, val sizeKnown: Boolean, val index: Int, val same: Boolean, val prefer: Int = 0, val packSize: Boolean = false)

    private fun candidates(groups: List<AddonStreams>, cached: Set<String>?, debridConnected: Boolean, dv: Boolean, torrentService: String?, rules: Rules, like: BingeMatch.Like?): List<Candidate> =
        // An add-on that marks its ready links (⚡, +) leaves unmarked ones not ready: those would play the add-on's
        // "not found" or "downloading" clip instead of the film (owner: "requested stream not found" on one-tap Play).
        groups.flatMap { g -> val marks = g.streams.any { it.url != null && it.info().cached }; g.streams.map { it to marks } }
            .withIndex().mapNotNull { (index, pair) ->
            val (s, marksReady) = pair
            if (s.isAction || s.ytId != null || s.externalUrl != null) return@mapNotNull null
            val info = s.info()
            if (info.source == "CAM" || info.source == "TS") return@mapNotNull null
            if (info.dvOnly && !dv) return@mapNotNull null
            if (rules.filter.hides(s, rules.title) != null) return@mapNotNull null
            // A season pack's size over 10 GB may be the whole pack's, not the episode's: then the size counts as
            // unknown, so the limit doesn't skip the episode, but it comes after files known to be within the limit and
            // is never taken at once. A pack-listed size within 10 GB is an upper bound, so the file is within it too.
            val packSize = StreamFilter.over(s, MAX_GB) == null && info.size != null
            val gb = if (packSize) null else (s.videoSize?.let { it / 1_073_741_824.0 } ?: sizeGb(info.size))
            val rank = rank(info, serviceOf(s, info, torrentService), rules, gb = gb) ?: return@mapNotNull null
            val instant = when {
                s.url != null -> info.debrid == null || info.cached || (!hasUncachedHint(s) && !marksReady)
                s.infoHash != null && debridConnected -> cached?.contains(s.infoHash.lowercase()) == true
                else -> return@mapNotNull null
            }
            // A torrent the service can't report on (Real-Debrid, AllDebrid) is only used as a last resort.
            val unknown = s.url == null && cached == null && debridConnected
            if (!instant && !unknown) return@mapNotNull null
            val prefer = rules.filter.preferRank(s, rules.title)
            // A stream with a word the user put first (Hindi) needn't be English as well.
            val englishOk = info.languages.isEmpty() || "en" in info.languages || info.multiAudio ||
                (rules.filter.prefer.isNotEmpty() && prefer < rules.filter.prefer.size)
            Candidate(Choice(s, info, instant), englishOk, rank, gb != null, index, BingeMatch.same(s, like), prefer, packSize)
        }

    /**
     * Taken straight away: the first step of the order (TorBox 1080p by default), ready at once, English.
     * [like]: the release of the show's last episode ([BingeMatch]); among equals, the same release comes first.
     */
    fun ideal(groups: List<AddonStreams>, cached: Set<String>?, debridConnected: Boolean, dv: Boolean, torrentService: String? = null, rules: Rules = Rules(), like: BingeMatch.Like? = null): Choice? =
        candidates(groups, cached, debridConnected, dv, torrentService, rules, like)
            .filter { it.choice.instant && it.rank == 0 && it.englishOk && it.prefer == 0 && !it.packSize }
            .minWithOrNull(compareBy({ if (it.same) 0 else 1 }, { if (it.sizeKnown) 0 else 1 }, { it.index }))?.choice

    /**
     * Best of what has arrived, once the short wait is over: ready-at-once first, English first, then the
     * order above; within a step, the same release as the show's last episode ([like]) first, then streams with a
     * known size, then the add-ons' own order.
     */
    fun best(groups: List<AddonStreams>, cached: Set<String>?, debridConnected: Boolean, dv: Boolean, torrentService: String? = null, rules: Rules = Rules(), like: BingeMatch.Like? = null): Choice? =
        top(1, groups, cached, debridConnected, dv, torrentService, rules, like).firstOrNull()

    /** The first [n] choices in exactly the order [best] uses (for Prepare links); the first is [best]'s. */
    fun top(n: Int, groups: List<AddonStreams>, cached: Set<String>?, debridConnected: Boolean, dv: Boolean, torrentService: String? = null, rules: Rules = Rules(), like: BingeMatch.Like? = null): List<Choice> =
        if (n <= 0) emptyList()
        else candidates(groups, cached, debridConnected, dv, torrentService, rules, like).sortedWith(BEST_ORDER).take(n).map { it.choice }

    private val BEST_ORDER = compareBy<Candidate>({ if (it.choice.instant) 0 else 1 }, { it.prefer }, { if (it.englishOk) 0 else 1 }, { if (it.packSize) 1 else 0 }, { it.rank }, { if (it.same) 0 else 1 }, { if (it.sizeKnown) 0 else 1 }, { it.index })

    /** Debrid links from add-ons that say the file still has to be downloaded. */
    private fun hasUncachedHint(s: AddonStream): Boolean {
        val t = "${s.name} ${s.description}".lowercase()
        if ("uncached" in t || "not cached" in t || "⏳" in t || "⬇" in t) return true
        return "download" in t && "⚡" !in t && "instant" !in t && "cached" !in t
    }

    /**
     * Playback info's "Chosen" line, to compare devices when one plays something the other doesn't:
     * "Chosen by Dipash · Comet · link marked ready · [TB⚡] Comet 1080p" or "Picked by you · Torrentio · torrent through the service · …".
     */
    fun why(s: AddonStream, oneTap: Boolean): String {
        val info = s.info()
        val kind = when {
            s.url == null -> "torrent through the service"
            info.debrid == null -> "direct link"
            info.cached -> "link marked ready"
            else -> "link not marked ready"
        }
        val label = s.name?.lineSequence()?.map { it.trim() }?.filter { it.isNotEmpty() }?.joinToString(" ")?.take(60)
        return listOfNotNull(if (oneTap) "Chosen by Dipash" else "Picked by you", s.addonName, kind, label).joinToString(" · ")
    }

    /** "1080p · WEB-DL · 4.2 GB · TorBox", shown in the player so it's always clear what is playing. */
    fun describe(c: Choice): String = describe(c.info, c.stream.addonName)

    fun describe(info: StreamInfo, addonName: String): String = listOfNotNull(
        info.resolution?.let { if (it == "2160p") "4K" else it },
        info.source, info.size,
        info.debrid?.let { StreamInfo.debridName(it) } ?: addonName,
    ).joinToString(" · ")
}
