import Foundation

/// The six moods Discover offers, the same as Android (feature/discover/Discover.kt `Mood`).
enum Mood: String, CaseIterable, Hashable {
    case thrilling = "Thrilling", peaceful = "Peaceful", emotional = "Emotional", extraordinary = "Extraordinary", funny = "Funny", mysterious = "Mysterious"

    var title: String { "Something \(rawValue.lowercased())" }
    var line: String {
        switch self {
        case .thrilling: return "Pulse-racing and tense"
        case .peaceful: return "Gentle, warm, unhurried"
        case .emotional: return "Stories that stay with you"
        case .extraordinary: return "Other worlds, big ideas"
        case .funny: return "Pure, easy joy"
        case .mysterious: return "Secrets and slow reveals"
        }
    }
    var genres: [String] {
        switch self {
        case .thrilling: return ["Thriller", "Action"]
        case .peaceful: return ["Family", "Animation"]
        case .emotional: return ["Drama", "Romance"]
        case .extraordinary: return ["Sci-Fi", "Fantasy"]
        case .funny: return ["Comedy"]
        case .mysterious: return ["Mystery", "Crime"]
        }
    }
}

/// "Best of" one year ("2025") or a decade ("2010s"), optionally in one genre. Android's Browse.kt `BestOf`.
struct BestOf: Hashable {
    var key: String
    var from: Int
    var to: Int
    var genre: String?

    var label: String { from == to ? "Best of \(from)" : "Best of the \(from)s" }

    /// Without TMDB, a Cinemeta year list is kept to titles rated this high or better.
    static let fallbackMinRating = 7.0

    static func parse(_ key: String, genre: String? = nil, now: Int = Browse.currentYear()) -> BestOf? {
        if key.hasSuffix("s") {
            guard let start = Int(key.dropLast()), start % 10 == 0 else { return nil }
            return BestOf(key: key, from: start, to: min(start + 9, now), genre: genre)
        }
        guard let y = Int(key) else { return nil }
        return BestOf(key: key, from: y, to: y, genre: genre)
    }

    /// The Year menu: this year back to 2000 one by one, then decades back to the 1950s.
    static func choices(now: Int = Browse.currentYear()) -> [String] {
        let years = (2000...max(2000, now)).reversed().map(String.init)
        let lastDecade = (now / 10) * 10 - 10
        let decades = stride(from: lastDecade, through: 1950, by: -10).map { "\($0)s" }
        return years + decades
    }
}

/// One list Discover can show: Cinemeta's, a streaming service, an add-on catalog, a mood, a decade or a language.
struct CatalogChoice: Hashable, Identifiable {
    enum Source: Hashable {
        /// `.top` is Popular, `.imdbRating` Top Rated.
        case cinemeta(Cinemeta.Feed)
        /// "New this year".
        case new
        case provider(id: Int, name: String)
        case addon(base: String, id: String)
        case mood(Mood)
        case decade(Int)
        case language(String)
    }
    var source: Source
    var label: String
    /// Genres the list can be narrowed by (empty: the Genre menu is greyed out).
    var genres: [String]

    var id: String {
        switch source {
        case .cinemeta(let f): return "cinemeta:\(f.rawValue)"
        case .new: return "new"
        case .provider(let i, _): return "provider:\(i)"
        case .addon(let b, let i): return "\(b)|\(i)"
        case .mood(let m): return "mood:\(m.rawValue)"
        case .decade(let d): return "decade:\(d)"
        case .language(let l): return "language:\(l)"
        }
    }

    static func popular(_ type: TitleType) -> CatalogChoice { CatalogChoice(source: .cinemeta(.top), label: "Popular", genres: Browse.genres(type)) }
    static func topRated(_ type: TitleType) -> CatalogChoice { CatalogChoice(source: .cinemeta(.imdbRating), label: "Top Rated", genres: Browse.genres(type)) }
    static let newThisYear = CatalogChoice(source: .new, label: "New this year", genres: [])
}

