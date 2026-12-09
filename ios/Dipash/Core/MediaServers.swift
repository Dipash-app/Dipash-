import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
#if canImport(FoundationXML)
import FoundationXML
#endif

// The user's own media sources on the Watch tab: Jellyfin, Emby, Plex and WebDAV folders, like Dipash for Android
// (core/data/sources). Sessions, tokens and logins live in the Keychain under Android's names, so the key vault and
// setup transfer move them between devices. Nothing here is written to the settings file.

/// How a node is drawn in the browser.
enum NodeStyle: String, Hashable { case row, poster, episode, file }

/// A library, folder, show, film, episode or file in one of the user's sources.
struct SourceNode: Identifiable, Hashable {
    var id: String
    var name: String
    var folder: Bool
    var style: NodeStyle
    /// Source-specific kind, e.g. "Series", "show", "dir", "location".
    var kind: String? = nil
    var poster: String? = nil
    /// Second line, e.g. "2019", "1.4 GB" or a library type.
    var detail: String? = nil
    /// "S1 E4" for episodes.
    var label: String? = nil
    var overview: String? = nil
    /// The show an episode belongs to, for the player title.
    var group: String? = nil

    /// The player title: "Show · S1 E4 · Episode" for episodes.
    var playTitle: String {
        style == .episode ? [group, label, name].compactMap { $0 }.joined(separator: " · ") : name
    }
}

/// Something ready to play from a source. `key` is the playback key ("jellyfin:<id>", "plex:<id>", "webdav:<url>").
struct SourcePlayable {
    var url: URL
    var title: String
    var key: String
    var origin: String
    var headers: [String: String]
    var poster: String? = nil
}

enum PlaybackEvent { case start, progress, pause, stop }

/// Where the user's own server says they stopped, and when (epoch ms, if the server says).
struct ServerResume: Hashable {
    var positionMs: Int64
    var playedAtMs: Int64?
}

/// Intro, recap and credits marked by the server, named chapters, and the server's timeline pictures.
struct ServerMarkers: Hashable {
    var segments: [Segment] = []
    var chapters: [Chapter] = []
    var thumbnails: ThumbnailSpec? = nil
    var isEmpty: Bool { segments.isEmpty && chapters.isEmpty && thumbnails == nil }
}

/// Timeline preview pictures the user's own server already made; nothing is generated on the phone.
enum ThumbnailSpec: Hashable {
    /// Jellyfin trickplay: tile sheets; `urlTemplate` has "{sheet}" where the sheet number goes.
    case trickplay(Trickplay, urlTemplate: String, headers: [String: String])
    /// Plex/Roku BIF file: one download holding every picture.
    case bif(url: String, headers: [String: String])
}

/// Jellyfin 10.9+ trickplay info: a picture every `intervalMs`, laid out `tileWidth` x `tileHeight` per sheet.
struct Trickplay: Hashable {
    var mediaSourceId: String
    var width: Int
    var tileWidth: Int
    var tileHeight: Int
    var count: Int
    var intervalMs: Int
    var thumbWidth: Int
    var thumbHeight: Int
    var perSheet: Int { tileWidth * tileHeight }

    /// Which sheet holds the picture for `positionMs`, and its column and row there.
    func locate(_ positionMs: Int64) -> (sheet: Int, col: Int, row: Int)? {
        guard count > 0, intervalMs > 0, tileWidth > 0, tileHeight > 0 else { return nil }
        let n = Int(min(max(0, positionMs / Int64(intervalMs)), Int64(count - 1)))
        let inSheet = n % perSheet
        return (n / perSheet, inSheet % tileWidth, inSheet / tileWidth)
    }

    /// The tile's rectangle in a sheet of the given pixel size; nil when the sheet is too small for it. The server's
    /// own picture size is used when it fits (the last sheet is often only partly filled, so shorter); otherwise the
    /// sheet is divided by the grid.
    func tileRect(col: Int, row: Int, sheetWidth: Int, sheetHeight: Int) -> (x: Int, y: Int, w: Int, h: Int)? {
        guard tileWidth > 0, tileHeight > 0 else { return nil }
        var w = thumbWidth, h = thumbHeight
        if w <= 0 || h <= 0 || w * tileWidth > sheetWidth + tileWidth {
            w = sheetWidth / tileWidth
            h = sheetHeight / tileHeight
        }
        guard w > 0, h > 0, (col + 1) * w <= sheetWidth, (row + 1) * h <= sheetHeight else { return nil }
        return (col * w, row * h, w, h)
    }
}

/// One of the user's own sources, browsable as a tree. Sign-in differs per source and lives on the class.
@MainActor
protocol MediaSource: AnyObject {
    /// "jellyfin", "emby", "plex", "webdav".
    var id: String { get }
    var title: String { get }
    /// Who/where the user is signed in, or nil when not connected.
    var status: String? { get }
    func root() async throws -> [SourceNode]
    func children(_ node: SourceNode) async throws -> [SourceNode]
    func playable(_ node: SourceNode) async throws -> SourcePlayable
    /// Request headers (session tokens, logins) for addresses on this source; empty for anything else.
    func headersFor(_ url: String) -> [String: String]
    func signOut()
    /// Whether a playback key belongs to this source (and it's signed in).
    func owns(_ key: String) -> Bool
    func report(_ key: String, _ event: PlaybackEvent, positionMs: Int64, durationMs: Int64) async
    func resumePoint(_ key: String) async -> ServerResume?
    func markers(_ key: String) async -> ServerMarkers?
}

extension MediaSource {
    func owns(_ key: String) -> Bool { false }
    func report(_ key: String, _ event: PlaybackEvent, positionMs: Int64, durationMs: Int64) async {}
    func resumePoint(_ key: String) async -> ServerResume? { nil }
    func markers(_ key: String) async -> ServerMarkers? { nil }
}

enum SourceText {
    /// "1.4 GB", "820 MB".
    static func bytes(_ n: Int64) -> String {
        if n >= 1 << 30 { return String(format: "%.1f GB", Double(n) / Double(1 << 30)) }
        if n >= 1 << 20 { return "\(n / (1 << 20)) MB" }
        if n > 0 { return "\(n / 1024) KB" }
        return ""
    }

    static let videoExtensions: Set<String> = ["mkv", "mp4", "m4v", "avi", "mov", "webm", "ts", "m2ts", "wmv", "mpg", "mpeg", "flv", "3gp"]

    static func isVideoFile(_ name: String) -> Bool {
        guard let dot = name.lastIndex(of: ".") else { return false }
        return videoExtensions.contains(name[name.index(after: dot)...].lowercased())
    }

    /// The address without its scheme or trailing slash, for status lines.
    static func host(_ base: String) -> String {
        var s = base
        if let r = s.range(of: "://") { s = String(s[r.upperBound...]) }
        while s.hasSuffix("/") { s.removeLast() }
        return s
    }

    /// Form-style escaping for query values.
    static func enc(_ s: String) -> String {
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        return s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s
    }

    static func url(_ base: String, query: [(String, String)]) -> URL? {
        guard !query.isEmpty else { return URL(string: base) }
        let q = query.map { "\(enc($0.0))=\(enc($0.1))" }.joined(separator: "&")
        return URL(string: base + (base.contains("?") ? "&" : "?") + q)
    }
}

// ---------------------------------------------------------------- Resume

