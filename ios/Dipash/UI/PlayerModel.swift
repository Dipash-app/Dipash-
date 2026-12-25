import SwiftUI
import Combine
import ImageIO
import Network

/// The pages of the player's side panel (Android's Cinema Tools, CinemaPanel.kt).
enum ToolPage: Hashable {
    case tools, speed, picture, colour, sound, audio, subtitles, subtitleTiming, chapters, sleep, ab, frames, timeMachine, people, person(Int), info, controls
    /// Search the subtitle file's lines (iPhone, iPad, Apple TV).
    case findLine
    /// Questions about the dialogue so far, on Apple's on-device model (iPhone and iPad, iOS 26).
    case askMovie
    /// Lighter files of the same title, ready to play (Android 2.13.14 Smaller file).
    case smaller
    /// Every subtitle the add-ons found ("More" under Subtitles → Online).
    case onlineSubtitles

    var title: String {
        switch self {
        case .tools: return "Cinema Tools"
        case .speed: return "Speed"
        case .picture: return "Picture"
        case .colour: return "Colour"
        case .sound: return "Sound"
        case .audio: return "Audio"
        case .subtitles: return "Subtitles"
        case .subtitleTiming: return "Subtitle timing"
        case .chapters: return "Chapters"
        case .sleep: return "Sleep timer"
        case .ab: return "A-B repeat"
        case .frames: return "Frame Explorer"
        case .timeMachine: return "Time Machine"
        case .people: return "Who's in this"
        case .person: return "Person"
        case .info: return "Playback info"
        case .controls: return "Controls"
        case .findLine: return "Find a line"
        case .askMovie: return "Ask the Movie"
        case .smaller: return "Smaller file"
        case .onlineSubtitles: return "Subtitles online"
        }
    }
}

/// Batch G: a Who's who card on screen: the person, and whether it is the small ring (tap for the card).
struct WhoCardShow: Identifiable, Equatable {
    let id = UUID()
    let person: Person
    let ring: Bool
}

/// Everything the player does, apart from drawing: VLC, gestures, tools, timers, lock screen. One object so the
/// screen's views stay simple. All periodic work rides on VLC's twice-a-second poll; no other timer runs.
@MainActor
final class PlayerModel: ObservableObject, PlayerGestureHandler {
    /// What is playing; changes only when Smaller file switches to a lighter copy (and back if it fails).
    private(set) var item: PlayerItem
    let vlc: VLCController
    private(set) var settings: AppSettings
    weak var app: AppModel?
    weak var play: PlayCoordinator?
    var close: () -> Void = {}

    // ---------- What the screen shows ----------
    @Published var showControls = true { didSet { if oldValue != showControls { refreshAge() } } }
    @Published var locked = false
    @Published var unlockVisible = false
    @Published private(set) var panel: [ToolPage] = []
    @Published var indicator: String?
    @Published var note: String?
    @Published var scrubbing = false
    @Published var scrubValue: Double = 0 { didSet { if scrubbing { pictures?.request(Int64(scrubValue)) } } }
    /// The server's picture for the moment being dragged to (Jellyfin trickplay, Plex BIF); nil otherwise.
    @Published private(set) var previewImage: UIImage?
    /// Timeline pictures from the user's own server, when it has them; fetched only while dragging.
    private var pictures: TimelinePictures?
    /// Subtitle menu: languages outside the preferred ones are listed too.
    @Published var showAllSubLanguages = false
    @Published private(set) var picture: PictureMode
    @Published private(set) var customScale: Double = 1
    @Published private(set) var pan: CGSize = .zero
    @Published private(set) var speed: Double = 1
    @Published private(set) var subDelayMs = 0
    @Published private(set) var delayForFile = false
    @Published private(set) var audioDelayMs = 0
    @Published private(set) var ab = AbRepeat()
    @Published private(set) var syncByEar = SyncByEar()
    @Published private(set) var sleep = SleepTimer()
    @Published private(set) var bookmarks: [Int64]
    @Published private(set) var markers = PlaybackMarkers(chapters: [], durationMs: 0)
    @Published private(set) var nextEpisode: Episode?
    @Published private(set) var countdown: Int?
    @Published private(set) var corner: CornerAction?
    @Published private(set) var creditsPill: String?
    @Published private(set) var ageRating: ContentRating?
    @Published private(set) var ageVisible = false
    /// The line at the lower centre until the picture shows (StartStep): connecting, then rolling.
    @Published private(set) var startStep: StartStep? = .connecting
    var startText: String? { startStep?.text(StartStep.kind(type: item.target.title.type, episode: item.target.episode != nil)) }
    @Published private(set) var cast: [Person]?
    @Published private(set) var people: [Int: PersonDetails] = [:]
    /// The problem panel (Android showProblem): what went wrong and what can be done.
    @Published var problem: PlaybackProblem?
    @Published var apple: Int64?
    @Published var findSubs = false
    @Published var moveTo = false
    /// Tools → Cast to a TV (iPhone and iPad, with Google Cast).
    @Published var castPicker = false
    @Published var shareFrame: URL?
    @Published private(set) var stats = ""
    @Published private(set) var dialogue: Bool
    @Published private(set) var eqPreset: EqPreset
    @Published private(set) var bass: Int
    /// The subtitle file's lines for Find a line and Ask the Movie; read when a file is added or one of them opens.
    let lines = PlayerDialogue()
    /// Batch G: the Who's who card (or ring) on screen now.
    @Published private(set) var whoCard: WhoCardShow?
    private var whoPlan = WhoCardPlan()
    private var whoMatcher: CharacterMatcher?
    private var whoLastCue: Int?
    private var whoTask: Task<Void, Never>?
    static let whoSeen: WhoSeenStore = {
        let base = (FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory)
            .appendingPathComponent("Dipash", isDirectory: true)
        return WhoSeenStore(file: base.appendingPathComponent("who-shown.json"))
    }()

    var viewSize: CGSize = .zero { didSet { if oldValue != viewSize { applyPicture() } } }
    private(set) var history = SeekHistory()
    private(set) var trail = WatchTrail()
    private(set) var remote: PlayerRemote?

    private var bag: AnyCancellable?
    private var started = false
    private var scoped = false
    private var scrobbling = false
    private var lastSave = Date()
    private var lastInfo = Date.distantPast
    private var wasPlaying = false
    private var wasEnded = false
    private var wasFailed = false
    private var tracksApplied = false
    private var pictureUp = false
    /// The start watchdog has fired (or can no longer): once per opening.
    private var watchdogDone = false
    /// Where the wait went before the picture moved (Playback info → Start).
    private(set) var timing: StartTiming
    private var openedAt = Date()
    private var watchedMs: Int64 = 0
    private var hideTask: Task<Void, Never>?
    private var noteTask: Task<Void, Never>?
    private var indicatorTask: Task<Void, Never>?
    private var unlockTask: Task<Void, Never>?
    private var ageTask: Task<Void, Never>?
    private var speedTask: Task<Void, Never>?
    private var loadTasks: [Task<Void, Never>] = []
    private var seekTotal: Int64 = 0
    private var dragStart: Int64 = -1
    private var dragOffset: Int64 = 0
    private var boostFrom: Double?
    private var originalBrightness: CGFloat?
    private var volumeF: Double = 100
    private var age = AgeSchedule()
    private var creditScenes: CreditScenes?
    private var creditsShown = false
    private var countdownEnds: Date?
    private var countdownDismissed = false
    private var headphones = HeadphoneResume()
    private var pausedByInterruption = false
    private var nowPlaying: NowPlayingBridge?
    private var appObservers: [NSObjectProtocol] = []
    private var castLoading = false
    /// The next episode is starting: nothing more to do here.
    private var leaving = false
    // Smaller file and the "Keeps stopping to load" prompt (Android 2.13.14 LighterFile)
    /// Lighter ready files of this title, worked out when Tools opens or the prompt is due (no network call).
    @Published private(set) var lighter: [LighterFile.Option] = []
    @Published private(set) var lighterPill = false
    /// "Getting the 720p file…" while the chosen file's link is fetched; the film keeps playing.
    @Published private(set) var switching: String?
    @Published private(set) var switchProblem: String?
    private var stalls = LighterFile.StallCounter()
    private var wasBuffering = false
    private var playedReady = false
    private struct PendingSwitch { let old: PlayerItem; let option: LighterFile.Option; let wasPlaying: Bool; let positionMs: Int64; let at: Date }
    private var pendingSwitch: PendingSwitch?
    private var pauseWhenPlaying = false
    private var switchTask: Task<Void, Never>?
    private var pillTask: Task<Void, Never>?
    /// One-tap's link checked for an add-on's short "not available" clip (once per opening).
    private var checkedPlaceholder = false
    /// Subtitle files the user added (Find online), put back after a switch to another file.
    private var addedSubtitles: [URL] = []

    // ---------- When things go wrong, subtitle tools (catch-up batch 4) ----------
    /// Automatic retries so far (Android's 2, 4, 8, 16, 30 s); back to 0 once playback carries on.
    private var retries = 0
    private var retryTask: Task<Void, Never>?
    private var checkTask: Task<Void, Never>?
    /// Where to reopen after a failure.
    private var recoverAtMs: Int64 = 0
    /// Set when the link was reopened (at that position) until it plays on for 5 s.
    private var reopenedAt: Int64?
    private var hadPlayed = false
    /// Watches the network only after a failure, so a returning connection retries at once.
    private var pathMonitor: NWPathMonitor?
    private var networkUp = true
    /// Installed players the link can go to, worked out when the problem panel opens.
    @Published private(set) var otherPlayers: [ExternalPlayers.App] = []
    /// "playing 1080p HEVC", what VLC actually decodes.
    @Published private(set) var playingLine: String?
    /// Subtitles → Online: the add-ons' answer (nil while not asked or asking).
    @Published private(set) var online: SubtitleSearch?
    @Published private(set) var onlineLoading: String?
    @Published private(set) var onlineAdded: String?
    private var onlineTask: Task<Void, Never>?
    private var onlineAutoTried = false
    /// A subtitle file added in the player is the one on screen (its lines are what Repeat last line uses).
    private var linesOnScreen = false
    private var addedTrack: Int32?
    private var repeatDepth = 0
    private var lastRepeat = Date.distantPast
    private var holdTask: Task<Void, Never>?
    private var holdStart: Date?
    private var holdForward = true
    private var holdTarget: Int64?
    /// Subtitles → Load a file (the Files picker).
    @Published var pickSubtitleFile = false
    /// Night mode was changed here; it needs the video to reopen.
    @Published private(set) var soundPending = false
    // Invisible Assistant
    private var offered: Segment?
    private var offeredByHand = false
    private var autoSkipped: (segment: Segment, at: Date)?

