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

/// An official age rating: "UA 16+" (IN), "R" (US), "TV-MA", "15" (GB)… with the board's reasons where given.
struct ContentRating: Hashable {
    var code: String
    var country: String
    var reasons: [String] = []
    /// Set when the reasons come from another country's board (the rating's own board gave none).
    var reasonsCountry: String? = nil
    var reasonLine: String? { reasons.isEmpty ? nil : reasons.joined(separator: " · ") }
    /// "Violence · Strong", "Language"… (ContentAdvice).
    var advice: [ContentAdvice.Item] { ContentAdvice.parse(reasons) }
    /// The board that gave the rating: "CBFC", "BBFC", "MPA"…
    var board: String? { ContentAdvice.board(country, code: code) }
    /// When the warnings came from another board: its name (or country), so they aren't taken as this board's.
    var adviceSource: String? { reasonsCountry.flatMap { $0 == country ? nil : (ContentAdvice.board($0) ?? $0) } }
}

/// What the title page adds from TMDB in one request.
struct TmdbExtras {
    var cast: [Person] = []
    var directors: [Person] = []
    var rating: ContentRating?
    var creditScenes: CreditScenes?
    var recommendations: [TmdbRef] = []
    var similar: [TmdbRef] = []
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
        let e = try await extras(imdb: imdb, type: type)
        return (e.cast, e.directors)
    }

    /// Cast, makers, the age rating and (films) after-credits scenes, in one request.
    func extras(imdb: String, type: TitleType) async throws -> TmdbExtras {
        guard let id = try await tmdbId(imdb: imdb, type: type) else { return TmdbExtras() }
        let more = type == .movie ? "credits,release_dates,keywords,recommendations,similar" : "credits,content_ratings,recommendations,similar"
        let root = try await get("\(Tmdb.path(type))/\(id)", ["append_to_response": more])
        let c = Tmdb.parseCredits(root, type)
        let recs = Tmdb.parseRefs((root.obj("recommendations") ?? [:]).objs("results"), type)
        let recIds = Set(recs.map(\.tmdbId))
        let sim = Tmdb.parseRefs((root.obj("similar") ?? [:]).objs("results"), type).filter { !recIds.contains($0.tmdbId) }
        return TmdbExtras(cast: c.cast, directors: c.directors, rating: Tmdb.contentRating(root), creditScenes: Tmdb.creditScenes(root),
                          recommendations: recs, similar: sim)
    }

    /// For a player started without the title page: the age rating and after-credits scenes.
    func playerFacts(imdb: String, type: TitleType) async throws -> (rating: ContentRating?, scenes: CreditScenes?) {
        guard let id = try await tmdbId(imdb: imdb, type: type) else { return (nil, nil) }
        let more = type == .movie ? "release_dates,keywords" : "content_ratings"
        let root = try await get("\(Tmdb.path(type))/\(id)", ["append_to_response": more])
        return (Tmdb.contentRating(root), Tmdb.creditScenes(root))
    }

    /// "Who's in this" in the player: the cast of this episode (regulars and guest stars) or film, at most 40.
    func castFor(imdb: String, type: TitleType, episode: (season: Int, number: Int)?) async throws -> [Person] {
        guard let id = try await tmdbId(imdb: imdb, type: type) else { return [] }
        let path = (type == .movie || episode == nil) ? "\(Tmdb.path(type))/\(id)/credits"
            : "tv/\(id)/season/\(episode?.season ?? 1)/episode/\(episode?.number ?? 1)/credits"
        return Tmdb.parseCast(try await get(path))
    }

    static func parseCast(_ root: JSONObject) -> [Person] {
        var seen = Set<Int>()
        let people = (root.objs("cast") + root.objs("guest_stars")).compactMap { c -> Person? in
            guard let id = c.int("id"), let n = c.str("name"), seen.insert(id).inserted else { return nil }
            return Person(id: id, name: n, role: c.str("character"), photo: image(c.str("profile_path"), "w185"))
        }
        return Array(people.prefix(40))
    }

    static let ratingCountries = ["IN", "US", "GB"]

    /// Films or series in a TMDB result list, with posters only (a list of grey boxes helps nobody), at most 20.
    static func parseRefs(_ list: [JSONObject], _ type: TitleType) -> [TmdbRef] {
        var seen = Set<Int>()
        return list.compactMap { o -> TmdbRef? in
            guard let id = o.int("id"), let name = o.str("title") ?? o.str("name"), let poster = image(o.str("poster_path"), "w342"), seen.insert(id).inserted else { return nil }
            let date = o.str("release_date") ?? o.str("first_air_date")
            return TmdbRef(tmdbId: id, type: type, name: name, poster: poster, year: date.map { String($0.prefix(4)) }.flatMap { $0.isEmpty ? nil : $0 }, role: nil)
        }.prefix(20).map { $0 }
    }

    static func creditScenes(_ root: JSONObject) -> CreditScenes? {
        CreditScenes.from(keywordIds: (root.obj("keywords") ?? [:]).objs("keywords").compactMap { $0.int("id") })
    }

    /// India first, then the US, then the UK. Films prefer the theatrical release's rating.
    static func contentRating(_ root: JSONObject) -> ContentRating? {
        func clean(_ s: String?) -> String? { s.map { $0.trimmingCharacters(in: .whitespaces) }.flatMap { $0.isEmpty ? nil : $0 } }
        func reasons(_ o: JSONObject) -> [String] { ((o["descriptors"] as? [Any]) ?? []).compactMap { clean($0 as? String) } }
        var candidates: [ContentRating] = []
        // 3 theatrical, 4 digital, 5 physical, 6 TV, 2 limited, 1 premiere.
        let typeOrder = [3, 4, 5, 6, 2, 1]
        for c in (root.obj("release_dates") ?? [:]).objs("results") {
            guard let country = clean(c.str("iso_3166_1")) else { continue }
            let dates = c.objs("release_dates").filter { clean($0.str("certification")) != nil }
            let rank: (JSONObject) -> Int = { typeOrder.firstIndex(of: $0.int("type") ?? 1) ?? 9 }
            guard let best = dates.min(by: { rank($0) < rank($1) }), let code = clean(best.str("certification")) else { continue }
            candidates.append(ContentRating(code: code, country: country, reasons: reasons(best)))
        }
        for c in (root.obj("content_ratings") ?? [:]).objs("results") {
            guard let code = clean(c.str("rating")), let country = clean(c.str("iso_3166_1")) else { continue }
            candidates.append(ContentRating(code: code, country: country, reasons: reasons(c)))
        }
        guard var chosen = ratingCountries.lazy.compactMap({ k in candidates.first { $0.country == k } }).first else { return nil }
        // Many boards (US TV especially) list no reasons on TMDB: borrow the warnings another country gives.
        if chosen.reasons.isEmpty {
            let pool = ratingCountries.compactMap { k in candidates.first { $0.country == k } } + candidates
            if let b = pool.first(where: { !$0.reasons.isEmpty }) { chosen.reasons = b.reasons; chosen.reasonsCountry = b.country }
        }
        return chosen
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
        // Like Android: only people with a photo or a known-for title, at most 20; the line under the name is
        // what they're known for, else their department.
        let people = root.objs("results").compactMap { c -> Person? in
            guard let id = c.int("id"), let n = c.str("name") else { return nil }
            let known = c.objs("known_for").compactMap { $0.str("title") ?? $0.str("name") }.prefix(2).joined(separator: ", ")
            let photo = Tmdb.image(c.str("profile_path"), "w185")
            guard photo != nil || !known.isEmpty else { return nil }
            return Person(id: id, name: n, role: known.isEmpty ? c.str("known_for_department") : known, photo: photo)
        }
        return Array(people.prefix(20))
    }

    /// A plain GET for Discover's lists (Core/Browse.swift builds the path and query).
    func query(_ path: String, _ params: [String: String]) async throws -> JSONObject { try await get(path, params) }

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
