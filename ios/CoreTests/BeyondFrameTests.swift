import Foundation

/// Beyond the Frame and Journal phase 1, mirroring Android's BeyondTheFrameParsingTest and JournalPhaseOneDataTest.
/// The sample text is made up for tests.
enum FrameSample {
    static let long = "The director spent four winters on the island before writing a page, living with the keepers' families. " +
        "She cast local fishermen in most speaking parts, and only two of the actors had worked in film before. " +
        "Shooting stopped twice when storms cut the island off, and the crew lived in the lighthouse for eleven days. "
    static let dev = "The director spent four winters on the island before writing a page, living with the keepers' families. " +
        "The first draft followed the brother; it became the daughter's story after the director found a box of real letters in a cottage she rented. " +
        "Financing took six years, and the film was made for less than its lead actor had earned on her previous picture."
    static let cast = "Ava Stone was cast after sending a recording of herself reading one of the letters aloud on a beach at night. " +
        "Most of the islanders in the film play versions of themselves, and only two of the speaking parts went to trained actors. " +
        "The harbourmaster is played by the man who held the job for thirty years."
    static let music = "The score was written by Jon Vale, who recorded much of it inside the lighthouse, using the tower's echo instead of studio reverb. " +
        "Foghorns, rigging and the keeper's radio were sampled and tuned into the strings. " +
        "Cinematographer Lena Ito shot on 16 mm film to keep the grain of the winter light."
    static let themes = "Several critics read the letters as a portrait of grief that is never spoken aloud, and the lighthouse as the father himself. " +
        "Others argued that the film is really about the island, a place that keeps its own calendar and asks something of everyone who stays. " +
        "The director has declined to say which reading she intended."
    static let box = "Released in a handful of cinemas, the film stayed in the British top ten for nine weeks on word of mouth. " +
        "It earned more than five times its budget worldwide, and its success led the regional film fund to double its support for first features."
    static let extract = """
    The Quiet Year is a 2021 drama film.

    == Plot ==
    \(long)

    == Cast ==
    Ava Stone as Mara

    == Production ==
    === Development ===
    \(dev)
    === Casting ===
    \(cast)
    === Filming ===
    \(long)
    == Music ==
    \(music)
    == Themes ==
    \(themes)
    == Release ==
    === Box office ===
    \(box)
    == Reception ==
    Critics praised the film. One reviewer called it “a film that listens to the sea as closely as to its people” and named it the year's best debut. \(long)
    == References ==
    \(long)
    """

    static let sparql = """
    {"results":{"bindings":[
    {"kind":{"value":"article"},"val":{"value":"https://en.wikipedia.org/wiki/The_Quiet_Year_(film)"}},
    {"kind":{"value":"location"},"val":{"value":"http://www.wikidata.org/entity/Q1"},"valLabel":{"value":"Orkney"},"coord":{"value":"Point(-3.0 59.0)"},"iso":{"value":"GB"},"img":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/Orkney%20cliffs.jpg"},"wiki":{"value":"https://en.wikipedia.org/wiki/Orkney"}},
    {"kind":{"value":"location"},"val":{"value":"http://www.wikidata.org/entity/Q2"},"valLabel":{"value":"Q2"}},
    {"kind":{"value":"award"},"val":{"value":"http://www.wikidata.org/entity/Q3"},"valLabel":{"value":"BAFTA Award for Outstanding Debut"},"date":{"value":"2022-03-13T00:00:00Z"},"cerLabel":{"value":"75th British Academy Film Awards"},"cwiki":{"value":"https://en.wikipedia.org/wiki/75th_British_Academy_Film_Awards"}},
    {"kind":{"value":"award"},"val":{"value":"http://www.wikidata.org/entity/Q9"},"valLabel":{"value":"Sutherland Trophy"},"date":{"value":"2021-10-01T00:00:00Z"}},
    {"kind":{"value":"basedOn"},"val":{"value":"http://www.wikidata.org/entity/Q7"},"valLabel":{"value":"Letters from the Light"},"olid":{"value":"OL123W"},"date":{"value":"1998-01-01T00:00:00Z"},"author":{"value":"http://www.wikidata.org/entity/Q8"},"authorLabel":{"value":"Ruth Moss"},"authorTmdb":{"value":"4242"},"authorImg":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/Ruth%20Moss.jpg"}},
    {"kind":{"value":"soundtrack"},"val":{"value":"http://www.wikidata.org/entity/Q10"},"valLabel":{"value":"The Quiet Year (Original Score)"},"mbid":{"value":"0f1e2d3c-4b5a-6978-8a9b-0c1d2e3f4a5b"},"date":{"value":"2021-09-24T00:00:00Z"}},
    {"kind":{"value":"nominated"},"val":{"value":"http://www.wikidata.org/entity/Q4"},"valLabel":{"value":"x"}},
    {"kind":{"value":"nominated"},"val":{"value":"http://www.wikidata.org/entity/Q5"},"valLabel":{"value":"y"}},
    {"kind":{"value":"budget"},"val":{"value":"4500000"},"cur":{"value":"GBP"}},
    {"kind":{"value":"boxOffice"},"val":{"value":"1200000"},"cur":{"value":"USD"}},
    {"kind":{"value":"boxOffice"},"val":{"value":"23400000"},"cur":{"value":"USD"}},
    {"kind":{"value":"composer"},"val":{"value":"http://www.wikidata.org/entity/Q6"},"valLabel":{"value":"Jon Vale"},"tmdb":{"value":"77"},"img":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/Jon%20Vale.jpg"}},
    {"kind":{"value":"followedBy"},"val":{"value":"http://www.wikidata.org/entity/Q11"},"valLabel":{"value":"The Long Shore"},"date":{"value":"2024-05-17T00:00:00Z"},"tmdb":{"value":"502"},"wiki":{"value":"https://en.wikipedia.org/wiki/The_Long_Shore"}},
    {"kind":{"value":"followedBy"},"val":{"value":"http://www.wikidata.org/entity/Q11"},"valLabel":{"value":"The Long Shore"},"date":{"value":"2024-06-01T00:00:00Z"}},
    {"kind":{"value":"follows"},"val":{"value":"http://www.wikidata.org/entity/Q12"},"valLabel":{"value":"Q12"}},
    {"kind":{"value":"subject"},"val":{"value":"http://www.wikidata.org/entity/Q13"},"valLabel":{"value":"lighthouse keeper"}},
    {"kind":{"value":"setIn"},"val":{"value":"http://www.wikidata.org/entity/Q14"},"valLabel":{"value":"Orkney"}},
    {"kind":{"value":"release"},"date":{"value":"2021-10-22T00:00:00Z"},"cerLabel":{"value":"United Kingdom"}},
    {"kind":{"value":"release"},"date":{"value":"2021-09-03T00:00:00Z"},"cerLabel":{"value":"Venice"}},
    {"kind":{"value":"filmStart"},"date":{"value":"2020-01-14T00:00:00Z"}},
    {"kind":{"value":"filmStart"},"date":{"value":"2020-02-01T00:00:00Z"}},
    {"kind":{"value":"filmEnd"},"date":{"value":"2020-03-20T00:00:00Z"}}
    ]}}
    """

