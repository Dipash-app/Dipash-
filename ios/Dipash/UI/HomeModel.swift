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

/// Everything Home shows, loaded like Android's HomeViewModel: Cinemeta feeds, a daily banner (with TMDB trending when a
/// key is added and it answers within 1.5 s), One film tonight, Continue Series, "Because you watched", add-on rows,
/// ready-made rows and TMDB scores for unrated titles. Rows land one by one as each catalogue answers. Rows the user
/// hid in Organise Home rows aren't fetched.
@MainActor
final class HomeModel: ObservableObject {
    @Published var loading = true
    @Published var error: String?
    @Published var featured: [Title] = []
    @Published var movies: [Title] = []
    @Published var series: [Title] = []
    @Published var newThisYear: [Title] = []
    @Published var topRated: [Title] = []
    @Published var because: [BecauseRow] = []
    @Published var upNext: [UpNextItem] = []
    @Published var addonRows: [AddonRowItems] = []
    @Published private(set) var ratings: [String: Double] = [:]
    /// One film tonight (where Tonight's pick stood), or nil when nothing fits or the row is hidden.
    @Published private(set) var tonight: TonightFilm?
    /// Ready-made rows the user added: what each has to show (absent: not asked for yet, i.e. not near the screen).
    @Published private(set) var ready: [String: ReadyState] = [:]

    static let pickedHeading = "Picked for you"

    private var showCache: [String: TitleDetails] = [:]
    /// A new banner order every launch; which titles it holds changes once a day.
    private let openSeed = UInt64.random(in: 1...UInt64.max)
    private var becauseKey: String?
    private var upNextKey: String?
    private var addonKey: String?
    /// Add-on rows already loaded, by row id: moving or renaming a row doesn't fetch it again.
    private var addonCache: [String: [Title]] = [:]
    private var asked = Set<String>()
    /// The evening's kept choice (read once from its file, then kept here).
    private var tonightSaved: TonightSaved?
    private var tonightRead = false
    /// The rows on screen are the last launch's (HomeFeedCache), shown while fresh ones load.
    @Published private(set) var showingSaved = false
    private var readSaved = false
    /// The Daily Edition's day (local calendar day, `DailyLead.epochDay`) the rows and the banner's first slide on
    /// screen are for: the Journal's masthead shows this date and number, so the date never changes without the
    /// film, or the film without the date. Nil: nothing shown yet.
    @Published private(set) var day: Int?
    /// The masthead's date: noon on the edition's day (today when nothing is shown yet).
    var editionDate: Date { day.map { DailyLead.date(epochDay: $0) } ?? Date() }
    /// The Daily Edition's recent leads (read once off the main thread, then kept here).
    private var edition: DailyEdition?
    private var leadStore = DailyLeadStore(file: nil)
    /// A load is running; a new day seen meanwhile reloads once it ends.
    private var inFlight = false
    private var reloadAfter = false

    /// Whether Home should load: nothing shown yet, or only the last launch's rows.
    var needsLoad: Bool { featured.isEmpty || showingSaved }

    /// "Picked for you" (`picked`) or the "Because you watched …" rows.
    func becauseRows(picked: Bool) -> [BecauseRow] { because.filter { ($0.heading == Self.pickedHeading) == picked } }

    /// Every row this Home can show, in the default order: built in, add-on catalogues and the added ready-made rows.
    static func available(_ app: AppModel, tv: Bool = false) -> [RowInfo] {
        HomeLayout.builtIn(tv: tv) + AddonCatalogs.all(app.addons).map(\.rowInfo) + app.homeLayout.readyInfos
    }

    /// Every row the Apple TV's Home can show, in its default order (HomeLayout.appleTV, add-on catalogues, ready-made rows).
    static func availableTV(_ app: AppModel) -> [RowInfo] {
        HomeLayout.appleTV() + AddonCatalogs.all(app.addons).map(\.rowInfo) + app.homeLayout.readyInfos
    }

    // ---------- Loading ----------

    private enum Slot: Hashable { case movies, series, fresh, top }
    private var got: [Slot: [Title]] = [:]
    private var settled = Set<Slot>()
    private var hero: [Title]?
    /// What stays on screen until each fresh row replaces it: the saved copy, or (a refresh) the rows shown now.
    private var base: HomeFeedCache.Feeds?
    private var loadLayout = HomeLayout()
    /// The day the load running now is for (its rows are that day's edition).
    private var loadDay: Int?

