package com.dipash.app.core.player

/**
 * Start watchdog: when one-tap Play picked a stream and no picture has appeared after [LIMIT_MS] while the
 * player is still trying (not paused by the user, not playing), the app moves on once to the next best source
 * and says why. Hand-picked streams are never switched: the user chose that one. Same rule as iOS.
 */
object StartWatchdog {
    const val LIMIT_MS = 15_000L

    /**
     * True when the start should be given up on: no first frame yet, the user still wants it to play, and it
     * isn't stuck behind something the user is doing (a panel, picture-in-picture).
     */
    fun shouldSwitch(pictureUp: Boolean, wantsToPlay: Boolean, ready: Boolean, userBusy: Boolean): Boolean =
        !pictureUp && wantsToPlay && !ready && !userBusy

    /** The line the next stream opens with: "Comet took over 15 s to start · playing 1080p · WEB-DL · TorBox". */
    fun note(addon: String, next: String): String = "$addon took over ${LIMIT_MS / 1000} s to start · playing $next"
}
