import Foundation

// Catch-up batch 4: the player when things go wrong, and subtitle tools (Android PlayerErrors, HoldSeek, repeatLine,
// showPlaying, openExternally, autoAddOnline, StreamPicker.why).

/// What went wrong, in Android's words: a title, a plain message, whether it may clear by itself (retried with
/// `PlayerErrors.retryDelayMs`) and whether a fresh link from the source may fix it.
struct PlaybackProblem: Equatable {
    var title: String
    var message: String
    var transient = false
    var relink = false
}

/// What a quick check of the link said after VLC gave up. VLC on iPhone doesn't say why it stopped (no HTTP status,
/// no error code), so the player asks the server itself: one request for the first byte, only after a failure.
enum LinkCheck: Equatable {
    /// The server answered with this status.
    case http(Int)
    /// No answer: offline, timed out, host not found, connection refused.
    case unreachable
    /// A file on this device (nothing to ask).
    case local
}

/// What the player does about a failure.
enum FailureAction: Equatable {
    /// Wait, then open the same link again at the same second.
    case retry(afterMs: Int64, PlaybackProblem)
    /// Ask the source for a fresh link (and move on to another source only if that fails too).
    case relink
    /// Stop and show the problem panel.
    case show(PlaybackProblem)
}

enum PlayerErrors {
    static let connectionLost = PlaybackProblem(title: "Connection lost", message: "The stream stopped answering. Dipash will keep trying while you're connected.", transient: true)
    static let cantRead = PlaybackProblem(title: "Can't read this file", message: "The file is damaged or in a format Dipash can't open. Another source or another player may work.")
    static let localFile = PlaybackProblem(title: "Can't read this file", message: "The file is damaged, was moved, or is in a format Dipash can't open. Another player may work.")

    /// Android's PlayerErrors.forHttp, word for word.
    static func forHttp(_ code: Int) -> PlaybackProblem {
        switch code {
        case 401: return PlaybackProblem(title: "Sign-in needed", message: "The server asks for a sign-in. Sign in again under Watch → Your sources.")
        case 400: return PlaybackProblem(title: "The link was refused", message: "The server wouldn't serve this link (400). Add-ons like AIOStreams answer this when the debrid service can't hand over the file.", relink: true)
        case 403, 404, 410: return PlaybackProblem(title: "The link has expired", message: "The service no longer serves this link (\(code)). A fresh one can be fetched.", relink: true)
        case 429: return PlaybackProblem(title: "Too many requests", message: "The service is limiting requests. Wait a minute and try again.", transient: true)
        case 500...599: return PlaybackProblem(title: "The server had a problem", message: "It answered \(code). Trying again in a moment may work.", transient: true)
        default: return PlaybackProblem(title: "Can't play this", message: "The server answered \(code).")
        }
    }

    /// Wait before automatic retry `n` (0-based): 2, 4, 8, 16, 30 s; nil when it's time to stop and ask (Android).
    static func retryDelayMs(_ n: Int) -> Int64? { n >= 5 || n < 0 ? nil : min(Int64(2_000) << Int64(n), 30_000) }

    /// The problem for what the link check found. `played`: the video had been playing (a link that still answers
    /// was then dropped mid-stream, so it's a lost connection; one that never played is a file VLC can't read).
    static func problem(_ check: LinkCheck, played: Bool) -> PlaybackProblem {
        switch check {
        case .local: return localFile
        case .unreachable: return connectionLost
        case .http(let code):
            if (200...299).contains(code) { return played ? connectionLost : cantRead }
            return forHttp(code)
        }
    }

    /// Android's handleError: a passing problem is retried on the 2–30 s schedule; then, or for a dead link, a fresh
    /// link is fetched when the video came from a source; anything else is shown.
    static func decide(_ check: LinkCheck, played: Bool, retries: Int, canSwitch: Bool) -> FailureAction {
        let p = problem(check, played: played)
        if p.transient, let wait = retryDelayMs(retries) { return .retry(afterMs: wait, p) }
        if p.relink && canSwitch { return .relink }
        return .show(p)
    }

    /// VLC sometimes reports a dropped network stream as the end of the file. Stopping more than a minute before the
    /// known length is treated as a drop, not the end (so the film isn't marked watched and the player doesn't close).
    static func endedEarly(positionMs: Int64, lengthMs: Int64) -> Bool {
        lengthMs > 0 && positionMs >= 0 && lengthMs - positionMs > 60_000
    }

