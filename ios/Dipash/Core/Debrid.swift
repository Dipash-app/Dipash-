import Foundation

struct DebridUser: Hashable {
    var name: String
    var premium: Bool
    var expires: String?
    var plan: String?
    /// Real-Debrid fidelity points.
    var points: Int? = nil
}

/// Which connected service handles torrents when several are (Android `DebridRegistry.active` with `preferredDebrid`).
/// Tags are the iOS service ids: "TB", "RD", "AD", "PM"; the saved choice is Android's lower-case id.
enum DebridChoice {
    static let order = ["TB", "RD", "AD", "PM"]
    /// The order the "Use for torrents" chooser lists them in (Android's Settings order).
    static let menuOrder = ["RD", "TB", "AD", "PM"]

    /// The chosen service if it is connected, else the first connected one (TorBox first).
    static func active(preferred: String, connected: [String]) -> String? {
        let p = preferred.uppercased()
        if !p.isEmpty, connected.contains(p) { return p }
        return order.first { connected.contains($0) }
    }

    /// The service asked which torrents are cached. With a choice made, only that service, and only if it can tell
    /// (TorBox, Premiumize), so ⚡ marks always describe the service that will play the torrent. Without one,
    /// TorBox, else Premiumize.
    static func cacheChecker(preferred: String, connected: [String]) -> String? {
        let canTell = ["TB", "PM"]
        let p = preferred.uppercased()
        if !p.isEmpty, connected.contains(p) { return canTell.contains(p) ? p : nil }
        return canTell.first { connected.contains($0) }
    }
}

enum ResolveProgress { case adding; case downloading(String, Int) }

/// A debrid account that turns a torrent (by info hash) into a direct, streamable link.
protocol DebridService: AnyObject {
    var id: String { get }       // "TB", "RD": the same tags add-ons use
    var name: String { get }
    var isConnected: Bool { get }
    func resolve(infoHash: String, fileIdx: Int?, filename: String?, episode: (Int, Int)?, want: StreamMatch.Expected?, progress: @escaping (ResolveProgress) -> Void) async throws -> String
    /// Hashes already cached, or nil when the service can't say.
    func cachedHashes(_ hashes: [String]) async -> Set<String>?
}

struct DebridFile { let id: Int; let path: String; let bytes: Int64 }

enum DebridFiles {
    static func isVideo(_ path: String) -> Bool {
        StreamInfo.has(path, #"\.(mkv|mp4|m4v|avi|mov|webm|ts|m2ts|wmv|mpg|mpeg)$"#)
    }

    /// Exact filename, then the add-on's file index, then an SxxEyy match, then the largest video. For a film (`want`),
    /// that last step skips files that are clearly another film (a collection's other parts); if every video is one,
    /// there is nothing to play rather than the wrong film.
    static func pick(_ files: [DebridFile], fileIdx: Int?, filename: String?, episode: (Int, Int)?, want: StreamMatch.Expected? = nil, idForIndex: (Int) -> Int) -> DebridFile? {
        let videos = files.filter { isVideo($0.path) }.isEmpty ? files : files.filter { isVideo($0.path) }
        if let f = filename, let hit = videos.first(where: { ($0.path as NSString).lastPathComponent.caseInsensitiveCompare(f) == .orderedSame }) { return hit }
        if let i = fileIdx, let hit = files.first(where: { $0.id == idForIndex(i) }), isVideo(hit.path) { return hit }
        if let (s, e) = episode {
            let re = "(s0*\(s)[ ._-]*e0*\(e)(?!\\d))|(\\b0*\(s)x0*\(e)(?!\\d))"
            if let hit = videos.filter({ StreamInfo.has($0.path, re) }).max(by: { $0.bytes < $1.bytes }) { return hit }
        }
        if let want, want.movie, videos.count > 1 {
            let verdicts = videos.map { StreamMatch.fileMismatch($0.path, want) }
            let title = Set(StreamMatch.words(want.name).filter { $0.count > 2 })
            func named(_ f: DebridFile) -> Int { StreamMatch.words((f.path as NSString).lastPathComponent).filter { title.contains($0) }.count }
            // Files naming this film first, then ones that can't be told; never one that is clearly another film.
            let fine = videos.indices.filter { verdicts[$0] == nil }.map { videos[$0] }
            if !fine.isEmpty { return fine.max { (named($0), $0.bytes) < (named($1), $1.bytes) } }
            return videos.indices.filter { verdicts[$0] == "The title doesn't match" }.map { videos[$0] }.max { $0.bytes < $1.bytes }
        }
        return videos.max { $0.bytes < $1.bytes }
    }
}

/// TorBox API v1, signed in with the user's API key (TorBox → Settings). It can report cached torrents.
final class TorBox: DebridService {
    let id = "TB"
    let name = "TorBox"
    private let api: String
    private let secrets: SecretStore
    private let pollSeconds: Double
    static let keyName = "tb_key"

