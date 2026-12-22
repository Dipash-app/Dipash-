import Foundation

/// After 0.12.0 (Android 2.13.12 and 2.13.13): Moment on the playing screen, swipe in the Journal, regex braces and
/// the saved Home. Sample data is made up.
func runAfter012Tests() {
    // ---------- Moment ----------
    check(Moment.savedNote(83_000) == "Moment saved · 1:23 · in Library", "moment: saved note \(Moment.savedNote(83_000))")
    check(Moment.savedNote(3_723_000) == "Moment saved · 1:02:03 · in Library", "moment: saved note over an hour")
    // No subtitle lines (none chosen, or the file couldn't be read): the moment is saved without words.
    let none = SceneText.momentWords([], positionMs: 50_000, shiftMs: 0)
    check(none.line.isEmpty && none.scene.isEmpty, "moment: no lines, no words")
    let cues = [Cue(startMs: 40_000, endMs: 42_000, text: "Before."), Cue(startMs: 49_000, endMs: 52_000, text: "{\\an8}<i>Now.</i>"),
                Cue(startMs: 55_000, endMs: 56_000, text: "After.")]
    let w = SceneText.momentWords(cues, positionMs: 50_000, shiftMs: 0)
    check(w.line == "Now." && w.scene.map(\.text) == ["Before.", "Now.", "After."], "moment: words \(w.line) \(w.scene)")
    // Subtitle timing moved 2 s later: the screen shows the file's 49 s line at 51 s, and the scene keeps screen times.
    let shifted = SceneText.momentWords(cues, positionMs: 51_500, shiftMs: 2_000)
    check(shifted.line == "Now." && shifted.scene.first?.ms == 42_000, "moment: shifted words \(shifted)")
    // A line that is only an override block has no words.
    check(SceneText.momentWords([Cue(startMs: 0, endMs: 9_000, text: "{\\an8}")], positionMs: 4_000, shiftMs: 0).line.isEmpty, "moment: empty line")
    check(CapsuleMath.noMoments.contains("Moment, under the timeline"), "moment: capsule hint points to Moment")

    // ---------- Swipe in the Journal ----------
    let order = Array(sequence(first: JournalStop.journal) { $0.step(forward: true) })
    check(order == JournalStop.allCases, "swipe: the order walks every stop \(order)")
    check(JournalStop.at(section: 2, collection: .library)?.step(forward: false) == .discover, "swipe: back from Library is Discover")
    check(JournalStop.at(section: 2, collection: .sources)?.step(forward: true) == .settings, "swipe: on from Sources is Settings")
    check(JournalStop.journal.step(forward: false) == nil && JournalStop.settings.step(forward: true) == nil, "swipe: nothing past the ends")
    check(JournalStop.at(section: 4, collection: .library) == nil, "swipe: unknown section")
    check(JournalStop.passport.section == 2 && JournalStop.passport.collection == .passport && JournalStop.settings.collection == nil, "swipe: stop to section and tab")
    check(JournalStop.allCases.allSatisfy { s in JournalStop.at(section: s.section, collection: s.collection ?? .library) == s || s.collection == nil },
          "swipe: stops round-trip")
    // Claiming: sideways only when clearly so; up and down stays the page's.
    check(JournalSwipe.claim(dx: 30, dy: 5, slop: 10) == .swipe, "swipe: clear sideways drag")
    check(JournalSwipe.claim(dx: 30, dy: 20, slop: 10) == .page, "swipe: diagonal is the page's")
    check(JournalSwipe.claim(dx: 6, dy: 40, slop: 10) == .page, "swipe: up and down is the page's")
    check(JournalSwipe.claim(dx: 8, dy: 1, slop: 10) == .undecided, "swipe: within the slop, undecided")
    check(JournalSwipe.claim(dx: -25, dy: 12, slop: 10) == .swipe, "swipe: a bit more than twice as wide")
    // Distance and fling.
    check(JournalSwipe.direction(dx: -72, vx: 0) == true, "swipe: 72 pt left goes forward")
    check(JournalSwipe.direction(dx: 80, vx: 0) == false, "swipe: right goes back")
    check(JournalSwipe.direction(dx: -40, vx: -200) == nil, "swipe: short slow drag stays")
    check(JournalSwipe.direction(dx: -50, vx: -900) == true, "swipe: a short fling changes")
    check(JournalSwipe.direction(dx: -50, vx: 900) == nil, "swipe: a fling the other way doesn't")
    check(JournalSwipe.direction(dx: -80, vx: 0, rtl: true) == false, "swipe: right-to-left layouts mirror")
    check(JournalSwipe.target(from: .discover, dx: -100, vx: 0) == .library, "swipe: Discover to Library")
    check(JournalSwipe.target(from: .journal, dx: 100, vx: 0) == nil, "swipe: nothing before the Journal")
    check(JournalSwipe.target(from: nil, dx: -100, vx: 0) == nil, "swipe: off when not on a section")
    // The edges are left to the system.
    check(JournalSwipe.inEdge(x: 10, width: 390) && JournalSwipe.inEdge(x: 380, width: 390), "swipe: edge strips")
    check(!JournalSwipe.inEdge(x: 30, width: 390) && !JournalSwipe.inEdge(x: 360, width: 390), "swipe: inside the strips")
    check(JournalSwipe.inEdge(x: 30, width: 390, left: 40), "swipe: a wider system strip wins")

    // ---------- Regex braces ----------
    check(RegexBraceCheck.problem(#"\{[^}]*}"#)?.hasPrefix("bare }") == true, "regex: the Android crash")
    check(RegexBraceCheck.problem(#"\{\\[^}]*}"#)?.hasPrefix("bare }") == true, "regex: its twin")
    check(RegexBraceCheck.problem("a{b")?.hasPrefix("bare {") == true, "regex: bare {")
    check(RegexBraceCheck.problem("a{2,b}")?.hasPrefix("bare {") == true, "regex: half a quantifier")
    for ok in [#"\{[^}]*\}"#, #"\{\\[^}]*\}"#, #"tt\d{7,9}"#, #"\p{M}"#, #"[^\p{L}\p{N}]+"#, "x{3}", "y{2,}", "[{}]", #"[^\]]*"#,
               #"\x{1F600}"#, #"\Q{}\E"#] {
        check(RegexBraceCheck.problem(ok) == nil, "regex: fine on ICU \(ok)")
    }
    // The checker agrees with ICU itself (NSRegularExpression on this machine).
    for p in [#"\{[^}]*}"#, "a{b", "a}"] { check((try? NSRegularExpression(pattern: p)) == nil, "regex: ICU refuses \(p)") }
    // Reading Swift literals.
    let sample = """
    let a = s.replacingOccurrences(of: "\\\\{[^}]*}", with: "", options: .regularExpression)
    let b = try! NSRegularExpression(pattern: #"tt\\d{5,}"#)
    private static let B = "(?<![a-z0-9])"
    let c = StreamInfo.has(t, "\\(B)(4k|uhd)" + B)
    // let d = NSRegularExpression(pattern: "{")
    let e = s.range(of: "{x}", options: .literal)
    let f = FrameParsing.groups(s, "^(\\\\d+)\\\\s*min")
    """
    let lits = RegexBraceCheck.literals(sample, file: "Sample.swift")
    check(lits.map(\.pattern) == [#"\{[^}]*}"#, #"tt\d{5,}"#, "X(4k|uhd)(?<![a-z0-9])", #"^(\d+)\s*min"#], "regex: reads literals \(lits.map(\.pattern))")
    check(lits.map(\.line) == [1, 2, 4, 7], "regex: lines \(lits.map(\.line))")
    // Every pattern in the app.
    let here = URL(fileURLWithPath: #filePath).resolvingSymlinksInPath().deletingLastPathComponent()
    let ios = here.deletingLastPathComponent()
    let found = RegexBraceCheck.scan([ios.appendingPathComponent("Dipash"), ios.appendingPathComponent("DipashTV")])
    check(found.count > 40, "regex: found the app's patterns (\(found.count)) under \(ios.path)")
    let bad = found.compactMap { f in RegexBraceCheck.problem(f.pattern).map { "\(f.file):\(f.line) \(f.pattern) (\($0))" } }
    check(bad.isEmpty, "regex: braces ICU rejects:\n" + bad.joined(separator: "\n"))
    let broken = found.filter { !$0.swiftRegex && (try? NSRegularExpression(pattern: $0.pattern)) == nil }.map { "\($0.file):\($0.line) \($0.pattern)" }
    check(broken.isEmpty, "regex: patterns NSRegularExpression refuses:\n" + broken.joined(separator: "\n"))

    // ---------- The saved Home ----------
    let dir = FileManager.default.temporaryDirectory.appendingPathComponent("feeds-\(UUID().uuidString)", isDirectory: true)
    defer { try? FileManager.default.removeItem(at: dir) }
    var clock: Int64 = 1_700_000_000_000
    var cache = HomeFeedCache(file: dir.appendingPathComponent("home/feeds.json"))
    cache.now = { clock }
    check(cache.read() == nil, "feeds: nothing saved yet")
    func film(_ i: Int) -> Title {
        Title(id: "tt00000\(i)", type: .movie, name: "Film \(i)", poster: "https://p/\(i)", background: "https://b/\(i)", year: "2020",
              rating: 7.1, genres: ["Drama", "Crime", "War", "History", "Music"], overview: String(repeating: "a", count: 500))
    }
    cache.write(HomeFeedCache.Feeds())
    check(!FileManager.default.fileExists(atPath: cache.file.path), "feeds: an empty Home isn't kept")
    let feeds = HomeFeedCache.Feeds(featured: [film(1)], pick: film(2), movies: (0..<70).map(film), series: [], newThisYear: [film(3)], topRated: [film(4)])
    cache.write(feeds)
    let back = cache.read()
    check(back?.featured.map(\.id) == ["tt000001"] && back?.pick?.id == "tt000002" && back?.newThisYear.count == 1 && back?.topRated.count == 1, "feeds: read back")
    check(back?.movies.count == HomeFeedCache.maxPerRow, "feeds: rows trimmed to 50 (\(back?.movies.count ?? -1))")
    check(back?.featured.first?.genres.count == 4 && back?.featured.first?.overview?.count == 320, "feeds: catalogue data trimmed")
    check(back?.featured.first?.poster == "https://p/1" && back?.featured.first?.rating == 7.1, "feeds: cards keep their artwork and score")
    clock += 13 * 86_400_000
    check(cache.read() != nil, "feeds: 13 days old still shows")
    clock += 2 * 86_400_000
    check(cache.read() == nil && !FileManager.default.fileExists(atPath: cache.file.path), "feeds: older than 14 days is thrown away")
    cache.write(feeds)
    clock -= 60_000
    check(cache.read() == nil, "feeds: a copy from the future is thrown away")
    try? Data("not json".utf8).write(to: cache.file)
    check(cache.read() == nil && !FileManager.default.fileExists(atPath: cache.file.path), "feeds: a bad copy is thrown away")
}

/// Android 2.13.13 owner bug: "Wrong results, infact it played wrong file only" (Sorcerer's Stone, 2001, listed and
/// played for Chamber of Secrets, 2002). Same cases as Android's WrongFilmTest.
func runWrongFilmTests() {
    func s(_ file: String?, _ desc: String? = nil) -> AddonStream { AddonStream(addonName: "Comet", name: "Comet | TB", description: desc, infoHash: "abc", filename: file) }
    typealias E = StreamMatch.Expected
    let chamber = E(name: "Harry Potter and the Chamber of Secrets", year: 2002, imdbId: "tt0295297", movie: true)
    let sorcererFile = "Harry Potter and the Sorcerer's Stone (2001) 1080p AMZN WEB-DL x264 Dual Audio [English DDP 5.1 + Hindi DDP 2.0] MSubs-THOR.mkv"
    check(StreamMatch.mismatch(s(sorcererFile), chamber) != nil, "the screenshot's Sorcerer's Stone file is marked for Chamber of Secrets")
    check(StreamMatch.mismatch(s(nil, "Harry Potter Collection\n📄 \(sorcererFile)\n💾 12.2 GB"), chamber) != nil, "also when the name is in the description")
    check(StreamMatch.mismatch(s(sorcererFile.replacingOccurrences(of: "Sorcerer's Stone (2001)", with: "Chamber of Secrets (2002)")), chamber) == nil, "the right file passes")

    let potter: [(E, String)] = [
        (E(name: "Harry Potter and the Sorcerer's Stone", year: 2001, imdbId: nil, movie: true), "Harry.Potter.and.the.Sorcerers.Stone.2001.1080p.BluRay.x264.mkv"),
        (E(name: "Harry Potter and the Chamber of Secrets", year: 2002, imdbId: nil, movie: true), "Harry.Potter.and.the.Chamber.of.Secrets.2002.1080p.BluRay.x264.mkv"),
        (E(name: "Harry Potter and the Prisoner of Azkaban", year: 2004, imdbId: nil, movie: true), "Harry Potter and the Prisoner of Azkaban (2004) 1080p WEB-DL.mkv"),
        (E(name: "Harry Potter and the Goblet of Fire", year: 2005, imdbId: nil, movie: true), "Harry.Potter.and.the.Goblet.of.Fire.2005.2160p.UHD.mkv"),
        (E(name: "Harry Potter and the Order of the Phoenix", year: 2007, imdbId: nil, movie: true), "Harry.Potter.and.the.Order.of.the.Phoenix.2007.1080p.mkv"),
        (E(name: "Harry Potter and the Half-Blood Prince", year: 2009, imdbId: nil, movie: true), "Harry.Potter.and.the.Half-Blood.Prince.2009.1080p.mkv"),
        (E(name: "Harry Potter and the Deathly Hallows: Part 1", year: 2010, imdbId: nil, movie: true), "Harry.Potter.and.the.Deathly.Hallows.Part.1.2010.1080p.mkv"),
        (E(name: "Harry Potter and the Deathly Hallows: Part 2", year: 2011, imdbId: nil, movie: true), "Harry.Potter.and.the.Deathly.Hallows.Part.2.2011.1080p.mkv"),
    ]
    let rings: [(E, String)] = [
        (E(name: "The Lord of the Rings: The Fellowship of the Ring", year: 2001, imdbId: nil, movie: true), "The.Lord.of.the.Rings.The.Fellowship.of.the.Ring.2001.EXTENDED.1080p.BluRay.x264.mkv"),
        (E(name: "The Lord of the Rings: The Two Towers", year: 2002, imdbId: nil, movie: true), "The Lord of the Rings - The Two Towers (2002) 2160p UHD.mkv"),
        (E(name: "The Lord of the Rings: The Return of the King", year: 2003, imdbId: nil, movie: true), "The.Lord.Of.The.Rings.The.Return.Of.The.King.2003.1080p.mkv"),
    ]
    var wrongs = 0
    for series in [potter, rings] {
        for (i, want) in series.enumerated() {
            for (j, file) in series.enumerated() {
                let noYear = file.1.replacingOccurrences(of: "[ .(]*(19|20)[0-9]{2}\\)?", with: "", options: .regularExpression)
                for name in [file.1, noYear] {
                    let m = StreamMatch.mismatch(s(name), want.0)
                    if (i == j) != (m == nil) { wrongs += 1; print("  wrong: \(name) for \(want.0.name): \(m ?? "accepted")") }
                }
            }
        }
    }
    check(wrongs == 0, "no Harry Potter or Lord of the Rings film accepts another (with and without years)")

    let sorcerer = potter[0].0
    let fine: [(String, E)] = [
        ("Harry.Potter.and.the.Philosophers.Stone.2001.1080p.BluRay.mkv", sorcerer),
        ("Harry Potter and the Philosopher's Stone 1080p BluRay.mkv", sorcerer),
        ("Harry.Potter.2.2002.1080p.mkv", chamber),
        ("Harry Potter 2 Chamber of Secrets 1080p.mkv", chamber),
        ("Harry Potter 7 Part 2 Deathly Hallows 2011 1080p.mkv", potter[7].0),
        ("Harry.Potter.and.the.Chamber.of.Secrets.2003.1080p.mkv", chamber),
        ("Harry.Potter.Complete.Collection.2001-2011.1080p.mkv", chamber),
        ("Harry Potter 1-8 Collection 1080p.mkv", potter[7].0),
        ("2001.A.Space.Odyssey.1968.2160p.UHD.mkv", E(name: "2001: A Space Odyssey", year: 1968, imdbId: nil, movie: true)),
        ("Apollo.13.1995.1080p.mkv", E(name: "Apollo 13", year: 1995, imdbId: nil, movie: true)),
        ("Toy.Story.3.2010.1080p.mkv", E(name: "Toy Story 3", year: 2010, imdbId: nil, movie: true)),
        ("Oceans.8.2018.1080p.mkv", E(name: "Ocean's 8", year: 2018, imdbId: nil, movie: true)),
        ("Malcolm.X.1992.1080p.x264.mkv", E(name: "Malcolm X", year: 1992, imdbId: nil, movie: true)),
        ("V.for.Vendetta.2005.1080p.mkv", E(name: "V for Vendetta", year: 2005, imdbId: nil, movie: true)),
        ("Blade.Runner.2049.2017.2160p.mkv", E(name: "Blade Runner 2049", year: 2017, imdbId: nil, movie: true)),
    ]
    for (f, e) in fine { check(StreamMatch.mismatch(s(f), e) == nil, "no false alarm: \(f)") }
    check(StreamMatch.mismatch(s(nil, "Harry Potter Complete Collection 2001-2011 1080p BluRay\n💾 98 GB"), chamber) == nil, "a collection with no file name")
    check(StreamMatch.mismatch(s("Kill.Bill.Vol.2.2004.1080p.mkv"), E(name: "Kill Bill: Vol. 1", year: 2003, imdbId: nil, movie: true)) != nil, "another volume a year apart")

    // One-tap Play never plays only wrong films; files under another name still can be.
    let wrong = [AddonStreams(addonUrl: "c", addonName: "Comet", loading: false, streams: [s("Harry.Potter.and.the.Sorcerers.Stone.2001.1080p.mkv")])]
    check(StreamMatch.screen(wrong, chamber).allSatisfy { $0.streams.isEmpty } && StreamMatch.onlyOtherTitles(wrong, chamber), "only wrong films: nothing to play")
    check(StreamList.whyNothing(wrong, debridConnected: true, match: chamber)?.hasPrefix("Every file found looks like another title") == true, "and the list says why")
    let renamed = [AddonStreams(addonUrl: "c", addonName: "Comet", loading: false, streams: [s("Sen.to.Chihiro.no.Kamikakushi.mkv")])]
    check(StreamMatch.screen(renamed, E(name: "Spirited Away", year: 2001, imdbId: nil, movie: true)).flatMap { $0.streams }.count == 1, "a foreign file name is still kept when it is all there is")

    // A collection torrent without a file index plays the right film.
    let pack = [
        DebridFile(id: 0, path: "Harry Potter Collection/1. Harry Potter and the Sorcerer's Stone (2001).mkv", bytes: 12_000),
        DebridFile(id: 1, path: "Harry Potter Collection/2. Harry Potter and the Chamber of Secrets (2002).mkv", bytes: 11_000),
        DebridFile(id: 2, path: "Harry Potter Collection/7. Harry Potter and the Deathly Hallows Part 1 (2010).mkv", bytes: 10_000),
        DebridFile(id: 3, path: "Harry Potter Collection/8. Harry Potter and the Deathly Hallows Part 2 (2011).mkv", bytes: 13_000),
        DebridFile(id: 4, path: "Harry Potter Collection/Extras/sample.mkv", bytes: 50),
    ]
    check(DebridFiles.pick(pack, fileIdx: nil, filename: nil, episode: nil, want: chamber, idForIndex: { $0 })?.id == 1, "pack: Chamber of Secrets, not the largest file")
    check(DebridFiles.pick(pack, fileIdx: nil, filename: nil, episode: nil, want: potter[6].0, idForIndex: { $0 })?.id == 2, "pack: Deathly Hallows Part 1")
    check(DebridFiles.pick(pack, fileIdx: nil, filename: nil, episode: nil, want: potter[7].0, idForIndex: { $0 })?.id == 3, "pack: Deathly Hallows Part 2")
    check(DebridFiles.pick(pack, fileIdx: 1, filename: nil, episode: nil, want: chamber, idForIndex: { $0 })?.id == 1, "pack: the add-on's file index")
    check(DebridFiles.pick(pack.filter { $0.id == 0 || $0.id == 3 }, fileIdx: nil, filename: nil, episode: nil, want: chamber, idForIndex: { $0 }) == nil, "pack without the film: nothing, not another film")
    check(DebridFiles.pick(pack, fileIdx: nil, filename: nil, episode: nil, idForIndex: { $0 })?.id == 3, "no film given: the largest, as before")

    // The key window's real names.
    let loki = "8. Harry Potter and the Deathly Hallows Part 2 2011 720p BluRay Hindi English - LOKI - M2Tv.mkv"
    let french = "Harry.Potter.Et.Les.Reliques.De.la.Mort.2eme.Partie.2011.MULTI.1080p.BluRay.HDLight.AC3.x264-gismo65.mkv"
    let fgt = "Harry.Potter.And.The.Chamber.of.Secrets.2002.PROPER.2160p.BluRay.REMUX.HEVC.DTS-X.7.1-FGT.mkv"
    let tasted = "Harry Potter And The Chamber of Secrets 2002 2160p BluRay REMUX HEVC DTS-X 7 1-TASTED mkv"
    check(StreamMatch.mismatch(s(loki), potter[7].0) == nil && StreamMatch.mismatch(s(loki), potter[6].0) != nil, "LOKI: Part 2, not Part 1")
    check(StreamMatch.mismatch(s(french), potter[7].0) == nil && StreamMatch.mismatch(s(french), chamber) != nil, "the French Part 2")
    check(StreamMatch.mismatch(s(fgt), chamber) == nil && StreamMatch.mismatch(s(tasted), chamber) == nil, "FGT and TASTED are Chamber of Secrets")
    check(StreamMatch.mismatch(s(fgt), sorcerer) != nil && StreamMatch.mismatch(s(tasted), sorcerer) != nil, "and not Sorcerer's Stone")
    check(StreamInfo.parse(name: "Comet | TB", description: "\(french)\n🇩🇪 💾 9 GB").languageLabel == "Multi audio", "a MULTI file with one flag reads Multi audio")

    // Only large right files: nothing plays, and the list says why.
    func big(_ file: String, _ gb: String) -> AddonStream { AddonStream(addonName: "Comet", name: "Comet | TB ⚡", description: "📄 \(file)\n💾 \(gb) GB", url: "https://tb/\(gb)", filename: file) }
    let largeOnly = [AddonStreams(addonUrl: "c", addonName: "Comet", loading: false, streams: [
        big(fgt, "73.5"), big("Harry Potter and the Chamber of Secrets 2002 2160p UHD BluRay REMUX.mkv", "84.5"),
        big("Harry Potter and the Chamber of Secrets (2002) 2160p WEB-DL x265.mkv", "11.6"),
        big("Harry.Potter.and.the.Sorcerers.Stone.2001.1080p.BluRay.x264.mkv", "8.2"),
    ])]
    let prefs = StreamPicker.Prefs()
    check(StreamPicker.best(StreamMatch.screen(largeOnly, chamber), cached: nil, debridConnected: true, torrentService: "TB", prefs: prefs, like: nil) == nil, "only large right files: nothing plays")
    check(StreamList.whyNothing(largeOnly, debridConnected: true, match: chamber, prefs: prefs) == "Only large files found for this film (over 10 GB, 4K or REMUX), so nothing played. Pick one below.", "and the list says why")
}
