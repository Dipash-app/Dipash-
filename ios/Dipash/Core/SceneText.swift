import Foundation

/// One subtitle line kept with a saved moment ("scene" in moments.json: {"ms": …, "text": …}).
struct SceneLine: Hashable, Sendable {
    var ms: Int64
    var text: String
}

/// Batch G (Your scenes): the words on screen when a moment is saved, from the subtitle lines the player already
/// read (DialogueIndex). Pure; the same rules as Android's SceneText.
enum SceneText {
    /// The longest a saved line (and each scene line) is kept.
    static let lineMax = 140
    /// No line on screen: the nearest line that started up to this long before.
    static let lookBackMs: Int64 = 4_000
    /// The scene: lines starting from this long before to this long after the moment.
    static let windowMs: Int64 = 10_000
    static let sceneMax = 12

    /// The line on screen at `atMs` (else the nearest one that started in the 4 s before) and the lines around it.
    /// Both empty when there are no subtitle lines.
    static func capture(_ cues: [Cue], atMs: Int64) -> (line: String, scene: [SceneLine]) {
        guard !cues.isEmpty else { return ("", []) }
        // The newest line that covers the moment; else the newest that started within the look-back.
        let covering = cues.last { $0.startMs <= atMs && $0.endMs >= atMs && !clean($0.text).isEmpty }
        let recent = cues.last { $0.startMs <= atMs && $0.startMs >= atMs - lookBackMs && !clean($0.text).isEmpty }
        let line = (covering ?? recent).map { clean($0.text) } ?? ""

        let around = cues.filter { $0.startMs >= atMs - windowMs && $0.startMs <= atMs + windowMs }
            .map { SceneLine(ms: $0.startMs, text: clean($0.text)) }
            .filter { !$0.text.isEmpty }
        var scene = around
        if scene.count > sceneMax {
            // The 12 closest to the moment, back in time order.
            scene = Array(around.enumerated().sorted { a, b in
                let da = abs(a.element.ms - atMs), db = abs(b.element.ms - atMs)
                return da != db ? da < db : a.offset < b.offset
            }.prefix(sceneMax)).sorted { $0.offset < $1.offset }.map(\.element)
        }
        return (line, scene)
    }

    /// The words saved with a moment at `positionMs` (the time on screen). Cue times are the file's; with Subtitle
    /// timing moved by `shiftMs`, the screen shows them at time + shift, and the saved lines keep the screen's times.
    /// No subtitle lines (none chosen, or the file couldn't be read): empty, and the moment is saved without words.
    static func momentWords(_ cues: [Cue], positionMs: Int64, shiftMs: Int64) -> (line: String, scene: [SceneLine]) {
        guard !cues.isEmpty else { return ("", []) }
        let cap = capture(cues, atMs: positionMs - shiftMs)
        return (cap.line, cap.scene.map { SceneLine(ms: max(0, $0.ms + shiftMs), text: $0.text) })
    }

    /// Tags (<i>, <font>), override blocks ({\an8}, {\i1}), ASS line breaks (\N, \n, \h) and newlines become plain
    /// text on one line; at most 140 characters (a cut line ends with "…").
    static func clean(_ raw: String) -> String {
        let unbroken = raw.replacingOccurrences(of: "\\N", with: " ").replacingOccurrences(of: "\\n", with: " ")
            .replacingOccurrences(of: "\\h", with: " ")
        let s = DialogueIndex.clean(unbroken)
        return cut(s, lineMax)
    }

    static func cut(_ s: String, _ max: Int) -> String {
        guard s.count > max else { return s }
        let head = String(s.prefix(max - 1)).trimmingCharacters(in: .whitespaces)
        return head + "…"
    }
}
