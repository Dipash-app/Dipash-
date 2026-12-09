#if canImport(GoogleCast)
import SwiftUI
import GoogleCast

/// The video sent to a Chromecast.
struct CastMedia {
    let url: URL
    let title: Title
    let episodeLine: String?
    let key: String
    let startMs: Int64
}

/// What the Chromecast is doing, for the mini bar and the full controls.
struct CastStatus: Equatable {
    var device: String
    var title: String
    var playing: Bool
    var buffering: Bool
    var durationMs: Int64
    var error: String?
}

/// Google Cast with Google's own Default Media Receiver (no Dipash receiver app, no account), like Android's CastHub.
/// Speed and battery: the Cast library is only started the first time the Cast picker opens; devices are looked for
/// only while the picker is open; while casting, progress is saved every 15 s and the position is read only while a
/// control is on screen.
@MainActor
final class CastManager: NSObject, ObservableObject {
    static let shared = CastManager()

    @Published private(set) var devices: [GCKDevice] = []
    @Published private(set) var status: CastStatus?
    @Published var note: String?
    /// Goes up each time a video is sent, so the picker knows to close.
    @Published private(set) var loads = 0

    private var started = false
    private var pending: CastMedia?
    private var current: CastMedia?
    private var saveTimer: Timer?
    weak var app: AppModel?

    private var context: GCKCastContext { GCKCastContext.sharedInstance() }
    private var client: GCKRemoteMediaClient? { context.sessionManager.currentCastSession?.remoteMediaClient }

    /// Starts the Cast library once (first use).
    private func ensure() {
        guard !started else { return }
        started = true
        let criteria = GCKDiscoveryCriteria(applicationID: kGCKDefaultMediaReceiverApplicationID)
        let options = GCKCastOptions(discoveryCriteria: criteria)
        options.disableDiscoveryAutostart = true
        options.stopReceiverApplicationWhenEndingSession = true
        GCKCastContext.setSharedInstanceWith(options)
        context.discoveryManager.add(self)
        context.sessionManager.add(self)
    }

    func startDiscovery() {
        ensure()
        context.discoveryManager.startDiscovery()
        refreshDevices()
    }

    func stopDiscovery() {
        guard started else { return }
        context.discoveryManager.stopDiscovery()
    }

    private func refreshDevices() {
        let d = context.discoveryManager
        devices = (0..<d.deviceCount).map { d.device(at: $0) }
    }

    /// Sends the video to the device; it starts there once the session is up.
    func cast(_ media: CastMedia, to device: GCKDevice, app: AppModel) {
        ensure()
        self.app = app
        note = nil
        pending = media
        if let s = context.sessionManager.currentCastSession, s.device.deviceID == device.deviceID {
            load(media)
        } else {
            if context.sessionManager.hasConnectedCastSession() { _ = context.sessionManager.endSession() }
            if !context.sessionManager.startSession(with: device) { pending = nil; note = "Couldn't connect to \(device.friendlyName ?? "the Chromecast")." }
        }
    }

    private func load(_ media: CastMedia) {
        guard let client else { return }
        pending = nil
        current = media
        loads += 1
        let meta = GCKMediaMetadata(metadataType: media.title.type == .series ? .tvShow : .movie)
        meta.setString(media.title.name, forKey: kGCKMetadataKeyTitle)
        if let e = media.episodeLine { meta.setString(e, forKey: kGCKMetadataKeySubtitle) }
        if let p = media.title.poster, let u = URL(string: p) { meta.addImage(GCKImage(url: u, width: 400, height: 600)) }
        let info = GCKMediaInformationBuilder(contentURL: media.url)
        info.streamType = .buffered
        info.contentType = CastRules.mimeType(media.url)
        info.metadata = meta
        let request = GCKMediaLoadRequestDataBuilder()
        request.mediaInformation = info.build()
        request.autoplay = true
        request.startTime = TimeInterval(media.startMs) / 1000
        client.add(self)
        client.loadMedia(with: request.build())
        status = CastStatus(device: deviceName, title: title(media), playing: false, buffering: true, durationMs: 0, error: nil)
        saveTimer?.invalidate()
        saveTimer = Timer.scheduledTimer(withTimeInterval: TimeInterval(CastRules.saveEveryMs) / 1000, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.save(ended: false) }
        }
    }

    private var deviceName: String { context.sessionManager.currentCastSession?.device.friendlyName ?? "Chromecast" }
    private func title(_ m: CastMedia) -> String { m.title.name + (m.episodeLine.map { " · \($0)" } ?? "") }

    /// The Chromecast's position now (estimated between its updates); read by controls while they're on screen.
    var positionMs: Int64 { client.map { Int64(max(0, $0.approximateStreamPosition()) * 1000) } ?? 0 }

    private func publish(_ s: GCKMediaStatus?) {
        guard let m = current else { return }
        let duration = Int64(max(0, s?.mediaInformation?.streamDuration ?? 0) * 1000)
        let state = s?.playerState ?? .unknown
        var error: String?
        if state == .idle, s?.idleReason == .error { error = "The Chromecast couldn't play this file" }
        status = CastStatus(device: deviceName, title: title(m), playing: state == .playing,
                            buffering: state == .buffering || state == .loading, durationMs: duration > 0 ? duration : (status?.durationMs ?? 0), error: error)
        if state == .idle, s?.idleReason == .finished { save(ended: true); stop() }
    }

    private func save(ended: Bool) {
        guard let m = current, let app, let d = status?.durationMs, d > 0 else { return }
        app.record(key: m.key, title: m.title, episodeLine: m.episodeLine, position: ended ? d : positionMs, duration: d)
    }

    func togglePlay() {
        guard let c = client else { return }
        if status?.playing == true { c.pause() } else { c.play() }
    }

    func seekBy(_ deltaMs: Int64) { seek(to: max(0, positionMs + deltaMs)) }

    func seek(to ms: Int64) {
        let o = GCKMediaSeekOptions()
        let d = status?.durationMs ?? 0
        o.interval = TimeInterval(d > 0 ? min(ms, d) : ms) / 1000
        o.relative = false
        client?.seek(with: o)
    }

    /// Stops casting and disconnects from the device.
    func stop() {
        save(ended: false)
        if started { _ = context.sessionManager.endSessionAndStopCasting(true) }
        finish()
    }

    private func finish() {
        if current != nil { save(ended: false) }
        saveTimer?.invalidate(); saveTimer = nil
        current = nil
        pending = nil
        status = nil
    }
}

extension CastManager: GCKDiscoveryManagerListener {
    nonisolated func didUpdateDeviceList() {
        Task { @MainActor in self.refreshDevices() }
    }
}

extension CastManager: GCKSessionManagerListener {
    nonisolated func sessionManager(_ sessionManager: GCKSessionManager, didStart session: GCKCastSession) {
        Task { @MainActor in if let p = self.pending { self.load(p) } }
    }

    nonisolated func sessionManager(_ sessionManager: GCKSessionManager, didFailToStart session: GCKCastSession, withError error: Error) {
        Task { @MainActor in self.pending = nil; self.note = "Couldn't connect to the Chromecast." }
    }

    nonisolated func sessionManager(_ sessionManager: GCKSessionManager, didEnd session: GCKCastSession, withError error: Error?) {
        Task { @MainActor in self.finish() }
    }
}

extension CastManager: GCKRemoteMediaClientListener {
    nonisolated func remoteMediaClient(_ client: GCKRemoteMediaClient, didUpdate mediaStatus: GCKMediaStatus?) {
        Task { @MainActor in self.publish(mediaStatus) }
    }
}
#endif