    func load(_ app: AppModel) async {
        if inFlight { reloadAfter = true; return }
        inFlight = true
        await loadOnce(app)
        inFlight = false
        if reloadAfter { reloadAfter = false; await load(app) }
    }

    /// The rows on screen as one edition.
    private var shownFeeds: HomeFeedCache.Feeds {
        HomeFeedCache.Feeds(featured: featured, movies: movies, series: series, newThisYear: newThisYear, topRated: topRated, day: day)
    }

    private func show(_ f: HomeFeedCache.Feeds) {
        featured = f.featured
        movies = f.movies
        series = f.series
        newThisYear = f.newThisYear
        topRated = f.topRated
        day = f.day
    }

    /// The recent leads, read from this device once.
    private func leads(_ app: AppModel) async -> DailyEdition {
        if let e = edition { return e }
        let store = app.dailyLeads
        leadStore = store
        let read = await Task.detached(priority: .userInitiated, operation: { store.read() }).value
        if let e = edition { return e }
        let e = DailyEdition(history: read)
        edition = e
        return e
    }

    /// Keeps `e` and writes its leads to the device when they changed.
    private func keep(_ e: DailyEdition) {
        let before = edition?.history
        edition = e
        guard e.history != before else { return }
        let store = leadStore, list = e.history
        Task.detached(priority: .utility) { store.write(list) }
    }

    private static func finished(_ app: AppModel) -> Set<String> {
        Set(app.library.progress.values.filter { $0.finished && !$0.key.contains(":") }.map(\.key))
    }

    /// What's on screen, made for another day, becomes `today`'s edition (its new lead and its date together), chosen
    /// from what is there, so it works offline too. A clock that went back turns the page as well.
    private func turnTheDay(_ today: Int, app: AppModel) async {
        var e = await leads(app)
        let shown = shownFeeds
        guard shown.hasRows, let d = shown.day, d != today else { return }
        show(e.edition(shown, madeFor: d, day: today, exclude: Self.finished(app).union(notInBanner())))
        keep(e)
    }

    /// Home is back in front (scenePhase active). Left open past midnight, the page turns to the new day's edition at
    /// once, then rows load again quietly.
    func resumed(_ app: AppModel) {
        updateTonight(app)
        retryReady()
        let today = DailyLead.epochDay()
        guard let d = day, d != today else { return }
        if inFlight { reloadAfter = true; return }
        Task {
            await turnTheDay(today, app: app)
            await load(app)
        }
    }