enum ResumeParsing {
    /// Jellyfin/Emby item: UserData.PlaybackPositionTicks (100 ns) and LastPlayedDate. Watched items have no resume point.
    static func jellyfin(_ item: JSONObject) -> ServerResume? {
        guard let ud = item.obj("UserData") else { return nil }
        let ticks = ud.int64("PlaybackPositionTicks")
        if ud.bool("Played") == true && (ticks ?? 0) == 0 { return nil }
        guard let t = ticks else { return nil }
        let pos = t / 10_000
        guard pos > 0 else { return nil }
        return ServerResume(positionMs: pos, playedAtMs: ud.str("LastPlayedDate").flatMap(isoMs))
    }

    /// Plex metadata: viewOffset (ms) and lastViewedAt (epoch seconds).
    static func plex(_ meta: JSONObject) -> ServerResume? {
        guard let pos = meta.int64("viewOffset"), pos > 0 else { return nil }
        return ServerResume(positionMs: pos, playedAtMs: meta.int64("lastViewedAt").map { $0 * 1000 })
    }

    /// ISO 8601 with or without fractions (Jellyfin sends 7 fraction digits, which ISO8601DateFormatter refuses).
    static func isoMs(_ s: String) -> Int64? {
        var t = s
        var fraction = 0.0
        if let dot = t.firstIndex(of: ".") {
            var end = t.index(after: dot)
            while end < t.endIndex, t[end].isNumber { end = t.index(after: end) }
            fraction = Double("0" + t[dot..<end]) ?? 0
            t.removeSubrange(dot..<end)
        }
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime]
        guard let d = f.date(from: t) else { return nil }
        return Int64(((d.timeIntervalSince1970 + fraction) * 1000).rounded())
    }
}

/// Which position playback starts from, and whether it came from the server.
enum ResumeChoice {
    struct Start: Hashable { var positionMs: Int64; var fromServer: Bool }

    /// An exact start always wins. Otherwise the more recent of Dipash's own place and the server's (a film started on
    /// the TV continues here); positions under 30 s count as "from the start". Same rules as Android.
    static func pick(explicit: Int64?, ownPositionMs: Int64?, ownFinished: Bool, ownUpdatedAt: Int64?, server: ServerResume?) -> Start {
        if let e = explicit { return Start(positionMs: e, fromServer: false) }
        let own = ownPositionMs.flatMap { !ownFinished && $0 > 30_000 ? $0 : nil }
        guard let s = server, s.positionMs > 30_000 else { return Start(positionMs: own ?? 0, fromServer: false) }
        guard let o = own else {
            if ownFinished, let at = ownUpdatedAt, (s.playedAtMs ?? 0) < at { return Start(positionMs: 0, fromServer: false) }
            return Start(positionMs: s.positionMs, fromServer: true)
        }
        if let p = s.playedAtMs, let at = ownUpdatedAt, p > at + 60_000 { return Start(positionMs: s.positionMs, fromServer: true) }
        return Start(positionMs: o, fromServer: false)
    }
}

// ---------------------------------------------------------------- Markers

enum MarkerParsing {
    /// Jellyfin 10.10+ /MediaSegments: Intro, Recap, Outro (credits), Preview. Ticks are 100 ns.
    static func jellyfinSegments(_ root: JSONObject) -> [Segment] {
        root.objs("Items").compactMap { o in
            let kind: SegmentKind
            switch o.str("Type") {
            case "Intro": kind = .intro
            case "Recap": kind = .recap
            case "Outro": kind = .credits
            case "Preview": kind = .preview
            default: return nil
            }
            guard let a = o.int64("StartTicks"), let b = o.int64("EndTicks"), b > a else { return nil }
            return Segment(kind: kind, startMs: a / 10_000, endMs: b / 10_000)
        }
    }

    /// Named chapters, and Emby-style IntroStart/IntroEnd/CreditsStart markers turned into segments.
    static func jellyfinChapters(_ item: JSONObject) -> ServerMarkers {
        let all = item.objs("Chapters")
        let runtime = item.int64("RunTimeTicks").map { $0 / 10_000 } ?? Int64.max
        var segs: [Segment] = []
        let introStart = all.first { $0.str("MarkerType") == "IntroStart" }?.int64("StartPositionTicks")
        let introEnd = all.first { $0.str("MarkerType") == "IntroEnd" }?.int64("StartPositionTicks")
        if let a = introStart, let b = introEnd, b > a { segs.append(Segment(kind: .intro, startMs: a / 10_000, endMs: b / 10_000)) }
        if let c = all.first(where: { $0.str("MarkerType") == "CreditsStart" })?.int64("StartPositionTicks") {
            segs.append(Segment(kind: .credits, startMs: c / 10_000, endMs: runtime))
        }
        let named = all.filter { let m = $0.str("MarkerType"); return m == nil || m == "Chapter" }
            .compactMap { c -> Chapter? in c.int64("StartPositionTicks").map { Chapter(startMs: $0 / 10_000, title: c.str("Name") ?? "") } }
            .sorted { $0.startMs < $1.startMs }
            .enumerated().map { i, c in c.title.trimmingCharacters(in: .whitespaces).isEmpty ? Chapter(startMs: c.startMs, title: "Chapter \(i + 1)") : c }
        // A single "Chapter 1" at 0 isn't worth showing.
        return ServerMarkers(segments: segs, chapters: named.count >= 2 ? named : [])
    }

    /// Plex metadata with includeMarkers=1&includeChapters=1.
    static func plex(_ meta: JSONObject) -> ServerMarkers {
        let duration = meta.int64("duration") ?? Int64.max
        let segs = meta.objs("Marker").compactMap { m -> Segment? in
            let kind: SegmentKind
            switch m.str("type") {
            case "intro": kind = .intro
            case "credits": kind = .credits
            default: return nil
            }
            guard let a = m.int64("startTimeOffset") else { return nil }
            let b = m.int64("endTimeOffset") ?? duration
            return b > a ? Segment(kind: kind, startMs: a, endMs: b) : nil
        }
        let chapters = meta.objs("Chapter").compactMap { c -> Chapter? in
            c.int64("startTimeOffset").map { Chapter(startMs: $0, title: c.str("tag") ?? "Chapter \(c.int("index") ?? 0)") }
        }.sorted { $0.startMs < $1.startMs }
        return ServerMarkers(segments: segs, chapters: chapters.count >= 2 ? chapters : [])
    }

    /// Jellyfin 10.9+ item.Trickplay: { mediaSourceId: { "320": {...} } }; the width closest to 320 is used.
    static func jellyfinTrickplay(_ item: JSONObject) -> Trickplay? {
        guard let bySource = item["Trickplay"] as? JSONObject,
              let first = bySource.sorted(by: { $0.key < $1.key }).first,
              let widths = first.value as? JSONObject,
              let w = widths.min(by: { abs((Int($0.key) ?? 0) - 320) < abs((Int($1.key) ?? 0) - 320) }),
              let width = Int(w.key), let o = w.value as? JSONObject,
              let tw = o.int("TileWidth"), let th = o.int("TileHeight"), let count = o.int("ThumbnailCount"), let interval = o.int("Interval")
        else { return nil }
        return Trickplay(mediaSourceId: first.key, width: width, tileWidth: tw, tileHeight: th, count: count, intervalMs: interval,
                         thumbWidth: o.int("Width") ?? 320, thumbHeight: o.int("Height") ?? 180)
    }

