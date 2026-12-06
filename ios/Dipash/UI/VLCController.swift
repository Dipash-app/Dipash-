import SwiftUI
import AVKit
import VLCKit

struct MediaTrack: Identifiable, Hashable { let id: Int32; let name: String }

/// What VLC says about the streams in the file, for Playback info.
struct VLCStreamFacts {
    var videoCodec = "—"
    var width = 0
    var height = 0
    var fps = 0.0
    var audioCodec = "—"
    var channels = 0
    var sampleRate = 0
}

/// Wraps VLC's player (VLCKit 4). Polled twice a second; VLC's delegate is only used to catch errors reliably.
/// VLC 4 has no "ended" state: the end of the file shows up as Stopped after playback had started.
/// Track ids are positions in VLC's audio/text track lists (-1 = none).
@MainActor
final class VLCController: ObservableObject {
    let player: VLCMediaPlayer
    @Published var playing = false
    @Published var buffering = true
    @Published var timeMs: Int64 = 0
    @Published var lengthMs: Int64 = 0
    @Published var ended = false
    @Published var failed = false
    @Published var rate: Float = 1
    /// Becomes true once VLC has listed the tracks (shortly after playback starts).
    @Published var tracksReady = false
    /// VLC's picture in picture is set up for this video (VLC does it once the first frame is on screen).
    @Published private(set) var pipReady = false
    /// The video is in the picture-in-picture window.
    @Published private(set) var pipActive = false
    /// Called after every poll, so the player screen does its periodic work without a timer of its own.
    var onTick: (() -> Void)?
    private var timer: Timer?
    private var lastTime: Int64 = -1
    private var volumeSet = false
    /// VLC reported Opening/Playing/Paused at least once (before play() takes effect VLC 4 says Stopped).
    private var started = false
    private var stopping = false
    private let events = VLCEvents()
    /// Test build: VLC's log lines about the video output, shown when picture in picture isn't available.
    private let pipLog = VLCPiPLog()
    private var pipWindow: VLCPictureInPictureWindowControlling?
    private var pipPlaying = false
    private var pipLength: Int64 = 0
    /// The loudness the user set (100 = normal, up to 200 with the boost); the sleep timer fades from it.
    private(set) var volume: Int32

    init(options: [String], volume: Int32) {
        player = VLCMediaPlayer(options: VLCController.vlc4Options(options))
        self.volume = volume
        player.delegate = events
        player.libraryInstance.loggers = [pipLog]
    }

    /// VLC 4 dropped the relative subtitle size (--freetype-rel-fontsize, 16 = normal); the same sizes go in its
    /// text scale instead (100 % = normal).
    static func vlc4Options(_ options: [String]) -> [String] {
        let rel = "--freetype-rel-fontsize="
        return options.map { o in
            guard o.hasPrefix(rel), let v = Double(o.dropFirst(rel.count)), v > 0 else { return o }
            return "--sub-text-scale=\(min(500, max(10, Int((1600 / v).rounded()))))"
        }
    }

    func open(_ url: URL, startMs: Int64, cachingMs: Int, headers: [String: String]) {
        guard let media = VLCMedia(url: url) else { failed = true; return }
        // Network cache rides out slow patches on debrid links; Settings → Player → Buffer makes it bigger.
        media.addOption(":network-caching=\(cachingMs)")
        // The add-on's request headers: VLC can send a User-Agent and a Referer (nothing else).
        for o in PlayerHeaders.vlcOptions(headers) { media.addOption(o) }
        if startMs > 0 { media.addOption(":start-time=\(Double(startMs) / 1000.0)") }
        player.media = media
        player.play()
        startPolling()
    }

