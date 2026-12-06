import Foundation

// Pure player logic, ported from Android's core/player (PlayerLogic.kt, PlayerMath.kt, NavTools.kt, TapTracker.kt,
// ExpertTools.kt, AgeRating.kt, Assistant.kt, Sound.kt, DeviceTools.kt). No UIKit or VLC here, so it is tested on Linux.

/// Playback speed: presets, fine steps and labels.
enum PlayerSpeed {
    static let presets: [Double] = [0.5, 0.75, 1, 1.25, 1.5, 1.75, 2]
    static let min = 0.25
    static let max = 3.0
    static let step = 0.05
    /// Held-down speed boost.
    static let boost = 2.0

    static func clamp(_ v: Double) -> Double {
        let stepped = (v / step).rounded() * step
        return (Swift.min(max, Swift.max(min, stepped)) * 100).rounded() / 100
    }

    /// "1.0×", "1.25×".
    static func label(_ v: Double) -> String {
        let r = (v * 100).rounded() / 100
        let hundredths = Int((r * 100).rounded())
        return String(format: hundredths % 10 == 0 ? "%.1f×" : "%.2f×", r)
    }

    static func same(_ a: Double, _ b: Double) -> Bool { abs(a - b) < 0.001 }
}

/// Up to three speeds of the user's own; a long press on Speed steps through 1× and them.
enum SpeedPresets {
    static let maxCount = 3

    static func clean(_ list: [Double]) -> [Double] {
        var out: [Double] = []
        for v in list.map(PlayerSpeed.clamp) where !PlayerSpeed.same(v, 1) && !out.contains(where: { PlayerSpeed.same($0, v) }) { out.append(v) }
        return Array(out.sorted().prefix(maxCount))
    }

    static func has(_ list: [Double], _ v: Double) -> Bool { list.contains { PlayerSpeed.same($0, v) } }

    /// Adds `v` (never 1×); nil when it's already there, is 1× or the list is full.
    static func add(_ list: [Double], _ v: Double) -> [Double]? {
        let c = PlayerSpeed.clamp(v)
        if PlayerSpeed.same(c, 1) || has(list, c) || list.count >= maxCount { return nil }
        return (list + [c]).sorted()
    }

    static func remove(_ list: [Double], _ v: Double) -> [Double] { list.filter { !PlayerSpeed.same($0, v) } }

    /// 1×, then each saved speed, then back to 1×.
    static func next(_ list: [Double], current: Double) -> Double {
        let cycle = [1.0] + list
        guard let i = cycle.firstIndex(where: { PlayerSpeed.same($0, current) }) else { return 1 }
        return cycle[(i + 1) % cycle.count]
    }
}

enum PlayerMath {
    /// Where a relative seek lands, kept inside the video (duration <= 0 means unknown).
    static func seekTarget(_ position: Int64, _ deltaMs: Int64, _ duration: Int64) -> Int64 {
        let t = Swift.max(0, position + deltaMs)
        return duration > 0 ? Swift.max(0, Swift.min(t, duration - 500)) : t
    }

    /// "+30 s" / "−10 s" for a run of double-taps.
    static func seekLabel(_ totalMs: Int64) -> String { (totalMs < 0 ? "−" : "+") + "\(abs(totalMs) / 1000) s" }

    /// "1:02:03" or "4:05".
    static func clock(_ ms: Int64) -> String {
        let s = Int(Swift.max(0, ms / 1000))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }

    /// "12:34.567" for Frame Explorer.
    static func preciseClock(_ ms: Int64) -> String { clock(ms) + String(format: ".%03d", Int(Swift.max(0, ms) % 1000)) }

    /// "+0.4 s", or "0.0 s".
    static func delayLabel(_ ms: Int) -> String { ms == 0 ? "0.0 s" : String(format: "%+.1f s", Double(ms) / 1000) }
}

/// Swipe-to-seek: a full-width swipe moves 90 seconds (or the whole video if shorter), never past either end.
enum SwipeSeek {
    static let fullWidthMs: Int64 = 90_000

