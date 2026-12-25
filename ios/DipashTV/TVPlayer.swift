import SwiftUI

/// The player on Apple TV: VLC underneath (the same PlayerModel as iPhone, so resume, one-tap fallbacks, the start
/// watchdog, skip buttons and the next-episode countdown all work), with controls for the Siri Remote.
/// Remote: click or play/pause pauses; left/right seeks (keep pressing to go faster); up/down shows the controls;
/// Menu goes back a page in the side panel (Audio, Subtitles, Cinema Tools), then closes it, then the controls, then
/// the player.
struct TVPlayerScreen: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.dismiss) private var dismiss
    let item: PlayerItem
    @StateObject private var model: PlayerModel
    @State private var scrub = RemoteScrub()
    /// The control that opened the side panel, which takes the remote back when it closes.
    @State private var lastControl = 0
    @FocusState private var focus: Focus?

    enum Focus: Hashable { case surface, bar, corner, control(Int) }

    init(item: PlayerItem, settings: AppSettings) {
        self.item = item
        _model = StateObject(wrappedValue: PlayerModel(item: item, settings: settings))
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            // Zoom is a scale on the view, as on iPhone; the size lets Fill and Stretch fit this screen.
            VideoSurface(controller: model.vlc)
                .scaleEffect(model.viewScale)
                .offset(model.pan)
                .ignoresSafeArea()
                .background(GeometryReader { g in
                    Color.clear
                        .onAppear { model.viewSize = g.size }
                        .onChange(of: g.size) { _, s in model.viewSize = s }
                })
            // Takes the remote while the controls are hidden. While "Keeps stopping to load · Smaller file?" shows, a
            // click opens Smaller file and left and right still seek (Android's TV prompt).
            Button {
                if model.lighterPill && !panelOpen { model.openSmallerFromPill() } else { model.toggleControls() }
            } label: { Color.clear.frame(maxWidth: .infinity, maxHeight: .infinity) }
                .buttonStyle(TVBareButton())
                .focused($focus, equals: .surface)
                .onMoveCommand { d in
                    switch d {
                    case .left: seek(forward: false); reveal(.bar)
                    case .right: seek(forward: true); reveal(.bar)
                    default: reveal(.control(0))
                    }
                }
                .disabled(model.showControls || panelOpen)
            TVPlayerOverlays(model: model, vlc: model.vlc)
            // Batch G: Who's who on screen; never takes the remote.
            WhoCardOverlay(model: model, tv: true)
            if model.showControls && !panelOpen { controls.transition(.opacity) }
            if model.lighterPill && !panelOpen { lighterPrompt.transition(.opacity) }
            cornerButton
                .opacity(panelOpen ? 0 : 1)
                .disabled(panelOpen)
            if let p = model.panel.last {
                TVCinemaPanel(model: model, vlc: model.vlc, page: p)
                    .transition(.move(edge: .trailing).combined(with: .opacity))
            }
        }
        .onPlayPauseCommand { model.togglePlay(); if model.showControls { model.scheduleHide() } }
        .onExitCommand {
            if panelOpen { model.back() }
            else if model.showControls { withAnimation { model.showControls = false }; focus = .surface }
            else { close() }
        }
        .onChange(of: model.showControls) { _, shown in if !shown && !panelOpen { focus = .surface } }
        // However the panel closes (Menu, a track chosen, A-B set), the controls come back with the remote on the
        // button that opened it; not when it closed to search subtitles online.
        .onChange(of: panelOpen) { _, open in if !open && !model.findSubs { reveal(.control(lastControl)) } }
        .sheet(isPresented: $model.findSubs, onDismiss: { reveal(.control(lastControl)) }) {
            TVSubtitleSearchView(app: app, item: item) { model.addSubtitle($0) }
        }
        .onAppear {
            model.start(app: app, play: play, close: { dismiss() })
            focus = .surface
        }
        .onDisappear { model.stop() }
        // The problem panel's choices (Android showProblem); other players are an iPhone thing.
        .alert(model.problem?.title ?? "Can't play this", isPresented: Binding(get: { model.problem != nil }, set: { if !$0 { model.problem = nil } })) {
            Button("Try again") { model.tryAgain() }
            if model.canSwitch { Button("Choose another source") { model.problem = nil; model.chooseAnotherSource() } }
            Button("Close the player", role: .cancel) { model.problem = nil; close() }
        } message: { Text(model.problem?.message ?? "") }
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
                        // The file as chosen and what VLC actually decodes (Android's stream line, in gold as on iPhone).
                        if let line = model.streamLine {
                            Text(line).font(.caption).foregroundStyle(Theme.gold).lineLimit(1)
                        }
                    }
                    .padding(.horizontal, 80).padding(.top, 50)
                }
            Spacer()
            VStack(alignment: .leading, spacing: 26) {
                TVScrubBar(vlc: model.vlc, focused: focus == .bar, chapters: model.markers.chapters)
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
                    control(3, "Audio", "speaker.wave.2") { model.open(.audio) }
                    control(4, "Subtitles", "captions.bubble") { model.open(.subtitles) }
                    control(5, "Tools", "slider.horizontal.3") { model.open(.tools) }
                    if let e = model.nextEpisode {
                        control(6, "Next · \(e.label)", "forward.end") { model.startNext() }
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
        Button { lastControl = i; action(); model.scheduleHide() } label: { Label(label, systemImage: icon) }
            .focused($focus, equals: .control(i))
    }

    /// After several stalls (3 within 2 minutes, not after a seek), offered quietly for 20 s, once per file; it never
    /// switches by itself (PlayerModel.stallTick). With the controls hidden, a click anywhere presses it; with them
    /// showing, it is a button the remote can move up to.
    private var lighterPrompt: some View {
        Button { model.openSmallerFromPill() } label: {
            Text("Keeps stopping to load · Smaller file?  ›")
                .font(.headline).foregroundStyle(.white)
                .padding(.horizontal, 30).padding(.vertical, 16)
                .background(.black.opacity(0.75), in: Capsule())
                .overlay(Capsule().stroke(.white.opacity(0.3), lineWidth: 2))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Try a smaller file")
        .disabled(!model.showControls)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
        // Below Stats on screen when that box is on (it sits top right too).
        .padding(.top, model.statsOverlay ? 340 : 50).padding(.trailing, 60)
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
            if k != nil && !model.showControls && !panelOpen { focus = .corner }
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

    private var panelOpen: Bool { !model.panel.isEmpty }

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
    /// Chapter marks on the line (Android's chapter ticks), at each chapter's start.
    var chapters: [Chapter] = []

    var body: some View {
        VStack(spacing: 12) {
            GeometryReader { g in
                let f = vlc.lengthMs > 0 ? min(1, max(0, Double(vlc.timeMs) / Double(vlc.lengthMs))) : 0
                ZStack(alignment: .leading) {
                    Capsule().fill(.white.opacity(0.25))
                    Capsule().fill(focused ? Theme.gold : .white).frame(width: g.size.width * f)
                    ForEach(Array(ChapterTicks.fractions(chapters, durationMs: vlc.lengthMs).enumerated()), id: \.offset) { _, t in
                        Capsule().fill(Color.black.opacity(0.6)).frame(width: 4, height: g.size.height + 8)
                            .position(x: g.size.width * t, y: g.size.height / 2)
                    }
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
            // Playback info → Stats on screen: a small live box in the corner (TVPlayerOverlays never takes the remote).
            if model.statsOverlay {
                Text(model.stats).font(.system(size: 22, design: .monospaced)).foregroundStyle(Color(white: 0.91))
                    .padding(.horizontal, 18).padding(.vertical, 14)
                    .background(.black.opacity(0.7), in: RoundedRectangle(cornerRadius: 14))
                    // Top right, clear of the title and the age rating on the left.
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                    .padding(.top, 50).padding(.trailing, 60)
            }
        }
        .allowsHitTesting(false)
        .animation(.easeOut(duration: 0.2), value: model.indicator ?? model.note)
    }
}

/// A button with no look of its own (the whole-screen catcher under the controls).
struct TVBareButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View { configuration.label.contentShape(Rectangle()) }
}
