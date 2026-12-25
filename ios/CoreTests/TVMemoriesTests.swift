import Foundation

/// Apple TV catch-up, batch 4: Memories (Your Year in Film as a row of both TV Homes, in the iPhone's and Android's
/// `homeRows` layout). Sample data is made up.
func runTVMemoriesTests() {
    func film(_ id: String) -> Title { Title(id: id, type: .movie, name: id, poster: nil, year: "2001") }
    let tv = HomeLayout.appleTV()

    // ---------- The Year row on the TV, in the same layout as the phone ----------
    check(tv.first { $0.id == HomeLayout.year }?.defaultName == "Your Year in Film", "the Year row is in the TV's organiser, under Android's name")
    check(tv.map(\.id).prefix(4) == ["continue", "scenes", "year", "upnext"], "the Year row comes where the iPhone has it")
    // A layout made on a phone (Year moved to the top and renamed) arrives on the TV in the same place, same name.
    let phone = HomeLayout().move(HomeLayout.builtIn(tv: false), "year", by: -100).rename(HomeLayout.builtIn(tv: false), "year", "My year")
    let back = HomeLayout.decode(phone.encode())
    check(back.arrange(tv).first?.id == "year" && back.arrange(tv).first?.title == "My year", "a phone's Year row keeps its place and name on the TV")
    // Moved on the TV, the Year row is written with Android's id and shape.
    let moved = HomeLayout().move(tv, "year", by: 1).hide(tv, "year", true)
    check(moved.json().contains { ($0["id"] as? String) == "year" && ($0["hidden"] as? Bool) == true }, "the TV writes {\"id\":\"year\",\"hidden\":true}")
    check(!moved.shown(tv).contains("year"), "hidden on the TV: no Year card")

    // ---------- The TV Journal places the card in the user's order ----------
    let layout = HomeLayout().move(tv, "movies", by: -100)
    let order = layout.arrange(tv).filter { !$0.hidden }
    func slots(_ card: Bool, _ o: [ArrangedRow] = order) -> [TVJournalSlot] {
        TVJournalPlan.slots(order: o, layout: layout, movies: [film("m1")], series: [film("s1")], watchlist: [], newThisYear: [],
                            topRated: [], because: [], pickedHeading: "Picked for you", addonRows: [], tonight: false,
                            ready: [:], readyTitles: [:], yearCard: card)
    }
    func key(_ s: TVJournalSlot) -> String {
        switch s {
        case .titles(let r): return r.key
        case .tonight: return "tonight"
        case .note(let k, _, _): return "note:" + k
        case .year: return "year"
        }
    }
    check(slots(true).map(key) == ["movies", "year", "watchlist", "series", "new", "top"], "the Year card where its row stands")
    check(!slots(false).map(key).contains("year"), "not offered (not December or January, or Not now): no card")
    let hiddenOrder = layout.hide(tv, "year", true).arrange(tv).filter { !$0.hidden }
    check(!slots(true, hiddenOrder).map(key).contains("year"), "hidden in Organise Home rows: no card")
    let renamed = layout.rename(tv, "year", "Looking back")
    let rs = TVJournalPlan.slots(order: renamed.arrange(tv).filter { !$0.hidden }, layout: renamed, movies: [], series: [], watchlist: [],
                                 newThisYear: [], topRated: [], because: [], pickedHeading: "Picked for you", addonRows: [], tonight: false,
                                 ready: [:], readyTitles: [:], yearCard: true)
    if case .year(let t)? = rs.first(where: { key($0) == "year" }) { check(t == "Looking back", "a renamed Year row keeps the user's name") }
    else { check(false, "a renamed Year row keeps the user's name") }

    var i = TVJournalPlan.Input(year: 2026)
    i.feature = film("f")
    i.slots = slots(true)
    i.organise = true
    let b = TVJournalPlan.blocks(i)
    check(b.map(\.key) == ["top", "row-movies", "year", "row-series", "organise", "end"], "the Year block among the rows, Organise and the end after")
    check(TVJournalPlan.block(ofFocus: "year|open") == "year", "the Year block's buttons belong to its block")
    var twice = i
    twice.slots = [.year(title: "A"), .year(title: "B")]
    check(TVJournalPlan.blocks(twice).filter { $0.key == "year" }.count == 1, "one Year block at most")

    // ---------- The card's year (shared with the iPhone) ----------
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = TimeZone(identifier: "UTC")!
    func day(_ y: Int, _ m: Int) -> Date { cal.date(from: DateComponents(year: y, month: m, day: 10))! }
    func ms(_ d: Date) -> Int64 { Int64(d.timeIntervalSince1970 * 1000) }
    let finishes = [Finish(key: "tt0000001", at: ms(day(2026, 3)), title: "A film", minutes: 100)]
    check(YearOffer.year(now: day(2026, 12), calendar: cal, finishes: finishes, dismissed: []) == 2026, "December: this year's card")
    check(YearOffer.year(now: day(2027, 1), calendar: cal, finishes: finishes, dismissed: []) == 2026, "January: the year just ended")
    check(YearOffer.year(now: day(2026, 12), calendar: cal, finishes: finishes, dismissed: [2026]) == nil, "Not now: gone for that year")
    check(YearOffer.latest(day(2027, 1), cal) == 2026 && YearOffer.latest(day(2026, 6), cal) == 2026, "Library opens the year just ended in January")
}