    /// The retry worked once the video has played on for 5 s past where it was reopened (a file that stops at once
    /// again doesn't reset the schedule, so it ends in the problem panel instead of looping).
    static func recovered(positionMs: Int64, reopenedAtMs: Int64, playing: Bool) -> Bool {
        playing && positionMs >= reopenedAtMs + 5_000
    }
}

/// Holding the back or forward button: the target runs faster the longer it's held (2, then 6, then 18 seek steps a
/// second), and the player seeks once, on release, so a network stream isn't asked for dozens of positions (Android).
enum HoldSeek {
    static let tickMs: Int64 = 250
    /// Held this long before it counts as a hold rather than a tap.
    static let holdAfterMs: Int64 = 450

    /// How far one tick moves after holding for `heldMs`, with the user's seek step `stepMs`.
    static func tick(heldMs: Int64, stepMs: Int64) -> Int64 {
        if heldMs < 2_000 { return stepMs / 2 }
        if heldMs < 5_000 { return stepMs * 3 / 2 }
        return stepMs * 9 / 2
    }

    /// The next target, kept inside the video (0…length; no upper bound when the length isn't known).
    static func next(_ target: Int64, heldMs: Int64, stepMs: Int64, forward: Bool, lengthMs: Int64) -> Int64 {
        let d = tick(heldMs: heldMs, stepMs: stepMs)
        let t = forward ? target + d : target - d
        if lengthMs > 0 { return min(max(0, t), max(0, lengthMs - 1_000)) }
        return max(0, t)
    }
}

/// Subtitle Time Machine (Android repeatLine): back to where the last line started; again within 4 s, one more back.
enum RepeatLine {
    static let againWithinMs: Int64 = 4_000

    /// How many lines back this press goes: 0, or one more when pressed again within 4 s.
    static func depth(previous: Int, sinceLastMs: Int64) -> Int { sinceLastMs >= 0 && sinceLastMs < againWithinMs ? previous + 1 : 0 }

    /// Where to seek: 250 ms before the start of the line `depth` back from the last one that started at least 300 ms
    /// ago (as shown, timing shift included), or nil when there is none (then back 5 s).
    static func target(starts: [Int64], positionMs: Int64, depth: Int) -> Int64? {
        let before = starts.filter { $0 <= positionMs - 300 }.sorted()
        let i = before.count - 1 - depth
        guard i >= 0, i < before.count else { return nil }
        return max(0, before[i] - 250)
    }

    static func fallback(_ positionMs: Int64) -> Int64 { max(0, positionMs - 5_000) }
}

/// Chapter marks on the timeline: where each chapter after the first starts, as a fraction of the length.
enum ChapterTicks {
    static func fractions(_ chapters: [Chapter], durationMs: Int64) -> [Double] {
        guard durationMs > 0 else { return [] }
        var seen = Set<Int64>()
        return chapters.map(\.startMs).filter { $0 > 0 && $0 < durationMs && seen.insert($0).inserted }.sorted()
            .map { Double($0) / Double(durationMs) }
    }
}

/// The line under the title (Android's stream line): the file as chosen ("1080p · WEB-DL · 4.2 GB · TorBox") and
/// what the player actually decodes ("playing 1080p HEVC 12 Mbps"), so the truth is always on screen.
enum PlayingLine {
    /// Android's buckets: 4K, 1080p, 720p, else the height.
    static func resolution(width: Int, height: Int) -> String? {
        if height <= 0 { return nil }
        if width >= 3200 || height >= 1800 { return "4K" }
        if width >= 1800 || height >= 1000 { return "1080p" }
        if width >= 1200 || height >= 700 { return "720p" }
        return "\(height)p"
    }

    /// "playing 1080p HEVC 12 Mbps", or nil before VLC knows the picture size or codec.
    static func playing(width: Int, height: Int, codec: String?, bitsPerSecond: Double) -> String? {
        let c = codec.flatMap { $0 == "—" || $0.isEmpty ? nil : $0 }
        let mbps = bitsPerSecond >= 500_000 ? String(format: "%.0f Mbps", bitsPerSecond / 1_000_000) : nil
        let parts = [resolution(width: width, height: height), c, mbps].compactMap { $0 }
        guard resolution(width: width, height: height) != nil || c != nil else { return nil }
        return "playing " + parts.joined(separator: " ")
    }