/// A streaming service TMDB (via JustWatch) lists for a region.
struct WatchProvider: Hashable, Identifiable {
    var id: Int
    var name: String
    var logo: String?
}

/// One heading of the List menu and its entries.
struct CatalogSection: Identifiable {
    var title: String?
    var choices: [CatalogChoice]
    var id: String { title ?? "" }
}

/// What the grid shows: a list, or "Best of" a year (which overrides the list), narrowed by genre where allowed.
struct BrowseSpec: Hashable {
    var type: TitleType
    var choice: CatalogChoice
    var genre: String?
    var best: BestOf?
    var region: String

    /// Popular, Top Rated, streaming services and Best of can be narrowed by genre (and add-on catalogs that list genres).
    var genreEnabled: Bool {
        if best != nil { return true }
        switch choice.source {
        case .cinemeta, .provider: return true
        case .addon: return !choice.genres.isEmpty
        default: return false
        }
    }

    /// The genre actually applied.
    var appliedGenre: String? { genreEnabled ? genre : nil }

    var typeLabel: String { type == .movie ? "Movies" : "Series" }

    /// The caption under the filters: "Popular Action Movies", "Best Action Movies of 2025", "Something funny · Movies".
    var title: String {
        if let b = best {
            let when = b.from == b.to ? "\(b.from)" : "the \(b.from)s"
            return ["Best", appliedGenre, typeLabel, "of", when].compactMap { $0 }.joined(separator: " ")
        }
        switch choice.source {
        case .cinemeta(.imdbRating): return ["Top Rated", appliedGenre, typeLabel].compactMap { $0 }.joined(separator: " ")
        case .cinemeta: return ["Popular", appliedGenre, typeLabel].compactMap { $0 }.joined(separator: " ")
        case .provider(_, let name): return [name, appliedGenre, typeLabel].compactMap { $0 }.joined(separator: " ")
        case .addon: return appliedGenre.map { "\(choice.label) · \($0)" } ?? choice.label
        default: return "\(choice.label) · \(typeLabel)"
        }
    }
}

/// A TMDB request for one page of a Discover list (Android core/data/metadata/Tmdb.kt).
enum TmdbQuery: Hashable {
    case provider(type: TitleType, id: Int, region: String, genre: String?)
    case language(type: TitleType, code: String)
    case best(type: TitleType, from: Int, to: Int, genre: String?)
    case mood(type: TitleType, genres: [String])

    /// Votes a film needs to count for "Best of" lists (series need half).
    static let bestMinVotes = 200

    var type: TitleType {
        switch self {
        case .provider(let t, _, _, _), .language(let t, _), .best(let t, _, _, _), .mood(let t, _): return t
        }
    }

    /// Path and query for TMDB's /discover, page from 1.
    func request(page: Int) -> (path: String, query: [String: String]) {
        let path = "discover/\(type == .movie ? "movie" : "tv")"
        var q = ["include_adult": "false", "page": String(page)]
        let map = Browse.tmdbGenres(type)
        switch self {
        case .provider(_, let id, let region, let genre):
            q["with_watch_providers"] = String(id)
            q["watch_region"] = region
            q["with_watch_monetization_types"] = "flatrate|free|ads"
            q["sort_by"] = "popularity.desc"
            if let g = genre, let gid = map[g] { q["with_genres"] = String(gid) }
        case .language(_, let code):
            q["with_original_language"] = code
            q["sort_by"] = "popularity.desc"
            q["vote_count.gte"] = "10"
        case .best(_, let from, let to, let genre):
            let date = type == .movie ? "primary_release_date" : "first_air_date"
            q["sort_by"] = "vote_average.desc"
            q["vote_count.gte"] = String(type == .movie ? TmdbQuery.bestMinVotes : TmdbQuery.bestMinVotes / 2)
            q["\(date).gte"] = "\(from)-01-01"
            q["\(date).lte"] = "\(to)-12-31"
            if let g = genre, let gid = map[g] { q["with_genres"] = String(gid) }
        case .mood(_, let genres):
            var seen = Set<Int>()
            let ids = genres.compactMap { map[$0] }.filter { seen.insert($0).inserted }
            q["with_genres"] = ids.map(String.init).joined(separator: "|")
            q["sort_by"] = "popularity.desc"
            q["vote_average.gte"] = "6.8"
            q["vote_count.gte"] = type == .movie ? "300" : "150"
        }
        return (path, q)
    }
}

