package com.dipash.app.core.player

/**
 * Whether Ask the Movie can run here, independent of the AI library, so the app also builds without it
 * (`-PnoAsk`: the version without Ask the Movie, which carries no ML Kit and sends Google nothing).
 */
object AskStatus {
    const val UNAVAILABLE = 0
    const val DOWNLOADABLE = 1
    const val DOWNLOADING = 2
    const val AVAILABLE = 3
}

/** The one-time model download, as the player sees it. */
sealed interface AskDownload {
    data object Completed : AskDownload
    data class Failed(val e: Throwable) : AskDownload
    data object Progress : AskDownload
}