    static let mb = """
    {"releases":[
      {"id":"r1","relations":[{"type":"discogs","url":{"resource":"https://www.discogs.com/release/1"}}]},
      {"id":"r2","relations":[
        {"type":"free streaming","url":{"resource":"https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy"}},
        {"type":"streaming","url":{"resource":"https://itunes.apple.com/gb/album/the-quiet-year-original-score/1440000001"}}
      ]}
    ]}
    """
    static let itunes = """
    {"resultCount":3,"results":[
      {"wrapperType":"collection","collectionName":"Quiet Year Blues","collectionViewUrl":"https://music.apple.com/us/album/quiet-year-blues/1?uo=4","releaseDate":"2021-01-01T08:00:00Z"},
      {"wrapperType":"collection","collectionName":"The Quiet Year (Original Motion Picture Soundtrack)","collectionViewUrl":"https://music.apple.com/us/album/the-quiet-year/2?uo=4","releaseDate":"2021-09-24T07:00:00Z"},
      {"wrapperType":"collection","collectionName":"The Quiet Year","collectionViewUrl":"https://music.apple.com/us/album/the-quiet-year/3?uo=4","releaseDate":"2015-01-01T08:00:00Z"}
    ]}
    """

    static func json(_ s: String) -> JSONObject { (try? JSONSerialization.jsonObject(with: Data(s.utf8))) as? JSONObject ?? [:] }
}

