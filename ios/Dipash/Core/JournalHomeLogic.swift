import Foundation

/// What Journal Home (Cinema Journal, iPhone) lays out, worked out from the same feeds as the classic Home
/// (Android: feature/home/JournalHome.kt). A film given a place on the page isn't repeated lower down.
struct JournalHomePlan {
    /// The day's one feature: the first banner title (Android 2.13.16; it used to be Tonight's pick).
    var feature: Title?
    /// The curator's shelf: the first "Because you watched …" row when there is one, else the top-rated films.
    var shelfTitle: String?
    var shelf: [Title] = []
    /// True when the shelf is the top-rated catalogue (only then is there a full page behind "Discover more").
    var shelfIsTopRated = false
    /// A world worth exploring: exactly three trending films, or none.
    var spread: [Title] = []
    /// From the archive: top-rated films at least fifteen years old.
    var archive: [Title] = []
    /// Recently released: this year's films.
    var fresh: [Title] = []
    /// Every title id placed so far, so later blocks can leave them out.
    var used: Set<String> = []

    static let shelfHeadingTopRated = "The art of the essential"

    /// `tonight`: One film tonight, which has its own block, so the page doesn't repeat it. `layout`: rows the user hid
    /// in Organise Home rows take their blocks with them (Trending Movies the spread, All-Time Greats the top-rated
    /// shelf and the archive, New This Year the fresh list).
    static func make(tonight: Title?, featured: [Title], because: [BecauseRow], topRated: [Title], trendingMovies: [Title],
                     newThisYear: [Title], year: Int, layout: HomeLayout = HomeLayout()) -> JournalHomePlan {
        var p = JournalHomePlan()
        p.feature = featured.first
        if let f = p.feature { p.used.insert(f.id) }
        if let t = tonight { p.used.insert(t.id) }
        let topRated = layout.isHidden(HomeLayout.top) ? [] : topRated
        let trendingMovies = layout.isHidden(HomeLayout.movies) ? [] : trendingMovies
        let newThisYear = layout.isHidden(HomeLayout.new) ? [] : newThisYear
        if let b = because.first(where: { !$0.items.isEmpty }) {
            p.shelfTitle = b.heading
            p.shelf = take(b.items, 6, &p.used)
        } else if !topRated.isEmpty {
            p.shelfTitle = shelfHeadingTopRated
            p.shelfIsTopRated = true
            p.shelf = take(topRated, 6, &p.used)
        }
        if p.shelf.isEmpty { p.shelfTitle = nil; p.shelfIsTopRated = false }
        let spread = trendingMovies.filter { !p.used.contains($0.id) }.uniqued().prefix(3)
        if spread.count == 3 {
            p.spread = Array(spread)
            spread.forEach { p.used.insert($0.id) }
        }
        p.archive = take(topRated.filter { (releaseYear($0) ?? year) <= year - 15 }, 6, &p.used)
        p.fresh = take(newThisYear, 5, &p.used)
        return p
    }

    /// A row lower down without the films already placed (nil when nothing is left).
    func remaining(_ titles: [Title]) -> [Title]? {
        let left = titles.filter { !used.contains($0.id) }.uniqued()
        return left.isEmpty ? nil : left
    }

    static func releaseYear(_ t: Title) -> Int? { t.year.flatMap { Int($0.prefix(4)) } }

    private static func take(_ list: [Title], _ n: Int, _ used: inout Set<String>) -> [Title] {
        var out: [Title] = []
        for t in list where out.count < n && !used.contains(t.id) {
            used.insert(t.id)
            out.append(t)
        }
        return out
    }
}

private extension Array where Element == Title {
    func uniqued() -> [Title] {
        var seen = Set<String>()
        return filter { seen.insert($0.id).inserted }
    }
}

/// The masthead's words: "SUNDAY, 20 DECEMBER" and "THE DAILY EDITION · Nº 354" (the day of the year).
enum JournalMasthead {
    static func date(_ now: Date, locale: Locale = .current, calendar: Calendar = .current) -> String {
        let f = DateFormatter()
        f.locale = locale
        f.calendar = calendar
        f.timeZone = calendar.timeZone
        f.dateFormat = "EEEE, d MMMM"   // as Android's masthead
        return f.string(from: now).uppercased(with: locale)
    }

    static func dayOfYear(_ now: Date, calendar: Calendar = .current) -> Int {
        calendar.ordinality(of: .day, in: .year, for: now) ?? 1
    }

    static func edition(_ now: Date, calendar: Calendar = .current) -> String {
        let d = String(dayOfYear(now, calendar: calendar))
        return "THE DAILY EDITION · Nº " + String(repeating: "0", count: max(0, 3 - d.count)) + d
    }
}
