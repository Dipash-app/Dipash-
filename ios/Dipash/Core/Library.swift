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

/// One time a film or episode was played to the end (Android's `finishes` record, for Your Year in Film). History
/// keeps one entry per title, which starting it again or marking it by hand rewrites; this keeps each real finish, so
/// a past year never changes. `at` is epoch ms; `title` is "Show · S1 E2 · Episode" or the film's name.
struct Finish: Codable, Hashable {
    var key: String
    var at: Int64
    var title: String
    var minutes: Int
}

/// Watchlist and watch progress, kept as one small JSON file on the phone.
final class LibraryData: Codable {
    var watchlist: [Title] = []
    var progress: [String: Progress] = [:]
    var recent: [RecentVideo] = []
    /// When each title last went on or off the watchlist, so the newest change wins between devices.
    var watchlistAt: [String: Date] = [:]
    var favourites: [Title] = []
    /// Each finish played on this device (or restored from a backup that had them), for Your Year in Film.
    var finishes: [Finish] = []
    /// The record was filled once from the finished history already here (as Android's update did).
    var finishesSeeded = false

    init() {}

    enum CodingKeys: String, CodingKey { case watchlist, progress, recent, watchlistAt, favourites, finishes, finishesSeeded }

    required init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        watchlist = (try? c.decodeIfPresent([Title].self, forKey: .watchlist)) ?? []
        progress = (try? c.decodeIfPresent([String: Progress].self, forKey: .progress)) ?? [:]
        recent = (try? c.decodeIfPresent([RecentVideo].self, forKey: .recent)) ?? []
        watchlistAt = (try? c.decodeIfPresent([String: Date].self, forKey: .watchlistAt)) ?? [:]
        favourites = (try? c.decodeIfPresent([Title].self, forKey: .favourites)) ?? []
        finishes = (try? c.decodeIfPresent([Finish].self, forKey: .finishes)) ?? []
        finishesSeeded = (try? c.decodeIfPresent(Bool.self, forKey: .finishesSeeded)) ?? false
    }

    // ---------- Finishes (Your Year in Film) ----------

    /// Adds finishes; one already here (same title, same moment) isn't added twice. Returns how many were added.
    @discardableResult
    func importFinishes(_ list: [Finish]) -> Int {
        var have = Set(finishes.map { "\($0.key)|\($0.at)" })
        var n = 0
        for f in list where have.insert("\(f.key)|\(f.at)").inserted { finishes.append(f); n += 1 }
        return n
    }

    /// Removing a title from history, or marking it not watched, forgets its finishes too.
    func forgetFinishes(_ key: String) { finishes.removeAll { $0.key == key } }

    /// Once, after updating: the finished history entries already here stand in for the record (finished, dated, with
    /// a running time; titles marked by hand without one never counted). Returns true when it ran.
    @discardableResult
    func seedFinishesIfNeeded() -> Bool {
        guard !finishesSeeded else { return false }
        finishesSeeded = true
        importFinishes(progress.values.compactMap { p in
            guard p.finished, p.durationMs > 0, p.updatedAt.timeIntervalSince1970 > 0 else { return nil }
            return Finish(key: p.key, at: Int64((p.updatedAt.timeIntervalSince1970 * 1000).rounded()),
                          title: p.title.name + (p.episodeLine.map { " · \($0)" } ?? ""), minutes: Int(p.durationMs / 60_000))
        })
        return true
    }

    /// The oldest date this device's history knows (history or finishes), in epoch ms.
    var oldestHistoryMs: Int64? {
        let h = progress.values.map { Int64(($0.updatedAt.timeIntervalSince1970 * 1000).rounded()) }.filter { $0 > 0 }
        return (h + finishes.map(\.at)).min()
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
        } else {
            // "Not watched" by hand: its finishes go too, so Your Year in Film no longer counts it.
            forgetFinishes(key)
            guard progress[key] != nil else { return }
            progress[key]?.finished = false
            progress[key]?.positionMs = 0
            progress[key]?.updatedAt = now
        }
    }

    /// Android's WATCHED_FRACTION: reaching 90 % (where credits usually start) marks an item watched.
    static let watchedFraction = 0.9

    /// Finished at 90 % of the length, as on Android (Playback.kt save: positionMs >= durationMs * 0.9).
    static func isFinished(position: Int64, duration: Int64) -> Bool {
        guard duration > 0 else { return false }
        return Double(position) >= Double(duration) * watchedFraction
    }

    /// Playback progress. Becoming finished here (playback reached the end) adds a finish; marking by hand, a Trakt
    /// import or another device's place (`countsFinish` false) never does.
    func record(key: String, title: Title, episodeLine: String?, position: Int64, duration: Int64, now: Date = Date(), countsFinish: Bool = true) {
        let was = progress[key]?.finished == true
        let finished = LibraryData.isFinished(position: position, duration: duration)
        progress[key] = Progress(key: key, title: title, episodeLine: episodeLine, positionMs: position, durationMs: duration,
                                 finished: finished, updatedAt: now)
        if finished && !was && countsFinish {
            importFinishes([Finish(key: key, at: Int64((now.timeIntervalSince1970 * 1000).rounded()),
                                   title: title.name + (episodeLine.map { " · \($0)" } ?? ""), minutes: Int(duration / 60_000))])
        }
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
