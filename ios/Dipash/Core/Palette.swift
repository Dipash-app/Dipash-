import Foundation

/// The older single theme choice (Android `ThemeMode`): Obsidian, Midnight, Lumière or Auto. Still written to settings
/// and backups as "theme" (the nearest of these four to the look) so older versions keep reading it; the look itself
/// is `Look` (Looks.swift). Stored by Android's names, so they move between devices.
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

/// Accents (Android `Accent`): Dipash's own six, then AudioHub's set. `colors.dark` is the tone on dark palettes,
/// `colors.light` the deeper tone used on light ones; an accent with no light tone is offered on dark palettes only.
/// Signature keeps each palette's own accent. The names are the stable ids kept in settings and backups.
enum AccentChoice: String, CaseIterable, Identifiable, Codable {
    case signature = "Signature", rose = "Rose", sage = "Sage", steel = "Steel", burgundy = "Burgundy", ivory = "Ivory", brass = "Brass", studio = "Studio", audioYam = "AudioYam", orchid = "Orchid", sunset = "Sunset", ocean = "Ocean", emerald = "Emerald", amber = "Amber", crimson = "Crimson", lavender = "Lavender", peach = "Peach", mint = "Mint", sky = "Sky", blush = "Blush", champagne = "Champagne", dusk = "Dusk", terracotta = "Terracotta", slate = "Slate", rosewood = "Rosewood", teal = "Teal", graphite = "Graphite"
    var id: String { rawValue }
    var label: String {
        switch self {
        case .studio: return "Studio orange"
        case .teal: return "Deep teal"
        default: return rawValue
        }
    }
    /// Older versions stored Gold/Violet/Teal-like names; anything unknown falls back to the palette's own accent.
    static func parse(_ s: String?) -> AccentChoice { AccentChoice(rawValue: s ?? "") ?? .signature }
    /// (dark palettes, light palettes) as 0xRRGGBB; nil for Signature. A nil light tone: dark palettes only.
    var colors: (dark: UInt32, light: UInt32?)? {
        switch self {
        case .signature: return nil
        case .rose: return (0xD9A5A0, 0x9C5F5A)
        case .sage: return (0xA9C1A4, 0x5E7A5A)
        case .steel: return (0x9DB4CF, 0x4E6B8C)
        case .burgundy: return (0xC98B94, 0x825B61)
        case .ivory: return (0xE9E3D6, 0x6B5B50)
        case .brass: return (0xDCB675, 0x8A6322)
        case .studio: return (0xF7991C, 0xC45F00)
        case .audioYam: return (0x8FE9FF, 0x0E7490)
        case .orchid: return (0xDCB0FF, 0x7E22CE)
        case .sunset: return (0xFFB57A, 0xC2410C)
        case .ocean: return (0x7CC8FF, 0x0369A1)
        case .emerald: return (0x7EE2B8, 0x047857)
        case .amber: return (0xFFD479, 0xB45309)
        case .crimson: return (0xFF8A8A, 0xB91C1C)
        case .lavender: return (0xCBB8FF, 0x6750A4)
        case .peach: return (0xFFB68F, 0x8F4C2A)
        case .mint: return (0x8FDCC3, 0x006B56)
        case .sky: return (0xA8C8FF, 0x335F9E)
        case .blush: return (0xFFAFC9, 0x984061)
        case .champagne: return (0xC8A96A, nil)
        case .dusk: return (0x9A8FC2, nil)
        case .terracotta: return (0xC47B5F, nil)
        case .slate: return (0x7F94B0, nil)
        case .rosewood: return (0xB57380, nil)
        case .teal: return (0x5F9A98, nil)
        case .graphite: return (0xB9B4AC, nil)
        }
    }
    /// The deeper tone for light palettes, if this accent has one.
    var light: UInt32? { colors?.light }
    /// The colour on `p`: its own accent for Signature, for an accent `p` doesn't offer, and on Paper & Ink / Ivory & Gold.
    func on(_ p: PaletteValues) -> UInt32 {
        if p.ownAccentOnly { return p.accent }
        guard let c = colors else { return p.accent }
        return (p.dark ? c.dark : c.light) ?? p.accent
    }
    /// Whether this accent can be picked on `p` (light palettes need its deeper tone; Signature always).
    func offeredOn(_ p: PaletteValues) -> Bool {
        if p.ownAccentOnly { return false }
        guard let c = colors else { return true }
        return p.dark || c.light != nil
    }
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
    /// Paper & Ink and Ivory & Gold keep their own accent whatever accent is chosen (as in AudioHub).
    var ownAccentOnly = false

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

