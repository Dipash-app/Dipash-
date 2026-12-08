import Foundation

/// Binge match: when the next episode of a show starts, one-tap Play prefers the same release as the episode
/// before (same release group, same quality), so audio, subtitles and picture stay the same across a season.
/// Only a tie-break inside `StreamPicker`: the one-tap order, the rules and "ready now" always come first.
/// Same rule as Android (`BingeMatch.kt`).
enum BingeMatch {
    /// What made the last episode's release: its group ("NTb", "FLUX") and resolution ("1080p").
    struct Like: Equatable { let group: String; let resolution: String? }

    /// True when the stream is the same release group (and quality, when known) as `like`.
    static func same(_ s: AddonStream, _ like: Like?) -> Bool {
        guard let like, let g = group(s), g.caseInsensitiveCompare(like.group) == .orderedSame else { return false }
        let r = s.info.resolution
        return like.resolution == nil || r == nil || r == like.resolution
    }

    static func like(_ s: AddonStream) -> Like? { group(s).map { Like(group: $0, resolution: s.info.resolution) } }

    static func group(_ s: AddonStream) -> String? {
        if let g = releaseGroup(s.filename) { return g }
        for line in (s.description ?? "").split(separator: "\n") {
            if let g = releaseGroup(line.trimmingCharacters(in: .whitespaces)) { return g }
        }
        return nil
    }

    /// Words that end a release name but aren't a group ("WEB-DL", "DD5.1", "x264"…).
    private static let notGroups: Set<String> = [
        "dl", "rip", "web", "webdl", "webrip", "hdtv", "bluray", "remux", "x264", "x265", "h264", "h265", "hevc", "avc", "av1",
        "aac", "ac3", "dts", "ddp", "atmos", "hdr", "hdr10", "dv", "sdr", "1080p", "720p", "2160p", "480p", "4k", "uhd",
        "mkv", "mp4", "avi", "multi", "dual", "proper", "repack", "eng", "hin", "sub", "subs", "esub", "esubs", "audio",
    ]
    private static let tail = try! NSRegularExpression(pattern: "-([A-Za-z0-9][A-Za-z0-9_]{1,15})(?:\\[[^\\]]*\\])?(?:\\.(?:mkv|mp4|avi|m4v|ts|webm))?\\s*$", options: .caseInsensitive)
    private static let lead = try! NSRegularExpression(pattern: "^\\[([A-Za-z0-9][A-Za-z0-9 ._-]{1,20})\\]")

    /// "Show.S01E02.1080p.WEB-DL.DDP5.1.H.264-NTb.mkv" → "NTb", or the leading "[Group]" used for anime.
    static func releaseGroup(_ name: String?) -> String? {
        guard var n = name?.trimmingCharacters(in: .whitespaces), !n.isEmpty else { return nil }
        if let slash = n.lastIndex(of: "/") { n = String(n[n.index(after: slash)...]) }
        if n.filter({ $0 == " " }).count > 2 && !n.hasPrefix("[") { return nil }
        let r = NSRange(n.startIndex..., in: n)
        if let m = tail.firstMatch(in: n, range: r), let g = Range(m.range(at: 1), in: n) {
            let s = String(n[g])
            if !notGroups.contains(s.lowercased()) && !s.allSatisfy(\.isNumber) { return s }
        }
        if let m = lead.firstMatch(in: n, range: r), let g = Range(m.range(at: 1), in: n) {
            let s = n[g].trimmingCharacters(in: .whitespaces)
            if !notGroups.contains(s.lowercased()) { return s }
        }
        return nil
    }
}

/// Start watchdog: when one-tap Play picked a stream and no picture has appeared after `limit` seconds, the app
/// moves on once to the next best source and says why. Hand-picked streams are never switched. Same as Android,
/// with a little more time as VLC opens files more slowly.
enum StartWatchdog {
    static let limit: TimeInterval = 20

    static func shouldSwitch(pictureUp: Bool, waited: TimeInterval, userBusy: Bool, ended: Bool) -> Bool {
        !pictureUp && waited >= limit && !userBusy && !ended
    }

    static func note(addon: String, next: String) -> String { "\(addon) took over \(Int(limit)) s to start · playing \(next)" }
}

/// Start-time memory: how long each add-on's streams usually take to show a picture once chosen (link + video),
/// from the last `keep` starts on this device, for Playback info. Only add-on names and seconds, kept on the device.
enum StartMemory {
    static let keep = 8
    private static let key = "startMemory"

    static func add(_ past: [Double], _ seconds: Double) -> [Double] { Array((past + [seconds]).suffix(keep)) }

    /// The middle value: one slow start doesn't swing it.
    static func usual(_ t: [Double]) -> Double? {
        guard !t.isEmpty else { return nil }
        let s = t.sorted(), m = s.count / 2
        return s.count % 2 == 1 ? s[m] : (s[m - 1] + s[m]) / 2
    }

    /// "Comet | TB 2.4 s (this one), AIOStreams 6.1 s", quickest first, at most 4 (plus this one).
    static func line(_ all: [String: [Double]], current: String?) -> String? {
        let list = all.compactMap { k, v in usual(v).map { (k, $0) } }.sorted { ($0.1, $0.0) < ($1.1, $1.0) }
        let shown = Array(list.prefix(4)) + list.dropFirst(4).filter { $0.0 == current }
        guard !shown.isEmpty else { return nil }
        return shown.map { "\($0.0) \(StartTiming.secs($0.1))" + ($0.0 == current ? " (this one)" : "") }.joined(separator: ", ")
    }

    static func load(_ d: UserDefaults = .standard) -> [String: [Double]] { d.dictionary(forKey: key) as? [String: [Double]] ?? [:] }

    static func record(_ addon: String, _ seconds: Double, _ d: UserDefaults = .standard) {
        guard !addon.isEmpty, seconds > 0, seconds <= 120 else { return }
        var all = load(d)
        all[addon] = add(all[addon] ?? [], seconds)
        d.set(all, forKey: key)
    }
}