    static let assistant: AssistantStore = {
        let base = (FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory)
            .appendingPathComponent("Dipash", isDirectory: true)
        return AssistantStore(file: base.appendingPathComponent("assistant.json"))
    }()
    private var habits: AssistantStore? { settings.assistant ? PlayerModel.assistant : nil }

    init(item: PlayerItem, settings: AppSettings) {
        self.item = item
        self.settings = settings
        timing = item.timing
        vlc = VLCController(options: settings.vlcOptions, volume: Int32(100 + settings.boost))
        picture = settings.pictureMode == .custom ? .fit : settings.pictureMode
        bookmarks = settings.bookmarks[item.target.key] ?? []
        dialogue = settings.dialogueFocus
        eqPreset = settings.eqPreset
        bass = settings.bass
        volumeF = Double(100 + settings.boost)
        // Views watch this object only; VLC's changes are passed on.
        bag = vlc.objectWillChange.sink { [weak self] _ in self?.objectWillChange.send() }
    }

    // ---------- Keys ----------

    var step: Int32 { Int32(settings.seekStep) }
    var stepMs: Int64 { Int64(settings.seekStep) * 1000 }
    /// Per film or series (speed, subtitle timing, tracks): the IMDb id.
    private var showKey: String { item.target.title.id }
    /// Per file (bookmarks, one file's subtitle timing): the library key ("tt1:1:2").
    private var fileKey: String { item.target.key }
    /// Shows are learned by name, as on Android.
    private var showName: String { item.target.title.name }
    private var remembers: Bool { !item.target.title.id.hasPrefix("link:") && !item.target.title.id.hasPrefix("file:") }
    var hasCast: Bool { item.target.title.isImdb }
    var heading: String { item.target.title.name }
    var subline: String? { item.target.episodeLine }
    var mode: ControlMode { settings.controlMode }
    var gestureConfig: PlayerGestureConfig {
        PlayerGestureConfig(doubleTap: settings.doubleTapSeek, swipeSeek: settings.swipeSeek, holdBoost: settings.holdBoost,
                            brightnessVolume: settings.brightnessVolume, pinchZoom: settings.pinchZoom, twoFingerTap: settings.twoFingerPause,
                            threeFingerTap: settings.threeFingerSubtitles, swipeDown: settings.swipeDown != .off)
    }
    var isLocked: Bool { locked }
    var immersive: Bool { settings.immersive }
    var statsOverlay: Bool { settings.statsOverlay }
    var viewScale: Double { picture.viewScale(custom: customScale) }

    /// Changes a setting here and in the app's saved settings.
    /// Time left → total length → when it ends; kept for every video.
    func nextTimeLabel() { updateSettings { $0.timeLabel = $0.timeLabel.next } }

    /// The languages the subtitle menu lists straight away.
    var subtitleLanguages: [String] { [settings.subtitleLanguage, settings.preferredAudio, settings.fallbackAudio] }

    func updateSettings(_ change: (inout AppSettings) -> Void) {
        change(&settings)
        if var s = app?.settings { change(&s); app?.settings = s }
        objectWillChange.send()
    }

    // ---------- Start and stop ----------

