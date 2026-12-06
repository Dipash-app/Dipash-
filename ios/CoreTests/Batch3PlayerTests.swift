import Foundation

@MainActor
func runBatch3PlayerTests() {
    // ---------- Speed ----------
    check(PlayerSpeed.clamp(1.234) == 1.25 && PlayerSpeed.clamp(9) == 3 && PlayerSpeed.clamp(0.1) == 0.25, "speed clamp")
    check(PlayerSpeed.label(1) == "1.0×" && PlayerSpeed.label(1.25) == "1.25×" && PlayerSpeed.label(1.5) == "1.5×", "speed label")
    check(SpeedPresets.add([], 1) == nil && SpeedPresets.add([1.25], 1.25) == nil && SpeedPresets.add([1.25, 1.5], 0.75) == [0.75, 1.25, 1.5], "speed presets add")
    check(SpeedPresets.add([0.75, 1.25, 1.5], 2) == nil, "speed presets full")
    check(SpeedPresets.next([1.25, 1.5], current: 1) == 1.25 && SpeedPresets.next([1.25, 1.5], current: 1.5) == 1 && SpeedPresets.next([1.25], current: 0.6) == 1, "speed cycle")
    check(SpeedPresets.clean([1, 1.5, 1.5, 2, 0.75, 1.25]) == [0.75, 1.25, 1.5], "speed presets clean")

    // ---------- Seeking ----------
    check(PlayerMath.seekTarget(5_000, -10_000, 100_000) == 0 && PlayerMath.seekTarget(99_000, 10_000, 100_000) == 99_500, "seek target")
    check(PlayerMath.seekLabel(30_000) == "+30 s" && PlayerMath.seekLabel(-10_000) == "−10 s", "seek label")
    check(PlayerMath.clock(3_723_000) == "1:02:03" && PlayerMath.clock(65_000) == "1:05" && PlayerMath.preciseClock(65_042) == "1:05.042", "clock")
    check(SwipeSeek.offset(1, durationMs: 3_600_000) == 90_000 && SwipeSeek.offset(-0.5, durationMs: 60_000) == -30_000, "swipe offset")
    check(SwipeSeek.target(10_000, -30_000, durationMs: 100_000) == 0 && SwipeSeek.target(90_000, 30_000, durationMs: 100_000) == 100_000, "swipe target")
    check(SwipeSeek.label(45_000) == "+0:45" && SwipeSeek.label(-70_000) == "−1:10", "swipe label")
    var h = SeekHistory()
    h.record(from: 100_000, to: 105_000)
    h.record(from: 100_000, to: 400_000)
    h.record(from: 102_000, to: 500_000)
    h.record(from: 600_000, to: 10_000)
    check(h.positions == [600_000, 102_000], "seek history \(h.positions)")

    // ---------- Taps ----------
    var taps = TapTracker()
    check(taps.onTap(0, forward: true) == .wait, "first tap waits")
    check(!taps.confirmSingle(100) && taps.confirmSingle(400), "lone tap confirmed after 350 ms")
    check(taps.onTap(1_000, forward: false) == .wait && taps.onTap(1_200, forward: false) == .seek(forward: false), "double tap seeks")
    check(taps.onTap(1_700, forward: false) == .seek(forward: false), "streak tap seeks at once")
    check(taps.onTap(3_000, forward: true) == .wait, "streak ends")

    // ---------- Picture ----------
    check(PictureMode.fit.next == .fill && PictureMode.stretch.next == .fit && PictureMode.wide.next == .fit, "fit cycle")
    check(PictureMode.fill.vlcCrop(screenW: 844, screenH: 390) == "844:390" && PictureMode.fit.vlcCrop(screenW: 1, screenH: 1) == nil, "fill crop")
    check(PictureMode.stretch.vlcAspect(screenW: 844, screenH: 390) == "844:390" && PictureMode.classic.vlcAspect(screenW: 1, screenH: 1) == "4:3", "aspect")
    check(PictureMode.custom.viewScale(custom: 9) == 4 && PictureMode.zoom.viewScale(custom: 1) == 1.25, "view scale")
    check(PictureMode.clampPan(500, size: 400, scale: 2) == 200 && PictureMode.clampPan(-50, size: 400, scale: 1) == 0, "pan clamp")
    check(SwipeDownAction.counts(dy: 60, height: 390) && !SwipeDownAction.counts(dy: 50, height: 390), "swipe down distance")

    // ---------- A-B, sync, frames, trail ----------
    var ab = AbRepeat()
    check(ab.press(10_000) == "A set" && ab.press(10_500).hasPrefix("B must") && ab.press(20_000) == "Repeating A-B", "ab press")
    check(ab.loopTarget(20_000) == 10_000 && ab.loopTarget(15_000) == nil && ab.loopTarget(5_000) == 10_000, "ab loop")
    ab.setA(19_500)
    check(ab.b == nil && ab.a == 19_500, "ab setA drops close B")
    var ear = SyncByEar()
    ear.subtitle(10_000)
    check(ear.correctionMs() == nil, "sync needs both")
    ear.speech(12_500)
    check(ear.correctionMs() == 2_500, "sync later")
    ear.speech(50_000)
    check(ear.correctionMs() == nil, "sync too far apart")
    check(SubtitleDelay.add(29_900, 1_000) == 30_000 && SubtitleDelay.add(0, -100) == -100, "delay clamp")
    check(PlayerMath.delayLabel(0) == "0.0 s" && PlayerMath.delayLabel(-1500) == "-1.5 s" && PlayerMath.delayLabel(400) == "+0.4 s", "delay label")
    check(FrameStep.target(1_000, frames: 1, fps: 25, durationMs: 0) == 1_040 && FrameStep.target(10, frames: -10, fps: 0, durationMs: 0) == 0, "frame step")
    var trail = WatchTrail()
    for i in 0..<20 { trail.sample(Int64(i) * 5_000) }
    check(trail.ago(30_000) == 65_000 && trail.ago(900_000) == nil, "watch trail")
    check(Bookmarks.add([10_000, 50_000], 11_000) == [11_000, 50_000], "bookmarks merge")

    // ---------- Corner pill and countdown ----------
    let mk = PlaybackMarkers(chapters: [Chapter(startMs: 0, title: "Intro"), Chapter(startMs: 60_000, title: "Part 1"), Chapter(startMs: 2_500_000, title: "Credits")], durationMs: 2_700_000)
    check(CornerLogic.at(mk, positionMs: 10_000, durationMs: 2_700_000, hasNext: true) == .skip(Segment(kind: .intro, startMs: 0, endMs: 60_000)), "corner intro")
    check(CornerLogic.at(mk, positionMs: 2_600_000, durationMs: 2_700_000, hasNext: true) == .next, "corner credits next")
    check(CornerLogic.at(mk, positionMs: 1_000_000, durationMs: 2_700_000, hasNext: true) == nil, "corner middle")
    let plain = PlaybackMarkers(chapters: [], durationMs: 1_000_000)
    check(CornerLogic.at(plain, positionMs: 920_000, durationMs: 1_000_000, hasNext: true) == .next && CornerLogic.at(plain, positionMs: 920_000, durationMs: 1_000_000, hasNext: false) == nil, "corner near end")
    check(!NextCountdown.eligible(markers: mk, positionMs: 2_600_000, durationMs: 2_700_000, playing: true, on: false, dismissed: false, sleepBlocks: false), "countdown off by default")
    check(NextCountdown.eligible(markers: mk, positionMs: 2_600_000, durationMs: 2_700_000, playing: true, on: true, dismissed: false, sleepBlocks: false), "countdown at credits")
    check(!NextCountdown.eligible(markers: plain, positionMs: 900_000, durationMs: 1_000_000, playing: true, on: true, dismissed: false, sleepBlocks: false)
          && NextCountdown.eligible(markers: plain, positionMs: 990_000, durationMs: 1_000_000, playing: true, on: true, dismissed: false, sleepBlocks: false), "countdown at the end")
    check(AppSettings().nextCountdown == false, "countdown setting off")

    // ---------- Age plate ----------
    var age = AgeSchedule()
    check(age.update(now: 0, canShow: false) == 0, "age waits for picture")
    check(age.update(now: 1_000, canShow: true) == 6_000, "age shows 6 s")
    check(age.update(now: 3_000, canShow: false) == 0 && age.left == 4_000, "age hidden by controls keeps the rest")
    check(age.update(now: 9_000, canShow: true) == 4_000, "age comes back")
    check(age.update(now: 13_000, canShow: true) == 0, "age done")

    // ---------- Headphones ----------
    var hp = HeadphoneResume()
    hp.onUnplugPause(0)
    check(hp.shouldResume(now: 60_000, headphoneConnected: true, stillPaused: true), "headphones back resume")
    hp.onUnplugPause(0)
    hp.onUserChoice()
    check(!hp.shouldResume(now: 1_000, headphoneConnected: true, stillPaused: true), "user choice cancels")
    hp.onUnplugPause(0)
    check(!hp.shouldResume(now: 700_000, headphoneConnected: true, stillPaused: true), "too late")

    // ---------- Headers ----------
    let ho = PlayerHeaders.vlcOptions(["User-Agent": "Dipash/1\n", "Referer": "https://a.example/", "X-Token": "t"])
    check(ho == [":http-referrer=https://a.example/", ":http-user-agent=Dipash/1"], "vlc header options \(ho)")
    check(PlayerHeaders.unsupported(["user-agent": "a", "Cookie": "b"]) == ["Cookie"], "unsupported headers")

    // ---------- Diagnostics ----------
    check(PlayerDiagnostics.fourcc(0x3436_3268) == "h264" && PlayerDiagnostics.codec("h264") == "H.264" && PlayerDiagnostics.codec("hvc1") == "HEVC", "fourcc")
    check(PlayerDiagnostics.bitrate(12_300_000) == "12.3 Mbps" && PlayerDiagnostics.bitrate(640_000) == "640 kbps" && PlayerDiagnostics.bitrate(0) == "—", "bitrate")
    check(PlayerDiagnostics.dropped(1, 99) == "1 of 100 (1.0%)" && PlayerDiagnostics.channels(6) == "5.1", "dropped, channels")
    check(PlayerDiagnostics.host(URL(string: "https://cdn.example.com/a?key=secret")!) == "cdn.example.com", "host only")
    check(PlayerDiagnostics.fps(23.976) == "23.976 fps" && PlayerDiagnostics.fps(24) == "24 fps", "fps")

    // ---------- Sound ----------
    check(EqCurve.vlcGains(preset: .flat, bass: 0, dialogue: false) == nil, "flat eq off")
    let movie = EqCurve.vlcGains(preset: .movie, bass: 50, dialogue: false)!
    check(movie.count == 10 && movie[0] == 7 && movie[4] == 2 && movie[9] == 1, "movie eq \(movie)")
    let voice = EqCurve.vlcGains(preset: .voice, bass: 0, dialogue: true)!
    check(voice[0] == -6 && voice[5] == 8, "voice + dialogue \(voice)")

    // ---------- Settings ----------
    let old = try! JSONDecoder().decode(AppSettings.self, from: Data(#"{"seekStep":15,"autoplayNext":true,"pictureMode":"Nope","speedPresets":[1,1.5]}"#.utf8))
    check(old.seekStep == 15 && !old.nextCountdown && old.pictureMode == .fit && old.speedPresets == [1.5] && old.swipeSeek && old.swipeDown == .off, "old settings load with player defaults")
    var ps = AppSettings(); ps.pictureMode = .fill; ps.eqPreset = .music; ps.bookmarks = ["tt1": [1000]]; ps.showSpeed = ["tt1": 1.25]
    let back = try! JSONDecoder().decode(AppSettings.self, from: JSONEncoder().encode(ps))
    check(back.pictureMode == .fill && back.eqPreset == .music && back.bookmarks["tt1"] == [1000] && back.showSpeed["tt1"] == 1.25, "player settings round trip")

    // ---------- Who's in this ----------
    let castJson = (try! JSONSerialization.jsonObject(with: Data(#"{"cast":[{"id":1,"name":"A","character":"Hero","profile_path":"/a.jpg"},{"id":2,"name":"B"}],"guest_stars":[{"id":2,"name":"B"},{"id":3,"name":"G","character":"Guest"}]}"#.utf8))) as! JSONObject
    let people = Tmdb.parseCast(castJson)
    check(people.map(\.id) == [1, 2, 3] && people[2].role == "Guest" && people[0].photo == "https://image.tmdb.org/t/p/w185/a.jpg", "episode cast with guests")

    // ---------- Invisible Assistant ----------
    let af = FileManager.default.temporaryDirectory.appendingPathComponent("dipash-assistant-\(UUID().uuidString).json")
    let a = AssistantStore(file: af)
    a.recordAudio(title: "A", language: "hi"); a.recordAudio(title: "B", language: "hi")
    check(a.learnedAudio() == nil, "two titles aren't enough")
    a.recordAudio(title: "C", language: "hi-IN")
    check(a.learnedAudio() == "hi", "three titles learned")
    a.recordAudio(title: "C", language: "en")
    check(a.learnedAudio() == nil, "a different pick breaks it")
    for t in ["A", "B", "C"] { a.recordSpeed(title: t, speed: 1.25) }
    check(a.learnedSpeed() == 1.25, "speed learned")
    a.recordSkip(show: "Show", kind: "intro")
    check(!a.autoSkip(show: "Show", kind: "intro"), "one skip")
    a.recordSkip(show: "Show", kind: "intro")
    check(a.autoSkip(show: "Show", kind: "intro"), "two skips learned")
    let again = AssistantStore(file: af)
    check(again.autoSkip(show: "Show", kind: "intro") && again.learnedSpeed() == 1.25, "assistant persisted")
    check(again.summary(languageName: { $0 }).contains("Show: intro skipped"), "assistant summary \(again.summary(languageName: { $0 }))")
    again.resetSkip(show: "Show", kind: "intro")
    check(!again.autoSkip(show: "Show", kind: "intro"), "reset skip")
    again.forget()
    check(AssistantStore(file: af).state == AssistantStore.State(), "forget")
    try? FileManager.default.removeItem(at: af)
}
