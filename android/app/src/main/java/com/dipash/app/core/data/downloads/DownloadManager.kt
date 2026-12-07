package com.dipash.app.core.data.downloads

import android.content.Context
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.StreamPrefetch
import com.dipash.app.core.data.debrid.DebridRegistry
import com.dipash.app.core.data.debrid.DebridService
import com.dipash.app.core.data.settings.SettingsRepository
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.player.Playable
import com.dipash.app.feature.streams.StreamPicker
import com.dipash.app.feature.streams.StreamTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Offline downloads (the rules and the saved list are in Downloads.kt).
 *
 * Each download is a WorkManager job that runs in the foreground with a notification (DownloadWorker), so a film
 * keeps downloading with the app in the background, and a job stopped by the system or by a lost connection is
 * picked up again later, carrying on from the bytes already saved (HTTP Range). Wi-Fi only (on by default) makes
 * the job wait for an unmetered network. Two at a time; the rest wait their turn. Files go in the app's own
 * folder (no storage permission; removed with the app). Debrid links expire: a download whose link died gets one
 * fresh link. Nothing is ever downloaded unless the user tapped Download.
 */
class DownloadManager(
    private val context: Context,
    private val debrid: () -> DebridRegistry,
    private val settings: SettingsRepository,
    private val prefetch: () -> StreamPrefetch,
    private val scope: CoroutineScope,
) {
    /** Where finished files (and partial ".part" files) are kept: app-specific storage, no permission needed. */
    val folder: File = (context.getExternalFilesDir(null) ?: context.filesDir).resolve("Downloads").apply { mkdirs() }
    private val store = DownloadStore(context.filesDir.resolve("downloads/downloads.json"))
    private val prefs = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    private val _items = MutableStateFlow(store.items)
    val items: StateFlow<List<DownloadItem>> = _items

    /** What a download is doing before its transfer starts ("TorBox: downloading 40%"). */
    private val _preparing = MutableStateFlow<Map<String, String>>(emptyMap())
    val preparing: StateFlow<Map<String, String>> = _preparing

    /** Key the title page's Download button is finding a source for (it shows a spinner). */
    private val _finding = MutableStateFlow<String?>(null)
    val finding: StateFlow<String?> = _finding

    /** Download only on Wi-Fi (or another unmetered network). On by default. */
    private val _wifiOnly = MutableStateFlow(prefs.getBoolean(KEY_WIFI_ONLY, true))
    val wifiOnly: StateFlow<Boolean> = _wifiOnly

    fun setWifiOnly(on: Boolean) {
        prefs.edit().putBoolean(KEY_WIFI_ONLY, on).apply()
        _wifiOnly.value = on
    }

    /** Downloads whose job is enqueued or running (each takes one of the two slots). */
    private val scheduled = HashSet<String>()

    private val work: WorkManager get() = WorkManager.getInstance(context)

    /**
     * Called once at launch when there are unfinished downloads: reconnects to jobs that are still scheduled and
     * starts whatever is waiting. Does nothing (and doesn't touch WorkManager) when the list has nothing to do.
     */
    fun restore() {
        if (store.items.none { it.state == DownloadState.Queued || it.state == DownloadState.Downloading }) return
        scope.launch {
            val running = runCatching { work.getWorkInfosByTag(TAG).get() }.getOrDefault(emptyList())
                .filter { !it.state.isFinished }.flatMap { info -> info.tags.filter { it.startsWith(ID_TAG) }.map { it.removePrefix(ID_TAG) } }
            synchronized(scheduled) {
                running.forEach { id ->
                    val st = store.item(id)?.state
                    if (st == DownloadState.Queued || st == DownloadState.Downloading) scheduled += id
                    else work.cancelUniqueWork(workName(id))
                }
            }
            startNext()
        }
    }

    // ---------- Asking ----------

    /** Adds a download for this stream. Returns why it can't, or null when it was added. */
    fun add(s: AddonStream, target: DownloadTarget): String? {
        val connected = debrid().services.any { it.isConnected }
        DownloadRules.check(s, connected).message?.let { return it }
        store.item(target.key)?.let { return alreadyMessage(it) }
        val item = DownloadItem(
            target, StreamPicker.describe(s.info(), s.addonName), DownloadRules.source(s), wifiOnly = _wifiOnly.value,
        )
        store.upsert(item)
        publish()
        startNext()
        return null
    }

    private fun alreadyMessage(d: DownloadItem) =
        if (d.state == DownloadState.Done) "Already downloaded. It's in Library → Downloads." else "Already in Library → Downloads."

    /** The outcome of the title page's Download button. */
    sealed interface Request {
        data class Message(val text: String) : Request
        /** No debrid source fits the rules: open the source list so one can be chosen (long-press → Download). */
        data class ChooseSource(val text: String) : Request
    }

    /**
     * Download (title page): the stream one-tap Play would pick among the debrid ones (same size limit and order).
     * Waits for the add-ons as one-tap Play does.
     */
    suspend fun request(target: DownloadTarget, type: TitleType, dv: Boolean): Request {
        store.item(target.key)?.let { return Request.Message(alreadyMessage(it)) }
        val reg = debrid()
        if (reg.services.none { it.isConnected }) return Request.Message(DownloadCheck.NeedsDebrid.message!!)
        _finding.value = target.key
        try {
            val flow = prefetch().get(type, target.key)
            val r = withTimeoutOrNull(LONGEST_WAIT_MS) { flow.first { it.done } } ?: flow.value
            if (!r.hasStreamAddons) return Request.Message("No add-on has streams for this. Add one in Settings → Add-ons.")
            val rules = StreamPicker.rules(settings.settings.first())
            // Never a stream for another title (see StreamMatch).
            val match = com.dipash.app.feature.streams.StreamMatch.Expected(target.name, target.year?.take(4)?.toIntOrNull(), target.titleId.takeIf { it.startsWith("tt") }, movie = target.season == null)
            val c = DownloadRules.pick(com.dipash.app.feature.streams.StreamMatch.screen(r.groups, match), r.cached, r.debridConnected, dv, StreamPicker.serviceTag(r.debridName), rules)
                ?: return Request.ChooseSource("No debrid source fits the download rules. Long-press a TorBox, Real-Debrid, AllDebrid or Premiumize source and choose Download.")
            add(c.stream, target)?.let { return Request.Message(it) }
            return Request.Message("Downloading ${store.item(target.key)?.displayName ?: target.name} (${StreamPicker.describe(c)}). It's in Library → Downloads.")
        } finally {
            _finding.value = null
        }
    }

    fun pause(id: String) {
        stopJob(id)
        store.update(id) { it.copy(state = DownloadState.Paused, error = null) }
        publish()
        startNext()
    }

    fun resume(id: String) {
        store.update(id) { it.copy(state = DownloadState.Queued, error = null) }
        publish()
        startNext()
    }

    fun delete(id: String) {
        stopJob(id)
        store.item(id)?.fileName?.let { name -> folder.resolve(name).delete(); folder.resolve("$name.part").delete() }
        store.remove(id)
        publish()
        startNext()
    }

    private fun stopJob(id: String) {
        val had = synchronized(scheduled) { scheduled.remove(id) }
        if (had) runCatching { work.cancelUniqueWork(workName(id)) }
        _preparing.value = _preparing.value - id
    }

    /** The downloaded file for a film or episode, when it's complete and still there. */
    fun localFile(key: String): File? {
        val d = store.item(key)?.takeIf { it.state == DownloadState.Done } ?: return null
        return d.fileName?.let { folder.resolve(it) }?.takeIf { it.isFile }
    }

    fun item(key: String): DownloadItem? = store.item(key)

    /** Room the finished downloads take. */
    val storageUsed: Long get() = DownloadRules.storageUsed(store.items)

    /**
     * The player item for a finished download; [startMs] null starts from the saved place, as for streams.
     * [canSwitch] keeps the player's "Sources" button (streaming instead) when opened from a title.
     */
    fun playable(key: String, startMs: Long? = null, nextLabel: String? = null, canSwitch: Boolean = false, ageRating: String? = null, creditScenes: String? = null): Playable? {
        val file = localFile(key) ?: return null
        val d = store.item(key) ?: return null
        return Playable(
            uri = Uri.fromFile(file).toString(), title = d.target.playTitle, key = d.id, origin = "Downloaded",
            nextLabel = nextLabel, note = listOf("Downloaded", d.line).filter { it.isNotBlank() }.joinToString(" · "),
            canSwitch = canSwitch, startMs = startMs, release = d.source.filename,
            ageRating = ageRating, creditScenes = creditScenes,
        )
    }

    // ---------- Running ----------

    private fun startNext() {
        while (true) {
            val next = synchronized(scheduled) {
                if (scheduled.size >= DownloadRules.MAX_PARALLEL) return
                store.items.filter { it.state == DownloadState.Queued && it.id !in scheduled }.minByOrNull { it.added }
                    ?.also { scheduled += it.id }
            } ?: return
            enqueue(next)
        }
    }

    private fun enqueue(d: DownloadItem) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_ID to d.id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (d.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG).addTag(ID_TAG + d.id)
            .build()
        runCatching { work.enqueueUniqueWork(workName(d.id), ExistingWorkPolicy.KEEP, request) }
            .onFailure { e -> fail(d.id, "Couldn't start the download: ${e.message ?: e.javaClass.simpleName}. Tap to try again."); finished(d.id) }
    }

    // ---------- For the worker ----------

    internal fun store() = store
    internal fun publish() { _items.value = store.items }
    internal fun setPreparing(id: String, text: String?) { _preparing.value = if (text == null) _preparing.value - id else _preparing.value + (id to text) }

    internal fun fail(id: String, why: String) {
        // A download paused (or deleted) meanwhile stays as the user left it.
        store.update(id) { if (it.state == DownloadState.Paused) it else it.copy(state = DownloadState.Failed, error = why) }
        publish()
    }

    /** A job ended for good (done or failed): its slot goes to the next one waiting. */
    internal fun finished(id: String) {
        synchronized(scheduled) { scheduled.remove(id) }
        setPreparing(id, null)
        startNext()
    }

    /** The debrid service for a torrent: the one the source was tagged for when it's connected, else the preferred one. */
    internal suspend fun serviceFor(tag: String?): DebridService? {
        val reg = debrid()
        val wanted = when (tag) { "TB" -> "tb"; "RD" -> "rd"; "AD" -> "ad"; "PM" -> "pm"; else -> null }
        return reg.services.firstOrNull { it.id == wanted && it.isConnected } ?: reg.active(settings.settings.first().preferredDebrid)
    }

    companion object {
        private const val KEY_WIFI_ONLY = "wifi_only"
        internal const val TAG = "dipash-download"
        private const val ID_TAG = "dipash-download-id:"
        private const val LONGEST_WAIT_MS = 25_000L
        fun workName(id: String) = "download-$id"

        /** The download target for a film or episode on its title page. */
        fun target(t: StreamTarget, title: Title?): DownloadTarget {
            val titleId = title?.id ?: t.series?.title?.id ?: t.videoId.substringBefore(':')
            return DownloadTarget(
                key = t.videoId, titleId = titleId, type = title?.type ?: t.type,
                name = title?.name ?: t.series?.title?.name ?: t.showName ?: t.title,
                year = (title ?: t.series?.title)?.year,
                poster = (title ?: t.series?.title)?.poster ?: t.backdrop,
                season = t.episode?.first, episode = t.episode?.second, episodeName = t.episodeName,
                playTitle = t.title,
            )
        }
    }
}

