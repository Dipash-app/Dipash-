import SwiftUI
import AppKit
import VLCKit
import Combine

/// The player window: one at a time, resizable, with full screen. It follows `PlayCoordinator.playing`: a new item
/// plays in it, nil closes it; closing it saves the place and tells the coordinator.
@MainActor
final class MacPlayerWindows: NSObject, NSWindowDelegate {
    static let shared = MacPlayerWindows()
    private var window: NSWindow?
    private var model: MacPlayerModel?
    private var keyMonitor: Any?
    private weak var play: PlayCoordinator?
    private var watching: AnyCancellable?

    /// Follows the coordinator's `playing` from here (this object lives as long as the app), so the player window
    /// still closes at the end of a film when the main window has been closed. Delivered after the change has
    /// landed. Called once; later calls do nothing.
    func attach(app: AppModel, play: PlayCoordinator) {
        guard watching == nil else { return }
        self.play = play
        watching = play.$playing.receive(on: DispatchQueue.main).sink { [weak self, weak app, weak play] item in
            guard let self, let app, let play else { return }
            self.show(item, app: app, play: play)
        }
    }

    /// Quitting (Cmd-Q) doesn't close the window first: the place is saved and VLC stopped here.
    func appWillQuit() {
        model?.stop()
        model = nil
    }

    func show(_ item: PlayerItem?, app: AppModel, play: PlayCoordinator) {
        guard let item else { close(); return }
        if let m = model, m.item.id == item.id { return }
        self.play = play
        model?.stop()
        let m = MacPlayerModel(item: item, app: app, play: play)
        model = m
        let w = window ?? makeWindow()
        window = w
        w.title = DesktopTitle.line(title: item.target.title.name, episodeLine: item.target.episodeLine)
        w.contentView = NSHostingView(rootView: MacPlayerView(model: m, toggleFullScreen: { [weak w] in w?.toggleFullScreen(nil) },
                                                     close: { [weak w] in w?.close() }))
        w.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)
        m.start()
    }

    private func makeWindow() -> NSWindow {
        let w = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 1280, height: 720),
                         styleMask: [.titled, .closable, .miniaturizable, .resizable], backing: .buffered, defer: false)
        w.isReleasedWhenClosed = false
        w.collectionBehavior = [.fullScreenPrimary]
        w.backgroundColor = .black
        w.minSize = NSSize(width: 480, height: 270)
        w.delegate = self
        w.setFrameAutosaveName("DipashPlayer")
        if w.frame.origin == .zero { w.center() }
        keyMonitor = NSEvent.addLocalMonitorForEvents(matching: .keyDown) { [weak self] event in
            MainActor.assumeIsolated { self?.handle(event) == true ? nil : event }
        }
        return w
    }

    /// Space, arrows, F and Esc (DesktopKeys) while the player window is in front.
    private func handle(_ event: NSEvent) -> Bool {
        guard let w = window, event.window === w, let m = model else { return false }
        let full = w.styleMask.contains(.fullScreen)
        let commandLike = !event.modifierFlags.intersection([.command, .control, .option]).isEmpty
        guard let key = DesktopKeys.action(keyCode: event.keyCode, characters: event.charactersIgnoringModifiers, fullScreen: full, commandLike: commandLike) else { return false }
        switch key {
        case .fullScreen: w.toggleFullScreen(nil)
        case .leaveFullScreen: if full { w.toggleFullScreen(nil) }
        default: m.key(key)
        }
        return true
    }

    private func close() { window?.close() }

    #if DEBUG
    func autotestPause() { if model?.playing == true { model?.toggle() } }
    func autotestFullScreenAndPlay() {
        window?.toggleFullScreen(nil)
        if model?.playing == false { model?.toggle() }
    }
    func autotestFacts() -> String { model?.autotestFacts ?? "no player" }
    func autotestSnapshot(_ path: String) { model?.autotestSnapshot(path) }
    #endif

    func windowWillClose(_ notification: Notification) {
        if let k = keyMonitor { NSEvent.removeMonitor(k) }
        keyMonitor = nil
        model?.stop()
        model = nil
        window?.contentView = nil
        window = nil
        if let p = play, p.playing != nil { p.playing = nil }
    }
}

