import SwiftUI
import UIKit
import CoreText
import ImageIO

extension Color {
    /// 0xRRGGBB.
    init(hex: UInt32, opacity: Double = 1) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255, opacity: opacity)
    }
}

extension UIColor {
    /// As 0xRRGGBB (for the colour sums in Core).
    var hex: UInt32 {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        getRed(&r, green: &g, blue: &b, alpha: &a)
        return ColorMath.hex(Double(r), Double(g), Double(b))
    }
}

extension ArtworkGlow {
    /// The two colours as 0xRRGGBB, for Core's glow and rating sums.
    var hexes: (top: UInt32, bottom: UInt32) { (top, bottom) }
}

/// The palettes of the Android app (Looks.swift: Light, Dark, Black or Auto, AudioHub's palettes) with its accents.
/// RootView applies the chosen one before drawing; a change redraws the screens.
enum Theme {
    private(set) static var palette: PaletteValues = .obsidian
    private(set) static var accentHex: UInt32 = PaletteValues.obsidian.accent
    /// Changes whenever the look changes (RootView redraws everything with it).
    private(set) static var key = "Obsidian|Signature|dark"

    /// True while the Cinema Journal design is on (iPhone, iPad, and Apple TV with its own TV screens).
    private(set) static var journal = false
    /// True while the Journal shows "Your theme": its glow also carries the palette's own colour (Glow.washTargets).
    private(set) static var journalYours = false

    /// An iPhone (by device; the Journal's layouts follow size classes instead, JournalWideReader).
    @MainActor static var isPhone: Bool {
        #if os(iOS)
        return UIDevice.current.userInterfaceIdiom == .phone
        #else
        return false
        #endif
    }

    /// Where the Cinema Journal is offered: everywhere. iPhone; iPad (with room, its own layouts, JournalPage);
    /// Apple TV (its own TV screens, DipashTV/TVJournal*.swift, as on Google TV).
    static var journalDevice: Bool { true }

    @MainActor static func apply(_ s: AppSettings, systemDark: Bool) {
        registerFonts()
        let phone = journalDevice
        let p = s.palette(systemDark: systemDark, phone: phone)
        palette = p
        accentHex = s.accentHex(systemDark: systemDark, phone: phone)
        journal = s.journalOn(phone: phone)
        journalYours = s.journalYours(phone: phone)
        key = "\(s.look.encode())|\(s.accent.rawValue)|\(p.dark ? "dark" : "light")|\(journal ? "journal-\(s.journalPalette.rawValue)" : "classic")"
    }

    static var background: Color { Color(hex: palette.background) }
    static var surface: Color { Color(hex: palette.surface) }
    static var surfaceHigh: Color { Color(hex: palette.elevated) }
    static var floating: Color { Color(hex: palette.floating) }
    /// The accent (champagne gold on the signature theme).
    static var gold: Color { Color(hex: accentHex) }
    /// Text and icons on the accent.
    static var onGold: Color { Color(hex: palette.onAccent(for: accentHex)) }
    /// The colour the glow takes from the theme in the Journal's "Your theme" (the palette's own accent), else nil.
    static var glowTheme: UInt32? { journalYours ? palette.accent : nil }
    static var text: Color { Color(hex: palette.text) }
    static var secondary: Color { Color(hex: palette.textSecondary) }
    static var divider: Color { Color(hex: palette.divider) }
    static var isDark: Bool { palette.dark }

    /// DM Serif Display, for hero titles and editorial moments (bundled, as on Android).
    static func display(_ size: CGFloat) -> Font {
        fontsReady ? .custom("DMSerifDisplay-Regular", size: size) : .system(size: size, weight: .bold, design: .serif)
    }
    /// Manrope, the interface face (bundled, as on Android).
    static func ui(_ size: CGFloat, _ weight: Font.Weight = .regular, relativeTo style: Font.TextStyle = .body) -> Font {
        fontsReady ? Font.custom("Manrope", size: size, relativeTo: style).weight(weight) : .system(size: size, weight: weight)
    }

    private static var fontsTried = false
    private(set) static var fontsReady = false
    /// Registers the bundled fonts once (works with or without UIAppFonts in Info.plist).
    static func registerFonts() {
        guard !fontsTried else { return }
        fontsTried = true
        for name in ["Manrope", "DMSerifDisplay-Regular"] {
            guard let url = Bundle.main.url(forResource: name, withExtension: "ttf") else { continue }
            CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
        }
        fontsReady = UIFont(name: "DMSerifDisplay-Regular", size: 12) != nil && UIFont.familyNames.contains("Manrope")
    }
}

/// Light taps where Android uses them (watchlist and favourite toggles).
enum Haptics {
    static func tap() {
        #if os(iOS)
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        #endif
    }
}

// ---------- Images ----------

