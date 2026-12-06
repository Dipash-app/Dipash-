import Foundation

/// Cinemeta, Stremio's public catalog of films and series (IMDb ids). No key needed.
enum Cinemeta {
    static let base = "https://v3-cinemeta.strem.io"

    enum Feed: String { case top, imdbRating, year }

    static func catalog(_ type: TitleType, _ feed: Feed = .top, skip: Int = 0) async throws -> [Title] {
        let extra = skip > 0 ? "/skip=\(skip)" : ""
        return try await metas("\(base)/catalog/\(type.rawValue)/\(feed.rawValue)\(extra).json", type)
    }

    static func search(_ type: TitleType, _ query: String) async throws -> [Title] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return [] }
        return try await metas("\(base)/catalog/\(type.rawValue)/top/search=\(HTTP.enc(q)).json", type)
    }

    static func details(_ type: TitleType, _ id: String) async throws -> TitleDetails {
        guard let url = URL(string: "\(base)/meta/\(type.rawValue)/\(HTTP.enc(id)).json") else { throw DipashError.message("Bad id") }
        let root = try await HTTP.object(url)
        guard let meta = root.obj("meta"), let d = parseDetails(meta, type) else { throw DipashError.message("No details for this title") }
        return d
    }

    private static func metas(_ s: String, _ type: TitleType) async throws -> [Title] {
        guard let url = URL(string: s) else { return [] }
        let root = try await HTTP.object(url)
        return root.objs("metas").compactMap { parseTitle($0, type) }
    }

    static func parseTitle(_ o: JSONObject, _ fallback: TitleType) -> Title? {
        guard let id = o.str("imdb_id") ?? o.str("id"), let name = o.str("name") else { return nil }
        let imdb = id.hasPrefix("tt")
        return Title(
            id: id,
            type: TitleType.from(o.str("type")) ?? fallback,
            name: name,
            poster: o.str("poster") ?? (imdb ? "https://images.metahub.space/poster/medium/\(id)/img" : nil),
            background: o.str("background") ?? (imdb ? "https://images.metahub.space/background/medium/\(id)/img" : nil),
            logo: o.str("logo") ?? (imdb ? "https://images.metahub.space/logo/medium/\(id)/img" : nil),
            year: o.str("releaseInfo") ?? o.str("year"),
            rating: o.double("imdbRating").flatMap { $0 > 0 ? $0 : nil },
            genres: o.strings("genres").isEmpty ? o.strings("genre") : o.strings("genres"),
            overview: o.str("description")
        )
    }

    static func parseDetails(_ o: JSONObject, _ type: TitleType) -> TitleDetails? {
        guard let t = parseTitle(o, type) else { return nil }
        let episodes: [Episode] = o.objs("videos").compactMap { v in
            guard let id = v.str("id"), let s = v.int("season"), let n = v.int("episode") ?? v.int("number") else { return nil }
            return Episode(
                id: id, season: s, number: n,
                name: v.str("name") ?? v.str("title") ?? "Episode \(n)",
                overview: v.str("overview") ?? v.str("description"),
                thumbnail: v.str("thumbnail"),
                released: v.str("released").map { String($0.prefix(10)) }
            )
        }.sorted { ($0.season, $0.number) < ($1.season, $1.number) }
        return TitleDetails(
            title: t,
            runtime: o.str("runtime"),
            cast: Array(o.strings("cast").prefix(12)),
            directors: o.strings("director"),
            episodes: episodes,
            writers: o.strings("writer"),
            trailerYoutubeId: o.objs("trailers").lazy.compactMap { $0.str("source") }.first
                ?? o.objs("trailerStreams").lazy.compactMap { $0.str("ytId") }.first
        )
    }
}
