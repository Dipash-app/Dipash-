import Foundation

/// Batch G: "Who's who on screen" (Settings → Player, the player's Cinema Tools). The JSON settings name is
/// `whoCards`, the same values as Android.
enum WhoCards: String, Codable, CaseIterable, Identifiable {
    case slide, ring, off
    var id: String { rawValue }
    var label: String {
        switch self {
        case .slide: return "Card"
        case .ring: return "Ring"
        case .off: return "Off"
        }
    }
    var line: String {
        switch self {
        case .slide: return "A small card slides in when a character is named"
        case .ring: return "A photo with a soft ring at the edge; tap it for the card"
        case .off: return "Nothing on screen"
        }
    }
}

/// What Who's who needs, said where the setting is.
enum WhoCardsNote {
    static let text = "Shows when a subtitle line names a character: needs your TMDB key (character names) and subtitles added from the player's online subtitle search (their lines can be read; subtitles inside the video can't)."
}

/// Which cast member a subtitle line names: TMDB character names matched as whole words. Pure; the same rules as
/// Android's CharacterCues.
enum CharacterCues {
    /// Only the first 15 billed cast members.
    static let maxCast = 15

    /// Never a card for these (the full name or a first word).
    static let generic: Set<String> = ["man", "woman", "boy", "girl", "guard", "officer", "doctor", "nurse", "waiter", "waitress",
                                       "driver", "reporter", "himself", "herself", "themselves", "narrator", "voice", "soldier",
                                       "police", "cop", "kid", "mother", "father", "mom", "dad"]
    /// Everyday words that are often names: skipped when only the first word would match.
    static let everyday: Set<String> = ["will", "may", "rose", "mark", "grace", "hope", "faith", "joy", "june", "april", "august",
                                        "bill", "art", "sunny", "summer", "rich", "chance", "young", "king", "major", "doc", "sir",
                                        "mister", "miss", "mrs", "mr", "dr", "the"]

    /// Lower case, accents folded, everything that isn't a letter or digit a single space ("Rick's" → "rick s").
    static func normalize(_ s: String) -> String {
        let folded = s.folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive], locale: nil).lowercased()
        var out = String.UnicodeScalarView()
        var space = true
        for u in folded.unicodeScalars {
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

    /// The names a character answers to, normalized: each full name (parts split on " / ", without "(voice)" and
    /// "uncredited") and its first word when that has 3 letters or more. Generic names are skipped; a first word
    /// that is an everyday word is skipped too, but a full name is kept.
    static func candidates(_ character: String) -> [String] {
        let noParens = character.replacingOccurrences(of: "\\([^)]*\\)", with: " ", options: .regularExpression)
        var out: [String] = []
        for part in noParens.components(separatedBy: " / ") {
            let words = normalize(part).split(separator: " ").map(String.init).filter { $0 != "uncredited" }
            guard !words.isEmpty else { continue }
            // "Guard #2", "Police Officer": every word generic (or a number) is not a name.
            let named = words.filter { !$0.allSatisfy(\.isNumber) }
            if named.isEmpty || named.allSatisfy({ generic.contains($0) }) { continue }
            let full = words.joined(separator: " ")
            if !out.contains(full) { out.append(full) }
            if words.count > 1, let first = words.first, first.filter(\.isLetter).count >= 3,
               !generic.contains(first), !everyday.contains(first), !out.contains(first) {
                out.append(first)
            }
        }
        return out
    }

    /// `name` (normalized) appears in `text` as a whole word or words.
    static func mentions(_ text: String, name: String) -> Bool {
        let n = normalize(name)
        guard !n.isEmpty else { return false }
        return (" " + normalize(text) + " ").contains(" " + n + " ")
    }

    /// The line on screen at `ms` in time-sorted cues: the last one that started by then and hasn't ended.
    static func cueIndex(_ cues: [Cue], at ms: Int64) -> Int? {
        var lo = 0, hi = cues.count
        while lo < hi {
            let mid = (lo + hi) / 2
            if cues[mid].startMs <= ms { lo = mid + 1 } else { hi = mid }
        }
        let i = lo - 1
        guard i >= 0, cues[i].endMs >= ms else { return nil }
        return i
    }
}

/// The first 15 billed cast members with character names, their names worked out once.
struct CharacterMatcher {
    let people: [(person: Person, names: [String])]

