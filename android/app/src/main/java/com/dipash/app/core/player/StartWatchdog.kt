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

    /**
     * A clip instead of the film: some add-ons answer a link they can't serve with a few seconds of video saying so
     * ("requested stream not found", "downloading…"). Under a minute, when a film or episode is expected (or its
     * length isn't known), counts as a failed source.
     */
    fun isPlaceholder(durationMs: Long, expectedMs: Long): Boolean =
        durationMs in 1 until PLACEHOLDER_MS && (expectedMs <= 0 || expectedMs >= 5 * 60_000L)

    const val PLACEHOLDER_MS = 60_000L

    /** The line the next stream opens with after a clip: "Comet sent a short "not available" clip · playing 1080p · …". */
    fun placeholderNote(addon: String, next: String): String = "$addon sent a short \"not available\" clip instead of the video · playing $next"

    /** The line the next stream opens with: "Comet took over 15 s to start · playing 1080p · WEB-DL · TorBox". */
    fun note(addon: String, next: String): String = "$addon took over ${LIMIT_MS / 1000} s to start · playing $next"
}
