import Foundation

/// A person in the credits.
struct Person: Identifiable, Hashable {
    var id: Int            // TMDB person id
    var name: String
    var role: String?      // character, or "Director"
    var photo: String?
}

/// A film or series from TMDB, opened by resolving its IMDb id first.
struct TmdbRef: Identifiable, Hashable {
    var tmdbId: Int
    var type: TitleType
    var name: String
    var poster: String?
    var year: String?
    var role: String?
    var id: String { "\(type.rawValue):\(tmdbId)" }
}

struct PersonDetails: Hashable {
    var person: Person
    var biography: String?
    var born: String?
    var place: String?
    var knownFor: String?
    var credits: [TmdbRef]
}

/// TMDB with the user's own key (v3 key or v4 read token), kept in the Keychain. Only used when a key is added.
final class Tmdb {
    static let keyName = "tmdb_key"
    let base = "https://api.themoviedb.org/3"
    private let secrets: SecretStore
    private var idCache: [String: Int] = [:]
    private let lock = NSLock()

    init(secrets: SecretStore) { self.secrets = secrets }

    var isConnected: Bool { (secrets.get(Tmdb.keyName) ?? "").isEmpty == false }

    func connect(_ key: String) async throws {
        let k = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !k.isEmpty else { throw DipashError.message("Paste your TMDB key first") }
        _ = try await get("configuration", key: k)
        secrets.put(Tmdb.keyName, k)
    }

    func signOut() { secrets.remove(Tmdb.keyName) }

    static func image(_ path: String?, _ size: String) -> String? {
        guard let p = path, !p.isEmpty else { return nil }
        return "https://image.tmdb.org/t/p/\(size)\(p)"
    }

    private static func path(_ t: TitleType) -> String { t == .movie ? "movie" : "tv" }

    private func cachedId(_ k: String) -> Int? { lock.lock(); defer { lock.unlock() }; return idCache[k] }
    private func storeId(_ k: String, _ v: Int) { lock.lock(); idCache[k] = v; lock.unlock() }

    func tmdbId(imdb: String, type: TitleType) async throws -> Int? {
        let ck = "\(type.rawValue):\(imdb)"
        if let h = cachedId(ck) { return h }
        let root = try await get("find/\(HTTP.enc(imdb))", ["external_source": "imdb_id"])
        let list = root.objs(type == .movie ? "movie_results" : "tv_results")
        guard let id = list.first?.int("id") else { return nil }
        storeId(ck, id)
        return id
    }

    /// Cast with photos and directors (creators for series).
    func credits(imdb: String, type: TitleType) async throws -> (cast: [Person], directors: [Person]) {
        guard let id = try await tmdbId(imdb: imdb, type: type) else { return ([], []) }
        let root = try await get("\(Tmdb.path(type))/\(id)", ["append_to_response": "credits"])
        return Tmdb.parseCredits(root, type)
    }

    static func parseCredits(_ root: JSONObject, _ type: TitleType) -> (cast: [Person], directors: [Person]) {
        let credits = root.obj("credits") ?? [:]
        let cast = credits.objs("cast").prefix(20).compactMap { c -> Person? in
            guard let id = c.int("id"), let n = c.str("name") else { return nil }
            return Person(id: id, name: n, role: c.str("character"), photo: image(c.str("profile_path"), "w185"))
        }
        var directors = credits.objs("crew").filter { $0.str("job") == "Director" }.compactMap { c -> Person? in
            guard let id = c.int("id"), let n = c.str("name") else { return nil }
            return Person(id: id, name: n, role: "Director", photo: image(c.str("profile_path"), "w185"))
        }
        if type == .series {
            directors = root.objs("created_by").compactMap { c in
                guard let id = c.int("id"), let n = c.str("name") else { return nil }
                return Person(id: id, name: n, role: "Creator", photo: image(c.str("profile_path"), "w185"))
            }
        }
        var seen = Set<Int>()
        return (Array(cast), directors.filter { seen.insert($0.id).inserted })
    }

