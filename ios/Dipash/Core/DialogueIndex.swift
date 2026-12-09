import Foundation

/// One subtitle line and when it shows.
struct Cue: Equatable, Hashable, Sendable {
    var startMs: Int64
    var endMs: Int64
    var text: String
}

/// Find a line (Player → Tools): the subtitle file read into lines, and a forgiving search over them.
/// Reads SRT, WebVTT and ASS/SSA dialogue. Pure, so it is tested on Linux; the same rules as Android.
struct DialogueIndex {
    let cues: [Cue]
    /// `normalize`d text of each cue, worked out once so typing stays quick.
    private let keys: [String]

    init(_ cues: [Cue]) {
        self.cues = cues
        keys = cues.map { DialogueIndex.normalize($0.text) }
    }

    static let maxResults = 50

    /// Lines with every word of the query (any order; case, accents and punctuation ignored), in time order.
    func search(_ query: String, limit: Int = DialogueIndex.maxResults) -> [Cue] {
        let words = DialogueIndex.queryWords(query)
        guard !words.isEmpty, limit > 0 else { return [] }
        var out: [Cue] = []
        for (i, k) in keys.enumerated() where words.allSatisfy({ k.contains($0) }) {
            out.append(cues[i])
            if out.count >= limit { break }
        }
        return out
    }

    static func search(_ cues: [Cue], _ query: String, limit: Int = maxResults) -> [Cue] { DialogueIndex(cues).search(query, limit: limit) }

    /// The words to look for; nothing until there are at least two letters or digits.
    static func queryWords(_ query: String) -> [String] {
        let n = normalize(query)
        guard n.replacingOccurrences(of: " ", with: "").count >= 2 else { return [] }
        return n.split(separator: " ").map(String.init)
    }

