import SwiftUI
import AppKit
import CoreText
import ImageIO

/// Dipash for Mac (test version): Dipash's signature look, charcoal and champagne, fixed for now (the other looks
/// and the Cinema Journal come with the full Mac design). The shared files compiled for the Mac (PlayFlow's
/// FindingOverlay) read the same names as the iPhone's Theme.
enum Theme {
    static let palette = PaletteValues.obsidian

    static var background: Color { color(palette.background) }
    static var surface: Color { color(palette.surface) }
    static var surfaceHigh: Color { color(palette.elevated) }
    /// The accent (champagne gold).
    static var gold: Color { color(palette.accent) }
    static var onGold: Color { color(palette.onAccent(for: palette.accent)) }
    static var text: Color { color(palette.text) }
    static var secondary: Color { color(palette.textSecondary) }
    static var divider: Color { color(palette.divider) }

    /// DM Serif Display for titles, Manrope for the interface (bundled, as on the iPhone).
    static func display(_ size: CGFloat) -> Font {
        fontsReady ? .custom("DMSerifDisplay-Regular", size: size) : .system(size: size, weight: .bold, design: .serif)
    }
    static func ui(_ size: CGFloat, _ weight: Font.Weight = .regular) -> Font {
        fontsReady ? Font.custom("Manrope", size: size).weight(weight) : .system(size: size, weight: weight)
    }

    private static var fontsTried = false
    private(set) static var fontsReady = false

    static func registerFonts() {
        guard !fontsTried else { return }
        fontsTried = true
        for name in ["Manrope", "DMSerifDisplay-Regular"] {
            guard let url = Bundle.main.url(forResource: name, withExtension: "ttf") else { continue }
            CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
        }
        fontsReady = NSFont(name: "DMSerifDisplay-Regular", size: 12) != nil && NSFontManager.shared.availableFontFamilies.contains("Manrope")
    }

    private static func color(_ hex: UInt32) -> Color {
        Color(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255, opacity: 1)
    }
}

/// Pictures for the shared AppModel (a saved moment's frame becomes a small JPEG), the same rules as the iPhone's.
enum ImageLoader {
    static func decode(_ data: Data, maxPixels: CGFloat) -> NSImage? {
        guard let src = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        let opts: [CFString: Any] = [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true,
                                     kCGImageSourceThumbnailMaxPixelSize: maxPixels, kCGImageSourceShouldCacheImmediately: true]
        guard let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary) else { return nil }
        return NSImage(cgImage: cg, size: NSSize(width: cg.width, height: cg.height))
    }
}

extension NSImage {
    /// The UIImage call the shared code uses.
    func jpegData(compressionQuality: CGFloat) -> Data? {
        guard let cg = cgImage(forProposedRect: nil, context: nil, hints: nil) else { return nil }
        return NSBitmapImageRep(cgImage: cg).representation(using: .jpeg, properties: [.compressionFactor: compressionQuality])
    }
}

/// A poster or still from a catalogue address (AsyncImage keeps them in the shared URL cache).
struct MacPoster: View {
    let url: String?
    var width: CGFloat = 150

    var body: some View {
        AsyncImage(url: url.flatMap(URL.init(string:))) { phase in
            if let image = phase.image {
                image.resizable().aspectRatio(contentMode: .fill)
            } else {
                Theme.surfaceHigh
            }
        }
        .frame(width: width, height: width * 1.5)
        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
    }
}
