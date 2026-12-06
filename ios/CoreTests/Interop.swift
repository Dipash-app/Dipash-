#if os(Linux)
import Foundation
import Glibc

/// A plain TCP socket as a ByteStream, to talk to Dipash for Android's real Connect code in a test.
final class SocketStream: ByteStream {
    let fd: Int32
    init(_ fd: Int32) { self.fd = fd }

    static func connect(_ port: UInt16) throws -> SocketStream {
        let fd = socket(AF_INET, Int32(SOCK_STREAM.rawValue), 0)
        var a = sockaddr_in()
        a.sin_family = sa_family_t(AF_INET); a.sin_port = port.bigEndian; a.sin_addr.s_addr = inet_addr("127.0.0.1")
        let r = withUnsafePointer(to: &a) { $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { Glibc.connect(fd, $0, socklen_t(MemoryLayout<sockaddr_in>.size)) } }
        guard r == 0 else { Glibc.close(fd); throw ConnectError.message("connect failed") }
        return SocketStream(fd)
    }

    func write(_ data: Data) async throws {
        var off = 0
        let bytes = [UInt8](data)
        while off < bytes.count {
            let n = bytes[off...].withUnsafeBufferPointer { Glibc.send(fd, $0.baseAddress, $0.count, Int32(MSG_NOSIGNAL)) }
            guard n > 0 else { throw ConnectError.message("send failed") }
            off += n
        }
    }

    func read(_ count: Int, timeout: TimeInterval) async throws -> Data {
        var tv = timeval(tv_sec: Int(timeout), tv_usec: 0)
        setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))
        var out = [UInt8](repeating: 0, count: count)
        var got = 0
        while got < count {
            let n = out[got...].withUnsafeMutableBufferPointer { Glibc.recv(fd, $0.baseAddress, $0.count, 0) }
            guard n > 0 else { throw ConnectError.message("closed") }
            got += n
        }
        return Data(out)
    }

    func close() { Glibc.shutdown(fd, Int32(SHUT_RDWR)); Glibc.close(fd) }
}

final class InteropHandler: ConnectHandler {
    var setupData: String?
    var states: [PairingState] = []
    func handle(from: PairedPeer, request: JSONObject) async -> JSONObject {
        switch request.str("t") {
        case "sync": return ["t": "sync", "data": "{\"app\":\"Dipash\",\"format\":1,\"library\":[],\"history\":[]}"]
        case "setup": setupData = request.str("data"); return ["t": "ok"]
        default: return ["t": "error", "msg": "Not supported"]
        }
    }
    func pairing(_ state: PairingState) { states.append(state); print("  swift responder: \(state)") }
}

/// `CoreTests interop <dir>`: pairs with and sends a setup to Android's ConnectServer (its port in <dir>/android.port),
/// and serves Android's ConnectClient (this side's port in <dir>/swift.port). Run with Android's InteropTest.
@MainActor
func runInterop(_ dir: String) async -> Bool {
    // Serve: Android pairs with this side and sends a setup.
    let lfd = socket(AF_INET, Int32(SOCK_STREAM.rawValue), 0)
    var yes: Int32 = 1
    setsockopt(lfd, SOL_SOCKET, SO_REUSEADDR, &yes, socklen_t(MemoryLayout<Int32>.size))
    var a = sockaddr_in(); a.sin_family = sa_family_t(AF_INET); a.sin_port = 0; a.sin_addr.s_addr = inet_addr("127.0.0.1")
    _ = withUnsafePointer(to: &a) { $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { bind(lfd, $0, socklen_t(MemoryLayout<sockaddr_in>.size)) } }
    listen(lfd, 4)
    var len = socklen_t(MemoryLayout<sockaddr_in>.size)
    _ = withUnsafeMutablePointer(to: &a) { $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { getsockname(lfd, $0, &len) } }
    let myPort = UInt16(bigEndian: a.sin_port)
    let handler = InteropHandler()
    let store = MemorySecretStore()
    let responder = ConnectResponder(identity: ConnectIdentity(id: "swift-ipad", name: "Swift iPad"), peers: PeerStore(secrets: store), handler: handler)
    responder.openPairing()
    Thread.detachNewThread {
        while true {
            let c = accept(lfd, nil, nil)
            if c < 0 { return }
            Task.detached { await responder.serve(Wire(SocketStream(c))) }
        }
    }
    try? String(myPort).write(toFile: dir + "/swift.port", atomically: true, encoding: .utf8)

    // Connect: pair with Android, then send it a setup.
    var androidPort: UInt16?
    for _ in 0..<600 {
        if let s = try? String(contentsOfFile: dir + "/android.port", encoding: .utf8), let p = UInt16(s.trimmingCharacters(in: .whitespacesAndNewlines)) { androidPort = p; break }
        try? await Task.sleep(nanoseconds: 200_000_000)
    }
    guard let port = androidPort else { print("FAIL no android.port"); return false }
    let me = ConnectIdentity(id: "swift-iphone", name: "Swift iPhone")
    let mine = MemorySecretStore()
    var ok = true
    do {
        let pending = try await ConnectClient.beginPairing(me, Wire(try SocketStream.connect(port)))
        print("  swift → android: pair2 from \(pending.peerName), code \(pending.code)")
        let paired = await pending.confirm(pending.code, peers: PeerStore(secrets: mine))
        check(paired, "Android accepted the iPhone's pairing")
        let peer = PeerStore(secrets: mine).get(pending.peerId)!
        let session = try await ConnectClient.open(me, peer, Wire(try SocketStream.connect(port)))
        let host = FakeHost(); host.secretStore.put("tb_key", "from-swift"); host.libraryData.toggleWatchlist(Title(id: "tt0133093", type: .movie, name: "The Matrix"))
        let r = try await session.request(["t": "setup", "data": StableJSON.string(SetupBundle.export(host))])
        check(r.str("t") == "ok", "Android took the iPhone's setup: \(r)")
        let s = try await session.request(["t": "sync", "data": StableJSON.string(PortableBackup.exportSync(host))])
        check(s.str("t") == "sync" && s.str("data") != nil, "Android answered a sync")
        session.close()
    } catch { print("FAIL swift → android: \(error)"); ok = false }

    // Wait for Android to pair with this side and send its setup.
    for _ in 0..<600 where handler.setupData == nil { try? await Task.sleep(nanoseconds: 200_000_000) }
    check(handler.states.contains { if case .paired = $0 { return true }; return false }, "the iPhone paired with Android as the listener")
    if let text = handler.setupData, let o = StableJSON.parse(text) {
        let host = FakeHost()
        let summary = try? await SetupBundle.apply(host, o)
        check(host.secretStore.get("tb_key") == "from-android" && host.libraryData.inWatchlist("tt0111161"), "Android's setup applied on the iPhone: \(summary ?? "nil")")
    } else { check(false, "Android sent a setup") }
    Glibc.close(lfd)
    return ok
}
#endif
