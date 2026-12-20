import Foundation

/// Cinema Journal pages (iPhone): small pieces of pure logic for the title page and Discover (Android
/// feature/details/Details.kt `journalSplit`, feature/discover/Discover.kt `journalSpan`).
enum JournalText {
    /// The first sentence of a title's story (the pull quote) and the rest. The first stop at least 30 characters in
    /// ends the quote, so "Dr. " or "Mr. " doesn't; a long first sentence (over 240) or none keeps the whole text as
    /// the quote. Nothing is written, only split.
    static func split(_ overview: String) -> (quote: String, rest: String) {
        let text = overview.trimmingCharacters(in: .whitespacesAndNewlines)
        let ns = text as NSString
        guard let re = try? NSRegularExpression(pattern: "[.!?…][\"”’)]?\\s+(?=\\S)") else { return (text, "") }
        var end: Int?
        for m in re.matches(in: text, range: NSRange(location: 0, length: ns.length)) {
            let matched = ns.substring(with: m.range).trimmingCharacters(in: .whitespacesAndNewlines) as NSString
            let e = m.range.location + matched.length
            if e >= 30 { end = e; break }
        }
        guard let e = end, e <= 240 else { return (text, "") }
        let quote = ns.substring(to: e).trimmingCharacters(in: .whitespacesAndNewlines)
        let rest = ns.substring(from: e).trimmingCharacters(in: .whitespacesAndNewlines)
        return (quote, rest)
    }

    /// The Discover gallery's rhythm on a phone: one picture across the page, then two side by side, then three, and
    /// again. Returns the item indices row by row; only the last row can be short (more pages fill it in).
    static func galleryRows(count: Int) -> [[Int]] {
        guard count > 0 else { return [] }
        let pattern = [1, 2, 3]
        var rows: [[Int]] = []
        var i = 0
        var p = 0
        while i < count {
            let n = min(pattern[p % pattern.count], count - i)
            rows.append(Array(i..<(i + n)))
            i += n
            p += 1
        }
        return rows
    }

    /// How many pictures a full row at position `row` holds (1, 2 or 3), so a short last row keeps its pictures' size.
    static func galleryWidth(row: Int) -> Int { [1, 2, 3][((row % 3) + 3) % 3] }

    /// "THE FEATURE PRESENTATION" for a film, "THE FEATURE SERIES" for a series.
    static func featureKicker(series: Bool) -> String { series ? "THE FEATURE SERIES" : "THE FEATURE PRESENTATION" }

    /// "EPISODE 3 · 2019-05-01 · WATCHED": the small-capitals line over an episode's name.
    static func episodeLine(number: Int, released: String?, watched: Bool) -> String {
        [ "EPISODE \(number)", released.flatMap { $0.isEmpty ? nil : $0 }, watched ? "WATCHED" : nil ]
            .compactMap { $0 }.joined(separator: " · ")
    }

    /// "4 matches" / "1 match" under a search results heading.
    static func matches(_ n: Int) -> String { "\(n) \(n == 1 ? "match" : "matches")" }
}
