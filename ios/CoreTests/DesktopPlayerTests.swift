import Foundation

/// The Mac test version: player keys, loudness, one-tap's 4K choice on this Mac, when the place is saved.
func runDesktopPlayerTests() {
    // ---------- Keys ----------
    func key(_ code: UInt16, _ chars: String? = nil, full: Bool = false, cmd: Bool = false) -> DesktopKey? {
        DesktopKeys.action(keyCode: code, characters: chars, fullScreen: full, commandLike: cmd)
    }
    check(key(DesktopKeys.space, " ") == .playPause, "space plays and pauses")
    check(key(DesktopKeys.left) == .back && key(DesktopKeys.right) == .forward, "left and right skip")
    check(key(DesktopKeys.up) == .louder && key(DesktopKeys.down) == .quieter, "up and down change the volume")
    check(key(3, "f") == .fullScreen && key(3, "F") == .fullScreen, "f toggles full screen")
    check(key(14, "f") == .fullScreen, "f by the letter, wherever the key is")
    check(key(3, "e") == nil, "other letters do nothing")
    check(key(DesktopKeys.escape, full: true) == .leaveFullScreen, "esc leaves full screen")
    check(key(DesktopKeys.escape, full: false) == nil, "esc in a window is left to the system")
    check(key(DesktopKeys.space, " ", cmd: true) == nil && key(3, "f", cmd: true) == nil, "command keys go to the menus")
    var s = AppSettings()
    check(DesktopKeys.skipSeconds(s) == 10, "skip 10 s by default")
    s.seekStep = 30
    check(DesktopKeys.skipSeconds(s) == 30, "skip follows the seek step")
    s.seekStep = 1
    check(DesktopKeys.skipSeconds(s) == 5, "skip at least 5 s")

    // ---------- Volume ----------
    check(DesktopVolume.next(100, louder: true) == 110 && DesktopVolume.next(100, louder: false) == 90, "volume steps")
    check(DesktopVolume.next(200, louder: true) == 200 && DesktopVolume.next(5, louder: false) == 0, "volume clamps")
    check(DesktopVolume.label(0) == "Muted" && DesktopVolume.label(120) == "Volume 120 %", "volume label")
    var b = AppSettings()
    check(DesktopVolume.start(b) == 100, "normal loudness")
    b.boost = 50
    check(DesktopVolume.start(b) == 150, "boost adds")
    b.boost = 500
    check(DesktopVolume.start(b) == 200, "boost clamps")

    // ---------- 4K on this Mac ----------
    let plain = AppSettings()
    check(!plain.oneTap4K, "1080p by default")
    check(DesktopQuality.applied(plain, allow4K: false) == nil, "already 1080p: nothing to change")
    check(DesktopQuality.applied(plain, allow4K: true)?.oneTap4K == true, "4K allowed on this Mac")
    var from = AppSettings()
    from.oneTap4K = true
    let back = DesktopQuality.applied(from, allow4K: false)
    check(back?.oneTap4K == false, "a restored 4K choice goes back to this Mac's 1080p")
    check(back.map { var c = $0; c.oneTap4K = true; return c == from } == true, "only the 4K rule changes")

    // ---------- Saving the place ----------
    check(!DesktopResume.due(lastSavedMs: 0, nowMs: 9_999) && DesktopResume.due(lastSavedMs: 0, nowMs: 10_000), "saved every 10 s")
    check(DesktopResume.due(lastSavedMs: 60_000, nowMs: 5_000), "saved after seeking back")

    // ---------- Window title ----------
    check(DesktopTitle.line(title: "Heat", episodeLine: nil) == "Heat", "film title")
    check(DesktopTitle.line(title: "Dark", episodeLine: "S1 E2 · Lies") == "Dark · S1 E2 · Lies", "episode title")
    check(DesktopTitle.line(title: "Dark", episodeLine: "") == "Dark", "empty episode line")

    // ---------- Stopped: the end or a failure ----------
    check(DesktopStop.outcome(sawError: false, positionMs: 50_000, seekPending: false) == .ended, "stopped after playing is the end")
    check(DesktopStop.outcome(sawError: true, positionMs: 50_000, seekPending: false) == .failed, "an error is a failure")
    check(DesktopStop.outcome(sawError: false, positionMs: 0, seekPending: false) == .failed, "nothing played is a failure")
    check(DesktopStop.outcome(sawError: false, positionMs: 3_000_000, seekPending: true) == .failed, "stopped before the resume seek is a failure")
}
