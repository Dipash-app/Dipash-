import Foundation

/// What a badge describes; the list picks a colour per kind (Android `BadgeKind`).
enum BadgeKind: Hashable { case resolution, hdr, dolbyVision, codec, audio, source, service, size, sizeLarge, cached, warning, info, language }

struct Badge: Hashable { let text: String; let kind: BadgeKind }

/// Facts read from a stream's name, description and file name (add-ons put them there as free text).
/// Same rules as the Android app (StreamInfo.kt).
struct StreamInfo: Hashable {
    var resolution: String?
    var dolbyVision = false
    /// Blu-ray style dual-layer Dolby Vision (profile 7): plays as its HDR10 base layer on phones.
    var dvProfile7 = false
    /// Dolby Vision without an HDR10 fallback (profile 5): colours are wrong without a DV decoder.
    var dvOnly = false
    var hdr: String?
    var codec: String?
    var audio: [String] = []
    /// "5.1", "7.1"
    var channels: String?
    var source: String?
    /// The streaming service the release came from: "Netflix", "Prime Video"…
    var service: String?
    var size: String?
    /// Debrid tag in the name: "TB", "RD", ...
    var debrid: String?
    var cached = false
    var languages: [String] = []
    var multiAudio = false

    var sizeGb: Double? { StreamInfo.gigabytes(size) }
    var blockedOnRealDebrid: Bool { debrid == "RD" && StreamInfo.isWeb(source) }

    /// Short labels for the source list.
    var badges: [String] {
        var b: [String] = []
        if let r = resolution { b.append(r == "2160p" ? "4K" : r) }
        if let s = size { b.append(s) }
        if let s = source { b.append(s) }
        if dolbyVision { b.append("DV") }
        if let h = hdr { b.append(h) }
        if let c = codec { b.append(c) }
        b.append(contentsOf: audio)
        if let l = languageLabel { b.append(l) }
        return b
    }

    /// Coloured badges for the source list, in Android's order (StreamInfo.kt `badges`).
    func badgeList(dolbyVisionSupported: Bool) -> [Badge] {
        var b: [Badge] = []
        if let s = service { b.append(Badge(text: s, kind: .service)) }
        if let r = resolution { b.append(Badge(text: r == "2160p" ? "4K" : r, kind: .resolution)) }
        // Files over 10 GB are shown quieter (one-tap Play skips them).
        if let s = size { b.append(Badge(text: s, kind: (sizeGb ?? 0) > 10 ? .sizeLarge : .size)) }
        if let s = source { b.append(Badge(text: s, kind: .source)) }
        if dolbyVision { b.append(Badge(text: dvProfile7 ? "DV P7" : "Dolby Vision", kind: .dolbyVision)) }
        if let h = hdr { b.append(Badge(text: h, kind: .hdr)) }
        if let c = codec { b.append(Badge(text: c, kind: .codec)) }
        audio.forEach { b.append(Badge(text: $0, kind: .audio)) }
        if let c = channels { b.append(Badge(text: c, kind: .audio)) }
        if let l = languageLabel { b.append(Badge(text: l, kind: .language)) }
        if dvProfile7 { b.append(Badge(text: "Plays as HDR10", kind: .info)) }
        else if dvOnly && !dolbyVisionSupported { b.append(Badge(text: "DV only · colours may be off", kind: .warning)) }
        if source == "CAM" || source == "TS" { b.append(Badge(text: "Low quality", kind: .warning)) }
        if blockedOnRealDebrid { b.append(Badge(text: "Blocked on Real-Debrid", kind: .warning)) }
        return b
    }

    /// How well this stream matches the language preference (lower is better). Untagged releases count as English,
    /// as most are; a stream with several preferred languages ranks slightly higher (Android `languageRank`).
    func languageRank(_ preferred: [String]) -> Double {
        if preferred.isEmpty { return 0 }
        let langs = languages.isEmpty ? (multiAudio ? [] : ["en"]) : languages
        if langs.isEmpty { return 0.4 }
        let hits = preferred.indices.filter { langs.contains(preferred[$0]) }
        guard let first = hits.first else { return Double(preferred.count) }
        return Double(first) - 0.1 * Double(hits.count - 1)
    }

