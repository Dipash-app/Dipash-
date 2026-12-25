import Foundation

/// The rules behind the source list (Android feature/streams/Streams.kt): order, headings, chips and notices.
enum StreamList {
    /// What tapping a stream does.
    enum Tap: Equatable {
        /// A direct link: straight to the player.
        case play
        /// A torrent: through the debrid service first.
        case resolve
        /// YouTube or a web page: opens outside Dipash.
        case open(URL)
        /// An add-on action ("Sync library"): opened in the background, then the list refreshes.
        case action
        case unsupported
    }

    /// One filter chip: an add-on and how many streams it offered.
    struct Chip: Hashable { let name: String; let count: Int }

    static func tap(_ s: AddonStream) -> Tap {
        if s.isAction { return .action }
        if s.url != nil { return .play }
        if s.infoHash != nil { return .resolve }
        if let y = s.ytId, let u = URL(string: "https://www.youtube.com/watch?v=\(HTTP.enc(y))") { return .open(u) }
        if let e = s.externalUrl, let u = URL(string: e), ["http", "https"].contains(u.scheme?.lowercased() ?? "") { return .open(u) }
        return .unsupported
    }

    /// An add-on's streams without action entries, in preferred-language order (stable within equal ranks), then the
    /// stream filters' words put first ahead (Android `orderedStreams`).
    static func ordered(_ streams: [AddonStream], languages: [String], filter: StreamFilter = StreamFilter(), title: String? = nil) -> [AddonStream] {
        var list = streams.filter { !$0.isAction }
        if !languages.isEmpty {
            list = list.enumerated()
                .map { (rank: $0.element.info.languageRank(languages), index: $0.offset, stream: $0.element) }
                .sorted { ($0.rank, $0.index) < ($1.rank, $1.index) }
                .map { $0.stream }
        }
        guard filter.preferCount > 0 else { return list }
        return list.enumerated()
            .map { (rank: filter.preferRank($0.element, title: title), index: $0.offset, stream: $0.element) }
            .sorted { ($0.rank, $0.index) < ($1.rank, $1.index) }
            .map { $0.stream }
    }

    /// "3 sources hidden by your filters", that they hide every source, or that the hidden ones are shown.
    static func filteredLine(hidden: Int, all: Bool, showing: Bool) -> String {
        let what = hidden == 1 ? "source" : "sources"
        if showing { return "Showing \(hidden) \(what) your filters hide" }
        if all { return "Your stream filters hide every source found (\(hidden)). Change them in Settings → Streaming, or show them here." }
        return "\(hidden) \(what) hidden by your filters"
    }

    /// The stream filters hide every playable source found (`shown` is what they leave), once no add-on is still
    /// searching: the source list then says so plainly instead of "N sources hidden".
    static func filtersHideAll(shown: [AddonStreams], all: [AddonStreams]) -> Bool {
        !shown.contains { g in g.streams.contains { !$0.isAction } } && !all.contains { $0.loading }
    }

    /// Action entries of an add-on ("Sync library"), shown as buttons above its streams.
    static func actions(_ streams: [AddonStream]) -> [AddonStream] { streams.filter { $0.isAction } }

    /// Filter chips: one per add-on, with its stream count (actions not counted).
    static func chips(_ groups: [AddonStreams]) -> [Chip] {
        var seen = Set<String>()
        return groups.compactMap { g in
            guard seen.insert(g.addonName).inserted else { return nil }
            let count = groups.filter { $0.addonName == g.addonName }.reduce(0) { $0 + $1.streams.filter { !$0.isAction }.count }
            return Chip(name: g.addonName, count: count)
        }
    }

    static func chipLabel(_ name: String, _ count: Int) -> String { count > 0 ? "\(name)  \(count)" : name }

    /// Torrents are listed but no debrid account is connected.
    static func needsDebrid(_ groups: [AddonStreams], debridConnected: Bool) -> Bool {
        !debridConnected && groups.contains { g in g.streams.contains { $0.url == nil && $0.infoHash != nil } }
    }

    /// "1080p · TorBox ⚡ Instant", "· not cached", "Torrent · needs a debrid account", "YouTube", "Opens in browser".
    /// `debridName` plays untagged torrents; `cacheName` is the service the ⚡ check asked (it plays cached ones).
    static func heading(_ s: AddonStream, info: StreamInfo, debridName: String?, cacheName: String?, cached: Set<String>?) -> String {
        var via: String?
        if s.url != nil, let tag = info.debrid {
            via = (StreamInfo.debridName(tag) ?? tag) + (info.cached ? " ⚡ Instant" : "")
        } else if let h = s.infoHash, let d = debridName {
            if let c = cached, let cn = cacheName, c.contains(h) { via = "\(cn) ⚡ Instant" }
            else if cached != nil, cacheName == d { via = "\(d) · not cached" }
            else { via = d }
        } else if s.infoHash != nil {
            via = "Torrent · needs a debrid account"
        } else if s.ytId != nil {
            via = "YouTube"
        } else if s.externalUrl != nil {
            via = "Opens in browser"
        }
        let parts = [info.resolution, via].compactMap { $0 }
        return parts.isEmpty ? s.label : parts.joined(separator: " · ")
    }

