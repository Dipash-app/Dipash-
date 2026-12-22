import Foundation

@MainActor
func runBatch3LeadTests() {
    testStartSteps()
    testPeopleOrder()
    testParseVideos()
    testStreamMatch()
    testBingeAndStart()
    testTimeLabelAndSubLanguages()
    testInstallLink()
    testRemoteScrub()
    testCastRules()
    testContentAdvice()
    testColorAndLook()
    testGestureSettingsAndRegion()
    testTimelinePictures()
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
    check(list.map(\.key) == ["new", "old", "teaser1"], "official only, trailers first, newest first \(list.map(\.key))")
    let fans: JSONObject = ["videos": ["results": [v("fan1", "Trailer", official: false), v("fan2", "Teaser", official: false)]]]
    check(Tmdb.parseVideos(fans).isEmpty, "fan uploads only: no videos")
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
    // A year off is clearly another title: never kept, even alone (one-tap Play opens the list instead).
    check(StreamMatch.screen(only, hulk).flatMap(\.streams).isEmpty, "screen drops a clear other title even when it is all there is")
    let renamed = [AddonStreams(addonUrl: "a", addonName: "A", loading: false, streams: [s("Werewolf.by.Night.mkv")])]
    check(StreamMatch.screen(renamed, hulk).flatMap(\.streams).count == 1, "screen keeps files that only lack the title's words when that is all")
}

@MainActor
func testBingeAndStart() {
    check(BingeMatch.releaseGroup("Show.S01E02.1080p.WEB-DL.DDP5.1.H.264-NTb.mkv") == "NTb", "group NTb")
    check(BingeMatch.releaseGroup("Show.S01E03.1080p.AMZN.WEB-DL.DDP5.1.H.265-FLUX") == "FLUX", "group FLUX")
    check(BingeMatch.releaseGroup("[SubsPlease] Show - 05 (1080p) [ABCD1234].mkv") == "SubsPlease", "anime group")
    check(BingeMatch.releaseGroup("Show.S01E02.1080p.WEB-DL") == nil, "WEB-DL isn't a group")
    check(BingeMatch.releaseGroup("Show.S01E02.1080p.x264.mkv") == nil, "no group")
    check(BingeMatch.releaseGroup("A plain sentence about this file - nothing") == nil, "sentence")
    func s(_ name: String, _ file: String) -> AddonStream { AddonStream(addonName: "Comet", name: name, description: "\(file)\n💾 2.1 GB", url: "https://x/\(file)", filename: file) }
    let a = s("[TB+] Comet 1080p", "Show.S01E05.1080p.WEB-DL.DDP5.1.H.264-NTb.mkv")
    let b = s("[TB+] Comet 1080p", "Show.S01E05.1080p.WEB-DL.DDP5.1.H.264-FLUX.mkv")
    let g = [AddonStreams(addonUrl: "c", addonName: "Comet", loading: false, streams: [a, b])]
    let like = BingeMatch.Like(group: "FLUX", resolution: "1080p")
    check(StreamPicker.best(g, cached: nil, debridConnected: true)?.stream.filename == a.filename, "no memory: add-on order")
    check(StreamPicker.best(g, cached: nil, debridConnected: true, like: like)?.stream.filename == b.filename, "same release first")
    check(StreamPicker.ideal(g, cached: nil, debridConnected: true, like: like)?.stream.filename == b.filename, "ideal same release")
    check(StreamPicker.top(2, g, cached: nil, debridConnected: true, like: like).first?.stream.filename == b.filename, "top same release")
    let c = s("[TB+] Comet 720p", "Show.S01E05.720p.WEB-DL.DDP5.1.H.264-FLUX.mkv")
    let g2 = [AddonStreams(addonUrl: "c", addonName: "Comet", loading: false, streams: [a, c])]
    check(StreamPicker.best(g2, cached: nil, debridConnected: true, like: .init(group: "FLUX", resolution: "720p"))?.stream.filename == a.filename, "order beats binge")
    check(BingeMatch.like(b) == like, "like from stream")
    check(StartWatchdog.shouldSwitch(pictureUp: false, waited: 21, userBusy: false, ended: false), "watchdog fires")
    check(!StartWatchdog.shouldSwitch(pictureUp: true, waited: 21, userBusy: false, ended: false), "picture up")
    check(!StartWatchdog.shouldSwitch(pictureUp: false, waited: 10, userBusy: false, ended: false), "too soon")
    check(!StartWatchdog.shouldSwitch(pictureUp: false, waited: 21, userBusy: true, ended: false), "user busy")
    check(StartWatchdog.note(addon: "Comet", next: "1080p · TorBox") == "Comet took over 20 s to start · playing 1080p · TorBox", "watchdog note")
    var t: [Double] = []
    for i in 0..<10 { t = StartMemory.add(t, Double(i)) }
    check(t.count == StartMemory.keep && t.last == 9, "memory keeps last 8")
    check(StartMemory.usual([1, 3, 40]) == 3 && StartMemory.usual([1, 2, 3, 40]) == 2.5 && StartMemory.usual([]) == nil, "usual is the middle")
    check(StartMemory.line(["AIO": [6], "Comet | TB": [2]], current: "Comet | TB") == "Comet | TB 2.0 s (this one), AIO 6.0 s", "memory line")
    let d = UserDefaults(suiteName: "dipash-test-\(UUID().uuidString)")!
    StartMemory.record("Comet", 3.5, d); StartMemory.record("Comet", 500, d)
    check(StartMemory.load(d)["Comet"] == [3.5], "record ignores silly times")
}

