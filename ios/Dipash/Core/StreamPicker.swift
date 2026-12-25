import Foundation

/// One-tap Play. The default order (same as Android):
/// 1. TorBox 1080p ≤ 10 GB, 2. TorBox 720p, 3. Real-Debrid 1080p ≤ 10 GB (not WEB), 4. Real-Debrid 720p, then others.
/// Never over 10 GB, CAM/TS, YouTube or web links; REMUX, 4K and WEB on Real-Debrid only if the owner allows them
/// (Settings → One-tap Play), where the order can also be changed. When nothing fits, the source list opens.
enum StreamPicker {
    struct Choice { let stream: AddonStream; let info: StreamInfo; let instant: Bool }

    static let maxGb = 10.0

    static func service(_ s: AddonStream, _ info: StreamInfo, torrentService: String?) -> String? {
        info.debrid ?? (s.infoHash != nil ? torrentService : nil)
    }

    /// One step of the one-tap order: a service ("TB", "RD", "AD", "PM" or "ANY") at a quality ("1080p", "720p", "2160p").
    struct Step: Hashable {
        let service: String
        let quality: String
        var code: String { "\(service):\(quality)" }
        init(_ service: String, _ quality: String) { self.service = service; self.quality = quality }
        init?(code: String) {
            let p = code.split(separator: ":").map(String.init)
            guard p.count == 2, Step.services.contains(p[0]), Step.qualities.contains(p[1]) else { return nil }
            self.init(p[0], p[1])
        }
        static let services = ["TB", "RD", "AD", "PM", "ANY"]
        static let qualities = ["1080p", "720p", "2160p"]
        static func serviceName(_ s: String) -> String {
            switch s { case "TB": return "TorBox"; case "RD": return "Real-Debrid"; case "AD": return "AllDebrid"; case "PM": return "Premiumize"; default: return "Any source" }
        }
        static func qualityName(_ q: String) -> String { q == "2160p" ? "4K" : q }
        var label: String { "\(Step.serviceName(service)) \(Step.qualityName(quality))" }
    }

    /// The owner's order: TorBox 1080p, TorBox 720p, Real-Debrid 1080p, Real-Debrid 720p.
    static let defaultOrder = [Step("TB", "1080p"), Step("TB", "720p"), Step("RD", "1080p"), Step("RD", "720p")]

    /// Reads a saved order, dropping unknown or repeated steps; an empty result means the default order.
    static func order(from codes: [String]) -> [Step] {
        var seen = Set<Step>()
        let steps = codes.compactMap(Step.init(code:)).filter { seen.insert($0).inserted }
        return steps.isEmpty ? defaultOrder : steps
    }

    /// Lower is better; nil means one-tap must not pick it.
    /// The first step that matches gives the rank; anything else that passes the rules comes after every step.
    static func rank(_ info: StreamInfo, service: String?, maxGb: Double = StreamPicker.maxGb, prefs: Prefs = Prefs(), ignoreLimits: Bool = false) -> Int? {
        rank(info, service: service, maxGb: maxGb, prefs: prefs, ignoreLimits: ignoreLimits, gb: info.sizeGb)
    }

    /// `gb`: the file's size as one-tap counts it (nil: unknown, e.g. a season pack's size over the limit).
    static func rank(_ info: StreamInfo, service: String?, maxGb: Double = StreamPicker.maxGb, prefs: Prefs = Prefs(), ignoreLimits: Bool = false, gb: Double?) -> Int? {
        if info.source == "REMUX" && !prefs.allowRemux && !ignoreLimits { return nil }
        if let gb, gb > min(maxGb, StreamPicker.maxGb), !ignoreLimits { return nil }
        let res: Int
        switch info.resolution {
        case "1080p": res = 0
        case "720p": res = 1
        case "2160p" where prefs.allow4K || ignoreLimits: res = 2
        default: return nil
        }
        // Real-Debrid refuses many WEB releases: skipped there unless the owner allows them.
        if service == "RD" && StreamInfo.isWeb(info.source) && !prefs.webOnRealDebrid { return nil }
        let quality = info.resolution ?? ""
        if let i = prefs.order.firstIndex(where: { $0.quality == quality && ($0.service == "ANY" || $0.service == service) }) { return i }
        return prefs.order.count + res
    }

    private struct Candidate { let choice: Choice; let englishOk: Bool; let rank: Int; let sizeKnown: Bool; let index: Int; let same: Bool; var prefer = 0; var packSize = false }

    /// The user's settings for one-tap: size limit and language order.
    struct Prefs {
        var maxGb = StreamPicker.maxGb
        var languages = ["en"]
        var order = StreamPicker.defaultOrder
        var allowRemux = false
        var allow4K = false
        var webOnRealDebrid = false
        /// Stream filters (Settings → Streaming); words match the release text without `title`'s own words.
        var filter = StreamFilter()
        var title: String? = nil
    }