    /// Lower case, no accents, apostrophes dropped ("don't" → "dont"), other punctuation as spaces, single spaces.
    static func normalize(_ s: String) -> String {
        let folded = s.folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive], locale: nil).lowercased()
        var out = String.UnicodeScalarView()
        var space = true
        for u in folded.unicodeScalars {
            if u == "'" || u == "\u{2019}" || u == "\u{2018}" || u == "`" { continue }
            if CharacterSet.alphanumerics.contains(u) {
                out.append(u)
                space = false
            } else if !space {
                out.append(" ")
                space = true
            }
        }
        var r = String(out)
        if r.hasSuffix(" ") { r.removeLast() }
        return r
    }

    /// The line cut into plain and matching parts, for highlighting the query's words.
    static func segments(_ text: String, query: String) -> [(text: String, match: Bool)] {
        let words = query.split(whereSeparator: { $0.isWhitespace })
            .map { $0.trimmingCharacters(in: CharacterSet.punctuationCharacters.union(.symbols)) }
            .filter { $0.count >= 1 }
        guard queryWords(query).count > 0, !words.isEmpty else { return [(text, false)] }
        var ranges: [Range<String.Index>] = []
        for w in words {
            var from = text.startIndex
            while from < text.endIndex, let r = text.range(of: w, options: [.caseInsensitive, .diacriticInsensitive], range: from..<text.endIndex) {
                if r.isEmpty { break }
                ranges.append(r)
                from = r.upperBound
            }
        }
        guard !ranges.isEmpty else { return [(text, false)] }
        ranges.sort { $0.lowerBound < $1.lowerBound }
        var merged: [Range<String.Index>] = []
        for r in ranges {
            if let last = merged.last, r.lowerBound <= last.upperBound {
                merged[merged.count - 1] = last.lowerBound..<max(last.upperBound, r.upperBound)
            } else { merged.append(r) }
        }
        var out: [(text: String, match: Bool)] = []
        var at = text.startIndex
        for r in merged {
            if at < r.lowerBound { out.append((String(text[at..<r.lowerBound]), false)) }
            out.append((String(text[r]), true))
            at = r.upperBound
        }
        if at < text.endIndex { out.append((String(text[at...]), false)) }
        return out
    }

    // ---------- Reading subtitle files ----------

    /// A downloaded or added subtitle file: UTF-8, UTF-16 with a byte-order mark, or Windows-1252.
    static func parse(data: Data) -> [Cue] {
        let bytes = [UInt8](data.prefix(3))
        var text: String?
        if bytes.count >= 2, (bytes[0] == 0xFF && bytes[1] == 0xFE) || (bytes[0] == 0xFE && bytes[1] == 0xFF) {
            text = String(data: data, encoding: .utf16)
        }
        if text == nil { text = String(data: data, encoding: .utf8) }
        return parse(text ?? windows1252(data))
    }

    /// Older subtitle files: one byte a letter (Windows-1252, which is Latin-1 with curly quotes and dashes).
    static func windows1252(_ data: Data) -> String {
        let high: [UInt32] = [0x20AC, 0x81, 0x201A, 0x0192, 0x201E, 0x2026, 0x2020, 0x2021, 0x02C6, 0x2030, 0x0160, 0x2039, 0x0152, 0x8D, 0x017D, 0x8F,
                              0x90, 0x2018, 0x2019, 0x201C, 0x201D, 0x2022, 0x2013, 0x2014, 0x02DC, 0x2122, 0x0161, 0x203A, 0x0153, 0x9D, 0x017E, 0x0178]
        var v = String.UnicodeScalarView()
        for b in data {
            let code = (0x80...0x9F).contains(b) ? high[Int(b) - 0x80] : UInt32(b)
            if let u = Unicode.Scalar(code) { v.append(u) }
        }
        return String(v)
    }

    /// SRT, WebVTT or ASS/SSA, whichever the text is; sorted by time, repeats dropped.
    static func parse(_ raw: String) -> [Cue] {
        var s = raw.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n")
        if s.hasPrefix("\u{FEFF}") { s.removeFirst() }
        let lines = s.components(separatedBy: "\n")
        let isAss = lines.contains { $0.trimmingCharacters(in: .whitespaces).lowercased() == "[events]" }
            || lines.contains { $0.hasPrefix("Dialogue:") }
        return tidy(isAss ? parseAss(lines) : parseTimed(lines))
    }

    /// SRT and WebVTT: a "start --> end" line, then text up to a blank line.
    private static func parseTimed(_ lines: [String]) -> [Cue] {
        var out: [Cue] = []
        var current: Cue?
        var text: [String] = []
        func finish() {
            if var c = current {
                c.text = clean(text.joined(separator: "\n"))
                if !c.text.isEmpty { out.append(c) }
            }
            current = nil
            text = []
        }
        for (i, line) in lines.enumerated() {
            if let t = timing(line) { finish(); current = Cue(startMs: t.0, endMs: t.1, text: ""); continue }
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            if trimmed.isEmpty { finish(); continue }
            guard current != nil else { continue }
            // A file without blank lines between cues: the next cue's number isn't text.
            if trimmed.allSatisfy({ $0.isNumber }), i + 1 < lines.count, timing(lines[i + 1]) != nil { continue }
            text.append(trimmed)
        }
        finish()
        return out
    }

    /// "00:01:02,345 --> 00:01:04,000" (SRT), "01:02.345 --> 01:04.000 align:start" (VTT).
    static func timing(_ line: String) -> (Int64, Int64)? {
        guard let arrow = line.range(of: "-->") else { return nil }
        let left = line[..<arrow.lowerBound]
        let right = line[arrow.upperBound...].trimmingCharacters(in: .whitespaces)
        guard let endToken = right.split(separator: " ").first, let a = time(left), let b = time(endToken) else { return nil }
        return (a, max(a, b))
    }

    /// "1:02:03,456", "02:03.456", "0:01:02.34" (ASS centiseconds) → milliseconds.
    static func time<S: StringProtocol>(_ raw: S) -> Int64? {
        let t = raw.trimmingCharacters(in: .whitespaces)
        let parts = t.split(separator: ":", omittingEmptySubsequences: false)
        guard parts.count == 2 || parts.count == 3 else { return nil }
        let sec = parts[parts.count - 1].replacingOccurrences(of: ",", with: ".").split(separator: ".", omittingEmptySubsequences: false)
        guard sec.count <= 2, let s = Int64(sec[0]), s >= 0, s < 60 else { return nil }
        var ms: Int64 = 0
        if sec.count == 2 {
            var d = String(sec[1].prefix(3))
            guard !d.isEmpty, d.allSatisfy({ $0.isASCII && $0.isNumber }) else { return nil }
            while d.count < 3 { d += "0" }
            ms = Int64(d) ?? 0
        }
        guard let m = Int64(parts[parts.count - 2]), m >= 0 else { return nil }
        let h = parts.count == 3 ? Int64(parts[0]) : 0
        guard let hours = h, hours >= 0 else { return nil }
        return ((hours * 60 + m) * 60 + s) * 1000 + ms
    }

    /// ASS/SSA: "Dialogue:" lines in [Events], in the order its "Format:" line gives (the usual one otherwise).
    private static func parseAss(_ lines: [String]) -> [Cue] {
        let standard = ["layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text"]
        var format = standard
        var inEvents = false
        var out: [Cue] = []
        for line in lines {
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            if trimmed.hasPrefix("[") { inEvents = trimmed.lowercased() == "[events]"; continue }
            if inEvents, trimmed.lowercased().hasPrefix("format:") {
                let f = trimmed.dropFirst("format:".count).split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces).lowercased() }
                if f.contains("start"), f.contains("end"), f.last == "text" { format = f }
                continue
            }
            guard trimmed.hasPrefix("Dialogue:") else { continue }
            let body = trimmed.dropFirst("Dialogue:".count)
            let fields = body.split(separator: ",", maxSplits: format.count - 1, omittingEmptySubsequences: false)
            guard fields.count == format.count, let si = format.firstIndex(of: "start"), let ei = format.firstIndex(of: "end"),
                  let a = time(fields[si]), let b = time(fields[ei]) else { continue }
            let raw = String(fields[fields.count - 1])
            // Drawings ({\p1}…) are shapes, not words.
            if raw.range(of: #"\\p[1-9]"#, options: .regularExpression) != nil { continue }
            let text = clean(raw.replacingOccurrences(of: "\\N", with: "\n").replacingOccurrences(of: "\\n", with: "\n")
                .replacingOccurrences(of: "\\h", with: " "))
            if !text.isEmpty { out.append(Cue(startMs: a, endMs: max(a, b), text: text)) }
        }
        return out
    }

    /// Tags (<i>, <font …>, VTT <c.x> and <00:01.000>), override blocks ({\an8}), HTML entities; lines joined with spaces.
    /// Speaker dashes stay ("- Hi - Hello").
    static func clean(_ raw: String) -> String {
        var s = raw.replacingOccurrences(of: "<[^>]*>", with: "", options: .regularExpression)
            .replacingOccurrences(of: "\\{[^}]*\\}", with: "", options: .regularExpression)
        s = decodeEntities(s)
        return s.split(whereSeparator: { $0.isNewline }).map { $0.split(whereSeparator: { $0.isWhitespace }).joined(separator: " ") }
            .filter { !$0.isEmpty }.joined(separator: " ")
    }

    static func decodeEntities(_ raw: String) -> String {
        guard raw.contains("&") else { return raw }
        let named = ["&amp;": "&", "&lt;": "<", "&gt;": ">", "&quot;": "\"", "&apos;": "'", "&nbsp;": " "]
        var s = raw
        while let r = s.range(of: "&#(x[0-9a-fA-F]{1,6}|[0-9]{1,7});", options: .regularExpression) {
            let body = s[r].dropFirst(2).dropLast()
            let value = body.hasPrefix("x") || body.hasPrefix("X") ? UInt32(body.dropFirst(), radix: 16) : UInt32(body)
            s.replaceSubrange(r, with: value.flatMap { Unicode.Scalar($0) }.map { String(Character($0)) } ?? "")
        }
        for (k, v) in named where k != "&amp;" { s = s.replacingOccurrences(of: k, with: v) }
        return s.replacingOccurrences(of: "&amp;", with: "&")
    }

    /// Time order; the same line at the same moment once (ASS files often draw a line twice).
    private static func tidy(_ cues: [Cue]) -> [Cue] {
        let sorted = cues.enumerated().sorted { $0.element.startMs != $1.element.startMs ? $0.element.startMs < $1.element.startMs : $0.offset < $1.offset }.map(\.element)
        var out: [Cue] = []
        var seen = Set<String>()
        var at: Int64 = -1
        for c in sorted {
            if c.startMs != at { at = c.startMs; seen = [] }
            if seen.insert(c.text).inserted { out.append(c) }
        }
        return out
    }
}