/// Decoded pictures kept in memory; the HTTP cache keeps the bytes on disk.
final class ImageMemory {
    static let shared = ImageMemory()
    private let cache: NSCache<NSString, UIImage> = {
        let c = NSCache<NSString, UIImage>()
        c.countLimit = 400
        c.totalCostLimit = 120 * 1024 * 1024
        return c
    }()
    func get(_ k: String) -> UIImage? { cache.object(forKey: k as NSString) }
    func put(_ k: String, _ i: UIImage) { cache.setObject(i, forKey: k as NSString, cost: Int(i.size.width * i.size.height * i.scale * i.scale * 4)) }
}

/// Loads artwork like Android's Coil setup: sized for the screen, decoded small, and retried with backoff
/// (1.5 s, 3 s, 6 s, 12 s) up to `ImageUrls.maxRetries` times while it is on screen. A load belongs to the picture's place on
/// screen, not to redraws of the page, so a busy page can't cancel it.
enum ImageLoader {
    /// With a TMDB key: TMDB's poster or backdrop when Cinemeta's image server has none.
    static var tmdb: Tmdb?
    private static var alternatives: [String: String] = [:]

    enum Outcome { case image(UIImage), missing, failed }

    static func fetch(_ s: String, maxPixels: CGFloat) async -> Outcome {
        if let hit = ImageMemory.shared.get(s) { return .image(hit) }
        guard let u = URL(string: s) else { return .missing }
        if u.isFileURL {
            // Saved moment frames and the like: decoded small off the main thread, like pictures from the network.
            let small = await Task.detached(priority: .userInitiated) { () -> UIImage? in
                guard let d = try? Data(contentsOf: u) else { return nil }
                return ImageLoader.decode(d, maxPixels: maxPixels)
            }.value
            guard let img = small else { return .missing }
            ImageMemory.shared.put(s, img)
            return .image(img)
        }
        do {
            let r = try await HTTP.send(u, timeout: 30)
            if r.code == 404 || r.code == 410 { return .missing }
            guard (200...299).contains(r.code), !r.data.isEmpty else { return .failed }
            guard let img = decode(r.data, maxPixels: maxPixels) else { return .missing }
            ImageMemory.shared.put(s, img)
            return .image(img)
        } catch {
            return .failed
        }
    }

    /// Decodes straight to a small bitmap (much less memory and battery than full-size originals).
    static func decode(_ data: Data, maxPixels: CGFloat) -> UIImage? {
        guard let src = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        let opts: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: max(64, maxPixels),
        ]
        guard let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary), cg.width > 4, cg.height > 4 else { return nil }
        return UIImage(cgImage: cg)
    }

    /// TMDB's artwork for a Cinemeta address, asked once per address.
    @MainActor
    static func alternative(_ url: String) async -> String? {
        if let a = alternatives[url] { return a.isEmpty ? nil : a }
        guard let api = tmdb, api.isConnected, let (imdb, kind) = ImageUrls.metahub(url) else { return nil }
        let found = await api.artwork(imdb: imdb, kind: kind)
        alternatives[url] = found ?? ""
        return found
    }

    /// Loads `url` (then `alt`), retrying while the task lives. Nil when the picture doesn't exist anywhere.
    @MainActor
    static func load(_ url: String?, alt: String?, requestWidth: Int, maxPixels: CGFloat) async -> UIImage? {
        var candidates = [url, alt].compactMap { $0 }.map { ImageUrls.sized($0, requestWidth) ?? $0 }
        guard !candidates.isEmpty else { return nil }
        var attempt = 0
        var missingRounds = 0
        while !Task.isCancelled {
            var allMissing = true
            for c in candidates {
                switch await fetch(c, maxPixels: maxPixels) {
                case .image(let i): return i
                case .missing: continue
                case .failed: allMissing = false
                }
            }
            if allMissing {
                // The server says there is none: ask TMDB once, then stop (retrying won't make it appear).
                if missingRounds == 0, let first = url, let a = await alternative(first), !candidates.contains(a) {
                    candidates.append(a)
                    missingRounds = 1
                    continue
                }
                missingRounds += 1
                if missingRounds >= 2 { return nil }
            }
            // A few tries, then stop until the picture next appears (the placeholder with the name stays).
            if attempt >= ImageUrls.maxRetries { return nil }
            try? await Task.sleep(nanoseconds: UInt64(ImageUrls.backoffMs(attempt)) * 1_000_000)
            attempt += 1
        }
        return nil
    }
}

/// A remote picture with retry; shows `placeholder` until it arrives (and if it never does).
struct RemoteImage<Placeholder: View>: View {
    let url: String?
    var alt: String? = nil
    var contentMode: ContentMode = .fill
    var alignment: Alignment = .center
    var requestWidth: Int = 0
    var maxPixels: CGFloat = 900
    /// Keep the placeholder under the picture once it has loaded. Turn off for see-through pictures (title logos),
    /// where the placeholder would show through.
    var keepPlaceholder = true
    /// Title logos: drawn in this colour instead when the picture has too little contrast with the page (a dark logo
    /// on a dark page, a light one on a light page; Android's LogoContrast).
    var contrastInk: Color? = nil
    @ViewBuilder var placeholder: () -> Placeholder
    @State private var image: UIImage?
    @State private var loadedFor: String?
    @State private var tinted = false

