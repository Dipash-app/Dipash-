import Foundation

/// "What is playing", the same on every device (Dipash for Android's PlaybackSession, version 1). It names the
/// content and where it is, never how to fetch it: no URL, header or login, so a session can't carry a debrid link
/// or a token to another device. A receiving device finds its own stream with its own accounts.
struct PlaybackSession: Equatable {
    var sessionId: String
    /// "tt0133093", "tt0944947:1:2" (the player's key), or a server item / file id.
    var contentId: String
    var source: String
    var title: String
    var positionMs: Int64
    var durationMs: Int64 = 0
    var playing = false
    var speed: Double = 1
    /// Language codes, not track numbers: two copies of a film list tracks differently.
    var audioLanguage: String?
    var subtitleLanguage: String?
    var subtitlesOn = false
    var deviceId: String
    var deviceName: String
    var updatedAt: Int64

    var imdbId: String? { contentId.hasPrefix("tt") ? String(contentId.split(separator: ":").first ?? "") : nil }
    var season: Int? { episodeParts?.0 }
    var episode: Int? { episodeParts?.1 }
    private var episodeParts: (Int, Int)? {
        let p = contentId.split(separator: ":")
        guard contentId.hasPrefix("tt"), p.count == 3, let s = Int(p[1]), let e = Int(p[2]) else { return nil }
        return (s, e)
    }
    /// Only films and series found through add-ons can move: the other device looks for its own stream.
    var canMove: Bool { imdbId != nil }

    func encode() -> String {
        var o: JSONObject = ["v": 1, "session": sessionId, "content": contentId, "source": source, "title": title,
                             "pos": positionMs, "dur": durationMs, "playing": playing, "speed": speed, "subOn": subtitlesOn,
                             "device": deviceId, "deviceName": deviceName, "at": updatedAt]
        if let a = audioLanguage { o["audio"] = a }
        if let s = subtitleLanguage { o["sub"] = s }
        return StableJSON.string(o)
    }

    static func decode(_ text: String) -> PlaybackSession? {
        guard let o = StableJSON.parse(text), let sid = o.str("session"), let content = o.str("content"),
              let pos = o.int64("pos"), let dev = o.str("device"), let at = o.int64("at") else { return nil }
        func opt(_ k: String) -> String? { o.str(k).flatMap { $0.isEmpty ? nil : $0 } }
        return PlaybackSession(sessionId: sid, contentId: content, source: o.str("source") ?? "", title: o.str("title") ?? "",
                               positionMs: max(0, pos), durationMs: o.int64("dur") ?? 0, playing: o.bool("playing") ?? false,
                               speed: min(4, max(0.25, o.double("speed") ?? 1)), audioLanguage: opt("audio"), subtitleLanguage: opt("sub"),
                               subtitlesOn: o.bool("subOn") ?? false, deviceId: dev, deviceName: o.str("deviceName") ?? "", updatedAt: at)
    }
}

/// Remote commands, the same words as Android: "toggle", "play", "pause", "seekBy" (ms), "seekTo" (ms), "stop".
enum RemoteCommand: String { case toggle, play, pause, seekBy, seekTo, stop }
