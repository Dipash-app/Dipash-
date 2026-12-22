import SwiftUI

/// The next episode of a show the user is watching (Continue Series).
struct UpNextItem: Identifiable, Hashable {
    var show: Title
    var episode: Episode
    var id: String { "\(show.id):\(episode.season):\(episode.number)" }
    var target: PlayTarget { PlayTarget(title: show, episode: episode) }
}

/// A row from an installed add-on's catalog.
struct AddonRowItems: Identifiable {
    var row: AddonCatalogs.Row
    var items: [Title]
    var id: String { row.id }
}

/// Everything Home shows, loaded like Android's HomeViewModel: Cinemeta feeds, a daily hero mix (with TMDB
/// trending when a key is added), Tonight's pick, Continue Series, "Because you watched", add-on rows and TMDB
/// scores for unrated titles.
@MainActor
final class HomeModel: ObservableObject {
    @Published var loading = true
    @Published var error: String?
    @Published var featured: [Title] = []
    @Published var pick: Title?
    @Published var movies: [Title] = []
    @Published var series: [Title] = []
    @Published var newThisYear: [Title] = []
    @Published var topRated: [Title] = []
    @Published var because: [BecauseRow] = []
    @Published var upNext: [UpNextItem] = []
    @Published var addonRows: [AddonRowItems] = []
    @Published private(set) var ratings: [String: Double] = [:]

    private var showCache: [String: TitleDetails] = [:]
    /// A new hero order every launch; which titles it holds changes once a day.
    private let openSeed = UInt64.random(in: 1...UInt64.max)
    private var becauseKey: String?
    private var upNextKey: String?
    private var addonKey: String?
    private var asked = Set<String>()
    /// The rows on screen are the last launch's (HomeFeedCache), shown while fresh ones load.
    @Published private(set) var showingSaved = false
    private var readSaved = false

    /// Whether Home should load: nothing shown yet, or only the last launch's rows.
    var needsLoad: Bool { featured.isEmpty || showingSaved }

    func load(_ app: AppModel) async {
        ImageLoader.tmdb = app.tmdb
        error = nil
        // First load of this launch: the last Home that loaded (a small file on this device, at most 14 days old)
        // shows at once; the catalogues below replace it as they arrive (Android 2.13.12).
        if !readSaved {
            readSaved = true
            let file = app.homeFeeds.file
            if let saved = await Task.detached(priority: .userInitiated, operation: { HomeFeedCache(file: file).read() }).value, featured.isEmpty {
                featured = saved.featured
                pick = saved.pick
                movies = saved.movies
                series = saved.series
                newThisYear = saved.newThisYear
                topRated = saved.topRated
                showingSaved = true
            }
        }
        if featured.isEmpty { loading = true }
        let year = Calendar(identifier: .gregorian).component(.year, from: Date())
        async let pm = try? Cinemeta.catalog(.movie)
        async let ps = try? Cinemeta.catalog(.series)
        async let ny = try? HomeModel.yearFeed(year)
        async let tm = try? Cinemeta.catalog(.movie, .imdbRating)
        async let ts = try? Cinemeta.catalog(.series, .imdbRating)
        let m = await pm, s = await ps, n = await ny, t = await tm, tS = await ts
        if m == nil && s == nil && n == nil && t == nil && tS == nil {
            loading = false
            if featured.isEmpty { error = "Check your internet connection and try again." }
            return
        }
        let hero = await pickHero(app, movies: m ?? [], series: s ?? [], fresh: n ?? [])
        let heroIds = Set(hero.map(\.id))
        let day = Calendar(identifier: .gregorian).ordinality(of: .day, in: .year, for: Date()) ?? 1
        featured = hero
        pick = HomePicks.tonightsPick(top: t ?? [], topSeries: tS ?? [], excluding: heroIds, dayOfYear: day)
        movies = (m ?? []).filter { !heroIds.contains($0.id) }
        series = (s ?? []).filter { !heroIds.contains($0.id) }
        newThisYear = n ?? []
        topRated = t ?? []
        loading = false
        showingSaved = false
        // Kept for the next launch: catalogue data only, on this device (Caches, not backed up).
        let keep = HomeFeedCache.Feeds(featured: featured, pick: pick, movies: movies, series: series, newThisYear: newThisYear, topRated: topRated)
        let file = app.homeFeeds.file
        Task.detached(priority: .utility) { HomeFeedCache(file: file).write(keep) }
        await fillRatings(app)
    }

