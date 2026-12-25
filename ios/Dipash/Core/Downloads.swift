import Foundation

/// Offline downloads: the rules and the saved list. The transfer itself (a background URLSession) is in
/// UI/DownloadManager.swift; this part is plain logic, tested on Linux.
///
/// Rules (owner's): a download only starts when the user taps Download; nothing is fetched by itself. Only debrid
/// sources (TorBox, Real-Debrid, AllDebrid, Premiumize) can be downloaded: those services exist to hand you the
/// file. Other add-on links are refused with a reason.

/// Where a download's file comes from, kept so a stopped download can get a fresh link (debrid links expire).
struct DownloadSource: Codable, Hashable {
    /// A link from the add-on (often an add-on address that forwards to the debrid file).
    var url: String?
    var infoHash: String?
    var fileIdx: Int?
    var filename: String?
    /// The debrid tag: "TB", "RD", "AD", "PM".
    var debrid: String?
    var addonName: String
    var headers: [String: String] = [:]
}

enum DownloadState: String, Codable {
    case queued, downloading, paused, failed, done
}

struct DownloadItem: Codable, Identifiable, Hashable {
    /// The library key ("tt123" or "tt123:1:2"): one download per film or episode.
    var id: String
    var title: Title
    var episode: Episode?
    /// What was picked, for the list ("TorBox 1080p · 4.2 GB").
    var line: String
    var source: DownloadSource
    var state: DownloadState = .queued
    var bytesTotal: Int64 = 0
    var bytesDone: Int64 = 0
    /// The file's name inside the downloads folder, once it is there.
    var fileName: String?
    var error: String?
    var added: Date = Date()
    /// Wi-Fi only when it was started (the setting at that moment).
    var wifiOnly = true

    var fraction: Double { bytesTotal > 0 ? min(1, Double(bytesDone) / Double(bytesTotal)) : 0 }
    var displayName: String { episode.map { "\(title.name) · \($0.label)" } ?? title.name }
    var episodeLine: String? { episode.map { "\($0.label) · \($0.name)" } }
}

enum DownloadCheck: Equatable {
    case ok
    /// A torrent, and no debrid account is connected.
    case needsDebrid
    /// A plain add-on link that isn't from a debrid service.
    case notDebrid
    /// Not a file at all (YouTube, an outside link, an add-on action).
    case notAFile

    var message: String? {
        switch self {
        case .ok: return nil
        case .needsDebrid: return "Connect TorBox, Real-Debrid, AllDebrid or Premiumize in Settings to download."
        case .notDebrid: return "Downloads work with debrid sources (TorBox, Real-Debrid, AllDebrid, Premiumize). Pick one of those."
        case .notAFile: return "This source can't be downloaded."
        }
    }
}

enum Downloads {
    /// Whether a stream may be downloaded.
    static func check(_ s: AddonStream, debridConnected: Bool) -> DownloadCheck {
        if s.isAction || s.ytId != nil || (s.url == nil && s.infoHash == nil) { return .notAFile }
        if s.url == nil { return debridConnected ? .ok : .needsDebrid }
        return s.info.debrid != nil ? .ok : .notDebrid
    }

    static func source(_ s: AddonStream) -> DownloadSource {
        DownloadSource(url: s.url, infoHash: s.infoHash, fileIdx: s.fileIdx, filename: s.filename,
                       debrid: s.info.debrid, addonName: s.addonName, headers: s.headers)
    }

    /// The first stream the list would offer that can be downloaded, by the one-tap rules (size limit, order).
    static func pick(_ groups: [AddonStreams], cached: Set<String>?, debridConnected: Bool, torrentService: String?, prefs: StreamPicker.Prefs) -> StreamPicker.Choice? {
        let ok = groups.map { g -> AddonStreams in
            var c = g
            c.streams = g.streams.filter { check($0, debridConnected: debridConnected) == .ok }
            return c
        }
        return StreamPicker.best(ok, cached: cached, debridConnected: debridConnected, torrentService: torrentService, prefs: prefs)
    }

    /// A safe file name: "Title (2021).mkv", "Show S01E02.mp4". The extension comes from the release's file name or
    /// the link, else .mkv.
    static func fileName(title: Title, episode: Episode?, source: DownloadSource, url: URL?) -> String {
        var base = title.name
        if let e = episode { base += String(format: " S%02dE%02d", e.season, e.number) }
        else if let y = title.year?.prefix(4), !y.isEmpty { base += " (\(y))" }
        let cleaned = base.unicodeScalars.map { bad.contains($0) ? "_" : String($0) }.joined()
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let name = String((cleaned.isEmpty ? "Video" : cleaned).prefix(120))
        return "\(name).\(fileExtension(source: source, url: url))"
    }

