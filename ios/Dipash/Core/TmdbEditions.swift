import Foundation

/// A film found by `Tmdb.hiddenGems`, with how many TMDB votes it has (Android `Gem`).
struct HiddenGem: Hashable {
    var title: Title
    var votes: Int
    var popularity: Double
}

/// The TMDB calls the Journal's Home additions and the passport's stamps need (Android Tmdb.kt: `factsFor` with
/// credits, `hiddenGems`, the director's credits). Only ids go to TMDB.
extension Tmdb {
    /// Countries, language, year, release date, directors, rating, votes, backdrop and name of a title (films with
    /// their credits, in the same request).
    func passportFacts(_ type: TitleType, imdb: String) async throws -> PassportFacts? {
        guard let id = try await tmdbId(imdb: imdb, type: type) else { return nil }
        let path = (type == .movie ? "movie" : "tv") + "/\(id)"
        let root = try await query(path, type == .movie ? ["append_to_response": "credits"] : [:])
        return Tmdb.parsePassportFacts(root, type, id: id)
    }

    /// A title's details (films with credits) → the facts the passport and the Journal keep (pure, tested).
    static func parsePassportFacts(_ root: JSONObject, _ type: TitleType, id: Int) -> PassportFacts {
        let countries = type == .movie ? root.objs("production_countries").compactMap { $0.str("iso_3166_1") } : root.strings("origin_country")
        var seen = Set<String>()
        let date = root.str(type == .movie ? "release_date" : "first_air_date").flatMap { $0.count >= 10 ? String($0.prefix(10)) : nil }
        var ids = Set<Int>()
        let directors = (root.obj("credits") ?? [:]).objs("crew").filter { $0.str("job") == "Director" }.compactMap { o -> PassportDirector? in
            guard let i = o.int("id"), let n = o.str("name") else { return nil }
            return PassportDirector(id: i, name: n)
        }.filter { ids.insert($0.id).inserted }
        return PassportFacts(countries: countries.filter { seen.insert($0).inserted }, language: root.str("original_language"),
                             year: date.flatMap { Int($0.prefix(4)) }, release: date, directors: directors, tmdbId: id,
                             vote: root.double("vote_average").flatMap { $0 > 0 ? $0 : nil }, votes: root.int("vote_count"),
                             backdrop: Tmdb.image(root.str("backdrop_path"), "w1280"), name: root.str("title") ?? root.str("name"))
    }

    /// Films well rated by enough people that few have found (TMDB discover: average 7.3+, 300 to 4000 votes, best
    /// rated first, no documentaries or TV films). For The unexpected pick.
    func hiddenGems(page: Int) async throws -> [HiddenGem] {
        Tmdb.parseGems(try await query("discover/movie", [
            "sort_by": "vote_average.desc", "include_adult": "false", "page": String(page),
            "vote_average.gte": "7.3", "vote_count.gte": "300", "vote_count.lte": "4000", "without_genres": "99,10770",
        ]))
    }

    /// discover results → films with their vote counts (pure, tested).
    static func parseGems(_ root: JSONObject) -> [HiddenGem] {
        root.objs("results").compactMap { o -> HiddenGem? in
            guard let id = o.int("id"), let name = o.str("title") else { return nil }
            let t = Title(id: tmdbTitleId(.movie, id), type: .movie, name: name, poster: image(o.str("poster_path"), "w342"),
                          background: image(o.str("backdrop_path"), "w1280"), year: o.str("release_date").map { String($0.prefix(4)) },
                          rating: o.double("vote_average"), overview: o.str("overview"))
            return HiddenGem(title: t, votes: o.int("vote_count") ?? 0, popularity: o.double("popularity") ?? 0)
        }
    }

    /// Films a person directed with at least 100 TMDB votes, most popular first (their combined credits).
    func directedFilms(personId: Int) async throws -> [Title] {
        Tmdb.parseDirected(try await query("person/\(personId)/combined_credits", [:]))
    }

    static func parseDirected(_ root: JSONObject) -> [Title] {
        root.objs("crew").filter { $0.str("media_type") == "movie" && $0.str("job") == "Director" && ($0.int("vote_count") ?? 0) >= 100 }
            .enumerated().sorted { a, b in
                let pa = a.element.double("popularity") ?? 0, pb = b.element.double("popularity") ?? 0
                return pa != pb ? pa > pb : a.offset < b.offset
            }
            .compactMap { parseTitle($0.element, .movie) }
    }
}
