import Foundation
import Network
import UIKit

/// Resumes a continuation once, whichever callback comes first.
private final class Once<T>: @unchecked Sendable {
    private let lock = NSLock()
    private var cont: CheckedContinuation<T, Error>?
    init(_ c: CheckedContinuation<T, Error>) { cont = c }
    func finish(_ r: Result<T, Error>) {
        lock.lock(); let c = cont; cont = nil; lock.unlock()
        c?.resume(with: r)
    }
}

/// A TCP connection as a ByteStream.
final class NWByteStream: ByteStream {
    let connection: NWConnection
    init(_ c: NWConnection) { connection = c }

    /// Waits until the connection is ready (outgoing connections).
    static func open(_ endpoint: NWEndpoint) async throws -> NWByteStream {
        let c = NWConnection(to: endpoint, using: .tcp)
        let s = NWByteStream(c)
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            let once = Once(cont)
            c.stateUpdateHandler = { state in
                switch state {
                case .ready: once.finish(.success(()))
                case .failed(let e): once.finish(.failure(e))
                case .waiting(let e): once.finish(.failure(e)); c.cancel()
                case .cancelled: once.finish(.failure(ConnectError.message("Couldn't reach the device")))
                default: break
                }
            }
            c.start(queue: .global(qos: .userInitiated))
            DispatchQueue.global().asyncAfter(deadline: .now() + 6) { if c.state != .ready { c.cancel() } }
        }
        return s
    }

    func write(_ data: Data) async throws {
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            connection.send(content: data, completion: .contentProcessed { e in if let e = e { cont.resume(throwing: e) } else { cont.resume() } })
        }
    }

    func read(_ count: Int, timeout: TimeInterval) async throws -> Data {
        let c = connection
        return try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Data, Error>) in
            let once = Once(cont)
            c.receive(minimumIncompleteLength: count, maximumLength: count) { data, _, complete, error in
                if let e = error { once.finish(.failure(e)) }
                else if let d = data, d.count == count { once.finish(.success(d)) }
                else if complete { once.finish(.failure(ConnectError.message("The other device closed the connection"))) }
                else { once.finish(.failure(ConnectError.message("Short read"))) }
            }
            DispatchQueue.global().asyncAfter(deadline: .now() + timeout) { once.finish(.failure(ConnectError.message("The other device stopped answering"))) }
        }
    }

    func close() { connection.cancel() }
}

/// A Dipash device seen on this Wi-Fi.
struct NearbyDevice: Identifiable, Equatable {
    let id: String
    let name: String
    let endpoint: NWEndpoint
    var paired: Bool
    static func == (a: NearbyDevice, b: NearbyDevice) -> Bool { a.id == b.id && a.name == b.name && a.paired == b.paired }
}

/// Receiving a whole setup from another device.
enum SetupState: Equatable {
    case off, waiting
    case receiving(from: String)
    case done(from: String, summary: String)
    case failed(String)
}

/// Dipash Connect on iPhone and iPad, compatible with Dipash for Android: set up a new device from one that's
/// already set up, and keep library and history the same. Only on the local network, no account, no server.
/// Battery: the listener runs only while "Set up from another device" is open; looking for devices only while
/// "Send my setup" is open.
@MainActor
final class ConnectService: ObservableObject, ConnectHandler {
    static let serviceType = "_dipash._tcp"
    private weak var model: AppModel?
    let identity: ConnectIdentity
    let peers: PeerStore
    private var responder: ConnectResponder!
    private var listener: NWListener?
    private var browser: NWBrowser?
    private var setupUntil = Date.distantPast

    @Published private(set) var pairing: PairingState = .off
    @Published private(set) var setup: SetupState = .off
    @Published private(set) var nearby: [NearbyDevice] = []
    @Published private(set) var listening = false

    init(model: AppModel) {
        self.model = model
        let d = UserDefaults.standard
        let id = d.string(forKey: "connect.id") ?? UUID().uuidString.lowercased()
        d.set(id, forKey: "connect.id")
        identity = ConnectIdentity(id: id, name: String(UIDevice.current.name.prefix(60)))
        peers = PeerStore(secrets: model.secrets)
        responder = ConnectResponder(identity: identity, peers: peers, handler: self)
    }

    // ---------- requests from a paired device ----------

    func handle(from: PairedPeer, request: JSONObject) async -> JSONObject {
        guard let model = model else { return ["t": "error", "msg": "Not ready"] }
        switch request.str("t") {
        case "status": return ["t": "status"]
        case "sync":
            if let text = request.str("data"), let o = StableJSON.parse(text) {
                model.library.merge(library: o.objs("library"), history: o.objs("history"))
                model.libraryChanged()
            }
            return ["t": "sync", "data": StableJSON.string(PortableBackup.exportSync(model))]
        case "setup":
            guard Date() < setupUntil else { return ["t": "error", "msg": "\(identity.name) isn't waiting for a setup. On it, open Settings → Set up from another device."] }
            guard let text = request.str("data"), let o = StableJSON.parse(text) else { return ["t": "error", "msg": "Unreadable setup"] }
            setupUntil = .distantPast
            setup = .receiving(from: from.name)
            Task { @MainActor in
                do { setup = .done(from: from.name, summary: try await SetupBundle.apply(model, o)); model.secretsChanged() }
                catch { setup = .failed(error.localizedDescription) }
            }
            return ["t": "ok"]
        default: return ["t": "error", "msg": "Not supported on iPhone and iPad yet"]
        }
    }