    static func offset(_ dxFraction: Double, durationMs: Int64) -> Int64 {
        let span = (durationMs > 0 && durationMs < fullWidthMs) ? durationMs : fullWidthMs
        return Int64(dxFraction * Double(span))
    }

    static func target(_ startMs: Int64, _ offsetMs: Int64, durationMs: Int64) -> Int64 {
        let t = startMs + offsetMs
        return durationMs > 0 ? Swift.min(Swift.max(0, t), durationMs) : Swift.max(0, t)
    }

    /// "+0:45" / "−1:10".
    static func label(_ offsetMs: Int64) -> String {
        let s = abs(offsetMs) / 1000
        return (offsetMs < 0 ? "−" : "+") + String(format: "%d:%02d", s / 60, s % 60)
    }
}

/// The last few places left by a big jump in this video, newest first.
struct SeekHistory {
    let max: Int
    private(set) var positions: [Int64] = []
    init(max: Int = 8) { self.max = max }

    /// Remembers `fromMs` when a jump of at least 15 s leaves it; near-duplicates (within 5 s) are merged.
    mutating func record(from fromMs: Int64, to toMs: Int64) {
        guard abs(toMs - fromMs) >= 15_000, fromMs >= 0 else { return }
        positions.removeAll { abs($0 - fromMs) < 5_000 }
        positions.insert(fromMs, at: 0)
        if positions.count > max { positions.removeLast(positions.count - max) }
    }
}

/// How the picture fills the screen.
enum PictureMode: String, Codable, CaseIterable, Identifiable {
    case fit = "Fit", fill = "Fill", zoom = "Zoom", stretch = "Stretch", wide = "Wide", classic = "Classic", original = "Original", custom = "Custom"
    var id: String { rawValue }
    var label: String {
        switch self {
        case .fit: return "Fit"; case .fill: return "Fill"; case .zoom: return "Zoom"; case .stretch: return "Stretch"
        case .wide: return "16:9"; case .classic: return "4:3"; case .original: return "Original size"; case .custom: return "Custom"
        }
    }
    var line: String {
        switch self {
        case .fit: return "The whole picture"
        case .fill: return "Fills the screen, trims edges"
        case .zoom: return "Enlarged a little"
        case .stretch: return "Stretched to the screen"
        case .wide: return "Shown as 16:9"
        case .classic: return "Shown as 4:3"
        case .original: return "One video pixel per screen pixel"
        case .custom: return "Your pinch and position"
        }
    }
    /// The label on the Fit button ("Original size" → "Original").
    var short: String { self == .original ? "Original" : label }
    /// What the Fit button steps through (Custom comes from pinching).
    static let cycle: [PictureMode] = [.fit, .fill, .zoom, .stretch]
    static let zoomScale = 1.25
    static let maxScale = 4.0

    var next: PictureMode { PictureMode.cycle[((PictureMode.cycle.firstIndex(of: self) ?? -1) + 1) % PictureMode.cycle.count] }

    /// VLC's aspect-ratio string ("16:9"), for a screen of `w`×`h` points; nil keeps the file's own shape.
    func vlcAspect(screenW: Double, screenH: Double) -> String? {
        switch self {
        case .stretch: return PictureMode.ratio(screenW, screenH)
        case .wide: return "16:9"
        case .classic: return "4:3"
        default: return nil
        }
    }

    /// VLC's crop string: Fill crops the picture to the screen's shape so it covers it.
    func vlcCrop(screenW: Double, screenH: Double) -> String? { self == .fill ? PictureMode.ratio(screenW, screenH) : nil }

    /// The view's own scale on top of VLC's fit (Zoom, or the user's pinch for Custom).
    func viewScale(custom: Double) -> Double {
        switch self {
        case .zoom: return PictureMode.zoomScale
        case .custom: return Swift.min(PictureMode.maxScale, Swift.max(1, custom))
        default: return 1
        }
    }

    static func ratio(_ w: Double, _ h: Double) -> String? {
        guard w > 0, h > 0 else { return nil }
        return "\(Int(w.rounded())):\(Int(h.rounded()))"
    }

