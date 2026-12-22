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
