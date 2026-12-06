import Foundation

/// A part of a video that can be skipped.
enum SegmentKind: String {
    case intro, recap, credits, preview
    var skipLabel: String {
        switch self {
        case .intro: return "Skip intro"
        case .recap: return "Skip recap"
        case .credits: return "Skip credits"
        case .preview: return "Skip preview"
        }
    }
}

struct Segment: Hashable { var kind: SegmentKind; var startMs: Int64; var endMs: Int64 }

/// A named chapter inside the video file (MKV and MP4 files often carry them).
struct Chapter: Hashable { var startMs: Int64; var title: String }

/// Skippable parts read from the file's own chapter names ("Intro", "Opening", "Recap", "Credits", "Ending"…).
/// Nothing is guessed: a file without such chapters shows no skip button.
struct PlaybackMarkers {
    var chapters: [Chapter] = []
    var segments: [Segment] = []

    init(chapters: [Chapter], durationMs: Int64) {
        let sorted = chapters.sorted { $0.startMs < $1.startMs }
        self.chapters = sorted
        segments = PlaybackMarkers.segments(sorted, durationMs: durationMs)
    }

    /// The segment playing now; the button goes away in the last 1.5 s of it.
    func segmentAt(_ positionMs: Int64) -> Segment? {
        segments.first { positionMs >= $0.startMs && positionMs < $0.endMs - 1500 }
    }

    static func kind(of title: String) -> SegmentKind? {
        let t = title.lowercased().trimmingCharacters(in: .whitespaces)
        func has(_ words: [String]) -> Bool {
            words.contains { w in t.range(of: "\\b\(w)\\b", options: .regularExpression) != nil }
        }
        if has(["intro", "opening", "op", "opening credits", "title sequence", "main titles?"]) { return .intro }
        if has(["recap", "previously", "previously on"]) { return .recap }
        if has(["preview", "next episode", "next time"]) { return .preview }
        if has(["credits?", "ending", "ed", "outro", "end credits"]) { return .credits }
        return nil
    }

    static func segments(_ chapters: [Chapter], durationMs: Int64) -> [Segment] {
        guard durationMs > 0 else { return [] }
        var out: [Segment] = []
        for (i, c) in chapters.enumerated() {
            guard let k = kind(of: c.title) else { continue }
            let end = i + 1 < chapters.count ? chapters[i + 1].startMs : durationMs
            guard end > c.startMs else { continue }
            // Intros and recaps sit near the start, credits near the end; a mislabelled chapter elsewhere is left alone.
            switch k {
            case .intro, .recap: if c.startMs > durationMs * 2 / 5 || end - c.startMs > 5 * 60_000 { continue }
            case .credits: if c.startMs < durationMs / 2 && i > 0 { continue }
            case .preview: break
            }
            // "Opening credits" at the start are an intro.
            let kind: SegmentKind = (k == .credits && c.startMs < durationMs / 5) ? .intro : k
            if !out.contains(where: { $0.kind == kind }) { out.append(Segment(kind: kind, startMs: c.startMs, endMs: end)) }
        }
        return out
    }
}

/// TMDB's "during credits stinger" / "after credits stinger" keywords. Absence means unknown, not "none".
struct CreditScenes: Hashable {
    var during: Bool
    var after: Bool
    static let duringId = 179431
    static let afterId = 179430

    var line: String {
        if during && after { return "Scenes during and after the credits" }
        return after ? "Scene after the credits" : "Scene during the credits"
    }

    static func from(keywordIds ids: [Int]) -> CreditScenes? {
        let d = ids.contains(duringId), a = ids.contains(afterId)
        return d || a ? CreditScenes(during: d, after: a) : nil
    }
}

/// When to show the after-credits card: at a chapter called "credits" in the second half of the film if there
/// is one, otherwise a little before the end (6 % of the running time, 3 to 9 minutes).
enum CreditsCue {
    static func start(durationMs: Int64, chapters: [Chapter]) -> Int64? {
        guard durationMs > 0 else { return nil }
        if let c = chapters.last(where: { $0.startMs > durationMs / 2 && $0.title.range(of: "\\bcredits?\\b", options: [.regularExpression, .caseInsensitive]) != nil }) {
            return c.startMs
        }
        let lead = min(max(Int64(Double(durationMs) * 0.06), 180_000), 540_000)
        return max(0, durationMs - lead)
    }

    static func due(positionMs: Int64, durationMs: Int64, chapters: [Chapter]) -> Bool {
        guard let s = start(durationMs: durationMs, chapters: chapters) else { return false }
        return positionMs >= s && positionMs < durationMs - 15_000
    }
}

/// Whether Apple's own player can open a link (MP4, MOV, M4V, HLS), which is what picture-in-picture and
/// AirPlay video need. MKV and AVI files can't, so for those the option isn't offered.
enum ApplePlayback {
    static let extensions: Set<String> = ["mp4", "m4v", "mov", "m3u8"]

    static func canPlay(url: URL, filename: String? = nil) -> Bool {
        let ext = url.pathExtension.lowercased()
        if extensions.contains(ext) { return true }
        if !ext.isEmpty && ext.count <= 4 && ext.allSatisfy({ $0.isLetter || $0.isNumber }) { return false }
        guard let f = filename?.lowercased(), let dot = f.lastIndex(of: ".") else { return false }
        return extensions.contains(String(f[f.index(after: dot)...]))
    }
}
