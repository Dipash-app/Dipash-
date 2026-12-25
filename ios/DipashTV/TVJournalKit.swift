import SwiftUI

/*
 * Cinema Journal on Apple TV (TV Settings → Appearance → Cinema Journal design): the small pieces every TV Journal
 * screen shares, at sizes read from the sofa. Brass small capitals, the serif display face, flat square-cornered
 * buttons that turn white under focus, blocks that take focus as a whole with a brass edge, section headings and the
 * page's still tint. Android TV: feature/tv/TvJournalHome.kt (JButton, JBlock, Heading) and TvJournalMore.kt.
 * Off, every TV screen keeps its classic look; each checks Theme.journal.
 */

/// Sizes for the TV Journal.
enum TVJ {
    /// The page's side margin (the classic TV screens use the same).
    static let edge: CGFloat = 80
    static let kickerSize: CGFloat = 20
    static let kickerTracking: CGFloat = 2.6
    /// Space between Home's blocks.
    static let gap: CGFloat = 70

    /// "2019 · DRAMA · CRIME · SERIES": the year, two genres and whether it's a series.
    static func meta(_ t: Title) -> String? {
        let parts = [t.year.map { String($0.prefix(4)) }, t.genres.prefix(2).joined(separator: " · "), t.type == .series ? "SERIES" : nil]
            .compactMap { $0 }.filter { !$0.isEmpty }
        let s = parts.joined(separator: " · ").uppercased()
        return s.isEmpty ? nil : s
    }

    static func kicker(series: Bool) -> String { series ? "THE FEATURE SERIES" : "THE FEATURE PRESENTATION" }
}

/// Small capitals with wide spacing, in brass unless told otherwise.
struct TVJKicker: View {
    let text: String
    var color: Color = Theme.gold
    var size: CGFloat = TVJ.kickerSize
    init(_ text: String, color: Color = Theme.gold, size: CGFloat = TVJ.kickerSize) {
        self.text = text; self.color = color; self.size = size
    }
    var body: some View {
        Text(text.uppercased())
            .font(Theme.ui(size, .semibold, relativeTo: .caption))
            .tracking(TVJ.kickerTracking * size / TVJ.kickerSize)
            .foregroundStyle(color)
    }
}

/// A flat Journal button for the remote: brass when filled, a faint wash when plain, brass words for a link; white
/// with black words under focus (Android TV `JButton`).
struct TVJButtonStyle: ButtonStyle {
    enum Kind { case filled, plain, link }
    var kind: Kind = .plain

    func makeBody(configuration: ButtonStyleConfiguration) -> some View {
        TVJButtonFace(configuration: configuration, kind: kind)
    }
}

private struct TVJButtonFace: View {
    let configuration: ButtonStyleConfiguration
    let kind: TVJButtonStyle.Kind
    @Environment(\.isFocused) private var focused

    private var fill: Color {
        switch kind {
        case .filled: return Theme.gold
        case .plain: return Theme.text.opacity(0.08)
        case .link: return .clear
        }
    }
    private var ink: Color {
        switch kind {
        case .filled: return Theme.onGold
        case .plain: return Theme.text
        case .link: return Theme.gold
        }
    }

    var body: some View {
        configuration.label
            .font(Theme.ui(22, .bold, relativeTo: .headline))
            .tracking(2.2)
            .lineLimit(1)
            .foregroundStyle(focused ? Color.black : ink)
            .padding(.horizontal, 30).padding(.vertical, 18)
            .background(focused ? Color.white : fill, in: RoundedRectangle(cornerRadius: 4, style: .continuous))
            .scaleEffect(focused ? (configuration.isPressed ? 1.0 : 1.05) : 1)
            .shadow(color: .black.opacity(focused ? 0.35 : 0), radius: 14, y: 8)
            .animation(.easeOut(duration: 0.15), value: focused)
    }
}

/// A block the remote rests on as a whole: a brass edge and a faint wash when focused; OK opens what it shows
/// (Android TV `JBlock`).
struct TVJBlockStyle: ButtonStyle {
    var corner: CGFloat = 6
    func makeBody(configuration: ButtonStyleConfiguration) -> some View {
        TVJBlockFace(configuration: configuration, corner: corner)
    }
}

