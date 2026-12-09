import SwiftUI

/// The player on Apple TV: VLC underneath (the same PlayerModel as iPhone, so resume, one-tap fallbacks, the start
/// watchdog, skip buttons and the next-episode countdown all work), with controls for the Siri Remote.
/// Remote: click or play/pause pauses; left/right seeks (keep pressing to go faster); up/down shows the controls;
/// Menu closes a panel, then the controls, then the player.
struct TVPlayerScreen: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.dismiss) private var dismiss
    let item: PlayerItem
    @StateObject private var model: PlayerModel
    @State private var page: Page?
    @State private var scrub = RemoteScrub()
    @FocusState private var focus: Focus?

    enum Page { case audio, subtitles }
    enum Focus: Hashable { case surface, bar, corner, control(Int) }

    init(item: PlayerItem, settings: AppSettings) {
        self.item = item
        _model = StateObject(wrappedValue: PlayerModel(item: item, settings: settings))
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VideoSurface(controller: model.vlc).ignoresSafeArea()
            // Takes the remote while the controls are hidden.
            Button { model.toggleControls() } label: { Color.clear.frame(maxWidth: .infinity, maxHeight: .infinity) }
                .buttonStyle(TVBareButton())
                .focused($focus, equals: .surface)
                .onMoveCommand { d in
                    switch d {
                    case .left: seek(forward: false); reveal(.bar)
                    case .right: seek(forward: true); reveal(.bar)
                    default: reveal(.control(0))
                    }
                }
                .disabled(model.showControls || page != nil)
            TVPlayerOverlays(model: model, vlc: model.vlc)
            if model.showControls && page == nil { controls.transition(.opacity) }
            cornerButton
            if let p = page { TVTrackPanel(model: model, vlc: model.vlc, page: p) { page = nil; focus = .surface } }
        }
        .onPlayPauseCommand { model.togglePlay(); if model.showControls { model.scheduleHide() } }
        .onExitCommand {
            if page != nil { page = nil; reveal(.control(0)) }
            else if model.showControls { withAnimation { model.showControls = false }; focus = .surface }
            else { close() }
        }
        .onChange(of: model.showControls) { _, shown in if !shown && page == nil { focus = .surface } }
        .onAppear {
            model.start(app: app, play: play, close: { dismiss() })
            focus = .surface
        }
        .onDisappear { model.stop() }
        .alert("Can't play this", isPresented: Binding(get: { model.problem != nil }, set: { if !$0 { model.problem = nil } })) {
            Button("Close player", role: .cancel) { model.problem = nil; close() }
        } message: { Text(model.problem ?? "") }
    }

    // ---------- Controls ----------

    private var controls: some View {
        VStack(alignment: .leading, spacing: 0) {
            LinearGradient(colors: [.black.opacity(0.75), .clear], startPoint: .top, endPoint: .bottom)
                .frame(height: 220)
                .overlay(alignment: .topLeading) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(model.heading).font(.title2.bold())
                        if let s = model.subline { Text(s).foregroundStyle(.white.opacity(0.75)) }
                        Text(item.line).font(.caption).foregroundStyle(.white.opacity(0.55)).lineLimit(1)
                    }
                    .padding(.horizontal, 80).padding(.top, 50)
                }
            Spacer()
            VStack(alignment: .leading, spacing: 26) {
                TVScrubBar(vlc: model.vlc, focused: focus == .bar)
                    .focusable()
                    .focused($focus, equals: .bar)
                    .onMoveCommand { d in
                        switch d {
                        case .left: seek(forward: false)
                        case .right: seek(forward: true)
                        case .down: focus = .control(0)
                        default: break
                        }
                    }
                    .onTapGesture { model.togglePlay() }
                HStack(spacing: 30) {
                    control(0, model.vlc.playing ? "Pause" : "Play", model.vlc.playing ? "pause.fill" : "play.fill") { model.togglePlay() }
                    control(1, "Back \(model.settings.seekStep) s", "gobackward") { model.seekBy(-model.stepMs) }
                    control(2, "Forward \(model.settings.seekStep) s", "goforward") { model.seekBy(model.stepMs) }
                    control(3, "Audio", "speaker.wave.2") { page = .audio }
                    control(4, "Subtitles", "captions.bubble") { page = .subtitles }
                    if let e = model.nextEpisode {
                        control(5, "Next · \(e.label)", "forward.end") { model.startNext() }
                    }
                }
                .focusSection()
            }
            .padding(.horizontal, 80)
            .padding(.bottom, 60)
            .padding(.top, 40)
            .background(LinearGradient(colors: [.clear, .black.opacity(0.85)], startPoint: .top, endPoint: .bottom))
        }
        .ignoresSafeArea()
    }

    private func control(_ i: Int, _ label: String, _ icon: String, action: @escaping () -> Void) -> some View {
        Button { action(); model.scheduleHide() } label: { Label(label, systemImage: icon) }
            .focused($focus, equals: .control(i))
    }

    /// Bottom right: the next-episode countdown with Stay, "Next episode", or the skip button for the part playing now.
    @ViewBuilder private var cornerButton: some View {
        VStack {
            Spacer()
            HStack(spacing: 24) {
                Spacer()
                if let left = model.countdown {
                    Button("Stay") { model.stay(); focus = .surface }
                    Button("Next episode in \(left)") { model.startNext() }.focused($focus, equals: .corner)
                } else if let c = model.corner {
                    switch c {
                    case .next: Button("Next episode") { model.startNext() }.focused($focus, equals: .corner)
                    case .skip(let seg): Button(seg.kind.skipLabel) { model.skip(seg); focus = .surface }.focused($focus, equals: .corner)
                    }
                }
            }
            .padding(.trailing, 80)
            .padding(.bottom, model.showControls ? 260 : 80)
        }
        .onChange(of: cornerKey) { _, k in
            // A skip button or countdown appearing takes the remote, so one click does it.
            if k != nil && !model.showControls && page == nil { focus = .corner }
            else if k == nil && focus == .corner { focus = .surface }
        }
    }

    private var cornerKey: String? {
        if model.countdown != nil { return "countdown" }
        switch model.corner {
        case .next: return "next"
        case .skip(let s): return "skip\(s.startMs)"
        case nil: return nil
        }
    }

    // ---------- Remote ----------

    private func seek(forward: Bool) {
        let now = Int64(ProcessInfo.processInfo.systemUptime * 1000)
        model.seekBy(scrub.press(forward: forward, stepMs: model.stepMs, nowMs: now))
    }

    private func reveal(_ f: Focus) {
        if !model.showControls { withAnimation(.easeOut(duration: 0.2)) { model.showControls = true } }
        model.scheduleHide()
        focus = f
    }

    private func close() {
        model.save()
        dismiss()
    }
}

