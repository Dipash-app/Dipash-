import Foundation

/// What a playback key ("tt0133093" or "tt0944947:1:2") means to Trakt.
struct TraktItem: Equatable {
    var imdbId: String
    var season: Int?
    var episode: Int?
    var isEpisode: Bool { season != nil && episode != nil }

    static func from(key: String) -> TraktItem? {
        let p = key.split(separator: ":", omittingEmptySubsequences: false).map(String.init)
        guard let imdb = p.first, imdb.range(of: "^tt\\d{5,10}$", options: .regularExpression) != nil else { return nil }
        if p.count == 1 { return TraktItem(imdbId: imdb) }
        guard p.count == 3, let s = Int(p[1]), let e = Int(p[2]) else { return nil }
        return TraktItem(imdbId: imdb, season: s, episode: e)
    }
}

struct TraktDeviceCode { let deviceCode: String; let userCode: String; let verificationUrl: URL; let interval: Int; let expiresAt: Date }
struct TraktWatched: Equatable { let key: String; let title: String; let type: TitleType }
struct TraktListed: Equatable { let imdbId: String; let type: TitleType; let title: String; let year: String? }

/// Trakt with the user's own API app (client id and secret from trakt.tv/oauth/applications), the same as
/// Dipash for Android and with the same Keychain names, so a Trakt sign-in moved over from Android works here.
/// Sign-in uses Trakt's device code. Credentials and tokens go only in headers and bodies, never in logs.
final class Trakt {
    static let kId = "trakt_client_id", kSecret = "trakt_client_secret"
    static let kAccess = "trakt_access", kRefresh = "trakt_refresh", kExpires = "trakt_expires", kUser = "trakt_user"
    let base: String
    private let secrets: SecretStore
    private let now: () -> Date
    private let lock = NSLock()
    private var refreshing: Task<String, Error>?

    init(secrets: SecretStore, base: String = "https://api.trakt.tv", now: @escaping () -> Date = Date.init) {
        self.secrets = secrets
        self.base = base
        self.now = now
    }

    var user: String? { secrets.get(Trakt.kAccess) == nil ? nil : (secrets.get(Trakt.kUser) ?? "Trakt") }
    var isConnected: Bool { secrets.get(Trakt.kAccess) != nil }
    var hasApp: Bool { secrets.get(Trakt.kId) != nil && secrets.get(Trakt.kSecret) != nil }

    func saveApp(clientId: String, clientSecret: String) throws {
        let id = clientId.trimmingCharacters(in: .whitespacesAndNewlines), sec = clientSecret.trimmingCharacters(in: .whitespacesAndNewlines)
        guard id.count >= 32, !id.contains(where: { $0.isWhitespace }) else { throw DipashError.message("That doesn't look like a Trakt Client ID") }
        guard sec.count >= 32, !sec.contains(where: { $0.isWhitespace }) else { throw DipashError.message("That doesn't look like a Trakt Client Secret") }
        secrets.put(Trakt.kId, id)
        secrets.put(Trakt.kSecret, sec)
    }

    func startSignIn() async throws -> TraktDeviceCode {
        guard let id = secrets.get(Trakt.kId) else { throw DipashError.message("Add your Trakt app's Client ID and Secret first") }
        let (_, any) = try await call("POST", "/oauth/device/code", ["client_id": id], auth: false)
        guard let o = any as? JSONObject, let dc = o.str("device_code"), let uc = o.str("user_code") else { throw DipashError.message("Trakt didn't give a code") }
        return TraktDeviceCode(deviceCode: dc, userCode: uc,
                               verificationUrl: URL(string: o.str("verification_url") ?? "") ?? URL(string: "https://trakt.tv/activate")!,
                               interval: o.int("interval") ?? 5, expiresAt: now().addingTimeInterval(Double(o.int64("expires_in") ?? 600)))
    }

    /// True once approved; false while waiting. Throws when the code is declined, used or expired.
    func checkSignIn(_ code: TraktDeviceCode) async throws -> Bool {
        guard now() < code.expiresAt else { throw DipashError.message("The code expired. Start again.") }
        let body: JSONObject = ["code": code.deviceCode, "client_id": secrets.get(Trakt.kId) ?? "", "client_secret": secrets.get(Trakt.kSecret) ?? ""]
        let (status, any) = try await call("POST", "/oauth/device/token", body, auth: false, allow: [400, 404, 409, 410, 418, 429])
        switch status {
        case 400, 429: return false
        case 404: throw DipashError.message("Trakt didn't recognise the code. Start again.")
        case 409: throw DipashError.message("That code was already used. Start again.")
        case 410: throw DipashError.message("The code expired. Start again.")
        case 418: throw DipashError.message("Sign-in was declined on Trakt")
        default: break
        }
        guard let o = any as? JSONObject else { throw DipashError.message("Trakt's answer wasn't readable") }
        try keepTokens(o)
        let settings = (try? await call("GET", "/users/settings"))?.1 as? JSONObject
        let me = settings?.obj("user")?.str("username")
        secrets.put(Trakt.kUser, me ?? "Trakt")
        return true
    }

