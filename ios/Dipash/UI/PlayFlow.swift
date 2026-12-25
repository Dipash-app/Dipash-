import SwiftUI

/// What the user asked to watch.
struct PlayTarget: Identifiable, Hashable {
    let id = UUID()
    let title: Title
    let episode: Episode?
    /// The id add-ons are asked for: "tt123" or "tt123:1:2".
    var videoId: String { episode?.id ?? title.id }
    /// The show an episode belongs to, for `BingeMatch`; nil for films.
    var showId: String? { episode == nil ? nil : title.id }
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
    /// Request headers the add-on asked for (Referer, User-Agent…); the player must send them.
    var headers: [String: String] = [:]
    /// Where the wait went before the player opened (finding a stream, getting the link); the player adds its part.
    var timing = StartTiming()
    /// One-tap Play: move on to the next source if no picture appears in time (`StartWatchdog`).
    var watchdog = false
    /// A line shown as the video opens (why the app moved to this source).
    var note: String? = nil
    /// The length a saved moment knew (0: unknown), for telling an add-on's short "not available" clip from the film.
    var expectDurationMs: Int64 = 0
    /// Playback info's "Chosen": who picked this stream and why (Android Playable.why).
    var why: String? = nil
}

/// One-tap Play: asks every stream add-on at once, takes the ideal stream the moment it arrives (TorBox 1080p
/// ready now), otherwise the best after a short wait; when nothing fits the rules, the source list opens.
@MainActor
final class PlayCoordinator: ObservableObject {
    @Published var finding: PlayTarget? { didSet { if finding == nil { showProgress = false } } }
    /// One-tap shows nothing while it finds a stream (the Play button spins). Only slow cases show a small bar:
    /// a torrent the service is still downloading, or a link being replaced.
    @Published var showProgress = false
    @Published var status = ""
    @Published var groups: [AddonStreams] = []
    @Published var sourcesFor: PlayTarget?
    @Published var playing: PlayerItem? {
        didSet {
            // Binge match: remember the release of the episode that started, for the next one.
            guard let p = playing, let show = p.target.showId, let s = p.stream else { return }
            binge[show] = BingeMatch.like(s)
        }
    }
    /// The release last played per show, while the app runs (`BingeMatch`).
    private var binge: [String: BingeMatch.Like] = [:]
    func like(_ t: PlayTarget) -> BingeMatch.Like? { t.showId.flatMap { binge[$0] } }
    @Published var cached: Set<String>? = nil
    /// A line at the top of the source list saying why it opened (one-tap found nothing, a source stopped working).
    @Published var listNotice: String?

    private var task: Task<Void, Never>?

    /// Plays from an exact place (a saved moment), finding a fresh stream as usual.
    func play(_ target: PlayTarget, app: AppModel, startMs: Int64) {
        resumeAt.set(target.key, startMs)
        play(target, app: app)
    }

    func play(_ target: PlayTarget, app: AppModel) {
        // Downloaded: play the file on this device at once (works with no internet). "All sources" still streams.
        if let file = app.downloads.localFile(target.key) {
            sameFile[target.key] = nil
            cancel()
            let d = app.downloads.item(target.key)
            var item = PlayerItem(target: target, url: file, line: ["Downloaded", d?.line].compactMap { $0 }.joined(separator: " · "),
                                  startMs: resumeAt.take(target.key) ?? app.resumeMs(target.key))
            item.timing.offline = true
            playing = item
            return
        }
        // One-tap Play off in Settings: always choose by hand.
        if !app.settings.oneTap { sameFile[target.key] = nil; showSources(target, app: app); return }
        cancel()
        finding = target
        status = ""
        task = Task { await run(target, app: app, pick: true) }
    }

    /// Download: the stream one-tap would pick among the debrid ones (same size limit and order). With none, the
    /// source list opens so one can be chosen there (long-press a source → Download).
    @Published var downloadingFor: String?

