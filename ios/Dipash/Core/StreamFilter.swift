import Foundation

/// Stream filters (Settings → Streaming → Stream filters, kept on this device), the same rules as Android's
/// StreamFilter.kt: words to hide (CAM, HDTS), words to put first (Hindi, AMZN) and an optional largest file size.
/// Words match whole words, or phrases of whole words, in the release text (the add-on's name, description and file
/// name) with the film's or show's own title taken out first, so hiding "Hindi" doesn't hide "Hindi Medium" and
/// preferring "Amazon" doesn't pick a film called "Amazon". A word put first also matches a stream whose add-on lists
/// that language (a flag or a code). Files with no size are kept: a filter never hides what it can't read.
struct StreamFilter: Equatable {
    var hide: [String] = []
    var prefer: [String] = []
    /// Largest file to use, in GB; nil: any size.
    var maxGb: Double? = nil

    init(hide: [String] = [], prefer: [String] = [], maxGb: Double? = nil) {
        self.hide = hide
        self.prefer = prefer
        self.maxGb = maxGb
        hidePhrases = hide.map(StreamFilter.words).filter { !$0.isEmpty }
        preferPhrases = prefer.map(StreamFilter.words).filter { !$0.isEmpty }
    }

    private let hidePhrases: [[String]]
    private let preferPhrases: [[String]]

    static func == (a: StreamFilter, b: StreamFilter) -> Bool { a.hide == b.hide && a.prefer == b.prefer && a.maxGb == b.maxGb }

    var isEmpty: Bool { hide.isEmpty && prefer.isEmpty && maxGb == nil }

    /// The release text's words, without the title's own words where they appear in order.
    func releaseWords(_ s: AddonStream, title: String?) -> [String] {
        let w = StreamFilter.words([s.name, s.description, s.filename].compactMap { $0 }.joined(separator: " "))
        let t = title.map(StreamFilter.words) ?? []
        if t.isEmpty { return w }
        var out: [String] = []
        out.reserveCapacity(w.count)
        var i = 0
        while i < w.count {
            if i + t.count <= w.count && Array(w[i..<(i + t.count)]) == t { i += t.count } else { out.append(w[i]); i += 1 }
        }
        return out
    }

    /// Why this filter hides `s` ("CAM", "over 4 GB"), or nil to keep it.
    func hides(_ s: AddonStream, title: String?) -> String? {
        if let max = maxGb, StreamFilter.over(s, max) == true { return "over \(StreamFilter.gb(max))" }
        if hidePhrases.isEmpty { return nil }
        let w = releaseWords(s, title: title)
        guard let i = hidePhrases.firstIndex(where: { StreamFilter.contains(w, $0) }) else { return nil }
        return hide.indices.contains(i) ? hide[i] : nil
    }

    /// Place of the first preferred word `s` has (0 is best), or the number of preferred words when it has none.
    func preferRank(_ s: AddonStream, title: String?) -> Int {
        if preferPhrases.isEmpty { return 0 }
        let w = releaseWords(s, title: title)
        let langs = Set(s.info.languages.compactMap(StreamFilter.languageWord))
        return preferPhrases.firstIndex { StreamFilter.contains(w, $0) || ($0.count == 1 && langs.contains($0[0])) } ?? preferPhrases.count
    }

    /// Whether `s` has one of the preferred words (always true with none set).
    func preferred(_ s: AddonStream, title: String?) -> Bool { preferPhrases.isEmpty || preferRank(s, title: title) < preferPhrases.count }

    /// Number of words put first that count (empty entries left out).
    var preferCount: Int { preferPhrases.count }

    /// `groups` without hidden streams, preferred ones first within each add-on, and how many were hidden.
    func apply(_ groups: [AddonStreams], title: String?) -> (groups: [AddonStreams], hidden: Int) {
        if isEmpty { return (groups, 0) }
        var hidden = 0
        let out = groups.map { g -> AddonStreams in
            var c = g
            let kept = g.streams.filter { s in
                let keep = s.isAction || hides(s, title: title) == nil
                if !keep { hidden += 1 }
                return keep
            }
            c.streams = preferPhrases.isEmpty ? kept : kept.enumerated()
                .map { (rank: preferRank($0.element, title: title), index: $0.offset, s: $0.element) }
                .sorted { ($0.rank, $0.index) < ($1.rank, $1.index) }.map(\.s)
            return c
        }
        return (out, hidden)
    }

