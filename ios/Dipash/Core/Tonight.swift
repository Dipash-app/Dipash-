import Foundation

// One film tonight (Android 2.13.16 Discovery b, core/data/home/Tonight.kt): a single film, from the user's own lists
// when there is one, with the true reason it was chosen. It stays the same all evening (a restart included, until
// 5 am); "Another" gives at most three others. It replaces Tonight's pick in its row and place (row id "pick").

/// What Home shows.
struct TonightFilm: Equatable {
    var title: Title
    var reason: String
    var anotherLeft: Int
    var anotherLine: String = "Shows a different film."
}

/// Why a film can be tonight's: each is a fact the app holds, never a guess.
enum TonightWhy: String, Codable {
    case watchlist = "Watchlist"
    case favourite = "Favourite"
    /// Nothing in the lists fits (a new user): a highly rated film from Home's own top-rated row.
    case topRated = "TopRated"

    var line: String {
        switch self {
        case .watchlist: return "On your watchlist, and not watched yet."
        case .favourite: return "One of your favourites, and not watched here yet."
        case .topRated: return "Highly rated on IMDb, and not watched yet."
        }
    }
}

struct TonightCandidate: Codable, Equatable {
    var title: Title
    var why: TonightWhy
}

/// The evening's choice as kept on this device: the film shown, and the few others "Another" can give.
struct TonightSaved: Codable, Equatable {
    var evening: Int64
    var current: TonightCandidate
    var next: [TonightCandidate]
}

enum Tonight {
    /// How many others "Another" can give in one evening.
    static let another = 3
    /// An evening runs until this hour of the next morning, so a film chosen at 11 pm is still tonight's at 1 am.
    static let morningHour = 5

    /// The evening `date` belongs to, as a day number (days since 1 January 1970, local calendar).
    static func evening(_ date: Date, calendar: Calendar = .current) -> Int64 {
        let shifted = calendar.date(byAdding: .hour, value: -morningHour, to: date) ?? date
        let c = calendar.dateComponents([.year, .month, .day], from: shifted)
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(identifier: "UTC")!
        let day = utc.date(from: DateComponents(year: c.year, month: c.month, day: c.day)) ?? shifted
        return Int64((day.timeIntervalSince1970 / 86_400).rounded(.down))
    }

    /// Films that can be tonight's: films only, never ones in `finished` (finished, marked watched or played to the
    /// end here, by id). The watchlist first, then favourites; only when neither has one, Home's top-rated row.
    static func candidates(watchlist: [Title], favourites: [Title], finished: Set<String>, topRated: [Title]) -> [TonightCandidate] {
        func fit(_ l: [Title]) -> [Title] {
            var seen = Set<String>()
            return l.filter { $0.type == .movie && !finished.contains($0.id) && seen.insert($0.id).inserted }
        }
        let saved = fit(watchlist).map { TonightCandidate(title: $0, why: .watchlist) }
        let savedIds = Set(saved.map(\.title.id))
        let loved = fit(favourites).filter { !savedIds.contains($0.id) }.map { TonightCandidate(title: $0, why: .favourite) }
        let own = saved + loved
        if !own.isEmpty { return own }
        let listed = Set((watchlist + favourites).map(\.id))
        return fit(Array(topRated.prefix(40))).filter { !listed.contains($0.id) }.map { TonightCandidate(title: $0, why: .topRated) }
    }

    /// Whether a kept choice is still true now (still in its list, still not watched).
    static func stillTrue(_ c: TonightCandidate, watchlist: Set<String>, favourites: Set<String>, finished: Set<String>) -> Bool {
        guard !finished.contains(c.title.id) else { return false }
        switch c.why {
        case .watchlist: return watchlist.contains(c.title.id)
        case .favourite: return favourites.contains(c.title.id)
        case .topRated: return true
        }
    }

