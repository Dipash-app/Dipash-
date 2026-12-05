import SwiftUI
import MobileVLCKit

struct MediaTrack: Identifiable, Hashable { let id: Int32; let name: String }

/// Wraps VLC's player. Polled twice a second instead of using VLC's delegate, which keeps it simple and cheap.
@MainActor
final class VLCController: ObservableObject {
    let player = VLCMediaPlayer()
    @Published var playing = false
    @Published var buffering = true
    @Published var timeMs: Int64 = 0
    @Published var lengthMs: Int64 = 0
    @Published var ended = false
    @Published var failed = false
    private var timer: Timer?
    private var lastTime: Int64 = -1

    func open(_ url: URL, startMs: Int64) {
        let media = VLCMedia(url: url)
        // A few seconds of network cache rides out slow patches on debrid links.
        media.addOption(":network-caching=3000")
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
    @Environment(\.dismiss) private var dismiss
    let item: PlayerItem

    @StateObject private var vlc = VLCController()
    @State private var showControls = true
    @State private var scrubbing = false
    @State private var scrubValue: Double = 0
    @State private var hideTask: Task<Void, Never>?
    @State private var lastSave = Date()
    @State private var problem: String?

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VideoSurface(controller: vlc).ignoresSafeArea()
            if vlc.buffering && !vlc.failed && !scrubbing {
                ProgressView().tint(.white).scaleEffect(1.5).allowsHitTesting(false)
            }
            if showControls { controls.transition(.opacity) }
        }
        .contentShape(Rectangle())
        .onTapGesture {
            withAnimation(.easeOut(duration: 0.2)) { showControls.toggle() }
            scheduleHide()
        }
        .statusBarHidden(!showControls)
        .persistentSystemOverlays(.hidden)
        .onAppear {
            vlc.open(item.url, startMs: item.startMs)
            UIApplication.shared.isIdleTimerDisabled = true
            scheduleHide()
        }
        .onDisappear {
            save()
            vlc.stop()
            UIApplication.shared.isIdleTimerDisabled = false
        }
        .onChange(of: vlc.timeMs) { _, _ in
            if Date().timeIntervalSince(lastSave) > 5 { save() }
        }
        .onChange(of: vlc.ended) { _, done in
            if done { save(finished: true); dismiss() }
        }
        .onChange(of: vlc.failed) { _, bad in
            if bad { problem = "This stream couldn't be played. Try another source from the list." }
        }
        .alert("Can't play this", isPresented: Binding(get: { problem != nil }, set: { if !$0 { problem = nil } })) {
            Button("Close player", role: .cancel) { problem = nil; dismiss() }
        } message: { Text(problem ?? "") }
    }

    private var controls: some View {
        ZStack {
            LinearGradient(colors: [.black.opacity(0.7), .clear, .clear, .black.opacity(0.75)], startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea().allowsHitTesting(false)
            VStack {
                HStack(alignment: .top, spacing: 14) {
                    Button { dismiss() } label: { Image(systemName: "chevron.down").font(.title2.weight(.semibold)).frame(width: 44, height: 44) }
                    VStack(alignment: .leading, spacing: 3) {
                        Text(item.target.title.name).font(Theme.display(20)).lineLimit(1)
                        Text([item.target.episodeLine, item.line].compactMap { $0 }.joined(separator: "  ·  "))
                            .font(.caption).foregroundStyle(Theme.gold).lineLimit(1)
                    }
                    Spacer()
                    trackMenu("waveform", "Audio", vlc.audioTracks, vlc.currentAudio) { vlc.setAudio($0) }
                    trackMenu("captions.bubble", "Subtitles", vlc.subtitleTracks, vlc.currentSubtitle) { vlc.setSubtitle($0) }
                }
                .padding(.horizontal, 16).padding(.top, 8)
                Spacer()
                HStack(spacing: 56) {
                    Button { vlc.jump(-10); scheduleHide() } label: { Image(systemName: "gobackward.10").font(.system(size: 30)) }
                    Button { vlc.toggle(); scheduleHide() } label: {
                        Image(systemName: vlc.playing ? "pause.fill" : "play.fill").font(.system(size: 34))
                            .frame(width: 78, height: 78).background(.white.opacity(0.15), in: Circle())
                    }
                    Button { vlc.jump(10); scheduleHide() } label: { Image(systemName: "goforward.10").font(.system(size: 30)) }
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
                }
                .padding(.horizontal, 20).padding(.bottom, 12)
            }
            .foregroundStyle(.white)
        }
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