    /// Plex/Roku BIF index: (timestamp ms, byte offset) pairs, or nil if this isn't a BIF file.
    static func bifIndex(_ data: Data) -> [(ms: Int64, offset: Int)]? {
        let bytes = [UInt8](data)
        let magic: [UInt8] = [0x89, 0x42, 0x49, 0x46, 0x0d, 0x0a, 0x1a, 0x0a]
        guard bytes.count >= 64, Array(bytes[0..<8]) == magic else { return nil }
        func u32(_ p: Int) -> UInt32 { UInt32(bytes[p]) | UInt32(bytes[p + 1]) << 8 | UInt32(bytes[p + 2]) << 16 | UInt32(bytes[p + 3]) << 24 }
        let count = Int(u32(12))
        let stepRaw = u32(16)
        let step = Int64(stepRaw == 0 ? 1000 : stepRaw)
        var out: [(ms: Int64, offset: Int)] = []
        var i = 0
        while i <= count {
            let p = 64 + i * 8
            if p + 8 > bytes.count { break }
            let ts = u32(p), off = Int(u32(p + 4))
            if ts == 0xFFFF_FFFF { out.append((Int64.max, off)); break }
            out.append((Int64(ts) * step, off))
            i += 1
        }
        return out
    }

    /// The bytes of the BIF picture showing `positionMs`.
    static func bifRange(_ index: [(ms: Int64, offset: Int)], positionMs: Int64, size: Int) -> Range<Int>? {
        let i = index.lastIndex { $0.ms <= positionMs } ?? 0
        guard i + 1 < index.count else { return nil }
        let from = index[i].offset, to = index[i + 1].offset
        guard from >= 0, to > from, to <= size else { return nil }
        return from..<to
    }

    /// Server segments first; chapter markers fill in kinds the segments don't cover.
    static func merge(_ segments: [Segment], _ extra: [Segment]) -> [Segment] {
        (segments + extra.filter { e in !segments.contains { $0.kind == e.kind } }).sorted { $0.startMs < $1.startMs }
    }
}

// ---------------------------------------------------------------- Jellyfin and Emby

enum MediaServerKind: String {
    case jellyfin, emby
    var title: String { self == .jellyfin ? "Jellyfin" : "Emby" }
    /// Keychain name prefix, as on Android.
    var prefix: String { self == .jellyfin ? "jf" : "emby" }
    /// Emby serves its API under /emby.
    var apiRoot: String { self == .jellyfin ? "" : "emby/" }
}

/// The user's own Jellyfin or Emby server, through its REST API. Signs in once with name and password (or Jellyfin
/// Quick Connect); only the returned session is kept. Playback start, progress and stop are reported back so the
/// server's own "continue watching" stays right.
@MainActor
final class JellyfinSource: MediaSource {
    let kind: MediaServerKind
    private let secrets: SecretStore
    private let version: String
    var id: String { kind.rawValue }
    var title: String { kind.title }

    init(kind: MediaServerKind, secrets: SecretStore, version: String = "1") {
        self.kind = kind; self.secrets = secrets; self.version = version
    }

    private var kServer: String { "\(kind.prefix)_server" }
    private var kToken: String { "\(kind.prefix)_token" }
    private var kUser: String { "\(kind.prefix)_user" }
    private var kUsername: String { "\(kind.prefix)_username" }
    private var kDevice: String { "\(kind.prefix)_device" }

    /// Server address when signed in.
    var server: String? { secrets.get(kToken) == nil ? nil : secrets.get(kServer) }
    var userName: String? { secrets.get(kUsername) }
    var status: String? { server.map { "\(userName ?? "Signed in") · \(SourceText.host($0))" } }

    private var deviceId: String {
        if let d = secrets.get(kDevice) { return d }
        let d = UUID().uuidString.lowercased()
        secrets.put(kDevice, d)
        return d
    }

    func authHeader(_ token: String?) -> String {
        var s = "MediaBrowser Client=\"Dipash\", Device=\"iPhone\", DeviceId=\"\(deviceId)\", Version=\"\(version)\""
        if let t = token { s += ", Token=\"\(t)\"" }
        return s
    }

    private var authName: String { kind == .emby ? "X-Emby-Authorization" : "Authorization" }

    static func normalise(_ address: String) -> String? {
        var a = address.trimmingCharacters(in: .whitespacesAndNewlines)
        while a.hasSuffix("/") { a.removeLast() }
        if a.isEmpty { return nil }
        let lower = a.lowercased()
        if !lower.hasPrefix("http://") && !lower.hasPrefix("https://") { a = "http://" + a }
        guard let u = URL(string: a), let host = u.host, !host.isEmpty, a.rangeOfCharacter(from: .whitespaces) == nil else { return nil }
        return a
    }

    func signIn(address: String, user: String, password: String) async throws {
        guard let base = JellyfinSource.normalise(address) else { throw DipashError.message("Enter the server address, e.g. http://192.168.1.10:8096") }
        let name = user.trimmingCharacters(in: .whitespaces)
        if name.isEmpty { throw DipashError.message("Enter your user name") }
        let body = try JSONSerialization.data(withJSONObject: ["Username": name, "Pw": password])
        let root = try await call(base, "Users/AuthenticateByName", token: nil, post: body)
        try keepSession(base, root, fallbackName: name)
    }

    private func keepSession(_ base: String, _ root: JSONObject, fallbackName: String?) throws {
        guard let token = root.str("AccessToken") else { throw DipashError.message("The server didn't return a session") }
        guard let userId = root.obj("User")?.str("Id") else { throw DipashError.message("The server didn't return a user") }
        let name = root.obj("User")?.str("Name") ?? fallbackName
        secrets.put(kServer, base); secrets.put(kToken, token); secrets.put(kUser, userId)
        if let n = name { secrets.put(kUsername, n) } else { secrets.remove(kUsername) }
    }

    /// A Quick Connect request: show `code`, which the user approves on a signed-in device.
    struct QuickConnect: Hashable { let base: String; let code: String; let secret: String }

    /// Jellyfin only: starts Quick Connect.
    func quickConnectStart(address: String) async throws -> QuickConnect {
        guard let base = JellyfinSource.normalise(address) else { throw DipashError.message("Enter the server address, e.g. http://192.168.1.10:8096") }
        let root: JSONObject
        do {
            root = try await call(base, "QuickConnect/Initiate", token: nil, post: Data())
        } catch {
            let m = error.localizedDescription
            // Older servers start it with GET; a 401 means Quick Connect is switched off.
            if m.contains("401") || m.contains("Wrong user") {
                throw DipashError.message("Quick Connect is turned off on this server. Sign in with your password, or ask the server admin to enable it.")
            }
            do { root = try await call(base, "QuickConnect/Initiate", token: nil) } catch {
                throw DipashError.message("This server doesn't offer Quick Connect. Sign in with your password.")
            }
        }
        guard let code = root.str("Code"), let secret = root.str("Secret") else { throw DipashError.message("The server didn't give a code") }
        return QuickConnect(base: base, code: code, secret: secret)
    }

    /// True once the user approved the code; then the session is kept.
    func quickConnectPoll(_ q: QuickConnect) async throws -> Bool {
        let state = try await call(q.base, "QuickConnect/Connect", token: nil, query: [("Secret", q.secret)])
        guard state.bool("Authenticated") == true else { return false }
        let body = try JSONSerialization.data(withJSONObject: ["Secret": q.secret])
        try keepSession(q.base, try await call(q.base, "Users/AuthenticateWithQuickConnect", token: nil, post: body), fallbackName: nil)
        return true
    }

    func signOut() { [kServer, kToken, kUser, kUsername].forEach { secrets.remove($0) } }

    // ---- browsing

    func root() async throws -> [SourceNode] {
        let (base, token, user) = try session()
        return try await call(base, "Users/\(user)/Views", token: token).objs("Items").compactMap { o in
            guard let id = o.str("Id") else { return nil }
            return SourceNode(id: id, name: o.str("Name") ?? "Library", folder: true, style: .row, kind: "Library",
                              detail: o.str("CollectionType").map { $0.prefix(1).uppercased() + $0.dropFirst() })
        }
    }

