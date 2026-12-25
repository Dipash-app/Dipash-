import Foundation

/*
 * Cinema Journal on Apple TV: which blocks Journal Home shows, in reading order (Android TV: tvJournalBlocks in
 * feature/tv/TvJournalHome.kt). The same feeds as the classic Apple TV Home and the phone Journal's extras; a film
 * given a place on the page isn't repeated lower down, and every block hides when it has nothing real.
 */

/// One block of the TV Journal's Home.
enum TVJournalBlock: Hashable {
    /// The masthead and the day's feature (always first; it also holds the loading and error lines).
    case top
    /// A film of yours released on this day in an earlier year.
    case special
    /// Continue your story: films and episodes in progress, then the next episodes.
    case going
    /// Your scenes: saved moments.
    case scenes
    /// The curator's shelf: a "Because you watched" row, else the top-rated films.
    case shelf(title: String, items: [Title])
    case double
    /// Highly rated films at least fifteen years old.
    case archive([Title])
    case unexpected
    /// This year's films as editorial entries.
    case fresh([Title])
    case reasons
    case earth
    /// The classic TV Home's remaining rows, with a Journal kicker over each.
    case row(key: String, kicker: String, title: String, items: [Title])
    case end

    /// Stable identity on the page (also the scroll anchor and the focus prefix).
    var key: String {
        switch self {
        case .top: return "top"
        case .special: return "special"
        case .going: return "going"
        case .scenes: return "scenes"
        case .shelf: return "shelf"
        case .double: return "double"
        case .archive: return "archive"
        case .unexpected: return "unexpected"
        case .fresh: return "fresh"
        case .reasons: return "reasons"
        case .earth: return "earth"
        case .row(let k, _, _, _): return "row-" + k
        case .end: return "end"
        }
    }
}

/// A classic row by its parts (an add-on catalogue, a "Because you watched" row …).
struct TVJournalRowInput: Hashable {
    var key: String
    var kicker: String
    var title: String
    var items: [Title]
}

enum TVJournalPlan {
    static let shelfTopRated = "The art of the essential"

    /// The day's feature: Tonight's pick, else the first banner title (as the phone Journal).
    static func feature(pick: Title?, featured: [Title]) -> Title? { pick ?? featured.first }

    struct Input {
        var feature: Title?
        /// The page has nothing to show and an error to say (only the top block then).
        var failed = false
        var anniversary = false
        var going = false
        var scenes = false
        var because: [BecauseRow] = []
        var topRated: [Title] = []
        var newThisYear: [Title] = []
        var movies: [Title] = []
        var series: [Title] = []
        var watchlist: [Title] = []
        var addonRows: [TVJournalRowInput] = []
        var double = false
        var unexpectedId: String? = nil
        var reasons = false
        var earth = false
        var year: Int
    }

    static func blocks(_ i: Input) -> [TVJournalBlock] {
        var out: [TVJournalBlock] = [.top]
        if i.feature == nil && i.failed { return out }
        var used = Set<String>()
        if let f = i.feature { used.insert(f.id) }
        if i.anniversary { out.append(.special) }
        if i.going { out.append(.going) }
        if i.scenes { out.append(.scenes) }

        let fromBecause = i.because.first { !$0.items.isEmpty }
        let shelfFrom: (String, [Title])? = fromBecause.map { ($0.heading, $0.items) } ?? (i.topRated.isEmpty ? nil : (shelfTopRated, i.topRated))
        if let s = shelfFrom {
            let shelf = take(s.1, 10, &used)
            if !shelf.isEmpty { out.append(.shelf(title: s.0, items: shelf)) }
        }
        if i.double { out.append(.double) }
        let archive = take(i.topRated.filter { (releaseYear($0) ?? i.year) <= i.year - 15 }, 8, &used)
        if !archive.isEmpty { out.append(.archive(archive)) }
        if let g = i.unexpectedId { out.append(.unexpected); used.insert(g) }
        let fresh = take(i.newThisYear, 6, &used)
        if !fresh.isEmpty { out.append(.fresh(fresh)) }
        if i.reasons { out.append(.reasons) }
        if i.earth { out.append(.earth) }

        // The rest of the classic Apple TV Home's rows, without the films already placed (the shelf's own source row
        // is already above).
        var rows: [TVJournalRowInput] = [
            TVJournalRowInput(key: "movies", kicker: "From the collection", title: "Popular films", items: i.movies),
            TVJournalRowInput(key: "series", kicker: "On the small screen", title: "Popular series", items: i.series),
            TVJournalRowInput(key: "watchlist", kicker: "Saved for later", title: "Your watchlist", items: i.watchlist),
        ]
        for b in i.because where b.heading != fromBecause?.heading {
            rows.append(TVJournalRowInput(key: "because-" + b.heading, kicker: "From the collection", title: b.heading, items: b.items))
        }
        rows.append(TVJournalRowInput(key: "new", kicker: "Recently released", title: "New this year", items: i.newThisYear))
        rows.append(TVJournalRowInput(key: "top", kicker: "From the collection", title: "Top rated", items: i.topRated))
        rows += i.addonRows
        var keys = Set<String>()
        for r in rows where keys.insert(r.key).inserted {
            let left = unique(r.items.filter { !used.contains($0.id) })
            if !left.isEmpty { out.append(.row(key: r.key, kicker: r.kicker, title: r.title, items: left)) }
        }
        if out.count > 1 { out.append(.end) }
        return out
    }

    static func releaseYear(_ t: Title) -> Int? { t.year.flatMap { Int($0.prefix(4)) } }

    private static func unique(_ list: [Title]) -> [Title] {
        var seen = Set<String>()
        return list.filter { seen.insert($0.id).inserted }
    }

    private static func take(_ list: [Title], _ n: Int, _ used: inout Set<String>) -> [Title] {
        var out: [Title] = []
        for t in list where out.count < n && !used.contains(t.id) {
            used.insert(t.id)
            out.append(t)
        }
        return out
    }

    /// Which block a focus id ("shelf|3") belongs to.
    static func block(ofFocus id: String) -> String {
        String(id.split(separator: "|", maxSplits: 1).first ?? Substring(id))
    }

    /// The main button's words in small capitals: WATCH FILM, RESUME S1 E2, PLAY S1 E3 (Android tvJournalPlayLabel).
    static func playLabel(movie: Bool, episode: Episode?, resume: Bool) -> String {
        if movie { return resume ? "RESUME FILM" : "WATCH FILM" }
        guard let e = episode else { return "WATCH NOW" }
        return (resume ? "RESUME " : "PLAY ") + e.label.uppercased()
    }

    /// The side menu's places in the Journal's words (Android tvJournalLabel); Apple TV keeps Discover and Search apart.
    static func tabLabel(_ classic: String) -> String {
        switch classic {
        case "Home": return "JOURNAL"
        default: return classic.uppercased()
        }
    }
}
