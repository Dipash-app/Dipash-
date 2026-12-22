import Foundation

/// Android 2.13.13: its regex engine (ICU) rejects a bare "{" or "}" that is not part of a quantifier such as {2,4};
/// the desktop JVM accepts both, so `\{[^}]*}` passed every test there and crashed phones ("Save this moment").
/// NSRegularExpression is ICU too (on Apple platforms and on Linux), so this reads every regex pattern literal in the
/// iPhone and Apple TV sources and checks its braces the way ICU does (Android RegexBraceTest), then compiles each
/// one with NSRegularExpression. A pattern ICU refuses does not crash here (NSRegularExpression(pattern:) throws and
/// `.regularExpression` just finds nothing), it silently stops working, which is as bad.
enum RegexBraceCheck {
    struct Found { let file: String; let line: Int; let pattern: String; let swiftRegex: Bool }

    /// A call that takes a pattern: the text up to its "(", which argument is the pattern, whether the call must also
    /// say `.regularExpression`, and the only file it applies in (nil: any).
    private struct Rule { let head: String; let arg: Int; var needsOption = false; var file: String? = nil; var swiftRegex = false }

    private static let rules: [Rule] = [
        Rule(head: #"\bNSRegularExpression\("#, arg: 0),
        Rule(head: #"(?<![\w.])Regex\("#, arg: 0, swiftRegex: true),
        Rule(head: #"\.range\("#, arg: 0, needsOption: true),
        Rule(head: #"\.replacingOccurrences\("#, arg: 0, needsOption: true),
        // Pattern helpers (Foundation only, so they run on Linux).
        Rule(head: #"\bFrameParsing\.(?:matches|contains|groups|replace|split)\("#, arg: 1),
        Rule(head: #"(?<![\w.])(?:matches|contains|groups|replace|split)\("#, arg: 1, file: "BeyondTheFrame.swift"),
        Rule(head: #"(?<![\w.])rx\("#, arg: 0, file: "BeyondTheFrame.swift"),
        Rule(head: #"\bStreamInfo\.has\("#, arg: 1),
        Rule(head: #"\bStreamInfo\.firstMatch\("#, arg: 0),
        Rule(head: #"(?<![\w.])has\("#, arg: 1, file: "StreamInfo.swift"),
        Rule(head: #"(?<![\w.])firstMatch\("#, arg: 0, file: "StreamInfo.swift"),
        Rule(head: #"(?<![\w.])matches\("#, arg: 0, file: "StreamMatch.swift"),
        Rule(head: #"(?<![\w.])has\("#, arg: 0, file: "Subtitles.swift"),
    ]

    // ---------- Reading the sources ----------

    /// Every pattern literal in the .swift files under `roots`.
    static func scan(_ roots: [URL]) -> [Found] {
        var out: [Found] = []
        for root in roots {
            guard let e = FileManager.default.enumerator(at: root, includingPropertiesForKeys: nil) else { continue }
            for case let u as URL in e where u.pathExtension == "swift" {
                guard let src = try? String(contentsOf: u, encoding: .utf8) else { continue }
                out += literals(src, file: u.lastPathComponent).map { Found(file: u.lastPathComponent, line: $0.line, pattern: $0.pattern, swiftRegex: $0.swiftRegex) }
            }
        }
        return out
    }

    /// Each pattern literal in `src`, with its line, as the regex engine receives it (interpolations become "X").
    /// Patterns built at run time from names that aren't string constants in the same file are skipped.
    static func literals(_ src: String, file: String) -> [(line: Int, pattern: String, swiftRegex: Bool)] {
        let chars = Array(src)
        var out: [(Int, Int, String, Bool)] = []
        for rule in rules where rule.file == nil || rule.file == file {
            guard let re = try? NSRegularExpression(pattern: rule.head) else { continue }
            for m in re.matches(in: src, range: NSRange(src.startIndex..., in: src)) {
                guard let r = Range(m.range, in: src) else { continue }
                let open = src.distance(from: src.startIndex, to: r.upperBound) // just after "("
                if inComment(chars, open) { continue }
                guard let args = arguments(chars, open), rule.arg < args.count else { continue }
                if rule.needsOption && !args.contains(where: { $0.contains("regularExpression") }) { continue }
                if rule.head.contains("NSRegularExpression") && !args[0].hasPrefix("pattern:") { continue }
                guard let p = value(args[rule.arg], chars: chars) else { continue }
                out.append((open, line(chars, open), p, rule.swiftRegex))
            }
        }
        // One per call (two rules can match the same call).
        var seen = Set<Int>()
        return out.sorted { $0.0 < $1.0 }.filter { seen.insert($0.0).inserted }.map { ($0.1, $0.2, $0.3) }
    }

    private static func line(_ c: [Character], _ at: Int) -> Int { c[..<min(at, c.count)].filter { $0 == "\n" }.count + 1 }

    /// Whether `at` is on a line that is a comment (// or a /* */ block line starting with *).
    private static func inComment(_ c: [Character], _ at: Int) -> Bool {
        var s = at
        while s > 0 && c[s - 1] != "\n" { s -= 1 }
        let head = String(c[s..<at]).trimmingCharacters(in: .whitespaces)
        return head.hasPrefix("//") || head.hasPrefix("*") || head.hasPrefix("/*")
    }

    /// The arguments of the call whose "(" ends just before `from`, as source text, split at top-level commas.
    static func arguments(_ c: [Character], _ from: Int) -> [String]? {
        var args: [String] = []
        var start = from
        var i = from
        var depth = 0
        while i < c.count {
            let ch = c[i]
            if ch == "\"" || (ch == "#" && hashString(c, i) != nil) {
                guard let end = skipString(c, i) else { return nil }
                i = end
                continue
            }
            switch ch {
            case "(", "[", "{": depth += 1
            case ")", "]", "}":
                if depth == 0 {
                    args.append(String(c[start..<i]).trimmingCharacters(in: .whitespacesAndNewlines))
                    return args
                }
                depth -= 1
            case "," where depth == 0:
                args.append(String(c[start..<i]).trimmingCharacters(in: .whitespacesAndNewlines))
                start = i + 1
            default: break
            }
            i += 1
        }
        return nil
    }

    /// At a "#": the number of #s before a quote (a raw string), else nil.
    private static func hashString(_ c: [Character], _ i: Int) -> Int? {
        var j = i
        while j < c.count && c[j] == "#" { j += 1 }
        return j < c.count && c[j] == "\"" && j > i ? j - i : nil
    }

    /// The index just after the string literal starting at `i` (plain, raw or multi-line).
    private static func skipString(_ c: [Character], _ i: Int) -> Int? {
        guard let lit = readString(c, i) else { return nil }
        return lit.end
    }

    /// Reads the string literal at `i`: its value as the program sees it (interpolations as "X") and where it ends.
    static func readString(_ c: [Character], _ i: Int) -> (value: String, end: Int)? {
        var hashes = 0
        var j = i
        while j < c.count && c[j] == "#" { hashes += 1; j += 1 }
        guard j < c.count, c[j] == "\"" else { return nil }
        let multi = j + 2 < c.count && c[j + 1] == "\"" && c[j + 2] == "\""
        let quote = multi ? 3 : 1
        j += quote
        if multi, j < c.count, c[j] == "\n" { j += 1 }
        func closes(_ k: Int) -> Bool {
            guard k + quote + hashes <= c.count else { return false }
            for q in 0..<quote where c[k + q] != "\"" { return false }
            for h in 0..<hashes where c[k + quote + h] != "#" { return false }
            return true
        }
        func escapeAt(_ k: Int) -> Bool {
            // "\" followed by the right number of #s.
            guard c[k] == "\\", k + hashes < c.count else { return false }
            for h in 0..<hashes where c[k + 1 + h] != "#" { return false }
            return true
        }
        var v = ""
        while j < c.count {
            if closes(j) {
                if multi, v.hasSuffix("\n") { v.removeLast() }
                return (v, j + quote + hashes)
            }
            if escapeAt(j) {
                let k = j + 1 + hashes
                guard k < c.count else { return nil }
                switch c[k] {
                case "(":
                    // An interpolation: skip to its closing ")", strings inside included.
                    var depth = 1
                    var m = k + 1
                    while m < c.count && depth > 0 {
                        if c[m] == "\"" || (c[m] == "#" && hashString(c, m) != nil) {
                            guard let e = skipString(c, m) else { return nil }
                            m = e
                            continue
                        }
                        if c[m] == "(" { depth += 1 } else if c[m] == ")" { depth -= 1 }
                        m += 1
                    }
                    v.append("X")
                    j = m
                case "n": v.append("\n"); j = k + 1
                case "t": v.append("\t"); j = k + 1
                case "r": v.append("\r"); j = k + 1
                case "0": v.append("\0"); j = k + 1
                case "u":
                    // \u{1F600}
                    var m = k + 2
                    var hex = ""
                    while m < c.count && c[m] != "}" { hex.append(c[m]); m += 1 }
                    if let n = UInt32(hex, radix: 16), let s = Unicode.Scalar(n) { v.unicodeScalars.append(s) }
                    j = m + 1
                default: v.append(c[k]); j = k + 1
                }
                continue
            }
            v.append(c[j])
            j += 1
        }
        return nil
    }

    /// The pattern an argument holds: literals and same-file string constants joined with +, a leading label
    /// ("of:", "pattern:") dropped. Nil when part of it is only known at run time.
    static func value(_ arg: String, chars: [Character], depth: Int = 0) -> String? {
        var a = arg
        if let r = a.range(of: #"^[A-Za-z_]\w*:\s*"#, options: .regularExpression) { a.removeSubrange(r) }
        let c = Array(a)
        var out = ""
        var i = 0
        var expectPiece = true
        while i < c.count {
            let ch = c[i]
            if ch == " " || ch == "\n" || ch == "\t" { i += 1; continue }
            if expectPiece {
                if ch == "\"" || ch == "#" {
                    guard let lit = readString(c, i) else { return nil }
                    out += lit.value
                    i = lit.end
                } else if ch.isLetter || ch == "_" {
                    var j = i
                    while j < c.count && (c[j].isLetter || c[j].isNumber || c[j] == "_" || c[j] == ".") { j += 1 }
                    let name = String(c[i..<j]).components(separatedBy: ".").last ?? ""
                    guard depth < 3, let v = constant(name, chars: chars, depth: depth) else { return nil }
                    out += v
                    i = j
                } else {
                    return nil
                }
                expectPiece = false
            } else {
                guard ch == "+" else { return nil }
                expectPiece = true
                i += 1
            }
        }
        return expectPiece ? nil : out
    }

    /// The value of `let name = "…"` (or `static let`) in the same file, if it is made of literals.
    private static func constant(_ name: String, chars: [Character], depth: Int) -> String? {
        let src = String(chars)
        let pattern = #"\blet\s+"# + NSRegularExpression.escapedPattern(for: name) + #"\s*(?::\s*String\s*)?=\s*"#
        guard let r = src.range(of: pattern, options: .regularExpression) else { return nil }
        let from = src.distance(from: src.startIndex, to: r.upperBound)
        var end = from
        while end < chars.count && chars[end] != "\n" { end += 1 }
        return value(String(chars[from..<end]), chars: chars, depth: depth + 1)
    }

    // ---------- Checking a pattern ----------

    /// Why ICU would refuse `p` over its braces, or nil when they are fine.
    static func problem(_ p: String) -> String? {
        let c = Array(p)
        var i = 0
        var classDepth = 0
        while i < c.count {
            let ch = c[i]
            if ch == "\\" {
                let n: Character? = i + 1 < c.count ? c[i + 1] : nil
                if n == "Q" {
                    // \Q … \E is quoted text.
                    var k = i + 2
                    while k + 1 < c.count && !(c[k] == "\\" && c[k + 1] == "E") { k += 1 }
                    i = k + 1 < c.count ? k + 2 : c.count
                } else if let n, "pPxN".contains(n), i + 2 < c.count, c[i + 2] == "{" {
                    var k = i + 3
                    while k < c.count && c[k] != "}" { k += 1 }
                    i = k + 1
                } else {
                    i += 2
                }
                continue
            }
            if ch == "[" {
                classDepth += 1
                i += 1
                if i < c.count && c[i] == "^" { i += 1 }
                if i < c.count && c[i] == "]" { i += 1 } // a literal ] first in a class
                continue
            }
            if ch == "]" && classDepth > 0 { classDepth -= 1; i += 1; continue }
            if classDepth > 0 { i += 1; continue } // braces are plain characters inside a class
            if ch == "{" {
                // A quantifier: {n}, {n,} or {n,m}.
                var k = i + 1
                var digits = 0
                while k < c.count && c[k].isASCII && c[k].isNumber { k += 1; digits += 1 }
                guard digits > 0, k < c.count else { return "bare { at \(i)" }
                if c[k] == "," {
                    k += 1
                    while k < c.count && c[k].isASCII && c[k].isNumber { k += 1 }
                }
                guard k < c.count, c[k] == "}" else { return "bare { at \(i)" }
                i = k + 1
                continue
            }
            if ch == "}" { return "bare } at \(i)" }
            i += 1
        }
        return nil
    }
}
