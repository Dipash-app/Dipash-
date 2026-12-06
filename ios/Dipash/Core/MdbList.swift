import Foundation

/// One site's score, already written the way that site shows it ("7.8", "92%", "74").
struct ExternalRating: Hashable {
    var source: RatingSource
    var value: Double
    var display: String
}

enum RatingSource: String, CaseIterable {
    case imdb, tmdb, tomatoes, popcorn, metacritic, letterboxd, trakt, myanimelist

    var label: String {
        switch self {
        case .imdb: return "IMDb"
        case .tmdb: return "TMDB"
        case .tomatoes: return "Rotten Tomatoes"
        case .popcorn: return "Audience"
        case .metacritic: return "Metacritic"
        case .letterboxd: return "Letterboxd"
        case .trakt: return "Trakt"
        case .myanimelist: return "MyAnimeList"
        }
    }

    var short: String {
        switch self {
        case .tomatoes: return "RT"
        case .popcorn: return "Audience"
        case .myanimelist: return "MAL"
        default: return label
        }
    }
}

/// MDBList with the user's own key: one call gives IMDb, TMDB, Rotten Tomatoes, Metacritic, Letterboxd,
/// Trakt and MyAnimeList scores. The key stays in the Keychain and is never logged or cached with a request.
final class MdbList {
    static let keyName = "mdblist_key"
    static let storeSeconds: TimeInterval = 7 * 24 * 3600
    let base: String
    private let secrets: SecretStore
    private let dir: URL?
    private var cache: [String: [ExternalRating]] = [:]
    private var order: [String] = []
    private let lock = NSLock()

    init(secrets: SecretStore, dir: URL? = nil, base: String = "https://api.mdblist.com") {
        self.secrets = secrets
        self.dir = dir
        self.base = base
    }

    var isConnected: Bool { (secrets.get(MdbList.keyName) ?? "").isEmpty == false }

    /// Checks the key with MDBList before saving it.
    func connect(_ key: String) async throws {
        let k = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard k.count >= 10, !k.contains(where: { $0.isWhitespace }) else { throw DipashError.message("That doesn't look like an MDBList API key") }
        _ = try await get("user", key: k)
        secrets.put(MdbList.keyName, k)
    }

    func signOut() {
        secrets.remove(MdbList.keyName)
        lock.lock(); cache = [:]; order = []; lock.unlock()
    }

    /// Scores for an IMDb id in a fixed order; empty when MDBList has none.
    func ratings(_ type: TitleType, _ imdb: String) async throws -> [ExternalRating] {
        let k = "\(type.rawValue):\(imdb)"
        if let hit = memory(k) { return hit }
        // Scores change slowly: a copy from the last 7 days shows at once, with no request.
        let file = dir?.appendingPathComponent("\(type.rawValue)_\(imdb.filter { $0.isLetter || $0.isNumber }).json")
        if let f = file, let attrs = try? FileManager.default.attributesOfItem(atPath: f.path),
           let mod = attrs[.modificationDate] as? Date, Date().timeIntervalSince(mod) < MdbList.storeSeconds,
           let d = try? Data(contentsOf: f), let o = (try? JSONSerialization.jsonObject(with: d)) as? JSONObject {
            let list = MdbList.parse(o)
            if !list.isEmpty { remember(k, list); return list }
        }
        let root = try await get("imdb/\(type == .movie ? "movie" : "show")/\(HTTP.enc(imdb))")
        let list = MdbList.parse(root)
        remember(k, list)
        if let f = file, !list.isEmpty {
            // Only the scores are kept, never the request (which carries the key).
            try? FileManager.default.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true)
            if let d = try? JSONSerialization.data(withJSONObject: ["ratings": root["ratings"] ?? []]) { try? d.write(to: f, options: .atomic) }
        }
        return list
    }

    private func memory(_ k: String) -> [ExternalRating]? { lock.lock(); defer { lock.unlock() }; return cache[k] }

    private func remember(_ k: String, _ v: [ExternalRating]) {
        lock.lock(); defer { lock.unlock() }
        if cache[k] == nil { order.append(k) }
        cache[k] = v
        while order.count > 200 { cache[order.removeFirst()] = nil }
    }

    private func get(_ path: String, key: String? = nil) async throws -> JSONObject {
        guard let k = key ?? secrets.get(MdbList.keyName), !k.isEmpty else { throw DipashError.message("Add your MDBList key in Settings → Metadata") }
        guard var comps = URLComponents(string: "\(base)/\(path)") else { throw DipashError.message("Bad address") }
        comps.queryItems = [URLQueryItem(name: "apikey", value: k)]
        guard let url = comps.url else { throw DipashError.message("Bad address") }
        let r: HTTP.Response
        do { r = try await HTTP.send(url, headers: ["Accept": "application/json"], noCache: true) }
        // Never pass the error text on: it can contain the address, and with it the key.
        catch { throw DipashError.message("Couldn't reach MDBList. Check your connection.") }
        let root = (try? JSONSerialization.jsonObject(with: r.data)) as? JSONObject
        switch r.code {
        case 401, 403: throw DipashError.message("MDBList didn't accept this key")
        case 404: throw DipashError.message("Not found on MDBList")
        case 429: throw DipashError.message("MDBList's daily limit is used up. Ratings return tomorrow.")
        default: break
        }
        guard (200...299).contains(r.code), let o = root else { throw DipashError.message("MDBList error (\(r.code))") }
        if o["error"] is String { throw DipashError.message("MDBList didn't accept this key") }
        return o
    }

    static func parse(_ root: JSONObject) -> [ExternalRating] {
        var seen = Set<RatingSource>()
        let list = root.objs("ratings").compactMap { o -> ExternalRating? in
            guard let src = RatingSource(rawValue: o.str("source") ?? ""), let v = o.double("value"), v > 0 else { return nil }
            return ExternalRating(source: src, value: v, display: format(src, v))
        }
        let all = RatingSource.allCases
        return list.filter { seen.insert($0.source).inserted }
            .sorted { all.firstIndex(of: $0.source)! < all.firstIndex(of: $1.source)! }
    }

    static func format(_ src: RatingSource, _ v: Double) -> String {
        switch src {
        case .imdb, .myanimelist, .letterboxd: return String(format: "%.1f", v)
        // Some come as 0–10, others as 0–100: show all of these as a percentage.
        case .tmdb, .trakt, .tomatoes, .popcorn: return "\(Int(v <= 10 ? v * 10 : v))%"
        case .metacritic: return "\(Int(v))"
        }
    }
}
