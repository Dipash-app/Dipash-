import SwiftUI
import MobileVLCKit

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

/// Wraps VLC's player. Polled twice a second instead of using VLC's delegate, which keeps it simple and cheap.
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
    /// Called after every poll, so the player screen does its periodic work without a timer of its own.
    var onTick: (() -> Void)?
    private var timer: Timer?
    private var lastTime: Int64 = -1
    private var volumeSet = false
    /// The loudness the user set (100 = normal, up to 200 with the boost); the sleep timer fades from it.
    private(set) var volume: Int32

    init(options: [String], volume: Int32) {
        player = VLCMediaPlayer(options: options)
        self.volume = volume
    }

    func open(_ url: URL, startMs: Int64, cachingMs: Int, headers: [String: String]) {
        let media = VLCMedia(url: url)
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
        case .error: failed = true
        case .ended: ended = true
        case .paused: buffering = false
        default: buffering = t == lastTime || t <= 0
        }
        if t > 0 { timeMs = t }
        lastTime = t
        if playing && !volumeSet {
            volumeSet = true
            if volume != 100 { player.audio?.volume = volume }
        }
        if !tracksReady && t > 1500 { tracksReady = true }
        onTick?()
    }

    func toggle() { if player.isPlaying { player.pause() } else { player.play() }; playing = !playing }
    func jump(_ seconds: Int32) {
        if seconds >= 0 { player.jumpForward(seconds) } else { player.jumpBackward(-seconds) }
        timeMs = max(0, timeMs + Int64(seconds) * 1000)
    }
    func seek(_ ms: Int64) {
        player.time = VLCTime(int: Int32(clamping: max(0, ms)))
        timeMs = max(0, ms)
    }
    func setRate(_ r: Float) { player.rate = r; rate = r }
    func pause() { player.pause(); playing = false }
    func resume() { player.play(); playing = true }

    /// The user's loudness, 0…200 % (VLC's own volume, so it adds to the phone's).
    func setVolume(_ v: Int32) {
        volume = min(200, max(0, v))
        player.audio?.volume = volume
    }
    /// 0…1 of the user's loudness (the sleep timer fades with this).
    func setFade(_ f: Double) { player.audio?.volume = Int32(Double(volume) * max(0, min(1, f))) }

    /// Equaliser: one gain (dB) per VLC band, or nil for off. Enabled first, because VLC applies each band as it is set.
    func setEqualizer(_ gains: [Double]?) {
        guard let gains else { player.equalizerEnabled = false; return }
        player.equalizerEnabled = true
        for (i, g) in gains.enumerated() { player.setAmplification(CGFloat(min(20, max(-20, g))), forBand: UInt32(i)) }
    }

    // ---------- Timing ----------

    /// Positive shows subtitles later. VLC counts in microseconds.
    func setSubtitleDelay(ms: Int) { player.currentVideoSubTitleDelay = ms * 1000 }
    /// Positive plays the sound later.
    func setAudioDelay(ms: Int) { player.currentAudioPlaybackDelay = ms * 1000 }

    // ---------- Picture ----------

    /// Fit, Fill (cropped to the screen's shape), Stretch / 16:9 / 4:3 (a forced shape) and Original (1:1 pixels).
    /// Zoom and Custom are a scale on the view, on top of Fit.
    func applyPicture(_ mode: PictureMode, screen: CGSize) {
        let w = Double(screen.width), h = Double(screen.height)
        setCString(mode.vlcAspect(screenW: w, screenH: h)) { self.player.videoAspectRatio = $0 }
        setCString(mode.vlcCrop(screenW: w, screenH: h)) { self.player.videoCropGeometry = $0 }
        player.scaleFactor = mode == .original ? 1 : 0
    }

    /// VLC copies the string it is given, so a temporary C string is enough.
    private func setCString(_ s: String?, _ apply: (UnsafeMutablePointer<CChar>?) -> Void) {
        guard let s, let p = strdup(s) else { apply(nil); return }
        apply(p)
        free(p)
    }

    // ---------- Frames ----------

    /// One frame on (VLC steps exactly, and pauses).
    func nextFrame() { player.gotoNextFrame(); playing = false }

    /// Adds a subtitle file (downloaded first) and shows it.
    func addSubtitle(_ file: URL) { player.addPlaybackSlave(file, type: .subtitle, enforce: true); objectWillChange.send() }

    /// Saves the current picture as a JPEG (VLC writes it shortly after). Width 0 keeps the video's own size.
    func snapshot(to file: URL, width: Int32 = 640) { player.saveVideoSnapshot(at: file.path, withWidth: width, andHeight: 0) }

    /// The file's own named chapters (VLC lists them once the file is open).
    var chapters: [Chapter] {
        let list = player.chapterDescriptions(ofTitle: player.currentTitleIndex) ?? []
        return list.compactMap { e -> Chapter? in
            guard let d = e as? [AnyHashable: Any], let off = (d[VLCChapterDescriptionTimeOffset] as? NSNumber)?.int64Value else { return nil }
            return Chapter(startMs: off, title: (d[VLCChapterDescriptionName] as? String) ?? "")
        }
    }

    func stop() { timer?.invalidate(); timer = nil; onTick = nil; player.stop() }

    var audioTracks: [MediaTrack] { tracks(player.audioTrackIndexes, player.audioTrackNames) }
    var subtitleTracks: [MediaTrack] { tracks(player.videoSubTitlesIndexes, player.videoSubTitlesNames) }
    var currentAudio: Int32 { player.currentAudioTrackIndex }
    var currentSubtitle: Int32 { player.currentVideoSubTitleIndex }
    func setAudio(_ id: Int32) { player.currentAudioTrackIndex = id; objectWillChange.send() }
    func setSubtitle(_ id: Int32) { player.currentVideoSubTitleIndex = id; objectWillChange.send() }

    private func tracks(_ ids: [Any]?, _ names: [Any]?) -> [MediaTrack] {
        let i = (ids ?? []).compactMap { ($0 as? NSNumber)?.int32Value }
        let n = (names ?? []).map { ($0 as? String) ?? "Track" }
        return zip(i, n).map { MediaTrack(id: $0.0, name: $0.1) }
    }

    // ---------- Playback info ----------

    var hasPicture: Bool { player.hasVideoOut }

    /// Codec, size, frame rate and sound format of the streams VLC opened.
    var streamFacts: VLCStreamFacts {
        var f = VLCStreamFacts()
        let size = player.videoSize
        f.width = Int(size.width); f.height = Int(size.height)
        for e in player.media?.tracksInformation ?? [] {
            guard let d = e as? [AnyHashable: Any], let type = d[VLCMediaTracksInformationType] as? String else { continue }
            let codec = PlayerDiagnostics.codec(PlayerDiagnostics.fourcc((d[VLCMediaTracksInformationCodec] as? NSNumber)?.uint32Value ?? 0))
            if type == VLCMediaTracksInformationTypeVideo, f.videoCodec == "—" {
                f.videoCodec = codec
                if f.width == 0 { f.width = (d[VLCMediaTracksInformationVideoWidth] as? NSNumber)?.intValue ?? 0 }
                if f.height == 0 { f.height = (d[VLCMediaTracksInformationVideoHeight] as? NSNumber)?.intValue ?? 0 }
                let num = (d[VLCMediaTracksInformationFrameRate] as? NSNumber)?.doubleValue ?? 0
                let den = (d[VLCMediaTracksInformationFrameRateDenominator] as? NSNumber)?.doubleValue ?? 0
                if num > 0 && den > 0 { f.fps = num / den }
            } else if type == VLCMediaTracksInformationTypeAudio, f.audioCodec == "—" {
                f.audioCodec = codec
                f.channels = (d[VLCMediaTracksInformationAudioChannelsNumber] as? NSNumber)?.intValue ?? 0
                f.sampleRate = (d[VLCMediaTracksInformationAudioRate] as? NSNumber)?.intValue ?? 0
            }
        }
        return f
    }

    /// Input bitrate in bits per second (VLC's own window shows its figure ×8000 as kbit/s).
    var inputBitsPerSecond: Double { Double(player.media?.inputBitrate ?? 0) * 8_000_000 }
    var droppedFrames: (lost: Int, shown: Int) {
        guard let m = player.media else { return (0, 0) }
        return (Int(m.numberOfLostPictures), Int(m.numberOfDisplayedPictures))
    }
}

struct VideoSurface: UIViewRepresentable {
    let controller: VLCController
    func makeUIView(context: Context) -> UIView {
        let v = UIView()
        v.backgroundColor = .black
        controller.player.drawable = v
        return v
    }
    func updateUIView(_ uiView: UIView, context: Context) {}
}