    func start(app: AppModel, play: PlayCoordinator, close: @escaping () -> Void) {
        guard !started else { return }
        started = true
        self.app = app
        self.play = play
        self.close = close
        if item.securityScoped { scoped = item.url.startAccessingSecurityScopedResource() }
        startingSpeed()
        startingDelay()
        vlc.onTick = { [weak self] in self?.tick() }
        openedAt = Date()
        CrashLog.note("Player: opening \(item.url.host ?? item.url.scheme ?? "a file") at \(item.startMs / 1000) s (\(item.line))")
        // Watch tab hook (media sources worker): VLC can't send the Jellyfin/Emby/Plex token or WebDAV login headers,
        // so for those servers the same login goes in the address handed to VLC (in memory only; item.url stays clean).
        vlc.open(vlcURL, startMs: item.startMs, cachingMs: settings.networkCachingMs, headers: item.headers)
        addStreamSubtitles()
        if !PlayerSpeed.same(speed, 1) { vlc.setRate(Float(speed)) }
        vlc.setSubtitleDelay(ms: subDelayMs)
        UIApplication.shared.isIdleTimerDisabled = true
        scheduleHide()
        let r = PlayerRemote(vlc: vlc, item: item, device: app.connect.identity) { [weak self] in self?.save(); self?.close() }
        remote = r
        app.connect.remoteTarget = r
        startNowPlaying()
        let nc = NotificationCenter.default
        appObservers.append(nc.addObserver(forName: UIApplication.willResignActiveNotification, object: nil, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.restoreBrightness(); self?.save() }
        })
        // Why the app moved to this source, else "Resuming at 12:34" (Android's resume note).
        if let n = item.note ?? PlayingLine.resuming(item.startMs) { flash(n) }
        whoPlan = WhoCardPlan(shown: PlayerModel.whoSeen.recent(whoKey))
        loadTasks.append(Task { [weak self] in await self?.loadNext() })
        loadTasks.append(Task { [weak self] in await self?.loadFacts() })
        CrashLog.note("Player: started (\(item.line))")
    }

    func stop() {
        guard started else { return }
        CrashLog.note("Player: closing")
        started = false
        save()
        if scrobbling { app?.scrobble(key: item.target.key, .stop, positionMs: vlc.timeMs, durationMs: vlc.lengthMs) }
        if let r = remote, app?.connect.remoteTarget === r { app?.connect.remoteTarget = nil }
        for t in loadTasks { t.cancel() }
        // Batch F: the lines read for Find a line stay for the capsule editor's "Find the line" (no new download).
        app?.rememberCues(lines.cues, key: item.target.title.id.isEmpty ? item.target.key : item.target.title.id)
        lines.cancel()
        pictures?.cancel()
        pictures = nil
        for t in [hideTask, noteTask, indicatorTask, unlockTask, ageTask, speedTask, whoTask, switchTask, pillTask, retryTask, checkTask, onlineTask, holdTask] { t?.cancel() }
        pathMonitor?.cancel()
        pathMonitor = nil
        for o in appObservers { NotificationCenter.default.removeObserver(o) }
        appObservers = []
        vlc.stop()
        nowPlaying?.deactivate()
        nowPlaying = nil
        restoreBrightness()
        if scoped { item.url.stopAccessingSecurityScopedResource() }
        UIApplication.shared.isIdleTimerDisabled = false
    }

    func save(finished: Bool = false) {
        lastSave = Date()
        let len = vlc.lengthMs
        guard len > 0 else { return }
        // An add-on's short "not available" clip: its place isn't saved, so the real video's saved place stays.
        if item.watchdog, item.stream != nil, StartWatchdog.isPlaceholder(durationMs: len, expectedMs: item.expectDurationMs) { return }
        app?.record(key: item.target.key, title: item.target.title, episodeLine: item.target.episodeLine,
                    position: finished ? len : vlc.timeMs, duration: len)
    }

    // ---------- The twice-a-second poll ----------

    private func tick() {
        guard !leaving else { return }
        let t = vlc.timeMs
        if startStep != nil {
            // Gone with the first picture, or once time moves for audio with no picture.
            let s = StartStep.now(finding: false, playerOpen: true, opened: vlc.tracksReady,
                                  picture: (t > 0 && vlc.hasPicture) || t > 1500, failed: vlc.failed || problem != nil)
            if s != startStep { startStep = s }
        }
        // Smaller file: the switch got going, or didn't (then back to the file that was playing).
        if let sw = pendingSwitch {
            if vlc.failed || vlc.ended || Date().timeIntervalSince(sw.at) > 20 { switchBack(); return }
            if vlc.playing && vlc.hasPicture && !vlc.buffering && vlc.timeMs > 0 { switchDone() }
        }
        if pauseWhenPlaying && vlc.playing && vlc.timeMs > 0 { pauseWhenPlaying = false; vlc.pause() }
        if vlc.playing != wasPlaying { wasPlaying = vlc.playing; playingChanged() }
        if vlc.tracksReady && !tracksApplied { tracksApplied = true; tracksReady() }
        if vlc.ended && !wasEnded {
            wasEnded = true
            // VLC can report a dropped stream as the end: more than a minute short of the length is a drop.
            if !isLocal, PlayerErrors.endedEarly(positionMs: t, lengthMs: vlc.lengthMs) {
                CrashLog.note("Player: stopped at \(t / 1000) s of \(vlc.lengthMs / 1000) s; treated as a dropped connection")
                wasFailed = true; failed(); return
            }
            ended(); return
        }
        if vlc.failed && !wasFailed { wasFailed = true; failed(); return }
        if let at = reopenedAt, PlayerErrors.recovered(positionMs: t, reopenedAtMs: at, playing: vlc.playing) {
            reopenedAt = nil
            if retries > 0 { retries = 0; flash("Back on") }
        }
        if Date().timeIntervalSince(lastSave) > 5 { save() }
        if vlc.playing {
            watchedMs += 500
            if watchedMs >= WatchTrail.stepMs { watchedMs = 0; trail.sample(t) }
        }
        if !pictureUp && t > 0 && vlc.hasPicture {
            pictureUp = true
            timing.video = Date().timeIntervalSince(openedAt)
            // Colour goes on once there is a picture for VLC's filter to work on.
            if settings.color.active { vlc.setColor(settings.color) }
            refreshAge()
            // From a title's streams: remember how long this add-on took (link + video), for Playback info.
            if let s = item.stream { StartMemory.record(s.addonName, (timing.link ?? 0) + (timing.video ?? 0)) }
            // Subtitle add-ons are asked once the picture is up, so the start never waits for them (Android 1.5 s).
            // iPhone, iPad and Apple TV alike.
            if online == nil, onlineTask == nil {
                onlineTask = Task { [weak self] in
                    try? await Task.sleep(nanoseconds: 1_500_000_000)
                    guard let self, !Task.isCancelled else { return }
                    self.onlineTask = nil
                    if self.online == nil { self.searchOnline(auto: true) }
                }
            }
        }
        if playingLine == nil, pictureUp, vlc.tracksReady { refreshPlayingLine() }
        if item.watchdog, !watchdogDone, item.stream != nil, let app,
           StartWatchdog.shouldSwitch(pictureUp: pictureUp, waited: Date().timeIntervalSince(openedAt), userBusy: !panel.isEmpty || apple != nil || problem != nil, ended: vlc.ended) {
            watchdogDone = true
            leaving = true
            save()
            play?.slowStart(item, app: app)
            return
        }
        // One-tap got the add-on's short "not available" clip instead of the video: try the next source (Android 2.13.2).
        if item.watchdog, !checkedPlaceholder, item.stream != nil, let app, vlc.playing, t > 1000, vlc.lengthMs > 0 {
            checkedPlaceholder = true
            if StartWatchdog.isPlaceholder(durationMs: vlc.lengthMs, expectedMs: item.expectDurationMs) {
                CrashLog.note("Player: \(item.stream?.addonName ?? "the add-on") sent a \(vlc.lengthMs / 1000) s clip; trying the next source")
                watchdogDone = true
                leaving = true
                play?.slowStart(item, app: app, clip: true)
                return
            }
        }
        // The "Keeps stopping to load" prompt: iPhone, iPad and Apple TV alike (a few comparisons per tick, no timer of
        // its own until the prompt shows).
        stallTick()
        if let target = ab.loopTarget(t) { vlc.seek(target) }
        checkCredits(t)
        tickSleep()
        updateCorner(t)
        updateCountdown(t)
        assistantTick(t)
        whoTick(t)
        if statsOverlay || panel.last == .info { stats = statsText() }
        if Date().timeIntervalSince(lastInfo) > 5 { updateNowPlaying() }
    }

    private func playingChanged() {
        let on = vlc.playing
        // Trakt: start when playing, pause when paused (stop is sent when the player closes).
        CrashLog.note(on ? "Player: playing" : "Player: paused")
        if on { scrobbling = true; app?.scrobble(key: item.target.key, .start, positionMs: vlc.timeMs, durationMs: vlc.lengthMs) }
        else if scrobbling { app?.scrobble(key: item.target.key, .pause, positionMs: vlc.timeMs, durationMs: vlc.lengthMs) }
        // The screen stays on only while playing, as on Android.
        UIApplication.shared.isIdleTimerDisabled = on
        if !on { save() }
        updateNowPlaying()
        refreshAge()
        if on { scheduleHide() }
    }

    private func tracksReady() {
        applyTracks()
        markers = PlaybackMarkers(chapters: vlc.chapters, durationMs: vlc.lengthMs)
        // Watch tab hook (media sources worker): intro/recap/credits marked by the user's own Jellyfin, Emby or Plex server.
        Task { [weak self] in
            guard let self, let app = self.app, let m = await app.sources.markers(self.item.target.key) else { return }
            if !m.segments.isEmpty { self.markers.segments = m.segments }
            if self.markers.chapters.isEmpty { self.markers.chapters = m.chapters }
            if let spec = m.thumbnails, self.started {
                let p = TimelinePictures(spec: spec)
                p.onImage = { [weak self] image in
                    guard let self, self.scrubbing else { return }
                    self.previewImage = image
                }
                self.pictures = p
            }
        }
        applySound()
        applyPicture()
        vlc.setSubtitleDelay(ms: subDelayMs)
        updateNowPlaying()
    }

    private func ended() {
        save(finished: true)
        if sleep.choice == .endOfVideo { sleep.set(nil); close(); return }
        if settings.nextCountdown, nextEpisode != nil, !countdownDismissed { startNext() } else { close() }
    }

    /// VLC gave up. A dropped connection is tried again (2–30 s, at once when the network comes back) at the same
    /// second; only a link the server no longer serves goes back to the source; anything else opens the problem panel.
    private func failed() {
        recoverAtMs = vlc.timeMs > 0 ? vlc.timeMs : (recoverAtMs > 0 ? recoverAtMs : item.startMs)
        // A picture was on screen: the file plays here (VLC's clock alone can read the start position).
        if pictureUp { hadPlayed = true }
        reopenedAt = nil
        save()
        if isLocal { handle(.local); return }
        watchNetwork()
        checkTask?.cancel()
        checkTask = Task { [weak self] in
            guard let self else { return }
            let result = await PlayerModel.checkLink(self.item.url, headers: self.item.headers)
            guard !Task.isCancelled, self.started, !self.leaving else { return }
            self.checkTask = nil
            self.handle(result)
        }
    }

    // ---------- Controls ----------

    func toggleControls() {
        withAnimation(.easeOut(duration: 0.2)) { showControls.toggle() }
        scheduleHide()
    }

    func scheduleHide() {
        hideTask?.cancel()
        let wait: UInt64 = settings.immersive ? 2_000_000_000 : 3_500_000_000
        hideTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: wait)
            guard let self, !Task.isCancelled, self.vlc.playing, !self.scrubbing, self.panel.isEmpty else { return }
            withAnimation(.easeOut(duration: 0.3)) { self.showControls = false }
        }
    }

    func togglePlay() {
        headphones.onUserChoice()
        vlc.toggle()
        scheduleHide()
    }

    func seekBy(_ delta: Int64) {
        let to = PlayerMath.seekTarget(vlc.timeMs, delta, vlc.lengthMs)
        vlc.seek(to)
        scheduleHide()
        updateNowPlaying()
    }

    /// A jump that is worth remembering in Time Machine.
    func jump(to ms: Int64) {
        history.record(from: vlc.timeMs, to: ms)
        vlc.seek(ms)
        updateNowPlaying()
    }

    func beginScrub() { previewImage = nil; scrubbing = true; scrubValue = Double(vlc.timeMs); hideTask?.cancel() }
    func endScrub() {
        jump(to: Int64(scrubValue))
        scrubbing = false
        pictures?.cancel()
        previewImage = nil
        scheduleHide()
    }

    func flash(_ text: String) {
        if settings.immersive { return }
        withAnimation { note = text }
        noteTask?.cancel()
        noteTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 1_600_000_000)
            guard let self, !Task.isCancelled else { return }
            withAnimation { self.note = nil }
        }
    }

    /// The big centre note (seek, brightness, volume, speed). `sticky` keeps it until the gesture ends.
    func showIndicator(_ text: String, keepSeek: Bool = false, sticky: Bool = false) {
        if !keepSeek { seekTotal = 0 }
        indicator = text
        indicatorTask?.cancel()
        guard !sticky else { return }
        indicatorTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 800_000_000)
            guard let self, !Task.isCancelled else { return }
            self.indicator = nil
            self.seekTotal = 0
        }
    }

    private func hideIndicatorSoon(_ ns: UInt64 = 600_000_000) {
        indicatorTask?.cancel()
        indicatorTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: ns)
            guard let self, !Task.isCancelled else { return }
            self.indicator = nil
        }
    }

    // ---------- Lock ----------

    func lock() {
        locked = true
        panel = []
        withAnimation { showControls = false }
        flashUnlock()
        refreshAge()
    }

    func unlock() {
        locked = false
        unlockVisible = false
        withAnimation { showControls = true }
        scheduleHide()
    }

    private func flashUnlock() {
        withAnimation { unlockVisible = true }
        unlockTask?.cancel()
        unlockTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 2_500_000_000)
            guard let self, !Task.isCancelled else { return }
            withAnimation { self.unlockVisible = false }
        }
    }

    // ---------- Side panel ----------

    func open(_ page: ToolPage) {
        withAnimation(.easeOut(duration: 0.18)) {
            showControls = false
            panel = [page]
        }
        hideTask?.cancel()
        prepare(page)
        refreshAge()
    }

    func push(_ page: ToolPage) { panel.append(page); prepare(page) }
    func back() { if panel.count > 1 { panel.removeLast() } else { closePanel() } }
    func closePanel() {
        withAnimation(.easeOut(duration: 0.15)) { panel = [] }
        syncByEar.clear()
        refreshAge()
    }

    private func prepare(_ page: ToolPage) {
        switch page {
        case .tools: refreshLighter()
        case .smaller: refreshLighter(); switchProblem = nil
        case .people: loadCast()
        case .person(let id): loadPerson(id)
        case .info: stats = statsText()
        case .findLine, .askMovie: lines.prepare()
        // Asked when the panel opens first, if not yet asked after the start.
        case .subtitles, .onlineSubtitles: if online == nil && onlineTask == nil { searchOnline() }
        default: break
        }
    }

    // ---------- Gestures ----------

    func gestureTap() {
        if locked { flashUnlock(); return }
        if !panel.isEmpty { closePanel(); return }
        toggleControls()
    }

    func gestureDoubleTap(forward: Bool) {
        guard !locked else { return }
        let delta = forward ? stepMs : -stepMs
        // Repeated double-taps add up while the label is still showing.
        seekTotal = (indicator != nil && seekTotal != 0 && (seekTotal > 0) == forward) ? seekTotal + delta : delta
        let from = vlc.timeMs
        vlc.seek(PlayerMath.seekTarget(from, delta, vlc.lengthMs))
        showIndicator(PlayerMath.seekLabel(seekTotal), keepSeek: true)
        if abs(seekTotal) >= 15_000 && abs(seekTotal) - abs(delta) < 15_000 { history.record(from: from - seekTotal + delta, to: from + delta) }
        updateNowPlaying()
    }

    func gestureBrightness(_ delta: Double) {
        #if os(iOS)
        if originalBrightness == nil { originalBrightness = UIScreen.main.brightness }
        let b = min(1, max(0.01, Double(UIScreen.main.brightness) + delta))
        UIScreen.main.brightness = CGFloat(b)
        showIndicator("Brightness \(Int((b * 100).rounded()))%", sticky: true)
        #endif
    }

    func gestureVolume(_ delta: Double) {
        volumeF = min(200, max(0, volumeF + delta * 200))
        vlc.setVolume(Int32(volumeF.rounded()))
        let v = Int(volumeF.rounded())
        showIndicator(v == 0 ? "Muted" : "Volume \(v)%", sticky: true)
    }

    func gestureEnd() { hideIndicatorSoon() }

    func gestureSeekDrag(_ dxFraction: Double) {
        let d = vlc.lengthMs
        if dragStart < 0 { dragStart = vlc.timeMs }
        dragOffset = SwipeSeek.offset(dxFraction, durationMs: d)
        let target = SwipeSeek.target(dragStart, dragOffset, durationMs: d)
        let chapter = markers.chapters.last(where: { $0.startMs <= target && !$0.title.isEmpty })?.title
        var text = SwipeSeek.label(target - dragStart) + "   " + PlayerMath.clock(target) + (d > 0 ? " / " + PlayerMath.clock(d) : "")
        if let chapter { text += "\n" + chapter }
        showIndicator(text, sticky: true)
    }

    func gestureSeekCommit(_ commit: Bool) {
        if commit, dragStart >= 0, dragOffset != 0 { jump(to: SwipeSeek.target(dragStart, dragOffset, durationMs: vlc.lengthMs)) }
        dragStart = -1
        dragOffset = 0
        hideIndicatorSoon()
    }

    func gestureHold(_ start: Bool) {
        if start, vlc.playing {
            boostFrom = speed
            vlc.setRate(Float(PlayerSpeed.boost))
            showIndicator("\(PlayerSpeed.label(PlayerSpeed.boost))  ››", sticky: true)
        } else if !start, let from = boostFrom {
            vlc.setRate(Float(from))
            boostFrom = nil
            hideIndicatorSoon(100_000_000)
        }
    }

    func gesturePinch(scale: Double, panX: Double, panY: Double) {
        if picture != .custom {
            customScale = picture == .zoom ? PictureMode.zoomScale : 1
            pan = .zero
            picture = .custom
            applyPicture()
        }
        customScale = min(PictureMode.maxScale, max(1, customScale * scale))
        let s = customScale
        pan = CGSize(width: PictureMode.clampPan(Double(pan.width) + panX, size: Double(viewSize.width), scale: s),
                     height: PictureMode.clampPan(Double(pan.height) + panY, size: Double(viewSize.height), scale: s))
        showIndicator("Zoom \(Int((s * 100).rounded()))%")
    }

    func gesturePinchEnd() {
        // Pinched back to the normal size: that's just Fit.
        if picture == .custom && customScale < 1.03 { setPicture(.fit, announce: false) }
    }

    func gestureTwoFingerTap() {
        headphones.onUserChoice()
        if vlc.playing { vlc.pause(); showIndicator("Paused") } else { vlc.resume(); showIndicator("Playing") }
    }

    func gestureThreeFingerTap() {
        let subs = vlc.subtitleTracks.filter { $0.id >= 0 }
        if subs.isEmpty { showIndicator("No subtitles in this video"); return }
        if vlc.currentSubtitle >= 0 {
            pickSubtitle(-1)
            showIndicator("Subtitles off")
        } else {
            let id = Languages.pick(subs.map { (id: $0.id, name: $0.name) }, wanted: [settings.subtitleLanguage, settings.preferredAudio]) ?? subs[0].id
            pickSubtitle(id)
            showIndicator("Subtitles on")
        }
    }

    func gestureSwipeDown() {
        switch settings.swipeDown {
        case .off: break
        case .hide: if !panel.isEmpty { closePanel() } else { withAnimation { showControls = false } }
        case .close: save(); close()
        }
    }

    private func restoreBrightness() {
        #if os(iOS)
        if let b = originalBrightness { UIScreen.main.brightness = b; originalBrightness = nil }
        #endif
    }

    // ---------- Colour and subtitle look ----------

    /// Tools → Colour: applied live and kept for every video.
    func setColor(_ c: ColorAdjust) {
        vlc.setColor(c)
        updateSettings { $0.color = c }
    }

    /// Subtitle size changes at once; VLC 4 takes colour, background, edge, font and position only when a player
    /// opens, so those are saved and `applyLook()` reopens this video at the same moment.
    func setSubSize(_ size: SubSize) {
        vlc.setSubtitleScale(size.liveScale)
        updateSettings { $0.subSize = size }
    }

    @Published private(set) var lookPending = false

    func setLook(_ change: (inout AppSettings) -> Void) {
        updateSettings(change)
        lookPending = true
    }

    /// Reopens the same link at the same moment with the new subtitle look (about a second's pause).
    func applyLook() {
        guard let play, !leaving else { return }
        leaving = true
        lookPending = false
        save()
        play.reopen(item, atMs: vlc.timeMs, note: "Subtitle look applied")
    }

    // ---------- Speed ----------

    private func startingSpeed() {
        if settings.rememberSpeed, remembers, let s = settings.showSpeed[showKey] { speed = PlayerSpeed.clamp(s); return }
        if let s = habits?.learnedSpeed() {
            speed = s
            flash("Speed \(PlayerSpeed.label(s)) · Invisible Assistant")
        }
    }

    func setSpeed(_ value: Double) {
        speed = PlayerSpeed.clamp(value)
        boostFrom = nil
        vlc.setRate(Float(speed))
        if settings.rememberSpeed, remembers { let k = showKey, s = speed; updateSettings { $0.showSpeed[k] = s } }
        speedTask?.cancel()
        speedTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 2_000_000_000)
            guard let self, !Task.isCancelled else { return }
            self.habits?.recordSpeed(title: self.showName, speed: self.speed)
        }
        updateNowPlaying()
    }

    /// Long press on Speed: 1× and your own speeds in turn.
    func cycleSpeed() {
        let mine = settings.speedPresets
        if mine.isEmpty { showIndicator("Save speeds on the Speed page first"); return }
        setSpeed(SpeedPresets.next(mine, current: speed))
        showIndicator("Speed \(PlayerSpeed.label(speed))")
    }

    func saveSpeedPreset() { if let l = SpeedPresets.add(settings.speedPresets, speed) { updateSettings { $0.speedPresets = l } } }
    func removeSpeedPreset() { let l = SpeedPresets.remove(settings.speedPresets, speed); updateSettings { $0.speedPresets = l } }

    // ---------- Picture ----------

    func setPicture(_ m: PictureMode, announce: Bool = true) {
        picture = m
        if m != .custom { customScale = 1; pan = .zero }
        applyPicture()
        if announce { showIndicator(m.label) }
        if m != .custom { updateSettings { $0.pictureMode = m } }
    }

    func cyclePicture() { setPicture(picture.next) }

    private func applyPicture() {
        guard viewSize.width > 0 else { return }
        vlc.applyPicture(picture, screen: viewSize)
    }

    // ---------- Sound ----------

    private func applySound() { vlc.setEqualizer(EqCurve.vlcGains(preset: eqPreset, bass: bass, dialogue: dialogue)) }

    func setDialogue(_ on: Bool) { dialogue = on; applySound(); flash(on ? "Dialogue Focus on" : "Dialogue Focus off") }
    func setEq(_ p: EqPreset) { eqPreset = p; applySound(); updateSettings { $0.eqPreset = p } }
    func setBass(_ b: Int) { bass = min(100, max(0, b)); applySound(); let v = bass; updateSettings { $0.bass = v } }
    func setBoost(_ b: Int) {
        updateSettings { $0.boost = b }
        volumeF = Double(100 + b)
        vlc.setVolume(Int32(100 + b))
    }
    func changeAudioDelay(_ step: Int?) {
        audioDelayMs = step.map { SubtitleDelay.add(audioDelayMs, $0) } ?? 0
        vlc.setAudioDelay(ms: audioDelayMs)
    }

    // ---------- Subtitle timing ----------

    private func startingDelay() {
        if let f = settings.subDelayFile[fileKey] { subDelayMs = f; delayForFile = true }
        else { subDelayMs = settings.subDelayShow[showKey] ?? 0 }
    }

    func changeDelay(_ step: Int?) {
        subDelayMs = step.map { SubtitleDelay.add(subDelayMs, $0) } ?? 0
        vlc.setSubtitleDelay(ms: subDelayMs)
        saveDelay()
    }

    func setDelayScope(file: Bool) { delayForFile = file; saveDelay() }

    private func saveDelay() {
        let ms = subDelayMs, fk = fileKey, sk = showKey, forFile = delayForFile
        updateSettings { s in
            if forFile { s.subDelayFile[fk] = ms } else { s.subDelayFile[fk] = nil; s.subDelayShow[sk] = ms == 0 ? nil : ms }
        }
    }

    func syncSpeech() { syncByEar.speech(vlc.timeMs); finishSyncByEar() }
    func syncSubtitle() { syncByEar.subtitle(vlc.timeMs); finishSyncByEar() }

    /// Once both taps are in: move the subtitles by the difference, for this video, and say so.
    private func finishSyncByEar() {
        guard syncByEar.bothTapped else { return }
        let fix = syncByEar.correctionMs()
        syncByEar.clear()
        guard let fix else { flash("Those taps were over 30 s apart · try one line again"); return }
        delayForFile = true
        changeDelay(Int(fix))
        flash(fix == 0 ? "Already in sync" : String(format: "Subtitles moved %+.1f s · kept for this video", Double(fix) / 1000))
    }

    // ---------- Tracks ----------

    /// The remembered language for this film or series, else what the assistant learned, else the preferred audio,
    /// else the dubbed fallback. Subtitles come on by themselves only when asked for in Settings, or when remembered.
    private func applyTracks() {
        let audio = vlc.audioTracks.filter { $0.id >= 0 }.map { (id: $0.id, name: $0.name) }
        var wanted = [settings.preferredAudio, settings.fallbackAudio]
        let remembered = settings.rememberTracks ? settings.showAudio[showKey] : nil
        var learned: String?
        if let r = remembered { wanted.insert(r, at: 0) }
        else if let l = habits?.learnedAudio(), l != settings.preferredAudio { learned = l; wanted.insert(l, at: 0) }
        if audio.count > 1, let id = Languages.pick(audio, wanted: wanted), id != vlc.currentAudio {
            vlc.setAudio(id)
            if let n = audio.first(where: { $0.id == id })?.name {
                let lang = Languages.of(n)
                let label = lang.map(Languages.name) ?? n
                flash(lang != nil && lang == learned ? "Audio: \(label) · Invisible Assistant" : "Audio: \(label)")
            }
        }
        CrashLog.note("Player: choosing audio and subtitle tracks")
        let subs = vlc.subtitleTracks.filter { $0.id >= 0 }.map { (id: $0.id, name: $0.name) }
        let rememberedSub = settings.rememberTracks ? settings.showSubtitle[showKey] : nil
        if rememberedSub == "off" {
            vlc.setSubtitle(-1)
        } else if let code = rememberedSub ?? (settings.subtitlesAuto ? settings.subtitleLanguage : nil), let id = Languages.pick(subs, wanted: [code]) {
            vlc.setSubtitle(id)
        }
    }

    func pickAudio(_ id: Int32) {
        vlc.setAudio(id)
        guard let name = vlc.audioTracks.first(where: { $0.id == id })?.name, let code = Languages.of(name) else { return }
        habits?.recordAudio(title: showName, language: code)
        guard settings.rememberTracks, remembers else { return }
        let k = showKey
        updateSettings { $0.showAudio[k] = code }
    }

    func pickSubtitle(_ id: Int32) {
        // The track the added file became: the one on screen when another is first picked.
        if linesOnScreen, addedTrack == nil, vlc.currentSubtitle >= 0 { addedTrack = vlc.currentSubtitle }
        linesOnScreen = id >= 0 && id == addedTrack
        vlc.setSubtitle(id)
        guard settings.rememberTracks, remembers else { return }
        let k = showKey
        if id < 0 { updateSettings { $0.showSubtitle[k] = "off" }; return }
        if let name = vlc.subtitleTracks.first(where: { $0.id == id })?.name, let code = Languages.of(name) {
            updateSettings { $0.showSubtitle[k] = code }
        }
    }

    func addSubtitle(_ file: URL, note: String = "Subtitles added") {
        CrashLog.note("Player: adding subtitles \(file.lastPathComponent)")
        addedSubtitles.append(file)
        vlc.addSubtitle(file)
        vlc.setSubtitleDelay(ms: subDelayMs)
        lines.use(file)
        // The added file is the one on screen (VLC switches to it), so Repeat last line can use its lines.
        linesOnScreen = true
        addedTrack = nil
        flash(note)
    }

    /// Find a line / Ask the Movie: "Get subtitles to search" (searching only; nothing goes on screen).
    func fetchLinesToSearch() { if let app { lines.fetch(app: app, item: item) } }

    // ---------- Corner pill, next episode, credits ----------

    private func updateCorner(_ t: Int64) {
        let c = (countdown == nil && !scrubbing) ? CornerLogic.at(markers, positionMs: t, durationMs: vlc.lengthMs, hasNext: nextEpisode != nil) : nil
        if c != corner { withAnimation(.easeOut(duration: 0.2)) { corner = c } }
    }

    private func updateCountdown(_ t: Int64) {
        let sleepBlocks = sleep.choice == .endOfVideo || sleep.choice == .atCredits
        let ok = nextEpisode != nil && NextCountdown.eligible(markers: markers, positionMs: t, durationMs: vlc.lengthMs, playing: vlc.playing,
                                                              on: settings.nextCountdown, dismissed: countdownDismissed, sleepBlocks: sleepBlocks)
        guard ok else { if countdown != nil { countdown = nil; countdownEnds = nil }; return }
        let ends = countdownEnds ?? Date().addingTimeInterval(Double(NextCountdown.seconds))
        countdownEnds = ends
        let left = Int(ceil(ends.timeIntervalSinceNow))
        if left <= 0 { startNext(); return }
        if countdown != left { countdown = left }
    }

    /// "Stay": no countdown for the rest of this episode.
    func stay() { countdownDismissed = true; countdown = nil; countdownEnds = nil }

    func skip(_ seg: Segment) {
        jump(to: seg.endMs)
        flash(seg.kind.skipLabel.replacingOccurrences(of: "Skip", with: "Skipped"))
        if seg.kind == .intro || seg.kind == .recap {
            offeredByHand = true
            habits?.recordSkip(show: showName, kind: seg.kind.rawValue)
        }
    }

    private func loadNext() async {
        guard let ep = item.target.episode, item.target.title.isImdb else { return }
        guard let d = try? await Cinemeta.details(.series, item.target.title.id) else { return }
        let eps = d.episodes.filter { $0.season > 0 }
        if let i = eps.firstIndex(where: { $0.season == ep.season && $0.number == ep.number }), i + 1 < eps.count {
            nextEpisode = eps[i + 1]
        }
    }

    func startNext() {
        guard !leaving, let e = nextEpisode, let app else { return }
        leaving = true
        countdown = nil
        countdownEnds = nil
        save()
        play?.playNext(PlayTarget(title: item.target.title, episode: e), app: app)
    }

    /// The age rating (films and series) and, for films, the after-credits scenes. Needs the user's TMDB key.
    private func loadFacts() async {
        guard item.target.title.isImdb, let app, app.tmdbConnected else { return }
        guard let f = try? await app.tmdb.playerFacts(imdb: item.target.title.id, type: item.target.title.type) else { return }
        if item.target.title.type == .movie { creditScenes = f.scenes }
        ageRating = f.rating
        refreshAge()
    }

    private func checkCredits(_ t: Int64) {
        guard let cs = creditScenes, !creditsShown, CreditsCue.due(positionMs: t, durationMs: vlc.lengthMs, chapters: markers.chapters) else { return }
        creditsShown = true
        let line = cs.line.prefix(1).lowercased() + cs.line.dropFirst()
        withAnimation { creditsPill = "★  Stay · \(line)" }
        Task { [weak self] in
            try? await Task.sleep(nanoseconds: 10_000_000_000)
            withAnimation { self?.creditsPill = nil }
        }
    }

    func dismissCreditsPill() { withAnimation { creditsPill = nil } }

    // ---------- Age rating plate ----------

    private var nowMs: Int64 { Int64(ProcessInfo.processInfo.systemUptime * 1000) }

    /// Shows, keeps or hides the rating in the top-left corner (see AgeSchedule).
    private func refreshAge() {
        guard ageRating != nil else { return }
        let can = pictureUp && vlc.playing && !showControls && !locked && panel.isEmpty && apple == nil
        let was = age.visible
        let ms = age.update(now: nowMs, canShow: can)
        ageTask?.cancel()
        if ms > 0 {
            if !was { withAnimation(.easeIn(duration: 0.4)) { ageVisible = true } }
            ageTask = Task { [weak self] in
                try? await Task.sleep(nanoseconds: UInt64(ms) * 1_000_000)
                guard let self, !Task.isCancelled else { return }
                self.refreshAge()
            }
        } else if ageVisible {
            // Covered by the controls: away at once, back later.
            if can { withAnimation(.easeOut(duration: 0.5)) { ageVisible = false } } else { ageVisible = false }
        }
    }

    // ---------- Invisible Assistant: intros and recaps ----------

    private func assistantTick(_ t: Int64) {
        let seg = markers.segmentAt(t).flatMap { ($0.kind == .intro || $0.kind == .recap) ? $0 : nil }
        // Went back into one it just skipped: stop skipping it.
        if let a = autoSkipped, Date().timeIntervalSince(a.at) > 3, Date().timeIntervalSince(a.at) < 60, let s = seg, s == a.segment {
            habits?.resetSkip(show: showName, kind: s.kind.rawValue)
            autoSkipped = nil
            flash("\(s.kind == .intro ? "Intros" : "Recaps") will play again")
            return
        }
        if let s = seg, s != offered {
            offered = s
            offeredByHand = false
            if habits?.autoSkip(show: showName, kind: s.kind.rawValue) == true, autoSkipped?.segment != s {
                autoSkipped = (s, Date())
                vlc.seek(s.endMs)
                flash("\(s.kind == .intro ? "Intro" : "Recap") skipped · Invisible Assistant")
            }
            return
        }
        // Watched one through instead of skipping it: start counting again.
        if seg == nil, let o = offered, t >= o.endMs - 1_500 {
            if !offeredByHand && autoSkipped?.segment != o { habits?.resetSkip(show: showName, kind: o.kind.rawValue) }
            offered = nil
        }
    }

    // ---------- Sleep timer ----------

    var creditsStart: Int64? {
        markers.segments.first(where: { $0.kind == .credits })?.startMs ?? CreditsCue.start(durationMs: vlc.lengthMs, chapters: markers.chapters)
    }

    var sleepRemaining: Int64? {
        sleep.remaining(videoLeftMs: vlc.lengthMs > 0 ? vlc.lengthMs - vlc.timeMs : -1, speed: Double(vlc.rate),
                        creditsLeftMs: creditsStart.map { $0 - vlc.timeMs })
    }

    func setSleep(_ c: SleepTimer.Choice?) {
        sleep.set(c)
        vlc.setFade(1)
        flash(c.map { "Sleep timer · \($0.label)" } ?? "Sleep timer off")
    }

    private func tickSleep() {
        guard sleep.choice != nil else { return }
        let left = sleepRemaining
        vlc.setFade(sleep.volume(left))
        if sleep.due(left) {
            sleep.set(nil)
            vlc.pause()
            vlc.setFade(1)
            save()
            withAnimation { showControls = true }
            flash("Sleep timer: paused. Your place is saved.")
        }
    }

    // ---------- A-B repeat ----------

    func pressAb() { let r = ab.press(vlc.timeMs); flash(r) }
    func setA() { ab.setA(vlc.timeMs) }
    func setB() {
        if ab.setB(vlc.timeMs) { closePanel(); flash("Repeating A-B") }
        else { flash(ab.a == nil ? "Set A first" : "B must be at least 1 s after A") }
    }
    func clearAb() { ab.clear() }

    // ---------- Frame Explorer ----------

    func stepFrames(_ n: Int) {
        if n == 1 { vlc.nextFrame(); return }
        vlc.pause()
        vlc.seek(FrameStep.target(vlc.timeMs, frames: n, fps: vlc.streamFacts.fps, durationMs: vlc.lengthMs))
    }

    /// Writes the frame on screen at full size, then offers it to share (or save, where the app may).
    func captureFrame() {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("frames", isDirectory: true)
        try? FileManager.default.removeItem(at: dir)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let safe = String(heading.map { $0.isLetter || $0.isNumber || $0 == " " ? $0 : " " }).trimmingCharacters(in: .whitespaces)
        let file = dir.appendingPathComponent("\(safe.isEmpty ? "Frame" : String(safe.prefix(60))) \(PlayerMath.clock(vlc.timeMs).replacingOccurrences(of: ":", with: ".")).jpg")
        vlc.snapshot(to: file, width: 0)
        Task { [weak self] in
            // VLC writes the picture shortly after.
            for _ in 0..<20 {
                try? await Task.sleep(nanoseconds: 150_000_000)
                if FileManager.default.fileExists(atPath: file.path) { self?.shareFrame = file; return }
            }
            self?.flash("Couldn't capture this frame")
        }
    }

    // ---------- Time Machine and moments ----------

    /// Saves this place as a moment (Library → Moments) with a small picture, and as a Time Machine bookmark.
    /// One tap on Moment under the timeline (or Time Machine → Save this moment): playback carries on, no panel opens.
    func saveMoment() {
        let pos = vlc.timeMs
        guard let app else { return }
        guard pos > 0 else { flash("Start the video to save a moment"); return }
        bookmarks = Bookmarks.add(bookmarks, pos)
        let k = fileKey, list = bookmarks
        updateSettings { $0.bookmarks[k] = list }
        let title = heading + (subline.map { " · \($0)" } ?? "")
        var fresh = Moment(key: item.target.key, title: title, uri: item.stream == nil ? item.url.absoluteString : "",
                         origin: item.stream?.addonName ?? (item.securityScoped ? "File" : "Link"), positionMs: pos, durationMs: vlc.lengthMs)
        // Batch G: the line on screen and the lines around it, from the subtitle file already read (no download).
        // The words are a bonus: without subtitle lines the moment is still saved, without them (SceneText.momentWords).
        let words = SceneText.momentWords(lines.cues, positionMs: pos, shiftMs: Int64(subDelayMs))
        fresh.line = words.line
        fresh.scene = words.scene
        // The file it was saved in and the title's year, so playing it again aims for the same file (as Android).
        fresh.release = item.stream.flatMap(MomentFile.release) ?? ""
        fresh.year = item.target.title.year ?? ""
        let m = app.addMoment(fresh)
        vlc.snapshot(to: app.moments.picture(m.id))
        app.momentPictureTaken(m.id)
        flash(Moment.savedNote(pos))
    }

    func clearBookmarks() {
        bookmarks = []
        let k = fileKey
        updateSettings { $0.bookmarks[k] = nil }
    }

    var lastSessionMs: Int64? { item.startMs > 0 ? item.startMs : nil }

    func chapterTitle(at ms: Int64) -> String? {
        markers.chapters.last(where: { $0.startMs <= ms && !$0.title.isEmpty })?.title
    }

    // ---------- Who's in this ----------

    private var episodeNumbers: (season: Int, number: Int)? { item.target.episode.map { ($0.season, $0.number) } }

    private func loadCast() {
        guard cast == nil, !castLoading, item.target.title.isImdb, let app else { return }
        castLoading = true
        let type: TitleType = item.target.episode != nil ? .series : item.target.title.type
        let id = item.target.title.id
        let ep = episodeNumbers
        Task { [weak self] in
            var found: [Person] = []
            if app.tmdbConnected { found = (try? await app.tmdb.castFor(imdb: id, type: type, episode: ep)) ?? [] }
            else if let d = try? await Cinemeta.details(type, id) { found = d.cast.map { Person(id: 0, name: $0, role: nil, photo: nil) } }
            self?.cast = found
            self?.castLoading = false
        }
    }

    private func loadPerson(_ id: Int) {
        guard people[id] == nil, id > 0, let app else { return }
        Task { [weak self] in
            if let d = try? await app.tmdb.person(id) { self?.people[id] = d }
        }
    }

    func person(_ id: Int) -> Person? { cast?.first { $0.id == id } }

    // ---------- Who's who cards (Batch G) ----------

    /// Shown people are remembered per title (a series by its show) for 24 hours.
    private var whoKey: String { item.target.title.id.isEmpty ? item.target.key : item.target.title.id }

    /// On the tick: a line that just came on screen naming one of the first 15 billed characters may bring a card.
    /// Nothing runs while the setting is off, without subtitle lines, or without TMDB character names.
    private func whoTick(_ t: Int64) {
        guard settings.whoCards != .off, hasCast else { return }
        let cues = lines.cues
        guard !cues.isEmpty else { return }
        guard let cast = self.cast else {
            // The same cast Who's in this loads, fetched once here only with a TMDB key (character names).
            if app?.tmdbConnected == true { loadCast() }
            return
        }
        if whoMatcher == nil { whoMatcher = CharacterMatcher(cast: cast) }
        guard let matcher = whoMatcher, !matcher.isEmpty else { return }
        var text: String?
        if let i = CharacterCues.cueIndex(cues, at: t - Int64(subDelayMs)), i != whoLastCue {
            whoLastCue = i
            // Subtitles turned off: the lines aren't on screen, so nothing is named.
            if vlc.currentSubtitle >= 0 { text = cues[i].text }
        }
        let blocked = showControls || !panel.isEmpty || vlc.pipActive || locked || apple != nil || whoCard != nil
        guard let p = whoPlan.tick(nowMs: t, durationMs: vlc.lengthMs, cueText: text, matcher: matcher, blocked: blocked) else { return }
        PlayerModel.whoSeen.record(whoKey, id: p.id)
        showWho(WhoCardShow(person: p, ring: settings.whoCards == .ring))
    }

    private func showWho(_ card: WhoCardShow) {
        withAnimation(.easeOut(duration: 0.35)) { whoCard = card }
        whoTask?.cancel()
        let ns: UInt64 = card.ring ? 6_000_000_000 : 4_000_000_000
        whoTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: ns)
            guard let self, !Task.isCancelled else { return }
            withAnimation(.easeIn(duration: 0.35)) { self.whoCard = nil }
        }
    }

    /// The ring was tapped: the card for the same person (iPhone and iPad).
    func expandWho() {
        guard let c = whoCard, c.ring else { return }
        showWho(WhoCardShow(person: c.person, ring: false))
    }

    /// The card was tapped: Who's in this, at that person when there is a page for them.
    func openWho() {
        guard let c = whoCard else { return }
        whoTask?.cancel()
        whoCard = nil
        open(.people)
        if c.person.id > 0 && tmdbConnected { push(.person(c.person.id)) }
    }

    func setWhoCards(_ w: WhoCards) {
        updateSettings { $0.whoCards = w }
        if w == .off { whoTask?.cancel(); whoCard = nil }
    }
    var tmdbConnected: Bool { app?.tmdbConnected ?? false }
    var castIsEpisode: Bool { item.target.episode != nil }

    // ---------- Playback info ----------

    func infoRows() -> [(section: String, rows: [(String, String)])] {
        let f = vlc.streamFacts
        let drop = vlc.droppedFrames
        let size = f.width > 0 ? "\(f.width)×\(f.height)" : "—"
        let audio = [f.audioCodec, PlayerDiagnostics.channels(f.channels), f.sampleRate > 0 ? String(format: "%g kHz", Double(f.sampleRate) / 1000) : nil]
            .compactMap { $0 }.filter { $0 != "—" }.joined(separator: " · ")
        var stream: [(String, String)] = [("Chosen", item.why ?? ""), ("From", [item.stream?.addonName ?? (item.securityScoped ? "File" : "Link"), PlayerDiagnostics.host(item.url)].joined(separator: " · ")),
                                          ("Network", PlayerDiagnostics.bitrate(vlc.inputBitsPerSecond))]
        stream.removeAll { $0.0 == "Chosen" && $0.1.isEmpty }
        if !item.line.isEmpty { stream.insert(("Source", item.line), at: 0) }
        let unsent = PlayerHeaders.unsupported(item.headers)
        if !unsent.isEmpty { stream.append(("Not sent", unsent.joined(separator: ", ") + " (the player can't send these)")) }
        var start: [(String, String)] = [("Time to start", timing.line)]
        if let w = timing.slowest { start.append(("Why", w)) }
        if let a = timing.addonLine { start.append(("Add-ons", a)) }
        if let u = StartMemory.line(StartMemory.load(), current: item.stream?.addonName) { start.append(("Usually starts", u)) }
        return [
            (section: "Start", rows: start),
            (section: "Video", rows: [("Picture", "\(size) · \(f.videoCodec)"), ("Frame rate", PlayerDiagnostics.fps(f.fps)),
                       ("Dropped frames", PlayerDiagnostics.dropped(drop.lost, drop.shown)), ("Picture mode", picture.label)]),
            (section: "Audio", rows: [("Format", audio.isEmpty ? "—" : audio), ("Speed", PlayerSpeed.label(speed))]),
            (section: "Stream", rows: stream),
        ]
    }

    private func statsText() -> String {
        let f = vlc.streamFacts
        let drop = vlc.droppedFrames
        return [
            "\(f.width > 0 ? "\(f.width)×\(f.height)" : "—") \(f.videoCodec) \(PlayerDiagnostics.fps(f.fps))",
            "net \(PlayerDiagnostics.bitrate(vlc.inputBitsPerSecond))",
            "dropped \(drop.lost) / \(drop.shown)",
            "\(f.audioCodec) \(PlayerDiagnostics.channels(f.channels))",
        ].joined(separator: "\n")
    }

    func setStatsOverlay(_ on: Bool) { updateSettings { $0.statsOverlay = on }; stats = statsText() }

    // ---------- Picture in picture (VLCKit 4) ----------

    /// Moves the video into VLC's picture-in-picture window, or back. The controls hide so the screen is clear on return.
    func togglePiP() {
        if vlc.pipActive { vlc.stopPiP(); return }
        save()
        vlc.startPiP()
        showControls = false
    }

    var appleCanPlay: Bool { ApplePlayback.canPlay(url: item.url, filename: item.stream?.filename) }

    // ---------- Apple player hand-off ----------

    func openApple() {
        save()
        vlc.pause()
        apple = max(1, vlc.timeMs)
        refreshAge()
    }

    func appleClosed(_ ms: Int64) {
        if ms > 0 { vlc.seek(ms) }
        vlc.resume()
    }

    // ---------- Lock screen, Control Centre, headphones ----------

    private func startNowPlaying() {
        let bridge = NowPlayingBridge(actions: .init(
            play: { [weak self] in self?.headphones.onUserChoice(); self?.vlc.resume() },
            pause: { [weak self] in self?.headphones.onUserChoice(); self?.vlc.pause() },
            toggle: { [weak self] in self?.togglePlay() },
            skip: { [weak self] forward in guard let self else { return }; self.seekBy(forward ? self.stepMs : -self.stepMs) },
            seekTo: { [weak self] ms in self?.jump(to: ms) },
            routeLost: { [weak self] in
                guard let self, self.vlc.playing else { return }
                self.vlc.pause()
                self.headphones.onUnplugPause(self.nowMs)
                self.flash("Paused: headphones disconnected")
            },
            headphonesBack: { [weak self] in
                guard let self, self.settings.resumeOnHeadphones else { return }
                if self.headphones.shouldResume(now: self.nowMs, headphoneConnected: true, stillPaused: !self.vlc.playing) {
                    self.vlc.resume()
                    self.flash("Headphones back: playing")
                }
            },
            interrupted: { [weak self] began, resume in
                guard let self else { return }
                if began { if self.vlc.playing { self.pausedByInterruption = true; self.vlc.pause() } }
                else if self.pausedByInterruption { self.pausedByInterruption = false; if resume { self.vlc.resume() } }
            }
        ))
        bridge.activate(seekStep: settings.seekStep)
        bridge.loadArtwork(item.target.title.poster.flatMap { URL(string: $0) })
        nowPlaying = bridge
        updateNowPlaying()
    }

    private func updateNowPlaying() {
        lastInfo = Date()
        nowPlaying?.update(title: heading, subtitle: subline, durationMs: vlc.lengthMs, positionMs: vlc.timeMs,
                           rate: Double(vlc.rate), playing: vlc.playing)
    }

    // ---------- Handoff ----------

    func handOff(to id: String) async -> String? {
        guard let s = remote?.status(), let app else { return "Nothing to send yet" }
        do {
            save()
            try await app.connect.handoff(id, s)
            vlc.pause()
            moveTo = false
            close()
            return nil
        } catch { return error.localizedDescription }
    }
}