    // AudioHub's whole-app palettes (Android `MorePalettes`, the same values). Every text colour reads at 4.5:1 or
    // more on the page, surface and elevated colours, every accent at 3:1 on the page and surface (CoreTests check).
    static let ivoryDark = PaletteValues(dark: true, background: 0x1A1814, surface: 0x24211B, elevated: 0x2D2921, floating: 0x39352D,
                                  accent: 0xD4B26A, onAccent: 0x1A1814, text: 0xF4EFE4, textSecondary: 0xBBB7AE, divider: 0x3A352B, ownAccentOnly: true)
    static let paperInkDark = PaletteValues(dark: true, background: 0x191B18, surface: 0x242720, elevated: 0x2D302A, floating: 0x393C35,
                                  accent: 0xA3B89F, onAccent: 0x191B18, text: 0xF3F0E9, textSecondary: 0xBAB9B3, divider: 0x383A33, ownAccentOnly: true)
    static let atelierDark = PaletteValues(dark: true, background: 0x0F0E0D, surface: 0x181614, elevated: 0x252321, floating: 0x302E2B,
                                  accent: 0xDCB675, onAccent: 0x0F0E0D, text: 0xF4EFE7, textSecondary: 0xB8B4AE, divider: 0x373432)
    static let studioDark = PaletteValues(dark: true, background: 0x121212, surface: 0x1B1B1B, elevated: 0x282828, floating: 0x333333,
                                  accent: 0xF7991C, onAccent: 0x121212, text: 0xF2F2F2, textSecondary: 0xB8B8B8, divider: 0x393939)
    static let violetDark = PaletteValues(dark: true, background: 0x131218, surface: 0x1C1A22, elevated: 0x28262E, floating: 0x333039,
                                  accent: 0xCBB8FF, onAccent: 0x131218, text: 0xECE6F0, textSecondary: 0xB4AFB8, divider: 0x39373F)
    static let auroraDark = PaletteValues(dark: true, background: 0x0D0B1F, surface: 0x171433, elevated: 0x24213F, floating: 0x2F2C49,
                                  accent: 0xDCB0FF, onAccent: 0x0D0B1F, text: 0xEFEAFF, textSecondary: 0xB4B0C5, divider: 0x353250)
    static let forestDark = PaletteValues(dark: true, background: 0x0C1512, surface: 0x13211C, elevated: 0x202E28, floating: 0x2A3833,
                                  accent: 0x7EE2B8, onAccent: 0x0C1512, text: 0xE6F2EC, textSecondary: 0xADB9B3, divider: 0x313E39)
    static let mochaDark = PaletteValues(dark: true, background: 0x16110E, surface: 0x211914, elevated: 0x2E2620, floating: 0x38302B,
                                  accent: 0xC8A96A, onAccent: 0x16110E, text: 0xF3EAE2, textSecondary: 0xBAB2AB, divider: 0x3E3631)
    static let nordDark = PaletteValues(dark: true, background: 0x1B2029, surface: 0x242A35, elevated: 0x303640, floating: 0x3A404A,
                                  accent: 0xA8C8FF, onAccent: 0x1B2029, text: 0xECEFF4, textSecondary: 0xB6B9BF, divider: 0x404650)
    static let plumDark = PaletteValues(dark: true, background: 0x170D17, surface: 0x231322, elevated: 0x30202F, floating: 0x3A2B39,
                                  accent: 0xFFAFC9, onAccent: 0x170D17, text: 0xF6E9F4, textSecondary: 0xBCB0BB, divider: 0x41313F)
    static let ivoryLight = PaletteValues(dark: false, background: 0xF7F2E9, surface: 0xFFFDF8, elevated: 0xF1E9DA, floating: 0xE6DFD0,
                                  accent: 0x9C7A3C, onAccent: 0x000000, text: 0x1F1B16, textSecondary: 0x716759, divider: 0xE7DCCB, ownAccentOnly: true)
    static let paperInkLight = PaletteValues(dark: false, background: 0xF6F2E9, surface: 0xFFFEFA, elevated: 0xEFEADF, floating: 0xE5E0D5,
                                  accent: 0x557663, onAccent: 0xFFFEFA, text: 0x242720, textSecondary: 0x6B6A61, divider: 0xE6DFD2, ownAccentOnly: true)
    static let atelierLight = PaletteValues(dark: false, background: 0xF7F3EC, surface: 0xFFFDF9, elevated: 0xEAE5DD, floating: 0xE1DBD2,
                                  accent: 0x8A6322, onAccent: 0xFFFDF9, text: 0x1C1915, textSecondary: 0x6A6359, divider: 0xDDD7CE)
    static let studioLight = PaletteValues(dark: false, background: 0xFFFFFF, surface: 0xF7F7F7, elevated: 0xEDEDED, floating: 0xE0E0E0,
                                  accent: 0xC45F00, onAccent: 0x000000, text: 0x121212, textSecondary: 0x5C5C5C, divider: 0xDBDBDB)
    static let violetLight = PaletteValues(dark: false, background: 0xFDF7FF, surface: 0xF7F6FA, elevated: 0xF1EAF8, floating: 0xEAE1F3,
                                  accent: 0x6750A4, onAccent: 0xF7F6FA, text: 0x1D1B20, textSecondary: 0x5F5A69, divider: 0xE5DCF0)
    static let sepiaLight = PaletteValues(dark: false, background: 0xF4ECDD, surface: 0xFBF6EC, elevated: 0xE9E0CF, floating: 0xE2D7C5,
                                  accent: 0x8F4C2A, onAccent: 0xFBF6EC, text: 0x2D2417, textSecondary: 0x6E5F49, divider: 0xDED3C1)
    static let paperWhiteLight = PaletteValues(dark: false, background: 0xF5F6F8, surface: 0xFFFFFF, elevated: 0xE5E7EA, floating: 0xDADCE0,
                                  accent: 0x0369A1, onAccent: 0xFFFFFF, text: 0x141821, textSecondary: 0x58606F, divider: 0xD6D8DC)
    static let blossomLight = PaletteValues(dark: false, background: 0xFFF4F6, surface: 0xFFFFFF, elevated: 0xF8E4E9, floating: 0xF2D9E0,
                                  accent: 0x984061, onAccent: 0xFFFFFF, text: 0x2A1219, textSecondary: 0x74505B, divider: 0xF0D5DC)
    static let mintLight = PaletteValues(dark: false, background: 0xF1F8F4, surface: 0xFFFFFF, elevated: 0xE1ECE6, floating: 0xD5E4DD,
                                  accent: 0x006B56, onAccent: 0xFFFFFF, text: 0x10231A, textSecondary: 0x4D6A5C, divider: 0xD1E0D9)
    static let linenLight = PaletteValues(dark: false, background: 0xF8F3EB, surface: 0xF9F6F4, elevated: 0xF0E6DC, floating: 0xEADDD2,
                                  accent: 0x8F4C2A, onAccent: 0xF9F6F4, text: 0x1D1B20, textSecondary: 0x5F5A69, divider: 0xE7D8CC)
    static let cloudLight = PaletteValues(dark: false, background: 0xF3F6FB, surface: 0xF5F7FA, elevated: 0xE4EAF4, floating: 0xDAE2EF,
                                  accent: 0x335F9E, onAccent: 0xF5F7FA, text: 0x1D1B20, textSecondary: 0x5F5A69, divider: 0xD4DEEC)
    static let apricotLight = PaletteValues(dark: false, background: 0xFFF6EF, surface: 0xFCF6F3, elevated: 0xFAE8DD, floating: 0xF7DED1,
                                  accent: 0xC2410C, onAccent: 0xFCF6F3, text: 0x1D1B20, textSecondary: 0x5F5A69, divider: 0xF5D9CB)
    static let sageLight = PaletteValues(dark: false, background: 0xF2F4EC, surface: 0xF2F8F7, elevated: 0xDFEAE0, floating: 0xD3E4D9,
                                  accent: 0x047857, onAccent: 0xF2F8F7, text: 0x1D1B20, textSecondary: 0x5F5A69, divider: 0xCCE0D4)
    static let lilacLight = PaletteValues(dark: false, background: 0xF6F3FC, surface: 0xF7F6FA, elevated: 0xEBE6F5, floating: 0xE3DEF1,
                                  accent: 0x6750A4, onAccent: 0xF7F6FA, text: 0x1D1B20, textSecondary: 0x5F5A69, divider: 0xDFD9EE)
    static let stoneLight = PaletteValues(dark: false, background: 0xF2F0ED, surface: 0xF9F7F4, elevated: 0xEAE5DD, floating: 0xE4DED3,
                                  accent: 0x8A6322, onAccent: 0xF9F7F4, text: 0x1D1B20, textSecondary: 0x5F5A69, divider: 0xE1D9CD)