    func download(_ target: PlayTarget, app: AppModel) {
        if let existing = app.downloads.item(target.key) {
            app.alert = existing.state == .done ? "Already downloaded. It's in Library → Downloads." : "Already in Library → Downloads."
            return
        }
        guard app.torrentService != nil || app.connectedDebrid.count > 0 else {
            app.alert = DownloadCheck.needsDebrid.message
            return
        }
        guard let l = lookup(for: target, app: app, fresh: false) else {
            app.alert = "No add-on has streams for this. Add one in Settings → Add-ons."
            return
        }
        downloadingFor = target.key
        Task {
            let began = Date()
            while !l.done && Date().timeIntervalSince(began) < longestWait {
                try? await Task.sleep(nanoseconds: 200_000_000)
            }
            downloadingFor = nil
            let prefs = app.pickerPrefs(for: target)
            if let c = Downloads.pick(StreamMatch.screen(l.groups, StreamMatch.expected(title: target.title, episode: target.episode != nil)), cached: l.cached, debridConnected: app.torrentService != nil,
                                      torrentService: app.torrentService?.id, prefs: prefs) {
                if let why = app.downloads.add(c.stream, target: target) { app.alert = why }
                else { app.alert = "Downloading \(target.episode.map { "\(target.title.name) · \($0.label)" } ?? target.title.name) (\(StreamPicker.describe(c.info, addonName: c.stream.addonName))). It's in Library → Downloads." }
            } else {
                listNotice = "No debrid source fits the download rules. Long-press a TorBox, Real-Debrid, AllDebrid or Premiumize source and choose Download."
                groups = l.groups
                cached = l.cached
                sourcesFor = target
            }
        }
    }

    func showSources(_ target: PlayTarget, app: AppModel) {
        cancel()
        listNotice = nil
        sourcesFor = target
        task = Task { await run(target, app: app, pick: false) }
    }

    /// A link or file from the Watch tab: straight to the player.
    /// `headers`: logins for the user's own servers (Jellyfin/Emby/Plex tokens, WebDAV Basic auth), sent by the player.
    /// `startMs`: a start already chosen (a server's resume point); otherwise this device's own place.
    func playLocal(key: String, name: String, url: URL, origin: String, app: AppModel, headers: [String: String] = [:], startMs: Int64? = nil) {
        cancel()
        let t = PlayTarget(title: Title(id: key, type: .movie, name: name), episode: nil)
        var item = PlayerItem(target: t, url: url, line: origin, startMs: startMs ?? app.resumeMs(key), securityScoped: key.hasPrefix("file:"))
        item.headers = headers
        playing = item
    }

    /// Sources that failed for each video, so a retry never picks them again.
    private var failedSources: [String: Set<String>] = [:]
    private var resumeAt = ResumePoint()
    /// A saved moment's file (release name), per video: one-tap first waits up to 8 s for an add-on to list it.
    private var sameFile: [String: String] = [:]
    private let sameFileWait: TimeInterval = 8