/// Where pages come from; swapped for fakes in tests.
struct BrowseSources {
    /// A Cinemeta or add-on catalog page (Stremio catalog JSON).
    var catalog: (URL, TitleType) async throws -> [Title]
    /// A TMDB discover page, or nil without a TMDB key.
    var tmdb: ((TmdbQuery, Int) async throws -> [Title])?
    /// IMDb ids of titles already watched, left out of mood lists.
    var seen: Set<String> = []

    static func live(tmdb: Tmdb?, seen: Set<String>) -> BrowseSources {
        let fetchTmdb: ((TmdbQuery, Int) async throws -> [Title])? = tmdb.map { t in { q, page in try await t.discover(q, page: page) } }
        return BrowseSources(
            catalog: { url, type in
                let root = try await HTTP.object(url)
                return root.objs("metas").compactMap { Cinemeta.parseTitle($0, type) }
            },
            tmdb: fetchTmdb,
            seen: seen
        )
    }
}

/// Pages through one or more feeds for a `BrowseSpec`, interleaving them and dropping duplicates (Android's BrowsePager).
final class BrowsePager {
    enum Feed: Hashable {
        case cinemeta(Cinemeta.Feed, genre: String?)
        case year(Int)
        case addon(base: String, id: String, genre: String?)
        case tmdb(TmdbQuery)
    }

    let spec: BrowseSpec
    let feeds: [Feed]
    private(set) var items: [Title] = []
    private(set) var ended = false
    private var skips: [Int]
    private var exhausted: [Bool]
    private var tmdbPage = 0
    /// Moods without TMDB: rated 6.5+ where a rating is known, and nothing already watched.
    private let moodFilter: Bool
    /// "Best of" without TMDB: Cinemeta year lists kept to 7.0+ (and the genre, if one is picked).
    private let fallbackBest: BestOf?

    init(spec: BrowseSpec, tmdbConnected: Bool, now: Int = Browse.currentYear()) {
        self.spec = spec
        let type = spec.type
        var moodFilter = false
        var fallbackBest: BestOf?
        var f: [Feed]
        if let b = spec.best {
            if tmdbConnected { f = [.tmdb(.best(type: type, from: b.from, to: b.to, genre: spec.appliedGenre))] }
            else {
                f = (b.from...max(b.from, b.to)).reversed().map { .year($0) }
                fallbackBest = BestOf(key: b.key, from: b.from, to: b.to, genre: spec.appliedGenre)
            }
        } else {
            switch spec.choice.source {
            case .cinemeta(let feed): f = [.cinemeta(feed, genre: spec.appliedGenre)]
            case .new: f = [.year(now)]
            case .provider(let id, _): f = [.tmdb(.provider(type: type, id: id, region: spec.region, genre: spec.appliedGenre))]
            case .addon(let base, let id): f = [.addon(base: base, id: id, genre: spec.appliedGenre)]
            case .language(let code): f = [.tmdb(.language(type: type, code: code))]
            case .decade(let start): f = (start...(start + 9)).filter { $0 <= now }.map { .year($0) }
            case .mood(let m):
                if tmdbConnected { f = [.tmdb(.mood(type: type, genres: m.genres))] }
                else { f = m.genres.map { .cinemeta(.top, genre: $0) }; moodFilter = true }
            }
        }
        feeds = f
        self.moodFilter = moodFilter
        self.fallbackBest = fallbackBest
        skips = Array(repeating: 0, count: f.count)
        exhausted = Array(repeating: false, count: f.count)
        if f.isEmpty { ended = true }
    }