    /// Text on the accent: the page colour on dark palettes, the palette's own on light ones (as Android).
    var onAccentInk: UInt32 { dark ? background : onAccent }

    /// Text on `accent` (Android `onAccentFor`): the palette's own choice when it reads (4.5:1), else black or white,
    /// whichever reads better.
    func onAccent(for accent: UInt32) -> UInt32 {
        if ColorMath.contrast(onAccentInk, accent) >= 4.5 { return onAccentInk }
        return ColorMath.contrast(0xFFFFFF, accent) >= ColorMath.contrast(0x000000, accent) ? 0xFFFFFF : 0x000000
    }

    /// True black for OLED screens (Android `black()`): the dark palette on a black page, its surfaces a little deeper
    /// to match. Light palettes are returned as they are.
    var black: PaletteValues {
        guard dark else { return self }
        var p = self
        p.background = 0x000000
        p.surface = ColorMath.lerp(0x000000, surface, 0.65)
        p.elevated = ColorMath.lerp(0x000000, elevated, 0.8)
        p.floating = ColorMath.lerp(0x000000, floating, 0.9)
        return p
    }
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
    /// True while the Journal shows its own colours (Ink, Paper, Noir): then no theme is in use, and Appearance marks
    /// no mode, palette or accent as chosen (Android `LocalJournalOwnColours` / `inUse`).
    func journalOwnColours(phone: Bool) -> Bool { journalOn(phone: phone) && journalPalette.values != nil }
    /// The Journal in "Your theme": its glow also carries the palette's own colour (Glow.washTargets).
    func journalYours(phone: Bool) -> Bool { journalOn(phone: phone) && journalPalette == .yours }
    /// The palette the app draws with: the Journal's own while it is on, else the look's.
    func palette(systemDark: Bool, phone: Bool) -> PaletteValues {
        if journalOn(phone: phone), let p = journalPalette.values { return p }
        return look.palette(systemDark: systemDark)
    }
    /// The accent: the Journal's brass while one of its own palettes is on, else the chosen accent on the palette.
    func accentHex(systemDark: Bool, phone: Bool) -> UInt32 {
        let p = palette(systemDark: systemDark, phone: phone)
        if journalOwnColours(phone: phone) { return p.accent }
        return accent.on(p)
    }
    /// nil follows the phone; otherwise whether the look is dark.
    func forcedDark(phone: Bool) -> Bool? {
        if journalOn(phone: phone), let p = journalPalette.values { return p.dark }
        return look.forcedDark
    }
}