    var body: some View {
        ZStack(alignment: alignment) {
            if keepPlaceholder || image == nil || loadedFor != key { placeholder() }
            if let img = image, loadedFor == key {
                if tinted, let ink = contrastInk {
                    Image(uiImage: img).renderingMode(.template).resizable().aspectRatio(contentMode: contentMode)
                        .foregroundStyle(ink)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: alignment)
                        .transition(.opacity)
                } else {
                    Image(uiImage: img).resizable().aspectRatio(contentMode: contentMode)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: alignment)
                        .transition(.opacity)
                }
            }
        }
        .task(id: key) {
            if let s = url.flatMap({ ImageUrls.sized($0, requestWidth) ?? $0 }), let hit = ImageMemory.shared.get(s) {
                tinted = needsTint(hit)
                image = hit; loadedFor = key; return
            }
            // A picture already saved on the phone appears at once; only a real download fades in.
            let saved = url.flatMap { ImageUrls.sized($0, requestWidth) ?? $0 }.flatMap(URL.init(string:))
                .map { HTTP.config.urlCache?.cachedResponse(for: URLRequest(url: $0)) != nil } ?? false
            guard let img = await ImageLoader.load(url, alt: alt, requestWidth: requestWidth, maxPixels: maxPixels) else { return }
            tinted = needsTint(img)
            if saved { image = img; loadedFor = key }
            else { withAnimation(.easeOut(duration: 0.28)) { image = img; loadedFor = key } }
        }
    }

    private var key: String { "\(url ?? "")|\(alt ?? "")" }

    private func needsTint(_ img: UIImage) -> Bool {
        guard contrastInk != nil, let l = img.visibleLuminance() else { return false }
        let bg = Theme.palette.background
        let page = LogoContrast.luminance(r: Double((bg >> 16) & 0xFF) / 255, g: Double((bg >> 8) & 0xFF) / 255, b: Double(bg & 0xFF) / 255)
        return LogoContrast.needsTint(logo: l, background: page)
    }
}

extension UIImage {
    /// Average luminance of the visible pixels, read from a copy 48 pixels wide (cheap; once per logo).
    func visibleLuminance() -> Double? {
        guard let cg = cgImage, size.width > 0 else { return nil }
        let w = 48, h = max(1, min(48, Int(48 * size.height / size.width)))
        var bytes = [UInt8](repeating: 0, count: w * h * 4)
        let drawn: Bool = bytes.withUnsafeMutableBytes { buf in
            guard let ctx = CGContext(data: buf.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                                      space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
            return true
        }
        return drawn ? LogoContrast.luminance(rgba: bytes) : nil
    }
}

/// A picture that always stays inside its box (it never widens the page), anchored where asked, with the title's
/// name on a soft per-title gradient underneath (a card is never blank). Tries `alt` when the first picture is
/// missing and keeps retrying while on screen.
struct Artwork: View {
    let url: String?
    var alt: String? = nil
    let fallback: String
    var contentMode: ContentMode = .fill
    var alignment: Alignment = .center
    var requestWidth: Int = 0
    var maxPixels: CGFloat = 900

    var body: some View {
        ArtworkPlaceholder(seed: fallback)
            .overlay(alignment: alignment) {
                RemoteImage(url: url, alt: alt, contentMode: contentMode, alignment: alignment, requestWidth: requestWidth, maxPixels: maxPixels) {
                    if fallback.isEmpty {
                        Color.clear
                    } else {
                        Text(fallback).font(.callout.weight(.medium)).foregroundStyle(Color.white.opacity(0.85))
                            .multilineTextAlignment(.center).lineLimit(3).padding(10)
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                    }
                }
            }
            .clipped()
    }
}

/// Deterministic per-title gradient (Android's five colour pairs).
struct ArtworkPlaceholder: View {
    let seed: String
    private static let pairs: [(UInt32, UInt32)] = [(0x2B2440, 0x15131F), (0x1F3038, 0x10181C), (0x3A2A22, 0x1A1310), (0x2C2F3F, 0x13141B), (0x33242E, 0x171015)]
    var body: some View {
        let n = seed.unicodeScalars.reduce(0) { ($0 &* 31 &+ Int($1.value)) & 0x7fffffff }
        let p = Self.pairs[n % Self.pairs.count]
        LinearGradient(colors: [Color(hex: p.0), Color(hex: p.1)], startPoint: .topLeading, endPoint: .bottomTrailing)
    }
}

/// Animated loading block (Android `Shimmer`).
struct Shimmer: View {
    var corner: CGFloat = 16
    @State private var on = false
    var body: some View {
        RoundedRectangle(cornerRadius: corner, style: .continuous)
            .fill(Theme.surfaceHigh.opacity(on ? 0.7 : 0.35))
            .onAppear { withAnimation(.easeInOut(duration: 0.9).repeatForever(autoreverses: true)) { on = true } }
    }
}

/// Subtle press feedback for cards (scale 0.96).
struct PressableStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.96 : 1)
            .animation(.easeOut(duration: 0.15), value: configuration.isPressed)
    }
}