struct MacTrack: Identifiable, Hashable { let id: Int32; let name: String }

/// VLC's player (VLCKit 4) for one item, polled twice a second. VLC 4 has no "ended" state: the end of the file shows
/// up as Stopped after playback had started. When VLC gives up, the link is checked once and the shared rules decide
/// (PlayerErrors: retry, fresh link, or the problem panel with the same words as the apps).
@MainActor
final class MacPlayerModel: ObservableObject {
    let item: PlayerItem
    let videoView: NSView
    private let player: VLCMediaPlayer
    private weak var app: AppModel?
    private weak var play: PlayCoordinator?
    private let settings: AppSettings

    @Published private(set) var playing = false
    @Published private(set) var buffering = true
    @Published private(set) var timeMs: Int64 = 0
    @Published private(set) var lengthMs: Int64 = 0
    @Published private(set) var volume: Int32
    @Published private(set) var audioTracks: [MacTrack] = []
    @Published private(set) var subtitleTracks: [MacTrack] = []
    @Published private(set) var currentAudio: Int32 = -1
    @Published private(set) var currentSubtitle: Int32 = -1
    @Published private(set) var problem: PlaybackProblem?
    /// A short line at the top (volume, "trying again"); it goes by itself.
    @Published private(set) var notice: String?

    private let events = MacVLCEvents()
    private var timer: Timer?
    private var started = false
    private var stopping = false
    private var leaving = false
    private var endedSeen = false
    private var failedSeen = false
    private var checking = false
    private var hadPlayed = false
    private var retries = 0
    private var recoverAtMs: Int64 = 0
    private var reopenedAt: Int64?
    private var replacedAt = Date.distantPast
    private var lastTime: Int64 = -1
    private var lastAdvance = Date()
    private var lastSavedMs: Int64 = 0
    private var openedAt = Date()
    private var watchdogDone = false
    private var volumeSet = false
    private var ticks = 0
    private var scoped = false
    /// False once the end was saved as finished (closing then doesn't write an earlier place over it).
    private var saveOnStop = true
    /// Where to seek once VLC is playing (the saved place); 0 when nothing is pending.
    private var pendingStartMs: Int64 = 0
    private var activity: NSObjectProtocol?
    private var noticeTask: Task<Void, Never>?
    private var retryTask: Task<Void, Never>?

    init(item: PlayerItem, app: AppModel, play: PlayCoordinator) {
        self.item = item
        self.app = app
        self.play = play
        settings = app.settings
        volume = DesktopVolume.start(app.settings)
        let v = MacVideoHostView()
        v.wantsLayer = true
        v.layer?.backgroundColor = NSColor.black.cgColor
        videoView = v
        // VLCKit asks for the "macosx" video output, which this VLCKit 4 build doesn't have (VLC's log on the mac-check
        // run: "no vout display modules matched with name macosx", so no picture). VLC 4's own macOS outputs instead,
        // then whatever VLC finds.
        var options = MacPlayerModel.vlc4Options(app.settings.vlcOptions) + ["--vout=samplebufferdisplay,caopengllayer,any"]
        #if DEBUG
        // Screenshot runs only: VLC's own log, to see which video output it chose.
        if ProcessInfo.processInfo.arguments.contains("-mac-play") {
            options += ["--file-logging", "--logfile=/tmp/dipash-vlc.log", "--log-verbose=2"]
        }
        #endif
        player = VLCMediaPlayer(options: options)
        player.delegate = events
        player.drawable = v
    }

    /// VLC 4 dropped the relative subtitle size; the same sizes go in its text scale (as the iPhone's VLCController).
    static func vlc4Options(_ options: [String]) -> [String] {
        let rel = "--freetype-rel-fontsize="
        return options.map { o in
            guard o.hasPrefix(rel), let v = Double(o.dropFirst(rel.count)), v > 0 else { return o }
            return "--sub-text-scale=\(min(500, max(10, Int((1600 / v).rounded()))))"
        }
    }

