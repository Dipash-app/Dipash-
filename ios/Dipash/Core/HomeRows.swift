import Foundation

/// A small seeded random generator, so "a new set each day" is the same set all day.
struct SeededRandom: RandomNumberGenerator {
    private var state: UInt64
    init(_ seed: UInt64) { state = seed &+ 0x9E37_79B9_7F4A_7C15 }
    mutating func next() -> UInt64 {
        state = state &+ 0x9E37_79B9_7F4A_7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        return z ^ (z >> 31)
    }
}

/// The home carousel (Android `HeroPicker`): films and series with wide artwork, a new set every day, a new order each launch.
enum HeroPicker {
    static let count = 7
    static let series = 2

    static func pick(movies: [Title], series list: [Title], exclude: Set<String>, day: Int, seed: UInt64, count: Int = HeroPicker.count) -> [Title] {
        func eligible(_ l: [Title], _ top: Int) -> [Title] {
            var seen = Set<String>()
            return l.filter { $0.background != nil && !exclude.contains($0.id) && seen.insert($0.id).inserted }.prefix(top).map { $0 }
        }
        var rm = SeededRandom(UInt64(bitPattern: Int64(day)))
        var rs = SeededRandom(UInt64(bitPattern: Int64(day &* 31 &+ 7)))
        let m = eligible(movies, 30).shuffled(using: &rm)
        let s = eligible(list, 15).shuffled(using: &rs)
        let wantSeries = min(series, s.count)
        var chosen = Array(s.prefix(wantSeries)) + Array(m.prefix(max(0, count - wantSeries)))
        let rest = Array(s.dropFirst(wantSeries)) + Array(m.dropFirst(max(0, count - wantSeries)))
        chosen += rest.prefix(max(0, count - chosen.count))
        var seen = Set<String>()
        chosen = chosen.filter { seen.insert($0.id).inserted }
        var ro = SeededRandom(seed)
        return chosen.shuffled(using: &ro)
    }
}

/// The banner apart from where its titles come from (Android HeroLogic).
enum HeroLogic {
    /// Keeps the slide already on screen (`first`) where it is, so a newer banner never swaps it under the user.
    static func keepFirst(_ first: Title?, _ next: [Title], finished: Set<String>) -> [Title] {
        guard let f = first, !finished.contains(f.id), !next.isEmpty else { return next }
        return [f] + next.filter { $0.id != f.id }.prefix(HeroPicker.count - 1)
    }
}

/// A "Because you watched …" row (TMDB recommendations).
struct BecauseRow: Identifiable {
    var seed: String
    var items: [Title]
    var heading: String
    var id: String { heading }
    init(seed: String, items: [Title], heading: String? = nil) {
        self.seed = seed; self.items = items; self.heading = heading ?? "Because you watched \(seed)"
    }
}

enum HomePicks {
    /// "Picked for you": titles recommended for more than one seed, most shared first, then by rank. Seeds left out.
    static func picksFor(_ rows: [BecauseRow]) -> [Title] {
        guard rows.count >= 2 else { return [] }
        var score: [String: (Title, Double, Int)] = [:]
        var order = 0
        for r in rows {
            for (rank, t) in r.items.enumerated() {
                let old = score[t.id] ?? (t, 0, order)
                if score[t.id] == nil { order += 1 }
                score[t.id] = (old.0, old.1 + 1.0 + Double(max(0, 20 - rank)) / 40.0, old.2)
            }
        }
        let seeds = Set(rows.map(\.seed))
        return score.values.filter { $0.1 >= 2.0 && !seeds.contains($0.0.name) }
            .sorted { $0.1 != $1.1 ? $0.1 > $1.1 : $0.2 < $1.2 }.prefix(20).map { $0.0 }
    }

    /// Picked-for-you first (when it has 4+), then each seed's row without titles already shown (rows of 4+).
    static func rows(_ found: [BecauseRow]) -> [BecauseRow] {
        let picks = picksFor(found)
        var seen = Set(picks.map(\.id))
        let rest = found.map { r -> BecauseRow in
            var c = r; c.items = r.items.filter { seen.insert($0.id).inserted }; return c
        }.filter { $0.items.count >= 4 }
        return (picks.count >= 4 ? [BecauseRow(seed: "", items: picks, heading: "Picked for you")] : []) + rest
    }

