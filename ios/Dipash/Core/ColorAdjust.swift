import Foundation

/// Picture colour, −50…+50 each, the same setting as Android's ColorAdjust (saved as "on,brightness,contrast,saturation").
/// Off by default; VLC's adjust filter only runs while it is on and not neutral, because it costs battery
/// (the picture is processed again on every frame).
struct ColorAdjust: Codable, Equatable {
    var on = false
    var brightness = 0
    var contrast = 0
    var saturation = 0

    var neutral: Bool { brightness == 0 && contrast == 0 && saturation == 0 }
    var active: Bool { on && !neutral }

    /// VLC's adjust values (1 = unchanged), kept as gentle as Android's: brightness ±0.25, contrast ±0.5,
    /// saturation ±0.7.
    var vlcBrightness: Float { 1 + Float(brightness) / 200 }
    var vlcContrast: Float { 1 + Float(contrast) / 100 }
    var vlcSaturation: Float { 1 + Float(saturation) * 0.014 }

    var encoded: String { "\(on ? 1 : 0),\(brightness),\(contrast),\(saturation)" }

    static func decode(_ s: String?) -> ColorAdjust {
        let p = (s ?? "").split(separator: ",").compactMap { Int($0.trimmingCharacters(in: .whitespaces)) }
        guard p.count == 4 else { return ColorAdjust() }
        func c(_ v: Int) -> Int { min(50, max(-50, v)) }
        return ColorAdjust(on: p[0] == 1, brightness: c(p[1]), contrast: c(p[2]), saturation: c(p[3]))
    }

    var summary: String {
        if !on { return "Off" }
        if neutral { return "On · unchanged" }
        func sign(_ v: Int) -> String { v > 0 ? "+\(v)" : "\(v)" }
        return [brightness != 0 ? "B \(sign(brightness))" : nil, contrast != 0 ? "C \(sign(contrast))" : nil,
                saturation != 0 ? "S \(sign(saturation))" : nil].compactMap { $0 }.joined(separator: " · ")
    }
}

extension SubSize {
    /// VLC 4's live subtitle scale (1 = normal): the same sizes as the start-up option.
    var liveScale: Float { Float(16) / Float(vlcValue) }
}
