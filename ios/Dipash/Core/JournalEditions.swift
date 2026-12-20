import Foundation

/*
 * Cinema Journal phase 2 (iPhone, while the Journal is on): what the Home adds from your own films. A special edition
 * when one of your films was released on this day, a double feature (two of your films by one director), an
 * unexpected pick (well rated, little seen, not yours yet), one film from your list with three real reasons, and
 * where your films were made. Each block hides when it has nothing real. Android: core/data/journal/JournalEditions.kt.
 */

/// A film of yours: finished, or on your list.
struct OwnFilm: Hashable {
    var title: Title
    var watched: Bool
    var imdbId: String { title.id }
}

/// Two films and the one real thing that links them ("Both directed by …"), in release order.
struct DoubleFeature: Hashable {
    var first: Title
    var second: Title
    var link: String
    var personId: Int?
    /// "Mara Quinn" from "Both directed by Mara Quinn".
    var director: String { link.hasPrefix(Self.prefix) ? String(link.dropFirst(Self.prefix.count)) : link }
    static let prefix = "Both directed by "
}

/// A calendar day (no time, no zone), as Android's LocalDate is used here.
struct JournalDay: Hashable, CustomStringConvertible {
    var year: Int
    var month: Int
    var day: Int

    init(year: Int, month: Int, day: Int) { self.year = year; self.month = month; self.day = day }

    init(_ date: Date, calendar: Calendar = .current) {
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        self.init(year: c.year ?? 2000, month: c.month ?? 1, day: c.day ?? 1)
    }

    /// "2001-12-20" (strict: yyyy-MM-dd with a real month and day), else nil.
    init?(iso: String) {
        let p = iso.split(separator: "-", omittingEmptySubsequences: false)
        guard p.count == 3, p[0].count == 4, p[1].count == 2, p[2].count == 2,
              let y = Int(p[0]), let m = Int(p[1]), let d = Int(p[2]), (1...12).contains(m), d >= 1,
              d <= JournalDay.days(inMonth: m, year: y) else { return nil }
        self.init(year: y, month: m, day: d)
    }

    static func isLeap(_ y: Int) -> Bool { (y % 4 == 0 && y % 100 != 0) || y % 400 == 0 }
    var isLeapYear: Bool { JournalDay.isLeap(year) }

    static func days(inMonth m: Int, year y: Int) -> Int {
        switch m {
        case 2: return isLeap(y) ? 29 : 28
        case 4, 6, 9, 11: return 30
        default: return 31
        }
    }

    /// 1 for 1 January.
    var dayOfYear: Int { (1..<month).reduce(0) { $0 + JournalDay.days(inMonth: $1, year: year) } + day }

    var description: String { String(format: "%04d-%02d-%02d", year, month, day) }

    static let monthNames = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]

    /// "20 December 2001".
    var longText: String { "\(day) \(JournalDay.monthNames[max(0, min(11, month - 1))]) \(year)" }
}

/// A film of yours released on this day in an earlier year.
struct Anniversary: Hashable {
    var film: OwnFilm
    var released: JournalDay
    var years: Int
    var releasedText: String { released.longText }
}

/// One real reason (a fact) and where it comes from.
struct Reason: Hashable {
    var text: String
    var source: String
}

struct ThreeReasons: Hashable {
    var film: Title
    var reasons: [Reason]
}

/// A filming location from one of your films.
struct PlaceSpot: Hashable {
    var place: FramePlace
    var film: Title
}

/// What the Journal's Home adds from your own films (all optional; each block hides when it has nothing real).
struct JournalExtras: Hashable {
    var doubleFeature: DoubleFeature? = nil
    var unexpected: HiddenGem? = nil
    var reasons: ThreeReasons? = nil
    var places: [PlaceSpot] = []
    var anniversaries: [Anniversary] = []
}

/// The pure part (tested): every block from facts already known.
enum JournalEditionsMath {
    static func floorMod(_ a: Int, _ n: Int) -> Int { n <= 0 ? 0 : ((a % n) + n) % n }

    /// "23,000".
    static func grouped(_ n: Int) -> String {
        let digits = String(abs(n))
        var out = ""
        for (i, ch) in digits.enumerated() {
            if i > 0 && (digits.count - i) % 3 == 0 { out.append(",") }
            out.append(ch)
        }
        return (n < 0 ? "-" : "") + out
    }

    private static func stableSorted<T>(_ list: [T], by less: (T, T) -> Bool) -> [T] {
        list.enumerated().sorted { a, b in
            if less(a.element, b.element) { return true }
            if less(b.element, a.element) { return false }
            return a.offset < b.offset
        }.map(\.element)
    }

