import Foundation

/*
 * The artwork glow's colours, worked out without any drawing, so each step can be tested on its own (Android
 * 2.13.18, core/design/components/GlowColours.kt):
 *  1. `Glow.pick`: the picture's brightest, most colourful hue (and a second one), not its average.
 *  2. `Glow.washTargets`: those hues as deep, rich shades for a dark page, or clear light ones for a light page.
 *  3. `Glow.guardStrength`: how strong the glow may be so the page's words still read (4.5:1) on its brightest spot.
 *
 * Owner: "In Dipash background glow color always look same faded, dull, and in other app bright glow trickles of the
 * brightest color." Averaging a red, yellow and green cover gave brown; picking by hue keeps the red.
 * Plain Swift on 0xRRGGBB values and RGBA bytes, so all of it is tested on Linux (CoreTests/GlowColoursTests.swift).
 */
enum Glow {
    /// Hue bins of 15 degrees.
    static let bins = 24
    /// The side of the small copy of the artwork that is read (24 x 24 pixels).
    static let sample = 24
    /// How much of the theme's own colour the Journal's wash takes in "Your theme" (the rest is the cover's).
    static let themeShare = 0.5
    /// Below this saturation a colour counts as grey.
    static let neutral = 0.08
    /// How far the second text colour and the accent lean toward the main text colour over a glow.
    static let inkLean = 0.35
    /// The contrast the page's words need on the glow.
    static let minContrast = 4.5

    // ---------- 1. Picking the colours ----------

    /// The picture's glow colours from its pixels (RGBA bytes, row by row, top row first). Each colourful pixel votes
    /// for its hue, the vivid and bright ones most (saturation^1.5 x value^1.2); greys, near-blacks and skin tones
    /// (which would pull every family photo to beige) count little or nothing. The winning hue's own average colour is
    /// the first colour; the strongest hue at least 45 degrees away is the second if it has a real share of the
    /// picture, otherwise the first again. A picture with no colour to speak of (black and white films) keeps the old
    /// average, so its glow stays neutral.
    static func pick(rgba: [UInt8], width: Int, height: Int) -> (top: UInt32, bottom: UInt32)? {
        guard width > 0, height > 0, rgba.count >= width * height * 4 else { return nil }
        var weight = [Double](repeating: 0, count: bins), rs = weight, gs = weight, bs = weight
        var total = 0.0
        for i in 0..<(width * height) {
            let o = i * 4
            if rgba[o + 3] < 128 { continue }
            let r = Int(rgba[o]), g = Int(rgba[o + 1]), b = Int(rgba[o + 2])
            let x = hsv(r, g, b)
            if x.s < 0.25 || x.v < 0.2 { continue }
            var w = pow(x.s, 1.5) * pow(x.v, 1.2)
            if x.h >= 15 && x.h <= 45 && x.s < 0.6 { w *= 0.25 }
            let bin = min(bins - 1, max(0, Int(x.h / (360.0 / Double(bins)))))
            weight[bin] += w; rs[bin] += Double(r) * w; gs[bin] += Double(g) * w; bs[bin] += Double(b) * w; total += w
        }
        // A few stray tinted pixels don't make a colour picture.
        if total < Double(width * height) * 0.01 { return average(rgba: rgba, width: width, height: height) }
        var smooth = [Double](repeating: 0, count: bins)
        for i in 0..<bins {
            let left: Double = weight[(i + bins - 1) % bins], right: Double = weight[(i + 1) % bins]
            smooth[i] = weight[i] + 0.35 * (left + right)
        }
        func colour(_ bin: Int) -> UInt32 {
            func ch(_ v: Double) -> UInt32 { UInt32(min(255, max(0, Int((v / weight[bin]).rounded())))) }
            return ch(rs[bin]) << 16 | ch(gs[bin]) << 8 | ch(bs[bin])
        }
        let filled = (0..<bins).filter { weight[$0] > 0 }
        guard var best = filled.first else { return average(rgba: rgba, width: width, height: height) }
        for b in filled where smooth[b] > smooth[best] { best = b }
        func apart(_ a: Int, _ b: Int) -> Int { min(abs(a - b), bins - abs(a - b)) }
        var second: Int?
        for b in filled where apart(b, best) >= 3 { if second == nil || smooth[b] > smooth[second!] { second = b } }
        let other = second.flatMap { smooth[$0] > 0.12 * smooth[best] ? colour($0) : nil } ?? colour(best)
        return (colour(best), other)
    }

