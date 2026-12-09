import Foundation

/// Which videos can go to a Chromecast (the same rules and words as Android's CastRules.kt). The Chromecast fetches
/// the video itself, from the address alone: it can't send the extra headers or logins some streams need, and it
/// can't reach files on this phone.
enum CastRules {
    enum Verdict: Equatable { case yes, no(String) }

    /// Progress is saved this often while casting, so Continue Watching is right afterwards.
    static let saveEveryMs: Int64 = 15_000

    static func check(_ url: URL, headers: [String: String], localFile: Bool = false) -> Verdict {
        let scheme = url.scheme?.lowercased()
        if localFile || scheme == "file" { return .no("Files on this phone can't be cast") }
        if scheme == "smb" { return .no("Network-folder videos can't be cast") }
        if scheme != "http" && scheme != "https" { return .no("This video can't be cast") }
        if !headers.isEmpty { return .no("This stream needs a login the Chromecast can't send") }
        return .yes
    }

    /// The content type the Chromecast is told, from the file name; most debrid links are MP4 or MKV.
    static func mimeType(_ url: URL) -> String {
        let path = url.path.lowercased()
        if path.hasSuffix(".m3u8") { return "application/x-mpegURL" }
        if path.hasSuffix(".mpd") { return "application/dash+xml" }
        if path.hasSuffix(".mkv") { return "video/x-matroska" }
        if path.hasSuffix(".webm") { return "video/webm" }
        return "video/mp4"
    }
}
