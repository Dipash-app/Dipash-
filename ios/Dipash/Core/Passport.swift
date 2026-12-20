import Foundation

/// One title you watched, as the Cinema passport counts it: a finished film, or a series with a finished episode.
struct PassportWatched: Hashable {
    var imdbId: String
    var type: TitleType
    var name: String
    /// When it was finished (milliseconds since 1970), for the collected stamps' dates.
    var at: Double = 0
}

/// A collected stamp: a first (country, decade, language) or a milestone (five by one director, ten not in English),
/// with the film that earned it and when. Only earned stamps exist; nothing to chase (Android `CollectedStamp`).
struct CollectedStamp: Hashable, Identifiable {
    enum Kind: String, Hashable { case country, decade, language, director, world }
    var id: String
    /// What the stamp's centre shows: "JP", "’70s", "KO", "5", "10".
    var mark: String
    var title: String
    var film: String
    /// Milliseconds since 1970.
    var at: Double
    var kind: Kind
}

/// A film's director: TMDB person id and name.
struct PassportDirector: Hashable, Codable {
    var id: Int
    var name: String
}

/// What's kept per title (Android `TitleFacts`): where it comes from, and for the Journal its release date,
/// directors, TMDB id, rating, votes, backdrop and name.
struct PassportFacts: Hashable {
    var countries: [String]
    var language: String?
    var year: Int?
    /// Release date (films) or first air date (series), yyyy-MM-dd: anniversaries.
    var release: String? = nil
    /// Films: their directors. Double feature, "Five by one director".
    var directors: [PassportDirector] = []
    var tmdbId: Int? = nil
    var vote: Double? = nil
    var votes: Int? = nil
    var backdrop: String? = nil
    var name: String? = nil

    init(countries: [String], language: String?, year: Int?, release: String? = nil, directors: [PassportDirector] = [],
         tmdbId: Int? = nil, vote: Double? = nil, votes: Int? = nil, backdrop: String? = nil, name: String? = nil) {
        self.countries = countries; self.language = language; self.year = year; self.release = release; self.directors = directors
        self.tmdbId = tmdbId; self.vote = vote; self.votes = votes; self.backdrop = backdrop; self.name = name
    }

    init(_ basic: TitleFacts) { self.init(countries: basic.countries, language: basic.language, year: basic.year) }

    /// The part the passport's sums use.
    var basic: TitleFacts { TitleFacts(countries: countries, language: language, year: year) }
}

/// One entry of the passport file: the facts, the format version they were saved with and when (ms since 1970).
struct CachedPassportFacts: Hashable {
    var facts: PassportFacts
    var v: Int
    var savedAt: Double
}

/// A stamp: earned, or how far along you are.
struct PassportStamp: Hashable, Identifiable {
    var id: String
    var title: String
    var line: String
    var have: Int
    var need: Int
    var earned: Bool { have >= need }
}

struct PassportSummary: Hashable {
    var films = 0
    var series = 0
    /// ISO country code and titles, most first.
    var countries: [(String, Int)] = []
    /// ISO language code and titles, most first.
    var languages: [(String, Int)] = []
    /// Decade (1990, 2000…) and titles, oldest first.
    var decades: [(Int, Int)] = []
    var stamps: [PassportStamp] = []
    /// Titles not looked up yet (no TMDB key, or still loading).
    var unknown = 0

    static func == (a: PassportSummary, b: PassportSummary) -> Bool {
        a.films == b.films && a.series == b.series && a.countries.map { "\($0.0)\($0.1)" } == b.countries.map { "\($0.0)\($0.1)" }
            && a.languages.map { "\($0.0)\($0.1)" } == b.languages.map { "\($0.0)\($0.1)" } && a.decades.map { $0.0 * 1000 + $0.1 } == b.decades.map { $0.0 * 1000 + $0.1 }
            && a.stamps == b.stamps && a.unknown == b.unknown
    }
    func hash(into h: inout Hasher) { h.combine(films); h.combine(series); h.combine(unknown); h.combine(stamps) }
}

