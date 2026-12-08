package com.dipash.app.core.player

import java.util.Calendar

/**
 * What the time right of the timeline shows; a tap moves to the next one and it's kept for every video.
 * Same three as iOS: time left, the whole length, or the clock time the video will end (at the current speed).
 */
enum class TimeLabel(val description: String) {
    Remaining("Time left. Tap for the total length"),
    Total("Total length. Tap for when it ends"),
    EndsAt("When it ends. Tap for time left");

    val next: TimeLabel get() = entries[(ordinal + 1) % entries.size]

    companion object {
        fun parse(s: String?) = entries.firstOrNull { it.name == s } ?: Remaining

        /** Milliseconds of real time until the end, at [speed]. */
        fun leftMs(positionMs: Long, durationMs: Long, speed: Float): Long =
            ((durationMs - positionMs).coerceAtLeast(0) / speed.coerceAtLeast(0.1f).toDouble()).toLong()

        /** "Ends 23:42" or "Ends 11:42 PM", following the phone's 12/24-hour setting. */
        fun endsAt(nowMs: Long, positionMs: Long, durationMs: Long, speed: Float, use24h: Boolean): String =
            "Ends " + clock(nowMs + leftMs(positionMs, durationMs, speed), use24h)

        /** "23:42" or "11:42 PM". */
        fun clock(atMs: Long, use24h: Boolean): String {
            val c = Calendar.getInstance().apply { timeInMillis = atMs }
            val h = c.get(Calendar.HOUR_OF_DAY); val m = c.get(Calendar.MINUTE)
            return if (use24h) "%02d:%02d".format(h, m)
            else "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, m, if (h < 12) "AM" else "PM")
        }
    }
}