    /// Films whose release day is today in an earlier year (29 February counts on 28 February in other years);
    /// round numbers first, then the oldest.
    static func anniversaries(_ films: [OwnFilm], facts: [String: PassportFacts], today: JournalDay) -> [Anniversary] {
        var seen = Set<String>()
        let all = films.compactMap { f -> Anniversary? in
            guard let d = facts[f.imdbId]?.release.flatMap({ JournalDay(iso: $0) }) else { return nil }
            let years = today.year - d.year
            let sameDay = (d.month == today.month && d.day == today.day) ||
                (d.month == 2 && d.day == 29 && !today.isLeapYear && today.month == 2 && today.day == 28)
            return sameDay && years >= 1 ? Anniversary(film: f, released: d, years: years) : nil
        }.filter { seen.insert($0.film.imdbId).inserted }
        return stableSorted(all) { a, b in
            let ra = a.years % 5 == 0, rb = b.years % 5 == 0
            return ra != rb ? ra : a.years > b.years
        }
    }

    /// Two of your films by the same director, one you've watched and one you haven't if possible. `day` turns the
    /// choice daily among the pairs there are.
    static func doubleFeature(_ films: [OwnFilm], facts: [String: PassportFacts], day: Int) -> DoubleFeature? {
        var order: [PassportDirector] = []
        var groups: [PassportDirector: [OwnFilm]] = [:]
        for f in films {
            for d in facts[f.imdbId]?.directors ?? [] {
                if groups[d] == nil { order.append(d) }
                groups[d, default: []].append(f)
            }
        }
        func distinct(_ l: [OwnFilm]) -> [OwnFilm] { var s = Set<String>(); return l.filter { s.insert($0.imdbId).inserted } }
        let keys = stableSorted(order.filter { distinct(groups[$0] ?? []).count >= 2 }) { $0.name < $1.name }
        guard !keys.isEmpty else { return nil }
        let d = keys[floorMod(day, keys.count)]
        let l = distinct(groups[d] ?? [])
        let a = l.first { $0.watched } ?? l[0]
        guard let b = l.first(where: { !$0.watched && $0.imdbId != a.imdbId }) ?? l.first(where: { $0.imdbId != a.imdbId }) else { return nil }
        func key(_ t: Title) -> String { facts[t.id]?.release ?? t.year ?? "9999" }
        let (x, y) = key(b.title) < key(a.title) ? (b.title, a.title) : (a.title, b.title)
        return DoubleFeature(first: x, second: y, link: DoubleFeature.prefix + d.name, personId: d.id)
    }

    /// The feature and another film its director made (from their TMDB credits), when your own films give no pair.
    static func doubleFeatureFromCredits(feature: Title, director: PassportDirector, others: [Title]) -> DoubleFeature? {
        guard let other = others.first(where: { $0.name != feature.name }) else { return nil }
        let (x, y) = (other.year ?? "9999") < (feature.year ?? "9999") ? (other, feature) : (feature, other)
        return DoubleFeature(first: x, second: y, link: DoubleFeature.prefix + director.name, personId: director.id)
    }

    /// A well-rated film few have found that isn't watched or listed; `day` turns the choice.
    static func unexpected(_ gems: [HiddenGem], exclude: Set<Int>, day: Int) -> HiddenGem? {
        let fresh = gems.filter { g in
            let id = Tmdb.parseTitleId(g.title.id)?.1
            return !(id.map { exclude.contains($0) } ?? false) && g.title.background != nil
        }
        return fresh.isEmpty ? nil : fresh[floorMod(day, fresh.count)]
    }