func runBeyondFrameTests() async {
    let S = FrameSample.self
    let secs = FrameParsing.sections(S.extract)

    // ---------- sections → stories ----------
    let stories = FrameParsing.stories(secs)
    check(stories.map(\.category) == [.behindTheScenes, .people, .soundAndVision, .lookAgain, .legacy], "frame: story categories \(stories.map(\.category))")
    check(stories.first { $0.category == .people }?.heading == "Casting", "frame: casting heading")
    check(!stories.contains { ["Plot", "References", "Cast"].contains($0.heading) }, "frame: plot, cast, references stay out")

    check(FrameParsing.categoryOf("Production", "Filming locations") == .worldOfTheFilm, "frame: filming locations → world")
    check(FrameParsing.categoryOf("Production", "Visual effects") == .soundAndVision, "frame: VFX → sound & vision")
    check(FrameParsing.categoryOf("Historical accuracy", nil) == .factOrFiction, "frame: accuracy → fact or fiction")
    check(FrameParsing.categoryOf("Release", "Box office") == .legacy, "frame: box office → legacy")
    check(FrameParsing.categoryOf("Plot", nil) == nil && FrameParsing.categoryOf("Release", nil) == nil, "frame: plot and release alone left out")

    let trimmed = FrameParsing.trimToSentences(S.long + S.long + S.long, max: 300)
    check(trimmed.hasSuffix(".") && trimmed.count <= 300, "frame: trimmed at a sentence end (\(trimmed.count))")

    let q = FrameParsing.pullQuote(secs)
    check(q?.text.hasPrefix("One reviewer called it “a film that listens") == true, "frame: pull quote is the real sentence")
    check(q?.heading == "Reception", "frame: pull quote heading")

    // ---------- Wikidata facts ----------
    guard let f = FrameParsing.parseFacts(S.sparql) else { check(false, "frame: facts parse"); return }
    check(f.locations == ["Orkney"], "frame: unlabelled places dropped")
    check(f.nominations == 2, "frame: nominations")
    check(f.budget?.label == "£4.5 million", "frame: budget \(f.budget?.label ?? "-")")
    check(f.boxOffice?.label == "$23.4 million", "frame: box office \(f.boxOffice?.label ?? "-")")
    check(FrameParsing.articleTitle(f.article ?? "") == "The Quiet Year (film)", "frame: article title")
    check(FrameMoney(amount: 1200, currency: "SEK").label == "1,200 SEK", "frame: other currency \(FrameMoney(amount: 1200, currency: "SEK").label)")
    check(FrameMoney(amount: 2.5e9, currency: "INR").label == "₹2.5 billion", "frame: billions")
    check(FrameParsing.parseFacts("not json") == nil, "frame: junk isn't facts")

    check(FrameParsing.factsQuery("tt0816692")?.contains("\"tt0816692\"") == true, "frame: IMDb id in query")
    check(FrameParsing.factsQuery("tt1\" } ?x ?y ?z { \"") == nil, "frame: injection refused")
    check(FrameParsing.factsQuery("tmdb:movie:5") == nil, "frame: non-IMDb refused")

    let cover = "https://covers.openlibrary.org/b/id/9-L.jpg"
    let a = FrameParsing.article(f, extract: S.extract, cover: cover)
    check(a.worthShowing, "frame: enough material")
    if let (back, t) = FrameParsing.decode(FrameParsing.encode(sparql: S.sparql, extract: S.extract, cover: cover, savedAt: 42)) {
        check(back == a && t == 42, "frame: cache round trip")
        check(back.facts.basedOn.first?.cover == cover, "frame: cover cached")
    } else { check(false, "frame: cache decodes") }
    let thin = FrameParsing.article(FrameParsing.parseFacts(#"{"results":{"bindings":[]}}"#)!, extract: "== Production ==\n\(S.long)")
    check(!thin.worthShowing, "frame: thin article has no link")

    let p = f.places[0]
    check(p.lat == 59.0 && p.lon == -3.0, "frame: coordinates")
    check(p.flag == "\u{1F1EC}\u{1F1E7}", "frame: flag")
    check(p.maps == "https://maps.apple.com/?ll=59.0,-3.0&q=Orkney", "frame: maps link \(p.maps ?? "-")")
    check(p.image?.contains("Orkney") == true && p.wiki == "https://en.wikipedia.org/wiki/Orkney", "frame: place photo and article")
    check(p.qid == "Q1", "frame: place id")

    check(f.awards.map(\.name) == ["Sutherland Trophy", "BAFTA Award for Outstanding Debut"], "frame: awards in order")
    check(f.awards[1].year == 2022 && f.awards[1].ceremony == "75th British Academy Film Awards", "frame: award year and ceremony")
    check(f.awards[1].wiki == "https://en.wikipedia.org/wiki/75th_British_Academy_Film_Awards", "frame: ceremony link")

    let w = f.basedOn[0]
    check(w.name == "Letters from the Light" && w.year == 1998, "frame: book")
    check(w.openLibraryUrl == "https://openlibrary.org/works/OL123W", "frame: open library link")
    check(w.authors.first?.tmdbId == 4242, "frame: author TMDB id")
    check(f.soundtrack?.cover == "https://coverartarchive.org/release-group/0f1e2d3c-4b5a-6978-8a9b-0c1d2e3f4a5b/front-250", "frame: album cover")
    check(f.soundtrack?.page == "https://musicbrainz.org/release-group/0f1e2d3c-4b5a-6978-8a9b-0c1d2e3f4a5b", "frame: album page")
    check(f.composers.first?.tmdbId == 77, "frame: composer id")
    check(f.topics == [FrameTopic(label: "lighthouse keeper", qid: "Q13", setting: false), FrameTopic(label: "Orkney", qid: "Q14", setting: true)], "frame: topics")

    check(FrameParsing.openLibraryCover("OL1W", workJson: #"{"title":"x","covers":[8231856,1]}"#) == "https://covers.openlibrary.org/b/id/8231856-L.jpg", "frame: work cover")
    check(FrameParsing.openLibraryCover("OL5M", workJson: nil) == "https://covers.openlibrary.org/b/olid/OL5M-L.jpg", "frame: edition cover")
    check(FrameParsing.openLibraryCover("OL1W", workJson: #"{"covers":[-1]}"#) == nil && FrameParsing.openLibraryCover("OL1W", workJson: nil) == nil, "frame: no cover")

    check(FrameParsing.hook(S.long) == "The director spent four winters on the island before writing a page, living with the keepers' families.", "frame: hook")
    check(FrameParsing.hook("It rained. Then the crew moved the whole set to the harbour wall overnight. More followed.")
          == "It rained. Then the crew moved the whole set to the harbour wall overnight.", "frame: short hook takes two")

    let commons = [p.image].compactMap { $0 } + f.composers.compactMap(\.image) + f.basedOn.flatMap(\.authors).compactMap(\.image)
    check(commons.count == 3 && commons.allSatisfy { FrameParsing.matches($0, #"https://commons\.wikimedia\.org/wiki/Special:FilePath/[^?]+\?width=\d+"#) }, "frame: Commons thumbnails \(commons)")
    check(p.image?.hasSuffix("?width=800") == true, "frame: place photo 800 wide")

    // ---------- TMDB ----------
    let tf = Tmdb.parseFrame(S.json("""
    {"release_date":"2021-09-24","budget":5000000,"revenue":0,"original_language":"gd","belongs_to_collection":{"id":3},
     "production_companies":[{"id":7,"name":"North Light","logo_path":"/n.png"},{"id":8,"name":"Harbour Films","logo_path":null}],
     "images":{"backdrops":[{"file_path":"/t.jpg","iso_639_1":"en","vote_average":9},{"file_path":"/a.jpg","iso_639_1":null,"vote_average":5},{"file_path":"/b.jpg","iso_639_1":null,"vote_average":7}],
       "posters":[{"file_path":"/p.jpg","vote_average":1}]},
     "keywords":{"keywords":[{"id":1,"name":"lighthouse"},{"id":2,"name":"island"}]},
     "videos":{"results":[{"site":"YouTube","type":"Trailer","key":"tr","name":"Trailer"},{"site":"YouTube","type":"Featurette","key":"ft","name":"Making the storm"},{"site":"Vimeo","type":"Featurette","key":"v","name":"x"}]},
     "reviews":{"results":[{"author":"short","content":"Too short."},{"author":"Marion","url":"https://www.themoviedb.org/review/1","content":"A patient, generous film that trusts its audience to sit with silence and weather, and is rewarded for it.","author_details":{"rating":8}}]},
     "credits":{"crew":[{"id":1,"name":"Joe Wright","job":"Director","profile_path":"/j.jpg"},{"id":2,"name":"Dario Marianelli","job":"Music","profile_path":null}]}}
    """))
    check(tf.backdrops.map { String($0.split(separator: "/").last ?? "") } == ["b.jpg", "a.jpg", "t.jpg"], "tmdb frame: textless stills first \(tf.backdrops)")
    check(tf.companies.map(\.name) == ["North Light", "Harbour Films"] && tf.companies[1].logo == nil, "tmdb frame: studios")
    check(tf.budget == 5_000_000 && tf.revenue == nil, "tmdb frame: money")
    check(tf.keywords.map(\.name) == ["lighthouse", "island"], "tmdb frame: keywords")
    check(tf.makingOf.map(\.key) == ["ft"] && tf.makingOf.first?.url == "https://www.youtube.com/watch?v=ft", "tmdb frame: making-of")
    check(tf.reviews.map(\.author) == ["Marion"], "tmdb frame: real reviews only")
    check(tf.year == 2021 && tf.originalLanguage == "gd" && tf.collectionId == 3, "tmdb frame: year, language, collection")
    check(tf.directors.map(\.name) == ["Joe Wright"], "tmdb frame: director")

    // The composer is found whatever TMDB calls the job, and gets a photo.
    let base = FrameComposer.pick(tf, crew: [], wikidata: nil)
    check(base?.name == "Dario Marianelli" && base?.id == 2 && base?.photo == nil, "composer: from the full credits")
    if let b = base {
        let asked = FetchCounter()
        let got = await FrameComposer.photo(b, wikidata: nil) { id in asked.add("\(id)"); return "https://image.tmdb.org/t/p/h632/dm.jpg" }
        check(got == "https://image.tmdb.org/t/p/h632/dm.jpg" && asked.urls == ["2"], "composer: profile asked by id")
        let wd = FramePerson(name: "Dario Marianelli", image: "https://commons.wikimedia.org/wiki/Special:FilePath/DM.jpg?width=400", tmdbId: 2)
        let commonsPhoto = await FrameComposer.photo(b, wikidata: wd) { _ in nil }
        check(commonsPhoto == wd.image, "composer: Commons photo of the same person")
        let only = FrameComposer.pick(nil, crew: [], wikidata: FramePerson(name: wd.name, image: wd.image, tmdbId: nil))
        let asked2 = FetchCounter()
        let onlyPhoto = await FrameComposer.photo(only!, wikidata: wd) { _ in asked2.add("x"); return nil }
        check(onlyPhoto == wd.image && asked2.urls.isEmpty, "composer: no id, no profile request")
    }
    check(FrameComposer.initials("Dario Marianelli") == "DM" && FrameComposer.initials("Vangelis") == "V", "initials")

    // ---------- music links ----------
    let l = FrameParsing.musicBrainzListen(S.mb)
    check(l.spotify == "https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy", "listen: spotify album")
    check(l.apple == "https://music.apple.com/gb/album/the-quiet-year-original-score/1440000001", "listen: apple album")
    check(FrameParsing.musicBrainzListen(#"{"releases":[]}"#) == FrameListen() && FrameParsing.musicBrainzListen("not json") == FrameListen(), "listen: nothing found")
    check(FrameParsing.itunesAlbum(S.itunes, film: "The Quiet Year", album: nil, year: 2021) == "https://music.apple.com/us/album/the-quiet-year/2", "itunes: the film's soundtrack")
    check(FrameParsing.itunesAlbum(S.itunes, film: nil, album: "The Quiet Year", year: nil) == "https://music.apple.com/us/album/the-quiet-year/3", "itunes: exact name wins")
    check(FrameParsing.itunesAlbum(S.itunes, film: "Northern Lights", album: nil, year: nil) == nil, "itunes: no wrong album")
    let exact = FrameParsing.listenLinks(l, query: "The Quiet Year (Original Score)")
    check(exact.map(\.label) == ["Spotify", "YouTube Music", "Apple Music"] && exact.first?.uris == ["https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy"], "listen: exact pages")
    let search = FrameParsing.listenLinks(FrameListen(), query: "Pride & Prejudice soundtrack")
    check(search.map(\.label) == ["Spotify (search)", "YouTube Music", "Apple Music (search)"], "listen: search labels")
    check(search[0].uris == ["spotify:search:Pride%20%26%20Prejudice%20soundtrack", "https://open.spotify.com/search/Pride%20%26%20Prejudice%20soundtrack"], "listen: spotify search \(search[0].uris)")
    check(search[1].uris == ["https://music.youtube.com/search?q=Pride+%26+Prejudice+soundtrack"], "listen: youtube music search")
    check(search[2].uris == ["https://music.apple.com/search?term=Pride+%26+Prejudice+soundtrack"], "listen: apple music search")
    if let (ca, _) = FrameParsing.decode(FrameParsing.encode(sparql: S.sparql, extract: S.extract, cover: nil, savedAt: 7, musicBrainz: S.mb, itunes: S.itunes)) {
        check(ca.listen.spotify != nil && ca.listen.apple == l.apple, "listen: cached with the rest")
    } else { check(false, "listen: decodes") }
    if let (cb, _) = FrameParsing.decode(FrameParsing.encode(sparql: S.sparql, extract: S.extract, cover: nil, savedAt: 7, musicBrainz: nil, itunes: S.itunes)) {
        check(cb.listen.spotify == nil && cb.listen.apple == "https://music.apple.com/us/album/the-quiet-year/2", "listen: Apple search fills in")
        check(cb.filmName == "The Quiet Year", "frame: film name without (film)")
    } else { check(false, "listen: decodes without MusicBrainz") }
    check(a.section("Box_office") == "https://en.wikipedia.org/wiki/The_Quiet_Year_(film)#Box_office", "frame: section link")
    check(a.section("Sound_&_vision")?.hasSuffix("#Sound_%26_vision") == true, "frame: section link escaped")

    // ---------- the store: one lookup, then the week-long cache ----------
    let dir = FileManager.default.temporaryDirectory.appendingPathComponent("frame-test-\(UUID().uuidString)", isDirectory: true)
    let clock = TestClock(Date(timeIntervalSince1970: 1_800_000_000))
    let counter = FetchCounter()
    let fetch: FrameStore.Fetch = { url, headers in
        let u = url.absoluteString
        counter.add(u)
        if u.hasPrefix(WikidataQuery.endpoint) { return (200, Data(FrameSample.sparql.utf8)) }
        if u.contains("wikipedia.org") {
            let body = (try? JSONSerialization.data(withJSONObject: ["query": ["pages": [["title": "The Quiet Year (film)", "extract": FrameSample.extract]]]])) ?? Data()
            return (200, body)
        }
        if u.contains("openlibrary.org/works/OL123W.json") { return (200, Data(#"{"covers":[55]}"#.utf8)) }
        if u.contains("musicbrainz.org") { return (headers["User-Agent"]?.hasPrefix("Dipash/") == true ? 200 : 403, Data(FrameSample.mb.utf8)) }
        return (404, Data())
    }
    let store = FrameStore(dir: dir, clock: { clock.now }, fetch: fetch)
    check(store.cached("tt0000003") == nil, "store: nothing cached at first")
    let loaded = try? await store.load("tt0000003")
    check(loaded?.worthShowing == true, "store: loaded")
    check(loaded?.facts.basedOn.first?.cover == "https://covers.openlibrary.org/b/id/55-L.jpg", "store: Open Library cover")
    check(loaded?.listen.spotify == l.spotify, "store: MusicBrainz asked with an agent")
    check(counter.urls.contains { $0.contains("titles=The%20Quiet%20Year%20%28film%29") }, "store: article asked by title \(counter.urls)")
    check(!counter.urls.contains { $0.contains("itunes.apple.com") }, "store: no Apple search when MusicBrainz has the album")
    let asked = counter.urls.count
    let again = FrameStore(dir: dir, clock: { clock.now }, fetch: fetch)
    check(again.cached("tt0000003") == loaded && counter.urls.count == asked, "store: read back from disk, no request")
    clock.now = clock.now.addingTimeInterval(8 * 86_400)
    let stale = FrameStore(dir: dir, clock: { clock.now }, fetch: fetch)
    check(stale.cached("tt0000003") == nil, "store: a week later it is fetched again")
    let notImdb = try? await store.load("tmdb:movie:5")
    check(notImdb == nil && counter.urls.count == asked, "store: non-IMDb ids never asked")
    try? FileManager.default.removeItem(at: dir)

    // ---------- phase 1: connections, subjects, releases, filming dates ----------
    check(f.followedBy.count == 1 && f.followedBy.first?.name == "The Long Shore" && f.followedBy.first?.year == 2024 && f.followedBy.first?.tmdbId == 502, "p1: followed by")
    check(f.followedBy.first?.wiki == "https://en.wikipedia.org/wiki/The_Long_Shore" && f.follows.isEmpty, "p1: unlabelled follows dropped")
    check(f.subjects == ["lighthouse keeper"], "p1: subjects")
    check(f.releases.map(\.date) == ["2021-09-03", "2021-10-22"] && f.releases.first?.place == "Venice", "p1: releases")
    check(f.filmingStart == "2020-01-14" && f.filmingEnd == "2020-03-20", "p1: filming dates")

    check(a.ending?.heading == "Plot" && a.ending?.text.hasPrefix("The director spent four winters") == true, "p1: ending")
    check(a.interpretations.map(\.heading) == ["Themes"] && a.sequel == nil, "p1: interpretations, no sequel")
    let p1 = "Mara comes back to the island in the first week of winter and opens the cottage for the first time in years."
    let p2 = "She reads the letters in the order they were written, and learns her father had kept a second family on the mainland."
    let p3 = "In the last scene she leaves the lamp burning and takes the ferry, the letters left unread in the drawer for her brother."
    let seq = "A sequel, The Long Shore, was announced in 2022 with Quinn returning to write and direct. It follows Mara's brother on the mainland and was released in 2024."
    let s2 = FrameParsing.sections("Intro.\n\n== Plot ==\n\(p1)\n\(p2)\n\(p3)\n\n== Sequel ==\n\(seq)\n")
    let end2 = FrameParsing.ending(s2)
    check(end2?.text.contains("first week of winter") == false && end2?.text.hasPrefix("She reads the letters") == true && end2?.text.hasSuffix("for her brother.") == true, "p1: last two plot paragraphs")
    check(FrameParsing.sequel(s2)?.heading == "Sequel", "p1: sequel section")
    check(FrameParsing.dateLabel("2020-01-14") == "14 January 2020" && FrameParsing.dateLabel("1998-01-01") == "1998", "p1: dates")

    let rel = Tmdb.parseReleases(S.json("""
    {"release_dates":{"results":[
      {"iso_3166_1":"IT","release_dates":[{"type":1,"release_date":"2021-09-03T00:00:00.000Z","note":"Venice Film Festival"}]},
      {"iso_3166_1":"GB","release_dates":[{"type":3,"release_date":"2021-10-22T00:00:00.000Z","note":""},{"type":4,"release_date":"bad"}]}
    ]}}
    """))
    check(rel == [TmdbRelease(country: "IT", type: 1, date: "2021-09-03", note: "Venice Film Festival"), TmdbRelease(country: "GB", type: 3, date: "2021-10-22", note: nil)], "p1: TMDB releases \(rel)")

    let releases = [TmdbRelease(country: "IT", type: 1, date: "2021-09-03", note: "Venice Film Festival"), TmdbRelease(country: "GB", type: 3, date: "2021-10-22", note: nil),
                    TmdbRelease(country: "US", type: 4, date: "2022-01-10", note: nil)]
    let tl = Timeline.build(a, releases: releases)
    check(tl.map(\.label) == [
        "Letters from the Light is published (Ruth Moss)", "Filming begins", "Filming wraps", "Premieres at Venice Film Festival",
        "Opens in cinemas in United Kingdom", "The soundtrack album The Quiet Year (Original Score) is released",
        "Wins the Sutherland Trophy", "Wins the BAFTA Award for Outstanding Debut at the 75th British Academy Film Awards", "Followed by The Long Shore",
    ], "p1: timeline \(tl.map(\.label))")
    check(tl.count > 3 && tl[3].dateText == "3 September 2021" && tl[0].dateText == "1998", "p1: timeline dates")
    check(Timeline.build(a, releases: []).contains { $0.label == "First released in Venice" && $0.date == "2021-09-03" }, "p1: Wikidata's first release without TMDB")
    var thinA = a
    thinA.facts.basedOn = []; thinA.facts.awards = []; thinA.facts.soundtrack = nil; thinA.facts.followedBy = []; thinA.facts.filmingEnd = nil; thinA.facts.releases = []
    check(Timeline.build(thinA, releases: []).isEmpty && Timeline.build(nil, releases: []).isEmpty, "p1: fewer than three points, no timeline")
    let stilled = Timeline.build(a, releases: releases) { i in "still\(i)" }
    check(stilled.count > 1 && stilled[1].image == "still1" && stilled[0].image == cover, "p1: stills only under points with a passage")

    // ---------- Before You Watch ----------
    let film = Title(id: "tt0000003", type: .movie, name: "The Quiet Year", year: "2021", genres: ["Drama", "Mystery"])
    let firstFilm = Title(id: "tmdb:movie:500", type: .movie, name: "The Lamp Room", year: "2017")
    let col = TitleCollection(id: 3, name: "The Island Trilogy", parts: [firstFilm, film, Title(id: "tmdb:movie:502", type: .movie, name: "The Long Shore")])
    let ratings = [ExternalRating(source: .imdb, value: 7.6, display: "7.6"), ExternalRating(source: .tomatoes, value: 94, display: "94%")]
    let utc = TimeZone(identifier: "UTC") ?? .current
    var cal = Calendar(identifier: .gregorian); cal.timeZone = utc
    let evening = cal.date(from: DateComponents(year: 2026, month: 12, day: 20, hour: 20, minute: 38)) ?? Date()
    let b = BeforeYouWatch.build(title: film, runtime: "2h 4m", certification: ContentRating(code: "15", country: "GB", reasons: ["strong language", "suicide references"]),
                                 keywords: [TmdbKeyword(id: 1, name: "lighthouse"), TmdbKeyword(id: 2, name: "grief")], originalLanguage: "gd",
                                 collection: col, selfTmdbId: 501, ratings: ratings, frame: a, signature: nil, now: evening, timeZone: utc)
    check(b.runtimeMinutes == 124 && b.endsAround == "10:42 pm", "byw: runtime and end \(b.endsAround ?? "-")")
    check(b.certification == "15" && b.advice == "strong language · suicide references", "byw: certificate")
    check(b.mood == ["drama", "mystery", "lighthouse", "grief"], "byw: mood")
    check(b.ratings == "IMDb 7.6 · Rotten Tomatoes 94%", "byw: ratings \(b.ratings ?? "-")")
    check(b.collection == "Part 2 of 3 in The Island Trilogy" && b.startWith == firstFilm, "byw: collection")
    check(b.basedOn == "Letters from the Light (1998) by Ruth Moss" && b.subject == "lighthouse keeper", "byw: based on, about")
    check(b.language == "Scottish Gaelic", "byw: language \(b.language ?? "-")")
    check(b.worthShowing, "byw: worth showing")
    check(BeforeYouWatch.minutes("2h 4m") == 124 && BeforeYouWatch.minutes("98 min") == 98 && BeforeYouWatch.minutes("1h") == 60, "byw: runtimes")
    check(BeforeYouWatch.minutes("unknown") == nil && BeforeYouWatch.minutes(nil) == nil, "byw: no runtime")
    var bare = film; bare.genres = []
    check(!BeforeYouWatch.build(title: bare, runtime: nil, certification: nil, keywords: [], originalLanguage: nil, collection: nil, selfTmdbId: nil,
                                ratings: [], frame: nil, signature: nil).worthShowing, "byw: thin film, no card")

    // ---------- Director's Signature ----------
    func credit(_ id: Int, _ date: String, _ genres: String, _ vote: Double, _ votes: Int, job: String = "Director") -> String {
        #"{"id":\#(id),"title":"Film \#(id)","media_type":"movie","job":"\#(job)","release_date":"\#(date)","genre_ids":[\#(genres)],"vote_average":\#(vote),"vote_count":\#(votes),"popularity":\#(id),"backdrop_path":"/b\#(id).jpg","poster_path":"/p\#(id).jpg"}"#
    }
    let crewList = [credit(1, "2009-05-01", "18", 7.0, 300), credit(2, "2014-03-01", "18,9648", 8.0, 900), credit(3, "2021-09-03", "18,10749", 7.6, 400),
                    credit(4, "2030-01-01", "18", 0, 0), credit(5, "2012-01-01", "35", 6.0, 20), credit(6, "2016-01-01", "18", 9.0, 999, job: "Writer")]
    let credits = S.json("{\"crew\":[" + crewList.joined(separator: ",") + "]}")
    func details(_ kw: String, _ extra: String) -> JSONObject {
        S.json(#"{"keywords":{"keywords":["# + kw + #"]},"credits":{"cast":[{"id":31,"name":"Ava Stone","profile_path":"/a.jpg"}"# + extra +
               #"],"crew":[{"id":77,"name":"Jon Vale","job":"Original Music Composer"},{"id":9,"name":"Mara Quinn","job":"Screenplay"}]}}"#)
    }
    let island = #"{"id":1,"name":"island"}"#
    let grief = #"{"id":2,"name":"grief"}"#
    let sig = DirectorSignature.build(personId: 9, name: "Mara Quinn", credits: credits,
                                      details: [details("\(island),\(grief)", ""), details(island, ""), details(grief, #",{"id":32,"name":"Noah Brandt"}"#)], today: "2026-12-20")
    check(sig.films.map(\.name) == ["Film 1", "Film 5", "Film 2", "Film 3"], "sig: released directing credits only \(sig.films.map(\.name))")
    check(sig.firstYear == 2009 && sig.lastYear == 2021, "sig: years")
    check(sig.genres.first == NameCount(name: "Drama", count: 3), "sig: genres")
    check(abs((sig.averageRating ?? 0) - 7.533) < 0.01, "sig: average of 50+ vote films")
    check(sig.keywords == [NameCount(name: "island", count: 2), NameCount(name: "grief", count: 2)], "sig: keywords")
    check(sig.collaborators.map(\.name) == ["Ava Stone", "Jon Vale"] && sig.collaborators.map(\.films) == [3, 3], "sig: collaborators")
    check(!sig.collaborators.contains { $0.id == 9 }, "sig: not their own collaborator")
    check(sig.styleLine(3) == "Quinn's 4th film · mostly drama and mystery · since 2009", "sig: style line \(sig.styleLine(3) ?? "-")")
    check(sig.styleLine(nil) == "4 films as director · mostly drama and mystery · since 2009", "sig: style line without the film")
    check(sig.stills.first == "https://image.tmdb.org/t/p/w1280/b5.jpg", "sig: most popular still first")
    check(DirectorSignature.ordinal(11) == "11th" && DirectorSignature.ordinal(22) == "22nd" && DirectorSignature.ordinal(101) == "101st", "sig: ordinals")

    // ---------- After the Credits ----------
    let after = AfterCredits.from(a, legacyAnchor: a.stories.first { $0.category == .legacy }?.anchor)
    check(after?.ending != nil && after?.interpretations.count == 1 && after?.followedBy.count == 1, "after: ending, readings, connections")
    check(after?.teaser == "How it ends, 1 reading of it, what came next.", "after: warning line \(after?.teaser ?? "-")")
    var none = thin
    none.ending = nil; none.interpretations = []; none.sequel = nil
    check(AfterCredits.from(none, legacyAnchor: nil) == nil, "after: nothing, no chapter")

    // ---------- the page plan: real blocks only, numbered in order ----------
    let plan = FramePlan.build(FramePlan.Input(article: a, tmdb: tf, stills: ["s0", "s1", "s2", "s3"], composer: base, name: "The Quiet Year", year: 2021))
    let ids = plan.map(\.id)
    check(ids.first == "contents" && ids.last == "credit", "plan: contents first, sources last \(ids)")
    check(ids.contains("lead") && ids.contains("money") && ids.contains("sound") && ids.contains("book") && ids.contains("world") && ids.contains("timeline"), "plan: blocks with material")
    check(ids.contains("moment") && !ids.contains("quote"), "plan: the quote over a still")
    check(!ids.contains("story-lookAgain") && ids.contains("after"), "plan: interpretations only after the credits")
    check(!ids.contains("signature") && !ids.contains("links") && !ids.contains("verdict"), "plan: nothing without material")
    let chapters = plan.compactMap(\.chapter)
    check(chapters == Array(1...chapters.count), "plan: chapters numbered in order \(chapters)")
    check(plan.first { $0.id == "lead" }?.chapter == 1 && plan.first { $0.id == "still1" }?.chapter == nil, "plan: stills aren't chapters")
    if case .contents(let names)? = plan.first?.block {
        check(names == ["Behind the scenes", "The people behind it", "Sound & vision", "The legacy", "After the credits"], "plan: in this issue \(names)")
    } else { check(false, "plan: contents block") }
    if case .money(let budget, _, _)? = plan.first(where: { $0.id == "money" })?.block {
        check(budget?.source == "TMDB" && budget?.money.label == "$5 million", "plan: TMDB budget first")
    } else { check(false, "plan: money block") }
}

/// Counts requests in the store test.
final class FetchCounter: @unchecked Sendable {
    private let lock = NSLock()
    private var list: [String] = []
    func add(_ s: String) { lock.lock(); list.append(s); lock.unlock() }
    var urls: [String] { lock.lock(); defer { lock.unlock() }; return list }
}

/// A clock the store test moves forward.
final class TestClock: @unchecked Sendable {
    var now: Date
    init(_ d: Date) { now = d }
}