    private func loadOnce(_ app: AppModel) async {
        ImageLoader.tmdb = app.tmdb
        error = nil
        retryReady()
        updateTonight(app)
        let today = DailyLead.epochDay()
        let finished = Self.finished(app)
        // First load of this launch: the last Home that loaded (a small file on this device, at most 14 days old)
        // shows at once; the catalogues below replace it as they arrive (Android 2.13.12).
        if !readSaved {
            readSaved = true
            let file = app.homeFeeds.file
            let savedCopy = await Task.detached(priority: .userInitiated, operation: { HomeFeedCache(file: file).read() }).value
            var e = await leads(app)
            if let saved = savedCopy, featured.isEmpty {
                // Before it's drawn: tonight's film isn't also a banner slide, and a copy from another day gets
                // today's lead (so the Daily Edition changes every day, and nothing is swapped under the user).
                let skip = notInBanner()
                var f = saved
                f.featured = saved.featured.filter { !skip.contains($0.id) }
                show(e.edition(f, madeFor: saved.day, day: today, exclude: finished.union(skip)))
                keep(e)
                showingSaved = true
            }
        } else {
            // A refresh on a new day (or left open past midnight): the page turns to today's edition first.
            await turnTheDay(today, app: app)
        }
        _ = await leads(app)
        let shownNow = shownFeeds
        base = shownNow.hasRows ? shownNow : nil
        if base == nil { loading = true }
        let layout = app.homeLayout
        loadLayout = layout
        loadDay = today
        got = [:]; settled = []; hero = nil
        let year = Calendar(identifier: .gregorian).component(.year, from: Date())
        let day = today
        // TMDB's trending titles (with a key) are asked at the very start; they join the banner only if they're ready
        // within 1.5 s of it appearing.
        let tmdb: Tmdb? = app.tmdbConnected ? app.tmdb : nil
        let trending: Task<([Title], [Title]), Never>? = tmdb.map { t in
            Task {
                async let a = try? t.trending(.movie)
                async let b = try? t.trending(.series)
                return (await a ?? [], await b ?? [])
            }
        }
        var upgrade: Task<Void, Never>?
        let seed = openSeed
        await withTaskGroup(of: (Slot, [Title]?).self) { g in
            g.addTask { (.movies, try? await Cinemeta.catalog(.movie)) }
            g.addTask { (.series, try? await Cinemeta.catalog(.series)) }
            if layout.fetchNew { g.addTask { (.fresh, try? await HomeModel.yearFeed(year)) } }
            if layout.fetchTop { g.addTask { (.top, try? await Cinemeta.catalog(.movie, .imdbRating)) } }
            for await (slot, list) in g {
                self.settled.insert(slot)
                if let l = list { self.got[slot] = l }
                if self.hero == nil, self.settled.contains(.movies), self.settled.contains(.series), self.got[.movies] != nil || self.got[.series] != nil {
                    // The banner at once from Cinemeta; never waiting on TMDB.
                    self.hero = self.cinemetaHero(finished: finished, day: day)
                    if let t = tmdb, let tr = trending {
                        let m = self.got[.movies] ?? [], s = self.got[.series] ?? [], f = self.got[.fresh] ?? []
                        let exclude = finished.union(self.notInBanner())
                        upgrade = Task { @MainActor in
                            let better = await HomeModel.capped(nanoseconds: 1_500_000_000) {
                                await HomeModel.trendingHero(trending: tr, tmdb: t, movies: m, series: s, fresh: f, exclude: exclude, day: day, seed: seed)
                            }
                            if let b = better, !b.isEmpty {
                                self.hero = self.withLead(b, finished: finished, day: day)
                                self.publish(done: false)
                            }
                        }
                    }
                }
                self.publish(done: false)
            }
        }
        await upgrade?.value
        trending?.cancel()
        if got.isEmpty {
            // Nothing arrived: keep the saved Home if there is one, or say what's wrong.
            loading = false
            if featured.isEmpty { error = "Check your internet connection and try again." }
            return
        }
        if hero?.isEmpty ?? true { hero = cinemetaHero(finished: finished, day: day) }
        publish(done: true)
        showingSaved = false
        base = nil
        updateTonight(app)
        // Kept for the next launch: catalogue data only, on this device (Caches, not backed up), with its day.
        let saved = shownFeeds
        let file = app.homeFeeds.file
        Task.detached(priority: .utility) { HomeFeedCache(file: file).write(saved) }
        await fillRatings(app)
    }

    /// The rows as they stand: fresh ones where they've arrived, the saved (or shown) ones elsewhere.
    private func publish(done: Bool) {
        let h = hero ?? base?.featured ?? []
        let ids = Set(h.map(\.id))
        featured = h
        movies = (got[.movies] ?? base?.movies ?? []).filter { !ids.contains($0.id) }
        series = (got[.series] ?? base?.series ?? []).filter { !ids.contains($0.id) }
        newThisYear = loadLayout.fetchNew ? (got[.fresh] ?? base?.newThisYear ?? []) : []
        topRated = loadLayout.fetchTop ? (got[.top] ?? base?.topRated ?? []) : []
        if hero != nil || base != nil { day = loadDay ?? day }
        loading = !done && base == nil
    }

    private func cinemetaHero(finished: Set<String>, day: Int) -> [Title] {
        let exclude = finished.union(notInBanner())
        let picks = HeroPicker.pick(movies: (got[.movies] ?? []) + Array((got[.fresh] ?? []).prefix(10)), series: got[.series] ?? [],
                                    exclude: exclude, day: day, seed: openSeed)
        return withLead(picks, finished: finished, day: day)
    }

    /// A banner made from fresh titles with the day's lead first: the slide on screen when the page is the day's
    /// (so nothing jumps), else the day's lead already chosen (if it's here), else the first title not led recently.
    private func withLead(_ next: [Title], finished: Set<String>, day: Int) -> [Title] {
        guard var e = edition else { return HeroLogic.keepFirst(featured.first, next, finished: finished) }
        let out = e.banner(next, shown: featured.first, shownDay: self.day, more: (got[.movies] ?? []) + (got[.series] ?? []), day: day,
                           finished: finished, exclude: notInBanner())
        keep(e)
        return out
    }

    /// Films a newly built banner leaves out: tonight's film, so it isn't twice at the top.
    private func notInBanner() -> Set<String> { tonight.map { [$0.title.id] } ?? [] }

