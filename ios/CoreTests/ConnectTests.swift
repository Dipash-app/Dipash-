import Foundation
#if canImport(CryptoKit)
import CryptoKit
#else
import Crypto
#endif

/// Two ends of an in-memory connection.
final class Pipe: ByteStream {
    private var buffer = Data()
    private var closed = false
    private let lock = NSLock()
    weak var peer: Pipe?

    static func pair() -> (Pipe, Pipe) { let a = Pipe(), b = Pipe(); a.peer = b; b.peer = a; return (a, b) }

    private func append(_ data: Data) { lock.lock(); buffer.append(data); lock.unlock() }
    private var isClosed: Bool { lock.lock(); defer { lock.unlock() }; return closed }

    /// (bytes, or nil if not enough yet; whether the stream is gone)
    private func take(_ count: Int) -> (Data?, Bool) {
        lock.lock(); defer { lock.unlock() }
        if buffer.count >= count { let d = Data(buffer.prefix(count)); buffer.removeFirst(count); return (d, false) }
        return (nil, closed)
    }

    func write(_ data: Data) async throws {
        guard let p = peer else { throw ConnectError.message("closed") }
        p.append(data)
    }

    func read(_ count: Int, timeout: TimeInterval) async throws -> Data {
        let end = Date().addingTimeInterval(timeout)
        while true {
            let (d, gone) = take(count)
            if let d = d { return d }
            if gone || peer == nil || peer!.isClosed || Date() > end { throw ConnectError.message("closed") }
            try await Task.sleep(nanoseconds: 2_000_000)
        }
    }

    func close() { lock.lock(); closed = true; lock.unlock() }
}

final class RecordingHandler: ConnectHandler {
    var states: [PairingState] = []
    var lastCode: String? { for s in states.reversed() { if case .showCode(let c, _) = s { return c } }; return nil }
    func handle(from: PairedPeer, request: JSONObject) async -> JSONObject {
        request.str("t") == "sync" ? ["t": "sync", "data": "{}"] : ["t": "error", "msg": "Not supported"]
    }
    func pairing(_ state: PairingState) { states.append(state) }
}

@MainActor
final class FakeHost: PortableHost {
    let secretStore: SecretStore = MemorySecretStore()
    let libraryData = LibraryData()
    var addons: [(String, Bool)] = []
    var settings = AppSettings()
    var settingsBase: JSONObject = [:]
    func libraryChanged() {}
    func addonList() -> [(String, Bool)] { addons }
    func setAddons(_ wanted: [(String, Bool)], removeOthers: Bool) async {
        for (u, e) in wanted { if let i = addons.firstIndex(where: { $0.0 == u }) { addons[i].1 = e } else { addons.append((u, e)) } }
        if removeOthers { addons = addons.filter { a in wanted.contains { $0.0 == a.0 } } }
    }
    func portableSettings() -> JSONObject { settings.portable(base: settingsBase) }
    func applyPortableSettings(_ o: JSONObject) { settingsBase = o; settings.apply(portable: o) }
}

private func d(_ s: String) -> Data { Data(base64Encoded: s)! }

