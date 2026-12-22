import Foundation

// The theme system of Dipash for Android 2.13.12 / 2.13.13 (core/design/Themes.kt, Theme.kt, Ambient.kt and
// Details.kt's RatingInk): AudioHub's palettes, Light / Dark / Black / Auto, a palette kept for each of dark and
// light, the theme dice, the Journal following a theme choice, the themed glow and readable rating numbers.
// Plain Swift, so all of it is tested on Linux (CoreTests/ThemesTests.swift).

/// Colour sums on 0xRRGGBB values.
enum ColorMath {
    static func rgb(_ c: UInt32) -> (r: Double, g: Double, b: Double) {
        (Double((c >> 16) & 0xFF) / 255, Double((c >> 8) & 0xFF) / 255, Double(c & 0xFF) / 255)
    }

    static func hex(_ r: Double, _ g: Double, _ b: Double) -> UInt32 {
        func ch(_ v: Double) -> UInt32 { UInt32((min(1, max(0, v)) * 255).rounded()) }
        return ch(r) << 16 | ch(g) << 8 | ch(b)
    }

    /// WCAG contrast ratio between two opaque colours (1 to 21), as Android's `contrast`.
    static func contrast(_ a: UInt32, _ b: UInt32) -> Double {
        func ch(_ c: Double) -> Double { c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4) }
        func lum(_ c: UInt32) -> Double { let v = rgb(c); return 0.2126 * ch(v.r) + 0.7152 * ch(v.g) + 0.0722 * ch(v.b) }
        let la = lum(a), lb = lum(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /// `a` moved `t` of the way toward `b`, channel by channel in sRGB (how the iPhone's glow has always mixed).
    static func mix(_ a: UInt32, _ b: UInt32, _ t: Double) -> UInt32 {
        let x = rgb(a), y = rgb(b)
        return hex(x.r + (y.r - x.r) * t, x.g + (y.g - x.g) * t, x.b + (y.b - x.b) * t)
    }

    /// `a` moved `t` of the way toward `b` in the Oklab colour space, as Compose's `lerp(Color, Color, Float)` does
    /// (Android's black palettes, the themed glow and the rating numbers' backdrop are worked out this way).
    static func lerp(_ a: UInt32, _ b: UInt32, _ t: Double) -> UInt32 {
        let x = oklab(a), y = oklab(b)
        return fromOklab(x.0 + (y.0 - x.0) * t, x.1 + (y.1 - x.1) * t, x.2 + (y.2 - x.2) * t)
    }

    private static func linear(_ c: Double) -> Double { c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4) }
    private static func gamma(_ c: Double) -> Double { c <= 0.0031308 ? c * 12.92 : 1.055 * pow(c, 1 / 2.4) - 0.055 }

    static func oklab(_ c: UInt32) -> (Double, Double, Double) {
        let v = rgb(c)
        let r = linear(v.r), g = linear(v.g), b = linear(v.b)
        let l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        let m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        let s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return (0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s)
    }

    static func fromOklab(_ L: Double, _ A: Double, _ B: Double) -> UInt32 {
        let l = pow(L + 0.3963377774 * A + 0.2158037573 * B, 3)
        let m = pow(L - 0.1055613458 * A - 0.0638541728 * B, 3)
        let s = pow(L - 0.0894841775 * A - 1.2914855480 * B, 3)
        let r = 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
        let g = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
        let b = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
        return hex(gamma(max(0, r)), gamma(max(0, g)), gamma(max(0, b)))
    }

    /// Hue (0–360), saturation and value (0–1), as Android's `Color.colorToHSV` (UIKit's hue, saturation, brightness).
    static func hsv(_ c: UInt32) -> (h: Double, s: Double, v: Double) {
        let x = rgb(c)
        let mx = max(x.r, x.g, x.b), mn = min(x.r, x.g, x.b), d = mx - mn
        var h = 0.0
        if d > 0 {
            if mx == x.r { h = 60 * ((x.g - x.b) / d).truncatingRemainder(dividingBy: 6) }
            else if mx == x.g { h = 60 * ((x.b - x.r) / d + 2) }
            else { h = 60 * ((x.r - x.g) / d + 4) }
            if h < 0 { h += 360 }
        }
        return (h, mx == 0 ? 0 : d / mx, mx)
    }

