import SwiftUI

/// Discover on the TV: the iPhone's lists (Core/Browse) as rows. Films or series; Popular, Top Rated and New this
/// year as poster rows; then streaming services in your region (with a TMDB key), genres, your add-ons' catalogs,
/// moods, decades, "Best of" and languages (TMDB) as tiles that open a full grid.
struct TVDiscoverView: View {
    @EnvironmentObject var app: AppModel
    @State private var type: TitleType = .movie
    @State private var providers: [WatchProvider] = []

    private var region: String { Browse.region(saved: app.settings.watchRegion, localeRegion: Locale.current.region?.identifier) }

    private func spec(_ choice: CatalogChoice, genre: String? = nil, best: String? = nil) -> BrowseSpec {
        BrowseSpec(type: type, choice: choice, genre: genre, best: best.flatMap { BestOf.parse($0) }, region: region)
    }

    var body: some View {
        ScrollView(.vertical) {
            LazyVStack(alignment: .leading, spacing: 48) {
                if Theme.journal {
                    TVJPaneHeading(kicker: "Discover", title: "Find your next obsession.", sub: "Begin with a mood, or browse by service, genre and decade.")
                        .padding(.horizontal, 80)
                }
                controls
                if Theme.journal { TVJMoods(spec: { spec($0) }) }
                TVDiscoverShelf(heading: type == .movie ? "Popular films" : "Popular series", spec: spec(.popular(type)))
                TVDiscoverShelf(heading: "Top rated", spec: spec(.topRated(type)))
                TVDiscoverShelf(heading: "New this year", spec: spec(.newThisYear))
                if !providers.isEmpty {
                    TVRow(heading: "Streaming services · \(Browse.regionName(region))") {
                        ForEach(providers) { p in
                            TVProviderTile(provider: p, spec: spec(CatalogChoice(source: .provider(id: p.id, name: p.name), label: p.name, genres: Browse.genres(type))))
                        }
                    }
                }
                TVRow(heading: "Genres") {
                    ForEach(Browse.genres(type), id: \.self) { g in TVChipLink(label: g, spec: spec(.popular(type), genre: g)) }
                }
                let fromAddons = Browse.addonChoices(type, addons: app.addons)
                if !fromAddons.isEmpty {
                    TVRow(heading: "Your add-ons") {
                        ForEach(fromAddons) { c in TVChipLink(label: c.label, spec: spec(c)) }
                    }
                }
                if !Theme.journal {
                    TVRow(heading: "Moods") {
                        ForEach(Mood.allCases, id: \.self) { m in
                            TVChipLink(label: m.title, line: m.line, spec: spec(CatalogChoice(source: .mood(m), label: m.title, genres: [])))
                        }
                    }
                }
                TVRow(heading: "Decades") {
                    ForEach(Browse.decades, id: \.self) { d in
                        TVChipLink(label: "\(d)s", spec: spec(CatalogChoice(source: .decade(d), label: "\(d)s", genres: [])))
                    }
                }
                TVRow(heading: "Best of") {
                    ForEach(BestOf.choices(), id: \.self) { k in
                        TVChipLink(label: BestOf.parse(k)?.label ?? k, spec: spec(.popular(type), best: k))
                    }
                }
                if app.tmdbConnected {
                    TVRow(heading: "Languages") {
                        ForEach(Browse.languages, id: \.code) { l in
                            TVChipLink(label: l.name, spec: spec(CatalogChoice(source: .language(l.code), label: l.name, genres: [])))
                        }
                    }
                }
            }
            .padding(.vertical, 40)
        }
        .tvDestinations()
        .navigationDestination(for: TVBrowseRoute.self) { TVBrowseGridView(spec: $0.spec) }
        .task(id: "\(type.rawValue)|\(region)|\(app.tmdbConnected)") { await loadProviders() }
    }

