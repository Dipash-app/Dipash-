import Foundation

/// What the time right of the timeline shows; a tap moves to the next one and it's kept for every video.
/// Same three as Android (`TimeLabel.kt`): time left, the whole length, or when the video will end (at the current speed).
enum TimeLabel: String, Codable, CaseIterable {
    case remaining, total, endsAt

    var next: TimeLabel { Self.allCases[(Self.allCases.firstIndex(of: self)! + 1) % Self.allCases.count] }

    var accessibility: String {
        switch self {
        case .remaining: return "Time left. Tap for the total length"
        case .total: return "Total length. Tap for when it ends"
        case .endsAt: return "When it ends. Tap for time left"
        }
    }

    static func leftMs(position: Int64, length: Int64, speed: Double) -> Int64 {
        Int64(Double(max(0, length - position)) / max(0.1, speed))
    }

    /// "23:42" or "11:42 PM".
    static func clock(_ date: Date, use24h: Bool, calendar: Calendar = .current) -> String {
        let h = calendar.component(.hour, from: date), m = calendar.component(.minute, from: date)
        return use24h ? String(format: "%02d:%02d", h, m) : String(format: "%d:%02d %@", h % 12 == 0 ? 12 : h % 12, m, h < 12 ? "AM" : "PM")
    }

    /// "Ends 23:42".
    static func endsAt(now: Date, position: Int64, length: Int64, speed: Double, use24h: Bool, calendar: Calendar = .current) -> String {
        "Ends " + clock(now.addingTimeInterval(Double(leftMs(position: position, length: length, speed: speed)) / 1000), use24h: use24h, calendar: calendar)
    }

    /// Whether this device shows the time in 24-hour form.
    static var deviceUses24h: Bool {
        !(DateFormatter.dateFormat(fromTemplate: "j", options: 0, locale: .current) ?? "").contains("a")
    }

    /// The text for this label.
    func text(position: Int64, length: Int64, speed: Double, now: Date = Date()) -> String {
        switch self {
        case .remaining: return "−" + PlayerMath.clock(max(0, length - position))
        case .total: return PlayerMath.clock(length)
        case .endsAt: return Self.endsAt(now: now, position: position, length: length, speed: speed, use24h: Self.deviceUses24h)
        }
    }
}

/// Which subtitle tracks the menu lists straight away: the user's languages, and anything it can't tell (as Android).
enum SubtitleLanguages {
    /// True when the track's name says one of `preferred` (language codes), or names no language at all.
    static func preferred(_ trackName: String, _ preferred: [String]) -> Bool {
        let wanted = preferred.filter { !$0.isEmpty }
        guard !wanted.isEmpty else { return true }
        if wanted.contains(where: { Languages.matches(trackName, $0) }) { return true }
        return Languages.of(trackName) == nil
    }
}