    /// Runs `op`, giving up after the time given (nil then).
    nonisolated static func capped<T: Sendable>(nanoseconds: UInt64, _ op: @escaping @Sendable () async -> T?) async -> T? {
        await withTaskGroup(of: T?.self) { g in
            g.addTask { await op() }
            g.addTask { try? await Task.sleep(nanoseconds: nanoseconds); return nil }
            let first = await g.next() ?? nil
            g.cancelAll()
            return first
        }
    }

    /// The banner with TMDB's trending titles mixed in (their IMDb ids looked up), or nil if none could be used.
    nonisolated static func trendingHero(trending: Task<([Title], [Title]), Never>, tmdb: Tmdb, movies: [Title], series: [Title], fresh: [Title],
                                         exclude: Set<String>, day: Int, seed: UInt64) async -> [Title]? {
        let t = await withTaskCancellationHandler { await trending.value } onCancel: { trending.cancel() }
        if Task.isCancelled || (t.0.isEmpty && t.1.isEmpty) { return nil }
        let picks = HeroPicker.pick(movies: t.0 + movies + Array(fresh.prefix(10)), series: t.1 + series,
                                    exclude: exclude, day: day, seed: seed, count: HeroPicker.count + 3)
        // Trending titles come with TMDB ids: find their IMDb ids so streams, logos and the page all work.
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
        if Task.isCancelled { return nil }
        var seen = Set<String>()
        let out = Array(resolved.filter { !exclude.contains($0.id) && seen.insert($0.id).inserted }.prefix(HeroPicker.count))
        return out.isEmpty ? nil : out
    }

    /// Cinemeta's films from this year (Android `Feed.Year`).
    static func yearFeed(_ year: Int) async throws -> [Title] {
        guard let u = URL(string: "\(Cinemeta.base)/catalog/movie/year/genre=\(year).json") else { return [] }
        return try await HTTP.object(u).objs("metas").compactMap { Cinemeta.parseTitle($0, .movie) }
    }

    /// Organise Home rows changed: a catalogue that was hidden (and so never fetched) loads now; another country for
    /// "Popular films from …" asks again.
    func layoutChanged(from before: HomeLayout, to after: HomeLayout, app: AppModel) async {
        if ReadyRows.countryOf(before) != ReadyRows.countryOf(after) { ready[ReadyRows.region] = nil }
        for id in before.readyAdded where !after.readyAdded.contains(id) { ready[id] = nil }
        updateTonight(app)
        if HomeLayout.needsReload(before: before, after: after) { await load(app) }
    }

    // ---------- One film tonight ----------

    /// Keeps or makes the evening's choice from the lists on this device (no network call; Home never waits for it).
    func updateTonight(_ app: AppModel, change: ((TonightSaved) -> TonightSaved?)? = nil) {
        if !tonightRead { tonightSaved = app.tonightStore.read(); tonightRead = true }
        let lib = app.library
        let next = Tonight.update(saved: tonightSaved, watchlist: lib.watchlist, favourites: lib.favourites,
                                  finished: Tonight.finished(progress: Array(lib.progress.values), finishes: lib.finishes),
                                  inProgress: Tonight.inProgress(lib.continueWatching), topRated: topRated,
                                  banner: Set(featured.map(\.id)), evening: Tonight.evening(Date()), change: change)
        if next != tonightSaved {
            tonightSaved = next
            if let n = next { app.tonightStore.write(n) }
        }
        let film = app.homeLayout.isHidden(HomeLayout.pick) ? nil : next.map(Tonight.film)
        if film != tonight { tonight = film }
    }

    /// "Another": the next of the evening's few others (the button is gone when none is left).
    func anotherTonight(_ app: AppModel) { updateTonight(app) { Tonight.another($0) } }

    // ---------- Ready-made rows ----------

    /// A ready-made row's place on Home appeared (on or near the screen): load it once, from the phone's copy when it's
    /// under a day old. Rows never added, or hidden, are never asked for.
    func needReady(_ id: String, _ app: AppModel) {
        guard ready[id] == nil, let row = app.homeLayout.readyRow(id) else { return }
        let country = ReadyRows.countryOf(app.homeLayout)
        ready[id] = .loading
        let store = app.readyRows, hasKey = app.tmdbConnected, tmdb = app.tmdb
        Task {
            let r = await store.load(row, country: country, hasKey: hasKey,
                                     cinemeta: { u, t in try await HTTP.object(u).objs("metas").compactMap { Cinemeta.parseTitle($0, t) } },
                                     tmdbPage: { path, q, t in try await tmdb.query(path, q).objs("results").compactMap { Tmdb.parseTitle($0, t) } })
            // A country changed while it loaded: this answer is for the old one, so it's simply ignored.
            if id == ReadyRows.region && ReadyRows.countryOf(app.homeLayout) != country { return }
            guard app.homeLayout.readyAdded.contains(id) else { return }
            self.ready[id] = r
        }
    }