    /// Cinemeta's films from this year (Android `Feed.Year`).
    static func yearFeed(_ year: Int) async throws -> [Title] {
        guard let u = URL(string: "\(Cinemeta.base)/catalog/movie/year/genre=\(year).json") else { return [] }
        return try await HTTP.object(u).objs("metas").compactMap { Cinemeta.parseTitle($0, .movie) }
    }

    /// Hero: a fresh mix each day from TMDB trending (with a key), popular and new, minus films already finished.
    private func pickHero(_ app: AppModel, movies: [Title], series: [Title], fresh: [Title]) async -> [Title] {
        var trendM: [Title] = [], trendS: [Title] = []
        if app.tmdbConnected {
            async let a = try? app.tmdb.trending(.movie)
            async let b = try? app.tmdb.trending(.series)
            trendM = await a ?? []
            trendS = await b ?? []
        }
        let finished = Set(app.library.progress.values.filter { $0.finished && !$0.key.contains(":") }.map(\.key))
        let day = Int(Date().timeIntervalSince1970 / 86_400)
        let picks = HeroPicker.pick(movies: trendM + movies + Array(fresh.prefix(10)), series: trendS + series,
                                    exclude: finished, day: day, seed: openSeed, count: HeroPicker.count + 3)
        // Trending titles come with TMDB ids: find their IMDb ids so streams, logos and the page all work.
        let tmdb = app.tmdb
        let resolved = await withTaskGroup(of: (Int, Title?).self) { g -> [Title] in
            for (i, t) in picks.enumerated() {
                g.addTask {
                    guard let (type, id) = Tmdb.parseTitleId(t.id) else { return (i, t) }
                    guard let imdb = try? await tmdb.imdbId(type, tmdbId: id) else { return (i, nil) }
                    var c = t
                    c.id = imdb
                    c.logo = "https://images.metahub.space/logo/medium/\(imdb)/img"
                    return (i, c)
                }
            }
            var out: [(Int, Title?)] = []
            for await r in g { out.append(r) }
            return out.sorted { $0.0 < $1.0 }.compactMap { $0.1 }
        }
        var seen = Set<String>()
        return Array(resolved.filter { !finished.contains($0.id) && seen.insert($0.id).inserted }.prefix(HeroPicker.count))
    }

    /// Continue Series: for each show with history, the next unwatched episode (part-watched ones are in Continue Watching).
    func refreshUpNext(_ app: AppModel) async {
        var byShow: [String: [Progress]] = [:]
        for p in app.library.progress.values where p.key.hasPrefix("tt") && NextUp.parts(p.key) != nil {
            byShow[String(p.key.split(separator: ":")[0]), default: []].append(p)
        }
        let shows = byShow.map { (id: $0.key, entries: $0.value, at: $0.value.map(\.updatedAt).max() ?? .distantPast) }
            .sorted { $0.at > $1.at }.prefix(10)
        let key = shows.map { "\($0.id)@\($0.at.timeIntervalSince1970)@\($0.entries.count)" }.joined(separator: ",")
        guard key != upNextKey else { return }
        upNextKey = key
        let today = NextUp.today()
        var found: [UpNextItem?] = Array(repeating: nil, count: shows.count)
        for (i, s) in shows.enumerated() {
            guard let d = await showDetails(s.id) else { continue }
            if let p = NextUp.pick(d.episodes, s.entries, requireStarted: true, today: today), !p.resume {
                found[i] = UpNextItem(show: d.title, episode: p.episode)
            }
        }
        upNext = found.compactMap { $0 }
    }