@MainActor
func runConnectTests() async {
    // ---------- byte for byte with Android ----------
    let privI = try! P256.KeyAgreement.PrivateKey(derRepresentation: d(V_privI))
    let privR = try! P256.KeyAgreement.PrivateKey(derRepresentation: d(V_privR))
    check(ConnectCrypto.publicBytes(privI) == d(V_pubI), "public key DER matches Java's")
    check(ConnectCrypto.publicBytes(privR) == d(V_pubR), "responder public key DER matches")
    let secret = try! ConnectCrypto.agree(privI, d(V_pubR))
    check(secret == d(V_secret), "ECDH secret matches Java's")
    check((try! ConnectCrypto.agree(privR, d(V_pubI))) == secret, "ECDH both ways")
    check(ConnectCrypto.code(secret, d(V_pubI), d(V_pubR)) == V_code, "6-digit code matches Android")
    let pair = ConnectCrypto.pairKey(secret, d(V_pubI), d(V_pubR))
    check(pair == d(V_pair), "pair key matches")
    check(ConnectCrypto.hkdf(pair, "dipash-i2r", salt: ConnectCrypto.sha256(d(V_nI), d(V_nR))) == d(V_i2r), "i2r key")
    check(ConnectCrypto.hkdf(pair, "dipash-r2i", salt: ConnectCrypto.sha256(d(V_nI), d(V_nR))) == d(V_r2i), "r2i key")
    let responder = ConnectCrypto.channel(pair, initiatorNonce: d(V_nI), responderNonce: d(V_nR), initiator: false)
    let opened = try? responder.open(d(V_sealedAuth))
    check(opened.flatMap { String(data: $0, encoding: .utf8) } == "{\"t\":\"auth\"}", "opens a message Android sealed")
    let initiator = ConnectCrypto.channel(pair, initiatorNonce: d(V_nI), responderNonce: d(V_nR), initiator: true)
    check((try? initiator.seal(Data("{\"t\":\"auth\"}".utf8))) == d(V_sealedAuth), "seals exactly as Android does")
    check((try? responder.open(d(V_sealedAuth))) == nil, "a replayed message is refused")

    let t0 = Date()
    check(ConnectCrypto.pbkdf2("long passphrase", salt: d(V_pbkdf2Salt), rounds: SyncCodec.rounds) == d(V_pbkdf2Key), "PBKDF2 matches Java's")
    print("  (PBKDF2 210k rounds: \(String(format: "%.1f", Date().timeIntervalSince(t0))) s on this machine)")
    let plain = try? SyncCodec.decrypt(d(V_syncFile), passphrase: "long passphrase")
    check(plain.flatMap { String(data: $0, encoding: .utf8) }?.contains("\"app\":\"Dipash\"") == true, "reads a sync file Android wrote")
    check((try? SyncCodec.decrypt(d(V_syncFile), passphrase: "wrong passphrase")) == nil, "wrong passphrase refused")
    let mine = try! SyncCodec.encrypt(Data("hello".utf8), passphrase: "long passphrase")
    check((try? SyncCodec.decrypt(mine, passphrase: "long passphrase")) == Data("hello".utf8), "own sync file round trip")
    var tampered = [UInt8](mine); tampered[20] ^= 1
    check((try? SyncCodec.decrypt(Data(tampered), passphrase: "long passphrase")) == nil, "changed header refused")
    check(Wire.encode(1, Data([9, 9])) == Data([1, 0, 0, 0, 2, 9, 9]), "frame layout")

    // ---------- pairing and a session, both roles ----------
    let rStore = MemorySecretStore(), iStore = MemorySecretStore()
    let handler = RecordingHandler()
    let server = ConnectResponder(identity: ConnectIdentity(id: "ipad", name: "iPad"), peers: PeerStore(secrets: rStore), handler: handler)
    let me = ConnectIdentity(id: "phone", name: "Galaxy S24")
    do {
        let (a, b) = Pipe.pair()
        let serving = Task { await server.serve(Wire(b)) }
        _ = try? await ConnectClient.beginPairing(me, Wire(a)).wire
        await serving.value
        check(handler.states.isEmpty, "pairing refused while not open")
    }
    server.openPairing()
    var (a, b) = Pipe.pair()
    var serving = Task { [b] in await server.serve(Wire(b)) }
    let pending = try! await ConnectClient.beginPairing(me, Wire(a))
    check(pending.peerName == "iPad" && pending.peerId == "ipad", "pair2 names")
    for _ in 0..<200 where handler.lastCode == nil { try? await Task.sleep(nanoseconds: 5_000_000) }
    let code = handler.lastCode ?? ""
    check(code.count == 6, "code shown")
    check(!server.pairingOpen, "one attempt per open")
    let ok = await pending.confirm(code, peers: PeerStore(secrets: iStore))
    await serving.value
    check(ok, "same code pairs")
    check(PeerStore(secrets: rStore).get("phone")?.key == PeerStore(secrets: iStore).get("ipad")?.key, "both keep the same key")
    check(handler.states.last == .paired(peerName: "Galaxy S24"), "paired state")
    let stored = (try? JSONSerialization.jsonObject(with: Data(rStore.get("connect_peers")!.utf8))) as? [JSONObject]
    check(stored?.first?.str("id") == "phone" && stored?.first?.str("key") != nil, "peer stored like Android")

    // A wrong code ends the attempt and saves nothing.
    server.openPairing()
    (a, b) = Pipe.pair()
    serving = Task { [b] in await server.serve(Wire(b)) }
    let other = try! await ConnectClient.beginPairing(ConnectIdentity(id: "x", name: "X"), Wire(a))
    check(!(await other.confirm("000000" == handler.lastCode ? "111111" : "000000", peers: PeerStore(secrets: MemorySecretStore()))), "wrong code fails")
    await serving.value
    check(PeerStore(secrets: rStore).get("x") == nil, "wrong code saves nothing")

    // Session
    (a, b) = Pipe.pair()
    serving = Task { [b] in await server.serve(Wire(b)) }
    let peer = PeerStore(secrets: iStore).get("ipad")!
    let session = try! await ConnectClient.open(me, peer, Wire(a))
    let reply = try? await session.request(["t": "sync", "data": "{}"])
    check(reply?.str("t") == "sync", "session request answered")
    check((try? await session.request(["t": "cmd"]))?.str("t") == "error", "unsupported requests say so")
    session.close()
    await serving.value
    (a, b) = Pipe.pair()
    serving = Task { [b] in await server.serve(Wire(b)) }
    let stranger = try? await ConnectClient.open(ConnectIdentity(id: "nobody", name: "N"), PairedPeer(id: "ipad", name: "iPad", key: Data(count: 32)), Wire(a))
    await serving.value
    check(stranger == nil, "unknown devices get no session")

    // ---------- library, settings, vault, setup ----------
    let lib = LibraryData()
    let film = Title(id: "tt0133093", type: .movie, name: "The Matrix")
    lib.toggleWatchlist(film, now: Date(timeIntervalSince1970: 100))
    lib.record(key: "tt0944947:1:2", title: Title(id: "tt0944947", type: .series, name: "Game of Thrones"), episodeLine: "S1 E2", position: 600_000, duration: 3_000_000, now: Date(timeIntervalSince1970: 200))
    let pl = lib.portableLibrary(), ph = lib.portableHistory()
    check(pl.first?.str("id") == "tt0133093" && pl.first?.bool("watchlist") == true && pl.first?.int64("updatedAt") == 100_000, "library in Android's format")
    check(ph.first?.str("title") == "Game of Thrones · S1 E2" && ph.first?.int64("updatedAt") == 200_000, "history in Android's format")

    let other2 = LibraryData()
    let (l, h) = other2.merge(library: pl, history: ph)
    check(l == 1 && h == 1 && other2.inWatchlist("tt0133093"), "merge brings both")
    check(other2.progress["tt0944947:1:2"]?.episodeLine == "S1 E2" && other2.progress["tt0944947:1:2"]?.title.type == .series, "episode comes back as a series")
    lib.toggleWatchlist(film, now: Date(timeIntervalSince1970: 300))
    other2.merge(library: lib.portableLibrary(), history: [])
    check(!other2.inWatchlist("tt0133093"), "a removal travels")
    other2.merge(library: [["id": "tt0133093", "watchlist": true, "updatedAt": 250_000]], history: [])
    check(!other2.inWatchlist("tt0133093"), "an older change loses")
    let roundTrip = try! JSONDecoder().decode(LibraryData.self, from: JSONEncoder().encode(other2))
    check(roundTrip.watchlistAt["tt0133093"] != nil, "watchlist times are saved")

    var st = AppSettings()
    st.apply(portable: ["subSize": "Large", "subColor": "Yellow", "languages": "hi,en", "autoSubtitles": true, "theme": "Dark"])
    check(st.subSize == .large && st.subColor == .yellow && st.preferredAudio == "hi" && st.fallbackAudio == "en" && st.subtitlesAuto, "Android settings applied")
    let back = st.portable(base: ["theme": "Dark", "subEdge": "Outline"])
    check(back.str("theme") == "Dark" && back.str("subEdge") == "Outline" && back.str("subSize") == "Large" && back.str("languages") == "hi,en", "unknown settings passed on")

    var now = Date(timeIntervalSince1970: 1)
    let hostA = FakeHost(); hostA.secretStore.put("tb_key", "A-tb"); hostA.secretStore.put("tmdb_key", "A-tmdb"); hostA.addons = [("https://a/manifest.json", true), ("https://off/manifest.json", false)]
    let va = Vault(host: hostA) { now }
    let first = await va.step(nil)
    now = Date(timeIntervalSince1970: 2)
    let hostB = FakeHost(); hostB.secretStore.put("mdblist_key", "B-mdb")
    let vb = Vault(host: hostB) { now }
    let sb = await vb.step(first.out)
    check(sb.keysChanged && hostB.secretStore.get("tb_key") == "A-tb" && hostB.secretStore.get("mdblist_key") == "B-mdb", "first vault sync keeps own keys and adds the file's")
    check(hostB.addons.count == 2 && hostB.addons[1].1 == false, "add-ons come with their on/off state")
    now = Date(timeIntervalSince1970: 3)
    _ = await va.step(sb.out)
    check(hostA.secretStore.get("mdblist_key") == "B-mdb", "newer set reaches the first device")
    now = Date(timeIntervalSince1970: 4)
    hostA.secretStore.remove("tmdb_key")
    let changed = await va.step(nil)
    now = Date(timeIntervalSince1970: 5)
    _ = await vb.step(changed.out)
    check(hostB.secretStore.get("tmdb_key") == nil, "a removed key is removed everywhere")
    check(!(await vb.step(changed.out)).applied, "nothing new, nothing applied")

    // The Android vault format: secrets, addons [{url, enabled}], settings, at.
    let android: JSONObject = ["at": Int64(9_000), "secrets": ["tb_key": "droid", "trakt_access": "t"], "addons": [["url": "https://x/manifest.json", "enabled": true]], "settings": ["subSize": "Small", "theme": "Light"]]
    let hostC = FakeHost()
    _ = await Vault(host: hostC) { Date(timeIntervalSince1970: 10) }.step(android)
    check(hostC.secretStore.get("trakt_access") == "t" && hostC.settings.subSize == .small && hostC.portableSettings().str("theme") == "Light", "reads Android's vault, keeps what it doesn't use")

    hostA.secretStore.put("connect_peers", "[]"); hostA.secretStore.put("syncfile_phrase", "long passphrase")
    hostA.libraryData.toggleWatchlist(film)
    let bundle = SetupBundle.export(hostA)
    check((bundle["secrets"] as? JSONObject)?["connect_peers"] == nil && (bundle["secrets"] as? JSONObject)?["syncfile_phrase"] as? String == "long passphrase", "setup sends keys, not pairings")
    let hostD = FakeHost()
    let summary = try? await SetupBundle.apply(hostD, bundle)
    check(summary?.contains("keys and logins") == true && hostD.secretStore.get("tb_key") == "A-tb" && hostD.libraryData.inWatchlist("tt0133093"), "setup applied: \(summary ?? "nil")")

    let migrated = MemorySecretStore(); migrated.put("rd_token", "r"); migrated.put("tmdb.key", "m")
    PortableSecrets.migrate(migrated)
    check(migrated.get("rd_access") == "r" && migrated.get("tmdb_key") == "m" && migrated.get("rd_token") == nil, "old key names migrate")
}
