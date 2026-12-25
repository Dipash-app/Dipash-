import SwiftUI

/*
 * Cinema Journal Discover (iPhone and iPad; only while Theme.journal is on): "DISCOVER / Find your next obsession." over the
 * search field, the six moods as numbered lines, the list name in serif, the results as a gallery of mixed sizes, and
 * search results as an editorial list. Same lists, filters, paging and menus as the classic page.
 * Android: feature/discover/Discover.kt (JournalDiscoverHeader, JournalMoods, JournalTile, JournalResultList).
 * iPad (`journalWide`): the heading and field keep to a column, the moods sit in two columns, the gallery goes one
 * wide picture beside its story, then three posters, then four, and search results read in two columns.
 */

/// "DISCOVER" and "Find your next obsession." in the display face, with the search field under them.
struct JournalDiscoverHeader: View {
    @Binding var query: String
    /// With a TMDB key, search finds people too.
    let people: Bool
    @Environment(\.journalWide) private var wide

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalKicker("Discover")
            Text("Find your next\nobsession.")
                .font(Theme.display(wide ? 46 : 34))
                .foregroundStyle(Theme.text)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 8)
                .accessibilityAddTraits(.isHeader)
            Text(people ? "A title, an actor or a director, or begin with a mood." : "A title, or begin with a mood.")
                .font(Theme.ui(14)).foregroundStyle(Theme.secondary)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 8).padding(.bottom, 18)
            JournalSearchField(query: $query, prompt: people ? "Movies, series, people…" : "Movies and series…")
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 20)
        .padding(.top, wide ? 28 : 14)
        .journalColumn(wide, 640)
    }
}

/// The search field on the page itself (the Journal has no system top bar here).
struct JournalSearchField: View {
    @Binding var query: String
    let prompt: String
    @FocusState private var focused: Bool

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "magnifyingglass").font(.system(size: 16, weight: .medium)).foregroundStyle(Theme.secondary)
            TextField(prompt, text: $query)
                .font(Theme.ui(16))
                .foregroundStyle(Theme.text)
                .autocorrectionDisabled()
                .submitLabel(.search)
                .focused($focused)
                .onSubmit { focused = false }
            if !query.isEmpty {
                Button { query = "" } label: {
                    Image(systemName: "xmark").font(.system(size: 15, weight: .semibold)).foregroundStyle(Theme.secondary)
                        .frame(width: 32, height: 32)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Clear search")
            }
        }
        .padding(.leading, 16).padding(.trailing, 8)
        .frame(minHeight: 50)
        .background(Theme.surfaceHigh, in: Capsule())
    }
}

/// "TONIGHT I WANT" and the six moods as numbered lines. Each opens the same mood list as the Catalog menu; tapping
/// the one showing goes back to Popular.
struct JournalMoods: View {
    /// The mood whose list is showing, if any.
    let showing: Mood?
    let pick: (Mood) -> Void
    @Environment(\.journalWide) private var wide

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Rectangle().fill(Theme.divider).frame(height: 0.5)
            JournalKicker("Tonight I want").padding(.top, 14).padding(.bottom, 4)
            if wide {
                // iPad: the six moods in two columns of three, read down then across.
                let moods = Array(Mood.allCases.enumerated())
                let half = (moods.count + 1) / 2
                HStack(alignment: .top, spacing: 36) {
                    VStack(alignment: .leading, spacing: 0) { ForEach(moods.prefix(half), id: \.offset) { i, m in line(i, m) } }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    VStack(alignment: .leading, spacing: 0) { ForEach(moods.dropFirst(half), id: \.offset) { i, m in line(i, m) } }
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            } else {
                ForEach(Array(Mood.allCases.enumerated()), id: \.offset) { i, m in
                    line(i, m)
                }
            }
        }
        .padding(.horizontal, 20)
        .padding(.top, 12)
    }

    private func line(_ i: Int, _ m: Mood) -> some View {
        let on = showing == m
        return Button { Haptics.tap(); pick(m) } label: {
            HStack(alignment: .center, spacing: 0) {
                Text(String(format: "%02d", i + 1))
                    .font(Theme.display(18)).foregroundStyle(Theme.gold)
                    .frame(width: 38, alignment: .leading)
                VStack(alignment: .leading, spacing: 1) {
                    Text(m.title).font(Theme.display(22)).foregroundStyle(on ? Theme.gold : Theme.text)
                    Text(m.line).font(Theme.ui(13)).foregroundStyle(Theme.secondary)
                }
                Spacer(minLength: 8)
                if on { JournalKicker("Showing") }
            }
            .padding(.vertical, 9)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityHint(on ? "Shows Popular again" : "Shows this mood's list")
        .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
    }
}