    init(secrets: SecretStore, host: String = "https://api.torbox.app", pollSeconds: Double = 3) {
        self.secrets = secrets; self.api = host + "/v1/api"; self.pollSeconds = pollSeconds
    }

    var isConnected: Bool { secrets.get(TorBox.keyName) != nil }

    /// Checks the key with TorBox before saving it.
    func connect(_ key: String) async throws -> DebridUser {
        let clean = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.count >= 16, !clean.contains(where: { $0.isWhitespace }) else { throw DipashError.message("That doesn't look like a TorBox API key") }
        let user = try parseUser(try await call("/user/me", key: clean))
        secrets.put(TorBox.keyName, clean)
        return user
    }

    func signOut() { secrets.remove(TorBox.keyName) }

    func user() async throws -> DebridUser { try parseUser(try await call("/user/me")) }

    func cachedHashes(_ hashes: [String]) async -> Set<String>? {
        guard isConnected else { return nil }
        var out = Set<String>()
        let all = Array(Set(hashes.map { $0.lowercased() }))
        for start in stride(from: 0, to: all.count, by: 90) {
            let chunk = all[start..<min(start + 90, all.count)]
            guard let data = try? await call("/torrents/checkcached?hash=\(chunk.joined(separator: ","))&format=list&list_files=false") else { return nil }
            if let list = data as? [Any] { list.compactMap { ($0 as? JSONObject)?.str("hash")?.lowercased() }.forEach { out.insert($0) } }
            else if let o = data as? JSONObject { o.keys.forEach { out.insert($0.lowercased()) } }
        }
        return out
    }

    func resolve(infoHash: String, fileIdx: Int?, filename: String?, episode: (Int, Int)?, want: StreamMatch.Expected?, progress: @escaping (ResolveProgress) -> Void) async throws -> String {
        progress(.adding)
        let boundary = "dipash-\(UUID().uuidString)"
        var body = Data()
        for (k, v) in [("magnet", "magnet:?xt=urn:btih:\(infoHash)"), ("seed", "3"), ("allow_zip", "false")] {
            body.append(Data("--\(boundary)\r\nContent-Disposition: form-data; name=\"\(k)\"\r\n\r\n\(v)\r\n".utf8))
        }
        body.append(Data("--\(boundary)--\r\n".utf8))
        let created = try await call("/torrents/createtorrent", method: "POST", body: body, contentType: "multipart/form-data; boundary=\(boundary)") as? JSONObject
        guard let tid = created?.int("torrent_id") else { throw DipashError.message("TorBox didn't accept the torrent") }
        do {
            var t = try await info(tid)
            while !t.ready {
                if t.failed { throw DipashError.message("TorBox couldn't fetch this torrent (\(t.state))") }
                progress(.downloading(t.state.lowercased().hasPrefix("download") ? "downloading" : t.state, t.percent))
                try await Task.sleep(nanoseconds: UInt64(pollSeconds * 1_000_000_000))
                t = try await info(tid)
            }
            guard let file = DebridFiles.pick(t.files, fileIdx: fileIdx, filename: filename, episode: episode, want: want, idForIndex: { $0 }) else {
                throw DipashError.message("No video file found in this torrent")
            }
            guard let key = secrets.get(TorBox.keyName) else { throw DipashError.message("Not signed in to TorBox") }
            let link = try await call("/torrents/requestdl?token=\(key)&torrent_id=\(tid)&file_id=\(file.id)&redirect=false")
            guard let s = link as? String, s.hasPrefix("http") else { throw DipashError.message("TorBox didn't return a link") }
            return s
        } catch {
            if !(error is CancellationError) {
                let del = try? JSONSerialization.data(withJSONObject: ["torrent_id": tid, "operation": "delete", "all": false])
                _ = try? await call("/torrents/controltorrent", method: "POST", body: del, contentType: "application/json")
            }
            throw error
        }
    }