    /// Up to three distinct seeds: the two most recently played titles, then the newest watchlist entries.
    static func seeds(progress: [Progress], watchlist: [Title]) -> [(type: TitleType, id: String, name: String)] {
        var out: [(type: TitleType, id: String, name: String)] = []
        var ids = Set<String>()
        for p in progress.sorted(by: { $0.updatedAt > $1.updatedAt }) {
            let id = String(p.key.split(separator: ":").first ?? "")
            guard id.hasPrefix("tt"), out.count < 3, !ids.contains(id) else { continue }
            ids.insert(id)
            out.append((p.key.contains(":") ? .series : .movie, id, p.title.name))
        }
        for t in watchlist.filter({ $0.isImdb && !ids.contains($0.id) }).prefix(2) {
            out.append((t.type, t.id, t.name))
        }
        return out
    }

}

/// Which episode to play next (Android `NextUp`).
enum NextUp {
    struct Pick: Equatable { var episode: Episode; var resume: Bool }

    /// Viewing order: regular seasons in order; specials aren't part of "next".
    static func order(_ episodes: [Episode]) -> [Episode] {
        episodes.filter { $0.season > 0 }.sorted { ($0.season, $0.number) < ($1.season, $1.number) }
    }

    /// (season, episode) from a library key "tt…:s:e".
    static func parts(_ key: String) -> (Int, Int)? {
        let p = key.split(separator: ":")
        guard p.count == 3, let s = Int(p[1]), let e = Int(p[2]) else { return nil }
        return (s, e)
    }

    static func watched(_ entries: [Progress]) -> Set<EpisodeKey> {
        Set(entries.filter { $0.finished }.compactMap { parts($0.key).map { EpisodeKey(season: $0.0, number: $0.1) } })
    }

    /// Nothing watched: the first episode (nil with `requireStarted`). Last one touched part-way: resume it.
    /// Otherwise the first unwatched aired episode after it, or nil when caught up.
    static func pick(_ episodes: [Episode], _ entries: [Progress], requireStarted: Bool = false, today: String) -> Pick? {
        let order = order(episodes)
        guard !order.isEmpty else { return nil }
        guard let latest = entries.filter({ parts($0.key) != nil }).max(by: { $0.updatedAt < $1.updatedAt }), let (ls, le) = parts(latest.key) else {
            return requireStarted ? nil : Pick(episode: order[0], resume: false)
        }
        let index = order.firstIndex { $0.season == ls && $0.number == le }
        if !latest.finished, let i = index { return Pick(episode: order[i], resume: latest.positionMs > 30_000) }
        let done = watched(entries)
        let after = order.dropFirst((index ?? -1) + 1)
        guard let next = after.first(where: { !done.contains(EpisodeKey(season: $0.season, number: $0.number)) }) else { return nil }
        if let r = next.released, r.count >= 10, String(r.prefix(10)) > today { return nil }
        return Pick(episode: next, resume: false)
    }

    static func today(_ d: Date = Date()) -> String {
        let f = DateFormatter()
        f.calendar = Calendar(identifier: .gregorian)
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f.string(from: d)
    }
}

struct EpisodeKey: Hashable { var season: Int; var number: Int }

/// Safe Story Mode (Android `SafeStory`): everything after the next episode to watch stays hidden, except watched ones.
enum SafeStory {
    static func hidden(_ episodes: [Episode], watched: Set<EpisodeKey>) -> Set<EpisodeKey> {
        let order = NextUp.order(episodes).map { EpisodeKey(season: $0.season, number: $0.number) }
        let next = (order.lastIndex { watched.contains($0) } ?? -1) + 1
        return Set(order.enumerated().filter { $0.offset > next && !watched.contains($0.element) }.map { $0.element })
    }
}

/// "1h 28m left" / "12m left" (Android `remainingLabel`).
func remainingLabel(_ ms: Int64) -> String {
    let m = max(1, ms / 60_000)
    return m >= 60 ? "\(m / 60)h \(m % 60)m left" : "\(m)m left"
}

/// Asks image hosts for a copy close to the shown size (Android `ImageUrls`).
enum ImageUrls {
    static let poster = 400
    static let backdrop = 1280
    private static let tmdbWidths = [92, 154, 185, 342, 500, 780, 1280]

    static func sized(_ url: String?, _ width: Int) -> String? {
        guard let url = url, width > 0 else { return url }
        if url.hasPrefix("https://m.media-amazon.com/images/M/"), let at = url.range(of: "@", options: .backwards) {
            let ext = (url as NSString).pathExtension.lowercased()
            if ["jpg", "jpeg", "png"].contains(ext) { return String(url[..<at.upperBound]) + "._V1_SX\(width).\(ext)" }
        }
        let tmdb = "https://image.tmdb.org/t/p/"
        if url.hasPrefix(tmdb) {
            let rest = url.dropFirst(tmdb.count)
            guard let slash = rest.firstIndex(of: "/") else { return url }
            let size = String(rest[..<slash])
            if size.hasPrefix("h") { return url }
            let w = tmdbWidths.first { $0 >= width } ?? 1280
            let have = size.hasPrefix("w") ? (Int(size.dropFirst()) ?? Int.max) : Int.max
            return have <= w ? url : tmdb + "w\(w)" + rest[slash...]
        }
        return url
    }

