import Foundation

private func json(_ s: String) -> JSONObject { (try! JSONSerialization.jsonObject(with: Data(s.utf8))) as! JSONObject }

func runBatch1Tests() {
    // ---------- MDBList ----------
    let r = MdbList.parse(json(#"{"ratings":[{"source":"metacritic","value":73},{"source":"imdb","value":8.7},{"source":"tomatoes","value":83},{"source":"tmdb","value":8.2},{"source":"letterboxd","value":4.2},{"source":"popcorn","value":0},{"source":"unknown","value":5},{"source":"imdb","value":1}]}"#))
    check(r.map { $0.source } == [.imdb, .tmdb, .tomatoes, .metacritic, .letterboxd], "mdblist order, zero and unknown dropped, first wins")
    check(r.map { $0.display } == ["8.7", "82%", "83%", "73", "4.2"], "mdblist formats")
    check(MdbList.format(.trakt, 91) == "91%" && MdbList.format(.myanimelist, 8.66) == "8.7", "mdblist trakt/mal")
    check(MdbList.parse(json(#"{"title":"x"}"#)).isEmpty, "mdblist no ratings")
    let mdb = MdbList(secrets: MemorySecretStore())
    check(!mdb.isConnected, "mdblist not connected without key")

    // ---------- Age ratings ----------
    let movie = json(#"""
    {"release_dates":{"results":[
      {"iso_3166_1":"US","release_dates":[{"type":1,"certification":"NR","descriptors":[]},{"type":3,"certification":"R","descriptors":["Violence","Language"]}]},
      {"iso_3166_1":"IN","release_dates":[{"type":4,"certification":"","descriptors":[]},{"type":3,"certification":"UA 16+","descriptors":[]}]},
      {"iso_3166_1":"GB","release_dates":[{"type":3,"certification":"15","descriptors":["Strong violence"]}]}]}}
    """#)
    let m = Tmdb.contentRating(movie)
    check(m?.code == "UA 16+" && m?.country == "IN", "india first, theatrical")
    check(m?.reasons == ["Violence", "Language"], "reasons borrowed from US")
    let tv = json(#"{"content_ratings":{"results":[{"iso_3166_1":"DE","rating":"16","descriptors":["Gewalt"]},{"iso_3166_1":"US","rating":"TV-MA","descriptors":[]}]}}"#)
    let t = Tmdb.contentRating(tv)
    check(t?.code == "TV-MA" && t?.reasons == ["Gewalt"] && t?.reasonLine == "Gewalt", "tv rating, borrowed reasons")
    check(Tmdb.contentRating(json(#"{"content_ratings":{"results":[{"iso_3166_1":"FR","rating":"12"}]}}"#)) == nil, "no rating outside IN/US/GB")
    let us = json(#"{"release_dates":{"results":[{"iso_3166_1":"US","release_dates":[{"type":2,"certification":"PG"},{"type":4,"certification":"PG-13"}]}]}}"#)
    check(Tmdb.contentRating(us)?.code == "PG-13", "digital before limited")

    // ---------- After-credits ----------
    let cs = Tmdb.creditScenes(json(#"{"keywords":{"keywords":[{"id":179430},{"id":5}]}}"#))
    check(cs == CreditScenes(during: false, after: true) && cs?.line == "Scene after the credits", "after-credits keyword")
    check(CreditScenes.from(keywordIds: [179431, 179430])?.line == "Scenes during and after the credits", "both stingers")
    check(CreditScenes.from(keywordIds: [1, 2]) == nil, "no stinger keyword")
    let hour: Int64 = 7_200_000
    check(CreditsCue.start(durationMs: hour, chapters: []) == hour - 432_000, "cue 6% before end")
    check(CreditsCue.start(durationMs: 1_800_000, chapters: []) == 1_800_000 - 180_000, "cue at least 3 min")
    check(CreditsCue.start(durationMs: hour, chapters: [Chapter(startMs: 6_900_000, title: "End Credits")]) == 6_900_000, "cue at credits chapter")
    check(CreditsCue.start(durationMs: hour, chapters: [Chapter(startMs: 1_000_000, title: "Credits")]) == hour - 432_000, "early credits chapter ignored")
    check(CreditsCue.due(positionMs: hour - 400_000, durationMs: hour, chapters: []) && !CreditsCue.due(positionMs: hour - 10_000, durationMs: hour, chapters: []), "cue window")

    // ---------- Skip intro from chapters ----------
    let ep: Int64 = 1_440_000
    let pm = PlaybackMarkers(chapters: [
        Chapter(startMs: 0, title: "Recap"), Chapter(startMs: 60_000, title: "Opening"), Chapter(startMs: 150_000, title: "Part A"),
        Chapter(startMs: 1_300_000, title: "Ending"), Chapter(startMs: 1_390_000, title: "Preview"),
    ], durationMs: ep)
    check(pm.segments.map { $0.kind } == [.recap, .intro, .credits, .preview], "segment kinds")
    check(pm.segmentAt(70_000)?.kind == .intro && pm.segmentAt(70_000)?.endMs == 150_000, "intro segment ends at next chapter")
    check(pm.segmentAt(149_000) == nil, "button hides near the end")
    check(pm.segmentAt(500_000) == nil, "no segment mid-episode")
    check(PlaybackMarkers(chapters: [Chapter(startMs: 0, title: "Chapter 1"), Chapter(startMs: 900_000, title: "Chapter 2")], durationMs: ep).segments.isEmpty, "plain chapters give nothing")
    check(PlaybackMarkers(chapters: [Chapter(startMs: 800_000, title: "Intro"), Chapter(startMs: 900_000, title: "x")], durationMs: ep).segments.isEmpty, "late intro ignored")
    check(PlaybackMarkers.kind(of: "OP") == .intro && PlaybackMarkers.kind(of: "Opening Credits") == .intro && PlaybackMarkers.kind(of: "Topic") == nil, "chapter names")
    check(PlaybackMarkers(chapters: [Chapter(startMs: 0, title: "Credits"), Chapter(startMs: 90_000, title: "Story")], durationMs: ep).segments.first?.kind == .intro, "opening credits count as intro")

    // ---------- Apple player ----------
    check(ApplePlayback.canPlay(url: URL(string: "https://x/y/film.mp4?token=1")!), "mp4 plays in apple player")
    check(!ApplePlayback.canPlay(url: URL(string: "https://x/y/film.mkv")!, filename: "film.mp4"), "mkv url wins")
    check(ApplePlayback.canPlay(url: URL(string: "https://x/dl/abc123")!, filename: "Film.2020.1080p.MP4"), "filename decides")
    check(!ApplePlayback.canPlay(url: URL(string: "https://x/dl/abc123")!), "unknown not offered")

    // ---------- DNS ----------
    check(AppSettings().dns == .openDns, "OpenDNS by default")
    let old = try! JSONDecoder().decode(AppSettings.self, from: Data(#"{"seekStep":15}"#.utf8))
    check(old.dns == .openDns && old.seekStep == 15, "older settings get OpenDNS")
    var s = AppSettings(); s.dns = .cloudflare
    let back = try! JSONDecoder().decode(AppSettings.self, from: JSONEncoder().encode(s))
    check(back.dns == .cloudflare && DnsChoice.system.url == nil && DnsChoice.google.servers.contains("8.8.8.8"), "dns saved")
    check(DnsChoice.allCases.compactMap { $0.url }.allSatisfy { $0.hasPrefix("https://") }, "doh over https")

    // ---------- AllDebrid / Premiumize ----------
    let tree: [Any] = [["n": "Show", "e": [["n": "S01E01.mkv", "s": 900, "l": "https://ad/1"], ["n": "Extras", "e": [["n": "a.mkv", "s": 5, "l": "https://ad/2"]]]]], ["n": "readme.txt", "s": 1]]
    let flat = AllDebrid.flatten(tree, "")
    check(flat.map { $0.0 } == ["Show/S01E01.mkv", "Show/Extras/a.mkv"] && flat.first?.1 == 900, "alldebrid tree flattened")
    let ad = AllDebrid(secrets: MemorySecretStore()), pmz = Premiumize(secrets: MemorySecretStore())
    check(ad.id == "AD" && pmz.id == "PM" && !ad.isConnected && !pmz.isConnected, "service ids")
    let info = StreamInfo.parse(name: "[PM+] Torrentio\n1080p", description: "Film 1080p WEB-DL 4 GB", filename: nil, addonName: "Torrentio", videoSize: nil)
    check(info.debrid == "PM", "PM tag read")
}