    func children(_ node: SourceNode) async throws -> [SourceNode] {
        let (base, token, user) = try session()
        let root: JSONObject
        if node.kind == "Series" {
            root = try await call(base, "Shows/\(node.id)/Episodes", token: token, query: [("UserId", user), ("Fields", "Overview")])
        } else {
            root = try await call(base, "Users/\(user)/Items", token: token, query: [
                ("ParentId", node.id), ("SortBy", "SortName"), ("SortOrder", "Ascending"), ("StartIndex", "0"),
                ("Limit", "300"), ("Fields", "Overview,ProductionYear"), ("EnableImageTypes", "Primary"),
            ])
        }
        return root.objs("Items").compactMap { JellyfinSource.node($0, base: base, apiRoot: kind.apiRoot) }
    }

    static let folderTypes: Set<String> = ["Series", "Season", "Folder", "BoxSet", "CollectionFolder"]

    static func node(_ o: JSONObject, base: String, apiRoot: String) -> SourceNode? {
        guard let id = o.str("Id") else { return nil }
        let type = o.str("Type") ?? "Video"
        // Image addresses carry no token: Jellyfin serves artwork without one.
        let poster = o.obj("ImageTags")?.str("Primary").map { "\(base)/\(apiRoot)Items/\(id)/Images/Primary?maxWidth=400&tag=\($0)" }
        let year = o.int("ProductionYear").map(String.init)
        let detail = [year, type == "Series" ? "Series" : nil].compactMap { $0 }.joined(separator: " · ")
        let label = type == "Episode"
            ? [o.int("ParentIndexNumber").map { "S\($0)" }, o.int("IndexNumber").map { "E\($0)" }].compactMap { $0 }.joined(separator: " ")
            : ""
        return SourceNode(id: id, name: o.str("Name") ?? "Untitled", folder: folderTypes.contains(type), style: type == "Episode" ? .episode : .poster,
                          kind: type, poster: poster, detail: detail.isEmpty ? nil : detail, label: label.isEmpty ? nil : label,
                          overview: o.str("Overview"), group: o.str("SeriesName"))
    }

    /// Direct-play address; the token travels as a header, never in the address.
    func streamUrl(_ itemId: String) -> String? { server.map { "\($0)/\(kind.apiRoot)Videos/\(itemId)/stream?static=true" } }

    func playable(_ node: SourceNode) async throws -> SourcePlayable {
        guard let s = streamUrl(node.id), let url = URL(string: s) else { throw DipashError.message("Connect your \(kind.title) server first") }
        return SourcePlayable(url: url, title: node.playTitle, key: "\(kind.rawValue):\(node.id)", origin: kind.title, headers: headersFor(s), poster: node.poster)
    }

    func headersFor(_ url: String) -> [String: String] {
        guard let base = server, let token = secrets.get(kToken), url.hasPrefix(base + "/") else { return [:] }
        return ["X-Emby-Token": token, authName: authHeader(token)]
    }

    // ---- progress, resume, markers

    func owns(_ key: String) -> Bool { key.hasPrefix("\(kind.rawValue):") && server != nil }

    private func itemId(_ key: String) -> String { String(key.dropFirst(kind.rawValue.count + 1)) }

    func report(_ key: String, _ event: PlaybackEvent, positionMs: Int64, durationMs: Int64) async {
        guard let (base, token, _) = try? session() else { return }
        let body: JSONObject = ["ItemId": itemId(key), "PositionTicks": positionMs * 10_000, "CanSeek": true,
                                "PlayMethod": "DirectPlay", "IsPaused": event == .pause]
        let path: String
        switch event {
        case .start: path = "Sessions/Playing"
        case .progress, .pause: path = "Sessions/Playing/Progress"
        case .stop: path = "Sessions/Playing/Stopped"
        }
        // Best effort: a server that's unreachable mid-film must not interrupt playback.
        guard let data = try? JSONSerialization.data(withJSONObject: body) else { return }
        _ = try? await call(base, path, token: token, post: data, expectJson: false)
    }

    func resumePoint(_ key: String) async -> ServerResume? {
        guard let (base, token, user) = try? session() else { return nil }
        guard let item = try? await call(base, "Users/\(user)/Items/\(itemId(key))", token: token) else { return nil }
        return ResumeParsing.jellyfin(item)
    }

    func markers(_ key: String) async -> ServerMarkers? {
        guard let (base, token, user) = try? session() else { return nil }
        let item = itemId(key)
        var segments: [Segment] = []
        if kind == .jellyfin, let root = try? await call(base, "MediaSegments/\(item)", token: token) {
            segments = MarkerParsing.jellyfinSegments(root)
        }
        guard let meta = try? await call(base, "Users/\(user)/Items/\(item)", token: token, query: [("Fields", "Chapters,Trickplay")]) else {
            return segments.isEmpty ? nil : ServerMarkers(segments: segments)
        }
        let fromChapters = MarkerParsing.jellyfinChapters(meta)
        // Timeline pictures the server made (Jellyfin 10.9+); fetched only while the timeline is dragged.
        let thumbs = MarkerParsing.jellyfinTrickplay(meta).map { t in
            ThumbnailSpec.trickplay(t, urlTemplate: "\(base)/\(kind.apiRoot)Videos/\(item)/Trickplay/\(t.width)/{sheet}.jpg?MediaSourceId=\(SourceText.enc(t.mediaSourceId))",
                                    headers: ["X-Emby-Token": token, authName: authHeader(token)])
        }
        return ServerMarkers(segments: MarkerParsing.merge(segments, fromChapters.segments), chapters: fromChapters.chapters, thumbnails: thumbs)
    }

    // ---- plumbing

    private func session() throws -> (String, String, String) {
        let msg = "Connect your \(kind.title) server first"
        guard let base = server, let token = secrets.get(kToken), let user = secrets.get(kUser) else { throw DipashError.message(msg) }
        return (base, token, user)
    }

    private func call(_ base: String, _ path: String, token: String?, query: [(String, String)] = [], post: Data? = nil, expectJson: Bool = true) async throws -> JSONObject {
        guard let url = SourceText.url("\(base)/\(kind.apiRoot)\(path)", query: query) else { throw DipashError.message("That server address isn't valid") }
        var headers = [authName: authHeader(token), "Accept": "application/json"]
        if let t = token { headers["X-Emby-Token"] = t }
        if post != nil { headers["Content-Type"] = "application/json" }
        let r: HTTP.Response
        do { r = try await HTTP.send(url, method: post == nil ? "GET" : "POST", headers: headers, body: post, noCache: true) } catch {
            throw DipashError.message("Couldn't reach the server. Check the address, and that your phone is on the same network.")
        }
        if r.code == 401 {
            if token != nil { signOut() }
            throw DipashError.message(token == nil ? "Wrong user name or password" : "The server ended the session. Sign in again.")
        }
        guard (200...299).contains(r.code) else { throw DipashError.message("The server answered \(r.code)") }
        if !expectJson { return [:] }
        guard let o = (try? JSONSerialization.jsonObject(with: r.data)) as? JSONObject else { throw DipashError.message("The server's answer wasn't readable") }
        return o
    }
}

// ---------------------------------------------------------------- Plex

/// The user's Plex servers, through Plex's own sign-in (a PIN the user approves on plex.tv) and the server's API.
/// Dipash never sees the Plex password. The account token and each server's token are kept in the Keychain and sent
/// only as headers, never in addresses.
@MainActor
final class PlexSource: MediaSource {
    let id = "plex"
    let title = "Plex"
    private let secrets: SecretStore
    private let version: String
    private let account: String

