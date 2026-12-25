import Foundation

// Ready-made Home rows (Android 2.13.16 Discovery a and c, core/data/home/ReadyRows.kt): off until the user adds them in
// Organise Home rows, each with a one-line description and its source named. Names say only what the source's ordering
// guarantees: "Top-rated" is Cinemeta's IMDb-rating catalogue, "Popular" is Cinemeta's popular list.

/// Where a ready-made row's titles come from. Named on the row, so it's never a mystery.
enum ReadySource: String {
    case cinemeta = "Cinemeta"
    case tmdb = "TMDB"
    var label: String { rawValue }
    var needsKey: Bool { self == .tmdb }
}

/// How a ready-made row asks its source for titles: one listing call (three pages for TMDB), nothing scraped.
enum ReadyQuery: Equatable {
    /// A Cinemeta catalogue ("top": popular; "imdbRating": by IMDb rating), in one genre or all.
    case cinemeta(TitleType, String, String?)
    /// TMDB discover with these filters, on the user's own key.
    case tmdbDiscover(TitleType, [String: String])
    /// TMDB's well-rated, little-seen films (the same query as The Unexpected Pick).
    case tmdbGems
    /// TMDB's best-rated films of a span of years.
    case tmdbBestOf(Int, Int)
    /// Films made in a country (TMDB origin country), most popular on TMDB first. The country is the row's setting.
    case tmdbFromCountry
}

struct ReadyRow: Equatable, Identifiable {
    var id: String
    var name: String
    var line: String
    var source: ReadySource
    var query: ReadyQuery
    var info: RowInfo { RowInfo(id: id, defaultName: name, from: source.label) }
}

/// What a ready-made row has to show.
enum ReadyState: Equatable {
    case loading
    case loaded([Title])
    /// A TMDB row with no key: it says so instead of showing empty.
    case needsKey
    /// Couldn't load (offline, or the source failed) and nothing was kept from before.
    case unavailable
}

enum ReadyRows {
    static let prefix = "ready:"
    /// A row left with fewer titles than this (after leaving out ones shown above it) isn't shown.
    static let minimum = 6
    /// TMDB keyword "based on true story".
    static let trueStoryKeyword = "9672"
    /// "Popular films from …": the country comes from the phone's region setting unless the user picks another.
    static let region = "ready:region"

    static let all: [ReadyRow] = [
        ReadyRow(id: "ready:comedy", name: "Top-rated comedies", line: "Comedies, highest IMDb rating first.", source: .cinemeta, query: .cinemeta(.movie, "imdbRating", "Comedy")),
        ReadyRow(id: "ready:thriller", name: "Popular thrillers", line: "Thrillers, most popular on Cinemeta first.", source: .cinemeta, query: .cinemeta(.movie, "top", "Thriller")),
        ReadyRow(id: "ready:animation", name: "Top-rated animation", line: "Animated films, highest IMDb rating first.", source: .cinemeta, query: .cinemeta(.movie, "imdbRating", "Animation")),
        ReadyRow(id: "ready:scifi", name: "Top-rated science fiction", line: "Science fiction, highest IMDb rating first.", source: .cinemeta, query: .cinemeta(.movie, "imdbRating", "Sci-Fi")),
        ReadyRow(id: "ready:docs", name: "Top-rated documentaries", line: "Documentaries, highest IMDb rating first.", source: .cinemeta, query: .cinemeta(.movie, "imdbRating", "Documentary")),
        ReadyRow(id: "ready:horror", name: "Popular horror", line: "Horror, most popular on Cinemeta first.", source: .cinemeta, query: .cinemeta(.movie, "top", "Horror")),
        ReadyRow(id: "ready:family", name: "Popular family films", line: "Family films, most popular on Cinemeta first.", source: .cinemeta, query: .cinemeta(.movie, "top", "Family")),
        ReadyRow(id: "ready:crime-series", name: "Popular crime series", line: "Crime series, most popular on Cinemeta first.", source: .cinemeta, query: .cinemeta(.series, "top", "Crime")),
        ReadyRow(id: "ready:top-series", name: "Top-rated series", line: "Series, highest IMDb rating first.", source: .cinemeta, query: .cinemeta(.series, "imdbRating", nil)),
        ReadyRow(id: "ready:short", name: "Under 90 minutes", line: "Films rated 7 or more that run 60 to 90 minutes.", source: .tmdb, query: .tmdbDiscover(.movie, [
            "with_runtime.gte": "60", "with_runtime.lte": "90", "vote_average.gte": "7", "vote_count.gte": "300", "sort_by": "popularity.desc"])),
        ReadyRow(id: "ready:gems", name: "Well loved, little seen", line: "Rated 7.3 or more by a few hundred to a few thousand people.", source: .tmdb, query: .tmdbGems),
        ReadyRow(id: "ready:1990s", name: "Best of the 1990s", line: "The best-rated films released 1990 to 1999.", source: .tmdb, query: .tmdbBestOf(1990, 1999)),
        ReadyRow(id: "ready:1980s", name: "Best of the 1980s", line: "The best-rated films released 1980 to 1989.", source: .tmdb, query: .tmdbBestOf(1980, 1989)),
        ReadyRow(id: "ready:true", name: "Based on a true story", line: "Films TMDB tags as based on a true story, most voted first.", source: .tmdb, query: .tmdbDiscover(.movie, [
            "with_keywords": trueStoryKeyword, "vote_count.gte": "500", "sort_by": "vote_count.desc"])),
        ReadyRow(id: region, name: "Popular films from your country", line: "Made in your country, most popular on TMDB first.", source: .tmdb, query: .tmdbFromCountry),
        ReadyRow(id: "ready:limited", name: "Limited series", line: "Miniseries rated 7 or more, most popular first.", source: .tmdb, query: .tmdbDiscover(.series, [
            "with_type": "2", "vote_average.gte": "7", "vote_count.gte": "100", "sort_by": "popularity.desc"])),
    ]