@MainActor
func testTimeLabelAndSubLanguages() {
    check(TimeLabel.remaining.next == .total && TimeLabel.total.next == .endsAt && TimeLabel.endsAt.next == .remaining, "time label cycle")
    check(TimeLabel.leftMs(position: 3_600_000, length: 7_200_000, speed: 2) == 1_800_000, "left at 2x")
    check(TimeLabel.leftMs(position: 9_000_000, length: 7_200_000, speed: 1) == 0, "past the end")
    var cal = Calendar(identifier: .gregorian); cal.timeZone = TimeZone(identifier: "UTC")!
    let d = cal.date(from: DateComponents(year: 2026, month: 12, day: 8, hour: 22, minute: 5))!
    check(TimeLabel.clock(d, use24h: true, calendar: cal) == "22:05", "24h clock")
    check(TimeLabel.clock(d, use24h: false, calendar: cal) == "10:05 PM", "12h clock")
    check(TimeLabel.endsAt(now: d, position: 0, length: 97 * 60_000, speed: 1, use24h: true, calendar: cal) == "Ends 23:42", "ends at")
    check(TimeLabel.remaining.text(position: 0, length: 3_000, speed: 1).hasPrefix("−"), "remaining text")
    let pref = ["en", "hi", ""]
    check(SubtitleLanguages.preferred("English - [English]", pref), "english shown")
    check(SubtitleLanguages.preferred("Hindi", pref), "hindi shown")
    check(SubtitleLanguages.preferred("Track 3", pref), "unknown shown")
    check(!SubtitleLanguages.preferred("French - [fre]", pref), "french hidden")
    check(SubtitleLanguages.preferred("French", []), "no preference: all")
}

@MainActor
func testInstallLink() {
    check(InstallLink.manifestUrl("stremio://torrentio.strem.fun/sort=qualitysize/manifest.json") == "https://torrentio.strem.fun/sort=qualitysize/manifest.json", "stremio link")
    check(InstallLink.manifestUrl("stremio://comet.example.com/eyJ0") == "https://comet.example.com/eyJ0/manifest.json", "stremio base")
    check(InstallLink.manifestUrl("dipash://install?url=https%3A%2F%2Fa.example.com%2Fc%2F1%2Fmanifest.json") == "https://a.example.com/c/1/manifest.json", "dipash url param")
    check(InstallLink.manifestUrl("dipash://addon?url=stremio%3A%2F%2Fa.example.com%2Fmanifest.json") == "https://a.example.com/manifest.json", "dipash addon stremio param")
    check(InstallLink.manifestUrl("dipash://install/a.example.com/x/manifest.json") == "https://a.example.com/x/manifest.json", "dipash path")
    check(InstallLink.manifestUrl("STREMIO://a.example.com/manifest.json#top") == "https://a.example.com/manifest.json", "case and fragment")
    check(InstallLink.manifestUrl("dipash://settings") == nil, "not install")
    check(InstallLink.manifestUrl("dipash://install?url=javascript%3Aalert(1)") == nil, "no javascript")
    check(InstallLink.manifestUrl("https://a.example.com/manifest.json") == nil, "plain web link isn't ours")
    check(InstallLink.manifestUrl("stremio://") == nil && InstallLink.manifestUrl("stremio://nohost/manifest.json") == nil, "no host")
    check(InstallLink.host("https://a.example.com/c/1/manifest.json") == "a.example.com", "host")
}