    private func startPolling() {
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.tick() }
        }
    }

    private func tick() {
        let t = Int64(player.time.intValue)
        if let m = player.media { lengthMs = max(lengthMs, Int64(m.length.intValue)) }
        playing = player.isPlaying
        switch player.state {
        case .opening, .playing:
            started = true
            buffering = t == lastTime || t <= 0
        case .paused:
            started = true
            buffering = false
        case .error:
            failed = true
        case .stopped, .stopping:
            // Played and then stopped by itself = the end of the file; never got going = it couldn't be played.
            if started && !stopping && !ended && !failed {
                if events.sawError || timeMs <= 0 { failed = true } else { ended = true }
            }
        default:
            buffering = t == lastTime || t <= 0
        }
        if events.sawError && !ended { failed = true }
        if t > 0 { timeMs = t }
        lastTime = t
        if playing && !volumeSet {
            volumeSet = true
            if volume != 100 { applyVolume(volume) }
        }
        if !tracksReady && t > 1500 { tracksReady = true }
        if pipPlaying != playing || pipLength != lengthMs {
            pipPlaying = playing
            pipLength = lengthMs
            pipWindow?.invalidatePlaybackState()
        }
        onTick?()
    }

    func toggle() {
        if player.isPlaying { player.pause() } else { player.play() }
        playing = !playing
        pipWindow?.invalidatePlaybackState()
    }
    func jump(_ seconds: Int32) {
        if seconds >= 0 { player.jumpForward(Double(seconds)) } else { player.jumpBackward(Double(-seconds)) }
        timeMs = max(0, timeMs + Int64(seconds) * 1000)
        pipWindow?.invalidatePlaybackState()
    }
    func seek(_ ms: Int64) {
        player.time = VLCTime(int: Int32(clamping: max(0, ms)))
        timeMs = max(0, ms)
        pipWindow?.invalidatePlaybackState()
    }
    func setRate(_ r: Float) { player.rate = r; rate = r; pipWindow?.invalidatePlaybackState() }
    func pause() { player.pause(); playing = false; pipWindow?.invalidatePlaybackState() }
    func resume() { player.play(); playing = true; pipWindow?.invalidatePlaybackState() }

    /// The user's loudness, 0…200 % (VLC's own volume, so it adds to the phone's).
    func setVolume(_ v: Int32) {
        volume = min(200, max(0, v))
        applyVolume(volume)
    }
    /// 0…1 of the user's loudness (the sleep timer fades with this).
    func setFade(_ f: Double) { applyVolume(Int32(Double(volume) * max(0, min(1, f)))) }

    private func applyVolume(_ v: Int32) {
        // Written so it compiles whether VLCKit hands `audio` (a weak property) over as optional or not.
        if let audio = player.audio as VLCAudio? { audio.volume = v }
    }

    /// Equaliser: one gain (dB) per VLC band, or nil for off. A fresh VLC 4 equaliser is filled, then given to the player.
    func setEqualizer(_ gains: [Double]?) {
        guard let gains else { player.equalizer = nil; return }
        let eq = VLCAudioEqualizer()
        for (i, band) in eq.bands.enumerated() where i < gains.count {
            band.amplification = Float(min(20, max(-20, gains[i])))
        }
        player.equalizer = eq
    }

    // ---------- Timing ----------

    /// Positive shows subtitles later. VLC counts in microseconds.
    func setSubtitleDelay(ms: Int) { player.currentVideoSubTitleDelay = ms * 1000 }
    /// Positive plays the sound later.
    func setAudioDelay(ms: Int) { player.currentAudioPlaybackDelay = ms * 1000 }

    // ---------- Picture ----------

    /// Fit, Fill (VLC 4 fits the larger side, so the picture covers the screen), Stretch / 16:9 / 4:3 (a forced shape)
    /// and Original (1:1 pixels). Zoom and Custom are a scale on the view, on top of Fit.
    func applyPicture(_ mode: PictureMode, screen: CGSize) {
        let w = Double(screen.width), h = Double(screen.height)
        player.videoAspectRatio = mode.vlcAspect(screenW: w, screenH: h)
        if mode == .original {
            player.scaleFactor = 1
        } else {
            player.scaleFactor = 0
            player.videoFitMode = mode == .fill ? .larger : .smaller
        }
    }

    // ---------- Frames ----------

    /// One frame on (VLC steps exactly, and pauses).
    func nextFrame() { player.gotoNextFrame(); playing = false }

    /// Adds a subtitle file (downloaded first) and shows it.
    func addSubtitle(_ file: URL) { player.addPlaybackSlave(file, type: .subtitle, enforce: true); objectWillChange.send() }

    /// Saves the current picture as a JPEG (VLC writes it shortly after). Width 0 keeps the video's own size.
    /// VLCKit 4 raises an Objective-C exception when there's no picture, so it's only asked when there is one.
    func snapshot(to file: URL, width: Int32 = 640) {
        guard player.hasVideoOut else { return }
        player.saveVideoSnapshot(at: file.path, withWidth: width, andHeight: 0)
    }

    /// The file's own named chapters (VLC lists them once the file is open).
    var chapters: [Chapter] {
        let title = player.currentTitleIndex
        guard title >= 0 else { return [] }
        return player.chapterDescriptions(ofTitle: title).map { c in
            Chapter(startMs: Int64(c.timeOffset.intValue), title: c.name ?? "")
        }
    }

    func stop() {
        stopping = true
        timer?.invalidate(); timer = nil; onTick = nil
        pipWindow?.stopPictureInPicture()
        pipWindow = nil
        player.stop()
    }

    // ---------- Tracks ----------

    var audioTracks: [MediaTrack] {
        player.audioTracks.enumerated().map { MediaTrack(id: Int32($0.offset), name: VLCController.trackName($0.element.trackName, $0.element.language, $0.offset)) }
    }
    var subtitleTracks: [MediaTrack] {
        player.textTracks.enumerated().map { MediaTrack(id: Int32($0.offset), name: VLCController.trackName($0.element.trackName, $0.element.language, $0.offset)) }
    }
    var currentAudio: Int32 { Int32(player.audioTracks.firstIndex { $0.isSelected } ?? -1) }
    var currentSubtitle: Int32 { Int32(player.textTracks.firstIndex { $0.isSelected } ?? -1) }
    func setAudio(_ id: Int32) {
        let list = player.audioTracks
        if id >= 0 && Int(id) < list.count { list[Int(id)].isSelectedExclusively = true }
        objectWillChange.send()
    }
    func setSubtitle(_ id: Int32) {
        let list = player.textTracks
        if id >= 0 && Int(id) < list.count { list[Int(id)].isSelectedExclusively = true } else { player.deselectAllTextTracks() }
        objectWillChange.send()
    }

    /// VLC's track name, with its language code added when the name doesn't say it (so languages are still recognised).
    private static func trackName(_ name: String, _ language: String?, _ index: Int) -> String {
        var n = name.trimmingCharacters(in: .whitespaces)
        if n.isEmpty { n = "Track \(index + 1)" }
        if let l = language?.trimmingCharacters(in: .whitespaces), !l.isEmpty, Languages.of(n) == nil,
           !n.lowercased().contains(l.lowercased()) {
            n += " [\(l)]"
        }
        return n
    }

    // ---------- Playback info ----------

    var hasPicture: Bool { player.hasVideoOut }

    /// Codec, size, frame rate and sound format of the streams VLC is playing.
    var streamFacts: VLCStreamFacts {
        var f = VLCStreamFacts()
        let size = player.videoSize
        f.width = Int(size.width); f.height = Int(size.height)
        let videos = player.videoTracks
        if let v = videos.first(where: { $0.isSelected }) ?? videos.first {
            f.videoCodec = PlayerDiagnostics.codec(PlayerDiagnostics.fourcc(v.codec))
            if let info = v.video {
                if f.width == 0 { f.width = Int(info.width) }
                if f.height == 0 { f.height = Int(info.height) }
                if info.frameRate > 0 && info.frameRateDenominator > 0 { f.fps = Double(info.frameRate) / Double(info.frameRateDenominator) }
            }
        }
        let audios = player.audioTracks
        if let a = audios.first(where: { $0.isSelected }) ?? audios.first {
            f.audioCodec = PlayerDiagnostics.codec(PlayerDiagnostics.fourcc(a.codec))
            if let info = a.audio {
                f.channels = Int(info.channelsNumber)
                f.sampleRate = Int(info.rate)
            }
        }
        return f
    }

    /// Input bitrate in bits per second (VLC counts bytes per microsecond).
    var inputBitsPerSecond: Double {
        guard let m = player.media else { return 0 }
        return Double(m.statistics.inputBitrate) * 8_000_000
    }
    var droppedFrames: (lost: Int, shown: Int) {
        guard let m = player.media else { return (0, 0) }
        let s = m.statistics
        return (Int(clamping: s.lostPictures), Int(clamping: s.displayedPictures))
    }

    // ---------- Picture in picture ----------

    /// The view VLC's picture goes into, and the object handed to VLC as its drawable. The drawable is a plain object
    /// (not the view itself), the same shape as VLCKit's own picture-in-picture example and VLC for iOS.
    func makeVideoView() -> VideoHostView {
        let host = VideoHostView()
        host.backgroundColor = .black
        let d = PiPDrawable(host: host, control: PiPMediaControl(player: player)) { [weak self] window in self?.pipIsReady(window) }
        host.drawable = d
        d.setHostBounds(UIScreen.main.bounds)
        drawable = d
        player.drawable = d
        return host
    }

    private var drawable: PiPDrawable?

    private func pipIsReady(_ window: VLCPictureInPictureWindowControlling) {
        pipWindow = window
        window.stateChangeEventHandler = { [weak self] started in
            Task { @MainActor in self?.pipActive = started }
        }
        pipReady = true
    }

    func startPiP() { pipWindow?.startPictureInPicture() }
    func stopPiP() { pipWindow?.stopPictureInPicture() }

    /// Test build: what VLC said while setting up the video, so a device run shows why picture in picture is missing.
    var pipReport: String {
        var lines: [String] = []
        lines.append("PiP supported by this device: \(AVPictureInPictureController.isPictureInPictureSupported() ? "yes" : "no")")
        lines.append("Drawable handed to VLC: \(drawable == nil ? "no" : "yes")")
        lines.append("VLC added its video view: \(drawable?.viewAdded == true ? "yes" : "no")")
        lines.append("VLC set up PiP: \(pipReady ? "yes" : "no")")
        let log = pipLog.lines
        lines.append("")
        lines.append(log.isEmpty ? "VLC logged nothing about the video output." : "VLC log (video output):")
        lines.append(contentsOf: log)
        return lines.joined(separator: "\n")
    }
}