    /// Pan kept inside what the zoom allows, so the picture always covers its frame.
    static func clampPan(_ pan: Double, size: Double, scale: Double) -> Double {
        let limit = Swift.max(0, size * (scale - 1) / 2)
        return Swift.min(limit, Swift.max(-limit, pan))
    }
}

/// How many buttons the player shows under the timeline.
enum ControlMode: String, Codable, CaseIterable, Identifiable {
    case simple = "Simple", cinema = "Cinema", power = "Power", expert = "Expert"
    var id: String { rawValue }
    var label: String { rawValue }
    var detail: String {
        switch self {
        case .simple: return "Subtitles, audio, lock and tools"
        case .cinema: return "Adds speed, picture and picture-in-picture"
        case .power: return "Adds chapters, sleep timer and A-B repeat"
        case .expert: return "Adds playback info and the stats overlay"
        }
    }
    var showsSpeed: Bool { self != .simple }
    var showsPower: Bool { self == .power || self == .expert }
    var showsInfo: Bool { self == .expert }
}

/// What a downward swipe in the middle of the picture does. Off by default. (Android's rotation lock and
/// picture-in-picture choices aren't offered: iOS gives apps no rotation lock here, and PiP is the Apple player's.)
enum SwipeDownAction: String, Codable, CaseIterable, Identifiable {
    case off = "Off", hide = "Hide", close = "Close"
    var id: String { rawValue }
    var label: String { switch self { case .off: return "Off"; case .hide: return "Hide controls"; case .close: return "Close player" } }
    var short: String { switch self { case .off: return "Off"; case .hide: return "Hide"; case .close: return "Close" } }
    var line: String {
        switch self {
        case .off: return "Nothing happens"
        case .hide: return "Hides the controls, or closes an open panel"
        case .close: return "Closes the player; your place is saved"
        }
    }
    /// A downward swipe counts once it has travelled 15 % of the screen height.
    static func counts(dy: Double, height: Double) -> Bool { height > 0 && dy >= height * 0.15 }
}

/// Two quick taps on one side seek; while seeking, each further tap within the streak seeks again at once.
/// A lone tap counts as a tap only once `doubleMs` has passed without a second.
struct TapTracker {
    enum Action: Equatable { case wait, seek(forward: Bool) }
    static let doubleMs: Int64 = 350
    static let streakMs: Int64 = 800
    private var pendingAt: Int64 = -1
    private var streakUntil: Int64 = -1

    mutating func onTap(_ time: Int64, forward: Bool) -> Action {
        if time < streakUntil { streakUntil = time + TapTracker.streakMs; return .seek(forward: forward) }
        if pendingAt >= 0 && time - pendingAt <= TapTracker.doubleMs {
            pendingAt = -1
            streakUntil = time + TapTracker.streakMs
            return .seek(forward: forward)
        }
        pendingAt = time
        return .wait
    }

    /// True once if the pending tap stayed alone.
    mutating func confirmSingle(_ time: Int64) -> Bool {
        guard pendingAt >= 0, time - pendingAt >= TapTracker.doubleMs else { return false }
        pendingAt = -1
        return true
    }

    func streaking(_ time: Int64) -> Bool { time < streakUntil }
    mutating func reset() { pendingAt = -1; streakUntil = -1 }
}

/// A-B repeat: plays the stretch between two points over and over until cleared.
struct AbRepeat {
    static let minMs: Int64 = 1_000
    private(set) var a: Int64?
    private(set) var b: Int64?
    var active: Bool { a != nil && b != nil }

    /// First press sets A, second sets B (and starts the loop), third clears.
    mutating func press(_ pos: Int64) -> String {
        if a == nil { a = pos; return "A set" }
        if b == nil {
            if pos - (a ?? 0) < AbRepeat.minMs { return "B must be at least 1 s after A" }
            b = pos
            return "Repeating A-B"
        }
        clear()
        return "A-B repeat off"
    }

