import SwiftUI

/// What the user asked to watch.
struct PlayTarget: Identifiable, Hashable {
    let id = UUID()
    let title: Title
    let episode: Episode?
    /// The id add-ons are asked for: "tt123" or "tt123:1:2".
    var videoId: String { episode?.id ?? title.id }
    /// The library key, the same as Android's.
    var key: String { episode.map { "\(title.id):\($0.season):\($0.number)" } ?? title.id }
    var episodeLine: String? { episode.map { "\($0.label) · \($0.name)" } }
}

/// A resolved link, ready for the player.
struct PlayerItem: Identifiable {
    let id = UUID()
    let target: PlayTarget
    let url: URL
    let line: String
    let startMs: Int64
    /// A file from the Files app: the player holds access to it while it plays.
    var securityScoped = false
    /// The add-on stream it came from, so a refused link can be fetched again or replaced.
    var stream: AddonStream? = nil
}

/// One-tap Play: asks every stream add-on at once, takes the ideal stream the moment it arrives (TorBox 1080p
/// ready now), otherwise the best after a short wait; when nothing fits the rules, the source list opens.
@MainActor
final class PlayCoordinator: ObservableObject {
    @Published var finding: PlayTarget?
    @Published var status = ""
    @Published var groups: [AddonStreams] = []
    @Published var sourcesFor: PlayTarget?
    @Published var playing: PlayerItem?
    @Published var cached: Set<String>? = nil

    private var task: Task<Void, Never>?
    /// After the first answers, how long to wait for a better stream.
    private let settleSeconds: Double = 3.5

    /// Plays from an exact place (a saved moment), finding a fresh stream as usual.
    func play(_ target: PlayTarget, app: AppModel, startMs: Int64) {
        resumeAt.set(target.key, startMs)
        play(target, app: app)
    }

    func play(_ target: PlayTarget, app: AppModel) {
        // One-tap Play off in Settings: always choose by hand.
        if !app.settings.oneTap { showSources(target, app: app); return }
        cancel()
        finding = target
        status = "Finding the best stream…"
        task = Task { await run(target, app: app, pick: true) }
    }

    func showSources(_ target: PlayTarget, app: AppModel) {
        cancel()
        sourcesFor = target
        task = Task { await run(target, app: app, pick: false) }
    }

    /// A link or file from the Watch tab: straight to the player.
    func playLocal(key: String, name: String, url: URL, origin: String, app: AppModel) {
        cancel()
        let t = PlayTarget(title: Title(id: key, type: .movie, name: name), episode: nil)
        playing = PlayerItem(target: t, url: url, line: origin, startMs: app.resumeMs(key), securityScoped: origin == "File")
    }

    /// Sources that failed for each video, so a retry never picks them again.
    private var failedSources: [String: Set<String>] = [:]
    private var resumeAt = ResumePoint()

    /// The link stopped working or was refused. First a fresh link for the same source (add-ons are asked again,
    /// torrents resolved again); if that fails too, the next good source plays by itself; else the list opens.
    func relink(_ item: PlayerItem, positionMs: Int64, app: AppModel) {
        guard let last = item.stream else { return }
        let target = item.target
        let key = StreamPicker.sourceKey(last)
        let secondTry = failedSources[target.key]?.contains(key) == true
        failedSources[target.key, default: []].insert(key)
        resumeAt.set(target.key, positionMs)
        playing = nil
        cancel()
        finding = target
        status = secondTry ? "Finding another source…" : "Getting a fresh link…"
        task = Task {
            try? await Task.sleep(nanoseconds: 600_000_000)
            let addons = app.streamAddons(type: target.title.type, videoId: target.videoId)
            var fresh: [AddonStreams] = []
            await withTaskGroup(of: AddonStreams.self) { g in
                for a in addons { g.addTask { await Addons.streams(from: a, type: target.title.type, videoId: target.videoId) } }
                for await r in g { fresh.append(r) }
            }
            if Task.isCancelled { return }
            groups = fresh
            if !secondTry, let again = fresh.flatMap({ $0.streams }).first(where: { StreamPicker.sourceKey($0) == key }),
               again.url == nil || again.url != last.url {
                await start(again, info: again.info, target: target, app: app)
                return
            }
            let failed = failedSources[target.key] ?? []
            let left = fresh.map { g -> AddonStreams in var c = g; c.streams = g.streams.filter { !failed.contains(StreamPicker.sourceKey($0)) }; return c }
            if let tb = app.cacheService {
                let hashes = left.flatMap { $0.streams }.compactMap { $0.infoHash }
                if !hashes.isEmpty, let c = await tb.cachedHashes(hashes) { cached = (cached ?? []).union(c) }
            }
            if let c = StreamPicker.best(left, cached: cached, debridConnected: app.torrentService != nil, torrentService: app.torrentService?.id, prefs: app.pickerPrefs) {
                status = "\(last.addonName) couldn't serve that file · trying \(StreamPicker.describe(c.info, addonName: c.stream.addonName))"
                await start(c.stream, info: c.info, target: target, app: app)
            } else {
                finding = nil
                sourcesFor = target
                app.alert = "That source stopped working and no other good one was found. Pick a stream to carry on."
            }
        }
    }