/// Apple TV remote seeking: steps grow while pressing, reset after a pause or a change of direction.
func testRemoteScrub() {
    var r = RemoteScrub()
    let step: Int64 = 10_000
    check(r.press(forward: true, stepMs: step, nowMs: 0) == 10_000, "first press is one step")
    check(r.press(forward: true, stepMs: step, nowMs: 300) == 10_000, "second press")
    check(r.press(forward: true, stepMs: step, nowMs: 600) == 10_000, "third press")
    check(r.press(forward: true, stepMs: step, nowMs: 900) == 30_000, "fourth press is 3 steps")
    var t: Int64 = 900
    for _ in 0..<4 { t += 300; _ = r.press(forward: true, stepMs: step, nowMs: t) }
    check(r.press(forward: true, stepMs: step, nowMs: t + 300) == 60_000, "ninth press is 6 steps")
    check(r.press(forward: false, stepMs: step, nowMs: t + 600) == -10_000, "changing direction starts again")
    check(r.press(forward: false, stepMs: step, nowMs: t + 2_000) == -10_000, "a pause starts again")
    check(RemoteScrub.multiplier(1) == 1 && RemoteScrub.multiplier(4) == 3 && RemoteScrub.multiplier(20) == 6, "multiplier steps")
}

/// Content advice from the rating board's own words; levels only where the board gives one.
func testContentAdvice() {
    typealias I = ContentAdvice.Item
    check(ContentAdvice.parse(["Strong violence", "Language", "Moderate threat"]) ==
          [I(category: "Violence", level: "Strong"), I(category: "Frightening", level: "Moderate"), I(category: "Language", level: nil)],
          "levels first, strongest first, then the rest")
    check(ContentAdvice.parse(["very strong language"]) == [I(category: "Language", level: "Very strong")], "very strong read whole")
    check(ContentAdvice.parse(["Violence", "violent scenes", "Mild violence"]) == [I(category: "Violence", level: "Mild")], "same category once, a level beats none")
    check(ContentAdvice.parse(["Mild violence", "Strong violence"]) == [I(category: "Violence", level: "Strong")], "stronger level kept")
    check(ContentAdvice.parse(["Violência", "Drogas", "Linguagem Imprópria", "Conteúdo Sexual"]).map(\.category) == ["Violence", "Drugs & alcohol", "Language", "Sex & nudity"], "Portuguese words")
    check(ContentAdvice.parse(["Some scary scenes"]) == [I(category: "Frightening", level: nil)], "no invented level")
    check(ContentAdvice.parse(["Armstrong"]) == [I(category: "Armstrong", level: nil)], "strong inside a word is not a level")
    check(ContentAdvice.parse(["Injury detail"]) == [I(category: "Injury detail", level: nil)], "unknown kept as given")
    check(ContentAdvice.parse(["a", "b", "c", "d", "e", "f"]).count == 5, "at most five")
    check(ContentAdvice.parse(["", "  "]).isEmpty, "blank ignored")
    check(ContentAdvice.parse(["Strong"]) == [I(category: "Strong", level: nil)], "a level word alone has no level")
    check(ContentAdvice.board("IN") == "CBFC" && ContentAdvice.board("GB") == "BBFC" && ContentAdvice.board("US", code: "TV-MA") == "TV Parental Guidelines"
          && ContentAdvice.board("US", code: "R") == "MPA" && ContentAdvice.board("CA") == nil, "boards")
    var r = ContentRating(code: "TV-MA", country: "US", reasons: ["Strong violence"])
    check(r.board == "TV Parental Guidelines" && r.adviceSource == nil, "own board")
    r.reasonsCountry = "GB"
    check(r.adviceSource == "BBFC", "borrowed warnings name their board")
    // TMDB parsing marks borrowed reasons.
    let root: JSONObject = ["content_ratings": ["results": [
        ["iso_3166_1": "US", "rating": "TV-MA", "descriptors": [String]()],
        ["iso_3166_1": "GB", "rating": "15", "descriptors": ["Strong language"]],
    ]]]
    if let c = Tmdb.contentRating(root) {
        check(c.country == "US" || c.reasonsCountry == nil, "chosen rating")
        if c.country == "US" { check(c.reasonsCountry == "GB" && c.reasons == ["Strong language"], "borrowed from GB") }
    } else { check(false, "content rating parsed") }
}

