import Foundation

/// Batch F: a Memory Capsule, a private keepsake for one title (a film, or a whole series under the show key):
/// a favourite saved moment, a line of dialogue, up to three feelings, a rating, a note to your future self, and
/// optionally a seal until a date. The JSON is the same as Dipash for Android's, field for field (times in epoch ms).
struct MemoryCapsule: Identifiable, Hashable {
    /// The library key: "tt123" for films and series (never an episode key).
    var key: String
    var title: String
    var type: TitleType
    var year: String? = nil
    var poster: String? = nil
    var createdAt: Int64
    var updatedAt: Int64
    var watchedAt: Int64? = nil
    var momentId: String? = nil
    var momentMs: Int64? = nil
    var line: String? = nil
    var lineMs: Int64? = nil
    var feelings: [String] = []
    var rating: Int? = nil
    var note: String? = nil
    var sealedUntil: Int64? = nil

    var id: String { key }

    /// The chips, in this order on both platforms.
    static let feelingChoices = ["Moved", "Thrilled", "Haunted", "Joyful", "Thoughtful", "Tense",
                                 "Comforted", "Heartbroken", "Amazed", "Inspired", "Unsettled", "Nostalgic"]
    static let maxFeelings = 3
    static let noteMax = 1_000
    static let ratingRange = 1...10

