import SwiftUI
import VLCKit
import UniformTypeIdentifiers

#if os(iOS)
/// The video player: VLC underneath, Android's gestures, controls and Cinema Tools on top.
/// The work is in PlayerModel; the pieces are PlayerControls.swift, PlayerTools.swift, PlayerGestures.swift,
/// NowPlaying.swift and VLCController.swift.
struct PlayerScreen: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.dismiss) private var dismiss
    let item: PlayerItem
    @StateObject private var model: PlayerModel

    init(item: PlayerItem, settings: AppSettings) {
        self.item = item
        // Inline so SwiftUI creates the player only once, not on every redraw.
        _model = StateObject(wrappedValue: PlayerModel(item: item, settings: settings))
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VideoSurface(controller: model.vlc)
                .scaleEffect(model.viewScale)
                .offset(model.pan)
                .ignoresSafeArea()
                .background(GeometryReader { g in
                    Color.clear
                        .onAppear { model.viewSize = g.size }
                        .onChange(of: g.size) { _, s in model.viewSize = s }
                })
            PlayerGestureLayer(handler: model).ignoresSafeArea()
            PlayerOverlays(model: model)
            // Batch G: Who's who on screen (hidden while the controls or a panel are up).
            WhoCardOverlay(model: model)
            if model.showControls && !model.locked && model.panel.isEmpty {
                PlayerControlsView(model: model) { close() }.transition(.opacity)
            }
            if !model.panel.isEmpty { ToolsPanel(model: model) }
            if let p = model.problem { ProblemPanel(model: model, problem: p) { close() }.transition(.opacity) }
        }
        .clipped()
        .statusBarHidden(!model.showControls || model.locked)
        .persistentSystemOverlays(.hidden)
        .fullScreenCover(isPresented: Binding(get: { model.apple != nil }, set: { if !$0 { model.apple = nil } })) {
            ZStack(alignment: .topLeading) {
                ApplePlayerView(url: model.item.url, startMs: model.apple ?? 0, headers: model.item.headers) { ms in model.appleClosed(ms) }
                    .ignoresSafeArea()
                Button { model.apple = nil } label: {
                    Label("Back", systemImage: "chevron.down").font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 14).padding(.vertical, 9).background(.black.opacity(0.6), in: Capsule())
                }
                .foregroundStyle(.white).padding(.leading, 16).padding(.top, 8)
            }
            .background(Color.black)
        }
        .onAppear { model.start(app: app, play: play, close: { dismiss() }) }
        .onDisappear { model.stop() }
        .sheet(isPresented: $model.findSubs) {
            SubtitleSearchView(item: model.item, release: model.item.stream?.filename ?? model.item.line) { file in model.addSubtitle(file) }
        }
        .sheet(isPresented: $model.moveTo) { MoveToDeviceView(connect: app.connect) { id in await model.handOff(to: id) } }
        #if canImport(GoogleCast)
        .sheet(isPresented: $model.castPicker) {
            CastPickerView(media: CastMedia(url: model.item.url, title: model.item.target.title, episodeLine: model.item.target.episodeLine,
                                            key: model.item.target.key, startMs: model.vlc.timeMs),
                           verdict: CastRules.check(model.item.url, headers: model.item.headers, localFile: model.item.securityScoped)) {
                // Playing on the TV now: this player closes; the bar above the tabs takes over.
                close()
            }
        }
        #endif
        .sheet(isPresented: Binding(get: { model.shareFrame != nil }, set: { if !$0 { model.shareFrame = nil } })) {
            if let url = model.shareFrame { FrameShareSheet(url: url).presentationDetents([.medium, .large]) }
        }
        // Subtitles → Load a file: .srt, .vtt, .ass, .ssa from Files (added without reopening the video).
        .fileImporter(isPresented: $model.pickSubtitleFile, allowedContentTypes: SubtitleFileTypes.all) { result in
            if case .success(let url) = result { model.loadSubtitleFile(url) }
        }
    }

    private func close() {
        model.save()
        dismiss()
    }
}

/// Subtitle files the Files picker offers (no system types exist for them, so they're named by extension).
enum SubtitleFileTypes {
    static let all: [UTType] = {
        let named = ["srt", "vtt", "webvtt", "ass", "ssa"].compactMap { UTType(filenameExtension: $0) }
        return named.isEmpty ? [.plainText] : named + [.plainText]
    }()
}

/// The problem panel (Android showProblem): what went wrong in plain words, and what can be done about it.
struct ProblemPanel: View {
    @ObservedObject var model: PlayerModel
    let problem: PlaybackProblem
    let close: () -> Void
    private static let ink = Color(red: 0.945, green: 0.933, blue: 0.906)

    var body: some View {
        ZStack {
            Color.black.opacity(0.55).ignoresSafeArea()
            VStack(alignment: .leading, spacing: 4) {
                Text(problem.title).font(Theme.display(22)).padding(.bottom, 4)
                Text(problem.message).font(.subheadline).foregroundStyle(Self.ink.opacity(0.8)).fixedSize(horizontal: false, vertical: true)
                    .padding(.bottom, 10)
                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 2) {
                        row("Try again", icon: "arrow.clockwise") { model.tryAgain() }
                        if model.canSwitch { row("Choose another source", icon: "list.bullet.rectangle") { model.problem = nil; model.chooseAnotherSource() } }
                        ForEach(model.otherPlayers, id: \.name) { p in
                            row(model.otherPlayers.count == 1 ? "Open in another player · \(p.name)" : "Open in \(p.name)", icon: "arrow.up.forward.app") { model.openIn(p) }
                        }
                        row("Close the player", icon: "xmark") { model.problem = nil; close() }
                    }
                }
                .frame(maxHeight: 260)
            }
            .padding(22)
            .frame(maxWidth: 440, alignment: .leading)
            .background(Color(red: 0.07, green: 0.075, blue: 0.094).opacity(0.96), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).stroke(Color.white.opacity(0.1), lineWidth: 1))
            .padding(24)
        }
        .foregroundStyle(Self.ink)
        .environment(\.colorScheme, .dark)
    }

    private func row(_ title: String, icon: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(systemName: icon).font(.system(size: 17, weight: .semibold)).frame(width: 24)
                Text(title).font(.body.weight(.semibold))
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 12).padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

#endif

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

#if os(iOS)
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
#endif