/// Player gesture switches are kept when saved and loaded again; the streaming region travels in setup transfer.
func testGestureSettingsAndRegion() {
    var s = AppSettings()
    s.doubleTapSeek = false; s.swipeSeek = false; s.holdBoost = false; s.brightnessVolume = false
    s.pinchZoom = false; s.twoFingerPause = false; s.threeFingerSubtitles = false; s.swipeDown = .hide
    let f = FileManager.default.temporaryDirectory.appendingPathComponent("gestures-\(UUID().uuidString).json")
    s.save(f)
    let l = AppSettings.load(f)
    try? FileManager.default.removeItem(at: f)
    check(!l.doubleTapSeek && !l.swipeSeek && !l.holdBoost && !l.brightnessVolume, "gesture switches kept (1)")
    check(!l.pinchZoom && !l.twoFingerPause && !l.threeFingerSubtitles && l.swipeDown == .hide, "gesture switches kept (2)")
    var r = AppSettings(); r.watchRegion = "IN"
    var other = AppSettings()
    other.apply(portable: r.portable(base: [:]))
    check(other.watchRegion == "IN", "region carried in setup transfer")
}

/// Picture colour (same saved form as Android) and the live subtitle size.
func testColorAndLook() {
    let c = ColorAdjust(on: true, brightness: 10, contrast: -20, saturation: 50)
    check(ColorAdjust.decode(c.encoded) == c, "colour round trip")
    check(ColorAdjust.decode("1,90,-90,0") == ColorAdjust(on: true, brightness: 50, contrast: -50, saturation: 0), "colour clamped")
    check(ColorAdjust.decode("bad") == ColorAdjust() && ColorAdjust.decode(nil) == ColorAdjust(), "bad colour is off")
    check(!ColorAdjust(on: true).active && !ColorAdjust(on: false, brightness: 10).active && c.active, "active only on and changed")
    check(abs(c.vlcBrightness - 1.05) < 0.001 && abs(c.vlcContrast - 0.8) < 0.001 && abs(c.vlcSaturation - 1.7) < 0.001, "VLC values")
    check(c.summary == "B +10 · C -20 · S +50" && ColorAdjust().summary == "Off" && ColorAdjust(on: true).summary == "On · unchanged", "summary")
    check(SubSize.normal.liveScale == 1 && SubSize.huge.liveScale > SubSize.large.liveScale && SubSize.small.liveScale < 1, "live subtitle scale")
    var s = AppSettings(); s.color = c
    let f = FileManager.default.temporaryDirectory.appendingPathComponent("color-\(UUID().uuidString).json")
    s.save(f); let l = AppSettings.load(f); try? FileManager.default.removeItem(at: f)
    check(l.color == c, "colour saved with settings")
}

/// Chromecast: only plain web links without logins; content type from the file name.
func testCastRules() {
    let u = URL(string: "https://dl.example.com/a/Film.2023.1080p.mkv")!
    check(CastRules.check(u, headers: [:]) == .yes, "plain link casts")
    check(CastRules.check(u, headers: ["Authorization": "x"]) == .no("This stream needs a login the Chromecast can't send"), "login refused")
    check(CastRules.check(URL(fileURLWithPath: "/tmp/a.mp4"), headers: [:]) == .no("Files on this phone can't be cast"), "file refused")
    check(CastRules.check(u, headers: [:], localFile: true) == .no("Files on this phone can't be cast"), "picked file refused")
    check(CastRules.check(URL(string: "smb://nas/a.mkv")!, headers: [:]) == .no("Network-folder videos can't be cast"), "smb refused")
    check(CastRules.check(URL(string: "rtsp://x/a")!, headers: [:]) == .no("This video can't be cast"), "other schemes refused")
    check(CastRules.mimeType(u) == "video/x-matroska", "mkv type")
    check(CastRules.mimeType(URL(string: "https://x/live/index.m3u8?t=1")!) == "application/x-mpegURL", "hls type")
    check(CastRules.mimeType(URL(string: "https://x/a.MPD")!) == "application/dash+xml", "dash type")
    check(CastRules.mimeType(URL(string: "https://x/a.webm")!) == "video/webm", "webm type")
    check(CastRules.mimeType(URL(string: "https://x/play?id=3")!) == "video/mp4", "default type")
    check(CastRules.saveEveryMs == 15_000, "progress every 15 s")
}

