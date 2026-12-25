import Foundation

/// Apple TV catch-up, batch 2: Home (Organise Home rows on the TV, One film tonight, ready-made rows in both TV
/// Homes). Sample data is made up.
func runTVHomeTests() {
    func film(_ id: String, _ year: String = "2001") -> Title { Title(id: id, type: .movie, name: id, poster: nil, year: year) }

    // ---------- The Apple TV's rows ----------
    let tv = HomeLayout.appleTV().map(\.id)
    check(tv == ["continue", "scenes", "year", "upnext", "pick", "watchlist", "picked", "because", "movies", "series", "new", "top"],
          "Apple TV rows: Android's TV rows with Your scenes, without Featured")
    check(HomeLayout.appleTV().first { $0.id == "scenes" }?.defaultName == "Your scenes", "Your scenes keeps its name on TV")
    // A layout saved on a phone (with phone-only rows) keeps those rows' places when the TV moves its own rows.
    let phone = HomeLayout.builtIn(tv: false)
    var l = HomeLayout().move(phone, "top", by: -100)
    let tvAvail = HomeLayout.appleTV()
    l = l.move(tvAvail, "movies", by: -100)
    check(l.shown(tvAvail).first == "movies", "TV move puts Trending Movies first on the TV")
    let withPhoneRow = HomeLayout(rows: [RowPref(id: "featured", hidden: true)]).move(tvAvail, "movies", by: -100)
    check(withPhoneRow.rows.contains { $0.id == "featured" && $0.hidden }, "a row the TV doesn't show keeps its stored place")
    check(l.hide(tvAvail, "scenes", true).isHidden("scenes"), "Your scenes can be hidden on TV")

    // ---------- TV Journal rows in the user's order ----------
    let order = HomeLayout().move(tvAvail, "top", by: -100).hide(tvAvail, "series", true)
        .rename(tvAvail, "movies", "Films now").arrange(tvAvail + [RowInfo(id: "addon:A", defaultName: "Anime", from: "Kitsu")]).filter { !$0.hidden }
    let layout = HomeLayout().move(tvAvail, "top", by: -100).rename(tvAvail, "movies", "Films now")
    let because = [BecauseRow(seed: "", items: [film("p1")], heading: "Picked for you"), BecauseRow(seed: "Heat", items: [film("b1")])]
    let slots = TVJournalPlan.slots(order: order, layout: layout, movies: [film("m1")], series: [film("s1")], watchlist: [film("w1")],
                                    newThisYear: [film("n1")], topRated: [film("t1")], because: because, pickedHeading: "Picked for you",
                                    addonRows: [(rowId: "addon:A", addonName: "Kitsu", items: [film("a1")])], tonight: true,
                                    ready: [:], readyTitles: [:])
    func key(_ s: TVJournalSlot) -> String {
        switch s {
        case .titles(let r): return r.key
        case .tonight: return "tonight"
        case .note(let k, _, _): return "note:" + k
        case .year: return "year"
        }
    }
    check(slots.map(key) == ["top", "tonight", "watchlist", "because-Picked for you", "because-Because you watched Heat", "movies", "new", "addon-addon:A"],
          "Journal rows follow the order, hidden rows and the top blocks' rows left out")
    if case .titles(let r) = slots.first(where: { key($0) == "movies" }) { check(r.title == "Films now", "a renamed row keeps the user's name") }
    if case .titles(let r) = slots.first(where: { key($0) == "new" }) { check(r.title == "New this year", "otherwise the Journal's own heading") }
    if case .titles(let r) = slots.first(where: { key($0) == "because-Because you watched Heat" }) { check(r.title == "Because you watched Heat", "because rows keep the film's name") }
    if case .titles(let r) = slots.first(where: { key($0) == "addon-addon:A" }) { check(r.kicker == "From Kitsu", "add-on kicker") }
    let noTonight = TVJournalPlan.slots(order: order, layout: layout, movies: [], series: [], watchlist: [], newThisYear: [], topRated: [],
                                        because: [], pickedHeading: "Picked for you", addonRows: [], tonight: false, ready: [:], readyTitles: [:])
    check(!noTonight.map(key).contains("tonight"), "no tonight's film, no tonight block")

    // Ready-made rows: a note until loaded, then titles; all repeats → nothing.
    let readyId = ReadyRows.all[0].id
    let withReady = HomeLayout().addReady(tvAvail, readyId)
    let rOrder = withReady.arrange(tvAvail + withReady.readyInfos).filter { !$0.hidden && ReadyRows.isReady($0.id) }
    func readySlots(_ state: ReadyState?, _ titles: [String: [Title]]) -> [TVJournalSlot] {
        TVJournalPlan.slots(order: rOrder, layout: withReady, movies: [], series: [], watchlist: [], newThisYear: [], topRated: [],
                            because: [], pickedHeading: "Picked for you", addonRows: [], tonight: false,
                            ready: state.map { [readyId: $0] } ?? [:], readyTitles: titles)
    }
    check(readySlots(nil, [:]).map(key) == ["note:" + readyId], "not asked yet: a note (asked once it's on screen)")
    check(readySlots(.needsKey, [:]).map(key) == ["note:" + readyId], "needs a key: a note")
    check(readySlots(.unavailable, [:]).map(key) == ["note:" + readyId], "couldn't load: a note")
    let six = (1...6).map { film("r\($0)") }
    check(readySlots(.loaded(six), [readyId: six]).map(key) == [readyId], "loaded: its titles")
    if case .titles(let r) = readySlots(.loaded(six), [readyId: six]).first {
        check(r.kicker == "From \(ReadyRows.all[0].source.label)" && r.sub == ReadyRows.all[0].line, "ready row kicker and line")
    }
    check(readySlots(.loaded(six), [:]).isEmpty, "loaded but all on the page already: nothing")

    // ---------- TV Journal blocks with a layout ----------
    var i = TVJournalPlan.Input(year: 2026)
    i.feature = film("f")
    i.topRated = [film("old", "1990"), film("t2")]
    i.newThisYear = [film("n1", "2026")]
    i.tonightId = "t2"
    i.slots = [.tonight(title: "One film tonight"), .titles(TVJournalRowInput(key: "top", kicker: "k", title: "Top rated", items: i.topRated)),
               .note(key: readyId, kicker: "From Cinemeta", title: "Row")]
    i.organise = true
    let b = TVJournalPlan.blocks(i)
    check(b.map(\.key).contains("tonight") && b.map(\.key).contains("note-" + readyId), "tonight and note blocks placed")
    check(b.suffix(2).map(\.key) == ["organise", "end"], "Organise before the end")
    check(!b.contains { if case .shelf(_, let items) = $0 { return items.contains { $0.id == "t2" } }; return false }, "tonight's film not on the shelf")
    var hidden = i
    hidden.hideTop = true
    hidden.hideNew = true
    let hb = TVJournalPlan.blocks(hidden)
    check(!hb.map(\.key).contains("archive") && !hb.map(\.key).contains("shelf") && !hb.map(\.key).contains("fresh"),
          "All-Time Greats and New This Year hidden: the shelf, archive and fresh blocks go")
    var none = i
    none.tonightId = nil
    check(!TVJournalPlan.blocks(none).map(\.key).contains("tonight"), "no film tonight: no block")
    var fixed = TVJournalPlan.Input(year: 2026)
    fixed.feature = film("f")
    fixed.movies = [film("m1")]
    fixed.series = [film("s1")]
    check(TVJournalPlan.blocks(fixed).map(\.key) == ["top", "row-movies", "row-series", "end"], "without a layout: the earlier fixed order")
    var failed = TVJournalPlan.Input(year: 2026)
    failed.failed = true
    failed.organise = true
    check(TVJournalPlan.blocks(failed).map(\.key) == ["top"], "nothing loaded: no Organise block on its own")
}