    static func url(_ feed: Feed, type: TitleType, skip: Int) -> URL? {
        var extras: [String] = []
        let path: String
        switch feed {
        case .cinemeta(let f, let genre):
            path = "\(Cinemeta.base)/catalog/\(type.rawValue)/\(f.rawValue)"
            if let g = genre { extras.append("genre=\(HTTP.enc(g))") }
        case .year(let y):
            path = "\(Cinemeta.base)/catalog/\(type.rawValue)/year"
            extras.append("genre=\(y)")
        case .addon(let base, let id, let genre):
            path = "\(base)/catalog/\(type.rawValue)/\(HTTP.enc(id))"
            if let g = genre { extras.append("genre=\(HTTP.enc(g))") }
        case .tmdb:
            return nil
        }
        if skip > 0 { extras.append("skip=\(skip)") }
        return URL(string: extras.isEmpty ? "\(path).json" : "\(path)/\(extras.joined(separator: "&")).json")
    }

    /// Loads the next page of every feed; returns only the titles new to the grid.
    @discardableResult
    func next(_ sources: BrowseSources) async throws -> [Title] {
        guard !ended else { return [] }
        let type = spec.type
        var pages: [[Title]] = Array(repeating: [], count: feeds.count)
        var usedTmdb = false
        let page = tmdbPage + 1
        try await withThrowingTaskGroup(of: (Int, [Title]).self) { group in
            for (i, feed) in feeds.enumerated() where !exhausted[i] {
                if case .tmdb(let q) = feed {
                    guard let t = sources.tmdb else { throw DipashError.message("Add your TMDB key in Settings → Metadata") }
                    usedTmdb = true
                    group.addTask { (i, try await t(q, page)) }
                } else if let u = BrowsePager.url(feed, type: type, skip: skips[i]) {
                    let fetch = sources.catalog
                    group.addTask { (i, try await fetch(u, type)) }
                }
            }
            for try await (i, p) in group { pages[i] = p }
        }
        if usedTmdb { tmdbPage += 1 }
        for (i, p) in pages.enumerated() {
            skips[i] += p.count
            if p.isEmpty { exhausted[i] = true }
        }
        var known = Set(items.map(\.id))
        let unique = Browse.interleave(pages).filter { known.insert($0.id).inserted }
        let fresh = unique.filter { t in
            if moodFilter && ((t.rating ?? 10) < 6.5 || sources.seen.contains(t.id)) { return false }
            if let b = fallbackBest {
                if (t.rating ?? 0) < BestOf.fallbackMinRating { return false }
                if let g = b.genre, !t.genres.contains(where: { $0.caseInsensitiveCompare(g) == .orderedSame }) { return false }
            }
            return true
        }
        items += fresh
        ended = exhausted.allSatisfy { $0 } || unique.isEmpty
        return fresh
    }
}

enum Browse {
    static let movieGenres = ["Action", "Adventure", "Animation", "Biography", "Comedy", "Crime", "Documentary", "Drama", "Family",
                              "Fantasy", "History", "Horror", "Mystery", "Romance", "Sci-Fi", "Sport", "Thriller", "War", "Western"]
    static let seriesGenres = movieGenres + ["Reality-TV", "Talk-Show", "Game-Show"]

    static func genres(_ type: TitleType) -> [String] { type == .movie ? movieGenres : seriesGenres }

    static let decades = [2020, 2010, 2000, 1990, 1980, 1970, 1960]

    /// Countries offered for streaming-service lists (Android `WatchRegions`).
    static let watchRegions: [(code: String, name: String)] = [
        ("IN", "India"), ("US", "United States"), ("GB", "United Kingdom"), ("CA", "Canada"), ("AU", "Australia"),
        ("AE", "UAE"), ("SG", "Singapore"), ("DE", "Germany"), ("FR", "France"), ("ES", "Spain"), ("IT", "Italy"),
        ("NL", "Netherlands"), ("JP", "Japan"), ("KR", "South Korea"), ("BR", "Brazil"), ("MX", "Mexico"),
    ]

    static func regionName(_ code: String) -> String { watchRegions.first { $0.code == code }?.name ?? code }

