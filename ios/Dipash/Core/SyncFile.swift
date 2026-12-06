import Foundation

/// The user's own Dropbox, in an app folder of a Dropbox app they register (Dipash ships no key). Sign-in is OAuth
/// with PKCE and no redirect: Dropbox shows a code, the user pastes it. Only the refresh token is kept, in the Keychain.
@MainActor
final class Dropbox {
    struct SignIn { let appKey: String; let verifier: String; let url: URL }
    static let path = "/dipash-sync.bin"
    private static let kApp = "dropbox_app_key", kRefresh = "dropbox_refresh"
    private let secrets: SecretStore
    private var access: String?
    private var accessUntil = Date.distantPast

    init(secrets: SecretStore) { self.secrets = secrets }

    var appKey: String? { secrets.get(Dropbox.kApp) }
    var connected: Bool { secrets.get(Dropbox.kRefresh) != nil }

    private static func b64url(_ d: Data) -> String {
        d.base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
    }

    func start(_ appKey: String) throws -> SignIn {
        let key = appKey.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !key.isEmpty, !key.contains(where: { $0.isWhitespace }) else { throw DipashError.message("Enter your Dropbox app key") }
        let verifier = Dropbox.b64url(ConnectCrypto.random(48))
        let challenge = Dropbox.b64url(ConnectCrypto.sha256(Data(verifier.utf8)))
        var c = URLComponents(string: "https://www.dropbox.com/oauth2/authorize")!
        c.queryItems = [.init(name: "client_id", value: key), .init(name: "response_type", value: "code"),
                        .init(name: "code_challenge", value: challenge), .init(name: "code_challenge_method", value: "S256"),
                        .init(name: "token_access_type", value: "offline")]
        return SignIn(appKey: key, verifier: verifier, url: c.url!)
    }

    func finish(_ s: SignIn, code: String) async throws {
        let o = try await token([("code", code.trimmingCharacters(in: .whitespacesAndNewlines)), ("grant_type", "authorization_code"),
                                 ("code_verifier", s.verifier), ("client_id", s.appKey)])
        guard let refresh = o.str("refresh_token") else { throw DipashError.message("Dropbox didn't allow offline access") }
        secrets.put(Dropbox.kApp, s.appKey); secrets.put(Dropbox.kRefresh, refresh)
        try remember(o)
    }

    func signOut() { secrets.remove(Dropbox.kRefresh); access = nil; accessUntil = .distantPast }

    private func token(_ form: [(String, String)]) async throws -> JSONObject {
        let r = try await HTTP.send(URL(string: "https://api.dropboxapi.com/oauth2/token")!, method: "POST",
                                    headers: ["Content-Type": "application/x-www-form-urlencoded"], body: HTTP.form(form))
        let text = String(data: r.data, encoding: .utf8) ?? ""
        if r.code == 400 || r.code == 401 {
            throw DipashError.message(text.contains("invalid_grant") ? "That code didn't work or has expired. Start again." : "Dropbox refused the app key")
        }
        guard (200...299).contains(r.code), let o = (try? JSONSerialization.jsonObject(with: r.data)) as? JSONObject else { throw DipashError.message("Dropbox answered \(r.code)") }
        return o
    }

    private func remember(_ o: JSONObject) throws {
        guard let a = o.str("access_token") else { throw DipashError.message("Dropbox didn't give a token") }
        access = a
        accessUntil = Date().addingTimeInterval(Double(o.int64("expires_in") ?? 3600) - 60)
    }

    private func bearer() async throws -> String {
        if let a = access, Date() < accessUntil { return a }
        guard let refresh = secrets.get(Dropbox.kRefresh), let app = secrets.get(Dropbox.kApp) else { throw DipashError.message("Sign in to Dropbox first") }
        try remember(try await token([("grant_type", "refresh_token"), ("refresh_token", refresh), ("client_id", app)]))
        return access!
    }

    func read() async throws -> (Data?, String?) {
        let r = try await HTTP.send(URL(string: "https://content.dropboxapi.com/2/files/download")!, method: "POST",
                                    headers: ["Authorization": "Bearer \(try await bearer())", "Dropbox-API-Arg": "{\"path\":\"\(Dropbox.path)\"}"], body: Data(), noCache: true)
        switch r.code {
        case 409: return (nil, nil)
        case 401: access = nil; throw DipashError.message("Dropbox signed this device out. Sign in again.")
        case 200...299:
            let rev = r.header("Dropbox-API-Result").flatMap { StableJSON.parse($0)?.str("rev") }
            return (r.data, rev)
        default: throw DipashError.message("Dropbox answered \(r.code)")
        }
    }

