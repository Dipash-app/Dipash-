import Foundation

private func day(_ unix: Int64) -> String {
    let f = DateFormatter()
    f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd"; f.timeZone = TimeZone(identifier: "UTC")
    return f.string(from: Date(timeIntervalSince1970: Double(unix)))
}

/// AllDebrid API v4, same as Dipash for Android: an API key (alldebrid.com → API keys) or AllDebrid's PIN sign-in.
/// The key is sent only as a header and kept in the Keychain. AllDebrid doesn't report cached torrents.
final class AllDebrid: DebridService {
    let id = "AD"
    let name = "AllDebrid"
    static let keyName = "ad_key"
    /// AllDebrid asks every app to name itself; this is not a secret.
    static let agent = "dipash"
    private let host: String
    private let secrets: SecretStore
    private let pollSeconds: Double

    init(secrets: SecretStore, host: String = "https://api.alldebrid.com", pollSeconds: Double = 3) {
        self.secrets = secrets; self.host = host; self.pollSeconds = pollSeconds
    }

    var isConnected: Bool { secrets.get(AllDebrid.keyName) != nil }

    struct Pin { let pin: String; let check: String; let userUrl: URL; let expiresIn: Int }

    func startPin() async throws -> Pin {
        guard let d = try await call("/v4/pin/get?agent=\(AllDebrid.agent)", key: "") as? JSONObject, let pin = d.str("pin") else {
            throw DipashError.message("AllDebrid didn't start the sign-in")
        }
        return Pin(pin: pin, check: d.str("check") ?? "", userUrl: URL(string: d.str("user_url") ?? "https://alldebrid.com/pin/") ?? URL(string: "https://alldebrid.com/pin/")!, expiresIn: d.int("expires_in") ?? 600)
    }

    /// True once the user approved the PIN; the key is then checked and kept.
    func checkPin(_ p: Pin) async throws -> Bool {
        let d = try await call("/v4/pin/check", key: "", form: [("pin", p.pin), ("check", p.check), ("agent", AllDebrid.agent)]) as? JSONObject
        guard d?.bool("activated") == true, let key = d?.str("apikey") else { return false }
        _ = try await connect(key)
        return true
    }

    func connect(_ key: String) async throws -> DebridUser {
        let clean = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.count >= 10, !clean.contains(where: { $0.isWhitespace }) else { throw DipashError.message("That doesn't look like an AllDebrid API key") }
        let u = try parseUser(try await call("/v4/user?agent=\(AllDebrid.agent)", key: clean))
        secrets.put(AllDebrid.keyName, clean)
        return u
    }

    func signOut() { secrets.remove(AllDebrid.keyName) }
    func user() async throws -> DebridUser { try parseUser(try await call("/v4/user?agent=\(AllDebrid.agent)")) }
    func cachedHashes(_ hashes: [String]) async -> Set<String>? { nil }

    func resolve(infoHash: String, fileIdx: Int?, filename: String?, episode: (Int, Int)?, want: StreamMatch.Expected?, progress: @escaping (ResolveProgress) -> Void) async throws -> String {
        progress(.adding)
        let up = try await call("/v4/magnet/upload?agent=\(AllDebrid.agent)", form: [("magnets[]", "magnet:?xt=urn:btih:\(infoHash)")]) as? JSONObject
        guard let m = up?.objs("magnets").first else { throw DipashError.message("AllDebrid didn't accept the torrent") }
        if let e = (m["error"] as? JSONObject)?.str("message") { throw DipashError.message("AllDebrid: \(e)") }
        guard let magnetId = m.int64("id") else { throw DipashError.message("AllDebrid didn't accept the torrent") }
        do {
            while true {
                let st = try await call("/v4.1/magnet/status?agent=\(AllDebrid.agent)&id=\(magnetId)") as? JSONObject
                guard let mm = (st?["magnets"] as? JSONObject) ?? st?.objs("magnets").first else { throw DipashError.message("AllDebrid lost track of the torrent") }
                let code = mm.int("statusCode") ?? 0
                if code == 4 { break }
                if code > 4 { throw DipashError.message("AllDebrid couldn't fetch this torrent (\(mm.str("status") ?? "error"))") }
                let size = mm.int64("size") ?? 0
                progress(.downloading(code == 1 ? "downloading" : (mm.str("status") ?? "queued").lowercased(), size > 0 ? Int((mm.int64("downloaded") ?? 0) * 100 / size) : 0))
                try await Task.sleep(nanoseconds: UInt64(pollSeconds * 1e9))
            }
            let filesData = try await call("/v4/magnet/files?agent=\(AllDebrid.agent)", form: [("id[]", String(magnetId))]) as? JSONObject
            let flat = AllDebrid.flatten(filesData?.objs("magnets").first?.arr("files") ?? [], "")
            let files = flat.enumerated().map { DebridFile(id: $0.offset, path: $0.element.0, bytes: $0.element.1) }
            guard let pick = DebridFiles.pick(files, fileIdx: fileIdx, filename: filename, episode: episode, want: want, idForIndex: { $0 }) else {
                throw DipashError.message("No video file found in this torrent")
            }
            let link = flat[pick.id].2
            var allowed = CharacterSet.alphanumerics; allowed.insert(charactersIn: "-._~")
            let un = try await call("/v4/link/unlock?agent=\(AllDebrid.agent)&link=\(link.addingPercentEncoding(withAllowedCharacters: allowed) ?? link)") as? JSONObject
            guard let dl = un?.str("link"), dl.hasPrefix("http") else { throw DipashError.message("AllDebrid didn't return a link") }
            return dl
        } catch {
            if !(error is CancellationError) { _ = try? await call("/v4/magnet/delete?agent=\(AllDebrid.agent)&id=\(magnetId)") }
            throw error
        }
    }