    var languageLabel: String? {
        let named = languages
        if named.isEmpty || named == ["en"] { return multiAudio ? "Multi audio" : nil }
        if named.count == 1 { return StreamInfo.languageNames[named[0]] ?? named[0].uppercased() }
        if named.count <= 3 { return named.map { String((StreamInfo.languageNames[$0] ?? $0).prefix(3)) }.joined(separator: " + ") }
        return "Multi audio"
    }

    static func isWeb(_ source: String?) -> Bool { source == "WEB-DL" || source == "WEBRip" || source == "WEB" }

    static func gigabytes(_ size: String?) -> Double? {
        guard let s = size, let m = firstMatch(#"([\d.]+)\s?(GB|MB)"#, s, caseInsensitive: false), m.count == 3, let n = Double(m[1]) else { return nil }
        return m[2] == "MB" ? n / 1024 : n
    }

    static func formatSize(_ bytes: Int64) -> String {
        let gb = Double(bytes) / 1_073_741_824
        return gb >= 1 ? String(format: "%.1f GB", gb) : String(format: "%.0f MB", Double(bytes) / 1_048_576)
    }

    static func debridName(_ tag: String?) -> String? {
        switch tag {
        case "RD": return "Real-Debrid"
        case "TB": return "TorBox"
        case "AD": return "AllDebrid"
        case "PM": return "Premiumize"
        case "DL": return "Debrid-Link"
        case "ED": return "EasyDebrid"
        case "OC": return "Offcloud"
        case "PKP": return "PikPak"
        default: return tag
        }
    }

    static let languageNames: [String: String] = [
        "en": "English", "hi": "Hindi", "ta": "Tamil", "te": "Telugu", "ml": "Malayalam", "kn": "Kannada", "bn": "Bengali",
        "mr": "Marathi", "pa": "Punjabi", "es": "Spanish", "fr": "French", "de": "German", "it": "Italian", "pt": "Portuguese",
        "ru": "Russian", "ja": "Japanese", "ko": "Korean", "zh": "Chinese", "ar": "Arabic", "tr": "Turkish",
    ]
    private static let languageOrder = ["en", "hi", "ta", "te", "ml", "kn", "bn", "mr", "pa", "es", "fr", "de", "it", "pt", "ru", "ja", "ko", "zh", "ar", "tr"]
    private static let languageTokens: [(String, String)] = [
        ("en", "english|eng|🇬🇧|🇺🇸"), ("hi", "hindi|hin|🇮🇳"), ("ta", "tamil|tam"), ("te", "telugu|tel"), ("ml", "malayalam"),
        ("kn", "kannada|kan"), ("bn", "bengali|bangla"), ("mr", "marathi"), ("pa", "punjabi"),
        ("es", "spanish|spa|español|espanol|latino|castellano|🇪🇸|🇲🇽"), ("fr", "french|fre|fra|truefrench|vff|vfi|🇫🇷"),
        ("de", "german|ger|deu|🇩🇪"), ("it", "italian|ita|🇮🇹"), ("pt", "portuguese|por|dublado|🇧🇷|🇵🇹"),
        ("ru", "russian|rus|🇷🇺"), ("ja", "japanese|jpn|🇯🇵"), ("ko", "korean|kor|🇰🇷"), ("zh", "chinese|chi|mandarin|cantonese|🇨🇳|🇭🇰"),
        ("ar", "arabic|ara"), ("tr", "turkish|tur"),
    ]

    private static let B = "(?<![a-z0-9])"
    private static let E = "(?![a-z0-9])"

    private static var cache: [String: NSRegularExpression] = [:]
    private static let lock = NSLock()

    private static func regex(_ p: String, _ ci: Bool) -> NSRegularExpression? {
        let key = (ci ? "i:" : "s:") + p
        lock.lock(); defer { lock.unlock() }
        if let r = cache[key] { return r }
        let r = try? NSRegularExpression(pattern: p, options: ci ? [.caseInsensitive] : [])
        cache[key] = r
        return r
    }

    static func has(_ text: String, _ pattern: String) -> Bool {
        guard let r = regex(pattern, true) else { return false }
        return r.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) != nil
    }

