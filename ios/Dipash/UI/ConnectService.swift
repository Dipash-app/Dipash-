import Foundation
import Network
#if canImport(UIKit)
import UIKit
#else
import SystemConfiguration
#endif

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

    /// Large messages (a whole setup) arrive in pieces: keep reading until all `count` bytes are here.
    func read(_ count: Int, timeout: TimeInterval) async throws -> Data {
        let deadline = Date().addingTimeInterval(timeout)
        var out = Data(); out.reserveCapacity(count)
        while out.count < count {
            let left = deadline.timeIntervalSinceNow
            guard left > 0 else { throw ConnectError.message("The other device stopped answering") }
            out.append(try await chunk(min(count - out.count, 256 * 1024), timeout: left))
        }
        return out
    }

    private func chunk(_ max: Int, timeout: TimeInterval) async throws -> Data {
        let c = connection
        return try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Data, Error>) in
            let once = Once(cont)
            c.receive(minimumIncompleteLength: 1, maximumLength: max) { data, _, complete, error in
                if let e = error { once.finish(.failure(e)) }
                else if let d = data, !d.isEmpty { once.finish(.success(d)) }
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

/// The player, when one is open: what the remote reads and controls.
@MainActor
protocol RemoteTarget: AnyObject {
    func status() -> PlaybackSession?
    func command(_ c: RemoteCommand, ms: Int64)
}

/// A title another device asked this one to continue.
struct IncomingHandoff: Identifiable, Equatable {
    let id = UUID()
    let session: PlaybackSession
    let fromName: String
}

/// Dipash Connect on iPhone and iPad, compatible with Dipash for Android: set up a new device, keep library and
/// history the same, use one device as a remote for another, and move what's playing. Only on the local network,
/// no account, no server.
/// Battery: with Devices on, this device listens only while Dipash is open; it looks for other devices only while
/// a Devices screen is open, and for 12 seconds when the app opens (at most every 15 minutes) to sync.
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
    @Published private(set) var paired: [PairedPeer] = []
    @Published var incoming: IncomingHandoff?
    @Published var syncNote: String?
    weak var remoteTarget: RemoteTarget?
    private var browsers = 0
    private var foreground = false
    private var lastAutoSync = Date.distantPast
    private var pendingSync = Set<String>()
    private var sessions: [String: ConnectClient.Session] = [:]
    private var busy = Set<String>()

    init(model: AppModel) {
        self.model = model
        let d = UserDefaults.standard
        let id = d.string(forKey: "connect.id") ?? UUID().uuidString.lowercased()
        d.set(id, forKey: "connect.id")
        identity = ConnectIdentity(id: id, name: String(ConnectService.deviceName.prefix(60)))
        peers = PeerStore(secrets: model.secrets)
        responder = ConnectResponder(identity: identity, peers: peers, handler: self)
        paired = peers.all()
    }

    /// This device's name as the other devices list it (the Mac test version: the Mac's name from Sharing settings).
    private static var deviceName: String {
        #if canImport(UIKit)
        return UIDevice.current.name
        #else
        return (SCDynamicStoreCopyComputerName(nil, nil) as String?) ?? "Mac"
        #endif
    }

    private var enabled: Bool { model?.settings.connectOn ?? false }

    // ---------- app open / closed ----------

    func appActive() {
        foreground = true
        if enabled { startListening(); autoSync() }
    }

    func appBackground() {
        foreground = false
        if setup != .waiting { stopListening() }
        sessions.values.forEach { $0.close() }
        sessions = [:]
    }

    /// Settings → Devices switch.
    func enabledChanged() {
        if enabled && foreground { startListening() } else if !enabled && setup != .waiting { stopListening() }
    }

    // ---------- requests from a paired device ----------

    func handle(from: PairedPeer, request: JSONObject) async -> JSONObject {
        guard let model = model else { return ["t": "error", "msg": "Not ready"] }
        switch request.str("t") {
        case "status": return statusReply()
        case "cmd":
            if let c = RemoteCommand(rawValue: request.str("do") ?? "") { remoteTarget?.command(c, ms: request.int64("ms") ?? 0) }
            try? await Task.sleep(nanoseconds: 150_000_000)
            return statusReply()
        case "handoff":
            guard let text = request.str("session"), let ses = PlaybackSession.decode(text) else { return ["t": "error", "msg": "Unreadable"] }
            guard ses.canMove else { return ["t": "error", "msg": "Only films and series from add-ons can move between devices"] }
            // Saved as this device's own place, so its player resumes there once it has found its own stream.
            model.acceptHandoff(ses)
            remoteTarget?.command(.stop, ms: 0)
            incoming = IncomingHandoff(session: ses, fromName: from.name)
            return ["t": "ok"]
        case "sync":
            var lib = 0, hist = 0
            if let text = request.str("data"), let o = StableJSON.parse(text) {
                (lib, hist, _) = PortableBackup.mergeSync(model, o)
            }
            syncNote = "Synced with \(from.name): \(lib) titles, \(hist) history entries"
            return ["t": "sync", "data": StableJSON.string(PortableBackup.exportSync(model))]
        case "setup":
            guard Date() < setupUntil else { return ["t": "error", "msg": "\(identity.name) isn't waiting for a setup. On it, open Settings → Set up from another device."] }
            guard let text = request.str("data"), let o = StableJSON.parse(text) else {
                setup = .failed("\(from.name) sent a setup this TV couldn't read.")
                return ["t": "error", "msg": "Unreadable setup"]
            }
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

    private func statusReply() -> JSONObject {
        var o: JSONObject = ["t": "status"]
        if let s = remoteTarget?.status() { o["session"] = s.encode() }
        return o
    }

    nonisolated func pairing(_ state: PairingState) {
        Task { @MainActor in
            self.pairing = state
            if case .paired = state { self.paired = self.peers.all(); self.refreshNearbyPaired() }
        }
    }

    // ---------- pairing from the Devices screen ----------

    /// Lets a nearby device pair with this one (shows a code here) while the Devices screen is open.
    func openPairing() { startListening(); responder.openPairing() }
    func closePairing() { responder.closePairing(); if !enabled || !foreground { if setup != .waiting { stopListening() } } }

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
        if !(enabled && foreground) { stopListening() }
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

    /// Screens that look for devices call this on appear and stopBrowsing on disappear (counted).
    func startBrowsing() {
        browsers += 1
        guard browser == nil else { return }
        let b = NWBrowser(for: .bonjourWithTXTRecord(type: ConnectService.serviceType, domain: nil), using: .tcp)
        b.browseResultsChangedHandler = { [weak self] results, _ in
            Task { @MainActor in self?.update(results) }
        }
        b.start(queue: .global(qos: .userInitiated))
        browser = b
    }

    func stopBrowsing() {
        browsers = max(0, browsers - 1)
        guard browsers == 0, pendingSync.isEmpty else { return }
        browser?.cancel(); browser = nil; nearby = []
    }

    private func refreshNearbyPaired() {
        let ids = Set(peers.all().map(\.id))
        for i in nearby.indices { nearby[i].paired = ids.contains(nearby[i].id) }
    }

    private func update(_ results: Set<NWBrowser.Result>) {
        let paired = Set(peers.all().map(\.id))
        nearby = results.compactMap { r in
            guard case .service(let name, _, _, _) = r.endpoint, case .bonjour(let txt) = r.metadata, let id = txt["id"], id != identity.id else { return nil }
            return NearbyDevice(id: id, name: name, endpoint: r.endpoint, paired: paired.contains(id))
        }.sorted { $0.name < $1.name }
        // Auto-sync: paired devices that turn up while looking.
        for d in nearby where d.paired && pendingSync.contains(d.id) {
            pendingSync.remove(d.id)
            Task { _ = try? await syncWith(d.id) }
        }
    }

    private func autoSync() {
        guard enabled, !peers.all().isEmpty, Date().timeIntervalSince(lastAutoSync) > 15 * 60 else { return }
        lastAutoSync = Date()
        pendingSync = Set(peers.all().map(\.id))
        startBrowsing()
        Task {
            try? await Task.sleep(nanoseconds: 12_000_000_000)
            pendingSync = []
            stopBrowsing()
        }
    }

    // ---------- talking to a paired device ----------

    func isNearby(_ id: String) -> Bool { nearby.contains { $0.id == id } }

    /// One request to a paired device seen on this Wi-Fi; the secure session is kept and reopened once if it broke.
    func request(_ id: String, _ o: JSONObject) async throws -> JSONObject {
        guard let peer = peers.get(id) else { throw ConnectError.message("Not paired") }
        guard let d = nearby.first(where: { $0.id == id }) else { throw ConnectError.message("\(peer.name) isn't on this Wi-Fi right now, or Dipash isn't open on it with Devices on") }
        func session() async throws -> ConnectClient.Session {
            if let s = sessions[id] { return s }
            let s = try await ConnectClient.open(identity, peer, Wire(try await NWByteStream.open(d.endpoint)))
            sessions[id] = s
            return s
        }
        // One request at a time per device: the remote polls while commands are sent.
        while busy.contains(id) { try await Task.sleep(nanoseconds: 30_000_000) }
        busy.insert(id)
        defer { busy.remove(id) }
        do { return try await session().request(o) } catch {
            sessions.removeValue(forKey: id)?.close()
            return try await session().request(o)
        }
    }

    /// Exchanges library and watch history; both keep the newest change of each title.
    @discardableResult
    func syncWith(_ id: String) async throws -> String {
        guard let model = model else { throw ConnectError.message("Not ready") }
        let reply = try await request(id, ["t": "sync", "data": StableJSON.string(PortableBackup.exportSync(model))])
        guard let text = reply.str("data"), let o = StableJSON.parse(text) else { throw ConnectError.message(reply.str("msg") ?? "The other device didn't send its library") }
        let (lib, hist, _) = PortableBackup.mergeSync(model, o)
        let note = "Synced with \(peers.get(id)?.name ?? "device"): \(lib) titles, \(hist) history entries"
        syncNote = note
        return note
    }

    func status(_ id: String) async throws -> PlaybackSession? {
        try await request(id, ["t": "status"]).str("session").flatMap(PlaybackSession.decode)
    }

    func command(_ id: String, _ c: RemoteCommand, ms: Int64 = 0) async throws -> PlaybackSession? {
        try await request(id, ["t": "cmd", "do": c.rawValue, "ms": ms]).str("session").flatMap(PlaybackSession.decode)
    }

    /// Asks `id` to continue `session`; throws with the other device's reason if it can't.
    func handoff(_ id: String, _ session: PlaybackSession) async throws {
        let r = try await request(id, ["t": "handoff", "session": session.encode()])
        guard r.str("t") == "ok" else { throw ConnectError.message(r.str("msg") ?? "The other device couldn't continue it") }
    }

    func beginPairing(_ d: NearbyDevice) async throws -> ConnectClient.PendingPairing {
        try await ConnectClient.beginPairing(identity, Wire(try await NWByteStream.open(d.endpoint)))
    }

    func confirmPairing(_ p: ConnectClient.PendingPairing, code: String) async -> Bool {
        let ok = await p.confirm(code, peers: peers)
        if ok, let i = nearby.firstIndex(where: { $0.id == p.peerId }) { nearby[i].paired = true }
        if ok { paired = peers.all(); let id = p.peerId; Task { _ = try? await syncWith(id) } }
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

    func forget(_ id: String) {
        peers.remove(id)
        sessions.removeValue(forKey: id)?.close()
        paired = peers.all()
        refreshNearbyPaired()
    }
}
