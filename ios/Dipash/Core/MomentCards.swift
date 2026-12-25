import Foundation

/// What a moment card shows (Android's MomentCardData). Only words the user chose to share: the line is left out when
/// they say so, or when Safe Story Mode starts it off. No link, file or release name, add-on or account is ever on a card.
struct MomentCardData: Hashable {
    var title: String
    var year: String?
    var episode: String?
    var time: String
    var line: String?
    var note: String?
}

/// Moment cards (Android 2.13.15, Memories 2): what goes on one. The picture itself is drawn by the iPhone's sheet.
enum MomentCards {
    /// The two shapes: tall (9:16) for stories, square for chats and feeds. Points of the card as drawn; the shared
    /// file is 1080 px wide (1080 × 1920 or 1080 × 1080).
    enum Shape: String, CaseIterable, Identifiable {
        case tall = "Tall", square = "Square"
        var id: String { rawValue }
        var width: Double { 360 }
        var height: Double { self == .tall ? 640 : 360 }
        var pixels: (Int, Int) { self == .tall ? (1080, 1920) : (1080, 1080) }
    }

    /// The file's fixed name, so an old card is replaced, never piled up.
    static let fileName = "moment-card.png"

    /// Safe Story Mode on: an episode's card names only "S1 E10", and its words start switched off.
    static func wordsByDefault(_ m: Moment, safeStory: Bool) -> Bool { !(safeStory && m.episode != nil) }

    private static let videoExt = "\\.(mkv|mp4|m4v|avi|mov|webm|ts|m2ts|wmv|flv|mpg|mpeg)$"
    private static let yearWord = "^\\(?((19|20)[0-9]{2})\\)?$"
    private static let tagWord = "^([0-9]{3,4}p|4k|uhd|hdr[0-9]*|dv|web|web-?dl|webrip|blu-?ray|bdrip|brrip|hdtv|dvdrip|remux|x26[45]|h26[45]|hevc|avc|aac[0-9]*|ddp?[0-9]*|dts.*|atmos|10bit|8bit|proper|repack|extended|unrated|imax|s[0-9]{1,2}e[0-9]{1,3}|s[0-9]{1,2}|e[0-9]{1,3})$"

    /// A readable name from a file or link name: no folders, extension, dots, brackets or release tags, and the year
    /// taken out ("Some.Film.2023.2160p.WEB-DL.mkv" → "Some Film", "2023"). For the user's own files and links.
    static func readable(_ raw: String) -> (String, String?) {
        var base = String(raw.split(separator: "/", omittingEmptySubsequences: false).last ?? "")
        base = String(base.split(separator: "\\", omittingEmptySubsequences: false).last ?? "")
        base = base.replacingOccurrences(of: videoExt, with: "", options: [.regularExpression, .caseInsensitive])
        base = base.replacingOccurrences(of: "\\[[^\\]]*\\]", with: " ", options: .regularExpression)
        let words = base.split(whereSeparator: { $0 == "." || $0 == "_" || $0.isWhitespace }).map(String.init)
        var out: [String] = []
        var year: String?
        for (i, w) in words.enumerated() {
            if i > 0, let r = w.range(of: yearWord, options: .regularExpression) {
                year = String(w[r].filter(\.isNumber))
                break
            }
            if i > 0, w.range(of: tagWord, options: [.regularExpression, .caseInsensitive]) != nil { break }
            out.append(w.trimmingCharacters(in: CharacterSet(charactersIn: "()-")))
        }
        let name = out.joined(separator: " ").trimmingCharacters(in: .whitespaces)
        return (String((name.isEmpty ? "A moment" : name).prefix(120)), year)
    }

    static func data(_ m: Moment, safeStory: Bool, withWords: Bool, knownYear: String? = nil) -> MomentCardData {
        let ep = m.episode.map { "S\($0.0) E\($0.1)" }
        let epName: String? = {
            guard let line = m.episodeLine, let r = line.range(of: " · ") else { return nil }
            let n = String(line[r.upperBound...]).trimmingCharacters(in: .whitespaces)
            return n.isEmpty ? nil : n
        }()
        let (title, fileYear) = m.imdbId == nil ? readable(m.displayName) : (String(m.displayName.prefix(120)), nil)
        func nonBlank(_ s: String?) -> String? { s.flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 } }
        return MomentCardData(
            title: title,
            year: nonBlank(m.year) ?? nonBlank(knownYear) ?? fileYear,
            episode: ep.map { e in !safeStory && epName != nil ? "\(e) · \(epName!.prefix(80))" : e },
            time: Moment.clock(m.positionMs),
            line: withWords ? nonBlank(m.line).map { String($0.prefix(140)) } : nil,
            note: withWords ? nonBlank(m.note) : nil)
    }

    /// The line under the title: "2014 · S1 E2 · at 1:42:10" (the time only when the card has a picture).
    static func detail(_ d: MomentCardData, hasPicture: Bool) -> String {
        [d.year, d.episode, hasPicture ? "at \(d.time)" : nil].compactMap { $0 }.joined(separator: " · ")
    }
}

/// A saved moment plays again in the same file (Android's MomentFile): its release name, and whether a stream an add-on
/// lists now is that file (the same name ignoring case and punctuation, at least 8 letters or digits long).
enum MomentFile {
    static func release(_ s: AddonStream) -> String? {
        if let f = s.filename, !f.isEmpty { return f }
        return s.description?.split(separator: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.first { !$0.isEmpty }
    }

    private static func norm(_ t: String) -> String {
        t.lowercased().split(whereSeparator: { !(($0 >= "a" && $0 <= "z") || ($0 >= "0" && $0 <= "9")) }).joined(separator: " ")
    }

    static func same(_ s: AddonStream, _ saved: String) -> Bool {
        guard let r = release(s) else { return false }
        let n = norm(saved)
        return n.count >= 8 && norm(r) == n
    }

    /// The first stream that is the saved file, if any add-on lists it.
    static func find(_ groups: [AddonStreams], _ saved: String) -> AddonStream? {
        for g in groups { if let s = g.streams.first(where: { same($0, saved) }) { return s } }
        return nil
    }
}
