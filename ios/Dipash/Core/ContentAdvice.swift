import Foundation

/// The rating board's content warnings as short lines for the start of a video: "Violence · Strong",
/// "Language · Mild", "Frightening". A level is shown only when the board's own words carry one; none is ever
/// made up. Free data only: the descriptors TMDB passes on from each country's board (the same rules as Android's
/// ContentAdvice.kt).
enum ContentAdvice {
    struct Item: Equatable { var category: String; var level: String? }

    /// Longest first, so "very strong" isn't read as "strong".
    private static let levels: [(String, String)] = [
        ("very strong", "Very strong"), ("extreme", "Extreme"), ("graphic", "Graphic"), ("intense", "Intense"),
        ("strong", "Strong"), ("moderate", "Moderate"), ("mild", "Mild"),
    ]
    private static let rank = ["Mild", "Moderate", "Strong", "Intense", "Very strong", "Graphic", "Extreme"]

    private static let categories: [([String], String)] = [
        (["bad language", "language", "profanity", "swearing", "swear", "coarse", "linguagem", "palavr"], "Language"),
        (["sexual", "sex", "nudity", "nude", "sexo", "nudez"], "Sex & nudity"),
        (["violen", "violên", "gore", "blood"], "Violence"),
        (["threat", "horror", "fear", "frighten", "scary", "scare", "menace", "terror", "medo"], "Frightening"),
        (["drug", "alcohol", "smok", "substance", "droga"], "Drugs & alcohol"),
        (["discriminat", "self-harm", "suicid", "theme", "temas"], "Themes"),
    ]

    static func parse(_ reasons: [String]) -> [Item] {
        var items: [Item] = []
        for raw in reasons {
            let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !text.isEmpty else { continue }
            var lower = text.lowercased()
            var level: String?
            for (word, name) in levels {
                if let r = wholeWord(word, in: lower) {
                    level = name
                    lower.removeSubrange(r)
                    break
                }
            }
            let rest = lower.trimmingCharacters(in: CharacterSet.whitespaces.union(.punctuationCharacters))
            // A level word on its own ("Strong") says nothing about what: it is kept as the text, with no level.
            if rest.isEmpty { level = nil }
            let category = categories.first { keys, _ in keys.contains { rest.contains($0) } }?.1
                ?? capitalised(rest.isEmpty ? text : rest)
            if let i = items.firstIndex(where: { $0.category == category }) {
                if stronger(level, than: items[i].level) { items[i].level = level }
            } else {
                items.append(Item(category: category, level: level))
            }
        }
        let withLevel = items.filter { $0.level != nil }.enumerated()
            .sorted { (strength($0.element.level), -$0.offset) > (strength($1.element.level), -$1.offset) }.map(\.element)
        return Array((withLevel + items.filter { $0.level == nil }).prefix(5))
    }

    /// Who gave the rating, where a single board does.
    static func board(_ country: String, code: String? = nil) -> String? {
        switch country.uppercased() {
        case "IN": return "CBFC"
        case "GB": return "BBFC"
        case "US": return (code?.uppercased().hasPrefix("TV-") ?? false) ? "TV Parental Guidelines" : "MPA"
        case "AU": return "ACB"
        case "NZ": return "OFLC"
        case "IE": return "IFCO"
        case "DE": return "FSK"
        case "BR": return "ClassInd"
        case "FR": return "CNC"
        case "NL": return "Kijkwijzer"
        default: return nil
        }
    }

    private static func strength(_ level: String?) -> Int { level.flatMap { rank.firstIndex(of: $0) } ?? -1 }
    private static func stronger(_ a: String?, than b: String?) -> Bool { strength(a) > strength(b) }

    private static func capitalised(_ s: String) -> String {
        guard let f = s.first else { return s }
        return f.uppercased() + s.dropFirst()
    }

    /// The range of `word` in `s` where it stands as whole word(s).
    private static func wholeWord(_ word: String, in s: String) -> Range<String.Index>? {
        var from = s.startIndex
        while let r = s.range(of: word, range: from..<s.endIndex) {
            let beforeOk = r.lowerBound == s.startIndex || !s[s.index(before: r.lowerBound)].isLetter
            let afterOk = r.upperBound == s.endIndex || !s[r.upperBound].isLetter
            if beforeOk && afterOk { return r }
            from = r.upperBound
        }
        return nil
    }
}