    private struct Info { let state: String; let percent: Int; let ready: Bool; let failed: Bool; let files: [DebridFile] }

    private func info(_ tid: Int) async throws -> Info {
        let data = try await call("/torrents/mylist?id=\(tid)&bypass_cache=true")
        guard let o = (data as? JSONObject) ?? ((data as? [Any])?.first as? JSONObject) else { throw DipashError.message("TorBox lost track of the torrent") }
        let state = o.str("download_state") ?? ""
        let p = o.double("progress") ?? 0
        let files: [DebridFile] = o.objs("files").compactMap { f in
            guard let id = f.int("id") else { return nil }
            return DebridFile(id: id, path: f.str("name") ?? f.str("short_name") ?? "", bytes: f.int64("size") ?? 0)
        }
        let s = state.lowercased()
        let ready = (o.bool("download_present") == true || o.bool("download_finished") == true || ["cached", "completed", "uploading", "seeding"].contains(s)) && !files.isEmpty
        let failed = s == "error" || s.hasPrefix("failed") || (s.contains("stalled") && o.bool("active") == false)
        return Info(state: state, percent: max(0, min(100, Int(p <= 1 ? p * 100 : p))), ready: ready, failed: failed, files: files)
    }

    /// Returns the envelope's `data`, or throws TorBox's own explanation.
    private func call(_ path: String, key: String? = nil, method: String = "GET", body: Data? = nil, contentType: String? = nil) async throws -> Any? {
        guard let token = key ?? secrets.get(TorBox.keyName) else { throw DipashError.message("Not signed in to TorBox") }
        guard let url = URL(string: api + path) else { throw DipashError.message("Bad TorBox address") }
        var headers = ["Authorization": "Bearer \(token)"]
        if let c = contentType { headers["Content-Type"] = c }
        let r = try await HTTP.send(url, method: method, headers: headers, body: body)
        let env = (try? JSONSerialization.jsonObject(with: r.data)) as? JSONObject
        if !(200...299).contains(r.code) || env?.bool("success") == false {
            let err = env?.str("error")
            if r.code == 401 || err == "AUTH_ERROR" || err == "BAD_TOKEN" {
                if key == nil { signOut() }
                throw DipashError.http(401, "TorBox rejected the API key. Check it in Settings → TorBox.")
            }
            throw DipashError.http(r.code, env?.str("detail").map { "TorBox: \($0)" } ?? "TorBox error (\(r.code))")
        }
        return env?["data"]
    }

    private func parseUser(_ data: Any?) throws -> DebridUser {
        guard let o = data as? JSONObject else { throw DipashError.message("Unexpected answer from TorBox") }
        let plan = o.int("plan") ?? 0
        let plans = [0: "Free", 1: "Essential", 2: "Pro", 3: "Standard"]
        return DebridUser(name: o.str("email") ?? "TorBox user", premium: plan > 0, expires: plan > 0 ? o.str("premium_expires_at").map { String($0.prefix(10)) } : nil, plan: plans[plan] ?? "Plan \(plan)")
    }
}

/// Real-Debrid REST API with the user's private API token (real-debrid.com/apitoken).
final class RealDebrid: DebridService {
    let id = "RD"
    let name = "Real-Debrid"
    private let api: String
    private let oauth: String
    private let secrets: SecretStore
    private let pollSeconds: Double
    static let keyName = "rd_access"
    /// Real-Debrid's public client id for open-source apps (device sign-in, documented on api.real-debrid.com).
    static let openSourceClientId = "X245A4XAIBGVM"
    static let deviceGrant = "http://oauth.net/grant_type/device/1.0"