    /// After an episode ends: close the player, then find the next one the usual way.
    func playNext(_ target: PlayTarget, app: AppModel) {
        playing = nil
        Task {
            try? await Task.sleep(nanoseconds: 700_000_000)
            play(target, app: app)
        }
    }

    func cancel() {
        task?.cancel()
        task = nil
        finding = nil
    }

    private enum Arrival { case addon(AddonStreams), settle }

    private func run(_ target: PlayTarget, app: AppModel, pick: Bool) async {
        let addons = app.streamAddons(type: target.title.type, videoId: target.videoId)
        if addons.isEmpty {
            finding = nil
            sourcesFor = nil
            app.alert = "Add a stream add-on first: Settings → Add-ons."
            return
        }
        groups = addons.map { AddonStreams(addonUrl: $0.url, addonName: $0.manifest.name, loading: true) }
        cached = nil
        let tb = app.cacheService
        let torrentTag = app.torrentService?.id
        let debrid = app.torrentService != nil
        let prefs = app.pickerPrefs
        var chosen: StreamPicker.Choice?
        var checked = Set<String>()

        await withTaskGroup(of: Arrival.self) { group in
            for a in addons {
                group.addTask { .addon(await Addons.streams(from: a, type: target.title.type, videoId: target.videoId)) }
            }
            var settleStarted = false
            while let arrival = await group.next() {
                if Task.isCancelled { group.cancelAll(); return }
                switch arrival {
                case .addon(let r):
                    if let i = groups.firstIndex(where: { $0.addonUrl == r.addonUrl }) { groups[i] = r }
                    // TorBox can say which torrents are ready now.
                    if let tb = tb {
                        let fresh = r.streams.compactMap { $0.infoHash }.filter { !checked.contains($0) }
                        if !fresh.isEmpty {
                            fresh.forEach { checked.insert($0) }
                            if let c = await tb.cachedHashes(fresh) { cached = (cached ?? []).union(c) }
                        }
                    }
                    guard pick else { continue }
                    if let c = StreamPicker.ideal(groups, cached: cached, debridConnected: debrid, torrentService: torrentTag, prefs: prefs) {
                        chosen = c; group.cancelAll(); return
                    }
                    if !settleStarted {
                        settleStarted = true
                        let wait = settleSeconds
                        group.addTask { try? await Task.sleep(nanoseconds: UInt64(wait * 1_000_000_000)); return .settle }
                    }
                case .settle:
                    group.cancelAll(); return
                }
            }
        }
        guard !Task.isCancelled, pick else { return }
        // Anything still loading counts as finished for the choice.
        groups = groups.map { var g = $0; if g.loading { g.loading = false; g.error = g.error ?? "Too slow" }; return g }
        if chosen == nil { chosen = StreamPicker.best(groups, cached: cached, debridConnected: debrid, torrentService: torrentTag, prefs: prefs) }
        guard let c = chosen else {
            finding = nil
            sourcesFor = target
            return
        }
        await start(c.stream, info: c.info, target: target, app: app)
    }

