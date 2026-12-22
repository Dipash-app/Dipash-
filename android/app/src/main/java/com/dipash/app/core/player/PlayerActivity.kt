package com.dipash.app.core.player

import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Rational
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.DefaultTimeBar
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.media3.ui.SubtitleView
import com.dipash.app.R
import com.dipash.app.container
import com.dipash.app.core.data.settings.SubtitleColor
import com.dipash.app.core.data.settings.SubtitleEdge
import com.dipash.app.core.data.settings.SubtitleSize
import com.dipash.app.core.data.settings.SubtitleStyle
import com.dipash.app.core.network.Http
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Something the player can open. Sources resolve to this; the player never knows about them. */
data class Playable(
    val uri: String,
    val title: String,
    val key: String,
    val origin: String,
    /** Request headers some add-on streams require (behaviorHints.proxyHeaders). */
    val headers: Map<String, String> = emptyMap(),
    /** External subtitle files offered with the stream: (url, language). */
    val subtitles: List<Pair<String, String?>> = emptyList(),
    /** e.g. "S1 E4" when there's a next episode to offer near the end. */
    val nextLabel: String? = null,
    /** e.g. "1080p · TorBox", shown briefly when playback starts. */
    val note: String? = null,
    /** Opened from a title's streams, so the player can offer "Sources" to switch file. */
    val canSwitch: Boolean = false,
    /** Exact place to start (a refetched link resumes where the old one stopped); null uses saved progress. */
    val startMs: Long? = null,
    /** The file's release name, so online subtitles made for the same release come first. */
    val release: String? = null,
    /** The official age rating, "UA 16+|Violence|Language" (see [AgeRating]); shown briefly when the video starts. */
    val ageRating: String? = null,
    /** Films: "during", "after" or "during,after" when TMDB marks scenes in or after the credits. */
    val creditScenes: String? = null,
    /** How long finding the stream and its link took, for Playback info → Start; null when not started from a title's streams. */
    val timing: StartTiming? = null,
    /** One-tap Play: move on to the next source if no picture appears in time ([StartWatchdog]). */
    val watchdog: Boolean = false,
    /** The film's or show's year, saved with moments so replaying one finds the same title. */
    val year: String? = null,
    /** A saved moment's video length: if this file's length differs a lot, it's another cut or title, and the player says so. */
    val expectDurationMs: Long = 0,
    /** Playback info's "Chosen" line: who picked this stream and why (one-tap or by hand, add-on, ready mark). */
    val why: String? = null,
)

/**
 * Full-screen Media3 player: hardware decoding with software fallback, HLS/DASH/MP4/MKV/WebM,
 * embedded and external subtitles, speed, picture-in-picture and resume. Touch: tap for controls,
 * double-tap left/right to seek 10 s, swipe the left/right half for brightness/volume, and a screen lock.
 */
@UnstableApi
class PlayerActivity : ComponentActivity(), GestureLayer.Callbacks {
    private lateinit var playable: Playable
    private lateinit var playerView: PlayerView
    private var audioLanguages: List<String> = emptyList()
    private lateinit var topBar: View
    private lateinit var indicator: TextView
    private lateinit var unlockButton: ImageButton
    private var player: ExoPlayer? = null
    private var ended = false
    private var controlsShowing = false
    private var isLocked = false
    private var noPictureShown = false
    private var subtitleStyle = SubtitleStyle()
    private var brightness = -1f
    private var volume = -1f
    private var seekTotal = 0L
    private val extraSubtitles = mutableListOf<MediaItem.SubtitleConfiguration>()
    private val subtitleDelay = SubtitleDelay()
    /** The user's subtitle look, applied to each line as the player hands it over (see [SubtitleLook]). */
    private val subtitleLook = SubtitleLook()
    private lateinit var nextButton: TextView
    private lateinit var skipButton: TextView
    /** Under the title: what is playing ("1080p · WEB-DL · 4.2 GB · TorBox"), then what the decoder really gets. */
    private lateinit var streamLine: TextView
    private var autoSubtitles = false
    /** Intro, recap, credits, chapters and timeline pictures from the user's own server, when it has them. */
    private var markers = com.dipash.app.core.data.sources.PlaybackMarkers()
    private var skipTarget: com.dipash.app.core.data.sources.Segment? = null

    // ---------- Invisible Assistant (see Assistant.kt) ----------
    private val habits: AssistantStore? get() = if (prefs.assistant) container.assistant else null
    /** The audio language the assistant asked for at the start, to announce once the track is chosen. */
    private var assistantAudio: String? = null
    private var assistantSpeed = false
    private var autoSkipped: com.dipash.app.core.data.sources.Segment? = null
    private var autoSkippedAt = 0L
    /** The skip pill on screen, to notice an intro that was watched through rather than skipped. */
    private var offeredSkip: com.dipash.app.core.data.sources.Segment? = null
    private var offeredSkippedByHand = false
    private val recordSpeedSoon = Runnable { habits?.let { h -> val k = delayKey; val sp = speed; container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { h.recordSpeed(k, sp) } } }
    private fun learns(kind: com.dipash.app.core.data.sources.SegmentKind) =
        kind == com.dipash.app.core.data.sources.SegmentKind.Intro || kind == com.dipash.app.core.data.sources.SegmentKind.Recap
    /** Shows and episodes share a delay: "Show · S1 E2" → "Show". */
    private val delayKey by lazy { playable.title.substringBefore(" · ").trim() }
    private val audio by lazy { getSystemService(AudioManager::class.java) }

    // ---------- 1.7.1: age rating at the start ----------
    private var ageRating: AgeRating? = null
    private val ageSchedule = AgeSchedule()
    /** The first picture is on screen (not just "ready", which can come while the screen is still black). */
    private var pictureUp = false
    /** Where the wait went before the first frame (Playback info → Start); the video part is measured here. */
    private var startTiming = StartTiming()
    private var openedAt = 0L
    private lateinit var agePlate: LinearLayout
    private val ageTick = Runnable { refreshAge() }

    // ---------- Start label ([StartStep]): "Got one · warming it up", then "Here we go · …" until the picture ----------
    private lateinit var startLabel: TextView
    /** media3 has the video open: STATE_READY reached, or its tracks are known (onTracksChanged). */
    private var startOpened = false
    /** The opening failed (onPlayerError, or a video track no decoder can show). */
    private var startFailed = false
    /** Sound-only media: playing with no video track counts as started, since no frame will ever render. */
    private var soundStarted = false
    private var startShown: StartStep? = null
    private val startKind by lazy { StartStep.kindForKey(playable.key) }

    /** Shows, changes or hides the start label from the player's state now. Called from the player's callbacks only. */
    private fun refreshStart() {
        if (!::startLabel.isInitialized) return
        val pip = isInPictureInPictureMode
        val step = if (pip) null else StartStep.now(finding = false, playerOpen = true, opened = startOpened, picture = pictureUp || soundStarted, failed = startFailed)
        if (step == startShown) return
        startShown = step
        val still = AgePlate.reduceMotion(this)
        val label = startLabel
        label.animate().cancel()
        if (step == null) {
            if (pip || still || label.visibility != View.VISIBLE) label.visibility = View.GONE
            else label.animate().alpha(0f).setDuration(START_FADE_MS).withEndAction { label.visibility = View.GONE }.start()
            return
        }
        val text = step.text(startKind)
        if (still) { label.text = text; label.alpha = 1f; label.visibility = View.VISIBLE; return }
        if (label.visibility != View.VISIBLE) {
            label.text = text; label.alpha = 0f; label.visibility = View.VISIBLE
            label.animate().alpha(1f).setDuration(START_FADE_MS).start()
        } else {
            // Cross-fade: the old words out, the new ones in.
            label.animate().alpha(0f).setDuration(START_FADE_MS / 2).withEndAction {
                label.text = text
                label.animate().alpha(1f).setDuration(START_FADE_MS / 2).start()
            }.start()
        }
    }

    /** Shows, keeps or hides the rating in the top-left corner (see [AgeSchedule]). */
    private fun refreshAge() {
        val r = ageRating ?: return
        if (!::agePlate.isInitialized) return
        val can = pictureUp && player?.isPlaying == true && !controlsShowing && !isLocked && !isInPictureInPictureMode
        val wasVisible = ageSchedule.visible
        val ms = ageSchedule.update(android.os.SystemClock.uptimeMillis(), can)
        handler.removeCallbacks(ageTick)
        if (ms > 0) {
            if (!wasVisible) {
                AgePlate.bind(agePlate, r)
                agePlate.animate().cancel()
                agePlate.visibility = View.VISIBLE
                // The rating first, then each advice line rising in after it (Stagger).
                AgePlate.reveal(agePlate, AgePlate.reduceMotion(this))
            }
            handler.postDelayed(ageTick, ms)
        } else if (wasVisible || agePlate.visibility == View.VISIBLE) {
            agePlate.animate().cancel()
            if (!can) agePlate.visibility = View.GONE  // covered by the controls: away at once, back later
            else agePlate.animate().alpha(0f).setDuration(500).withEndAction { agePlate.visibility = View.GONE }.start()
        }
    }