    init(secrets: SecretStore, host: String = "https://api.real-debrid.com", pollSeconds: Double = 2) {
        self.secrets = secrets; self.api = host + "/rest/1.0"; self.oauth = host + "/oauth/v2"; self.pollSeconds = pollSeconds
    }

    /// A device sign-in in progress: the user enters `userCode` at `verificationUrl`.
    struct DeviceCode: Hashable {
        let deviceCode: String
        let userCode: String
        let verificationUrl: String
        let interval: Int
        let expiresAt: Date
    }

    /// Signed in with a pasted API token (no refresh token), rather than the device code.
    var signedInWithToken: Bool { isConnected && secrets.get("rd_refresh") == nil }

    /// Step 1 of the device sign-in: a code for the user to approve on real-debrid.com/device. No password reaches Dipash.
    func startDeviceLogin(now: Date = Date()) async throws -> DeviceCode {
        guard let url = URL(string: "\(oauth)/device/code?client_id=\(RealDebrid.openSourceClientId)&new_credentials=yes") else { throw DipashError.message("Bad Real-Debrid address") }
        let r = try await HTTP.send(url, noCache: true)
        guard (200...299).contains(r.code), let o = (try? JSONSerialization.jsonObject(with: r.data)) as? JSONObject else {
            throw DipashError.message("Real-Debrid didn't return a code (\(r.code))")
        }
        return try RealDebrid.parseDeviceCode(o, now: now)
    }

    static func parseDeviceCode(_ o: JSONObject, now: Date) throws -> DeviceCode {
        guard let dc = o.str("device_code"), let uc = o.str("user_code") else { throw DipashError.message("Real-Debrid didn't return a code") }
        return DeviceCode(deviceCode: dc, userCode: uc, verificationUrl: o.str("verification_url") ?? "https://real-debrid.com/device",
                          interval: min(30, max(2, o.int("interval") ?? 5)), expiresAt: now.addingTimeInterval(TimeInterval(o.int("expires_in") ?? 600)))
    }

    /// Step 2, called every few seconds: true once the user approved and the tokens are saved; false while waiting.
    func checkDeviceLogin(_ code: DeviceCode, now: Date = Date()) async throws -> Bool {
        if now > code.expiresAt { throw DipashError.message("The code expired. Start again.") }
        guard let url = URL(string: "\(oauth)/device/credentials?client_id=\(RealDebrid.openSourceClientId)&code=\(HTTP.enc(code.deviceCode))") else { return false }
        let r = try await HTTP.send(url, noCache: true)
        if (400...499).contains(r.code) { return false } // 403 until the user approves
        guard (200...299).contains(r.code), let creds = (try? JSONSerialization.jsonObject(with: r.data)) as? JSONObject,
              let id = creds.str("client_id"), let secret = creds.str("client_secret") else {
            if (200...299).contains(r.code) { return false }
            throw DipashError.message("Real-Debrid error (\(r.code))")
        }
        guard let tokenUrl = URL(string: "\(oauth)/token") else { return false }
        let form = [("client_id", id), ("client_secret", secret), ("code", code.deviceCode), ("grant_type", RealDebrid.deviceGrant)]
        let t = try await HTTP.send(tokenUrl, method: "POST", headers: ["Content-Type": "application/x-www-form-urlencoded"], body: HTTP.form(form))
        guard (200...299).contains(t.code), let o = (try? JSONSerialization.jsonObject(with: t.data)) as? JSONObject, let access = o.str("access_token") else {
            throw DipashError.message("Real-Debrid sign-in failed (\(t.code))")
        }
        secrets.put("rd_client_id", id)
        secrets.put("rd_client_secret", secret)
        storeToken(access: access, refresh: o.str("refresh_token"), expiresIn: o.int64("expires_in"), now: now)
        return true
    }