    struct Server: Hashable { let id: String; let name: String; let token: String; let uris: [String] }
    struct Pin: Hashable { let id: Int64; let code: String; let authUrl: URL }

    /// Working address per server id, found by trying its connections (local first).
    private var reachable: [String: String] = [:]
    private var current: Server?

    static let kToken = "plex_token", kName = "plex_name", kServers = "plex_servers", kClient = "plex_client"

    init(secrets: SecretStore, version: String = "1", account: String = "https://plex.tv") {
        self.secrets = secrets; self.version = version; self.account = account
    }

    var status: String? { secrets.get(PlexSource.kToken).map { _ in secrets.get(PlexSource.kName) ?? "Signed in" } }

    private var clientId: String {
        if let c = secrets.get(PlexSource.kClient) { return c }
        let c = UUID().uuidString.lowercased()
        secrets.put(PlexSource.kClient, c)
        return c
    }

    private func plexHeaders(_ token: String?) -> [String: String] {
        var h = ["Accept": "application/json", "X-Plex-Product": "Dipash", "X-Plex-Version": version, "X-Plex-Platform": "iOS",
                 "X-Plex-Device-Name": "Dipash", "X-Plex-Client-Identifier": clientId]
        if let t = token { h["X-Plex-Token"] = t }
        return h
    }

    var servers: [Server] { PlexSource.decodeServers(secrets.get(PlexSource.kServers)) }

    // ---- sign-in

    /// Step 1: a PIN; the user opens `authUrl` and approves Dipash with their Plex account.
    /// `strong: false` (Apple TV, which has no browser): a short code the user types at plex.tv/link instead.
    func startSignIn(strong: Bool = true) async throws -> Pin {
        let o = try await object(PlexSource.pinAddress(account: account, strong: strong), token: nil, method: "POST")
        guard let id = o.int64("id"), let code = o.str("code") else { throw DipashError.message("Plex didn't start the sign-in") }
        let s = "https://app.plex.tv/auth#?clientID=\(SourceText.enc(clientId))&code=\(SourceText.enc(code))&context%5Bdevice%5D%5Bproduct%5D=Dipash"
        guard let url = URL(string: s) else { throw DipashError.message("Plex didn't start the sign-in") }
        return Pin(id: id, code: code, authUrl: url)
    }

    /// Where a sign-in PIN is asked for: a strong PIN for the web page, or a short one for plex.tv/link.
    static func pinAddress(account: String, strong: Bool) -> String {
        strong ? "\(account)/api/v2/pins?strong=true" : "\(account)/api/v2/pins"
    }

    /// Step 2, polled: true once approved; then the token and server list are kept.
    func checkSignIn(_ pin: Pin) async throws -> Bool {
        let o = try await object("\(account)/api/v2/pins/\(pin.id)", token: nil)
        guard let token = o.str("authToken"), !token.trimmingCharacters(in: .whitespaces).isEmpty else { return false }
        let user = try? await object("\(account)/api/v2/user", token: token)
        secrets.put(PlexSource.kToken, token)
        secrets.put(PlexSource.kName, user?.str("username") ?? user?.str("title") ?? "Signed in")
        _ = try await refreshServers()
        return true
    }

    func signOut() {
        [PlexSource.kToken, PlexSource.kName, PlexSource.kServers].forEach { secrets.remove($0) }
        reachable = [:]; current = nil
    }

    static func parseServers(_ arr: [Any], accountToken: String) -> [Server] {
        arr.compactMap { e in
            guard let o = e as? JSONObject, o.strings("provides").contains("server"), let id = o.str("clientIdentifier") else { return nil }
            // Local addresses first (fast, at home), then direct remote ones, relay last.
            let conns = o.objs("connections").sorted { rank($0) < rank($1) }.compactMap { $0.str("uri") }
            return Server(id: id, name: o.str("name") ?? "Plex server", token: o.str("accessToken") ?? accountToken, uris: conns)
        }
    }

    private static func rank(_ c: JSONObject) -> Int { c.bool("local") == true ? 0 : (c.bool("relay") == true ? 2 : 1) }

    static func encodeServers(_ list: [Server]) -> String {
        SourceJSON.string(list.map { ["id": $0.id, "name": $0.name, "token": $0.token, "uris": $0.uris] as [String: Any] })
    }

    static func decodeServers(_ raw: String?) -> [Server] {
        guard let raw, let arr = (try? JSONSerialization.jsonObject(with: Data(raw.utf8))) as? [Any] else { return [] }
        return arr.compactMap { e in
            guard let o = e as? JSONObject, let id = o.str("id"), let token = o.str("token") else { return nil }
            return Server(id: id, name: o.str("name") ?? "Plex server", token: token, uris: o.strings("uris"))
        }
    }

    private func refreshServers() async throws -> [Server] {
        guard let token = secrets.get(PlexSource.kToken) else { throw DipashError.message("Sign in to Plex first") }
        let any = try await request("\(account)/api/v2/resources?includeHttps=1&includeRelay=1", token: token)
        let list = PlexSource.parseServers(any as? [Any] ?? [], accountToken: token)
        secrets.put(PlexSource.kServers, PlexSource.encodeServers(list))
        return list
    }

    /// Tries the server's addresses in order and keeps the first that answers.
    private func address(_ s: Server) async throws -> String {
        if let r = reachable[s.id] { return r }
        for uri in s.uris {
            guard let u = URL(string: uri + "/identity") else { continue }
            if let r = try? await HTTP.send(u, headers: plexHeaders(s.token), timeout: 6, noCache: true), (200...299).contains(r.code) {
                var base = uri
                while base.hasSuffix("/") { base.removeLast() }
                reachable[s.id] = base
                return base
            }
        }
        throw DipashError.message("Couldn't reach \(s.name). Check that the server is on and reachable from this network.")
    }

    // ---- browsing

    func root() async throws -> [SourceNode] {
        var list = servers
        if list.isEmpty { list = try await refreshServers() }
        if list.isEmpty { throw DipashError.message("No Plex servers on this account") }
        if list.count == 1 { return try await sections(list[0]) }
        return list.map { SourceNode(id: "server:\($0.id)", name: $0.name, folder: true, style: .row, kind: "server", detail: "Plex server") }
    }

    private func sections(_ s: Server) async throws -> [SourceNode] {
        current = s
        let base = try await address(s)
        return try await container(base, "/library/sections", token: s.token).objs("Directory")
            .filter { $0.str("type") == "movie" || $0.str("type") == "show" }
            .compactMap { d in
                guard let key = d.str("key") else { return nil }
                return SourceNode(id: "section:\(key)", name: d.str("title") ?? "Library", folder: true, style: .row, kind: "section",
                                  detail: d.str("type") == "show" ? "TV shows" : "Films")
            }
    }

    private func currentServer() throws -> Server {
        guard let s = current ?? servers.first else { throw DipashError.message("Sign in to Plex first") }
        return s
    }

    func children(_ node: SourceNode) async throws -> [SourceNode] {
        if node.kind == "server" {
            guard let s = servers.first(where: { "server:\($0.id)" == node.id }) else { throw DipashError.message("That server isn't on this account any more") }
            return try await sections(s)
        }
        let s = try currentServer()
        let base = try await address(s)
        let path = node.kind == "section" ? "/library/sections/\(String(node.id.dropFirst(8)))/all" : "/library/metadata/\(node.id)/children"
        return try await container(base, path, token: s.token).objs("Metadata").compactMap { PlexSource.node($0, base: base) }
    }