/// Timeline previews: Jellyfin trickplay tiles, Plex BIF pictures, and the chapter at a moment.
func testTimelinePictures() {
    let item: JSONObject = ["Trickplay": ["src1": [
        "160": ["Width": 160, "Height": 90, "TileWidth": 10, "TileHeight": 10, "ThumbnailCount": 500, "Interval": 10000],
        "320": ["Width": 320, "Height": 180, "TileWidth": 10, "TileHeight": 10, "ThumbnailCount": 250, "Interval": 10000],
    ]]]
    guard let t = MarkerParsing.jellyfinTrickplay(item) else { check(false, "trickplay parsed"); return }
    check(t.width == 320 && t.mediaSourceId == "src1" && t.count == 250 && t.intervalMs == 10000 && t.perSheet == 100, "width nearest 320 chosen")
    check(MarkerParsing.jellyfinTrickplay(["Name": "x"]) == nil, "no trickplay")
    let a = t.locate(0)!, b = t.locate(125_000)!, c = t.locate(1_015_000)!, last = t.locate(99_999_999)!
    check(a.sheet == 0 && a.col == 0 && a.row == 0, "first picture")
    check(b.sheet == 0 && b.col == 2 && b.row == 1, "picture 12 is column 2, row 1")
    check(c.sheet == 1 && c.col == 1 && c.row == 0, "picture 101 is on the second sheet")
    check(last.sheet == 2 && last.col == 9 && last.row == 4, "past the end clamps to the last picture")
    check(Trickplay(mediaSourceId: "", width: 320, tileWidth: 10, tileHeight: 10, count: 0, intervalMs: 10000, thumbWidth: 0, thumbHeight: 0).locate(5) == nil, "no pictures")
    let r = t.tileRect(col: 2, row: 1, sheetWidth: 3200, sheetHeight: 1800)!
    check(r.x == 640 && r.y == 180 && r.w == 320 && r.h == 180, "tile rectangle")
    // The last sheet is often only partly filled, so shorter: tiles keep the server's picture size.
    let short = t.tileRect(col: 9, row: 4, sheetWidth: 3200, sheetHeight: 900)!
    check(short.y == 720 && short.h == 180, "short last sheet keeps the picture size")
    check(t.tileRect(col: 0, row: 5, sheetWidth: 3200, sheetHeight: 900) == nil, "row past a short sheet")
    check(t.tileRect(col: 10, row: 0, sheetWidth: 3200, sheetHeight: 1800) == nil, "column outside the sheet")
    // Sheets scaled differently from the stated picture size are divided by the grid instead.
    var odd = t; odd.thumbWidth = 640; odd.thumbHeight = 360
    let d = odd.tileRect(col: 1, row: 1, sheetWidth: 3200, sheetHeight: 1800)!
    check(d.x == 320 && d.y == 180 && d.w == 320, "grid division when the size doesn't fit")
    // BIF: magic, version, count 2, step 1000; index (0 -> 80), (5 -> 90), end marker -> 100.
    var bytes = [UInt8](repeating: 0, count: 100)
    let magic: [UInt8] = [0x89, 0x42, 0x49, 0x46, 0x0d, 0x0a, 0x1a, 0x0a]
    for (i, m) in magic.enumerated() { bytes[i] = m }
    func put(_ v: UInt32, _ at: Int) { for k in 0..<4 { bytes[at + k] = UInt8((v >> (8 * UInt32(k))) & 0xff) } }
    put(2, 12); put(1000, 16)
    put(0, 64); put(80, 68); put(5, 72); put(90, 76); put(0xFFFF_FFFF, 80); put(100, 84)
    let data = Data(bytes)
    guard let idx = MarkerParsing.bifIndex(data) else { check(false, "bif parsed"); return }
    check(idx.count == 3 && idx[1].ms == 5000 && idx[1].offset == 90 && idx[2].ms == Int64.max, "bif index")
    check(MarkerParsing.bifRange(idx, positionMs: 2000, size: data.count) == 80..<90, "first bif picture")
    check(MarkerParsing.bifRange(idx, positionMs: 7000, size: data.count) == 90..<100, "second bif picture")
    check(MarkerParsing.bifIndex(Data(repeating: 0, count: 100)) == nil, "not a bif file")
    // Markers with only pictures still count; the spec survives equality.
    let spec = ThumbnailSpec.bif(url: "https://plex/x", headers: [:])
    check(!ServerMarkers(thumbnails: spec).isEmpty && ServerMarkers().isEmpty, "pictures alone are worth keeping")
    var m = PlaybackMarkers(chapters: [Chapter(startMs: 0, title: "Opening"), Chapter(startMs: 60_000, title: "The heist")], durationMs: 3_600_000)
    m.chapters.append(Chapter(startMs: 120_000, title: ""))
    check(m.chapters.last(where: { $0.startMs <= 90_000 && !$0.title.isEmpty })?.title == "The heist", "chapter at a moment")
}

