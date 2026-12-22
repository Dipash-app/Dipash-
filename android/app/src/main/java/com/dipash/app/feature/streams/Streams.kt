package com.dipash.app.feature.streams

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.dipash.app.core.data.playback.NextUp
import com.dipash.app.core.model.Episode
import com.dipash.app.core.model.Title
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import com.dipash.app.core.design.components.IconButton
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.dipash.app.core.data.addons.Badge
import com.dipash.app.core.data.addons.BadgeKind
import com.dipash.app.core.data.addons.StreamInfo
import com.dipash.app.core.design.components.Artwork
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.testTag
import com.dipash.app.core.design.components.initialFocus
import com.dipash.app.core.design.components.menuKey
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import com.dipash.app.core.design.components.Shimmer
import com.dipash.app.core.design.Dipash
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.dipash.app.core.design.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dipash.app.core.data.addons.AddonRepository
import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.data.debrid.DebridRegistry
import com.dipash.app.core.data.debrid.DebridService
import com.dipash.app.core.data.settings.SettingsRepository
import com.dipash.app.core.data.debrid.ResolveProgress
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.player.Playable
import com.dipash.app.core.player.StartTiming
import com.dipash.app.core.player.StartWatchdog
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformWhile

/** What the user wants to watch: a movie, or one episode of a series. */
data class StreamTarget(
    val type: TitleType,
    val videoId: String,
    /** Saved with playback history, e.g. "Show · S1 E2 · Episode name". */
    val title: String,
    val episode: Pair<Int, Int>? = null,
    /** For the stream page header. */
    val showName: String? = null,
    val episodeName: String? = null,
    val backdrop: String? = null,
    /** The show and its episodes, so the player can offer the next one. */
    val series: SeriesContext? = null,
    /** The official age rating, shown at the start of the video. */
    val rating: com.dipash.app.core.data.metadata.ContentRating? = null,
    /** Films: scenes during or after the credits, when TMDB marks them. */
    val creditScenes: com.dipash.app.core.data.metadata.CreditScenes? = null,
    /** The film's or show's year, to spot streams for another title (StreamMatch). */
    val year: String? = null,
    /** A saved moment's file (release name): one-tap Play takes that file again when an add-on still lists it. */
    val release: String? = null,
    /** A saved moment's video length, passed to the player to check it's the same video. */
    val expectDurationMs: Long = 0,
) {
    /** The show an episode belongs to (its IMDb id), for [BingeMatch]; null for films. */
    val showId: String? get() = if (type == TitleType.Series) videoId.substringBefore(':').ifEmpty { series?.title?.id } else null

    /** The following episode in viewing order, or null for films and season finales of the last season. */
    fun next(): StreamTarget? {
        val ctx = series ?: return null
        val (s, e) = episode ?: return null
        val order = NextUp.order(ctx.episodes)
        val i = order.indexOfFirst { it.season == s && it.number == e }
        return if (i < 0) null else order.getOrNull(i + 1)?.let { forEpisode(ctx.title, it, ctx.episodes).copy(rating = rating) }
    }

    companion object {
        fun forMovie(t: Title) = StreamTarget(t.type, t.id, t.name, showName = t.name, backdrop = t.background ?: t.poster, year = t.year)

        /** Cinemeta episode ids are "tt…:season:episode", which is what stream add-ons expect. */
        fun forEpisode(t: Title, e: Episode, episodes: List<Episode>) = StreamTarget(
            TitleType.Series, e.id.ifEmpty { "${t.id}:${e.season}:${e.number}" },
            "${t.name} · S${e.season} E${e.number}" + (e.name.takeIf { it.isNotBlank() && !it.startsWith("Episode ") }?.let { " · $it" } ?: ""),
            e.season to e.number,
            showName = t.name,
            episodeName = e.name.takeIf { it.isNotBlank() },
            backdrop = e.thumbnail ?: t.background ?: t.poster,
            series = SeriesContext(t, episodes),
            year = t.year,
        )
    }
}

data class SeriesContext(val title: Title, val episodes: List<Episode>)

sealed interface ResolveState {
    data class Working(val message: String, val percent: Int? = null) : ResolveState
    data class Failed(val message: String) : ResolveState
}

data class StreamsState(
    val target: StreamTarget? = null,
    val groups: List<AddonStreams> = emptyList(),
    val hasStreamAddons: Boolean = true,
    /** Name of the debrid service torrents will go through, or null if none is connected. */
    val debridName: String? = null,
    /** Hashes the debrid service says are cached, or null when it can't tell (Real-Debrid). */
    val cached: Set<String>? = null,
    val resolve: ResolveState? = null,
    /** Shown after an action entry (e.g. a library sync) was opened. */
    val notice: String? = null,
    /** Add-on name to show only its streams, or null for all. */
    val filter: String? = null,
    /** An add-on action (e.g. "Comet Sync") running in the background, by label. */
    val syncing: String? = null,
    /** Preferred audio languages, best first; streams are ordered by them within each add-on. */
    val languages: List<String> = emptyList(),
    /** Video id one-tap Play is starting (a spinner shows on the Play button), or null. */
    val starting: String? = null,
    /** Stream filters (Settings → Streaming), kept on this device. */
    val streamFilter: StreamFilter = StreamFilter(),
) {
    val debridConnected: Boolean get() = debridName != null
}

sealed interface StreamEvent {
    data class Play(val playable: Playable) : StreamEvent
    data class Open(val url: String) : StreamEvent
    /** One-tap Play found nothing it could start: show the source list. */
    data object ShowList : StreamEvent
}

