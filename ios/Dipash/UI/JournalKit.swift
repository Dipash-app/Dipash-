import SwiftUI

/*
 * Small pieces shared by the Cinema Journal screens (Settings → Appearance; iPhone only, as Android phones):
 * the brass small-caps kicker, the square-cornered buttons, a section heading, a title's one-line meta, the
 * "more" links and the picture fade. Android: core/design/components/JournalParts.kt.
 */

/// Side margin of the journal pages (Android `JournalEdge`, 22 dp).
let JournalEdge: CGFloat = 22

extension Theme {
    /// Muted wine, for highlights (Android `mutedAccent`).
    static var wine: Color {
        switch palette {
        case .journalNoir: return Color(hex: 0x7A2E36)
        default: return Color(hex: 0x8A4F55)
        }
    }
    /// Sage, for success.
    static var sage: Color { Color(hex: palette.dark ? 0x8FA98A : 0x5C7A55) }
    /// The small-capitals kicker face: 11 pt, semibold, wide spacing (use with `.tracking(1.6)` and uppercased text).
    static var kicker: Font { ui(11, .semibold, relativeTo: .caption) }
}

/// Small capitals with wide spacing, for kickers ("THE FEATURE PRESENTATION") and meta lines.
struct JournalKicker: View {
    let text: String
    var color: Color = Theme.gold
    var weight: Font.Weight = .semibold
    init(_ text: String, color: Color = Theme.gold, weight: Font.Weight = .semibold) {
        self.text = text; self.color = color; self.weight = weight
    }
    var body: some View {
        Text(text.uppercased())
            .font(Theme.ui(11, weight, relativeTo: .caption))
            .tracking(1.6)
            .foregroundStyle(color)
    }
}

/// A flat button with barely rounded corners: brass when filled, a faint wash otherwise.
struct JournalButton: View {
    let text: String
    var filled = true
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(text.uppercased())
                .font(Theme.ui(11, .bold, relativeTo: .caption)).tracking(1.6)
                .foregroundStyle(filled ? Theme.onGold : Theme.text)
                .padding(.horizontal, 16).padding(.vertical, 12)
                .background(filled ? Theme.gold : Theme.text.opacity(0.06), in: RoundedRectangle(cornerRadius: 2))
                .contentShape(RoundedRectangle(cornerRadius: 2))
        }
        .buttonStyle(PressableStyle())
    }
}

/// A section's heading: a thin rule, a small brass kicker, a serif line and an optional plain line under it.
struct JournalHeading: View {
    let kicker: String
    let title: String
    var sub: String? = nil
    var edge: CGFloat = JournalEdge
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Rectangle().fill(Theme.divider).frame(height: 0.5).padding(.bottom, 14)
            JournalKicker(kicker)
            Text(title).font(Theme.display(24)).foregroundStyle(Theme.text).padding(.top, 6)
                .fixedSize(horizontal: false, vertical: true)
            if let s = sub {
                Text(s).font(Theme.ui(14)).foregroundStyle(Theme.secondary).padding(.top, 4)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, edge)
        .padding(.bottom, 14)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }
}

/// "2019 · DRAMA · CRIME · SERIES": the year, two genres, and whether it's a series.
func journalMeta(_ t: Title) -> String? {
    let parts = [t.year.map { String($0.prefix(4)) }, t.genres.prefix(2).joined(separator: " · "), t.type == .series ? "SERIES" : nil]
        .compactMap { $0 }.filter { !$0.isEmpty }
    let s = parts.joined(separator: " · ").uppercased()
    return s.isEmpty ? nil : s
}

/// A "more" link in the journal: warm brass words and a small arrow, no fill and no outline, so it never reads as a
/// button. → goes to another page; ↓ / ↑ open and close text in place.
struct JournalLink: View {
    let text: String
    var arrow: String = "→"
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                Text(text)
                Text(arrow)
            }
            .font(Theme.ui(14, .medium, relativeTo: .subheadline)).tracking(0.3)
            .foregroundStyle(Theme.gold)
            .padding(.vertical, 6)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// Text that shows its first `lines` lines and opens in place ("Show complete synopsis ↓", then "Show less ↑").
/// The link appears only when the text really is cut off.
struct JournalExpandableText: View {
    let text: String
    var lines: Int = 4
    var font: Font = Theme.ui(15)
    var color: Color = Theme.secondary
    var more: String = "Show complete synopsis"
    @State private var open = false
    @State private var fullHeight: CGFloat = 0
    @State private var cutHeight: CGFloat = 0

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(text).font(font).foregroundStyle(color)
                .lineLimit(open ? nil : lines)
                .fixedSize(horizontal: false, vertical: true)
                .background(GeometryReader { g in Color.clear.onAppear { cutHeight = g.size.height }.onChange(of: g.size.height) { _, h in if !open { cutHeight = h } } })
                // The whole text, measured invisibly, tells whether the shown part is cut off.
                .background(alignment: .topLeading) {
                    Text(text).font(font).fixedSize(horizontal: false, vertical: true).hidden()
                        .background(GeometryReader { g in Color.clear.onAppear { fullHeight = g.size.height }.onChange(of: g.size.height) { _, h in fullHeight = h } })
                }
            if open || fullHeight > cutHeight + 1 {
                JournalLink(text: open ? "Show less" : more, arrow: open ? "↑" : "↓") {
                    withAnimation(.easeInOut(duration: 0.25)) { open.toggle() }
                }
            }
        }
    }
}

extension View {
    /// Fades a picture itself out toward its bottom (an alpha mask, not a colour laid over it), so whatever is behind
    /// the page, such as the artwork glow, shows through with no seam. `stops` are (position, opacity) pairs.
    func fadeToBottom(_ stops: [(CGFloat, Double)]) -> some View {
        mask(LinearGradient(stops: stops.map { Gradient.Stop(color: Color.black.opacity($0.1), location: $0.0) }, startPoint: .top, endPoint: .bottom))
    }
}

/// The Journal's four sections, as spaced small-capital words with a thin brass rule over the one you're in
/// (Android: Journal, Discover, Collection, Settings).
struct JournalSectionBar: View {
    @Binding var selected: Int
    static let sections = ["Journal", "Discover", "Collection", "Settings"]

    var body: some View {
        VStack(spacing: 0) {
            Rectangle().fill(Theme.divider).frame(height: 0.5)
            HStack(spacing: 0) {
                ForEach(Array(Self.sections.enumerated()), id: \.offset) { i, name in
                    Button {
                        if selected != i { Haptics.tap() }
                        selected = i
                    } label: {
                        VStack(spacing: 10) {
                            Rectangle().fill(selected == i ? Theme.gold : Color.clear).frame(width: 28, height: 1.5)
                            Text(name.uppercased())
                                .font(Theme.ui(11, selected == i ? .bold : .semibold, relativeTo: .caption)).tracking(1.6)
                                .foregroundStyle(selected == i ? Theme.text : Theme.secondary)
                                .lineLimit(1).minimumScaleFactor(0.8)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.bottom, 8)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(name)
                    .accessibilityAddTraits(selected == i ? [.isButton, .isSelected] : .isButton)
                }
            }
        }
        .background(Theme.background.ignoresSafeArea(edges: .bottom))
    }
}