    var isLocal: Bool { item.securityScoped || item.url.isFileURL }
    /// Left and Right, and the skip buttons: the apps' seek step.
    var skipSeconds: Int32 { DesktopKeys.skipSeconds(settings) }
    var canSwitch: Bool { item.stream != nil }

    func start() {
        if item.securityScoped { scoped = item.url.startAccessingSecurityScopedResource() }
        CrashLog.note("Mac player: opening")
        open(at: item.startMs)
        timer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.tick() }
        }
    }

    private func open(at ms: Int64) {
        guard let media = VLCMedia(url: item.url) else { show(PlayerErrors.cantRead); return }
        media.addOption(":network-caching=\(settings.networkCachingMs)")
        for o in PlayerHeaders.vlcOptions(item.headers) { media.addOption(o) }
        // The saved place is sought once playback has started: with VLC 4's ":start-time" the Mac's VLC counted time
        // and length from the start point (seen on the mac-check run), which would save wrong places.
        pendingStartMs = max(0, ms)
        if ms > 0 { timeMs = ms }
        openedAt = Date()
        player.media = media
        player.play()
    }

    /// The same link again at `ms` (a retry): the state starts over.
    private func reopen(at ms: Int64) {
        started = false
        endedSeen = false
        failedSeen = false
        problem = nil
        buffering = true
        lastTime = -1
        lastAdvance = Date()
        volumeSet = false
        events.reset()
        replacedAt = Date()
        reopenedAt = ms
        timeMs = max(0, ms)
        open(at: ms)
    }

    func stop() {
        guard !stopping else { return }
        if saveOnStop { save() }
        stopping = true
        timer?.invalidate()
        timer = nil
        noticeTask?.cancel()
        retryTask?.cancel()
        player.delegate = nil
        player.stop()
        awake(false)
        if scoped { item.url.stopAccessingSecurityScopedResource(); scoped = false }
    }

    #if DEBUG
    /// VLC's own copy of the frame it is showing (written shortly after, as PNG).
    func autotestSnapshot(_ path: String) {
        guard player.hasVideoOut else { return }
        player.saveVideoSnapshot(at: path, withWidth: 0, andHeight: 0)
    }

    private static func layers(_ l: CALayer?, depth: Int = 0) -> String {
        guard let l, depth < 4 else { return "" }
        let kids = (l.sublayers ?? []).map { layers($0, depth: depth + 1) }.joined(separator: ", ")
        return "\(type(of: l)) \(l.frame.size)" + (kids.isEmpty ? "" : " [\(kids)]")
    }

    var autotestFacts: String {
        let size = player.videoSize
        return "time \(timeMs) ms, length \(lengthMs) ms, playing \(playing), buffering \(buffering), state \(player.state.rawValue), "
            + "video out \(player.hasVideoOut), video \(Int(size.width))x\(Int(size.height)), audio tracks \(audioTracks.count), "
            + "view \(videoView.bounds.size), layers \(MacPlayerModel.layers(videoView.layer)), subviews \(videoView.subviews.map { "\(type(of: $0)) \($0.frame)" }), problem \(problem?.title ?? "none")"
    }
    #endif

    // ---------- The twice-a-second poll ----------

    private func tick() {
        guard !stopping, !leaving else { return }
        ticks += 1
        let t = Int64(player.time.intValue)
        if let m = player.media { lengthMs = max(lengthMs, Int64(m.length.intValue)) }
        let isPlaying = player.isPlaying
        if isPlaying != playing { playing = isPlaying; awake(isPlaying); if !isPlaying { save() } }
        if t != lastTime { lastAdvance = Date() }
        let stalled = t <= 0 || Date().timeIntervalSince(lastAdvance) > 1.5
        switch player.state {
        case .opening, .playing:
            started = true
            buffering = stalled
        case .paused:
            started = true
            buffering = false
            lastAdvance = Date()
        case .error:
            failed()
        case .stopped, .stopping:
            if started && !endedSeen && !failedSeen && Date().timeIntervalSince(replacedAt) > 3 {
                switch DesktopStop.outcome(sawError: events.sawError, positionMs: timeMs, seekPending: pendingStartMs > 0) {
                case .failed: failed()
                case .ended: reachedEnd()
                }
            }
        default:
            buffering = stalled
        }
        if events.sawError && !endedSeen { failed() }
        // The saved place, once playback has begun. A live stream that still can't be sought after 4 s plays on
        // from where it is (as the iPhone's player).
        if pendingStartMs > 0 && started && t > 0 && (player.isSeekable || t > 4000) {
            let at = pendingStartMs
            pendingStartMs = 0
            if player.isSeekable {
                seek(at)
                lastTime = -1
                return
            }
        }
        if t > 0 && pendingStartMs == 0 { timeMs = t }
        if t > 1500 { hadPlayed = true }
        lastTime = t
        if isPlaying && !volumeSet {
            volumeSet = true
            if volume != 100 { applyVolume() }
        }
        // Tracks: VLC lists them shortly after the start; checked every two seconds (cheap).
        if t > 1500 && ticks % 4 == 0 { refreshTracks() }
        if let at = reopenedAt, PlayerErrors.recovered(positionMs: timeMs, reopenedAtMs: at, playing: isPlaying) {
            reopenedAt = nil
            if retries > 0 { retries = 0; flash("Back on") }
        }
        if isPlaying && DesktopResume.due(lastSavedMs: lastSavedMs, nowMs: timeMs) { save() }
        // One-tap Play: no picture in time, so the next good source plays instead (the apps' start watchdog).
        let pictureUp = (t > 0 && player.hasVideoOut) || t > 1500
        if item.watchdog, !watchdogDone, item.stream != nil, let app, let play {
            if pictureUp {
                watchdogDone = true
                if lengthMs > 0, StartWatchdog.isPlaceholder(durationMs: lengthMs, expectedMs: item.expectDurationMs) {
                    leaving = true
                    play.slowStart(item, app: app, clip: true)
                }
            } else if StartWatchdog.shouldSwitch(pictureUp: false, waited: Date().timeIntervalSince(openedAt), userBusy: problem != nil, ended: endedSeen) {
                watchdogDone = true
                leaving = true
                play.slowStart(item, app: app)
            }
        }
    }

    private func reachedEnd() {
        endedSeen = true
        // VLC can report a dropped stream as the end: more than a minute short of the length is a drop.
        if !isLocal, PlayerErrors.endedEarly(positionMs: timeMs, lengthMs: lengthMs) {
            endedSeen = false
            failed()
            return
        }
        save(finished: true)
        saveOnStop = false
        leaving = true
        play?.playing = nil
    }

    // ---------- When things go wrong ----------

    private func failed() {
        guard !failedSeen, !checking, !leaving else { return }
        failedSeen = true
        checking = true
        recoverAtMs = max(timeMs, 0)
        save()
        let url = item.url, headers = item.headers
        Task { [weak self] in
            let check = await MacPlayerModel.checkLink(url, headers: headers)
            guard let self, !self.stopping else { return }
            self.checking = false
            self.handle(check)
        }
    }

    private func handle(_ check: LinkCheck) {
        let action = PlayerErrors.decide(check, played: hadPlayed, retries: retries, canSwitch: canSwitch)
        CrashLog.note("Mac player: VLC stopped; link check \(check), retry \(retries)")
        switch action {
        case .retry(let wait, let p):
            retries += 1
            flash("\(p.title) · trying again", seconds: Double(wait) / 1000 + 1)
            retryTask?.cancel()
            retryTask = Task { [weak self] in
                try? await Task.sleep(nanoseconds: UInt64(wait) * 1_000_000)
                guard let self, !Task.isCancelled, !self.stopping else { return }
                self.reopen(at: self.recoverAtMs)
            }
        case .relink:
            guard let app, let play else { show(PlayerErrors.forHttp(403)); return }
            leaving = true
            play.relink(item, positionMs: recoverAtMs, app: app)
        case .show(let p):
            show(p)
        }
    }

    private func show(_ p: PlaybackProblem) {
        notice = nil
        problem = p
        buffering = false
    }

    /// Problem panel → Try again: the schedule starts over.
    func tryAgain() {
        retries = 0
        retryTask?.cancel()
        reopen(at: recoverAtMs)
    }

    /// Problem panel → Other sources: this title's source list, carrying on from the same place.
    func otherSources() {
        guard let app, let play else { return }
        leaving = true
        play.chooseAnotherSource(item, positionMs: recoverAtMs, app: app)
    }

    /// Asks the server for the first byte, to tell a dropped connection from a dead link (VLC doesn't say). Only the
    /// headers that open the video are sent; nothing is downloaded beyond the answer's headers.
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

    // ---------- Controls ----------

    func key(_ k: DesktopKey) {
        switch k {
        case .playPause: toggle()
        case .back: skip(-skipSeconds)
        case .forward: skip(skipSeconds)
        case .louder: setVolume(DesktopVolume.next(volume, louder: true))
        case .quieter: setVolume(DesktopVolume.next(volume, louder: false))
        case .fullScreen, .leaveFullScreen: break
        }
    }

    func toggle() {
        guard problem == nil else { return }
        if player.isPlaying { player.pause(); playing = false; save() } else { player.play(); playing = true }
        awake(playing)
    }

    func skip(_ seconds: Int32) {
        guard problem == nil else { return }
        if seconds >= 0 { player.jumpForward(Double(seconds)) } else { player.jumpBackward(Double(-seconds)) }
        timeMs = max(0, timeMs + Int64(seconds) * 1000)
        flash(seconds >= 0 ? "+\(seconds) s" : "−\(-seconds) s")
    }

    func seek(_ ms: Int64) {
        player.time = VLCTime(int: Int32(clamping: max(0, ms)))
        timeMs = max(0, ms)
    }

    func setVolume(_ v: Int32) {
        volume = min(200, max(0, v))
        applyVolume()
        flash(DesktopVolume.label(volume))
    }

    private func applyVolume() {
        // Written so it compiles whether VLCKit hands `audio` over as optional or not.
        if let audio = player.audio as VLCAudio? { audio.volume = volume }
    }

    func setAudio(_ id: Int32) {
        let list = player.audioTracks
        if id >= 0 && Int(id) < list.count { list[Int(id)].isSelectedExclusively = true }
        refreshTracks()
    }

    func setSubtitle(_ id: Int32) {
        let list = player.textTracks
        if id >= 0 && Int(id) < list.count { list[Int(id)].isSelectedExclusively = true } else { player.deselectAllTextTracks() }
        refreshTracks()
    }

    private func refreshTracks() {
        let a = player.audioTracks.enumerated().map { MacTrack(id: Int32($0.offset), name: MacPlayerModel.trackName($0.element.trackName, $0.element.language, $0.offset)) }
        let s = player.textTracks.enumerated().map { MacTrack(id: Int32($0.offset), name: MacPlayerModel.trackName($0.element.trackName, $0.element.language, $0.offset)) }
        if a != audioTracks { audioTracks = a }
        if s != subtitleTracks { subtitleTracks = s }
        let ca = Int32(player.audioTracks.firstIndex { $0.isSelected } ?? -1)
        let cs = Int32(player.textTracks.firstIndex { $0.isSelected } ?? -1)
        if ca != currentAudio { currentAudio = ca }
        if cs != currentSubtitle { currentSubtitle = cs }
    }

    /// VLC's track name, with its language code added when the name doesn't say it.
    private static func trackName(_ name: String, _ language: String?, _ index: Int) -> String {
        var n = name.trimmingCharacters(in: .whitespaces)
        if n.isEmpty { n = "Track \(index + 1)" }
        if let l = language?.trimmingCharacters(in: .whitespaces), !l.isEmpty, Languages.of(n) == nil, !n.lowercased().contains(l.lowercased()) {
            n += " [\(l)]"
        }
        return n
    }

    private func flash(_ text: String, seconds: Double = 1.5) {
        notice = text
        noticeTask?.cancel()
        noticeTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(seconds * 1_000_000_000))
            guard !Task.isCancelled else { return }
            self?.notice = nil
        }
    }

    /// The display stays awake only while a video plays.
    private func awake(_ on: Bool) {
        if on, activity == nil {
            activity = ProcessInfo.processInfo.beginActivity(options: [.idleDisplaySleepDisabled, .userInitiated], reason: "Playing a video")
        } else if !on, let a = activity {
            ProcessInfo.processInfo.endActivity(a)
            activity = nil
        }
    }

    /// The shared resume store (AppModel.record), as the iPhone's player writes it.
    private func save(finished: Bool = false) {
        guard !stopping else { return }
        lastSavedMs = timeMs
        let len = lengthMs
        guard len > 0, let app else { return }
        // An add-on's short "not available" clip: its place isn't saved, so the real video's saved place stays.
        if item.watchdog, item.stream != nil, StartWatchdog.isPlaceholder(durationMs: len, expectedMs: item.expectDurationMs) { return }
        app.record(key: item.target.key, title: item.target.title, episodeLine: item.target.episodeLine,
                   position: finished ? len : timeMs, duration: len)
    }
}