    static func of(_ id: String) -> ReadyRow? { all.first { $0.id == id } }
    static func isReady(_ id: String) -> Bool { id.hasPrefix(prefix) }

    // ---------- The country row ----------

    /// The phone's region (Settings → General → Language & Region), never its location. Replaced in tests.
    nonisolated(unsafe) static var deviceCountry: () -> String = {
        #if canImport(Darwin)
        return Locale.current.region?.identifier ?? ""
        #else
        return Locale.current.regionCode ?? ""
        #endif
    }

    /// Every two-letter country code this device knows.
    static let countries: Set<String> = {
        #if canImport(Darwin)
        let codes = Locale.Region.isoRegions.map(\.identifier)
        #else
        let codes = Locale.isoRegionCodes
        #endif
        return Set(codes.filter { $0.count == 2 && $0.allSatisfy { $0.isLetter } }.map { $0.uppercased() })
    }()

    static func validCountry(_ code: String?) -> String? {
        guard let c = code?.uppercased(), c.count == 2, countries.contains(c) else { return nil }
        return c
    }

    /// The row's country: the user's pick, else the phone's region, else the United States (said so in Organise).
    static func countryOf(_ layout: HomeLayout) -> String {
        validCountry(layout.argOf(region)) ?? validCountry(deviceCountry()) ?? "US"
    }

    static func countryName(_ code: String) -> String {
        let n = Locale.current.localizedString(forRegionCode: code) ?? ""
        return n.isEmpty ? code : n
    }

    /// Named for what TMDB gives: films made there, by TMDB's (worldwide) popularity, not what people there watch.
    static func regionRow(_ country: String) -> ReadyRow {
        var r = of(region)!
        let n = countryName(country)
        r.name = "Popular films from \(n)"
        r.line = "Made in \(n), most popular on TMDB first."
        return r
    }

    /// After the country in Organise: where it came from, said truly for this device.
    static func regionNote(_ country: String, fromDevice: Bool) -> String {
        guard fromDevice else { return "" }
        return validCountry(deviceCountry()) == country ? " (this phone's region)" : " (no region set on this phone)"
    }

    struct Country: Hashable, Identifiable {
        var code: String
        var name: String
        var id: String { code }
    }

    /// Every country by name, for the picker.
    static func countryList() -> [Country] {
        countries.map { Country(code: $0, name: countryName($0)) }.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
    }

    // ---------- No repeats ----------

    /// What a retry keeps: rows already loaded, and rows still loading (so a retry never starts a second request).
    static func keepOnRetry(_ m: [String: ReadyState]) -> [String: ReadyState] {
        m.filter { if case .loaded = $0.value { return true }; return $0.value == .loading }
    }