    func write(_ bytes: Data, rev: String?) async throws -> Bool {
        let mode = rev.map { "{\".tag\":\"update\",\"update\":\"\($0)\"}" } ?? "\"add\""
        let r = try await HTTP.send(URL(string: "https://content.dropboxapi.com/2/files/upload")!, method: "POST",
                                    headers: ["Authorization": "Bearer \(try await bearer())", "Content-Type": "application/octet-stream",
                                              "Dropbox-API-Arg": "{\"path\":\"\(Dropbox.path)\",\"mode\":\(mode),\"autorename\":false,\"mute\":true}"], body: bytes)
        let text = String(data: r.data, encoding: .utf8) ?? ""
        if (200...299).contains(r.code) { return true }
        if r.code == 409 && text.contains("conflict") { return false }
        if r.code == 409 && text.contains("insufficient_space") { throw DipashError.message("Your Dropbox is full") }
        if r.code == 401 { access = nil; throw DipashError.message("Dropbox signed this device out. Sign in again.") }
        throw DipashError.message("Dropbox answered \(r.code)")
    }
}

/// Continuity sync and the key vault through one encrypted file in the user's own cloud (WebDAV/Nextcloud or
/// Dropbox), the same file Dipash for Android reads and writes. The cloud only sees ciphertext.
@MainActor
final class SyncFile {
    struct Config { let folder: String?; let user: String; let password: String; let passphrase: String; let keys: Bool
        var whereText: String { folder.map { $0 + SyncFile.fileName } ?? "Dropbox › Apps › your app › \(SyncFile.fileName)" }
    }
    nonisolated static let fileName = "dipash-sync.bin"
    static let everySeconds: TimeInterval = 15 * 60
    private static let kUrl = "syncfile_url", kUser = "syncfile_user", kPass = "syncfile_pass", kPhrase = "syncfile_phrase", kKind = "syncfile_kind", kKeys = "syncfile_keys"

    private let host: PortableHost
    let dropbox: Dropbox
    private let vault: Vault
    private var secrets: SecretStore { host.secretStore }
    private var lastSync = Date.distantPast
    private var running = false
    /// Keys arrived that this running app hasn't picked up everywhere yet.
    private(set) var restartNeeded = false

    init(host: PortableHost) { self.host = host; dropbox = Dropbox(secrets: host.secretStore); vault = Vault(host: host) }

    var config: Config? {
        guard let phrase = secrets.get(SyncFile.kPhrase) else { return nil }
        let keys = secrets.get(SyncFile.kKeys) == "1"
        if secrets.get(SyncFile.kKind) == "dropbox" { return dropbox.connected ? Config(folder: nil, user: "", password: "", passphrase: phrase, keys: keys) : nil }
        guard let folder = secrets.get(SyncFile.kUrl) else { return nil }
        return Config(folder: folder, user: secrets.get(SyncFile.kUser) ?? "", password: secrets.get(SyncFile.kPass) ?? "", passphrase: phrase, keys: keys)
    }

    func setUp(folder: String, user: String, password: String, passphrase: String, keys: Bool) async throws -> String {
        var url = folder.trimmingCharacters(in: .whitespacesAndNewlines)
        if !url.hasPrefix("http://") && !url.hasPrefix("https://") { url = "https://" + url }
        while url.hasSuffix("/") { url.removeLast() }
        url += "/"
        let u = user.trimmingCharacters(in: .whitespaces)
        return try await trySetUp(passphrase, keys) { s in
            s.put(SyncFile.kKind, "webdav"); s.put(SyncFile.kUrl, url); s.put(SyncFile.kUser, u); s.put(SyncFile.kPass, password)
        }
    }

    func setUpDropbox(passphrase: String, keys: Bool) async throws -> String {
        try await trySetUp(passphrase, keys) { $0.put(SyncFile.kKind, "dropbox") }
    }

    private func trySetUp(_ passphrase: String, _ keys: Bool, _ store: (SecretStore) -> Void) async throws -> String {
        guard passphrase.count >= SyncCodec.minPassphrase else { throw DipashError.message("Use a passphrase of at least \(SyncCodec.minPassphrase) characters") }
        let names = [SyncFile.kKind, SyncFile.kUrl, SyncFile.kUser, SyncFile.kPass, SyncFile.kPhrase, SyncFile.kKeys]
        let old = names.map { ($0, secrets.get($0)) }
        store(secrets)
        secrets.put(SyncFile.kPhrase, passphrase)
        if keys { secrets.put(SyncFile.kKeys, "1") } else { secrets.remove(SyncFile.kKeys) }
        do { return try await sync() } catch {
            for (k, v) in old { if let v = v { secrets.put(k, v) } else { secrets.remove(k) } }
            throw error
        }
    }

