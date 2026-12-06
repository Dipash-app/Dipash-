package com.dipash.app.core.player

import java.util.Locale

/**
 * Where the wait went when a video started, shown in Playback info and the stats overlay: finding a stream
 * (add-on answers), getting a playable link (the debrid service), and the player opening the video until the
 * first frame. Same wording as iOS (`StartTiming`). Times are in seconds.
 */
data class StartTiming(
    /** From the tap until a stream was chosen. About 0 when the answers were already in (prefetch); 0 when hand-picked. */
    val streams: Double? = null,
    /** From the choice until there was a link to play (a torrent resolved through the debrid service). */
    val link: Double? = null,
    /** From the player opening the link until the first frame was shown. */
    val video: Double? = null,
    /** Each add-on's answer time for this video, slowest first. */
    val addons: List<AddonTime> = emptyList(),
) {
    data class AddonTime(val name: String, val seconds: Double, val failed: Boolean)

    val total: Double?
        get() = listOfNotNull(streams, link, video).takeIf { it.isNotEmpty() }?.sum()

    /** "Streams 2.6 s · Link 1.1 s · Video 3.4 s · Total 7.1 s" */
    val line: String
        get() {
            val parts = mutableListOf<String>()
            streams?.let { parts += "Streams ${secs(it)}" }
            link?.let { parts += "Link ${secs(it)}" }
            parts += "Video ${video?.let(::secs) ?: "…"}"
            val t = total
            if (t != null && video != null) parts += "Total ${secs(t)}"
            return parts.joinToString(" · ")
        }

    /** The step that took longest, in words, when the start was slow (over 5 s). */
    val slowest: String?
        get() {
            val t = total ?: return null
            if (t <= SLOW_S || video == null) return null
            val steps = listOf(
                FINDING to (streams ?: 0.0),
                "getting the link from the debrid service" to (link ?: 0.0),
                "the player opening the video" to (video ?: 0.0),
            )
            val top = steps.maxByOrNull { it.second } ?: return null
            if (top.second <= 0) return null
            var s = "Most of the wait: ${top.first} (${secs(top.second)})"
            val a = addons.firstOrNull()
            if (top.first == FINDING && a != null) s += "; slowest add-on ${a.name} ${secs(a.seconds)}${if (a.failed) ", no answer" else ""}"
            return s
        }

    /** Add-on answer times, slowest first: "Torrentio 4.2 s, Comet 1.0 s ✕" (✕: no answer). */
    val addonLine: String?
        get() = addons.takeIf { it.isNotEmpty() }?.take(4)?.joinToString(", ") { "${it.name} ${secs(it.seconds)}${if (it.failed) " ✕" else ""}" }

    /** For passing to the player: one line, add-on names URL-encoded. */
    fun encode(): String = buildString {
        append(num(streams)).append(';').append(num(link)).append(';').append(num(video))
        addons.forEach { a -> append(';').append(java.net.URLEncoder.encode(a.name, "UTF-8")).append('|').append(a.seconds).append('|').append(if (a.failed) 1 else 0) }
    }

    companion object {
        const val SLOW_S = 5.0
        private const val FINDING = "finding a stream"

        fun secs(s: Double): String = String.format(Locale.US, "%.1f s", maxOf(0.0, s))

        /** Milliseconds to seconds. */
        fun seconds(ms: Long): Double = maxOf(0L, ms) / 1000.0

        /** Add-on answer times (name to milliseconds and whether it failed), slowest first. */
        fun sortedAddons(times: Map<String, Pair<Long, Boolean>>): List<AddonTime> =
            times.map { (name, v) -> AddonTime(name, seconds(v.first), v.second) }.sortedByDescending { it.seconds }

        private fun num(d: Double?) = d?.toString() ?: ""

        fun decode(s: String?): StartTiming? {
            if (s.isNullOrEmpty()) return null
            val parts = s.split(';')
            if (parts.size < 3) return null
            val addons = parts.drop(3).mapNotNull { p ->
                val f = p.split('|')
                if (f.size != 3) return@mapNotNull null
                val name = runCatching { java.net.URLDecoder.decode(f[0], "UTF-8") }.getOrDefault(f[0])
                AddonTime(name, f[1].toDoubleOrNull() ?: return@mapNotNull null, f[2] == "1")
            }
            return StartTiming(parts[0].toDoubleOrNull(), parts[1].toDoubleOrNull(), parts[2].toDoubleOrNull(), addons)
        }
    }
}