    static func fromHSV(_ h: Double, _ s: Double, _ v: Double) -> UInt32 {
        let hh = (h.truncatingRemainder(dividingBy: 360) + 360).truncatingRemainder(dividingBy: 360) / 60
        let i = Int(hh), f = hh - Double(i)
        let p = v * (1 - s), q = v * (1 - s * f), t = v * (1 - s * (1 - f))
        switch i {
        case 0: return hex(v, t, p)
        case 1: return hex(q, v, p)
        case 2: return hex(p, v, t)
        case 3: return hex(p, q, v)
        case 4: return hex(t, p, v)
        default: return hex(v, p, q)
        }
    }

    /// The same hue at a set saturation and brightness: a deep, rich shade that white text reads well on (Android
    /// `Color.shade`, the iPhone's `UIColor.shade`).
    static func shade(_ c: UInt32, sat: ClosedRange<Double>, bri: ClosedRange<Double>) -> UInt32 {
        let x = hsv(c)
        return fromHSV(x.h, min(sat.upperBound, max(sat.lowerBound, x.s * 1.25)), min(bri.upperBound, max(bri.lowerBound, x.v * 0.7)))
    }
}

/// Light, Dark, Black (true black) or Auto (light or dark with the system). The names are kept in settings and backups.
enum LookMode: String, CaseIterable, Identifiable {
    case light = "Light", dark = "Dark", black = "Black", auto = "Auto"
    var id: String { rawValue }
    var label: String { rawValue }
    var line: String {
        switch self {
        case .light: return "Your light palette"
        case .dark: return "Your dark palette"
        case .black: return "True black: saves battery on OLED"
        case .auto: return "Follows your phone"
        }
    }
    static func parse(_ s: String?) -> LookMode? { LookMode(rawValue: s ?? "") }
}

/// The whole-app palettes (Android `AppPalette`). Some come in a dark and a light version (offered with Dark and with
/// Light), others in one. Obsidian, Midnight and Lumière are first and unchanged. `ownAccent`: the accent that comes
/// with it (picked along with it). The raw values are the stable ids kept in settings and backups.
enum AppPalette: String, CaseIterable, Identifiable {
    case obsidian = "Obsidian", midnight = "Midnight", lumiere = "Lumiere", ivory = "Ivory", paperInk = "PaperInk",
         atelier = "Atelier", studio = "Studio", violet = "Violet", aurora = "Aurora", forest = "Forest", mocha = "Mocha",
         nord = "Nord", plum = "Plum", sepia = "Sepia", paperWhite = "PaperWhite", blossom = "Blossom", mint = "Mint",
         linen = "Linen", cloud = "Cloud", apricot = "Apricot", sage = "Sage", lilac = "Lilac", stone = "Stone"
    var id: String { rawValue }

    var label: String {
        switch self {
        case .lumiere: return "Lumière"
        case .ivory: return "Ivory & Gold"
        case .paperInk: return "Paper & Ink"
        case .paperWhite: return "Paper white"
        case .stone: return "Stone & Brass"
        default: return rawValue
        }
    }

    var darkVariant: PaletteValues? {
        switch self {
        case .obsidian: return .obsidian
        case .midnight: return .midnight
        case .ivory: return .ivoryDark
        case .paperInk: return .paperInkDark
        case .atelier: return .atelierDark
        case .studio: return .studioDark
        case .violet: return .violetDark
        case .aurora: return .auroraDark
        case .forest: return .forestDark
        case .mocha: return .mochaDark
        case .nord: return .nordDark
        case .plum: return .plumDark
        default: return nil
        }
    }

    var lightVariant: PaletteValues? {
        switch self {
        case .lumiere: return .lumiere
        case .ivory: return .ivoryLight
        case .paperInk: return .paperInkLight
        case .atelier: return .atelierLight
        case .studio: return .studioLight
        case .violet: return .violetLight
        case .sepia: return .sepiaLight
        case .paperWhite: return .paperWhiteLight
        case .blossom: return .blossomLight
        case .mint: return .mintLight
        case .linen: return .linenLight
        case .cloud: return .cloudLight
        case .apricot: return .apricotLight
        case .sage: return .sageLight
        case .lilac: return .lilacLight
        case .stone: return .stoneLight
        default: return nil
        }
    }