private struct TVJBlockFace: View {
    let configuration: ButtonStyleConfiguration
    let corner: CGFloat
    @Environment(\.isFocused) private var focused

    var body: some View {
        configuration.label
            .foregroundStyle(Theme.text)
            .background(focused ? Theme.text.opacity(0.07) : Color.clear, in: RoundedRectangle(cornerRadius: corner, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: corner, style: .continuous).strokeBorder(focused ? Theme.gold : Color.clear, lineWidth: 3))
            .opacity(configuration.isPressed ? 0.85 : 1)
    }
}

/// A Journal poster card: the picture lifts under focus (the system card look), with the name under it.
struct TVJPoster: View {
    let title: Title
    var width: CGFloat = 220
    var line: String? = nil
    var lineColor: Color = Theme.gold

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            NavigationLink(value: title) {
                Artwork(url: title.poster, alt: title.background, fallback: title.name, requestWidth: ImageUrls.poster, maxPixels: 600)
                    .frame(width: width, height: width * 1.5)
            }
            .buttonStyle(.card)
            .accessibilityLabel(title.name)
            Text(title.name).font(Theme.ui(22, .semibold)).foregroundStyle(Theme.text).lineLimit(1)
            if let l = line { Text(l.uppercased()).font(Theme.ui(16, .semibold)).tracking(1.4).foregroundStyle(lineColor).lineLimit(2) }
        }
        .frame(width: width, alignment: .leading)
    }
}

/// A section's heading: a thin rule, a brass kicker, a serif line and an optional plain line under it.
struct TVJHeading: View {
    let kicker: String
    let title: String
    var sub: String? = nil
    var edge: CGFloat = TVJ.edge

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Rectangle().fill(Theme.divider).frame(height: 1).padding(.bottom, 20)
            TVJKicker(kicker)
            Text(title).font(Theme.display(46)).foregroundStyle(Theme.text).lineLimit(1).padding(.top, 8)
            if let s = sub {
                Text(s).font(Theme.ui(24)).foregroundStyle(Theme.secondary).lineLimit(2).padding(.top, 6)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, edge)
        .padding(.bottom, 8)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }
}

/// A screen's heading in the Journal: a brass kicker over the name in the display face.
struct TVJPaneHeading: View {
    let kicker: String
    let title: String
    var sub: String? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            TVJKicker(kicker)
            Text(title).font(Theme.display(64)).foregroundStyle(Theme.text).lineLimit(2)
            if let s = sub { Text(s).font(Theme.ui(24)).foregroundStyle(Theme.secondary).lineLimit(2) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }
}

/// A row's heading on a TV screen: with the Journal on, its words in brass small capitals (and a plain line under
/// them); off, the classic bold line.
struct TVSectionHeading: View {
    let text: String
    var sub: String? = nil

    var body: some View {
        if Theme.journal {
            VStack(alignment: .leading, spacing: 6) {
                TVJKicker(text, size: 22)
                if let s = sub { Text(s).font(Theme.ui(22)).foregroundStyle(Theme.secondary).lineLimit(1) }
            }
            .padding(.horizontal, TVJ.edge)
        } else {
            VStack(alignment: .leading, spacing: 4) {
                Text(text).font(Theme.ui(34, .semibold)).foregroundStyle(Theme.text)
                if let s = sub { Text(s).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
            }
            .padding(.horizontal, TVJ.edge)
        }
    }
}

/// A heading and a horizontal row of cards in the Journal; the row is its own focus section.
struct TVJRow<Content: View>: View {
    let kicker: String
    let title: String
    var sub: String? = nil
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            TVJHeading(kicker: kicker, title: title, sub: sub)
            ScrollView(.horizontal) {
                LazyHStack(alignment: .top, spacing: 40) { content }
                    .padding(.horizontal, TVJ.edge)
                    .padding(.vertical, 24)
            }
            .scrollClipDisabled()
        }
        .focusSection()
    }
}