    func signOut() { [Trakt.kAccess, Trakt.kRefresh, Trakt.kExpires, Trakt.kUser].forEach { secrets.remove($0) } }
    func forgetApp() { signOut(); secrets.remove(Trakt.kId); secrets.remove(Trakt.kSecret) }

    // ---------- scrobbling and history ----------

    enum Scrobble: String { case start, pause, stop }

    /// Tells Trakt what's playing. Trakt marks it watched itself when a stop comes at 80 % or more.
    func scrobble(key: String, _ action: Scrobble, progress: Double) async throws {
        guard let item = TraktItem.from(key: key) else { return }
        var body = Trakt.itemFields(item)
        body["progress"] = (min(100, max(0, progress)) * 100).rounded() / 100
        _ = try await call("POST", "/scrobble/\(action.rawValue)", body, allow: [409])
    }

    func setWatched(keys: [String], watched: Bool) async throws {
        let items = keys.compactMap(TraktItem.from(key:))
        guard !items.isEmpty else { return }
        _ = try await call("POST", watched ? "/sync/history" : "/sync/history/remove", Trakt.batch(items))
    }

    func setWatchlisted(imdbId: String, type: TitleType, listed: Bool) async throws {
        let body: JSONObject = [type == .movie ? "movies" : "shows": [["ids": ["imdb": imdbId]]]]
        _ = try await call("POST", listed ? "/sync/watchlist" : "/sync/watchlist/remove", body)
    }

    func watched(limit: Int = 5000) async throws -> [TraktWatched] {
        let movies = try await call("GET", "/sync/watched/movies").1 as? [Any] ?? []
        let shows = try await call("GET", "/sync/watched/shows").1 as? [Any] ?? []
        return Array(Trakt.parseWatched(movies: movies, shows: shows).prefix(limit))
    }

    func watchlist() async throws -> [TraktListed] {
        let movies = try await call("GET", "/sync/watchlist/movies").1 as? [Any] ?? []
        let shows = try await call("GET", "/sync/watchlist/shows").1 as? [Any] ?? []
        return Trakt.parseWatchlist(movies, .movie) + Trakt.parseWatchlist(shows, .series)
    }

    // ---------- parsing (tested without a server) ----------

    static func parseWatched(movies: [Any], shows: [Any]) -> [TraktWatched] {
        var out: [TraktWatched] = []
        for case let e as JSONObject in movies {
            guard let m = e.obj("movie"), let id = m.obj("ids")?.str("imdb") else { continue }
            out.append(TraktWatched(key: id, title: m.str("title") ?? id, type: .movie))
        }
        for case let o as JSONObject in shows {
            guard let show = o.obj("show"), let id = show.obj("ids")?.str("imdb") else { continue }
            let name = show.str("title") ?? id
            for s in o.objs("seasons") {
                guard let sn = s.int("number") else { continue }
                for ep in s.objs("episodes") {
                    guard let en = ep.int("number") else { continue }
                    out.append(TraktWatched(key: "\(id):\(sn):\(en)", title: "\(name) · S\(sn) E\(en)", type: .series))
                }
            }
        }
        return out
    }

    static func parseWatchlist(_ list: [Any], _ type: TitleType) -> [TraktListed] {
        list.compactMap { e in
            guard let o = e as? JSONObject, let m = o.obj(type == .movie ? "movie" : "show"), let id = m.obj("ids")?.str("imdb") else { return nil }
            return TraktListed(imdbId: id, type: type, title: m.str("title") ?? id, year: m.int("year").map(String.init) ?? m.str("year"))
        }
    }

    static func itemFields(_ item: TraktItem) -> JSONObject {
        if let s = item.season, let e = item.episode {
            return ["show": ["ids": ["imdb": item.imdbId]], "episode": ["season": s, "number": e]]
        }
        return ["movie": ["ids": ["imdb": item.imdbId]]]
    }

