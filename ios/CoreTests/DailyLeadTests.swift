import Foundation

/// The Daily Edition's lead (the banner's first slide): one per calendar day, a different one the next. Same cases as
/// Android's DailyLeadTest (2.13.20). HomeModel itself is SwiftUI, so `SimHome` below makes the same calls in the same
/// order as HomeModel.loadOnce / turnTheDay / resumed, with the saved copy and the leads in real files.
func runDailyLeadTests() {
    let dir = FileManager.default.temporaryDirectory.appendingPathComponent("leads-\(UUID().uuidString)", isDirectory: true)
    defer { try? FileManager.default.removeItem(at: dir) }

    func t(_ id: String, _ type: TitleType = .movie, art: Bool = true) -> Title {
        Title(id: id, type: type, name: "Title \(id)", poster: "https://img/poster/\(id)", background: art ? "https://img/bg/\(id)" : nil, year: "2020")
    }
    func list(_ prefix: String, _ n: Int, _ type: TitleType = .movie) -> [Title] { (1...n).map { t("tt\(prefix)\($0)", type) } }

    /// Home as HomeModel runs it: one launch (or refresh) at a time, with the saved copy and the leads on disk.
    final class SimHome {
        let cache: HomeFeedCache
        let store: DailyLeadStore
        var edition: DailyEdition
        var shown = HomeFeedCache.Feeds()
        var finished = Set<String>()
        var tonight: String?
        init(_ dir: URL) {
            cache = HomeFeedCache(file: dir.appendingPathComponent("home/feeds.json"))
            store = DailyLeadStore(file: dir.appendingPathComponent("home/leads.json"))
            edition = DailyEdition(history: store.read())
        }
        private var exclude: Set<String> { finished.union(tonight.map { [$0] } ?? []) }
        private func keep() { store.write(edition.history) }

        /// A new launch: the saved copy drawn first (returned: its lead), then fresh rows when `online`.
        @discardableResult
        func launch(today: Int, movies: [Title], series: [Title], online: Bool = true) -> String? {
            edition = DailyEdition(history: store.read())
            shown = HomeFeedCache.Feeds()
            if let saved = cache.read() {
                var f = saved
                f.featured = saved.featured.filter { !exclude.contains($0.id) }
                shown = edition.edition(f, madeFor: saved.day, day: today, exclude: exclude)
                keep()
            }
            let drawn = shown.featured.first?.id
            if online { fresh(today: today, movies: movies, series: series) }
            return drawn
        }

        /// Fresh rows land (HomeModel.cinemetaHero → withLead), then the page is saved with its day.
        func fresh(today: Int, movies: [Title], series: [Title]) {
            let picks = HeroPicker.pick(movies: movies, series: series, exclude: exclude, day: today, seed: UInt64.random(in: 1...UInt64.max))
            let hero = edition.banner(picks, shown: shown.featured.first, shownDay: shown.hasRows ? shown.day : nil,
                                      more: movies + series, day: today, finished: finished, exclude: tonight.map { [$0] } ?? [])
            keep()
            let ids = Set(hero.map(\.id))
            shown = HomeFeedCache.Feeds(featured: hero, movies: movies.filter { !ids.contains($0.id) },
                                        series: series.filter { !ids.contains($0.id) }, day: today)
            cache.write(shown)
        }

        /// Back in front (HomeModel.resumed): on another day the page turns at once, then rows load again if online.
        func resumed(today: Int, movies: [Title], series: [Title], online: Bool) {
            guard let d = shown.day, d != today, shown.hasRows else { return }
            shown = edition.edition(shown, madeFor: d, day: today, exclude: exclude)
            keep()
            if online { fresh(today: today, movies: movies, series: series) }
        }

        var lead: String? { shown.featured.first?.id }
    }

    func fresh(_ name: String) -> URL {
        let d = dir.appendingPathComponent(name, isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }

    let day0 = DailyLead.days(year: 2026, month: 12, day: 29)
    let popularM = list("m", 30)
    let popularS = list("s", 15, .series)

    // ---------- the owner's report: the same film led every day ----------
    do {
        let a = t("ttA")
        let movies = [a] + list("m", 12)
        let series = list("s", 4, .series)
        let home = SimHome(fresh("yesterday"))
        let savedBanner = [a] + list("m", 6)
        home.cache.write(HomeFeedCache.Feeds(featured: savedBanner, movies: movies, day: day0 - 1))
        let drawn = home.launch(today: day0, movies: movies, series: series, online: false)
        check(drawn != nil && drawn != "ttA", "daily lead: yesterday's saved copy is drawn with a new lead (\(drawn ?? "nil"))")
        home.fresh(today: day0, movies: movies, series: series)
        check(home.lead == drawn, "daily lead: fresh rows (which hold A) don't bring A back, and nothing is swapped (\(home.lead ?? "nil"))")
        // The code before this change drew the saved banner as it was and kept its first slide over fresh picks.
        let picks = HeroPicker.pick(movies: movies, series: series, exclude: [], day: day0, seed: 7)
        check(HeroLogic.keepFirst(savedBanner.first, picks, finished: []).first?.id == "ttA",
              "daily lead: the old logic (saved banner kept first) leads with A again, so this case failed before")
    }

    // ---------- the same day keeps its lead across reloads ----------
    do {
        let home = SimHome(fresh("sameday"))
        home.launch(today: day0, movies: popularM, series: popularS)
        let first = home.lead
        check(first != nil, "daily lead: a first launch with no saved copy gets a lead")
        check(DailyLead.of(home.store.read(), day: day0) == first, "daily lead: the first fresh pick is the day's lead, kept on the device")
        for i in 0..<3 {
            let drawn = home.launch(today: day0, movies: popularM, series: popularS)
            check(drawn == first, "daily lead: reload \(i): the saved copy keeps the day's lead")
            check(home.lead == first, "daily lead: reload \(i): fresh rows keep it too")
            home.fresh(today: day0, movies: popularM.reversed(), series: popularS)
            check(home.lead == first, "daily lead: reload \(i): a refresh keeps it")
        }
        // The saved copy gone (the system cleared Caches): the day's lead comes back from the leads file.
        home.cache.drop()
        home.launch(today: day0, movies: popularM, series: popularS)
        check(home.lead == first, "daily lead: without the saved copy the day's lead returns from the fresh titles")
    }

    // ---------- 20 days, the same list: no lead again within 14 days ----------
    do {
        let home = SimHome(fresh("twenty"))
        var leads: [String] = []
        var noSwap = true
        for i in 0..<20 {
            let drawn = home.launch(today: day0 + i, movies: popularM, series: popularS)
            let lead = home.lead ?? ""
            if i > 0 && drawn != lead { noSwap = false }
            leads.append(lead)
        }
        check(noSwap, "daily lead: each day the lead drawn first is the day's lead (no swap)")
        var repeated: [String] = []
        for (i, id) in leads.enumerated() where leads[max(0, i - DailyLead.remember + 1)..<i].contains(id) { repeated.append("day \(i) \(id)") }
        check(repeated.isEmpty && Set(leads).count == 20, "daily lead: no lead again within \(DailyLead.remember) days: \(repeated) \(leads)")
        check(home.store.read().count <= DailyLead.remember + 6, "daily lead: the leads file stays short")
    }

    // ---------- left open past midnight ----------
    do {
        let home = SimHome(fresh("midnight"))
        home.launch(today: day0, movies: popularM, series: popularS)
        let old = home.lead
        home.resumed(today: day0 + 1, movies: popularM, series: popularS, online: false)
        check(home.shown.day == day0 + 1 && home.lead != nil && home.lead != old, "daily lead: past midnight the lead and the day turn together")
        let turned = home.lead
        home.fresh(today: day0 + 1, movies: popularM, series: popularS)
        check(home.lead == turned, "daily lead: the quiet reload after turning keeps the new lead")
        home.resumed(today: day0 + 1, movies: popularM, series: popularS, online: true)
        check(home.lead == turned, "daily lead: back in front the same day changes nothing")
        // The masthead reads the edition's day: its date and number are the new day's.
        let cal = Calendar(identifier: .gregorian)
        let shownDate = DailyLead.date(epochDay: home.shown.day ?? 0, calendar: cal)
        check(JournalMasthead.edition(shownDate, calendar: cal) == "THE DAILY EDITION · Nº 364", "daily lead: edition number of 30 December (\(JournalMasthead.edition(shownDate, calendar: cal)))")
    }

    // ---------- offline on a new day ----------
    do {
        let a = t("ttA")
        let banner = [a] + list("m", 6)
        let home = SimHome(fresh("offline"))
        home.cache.write(HomeFeedCache.Feeds(featured: banner, movies: list("r", 10), day: day0 - 1))
        home.launch(today: day0, movies: [], series: [], online: false)
        let lead = home.lead ?? ""
        check(lead != "ttA" && banner.dropFirst().map(\.id).contains(lead), "daily lead: offline, the new lead comes from the saved banner's other titles (\(lead))")
        check(home.shown.day == day0, "daily lead: offline, the page is today's")
        home.resumed(today: day0 + 1, movies: [], series: [], online: false)
        check(home.shown.day == day0 + 1 && home.lead != lead, "daily lead: left open offline past midnight, the lead changes again")
        // A saved copy from before days were kept (no day): it gets a new lead too.
        let old = SimHome(fresh("noday"))
        old.cache.write(HomeFeedCache.Feeds(featured: banner, movies: list("r", 10)))
        check(old.launch(today: day0, movies: [], series: [], online: false) != "ttA", "daily lead: a copy saved without a day gets a new lead")
    }

    // ---------- tonight's film, finished films, no wide art ----------
    do {
        let home = SimHome(fresh("exclude"))
        let banner = [t("ttA"), t("ttbare", art: false), t("ttdone"), t("tttonight"), t("ttok")]
        home.cache.write(HomeFeedCache.Feeds(featured: banner, day: day0 - 1))
        home.finished = ["ttdone"]
        home.tonight = "tttonight"
        home.launch(today: day0, movies: [], series: [], online: false)
        check(home.lead == "ttok", "daily lead: finished, tonight's and art-less titles never lead (\(home.lead ?? "nil"))")
    }

    // ---------- the clock went back ----------
    do {
        let home = SimHome(fresh("future"))
        home.cache.write(HomeFeedCache.Feeds(featured: [t("ttA")] + list("m", 6), movies: list("r", 10), day: day0 + 2))
        home.store.write([Lead(day: day0 - 1, id: "ttm1"), Lead(day: day0 + 2, id: "ttA")])
        home.launch(today: day0, movies: [], series: [], online: false)
        check(home.lead != "ttA" && home.lead != "ttm1", "daily lead: a copy made for a later day gets a new lead, yesterday's still skipped (\(home.lead ?? "nil"))")
        check(home.shown.day == day0, "daily lead: the page is today's")
        check(home.store.read().allSatisfy { $0.day <= day0 }, "daily lead: leads dated after today are dropped")
        let before = home.lead
        home.resumed(today: day0 - 1, movies: [], series: [], online: false)
        check(home.shown.day == day0 - 1 && home.lead != before, "daily lead: a clock going back past midnight turns the page too")
    }

    // ---------- the choice itself ----------
    do {
        let day = 100
        let history = (1...5).map { Lead(day: day - $0, id: "ttm\($0)") }
        let tier = list("m", 8)
        let noArt = t("ttbare", art: false)
        check(DailyLead.choose(tiers: [[noArt] + tier], fallback: [], history: history, day: day, exclude: [])?.id == "ttm6", "choose: skips recent and art-less")
        check(DailyLead.choose(tiers: [tier], fallback: [], history: history, day: day, exclude: ["ttm6", "ttm7"])?.id == "ttm8", "choose: skips excluded")
        check(DailyLead.choose(tiers: [Array(tier.prefix(5)), list("x", 2)], fallback: [], history: history, day: day, exclude: [])?.id == "ttx1",
              "choose: a later tier when the first is all recent")
        check(DailyLead.choose(tiers: [tier], fallback: [], history: [Lead(day: day - DailyLead.remember - 1, id: "ttm1")], day: day, exclude: [])?.id == "ttm1",
              "choose: days more than 14 ago don't count")
        check(DailyLead.choose(tiers: [tier], fallback: [], history: [Lead(day: day + 3, id: "ttm1")], day: day, exclude: [])?.id == "ttm1",
              "choose: future-dated leads are ignored")
    }
    do {
        let day = 50
        let tier = list("m", 3)
        let history = [Lead(day: day - 3, id: "ttm2"), Lead(day: day - 2, id: "ttm3"), Lead(day: day - 1, id: "ttm1")]
        check(DailyLead.choose(tiers: [tier], fallback: tier, history: history, day: day, exclude: [])?.id == "ttm2", "choose: all recent → the least recent")
        check(DailyLead.choose(tiers: [tier], fallback: tier, history: history, day: day, exclude: ["ttm2"])?.id == "ttm3", "choose: all recent, one excluded")
        check(DailyLead.choose(tiers: [[t("ttbare", art: false)]], fallback: [], history: history, day: day, exclude: []) == nil,
              "choose: nothing with wide art → no lead (the banner stays as it is)")
        var h: [Lead] = []
        for i in 1...40 { h = DailyLead.record(h, day: i, id: "tt\(i)") }
        check(h.count <= DailyLead.remember + 6, "record: stays short (\(h.count))")
        h = DailyLead.record(h, day: 40, id: "ttagain")
        check(DailyLead.of(h, day: 40) == "ttagain" && h.filter { $0.day == 40 }.count == 1, "record: one lead a day")
        h = DailyLead.record(h, day: 30, id: "ttback")
        check(h.allSatisfy { $0.day <= 30 } && DailyLead.of(h, day: 30) == "ttback", "record: days after it are dropped")
        let b = DailyLead.lead(list("m", 7), t("ttnew"))
        check(b.count == HeroPicker.count && b.first?.id == "ttnew" && b.dropFirst().map(\.id) == list("m", 6).map(\.id), "lead: first slide, the others in order")
    }

    // ---------- the local calendar day ----------
    do {
        check(DailyLead.days(year: 1970, month: 1, day: 1) == 0 && DailyLead.days(year: 2000, month: 3, day: 1) == 11_017, "epoch day: known dates")
        var ok = true
        for z in stride(from: -1000, through: 30_000, by: 37) {
            let (y, m, d) = DailyLead.civil(z)
            if DailyLead.days(year: y, month: m, day: d) != z { ok = false }
        }
        check(ok, "epoch day: civil and days agree")
        var india = Calendar(identifier: .gregorian)
        india.timeZone = TimeZone(identifier: "Asia/Kolkata")!
        let lateUTC = Date(timeIntervalSince1970: TimeInterval(day0) * 86_400 + 20 * 3600)  // 29 Dec 20:00 UTC = 30 Dec 01:30 in India
        check(DailyLead.epochDay(lateUTC, calendar: india) == day0 + 1, "epoch day: the device's local date, not UTC's")
        var la = Calendar(identifier: .gregorian)
        la.timeZone = TimeZone(identifier: "America/Los_Angeles")!
        check(DailyLead.epochDay(DailyLead.date(epochDay: day0, calendar: la), calendar: la) == day0, "epoch day: noon of a day reads back as that day")
        check(JournalMasthead.date(DailyLead.date(epochDay: day0, calendar: india), locale: Locale(identifier: "en_GB"), calendar: india) == "TUESDAY, 29 DECEMBER",
              "epoch day: the masthead date of the edition's day")
    }

    // ---------- the files ----------
    do {
        let store = DailyLeadStore(file: dir.appendingPathComponent("files/home/leads.json"))
        check(store.read().isEmpty, "leads file: nothing yet")
        store.write([Lead(day: 20_816, id: "tt1"), Lead(day: 20_817, id: "tt2")])
        check(store.read() == [Lead(day: 20_816, id: "tt1"), Lead(day: 20_817, id: "tt2")], "leads file: read back")
        let text = (try? String(contentsOf: store.file!, encoding: .utf8)) ?? ""
        check(text.contains("\"leads\"") && text.contains("\"day\"") && text.contains("\"id\""), "leads file: Android's shape \(text)")
        try? Data(#"{"leads":[{"day":5,"id":"ttx"},{"id":"bad"},{"day":"x","id":"y"}],"other":1}"#.utf8).write(to: store.file!)
        check(store.read() == [Lead(day: 5, id: "ttx")], "leads file: bad entries are skipped")
        try? Data("not json".utf8).write(to: store.file!)
        check(store.read().isEmpty, "leads file: a bad file reads as none")
        check(DailyLeadStore(file: nil).read().isEmpty, "leads file: none kept without a file")

        let cache = HomeFeedCache(file: dir.appendingPathComponent("files/home/feeds.json"))
        cache.write(HomeFeedCache.Feeds(featured: [t("tt1")], day: day0))
        check(cache.read()?.day == day0, "saved Home: keeps its day")
        let old = #"{"v":1,"savedAt":\#(Int64(Date().timeIntervalSince1970 * 1000)),"featured":[],"movies":[{"id":"tt9","type":"movie","name":"N","genres":[]}],"series":[],"new":[],"top":[]}"#
        try? Data(old.utf8).write(to: cache.file)
        let back = cache.read()
        check(back != nil && back?.day == nil && back?.movies.first?.id == "tt9", "saved Home: an older copy without a day still reads")
    }
}