    /// The same film under a Cinemeta id and a TMDB id: name and year, the way people see them.
    static func sameKey(_ t: Title) -> String {
        String(t.name.lowercased().filter { $0.isLetter || $0.isNumber }) + "|" + String((t.year ?? "").prefix(4))
    }

    /// Leaves out what's already shown above the row (`shown`: sameKeys of the banner, tonight's film and earlier rows)
    /// and adds what's left to `shown`. Nil when fewer than six remain, so a ready-made row never just repeats Home.
    static func fresh(_ titles: [Title], shown: inout Set<String>) -> [Title]? {
        var seen = Set<String>()
        let out = titles.filter { let k = sameKey($0); return !shown.contains(k) && seen.insert(k).inserted }
        guard out.count >= minimum else { return nil }
        out.forEach { shown.insert(sameKey($0)) }
        return out
    }

    /// The titles each shown ready-made row keeps, in Home's order, after leaving out what's shown above it (`shown`).
    /// A loaded row missing from the answer has all its titles on Home already, and takes no space.
    static func titles(order: [String], ready: [String: ReadyState], shown: Set<String>) -> [String: [Title]] {
        var s = shown
        var out: [String: [Title]] = [:]
        for id in order where isReady(id) {
            if case .loaded(let list) = ready[id], let f = fresh(list, shown: &s) { out[id] = f }
        }
        return out
    }

    static func hiddenByRepeats(_ id: String, ready: [String: ReadyState], titles: [String: [Title]]) -> Bool {
        if case .loaded = ready[id] { return titles[id] == nil }
        return false
    }

    /// Cinemeta's address for a ready-made row.
    static func cinemetaURL(_ type: TitleType, _ catalog: String, _ genre: String?) -> URL? {
        let extra = genre.map { "/genre=" + (HTTP.enc($0)) } ?? ""
        return URL(string: "\(Cinemeta.base)/catalog/\(type.rawValue)/\(catalog)\(extra).json")
    }

    /// TMDB discover's path and query for a row (`page` from 1).
    static func tmdbRequest(_ q: ReadyQuery, country: String, page: Int) -> (path: String, query: [String: String])? {
        var params: [String: String]
        let type: TitleType
        switch q {
        case .tmdbDiscover(let t, let p): type = t; params = p
        case .tmdbFromCountry: type = .movie; params = ["with_origin_country": country, "vote_count.gte": "50", "sort_by": "popularity.desc"]
        case .tmdbGems:
            type = .movie
            params = ["sort_by": "vote_average.desc", "vote_average.gte": "7.3", "vote_count.gte": "300", "vote_count.lte": "4000", "without_genres": "99,10770"]
        case .tmdbBestOf(let from, let to):
            type = .movie
            params = ["sort_by": "vote_average.desc", "vote_count.gte": String(TmdbQuery.bestMinVotes),
                      "primary_release_date.gte": "\(from)-01-01", "primary_release_date.lte": "\(to)-12-31"]
        case .cinemeta: return nil
        }
        params["include_adult"] = "false"
        params["page"] = String(page)
        return ("discover/\(type == .movie ? "movie" : "tv")", params)
    }

    static func tmdbType(_ q: ReadyQuery) -> TitleType {
        if case .tmdbDiscover(let t, _) = q { return t }
        return .movie
    }
}

extension HomeLayout {
    /// Ready-made rows added to Home, in the order they were added.
    var readyAdded: [String] { rows.map(\.id).filter { ReadyRows.of($0) != nil } }

    /// Adds a ready-made row at the end of Home, after every row shown now (`available`).
    func addReady(_ available: [RowInfo], _ id: String) -> HomeLayout { ReadyRows.of(id) == nil ? self : append(available, id) }

    /// Removes a ready-made row from Home entirely (it doesn't keep a place, unlike a hidden row).
    func removeReady(_ id: String) -> HomeLayout { HomeLayout(rows: rows.filter { $0.id != id }) }

    /// An added ready-made row as Home shows it (the country row named after its country).
    func readyRow(_ id: String) -> ReadyRow? { id == ReadyRows.region ? ReadyRows.regionRow(ReadyRows.countryOf(self)) : ReadyRows.of(id) }

    /// The added ready-made rows, as Home rows.
    var readyInfos: [RowInfo] { readyAdded.compactMap { readyRow($0)?.info } }
}

/// A TMDB row: some pages loaded, then one failed. `titles` are what came before it.
struct ReadyPartial: Error { let titles: [Title] }