    init(cast: [Person]) {
        people = cast.prefix(CharacterCues.maxCast).compactMap { p in
            guard let r = p.role, !r.isEmpty else { return nil }
            let names = CharacterCues.candidates(r)
            return names.isEmpty ? nil : (p, names)
        }
    }

    var isEmpty: Bool { people.isEmpty }

    /// Everyone the line names, in billing order.
    func match(_ text: String) -> [Person] {
        let t = " " + CharacterCues.normalize(text) + " "
        guard t.count > 2 else { return [] }
        return people.filter { e in e.names.contains { t.contains(" " + $0 + " ") } }.map(\.person)
    }
}

/// When a card may show (positions in video milliseconds): never in the first 20 s or the last 10 %, one at a time,
/// 40 s apart, each person once; a card that has to wait is dropped once it is more than 60 s late.
struct WhoCardPlan {
    static let introMs: Int64 = 20_000
    static let endFraction = 0.10
    static let spacingMs: Int64 = 40_000
    static let lateMs: Int64 = 60_000
    static let queueMax = 3

    /// People already shown (this playback, and this title in the last 24 h).
    var shown: Set<Int> = []
    private(set) var lastAtMs: Int64?
    private(set) var queue: [(person: Person, atMs: Int64)] = []

    init(shown: Set<Int> = []) { self.shown = shown }

    /// Runs on the player's tick. `cueText` is a line that just came on screen (nil otherwise); `blocked` while the
    /// controls, a panel, picture in picture or another card are up. Returns the person to show now.
    mutating func tick(nowMs: Int64, durationMs: Int64, cueText: String?, matcher: CharacterMatcher, blocked: Bool) -> Person? {
        let inEnd = durationMs > 0 && Double(nowMs) >= Double(durationMs) * (1 - WhoCardPlan.endFraction)
        if nowMs < WhoCardPlan.introMs || inEnd { queue = []; return nil }
        // Too late, or a jump back before the line was seen.
        queue.removeAll { nowMs - $0.atMs > WhoCardPlan.lateMs || nowMs < $0.atMs - 1_000 }
        if let text = cueText {
            for p in matcher.match(text) where !shown.contains(p.id) && !queue.contains(where: { $0.person.id == p.id }) && queue.count < WhoCardPlan.queueMax {
                queue.append((p, nowMs))
            }
        }
        guard !blocked, !queue.isEmpty else { return nil }
        if let last = lastAtMs, nowMs >= last, nowMs - last < WhoCardPlan.spacingMs { return nil }
        let next = queue.removeFirst().person
        shown.insert(next.id)
        lastAtMs = nowMs
        return next
    }
}

/// People whose card already showed for a title in the last 24 hours (who-shown.json), so opening the same film
/// again doesn't repeat them. On this device only.
final class WhoSeenStore {
    static let keepMs: Int64 = 24 * 3600 * 1000
    let file: URL
    /// title key → person id → when shown (epoch ms).
    private(set) var seen: [String: [String: Int64]] = [:]

    init(file: URL) {
        self.file = file
        if let d = try? Data(contentsOf: file), let o = (try? JSONSerialization.jsonObject(with: d)) as? [String: Any] {
            for (k, v) in o {
                guard let m = v as? [String: Any] else { continue }
                var ids: [String: Int64] = [:]
                for (id, at) in m { if let n = at as? NSNumber { ids[id] = n.int64Value } }
                seen[k] = ids
            }
        }
    }

    /// Ids shown for `key` within the last 24 h.
    func recent(_ key: String, nowMs: Int64 = WhoSeenStore.now()) -> Set<Int> {
        Set((seen[key] ?? [:]).compactMap { nowMs - $0.value < WhoSeenStore.keepMs ? Int($0.key) : nil })
    }

    func record(_ key: String, id: Int, nowMs: Int64 = WhoSeenStore.now()) {
        seen[key, default: [:]][String(id)] = nowMs
        // Older entries go, so the file stays small.
        for (k, m) in seen {
            let kept = m.filter { nowMs - $0.value < WhoSeenStore.keepMs }
            seen[k] = kept.isEmpty ? nil : kept
        }
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let d = try? JSONSerialization.data(withJSONObject: seen) { try? d.write(to: file, options: .atomic) }
    }

    static func now() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }
}