/// Timeline pictures the user's own server made (Jellyfin trickplay sheets, a Plex BIF file), for the card above the
/// timeline while it's dragged. Nothing is generated on the device and nothing is fetched until the timeline is
/// dragged. Only the newest moment asked for is fetched: moments asked for while one is loading are skipped, not
/// queued. Up to four sheets are kept, and only while the player is open.
@MainActor
final class TimelinePictures {
    private let spec: ThumbnailSpec
    private var sheets: [Int: CGImage] = [:]
    private var sheetOrder: [Int] = []
    private var bif: (data: Data, index: [(ms: Int64, offset: Int)])?
    private var bifFailed = false
    private var wanted: Int64?
    private var running = false
    var onImage: (UIImage?) -> Void = { _ in }

    init(spec: ThumbnailSpec) { self.spec = spec }

    func request(_ positionMs: Int64) {
        wanted = positionMs
        guard !running else { return }
        running = true
        Task { [weak self] in
            while let self, let ms = self.wanted, !Task.isCancelled {
                self.wanted = nil
                if let image = await self.picture(ms), !Task.isCancelled { self.onImage(image) }
            }
            self?.running = false
        }
    }

    /// Stops after the picture loading now (if any); the loop holds the loader only weakly between pictures.
    func cancel() {
        wanted = nil
    }

