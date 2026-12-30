import Foundation

/// The tall cover at the top of a title page on an iPhone held upright (and an iPad window as narrow, Android 2.13.19
/// `TallCover`): the picture from the very top edge, behind the status bar and the floating back button, as wide as the
/// screen and `height` times that tall, melting into the page's glow with a long smooth fade. The title sits on the end
/// of the fade.
///
/// With the silent trailer, YouTube's player sits directly under the status bar, full width, 16:9, with the back button
/// (left) and the mute button (right) in the row under it, while the cover behind eases into a blurred, darker copy of
/// itself. The header keeps one height in every state, so nothing below moves. These are the pure rules; the drawing is
/// in UI/DetailsView.swift and UI/SilentTrailerView.swift. Colours are 0xRRGGBB.
enum TallCover {
    /// Cover height as a share of the screen's width.
    static let height = 1.08
    /// The fade runs over this share of the cover's height, ending at `Fade.end`.
    static let fadeLength = 0.62
    /// The title starts no higher than this share of the cover's height.
    static let textFromMin = 0.80
    /// The row under the player that holds the back button (left) and the mute button (right), in points.
    static let buttonRow = 56.0
    /// While the trailer plays the cover is this much darker (a black veil over the blurred copy).
    static let dim = 0.30
    /// Width in pixels of the tiny copy that is stretched over the cover as its blurred version.
    static let blurPx = 10
    /// Width in pixels of the copy the checks read.
    static let samplePx = 24
    /// Posters keep more of their top (faces) when cropped; backdrops stay centred.
    static let posterBias = -0.5

    /// Upright, narrow windows only (an iPhone held upright; an iPad only in a window as narrow): Apple TV, iPads and
    /// landscape keep their own headers.
    static func applies(tv: Bool, width: Double, height: Double) -> Bool { !tv && width >= 1 && width <= 600 && height > width }

    /// Where everything goes, in points from the top of the screen. `item` is the page's first item (the page starts
    /// under the status bar): the player and its button row fit inside it, and the title starts right under it.
    struct Layout: Equatable {
        let cover: Double
        let statusBar: Double
        let player: Double
        let item: Double
        var header: Double { statusBar + item }
        /// Where the title starts, as a share of the cover's height.
        var textFrom: Double { header / cover }
        /// The player's top, from the top of the screen: directly under the status bar.
        var playerTop: Double { statusBar }
        var buttonRowTop: Double { statusBar + player }
    }

    /// Uses the real status bar (Dynamic Island and notches included), never a fixed number.
    static func layout(width: Double, statusBar: Double) -> Layout {
        let cover = width * height
        let player = width * 9 / 16
        let item = max(cover * textFromMin - statusBar, player + buttonRow)
        return Layout(cover: cover, statusBar: statusBar, player: player, item: item)
    }

    /// Which picture: a textless TMDB poster (the title is written below it), else the backdrop, else the normal poster.
    struct Pick: Equatable {
        let url: String?
        let poster: Bool
        /// How a cropped picture sits, from -1 (top) to 1 (bottom).
        var biasY: Double { poster ? TallCover.posterBias : 0 }
    }

    static func pick(textless: String?, backdrop: String?, poster: String?) -> Pick {
        if let t = textless { return Pick(url: t, poster: true) }
        if let b = backdrop { return Pick(url: b, poster: false) }
        return Pick(url: poster, poster: true)
    }

    /// The part of an `imgW` by `imgH` picture that a `boxW` by `boxH` box shows when the picture fills it (cropped,
    /// never stretched), with `biasY` from -1 (top) to 1 (bottom), as left, top, right, bottom fractions of the picture.
    static func window(imgW: Int, imgH: Int, boxW: Double, boxH: Double, biasY: Double) -> [Double] {
        guard imgW > 0, imgH > 0, boxW > 0, boxH > 0 else { return [0, 0, 1, 1] }
        let img = Double(imgW) / Double(imgH)
        let box = boxW / boxH
        if img > box {
            let w = box / img
            return [(1 - w) / 2, 0, (1 + w) / 2, 1]
        }
        let h = img / box
        let top = (1 - h) * (biasY + 1) / 2
        return [0, top, 1, top + h]
    }

    /// The cover's opacity at `y` (a share of its height): whole down to the fade, then a long cosine ease to nothing at `end`.
    static func alpha(_ y: Double, end: Double) -> Double {
        let start = end - fadeLength
        if y <= start { return 1 }
        if y >= end { return 0 }
        let t = (y - start) / (end - start)
        return 0.5 * (1 + cos(Double.pi * t))
    }