/// Catches VLC's state changes; only an error is kept (the poll reads everything else).
private final class MacVLCEvents: NSObject, VLCMediaPlayerDelegate {
    private let lock = NSLock()
    private var error = false
    var sawError: Bool { lock.lock(); defer { lock.unlock() }; return error }
    func reset() { lock.lock(); error = false; lock.unlock() }

    @objc(mediaPlayerStateChanged:)
    func mediaPlayerStateChanged(_ newState: VLCMediaPlayerState) {
        guard newState == .error else { return }
        lock.lock(); error = true; lock.unlock()
    }
}

/// Holds VLC's own video view (VLC adds it as a subview of the drawable) and keeps it filling the window.
final class MacVideoHostView: NSView {
    override func didAddSubview(_ subview: NSView) {
        super.didAddSubview(subview)
        subview.frame = bounds
        subview.autoresizingMask = [.width, .height]
    }

    override func layout() {
        super.layout()
        for v in subviews where v.frame != bounds { v.frame = bounds }
    }
}

/// VLC's picture, filling the window.
struct MacVideoSurface: NSViewRepresentable {
    let view: NSView
    func makeNSView(context: Context) -> NSView { view }
    func updateNSView(_ nsView: NSView, context: Context) {}
}

/// The picture with the controls over it. The controls show while the mouse moves and hide after three seconds of
/// playing; nothing moves while idle.
struct MacPlayerView: View {
    @ObservedObject var model: MacPlayerModel
    let toggleFullScreen: () -> Void
    let close: () -> Void
    @State private var controls = true
    @State private var hideTask: Task<Void, Never>?
    @State private var scrubbing: Double?

