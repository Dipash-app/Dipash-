import Foundation

private func obj(_ s: String) -> JSONObject { (try! JSONSerialization.jsonObject(with: Data(s.utf8))) as! JSONObject }
private func arr(_ s: String) -> [Any] { (try! JSONSerialization.jsonObject(with: Data(s.utf8))) as! [Any] }

@MainActor
func runBatch2Tests() {
    // ---------- Trakt ----------
    check(TraktItem.from(key: "tt0133093") == TraktItem(imdbId: "tt0133093"), "trakt movie key")
    check(TraktItem.from(key: "tt0944947:1:2") == TraktItem(imdbId: "tt0944947", season: 1, episode: 2), "trakt episode key")
    check(TraktItem.from(key: "link:abc") == nil && TraktItem.from(key: "tt1:1") == nil && TraktItem.from(key: "tt0944947:x:2") == nil, "trakt bad keys")
    let b = Trakt.batch([TraktItem(imdbId: "tt1111111"), TraktItem(imdbId: "tt2222222", season: 1, episode: 1), TraktItem(imdbId: "tt2222222", season: 1, episode: 2), TraktItem(imdbId: "tt2222222", season: 2, episode: 1)])
    check(StableJSON.string(b) == #"{"movies":[{"ids":{"imdb":"tt1111111"}}],"shows":[{"ids":{"imdb":"tt2222222"},"seasons":[{"episodes":[{"number":1},{"number":2}],"number":1},{"episodes":[{"number":1}],"number":2}]}]}"#, "trakt history batch")
    check(StableJSON.string(Trakt.itemFields(TraktItem(imdbId: "tt2222222", season: 3, episode: 4))) == #"{"episode":{"number":4,"season":3},"show":{"ids":{"imdb":"tt2222222"}}}"#, "trakt scrobble episode")
    let w = Trakt.parseWatched(
        movies: arr(#"[{"movie":{"title":"The Matrix","ids":{"imdb":"tt0133093"}}},{"movie":{"title":"No id","ids":{}}}]"#),
        shows: arr(#"[{"show":{"title":"GoT","ids":{"imdb":"tt0944947"}},"seasons":[{"number":1,"episodes":[{"number":1},{"number":2}]}]}]"#))
    check(w.map(\.key) == ["tt0133093", "tt0944947:1:1", "tt0944947:1:2"] && w[1].title == "GoT · S1 E1" && w[1].type == .series, "trakt watched parse")
    let wl = Trakt.parseWatchlist(arr(#"[{"movie":{"title":"Dune","year":2021,"ids":{"imdb":"tt1160419"}}}]"#), .movie)
    check(wl == [TraktListed(imdbId: "tt1160419", type: .movie, title: "Dune", year: "2021")], "trakt watchlist parse")
    let ts = MemorySecretStore()
    let trakt = Trakt(secrets: ts)
    check(!trakt.isConnected && !trakt.hasApp && trakt.user == nil, "trakt starts signed out")
    check((try? trakt.saveApp(clientId: "short", clientSecret: String(repeating: "b", count: 64))) == nil, "trakt rejects bad id")
    try? trakt.saveApp(clientId: String(repeating: "a", count: 64), clientSecret: String(repeating: "b", count: 64))
    check(trakt.hasApp && ts.get("trakt_client_id")?.count == 64, "trakt app saved under Android's names")
    ts.put("trakt_access", "x"); ts.put("trakt_user", "dilip")
    check(trakt.isConnected && trakt.user == "dilip", "trakt sign-in from Android works")
    trakt.signOut()
    check(!trakt.isConnected && trakt.hasApp, "sign out keeps the app")

    // ---------- PlaybackSession (Android's format) ----------
    let s = PlaybackSession(sessionId: "s1", contentId: "tt0944947:1:2", source: "Torrentio", title: "GoT · S1 E2", positionMs: 61_000, durationMs: 3_600_000,
                            playing: true, speed: 1.25, audioLanguage: "en", subtitleLanguage: nil, subtitlesOn: false, deviceId: "d1", deviceName: "iPad", updatedAt: 5)
    let back = PlaybackSession.decode(s.encode())
    check(back == s, "session round trip")
    check(s.imdbId == "tt0944947" && s.season == 1 && s.episode == 2 && s.canMove, "session episode parts")
    let android = PlaybackSession.decode(#"{"v":1,"session":"a","content":"tt0133093","source":"x","title":"The Matrix","pos":-5,"dur":100,"playing":false,"speed":9,"audio":"","subOn":true,"device":"p","deviceName":"Pixel","at":7,"future":1}"#)
    check(android?.positionMs == 0 && android?.speed == 4 && android?.audioLanguage == nil && android?.subtitlesOn == true && android?.season == nil, "android session read")
    check(PlaybackSession.decode(#"{"session":"a","content":"x"}"#) == nil, "incomplete session refused")
    check(PlaybackSession.decode(#"{"session":"a","content":"jellyfin:1","pos":1,"device":"d","at":1}"#)?.canMove == false, "server items stay")
    check(RemoteCommand(rawValue: "seekBy") == .seekBy && RemoteCommand(rawValue: "nope") == nil, "remote words")

    // ---------- Subtitles ----------
    check(SubLang.norm("eng") == "en" && SubLang.norm("pt-BR") == "pt" && SubLang.norm("English") == "en" && SubLang.norm("") == nil, "sub lang norm")
    check(SubLang.name("hin") == "Hindi" && SubLang.name(nil) == "Unknown language", "sub lang name")
    check(SubtitleQuery.from(key: "tt0944947:1:2") == SubtitleQuery(type: .series, videoId: "tt0944947:1:2", imdbId: "tt0944947", season: 1, episode: 2), "sub query episode")
    check(SubtitleQuery.from(key: "file:x") == nil, "no sub query for files")
    let os = OpenSubtitles.parse(obj(#"{"data":[{"attributes":{"release":"Film.2020.1080p.WEB-DL-GRP","language":"en","download_count":50,"files":[{"file_id":7,"file_name":"a.srt"}]}},{"attributes":{"release":" ","language":"hi","files":[{"file_id":8,"file_name":"b.srt"}]}},{"attributes":{"files":[]}}]}"#))
    check(os.count == 2 && os[0].fileId == 7 && os[0].downloads == 50 && os[1].label == "b.srt" && os[1].lang == "hi", "opensubtitles parse")
    let ad = Addons.parseSubtitles(addonName: "OS v3", data: Data(#"{"subtitles":[{"id":"1","url":"https://s/1.srt","lang":"eng"},{"url":"ftp://x","lang":"eng"},{"url":"https://s/2.srt","lang":"hin"}]}"#.utf8))
    check(ad.map(\.lang) == ["en", "hi"] && ad[0].label == "English" && ad[0].source == "OS v3", "addon subtitles parse")
    let rel = "Film.2020.1080p.WEB-DL.x264-GRP.mkv"
    check(SubtitleFinder.releaseMatch("Film.2020.1080p.WEB-DL-GRP", rel) == 6, "release match all")
    check(SubtitleFinder.releaseMatch("Film.2020.720p.BluRay-OTHER", rel) == 0, "release match none")
    check(SubtitleFinder.releaseMatch("anything", nil) == 0, "no release")
    let ranked = SubtitleFinder.rank([
        SubtitleResult(label: "x 720p", lang: "fr", source: "a", downloads: 999),
        SubtitleResult(label: "Film 1080p WEB-DL-GRP", lang: "en", source: "a", downloads: 1),
        SubtitleResult(label: "other", lang: "en", source: "a", downloads: 500),
        SubtitleResult(label: "hindi", lang: "hi", source: "a", downloads: 3),
    ], languages: ["en", "hin"], release: rel)
    check(ranked.map(\.label) == ["Film 1080p WEB-DL-GRP", "other", "hindi", "x 720p"], "subtitle ranking")

    // ---------- Moments ----------
    let dir = FileManager.default.temporaryDirectory.appendingPathComponent("moments-\(UUID().uuidString)")
    let store = MomentStore(dir: dir)
    let m1 = store.add(Moment(key: "tt0944947:1:2", title: "GoT · S1 E2 · The Kingsroad", positionMs: 600_000))
    let dup = store.add(Moment(key: "tt0944947:1:2", title: "GoT", positionMs: 601_500))
    check(dup.id == m1.id && store.all.count == 1, "same place saved once")
    store.setNote(m1.id, String(repeating: "n", count: 200))
    check(store.all[0].note.count == Moment.noteMax, "note capped")
    check(m1.imdbId == "tt0944947" && m1.episode! == (1, 2) && m1.displayName == "GoT" && m1.episodeLine == "S1 E2 · The Kingsroad", "moment fields")
    _ = store.add(Moment(key: "link:abc", title: "Clip", uri: "https://x", positionMs: 5_000))
    let reload = MomentStore(dir: dir)
    check(reload.all.count == 2 && reload.all.contains { $0.key == "link:abc" && $0.imdbId == nil }, "moments saved to file")
    let androidMoment = Moment.from(obj(#"{"id":"a","key":"tt0133093","title":"The Matrix","uri":"","origin":"Torrentio","positionMs":1000,"durationMs":0,"note":"","createdAt":1}"#))
    check(androidMoment?.positionMs == 1000 && Moment.from(obj(#"{"id":"a"}"#)) == nil, "android moment format")
    reload.delete(m1.id)
    check(MomentStore(dir: dir).all.count == 1, "moment deleted")

    // ---------- Sleep timer ----------
    var st = SleepTimer()
    let t0 = Date(timeIntervalSince1970: 1000)
    check(st.remaining(now: t0, videoLeftMs: 1000) == nil && st.volume(nil) == 1 && !st.due(nil), "sleep off")
    st.set(.minutes(15), now: t0)
    check(st.remaining(now: t0.addingTimeInterval(60), videoLeftMs: 0) == 840_000, "sleep minutes left")
    check(st.volume(15_000) == 0.5 && st.volume(60_000) == 1, "sleep fade")
    check(st.due(0) && !st.due(1), "sleep due")
    st.set(.endOfVideo, now: t0)
    check(st.remaining(now: t0, videoLeftMs: 120_000, speed: 2) == 60_000 && st.volume(1_000) == 1 && !st.due(0), "end of video: no fade, no pause")
    st.set(.atCredits, now: t0)
    check(st.remaining(now: t0, videoLeftMs: 0, creditsLeftMs: -5) == 0 && st.due(0), "at credits")
    check(SleepTimer.clock(61_001) == "1:02", "sleep clock")

    // ---------- Library: favourites, watched, Android format ----------
    let lib = LibraryData()
    let film = Title(id: "tt0133093", type: .movie, name: "The Matrix")
    lib.toggleFavourite(film)
    check(lib.isFavourite(film.id) && !lib.inWatchlist(film.id), "favourite on")
    let exported = lib.portableLibrary()
    check(exported.count == 1 && exported[0].bool("favourite") == true && exported[0].bool("watchlist") == false, "favourite exported")
    let other = LibraryData()
    other.merge(library: exported, history: [])
    check(other.isFavourite(film.id) && other.favourites.first?.name == "The Matrix", "favourite merged")
    lib.toggleFavourite(film, now: Date().addingTimeInterval(5))
    let removed = lib.portableLibrary()
    check(removed.count == 1 && removed[0].bool("favourite") == false, "favourite removal passed on")
    other.merge(library: removed, history: [])
    check(!other.isFavourite(film.id), "favourite removal merged")
    lib.setWatched(key: "tt0133093", title: film, episodeLine: nil, watched: true)
    check(lib.progress["tt0133093"]?.finished == true && lib.continueWatching.isEmpty, "marked watched")
    lib.setWatched(key: "tt0133093", title: film, episodeLine: nil, watched: false)
    check(lib.progress["tt0133093"]?.finished == false && lib.progress["tt0133093"]?.positionMs == 0, "marked not watched")
    let old = try! JSONDecoder().decode(LibraryData.self, from: Data(#"{"watchlist":[],"progress":{}}"#.utf8))
    check(old.favourites.isEmpty, "old library without favourites loads")

    // ---------- TMDB recommendations ----------
    let refs = Tmdb.parseRefs([["id": 1, "title": "A", "poster_path": "/a.jpg", "release_date": "2020-01-01"], ["id": 2, "title": "No poster"], ["id": 1, "title": "A again", "poster_path": "/a.jpg"]], .movie)
    check(refs.count == 1 && refs[0].year == "2020" && refs[0].poster == "https://image.tmdb.org/t/p/w342/a.jpg", "recommendations need posters, no repeats")

    // ---------- Settings ----------
    let d = AppSettings()
    check(d.subFont == .sans && d.subEdge == .shadow && d.subPosition == .low && !d.dialogueFocus && !d.headphoneSurround && !d.connectOn, "batch 2 defaults")
    var v = AppSettings(); v.nightMode = true; v.headphoneSurround = true; v.subFont = .serif; v.subPosition = .high
    check(v.vlcOptions.contains("--audio-filter=compressor:headphone") && v.vlcOptions.contains("--freetype-font=Georgia") && v.vlcOptions.contains("--sub-margin=140"), "vlc options")
    check(!AppSettings().vlcOptions.contains { $0.hasPrefix("--audio-filter") }, "no filters by default")
    var p = AppSettings(); p.subEdge = .outline
    check(p.portable(base: [:]).str("subEdge") == "Outline", "edge to Android")
    p.apply(portable: ["subEdge": "Box"])
    check(p.subBox == .dark, "Android box edge")
    p.apply(portable: ["subEdge": "None"])
    check(p.subEdge == .none && p.subBox == .off, "Android none edge")
    // One-tap settings travel in backups under Android's names (list or comma-separated; unknown codes dropped).
    var o = AppSettings(); o.oneTapOrder = ["RD:1080p", "TB:720p"]; o.oneTapRemux = true
    let out = o.portable(base: [:])
    check((out["oneTapOrder"] as? [String]) == ["RD:1080p", "TB:720p"] && out.bool("oneTapRemux") == true, "one-tap to backup")
    var q = AppSettings(); q.apply(portable: out)
    check(q.oneTapOrder == ["RD:1080p", "TB:720p"] && q.oneTapRemux, "one-tap from backup")
    q.apply(portable: ["oneTapOrder": "TB:1080p, XX:999, RD:720p", "oneTap4K": true])
    check(q.oneTapOrder == ["TB:1080p", "RD:720p"] && q.oneTap4K, "one-tap comma list, unknown dropped")
    q.apply(portable: ["subColor": "White"])
    check(q.oneTapOrder == ["TB:1080p", "RD:720p"], "backup without one-tap keeps the order")
}