    nonisolated func pairing(_ state: PairingState) { Task { @MainActor in self.pairing = state } }

    // ---------- the new device ----------

    func awaitSetup() {
        setupUntil = Date().addingTimeInterval(10 * 60)
        setup = .waiting
        startListening()
        responder.openPairing()
    }

    func stopAwaitingSetup() {
        setupUntil = .distantPast
        if setup == .waiting { setup = .off }
        responder.closePairing()
        stopListening()
    }

    private func startListening() {
        guard listener == nil, let l = try? NWListener(using: .tcp) else { return }
        l.service = NWListener.Service(name: identity.name, type: ConnectService.serviceType, domain: nil, txtRecord: NWTXTRecord(["id": identity.id]))
        let responder = self.responder!
        l.newConnectionHandler = { c in
            guard ConnectService.isLocal(c.endpoint) else { c.cancel(); return }
            c.start(queue: .global(qos: .userInitiated))
            Task.detached { await responder.serve(Wire(NWByteStream(c))) }
        }
        l.stateUpdateHandler = { [weak self] s in
            Task { @MainActor in
                switch s {
                case .ready: self?.listening = true
                case .failed, .cancelled: self?.listening = false
                default: break
                }
            }
        }
        l.start(queue: .global(qos: .userInitiated))
        listener = l
    }

    private func stopListening() { listener?.cancel(); listener = nil; listening = false }

    /// Loopback, link-local and private addresses only (never the internet).
    nonisolated static func isLocal(_ e: NWEndpoint) -> Bool {
        guard case .hostPort(let host, _) = e else { return true }
        switch host {
        case .ipv4(let a):
            let b = [UInt8](a.rawValue)
            return a.isLoopback || a.isLinkLocal || b[0] == 10 || (b[0] == 172 && (16...31).contains(b[1])) || (b[0] == 192 && b[1] == 168)
        case .ipv6(let a):
            let b = [UInt8](a.rawValue)
            if let v4 = a.asIPv4 { return isLocal(.hostPort(host: .ipv4(v4), port: 1)) }
            return a.isLoopback || a.isLinkLocal || (b[0] & 0xfe) == 0xfc
        case .name: return true
        @unknown default: return false
        }
    }

    // ---------- the device that's already set up ----------

    func startBrowsing() {
        guard browser == nil else { return }
        let b = NWBrowser(for: .bonjourWithTXTRecord(type: ConnectService.serviceType, domain: nil), using: .tcp)
        b.browseResultsChangedHandler = { [weak self] results, _ in
            Task { @MainActor in self?.update(results) }
        }
        b.start(queue: .global(qos: .userInitiated))
        browser = b
    }

    func stopBrowsing() { browser?.cancel(); browser = nil; nearby = [] }

    private func update(_ results: Set<NWBrowser.Result>) {
        let paired = Set(peers.all().map(\.id))
        nearby = results.compactMap { r in
            guard case .service(let name, _, _, _) = r.endpoint, case .bonjour(let txt) = r.metadata, let id = txt["id"], id != identity.id else { return nil }
            return NearbyDevice(id: id, name: name, endpoint: r.endpoint, paired: paired.contains(id))
        }.sorted { $0.name < $1.name }
    }

    func beginPairing(_ d: NearbyDevice) async throws -> ConnectClient.PendingPairing {
        try await ConnectClient.beginPairing(identity, Wire(try await NWByteStream.open(d.endpoint)))
    }

    func confirmPairing(_ p: ConnectClient.PendingPairing, code: String) async -> Bool {
        let ok = await p.confirm(code, peers: peers)
        if ok, let i = nearby.firstIndex(where: { $0.id == p.peerId }) { nearby[i].paired = true }
        return ok
    }

    /// Sends this device's whole setup to the paired device `d`.
    func sendSetup(to d: NearbyDevice) async throws -> String {
        guard let model = model, let peer = peers.get(d.id) else { throw ConnectError.message("Pair with \(d.name) first") }
        let session = try await ConnectClient.open(identity, peer, Wire(try await NWByteStream.open(d.endpoint)))
        defer { session.close() }
        let r = try await session.request(["t": "setup", "data": StableJSON.string(SetupBundle.export(model))])
        guard r.str("t") == "ok" else { throw ConnectError.message(r.str("msg") ?? "The other device didn't accept it") }
        return "Sent. \(d.name) is setting itself up."
    }

    func forget(_ id: String) { peers.remove(id) }
}
