import Foundation

enum TitleType: String, Codable, Hashable {
    case movie, series
    static func from(_ s: String?) -> TitleType? {
        switch s?.lowercased() {
        case "movie": return .movie
        case "series", "tv", "show": return .series
        default: return nil
        }
    }
}

struct Title: Identifiable, Hashable, Codable {
    var id: String
    var type: TitleType
    var name: String
    var poster: String?
    var background: String?
    var logo: String?
    var year: String?
    var rating: Double?
    var genres: [String] = []
    var overview: String?

    var isImdb: Bool { id.hasPrefix("tt") }
}

struct Episode: Identifiable, Hashable, Codable {
    /// The add-on video id, e.g. "tt0903747:1:2".
    var id: String
    var season: Int
    var number: Int
    var name: String
    var overview: String?
    var thumbnail: String?
    var released: String?

    var label: String { "S\(season) E\(number)" }
}

struct TitleDetails: Hashable {
    var title: Title
    var runtime: String?
    var cast: [String] = []
    var directors: [String] = []
    var episodes: [Episode] = []
    /// Writers from the catalog (shown with directors when there is no TMDB key).
    var writers: [String] = []
    /// The first YouTube trailer the catalog lists.
    var trailerYoutubeId: String? = nil

    var seasons: [Int] {
        let all = Set(episodes.map { $0.season })
        // Specials (season 0) go last.
        return all.filter { $0 > 0 }.sorted() + (all.contains(0) ? [0] : [])
    }
}

/// Loose JSON helpers: add-ons send numbers as strings and strings as numbers.
typealias JSONObject = [String: Any]

extension Dictionary where Key == String, Value == Any {
    func str(_ k: String) -> String? {
        switch self[k] {
        case let s as String: return s.isEmpty ? nil : s
        case let n as NSNumber: return n.stringValue
        default: return nil
        }
    }
    func int(_ k: String) -> Int? {
        switch self[k] {
        case let n as NSNumber: return n.intValue
        case let s as String: return Int(s)
        default: return nil
        }
    }
    func int64(_ k: String) -> Int64? {
        switch self[k] {
        case let n as NSNumber: return n.int64Value
        case let s as String: return Int64(s)
        default: return nil
        }
    }
    func double(_ k: String) -> Double? {
        switch self[k] {
        case let n as NSNumber: return n.doubleValue
        case let s as String: return Double(s)
        default: return nil
        }
    }
    func bool(_ k: String) -> Bool? {
        switch self[k] {
        case let b as Bool: return b
        case let n as NSNumber: return n.boolValue
        case let s as String: return s == "true" ? true : (s == "false" ? false : nil)
        default: return nil
        }
    }
    func obj(_ k: String) -> JSONObject? { self[k] as? JSONObject }
    func arr(_ k: String) -> [Any] { self[k] as? [Any] ?? [] }
    func objs(_ k: String) -> [JSONObject] { arr(k).compactMap { $0 as? JSONObject } }
    func strings(_ k: String) -> [String] {
        if let a = self[k] as? [Any] { return a.compactMap { $0 as? String } }
        if let s = self[k] as? String { return s.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty } }
        return []
    }
}

enum DipashError: LocalizedError {
    case message(String)
    case http(Int, String)
    var errorDescription: String? {
        switch self {
        case .message(let m): return m
        case .http(_, let m): return m
        }
    }
}