    private func picture(_ ms: Int64) async -> UIImage? {
        switch spec {
        case .trickplay(let t, let template, let headers):
            guard let loc = t.locate(ms) else { return nil }
            var sheet = sheets[loc.sheet]
            if sheet == nil {
                guard let url = URL(string: template.replacingOccurrences(of: "{sheet}", with: "\(loc.sheet)")),
                      let r = try? await HTTP.send(url, headers: headers, timeout: 10, noCache: true), (200...299).contains(r.code) else { return nil }
                let data = r.data
                guard let cg = await Task.detached(priority: .userInitiated, operation: { TimelinePictures.decodeSheet(data) }).value else { return nil }
                keep(loc.sheet, cg)
                sheet = cg
            }
            guard let cg = sheet,
                  let rc = t.tileRect(col: loc.col, row: loc.row, sheetWidth: cg.width, sheetHeight: cg.height),
                  let tile = cg.cropping(to: CGRect(x: rc.x, y: rc.y, width: rc.w, height: rc.h)) else { return nil }
            return UIImage(cgImage: tile)
        case .bif(let address, let headers):
            if bif == nil && !bifFailed {
                guard let url = URL(string: address) else { bifFailed = true; return nil }
                let r = try? await HTTP.send(url, headers: headers, timeout: 30, noCache: true)
                if let r, (200...299).contains(r.code), let index = MarkerParsing.bifIndex(r.data) { bif = (r.data, index) } else { bifFailed = true }
            }
            guard let b = bif, let range = MarkerParsing.bifRange(b.index, positionMs: ms, size: b.data.count) else { return nil }
            return ImageLoader.decode(b.data.subdata(in: range), maxPixels: 480)
        }
    }