/// Test build: keeps VLC's log lines about the video output and picture in picture: the first ones (where VLC picks
/// its video output) and the latest ones.
final class VLCPiPLog: NSObject, VLCLogging {
    private let lock = NSLock()
    private var head: [String] = []
    private var tail: [String] = []
    private let born = Date()
    private var setLevel: VLCLogLevel?

    /// Debug for the first 90 seconds (VLC names the video output it picked only at that level), then warnings only,
    /// to spare the battery. VLCKit reads this for every message.
    var level: VLCLogLevel {
        get {
            if let setLevel { return setLevel }
            return VLCLogLevel(rawValue: Date().timeIntervalSince(born) < 90 ? 3 : 1) ?? VLCLogLevel(rawValue: 0)!
        }
        set { setLevel = newValue }
    }

    var lines: [String] {
        lock.lock(); defer { lock.unlock() }
        return tail.isEmpty ? head : head + ["…"] + tail
    }

    func handleMessage(_ message: String, logLevel: VLCLogLevel, context: VLCLogContext?) {
        let module = context?.module ?? ""
        let type = context?.objectType ?? ""
        let m = module.lowercased(), t = type.lowercased(), text = message.lowercased()
        let wanted = m.contains("samplebuffer") || m.contains("pictureinpicture") || m.contains("caeagl") || m.contains("uiview")
            || m.contains("opengl") || m.contains("cvpx") || t.contains("vout") || t.contains("window") || t.contains("display")
            || text.contains("picture") || text.contains("pip")
        guard wanted else { return }
        let lvl = ["E", "W", "I", "D"][Int(max(0, min(3, logLevel.rawValue)))]
        let line = String("\(lvl) \(type)/\(module): \(message)".prefix(220))
        lock.lock()
        if head.count < 30 {
            head.append(line)
        } else {
            tail.append(line)
            if tail.count > 15 { tail.removeFirst(tail.count - 15) }
        }
        lock.unlock()
    }
}

