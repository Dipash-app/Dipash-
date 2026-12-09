package com.dipash.app.core.tv

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import androidx.tvprovider.media.tv.PreviewChannelHelper
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import com.dipash.app.MainActivity
import com.dipash.app.core.data.metadata.MetadataProvider
import com.dipash.app.core.data.playback.NextUp
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The Android TV / Google TV home screen's "Watch Next" (Continue watching) row: one card per title, written when the
 * player saves progress on pause, stop or exit (not on its 15-second ticks), and removed when the title is finished
 * or taken off Continue Watching. Only on a TV whose launcher has the TV provider: Fire TV has none and this does
 * nothing there. Every provider call is off the main thread and may fail without affecting the app.
 * Apps may write their own Watch Next programs without any permission.
 */
class WatchNext(
    context: Context,
    private val scope: CoroutineScope,
    private val playback: () -> PlaybackRepository,
    private val metadata: () -> MetadataProvider,
) {
    private val context = context.applicationContext
    private val prefs by lazy { this.context.getSharedPreferences("watch_next", Context.MODE_PRIVATE) }
    private val lock = Mutex()
    private val lastWritten = HashMap<String, WatchNextAction.Publish>()

    val enabled: Boolean by lazy { runCatching { isTv(this.context) && hasProvider(this.context) }.getOrDefault(false) }

    /** After the player saved this entry's position (pause, stop, leaving the player, the end). */
    fun onProgressSaved(key: String) {
        if (!enabled) return
        scope.launch(Dispatchers.IO) { runCatching { lock.withLock { publish(key) } } }
    }

    /**
     * The entry was deleted (Continue Watching → Remove) or marked watched/unwatched by hand. Marking by hand (also
     * in bulk, from Trakt or a backup) only updates or removes a card that is already there; it never adds one.
     */
    fun onEntryChanged(key: String, deleted: Boolean) {
        if (!enabled) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                lock.withLock {
                    if (deleted) {
                        val programKey = WatchNextRules.programKey(key)
                        if (WatchNextRules.removeOnDelete(key, stored(programKey)?.second)) remove(programKey)
                    } else if (stored(WatchNextRules.programKey(key)) != null) publish(key)
                }
            }
        }
    }

    /** Watch history cleared: every card Dipash added goes. */
    fun onHistoryCleared() {
        if (!enabled) return
        scope.launch(Dispatchers.IO) {
            runCatching { lock.withLock { prefs.all.keys.filter { it.startsWith(PREFIX) }.forEach { remove(it.removePrefix(PREFIX)) } } }
        }
    }

    private suspend fun publish(key: String) {
        val programKey = WatchNextRules.programKey(key)
        val entry = playback().get(key)
        if (entry == null) { if (WatchNextRules.removeOnDelete(key, stored(programKey)?.second)) remove(programKey); return }
        val next = if (entry.finished && entry.episode != null) nextEpisode(entry.imdbId!!) else null
        when (val action = WatchNextRules.decide(entry, next, stored(programKey)?.second)) {
            // Pausing and then leaving saves the same place two or three times: write the card once.
            is WatchNextAction.Publish -> if (lastWritten[programKey] != action.copy(engagedAt = 0) || stored(programKey) == null) {
                write(action)
                lastWritten[programKey] = action.copy(engagedAt = 0)
            }
            is WatchNextAction.Remove -> remove(action.programKey)
            WatchNextAction.Keep -> Unit
        }
    }

    /** The first unwatched, aired episode after the latest finished one (needs the show's episode list). */
    private suspend fun nextEpisode(imdb: String): NextEpisode? = withTimeoutOrNull(10_000) {
        runCatching {
            val episodes = metadata().details(TitleType.Series, imdb).episodes
            val history = playback().forShow(imdb).first()
            val pick = NextUp.pick(episodes, history, requireStarted = true) ?: return@runCatching null
            if (pick.resume) null else NextEpisode(pick.episode.season, pick.episode.number, pick.episode.name, pick.episode.thumbnail)
        }.getOrNull()
    }

    private fun write(a: WatchNextAction.Publish) {
        val helper = PreviewChannelHelper(context)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(a.link)).setClass(context, MainActivity::class.java)
            // Into the app's existing screen if it is open (a player left open behind it closes, saving its place).
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val builder = WatchNextProgram.Builder()
            .setWatchNextType(if (a.kind == WatchNextKind.Next) TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT else TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
            .setLastEngagementTimeUtcMillis(a.engagedAt)
        builder.setType(if (a.season != null) TvContractCompat.PreviewPrograms.TYPE_TV_EPISODE else TvContractCompat.PreviewPrograms.TYPE_MOVIE)
            .setIntent(intent)
            .setInternalProviderId(a.programKey)
            .setContentId(a.entryKey)
            .setPosterArtAspectRatio(if (a.wideArtwork) TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9 else TvContractCompat.PreviewPrograms.ASPECT_RATIO_MOVIE_POSTER)
        if (a.durationMs > 0) builder.setDurationMillis(a.durationMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        if (a.positionMs > 0) builder.setLastPlaybackPositionMillis(a.positionMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        a.artwork?.let { builder.setPosterArtUri(Uri.parse(it)) }
        builder.setTitle(a.title)
        a.episodeTitle?.let { builder.setEpisodeTitle(it) }
        a.season?.let { builder.setSeasonNumber(it) }
        a.episode?.let { builder.setEpisodeNumber(it) }
        val program = builder.build()

        val old = stored(a.programKey)?.first
        // The user can take a card off the row from the launcher; then it is added again as a new card.
        val existing = old?.let { id -> runCatching { helper.getWatchNextProgram(id) }.getOrNull() }
        if (old != null && existing != null && existing.isBrowsable) {
            helper.updateWatchNextProgram(program, old)
            save(a.programKey, old, a.entryKey)
            return
        }
        if (old != null) deleteRow(old)
        val id = helper.publishWatchNextProgram(program)
        if (id > 0) save(a.programKey, id, a.entryKey) else prefs.edit().remove(PREFIX + a.programKey).apply()
    }

    private fun remove(programKey: String) {
        lastWritten.remove(programKey)
        stored(programKey)?.first?.let { deleteRow(it) }
        prefs.edit().remove(PREFIX + programKey).apply()
    }

    private fun deleteRow(id: Long) {
        runCatching { context.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(id), null, null) }
    }

    /** (system program id, entry key) for a title's card. */
    private fun stored(programKey: String): Pair<Long, String>? {
        val v = prefs.getString(PREFIX + programKey, null) ?: return null
        val id = v.substringBefore('\n').toLongOrNull() ?: return null
        return id to v.substringAfter('\n', "")
    }

    private fun save(programKey: String, id: Long, entryKey: String) {
        prefs.edit().putString(PREFIX + programKey, "$id\n$entryKey").apply()
    }

    companion object {
        private const val PREFIX = "p:"

        fun isTv(context: Context): Boolean {
            val ui = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            return ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        }

        /** The launcher's TV provider (Android TV, Google TV). Fire TV and phones have none. */
        fun hasProvider(context: Context): Boolean =
            context.packageManager.resolveContentProvider(TvContractCompat.AUTHORITY, 0) != null
    }
}