    static func line(note: String?, playing: String?) -> String? {
        let parts = [note.flatMap { $0.isEmpty ? nil : $0 }, playing].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: "  ·  ")
    }

    /// The note as a video opens: "Resuming at 12:34" when it starts from a saved place.
    static func resuming(_ startMs: Int64) -> String? { startMs > 0 ? "Resuming at \(PlayerMath.clock(startMs))" : nil }
}

/// Open in another player (Android's openExternally). iPhone apps can't be chosen like Android's "Open with", so the
/// app hands the link to a short list of players by their documented address schemes, and only to ones installed.
enum ExternalPlayers {
    struct App: Equatable {
        let name: String
        /// The scheme asked for with canOpenURL (listed in LSApplicationQueriesSchemes).
        let scheme: String
        fileprivate let make: Kind
    }

    fileprivate enum Kind: Equatable { case query(String), prefix(String) }

    static let all: [App] = [
        App(name: "VLC", scheme: "vlc-x-callback", make: .query("vlc-x-callback://x-callback-url/stream?url=")),
        App(name: "Infuse", scheme: "infuse", make: .query("infuse://x-callback-url/play?url=")),
        App(name: "Outplayer", scheme: "outplayer", make: .prefix("outplayer://")),
        App(name: "nPlayer", scheme: "nplayer-https", make: .prefix("nplayer-")),
    ]

    /// The schemes to declare in the app's Info (so iOS lets Dipash check which are installed).
    static var schemes: [String] { all.map(\.scheme) + ["nplayer-http"] }

    /// The address that opens `video` in `app`.
    static func link(_ app: App, video: URL) -> URL? {
        switch app.make {
        case .query(let base):
            // The whole link as one query value: only unreserved characters stay as they are.
            let allowed = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~")
            guard let enc = video.absoluteString.addingPercentEncoding(withAllowedCharacters: allowed) else { return nil }
            return URL(string: base + enc)
        case .prefix(let p):
            return URL(string: p + video.absoluteString)
        }
    }

    /// Whether this video may be handed to another app. Only a plain web link the user already has: never a file
    /// only Dipash can read, never a link to the user's own server (its sign-in would have to go with it), never a
    /// link that needs a sign-in header.
    static func allowed(_ url: URL, headers: [String: String], sourceKey: Bool, localFile: Bool) -> Bool {
        guard !localFile, !sourceKey, let s = url.scheme?.lowercased(), s == "http" || s == "https" else { return false }
        if url.user != nil || url.password != nil { return false }
        let secret = ["authorization", "x-emby-token", "x-plex-token", "x-mediabrowser-token", "cookie"]
        return !headers.keys.contains { secret.contains($0.lowercased()) }
    }
}

extension StreamPicker {
    /// Playback info's "Chosen": who picked this stream and why (Android StreamPicker.why).
    static func why(_ s: AddonStream, oneTap: Bool) -> String {
        let info = s.info
        let kind: String
        if s.url == nil { kind = "torrent through the service" }
        else if info.debrid == nil { kind = "direct link" }
        else if info.cached { kind = "link marked ready" }
        else { kind = "link not marked ready" }
        let label = (s.name ?? "").split(separator: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
            .joined(separator: " ").prefix(60)
        return [oneTap ? "Chosen by Dipash" : "Picked by you", s.addonName, kind, label.isEmpty ? nil : String(label)]
            .compactMap { $0 }.joined(separator: " · ")
    }
}

/// Android autoAddOnline: subtitles are on by preference (this title's last choice, else Settings) but no track is
/// in a preferred language; then the best online one in the first such language is added once, quietly.
enum AutoSubtitle {
    /// `remembered`: this title's saved choice ("off", a language, or nil); `autoOn`: Settings → Subtitles on by
    /// themselves; `languages`: the preferred languages; `trackLanguages`: what the file's and the add-on's tracks are in.
    static func pick(remembered: String?, autoOn: Bool, languages: [String], trackLanguages: [String?], results: [SubtitleResult]) -> SubtitleResult? {
        let wants = remembered.map { $0 != "off" } ?? (autoOn && !languages.isEmpty)
        guard wants else { return nil }
        var seen = Set<String>()
        let pref = ([remembered == "off" ? nil : remembered] + languages.map { Optional($0) }).compactMap { SubLang.norm($0) }.filter { seen.insert($0).inserted }
        guard !pref.isEmpty else { return nil }
        if trackLanguages.contains(where: { SubLang.norm($0).map(pref.contains) ?? false }) { return nil }
        for l in pref { if let r = results.first(where: { $0.lang == l }) { return r } }
        return nil
    }
}
