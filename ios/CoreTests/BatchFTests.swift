import Foundation

/// A PortableHost that keeps capsules, for the backup / setup / sync round trips.
@MainActor
final class CapsuleHost: PortableHost {
    let secretStore: SecretStore = MemorySecretStore()
    let libraryData = LibraryData()
    let store: CapsuleStore
    init(dir: URL) { store = CapsuleStore(dir: dir) }
    func libraryChanged() {}
    func addonList() -> [(String, Bool)] { [] }
    func setAddons(_ wanted: [(String, Bool)], removeOthers: Bool) async {}
    func portableSettings() -> JSONObject { [:] }
    func applyPortableSettings(_ o: JSONObject) {}
    func portableCapsules() -> [JSONObject] { store.portable() }
    func mergeCapsules(_ list: [JSONObject]) -> Int { store.merge(list) }
}

/// Batch F: Memory Capsule and Cinema Museum.
@MainActor
func runBatchFTests() async {
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = TimeZone(identifier: "UTC")!
    func day(_ y: Int, _ m: Int, _ d: Int, _ h: Int = 20) -> Date { cal.date(from: DateComponents(year: y, month: m, day: d, hour: h))! }
    func ms(_ d: Date) -> Int64 { CapsuleMath.ms(d) }
    func title(_ id: String, _ name: String, _ type: TitleType = .movie, year: String? = nil) -> Title { Title(id: id, type: type, name: name, year: year) }
    func prog(_ key: String, _ t: Title, at: Date, finished: Bool = true, dur: Int64 = 6_000_000, pos: Int64 = 6_000_000) -> Progress {
        Progress(key: key, title: t, episodeLine: nil, positionMs: pos, durationMs: dur, finished: finished, updatedAt: at)
    }
    let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("batchF-\(UUID().uuidString)", isDirectory: true)
    defer { try? FileManager.default.removeItem(at: tmp) }

    // ---------- Android fixture ----------
    let android = """
    [{"key":"tt0816692","title":"Interstellar","type":"movie","year":"2014","poster":"https://images.metahub.space/poster/medium/tt0816692/img",
      "createdAt":1733700000000,"updatedAt":1733790000000,"watchedAt":1733690000000,"momentId":"5f0c-aa","momentMs":5025000,
      "line":"Do not go gentle into that good night.","lineMs":1234500,"feelings":["Moved","Amazed","Inspired"],"rating":10,
      "note":"Call Dad.","sealedUntil":null,"androidOnly":{"x":1},"color":"#fff"},
     {"key":"tt0903747","title":"Breaking Bad","type":"series","year":null,"poster":null,"createdAt":1700000000000,
      "updatedAt":1700000000000,"watchedAt":null,"momentId":null,"momentMs":null,"line":null,"lineMs":null,"feelings":[],
      "rating":null,"note":"Open this later","sealedUntil":4102444800000},
     {"title":"no key, skipped"},
     {"key":"tt1:2:3","title":"Episode key","type":"series","createdAt":5,"updatedAt":6,"feelings":["Tense","Tense","Joyful","Moved","Haunted"],"rating":11}]
    """
    let decoded = CapsuleMath.decode(data: Data(android.utf8))
    check(decoded.count == 3, "Android capsules decode, one without a key skipped (\(decoded.count))")
    let inter = decoded[0]
    check(inter.key == "tt0816692" && inter.title == "Interstellar" && inter.type == .movie && inter.year == "2014", "film fields")
    check(inter.createdAt == 1_733_700_000_000 && inter.updatedAt == 1_733_790_000_000 && inter.watchedAt == 1_733_690_000_000, "epoch ms times")
    check(inter.momentId == "5f0c-aa" && inter.momentMs == 5_025_000 && inter.lineMs == 1_234_500, "moment and line times")
    check(inter.line == "Do not go gentle into that good night." && inter.note == "Call Dad.", "line and note")
    check(inter.feelings == ["Moved", "Amazed", "Inspired"] && inter.rating == 10 && inter.sealedUntil == nil, "feelings, rating, no seal")
    check(decoded[1].type == .series && decoded[1].year == nil && decoded[1].poster == nil && decoded[1].rating == nil && decoded[1].sealedUntil == 4_102_444_800_000, "nulls read as nothing")
    check(decoded[1].isSealed(now: day(2026, 12, 9)) && !decoded[1].canEdit(now: day(2026, 12, 9)), "sealed until 2100")
    check(decoded[2].key == "tt1" && decoded[2].feelings == ["Tense", "Joyful", "Moved"] && decoded[2].rating == nil, "episode key → show key, three distinct feelings, bad rating dropped")

    // ---------- JSON out: identical field names, nulls written ----------
    let out = inter.json()
    let names: Set<String> = ["key", "title", "type", "year", "poster", "createdAt", "updatedAt", "watchedAt", "momentId", "momentMs",
                              "line", "lineMs", "feelings", "rating", "note", "sealedUntil"]
    check(Set(out.keys) == names, "exactly the shared field names \(Set(out.keys).symmetricDifference(names))")
    check(out["sealedUntil"] is NSNull && (out["createdAt"] as? Int64) == 1_733_700_000_000, "null and epoch ms written")
    let text = StableJSON.string([out])
    check(text.contains("\"sealedUntil\":null") && !text.contains("androidOnly"), "unknown fields not carried, null kept: \(text.prefix(60))")
    check(CapsuleMath.decode(data: Data(text.utf8)) == [inter], "round trip")

    // ---------- Rules ----------
    var c = MemoryCapsule(key: "tt9", title: "X", type: .movie, createdAt: 0, updatedAt: 0)
    check(!c.hasContent, "empty capsule can't be saved")
    c.line = "   "; check(!c.hasContent, "blank line isn't content")
    c.sealedUntil = ms(day(2030, 1, 1)); check(!c.hasContent, "a seal alone isn't content")
    c.rating = 7; check(c.hasContent, "a rating is content")
    c.note = String(repeating: "a", count: 1_200)
    check(c.cleaned().note?.count == MemoryCapsule.noteMax, "note cut to 1,000")
    check(MemoryCapsule.feelingChoices == ["Moved", "Thrilled", "Haunted", "Joyful", "Thoughtful", "Tense", "Comforted", "Heartbroken", "Amazed", "Inspired", "Unsettled", "Nostalgic"], "chip order")
    check(CapsuleMath.showKey("tt123:1:2") == "tt123" && CapsuleMath.showKey("tt123") == "tt123" && CapsuleMath.showKey("kitsu:44:1:3") == "kitsu:44", "show keys")
    check(CapsuleMath.showKey("kitsu:44") == "kitsu:44", "two-part id kept")

    // Seal
    let now = day(2026, 3, 10, 12)
    let year = CapsuleMath.aYearFromNow(now, calendar: cal)
    check(year == ms(day(2027, 3, 10, 12)), "a year from now")
    check(CapsuleMath.aYearFromNow(day(2028, 2, 29, 12), calendar: cal) == ms(day(2029, 2, 28, 12)), "29 Feb → 28 Feb")
    check(CapsuleMath.sealUntil(day: day(2026, 5, 1, 15), now: now, calendar: cal) == ms(day(2026, 5, 1, 0)), "picked date seals to its start")
    check(CapsuleMath.sealUntil(day: day(2026, 3, 10, 23), now: now, calendar: cal) == nil, "today doesn't seal")
    var sealed = c; sealed.sealedUntil = ms(day(2026, 3, 11, 0))
    check(sealed.isSealed(now: now) && !sealed.isSealed(now: day(2026, 3, 11, 0)), "opens on the date")
    let en = Locale(identifier: "en_US")
    check(CapsuleMath.sealedLine(sealed, calendar: cal, locale: en) == "Sealed until March 11, 2026", CapsuleMath.sealedLine(sealed, calendar: cal, locale: en))
    check(CapsuleMath.opensLine(sealed, calendar: cal, locale: en) == "This capsule opens on March 11, 2026.", "opens line")
    check(CapsuleMath.sealFootnote == "Sealing just hides it from you until the date; it isn't encrypted.", "footnote wording")

    // Finale and prompt
    let eps = [(season: 0, number: 1), (season: 1, number: 1), (season: 1, number: 2), (season: 2, number: 1), (season: 2, number: 3), (season: 2, number: 2)]
    check(CapsuleMath.isSeriesFinale(season: 2, episode: 3, episodes: eps), "last episode of latest season")
    check(!CapsuleMath.isSeriesFinale(season: 1, episode: 2, episodes: eps) && !CapsuleMath.isSeriesFinale(season: 2, episode: 2, episodes: eps), "not the finale")
    check(!CapsuleMath.isSeriesFinale(season: 0, episode: 1, episodes: eps), "specials don't count")
    check(CapsuleMath.shouldPrompt("tt5", capsules: [], dismissed: []), "prompt a new title")
    check(!CapsuleMath.shouldPrompt("tt5", capsules: [], dismissed: ["tt5"]), "never after Not now")
    check(!CapsuleMath.shouldPrompt("tt9", capsules: [c], dismissed: []), "never with a capsule")

    // ---------- Merge ----------
    let a1 = MemoryCapsule(key: "tt1", title: "A", type: .movie, createdAt: 1, updatedAt: 100, rating: 5)
    let a2 = MemoryCapsule(key: "tt1", title: "A", type: .movie, createdAt: 1, updatedAt: 200, rating: 9)
    let b1 = MemoryCapsule(key: "tt2", title: "B", type: .series, createdAt: 1, updatedAt: 150, note: "hi")
    var m = CapsuleMath.merge([a1], [a2, b1])
    check(m.changed == 2 && m.list.map(\.key) == ["tt1", "tt2"] && m.list[0].rating == 9, "newer wins, new arrives, newest first")
    m = CapsuleMath.merge([a2], [a1])
    check(m.changed == 0 && m.list[0].rating == 9, "older doesn't replace")
    var tie = a1; tie.rating = 1
    check(CapsuleMath.merge([a1], [tie]).list[0].rating == 5, "a tie keeps this device's")

    // ---------- Store ----------
    let store = CapsuleStore(dir: tmp.appendingPathComponent("s1"))
    var draft = MemoryCapsule(key: "tt7:1:1", title: "Show", type: .series, createdAt: 0, updatedAt: 0, feelings: ["Joyful"])
    let saved = store.save(draft, now: day(2026, 1, 1))
    check(saved?.key == "tt7" && saved?.createdAt == ms(day(2026, 1, 1)) && store.capsule("tt7:2:2")?.feelings == ["Joyful"], "saved under the show key")
    draft = saved!; draft.rating = 8; draft.sealedUntil = ms(day(2027, 1, 1))
    let edited = store.save(draft, now: day(2026, 2, 1))
    check(edited?.createdAt == ms(day(2026, 1, 1)) && edited?.updatedAt == ms(day(2026, 2, 1)), "edit keeps createdAt, moves updatedAt")
    draft.rating = 2
    check(store.save(draft, now: day(2026, 3, 1)) == nil && store.capsule("tt7")?.rating == 8, "a sealed capsule can't be edited")
    store.dismissPrompt("tt8:1:1"); store.hideOnThisDay("2026-03-01")
    let reopened = CapsuleStore(dir: tmp.appendingPathComponent("s1"))
    check(reopened.all.count == 1 && reopened.capsule("tt7")?.rating == 8 && reopened.dismissed == ["tt8"] && reopened.onThisDayHidden == "2026-03-01", "kept on disk")
    check(reopened.merge(CapsuleMath.encode([a2, b1])) == 2 && reopened.all.count == 3, "merge into the store")
    reopened.delete("tt7")
    check(CapsuleStore(dir: tmp.appendingPathComponent("s1")).capsule("tt7") == nil, "delete is allowed while sealed")
    let localText = (try? String(contentsOf: tmp.appendingPathComponent("s1/capsules.json"), encoding: .utf8)) ?? ""
    check(!localText.contains("capsulePromptsDismissed"), "dismissed prompts aren't in the capsules file")

    // ---------- Backups, setup transfer, sync ----------
    let hostA = CapsuleHost(dir: tmp.appendingPathComponent("a"))
    hostA.store.save(a2, now: Date(timeIntervalSince1970: 1_000))
    hostA.store.dismissPrompt("tt99")
    let sync = PortableBackup.exportSync(hostA)
    check((sync["capsules"] as? [JSONObject])?.first?.str("key") == "tt1", "sync body carries \"capsules\"")
    check(!StableJSON.string(sync).contains("capsulePromptsDismissed"), "dismissed prompts stay local")
    let hostB = CapsuleHost(dir: tmp.appendingPathComponent("b"))
    let (_, _, nCaps) = PortableBackup.mergeSync(hostB, StableJSON.parse(StableJSON.string(sync))!)
    check(nCaps == 1 && hostB.store.capsule("tt1")?.rating == 9, "sync brings capsules in")
    let full = PortableBackup.exportFull(hostA)
    let hostC = CapsuleHost(dir: tmp.appendingPathComponent("c"))
    let summary = (try? await PortableBackup.restore(hostC, full)) ?? ""
    check(summary.contains("1 memory capsule") && hostC.store.all.count == 1, "backup restore: \(summary)")
    let hostD = CapsuleHost(dir: tmp.appendingPathComponent("d"))
    _ = try? await SetupBundle.apply(hostD, SetupBundle.export(hostA))
    check(hostD.store.capsule("tt1") != nil, "setup transfer carries capsules")
    var androidBackup: JSONObject = ["app": "Dipash", "format": 1, "library": [], "history": []]
    androidBackup["capsules"] = (try? JSONSerialization.jsonObject(with: Data(android.utf8))) as? [Any]
    let hostE = CapsuleHost(dir: tmp.appendingPathComponent("e"))
    _ = try? await PortableBackup.restore(hostE, androidBackup)
    check(hostE.store.all.count == 3, "an Android backup's capsules restore (\(hostE.store.all.count))")
    check(FakeHost().portableCapsules().isEmpty, "hosts without capsules send an empty list")

    // ---------- Museum ----------
    let inception = title("tt1375666", "Inception"), heat = title("tt0113277", "Heat"), bb = title("tt0903747", "Breaking Bad", .series)
    let alien = title("tt0078748", "Alien"), coco = title("tt2380307", "Coco")
    let history = [
        prog("tt1375666", inception, at: day(2026, 3, 1)),
        prog("tt0113277", heat, at: day(2026, 7, 4), dur: 0, pos: 0),
        prog("tt0903747:1:1", bb, at: day(2026, 1, 5), dur: 3_000_000, pos: 3_000_000),
        prog("tt0903747:1:2", bb, at: day(2026, 1, 6), dur: 3_000_000, pos: 3_000_000),
        prog("tt0903747:5:16", bb, at: day(2025, 12, 9), dur: 3_600_000, pos: 3_600_000),
        prog("tt0078748", alien, at: day(2024, 12, 9)),
        prog("tt2380307", coco, at: day(2025, 12, 9, 9)),
        prog("tt9999999", title("tt9999999", "Unfinished"), at: day(2026, 2, 2), finished: false, pos: 1_800_000),
    ]
    let years = MuseumMath.years(history, calendar: cal)
    check(years.map(\.year) == [2026, 2025, 2024], "galleries newest year first \(years.map(\.year))")
    let y26 = years[0]
    check(y26.exhibits.map(\.id) == ["tt0113277", "tt1375666", "tt0903747"], "exhibits by finished date, one per series \(y26.exhibits.map(\.id))")
    check(y26.films == 2 && y26.series == 1, "counts")
    check(y26.watchedMs == 6_000_000 + 6_000_000 + 1_800_000 && y26.hours == 4, "hours from lengths and positions \(y26.watchedMs)")
    check(y26.stats == "2 films · 1 series · 4 hours", y26.stats)
    let unknownHours = MuseumMath.years([prog("tt1", title("tt1", "T"), at: day(2023, 1, 1), dur: 0, pos: 0)], calendar: cal)
    check(unknownHours.first?.stats == "1 film · 0 series", "hours left out when unknown: \(unknownHours.first?.stats ?? "")")
    check(MuseumMath.years([], calendar: cal).isEmpty, "empty museum")

    let otd = MuseumMath.onThisDay(history, now: day(2026, 12, 9, 8), calendar: cal)
    check(otd?.yearsAgo == 1 && otd?.exhibits.map(\.id) == ["tt0903747", "tt2380307"], "most recent earlier year, newest first \(otd?.exhibits.map(\.id) ?? [])")
    check(otd?.text == "A year ago today you watched Breaking Bad …and 1 more", otd?.text ?? "nil")
    let older = MuseumMath.onThisDay([history[5]], now: day(2027, 12, 9), calendar: cal)
    check(older?.text == "3 years ago today you watched Alien", older?.text ?? "nil")
    check(MuseumMath.onThisDay(history, now: day(2026, 3, 1), calendar: cal) == nil, "same year doesn't count")
    check(MuseumMath.onThisDay(history, now: day(2026, 12, 10), calendar: cal) == nil, "other days don't count")
    check(MuseumMath.dayKey(day(2026, 3, 1), calendar: cal) == "2026-03-01", "day key")

    let caps = [
        MemoryCapsule(key: "tt1375666", title: "Inception", type: .movie, createdAt: 1, updatedAt: 3, feelings: ["Amazed", "Thrilled"], rating: 9),
        MemoryCapsule(key: "tt0113277", title: "Heat", type: .movie, createdAt: 1, updatedAt: 2, feelings: ["Tense", "Thrilled"], rating: 9),
        MemoryCapsule(key: "tt0903747", title: "Breaking Bad", type: .series, createdAt: 1, updatedAt: 1, feelings: ["Haunted"], rating: 10, sealedUntil: ms(day(2030, 1, 1))),
        MemoryCapsule(key: "tt0078748", title: "Alien", type: .movie, createdAt: 1, updatedAt: 1, feelings: ["Haunted"], rating: 3),
    ]
    let yif = MuseumMath.yearInFilm(y26, capsules: caps, now: day(2026, 12, 9))
    check(yif.feelings == ["Thrilled", "Tense", "Amazed"], "favourite feelings, ties in chip order, sealed hidden \(yif.feelings)")
    check(yif.topRated.map(\.key) == ["tt1375666", "tt0113277"], "top rated, sealed hidden, other years out \(yif.topRated.map(\.key))")
    check(yif.firstFilm?.id == "tt1375666" && yif.lastFilm?.id == "tt0113277", "first and last film")
    let y24 = MuseumMath.yearInFilm(years[2], capsules: [], now: day(2026, 12, 9))
    check(y24.feelings.isEmpty && y24.topRated.isEmpty && y24.firstFilm?.id == "tt0078748" && y24.lastFilm == nil, "only lines with data")

    // Watched date and history for the ⋯ menu
    check(CapsuleMath.watchedAt("tt0903747", progress: history) == day(2026, 1, 6), "watched date: newest finished episode")
    check(CapsuleMath.hasHistory("tt9999999", progress: history) && !CapsuleMath.hasHistory("tt0000001", progress: history), "history decides the menu item")
}
