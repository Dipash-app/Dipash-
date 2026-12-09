import Foundation

/// Find a line and Ask the Movie: reading subtitle files, searching them, and what the model is given.
func runDialogueTests() async {
    // ---------- SRT ----------
    let srt = """
    \u{FEFF}1
    00:00:01,000 --> 00:00:03,500
    <i>Hello there,</i> General.

    2
    00:00:04,000 --> 00:00:06,000 X1:10 X2:20
    {\\an8}- Where's the café?
    - Over &amp; out &#233;!

    3
    00:01:02,345 --> 00:01:04,000
    Line three
    4
    00:01:05,000 --> 00:01:06,000
    Missing blank line before me
    """.replacingOccurrences(of: "\n", with: "\r\n")
    let s = DialogueIndex.parse(srt)
    check(s.count == 4, "srt count \(s.count)")
    check(s.first == Cue(startMs: 1_000, endMs: 3_500, text: "Hello there, General."), "srt first \(String(describing: s.first))")
    check(s.count > 1 && s[1].text == "- Where's the café? - Over & out é!" && s[1].endMs == 6_000, "srt tags, entities, dashes \(s.count > 1 ? s[1].text : "")")
    check(s.count > 2 && s[2].startMs == 62_345 && s[2].text == "Line three", "srt third keeps no number \(s.count > 2 ? s[2].text : "")")
    check(s.count > 3 && s[3].text == "Missing blank line before me", "srt without blank")

    // ---------- WebVTT ----------
    let vtt = """
    WEBVTT
    Kind: captions

    NOTE this is a comment
    with two lines

    intro
    00:05.250 --> 00:07.000 align:start position:10%
    <v Roger>We <c.yellow>meet</c> again</v>

    1:00:00.000 --> 1:00:02.000
    <00:00:01.000>Later &lt;line&gt;
    """
    let v = DialogueIndex.parse(vtt)
    check(v == [Cue(startMs: 5_250, endMs: 7_000, text: "We meet again"), Cue(startMs: 3_600_000, endMs: 3_602_000, text: "Later <line>")], "vtt \(v)")

    // ---------- ASS ----------
    let ass = """
    [Script Info]
    Title: x

    [V4+ Styles]
    Format: Name, Fontname
    Style: Default,Arial

    [Events]
    Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
    Dialogue: 0,0:00:10.50,0:00:12.00,Default,Bob,0,0,0,,{\\i1}Hi,\\Nthere{\\i0}
    Dialogue: 0,0:00:10.50,0:00:12.00,Default,Bob,0,0,0,,{\\i1}Hi,\\Nthere{\\i0}
    Dialogue: 0,0:00:02.00,0:00:03.00,Sign,,0,0,0,,{\\p1}m 0 0 l 100 0
    Comment: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,not shown
    Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,First\\hline
    """
    let a = DialogueIndex.parse(ass)
    check(a == [Cue(startMs: 1_000, endMs: 2_000, text: "First line"), Cue(startMs: 10_500, endMs: 12_000, text: "Hi, there")], "ass \(a)")
    let ssa = "[Events]\nFormat: Marked, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\nDialogue: Marked=0,0:00:01.00,0:00:02.00,*Default,NTP,0000,0000,0000,,Old style"
    check(DialogueIndex.parse(ssa) == [Cue(startMs: 1_000, endMs: 2_000, text: "Old style")], "ssa")

    // ---------- Times and encodings ----------
    check(DialogueIndex.time("01:02:03,456") == 3_723_456 && DialogueIndex.time("02:03.4") == 123_400 && DialogueIndex.time("0:00:01.23") == 1_230, "times")
    check(DialogueIndex.time("abc") == nil && DialogueIndex.time("00:61,000") == nil && DialogueIndex.time("1") == nil, "bad times")
    check(DialogueIndex.timing("00:00:05,000 --> 00:00:04,000")! == (5_000, 5_000), "end not before start")
    check(DialogueIndex.parse("not a subtitle file\nat all").isEmpty && DialogueIndex.parse("").isEmpty, "garbage")
    let latin = Data("1\n00:00:01,000 --> 00:00:02,000\nCaf".utf8) + Data([0xE9]) + Data("\n".utf8)
    check(DialogueIndex.parse(data: latin).first?.text == "Café", "windows-1252 file")
    check(DialogueIndex.windows1252(Data([0x93, 0x48, 0x94, 0x96])) == "\u{201C}H\u{201D}\u{2013}", "windows-1252 quotes")
    let utf16 = "1\n00:00:01,000 --> 00:00:02,000\nnaïve\n".data(using: .utf16)!
    check(DialogueIndex.parse(data: utf16).first?.text == "naïve", "utf-16 file")

    // ---------- Normalise and search ----------
    check(DialogueIndex.normalize("  Don't GO, Café-Owner!! ") == "dont go cafe owner", "normalize \(DialogueIndex.normalize("  Don't GO, Café-Owner!! "))")
    check(DialogueIndex.normalize("Ｆｕｌｌ width") == "full width", "normalize width")
    let cues = [Cue(startMs: 1_000, endMs: 2_000, text: "Où est le café?"), Cue(startMs: 5_000, endMs: 6_000, text: "I don't know, Sam."),
                Cue(startMs: 9_000, endMs: 10_000, text: "Sam knows where the CAFE is"), Cue(startMs: 12_000, endMs: 13_000, text: "Nothing here")]
    let idx = DialogueIndex(cues)
    check(idx.search("cafe").map(\.startMs) == [1_000, 9_000], "accent and case insensitive")
    check(idx.search("sam cafe").map(\.startMs) == [9_000], "all words, any order")
    check(idx.search("dont").map(\.startMs) == [5_000] && idx.search("don't").map(\.startMs) == [5_000], "punctuation ignored")
    check(idx.search("know sam").map(\.startMs) == [5_000, 9_000], "time order")
    check(idx.search("s").isEmpty && idx.search("  ").isEmpty && idx.search("?!").isEmpty, "two letters at least")
    check(idx.search("sa", limit: 1).count == 1, "limit")
    let many = (0..<80).map { Cue(startMs: Int64($0) * 1000, endMs: Int64($0) * 1000 + 500, text: "line \($0)") }
    check(DialogueIndex.search(many, "line").count == 50, "up to 50")

    // ---------- Highlight ----------
    let seg = DialogueIndex.segments("Où est le café, Sam?", query: "cafe sam")
    check(seg.map(\.text).joined() == "Où est le café, Sam?", "segments keep the text")
    check(seg.filter(\.match).map(\.text) == ["café", "Sam"], "segments match \(seg)")
    check(DialogueIndex.segments("Hello", query: "x").count == 1 && DialogueIndex.segments("Hello", query: "zz").first?.match == false, "segments no match")
    check(DialogueIndex.segments("aaa", query: "aa aa").filter(\.match).count == 1, "segments overlap merged")

    // ---------- Ask the Movie: only what has been said ----------
    let film = (0..<400).map { i in Cue(startMs: Int64(i) * 10_000, endMs: Int64(i) * 10_000 + 4_000, text: "Line number \(i) said by someone in the film, with a few more words after it.") }
    let now: Int64 = 2_000_000
    let seen = AskContext.before(film, nowMs: now)
    check(seen.count == 201 && seen.allSatisfy { $0.startMs <= now }, "before: nothing after now")
    check(AskContext.before(film, nowMs: -1).isEmpty, "before the first line")

    let q = AskContext.question("  Who's who?  ")
    check(q == "Who's who?" && AskContext.question(String(repeating: "a", count: 999)).count == AskContext.maxQuestionChars, "question trimmed")
    let short = Array(film.prefix(20))
    check(AskContext.split(short, room: AskContext.room(question: q)) == AskContext.Split(chunks: [], recent: short), "short: all word for word")

    let sp = AskContext.split(seen, room: AskContext.room(question: q))
    let recentLen = AskContext.text(sp.recent).count
    check(!sp.chunks.isEmpty && recentLen <= AskContext.recentChars && recentLen > AskContext.recentChars - 60, "recent window \(recentLen)")
    check(sp.chunks.flatMap { $0 } + sp.recent == seen, "chunks + recent are every line, in order")
    check(sp.chunks.dropLast().allSatisfy { AskContext.text($0).count <= AskContext.chunkChars && AskContext.text($0).count > AskContext.chunkChars - 200 }, "chunk sizes")
    // Later on, finished parts stay the same (their summaries are reused).
    let later = AskContext.split(AskContext.before(film, nowMs: 3_000_000), room: AskContext.room(question: q))
    let lastI = max(0, sp.chunks.count - 1)
    guard !sp.chunks.isEmpty, later.chunks.count > lastI else { check(false, "film long enough to chunk"); return }
    check(AskContext.chunkKey(video: "tt1", index: lastI, chunk: sp.chunks[lastI]) != AskContext.chunkKey(video: "tt1", index: lastI, chunk: later.chunks[lastI])
          || sp.chunks[lastI] == later.chunks[lastI], "growing part gets a new key")
    check(later.chunks.count >= sp.chunks.count && later.chunks[0] == sp.chunks[0], "finished parts are stable")
    check(AskContext.chunkKey(video: "tt1", index: 0, chunk: sp.chunks[0]) == AskContext.chunkKey(video: "tt1", index: 0, chunk: later.chunks[0]), "stable key")
    check(AskContext.chunks([Cue(startMs: 0, endMs: 0, text: String(repeating: "x", count: 9_000)), Cue(startMs: 1, endMs: 1, text: "y")], size: 5_000).count == 2, "long line alone")
    let one = [Cue(startMs: 0, endMs: 1, text: String(repeating: "z", count: 20_000))]
    let oneSplit = AskContext.split(one, room: 1_000)
    check(oneSplit.chunks.isEmpty && oneSplit.recent == one && AskContext.recentText(oneSplit.recent, limit: 3_500).count == 3_500, "one huge line is cut")

    // ---------- Fitting summaries ----------
    let recent = AskContext.recentText(sp.recent, limit: AskContext.recentChars)
    let budget = AskContext.summaryBudget(recent: recent, question: q)
    check(budget > 4_000 && budget < AskContext.maxPromptChars, "summary budget \(budget)")
    var merges = 0
    let fits = await AskContext.compact(["a", "", "b"], budget: 1_000) { _ in merges += 1; return "m" }
    check(fits == ["a", "b"] && merges == 0, "fits: no merge")
    let big = (0..<20).map { "Summary \($0) " + String(repeating: "w", count: 580) }
    let merged = await AskContext.compact(big, budget: 6_000) { parts in merges += 1; return "M(\(parts.count)) " + String(repeating: "m", count: 500) }
    let total = merged.reduce(0) { $0 + $1.count + 5 }
    check(total <= 6_000 && merges > 0 && merged.last == big.last, "merged oldest first \(merged.count) \(total)")
    check(merged.first?.hasPrefix("M(") == true, "oldest became one")
    let cut = await AskContext.compact([String(repeating: "q", count: 9_000)], budget: 1_000) { _ in "" }
    check(cut.count == 1 && cut[0].count <= 1_000, "single summary cut")

    // ---------- The prompt ----------
    let p = AskContext.prompt(summaries: ["One.", "Two."], recent: "Hi.\nBye.", question: q)
    check(p.contains("1. One.\n2. Two.") && p.contains("word for word:\nHi.\nBye.") && p.hasSuffix("Question: Who's who?"), "prompt layout")
    check(!AskContext.prompt(summaries: [], recent: "x", question: q).contains("summarised"), "prompt without summaries")
    check(AskContext.instructions.contains("The dialogue so far doesn't say.") && AskContext.instructions.contains("120 words"), "instructions")
    let full = AskContext.prompt(summaries: merged, recent: recent, question: q)
    check(full.count + AskContext.instructions.count <= AskContext.maxPromptChars, "whole prompt fits \(full.count + AskContext.instructions.count)")
    check(!full.contains("Line number 201 ") && full.contains("Line number 200 "), "prompt has nothing after now")
}
