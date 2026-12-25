import Foundation

// Your Year in Film (Android 2.13.15, Memories 3): a page for each year, worked out on the device from its own record
// of finishes. Pure logic here (no network, no clock, no UIKit) so every rule is tested; the page is YearInFilmPage.

/// Someone in a title's credits; `id` is TMDB's (their page needs it), nil without a TMDB key.
struct FactPerson: Hashable {
    var id: Int?
    var name: String
    var photo: String?
}

/// What the year page needs to know about one title beyond the history: kept on the phone once looked up.
struct YearFacts: Hashable {
    var name: String?
    var genres: [String] = []
    var poster: String?
    var backdrop: String?
    var runtimeMin: Int?
    var directors: [FactPerson] = []
    var cast: [FactPerson] = []
    /// True when TMDB was asked too (so its people are known, even if none).
    var withPeople = false

    func json() -> JSONObject {
        var o: JSONObject = ["genres": genres, "people": withPeople,
                             "directors": directors.map(YearFacts.person), "cast": cast.map(YearFacts.person)]
        if let name { o["name"] = name }
        if let poster { o["poster"] = poster }
        if let backdrop { o["backdrop"] = backdrop }
        if let runtimeMin { o["runtime"] = runtimeMin }
        return o
    }

    private static func person(_ p: FactPerson) -> JSONObject {
        var o: JSONObject = ["name": p.name]
        if let id = p.id { o["id"] = id }
        if let ph = p.photo { o["photo"] = ph }
        return o
    }

    static func from(_ o: JSONObject) -> YearFacts {
        func people(_ k: String) -> [FactPerson] {
            o.objs(k).compactMap { p in p.str("name").map { FactPerson(id: p.int("id"), name: $0, photo: p.str("photo")) } }
        }
        return YearFacts(name: o.str("name"), genres: o.strings("genres"), poster: o.str("poster"), backdrop: o.str("backdrop"),
                         runtimeMin: o.int("runtime"), directors: people("directors"), cast: people("cast"), withPeople: o.bool("people") ?? false)
    }

    /// Cinemeta's running time ("142 min", "2h 22min", "142") in minutes.
    static func minutes(_ runtime: String?) -> Int? {
        guard let r = runtime?.lowercased(), !r.isEmpty else { return nil }
        let nums = r.split(whereSeparator: { !$0.isNumber }).compactMap { Int($0) }
        if r.contains("h"), let h = nums.first { return h * 60 + (nums.count > 1 ? nums[1] : 0) }
        return nums.first.flatMap { $0 > 0 ? $0 : nil }
    }
}

/// One finished title or episode, as the year counts it.
struct Finished: Hashable {
    var key: String
    var imdbId: String
    var episode: Bool
    var name: String
    var minutes: Int
    var at: Int64
}

/// A title the year page names: tappable, with its poster and backdrop when there are any.
struct YearTitle: Hashable, Identifiable {
    var id: String
    var type: TitleType
    var name: String
    var year: String? = nil
    var poster: String? = nil
    var backdrop: String? = nil
    var minutes: Int? = nil

    var asTitle: Title { Title(id: id, type: type, name: name, poster: poster, background: backdrop, year: year) }
}

/// A person the year page names (director or actor), with how many of the year's titles they're in.
struct YearPerson: Hashable, Identifiable {
    var name: String
    var count: Int
    var role: String
    var photo: String? = nil
    var tmdbId: Int? = nil
    var id: String { name }
}

/// A saved moment as the year page shows it; `picture` is its saved frame (a file address), if there is one.
struct YearMoment: Hashable, Identifiable {
    var id: String
    var title: String
    var time: String
    var words: String
    var picture: String? = nil
}

/// One year of this device's history. Every field is a real count; a chapter whose field is empty or too thin is left
/// out of the page rather than padded.
struct YearReview: Hashable {
    var year: Int
    /// The first day this device's history has anything for, if it starts inside the year ("3 January 2026").
    var historySince: String?
    var films: Int
    var episodes: Int
    var shows: Int
    var hours: Int
    /// True when hours come from running times (only "finished" is known), not from time really watched.
    var hoursFromRuntime: Bool
    var all: [YearTitle]
    var first: YearTitle?
    var last: YearTitle?
    var longest: YearTitle?
    var genres: [(String, Int)]
    var people: [YearPerson]
    /// Titles finished per month, January first (12 numbers).
    var months: [Int]
    var favourites: [YearTitle]
    var moments: [YearMoment]
    /// True when genres are known for most of the year's titles.
    var hasDetails: Bool
    /// True without a TMDB key: the people chapter needs one.
    var peopleNeedKey = false
    /// The opening picture: a favourite's backdrop, else a saved moment's frame, else the last title's.
    var cover: String? = nil