    /// Films or series, and (with TMDB) the country whose streaming services are listed.
    private var controls: some View {
        HStack(spacing: 24) {
            Button { type = .movie } label: { Label("Films", systemImage: type == .movie ? "checkmark" : "film") }
            Button { type = .series } label: { Label("Series", systemImage: type == .series ? "checkmark" : "tv") }
            if app.tmdbConnected {
                Menu {
                    ForEach(Browse.watchRegions, id: \.code) { r in
                        Button { app.settings.watchRegion = r.code } label: {
                            if r.code == region { Label(r.name, systemImage: "checkmark") } else { Text(r.name) }
                        }
                    }
                } label: {
                    Label("Region: \(Browse.regionName(region))", systemImage: "globe")
                }
            }
        }
        .padding(.horizontal, 80)
        .focusSection()
    }

    private func loadProviders() async {
        guard app.tmdbConnected else { providers = []; return }
        // Cached per type and region in Core (ProviderCache), so switching back is instant.
        let list = (try? await app.tmdb.providers(type, region: region)) ?? []
        if !Task.isCancelled { providers = list }
    }
}

/// A full Discover list, pushed from a tile or "See all".
struct TVBrowseRoute: Hashable {
    let spec: BrowseSpec
}

/// The first page of a list as a poster row, with "See all" at the end. Hidden if the list is empty or fails.
struct TVDiscoverShelf: View {
    @EnvironmentObject var app: AppModel
    let heading: String
    let spec: BrowseSpec
    @State private var items: [Title] = []
    @State private var more = false

    var body: some View {
        Group {
            if items.isEmpty {
                Color.clear.frame(height: 1)
            } else {
                TVRow(heading: heading) {
                    ForEach(items) { TVPosterLink(title: $0) }
                    if more {
                        NavigationLink(value: TVBrowseRoute(spec: spec)) {
                            VStack(spacing: 16) {
                                Image(systemName: "square.grid.2x2").font(.system(size: 54))
                                Text("See all").font(.headline)
                            }
                            .foregroundStyle(Theme.text)
                            .frame(width: 240, height: 360)
                            .background(Theme.surface)
                        }
                        .buttonStyle(.card)
                    }
                }
            }
        }
        .task(id: spec) {
            let pager = BrowsePager(spec: spec, tmdbConnected: app.tmdbConnected)
            let seen = Set(app.library.progress.values.filter { $0.finished }.map { $0.title.id })
            let fresh = (try? await pager.next(BrowseSources.live(tmdb: app.tmdbConnected ? app.tmdb : nil, seen: seen))) ?? []
            guard !Task.isCancelled else { return }
            items = fresh
            more = !pager.ended
        }
    }
}

/// A text tile (genre, mood, decade…) that opens its list.
struct TVChipLink: View {
    let label: String
    var line: String? = nil
    let spec: BrowseSpec

    var body: some View {
        NavigationLink(value: TVBrowseRoute(spec: spec)) {
            VStack(alignment: .leading, spacing: 6) {
                Text(label).font(.headline).foregroundStyle(Theme.text).lineLimit(1)
                if let l = line { Text(l).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
            }
            .padding(.horizontal, 28)
            .frame(minWidth: 220, minHeight: 110, alignment: .leading)
            .background(Theme.surface)
        }
        .buttonStyle(.card)
    }
}

/// A streaming service: its logo, then its name.
struct TVProviderTile: View {
    let provider: WatchProvider
    let spec: BrowseSpec

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            NavigationLink(value: TVBrowseRoute(spec: spec)) {
                Artwork(url: provider.logo, fallback: provider.name, contentMode: .fit, requestWidth: 185, maxPixels: 300)
                    .frame(width: 180, height: 180)
            }
            .buttonStyle(.card)
            .accessibilityLabel(provider.name)
            Text(provider.name).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
        }
        .frame(width: 180, alignment: .leading)
    }
}