/// Opens a title's page; titles only TMDB knows yet ("tmdb:movie:603") open through their IMDb id.
struct TitleLink<Label: View>: View {
    let title: Title
    @ViewBuilder var label: () -> Label
    var body: some View {
        if let ref = title.tmdbRef {
            NavigationLink(value: ref) { label() }.buttonStyle(PressableStyle())
        } else {
            NavigationLink(value: title) { label() }.buttonStyle(PressableStyle())
        }
    }
}

/// A round photo with a name under it, for cast and crew (as Android's `PeopleRow`): an 88 pt photo, no box around
/// it (owner), with the person's initials underneath, so a slow or missing photo still shows who it is.
struct PersonCard: View {
    let person: Person
    /// Crew jobs are shown in capitals in the accent colour; characters in quiet text.
    var crew = false
    var body: some View {
        VStack(spacing: 6) {
            ZStack {
                // No photo: a soft colour picked from the name with the initials, instead of a flat dark circle.
                Circle().fill(PersonCard.tint(person.name))
                Text(ImageUrls.initials(person.name)).font(.title3.weight(.semibold)).foregroundStyle(.white.opacity(0.92))
                if let p = person.photo {
                    // Tall portraits with the face in the upper third: keep the top in view so the whole face shows.
                    RemoteImage(url: p, alignment: .top, requestWidth: 185, maxPixels: 260) { Color.clear }
                }
            }
            .frame(width: 88, height: 88)
            .clipShape(Circle())
            Text(person.name).font(.caption.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(2).multilineTextAlignment(.center)
            if let r = person.role, !r.isEmpty {
                Text(crew ? r.uppercased() : r).font(.caption2.weight(crew ? .semibold : .regular))
                    .foregroundStyle(crew ? Theme.gold : Theme.secondary).lineLimit(1).multilineTextAlignment(.center)
            }
        }
        .frame(width: 100)
        .padding(.vertical, 6)
        .contentShape(Rectangle())
    }

    /// A soft gradient for a person without a photo, always the same for the same name (as on Android).
    static func tint(_ name: String) -> LinearGradient {
        let hues: [(UInt32, UInt32)] = [(0x6B5B95, 0x3E3560), (0x4F7C8A, 0x2B4752), (0x8A6A4F, 0x52392B),
                                        (0x5B7F5E, 0x334A36), (0x8A4F6E, 0x522B40), (0x4F5F8A, 0x2B3552)]
        // A stable hash (String.hashValue changes between launches).
        let h = name.unicodeScalars.reduce(UInt32(5381)) { ($0 &* 33) &+ $1.value }
        let (a, b) = hues[Int(h % UInt32(hues.count))]
        return LinearGradient(colors: [Color(hex: a), Color(hex: b)], startPoint: .topLeading, endPoint: .bottomTrailing)
    }
}

/// "2024 · ★ 7.8" in a quiet tone with an accent star.
struct MetaLine: View {
    let year: String?
    let rating: Double?
    var body: some View {
        if year != nil || rating != nil {
            HStack(spacing: 0) {
                if let y = year { Text(String(y.prefix(9))) }
                if year != nil && rating != nil { Text("  ·  ") }
                if let r = rating {
                    Image(systemName: "star.fill").font(.system(size: 9)).foregroundStyle(Theme.gold)
                    Text(String(format: " %.1f", r))
                }
            }
            .font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
        }
    }
}

struct PosterCard: View {
    let title: Title
    var width: CGFloat = 120

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Artwork(url: title.poster, alt: title.background, fallback: title.name, requestWidth: ImageUrls.poster, maxPixels: 520)
                .frame(width: width, height: width * 1.5)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .padding(.bottom, 6)
            Text(title.name).font(.subheadline.weight(.medium)).foregroundStyle(Theme.text).lineLimit(1)
            MetaLine(year: title.year, rating: title.rating)
        }
        .frame(width: width, alignment: .leading)
        #if os(iOS)
        .contentShape(.contextMenuPreview, RoundedRectangle(cornerRadius: 12, style: .continuous))
        .titleMenu(title)
        #endif
    }
}

struct SectionTitle: View {
    let text: String
    var subtitle: String? = nil
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(text).font(.title3.weight(.semibold)).foregroundStyle(Theme.text)
            if let s = subtitle { Text(s).font(.footnote).foregroundStyle(Theme.secondary) }
        }
        .padding(.horizontal, 20)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct PosterRow: View {
    let title: String
    let titles: [Title]
    var subtitle: String? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionTitle(text: title, subtitle: subtitle)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(titles) { t in TitleLink(title: t) { PosterCard(title: t) } }
                }
                .padding(.horizontal, 20)
            }
        }
    }
}