    mutating func setA(_ pos: Int64) { a = pos; if let e = b, e - pos < AbRepeat.minMs { b = nil } }
    mutating func setB(_ pos: Int64) -> Bool {
        guard let s = a, pos - s >= AbRepeat.minMs else { return false }
        b = pos
        return true
    }
    mutating func clear() { a = nil; b = nil }

    /// Where to jump once playback has run past B (or been moved well before A).
    func loopTarget(_ pos: Int64) -> Int64? {
        guard let s = a, let e = b else { return nil }
        return (pos >= e || pos < s - 2_000) ? s : nil
    }
}

/// Sync subtitles by ear: tap when a line is spoken and when its subtitle appears, in either order.
/// Positive moves the subtitles later. Taps over 30 s apart aren't the same line.
struct SyncByEar {
    static let maxMs: Int64 = 30_000
    private(set) var speechMs: Int64?
    private(set) var subtitleMs: Int64?
    mutating func speech(_ pos: Int64) { speechMs = pos }
    mutating func subtitle(_ pos: Int64) { subtitleMs = pos }
    mutating func clear() { speechMs = nil; subtitleMs = nil }
    var bothTapped: Bool { speechMs != nil && subtitleMs != nil }
    func correctionMs() -> Int64? {
        guard let s = speechMs, let t = subtitleMs, abs(s - t) <= SyncByEar.maxMs else { return nil }
        return s - t
    }
}

enum SubtitleDelay {
    static let limitMs = 30_000
    static func add(_ current: Int, _ step: Int) -> Int { Swift.min(limitMs, Swift.max(-limitMs, current + step)) }
}

enum FrameStep {
    /// One frame in ms, from the frame rate (24 fps when the file doesn't say).
    static func frameMs(_ fps: Double) -> Double { 1000 / ((fps >= 5 && fps <= 240) ? fps : 24) }
    static func target(_ pos: Int64, frames: Int, fps: Double, durationMs: Int64) -> Int64 {
        let t = Int64(Double(pos) + Double(frames) * frameMs(fps))
        let maxT = durationMs > 0 ? durationMs - 1 : Int64.max
        return Swift.min(maxT, Swift.max(0, t))
    }
    static func frameNumber(_ pos: Int64, fps: Double) -> Int64 { Int64(Double(pos) / 1000 * ((fps >= 5 && fps <= 240) ? fps : 24)) }
}

/// Time Machine: where you were after a stretch of *watching* (not of timeline). Sampled every 5 s of playing.
struct WatchTrail {
    static let stepMs: Int64 = 5_000
    static let steps: [(ms: Int64, label: String)] = [(30_000, "30 seconds ago"), (60_000, "1 minute ago"), (300_000, "5 minutes ago"), (900_000, "15 minutes ago")]
    let max: Int
    private(set) var samples: [Int64] = []
    init(max: Int = 720) { self.max = max }

    mutating func sample(_ pos: Int64) {
        samples.append(pos)
        if samples.count > max { samples.removeFirst(samples.count - max) }
    }

    func ago(_ agoMs: Int64) -> Int64? {
        let i = samples.count - 1 - Int(agoMs / WatchTrail.stepMs)
        return (i >= 0 && agoMs > 0) ? samples[i] : nil
    }
}

/// Bookmarks for one video: sorted, near-duplicates (within 3 s) merged, at most 50.
enum Bookmarks {
    static func add(_ list: [Int64], _ pos: Int64) -> [Int64] {
        Array((list.filter { abs($0 - pos) >= 3_000 } + [pos]).sorted().suffix(50))
    }
}

/// What the corner pill offers now.
enum CornerAction: Equatable { case skip(Segment), next }

enum CornerLogic {
    /// Credits with a next episode → "Next episode"; other marked parts → their skip button;
    /// no credits marked → "Next episode" near the end (90 % in or the last 90 s).
    static func at(_ markers: PlaybackMarkers, positionMs: Int64, durationMs: Int64, hasNext: Bool) -> CornerAction? {
        if let seg = markers.segmentAt(positionMs) { return (seg.kind == .credits && hasNext) ? .next : .skip(seg) }
        guard hasNext, durationMs > 0 else { return nil }
        if let credits = markers.segments.first(where: { $0.kind == .credits }) { return positionMs >= credits.startMs ? .next : nil }
        return (Double(positionMs) >= Double(durationMs) * 0.9 || durationMs - positionMs <= 90_000) ? .next : nil
    }
}