    static func == (a: YearReview, b: YearReview) -> Bool {
        a.year == b.year && a.historySince == b.historySince && a.films == b.films && a.episodes == b.episodes && a.shows == b.shows
            && a.hours == b.hours && a.all == b.all && a.genres.map(\.0) == b.genres.map(\.0) && a.genres.map(\.1) == b.genres.map(\.1)
            && a.people == b.people && a.months == b.months && a.favourites == b.favourites && a.moments == b.moments
            && a.hasDetails == b.hasDetails && a.peopleNeedKey == b.peopleNeedKey && a.cover == b.cover && a.first == b.first
            && a.last == b.last && a.longest == b.longest
    }
    func hash(into h: inout Hasher) { h.combine(year); h.combine(films); h.combine(episodes); h.combine(all) }

    var titles: Int { films + shows }
    var small: Bool { titles <= 5 }
    var empty: Bool { films == 0 && episodes == 0 }
    /// The busiest month (0 = January): needs 6+ titles in the year and 2+ in that month.
    var busiest: Int? {
        guard films + episodes >= 6, let m = months.indices.max(by: { months[$0] < months[$1] || (months[$0] == months[$1] && $0 > $1) }),
              months[m] >= 2 else { return nil }
        return m
    }
    var showMonths: Bool { busiest != nil }
    var showGenres: Bool { hasDetails && !genres.isEmpty && titles >= 5 }
    var showPeople: Bool { people.contains { $0.count >= 2 } }
    var showBookends: Bool { first != nil && last != nil && first?.id != last?.id && !small }
    var showLongHaul: Bool { !small && (longest?.minutes ?? 0) >= 150 }
    var showFavourites: Bool { !small && !favourites.isEmpty }
}

enum YearCalc {
    private static func imdb(_ key: String) -> String? {
        let id = String(key.split(separator: ":", omittingEmptySubsequences: false).first ?? "")
        return id.range(of: "^tt\\d{5,}$", options: .regularExpression) != nil ? id : nil
    }

    /// The record of finishes (each time a title was played to the end), IMDb titles only.
    static func fromFinishes(_ list: [Finish]) -> [Finished] {
        list.compactMap { f in
            guard let id = imdb(f.key), f.at > 0 else { return nil }
            return Finished(key: f.key, imdbId: id, episode: f.key.filter { $0 == ":" }.count == 2,
                            name: f.title.components(separatedBy: " · ").first ?? f.title, minutes: f.minutes, at: f.at)
        }
    }

    /// The year in the device's own time zone: 23:30 on 31 December is in that year, 00:30 on 1 January the next.
    static func yearOf(_ at: Int64, _ cal: Calendar) -> Int { cal.component(.year, from: Date(timeIntervalSince1970: Double(at) / 1000)) }

    /// Years with at least one finished title, newest first.
    static func years(_ f: [Finished], _ cal: Calendar) -> [Int] { Array(Set(f.map { yearOf($0.at, cal) })).sorted(by: >) }