/// A shimmer header and six shimmer posters while Home loads.
struct PosterRowPlaceholder: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Shimmer(corner: 8).frame(width: 160, height: 20).padding(.horizontal, 20)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    ForEach(0..<6, id: \.self) { _ in
                        VStack(alignment: .leading, spacing: 8) {
                            Shimmer(corner: 12).frame(width: 120, height: 180)
                            Shimmer(corner: 6).frame(width: 84, height: 12)
                        }
                    }
                }
                .padding(.horizontal, 20)
            }
            .scrollDisabled(true)
        }
    }
}

struct Chip: View {
    let text: String
    var selected = false
    var body: some View {
        Text(text).font(.subheadline.weight(.medium))
            .padding(.horizontal, 14).padding(.vertical, 8)
            .background(selected ? Theme.gold : Theme.surfaceHigh, in: Capsule())
            .foregroundStyle(selected ? Theme.onGold : Theme.text)
            .animation(.easeOut(duration: 0.2), value: selected)
    }
}

/// A poster for a TMDB film or series.
struct RefPosterCard: View {
    let ref: TmdbRef
    var width: CGFloat = 108
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Artwork(url: ref.poster, fallback: ref.name, requestWidth: ImageUrls.poster, maxPixels: 520)
                .frame(width: width, height: width * 1.5)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            Text(ref.name).font(.footnote).foregroundStyle(Theme.text).lineLimit(1)
            Text([ref.year, ref.role].compactMap { $0 }.joined(separator: " · ")).font(.caption2).foregroundStyle(Theme.secondary).lineLimit(1)
        }
        .frame(width: width, alignment: .leading)
    }
}

/// A labelled row for menus in Settings and Discover.
struct MenuLabel: View {
    let title: String
    let value: String
    var body: some View {
        HStack(spacing: 6) {
            Text(title).foregroundStyle(Theme.secondary)
            Text(value).foregroundStyle(Theme.text).lineLimit(1)
            Image(systemName: "chevron.down").font(.caption2.weight(.bold)).foregroundStyle(Theme.secondary)
        }
        .font(.subheadline.weight(.medium))
        .padding(.horizontal, 14).padding(.vertical, 9)
        .background(Theme.surfaceHigh, in: Capsule())
    }
}

/// Quiet round button on artwork (Android `RoundIcon`): a 48 pt translucent circle; the icon crossfades.
struct RoundIcon: View {
    let systemImage: String
    var tint: Color? = nil
    var body: some View {
        Image(systemName: systemImage)
            .font(.system(size: 18, weight: .semibold))
            .foregroundStyle(tint ?? Theme.text)
            .contentTransition(.symbolEffect(.replace))
            .frame(width: 48, height: 48)
            .background(Theme.text.opacity(0.12), in: Circle())
            .contentShape(Circle())
    }
}

/// An icon in a ringed circle, a title, a message and an optional button (Android `EmptyState`).
struct EmptyState: View {
    let systemImage: String
    let title: String
    let message: String
    var actionLabel: String? = nil
    var action: (() -> Void)? = nil
    var body: some View {
        VStack(spacing: 0) {
            Image(systemName: systemImage).font(.system(size: 28)).foregroundStyle(Theme.gold)
                .frame(width: 72, height: 72)
                .background(Theme.surfaceHigh, in: Circle())
                .overlay(Circle().stroke(Theme.divider, lineWidth: 1))
            Text(title).font(.title3.weight(.semibold)).foregroundStyle(Theme.text).multilineTextAlignment(.center).padding(.top, 20)
            Text(message).font(.subheadline).foregroundStyle(Theme.secondary).multilineTextAlignment(.center).padding(.top, 6)
            if let l = actionLabel, let a = action {
                Button(action: a) {
                    Text(l).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                        .padding(.horizontal, 20).padding(.vertical, 10)
                        .overlay(Capsule().stroke(Theme.divider, lineWidth: 1))
                }
                .padding(.top, 20)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 40).padding(.vertical, 48)
    }
}

/// "Couldn't load this" with the reason and Try again (Android `ErrorState`).
struct ErrorState: View {
    let message: String
    let retry: () -> Void
    var body: some View {
        VStack(spacing: 4) {
            Text("Couldn’t load this").font(.headline).foregroundStyle(Theme.text)
            Text(message).font(.footnote).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
            Button(action: retry) {
                Text("Try again").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                    .padding(.horizontal, 22).padding(.vertical, 10)
                    .background(Theme.surfaceHigh, in: Capsule())
            }
            .padding(.top, 12)
        }
        .frame(maxWidth: .infinity)
        .padding(32)
    }
}

/// Continue Watching / Continue Series card (Android `ProgressPosterCard`): a poster the size of the other rows,
/// a corner tag, a thin progress line over a dark gradient and one line of detail underneath.
struct ProgressPosterCard: View {
    let poster: String?
    let name: String
    var tag: String? = nil
    var progress: Double? = nil
    var detail: String? = nil
    var starting = false
    var width: CGFloat = 120

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            ZStack {
                Artwork(url: poster, fallback: name, requestWidth: ImageUrls.poster, maxPixels: 520)
                if let t = tag {
                    Text(t).font(.caption.weight(.medium)).foregroundStyle(.white)
                        .padding(.horizontal, 7).padding(.vertical, 2)
                        .background(Color.black.opacity(0.55), in: Capsule())
                        .padding(7)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                }
                if let p = progress {
                    VStack(spacing: 0) {
                        Spacer(minLength: 0)
                        ZStack(alignment: .bottom) {
                            LinearGradient(colors: [.clear, .black.opacity(0.6)], startPoint: .top, endPoint: .bottom).frame(height: 30)
                            GeometryReader { g in
                                ZStack(alignment: .leading) {
                                    Capsule().fill(Color.white.opacity(0.28))
                                    Capsule().fill(Theme.gold).frame(width: g.size.width * min(1, max(0.02, p)))
                                }
                            }
                            .frame(height: 3)
                            .padding(.horizontal, 8).padding(.bottom, 8)
                        }
                    }
                }
                if starting {
                    Color.black.opacity(0.35)
                    ProgressView().tint(.white)
                }
            }
            .frame(width: width, height: width * 1.5)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            Text(name).font(.subheadline.weight(.medium)).foregroundStyle(Theme.text).lineLimit(1).padding(.top, 6)
            if let d = starting ? "Starting…" : detail { Text(d).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
        }
        .frame(width: width, alignment: .leading)
        .contentShape(Rectangle())
    }
}