/// The browse results as a gallery of mixed sizes: one wide picture with its story, then two posters, then three.
/// `nearEnd` asks for the next page as the last rows come into view (the same paging as the classic grid).
struct JournalGallery: View {
    let items: [Title]
    let loading: Bool
    let nearEnd: () -> Void
    @Environment(\.journalWide) private var wide

    /// iPad: one wide picture beside its story, then three posters, then four, and again.
    private static let widePattern = [1, 3, 4]

    private static func wideRows(count: Int) -> [[Int]] {
        var rows: [[Int]] = []
        var i = 0
        var p = 0
        while i < count {
            let n = min(widePattern[p % widePattern.count], count - i)
            rows.append(Array(i..<(i + n)))
            i += n
            p += 1
        }
        return rows
    }

    /// How many pictures a full row at `row` holds, so a short last row keeps its pictures' size.
    private func rowWidth(_ row: Int) -> Int {
        wide ? Self.widePattern[row % Self.widePattern.count] : JournalText.galleryWidth(row: row)
    }

    var body: some View {
        let rows = wide ? Self.wideRows(count: items.count) : JournalText.galleryRows(count: items.count)
        LazyVStack(alignment: .leading, spacing: wide ? 30 : 22) {
            ForEach(Array(rows.enumerated()), id: \.offset) { r, row in
                rowView(r, row)
                    .onAppear { if let last = row.last, last >= items.count - 9 { nearEnd() } }
            }
            if loading && items.isEmpty { placeholder }
        }
        .padding(.horizontal, 20)
    }

    @ViewBuilder private func rowView(_ r: Int, _ row: [Int]) -> some View {
        let width = rowWidth(r)
        if width == 1, let i = row.first, i < items.count {
            JournalWideTile(title: items[i])
        } else {
            HStack(alignment: .top, spacing: wide ? 16 : 12) {
                ForEach(row, id: \.self) { i in
                    if i < items.count { JournalPosterTile(title: items[i], small: width >= 3) }
                }
                // A short last row keeps its pictures' size.
                ForEach(0..<max(0, width - row.count), id: \.self) { _ in
                    Color.clear.frame(maxWidth: .infinity, maxHeight: 1)
                }
            }
        }
    }

    private var placeholder: some View {
        VStack(spacing: 22) {
            Shimmer(corner: 4).aspectRatio(16 / 9, contentMode: .fit)
            HStack(spacing: 12) {
                Shimmer(corner: 4).aspectRatio(2 / 3, contentMode: .fit)
                Shimmer(corner: 4).aspectRatio(2 / 3, contentMode: .fit)
            }
        }
    }
}

/// One picture across the page: the wide artwork, "2019 · DRAMA · THRILLER", the name in serif and the first lines
/// of its own story.
struct JournalWideTile: View {
    let title: Title
    @Environment(\.journalWide) private var wide

