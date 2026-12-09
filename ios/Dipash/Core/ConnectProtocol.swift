import Foundation

/// A byte stream to another device (a TCP connection on iPhone; an in-memory pipe in tests).
protocol ByteStream: AnyObject {
    func write(_ data: Data) async throws
    /// Exactly `count` bytes, or throws when the stream ends or `timeout` passes.
    func read(_ count: Int, timeout: TimeInterval) async throws -> Data
    func close()
}

/// This device, as other Dipash devices see it.
struct ConnectIdentity: Equatable { let id: String; let name: String }

/// A device paired with this one. The key never leaves the Keychain.
struct PairedPeer: Equatable { let id: String; let name: String; let key: Data }

/// The paired devices, one Keychain secret ("connect_peers"), in the same format as Android.
final class PeerStore {
    private let secrets: SecretStore
    private let lock = NSLock()
    static let key = "connect_peers"
    init(secrets: SecretStore) { self.secrets = secrets }

    func all() -> [PairedPeer] {
        lock.lock(); defer { lock.unlock() }
        guard let raw = secrets.get(PeerStore.key), let arr = (try? JSONSerialization.jsonObject(with: Data(raw.utf8))) as? [JSONObject] else { return [] }
        return arr.compactMap { o in
            guard let id = o.str("id"), let name = o.str("name"), let k = o.str("key").flatMap({ Data(base64Encoded: $0) }) else { return nil }
            return PairedPeer(id: id, name: name, key: k)
        }
    }

    func get(_ id: String) -> PairedPeer? { all().first { $0.id == id } }
    func save(_ p: PairedPeer) { write(all().filter { $0.id != p.id } + [p]) }
    func remove(_ id: String) { write(all().filter { $0.id != id }) }

    private func write(_ list: [PairedPeer]) {
        lock.lock(); defer { lock.unlock() }
        if list.isEmpty { secrets.remove(PeerStore.key); return }
        let arr = list.map { ["id": $0.id, "name": $0.name, "key": $0.key.base64EncodedString()] }
        if let d = try? JSONSerialization.data(withJSONObject: arr), let s = String(data: d, encoding: .utf8) { secrets.put(PeerStore.key, s) }
    }
}

/// Frames: a type byte (0 plain JSON, 1 sealed), a big-endian Int32 length, then the bytes.
final class Wire {
    static let maxFrame = 8 * 1024 * 1024
    let stream: ByteStream
    var channel: SecureChannel?
    var timeout: TimeInterval = 10
    /// True once a frame's header has arrived and until its body has: a failure then means a message was cut off.
    private(set) var midFrame = false

    init(_ stream: ByteStream) { self.stream = stream }

    struct Frame { let json: JSONObject; let sealed: Bool }

    static func encode(_ type: UInt8, _ bytes: Data) -> Data {
        let n = UInt32(bytes.count)
        return Data([type, UInt8(n >> 24 & 0xff), UInt8(n >> 16 & 0xff), UInt8(n >> 8 & 0xff), UInt8(n & 0xff)]) + bytes
    }

    func sendPlain(_ o: JSONObject) async throws { try await stream.write(Wire.encode(0, try JSONSerialization.data(withJSONObject: o))) }

    func send(_ o: JSONObject) async throws {
        guard let ch = channel else { throw ConnectError.security("Not secured") }
        try await stream.write(Wire.encode(1, try ch.seal(try JSONSerialization.data(withJSONObject: o))))
    }

    func receive() async throws -> Frame {
        let head = [UInt8](try await stream.read(5, timeout: timeout))
        midFrame = true
        let len = Int(UInt32(head[1]) << 24 | UInt32(head[2]) << 16 | UInt32(head[3]) << 8 | UInt32(head[4]))
        guard len <= Wire.maxFrame else { throw ConnectError.message("Frame too large") }
        let body = len == 0 ? Data() : try await stream.read(len, timeout: timeout)
        midFrame = false
        switch head[0] {
        case 0: return Frame(json: try Wire.object(body), sealed: false)
        case 1:
            guard let ch = channel else { throw ConnectError.security("Unexpected sealed frame") }
            return Frame(json: try Wire.object(try ch.open(body)), sealed: true)
        default: throw ConnectError.message("Unknown frame")
        }
    }

    func receiveSealed() async throws -> JSONObject {
        let f = try await receive()
        guard f.sealed else { throw ConnectError.security("Expected an encrypted message") }
        return f.json
    }

    private static func object(_ d: Data) throws -> JSONObject {
        guard let o = (try? JSONSerialization.jsonObject(with: d)) as? JSONObject else { throw ConnectError.message("Unreadable message") }
        return o
    }