    // ---------- Sizes ----------

    private static let pack = try? NSRegularExpression(pattern: #"(?<![a-z0-9])(?:s\d{1,2}(?![ ._-]?e\d)(?:[ ._-]?-[ ._-]?s?\d{1,2})?|season[ ._-]?\d{1,2}(?![ ._-]?(?:e|episode)[ ._-]?\d)|complete|seasons?[ ._-]\d+[ ._-]?-[ ._-]?\d+)(?![a-z0-9])"#, options: [.caseInsensitive])
    private static let episodeOnly = try? NSRegularExpression(pattern: #"s\d{1,2}[ ._-]?e\d{1,3}"#, options: [.caseInsensitive])

    private static func found(_ re: NSRegularExpression?, _ s: String) -> Bool {
        guard let re else { return false }
        return re.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil
    }

    /// The size of the file itself in GB, or nil when it isn't known. The add-on's exact file size (videoSize) counts; a
    /// size read from the text of a season pack ("Show S01 1080p", "Complete") is often the whole pack's, so it counts
    /// as unknown.
    static func fileGb(_ s: AddonStream) -> Double? {
        if let v = s.videoSize { return Double(v) / 1_073_741_824 }
        if packListed(s) { return nil }
        return s.info.sizeGb
    }

    /// Whether the text has a season-pack line, so a size read from it may be the whole pack's.
    static func packListed(_ s: AddonStream) -> Bool {
        [s.name, s.description, s.filename].compactMap { $0 }.joined(separator: "\n")
            .split(separator: "\n", omittingEmptySubsequences: false).map(String.init)
            .contains { found(pack, $0) && !found(episodeOnly, $0) }
    }

    /// Whether `s` is over `limitGb`: true, false, or nil when it can't be told. A pack's size is an upper bound for the
    /// episode, so a shown size within the limit means the file is within it too; only a pack-listed size over the
    /// limit (with no exact file size from the add-on) is unknown.
    static func over(_ s: AddonStream, _ limitGb: Double) -> Bool? {
        if let v = s.videoSize { return Double(v) / 1_073_741_824 > limitGb }
        guard let shown = s.info.sizeGb else { return nil }
        if shown <= limitGb { return false }
        return packListed(s) ? nil : true
    }

    /// Largest-size choices offered in Settings (nil: any size).
    static let sizes: [Double?] = [nil, 2, 4, 8, 15]

    static func gb(_ v: Double) -> String { v.truncatingRemainder(dividingBy: 1) == 0 ? "\(Int(v)) GB" : "\(v) GB" }

    /// The settings line: "Off · …" or "Hide CAM, HDTS · First Hindi · Up to 4 GB".
    var summary: String {
        if isEmpty { return "Off · hide words like CAM, put words like Hindi first, or cap the file size" }
        return [hide.isEmpty ? nil : "Hide " + hide.joined(separator: ", "),
                prefer.isEmpty ? nil : "First " + prefer.joined(separator: ", "),
                maxGb.map { "Up to " + StreamFilter.gb($0) }].compactMap { $0 }.joined(separator: " · ")
    }

    // ---------- Words ----------

    /// "CAM, HDTS ,hdts" → ["CAM", "HDTS"]: trimmed, case-insensitive duplicates and empty entries dropped, at most 20
    /// words of 30 characters.
    static func parseWords(_ text: String) -> [String] {
        var seen = Set<[String]>()
        var out: [String] = []
        for part in text.split(whereSeparator: { $0 == "," || $0 == "\n" }) {
            let t = String(part.trimmingCharacters(in: .whitespaces).prefix(30))
            let w = words(t)
            if w.isEmpty || !seen.insert(w).inserted { continue }
            out.append(t)
            if out.count == 20 { break }
        }
        return out
    }

    /// Lower-case words of letters and digits, accents taken off.
    static func words(_ s: String) -> [String] {
        let folded = s.lowercased().folding(options: [.diacriticInsensitive], locale: nil)
        return folded.split(whereSeparator: { !(($0 >= "a" && $0 <= "z") || ($0 >= "0" && $0 <= "9")) }).map(String.init)
    }

    private static func contains(_ w: [String], _ phrase: [String]) -> Bool {
        if phrase.count > w.count { return false }
        for i in 0...(w.count - phrase.count) where Array(w[i..<(i + phrase.count)]) == phrase { return true }
        return false
    }

    /// "hi" → "hindi": the English name of a language code, for matching a preferred word.
    static func languageWord(_ code: String) -> String? {
        guard let name = StreamInfo.languageNames[code] else { return nil }
        return words(name).first
    }
}

/// "Smaller file" in the player (Android's LighterFile.kt): lighter files of the same film or episode that are ready to
/// play now, for a slow connection. Never another title (StreamMatch), never what the stream filters hide, the same
/// audio language first, and only files clearly smaller (at least a quarter) than the one playing, whose size is known.
/// The user chooses; nothing switches by itself.
enum LighterFile {
    struct Option: Equatable {
        let stream: AddonStream
        let info: StreamInfo
        let gb: Double
        let sameLanguage: Bool
        /// "720p · 1.4 GB": what the user compares first.
        var label: String { [info.resolution, String(format: "%.1f GB", gb)].compactMap { $0 }.joined(separator: " · ") }
        /// "WEB · TorBox": the rest.
        var detail: String {
            [info.source, StreamInfo.debridName(info.debrid), stream.addonName.isEmpty ? nil : stream.addonName]
                .compactMap { $0 }.joined(separator: " · ")
        }
        /// The language, named only when it isn't the one playing now.
        var languageNote: String? {
            if sameLanguage { return nil }
            let names = info.languages.map { StreamInfo.languageNames[$0] ?? $0.uppercased() }
            return names.isEmpty ? "Language not stated" : names.joined(separator: ", ")
        }
    }

    /// The Tools row's line, "2 lighter · from 1.4 GB"; nil when there is nothing to offer (no empty row).
    static func toolsLine(_ options: [Option]) -> String? {
        guard let least = options.map(\.gb).min() else { return nil }
        return "\(options.count) lighter · from " + String(format: "%.1f GB", least)
    }

    /// One option's row: "720p · 1.4 GB · WEB · TorBox".
    static func rowTitle(_ o: Option) -> String { [o.label, o.detail].filter { !$0.isEmpty }.joined(separator: " · ") }

    /// At least this much smaller (by size) to count as lighter.
    static let ratio = 0.75
    static let maxOptions = 3
    private static let titleStop: Set<String> = ["the", "a", "an", "of", "and"]

    /// "1080p · 6.2 GB": the file playing now.
    static func currentLabel(_ s: AddonStream) -> String {
        [s.info.resolution, StreamFilter.fileGb(s).map { String(format: "%.1f GB", $0) }].compactMap { $0 }.joined(separator: " · ")
    }

    /// Lighter files for `current`, best first: same language, then the largest of the lighter ones (the least loss of
    /// quality). `ready`: the picker's ready-now candidates for this title (already screened, filtered and in order).
    /// `refused`: source keys that failed after a switch (never offered again).
    static func options(_ current: AddonStream, ready: [StreamPicker.Choice], refused: Set<String> = []) -> [Option] {
        guard let now = StreamFilter.fileGb(current) else { return [] }
        let langs = current.info.languages
        func sameLanguage(_ i: StreamInfo) -> Bool {
            (langs.isEmpty && (i.languages.isEmpty || i.languages.contains("en"))) ||
                langs.contains { i.languages.contains($0) } || (i.multiAudio && !langs.isEmpty)
        }
        var seen = Set<String>()
        var out: [Option] = []
        for c in ready where c.instant && !same(c.stream, current) && c.stream.headers == current.headers {
            let key = StreamPicker.sourceKey(c.stream)
            if refused.contains(key) { continue }
            guard let gb = StreamFilter.fileGb(c.stream), gb <= now * ratio, gb >= 0.2 else { continue }
            let id = c.stream.infoHash.map { "\($0.lowercased()):\(c.stream.fileIdx ?? -1)" } ?? (c.stream.url ?? key)
            guard seen.insert(id).inserted else { continue }
            out.append(Option(stream: c.stream, info: c.info, gb: gb, sameLanguage: sameLanguage(c.info)))
        }
        return Array(out.enumerated()
            .sorted { a, b in
                let x = (a.element.sameLanguage ? 0 : 1, -a.element.gb, a.offset), y = (b.element.sameLanguage ? 0 : 1, -b.element.gb, b.offset)
                return x < y
            }
            .map(\.element).prefix(maxOptions))
    }

    /// The ready, right-title candidates the picker would use, with no order or quality limits beyond the user's
    /// filters. Stricter than the source list: switching mid-film, a file must name the title itself, so an unnamed
    /// file or another film is never offered. 4K and REMUX are never lighter.
    static func ready(_ groups: [AddonStreams], match: StreamMatch.Expected, cached: Set<String>?, debridConnected: Bool,
                      torrentService: String?, prefs: StreamPicker.Prefs) -> [StreamPicker.Choice] {
        let all = StreamFilter.words(match.name)
        let title = all.filter { !titleStop.contains($0) }.isEmpty ? all : all.filter { !titleStop.contains($0) }
        func namesTitle(_ s: AddonStream) -> Bool {
            let w = Set(StreamFilter.words([s.name, s.description, s.filename].compactMap { $0 }.joined(separator: " ")))
            return !title.isEmpty && title.allSatisfy { w.contains($0) }
        }
        let right = StreamMatch.screen(groups, match).map { g -> AddonStreams in
            var c = g
            c.streams = g.streams.filter { StreamMatch.mismatch($0, match) == nil && namesTitle($0) }
            return c
        }
        var p = prefs
        p.allowRemux = false
        p.allow4K = false
        return StreamPicker.top(200, right, cached: cached, debridConnected: debridConnected, torrentService: torrentService, prefs: p)
    }

    static func same(_ a: AddonStream, _ b: AddonStream) -> Bool {
        if a.id == b.id { return true }
        if let h = a.infoHash, let k = b.infoHash, h.lowercased() == k.lowercased(), a.fileIdx == b.fileIdx { return true }
        if let u = a.url, u == b.url { return true }
        return StreamPicker.sourceKey(a) == StreamPicker.sourceKey(b)
    }

    /// Re-buffering often enough to offer a smaller file: `stalls` times (after the video had started, not after a seek)
    /// within `window` seconds. Once per file.
    struct StallCounter {
        let stalls: Int
        let window: TimeInterval
        private var times: [TimeInterval] = []
        private(set) var offered = false

        init(stalls: Int = 3, window: TimeInterval = 120) { self.stalls = stalls; self.window = window }

        /// Records a stall at `now` (seconds); true when enough have happened to offer (and it hasn't been shown yet).
        mutating func stall(_ now: TimeInterval) -> Bool {
            times.append(now)
            times.removeAll { now - $0 > window }
            return !offered && times.count >= stalls
        }
        /// The prompt was really shown: not again for this file.
        mutating func shown() { offered = true }
        mutating func reset() { times = []; offered = false }
    }
}

extension StartWatchdog {
    /// A clip instead of the film: some add-ons answer a link they can't serve with a few seconds of video saying so
    /// ("requested stream not found", "downloading…"). Under a minute, when a film or episode is expected (or its length
    /// isn't known), counts as a failed source (Android 2.13.2).
    static let placeholderMs: Int64 = 60_000

    static func isPlaceholder(durationMs: Int64, expectedMs: Int64) -> Bool {
        durationMs > 0 && durationMs < placeholderMs && (expectedMs <= 0 || expectedMs >= 5 * 60_000)
    }

    /// The line the next stream opens with after a clip.
    static func placeholderNote(addon: String, next: String) -> String {
        "\(addon) sent a short \"not available\" clip instead of the video · playing \(next)"
    }
}