    private func storeToken(access: String, refresh: String?, expiresIn: Int64?, now: Date = Date()) {
        secrets.put("rd_access", access)
        if let r = refresh { secrets.put("rd_refresh", r) }
        if let e = expiresIn { secrets.put("rd_expires", String(Int64(now.timeIntervalSince1970 * 1000) + e * 1000)) }
    }

    var isConnected: Bool { secrets.get(RealDebrid.keyName) != nil }

    func connect(_ token: String) async throws -> DebridUser {
        let clean = token.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.count >= 20, !clean.contains(where: { $0.isWhitespace }) else { throw DipashError.message("That doesn't look like a Real-Debrid API token") }
        let user = parseUser(try await call("/user", token: clean))
        secrets.put(RealDebrid.keyName, clean)
        ["rd_refresh", "rd_client_id", "rd_client_secret", "rd_expires"].forEach(secrets.remove)
        return user
    }

    func signOut() { ["rd_access", "rd_refresh", "rd_client_id", "rd_client_secret", "rd_expires"].forEach(secrets.remove) }
    func user() async throws -> DebridUser { parseUser(try await call("/user")) }

    /// Accounts signed in on Android with Real-Debrid's device sign-in carry a refresh token (sent here by a setup
    /// transfer or the key vault); their access token lasts a few hours, so it is renewed when it runs out.
    private func refreshToken() async -> Bool {
        guard let refresh = secrets.get("rd_refresh"), let id = secrets.get("rd_client_id"), let secret = secrets.get("rd_client_secret"),
              let url = URL(string: "https://api.real-debrid.com/oauth/v2/token") else { return false }
        let form = [("client_id", id), ("client_secret", secret), ("code", refresh), ("grant_type", "http://oauth.net/grant_type/device/1.0")]
        guard let r = try? await HTTP.send(url, method: "POST", headers: ["Content-Type": "application/x-www-form-urlencoded"], body: HTTP.form(form)),
              (200...299).contains(r.code), let o = (try? JSONSerialization.jsonObject(with: r.data)) as? JSONObject, let access = o.str("access_token") else { return false }
        storeToken(access: access, refresh: o.str("refresh_token"), expiresIn: o.int64("expires_in"))
        return true
    }

    /// Real-Debrid no longer reports cached torrents.
    func cachedHashes(_ hashes: [String]) async -> Set<String>? { nil }

    func resolve(infoHash: String, fileIdx: Int?, filename: String?, episode: (Int, Int)?, want: StreamMatch.Expected?, progress: @escaping (ResolveProgress) -> Void) async throws -> String {
        progress(.adding)
        let added = try await call("/torrents/addMagnet", method: "POST", form: [("magnet", "magnet:?xt=urn:btih:\(infoHash)")]) as? JSONObject
        guard let tid = added?.str("id") else { throw DipashError.message("Real-Debrid didn't accept the torrent") }
        do {
            var t = try await info(tid)
            var waited = 0.0
            while t.status == "magnet_conversion" && waited < 60 { try await Task.sleep(nanoseconds: UInt64(pollSeconds * 1e9)); waited += pollSeconds; t = try await info(tid) }
            if RealDebrid.failed.contains(t.status) { throw DipashError.message("Real-Debrid couldn't fetch this torrent (\(t.status))") }
            // Real-Debrid file ids start at 1; the add-on's index starts at 0.
            guard let wanted = DebridFiles.pick(t.files.map { DebridFile(id: $0.id, path: $0.path, bytes: $0.bytes) }, fileIdx: fileIdx, filename: filename, episode: episode, want: want, idForIndex: { $0 + 1 }) else {
                throw DipashError.message("No video file found in this torrent")
            }
            if t.status == "waiting_files_selection" || !t.files.contains(where: { $0.selected }) {
                _ = try await call("/torrents/selectFiles/\(tid)", method: "POST", form: [("files", String(wanted.id))])
                t = try await info(tid)
            }
            while t.status != "downloaded" {
                if RealDebrid.failed.contains(t.status) { throw DipashError.message("Real-Debrid couldn't fetch this torrent (\(t.status))") }
                progress(.downloading(t.status, t.progress))
                try await Task.sleep(nanoseconds: UInt64(pollSeconds * 1e9))
                t = try await info(tid)
            }
            let selected = t.files.filter { $0.selected }
            let index = selected.firstIndex { $0.id == wanted.id } ?? 0
            guard let link = (index < t.links.count ? t.links[index] : t.links.first) else { throw DipashError.message("Real-Debrid has no link for this file") }
            let un = try await call("/unrestrict/link", method: "POST", form: [("link", link)]) as? JSONObject
            guard let dl = un?.str("download") else { throw DipashError.message("Real-Debrid didn't return a link") }
            return dl
        } catch {
            if !(error is CancellationError) { _ = try? await call("/torrents/delete/\(tid)", method: "DELETE") }
            throw error
        }
    }

