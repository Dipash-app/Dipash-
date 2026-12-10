import Foundation

/// Spots streams an add-on sent that are probably another title (as Android's StreamMatch): add-ons match torrents by
/// name and sometimes accept a loose match (owner: "Werewolf by Night" and a 1977 Hulk TV film listed for The
/// Incredible Hulk, 2008). Signs, from the file name and description: a different IMDb id written in it; with a file
/// name to judge by, for films a year more than one off (years in the title itself don't count), or none of the
/// title's words. One-tap Play and Prepare links never pick these (unless every stream looks like that), and the
/// source list puts them last, marked "Probably another title".
enum StreamMatch {
    struct Expected: Equatable {
        var name: String
        var year: Int?
        var imdbId: String?
        var movie: Bool
    }

    private static let roman: Set<String> = ["ii", "iii", "iv", "vi", "vii", "viii", "ix"]
    private static let stop: Set<String> = ["the", "a", "an", "of", "and", "by", "in", "on", "to", "at", "for", "part", "de", "la", "le", "el"]

    static func expected(title: Title, episode: Bool) -> Expected {
        Expected(name: title.name, year: title.year.flatMap { Int($0.prefix(4)) },
                 imdbId: title.id.hasPrefix("tt") ? String(title.id.split(separator: ":").first ?? "") : nil, movie: !episode)
    }

    static func words(_ s: String) -> [String] {
        let folded = s.replacingOccurrences(of: "&", with: " and ").folding(options: [.diacriticInsensitive, .caseInsensitive], locale: nil).lowercased()
        return folded.split(whereSeparator: { !(($0 >= "a" && $0 <= "z") || ($0 >= "0" && $0 <= "9")) }).map(String.init)
    }

    private static func matches(_ pattern: String, _ s: String, options: NSRegularExpression.Options = []) -> [String] {
        guard let re = try? NSRegularExpression(pattern: pattern, options: options) else { return [] }
        let ns = s as NSString
        return re.matches(in: s, range: NSRange(location: 0, length: ns.length)).map { ns.substring(with: $0.range) }
    }

    /// Why `s` is probably another title, or nil when it looks right (or can't be told).
    static func mismatch(_ s: AddonStream, _ e: Expected) -> String? {
        let text = [s.filename, s.description, s.name].compactMap { $0 }.joined(separator: " ")
        if text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return nil }
        let other = Set(matches("tt\\d{7,9}", text))
        if let id = e.imdbId, !other.isEmpty, !other.contains(id) { return "A different IMDb title" }
        // The year and title checks need a file name; some add-ons only describe quality and size.
        let desc = s.description.flatMap { matches("\\.(mkv|mp4|avi|m4v|ts|webm|mov)\\b", $0, options: .caseInsensitive).isEmpty ? nil : $0 }
        let fileText = [s.filename, desc].compactMap { $0 }.joined(separator: " ")
        if fileText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return nil }
        let titleWords = words(e.name)
        if e.movie, let year = e.year {
            let inTitle = Set(titleWords.compactMap { Int($0) })
            let years = matches("(?<![0-9])(19[2-9][0-9]|20[0-9][0-9])(?![0-9])", fileText).compactMap { Int($0) }.filter { !inTitle.contains($0) }
            if let first = years.first, !years.contains(where: { abs($0 - year) <= 1 }) { return "From \(first), not \(year)" }
        }
        if e.movie, !titleWords.isEmpty, !titleWords.contains(where: { Int($0) != nil || roman.contains($0) }) {
            // A sequel whose name starts with the film's: "Insidious Chapter 2" or "Insidious 2" listed for Insidious (2010).
            let fw = words(s.filename.flatMap { $0.isEmpty ? nil : $0 } ?? fileText)
            if fw.count > titleWords.count, Array(fw.prefix(titleWords.count)) == titleWords {
                let next = fw[titleWords.count]
                if let n = Int(next), (2...12).contains(n) { return "Probably a sequel" }
                if roman.contains(next) || next == "chapter" { return "Probably a sequel" }
            }
        }
        let significant = titleWords.filter { !stop.contains($0) && ($0.count > 1 || Int($0) != nil) }
        if !significant.isEmpty {
            let have = Set(words(fileText))
            if !significant.contains(where: { have.contains($0) }) { return "The title doesn't match" }
        }
        return nil
    }

    /// `groups` without the probable other titles, unless that would leave nothing.
    static func screen(_ groups: [AddonStreams], _ e: Expected) -> [AddonStreams] {
        let kept = groups.map { g -> AddonStreams in var c = g; c.streams = g.streams.filter { mismatch($0, e) == nil }; return c }
        return kept.contains(where: { !$0.streams.isEmpty }) || groups.allSatisfy({ $0.streams.isEmpty }) ? kept : groups
    }
}

/// A saved moment's file: finding it again among an add-on's streams, and spotting another cut by its length.
enum MomentFile {
    private static func norm(_ t: String) -> String { StreamMatch.words(t).joined(separator: " ") }
    /// The release name a stream is known by: its file name, else the first line of its description.
    static func release(_ s: AddonStream) -> String? {
        if let f = s.filename, !f.isEmpty { return f }
        return s.description?.split(separator: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.first(where: { !$0.isEmpty })
    }
    static func same(_ s: AddonStream, _ saved: String) -> Bool {
        guard let r = release(s) else { return false }
        let n = norm(saved)
        return n.count >= 8 && norm(r) == n
    }
    /// Minutes of difference when over 3 minutes and 4% of the length, else nil (the same video, or unknown).
    static func differenceMinutes(expectedMs: Int64, actualMs: Int64) -> Int64? {
        guard expectedMs > 0, actualMs > 0 else { return nil }
        let diff = abs(expectedMs - actualMs)
        return diff > 180_000 && Double(diff) > Double(expectedMs) * 0.04 ? (diff + 30_000) / 60_000 : nil
    }
}
