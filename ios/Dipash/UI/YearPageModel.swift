import SwiftUI

// Shared by the iPhone (YearInFilmPage) and the Apple TV (TVYearInFilmPage).

/// Opens Your Year in Film for a year (registered with the title destinations).
struct YearLink: Hashable { let year: Int }

/// Works the page out when it opens (never on Home): first from what's on the phone, then once more after genres and
/// people are looked up. Nothing is sent anywhere but the title lookups (Cinemeta; TMDB with the user's key).
@MainActor
final class YearPageModel: ObservableObject {
    @Published var review: YearReview?
    @Published var years: [Int] = []
    @Published var looking = false
    private var job: Task<Void, Never>?

    func show(_ year: Int, app: AppModel) {
        job?.cancel()
        let cal = Calendar.current
        let all = YearCalc.fromFinishes(app.library.finishes)
        let library = app.library.watchlist + app.library.favourites
        let favourites = app.library.favourites.map(\.id)
        let moments = app.momentList
        let oldest = app.library.oldestHistoryMs
        let key = app.tmdbConnected
        let tmdb = app.tmdb
        let store = app.yearFacts
        let momentDir = app.moments
        var pictures: [String: String] = [:]
        for m in moments where YearCalc.yearOf(m.createdAt, cal) == year {
            let f = momentDir.picture(m.id)
            if FileManager.default.fileExists(atPath: f.path) { pictures[m.id] = f.absoluteString }
        }
        let pics = pictures
        var ys = YearCalc.years(all, cal)
        if !ys.contains(year) { ys.append(year); ys.sort(by: >) }
        years = ys
        let calc: @Sendable ([String: YearFacts]) -> YearReview = { facts in
            YearCalc.review(year: year, calendar: cal, all: all, library: library, favouriteIds: favourites, moments: moments,
                            facts: facts, oldest: oldest, tmdb: key, momentPicture: { pics[$0] }, locale: .current)
        }
        let wanted: [(TitleType, String)] = all.filter { YearCalc.yearOf($0.at, cal) == year }.map { ($0.episode ? .series : .movie, $0.imdbId) }
        job = Task {
            let cached = await store.cached()
            let first = await Task.detached(priority: .userInitiated) { calc(cached) }.value
            guard !Task.isCancelled else { return }
            review = first
            looking = true
            let filled = await store.fill(wanted, withPeople: key, details: YearPageModel.details, people: key ? YearPageModel.people(tmdb) : nil)
            guard !Task.isCancelled else { return }
            let second = await Task.detached(priority: .userInitiated) { calc(filled) }.value
            guard !Task.isCancelled else { return }
            review = second
            looking = false
        }
    }

    /// Genres, artwork and running time from Cinemeta (no key needed).
    nonisolated static let details: YearFactsStore.Details = { type, id in
        guard let d = try? await Cinemeta.details(type, id) else { return nil }
        return YearFacts(name: d.title.name, genres: d.title.genres, poster: d.title.poster, backdrop: d.title.background,
                         runtimeMin: YearFacts.minutes(d.runtime))
    }

    /// Directors and the first actors from TMDB, with the user's key.
    nonisolated static func people(_ tmdb: Tmdb) -> YearFactsStore.People {
        { id in
            guard let c = try? await tmdb.credits(imdb: id, type: .movie) else { return nil }
            return (c.directors.map { FactPerson(id: $0.id, name: $0.name, photo: $0.photo) },
                    c.cast.prefix(8).map { FactPerson(id: $0.id, name: $0.name, photo: $0.photo) })
        }
    }
}