    var body: some View {
        TitleLink(title: title) {
            Group {
                if wide {
                    // iPad: the picture on the left, its words beside it.
                    HStack(alignment: .center, spacing: 24) {
                        picture.frame(maxWidth: .infinity)
                        words(top: 0).frame(minWidth: 240, maxWidth: 360, alignment: .leading)
                    }
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        picture
                        words(top: 10)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
            #if os(iOS)
            .titleMenu(title)
            #endif
        }
    }

    private var picture: some View {
        Color.clear
            .aspectRatio(16 / 9, contentMode: .fit)
            .overlay { Artwork(url: title.background ?? title.poster, alt: title.poster, fallback: title.name, requestWidth: ImageUrls.backdrop, maxPixels: 1200) }
            .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
    }

    private func words(top: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if let m = journalMeta(title) {
                Text(m).font(Theme.ui(10, .semibold, relativeTo: .caption2)).tracking(1.6).foregroundStyle(Theme.gold)
                    .lineLimit(1).padding(.top, top)
            }
            Text(title.name).font(Theme.display(wide ? 28 : 22)).foregroundStyle(Theme.text)
                .lineLimit(wide ? 3 : 2).multilineTextAlignment(.leading).padding(.top, 4)
            if let o = title.overview, !o.isEmpty {
                Text(o).font(Theme.ui(wide ? 14 : 13)).foregroundStyle(Theme.secondary)
                    .lineLimit(wide ? 5 : 2).multilineTextAlignment(.leading).padding(.top, wide ? 8 : 4)
            }
        }
    }
}

/// A poster in a row of two or three: the picture, the name and "2020 · ★ 7.2".
struct JournalPosterTile: View {
    let title: Title
    var small = false

    var body: some View {
        TitleLink(title: title) {
            VStack(alignment: .leading, spacing: 2) {
                Color.clear
                    .aspectRatio(2 / 3, contentMode: .fit)
                    .overlay { Artwork(url: title.poster, alt: title.background, fallback: title.name, requestWidth: ImageUrls.poster, maxPixels: small ? 420 : 620) }
                    .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
                    .padding(.bottom, 6)
                Text(title.name).font(Theme.ui(small ? 13 : 14, .medium)).foregroundStyle(Theme.text).lineLimit(1)
                MetaLine(year: title.year, rating: title.rating)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
            #if os(iOS)
            .titleMenu(title)
            #endif
        }
        .frame(maxWidth: .infinity)
    }
}

/// Search results in the Journal: "FILMS / 4 matches", then each title with a small poster, its name in serif, its
/// meta line and the start of its own story.
struct JournalResultList: View {
    let heading: String
    let items: [Title]
    @Environment(\.journalWide) private var wide

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalHeading(kicker: heading, title: JournalText.matches(items.count), edge: 20)
            if wide {
                // iPad: the matches in two columns, read across.
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 0, alignment: .top), GridItem(.flexible(), spacing: 0, alignment: .top)],
                          alignment: .leading, spacing: 4) {
                    ForEach(items) { t in row(t) }
                }
            } else {
                ForEach(items) { t in row(t) }
            }
        }
    }

    private func row(_ t: Title) -> some View {
        TitleLink(title: t) {
            HStack(alignment: .top, spacing: 14) {
                Artwork(url: t.poster, alt: t.background, fallback: t.name, requestWidth: ImageUrls.poster, maxPixels: 200)
                    .frame(width: 64, height: 96)
                    .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
                VStack(alignment: .leading, spacing: 0) {
                    Text(t.name).font(Theme.display(22)).foregroundStyle(Theme.text).lineLimit(2).multilineTextAlignment(.leading)
                    if let m = journalMeta(t) {
                        Text(m).font(Theme.ui(10, .semibold, relativeTo: .caption2)).tracking(1.6).foregroundStyle(Theme.secondary)
                            .lineLimit(1).padding(.top, 4)
                    }
                    if let o = t.overview, !o.isEmpty {
                        Text(o).font(Theme.ui(13)).foregroundStyle(Theme.text.opacity(0.75))
                            .lineLimit(2).multilineTextAlignment(.leading).padding(.top, 5)
                    }
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 20).padding(.vertical, 9)
            .contentShape(Rectangle())
            #if os(iOS)
            .titleMenu(t)
            #endif
        }
    }
}

/// Discover's search bar for the classic page only; the Journal has its own field on the page.
struct ClassicSearchable: ViewModifier {
    let on: Bool
    @Binding var text: String
    let prompt: String

    @ViewBuilder func body(content: Content) -> some View {
        if on {
            content.searchable(text: $text, placement: .navigationBarDrawer(displayMode: .always), prompt: prompt)
        } else {
            content
        }
    }
}