    private static func candidates(_ groups: [AddonStreams], cached: Set<String>?, debridConnected: Bool, torrentService: String?, prefs: Prefs, like: BingeMatch.Like?) -> [Candidate] {
        var out: [Candidate] = []
        // An add-on that marks its ready links (⚡, +) leaves unmarked ones not ready: those would play the add-on's
        // "not found" or "downloading" clip instead of the film (Android 2.13.2).
        let flat: [(AddonStream, Bool)] = groups.flatMap { g -> [(AddonStream, Bool)] in
            let marks = g.streams.contains { $0.url != nil && $0.info.cached }
            return g.streams.map { ($0, marks) }
        }
        let preferring = prefs.filter.preferCount > 0
        for (index, pair) in flat.enumerated() {
            let (s, marksReady) = pair
            if s.isAction || s.ytId != nil || s.externalUrl != nil { continue }
            let info = s.info
            if info.source == "CAM" || info.source == "TS" { continue }
            // Dolby Vision-only files show wrong colours in VLC, which has no Dolby Vision decoder.
            if info.dvOnly { continue }
            if prefs.filter.hides(s, title: prefs.title) != nil { continue }
            // A season pack's size over 10 GB may be the whole pack's, not the episode's: then the size counts as unknown,
            // so the limit doesn't skip the episode, but it comes after files known to be within it and is never taken
            // at once. A pack-listed size within 10 GB is an upper bound, so the file is within it too.
            let packSize = StreamFilter.over(s, StreamPicker.maxGb) == nil && info.size != nil
            let gb: Double? = packSize ? nil : (s.videoSize.map { Double($0) / 1_073_741_824 } ?? info.sizeGb)
            guard let r = rank(info, service: service(s, info, torrentService: torrentService), maxGb: prefs.maxGb, prefs: prefs, gb: gb) else { continue }
            let instant: Bool
            if s.url != nil { instant = info.debrid == nil || info.cached || (!hasUncachedHint(s) && !marksReady) }
            else if let h = s.infoHash, debridConnected { instant = cached?.contains(h) == true }
            else { continue }
            let unknown = s.url == nil && cached == nil && debridConnected
            if !instant && !unknown { continue }
            let prefer = prefs.filter.preferRank(s, title: prefs.title)
            // A stream with a word the user put first (Hindi) needn't be in the audio language as well.
            let englishOk = info.languages.isEmpty || info.multiAudio || prefs.languages.contains { !$0.isEmpty && info.languages.contains($0) }
                || (preferring && prefer < prefs.filter.preferCount)
            out.append(Candidate(choice: Choice(stream: s, info: info, instant: instant), englishOk: englishOk, rank: r, sizeKnown: gb != nil, index: index,
                                 same: BingeMatch.same(s, like), prefer: prefer, packSize: packSize))
        }
        return out
    }

    /// Taken at once: the first step of the order (TorBox 1080p by default), ready now, English. `like`: the
    /// release of the show's last episode (`BingeMatch`); among equals, the same release comes first.
    static func ideal(_ groups: [AddonStreams], cached: Set<String>?, debridConnected: Bool, torrentService: String? = nil, prefs: Prefs = Prefs(), like: BingeMatch.Like? = nil) -> Choice? {
        candidates(groups, cached: cached, debridConnected: debridConnected, torrentService: torrentService, prefs: prefs, like: like)
            .filter { $0.choice.instant && $0.rank == 0 && $0.englishOk && $0.prefer == 0 && !$0.packSize }
            .min { ($0.same ? 0 : 1, $0.sizeKnown ? 0 : 1, $0.index) < ($1.same ? 0 : 1, $1.sizeKnown ? 0 : 1, $1.index) }?.choice
    }

    /// One-tap order (Android's BEST_ORDER): ready first, words put first, English first, a pack-listed size over the
    /// limit after the rest, the order's step, the same release as last episode, known size, add-on order.
    private static func before(_ a: Candidate, _ b: Candidate) -> Bool {
        let x = (a.choice.instant ? 0 : 1, a.prefer, a.englishOk ? 0 : 1, a.packSize ? 1 : 0, a.rank)
        let y = (b.choice.instant ? 0 : 1, b.prefer, b.englishOk ? 0 : 1, b.packSize ? 1 : 0, b.rank)
        if x != y { return x < y }
        let x2 = (a.same ? 0 : 1, a.sizeKnown ? 0 : 1, a.index), y2 = (b.same ? 0 : 1, b.sizeKnown ? 0 : 1, b.index)
        return x2 < y2
    }

    /// The first [n] choices in the order `best` uses (for preparing links ahead).
    static func top(_ n: Int, _ groups: [AddonStreams], cached: Set<String>?, debridConnected: Bool, torrentService: String? = nil, prefs: Prefs = Prefs(), like: BingeMatch.Like? = nil) -> [Choice] {
        candidates(groups, cached: cached, debridConnected: debridConnected, torrentService: torrentService, prefs: prefs, like: like)
            .sorted(by: before).prefix(max(0, n)).map(\.choice)
    }

    /// Best of what has arrived: ready first, English first, then the order above, known size, add-on order.
    static func best(_ groups: [AddonStreams], cached: Set<String>?, debridConnected: Bool, torrentService: String? = nil, prefs: Prefs = Prefs(), like: BingeMatch.Like? = nil) -> Choice? {
        candidates(groups, cached: cached, debridConnected: debridConnected, torrentService: torrentService, prefs: prefs, like: like)
            .min(by: before)?.choice
    }

    private static func hasUncachedHint(_ s: AddonStream) -> Bool {
        let t = "\(s.name ?? "") \(s.description ?? "")".lowercased()
        if t.contains("uncached") || t.contains("not cached") || t.contains("⏳") || t.contains("⬇") { return true }
        return t.contains("download") && !t.contains("⚡") && !t.contains("instant") && !t.contains("cached")
    }

    /// The same source across two answers from an add-on, whose links may change (AIOStreams gives a new one each time).
    static func sourceKey(_ s: AddonStream) -> String {
        if let h = s.infoHash { return "h:\(h.lowercased()):\(s.fileIdx ?? -1)" }
        return "t:\(s.addonName)|\(s.name ?? "")|\(s.description ?? "")|\(s.filename ?? "")"
    }

    /// "1080p · BluRay · 4.2 GB · TorBox"
    static func describe(_ info: StreamInfo, addonName: String) -> String {
        [info.resolution.map { $0 == "2160p" ? "4K" : $0 }, info.source, info.size, StreamInfo.debridName(info.debrid) ?? addonName]
            .compactMap { $0 }.joined(separator: " · ")
    }
}