    /// Gradient stops for the fade mask, (location, opacity): enough of them that the cosine reads as one smooth curve.
    static func stops(end: Double, count: Int = 24) -> [(location: Double, opacity: Double)] {
        let start = max(0, end - fadeLength)
        var out = [(location: 0.0, opacity: 1.0)]
        for i in 0...count {
            let y = start + (end - start) * Double(i) / Double(count)
            out.append((location: y, opacity: alpha(y, end: end)))
        }
        if end < 1 { out.append((location: 1, opacity: 0)) }
        return out
    }

    /// The contrast the words on the fade need, as on the glow.
    static let minContrast = 4.5

    /// Where the fade ends and the weakest contrast of the words over it.
    struct Fade: Equatable {
        let end: Double
        let worstContrast: Double
    }

    /// Where the fade has to end so that every colour in `inks` reads at 4.5:1 wherever the title and the text under it
    /// sit (`textFrom` down to the cover's bottom), over every colour in `behind` (the glow's strongest spots and the
    /// page) with the cover's own colours there (`pixels`, `w` by `h`, the picture as the box shows it), sharp or
    /// blurred and darker. It ends at the cover's bottom when it can, otherwise earlier, at the latest at `textFrom`,
    /// where the cover is gone before the words begin. A theme whose plain page is below that for some colour only has
    /// to keep what it had. Android's `TallCover.guard`.
    static func guardFade(pixels: [UInt32], w: Int, h: Int, textFrom: Double, behind: [UInt32], inks: [UInt32]) -> Fade {
        var band: [(Double, UInt32)] = []
        if w > 0, h > 0, pixels.count >= w * h {
            for row in 0..<h {
                let y = (Double(row) + 0.5) / Double(h)
                if y < textFrom - 0.5 / Double(h) { continue }
                for col in 0..<w {
                    let c = pixels[row * w + col] & 0xFFFFFF
                    band.append((y, c))
                    band.append((y, darker(c)))
                }
            }
        }
        let behindList = behind.isEmpty ? [0x000000] : behind
        func plain() -> Double {
            var m = Double.infinity
            for b in behindList { for i in inks { m = min(m, ColorMath.contrast(i, b)) } }
            return m
        }
        func worst(_ end: Double) -> Double {
            var m = plain()
            for (y, c) in band {
                let a = alpha(y, end: end)
                if a <= 0 { continue }
                for b in behindList {
                    let mix = ColorMath.mix(b, c, a)
                    for i in inks { m = min(m, ColorMath.contrast(i, mix)) }
                }
            }
            return m
        }
        let need = min(minContrast, worst(textFrom))
        var end = 1.0
        while end > textFrom {
            let wst = worst(end)
            if wst >= need { return Fade(end: end, worstContrast: wst) }
            end -= 0.02
        }
        return Fade(end: textFrom, worstContrast: worst(textFrom))
    }

    /// A pixel of the blurred, darker cover (the veil over it while the trailer plays).
    static func darker(_ c: UInt32) -> UInt32 {
        let v = ColorMath.rgb(c)
        return ColorMath.hex(v.r * (1 - dim), v.g * (1 - dim), v.b * (1 - dim))
    }

    /// The average colour of the cover where the status bar sits (its top `until` share), darker while the trailer plays.
    static func topColour(pixels: [UInt32], w: Int, h: Int, until: Double, dimmed: Bool) -> UInt32? {
        guard w > 0, h > 0, pixels.count >= w * h else { return nil }
        let rows = min(h, max(1, Int((until * Double(h)).rounded())))
        var r = 0.0, g = 0.0, b = 0.0
        for row in 0..<rows { for col in 0..<w { let v = ColorMath.rgb(pixels[row * w + col]); r += v.r; g += v.g; b += v.b } }
        let n = Double(rows * w)
        let avg = ColorMath.hex(r / n, g / n, b / n)
        return dimmed ? darker(avg) : avg
    }

    /// Light (white) status bar icons unless dark ones read better on the cover's top.
    static func lightIcons(_ top: UInt32) -> Bool { ColorMath.contrast(0xFFFFFF, top) >= ColorMath.contrast(0x000000, top) }

    /// The contrast the clock and status icons should have (WCAG's 3:1 for icons).
    static let iconContrast = 3.0