    func setKeys(_ on: Bool) async throws -> String {
        if on { secrets.put(SyncFile.kKeys, "1") } else { secrets.remove(SyncFile.kKeys) }
        return try await sync()
    }

    func clear() {
        [SyncFile.kKind, SyncFile.kUrl, SyncFile.kUser, SyncFile.kPass, SyncFile.kPhrase, SyncFile.kKeys].forEach(secrets.remove)
        dropbox.signOut(); vault.reset()
    }

    /// nil when it wasn't due; errors are passed on so the app can show them instead of failing silently.
    func syncIfDue() async throws -> String? {
        guard config != nil, Date().timeIntervalSince(lastSync) > SyncFile.everySeconds else { return nil }
        return try await sync()
    }

    func sync() async throws -> String {
        guard let c = config else { throw DipashError.message("Set up the sync file first") }
        guard !running else { throw DipashError.message("Already syncing") }
        running = true
        defer { running = false }
        for _ in 0..<2 {
            let (remote, tag) = try await read(c)
            var remoteObj: JSONObject?
            if let r = remote {
                let phrase = c.passphrase
                // The passphrase key takes a moment to work out: off the main thread.
                let plain = try await Task.detached { try SyncCodec.decrypt(r, passphrase: phrase) }.value
                guard let o = (try? JSONSerialization.jsonObject(with: plain)) as? JSONObject else { throw DipashError.message("That isn't a Dipash sync file") }
                remoteObj = o
            }
            var merged: (Int, Int)?
            if let o = remoteObj {
                merged = host.libraryData.merge(library: o.objs("library"), history: o.objs("history"))
                host.libraryChanged()
            }
            let remoteVault = remoteObj?["vault"] as? JSONObject
            let step = c.keys ? await vault.step(remoteVault) : nil
            var body = PortableBackup.exportSync(host)
            if let v = step?.out ?? remoteVault { body["vault"] = v }
            let bytes = StableJSON.data(body), phrase = c.passphrase
            let sealed = try await Task.detached { try SyncCodec.encrypt(bytes, passphrase: phrase) }.value
            if try await write(c, sealed, tag) {
                lastSync = Date()
                if step?.keysChanged == true { restartNeeded = true }
                var note = merged.map { "Synced: \($0.0) titles, \($0.1) history entries" } ?? "Sync file created"
                if let s = step, s.applied { note += s.keysChanged ? ". New keys arrived." : ". Add-ons and settings updated." }
                else if c.keys { note += ", keys included" }
                return note
            }
        }
        throw DipashError.message("Another device kept changing the file; try again")
    }

    private func read(_ c: Config) async throws -> (Data?, String?) {
        guard let folder = c.folder else { return try await dropbox.read() }
        let r = try await HTTP.send(URL(string: folder + SyncFile.fileName)!, headers: auth(c), noCache: true)
        switch r.code {
        case 404: return (nil, nil)
        case 401, 403: throw DipashError.message("Wrong user name or password for the folder")
        case 200...299: return (r.data, r.header("ETag"))
        default: throw DipashError.message("The folder answered \(r.code)")
        }
    }

    private func write(_ c: Config, _ bytes: Data, _ tag: String?) async throws -> Bool {
        guard let folder = c.folder else { return try await dropbox.write(bytes, rev: tag) }
        var h = auth(c)
        h["Content-Type"] = "application/octet-stream"
        if let t = tag { h["If-Match"] = t } else { h["If-None-Match"] = "*" }
        let r = try await HTTP.send(URL(string: folder + SyncFile.fileName)!, method: "PUT", headers: h, body: bytes)
        switch r.code {
        case 412: return false
        case 401, 403: throw DipashError.message("Wrong user name or password for the folder")
        case 404, 409: throw DipashError.message("That folder doesn't exist")
        case 200...299: return true
        default: throw DipashError.message("The folder answered \(r.code)")
        }
    }

    private func auth(_ c: Config) -> [String: String] {
        guard !c.user.isEmpty else { return [:] }
        return ["Authorization": "Basic " + Data("\(c.user):\(c.password)".utf8).base64EncodedString()]
    }
}
