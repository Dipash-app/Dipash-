import Foundation

/// Cinema Journal phase 2: facts kept per film, collected stamps and the Home's editions (mirroring Android's
/// JournalPhaseTwoDataTest). Sample data is made up.
func runJournalEditionsTests() async {
    func obj(_ s: String) -> JSONObject { (try? JSONSerialization.jsonObject(with: Data(s.utf8))) as? JSONObject ?? [:] }
    func film(_ i: Int, _ name: String? = nil) -> Title {
        Title(id: "tt000000\(i)", type: .movie, name: name ?? "Film \(i)", poster: "p\(i)", background: "b\(i)", year: "20\(10 + i)")
    }

    // ---------- TMDB facts keep release, directors and votes ----------
    let f = Tmdb.parsePassportFacts(obj("""
    {"title":"The Quiet Year","release_date":"2001-12-20","original_language":"en","production_countries":[{"iso_3166_1":"GB"}],
     "vote_average":7.6,"vote_count":2400,"backdrop_path":"/b.jpg",
     "credits":{"crew":[{"id":9,"name":"Mara Quinn","job":"Director"},{"id":9,"name":"Mara Quinn","job":"Director"},{"id":78,"name":"Lena Ito","job":"Director of Photography"}]}}
    """), .movie, id: 501)
    check(f.countries == ["GB"] && f.year == 2001 && f.release == "2001-12-20", "facts: country, year, release")
    check(f.directors == [PassportDirector(id: 9, name: "Mara Quinn")], "facts: directors once")
    check(f.tmdbId == 501 && f.vote == 7.6 && f.votes == 2400 && f.name == "The Quiet Year", "facts: id, vote, name")
    check(f.backdrop?.hasSuffix("/w1280/b.jpg") == true, "facts: backdrop")
    check(f.basic == TitleFacts(countries: ["GB"], language: "en", year: 2001), "facts: the passport's part")

    // ---------- Hidden gems keep their vote counts ----------
    let gems = Tmdb.parseGems(obj(#"{"results":[{"id":7,"title":"Small Hours","vote_average":7.9,"vote_count":1240,"popularity":3.1,"backdrop_path":"/s.jpg","release_date":"2016-02-01"},{"id":8}]}"#))
    check(gems.count == 1 && gems.first?.title.id == "tmdb:movie:7" && gems.first?.votes == 1240 && gems.first?.title.year == "2016", "gems")
    let directed = Tmdb.parseDirected(obj(#"{"crew":[{"id":1,"media_type":"movie","title":"A","job":"Director","vote_count":500,"popularity":2},{"id":2,"media_type":"movie","title":"B","job":"Director","vote_count":900,"popularity":9},{"id":3,"media_type":"movie","title":"C","job":"Writer","vote_count":900,"popularity":9},{"id":4,"media_type":"movie","title":"D","job":"Director","vote_count":20,"popularity":50}]}"#))
    check(directed.map(\.name) == ["B", "A"], "directed films, popular first")

    // ---------- Passport facts are looked up again when old or stale ----------
    let dir = FileManager.default.temporaryDirectory.appendingPathComponent("journal-editions-\(UUID().uuidString)")
    try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    // A copy written by an older version (no "v"): looked up again for its release date and directors.
    try? Data(#"{"tt0000001":{"countries":["FR"],"language":"fr","year":1960}}"#.utf8).write(to: dir.appendingPathComponent("passport.json"))
    final class Box: @unchecked Sendable {
        private let lock = NSLock()
        var now = 1_000.0
        private var n = 0
        var calls: Int { lock.lock(); defer { lock.unlock() }; return n }
        func call() { lock.lock(); n += 1; lock.unlock() }
    }
    let box = Box()
    let store = PassportStore(dir: dir, clock: { box.now })
    check(store.cached()["tt0000001"]?.countries == ["FR"], "old files load")
    let lookup: @Sendable (TitleType, String) async -> PassportFacts? = { _, _ in
        box.call()
        return PassportFacts(countries: ["FR"], language: "fr", year: 1960, release: "1960-05-11", directors: [PassportDirector(id: 3, name: "Agnès Varda")], tmdbId: 33)
    }
    let w = [PassportWatched(imdbId: "tt0000001", type: .movie, name: "Cléo")]
    let got = await store.fill(w, lookup: lookup)
    check(got["tt0000001"]?.directors.first?.name == "Agnès Varda" && box.calls == 1, "old entry looked up again")
    _ = await store.fill(w, lookup: lookup)
    check(box.calls == 1, "fresh copies aren't asked again")
    box.now += PassportStore.refreshMs + 1
    _ = await store.fill(w, lookup: lookup)
    check(box.calls == 2, "after 60 days the copy is refreshed")
    check(store.cached()["tt0000001"]?.release == "1960-05-11" && store.entries()["tt0000001"]?.v == 2, "saved as version 2")
    let many = (0..<20).map { PassportWatched(imdbId: "tt10\($0)", type: .movie, name: "M\($0)") }
    _ = await store.fill(many, max: 12, lookup: lookup)
    check(box.calls == 14, "at most 12 new lookups")
    let round = PassportStore.decode(StableJSON.data(PassportStore.encode(store.entries())))
    check(round == store.entries(), "file format round trip")
    try? FileManager.default.removeItem(at: dir)

    // ---------- Stamps are firsts and milestones named by their film ----------
    var sf: [String: PassportFacts] = [:]
    var watched: [PassportWatched] = (1...12).map { i in
        let id = String(format: "tt00000%02d", i)
        sf[id] = PassportFacts(countries: i == 1 ? ["JP"] : ["FR"], language: i <= 10 ? "fr" : "en", year: i == 3 ? 1975 : 2010,
                               directors: i <= 5 ? [PassportDirector(id: 9, name: "Agnès Varda")] : [])
        return PassportWatched(imdbId: id, type: .movie, name: "Film \(i)", at: Double(i * 1000))
    }
    watched.append(PassportWatched(imdbId: "tt0000099", type: .series, name: "A Show", at: 99_000))
    sf["tt0000099"] = PassportFacts(countries: ["KR"], language: "ko", year: 2020)
    let stamps = PassportMath.collected(watched, facts: sf)
    var byId: [String: CollectedStamp] = [:]
    for s in stamps { byId[s.id] = s }
    check(byId["country:JP"]?.film == "Film 1" && byId["country:JP"]?.title == "First from Japan", "first from Japan \(byId["country:JP"]?.title ?? "-")")
    check(byId["country:FR"]?.film == "Film 2", "first from France")
    check(byId["decade:1970"]?.mark == "’70s" && byId["decade:1970"]?.film == "Film 3", "decade")
    check(byId["language:fr"]?.title == "First in French" && byId["language:en"]?.film == "Film 11", "languages \(byId["language:fr"]?.title ?? "-")")
    check(byId["director:9"]?.title == "Five by Agnès Varda" && byId["director:9"]?.film == "Film 5", "five by one director")
    check(byId["world10"]?.film == "Film 10" && byId["world10"]?.kind == .world, "ten not in English")
    check(stamps.first?.film == "Film 11", "newest first")
    check(!stamps.contains { $0.film == "A Show" }, "series don't collect stamps")

    // ---------- The Home's editions ----------
    let films = [OwnFilm(title: film(1), watched: true), OwnFilm(title: film(2), watched: false), OwnFilm(title: film(3), watched: false), OwnFilm(title: film(4), watched: true)]
    let mara = [PassportDirector(id: 9, name: "Mara Quinn")]
    let facts: [String: PassportFacts] = [
        "tt0000001": PassportFacts(countries: [], language: "en", year: 2001, release: "2001-12-20", directors: mara, tmdbId: 101, vote: 7.8, votes: 5000),
        "tt0000002": PassportFacts(countries: [], language: "en", year: 2014, release: "2014-03-01", directors: mara, tmdbId: 102, vote: 8.1, votes: 23000),
        "tt0000003": PassportFacts(countries: [], language: "en", year: 2016, release: "2016-02-29", directors: [PassportDirector(id: 5, name: "Jon Lee")], tmdbId: 103, vote: 6.0, votes: 40),
        "tt0000004": PassportFacts(countries: [], language: "en", year: 2020, release: "2020-12-20", tmdbId: 104),
    ]

    let ann = JournalEditionsMath.anniversaries(films, facts: facts, today: JournalDay(year: 2026, month: 12, day: 20))
    check(ann.map { "\($0.film.imdbId):\($0.years)" } == ["tt0000001:25", "tt0000004:6"], "anniversaries, round numbers first")
    check(ann.first?.releasedText == "20 December 2001", "release text")
    check(JournalEditionsMath.anniversaries(films, facts: facts, today: JournalDay(year: 2026, month: 2, day: 28)).map(\.years) == [10], "29 February on the 28th")
    check(!JournalEditionsMath.anniversaries(films, facts: facts, today: JournalDay(year: 2001, month: 12, day: 20)).contains { $0.years < 1 }, "not in its own year")
    check(JournalDay(iso: "2023-02-29") == nil && JournalDay(iso: "2024-02-29") != nil && JournalDay(year: 2026, month: 12, day: 20).dayOfYear == 354, "days")

    let d = JournalEditionsMath.doubleFeature(films, facts: facts, day: 3)
    check(d?.first.name == "Film 1" && d?.second.name == "Film 2" && d?.link == "Both directed by Mara Quinn" && d?.personId == 9, "double feature")
    check(d?.director == "Mara Quinn", "double feature director")
    check(JournalEditionsMath.doubleFeature(Array(films.prefix(1)), facts: facts, day: 0) == nil, "no pair, no double feature")
    let fb = JournalEditionsMath.doubleFeatureFromCredits(feature: film(5, "Tonight"), director: mara[0], others: [film(5, "Tonight"), film(0, "Earlier")])
    check(fb?.first.name == "Earlier" && fb?.second.name == "Tonight", "double feature from credits")

    func gem(_ id: Int) -> HiddenGem { HiddenGem(title: Title(id: "tmdb:movie:\(id)", type: .movie, name: "G\(id)", background: "b"), votes: 900, popularity: 2) }
    check(JournalEditionsMath.unexpected([gem(101), gem(105)], exclude: [101, 102], day: 7)?.title.name == "G105", "unexpected skips your films")
    check(JournalEditionsMath.unexpected([gem(101)], exclude: [101], day: 0) == nil, "unexpected: nothing left")

    if let facts0 = FrameParsing.parseFacts(FrameSample.sparql) {
        let article = FrameParsing.article(facts0, extract: FrameSample.extract)
        let r = JournalEditionsMath.threeReasons(film(2), facts: facts["tt0000002"], article: article, watchedByDirector: [9: film(1)])
        check(r?.reasons.map(\.text) == [
            "It won 2 awards, including the Sutherland Trophy",
            "Rated 8.1 out of 10 by 23,000 people on TMDB",
            "Directed by Mara Quinn, who also made Film 1, which you've watched",
        ], "three reasons \(r?.reasons.map(\.text) ?? [])")
        check(JournalEditionsMath.threeReasons(film(3), facts: facts["tt0000003"], article: nil, watchedByDirector: [:]) == nil, "a thin film gets no block")

        var pictured = article
        pictured.facts.places = [FramePlace(name: "Orkney", image: "img", lat: 59, lon: -3, country: "GB", wiki: nil),
                                 FramePlace(name: "Stromness", image: nil, lat: nil, lon: nil, country: "GB", wiki: nil)]
        let spots = JournalEditionsMath.places([(film(1), pictured), (film(2), nil)], day: 0)
        check(spots.map(\.place.name) == ["Orkney", "Stromness"] && spots.first?.film.name == "Film 1", "somewhere on Earth leads with a picture")
        var bare = article
        bare.facts.places = [FramePlace(name: "x", image: nil, lat: nil, lon: nil, country: nil, wiki: nil)]
        check(JournalEditionsMath.places([(film(1), bare)], day: 0).isEmpty, "no picture, no block")
    } else {
        check(false, "frame sample parses")
    }

    let own = JournalEditionsMath.ownFilms(watched: [PassportWatched(imdbId: "tt0000001", type: .movie, name: "One"), PassportWatched(imdbId: "tt0000009", type: .series, name: "Show")],
                                           listed: [film(1), film(2), Title(id: "tmdb:movie:5", type: .movie, name: "No IMDb")], facts: facts)
    check(own.map { "\($0.imdbId):\($0.watched)" } == ["tt0000001:true", "tt0000002:false"], "your films: finished and listed, once")

    // ---------- The loader: once a day, few lookups ----------
    let dir2 = FileManager.default.temporaryDirectory.appendingPathComponent("journal-editions-load-\(UUID().uuidString)")
    final class Counter: @unchecked Sendable {
        private let lock = NSLock()
        private var f = 0
        var facts: Int { lock.lock(); defer { lock.unlock() }; return f }
        func fact() { lock.lock(); f += 1; lock.unlock() }
        var pages: [Int] = []
        var frame = 0
    }
    let n = Counter()
    var src = JournalEditionsSources(facts: nil, gems: nil, directed: nil, frameCached: { _ in nil }, frameLoad: { _ in n.frame += 1; return nil })
    src.facts = { @Sendable _, id in n.fact(); return facts[id] }
    src.gems = { page in n.pages.append(page); return [gem(101), gem(300)] }
    let editions = JournalEditions(store: PassportStore(dir: dir2))
    let today = JournalDay(year: 2026, month: 12, day: 20)
    let ownWatched = [PassportWatched(imdbId: "tt0000001", type: .movie, name: "Film 1", at: 1), PassportWatched(imdbId: "tt0000004", type: .movie, name: "Film 4", at: 2)]
    let e = await editions.load(watched: ownWatched, listed: [film(2), film(3)], feature: nil, sources: src, today: today)
    check(n.facts == 4 && n.pages == [354 % 5 + 1], "one discover page, lookups for your films")
    check(e.anniversaries.first?.years == 25 && e.doubleFeature?.personId == 9 && e.unexpected?.title.name == "G300", "editions built")
    check(e.reasons == nil && e.places.isEmpty && n.frame == 3, "Beyond the Frame: at most three fetches \(n.frame)")
    _ = await editions.load(watched: ownWatched, listed: [film(2), film(3)], feature: nil, sources: src, today: today)
    check(n.facts == 4 && n.pages.count == 1 && n.frame == 3, "kept for the day")
    try? FileManager.default.removeItem(at: dir2)
}