    func close() { stream.close() }
}

/// Pairing progress on the listening device, for its screen.
enum PairingState: Equatable {
    case off, waiting
    case showCode(code: String, peerName: String)
    case paired(peerName: String)
    case failed(String)
}

/// What the listening device does with requests from a paired device.
protocol ConnectHandler: AnyObject {
    func handle(from: PairedPeer, request: JSONObject) async -> JSONObject
    func pairing(_ state: PairingState)
}

private func b64(_ d: Data) -> String { d.base64EncodedString() }
private func unb64(_ s: String?) throws -> Data {
    guard let s = s, let d = Data(base64Encoded: s) else { throw ConnectError.message("Unreadable message") }
    return d
}

/// The listening side of one connection: pairing or an encrypted session. Same steps as Dipash for Android.
final class ConnectResponder {
    let identity: ConnectIdentity
    let peers: PeerStore
    weak var handler: ConnectHandler?
    private let lock = NSLock()
    private var _pairingOpen = false
    var pairingOpen: Bool { lock.lock(); defer { lock.unlock() }; return _pairingOpen }

    init(identity: ConnectIdentity, peers: PeerStore, handler: ConnectHandler?) { self.identity = identity; self.peers = peers; self.handler = handler }

    func openPairing() { lock.lock(); _pairingOpen = true; lock.unlock(); handler?.pairing(.waiting) }
    func closePairing() {
        lock.lock(); let was = _pairingOpen; _pairingOpen = false; lock.unlock()
        if was { handler?.pairing(.off) }
    }

    /// One attempt at a time: taking the pairing closes it.
    private func takePairing() -> Bool { lock.lock(); defer { lock.unlock() }; let was = _pairingOpen; _pairingOpen = false; return was }

    func serve(_ wire: Wire) async {
        defer { wire.close() }
        wire.timeout = 10
        guard let first = try? await wire.receive().json else { return }
        switch first.str("t") {
        case "pair1": try? await respondPairing(wire, first)
        case "hello": try? await respondSession(wire, first)
        default: try? await wire.sendPlain(["t": "error"])
        }
    }

    private func respondPairing(_ wire: Wire, _ pair1: JSONObject) async throws {
        guard takePairing() else {
            try await wire.sendPlain(["t": "refused", "why": "Open Pair a device on \(identity.name) first"]); return
        }
        guard let peerId = pair1.str("id") else { return }
        let peerName = String((pair1.str("name") ?? "Device").prefix(60))
        let commit = try unb64(pair1.str("commit")), nI = try unb64(pair1.str("nonce"))
        let k = ConnectCrypto.newKey()
        let pubR = ConnectCrypto.publicBytes(k)
        let nR = ConnectCrypto.random()
        try await wire.sendPlain(["t": "pair2", "id": identity.id, "name": identity.name, "pub": b64(pubR), "nonce": b64(nR)])
        let pair3 = try await wire.receive().json
        let pubI = try unb64(pair3.str("pub"))
        guard ConnectCrypto.sha256(pubI) == commit else { handler?.pairing(.failed("The other device didn't follow the pairing steps")); return }
        let secret = try ConnectCrypto.agree(k, pubI)
        handler?.pairing(.showCode(code: ConnectCrypto.code(secret, pubI, pubR), peerName: peerName))
        let key = ConnectCrypto.pairKey(secret, pubI, pubR)
        wire.channel = ConnectCrypto.channel(key, initiatorNonce: nI, responderNonce: nR, initiator: false)
        wire.timeout = 120
        guard let confirm = try? await wire.receive() else { handler?.pairing(.failed("Pairing timed out")); return }
        guard confirm.sealed, confirm.json.str("t") == "paired" else { handler?.pairing(.failed("The code didn't match. Try again.")); return }
        peers.save(PairedPeer(id: peerId, name: peerName, key: key))
        try await wire.send(["t": "paired"])
        handler?.pairing(.paired(peerName: peerName))
    }

    private func respondSession(_ wire: Wire, _ hello: JSONObject) async throws {
        guard let id = hello.str("id"), let peer = peers.get(id) else {
            // Shown on this screen too, so a failed send isn't silent here (owner: TV stuck on "paired").
            handler?.pairing(.failed("A device tried to connect, but \(identity.name) doesn't have it saved as paired. Pair again."))
            try await wire.sendPlain(["t": "unknown"]); return
        }
        let nI = try unb64(hello.str("nonce"))
        let nR = ConnectCrypto.random()
        try await wire.sendPlain(["t": "hello", "id": identity.id, "nonce": b64(nR)])
        wire.channel = ConnectCrypto.channel(peer.key, initiatorNonce: nI, responderNonce: nR, initiator: false)
        wire.timeout = 60
        while true {
            let req: JSONObject
            do { req = try await wire.receiveSealed() } catch {
                // An idle connection timing out is normal; a message cut off halfway is not, so say so here.
                if wire.midFrame { handler?.pairing(.failed("Something from \(peer.name) didn't arrive in full. On \(peer.name), send again.")) }
                return
            }
            let reply: JSONObject
            if req.str("t") == "auth" { reply = ["t": "ok", "name": identity.name] }
            else if let h = handler { reply = await h.handle(from: peer, request: req) }
            else { reply = ["t": "error", "msg": "Not supported"] }
            try await wire.send(reply)
        }
    }
}

