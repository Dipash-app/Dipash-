import Foundation

/// The title that led the Daily Edition (the banner's first slide) on one calendar day (`day`: days since 1 January
/// 1970 of the device's local date, as Android's `LocalDate.toEpochDay()`).
struct Lead: Equatable, Hashable {
    var day: Int
    var id: String
}

/// The Daily Edition's lead (Android DailyLead, 2.13.20): one title for the whole of a calendar day (the device's
/// local date), another the next day. Leads of the last `remember` days are skipped while anything else can lead.
/// Pure, so it is tested directly.
enum DailyLead {
    static let remember = 14

    /// The lead already chosen for `day`, if any.
    static func of(_ history: [Lead], day: Int) -> String? { history.last { $0.day == day }?.id }

    /// A new lead for `day`: the first title of the earliest of `tiers` that has one not led in the `remember` days
    /// before. Titles in `exclude` (finished, tonight's film) or without wide art never lead. When every eligible
    /// title (of `tiers` and `fallback`) led recently, the one led longest ago; nil only when nothing is eligible.
    /// Days after `day` (the clock or time zone went back) don't count, so a wrong clock can't hold a title back.
    static func choose(tiers: [[Title]], fallback: [Title], history: [Lead], day: Int, exclude: Set<String>) -> Title? {
        var lastLed: [String: Int] = [:]
        for l in history.filter({ $0.day >= day - remember && $0.day < day }).sorted(by: { $0.day < $1.day }) { lastLed[l.id] = l.day }
        func ok(_ t: Title) -> Bool { t.background != nil && !exclude.contains(t.id) }
        for tier in tiers {
            if let t = tier.first(where: { ok($0) && lastLed[$0.id] == nil }) { return t }
        }
        var seen = Set<String>()
        let all = (tiers.flatMap { $0 } + fallback).filter { ok($0) && seen.insert($0.id).inserted }
        if let t = all.first(where: { lastLed[$0.id] == nil }) { return t }
        return all.min { (lastLed[$0.id] ?? 0) < (lastLed[$1.id] ?? 0) }
    }

    /// `history` with `day`'s lead set to `id`; later days (a clock that went back) are dropped. Oldest first, short.
    static func record(_ history: [Lead], day: Int, id: String) -> [Lead] {
        Array((history.filter { $0.day < day }.sorted { $0.day < $1.day } + [Lead(day: day, id: id)]).suffix(remember + 6))
    }

    /// `banner` with `lead` as its first slide (the others keep their order), at most `HeroPicker.count` slides.
    static func lead(_ banner: [Title], _ lead: Title) -> [Title] {
        Array(([lead] + banner.filter { $0.id != lead.id }).prefix(HeroPicker.count))
    }

    // ---------- The local calendar day ----------

    /// Today's (or `date`'s) local calendar day, as days since 1 January 1970.
    static func epochDay(_ date: Date = Date(), calendar: Calendar = .current) -> Int {
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        return days(year: c.year ?? 1970, month: c.month ?? 1, day: c.day ?? 1)
    }

    /// Noon on `epochDay` in `calendar`'s time zone: a moment the masthead's date and edition number read correctly.
    static func date(epochDay: Int, calendar: Calendar = .current) -> Date {
        let (y, m, d) = civil(epochDay)
        return calendar.date(from: DateComponents(year: y, month: m, day: d, hour: 12)) ?? Date()
    }

    /// Days since 1970-01-01 of a proleptic Gregorian date.
    static func days(year y0: Int, month m: Int, day d: Int) -> Int {
        let y = m <= 2 ? y0 - 1 : y0
        let era = (y >= 0 ? y : y - 399) / 400
        let yoe = y - era * 400
        let doy = (153 * (m > 2 ? m - 3 : m + 9) + 2) / 5 + d - 1
        let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }

    /// The year, month and day of `epochDay`.
    static func civil(_ epochDay: Int) -> (Int, Int, Int) {
        let z = epochDay + 719_468
        let era = (z >= 0 ? z : z - 146_096) / 146_097
        let doe = z - era * 146_097
        let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        let doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        let mp = (5 * doy + 2) / 153
        let d = doy - (153 * mp + 2) / 5 + 1
        let m = mp < 10 ? mp + 3 : mp - 9
        return (yoe + era * 400 + (m <= 2 ? 1 : 0), m, d)
    }
}

