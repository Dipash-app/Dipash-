package com.dipash.app.core.data.debrid

import kotlinx.coroutines.flow.StateFlow

/** A debrid account that can turn a torrent (by info hash) into a direct, streamable link. */
interface DebridService {
    val id: String
    val name: String
    val account: StateFlow<DebridAccount>
    val isConnected: Boolean get() = account.value is DebridAccount.Connected

    /**
     * [want]: the film being played, so a collection torrent listed without a file index or file name plays that film,
     * not the collection's largest file. Null for episodes and when unknown.
     */
    suspend fun resolveTorrent(
        infoHash: String,
        fileIdx: Int?,
        filename: String?,
        episode: Pair<Int, Int>?,
        want: com.dipash.app.feature.streams.StreamMatch.Expected? = null,
        onProgress: (ResolveProgress) -> Unit,
    ): String

    /** Which of these hashes are already cached, or null when the service can't say (Real-Debrid). */
    suspend fun cachedHashes(hashes: List<String>): Set<String>? = null
}

data class DebridFile(val id: Int, val path: String, val bytes: Long)

object DebridFiles {
    private val VIDEO = Regex("\\.(mkv|mp4|m4v|avi|mov|webm|ts|m2ts|wmv|mpg|mpeg)$", RegexOption.IGNORE_CASE)
    fun isVideo(path: String) = VIDEO.containsMatchIn(path)

    /**
     * Picks the file to stream: exact filename, then the add-on's 0-based file index (mapped to the service's
     * file id by [idForIndex]), then an SxxEyy / 1x05 match, then the largest video. For a film ([want]), that last
     * step skips files that are clearly another film (a collection's other parts); if every video is one, there is
     * nothing to play rather than the wrong film.
     */
    fun pick(
        files: List<DebridFile>, fileIdx: Int?, filename: String?, episode: Pair<Int, Int>?,
        want: com.dipash.app.feature.streams.StreamMatch.Expected? = null, idForIndex: (Int) -> Int,
    ): DebridFile? {
        val videos = files.filter { isVideo(it.path) }.ifEmpty { files }
        if (filename != null) videos.firstOrNull { it.path.substringAfterLast('/').equals(filename, ignoreCase = true) }?.let { return it }
        if (fileIdx != null) files.firstOrNull { it.id == idForIndex(fileIdx) }?.takeIf { isVideo(it.path) }?.let { return it }
        if (episode != null) {
            val (s, e) = episode
            val re = Regex("(?i)(s0*${s}[ ._-]*e0*${e}(?!\\d))|(\\b0*${s}x0*${e}(?!\\d))")
            videos.filter { re.containsMatchIn(it.path) }.maxByOrNull { it.bytes }?.let { return it }
        }
        if (want != null && want.movie && videos.size > 1) {
            val verdicts = videos.associateWith { com.dipash.app.feature.streams.StreamMatch.fileMismatch(it.path, want) }
            // Files naming this film first, then ones that can't be told; never one that is clearly another film.
            val words = Regex("[^a-z0-9]+")
            val title = want.name.lowercase().split(words).filter { it.length > 2 }.toSet()
            fun named(f: DebridFile) = f.path.substringAfterLast('/').lowercase().split(words).count { it in title }
            val fine = videos.filter { verdicts[it] == null }
            if (fine.isNotEmpty()) return fine.maxWith(compareBy<DebridFile>({ named(it) }, { it.bytes }))
            val unclear = videos.filter { verdicts[it] == "The title doesn't match" }
            return unclear.maxByOrNull { it.bytes }
        }
        return videos.maxByOrNull { it.bytes }
    }
}

/** The connected services, and which one to use when several are. */
class DebridRegistry(val services: List<DebridService>) {
    /** The preferred service if it is connected, otherwise the first connected one. */
    fun active(preferredId: String?): DebridService? =
        services.firstOrNull { it.id == preferredId && it.isConnected } ?: services.firstOrNull { it.isConnected }
    fun byId(id: String) = services.first { it.id == id }
}