/// Ask the Movie: what the on-device model is given. Spoiler-proof by construction: only lines that have already
/// started are ever used. Long films: earlier dialogue goes in as summaries of ~5,000-character parts (summarised
/// once each and kept while the player is open), the last ~3,500 characters word for word.
enum AskContext {
    static let chunkChars = 5_000
    static let recentChars = 3_500
    /// Apple's on-device model reads about 4,096 tokens, question and answer together; ~3.5 characters a token.
    static let contextTokens = 4_096
    static let answerTokens = 450
    static let charsPerToken = 3.5
    static var maxPromptChars: Int { Int(Double(contextTokens - answerTokens) * charsPerToken) }
    static let maxQuestionChars = 300
    static let unknown = "The dialogue so far doesn't say."

    static let instructions = """
    You answer questions about a film or episode someone is watching. You get its subtitle dialogue up to the moment \
    they are at: summaries of earlier parts, then the most recent lines word for word. Answer only from that dialogue. \
    If it doesn't tell, say "\(unknown)" Never guess or hint at what happens later. Keep the \
    answer under 120 words. Use names as they appear in the dialogue.
    """

    static let summaryInstructions = "You summarise film dialogue. Use only the text you are given."

    static func summaryPrompt(_ dialogue: String) -> String {
        "Summarise this film dialogue in 3–5 sentences: who appears, what happens. Use only the text.\n\n" + dialogue
    }