func testStartSteps() {
    // Each line is a real state: asking add-ons, opening the stream, opened but no picture; none once it shows.
    check(StartStep.now(finding: true, playerOpen: false, opened: false, picture: false, failed: false) == .looking, "looking while add-ons are asked")
    check(StartStep.now(finding: false, playerOpen: false, opened: false, picture: false, failed: false) == nil, "nothing when nothing starts")
    check(StartStep.now(finding: true, playerOpen: true, opened: false, picture: false, failed: false) == .connecting, "the player wins over finding")
    check(StartStep.now(finding: false, playerOpen: true, opened: true, picture: false, failed: false) == .rolling, "opened, no picture yet")
    check(StartStep.now(finding: false, playerOpen: true, opened: true, picture: true, failed: false) == nil, "gone with the picture")
    check(StartStep.now(finding: false, playerOpen: true, opened: false, picture: false, failed: true) == nil, "gone on a failure")
    check(StartStep.looking.text(.movie) == "Hunting for sources…", "looking text")
    check(StartStep.connecting.text(.episode) == "Got one · warming it up", "connecting text")
    check(StartStep.rolling.text(.movie) == "Here we go · rolling the movie", "film")
    check(StartStep.rolling.text(.episode) == "Here we go · starting the episode", "episode")
    check(StartStep.rolling.text(.video) == "Here we go", "anything else")
    check(StartStep.kind(type: .series, episode: true) == .episode && StartStep.kind(type: .movie, episode: false) == .movie
          && StartStep.kind(type: nil, episode: false) == .video && StartStep.kind(type: .series, episode: false) == .video, "kinds")
    // The rating first, then each warning 180 ms after the last; all at once with Reduce Motion.
    check(Stagger.delay(0, reduceMotion: false) == 0 && abs(Stagger.delay(3, reduceMotion: false) - 0.54) < 0.0001, "stagger steps")
    check(Stagger.delay(3, reduceMotion: true) == 0 && Stagger.delay(-1, reduceMotion: false) == 0, "reduce motion and bounds")
}

func testPeopleOrder() {
    typealias P = (name: String, role: String?, photo: Bool)
    // The Clayface page: cast characters named after film-set jobs must not jump ahead of people with photos.
    let cast: [P] = [("Liam", "Third Assistant Director", true), ("Lincoln", "Director of Photography", false),
                     ("Joseph", "First Assistant Director", true), ("Tom", "Matt Hagen", true)]
    let c = PeopleOrder.sorted(cast, crew: false, role: { $0.role }, hasPhoto: { $0.photo }).map(\.name)
    check(c == ["Liam", "Joseph", "Tom", "Lincoln"], "cast: photos first in TMDB order, no photo last")
    let crew: [P] = [("Watkins", "Director", true), ("Hardy", "Director of Photography", false),
                     ("Flanagan", "Screenplay", true), ("Amini", "Screenplay", true), ("Nolan", "Producer · Director", false)]
    let k = PeopleOrder.sorted(crew, crew: true, role: { $0.role }, hasPhoto: { $0.photo }).map(\.name)
    check(k == ["Watkins", "Flanagan", "Amini", "Hardy", "Nolan"], "crew: director first, photo-less last even a director")
    check(PeopleOrder.isDirector("Writer · Director") && !PeopleOrder.isDirector("Director of Photography")
          && !PeopleOrder.isDirector("Assistant Director") && !PeopleOrder.isDirector(nil), "exact Director job")
}
