package com.dipash.app.core.design.components

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.dipash.app.core.model.Title
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Gentle artwork prefetch: a few covers at a time, so covers on screen are never stuck behind covers off screen.
 * Each prefetch asks for the same sized address the cards use (so the disk copy is reused), skips the memory
 * cache and decodes tiny, which keeps it cheap on battery.
 */
object ArtworkPrefetch {
    const val PARALLEL = 3
    /** Covers beyond the last visible one to fetch ahead. */
    const val AHEAD = 12

    /**
     * Home's prefetch: for each row, the covers just past what its cards are already loading. Rows on screen skip
     * their first [visiblePerRow] covers (the cards fetch those themselves; asking twice downloaded them twice);
     * rows not on screen yet start from their first cover.
     */
    fun homePosters(rows: List<Pair<String, List<Title>>>, onScreen: Set<String>, visiblePerRow: Int, ahead: Int = 6): List<String> =
        rows.flatMap { (key, items) -> nextPosters(items, if (key in onScreen) visiblePerRow - 1 else -1, ahead) }.distinct()

    /** The next covers after [lastVisible], in order, sized like the cards. */
    fun nextPosters(items: List<Title>, lastVisible: Int, ahead: Int = AHEAD): List<String> =
        items.drop((lastVisible + 1).coerceAtLeast(0)).take(ahead).mapNotNull { ImageUrls.sized(it.poster, ImageUrls.POSTER) }.distinct()

    suspend fun fetch(context: Context, urls: List<String>) {
        if (urls.isEmpty()) return
        val loader = SingletonImageLoader.get(context)
        val gate = Semaphore(PARALLEL)
        coroutineScope {
            urls.map { url ->
                async {
                    gate.withPermit {
                        loader.execute(
                            ImageRequest.Builder(context).data(url)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .size(64, 96)
                                .build()
                        )
                    }
                }
            }.awaitAll()
        }
    }
}

/**
 * When Cinemeta's image server has no cover for a title, another source can supply one (TMDB, with the user's key).
 * Set by the app; null means no fallback.
 */
object ArtworkFallback {
    @Volatile var resolver: (suspend (imdbId: String, kind: String) -> String?)? = null
    private val metahub = Regex("""https://images\.metahub\.space/(poster|background)/\w+/(tt\d+)/img""")

    /** (imdbId, "poster"/"background") for Cinemeta artwork addresses. */
    fun parse(url: String?): Pair<String, String>? = url?.let { metahub.matchEntire(it) }?.let { it.groupValues[2] to it.groupValues[1] }

    suspend fun alternative(url: String?): String? {
        val (id, kind) = parse(url) ?: return null
        return runCatching { resolver?.invoke(id, kind) }.getOrNull()
    }

    /** Wait before retry [attempt] (0-based): 1.5 s, 3 s, 6 s, 12 s, then 15 s. */
    fun backoffMs(attempt: Int): Long = (1500L shl attempt.coerceAtMost(4)).coerceAtMost(15_000L)

    /** Retries of one cover while it stays on screen; it is tried again when it next appears. */
    const val MAX_RETRIES = 4

    /**
     * The wait before retry [attempt] after a failure, or null to stop. A 404 or 410 means the host has no such
     * picture, so asking again only spends battery and data (the TMDB fallback has already been asked by then).
     */
    fun nextRetryMs(attempt: Int, httpCode: Int?): Long? = when {
        httpCode == 404 || httpCode == 410 -> null
        attempt >= MAX_RETRIES -> null
        else -> backoffMs(attempt)
    }

    /** The HTTP status of a failed image load, when the host answered at all. */
    fun httpCode(error: Throwable?): Int? = (error as? coil3.network.HttpException)?.response?.code
}

/**
 * Which pictures are being loaded on screen right now, and how many have arrived. The page glow waits for the
 * banner picture it shares instead of downloading it a second time, and the prefetch starts once the first
 * covers are in.
 */
object ArtworkLoaded {
    private val inFlight = HashMap<String, kotlinx.coroutines.CompletableDeferred<Unit>>()
    private val _arrived = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Pictures shown so far in this process. */
    val arrived: kotlinx.coroutines.flow.StateFlow<Int> = _arrived

    @Synchronized fun started(url: String) { inFlight.getOrPut(url) { kotlinx.coroutines.CompletableDeferred() } }

    /** The picture was shown, failed or left the screen: whoever waits on it goes ahead. */
    @Synchronized fun finished(url: String, shown: Boolean) {
        inFlight.remove(url)?.complete(Unit)
        if (shown) _arrived.value++
    }

    /** Waits (up to [timeoutMs]) for a picture being loaded on screen; returns at once when none is. */
    suspend fun await(url: String, timeoutMs: Long) {
        val pending = synchronized(this) { inFlight[url] } ?: return
        kotlinx.coroutines.withTimeoutOrNull(timeoutMs) { pending.await() }
    }

    /** Waits until [count] more pictures have arrived, or [timeoutMs] passes. */
    suspend fun awaitArrivals(count: Int, timeoutMs: Long) {
        val start = _arrived.value
        kotlinx.coroutines.withTimeoutOrNull(timeoutMs) { _arrived.first { it >= start + count } }
    }
}
