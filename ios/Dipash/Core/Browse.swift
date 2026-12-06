import Foundation

/// One list Discover can show: a Cinemeta feed or an add-on's catalog.
struct CatalogChoice: Hashable, Identifiable {
    enum Source: Hashable { case cinemeta(Cinemeta.Feed), addon(base: String, id: String) }
    var source: Source
    var label: String
    var genres: [String]
    var id: String {
        switch source {
        case .cinemeta(let f): return "cinemeta:\(f.rawValue)"
        case .addon(let b, let i): return "\(b)|\(i)"
        }
    }
}

enum Browse {
    static let movieGenres = ["Action", "Adventure", "Animation", "Biography", "Comedy", "Crime", "Documentary", "Drama", "Family",
                              "Fantasy", "History", "Horror", "Mystery", "Romance", "Sci-Fi", "Sport", "Thriller", "War", "Western"]
    static let seriesGenres = movieGenres + ["Reality-TV", "Talk-Show", "Game-Show"]

    /// The lists for films or series: Cinemeta's, then each add-on's browsable catalogs of that type.
    static func choices(_ type: TitleType, addons: [Addon]) -> [CatalogChoice] {
        let genres = type == .movie ? movieGenres : seriesGenres
        var out = [
            CatalogChoice(source: .cinemeta(.top), label: "Popular", genres: genres),
            CatalogChoice(source: .cinemeta(.imdbRating), label: "Top rated", genres: genres),
        ]
        for a in addons where a.manifest.resources.contains(where: { $0.name == "catalog" }) || !a.manifest.catalogs.isEmpty {
            if a.base.contains("v3-cinemeta.strem.io") { continue }
            for c in a.manifest.catalogs where c.browsable && c.type == type.rawValue {
                out.append(CatalogChoice(source: .addon(base: a.base, id: c.id), label: "\(c.name) · \(a.manifest.name)", genres: c.genres))
            }
        }
        return out
    }

    static func years(now: Date = Date()) -> [Int] {
        let y = Calendar(identifier: .gregorian).component(.year, from: now)
        return Array((1950...y).reversed())
    }

    /// The address for one page. A year overrides the list (Cinemeta's year feed); genre narrows the list.
    static func url(_ choice: CatalogChoice, type: TitleType, genre: String?, year: Int?, skip: Int) -> URL? {
        var extras: [String] = []
        let path: String
        if let y = year {
            path = "\(Cinemeta.base)/catalog/\(type.rawValue)/year"
            extras.append("genre=\(y)")
        } else {
            switch choice.source {
            case .cinemeta(let f): path = "\(Cinemeta.base)/catalog/\(type.rawValue)/\(f.rawValue)"
            case .addon(let b, let i): path = "\(b)/catalog/\(type.rawValue)/\(HTTP.enc(i))"
            }
            if let g = genre { extras.append("genre=\(HTTP.enc(g))") }
        }
        if skip > 0 { extras.append("skip=\(skip)") }
        return URL(string: extras.isEmpty ? "\(path).json" : "\(path)/\(extras.joined(separator: "&")).json")
    }

    static func page(_ choice: CatalogChoice, type: TitleType, genre: String?, year: Int?, skip: Int) async throws -> [Title] {
        guard let u = url(choice, type: type, genre: genre, year: year, skip: skip) else { return [] }
        let root = try await HTTP.object(u)
        return root.objs("metas").compactMap { Cinemeta.parseTitle($0, type) }
    }
}
