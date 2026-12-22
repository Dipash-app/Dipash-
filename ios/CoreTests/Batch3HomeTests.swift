import Foundation

private func hobj(_ s: String) -> JSONObject { (try! JSONSerialization.jsonObject(with: Data(s.utf8))) as! JSONObject }

@MainActor
func runBatch3HomeTests() {
    func t(_ id: String, _ type: TitleType = .movie, bg: Bool = true, name: String? = nil, year: String? = nil) -> Title {
        Title(id: id, type: type, name: name ?? id, background: bg ? "https://b/\(id)" : nil, year: year)
    }
    // ---------- Hero ----------
    let movies = (1...40).map { t("tt\($0)") } + [t("ttnobg", bg: false)]
    let series = (1...20).map { t("ts\($0)", .series) }
    let a = HeroPicker.pick(movies: movies, series: series, exclude: ["tt1"], day: 100, seed: 5)
    let b = HeroPicker.pick(movies: movies, series: series, exclude: ["tt1"], day: 100, seed: 5)
    check(a.count == 7 && a.map(\.id) == b.map(\.id), "hero: 7, same day same set")
    check(a.filter { $0.type == .series }.count == 2, "hero: two series")
    check(!a.contains { $0.id == "tt1" || $0.id == "ttnobg" }, "hero: finished and no-artwork left out")
    let c = HeroPicker.pick(movies: movies, series: series, exclude: [], day: 100, seed: 99)
    let d = HeroPicker.pick(movies: movies, series: series, exclude: [], day: 101, seed: 5)
    check(Set(c.map(\.id)) == Set(HeroPicker.pick(movies: movies, series: series, exclude: [], day: 100, seed: 5).map(\.id)), "hero: launch seed only changes order")
    check(Set(d.map(\.id)) != Set(c.map(\.id)), "hero: new set next day")
    check(HeroPicker.pick(movies: [t("tt1")], series: [], exclude: [], day: 1, seed: 1).count == 1, "hero: few titles")

    // ---------- Because you watched / picks ----------
    let r1 = BecauseRow(seed: "A", items: ["x", "y", "z", "q", "w"].map { t($0) })
    let r2 = BecauseRow(seed: "B", items: ["y", "x", "k", "l", "m", "n"].map { t($0) })
    check(r1.heading == "Because you watched A", "because heading")
    check(HomePicks.picksFor([r1, r2]).map(\.id) == ["x", "y"], "picked for you: shared first \(HomePicks.picksFor([r1, r2]).map(\.id))")
    check(HomePicks.picksFor([r1]).isEmpty, "picks need two seeds")
    let rows = HomePicks.rows([r1, r2])
    check(rows.count == 1 && rows[0].heading == "Because you watched B", "rows: picks under 4 hidden, short rows hidden \(rows.map(\.heading))")
    let now = Date()
    func prog(_ key: String, _ name: String, _ ago: Double, finished: Bool = false, pos: Int64 = 60_000) -> Progress {
        Progress(key: key, title: Title(id: String(key.split(separator: ":")[0]), type: key.contains(":") ? .series : .movie, name: name),
                 episodeLine: nil, positionMs: pos, durationMs: 3_600_000, finished: finished, updatedAt: now.addingTimeInterval(-ago))
    }
    let seeds = HomePicks.seeds(progress: [prog("tt1", "One", 10), prog("tt2:1:1", "Two", 5), prog("tt2:1:2", "Two", 1), prog("tt3", "Three", 20), prog("tt4", "Four", 30)],
                                watchlist: [t("tt1"), t("tt9", name: "Nine"), t("kitsu:1"), t("tt8")])
    check(seeds.map(\.id) == ["tt2", "tt1", "tt3", "tt9", "tt8"] && seeds[0].type == .series, "seeds \(seeds.map(\.id))")
    check(HomePicks.tonightsPick(top: [t("a"), t("b")], topSeries: [t("c")], excluding: ["a"], dayOfYear: 3)?.id == "c", "tonight's pick daily")
    check(HomePicks.tonightsPick(top: [], topSeries: [], excluding: [], dayOfYear: 3) == nil, "no pick")

    // ---------- Next up / Safe Story ----------
    let eps = [Episode(id: "s:0:1", season: 0, number: 1, name: "Special")] + (1...3).flatMap { s in (1...3).map { Episode(id: "e\(s)\($0)", season: s, number: $0, name: "E", released: s == 3 && $0 == 3 ? "2999-01-01" : "2020-01-01") } }
    let today = "2026-12-06"
    check(NextUp.pick(eps, [], today: today)?.episode.id == "e11", "next: first")
    check(NextUp.pick(eps, [], requireStarted: true, today: today) == nil, "next: not started")
    check(NextUp.pick(eps, [prog("tt5:1:2", "S", 1, pos: 600_000)], today: today) == NextUp.Pick(episode: eps[2], resume: true), "next: resume")
    check(NextUp.pick(eps, [prog("tt5:1:3", "S", 1, finished: true)], today: today)?.episode.id == "e21", "next: after finished")
    check(NextUp.pick(eps, [prog("tt5:3:2", "S", 1, finished: true)], today: today) == nil, "next: unaired")
    let w: Set<EpisodeKey> = [EpisodeKey(season: 1, number: 1), EpisodeKey(season: 2, number: 2)]
    let hidden = SafeStory.hidden(eps, watched: w)
    check(!hidden.contains(EpisodeKey(season: 2, number: 3)) && hidden.contains(EpisodeKey(season: 3, number: 1)) && !hidden.contains(EpisodeKey(season: 1, number: 2)), "safe story: after next hidden")
    check(remainingLabel(88 * 60_000) == "1h 28m left" && remainingLabel(12 * 60_000) == "12m left" && remainingLabel(1000) == "1m left", "remaining label")

    // ---------- Images ----------
    check(ImageUrls.sized("https://image.tmdb.org/t/p/original/a.jpg", 400) == "https://image.tmdb.org/t/p/w500/a.jpg", "tmdb sized")
    check(ImageUrls.sized("https://image.tmdb.org/t/p/w185/a.jpg", 400) == "https://image.tmdb.org/t/p/w185/a.jpg", "tmdb smaller kept")
    check(ImageUrls.sized("https://m.media-amazon.com/images/M/MV5Babc@._V1_.jpg", 400) == "https://m.media-amazon.com/images/M/MV5Babc@._V1_SX400.jpg", "amazon sized")
    check(ImageUrls.backoffMs(0) == 1500 && ImageUrls.backoffMs(3) == 12_000 && ImageUrls.backoffMs(9) == 15_000, "backoff")
    check(ImageUrls.maxRetries == 4, "a cover is retried 4 times while on screen, then waits until it next appears")
    check(ImageUrls.metahub("https://images.metahub.space/poster/medium/tt123/img")! == ("tt123", "poster"), "metahub parse")
    check(ImageUrls.initials("Robert de Niro") == "RD", "initials")

    // ---------- Palette / settings ----------
    check(ThemeMode.parse("Light") == .lumiere && ThemeMode.parse(nil) == .obsidian && ThemeMode.parse("Midnight") == .midnight, "theme parse")
    check(AccentChoice.rose.on(.lumiere) == 0x9C5F5A && AccentChoice.signature.on(.midnight) == 0xA6C8F0, "accent colours")
    var st = AppSettings()
    st.apply(portable: ["theme": "Light", "accent": "Sage"])
    check(st.theme == .lumiere && st.accent == .sage, "theme from Android")
    check(st.portable(base: ["theme": "Light"]).str("theme") == "Light" && st.portable(base: [:]).str("accent") == "Sage", "theme to Android")
    let old = try! JSONDecoder().decode(AppSettings.self, from: Data(#"{"safeStory":true,"theme":"Bogus"}"#.utf8))
    check(old.safeStory && old.theme == .obsidian && old.accent == .signature, "old settings load")
    let enc = try! JSONDecoder().decode(AppSettings.self, from: JSONEncoder().encode(st))
    check(enc.theme == .lumiere && enc.accent == .sage, "theme saved")

    // ---------- TMDB parsing ----------
    let root = hobj("""
    {"id":603,"title":"The Matrix","vote_average":8.2,"vote_count":20000,"belongs_to_collection":{"id":2344},
     "created_by":[],"credits":{"cast":[{"id":1,"name":"Keanu Reeves","character":"Neo","profile_path":"/k.jpg"}],
     "crew":[{"id":9,"name":"Lana","job":"Writer"},{"id":9,"name":"Lana","job":"Director"},{"id":7,"name":"Don","job":"Director of Photography"},{"id":5,"name":"Gaffer","job":"Gaffer"}]},
     "seasons":[{"season_number":1,"name":"Season 1","episode_count":8,"air_date":"2019-01-01","poster_path":"/s.jpg"}]}
    """)
    let crew = Tmdb.parseCrew(root)
    check(crew.map { $0.role ?? "" } == ["Director", "Writer", "Director of Photography"], "crew order \(crew.map { $0.role ?? "" })")
    let makers = Tmdb.makers(crew)
    check(makers.count == 2 && makers[0].role == "Director · Writer", "makers joined")
    check(Tmdb.score(root) == 8.2 && Tmdb.parseSeasons(root).first?.poster == "https://image.tmdb.org/t/p/w342/s.jpg", "score and seasons")
    let ref = Tmdb.parseTitle(hobj(#"{"id":11,"name":"Show","media_type":"tv","first_air_date":"2001-02-03","poster_path":"/p.jpg","backdrop_path":"/b.jpg"}"#), .movie)
    check(ref?.id == "tmdb:series:11" && ref?.type == .series && ref?.year == "2001" && ref?.background == "https://image.tmdb.org/t/p/w1280/b.jpg", "tmdb title")
    check(ref?.tmdbRef?.tmdbId == 11 && Tmdb.parseTitleId("tmdb:movie:603")! == (.movie, 603) && Tmdb.parseTitleId("tt1") == nil, "tmdb ids")
    let season = Tmdb.parseSeason(hobj(#"{"episodes":[{"episode_number":2,"season_number":1,"name":"Real name","overview":"o","still_path":"/x.jpg","air_date":"2020-01-01"}]}"#), number: 1)
    let merged = Tmdb.merge([Episode(id: "a", season: 1, number: 2, name: "Episode 2"), Episode(id: "b", season: 1, number: 3, name: "Kept")], with: season)
    check(merged[0].name == "Real name" && merged[0].thumbnail == "https://image.tmdb.org/t/p/w300/x.jpg" && merged[0].id == "a" && merged[1].name == "Kept", "episode merge")
    let facts = Tmdb.parseFacts(hobj(#"{"origin_country":["KR","KR"],"original_language":"ko","first_air_date":"2021-09-17"}"#), .series)
    check(facts == TitleFacts(countries: ["KR"], language: "ko", year: 2021), "facts")

    // ---------- Person ----------
    let person = Tmdb.parsePersonFull(hobj("""
    {"id":1,"name":"A","birthday":"1960-11-12","deathday":null,"known_for_department":"Acting","combined_credits":{
     "cast":[{"id":1,"media_type":"movie","title":"Old","release_date":"1990-01-01","character":"Hero","popularity":5},
             {"id":2,"media_type":"tv","name":"Talk","genre_ids":[10767],"character":"x"},
             {"id":3,"media_type":"movie","title":"Doc","character":"Himself"},
             {"id":4,"media_type":"movie","title":"Soon","character":"Lead","popularity":9},
             {"id":1,"media_type":"movie","title":"Old","release_date":"1990-01-01","character":"Twin","popularity":2},
             {"id":5,"media_type":"movie","title":"Academy Awards","release_date":"2000-01-01"}],
     "crew":[{"id":1,"media_type":"movie","title":"Old","release_date":"1990-01-01","job":"Director","department":"Directing"}]}}
    """))!
    check(person.filmography.map { $0.title.name } == ["Soon", "Old", "Old"], "filmography \(person.filmography.map { $0.title.name })")
    check(person.filmography[1].role == "Hero · Twin" && person.knownFor.first?.name == "Soon", "roles merged, known for")
    check(PersonFacts.tabs(person.filmography, main: "Acting").map { $0.0 } == ["Acting", "Directing"], "tabs")
    check(PersonFacts.date("1940-11-02") == "2 Nov 1940" && PersonFacts.date("1940") == "1940", "date")
    check(PersonFacts.lifeLine("1960-11-12", nil, today: "2024-11-11") == "Age 63 · Born 12 Nov 1960", "life line")
    check(PersonFacts.lifeLine("1940-11-12", "1992-07-27", today: "2024-01-01") == "Born 12 Nov 1940 · Died 27 Jul 1992, aged 51", "life line died")
    check(PersonFacts.yearsActive(person.filmography, deathday: nil, thisYear: 2026) == "1990" && PersonFacts.yearLabel(nil, thisYear: 2026) == "Soon" && PersonFacts.yearLabel("2030", thisYear: 2026) == "Soon", "years")
    check(PersonFacts.job("Sound") == "Music" && PersonFacts.count(1, "title") == "1 title" && PersonFacts.count(3, "title") == "3 titles", "job/count")

    // ---------- Universe ----------
    let col = TitleCollection(id: 1, name: "The Matrix Collection", parts: [t("tmdb:movie:3", year: "2003"), t("tmdb:movie:1", year: "1999"), t("tmdb:movie:9", year: "2099")])
    let u = Universe.build(col, imdbOf: ["tmdb:movie:1": "tt0133093", "tmdb:movie:3": "tt0234215"], watchedImdb: ["tt0133093"], currentIds: ["tmdb:movie:3"], thisYear: 2026)
    check(u.items.map(\.title.id) == ["tt0133093", "tt0234215", "tmdb:movie:9"] && u.items[0].watched && u.items[1].current && !u.items[2].released, "universe build")
    check(u.next?.number == 2 && u.line == "Release order · 1 of 2 watched", "universe line \(u.line)")

    // ---------- Passport ----------
    let wl = PassportMath.watched([prog("tt1", "One", 1, finished: true), prog("tt2:1:1", "Two", 2, finished: true), prog("tt2:1:2", "Two", 3, finished: true), prog("tt3", "Three", 4)])
    check(wl.map(\.imdbId) == ["tt1", "tt2"] && wl[1].type == .series, "passport watched")
    let sum = PassportMath.summarize(wl, facts: ["tt1": TitleFacts(countries: ["IN", "GB"], language: "hi", year: 1965)])
    check(sum.films == 1 && sum.series == 1 && sum.countries.count == 2 && sum.unknown == 1 && sum.decades.first?.0 == 1960, "passport sums")
    check(sum.stamps.count == 13 && sum.stamps.first { $0.id == "classic" }?.earned == true && sum.stamps.first { $0.id == "first" }?.earned == true, "stamps")
    check(PassportMath.flag("in") == "🇮🇳" && PassportMath.flag("x") == "🌐", "flags")
    let dir = FileManager.default.temporaryDirectory.appendingPathComponent("passport-test-\(UUID().uuidString)")
    let store = PassportStore(dir: dir)
    store.save(["tt1": TitleFacts(countries: ["US"], language: "en", year: 1999)])
    check(store.cached()["tt1"]?.year == 1999, "passport file")
    try? FileManager.default.removeItem(at: dir)

    // ---------- Catalog details / trailers ----------
    let det = Cinemeta.parseDetails(hobj(#"{"id":"tt1","name":"X","writer":["W1","W2"],"trailers":[{"source":"yt123","type":"Trailer"}]}"#), .movie)
    check(det?.writers == ["W1", "W2"] && det?.trailerYoutubeId == "yt123", "writers and trailer")
    runBatch3HomeArtworkTests()
    runBatch3HomeCatalogTests()
}

@MainActor
func runBatch3HomeArtworkTests() {
    let find = (try! JSONSerialization.jsonObject(with: Data(#"{"movie_results":[],"tv_results":[{"poster_path":"/p.jpg","backdrop_path":"/b.jpg"}]}"#.utf8))) as! JSONObject
    check(Tmdb.artwork(find, kind: "poster") == "https://image.tmdb.org/t/p/w500/p.jpg" && Tmdb.artwork(find, kind: "background") == "https://image.tmdb.org/t/p/w1280/b.jpg", "tmdb alternative artwork")
}

@MainActor
func runBatch3HomeCatalogTests() {
    let m = try! AddonManifest.parse(Data(#"{"id":"x","name":"Lists","version":"1","types":["movie"],"resources":["catalog","meta"],"idPrefixes":["kitsu"],"catalogs":[{"type":"movie","id":"top week","name":"Top"},{"type":"anime","id":"a","name":"Anime"},{"type":"series","id":"s","name":"Need","extra":[{"name":"search","isRequired":true}]}]}"#.utf8))
    let rows = AddonCatalogs.rows([Addon(url: "https://l/manifest.json", manifest: m), Addon(url: "https://v3-cinemeta.strem.io/manifest.json", manifest: m)])
    check(rows.count == 1 && rows[0].name == "Top" && rows[0].addonName == "Lists" && rows[0].url?.absoluteString == "https://l/catalog/movie/top%20week.json", "addon home rows \(rows.map(\.name))")
}