/// The progress line with the time played and the time left; thicker and lit while it has the remote.
struct TVScrubBar: View {
    @ObservedObject var vlc: VLCController
    let focused: Bool

    var body: some View {
        VStack(spacing: 12) {
            GeometryReader { g in
                let f = vlc.lengthMs > 0 ? min(1, max(0, Double(vlc.timeMs) / Double(vlc.lengthMs))) : 0
                ZStack(alignment: .leading) {
                    Capsule().fill(.white.opacity(0.25))
                    Capsule().fill(focused ? Theme.gold : .white).frame(width: g.size.width * f)
                }
            }
            .frame(height: focused ? 14 : 8)
            HStack {
                Text(TVFormat.clock(vlc.timeMs))
                Spacer()
                if vlc.buffering && !vlc.playing { ProgressView() }
                Spacer()
                Text("−" + TVFormat.clock(max(0, vlc.lengthMs - vlc.timeMs)))
            }
            .font(.callout.monospacedDigit())
            .foregroundStyle(.white.opacity(0.85))
        }
        .padding(.vertical, 10)
        .animation(.easeOut(duration: 0.15), value: focused)
    }
}

/// What the player says on top of the picture: the age rating as the video starts, notes ("Subtitles added",
/// why it moved to another source), the seek indicator, and a spinner while it buffers.
struct TVPlayerOverlays: View {
    @ObservedObject var model: PlayerModel
    @ObservedObject var vlc: VLCController

