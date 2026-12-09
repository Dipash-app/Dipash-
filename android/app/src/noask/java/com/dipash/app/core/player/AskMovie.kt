package com.dipash.app.core.player

import com.dipash.app.core.player.DialogueIndex.Cue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.io.File

/**
 * The version without Ask the Movie (`-PnoAsk`): no ML Kit in the app, so nothing is sent to Google. The player
 * sees UNAVAILABLE and shows no Ask the Movie row; Find a line is unaffected.
 */
@Suppress("UNUSED_PARAMETER")
class AskMovie(cacheDir: File) {
    suspend fun status(): Int = AskStatus.UNAVAILABLE
    fun download(): Flow<AskDownload> = emptyFlow()
    suspend fun answer(videoKey: String, cues: List<Cue>, nowMs: Long, question: String, recentOnly: Boolean, onText: (String) -> Unit): String =
        throw UnsupportedOperationException("Ask the Movie isn't in this version")
    fun close() {}

    companion object {
        fun message(e: Throwable): String = "Ask the Movie isn't in this version."
    }
}