    static func review(year: Int, calendar cal: Calendar, all: [Finished], library: [Title], favouriteIds: [String], moments: [Moment],
                       facts: [String: YearFacts], oldest: Int64?, tmdb: Bool, momentPicture: (String) -> String? = { _ in nil },
                       locale: Locale = Locale(identifier: "en_GB")) -> YearReview {
        // Each film or episode once a year, however often it was finished: its last finish that year.
        var lastOfKey: [String: Finished] = [:]
        for f in all where yearOf(f.at, cal) == year {
            if let o = lastOfKey[f.key], o.at >= f.at { continue }
            lastOfKey[f.key] = f
        }
        let inYear = lastOfKey.values.sorted { ($0.at, $0.key) < ($1.at, $1.key) }
        let films = inYear.filter { !$0.episode }
        let episodes = inYear.filter { $0.episode }
        var showIds: [String] = []
        for e in episodes where !showIds.contains(e.imdbId) { showIds.append(e.imdbId) }
        var titleIds: [String] = []
        for id in films.map(\.imdbId) + showIds where !titleIds.contains(id) { titleIds.append(id) }
        var firstAt: [String: Int64] = [:], lastAt: [String: Int64] = [:]
        for f in inYear {
            firstAt[f.imdbId] = min(firstAt[f.imdbId] ?? .max, f.at)
            lastAt[f.imdbId] = max(lastAt[f.imdbId] ?? .min, f.at)
        }
        let filmIds = Set(films.map(\.imdbId))
        func title(_ id: String) -> YearTitle {
            let f = facts[id]
            let isShow = showIds.contains(id) && !filmIds.contains(id)
            let name = f?.name ?? inYear.first { $0.imdbId == id }?.name ?? id
            let lib = library.first { $0.id == id }
            let mins = films.filter { $0.imdbId == id }.map(\.minutes).max().flatMap { $0 > 0 ? $0 : nil } ?? f?.runtimeMin
            return YearTitle(id: id, type: isShow ? .series : .movie, name: name, year: lib?.year,
                             poster: f?.poster ?? lib?.poster ?? "https://images.metahub.space/poster/medium/\(id)/img",
                             backdrop: f?.backdrop ?? lib?.background ?? "https://images.metahub.space/background/medium/\(id)/img",
                             minutes: mins)
        }
        let ordered = titleIds.sorted { (firstAt[$0] ?? 0) < (firstAt[$1] ?? 0) }.map(title)
        let minutes = inYear.reduce(0) { sum, e in sum + (e.minutes > 0 ? e.minutes : (!e.episode ? facts[e.imdbId]?.runtimeMin ?? 0 : 0)) }
        var months = Array(repeating: 0, count: 12)
        for f in inYear { months[cal.component(.month, from: Date(timeIntervalSince1970: Double(f.at) / 1000)) - 1] += 1 }
        let first = titleIds.min { (firstAt[$0] ?? 0) < (firstAt[$1] ?? 0) }.map(title)
        let last = titleIds.max { (lastAt[$0] ?? 0) < (lastAt[$1] ?? 0) }.map(title)
        let longest = films.filter { $0.minutes > 0 }.max { $0.minutes < $1.minutes }.map { f -> YearTitle in var t = title(f.imdbId); t.minutes = f.minutes; return t }

        let known = titleIds.compactMap { facts[$0] }
        var genreCount: [String: Int] = [:]
        for id in titleIds {
            var seen = Set<String>()
            for g in facts[id]?.genres ?? [] where seen.insert(g).inserted { genreCount[g, default: 0] += 1 }
        }
        let genres = genreCount.sorted { $0.value != $1.value ? $0.value > $1.value : $0.key < $1.key }.map { ($0.key, $0.value) }

        // People of the year's films (directors and the first five actors), counted once per film; only with TMDB.
        var people: [YearPerson] = []
        if tmdb {
            var order: [String] = []
            var counts: [String: (FactPerson, String, Int)] = [:]
            var filmOrder: [String] = []
            for f in films where !filmOrder.contains(f.imdbId) { filmOrder.append(f.imdbId) }
            for id in filmOrder {
                guard let f = facts[id] else { continue }
                var seen = Set<String>()
                for (p, role) in f.directors.map({ ($0, "Director") }) + f.cast.prefix(5).map({ ($0, "Actor") }) where seen.insert(p.name).inserted {
                    if let old = counts[p.name] { counts[p.name] = (old.0, old.1, old.2 + 1) }
                    else { counts[p.name] = (p, role, 1); order.append(p.name) }
                }
            }
            people = order.enumerated().compactMap { i, n -> (Int, YearPerson)? in
                guard let c = counts[n], c.0.id != nil else { return nil }
                return (i, YearPerson(name: c.0.name, count: c.2, role: c.1, photo: c.0.photo, tmdbId: c.0.id))
            }
            .sorted { a, b in
                if a.1.count != b.1.count { return a.1.count > b.1.count }
                let ra = a.1.role == "Director" ? 0 : 1, rb = b.1.role == "Director" ? 0 : 1
                return ra != rb ? ra < rb : a.0 < b.0
            }
            .map(\.1)
        }
        let favourites = favouriteIds.filter { titleIds.contains($0) }.map(title)
        let momentRows = moments.filter { yearOf($0.createdAt, cal) == year }.sorted { $0.createdAt > $1.createdAt }.map { m in
            YearMoment(id: m.id, title: m.title, time: Moment.clock(m.positionMs),
                       words: m.line.trimmingCharacters(in: .whitespaces).isEmpty ? m.note : m.line, picture: momentPicture(m.id))
        }
        var since: String?
        if let o = oldest {
            let d = Date(timeIntervalSince1970: Double(o) / 1000)
            if cal.component(.year, from: d) == year, (cal.ordinality(of: .day, in: .year, for: d) ?? 1) > 1 {
                let fmt = DateFormatter()
                fmt.locale = locale
                fmt.timeZone = cal.timeZone
                fmt.dateFormat = "d MMMM yyyy"
                since = fmt.string(from: d)
            }
        }
        let cover = favourites.last?.backdrop ?? momentRows.lazy.compactMap(\.picture).first ?? last?.backdrop
        return YearReview(year: year, historySince: since, films: Set(films.map(\.imdbId)).count, episodes: episodes.count, shows: showIds.count,
                          hours: (minutes + 30) / 60, hoursFromRuntime: true, all: ordered, first: first, last: last, longest: longest,
                          genres: genres, people: people, months: months, favourites: favourites, moments: momentRows,
                          hasDetails: !known.isEmpty && known.count * 2 >= titleIds.count, peopleNeedKey: !tmdb, cover: cover)
    }
}

