import Foundation

/// Batch E: Connections, Déjà vu, Film Archaeologist (Wikidata) and Wikidata photos.
func runBatchETests() {
    func json(_ s: String) -> JSONObject { (try? JSONSerialization.jsonObject(with: Data(s.utf8))) as? JSONObject ?? [:] }
    func p(_ id: Int, _ name: String, _ role: String? = nil) -> Person { Person(id: id, name: name, role: role, photo: nil) }
    func w(_ id: Int, _ name: String, pop: Double = 1, votes: Int = 0, type: TitleType = .movie, year: String? = nil) -> PersonWork {
        PersonWork(type: type, tmdbId: id, name: name, poster: nil, year: year, popularity: pop, votes: votes, role: nil)
    }

    // ---------- Connections: who is looked up ----------
    let cast = (1...9).map { p($0, "Actor \($0)", "Role \($0)") }
    let crew = [p(100, "Dir", "Director"), p(101, "Writer", "Screenplay"), p(102, "Comp", "Original Music Composer"),
                p(103, "DoP", "Director of Photography"), p(100, "Dir", "Writer")]
    let picked = Connections.pickPeople(cast: cast, crew: crew)
    check(picked.count == 8, "at most 8 people \(picked.count)")
    check(picked.first?.id == 100, "director first")
    check(picked.map(\.id) == [100, 1, 2, 3, 4, 5, 6, 101], "director, top 6 cast, then writer \(picked.map(\.id))")
    let fewer = Connections.pickPeople(cast: Array(cast.prefix(2)), crew: crew)
    check(fewer.map(\.id) == [100, 1, 2, 101, 102, 103], "composer and cinematographer fill in \(fewer.map(\.id))")
    check(Connections.pickPeople(cast: [p(-1, "Catalog only")], crew: []).isEmpty, "only TMDB people")
    let series = Connections.pickPeople(cast: [p(1, "A")], crew: [p(50, "Maker", "Creator")])
    check(series.first?.id == 50, "creator leads for series")
    check(Connections.pickPeople(cast: [p(7, "Same")], crew: [p(7, "Same", "Director")]).count == 1, "one entry per person")

    // ---------- Connections: parsing combined_credits ----------
    let cc = json("""
    {"cast":[
      {"id":1,"media_type":"movie","title":"Inception","release_date":"2010-07-15","popularity":80,"vote_count":30000,"character":"Cobb","poster_path":"/i.jpg"},
      {"id":2,"media_type":"tv","name":"Talk Show","genre_ids":[10767],"character":"Guest"},
      {"id":3,"media_type":"movie","title":"Making Of","character":"Himself (archive footage)"},
      {"id":4,"media_type":"tv","name":"Doc","character":"Self - Host"},
      {"id":5,"media_type":"movie","title":"Selfless","character":"Selfridge"},
      {"id":6,"media_type":"person","name":"Nope"},
      {"id":7,"media_type":"tv","name":"News","genre_ids":["10763"],"character":"Anchor"}
    ],"crew":[
      {"id":1,"media_type":"movie","title":"Inception","job":"Producer"},
      {"id":8,"media_type":"movie","title":"Their Film","job":"Director","release_date":""}
    ]}
    """)
    let works = Connections.parseWorks(cc)
    check(works.map(\.tmdbId) == [1, 5, 8], "talk shows, news, Self credits and non-titles left out \(works.map(\.tmdbId))")
    check(works.first?.role == "Cobb · Producer", "roles joined \(works.first?.role ?? "")")
    check(works.first?.year == "2010" && works.first?.votes == 30000 && works.first?.poster == "https://image.tmdb.org/t/p/w342/i.jpg", "work fields")
    check(works.last?.year == nil, "empty date is no year")
    check(Connections.isSelf("Self") && Connections.isSelf("herself") && Connections.isSelf("Themselves") && !Connections.isSelf("Selfridge") && !Connections.isSelf(nil), "self detection")
    check(works.first?.title.id == "tmdb:movie:1", "work opens as a TMDB title")

    // ---------- Connections: together in ----------
    let nolan = p(10, "Christopher Nolan", "Director"), caine = p(11, "Michael Caine", "Alfred"), hardy = p(12, "Tom Hardy", "Bane")
    let map: [Int: [PersonWork]] = [
        10: [w(1, "This Film"), w(2, "The Prestige", pop: 50), w(3, "Interstellar", pop: 90), w(4, "Dunkirk", pop: 40)],
        11: [w(1, "This Film"), w(2, "The Prestige", pop: 50), w(3, "Interstellar", pop: 90), w(4, "Dunkirk", pop: 40), w(5, "Alone", pop: 99)],
        12: [w(4, "Dunkirk", pop: 40), w(4, "Dunkirk", pop: 40), w(6, "Venom", pop: 70)],
    ]
    let together = Connections.togetherIn(people: [nolan, caine, hardy], works: map, excludeKey: "movie:1")
    check(together.map(\.work.tmdbId) == [4, 3, 2], "most shared first, then popular \(together.map(\.work.tmdbId))")
    check(together.first?.line == "Christopher Nolan · Michael Caine · Tom Hardy", "people line \(together.first?.line ?? "")")
    check(!together.contains { $0.work.tmdbId == 1 }, "this title left out")
    check(!together.contains { $0.work.tmdbId == 5 || $0.work.tmdbId == 6 }, "needs two people")
    let tie = Connections.togetherIn(people: [nolan, caine], works: [10: [w(20, "A", pop: 5, votes: 10), w(21, "B", pop: 5, votes: 99)],
                                                                     11: [w(20, "A", pop: 5, votes: 10), w(21, "B", pop: 5, votes: 99)]], excludeKey: "")
    check(tie.map(\.work.tmdbId) == [21, 20], "votes break ties")
    let many = Connections.togetherIn(people: [nolan, caine], works: [10: (100..<120).map { w($0, "T\($0)") }, 11: (100..<120).map { w($0, "T\($0)") }], excludeKey: "")
    check(many.count == 10, "at most 10 cards")
    check(Connections.togetherIn(people: [nolan, caine], works: [10: [w(1, "X", type: .movie)], 11: [w(1, "X", type: .series)]], excludeKey: "").isEmpty, "a film and a series with one id differ")

    // ---------- Connections: from your history ----------
    let murphy = p(30, "Cillian Murphy")
    let hist: [Int: [PersonWork]] = [30: [w(60, "Peaky Blinders", type: .series, year: "2013"), w(61, "Oppenheimer", year: "2023"), w(62, "Sunshine", year: "2007")],
                                     11: [w(3, "Interstellar", year: "2014")]]
    let finished = [FinishedRef(name: "Peaky Blinders", type: .series, year: "2013", tmdbId: 60),
                    FinishedRef(name: "Oppenheimer", type: .movie, year: "2023", tmdbId: nil),
                    FinishedRef(name: "Sunshine", type: .movie, year: "2007", tmdbId: nil),
                    FinishedRef(name: "Interstellar", type: .movie, year: nil, tmdbId: nil)]
    let lines = Connections.fromHistory(people: [murphy, caine], works: hist, finished: finished, excludeKey: "movie:999")
    check(lines == ["Cillian Murphy was also in Peaky Blinders and Oppenheimer, which you finished"], "history lines \(lines)")
    check(Connections.fromHistory(people: [murphy], works: hist, finished: [finished[0]], excludeKey: "series:60").isEmpty, "this title isn't history")
    check(!Connections.matches(w(61, "Oppenheimer", year: "2023"), FinishedRef(name: "Oppenheimer", type: .movie, year: "2023", tmdbId: 5)), "a known TMDB id must match")
    check(Connections.matches(w(61, "Amélie", year: "2001"), FinishedRef(name: "amelie", type: .movie, year: "2001-04-25", tmdbId: nil)), "name match ignores case and accents")
    let fivePeople = (0..<7).map { p(200 + $0, "P\($0)") }
    let fiveWorks = Dictionary(uniqueKeysWithValues: fivePeople.map { ($0.id, [w(60, "Peaky Blinders", type: .series)]) })
    check(Connections.fromHistory(people: fivePeople, works: fiveWorks, finished: [finished[0]], excludeKey: "").count == 5, "at most 5 lines")

    // ---------- Connections: how are these two connected ----------
    let a = [p(1, "Michael Caine", "Alfred"), p(2, "Christian Bale", "Bruce"), p(3, "Christopher Nolan", "Director"), p(3, "Christopher Nolan", "Screenplay")]
    let b = [p(1, "Michael Caine", "Miles"), p(9, "Leo", "Cobb"), p(3, "Christopher Nolan", "Director")]
    let sh = Connections.shared(a: a, b: b)
    check(sh.map(\.person.id) == [1, 3], "shared people in A's order")
    check(sh.last?.roleA == "Director · Screenplay" && sh.last?.roleB == "Director", "roles in each")
    check(Connections.sharedLine(sh[0]) == "Michael Caine was in both", "direct line")
    check(Connections.sharedRoles(sh[0], aName: "Batman Begins", bName: "Inception") == "Alfred in Batman Begins · Miles in Inception", "roles line")
    check(Connections.shared(a: [p(-1, "X")], b: [p(-1, "X")]).isEmpty, "catalog-only people never match")
    let tomH = p(40, "Tom Hardy"), charlize = p(41, "Charlize Theron")
    let stepWorks: [Int: [PersonWork]] = [40: [w(500, "Inception"), w(700, "The Italian Job", pop: 20), w(800, "Locke", pop: 5)],
                                          41: [w(600, "Mad Max: Fury Road"), w(700, "The Italian Job", pop: 20), w(500, "Inception")]]
    let links = Connections.oneStep(aPeople: [tomH], bPeople: [charlize], works: stepWorks, excludeKeys: ["movie:500", "movie:600"])
    check(links.count == 1 && links.first?.via.tmdbId == 700, "one-step via a third title \(links.map(\.via.tmdbId))")
    check(links.first.map { Connections.linkLine($0, aName: "Inception", bName: "Mad Max: Fury Road") } ==
          "Tom Hardy (Inception) and Charlize Theron (Mad Max: Fury Road) were both in The Italian Job", "link line")
    check(Connections.oneStep(aPeople: [tomH], bPeople: [tomH], works: stepWorks, excludeKeys: []).isEmpty, "never the same person")
    check(Connections.oneStep(aPeople: [tomH], bPeople: [p(42, "Nobody")], works: stepWorks, excludeKeys: []).isEmpty, "nothing without data")
    check(Connections.noLink == "No direct link found between these two.", "no link wording")

    // ---------- Connections: person cache ----------
    let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("dipash-batche-\(UUID().uuidString)", isDirectory: true)
    let store = PersonWorksStore(dir: tmp)
    check(store.cached(5) == nil, "empty cache")
    store.store(5, [w(1, "X")], now: Date())
    check(PersonWorksStore(dir: tmp).cached(5)?.first?.name == "X", "kept on disk")
    store.store(6, [w(2, "Y")], now: Date(timeIntervalSinceNow: -15 * 86_400))
    check(PersonWorksStore(dir: tmp).cached(6) == nil, "old answers expire")
    check(store.cachedMap([p(5, "a"), p(7, "b")]).keys.sorted() == [5], "cached map without network")

    // ---------- Déjà vu ----------
    func k(_ id: Int, _ n: String) -> TmdbKeyword { TmdbKeyword(id: id, name: n) }
    let movieKw = json(#"{"id":1,"keywords":[{"id":1,"name":"time travel"},{"id":2,"name":"black hole"},{"id":1,"name":"time travel"}]}"#)
    check(DejaVu.parseKeywords(movieKw) == [k(1, "time travel"), k(2, "black hole")], "movie keywords")
    check(DejaVu.parseKeywords(json(#"{"id":1,"results":[{"id":9,"name":"heist"}]}"#)) == [k(9, "heist")], "series keywords")
    check(DejaVu.parseKeywords(json(#"{"id":1,"keywords":{"results":[{"id":9,"name":"heist"}]}}"#)) == [k(9, "heist")], "appended series keywords")
    check(DejaVu.parseKeywords(json(#"{"id":1,"keywords":{"keywords":[{"id":3,"name":"dream"}]}}"#)) == [k(3, "dream")], "appended movie keywords")
    check(DejaVu.isGeneric(k(0, "Sequel")) && DejaVu.isGeneric(k(0, "duringcreditsstinger")) && !DejaVu.isGeneric(k(0, "heist")), "stop list")
    check(DejaVu.stopList.count == 10, "stop list size")

    let cand = [k(1, "time travel"), k(2, "black hole"), k(3, "space"), k(4, "sequel"), k(5, "dream")]
    let fin = [FinishedKeywords(key: "ttA", name: "Interstellar", keywords: [k(1, "time travel"), k(2, "black hole"), k(3, "space")]),
               FinishedKeywords(key: "ttB", name: "Tenet", keywords: [k(1, "time travel"), k(2, "black hole")]),
               FinishedKeywords(key: "ttC", name: "Gravity", keywords: [k(3, "space"), k(4, "sequel")]),
               FinishedKeywords(key: "ttD", name: "Primer", keywords: [k(1, "time travel"), k(3, "space")])]
    // Rarity: black hole 2, space 3, time travel 3. Rarest pair one title has both of: black hole + time travel (A, B).
    let r = DejaVu.reason(candidateKey: "ttX", keywords: cand, finished: fin)
    check(r == "Shares black hole and time travel with Interstellar and Tenet, which you finished", "reason \(r ?? "nil")")
    check(DejaVu.reason(candidateKey: "ttX", keywords: cand, finished: [fin[2]]) == nil, "generic keywords don't count")
    check(DejaVu.reason(candidateKey: "ttX", keywords: [k(1, "time travel")], finished: fin) == nil, "one keyword is not enough")
    check(DejaVu.reason(candidateKey: "ttA", keywords: cand, finished: [fin[0]]) == nil, "never itself")
    check(DejaVu.reason(candidateKey: "ttX", keywords: cand, finished: []) == nil, "nothing finished")
    let one = DejaVu.reason(candidateKey: "ttX", keywords: [k(5, "dream"), k(6, "heist")], finished: [FinishedKeywords(key: "ttI", name: "Inception", keywords: [k(6, "heist"), k(5, "dream")])])
    check(one == "Shares dream and heist with Inception, which you finished", "one title \(one ?? "nil")")
    // Spread overlap (no title has two): nothing.
    check(DejaVu.reason(candidateKey: "ttX", keywords: [k(1, "a"), k(2, "b")], finished: [FinishedKeywords(key: "1", name: "One", keywords: [k(1, "a")]),
                                                                                       FinishedKeywords(key: "2", name: "Two", keywords: [k(2, "b")])]) == nil, "needs two in one title")
    let watched = (0..<30).map { PassportWatched(imdbId: "tt\($0)", type: .movie, name: "T\($0)") }
    check(DejaVu.backfillTargets(finished: watched, have: []).count == 20, "backfill up to 20")
    check(DejaVu.backfillTargets(finished: watched, have: Set((0..<5).map { "tt\($0)" })).first?.imdbId == "tt5", "backfill skips titles with keywords, newest first")
    check(DejaVu.backfillTargets(finished: watched, have: Set((0..<20).map { "tt\($0)" })).isEmpty, "no backfill once 20 have keywords")
    let ks = KeywordStore(file: tmp.appendingPathComponent("keywords.json"))
    ks.put("tt1", .init(type: .movie, tmdbId: 7, keywords: [k(1, "a")]))
    ks.markBackfilled()
    let ks2 = KeywordStore(file: tmp.appendingPathComponent("keywords.json"))
    check(ks2.entry("tt1")?.tmdbId == 7 && ks2.backfilled, "keywords kept forever on disk")
    check(ks2.finishedKeywords([PassportWatched(imdbId: "tt1", type: .movie, name: "One"), PassportWatched(imdbId: "tt2", type: .movie, name: "Two")]).map(\.name) == ["One"], "finished with keywords")

    // ---------- Film Archaeologist ----------
    check(WikidataQuery.factsQuery(imdb: "tt0816692")?.contains("wdt:P345 \"tt0816692\"") == true, "query by IMDb id")
    check(WikidataQuery.factsQuery(imdb: "tt12\" } DROP") == nil && WikidataQuery.factsQuery(imdb: "nm0634240") == nil && WikidataQuery.factsQuery(imdb: "tt") == nil, "only tt and digits")
    let fq = WikidataQuery.factsQuery(imdb: "tt1160419") ?? ""
    check(["P144", "P941", "P915", "P840", "P921", "P364", "P50", "schema:about", "https://en.wikipedia.org/", "wikibase:label", "\"en,"].allSatisfy { fq.contains($0) }, "query asks for every property")
    let u = WikidataQuery.url(fq)
    check(u?.absoluteString.hasPrefix("https://query.wikidata.org/sparql?query=") == true && u?.absoluteString.hasSuffix("&format=json") == true, "GET address")
    let enc = u.map { String($0.absoluteString.dropFirst("https://query.wikidata.org/sparql?query=".count).dropLast("&format=json".count)) } ?? ""
    check(enc.removingPercentEncoding == fq && !enc.contains("&") && !enc.contains("+") && !enc.contains(" ") && !enc.contains("#"), "query escaped and round-trips")
    check(WikidataQuery.userAgent(version: "0.9.0") == "Dipash/0.9.0 (movie app)", "user agent")
    check(WikidataQuery.headers(version: "0.9.0")["Accept"] == "application/sparql-results+json", "accept header")

    let sparql = json("""
    {"head":{"vars":["prop","val","valLabel","authorLabel","article"]},"results":{"bindings":[
      {"prop":{"type":"literal","value":"P144"},"val":{"type":"uri","value":"http://www.wikidata.org/entity/Q190192"},"valLabel":{"xml:lang":"en","type":"literal","value":"Dune"},"authorLabel":{"xml:lang":"en","type":"literal","value":"Frank Herbert"}},
      {"prop":{"type":"literal","value":"P915"},"val":{"type":"uri","value":"http://www.wikidata.org/entity/Q1"},"valLabel":{"type":"literal","value":"Wadi Rum"}},
      {"prop":{"type":"literal","value":"P915"},"val":{"type":"uri","value":"http://www.wikidata.org/entity/Q2"},"valLabel":{"type":"literal","value":"Budapest"}},
      {"prop":{"type":"literal","value":"P915"},"val":{"type":"uri","value":"http://www.wikidata.org/entity/Q1"},"valLabel":{"type":"literal","value":"Wadi Rum"}},
      {"prop":{"type":"literal","value":"P915"},"val":{"type":"uri","value":"http://www.wikidata.org/entity/Q3"},"valLabel":{"type":"literal","value":"Abu Dhabi"}},
      {"prop":{"type":"literal","value":"P915"},"val":{"type":"uri","value":"http://www.wikidata.org/entity/Q4"},"valLabel":{"type":"literal","value":"Jordan"}},
      {"prop":{"type":"literal","value":"P915"},"val":{"type":"uri","value":"http://www.wikidata.org/entity/Q5"},"valLabel":{"type":"literal","value":"Norway"}},
      {"prop":{"type":"literal","value":"P915"},"val":{"type":"uri","value":"http://www.wikidata.org/entity/Q6"},"valLabel":{"type":"literal","value":"Origo"}},
      {"prop":{"type":"literal","value":"P840"},"val":{"type":"uri","value":"http://www.wikidata.org/entity/Q7"},"valLabel":{"type":"literal","value":"Q7"}},
      {"prop":{"type":"literal","value":"P364"},"val":{"type":"uri","value":"http://www.wikidata.org/entity/Q1860"},"valLabel":{"type":"literal","value":"English"}},
      {"prop":{"type":"literal","value":"P999"},"val":{"type":"uri","value":"http://www.wikidata.org/entity/Q8"},"valLabel":{"type":"literal","value":"Unknown property"}},
      {"prop":{"type":"literal","value":"wiki"},"article":{"type":"uri","value":"https://en.wikipedia.org/wiki/Dune_(2021_film)"}}
    ]}}
    """)
    let facts = WikidataQuery.parseFacts(sparql)
    check(facts.lines.map(\.label) == ["Based on", "Filmed in", "Original language"], "only lines with data, in order \(facts.lines.map(\.label))")
    check(facts.lines.first?.text == "Based on: Dune by Frank Herbert", "based on with author \(facts.lines.first?.text ?? "")")
    check(facts.lines.dropFirst().first?.text == "Filmed in: Wadi Rum, Budapest, Abu Dhabi, Jordan, Norway", "filmed in deduped, up to 5")
    check(facts.wikipedia == "https://en.wikipedia.org/wiki/Dune_(2021_film)", "Wikipedia article")
    check(!facts.isEmpty, "has facts")
    let empty = WikidataQuery.parseFacts(json(#"{"head":{"vars":[]},"results":{"bindings":[]}}"#))
    check(empty.isEmpty && empty.lines.isEmpty, "nothing recorded")
    check(WikidataQuery.parseFacts(json(#"{"results":{"bindings":[{"prop":{"type":"literal","value":"wiki"},"article":{"type":"uri","value":"https://de.wikipedia.org/wiki/X"}}]}}"#)).wikipedia == nil, "English Wikipedia only")
    check(WikidataQuery.nothing == "Nothing recorded for this title yet.", "nothing wording")
    let fc = TimedFile<FilmFacts>(file: tmp.appendingPathComponent("facts.json"))
    fc.set([WikidataQuery.factsKey("tt1"): facts], now: Date(timeIntervalSinceNow: -6 * 86_400))
    check(TimedFile<FilmFacts>(file: tmp.appendingPathComponent("facts.json")).get("imdb:tt1", maxAge: WikidataQuery.factsMaxAge)?.value == facts, "facts cached for 7 days")
    fc.set([WikidataQuery.factsKey("tt2"): facts], now: Date(timeIntervalSinceNow: -8 * 86_400))
    check(fc.get("imdb:tt2", maxAge: WikidataQuery.factsMaxAge) == nil, "facts expire after 7 days")

    // ---------- Wikidata photos ----------
    let pq = WikidataQuery.photoQuery(ids: [123, 456, 123, -4, 0]) ?? ""
    check(pq.contains("VALUES ?tmdb { \"123\" \"456\" }") && pq.contains("wdt:P4985 ?tmdb") && pq.contains("wdt:P18 ?img"), "photo query \(pq)")
    check(WikidataQuery.photoQuery(ids: []) == nil && WikidataQuery.photoQuery(ids: [-1]) == nil, "no ids, no query")
    check((WikidataQuery.photoQuery(ids: Array(1...50)) ?? "").components(separatedBy: "\"").count == 61, "at most 30 ids")
    let photos = WikidataQuery.parsePhotos(json("""
    {"head":{"vars":["tmdb","img"]},"results":{"bindings":[
      {"tmdb":{"type":"literal","value":"525"},"img":{"type":"uri","value":"http://commons.wikimedia.org/wiki/Special:FilePath/Christopher%20Nolan%20Cannes%202018.jpg"}},
      {"tmdb":{"type":"literal","value":"525"},"img":{"type":"uri","value":"http://commons.wikimedia.org/wiki/Special:FilePath/Other.jpg"}},
      {"tmdb":{"type":"literal","value":"77"},"img":{"type":"uri","value":"http://commons.wikimedia.org/wiki/Special:FilePath/Caf%C3%A9%20%26%20Co%3F.png"}},
      {"tmdb":{"type":"literal","value":"x"},"img":{"type":"uri","value":"http://commons.wikimedia.org/wiki/Special:FilePath/X.jpg"}}
    ]}}
    """))
    check(photos[525] == "https://commons.wikimedia.org/wiki/Special:FilePath/Christopher%20Nolan%20Cannes%202018.jpg?width=300", "first photo per person \(photos[525] ?? "")")
    check(photos[77] == "https://commons.wikimedia.org/wiki/Special:FilePath/Caf%C3%A9%20%26%20Co%3F.png?width=300", "file name re-encoded \(photos[77] ?? "")")
    check(photos.count == 2, "bad ids dropped")
    check(WikidataQuery.photoKey(5) == "tmdb-person:5" && WikidataQuery.factsKey("tt1") == "imdb:tt1", "cache keys")
    let now = Date()
    let cache: [String: TimedValue<String>] = ["tmdb-person:1": TimedValue(at: now, value: "x"), "tmdb-person:2": TimedValue(at: now, value: nil),
                                               "tmdb-person:3": TimedValue(at: now.addingTimeInterval(-31 * 86_400), value: nil)]
    check(WikidataQuery.photoIdsToAsk([1, 2, 3, 4, 4, -5], cache: cache, now: now) == [3, 4], "cached photos and \"none\" aren't asked again for 30 days")
    check(WikidataQuery.photoIdsToAsk(Array(100...200), cache: [:], now: now).count == 30, "at most 30 per request")
    let withWiki = PeopleOrder.sorted([Person(id: 1, name: "A", role: nil, photo: nil), Person(id: 2, name: "B", role: nil, photo: photos[525])],
                                      crew: false, role: { $0.role }, hasPhoto: { $0.photo != nil })
    check(withWiki.first?.id == 2, "Wikidata photos sort with has-photo")
    check(HTTP.isWikimedia(URL(string: "https://query.wikidata.org/sparql")!) && HTTP.isWikimedia(URL(string: "https://commons.wikimedia.org/wiki/x")!)
          && !HTTP.isWikimedia(URL(string: "https://api.themoviedb.org/3")!) && !HTTP.isWikimedia(URL(string: "https://notwikidata.org/")!), "Wikimedia hosts get the descriptive agent")
    check(HTTP.wikimediaUserAgent.hasPrefix("Dipash/") && HTTP.wikimediaUserAgent.hasSuffix(" (movie app)"), "agent form")
    try? FileManager.default.removeItem(at: tmp)
}
