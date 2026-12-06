import SwiftUI
import MobileVLCKit

struct MediaTrack: Identifiable, Hashable { let id: Int32; let name: String }

/// Wraps VLC's player. Polled twice a second instead of using VLC's delegate, which keeps it simple and cheap.
@MainActor
final class VLCController: ObservableObject {
    let player: VLCMediaPlayer
    @Published var playing = false
    @Published var buffering = true
    @Published var timeMs: Int64 = 0
    @Published var lengthMs: Int64 = 0
    @Published var ended = false
    @Published var failed = false
    @Published var rate: Float = 1
    /// Becomes true once VLC has listed the tracks (shortly after playback starts).
    @Published var tracksReady = false
    private var timer: Timer?
    private var lastTime: Int64 = -1
    private var volumeSet = false
    let volume: Int32

    init(options: [String], volume: Int32) {
        player = VLCMediaPlayer(options: options)
        self.volume = volume
    }

    func open(_ url: URL, startMs: Int64, cachingMs: Int) {
        let media = VLCMedia(url: url)
        // Network cache rides out slow patches on debrid links; Settings → Player → Buffer makes it bigger.
        media.addOption(":network-caching=\(cachingMs)")
        if startMs > 0 { media.addOption(":start-time=\(Double(startMs) / 1000.0)") }
        player.media = media
        player.play()
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.tick() }
        }
    }

    private func tick() {
        let t = Int64(player.time.intValue)
        if let m = player.media { lengthMs = max(lengthMs, Int64(m.length.intValue)) }
        playing = player.isPlaying
        switch player.state {
        case .error: failed = true
        case .ended: ended = true
        case .paused: buffering = false
        default: buffering = t == lastTime || t <= 0
        }
        if t > 0 { timeMs = t }
        lastTime = t
        if playing && !volumeSet {
            volumeSet = true
            if volume != 100 { player.audio?.volume = volume }
        }
        if !tracksReady && t > 1500 { tracksReady = true }
    }

    func toggle() { if player.isPlaying { player.pause() } else { player.play() }; playing = !playing }
    func jump(_ seconds: Int32) {
        if seconds >= 0 { player.jumpForward(seconds) } else { player.jumpBackward(-seconds) }
        timeMs = max(0, timeMs + Int64(seconds) * 1000)
    }
    func seek(_ ms: Int64) {
        player.time = VLCTime(int: Int32(clamping: max(0, ms)))
        timeMs = ms
    }
    func setRate(_ r: Float) { player.rate = r; rate = r }
    func pause() { player.pause(); playing = false }
    /// 0…1 of the starting loudness (the sleep timer fades with this).
    func setFade(_ f: Double) { player.audio?.volume = Int32(Double(volume) * max(0, min(1, f))) }

    /// Dialogue Focus: VLC's 10-band equaliser lifts the voice range (600 Hz–6 kHz) and eases the low rumble.
    func setDialogueFocus(_ on: Bool) {
        let gains: [CGFloat] = [-4, -2, 0, 2, 4, 5, 3, 0, -1, -1]
        if on {
            for (i, g) in gains.enumerated() { player.setAmplification(g, forBand: UInt32(i)) }
            player.equalizerEnabled = true
        } else {
            player.equalizerEnabled = false
        }
    }

    /// Adds a subtitle file (downloaded first) and shows it.
    func addSubtitle(_ file: URL) { player.addPlaybackSlave(file, type: .subtitle, enforce: true); objectWillChange.send() }

    /// Saves the current picture as a JPEG (VLC writes it shortly after).
    func snapshot(to file: URL) { player.saveVideoSnapshot(at: file.path, withWidth: 640, andHeight: 0) }
    func resume() { player.play(); playing = true }

    /// The file's own named chapters (VLC lists them once the file is open).
    var chapters: [Chapter] {
        let list = player.chapterDescriptions(ofTitle: player.currentTitleIndex) ?? []
        return list.compactMap { e -> Chapter? in
            guard let d = e as? [AnyHashable: Any], let off = (d[VLCChapterDescriptionTimeOffset] as? NSNumber)?.int64Value else { return nil }
            return Chapter(startMs: off, title: (d[VLCChapterDescriptionName] as? String) ?? "")
        }
    }
    func stop() { timer?.invalidate(); timer = nil; player.stop() }

    var audioTracks: [MediaTrack] { tracks(player.audioTrackIndexes, player.audioTrackNames) }
    var subtitleTracks: [MediaTrack] { tracks(player.videoSubTitlesIndexes, player.videoSubTitlesNames) }
    var currentAudio: Int32 { player.currentAudioTrackIndex }
    var currentSubtitle: Int32 { player.currentVideoSubTitleIndex }
    func setAudio(_ id: Int32) { player.currentAudioTrackIndex = id; objectWillChange.send() }
    func setSubtitle(_ id: Int32) { player.currentVideoSubTitleIndex = id; objectWillChange.send() }

    private func tracks(_ ids: [Any]?, _ names: [Any]?) -> [MediaTrack] {
        let i = (ids ?? []).compactMap { ($0 as? NSNumber)?.int32Value }
        let n = (names ?? []).map { ($0 as? String) ?? "Track" }
        return zip(i, n).map { MediaTrack(id: $0.0, name: $0.1) }
    }
}

