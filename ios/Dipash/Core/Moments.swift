import Foundation

/// A saved moment: one exact place in a film or episode with an optional note. Same fields as Dipash for Android;
/// kept on this device only. A frame picture, when VLC could take one, sits beside the list as <id>.jpg.
struct Moment: Identifiable, Hashable {
    var id = UUID().uuidString.lowercased()
    /// The watch-history key: "tt123" or "tt123:season:episode", else the file or link key.
    var key: String
    /// "Show · S1 E2 · Episode name" or the film's name.
    var title: String
    var uri: String = ""
    var origin: String = ""
    var positionMs: Int64
    var durationMs: Int64 = 0
    var note: String = ""
    var createdAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    /// Batch G: the subtitle line on screen when it was saved (SceneText), "" without subtitles.
    var line: String = ""
    /// Batch G: the subtitle lines from 10 s before to 10 s after (at most 12), [] without subtitles.
    var scene: [SceneLine] = []
    /// The file it was saved in (its release name), so playing it again can take the same file; "" in older moments
    /// and in moments of the user's own files.
    var release: String = ""
    /// The film's or show's year, so playing it again doesn't take a sequel or remake; "" in older moments.
    var year: String = ""

    static let noteMax = 120

    var imdbId: String? {
        let f = String(key.split(separator: ":").first ?? "")
        return f.range(of: "^tt\\d{5,10}$", options: .regularExpression) != nil ? f : nil
    }
    var episode: (Int, Int)? {
        let p = key.split(separator: ":")
        guard imdbId != nil, p.count == 3, let s = Int(p[1]), let e = Int(p[2]) else { return nil }
        return (s, e)
    }
    var displayName: String { title.components(separatedBy: " · ").first ?? title }
    var episodeLine: String? { let p = title.components(separatedBy: " · "); return p.count > 1 ? p.dropFirst().joined(separator: " · ") : nil }
    var backdrop: String? { imdbId.map { "https://images.metahub.space/background/medium/\($0)/img" } }

    /// What a card calls it: the line in quotes, else the note, else the time.
    var cardTitle: String {
        if !line.isEmpty { return "\u{201C}\(line)\u{201D}" }
        if !note.isEmpty { return note }
        return Moment.clock(positionMs)
    }

    /// "1:42:10 · S1 E2" (the episode part only for episodes).
    var cardDetail: String {
        [Moment.clock(positionMs), episode.map { "S\($0.0) E\($0.1)" }].compactMap { $0 }.joined(separator: " · ")
    }

    /// The short note after Moment is tapped in the player (Android's wording): "Moment saved · 1:02:03 · in Library".
    static func savedNote(_ ms: Int64) -> String { "Moment saved · \(clock(ms)) · in Library" }

    /// "1:42:10", or "4:05" under an hour.
    static func clock(_ ms: Int64) -> String {
        let s = Int(max(0, ms / 1000))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }

    func json() -> JSONObject {
        ["id": id, "key": key, "title": title, "uri": uri, "origin": origin, "positionMs": positionMs, "durationMs": durationMs, "note": note, "createdAt": createdAt,
         "line": line, "release": release, "year": year, "scene": scene.map { ["ms": $0.ms, "text": $0.text] as JSONObject }]
    }

    /// Older files (no line, scene, release or year) load with them empty; unknown fields are ignored.
    static func from(_ o: JSONObject) -> Moment? {
        guard let id = o.str("id"), let key = o.str("key"), let pos = o.int64("positionMs") else { return nil }
        let scene = ((o["scene"] as? [Any]) ?? []).compactMap { $0 as? JSONObject }.compactMap { s -> SceneLine? in
            guard let ms = s.int64("ms"), let t = s.str("text") else { return nil }
            return SceneLine(ms: ms, text: t)
        }
        return Moment(id: id, key: key, title: o.str("title") ?? "", uri: o.str("uri") ?? "", origin: o.str("origin") ?? "",
                      positionMs: pos, durationMs: o.int64("durationMs") ?? 0, note: o.str("note") ?? "", createdAt: o.int64("createdAt") ?? 0,
                      line: o.str("line") ?? "", scene: scene, release: o.str("release") ?? "", year: o.str("year") ?? "")
    }
}

/// All moments, newest first, in one small file (moments.json, the same format as Android).
final class MomentStore {
    let dir: URL
    private(set) var all: [Moment] = []
    private var file: URL { dir.appendingPathComponent("moments.json") }

    init(dir: URL) {
        self.dir = dir
        if let d = try? Data(contentsOf: file), let a = (try? JSONSerialization.jsonObject(with: d)) as? [Any] {
            all = a.compactMap { ($0 as? JSONObject).flatMap(Moment.from) }.sorted { $0.createdAt > $1.createdAt }
        }
    }

    /// Saving twice within two seconds of the same place keeps one moment.
    @discardableResult
    func add(_ m: Moment) -> Moment {
        if let same = all.first(where: { $0.key == m.key && abs($0.positionMs - m.positionMs) < 2_000 }) { return same }
        all.insert(m, at: 0)
        write()
        return m
    }

    func setNote(_ id: String, _ note: String) {
        guard let i = all.firstIndex(where: { $0.id == id }) else { return }
        all[i].note = String(note.trimmingCharacters(in: .whitespacesAndNewlines).prefix(Moment.noteMax))
        write()
    }

    func delete(_ id: String) {
        all.removeAll { $0.id == id }
        try? FileManager.default.removeItem(at: picture(id))
        write()
    }