/// The passport's sums (Android `PassportMath`).
enum PassportMath {
    /// Distinct titles from watch history: finished films, and series with at least one finished episode.
    static func watched(_ progress: [Progress]) -> [PassportWatched] {
        let done = progress.filter { $0.finished && $0.key.hasPrefix("tt") }.sorted { $0.updatedAt > $1.updatedAt }
        let films = done.filter { !$0.key.contains(":") }.map {
            PassportWatched(imdbId: $0.key, type: .movie, name: $0.title.name, at: $0.updatedAt.timeIntervalSince1970 * 1000)
        }
        let shows = done.filter { $0.key.contains(":") }.map {
            PassportWatched(imdbId: String($0.key.split(separator: ":")[0]), type: .series, name: $0.title.name, at: $0.updatedAt.timeIntervalSince1970 * 1000)
        }
        var seen = Set<String>()
        return (films + shows).filter { seen.insert($0.imdbId).inserted }
    }

    private static func counts<K: Hashable>(_ keys: [K]) -> [(K, Int)] {
        var order: [K] = []
        var n: [K: Int] = [:]
        for k in keys { if n[k] == nil { order.append(k) }; n[k, default: 0] += 1 }
        return order.map { ($0, n[$0] ?? 0) }
    }

    /// The stamps collected so far, newest first: the first film (finished) from each country, decade and language,
    /// five films by one director, and ten films not in English. Films only; each stamp names the film that earned it.
    static func collected(_ watched: [PassportWatched], facts: [String: PassportFacts]) -> [CollectedStamp] {
        let films = watched.filter { $0.type == .movie }.compactMap { w in facts[w.imdbId].map { (w, $0) } }
            .enumerated().sorted { $0.element.0.at != $1.element.0.at ? $0.element.0.at < $1.element.0.at : $0.offset < $1.offset }.map(\.element)
        var out: [CollectedStamp] = []
        var seenCountry = Set<String>(), seenDecade = Set<Int>(), seenLang = Set<String>()
        var byDirector: [Int: Int] = [:]
        var world = 0
        for (w, f) in films {
            for c in f.countries where seenCountry.insert(c).inserted {
                out.append(CollectedStamp(id: "country:\(c)", mark: c.uppercased(), title: "First from \(countryName(c))", film: w.name, at: w.at, kind: .country))
            }
            if let y = f.year {
                let d = y / 10 * 10
                if seenDecade.insert(d).inserted {
                    out.append(CollectedStamp(id: "decade:\(d)", mark: "’" + String(format: "%02d", d % 100) + "s", title: "First from the \(d)s",
                                              film: w.name, at: w.at, kind: .decade))
                }
            }
            if let l = f.language, l != "xx" {
                if seenLang.insert(l).inserted {
                    out.append(CollectedStamp(id: "language:\(l)", mark: l.uppercased(), title: "First in \(languageName(l))", film: w.name, at: w.at, kind: .language))
                }
                if l != "en" {
                    world += 1
                    if world == 10 { out.append(CollectedStamp(id: "world10", mark: "10", title: "Ten films not in English", film: w.name, at: w.at, kind: .world)) }
                }
            }
            for d in f.directors {
                let n = (byDirector[d.id] ?? 0) + 1
                byDirector[d.id] = n
                if n == 5 { out.append(CollectedStamp(id: "director:\(d.id)", mark: "5", title: "Five by \(d.name)", film: w.name, at: w.at, kind: .director)) }
            }
        }
        return out.enumerated().sorted { $0.element.at != $1.element.at ? $0.element.at > $1.element.at : $0.offset < $1.offset }.map(\.element)
    }

    static func summarize(_ watched: [PassportWatched], facts: [String: PassportFacts]) -> PassportSummary {
        summarize(watched, facts: facts.mapValues(\.basic))
    }