    var ownAccent: AccentChoice? {
        switch self {
        case .linen: return .peach
        case .cloud: return .sky
        case .apricot: return .sunset
        case .sage: return .emerald
        case .lilac: return .lavender
        case .stone: return .brass
        default: return nil
        }
    }

    func variant(light: Bool) -> PaletteValues? { light ? lightVariant : darkVariant }

    /// Paper & Ink and Ivory & Gold: their own accent whatever the accent setting.
    var keepsOwnAccent: Bool { self == .ivory || self == .paperInk }

    static func parse(_ s: String?) -> AppPalette? { AppPalette(rawValue: s ?? "") }
    /// The palettes offered with Dark (and Black), and with Light.
    static var darkPalettes: [AppPalette] { allCases.filter { $0.darkVariant != nil } }
    static var lightPalettes: [AppPalette] { allCases.filter { $0.lightVariant != nil } }
}

/// The look (Android `Look`): the mode, and the palette kept for each of dark and light, so Auto switches between your
/// two and going back to Light finds your light palette again. The accent is kept apart.
struct Look: Equatable {
    var mode: LookMode = .dark
    var dark: AppPalette = .obsidian
    var light: AppPalette = .lumiere

    func isLight(systemDark: Bool) -> Bool { mode == .light || (mode == .auto && !systemDark) }

    /// The palette on screen now.
    func active(systemDark: Bool) -> AppPalette { isLight(systemDark: systemDark) ? light : dark }

    func palette(systemDark: Bool) -> PaletteValues {
        if isLight(systemDark: systemDark) { return light.lightVariant ?? .lumiere }
        let d = dark.darkVariant ?? .obsidian
        return mode == .black ? d.black : d
    }

    /// nil follows the phone (Auto); otherwise whether the look is dark.
    var forcedDark: Bool? {
        switch mode { case .auto: return nil; case .light: return false; case .dark, .black: return true }
    }

    /// `p` chosen for dark or light: kept for that side and shown at once (Black stays Black for a dark palette).
    func choose(_ p: AppPalette, light isLight: Bool) -> Look {
        var l = self
        if isLight { l.light = p; l.mode = .light } else { l.dark = p; l.mode = mode == .black ? .black : .dark }
        return l
    }

    /// The nearest of the older single theme choice: what older versions read ("theme").
    func legacy() -> ThemeMode {
        switch mode {
        case .auto: return .system
        case .light: return .lumiere
        case .dark, .black: return dark == .midnight ? .midnight : .obsidian
        }
    }

    /// One line for small stores (mode, dark, light), as Android's `encode`.
    func encode() -> String { "\(mode.rawValue),\(dark.rawValue),\(light.rawValue)" }

    /// The older single choice as a look, keeping `current`'s other side.
    static func fromLegacy(_ theme: ThemeMode, current: Look = Look()) -> Look {
        var l = current
        switch theme {
        case .obsidian: l.mode = .dark; l.dark = .obsidian
        case .midnight: l.mode = .dark; l.dark = .midnight
        case .lumiere: l.mode = .light; l.light = .lumiere
        case .system: l.mode = .auto; l.dark = .obsidian; l.light = .lumiere
        }
        return l
    }

    /// Stored names to a look; missing or unknown ones (a newer version's) fall back to `theme`'s look.
    static func read(mode: String?, dark: String?, light: String?, theme: ThemeMode) -> Look {
        let base = fromLegacy(theme)
        var d = base.dark, l = base.light
        if let p = AppPalette.parse(dark), p.darkVariant != nil { d = p }
        if let p = AppPalette.parse(light), p.lightVariant != nil { l = p }
        return Look(mode: LookMode.parse(mode) ?? base.mode, dark: d, light: l)
    }

    static func decode(_ s: String?) -> Look? {
        guard let parts = s?.split(separator: ",", omittingEmptySubsequences: false).map(String.init), parts.count == 3,
              LookMode.parse(parts[0]) != nil else { return nil }
        return read(mode: parts[0], dark: parts[1], light: parts[2], theme: .obsidian)
    }
}

