import SwiftUI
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
    /// When VLC's clock last moved.
    private var lastAdvance = Date()
    /// When the user last seeked (a stall right after a seek isn't counted towards "Keeps stopping to load").
    private(set) var lastSeek = Date.distantPast
    /// When another file was put in (`replace`): the old one stopping just after isn't the end of the new one.
    private var replacedAt = Date.distantPast
    private var volumeSet = false
    /// VLC reported Opening/Playing/Paused at least once (before play() takes effect VLC 4 says Stopped).
    private var started = false
    /// The saved place, sought once playback has started. VLC 4's ":start-time" makes VLC count time and length from
    /// the start point (checked on the iPhone, Apple TV and Mac simulators: started at 20 s, 5 s later it says 5 s of
    /// a length 20 s short), which would save wrong resume places, so the place is sought instead.
    private var pendingStartMs: Int64 = 0
    private var stopping = false
    private let events = VLCEvents()
    private var pipWindow: VLCPictureInPictureWindowControlling?
    private var pipPlaying = false
    private var pipLength: Int64 = 0
    /// The loudness the user set (100 = normal, up to 200 with the boost); the sleep timer fades from it.
    private(set) var volume: Int32

    init(options: [String], volume: Int32) {
        player = VLCMediaPlayer(options: VLCController.vlc4Options(options))
        self.volume = volume
        player.delegate = events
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
        pendingStartMs = max(0, startMs)
        if startMs > 0 { timeMs = startMs }
        player.media = media
        player.play()
        startPolling()
    }

    /// Another file in the same player, at `startMs` (Smaller file, and back): the state starts over, the screen,
    /// picture in picture, colour and equaliser stay.
    func replace(_ url: URL, startMs: Int64, cachingMs: Int, headers: [String: String]) {
        started = false
        ended = false
        failed = false
        tracksReady = false
        buffering = true
        lengthMs = 0
        timeMs = max(0, startMs)
        lastTime = -1
        lastAdvance = Date()
        volumeSet = false
        events.reset()
        replacedAt = Date()
        open(url, startMs: startMs, cachingMs: cachingMs, headers: headers)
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
        if t != lastTime { lastAdvance = Date() }
        // VLC 4 moves its clock about once a second, so one unchanged poll isn't a stall: only call it buffering
        // when the clock has been stuck for over 1.5 s (or hasn't started).
        let stalled = t <= 0 || Date().timeIntervalSince(lastAdvance) > 1.5
        switch player.state {
        case .opening, .playing:
            started = true
            buffering = stalled
        case .paused:
            started = true
            buffering = false
            lastAdvance = Date()
        case .error:
            failed = true
        case .stopped, .stopping:
            // Played and then stopped by itself = the end of the file; never got going = it couldn't be played.
            if started && !stopping && !ended && !failed && Date().timeIntervalSince(replacedAt) > 3 {
                if events.sawError || timeMs <= 0 || pendingStartMs > 0 { failed = true } else { ended = true }
            }
        default:
            buffering = stalled
        }
        if events.sawError && !ended { failed = true }
        if pendingStartMs > 0 && started && t > 0 && (player.isSeekable || t > 4000) {
            let at = pendingStartMs
            pendingStartMs = 0
            // A live stream can't be sought (still not after 4 s of play): it plays from where it is.
            if player.isSeekable {
                player.time = VLCTime(int: Int32(clamping: at))
                lastSeek = Date()
                lastAdvance = Date()
                lastTime = at
                timeMs = at
                onTick?()
                return
            }
        }
        if t > 0 && pendingStartMs == 0 { timeMs = t }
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
        lastSeek = Date()
        if seconds >= 0 { player.jumpForward(Double(seconds)) } else { player.jumpBackward(Double(-seconds)) }
        timeMs = max(0, timeMs + Int64(seconds) * 1000)
        pipWindow?.invalidatePlaybackState()
    }
    func seek(_ ms: Int64) {
        lastSeek = Date()
        player.time = VLCTime(int: Int32(clamping: max(0, ms)))
        timeMs = max(0, ms)
        pipWindow?.invalidatePlaybackState()
    }
    /// Picture colour through VLC's adjust filter; switched off entirely when not in use (it costs battery).
    func setColor(_ c: ColorAdjust) {
        let f = player.adjustFilter
        if c.active {
            f.brightness.value = NSNumber(value: c.vlcBrightness)
            f.contrast.value = NSNumber(value: c.vlcContrast)
            f.saturation.value = NSNumber(value: c.vlcSaturation)
            f.isEnabled = true
        } else if f.isEnabled {
            f.isEnabled = false
        }
    }

    /// Subtitle size, live (VLC 4 can't change colour or font while playing, only the size).
    func setSubtitleScale(_ scale: Float) { player.currentSubTitleFontScale = scale }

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

    /// A subtitle link that came with an add-on stream: listed in the subtitle tracks, not switched on by itself.
    func addSubtitleLink(_ url: URL) { player.addPlaybackSlave(url, type: .subtitle, enforce: false) }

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
}

/// Catches VLC's state changes; only an error is kept (the poll reads everything else).
private final class VLCEvents: NSObject, VLCMediaPlayerDelegate {
    private let lock = NSLock()
    private var error = false
    var sawError: Bool { lock.lock(); defer { lock.unlock() }; return error }
    func reset() { lock.lock(); error = false; lock.unlock() }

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

    init(host: UIView, control: PiPMediaControl, ready: @escaping (VLCPictureInPictureWindowControlling) -> Void) {
        self.host = host
        self.control = control
        self.ready = ready
        super.init()
    }

    func setHostBounds(_ b: CGRect) { lock.lock(); hostBounds = b; lock.unlock() }

    // VLCDrawable. VLC calls these on the main thread; bounds may also be read from VLC's threads, so it is cached.
    func addSubview(_ view: UIView!) {
        guard let view else { return }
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