    private func keep(_ index: Int, _ image: CGImage) {
        sheets[index] = image
        sheetOrder.removeAll { $0 == index }
        sheetOrder.append(index)
        while sheetOrder.count > 4 { sheets[sheetOrder.removeFirst()] = nil }
    }

    nonisolated private static func decodeSheet(_ data: Data) -> CGImage? {
        guard let src = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        return CGImageSourceCreateImageAtIndex(src, 0, [kCGImageSourceShouldCacheImmediately: true] as CFDictionary)
    }
}

// ---------- Smaller file, another source, stream subtitles (Android 2.13.14) ----------

extension PlayerModel {
    /// This video came from a title's sources, so another file can be chosen.
    var canSwitch: Bool { item.stream != nil && play != nil && app != nil }

    /// "Film" or "episode", for the Smaller file page.
    var titleKind: String { item.target.episode == nil ? "film" : "episode" }

    var currentFileLabel: String { item.stream.map(LighterFile.currentLabel) ?? item.line }

    /// Works out the lighter files again from the add-ons' latest answers for this video.
    func refreshLighter() {
        guard let s = item.stream, let app, let play, pendingSwitch == nil else { lighter = []; return }
        lighter = play.lighterOptions(item.target, current: s, app: app)
    }

    /// Subtitles the add-on sent with this stream go in the subtitle list (not switched on by themselves).
    fileprivate func addStreamSubtitles() {
        for sub in item.stream?.subtitles ?? [] {
            if let u = URL(string: sub.url) { vlc.addSubtitleLink(u) }
        }
    }