/// Catches VLC's state changes; only an error is kept (the poll reads everything else).
private final class VLCEvents: NSObject, VLCMediaPlayerDelegate {
    private let lock = NSLock()
    private var error = false
    var sawError: Bool { lock.lock(); defer { lock.unlock() }; return error }

    @objc(mediaPlayerStateChanged:)
    func mediaPlayerStateChanged(_ newState: VLCMediaPlayerState) {
        guard newState == .error else { return }
        lock.lock(); error = true; lock.unlock()
    }
}

/// What picture in picture's play/pause/skip buttons and its timeline talk to. Times are in milliseconds.
final class PiPMediaControl: NSObject, VLCPictureInPictureMediaControlling {
    private weak var player: VLCMediaPlayer?

    init(player: VLCMediaPlayer) { self.player = player }

    func play() { player?.play() }
    func pause() { player?.pause() }

    func seek(by offset: Int64, completion: (() -> Void)!) {
        if let p = player {
            let target = max(0, Int64(p.time.intValue) + offset)
            p.time = VLCTime(int: Int32(clamping: target))
        }
        DispatchQueue.main.async { completion?() }
    }

    func mediaLength() -> Int64 {
        guard let m = player?.media else { return 0 }
        return max(0, Int64(m.length.intValue))
    }

