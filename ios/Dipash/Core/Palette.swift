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

    /// Cinema Journal (Android `Palettes.Journal`, `JournalPaper`, `JournalNoir`).
    static let journalInk = PaletteValues(dark: true, background: 0x101112, surface: 0x191A1C, elevated: 0x252629, floating: 0x2E2F33,
                                          accent: 0xB98B64, onAccent: 0x101112, text: 0xE9E4DB, textSecondary: 0xAAA69E, divider: 0x34353A)
    static let journalPaper = PaletteValues(dark: false, background: 0xF3EDE2, surface: 0xFBF7F0, elevated: 0xE8E0D2, floating: 0xDDD3C2,
                                            accent: 0x8C5A2E, onAccent: 0xFBF7F0, text: 0x2A2420, textSecondary: 0x6B5F55, divider: 0xD8CDBB)
    static let journalNoir = PaletteValues(dark: true, background: 0x000000, surface: 0x0E0E0F, elevated: 0x1A1A1B, floating: 0x242425,
                                           accent: 0xD8C3A0, onAccent: 0x0A0A0A, text: 0xF2EEE6, textSecondary: 0xA39E95, divider: 0x2A2A2B)

    /// Text on the accent: the page colour on dark themes, espresso on the light one (as Android).
    var onAccentInk: UInt32 { dark ? background : onAccent }
}

/// The Cinema Journal's colours (Android `JournalPalette`): its own three, or the app's theme and accent.
enum JournalPalette: String, CaseIterable, Identifiable, Codable {
    case ink = "Ink", paper = "Paper", noir = "Noir", yours = "Yours"
    var id: String { rawValue }
    var label: String { self == .yours ? "Your theme" : rawValue }
    var line: String {
        switch self {
        case .ink: return "Charcoal, paper and brass"
        case .paper: return "Warm sepia, light"
        case .noir: return "Ink black and ivory"
        case .yours: return "Your theme and accent"
        }
    }
    /// The Journal's own palette, or nil for "Your theme".
    var values: PaletteValues? {
        switch self { case .ink: return .journalInk; case .paper: return .journalPaper; case .noir: return .journalNoir; case .yours: return nil }
    }
    static func parse(_ s: String?) -> JournalPalette { JournalPalette(rawValue: s ?? "") ?? .ink }
}

extension AppSettings {
    /// The Journal applies only on a phone (Android: smallest width under 600 dp; never on TV or tablets).
    func journalOn(phone: Bool) -> Bool { journal && phone }
    /// The palette the app draws with: the Journal's own while it is on, else the theme's.
    func palette(systemDark: Bool, phone: Bool) -> PaletteValues {
        if journalOn(phone: phone), let p = journalPalette.values { return p }
        return theme.palette(systemDark: systemDark)
    }
    /// The accent: the Journal's brass while one of its own palettes is on, else the chosen accent on the theme.
    func accentHex(systemDark: Bool, phone: Bool) -> UInt32 {
        let p = palette(systemDark: systemDark, phone: phone)
        if journalOn(phone: phone), journalPalette.values != nil { return p.accent }
        return accent.on(p)
    }
    /// nil follows the phone; otherwise whether the look is dark.
    func forcedDark(phone: Bool) -> Bool? {
        if journalOn(phone: phone), let p = journalPalette.values { return p.dark }
        return theme.forcedDark
    }
}
