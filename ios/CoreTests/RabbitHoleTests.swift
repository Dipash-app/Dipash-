import Foundation

/// Cinema Journal phase 2: the Rabbit Hole's doors, the Wikidata films-about query and the lookup without a TMDB key
/// (Android JournalPhaseTwoDataTest). Sample data is made up.
func runRabbitHoleTests() async {
    func film(_ i: Int) -> Title { Title(id: "tt000000\(i)", type: .movie, name: "Film \(i)", poster: "p\(i)", background: "b\(i)", year: "20\(10 + i)") }
    let S = FrameSample.self
    guard let facts = FrameParsing.parseFacts(S.sparql) else { check(false, "rabbit: sample facts parse"); return }
    let a = FrameParsing.article(facts, extract: S.extract)

    // ---------- a film's doors ----------
    let crew = [Person(id: 9, name: "Mara Quinn", role: "Director", photo: "f"), Person(id: 77, name: "Jon Vale", role: "Original Music Composer", photo: nil),
                Person(id: 78, name: "Lena Ito", role: "Director of Photography", photo: nil), Person(id: 80, name: "Sam Key", role: "Producer", photo: nil)]
    let col = TitleCollection(id: 3, name: "The Island Trilogy", parts: [film(1), film(2)])
    let doors = RabbitDoors.fromFilm("The Quiet Year", crew: crew, collection: col, frame: a,
                                     keywords: [TmdbKeyword(id: 1, name: "lighthouse"), TmdbKeyword(id: 2, name: "duringcreditsstinger"), TmdbKeyword(id: 3, name: "grief")])
    let want = [
        "Mara Quinn directed The Quiet Year", "Jon Vale scored The Quiet Year", "Lena Ito shot The Quiet Year",
        "Ruth Moss wrote Letters from the Light, which The Quiet Year is based on",
        "The Quiet Year is about lighthouse keeper", "The Quiet Year is set in Orkney",
        "The Quiet Year is part of The Island Trilogy",
        "The Quiet Year is tagged “lighthouse” on TMDB", "The Quiet Year is tagged “grief” on TMDB",
    ]
    check(doors.map(\.why) == want, "rabbit: film doors \(doors.map(\.why))")
    let setting = doors.compactMap { d -> FrameTopic? in if case .topic(let t) = d.node, t.setting { return t }; return nil }.first
    check(setting?.qid == "Q14", "rabbit: setting door keeps its Wikidata id")
    if case .person(let id, _, _, let job) = doors[3].node { check(id == 4242 && job == "Novel", "rabbit: author door by TMDB id") } else { check(false, "rabbit: author door is a person") }
    // Joined jobs ("Director · Screenplay") still make a door, once per person.
    let joined = RabbitDoors.fromFilm("X", crew: [Person(id: 1, name: "A", role: "Director · Screenplay", photo: nil), Person(id: 1, name: "A", role: "Screenplay", photo: nil)],
                                      collection: TitleCollection(id: 5, name: "Solo", parts: [film(1)]), frame: nil, keywords: [])
    check(joined.map(\.why) == ["A directed X"], "rabbit: one door per person, a one-part collection left out \(joined.map(\.why))")
    check(RabbitDoors.fromFilm("X", crew: [], collection: nil, frame: nil, keywords: []).isEmpty, "rabbit: nothing recorded, no doors")

    // ---------- a person's doors ----------
    let works = [
        PersonWork(type: .movie, tmdbId: 1, name: "Glass City", poster: nil, year: "2009", popularity: 30, votes: 900, role: "Director"),
        PersonWork(type: .series, tmdbId: 2, name: "Harbour", poster: nil, year: "2012", popularity: 50, votes: 400, role: "Director"),
        PersonWork(type: .movie, tmdbId: 3, name: "Cameo", poster: nil, year: "2015", popularity: 10, votes: 300, role: "Herself at the bar"),
        PersonWork(type: .movie, tmdbId: 4, name: "Unseen", poster: nil, year: "2016", popularity: 99, votes: 3, role: "Director"),
        PersonWork(type: .movie, tmdbId: 501, name: "The Quiet Year", poster: nil, year: "2021", popularity: 40, votes: 2400, role: "Director"),
    ]
    let pd = RabbitDoors.fromPerson(name: "Mara Quinn", works: works, visited: ["film:tmdb501"])
    check(pd.map(\.node.label) == ["Glass City", "Cameo", "Harbour"], "rabbit: person doors \(pd.map(\.node.label))")
    check(pd.map(\.why) == ["Also directed by Mara Quinn", "Mara Quinn plays Herself at the bar", "Also directed by Mara Quinn"], "rabbit: person whys \(pd.map(\.why))")
    check(RabbitDoors.personWhy("Jon Vale", "Original Music Composer · Music") == "Also scored by Jon Vale", "rabbit: first of joined roles")
    check(RabbitDoors.personWhy("Sam Key", "Producer") == "Sam Key was its producer", "rabbit: producer")
    check(RabbitDoors.personWhy("Sam Key", nil) == "Also with Sam Key", "rabbit: no role")

    // ---------- a subject's or setting's films (Wikidata) ----------
    check(WikidataAbout.filmsAboutQuery(qid: "Q1 } DROP", setting: false) == nil, "rabbit: bad Wikidata id refused")
    check(WikidataAbout.filmsAboutQuery(qid: "Q14", setting: true)?.contains("wdt:P840 wd:Q14") == true, "rabbit: setting query")
    check(WikidataAbout.filmsAboutQuery(qid: "Q13", setting: false)?.contains("wdt:P921 wd:Q13") == true, "rabbit: subject query")
    let body = """
    {"results":{"bindings":[
        {"film":{"value":"x"},"filmLabel":{"value":"Island Song"},"imdb":{"value":"tt0123456"},"date":{"value":"1998-04-01T00:00:00Z"}},
        {"film":{"value":"y"},"filmLabel":{"value":"Q99"},"imdb":{"value":"tt0999999"}},
        {"film":{"value":"z"},"filmLabel":{"value":"Older"},"imdb":{"value":"tt0011111"},"date":{"value":"1950-01-01T00:00:00Z"}},
        {"film":{"value":"w"},"filmLabel":{"value":"Bad id"},"imdb":{"value":"nm123"}}
    ]}}
    """
    guard let films = WikidataAbout.parseFilmsAbout(body) else { check(false, "rabbit: films parse"); return }
    check(films.map(\.name) == ["Older", "Island Song"], "rabbit: films oldest first, unlabelled left out \(films.map(\.name))")
    check(films.count == 2 && films[1].year == "1998" && films[1].id == "tt0123456", "rabbit: film year and IMDb id")
    check(WikidataAbout.parseFilmsAbout("not json") == nil, "rabbit: junk isn't an answer")
    let orkney = FrameTopic(label: "Orkney", qid: "Q14", setting: true)
    let td = RabbitDoors.fromTopic(orkney, films: films, visited: [])
    check(td.first?.why == "Also set in Orkney", "rabbit: setting why")
    check(RabbitDoors.fromTopic(FrameTopic(label: "grief", qid: "Q5", setting: false), films: films, visited: ["film:tt0011111"]).map(\.why) == ["Also about grief"], "rabbit: subject why, visited left out")

    // ---------- collections, keywords, keys, lines ----------
    let cd = RabbitDoors.fromCollection(col, visited: [RabbitNode.film(film(1)).key])
    check(cd.map(\.why) == ["Part 2 of The Island Trilogy"], "rabbit: collection parts \(cd.map(\.why))")
    check(RabbitDoors.fromTag(TmdbKeyword(id: 1, name: "lighthouse"), films: [film(3)], visited: []).first?.why == "Also tagged “lighthouse” on TMDB", "rabbit: keyword why")
    check(RabbitNode.film(Title(id: "tmdb:movie:501", type: .movie, name: "Q")).key == "film:tmdb501", "rabbit: TMDB film key")
    check(RabbitNode.topic(orkney).key == "topic:Q14:true", "rabbit: topic key")
    check(RabbitDoors.line(.person(id: 1, name: "A", photo: nil, job: "Director of Photography")) == "Cinematographer", "rabbit: person line")
    check(RabbitDoors.line(.film(film(1))) == "2011 · Film", "rabbit: film line")

    // ---------- TMDB film answer ----------
    let root: JSONObject = [
        "credits": ["crew": [
            ["id": 9, "name": "Mara Quinn", "job": "Director", "profile_path": "/m.jpg"], ["id": 9, "name": "Mara Quinn", "job": "Director"],
            ["id": 80, "name": "Sam Key", "job": "Producer"], ["id": 77, "name": "Jon Vale", "job": "Music"],
        ]],
        "keywords": ["keywords": [["id": 1, "name": "lighthouse"]]],
        "belongs_to_collection": ["id": 3, "name": "The Island Trilogy"],
        "external_ids": ["imdb_id": "tt0000501"],
    ]
    let rf = Tmdb.parseRabbitFilm(root)
    check(rf.crew.map(\.id) == [9, 77] && rf.crew.first?.photo?.hasSuffix("/w185/m.jpg") == true, "rabbit: door crew from TMDB \(rf.crew.map(\.id))")
    check(rf.keywords.map(\.name) == ["lighthouse"] && rf.collectionId == 3 && rf.imdb == "tt0000501", "rabbit: keywords, collection, IMDb id")

    // ---------- the lookup without a TMDB key ----------
    var asked: [String] = []
    let lookup = RabbitLookup(tmdb: nil, works: nil, frame: { id in asked.append(id); return a }, filmsAbout: { _ in films })
    check(!lookup.hasTmdb, "rabbit: no key")
    let start = Title(id: "tt0000501", type: .movie, name: "The Quiet Year")
    let fd = (try? await lookup.doors(of: .film(start), visited: [RabbitNode.film(start).key])) ?? []
    check(fd.map(\.why) == ["Ruth Moss wrote Letters from the Light, which The Quiet Year is based on", "The Quiet Year is about lighthouse keeper", "The Quiet Year is set in Orkney"],
          "rabbit: without TMDB only Wikidata's doors \(fd.map(\.why))")
    check(asked == ["tt0000501"], "rabbit: Beyond the Frame asked by IMDb id only")
    let personDoors = (try? await lookup.doors(of: .person(id: 4242, name: "Ruth Moss", photo: nil, job: "Novel"), visited: [])) ?? [RabbitDoor(node: .tag(TmdbKeyword(id: 0, name: "x")), why: "x")]
    check(personDoors.isEmpty, "rabbit: without TMDB a person leads nowhere")
    let topicDoors = (try? await lookup.doors(of: .topic(orkney), visited: [])) ?? []
    check(topicDoors.count == 2, "rabbit: without TMDB a setting still leads on")
    let tvAsked = asked.count
    _ = try? await lookup.doors(of: .film(Title(id: "tt0000777", type: .series, name: "Show")), visited: [])
    check(asked.count == tvAsked, "rabbit: series don't ask Beyond the Frame")
}