/// The next-episode countdown (Settings → Player, off by default): 10 s at the credits or as the episode ends.
enum NextCountdown {
    static let seconds = 10
    static func eligible(markers: PlaybackMarkers, positionMs: Int64, durationMs: Int64, playing: Bool, on: Bool, dismissed: Bool, sleepBlocks: Bool) -> Bool {
        guard on, !dismissed, !sleepBlocks, playing, durationMs > 0 else { return false }
        let inCredits = markers.segments.contains { $0.kind == .credits && positionMs >= $0.startMs }
        return inCredits || durationMs - positionMs <= 12_000
    }
}

/// When the age rating shows: only once the picture is up and playing, never under the controls; if covered early
/// it comes back for the time it had left (if at least `minLeft` remains).
struct AgeSchedule {
    static let showMs: Int64 = 6_000
    private(set) var left: Int64
    private var since: Int64 = -1
    let minLeft: Int64
    init(total: Int64 = AgeSchedule.showMs, minLeft: Int64 = 1_500) { left = total; self.minLeft = minLeft }
    var visible: Bool { since >= 0 }

    /// How long to keep it showing from `now`, or 0 to hide it.
    mutating func update(now: Int64, canShow: Bool) -> Int64 {
        let was = visible
        if was { left -= now - since; since = -1 }
        if !canShow || left <= 0 || (!was && left < minLeft) { return 0 }
        since = now
        return left
    }
}

/// Headphones: pausing when they go away, and carrying on if the same video is still paused when they come back
/// within ten minutes, unless the user pressed play or pause in between.
struct HeadphoneResume {
    static let windowMs: Int64 = 10 * 60_000
    private(set) var pausedAt: Int64?
    mutating func onUnplugPause(_ now: Int64) { pausedAt = now }
    mutating func onUserChoice() { pausedAt = nil }
    mutating func shouldResume(now: Int64, headphoneConnected: Bool, stillPaused: Bool) -> Bool {
        guard let at = pausedAt, headphoneConnected else { return false }
        pausedAt = nil
        return stillPaused && now - at >= 0 && now - at <= HeadphoneResume.windowMs
    }
}

/// Add-on request headers for the player. VLC can only send a User-Agent and a Referer.
enum PlayerHeaders {
    static func vlcOptions(_ headers: [String: String]) -> [String] {
        var out: [String] = []
        for (k, raw) in headers.sorted(by: { $0.key < $1.key }) {
            let v = raw.replacingOccurrences(of: "\n", with: " ").replacingOccurrences(of: "\r", with: " ").trimmingCharacters(in: .whitespaces)
            guard !v.isEmpty else { continue }
            switch k.lowercased().trimmingCharacters(in: .whitespaces) {
            case "user-agent": out.append(":http-user-agent=\(v)")
            case "referer", "referrer": out.append(":http-referrer=\(v)")
            default: continue
            }
        }
        return out
    }

    /// Header names VLC can't send (shown in Playback info so a failing stream can be explained).
    static func unsupported(_ headers: [String: String]) -> [String] {
        headers.keys.filter { !["user-agent", "referer", "referrer"].contains($0.lowercased()) }.sorted()
    }
}

/// Wording for Playback info and the stats overlay. Never shows a link's path or query (they can hold keys).
enum PlayerDiagnostics {
    static func bitrate(_ bps: Double) -> String {
        if bps <= 0 { return "—" }
        if bps >= 1_000_000 { return String(format: "%.1f Mbps", bps / 1_000_000) }
        return "\(Int((bps / 1000).rounded())) kbps"
    }

    static func channels(_ n: Int) -> String {
        switch n { case 1: return "mono"; case 2: return "stereo"; case 6: return "5.1"; case 8: return "7.1"; default: return n > 0 ? "\(n) ch" : "—" }
    }