    /// Where a moment's frame picture is kept (it may not exist). Always inside the moments folder, whatever the id
    /// holds ("../x", "/x"), so a crafted backup or setup can't reach a file elsewhere.
    func picture(_ id: String) -> URL { dir.appendingPathComponent("\(MomentStore.fileName(id)).jpg") }

    /// The bytes of the pictures that exist, for showing how much they add to a backup.
    func pictureBytes(_ ids: [String]? = nil) -> Int {
        (ids ?? all.map(\.id)).reduce(0) { sum, id in
            sum + ((try? FileManager.default.attributesOfItem(atPath: picture(id).path)[.size] as? NSNumber)?.intValue ?? 0)
        }
    }

    /// Adds moments from a backup or another device (Android's rules). Never removes or changes one already here: the
    /// same moment (same id, or the same title within two seconds of the same place) is kept as it is, and only gains
    /// a picture it didn't have. A picture that isn't a small JPEG is left out; the moment still comes. Returns how
    /// many were added.
    @discardableResult
    func importMoments(_ incoming: [(Moment, Data?)]) -> Int {
        var added = 0
        var pictures: [(String, Data)] = []
        for (raw, pic) in incoming {
            var m = raw
            // An id from a file is used in a file name: anything but letters, digits and "-" gets a fresh one.
            if !MomentStore.safeId(m.id) { m.id = UUID().uuidString.lowercased() }
            let same = all.first { $0.id == m.id || ($0.key == m.key && abs($0.positionMs - m.positionMs) < 2_000) }
            let id = same?.id ?? m.id
            if same == nil {
                m.note = String(m.note.prefix(Moment.noteMax))
                all.append(m)
                added += 1
            }
            if let p = pic, MomentStore.isJpeg(p) { pictures.append((id, p)) }
        }
        if added > 0 {
            all.sort { $0.createdAt > $1.createdAt }
            write()
        }
        for (id, bytes) in pictures {
            let f = picture(id)
            guard !FileManager.default.fileExists(atPath: f.path) else { continue }
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            try? bytes.write(to: f, options: .atomic)
        }
        return added
    }

    /// A moment's picture is about 30 KB (480 px wide); anything over this isn't one of ours.
    static let pictureMax = 1_000_000

    static func isJpeg(_ b: Data) -> Bool {
        guard b.count >= 4, b.count <= pictureMax else { return false }
        let s = b.startIndex
        return b[s] == 0xFF && b[s + 1] == 0xD8
    }

    static func safeId(_ id: String) -> Bool {
        !id.isEmpty && id.count <= 64 && id.unicodeScalars.allSatisfy { ($0 >= "A" && $0 <= "Z") || ($0 >= "a" && $0 <= "z") || ($0 >= "0" && $0 <= "9") || $0 == "-" }
    }

    /// A file name that always stays in the moments folder (Android's rule: a safe id as it is, else a hash of it).
    static func fileName(_ id: String) -> String {
        if safeId(id) { return id }
        return "id-" + ConnectCrypto.sha256(Data(id.utf8)).prefix(12).map { String(format: "%02x", $0) }.joined()
    }

    private func write() {
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        if let d = try? JSONSerialization.data(withJSONObject: all.map { $0.json() }) { try? d.write(to: file, options: .atomic) }
    }
}

/// The sleep timer: minutes, the end of the video, or the start of the credits. The sound fades over the last
/// 30 seconds, then the video pauses and the place is saved (the same as Android's Dream Timer).
struct SleepTimer: Equatable {
    enum Choice: Hashable {
        case minutes(Int), endOfVideo, atCredits
        var label: String {
            switch self { case .minutes(let m): return "\(m) min"; case .endOfVideo: return "End of video"; case .atCredits: return "At the credits" }
        }
    }
    static let choices: [Choice] = [.minutes(15), .minutes(30), .minutes(45), .minutes(60), .minutes(90), .atCredits, .endOfVideo]
    static let fadeMs: Int64 = 30_000

    var choice: Choice?
    var endsAt: Date?

    mutating func set(_ c: Choice?, now: Date = Date()) {
        choice = c
        if case .minutes(let m) = c { endsAt = now.addingTimeInterval(Double(m) * 60) } else { endsAt = nil }
    }

    /// Milliseconds left; the video's own end for "end of video", the credits for "at the credits".
    func remaining(now: Date = Date(), videoLeftMs: Int64, speed: Double = 1, creditsLeftMs: Int64? = nil) -> Int64? {
        let s = max(0.1, speed)
        switch choice {
        case nil: return nil
        case .endOfVideo: return videoLeftMs >= 0 ? Int64(Double(videoLeftMs) / s) : nil
        case .atCredits: return creditsLeftMs.map { Int64(Double(max(0, $0)) / s) }
        case .minutes: return endsAt.map { max(0, Int64($0.timeIntervalSince(now) * 1000)) }
        }
    }

    /// Volume multiplier: 1 until the last 30 s, then down to 0. "End of video" doesn't fade.
    func volume(_ remainingMs: Int64?) -> Double {
        guard let r = remainingMs, choice != .endOfVideo, r < SleepTimer.fadeMs else { return 1 }
        return min(1, max(0, Double(r) / Double(SleepTimer.fadeMs)))
    }

    func due(_ remainingMs: Int64?) -> Bool {
        guard let c = choice, c != .endOfVideo, let r = remainingMs else { return false }
        return r <= 0
    }

    static func clock(_ ms: Int64) -> String { let s = (ms + 999) / 1000; return String(format: "%d:%02d", s / 60, s % 60) }
}
