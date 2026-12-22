package com.dipash.app.core.player

/**
 * An added subtitle (online or a picked file), shown by Dipash itself over the picture instead of being handed to the
 * player: handing it over means reloading the video, which on large files is a long wait every time one is picked
 * (owner complaint about buffering). The lines are read once; [at] gives the lines on screen at a moment.
 */
class SideSubtitles(cues: List<DialogueIndex.Cue>, val label: String, val lang: String?) {
    val cues: List<DialogueIndex.Cue> = cues.filter { it.endMs > it.startMs && it.text.isNotBlank() }.sortedBy { it.startMs }
    private val longest = this.cues.maxOfOrNull { it.endMs - it.startMs } ?: 0L

    /** The lines showing at [posMs] (the subtitle's own time, timing shift already taken off), in file order. */
    fun at(posMs: Long): List<DialogueIndex.Cue> {
        if (cues.isEmpty()) return emptyList()
        // Last line starting at or before the moment; earlier ones can still be on screen only within the longest line.
        var lo = 0; var hi = cues.size - 1; var last = -1
        while (lo <= hi) { val mid = (lo + hi) ushr 1; if (cues[mid].startMs <= posMs) { last = mid; lo = mid + 1 } else hi = mid - 1 }
        if (last < 0) return emptyList()
        val out = ArrayList<DialogueIndex.Cue>(2)
        var i = last
        while (i >= 0 && posMs - cues[i].startMs <= longest) { if (posMs < cues[i].endMs) out += cues[i]; i-- }
        return out.asReversed()
    }
}
