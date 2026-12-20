import SwiftUI

/// The Cinema Journal's four parts of Collection (Android `CollectionTab`): Library · Watching · Passport · Sources.
enum CollectionTab: String, CaseIterable, Identifiable {
    case library = "Library", watching = "Watching", passport = "Passport", sources = "Sources"
    var id: String { rawValue }
}

/// The Journal's Collection section (iPhone): the Library and the Watch page as one place, with four small-capital
/// tabs on top. Library: the shelves without the passport card; Watching: Continue Watching and Recently Played;
/// Passport: the cinema passport itself (no back arrow); Sources: Open a video, Play a link, your servers and Playlists.
/// Android: navigation/DipashNav.kt `CollectionFrame`, navigation/JournalNav.kt `JournalCollectionTabs`.
struct CollectionView: View {
    @State private var tab: CollectionTab = .library

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                CollectionTabs(current: $tab)
                part
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Collection")
            .toolbar(.hidden, for: .navigationBar)
            .titleDestinations()
            .watchDestinations()
        }
    }

    @ViewBuilder private var part: some View {
        switch tab {
        case .library: LibraryContent(showPassport: false)
        case .watching: WatchContent(section: .played)
        case .passport: PassportView(inline: true)
        case .sources: WatchContent(section: .sources)
        }
    }
}

/// Collection's four parts as small-capital words with a short brass line under the one shown; one line on a phone.
struct CollectionTabs: View {
    @Binding var current: CollectionTab

    var body: some View {
        HStack(spacing: 18) {
            ForEach(CollectionTab.allCases) { t in word(t) }
            Spacer(minLength: 0)
        }
        .padding(.leading, 20).padding(.trailing, 12).padding(.top, 14)
    }

    private func word(_ t: CollectionTab) -> some View {
        let on = t == current
        return Button {
            if !on { Haptics.tap(); current = t }
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                Text(t.rawValue.uppercased())
                    .font(Theme.ui(11, on ? .bold : .semibold, relativeTo: .caption)).tracking(1.4)
                    .foregroundStyle(on ? Theme.text : Theme.secondary.opacity(0.7))
                    .lineLimit(1).fixedSize()
                Rectangle().fill(on ? Theme.gold : Color.clear).frame(width: 18, height: 1.5)
            }
            .padding(.vertical, 6)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(t.rawValue)
        .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
    }
}