    var body: some View {
        ZStack {
            Color.black
            MacVideoSurface(view: model.videoView)
            if model.buffering && model.problem == nil {
                ProgressView().controlSize(.large).tint(.white)
            }
            if let n = model.notice {
                Text(n).font(Theme.ui(15, .semibold)).foregroundStyle(.white)
                    .padding(.horizontal, 14).padding(.vertical, 8)
                    .background(.black.opacity(0.6), in: Capsule())
                    .frame(maxHeight: .infinity, alignment: .top).padding(.top, 24)
            }
            if let p = model.problem { problemPanel(p) }
            else if controls || !model.playing { controlBar.frame(maxHeight: .infinity, alignment: .bottom) }
        }
        .contentShape(Rectangle())
        .onTapGesture(count: 2) { toggleFullScreen() }
        .onContinuousHover { phase in
            if case .active = phase { showControls() }
        }
        .onAppear { showControls() }
        .onDisappear { hideTask?.cancel() }
        .tint(Theme.gold)
    }

    private func showControls() {
        if !controls { controls = true }
        hideTask?.cancel()
        hideTask = Task {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            guard !Task.isCancelled else { return }
            if model.playing {
                controls = false
                NSCursor.setHiddenUntilMouseMoves(true)
            }
        }
    }

    private var controlBar: some View {
        let length = max(1, Double(model.lengthMs))
        let shown = scrubbing ?? Double(model.timeMs)
        return VStack(spacing: 8) {
            HStack(spacing: 10) {
                Text(PlayerMath.clock(Int64(shown))).monospacedDigit()
                Slider(value: Binding(get: { min(shown, length) }, set: { scrubbing = $0 }), in: 0...length, onEditingChanged: { editing in
                    if !editing, let s = scrubbing { model.seek(Int64(s)); scrubbing = nil }
                })
                .disabled(model.lengthMs <= 0)
                Text(model.lengthMs > 0 ? PlayerMath.clock(model.lengthMs) : "--:--").monospacedDigit()
            }
            HStack(spacing: 18) {
                Button { model.skip(-model.skipSeconds) } label: { Image(systemName: model.skipSeconds == 10 ? "gobackward.10" : "gobackward") }
                    .help("Back \(model.skipSeconds) seconds (←)")
                Button { model.toggle() } label: { Image(systemName: model.playing ? "pause.fill" : "play.fill").frame(width: 24) }
                    .help("Play or pause (Space)")
                Button { model.skip(model.skipSeconds) } label: { Image(systemName: model.skipSeconds == 10 ? "goforward.10" : "goforward") }
                    .help("Forward \(model.skipSeconds) seconds (→)")
                Spacer()
                Image(systemName: model.volume == 0 ? "speaker.slash.fill" : "speaker.wave.2.fill")
                Slider(value: Binding(get: { Double(model.volume) }, set: { model.setVolume(Int32($0)) }), in: 0...200)
                    .frame(width: 110)
                    .help("Volume (↑ ↓)")
                trackMenu(icon: "waveform", help: "Sound track", tracks: model.audioTracks, current: model.currentAudio, none: nil) { model.setAudio($0) }
                trackMenu(icon: "captions.bubble", help: "Subtitles", tracks: model.subtitleTracks, current: model.currentSubtitle, none: "Off") { model.setSubtitle($0) }
                Button { toggleFullScreen() } label: { Image(systemName: "arrow.up.left.and.arrow.down.right") }
                    .help("Full screen (F)")
            }
            .buttonStyle(.plain)
            .font(.system(size: 17, weight: .semibold))
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 20).padding(.vertical, 14)
        .background(LinearGradient(colors: [.clear, .black.opacity(0.75)], startPoint: .top, endPoint: .bottom))
    }