    /// Player → Tools → Choose another source: keeps the position and opens this title's source list.
    func chooseAnotherSource() {
        guard let app, let play, item.stream != nil else { return }
        let pos = vlc.timeMs > 0 ? vlc.timeMs : item.startMs
        save()
        leaving = true
        closePanel()
        play.chooseAnotherSource(item, positionMs: pos, app: app)
    }

    /// The pill was tapped: the Smaller file page.
    func openSmallerFromPill() {
        pillTask?.cancel()
        withAnimation { lighterPill = false }
        open(.smaller)
    }

    func dismissLighterPill() {
        pillTask?.cancel()
        withAnimation { lighterPill = false }
    }

    /// Gets the lighter file's link while this one plays, then switches at the same position.
    func switchToLighter(_ opt: LighterFile.Option) {
        guard let app, let play, pendingSwitch == nil else { return }
        switching = "Getting the \(opt.label) file…"
        switchProblem = nil
        switchTask?.cancel()
        let target = item.target
        switchTask = Task { [weak self] in
            let work = Task { @MainActor in try await play.link(for: opt.stream, target: target, app: app) }
            let timer = Task { try? await Task.sleep(nanoseconds: 45_000_000_000); work.cancel() }
            let url = try? await work.value
            timer.cancel()
            guard let self, !Task.isCancelled else { return }
            self.switching = nil
            guard let url, self.started else {
                CrashLog.note("Smaller file: no link")
                self.switchProblem = "Couldn't get that file, so this one carries on."
                return
            }
            self.closePanel()
            let position = self.vlc.timeMs > 0 ? self.vlc.timeMs : self.item.startMs
            self.pendingSwitch = (PendingSwitch(old: self.item, option: opt, wasPlaying: self.vlc.playing, positionMs: position, at: Date()))
            var next = PlayerItem(target: target, url: url, line: StreamPicker.describe(opt.info, addonName: opt.stream.addonName),
                                  startMs: position, stream: opt.stream, headers: opt.stream.headers)
            next.timing = self.item.timing
            next.why = StreamPicker.why(opt.stream, oneTap: false)
            self.replaceItem(next, at: position)
            self.flash("Switching to \(opt.label)…")
        }
    }

    /// Opens `next` in the same VLC player at `ms` (the screen, tools and settings stay).
    fileprivate func replaceItem(_ next: PlayerItem, at ms: Int64) {
        item = next
        wasFailed = false
        wasEnded = false
        tracksApplied = false
        watchdogDone = true
        checkedPlaceholder = true
        wasBuffering = false
        playingLine = nil
        vlc.replace(vlcURL, startMs: ms, cachingMs: settings.networkCachingMs, headers: item.headers)
        addStreamSubtitles()
        for f in addedSubtitles { vlc.addSubtitle(f) }
        if !PlayerSpeed.same(speed, 1) { vlc.setRate(Float(speed)) }
        vlc.setSubtitleDelay(ms: subDelayMs)
        updateNowPlaying()
    }

    fileprivate func switchDone() {
        guard let sw = pendingSwitch else { return }
        pendingSwitch = nil
        stalls.reset()
        lighter = []
        // A film paused before the switch stays paused.
        if !sw.wasPlaying { vlc.pause() }
        CrashLog.note("Smaller file: now \(sw.option.label)")
        flash("Smaller file · \(sw.option.label)")
    }

    /// The lighter file didn't start: back to the one that was playing, where it had got to.
    fileprivate func switchBack() {
        guard let sw = pendingSwitch else { return }
        pendingSwitch = nil
        play?.refuseLighter(item.target, sw.option.stream)
        CrashLog.note("Smaller file: \(sw.option.label) didn't start; back to the old file")
        let pos = max(sw.positionMs, vlc.timeMs)
        replaceItem(sw.old, at: pos)
        pauseWhenPlaying = !sw.wasPlaying
        lighter = []
        flash("The smaller file didn't start, so this one carries on")
    }

    /// Re-buffering again and again (not after a seek): offer a smaller file quietly, once per file, for 20 s.
    fileprivate func stallTick() {
        let buffering = vlc.buffering && !vlc.failed
        if vlc.playing && !buffering && pictureUp { playedReady = true }
        defer { wasBuffering = buffering }
        guard buffering, !wasBuffering, playedReady, pendingSwitch == nil, canSwitch else { return }
        if Date().timeIntervalSince(vlc.lastSeek) < 3 { return }
        guard stalls.stall(Date().timeIntervalSince(openedAt)) else { return }
        refreshLighter()
        // A stall with nothing to offer, or behind a panel, the lock or picture in picture, doesn't use it up.
        guard !lighter.isEmpty, panel.isEmpty, !locked, !vlc.pipActive else { return }
        stalls.shown()
        withAnimation { lighterPill = true }
        pillTask?.cancel()
        pillTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 20_000_000_000)
            guard let self, !Task.isCancelled else { return }
            withAnimation { self.lighterPill = false }
        }
    }
}

// ---------- When things go wrong (catch-up batch 4, Android handleError / showProblem / openExternally) ----------

extension PlayerModel {
    /// What VLC is given: the user's own servers get their sign-in in the address (VLC can't send those headers);
    /// in memory only, `item.url` stays clean.
    var vlcURL: URL { MediaSources.isSourceKey(item.target.key) ? SourceLoginURL.embedded(item.url, headers: item.headers) : item.url }

    /// A file on this phone (Files, downloads): nothing to reconnect to.
    var isLocal: Bool { item.securityScoped || item.url.isFileURL }

    /// The file line under the title, plus what VLC decodes once it knows (Android's stream line).
    var streamLine: String? { PlayingLine.line(note: item.line, playing: playingLine) }

    fileprivate func refreshPlayingLine() {
        let f = vlc.streamFacts
        // VLC's input rate is the download speed, not the video's bitrate, so no Mbps here (Android shows the file's).
        playingLine = PlayingLine.playing(width: f.width, height: f.height, codec: f.videoCodec, bitsPerSecond: 0)
    }

