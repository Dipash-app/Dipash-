import Foundation

// Apple TV catch-up, batch 5 (older settings): the small rules and texts the TV's Theme, One-tap order, Encrypted DNS
// and subtitle screens share with the iPhone. Foundation only.

extension Look {
    /// The note under the accents (the iPhone's Appearance and the TV's Theme page say the same): a palette that keeps
    /// its own accent, or light palettes taking a deeper tone. Nil when there is nothing to say.
    static func accentNote(look: Look, accent: AccentChoice, systemDark: Bool) -> String? {
        let shown = look.palette(systemDark: systemDark)
        if shown.ownAccentOnly {
            return "\(look.active(systemDark: systemDark).label) keeps its own accent; your accent returns with the other palettes."
        }
        if !shown.dark {
            return "On light palettes the accents take a deeper tone, so text stays readable. The greyed ones are for dark palettes"
                + (accent.offeredOn(shown) ? "." : "; until then the palette's own accent is used.")
        }
        return nil
    }

    /// The line under the modes on Apple TV. The TV app is kept dark by the system (its Info.plist), so Auto has no
    /// day and night to follow there: it shows the dark palette, and says so.
    func tvModeLine() -> String {
        switch mode {
        case .auto: return "Follows your phone; on this Apple TV that is \(dark.label), your dark palette."
        case .light: return "\(mode.line): \(light.label)."
        case .dark, .black: return "\(mode.line): \(dark.label)."
        }
    }
}

extension StreamPicker {
    /// What is stored for an order: the default order is stored as empty, so a later change to the default reaches
    /// people who never changed it (the iPhone's and TV's One-tap order pages).
    static func stored(_ steps: [Step]) -> [String] {
        let codes = steps.map(\.code)
        return codes == defaultOrder.map(\.code) ? [] : codes
    }

    /// The order with step `index` moved up (negative `by`) or down, kept inside the list (the TV moves with buttons,
    /// not by dragging).
    static func moved(_ steps: [Step], at index: Int, by: Int) -> [Step] {
        guard steps.indices.contains(index) else { return steps }
        let to = min(steps.count - 1, max(0, index + by))
        guard to != index else { return steps }
        var s = steps
        let step = s.remove(at: index)
        s.insert(step, at: to)
        return s
    }

    /// The order without step `index`; removing the last one brings back the default order.
    static func removing(_ steps: [Step], at index: Int) -> [Step] {
        guard steps.indices.contains(index) else { return steps }
        var s = steps
        s.remove(at: index)
        return s.isEmpty ? defaultOrder : s
    }

    /// Whether "Add …" is offered: not a step already there, and 4K only with Allow 4K on.
    static func canAdd(_ step: Step, to steps: [Step], allow4K: Bool) -> Bool {
        !steps.contains(step) && (step.quality != "2160p" || allow4K)
    }
}

extension SubtitleFinder {
    /// The same message for the Apple TV, naming where the TV keeps these: Settings → Add-ons, and the OpenSubtitles key
    /// under Settings → Accounts (the TV has no Subtitles page).
    static let noSourcesTV = "No subtitle add-on is installed. Add one (such as OpenSubtitles v3) in Settings → Add-ons, or your own OpenSubtitles key in Settings → Accounts → OpenSubtitles."

    /// A subtitle problem as the TV shows it: the iPhone's places swapped for the TV's.
    static func onTV(_ problem: String) -> String {
        if problem == noSources { return noSourcesTV }
        return problem.replacingOccurrences(of: "Settings → Subtitles", with: "Settings → Accounts → OpenSubtitles")
    }
}

extension DnsChoice {
    /// The names as the TV says them: "This TV's own" for the system's DNS (the phone has "Phone's own").
    var tvLabel: String { self == .system ? "This TV's own" : label }
    var tvLine: String { self == .system ? "Whatever your Wi-Fi or network uses" : line }

    /// A DNS note written for the phone, as the TV says it.
    static func onTV(_ text: String) -> String {
        text.replacingOccurrences(of: "the phone's own", with: "this Apple TV's own")
    }
}