    private static let bad = CharacterSet(charactersIn: "/\\:*?\"<>|\0").union(.controlCharacters)
    private static let videoExts: Set<String> = ["mkv", "mp4", "m4v", "avi", "mov", "webm", "ts", "m2ts", "wmv", "mpg", "mpeg"]

    static func fileExtension(source: DownloadSource, url: URL?) -> String {
        for s in [source.filename, url?.lastPathComponent, source.url.flatMap { URL(string: $0)?.lastPathComponent }] {
            if let s, let dot = s.lastIndex(of: ".") {
                let e = s[s.index(after: dot)...].lowercased()
                if videoExts.contains(e) { return e }
            }
        }
        return "mkv"
    }

    /// Answers that mean the link itself is dead or expired, so a fresh one is needed (not a network blip).
    static func needsFreshLink(status: Int) -> Bool { [401, 403, 404, 410, 451].contains(status) }

    /// "1.2 GB", "640 MB".
    static func bytes(_ n: Int64) -> String {
        let gb = Double(n) / 1_073_741_824
        if gb >= 1 { return String(format: "%.1f GB", gb) }
        return "\(max(0, Int((Double(n) / 1_048_576).rounded()))) MB"
    }

    /// Room the finished downloads take.
    static func storageUsed(_ items: [DownloadItem]) -> Int64 {
        items.filter { $0.state == .done }.reduce(0) { $0 + max($1.bytesDone, $1.bytesTotal) }
    }

    /// A line for the Downloads list.
    static func status(_ d: DownloadItem) -> String {
        switch d.state {
        case .queued: return d.wifiOnly ? "Waiting for Wi-Fi or a free slot" : "Waiting to start"
        case .downloading:
            return d.bytesTotal > 0 ? "\(bytes(d.bytesDone)) of \(bytes(d.bytesTotal)) · \(Int(d.fraction * 100))%" : "\(bytes(d.bytesDone))"
        case .paused: return d.bytesTotal > 0 ? "Paused · \(Int(d.fraction * 100))%" : "Paused"
        case .failed: return d.error ?? "Stopped"
        case .done: return "Downloaded · \(bytes(max(d.bytesDone, d.bytesTotal)))"
        }
    }
}

/// The saved list of downloads (a JSON file next to the library).
final class DownloadStore {
    private let file: URL
    private(set) var items: [DownloadItem]

    init(file: URL) {
        self.file = file
        if let d = try? Data(contentsOf: file), let list = try? JSONDecoder.downloads.decode([DownloadItem].self, from: d) {
            // After a restart nothing is mid-transfer from this list's point of view until the session reports in.
            items = list.map { var i = $0; if i.state == .downloading { i.state = .queued }; return i }
        } else {
            items = []
        }
    }

    func item(_ id: String) -> DownloadItem? { items.first { $0.id == id } }

    func upsert(_ d: DownloadItem) {
        if let i = items.firstIndex(where: { $0.id == d.id }) { items[i] = d } else { items.insert(d, at: 0) }
        save()
    }

    func update(_ id: String, _ change: (inout DownloadItem) -> Void) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        change(&items[i])
        save()
    }

    func remove(_ id: String) {
        items.removeAll { $0.id == id }
        save()
    }

    func save() {
        if let d = try? JSONEncoder.downloads.encode(items) { try? d.write(to: file, options: .atomic) }
    }
}

extension JSONEncoder {
    static var downloads: JSONEncoder { let e = JSONEncoder(); e.dateEncodingStrategy = .iso8601; return e }
}

extension JSONDecoder {
    static var downloads: JSONDecoder { let d = JSONDecoder(); d.dateDecodingStrategy = .iso8601; return d }
}

extension Downloads {
    /// The notice when a download ends while Dipash isn't on screen.
    static func notice(name: String, finished: Bool) -> (title: String, body: String) {
        finished ? ("Downloaded", "\(name) is ready to watch offline. It's in Library → Downloads.")
                 : ("Download stopped", "\(name) stopped downloading. Open Library → Downloads to carry on.")
    }
}