    /// Asks the server for the first byte, to tell a dropped connection from a dead link (VLC doesn't say).
    /// Only the headers that open the video are sent, and nothing is downloaded beyond the answer's headers.
    nonisolated static func checkLink(_ url: URL, headers: [String: String]) async -> LinkCheck {
        if url.isFileURL { return .local }
        guard let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https" else { return .unreachable }
        var r = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 8)
        r.setValue(HTTP.userAgent, forHTTPHeaderField: "User-Agent")
        for (k, v) in headers { r.setValue(v, forHTTPHeaderField: k) }
        r.setValue("bytes=0-0", forHTTPHeaderField: "Range")
        do {
            let (bytes, response) = try await URLSession.shared.bytes(for: r)
            bytes.task.cancel()
            let code = (response as? HTTPURLResponse)?.statusCode ?? 0
            return code > 0 ? .http(code) : .unreachable
        } catch {
            return .unreachable
        }
    }

    fileprivate func handle(_ check: LinkCheck) {
        let action = PlayerErrors.decide(check, played: hadPlayed, retries: retries, canSwitch: canSwitch)
        CrashLog.note("Player: VLC stopped; link check \(check), retry \(retries)")
        switch action {
        case .retry(let wait, let p):
            retries += 1
            showIndicator("\(p.title) · trying again", sticky: true)
            hideIndicatorSoon(UInt64(wait) * 1_000_000)
            retryTask?.cancel()
            retryTask = Task { [weak self] in
                try? await Task.sleep(nanoseconds: UInt64(wait) * 1_000_000)
                guard let self, !Task.isCancelled else { return }
                self.retryNow()
            }
        case .relink:
            guard let app, let play else { return }
            leaving = true
            play.relink(item, positionMs: recoverAtMs, app: app)
        case .show(let p):
            indicator = nil
            otherPlayers = installedPlayers()
            closePanel()
            withAnimation { problem = p }
        }
    }

    /// Opens the same link again at the same second (the retry, or Try again).
    func retryNow() {
        retryTask?.cancel()
        retryTask = nil
        guard started, !leaving, wasFailed, checkTask == nil else { return }
        problem = nil
        indicator = nil
        let at = recoverAtMs
        CrashLog.note("Player: trying again at \(at / 1000) s")
        replaceItem(item, at: at)
        reopenedAt = at
    }

    /// Problem panel → Try again: the schedule starts over.
    func tryAgain() {
        retries = 0
        retryNow()
    }

    fileprivate func watchNetwork() {
        guard pathMonitor == nil else { return }
        let m = NWPathMonitor()
        m.pathUpdateHandler = { [weak self] path in
            let up = path.status == .satisfied
            Task { @MainActor in self?.networkChanged(up) }
        }
        m.start(queue: DispatchQueue.main)
        pathMonitor = m
    }

    private func networkChanged(_ up: Bool) {
        let was = networkUp
        networkUp = up
        // Back online: try straight away instead of waiting for the next retry (Android's onAvailable).
        guard up, !was, wasFailed, !leaving, problem == nil || problem?.transient == true else { return }
        CrashLog.note("Player: back online")
        retryNow()
    }

    /// The players this link can go to: iPhone and iPad only, only installed ones, only a plain web link.
    private func installedPlayers() -> [ExternalPlayers.App] {
        #if os(iOS)
        guard ExternalPlayers.allowed(item.url, headers: item.headers, sourceKey: MediaSources.isSourceKey(item.target.key), localFile: isLocal) else { return [] }
        return ExternalPlayers.all.filter { a in URL(string: "\(a.scheme)://").map { UIApplication.shared.canOpenURL($0) } ?? false }
        #else
        return []
        #endif
    }

    /// Hands the link to another player and closes this one (Android's openExternally). Only the link that plays
    /// goes: no account, key or sign-in.
    func openIn(_ player: ExternalPlayers.App) {
        #if os(iOS)
        guard let url = ExternalPlayers.link(player, video: item.url) else { return }
        save()
        CrashLog.note("Player: handed to \(player.name)")
        UIApplication.shared.open(url, options: [:]) { [weak self] ok in
            Task { @MainActor in
                guard let self else { return }
                if ok { self.problem = nil; self.close() } else { self.flash("\(player.name) didn't open") }
            }
        }
        #endif
    }
}

// ---------- Subtitle tools (catch-up batch 4) ----------

extension PlayerModel {
    /// The languages subtitles are searched in (Android audioLanguages, English when none is set).
    var onlineLanguages: [String] {
        let l = SubtitleFetch.languages([settings.subtitleLanguage, settings.preferredAudio, settings.fallbackAudio])
        return l.isEmpty ? ["en"] : l
    }

    /// Asks the subtitle add-ons (and OpenSubtitles with the user's key) once; `auto`: after the start, and then the
    /// best one in your language is added quietly when no track is in it.
    func searchOnline(auto: Bool = false) {
        guard let app else { return }
        onlineTask?.cancel()
        online = nil
        let langs = onlineLanguages
        let release = item.stream?.filename ?? item.line
        let query = SubtitleQuery.from(key: item.target.key)
        let addons = app.addons, os = app.openSubtitles
        let hasSources = os.isConnected || addons.contains { $0.manifest.resources.contains { $0.name == "subtitles" } }
        onlineTask = Task { [weak self] in
            let found: SubtitleSearch
            if !hasSources { found = SubtitleSearch(results: [], problem: SubtitleFinder.noSources) }
            else if let query { found = await SubtitleFinder.search(query, addons: addons, os: os, languages: langs, release: release) }
            else { found = SubtitleSearch(results: [], problem: SubtitleFinder.noImdb) }
            guard let self, !Task.isCancelled else { return }
            self.onlineTask = nil
            self.online = SubtitleSearch(results: Array(found.results.prefix(60)), problem: found.problem)
            if auto { self.autoAddOnline() }
        }
    }

    /// Subtitles on by preference (this title's last choice, else Settings) but no track in a preferred language:
    /// the best online one in that language goes on, once (Android autoAddOnline).
    private func autoAddOnline() {
        guard !onlineAutoTried, let results = online?.results, !results.isEmpty else { return }
        onlineAutoTried = true
        let remembered = settings.rememberTracks && remembers ? settings.showSubtitle[showKey] : nil
        let langs = SubtitleFetch.languages([settings.subtitleLanguage, settings.preferredAudio, settings.fallbackAudio])
        let tracks: [String?] = vlc.subtitleTracks.filter { $0.id >= 0 }.map { Languages.of($0.name) } + (item.stream?.subtitles ?? []).map(\.lang)
        guard let best = AutoSubtitle.pick(remembered: remembered, autoOn: settings.subtitlesAuto, languages: langs, trackLanguages: tracks, results: results) else { return }
        loadOnline(best, quiet: true)
    }

    /// Downloads a subtitle the user picked (or the quiet one) and adds it without reopening the video.
    func loadOnline(_ r: SubtitleResult, quiet: Bool = false) {
        guard let app, onlineLoading == nil else { return }
        onlineLoading = r.id
        let os = app.openSubtitles
        Task { [weak self] in
            let result: Result<URL, Error>
            do { result = .success(try await SubtitleFetch.download(r, os: os)) } catch { result = .failure(error) }
            guard let self, self.started else { return }
            self.onlineLoading = nil
            switch result {
            case .success(let file):
                let name = SubLang.name(r.lang)
                self.addSubtitle(file, note: "Subtitles: \(name)" + (quiet ? " (from \(r.source))" : ""))
                self.onlineAdded = r.id
                if self.settings.rememberTracks, self.remembers, let l = r.lang {
                    let k = self.showKey
                    self.updateSettings { $0.showSubtitle[k] = l }
                }
            case .failure(let e):
                guard !quiet else { return }
                self.flash(e.localizedDescription == HTTP.timedOut ? "\(r.source) took too long to send the subtitle. Try another." : e.localizedDescription)
            }
        }
    }

    /// Subtitles → Load a file: a subtitle file from the phone, copied into the app's temporary folder and added
    /// without reopening the video.
    func loadSubtitleFile(_ picked: URL) {
        let scoped = picked.startAccessingSecurityScopedResource()
        defer { if scoped { picked.stopAccessingSecurityScopedResource() } }
        let ext = picked.pathExtension.lowercased()
        guard ["srt", "vtt", "webvtt", "ass", "ssa", "sub"].contains(ext) else {
            flash("That isn't a subtitle file (.srt, .vtt, .ass or .ssa)")
            return
        }
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("subs", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let dest = dir.appendingPathComponent("file-\(UUID().uuidString.prefix(8)).\(ext)")
        guard let data = try? Data(contentsOf: picked), !data.isEmpty, data.count <= 8_000_000, (try? data.write(to: dest, options: .atomic)) != nil else {
            flash("Couldn't read that file")
            return
        }
        addSubtitle(dest, note: "Subtitles: \(picked.deletingPathExtension().lastPathComponent)")
    }

    /// Subtitle Time Machine (Android repeatLine): back to where the last line started, using the lines of a subtitle
    /// file added here when it's the one on screen; otherwise back 5 s (VLC can't hand over a built-in track's lines).
    func repeatLine() {
        let now = Date()
        repeatDepth = RepeatLine.depth(previous: repeatDepth, sinceLastMs: Int64(now.timeIntervalSince(lastRepeat) * 1000))
        lastRepeat = now
        let pos = vlc.timeMs
        let textOff = vlc.currentSubtitle < 0
        let starts: [Int64] = linesOnScreen && !textOff && lines.status == .ready ? lines.cues.map { PlayerDialogue.shown($0, delayMs: subDelayMs) } : []
        if let t = RepeatLine.target(starts: starts, positionMs: pos, depth: repeatDepth) {
            vlc.seek(t)
            showIndicator(repeatDepth == 0 ? "Repeating the last line" : "One more line back")
        } else {
            vlc.seek(RepeatLine.fallback(pos))
            showIndicator(textOff ? "Back 5 s · subtitles are off" : "Back 5 s")
        }
        updateNowPlaying()
    }

    // ---------- Hold back/forward to keep seeking (Android HoldSeek) ----------

    func holdSeekDown(forward: Bool) {
        guard holdStart == nil else { return }
        holdStart = Date()
        holdForward = forward
        holdTarget = nil
        hideTask?.cancel()
        holdTask?.cancel()
        holdTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(HoldSeek.holdAfterMs) * 1_000_000)
            while let self, !Task.isCancelled, let start = self.holdStart {
                let held = Int64(Date().timeIntervalSince(start) * 1000)
                let t = HoldSeek.next(self.holdTarget ?? self.vlc.timeMs, heldMs: held, stepMs: self.stepMs, forward: self.holdForward, lengthMs: self.vlc.lengthMs)
                self.holdTarget = t
                self.showIndicator(SwipeSeek.label(t - self.vlc.timeMs) + "   " + PlayerMath.clock(t), sticky: true)
                try? await Task.sleep(nanoseconds: UInt64(HoldSeek.tickMs) * 1_000_000)
            }
        }
    }

    /// Let go: one seek to where the hold got to, or a plain step for a tap.
    func holdSeekUp() {
        guard holdStart != nil else { return }
        holdStart = nil
        holdTask?.cancel()
        holdTask = nil
        if let t = holdTarget {
            holdTarget = nil
            jump(to: t)
            hideIndicatorSoon()
            scheduleHide()
        } else {
            seekBy(holdForward ? stepMs : -stepMs)
        }
    }

    // ---------- Night mode in the player ----------

    /// Night mode (VLC's compressor) is set when VLC opens, so a change here reopens the video at this moment.
    func setNightMode(_ on: Bool) {
        updateSettings { $0.nightMode = on }
        soundPending = true
    }

    func applySoundNow() {
        guard let play, !leaving else { return }
        leaving = true
        soundPending = false
        save()
        play.reopen(item, atMs: vlc.timeMs, note: settings.nightMode ? "Night mode on" : "Night mode off")
    }
}