    /// Wait before retry `attempt` (0-based): 1.5 s, 3 s, 6 s, 12 s, then every 15 s (Android `ArtworkFallback.backoffMs`).
    static func backoffMs(_ attempt: Int) -> Int { min(15_000, 1500 << min(4, max(0, attempt))) }

    /// Retries of one picture while it stays on screen; it is tried again the next time it appears (Android
    /// `ArtworkFallback.MAX_RETRIES`). Endless retries spent battery and data on pictures that weren't coming.
    static let maxRetries = 4

    /// (IMDb id, "poster"/"background") for Cinemeta's artwork addresses.
    static func metahub(_ url: String?) -> (String, String)? {
        guard let u = url, u.hasPrefix("https://images.metahub.space/") else { return nil }
        let p = u.dropFirst("https://images.metahub.space/".count).split(separator: "/")
        guard p.count == 4, p[0] == "poster" || p[0] == "background", p[2].hasPrefix("tt"), p[3] == "img" else { return nil }
        return (String(p[2]), String(p[0]))
    }

    /// Two letters for a person without a photo.
    static func initials(_ name: String) -> String {
        name.split(separator: " ").prefix(2).compactMap { $0.first.map { String($0).uppercased() } }.joined()
    }
}

/// Add-on catalogs on Home and add-on details for titles Cinemeta doesn't know (kitsu:…).
enum AddonCatalogs {
    struct Row: Identifiable, Hashable {
        var base: String
        var catalogId: String
        var type: TitleType
        var name: String
        var addonName: String
        /// The manifest address as installed (Android's AddonCatalog.addonUrl).
        var manifestUrl: String = ""
        var id: String { "\(base)|\(type.rawValue)|\(catalogId)" }
        /// Android's catalogue key (name, id, type, manifest address joined by U+001F), so a Home layout from Android
        /// names the same rows here.
        var layoutKey: String { [name, catalogId, type.rawValue, manifestUrl].joined(separator: "\u{1F}") }
        /// Its row id in Organise Home rows.
        var rowId: String { HomeLayout.addonId(layoutKey) }
        var rowInfo: RowInfo { RowInfo(id: rowId, defaultName: name, from: addonName) }
        var url: URL? { URL(string: "\(base)/catalog/\(type.rawValue)/\(HTTP.enc(catalogId)).json") }
    }

    static let maxRows = 12

    /// Film and series catalogs from installed add-ons (not Cinemeta's own), at most 12 (the default Home order).
    static func rows(_ addons: [Addon]) -> [Row] { Array(all(addons).prefix(maxRows)) }

    /// Every film and series catalog from installed add-ons (Organise Home rows lists hidden ones too).
    static func all(_ addons: [Addon]) -> [Row] {
        var out: [Row] = []
        for a in addons where !a.base.contains("v3-cinemeta.strem.io") {
            for c in a.manifest.catalogs where c.browsable && (c.type == "movie" || c.type == "series") {
                guard let t = TitleType.from(c.type) else { continue }
                out.append(Row(base: a.base, catalogId: c.id, type: t, name: c.name, addonName: a.manifest.name, manifestUrl: a.url))
            }
        }
        return out
    }

    /// The first page of a catalog.
    static func page(_ row: Row) async throws -> [Title] {
        guard let u = row.url else { return [] }
        return try await HTTP.object(u).objs("metas").compactMap { Cinemeta.parseTitle($0, row.type) }
    }

    /// The first add-on that serves "meta" for this id answers with the details.
    static func details(_ addons: [Addon], type: TitleType, id: String) async throws -> TitleDetails {
        let able = addons.filter { $0.manifest.serves("meta", type: type.rawValue, id: id) && !$0.base.contains("v3-cinemeta.strem.io") }
        guard !able.isEmpty else { throw DipashError.message("None of your add-ons provides details for this title") }
        var last: Error = DipashError.message("No details for this title")
        for a in able {
            guard let url = URL(string: "\(a.base)/meta/\(type.rawValue)/\(HTTP.enc(id)).json") else { continue }
            do {
                let root = try await HTTP.object(url)
                if let meta = root.obj("meta"), let d = Cinemeta.parseDetails(meta, type) { return d }
            } catch { last = error }
        }
        throw last
    }
}
