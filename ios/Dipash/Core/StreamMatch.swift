import Foundation

/// Spots streams an add-on sent that are probably another title (as Android's StreamMatch): add-ons match torrents by
/// name and sometimes accept a loose match (owner: "Werewolf by Night" and a 1977 Hulk TV film listed for The
/// Incredible Hulk, 2008; on Android 2.13.13 Sorcerer's Stone listed, and played, for Chamber of Secrets). Signs, from
/// the file name and description: a different IMDb id written in it; with a file name to judge by, for films a year
/// more than one off (years in the title itself don't count), a different part or sequel number (Part 1 for Part 2),
/// or, when the year isn't written exactly, a file title that lacks the title's distinguishing words and has other
/// title words instead (collections are left alone: the right film is chosen inside them); or none of the title's
/// words. One-tap Play, Prepare links and downloads never pick these; only files that just lack the title's words (a
/// foreign or alternate name) can still be picked when nothing else is. The source list puts them last, marked
/// "Probably another title".
enum StreamMatch {
    struct Expected: Equatable {
        var name: String
        var year: Int?
        var imdbId: String?
        var movie: Bool
    }

    private struct Verdict { let reason: String; let strong: Bool }

    private static let stop: Set<String> = ["the", "a", "an", "of", "and", "by", "in", "on", "to", "at", "for", "part", "de", "la", "le", "el"]
    private static let roman: Set<String> = ["ii", "iii", "iv", "vi", "vii", "viii", "ix"]
    private static let romanValue: [String: Int] = ["ii": 2, "iii": 3, "iv": 4, "v": 5, "vi": 6, "vii": 7, "viii": 8, "ix": 9, "x": 10]
    private static let yearPattern = "(?<![0-9])(19[2-9][0-9]|20[0-9][0-9])(?![0-9])"
    private static let filePattern = "\\.(mkv|mp4|avi|m4v|ts|webm|mov)\\b"
    /// A year range or "1-8" in a name: a collection.
    private static let rangePattern = "(?<![0-9])(?:(?:19|20)[0-9]{2}\\s*[-–]\\s*(?:19|20)?[0-9]{2}|[1-9]\\s*[-–]\\s*[1-9][0-9]?)(?![0-9])"
    private static let pack: Set<String> = ["collection", "complete", "pack", "saga", "trilogy", "duology", "quadrilogy", "pentalogy",
        "hexalogy", "anthology", "boxset", "box", "filmography", "franchise", "integrale", "movies", "films"]
    /// Where a release name's title ends: quality, source, codec and edition tags.
    private static let tags: Set<String> = ["480p", "576p", "720p", "1080p", "1080i", "2160p", "4k", "uhd", "hd", "fhd", "bluray", "blu",
        "bdrip", "brrip", "bdremux", "remux", "web", "webdl", "webrip", "hdrip", "dvdrip", "dvd", "hdtv", "hdr", "hdr10", "dv", "x264",
        "x265", "h264", "h265", "hevc", "avc", "xvid", "aac", "ac3", "eac3", "dts", "ddp", "dd", "atmos", "truehd", "amzn", "nf",
        "dsnp", "hmax", "atvp", "proper", "repack", "extended", "unrated", "remastered", "imax", "directors", "theatrical",
        "multi", "dual", "dubbed", "subbed", "msubs", "esubs", "10bit", "8bit", "mkv", "mp4", "avi"]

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

    private static func isYear(_ w: String) -> Bool { w.count == 4 && !matches(yearPattern, w).isEmpty }

    private static func significant(_ titleWords: [String]) -> [String] { titleWords.filter { !stop.contains($0) && ($0.count > 1 || Int($0) != nil) } }

    /// Part or sequel numbers: 1–12 and roman numerals, not years.
    private static func partNumbers(_ w: [String]) -> Set<Int> {
        Set(w.compactMap { x in Int(x).flatMap { (1...12).contains($0) ? $0 : nil } ?? romanValue[x] })
    }

    /// The file's own title: its words before the first year that isn't part of the title, or the first tag.
    private static func ownTitle(_ name: String, titleYears: Set<Int>) -> [String] {
        let w = words(name.replacingOccurrences(of: filePattern, with: " ", options: [.regularExpression, .caseInsensitive]))
        let end = w.firstIndex { x in
            tags.contains(x) || (isYear(x) && !titleYears.contains(Int(x) ?? 0)) || !matches("^s[0-9]{1,2}e[0-9]{1,3}$", x).isEmpty
        }
        return end.map { Array(w[..<$0]) } ?? w
    }

    private static func isPack(_ name: String, own: [String]) -> Bool { !matches(rangePattern, name).isEmpty || own.contains { pack.contains($0) } }