    static func mergePrompt(_ summaries: [String]) -> String {
        "These summarise parts of a film's dialogue in order, oldest first. Combine them into one summary of 4–6 sentences: who appears, what happens. Use only the text.\n\n"
            + summaries.joined(separator: "\n\n")
    }

    /// Lines that have started by `nowMs`; nothing later is ever read.
    static func before(_ cues: [Cue], nowMs: Int64) -> [Cue] { cues.filter { $0.startMs <= nowMs } }

    static func text(_ cues: [Cue]) -> String { cues.map(\.text).joined(separator: "\n") }

    struct Split: Equatable {
        /// Earlier parts, each summarised before asking.
        var chunks: [[Cue]]
        /// Given word for word.
        var recent: [Cue]
    }

    /// Everything word for word when it fits in `room`; otherwise the last `recentChars` word for word and the
    /// rest in parts of about `chunkChars`, counted from the start so finished parts stay the same as time moves on.
    static func split(_ cues: [Cue], room: Int, recentChars: Int = recentChars, chunkChars: Int = chunkChars) -> Split {
        if text(cues).count <= room { return Split(chunks: [], recent: cues) }
        var start = cues.count
        var size = 0
        while start > 0 {
            let add = cues[start - 1].text.count + 1
            if start < cues.count && size + add > recentChars { break }
            size += add
            start -= 1
        }
        return Split(chunks: chunks(Array(cues[..<start]), size: chunkChars), recent: Array(cues[start...]))
    }

    /// Parts of up to `size` characters, broken between lines (a single longer line is a part of its own).
    static func chunks(_ cues: [Cue], size: Int) -> [[Cue]] {
        var out: [[Cue]] = []
        var cur: [Cue] = []
        var n = 0
        for c in cues {
            let add = c.text.count + 1
            if !cur.isEmpty && n + add > size { out.append(cur); cur = []; n = 0 }
            cur.append(c)
            n += add
        }
        if !cur.isEmpty { out.append(cur) }
        return out
    }

    /// The recent lines, cut from the front if one very long line runs over.
    static func recentText(_ recent: [Cue], limit: Int) -> String {
        let t = text(recent)
        return t.count <= limit ? t : String(t.suffix(max(0, limit)))
    }

    /// The cache key of a part: a finished part keeps its key; the last, growing one gets a new key as it grows.
    static func chunkKey(video: String, index: Int, chunk: [Cue]) -> String { "\(video)#\(index)#\(chunk.count)" }

    static func question(_ q: String) -> String { String(q.trimmingCharacters(in: .whitespacesAndNewlines).prefix(maxQuestionChars)) }

    /// Room for word-for-word dialogue when there are no summaries.
    static func room(question: String) -> Int { maxPromptChars - instructions.count - question.count - 200 }

    /// Room left for summaries once the recent lines and the question are in.
    static func summaryBudget(recent: String, question: String) -> Int {
        max(0, maxPromptChars - instructions.count - recent.count - question.count - 250)
    }

    /// Merges the oldest summaries (with `merge`, the model) until they fit in `budget`; at most `maxInput`
    /// characters go into one merge. A last single summary still too long is cut.
    static func compact(_ summaries: [String], budget: Int, maxInput: Int = chunkChars * 2,
                        merge: ([String]) async throws -> String) async rethrows -> [String] {
        var list = summaries.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
        func total(_ l: [String]) -> Int { l.reduce(0) { $0 + $1.count + 5 } }
        while total(list) > budget && list.count > 1 {
            var take = 0
            var chars = 0
            while take < list.count && (take < 2 || chars + list[take].count <= maxInput) { chars += list[take].count; take += 1 }
            let merged = try await merge(Array(list[0..<take])).trimmingCharacters(in: .whitespacesAndNewlines)
            list = (merged.isEmpty ? [] : [merged]) + Array(list[take...])
        }
        if total(list) > budget, let only = list.first { list = [String(only.prefix(max(0, budget - 5)))].filter { !$0.isEmpty } }
        return list
    }

    static func prompt(summaries: [String], recent: String, question: String) -> String {
        var p = ""
        if !summaries.isEmpty {
            p += "Earlier in the film, summarised (oldest first):\n"
            p += summaries.enumerated().map { "\($0.offset + 1). \($0.element)" }.joined(separator: "\n")
            p += "\n\n"
        }
        p += (summaries.isEmpty ? "The dialogue so far, word for word:\n" : "The most recent dialogue, word for word:\n") + recent
        p += "\n\nQuestion: " + question
        return p
    }
}
