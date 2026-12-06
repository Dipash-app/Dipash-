import Foundation

/// One title you watched, as the Cinema passport counts it: a finished film, or a series with a finished episode.
struct PassportWatched: Hashable {
    var imdbId: String
    var type: TitleType
    var name: String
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
        let films = done.filter { !$0.key.contains(":") }.map { PassportWatched(imdbId: $0.key, type: .movie, name: $0.title.name) }
        let shows = done.filter { $0.key.contains(":") }.map { PassportWatched(imdbId: String($0.key.split(separator: ":")[0]), type: .series, name: $0.title.name) }
        var seen = Set<String>()
        return (films + shows).filter { seen.insert($0.imdbId).inserted }
    }

    private static func counts<K: Hashable>(_ keys: [K]) -> [(K, Int)] {
        var order: [K] = []
        var n: [K: Int] = [:]
        for k in keys { if n[k] == nil { order.append(k) }; n[k, default: 0] += 1 }
        return order.map { ($0, n[$0] ?? 0) }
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

/// Where each watched title comes from, kept in a small file so the passport opens instantly and each title is
/// looked up only once (Android `PassportRepository`, the same "passport.json" shape).
final class PassportStore {
    private let file: URL
    private let lock = NSLock()

    init(dir: URL) { file = dir.appendingPathComponent("passport.json") }

    func cached() -> [String: TitleFacts] {
        lock.lock(); defer { lock.unlock() }
        guard let d = try? Data(contentsOf: file), let o = (try? JSONSerialization.jsonObject(with: d)) as? JSONObject else { return [:] }
        var out: [String: TitleFacts] = [:]
        for (k, v) in o {
            guard let f = v as? JSONObject else { continue }
            out[k] = TitleFacts(countries: f.strings("countries"), language: f.str("language"), year: f.int("year"))
        }
        return out
    }

    func save(_ map: [String: TitleFacts]) {
        var root: JSONObject = [:]
        for (k, f) in map {
            var o: JSONObject = ["countries": f.countries]
            if let l = f.language { o["language"] = l }
            if let y = f.year { o["year"] = y }
            root[k] = o
        }
        lock.lock(); defer { lock.unlock() }
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? StableJSON.data(root).write(to: file, options: .atomic)
    }

    /// Looks up at most `max` titles not seen before, four at a time, saves them and returns everything known.
    func fill(_ watched: [PassportWatched], max: Int = 80, lookup: @escaping @Sendable (TitleType, String) async -> TitleFacts?) async -> [String: TitleFacts] {
        var cache = cached()
        let missing = Array(watched.filter { cache[$0.imdbId] == nil }.prefix(max))
        guard !missing.isEmpty else { return cache }
        var found = false
        var i = 0
        while i < missing.count {
            let batch = Array(missing[i..<min(i + 4, missing.count)])
            i += 4
            let got = await withTaskGroup(of: (String, TitleFacts?).self) { g -> [(String, TitleFacts?)] in
                for w in batch { g.addTask { (w.imdbId, await lookup(w.type, w.imdbId)) } }
                var r: [(String, TitleFacts?)] = []
                for await x in g { r.append(x) }
                return r
            }
            for (id, f) in got { if let f = f { cache[id] = f; found = true } }
        }
        if found { save(cache) }
        return cache
    }
}