/// Keeps each ready-made row on the phone for a day (Caches/ready-rows, up to 60 titles), so Home opens at the same speed
/// and an offline Home still shows what was there. At most one load per row per day: one call for a Cinemeta row, up to
/// three page calls for a TMDB row. Each country of the country row is kept apart.
final class ReadyRowsStore: @unchecked Sendable {
    static let pages = 3
    static let dayMs: Int64 = 24 * 60 * 60 * 1000
    /// Titles kept per row: enough to refill it after leaving out what Home already shows.
    static let maxTitles = 60

    let dir: URL
    private let now: () -> Int64
    private let maxAgeMs: Int64
    private let lock = NSLock()

    init(dir: URL, now: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1000) }, maxAgeMs: Int64 = ReadyRowsStore.dayMs) {
        self.dir = dir; self.now = now; self.maxAgeMs = maxAgeMs
    }

    private struct Kept: Codable { var at: Int64; var titles: [Title] }

    /// Loads a row: from the phone's copy when it's under a day old, else from its source.
    func load(_ row: ReadyRow, country: String, hasKey: Bool,
              cinemeta: (URL, TitleType) async throws -> [Title],
              tmdbPage: (String, [String: String], TitleType) async throws -> [Title]) async -> ReadyState {
        if row.source.needsKey && !hasKey { return .needsKey }
        let key = row.query == .tmdbFromCountry ? "\(row.id)-\(country.lowercased())" : row.id
        let kept = read(key)
        if let k = kept, now() - k.at < maxAgeMs { return .loaded(k.titles) }
        var partial = false
        var fetched: [Title]?
        do {
            switch row.query {
            case .cinemeta(let t, let cat, let genre):
                guard let u = ReadyRows.cinemetaURL(t, cat, genre) else { break }
                fetched = try await cinemeta(u, t)
            default:
                fetched = try await ReadyRowsStore.tmdbPages { page in
                    guard let r = ReadyRows.tmdbRequest(row.query, country: country, page: page) else { return [] }
                    return try await tmdbPage(r.path, r.query, ReadyRows.tmdbType(row.query))
                }
            }
        } catch let p as ReadyPartial {
            partial = true
            fetched = p.titles
        } catch {
            fetched = nil
        }
        let usable = Array((fetched ?? []).filter { $0.poster != nil }.prefix(ReadyRowsStore.maxTitles))
        if !usable.isEmpty {
            // A later page failing keeps what the earlier pages gave, kept as already old, so the next load asks again
            // instead of keeping a short row for the whole day (offline, it is still there to show).
            write(key, Kept(at: partial ? now() - maxAgeMs : now(), titles: usable))
            return .loaded(usable)
        }
        if let k = kept { return .loaded(k.titles) }
        return .unavailable
    }

    /// Three pages (about 60 titles), so a row can still fill after leaving out what Home already shows. A page that
    /// fails after one that worked gives what came before it (ReadyPartial).
    static func tmdbPages(_ page: (Int) async throws -> [Title]) async throws -> [Title] {
        var out: [Title] = []
        for p in 1...pages {
            let got: [Title]
            do { got = try await page(p) } catch {
                if error is CancellationError || out.isEmpty { throw error }
                throw ReadyPartial(titles: out)
            }
            if got.isEmpty { break }
            out += got
        }
        return out
    }

    /// Forget kept rows (Settings → clear cache).
    func drop() {
        lock.lock(); defer { lock.unlock() }
        try? FileManager.default.removeItem(at: dir)
    }

    private func file(_ id: String) -> URL {
        let name = String(id.dropFirst(id.hasPrefix(ReadyRows.prefix) ? ReadyRows.prefix.count : 0)).filter { $0.isLetter || $0.isNumber || $0 == "-" }
        return dir.appendingPathComponent(name + ".json")
    }

    private func read(_ id: String) -> Kept? {
        lock.lock(); defer { lock.unlock() }
        guard let d = try? Data(contentsOf: file(id)), let k = try? JSONDecoder().decode(Kept.self, from: d), !k.titles.isEmpty else { return nil }
        return k
    }

    private func write(_ id: String, _ k: Kept) {
        lock.lock(); defer { lock.unlock() }
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        if let d = try? JSONEncoder().encode(k) { try? d.write(to: file(id), options: .atomic) }
    }
}