    private static let failed: Set<String> = ["error", "magnet_error", "virus", "dead"]
    private struct RdFile { let id: Int; let path: String; let bytes: Int64; let selected: Bool }
    private struct RdInfo { let status: String; let progress: Int; let files: [RdFile]; let links: [String] }

    private func info(_ tid: String) async throws -> RdInfo {
        guard let o = try await call("/torrents/info/\(tid)") as? JSONObject else { throw DipashError.message("Real-Debrid lost track of the torrent") }
        let files: [RdFile] = o.objs("files").compactMap { f in
            guard let id = f.int("id") else { return nil }
            return RdFile(id: id, path: f.str("path") ?? "", bytes: f.int64("bytes") ?? 0, selected: f.int("selected") == 1)
        }
        return RdInfo(status: o.str("status") ?? "", progress: Int(o.double("progress") ?? 0), files: files, links: o.strings("links"))
    }

    private func call(_ path: String, token: String? = nil, method: String = "GET", form: [(String, String)]? = nil, retried: Bool = false) async throws -> Any? {
        guard let t = token ?? secrets.get(RealDebrid.keyName) else { throw DipashError.message("Not signed in to Real-Debrid") }
        guard let url = URL(string: api + path) else { throw DipashError.message("Bad Real-Debrid address") }
        var headers = ["Authorization": "Bearer \(t)"]
        var body: Data?
        if let f = form { body = HTTP.form(f); headers["Content-Type"] = "application/x-www-form-urlencoded" }
        let r = try await HTTP.send(url, method: method, headers: headers, body: body)
        let parsed = r.data.isEmpty ? nil : (try? JSONSerialization.jsonObject(with: r.data, options: [.fragmentsAllowed]))
        guard (200...299).contains(r.code) else {
            let err = (parsed as? JSONObject)?.str("error")
            if r.code == 401 || r.code == 403 && err == "bad_token" {
                if token == nil && !retried && secrets.get("rd_refresh") != nil {
                    if await refreshToken() { return try await call(path, method: method, form: form, retried: true) }
                    throw DipashError.http(401, "Real-Debrid couldn't renew the sign-in. Sign in again in Settings → Real-Debrid.")
                }
                if token == nil { signOut() }
                throw DipashError.http(401, "Real-Debrid rejected the token. Check it in Settings → Real-Debrid.")
            }
            if err == "infringing_file" || err == "hoster_unavailable" { throw DipashError.http(r.code, "Real-Debrid won't serve this file. Try another source.") }
            throw DipashError.http(r.code, err.map { "Real-Debrid: \($0.replacingOccurrences(of: "_", with: " "))" } ?? "Real-Debrid error (\(r.code))")
        }
        return parsed
    }

    private func parseUser(_ data: Any?) -> DebridUser {
        let o = data as? JSONObject ?? [:]
        let premium = o.str("type") == "premium"
        return DebridUser(name: o.str("username") ?? "Real-Debrid user", premium: premium, expires: premium ? o.str("expiration").map { String($0.prefix(10)) } : nil,
                          plan: premium ? "Premium" : "Free", points: o.int("points"))
    }
}