    /// AllDebrid's file tree ({n, s, l, e}) as (path, size, link), files only.
    static func flatten(_ nodes: [Any], _ prefix: String) -> [(String, Int64, String)] {
        nodes.flatMap { (e: Any) -> [(String, Int64, String)] in
            guard let o = e as? JSONObject else { return [] }
            let n = o.str("n") ?? ""
            if let children = o["e"] as? [Any] { return flatten(children, prefix + n + "/") }
            guard let l = o.str("l") else { return [] }
            return [(prefix + n, o.int64("s") ?? 0, l)]
        }
    }

    /// `key`: nil uses the saved key, "" sends none.
    private func call(_ path: String, key: String? = nil, form: [(String, String)]? = nil) async throws -> Any? {
        guard let url = URL(string: host + path) else { throw DipashError.message("Bad AllDebrid address") }
        let k = key ?? secrets.get(AllDebrid.keyName) ?? ""
        var headers: [String: String] = [:]
        if !k.isEmpty { headers["Authorization"] = "Bearer \(k)" }
        var body: Data?
        if let f = form { body = HTTP.form(f); headers["Content-Type"] = "application/x-www-form-urlencoded" }
        let r = try await HTTP.send(url, method: form == nil ? "GET" : "POST", headers: headers, body: body, noCache: true)
        let env = (try? JSONSerialization.jsonObject(with: r.data)) as? JSONObject
        guard env?.str("status") == "success" else {
            let err = env?["error"] as? JSONObject
            if r.code == 401 || (err?.str("code") ?? "").hasPrefix("AUTH_") {
                if key == nil { signOut() }
                throw DipashError.http(401, "AllDebrid rejected the sign-in. Connect it again in Settings → AllDebrid.")
            }
            throw DipashError.http(r.code, err?.str("message").map { "AllDebrid: \($0)" } ?? "AllDebrid error (\(r.code))")
        }
        return env?["data"]
    }

    private func parseUser(_ data: Any?) throws -> DebridUser {
        guard let u = (data as? JSONObject)?["user"] as? JSONObject else { throw DipashError.message("Unexpected answer from AllDebrid") }
        let premium = u.bool("isPremium") == true
        let until = u.int64("premiumUntil").flatMap { $0 > 0 ? day($0) : nil }
        return DebridUser(name: u.str("username") ?? "AllDebrid user", premium: premium, expires: until, plan: premium ? "Premium" : "Free")
    }
}

/// Premiumize.me API with the user's API key (premiumize.me/account). It reports cached torrents, so cached streams
/// can be picked by one-tap Play. The key goes in the request body, never in an address.
final class Premiumize: DebridService {
    let id = "PM"
    let name = "Premiumize"
    static let keyName = "pm_key"
    private let api: String
    private let secrets: SecretStore
    private let pollSeconds: Double

    init(secrets: SecretStore, host: String = "https://www.premiumize.me", pollSeconds: Double = 3) {
        self.secrets = secrets; self.api = host + "/api"; self.pollSeconds = pollSeconds
    }

    var isConnected: Bool { secrets.get(Premiumize.keyName) != nil }

    func connect(_ key: String) async throws -> DebridUser {
        let clean = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.count >= 10, !clean.contains(where: { $0.isWhitespace }) else { throw DipashError.message("That doesn't look like a Premiumize API key") }
        let u = parseUser(try await post("account/info", [], key: clean))
        secrets.put(Premiumize.keyName, clean)
        return u
    }

    func signOut() { secrets.remove(Premiumize.keyName) }
    func user() async throws -> DebridUser { parseUser(try await post("account/info", [])) }