    // ---------- Phase 15: devices ----------
    /** What the notification, lock screen, Bluetooth buttons and watches control (see [SessionPlayer]). */
    private var sessionPlayer: SessionPlayer? = null
    private val headphones = HeadphoneResume()
    private var screen = SecondScreen()
    private var presentation: ScreenPresentation? = null
    private lateinit var screenPill: TextView
    private lateinit var creditsPill: TextView
    /** "Smaller file?" after repeated re-buffering: a quiet offer, never a switch by itself. */
    private lateinit var lighterPill: TextView
    private val stalls = com.dipash.app.feature.streams.LighterFile.StallCounter()
    private var playedReady = false
    private var lastSeekAt = 0L
    /** A switch to a lighter file in progress: the file to go back to if the new one doesn't start. */
    private class PendingSwitch(val old: Playable, val option: com.dipash.app.feature.streams.LighterFile.Option, val offer: com.dipash.app.feature.streams.LighterFile.Offer, val wasPlaying: Boolean)
    /** A lighter file that connects but never gets going (keeps buffering) is given up after this long. */
    private val switchTimeout = Runnable { if (pendingSwitch != null) switchBack() }
    private var pendingSwitch: PendingSwitch? = null
    private var switchJob: kotlinx.coroutines.Job? = null
    /** The added subtitle's own key (without the video), so its saved fix can be looked up again after a switch. */
    private var sideSubKey: String? = null
    private val hideLighterPill = Runnable { if (::lighterPill.isInitialized) lighterPill.visibility = View.GONE }
    private var creditScenes: com.dipash.app.core.data.metadata.CreditScenes? = null
    private var creditsShown = false
    private val creditsTick = object : Runnable {
        override fun run() {
            val p = player ?: return
            val cs = creditScenes ?: return
            if (!creditsShown && CreditsCue.due(p.currentPosition, p.duration, markers.chapters)) {
                creditsShown = true
                creditsPill.text = "★  Stay · ${cs.line.replaceFirstChar { it.lowercase() }}"
                if (!isInPictureInPictureMode) creditsPill.visibility = View.VISIBLE
                handler.postDelayed({ creditsPill.visibility = View.GONE }, 10_000)
                return
            }
            if (!creditsShown) handler.postDelayed(this, 5_000)
        }
    }
    private lateinit var screenCover: TextView
    private val displays by lazy { getSystemService(android.hardware.display.DisplayManager::class.java) }
    private val hideScreenPill = Runnable { if (::screenPill.isInitialized) screenPill.visibility = View.GONE }
    private fun onScreen() = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) || isInPictureInPictureMode

    private val headphoneWatch = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>) {
            if (!prefs.resumeOnHeadphones || !headphones.pending) return
            val back = addedDevices.any { it.isSink && HeadphoneResume.isHeadphone(it.type) }
            val p = player ?: return
            if (headphones.shouldResume(android.os.SystemClock.elapsedRealtime(), back, !p.playWhenReady, onScreen())) {
                // Give Bluetooth a moment to take the audio route, so the first second doesn't come out of the speaker.
                handler.postDelayed({ if (player === p && !p.playWhenReady) { p.play(); flashNote("Headphones back · playing") } }, 700)
            }
        }
    }

    private val displayWatch = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = checkScreens(announce = true)
        override fun onDisplayRemoved(displayId: Int) = checkScreens(announce = false)
        override fun onDisplayChanged(displayId: Int) {}
    }

    // ---------- Phase 10: subtitle and sound studio ----------
    private lateinit var panel: CinemaPanel
    private val sound = SoundSettings()
    private val effects = SoundEffects()
    private var audioPrefs = com.dipash.app.core.data.settings.AudioPrefs()
    private var savedTracks: com.dipash.app.core.data.settings.TrackChoice? = null
    /** Delay belongs to this file only (else to the whole series). */
    private var delayForFile = false
    /** When recent subtitle lines started, for "Repeat last line". */
    private val cueStarts = ArrayDeque<Long>()
    private var lastRepeatAt = 0L
    private var repeatDepth = 0
    private var samplePreview = false
    private var onlineResults: List<com.dipash.app.core.data.subtitles.SubtitleResult>? = null
    /** Why the online search found nothing (no add-on, an add-on failed and why, none for this title, no IMDb id). */
    private var onlineProblem: String? = null
    private var onlineJob: kotlinx.coroutines.Job? = null
    /** The online subtitle being downloaded, and the one added last (shown as chosen in the panel). */
    private var onlineLoading: com.dipash.app.core.data.subtitles.SubtitleResult? = null
    private var onlineAdded: com.dipash.app.core.data.subtitles.SubtitleResult? = null
    private var onlineAutoTried = false
    /** An added subtitle Dipash draws itself (no reload of the video), the lines on screen, and whether it's hidden. */
    private var side: SideSubtitles? = null
    private var sideShown: List<DialogueIndex.Cue> = emptyList()
    private var sideOff = false
    /** Times the video was reloaded to add a subtitle (only the fallback for files Dipash can't read itself). */
    @androidx.annotation.VisibleForTesting internal var subtitleReloads = 0
    private val panelBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { panel.back() }
    }

    // ---------- Phase 12: expert tools ----------
    private val trail = WatchTrail()
    private var bookmarks: List<Long> = emptyList()
    /** Where the last session of this video stopped, when it was resumed from there. */
    private var lastSessionMs: Long? = null
    private var color = ColorAdjust()
    /** True while the GPU colour pipeline runs (set up before prepare, so switching it needs a quick restart). */
    private var effectsRunning = false
    private var colorBlocked = false
    /** The video's format has been checked for colour (once per start). */
    private var colorChecked = false
    /** True while the video track is switched off and on to add the colour stage (not a "no picture" problem). */
    private var addingColorStage = false
    /** Colour was switched off for this video because the phone failed to play it through the GPU pipeline. */
    private var colorFailed = false
    private var videoDecoder: String? = null
    private var audioDecoder: String? = null
    private var bandwidth = 0L
    private lateinit var statsView: TextView
    private val statsTick = object : Runnable {
        override fun run() {
            handler.removeCallbacks(this)
            val showOverlay = prefs.statsOverlay && !isInPictureInPictureMode && player != null
            statsView.visibility = if (showOverlay) View.VISIBLE else View.GONE
            if (showOverlay) statsView.text = statsText()
            val infoOpen = ::panel.isInitialized && panel.current?.title == INFO_TITLE
            if (infoOpen) panel.refresh()
            if (showOverlay || infoOpen) handler.postDelayed(this, 1000)
        }
    }
    private val applyColorSoon = Runnable { applyColorLive() }
    private val pipReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.getIntExtra(PIP_CMD, 0)) {
                1 -> seekBy(-seekStepMs)
                2 -> player?.let { if (it.isPlaying) it.pause() else it.play() }
                3 -> seekBy(seekStepMs)
            }
            updatePipActions()
        }
    }

    // ---------- Phase 11: navigation and tools ----------
    private val ab = AbRepeat()
    private val dream = DreamTimer()
    private lateinit var abPill: TextView
    private lateinit var nextRow: LinearLayout
    private lateinit var stayButton: TextView
    private lateinit var preview: LinearLayout
    private lateinit var previewImage: android.widget.ImageView
    private lateinit var previewTime: TextView
    private var previewJob: kotlinx.coroutines.Job? = null
    private var previewWanted = -1L
    /** Seconds left on the next-episode countdown, or −1 when none is running. */
    private var countdown = -1
    private var countdownDismissed = false
    private val nextText by lazy { "Next episode · ${playable.nextLabel.orEmpty()}  ›" }
    private val abTick = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (!ab.active || !p.isPlaying) return
            ab.loopTarget(p.currentPosition)?.let { p.seekTo(it) }
            // Sleep until B is due instead of checking ten times a second.
            val toB = ((ab.b!! - p.currentPosition) / p.playbackParameters.speed).toLong()
            handler.postDelayed(this, toB.coerceIn(16, 1000))
        }
    }
    private val dreamTick = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (dream.choice == null) { p.volume = 1f; updateTimerLabel(); return }
            val rem = dreamRemaining()
            if (dream.due(rem)) {
                p.volume = 1f
                p.pause()
                dream.set(null, android.os.SystemClock.elapsedRealtime())
                save()
                updateTimerLabel()
                // Let the phone sleep: nothing is playing any more.
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); playerView.keepScreenOn = false
                flashNote("Dream Timer · paused")
                return
            }
            p.volume = dream.volume(rem)
            updateTimerLabel()
            val delay = when {
                rem != null && rem < DreamTimer.FADE_MS -> 250L
                // The countdown label is only on screen with the controls; otherwise wake just before the fade.
                !controlsShowing && rem != null -> (rem - DreamTimer.FADE_MS).coerceIn(1_000, 60_000)
                else -> 1_000L
            }
            handler.postDelayed(this, delay)
        }
    }

    // ---------- Phase 9: everyday control ----------
    private var prefs = com.dipash.app.core.data.settings.PlayerPrefs()
    private lateinit var gestures: GestureLayer
    private lateinit var speedLabel: TextView
    private lateinit var fitLabel: TextView
    private lateinit var remaining: TextView
    /** Time left, total length or when it ends (kept in PlayerPrefs.timeLabel). */
    private var timeLabel = TimeLabel.Remaining
    private lateinit var clockView: TextView
    /** Subtitle auto-sync: dialogue loudness from the sound chain, and what the chosen subtitle showed. */
    private val speechMeter = SpeechMeter()
    private val autoSync = AutoSyncSession()
    /** The added subtitle track being synced (its id), so a change of track starts again. */
    private var autoSyncTrack: String? = null
    /** "Listening…", "Moved −2.1 s", "In step", "Couldn't tell", shown in Subtitles → Adjust. */
    @androidx.annotation.VisibleForTesting internal var autoSyncState: String? = null
    /** The last automatic move, for Undo. */
    private var autoSyncMoved: Long? = null
    /** Added subtitles Dipash draws: the whole file is known, so speed and shift are found together (TimelineSync). */
    private var timelineSync: TimelineSync? = null
    /** Playing time since the added subtitle was picked (the give-up clock). */
    private var timelinePlayedMs = 0L
    private var timelineBusy = false
    /** The speed and shift before the last automatic move, for Undo. */
    private var timelineUndo: Pair<Double, Long>? = null
    /**
     * Auto-sync's fix for the added subtitle, kept apart from the user's own timing (subtitleDelay) and saved with the
     * subtitle itself (its link or file), so another subtitle never inherits it: line f shows at
     * f·sideScale + sideAutoMs + the user's delay (sideScale 25/23.976 for PAL-timed files).
     */
    @androidx.annotation.VisibleForTesting internal var sideScale = 1.0
    @androidx.annotation.VisibleForTesting internal var sideAutoMs = 0L
    /** The added subtitle's link or file, the key its auto-sync fix is saved under. */
    private var sideKey: String? = null
    private val syncStore by lazy { getSharedPreferences("subtitle_sync", MODE_PRIVATE) }
    /** Subtitle menu: languages outside the preferred ones are listed too. */
    private var showAllSubtitleLanguages = false
    private var speed = 1f
    private var boostFrom = -1f
    private val seekHistory = SeekHistory()
    private var seekDragStart = -1L
    private var seekDragOffset = 0L
    private var scrubFrom = -1L
    private var picture = PictureMode.Fit
    private var customScale = 1f
    private var panX = 0f
    private var panY = 0f
    private var retries = 0
    private var softwareDecoder = false
    private val seekStepMs get() = prefs.seekStepSec * 1000L
    private val contentFrame by lazy { playerView.findViewById<androidx.media3.ui.AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame) }
    private val retry = Runnable { player?.let { if (it.playerError != null) it.prepare() } }
    private val progressTick = object : Runnable {
        override fun run() { updateTimes(); if (controlsShowing && player?.isPlaying == true) handler.postDelayed(this, 500) }
    }
    private val network = object : android.net.ConnectivityManager.NetworkCallback() {
        // Back online: try straight away instead of waiting for the next retry.
        override fun onAvailable(n: android.net.Network) { handler.post { if (player?.playerError != null) { handler.removeCallbacks(retry); retry.run() } } }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val saveTick = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (!p.isPlaying) return
            trail.sample(p.currentPosition)
            pollWho()
            // The database write is the costly part: every 15 s while playing, and once on every pause.
            if (android.os.SystemClock.elapsedRealtime() - lastSaveAt >= 15_000) save(tick = true)
            handler.postDelayed(this, 5000)
        }
    }
    /**
     * The corner pill: "Skip intro / recap / preview" in marked parts, "Next episode" at the credits (or near the end
     * when nothing is marked), and the opt-in countdown.
     */
    private val nextTick = object : Runnable {
        override fun run() {
            val p = player
            if (p != null) {
                val d = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
                val pos = p.currentPosition
                val hidden = isLocked || isInPictureInPictureMode || (::panel.isInitialized && panel.isOpen)
                val offered = offeredSkip
                val nowAction = CornerLogic.at(markers, pos, d, playable.nextLabel != null)
                if (offered != null && (nowAction as? CornerAction.Skip)?.segment != offered) {
                    // The pill went away: if the intro simply played to its end, the user watched it.
                    if (!offeredSkippedByHand && pos in (offered.endMs - 2_000)..(offered.endMs + 8_000)) {
                        habits?.let { h -> val k = delayKey; container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { h.resetSkip(k, offered.kind.name) } }
                    }
                    offeredSkip = null
                }
                val autoSeg = (nowAction as? CornerAction.Skip)?.segment
                if (autoSeg != null && autoSeg != autoSkipped && learns(autoSeg.kind) && habits?.autoSkip(delayKey, autoSeg.kind.name) == true && !isLocked) {
                    autoSkipped = autoSeg
                    autoSkippedAt = android.os.SystemClock.elapsedRealtime()
                    seekHistory.record(pos, autoSeg.endMs)
                    p.seekTo(autoSeg.endMs)
                    flashNote("Skipped the ${autoSeg.kind.name.lowercase()}, as you usually do for this show · go back to watch it")
                    handler.removeCallbacks(this)
                    handler.postDelayed(this, 500)
                    return
                }
                if (nowAction is CornerAction.Skip && offeredSkip == null) { offeredSkip = nowAction.segment; offeredSkippedByHand = false }
                when (val action = if (hidden) null else nowAction) {
                    is CornerAction.Skip -> {
                        skipTarget = action.segment
                        skipButton.text = action.segment.kind.skipLabel + "  ›"
                        skipButton.visibility = View.VISIBLE
                        nextRow.visibility = View.GONE
                        resetCountdown()
                    }
                    CornerAction.Next -> {
                        skipButton.visibility = View.GONE
                        nextRow.visibility = View.VISIBLE
                        updateCountdown(p, d, pos)
                    }
                    null -> { skipButton.visibility = View.GONE; nextRow.visibility = View.GONE; resetCountdown() }
                }
            }
            handler.removeCallbacks(this)
            // Only while playing, and only as often as something can change: seeks and play/pause re-run it.
            if (p != null && p.isPlaying) {
                val d = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
                val hidden = isLocked || isInPictureInPictureMode || (::panel.isInitialized && panel.isOpen)
                val wait = if (hidden) 1_000L else CornerSchedule.nextCheckIn(markers, p.currentPosition, d, playable.nextLabel != null, p.playbackParameters.speed)
                if (wait != null) handler.postDelayed(this, wait)
            }
        }
    }
    private val hideIndicator = Runnable { indicator.visibility = View.GONE; seekTotal = 0 }

    /** [StartWatchdog]: no picture in time after one-tap Play, so the app tries the next best source (once). */
    private val startWatch = Runnable {
        val p = player ?: return@Runnable
        if (isFinishing) return@Runnable
        val busy = isInPictureInPictureMode || (::panel.isInitialized && panel.isOpen)
        if (!StartWatchdog.shouldSwitch(pictureUp, p.playWhenReady, p.playbackState == Player.STATE_READY, busy)) return@Runnable
        setResult(RESULT_SLOW_START, Intent().putExtra(EXTRA_POSITION, p.currentPosition))
        finish()
    }
    private var checkedPlaceholder = false
    private var placeholderPlayed = false
    private val hideUnlock = Runnable { unlockButton.visibility = View.GONE }

    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::addSubtitleFile) }

    /** On a TV, Back first hides the controls, then leaves (phones keep Back = leave). */
    private val isTv by lazy {
        (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
    }
    private val controlsBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { playerView.hideController() }
    }

    private val lockedBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { flashUnlock(); toast("Screen locked: tap the lock to unlock") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.dipash.app.core.diagnostics.CrashLog.note("Player: opening (${intent.getStringExtra(EXTRA_ORIGIN) ?: "link"})")
        playable = Playable(
            uri = intent.getStringExtra(EXTRA_URI).orEmpty(),
            title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
            key = intent.getStringExtra(EXTRA_KEY) ?: intent.getStringExtra(EXTRA_URI).orEmpty(),
            origin = intent.getStringExtra(EXTRA_ORIGIN) ?: "Link",
            headers = intent.getStringArrayListExtra(EXTRA_HEADERS).orEmpty().chunked(2).filter { it.size == 2 }.associate { it[0] to it[1] },
            subtitles = intent.getStringArrayListExtra(EXTRA_SUBS).orEmpty().chunked(2).filter { it.size == 2 }.map { it[0] to it[1].ifEmpty { null } },
            nextLabel = intent.getStringExtra(EXTRA_NEXT),
            note = intent.getStringExtra(EXTRA_NOTE),
            canSwitch = intent.getBooleanExtra(EXTRA_SWITCH, false),
            startMs = intent.getLongExtra(EXTRA_START, -1).takeIf { it >= 0 },
            release = intent.getStringExtra(EXTRA_RELEASE),
            ageRating = intent.getStringExtra(EXTRA_AGE),
            timing = StartTiming.decode(intent.getStringExtra(EXTRA_TIMING)),
            watchdog = intent.getBooleanExtra(EXTRA_WATCHDOG, false),
            year = intent.getStringExtra(EXTRA_YEAR),
            expectDurationMs = intent.getLongExtra(EXTRA_EXPECT_DURATION, 0),
            why = intent.getStringExtra(EXTRA_WHY),
        )
        startTiming = playable.timing ?: StartTiming()
        openedAt = android.os.SystemClock.elapsedRealtime()
        if (playable.watchdog && playable.canSwitch && savedInstanceState == null) handler.postDelayed(startWatch, StartWatchdog.LIMIT_MS)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        onBackPressedDispatcher.addCallback(this, lockedBack)
        onBackPressedDispatcher.addCallback(this, controlsBack)
        onBackPressedDispatcher.addCallback(this, panelBack)
        setContentView(buildViews())

        // Follow the saved subtitle style live, so changes apply to the video that is playing.
        lifecycleScope.launch {
            container.settings.settings.map { it.subtitles }.distinctUntilChanged().collect { subtitleStyle = it; applySubtitleStyle(it) }
        }
        lifecycleScope.launch {
            container.settings.settings.map { it.player }.distinctUntilChanged().collect { applyPlayerPrefs(it) }
        }
        lifecycleScope.launch {
            container.settings.settings.map { it.audio }.distinctUntilChanged().collect { applySound(it) }
        }
        runCatching { getSystemService(android.net.ConnectivityManager::class.java).registerDefaultNetworkCallback(network) }
        androidx.core.content.ContextCompat.registerReceiver(this, pipReceiver, android.content.IntentFilter(PIP_ACTION), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        audio.registerAudioDeviceCallback(headphoneWatch, handler)
        displays.registerDisplayListener(displayWatch, handler)
        lifecycleScope.launch {
            // The resume position comes from the database: ask for it now, alongside the settings reads.
            val savedAsync = async(kotlinx.coroutines.Dispatchers.IO) { container.playback.get(playable.key) }
            // Where the user's own server says they stopped (e.g. on the TV): asked at the same time, waited for 0.8 s at most.
            val serverAsync = async(kotlinx.coroutines.Dispatchers.IO) {
                if (playable.startMs != null) null else kotlinx.coroutines.withTimeoutOrNull(800) { container.sources.resumePoint(playable.key) }
            }
            val prefs = container.settings.settings.first()
            applySubtitleStyle(prefs.subtitles)
            audioLanguages = prefs.audioLanguages
            autoSubtitles = prefs.autoSubtitles
            applyPlayerPrefs(prefs.player)
            softwareDecoder = prefs.player.softwareDecoder
            // Custom framing belongs to one video; a new one starts from Fit.
            picture = PictureMode.parse(prefs.player.pictureMode).takeIf { it != PictureMode.Custom } ?: PictureMode.Fit
            speed = if (prefs.player.rememberSpeed) container.settings.storedSpeed(delayKey)
                ?: (if (prefs.player.assistant) container.assistant.learnedSpeed() else null)?.also { assistantSpeed = true }
                ?: 1f
            else 1f
            audioPrefs = prefs.audio
            sound.apply(prefs.audio)
            if (prefs.audio.rememberTracks) savedTracks = container.settings.tracks(delayKey)
            // A language the user keeps choosing by hand comes first for titles with no choice of their own.
            if (prefs.player.assistant && savedTracks?.audio == null) {
                assistantAudio = container.assistant.learnedAudio()?.takeIf { l -> audioLanguages.firstOrNull()?.let { it.substringBefore('-').equals(l, true) } != true }
            }
            val fileDelay = container.settings.fileSubtitleDelay(playable.key)
            delayForFile = fileDelay != null
            subtitleDelay.us = (fileDelay ?: container.settings.subtitleDelay(delayKey)) * 1000
            color = ColorAdjust.decode(prefs.player.color)
            bookmarks = container.settings.bookmarks(playable.key)
            ageRating = AgeRating.decode(playable.ageRating)
            AgeRating.titleOf(playable.key)?.let { id ->
                // Remember it, so resuming from Watch shows it too; or find the one remembered from an earlier play.
                if (playable.ageRating != null) container.settings.setAgeRating(id, playable.ageRating!!)
                else ageRating = AgeRating.decode(container.settings.ageRating(id))
                // Never played from its page before: ask TMDB once, in the background, and remember it.
                if (ageRating == null) lifecycleScope.launch {
                    val type = if (playable.key.count { it == ':' } >= 2) com.dipash.app.core.model.TitleType.Series else com.dipash.app.core.model.TitleType.Movie
                    val found = runCatching { container.tmdb.certificationFor(type, id) }.getOrNull() ?: return@launch
                    val code = found.encoded()
                    container.settings.setAgeRating(id, code)
                    if (ageRating == null) { ageRating = AgeRating.decode(code); refreshAge() }
                }
            }
            val saved = savedAsync.await()
            val choice = com.dipash.app.core.data.sources.ResumeChoice.pick(playable.startMs, saved?.positionMs, saved?.finished == true, saved?.updatedAt, serverAsync.await())
            val start = choice.positionMs
            if (choice.fromServer) resumeFrom = playable.origin
            lastSessionMs = saved?.takeIf { !it.finished && it.positionMs > 30_000 }?.positionMs
            startPlayback(start)
            checkScreens(announce = true)
            // Markers from the user's own server, when it has them; asked once, after playback has started.
            loadMarkers()
        }
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).roundToInt()

    private fun iconButton(icon: Int, description: String, onClick: (View) -> Unit) = ImageButton(this).apply {
        setImageResource(icon)
        contentDescription = description
        // Quiet round glass buttons, in the app's style.
        background = TvFocus.ring(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x33FFFFFF) }, 0f, dp(3), oval = true)
        setColorFilter(Color.WHITE)
        setPadding(dp(11), dp(11), dp(11), dp(11))
        setOnClickListener { onClick(it) }
    }

    private fun roundSlot(v: View) = LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(10) }

    private val uiFont: Typeface? by lazy { runCatching { ResourcesCompat.getFont(this, R.font.manrope) }.getOrNull() }
    private val titleFont: Typeface? by lazy { runCatching { ResourcesCompat.getFont(this, R.font.dm_serif_display) }.getOrNull() }

    private fun buildViews(): View {
        playerView = (layoutInflater.inflate(R.layout.dipash_player, null) as PlayerView).apply { keepScreenOn = true }
        bindControls()
        // "Show · S1 E2 · Episode" reads as a serif heading with a quieter line under it.
        val heading = playable.title.substringBefore(" · ")
        val subline = playable.title.substringAfter(" · ", "").ifEmpty { null }
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@PlayerActivity).apply {
                text = heading
                setTextColor(Color.WHITE)
                textSize = 20f
                titleFont?.let { typeface = it }
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            if (subline != null) addView(TextView(this@PlayerActivity).apply {
                text = subline
                setTextColor(0xCCF1EEE7.toInt())
                textSize = 13f
                uiFont?.let { typeface = it }
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        streamLine = TextView(this).apply {
            text = playable.note.orEmpty()
            setTextColor(0xFFE6C27A.toInt())
            textSize = 12f
            uiFont?.let { typeface = it }
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            visibility = if (playable.note.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
        titles.addView(streamLine)
        val back = iconButton(androidx.media3.ui.R.drawable.exo_ic_chevron_left, "Back") { finish() }.apply { background = null; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // A soft fade from the top instead of a flat grey band.
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xB3000000.toInt(), 0x00000000))
            setPadding(dp(8), dp(10), dp(16), dp(28))
            addView(back, LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4) })
            clockView = TextView(this@PlayerActivity).apply {
                setTextColor(0xE6F1EEE7.toInt())
                textSize = 15f
                uiFont?.let { typeface = it }
                visibility = View.GONE
                contentDescription = "Current time"
            }
            addView(clockView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8); marginEnd = dp(8) })
            // Who's in this: one tap, without opening a menu. (Save this moment is the labelled Moment action below.)
            if (castAvailable()) addView(iconButton(R.drawable.ic_people, "Who's in this") { openPanel(peoplePage()) }, roundSlot(this))
        }
        // Keep the top bar clear of the camera cutout and status bar area.
        ViewCompat.setOnApplyWindowInsetsListener(topBar) { v, insets ->
            val i = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.setPadding(dp(8) + i.left, dp(10) + i.top, dp(16) + i.right, dp(28))
            insets
        }
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
            controlsShowing = v == View.VISIBLE
            controlsBack.isEnabled = isTv && controlsShowing && !isLocked
            // Who's who cards stay out of the way of the controls; a waiting one may show once they hide.
            if (controlsShowing) whoOverlay?.hide() else handler.postDelayed({ pollWho() }, 400)
            if (controlsShowing) refreshAge() else handler.postDelayed({ refreshAge() }, 300)
            topBar.visibility = if (isLocked || prefs.immersive) View.GONE else v
            handler.removeCallbacks(progressTick)
            if (controlsShowing) handler.post(progressTick)
            if (controlsShowing && dream.choice != null) { handler.removeCallbacks(dreamTick); handler.post(dreamTick) }
            updateSubtitlePosition()
        })
        gestures = GestureLayer(this, this).apply {
            addView(playerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        }
        indicator = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(22), dp(12), dp(22), dp(12))
            background = GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(0xCC101116.toInt()) }
            visibility = View.GONE
        }
        unlockButton = iconButton(R.drawable.ic_lock_open, "Unlock screen") { unlock() }.apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xCC101116.toInt()) }
            visibility = View.GONE
        }
        nextButton = TextView(this).apply {
            text = nextText
            setTextColor(0xFF101116.toInt())
            textSize = 15f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(22), dp(13), dp(22), dp(13))
            // Champagne pill: the one accent on screen.
            background = TvFocus.ring(GradientDrawable().apply { cornerRadius = dp(26).toFloat(); setColor(0xFFE6C27A.toInt()) }, dp(26).toFloat(), dp(3), color = Color.WHITE)
            isFocusable = true
            visibility = View.GONE
            setOnClickListener { playNext() }
        }
        skipButton = TextView(this).apply {
            text = "Skip intro  ›"
            setTextColor(0xFF101116.toInt())
            textSize = 15f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(22), dp(13), dp(22), dp(13))
            background = TvFocus.ring(GradientDrawable().apply { cornerRadius = dp(26).toFloat(); setColor(0xFFE6C27A.toInt()) }, dp(26).toFloat(), dp(3), color = Color.WHITE)
            isFocusable = true
            visibility = View.GONE
            setOnClickListener {
                skipTarget?.let { seg ->
                    player?.let { p -> seekHistory.record(p.currentPosition, seg.endMs); p.seekTo(seg.endMs) }
                    if (learns(seg.kind)) { offeredSkippedByHand = true; habits?.let { h -> val k = delayKey; container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { h.recordSkip(k, seg.kind.name) } } }
                }
                visibility = View.GONE
            }
        }
        stayButton = TextView(this).apply {
            text = "Stay"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(20), dp(13), dp(20), dp(13))
            background = TvFocus.ring(GradientDrawable().apply { cornerRadius = dp(26).toFloat(); setColor(0xCC101116.toInt()); setStroke(dp(1), 0x40F1EEE7) }, dp(26).toFloat(), dp(3), color = Color.WHITE)
            isFocusable = true
            visibility = View.GONE
            setOnClickListener { countdownDismissed = true; resetCountdown() }
        }
        nextRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            addView(stayButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) })
            addView(nextButton)
        }
        nextButton.visibility = View.VISIBLE
        abPill = TextView(this).apply {
            setTextColor(0xFF101116.toInt())
            textSize = 13f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(0xE6E6C27A.toInt()) }
            visibility = View.GONE
            contentDescription = "A-B repeat. Tap to stop"
            setOnClickListener { ab.clear(); updateAb(); flashNote("A-B repeat off") }
        }
        statsView = TextView(this).apply {
            setTextColor(0xFFE8E6E1.toInt())
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setLineSpacing(0f, 1.1f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(0xB3000000.toInt()) }
            visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        previewImage = android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) { outline.setRoundRect(0, 0, view.width, view.height, dp(10).toFloat()) }
            }
            visibility = View.GONE
        }
        previewTime = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            maxLines = 2
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        preview = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(2))
            background = GradientDrawable().apply { cornerRadius = dp(13).toFloat(); setColor(0xE6121318.toInt()) }
            visibility = View.INVISIBLE
            addView(previewImage, LinearLayout.LayoutParams(dp(176), dp(99)))
            addView(previewTime, LinearLayout.LayoutParams(dp(184), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        screenPill = TextView(this).apply {
            setTextColor(0xFF101116.toInt())
            textSize = 14f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = TvFocus.ring(GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(0xFFE6C27A.toInt()) }, dp(22).toFloat(), dp(3), color = Color.WHITE)
            isFocusable = true
            visibility = View.GONE
            setOnClickListener { visibility = View.GONE; showOnScreen(true) }
        }
        creditsPill = TextView(this).apply {
            setTextColor(0xFF101116.toInt())
            textSize = 14f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = TvFocus.ring(GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(0xFFE6C27A.toInt()) }, dp(22).toFloat(), dp(3), color = Color.WHITE)
            isFocusable = true
            visibility = View.GONE
            contentDescription = "After-credits scene"
            setOnClickListener { visibility = View.GONE }
        }
        lighterPill = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = TvFocus.ring(GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(0xCC101116.toInt()) }, dp(22).toFloat(), dp(3), color = Color.WHITE)
            isFocusable = true
            visibility = View.GONE
            text = "Keeps stopping to load · Smaller file?  ›"
            contentDescription = "Try a smaller file"
            setOnClickListener { visibility = View.GONE; openPanel(smallerPage()) }
        }
        agePlate = AgePlate.build(this, uiFont)
        startLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = if (isTv) 16f else 14f
            typeface = when {
                uiFont != null && android.os.Build.VERSION.SDK_INT >= 28 -> Typeface.create(uiFont, 600, false)
                uiFont != null -> Typeface.create(uiFont, Typeface.BOLD)
                else -> Typeface.DEFAULT_BOLD
            }
            val h = if (isTv) dp(20) else dp(16); val v = if (isTv) dp(10) else dp(8)
            setPadding(h, v, h, v)
            background = GradientDrawable().apply { cornerRadius = dp(40).toFloat(); setColor(0xA6000000.toInt()) }
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        screenCover = TextView(this).apply {
            setTextColor(0xCCF1EEE7.toInt())
            textSize = 15f
            gravity = Gravity.CENTER
            uiFont?.let { typeface = it }
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
        }
        contentFrame.addView(screenCover, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(gestures, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(statsView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply { topMargin = dp(14); marginStart = dp(14) })
            addView(preview, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))
            addView(abPill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(18) })
            addView(agePlate, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply { topMargin = dp(28); marginStart = dp(36) })
            addView(screenPill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply { topMargin = dp(76); marginEnd = dp(24) })
            addView(creditsPill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(84) })
            addView(nextRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(32); bottomMargin = dp(96)
            })
            addView(skipButton, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(32); bottomMargin = dp(96)
            })
            addView(lighterPill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
                marginEnd = dp(24); topMargin = dp(84)
            })
            addView(indicator, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            addView(startLabel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = if (isTv) dp(72) else dp(64) })
            addView(unlockButton, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER_VERTICAL or Gravity.START).apply { marginStart = dp(32) })
        }.also { root ->
            whoOverlay = WhoCardsOverlay(this, root, lifecycleScope, uiFont, touch = !isTv) { m -> openWhoAt(m) }
            panel = CinemaPanel(this, root).apply {
                onClosed = {
                    handler.postDelayed({ pollWho() }, 400)
                    panelBack.isEnabled = false
                    blockFocusBehindPanel(false)
                    if (samplePreview) { samplePreview = false; playerView.subtitleView?.setCues(player?.currentCues?.cues ?: emptyList()) }
                }
            }
        }
    }

    private fun applySubtitleStyle(st: SubtitleStyle) {
        subtitleLook.extraSpacing = st.spacing.extra
        if (!::playerView.isInitialized) return
        playerView.subtitleView?.let { styleSubtitles(it, st) }
        presentation?.subtitles?.let { styleSubtitles(it, st) }
        updateSubtitlePosition()
    }

    private fun styleSubtitles(view: SubtitleView, st: SubtitleStyle) {
        view.apply {
            // The user's choice wins over colours and sizes written into the subtitle file: [SubtitleLook] has already
            // removed the file's styling from each line, and keeps the line spacing it added.
            setApplyEmbeddedStyles(true)
            setApplyEmbeddedFontSizes(false)
            setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * st.size.scale)
            val w = if (st.bold) Typeface.BOLD else Typeface.NORMAL
            val face = when (st.font) {
                com.dipash.app.core.data.settings.SubtitleFont.Sans -> Typeface.create(Typeface.DEFAULT, w)
                com.dipash.app.core.data.settings.SubtitleFont.Rounded -> Typeface.create(uiFont ?: Typeface.DEFAULT, w)
                com.dipash.app.core.data.settings.SubtitleFont.Serif -> Typeface.create(Typeface.SERIF, w)
                com.dipash.app.core.data.settings.SubtitleFont.Condensed -> Typeface.create("sans-serif-condensed", w)
            }
            val box = ((st.boxOpacity.coerceIn(0, 100) * 255 / 100) shl 24) or st.box.rgb
            setStyle(
                CaptionStyleCompat(
                    st.color.argb,
                    if (st.edge == SubtitleEdge.Box) box else Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    when (st.edge) {
                        SubtitleEdge.Shadow -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                        SubtitleEdge.Outline -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
                        SubtitleEdge.Raised -> CaptionStyleCompat.EDGE_TYPE_RAISED
                        SubtitleEdge.Box, SubtitleEdge.None -> CaptionStyleCompat.EDGE_TYPE_NONE
                    },
                    Color.BLACK,
                    face,
                )
            )
        }
    }

    /** The chosen height, raised above the time bar and buttons while they show, so lines never sit behind them. */
    private fun updateSubtitlePosition() {
        if (!::playerView.isInitialized) return
        val view = playerView.subtitleView ?: return
        val base = subtitleStyle.position / 100f
        val bar = playerView.findViewById<View>(androidx.media3.ui.R.id.exo_bottom_bar)
        val lift = if (controlsShowing && !isLocked && bar != null && playerView.height > 0) (bar.height + dp(6)).toFloat() / playerView.height else 0f
        view.setBottomPaddingFraction(maxOf(base, lift))
    }

    private fun buildItem(): MediaItem {
        val lower = playable.uri.lowercase()
        val streamSubs = playable.subtitles.mapIndexed { i, (url, lang) ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
                .setId("$ADDED_SUB$i")
                .setMimeType(PlayerMath.subtitleMime(Uri.parse(url).path.orEmpty()) ?: MimeTypes.APPLICATION_SUBRIP)
                .setLanguage(lang)
                .setLabel(lang?.let { "$it ${i + 1}" } ?: "Subtitle ${i + 1}")
                .build()
        }
        return MediaItem.Builder()
            .setUri(Uri.parse(playable.uri))
            // The notification, lock screen and watches show "Show" over "S1 E2 · Episode" (or the source for films).
            .setMediaMetadata(MediaMetadata.Builder()
                .setTitle(playable.title.substringBefore(" · "))
                .setArtist(playable.title.substringAfter(" · ", "").ifEmpty { playable.origin })
                .setDisplayTitle(playable.title)
                .build())
            .setSubtitleConfigurations(streamSubs + extraSubtitles)
            .apply {
                when {
                    "m3u8" in lower -> setMimeType(MimeTypes.APPLICATION_M3U8)
                    ".mpd" in lower -> setMimeType(MimeTypes.APPLICATION_MPD)
                }
            }
            .build()
    }

    private fun startPlayback(startMs: Long) {
        handler.removeCallbacks(saveTick); handler.removeCallbacks(nextTick); handler.removeCallbacks(retry)
        handler.removeCallbacks(abTick); handler.removeCallbacks(dreamTick)
        // A fresh opening before any picture (first start, or a restart such as another decoder): "warming it up" again.
        if (!pictureUp) { startOpened = false; startFailed = false; refreshStart() }
        // Through the app's own connection, so video uses the same DNS (OpenDNS by default) as everything else.
        val http = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(container.playerHttp)
            .setUserAgent(Http.USER_AGENT)
            // Streams from the user's own servers need their session header, also when resumed from history.
            .setDefaultRequestProperties(container.sources.headersFor(playable.uri) + playable.headers)
        // Network-folder (smb://) files are read by Dipash's SMB reader; everything else as usual.
        val data: androidx.media3.datasource.DataSource.Factory =
            if (playable.uri.startsWith("smb://")) com.dipash.app.core.data.sources.SmbDataSource.Factory(container.smb)
            else DefaultDataSource.Factory(this, http)
        val exo = ExoPlayer.Builder(this, DipashRenderersFactory(this, subtitleDelay, softwareDecoder, sound, subtitleLook, speechMeter))
            .setMediaSourceFactory(DefaultMediaSourceFactory(data))
            // A deeper buffer than the default rides out slow patches on debrid and server streams. Memory stays
            // capped by the default byte limit, so big REMUX files simply buffer fewer seconds. Playback starts after
            // 1 s is buffered (Media3's default; was 2 s) for a quicker first frame; after a stall it waits for 4 s.
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .apply {
                        // Settings → Player → Buffer: Normal (30–90 s) or Large (1–4 min, with more memory allowed).
                        val b = BufferSize.parse(prefs.buffer)
                        setBufferDurationsMs(b.minMs, b.maxMs, 1_000, 4_000)
                        if (b.targetBytes > 0) setTargetBufferBytes(b.targetBytes)
                    }
                    .build()
            )
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(seekStepMs)
            .setSeekForwardIncrementMs(seekStepMs)
            .build()
        // Start with the preferred audio language (e.g. English, else the Hindi dub); the audio menu can still switch.
        if (audioLanguages.isNotEmpty()) {
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setPreferredAudioLanguages(*audioLanguages.toTypedArray()).build()
        }
        // Subtitles on from the start, in the user's languages, when they asked for that.
        if (autoSubtitles && audioLanguages.isNotEmpty()) {
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .setPreferredTextLanguages(*audioLanguages.toTypedArray())
                .setSelectUndeterminedTextLanguage(false)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()
        }
        assistantAudio?.let { l -> exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setPreferredAudioLanguages(*(listOf(l) + audioLanguages).distinct().toTypedArray()).build() }
        // This series' own choice (e.g. English audio, subtitles off) wins over the general preference.
        savedTracks?.let { t ->
            val b = exo.trackSelectionParameters.buildUpon()
            t.audio?.let { b.setPreferredAudioLanguages(*(listOf(it) + audioLanguages).distinct().toTypedArray()) }
            if (!t.textOn) b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            else {
                b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                t.text?.let { b.setPreferredTextLanguage(it) }
            }
            exo.trackSelectionParameters = b.build()
        }
        player = exo
        // A rebuilt player (another source, a colour-pipeline restart) keeps an added subtitle drawn by Dipash.
        if (side != null) exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        playerView.player = exo
        if (screen.playingThere) presentation?.let { exo.setVideoSurfaceView(it.surface) }
        sessionPlayer = SessionPlayer(exo) { onScreen() }.also { PlaybackService.attach(this, it) }
        exo.setPlaybackSpeed(speed)
        exo.skipSilenceEnabled = audioPrefs.skipSilence
        effects.attach(exo.audioSessionId, audioPrefs)
        cueStarts.clear()
        exo.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) { effects.attach(audioSessionId, audioPrefs) }
            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                // An added subtitle Dipash draws: the player's (empty) cues must not clear it.
                if (side != null) { handler.post { if (side != null) renderSide(sideShown) }; return }
                presentation?.subtitles?.setCues(cueGroup.cues)
                if (autoSyncTrack != null) autoSync.cues(cueGroup.cues.isNotEmpty(), exo.currentPosition)
                seenCue(cueGroup.cues.mapNotNull { it.text?.toString() }.joinToString(" "), exo.currentPosition)
                if (cueGroup.cues.isEmpty()) return
                val pos = exo.currentPosition
                // Seeking back drops lines after the new position; a new line is one that starts at least 0.4 s later.
                while (cueStarts.isNotEmpty() && cueStarts.last() > pos + 500) cueStarts.removeLast()
                if (cueStarts.isEmpty() || pos - cueStarts.last() > 400) { cueStarts.addLast(pos); while (cueStarts.size > 40) cueStarts.removeFirst() }
            }
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) { presentation?.setVideoSize(videoSize); handler.post { applyPicture() } }
            override fun onPlaybackStateChanged(state: Int) {
                updateScreenOn()
                if (state == Player.STATE_READY && pendingSwitch != null) switchDone()
                if (state == Player.STATE_READY) playedReady = true
                if (state == Player.STATE_BUFFERING && playedReady && pendingSwitch == null) noteStall()
                if (state == Player.STATE_READY && retries > 0) { retries = 0; flashNote("Back on") }
                if (state == Player.STATE_READY) { startOpened = true; refreshStart() }
                if (state == Player.STATE_READY && !reportedStart) { reportedStart = true; report(com.dipash.app.core.data.sources.PlaybackEvent.Start) }
                if (state == Player.STATE_READY && !checkedMomentLength) { checkedMomentLength = true; checkMomentLength() }
                // One-tap Play got the add-on's short "not available" clip instead of the video: try the next source.
                if (state == Player.STATE_READY && !checkedPlaceholder && playable.watchdog && playable.canSwitch) {
                    checkedPlaceholder = true
                    val d = player?.duration?.takeIf { it != C.TIME_UNSET } ?: 0L
                    if (StartWatchdog.isPlaceholder(d, playable.expectDurationMs)) {
                        placeholderPlayed = true
                        com.dipash.app.core.diagnostics.CrashLog.note("Player: ${playable.origin} sent a ${d / 1000} s clip; trying the next source")
                        setResult(RESULT_PLACEHOLDER, Intent().putExtra(EXTRA_POSITION, playable.startMs ?: 0L))
                        finish()
                    }
                }
                if (state == Player.STATE_ENDED) {
                    // The opt-in countdown carries on to the next episode; the Dream Timer's "end of video" stops here.
                    if (prefs.autoNext && !countdownDismissed && playable.nextLabel != null && dream.choice != DreamTimer.END_OF_VIDEO && dream.choice != DreamTimer.AT_CREDITS) playNext()
                    else { ended = true; stopAsking(); save(); finish() }
                }
            }
            override fun onRenderedFirstFrame() {
                pictureUp = true
                handler.removeCallbacks(startWatch)
                // Once per opening: later first frames (after a colour-pipeline restart) aren't the start.
                if (startTiming.video == null) {
                    startTiming = startTiming.copy(video = StartTiming.seconds(android.os.SystemClock.elapsedRealtime() - openedAt))
                    // Started from a title's streams: remember how long this add-on took (link + video), for Playback info.
                    if (playable.timing != null && playable.canSwitch) StartMemory.record(applicationContext, playable.origin, (startTiming.link ?: 0.0) + (startTiming.video ?: 0.0))
                }
                refreshAge()
                refreshStart()
                // Subtitle add-ons are asked once the picture is up, so the start never waits for them.
                if (onlineResults == null && onlineJob == null) handler.postDelayed({ searchOnline(auto = true) }, ONLINE_SUBTITLE_DELAY_MS)
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePipActions()
                // Sound only (no video track): no frame will render, so playing is the start.
                if (isPlaying && !soundStarted && exo.currentTracks.groups.let { g -> g.isNotEmpty() && g.none { it.type == C.TRACK_TYPE_VIDEO } }) { soundStarted = true; refreshStart() }
                refreshAge()
                handler.removeCallbacks(saveTick)
                if (isPlaying) handler.postDelayed(saveTick, 5000) else save()
                handler.post(nextTick)
                if (isPlaying && ab.active) { handler.removeCallbacks(abTick); handler.post(abTick) }
                if (isPlaying && controlsShowing) { handler.removeCallbacks(progressTick); handler.post(progressTick) }
                if (reportedStart && !isPlaying && !ended) report(com.dipash.app.core.data.sources.PlaybackEvent.Pause)
            }
            override fun onPlayerError(error: PlaybackException) {
                if (pendingSwitch != null) { if (!holdSwitchErrors) switchBack(); return }
                startFailed = true; refreshStart(); handleError(error)
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                updateScreenOn()
                when (reason) {
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> headphones.onUnplugPause(android.os.SystemClock.elapsedRealtime())
                    Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> headphones.onUserChoice()
                }
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
                    lastSeekAt = android.os.SystemClock.elapsedRealtime()
                    speechMeter.anchorAt(newPosition.positionMs)
                    autoSync.seeked(newPosition.positionMs)
                }
                if (reason == Player.DISCONTINUITY_REASON_SEEK) { handler.removeCallbacks(nextTick); handler.post(nextTick) }
                // Going back into an intro the assistant just skipped: the user wants it, so stop skipping it for this show.
                val seg = autoSkipped
                if (reason == Player.DISCONTINUITY_REASON_SEEK && seg != null && newPosition.positionMs < seg.endMs - 1_000 && newPosition.positionMs >= seg.startMs - 10_000 &&
                    android.os.SystemClock.elapsedRealtime() - autoSkippedAt < 60_000) {
                    habits?.let { h -> val k = delayKey; container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { h.resetSkip(k, seg.kind.name) } }
                    offeredSkip = seg; offeredSkippedByHand = true
                    flashNote("Got it: the ${seg.kind.name.lowercase()} won't be skipped for this show")
                }
            }

            // A video track that no decoder can handle would otherwise play as sound only.
            override fun onTracksChanged(tracks: Tracks) {
                if (tracks.groups.isNotEmpty() && !startOpened) { startOpened = true; refreshStart() }
                showPlaying(tracks)
                autoSyncTrackChanged(tracks)
                assistantAudio?.let { l ->
                    val sel = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }.firstNotNullOfOrNull { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it).language } }
                    if (sel != null) {
                        assistantAudio = null
                        if (sel.substringBefore('-').equals(l, true)) flashNote("${AssistantStore.languageName(l)} audio, as you usually choose")
                    }
                }
                if (assistantSpeed && tracks.groups.isNotEmpty()) { assistantSpeed = false; flashNote("Speed ${Speed.label(speed)}, as you usually watch") }
                // Colour is decided once the video's format is known, so HDR and Dolby Vision (which the GPU stage
                // would flatten to SDR) never start through it and never need a restart; nothing is shown for them,
                // Tools → Colour just says "Off for HDR". SDR with colour changed gets the stage before its first frame.
                val vf = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) } }
                if (vf != null && !colorChecked) {
                    colorChecked = true
                    if (!ColorAdjust.supported(vf)) colorBlocked = true
                    else if (color.active && !effectsRunning && !colorBlocked) handler.post { addColorStage() }
                }
                val video = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                if (video.isEmpty() || video.any { it.isSelected } || noPictureShown || addingColorStage) return
                noPictureShown = true
                exo.pause()
                val f = video.first().getTrackFormat(0)
                val what = listOfNotNull(f.sampleMimeType?.substringAfter('/')?.uppercase(), f.codecs, if (f.height > 0) "${f.height}p" else null).joinToString(" · ")
                showNoPicture(what)
            }
        })
        effectsRunning = false
        addingColorStage = false
        // No colour stage at the start: it is added once the format is known and only when colour is really changed
        // (on and not 0), since the GPU stage redraws every frame (owner: playback hanging with colour left on at 0).
        colorChecked = false
        exo.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onVideoDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) { videoDecoder = decoderName }
            override fun onAudioDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) { audioDecoder = decoderName }
            override fun onBandwidthEstimate(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) { bandwidth = bitrateEstimate }
        })
        speechMeter.anchorAt(startMs)
        com.dipash.app.core.diagnostics.CrashLog.note("Player: preparing the stream at ${startMs / 1000} s")
        exo.setMediaItem(buildItem(), startMs)
        exo.prepare()
        exo.playWhenReady = true
        playerView.requestFocus()
        val resumeLine = if (startMs > 0) "Resuming at ${formatTime(startMs)}" + (resumeFrom?.let { " (from $it)" } ?: "") else null
        resumeFrom = null
        // The file (quality, size, service) is already under the title at the top; only a resume note shows here.
        if (resumeLine != null && !prefs.immersive) flashNote(resumeLine)
        handler.post(statsTick)
        handler.removeCallbacks(autoSyncTick)
        handler.postDelayed(autoSyncTick, AUTO_SYNC_EVERY_MS)
        handler.postDelayed(saveTick, 5000)
        startCreditsWatch()
        handler.post(nextTick)
        if (ab.active) handler.post(abTick)
        if (dream.choice != null) handler.post(dreamTick)
    }

    /** Adds what the player actually decodes ("playing 1080p HEVC") to the stream line, so the truth is always on screen. */
    private fun showPlaying(tracks: Tracks) {
        val g = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected } ?: return
        val f = (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) } ?: return
        val res = when {
            f.height <= 0 -> null
            f.width >= 3200 || f.height >= 1800 -> "4K"
            f.width >= 1800 || f.height >= 1000 -> "1080p"
            f.width >= 1200 || f.height >= 700 -> "720p"
            else -> "${f.height}p"
        }
        val codec = when (f.sampleMimeType) {
            MimeTypes.VIDEO_H265 -> "HEVC"; MimeTypes.VIDEO_H264 -> "H.264"; MimeTypes.VIDEO_AV1 -> "AV1"
            MimeTypes.VIDEO_VP9 -> "VP9"; MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"; else -> f.sampleMimeType?.substringAfter('/')?.uppercase()
        }
        val mbps = f.bitrate.takeIf { it > 0 }?.let { "%.0f Mbps".format(it / 1_000_000.0) }
        val hdr = when (f.colorInfo?.colorTransfer) {
            C.COLOR_TRANSFER_ST2084 -> "HDR"; C.COLOR_TRANSFER_HLG -> "HLG"; else -> null
        }.takeIf { f.sampleMimeType != MimeTypes.VIDEO_DOLBY_VISION }
        val playing = "playing " + listOfNotNull(res, hdr, codec, mbps).joinToString(" ")
        streamLine.text = listOfNotNull(playable.note?.takeIf { it.isNotEmpty() }, playing).joinToString("  ·  ")
        streamLine.visibility = View.VISIBLE
    }

    /** A quiet line in the middle of the screen for two seconds, instead of a system toast. */
    private fun flashNote(text: String, ms: Long = 2200) {
        indicator.text = text
        indicator.visibility = View.VISIBLE
        handler.removeCallbacks(hideIndicator)
        handler.postDelayed(hideIndicator, ms)
    }

    // ---------- Smaller file ----------

    @androidx.annotation.VisibleForTesting internal val playingUri: String get() = playable.uri
    @androidx.annotation.VisibleForTesting internal val switching: Boolean get() = pendingSwitch != null
    /** Tests: Robolectric can't open the new file, so a test decides when the switch succeeds or fails. */
    @androidx.annotation.VisibleForTesting internal var holdSwitchErrors = false
    @androidx.annotation.VisibleForTesting internal fun openSmallerFile() = openPanel(smallerPage())
    @androidx.annotation.VisibleForTesting internal fun showLighterPill() { lighterPill.visibility = View.VISIBLE }

    /** Lighter files of this title, ready to play (the app leaves them when the stream starts), or null. */
    private fun lighterOffer(): com.dipash.app.feature.streams.LighterFile.Offer? =
        if (!playable.canSwitch || pendingSwitch != null) null else com.dipash.app.feature.streams.LighterFile.offerFor(playable.key)

    /** Re-buffering again and again (not after a seek): offer a smaller file quietly, once per file. */
    private fun noteStall() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastSeekAt < 3_000) return
        if (!stalls.stall(now) || lighterOffer() == null || isInPictureInPictureMode || (::panel.isInitialized && panel.isOpen)) return
        stalls.shown() // only now: a stall with nothing to offer, or behind a panel, doesn't use it up
        lighterPill.visibility = View.VISIBLE
        handler.removeCallbacks(hideLighterPill)
        handler.postDelayed(hideLighterPill, 20_000)
    }

    private fun smallerPage() = CinemaPanel.Page("Smaller file") {
        val o = lighterOffer()
        val what = if (playable.key.count { it == ':' } >= 2) "episode" else "film"
        if (o == null) { note("No lighter file of this $what is ready right now."); return@Page }
        note("Playing now: ${o.currentLabel}. A lighter file of the same $what starts where you are; this one keeps playing until it's ready, and stays if the new one doesn't start.")
        o.options.forEach { opt ->
            // The language is named only when it isn't the one playing now.
            val lang = if (opt.sameLanguage) null else opt.info.languages.joinToString(", ") { java.util.Locale(it).getDisplayLanguage(java.util.Locale.ENGLISH) }.ifEmpty { "Language not stated" }
            row(listOf(opt.label(), opt.detail()).filter { it.isNotEmpty() }.joinToString(" · "), lang, R.drawable.ic_sources) { switchToLighter(o, opt) }
        }
        if (playable.canSwitch) row("Choose another source", icon = R.drawable.ic_sources) { openSources() }
    }

    /** Gets the lighter file's link while this one plays, then switches at the same position. */
    @androidx.annotation.VisibleForTesting internal fun switchToLighter(o: com.dipash.app.feature.streams.LighterFile.Offer, opt: com.dipash.app.feature.streams.LighterFile.Option) {
        panel.open(CinemaPanel.Page("Smaller file") { spinner("Getting the ${opt.label()} file…") })
        switchJob?.cancel()
        switchJob = lifecycleScope.launch {
            val link = try {
                kotlinx.coroutines.withTimeout(45_000) { o.resolve(opt.stream) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (e is kotlinx.coroutines.TimeoutCancellationException) null else throw e
            } catch (e: Exception) {
                com.dipash.app.core.diagnostics.CrashLog.note("Smaller file: no link (${e.javaClass.simpleName})")
                null
            }
            val exo = player
            if (link == null || exo == null || isFinishing) {
                panel.open(CinemaPanel.Page("Smaller file") { note("Couldn't get that file, so this one carries on.") })
                return@launch
            }
            panel.close()
            val position = exo.currentPosition
            val wasPlaying = exo.playWhenReady
            pendingSwitch = PendingSwitch(playable, opt, o, wasPlaying)
            playable = playable.copy(uri = link.uri, headers = link.headers, release = link.release, origin = link.origin, note = link.note, subtitles = link.subtitles, startMs = null)
            handler.removeCallbacks(switchTimeout)
            handler.postDelayed(switchTimeout, SWITCH_LIMIT_MS)
            speechMeter.anchorAt(position)
            exo.setMediaItem(buildItem(), position)
            exo.prepare()
            exo.playWhenReady = wasPlaying
            flashNote("Switching to ${opt.label()}…")
        }
    }

    @androidx.annotation.VisibleForTesting internal fun switchDone() {
        val sw = pendingSwitch ?: return
        pendingSwitch = null
        handler.removeCallbacks(switchTimeout)
        stalls.reset()
        // The newest offer (more add-ons may have answered since the page was opened), measured from the new file.
        com.dipash.app.feature.streams.LighterFile.offer = (com.dipash.app.feature.streams.LighterFile.offer?.takeIf { it.videoId == playable.key } ?: sw.offer).after(sw.option)
        flashNote("Smaller file · ${sw.option.label()}")
        recheckSubtitleAfterSwitch()
    }

    /** The lighter file didn't start: back to the one that was playing, where it had got to. */
    @androidx.annotation.VisibleForTesting internal fun switchBack() {
        val sw = pendingSwitch ?: return
        pendingSwitch = null
        handler.removeCallbacks(switchTimeout)
        com.dipash.app.feature.streams.LighterFile.refuse(playable.key, sw.option.stream)
        playable = sw.old
        val exo = player ?: return
        val position = exo.currentPosition
        exo.setMediaItem(buildItem(), position)
        exo.prepare()
        exo.playWhenReady = sw.wasPlaying // a film paused before the switch stays paused
        com.dipash.app.feature.streams.LighterFile.offer = (com.dipash.app.feature.streams.LighterFile.offer?.takeIf { it.videoId == playable.key } ?: sw.offer).let { com.dipash.app.feature.streams.LighterFile.Offer(it.videoId, it.current, it.currentGb, it.options - sw.option, it.resolve) }
        flashNote("The smaller file didn't start, so this one carries on")
    }

    /**
     * Another file can be timed differently (a UHD Blu-ray copy runs seconds apart from a web one): an added
     * subtitle's fix saved for the new file is used, and either way the timing is checked again by listening.
     */
    @androidx.annotation.VisibleForTesting
    internal fun recheckSubtitleAfterSwitch() {
        val s = side ?: return
        sideKey = sideSubKey?.let { k -> videoIdentity()?.let { v -> "$k@$v" } }
        val saved = sideKey?.let { syncStore.getString(syncKey(it), null) }?.split(';')?.takeIf { it.size == 2 }
        if (saved != null) {
            sideScale = saved[0].toDoubleOrNull() ?: 1.0
            sideAutoMs = saved[1].toLongOrNull() ?: 0L
        }
        timelineUndo = null
        timelinePlayedMs = 0
        timelineSync = TimelineSync(s.cues.map { it.startMs to it.endMs }, startedAtMs = 0)
        autoSyncState = when {
            saved != null -> "Synced earlier for this file · " + describeSideFix()
            prefs.autoSyncSubtitles -> "New file: checking the subtitle timing…"
            else -> "New file: if the lines are off, use Sync now"
        }
        sideShown = emptyList(); handler.removeCallbacks(sideTick); sideTick.run()
    }

    /** Keeps the position and goes back to this title's source list to pick another file. */
    private fun openSources() {
        save()
        setResult(RESULT_SOURCES)
        finish()
    }

    /** Ends this episode (counted as watched) and asks the app to open the next one's streams: the user still picks. */
    private fun playNext() {
        ended = true
        save()
        setResult(RESULT_NEXT)
        finish()
    }

    /** Adds a subtitle file picked from the device and switches to it, keeping the current position. */
    private fun addSubtitleFile(uri: Uri) {
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
        val mime = PlayerMath.subtitleMime(name) ?: run { toast("Unsupported subtitle file. Use .srt, .vtt, .ass or .ttml"); return }
        lifecycleScope.launch {
            val cues = loadCues(uri)
            // SRT, VTT and ASS are drawn by Dipash, with no reload of the video; others (TTML) go to the player.
            if (cues.isNotEmpty() && !mime.contains("ttml")) showSideSubtitle(cues, name.substringBeforeLast('.'), null, key = uri.toString())
            else addSubtitle(uri, name.substringBeforeLast('.'), mime)
            toast("Subtitles: $name")
        }
    }

    /** Adds a subtitle (a file or an address) and switches to it, keeping the current position. */
    private fun addSubtitle(uri: Uri, label: String, mime: String, lang: String? = null) {
        val exo = player ?: return
        extraSubtitles.forEachIndexed { i, s -> extraSubtitles[i] = s.buildUpon().setSelectionFlags(0).build() }
        extraSubtitles += MediaItem.SubtitleConfiguration.Builder(uri)
            .setId("${ADDED_SUB}x${extraSubtitles.size}")
            .setMimeType(mime)
            .setLabel(label)
            .setLanguage(lang)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED)
            .build()
        val position = exo.currentPosition
        val wasPlaying = exo.playWhenReady
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        speechMeter.anchorAt(position)
        subtitleReloads++
        exo.setMediaItem(buildItem(), position)
        exo.prepare()
        exo.playWhenReady = wasPlaying
    }

    // ---------- Cinema panel pages ----------

    private fun openPanel(page: CinemaPanel.Page) {
        whoOverlay?.hide()
        if (::lighterPill.isInitialized) lighterPill.visibility = View.GONE
        playerView.hideController()
        panelBack.isEnabled = true
        blockFocusBehindPanel(true)
        panel.open(page)
    }

    /** With a remote, keep the focus inside the open panel instead of wandering to the controls behind it. */
    private fun blockFocusBehindPanel(block: Boolean) {
        if (!isTv) return
        val mode = if (block) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_AFTER_DESCENDANTS
        playerView.descendantFocusability = mode
        if (::topBar.isInitialized) (topBar as? ViewGroup)?.descendantFocusability = mode
    }

    /** Refreshes the panel shortly after a track change, once the player reports the new selection. */
    private fun refreshPanelSoon() { handler.postDelayed({ panel.refresh() }, 350) }

    private fun toolsPage() = CinemaPanel.Page(TOOLS_TITLE) {
        section("Picture and sound")
        row("Speed", Speed.label(speed), R.drawable.ic_speed) { panel.push(speedPage()) }
        row("Picture", picture.label, R.drawable.ic_fit) { panel.push(picturePage()) }
        row("Colour", if (colorFailed) "Off for this video" else if (colorBlocked) "Off for HDR" else color.summary(), R.drawable.ic_palette) { panel.push(colorPage()) }
        row("Sound", soundSummary(), R.drawable.ic_equalizer) { panel.push(soundPage()) }
        row("Subtitle style", subtitleStyle.let { "${it.size.longLabel} · ${it.color.label}" }, R.drawable.ic_style) { panel.push(subtitleStylePage()) }
        lighterOffer()?.let { o -> row("Smaller file", "${o.options.size} lighter · from " + "%.1f GB".format(o.options.minOf { it.gb }), R.drawable.ic_sources) { panel.push(smallerPage()) } }
        section("Find your place")
        if (castAvailable()) row("Who's in this", null, R.drawable.ic_people) { panel.push(peoplePage()) }
        row("Time Machine", if (bookmarks.isEmpty()) null else "${bookmarks.size} bookmark" + if (bookmarks.size == 1) "" else "s", R.drawable.ic_history) { panel.push(timeMachinePage()) }
        row("Repeat last line", null, R.drawable.ic_repeat_line, chevron = false) { panel.close(); repeatLine() }
        row("Find a line", null, R.drawable.ic_search) { panel.push(findPage()) }
        askRow()
        if (markers.chapters.isNotEmpty()) row("Chapters", markers.chapterAt(player?.currentPosition ?: 0)?.title ?: "${markers.chapters.size}", R.drawable.ic_chapters) { panel.push(chaptersPage()) }
        row("A-B repeat", abSummary(), R.drawable.ic_ab) { panel.push(abPage()) }
        row("Frame Explorer", null, R.drawable.ic_frame) { panel.push(framePage()) }
        section("Viewing")
        row("Sleep timer", timerSummary(), R.drawable.ic_timer) { panel.push(timerPage()) }
        if (screen.available) row("Second screen", screen.summary, R.drawable.ic_screen) { panel.push(screenPage()) }
        if (AgeRating.titleOf(playable.key) != null && container.connect.enabled.value && container.connect.paired.value.isNotEmpty())
            row("Play on another device", null, R.drawable.ic_screen) { panel.push(handoffPage()) }
        if (container.cast.available) row("Cast", (castVerdict() as? com.dipash.app.core.cast.CastRules.Verdict.No)?.let { "Not for this video" }, R.drawable.ic_cast) { panel.push(castPage()) }
        toggle("Immersive Cinema Mode", "No title bar, controls hide sooner, no info notes", prefs.immersive) { on -> savePlayerPrefs(prefs.copy(immersive = on)) }
        row("Who's who on screen", WhoCardsMode.parse(prefs.whoCards).label, R.drawable.ic_people) { panel.push(whoCardsPage()) }
        row("Controls", ControlMode.parse(prefs.controls).label, R.drawable.ic_tools) { panel.push(controlsPage()) }
        section("Expert")
        row(INFO_TITLE, null, R.drawable.ic_stats) { panel.push(infoPage()); handler.post(statsTick) }
        row("Decoder", if (softwareDecoder) "Software" else "Hardware", R.drawable.ic_chip) { panel.push(decoderPage()) }
        note("Gestures and the seek step are in Settings → Player.")
    }

    // ---------- Phase 11 pages ----------

    private fun loadMarkers() {
        lifecycleScope.launch {
            val m = runCatching { container.sources.markers(playable.key) }.getOrNull() ?: return@launch
            // Very short or very long "intro" segments are usually wrong; credits can be any length.
            markers = m.copy(segments = m.segments.filter {
                it.kind == com.dipash.app.core.data.sources.SegmentKind.Credits || (it.endMs - it.startMs) in 3_000..900_000
            })
            val starts = markers.chapters.map { it.startMs }.filter { it > 0 }
            playerView.setExtraAdGroupMarkers(starts.toLongArray(), BooleanArray(starts.size))
            applyControlMode()
            handler.removeCallbacks(nextTick); handler.post(nextTick)
        }
    }

    private fun chaptersPage() = CinemaPanel.Page("Chapters") {
        val pos = player?.currentPosition ?: 0L
        val current = markers.chapterAt(pos)
        markers.chapters.forEach { c ->
            choice(c.title, formatTime(c.startMs), selected = c == current) {
                player?.let { p -> seekHistory.record(p.currentPosition, c.startMs); p.seekTo(c.startMs) }
                panel.close()
            }
        }
    }

    private fun dreamRemaining(): Long? {
        val p = player ?: return null
        val left = p.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.let { it - p.currentPosition } ?: -1L
        val credits = creditsStartMs()?.let { it - p.currentPosition }
        return dream.remaining(android.os.SystemClock.elapsedRealtime(), left, speed, credits)
    }

    /** Where the credits start: the server's marker, else a "credits" chapter, else an estimate near the end. */
    private fun creditsStartMs(): Long? {
        val p = player ?: return null
        markers.segments.firstOrNull { it.kind == com.dipash.app.core.data.sources.SegmentKind.Credits }?.let { return it.startMs }
        val d = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return null
        return CreditsCue.start(d, markers.chapters)
    }

    private fun creditsMarked() = markers.segments.any { it.kind == com.dipash.app.core.data.sources.SegmentKind.Credits } ||
        markers.chapters.any { Regex("(?i)\\bcredits?\\b").containsMatchIn(it.title) }

    private fun timerSummary(): String = when (dream.choice) {
        null -> "Off"
        DreamTimer.END_OF_VIDEO -> "End of video"
        DreamTimer.AT_CREDITS -> "At the credits" + (dreamRemaining()?.let { " · " + DreamTimer.clock(it) + " left" } ?: "")
        else -> dreamRemaining()?.let { DreamTimer.clock(it) + " left" } ?: "On"
    }

    private fun updateTimerLabel() {
        val label = playerView.findViewById<TextView>(R.id.cin_timer_label) ?: return
        label.text = when (dream.choice) {
            null -> "Sleep"
            DreamTimer.END_OF_VIDEO -> "End"
            DreamTimer.AT_CREDITS -> "Credits"
            else -> dreamRemaining()?.let { DreamTimer.clock(it) } ?: "Sleep"
        }
    }

    private fun timerPage() = CinemaPanel.Page("Sleep timer") {
        if (dream.choice != null) big(timerSummary())
        val pos = player?.currentPosition ?: 0L
        val creditsAhead = creditsStartMs()?.let { it > pos + 60_000 } == true
        DreamTimer.choices.filter { it != DreamTimer.AT_CREDITS || creditsAhead || dream.choice == it }.forEach { c ->
            val line = when (c) {
                DreamTimer.END_OF_VIDEO -> "Stops when this video ends"
                DreamTimer.AT_CREDITS -> creditsStartMs()?.let { "At ${formatTime(it)}" + if (creditsMarked()) "" else ", estimated: this file doesn't mark its credits" }
                else -> null
            }
            choice(DreamTimer.label(c), line, selected = dream.choice == c) { setDreamTimer(c) }
        }
        note("Dream Timer lowers the sound over the last 30 seconds, then pauses and saves your place.")
    }

    private fun setDreamTimer(c: Int?) {
        dream.set(c, android.os.SystemClock.elapsedRealtime())
        handler.removeCallbacks(dreamTick)
        player?.volume = 1f
        if (c != null) handler.post(dreamTick) else updateTimerLabel()
        flashNote(if (c == null) "Sleep timer off" else "Sleep timer · ${DreamTimer.label(c)}")
        panel.refresh()
    }

    private fun abSummary(): String {
        val a = ab.a ?: return "Off"
        val b = ab.b ?: return "A ${formatTime(a)}"
        return "${formatTime(a)} – ${formatTime(b)}"
    }

    private fun updateAb() {
        abPill.text = when {
            ab.active -> "A-B  ${formatTime(ab.a!!)} – ${formatTime(ab.b!!)}   ✕"
            ab.a != null -> "A  ${formatTime(ab.a!!)}  · set B"
            else -> ""
        }
        abPill.visibility = if (ab.a != null && !isInPictureInPictureMode) View.VISIBLE else View.GONE
        playerView.findViewById<TextView>(R.id.cin_ab_label)?.text = when { ab.active -> "A-B on"; ab.a != null -> "Set B"; else -> "A-B" }
        handler.removeCallbacks(abTick)
        if (ab.active) handler.post(abTick)
    }

    private fun pressAb() {
        val p = player ?: return
        flashNote(ab.press(p.currentPosition))
        updateAb()
    }

    private fun abPage() = CinemaPanel.Page("A-B repeat") {
        val pos = player?.currentPosition ?: 0L
        if (ab.a != null) big(abSummary())
        row("Set A here", formatTime(pos), chevron = false) { ab.setA(player?.currentPosition ?: 0L); updateAb(); panel.refresh() }
        row("Set B here", formatTime(pos), chevron = false) {
            if (ab.setB(player?.currentPosition ?: 0L)) { updateAb(); panel.close(); flashNote("Repeating A-B") }
            else flashNote(if (ab.a == null) "Set A first" else "B must be at least 1 s after A")
        }
        if (ab.a != null) row("Clear", null, chevron = false) { ab.clear(); updateAb(); panel.refresh() }
        note("Plays the part between A and B over and over: for a scene, a song or a line you want to catch.")
    }

    private fun preciseTime(ms: Long) = formatTime(ms) + ".%03d".format(ms % 1000)

    private fun stepFrames(n: Int) {
        val p = player ?: return
        p.pause()
        val d = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        p.seekTo(FrameStep.target(p.currentPosition, n, p.videoFormat?.frameRate ?: -1f, d))
        handler.postDelayed({ panel.refresh() }, 200)
    }

    private fun framePage() = CinemaPanel.Page("Frame Explorer") {
        val p = player
        val pos = p?.currentPosition ?: 0L
        val fps = p?.videoFormat?.frameRate?.takeIf { it > 0 }
        big(preciseTime(pos))
        note("Frame ${"%,d".format((pos / 1000.0 * (fps ?: 24f)).toLong())} · " + (if (fps != null) "%.3f fps".format(fps) else "24 fps assumed (this file doesn't say)") + " · playback pauses while you step")
        chips(listOf("−10", "−1", "+1", "+10"), -1) { stepFrames(listOf(-10, -1, 1, 10)[it]) }
        markers.thumbnails?.let { view(thumbStrip(pos)) }
        if (android.os.Build.VERSION.SDK_INT >= 29) row("Save frame", "Pictures/Dipash", R.drawable.ic_camera, chevron = false) { captureFrame(share = false) }
        row("Share frame", null, R.drawable.ic_share, chevron = false) { captureFrame(share = true) }
    }

    /** Five of the server's timeline pictures around this moment, 10 s apart; tap one to go there. */
    private fun thumbStrip(pos: Long): View {
        val source = markers.thumbnails
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), 0, dp(6), 0)
            for (k in -2..2) {
                val t = (pos / 10_000 * 10_000 + k * 10_000L).coerceAtLeast(0)
                val img = android.widget.ImageView(this@PlayerActivity).apply {
                    scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                    background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(0xFF22242B.toInt()); if (k == 0) setStroke(dp(2), 0xFFE6C27A.toInt()) }
                    clipToOutline = true
                    setPadding(if (k == 0) dp(2) else 0, if (k == 0) dp(2) else 0, if (k == 0) dp(2) else 0, if (k == 0) dp(2) else 0)
                    contentDescription = "Go to ${formatTime(t)}"
                    setOnClickListener { player?.let { pl -> pl.pause(); pl.seekTo(t) }; handler.postDelayed({ panel.refresh() }, 200) }
                }
                addView(img, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
                if (source != null) lifecycleScope.launch {
                    val bmp = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { source.at(t) } }.getOrNull()
                    if (bmp != null) img.setImageBitmap(bmp)
                }
            }
        }
    }

    /** Copies the frame on screen (as decoded, with colour if on) and saves or shares it as a JPEG. */
    private fun captureFrame(share: Boolean) {
        val sv = presentation?.surface ?: playerView.videoSurfaceView as? android.view.SurfaceView
        val vs = player?.videoSize
        if (sv == null || vs == null || vs.width <= 0 || vs.height <= 0) { flashNote("No picture to capture yet"); return }
        val scale = minOf(1f, 3840f / vs.width)
        val bmp = android.graphics.Bitmap.createBitmap((vs.width * scale).roundToInt(), (vs.height * scale).roundToInt(), android.graphics.Bitmap.Config.ARGB_8888)
        runCatching {
            android.view.PixelCopy.request(sv, bmp, { result ->
                if (result == android.view.PixelCopy.SUCCESS) lifecycleScope.launch { storeFrame(bmp, share) } else flashNote("Couldn't capture this frame")
            }, handler)
        }.onFailure { flashNote("Couldn't capture this frame") }
    }

    private suspend fun storeFrame(bmp: android.graphics.Bitmap, share: Boolean) {
        val pos = player?.currentPosition ?: 0L
        val safe = playable.title.replace(Regex("[^A-Za-z0-9 ._-]"), " ").replace(Regex("\\s+"), " ").trim().take(60).ifEmpty { "Frame" }
        val name = "$safe ${formatTime(pos).replace(':', '.')}.jpg"
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                if (share) {
                    val dir = java.io.File(cacheDir, "frames").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                    val f = java.io.File(dir, name)
                    f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
                    androidx.core.content.FileProvider.getUriForFile(this@PlayerActivity, "$packageName.frames", f)
                } else {
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                        put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/Dipash")
                        put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val uri = contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("no uri")
                    contentResolver.openOutputStream(uri)?.use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
                    contentResolver.update(uri, android.content.ContentValues().apply { put(android.provider.MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
                    uri
                }
            }.getOrNull()
        }
        bmp.recycle()
        if (result == null) { flashNote("Couldn't save the frame"); return }
        if (share) runCatching {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, result).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share frame"))
        } else flashNote("Frame saved to Pictures/Dipash")
    }

    // ---------- Phase 12 pages ----------

    private fun savePlayerPrefs(updated: com.dipash.app.core.data.settings.PlayerPrefs) {
        applyPlayerPrefs(updated)
        container.appScope.launch { container.settings.setPlayer(updated) }
    }

    private fun jumpTo(to: Long) {
        player?.let { p -> seekHistory.record(p.currentPosition, to); p.seekTo(to) }
        panel.close()
    }

    private fun timeMachinePage() = CinemaPanel.Page("Time Machine") {
        val pos = player?.currentPosition ?: 0L
        section("Back in what you watched")
        val steps = WatchTrail.STEPS.mapNotNull { (ms, label) -> trail.ago(ms)?.let { label to it } }
        if (steps.isEmpty()) note("After half a minute of watching, you can go back to where you were, however much you've jumped since.")
        steps.forEach { (label, at) -> row(label, formatTime(at), R.drawable.ic_history, chevron = false) { jumpTo(at) } }
        section("Bookmarks")
        row("Save this moment", formatTime(pos), R.drawable.ic_bookmark, chevron = false) { saveMoment(); panel.refresh() }
        bookmarks.forEach { b -> row(formatTime(b), markers.chapterAt(b)?.title, R.drawable.ic_bookmark, chevron = false) { jumpTo(b) } }
        if (bookmarks.isNotEmpty()) row("Clear bookmarks", null, chevron = false) { bookmarks = emptyList(); saveBookmarks(); panel.refresh() }
        lastSessionMs?.let { last ->
            section("Last time")
            row("Where you stopped", formatTime(last), R.drawable.ic_history, chevron = false) { jumpTo(last) }
        }
        val jumps = seekHistory.positions
        if (jumps.isNotEmpty()) {
            section("Before your jumps")
            jumps.forEach { j -> row(formatTime(j), null, R.drawable.ic_history, chevron = false) { jumpTo(j) } }
        }
        note("For a line of dialogue, long-press Subtitles (or Repeat last line in Tools).")
    }

    /**
     * Saves this exact place as a moment (Library → Moments), with a small picture of the frame when the
     * screen allows it, and adds it to this video's bookmarks for Time Machine.
     */
    private var checkedMomentLength = false

    /** A saved moment opened in a file of another length is another cut or title: say so instead of a wrong scene silently. */
    private fun checkMomentLength() {
        val d = player?.duration?.takeIf { it > 0 } ?: return
        val diffMin = MomentLength.differenceMinutes(playable.expectDurationMs, d) ?: return
        val which = if (d < playable.expectDurationMs) "shorter" else "longer"
        flashNote("This file is $diffMin min $which than the one you saved this scene in, so the scene may be elsewhere. Sources lists other files.", 7000)
    }

    private fun saveMoment() {
        val p = player ?: return
        val pos = p.currentPosition
        bookmarks = Bookmarks.add(bookmarks, pos)
        saveBookmarks()
        // The words are a bonus: if the subtitles can't be read, the moment is still saved, without them.
        val (line, scene) = runCatching { momentWords(p, pos) }
            .onFailure { android.util.Log.w("Player", "Moment words unavailable", it) }
            .getOrDefault("" to emptyList())
        val moment = com.dipash.app.core.data.moments.Moment(
            key = playable.key, title = playable.title, uri = playable.uri, origin = playable.origin,
            positionMs = pos, durationMs = p.duration.coerceAtLeast(0), line = line, scene = scene,
            release = playable.release.orEmpty(), year = playable.year.orEmpty(),
        )
        lifecycleScope.launch {
            val saved = container.moments.add(moment)
            flashNote("Moment saved · ${formatTime(pos)} · in Library")
            if (saved.id == moment.id) captureMomentPicture(container.moments.picture(saved.id))
        }
    }

    /** A small frame picture for the moment card; quietly skipped if the frame can't be read. */
    private fun captureMomentPicture(target: java.io.File) {
        val sv = presentation?.surface ?: playerView.videoSurfaceView as? android.view.SurfaceView ?: return
        val vs = player?.videoSize ?: return
        if (vs.width <= 0 || vs.height <= 0) return
        val w = 480
        val h = (w * vs.height / vs.width.toFloat()).roundToInt().coerceAtLeast(1)
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        runCatching {
            android.view.PixelCopy.request(sv, bmp, { result ->
                if (result != android.view.PixelCopy.SUCCESS) { bmp.recycle(); return@request }
                container.appScope.launch {
                    runCatching {
                        target.parentFile?.mkdirs()
                        target.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it) }
                    }
                    bmp.recycle()
                }
            }, handler)
        }.onFailure { bmp.recycle() }
    }

    // ---------- Batch G: the words of a moment, and Who's who on screen ----------

    /** The lines that were on screen lately (start, end, text), from the player's own subtitle output: at most 30. */
    private val recentCues = ArrayList<DialogueIndex.Cue>()

    /** Every change of the subtitle on screen: kept for moments, and checked for a character's name. */
    private fun seenCue(text: String, pos: Long) {
        // Seeking back drops lines after the new position.
        while (recentCues.isNotEmpty() && recentCues.last().startMs > pos + 500) recentCues.removeAt(recentCues.size - 1)
        val open = recentCues.lastOrNull()?.takeIf { it.endMs == Long.MAX_VALUE }
        if (open != null && open.text == text) return
        if (open != null) recentCues[recentCues.size - 1] = open.copy(endMs = pos.coerceAtLeast(open.startMs))
        if (text.isBlank()) return
        recentCues += DialogueIndex.Cue(pos, Long.MAX_VALUE, text)
        while (recentCues.size > 30) recentCues.removeAt(0)
        whoHeard(text, pos)
    }

    /**
     * A moment's line and scene: from the subtitle file already read for Find a line when it's the one playing,
     * else from the lines the player showed lately (then the scene only reaches back). Nothing is downloaded for this.
     */
    private fun momentWords(p: Player, pos: Long): Pair<String, List<com.dipash.app.core.data.moments.SceneLine>> {
        val subsOn = !p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        if (!subsOn) return "" to emptyList()
        if (dialogueState == DialogueState.Ready && dialogue.isNotEmpty() && dialogueShifted) {
            val shift = subtitleDelay.us / 1000
            val (line, scene) = com.dipash.app.core.data.moments.SceneText.capture(dialogue, pos - shift)
            if (line.isNotEmpty() || scene.isNotEmpty()) return line to scene.map { it.copy(ms = it.ms + shift) }
        }
        val seen = recentCues.map { if (it.endMs == Long.MAX_VALUE) it.copy(endMs = pos) else it }
        return com.dipash.app.core.data.moments.SceneText.capture(seen, pos)
    }

    private var whoOverlay: WhoCardsOverlay? = null
    private var whoCandidates: List<CharacterCues.Candidate>? = null
    private var whoSchedule: CharacterCues.Schedule? = null
    private var whoPreparing = false
    /** Waiting for the cast that "Who's in this" is already loading. */
    private val castReady = ArrayList<(List<com.dipash.app.core.data.metadata.Person>) -> Unit>()
    private val whoFile by lazy { java.io.File(filesDir, "whocards.json") }

    private fun whoMode() = WhoCardsMode.parse(prefs.whoCards)
    private fun whoBlocked() = controlsShowing || (::panel.isInitialized && panel.isOpen) || isInPictureInPictureMode || isLocked
    private fun videoDuration() = player?.duration?.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L

    /** A line on screen: does it name one of the first 15 billed characters? Nothing without a TMDB key or cast. */
    private fun whoHeard(text: String, pos: Long) {
        if (whoMode() == WhoCardsMode.Off || !castAvailable() || !container.tmdb.isConnected) return
        val candidates = whoCandidates
        if (candidates == null) { prepareWho(); return }
        val schedule = whoSchedule ?: return
        if (candidates.isEmpty()) return
        val matches = CharacterCues.mentions(text, candidates)
        if (matches.isEmpty() && schedule.waiting == null) return
        schedule.offer(matches, pos, videoDuration(), android.os.SystemClock.elapsedRealtime(), whoBlocked())?.let(::showWho)
    }

    /** On the player's tick (and when the controls or a panel close): a card that was waiting may show now. */
    private fun pollWho() {
        val schedule = whoSchedule ?: return
        if (schedule.waiting == null || whoMode() == WhoCardsMode.Off) return
        val p = player ?: return
        schedule.poll(p.currentPosition, videoDuration(), android.os.SystemClock.elapsedRealtime(), whoBlocked())?.let(::showWho)
    }

    /** Once per video, on the first line: the cast "Who's in this" uses, and who was shown for this title in the last 24 h. */
    private fun prepareWho() {
        if (whoPreparing) return
        whoPreparing = true
        val key = playable.key
        lifecycleScope.launch {
            val shown = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { CharacterCues.prune(CharacterCues.decode(whoFile.readText()), System.currentTimeMillis())[key]?.keys }.getOrNull().orEmpty()
            }
            val cast = castList ?: kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                castReady += { list -> if (cont.isActive) cont.resumeWith(Result.success(list)) }
                loadCast()
            }
            whoSchedule = CharacterCues.Schedule(shown)
            whoCandidates = CharacterCues.prepare(cast.map { CharacterCues.Member(it.id, it.name, it.role, it.photo) })
        }
    }

    private fun showWho(m: CharacterCues.Member) {
        whoOverlay?.show(m, whoMode())
        val key = playable.key
        container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val now = System.currentTimeMillis()
                val all = CharacterCues.prune(runCatching { CharacterCues.decode(whoFile.readText()) }.getOrDefault(emptyMap()), now)
                whoFile.writeText(CharacterCues.encode(all + (key to (all[key].orEmpty() + (m.id to now)))))
            }
        }
    }

    /** Tap on a card: Who's in this, at that person when their page can open. */
    private fun openWhoAt(m: CharacterCues.Member) {
        if (isLocked) return
        openPanel(peoplePage())
        castList?.firstOrNull { it.id == m.id && it.id > 0 }?.let { panel.push(personPage(it)) }
    }

    private fun whoCardsPage() = CinemaPanel.Page("Who's who on screen") {
        val mode = whoMode()
        WhoCardsMode.entries.forEach { m -> choice(m.label, m.detail, m == mode) { savePlayerPrefs(prefs.copy(whoCards = m.key)); panel.refresh() } }
        if (!container.tmdb.isConnected) note("Needs your TMDB key (Settings → Metadata) for character names.")
        else note("When a subtitle line names a character: one card at a time, at least 40 seconds apart, each person once, never in the first 20 seconds or the last tenth of the film.")
    }

    // ---------- After-credits scenes ----------

    /** Films only: known from the title page, or looked up on TMDB for films started elsewhere. */
    private fun startCreditsWatch() {
        handler.removeCallbacks(creditsTick)
        if (creditsShown) return
        creditScenes = com.dipash.app.core.data.metadata.CreditScenes.decode(playable.creditScenes)
        if (creditScenes != null) { handler.postDelayed(creditsTick, 5_000); return }
        val imdb = AgeRating.titleOf(playable.key) ?: return
        if (keyEpisode() != null || !container.tmdb.isConnected) return
        lifecycleScope.launch {
            creditScenes = runCatching { container.tmdb.creditScenesFor(imdb) }.getOrNull()
            if (creditScenes != null) handler.postDelayed(creditsTick, 5_000)
        }
    }

    // ---------- Who's in this ----------

    private var castList: List<com.dipash.app.core.data.metadata.Person>? = null
    private var castLoading = false
    private val people = HashMap<Int, com.dipash.app.core.data.metadata.PersonDetails>()

    private fun castAvailable() = AgeRating.titleOf(playable.key) != null
    private fun keyEpisode(): Pair<Int, Int>? = playable.key.split(':').takeIf { it.size == 3 }
        ?.let { p -> p[1].toIntOrNull()?.let { s -> p[2].toIntOrNull()?.let { e -> s to e } } }

    private fun peoplePage(): CinemaPanel.Page = CinemaPanel.Page("Who's in this") {
        val list = castList
        when {
            list == null -> { note("Loading the cast…"); loadCast() }
            list.isEmpty() -> note("No cast details for this title.")
            else -> {
                section(if (keyEpisode() != null) "In this episode" else "Cast")
                list.forEach { p ->
                    val known = p.id > 0
                    row(p.name, p.role, R.drawable.ic_people, chevron = known) { if (known) panel.push(personPage(p)) }
                }
            }
        }
        if (!container.tmdb.isConnected) note("Add your TMDB key in Settings → Metadata for character names and filmographies.")
    }

    private fun loadCast() {
        if (castLoading) return
        val imdb = AgeRating.titleOf(playable.key) ?: return
        castLoading = true
        val ep = keyEpisode()
        val type = if (ep != null) com.dipash.app.core.model.TitleType.Series else com.dipash.app.core.model.TitleType.Movie
        lifecycleScope.launch {
            val found = runCatching {
                if (container.tmdb.isConnected) container.tmdb.castFor(type, imdb, ep)
                else container.metadata.details(type, imdb).cast.map { com.dipash.app.core.data.metadata.Person(0, it, null, null) }
            }.getOrDefault(emptyList())
            castList = found
            castReady.forEach { it(found) }; castReady.clear()
            castLoading = false
            panel.refresh()
        }
    }

    private fun personPage(p: com.dipash.app.core.data.metadata.Person): CinemaPanel.Page = CinemaPanel.Page(p.name) {
        p.role?.let { note("Plays $it") }
        val d = people[p.id]
        if (d == null) {
            note("Loading…")
            lifecycleScope.launch {
                runCatching { container.tmdb.person(p.id) }.getOrNull()?.let { people[p.id] = it; panel.refresh() }
            }
        } else {
            listOfNotNull(
                d.birthday?.let { b -> "Born $b" + (d.placeOfBirth?.let { " · $it" } ?: "") },
                d.deathday?.let { "Died $it" },
            ).joinToString("\n").ifEmpty { null }?.let { note(it) }
            val known = (d.knownFor.ifEmpty { d.credits }).filter { it.id != AgeRating.titleOf(playable.key) }.take(10)
            if (known.isNotEmpty()) {
                section("Known for")
                known.forEach { t -> row(t.name, t.year, R.drawable.ic_history, chevron = false) { openInApp("details/${t.type.key}/${android.net.Uri.encode(t.id)}") } }
            }
        }
        section("More")
        row("Open their page in Dipash", "Pauses the film", R.drawable.ic_people) { openInApp("person/${p.id}") }
    }

    /** Pauses and shows a screen of the app; Back returns to the player. */
    private fun openInApp(route: String) {
        player?.pause()
        panel.close()
        container.pendingRoute.value = route
        startActivity(Intent(this, com.dipash.app.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    private fun saveBookmarks() { val k = playable.key; val list = bookmarks; container.appScope.launch { container.settings.setBookmarks(k, list) } }

    /** The colour stage's effects; at 0 (or with colour off) a do-nothing brightness, so the stage stays in place. */
    private fun colorEffects(): List<androidx.media3.common.Effect> = buildList {
        if (color.on) {
            if (color.brightness != 0) add(androidx.media3.effect.Brightness(color.brightnessEffect))
            if (color.contrast != 0) add(androidx.media3.effect.Contrast(color.contrastEffect))
            if (color.saturation != 0) add(androidx.media3.effect.HslAdjustment.Builder().adjustSaturation(color.saturationEffect).build())
        }
        if (isEmpty()) add(androidx.media3.effect.Brightness(0f))
    }

    private fun applyColorLive() {
        val p = player ?: return
        if (effectsRunning && runCatching { p.setVideoEffects(colorEffects()) }.isSuccess) return
        addColorStage()
    }

    /**
     * Adds the colour stage to a video that started without it, without reopening the stream: media3 builds the
     * stage only when the video part starts, so the video track is switched off and on again (sound and the
     * downloaded part carry on; the picture pauses for a moment). Falls back to a full restart if that fails.
     */
    private fun addColorStage() {
        val p = player ?: return
        if (colorBlocked || p.currentTracks.groups.none { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }) return
        val params = p.trackSelectionParameters
        val ok = runCatching {
            p.setVideoEffects(colorEffects())
            p.trackSelectionParameters = params.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
        }.isSuccess
        if (!ok) { restartPlayer(); return }
        effectsRunning = true
        addingColorStage = true
        // Switch the video back on once it has actually gone off (two quick changes could cancel out).
        p.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                if (tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }) return
                p.removeListener(this)
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false).build()
                handler.postDelayed({ addingColorStage = false }, 1_500)
            }
        })
    }

    /**
     * Colour changes never stop the video: once the stage is in place, changes (back to 0, Reset, colour off) apply
     * live and the stage stays until the next video. Turning colour on for a video that started without it adds the
     * stage with a moment's pause of the picture ([addColorStage]). The stage uses the graphics chip while in place.
     */
    private fun changeColor(updated: ColorAdjust) {
        color = updated
        savePlayerPrefs(prefs.copy(color = updated.encode()))
        handler.removeCallbacks(applyColorSoon)
        when {
            effectsRunning -> handler.postDelayed(applyColorSoon, 120)
            updated.active -> handler.postDelayed({ if (color.active && !effectsRunning) addColorStage() }, 300)
        }
    }

    private fun colorPage() = CinemaPanel.Page("Colour") {
        val supported = !colorBlocked && ColorAdjust.supported(player?.videoFormat)
        if (colorFailed) note("This phone couldn't play this video with colour adjustment, so it's off for this video. It stays on for others.")
        else if (!supported) note("Colour adjustment isn't offered for HDR and Dolby Vision video: it would flatten the picture to SDR.")
        else {
            toggle("Adjust colour", "Uses the graphics chip while on: a little more battery", color.on) { on -> changeColor(color.copy(on = on)); panel.refresh() }
            if (color.on) {
                fun fmt(v: Float) = v.roundToInt().let { if (it > 0) "+$it" else "$it" }
                slider("Brightness", color.brightness.toFloat(), -50f, 50f, 5f, ::fmt) { changeColor(color.copy(brightness = it.roundToInt())) }
                slider("Contrast", color.contrast.toFloat(), -50f, 50f, 5f, ::fmt) { changeColor(color.copy(contrast = it.roundToInt())) }
                slider("Saturation", color.saturation.toFloat(), -50f, 50f, 5f, ::fmt) { changeColor(color.copy(saturation = it.roundToInt())) }
                row("Reset", null, chevron = false) { changeColor(color.copy(brightness = 0, contrast = 0, saturation = 0)); panel.refresh() }
                note("Kept for every video. Turning it on or off restarts the picture for a moment.")
            }
        }
    }

    private fun resolution(f: androidx.media3.common.Format?) = f?.takeIf { it.width > 0 }?.let { "${it.width}×${it.height}" } ?: "—"

    private fun infoPage() = CinemaPanel.Page(INFO_TITLE) {
        val p = player
        val v = p?.videoFormat
        val a = p?.audioFormat
        val counters = p?.videoDecoderCounters?.also { it.ensureUpdated() }
        section("Video")
        stat("Picture", listOf(resolution(v), Diagnostics.codec(v?.sampleMimeType), Diagnostics.hdr(v)).joinToString(" · "))
        stat("Frame rate", Diagnostics.fps(v))
        stat("Bitrate", Diagnostics.bitrate(v?.bitrate?.toLong() ?: 0))
        stat("Decoder", videoDecoder?.let { "$it · ${Diagnostics.decoderKind(it)}" } ?: "—")
        stat("Dropped frames", counters?.let { Diagnostics.dropped(it.droppedBufferCount, it.renderedOutputBufferCount) } ?: "—")
        stat("Colour", if (effectsRunning) "Adjusted (GPU)" else "Untouched")
        section("Audio")
        stat("Format", listOfNotNull(Diagnostics.codec(a?.sampleMimeType), a?.channelCount?.let { Diagnostics.channels(it) }, a?.sampleRate?.takeIf { it > 0 }?.let { "${it / 1000.0} kHz".replace(".0 ", " ") }).joinToString(" · "))
        stat("Output", if (sound.downmix && (a?.channelCount ?: 0) >= 6) "Mixed to stereo by Dipash" else "As decoded")
        stat("Decoder", audioDecoder?.let { "$it · ${Diagnostics.decoderKind(it)}" } ?: "—")
        section("Stream")
        stat("From", "${playable.origin} · ${Diagnostics.host(playable.uri)}")
        playable.why?.let { stat("Chosen", it) }
        stat("Buffered ahead", p?.let { "${((it.bufferedPosition - it.currentPosition).coerceAtLeast(0) / 1000)} s" } ?: "—")
        stat("Network", Diagnostics.bitrate(bandwidth))
        section("Start")
        stat("Time to start", startTiming.line)
        startTiming.slowest?.let { stat("Why", it) }
        startTiming.addonLine?.let { stat("Add-ons", it) }
        StartMemory.line(StartMemory.load(applicationContext), playable.origin.takeIf { playable.canSwitch })?.let { stat("Usually starts", it) }
        toggle("Stats on screen", "A small live box in the corner", prefs.statsOverlay) { on -> savePlayerPrefs(prefs.copy(statsOverlay = on)); handler.post(statsTick) }
    }

    private fun statsText(): String {
        val p = player ?: return ""
        val v = p.videoFormat
        val a = p.audioFormat
        val c = p.videoDecoderCounters?.also { it.ensureUpdated() }
        return listOf(
            "${resolution(v)} ${Diagnostics.codec(v?.sampleMimeType)} ${Diagnostics.hdr(v)} ${Diagnostics.fps(v)}",
            "${Diagnostics.bitrate(v?.bitrate?.toLong() ?: 0)} · ${Diagnostics.decoderKind(videoDecoder)}",
            "dropped ${c?.droppedBufferCount ?: 0} / ${c?.renderedOutputBufferCount ?: 0}",
            "buffer ${((p.bufferedPosition - p.currentPosition).coerceAtLeast(0) / 1000)} s · net ${Diagnostics.bitrate(bandwidth)}",
            "${Diagnostics.codec(a?.sampleMimeType)} ${Diagnostics.channels(a?.channelCount ?: 0)}" + if (sound.downmix && (a?.channelCount ?: 0) >= 6) " → stereo" else "",
            "start: ${startTiming.line}",
        ).joinToString("\n")
    }

    private fun applyImmersive() {
        if (!::playerView.isInitialized) return
        // Across the room the controls stay a little longer.
        playerView.controllerShowTimeoutMs = if (prefs.immersive) 2000 else if (isTv) 5000 else 3500
        playerView.findViewById<View>(androidx.media3.ui.R.id.exo_controls_background)?.alpha = if (prefs.immersive) 0.6f else 1f
        if (::topBar.isInitialized) topBar.visibility = if (prefs.immersive || isLocked || !controlsShowing) View.GONE else View.VISIBLE
    }

    private fun pipAction(icon: Int, title: String, cmd: Int) = android.app.RemoteAction(
        android.graphics.drawable.Icon.createWithResource(this, icon), title, title,
        android.app.PendingIntent.getBroadcast(this, cmd, Intent(PIP_ACTION).setPackage(packageName).putExtra(PIP_CMD, cmd),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT),
    )

    private fun updatePipActions() { if (isInPictureInPictureMode) runCatching { setPictureInPictureParams(pipParams()) } }

    private fun controlsPage() = CinemaPanel.Page("Controls") {
        val now = ControlMode.parse(prefs.controls)
        ControlMode.entries.forEach { m ->
            choice(m.label, m.detail, selected = m == now) {
                val updated = prefs.copy(controls = m.name)
                applyPlayerPrefs(updated)
                container.appScope.launch { container.settings.setPlayer(updated) }
                panel.refresh()
            }
        }
        if (playable.nextLabel != null) toggle("Next episode countdown", "Counts down 10 s at the credits, then opens the next episode", prefs.autoNext) { on ->
            val updated = prefs.copy(autoNext = on)
            applyPlayerPrefs(updated)
            container.appScope.launch { container.settings.setPlayer(updated) }
        }
        toggle("Clock", "The current time at the top", prefs.showClock) { on -> savePlayerPrefs(prefs.copy(showClock = on)); updateClock() }
        note("Tap the time right of the timeline for time left, total length or when it ends. Also in Settings → Player.")
    }

    private fun applyControlMode() {
        if (!::playerView.isInitialized) return
        val m = ControlMode.parse(prefs.controls)
        fun show(id: Int, on: Boolean) { playerView.findViewById<View>(id)?.visibility = if (on) View.VISIBLE else View.GONE }
        val pip = packageManager.hasSystemFeature("android.software.picture_in_picture")
        show(R.id.cin_speed, m != ControlMode.Simple)
        // TV: the picture size (Fit, Fill, Zoom, Stretch) is always on screen; lock and picture-in-picture are for
        // touch screens and phones, so they're left off.
        show(R.id.cin_fit, m != ControlMode.Simple || isTv)
        show(R.id.cin_pip, m != ControlMode.Simple && pip && !isTv)
        show(R.id.cin_lock, !isTv)
        val power = m == ControlMode.Power || m == ControlMode.Expert
        show(R.id.cin_chapters, power && markers.chapters.isNotEmpty())
        show(R.id.cin_timer, power)
        show(R.id.cin_ab, power)
        show(R.id.cin_stats, m == ControlMode.Expert)
    }

    private fun resetCountdown() {
        if (countdown < 0 && stayButton.visibility == View.GONE) return
        countdown = -1
        nextButton.text = nextText
        stayButton.visibility = View.GONE
    }

    /** Opt-in only (Settings → Player): 10 s at the credits, or as the episode ends; "Stay" cancels it. */
    private fun updateCountdown(p: Player, d: Long, pos: Long) {
        val inCredits = markers.segments.any { it.kind == com.dipash.app.core.data.sources.SegmentKind.Credits && pos >= it.startMs }
        val eligible = prefs.autoNext && !countdownDismissed && dream.choice != DreamTimer.END_OF_VIDEO && dream.choice != DreamTimer.AT_CREDITS && p.isPlaying && (inCredits || d - pos <= 12_000)
        if (!eligible) { resetCountdown(); return }
        countdown = if (countdown < 0) 10 else countdown - 1
        if (countdown <= 0) { playNext(); return }
        nextButton.text = "Next episode in $countdown  ›"
        stayButton.visibility = View.VISIBLE
    }

    /** The card above the timeline while dragging: the server's picture for that moment (when it has them), time and chapter. */
    private fun showPreview(timeBar: View, position: Long) {
        val p = player ?: return
        val d = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
        val chapter = markers.chapterAt(position)?.title
        previewTime.text = if (chapter != null) "${formatTime(position)}\n$chapter" else formatTime(position)
        if (markers.thumbnails == null) previewImage.visibility = View.GONE
        val root = preview.parent as View
        val rootLoc = IntArray(2).also { root.getLocationInWindow(it) }
        val barLoc = IntArray(2).also { timeBar.getLocationInWindow(it) }
        val w = preview.width.takeIf { it > 0 } ?: dp(184)
        val h = preview.height.takeIf { it > 0 } ?: dp(130)
        val x = barLoc[0] - rootLoc[0] + timeBar.width * (position.toFloat() / d) - w / 2f
        preview.x = x.coerceIn(dp(8).toFloat(), (root.width - w - dp(8)).toFloat().coerceAtLeast(dp(8).toFloat()))
        preview.y = (barLoc[1] - rootLoc[1] - h - dp(10)).toFloat()
        preview.visibility = View.VISIBLE
        requestThumbnail(position)
    }

    /** Only the newest request is fetched; earlier ones that are still loading are skipped, not queued. */
    private fun requestThumbnail(position: Long) {
        previewWanted = position
        val source = markers.thumbnails ?: return
        if (previewJob?.isActive == true) return
        previewJob = lifecycleScope.launch {
            var done = -1L
            while (previewWanted != done && preview.visibility == View.VISIBLE) {
                done = previewWanted
                val bmp = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { source.at(done) } }.getOrNull()
                if (bmp != null && preview.visibility == View.VISIBLE) { previewImage.setImageBitmap(bmp); previewImage.visibility = View.VISIBLE }
            }
        }
    }

    private fun hidePreview() { preview.visibility = View.INVISIBLE; previewWanted = -1 }

    private fun speedPresets() = SpeedPresets.decode(prefs.speedPresets)

    private fun saveSpeedPresets(list: List<Float>) = savePlayerPrefs(prefs.copy(speedPresets = SpeedPresets.encode(list)))

    private fun speedPage() = CinemaPanel.Page("Speed") {
        big(Speed.label(speed))
        val mine = speedPresets()
        if (mine.isNotEmpty()) {
            section("Your speeds")
            chips(listOf("1×") + mine.map { Speed.label(it) }, (listOf(1f) + mine).indexOfFirst { kotlin.math.abs(it - speed) < 0.001f }) { i -> setSpeed((listOf(1f) + mine)[i]) }
            if (SpeedPresets.has(mine, speed)) row("Remove ${Speed.label(speed)} from your speeds", null, chevron = false) { saveSpeedPresets(SpeedPresets.remove(mine, speed)); panel.refresh() }
            section("All speeds")
        }
        SpeedPresets.add(mine, speed)?.let { added -> row("Save ${Speed.label(speed)} as one of your speeds", "Up to ${SpeedPresets.MAX}; hold the Speed button to step through them", chevron = false) { saveSpeedPresets(added); panel.refresh() } }
        chips(Speed.presets.map { Speed.label(it).removeSuffix("×") }, Speed.presets.indexOfFirst { kotlin.math.abs(it - speed) < 0.001f }) { setSpeed(Speed.presets[it]) }
        slider("Fine", speed, Speed.MIN, Speed.MAX, Speed.STEP, { Speed.label(it) }) { setSpeedQuietly(it) }
        chips(listOf("− 0.05", "Normal", "+ 0.05"), -1) { i -> setSpeed(when (i) { 0 -> speed - Speed.STEP; 2 -> speed + Speed.STEP; else -> 1f }) }
        note(if (prefs.rememberSpeed) "Kept for ${delayKey.ifEmpty { "this video" }}. The pitch stays natural." else "This video only (Settings → Player → Remember speed).")
    }

    /** While dragging the slider: change the speed without rebuilding the page under the finger. */
    private fun setSpeedQuietly(value: Float) {
        speed = Speed.clamp(value)
        boostFrom = -1f
        player?.setPlaybackSpeed(speed)
        speedLabel.text = Speed.label(speed)
        if (::panel.isInitialized) panel.refresh()
        if (prefs.rememberSpeed) { val k = delayKey; val sp = speed; container.appScope.launch { container.settings.setSpeed(k, sp) } }
        handler.removeCallbacks(recordSpeedSoon); handler.postDelayed(recordSpeedSoon, 2_000)
    }

    private fun picturePage() = CinemaPanel.Page("Picture") {
        PictureMode.entries.filter { it != PictureMode.Custom || picture == PictureMode.Custom }.forEach { m ->
            choice(m.label, m.line, m == picture) { setPicture(m); panel.refresh() }
        }
        note("Pinch the video to zoom and drag with two fingers to frame it.")
    }


    private fun decoderPage() = CinemaPanel.Page("Decoder") {
        choice("Hardware", "Smooth and light on battery (recommended)", !softwareDecoder) { if (softwareDecoder) { panel.close(); switchDecoder(false) } }
        choice("Software", "For files the hardware decoder shows wrongly", softwareDecoder) { if (!softwareDecoder) { panel.close(); switchDecoder(true) } }
        note("TrueHD, DTS and other sound formats the phone lacks play through Dipash's built-in FFmpeg decoder either way.")
    }

    // ----- Audio -----

    private fun audioPage() = CinemaPanel.Page("Audio") {
        val exo = player
        val groups = exo?.currentTracks?.groups?.filter { it.type == C.TRACK_TYPE_AUDIO }.orEmpty()
        val options = groups.flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { g to it } }
        section("Track")
        if (options.isEmpty()) note("No audio tracks to choose from yet.")
        options.forEachIndexed { i, (g, t) ->
            choice(PlayerMath.audioLabel(g.getTrackFormat(t), i), null, g.isTrackSelected(t)) {
                val p = player ?: return@choice
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, t)).build()
                rememberTracks(audio = g.getTrackFormat(t).language)
                habits?.let { h -> val k = delayKey; val l = g.getTrackFormat(t).language; container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { h.recordAudio(k, l) } }
                refreshPanelSoon()
            }
        }
        section("Sound")
        row("Sound", soundSummary(), R.drawable.ic_equalizer) { panel.push(soundPage()) }
        if (audioPrefs.rememberTracks) note("Your choice is kept for ${delayKey.ifEmpty { "this video" }}.")
    }

    private fun soundSummary(): String {
        val a = audioPrefs
        val parts = listOfNotNull(
            a.eq.label.takeIf { a.eq != com.dipash.app.core.data.settings.EqPreset.Flat },
            "Dialogue".takeIf { a.dialogue }, "Night".takeIf { a.night }, "Boost".takeIf { a.boost > 0 }, "Bass".takeIf { a.bass > 0 },
        )
        return if (parts.isEmpty()) "Standard" else parts.take(2).joinToString(" · ") + if (parts.size > 2) " +${parts.size - 2}" else ""
    }

    private fun changeSound(change: (com.dipash.app.core.data.settings.AudioPrefs) -> com.dipash.app.core.data.settings.AudioPrefs) {
        val before = audioPrefs
        val next = change(before)
        applySound(next)
        container.appScope.launch { container.settings.setAudio(next) }
        // Downmixing is set up when a track starts: restart at the same place.
        if (next.downmix != before.downmix) restartPlayer()
    }

    private fun applySound(a: com.dipash.app.core.data.settings.AudioPrefs) {
        audioPrefs = a
        sound.dialogue = a.dialogue
        sound.night = a.night
        sound.downmix = a.downmix // read when a track starts
        player?.skipSilenceEnabled = a.skipSilence
        effects.apply(a)
    }

    private fun soundPage() = CinemaPanel.Page("Sound") {
        val a = audioPrefs
        toggle("Dialogue Focus", "Voices lifted over music and effects", a.dialogue) { on -> changeSound { it.copy(dialogue = on) }; panel.refresh() }
        toggle("Night mode", "Loud scenes softer, whispers clearer", a.night) { on -> changeSound { it.copy(night = on) }; panel.refresh() }
        section("Equaliser")
        val presets = com.dipash.app.core.data.settings.EqPreset.entries
        chips(presets.map { it.label }, presets.indexOf(a.eq)) { i -> changeSound { it.copy(eq = presets[i]) }; panel.refresh() }
        note(a.eq.line)
        slider("Bass", a.bass.toFloat(), 0f, 100f, 5f, { if (it == 0f) "Off" else "+${(it * 0.08f).roundToInt()} dB" }) { v -> changeSound { it.copy(bass = v.roundToInt()) } }
        slider("Loudness boost", a.boost.toFloat(), 0f, 100f, 5f, { if (it == 0f) "Off" else "+${(it / 10).roundToInt()} dB" }) { v -> changeSound { it.copy(boost = v.roundToInt()) } }
        if (!effects.available) note("This phone doesn't offer an equaliser to apps, so Equaliser and Bass have no effect here. Dialogue Focus, Night mode and boost still work.")
        section("More")
        toggle("Surround to stereo", "5.1 and 7.1 mixed for headphones with dialogue kept clear", a.downmix) { on -> changeSound { it.copy(downmix = on) }; panel.refresh() }
        toggle("Skip silence", "Jumps over long quiet stretches", a.skipSilence) { on -> changeSound { it.copy(skipSilence = on) }; panel.refresh() }
        toggle("Remember tracks", "Keep this series' audio and subtitle choice", a.rememberTracks) { on -> changeSound { it.copy(rememberTracks = on) }; panel.refresh() }
    }

    // ----- Subtitles -----

    private fun textTracks(): List<Pair<androidx.media3.common.Tracks.Group, Int>> =
        player?.currentTracks?.groups?.filter { it.type == C.TRACK_TYPE_TEXT }.orEmpty()
            .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { g to it } }

    private fun subtitleLabel(f: androidx.media3.common.Format, i: Int): String {
        val lang = f.language?.takeIf { it != "und" }?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.ENGLISH).ifEmpty { it } }
        return listOfNotNull(f.label?.takeIf { it.isNotBlank() && it != lang }, lang).joinToString(" · ").ifEmpty { "Subtitles ${i + 1}" } +
            if (f.selectionFlags and C.SELECTION_FLAG_FORCED != 0) " (forced)" else ""
    }

    private fun subtitlesPage() = CinemaPanel.Page("Subtitles") {
        val exo = player
        val tracks = textTracks()
        val sideOn = side != null && !sideOff
        val off = !sideOn && (exo == null || exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) || tracks.none { (g, t) -> g.isTrackSelected(t) })
        row("Repeat last line", null, R.drawable.ic_repeat_line, chevron = false) { panel.close(); repeatLine() }
        section("Track")
        choice("Off", null, off) {
            clearSide()
            val p = player ?: return@choice
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            rememberTracks(textOn = false)
            refreshPanelSoon()
        }
        // Only the preferred languages (Settings → audio languages), plus anything without a language, added files
        // and the one in use; the rest behind "Other languages".
        val (shown, hidden) = tracks.withIndex().partition { (_, gt) ->
            val (g, t) = gt
            val f = g.getTrackFormat(t)
            showAllSubtitleLanguages || (!off && !sideOn && g.isTrackSelected(t)) || SubtitleLanguages.preferred(f.language, f.id, audioLanguages)
        }
        shown.forEach { (i, gt) -> val (g, t) = gt
            choice(subtitleLabel(g.getTrackFormat(t), i), null, !off && !sideOn && g.isTrackSelected(t)) {
                clearSide()
                val p = player ?: return@choice
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, t)).build()
                rememberTracks(textOn = true, text = g.getTrackFormat(t).language)
                refreshPanelSoon()
            }
        }
        if (hidden.isNotEmpty()) row("Other languages", "${hidden.size} more", R.drawable.ic_subtitles, chevron = false) { showAllSubtitleLanguages = true; panel.refresh() }
        onlineSection()
        section("Add")
        row("Load a file", null, R.drawable.ic_file, chevron = false) { panel.close(); pickSubtitle.launch(arrayOf("*/*")) }
        section("Adjust")
        val ms = subtitleDelay.us / 1000
        row("Timing", if (ms == 0L) "In sync" else "%+.1f s".format(ms / 1000.0), R.drawable.ic_timer) { panel.push(delayPage()) }
        toggle("Auto-sync added subtitles", autoSyncState ?: "Lines them up with the dialogue, speed included, after about 2 minutes", prefs.autoSyncSubtitles) { on ->
            savePlayerPrefs(prefs.copy(autoSyncSubtitles = on))
            if (!on && autoSyncState?.startsWith("Listening") == true) autoSyncState = null
            if (on && autoSyncTrack != null && (timelineSync?.done == false || (timelineSync == null && !autoSync.done))) autoSyncState = "Listening to the dialogue…"
            panel.refresh()
        }
        if (side != null) row("Sync now", "Line this subtitle up with the dialogue heard so far", R.drawable.ic_timer, chevron = false) {
            if (timelineSync?.done != false) timelineSync = TimelineSync(side!!.cues.map { it.startMs to it.endMs }, startedAtMs = timelinePlayedMs)
            autoSyncState = "Checking…"; panel.refresh()
            runTimelineSync(force = true)
        }
        if (autoSyncMoved != null || timelineUndo != null) row("Undo auto-sync", "Put the timing back", R.drawable.ic_replay, chevron = false) { undoAutoSync(); panel.refresh() }
        row("Style", "${subtitleStyle.size.longLabel} · ${subtitleStyle.font.label}", R.drawable.ic_style) { panel.push(subtitleStylePage()) }
        note("Tip: hold the Subtitles button to repeat the last line.")
    }

    private fun delayPage() = CinemaPanel.Page("Subtitle timing") {
        val ms = subtitleDelay.us / 1000
        big(if (ms == 0L) "0.0 s" else "%+.1f s".format(ms / 1000.0))
        note(when { ms > 0 -> "Subtitles appear later"; ms < 0 -> "Subtitles appear earlier"; else -> "In sync with the file" })
        chips(listOf("−1 s", "−0.1", "+0.1", "+1 s"), -1) { i -> changeDelay(listOf(-1000L, -100L, 100L, 1000L)[i]) }
        section("Sync by ear")
        note("Let it play. Tap each one the moment it happens, for the same line, in either order.")
        row("Dialogue starts", syncByEar.speechMs?.let { "Marked at ${formatTime(it)}" } ?: "Tap when you hear the line", R.drawable.ic_audio, chevron = false) {
            player?.let { syncByEar.speech(it.currentPosition) }; finishSyncByEar()
        }
        row("Subtitle appears", syncByEar.subtitleMs?.let { "Marked at ${formatTime(it)}" } ?: "Tap when its text shows", R.drawable.ic_subtitles, chevron = false) {
            player?.let { syncByEar.subtitle(it.currentPosition) }; finishSyncByEar()
        }
        section("Applies to")
        choice("The whole series", "Every episode of ${delayKey.ifEmpty { "this title" }}", !delayForFile) { setDelayScope(file = false) }
        choice("This video only", "For one file that's out of step", delayForFile) { setDelayScope(file = true) }
        row("Reset to the file's timing", null, R.drawable.ic_replay, chevron = false) { changeDelay(null) }
    }

    private val syncByEar = SyncByEar()

    // ---------- Added subtitles drawn by Dipash (no reload) ----------

    /**
     * Shows [cues] over the picture, with the subtitle style, timing shift and auto-sync, without touching the video:
     * the player's own subtitles are turned off while it shows, and picking one of those (or Off) ends it.
     */
    @androidx.annotation.VisibleForTesting
    internal fun showSideSubtitle(cues: List<DialogueIndex.Cue>, label: String, lang: String?, key: String? = null) {
        side = SideSubtitles(cues, label, lang)
        sideOff = false
        sideShown = emptyList()
        // (A player built later turns its own subtitles off too, where it is set up.)
        player?.let { p -> p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build() }
        autoSyncTrack = SIDE_SUB
        autoSyncMoved = null
        timelineUndo = null
        // The right fix depends on the video too (a UHD Blu-ray copy runs 24 s apart from a web one): saved under the
        // subtitle and the video's release, and not at all when the video file can't be told apart.
        sideSubKey = key
        sideKey = key?.let { k -> videoIdentity()?.let { v -> "$k@$v" } }
        timelinePlayedMs = 0
        val saved = sideKey?.let { syncStore.getString(syncKey(it), null) }?.split(';')?.takeIf { it.size == 2 }
        sideScale = saved?.getOrNull(0)?.toDoubleOrNull() ?: 1.0
        sideAutoMs = saved?.getOrNull(1)?.toLongOrNull() ?: 0L
        // Listening goes on either way: a restored fix is checked quietly, and corrected if it turns out wrong.
        timelineSync = TimelineSync(side!!.cues.map { it.startMs to it.endMs }, startedAtMs = 0)
        autoSyncState = when {
            saved != null -> "Synced earlier · " + describeSideFix()
            prefs.autoSyncSubtitles -> "Listening to the dialogue…"
            else -> null
        }
        lifecycleScope.launch { setDialogue(cues, shifted = true) } // Find a line and Ask the Movie read these lines
        handler.removeCallbacks(sideTick)
        sideTick.run() // the line due now shows at once; the tick carries on from here
    }

    private fun clearSide() {
        if (side == null) return
        side = null
        sideShown = emptyList()
        handler.removeCallbacks(sideTick)
        renderSide(emptyList())
        if (autoSyncTrack == SIDE_SUB) { autoSyncTrack = null; autoSyncState = null; autoSyncMoved = null }
        timelineSync = null; timelineUndo = null; sideScale = 1.0; sideAutoMs = 0L; sideKey = null
    }

    /** Ten times a second while playing (three while paused): the lines due now, drawn only when they change. */
    private val sideTick = object : Runnable {
        override fun run() {
            val s = side ?: return
            val p = player
            val pos = testPosition ?: p?.currentPosition ?: run { handler.postDelayed(this, 300L); return }
            handler.postDelayed(this, if (p?.isPlaying == true) 100L else 300L)
            val now = if (sideOff) emptyList() else s.at(((pos - subtitleDelay.us / 1000 - sideAutoMs) / sideScale).toLong())
            if (now == sideShown) return
            sideShown = now
            renderSide(now)
            if (now.isNotEmpty()) seenCue(now.joinToString(" ") { it.text }, pos)
        }
    }

    private fun renderSide(now: List<DialogueIndex.Cue>) {
        val cues = now.map { androidx.media3.common.text.Cue.Builder().setText(it.text).build() }
        playerView.subtitleView?.setCues(subtitleLook.apply(cues))
        presentation?.subtitles?.setCues(cues)
    }

    /** Tests only: the position the added subtitle follows (Robolectric can't play a video). */
    @androidx.annotation.VisibleForTesting internal var testPosition: Long? = null
    @androidx.annotation.VisibleForTesting internal fun sideLines(): List<String> = sideShown.map { it.text }

    // ---------- Subtitle auto-sync ----------

    /** The chosen subtitle changed: an added one is listened to afresh; the file's own are left alone (already in step). */
    private fun autoSyncTrackChanged(tracks: Tracks) {
        if (side != null) return // the added subtitle Dipash draws is listened to by its own tick
        val p = player ?: return
        val on = !p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        val f = if (!on) null else tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
            .firstNotNullOfOrNull { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) } }
        val id = f?.id?.takeIf { ADDED_SUB in it }
        if (id == autoSyncTrack) return
        autoSyncTrack = id
        autoSyncMoved = null
        if (id == null) { autoSyncState = null; return }
        autoSync.newTrack(p.currentPosition)
        autoSyncState = if (prefs.autoSyncSubtitles) "Listening to the dialogue…" else null
    }

    /** Every few seconds while an added subtitle plays: decide once there's enough dialogue (about 2 minutes). */
    private val autoSyncTick = object : Runnable {
        override fun run() {
            handler.postDelayed(this, AUTO_SYNC_EVERY_MS)
            val p = player ?: return
            if (!p.isPlaying) return
            // Sound cut with no known start (an audio track or speed change): count it from the player's position
            // instead of waiting for a seek that may never come (it used to sit on "Listening…" for good).
            if (speechMeter.unanchored) speechMeter.reanchor(p.currentPosition)
            if (timelineSync != null) { timelinePlayedMs += AUTO_SYNC_EVERY_MS; if (prefs.autoSyncSubtitles) runTimelineSync(force = false); return }
            if (!prefs.autoSyncSubtitles || autoSyncTrack == null || autoSync.done) return
            if (!soundReadable()) {
                autoSync.restart(p.currentPosition, manual = true)
                autoSyncState = TimelineSync.NO_SOUND; refreshPanelSoon(); return
            }
            val fix = autoSync.decide(speechMeter.snapshot(), p.currentPosition)
            when {
                fix == null && autoSync.done -> { autoSyncState = "Couldn't tell from the dialogue · use Sync by ear"; refreshPanelSoon() }
                fix == null -> {}
                fix == 0L -> { autoSyncState = "Checked: in step"; refreshPanelSoon() }
                else -> {
                    autoSyncMoved = fix
                    autoSyncState = "Moved %+.1f s".format(fix / 1000.0)
                    delayForFile = true // this file's subtitle, not the whole series
                    changeDelay(fix, manual = false)
                    flashNote("Subtitles synced to the dialogue (%+.1f s)".format(fix / 1000.0))
                }
            }
        }
    }

    /** False when the sound can't be measured: passthrough to a TV or receiver, or a format other than 16-bit. */
    private fun soundReadable(): Boolean =
        !speechMeter.unsupportedFormat && !(timelinePlayedMs >= 20_000 && speechMeter.samplesFed == 0L)

    /**
     * Lines the added subtitle up with every stretch of dialogue heard so far (before and after seeks), off the main
     * thread. [force]: "Sync now", which answers now when there's enough, else says how much more it needs.
     */
    private fun runTimelineSync(force: Boolean) {
        val sync = timelineSync ?: return
        if (timelineBusy || sync.done) return
        timelineBusy = true
        val stretches = speechMeter.stretches()
        val readable = soundReadable() || (timelinePlayedMs < 20_000 && !speechMeter.unsupportedFormat)
        val scale = sideScale; val offset = subtitleDelay.us / 1000 + sideAutoMs; val played = timelinePlayedMs
        lifecycleScope.launch {
            val out = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { sync.decide(stretches, played, scale, offset, readable, force) }
            timelineBusy = false
            if (timelineSync !== sync) return@launch // another subtitle since
            when (out) {
                is TimelineSync.Outcome.Listening -> {
                    autoSyncState = "Listening… %s of dialogue heard (needs about %s)".format(formatTime(out.heardMs), formatTime(TimelineAlign.MIN_HEARD_MS))
                    if (force) flashNote("Keep it playing a little longer · ${formatTime(out.heardMs)} of dialogue heard so far")
                }
                is TimelineSync.Outcome.InStep -> autoSyncState = "Checked: in step"
                is TimelineSync.Outcome.GaveUp -> autoSyncState = out.reason
                is TimelineSync.Outcome.Fixed -> applyTimelineFix(out.scale, out.offsetMs)
            }
            if (force && out !is TimelineSync.Outcome.Listening && out !is TimelineSync.Outcome.Fixed) flashNote(autoSyncState ?: "")
            refreshPanelSoon()
        }
    }

    @androidx.annotation.VisibleForTesting
    internal fun applyTimelineFix(scale: Double, offsetMs: Long) {
        timelineUndo = sideScale to sideAutoMs
        sideScale = scale
        // The user's own timing stays as it is; the fix is the rest.
        sideAutoMs = offsetMs - subtitleDelay.us / 1000
        saveSideFix()
        autoSyncState = "Moved " + describeSideFix()
        flashNote("Subtitles synced to the dialogue (${describeSideFix()})")
        sideShown = emptyList(); handler.removeCallbacks(sideTick); sideTick.run()
    }

    private fun describeSideFix(): String =
        "%+.1f s".format(sideAutoMs / 1000.0) + (PlayerMath.subtitleSpeedLabel(sideScale)?.let { " · $it" } ?: "")

    /** The video file's release name (stable, unlike a debrid link), or a local file's name; null when unknown. */
    @androidx.annotation.VisibleForTesting
    internal fun videoIdentity(): String? {
        playable.release?.substringBefore('\n')?.trim()?.takeIf { it.length >= 8 }?.let { return it.lowercase() }
        val u = Uri.parse(playable.uri)
        if (u.scheme == "file" || u.scheme == "content") {
            val name = u.lastPathSegment?.substringAfterLast('/')
            if (name != null && PlayerMath.isVideoFileName(name)) return name.lowercase()
        }
        return null
    }

    private fun syncKey(key: String) = "s" + key.hashCode().toUInt() + "-" + key.length

    private fun saveSideFix() {
        val key = sideKey ?: return
        syncStore.edit().apply {
            if (sideScale == 1.0 && sideAutoMs == 0L) remove(syncKey(key)) else putString(syncKey(key), "$sideScale;$sideAutoMs")
        }.apply()
    }

    @androidx.annotation.VisibleForTesting
    internal fun undoAutoSync() {
        timelineUndo?.let { (scale, autoMs) ->
            timelineUndo = null
            sideScale = scale; sideAutoMs = autoMs
            saveSideFix()
            autoSyncState = "Undone"
            sideShown = emptyList(); handler.removeCallbacks(sideTick); sideTick.run()
            flashNote("Subtitle timing put back")
            return
        }
        val moved = autoSyncMoved ?: return
        autoSyncMoved = null
        autoSyncState = "Undone"
        changeDelay(-moved)
        flashNote("Subtitle timing put back")
    }

    /** Once both taps are in: move the subtitles by the difference, for this video, and say so. */
    private fun finishSyncByEar() {
        if (!syncByEar.bothTapped) { panel.refresh(); return }
        val fix = syncByEar.correctionMs()
        syncByEar.clear()
        if (fix == null) { flashNote("Those taps were over 30 s apart · try one line again"); panel.refresh(); return }
        delayForFile = true  // a file that's out of step, usually; the choice below can widen it to the series
        changeDelay(fix)
        flashNote(if (fix == 0L) "Already in sync" else "Subtitles moved %+.1f s · kept for this video".format(fix / 1000.0))
    }

    /** [manual]: the user changed it, so auto-sync stops for this subtitle. */
    private fun changeDelay(stepMs: Long?, manual: Boolean = true) {
        if (manual) {
            player?.let { autoSync.restart(it.currentPosition, manual = true) }
            if (autoSyncState?.startsWith("Listening") == true) autoSyncState = null
            if (timelineSync?.done == false) timelineSync = null.also { autoSyncState = null }
        }
        if (stepMs == null && side != null) { sideScale = 1.0; sideAutoMs = 0L; timelineUndo = null; saveSideFix() }
        subtitleDelay.us = if (stepMs == null) 0 else (subtitleDelay.us + stepMs * 1000).coerceIn(-45_000_000, 45_000_000)
        // The player's own subtitles re-pick their cues with a seek. An added subtitle Dipash draws reads the timing
        // live: no seek, which would flush the sound (restarting auto-sync's listening) and can stutter on large files.
        if (side != null) { sideShown = emptyList(); handler.removeCallbacks(sideTick); sideTick.run() }
        else player?.let { it.seekTo(it.currentPosition) }
        saveDelay()
        panel.refresh()
    }

    private fun setDelayScope(file: Boolean) {
        delayForFile = file
        saveDelay()
        panel.refresh()
    }

    private fun saveDelay() {
        val ms = subtitleDelay.us / 1000
        val show = delayKey
        val file = playable.key
        val forFile = delayForFile
        container.appScope.launch {
            if (forFile) container.settings.setFileSubtitleDelay(file, ms)
            else { container.settings.setFileSubtitleDelay(file, null); container.settings.setSubtitleDelay(show, ms) }
        }
    }

    private fun subtitleStylePage() = CinemaPanel.Page("Subtitle style") {
        showSampleLine()
        val st = subtitleStyle
        fun set(next: SubtitleStyle) {
            subtitleStyle = next
            applySubtitleStyle(next)
            container.appScope.launch { container.settings.setSubtitleStyle(next) }
            panel.refresh()
        }
        section("Size")
        chips(SubtitleSize.entries.map { it.label }, SubtitleSize.entries.indexOf(st.size)) { set(st.copy(size = SubtitleSize.entries[it])) }
        section("Font")
        val fonts = com.dipash.app.core.data.settings.SubtitleFont.entries
        chips(fonts.map { it.label }, fonts.indexOf(st.font)) { set(st.copy(font = fonts[it])) }
        section("Colour")
        chips(SubtitleColor.entries.map { it.label }, SubtitleColor.entries.indexOf(st.color)) { set(st.copy(color = SubtitleColor.entries[it])) }
        section("Edge")
        chips(SubtitleEdge.entries.map { it.label }, SubtitleEdge.entries.indexOf(st.edge)) { set(st.copy(edge = SubtitleEdge.entries[it])) }
        if (st.edge == SubtitleEdge.Box) {
            section("Box colour")
            val boxes = com.dipash.app.core.data.settings.SubtitleBox.entries
            chips(boxes.map { it.label }, boxes.indexOf(st.box)) { set(st.copy(box = boxes[it])) }
            slider("Box darkness", st.boxOpacity.toFloat(), 10f, 100f, 5f, { "${it.roundToInt()}%" }) { v ->
                subtitleStyle = subtitleStyle.copy(boxOpacity = v.roundToInt()); applySubtitleStyle(subtitleStyle)
                val s2 = subtitleStyle; container.appScope.launch { container.settings.setSubtitleStyle(s2) }
            }
        }
        section("Weight")
        chips(listOf("Bold", "Regular"), if (st.bold) 0 else 1) { set(st.copy(bold = it == 0)) }
        section("Line spacing")
        val gaps = com.dipash.app.core.data.settings.SubtitleSpacing.entries
        chips(gaps.map { it.label }, gaps.indexOf(st.spacing)) { set(st.copy(spacing = gaps[it])); showSampleLine(force = true) }
        slider("Height", st.position.toFloat(), 0f, SubtitleStyle.MAX_POSITION.toFloat(), 1f, { if (it == 0f) "Bottom" else "${it.roundToInt()}%" }) { v ->
            subtitleStyle = subtitleStyle.copy(position = v.roundToInt()); applySubtitleStyle(subtitleStyle)
            val s2 = subtitleStyle; container.appScope.launch { container.settings.setSubtitleStyle(s2) }
        }
        note("Changes show on the video straight away and are kept for everything you watch. Lines move above the controls while they show.")
    }

    /** A sample line on the video while styling, when no real line is on screen. */
    private fun showSampleLine(force: Boolean = false) {
        val p = player
        if (force || p == null || p.currentCues.cues.isEmpty()) {
            samplePreview = true
            // Two lines, so line spacing shows; through the same look as real lines.
            playerView.subtitleView?.setCues(subtitleLook.apply(listOf(androidx.media3.common.text.Cue.Builder().setText("The signal came from the north.\nWe followed it.").build())))
        }
    }

    /**
     * Subtitles from the user's subtitle add-ons (and OpenSubtitles with their key), right in the Subtitles panel: a few
     * per preferred language, the rest behind "More". Nothing is downloaded until one is picked.
     */
    private fun CinemaPanel.Builder.onlineSection() {
        section("Online")
        val results = onlineResults
        if (results == null) {
            if (onlineJob == null) searchOnline()
            spinner("Asking your subtitle add-ons…")
            return
        }
        val langs = audioLanguages.ifEmpty { listOf("en") }
        val (shown, more) = com.dipash.app.core.data.subtitles.SubtitleFinder.forPanel(results, langs)
        if (results.isEmpty()) {
            note(onlineProblem ?: com.dipash.app.core.data.subtitles.SubtitleFinder.NO_SOURCES)
            if (onlineProblem != com.dipash.app.core.data.subtitles.SubtitleFinder.NO_SOURCES && onlineProblem != com.dipash.app.core.data.subtitles.SubtitleFinder.NO_IMDB) {
                row("Ask again", null, R.drawable.ic_replay, chevron = false) { searchOnline(); panel.refresh() }
            }
            return
        }
        if (shown.isEmpty()) note("None in your languages (${langs.joinToString(", ") { com.dipash.app.core.data.subtitles.SubLang.name(it) }}).")
        shown.forEach { r -> onlineChoice(r) }
        if (more > 0) row("More", "$more more", R.drawable.ic_subtitles) { panel.push(onlinePage()) }
    }

    private fun CinemaPanel.Builder.onlineChoice(r: com.dipash.app.core.data.subtitles.SubtitleResult) {
        val lang = com.dipash.app.core.data.subtitles.SubLang.name(r.lang)
        val match = com.dipash.app.core.data.subtitles.SubtitleFinder.releaseMatch(r.label, playable.release ?: playable.note)
        val title = "$lang · ${r.source}" + if (match >= 3) " · same release" else ""
        val detail = if (onlineLoading == r) "Loading…" else r.label.takeIf { it != lang }
        choice(title, detail, onlineAdded == r && side != null && !sideOff) { if (onlineLoading == null) { loadOnline(r); panel.refresh() } }
    }

    private fun onlinePage() = CinemaPanel.Page("Subtitles online") {
        val results = onlineResults
        when {
            results == null -> spinner("Asking your subtitle add-ons…")
            results.isEmpty() -> note(onlineProblem ?: com.dipash.app.core.data.subtitles.SubtitleFinder.NO_SOURCES)
            else -> {
                note("Made for the same release as this file comes first: those are usually in sync.")
                results.forEach { r -> onlineChoice(r) }
            }
        }
    }

    /**
     * Asks the subtitle sources once per video (in the background; [auto]: after the picture is up). With subtitles on
     * by preference and no track in a preferred language, the best one in that language is added on its own.
     */
    private fun searchOnline(auto: Boolean = false) {
        val finder = container.subtitleFinder
        onlineResults = null
        onlineProblem = null
        onlineJob?.cancel()
        onlineJob = lifecycleScope.launch {
            val langs = audioLanguages.ifEmpty { listOf("en") }
            val q = com.dipash.app.core.data.subtitles.SubtitleQuery.resolve(playable.key) { t, id -> container.tmdb.imdbId(t, id) }
            val search = when {
                !finder.available() -> com.dipash.app.core.data.subtitles.SubtitleSearch(emptyList(), com.dipash.app.core.data.subtitles.SubtitleFinder.NO_SOURCES)
                q == null -> com.dipash.app.core.data.subtitles.SubtitleSearch(emptyList(), com.dipash.app.core.data.subtitles.SubtitleFinder.NO_IMDB)
                else -> finder.search(q, langs, playable.release ?: playable.note, subtitleExtras(),
                    fps = player?.videoFormat?.frameRate?.takeIf { it > 0 }?.toDouble())
            }
            onlineResults = search.results.take(60)
            onlineProblem = search.problem
            panel.refresh()
            if (auto) autoAddOnline()
        }
    }

    /** The playing file's name (and size, when known) for the add-ons' release matching. */
    private fun subtitleExtras(): com.dipash.app.core.data.subtitles.SubtitleExtras? {
        val name = playable.release?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
            ?: Uri.parse(playable.uri).lastPathSegment?.takeIf { PlayerMath.isVideoFileName(it) }
        return name?.let { com.dipash.app.core.data.subtitles.SubtitleExtras(filename = it) }
    }

    /** Subtitles are on by preference (this title's last choice, else Settings) but no track is in a preferred language. */
    private fun autoAddOnline() {
        if (onlineAutoTried) return
        onlineAutoTried = true
        val wants = savedTracks?.textOn ?: (autoSubtitles && audioLanguages.isNotEmpty())
        if (!wants) return
        val pref = (listOfNotNull(savedTracks?.text) + audioLanguages).mapNotNull { com.dipash.app.core.data.subtitles.SubLang.norm(it) }.distinct()
        val have = textTracks().any { (g, t) -> com.dipash.app.core.data.subtitles.SubLang.norm(g.getTrackFormat(t).language) in pref } ||
            playable.subtitles.any { (_, l) -> com.dipash.app.core.data.subtitles.SubLang.norm(l) in pref }
        if (have) return
        val best = pref.firstNotNullOfOrNull { l -> onlineResults?.firstOrNull { it.lang == l } } ?: return
        loadOnline(best, quiet = true)
    }

    /**
     * Downloads the chosen subtitle (only now), reads it (gzipped, UTF-8, UTF-16 or Windows-1252; its format from the
     * content, since links often have no extension) and adds it. A failed download leaves the video alone.
     */
    private fun loadOnline(r: com.dipash.app.core.data.subtitles.SubtitleResult, quiet: Boolean = false) {
        val finder = container.subtitleFinder
        onlineLoading = r
        lifecycleScope.launch {
            try {
                val url = finder.resolve(r)
                val ready = kotlinx.coroutines.withTimeout(20_000) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val bytes = container.playerHttp.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { res ->
                            if (!res.isSuccessful) throw java.io.IOException("${r.source} answered with an error (${res.code})")
                            res.body?.byteStream()?.use { it.readUpTo(MAX_SUBTITLE_BYTES) } ?: throw java.io.IOException("${r.source} sent an empty file")
                        }
                        val ready = com.dipash.app.core.data.subtitles.SubtitleFile.prepare(bytes, Uri.parse(url).path ?: r.label)
                            ?: throw java.io.IOException("That subtitle file isn't one Dipash can read")
                        val dir = java.io.File(cacheDir, "subtitles").apply { mkdirs() }
                        val file = java.io.File(dir, "online-${url.hashCode().toUInt()}.${ready.extension}")
                        file.writeText(ready.text, Charsets.UTF_8)
                        Triple(file, ready.mime, DialogueIndex.parse(ready.text))
                    }
                }
                val name = com.dipash.app.core.data.subtitles.SubLang.name(r.lang)
                // Drawn by Dipash (no reload, the buffer stays); only a format it can't read goes to the player.
                if (ready.third.isNotEmpty()) showSideSubtitle(ready.third, "$name · ${r.source}", r.lang, key = url)
                else addSubtitle(Uri.fromFile(ready.first), "$name · ${r.source}", ready.second, r.lang)
                onlineAdded = r
                flashNote("Subtitles: $name" + if (quiet) " (from ${r.source})" else "")
                rememberTracks(textOn = true, text = r.lang)
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                if (!quiet) flashNote("${r.source} took too long to send the subtitle. Try another.")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!quiet) flashNote(e.message ?: "Couldn't load that subtitle")
            } finally {
                onlineLoading = null
                panel.refresh()
            }
        }
    }

    // ---------- Find a line and Ask the Movie (DialogueIndex, AskContext, AskMovie) ----------

    private enum class DialogueState { Idle, Loading, None, Fetching, NotFound, Ready }

    /** The lines of the subtitle file used for searching and asking: read once per video while the player is open. */
    private var dialogue: List<DialogueIndex.Cue> = emptyList()
    private var dialogueLines: List<DialogueIndex.Line> = emptyList()
    private var dialogueState = DialogueState.Idle
    /** The file last read (so a subtitle added later is read too). */
    private var dialogueTried: String? = null
    /** Whether the lines are the playing subtitle's, so its timing shift applies (not a file fetched only for searching). */
    private var dialogueShifted = false
    private var dialogueJob: kotlinx.coroutines.Job? = null
    private var findQuery = ""
    private var findResults: LinearLayout? = null
    private val findTick = Runnable { showFindResults() }

    private var askEngine: AskMovie? = null
    private fun askMovie() = askEngine ?: AskMovie(cacheDir).also { askEngine = it }
    /** ML Kit's FeatureStatus for Gemini Nano on this device; null until checked. */
    private var askStatus: Int? = null
    private var askChecking = false
    /** This player started the model download and is following it (no status checks meanwhile). */
    private var askDownloadRunning = false
    private var askJob: kotlinx.coroutines.Job? = null
    private var askText: CharSequence = ""
    private var askAnswerView: TextView? = null
    private var askStopView: View? = null

    /** Where the film is, on the subtitle file's clock. */
    private fun dialogueNow(): Long {
        val pos = player?.currentPosition ?: 0L
        return if (dialogueShifted) pos - subtitleDelay.us / 1000 else pos
    }

    /** The subtitle file to read: the added one that's on, else the newest added, else the add-on's in a preferred language. */
    private fun dialogueCandidate(): String? {
        val streamSubs = playable.subtitles.mapIndexed { i, (url, lang) -> Triple("$ADDED_SUB$i", url, lang) }
        val added = extraSubtitles.map { Triple(it.id.orEmpty(), it.uri.toString(), it.language) }
        val all = streamSubs + added
        val on = player?.let { p -> if (p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) null else textTracks().firstOrNull { (g, t) -> g.isTrackSelected(t) }?.let { (g, t) -> g.getTrackFormat(t).id } }
        on?.let { id -> all.firstOrNull { it.first.isNotEmpty() && id.endsWith(it.first) }?.let { return it.second } }
        added.lastOrNull()?.let { return it.second }
        return streamSubs.firstOrNull { SubtitleLanguages.preferred(it.third, null, audioLanguages) }?.second ?: streamSubs.firstOrNull()?.second
    }

    /** Reads the subtitle file once (if there is one and it hasn't been read), off the main thread. */
    private fun ensureDialogue() {
        if (dialogueState == DialogueState.Ready || dialogueState == DialogueState.Loading || dialogueState == DialogueState.Fetching) return
        val source = dialogueCandidate()
        if (source == null || source == dialogueTried) { if (dialogueState == DialogueState.Idle) dialogueState = DialogueState.None; return }
        dialogueTried = source
        dialogueState = DialogueState.Loading
        dialogueJob = lifecycleScope.launch {
            val cues = loadCues(Uri.parse(source))
            if (cues.isEmpty()) dialogueState = DialogueState.None else setDialogue(cues, shifted = true)
            panel.refresh()
        }
    }

    private suspend fun setDialogue(cues: List<DialogueIndex.Cue>, shifted: Boolean) {
        dialogueLines = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { DialogueIndex.prepare(cues) }
        dialogue = cues
        dialogueShifted = shifted
        dialogueState = DialogueState.Ready
        // Batch F: kept on the phone so a memory capsule's "Find the line" can search them later (no download of its own).
        val key = playable.key
        container.appScope.launch { container.capsules.keepCues(key, cues) }
    }

    /** Downloads (or opens) a subtitle file and reads its lines; empty when it can't. At most 5 MB. */
    private suspend fun loadCues(uri: Uri): List<DialogueIndex.Cue> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val bytes = when (uri.scheme?.lowercase()) {
                "http", "https" -> container.playerHttp.newCall(okhttp3.Request.Builder().url(uri.toString()).build()).execute().use { r ->
                    if (!r.isSuccessful) null else r.body?.byteStream()?.use { it.readUpTo(MAX_SUBTITLE_BYTES) }
                }
                else -> contentResolver.openInputStream(uri)?.use { it.readUpTo(MAX_SUBTITLE_BYTES) }
            } ?: return@runCatching emptyList()
            DialogueIndex.parse(decodeSubtitle(bytes))
        }.getOrDefault(emptyList())
    }

    private fun java.io.InputStream.readUpTo(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (out.size() < max) { val n = read(buf); if (n < 0) break; out.write(buf, 0, n) }
        return out.toByteArray()
    }

    /** UTF-8 (or UTF-16 with a byte-order mark); older files in Windows-1252. */
    private fun decodeSubtitle(b: ByteArray): String {
        if (b.size >= 2 && ((b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) || (b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()))) return String(b, Charsets.UTF_16)
        val utf = String(b, Charsets.UTF_8)
        return if (utf.count { it == '�' } > 3) String(b, charset("windows-1252")) else utf
    }

    /**
     * "Get subtitles to search": the online subtitle search (add-ons, OpenSubtitles with the user's key) for the
     * preferred language; the best match is read for searching only and never turned on.
     */
    private fun fetchSubtitlesToSearch() {
        val finder = container.subtitleFinder
        dialogueState = DialogueState.Fetching
        panel.refresh()
        dialogueJob?.cancel()
        dialogueJob = lifecycleScope.launch {
            val cues = runCatching {
                val q = com.dipash.app.core.data.subtitles.SubtitleQuery.resolve(playable.key) { t, id -> container.tmdb.imdbId(t, id) }
                if (q == null || !finder.available()) return@runCatching emptyList()
                val langs = audioLanguages.ifEmpty { listOf("en") }
                val pref = langs.mapNotNull { com.dipash.app.core.data.subtitles.SubLang.norm(it) }
                val results = finder.find(q, langs, playable.release ?: playable.note).filter { it.lang == null || it.lang in pref }.take(3)
                var found = emptyList<DialogueIndex.Cue>()
                for (r in results) {
                    val url = runCatching { finder.resolve(r) }.getOrNull() ?: continue
                    found = loadCues(Uri.parse(url))
                    if (found.isNotEmpty()) break
                }
                found
            }.getOrDefault(emptyList())
            if (cues.isEmpty()) dialogueState = DialogueState.NotFound else setDialogue(cues, shifted = false)
            panel.refresh()
        }
    }

    /** Shown instead of the page while there are no lines yet; false once they're ready. */
    private fun CinemaPanel.Builder.dialogueMissing(): Boolean {
        ensureDialogue()
        when (dialogueState) {
            DialogueState.Ready -> return false
            DialogueState.Idle, DialogueState.Loading -> spinner("Reading the subtitles…")
            DialogueState.Fetching -> spinner("Looking for subtitles…")
            DialogueState.None -> {
                note("No subtitle file for this video yet")
                row("Get subtitles to search", null, R.drawable.ic_search, chevron = false) { fetchSubtitlesToSearch() }
            }
            DialogueState.NotFound -> {
                note("Couldn't find subtitles to search for this video.")
                row("Get subtitles to search", null, R.drawable.ic_search, chevron = false) { fetchSubtitlesToSearch() }
            }
        }
        return true
    }

    private fun findPage() = CinemaPanel.Page("Find a line", onLeave = { handler.removeCallbacks(findTick); findResults = null }) {
        if (dialogueMissing()) return@Page
        val field = field("Find a line", findQuery, onChange = { q ->
            findQuery = q
            handler.removeCallbacks(findTick); handler.postDelayed(findTick, FIND_DEBOUNCE_MS)
        }) { q ->
            findQuery = q
            handler.removeCallbacks(findTick); showFindResults()
            // With a remote, the Search key moves on to the first line found.
            findResults?.let { box -> box.post { (0 until box.childCount).map { box.getChildAt(it) }.firstOrNull { it.isFocusable }?.requestFocus() } }
        }
        findResults = group()
        showFindResults()
        if (field.isInTouchMode && findQuery.isEmpty()) field.post {
            field.requestFocus()
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showSoftInput(field, 0)
        }
    }

    /** Matching lines (up to 50, in time order); a tap goes there and closes the panel. */
    private fun showFindResults() {
        val box = findResults ?: return
        box.removeAllViews()
        if (DialogueIndex.normalize(findQuery).replace(" ", "").length < DialogueIndex.MIN_QUERY) return
        val hits = DialogueIndex.search(dialogueLines, findQuery, DialogueIndex.LIMIT, dialogueNow())
        if (hits.isEmpty()) { box.addView(panel.noteView("No line with those words")); return }
        val shift = if (dialogueShifted) subtitleDelay.us / 1000 else 0L
        hits.forEach { h ->
            val prefix = formatTime(h.cue.startMs + shift) + "  "
            val text = android.text.SpannableString(prefix + h.cue.text)
            text.setSpan(android.text.style.ForegroundColorSpan(CinemaPanel.SECONDARY), 0, prefix.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            h.ranges.forEach { r ->
                val a = prefix.length + r.first; val b = (prefix.length + r.last + 1).coerceAtMost(text.length)
                text.setSpan(android.text.style.ForegroundColorSpan(CinemaPanel.ACCENT), a, b, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), a, b, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            box.addView(panel.lineView(text, if (h.ahead) "ahead" else null) {
                val target = (h.cue.startMs + shift).coerceAtLeast(0)
                player?.let { p -> seekHistory.record(p.currentPosition, target); p.seekTo(target) }
                panel.close()
            })
        }
    }

    /** The Tools row for Ask the Movie: only when Gemini Nano can run on this device (checked once, quickly). */
    private fun CinemaPanel.Builder.askRow() {
        val st = askStatus
        if ((st == null || st == AskStatus.DOWNLOADING) && !askChecking && !askDownloadRunning) {
            askChecking = true
            lifecycleScope.launch {
                val now = askMovie().status()
                askChecking = false
                if (now != askStatus) { askStatus = now; if (panel.current?.title == TOOLS_TITLE) panel.refresh() }
            }
        }
        when (st) {
            AskStatus.AVAILABLE -> row("Ask the Movie", null, R.drawable.ic_subtitles) { panel.push(askPage()) }
            AskStatus.DOWNLOADABLE ->
                row("Ask the Movie", null, R.drawable.ic_download, chevron = false, subtitle = "Download the on-device model (once, over Wi-Fi)") { downloadAskModel() }
            AskStatus.DOWNLOADING ->
                row("Ask the Movie", null, R.drawable.ic_download, chevron = false, subtitle = "The on-device model is downloading", enabled = false) {}
            else -> Unit
        }
    }

    /** Only when the user taps it, and only on Wi-Fi (or another unmetered network). */
    private fun downloadAskModel() {
        if (getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered != false) {
            flashNote("Connect to Wi-Fi to download the on-device model"); return
        }
        askStatus = AskStatus.DOWNLOADING
        askDownloadRunning = true
        panel.refresh()
        lifecycleScope.launch {
            try {
                askMovie().download().collect { s ->
                    when (s) {
                        AskDownload.Completed -> {
                            askStatus = AskStatus.AVAILABLE
                            flashNote("The on-device model is ready"); if (panel.current?.title == TOOLS_TITLE) panel.refresh()
                        }
                        is AskDownload.Failed -> throw s.e
                        else -> Unit
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Throwable) {
                askStatus = null
                flashNote("The model download didn't finish. Try again later.")
                if (panel.current?.title == TOOLS_TITLE) panel.refresh()
            } finally { askDownloadRunning = false }
        }
    }

    private fun askPage() = CinemaPanel.Page("Ask the Movie", onLeave = { stopAsking(); askAnswerView = null; askStopView = null }) {
        if (dialogueMissing()) return@Page
        row("What's happened so far?", null, null, chevron = false) { ask("What has happened so far? Give a short recap, in order.", recentOnly = false) }
        row("Who's who?", null, null, chevron = false) { ask("Who's who so far? Name the main people in the dialogue and how they are connected.", recentOnly = false) }
        row("Remind me what just happened", null, null, chevron = false) { ask("Remind me what just happened in the last few minutes.", recentOnly = true) }
        field("Ask about what you've seen…", action = android.view.inputmethod.EditorInfo.IME_ACTION_SEND) { q -> if (q.isNotBlank()) ask(q, recentOnly = false) }
        val box = group()
        askAnswerView = panel.noteView(askText, CinemaPanel.TEXT, 14.5f).also { box.addView(it) }
        askStopView = panel.lineView("Stop") { stopAsking(); setAnswer(askText.toString().ifBlank { "Stopped." }) }.also {
            it.visibility = if (askJob?.isActive == true) View.VISIBLE else View.GONE
            box.addView(it)
        }
        note("Answers come only from the dialogue up to now, worked out on this phone. It can't see the picture, so it may miss things.")
    }

    private fun setAnswer(s: CharSequence) { askText = s; askAnswerView?.text = s }

    /** Asks the on-device model, off the main thread; spoiler-proof: only lines up to now are given. */
    private fun ask(question: String, recentOnly: Boolean) {
        askJob?.cancel()
        val cues = dialogue.takeIf { it.isNotEmpty() } ?: return
        val now = dialogueNow()
        setAnswer("Working it out on this phone…")
        askStopView?.visibility = View.VISIBLE
        askJob = lifecycleScope.launch {
            try {
                val answer = askMovie().answer(playable.key, cues, now, question, recentOnly) { partial -> if (askJob?.isActive == true) setAnswer(partial) }
                setAnswer(answer.ifBlank { AskContext.UNKNOWN })
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Throwable) { setAnswer(AskMovie.message(e)) }
            finally { askStopView?.visibility = View.GONE }
        }
    }

    private fun stopAsking() { askJob?.cancel(); askJob = null; askStopView?.visibility = View.GONE }

    /**
     * Subtitle Time Machine: back to where the last line started, so a missed line plays again with its text.
     * Pressing again within a few seconds goes one more line back.
     */
    private fun repeatLine() {
        val p = player ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        repeatDepth = if (now - lastRepeatAt < 4000) repeatDepth + 1 else 0
        lastRepeatAt = now
        val pos = p.currentPosition
        val starts = cueStarts.filter { it <= pos - 300 }
        val target = starts.getOrNull(starts.size - 1 - repeatDepth)
        val textOff = p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) || textTracks().none { (g, t) -> g.isTrackSelected(t) }
        if (target == null) {
            p.seekTo((pos - 5_000).coerceAtLeast(0))
            showIndicator(if (textOff) "Back 5 s · subtitles are off" else "Back 5 s")
        } else {
            p.seekTo((target - 250).coerceAtLeast(0))
            showIndicator(if (repeatDepth == 0) "Repeating the last line" else "One more line back")
        }
    }

    /** Keeps this series' audio language and subtitle choice, when Remember tracks is on. */
    private fun rememberTracks(audio: String? = null, textOn: Boolean? = null, text: String? = null) {
        if (!audioPrefs.rememberTracks) return
        val cur = savedTracks ?: currentTrackChoice()
        val next = com.dipash.app.core.data.settings.TrackChoice(
            audio = audio ?: cur.audio,
            text = if (textOn == true) text ?: cur.text else cur.text,
            textOn = textOn ?: cur.textOn,
        )
        savedTracks = next
        val k = delayKey
        container.appScope.launch { container.settings.setTracks(k, next) }
    }

    private fun currentTrackChoice(): com.dipash.app.core.data.settings.TrackChoice {
        val groups = player?.currentTracks?.groups.orEmpty()
        fun selectedLang(type: Int) = groups.filter { it.type == type }.firstNotNullOfOrNull { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it).language } }
        val textOn = player?.trackSelectionParameters?.disabledTrackTypes?.contains(C.TRACK_TYPE_TEXT) != true && groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
        return com.dipash.app.core.data.settings.TrackChoice(selectedLang(C.TRACK_TYPE_AUDIO), selectedLang(C.TRACK_TYPE_TEXT), textOn)
    }

    // ---------- gestures ----------

    /** TV remotes and keyboards: see [TvKeys]. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val prompt = when {
            ::skipButton.isInitialized && skipButton.visibility == View.VISIBLE -> skipButton
            ::nextRow.isInitialized && nextRow.visibility == View.VISIBLE && nextButton.visibility == View.VISIBLE -> nextButton
            ::lighterPill.isInitialized && lighterPill.visibility == View.VISIBLE -> lighterPill
            else -> null
        }
        val a = TvKeys.action(event.keyCode, controlsShowing, isLocked, ::panel.isInitialized && panel.isOpen, promptShowing = prompt != null)
        if (a == TvKey.PassThrough) {
            // Holding Left or Right on the seek bar scrubs faster the longer it is held.
            val bar = currentFocus as? DefaultTimeBar
            if (bar != null && event.action == KeyEvent.ACTION_DOWN && TvKeys.isScrubKey(event.keyCode)) {
                val duration = player?.duration?.takeIf { it != C.TIME_UNSET } ?: 0L
                bar.setKeyTimeIncrement(TvScrub.stepMs(event.repeatCount, duration))
            }
            return super.dispatchKeyEvent(event)
        }
        if (event.action != KeyEvent.ACTION_DOWN) return true
        val exo = player ?: return true
        val panelOpen = ::panel.isInitialized && panel.isOpen
        when (a) {
            TvKey.TogglePlay -> { if (event.repeatCount == 0) { if (exo.isPlaying) exo.pause() else exo.play(); if (!panelOpen) playerView.showController() } }
            TvKey.Play -> { if (event.repeatCount == 0) { exo.play(); if (!panelOpen) playerView.showController() } }
            TvKey.Pause -> { if (event.repeatCount == 0) { exo.pause(); if (!panelOpen) playerView.showController() } }
            TvKey.PressPrompt -> { if (event.repeatCount == 0) prompt?.performClick() }
            // A press jumps by the seek step; holding Left / Right speeds up like rewind / fast-forward, added up in the label.
            TvKey.SeekBack -> if (event.repeatCount > 0) scrubKey(false, event.repeatCount) else onDoubleTap(false)
            TvKey.SeekForward -> if (event.repeatCount > 0) scrubKey(true, event.repeatCount) else onDoubleTap(true)
            TvKey.ScrubBack -> scrubKey(false, event.repeatCount)
            TvKey.ScrubForward -> scrubKey(true, event.repeatCount)
            TvKey.ShowControls -> playerView.showController()
            TvKey.OpenTools -> { if (event.repeatCount == 0) openPanel(toolsPage()) }
            TvKey.ClosePanel -> { if (event.repeatCount == 0) panel.close() }
            TvKey.PassThrough -> Unit
        }
        return true
    }

    /** Rewind / fast-forward keys: [TvScrub] steps (10 s, then 30 s and 60 s while held), added up in the label. */
    private fun scrubKey(forward: Boolean, repeatCount: Int) {
        val exo = player ?: return
        val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        val step = TvScrub.stepMs(repeatCount, duration).let { if (forward) it else -it }
        val from = exo.currentPosition
        seekTotal = if (repeatCount > 0 || (indicator.visibility == View.VISIBLE && seekTotal != 0L && (seekTotal > 0) == forward)) seekTotal + step else step
        exo.seekTo(PlayerMath.seekTarget(from, step, duration))
        showIndicator(PlayerMath.seekLabel(seekTotal), keepSeek = true)
        if (repeatCount == 0 && abs(step) >= 15_000) seekHistory.record(from, exo.currentPosition)
        updateTimes()
    }

    override fun controlsVisible() = controlsShowing
    override fun locked() = isLocked

    override fun onTap() {
        if (isLocked) flashUnlock() else if (controlsShowing) playerView.hideController() else playerView.showController()
    }

    override fun onDoubleTap(forward: Boolean) {
        val exo = player ?: return
        val step = if (forward) seekStepMs else -seekStepMs
        // Repeated double-taps add up while the label is still showing.
        seekTotal = if (indicator.visibility == View.VISIBLE && (seekTotal > 0) == forward && seekTotal != 0L) seekTotal + step else step
        val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        exo.seekTo(PlayerMath.seekTarget(exo.currentPosition, step, duration))
        showIndicator(PlayerMath.seekLabel(seekTotal), keepSeek = true)
        if (abs(seekTotal) >= 15_000 && abs(seekTotal) - abs(step) < 15_000) seekHistory.record(exo.currentPosition - seekTotal + step, exo.currentPosition)
    }

    override fun onBrightness(delta: Float) {
        if (brightness < 0) {
            brightness = window.attributes.screenBrightness.takeIf { it >= 0 }
                ?: (Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
        }
        brightness = (brightness + delta).coerceIn(0.01f, 1f)
        window.attributes = window.attributes.apply { screenBrightness = brightness }
        showIndicator("Brightness ${(brightness * 100).roundToInt()}%")
    }

    override fun onVolume(delta: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat()
        if (volume < 0) volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
        volume = (volume + delta * max).coerceIn(0f, max)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume.roundToInt(), 0)
        showIndicator(if (volume.roundToInt() == 0) "Muted" else "Volume ${(volume / max * 100).roundToInt()}%")
    }

    override fun onGestureEnd() { volume = -1f }

    override fun onSeekDrag(dxFraction: Float) {
        val exo = player ?: return
        val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        if (seekDragStart < 0) seekDragStart = exo.currentPosition
        seekDragOffset = SwipeSeek.offset(dxFraction, duration)
        val target = SwipeSeek.target(seekDragStart, seekDragOffset, duration)
        indicator.text = SwipeSeek.label(target - seekDragStart) + "   " + formatTime(target) + if (duration > 0) " / " + formatTime(duration) else ""
        indicator.visibility = View.VISIBLE
        handler.removeCallbacks(hideIndicator)
    }

    override fun onSeekCommit() {
        val exo = player
        if (exo != null && seekDragStart >= 0 && seekDragOffset != 0L) {
            val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            val target = SwipeSeek.target(seekDragStart, seekDragOffset, duration)
            seekHistory.record(seekDragStart, target)
            exo.seekTo(target)
        }
        seekDragStart = -1; seekDragOffset = 0
        handler.removeCallbacks(hideIndicator)
        handler.postDelayed(hideIndicator, 600)
    }

    override fun onHold(start: Boolean) {
        val exo = player ?: return
        if (start && exo.isPlaying) {
            boostFrom = exo.playbackParameters.speed
            exo.setPlaybackSpeed(Speed.BOOST)
            indicator.text = "${Speed.label(Speed.BOOST)}  ››"
            indicator.visibility = View.VISIBLE
            handler.removeCallbacks(hideIndicator)
        } else if (!start && boostFrom > 0) {
            exo.setPlaybackSpeed(boostFrom)
            boostFrom = -1f
            handler.post(hideIndicator)
        }
    }

    override fun onPinch(scaleFactor: Float, panX: Float, panY: Float) {
        if (picture != PictureMode.Custom) {
            customScale = contentFrame.scaleX.takeIf { it > 0 } ?: 1f
            if (picture == PictureMode.Fill || picture == PictureMode.Stretch) { customScale = 1f }
            this.panX = 0f; this.panY = 0f
            picture = PictureMode.Custom
            applyPicture()
        }
        customScale = (customScale * scaleFactor).coerceIn(1f, PictureMode.MAX_SCALE)
        this.panX += panX; this.panY += panY
        applyPicture()
        showIndicator("Zoom ${(customScale * 100).roundToInt()}%")
    }

    override fun onPinchEnd() {
        // Pinched back to the normal size: that's just Fit.
        if (picture == PictureMode.Custom && customScale < 1.03f) setPicture(PictureMode.Fit, announce = false)
        updateFitLabel()
    }

    override fun onTwoFingerTap() {
        val exo = player ?: return
        if (exo.isPlaying) { exo.pause(); showIndicator("Paused") } else { exo.play(); showIndicator("Playing") }
    }

    private var rotationLocked = false

    override fun onSwipeDown() {
        when (SwipeDownAction.parse(prefs.swipeDown)) {
            SwipeDownAction.Off -> Unit
            SwipeDownAction.Hide -> if (::panel.isInitialized && panel.isOpen) panel.close() else playerView.hideController()
            SwipeDownAction.Rotation -> {
                rotationLocked = !rotationLocked
                requestedOrientation = if (rotationLocked) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                showIndicator(if (rotationLocked) "Rotation locked" else "Rotation unlocked")
            }
            SwipeDownAction.Pip -> if (packageManager.hasSystemFeature("android.software.picture_in_picture")) runCatching { enterPictureInPictureMode(pipParams()) } else showIndicator("Picture-in-picture isn't available")
        }
    }

    override fun onThreeFingerTap() {
        val exo = player ?: return
        side?.let {
            sideOff = !sideOff
            sideShown = emptyList(); renderSide(emptyList()); handler.removeCallbacks(sideTick); handler.post(sideTick)
            showIndicator(if (sideOff) "Subtitles off" else "Subtitles on")
            rememberTracks(textOn = !sideOff, text = it.lang)
            return
        }
        val texts = exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        if (texts.isEmpty()) { showIndicator("No subtitles in this video"); return }
        val on = texts.any { it.isSelected } && !exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        val b = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, on)
        if (!on && texts.none { it.isSelected }) {
            // Nothing chosen yet: take the first in the user's languages, else the first one.
            val g = texts.firstOrNull { g -> audioLanguages.any { g.getTrackFormat(0).language?.startsWith(it) == true } } ?: texts.first()
            b.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0))
        }
        exo.trackSelectionParameters = b.build()
        showIndicator(if (on) "Subtitles off" else "Subtitles on")
        rememberTracks(textOn = !on)
    }

    // ---------- Cinema Mode controls ----------

    private fun applyPlayerPrefs(pp: com.dipash.app.core.data.settings.PlayerPrefs) {
        val stepChanged = pp.seekStepSec != prefs.seekStepSec
        prefs = pp
        if (WhoCardsMode.parse(pp.whoCards) == WhoCardsMode.Off) whoOverlay?.hide()
        timeLabel = TimeLabel.parse(pp.timeLabel)
        if (::remaining.isInitialized) { remaining.contentDescription = timeLabel.description; updateTimes() }
        if (::gestures.isInitialized) gestures.config = GestureLayer.Config(
            swipeSeek = pp.swipeSeek, holdBoost = pp.holdBoost, pinchZoom = pp.pinchZoom,
            twoFingerTap = pp.twoFingerPause, threeFingerTap = pp.threeFingerSubtitles, brightnessVolume = pp.brightnessVolume,
            swipeDown = SwipeDownAction.parse(pp.swipeDown) != SwipeDownAction.Off,
        )
        if (stepChanged) updateStepDescriptions()
        applyControlMode()
        applyImmersive()
        if (::statsView.isInitialized) handler.post(statsTick)
    }

    private fun updateStepDescriptions() {
        if (!::playerView.isInitialized) return
        playerView.findViewById<View>(R.id.cin_rew)?.contentDescription = "Back ${prefs.seekStepSec} seconds"
        playerView.findViewById<View>(R.id.cin_ffwd)?.contentDescription = "Forward ${prefs.seekStepSec} seconds"
    }

    // ---------- 1.8.2: hold the back/forward button to keep seeking ----------
    private var holdDir = 0
    private var holdFrom = -1L
    private var holdTarget = -1L
    private var holdSince = 0L
    private val holdStart = Runnable {
        val exo = player ?: return@Runnable
        holdFrom = exo.currentPosition; holdTarget = holdFrom; holdSince = android.os.SystemClock.uptimeMillis()
        holdTick.run()
    }
    private val holdTick: Runnable = object : Runnable {
        override fun run() {
            val exo = player ?: return
            if (holdDir == 0) return
            val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            holdTarget = SwipeSeek.target(holdTarget, holdDir * HoldSeek.tick(android.os.SystemClock.uptimeMillis() - holdSince, seekStepMs), duration)
            handler.removeCallbacks(hideIndicator)
            indicator.text = SwipeSeek.label(holdTarget - holdFrom) + "   " + formatTime(holdTarget) + if (duration > 0) " / " + formatTime(duration) else ""
            indicator.visibility = View.VISIBLE
            playerView.showController()  // keeps the controls from hiding mid-hold
            handler.postDelayed(this, HoldSeek.TICK_MS)
        }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun holdToSeek(button: View?, forward: Boolean) {
        button ?: return
        button.setOnTouchListener { b, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    holdDir = if (forward) 1 else -1; holdFrom = -1
                    handler.postDelayed(holdStart, android.view.ViewConfiguration.getLongPressTimeout().toLong())
                    false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(holdStart); handler.removeCallbacks(holdTick)
                    holdDir = 0
                    if (holdFrom < 0) false  // a quick press: the normal click seeks one step
                    else {
                        player?.let { exo -> if (holdTarget != holdFrom) { seekHistory.record(holdFrom, holdTarget); exo.seekTo(holdTarget) } }
                        holdFrom = -1
                        b.isPressed = false
                        handler.postDelayed(hideIndicator, 600)
                        true  // the hold replaced the click
                    }
                }
                else -> false
            }
        }
    }

    private fun bindControls() {
        val v = playerView
        fun action(id: Int, onClick: (View) -> Unit) = v.findViewById<View>(id).setOnClickListener(onClick)
        speedLabel = v.findViewById(R.id.cin_speed_label)
        fitLabel = v.findViewById(R.id.cin_fit_label)
        remaining = v.findViewById(R.id.cin_remaining)
        action(R.id.cin_rew) { seekBy(-seekStepMs) }
        action(R.id.cin_ffwd) { seekBy(seekStepMs) }
        holdToSeek(v.findViewById(R.id.cin_rew), forward = false)
        holdToSeek(v.findViewById(R.id.cin_ffwd), forward = true)
        action(R.id.cin_speed) { openPanel(speedPage()) }
        // Hold Speed: step through 1× and your own speeds.
        v.findViewById<View>(R.id.cin_speed).setOnLongClickListener {
            val mine = speedPresets()
            if (mine.isEmpty()) { showIndicator("Save speeds on the Speed page first"); return@setOnLongClickListener true }
            setSpeed(SpeedPresets.next(mine, speed))
            showIndicator("Speed ${Speed.label(speed)}")
            true
        }
        action(R.id.cin_subs) { openPanel(subtitlesPage()) }
        v.findViewById<View>(R.id.cin_subs).setOnLongClickListener { repeatLine(); true }
        action(R.id.cin_audio) { openPanel(audioPage()) }
        action(R.id.cin_fit) { setPicture(PictureMode.cycle[(PictureMode.cycle.indexOf(picture) + 1) % PictureMode.cycle.size]) }
        v.findViewById<View>(R.id.cin_fit).setOnLongClickListener { openPanel(picturePage()); true }
        action(R.id.cin_chapters) { openPanel(chaptersPage()) }
        action(R.id.cin_timer) { openPanel(timerPage()) }
        action(R.id.cin_ab) { pressAb() }
        action(R.id.cin_stats) { openPanel(infoPage()); handler.post(statsTick) }
        v.findViewById<View>(R.id.cin_ab).setOnLongClickListener { openPanel(abPage()); true }
        action(R.id.cin_pip) { runCatching { enterPictureInPictureMode(pipParams()) } }
        action(R.id.cin_lock) { lock() }
        action(R.id.cin_moment) { saveMoment() }
        action(R.id.cin_tools) { openPanel(toolsPage()) }
        // On a TV the actions under the seek bar get a gold outline where the remote is.
        if (isTv) listOf(R.id.cin_speed, R.id.cin_subs, R.id.cin_audio, R.id.cin_fit, R.id.cin_pip, R.id.cin_lock, R.id.cin_moment, R.id.cin_chapters, R.id.cin_timer, R.id.cin_ab, R.id.cin_stats, R.id.cin_tools)
            .forEach { id -> v.findViewById<View>(id)?.background = ContextCompat.getDrawable(this, R.drawable.player_action) }
        remaining.setOnClickListener {
            timeLabel = timeLabel.next
            remaining.contentDescription = timeLabel.description
            updateTimes()
            savePlayerPrefs(prefs.copy(timeLabel = timeLabel.name))
        }
        v.findViewById<DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress)?.addListener(object : androidx.media3.ui.TimeBar.OnScrubListener {
            override fun onScrubStart(timeBar: androidx.media3.ui.TimeBar, position: Long) { scrubFrom = player?.currentPosition ?: -1; showPreview(timeBar as View, position) }
            override fun onScrubMove(timeBar: androidx.media3.ui.TimeBar, position: Long) { showPreview(timeBar as View, position) }
            override fun onScrubStop(timeBar: androidx.media3.ui.TimeBar, position: Long, canceled: Boolean) {
                hidePreview()
                if (!canceled && scrubFrom >= 0) seekHistory.record(scrubFrom, position)
                scrubFrom = -1
            }
        })
        updateStepDescriptions()
        applyControlMode()
        speedLabel.text = Speed.label(speed)
        updateFitLabel()
    }

    private fun seekBy(delta: Long) {
        val exo = player ?: return
        val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        exo.seekTo(PlayerMath.seekTarget(exo.currentPosition, delta, duration))
        updateTimes()
    }

    /** "−42:10", the total "1:58:30", or "Ends 23:42" (at the current speed); a tap on it moves to the next. */
    private fun updateTimes() {
        updateClock()
        val p = player ?: return
        val d = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: run { remaining.text = ""; return }
        remaining.text = when (timeLabel) {
            TimeLabel.Remaining -> "−" + formatTime((d - p.currentPosition).coerceAtLeast(0))
            TimeLabel.Total -> formatTime(d)
            TimeLabel.EndsAt -> TimeLabel.endsAt(System.currentTimeMillis(), p.currentPosition, d, speed, android.text.format.DateFormat.is24HourFormat(this))
        }
    }

    /** The clock in the top bar (Settings → Player, or Tools), when it's on. */
    private fun updateClock() {
        if (!::clockView.isInitialized) return
        clockView.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
        if (prefs.showClock) clockView.text = TimeLabel.clock(System.currentTimeMillis(), android.text.format.DateFormat.is24HourFormat(this))
    }

    private fun setSpeed(value: Float) {
        speed = Speed.clamp(value)
        boostFrom = -1f
        player?.setPlaybackSpeed(speed)
        speedLabel.text = Speed.label(speed)
        if (prefs.rememberSpeed) { val k = delayKey; val sp = speed; container.appScope.launch { container.settings.setSpeed(k, sp) } }
        handler.removeCallbacks(recordSpeedSoon); handler.postDelayed(recordSpeedSoon, 2_000)
    }

    private fun updateFitLabel() { if (::fitLabel.isInitialized) fitLabel.text = picture.label.substringBefore(" size") }

    private fun setPicture(mode: PictureMode, announce: Boolean = true) {
        picture = mode
        if (mode != PictureMode.Custom) { customScale = 1f; panX = 0f; panY = 0f }
        applyPicture()
        updateFitLabel()
        if (announce) showIndicator(mode.label)
        if (mode != PictureMode.Custom) container.appScope.launch { container.settings.setPictureMode(mode.name) }
    }

    /** Lays the picture out for [picture]: resize mode, a forced shape, and scale/position for zooms. */
    private fun applyPicture() {
        val frame = contentFrame ?: return
        val size = player?.videoSize
        val natural = if (size != null && size.width > 0 && size.height > 0) size.width * size.pixelWidthHeightRatio / size.height else 0f
        playerView.resizeMode = when (picture) {
            PictureMode.Fill -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            PictureMode.Stretch -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        when (picture) {
            PictureMode.Wide -> frame.setAspectRatio(16f / 9f)
            PictureMode.Classic -> frame.setAspectRatio(4f / 3f)
            else -> if (natural > 0) frame.setAspectRatio(natural)
        }
        frame.post {
            val scale = when (picture) {
                PictureMode.Zoom -> PictureMode.ZOOM_SCALE
                PictureMode.Custom -> customScale
                // One video pixel per screen pixel; may be smaller or larger than the screen.
                PictureMode.Original -> if (size != null && size.width > 0 && frame.width > 0) (size.width.toFloat() / frame.width).coerceIn(0.1f, PictureMode.MAX_SCALE) else 1f
                else -> 1f
            }
            frame.scaleX = scale; frame.scaleY = scale
            if (picture == PictureMode.Custom) {
                // Keep the picture covering its frame: pan only as far as the zoom allows.
                val maxX = (frame.width * (scale - 1f) / 2f).coerceAtLeast(0f)
                val maxY = (frame.height * (scale - 1f) / 2f).coerceAtLeast(0f)
                panX = panX.coerceIn(-maxX, maxX); panY = panY.coerceIn(-maxY, maxY)
                frame.translationX = panX; frame.translationY = panY
            } else { frame.translationX = 0f; frame.translationY = 0f }
        }
    }

    /** Rebuilds the player with the other decoder order, at the same position. */
    private fun switchDecoder(software: Boolean) {
        softwareDecoder = software
        container.appScope.launch { container.settings.setSoftwareDecoder(software) }
        restartPlayer()
        flashNote(if (software) "Software decoder" else "Hardware decoder")
    }

    private fun restartPlayer() {
        val p = player ?: return
        val position = p.currentPosition
        save()
        playerView.player = null
        p.release()
        player = null
        noPictureShown = false
        startPlayback(position)
    }

    private fun showIndicator(text: String, keepSeek: Boolean = false) {
        if (!keepSeek) seekTotal = 0
        indicator.text = text
        indicator.visibility = View.VISIBLE
        handler.removeCallbacks(hideIndicator)
        handler.postDelayed(hideIndicator, 800)
    }

    // ---------- Phase 15: second screen ----------

    private fun presentationDisplay(): android.view.Display? =
        displays.getDisplays(android.hardware.display.DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()

    /** Notices a USB-C / HDMI screen arriving or leaving; offers it once, and falls back to the phone if it goes. */
    private fun checkScreens(announce: Boolean) {
        val d = presentationDisplay()
        if (d == null) {
            val was = screen.playingThere
            if (was) showOnScreen(false, quiet = true)
            screen = screen.disconnected()
            handler.removeCallbacks(hideScreenPill); screenPill.visibility = View.GONE
            if (was) flashNote("Screen disconnected · playing here")
            return
        }
        val isNew = !screen.available
        screen = screen.connected(d.name)
        if (announce && isNew && prefs.secondScreen && !screen.playingThere && !isInPictureInPictureMode && player != null) {
            screenPill.text = "Play on ${screen.name}  ›"
            screenPill.contentDescription = "Play the video on ${screen.name}"
            screenPill.visibility = View.VISIBLE
            handler.removeCallbacks(hideScreenPill)
            handler.postDelayed(hideScreenPill, 10_000)
        }
    }

    /** Moves the picture to the connected screen (the phone keeps the controls) or back to the phone. */
    private fun showOnScreen(there: Boolean, quiet: Boolean = false) {
        val p = player
        if (there) {
            val d = presentationDisplay() ?: run { flashNote("No connected screen"); return }
            val pres = try {
                ScreenPresentation(this, d).also { it.show() }
            } catch (e: Exception) {
                // The screen went away or refused the window (WindowManager.InvalidDisplayException).
                flashNote("Couldn't use ${screen.name ?: "the screen"}"); return
            }
            presentation = pres
            styleSubtitles(pres.subtitles, subtitleStyle)
            p?.let { pres.setVideoSize(it.videoSize); it.setVideoSurfaceView(pres.surface) }
            screen = screen.show(true)
            screenCover.text = "Playing on ${screen.name}"
            screenCover.visibility = View.VISIBLE
            if (!quiet) flashNote("Playing on ${screen.name}")
        } else {
            presentation?.let { pres -> p?.clearVideoSurfaceView(pres.surface); runCatching { pres.dismiss() } }
            presentation = null
            // Rebinding gives the phone's own picture back to the player.
            if (p != null) { playerView.player = null; playerView.player = p }
            screen = screen.show(false)
            screenCover.visibility = View.GONE
            if (!quiet) flashNote("Playing on this phone")
        }
    }

    private fun screenPage() = CinemaPanel.Page("Second screen") {
        note("The picture goes to the connected screen; this phone keeps the controls. Sound follows Android's audio output (usually the screen over HDMI).")
        choice("This phone", selected = !screen.playingThere) { if (screen.playingThere) showOnScreen(false); panel.refresh() }
        choice(screen.name ?: "Connected screen", "USB-C or HDMI", selected = screen.playingThere) { if (!screen.playingThere) showOnScreen(true); panel.refresh() }
    }

    // ---------- Screen Handoff ----------

    private var handoffWatch: kotlinx.coroutines.Job? = null

    /** Paired Dipash devices on this Wi-Fi; the chosen one finds its own stream and continues from here. */
    private fun handoffPage(): CinemaPanel.Page {
        val connect = container.connect
        val page = CinemaPanel.Page("Play on another device") {
            val here = connect.nearby.value.filter { it.paired }
            if (here.isEmpty()) spinner("Looking for your paired devices on this Wi-Fi…")
            here.forEach { d -> choice(d.name, "Continue there from ${formatTime(player?.currentPosition ?: 0)}", selected = false) { handOff(d) } }
            note("The other device finds its own copy with its own add-ons and debrid account; no link or login is sent. Dipash must be open there with Connect on.")
        }
        connect.startDiscovery()
        handoffWatch?.cancel()
        handoffWatch = lifecycleScope.launch {
            try {
                connect.nearby.collect { if (panel.current === page) panel.refresh() else throw kotlinx.coroutines.CancellationException() }
            } finally { connect.stopDiscovery() }
        }
        handler.postDelayed(object : Runnable {
            override fun run() { if (panel.current === page) handler.postDelayed(this, 2_000) else handoffWatch?.cancel() }
        }, 2_000)
        return page
    }

    private fun handOff(d: com.dipash.app.core.connect.NearbyDevice) {
        val session = sessionNow() ?: return
        handoffWatch?.cancel()
        panel.open(CinemaPanel.Page("Play on another device") { spinner("Sending to ${d.name}…") })
        lifecycleScope.launch {
            val r = runCatching { container.connect.handoff(d.id, session) }
            if (r.isSuccess) { player?.pause(); save(); finish() }
            else panel.open(CinemaPanel.Page("Play on another device") { note(r.exceptionOrNull()?.message ?: "${d.name} didn't answer.") })
        }
    }

    // ---------- Chromecast ----------

    private var castWatch: kotlinx.coroutines.Job? = null
    private var castPageShown: CinemaPanel.Page? = null

    private fun castVerdict() = com.dipash.app.core.cast.CastRules.check(playable.uri, playable.headers, playable.origin)

    /** Cast devices on the Wi-Fi; looks for them only while this page is open. */
    @OptIn(UnstableApi::class)
    private fun castPage(): CinemaPanel.Page {
        val hub = container.cast
        val page = CinemaPanel.Page("Cast") {
            when (val v = castVerdict()) {
                is com.dipash.app.core.cast.CastRules.Verdict.No -> note(v.reason + ".")
                com.dipash.app.core.cast.CastRules.Verdict.Yes -> {
                    val list = hub.devices.value
                    if (list.isEmpty()) spinner("Looking for Chromecasts and Google TVs on this Wi-Fi…")
                    list.forEach { d -> choice(d.name, d.description, selected = false) { startCasting(d) } }
                    note("The Chromecast plays the video itself; this phone becomes the remote. Subtitles stay on the phone. Older Chromecasts can't play some MKV, HEVC or DTS files.")
                }
            }
        }
        castPageShown = page
        if (castVerdict() == com.dipash.app.core.cast.CastRules.Verdict.Yes) {
            hub.startDiscovery()
            castWatch?.cancel()
            castWatch = lifecycleScope.launch {
                hub.devices.collect {
                    if (panel.current === page) panel.refresh() else { hub.stopDiscovery(); castWatch?.cancel() }
                }
            }
            // Stop scanning when the page closes even if no device ever answers.
            handler.postDelayed(object : Runnable {
                override fun run() { if (panel.current === page) handler.postDelayed(this, 2_000) else { hub.stopDiscovery(); castWatch?.cancel() } }
            }, 2_000)
        }
        return page
    }

    @OptIn(UnstableApi::class)
    private fun startCasting(device: com.dipash.app.core.cast.CastDevice) {
        val hub = container.cast
        val exo = player ?: return
        val imdb = AgeRating.titleOf(playable.key)
        hub.stopDiscovery(); castWatch?.cancel()
        hub.cast(device, com.dipash.app.core.cast.CastMedia(
            uri = playable.uri, title = playable.title.substringBefore(" · "), subtitle = playable.title.substringAfter(" · ", "").ifEmpty { null },
            key = playable.key, origin = playable.origin, startMs = exo.currentPosition,
            poster = imdb?.let { "https://images.metahub.space/poster/medium/$it/img" },
        ))
        exo.pause()
        save()
        panel.open(CinemaPanel.Page("Cast") { spinner("Connecting to ${device.name}…") })
        lifecycleScope.launch {
            // Once the Chromecast has it, this screen closes and Dipash's Cast controls take over.
            val started = kotlinx.coroutines.withTimeoutOrNull(25_000) { hub.state.first { it != null } }
            if (started != null) finish()
            else panel.open(CinemaPanel.Page("Cast") { note("Couldn't reach ${device.name}. Check that it's on the same Wi-Fi and try again.") })
        }
    }

    // ---------- lock ----------

    private fun lock() {
        if (::panel.isInitialized) panel.close()
        isLocked = true
        playerView.hideController()
        playerView.useController = false
        topBar.visibility = View.GONE
        lockedBack.isEnabled = true
        flashUnlock()
    }

    private fun unlock() {
        isLocked = false
        lockedBack.isEnabled = false
        unlockButton.visibility = View.GONE
        playerView.useController = true
        playerView.showController()
    }

    private fun flashUnlock() {
        unlockButton.visibility = View.VISIBLE
        handler.removeCallbacks(hideUnlock)
        handler.postDelayed(hideUnlock, 3000)
    }

    // ---------- lifecycle ----------

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private var lastSaveAt = 0L
    /** Set when playback resumes from the server's position, for the opening note. */
    private var resumeFrom: String? = null

    /**
     * The screen stays on only while a video is meant to be playing (playing or buffering). Paused, it sleeps on
     * the phone's normal timeout; before, a paused video kept the screen lit indefinitely.
     */
    private fun updateScreenOn() {
        val p = player
        val on = p != null && p.playWhenReady && (p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_BUFFERING)
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        playerView.keepScreenOn = on
    }

    /**
     * Saves the position. [tick] is the 15-second save while playing; every other save (pause, stop, leaving the
     * player, the end, the next episode) also updates the TV home screen's Watch Next row.
     */
    private fun save(tick: Boolean = false) {
        // The add-on's short "not available" clip: its length and place mean nothing, and must not replace the
        // saved place in the real video.
        if (placeholderPlayed) return
        val p = player ?: return
        lastSaveAt = android.os.SystemClock.elapsedRealtime()
        val duration = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        val position = p.currentPosition
        val pl = playable
        val done = ended
        container.appScope.launch {
            container.playback.save(pl.key, pl.uri, pl.title, pl.origin, position, duration, done)
            if (!tick) container.watchNext.onProgressSaved(pl.key)
        }
        // Tell the user's server (Jellyfin, Emby, Plex) every 30 s at most: cheap on battery and data.
        if (reportedStart && android.os.SystemClock.elapsedRealtime() - lastReport > 30_000) report(com.dipash.app.core.data.sources.PlaybackEvent.Progress)
    }

    private var reportedStart = false
    private var lastReport = 0L

    /** Passes playback state to the source the video came from, if it keeps its own progress. */
    private fun report(event: com.dipash.app.core.data.sources.PlaybackEvent) {
        val p = player ?: return
        lastReport = android.os.SystemClock.elapsedRealtime()
        val position = p.currentPosition
        val duration = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        val key = playable.key
        container.sources.reporter(key)?.let { reporter -> container.appScope.launch { reporter.report(key, event, position, duration) } }
        // Trakt scrobbling (only when signed in, and only for titles with an IMDb id). Progress ticks aren't sent: Trakt doesn't need them.
        val trakt = container.trakt
        val action = when (event) {
            com.dipash.app.core.data.sources.PlaybackEvent.Start -> com.dipash.app.core.data.sync.Trakt.Scrobble.Start
            com.dipash.app.core.data.sources.PlaybackEvent.Pause -> com.dipash.app.core.data.sync.Trakt.Scrobble.Pause
            com.dipash.app.core.data.sources.PlaybackEvent.Stop -> com.dipash.app.core.data.sync.Trakt.Scrobble.Stop
            else -> null
        }
        if (action != null && trakt.isConnected && duration > 0) {
            val percent = if (ended) 100.0 else position * 100.0 / duration
            container.appScope.launch { runCatching { trakt.scrobble(key, action, percent) } }
        }
    }

    /**
     * Connection drops retry by themselves (and at once when the network returns); an expired link goes back
     * to the source for a fresh one and resumes at the same second; anything else is explained plainly.
     */
    private fun handleError(error: PlaybackException) {
        if (isFinishing) return
        // Colour runs the decoder into the GPU pipeline; some phones fail there (often with HEVC). Turn colour off
        // for this video and carry on from the same spot instead of blaming the file.
        if (effectsRunning && PlayerErrors.mayBeColourPipeline(error)) {
            colorBlocked = true
            colorFailed = true
            panel.close()
            restartPlayer()
            flashNote("Colour doesn't work with this video on this phone, so it's off for this video")
            return
        }
        val problem = PlayerErrors.describe(error)
        if (problem.transient) {
            val wait = PlayerErrors.retryDelayMs(retries)
            if (wait != null) {
                retries++
                indicator.text = "${problem.title} · trying again"
                indicator.visibility = View.VISIBLE
                handler.removeCallbacks(hideIndicator)
                handler.postDelayed(hideIndicator, wait)
                handler.removeCallbacks(retry)
                handler.postDelayed(retry, wait)
                return
            }
        }
        if (problem.relink && playable.canSwitch) {
            val position = player?.currentPosition ?: 0L
            save()
            setResult(RESULT_RELINK, Intent().putExtra(EXTRA_POSITION, position))
            finish()
            return
        }
        showProblem(problem)
    }

    private fun showProblem(problem: PlaybackProblem) {
        val decoder = problem.title.startsWith("This phone can't decode")
        openPanel(CinemaPanel.Page(problem.title) {
            note(problem.message)
            if (decoder) row(if (softwareDecoder) "Use the hardware decoder" else "Try the software decoder", icon = R.drawable.ic_chip) { panel.close(); switchDecoder(!softwareDecoder) }
            else row("Try again", icon = R.drawable.ic_replay) { panel.close(); retries = 0; player?.prepare() }
            if (playable.canSwitch) row("Choose another source", icon = R.drawable.ic_sources) { openSources() }
            row("Open in another player", icon = R.drawable.ic_pip) { openExternally() }
            row("Close the player", icon = R.drawable.ic_close, chevron = false) { finish() }
        })
    }

    private fun showNoPicture(format: String) {
        if (isFinishing) return
        startFailed = true; refreshStart()
        openPanel(CinemaPanel.Page("No picture on this phone") {
            note("There's no decoder on this phone for this video ($format), so only the sound would play. Another version of the stream (WEB-DL or HDR10) usually works.")
            if (playable.canSwitch) row("Choose another source", icon = R.drawable.ic_sources) { openSources() }
            row("Open in another player", icon = R.drawable.ic_pip) { openExternally() }
            row("Play the sound only", icon = R.drawable.ic_audio) { panel.close(); player?.play() }
            row("Close the player", icon = R.drawable.ic_close, chevron = false) { finish() }
        })
    }

    /** Hands the stream to another installed player (VLC, MX Player, Just Player…). */
    private fun openExternally() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(playable.uri), "video/*")
            putExtra("title", playable.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            save()
            startActivity(Intent.createChooser(intent, "Open with"))
            finish()
        } catch (e: android.content.ActivityNotFoundException) {
            toast("No other video player is installed")
        }
    }

    private fun pipParams(): PictureInPictureParams {
        val size = player?.videoSize
        val ratio = if (size != null && size.width > 0 && size.height > 0)
            Rational(size.width, size.height).let { r -> if (r.toFloat() > 2.39f) Rational(239, 100) else if (r.toFloat() < 0.42f) Rational(42, 100) else r }
        else Rational(16, 9)
        val playing = player?.isPlaying == true
        return PictureInPictureParams.Builder().setAspectRatio(ratio).setActions(listOf(
            pipAction(R.drawable.ic_replay, "Back ${prefs.seekStepSec} seconds", 1),
            pipAction(if (playing) androidx.media3.ui.R.drawable.exo_icon_pause else androidx.media3.ui.R.drawable.exo_icon_play, if (playing) "Pause" else "Play", 2),
            pipAction(R.drawable.ic_forward, "Forward ${prefs.seekStepSec} seconds", 3),
        )).build()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (prefs.pipOnLeave && !screen.playingThere && player?.isPlaying == true && packageManager.hasSystemFeature("android.software.picture_in_picture")) {
            runCatching { enterPictureInPictureMode(pipParams()) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPip, newConfig)
        playerView.useController = !isInPip && !isLocked
        if (isInPip && ::panel.isInitialized) panel.close()
        if (isInPip) whoOverlay?.hide()
        refreshStart()
        if (isInPip) { creditsPill.visibility = View.GONE; topBar.visibility = View.GONE; unlockButton.visibility = View.GONE; indicator.visibility = View.GONE; nextRow.visibility = View.GONE; skipButton.visibility = View.GONE; lighterPill.visibility = View.GONE; screenPill.visibility = View.GONE; agePlate.visibility = View.GONE; abPill.visibility = View.GONE; hidePreview(); statsView.visibility = View.GONE }
        else if (::abPill.isInitialized) { updateAb(); handler.post(statsTick) }
        if (!isInPip) refreshAge()
    }

    override fun onPause() { super.onPause(); save() }

    override fun onStart() {
        super.onStart()
        com.dipash.app.core.connect.RemoteBus.target = remote
        if (side != null) { handler.removeCallbacks(sideTick); sideTick.run() }
    }

    override fun onStop() {
        super.onStop()
        if (!isInPictureInPictureMode) { player?.pause(); handler.removeCallbacks(sideTick) } // no waking every 300 ms in the background
        if (com.dipash.app.core.connect.RemoteBus.target === remote) com.dipash.app.core.connect.RemoteBus.target = null
    }

    /** What's playing, as Dipash Connect describes it (no link, header or login). Main thread. */
    private fun sessionNow(): com.dipash.app.core.connect.PlaybackSession? {
        val p = player ?: return null
        val tracks = currentTrackChoice()
        val me = container.connect.identity
        return com.dipash.app.core.connect.PlaybackSession(
            sessionId = playable.key, contentId = playable.key, source = playable.origin, title = playable.title,
            positionMs = p.currentPosition.coerceAtLeast(0), durationMs = p.duration.takeIf { it != C.TIME_UNSET } ?: 0,
            playing = p.isPlaying, speed = speed, audioLanguage = tracks.audio, subtitleLanguage = tracks.text, subtitlesOn = tracks.textOn,
            deviceId = me.id, deviceName = me.name, updatedAt = System.currentTimeMillis(),
        )
    }

    /** Remote control from a paired phone: everything runs on the main thread. */
    private val remote = object : com.dipash.app.core.connect.RemoteTarget {
        override fun status(): com.dipash.app.core.connect.PlaybackSession? {
            val latch = java.util.concurrent.CountDownLatch(1)
            var s: com.dipash.app.core.connect.PlaybackSession? = null
            handler.post { s = runCatching { sessionNow() }.getOrNull(); latch.countDown() }
            latch.await(1, java.util.concurrent.TimeUnit.SECONDS)
            return s
        }

        override fun command(action: String, ms: Long) {
            handler.post {
                val exo = player ?: return@post
                when (action) {
                    "toggle" -> if (exo.isPlaying) exo.pause() else exo.play()
                    "play" -> exo.play()
                    "pause" -> exo.pause()
                    "seekBy" -> { seekBy(ms); showIndicator(PlayerMath.seekLabel(ms)) }
                    "seekTo" -> { exo.seekTo(ms.coerceAtLeast(0)); updateTimes() }
                    "stop" -> { exo.pause(); save(); finish() }
                }
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        askJob?.cancel(); dialogueJob?.cancel()
        askEngine?.close(); askEngine = null
        effects.release()
        runCatching { getSystemService(android.net.ConnectivityManager::class.java).unregisterNetworkCallback(network) }
        runCatching { unregisterReceiver(pipReceiver) }
        runCatching { audio.unregisterAudioDeviceCallback(headphoneWatch) }
        runCatching { displays.unregisterDisplayListener(displayWatch) }
        presentation?.let { runCatching { it.dismiss() } }
        presentation = null
        save()
        if (reportedStart) report(com.dipash.app.core.data.sources.PlaybackEvent.Stop)
        PlaybackService.detach(sessionPlayer)
        sessionPlayer = null
        handler.removeCallbacks(switchTimeout); switchJob?.cancel(); pendingSwitch = null
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        /** The start label's cross-fade. */
        private const val START_FADE_MS = 200L
        private const val EXTRA_URI = "uri"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_KEY = "key"
        private const val EXTRA_ORIGIN = "origin"
        private const val EXTRA_HEADERS = "headers"
        private const val EXTRA_SUBS = "subtitles"
        private const val EXTRA_NEXT = "next"
        private const val EXTRA_NOTE = "note"
        private const val EXTRA_SWITCH = "switch"
        private const val EXTRA_START = "start"
        private const val EXTRA_RELEASE = "release"
        private const val EXTRA_AGE = "age"
        private const val EXTRA_TIMING = "timing"
        private const val EXTRA_WATCHDOG = "watchdog"
        private const val EXTRA_YEAR = "year"
        private const val EXTRA_EXPECT_DURATION = "expectDuration"
        private const val EXTRA_WHY = "why"
        /** Result when one-tap Play's stream showed no picture in time: the app plays the next best source. */
        const val RESULT_SLOW_START = 5
        /** Result when one-tap Play's link played a short "not available" clip: the app plays the next best source. */
        const val RESULT_PLACEHOLDER = 6
        /** Id prefix of subtitles added to the video (the add-on's, online, files): only these are auto-synced. */
        private const val ADDED_SUB = "dipash-sub-"
        private const val AUTO_SYNC_EVERY_MS = 10_000L
        /** Result when the link stopped working: the app fetches a fresh one and resumes at [EXTRA_POSITION]. */
        const val RESULT_RELINK = 4
        const val EXTRA_POSITION = "position"
        /** Result when the user chose "Next episode". */
        const val RESULT_NEXT = 2
        const val RESULT_SOURCES = 3
        private const val INFO_TITLE = "Playback info"
        @androidx.annotation.VisibleForTesting internal const val SWITCH_LIMIT_MS = 20_000L
        private const val TOOLS_TITLE = "Cinema Tools"
        private const val FIND_DEBOUNCE_MS = 200L
        /** How long after the first picture the subtitle add-ons are asked. */
        /** The auto-sync id of an added subtitle Dipash draws itself. */
        private const val SIDE_SUB = "dipash-side-subtitle"
        private const val ONLINE_SUBTITLE_DELAY_MS = 1_500L
        private const val MAX_SUBTITLE_BYTES = 5 * 1024 * 1024
        private const val PIP_ACTION = "com.dipash.app.PIP"
        private const val PIP_CMD = "cmd"

        fun start(context: Context, p: Playable) { context.startActivity(intent(context, p)) }

        fun intent(context: Context, p: Playable): Intent =
                Intent(context, PlayerActivity::class.java)
                    .putExtra(EXTRA_URI, p.uri).putExtra(EXTRA_TITLE, p.title)
                    .putExtra(EXTRA_KEY, p.key).putExtra(EXTRA_ORIGIN, p.origin)
                    .putStringArrayListExtra(EXTRA_HEADERS, ArrayList(p.headers.flatMap { listOf(it.key, it.value) }))
                    .putStringArrayListExtra(EXTRA_SUBS, ArrayList(p.subtitles.flatMap { listOf(it.first, it.second.orEmpty()) }))
                    .putExtra(EXTRA_NEXT, p.nextLabel)
                    .putExtra(EXTRA_NOTE, p.note).putExtra(EXTRA_SWITCH, p.canSwitch)
                    .apply { p.startMs?.let { putExtra(EXTRA_START, it) } }
                    .putExtra(EXTRA_RELEASE, p.release)
                    .putExtra(EXTRA_AGE, p.ageRating)
                    .putExtra(EXTRA_WATCHDOG, p.watchdog)
                    .putExtra(EXTRA_YEAR, p.year).putExtra(EXTRA_EXPECT_DURATION, p.expectDurationMs)
                    .putExtra(EXTRA_WHY, p.why)
                    .putExtra(EXTRA_TIMING, p.timing?.encode())

        fun formatTime(ms: Long): String {
            val s = ms / 1000
            return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
        }
    }
}

/** Compares a saved moment's video length with the file now playing. */
object MomentLength {
    /** Minutes of difference when it's more than 3 minutes and 4% of the length, else null (same video, or unknown). */
    fun differenceMinutes(expectedMs: Long, actualMs: Long): Long? {
        if (expectedMs <= 0 || actualMs <= 0) return null
        val diff = kotlin.math.abs(expectedMs - actualMs)
        return if (diff > 180_000 && diff > expectedMs * 0.04) (diff + 30_000) / 60_000 else null
    }
}