    /// The link stopped working or was refused. First a fresh link for the same source (add-ons are asked again,
    /// torrents resolved again); if that fails too, the next good source plays by itself; else the list opens.
    func relink(_ item: PlayerItem, positionMs: Int64, app: AppModel) {
        guard let last = item.stream else { return }
        let target = item.target
        let key = StreamPicker.sourceKey(last)
        let secondTry = failedSources[target.key]?.contains(key) == true
        failedSources[target.key, default: []].insert(key)
        // The followed address expired or was refused: the add-on's link is followed again on the retry.
        let wasFollowed = last.url.map { resolved.removeValue(forKey: $0) != nil } ?? false
        resumeAt.set(target.key, positionMs)
        playing = nil
        cancel()
        finding = target
        showProgress = true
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
               again.url == nil || again.url != last.url || wasFollowed {
                await start(again, info: again.info, target: target, app: app)
                return
            }
            let failed = failedSources[target.key] ?? []
            let left = fresh.map { g -> AddonStreams in var c = g; c.streams = g.streams.filter { !failed.contains(StreamPicker.sourceKey($0)) }; return c }
            if let tb = app.cacheService {
                let hashes = left.flatMap { $0.streams }.compactMap { $0.infoHash }
                if !hashes.isEmpty, let c = await tb.cachedHashes(hashes) { cached = (cached ?? []).union(c) }
            }
            if let c = StreamPicker.best(StreamMatch.screen(left, StreamMatch.expected(title: target.title, episode: target.episode != nil)), cached: cached, debridConnected: app.torrentService != nil, torrentService: app.torrentService?.id, prefs: app.pickerPrefs(for: target), like: like(target)) {
                status = "\(last.addonName) couldn't serve that file · trying \(StreamPicker.describe(c.info, addonName: c.stream.addonName))"
                await start(c.stream, info: c.info, target: target, app: app)
            } else {
                finding = nil
                listNotice = "That source stopped working and no other good one was found. Pick a stream to carry on."
                sourcesFor = target
            }
        }
    }

    /// `StartWatchdog`: one-tap Play's stream showed no picture in time. That source is set aside for this video and
    /// the next best one plays, once (the stream it moves to has no watchdog). With nothing else, the list opens.
    /// `clip`: the add-on sent a short "not available" clip instead of the video (Android 2.13.2); the saved place stays.
    func slowStart(_ item: PlayerItem, app: AppModel, clip: Bool = false) {
        guard let last = item.stream else { return }
        let target = item.target
        failedSources[target.key, default: []].insert(StreamPicker.sourceKey(last))
        if let u = last.url { resolved.removeValue(forKey: u) }
        playing = nil
        cancel()
        finding = target
        showProgress = true
        task = Task {
            try? await Task.sleep(nanoseconds: 400_000_000)
            let failed = failedSources[target.key] ?? []
            let left = groups.map { g -> AddonStreams in var c = g; c.streams = g.streams.filter { !failed.contains(StreamPicker.sourceKey($0)) }; return c }
            let match = StreamMatch.expected(title: target.title, episode: target.episode != nil)
            if let c = StreamPicker.best(StreamMatch.screen(left, match), cached: cached, debridConnected: app.torrentService != nil, torrentService: app.torrentService?.id, prefs: app.pickerPrefs(for: target), like: like(target)) {
                let next = StreamPicker.describe(c.info, addonName: c.stream.addonName)
                let note = clip ? StartWatchdog.placeholderNote(addon: last.addonName, next: next) : StartWatchdog.note(addon: last.addonName, next: next)
                status = note
                await start(c.stream, info: c.info, target: target, app: app, note: note)
            } else {
                finding = nil
                listNotice = "\(last.addonName) " + (clip ? "sent a short \"not available\" clip" : "took too long to start") + " and no other good one was found. Pick a stream."
                sourcesFor = target
            }
        }
    }

    /// Player → Tools → Choose another source: keeps the position, closes the player and opens this title's source
    /// list; the stream picked there starts where the film was (Android's openSources).
    func chooseAnotherSource(_ item: PlayerItem, positionMs: Int64, app: AppModel) {
        let target = item.target
        if positionMs > 0 { resumeAt.set(target.key, positionMs) }
        playing = nil
        Task {
            // The player's cover closes first, then the list opens.
            try? await Task.sleep(nanoseconds: 600_000_000)
            guard playing == nil else { return }
            listNotice = nil
            sourcesFor = target
            task?.cancel()
            task = Task { await run(target, app: app, pick: false, keepGroups: true) }
        }
    }

    // ---------- Smaller file (Android LighterFile) ----------

    /// Files that failed to start after a switch, per video: never offered again.
    private var refusedLighter: [String: Set<String>] = [:]

    func refuseLighter(_ target: PlayTarget, _ s: AddonStream) { refusedLighter[target.key, default: []].insert(StreamPicker.sourceKey(s)) }

    /// Lighter ready files of the same title than `current`, worked out from the add-ons' latest answers for this video
    /// (no new request). Empty when there is nothing to offer.
    func lighterOptions(_ target: PlayTarget, current: AddonStream, app: AppModel) -> [LighterFile.Option] {
        let id = "\(target.title.type.rawValue):\(target.videoId)"
        guard let l = lookups[id] else { return [] }
        let ready = LighterFile.ready(l.groups, match: StreamMatch.expected(title: target.title, episode: target.episode != nil), cached: l.cached ?? cached,
                                      debridConnected: app.torrentService != nil, torrentService: app.torrentService?.id, prefs: app.pickerPrefs(for: target))
        return LighterFile.options(current, ready: ready, refused: refusedLighter[target.key] ?? [])
    }

    /// The playable address for a stream chosen in the player (Smaller file): an add-on's link followed to the file, a
    /// prepared link, or the torrent resolved by the debrid service. Throws with a reason when it can't.
    func link(for s: AddonStream, target: PlayTarget, app: AppModel) async throws -> URL {
        if let u = s.url, let url = URL(string: u) { return await playableURL(for: s, url).0 }
        guard let hash = s.infoHash else { throw DipashError.message("This source has no link") }
        if let url = preparedLink(hash, s.fileIdx, target.videoId) { return url }
        let info = s.info
        var service: DebridService? = info.debrid.flatMap { app.service(for: $0) }
        if service == nil {
            if cached?.contains(hash) == true || lookups.values.contains(where: { $0.cached?.contains(hash) == true }), let c = app.cacheService { service = c }
            else { service = app.torrentService }
        }
        guard let svc = service else { throw DipashError.message("No debrid account connected") }
        let link = try await svc.resolve(infoHash: hash, fileIdx: s.fileIdx, filename: s.filename, episode: target.episode.map { ($0.season, $0.number) },
                                         want: Self.want(target)) { _ in }
        guard let url = URL(string: link) else { throw DipashError.message("\(svc.name) returned a link Dipash can't open") }
        return url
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
        showProgress = false
    }

    // ---------- Asking the add-ons (shared by prefetch, Play and the source list) ----------

    /// The answers for one video, filled in as add-ons reply. A title page starts one when it opens, so by the time
    /// Play is tapped most answers (and the TorBox ready-now check) are already in.
    @MainActor
    final class Lookup {
        let started = Date()
        var groups: [AddonStreams]
        var cached: Set<String>?
        var pending: Int
        var checks = 0
        /// Goes up with every answer, so the screen only redraws when something changed.
        var version = 0
        var done: Bool { pending == 0 && checks == 0 }
        var anyAnswer: Bool { groups.contains { !$0.loading } }
        /// Each add-on's answer time (seconds from the start of the lookup) and whether it failed, for Playback info.
        var times: [String: (Double, Bool)] = [:]
        init(groups: [AddonStreams]) { self.groups = groups; pending = groups.count }
    }

    private var lookups: [String: Lookup] = [:]
    /// Answers stay good for ten minutes, like Android.
    private let lookupLife: TimeInterval = 600

    /// Starts asking the add-ons for a video in the background; does nothing if a fresh lookup exists.
    /// It then gets the playable link for the top two ready-to-play choices (always on, owner's choice), so Play starts
    /// at once. This can add those torrents to the TorBox/Real-Debrid account before Play is tapped; nothing plays and
    /// nothing is downloaded to the phone. Only torrents the service already has are prepared.
    func prefetch(_ target: PlayTarget, app: AppModel) {
        guard let l = lookup(for: target, app: app, fresh: false) else { return }
        prepareLinks(target, lookup: l, app: app)
    }

    /// Links made ready ahead: "hash|fileIdx" → link and when it was made. Debrid links last hours; 20 minutes is
    /// kept well inside that, and a link that is refused anyway gets a fresh one (the player's relink).
    private var prepared: [String: (url: String, at: Date)] = [:]
    private var preparingFor: [String: Date] = [:]
    private let preparedLife: TimeInterval = 20 * 60

    /// Per title and episode too: a collection or season pack listed without a file index holds several videos, and a
    /// link made for one must never play for another.
    private static func prepKey(_ hash: String, _ fileIdx: Int?, _ video: String) -> String { "\(hash.lowercased())|\(fileIdx ?? -1)|\(video)" }

    /// The film being played, for choosing its file inside a collection torrent; nil for episodes.
    static func want(_ target: PlayTarget) -> StreamMatch.Expected? {
        target.episode == nil ? StreamMatch.expected(title: target.title, episode: false) : nil
    }

    private func preparedLink(_ hash: String, _ fileIdx: Int?, _ video: String) -> URL? {
        guard let p = prepared[Self.prepKey(hash, fileIdx, video)], Date().timeIntervalSince(p.at) < preparedLife else { return nil }
        return URL(string: p.url)
    }

    /// Add-on links already followed to the file's own address (add-on link → final address, and when).
    private var resolved: [String: (url: URL, at: Date)] = [:]

    private func resolvedLink(_ addonUrl: String) -> URL? {
        guard let r = resolved[addonUrl], Date().timeIntervalSince(r.at) < preparedLife else { return nil }
        return r.url
    }

    private static let redirectSession: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.urlCache = nil
        c.timeoutIntervalForRequest = 10
        return URLSession(configuration: c)
    }()

    /// Follows an add-on's link to the file's own address, once. Debrid add-ons (Comet, AIOStreams, Torrentio…) hand
    /// out a link to their own server, which asks the debrid service and forwards the player to the file; VLC asks for
    /// the file several times while opening it (the start, the end, the start again) and went through that forwarding
    /// every time, which made the iPad take 10 s or more to start. Only the response headers are read (the request asks
    /// for one byte and is stopped at once). Any problem keeps the add-on's own link.
    static func finalURL(_ url: URL, headers: [String: String]) async -> URL {
        guard let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https" else { return url }
        var r = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 10)
        r.setValue("bytes=0-0", forHTTPHeaderField: "Range")
        for (k, v) in headers { r.setValue(v, forHTTPHeaderField: k) }
        guard let (bytes, response) = try? await redirectSession.bytes(for: r) else { return url }
        bytes.task.cancel()
        guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let final = http.url, final != url else { return url }
        return final
    }

    /// The address to give the player for an add-on link: followed ahead (Prepare links) or now.
    private func playableURL(for s: AddonStream, _ url: URL) async -> (URL, Double) {
        if let r = resolvedLink(url.absoluteString) { return (r, 0) }
        let t = Date()
        let final = await Self.finalURL(url, headers: s.headers)
        if final != url { resolved[url.absoluteString] = (final, Date()) }
        return (final, Date().timeIntervalSince(t))
    }

    private func prepareLinks(_ target: PlayTarget, lookup l: Lookup, app: AppModel) {
        guard app.torrentService != nil || app.cacheService != nil else { return }
        let id = target.key
        if let t = preparingFor[id], Date().timeIntervalSince(t) < preparedLife { return }
        preparingFor[id] = Date()
        let count = 2
        Task { [weak self] in
            // Wait for the answers the choice would use: the first choice, or everything, at most 8 s.
            let start = Date()
            let tag = app.torrentService?.id, debrid = app.torrentService != nil, prefs = app.pickerPrefs(for: target)
            let match = StreamMatch.expected(title: target.title, episode: target.episode != nil)
            let like = self?.like(target)
            while Date().timeIntervalSince(start) < 8 && !l.done {
                if l.checks == 0, StreamPicker.ideal(StreamMatch.screen(l.groups, match), cached: l.cached, debridConnected: debrid, torrentService: tag, prefs: prefs, like: like) != nil { break }
                try? await Task.sleep(nanoseconds: 200_000_000)
            }
            let picks = StreamPicker.top(count, StreamMatch.screen(l.groups, match), cached: l.cached, debridConnected: debrid, torrentService: tag, prefs: prefs, like: like)
            // Only torrents the service already has (instant): an uncached one would start a download on the service.
            for c in picks where c.instant {
                guard let self, self.playing == nil else { return }
                if let u = c.stream.url, let url = URL(string: u) {
                    // An add-on's ready-to-play link: follow it to the file's own address now (see finalURL).
                    if self.resolvedLink(u) == nil {
                        let final = await Self.finalURL(url, headers: c.stream.headers)
                        if final != url { self.resolved[u] = (final, Date()) }
                    }
                } else {
                    await self.prepare(c, target: target, app: app)
                }
            }
        }
    }

    private func prepare(_ c: StreamPicker.Choice, target: PlayTarget, app: AppModel) async {
        guard let hash = c.stream.infoHash, preparedLink(hash, c.stream.fileIdx, target.videoId) == nil else { return }
        // Same service choice as Play: the add-on's tag, else the one that reported it ready, else the torrent service.
        guard let svc = c.info.debrid.flatMap({ app.service(for: $0) }) ?? (c.instant ? app.cacheService : nil) ?? app.torrentService else { return }
        guard let link = try? await svc.resolve(infoHash: hash, fileIdx: c.stream.fileIdx, filename: c.stream.filename,
                                                episode: target.episode.map { ($0.season, $0.number) }, want: Self.want(target), progress: { _ in }) else { return }
        prepared = prepared.filter { Date().timeIntervalSince($0.value.at) < preparedLife }
        prepared[Self.prepKey(hash, c.stream.fileIdx, target.videoId)] = (link, Date())
    }

    private func lookup(for target: PlayTarget, app: AppModel, fresh: Bool) -> Lookup? {
        let id = "\(target.title.type.rawValue):\(target.videoId)"
        if !fresh, let l = lookups[id], Date().timeIntervalSince(l.started) < lookupLife { return l }
        let addons = app.streamAddons(type: target.title.type, videoId: target.videoId)
        guard !addons.isEmpty else { return nil }
        let l = Lookup(groups: addons.map { AddonStreams(addonUrl: $0.url, addonName: $0.manifest.name, loading: true) })
        lookups = lookups.filter { Date().timeIntervalSince($0.value.started) < lookupLife }
        lookups[id] = l
        let tb = app.cacheService
        let type = target.title.type, videoId = target.videoId
        for a in addons {
            Task { [weak l] in
                let r = await Addons.streams(from: a, type: type, videoId: videoId)
                guard let l else { return }
                if let i = l.groups.firstIndex(where: { $0.addonUrl == r.addonUrl }) { l.groups[i] = r }
                l.times[r.addonName] = (Date().timeIntervalSince(l.started), r.error != nil)
                l.pending -= 1
                l.version += 1
                // The ready-now check runs beside the other add-ons, never in their way.
                let hashes = r.streams.compactMap { $0.infoHash }
                if let tb, !hashes.isEmpty {
                    l.checks += 1
                    let c = await tb.cachedHashes(hashes)
                    if let c { l.cached = (l.cached ?? []).union(c) }
                    l.checks -= 1
                    l.version += 1
                }
            }
        }
        return l
    }

    /// After the tap: take the first-choice stream the moment it is known; otherwise the best one 1.5 s after the
    /// tap (most answers are in by then thanks to prefetch); with nothing usable yet, keep waiting up to 25 s.
    private let settleAfterTap: TimeInterval = 1.5
    private let longestWait: TimeInterval = 25

    /// `keepGroups`: opened from the player (Choose another source): the answers already in are shown at once (a fresh
    /// ten-minute-old lookup is reused rather than asking every add-on again).
    private func run(_ target: PlayTarget, app: AppModel, pick: Bool, keepGroups: Bool = false) async {
        CrashLog.note("Finding sources for \(target.key) (\(pick ? "one-tap" : "list"))")
        // A hand-picked list always asks again, so it shows what the add-ons have right now.
        guard let l = lookup(for: target, app: app, fresh: !pick && !keepGroups) else {
            // The list explains it and offers Manage add-ons.
            finding = nil
            groups = []
            listNotice = nil
            sourcesFor = target
            return
        }
        let tapped = Date()
        let torrentTag = app.torrentService?.id
        let debrid = app.torrentService != nil
        let prefs = app.pickerPrefs(for: target)
        let match = StreamMatch.expected(title: target.title, episode: target.episode != nil)
        let like = self.like(target)
        var chosen: StreamPicker.Choice?
        var seen = -1
        // A saved moment: the very file it was saved in, when an add-on still lists it (waits for all add-ons, up to 8 s).
        if pick, let saved = sameFile.removeValue(forKey: target.key) {
            while !Task.isCancelled {
                if l.version != seen { seen = l.version; groups = l.groups; cached = l.cached }
                if let s = MomentFile.find(l.groups, saved) {
                    var timing = StartTiming()
                    timing.streams = Date().timeIntervalSince(tapped)
                    timing.addons = StartTiming.sortedAddons(l.times)
                    await start(s, info: s.info, target: target, app: app, timing: timing, watchdog: true, note: "The same file as your saved scene")
                    return
                }
                if l.done || Date().timeIntervalSince(tapped) >= sameFileWait { break }
                try? await Task.sleep(nanoseconds: 100_000_000)
            }
            seen = -1
        }
        while !Task.isCancelled {
            if l.version != seen { seen = l.version; groups = l.groups; cached = l.cached }
            if pick {
                if let c = StreamPicker.ideal(StreamMatch.screen(l.groups, match), cached: l.cached, debridConnected: debrid, torrentService: torrentTag, prefs: prefs, like: like) {
                    chosen = c; break
                }
                let waited = Date().timeIntervalSince(tapped)
                // As on Android: 1.5 s after the tap, even if the cache check hasn't answered (it waited up to 3 s).
                if waited >= settleAfterTap,
                   let c = StreamPicker.best(StreamMatch.screen(l.groups, match), cached: l.cached, debridConnected: debrid, torrentService: torrentTag, prefs: prefs, like: like) {
                    chosen = c; break
                }
                if waited >= longestWait { break }
            }
            if l.done { break }
            try? await Task.sleep(nanoseconds: 100_000_000)
        }
        groups = l.groups
        cached = l.cached
        guard !Task.isCancelled, pick else { return }
        if chosen == nil {
            // Anything still loading counts as finished for the choice.
            groups = groups.map { var g = $0; if g.loading { g.loading = false; g.error = g.error ?? "Too slow" }; return g }
            chosen = StreamPicker.best(StreamMatch.screen(groups, match), cached: cached, debridConnected: debrid, torrentService: torrentTag, prefs: prefs, like: like)
        }
        guard let c = chosen else {
            finding = nil
            listNotice = StreamList.whyNothing(groups, debridConnected: debrid, match: match, prefs: prefs)
            sourcesFor = target
            return
        }
        var timing = StartTiming()
        timing.streams = Date().timeIntervalSince(tapped)
        timing.addons = StartTiming.sortedAddons(l.times)
        await start(c.stream, info: c.info, target: target, app: app, timing: timing, watchdog: true)
    }

    /// Plays one stream: a direct link at once, a torrent through the debrid service first.
    func start(_ s: AddonStream, info: StreamInfo, target: PlayTarget, app: AppModel, timing: StartTiming = StartTiming(), watchdog: Bool = false, note: String? = nil, byHand: Bool = false) async {
        if let note { status = note }
        let why = StreamPicker.why(s, oneTap: !byHand)
        let line = StreamPicker.describe(info, addonName: s.addonName)
        CrashLog.note("Starting \(line) for \(target.key)")
        let resume = app.resumeMs(target.key)
        if let u = s.url, let url = URL(string: u) {
            finding = target; sourcesFor = nil
            let (final, took) = await playableURL(for: s, url)
            guard !Task.isCancelled else { return }
            finding = nil
            var item = PlayerItem(target: target, url: final, line: line, startMs: resumeAt.take(target.key) ?? resume, stream: s)
            item.headers = s.headers
            item.timing = timing
            item.watchdog = watchdog
            item.note = note
            item.why = why
            item.timing.link = took
            playing = item
            return
        }
        guard let hash = s.infoHash else {
            finding = nil
            app.alert = "This source can't be played in Dipash."
            return
        }
        // Made ready while the page was open (Prepare links): play at once.
        if let url = preparedLink(hash, s.fileIdx, target.videoId) {
            finding = nil; sourcesFor = nil
            var item = PlayerItem(target: target, url: url, line: line, startMs: resumeAt.take(target.key) ?? resume, stream: s)
            item.timing = timing
            item.watchdog = watchdog
            item.note = note
            item.why = why
            item.timing.link = 0
            playing = item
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
        let linkStart = Date()
        do {
            let link = try await svc.resolve(infoHash: hash, fileIdx: s.fileIdx, filename: s.filename, episode: target.episode.map { ($0.season, $0.number) }, want: Self.want(target)) { p in
                Task { @MainActor in
                    switch p {
                    case .adding: self.status = "\(svc.name): adding…"
                    case .downloading(let state, let pct): self.status = "\(svc.name): \(state) \(pct)%"; self.showProgress = true
                    }
                }
            }
            guard !Task.isCancelled, let url = URL(string: link) else { return }
            finding = nil
            var item = PlayerItem(target: target, url: url, line: line, startMs: resumeAt.take(target.key) ?? resume, stream: s)
            item.timing = timing
            item.watchdog = watchdog
            item.note = note
            item.why = why
            item.timing.link = Date().timeIntervalSince(linkStart)
            playing = item
        } catch {
            finding = nil
            // Like Android: say why, and open the list so another stream can be picked.
            if !(error is CancellationError) {
                listNotice = "Couldn't start it: \(error.localizedDescription) Pick a stream."
                sourcesFor = target
            }
        }
    }

    /// The source list resolved a stream itself (it stays open, with a spinner on the row): hand it to the player.
    func playFromList(_ s: AddonStream, info: StreamInfo, target: PlayTarget, url: URL, app: AppModel) {
        task?.cancel()
        finding = nil
        sourcesFor = nil
        var item = PlayerItem(target: target, url: url, line: StreamPicker.describe(info, addonName: s.addonName),
                              startMs: resumeAt.take(target.key) ?? app.resumeMs(target.key), stream: s)
        item.why = StreamPicker.why(s, oneTap: false)
        playing = item
    }

    /// The same link again from `atMs` in a fresh player (settings that VLC only reads when a player opens).
    func reopen(_ item: PlayerItem, atMs: Int64, note: String?) {
        var again = PlayerItem(target: item.target, url: item.url, line: item.line, startMs: max(0, atMs), securityScoped: item.securityScoped,
                               stream: item.stream, headers: item.headers)
        again.timing = item.timing
        again.note = note
        again.why = item.why
        playing = again
    }

    func choose(_ s: AddonStream, target: PlayTarget, app: AppModel) {
        task?.cancel()
        task = Task { await start(s, info: s.info, target: target, app: app, byHand: true) }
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

/// A small bar at the bottom, only for slow cases (a torrent still downloading, a link being replaced).
struct FindingOverlay: View {
    @EnvironmentObject var play: PlayCoordinator
    let target: PlayTarget

    var body: some View {
        VStack {
            Spacer()
            HStack(spacing: 12) {
                ProgressView().tint(Theme.gold)
                VStack(alignment: .leading, spacing: 2) {
                    Text(target.title.name).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(1)
                    if !play.status.isEmpty { Text(play.status).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
                }
                Spacer(minLength: 8)
                Button { play.cancel() } label: { Image(systemName: "xmark").font(.subheadline.weight(.bold)).padding(8) }
                    .foregroundStyle(Theme.secondary)
                    .accessibilityLabel("Cancel")
            }
            .padding(.horizontal, 16).padding(.vertical, 12)
            .background(Theme.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .padding(.horizontal, 16).padding(.bottom, 70)
            .frame(maxWidth: 520)
        }
        .transition(.move(edge: .bottom).combined(with: .opacity))
    }
}

// The source list (SourcesView) lives in UI/SourcesList.swift.

extension PlayCoordinator {
    /// A saved moment (Library → Moments, Home → Your scenes): films and episodes from add-ons find a fresh stream
    /// and start at the moment; a saved link plays directly; a file from this device can't be reopened from here.
    func play(moment: Moment, app: AppModel, at ms: Int64? = nil) {
        let start = ms ?? moment.positionMs
        if let imdb = moment.imdbId {
            let ep = moment.episode
            // The year (when the moment kept it) helps one-tap avoid a sequel or remake; the release aims for the same file.
            let t = Title(id: imdb, type: ep == nil ? .movie : .series, name: moment.displayName,
                          poster: "https://images.metahub.space/poster/medium/\(imdb)/img",
                          background: "https://images.metahub.space/background/medium/\(imdb)/img",
                          year: moment.year.isEmpty ? nil : moment.year)
            let e = ep.map { Episode(id: moment.key, season: $0.0, number: $0.1, name: moment.episodeLine ?? "Episode \($0.1)") }
            let target = PlayTarget(title: t, episode: e)
            if !moment.release.isEmpty { sameFile[target.key] = moment.release } else { sameFile[target.key] = nil }
            play(target, app: app, startMs: start)
        } else if let u = URL(string: moment.uri), !moment.uri.isEmpty {
            let t = Title(id: moment.key, type: .movie, name: moment.displayName)
            playing = PlayerItem(target: PlayTarget(title: t, episode: nil), url: u, line: moment.origin, startMs: start)
        } else {
            app.alert = "This moment came from a file on this device, which can't be opened again from here. Open the file from the Watch tab."
        }
    }
}