    /// Three real facts for a film, or nil when fewer than three are known.
    static func threeReasons(_ film: Title, facts: PassportFacts?, article: FrameArticle?, watchedByDirector: [Int: Title]) -> ThreeReasons? {
        var out: [Reason] = []
        if let aw = article?.facts.awards, let first = aw.first {
            out.append(Reason(text: aw.count == 1 ? "It won the \(first.name)" + (first.year.map { " (\($0))" } ?? "")
                                                  : "It won \(aw.count) awards, including the \(first.name)",
                              source: "Wikidata"))
        }
        if let f = facts, let vote = f.vote, (f.votes ?? 0) >= 100 {
            out.append(Reason(text: String(format: "Rated %.1f out of 10 by ", vote) + grouped(f.votes ?? 0) + " people on TMDB", source: "TMDB"))
        }
        let directors = facts?.directors ?? []
        let link = directors.lazy.compactMap { d -> (PassportDirector, Title)? in
            guard let t = watchedByDirector[d.id], t.id != film.id else { return nil }
            return (d, t)
        }.first
        if let l = link {
            out.append(Reason(text: "Directed by \(l.0.name), who also made \(l.1.name), which you've watched", source: "TMDB and your history"))
        } else if let w = article?.facts.basedOn.first {
            out.append(Reason(text: "Based on \(w.name)" + (w.authors.first.map { " by \($0.name)" } ?? ""), source: "Wikidata"))
        } else if !directors.isEmpty {
            out.append(Reason(text: "Directed by " + directors.map(\.name).joined(separator: " and "), source: "TMDB"))
        }
        if out.count < 3, let c = article?.facts.composers.first {
            out.append(Reason(text: "Music by \(c.name)", source: "Wikidata"))
        }
        return out.count >= 3 ? ThreeReasons(film: film, reasons: Array(out.prefix(3))) : nil
    }

    /// Filming locations across your films, with pictures first; `day` turns which one leads.
    static func places(_ films: [(Title, FrameArticle?)], day: Int) -> [PlaceSpot] {
        var names = Set<String>()
        let all = films.flatMap { t, a in (a?.facts.places ?? []).map { PlaceSpot(place: $0, film: t) } }.filter { names.insert($0.place.name).inserted }
        let pictured = all.filter { $0.place.image != nil }
        guard !pictured.isEmpty else { return [] }
        let lead = pictured[floorMod(day, pictured.count)]
        var rest = Set<String>()
        return [lead] + Array((pictured + all).filter { $0 != lead && rest.insert($0.place.name).inserted }.prefix(5))
    }

    /// Your films as titles: finished films and listed films, IMDb ids only, artwork from Cinemeta's image host.
    static func ownFilms(watched: [PassportWatched], listed: [Title], facts: [String: PassportFacts]) -> [OwnFilm] {
        let seen = watched.filter { $0.type == .movie }.map { w -> OwnFilm in
            let f = facts[w.imdbId]
            return OwnFilm(title: Title(id: w.imdbId, type: .movie, name: f?.name ?? w.name, poster: poster(w.imdbId),
                                        background: f?.backdrop ?? background(w.imdbId), year: f?.year.map { String($0) }), watched: true)
        }
        let ids = Set(seen.map(\.imdbId))
        return seen + listed.filter { $0.type == .movie && $0.id.hasPrefix("tt") && !ids.contains($0.id) }.map { OwnFilm(title: $0, watched: false) }
    }

    static func poster(_ imdb: String) -> String { "https://images.metahub.space/poster/medium/\(imdb)/img" }
    static func background(_ imdb: String) -> String { "https://images.metahub.space/background/medium/\(imdb)/img" }
}

/// Where the loader's material comes from (TMDB with the user's key, Beyond the Frame), so it can be tested.
struct JournalEditionsSources {
    /// A title's facts from TMDB; nil without a key.
    var facts: (@Sendable (TitleType, String) async -> PassportFacts?)?
    /// One discover page of hidden gems.
    var gems: ((Int) async -> [HiddenGem]?)?
    /// Films a director made, from their TMDB credits.
    var directed: ((Int) async -> [Title])?
    /// Beyond the Frame material already on disk (no network).
    var frameCached: (String) -> FrameArticle?
    /// Beyond the Frame material, fetched when not cached.
    var frameLoad: (String) async -> FrameArticle?

    /// TMDB (only when connected) and the app's Beyond the Frame store.
    static func live(tmdb: Tmdb?) -> JournalEditionsSources {
        var s = JournalEditionsSources(facts: nil, gems: nil, directed: nil,
                                       frameCached: { id in FrameStore.cached(id) },
                                       frameLoad: { id in (try? await FrameStore.load(id)) ?? nil })
        if let a = tmdb, a.isConnected {
            s.facts = { @Sendable type, imdb in (try? await a.passportFacts(type, imdb: imdb)) ?? nil }
            s.gems = { page in try? await a.hiddenGems(page: page) }
            s.directed = { id in (try? await a.directedFilms(personId: id)) ?? [] }
        }
        return s
    }
}

/// Builds the Journal's extra Home blocks once a day (kept in memory; facts and Beyond the Frame material are cached
/// on disk). Network: at most 12 TMDB lookups for films not seen before, one discover page, the feature's director's
/// credits when needed, and Beyond the Frame for at most three films a day (one for the reasons, two for places).
/// Nothing runs on a timer: only when the Journal's Home opens.
final class JournalEditions {
    static let shared = JournalEditions(store: .shared)