    static func batch(_ items: [TraktItem]) -> JSONObject {
        var o: JSONObject = [:]
        let movies = items.filter { !$0.isEpisode }
        if !movies.isEmpty { o["movies"] = movies.map { ["ids": ["imdb": $0.imdbId]] } }
        var showOrder: [String] = []
        var byShow: [String: [TraktItem]] = [:]
        for i in items where i.isEpisode {
            if byShow[i.imdbId] == nil { showOrder.append(i.imdbId) }
            byShow[i.imdbId, default: []].append(i)
        }
        if !showOrder.isEmpty {
            o["shows"] = showOrder.map { imdb -> JSONObject in
                var seasons: [Int] = []
                var eps: [Int: [Int]] = [:]
                for i in byShow[imdb] ?? [] {
                    if eps[i.season!] == nil { seasons.append(i.season!) }
                    eps[i.season!, default: []].append(i.episode!)
                }
                return ["ids": ["imdb": imdb], "seasons": seasons.map { ["number": $0, "episodes": (eps[$0] ?? []).map { ["number": $0] }] }]
            }
        }
        return o
    }

    // ---------- plumbing ----------

    private func keepTokens(_ o: JSONObject) throws {
        guard let access = o.str("access_token") else { throw DipashError.message("Trakt didn't give a token") }
        secrets.put(Trakt.kAccess, access)
        if let r = o.str("refresh_token") { secrets.put(Trakt.kRefresh, r) }
        let created = o.int64("created_at").map { Double($0) } ?? now().timeIntervalSince1970
        let life = Double(o.int64("expires_in") ?? 7_776_000)
        secrets.put(Trakt.kExpires, String(Int64((created + life) * 1000)))
    }

    /// Renews the access token a day before it runs out (they last three months). One renewal at a time.
    private func freshToken(force: Bool = false) async throws -> String {
        guard let access = secrets.get(Trakt.kAccess) else { throw DipashError.message("Sign in to Trakt in Settings → Sync & backup") }
        let expires = secrets.get(Trakt.kExpires).flatMap { Double($0) }.map { $0 / 1000 } ?? .greatestFiniteMagnitude
        if !force && now().timeIntervalSince1970 < expires - 86_400 { return access }
        guard let refresh = secrets.get(Trakt.kRefresh) else { return access }
        let task = refreshTask {
            Task { [self] in
                defer { clearRefresh() }
                let body: JSONObject = ["refresh_token": refresh, "client_id": secrets.get(Trakt.kId) ?? "", "client_secret": secrets.get(Trakt.kSecret) ?? "",
                                        "redirect_uri": "urn:ietf:wg:oauth:2.0:oob", "grant_type": "refresh_token"]
                let (status, any) = try await call("POST", "/oauth/token", body, auth: false, allow: [400, 401])
                guard status == 200, let o = any as? JSONObject else { signOut(); throw DipashError.message("Trakt signed you out. Sign in again in Settings.") }
                try keepTokens(o)
                return secrets.get(Trakt.kAccess) ?? ""
            }
        }
        return try await task.value
    }

    /// The renewal already running, or a new one.
    private func refreshTask(_ make: () -> Task<String, Error>) -> Task<String, Error> {
        lock.lock(); defer { lock.unlock() }
        if let t = refreshing { return t }
        let t = make()
        refreshing = t
        return t
    }

    private func clearRefresh() { lock.lock(); refreshing = nil; lock.unlock() }

    private func call(_ method: String, _ path: String, _ body: JSONObject? = nil, auth: Bool = true, allow: Set<Int> = [], retried: Bool = false) async throws -> (Int, Any?) {
        guard let id = secrets.get(Trakt.kId) else { throw DipashError.message("Add your Trakt app's Client ID and Secret first") }
        guard let url = URL(string: base + path) else { throw DipashError.message("Bad address") }
        var headers = ["Content-Type": "application/json", "trakt-api-version": "2", "trakt-api-key": id]
        if auth { headers["Authorization"] = "Bearer \(try await freshToken())" }
        let data = try body.map { try JSONSerialization.data(withJSONObject: $0) }
        let r: HTTP.Response
        do { r = try await HTTP.send(url, method: method, headers: headers, body: data, noCache: true) }
        catch { throw DipashError.message("Couldn't reach Trakt") }
        if r.code == 401 && auth && !retried {
            _ = try await freshToken(force: true)
            return try await call(method, path, body, auth: auth, allow: allow, retried: true)
        }
        if !(200...299).contains(r.code) && !allow.contains(r.code) {
            let msg: String
            switch r.code {
            case 401, 403: msg = "Trakt didn't accept the app's credentials or sign-in"
            case 420: msg = "Your Trakt account's list limit is reached"
            case 423: msg = "Your Trakt account is locked"
            case 429: msg = "Trakt asked to slow down. Try again in a minute."
            case 500...599: msg = "Trakt is having problems (\(r.code)). Try again later."
            default: msg = "Trakt answered \(r.code)"
            }
            throw DipashError.message(msg)
        }
        return (r.code, r.data.isEmpty ? nil : try? JSONSerialization.jsonObject(with: r.data, options: [.fragmentsAllowed]))
    }
}