    private func trackMenu(icon: String, help: String, tracks: [MacTrack], current: Int32, none: String?, pick: @escaping (Int32) -> Void) -> some View {
        Menu {
            if let none {
                Button { pick(-1) } label: { if current < 0 { Label(none, systemImage: "checkmark") } else { Text(none) } }
            }
            ForEach(tracks) { t in
                Button { pick(t.id) } label: { if t.id == current { Label(t.name, systemImage: "checkmark") } else { Text(t.name) } }
            }
        } label: {
            Image(systemName: icon)
        }
        .menuStyle(.borderlessButton)
        .menuIndicator(.hidden)
        .fixedSize()
        .disabled(tracks.isEmpty)
        .help(tracks.isEmpty ? "\(help): none in this video yet" : help)
    }

    private func problemPanel(_ p: PlaybackProblem) -> some View {
        VStack(spacing: 14) {
            Text(p.title).font(Theme.ui(20, .bold))
            Text(p.message).font(Theme.ui(14)).multilineTextAlignment(.center).frame(maxWidth: 440)
            HStack(spacing: 12) {
                Button("Try again") { model.tryAgain() }.keyboardShortcut(.defaultAction)
                if model.canSwitch { Button("Other sources") { model.otherSources() } }
                Button("Close") { close() }.keyboardShortcut(.cancelAction)
            }
        }
        .foregroundStyle(.white)
        .padding(28)
        .background(.black.opacity(0.8), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}
