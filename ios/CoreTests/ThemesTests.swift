import Foundation

// The dice tests use Core's SeededRandom (HomeRows.swift), so every run rolls the same.

/// The theme system ported from Android 2.13.12 / 2.13.13 (ThemesTest, JournalFollowsThemeTest, GlowAndRatingInkTest).
func runThemesTests() {
    // ---------- Palettes and accents ----------

    /// Every palette as offered: dark ones also on true black.
    var offered: [(String, PaletteValues)] = []
    for p in AppPalette.allCases {
        if let d = p.darkVariant { offered.append(("\(p.rawValue) dark", d)); offered.append(("\(p.rawValue) black", d.black)) }
        if let l = p.lightVariant { offered.append(("\(p.rawValue) light", l)) }
    }
    var failures: [String] = []
    for (name, p) in offered {
        for (k, bg) in [("background", p.background), ("surface", p.surface), ("elevated", p.elevated)] where ColorMath.contrast(p.text, bg) < 4.5 {
            failures.append("\(name) text on \(k)")
        }
        for (k, bg) in [("background", p.background), ("surface", p.surface)] where ColorMath.contrast(p.textSecondary, bg) < 4.5 {
            failures.append("\(name) secondary text on \(k)")
        }
        for a in AccentChoice.allCases where a.offeredOn(p) || a == .signature {
            let c = a.on(p)
            for (k, bg) in [("background", p.background), ("surface", p.surface)] where ColorMath.contrast(c, bg) < 3 {
                failures.append("\(name) \(a.rawValue) on \(k) \(String(format: "%.2f", ColorMath.contrast(c, bg)))")
            }
            if ColorMath.contrast(p.onAccent(for: c), c) < 4.5 { failures.append("\(name) text on \(a.rawValue)") }
        }
    }
    check(failures.isEmpty, "every palette and accent offered is readable: \(failures)")

    check(AppPalette.allCases.map(\.label) == ["Obsidian", "Midnight", "Lumière", "Ivory & Gold", "Paper & Ink", "Atelier", "Studio", "Violet", "Aurora",
                                               "Forest", "Mocha", "Nord", "Plum", "Sepia", "Paper white", "Blossom", "Mint", "Linen", "Cloud", "Apricot",
                                               "Sage", "Lilac", "Stone & Brass"], "Android's palettes, in order")
    check(AppPalette.allCases.map(\.rawValue) == ["Obsidian", "Midnight", "Lumiere", "Ivory", "PaperInk", "Atelier", "Studio", "Violet", "Aurora", "Forest",
                                                  "Mocha", "Nord", "Plum", "Sepia", "PaperWhite", "Blossom", "Mint", "Linen", "Cloud", "Apricot", "Sage",
                                                  "Lilac", "Stone"], "Android's palette ids")
    check(AppPalette.darkPalettes.count == 12 && AppPalette.lightPalettes.count == 16, "12 dark, 16 light")
    check(AccentChoice.allCases.count == 27, "27 accents")
    for label in ["Brass", "Studio orange", "AudioYam", "Orchid", "Sunset", "Ocean", "Emerald", "Amber", "Crimson", "Lavender", "Peach", "Mint", "Sky", "Blush",
                  "Champagne", "Sage", "Dusk", "Terracotta", "Slate", "Rosewood", "Deep teal", "Graphite"] {
        check(AccentChoice.allCases.contains { $0.label == label }, "accent \(label)")
    }
    check(PaletteValues.plumDark.background == 0x170D17 && PaletteValues.sepiaLight.background == 0xF4ECDD && PaletteValues.sepiaLight.text == 0x2D2417,
          "AudioHub's colours")
    check(AccentChoice.audioYam.light == 0x0E7490 && AccentChoice.teal.rawValue == "Teal" && AccentChoice.studio.rawValue == "Studio", "accent ids and tones")

    check(AppPalette.obsidian.darkVariant == .obsidian && AppPalette.midnight.darkVariant == .midnight && AppPalette.lumiere.lightVariant == .lumiere,
          "Obsidian, Midnight and Lumière unchanged")
    for t in ThemeMode.allCases { for sys in [true, false] {
        check(Look.fromLegacy(t).palette(systemDark: sys) == t.palette(systemDark: sys), "older \(t.rawValue) gives the same palette (dark \(sys))")
    } }

    let sepia = PaletteValues.sepiaLight
    check(AccentChoice.ocean.on(sepia) == 0x0369A1 && AccentChoice.ocean.on(.nordDark) == 0x7CC8FF, "light palettes take the deeper tone")
    for a in [AccentChoice.champagne, .dusk, .terracotta, .slate, .rosewood, .teal, .graphite] {
        check(!a.offeredOn(sepia) && a.offeredOn(.nordDark) && a.on(sepia) == sepia.accent, "\(a.rawValue): dark palettes only, else the palette's own")
    }
    for p in [PaletteValues.paperInkLight, .paperInkDark, .ivoryLight, .ivoryDark] {
        check(AccentChoice.crimson.on(p) == p.accent && !AccentChoice.crimson.offeredOn(p) && !AccentChoice.signature.offeredOn(p), "own accent only")
    }
    check(PaletteValues.obsidian.onAccent(for: PaletteValues.obsidian.accent) == PaletteValues.obsidian.background, "own ink on the accent when it reads")

    // ---------- Mode ----------

    let auto = Look(mode: .auto, dark: .plum, light: .sepia)
    check(auto.palette(systemDark: true) == .plumDark && auto.palette(systemDark: false) == .sepiaLight, "Auto switches between your two")
    let chosen = Look(mode: .light, dark: .obsidian, light: .sepia).choose(.nord, light: false)
    check(chosen == Look(mode: .dark, dark: .nord, light: .sepia), "a dark palette chosen from Light shows at once, light one kept")
    var backToLight = chosen; backToLight.mode = .light
    check(backToLight.palette(systemDark: true) == .sepiaLight, "back to Light finds your light palette")
    check(Look(mode: .black).choose(.forest, light: false).mode == .black && Look(mode: .black).choose(.mint, light: true).mode == .light, "Black stays Black")
    check(Look(mode: .auto).forcedDark == nil && Look(mode: .light).forcedDark == false && Look(mode: .black).forcedDark == true, "forced dark")

    let blackNord = Look(mode: .black, dark: .nord).palette(systemDark: false)
    let nord = PaletteValues.nordDark
    check(blackNord.background == 0x000000 && blackNord.dark && blackNord.text == nord.text && blackNord.accent == nord.accent, "Black: the palette on true black")
    check((blackNord.surface >> 16) < (nord.surface >> 16) && blackNord.surface != 0 && (blackNord.elevated & 0xFF) > (blackNord.surface & 0xFF), "Black: deeper surfaces, still apart")
    check(PaletteValues.sepiaLight.black == .sepiaLight, "light palettes have no black")

    // ---------- The dice ----------

    var random = SeededRandom(7)
    var dice = ThemeDice()
    var look = Look()
    var accent = AccentChoice.signature
    var seenLight = Set<Bool>()
    var diceOK = true
    for i in 0..<3000 {
        let systemDark = i % 3 != 0
        let before = look.active(systemDark: systemDark)
        let roll = dice.roll(look: look, accent: accent, systemDark: systemDark, using: &random)
        let light = roll.look.mode == .light
        seenLight.insert(light)
        let picked = light ? roll.look.light : roll.look.dark
        let ok = (roll.look.mode == .light || roll.look.mode == .dark)
            && picked != before && !picked.keepsOwnAccent && picked.variant(light: light) != nil
            && roll.accent != .signature && roll.accent != accent && (!light || roll.accent.light != nil)
            && roll.name == (roll.accent == picked.ownAccent ? picked.label : "\(picked.label) · \(roll.accent.label)")
            && dice.previous == ThemeDice.Saved(look: look, accent: accent)
            && (light ? roll.look.dark == look.dark : roll.look.light == look.light)
        if !ok { diceOK = false; print("dice roll \(i): \(roll)"); break }
        look = roll.look; accent = roll.accent
    }
    check(diceOK, "the dice follows AudioHub's rules (never the palette on screen, a new accent, the other side kept)")
    check(seenLight == [true, false], "the dice rolls light and dark")
    var d2 = ThemeDice()
    var r3 = SeededRandom(3)
    let named = d2.roll(look: Look(mode: .dark, dark: .obsidian), accent: .signature, systemDark: true, journal: .noir, using: &r3)
    check(named.name.contains(" · ") || named.name == (named.look.mode == .light ? named.look.light : named.look.dark).label, "the dice names the palette and accent")
    check(d2.previous?.journal == .noir, "the dice keeps the Journal palette from before")

    // ---------- Names, settings and backups ----------

    check(ThemeMode.parse("Plum") == .obsidian && ThemeMode.parse("Light") == .lumiere, "old and unknown theme names")
    check(AccentChoice.parse("Gold") == .signature && AccentChoice.parse("Neon") == .signature && AccentChoice.parse("Emerald") == .emerald, "accent names")
    check(Look.read(mode: nil, dark: nil, light: nil, theme: .lumiere) == Look(mode: .light, dark: .obsidian, light: .lumiere), "no new keys: Lumière")
    check(Look.read(mode: nil, dark: nil, light: nil, theme: .midnight) == Look(mode: .dark, dark: .midnight), "no new keys: Midnight")
    check(Look.read(mode: nil, dark: nil, light: nil, theme: .system) == Look(mode: .auto), "no new keys: Auto")
    check(Look.read(mode: "Neon", dark: "Future", light: "Sepia2", theme: .obsidian) == Look(), "unknown names fall back")
    check(Look.read(mode: "Dark", dark: "Sepia", light: "Plum", theme: .obsidian) == Look(mode: .dark), "a palette on the wrong side falls back")
    check(Look.read(mode: "Black", dark: "Plum", light: "Sepia", theme: .obsidian) == Look(mode: .black, dark: .plum, light: .sepia), "a full look reads")
    check(Look(mode: .black, dark: .midnight).legacy() == .midnight && Look(mode: .dark, dark: .plum).legacy() == .obsidian
          && Look(mode: .light, light: .sepia).legacy() == .lumiere && Look(mode: .auto, dark: .nord).legacy() == .system, "nearest older theme")
    let l = Look(mode: .auto, dark: .aurora, light: .cloud)
    check(l.encode() == "Auto,Aurora,Cloud" && Look.decode(l.encode()) == l && Look.decode("nonsense") == nil, "encode and decode")

    // settings.json: older files load, the look is kept, "theme" is still written.
    let oldFile = try! JSONDecoder().decode(AppSettings.self, from: Data(#"{"theme":"Midnight","accent":"Rose"}"#.utf8))
    check(oldFile.look == Look(mode: .dark, dark: .midnight) && oldFile.accent == .rose && oldFile.theme == .midnight, "older settings file becomes a look")
    var st = AppSettings()
    st.setLook(Look(mode: .black, dark: .plum, light: .sepia), accent: .emerald)
    check(st.theme == .obsidian, "theme follows the look")
    let saved = try! JSONEncoder().encode(st)
    let savedObj = (try? JSONSerialization.jsonObject(with: saved)) as? [String: Any] ?? [:]
    check(savedObj["look"] as? String == "Black,Plum,Sepia" && savedObj["theme"] as? String == "Obsidian", "look and nearest theme written")
    let reread = try! JSONDecoder().decode(AppSettings.self, from: saved)
    check(reread.look == st.look && reread.accent == .emerald, "the look survives a save")

    // Backups: Android's keys, both ways.
    let portable = st.portable(base: [:])
    check(portable.str("theme") == "Obsidian" && portable.str("accent") == "Emerald" && portable.str("lookMode") == "Black"
          && portable.str("paletteDark") == "Plum" && portable.str("paletteLight") == "Sepia", "backups carry Android's look keys")
    var restored = AppSettings()
    restored.apply(portable: portable)
    check(restored.look == st.look && restored.accent == .emerald, "a backup restores the look")
    restored.apply(portable: ["theme": "Midnight", "accent": "Rose"])
    check(restored.look == Look(mode: .dark, dark: .midnight, light: .sepia) && restored.accent == .rose, "an older backup keeps the light palette chosen here")
    restored.apply(portable: ["theme": "Lumiere", "lookMode": "Neon", "paletteDark": "Future", "paletteLight": "Glass", "accent": "Laser"])
    check(restored.look == Look(mode: .light, dark: .obsidian, light: .lumiere) && restored.accent == .signature, "a newer backup: defaults, no crash")
    // A backup as Android 2.13.13 writes it.
    let android = try! JSONSerialization.jsonObject(with: Data(#"{"theme":"Lumiere","accent":"Peach","lookMode":"Light","paletteDark":"Forest","paletteLight":"Linen"}"#.utf8)) as! JSONObject
    var fromAndroid = AppSettings()
    fromAndroid.apply(portable: android)
    check(fromAndroid.look == Look(mode: .light, dark: .forest, light: .linen) && fromAndroid.accent == .peach, "Android's backup reads")
    check(fromAndroid.portable(base: android).str("paletteLight") == "Linen" && fromAndroid.portable(base: android).str("theme") == "Lumiere", "and goes back the same")

    // ---------- The Journal follows a theme choice (JournalFollowsThemeTest) ----------

    var j = AppSettings()
    j.journal = false; j.journalPalette = .ink
    j.setLook(Look(mode: .dark, dark: .plum), pick: .chosen)
    check(j.journalPalette == .ink, "Journal off: a choice leaves its colours")
    j.journal = true
    j.setLook(Look(mode: .dark, dark: .plum), pick: .chosen)
    check(j.journalPalette == .yours && j.look.dark == .plum, "a palette picked with the Journal on: Your theme")
    j.journalPalette = .ink; j.setAccent(.emerald, pick: .chosen)
    check(j.journalPalette == .yours && j.accent == .emerald, "an accent picked: Your theme")
    j.journalPalette = .ink; j.setLook(Look.fromLegacy(.lumiere, current: j.look), pick: .chosen)
    check(j.journalPalette == .yours, "a mode picked: Your theme")
    j.setLook(Look(mode: .light, dark: .obsidian, light: .sepia), accent: .rose, pick: .restore(.noir))
    check(j.journalPalette == .noir && j.accent == .rose, "Undo brings the Journal colours back")
    j.setLook(Look(mode: .dark, dark: .plum), accent: .emerald, pick: .chosen)
    j.journalPalette = .ink
    check(j.look.dark == .plum, "tapping Ink keeps the theme that was picked")
    let journalBackup = j.portable(base: [:])
    j.setLook(Look(), accent: .signature)
    check(j.journalPalette == .ink, "a plain set keeps Ink")
    j.apply(portable: journalBackup)
    check(j.journalPalette == .ink && j.look.dark == .plum && j.accent == .emerald, "a restore never switches the Journal")
    // The dice with the Journal on, and its Undo.
    var jd = ThemeDice()
    var rj = SeededRandom(11)
    let rolled = jd.roll(look: j.look, accent: j.accent, systemDark: true, journal: j.journal ? j.journalPalette : nil, using: &rj)
    j.setLook(rolled.look, accent: rolled.accent, pick: .chosen)
    check(j.journalPalette == .yours, "a roll switches the Journal to Your theme")
    j.restore(jd.previous!)
    check(j.journalPalette == .ink && j.look.dark == .plum && j.accent == .emerald, "the dice's Undo restores look, accent and Journal colours")
    var off = AppSettings()
    off.journalPalette = .paper
    var od = ThemeDice()
    var ro = SeededRandom(5)
    let r = od.roll(look: off.look, accent: off.accent, systemDark: true, journal: off.journal ? off.journalPalette : nil, using: &ro)
    off.setLook(r.look, accent: r.accent, pick: .chosen)
    off.restore(od.previous!)
    check(off.journalPalette == .paper && off.look == Look(), "Journal off: Undo leaves its colours alone")
    // Under Ink no theme is in use; "Your theme" follows the palette and accent.
    var shown = AppSettings()
    shown.journal = true
    check(shown.journalOwnColours(phone: true) && !shown.journalOwnColours(phone: false), "Ink: no tile marked chosen (phone only)")
    shown.setLook(Look(mode: .light, light: .mint), accent: .ocean, pick: .chosen)
    check(!shown.journalOwnColours(phone: true) && shown.journalYours(phone: true), "Your theme after a pick")
    check(shown.palette(systemDark: true, phone: true) == .mintLight && shown.accentHex(systemDark: true, phone: true) == 0x0369A1, "Your theme: Mint with Ocean's deeper tone")

    // ---------- The glow (GlowAndRatingInkTest) ----------

    func distance(_ a: UInt32, _ b: UInt32) -> Double {
        let x = ColorMath.rgb(a), y = ColorMath.rgb(b)
        return ((x.r - y.r) * (x.r - y.r) + (x.g - y.g) * (x.g - y.g) + (x.b - y.b) * (x.b - y.b)).squareRoot()
    }
    let covers: [(top: UInt32, bottom: UInt32)] = [(0x6FBF9A, 0x1E4A3C), (0xE08A3C, 0x5A2A12), (0x4A78C8, 0x16264A), (0x8A8A8A, 0x3A3A3A)]
    let forest = AppPalette.forest.darkVariant!, violet = AppPalette.violet.darkVariant!
    func yours(_ p: PaletteValues, _ g: (top: UInt32, bottom: UInt32)) -> (top: UInt32, bottom: UInt32) {
        Glow.washTargets(bg: p.background, glow: g, dark: true, editorial: true, themeColour: p.accent)
    }
    func before(_ p: PaletteValues, _ g: (top: UInt32, bottom: UInt32)) -> (top: UInt32, bottom: UInt32) {
        Glow.washTargets(bg: p.background, glow: g, dark: true, editorial: true)
    }
    for g in covers {
        let was = distance(before(forest, g).top, before(violet, g).top)
        let now = distance(yours(forest, g).top, yours(violet, g).top)
        check(now >= 0.08 && now >= was * 3, "cover \(String(g.top, radix: 16)): Forest and Violet \(String(format: "%.3f", now)) apart (was \(String(format: "%.3f", was)))")
        // The classic (non-Journal) wash too.
        let classicWas = distance(Glow.deep(g.top, bri: 0.3...0.46), Glow.deep(g.top, bri: 0.3...0.46))
        let classicNow = distance(Glow.deep(g.top, bri: 0.3...0.46, theme: forest.accent), Glow.deep(g.top, bri: 0.3...0.46, theme: violet.accent))
        check(classicNow >= 0.08 && classicNow > classicWas, "classic wash differs too")
        for p in [forest, violet] {
            check(distance(yours(p, g).top, p.background) >= 0.1, "the glow is still there over \(String(p.background, radix: 16))")
            let nowC = ColorMath.contrast(p.text, yours(p, g).top), wasC = ColorMath.contrast(p.text, before(p, g).top)
            check(nowC >= min(wasC, 7) - 0.05, "text over the glow reads: \(String(format: "%.2f", nowC)) (was \(String(format: "%.2f", wasC)))")
        }
        let ink = PaletteValues.journalInk
        let inkNow = Glow.washTargets(bg: ink.background, glow: g, dark: true, editorial: true, themeColour: nil)
        // What the iPhone's Journal glow worked out before (page mixed 80% / 68% toward the cover's deep shade).
        let inkWas = (ColorMath.mix(ink.background, ColorMath.shade(g.top, sat: 0.5...0.85, bri: 0.3...0.46), 0.8),
                      ColorMath.mix(ink.background, ColorMath.shade(g.bottom, sat: 0.5...0.85, bri: 0.24...0.38), 0.68))
        check(inkNow.top == inkWas.0 && inkNow.bottom == inkWas.1, "Ink, Paper and Noir unchanged")
    }
    check(Glow.washTargets(bg: 0x123456, glow: nil, dark: true, editorial: true, themeColour: 0xFF0000) == (0x123456, 0x123456), "no cover: the page")
    check(Glow.washTargets(bg: 0xFFFFFF, glow: covers[0], dark: false, editorial: true, themeColour: 0xFF0000) == covers[0], "light pages: the cover as it is")
    // UIKit's own shade and this one agree on a known colour (HSV round trip).
    check(ColorMath.fromHSV(ColorMath.hsv(0x6FBF9A).h, ColorMath.hsv(0x6FBF9A).s, ColorMath.hsv(0x6FBF9A).v) == 0x6FBF9A, "HSV round trip")
    check(ColorMath.lerp(0x336699, 0x336699, 0.5) == 0x336699 && ColorMath.lerp(0x000000, 0xFFFFFF, 1) == 0xFFFFFF, "Oklab lerp ends")

    // ---------- Rating numbers ----------

    var brands: [UInt32] = []
    for s in RatingSource.allCases { for v in [95.0, 50.0, 20.0, 8.5] {
        let c = RatingStyle.of(ExternalRating(source: s, value: v, display: "\(v)")).valueInk
        if !brands.contains(c) { brands.append(c) }
    } }
    let lightPages = AppPalette.lightPalettes.map { $0.lightVariant!.background } + [PaletteValues.journalPaper.background]
    var inkFailures: [String] = []
    for page in lightPages {
        for behind in covers.map({ RatingInk.behind(page: page, glow: $0, dark: false) }) + [page] {
            for b in brands where ColorMath.contrast(RatingInk.readable(b, behind: behind), behind) < RatingInk.minContrast {
                inkFailures.append("\(String(b, radix: 16)) on \(String(behind, radix: 16))")
            }
        }
    }
    check(inkFailures.isEmpty, "rating numbers read on every light page, even under the cover's tint: \(inkFailures)")
    check(RatingStyle.of(ExternalRating(source: .imdb, value: 7.3, display: "7.3")).labelBg == 0xF5C518, "IMDb's badge keeps its colour")
    check(RatingInk.readable(0xF5C518, behind: PaletteValues.lumiere.background) != 0xF5C518, "IMDb's yellow number darkens on Lumière")
    var darkKept = true
    for page in AppPalette.darkPalettes.map({ $0.darkVariant!.background }) + [PaletteValues.journalInk.background] {
        for b in brands where RatingInk.readable(b, behind: RatingInk.behind(page: page, glow: covers[0], dark: true)) != b { darkKept = false }
    }
    check(darkKept, "dark pages keep the brand colours")
}