    private let store: PassportStore
    private let lock = NSLock()
    private var memo: (String, JournalExtras)?

    init(store: PassportStore) { self.store = store }

    private func remembered(_ key: String) -> JournalExtras? {
        lock.lock(); defer { lock.unlock() }
        return memo?.0 == key ? memo?.1 : nil
    }

    private func remember(_ key: String, _ e: JournalExtras) { lock.lock(); memo = (key, e); lock.unlock() }

    /// Call off the main thread (it reads small files).
    func load(watched: [PassportWatched], listed: [Title], feature: Title?, sources: JournalEditionsSources,
              today: JournalDay) async -> JournalExtras {
        let key = "\(today)|\(listed.count)|\(feature?.id ?? "")"
        if let m = remembered(key) { return m }
        let day = today.dayOfYear
        let listedFilms = listed.filter { $0.type == .movie && $0.id.hasPrefix("tt") }
        var toLook = watched.filter { $0.type == .movie } + listedFilms.map { PassportWatched(imdbId: $0.id, type: .movie, name: $0.name) }
        if let f = feature, f.type == .movie, f.id.hasPrefix("tt") { toLook.append(PassportWatched(imdbId: f.id, type: .movie, name: f.name)) }
        let facts: [String: PassportFacts]
        if let lookup = sources.facts { facts = await store.fill(toLook, max: 12, lookup: lookup) } else { facts = store.cached() }
        let films = JournalEditionsMath.ownFilms(watched: watched, listed: listed, facts: facts)

        var double = JournalEditionsMath.doubleFeature(films, facts: facts, day: day)
        if double == nil, let f = feature, let directed = sources.directed, let d = facts[f.id]?.directors.first {
            double = JournalEditionsMath.doubleFeatureFromCredits(feature: f, director: d, others: await directed(d.id))
        }

        let exclude = Set(films.compactMap { facts[$0.imdbId]?.tmdbId })
        var gem: HiddenGem?
        if let gems = sources.gems, let list = await gems(JournalEditionsMath.floorMod(day, 5) + 1) {
            gem = JournalEditionsMath.unexpected(list, exclude: exclude, day: day)
        }

        var articles: [String: FrameArticle?] = [:]
        func article(_ id: String, fetch: Bool) async -> FrameArticle? {
            if let a = articles[id] { return a }
            var a = sources.frameCached(id)
            if a == nil && fetch { a = await sources.frameLoad(id) }
            articles[id] = .some(a)
            return a
        }
        // Network for Beyond the Frame: one film for the reasons, two for places (the rest from the cache only).
        var fetches = 0
        var attempted = Set<String>()
        var watchedByDirector: [Int: Title] = [:]
        for f in films where f.watched { for d in facts[f.imdbId]?.directors ?? [] { watchedByDirector[d.id] = f.title } }
        let unwatched = films.filter { !$0.watched }
        let shift = JournalEditionsMath.floorMod(day, unwatched.count)
        let candidates = Array(unwatched.dropFirst(shift)) + Array(unwatched.prefix(shift))
        var reasons: ThreeReasons?
        for f in candidates.prefix(3) {
            let fetch = fetches < 1 && articles[f.imdbId] == nil && sources.frameCached(f.imdbId) == nil
            if fetch { fetches += 1; attempted.insert(f.imdbId) }
            let a = await article(f.imdbId, fetch: fetch)
            reasons = JournalEditionsMath.threeReasons(f.title, facts: facts[f.imdbId], article: a, watchedByDirector: watchedByDirector)
            if reasons != nil { break }
        }

        for f in films { _ = await article(f.imdbId, fetch: false) }
        func known() -> [(Title, FrameArticle?)] { films.map { ($0.title, articles[$0.imdbId] ?? nil) } }
        var places = JournalEditionsMath.places(known(), day: day)
        if places.isEmpty {
            for f in films.filter({ (articles[$0.imdbId] ?? nil) == nil && !attempted.contains($0.imdbId) }).prefix(2) { articles[f.imdbId] = .some(await sources.frameLoad(f.imdbId)) }
            places = JournalEditionsMath.places(known(), day: day)
        }

        let out = JournalExtras(doubleFeature: double, unexpected: gem, reasons: reasons, places: places,
                                anniversaries: JournalEditionsMath.anniversaries(films, facts: facts, today: today))
        remember(key, out)
        return out
    }
}