    func mediaTime() -> Int64 {
        guard let p = player else { return 0 }
        return max(0, Int64(p.time.intValue))
    }

    func isMediaSeekable() -> Bool { player?.isSeekable ?? false }
    func isMediaPlaying() -> Bool { player?.isPlaying ?? false }
}

/// Holds VLC's video view. VLC adds its own view through the drawable; it is kept filling this view.
final class VideoHostView: UIView {
    var drawable: PiPDrawable?

    override func layoutSubviews() {
        super.layoutSubviews()
        for v in subviews { v.frame = bounds }
        if bounds != .zero { drawable?.setHostBounds(bounds) }
    }
}

/// The drawable handed to VLC (VLCKit 4). VLCDrawable puts VLC's video view into the host view; being a
/// VLCPictureInPictureDrawable makes VLC set up picture in picture and tells it how PiP controls playback.
final class PiPDrawable: NSObject, VLCDrawable, VLCPictureInPictureDrawable {
    private nonisolated(unsafe) weak var host: UIView?
    private let control: PiPMediaControl
    private let ready: (VLCPictureInPictureWindowControlling) -> Void
    private let lock = NSLock()
    private var hostBounds: CGRect = .zero
    private var added = false

    init(host: UIView, control: PiPMediaControl, ready: @escaping (VLCPictureInPictureWindowControlling) -> Void) {
        self.host = host
        self.control = control
        self.ready = ready
        super.init()
    }

    var viewAdded: Bool { lock.lock(); defer { lock.unlock() }; return added }
    func setHostBounds(_ b: CGRect) { lock.lock(); hostBounds = b; lock.unlock() }

    // VLCDrawable. VLC calls these on the main thread; bounds may also be read from VLC's threads, so it is cached.
    func addSubview(_ view: UIView!) {
        guard let view else { return }
        lock.lock(); added = true; lock.unlock()
        let put = { [weak self] in
            MainActor.assumeIsolated {
                guard let host = self?.host else { return }
                view.frame = host.bounds
                view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
                host.addSubview(view)
            }
        }
        if Thread.isMainThread { put() } else { DispatchQueue.main.async(execute: put) }
    }

    func bounds() -> CGRect {
        if Thread.isMainThread, let h = host {
            let b = MainActor.assumeIsolated { h.bounds }
            if b != .zero { return b }
        }
        lock.lock(); defer { lock.unlock() }
        return hostBounds
    }

    // VLCPictureInPictureDrawable
    func mediaController() -> VLCPictureInPictureMediaControlling! { control }

    func pictureInPictureReady() -> ((VLCPictureInPictureWindowControlling?) -> Void)! {
        let ready = self.ready
        return { window in
            guard let window else { return }
            if Thread.isMainThread { ready(window) } else { DispatchQueue.main.async { ready(window) } }
        }
    }

    /// Lets iOS move the video into picture in picture by itself when you leave the app while it plays. VLC asks the
    /// drawable for this (it isn't in VLCKit's public header, so it's exposed by name; VLC's default is also yes).
    @objc func canStartPictureInPictureAutomaticallyFromInline() -> Bool { true }
}

struct VideoSurface: UIViewRepresentable {
    let controller: VLCController
    func makeUIView(context: Context) -> VideoHostView { controller.makeVideoView() }
    func updateUIView(_ uiView: VideoHostView, context: Context) {}
}