    static func node(_ o: JSONObject, base: String) -> SourceNode? {
        guard let rk = o.str("ratingKey"), let type = o.str("type") else { return nil }
        let poster = (o.str("thumb") ?? o.str("parentThumb") ?? o.str("grandparentThumb"))
            .map { "\(base)/photo/:/transcode?width=400&height=600&minSize=1&upscale=1&url=\(SourceText.enc($0))" }
        let year = o.int("year").map(String.init)
        switch type {
        case "movie":
            return SourceNode(id: rk, name: o.str("title") ?? "Untitled", folder: false, style: .poster, kind: type, poster: poster, detail: year, overview: o.str("summary"))
        case "show":
            return SourceNode(id: rk, name: o.str("title") ?? "Untitled", folder: true, style: .poster, kind: type, poster: poster,
                              detail: [year, "Series"].compactMap { $0 }.joined(separator: " · "))
        case "season":
            return SourceNode(id: rk, name: o.str("title") ?? "Season", folder: true, style: .poster, kind: type, poster: poster,
                              detail: o.int("leafCount").map { "\($0) episodes" })
        case "episode":
            let label = [o.int("parentIndex").map { "S\($0)" }, o.int("index").map { "E\($0)" }].compactMap { $0 }.joined(separator: " ")
            return SourceNode(id: rk, name: o.str("title") ?? "Episode", folder: false, style: .episode, kind: type, poster: poster,
                              label: label.isEmpty ? nil : label, overview: o.str("summary"), group: o.str("grandparentTitle"))
        default:
            return nil
        }
    }

    func playable(_ node: SourceNode) async throws -> SourcePlayable {
        let s = try currentServer()
        let base = try await address(s)
        let meta = try await container(base, "/library/metadata/\(node.id)", token: s.token).objs("Metadata").first
        guard let part = meta?.objs("Media").first?.objs("Part").first?.str("key"), let url = URL(string: base + part) else {
            throw DipashError.message("This item has no playable file on the server")
        }
        return SourcePlayable(url: url, title: node.playTitle, key: "plex:\(node.id)", origin: "Plex", headers: headersFor(base + part), poster: node.poster)
    }

    func headersFor(_ url: String) -> [String: String] {
        guard secrets.get(PlexSource.kToken) != nil else { return [:] }
        let match = servers.first { srv in
            ([reachable[srv.id]].compactMap { $0 } + srv.uris).contains { u in
                var b = u
                while b.hasSuffix("/") { b.removeLast() }
                return url.hasPrefix(b + "/")
            }
        }
        guard let s = match else { return [:] }
        return ["X-Plex-Token": s.token, "X-Plex-Client-Identifier": clientId, "X-Plex-Product": "Dipash"]
    }

    // ---- markers, progress

    func owns(_ key: String) -> Bool { key.hasPrefix("plex:") && secrets.get(PlexSource.kToken) != nil }

    func markers(_ key: String) async -> ServerMarkers? {
        guard let s = try? currentServer(), let base = try? await address(s) else { return nil }
        let rk = SourceText.enc(String(key.dropFirst(5)))
        guard let meta = try? await container(base, "/library/metadata/\(rk)?includeMarkers=1&includeChapters=1", token: s.token).objs("Metadata").first else { return nil }
        var m = MarkerParsing.plex(meta)
        // Plex's timeline pictures (BIF), when the server made them; downloaded the first time the timeline is dragged.
        if let part = meta.objs("Media").first?.objs("Part").first?.str("id") {
            m.thumbnails = .bif(url: "\(base)/library/parts/\(SourceText.enc(part))/indexes/sd", headers: ["X-Plex-Token": s.token])
        }
        return m
    }

    func report(_ key: String, _ event: PlaybackEvent, positionMs: Int64, durationMs: Int64) async {
        guard let s = try? currentServer(), let base = reachable[s.id] else { return }
        let rk = String(key.dropFirst(5))
        let state: String
        switch event {
        case .pause: state = "paused"
        case .stop: state = "stopped"
        default: state = "playing"
        }
        let path = "\(base)/:/timeline?ratingKey=\(SourceText.enc(rk))&key=\(SourceText.enc("/library/metadata/\(rk)"))&state=\(state)&time=\(positionMs)&duration=\(durationMs)"
        _ = try? await request(path, token: s.token, expectJson: false)
    }

    func resumePoint(_ key: String) async -> ServerResume? {
        guard let s = try? currentServer(), let base = try? await address(s) else { return nil }
        let rk = SourceText.enc(String(key.dropFirst(5)))
        guard let meta = try? await container(base, "/library/metadata/\(rk)", token: s.token).objs("Metadata").first else { return nil }
        return ResumeParsing.plex(meta)
    }

    // ---- plumbing

    private func container(_ base: String, _ path: String, token: String) async throws -> JSONObject {
        guard let c = try await object(base + path, token: token).obj("MediaContainer") else { throw DipashError.message("The Plex server's answer wasn't readable") }
        return c
    }

    private func object(_ url: String, token: String?, method: String = "GET") async throws -> JSONObject {
        guard let o = try await request(url, token: token, method: method) as? JSONObject else { throw DipashError.message("Plex's answer wasn't readable") }
        return o
    }

    private func request(_ url: String, token: String?, method: String = "GET", expectJson: Bool = true) async throws -> Any? {
        guard let u = URL(string: url) else { throw DipashError.message("Invalid address") }
        let r: HTTP.Response
        do { r = try await HTTP.send(u, method: method, headers: plexHeaders(token), noCache: true) } catch {
            throw DipashError.message("Couldn't reach Plex. Check your connection.")
        }
        if r.code == 401 {
            if (u.host ?? "").hasSuffix("plex.tv") && token != nil { signOut() }
            throw DipashError.message("Plex refused the sign-in. Sign in again.")
        }
        guard (200...299).contains(r.code) else { throw DipashError.message("Plex answered \(r.code)") }
        if !expectJson { return nil }
        guard let any = try? JSONSerialization.jsonObject(with: r.data) else { throw DipashError.message("Plex's answer wasn't readable") }
        return any
    }
}

// ---------------------------------------------------------------- WebDAV

/// WebDAV folders (a NAS, Nextcloud, ownCloud, a debrid cloud). Logins are kept in the Keychain and sent as a header to
/// that server only; videos play straight from it. Folders that hold no video (audiobooks, ebooks) are hidden.
@MainActor
final class WebDavSource: MediaSource {
    let id = "webdav"
    let title = "WebDAV"
    private let secrets: SecretStore

    struct Location: Hashable { let base: String; let user: String; let password: String }
    struct Entry: Hashable { var href: String; var name: String; var folder: Bool; var bytes: Int64 }

    static let kList = "dav_locations", kBase = "dav_base", kUser = "dav_user", kPass = "dav_pass"
    static let probeSubfolders = 3

    /// Folders already checked: address → has videos. Kept while the app runs.
    private var probed: [String: Bool] = [:]

    init(secrets: SecretStore) {
        self.secrets = secrets
        migrate()
    }

    /// Before Android 1.6: a single folder in three secrets. Moved into the list once.
    private func migrate() {
        guard secrets.get(WebDavSource.kList) == nil, let base = secrets.get(WebDavSource.kBase) else { return }
        persist([Location(base: base, user: secrets.get(WebDavSource.kUser) ?? "", password: secrets.get(WebDavSource.kPass) ?? "")])
        [WebDavSource.kBase, WebDavSource.kUser, WebDavSource.kPass].forEach { secrets.remove($0) }
    }

