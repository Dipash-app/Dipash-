import Foundation

/// Title logos are usually drawn for dark backgrounds; one with too little contrast against the page (a dark logo on a
/// dark page, a light one on Paper) is drawn in the page's text colour instead (Android HomeScreen.kt LogoContrast).
enum LogoContrast {
    /// Relative luminance (WCAG) of one sRGB colour, components 0…1.
    static func luminance(r: Double, g: Double, b: Double) -> Double {
        func lin(_ c: Double) -> Double { c <= 0.03928 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4) }
        return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
    }

    /// Average luminance of the visible pixels of RGBA bytes (alpha below 0.2 skipped, the rest weighted by alpha), or
    /// nil when nothing is visible. Premultiplied bytes are un-premultiplied first.
    static func luminance(rgba: [UInt8], premultiplied: Bool = true) -> Double? {
        var sum = 0.0, weight = 0.0
        var i = 0
        while i + 3 < rgba.count {
            let a = Double(rgba[i + 3]) / 255
            if a >= 0.2 {
                let k = premultiplied ? 1 / a : 1
                let l = luminance(r: min(1, Double(rgba[i]) / 255 * k), g: min(1, Double(rgba[i + 1]) / 255 * k), b: min(1, Double(rgba[i + 2]) / 255 * k))
                sum += l * a; weight += a
            }
            i += 4
        }
        return weight > 0 ? sum / weight : nil
    }

    /// WCAG contrast below 2.5:1 between logo and background.
    static func needsTint(logo: Double, background: Double) -> Bool {
        let hi = max(logo, background) + 0.05, lo = min(logo, background) + 0.05
        return hi / lo < 2.5
    }
}
