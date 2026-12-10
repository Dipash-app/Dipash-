import Foundation

/// Batch G: Your scenes (SceneText, moments with line and scene), Who's who cards (CharacterCues, WhoCardPlan) and
/// the whoCards setting.
func runBatchGTests() {
    // ---------- SceneText.capture ----------
    let cues = [
        Cue(startMs: 1_000, endMs: 2_000, text: "First."),
        Cue(startMs: 50_000, endMs: 52_000, text: "<i>Where are\nyou going?</i>"),
        Cue(startMs: 53_000, endMs: 54_000, text: "{\\an8}Home."),
        Cue(startMs: 58_000, endMs: 59_000, text: "Wait\\Nfor me."),
        Cue(startMs: 70_000, endMs: 71_000, text: "Later."),
    ]
    var cap = SceneText.capture(cues, atMs: 51_000)
    check(cap.line == "Where are you going?", "covering cue, tags and newline cleaned")
    cap = SceneText.capture(cues, atMs: 55_500)
    check(cap.line == "Home.", "nearest previous within 4 s, override block stripped")
    cap = SceneText.capture(cues, atMs: 63_500)
    check(cap.line == "", "nothing within 4 s")
    cap = SceneText.capture(cues, atMs: 59_000)
    check(cap.line == "Wait for me.", "ASS line break becomes a space")
    cap = SceneText.capture(cues, atMs: 60_000)
    check(cap.scene.map(\.ms) == [50_000, 53_000, 58_000, 70_000], "±10 s window, start included at the edge")
    check(cap.scene.first?.text == "Where are you going?" && cap.scene[1].text == "Home.", "scene texts cleaned")
    check(SceneText.capture([], atMs: 1000).line == "" && SceneText.capture([], atMs: 1000).scene.isEmpty, "no subtitles: empty")
    let many = (0..<30).map { Cue(startMs: Int64($0) * 1_000, endMs: Int64($0) * 1_000 + 900, text: "Line \($0)") }
    cap = SceneText.capture(many, atMs: 15_000)
    check(cap.scene.count == 12, "at most 12 scene lines")
    check(cap.scene.map(\.ms) == cap.scene.map(\.ms).sorted(), "scene in time order")
    check(cap.scene.contains { $0.ms == 15_000 } && cap.scene.allSatisfy { abs($0.ms - 15_000) <= 6_000 }, "the 12 nearest the moment")
    let long = String(repeating: "word ", count: 60)
    cap = SceneText.capture([Cue(startMs: 0, endMs: 5_000, text: long)], atMs: 1_000)
    check(cap.line.count == 140 && cap.line.hasSuffix("…"), "line cut to 140 characters")
    check(cap.scene.first.map { $0.text.count <= 140 } == true, "scene lines cut too")
    check(SceneText.capture([Cue(startMs: 0, endMs: 5_000, text: "{\\i1}<b>Hi</b>{\\i0}  there")], atMs: 100).line == "Hi there", "ASS overrides and bold")

    // ---------- Moment JSON ----------
    var m = Moment(key: "tt0111161", title: "The Shawshank Redemption", positionMs: 6_130_000, durationMs: 8_520_000)
    m.line = "Get busy living, or get busy dying."
    m.scene = [SceneLine(ms: 6_125_000, text: "I guess it comes down to a simple choice."), SceneLine(ms: 6_130_000, text: m.line)]
    let data = try! JSONSerialization.data(withJSONObject: m.json())
    let back = Moment.from(try! JSONSerialization.jsonObject(with: data) as! JSONObject)
    check(back == m, "moment with line and scene round trip")
    let plain = Moment(key: "tt1", title: "A", positionMs: 5_000)
    check(Moment.from(plain.json()) == plain, "moment without line or scene round trip")
    let old = #"{"id":"a1","key":"tt0816692:1:2","title":"Show · S1 E2","uri":"","origin":"Torrentio","positionMs":6130000,"durationMs":0,"note":"","createdAt":1700000000000,"extra":{"x":1}}"#
    let oldM = Moment.from(try! JSONSerialization.jsonObject(with: Data(old.utf8)) as! JSONObject)
    check(oldM?.line == "" && oldM?.scene.isEmpty == true && oldM?.positionMs == 6_130_000, "old moment JSON loads, unknown field ignored")
    check(oldM?.cardTitle == "1:42:10" && oldM?.cardDetail == "1:42:10 · S1 E2", "card title falls back to the time; episode in the detail")
    let android = #"{"id":"b","key":"tt1","title":"F","positionMs":65000,"line":"Hello.","scene":[{"ms":60000,"text":"Hi."},{"ms":"bad"},{"ms":65000,"text":"Hello."}]}"#
    let am = Moment.from(try! JSONSerialization.jsonObject(with: Data(android.utf8)) as! JSONObject)
    check(am?.scene.count == 2 && am?.cardTitle == "\u{201C}Hello.\u{201D}" && am?.cardDetail == "1:05", "Android moment: bad scene entries skipped, quoted line")
    var noted = plain
    noted.note = "The bit with the boat"
    check(noted.cardTitle == "The bit with the boat", "card title: the note without a line")
    let dir = FileManager.default.temporaryDirectory.appendingPathComponent("batchG-\(UUID().uuidString)", isDirectory: true)
    defer { try? FileManager.default.removeItem(at: dir) }
    let store = MomentStore(dir: dir)
    store.add(m)
    check(MomentStore(dir: dir).all.first?.scene.count == 2, "moments file keeps the scene")

    // ---------- CharacterCues ----------
    check(CharacterCues.candidates("Walter White") == ["walter white", "walter"], "full name and first word")
    check(CharacterCues.candidates("Marge Simpson (voice)") == ["marge simpson", "marge"], "(voice) removed")
    check(CharacterCues.candidates("Bruce Wayne / Batman") == ["bruce wayne", "bruce", "batman"], "split on /")
    check(CharacterCues.candidates("Guard #2").isEmpty && CharacterCues.candidates("Police Officer").isEmpty && CharacterCues.candidates("Himself").isEmpty, "generic names skipped")
    check(CharacterCues.candidates("Will Byers") == ["will byers"], "everyday first word skipped, full name kept")
    check(CharacterCues.candidates("Rose") == ["rose"], "a one-word full name is kept")
    check(CharacterCues.candidates("Al Capone") == ["al capone"], "first word under 3 letters skipped")
    check(CharacterCues.candidates("Dr. Emmett Brown") == ["dr emmett brown"], "Dr. not a first-word name")
    check(CharacterCues.candidates("Narrator (uncredited)").isEmpty, "uncredited narrator skipped")
    check(CharacterCues.candidates("Jack Torrance (uncredited)") == ["jack torrance", "jack"], "uncredited removed")
    check(CharacterCues.mentions("Where's Walter going?", name: "walter"), "whole word match with punctuation")
    check(CharacterCues.mentions("I saw RICK'S car", name: "rick"), "possessive matches, case-insensitive")
    check(!CharacterCues.mentions("Walterson is here", name: "walter"), "no match inside a word")
    check(CharacterCues.mentions("C'est Amélie!", name: "amelie") && CharacterCues.mentions("Amelie?", name: "Amélie"), "diacritics folded")
    check(CharacterCues.mentions("Mr. Walter White, sir", name: "walter white"), "full names as words")
    let cueList = [Cue(startMs: 0, endMs: 1_000, text: "a"), Cue(startMs: 2_000, endMs: 3_000, text: "b"), Cue(startMs: 5_000, endMs: 9_000, text: "c")]
    check(CharacterCues.cueIndex(cueList, at: 2_500) == 1 && CharacterCues.cueIndex(cueList, at: 4_000) == nil
          && CharacterCues.cueIndex(cueList, at: 9_000) == 2 && CharacterCues.cueIndex(cueList, at: -5) == nil, "the line on screen")

    func person(_ id: Int, _ name: String, _ role: String?) -> Person { Person(id: id, name: name, role: role, photo: nil) }
    var cast = [person(1, "Bryan Cranston", "Walter White"), person(2, "Aaron Paul", "Jesse Pinkman"), person(3, "Anna Gunn", "Skyler White"),
                person(4, "Extra", "Guard"), person(5, "No Role", nil)]
    cast += (6...20).map { person($0, "Actor \($0)", "Person\($0) Name") }
    cast.append(person(99, "Late Billing", "Hank Schrader"))
    let matcher = CharacterMatcher(cast: cast)
    check(matcher.match("Walter, where's Jesse?").map(\.id) == [1, 2], "both named, billing order")
    check(matcher.match("Skyler!").map(\.id) == [3] && matcher.match("The guard is here").isEmpty, "first name; generic role never matches")
    check(matcher.match("Hank is outside").isEmpty, "only the first 15 billed")
    check(matcher.match("Person15 said").map(\.id) == [15] && matcher.match("Person16 said").isEmpty, "15th billed is in, 16th is out")
    check(CharacterMatcher(cast: [person(1, "A", nil)]).isEmpty, "no characters: nothing to match")

    // ---------- WhoCardPlan ----------
    var plan = WhoCardPlan()
    let dur: Int64 = 6_000_000
    check(plan.tick(nowMs: 10_000, durationMs: dur, cueText: "Walter!", matcher: matcher, blocked: false) == nil, "nothing in the first 20 s")
    check(plan.tick(nowMs: 5_500_000, durationMs: dur, cueText: "Walter!", matcher: matcher, blocked: false) == nil, "nothing in the last 10 %")
    check(plan.tick(nowMs: 100_000, durationMs: dur, cueText: "Walter!", matcher: matcher, blocked: false)?.id == 1, "card for Walter")
    check(plan.tick(nowMs: 200_000, durationMs: dur, cueText: "Walter again", matcher: matcher, blocked: false) == nil, "once per session")
    check(plan.tick(nowMs: 110_000, durationMs: dur, cueText: "Jesse!", matcher: matcher, blocked: false) == nil, "40 s spacing: waits")
    check(plan.tick(nowMs: 130_000, durationMs: dur, cueText: nil, matcher: matcher, blocked: false) == nil, "still waiting")
    check(plan.tick(nowMs: 140_000, durationMs: dur, cueText: nil, matcher: matcher, blocked: false)?.id == 2, "shown after 40 s")
    var p2 = WhoCardPlan()
    _ = p2.tick(nowMs: 100_000, durationMs: dur, cueText: "Walter!", matcher: matcher, blocked: false)
    _ = p2.tick(nowMs: 105_000, durationMs: dur, cueText: "Skyler!", matcher: matcher, blocked: false)
    check(p2.tick(nowMs: 140_000, durationMs: dur, cueText: nil, matcher: matcher, blocked: true) == nil, "blocked: queued")
    check(p2.tick(nowMs: 166_000, durationMs: dur, cueText: nil, matcher: matcher, blocked: false) == nil && p2.queue.isEmpty, "more than 60 s late: dropped")
    var p3 = WhoCardPlan(shown: [1])
    check(p3.tick(nowMs: 100_000, durationMs: dur, cueText: "Walter and Jesse", matcher: matcher, blocked: false)?.id == 2, "shown in the last 24 h skipped")
    var p4 = WhoCardPlan()
    check(p4.tick(nowMs: 100_000, durationMs: 0, cueText: "Walter", matcher: matcher, blocked: false)?.id == 1, "unknown length: no end rule")

    // ---------- WhoSeenStore ----------
    let seenFile = dir.appendingPathComponent("who-shown.json")
    let seen = WhoSeenStore(file: seenFile)
    seen.record("tt0903747", id: 1, nowMs: 1_000_000)
    check(WhoSeenStore(file: seenFile).recent("tt0903747", nowMs: 1_000_000 + 3_600_000) == [1], "shown ids persist")
    check(WhoSeenStore(file: seenFile).recent("tt0903747", nowMs: 1_000_000 + WhoSeenStore.keepMs).isEmpty, "forgotten after 24 h")

    // ---------- whoCards setting ----------
    var s = AppSettings()
    check(s.whoCards == .slide, "Who's who on screen: card by default")
    s.whoCards = .ring
    check(s.portable(base: [:]).str("whoCards") == "ring", "whoCards exported")
    var t = AppSettings()
    t.apply(portable: ["whoCards": "off"])
    check(t.whoCards == .off, "whoCards applied")
    t.apply(portable: ["whoCards": "sparkles"])
    check(t.whoCards == .off, "unknown whoCards ignored")
    let decoded = try! JSONDecoder().decode(AppSettings.self, from: JSONEncoder().encode(s))
    check(decoded.whoCards == .ring, "whoCards saved with the settings")
    check(try! JSONDecoder().decode(AppSettings.self, from: Data("{}".utf8)).whoCards == .slide, "old settings file: card")
}