    var locations: [Location] {
        guard let raw = secrets.get(WebDavSource.kList), let arr = (try? JSONSerialization.jsonObject(with: Data(raw.utf8))) as? [Any] else { return [] }
        return arr.compactMap { e in
            guard let m = e as? JSONObject, let b = m["b"] as? String, !b.isEmpty else { return nil }
            return Location(base: b, user: m["u"] as? String ?? "", password: m["p"] as? String ?? "")
        }
    }

    private func persist(_ list: [Location]) {
        if list.isEmpty { secrets.remove(WebDavSource.kList); return }
        secrets.put(WebDavSource.kList, SourceJSON.string(list.map { ["b": $0.base, "u": $0.user, "p": $0.password] }))
    }

    static func label(_ l: Location) -> String { (l.user.isEmpty ? "" : "\(l.user) · ") + SourceText.host(l.base) }

    var labels: [String] { locations.map(WebDavSource.label) }

    var status: String? {
        let l = locations
        switch l.count {
        case 0: return nil
        case 1: return WebDavSource.label(l[0])
        default: return "\(l.count) folders"
        }
    }

    static func normalise(_ address: String) -> String? {
        var a = address.trimmingCharacters(in: .whitespacesAndNewlines)
        if a.isEmpty { return nil }
        let lower = a.lowercased()
        if !lower.hasPrefix("http://") && !lower.hasPrefix("https://") { a = "https://" + a }
        if URL(string: a) == nil { a = a.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? a }
        guard let u = URL(string: a), let host = u.host, !host.isEmpty else { return nil }
        // The encoded form, so it matches the addresses the server sends back.
        let s = u.absoluteString
        return s.hasSuffix("/") ? s : s + "/"
    }

    static func basic(_ user: String, _ password: String) -> String? {
        let u = user.trimmingCharacters(in: .whitespaces)
        if u.isEmpty { return nil }
        return "Basic " + Data("\(u):\(password)".utf8).base64EncodedString()
    }

    /// Checks the folder can be listed with this login, then adds it (replacing a saved login for the same address).
    func connect(address: String, user: String, password: String) async throws {
        guard let base = WebDavSource.normalise(address) else {
            throw DipashError.message("Enter the folder address, e.g. https://cloud.example.com/remote.php/dav/files/me/")
        }
        _ = try await list(base, WebDavSource.basic(user, password))
        persist(locations.filter { $0.base != base } + [Location(base: base, user: user.trimmingCharacters(in: .whitespaces), password: password)])
    }

    func signOut() { persist([]); probed = [:] }

    func removeLocation(_ index: Int) {
        var l = locations
        guard l.indices.contains(index) else { return }
        l.remove(at: index)
        persist(l)
    }

    /// The saved folder an address belongs to: the longest matching folder address, else one on the same server.
    func locationFor(_ url: String) -> Location? {
        let l = locations
        if let best = l.filter({ url.hasPrefix($0.base) }).max(by: { $0.base.count < $1.base.count }) { return best }
        return l.first { WebDavSource.sameServer(url, $0.base) }
    }

    static func sameServer(_ a: String, _ b: String) -> Bool {
        guard let u = URL(string: a), let v = URL(string: b) else { return false }
        return u.scheme?.lowercased() == v.scheme?.lowercased() && u.host?.lowercased() == v.host?.lowercased() && u.port == v.port
    }

    func root() async throws -> [SourceNode] {
        let l = locations
        switch l.count {
        case 0: throw DipashError.message("Connect a WebDAV folder first")
        case 1: return try await list(l[0].base, WebDavSource.basic(l[0].user, l[0].password)).map(WebDavSource.node)
        default: return l.map { SourceNode(id: $0.base, name: WebDavSource.label($0), folder: true, style: .row, kind: "location", detail: "WebDAV folder") }
        }
    }

    func children(_ node: SourceNode) async throws -> [SourceNode] {
        guard let l = locationFor(node.id) else { throw DipashError.message("This folder was removed") }
        return try await list(node.id, WebDavSource.basic(l.user, l.password)).map(WebDavSource.node)
    }

    static func node(_ e: Entry) -> SourceNode {
        SourceNode(id: e.href, name: e.name, folder: e.folder, style: .file, kind: e.folder ? "dir" : "file", detail: e.folder ? nil : SourceText.bytes(e.bytes))
    }

    /// Whether a folder holds a video, one level in, and for folders of folders (a series with season folders) one more
    /// level in for up to three sub-folders. Errors count as "keep".
    func hasVideos(_ folder: SourceNode) async -> Bool {
        if !folder.folder || folder.kind == "location" { return true }
        if let p = probed[folder.id] { return p }
        guard let l = locationFor(folder.id) else { return true }
        let auth = WebDavSource.basic(l.user, l.password)
        var answer = true
        do {
            let inside = try await list(folder.id, auth)
            if inside.contains(where: { !$0.folder }) { answer = true }
            else if inside.isEmpty { answer = false }
            else {
                var found = false
                for sub in inside.prefix(WebDavSource.probeSubfolders) {
                    let deeper = try await list(sub.href, auth)
                    if deeper.contains(where: { !$0.folder || probed[$0.href] == true }) { found = true; break }
                }
                // Too many to check: keep it rather than guess.
                answer = found || inside.count > WebDavSource.probeSubfolders
            }
        } catch {
            answer = true
        }
        probed[folder.id] = answer
        return answer
    }

    func playable(_ node: SourceNode) async throws -> SourcePlayable {
        guard let url = URL(string: node.id) else { throw DipashError.message("This file's address isn't valid") }
        var name = node.name
        if let dot = name.lastIndex(of: "."), dot != name.startIndex { name = String(name[..<dot]) }
        return SourcePlayable(url: url, title: name, key: "webdav:\(node.id)", origin: "WebDAV", headers: headersFor(node.id))
    }

    func headersFor(_ url: String) -> [String: String] {
        guard let l = locationFor(url), let a = WebDavSource.basic(l.user, l.password) else { return [:] }
        return ["Authorization": a]
    }

    static let propfind = #"<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:displayname/></d:prop></d:propfind>"#

    /// One level of the folder: sub-folders first, then videos (other files are left out).
    func list(_ url: String, _ authorization: String?) async throws -> [Entry] {
        guard let u = URL(string: url) else { throw DipashError.message("That folder address isn't valid") }
        var headers = ["Depth": "1", "Content-Type": "application/xml"]
        if let a = authorization { headers["Authorization"] = a }
        let r: HTTP.Response
        do { r = try await HTTP.send(u, method: "PROPFIND", headers: headers, body: Data(WebDavSource.propfind.utf8), noCache: true) } catch {
            throw DipashError.message("Couldn't reach the WebDAV server. Check the address and your connection.")
        }
        switch r.code {
        case 401: throw DipashError.message("Wrong user name or password")
        case 403: throw DipashError.message("This login isn't allowed to open that folder")
        case 404: throw DipashError.message("That folder doesn't exist on the server")
        default: break
        }
        guard (200...299).contains(r.code) else { throw DipashError.message("The WebDAV server answered \(r.code)") }
        return try WebDavSource.entries(WebDavSource.parse(r.data), in: url)
    }

    /// Resolves hrefs against the folder, drops the folder itself and non-video files, sorts folders first.
    static func entries(_ raw: [Entry], in url: String) -> [Entry] {
        guard let base = URL(string: url) else { return [] }
        func same(_ a: String, _ b: String) -> Bool {
            func clean(_ s: String) -> String { var t = s.removingPercentEncoding ?? s; while t.hasSuffix("/") { t.removeLast() }; return t }
            return clean(a) == clean(b)
        }
        return raw.compactMap { e -> Entry? in
            let href = URL(string: e.href) != nil ? e.href : (e.href.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? e.href)
            guard let abs = URL(string: href, relativeTo: base)?.absoluteString else { return nil }
            if same(abs, url) { return nil }
            var out = e
            out.href = e.folder && !abs.hasSuffix("/") ? abs + "/" : abs
            return out
        }
        .filter { $0.folder || SourceText.isVideoFile($0.name) }
        .sorted { a, b in a.folder != b.folder ? a.folder : a.name.lowercased() < b.name.lowercased() }
    }