    var body: some View {
        ZStack {
            if model.ageVisible, let r = model.ageRating {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(alignment: .firstTextBaseline, spacing: 10) {
                        Text(r.code).font(.title3.bold())
                        if let b = r.board { Text("· \(b)").font(.callout).foregroundStyle(.white.opacity(0.55)) }
                    }
                    .staggerIn(0)
                    ForEach(Array(r.advice.enumerated()), id: \.offset) { i, item in
                        (Text(item.category).font(.callout.weight(.semibold)).foregroundColor(.white)
                         + Text(item.level.map { " · \($0)" } ?? "").font(.callout).foregroundColor(.white.opacity(0.55)))
                            .staggerIn(i + 1)
                    }
                    if let src = r.adviceSource, !r.advice.isEmpty {
                        Text("Warnings from \(src)").font(.caption2).foregroundStyle(.white.opacity(0.5))
                            .staggerIn(r.advice.count + 1)
                    }
                }
                .padding(.leading, 20)
                .overlay(alignment: .leading) { Rectangle().fill(.white).frame(width: 4) }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .padding(.leading, 80).padding(.top, 60)
            }
            if let text = model.indicator ?? model.note {
                Text(text)
                    .font(.headline)
                    .padding(.horizontal, 28).padding(.vertical, 14)
                    .background(.black.opacity(0.65), in: Capsule())
                    .frame(maxHeight: .infinity, alignment: .top)
                    .padding(.top, 70)
            }
            if vlc.buffering && !model.showControls && model.problem == nil {
                ProgressView().scaleEffect(1.6)
            }
            StartLabel(text: vlc.failed ? nil : model.startText, large: true)
                .offset(y: 110)
        }
        .allowsHitTesting(false)
        .animation(.easeOut(duration: 0.2), value: model.indicator ?? model.note)
    }
}

/// Audio or subtitle tracks, from the right. Subtitles also move earlier or later.
struct TVTrackPanel: View {
    @ObservedObject var model: PlayerModel
    @ObservedObject var vlc: VLCController
    let page: TVPlayerScreen.Page
    let done: () -> Void

    var body: some View {
        HStack {
            Spacer()
            List {
                if page == .audio {
                    Section("Audio") {
                        ForEach(vlc.audioTracks) { t in choice(t.name, selected: t.id == vlc.currentAudio) { model.pickAudio(t.id) } }
                        if vlc.audioTracks.isEmpty { Text("No other audio in this file").foregroundStyle(Theme.secondary) }
                    }
                } else {
                    Section("Subtitles") {
                        choice("Off", selected: vlc.currentSubtitle < 0) { model.pickSubtitle(-1) }
                        ForEach(vlc.subtitleTracks) { t in choice(t.name, selected: t.id == vlc.currentSubtitle) { model.pickSubtitle(t.id) } }
                    }
                    Section("Timing · \(model.subDelayMs == 0 ? "as in the file" : String(format: "%+.1f s", Double(model.subDelayMs) / 1000))") {
                        Button("Show subtitles earlier (−0.1 s)") { model.changeDelay(-100) }
                        Button("Show subtitles later (+0.1 s)") { model.changeDelay(100) }
                        if model.subDelayMs != 0 { Button("Reset") { model.changeDelay(nil) } }
                    }
                }
            }
            .frame(width: 720)
            .background(.ultraThinMaterial)
        }
        .ignoresSafeArea()
    }

    private func choice(_ name: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button { action(); done() } label: {
            HStack {
                Text(name).lineLimit(1)
                Spacer()
                if selected { Image(systemName: "checkmark").foregroundStyle(Theme.gold) }
            }
        }
    }
}

/// A button with no look of its own (the whole-screen catcher under the controls).
struct TVBareButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View { configuration.label.contentShape(Rectangle()) }
}
