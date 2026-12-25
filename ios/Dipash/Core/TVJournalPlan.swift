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
    case row(TVJournalRowInput)
    /// One film tonight, where its row stands in Organise Home rows (its film isn't repeated in any other block).
    case tonight(title: String)
    /// A ready-made row with no titles to show yet: loading, needing a TMDB key, or couldn't load.
    case note(key: String, kicker: String, title: String)
    /// Your Year in Film's card (December and January), where its row stands in Organise Home rows.
    case year(title: String)
    /// "Organise Home rows", reachable with the remote at the end of the page.
    case organise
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
        case .row(let r): return "row-" + r.key
        case .tonight: return "tonight"
        case .note(let k, _, _): return "note-" + k
        case .year: return "year"
        case .organise: return "organise"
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
    var sub: String? = nil
}

/// A place in the Journal's rows, in the order of Organise Home rows (hidden rows are simply not given).
enum TVJournalSlot: Hashable {
    case titles(TVJournalRowInput)
    /// One film tonight, under this heading.
    case tonight(title: String)
    /// A ready-made row with nothing to show yet (loading, needs a key, couldn't load).
    case note(key: String, kicker: String, title: String)
    /// Your Year in Film's card, under this heading (only while Home offers it).
    case year(title: String)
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
        /// The rows in the user's order (Organise Home rows). Nil: the fixed order of earlier versions.
        var slots: [TVJournalSlot]? = nil
        /// One film tonight's film: kept out of every other block.
        var tonightId: String? = nil
        /// All-Time Greats or New This Year hidden in Organise Home rows: the blocks built from them go too.
        var hideTop = false
        var hideNew = false
        /// The "Organise Home rows" block at the end.
        var organise = false
    }

    static func blocks(_ i: Input) -> [TVJournalBlock] {
        var out: [TVJournalBlock] = [.top]
        if i.feature == nil && i.failed { return out }
        var used = Set<String>()
        if let f = i.feature { used.insert(f.id) }
        if let t = i.tonightId { used.insert(t) }
        if i.anniversary { out.append(.special) }
        if i.going { out.append(.going) }
        if i.scenes { out.append(.scenes) }

        let fromBecause = i.because.first { !$0.items.isEmpty }
        let shelfFrom: (String, [Title])? = fromBecause.map { ($0.heading, $0.items) } ?? (i.topRated.isEmpty || i.hideTop ? nil : (shelfTopRated, i.topRated))
        if let s = shelfFrom {
            let shelf = take(s.1, 10, &used)
            if !shelf.isEmpty { out.append(.shelf(title: s.0, items: shelf)) }
        }
        if i.double { out.append(.double) }
        let archive = take((i.hideTop ? [] : i.topRated).filter { (releaseYear($0) ?? i.year) <= i.year - 15 }, 8, &used)
        if !archive.isEmpty { out.append(.archive(archive)) }
        if let g = i.unexpectedId { out.append(.unexpected); used.insert(g) }
        let fresh = take(i.hideNew ? [] : i.newThisYear, 6, &used)
        if !fresh.isEmpty { out.append(.fresh(fresh)) }
        if i.reasons { out.append(.reasons) }
        if i.earth { out.append(.earth) }

        // The rest of the classic Apple TV Home's rows, without the films already placed (the shelf's own source row
        // is already above). With a layout, in the user's order; else the fixed order of earlier versions.
        let shelfKey = fromBecause.map { "because-" + $0.heading }
        let slots = i.slots ?? fixedSlots(i)
        var keys = Set<String>()
        for slot in slots {
            switch slot {
            case .titles(let r):
                guard r.key != shelfKey, keys.insert(r.key).inserted else { continue }
                let left = unique(r.items.filter { !used.contains($0.id) })
                if !left.isEmpty { out.append(.row(TVJournalRowInput(key: r.key, kicker: r.kicker, title: r.title, items: left, sub: r.sub))) }
            case .tonight(let title):
                if i.tonightId != nil, keys.insert("tonight").inserted { out.append(.tonight(title: title)) }
            case .note(let key, let kicker, let title):
                if keys.insert(key).inserted { out.append(.note(key: key, kicker: kicker, title: title)) }
            case .year(let title):
                if keys.insert("year").inserted { out.append(.year(title: title)) }
            }
        }
        if i.organise && out.count > 1 { out.append(.organise) }
        if out.count > 1 { out.append(.end) }
        return out
    }

    /// The Journal's rows from Home's rows in the user's order (`order`: shown rows only). Continue Watching, Continue
    /// Series and Your scenes have their own blocks near the top; a "Because you watched" row keeps its film's name;
    /// a renamed row keeps the user's name, else the Journal's own heading. A ready-made row whose titles are all
    /// on the page already gives nothing.
    static func slots(order: [ArrangedRow], layout: HomeLayout, movies: [Title], series: [Title], watchlist: [Title],
                      newThisYear: [Title], topRated: [Title], because: [BecauseRow], pickedHeading: String,
                      addonRows: [(rowId: String, addonName: String, items: [Title])], tonight: Bool,
                      ready: [String: ReadyState], readyTitles: [String: [Title]], yearCard: Bool = false) -> [TVJournalSlot] {
        var out: [TVJournalSlot] = []
        func titles(_ key: String, _ kicker: String, _ title: String, _ items: [Title], sub: String? = nil) {
            out.append(.titles(TVJournalRowInput(key: key, kicker: kicker, title: title, items: items, sub: sub)))
        }
        for r in order {
            switch r.id {
            case HomeLayout.continueRow, HomeLayout.upNext, HomeLayout.scenes, HomeLayout.featured:
                continue
            case HomeLayout.year:
                // In the user's order, as Android TV's Journal (only in December and January, until "Not now").
                if yearCard { out.append(.year(title: r.title)) }
            case HomeLayout.pick:
                if tonight { out.append(.tonight(title: r.title)) }
            case HomeLayout.movies: titles("movies", "From the collection", layout.nameOf(r.id, "Popular films"), movies)
            case HomeLayout.series: titles("series", "On the small screen", layout.nameOf(r.id, "Popular series"), series)
            case HomeLayout.watchlist: titles("watchlist", "Saved for later", layout.nameOf(r.id, "Your watchlist"), watchlist)
            case HomeLayout.new: titles("new", "Recently released", layout.nameOf(r.id, "New this year"), newThisYear)
            case HomeLayout.top: titles("top", "From the collection", layout.nameOf(r.id, "Top rated"), topRated)
            case HomeLayout.picked, HomeLayout.because:
                let picked = r.id == HomeLayout.picked
                for b in because where (b.heading == pickedHeading) == picked {
                    titles("because-" + b.heading, "From the collection", picked ? r.title : b.heading, b.items)
                }
            default:
                if ReadyRows.isReady(r.id) {
                    let spec = layout.readyRow(r.id)
                    // The country row's line already names TMDB, so its kicker doesn't say it again.
                    let kicker = spec.map { $0.id == ReadyRows.region ? "Ready-made row" : "From \($0.source.label)" } ?? "From the collection"
                    if case .loaded = ready[r.id] {
                        if let t = readyTitles[r.id] { titles(r.id, kicker, r.title, t, sub: spec?.line) }
                    } else {
                        out.append(.note(key: r.id, kicker: kicker, title: r.title))
                    }
                } else if let a = addonRows.first(where: { $0.rowId == r.id }) {
                    titles("addon-" + a.rowId, "From \(a.addonName)", r.title, a.items)
                }
            }
        }
        return out
    }

    /// The rows of earlier versions, in their fixed order.
    private static func fixedSlots(_ i: Input) -> [TVJournalSlot] {
        var rows: [TVJournalRowInput] = [
            TVJournalRowInput(key: "movies", kicker: "From the collection", title: "Popular films", items: i.movies),
            TVJournalRowInput(key: "series", kicker: "On the small screen", title: "Popular series", items: i.series),
            TVJournalRowInput(key: "watchlist", kicker: "Saved for later", title: "Your watchlist", items: i.watchlist),
        ]
        for b in i.because {
            rows.append(TVJournalRowInput(key: "because-" + b.heading, kicker: "From the collection", title: b.heading, items: b.items))
        }
        rows.append(TVJournalRowInput(key: "new", kicker: "Recently released", title: "New this year", items: i.newThisYear))
        rows.append(TVJournalRowInput(key: "top", kicker: "From the collection", title: "Top rated", items: i.topRated))
        rows += i.addonRows
        return rows.map { .titles($0) }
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
