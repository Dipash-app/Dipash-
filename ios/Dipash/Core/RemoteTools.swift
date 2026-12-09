import Foundation

/// Cinema Tools with a remote (Apple TV): no sliders, so values step left and right through the same ranges the
/// iPhone's sliders and chips use. Pure, so it is tested on Linux.
enum RemoteStep {
    /// One step of `by` within `range`, kept on the step grid (−50…50 by 5: 7 → 10 → 15).
    static func int(_ v: Int, by: Int, in range: ClosedRange<Int>) -> Int {
        guard by != 0 else { return min(range.upperBound, max(range.lowerBound, v)) }
        let step = abs(by)
        let next: Int
        if v % step == 0 { next = v + by }
        else { let down = Int((Double(v) / Double(step)).rounded(.down)) * step; next = by > 0 ? down + step : down }
        return min(range.upperBound, max(range.lowerBound, next))
    }

    /// The neighbour in a list (no wrap); a value not in the list goes to the first.
    static func pick<T: Equatable>(_ v: T, _ dir: Int, in list: [T]) -> T {
        guard !list.isEmpty else { return v }
        guard let i = list.firstIndex(of: v) else { return list[0] }
        return list[min(list.count - 1, max(0, i + dir))]
    }

    /// Speed ± one fine step (0.05), within PlayerSpeed's range.
    static func speed(_ v: Double, _ dir: Int) -> Double { PlayerSpeed.clamp(v + Double(dir) * PlayerSpeed.step) }

    /// The Picture page: every mode but Custom (pinch-only), unless it is the one in use.
    static func pictureModes(current: PictureMode) -> [PictureMode] {
        PictureMode.allCases.filter { $0 != .custom || current == .custom }
    }

    static func signed(_ v: Int) -> String { v > 0 ? "+\(v)" : "\(v)" }

    /// The same label as the iPhone's Bass slider: 0…100 → up to +8 dB.
    static func bassLabel(_ v: Int) -> String { v == 0 ? "Off" : "+\(Int((Double(v) * 0.08).rounded())) dB" }

    static func boostLabel(_ v: Int) -> String { v == 0 ? "Off" : "+\(v)%" }

    /// "In sync", "+0.3 s later", "−0.5 s earlier".
    static func audioDelayLabel(_ ms: Int) -> String {
        ms == 0 ? "In sync" : PlayerMath.delayLabel(ms) + (ms > 0 ? " later" : " earlier")
    }
}

/// Getting a subtitle found online into a file the player can add (the iPhone's Find subtitles does the same).
enum SubtitleFetch {
    /// The languages to search, in order, without blanks or repeats.
    static func languages(_ list: [String]) -> [String] {
        var seen = Set<String>()
        return list.filter { !$0.isEmpty && seen.insert($0).inserted }
    }

    /// The subtitle format from its address; SRT when it doesn't say.
    static func fileExtension(_ link: String) -> String {
        let l = link.lowercased()
        return ["srt", "vtt", "ass", "ssa", "sub"].first { l.contains(".\($0)") } ?? "srt"
    }

    /// The download address: ready, or exchanged with OpenSubtitles.
    static func link(_ s: SubtitleResult, os: OpenSubtitles) async throws -> String {
        if let u = s.url { return u }
        if let f = s.fileId { return try await os.link(f) }
        throw DipashError.message("No download for this subtitle")
    }

    /// Downloads it into the temporary folder and returns the file.
    static func download(_ s: SubtitleResult, os: OpenSubtitles) async throws -> URL {
        let link = try await link(s, os: os)
        guard let url = URL(string: link) else { throw DipashError.message("Bad subtitle address") }
        let r = try await HTTP.send(url, timeout: 30, noCache: true)
        guard (200...299).contains(r.code), !r.data.isEmpty else { throw DipashError.message("The subtitle couldn't be downloaded (\(r.code))") }
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("subs", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let file = dir.appendingPathComponent("\(abs(s.id.hashValue)).\(fileExtension(link))")
        try r.data.write(to: file, options: .atomic)
        return file
    }
}