/// Text and pictures the remote can stop on while reading (tvOS scrolls only by moving focus): a quiet brass line
/// at the left edge when focused, and no button look or action.
struct TVJReadingStop: ViewModifier {
    @FocusState private var focused: Bool
    func body(content: Content) -> some View {
        content
            .padding(.leading, 22)
            .overlay(alignment: .leading) {
                Rectangle().fill(focused ? Theme.gold : Color.clear).frame(width: 3)
            }
            .focusable()
            .focused($focused)
    }
}

extension View {
    func tvjReadingStop() -> some View { modifier(TVJReadingStop()) }
}

/// The page's tint from a picture's colours: painted once and never moving (no glow animation on TV).
struct TVJStillTint: View {
    let glow: ArtworkGlow?

    var body: some View {
        GeometryReader { g in
            ZStack {
                if let c = glow {
                    if Theme.isDark { dark(c, g.size) } else { light(c, g.size) }
                }
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    @ViewBuilder private func dark(_ c: ArtworkGlow, _ size: CGSize) -> some View {
        let wash = Glow.washTargets(bg: Theme.palette.background, glow: c.hexes, dark: true, editorial: true, themeColour: Theme.glowTheme)
        let top = Color(hex: wash.top)
        let bottom = Color(hex: wash.bottom)
        LinearGradient(stops: [.init(color: top, location: 0), .init(color: top.opacity(0.8), location: 0.4),
                               .init(color: bottom.opacity(0.6), location: 1)],
                       startPoint: .top, endPoint: .bottom)
        RadialGradient(colors: [c.top.shade(sat: 0.4...0.75, bri: 0.5...0.65).opacity(0.25), .clear],
                       center: UnitPoint(x: 0.7, y: 0.18), startRadius: 0, endRadius: size.width * 0.7)
    }

    @ViewBuilder private func light(_ c: ArtworkGlow, _ size: CGSize) -> some View {
        RadialGradient(colors: [Color(uiColor: c.top).opacity(0.22), .clear], center: UnitPoint(x: 0.3, y: 0.1), startRadius: 0, endRadius: size.width * 0.9)
        RadialGradient(colors: [Color(uiColor: c.bottom).opacity(0.16), .clear], center: UnitPoint(x: 0.85, y: 0.5), startRadius: 0, endRadius: size.width * 0.8)
    }
}

/// Long text to read in full with the remote (Full story): a kicker, the heading in the display face, then each
/// paragraph as a reading stop so the page scrolls. Back closes it.
struct TVJReader: View {
    let kicker: String
    let title: String
    let text: String
    var credit: String? = nil

    private var paragraphs: [String] {
        text.components(separatedBy: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
    }

    var body: some View {
        ZStack {
            Theme.background.ignoresSafeArea()
            ScrollView(.vertical) {
                VStack(alignment: .leading, spacing: 26) {
                    TVJKicker(kicker)
                    Text(title).font(Theme.display(60)).foregroundStyle(Theme.text).padding(.bottom, 10)
                    ForEach(Array(paragraphs.enumerated()), id: \.offset) { i, p in
                        Text(p)
                            .font(i == 0 ? Theme.display(34) : Theme.ui(28))
                            .foregroundStyle(Theme.text.opacity(i == 0 ? 1 : 0.88))
                            .lineSpacing(6)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.vertical, 8)
                            .tvjReadingStop()
                    }
                    if let c = credit {
                        Text(c).font(Theme.ui(20)).foregroundStyle(Theme.secondary).padding(.top, 10)
                    }
                }
                .frame(maxWidth: 1300, alignment: .leading)
                .padding(.horizontal, 120).padding(.vertical, 80)
                .frame(maxWidth: .infinity)
            }
        }
    }
}

/// What the reader shows (an Identifiable value for `.fullScreenCover(item:)`).
struct TVJReading: Identifiable, Hashable {
    var kicker: String
    var title: String
    var text: String
    var credit: String? = nil
    var id: String { kicker + "|" + title }
}

/// The text's first sentence (the pull quote) and the rest, as the Journal sets a story's opening.
func tvjSplit(_ s: String) -> (quote: String, rest: String) { JournalText.split(s) }