/// The page's words (Android's YearInFilm texts).
enum YearText {
    static let months = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]

    static func spelled(_ n: Int) -> String {
        let w = ["no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"]
        return n >= 0 && n < w.count ? w[n] : String(n)
    }
    static func capital(_ s: String) -> String { s.prefix(1).uppercased() + s.dropFirst() }
    static func count(_ n: Int, _ one: String, _ many: String? = nil) -> String { "\(n) " + (n == 1 ? one : (many ?? one + "s")) }
    static func hm(_ min: Int) -> String { "\(min / 60) h \(min % 60) min" }

    /// The opening line: short, warm and specific to what's there.
    static func headline(_ r: YearReview) -> String {
        if r.empty { return "A quiet year at the pictures" }
        if r.small { return "\(capital(spelled(r.titles))) \(r.titles == 1 ? "story" : "stories"), chosen well" }
        if r.films >= 50 { return "A year spent in the dark, happily" }
        return "Your \(r.year) at the pictures"
    }

    /// The big numbers under the cover: (number, label).
    static func numbers(_ r: YearReview) -> [(String, String)] {
        var out: [(String, String)] = []
        if r.films > 0 { out.append((String(r.films), r.films == 1 ? "film" : "films")) }
        if r.episodes > 0 { out.append((String(r.episodes), (r.episodes == 1 ? "episode" : "episodes") + (r.shows > 0 ? " of \(count(r.shows, "show"))" : ""))) }
        if r.hours > 0 { out.append((String(r.hours), (r.hours == 1 ? "hour" : "hours") + (r.hoursFromRuntime ? ", estimated" : ""))) }
        return out
    }

    static func genreLine(_ r: YearReview) -> String {
        guard let (g, n) = r.genres.first else { return "" }
        return n * 2 >= r.titles ? "\(g), more than anything else" : "Mostly \(g), with room for others"
    }

    static func momentsTitle(_ n: Int) -> String { n == 1 ? "The one moment you saved" : "\(capital(spelled(n))) moments you saved" }

    /// The notes at the end of the page.
    static func colophon(_ r: YearReview, lookingUp: Bool) -> [String] {
        var l = ["Counted from this device's watch history" + (r.historySince.map { ", which starts on \($0)" } ?? "")
                 + ". Rewatches count once; titles you didn't finish aren't counted."]
        if r.hoursFromRuntime { l.append("Hours are worked out from running times.") }
        if !r.hasDetails && !r.empty {
            l.append(lookingUp ? "Looking up genres…" : "Genres appear once Dipash has been online with this page open; they're kept on the phone after that.")
        }
        if r.peopleNeedKey && r.films >= 4 { l.append("With a TMDB key (Settings) this page also shows the directors and actors you watched most.") }
        l.append("Your history stays on this device. Only the titles are looked up, for genres and people.")
        return l
    }
}

/// When Home offers Your Year in Film: December (this year) and January (the year just ended), if that year has at
/// least one finished title, until "Not now" for that year.
enum YearOffer {
    static func offered(_ d: Date, _ cal: Calendar) -> Int? {
        let c = cal.dateComponents([.year, .month], from: d)
        guard let y = c.year else { return nil }
        switch c.month { case 12: return y; case 1: return y - 1; default: return nil }
    }