struct VideoSurface: UIViewRepresentable {
    let controller: VLCController
    func makeUIView(context: Context) -> UIView {
        let v = UIView()
        v.backgroundColor = .black
        controller.player.drawable = v
        return v
    }
    func updateUIView(_ uiView: UIView, context: Context) {}
}

struct PlayerScreen: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.dismiss) private var dismiss
    let item: PlayerItem
    let settings: AppSettings

    @StateObject private var vlc: VLCController
    @State private var showControls = true
    @State private var scrubbing = false
    @State private var scrubValue: Double = 0
    @State private var hideTask: Task<Void, Never>?
    @State private var lastSave = Date()
    @State private var problem: String?
    @State private var note: String?
    @State private var nextEpisode: Episode?
    @State private var upNext: Int?          // seconds left on the countdown
    @State private var scoped = false
    @State private var markers = PlaybackMarkers(chapters: [], durationMs: 0)
    @State private var creditScenes: CreditScenes?
    @State private var creditsShown = false
    @State private var creditsPill: String?
    @State private var apple: Int64?            // the spot handed to Apple's player while it's open
    @State private var remote: PlayerRemote?
    @State private var scrobbling = false
    @State private var sleep = SleepTimer()
    @State private var dialogue = false
    @State private var findSubs = false
    @State private var moveTo = false

    init(item: PlayerItem, settings: AppSettings) {
        self.item = item
        self.settings = settings
        // Inline so SwiftUI creates the player only once, not on every redraw.
        _vlc = StateObject(wrappedValue: VLCController(options: settings.vlcOptions, volume: Int32(100 + settings.boost)))
    }

    private var step: Int32 { Int32(settings.seekStep) }
    private var showId: String { item.target.title.id }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VideoSurface(controller: vlc).ignoresSafeArea()
            gestureLayer
            if vlc.buffering && !vlc.failed && !scrubbing {
                ProgressView().tint(.white).scaleEffect(1.5).allowsHitTesting(false)
            }
            if showControls { controls.transition(.opacity) }
            if let n = note {
                Text(n).font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(.black.opacity(0.65), in: Capsule())
                    .frame(maxHeight: .infinity, alignment: .top).padding(.top, 70)
                    .allowsHitTesting(false).transition(.opacity)
            }
            if let left = upNext, let e = nextEpisode { upNextCard(e, left) }
            if upNext == nil, let seg = markers.segmentAt(vlc.timeMs), !scrubbing { skipButton(seg) }
            if let c = creditsPill {
                Text(c).font(.subheadline.weight(.semibold)).foregroundStyle(.black)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(Theme.gold, in: Capsule())
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                    .padding(.top, 70).padding(.trailing, 20)
                    .allowsHitTesting(false).transition(.opacity)
            }
        }
        .fullScreenCover(isPresented: Binding(get: { apple != nil }, set: { if !$0 { apple = nil } })) {
            ZStack(alignment: .topLeading) {
                ApplePlayerView(url: item.url, startMs: apple ?? 0) { ms in
                    if ms > 0 { vlc.seek(ms) }
                    vlc.resume()
                }
                .ignoresSafeArea()
                Button { apple = nil } label: {
                    Label("Back", systemImage: "chevron.down").font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 14).padding(.vertical, 9).background(.black.opacity(0.6), in: Capsule())
                }
                .foregroundStyle(.white).padding(.leading, 16).padding(.top, 8)
            }
            .background(Color.black)
        }
        .statusBarHidden(!showControls)
        .persistentSystemOverlays(.hidden)
        .onAppear {
            if item.securityScoped { scoped = item.url.startAccessingSecurityScopedResource() }
            vlc.open(item.url, startMs: item.startMs, cachingMs: settings.networkCachingMs)
            UIApplication.shared.isIdleTimerDisabled = true
            scheduleHide()
            dialogue = settings.dialogueFocus
            let r = PlayerRemote(vlc: vlc, item: item, device: app.connect.identity) { save(); dismiss() }
            remote = r
            app.connect.remoteTarget = r
        }
        .onDisappear {
            save()
            if scrobbling { app.scrobble(key: item.target.key, .stop, positionMs: vlc.timeMs, durationMs: vlc.lengthMs) }
            if app.connect.remoteTarget === remote { app.connect.remoteTarget = nil }
            vlc.stop()
            if scoped { item.url.stopAccessingSecurityScopedResource() }
            UIApplication.shared.isIdleTimerDisabled = false
        }
        .task { await loadNext() }
        .sheet(isPresented: $findSubs) { SubtitleSearchView(item: item, release: item.stream?.filename ?? item.line) { file in vlc.addSubtitle(file); flash("Subtitles added") } }
        .sheet(isPresented: $moveTo) { MoveToDeviceView(connect: app.connect) { id in await handOff(to: id) } }
        .task { await loadCreditScenes() }
        .onChange(of: vlc.timeMs) { _, t in
            if Date().timeIntervalSince(lastSave) > 5 { save() }
            checkCredits(t)
            tickSleep()
        }
        .onChange(of: vlc.tracksReady) { _, ready in
            guard ready else { return }
            applyTracks()
            markers = PlaybackMarkers(chapters: vlc.chapters, durationMs: vlc.lengthMs)
            if dialogue { vlc.setDialogueFocus(true) }
        }
        .onChange(of: vlc.playing) { _, on in
            // Trakt: start when playing, pause when paused (stop is sent when the player closes).
            if on { scrobbling = true; app.scrobble(key: item.target.key, .start, positionMs: vlc.timeMs, durationMs: vlc.lengthMs) }
            else if scrobbling { app.scrobble(key: item.target.key, .pause, positionMs: vlc.timeMs, durationMs: vlc.lengthMs) }
        }
        .onChange(of: vlc.ended) { _, done in
            guard done else { return }
            save(finished: true)
            if sleep.choice == .endOfVideo { sleep.set(nil); dismiss(); return }
            if settings.autoplayNext, nextEpisode != nil { upNext = 8 } else { dismiss() }
        }
        .onChange(of: vlc.failed) { _, bad in
            guard bad else { return }
            // A link from an add-on or debrid service: fetch a fresh one, or move to the next good source.
            if item.stream != nil {
                save()
                play.relink(item, positionMs: vlc.timeMs > 0 ? vlc.timeMs : item.startMs, app: app)
            } else {
                problem = "This video couldn't be played. The link may have expired or the file isn't a video."
            }
        }
        .task(id: upNext) {
            guard let left = upNext else { return }
            try? await Task.sleep(nanoseconds: 1_000_000_000)
            if Task.isCancelled || upNext == nil { return }
            if left <= 1 { startNext() } else { upNext = left - 1 }
        }
        .alert("Can't play this", isPresented: Binding(get: { problem != nil }, set: { if !$0 { problem = nil } })) {
            Button("Close player", role: .cancel) { problem = nil; dismiss() }
        } message: { Text(problem ?? "") }
    }

    /// Tap shows or hides the controls; double-tap on the left or right half jumps back or forward (if on in Settings).
    private var gestureLayer: some View {
        HStack(spacing: 0) {
            tapZone(back: true)
            tapZone(back: false)
        }
        .ignoresSafeArea()
    }

    private func tapZone(back: Bool) -> some View {
        Color.clear.contentShape(Rectangle())
            .onTapGesture(count: 2) {
                guard settings.doubleTapSeek else { toggleControls(); return }
                vlc.jump(back ? -step : step)
                flash(back ? "−\(step) s" : "+\(step) s")
            }
            .onTapGesture { toggleControls() }
    }

    private func toggleControls() {
        withAnimation(.easeOut(duration: 0.2)) { showControls.toggle() }
        scheduleHide()
    }

    private var controls: some View {
        ZStack {
            LinearGradient(colors: [.black.opacity(0.7), .clear, .clear, .black.opacity(0.75)], startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea().allowsHitTesting(false)
            VStack {
                HStack(alignment: .top, spacing: 10) {
                    Button { dismiss() } label: { Image(systemName: "chevron.down").font(.title2.weight(.semibold)).frame(width: 44, height: 44) }
                    VStack(alignment: .leading, spacing: 3) {
                        Text(item.target.title.name).font(Theme.display(20)).lineLimit(1)
                        Text([item.target.episodeLine, item.line].compactMap { $0 }.joined(separator: "  ·  "))
                            .font(.caption).foregroundStyle(Theme.gold).lineLimit(1)
                    }
                    Spacer()
                    if ApplePlayback.canPlay(url: item.url, filename: item.stream?.filename) {
                        Button { openApple() } label: { Image(systemName: "pip.enter").font(.title3).frame(width: 44, height: 44) }
                            .accessibilityLabel("Picture in picture (Apple player)")
                    }
                    AirPlayButton().frame(width: 44, height: 44).accessibilityLabel("AirPlay")
                    Button { saveMoment() } label: { Image(systemName: "bookmark").font(.title3).frame(width: 44, height: 44) }
                        .accessibilityLabel("Save this moment")
                    sleepMenu
                    moreMenu
                    speedMenu
                    trackMenu("waveform", "Audio", vlc.audioTracks, vlc.currentAudio) { pickAudio($0) }
                    trackMenu("captions.bubble", "Subtitles", vlc.subtitleTracks, vlc.currentSubtitle) { pickSubtitle($0) }
                }
                .padding(.horizontal, 16).padding(.top, 8)
                Spacer()
                HStack(spacing: 56) {
                    Button { vlc.jump(-step); scheduleHide() } label: { Image(systemName: seekIcon(back: true)).font(.system(size: 30)) }
                    Button { vlc.toggle(); scheduleHide() } label: {
                        Image(systemName: vlc.playing ? "pause.fill" : "play.fill").font(.system(size: 34))
                            .frame(width: 78, height: 78).background(.white.opacity(0.15), in: Circle())
                    }
                    Button { vlc.jump(step); scheduleHide() } label: { Image(systemName: seekIcon(back: false)).font(.system(size: 30)) }
                }
                Spacer()
                HStack(spacing: 12) {
                    Text(clock(scrubbing ? Int64(scrubValue) : vlc.timeMs)).font(.caption.monospacedDigit())
                    Slider(
                        value: Binding(get: { scrubbing ? scrubValue : Double(vlc.timeMs) }, set: { scrubValue = $0 }),
                        in: 0...max(1, Double(vlc.lengthMs)),
                        onEditingChanged: { editing in
                            if editing { scrubbing = true; scrubValue = Double(vlc.timeMs) }
                            else { vlc.seek(Int64(scrubValue)); scrubbing = false }
                            scheduleHide()
                        }
                    )
                    .tint(Theme.gold)
                    Text("−" + clock(max(0, vlc.lengthMs - (scrubbing ? Int64(scrubValue) : vlc.timeMs)))).font(.caption.monospacedDigit())
                    if nextEpisode != nil {
                        Button { startNext() } label: { Image(systemName: "forward.end.fill").font(.title3).frame(width: 40, height: 40) }
                            .accessibilityLabel("Next episode")
                    }
                }
                .padding(.horizontal, 20).padding(.bottom, 12)
            }
            .foregroundStyle(.white)
        }
    }

    private func seekIcon(back: Bool) -> String {
        let known = [5, 10, 15, 30]
        let n = known.contains(settings.seekStep) ? settings.seekStep : 10
        return back ? "gobackward.\(n)" : "goforward.\(n)"
    }

    private var speedMenu: some View {
        Menu {
            ForEach([0.5, 0.75, 1.0, 1.25, 1.5, 2.0], id: \.self) { r in
                Button { vlc.setRate(Float(r)); scheduleHide() } label: {
                    let label = r == 1 ? "Normal" : String(format: "%g×", r)
                    if abs(Double(vlc.rate) - r) < 0.01 { Label(label, systemImage: "checkmark") } else { Text(label) }
                }
            }
        } label: {
            Text(vlc.rate == 1 ? "1×" : String(format: "%g×", vlc.rate)).font(.subheadline.weight(.bold)).frame(width: 44, height: 44)
        }
        .accessibilityLabel("Speed")
    }

    private var sleepMenu: some View {
        Menu {
            if sleep.choice != nil {
                Button { setSleep(nil) } label: { Label("Turn off", systemImage: "xmark") }
            }
            ForEach(SleepTimer.choices, id: \.self) { c in
                if c != .atCredits || creditsStart.map({ $0 > vlc.timeMs + 60_000 }) == true {
                    Button { setSleep(c) } label: {
                        if sleep.choice == c { Label(c.label, systemImage: "checkmark") } else { Text(c.label) }
                    }
                }
            }
        } label: {
            Image(systemName: sleep.choice == nil ? "moon.zzz" : "moon.zzz.fill").font(.title3).frame(width: 44, height: 44)
                .foregroundStyle(sleep.choice == nil ? .white : Theme.gold)
        }
        .accessibilityLabel("Sleep timer")
    }

    private var moreMenu: some View {
        Menu {
            Button { findSubs = true } label: { Label("Find subtitles online", systemImage: "magnifyingglass") }
                .disabled(SubtitleQuery.from(key: item.target.key) == nil)
            Button {
                dialogue.toggle()
                vlc.setDialogueFocus(dialogue)
                flash(dialogue ? "Dialogue Focus on" : "Dialogue Focus off")
            } label: { Label("Dialogue Focus", systemImage: dialogue ? "checkmark" : "person.wave.2") }
            if item.target.title.isImdb {
                Button { moveTo = true } label: { Label("Continue on another device", systemImage: "rectangle.portrait.and.arrow.right") }
            }
        } label: {
            Image(systemName: "ellipsis.circle").font(.title3).frame(width: 44, height: 44)
        }
        .accessibilityLabel("More")
    }

    private func trackMenu(_ icon: String, _ title: String, _ tracks: [MediaTrack], _ current: Int32, _ pick: @escaping (Int32) -> Void) -> some View {
        Menu {
            if tracks.isEmpty { Text("None in this video") }
            ForEach(tracks) { t in
                Button { pick(t.id) } label: {
                    if t.id == current { Label(t.name, systemImage: "checkmark") } else { Text(t.name) }
                }
            }
        } label: {
            Image(systemName: icon).font(.title3).frame(width: 44, height: 44)
        }
        .accessibilityLabel(title)
    }

    private func upNextCard(_ e: Episode, _ left: Int) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Up next in \(left) s").font(.caption.weight(.semibold)).foregroundStyle(Theme.gold)
            Text("\(e.label) · \(e.name)").font(.headline).foregroundStyle(.white).lineLimit(2)
            HStack(spacing: 10) {
                Button("Play now") { startNext() }.buttonStyle(.borderedProminent)
                Button("Cancel") { upNext = nil; dismiss() }.buttonStyle(.bordered)
            }
        }
        .padding(18)
        .frame(maxWidth: 340, alignment: .leading)
        .background(.black.opacity(0.8), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
        .padding(24)
    }

    private func skipButton(_ seg: Segment) -> some View {
        Button {
            vlc.seek(seg.endMs)
            flash(seg.kind.skipLabel.replacingOccurrences(of: "Skip", with: "Skipped"))
        } label: {
            Label(seg.kind.skipLabel, systemImage: "forward.fill").font(.subheadline.weight(.bold))
                .padding(.horizontal, 18).padding(.vertical, 12)
                .background(.white, in: Capsule()).foregroundStyle(.black)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
        .padding(.trailing, 24).padding(.bottom, showControls ? 70 : 30)
        .transition(.opacity)
    }

    // ---------- Picture-in-picture (Apple player) ----------

    private func openApple() {
        save()
        vlc.pause()
        apple = max(1, vlc.timeMs)
    }

    // ---------- Sleep timer ----------

    /// The credits: a "Credits" chapter or segment, else an estimate near the end.
    private var creditsStart: Int64? {
        markers.segments.first(where: { $0.kind == .credits })?.startMs ?? CreditsCue.start(durationMs: vlc.lengthMs, chapters: markers.chapters)
    }

    private func setSleep(_ c: SleepTimer.Choice?) {
        sleep.set(c)
        vlc.setFade(1)
        flash(c.map { "Sleep timer · \($0.label)" } ?? "Sleep timer off")
        scheduleHide()
    }

    private func tickSleep() {
        guard sleep.choice != nil else { return }
        let left = sleep.remaining(videoLeftMs: vlc.lengthMs > 0 ? vlc.lengthMs - vlc.timeMs : -1, speed: Double(vlc.rate),
                                   creditsLeftMs: creditsStart.map { $0 - vlc.timeMs })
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

    // ---------- Moments ----------

    private func saveMoment() {
        let pos = vlc.timeMs
        guard pos > 0 else { return }
        let title = item.target.title.name + (item.target.episodeLine.map { " · \($0)" } ?? "")
        let m = app.addMoment(Moment(key: item.target.key, title: title, uri: item.stream == nil ? item.url.absoluteString : "",
                                     origin: item.stream?.addonName ?? (item.securityScoped ? "File" : "Link"), positionMs: pos, durationMs: vlc.lengthMs))
        vlc.snapshot(to: app.moments.picture(m.id))
        flash("Moment saved at \(clock(pos))")
    }

    // ---------- Handoff ----------

    private func handOff(to id: String) async -> String? {
        guard let s = remote?.status() else { return "Nothing to send yet" }
        do {
            save()
            try await app.connect.handoff(id, s)
            vlc.pause()
            moveTo = false
            dismiss()
            return nil
        } catch { return error.localizedDescription }
    }

    // ---------- After-credits alert ----------

    private func loadCreditScenes() async {
        guard item.target.title.type == .movie, item.target.title.isImdb, app.tmdbConnected else { return }
        creditScenes = try? await app.tmdb.playerFacts(imdb: item.target.title.id, type: .movie).scenes
    }

    private func checkCredits(_ t: Int64) {
        guard let cs = creditScenes, !creditsShown,
              CreditsCue.due(positionMs: t, durationMs: vlc.lengthMs, chapters: markers.chapters) else { return }
        creditsShown = true
        let line = cs.line.prefix(1).lowercased() + cs.line.dropFirst()
        withAnimation { creditsPill = "★  Stay · \(line)" }
        Task {
            try? await Task.sleep(nanoseconds: 10_000_000_000)
            withAnimation { creditsPill = nil }
        }
    }

    // ---------- Tracks ----------

    /// Starts with the remembered language for this film or series, else the preferred audio, else the dubbed fallback.
    /// Subtitles come on by themselves only when asked for in Settings, or when remembered.
    private func applyTracks() {
        let audio = vlc.audioTracks.filter { $0.id >= 0 }.map { (id: $0.id, name: $0.name) }
        var wantedAudio = [settings.preferredAudio, settings.fallbackAudio]
        if settings.rememberTracks, let r = settings.showAudio[showId] { wantedAudio.insert(r, at: 0) }
        if audio.count > 1, let id = Languages.pick(audio, wanted: wantedAudio), id != vlc.currentAudio {
            vlc.setAudio(id)
            if let n = audio.first(where: { $0.id == id })?.name { flash("Audio: \(Languages.of(n).map(Languages.name) ?? n)") }
        }
        let subs = vlc.subtitleTracks.filter { $0.id >= 0 }.map { (id: $0.id, name: $0.name) }
        let remembered = settings.rememberTracks ? settings.showSubtitle[showId] : nil
        if remembered == "off" {
            vlc.setSubtitle(-1)
        } else if let code = remembered ?? (settings.subtitlesAuto ? settings.subtitleLanguage : nil),
                  let id = Languages.pick(subs, wanted: [code]) {
            vlc.setSubtitle(id)
        }
    }

    private func pickAudio(_ id: Int32) {
        vlc.setAudio(id)
        scheduleHide()
        guard settings.rememberTracks, !item.target.title.id.hasPrefix("link:"), !item.target.title.id.hasPrefix("file:"),
              let name = vlc.audioTracks.first(where: { $0.id == id })?.name, let code = Languages.of(name) else { return }
        app.settings.showAudio[showId] = code
    }

    private func pickSubtitle(_ id: Int32) {
        vlc.setSubtitle(id)
        scheduleHide()
        guard settings.rememberTracks, !item.target.title.id.hasPrefix("link:"), !item.target.title.id.hasPrefix("file:") else { return }
        if id < 0 { app.settings.showSubtitle[showId] = "off"; return }
        if let name = vlc.subtitleTracks.first(where: { $0.id == id })?.name, let code = Languages.of(name) {
            app.settings.showSubtitle[showId] = code
        }
    }

    // ---------- Next episode ----------

    private func loadNext() async {
        guard let ep = item.target.episode, item.target.title.isImdb else { return }
        guard let d = try? await Cinemeta.details(.series, item.target.title.id) else { return }
        let eps = d.episodes.filter { $0.season > 0 }
        if let i = eps.firstIndex(where: { $0.season == ep.season && $0.number == ep.number }), i + 1 < eps.count {
            nextEpisode = eps[i + 1]
        }
    }

    private func startNext() {
        guard let e = nextEpisode else { return }
        upNext = nil
        save()
        play.playNext(PlayTarget(title: item.target.title, episode: e), app: app)
    }

    // ---------- Helpers ----------

    private func flash(_ text: String) {
        withAnimation { note = text }
        Task {
            try? await Task.sleep(nanoseconds: 1_600_000_000)
            withAnimation { if note == text { note = nil } }
        }
    }

    private func scheduleHide() {
        hideTask?.cancel()
        hideTask = Task {
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            if !Task.isCancelled && vlc.playing && !scrubbing { withAnimation(.easeOut(duration: 0.3)) { showControls = false } }
        }
    }

    private func save(finished: Bool = false) {
        lastSave = Date()
        let len = vlc.lengthMs
        guard len > 0 else { return }
        app.record(key: item.target.key, title: item.target.title, episodeLine: item.target.episodeLine,
                   position: finished ? len : vlc.timeMs, duration: len)
    }

    private func clock(_ ms: Int64) -> String {
        let s = Int(max(0, ms / 1000))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }
}

/// What the remote and Handoff see of this player, and how they control it.
@MainActor
final class PlayerRemote: RemoteTarget {
    private weak var vlc: VLCController?
    private let item: PlayerItem
    private let device: ConnectIdentity
    private let close: () -> Void
    private let sessionId = UUID().uuidString.lowercased()

    init(vlc: VLCController, item: PlayerItem, device: ConnectIdentity, close: @escaping () -> Void) {
        self.vlc = vlc
        self.item = item
        self.device = device
        self.close = close
    }

    func status() -> PlaybackSession? {
        guard let v = vlc else { return nil }
        let t = item.target
        let audio = v.audioTracks.first { $0.id == v.currentAudio }.flatMap { Languages.of($0.name) }
        let sub = v.subtitleTracks.first { $0.id == v.currentSubtitle }.flatMap { Languages.of($0.name) }
        return PlaybackSession(sessionId: sessionId, contentId: t.key, source: item.stream?.addonName ?? (item.securityScoped ? "Local file" : "Link"),
                               title: t.title.name + (t.episodeLine.map { " · \($0)" } ?? ""), positionMs: v.timeMs, durationMs: v.lengthMs,
                               playing: v.playing, speed: Double(v.rate), audioLanguage: audio, subtitleLanguage: sub,
                               subtitlesOn: v.currentSubtitle >= 0, deviceId: device.id, deviceName: device.name,
                               updatedAt: Int64(Date().timeIntervalSince1970 * 1000))
    }

    func command(_ c: RemoteCommand, ms: Int64) {
        guard let v = vlc else { return }
        switch c {
        case .toggle: v.toggle()
        case .play: v.resume()
        case .pause: v.pause()
        case .seekBy: v.seek(max(0, v.timeMs + ms))
        case .seekTo: v.seek(max(0, ms))
        case .stop: v.pause(); close()
        }
    }
}

/// Choose a paired device on this Wi-Fi to continue the video on.
struct MoveToDeviceView: View {
    @ObservedObject var connect: ConnectService
    let send: (String) async -> String?
    @Environment(\.dismiss) private var dismiss
    @State private var busy: String?
    @State private var message: String?

    var body: some View {
        NavigationStack {
            Form {
                if let m = message { Section { Text(m).foregroundStyle(.red) } }
                Section {
                    let here = connect.nearby.filter { $0.paired }
                    if connect.paired.isEmpty { Text("No paired devices. Pair one in Settings → Sync & backup → Your devices.").foregroundStyle(Theme.secondary) }
                    else if here.isEmpty { HStack { ProgressView(); Text("Looking for your devices… Dipash has to be open on them.").font(.footnote).foregroundStyle(Theme.secondary) } }
                    ForEach(here) { d in
                        Button {
                            busy = d.id
                            Task { message = await send(d.id); busy = nil }
                        } label: { HStack { Text(d.name); Spacer(); if busy == d.id { ProgressView() } } }
                        .disabled(busy != nil)
                    }
                } footer: { Text("The other device finds its own stream with its own accounts and starts at the same place. No link or key is sent.") }
            }
            .navigationTitle("Continue on…")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
        .presentationDetents([.medium])
        .onAppear { connect.startBrowsing() }
        .onDisappear { connect.stopBrowsing() }
    }
}

/// Subtitles from subtitle add-ons and OpenSubtitles, preferred languages first.
struct SubtitleSearchView: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    let item: PlayerItem
    let release: String?
    let add: (URL) -> Void
    @State private var results: [SubtitleResult]?
    @State private var busy: String?
    @State private var message: String?

    var body: some View {
        NavigationStack {
            List {
                if let m = message { Text(m).foregroundStyle(.red) }
                if let r = results {
                    if r.isEmpty {
                        Text(app.openSubtitlesConnected || app.addons.contains { $0.manifest.resources.contains { $0.name == "subtitles" } }
                             ? "No subtitles found for this video."
                             : "Add a subtitle add-on (Settings → Streaming → Add-ons) or your OpenSubtitles key (Settings → Subtitles) to search.")
                            .foregroundStyle(Theme.secondary)
                    }
                    ForEach(r) { s in
                        Button { Task { await pick(s) } } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(SubLang.name(s.lang)).font(.body.weight(.semibold))
                                    Text(s.label).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
                                    Text(s.source + (s.downloads > 0 ? " · \(s.downloads) downloads" : "")).font(.caption2).foregroundStyle(Theme.secondary)
                                }
                                Spacer()
                                if busy == s.id { ProgressView() }
                            }
                        }
                        .disabled(busy != nil)
                    }
                } else {
                    HStack { ProgressView(); Text("Searching…").foregroundStyle(Theme.secondary) }
                }
            }
            .navigationTitle("Find subtitles")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
        .task {
            guard results == nil, let q = SubtitleQuery.from(key: item.target.key) else { results = []; return }
            let langs = [app.settings.subtitleLanguage, app.settings.preferredAudio, app.settings.fallbackAudio].filter { !$0.isEmpty }
            results = await SubtitleFinder.find(q, addons: app.addons, os: app.openSubtitles, languages: Array(NSOrderedSet(array: langs)) as? [String] ?? langs, release: release)
        }
    }

    private func pick(_ s: SubtitleResult) async {
        busy = s.id
        defer { busy = nil }
        do {
            let link: String
            if let u = s.url { link = u } else if let f = s.fileId { link = try await app.openSubtitles.link(f) } else { throw DipashError.message("No download for this subtitle") }
            guard let url = URL(string: link) else { throw DipashError.message("Bad subtitle address") }
            let r = try await HTTP.send(url, timeout: 30, noCache: true)
            guard (200...299).contains(r.code), !r.data.isEmpty else { throw DipashError.message("The subtitle couldn't be downloaded (\(r.code))") }
            let dir = FileManager.default.temporaryDirectory.appendingPathComponent("subs", isDirectory: true)
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            let ext = ["srt", "vtt", "ass", "ssa", "sub"].first { link.lowercased().contains(".\($0)") } ?? "srt"
            let file = dir.appendingPathComponent("\(abs(s.id.hashValue)).\(ext)")
            try r.data.write(to: file, options: .atomic)
            add(file)
            dismiss()
        } catch { message = error.localizedDescription }
    }
}