    /// Tonight's film. The evening's kept choice stays while it is still true; if it stopped being true (watched, or
    /// taken off its list), the next kept one takes its place. A new evening, or nothing kept, chooses afresh from
    /// `cands`: one film and up to three others, in an order fixed by the evening. `okNext`: the others must also not
    /// have been started since, so "Another" never offers a part-watched film and its count stays true.
    static func choose(_ saved: TonightSaved?, _ cands: [TonightCandidate], evening: Int64, ok: (TonightCandidate) -> Bool,
                       okNext: (TonightCandidate) -> Bool = { _ in true }) -> TonightSaved? {
        if let s = saved, s.evening == evening {
            let others = s.next.filter { ok($0) && okNext($0) }
            if ok(s.current) { return TonightSaved(evening: evening, current: s.current, next: others) }
            if let first = others.first { return TonightSaved(evening: evening, current: first, next: Array(others.dropFirst())) }
        }
        var rng = SeededRandom(UInt64(bitPattern: evening))
        let fresh = Array(cands.filter(ok).shuffled(using: &rng).prefix(1 + another))
        guard let first = fresh.first else { return nil }
        return TonightSaved(evening: evening, current: first, next: Array(fresh.dropFirst()))
    }

    /// "Another": the next kept film; nil when none is left.
    static func another(_ s: TonightSaved) -> TonightSaved? {
        guard let n = s.next.first else { return nil }
        return TonightSaved(evening: s.evening, current: n, next: Array(s.next.dropFirst()))
    }

    /// What "Another" gives, said truly: from the lists, or (a new user) another highly rated film.
    static func anotherLine(_ s: TonightSaved) -> String {
        if s.next.isEmpty { return "No others tonight." }
        if s.next.allSatisfy({ $0.why == .topRated }) { return "Shows another highly rated film." }
        if !s.next.contains(where: { $0.why == .topRated }) { return "Shows another film from your lists." }
        return "Shows a different film."
    }

    static func film(_ s: TonightSaved) -> TonightFilm {
        TonightFilm(title: s.current.title, reason: s.current.why.line, anotherLeft: s.next.count, anotherLine: anotherLine(s))
    }

    /// Films out of the running: finished or marked watched (history), and any film ever played to the end here (the
    /// finishes record), even if started again since.
    static func finished(progress: [Progress], finishes: [Finish]) -> Set<String> {
        Set(progress.filter { $0.finished && !$0.key.contains(":") }.map(\.key)).union(finishes.map(\.key).filter { !$0.contains(":") })
    }

    /// Films part-watched (in Continue Watching): never a new choice.
    static func inProgress(_ continueWatching: [Progress]) -> Set<String> {
        Set(continueWatching.map(\.key).filter { !$0.contains(":") })
    }

    /// One step: keeps or makes the evening's choice from what the device holds now. `banner`: films a new choice
    /// leaves out (the banner's, so the same film isn't twice at the top). `change`: "Another".
    static func update(saved: TonightSaved?, watchlist: [Title], favourites: [Title], finished: Set<String>, inProgress: Set<String>,
                       topRated: [Title], banner: Set<String>, evening: Int64, change: ((TonightSaved) -> TonightSaved?)? = nil) -> TonightSaved? {
        let wl = Set(watchlist.map(\.id)), fav = Set(favourites.map(\.id))
        let ok: (TonightCandidate) -> Bool = { stillTrue($0, watchlist: wl, favourites: fav, finished: finished) }
        let cands = candidates(watchlist: watchlist, favourites: favourites, finished: finished.union(inProgress), topRated: topRated)
            .filter { !banner.contains($0.title.id) }
        var next = choose(saved, cands, evening: evening, ok: ok) { !inProgress.contains($0.title.id) }
        if let c = change, let n = next, let changed = c(n) { next = choose(changed, [], evening: changed.evening, ok: ok) ?? next }
        return next
    }
}

/// Keeps the evening's choice in one small file on this device (not in backups, setup or sync: it's only tonight's).
struct TonightStore {
    let file: URL?

    func read() -> TonightSaved? {
        guard let f = file, let d = try? Data(contentsOf: f) else { return nil }
        return try? JSONDecoder().decode(TonightSaved.self, from: d)
    }

    func write(_ s: TonightSaved) {
        guard let f = file, let d = try? JSONEncoder().encode(s) else { return }
        try? FileManager.default.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? d.write(to: f, options: .atomic)
    }
}