    /// iPhone and iPad: a page can't switch the status bar's colour (it follows the app's light or dark look), so where
    /// the cover's top would want the other colour (`lightIcons`), a soft shade of the opposite colour is laid on the
    /// cover behind the status bar, just strong enough (steps of 0.05, at most 0.6) for the icons to read at 3:1.
    /// 0 when they already read. `iconsLight`: the status bar's icons are white (the app's dark look).
    static func statusShade(top: UInt32, iconsLight: Bool) -> Double {
        let icon: UInt32 = iconsLight ? 0xFFFFFF : 0x000000
        let veil: UInt32 = iconsLight ? 0x000000 : 0xFFFFFF
        if ColorMath.contrast(icon, top) >= iconContrast && lightIcons(top) == iconsLight { return 0 }
        var a = 0.05
        while a < 0.6 {
            if ColorMath.contrast(icon, ColorMath.mix(top, veil, a)) >= iconContrast { return a }
            a += 0.05
        }
        return 0.6
    }

    /// The page colours behind the words where the glow is strongest, plus the plain page (Android `glowBehind`): what a
    /// picture fading into the glow has to be checked against.
    static func glowBehind(bg: UInt32, glow: (top: UInt32, bottom: UInt32)?, dark: Bool, editorial: Bool,
                           themeColour: UInt32?, inks: [UInt32]) -> [UInt32] {
        guard glow != nil else { return [bg] }
        let p = Glow.Paint.of(bg: bg, glow: glow, dark: dark, editorial: editorial, themeColour: themeColour, inks: inks)
        return Glow.spots(bg: bg, top: p.top, bottom: p.bottom, dark: dark, editorial: editorial, sTop: p.sTop, sBottom: p.sBottom) + [bg]
    }

    /// A 3 by 3 box blur on RGBA bytes (edges clamped), for the blurred cover: run twice over a copy four times the
    /// tiny one's size, so the stretch shows no creases (Android's coverSample).
    static func boxBlur(rgba: [UInt8], w: Int, h: Int) -> [UInt8] {
        guard w > 0, h > 0, rgba.count >= w * h * 4 else { return rgba }
        var out = rgba
        for y in 0..<h {
            for x in 0..<w {
                var s = [0, 0, 0, 0]
                for dy in -1...1 {
                    let yy = min(h - 1, max(0, y + dy))
                    for dx in -1...1 {
                        let xx = min(w - 1, max(0, x + dx))
                        let i = (yy * w + xx) * 4
                        for k in 0..<4 { s[k] += Int(rgba[i + k]) }
                    }
                }
                let o = (y * w + x) * 4
                for k in 0..<4 { out[o + k] = UInt8((s[k] + 4) / 9) }
            }
        }
        return out
    }

    /// RGBA bytes (row 0 at the top, alpha ignored) as 0xRRGGBB pixels.
    static func pixels(rgba: [UInt8], w: Int, h: Int) -> [UInt32] {
        guard w > 0, h > 0, rgba.count >= w * h * 4 else { return [] }
        return (0..<(w * h)).map { i in UInt32(rgba[i * 4]) << 16 | UInt32(rgba[i * 4 + 1]) << 8 | UInt32(rgba[i * 4 + 2]) }
    }
}

extension Tmdb {
    /// The best-rated poster with no words on it (TMDB's language null or "xx"), from `images` appended to the
    /// details request (`include_image_language=xx,null`), so it costs no extra request. Nil when there is none.
    static func textlessPoster(_ root: JSONObject) -> String? {
        let posters = (root.obj("images") ?? [:]).objs("posters")
        func s(_ o: JSONObject, _ k: String) -> String? {
            guard let v = o[k] as? String else { return nil }
            let t = v.trimmingCharacters(in: .whitespaces)
            return t.isEmpty || t == "null" ? nil : t
        }
        let textless = posters.filter { p in
            let l = s(p, "iso_639_1")
            return (l == nil || l == "xx") && s(p, "file_path") != nil
        }
        // Highest score first, then most votes (a stable sort keeps TMDB's order among equals).
        let best = textless.enumerated().sorted { a, b in
            let va = a.element.double("vote_average") ?? 0, vb = b.element.double("vote_average") ?? 0
            if va != vb { return va > vb }
            let ca = a.element.int("vote_count") ?? 0, cb = b.element.int("vote_count") ?? 0
            if ca != cb { return ca > cb }
            return a.offset < b.offset
        }.first?.element
        return best.flatMap { image(s($0, "file_path"), "w780") }
    }
}
