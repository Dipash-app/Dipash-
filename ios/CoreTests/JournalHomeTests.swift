import Foundation

/// Journal Home (Cinema Journal, iPhone): which films go where, nothing repeated, and the masthead's words.
func runJournalHomeTests() {
    func film(_ id: String, _ year: String? = nil) -> Title { Title(id: id, type: .movie, name: id, year: year) }
    let top = (1...14).map { film("top\($0)", $0 <= 2 ? "2020" : "199\($0 % 10)") }
    let trending = [film("feat"), film("m1"), film("m2"), film("top3"), film("m3"), film("m4")]
    let fresh = [film("n1", "2026"), film("m1", "2026"), film("n2", "2026")]
    let pickless = JournalHomePlan.make(tonight: nil, featured: [film("feat")], because: [], topRated: top,
                                        trendingMovies: trending, newThisYear: fresh, year: 2026)
    check(pickless.feature?.id == "feat", "no pick: the first banner title is the feature")
    check(pickless.shelfIsTopRated && pickless.shelfTitle == JournalHomePlan.shelfHeadingTopRated, "no Because row: the top-rated shelf")
    check(pickless.shelf.map(\.id) == ["top1", "top2", "top3", "top4", "top5", "top6"], "shelf takes six")
    check(pickless.spread.map(\.id) == ["m1", "m2", "m3"], "spread skips the feature and shelf films")
    check(pickless.archive.allSatisfy { (JournalHomePlan.releaseYear($0) ?? 0) <= 2011 } && pickless.archive.count == 6, "archive: fifteen years or older")
    check(!pickless.archive.contains { pickless.shelf.map(\.id).contains($0.id) }, "archive doesn't repeat the shelf")
    check(pickless.fresh.map(\.id) == ["n1", "n2"], "fresh leaves out a film already in the spread")
    let all = [pickless.feature!] + pickless.shelf + pickless.spread + pickless.archive + pickless.fresh
    check(Set(all.map(\.id)).count == all.count, "no film twice on the page")
    check(pickless.remaining([film("m1"), film("s1"), film("s1")])?.map(\.id) == ["s1"], "later rows leave out placed films, once each")
    check(pickless.remaining([film("feat")]) == nil, "an emptied row is hidden")

    let because = [BecauseRow(seed: "Heat", items: [film("r1"), film("feat"), film("r2")])]
    let picked = JournalHomePlan.make(tonight: film("r2"), featured: [film("feat"), film("r1")], because: because, topRated: [],
                                      trendingMovies: [film("m1"), film("m2")], newThisYear: [], year: 2026)
    check(picked.feature?.id == "feat", "the first banner title is the day's feature, not One film tonight")
    check(picked.shelfTitle == "Because you watched Heat" && !picked.shelfIsTopRated, "Because row heads the shelf")
    check(picked.shelf.map(\.id) == ["r1"], "the shelf keeps a later banner film, leaves out the feature and tonight's film")
    var hid = HomeLayout()
    let avail = HomeLayout.builtIn(tv: false)
    hid = hid.hide(avail, HomeLayout.top, true).hide(avail, HomeLayout.movies, true).hide(avail, HomeLayout.new, true)
    let hidden = JournalHomePlan.make(tonight: nil, featured: [film("feat")], because: [], topRated: top, trendingMovies: trending,
                                      newThisYear: fresh, year: 2026, layout: hid)
    check(hidden.shelf.isEmpty && hidden.archive.isEmpty && hidden.spread.isEmpty && hidden.fresh.isEmpty, "hidden rows take their Journal blocks")
    check(picked.spread.isEmpty, "spread only with three films")
    check(picked.archive.isEmpty && picked.fresh.isEmpty, "empty feeds: blocks hidden")

    let empty = JournalHomePlan.make(tonight: nil, featured: [], because: [BecauseRow(seed: "X", items: [])], topRated: [],
                                     trendingMovies: [], newThisYear: [], year: 2026)
    check(empty.feature == nil && empty.shelfTitle == nil && empty.shelf.isEmpty, "nothing loaded: nothing shown")

    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = TimeZone(identifier: "UTC")!
    let day = cal.date(from: DateComponents(year: 2026, month: 12, day: 20, hour: 12))!
    check(JournalMasthead.date(day, locale: Locale(identifier: "en_GB"), calendar: cal) == "SUNDAY, 20 DECEMBER", "masthead date")
    check(JournalMasthead.edition(day, calendar: cal) == "THE DAILY EDITION · Nº 354", "edition is the day of the year")
    let jan = cal.date(from: DateComponents(year: 2026, month: 1, day: 5, hour: 12))!
    check(JournalMasthead.edition(jan, calendar: cal) == "THE DAILY EDITION · Nº 005", "edition number has three digits")
}