    /// After a key is added, Home comes back to the front, or a refresh: rows that couldn't load or needed a key ask
    /// again once they're on screen. Rows still loading keep their one request.
    func retryReady() {
        let kept = ReadyRows.keepOnRetry(ready)
        if kept.count != ready.count { ready = kept }
    }

    /// What Home already shows (banner, tonight's film, built-in, recommendation and add-on rows): ready-made rows
    /// leave these out. `also`: the Journal's own picks.
    func shownKeys(_ app: AppModel, also: [Title] = []) -> Set<String> {
        var all: [Title] = featured
        if let t = tonight?.title { all.append(t) }
        all += movies
        all += series
        all += newThisYear
        all += topRated
        all += app.library.watchlist
        all += because.flatMap(\.items)
        all += addonRows.flatMap(\.items)
        all += also
        return Set(all.map(ReadyRows.sameKey))
    }

    // ---------- Other rows ----------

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

    /// Because you watched / Picked for you: TMDB recommendations for the latest titles watched or saved. Not fetched
    /// while both rows are hidden.
    func refreshBecause(_ app: AppModel) async {
        guard app.tmdbConnected, app.homeLayout.fetchRecommendations else { because = []; becauseKey = nil; return }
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

    /// The add-on rows the user shows, in their order, at most 12; each loads on its own, empty ones are left out and
    /// hidden ones are never fetched.
    func refreshAddons(_ app: AppModel) async {
        let all = AddonCatalogs.all(app.addons)
        let wantedIds = app.homeLayout.addonsToLoad(builtIn: HomeLayout.builtIn(tv: false), addons: all.map(\.rowInfo))
        var byId: [String: AddonCatalogs.Row] = [:]
        for r in all where byId[r.rowId] == nil { byId[r.rowId] = r }
        let wanted = wantedIds.compactMap { byId[$0] }
        let key = wanted.map(\.rowId).joined(separator: ",")
        guard key != addonKey else { return }
        addonKey = key
        let missing = wanted.filter { addonCache[$0.rowId] == nil }
        let loaded = await withTaskGroup(of: (String, [Title]?).self) { g -> [(String, [Title]?)] in
            for r in missing { g.addTask { (r.rowId, try? await AddonCatalogs.page(r)) } }
            var out: [(String, [Title]?)] = []
            for await r in g { out.append(r) }
            return out
        }
        // Only successes are kept: a failed fetch is tried again next time.
        for (id, items) in loaded { if let items { addonCache[id] = items } }
        if key != addonKey { return }
        addonRows = wanted.compactMap { r in addonCache[r.rowId].flatMap { $0.isEmpty ? nil : AddonRowItems(row: r, items: $0) } }
        await fillRatings(app)
    }

    /// With a TMDB key: TMDB scores for unrated IMDb titles on Home, six at a time, at most 80 per pass.
    func fillRatings(_ app: AppModel) async {
        guard app.tmdbConnected else { return }
        var all: [Title] = featured
        if let t = tonight?.title { all.append(t) }
        all += movies
        all += series
        all += newThisYear
        all += topRated
        all += app.library.watchlist
        all += addonRows.flatMap(\.items)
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

/// What every Home look (iPhone, iPad and both Apple TV Homes) follows besides loading: Organise Home rows changes,
/// One film tonight's facts (the lists, what's watched), a key added, and Home coming back to the front (a new evening
/// may have begun; rows that couldn't load ask again).
struct HomeFollows: ViewModifier {
    @EnvironmentObject var app: AppModel
    @ObservedObject var model: HomeModel
    @Environment(\.scenePhase) private var phase

    func body(content: Content) -> some View {
        content
            .onChange(of: app.homeLayout) { before, after in Task { await model.layoutChanged(from: before, to: after, app: app) } }
            .onChange(of: tonightKey) { _, _ in model.updateTonight(app) }
            .onChange(of: app.tmdbConnected) { _, _ in model.retryReady() }
            .onChange(of: phase) { _, p in if p == .active { model.resumed(app) } }
    }

    private var tonightKey: String {
        let l = app.library
        return "\(l.watchlist.count)|\(l.favourites.count)|\(l.finishes.count)|\(l.progress.count)|\(l.progress.values.filter(\.finished).count)|\(l.continueWatching.count)|\(model.topRated.count)"
    }
}