    /// The text under the heading: the description, else the name on one line.
    static func details(_ s: AddonStream) -> String? {
        if let d = s.description?.trimmingCharacters(in: .whitespacesAndNewlines), !d.isEmpty { return d }
        return s.name.map { $0.replacingOccurrences(of: "\n", with: " ") }.flatMap { $0.isEmpty ? nil : $0 }
    }

    /// "Sync library" from an action entry's first description line, else its name.
    static func actionLabel(_ s: AddonStream) -> String {
        let first = (s.description ?? "").split(separator: "\n").first.map { String($0).trimmingCharacters(in: .whitespaces) } ?? ""
        var l = first
        while let c = l.last, c == "." || c == "…" { l.removeLast() }
        if !l.isEmpty { return l }
        return s.label.isEmpty ? "Syncing" : s.label
    }

    /// Why one-tap Play found nothing to start, for the line at the top of the list (Android `autoPlay` `why`).
    static func whyNothing(_ groups: [AddonStreams], debridConnected: Bool, hasStreamAddons: Bool = true, match: StreamMatch.Expected? = nil, prefs: StreamPicker.Prefs? = nil) -> String? {
        guard hasStreamAddons else { return nil }
        if groups.allSatisfy({ $0.streams.filter { !$0.isAction }.isEmpty }) { return "No streams were found for this title." }
        if let match, StreamMatch.onlyOtherTitles(groups, match) {
            return "Every file found looks like another title (marked “Probably another title”), so nothing played. Pick one only if you're sure."
        }
        if !debridConnected && groups.contains(where: { g in g.streams.contains { $0.infoHash != nil } }) {
            return "These streams need a debrid account. Connect one in Settings → Streaming."
        }
        // The filters hide every file of the right title (Android 2.13.14).
        if let match, let prefs, !prefs.filter.isEmpty {
            func playable(_ s: AddonStream) -> Bool {
                if s.isAction || s.ytId != nil || s.externalUrl != nil { return false }
                let source = s.info.source
                return source != "CAM" && source != "TS"
            }
            let files: [AddonStream] = StreamMatch.screen(groups, match).flatMap { $0.streams }.filter(playable)
            if !files.isEmpty, files.allSatisfy({ prefs.filter.hides($0, title: prefs.title) != nil }) {
                return "Your stream filters hide every file for this \(match.movie ? "film" : "episode"), so nothing played. Show them below, or change them in Settings → Streaming."
            }
        }
        // The right title's files are all over 10 GB, 4K or REMUX (one-tap's limits): say so rather than play a doubtful
        // file (Android: Chamber of Secrets had only 4K REMUX files, and a smaller Sorcerer's Stone file played).
        if let match, let prefs {
            func playable(_ s: AddonStream) -> Bool {
                if s.isAction || s.ytId != nil || s.externalUrl != nil { return false }
                let source = s.info.source
                return source != "CAM" && source != "TS"
            }
            let files: [AddonStream] = StreamMatch.screen(groups, match).flatMap { $0.streams }.filter(playable)
            if !files.isEmpty, !files.contains(where: { StreamPicker.rank($0.info, service: $0.info.debrid, maxGb: prefs.maxGb, prefs: prefs) != nil }),
               files.contains(where: { StreamPicker.rank($0.info, service: $0.info.debrid, prefs: prefs, ignoreLimits: true) != nil }) {
                return "Only large files found for this \(match.movie ? "film" : "episode") (over 10 GB, 4K or REMUX), so nothing played. Pick one below."
            }
        }
        return "No TorBox or Real-Debrid stream in 1080p or 720p under 10 GB. Pick one from the list."
    }
}

extension StreamList {
    /// Opens an action entry's address (it performs e.g. a library sync) without downloading anything (Android `triggerAction`).
    static func triggerAction(_ url: String) async throws {
        guard let u = URL(string: url) else { throw DipashError.message("Bad address") }
        _ = try await HTTP.send(u, headers: ["Range": "bytes=0-0"], timeout: 20, noCache: true)
    }

    /// When each add-on's library sync last ran: at most every half hour per add-on, like Android.
    final class SyncLog: @unchecked Sendable {
        static let shared = SyncLog()
        static let every: TimeInterval = 30 * 60
        private var last: [String: Date] = [:]
        private let lock = NSLock()

        /// True (and noted as run now) when the add-on's sync hasn't run in the last half hour.
        func claim(_ addon: String, now: Date = Date()) -> Bool {
            lock.lock(); defer { lock.unlock() }
            if let l = last[addon], now.timeIntervalSince(l) < SyncLog.every { return false }
            last[addon] = now
            return true
        }
    }
}