/// The theme dice (Android `ThemeDice`, AudioHub's rollTheme): light or dark at random; a palette that isn't the one on
/// screen and isn't Paper & Ink or Ivory & Gold (they keep their own accent); and an accent different from yours, with
/// a light tone on light palettes (so text stays readable), or the palette's own accent when it has one. Named like
/// "Plum · Emerald". The look before the roll is kept for going back (Undo, or a long press).
struct ThemeDice {
    /// `journal`: the Journal's colours before the roll when the Journal is on (a roll switches it to "Your theme").
    struct Saved: Equatable { let look: Look; let accent: AccentChoice; var journal: JournalPalette? = nil }
    struct Roll: Equatable { let look: Look; let accent: AccentChoice; let name: String }

    /// The look before the last roll, or nil.
    private(set) var previous: Saved?

    mutating func roll<R: RandomNumberGenerator>(look: Look, accent: AccentChoice, systemDark: Bool, journal: JournalPalette? = nil,
                                                 using random: inout R) -> Roll {
        previous = Saved(look: look, accent: accent, journal: journal)
        let light = Bool.random(using: &random)
        let current = look.active(systemDark: systemDark)
        let pals = AppPalette.allCases.filter { $0.variant(light: light) != nil && $0 != current && !$0.keepsOwnAccent }
        let p = pals.randomElement(using: &random)!
        let ok = AccentChoice.allCases.filter { $0 != .signature && (!light || $0.light != nil) && $0 != accent }
        let a: AccentChoice
        if let own = p.ownAccent, own != accent { a = own } else { a = ok.randomElement(using: &random)! }
        let name = a == p.ownAccent ? p.label : "\(p.label) · \(a.label)"
        var next = look.choose(p, light: light)
        next.mode = light ? .light : .dark
        return Roll(look: next, accent: a, name: name)
    }

    mutating func roll(look: Look, accent: AccentChoice, systemDark: Bool, journal: JournalPalette? = nil) -> Roll {
        var g = SystemRandomNumberGenerator()
        return roll(look: look, accent: accent, systemDark: systemDark, journal: journal, using: &g)
    }
}

/// What a theme choice does to the Journal's colours, in the same settings write (Android `SettingsRepository.LookPick`).
/// `keep` for restores and sync; `chosen` when the user picks a theme, accent or mode or rolls the dice, so with the
/// Journal on it switches to "Your theme"; `restore` for the dice's Undo, bringing back the Journal palette from before.
enum LookPick: Equatable {
    case keep, chosen, restore(JournalPalette)
}

extension AppSettings {
    /// The look, and the accent with it when given (a palette that brings its own accent, the dice, going back).
    mutating func setLook(_ l: Look, accent a: AccentChoice? = nil, pick: LookPick = .keep) {
        look = l
        if let a = a { accent = a }
        apply(pick)
    }

    mutating func setAccent(_ a: AccentChoice, pick: LookPick = .keep) {
        accent = a
        apply(pick)
    }

    /// The dice's Undo and long press: the look, accent and Journal colours from before the roll.
    mutating func restore(_ saved: ThemeDice.Saved) {
        setLook(saved.look, accent: saved.accent, pick: saved.journal.map { .restore($0) } ?? .keep)
    }

    private mutating func apply(_ pick: LookPick) {
        switch pick {
        case .keep: break
        case .chosen: if journal { journalPalette = .yours }
        case .restore(let j): journalPalette = j
        }
    }
}

/// The page wash behind covers (Android `washTargets` in Ambient.kt).
enum Glow {
    /// How much of the theme's own colour the Journal's wash takes in "Your theme" (the rest is the cover's).
    static let themeShare = 0.5

    /// A deep shade of the cover's colour `c` for dark pages; with `theme` (the Journal in "Your theme": the palette's
    /// own accent) mixed half-and-half with the same deep shade of that colour, so two dark themes stay recognisably
    /// different under one cover. Same saturation and brightness limits, so text over it reads as well as before.
    static func deep(_ c: UInt32, bri: ClosedRange<Double>, theme: UInt32? = nil) -> UInt32 {
        let cover = ColorMath.shade(c, sat: 0.5...0.85, bri: bri)
        guard let t = theme else { return cover }
        return ColorMath.lerp(cover, ColorMath.shade(t, sat: 0.5...0.85, bri: bri), themeShare)
    }