    func cachedHashes(_ hashes: [String]) async -> Set<String>? {
        guard isConnected else { return nil }
        var out = Set<String>()
        let all = Array(Set(hashes.map { $0.lowercased() }))
        for start in stride(from: 0, to: all.count, by: 80) {
            let chunk = Array(all[start..<min(start + 80, all.count)])
            guard let r = try? await post("cache/check", chunk.map { ("items[]", $0) }) else { return nil }
            let flags = r.arr("response")
            for (i, h) in chunk.enumerated() where i < flags.count && (flags[i] as? Bool) == true { out.insert(h) }
        }
        return out
    }

    func resolve(infoHash: String, fileIdx: Int?, filename: String?, episode: (Int, Int)?, want: StreamMatch.Expected?, progress: @escaping (ResolveProgress) -> Void) async throws -> String {
        let magnet = "magnet:?xt=urn:btih:\(infoHash)"
        progress(.adding)
        if let link = try await directLink(magnet, fileIdx, filename, episode, want) { return link }
        // Not cached: have Premiumize fetch it, then ask again.
        guard let transferId = try await post("transfer/create", [("src", magnet)]).str("id") else { throw DipashError.message("Premiumize didn't accept the torrent") }
        do {
            while true {
                guard let t = try await post("transfer/list", []).objs("transfers").first(where: { $0.str("id") == transferId }) else {
                    throw DipashError.message("Premiumize lost track of the torrent")
                }
                let status = t.str("status") ?? ""
                if status == "finished" || status == "seeding" { break }
                if ["error", "deleted", "banned", "timeout"].contains(status) { throw DipashError.message("Premiumize couldn't fetch this torrent (\(t.str("message") ?? status))") }
                progress(.downloading(status == "running" ? "downloading" : (status.isEmpty ? "queued" : status), max(0, min(100, Int((t.double("progress") ?? 0) * 100)))))
                try await Task.sleep(nanoseconds: UInt64(pollSeconds * 1e9))
            }
            guard let link = try await directLink(magnet, fileIdx, filename, episode, want) else { throw DipashError.message("Premiumize finished but gave no link") }
            return link
        } catch {
            if !(error is CancellationError) { _ = try? await post("transfer/delete", [("id", transferId)]) }
            throw error
        }
    }

    private func directLink(_ magnet: String, _ fileIdx: Int?, _ filename: String?, _ episode: (Int, Int)?, _ want: StreamMatch.Expected?) async throws -> String? {
        let r: JSONObject
        do { r = try await post("transfer/directdl", [("src", magnet)]) } catch {
            if case DipashError.http(401, _) = error { throw error }
            return nil
        }
        let content = r.objs("content")
        guard !content.isEmpty else { return nil }
        let files = content.enumerated().map { DebridFile(id: $0.offset, path: $0.element.str("path") ?? "", bytes: $0.element.int64("size") ?? 0) }
        guard let pick = DebridFiles.pick(files, fileIdx: fileIdx, filename: filename, episode: episode, want: want, idForIndex: { $0 }),
              let link = content[pick.id].str("link"), link.hasPrefix("http") else { return nil }
        return link
    }

    private func post(_ path: String, _ params: [(String, String)], key: String? = nil) async throws -> JSONObject {
        guard let k = key ?? secrets.get(Premiumize.keyName) else { throw DipashError.http(401, "Not signed in to Premiumize") }
        guard let url = URL(string: "\(api)/\(path)") else { throw DipashError.message("Bad Premiumize address") }
        let r = try await HTTP.send(url, method: "POST", headers: ["Content-Type": "application/x-www-form-urlencoded"], body: HTTP.form([("apikey", k)] + params))
        let o = (try? JSONSerialization.jsonObject(with: r.data)) as? JSONObject
        if r.code == 401 || (o?.str("status") == "error" && (o?.str("message") ?? "").lowercased().contains("auth")) {
            if key == nil { signOut() }
            throw DipashError.http(401, "Premiumize rejected the API key. Check it in Settings → Premiumize.")
        }
        guard let ok = o, ok.str("status") == "success" else {
            throw DipashError.http(r.code, o?.str("message").map { "Premiumize: \($0)" } ?? "Premiumize error (\(r.code))")
        }
        return ok
    }

    private func parseUser(_ o: JSONObject) -> DebridUser {
        let until = o.int64("premium_until").flatMap { $0 > 0 ? $0 : nil }
        return DebridUser(name: o.str("customer_id").map { "Customer \($0)" } ?? "Premiumize user",
                          premium: until.map { Double($0) > Date().timeIntervalSince1970 } ?? false,
                          expires: until.map(day), plan: until != nil ? "Premium" : "Free")
    }
}