/// Wide 16:9 card with the title over a gradient (Tonight's pick).
struct BackdropCard: View {
    let title: Title
    var label: String? = nil
    var body: some View {
        Color.clear
            .aspectRatio(16.0 / 9.0, contentMode: .fit)
            .overlay {
                ZStack(alignment: .bottomLeading) {
                    Artwork(url: title.background ?? title.poster, alt: title.poster, fallback: "", requestWidth: 780, maxPixels: 1200)
                    LinearGradient(stops: [.init(color: .clear, location: 0.35), .init(color: .black.opacity(0.88), location: 1)], startPoint: .top, endPoint: .bottom)
                    VStack(alignment: .leading, spacing: 4) {
                        if let l = label { Text(l.uppercased()).font(.caption.weight(.semibold)).kerning(1.4).foregroundStyle(Color(hex: 0xE6C27A)) }
                        Text(title.name).font(Theme.display(24)).foregroundStyle(.white).lineLimit(2)
                        if !meta.isEmpty { Text(meta).font(.caption).foregroundStyle(.white.opacity(0.75)) }
                    }
                    .padding(18)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
            .contentShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
    }

    private var meta: String {
        [title.year, title.genres.prefix(2).joined(separator: " · "), title.rating.map { String(format: "★ %.1f", $0) }]
            .compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: "  ·  ")
    }
}

/// Two colours from a piece of artwork for the coloured page wash: its strongest hue and a second one (Core's
/// Glow.pick, Android 2.13.18), as 0xRRGGBB. Read from a 24 x 24 copy of the picture.
struct ArtworkGlow: Equatable {
    var top: UInt32
    var bottom: UInt32
}

@MainActor
enum ArtworkTint {
    private static var memo: [String: ArtworkGlow] = [:]

    static func glow(_ url: String?) async -> ArtworkGlow? {
        guard let s = url else { return nil }
        if let m = memo[s] { return m }
        let sized = ImageUrls.sized(s, 342) ?? s
        guard case .image(let img) = await ImageLoader.fetch(sized, maxPixels: 600), let cg = img.cgImage else { return nil }
        let n = Glow.sample
        var px = [UInt8](repeating: 0, count: n * n * 4)
        let drawn: Bool = px.withUnsafeMutableBytes { buf in
            guard let ctx = CGContext(data: buf.baseAddress, width: n, height: n, bitsPerComponent: 8, bytesPerRow: n * 4,
                                      space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            ctx.interpolationQuality = .medium
            ctx.draw(cg, in: CGRect(x: 0, y: 0, width: n, height: n))
            return true
        }
        // Row 0 of the buffer is the top of the picture; the colours are voted by hue, not averaged.
        guard drawn, let picked = Glow.pick(rgba: px, width: n, height: n) else { return nil }
        let glow = ArtworkGlow(top: picked.top, bottom: picked.bottom)
        if memo.count > 64 { memo.removeAll() }
        memo[s] = glow
        return glow
    }
}

private struct GlowLeanKey: EnvironmentKey { static let defaultValue = false }

extension EnvironmentValues {
    /// True on a page drawn over an artwork glow (iPhone and iPad): its quieter words lean toward the main text.
    var glowLean: Bool {
        get { self[GlowLeanKey.self] }
        set { self[GlowLeanKey.self] = newValue }
    }
}

/// The page's quieter words over a glow (Android `GlowInk`, 2.13.18): the second text colour and the brass words lean
/// 35% of the way to the main text colour, so they keep reading as the colours behind them brighten. Without a glow
/// (`glowLean` false, every page but the four with a glow) they are the theme's own colours. Brass buttons (fills)
/// keep their colour: only words use this.
struct GlowInkStyle: ShapeStyle {
    enum Kind { case secondary, brass }
    let kind: Kind