    /// The saved region, else the phone's country, else the US.
    static func region(saved: String, localeRegion: String?) -> String {
        if saved.count == 2 { return saved.uppercased() }
        if let r = localeRegion, r.count == 2 { return r.uppercased() }
        return "US"
    }

    /// Languages Discover can browse with TMDB (Android `Tmdb.LANGUAGES`).
    static let languages: [(code: String, name: String)] = [
        ("hi", "Hindi"), ("ta", "Tamil"), ("te", "Telugu"), ("ml", "Malayalam"), ("bn", "Bengali"), ("mr", "Marathi"),
        ("ko", "Korean"), ("ja", "Japanese"), ("zh", "Chinese"), ("es", "Spanish"), ("fr", "French"), ("de", "German"),
        ("it", "Italian"), ("tr", "Turkish"), ("en", "English"),
    ]

    /// Cinemeta genre names mapped to TMDB genre ids (series use TMDB's combined TV genres). Others are not filtered.
    static func tmdbGenres(_ type: TitleType) -> [String: Int] {
        type == .movie
            ? ["Action": 28, "Adventure": 12, "Animation": 16, "Comedy": 35, "Crime": 80, "Documentary": 99, "Drama": 18, "Family": 10751,
               "Fantasy": 14, "History": 36, "Horror": 27, "Mystery": 9648, "Romance": 10749, "Sci-Fi": 878, "Thriller": 53, "War": 10752, "Western": 37]
            : ["Action": 10759, "Adventure": 10759, "Animation": 16, "Comedy": 35, "Crime": 80, "Documentary": 99, "Drama": 18, "Family": 10751,
               "Fantasy": 10765, "Sci-Fi": 10765, "Mystery": 9648, "War": 10768, "Western": 37]
    }

    static func currentYear(_ now: Date = Date()) -> Int { Calendar(identifier: .gregorian).component(.year, from: now) }

    /// Add-on catalogs of this type that can be shown without an extra value (other than genre or skip).
    static func addonChoices(_ type: TitleType, addons: [Addon]) -> [CatalogChoice] {
        var out: [CatalogChoice] = []
        for a in addons where a.manifest.resources.contains(where: { $0.name == "catalog" }) || !a.manifest.catalogs.isEmpty {
            if a.base.contains("v3-cinemeta.strem.io") { continue }
            for c in a.manifest.catalogs where c.browsable && c.type == type.rawValue {
                out.append(CatalogChoice(source: .addon(base: a.base, id: c.id), label: "\(c.name) · \(a.manifest.name)", genres: c.genres))
            }
        }
        return out
    }

    /// The List menu, in Android's order: Popular, Top Rated, New this year; streaming services; your add-ons; moods;
    /// decades; languages (TMDB only).
    static func sections(_ type: TitleType, addons: [Addon], providers: [WatchProvider], region: String, tmdb: Bool) -> [CatalogSection] {
        var out = [CatalogSection(title: nil, choices: [.popular(type), .topRated(type), .newThisYear])]
        if !providers.isEmpty {
            out.append(CatalogSection(title: "Streaming services · \(regionName(region))",
                                      choices: providers.map { CatalogChoice(source: .provider(id: $0.id, name: $0.name), label: $0.name, genres: genres(type)) }))
        }
        let fromAddons = addonChoices(type, addons: addons)
        if !fromAddons.isEmpty { out.append(CatalogSection(title: "Your add-ons", choices: fromAddons)) }
        out.append(CatalogSection(title: "Moods", choices: Mood.allCases.map { CatalogChoice(source: .mood($0), label: $0.title, genres: []) }))
        out.append(CatalogSection(title: "Decades", choices: decades.map { CatalogChoice(source: .decade($0), label: "\($0)s", genres: []) }))
        if tmdb {
            out.append(CatalogSection(title: "Languages", choices: languages.map { CatalogChoice(source: .language($0.code), label: $0.name, genres: []) }))
        }
        return out
    }