    static func host(_ url: URL) -> String { url.isFileURL ? "this device" : (url.host ?? "—") }

    static func dropped(_ lost: Int, _ shown: Int) -> String {
        let total = lost + shown
        guard total > 0 else { return "0" }
        return String(format: "%d of %d (%.1f%%)", lost, total, Double(lost) * 100 / Double(total))
    }

    /// VLC's four-character codec code (little-endian) as text: 0x34363268 → "h264".
    static func fourcc(_ v: UInt32) -> String {
        let bytes = [v & 0xFF, (v >> 8) & 0xFF, (v >> 16) & 0xFF, (v >> 24) & 0xFF].map { UInt8($0) }
        return String(bytes: bytes, encoding: .ascii)?.trimmingCharacters(in: .whitespaces) ?? ""
    }

    static func codec(_ fourcc: String) -> String {
        switch fourcc.lowercased() {
        case "h264", "avc1", "avc3", "x264": return "H.264"
        case "hevc", "hvc1", "hev1", "h265": return "HEVC"
        case "av01": return "AV1"
        case "vp90", "vp09": return "VP9"
        case "vp80": return "VP8"
        case "mpgv", "mp2v": return "MPEG-2"
        case "mp4v": return "MPEG-4"
        case "mp4a": return "AAC"
        case "a52 ", "a52", "ac-3", "ac3": return "Dolby Digital"
        case "eac3", "ec-3": return "Dolby Digital Plus"
        case "mlp ", "mlp", "trhd": return "TrueHD"
        case "dts ", "dts", "dtsh": return "DTS"
        case "opus": return "Opus"
        case "flac": return "FLAC"
        case "mpga", "mp3 ", "mp3": return "MP3"
        case "vorb": return "Vorbis"
        case "": return "—"
        default: return fourcc.uppercased()
        }
    }

    static func fps(_ v: Double) -> String {
        guard v > 0 else { return "—" }
        return v == v.rounded() ? "\(Int(v)) fps" : String(format: "%.3f fps", v)
    }
}

// ---------- Sound ----------

enum EqPreset: String, Codable, CaseIterable, Identifiable {
    case flat = "Flat", movie = "Movie", music = "Music", voice = "Voice"
    var id: String { rawValue }
    var label: String { rawValue }
    var line: String {
        switch self { case .flat: return "As mixed"; case .movie: return "Fuller sound, clearer voices"; case .music: return "Warm lows, bright highs"; case .voice: return "Speech forward" }
    }
}

/// Gains (dB) per frequency for each preset, with bass and Dialogue Focus added on top (Android's EqCurve).
enum EqCurve {
    /// The centres of VLC's 10 equaliser bands.
    static let vlcBands: [Double] = [60, 170, 310, 600, 1_000, 3_000, 6_000, 12_000, 14_000, 16_000]

    static func gainDb(preset: EqPreset, bass: Int, dialogue: Bool, hz: Double) -> Double {
        var db: Double
        switch preset {
        case .flat: db = 0
        case .movie: db = hz < 120 ? 3 : (hz >= 1000 && hz <= 4000) ? 2 : hz > 8000 ? 1 : 0
        case .music: db = hz < 250 ? 4 : hz <= 800 ? 0 : hz <= 3000 ? -1 : hz > 6000 ? 3 : 1
        case .voice: db = hz < 200 ? -4 : (hz >= 1000 && hz <= 4000) ? 5 : hz > 8000 ? -1 : 1
        }
        if hz < 150 { db += 8 * Double(Swift.min(100, Swift.max(0, bass))) / 100 }
        if dialogue { db += hz < 200 ? -2 : (hz >= 1000 && hz <= 4000) ? 3 : 0 }
        return db
    }

    /// One gain per VLC band; nil when nothing changes the sound (the equaliser stays off).
    static func vlcGains(preset: EqPreset, bass: Int, dialogue: Bool) -> [Double]? {
        guard preset != .flat || bass > 0 || dialogue else { return nil }
        return vlcBands.map { gainDb(preset: preset, bass: bass, dialogue: dialogue, hz: $0) }
    }
}