/// One list as a poster grid; the next page loads as focus nears the end.
struct TVBrowseGridView: View {
    @EnvironmentObject var app: AppModel
    let spec: BrowseSpec
    @State private var pager: BrowsePager?
    @State private var items: [Title] = []
    @State private var loading = false
    @State private var error: String?

    private let columns = Array(repeating: GridItem(.fixed(240), spacing: 48, alignment: .top), count: 6)

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 30) {
                Text(spec.title).font(Theme.display(52)).foregroundStyle(Theme.text).padding(.horizontal, 80)
                LazyVGrid(columns: columns, alignment: .leading, spacing: 56) {
                    ForEach(Array(items.enumerated()), id: \.element.id) { n, t in
                        TVPosterLink(title: t)
                            .onAppear { if n >= items.count - 12 { loadMore() } }
                    }
                }
                .padding(.horizontal, 80)
                if let e = error {
                    VStack(alignment: .leading, spacing: 20) {
                        Text(e).foregroundStyle(Theme.secondary)
                        Button("Try again") { error = nil; loadMore() }
                    }
                    .padding(.horizontal, 80)
                } else if loading {
                    ProgressView().frame(maxWidth: .infinity).padding(30)
                } else if items.isEmpty {
                    Text("Nothing here. Try another list or genre.").foregroundStyle(Theme.secondary).padding(.horizontal, 80)
                }
            }
            .padding(.vertical, 40)
        }
        .scrollClipDisabled()
        .task {
            guard pager == nil else { return }
            pager = BrowsePager(spec: spec, tmdbConnected: app.tmdbConnected)
            loadMore()
        }
    }

    private func loadMore() {
        guard let p = pager, !p.ended, !loading, error == nil else { return }
        loading = true
        let seen = Set(app.library.progress.values.filter { $0.finished }.map { $0.title.id })
        let sources = BrowseSources.live(tmdb: app.tmdbConnected ? app.tmdb : nil, seen: seen)
        Task { @MainActor in
            do {
                let fresh = try await p.next(sources)
                items += fresh
                loading = false
                // A page that was all filtered out (moods, Best of): keep going so the grid isn't left short.
                if fresh.isEmpty && !p.ended && items.count < 12 { loadMore() }
            } catch {
                self.error = error.localizedDescription
                loading = false
            }
        }
    }
}

/// Cinema Journal on TV: the moods as the Journal's numbered list ("Tonight I want"), in two columns of three. Each
/// opens the same mood list as the classic Moods row.
struct TVJMoods: View {
    let spec: (CatalogChoice) -> BrowseSpec

    var body: some View {
        let moods = Array(Mood.allCases)
        VStack(alignment: .leading, spacing: 10) {
            Rectangle().fill(Theme.divider).frame(height: 1)
            TVJKicker("Tonight I want").padding(.top, 10).padding(.bottom, 6)
            HStack(alignment: .top, spacing: 40) {
                ForEach(0..<2, id: \.self) { col in
                    VStack(alignment: .leading, spacing: 4) {
                        ForEach(Array(moods.enumerated()).filter { $0.offset / 3 == col }, id: \.offset) { i, m in
                            NavigationLink(value: TVBrowseRoute(spec: spec(CatalogChoice(source: .mood(m), label: m.title, genres: [])))) {
                                HStack(alignment: .center, spacing: 20) {
                                    Text(String(format: "%02d", i + 1)).font(Theme.display(36)).foregroundStyle(Theme.gold).frame(width: 64, alignment: .leading)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(m.title).font(Theme.display(32)).foregroundStyle(Theme.text).lineLimit(1)
                                        Text(m.line).font(Theme.ui(20)).foregroundStyle(Theme.secondary).lineLimit(1)
                                    }
                                    Spacer(minLength: 0)
                                }
                                .padding(.horizontal, 16).padding(.vertical, 12)
                            }
                            .buttonStyle(TVJBlockStyle())
                        }
                    }
                    .frame(maxWidth: .infinity)
                }
            }
        }
        .padding(.horizontal, 80)
        .focusSection()
    }
}