    /// The file name's line: the add-on's filename, else a description line naming a video file.
    private static func fileLine(_ s: AddonStream) -> String? {
        if let f = s.filename, !f.trimmingCharacters(in: .whitespaces).isEmpty { return f }
        return s.description?.split(separator: "\n").map(String.init).first { !matches(filePattern, $0, options: .caseInsensitive).isEmpty }
    }

    /// Why `s` is probably another title, or nil when it looks right (or can't be told).
    static func mismatch(_ s: AddonStream, _ e: Expected) -> String? { verdict(s, e)?.reason }

    /// Why a file inside a torrent (its path) is probably not this film, or nil. For the debrid services, which choose
    /// the file when the add-on didn't name one: a collection's other films are skipped.
    static func fileMismatch(_ path: String, _ e: Expected) -> String? {
        verdict(AddonStream(addonName: "", filename: (path as NSString).lastPathComponent), e)?.reason
    }

    private static func verdict(_ s: AddonStream, _ e: Expected) -> Verdict? {
        let text = [s.filename, s.description, s.name].compactMap { $0 }.joined(separator: " ")
        if text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return nil }
        let other = Set(matches("tt\\d{7,9}", text))
        if let id = e.imdbId, !other.isEmpty, !other.contains(id) { return Verdict(reason: "A different IMDb title", strong: true) }
        // The year and title checks need a file name; some add-ons only describe quality and size.
        let desc = s.description.flatMap { matches(filePattern, $0, options: .caseInsensitive).isEmpty ? nil : $0 }
        let fileText = [s.filename, desc].compactMap { $0 }.joined(separator: " ")
        if fileText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return nil }
        let titleWords = words(e.name)
        let titleYears = Set(titleWords.compactMap { Int($0) })
        let sig = significant(titleWords)
        var exactYear = false
        if e.movie, let year = e.year {
            let years = matches(yearPattern, fileText).compactMap { Int($0) }.filter { !titleYears.contains($0) }
            if let first = years.first, !years.contains(where: { abs($0 - year) <= 1 }) { return Verdict(reason: "From \(first), not \(year)", strong: true) }
            exactYear = years.contains(year)
        }
        if e.movie, let line = fileLine(s), !sig.isEmpty {
            let own = ownTitle(line, titleYears: titleYears)
            if !own.isEmpty, !isPack(line, own: own) {
                // "Deathly Hallows Part 1" for Part 2, "Toy Story 2" for Toy Story 3.
                let want = partNumbers(titleWords), got = partNumbers(own)
                if !want.isEmpty, !got.isEmpty, want.isDisjoint(with: got), let g = got.min(), let w = want.min() {
                    return Verdict(reason: "Another part (\(g), not \(w))", strong: true)
                }
                if !exactYear {
                    let ownSet = Set(own)
                    let missing = sig.filter { !ownSet.contains($0) }
                    let extra = own.filter { !stop.contains($0) && !titleWords.contains($0) && ($0.count > 1 || Int($0) != nil) }
                    // Only when some title words are there (a shared franchise name); with none, the weak check below
                    // applies, so a file under a foreign title can still play when nothing else does.
                    if !extra.isEmpty, missing.count < sig.count, missing.count >= 2 || (!missing.isEmpty && missing.count * 2 >= sig.count) {
                        return Verdict(reason: "Probably another film", strong: true)
                    }
                }
            }
        }
        if !sig.isEmpty {
            let have = Set(words(fileText))
            // Weak: the file may simply use another name (a foreign or alternate title).
            if !sig.contains(where: { have.contains($0) }) { return Verdict(reason: "The title doesn't match", strong: false) }
        }
        return nil
    }

    /// `groups` without the probable other titles. When nothing is left, streams that only lack the title's words are
    /// kept (files under another name); streams that are clearly another title never are, so one-tap Play opens the
    /// list instead of playing the wrong film.
    static func screen(_ groups: [AddonStreams], _ e: Expected) -> [AddonStreams] {
        let v = groups.map { g in g.streams.map { ($0, verdict($0, e)) } }
        let kept = groups.enumerated().map { i, g -> AddonStreams in var c = g; c.streams = v[i].filter { $0.1 == nil }.map { $0.0 }; return c }
        if kept.contains(where: { !$0.streams.isEmpty }) || groups.allSatisfy({ $0.streams.isEmpty }) { return kept }
        return groups.enumerated().map { i, g -> AddonStreams in var c = g; c.streams = v[i].filter { $0.1?.strong == false }.map { $0.0 }; return c }
    }

    /// Whether `screen` left nothing although add-ons did send streams: every one looked like another title.
    static func onlyOtherTitles(_ groups: [AddonStreams], _ e: Expected) -> Bool {
        groups.contains(where: { !$0.streams.isEmpty }) && screen(groups, e).allSatisfy { $0.streams.isEmpty }
    }
}
