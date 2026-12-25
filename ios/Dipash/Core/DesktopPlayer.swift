import Foundation

// The Mac test version's player and preferences (DipashMac). Pure rules, so they are tested on Linux with the rest
// of Core; the window, VLC and AppKit parts live in ios/DipashMac.

/// What a key does in the Mac player.
enum DesktopKey: Equatable {
    case playPause, back, forward, louder, quieter, fullScreen, leaveFullScreen
}

enum DesktopKeys {
    // macOS virtual key codes. These keys sit in the same place on every keyboard layout.
    static let space: UInt16 = 49
    static let left: UInt16 = 123
    static let right: UInt16 = 124
    static let down: UInt16 = 125
    static let up: UInt16 = 126
    static let escape: UInt16 = 53

    /// Space play/pause, Left/Right skip, Up/Down volume, F full screen, Esc leaves full screen (only when in it,
    /// so Esc in a window still reaches the system). Keys held with Command, Control or Option are left to the menus.
    static func action(keyCode: UInt16, characters: String?, fullScreen: Bool, commandLike: Bool) -> DesktopKey? {
        if commandLike { return nil }
        switch keyCode {
        case space: return .playPause
        case left: return .back
        case right: return .forward
        case up: return .louder
        case down: return .quieter
        case escape: return fullScreen ? .leaveFullScreen : nil
        default: break
        }
        // F by the letter typed, not the key's place (it moves on some layouts).
        if characters?.lowercased() == "f" { return .fullScreen }
        return nil
    }

    /// The skip for Left and Right: the apps' seek step from Settings (10 s unless changed), kept to 5…60 s.
    static func skipSeconds(_ settings: AppSettings) -> Int32 { Int32(min(60, max(5, settings.seekStep))) }
}

/// The Mac player's loudness: VLC's own volume, 100 = normal, up to 200 (the apps' boost range).
enum DesktopVolume {
    static let step: Int32 = 10
    static func next(_ volume: Int32, louder: Bool) -> Int32 { min(200, max(0, volume + (louder ? step : -step))) }
    static func label(_ volume: Int32) -> String { volume == 0 ? "Muted" : "Volume \(volume) %" }
    /// Where the player starts: normal loudness plus the boost chosen in Settings (as the apps do).
    static func start(_ settings: AppSettings) -> Int32 { min(200, max(0, Int32(100 + settings.boost))) }
}

/// One-tap's picture size on this Mac: 1080p unless 4K is allowed here. The choice is this Mac's own, so a backup
/// or a setup sent from an iPhone that allows 4K doesn't change it.
enum DesktopQuality {
    /// The settings with one-tap's 4K rule set to this Mac's choice, or nil when they already match.
    static func applied(_ s: AppSettings, allow4K: Bool) -> AppSettings? {
        guard s.oneTap4K != allow4K else { return nil }
        var c = s
        c.oneTap4K = allow4K
        return c
    }

    static func line(allow4K: Bool) -> String {
        allow4K ? "One-tap Play may pick 4K when it is ready." : "One-tap Play picks 1080p (or 720p); 4K stays in the source list."
    }
}

/// When the Mac player writes the place it has reached (the shared resume store, `AppModel.record`).
enum DesktopResume {
    /// Every 10 s while playing; on pause, close and the end it is written at once.
    static let everyMs: Int64 = 10_000
    static func due(lastSavedMs: Int64, nowMs: Int64) -> Bool { nowMs - lastSavedMs >= everyMs || nowMs < lastSavedMs }
}

/// The player window's title: the title, and the episode for a series.
enum DesktopTitle {
    static func line(title: String, episodeLine: String?) -> String {
        guard let e = episodeLine, !e.isEmpty else { return title }
        return "\(title) · \(e)"
    }
}

/// VLC 4 has no "ended" state: when it stops by itself, this says whether that was the end of the file or a failure.
enum DesktopStop: Equatable {
    case ended, failed

    /// A failure when VLC reported an error, when nothing played (`positionMs` 0), or while the saved place was still
    /// to be sought: a resumed title whose link dies at once must not count as finished or close the window quietly.
    static func outcome(sawError: Bool, positionMs: Int64, seekPending: Bool) -> DesktopStop {
        sawError || positionMs <= 0 || seekPending ? .failed : .ended
    }
}
