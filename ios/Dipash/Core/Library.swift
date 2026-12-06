import Foundation

/// Where the user stopped in one video. `key` is the IMDb id, or "tt…:season:episode" for episodes.
struct Progress: Codable, Hashable, Identifiable {
    var key: String
    var title: Title
    var episodeLine: String?
    var positionMs: Int64
    var durationMs: Int64
    var finished: Bool
    var updatedAt: Date
    var id: String { key }
    var fraction: Double { durationMs > 0 ? min(1, max(0, Double(positionMs) / Double(durationMs))) : 0 }
}

/// A video opened from the Watch tab: a link, or a file from the Files app (kept as a bookmark).
struct RecentVideo: Codable, Hashable, Identifiable {
    var key: String
    var name: String
    var origin: String          // "Link" or "File"
    var url: String?
    var bookmark: Data?
    var positionMs: Int64 = 0
    var durationMs: Int64 = 0
    var updatedAt: Date
    /// Cover picture for videos from the user's own servers and channel logos (Watch tab); nil for files and links.
    var poster: String? = nil
    var id: String { key }
    var fraction: Double { durationMs > 0 ? min(1, max(0, Double(positionMs) / Double(durationMs))) : 0 }
}

/// Watchlist and watch progress, kept as one small JSON file on the phone.
final class LibraryData: Codable {
    var watchlist: [Title] = []
    var progress: [String: Progress] = [:]
    var recent: [RecentVideo] = []
    /// When each title last went on or off the watchlist, so the newest change wins between devices.
    var watchlistAt: [String: Date] = [:]
    var favourites: [Title] = []

    init() {}

    enum CodingKeys: String, CodingKey { case watchlist, progress, recent, watchlistAt, favourites }

    required init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        watchlist = (try? c.decodeIfPresent([Title].self, forKey: .watchlist)) ?? []
        progress = (try? c.decodeIfPresent([String: Progress].self, forKey: .progress)) ?? [:]
        recent = (try? c.decodeIfPresent([RecentVideo].self, forKey: .recent)) ?? []
        watchlistAt = (try? c.decodeIfPresent([String: Date].self, forKey: .watchlistAt)) ?? [:]
        favourites = (try? c.decodeIfPresent([Title].self, forKey: .favourites)) ?? []
    }

    /// Opened from the Watch tab: newest first, at most 30.
    func touchRecent(_ v: RecentVideo) {
        var item = v
        if let old = recent.first(where: { $0.key == v.key }) {
            if item.bookmark == nil { item.bookmark = old.bookmark }
            if item.durationMs == 0 { item.positionMs = old.positionMs; item.durationMs = old.durationMs }
            if item.poster == nil { item.poster = old.poster }
        }
        recent.removeAll { $0.key == v.key }
        recent.insert(item, at: 0)
        if recent.count > 30 { recent = Array(recent.prefix(30)) }
    }

    func recordRecent(key: String, position: Int64, duration: Int64, now: Date = Date()) {
        guard let i = recent.firstIndex(where: { $0.key == key }) else { return }
        recent[i].positionMs = LibraryData.isFinished(position: position, duration: duration) ? 0 : position
        recent[i].durationMs = duration
        recent[i].updatedAt = now
    }

    func recentResumeMs(_ key: String) -> Int64? {
        guard let v = recent.first(where: { $0.key == key }), v.positionMs > 30_000 else { return nil }
        return max(0, v.positionMs - 3_000)
    }

    static func load(_ file: URL) -> LibraryData {
        guard let d = try? Data(contentsOf: file), let lib = try? JSONDecoder().decode(LibraryData.self, from: d) else { return LibraryData() }
        return lib
    }

    func save(_ file: URL) {
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let d = try? JSONEncoder().encode(self) { try? d.write(to: file, options: .atomic) }
    }

    func inWatchlist(_ id: String) -> Bool { watchlist.contains { $0.id == id } }

    func toggleWatchlist(_ t: Title, now: Date = Date()) {
        watchlistAt[t.id] = now
        if let i = watchlist.firstIndex(where: { $0.id == t.id }) { watchlist.remove(at: i) } else { watchlist.insert(t, at: 0) }
    }

    func isFavourite(_ id: String) -> Bool { favourites.contains { $0.id == id } }

    /// Favourites share the watchlist's change time per title (Android keeps one entry per title with both flags).
    func toggleFavourite(_ t: Title, now: Date = Date()) {
        watchlistAt[t.id] = now
        if let i = favourites.firstIndex(where: { $0.id == t.id }) { favourites.remove(at: i) } else { favourites.insert(t, at: 0) }
    }

    /// Marks a film or episode watched or not (Trakt import, or by hand). Keeps the length when known.
    func setWatched(key: String, title: Title, episodeLine: String?, watched: Bool, now: Date = Date()) {
        let dur = progress[key]?.durationMs ?? 0
        if watched {
            progress[key] = Progress(key: key, title: title, episodeLine: episodeLine, positionMs: dur, durationMs: dur, finished: true, updatedAt: now)
        } else if progress[key] != nil {
            progress[key]?.finished = false
            progress[key]?.positionMs = 0
            progress[key]?.updatedAt = now
        }
    }

    /// Finished when less than 5 % (and under 10 minutes) is left, or the credits started.
    static func isFinished(position: Int64, duration: Int64) -> Bool {
        guard duration > 0 else { return false }
        let left = duration - position
        return left < min(Int64(Double(duration) * 0.05), 600_000) || Double(position) / Double(duration) > 0.95
    }

    func record(key: String, title: Title, episodeLine: String?, position: Int64, duration: Int64, now: Date = Date()) {
        progress[key] = Progress(key: key, title: title, episodeLine: episodeLine, positionMs: position, durationMs: duration,
                                 finished: LibraryData.isFinished(position: position, duration: duration), updatedAt: now)
    }

    /// Unfinished items with more than 30 seconds watched, newest first.
    var continueWatching: [Progress] {
        progress.values.filter { !$0.finished && $0.positionMs > 30_000 }.sorted { $0.updatedAt > $1.updatedAt }.prefix(20).map { $0 }
    }

    func resumeMs(_ key: String) -> Int64? {
        guard let p = progress[key], !p.finished, p.positionMs > 30_000 else { return nil }
        return max(0, p.positionMs - 3_000)
    }

    func watchedEpisodes(_ imdbId: String) -> Set<String> {
        Set(progress.values.filter { $0.finished && $0.key.hasPrefix(imdbId + ":") }.map { $0.key })
    }
}