    /// The second text colour (Theme.secondary), leaned over a glow.
    static let quiet = GlowInkStyle(kind: .secondary)
    /// Brass words: kickers and links (Theme.gold), leaned over a glow.
    static let brassInk = GlowInkStyle(kind: .brass)

    func resolve(in environment: EnvironmentValues) -> Color {
        let p = Theme.palette
        let own = kind == .secondary ? p.textSecondary : Theme.accentHex
        return Color(hex: environment.glowLean ? Glow.ink(own, text: p.text) : own)
    }
}

extension View {
    /// Sets `scrolling` while the page is being scrolled or still gliding, so the glow holds still meanwhile (as
    /// Android's). Needs iOS 18; on iOS 17 the glow keeps drifting (at 10 fps) while the page scrolls.
    @ViewBuilder func glowScrollWatch(_ scrolling: Binding<Bool>) -> some View {
        if #available(iOS 18.0, tvOS 18.0, *) {
            self.onScrollPhaseChange { _, phase in
                if scrolling.wrappedValue != phase.isScrolling { scrolling.wrappedValue = phase.isScrolling }
            }
        } else {
            self
        }
    }
}

/// The page background in the artwork's colours (Android `AmbientGlow`, 2.13.18): a gradient from its strongest
/// colour at the top to its second one lower down, and two clear pools of them (one at the top left under the
/// picture, one at the right edge halfway down) drifting slowly across and down, each on its own cycle. Dark pages
/// get deep, rich shades; light pages clear, light ones. Core's guard turns the glow down (steps of 0.05) until the
/// main text and the second text read at 4.5:1 on its brightest spots. The colours ease over 0.9 s when the artwork
/// changes. `editorial`: the Cinema Journal (a clearer tint on paper, and "Your theme" mixed in).
///
/// Battery: the drift is so slow that 10 redraws a second look the same as 60 or 120, so the timeline asks for at
/// most 10. It holds still while `moving` is false or the page scrolls (iOS 18), when the app isn't active, after
/// two minutes on the page, and with Reduce Motion (then the pools rest in one place). Always still on Apple TV.
struct AmbientGlow: View {
    let glow: ArtworkGlow?
    var editorial = false
    var moving = true
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    /// The paint the colours ease from and to, and when the last change began.
    @State private var from: Glow.Paint?
    @State private var to: Glow.Paint?
    @State private var changedAt = Date.distantPast
    @State private var easing = false
    /// Seconds of drift so far (while paused), and when the drift last started again.
    @State private var base = Glow.clockStart
    @State private var resumedAt: Date?

    private static let easeSeconds = 0.9

    #if os(tvOS)
    private let tv = true
    #else
    private let tv = false
    #endif

    private var still: Bool { tv || reduceMotion }
    private var drifting: Bool {
        !still && moving && scenePhase == .active && glow != nil && base < Glow.clockRest
    }
    /// What the target paint depends on: the cover, the look and the page kind.
    private var key: String { "\(glow?.top ?? 0)|\(glow?.bottom ?? 0)|\(Theme.key)|\(editorial)" }

