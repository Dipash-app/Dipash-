import Foundation

/// The Cinema Journal's four parts of Collection (Android `CollectionTab`): Library · Watching · Passport · Sources.
enum CollectionTab: String, CaseIterable, Identifiable {
    case library = "Library", watching = "Watching", passport = "Passport", sources = "Sources"
    var id: String { rawValue }
}

/// Journal design, iPhone: the sideways order a swipe walks through (Android navigation/JournalNav.kt `JournalStop`).
/// The four sections, with Collection's four tabs standing in for Collection, so a swipe past Collection's first or
/// last tab carries on to Discover or Settings.
enum JournalStop: Int, CaseIterable {
    case journal, discover, library, watching, passport, sources, settings

    /// The section index in the Journal's bar: 0 Journal, 1 Discover, 2 Collection, 3 Settings.
    var section: Int {
        switch self {
        case .journal: return 0
        case .discover: return 1
        case .library, .watching, .passport, .sources: return 2
        case .settings: return 3
        }
    }

    /// Collection's tab for the four Collection stops, else nil.
    var collection: CollectionTab? {
        switch self {
        case .library: return .library
        case .watching: return .watching
        case .passport: return .passport
        case .sources: return .sources
        default: return nil
        }
    }

    /// The stop a swipe lands on: `forward` is a swipe to the left (the next page comes in from the right).
    func step(forward: Bool) -> JournalStop? { JournalStop(rawValue: rawValue + (forward ? 1 : -1)) }

    /// Where the Journal is: the section shown and, on Collection, its tab. Nil for an unknown section.
    static func at(section: Int, collection: CollectionTab) -> JournalStop? {
        switch section {
        case 0: return .journal
        case 1: return .discover
        case 2:
            switch collection {
            case .library: return .library
            case .watching: return .watching
            case .passport: return .passport
            case .sources: return .sources
            }
        case 3: return .settings
        default: return nil
        }
    }
}

/// The rules of the Journal's sideways swipe, the same as Android's `Modifier.journalSwipe` (points stand in for dp).
/// The touch handling itself lives in the UI (JournalSwipeView.swift); these are the decisions, kept here to be tested.
enum JournalSwipe {
    /// Distance a swipe must travel to change the page, unless it is flung.
    static let distance: Double = 72
    /// Speed (points per second) that changes the page however short the swipe, if it goes the same way.
    static let fling: Double = 700
    /// Strips at the left and right edges left to the system (Back), at least this wide.
    static let edge: Double = 24

    enum Claim: Equatable { case undecided, page, swipe }

    /// Whose drag it is after moving (dx, dy) from the touch: clearly sideways (past the slop, at least twice as wide
    /// as tall) is the swipe's; mostly up and down (past the slop, more than half as tall as wide) is the page's.
    static func claim(dx: Double, dy: Double, slop: Double) -> Claim {
        let ax = abs(dx), ay = abs(dy)
        if ay > slop && ay * 2 > ax { return .page }
        if ax > slop && ax > ay * 2 { return .swipe }
        return .undecided
    }

    /// Whether a touch starting at `x` on a page `width` wide is in an edge strip (left to the system).
    static func inEdge(x: Double, width: Double, left: Double = edge, right: Double = edge) -> Bool {
        x < max(edge, left) || x > width - max(edge, right)
    }

    /// When a claimed swipe ends after `dx` with speed `vx`: true to go forward, false to go back, nil to stay.
    /// Towards the left is forward (in a right-to-left layout, the other way).
    static func direction(dx: Double, vx: Double, rtl: Bool = false) -> Bool? {
        guard dx != 0 else { return nil }
        let far = abs(dx) >= distance
        let flung = abs(vx) >= fling && (vx < 0) == (dx < 0)
        guard far || flung else { return nil }
        return (dx < 0) != rtl
    }

    /// The stop a finished swipe lands on from `stop`, or nil to stay where it is.
    static func target(from stop: JournalStop?, dx: Double, vx: Double, rtl: Bool = false) -> JournalStop? {
        guard let stop, let forward = direction(dx: dx, vx: vx, rtl: rtl) else { return nil }
        return stop.step(forward: forward)
    }
}