/** One-tap settle: after the tap, the best stream so far plays this long after it unless the first choice came in. */
private const val IDEAL_WAIT_MS = 1_500L

/** The same source across two answers from an add-on, whose links may change: hash and file, or add-on and text. */
fun sourceKey(s: AddonStream): String =
    s.infoHash?.let { "h:${it.lowercase()}:${s.fileIdx ?: -1}" } ?: "t:${s.addonName}|${s.name.orEmpty()}|${s.description.orEmpty()}|${s.filename.orEmpty()}"

/** Video id one-tap Play is starting, for Play buttons that live deep in a screen (Home's hero). */
val LocalStartingId = androidx.compose.runtime.compositionLocalOf<String?> { null }

class StreamsViewModel(
    private val addons: AddonRepository,
    private val debrid: DebridRegistry,
    private val settings: SettingsRepository,
    private val prefetch: com.dipash.app.core.data.addons.StreamPrefetch,
    /** Offline downloads: a finished one plays from the phone instead of streaming. */
    private val downloads: com.dipash.app.core.data.downloads.DownloadManager? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(StreamsState())
    val state: StateFlow<StreamsState> = _state
    private val _events = Channel<StreamEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()
    private var loadJob: Job? = null
    private var resolveJob: Job? = null
    private var actionJob: Job? = null

    private suspend fun service(): DebridService? = debrid.active(settings.settings.first().preferredDebrid)

    /** Set by the screen: whether this phone can show Dolby Vision–only files. */
    var deviceSupportsDolbyVision = false
    private var autoJob: Job? = null

    /**
     * Asks the add-ons ahead of time (title page open), so Play can start at once; then prepares links for the top
     * ready-to-play choices (see [prepareLinks]).
     */
    fun prefetch(target: StreamTarget) {
        val flow = prefetch.get(target.type, target.videoId)
        prepareLinks(target, flow)
    }

    /**
     * Prepare links (always on): once the answers the choice would use are in (the ideal choice, or every answer,
     * at most 8 s), gets the playable link of one-tap Play's top 2 choices from the same debrid service Play would
     * use, so Play starts at once. Only torrents the service already has (cached) are prepared; an uncached one is
     * never sent, as that would start a download on the service. This can add the torrent to the user's TorBox or
     * Real-Debrid account before Play is tapped; nothing is downloaded to the phone. Once per video per 20 minutes;
     * stops if a video starts playing. Links stay in memory and are never logged.
     */
    private fun prepareLinks(target: StreamTarget, flow: StateFlow<com.dipash.app.core.data.addons.StreamPrefetch.Result>) {
        val links = prefetch.prepared
        viewModelScope.launch {
            // Same service as Play's torrent resolve ([resolveTorrent]): the preferred connected one.
            val svc = service() ?: return@launch
            if (!links.claimRun("${target.type.key}:${target.videoId}")) return@launch
            val began = links.now()
            val dv = deviceSupportsDolbyVision
            val rules = StreamPicker.rules(settings.settings.first(), StreamMatch.expected(target).name)
            val match = StreamMatch.expected(target)
            val like = BingeMatch.likeFor(target.showId)
            fun tag(r: com.dipash.app.core.data.addons.StreamPrefetch.Result) = StreamPicker.serviceTag(r.debridName)
            // Looking through the streams is done off the main thread, so the screen never waits for it.
            val picks = withContext(Dispatchers.Default) {
                kotlinx.coroutines.withTimeoutOrNull(com.dipash.app.core.data.addons.PreparedLinks.WAIT_MS) {
                    flow.first { it.done || StreamPicker.ideal(StreamMatch.screen(it.groups, match), it.cached, it.debridConnected, dv, tag(it), rules, like) != null }
                }
                val r = flow.value
                StreamPicker.top(com.dipash.app.core.data.addons.PreparedLinks.COUNT, StreamMatch.screen(r.groups, match), r.cached, r.debridConnected, dv, tag(r), rules, like)
            }
            for (c in picks) {
                val hash = c.stream.infoHash ?: continue
                // Only a torrent the service reported cached (instant), with no direct link of its own.
                if (!c.instant || c.stream.url != null) continue
                if (links.lastPlayStart >= began) return@launch
                if (links.get(hash, c.stream.fileIdx, target.episode, target.videoId) != null) continue
                val url = try {
                    svc.resolveTorrent(hash, c.stream.fileIdx, c.stream.filename, target.episode, match.takeIf { it.movie }) {}
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null // Play will simply ask again when tapped.
                } ?: continue
                links.put(hash, c.stream.fileIdx, url, target.episode, target.videoId)
            }
        }
    }

    /**
     * One-tap Play, built for speed: no list, no waiting for every add-on. The first stream that is
     * instant, 1080p and English plays the moment it arrives. After a short wait, the best instant stream
     * that has arrived plays instead. Only if nothing playable turns up does the source list open.
     */
    fun autoPlay(target: StreamTarget, startMs: Long? = null) {
        autoJob?.cancel()
        resolveJob?.cancel()
        attach(target)
        // Downloaded: play the file on this phone at once (works with no internet). "All sources" still streams.
        downloads?.playable(
            target.videoId, startMs, nextLabel = target.next()?.episode?.let { (s, e) -> "S$s E$e" }, canSwitch = true,
            ageRating = target.rating?.encoded(),
            creditScenes = target.creditScenes?.encode(),
        )?.let { local ->
            _state.value = _state.value.copy(starting = null)
            viewModelScope.launch { _events.send(StreamEvent.Play(local)) }
            return
        }
        // A saved moment starts at its exact place instead of the saved progress.
        resumeAt = startMs?.let { target.videoId to it }
        _state.value = _state.value.copy(starting = target.videoId)
        val tapped = nowMs()
        com.dipash.app.core.diagnostics.CrashLog.note("One-tap Play: looking for a stream")
        autoJob = viewModelScope.launch {
            val flow = prefetch.get(target.type, target.videoId)
            val dv = deviceSupportsDolbyVision
            val rules = StreamPicker.rules(settings.settings.first(), StreamMatch.expected(target).name)
            val match = StreamMatch.expected(target)
            fun tag(r: com.dipash.app.core.data.addons.StreamPrefetch.Result) = StreamPicker.serviceTag(r.debridName)
            val like = BingeMatch.likeFor(target.showId)
            fun ideal(r: com.dipash.app.core.data.addons.StreamPrefetch.Result) = StreamPicker.ideal(StreamMatch.screen(r.groups, match), r.cached, r.debridConnected, dv, tag(r), rules, like)
            fun best(r: com.dipash.app.core.data.addons.StreamPrefetch.Result) = StreamPicker.best(StreamMatch.screen(r.groups, match), r.cached, r.debridConnected, dv, tag(r), rules, like)
            // A saved moment: the very file it was saved in, when an add-on still lists it (waits for all add-ons, up to 8 s).
            val same = target.release?.takeIf { it.isNotBlank() }?.let { rel ->
                fun find(r: com.dipash.app.core.data.addons.StreamPrefetch.Result) = r.groups.firstNotNullOfOrNull { g -> g.streams.firstOrNull { MomentFile.same(it, rel) } }
                withContext(Dispatchers.Default) { kotlinx.coroutines.withTimeoutOrNull(8_000) { flow.first { find(it) != null || it.done }.let(::find) } }
            }
            if (same != null) {
                pick(same, quiet = true, note = "The same file as your saved scene", watchdog = true)
                return@launch
            }
            // Looking through the streams (hundreds, each time an add-on answers) is done off the main thread: on TV boxes
            // it froze the screen after pressing Watch now (owner: "it hangs on watch now").
            val choice = withContext(Dispatchers.Default) {
                var c = kotlinx.coroutines.withTimeoutOrNull(IDEAL_WAIT_MS) { flow.first { ideal(it) != null || it.done }.let(::ideal) }
                if (c == null) c = best(flow.value)
                if (c == null) {
                    // Nothing yet: take the first playable stream to arrive, up to the add-ons' own timeout.
                    c = kotlinx.coroutines.withTimeoutOrNull(25_000) { flow.first { best(it) != null || it.done }.let(::best) }
                }
                c
            }
            if (choice == null) {
                val r = flow.value
                val why = StreamPicker.whyNothing(r.groups, match, r.hasStreamAddons, r.debridConnected, rules)
                _state.value = _state.value.copy(starting = null, notice = why)
                _events.send(StreamEvent.ShowList)
                return@launch
            }
            val timing = StartTiming(
                streams = StartTiming.seconds(nowMs() - tapped),
                addons = StartTiming.sortedAddons(flow.value.answerTimes),
            )
            pick(choice.stream, quiet = true, note = StreamPicker.describe(choice), timing = timing, watchdog = true)
        }
    }

    /** Monotonic clock for the start-time breakdown. */
    private fun nowMs(): Long = System.nanoTime() / 1_000_000

    /** Stops one-tap Play (the user tapped again or left). */
    fun cancelAuto() {
        autoJob?.cancel()
        if (_state.value.starting != null) { resolveJob?.cancel(); _state.value = _state.value.copy(starting = null) }
    }

    /** Opens the source list for manual choice. */
    fun open(target: StreamTarget, notice: String? = null) {
        cancelAuto()
        attach(target, notice = notice)
    }

    /** Mirrors the shared add-on results for this video into the screen state. */
    private fun attach(target: StreamTarget, refresh: Boolean = false, notice: String? = null) {
        val same = _state.value.target?.videoId == target.videoId
        if (same && !refresh && loadJob?.isActive == true) {
            if (notice != null) _state.value = _state.value.copy(notice = notice)
            return
        }
        loadJob?.cancel()
        val prev = _state.value
        _state.value = StreamsState(
            target = target, notice = notice ?: prev.notice.takeIf { same }, languages = prev.languages, streamFilter = prev.streamFilter,
            filter = prev.filter.takeIf { same }, syncing = prev.syncing.takeIf { same },
        )
        val flow = prefetch.get(target.type, target.videoId, refresh)
        loadJob = viewModelScope.launch {
            val st = settings.settings.first()
            _state.value = _state.value.copy(languages = st.audioLanguages, streamFilter = st.streamFilter)
            flow.collect { r ->
                answerTimes = r.answerTimes
                _state.value = _state.value.copy(
                    groups = r.groups, cached = r.cached, hasStreamAddons = r.hasStreamAddons, debridName = r.debridName,
                )
            }
        }
    }

    /** A line at the top of the source list (e.g. a download was added from it). */
    fun setNotice(text: String?) { _state.value = _state.value.copy(notice = text) }

    fun setFilter(addon: String?) { _state.value = _state.value.copy(filter = addon) }

    fun refresh() { _state.value.target?.let { attach(it, refresh = true) } }

    fun close() {
        loadJob?.cancel(); resolveJob?.cancel(); actionJob?.cancel(); autoJob?.cancel()
        _state.value = StreamsState()
    }

    /** Each add-on's answer time for the video on screen, for the start-time breakdown of a hand-picked stream. */
    private var answerTimes: Map<String, Pair<Long, Boolean>> = emptyMap()

    /** Hand-picked from the list: no wait for a stream to count (0 s), only the link and the player. */
    fun pick(stream: AddonStream) = pick(stream, quiet = false, note = null, timing = StartTiming(streams = 0.0, addons = StartTiming.sortedAddons(answerTimes)))

    /** [quiet]: one-tap Play, where progress shows on the Play button and a failure opens the list. */
    private fun pick(stream: AddonStream, quiet: Boolean, note: String?, timing: StartTiming? = null, watchdog: Boolean = false) {
        val target = _state.value.target ?: return
        chosenAutomatically = quiet
        when {
            stream.isAction -> runAction(target, stream)
            stream.url != null -> play(target, stream, stream.url, note, timing, watchdog)
            stream.infoHash != null -> resolveTorrent(target, stream, quiet, note, timing, watchdog)
            stream.ytId != null -> viewModelScope.launch { _events.send(StreamEvent.Open("https://www.youtube.com/watch?v=${stream.ytId}")) }
            stream.externalUrl != null -> viewModelScope.launch { _events.send(StreamEvent.Open(stream.externalUrl)) }
        }
    }

    fun cancelResolve() {
        resolveJob?.cancel()
        _state.value = _state.value.copy(resolve = null)
    }

    /**
     * Opens an action entry's URL (it performs e.g. a library sync) in the background: the list stays
     * usable, a quiet line says it's running, and the streams reload when it's done.
     */
    private fun runAction(target: StreamTarget, stream: AddonStream) {
        if (actionJob?.isActive == true) return
        val label = stream.description?.lineSequence()?.firstOrNull()?.trim()?.trimEnd('.', '…')?.ifEmpty { null } ?: stream.label.ifEmpty { "Syncing" }
        _state.value = _state.value.copy(syncing = label, notice = null)
        actionJob = viewModelScope.launch {
            try {
                addons.triggerAction(stream.url!!)
                kotlinx.coroutines.delay(4000) // the add-on needs a moment before its list reflects the sync
                _state.value = _state.value.copy(syncing = null)
                if (_state.value.target?.videoId == target.videoId) {
                    _state.value = _state.value.copy(notice = "$label: done. The list has been refreshed.")
                    attach(target, refresh = true)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(syncing = null, notice = "${stream.addonName} didn't respond: ${e.message ?: "network error"}")
            }
        }
    }

    private fun resolveTorrent(target: StreamTarget, stream: AddonStream, quiet: Boolean = false, note: String? = null, timing: StartTiming? = null, watchdog: Boolean = false) {
        resolveJob?.cancel()
        // Made ready while the title page was open (Prepare links): play at once, no time spent on the link.
        prefetch.prepared.get(stream.infoHash!!, stream.fileIdx, target.episode, target.videoId)?.let { url ->
            _state.value = _state.value.copy(resolve = null)
            play(target, stream, url, note, timing?.copy(link = 0.0), watchdog)
            return
        }
        resolveJob = viewModelScope.launch {
            val svc = service()
            val linkStart = nowMs()
            fun withLink() = timing?.copy(link = StartTiming.seconds(nowMs() - linkStart))
            if (quiet) {
                try {
                    val url = svc?.resolveTorrent(stream.infoHash!!, stream.fileIdx, stream.filename, target.episode, StreamMatch.expected(target).takeIf { it.movie }) {} ?: error("No debrid account connected")
                    play(target, stream, url, note, withLink(), watchdog)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.value = _state.value.copy(starting = null, notice = "Couldn't start it: ${e.message ?: "the service didn't answer"}. Pick a stream.")
                    _events.send(StreamEvent.ShowList)
                }
                return@launch
            }
            if (svc == null) {
                _state.value = _state.value.copy(resolve = ResolveState.Failed("Torrent streams play through a debrid account. Connect Real-Debrid, TorBox, AllDebrid or Premiumize in Settings → Streaming."))
                return@launch
            }
            val n = svc.name
            _state.value = _state.value.copy(resolve = ResolveState.Working("Sending to $n…"))
            try {
                val url = svc.resolveTorrent(stream.infoHash!!, stream.fileIdx, stream.filename, target.episode, StreamMatch.expected(target).takeIf { it.movie }) { p ->
                    _state.value = _state.value.copy(
                        resolve = when (p) {
                            ResolveProgress.Adding -> ResolveState.Working("Sending to $n…")
                            is ResolveProgress.Downloading -> ResolveState.Working(
                                if (p.status == "downloading") "$n is fetching this file. It isn't cached yet, so this can take a while."
                                else "$n: ${p.status.replace('_', ' ')}",
                                p.percent.takeIf { p.status == "downloading" },
                            )
                        }
                    )
                }
                _state.value = _state.value.copy(resolve = null)
                play(target, stream, url, timing = withLink())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(resolve = ResolveState.Failed(e.message ?: "Couldn't resolve this stream"))
            }
        }
    }

    /** Whether the stream being started was chosen by Dipash (one-tap, relink, next source) or picked from the list. */
    private var chosenAutomatically = false

    /** The stream last handed to the player, so an expired link can be fetched again. */
    private var lastPlayed: Pair<String, AddonStream>? = null
    private var lastRelink = 0L
    private var resumeAt: Pair<String, Long>? = null

    /**
     * The player's link stopped working (expired debrid link): ask the same source for a fresh one and
     * resume at [positionMs]. If that happened moments ago too, the source is refusing: show the list.
     */
    /** Sources that failed for this video, so a retry never picks them again. */
    private val failedSources = mutableMapOf<String, MutableSet<String>>()

    /**
     * The link stopped working mid-way or was refused. First a fresh link for the same source: a torrent is
     * resolved again; an add-on link (AIOStreams and the like) is asked for again, since re-opening the same
     * link gets the same answer. If that fails too, the next good source plays by itself; only when there's
     * none does the list open.
     */
    fun relink(target: StreamTarget, positionMs: Long, now: Long = System.currentTimeMillis()) {
        val last = lastPlayed?.takeIf { it.first == target.videoId }?.second
        attach(target)
        resumeAt = target.videoId to positionMs
        _state.value = _state.value.copy(starting = target.videoId)
        val failed = failedSources.getOrPut(target.videoId) { mutableSetOf() }
        val secondTry = last != null && now - lastRelink < 120_000 && sourceKey(last) in failed
        lastRelink = now
        if (last != null) failed += sourceKey(last)
        autoJob?.cancel()
        autoJob = viewModelScope.launch {
            if (last != null && !secondTry) {
                if (last.url == null) {
                    // A refused prepared link must not be handed out again: ask the service for a fresh one.
                    last.infoHash?.let { prefetch.prepared.forget(it, last.fileIdx, target.episode, target.videoId) }
                    pick(last, quiet = true, note = null); return@launch
                }
                val fresh = freshResult(target)
                val again = fresh.groups.asSequence().flatMap { it.streams }.firstOrNull { sourceKey(it) == sourceKey(last) }
                if (again?.url != null && again.url != last.url) {
                    play(target, again, again.url, "Fresh link from ${again.addonName}")
                    return@launch
                }
            }
            val r = if (secondTry || last == null) freshResult(target) else prefetch.get(target.type, target.videoId).value
            val left = r.groups.map { g -> g.copy(streams = g.streams.filterNot { sourceKey(it) in failed }) }
            val tag = StreamPicker.serviceTag(r.debridName)
            val rules = StreamPicker.rules(settings.settings.first(), StreamMatch.expected(target).name)
            val like = BingeMatch.likeFor(target.showId)
            val next = withContext(Dispatchers.Default) { StreamPicker.best(StreamMatch.screen(left, StreamMatch.expected(target)), r.cached, r.debridConnected, deviceSupportsDolbyVision, tag, rules, like) }
            if (next != null) {
                val who = last?.addonName ?: "The source"
                pick(next.stream, quiet = true, note = "$who couldn't serve that file · playing ${StreamPicker.describe(next)}")
            } else {
                _state.value = _state.value.copy(starting = null, notice = "That source stopped working and no other good one was found. Pick a stream to carry on.")
                _events.send(StreamEvent.ShowList)
            }
        }
    }

    /**
     * [StartWatchdog]: one-tap Play's stream showed no picture in time. That source is set aside for this video and
     * the next best one plays, with a line saying why. Once only: the stream it moves to has no watchdog. When
     * nothing else fits, the list opens.
     */
    fun slowStart(target: StreamTarget, positionMs: Long, clip: Boolean = false) {
        val last = lastPlayed?.takeIf { it.first == target.videoId }?.second
        attach(target)
        // After a clip nothing was watched: the saved place (if any) still applies, so only a real position is kept.
        resumeAt = if (clip && positionMs <= 0) null else target.videoId to positionMs
        _state.value = _state.value.copy(starting = target.videoId)
        val failed = failedSources.getOrPut(target.videoId) { mutableSetOf() }
        if (last != null) failed += sourceKey(last)
        autoJob?.cancel()
        autoJob = viewModelScope.launch {
            val r = prefetch.get(target.type, target.videoId).value
            val left = r.groups.map { g -> g.copy(streams = g.streams.filterNot { sourceKey(it) in failed }) }
            val rules = StreamPicker.rules(settings.settings.first(), StreamMatch.expected(target).name)
            val like = BingeMatch.likeFor(target.showId)
            val next = withContext(Dispatchers.Default) {
                StreamPicker.best(
                    StreamMatch.screen(left, StreamMatch.expected(target)), r.cached, r.debridConnected, deviceSupportsDolbyVision,
                    StreamPicker.serviceTag(r.debridName), rules, like,
                )
            }
            if (next != null) {
                val who = last?.addonName ?: "That source"
                pick(next.stream, quiet = true, note = if (clip) StartWatchdog.placeholderNote(who, StreamPicker.describe(next)) else StartWatchdog.note(who, StreamPicker.describe(next)))
            } else {
                _state.value = _state.value.copy(starting = null, notice = "${last?.addonName ?: "That source"} " + (if (clip) "sent a short \"not available\" clip" else "took too long to start") + " and no other good one was found. Pick a stream.")
                _events.send(StreamEvent.ShowList)
            }
        }
    }

    /** Asks every add-on again (fresh links) and waits for them, up to 20 seconds. */
    private suspend fun freshResult(target: StreamTarget): com.dipash.app.core.data.addons.StreamPrefetch.Result {
        attach(target, refresh = true)
        _state.value = _state.value.copy(starting = target.videoId)
        val flow = prefetch.get(target.type, target.videoId)
        return kotlinx.coroutines.withTimeoutOrNull(20_000) { flow.first { it.done } } ?: flow.value
    }

    /**
     * "Smaller file" in the player: the lighter ready files of this title, worked out after the video is sent (the
     * start isn't held up), with a way to get the chosen one's link. Nothing switches until the user picks one.
     */
    private fun leaveLighterOffer(target: StreamTarget, stream: AddonStream) {
        LighterFile.offer = null
        lighterJob?.cancel()
        lighterJob = viewModelScope.launch {
            val match = StreamMatch.expected(target)
            val rules = StreamPicker.rules(settings.settings.first(), match.name)
            val svc = service()
            val resolve: suspend (AddonStream) -> LighterFile.Link = { s ->
                val uri = s.url
                    ?: s.infoHash?.let { h -> prefetch.prepared.get(h, s.fileIdx, target.episode, target.videoId) }
                    ?: s.infoHash?.let { h -> (svc ?: error("No debrid account connected")).resolveTorrent(h, s.fileIdx, s.filename, target.episode, match.takeIf { it.movie }) {} }
                    ?: error("This source has no link")
                lastPlayed = target.videoId to s
                LighterFile.Link(
                    uri, s.headers, s.filename ?: s.description?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim(), s.addonName,
                    StreamPicker.describe(s.info(), s.addonName), s.subtitles.map { it.url to it.lang },
                )
            }
            // Worked out again each time an add-on answers, until they all have: slower ones often answer after the
            // video has started. The flow ends once the last answer is in.
            val updates = prefetch.get(target.type, target.videoId)
                .transformWhile { r -> emit(r); !r.done }
                .map { r -> withContext(Dispatchers.Default) { LighterFile.ready(r.groups, match, r.cached, r.debridConnected, deviceSupportsDolbyVision, StreamPicker.serviceTag(r.debridName), rules) } }
            LighterFile.follow(target.videoId, stream, updates, resolve)
        }
    }
    private var lighterJob: kotlinx.coroutines.Job? = null

    private fun play(target: StreamTarget, stream: AddonStream, url: String, note: String? = null, timing: StartTiming? = null, watchdog: Boolean = false) {
        _state.value = _state.value.copy(starting = null)
        prefetch.prepared.notePlayStarted()
        lastPlayed = target.videoId to stream
        BingeMatch.played(target.showId, stream)
        val start = resumeAt?.takeIf { it.first == target.videoId }?.second
        resumeAt = null
        leaveLighterOffer(target, stream)
        viewModelScope.launch {
            _events.send(
                StreamEvent.Play(
                    Playable(
                        uri = url, title = target.title, key = target.videoId, origin = stream.addonName,
                        headers = stream.headers, subtitles = stream.subtitles.map { it.url to it.lang },
                        nextLabel = target.next()?.episode?.let { (s, e) -> "S$s E$e" },
                        note = note ?: StreamPicker.describe(stream.info(), stream.addonName),
                        canSwitch = true,
                        startMs = start,
                        release = stream.filename ?: stream.description?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim(),
                        ageRating = target.rating?.encoded(),
                        creditScenes = target.creditScenes?.encode(),
                        timing = timing,
                        watchdog = watchdog,
                        year = target.year,
                        expectDurationMs = target.expectDurationMs,
                        why = StreamPicker.why(stream, oneTap = chosenAutomatically),
                    )
                )
            )
        }
    }
}

/**
 * Full stream page: the title's artwork as a header, filter chips per add-on, and a card per stream with a
 * heading and badges read from the add-on's text.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StreamsContent(
    state: StreamsState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onPick: (AddonStream) -> Unit,
    onFilter: (String?) -> Unit,
    onRefresh: () -> Unit,
    onCancelResolve: () -> Unit,
    onManageAddons: () -> Unit,
    onConnectDebrid: () -> Unit,
    deviceSupportsDolbyVision: Boolean = false,
    /** Long-press a source → Download (debrid sources only; the reason is shown otherwise). Null hides it. */
    onDownload: ((AddonStream) -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    val target = state.target ?: return
    val match = remember(target) { StreamMatch.expected(target) }
    // Stream filters: hidden sources are counted, and "Show them" brings them back for this page.
    val showFilteredState = androidx.compose.runtime.saveable.rememberSaveable(target.videoId) { androidx.compose.runtime.mutableStateOf(false) }
    val showFiltered = showFilteredState.value
    val (filteredGroups, hiddenCount) = remember(state.groups, state.streamFilter, match) { state.streamFilter.apply(state.groups, match.name) }
    val groups = (if (showFiltered) state.groups else filteredGroups).filter { state.filter == null || it.addonName == state.filter }
    val blocked = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<AddonStream?>(null) }
    // Real-Debrid refuses WEB releases: say so before trying one.
    val pick: (AddonStream) -> Unit = { st -> if (st.info().blockedOnRealDebrid) blocked.value = st else onPick(st) }
    blocked.value?.let { st ->
        AlertDialog(
            onDismissRequest = { blocked.value = null },
            title = { Text("Blocked on Real-Debrid") },
            text = { Text("Real-Debrid usually refuses WEB releases, so this one will probably not play. A BluRay file, or the same title on TorBox, will.") },
            confirmButton = { TextButton(onClick = { blocked.value = null; onPick(st) }) { Text("Try anyway") } },
            dismissButton = { TextButton(onClick = { blocked.value = null }) { Text("Cancel") } },
        )
    }
    fun ordered(g: AddonStreams): List<AddonStream> = orderedStreams(g, state, match)
    // TV: the remote starts on the first source, and the list keeps clear of the screen's edges.
    val firstStream = groups.firstNotNullOfOrNull { ordered(it).firstOrNull() }
    val tvInset = if (com.dipash.app.core.design.components.LocalTv.current) 32.dp else 0.dp
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    com.dipash.app.core.design.components.ReportStatusBarArt(list)
    LazyColumn(
        Modifier.fillMaxSize().background(c.background), state = list,
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
    ) {
        item("header") { Header(target, onBack) }
        item("chips") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp + tvInset, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(selected = false, onClick = onRefresh, label = { Icon(Icons.Filled.Refresh, "Refresh", Modifier.size(18.dp)) })
                }
                item { FilterChip(selected = state.filter == null, onClick = { onFilter(null) }, label = { Text("All") }) }
                items(state.groups.map { it.addonName }.distinct()) { name ->
                    val count = state.groups.firstOrNull { it.addonName == name }?.streams?.count { !it.isAction } ?: 0
                    FilterChip(
                        selected = state.filter == name, onClick = { onFilter(if (state.filter == name) null else name) },
                        label = { Text(if (count > 0) "$name  $count" else name, maxLines = 1) },
                    )
                }
            }
        }
        if (state.notice != null) {
            item { Text(state.notice, style = MaterialTheme.typography.bodySmall, color = c.primary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
        }
        if (hiddenCount > 0) {
            item("filtered") {
                val all = filteredGroups.none { g -> g.streams.any { !it.isAction } } && state.groups.none { it.loading }
                FilteredLine(hiddenCount, all, showFiltered, tvInset) { showFilteredState.value = !showFiltered }
            }
        }
        if (!state.hasStreamAddons) {
            item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No stream add-ons installed", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Install a Stremio-compatible add-on that provides streams you're allowed to watch. Dipash doesn't ship any.",
                        style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = onManageAddons) { Text("Manage add-ons") }
                }
            }
        }
        val hasTorrents = state.groups.any { g -> g.streams.any { it.url == null && it.infoHash != null } }
        if (hasTorrents && !state.debridConnected) {
            item {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
                        .background(c.primary.copy(alpha = 0.10f)).clickable(onClick = onConnectDebrid).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Torrent streams need a debrid account (Real-Debrid, TorBox, AllDebrid or Premiumize). Tap to connect.", style = MaterialTheme.typography.bodyMedium, color = c.onSurface, modifier = Modifier.weight(1f))
                }
            }
        }
        val groupKeys = com.dipash.app.core.design.components.uniqueKeys(groups) { it.addonName }
        groups.forEachIndexed { gi, g ->
            item(key = "h-" + groupKeys[gi]) {
                Row(Modifier.padding(start = 20.dp + tvInset, end = 20.dp + tvInset, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(g.addonName, style = MaterialTheme.typography.titleMedium, color = c.onBackground, modifier = Modifier.weight(1f))
                    when {
                        g.loading -> Text("Searching…", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                        g.error != null -> Text(g.error, style = MaterialTheme.typography.labelSmall, color = c.error, maxLines = 1)
                        g.streams.isEmpty() -> Text("No streams", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                    }
                }
            }
            items(ordered(g)) { s ->
                StreamCard(s, state, deviceSupportsDolbyVision, StreamMatch.mismatch(s, match), onDownload = onDownload?.let { d -> { d(s) } }, first = s === firstStream, inset = tvInset) { pick(s) }
            }
            if (g.loading && g.streams.isEmpty()) items(2, key = { "sk-" + groupKeys[gi] + it }) { StreamSkeleton() }
        }
    }
    ResolveDialogs(state, onCancelResolve, onConnectDebrid)
}

/** "3 sources hidden by your filters · Show them", or that the filters hide every source found. */
@Composable
private fun FilteredLine(hidden: Int, all: Boolean, showing: Boolean, inset: androidx.compose.ui.unit.Dp, onToggle: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 16.dp + inset, vertical = 4.dp).fillMaxWidth().testTag("filteredLine"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            when {
                showing -> "Showing $hidden ${if (hidden == 1) "source" else "sources"} your filters hide"
                all -> "Your stream filters hide every source found ($hidden). Change them in Settings → Streaming, or show them here."
                else -> "$hidden ${if (hidden == 1) "source" else "sources"} hidden by your filters"
            },
            style = MaterialTheme.typography.bodySmall, color = if (all && !showing) c.error else c.onSurfaceVariant, modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onToggle, modifier = Modifier.testTag("showFiltered")) { Text(if (showing) "Hide them" else "Show them") }
    }
}