    static func summarize(_ watched: [PassportWatched], facts: [String: TitleFacts]) -> PassportSummary {
        let known = watched.compactMap { w in facts[w.imdbId].map { (w, $0) } }
        let countries = counts(known.flatMap { $0.1.countries }).enumerated().sorted { $0.element.1 != $1.element.1 ? $0.element.1 > $1.element.1 : $0.offset < $1.offset }.map(\.element)
        let languages = counts(known.compactMap { $0.1.language }).enumerated().sorted { $0.element.1 != $1.element.1 ? $0.element.1 > $1.element.1 : $0.offset < $1.offset }.map(\.element)
        let decades = counts(known.compactMap { $0.1.year.map { $0 / 10 * 10 } }).sorted { $0.0 < $1.0 }
        let films = watched.filter { $0.type == .movie }.count
        let series = watched.filter { $0.type == .series }.count
        let nonEnglish = known.filter { $0.1.language != nil && $0.1.language != "en" }.count
        let classics = known.filter { ($0.1.year ?? 9999) < 1970 }.count
        let stamps = [
            PassportStamp(id: "first", title: "First ticket", line: "Finish your first film", have: films, need: 1),
            PassportStamp(id: "films10", title: "Regular", line: "Finish 10 films", have: films, need: 10),
            PassportStamp(id: "films50", title: "Cinephile", line: "Finish 50 films", have: films, need: 50),
            PassportStamp(id: "films100", title: "Centurion", line: "Finish 100 films", have: films, need: 100),
            PassportStamp(id: "series5", title: "Binge", line: "Watch 5 series", have: series, need: 5),
            PassportStamp(id: "countries3", title: "Traveller", line: "Titles from 3 countries", have: countries.count, need: 3),
            PassportStamp(id: "countries10", title: "Globetrotter", line: "Titles from 10 countries", have: countries.count, need: 10),
            PassportStamp(id: "countries25", title: "World citizen", line: "Titles from 25 countries", have: countries.count, need: 25),
            PassportStamp(id: "languages3", title: "Polyglot", line: "Titles in 3 languages", have: languages.count, need: 3),
            PassportStamp(id: "languages6", title: "Babel", line: "Titles in 6 languages", have: languages.count, need: 6),
            PassportStamp(id: "world", title: "Beyond English", line: "5 titles not in English", have: nonEnglish, need: 5),
            PassportStamp(id: "decades4", title: "Time traveller", line: "Titles from 4 decades", have: decades.count, need: 4),
            PassportStamp(id: "classic", title: "Golden age", line: "A title from before 1970", have: classics, need: 1),
        ]
        return PassportSummary(films: films, series: series, countries: countries, languages: languages, decades: decades, stamps: stamps,
                               unknown: watched.count - known.count)
    }

    static func countryName(_ code: String) -> String { Locale(identifier: "en_US").localizedString(forRegionCode: code) ?? code }
    static func languageName(_ code: String) -> String { Locale(identifier: "en_US").localizedString(forLanguageCode: code) ?? code }

    /// The country's flag as emoji (regional indicator letters).
    static func flag(_ code: String) -> String {
        let up = code.uppercased()
        guard up.count == 2, up.unicodeScalars.allSatisfy({ $0.value >= 65 && $0.value <= 90 }) else { return "🌐" }
        return String(String.UnicodeScalarView(up.unicodeScalars.compactMap { Unicode.Scalar(0x1F1E6 + $0.value - 65) }))
    }
}

/// Where each watched (or listed) title comes from, kept in a small file so the passport and the Journal open instantly
/// and each title is looked up only once, and again after `refreshMs` so changed release dates come through (Android
/// `PassportRepository` and `PassportStore`, the same "passport.json" shape). Version 2 adds release date, directors,
/// votes and pictures; entries saved by an older version (no "v") still load and are looked up again.
final class PassportStore {
    static let version = 2
    /// 60 days.
    static let refreshMs: Double = 60 * 24 * 60 * 60 * 1000

    /// The app's file (Application Support/Dipash/passport.json).
    static let shared: PassportStore = {
        let base = (FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory)
            .appendingPathComponent("Dipash", isDirectory: true)
        return PassportStore(dir: base)
    }()

    private let file: URL
    private let clock: () -> Double
    private let lock = NSLock()

    init(dir: URL, clock: @escaping () -> Double = { Date().timeIntervalSince1970 * 1000 }) {
        file = dir.appendingPathComponent("passport.json")
        self.clock = clock
    }

    /// Every entry with its version and date.
    func entries() -> [String: CachedPassportFacts] {
        lock.lock(); defer { lock.unlock() }
        guard let d = try? Data(contentsOf: file) else { return [:] }
        return PassportStore.decode(d)
    }