    /// Hue (degrees), saturation and value of 0-255 channels, worked out on whole numbers as Android's `hsvOf`
    /// (so a hue of exactly 45 degrees falls in the same bin on both).
    static func hsv(_ r: Int, _ g: Int, _ b: Int) -> (h: Double, s: Double, v: Double) {
        let mx = max(r, g, b), mn = min(r, g, b), d = Double(mx - mn)
        var h = 0.0
        if d > 0 {
            if mx == r { h = 60 * (Double(g - b) / d).truncatingRemainder(dividingBy: 6) }
            else if mx == g { h = 60 * (Double(b - r) / d + 2) }
            else { h = 60 * (Double(r - g) / d + 4) }
            if h < 0 { h += 360 }
        }
        return (h, mx == 0 ? 0 : d / Double(mx), Double(mx) / 255)
    }

    /// The older colours: the upper and lower halves' averages, colourful pixels counting more (near-black and
    /// near-white skipped).
    static func average(rgba: [UInt8], width: Int, height: Int) -> (top: UInt32, bottom: UInt32)? {
        guard width > 0, height > 0, rgba.count >= width * height * 4 else { return nil }
        func avg(_ rows: Range<Int>) -> UInt32? {
            var r = 0.0, g = 0.0, b = 0.0, n = 0.0
            for y in rows {
                for x in 0..<width {
                    let o = (y * width + x) * 4
                    let pr = Double(rgba[o]), pg = Double(rgba[o + 1]), pb = Double(rgba[o + 2])
                    let mx = max(pr, pg, pb), mn = min(pr, pg, pb)
                    if mx < 20 || mn > 240 { continue }
                    let w = 0.15 + (mx - mn) / 255
                    r += pr * w; g += pg * w; b += pb * w; n += w
                }
            }
            guard n > 0 else { return nil }
            return UInt32(Int(r / n)) << 16 | UInt32(Int(g / n)) << 8 | UInt32(Int(b / n))
        }
        let half = height / 2
        guard let top = avg(0..<half) ?? avg(0..<height) else { return nil }
        return (top, avg(half..<height) ?? top)
    }

    // ---------- 2. Shades ----------

    /// The same hue at a set saturation and brightness. A colour with almost no saturation (a grey from a black and
    /// white film) keeps it, so it never turns into an invented red; faint colours ease up to `sat`'s lower end.
    static func shade(_ c: UInt32, sat: ClosedRange<Double>, val: ClosedRange<Double>) -> UInt32 {
        let x = ColorMath.hsv(c)
        let s: Double
        if x.s <= neutral { s = x.s }
        else if x.s >= 0.3 { s = min(sat.upperBound, max(sat.lowerBound, x.s)) }
        else { s = neutral + (sat.lowerBound - neutral) * (x.s - neutral) / (0.3 - neutral) }
        return ColorMath.fromHSV(x.h, s, min(val.upperBound, max(val.lowerBound, x.v)))
    }

    /// The wash's two colours, the same in the Journal and the classic look. Dark pages: deep, rich shades (the
    /// first a little brighter than the second). Light pages: clear, light shades, drawn thinly over the paper.
    /// `themeColour` (the Journal in "Your theme"): each shade is mixed half-and-half (as Compose's lerp) with the
    /// same shade of the theme's own colour, so two dark themes stay recognisably different under the same cover.
    static func washTargets(bg: UInt32, glow: (top: UInt32, bottom: UInt32)?, dark: Bool,
                            themeColour: UInt32? = nil) -> (top: UInt32, bottom: UInt32) {
        guard let g = glow else { return (bg, bg) }
        func tone(_ c: UInt32, _ sat: ClosedRange<Double>, _ val: ClosedRange<Double>) -> UInt32 {
            let cover = shade(c, sat: sat, val: val)
            guard let t = themeColour else { return cover }
            return ColorMath.lerp(cover, shade(t, sat: sat, val: val), themeShare)
        }
        if dark { return (tone(g.top, 0.75...0.95, 0.50...0.62), tone(g.bottom, 0.70...0.95, 0.32...0.46)) }
        return (tone(g.top, 0.70...0.90, 0.70...0.85), tone(g.bottom, 0.70...0.90, 0.70...0.85))
    }

    // ---------- How it is laid on the page ----------

    /// The glow at full strength: a gradient from the first colour at the top to the second lower down, and two pools
    /// (one at the top left, under the picture; one at the right edge halfway down). Alphas, and the pools' size.
    struct Layout: Equatable {
        let gradTop: Double, gradMid: Double, gradEnd: Double, poolA: Double, poolB: Double, radius: Double