    /// Plays one stream: a direct link at once, a torrent through the debrid service first.
    func start(_ s: AddonStream, info: StreamInfo, target: PlayTarget, app: AppModel) async {
        let line = StreamPicker.describe(info, addonName: s.addonName)
        let resume = app.resumeMs(target.key)
        if let u = s.url, let url = URL(string: u) {
            finding = nil; sourcesFor = nil
            playing = PlayerItem(target: target, url: url, line: line, startMs: resumeAt.take(target.key) ?? resume, stream: s)
            return
        }
        guard let hash = s.infoHash else {
            finding = nil
            app.alert = "This source can't be played in Dipash."
            return
        }
        var service: DebridService? = info.debrid.flatMap { app.service(for: $0) }
        if service == nil {
            if cached?.contains(hash) == true, let c = app.cacheService { service = c } else { service = app.torrentService }
        }
        guard let svc = service else {
            finding = nil
            app.alert = "This is a torrent. Connect TorBox, Real-Debrid, AllDebrid or Premiumize in Settings to play it."
            return
        }
        finding = target
        sourcesFor = nil
        status = "\(svc.name): getting the file…"
        do {
            let link = try await svc.resolve(infoHash: hash, fileIdx: s.fileIdx, filename: s.filename, episode: target.episode.map { ($0.season, $0.number) }) { p in
                Task { @MainActor in
                    switch p {
                    case .adding: self.status = "\(svc.name): adding…"
                    case .downloading(let state, let pct): self.status = "\(svc.name): \(state) \(pct)%"
                    }
                }
            }
            guard !Task.isCancelled, let url = URL(string: link) else { return }
            finding = nil
            playing = PlayerItem(target: target, url: url, line: line, startMs: resumeAt.take(target.key) ?? resume, stream: s)
        } catch {
            finding = nil
            if !(error is CancellationError) { app.alert = error.localizedDescription }
        }
    }

    func choose(_ s: AddonStream, target: PlayTarget, app: AppModel) {
        task?.cancel()
        task = Task { await start(s, info: s.info, target: target, app: app) }
    }
}

/// Where to carry on after a fresh link, used once.
struct ResumePoint {
    private var key: String?
    private var ms: Int64 = 0
    mutating func set(_ k: String, _ v: Int64) { key = k; ms = v }
    mutating func take(_ k: String) -> Int64? {
        guard key == k else { return nil }
        key = nil
        return ms > 0 ? ms : nil
    }
}

/// The small card shown while a stream is found and prepared.
struct FindingOverlay: View {
    @EnvironmentObject var play: PlayCoordinator
    let target: PlayTarget

    var body: some View {
        ZStack {
            Color.black.opacity(0.55).ignoresSafeArea()
            VStack(spacing: 14) {
                ProgressView().tint(Theme.gold).scaleEffect(1.2)
                Text(target.title.name).font(Theme.display(22)).foregroundStyle(Theme.text).multilineTextAlignment(.center)
                if let e = target.episodeLine { Text(e).font(.subheadline).foregroundStyle(Theme.secondary) }
                Text(play.status).font(.footnote).foregroundStyle(Theme.secondary)
                Button("Cancel") { play.cancel() }.buttonStyle(.bordered).padding(.top, 4)
            }
            .padding(28)
            .frame(maxWidth: 340)
            .background(Theme.surface, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        }
    }
}

/// Every stream the add-ons offered, grouped by add-on, for choosing by hand.
struct SourcesView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.dismiss) private var dismiss
    let target: PlayTarget

    var body: some View {
        NavigationStack {
            List {
                if play.groups.isEmpty { Text("Asking your add-ons…").foregroundStyle(Theme.secondary) }
                ForEach(play.groups) { g in
                    Section {
                        if g.loading {
                            HStack { ProgressView(); Text("Loading…").foregroundStyle(Theme.secondary) }
                        } else if let e = g.error, g.streams.isEmpty {
                            Text(e).foregroundStyle(Theme.secondary)
                        } else if g.streams.isEmpty {
                            Text("Nothing found").foregroundStyle(Theme.secondary)
                        }
                        ForEach(g.streams.filter { !$0.isAction && $0.ytId == nil && $0.externalUrl == nil }) { s in
                            Button { play.choose(s, target: target, app: app) } label: { SourceRow(stream: s, cached: s.infoHash.map { play.cached?.contains($0) == true } ?? false) }
                        }
                    } header: { Text(g.addonName) }
                }
            }
            .navigationTitle(target.episode?.label ?? target.title.name)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { play.cancel(); dismiss() } } }
        }
    }
}

struct SourceRow: View {
    let stream: AddonStream
    let cached: Bool

    var body: some View {
        let info = stream.info
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                if let d = info.debrid { Text(StreamInfo.debridName(d) ?? d).font(.caption.weight(.bold)).foregroundStyle(Theme.gold) }
                if info.cached || cached { Text("⚡ Ready").font(.caption.weight(.semibold)).foregroundStyle(.green) }
                if stream.infoHash != nil && !cached { Text("Torrent").font(.caption).foregroundStyle(Theme.secondary) }
                Spacer()
            }
            Text(info.badges.joined(separator: " · ")).font(.subheadline.weight(.medium)).foregroundStyle(Theme.text)
            if let d = stream.description ?? stream.filename {
                Text(d.replacingOccurrences(of: "\n", with: " ")).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
            }
        }
        .padding(.vertical, 4)
    }
}