/** One add-on's sources in the order shown: preferred languages first, ones probably for another title last. */
internal fun orderedStreams(g: AddonStreams, state: StreamsState, match: StreamMatch.Expected): List<AddonStream> =
    g.streams.filter { !it.isAction }.let { list ->
        if (state.languages.isEmpty()) list
        else list.sortedBy { it.info().languageRank(state.languages) }
    }.sortedBy { state.streamFilter.preferRank(it, match.name) }.sortedBy { StreamMatch.mismatch(it, match) != null }

@Composable
private fun Header(target: StreamTarget, onBack: () -> Unit) {
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().height(260.dp)) {
        Artwork(target.backdrop, target.showName ?: target.title, Modifier.fillMaxSize(), showFallbackText = false)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.35f to Color.Transparent, 1f to bg)))
        IconButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding().padding(start = 8.dp, top = 4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 8.dp)) {
            target.episode?.let { (s, e) ->
                Text("S$s E$e", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground)
            }
            Text(
                target.episodeName ?: target.showName ?: target.title, style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (target.episode != null && target.showName != null) {
                Text(target.showName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "2160p · TorBox ⚡ Instant", from the stream's own tags plus what Dipash knows (cached check, connected service). */
internal fun heading(s: AddonStream, info: StreamInfo, state: StreamsState): String {
    val via = when {
        s.url != null && info.debrid != null -> StreamInfo.debridName(info.debrid) + if (info.cached) " ⚡ Instant" else ""
        s.infoHash != null && state.debridName != null -> state.debridName + when {
            state.cached == null -> ""
            s.infoHash in state.cached -> " ⚡ Instant"
            else -> " · not cached"
        }
        s.infoHash != null -> "Torrent · needs a debrid account"
        s.ytId != null -> "YouTube"
        s.externalUrl != null -> "Opens in browser"
        else -> null
    }
    return listOfNotNull(info.resolution, via).joinToString(" · ").ifEmpty { s.label }
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun StreamCard(
    s: AddonStream, state: StreamsState, deviceSupportsDolbyVision: Boolean, mismatch: String? = null, onDownload: (() -> Unit)? = null,
    first: Boolean = false, inset: androidx.compose.ui.unit.Dp = 0.dp, onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val info = remember(s) { s.info() }
    val menu = remember { androidx.compose.runtime.mutableStateOf(false) }
    Box {
    com.dipash.app.feature.downloads.StreamDownloadMenu(menu.value, onDismiss = { menu.value = false }, onDownload = { menu.value = false; onDownload?.invoke() })
    Column(
        Modifier.padding(horizontal = 16.dp + inset, vertical = 6.dp).fillMaxWidth()
            .initialFocus(first)
            .then(if (first) Modifier.testTag("firstSource") else Modifier)
            .clip(MaterialTheme.shapes.medium)
            .background(c.surface)
            .menuKey(onDownload?.let { { menu.value = true } })
            .combinedClickable(onClick = onClick, onLongClick = onDownload?.let { { menu.value = true } })
            .padding(16.dp),
    ) {
        Text(heading(s, info, state), style = MaterialTheme.typography.titleMedium, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // The add-on matched it loosely: say so (one-tap Play never picks these).
        if (mismatch != null) Text("Probably another title · $mismatch", style = MaterialTheme.typography.labelMedium, color = c.error, modifier = Modifier.padding(top = 2.dp))
        val details = s.description?.trim()?.ifEmpty { null } ?: s.name?.replace('\n', ' ')
        if (details != null) {
            Text(details, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
        val badges = info.badges(deviceSupportsDolbyVision)
        if (badges.isNotEmpty()) {
            // One line; it scrolls sideways when a stream has more badges than fit.
            Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                badges.forEach { BadgeChip(it) }
            }
        }
    }
    }
}

@Composable
internal fun BadgeChip(b: Badge) {
    val p = Dipash.palette
    // Calm, tinted chips: the accent marks what matters most, a few soft hues mark picture formats, the rest stay neutral.
    val color = when (b.kind) {
        BadgeKind.Resolution, BadgeKind.Cached -> p.accent
        BadgeKind.Size -> p.text
        BadgeKind.SizeLarge -> p.textSecondary.copy(alpha = 0.6f)
        BadgeKind.DolbyVision -> if (p.dark) Color(0xFFC3A9E8) else Color(0xFF7653A8)
        BadgeKind.Hdr -> if (p.dark) Color(0xFFE2B07A) else Color(0xFF9A6326)
        BadgeKind.Warning -> p.error
        BadgeKind.Service -> p.success
        BadgeKind.Language -> if (p.dark) Color(0xFF8CC7C0) else Color(0xFF2F7069)
        else -> p.textSecondary
    }
    Text(
        if (b.kind == BadgeKind.Resolution) b.text else b.text.uppercase(), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = if (p.dark) 0.13f else 0.11f)).padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

/** Stand-in cards while an add-on is still answering. */
@Composable
private fun StreamSkeleton() {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surface).padding(16.dp),
    ) {
        Shimmer(Modifier.size(180.dp, 16.dp)); Spacer(Modifier.height(10.dp))
        Shimmer(Modifier.fillMaxWidth().height(12.dp)); Spacer(Modifier.height(6.dp))
        Shimmer(Modifier.fillMaxWidth(0.7f).height(12.dp)); Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { repeat(4) { Shimmer(Modifier.size(44.dp, 18.dp)) } }
    }
}

@Composable
internal fun ResolveDialogs(state: StreamsState, onCancelResolve: () -> Unit, onConnectDebrid: () -> Unit) {
    when (val r = state.resolve) {
        is ResolveState.Working -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Preparing stream") },
            text = {
                Column {
                    Text(r.message, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp))
                    if (r.percent != null) {
                        LinearProgressIndicator(progress = { r.percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("${r.percent}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
                    } else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = onCancelResolve) { Text("Cancel") } },
        )
        is ResolveState.Failed -> AlertDialog(
            onDismissRequest = onCancelResolve,
            title = { Text("Can't play this stream") },
            text = { Text(r.message) },
            confirmButton = { TextButton(onClick = onCancelResolve) { Text("OK") } },
            dismissButton = if (!state.debridConnected) ({ TextButton(onClick = { onCancelResolve(); onConnectDebrid() }) { Text("Connect") } }) else null,
        )
        null -> Unit
    }
}