/// The connecting side.
enum ConnectClient {
    /// First half of pairing: returns once the other screen shows its code.
    static func beginPairing(_ me: ConnectIdentity, _ wire: Wire) async throws -> PendingPairing {
        do {
            wire.timeout = 15
            let k = ConnectCrypto.newKey()
            let pubI = ConnectCrypto.publicBytes(k)
            let nI = ConnectCrypto.random()
            try await wire.sendPlain(["t": "pair1", "id": me.id, "name": me.name, "commit": b64(ConnectCrypto.sha256(pubI)), "nonce": b64(nI)])
            let pair2 = try await wire.receive().json
            if pair2.str("t") == "refused" { throw ConnectError.message(pair2.str("why") ?? "The other device isn't ready to pair") }
            guard pair2.str("t") == "pair2", let peerId = pair2.str("id") else { throw ConnectError.message("Unexpected answer") }
            let pubR = try unb64(pair2.str("pub")), nR = try unb64(pair2.str("nonce"))
            try await wire.sendPlain(["t": "pair3", "pub": b64(pubI)])
            let secret = try ConnectCrypto.agree(k, pubR)
            let key = ConnectCrypto.pairKey(secret, pubI, pubR)
            wire.channel = ConnectCrypto.channel(key, initiatorNonce: nI, responderNonce: nR, initiator: true)
            return PendingPairing(wire: wire, peerId: peerId, peerName: String((pair2.str("name") ?? "Device").prefix(60)), code: ConnectCrypto.code(secret, pubI, pubR), key: key)
        } catch { wire.close(); throw error }
    }

    final class PendingPairing {
        let wire: Wire
        let peerId: String
        let peerName: String
        /// What this side worked out; the user must type the code the other screen shows.
        let code: String
        private let key: Data
        init(wire: Wire, peerId: String, peerName: String, code: String, key: Data) { self.wire = wire; self.peerId = peerId; self.peerName = peerName; self.code = code; self.key = key }

        /// The code the user typed. True and saved when it matches; a wrong code ends this attempt.
        func confirm(_ typed: String, peers: PeerStore) async -> Bool {
            defer { wire.close() }
            do {
                guard ConnectCrypto.constantTimeEquals(typed.filter(\.isNumber), code) else { try? await wire.sendPlain(["t": "abort"]); return false }
                try await wire.send(["t": "paired"])
                wire.timeout = 15
                guard try await wire.receiveSealed().str("t") == "paired" else { return false }
                peers.save(PairedPeer(id: peerId, name: peerName, key: key))
                return true
            } catch { return false }
        }

        func cancel() { wire.close() }
    }

    /// An encrypted connection to a paired device.
    static func open(_ me: ConnectIdentity, _ peer: PairedPeer, _ wire: Wire) async throws -> Session {
        do {
            wire.timeout = 15
            let nI = ConnectCrypto.random()
            try await wire.sendPlain(["t": "hello", "id": me.id, "nonce": b64(nI)])
            let hello = try await wire.receive().json
            if hello.str("t") == "unknown" { throw ConnectError.message("\(peer.name) no longer knows this device. Pair again.") }
            guard hello.str("t") == "hello", hello.str("id") == peer.id else { throw ConnectError.message("That isn't \(peer.name)") }
            wire.channel = ConnectCrypto.channel(peer.key, initiatorNonce: nI, responderNonce: try unb64(hello.str("nonce")), initiator: true)
            let s = Session(wire: wire)
            guard try await s.request(["t": "auth"]).str("t") == "ok" else { throw ConnectError.message("\(peer.name) refused the connection") }
            return s
        } catch { wire.close(); throw error }
    }

    final class Session {
        let wire: Wire
        init(wire: Wire) { self.wire = wire }
        func request(_ o: JSONObject, timeout: TimeInterval = 30) async throws -> JSONObject {
            wire.timeout = timeout
            try await wire.send(o)
            return try await wire.receiveSealed()
        }
        func close() { wire.close() }
    }
}