    /// Kept for the genre pages pushed from title pages: Popular, Top Rated, then add-on catalogs.
    static func choices(_ type: TitleType, addons: [Addon]) -> [CatalogChoice] {
        [.popular(type), .topRated(type)] + addonChoices(type, addons: addons)
    }

    /// One page for the genre pages (no TMDB, no year): kept so `GenreView` works unchanged.
    static func page(_ choice: CatalogChoice, type: TitleType, genre: String?, year: Int?, skip: Int) async throws -> [Title] {
        guard let u = url(choice, type: type, genre: genre, year: year, skip: skip) else { return [] }
        let root = try await HTTP.object(u)
        return root.objs("metas").compactMap { Cinemeta.parseTitle($0, type) }
    }

    /// The address of one page: a year overrides the list (Cinemeta's year feed); genre narrows it.
    static func url(_ choice: CatalogChoice, type: TitleType, genre: String?, year: Int?, skip: Int) -> URL? {
        let feed: BrowsePager.Feed
        if let y = year { feed = .year(y) } else {
            switch choice.source {
            case .addon(let b, let i): feed = .addon(base: b, id: i, genre: genre)
            case .cinemeta(let f): feed = .cinemeta(f, genre: genre)
            default: feed = .cinemeta(.top, genre: genre)
            }
        }
        return BrowsePager.url(feed, type: type, skip: skip)
    }

    static func interleave(_ lists: [[Title]]) -> [Title] {
        var out: [Title] = []
        let longest = lists.map(\.count).max() ?? 0
        for i in 0..<longest { for l in lists where i < l.count { out.append(l[i]) } }
        return out
    }

    /// A title from a TMDB list ("tmdb:movie:603") opens through its IMDb id; nil for normal ids.
    static func tmdbRef(_ t: Title) -> TmdbRef? { t.tmdbRef }
}

// ---------- TMDB lists for Discover ----------

private final class ProviderCache: @unchecked Sendable {
    static let shared = ProviderCache()
    private var store: [String: [WatchProvider]] = [:]
    private let lock = NSLock()
    func get(_ k: String) -> [WatchProvider]? { lock.lock(); defer { lock.unlock() }; return store[k] }
    func put(_ k: String, _ v: [WatchProvider]) { lock.lock(); store[k] = v; lock.unlock() }
}

extension Tmdb {
    /// One page of a Discover list.
    func discover(_ q: TmdbQuery, page: Int) async throws -> [Title] {
        let r = q.request(page: page)
        let root = try await query(r.path, r.query)
        return Tmdb.parseDiscover(root.objs("results"), q.type)
    }

    /// Streaming services for a region, most prominent first, at most 24.
    func providers(_ type: TitleType, region: String) async throws -> [WatchProvider] {
        let key = "\(type.rawValue):\(region)"
        if let c = ProviderCache.shared.get(key) { return c }
        let root = try await query("watch/providers/\(type == .movie ? "movie" : "tv")", ["watch_region": region])
        let list = Tmdb.parseProviders(root.objs("results"), region: region)
        ProviderCache.shared.put(key, list)
        return list
    }

    static func parseProviders(_ results: [JSONObject], region: String) -> [WatchProvider] {
        var seen = Set<String>()
        let ranked = results.enumerated().compactMap { (n, o) -> (Int, Int, WatchProvider)? in
            guard let id = o.int("provider_id"), let name = o.str("provider_name") else { return nil }
            let priority = o.obj("display_priorities")?.int(region) ?? o.int("display_priority") ?? 999
            return (priority, n, WatchProvider(id: id, name: name, logo: image(o.str("logo_path"), "w92")))
        }
        let sorted = ranked.sorted { ($0.0, $0.1) < ($1.0, $1.1) }.map { $0.2 }
        return Array(sorted.filter { seen.insert($0.name).inserted }.prefix(24))
    }

    /// TMDB discover results as grid titles ("tmdb:movie:603" ids, opened through their IMDb id).
    static func parseDiscover(_ results: [JSONObject], _ type: TitleType) -> [Title] {
        results.compactMap { parseTitle($0, type) }
    }
}