    /// Reads a PROPFIND multistatus answer. Namespace prefixes vary by server, so only local names count.
    static func parse(_ xml: Data) throws -> [Entry] {
        let h = PropfindHandler()
        let p = XMLParser(data: xml)
        p.shouldProcessNamespaces = true
        p.shouldResolveExternalEntities = false
        p.delegate = h
        guard p.parse() else { throw DipashError.message("The WebDAV server's answer wasn't readable") }
        return h.out
    }
}

private final class PropfindHandler: NSObject, XMLParserDelegate {
    var out: [WebDavSource.Entry] = []
    private var href: String?
    private var name: String?
    private var folder = false
    private var bytes: Int64 = 0
    private var text = ""

    private func local(_ s: String) -> String {
        (s.split(separator: ":").last.map(String.init) ?? s).lowercased()
    }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?, qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        text = ""
        switch local(elementName) {
        case "response": href = nil; name = nil; folder = false; bytes = 0
        case "collection": folder = true
        default: break
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) { text += string }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?) {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        switch local(elementName) {
        case "href": href = t
        case "displayname": name = t.isEmpty ? nil : t
        case "getcontentlength": bytes = Int64(t) ?? 0
        case "response":
            if let h = href {
                var last = h
                while last.hasSuffix("/") { last.removeLast() }
                let piece = String(last.split(separator: "/").last ?? Substring(last))
                out.append(WebDavSource.Entry(href: h, name: name ?? (piece.removingPercentEncoding ?? piece), folder: folder, bytes: bytes))
            }
        default: break
        }
        text = ""
    }
}

// ---------------------------------------------------------------- Registry

/// Every source and the saved playlists, for the Watch tab, the player (headers, progress, markers) and pictures.
@MainActor
final class MediaSources {
    let jellyfin: JellyfinSource
    let emby: JellyfinSource
    let plex: PlexSource
    let webdav: WebDavSource
    let playlists: PlaylistStore
    let epg = EpgLoader()

    /// Keys that reported a start, and when progress last went out.
    private var started: Set<String> = []
    private var lastProgress: [String: Date] = [:]

    init(secrets: SecretStore, version: String = "1") {
        jellyfin = JellyfinSource(kind: .jellyfin, secrets: secrets, version: version)
        emby = JellyfinSource(kind: .emby, secrets: secrets, version: version)
        plex = PlexSource(secrets: secrets, version: version)
        webdav = WebDavSource(secrets: secrets)
        playlists = PlaylistStore(secrets: secrets)
    }

    /// In the order the Watch tab shows them. (SMB shares are not available on iPhone.)
    var all: [MediaSource] { [jellyfin, emby, plex, webdav] }

    func source(_ id: String) -> MediaSource? { all.first { $0.id == id } }

    nonisolated static let keyPrefixes = ["jellyfin:", "emby:", "plex:", "webdav:"]

    nonisolated static func isSourceKey(_ key: String) -> Bool { keyPrefixes.contains { key.hasPrefix($0) } }

    func headersFor(_ url: String) -> [String: String] {
        for s in all { let h = s.headersFor(url); if !h.isEmpty { return h } }
        return [:]
    }

    private func reporter(_ key: String) -> MediaSource? {
        guard MediaSources.isSourceKey(key) else { return nil }
        return all.first { $0.owns(key) }
    }

    /// Start, pause and stop from the player (the same moments Trakt hears about).
    func report(_ key: String, _ event: PlaybackEvent, positionMs: Int64, durationMs: Int64) {
        guard let r = reporter(key) else { return }
        var event = event
        switch event {
        // Playing again after a pause: the session already started, so it's progress (not paused any more).
        case .start where started.contains(key): event = .progress; lastProgress[key] = Date()
        case .start: started.insert(key); lastProgress[key] = Date()
        case .stop: started.remove(key); lastProgress[key] = nil
        default: break
        }
        Task { await r.report(key, event, positionMs: positionMs, durationMs: durationMs) }
    }

    /// Called as playback goes on: a progress report at most every 30 seconds, like Android.
    func tick(_ key: String, positionMs: Int64, durationMs: Int64, now: Date = Date()) {
        guard started.contains(key), now.timeIntervalSince(lastProgress[key] ?? .distantPast) > 30 else { return }
        lastProgress[key] = now
        report(key, .progress, positionMs: positionMs, durationMs: durationMs)
    }

    func report(_ key: String, scrobble: Trakt.Scrobble, positionMs: Int64, durationMs: Int64) {
        let e: PlaybackEvent
        switch scrobble {
        case .start: e = .start
        case .pause: e = .pause
        case .stop: e = .stop
        }
        report(key, e, positionMs: positionMs, durationMs: durationMs)
    }

    /// The server's resume point, given up after `timeout` so playback never waits long for it.
    func resumePoint(_ key: String, timeout: Double = 0.8) async -> ServerResume? {
        guard let r = reporter(key) else { return nil }
        // Whichever comes first: the answer or the time limit (a slow request is left to finish on its own).
        let once = ResumeOnce()
        return await withCheckedContinuation { (cont: CheckedContinuation<ServerResume?, Never>) in
            Task { @MainActor in once.finish(await r.resumePoint(key), cont) }
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: UInt64(timeout * 1_000_000_000))
                once.finish(nil, cont)
            }
        }
    }

    /// Intro, recap and credits (and chapters) the user's own server marked; nil for anything else.
    func markers(_ key: String) async -> ServerMarkers? {
        guard let r = reporter(key), let m = await r.markers(key), !m.isEmpty else { return nil }
        return m
    }
}

@MainActor
private final class ResumeOnce {
    private var done = false
    func finish(_ v: ServerResume?, _ c: CheckedContinuation<ServerResume?, Never>) {
        guard !done else { return }
        done = true
        c.resume(returning: v)
    }
}

/// For players that can't send request headers (VLC 3 only sends its own User-Agent and Referer): the same login
/// carried in the address instead, the way each server accepts it. Only for handing to the player in memory; never
/// store or log the result.
enum SourceLoginURL {
    static func embedded(_ url: URL, headers: [String: String]) -> URL {
        guard var c = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return url }
        func header(_ name: String) -> String? { headers.first { $0.key.caseInsensitiveCompare(name) == .orderedSame }?.value }
        if let t = header("X-Emby-Token") {
            c.queryItems = (c.queryItems ?? []).filter { $0.name != "api_key" } + [URLQueryItem(name: "api_key", value: t)]
        } else if let t = header("X-Plex-Token") {
            c.queryItems = (c.queryItems ?? []).filter { $0.name != "X-Plex-Token" } + [URLQueryItem(name: "X-Plex-Token", value: t)]
        } else if let a = header("Authorization"), a.hasPrefix("Basic "),
                  let d = Data(base64Encoded: String(a.dropFirst(6))), let pair = String(data: d, encoding: .utf8),
                  let colon = pair.firstIndex(of: ":") {
            c.percentEncodedUser = SourceText.enc(String(pair[..<colon]))
            c.percentEncodedPassword = SourceText.enc(String(pair[pair.index(after: colon)...]))
        } else {
            return url
        }
        return c.url ?? url
    }
}