        static func of(dark: Bool, editorial: Bool) -> Layout {
            if dark { return Layout(gradTop: 0.5, gradMid: 0.5, gradEnd: 0.3, poolA: 0.9, poolB: 0.95, radius: 1) }
            // Journal on paper: clearer than the classic light page, still a light page.
            if editorial { return Layout(gradTop: 0.24, gradMid: 0.16, gradEnd: 0.06, poolA: 0.5, poolB: 0.5, radius: 1.15) }
            return Layout(gradTop: 0, gradMid: 0, gradEnd: 0, poolA: 0.36, poolB: 0.36, radius: 1)
        }
    }

    /// Where the pools drift (fractions of the page's width and of its height, capped at 2.4 widths).
    enum Path {
        static let aX0 = 0.12, aX1 = 0.52, aY0 = 0.16, aY1 = 0.30
        static let bX0 = 1.0, bX1 = 0.72, bY0 = 0.42, bY1 = 0.62
    }

    /// The drift's clock starts here and comes to rest two minutes later (Android's 8 s and 128 s).
    static let clockStart = 8.0
    static let clockRest = 128.0

    /// 0 → 1 → 0 over each unit of `x`, with eased ends.
    static func triangle(_ x: Double) -> Double {
        let f = x - x.rounded(.down)
        let lin = f < 0.5 ? f * 2 : 2 - f * 2
        return lin * lin * (3 - 2 * lin)
    }

    /// Where the pools are at `sec` seconds of drift (still: their resting place), as fractions of the page's width
    /// (x) and of its height capped at 2.4 widths (y); and how much each pool breathes (0-1).
    struct Drift: Equatable {
        let ax: Double, ay: Double, bx: Double, by: Double, breath: Double

        static func at(_ sec: Double, still: Bool) -> Drift {
            if still { return Drift(ax: 0.3, ay: 0.4, bx: 0.3, by: 0.5, breath: 0.5) }
            return Drift(ax: triangle(sec / 30), ay: triangle(sec / 22 + 0.25), bx: triangle(sec / 26 + 0.5),
                         by: triangle(sec / 34), breath: (1 - cos(sec / 9 * 3.1416)) / 2)
        }

        /// Pool A's centre (x as a fraction of the width, y as a fraction of the capped height).
        var a: (x: Double, y: Double) {
            (Path.aX0 + (Path.aX1 - Path.aX0) * ax, Path.aY0 + (Path.aY1 - Path.aY0) * ay + 0.02 * sin(ax * 6.283))
        }
        var b: (x: Double, y: Double) { (Path.bX0 + (Path.bX1 - Path.bX0) * bx, Path.bY0 + (Path.bY1 - Path.bY0) * by) }
        /// The pools' radii as fractions of the page's width (before the layout's own size).
        var ra: Double { 0.85 + 0.1 * breath }
        var rb: Double { 0.8 + 0.1 * (1 - breath) }
    }

    // ---------- 3. The readability guard ----------

    /// `top` laid over `under` at `alpha`, as the canvas paints (straight sRGB values).
    private static func over(_ under: UInt32, _ top: UInt32, _ alpha: Double) -> UInt32 {
        ColorMath.mix(under, top, min(1, max(0, alpha)))
    }

    /// The gradient's colour and alpha at `y` (a fraction of the page's height), as the page draws it.
    private static func gradientAt(_ y: Double, _ top: UInt32, _ bottom: UInt32, _ l: Layout, _ sTop: Double, _ sBottom: Double) -> (UInt32, Double) {
        let mid = 0.5
        if y <= mid { return (ColorMath.mix(top, bottom, y / mid), l.gradTop * sTop + (l.gradMid * sBottom - l.gradTop * sTop) * y / mid) }
        return (bottom, (l.gradMid + (l.gradEnd - l.gradMid) * (y - mid) / (1 - mid)) * sBottom)
    }