/// The Daily Edition's choices as Home makes them (HomeModel holds one; Android HomeViewModel's forToday and
/// withLead). `history` is the recent leads; each choice is remembered in it for the rest of the day, and the
/// caller writes it to the device when it changed.
struct DailyEdition {
    var history: [Lead]

    init(history: [Lead]) { self.history = history }

    private mutating func keep(_ day: Int, _ id: String) {
        if DailyLead.of(history, day: day) != id { history = DailyLead.record(history, day: day, id: id) }
    }

    /// `f` (made for `madeFor`, an epoch day) as `day`'s edition. Its lead is `day`'s lead if one was already chosen
    /// and is here; else, made for that same day, its first slide stays; else (made on an earlier day, or a later one
    /// after the clock went back) a new lead from its banner's other titles (then its popular rows), skipping recent
    /// leads. Titles in `exclude` (finished, tonight's film) never lead. The result's `day` is `day`.
    mutating func edition(_ f: HomeFeedCache.Feeds, madeFor: Int?, day: Int, exclude: Set<String>) -> HomeFeedCache.Feeds {
        var out = f
        out.day = day
        let banner = f.featured
        let more = f.movies + f.series
        func ok(_ t: Title) -> Bool { t.background != nil && !exclude.contains(t.id) }
        let lead = DailyLead.of(history, day: day).flatMap { id in (banner + more).first { $0.id == id && ok($0) } }
            ?? banner.first.flatMap { madeFor == day && ok($0) ? $0 : nil }
            ?? DailyLead.choose(tiers: [Array(banner.dropFirst()), more], fallback: banner, history: history, day: day, exclude: exclude)
        guard let l = lead else { return out }
        keep(day, l.id)
        out.featured = DailyLead.lead(banner, l)
        out.movies = f.movies.filter { $0.id != l.id }
        out.series = f.series.filter { $0.id != l.id }
        return out
    }

    /// A banner made from fresh titles (`next`) with `day`'s lead first: the slide on screen (`shown`) when the page
    /// shown is `day`'s (so nothing jumps), else `day`'s lead already chosen (if it's here), else the first title not
    /// led recently. `more`: the fresh popular rows, where the day's lead may be found.
    mutating func banner(_ next: [Title], shown: Title?, shownDay: Int?, more: [Title], day: Int,
                         finished: Set<String>, exclude: Set<String>) -> [Title] {
        let out: [Title]
        if let first = shown, shownDay == day {
            out = HeroLogic.keepFirst(first, next, finished: finished)
        } else {
            let ex = finished.union(exclude)
            let lead = DailyLead.of(history, day: day).flatMap { id in (next + more).first { $0.id == id && $0.background != nil && !ex.contains($0.id) } }
                ?? DailyLead.choose(tiers: [next], fallback: next, history: history, day: day, exclude: ex)
            out = lead.map { DailyLead.lead(next, $0) } ?? next
        }
        if let f = out.first { keep(day, f.id) }
        return out
    }
}

/// The recent leads, kept on this device only (a few hundred bytes: dates and title ids; `home/leads.json`, the same
/// shape as Android's: `{"leads":[{"day":20816,"id":"tt…"}]}`). Nil `file`: nothing kept. Blocking file access:
/// call off the main thread.
struct DailyLeadStore {
    let file: URL?

    func read() -> [Lead] {
        guard let f = file, let d = try? Data(contentsOf: f),
              let o = (try? JSONSerialization.jsonObject(with: d)) as? [String: Any],
              let list = o["leads"] as? [Any] else { return [] }
        return list.compactMap { e in
            guard let x = e as? [String: Any], let id = x["id"] as? String else { return nil }
            if let n = x["day"] as? Int { return Lead(day: n, id: id) }
            if let n = x["day"] as? NSNumber { return Lead(day: n.intValue, id: id) }
            return nil
        }
    }

    func write(_ leads: [Lead]) {
        guard let f = file else { return }
        let o: [String: Any] = ["leads": leads.map { ["day": $0.day, "id": $0.id] as [String: Any] }]
        guard let d = try? JSONSerialization.data(withJSONObject: o) else { return }
        try? FileManager.default.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? d.write(to: f, options: .atomic)
    }
}