    func person(_ id: Int) async throws -> PersonDetails {
        let root = try await get("person/\(id)", ["append_to_response": "combined_credits"])
        guard let p = Tmdb.parsePerson(root) else { throw DipashError.message("No details for this person") }
        return p
    }

    static func parsePerson(_ o: JSONObject) -> PersonDetails? {
        guard let id = o.int("id"), let name = o.str("name") else { return nil }
        let cc = o.obj("combined_credits") ?? [:]
        var seen = Set<String>()
        let all = (cc.objs("cast") + cc.objs("crew")).compactMap { c -> (TmdbRef, Double)? in
            guard let tid = c.int("id"), let type = mediaType(c.str("media_type")),
                  let n = c.str("title") ?? c.str("name") else { return nil }
            let date = c.str("release_date") ?? c.str("first_air_date")
            let ref = TmdbRef(tmdbId: tid, type: type, name: n, poster: image(c.str("poster_path"), "w342"),
                              year: date.map { String($0.prefix(4)) }.flatMap { $0.isEmpty ? nil : $0 },
                              role: c.str("character").flatMap { $0.isEmpty ? nil : $0 } ?? c.str("job"))
            // Talk shows and award shows crowd out the real work.
            if type == .series, let g = c["genre_ids"] as? [Any], g.compactMap({ ($0 as? NSNumber)?.intValue }).contains(where: { [10767, 10763].contains($0) }) { return nil }
            return (ref, c.double("popularity") ?? 0)
        }
        let credits = all.sorted { $0.1 > $1.1 }.map { $0.0 }.filter { seen.insert($0.id).inserted }
        return PersonDetails(
            person: Person(id: id, name: name, role: nil, photo: image(o.str("profile_path"), "h632")),
            biography: o.str("biography"), born: o.str("birthday"), place: o.str("place_of_birth"),
            knownFor: o.str("known_for_department"), credits: credits
        )
    }

    static func mediaType(_ s: String?) -> TitleType? {
        switch s { case "movie": return .movie; case "tv": return .series; default: return nil }
    }

    func imdbId(_ ref: TmdbRef) async throws -> String? {
        let root = try await get("\(Tmdb.path(ref.type))/\(ref.tmdbId)/external_ids")
        return root.str("imdb_id")
    }

    func searchPeople(_ q: String) async throws -> [Person] {
        let root = try await get("search/person", ["query": q, "include_adult": "false"])
        return root.objs("results").prefix(12).compactMap { c in
            guard let id = c.int("id"), let n = c.str("name") else { return nil }
            return Person(id: id, name: n, role: c.str("known_for_department"), photo: Tmdb.image(c.str("profile_path"), "w185"))
        }
    }

    // The key goes in a header (v4 token) or the query (v3 key); neither is ever logged.
    private func get(_ path: String, _ query: [String: String] = [:], key: String? = nil) async throws -> JSONObject {
        guard let k = key ?? secrets.get(Tmdb.keyName), !k.isEmpty else { throw DipashError.message("Add your TMDB key in Settings → Metadata") }
        let bearer = k.hasPrefix("eyJ")
        guard var comps = URLComponents(string: "\(base)/\(path)") else { throw DipashError.message("Bad address") }
        var items = query.map { URLQueryItem(name: $0.key, value: $0.value) }
        if !bearer { items.append(URLQueryItem(name: "api_key", value: k)) }
        if !items.isEmpty { comps.queryItems = items }
        guard let url = comps.url else { throw DipashError.message("Bad address") }
        let r = try await HTTP.send(url, headers: bearer ? ["Authorization": "Bearer \(k)", "Accept": "application/json"] : ["Accept": "application/json"])
        if r.code == 401 { throw DipashError.message("TMDB didn't accept that key") }
        guard (200...299).contains(r.code) else { throw DipashError.message("TMDB answered \(r.code)") }
        guard let o = (try? JSONSerialization.jsonObject(with: r.data)) as? JSONObject else { throw DipashError.message("Unexpected answer from TMDB") }
        return o
    }
}