    /// The wash's upper and lower colours. Dark pages lean from the page colour toward a deep shade of the artwork's
    /// (all the way normally, 80% for the Journal, the lower colour 85% of that); light pages take the artwork's
    /// colours as they are. Ink, Paper and Noir pass no `themeColour` and are unchanged.
    static func washTargets(bg: UInt32, glow: (top: UInt32, bottom: UInt32)?, dark: Bool, editorial: Bool,
                            themeColour: UInt32? = nil) -> (top: UInt32, bottom: UInt32) {
        guard let g = glow else { return (bg, bg) }
        if !dark { return (g.top, g.bottom) }
        let lean = editorial ? 0.8 : 1
        return (ColorMath.mix(bg, deep(g.top, bri: 0.3...0.46, theme: themeColour), lean),
                ColorMath.mix(bg, deep(g.bottom, bri: 0.24...0.38, theme: themeColour), lean * 0.85))
    }
}

/// Each rating site's colours (Android `ratingStyle`): the label's plate and ink, and the number's brand colour.
struct RatingStyle: Equatable {
    let label: String
    let labelBg: UInt32
    let labelInk: UInt32
    let valueInk: UInt32

    static func of(_ r: ExternalRating) -> RatingStyle {
        switch r.source {
        case .imdb: return RatingStyle(label: "IMDb", labelBg: 0xF5C518, labelInk: 0x000000, valueInk: 0xF5C518)
        case .tmdb: return RatingStyle(label: "TMDB", labelBg: 0x0D253F, labelInk: 0x01B4E4, valueInk: 0x01B4E4)
        case .tomatoes:
            let fresh = (r.value <= 10 ? r.value * 10 : r.value) >= 60
            return RatingStyle(label: fresh ? "Fresh" : "Rotten", labelBg: 0xFA320A, labelInk: 0xFFFFFF, valueInk: fresh ? 0xFA5A3C : 0x7FB800)
        case .popcorn: return RatingStyle(label: "Audience", labelBg: 0xFFB400, labelInk: 0x000000, valueInk: 0xFFB400)
        case .metacritic:
            let c: UInt32 = r.value >= 61 ? 0x66CC33 : (r.value >= 40 ? 0xFFCC33 : 0xFF4C4C)
            return RatingStyle(label: "Metacritic", labelBg: c, labelInk: 0x000000, valueInk: c)
        case .letterboxd: return RatingStyle(label: "Letterboxd", labelBg: 0x14181C, labelInk: 0x00E054, valueInk: 0x40BCF4)
        case .trakt: return RatingStyle(label: "Trakt", labelBg: 0xED1C24, labelInk: 0xFFFFFF, valueInk: 0xFF5A5F)
        case .myanimelist: return RatingStyle(label: "MAL", labelBg: 0x2E51A2, labelInk: 0xFFFFFF, valueInk: 0x6E8FD8)
        }
    }
}

/// Rating numbers (Android `RatingInk`): brand colours on dark pages; on light pages they darken (same hue and
/// saturation, value down in steps of 0.02) until they read at 4.5:1. The badges keep their brand colours.
enum RatingInk {
    static let minContrast = 4.5

    static func readable(_ brand: UInt32, behind: UInt32) -> UInt32 {
        let light = ColorMath.contrast(behind, 0x000000) > ColorMath.contrast(behind, 0xFFFFFF)
        if !light || ColorMath.contrast(brand, behind) >= minContrast { return brand }
        let x = ColorMath.hsv(brand)
        var v = x.v
        while v > 0 {
            v = max(0, v - 0.02)
            let c = ColorMath.fromHSV(x.h, x.s, v)
            if ColorMath.contrast(c, behind) >= minContrast { return c }
        }
        return 0x000000
    }

    /// The darkest the page gets under the numbers: on light pages the cover's colour drifts over the page at up to
    /// about 45%, so that mix is what the number must read on. Dark pages: the page itself.
    static func behind(page: UInt32, glow: (top: UInt32, bottom: UInt32)?, dark: Bool) -> UInt32 {
        guard !dark, let g = glow else { return page }
        let darker = ColorMath.contrast(g.top, 0xFFFFFF) >= ColorMath.contrast(g.bottom, 0xFFFFFF) ? g.top : g.bottom
        return ColorMath.lerp(page, darker, 0.45)
    }
}

/// Kept in settings.json as one line ("Black,Plum,Sepia"); an unreadable line is the default look.
extension Look: Codable {
    init(from decoder: Decoder) throws {
        self = Look.decode(try decoder.singleValueContainer().decode(String.self)) ?? Look()
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.singleValueContainer()
        try c.encode(encode())
    }
}