    /// Groups of the first match (0 is the whole match), or nil.
    static func firstMatch(_ pattern: String, _ text: String, caseInsensitive: Bool = true) -> [String]? {
        guard let r = regex(pattern, caseInsensitive), let m = r.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) else { return nil }
        return (0..<m.numberOfRanges).map { i in
            guard let rg = Range(m.range(at: i), in: text) else { return "" }
            return String(text[rg])
        }
    }

    /// `multi`: a MULTI release. With no language named, one flag is a guess at one of several (Android: a French
    /// MULTI file showed "German"), so it is left out and the release reads "Multi audio".
    static func detectLanguages(_ t: String, multi: Bool = false) -> [String] {
        var byWord = Set<String>(), byFlag = Set<String>()
        for (code, re) in languageTokens {
            let parts = re.split(separator: "|").map(String.init)
            let flags = parts.filter { $0.unicodeScalars.contains { $0.value > 0x2000 } }
            let words = parts.filter { w in !w.unicodeScalars.contains { $0.value > 0x2000 } }
            if !words.isEmpty && has(t, "\(B)(\(words.joined(separator: "|")))\(E)") { byWord.insert(code) }
            if flags.contains(where: { t.contains($0) }) { byFlag.insert(code) }
        }
        let onlyGuess = multi && byWord.isEmpty && byFlag.count < 2
        return languageTokens.map { $0.0 }.filter { byWord.contains($0) || (!onlyGuess && byFlag.contains($0)) }.sorted { (languageOrder.firstIndex(of: $0) ?? 99) < (languageOrder.firstIndex(of: $1) ?? 99) }
    }

    static func parse(name: String?, description: String?, filename: String? = nil, addonName: String? = nil, videoSize: Int64? = nil) -> StreamInfo {
        let t = [name, description, filename].compactMap { $0 }.joined(separator: " ")
        let n = name ?? ""
        var i = StreamInfo()
        if has(t, "\(B)(2160p|4k|uhd)\(E)") { i.resolution = "2160p" }
        else if has(t, "\(B)1440p\(E)") { i.resolution = "1440p" }
        else if has(t, "\(B)1080p\(E)") { i.resolution = "1080p" }
        else if has(t, "\(B)720p\(E)") { i.resolution = "720p" }
        else if has(t, "\(B)(480p|576p|sd)\(E)") { i.resolution = "480p" }

        let remux = has(t, "\(B)remux\(E)")
        let bluray = has(t, "\(B)(blu-?ray|bd-?rip|br-?rip|bdremux|uhd[ ._-]?bluray)\(E)")
        i.dolbyVision = has(t, "\(B)(dv|dovi|dolby[ ._-]?vision|dv[ ._-]?p[578])\(E)")
        let hdr10Named = has(t, #"(?<![a-z0-9])(hdr10\+|hdr10p|hdr10plus|hdr10\.plus|hdr10|hdr)(?![a-z0-9])"#)
        let hlgNamed = has(t, "\(B)hlg\(E)")
        // UHD Blu-ray remuxes with DV are dual-layer profile 7; DV with no HDR10 layer named is likely profile 5.
        let explicitP7 = has(t, "\(B)(dv[ ._-]?p7|p7|profile[ ._-]?7|fel|mel)\(E)")
        let explicitP5 = has(t, "\(B)(dv[ ._-]?p5|profile[ ._-]?5)\(E)")
        i.dvProfile7 = i.dolbyVision && (explicitP7 || (remux && bluray) || (remux && has(t, "\(B)uhd\(E)")))
        i.dvOnly = i.dolbyVision && !i.dvProfile7 && (explicitP5 || (!hdr10Named && !hlgNamed && !remux))
        let hdr10plus = has(t, #"(?<![a-z0-9])(hdr10\+|hdr10p|hdr10plus|hdr10\.plus)(?![a-z0-9])"#)
        if hdr10plus { i.hdr = "HDR10+" }
        else if has(t, "\(B)hlg\(E)") { i.hdr = "HLG" }
        else if has(t, "\(B)(hdr10|hdr)\(E)") { i.hdr = "HDR10" }

        if has(t, "\(B)(hevc|h[ ._]?265|x265)\(E)") { i.codec = "HEVC" }
        else if has(t, "\(B)av1\(E)") { i.codec = "AV1" }
        else if has(t, "\(B)(avc|h[ ._]?264|x264)\(E)") { i.codec = "AVC" }
        else if has(t, "\(B)vp9\(E)") { i.codec = "VP9" }

        if has(t, "\(B)atmos\(E)") { i.audio.append("Atmos") }
        if has(t, "\(B)truehd\(E)") { i.audio.append("TrueHD") }
        else if has(t, "\(B)(dts[ ._-]?hd[ ._-]?ma|dts[ ._-]?x|dts[ ._-]?hd)\(E)") { i.audio.append("DTS-HD") }
        else if has(t, "\(B)dts\(E)") { i.audio.append("DTS") }
        else if has(t, #"(?<![a-z0-9])(ddp|dd\+|e-?ac-?3|dolby digital plus)"#) { i.audio.append("DD+") }
        else if has(t, "\(B)(dd|ac-?3|dolby digital)\(E)") { i.audio.append("DD") }
        else if has(t, "\(B)aac\(E)") { i.audio.append("AAC") }
        else if has(t, "\(B)flac\(E)") { i.audio.append("FLAC") }
        else if has(t, "\(B)opus\(E)") { i.audio.append("Opus") }
        let spaced = t.replacingOccurrences(of: "DDP", with: "DDP ")
        if let m = firstMatch(#"(?<![0-9])([257])[ ._]([01])(?![0-9])(?!\s?(?:GB|MB|GiB|MiB))"#, spaced) { i.channels = "\(m[1]).\(m[2])" }

        if remux { i.source = "REMUX" }
        else if bluray { i.source = "BluRay" }
        else if has(t, "\(B)(web-?dl|webdl)\(E)") { i.source = "WEB-DL" }
        else if has(t, "\(B)(web-?rip|webrip)\(E)") { i.source = "WEBRip" }
        else if has(t, "\(B)web\(E)") { i.source = "WEB" }
        else if has(t, "\(B)hdtv\(E)") { i.source = "HDTV" }
        else if has(t, "\(B)(cam|camrip|hdcam)\(E)") { i.source = "CAM" }
        else if has(t, "\(B)(telesync|hdts)\(E)") { i.source = "TS" }

        if has(t, "\(B)(nf|netflix)\(E)") { i.service = "Netflix" }
        else if has(t, "\(B)(amzn|amazon)\(E)") { i.service = "Prime Video" }
        else if has(t, #"(?<![a-z0-9])(dsnp|disney\+?)(?![a-z0-9])"#) { i.service = "Disney+" }
        else if has(t, "\(B)(atvp|aptv)\(E)") { i.service = "Apple TV+" }
        else if has(t, "\(B)hmax\(E)") { i.service = "Max" }
        else if has(t, "\(B)hulu\(E)") { i.service = "Hulu" }
        else if has(t, "\(B)(pcok|peacock)\(E)") { i.service = "Peacock" }
        else if has(t, #"(?<![a-z0-9])(pmtp|paramount\+?)(?![a-z0-9])"#) { i.service = "Paramount+" }
        else if has(t, "\(B)(jiocinema|jiohotstar|hotstar)\(E)") { i.service = "JioHotstar" }

        if let v = videoSize { i.size = formatSize(v) }
        else if let m = firstMatch(#"(\d+(?:[.,]\d+)?)\s?(GB|MB|GiB|MiB)"#, t) {
            i.size = "\(m[1].replacingOccurrences(of: ",", with: ".")) \(m[2].uppercased().replacingOccurrences(of: "I", with: ""))"
        }

        let tag = firstMatch(#"\[(RD|TB|AD|PM|DL|ED|OC|PKP)\s*([+⚡]?)"#, n)
        if let tag = tag { i.debrid = tag[1].uppercased() }
        else if let m = firstMatch(#"(?<![a-z0-9])(RD|TB|AD|PM)(?![a-z0-9])\s*(instant|cached|\+|⚡)"#, n) { i.debrid = m[1].uppercased() }
        else if has("\(n) \(addonName ?? "")", "torbox") { i.debrid = "TB" }
        else if has("\(n) \(addonName ?? "")", "real[ ._-]?debrid") { i.debrid = "RD" }
        // "uncached" and "not cached" say the opposite of "cached" (Android 2.13.2).
        i.cached = i.debrid != nil && ((tag.map { $0.count > 2 && !$0[2].isEmpty } ?? false) || has(n, "(⚡|instant|(?<!un)(?<!not )cached)"))

        i.languages = detectLanguages(t, multi: has(t, "\(B)(multi|dual[ ._-]?audio|multi[ ._-]?audio)\(E)"))
        i.multiAudio = has(t, "\(B)(multi|dual[ ._-]?audio|multi[ ._-]?audio)\(E)")
        return i
    }
}