    var body: some View {
        GeometryReader { g in
            TimelineView(.animation(minimumInterval: 0.1, paused: !(drifting || easing))) { ctx in
                layers(g.size, paint(at: ctx.date), Glow.Drift.at(clock(at: ctx.date), still: still))
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .onChange(of: key, initial: true) { _, _ in repaint() }
        .onChange(of: drifting, initial: true) { _, on in if on { resumedAt = Date() } else { pause() } }
        // Two minutes of drift on one page, then it comes to rest.
        .task(id: drifting) {
            guard drifting else { return }
            let left = max(0, Glow.clockRest - base)
            try? await Task.sleep(nanoseconds: UInt64(left * 1_000_000_000))
            guard !Task.isCancelled else { return }
            pause()
            base = Glow.clockRest
        }
        .task(id: changedAt) {
            guard easing else { return }
            try? await Task.sleep(nanoseconds: UInt64((Self.easeSeconds + 0.05) * 1_000_000_000))
            if !Task.isCancelled { easing = false }
        }
    }

    /// The page's paint for this cover and look: Core's shades and guard. The words it protects are the main text
    /// and the second text as the page shows them (leaned on iPhone and iPad; Apple TV's words don't lean, so its
    /// glow is turned down a little more).
    private func target() -> Glow.Paint {
        let p = Theme.palette
        let second = tv ? p.textSecondary : Glow.ink(p.textSecondary, text: p.text)
        return Glow.Paint.of(bg: p.background, glow: glow?.hexes, dark: p.dark, editorial: editorial,
                             themeColour: editorial ? Theme.glowTheme : nil, inks: [p.text, second])
    }

    private func repaint() {
        let next = target()
        guard !tv, let shown = to else {
            from = next; to = next; easing = false
            return
        }
        let now = Date()
        from = paint(at: now, current: shown)
        to = next
        changedAt = now
        easing = true
    }

    private func paint(at date: Date, current: Glow.Paint? = nil) -> Glow.Paint {
        guard let target = current ?? to else {
            let bg = Theme.palette.background
            return Glow.Paint(top: bg, bottom: bg, sTop: 0, sBottom: 0)
        }
        guard easing, let start = from else { return target }
        let t = min(1, max(0, date.timeIntervalSince(changedAt) / Self.easeSeconds))
        return start.toward(target, t * t * (3 - 2 * t))
    }

    private func clock(at date: Date) -> Double {
        min(Glow.clockRest, base + (resumedAt.map { max(0, date.timeIntervalSince($0)) } ?? 0))
    }

    private func pause() {
        if let r = resumedAt { base = min(Glow.clockRest, base + Date().timeIntervalSince(r)) }
        resumedAt = nil
    }

    @ViewBuilder private func layers(_ size: CGSize, _ p: Glow.Paint, _ d: Glow.Drift) -> some View {
        let l = Glow.Layout.of(dark: Theme.isDark, editorial: editorial)
        let w = Double(max(1, size.width)), full = Double(max(1, size.height))
        let h = min(full, w * 2.4)
        let top = Color(hex: p.top), bottom = Color(hex: p.bottom)
        let a = d.a, b = d.b
        ZStack {
            if l.gradTop > 0 || l.gradMid > 0 {
                LinearGradient(stops: [.init(color: top.opacity(l.gradTop * p.sTop), location: 0),
                                       .init(color: bottom.opacity(l.gradMid * p.sBottom), location: 0.5),
                                       .init(color: bottom.opacity(l.gradEnd * p.sBottom), location: 1)],
                               startPoint: .top, endPoint: .bottom)
            }
            pool(top, l.poolA * p.sTop, UnitPoint(x: a.x, y: a.y * h / full), w * d.ra * l.radius)
            pool(bottom, l.poolB * p.sBottom, UnitPoint(x: b.x, y: b.y * h / full), w * d.rb * l.radius)
        }
    }

    /// A clear pool: full colour in the middle, fading softly to nothing at its edge.
    private func pool(_ c: Color, _ alpha: Double, _ centre: UnitPoint, _ r: Double) -> some View {
        RadialGradient(stops: [.init(color: c.opacity(alpha), location: 0), .init(color: c.opacity(alpha * 0.75), location: 0.35),
                               .init(color: c.opacity(alpha * 0.3), location: 0.7), .init(color: c.opacity(0), location: 1)],
                       center: centre, startRadius: 0, endRadius: CGFloat(r))
    }
}

extension View {
    /// Pages whose artwork runs to the top edge (title and person pages): no system top bar (it drew a dark band
    /// above the picture), and a round back button floating over the page instead. Swiping back from the edge
    /// still works (see the navigation controller extension below).
    /// `shown` false fades it out (0.15 s) and back in (0.22 s): a title page's silent trailer takes its place.
    func floatingBackButton(shown: Bool = true) -> some View { modifier(FloatingBackButton(shown: shown)) }
}

struct FloatingBackButton: ViewModifier {
    var shown = true
    @Environment(\.dismiss) private var dismiss

    func body(content: Content) -> some View {
        content
            .toolbar(.hidden, for: .navigationBar)
            .overlay(alignment: .topLeading) {
                Button { dismiss() } label: {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 44, height: 44)
                        .background(.ultraThinMaterial, in: Circle())
                        .overlay(Circle().strokeBorder(Color.white.opacity(0.18), lineWidth: 1))
                        .environment(\.colorScheme, .dark)
                }
                .buttonStyle(.plain)
                .padding(.leading, 16)
                .padding(.top, 6)
                .accessibilityLabel("Back")
                .opacity(shown ? 1 : 0)
                .allowsHitTesting(shown)
                .accessibilityHidden(!shown)
                .animation(.easeOut(duration: shown ? 0.22 : 0.15), value: shown)
            }
    }
}

/// With the system top bar hidden, iOS turns off the swipe-from-the-edge back gesture; this keeps it working
/// whenever there is a page to go back to.
#if os(iOS)
extension UINavigationController: @retroactive UIGestureRecognizerDelegate {
    override open func viewDidLoad() {
        super.viewDidLoad()
        interactivePopGestureRecognizer?.delegate = self
    }

    public func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        viewControllers.count > 1
    }
}
#endif

extension View {
    /// iOS 26 darkens/blurs the top of a scroll view under a top tab bar (iPad). Home's banner runs under the bar,
    /// so that effect showed as a dark strip above the picture; it is turned off there.
    @ViewBuilder func noTopScrollEdgeEffect() -> some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, tvOS 26.0, *) { self.scrollEdgeEffectHidden(true, for: .top) } else { self }
        #else
        self
        #endif
    }
}
