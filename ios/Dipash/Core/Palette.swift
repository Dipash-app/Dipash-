import Foundation

/// The same themes as Dipash for Android (`core/design/Theme.kt`). Stored by Android's names, so they move between devices.
enum ThemeMode: String, CaseIterable, Identifiable, Codable {
    case obsidian = "Obsidian", midnight = "Midnight", lumiere = "Lumiere", system = "System"
    var id: String { rawValue }
    var label: String {
        switch self { case .obsidian: return "Obsidian"; case .midnight: return "Midnight"; case .lumiere: return "Lumière"; case .system: return "Auto" }
    }
    var line: String {
        switch self {
        case .obsidian: return "Charcoal & champagne"
        case .midnight: return "Navy & steel"
        case .lumiere: return "Ivory & espresso"
        case .system: return "Follows your phone"
        }
    }
    /// Android also reads the older names "Light" and "Dark"; anything unknown is Obsidian.
    static func parse(_ s: String?) -> ThemeMode {
        switch s {
        case "Light": return .lumiere
        case "Dark", nil: return .obsidian
        default: return ThemeMode(rawValue: s ?? "") ?? .obsidian
        }
    }
    /// nil follows the phone; otherwise whether the theme is dark.
    var forcedDark: Bool? {
        switch self { case .system: return nil; case .lumiere: return false; default: return true }
    }
    func palette(systemDark: Bool) -> PaletteValues {
        switch self {
        case .obsidian: return .obsidian
        case .midnight: return .midnight
        case .lumiere: return .lumiere
        case .system: return systemDark ? .obsidian : .lumiere
        }
    }
}

/// Curated accents (Android `Accent`). Signature keeps each theme's own accent.
enum AccentChoice: String, CaseIterable, Identifiable, Codable {
    case signature = "Signature", rose = "Rose", sage = "Sage", steel = "Steel", burgundy = "Burgundy", ivory = "Ivory"
    var id: String { rawValue }
    var label: String { rawValue }
    static func parse(_ s: String?) -> AccentChoice { AccentChoice(rawValue: s ?? "") ?? .signature }
    /// (dark themes, light theme) as 0xRRGGBB; nil for Signature.
    var colors: (dark: UInt32, light: UInt32)? {
        switch self {
        case .signature: return nil
        case .rose: return (0xD9A5A0, 0x9C5F5A)
        case .sage: return (0xA9C1A4, 0x5E7A5A)
        case .steel: return (0x9DB4CF, 0x4E6B8C)
        case .burgundy: return (0xC98B94, 0x825B61)
        case .ivory: return (0xE9E3D6, 0x6B5B50)
        }
    }
    func on(_ p: PaletteValues) -> UInt32 { colors.map { p.dark ? $0.dark : $0.light } ?? p.accent }
}

/// One palette, colours as 0xRRGGBB (the UI turns them into colours).
struct PaletteValues: Equatable {
    var dark: Bool
    var background: UInt32
    var surface: UInt32
    var elevated: UInt32
    var floating: UInt32
    var accent: UInt32
    var onAccent: UInt32
    var text: UInt32
    var textSecondary: UInt32
    var divider: UInt32

    static let obsidian = PaletteValues(dark: true, background: 0x09090D, surface: 0x15161D, elevated: 0x1F2029, floating: 0x262A37,
                                        accent: 0xE6C27A, onAccent: 0x16120A, text: 0xFBF9F5, textSecondary: 0xBEC0C9, divider: 0x30333F)
    static let midnight = PaletteValues(dark: true, background: 0x060A16, surface: 0x111829, elevated: 0x1A2337, floating: 0x233049,
                                        accent: 0xA6C8F0, onAccent: 0x07101F, text: 0xF7F9FD, textSecondary: 0xB4BED0, divider: 0x29354D)
    static let lumiere = PaletteValues(dark: false, background: 0xF6F3ED, surface: 0xFFFEFA, elevated: 0xEAE4D9, floating: 0xE2DACB,
                                       accent: 0xA67A3A, onAccent: 0x241C17, text: 0x231C18, textSecondary: 0x574840, divider: 0xDCD3C5)

    /// Text on the accent: the page colour on dark themes, espresso on the light one (as Android).
    var onAccentInk: UInt32 { dark ? background : onAccent }
}
