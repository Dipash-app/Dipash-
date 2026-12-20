import Foundation

/// What one TMDB request tells the Rabbit Hole about a film: the makers who are doors, its keywords, its collection
/// id and its IMDb id (for Beyond the Frame's subjects, settings and source work).
struct RabbitFilmFacts: Hashable {
    var crew: [Person] = []
    var keywords: [TmdbKeyword] = []
    var collectionId: Int? = nil
    var imdb: String? = nil
}

/// Per-session memory of the Rabbit Hole's TMDB answers (not kept on disk).
private final class RabbitTmdbMemo: @unchecked Sendable {
    static let shared = RabbitTmdbMemo()
    private let lock = NSLock()
    private var films: [String: RabbitFilmFacts] = [:]
    private var tagged: [Int: [Title]] = [:]
    func film(_ k: String) -> RabbitFilmFacts? { lock.lock(); defer { lock.unlock() }; return films[k] }
    func setFilm(_ k: String, _ v: RabbitFilmFacts) { lock.lock(); if films.count > 200 { films.removeAll() }; films[k] = v; lock.unlock() }
    func tag(_ k: Int) -> [Title]? { lock.lock(); defer { lock.unlock() }; return tagged[k] }
    func setTag(_ k: Int, _ v: [Title]) { lock.lock(); if tagged.count > 200 { tagged.removeAll() }; tagged[k] = v; lock.unlock() }
}

extension Tmdb {
    /// A film's (or series') credits, keywords and external ids in one request, kept for the session.
    func rabbitFilm(type: TitleType, tmdbId: Int) async throws -> RabbitFilmFacts {
        let key = "\(type.rawValue):\(tmdbId)"
        if let hit = RabbitTmdbMemo.shared.film(key) { return hit }
        let root = try await query("\(type == .movie ? "movie" : "tv")/\(tmdbId)", ["append_to_response": "credits,keywords,external_ids"])
        let f = Tmdb.parseRabbitFilm(root)
        RabbitTmdbMemo.shared.setFilm(key, f)
        return f
    }

    /// The most-voted films with a TMDB keyword (one request), kept for the session.
    func rabbitKeywordFilms(_ keywordId: Int) async throws -> [Title] {
        if let hit = RabbitTmdbMemo.shared.tag(keywordId) { return hit }
        let root = try await query("discover/movie", ["with_keywords": "\(keywordId)", "sort_by": "vote_count.desc", "include_adult": "false", "page": "1"])
        let list = root.objs("results").compactMap { Tmdb.parseTitle($0, .movie) }
        RabbitTmdbMemo.shared.setTag(keywordId, list)
        return list
    }

    /// The answer of `rabbitFilm` → its parts (pure, tested). Crew: one entry per person and door job, in TMDB's order.
    static func parseRabbitFilm(_ root: JSONObject) -> RabbitFilmFacts {
        let doorJobs = Set(RabbitDoors.jobs.map(\.job))
        var seen = Set<String>()
        let crew = (root.obj("credits") ?? [:]).objs("crew").compactMap { c -> Person? in
            guard let job = c.str("job"), doorJobs.contains(job), let id = c.int("id"), let n = c.str("name"), !n.isEmpty,
                  seen.insert("\(id)|\(job)").inserted else { return nil }
            return Person(id: id, name: n, role: job, photo: image(c.str("profile_path"), "w185"))
        }
        let imdb = (root.obj("external_ids")?.str("imdb_id") ?? root.str("imdb_id")).flatMap { $0.hasPrefix("tt") ? $0 : nil }
        return RabbitFilmFacts(crew: crew, keywords: DejaVu.parseKeywords(root), collectionId: root.obj("belongs_to_collection")?.int("id"), imdb: imdb)
    }
}
