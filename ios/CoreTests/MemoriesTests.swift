import Foundation

/// A PortableHost that keeps saved moments, for the backup / setup / sync round trips.
@MainActor
final class MomentHost: PortableHost {
    let secretStore: SecretStore = MemorySecretStore()
    let libraryData = LibraryData()
    let store: MomentStore
    var changed = 0
    init(dir: URL) { store = MomentStore(dir: dir) }
    func libraryChanged() {}
    func addonList() -> [(String, Bool)] { [] }
    func setAddons(_ wanted: [(String, Bool)], removeOthers: Bool) async {}
    func portableSettings() -> JSONObject { [:] }
    func applyPortableSettings(_ o: JSONObject) {}
    var momentStore: MomentStore? { store }
    func momentsChanged() { changed += 1 }
}

/// After 0.12.0, batch 1: Memories (Android 2.13.15 Memories 1–3). Sample data is made up.
@MainActor
func runMemoriesTests() async {
    let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("memories-\(UUID().uuidString)", isDirectory: true)
    defer { try? FileManager.default.removeItem(at: tmp) }
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = TimeZone(identifier: "UTC")!
    func at(_ y: Int, _ m: Int, _ d: Int, _ h: Int = 20, _ min: Int = 0) -> Int64 {
        Int64(cal.date(from: DateComponents(year: y, month: m, day: d, hour: h, minute: min))!.timeIntervalSince1970 * 1000)
    }
    let jpeg = Data([0xFF, 0xD8, 0xFF, 0xE0] + Array(repeating: UInt8(7), count: 60))
    let png = Data([0x89, 0x50, 0x4E, 0x47] + Array(repeating: UInt8(1), count: 60))

    // ---------- Moment: release and year ----------
    var m1 = Moment(key: "tt0816692", title: "Interstellar", uri: "https://debrid/secret-token/file.mkv", origin: "Torrentio",
                    positionMs: 5_025_000, durationMs: 10_140_000, note: "Docking", createdAt: at(2026, 3, 1), line: "No time for caution.")
    m1.release = "Interstellar.2014.2160p.UHD.BluRay.x265-GRP.mkv"
    m1.year = "2014"
    let back = Moment.from(m1.json())
    check(back?.release == m1.release && back?.year == "2014" && back?.line == m1.line, "moment: release and year round trip")
    let old = Moment.from(["id": "a-1", "key": "tt1", "positionMs": 5])
    check(old?.release == "" && old?.year == "" && old?.scene.isEmpty == true, "moment: an older moment loads without release and year")
    // Android's own JSON (keys as Moment.toJson writes them).
    let androidMoment = """
    {"id":"6f1d-22","key":"tt0903747:5:16","title":"Breaking Bad · S5 E16 · Felina","uri":"","origin":"Backup","positionMs":2400000,
     "durationMs":3300000,"note":"","createdAt":1766000000000,"line":"I did it for me.","release":"Breaking.Bad.S05E16.1080p.mkv",
     "year":"2008","scene":[{"ms":2398000,"text":"I did it for me."}],"newAndroidField":1}
    """
    let am = Moment.from(StableJSON.parse(androidMoment)!)
    check(am?.episode?.0 == 5 && am?.year == "2008" && am?.release.hasPrefix("Breaking") == true && am?.scene.count == 1, "moment: Android's moment reads")

    // ---------- Safe ids and picture paths ----------
    check(MomentStore.safeId("6f1d-22") && !MomentStore.safeId("../x") && !MomentStore.safeId("/x") && !MomentStore.safeId("") && !MomentStore.safeId(String(repeating: "a", count: 65)), "moments: safe ids")
    let s0 = MomentStore(dir: tmp.appendingPathComponent("s0"))
    for bad in ["../x", "/etc/passwd", "a/b", ".."] {
        let p = s0.picture(bad).standardizedFileURL
        check(p.deletingLastPathComponent().path == tmp.appendingPathComponent("s0").standardizedFileURL.path, "moments: picture stays in the folder for \(bad)")
    }
    check(MomentStore.isJpeg(jpeg) && !MomentStore.isJpeg(png) && !MomentStore.isJpeg(Data([0xFF])), "moments: only JPEG pictures")
    check(!MomentStore.isJpeg(Data([0xFF, 0xD8] + Array(repeating: UInt8(0), count: 1_000_001))), "moments: a picture over 1 MB isn't one of ours")

    // ---------- What a file carries ----------
    let hostA = MomentHost(dir: tmp.appendingPathComponent("a"))
    hostA.store.add(m1)
    try? jpeg.write(to: hostA.store.picture(m1.id))
    var local = Moment(key: "file:abc", title: "holiday.mkv", uri: "file:///private/holiday.mkv", origin: "File", positionMs: 3_000, createdAt: at(2026, 4, 1))
    local.note = "x"
    hostA.store.add(local)
    var m2 = Moment(key: "tt1375666", title: "Inception", positionMs: 600_000, createdAt: at(2026, 5, 1))
    m2.note = String(repeating: "n", count: 200)
    hostA.store.add(m2)
    try? png.write(to: hostA.store.picture(m2.id))
    check(PortableMemories.leftOut(hostA.store) == 1, "backup: the local file's moment is left out")
    check(PortableMemories.leftOutText(1) == "1 moment from your own files or playlists can't be included: their addresses can contain your keys.", "backup: left-out wording (one)")
    check(PortableMemories.leftOutText(2).hasPrefix("2 moments from your own files"), "backup: left-out wording (two)")
    check(PortableMemories.pictureBytes(hostA.store) == jpeg.count + png.count, "backup: picture bytes of the moments it carries")
    check(PortableMemories.size(53) == "1 KB" && PortableMemories.size(1_234_567) == "1.2 MB", "backup: size wording")
    let noPics = PortableBackup.exportFull(hostA)
    let list = noPics.objs("moments")
    check(list.count == 2 && list.allSatisfy { $0["picture"] == nil && $0["uri"] == nil && $0["origin"] == nil }, "backup: moments without pictures, link or add-on")
    check(list.first?.str("key") == "tt1375666" && list.last?.str("release") == m1.release && list.last?.str("year") == "2014", "backup: newest first, with release and year")
    check(!StableJSON.string(noPics).contains("secret-token") && !StableJSON.string(noPics).contains("holiday"), "backup: no stream link or local file in the file")
    let withPics = PortableBackup.exportFull(hostA, pictureBudget: .max)
    let pics = withPics.objs("moments")
    check(pics.last?.str("picture") == jpeg.base64EncodedString() && pics.first?["picture"] == nil, "backup: JPEG pictures go in, a PNG doesn't")
    let tight = PortableBackup.exportFull(hostA, pictureBudget: 10)
    check(tight.objs("moments").allSatisfy { $0["picture"] == nil }, "backup: a picture past the budget stays out")
    check(PortableBackup.exportSync(hostA)["moments"] == nil, "sync: moments never go in the sync file")
    let setup = SetupBundle.export(hostA)
    check(setup.objs("moments").last?.str("picture") != nil, "setup: moments come with their pictures (4 MB)")
    check(PortableMemories.setupPictures == 4 * 1024 * 1024, "setup: picture budget is 4 MB")
    check(PortableBackup.exportFull(MomentHost(dir: tmp.appendingPathComponent("empty")))["moments"] == nil, "backup: no moments, no key")

    // ---------- Restore merges ----------
    let hostB = MomentHost(dir: tmp.appendingPathComponent("b"))
    var mine = Moment(id: "keep-me", key: "tt0816692", title: "Interstellar", positionMs: 5_026_000, note: "my own note", createdAt: at(2026, 1, 1))
    mine.line = "kept"
    hostB.store.add(mine)
    let parsed = StableJSON.parse(StableJSON.string(withPics))!
    let summary = (try? await PortableBackup.restore(hostB, parsed)) ?? ""
    check(summary.contains("1 saved moment") && !summary.contains("1 saved moments"), "restore: summary says the moments \(summary)")
    check(hostB.store.all.count == 2, "restore: same title within two seconds is the same moment (\(hostB.store.all.count))")
    check(hostB.store.all.first { $0.id == "keep-me" }?.note == "my own note", "restore: the moment here is kept as it is")
    check((try? Data(contentsOf: hostB.store.picture("keep-me"))) == jpeg, "restore: it only gains the picture it lacked")
    let inc = hostB.store.all.first { $0.key == "tt1375666" }
    check(inc?.note.count == Moment.noteMax && inc?.uri == "" && inc?.origin == "Backup", "restore: note cut to 120, played again from its title")
    check(hostB.changed == 1, "restore: moments told")
    let again = (try? await PortableBackup.restore(hostB, parsed)) ?? ""
    check(hostB.store.all.count == 2 && !again.contains("saved moment"), "restore: twice adds nothing")
    let reopened = MomentStore(dir: tmp.appendingPathComponent("b"))
    check(reopened.all.count == 2 && reopened.all.first?.createdAt ?? 0 >= reopened.all.last?.createdAt ?? 0, "restore: kept on disk, newest first")
    // Broken entries, bad ids and damaged pictures.
    let hostC = MomentHost(dir: tmp.appendingPathComponent("c"))
    let crafted: JSONObject = ["app": "Dipash", "format": 1, "library": [], "history": [], "moments": [
        ["id": "../../evil", "key": "tt0111161", "title": "Shawshank", "positionMs": 1000, "createdAt": 5, "picture": jpeg.base64EncodedString()],
        ["id": "ok-1", "key": "tt0068646", "title": "The Godfather", "positionMs": 2000, "picture": "%%%not base64"],
        ["id": "ok-2", "key": "file:x", "title": "x.mkv", "positionMs": 3000],
        ["title": "broken"], "nonsense",
        ["id": "ok-3", "key": "tt0110912", "title": "Pulp Fiction", "positionMs": 4000, "picture": png.base64EncodedString()],
    ]]
    _ = try? await PortableBackup.restore(hostC, crafted)
    check(hostC.store.all.count == 3, "restore: broken and local entries skipped alone (\(hostC.store.all.count))")
    let evil = hostC.store.all.first { $0.key == "tt0111161" }
    check(evil.map { MomentStore.safeId($0.id) && $0.id != "../../evil" } == true, "restore: an unsafe id gets a fresh one")
    check(evil.map { FileManager.default.fileExists(atPath: hostC.store.picture($0.id).path) } == true, "restore: its picture is saved inside the folder")
    check(!FileManager.default.fileExists(atPath: tmp.appendingPathComponent("evil.jpg").path), "restore: nothing written outside")
    check(!FileManager.default.fileExists(atPath: hostC.store.picture("ok-3").path) && !FileManager.default.fileExists(atPath: hostC.store.picture("ok-1").path), "restore: damaged or PNG pictures skipped")
    // An older backup without moments restores as before.
    let hostD = MomentHost(dir: tmp.appendingPathComponent("d"))
    let plain = (try? await PortableBackup.restore(hostD, ["app": "Dipash", "format": 1, "library": [], "history": []])) ?? ""
    check(plain == "Restored 0 library titles, 0 watch-history entries" && hostD.changed == 0, "restore: older backup \(plain)")
    // Setup transfer.
    let hostE = MomentHost(dir: tmp.appendingPathComponent("e"))
    _ = try? await SetupBundle.apply(hostE, StableJSON.parse(StableJSON.string(setup))!)
    check(hostE.store.all.count == 2 && FileManager.default.fileExists(atPath: hostE.store.picture(m1.id).path), "setup: moments and pictures arrive")
    // A host without moments ignores them.
    check((try? await PortableBackup.restore(FakeHost(), parsed))?.contains("moment") == false, "restore: a host without moments ignores them")

    // ---------- Finishes ----------
    let lib = LibraryData()
    let inter = Title(id: "tt0816692", type: .movie, name: "Interstellar")
    let bb = Title(id: "tt0903747", type: .series, name: "Breaking Bad")
    let t0 = Date(timeIntervalSince1970: Double(at(2025, 12, 30)) / 1000)
    lib.record(key: "tt0816692", title: inter, episodeLine: nil, position: 600_000, duration: 10_140_000, now: t0)
    check(lib.finishes.isEmpty, "finishes: unfinished doesn't count")
    lib.record(key: "tt0816692", title: inter, episodeLine: nil, position: 10_140_000, duration: 10_140_000, now: t0.addingTimeInterval(9_000))
    check(lib.finishes.count == 1 && lib.finishes[0].minutes == 169 && lib.finishes[0].title == "Interstellar", "finishes: played to the end adds one")
    lib.record(key: "tt0816692", title: inter, episodeLine: nil, position: 10_140_000, duration: 10_140_000, now: t0.addingTimeInterval(9_100))
    check(lib.finishes.count == 1, "finishes: still finished adds nothing")
    // Started again in January, finished again: in both years.
    let jan = Date(timeIntervalSince1970: Double(at(2026, 1, 3)) / 1000)
    lib.record(key: "tt0816692", title: inter, episodeLine: nil, position: 60_000, duration: 10_140_000, now: jan)
    lib.record(key: "tt0816692", title: inter, episodeLine: nil, position: 10_100_000, duration: 10_140_000, now: jan.addingTimeInterval(9_000))
    check(lib.finishes.count == 2, "finishes: a rewatch finished again counts again")
    lib.record(key: "tt0903747:5:16", title: bb, episodeLine: "S5 E16 · Felina", position: 3_300_000, duration: 3_300_000, now: jan)
    check(lib.finishes.last?.title == "Breaking Bad · S5 E16 · Felina", "finishes: an episode's title")
    lib.setWatched(key: "tt0068646", title: Title(id: "tt0068646", type: .movie, name: "The Godfather"), episodeLine: nil, watched: true)
    check(lib.finishes.count == 3, "finishes: marking watched by hand never adds one")
    lib.record(key: "tt0110912", title: Title(id: "tt0110912", type: .movie, name: "Pulp Fiction"), episodeLine: nil, position: 9_000_000, duration: 9_240_000, now: jan, countsFinish: false)
    check(lib.finishes.count == 3, "finishes: another device's place doesn't count")
    lib.setWatched(key: "tt0903747:5:16", title: bb, episodeLine: nil, watched: false)
    check(lib.finishes.count == 2 && !lib.finishes.contains { $0.key == "tt0903747:5:16" }, "finishes: marking not watched forgets them")
    lib.forgetFinishes("tt0816692")
    check(lib.finishes.isEmpty, "finishes: removing from history forgets them")
    // Seeding from history once.
    let seeded = LibraryData()
    seeded.progress["tt1"] = Progress(key: "tt1", title: inter, episodeLine: nil, positionMs: 100, durationMs: 6_000_000, finished: true, updatedAt: t0)
    seeded.progress["tt2"] = Progress(key: "tt2", title: inter, episodeLine: nil, positionMs: 0, durationMs: 0, finished: true, updatedAt: t0)
    seeded.progress["tt3"] = Progress(key: "tt3", title: inter, episodeLine: nil, positionMs: 100, durationMs: 6_000_000, finished: false, updatedAt: t0)
    check(seeded.seedFinishesIfNeeded() && seeded.finishes.map(\.key) == ["tt1"] && !seeded.seedFinishesIfNeeded(), "finishes: seeded once from finished history with a running time")
    let enc = try! JSONEncoder().encode(seeded)
    let dec = try! JSONDecoder().decode(LibraryData.self, from: enc)
    check(dec.finishes == seeded.finishes && dec.finishesSeeded, "finishes: kept in library.json")
    let older = try! JSONDecoder().decode(LibraryData.self, from: Data("{\"watchlist\":[]}".utf8))
    check(older.finishes.isEmpty && !older.finishesSeeded, "finishes: an older library.json loads")

    // In files.
    let hostF = MomentHost(dir: tmp.appendingPathComponent("f"))
    hostF.libraryData.importFinishes([Finish(key: "tt0816692", at: at(2026, 2, 1), title: "Interstellar", minutes: 169),
                                      Finish(key: "file:x", at: at(2026, 2, 2), title: "x", minutes: 3)])
    let fs = PortableBackup.exportSync(hostF)
    check(fs.objs("finishes").count == 1 && fs.objs("finishes")[0].int("minutes") == 169 && fs.objs("finishes")[0].int64("at") == at(2026, 2, 1), "finishes: in the sync body, IMDb titles only")
    check(Set(fs.objs("finishes")[0].keys) == ["key", "at", "title", "minutes"], "finishes: Android's keys")
    check(PortableBackup.exportSync(MomentHost(dir: tmp.appendingPathComponent("g")))["finishes"] == nil, "finishes: none, no key (as Android)")
    let hostG = MomentHost(dir: tmp.appendingPathComponent("g2"))
    PortableBackup.mergeSync(hostG, StableJSON.parse(StableJSON.string(fs))!)
    PortableBackup.mergeSync(hostG, StableJSON.parse(StableJSON.string(fs))!)
    check(hostG.libraryData.finishes.count == 1, "finishes: merged without duplicates")
    let androidFile = """
    {"app":"Dipash","format":1,"library":[],"history":[],"finishes":[{"key":"tt0816692","at":1767225600000,"title":"Interstellar","minutes":169},
     {"key":"tt1","at":0,"title":"x","minutes":1},{"key":"link:abc","at":5,"title":"y","minutes":1},{"key":"tt2","at":7,"minutes":999999}]}
    """
    let fromAndroid = PortableMemories.readFinishes(StableJSON.parse(androidFile)!)
    check(fromAndroid.count == 2 && fromAndroid[1].minutes == 100_000 && fromAndroid[1].title == "tt2", "finishes: Android's file read, bad entries skipped")
    let olderFile: JSONObject = ["history": [
        ["key": "tt5", "title": "A", "positionMs": 0, "durationMs": 6_000_000, "finished": true, "updatedAt": at(2026, 1, 5)],
        ["key": "tt6", "title": "B", "positionMs": 0, "durationMs": 0, "finished": true, "updatedAt": at(2026, 1, 5)],
        ["key": "tt7", "title": "C", "positionMs": 10, "durationMs": 6_000_000, "finished": false, "updatedAt": at(2026, 1, 5)],
    ]]
    check(PortableMemories.readFinishes(olderFile).map(\.key) == ["tt5"], "finishes: an older file's finished history stands in")
    check(PortableMemories.readFinishes(["finishes": [], "history": olderFile["history"]!]).isEmpty, "finishes: an empty record isn't filled from history")

    // ---------- Your Year in Film ----------
    func fin(_ key: String, _ t: Int64, _ title: String, _ min: Int = 120) -> Finish { Finish(key: key, at: t, title: title, minutes: min) }
    var record = [
        fin("tt0000001", at(2026, 1, 3), "Alpha", 100),
        fin("tt0000002", at(2026, 2, 3), "Beta", 160),
        fin("tt0000003", at(2026, 3, 3), "Gamma", 0),
        fin("tt0000004", at(2026, 3, 9), "Delta", 90),
        fin("tt0000004", at(2026, 3, 20), "Delta", 90),           // a rewatch the same year: once
        fin("tt0000009:1:1", at(2026, 3, 21), "Show · S1 E1 · Pilot", 50),
        fin("tt0000009:1:2", at(2026, 3, 22), "Show · S1 E2 · Two", 50),
        fin("tt0000005", at(2026, 6, 1), "Epsilon", 110),
        fin("tt0000006", at(2026, 12, 31, 23, 30), "Zeta", 95),    // 23:30 on 31 December: this year
        fin("tt0000007", at(2027, 1, 1, 0, 30), "Eta", 95),        // 00:30 on 1 January: next year
        fin("tt0000001", at(2025, 12, 1), "Alpha", 100),           // last year too
        fin("file:x", at(2026, 4, 1), "x"),
    ]
    let all = YearCalc.fromFinishes(record)
    check(all.count == record.count - 1 && all.first { $0.key == "tt0000009:1:1" }?.episode == true && all.first { $0.key == "tt0000009:1:1" }?.name == "Show", "year: finishes read, files left out")
    check(YearCalc.years(all, cal) == [2027, 2026, 2025], "year: years newest first")
    check(YearCalc.yearOf(at(2026, 12, 31, 23, 30), cal) == 2026 && YearCalc.yearOf(at(2027, 1, 1, 0, 30), cal) == 2027, "year: edges at midnight in the time zone")
    var other = cal
    other.timeZone = TimeZone(secondsFromGMT: 3600)!
    check(YearCalc.yearOf(at(2026, 12, 31, 23, 30), other) == 2027, "year: the device's own time zone decides")
    let facts: [String: YearFacts] = [
        "tt0000001": YearFacts(name: "Alpha", genres: ["Drama", "Sci-Fi"], directors: [FactPerson(id: 1, name: "Dee Rector", photo: nil)],
                               cast: [FactPerson(id: 10, name: "Ann Actor", photo: "p"), FactPerson(id: nil, name: "No Id", photo: nil)], withPeople: true),
        "tt0000002": YearFacts(genres: ["Drama"], directors: [FactPerson(id: 1, name: "Dee Rector", photo: nil)],
                               cast: [FactPerson(id: 10, name: "Ann Actor", photo: "p"), FactPerson(id: nil, name: "No Id", photo: nil)], withPeople: true),
        "tt0000003": YearFacts(genres: ["Drama", "Drama"], runtimeMin: 130),
        "tt0000004": YearFacts(genres: ["Comedy"]),
        "tt0000009": YearFacts(genres: ["Crime"]),
    ]
    var mom = Moment(key: "tt0000002", title: "Beta", positionMs: 2_490_000, createdAt: at(2026, 2, 3))
    mom.note = "the note"
    let mom2 = Moment(key: "tt0000002", title: "Beta", positionMs: 10, createdAt: at(2025, 2, 3))
    let r = YearCalc.review(year: 2026, calendar: cal, all: all, library: [Title(id: "tt0000005", type: .movie, name: "Epsilon", year: "1999")],
                            favouriteIds: ["tt0000005", "tt9999999"], moments: [mom, mom2], facts: facts, oldest: at(2025, 12, 1), tmdb: true,
                            momentPicture: { $0 == mom.id ? "file:///pic.jpg" : nil })
    check(r.films == 6 && r.episodes == 2 && r.shows == 1 && r.titles == 7, "year: counts \(r.films) \(r.episodes) \(r.shows)")
    check(r.all.map(\.id) == ["tt0000001", "tt0000002", "tt0000003", "tt0000004", "tt0000009", "tt0000005", "tt0000006"], "year: titles in order of first finish")
    check(r.all.first { $0.id == "tt0000009" }?.type == .series && r.all.first { $0.id == "tt0000005" }?.year == "1999", "year: show type and library year")
    // 100 + 160 + 130 (runtime from facts) + 90 + 50 + 50 + 110 + 95 = 785 min → 13 h.
    check(r.hours == 13 && r.hoursFromRuntime, "year: hours estimated \(r.hours)")
    check(r.months == [1, 1, 4, 0, 0, 1, 0, 0, 0, 0, 0, 1] && r.busiest == 2 && r.showMonths, "year: months \(r.months)")
    check(r.first?.id == "tt0000001" && r.last?.id == "tt0000006" && r.showBookends, "year: bookends")
    check(r.longest?.id == "tt0000002" && r.longest?.minutes == 160 && r.showLongHaul, "year: the long haul")
    check(r.genres.first?.0 == "Drama" && r.genres.first?.1 == 3 && r.genres.map(\.0) == ["Drama", "Comedy", "Crime", "Sci-Fi"], "year: genres once per title \(r.genres)")
    check(r.hasDetails && r.showGenres, "year: details for most titles")
    check(YearText.genreLine(r) == "Mostly Drama, with room for others", "year: genre line")
    check(r.people.map(\.name) == ["Dee Rector", "Ann Actor"] && r.people[0].count == 2 && r.people[0].role == "Director" && r.showPeople, "year: people \(r.people)")
    check(r.favourites.map(\.id) == ["tt0000005"] && r.showFavourites, "year: favourites finished this year")
    check(r.moments.count == 1 && r.moments[0].words == "the note" && r.moments[0].time == "41:30" && r.moments[0].picture == "file:///pic.jpg", "year: this year's moments")
    check(r.cover == r.favourites.last?.backdrop, "year: cover is a favourite's backdrop")
    check(r.historySince == nil, "year: history from before the year says nothing")
    check(YearText.headline(r) == "Your 2026 at the pictures", "year: headline \(YearText.headline(r))")
    check(YearText.numbers(r).map { "\($0.0) \($0.1)" } == ["6 films", "2 episodes of 1 show", "13 hours, estimated"], "year: numbers \(YearText.numbers(r))")
    check(YearText.momentsTitle(1) == "The one moment you saved" && YearText.momentsTitle(3) == "Three moments you saved", "year: moments title")
    let noKey = YearCalc.review(year: 2026, calendar: cal, all: all, library: [], favouriteIds: [], moments: [], facts: facts, oldest: at(2026, 1, 3, 10), tmdb: false)
    check(noKey.people.isEmpty && noKey.peopleNeedKey && YearText.colophon(noKey, lookingUp: false).contains { $0.hasPrefix("With a TMDB key") }, "year: people need a key")
    check(noKey.historySince == "3 January 2026" && YearText.colophon(noKey, lookingUp: false)[0].contains("which starts on 3 January 2026"), "year: history starting in the year")
    check(noKey.cover == noKey.last?.backdrop, "year: cover falls back to the last title")
    // A short year and an empty one.
    let short = YearCalc.review(year: 2025, calendar: cal, all: all, library: [], favouriteIds: [], moments: [], facts: [:], oldest: nil, tmdb: true)
    check(short.small && short.titles == 1 && !short.showBookends && !short.showMonths && !short.hasDetails, "year: a short year")
    check(YearText.headline(short) == "One story, chosen well", "year: short headline")
    check(YearText.colophon(short, lookingUp: true).contains("Looking up genres…"), "year: looking up genres")
    let none = YearCalc.review(year: 2020, calendar: cal, all: all, library: [], favouriteIds: [], moments: [], facts: [:], oldest: nil, tmdb: true)
    check(none.empty && YearText.headline(none) == "A quiet year at the pictures" && YearText.numbers(none).isEmpty, "year: an empty year")
    // 6+ titles but no month with 2+: no busiest month.
    record = (1...6).map { fin("tt100000\($0)", at(2026, $0, 2), "T\($0)") }
    check(YearCalc.review(year: 2026, calendar: cal, all: YearCalc.fromFinishes(record), library: [], favouriteIds: [], moments: [], facts: [:], oldest: nil, tmdb: false).busiest == nil, "year: no busiest month without 2 in one")
    check(YearFacts.minutes("142 min") == 142 && YearFacts.minutes("2h 22min") == 142 && YearFacts.minutes("") == nil && YearFacts.minutes("N/A") == nil, "year: running times")
    let fj = YearFacts.from(facts["tt0000001"]!.json())
    check(fj == facts["tt0000001"]!, "year: facts round trip")

    // Facts store.
    let fstore = YearFactsStore(file: tmp.appendingPathComponent("year/facts.json"))
    let filled = await fstore.fill([(.movie, "tt0000001"), (.series, "tt0000009"), (.movie, "tt0000001")], withPeople: true,
                                   details: { _, id in id == "tt0000009" ? nil : YearFacts(name: "Alpha", genres: ["Drama"]) },
                                   people: { _ in ([FactPerson(id: 1, name: "D", photo: nil)], []) })
    check(filled["tt0000001"]?.withPeople == true && filled["tt0000001"]?.directors.count == 1 && filled["tt0000009"] == nil, "year: facts looked up, offline ones left")
    let fstore2 = YearFactsStore(file: tmp.appendingPathComponent("year/facts.json"))
    check(await fstore2.cached()["tt0000001"]?.genres == ["Drama"], "year: facts kept on the phone")
    check(YearFactsStore.missing([(.movie, "tt0000001"), (.movie, "tt2")], have: filled, withPeople: true).map(\.1) == ["tt2"], "year: only missing titles are looked up")
    check(YearFactsStore.missing([(.movie, "a")], have: ["a": YearFacts()], withPeople: true).count == 1 && YearFactsStore.missing([(.movie, "a")], have: ["a": YearFacts()], withPeople: false).isEmpty, "year: a film without people is asked again with a key")

    // Home card.
    let dec26 = Date(timeIntervalSince1970: Double(at(2026, 12, 25)) / 1000)
    let jan27 = Date(timeIntervalSince1970: Double(at(2027, 1, 10)) / 1000)
    let jun26 = Date(timeIntervalSince1970: Double(at(2026, 6, 10)) / 1000)
    let fins = [fin("tt0000001", at(2026, 3, 1), "A")]
    check(YearOffer.offered(dec26, cal) == 2026 && YearOffer.offered(jan27, cal) == 2026 && YearOffer.offered(jun26, cal) == nil, "year card: December and January")
    check(YearOffer.latest(jan27, cal) == 2026 && YearOffer.latest(jun26, cal) == 2026, "year card: Library opens the latest year")
    check(YearOffer.year(now: dec26, calendar: cal, finishes: fins, dismissed: []) == 2026, "year card: offered with a finish that year")
    check(YearOffer.year(now: dec26, calendar: cal, finishes: fins, dismissed: [2026]) == nil, "year card: Not now hides it for that year")
    check(YearOffer.year(now: Date(timeIntervalSince1970: Double(at(2027, 12, 2)) / 1000), calendar: cal, finishes: fins + [fin("tt2", at(2027, 5, 1), "B")], dismissed: [2026]) == 2027, "year card: the next December asks again")
    check(YearOffer.year(now: dec26, calendar: cal, finishes: [fin("file:x", at(2026, 3, 1), "x")], dismissed: []) == nil, "year card: nothing finished, no card")
    check(YearOffer.parse(YearOffer.encode([2026, 2025])) == [2025, 2026] && YearOffer.encode([2026, 2025]) == "2025,2026", "year card: Not now kept")

    // ---------- Moment cards ----------
    check(MomentCards.readable("Some.Film.2023.2160p.WEB-DL.mkv") == ("Some Film", "2023"), "card: readable file name \(MomentCards.readable("Some.Film.2023.2160p.WEB-DL.mkv"))")
    check(MomentCards.readable("/videos/films/[GRP] Other_Film (1999) 1080p.mp4") == ("Other Film", "1999"), "card: folders, brackets and year \(MomentCards.readable("/videos/films/[GRP] Other_Film (1999) 1080p.mp4"))")
    check(MomentCards.readable("Show.S01E02.720p.mkv") == ("Show", nil), "card: episode tags end the name")
    check(MomentCards.readable(".mkv").0 == "A moment", "card: nothing readable")
    var ep = Moment(key: "tt0903747:1:10", title: "Breaking Bad · S1 E10 · Something Spoilery", positionMs: 754_000)
    ep.line = "Say my name."
    ep.note = "wow"
    check(!MomentCards.wordsByDefault(ep, safeStory: true) && MomentCards.wordsByDefault(ep, safeStory: false) && MomentCards.wordsByDefault(m1, safeStory: true), "card: Safe Story Mode starts an episode's words off")
    let safe = MomentCards.data(ep, safeStory: true, withWords: false)
    check(safe.episode == "S1 E10" && safe.line == nil && safe.note == nil && safe.title == "Breaking Bad" && safe.time == "12:34", "card: Safe Story names only S1 E10 \(safe)")
    let open = MomentCards.data(ep, safeStory: false, withWords: true, knownYear: "2008")
    check(open.episode == "S1 E10 · Something Spoilery" && open.line == "Say my name." && open.note == "wow" && open.year == "2008", "card: words and episode name \(open)")
    let film = MomentCards.data(m1, safeStory: false, withWords: true, knownYear: "1999")
    check(film.year == "2014" && film.title == "Interstellar" && film.episode == nil, "card: the moment's own year first")
    check(!"\(film)".contains("GRP") && !"\(film)".contains("secret") && !"\(film)".contains("Torrentio"), "card: no release, link or add-on on a card")
    let own = MomentCards.data(Moment(key: "file:1", title: "Some.Film.2023.2160p.WEB-DL.mkv", positionMs: 4_000_000), safeStory: false, withWords: true)
    check(own.title == "Some Film" && own.year == "2023" && own.line == nil, "card: own file's title and year")
    check(MomentCards.detail(film, hasPicture: true) == "2014 · at 1:23:45" && MomentCards.detail(safe, hasPicture: false) == "S1 E10", "card: detail line")
    // ---------- Same file ----------
    let sameFile = AddonStream(addonName: "T", name: "4k", description: "x", url: "https://a", filename: "Interstellar.2014.2160p.UHD.BluRay.x265-GRP.mkv")
    check(MomentFile.release(sameFile) == sameFile.filename, "same file: the file name is the release")
    check(MomentFile.release(AddonStream(addonName: "T", description: "\n  Film.2014.1080p.WEB  \n💾 2 GB")) == "Film.2014.1080p.WEB", "same file: else the description's first line")
    check(MomentFile.same(sameFile, "interstellar 2014 2160p uhd bluray x265 grp mkv"), "same file: case and punctuation don't matter")
    check(!MomentFile.same(sameFile, "Interstellar.2014.1080p.mkv") && !MomentFile.same(AddonStream(addonName: "T", filename: "a.mkv"), "a.mkv"), "same file: another file, or too short a name")
    let groups = [AddonStreams(addonUrl: "u1", addonName: "A", loading: false, streams: [AddonStream(addonName: "A", filename: "Other.2014.mkv")]),
                  AddonStreams(addonUrl: "u2", addonName: "B", loading: false, streams: [sameFile])]
    check(MomentFile.find(groups, m1.release)?.filename == sameFile.filename && MomentFile.find(groups, "Nothing.Like.It.mkv") == nil, "same file: found among the add-ons")
    check(MomentCards.Shape.tall.pixels == (1080, 1920) && MomentCards.Shape.square.pixels == (1080, 1080), "card: file sizes")
}