    /// The page colour at the glow's strongest spots: each pool's centre at the top and bottom of its drift, and the
    /// point between them where both overlap. The words on the page have to read on all of them. `sTop` scales the
    /// first colour (its pool and the top of the gradient), `sBottom` the second (its pool and the rest).
    static func spots(bg: UInt32, top: UInt32, bottom: UInt32, dark: Bool, editorial: Bool, sTop: Double, sBottom: Double? = nil) -> [UInt32] {
        let sB = sBottom ?? sTop
        if sTop <= 0 && sB <= 0 { return [bg] }
        let l = Layout.of(dark: dark, editorial: editorial)
        func base(_ y: Double) -> UInt32 { let (c, a) = gradientAt(y, top, bottom, l, sTop, sB); return over(bg, c, a) }
        var out: [UInt32] = []
        for y in [Path.aY0, Path.aY1] { out.append(over(base(y), top, l.poolA * sTop)) }
        for y in [Path.bY0, Path.bY1] { out.append(over(base(y), bottom, l.poolB * sB)) }
        // Between the pools, about halfway out of each (the pools' edges fade to nothing).
        let mid = (Path.aY1 + Path.bY0) / 2
        out.append(over(over(base(mid), top, 0.45 * l.poolA * sTop), bottom, 0.45 * l.poolB * sB))
        return out
    }

    /// A quieter text colour (second text, brass kickers) over a glow: 35% of the way to the main text colour.
    static func ink(_ ink: UInt32, text: UInt32) -> UInt32 { ColorMath.lerp(ink, text, inkLean) }

    /// The glow's strengths after the guard: `strength` for the first colour (its pool and the top of the page),
    /// `bottomStrength` for the second; and the weakest contrast of the page's words on it.
    struct Guard: Equatable {
        let strength: Double
        let worstContrast: Double
        let bottomStrength: Double
    }

    /// The strongest glow at which every colour in `inks` reads at 4.5:1 on every spot. Light pages: both colours are
    /// turned down together in steps of 0.05. Dark pages: the first colour (the brighter) first, with the second at
    /// full; then the second, if it still has to be. A theme whose own plain page is below 4.5:1 for some colour only
    /// has to keep what it had.
    static func guardStrength(bg: UInt32, top: UInt32, bottom: UInt32, dark: Bool, editorial: Bool, inks: [UInt32]) -> Guard {
        func worst(_ a: Double, _ b: Double) -> Double {
            var w = Double.infinity
            for s in spots(bg: bg, top: top, bottom: bottom, dark: dark, editorial: editorial, sTop: a, sBottom: b) {
                for i in inks { w = min(w, ColorMath.contrast(i, s)) }
            }
            return w
        }
        let need = min(minContrast, worst(0, 0))
        if !dark {
            for step in stride(from: 20, through: 0, by: -1) {
                let st = Double(step) / 20
                let w = worst(st, st)
                if w >= need { return Guard(strength: st, worstContrast: w, bottomStrength: st) }
            }
        }
        for b in stride(from: 20, through: 0, by: -1) {
            let sb = Double(b) / 20
            for a in stride(from: 20, through: 0, by: -1) {
                let sa = Double(a) / 20
                let w = worst(sa, sb)
                if w >= need { return Guard(strength: sa, worstContrast: w, bottomStrength: sb) }
                // Only the first colour's spots fail? Keep lowering it. Otherwise lower the second colour too.
                if worst(0, sb) < need { break }
            }
        }
        return Guard(strength: 0, worstContrast: worst(0, 0), bottomStrength: 0)
    }

    /// Everything the page needs to paint its glow: the two shades and how strong each may be. No cover: the page
    /// colour at full strength (so a cover arriving eases in from the plain page). `inks`: the page's main text and
    /// second text as the page shows them (leaned over a glow on iPhone and iPad; as they are on Apple TV).
    struct Paint: Equatable {
        var top: UInt32
        var bottom: UInt32
        var sTop: Double
        var sBottom: Double

        static func of(bg: UInt32, glow: (top: UInt32, bottom: UInt32)?, dark: Bool, editorial: Bool,
                       themeColour: UInt32?, inks: [UInt32]) -> Paint {
            guard let g = glow else { return Paint(top: bg, bottom: bg, sTop: 1, sBottom: 1) }
            let wash = washTargets(bg: bg, glow: g, dark: dark, themeColour: themeColour)
            let gd = guardStrength(bg: bg, top: wash.top, bottom: wash.bottom, dark: dark, editorial: editorial, inks: inks)
            return Paint(top: wash.top, bottom: wash.bottom, sTop: gd.strength, sBottom: gd.bottomStrength)
        }

        /// `self` eased `t` of the way to `to` (colours in straight sRGB, as the iPhone's glow has always mixed).
        func toward(_ to: Paint, _ t: Double) -> Paint {
            let k = min(1, max(0, t))
            return Paint(top: ColorMath.mix(top, to.top, k), bottom: ColorMath.mix(bottom, to.bottom, k),
                         sTop: sTop + (to.sTop - sTop) * k, sBottom: sBottom + (to.sBottom - sBottom) * k)
        }
    }
}