// ---------- Invisible Assistant ----------

/// Learns a few habits from what the user does in the player, on this device only:
/// - the same audio language chosen by hand in the last three different titles becomes the first choice for titles
///   with no choice of their own;
/// - the same speed (not 1×) set in the last three titles becomes the starting speed for new titles;
/// - an intro or recap skipped by hand in two episodes of a show in a row is skipped for that show from then on.
/// Every action it takes is announced on screen; Settings shows what it has learned, with Forget.
enum Habits {
    static let titlesNeeded = 3
    static let skipsNeeded = 2
    static let keep = 12

    struct Pick: Codable, Equatable { var t: String; var v: String }

    static func record(_ picks: [Pick], title: String, value: String) -> [Pick] {
        Array((picks.filter { $0.t != title } + [Pick(t: title, v: value)]).suffix(keep))
    }

    static func learned(_ picks: [Pick]) -> String? {
        let last = picks.suffix(titlesNeeded)
        guard last.count == titlesNeeded, let v = last.first?.v else { return nil }
        return last.allSatisfy { $0.v == v } ? v : nil
    }
}

final class AssistantStore {
    struct State: Codable, Equatable {
        var audio: [Habits.Pick] = []
        var speed: [Habits.Pick] = []
        /// "Show|intro" → skips by hand in a row.
        var skips: [String: Int] = [:]
    }

    private let file: URL
    private(set) var state: State

    init(file: URL) {
        self.file = file
        state = (try? Data(contentsOf: file)).flatMap { try? JSONDecoder().decode(State.self, from: $0) } ?? State()
    }

    func learnedAudio() -> String? { Habits.learned(state.audio) }
    func learnedSpeed() -> Double? {
        guard let s = Habits.learned(state.speed), let v = Double(s), !PlayerSpeed.same(v, 1) else { return nil }
        return v
    }
    func autoSkip(show: String, kind: String) -> Bool { !show.isEmpty && (state.skips[key(show, kind)] ?? 0) >= Habits.skipsNeeded }

    func recordAudio(title: String, language: String?) {
        guard !title.isEmpty, let l = language?.lowercased(), !l.isEmpty, l != "und" else { return }
        update { $0.audio = Habits.record($0.audio, title: title, value: String(l.split(separator: "-").first ?? Substring(l))) }
    }

    func recordSpeed(title: String, speed: Double) {
        guard !title.isEmpty else { return }
        update { $0.speed = Habits.record($0.speed, title: title, value: String(format: "%.2f", PlayerSpeed.clamp(speed))) }
    }

    func recordSkip(show: String, kind: String) {
        guard !show.isEmpty else { return }
        update { $0.skips[self.key(show, kind)] = ($0.skips[self.key(show, kind)] ?? 0) + 1 }
    }

    func resetSkip(show: String, kind: String) {
        guard state.skips[key(show, kind)] != nil else { return }
        update { $0.skips[self.key(show, kind)] = nil }
    }

    func forget() { update { $0 = State() } }

    /// Plain lines for Settings: what it does now.
    func summary(languageName: (String) -> String) -> [String] {
        var out: [String] = []
        if let a = learnedAudio() { out.append("Audio: \(languageName(a)) first, for titles without a choice of their own") }
        if let s = learnedSpeed() { out.append("Speed: new titles start at \(PlayerSpeed.label(s))") }
        for k in state.skips.filter({ $0.value >= Habits.skipsNeeded }).keys.sorted() {
            let parts = k.split(separator: "|", maxSplits: 1).map(String.init)
            if parts.count == 2 { out.append("\(parts[0]): \(parts[1].lowercased()) skipped") }
        }
        return out
    }

    private func key(_ show: String, _ kind: String) -> String { show.trimmingCharacters(in: .whitespaces) + "|" + kind }

    private func update(_ change: (inout State) -> Void) {
        change(&state)
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let d = try? JSONEncoder().encode(state) { try? d.write(to: file, options: .atomic) }
    }
}
