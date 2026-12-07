import Foundation

@MainActor
func runBatch3LeadTests() {
    testParseVideos()
    testStreamMatch()
    // ---------- One-tap order ----------
    func s(_ name: String, _ desc: String) -> AddonStream { AddonStream(addonName: "T", name: name, description: desc, url: "https://x") }
    let g = [AddonStreams(addonUrl: "a", addonName: "T", loading: false, streams: [
        s("[RD+] 1080p", "X.1080p.BluRay 5 GB"),
        s("[TB+] 720p", "X.720p.BluRay 2 GB"),
        s("[AD+] 1080p", "X.1080p.BluRay 4 GB"),
        s("[TB+] 4k", "X.2160p.BluRay 8 GB"),
        s("[TB+] 1080p", "X.1080p.BluRay.REMUX 9 GB"),
        s("[RD+] 1080p", "X.1080p.WEB-DL 3 GB"),
    ])]
    check(StreamPicker.order(from: []) == StreamPicker.defaultOrder, "empty order is the default")
    check(StreamPicker.order(from: ["RD:1080p", "bad", "RD:1080p", "XX:720p", "TB:720p"]).map(\.code) == ["RD:1080p", "TB:720p"], "order drops bad and repeated steps")
    check(StreamPicker.Step(code: "ANY:2160p")?.label == "Any source 4K", "step label")
    // Default: TorBox 720p beats Real-Debrid 1080p.
    check(StreamPicker.best(g, cached: nil, debridConnected: true)?.info.resolution == "720p", "default order TB 720p first")
    // Prepare links: the top choices in Play's order; the first is the one Play would pick.
    let top = StreamPicker.top(2, g, cached: nil, debridConnected: true)
    check(top.count == 2 && top.first?.stream.name == StreamPicker.best(g, cached: nil, debridConnected: true)?.stream.name, "top starts with best")
    check(StreamPicker.top(0, g, cached: nil, debridConnected: true).isEmpty, "top 0 is empty")
    // Owner puts Real-Debrid first.
    var p = StreamPicker.Prefs(); p.order = StreamPicker.order(from: ["RD:1080p", "TB:720p"])
    let rd = StreamPicker.best(g, cached: nil, debridConnected: true, prefs: p)
    check(rd?.info.debrid == "RD" && rd?.info.source != "WEB-DL", "custom order RD 1080p first, no WEB")
    check(StreamPicker.ideal(g, cached: nil, debridConnected: true, prefs: p)?.info.debrid == "RD", "ideal follows first step")
    // WEB on RD only when allowed.
    p.webOnRealDebrid = true
    check(StreamPicker.rank(StreamInfo.parse(name: "[RD+] 1080p", description: "X.1080p.WEB-DL 3 GB"), service: "RD", prefs: p) == 0, "WEB on RD allowed")
    // REMUX and 4K are off by default and on when allowed.
    let remux = StreamInfo.parse(name: "[TB+] 1080p", description: "X.1080p.BluRay.REMUX 9 GB")
    let uhd = StreamInfo.parse(name: "[TB+] 4k", description: "X.2160p.BluRay 8 GB")
    check(StreamPicker.rank(remux, service: "TB") == nil && StreamPicker.rank(uhd, service: "TB") == nil, "REMUX and 4K skipped by default")
    var q = StreamPicker.Prefs(); q.allowRemux = true; q.allow4K = true; q.order = [StreamPicker.Step("TB", "2160p")]
    check(StreamPicker.rank(remux, service: "TB", prefs: q) == 1 && StreamPicker.rank(uhd, service: "TB", prefs: q) == 0, "REMUX and 4K when allowed")
    check(StreamPicker.rank(StreamInfo.parse(name: "[TB+] 1080p", description: "X.1080p.BluRay 12 GB"), service: "TB", prefs: q) == nil, "never over 10 GB")
    // "Any source" step.
    var a = StreamPicker.Prefs(); a.order = [StreamPicker.Step("ANY", "1080p")]
    check(StreamPicker.rank(StreamInfo.parse(name: "[AD+] 1080p", description: "X.1080p.BluRay 4 GB"), service: "AD", prefs: a) == 0, "any-source step")
    // Settings: old files load with the default order.
    let old = try! JSONDecoder().decode(AppSettings.self, from: Data(#"{"oneTap":true}"#.utf8))
    check(old.oneTapOrder.isEmpty && !old.oneTapRemux && !old.oneTap4K && !old.oneTapWebOnRd, "old settings: default one-tap rules")

    // ---------- Cream subtitles travel both ways ----------
    var cs = AppSettings()
    cs.apply(portable: ["subColor": "Cream"])
    check(cs.subColor == .cream, "Android Cream arrives as Cream")
    check(cs.portable(base: ["subColor": "Cream"]).str("subColor") == "Cream", "Cream goes back to Android unchanged")
    var gr = AppSettings(); gr.subColor = .green
    check(gr.portable(base: ["subColor": "Cream"]).str("subColor") == "Cream", "iPhone-only green never overwrites Android's colour")
}

// Trailers & teasers: only YouTube trailers and teasers, trailers first, official first, newest first.
func testParseVideos() {
    func v(_ key: String, _ type: String, official: Bool = true, date: String = "2024-01-01", site: String = "YouTube") -> JSONObject {
        ["key": key, "name": "\(key) name", "type": type, "official": official, "published_at": "\(date)T10:00:00.000Z", "site": site]
    }
    let root: JSONObject = ["videos": ["results": [
        v("teaser1", "Teaser", date: "2024-05-01"), v("clip", "Clip"), v("vimeo", "Trailer", site: "Vimeo"),
        v("fan", "Trailer", official: false, date: "2024-09-01"), v("old", "Trailer", date: "2023-01-01"),
        v("new", "Trailer", date: "2024-03-01"), v("new", "Trailer", date: "2024-03-01"),
    ]]]
    let list = Tmdb.parseVideos(root)
    check(list.map(\.key) == ["new", "old", "fan", "teaser1"], "videos order \(list.map(\.key))")
    check(list.first?.thumbnail == "https://i.ytimg.com/vi/new/mqdefault.jpg", "video thumbnail")
    check(Tmdb.parseVideos([:]).isEmpty, "no videos")
    let many: JSONObject = ["videos": ["results": (0..<30).map { v("k\($0)", "Trailer") }]]
    check(Tmdb.parseVideos(many).count == 20, "at most 20 videos")
}

// Streams for another title (owner's Incredible Hulk example), as Android's StreamMatchTest.
func testStreamMatch() {
    func s(_ file: String, _ desc: String = "") -> AddonStream { AddonStream(addonName: "Comet", name: "Comet 1080p", description: desc, infoHash: "abc", filename: file) }
    let hulk = StreamMatch.Expected(name: "The Incredible Hulk", year: 2008, imdbId: "tt0800080", movie: true)
    check(StreamMatch.mismatch(s("The.Incredible.Hulk.2008.PROPER.2160p.BluRay.REMUX.HEVC.DTS-X.7.1-FGT.mkv"), hulk) == nil, "right Hulk kept")
    check(StreamMatch.mismatch(s("Werewolf by Night (2022) {imdb-tt15318872} [DSNP][WEBDL-2160p].mkv"), hulk) != nil, "werewolf flagged")
    check(StreamMatch.mismatch(s("The.Incredible.Hulk.Movie.02.The Return.of.the.Incredible.Hulk.1977.1080p.x265.mkv"), hulk) == "From 1977, not 2008", "1977 flagged")
    check(StreamMatch.mismatch(s("Werewolf.by.Night.WEBDL-2160p.mkv"), hulk) == "The title doesn't match", "title flagged")
    check(StreamMatch.mismatch(s("", "📄 Werewolf.by.Night.2022.WEBDL-2160p.mkv"), hulk) != nil, "file name in description")
    check(StreamMatch.mismatch(s("1917.1080p.BluRay.x264.mkv"), .init(name: "1917", year: 2019, imdbId: "tt8579674", movie: true)) == nil, "1917 kept")
    check(StreamMatch.mismatch(s("Blade.Runner.2049.2017.2160p.mkv"), .init(name: "Blade Runner 2049", year: 2017, imdbId: nil, movie: true)) == nil, "2049 kept")
    check(StreamMatch.mismatch(s("Amelie.2001.1080p.mkv"), .init(name: "Amélie", year: 2001, imdbId: nil, movie: true)) == nil, "accents")
    check(StreamMatch.mismatch(s("Show.S01E02.1080p.mkv"), .init(name: "Show", year: 2015, imdbId: "tt1", movie: false)) == nil, "series no year")
    check(StreamMatch.mismatch(AddonStream(addonName: "AIO", name: "AIO 4K", description: "4K HDR | 12 GB | 2024 remaster", infoHash: "abc"), hulk) == nil, "no file name not judged")
    let good = s("The.Incredible.Hulk.2008.1080p.mkv"), bad = s("Werewolf.by.Night.2022.mkv")
    let g = [AddonStreams(addonUrl: "a", addonName: "A", loading: false, streams: [bad, good])]
    check(StreamMatch.screen(g, hulk).flatMap(\.streams).map(\.filename) == [good.filename], "screen drops other title")
    let only = [AddonStreams(addonUrl: "a", addonName: "A", loading: false, streams: [bad])]
    check(StreamMatch.screen(only, hulk).flatMap(\.streams).count == 1, "screen keeps all when all look off")
}
