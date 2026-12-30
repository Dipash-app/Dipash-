import Foundation

/// The last Home that loaded, kept in this device's cache folder so the next launch shows it at once while fresh rows
/// load (Android HomeFeedCache, 2.13.12). Catalogue data only (ids, names, artwork addresses, year, rating, genres, a
/// short overview), nothing personal and nothing sent anywhere. A copy that can't be read, has no rows, or is older
/// than 14 days is thrown away. Small blocking file access: call off the main thread.
struct HomeFeedCache {
    static let version = 1
    static let maxAgeMs: Int64 = 14 * 24 * 60 * 60 * 1000
    static let maxPerRow = 50
    static let maxOverview = 320

    struct Feeds: Equatable {
        var featured: [Title] = []
        var pick: Title?
        var movies: [Title] = []
        var series: [Title] = []
        var newThisYear: [Title] = []
        var topRated: [Title] = []
        /// The Daily Edition's day (local calendar day, `DailyLead.epochDay`) these rows and the banner's first slide
        /// were made for; nil in copies saved before the day was kept (such a copy gets a new lead).
        var day: Int?

        /// Whether there is anything to show.
        var hasRows: Bool { !featured.isEmpty || !movies.isEmpty || !series.isEmpty || !newThisYear.isEmpty || !topRated.isEmpty }
    }

    let file: URL
    var now: () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1000) }

    /// The saved Home, or nil when there is none worth showing (a bad, empty or too old copy is deleted).
    func read() -> Feeds? {
        guard let data = try? Data(contentsOf: file) else { return nil }
        guard let saved = try? JSONDecoder().decode(Stored.self, from: data), saved.v == Self.version else { drop(); return nil }
        let age = now() - saved.savedAt
        let feeds = Feeds(featured: saved.featured, pick: saved.pick, movies: saved.movies, series: saved.series,
                          newThisYear: saved.new, topRated: saved.top, day: saved.day)
        guard age >= 0, age <= Self.maxAgeMs, feeds.hasRows else { drop(); return nil }
        return feeds
    }

    /// Keeps `feeds` for the next launch (nothing when there are no rows). Written whole, then moved into place.
    func write(_ feeds: Feeds) {
        guard feeds.hasRows else { return }
        func trim(_ l: [Title]) -> [Title] { l.prefix(Self.maxPerRow).map(Self.slim) }
        let s = Stored(v: Self.version, savedAt: now(), featured: trim(feeds.featured), pick: feeds.pick.map(Self.slim),
                       movies: trim(feeds.movies), series: trim(feeds.series), new: trim(feeds.newThisYear), top: trim(feeds.topRated),
                       day: feeds.day)
        guard let data = try? JSONEncoder().encode(s) else { return }
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? data.write(to: file, options: .atomic)
    }

    func drop() { try? FileManager.default.removeItem(at: file) }

    /// Only what a card and the banner show: at most four genres and a short overview.
    static func slim(_ t: Title) -> Title {
        var c = t
        c.genres = Array(t.genres.prefix(4))
        c.overview = t.overview.map { String($0.prefix(maxOverview)) }
        return c
    }

    private struct Stored: Codable {
        var v: Int
        var savedAt: Int64
        var featured: [Title]
        var pick: Title?
        var movies: [Title]
        var series: [Title]
        var new: [Title]
        var top: [Title]
        var day: Int?
    }
}
