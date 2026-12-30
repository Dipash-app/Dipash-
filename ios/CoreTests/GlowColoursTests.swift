import Foundation

/// Owner: "In Dipash background glow color always look same faded, dull, and in other app bright glow trickles of
/// the brightest color." The glow picks the picture's strongest hue and shows it as a rich shade, as strong as the
/// page's words allow. Same cases as Android's GlowColoursTest (2.13.18).
func runGlowColoursTests() {
    /// A picture made of `parts` (colour, number of pixels), 24 x 24 like the real one, as RGBA bytes.
    func picture(_ parts: [(UInt32, Int)]) -> [UInt8] {
        var out: [UInt8] = []
        for (c, n) in parts {
            for _ in 0..<n { out += [UInt8((c >> 16) & 0xFF), UInt8((c >> 8) & 0xFF), UInt8(c & 0xFF), 255] }
        }
        check(out.count == 576 * 4, "picture has \(out.count / 4) pixels")
        return out
    }
    func hsv(_ c: UInt32) -> (h: Double, s: Double, v: Double) { Glow.hsv(Int((c >> 16) & 0xFF), Int((c >> 8) & 0xFF), Int(c & 0xFF)) }
    func hueApart(_ a: Double, _ b: Double) -> Double { min(abs(a - b), 360 - abs(a - b)) }
    func show(_ c: UInt32) -> String { let x = hsv(c); return String(format: "h%.0f s%.2f v%.2f", x.h, x.s, x.v) }

    // Like the owner's cover: red, yellow and green clothes, faces, a warm background.
    let family = picture([(0xC62828, 110), (0xF2C12E, 110), (0x2E8B3E, 110), (0xD9A07A, 140), (0x5A2E1E, 106)])

    // A many-coloured cover glows in its strongest colour, not brown.
    if let avg = Glow.average(rgba: family, width: 24, height: 24)?.top, let g = Glow.pick(rgba: family, width: 24, height: 24) {
        let x = hsv(g.top)
        check(x.s > 0.7, "picked \(show(g.top))")
        check([0.0, 45, 132].allSatisfy { hueApart(hsv(avg).h, $0) > 10 } && hsv(avg).s < x.s, "the old average was none of the colours: \(show(avg))")
        check([0.0, 45, 132].contains { hueApart(x.h, $0) < 12 }, "one of the clothes' colours, not skin or brown: \(show(g.top))")
        check(hueApart(x.h, hsv(g.bottom).h) >= 45, "second colour is another hue: \(show(g.top)) / \(show(g.bottom)) \(String(g.top, radix: 16)) \(String(g.bottom, radix: 16))")
    } else { check(false, "family cover picks colours") }

    // Skin does not win over a clear colour.
    if let g = Glow.pick(rgba: picture([(0xD9A07A, 380), (0x1E5BC8, 120), (0x202020, 76)]), width: 24, height: 24) {
        check(hueApart(hsv(g.top).h, 218) < 15, "skin loses to blue: \(show(g.top))")
    } else { check(false, "skin cover picks colours") }

    // A one-colour cover uses it twice.
    if let g = Glow.pick(rgba: picture([(0x1478C8, 300), (0x0B3D91, 200), (0x050505, 76)]), width: 24, height: 24) {
        check(hueApart(hsv(g.top).h, hsv(g.bottom).h) < 45, "one-colour cover: one hue")
    } else { check(false, "blue cover picks colours") }

    // A small second colour is ignored.
    if let g = Glow.pick(rgba: picture([(0xC62828, 400), (0x1E5BC8, 8), (0x101010, 168)]), width: 24, height: 24) {
        check(g.top == g.bottom, "a few blue pixels don't make a second colour")
    } else { check(false, "red cover picks colours") }

    // Black and white stays neutral, on dark and light pages.
    if let g = Glow.pick(rgba: picture([(0xE0E0E0, 150), (0x7A7A7A, 200), (0x2A2A2A, 150), (0x101010, 76)]), width: 24, height: 24) {
        for dark in [true, false] {
            let w = Glow.washTargets(bg: 0x000000, glow: g, dark: dark)
            check(hsv(w.top).s <= 0.1 && hsv(w.bottom).s <= 0.1, "black and white stays neutral (dark \(dark)): \(show(w.top)) \(show(w.bottom))")
        }
    } else { check(false, "black and white cover gives a glow") }

    check(Glow.pick(rgba: [UInt8](repeating: 0, count: 576 * 4).enumerated().map { $0.offset % 4 == 3 ? 255 : 0 }, width: 24, height: 24) == nil,
          "an all-black picture gives no glow")
    check(Glow.pick(rgba: [1, 2, 3], width: 24, height: 24) == nil, "too few bytes gives no glow")

    // Shades: dark pages rich, light pages clear (every hue, and a brown).
    let hues = stride(from: 0, to: 360, by: 30).map { ColorMath.fromHSV(Double($0), 0.8, 0.8) }
    let covers: [(top: UInt32, bottom: UInt32)] = hues.map { ($0, ColorMath.fromHSV(hsv($0).h + 120, 0.7, 0.5)) } + [(0x8F5443, 0x50291D), (0x8A8A8A, 0x3A3A3A)]
    func within(_ x: Double, _ r: ClosedRange<Double>) -> Bool { x >= r.lowerBound - 0.01 && x <= r.upperBound + 0.01 }
    var shadeFails: [String] = []
    for g in covers.dropLast() {
        let d = Glow.washTargets(bg: 0x000000, glow: g, dark: true)
        if !(within(hsv(d.top).s, 0.75...0.95) && within(hsv(d.top).v, 0.50...0.62)) { shadeFails.append("top \(show(d.top))") }
        if !(within(hsv(d.bottom).s, 0.70...0.95) && within(hsv(d.bottom).v, 0.32...0.46)) { shadeFails.append("bottom \(show(d.bottom))") }
        let l = Glow.washTargets(bg: 0xFFFFFF, glow: g, dark: false)
        for c in [l.top, l.bottom] where !(within(hsv(c).s, 0.70...0.90) && within(hsv(c).v, 0.70...0.85)) { shadeFails.append("light \(show(c))") }
    }
    check(shadeFails.isEmpty, "shades within the targets: \(shadeFails)")

    // HSV round trips.
    for c: UInt32 in [0xC62828, 0x2E8B3E, 0x1478C8, 0xF2C12E] {
        let x = hsv(c)
        check(ColorMath.fromHSV(x.h, x.s, x.v) == c, "HSV round trip \(String(c, radix: 16))")
    }

    // ---------- The readability guard ----------

    let pages: [PaletteValues] = [.journalInk, .journalPaper, .journalNoir] + AppPalette.allCases.flatMap { [$0.darkVariant, $0.lightVariant].compactMap { $0 } }
    func inks(_ p: PaletteValues) -> [UInt32] { [p.text, Glow.ink(p.textSecondary, text: p.text)] }
    var guardFails: [String] = []
    for p in pages {
        for editorial in [false, true] {
            for g in covers {
                for theme in [nil, p.accent] {
                    let w = Glow.washTargets(bg: p.background, glow: g, dark: p.dark, themeColour: theme)
                    let gd = Glow.guardStrength(bg: p.background, top: w.top, bottom: w.bottom, dark: p.dark, editorial: editorial, inks: inks(p))
                    let plain = inks(p).map { ColorMath.contrast($0, p.background) }.min()!
                    if !(0...1).contains(gd.strength) || !(0...1).contains(gd.bottomStrength) { guardFails.append("strength \(gd.strength)") }
                    // Checked again here from the spots, not trusted from the guard.
                    let worst = Glow.spots(bg: p.background, top: w.top, bottom: w.bottom, dark: p.dark, editorial: editorial, sTop: gd.strength, sBottom: gd.bottomStrength)
                        .map { s in inks(p).map { ColorMath.contrast($0, s) }.min()! }.min()!
                    if worst < min(Glow.minContrast, plain) - 1e-6 {
                        guardFails.append("\(String(p.background, radix: 16)) cover \(String(g.top, radix: 16)): \(String(format: "%.2f", worst))")
                    }
                }
            }
        }
    }
    check(guardFails.isEmpty, "every page reads at 4.5:1 on the glow's brightest spot: \(guardFails.prefix(5))")

    // Deep colours keep most of the glow; yellow is turned down more.
    func strength(_ g: (top: UInt32, bottom: UInt32)) -> Double {
        let ink = PaletteValues.journalInk
        let w = Glow.washTargets(bg: ink.background, glow: g, dark: true)
        return Glow.guardStrength(bg: ink.background, top: w.top, bottom: w.bottom, dark: true, editorial: true, inks: inks(ink)).strength
    }
    let red = strength((0xC62828, 0x2E8B3E)), blue = strength((0x1478C8, 0x0E8C8C)), yellow = strength((0xF4C20D, 0xB98500))
    check(red >= 0.7 && blue >= 0.7, "red \(red), blue \(blue) keep most of the glow")
    check(yellow < red, "yellow \(yellow) is turned down more than red \(red)")

    // Quieter words lean a third of the way to the text.
    let leaned = Glow.ink(0xAAA69E, text: 0xE9E4DB)
    check(leaned == ColorMath.lerp(0xAAA69E, 0xE9E4DB, 0.35), "second text leans 35% toward the text")
    check(ColorMath.contrast(leaned, 0x000000) > ColorMath.contrast(0xAAA69E, 0x000000), "and reads better on a dark page")

    // The glow is brighter than the old wash: the owner's page measured about (80, 42, 29).
    if let g = Glow.pick(rgba: family, width: 24, height: 24) {
        let t = Glow.washTargets(bg: PaletteValues.journalNoir.background, glow: g, dark: true).top
        check(hsv(t).s >= 0.75 && hsv(t).v >= 0.5, "the new shade is rich: \(show(t))")
        check(hsv(0x502A1D).v < 0.35, "the old one was dark")
    }

    // ---------- The drift and the paint ----------

    let still = Glow.Drift.at(50, still: true)
    check(still == Glow.Drift.at(3, still: true), "still: the pools rest in one place")
    var minAX = 1.0, maxAX = 0.0, minBY = 1.0, maxBY = 0.0
    for t in stride(from: 0.0, through: 400, by: 0.5) {
        let d = Glow.Drift.at(t, still: false)
        minAX = min(minAX, d.a.x); maxAX = max(maxAX, d.a.x); minBY = min(minBY, d.b.y); maxBY = max(maxBY, d.b.y)
    }
    check(abs(minAX - Glow.Path.aX0) < 0.01 && abs(maxAX - Glow.Path.aX1) < 0.01, "pool A drifts across its path: \(minAX)-\(maxAX)")
    check(abs(minBY - Glow.Path.bY0) < 0.01 && abs(maxBY - Glow.Path.bY1) < 0.01, "pool B drifts down its path: \(minBY)-\(maxBY)")
    check(Glow.triangle(0) == 0 && Glow.triangle(0.5) == 1 && Glow.triangle(1) == 0, "triangle 0 → 1 → 0")
    check(Glow.clockRest - Glow.clockStart == 120, "the drift rests after two minutes")
    let none = Glow.Paint.of(bg: 0x101112, glow: nil, dark: true, editorial: true, themeColour: nil, inks: inks(.journalInk))
    check(none == Glow.Paint(top: 0x101112, bottom: 0x101112, sTop: 1, sBottom: 1), "no cover: the plain page")
    let some = Glow.Paint.of(bg: 0x101112, glow: (0xC62828, 0x2E8B3E), dark: true, editorial: true, themeColour: nil, inks: inks(.journalInk))
    check(none.toward(some, 1) == some && none.toward(some, 0) == none, "the paint eases from the page to the cover")
}