    /// Facts known so far, without network.
    func cached() -> [String: PassportFacts] { entries().mapValues(\.facts) }

    /// Saves plain facts (countries, language, year) as entries of the first version, so they're looked up again.
    func save(_ map: [String: TitleFacts]) {
        let now = clock()
        write(map.mapValues { CachedPassportFacts(facts: PassportFacts($0), v: 1, savedAt: now) })
    }

    func write(_ map: [String: CachedPassportFacts]) {
        lock.lock(); defer { lock.unlock() }
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? StableJSON.data(PassportStore.encode(map)).write(to: file, options: .atomic)
    }

    /// Whether an entry should be looked up again: missing, from an older version, or older than 60 days.
    static func stale(_ c: CachedPassportFacts?, now: Double) -> Bool {
        guard let c = c else { return true }
        let age = now - c.savedAt
        return c.v < version || age < 0 || age > refreshMs
    }

    /// Looks up at most `max` titles not seen before (or stale), four at a time, saves them and returns everything known.
    func fill(_ watched: [PassportWatched], max: Int = 80,
              lookup: @escaping @Sendable (TitleType, String) async -> PassportFacts?) async -> [String: PassportFacts] {
        var cache = entries()
        let now = clock()
        var seen = Set<String>()
        let missing = Array(watched.filter { PassportStore.stale(cache[$0.imdbId], now: now) && seen.insert($0.imdbId).inserted }.prefix(max))
        guard !missing.isEmpty else { return cache.mapValues(\.facts) }
        var found = false
        var i = 0
        while i < missing.count {
            let batch = Array(missing[i..<min(i + 4, missing.count)])
            i += 4
            let got = await withTaskGroup(of: (String, PassportFacts?).self) { g -> [(String, PassportFacts?)] in
                for w in batch { g.addTask { (w.imdbId, await lookup(w.type, w.imdbId)) } }
                var r: [(String, PassportFacts?)] = []
                for await x in g { r.append(x) }
                return r
            }
            for (id, f) in got { if let f = f { cache[id] = CachedPassportFacts(facts: f, v: PassportStore.version, savedAt: now); found = true } }
        }
        if found { write(cache) }
        return cache.mapValues(\.facts)
    }

    // ---------- The file's format (pure, tested) ----------

    static func encode(_ map: [String: CachedPassportFacts]) -> JSONObject {
        var root: JSONObject = [:]
        for (k, c) in map {
            let f = c.facts
            var o: JSONObject = ["countries": f.countries, "v": c.v, "at": Int64(c.savedAt)]
            if let l = f.language { o["language"] = l }
            if let y = f.year { o["year"] = y }
            if let r = f.release { o["release"] = r }
            if let t = f.tmdbId { o["tmdb"] = t }
            if let v = f.vote { o["vote"] = v }
            if let n = f.votes { o["votes"] = n }
            if let b = f.backdrop { o["backdrop"] = b }
            if let n = f.name { o["name"] = n }
            if !f.directors.isEmpty { o["directors"] = f.directors.map { ["id": $0.id, "name": $0.name] as JSONObject } }
            root[k] = o
        }
        return root
    }

    static func decode(_ data: Data) -> [String: CachedPassportFacts] {
        guard let o = (try? JSONSerialization.jsonObject(with: data)) as? JSONObject else { return [:] }
        var out: [String: CachedPassportFacts] = [:]
        for (k, v) in o {
            guard let f = v as? JSONObject else { continue }
            let directors = f.objs("directors").compactMap { d -> PassportDirector? in
                guard let id = d.int("id"), let n = d.str("name") else { return nil }
                return PassportDirector(id: id, name: n)
            }
            let facts = PassportFacts(countries: f.strings("countries"), language: f.str("language"), year: f.int("year"), release: f.str("release"),
                                      directors: directors, tmdbId: f.int("tmdb"), vote: f.double("vote"), votes: f.int("votes"),
                                      backdrop: f.str("backdrop"), name: f.str("name"))
            out[k] = CachedPassportFacts(facts: facts, v: f.int("v") ?? 1, savedAt: f.double("at") ?? 0)
        }
        return out
    }
}