    private func showDetails(_ id: String) async -> TitleDetails? {
        if let d = showCache[id] { return d }
        guard let d = try? await Cinemeta.details(.series, id) else { return nil }
        showCache[id] = d
        return d
    }

    /// Because you watched / Picked for you: TMDB recommendations for the latest titles watched or saved.
    func refreshBecause(_ app: AppModel) async {
        guard app.tmdbConnected else { because = []; becauseKey = nil; return }
        let seeds = HomePicks.seeds(progress: Array(app.library.progress.values), watchlist: app.library.watchlist)
        let key = seeds.map(\.id).joined(separator: ",")
        guard key != becauseKey else { return }
        becauseKey = key
        let tmdb = app.tmdb
        let rows = await withTaskGroup(of: (Int, BecauseRow?).self) { g -> [BecauseRow] in
            for (i, s) in seeds.enumerated() {
                g.addTask {
                    guard let items = try? await tmdb.recommendationsFor(s.type, imdb: s.id), !items.isEmpty else { return (i, nil) }
                    return (i, BecauseRow(seed: s.name, items: items))
                }
            }
            var out: [(Int, BecauseRow?)] = []
            for await r in g { out.append(r) }
            return out.sorted { $0.0 < $1.0 }.compactMap { $0.1 }
        }
        because = HomePicks.rows(rows)
    }

    /// Up to 12 rows from installed add-ons; each loads on its own and empty ones are hidden.
    func refreshAddons(_ app: AppModel) async {
        let rows = AddonCatalogs.rows(app.addons)
        let key = rows.map(\.id).joined(separator: ",")
        guard key != addonKey else { return }
        addonKey = key
        let loaded = await withTaskGroup(of: (Int, AddonRowItems?).self) { g -> [AddonRowItems] in
            for (i, r) in rows.enumerated() {
                g.addTask {
                    guard let items = try? await AddonCatalogs.page(r), !items.isEmpty else { return (i, nil) }
                    return (i, AddonRowItems(row: r, items: items))
                }
            }
            var out: [(Int, AddonRowItems?)] = []
            for await r in g { out.append(r) }
            return out.sorted { $0.0 < $1.0 }.compactMap { $0.1 }
        }
        addonRows = loaded
        await fillRatings(app)
    }

    /// With a TMDB key: TMDB scores for unrated IMDb titles on Home, six at a time, at most 80 per pass.
    func fillRatings(_ app: AppModel) async {
        guard app.tmdbConnected else { return }
        let all = featured + [pick].compactMap { $0 } + movies + series + newThisYear + topRated + app.library.watchlist + addonRows.flatMap(\.items)
        var seen = Set<String>()
        let missing = all.filter { $0.rating == nil && $0.isImdb && !asked.contains($0.id) && seen.insert($0.id).inserted }.prefix(80)
        guard !missing.isEmpty else { return }
        missing.forEach { asked.insert($0.id) }
        let tmdb = app.tmdb
        var found: [String: Double] = [:]
        let list = Array(missing)
        var i = 0
        while i < list.count {
            let batch = list[i..<min(i + 6, list.count)]
            i += 6
            let got = await withTaskGroup(of: (String, Double?).self) { g -> [(String, Double?)] in
                for t in batch { g.addTask { (t.id, (try? await tmdb.score(t.type, imdb: t.id)) ?? nil) } }
                var out: [(String, Double?)] = []
                for await r in g { out.append(r) }
                return out
            }
            for (id, v) in got { if let v { found[id] = v } }
        }
        if !found.isEmpty { ratings.merge(found) { $1 } }
    }

    /// The titles with TMDB scores filled in where Cinemeta had none.
    func filled(_ list: [Title]) -> [Title] {
        guard !ratings.isEmpty else { return list }
        return list.map { t in
            guard t.rating == nil, let r = ratings[t.id] else { return t }
            var c = t; c.rating = r; return c
        }
    }

    func filled(_ t: Title) -> Title { filled([t])[0] }
}
