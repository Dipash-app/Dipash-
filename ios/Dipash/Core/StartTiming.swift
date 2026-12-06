import Foundation

/// Where the wait went when a video started, shown in Playback info: finding a stream (add-on answers), getting
/// a playable link (the debrid service), and the player opening the video until the picture moves.
struct StartTiming: Equatable {
    /// From the tap until a stream was chosen. 0 when the answers were already in (prefetch) or it was hand-picked.
    var streams: Double?
    /// From the choice until there was a link to play (a torrent resolved through the debrid service).
    var link: Double?
    /// From the player opening the link until the picture was moving.
    var video: Double?
    /// Each add-on's answer time for this video, slowest first.
    var addons: [(name: String, seconds: Double, failed: Bool)] = []
    /// Played from a downloaded file.
    var offline = false

    static func == (a: StartTiming, b: StartTiming) -> Bool {
        a.streams == b.streams && a.link == b.link && a.video == b.video && a.offline == b.offline
            && a.addons.map { "\($0.name)|\($0.seconds)|\($0.failed)" } == b.addons.map { "\($0.name)|\($0.seconds)|\($0.failed)" }
    }

    var total: Double? {
        let parts = [streams, link, video].compactMap { $0 }
        return parts.isEmpty ? nil : parts.reduce(0, +)
    }

    /// "Streams 2.6 s · Link 1.1 s · Video 3.4 s · Total 7.1 s"
    var line: String {
        var parts: [String] = []
        if offline { parts.append("Downloaded file") }
        if let s = streams { parts.append("Streams \(Self.secs(s))") }
        if let l = link { parts.append("Link \(Self.secs(l))") }
        parts.append("Video \(video.map(Self.secs) ?? "…")")
        if let t = total, video != nil { parts.append("Total \(Self.secs(t))") }
        return parts.joined(separator: " · ")
    }

    /// The step that took longest, in words, when the start was slow (over 5 s).
    var slowest: String? {
        guard let t = total, t > 5, video != nil else { return nil }
        let steps: [(String, Double)] = [("finding a stream", streams ?? 0), ("getting the link from the debrid service", link ?? 0), ("the player opening the video", video ?? 0)]
        guard let top = steps.max(by: { $0.1 < $1.1 }), top.1 > 0 else { return nil }
        var s = "Most of the wait: \(top.0) (\(Self.secs(top.1)))"
        if top.0 == "finding a stream", let a = addons.first { s += "; slowest add-on \(a.name) \(Self.secs(a.seconds))\(a.failed ? ", no answer" : "")" }
        return s
    }

    /// Add-on answer times, slowest first: "Torrentio 4.2 s, Comet 1.0 s".
    var addonLine: String? {
        guard !addons.isEmpty else { return nil }
        return addons.prefix(4).map { "\($0.name) \(Self.secs($0.seconds))\($0.failed ? " ✕" : "")" }.joined(separator: ", ")
    }

    static func secs(_ s: Double) -> String { String(format: "%.1f s", max(0, s)) }

    static func sortedAddons(_ times: [String: (Double, Bool)]) -> [(name: String, seconds: Double, failed: Bool)] {
        times.map { (name: $0.key, seconds: $0.value.0, failed: $0.value.1) }.sorted { $0.seconds > $1.seconds }
    }
}
