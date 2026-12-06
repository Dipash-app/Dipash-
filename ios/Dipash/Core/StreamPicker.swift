import Foundation

/// One-tap Play, the user's rule (same as Android):
/// 1. TorBox 1080p ≤ 10 GB, 2. TorBox 720p, 3. Real-Debrid 1080p ≤ 10 GB (not WEB), 4. Real-Debrid 720p, then others.
/// Never REMUX, over 10 GB, 4K, CAM/TS, YouTube or web links. When nothing fits, the source list opens.
enum StreamPicker {
    struct Choice { let stream: AddonStream; let info: StreamInfo; let instant: Bool }

    static let maxGb = 10.0

    static func service(_ s: AddonStream, _ info: StreamInfo, torrentService: String?) -> String? {
        info.debrid ?? (s.infoHash != nil ? torrentService : nil)
    }

    /// Lower is better; nil means one-tap must not pick it.
    static func rank(_ info: StreamInfo, service: String?, maxGb: Double = StreamPicker.maxGb) -> Int? {
        if info.source == "REMUX" { return nil }
        if let gb = info.sizeGb, gb > min(maxGb, StreamPicker.maxGb) { return nil }
        let res: Int
        switch info.resolution { case "1080p": res = 0; case "720p": res = 1; default: return nil }
        switch service {
        case "TB": return res
        case "RD": return StreamInfo.isWeb(info.source) ? nil : 2 + res
        default: return 4 + res
        }
    }

    private struct Candidate { let choice: Choice; let englishOk: Bool; let rank: Int; let sizeKnown: Bool; let index: Int }

    /// The user's settings for one-tap: size limit and language order.
    struct Prefs { var maxGb = StreamPicker.maxGb; var languages = ["en"] }

    private static func candidates(_ groups: [AddonStreams], cached: Set<String>?, debridConnected: Bool, torrentService: String?, prefs: Prefs) -> [Candidate] {
        var out: [Candidate] = []
        for (index, s) in groups.flatMap({ $0.streams }).enumerated() {
            if s.isAction || s.ytId != nil || s.externalUrl != nil { continue }
            let info = s.info
            if info.source == "CAM" || info.source == "TS" { continue }
            guard let r = rank(info, service: service(s, info, torrentService: torrentService), maxGb: prefs.maxGb) else { continue }
            let instant: Bool
            if s.url != nil { instant = info.debrid == nil || info.cached || !hasUncachedHint(s) }
            else if let h = s.infoHash, debridConnected { instant = cached?.contains(h) == true }
            else { continue }
            let unknown = s.url == nil && cached == nil && debridConnected
            if !instant && !unknown { continue }
            let englishOk = info.languages.isEmpty || info.multiAudio || prefs.languages.contains { !$0.isEmpty && info.languages.contains($0) }
            out.append(Candidate(choice: Choice(stream: s, info: info, instant: instant), englishOk: englishOk, rank: r, sizeKnown: info.size != nil, index: index))
        }
        return out
    }

    /// Taken at once: TorBox, 1080p, ≤ 10 GB, ready now, English.
    static func ideal(_ groups: [AddonStreams], cached: Set<String>?, debridConnected: Bool, torrentService: String? = nil, prefs: Prefs = Prefs()) -> Choice? {
        candidates(groups, cached: cached, debridConnected: debridConnected, torrentService: torrentService, prefs: prefs)
            .filter { $0.choice.instant && $0.rank == 0 && $0.englishOk }
            .min { ($0.sizeKnown ? 0 : 1, $0.index) < ($1.sizeKnown ? 0 : 1, $1.index) }?.choice
    }

    /// Best of what has arrived: ready first, English first, then the order above, known size, add-on order.
    static func best(_ groups: [AddonStreams], cached: Set<String>?, debridConnected: Bool, torrentService: String? = nil, prefs: Prefs = Prefs()) -> Choice? {
        candidates(groups, cached: cached, debridConnected: debridConnected, torrentService: torrentService, prefs: prefs).min { a, b in
            (a.choice.instant ? 0 : 1, a.englishOk ? 0 : 1, a.rank, a.sizeKnown ? 0 : 1, a.index) <
            (b.choice.instant ? 0 : 1, b.englishOk ? 0 : 1, b.rank, b.sizeKnown ? 0 : 1, b.index)
        }?.choice
    }

    private static func hasUncachedHint(_ s: AddonStream) -> Bool {
        let t = "\(s.name ?? "") \(s.description ?? "")".lowercased()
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