    /// Save is allowed once at least one field is filled (the seal alone isn't a memory).
    var hasContent: Bool {
        momentId != nil || !(line ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || !feelings.isEmpty
            || rating != nil || !(note ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    /// Sealed: its contents stay hidden until the date. A gentle lock, not encryption.
    func isSealed(now: Date = Date()) -> Bool { (sealedUntil ?? 0) > CapsuleMath.ms(now) }
    /// A sealed capsule can't be edited (only deleted).
    func canEdit(now: Date = Date()) -> Bool { !isSealed(now: now) }

    /// Trimmed text (empty becomes nil), the note cut to 1,000 characters, at most three distinct feelings and a
    /// rating from 1 to 10 (anything else is no rating). A line's time without a line is dropped.
    func cleaned() -> MemoryCapsule {
        var c = self
        func tidy(_ s: String?) -> String? {
            let t = (s ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            return t.isEmpty ? nil : t
        }
        c.line = tidy(line)
        if c.line == nil { c.lineMs = nil }
        c.note = tidy(note).map { String($0.prefix(MemoryCapsule.noteMax)) }
        var seen = Set<String>()
        c.feelings = Array(feelings.map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty && seen.insert($0).inserted }.prefix(MemoryCapsule.maxFeelings))
        if let r = rating, !MemoryCapsule.ratingRange.contains(r) { c.rating = nil }
        if c.momentId == nil { c.momentMs = nil }
        c.year = tidy(year)
        c.poster = tidy(poster)
        return c
    }

    func json() -> JSONObject {
        func v(_ x: Any?) -> Any { x ?? NSNull() }
        return ["key": key, "title": title, "type": type.rawValue, "year": v(year), "poster": v(poster),
                "createdAt": createdAt, "updatedAt": updatedAt, "watchedAt": v(watchedAt),
                "momentId": v(momentId), "momentMs": v(momentMs), "line": v(line), "lineMs": v(lineMs),
                "feelings": feelings, "rating": v(rating), "note": v(note), "sealedUntil": v(sealedUntil)]
    }

    /// Unknown fields are ignored; a capsule needs at least its key.
    static func from(_ o: JSONObject) -> MemoryCapsule? {
        guard let rawKey = o.str("key") else { return nil }
        let key = CapsuleMath.showKey(rawKey)
        let created = o.int64("createdAt") ?? o.int64("updatedAt") ?? 0
        let type = TitleType.from(o.str("type")) ?? (rawKey.contains(":") ? .series : .movie)
        let rating = o.int("rating")
        return MemoryCapsule(key: key, title: o.str("title") ?? "", type: type, year: o.str("year"), poster: o.str("poster"),
                       createdAt: created, updatedAt: o.int64("updatedAt") ?? created, watchedAt: o.int64("watchedAt"),
                       momentId: o.str("momentId"), momentMs: o.int64("momentMs"), line: o.str("line"), lineMs: o.int64("lineMs"),
                       feelings: o.strings("feelings"), rating: rating, note: o.str("note"), sealedUntil: o.int64("sealedUntil")).cleaned()
    }
}

/// The capsule rules, pure (tested on Linux): keys, merging, seals and the words shown.
enum CapsuleMath {
    static func ms(_ d: Date) -> Int64 { Int64((d.timeIntervalSince1970 * 1000).rounded()) }
    static func date(_ ms: Int64) -> Date { Date(timeIntervalSince1970: Double(ms) / 1000) }

    /// One capsule per title: an episode key ("tt123:1:2") becomes its show key ("tt123").
    static func showKey(_ key: String) -> String {
        let p = key.split(separator: ":", omittingEmptySubsequences: false)
        guard p.count >= 3, Int(p[p.count - 1]) != nil, Int(p[p.count - 2]) != nil else { return key }
        return p.dropLast(2).joined(separator: ":")
    }

    static func decode(_ list: [Any]) -> [MemoryCapsule] { list.compactMap { ($0 as? JSONObject).flatMap(MemoryCapsule.from) } }

    static func decode(data: Data) -> [MemoryCapsule] {
        ((try? JSONSerialization.jsonObject(with: data)) as? [Any]).map(decode) ?? []
    }

    static func encode(_ list: [MemoryCapsule]) -> [JSONObject] { list.map { $0.json() } }

    /// By key, the newer `updatedAt` wins (a tie keeps this device's). Returns the list, newest first, and how many
    /// capsules came in or changed.
    static func merge(_ local: [MemoryCapsule], _ incoming: [MemoryCapsule]) -> (list: [MemoryCapsule], changed: Int) {
        var byKey: [String: MemoryCapsule] = [:]
        for c in local { if let o = byKey[c.key], o.updatedAt >= c.updatedAt { continue }; byKey[c.key] = c }
        var changed = 0
        for c in incoming {
            if let o = byKey[c.key], o.updatedAt >= c.updatedAt { continue }
            if byKey[c.key] != c { changed += 1 }
            byKey[c.key] = c
        }
        return (sorted(Array(byKey.values)), changed)
    }

    static func sorted(_ list: [MemoryCapsule]) -> [MemoryCapsule] {
        list.sorted { $0.updatedAt != $1.updatedAt ? $0.updatedAt > $1.updatedAt : $0.key < $1.key }
    }

    /// "Until a year from now": the same day next year (28 February for 29 February), at this time of day.
    static func aYearFromNow(_ now: Date = Date(), calendar: Calendar = .current) -> Int64 {
        ms(calendar.date(byAdding: .year, value: 1, to: now) ?? now.addingTimeInterval(365 * 86_400))
    }

    /// A picked date seals until the start of that day; a date not in the future doesn't seal at all.
    static func sealUntil(day: Date, now: Date = Date(), calendar: Calendar = .current) -> Int64? {
        let start = calendar.startOfDay(for: day)
        return start > now ? ms(start) : nil
    }

    static func dateText(_ ms: Int64, calendar: Calendar = .current, locale: Locale = .current) -> String {
        let f = DateFormatter()
        f.calendar = calendar
        f.timeZone = calendar.timeZone
        f.locale = locale
        f.dateStyle = .long
        f.timeStyle = .none
        return f.string(from: date(ms))
    }

    static func sealedLine(_ c: MemoryCapsule, calendar: Calendar = .current, locale: Locale = .current) -> String {
        "Sealed until \(dateText(c.sealedUntil ?? 0, calendar: calendar, locale: locale))"
    }

    static func opensLine(_ c: MemoryCapsule, calendar: Calendar = .current, locale: Locale = .current) -> String {
        "This capsule opens on \(dateText(c.sealedUntil ?? 0, calendar: calendar, locale: locale))."
    }

    static func watchedLine(_ c: MemoryCapsule, calendar: Calendar = .current, locale: Locale = .current) -> String? {
        c.watchedAt.map { "Watched \(dateText($0, calendar: calendar, locale: locale))" }
    }

    static let sealFootnote = "Sealing just hides it from you until the date; it isn't encrypted."
    static let noMoments = "Save a moment while watching (Moment, under the timeline in the player, or Time Machine → Save this moment) and it will appear here."

    /// "1:02:03" or "4:05".
    static func clock(_ ms: Int64) -> String {
        let s = Int(max(0, ms / 1000))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }

    /// When this title was last finished (the newest finished film, or the newest finished episode of the show).
    static func watchedAt(_ showKey: String, progress: [Progress]) -> Date? {
        progress.filter { $0.finished && museumKey($0) == showKey }.map(\.updatedAt).max()
    }

    /// The ⋯ menu offers a capsule only for titles finished or with any watch history.
    static func hasHistory(_ showKey: String, progress: [Progress]) -> Bool {
        progress.contains { museumKey($0) == showKey && ($0.finished || $0.positionMs > 0) }
    }

    static func museumKey(_ p: Progress) -> String { p.title.id.isEmpty ? showKey(p.key) : p.title.id }

    /// The last episode of the series' latest season (specials don't count).
    static func isSeriesFinale(season: Int, episode: Int, episodes: [(season: Int, number: Int)]) -> Bool {
        guard season > 0, let latest = episodes.map(\.season).filter({ $0 > 0 }).max(), season == latest else { return false }
        return episode == episodes.filter { $0.season == latest }.map(\.number).max()
    }

    /// The "Save a memory of …?" card: once per title, never after "Not now", never when there is a capsule.
    static func shouldPrompt(_ showKey: String, capsules: [MemoryCapsule], dismissed: Set<String>) -> Bool {
        !dismissed.contains(showKey) && !capsules.contains { $0.key == showKey }
    }
}

/// The capsules on this device (capsules.json, an array in the shared format) and the prompts already shown or
/// waved away (local only, never synced), in the app's support folder like Moments.
final class CapsuleStore {
    let dir: URL
    private(set) var all: [MemoryCapsule] = []
    private(set) var dismissed: Set<String> = []
    /// The day ("yyyy-MM-dd") Home's "On this day" card was closed.
    private(set) var onThisDayHidden: String?
    private var file: URL { dir.appendingPathComponent("capsules.json") }
    private var localFile: URL { dir.appendingPathComponent("capsule-prompts.json") }

    init(dir: URL) {
        self.dir = dir
        if let d = try? Data(contentsOf: file) { all = CapsuleMath.merge([], CapsuleMath.decode(data: d)).list }
        if let d = try? Data(contentsOf: localFile), let o = (try? JSONSerialization.jsonObject(with: d)) as? JSONObject {
            dismissed = Set(o.strings("capsulePromptsDismissed"))
            onThisDayHidden = o.str("onThisDayHidden")
        }
    }

    func capsule(_ key: String) -> MemoryCapsule? { let k = CapsuleMath.showKey(key); return all.first { $0.key == k } }

    /// Saves (new or edited); a sealed capsule isn't changed. Returns what was saved.
    @discardableResult
    func save(_ c: MemoryCapsule, now: Date = Date()) -> MemoryCapsule? {
        var x = c.cleaned()
        x.key = CapsuleMath.showKey(x.key)
        if let old = capsule(x.key) {
            guard old.canEdit(now: now) else { return nil }
            x.createdAt = old.createdAt
        }
        x.updatedAt = max(CapsuleMath.ms(now), (capsule(x.key)?.updatedAt ?? 0) + 1)
        if x.createdAt == 0 { x.createdAt = x.updatedAt }
        all.removeAll { $0.key == x.key }
        all = CapsuleMath.sorted(all + [x])
        write()
        return x
    }

    func delete(_ key: String) {
        let k = CapsuleMath.showKey(key)
        all.removeAll { $0.key == k }
        write()
    }

    /// Capsules from a backup, setup transfer or the sync file. Returns how many came in or changed.
    @discardableResult
    func merge(_ objs: [JSONObject]) -> Int {
        let r = CapsuleMath.merge(all, objs.compactMap(MemoryCapsule.from))
        guard r.changed > 0 else { return 0 }
        all = r.list
        write()
        return r.changed
    }

    func portable() -> [JSONObject] { CapsuleMath.encode(all) }

    func dismissPrompt(_ key: String) {
        guard dismissed.insert(CapsuleMath.showKey(key)).inserted else { return }
        writeLocal()
    }

    func hideOnThisDay(_ day: String) { onThisDayHidden = day; writeLocal() }

    private func write() {
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        try? StableJSON.data(CapsuleMath.encode(all)).write(to: file, options: .atomic)
    }

    private func writeLocal() {
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var o: JSONObject = ["capsulePromptsDismissed": dismissed.sorted()]
        if let d = onThisDayHidden { o["onThisDayHidden"] = d }
        try? StableJSON.data(o).write(to: localFile, options: .atomic)
    }
}

// ---------- Cinema Museum ----------

/// One title in a year's gallery: the show or film, and when it was (last) finished that year.
struct MuseumExhibit: Identifiable, Hashable {
    var title: Title
    var finishedAt: Date
    var id: String { title.id }
}

/// A year's gallery and its real numbers from local history.
struct MuseumYear: Identifiable, Hashable {
    var year: Int
    /// Newest finished first.
    var exhibits: [MuseumExhibit]
    var films: Int
    var series: Int
    /// Watched time that year (finished: the length; unfinished: how far). 0 when the app doesn't know.
    var watchedMs: Int64
    var id: Int { year }

    var hours: Int? { watchedMs > 0 ? max(1, Int((Double(watchedMs) / 3_600_000).rounded())) : nil }

    /// "12 films · 3 series · 41 hours" (hours left out when unknown).
    var stats: String {
        var parts = ["\(films) film\(films == 1 ? "" : "s")", "\(series) series"]
        if let h = hours { parts.append("\(h) hour\(h == 1 ? "" : "s")") }
        return parts.joined(separator: " · ")
    }
}

/// "A year ago today you watched …".
struct OnThisDay: Hashable {
    var yearsAgo: Int
    /// Newest finished first; the first is the one named.
    var exhibits: [MuseumExhibit]

    var text: String {
        let name = exhibits.first?.title.name ?? ""
        let lead = yearsAgo == 1 ? "A year ago today you watched \(name)" : "\(yearsAgo) years ago today you watched \(name)"
        return exhibits.count > 1 ? lead + " …and \(exhibits.count - 1) more" : lead
    }
}

/// "Your <year> in film": only the parts with data.
struct YearInFilm: Hashable {
    var feelings: [String] = []
    var topRated: [MemoryCapsule] = []
    var firstFilm: MuseumExhibit?
    var lastFilm: MuseumExhibit?
    var isEmpty: Bool { feelings.isEmpty && topRated.isEmpty && firstFilm == nil && lastFilm == nil }
}

/// The museum's sums (Android `MuseumMath`), pure.
enum MuseumMath {
    /// One gallery per year with something finished in it, newest year first. A series counts in each year one of
    /// its episodes was finished.
    static func years(_ progress: [Progress], calendar: Calendar = .current) -> [MuseumYear] {
        var groups: [Int: [String: MuseumExhibit]] = [:]
        var watched: [Int: Int64] = [:]
        for p in progress {
            let y = calendar.component(.year, from: p.updatedAt)
            let ms = p.finished ? max(p.durationMs, 0) : max(p.positionMs, 0)
            if ms > 0 { watched[y, default: 0] += ms }
            guard p.finished else { continue }
            let k = CapsuleMath.museumKey(p)
            if let e = groups[y]?[k], e.finishedAt >= p.updatedAt { continue }
            var t = p.title
            if t.id.isEmpty { t.id = k }
            groups[y, default: [:]][k] = MuseumExhibit(title: t, finishedAt: p.updatedAt)
        }
        return groups.keys.sorted(by: >).map { y in
            let ex = groups[y]!.values.sorted { $0.finishedAt != $1.finishedAt ? $0.finishedAt > $1.finishedAt : $0.id < $1.id }
            return MuseumYear(year: y, exhibits: ex, films: ex.filter { $0.title.type == .movie }.count,
                              series: ex.filter { $0.title.type == .series }.count, watchedMs: watched[y] ?? 0)
        }
    }

    /// Something finished on this calendar day in an earlier year: the most recent such year.
    static func onThisDay(_ progress: [Progress], now: Date = Date(), calendar: Calendar = .current) -> OnThisDay? {
        let today = calendar.dateComponents([.year, .month, .day], from: now)
        guard let thisYear = today.year else { return nil }
        var best: (Int, [String: MuseumExhibit])?
        for p in progress where p.finished {
            let d = calendar.dateComponents([.year, .month, .day], from: p.updatedAt)
            guard let y = d.year, y < thisYear, d.month == today.month, d.day == today.day else { continue }
            if let b = best, b.0 > y { continue }
            if best == nil || best!.0 < y { best = (y, [:]) }
            let k = CapsuleMath.museumKey(p)
            if let e = best!.1[k], e.finishedAt >= p.updatedAt { continue }
            var t = p.title
            if t.id.isEmpty { t.id = k }
            best!.1[k] = MuseumExhibit(title: t, finishedAt: p.updatedAt)
        }
        guard let b = best, !b.1.isEmpty else { return nil }
        let y = b.0, map = b.1
        let ex = map.values.sorted { $0.finishedAt != $1.finishedAt ? $0.finishedAt > $1.finishedAt : $0.id < $1.id }
        return OnThisDay(yearsAgo: thisYear - y, exhibits: ex)
    }

    /// Favourite feelings (most chosen, ties in chip order), the three highest-rated capsules, and the first and
    /// last film finished that year. Sealed capsules stay hidden here too.
    static func yearInFilm(_ year: MuseumYear, capsules: [MemoryCapsule], now: Date = Date()) -> YearInFilm {
        let keys = Set(year.exhibits.map(\.id))
        let open = capsules.filter { keys.contains($0.key) && !$0.isSealed(now: now) }
        var n: [String: Int] = [:]
        for c in open { for f in c.feelings { n[f, default: 0] += 1 } }
        func order(_ f: String) -> Int { MemoryCapsule.feelingChoices.firstIndex(of: f) ?? MemoryCapsule.feelingChoices.count }
        let feelings = n.keys.sorted { n[$0]! != n[$1]! ? n[$0]! > n[$1]! : (order($0) != order($1) ? order($0) < order($1) : $0 < $1) }
        let rated = open.filter { $0.rating != nil }
            .sorted { $0.rating! != $1.rating! ? $0.rating! > $1.rating! : $0.updatedAt > $1.updatedAt }
        let films = year.exhibits.filter { $0.title.type == .movie }.sorted { $0.finishedAt < $1.finishedAt }
        return YearInFilm(feelings: Array(feelings.prefix(3)), topRated: Array(rated.prefix(3)), firstFilm: films.first,
                          lastFilm: films.count > 1 ? films.last : nil)
    }

    /// "2026-12-09", for "dismissed for the day".
    static func dayKey(_ now: Date = Date(), calendar: Calendar = .current) -> String {
        let d = calendar.dateComponents([.year, .month, .day], from: now)
        return String(format: "%04d-%02d-%02d", d.year ?? 0, d.month ?? 0, d.day ?? 0)
    }
}