    /// The year Library opens: in January the one just ended, otherwise this one (the page lists the others).
    static func latest(_ d: Date, _ cal: Calendar) -> Int {
        let c = cal.dateComponents([.year, .month], from: d)
        return (c.month == 1 ? -1 : 0) + (c.year ?? 2000)
    }

    /// The year the Home card offers now, or nil. Cheap: nothing outside December and January, newest finishes first.
    static func year(now: Date, calendar cal: Calendar, finishes: [Finish], dismissed: Set<Int>) -> Int? {
        guard let y = offered(now, cal), !dismissed.contains(y) else { return nil }
        return finishes.reversed().contains { $0.key.hasPrefix("tt") && $0.at > 0 && YearCalc.yearOf($0.at, cal) == y } ? y : nil
    }

    /// "Not now" choices, kept as "2025,2026".
    static func parse(_ s: String) -> Set<Int> { Set(s.split(separator: ",").compactMap { Int($0) }) }
    static func encode(_ s: Set<Int>) -> String { s.sorted().map(String.init).joined(separator: ",") }
}

/// The year's extra facts (genres from Cinemeta, no key; directors and cast from TMDB with the user's key), looked up
/// once per title and kept in one small file, so the page opens from the phone the next time.
actor YearFactsStore {
    typealias Details = @Sendable (TitleType, String) async -> YearFacts?
    typealias People = @Sendable (String) async -> (directors: [FactPerson], cast: [FactPerson])?
    private let file: URL
    private var memory: [String: YearFacts]?

    init(file: URL) { self.file = file }

    private func load() -> [String: YearFacts] {
        if let m = memory { return m }
        var out: [String: YearFacts] = [:]
        if let d = try? Data(contentsOf: file), let o = (try? JSONSerialization.jsonObject(with: d)) as? JSONObject {
            for (k, v) in o { if let f = v as? JSONObject { out[k] = YearFacts.from(f) } }
        }
        memory = out
        return out
    }

    private func save(_ map: [String: YearFacts]) {
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        var o: JSONObject = [:]
        for (k, v) in map { o[k] = v.json() }
        if let d = try? JSONSerialization.data(withJSONObject: o) { try? d.write(to: file, options: .atomic) }
    }

    func cached() -> [String: YearFacts] { load() }

    /// Which titles still need a lookup (films need their people too when `withPeople`), at most `max`.
    static func missing(_ titles: [(TitleType, String)], have: [String: YearFacts], withPeople: Bool, max: Int = 120) -> [(TitleType, String)] {
        var seen = Set<String>()
        return Array(titles.filter { seen.insert($0.1).inserted }.filter { t, id in
            guard let f = have[id] else { return true }
            return withPeople && t == .movie && !f.withPeople
        }.prefix(max))
    }

    /// Looks up titles not known yet, four at a time, saving after each group of eight (leaving the page part-way keeps
    /// what's done). Offline, keeps what it has.
    func fill(_ titles: [(TitleType, String)], withPeople: Bool, details: @escaping Details, people: People?) async -> [String: YearFacts] {
        var map = load()
        let todo = YearFactsStore.missing(titles, have: map, withPeople: withPeople && people != nil)
        guard !todo.isEmpty else { return map }
        var i = 0
        while i < todo.count {
            if Task.isCancelled { break }
            let group = Array(todo[i..<min(todo.count, i + 8)])
            i += 8
            var found: [(String, YearFacts)] = []
            for half in stride(from: 0, to: group.count, by: 4) {
                let part = Array(group[half..<min(group.count, half + 4)])
                let snapshot = map
                let got = await withTaskGroup(of: (String, YearFacts)?.self) { g -> [(String, YearFacts)] in
                    for (t, id) in part {
                        g.addTask {
                            var base: YearFacts
                            if let have = snapshot[id] { base = have } else if let d = await details(t, id) { base = d } else { return nil }
                            if withPeople, t == .movie, let people, let p = await people(id) {
                                base.directors = p.directors
                                base.cast = p.cast
                                base.withPeople = true
                            }
                            return (id, base)
                        }
                    }
                    var out: [(String, YearFacts)] = []
                    for await r in g { if let r { out.append(r) } }
                    return out
                }
                found += got
            }
            if !found.isEmpty {
                for (id, f) in found { map[id] = f }
                memory = map
                save(map)
            }
        }
        return map
    }
}
