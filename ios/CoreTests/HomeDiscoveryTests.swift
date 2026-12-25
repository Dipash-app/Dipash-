import Foundation

/// A PortableHost that keeps a Home layout, for the backup / setup / sync round trips.
@MainActor
final class LayoutHost: PortableHost {
    let secretStore: SecretStore = MemorySecretStore()
    let libraryData = LibraryData()
    var layout = HomeLayout()
    func libraryChanged() {}
    func addonList() -> [(String, Bool)] { [] }
    func setAddons(_ wanted: [(String, Bool)], removeOthers: Bool) async {}
    func portableSettings() -> JSONObject { [:] }
    func applyPortableSettings(_ o: JSONObject) {}
    func portableHomeRows() -> [JSONObject]? { layout.isDefault ? nil : layout.json() }
    func applyHomeRows(_ list: [Any]) { layout = HomeLayout.decode(list) }
}

/// After 0.12.0, batch 2: Home and Discovery (Android 2.13.14 Organise Home rows, 2.13.16 Discovery a/b/c). Sample
/// data is made up.
@MainActor
func runHomeDiscoveryTests() async {
    func film(_ id: String, _ name: String? = nil, year: String? = "2001", type: TitleType = .movie, poster: Bool = true) -> Title {
        Title(id: id, type: type, name: name ?? id, poster: poster ? "https://p/\(id).jpg" : nil, year: year)
    }

    // ---------- Organise Home rows ----------
    let builtIn = HomeLayout.builtIn(tv: false)
    check(builtIn.map(\.id) == ["continue", "scenes", "year", "upnext", "pick", "picked", "because", "watchlist", "movies", "series", "new", "top"],
          "phone rows in Android's default order and ids")
    check(builtIn.first { $0.id == "pick" }?.defaultName == "One film tonight", "the pick row is One film tonight")
    check(HomeLayout.builtIn(tv: true).map(\.id).contains("featured") && !HomeLayout.builtIn(tv: true).map(\.id).contains("scenes"), "TV rows")
    let addA = RowInfo(id: "addon:A", defaultName: "Anime", from: "Kitsu"), addB = RowInfo(id: "addon:B", defaultName: "Docs", from: "Lists")
    let avail = builtIn + [addA, addB]
    var l = HomeLayout()
    check(l.isDefault && l.shown(avail) == avail.map(\.id), "default: every row, default order")
    l = l.move(avail, "top", by: -100)
    check(l.shown(avail).first == "top" && l.rows.count == avail.count, "move to the top stores the whole order")
    l = l.move(avail, "top", by: 1)
    check(l.shown(avail).prefix(2) == ["continue", "top"], "move down one")
    check(l.move(avail, "continue", by: -1) == l, "first row can't go higher")
    l = l.hide(avail, "new", true).hide(avail, "addon:A", true)
    check(l.isHidden("new") && !l.shown(avail).contains("new") && l.arrange(avail).contains { $0.id == "new" && $0.hidden }, "hidden: listed, not shown")
    l = l.rename(avail, "series", "  Telly  ")
    check(l.arrange(avail).first { $0.id == "series" }?.title == "Telly", "rename, trimmed")
    check(l.rename(avail, "series", "").arrange(avail).first { $0.id == "series" }?.name == nil, "empty name: back to its own")
    check(l.rename(avail, "series", "Trending Series").arrange(avail).first { $0.id == "series" }?.name == nil, "its own name isn't stored")
    check(l.rename(avail, "series", String(repeating: "x", count: 60)).arrange(avail).first { $0.id == "series" }?.name?.count == 40, "40 characters at most")
    // A removed add-on keeps its place and comes back there.
    let without = avail.filter { $0.id != "addon:A" }
    let moved = l.move(without, "addon:B", by: -3)
    check(moved.rows.contains { $0.id == "addon:A" && $0.hidden }, "a gone row keeps its stored place and state")
    check(moved.arrange(avail).firstIndex { $0.id == "addon:A" } == l.arrange(avail).firstIndex { $0.id == "addon:A" }, "and returns where it was")
    // A new add-on goes at the end.
    let addC = RowInfo(id: "addon:C", defaultName: "New")
    check(l.shown(avail + [addC]).last == "addon:C", "rows from add-ons installed later come at the end")
    // JSON: Android's shape, unknown ids kept, broken entries skipped.
    let android = #"[{"id":"top","hidden":true,"name":"Greats"},{"id":"future-row","arg":"x"},{"id":""},{"hidden":true},{"id":"top"},{"id":"movies"}]"#
    let dec = HomeLayout.decode(android)
    check(dec.rows.map(\.id) == ["top", "future-row", "movies"], "decode Android JSON: unknown id kept, bad and repeated ones skipped \(dec.rows.map(\.id))")
    check(dec.rows[0].hidden && dec.rows[0].name == "Greats" && dec.rows[1].arg == "x", "hidden, name and arg read")
    check(HomeLayout.decode(dec.encode()) == dec, "encode / decode round trip")
    check(dec.json()[1]["hidden"] == nil && dec.json()[0]["hidden"] as? Bool == true, "only hidden rows carry \"hidden\", as Android writes")
    check(dec.arrange(avail).contains { $0.id == "top" } && !dec.arrange(avail).contains { $0.id == "future-row" }, "a row this phone doesn't know isn't shown")
    check(dec.move(avail, "movies", by: -1).rows.contains { $0.id == "future-row" }, "and is kept through a change")
    check(HomeLayout.decode("not json").isDefault && HomeLayout.decode(nil).isDefault && HomeLayout.decode("{}").isDefault, "bad text: default layout")
    // Add-on limit: counts only shown rows, in the user's order.
    let many = (0..<15).map { RowInfo(id: "addon:\($0)", defaultName: "C\($0)") }
    var lim = HomeLayout()
    check(lim.addonsToLoad(builtIn: builtIn, addons: many) == (0..<12).map { "addon:\($0)" }, "first twelve shown add-on rows load")
    lim = lim.hide(builtIn + many, "addon:0", true).move(builtIn + many, "addon:14", by: -20)
    let load = lim.addonsToLoad(builtIn: builtIn, addons: many)
    check(load == ["addon:14"] + (1...11).map { "addon:\($0)" }, "hiding makes room; moving up loads first \(load)")
    check(lim.addonsOverLimit(builtIn + many) == 2 && HomeLayout().addonsOverLimit(builtIn + many) == 3, "Organise says how many won't load")
    // Hidden rows aren't fetched.
    let hideNew = HomeLayout().hide(builtIn, "new", true)
    check(!hideNew.fetchNew && hideNew.fetchTop, "New This Year hidden: not fetched")
    let hideTop = HomeLayout().hide(builtIn, "top", true)
    check(hideTop.fetchTop && !hideTop.hide(builtIn, "pick", true).fetchTop, "top-rated fetched while One film tonight may need it")
    check(!HomeLayout().hide(builtIn, "picked", true).hide(builtIn, "because", true).fetchRecommendations, "recommendations hidden: not fetched")
    check(HomeLayout.needsReload(before: hideNew, after: HomeLayout()) && !HomeLayout.needsReload(before: HomeLayout(), after: hideNew), "shown again: load again")
    // Add-on catalogue keys are Android's.
    let m = try! AddonManifest.parse(Data(#"{"id":"x","name":"Lists","version":"1","types":["movie"],"resources":["catalog"],"catalogs":[{"type":"movie","id":"top","name":"Top"}]}"#.utf8))
    let row = AddonCatalogs.all([Addon(url: "https://l/manifest.json", manifest: m)])[0]
    check(row.rowId == "addon:Top\u{1F}top\u{1F}movie\u{1F}https://l/manifest.json", "add-on row id as Android's catalogue key")
    // Backups and Send my setup carry it; the sync file doesn't.
    let host = LayoutHost()
    check(PortableBackup.exportFull(host)["homeRows"] == nil, "the default order isn't written")
    host.layout = dec
    let full = PortableBackup.exportFull(host)
    check((full["homeRows"] as? [JSONObject])?.count == 3, "backup carries homeRows")
    check(PortableBackup.exportSync(host)["homeRows"] == nil && (full["settings"] as? JSONObject)?["homeRows"] == nil, "not in the sync file or settings")
    let other = LayoutHost()
    let text = StableJSON.string(full)
    _ = try? await PortableBackup.restore(other, StableJSON.parse(text)!)
    check(other.layout == dec, "restore applies homeRows, unknown ids kept")
    let older = LayoutHost(); older.layout = hideNew
    _ = try? await PortableBackup.restore(older, ["app": "Dipash", "format": 1])
    check(older.layout == hideNew, "a backup without homeRows leaves the order alone")
    var settings = AppSettings()
    settings.homeRows = dec.encode()
    let reread = try! JSONDecoder().decode(AppSettings.self, from: JSONEncoder().encode(settings))
    check(HomeLayout.decode(reread.homeRows) == dec && settings.portable(base: [:])["homeRows"] == nil, "kept in settings.json, not in portable settings")

    // ---------- Ready-made rows ----------
    check(ReadyRows.all.count == 16 && ReadyRows.all.filter { $0.source == .cinemeta }.count == 9 && ReadyRows.all.filter { $0.source == .tmdb }.count == 7,
          "16 ready rows: 9 Cinemeta, 6 TMDB and the country row")
    check(Set(ReadyRows.all.map(\.id)).count == 16 && ReadyRows.all.allSatisfy { ReadyRows.isReady($0.id) }, "ids unique and ready:")
    for r in ReadyRows.all where r.source == .cinemeta {
        guard case .cinemeta(_, let cat, _) = r.query else { check(false, "cinemeta query \(r.id)"); continue }
        check(r.name.hasPrefix("Top-rated") == (cat == "imdbRating") && r.name.hasPrefix("Popular") == (cat == "top"), "name holds to its catalogue: \(r.name)")
    }
    check(ReadyRows.cinemetaURL(.movie, "imdbRating", "Sci-Fi")?.absoluteString == "https://v3-cinemeta.strem.io/catalog/movie/imdbRating/genre=Sci-Fi.json", "Cinemeta genre address")
    check(ReadyRows.cinemetaURL(.series, "imdbRating", nil)?.absoluteString == "https://v3-cinemeta.strem.io/catalog/series/imdbRating.json", "Cinemeta address, all genres")
    var rl = HomeLayout()
    check(rl.readyAdded.isEmpty && rl.readyInfos.isEmpty, "off by default")
    rl = rl.addReady(builtIn, "ready:comedy").addReady(builtIn, "ready:nonsense")
    check(rl.shown(builtIn + rl.readyInfos).last == "ready:comedy" && rl.readyAdded == ["ready:comedy"], "an added row goes at the end; unknown ids not added")
    rl = rl.hide(builtIn + rl.readyInfos, "ready:comedy", true)
    check(!rl.shown(builtIn + rl.readyInfos).contains("ready:comedy"), "a ready row can be hidden like any other")
    check(rl.removeReady("ready:comedy").readyAdded.isEmpty, "removed entirely")
    // The country row.
    ReadyRows.deviceCountry = { "IN" }
    var cl = HomeLayout().addReady(builtIn, ReadyRows.region)
    check(ReadyRows.countryOf(cl) == "IN" && ReadyRows.regionNote("IN", fromDevice: true) == " (this phone's region)", "country from the phone's region")
    check(cl.readyRow(ReadyRows.region)?.name == "Popular films from \(ReadyRows.countryName("IN"))", "named after the country")
    cl = cl.withArg(ReadyRows.region, "FR")
    check(ReadyRows.countryOf(cl) == "FR" && ReadyRows.regionNote("FR", fromDevice: false) == "", "a picked country")
    check(ReadyRows.countryOf(cl.withArg(ReadyRows.region, "ZZ")) == "IN", "a made-up code falls back to the phone's region")
    ReadyRows.deviceCountry = { "" }
    check(ReadyRows.countryOf(HomeLayout()) == "US" && ReadyRows.regionNote("US", fromDevice: true) == " (no region set on this phone)", "no region: the United States, said so")
    check(HomeLayout.decode(cl.encode()).argOf(ReadyRows.region) == "FR", "the country travels with the layout")
    let creq = ReadyRows.tmdbRequest(.tmdbFromCountry, country: "FR", page: 2)!
    check(creq.path == "discover/movie" && creq.query["with_origin_country"] == "FR" && creq.query["vote_count.gte"] == "50"
          && creq.query["sort_by"] == "popularity.desc" && creq.query["page"] == "2" && creq.query["include_adult"] == "false", "country row asks TMDB discover")
    check(ReadyRows.tmdbRequest(.tmdbDiscover(.series, ["with_type": "2"]), country: "US", page: 1)?.path == "discover/tv", "series discover")
    check(ReadyRows.tmdbRequest(.tmdbBestOf(1990, 1999), country: "US", page: 1)?.query["primary_release_date.lte"] == "1999-12-31", "best of a decade")
    // No repeats.
    check(ReadyRows.sameKey(film("tt1", "The Matrix", year: "1999")) == ReadyRows.sameKey(film("tmdb:movie:603", "The matrix!", year: "1999-03-31")), "same film across ids")
    var shown: Set<String> = [ReadyRows.sameKey(film("a"))]
    let six = (0..<7).map { film("r\($0)") }
    check(ReadyRows.fresh([film("a")] + six, shown: &shown)?.count == 7 && shown.count == 8, "leaves out what's shown, adds what's left")
    var again = shown
    check(ReadyRows.fresh(six, shown: &again) == nil, "fewer than six left: not shown")
    let order = ["movies", "ready:comedy", "ready:horror", "ready:docs"]
    let ready: [String: ReadyState] = ["ready:comedy": .loaded(six), "ready:horror": .loaded(six + [film("h")]), "ready:docs": .needsKey]
    let titles = ReadyRows.titles(order: order, ready: ready, shown: [])
    check(titles["ready:comedy"]?.count == 7 && titles["ready:horror"] == nil, "a later row leaves out an earlier row's titles")
    check(ReadyRows.hiddenByRepeats("ready:horror", ready: ready, titles: titles) && !ReadyRows.hiddenByRepeats("ready:docs", ready: ready, titles: titles), "hidden for now only when loaded")
    let kept = ReadyRows.keepOnRetry(["a": .loaded([]), "b": .loading, "c": .needsKey, "d": .unavailable])
    check(Set(kept.keys) == ["a", "b"], "a retry asks again for failed and keyless rows only")
    // The store: a day's cache, offline copy, partial pages, countries apart.
    let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("ready-\(UUID().uuidString)", isDirectory: true)
    defer { try? FileManager.default.removeItem(at: tmp) }
    var clock: Int64 = 1_000_000
    let store = ReadyRowsStore(dir: tmp, now: { clock })
    var calls = 0
    var fail = false
    let cine: (URL, TitleType) async throws -> [Title] = { _, _ in calls += 1; if fail { throw DipashError.message("offline") }; return six + [film("np", poster: false)] }
    let noTmdb: (String, [String: String], TitleType) async throws -> [Title] = { _, _, _ in calls += 1; return [] }
    let comedy = ReadyRows.of("ready:comedy")!
    var st = await store.load(comedy, country: "US", hasKey: false, cinemeta: cine, tmdbPage: noTmdb)
    check(st == .loaded(six) && calls == 1, "Cinemeta row loads without a key; titles without a poster left out")
    st = await store.load(comedy, country: "US", hasKey: false, cinemeta: cine, tmdbPage: noTmdb)
    check(st == .loaded(six) && calls == 1, "kept for a day: no second call")
    clock += ReadyRowsStore.dayMs + 1; fail = true
    st = await store.load(comedy, country: "US", hasKey: false, cinemeta: cine, tmdbPage: noTmdb)
    check(st == .loaded(six) && calls == 2, "a day later, offline: the kept copy shows")
    check(await store.load(ReadyRows.of("ready:horror")!, country: "US", hasKey: false, cinemeta: cine, tmdbPage: noTmdb) == .unavailable, "offline with nothing kept")
    let gems = ReadyRows.of("ready:gems")!
    check(await store.load(gems, country: "US", hasKey: false, cinemeta: cine, tmdbPage: noTmdb) == .needsKey, "TMDB row without a key says so")
    var pages: [String] = []
    let partial: (String, [String: String], TitleType) async throws -> [Title] = { _, q, _ in
        pages.append(q["page"] ?? ""); if q["page"] == "2" { throw DipashError.message("x") }; return six }
    st = await store.load(gems, country: "US", hasKey: true, cinemeta: cine, tmdbPage: partial)
    check(st == .loaded(six) && pages == ["1", "2"], "a later page failing keeps the earlier pages")
    pages = []
    _ = await store.load(gems, country: "US", hasKey: true, cinemeta: cine, tmdbPage: partial)
    check(pages == ["1", "2"], "a short row is asked again next time")
    var countries: [String] = []
    let byCountry: (String, [String: String], TitleType) async throws -> [Title] = { _, q, _ in
        countries.append(q["with_origin_country"] ?? ""); return q["page"] == "1" ? six : [] }
    let regionRow = ReadyRows.regionRow("FR")
    _ = await store.load(regionRow, country: "FR", hasKey: true, cinemeta: cine, tmdbPage: byCountry)
    _ = await store.load(regionRow, country: "DE", hasKey: true, cinemeta: cine, tmdbPage: byCountry)
    _ = await store.load(regionRow, country: "FR", hasKey: true, cinemeta: cine, tmdbPage: byCountry)
    check(countries == ["FR", "FR", "DE", "DE"], "each country kept apart; an empty page ends the row \(countries)")
    let threePages = try? await ReadyRowsStore.tmdbPages { _ in six }
    check(threePages?.count == 21, "three pages at most")

    // ---------- One film tonight ----------
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = TimeZone(identifier: "Asia/Kolkata")!
    func at(_ d: Int, _ h: Int) -> Date { cal.date(from: DateComponents(year: 2026, month: 12, day: d, hour: h))! }
    check(Tonight.evening(at(24, 23), calendar: cal) == Tonight.evening(at(25, 4), calendar: cal), "11 pm and 4 am: the same evening")
    check(Tonight.evening(at(25, 5), calendar: cal) == Tonight.evening(at(24, 23), calendar: cal) + 1, "5 am: a new evening")
    let w = [film("w1"), film("w2"), film("ws", type: .series), film("done")], fav = [film("f1"), film("w1")]
    let cands = Tonight.candidates(watchlist: w, favourites: fav, finished: ["done"], topRated: [film("t1")])
    check(cands.map(\.title.id) == ["w1", "w2", "f1"] && cands.map(\.why) == [.watchlist, .watchlist, .favourite], "films only, watchlist first, then favourites, not watched")
    let newUser = Tonight.candidates(watchlist: [], favourites: [], finished: ["t2"], topRated: [film("t1"), film("t2"), film("ts", type: .series)])
    check(newUser.map(\.title.id) == ["t1"] && newUser[0].why == .topRated, "a new user: a highly rated film from Home's top row")
    check(Tonight.candidates(watchlist: [film("done")], favourites: [], finished: ["done"], topRated: []).isEmpty, "nothing fits: no card")
    check(TonightWhy.watchlist.line == "On your watchlist, and not watched yet." && TonightWhy.favourite.line == "One of your favourites, and not watched here yet.", "reasons, Android's words")
    let many5 = (1...6).map { TonightCandidate(title: film("c\($0)"), why: .watchlist) }
    let ev: Int64 = 20_000
    let first = Tonight.choose(nil, many5, evening: ev, ok: { _ in true })!
    check(first.next.count == 3 && Tonight.choose(nil, many5, evening: ev, ok: { _ in true }) == first, "one film and three others, fixed by the evening")
    check(Tonight.choose(first, many5.reversed(), evening: ev, ok: { _ in true }) == first, "the same all evening")
    let gone = Tonight.choose(first, many5, evening: ev, ok: { $0.title.id != first.current.title.id })!
    check(gone.current == first.next[0] && gone.next.count == 2, "watched or taken off its list: the next one takes its place")
    let started = Tonight.choose(first, many5, evening: ev, ok: { _ in true }, okNext: { $0.title.id != first.next[0].title.id })!
    check(started.current == first.current && started.next.count == 2, "Another skips a film started since; the film shown stays")
    let another = Tonight.another(first)!
    check(another.current == first.next[0] && Tonight.film(another).anotherLeft == 2, "Another: the next, count down")
    check(Tonight.another(Tonight.another(Tonight.another(first)!)!)!.next.isEmpty && Tonight.anotherLine(TonightSaved(evening: ev, current: many5[0], next: [])) == "No others tonight.", "three Anothers at most")
    check(Tonight.anotherLine(first) == "Shows another film from your lists.", "Another said truly")
    check(Tonight.anotherLine(TonightSaved(evening: ev, current: many5[0], next: [TonightCandidate(title: film("t"), why: .topRated)])) == "Shows another highly rated film.", "new user's Another")
    check(Tonight.stillTrue(cands[0], watchlist: ["w1"], favourites: [], finished: []) && !Tonight.stillTrue(cands[0], watchlist: [], favourites: [], finished: [])
          && !Tonight.stillTrue(cands[2], watchlist: [], favourites: ["f1"], finished: ["f1"]), "still true: in its list, not watched")
    let prog = [Progress(key: "w2", title: film("w2"), positionMs: 1, durationMs: 1, finished: true, updatedAt: Date()),
                Progress(key: "tt9:1:1", title: film("tt9"), positionMs: 1, durationMs: 1, finished: true, updatedAt: Date())]
    let fin = Tonight.finished(progress: prog, finishes: [Finish(key: "w1", at: 1, title: "w1", minutes: 90), Finish(key: "tt9:1:2", at: 1, title: "e", minutes: 40)])
    check(fin == ["w2", "w1"], "finished films: history and the finishes record, never episodes")
    let upd = Tonight.update(saved: nil, watchlist: w, favourites: fav, finished: ["done"], inProgress: ["w2"], topRated: [], banner: ["f1"], evening: ev)!
    check(upd.current.title.id == "w1" && upd.next.isEmpty, "a new choice leaves out part-watched films and the banner's")
    let kept2 = Tonight.update(saved: upd, watchlist: w, favourites: fav, finished: ["done"], inProgress: ["w1"], topRated: [], banner: [], evening: ev)
    check(kept2?.current.title.id == "w1", "once shown it stays for the evening even after it's started")
    check(Tonight.update(saved: upd, watchlist: w, favourites: fav, finished: ["done", "w1"], inProgress: ["w2"], topRated: [], banner: ["f1"], evening: ev) == nil,
          "watched and nothing else fits: no card")
    let tfile = tmp.appendingPathComponent("tonight.json")
    TonightStore(file: tfile).write(first)
    check(TonightStore(file: tfile).read() == first && TonightStore(file: nil).read() == nil, "kept in one small file on this device")

    // ---------- TMDB-only titles ----------
    let only = try! JSONSerialization.jsonObject(with: Data(#"{"id":77,"title":"Small Film","release_date":"2019-02-01","poster_path":"/p.jpg","runtime":84,"imdb_id":null,"videos":{"results":[{"site":"YouTube","type":"Trailer","official":true,"key":"abc"}]}}"#.utf8)) as! JSONObject
    let od = Tmdb.parseOnlyDetails(only, .movie)
    check(od?.title.id == "tmdb:movie:77" && od?.runtime == "84 min" && od?.trailerYoutubeId == "abc" && od?.title.year == "2019", "TMDB-only details")
    let tv = try! JSONSerialization.jsonObject(with: Data(#"{"id":5,"name":"Show","episode_run_time":[42]}"#.utf8)) as! JSONObject
    check(Tmdb.parseOnlyDetails(tv, .series)?.runtime == "42 min" && Tmdb.parseOnlyDetails(tv, .series)?.title.id == "tmdb:series:5", "TMDB-only series")
}

func runLogoContrastTests() {
    check(abs(LogoContrast.luminance(r: 1, g: 1, b: 1) - 1) < 0.001 && LogoContrast.luminance(r: 0, g: 0, b: 0) == 0, "luminance ends")
    let black: [UInt8] = [10, 10, 10, 255, 0, 0, 0, 0, 255, 255, 255, 20]
    check((LogoContrast.luminance(rgba: black) ?? 1) < 0.01, "transparent and faint pixels skipped")
    check(LogoContrast.luminance(rgba: [0, 0, 0, 0]) == nil, "nothing visible")
    check(LogoContrast.needsTint(logo: 0.01, background: 0.02) && !LogoContrast.needsTint(logo: 0.9, background: 0.02), "dark logo on dark page tinted, light one not")
    check(LogoContrast.needsTint(logo: 0.85, background: 0.9) && !LogoContrast.needsTint(logo: 0.02, background: 0.9), "light logo on a light page tinted")
}
