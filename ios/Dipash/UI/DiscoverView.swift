import SwiftUI

/// Like Android's Discover: search on top (films, series and, with a TMDB key, people), then a poster grid that shows a
/// list straight away, narrowed by four pills: type, list (Popular, Top Rated, New this year, streaming services,
/// your add-ons, moods, decades, languages), genre and "Best of" a year or decade.
struct DiscoverView: View {
    @EnvironmentObject var app: AppModel
    @State private var query = ""
    @State private var type: TitleType = .movie
    @State private var choice: CatalogChoice = .popular(.movie)
    @State private var genre: String?
    /// "2025" or "2010s": overrides the list while set.
    @State private var bestKey: String?
    @State private var providers: [WatchProvider] = []

    @State private var pager: BrowsePager?
    @State private var items: [Title] = []
    /// Bumped whenever the filters change, so an answer for old filters is dropped and never blocks the new list.
    @State private var generation = 0
    @State private var loadingGeneration: Int?
    @State private var error: String?

    @State private var people: [Person] = []
    @State private var films: [Title] = []
    @State private var shows: [Title] = []
    @State private var searching = false
    @State private var searchError: String?

    private var isPad: Bool { UIDevice.current.userInterfaceIdiom == .pad }
    /// Cinema Journal with an iPad's room (JournalRoot sets it; always false on the classic page).
    @Environment(\.journalWide) private var journalWide
    private var cardWidth: CGFloat { isPad ? 128 : 104 }
    private var columns: [GridItem] { [GridItem(.adaptive(minimum: cardWidth), spacing: 12)] }
    private var region: String { Browse.region(saved: app.settings.watchRegion, localeRegion: Locale.current.region?.identifier) }
    private var spec: BrowseSpec {
        BrowseSpec(type: type, choice: choice, genre: genre, best: bestKey.flatMap { BestOf.parse($0) }, region: region)
    }
    private var specKey: String { "\(type.rawValue)|\(choice.id)|\(spec.appliedGenre ?? "")|\(bestKey ?? "")|\(region)|\(app.tmdbConnected)" }
    private var loading: Bool { loadingGeneration == generation }
    private var trimmedQuery: String { query.trimmingCharacters(in: .whitespaces) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    // Cinema Journal: "DISCOVER / Find your next obsession." over the search field.
                    if Theme.journal { JournalDiscoverHeader(query: $query, people: app.tmdbConnected) }
                    if trimmedQuery.count < 2 { browse } else { searchResults }
                }
                .padding(.top, 8).padding(.bottom, 32)
                .journalPageCap(Theme.journal && journalWide)
            }
            .background(Theme.background)
            .navigationTitle("Discover")
            .modifier(ClassicSearchable(on: !Theme.journal, text: $query, prompt: app.tmdbConnected ? "Movies, series, people…" : "Movies and series…"))
            .toolbar(Theme.journal ? .hidden : .automatic, for: .navigationBar)
            .titleDestinations()
            .task(id: specKey) { reload() }
            .task(id: "\(type.rawValue)|\(region)|\(app.tmdbConnected)") { await loadProviders() }
            .task(id: trimmedQuery) { await search() }
        }
    }

    // ---------- Browsing ----------

    private var browse: some View {
        VStack(alignment: .leading, spacing: 12) {
            if Theme.journal { JournalMoods(showing: showingMood, pick: pickMood) }
            HStack(spacing: 6) {
                Menu {
                    Button { setType(.movie) } label: { check("Movies", type == .movie) }
                    Button { setType(.series) } label: { check("Series", type == .series) }
                } label: { FilterPill(text: type == .movie ? "Movies" : "Series") }

                Menu { catalogMenu } label: { FilterPill(text: bestKey == nil ? choice.label : "Catalog", active: bestKey == nil) }

                Menu {
                    Button { genre = nil } label: { check("All genres", genre == nil) }
                    ForEach(genreOptions, id: \.self) { g in Button { genre = g } label: { check(g, genre == g) } }
                } label: { FilterPill(text: spec.appliedGenre ?? "Genre", active: spec.genreEnabled) }
                .disabled(!spec.genreEnabled)

                Menu { yearMenu } label: { FilterPill(text: bestKey ?? "Year", active: bestKey != nil) }
            }
            .padding(.horizontal, 20)
            // iPad Journal: the four pills keep a phone's spacing instead of stretching across the page.
            .journalColumn(Theme.journal && journalWide, 640)

            if Theme.journal {
                // Cinema Journal: the list name in serif, the results as a gallery of mixed sizes.
                Text(spec.title).font(Theme.display(journalWide ? 30 : 24)).foregroundStyle(Theme.text).padding(.horizontal, 20).padding(.top, 6)
                JournalGallery(items: items, loading: loading) { loadMore() }
            } else {
                Text(spec.title).font(.subheadline.weight(.medium)).foregroundStyle(Theme.secondary).padding(.horizontal, 20)
                posterGrid
            }

            if let e = error {
                VStack(spacing: 10) {
                    Text(e).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                    Button("Try again") { retry() }.buttonStyle(.bordered)
                }
                .frame(maxWidth: .infinity).padding(.top, items.isEmpty ? 40 : 8)
            } else if loading && !items.isEmpty {
                ProgressView().frame(maxWidth: .infinity).padding()
            } else if !loading && items.isEmpty {
                VStack(spacing: 6) {
                    Text("Nothing here").font(.headline).foregroundStyle(Theme.text)
                    Text("Try another catalog or genre.").font(.subheadline).foregroundStyle(Theme.secondary)
                }
                .frame(maxWidth: .infinity).padding(.top, 50)
            }
        }
    }

    private var posterGrid: some View {
        LazyVGrid(columns: columns, spacing: 18) {
            ForEach(Array(items.enumerated()), id: \.element.id) { n, t in
                poster(t)
                    .onAppear { if n >= items.count - 9 { loadMore() } }
            }
            if loading && items.isEmpty {
                ForEach(0..<12, id: \.self) { _ in Shimmer(corner: 12).frame(width: cardWidth, height: cardWidth * 1.5) }
            }
        }
        .padding(.horizontal, 20)
    }

    /// The mood whose list is showing (Journal's "Tonight I want").
    private var showingMood: Mood? {
        guard bestKey == nil, case .mood(let m) = choice.source else { return nil }
        return m
    }

    /// A mood opens its list, as in the Catalog menu; the one showing goes back to Popular.
    private func pickMood(_ m: Mood) {
        if showingMood == m { choice = .popular(type) } else { choice = CatalogChoice(source: .mood(m), label: m.title, genres: []) }
        bestKey = nil
    }

    @ViewBuilder private func poster(_ t: Title) -> some View {
        if let ref = Browse.tmdbRef(t) {
            NavigationLink(value: ref) { PosterCard(title: t, width: cardWidth) }.buttonStyle(.plain)
        } else {
            NavigationLink(value: t) { PosterCard(title: t, width: cardWidth) }.buttonStyle(.plain)
        }
    }

    private var genreOptions: [String] {
        guard spec.genreEnabled else { return [] }
        if bestKey != nil { return Browse.genres(type) }
        return choice.genres
    }

    @ViewBuilder private var catalogMenu: some View {
        let sections = Browse.sections(type, addons: app.addons, providers: providers, region: region, tmdb: app.tmdbConnected)
        ForEach(sections) { s in
            if let title = s.title {
                Section(title) { ForEach(s.choices) { c in choiceButton(c) } }
            } else {
                ForEach(s.choices) { c in choiceButton(c) }
            }
        }
        if app.tmdbConnected {
            Section("Streaming region") {
                Menu(Browse.regionName(region)) {
                    ForEach(Browse.watchRegions.indices, id: \.self) { i in
                        let code = Browse.watchRegions[i].code
                        Button { app.settings.watchRegion = code } label: { check(Browse.watchRegions[i].name, code == region) }
                    }
                }
            }
        }
    }

    private func choiceButton(_ c: CatalogChoice) -> some View {
        Button { choice = c; bestKey = nil } label: { check(c.label, bestKey == nil && c.id == choice.id) }
    }

    @ViewBuilder private var yearMenu: some View {
        let all = BestOf.choices()
        Button { bestKey = nil } label: { check("Any year", bestKey == nil) }
        Section("Best of the year") {
            ForEach(all.filter { !$0.hasSuffix("s") }, id: \.self) { k in yearButton(k) }
        }
        Section("Best of the decade") {
            ForEach(all.filter { $0.hasSuffix("s") }, id: \.self) { k in yearButton(k) }
        }
    }

    private func yearButton(_ key: String) -> some View {
        Button { bestKey = key } label: { check(BestOf.parse(key)?.label ?? key, bestKey == key) }
    }

    private func check(_ label: String, _ on: Bool) -> some View {
        Group { if on { Label(label, systemImage: "checkmark") } else { Text(label) } }
    }

    private func setType(_ t: TitleType) {
        guard t != type else { return }
        type = t
        // An add-on catalog belongs to one type; other lists carry over with the new type's genres.
        switch choice.source {
        case .addon: choice = .popular(t)
        case .cinemeta(.imdbRating): choice = .topRated(t)
        case .cinemeta: choice = .popular(t)
        case .provider: choice = CatalogChoice(source: choice.source, label: choice.label, genres: Browse.genres(t))
        default: break
        }
        if let g = genre, !Browse.genres(t).contains(g) { genre = nil }
    }

    private func loadProviders() async {
        guard app.tmdbConnected else { providers = []; return }
        let list = (try? await app.tmdb.providers(type, region: region)) ?? []
        if !Task.isCancelled { providers = list }
    }

    /// New filters: a fresh pager. Any page still loading for the old filters is ignored when it arrives,
    /// so changing a filter mid-load can no longer leave the grid empty.
    private func reload() {
        generation += 1
        pager = BrowsePager(spec: spec, tmdbConnected: app.tmdbConnected)
        items = []
        error = nil
        loadMore()
    }

    private func retry() {
        if items.isEmpty { reload() } else { error = nil; loadMore() }
    }

    private func loadMore() {
        guard let p = pager, !p.ended, !loading, error == nil else { return }
        let gen = generation
        loadingGeneration = gen
        let sources = BrowseSources.live(tmdb: app.tmdbConnected ? app.tmdb : nil, seen: seenIds())
        Task { @MainActor in
            do {
                let fresh = try await p.next(sources)
                guard gen == generation else { return }
                items += fresh
                loadingGeneration = nil
                // A page that was all filtered out (moods, Best of): keep going so the grid isn't left short.
                if fresh.isEmpty && !p.ended && items.count < 9 { loadMore() }
            } catch {
                guard gen == generation else { return }
                self.error = error.localizedDescription
                loadingGeneration = nil
            }
        }
    }

    /// Titles already watched, left out of mood lists.
    private func seenIds() -> Set<String> {
        Set(app.library.progress.values.filter { $0.finished }.map { $0.title.id })
    }

    // ---------- Search ----------

    private var searchResults: some View {
        VStack(alignment: .leading, spacing: 22) {
            if searching {
                LazyVGrid(columns: columns, spacing: 18) {
                    ForEach(0..<3, id: \.self) { _ in Shimmer(corner: 12).frame(width: cardWidth, height: cardWidth * 1.5) }
                }
                .padding(.horizontal, 20)
            } else if let e = searchError {
                emptyState("Search unavailable", e)
            } else if films.isEmpty && shows.isEmpty && people.isEmpty {
                emptyState("No matches", "Try a different title or spelling.")
            }
            if !searching && !people.isEmpty {
                VStack(alignment: .leading, spacing: 10) {
                    SectionTitle(text: "People")
                    ScrollView(.horizontal, showsIndicators: false) {
                        LazyHStack(spacing: 10) {
                            ForEach(people) { p in NavigationLink(value: p) { PersonCard(person: p) }.buttonStyle(.plain) }
                        }
                        .padding(.horizontal, 20)
                    }
                }
            }
            if Theme.journal {
                // Cinema Journal: People as before, then Films and Series as an editorial list.
                if !searching && !films.isEmpty { JournalResultList(heading: "Films", items: films) }
                if !searching && !shows.isEmpty { JournalResultList(heading: "Series", items: shows) }
            } else {
                if !searching && !films.isEmpty { grid("Movies", films) }
                if !searching && !shows.isEmpty { grid("Series", shows) }
            }
        }
    }

    private func emptyState(_ title: String, _ line: String) -> some View {
        VStack(spacing: 6) {
            Image(systemName: "magnifyingglass").font(.title2).foregroundStyle(Theme.secondary)
            Text(title).font(.headline).foregroundStyle(Theme.text)
            Text(line).font(.subheadline).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity).padding(.top, 40).padding(.horizontal, 20)
    }

    private func grid(_ label: String, _ list: [Title]) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionTitle(text: label)
            LazyVGrid(columns: columns, spacing: 18) {
                ForEach(list) { t in poster(t) }
            }
            .padding(.horizontal, 20)
        }
    }

    private func search() async {
        let q = trimmedQuery
        guard q.count >= 2 else { films = []; shows = []; people = []; searchError = nil; searching = false; return }
        // Wait for typing to pause; a newer keystroke cancels this one.
        try? await Task.sleep(nanoseconds: 350_000_000)
        if Task.isCancelled { return }
        searching = true
        searchError = nil
        let tmdb = app.tmdbConnected ? app.tmdb : nil
        var movieError: Error?
        var seriesError: Error?
        var ff: [Title] = []
        var ss: [Title] = []
        async let movies = Cinemeta.search(.movie, q)
        async let series = Cinemeta.search(.series, q)
        async let found: [Person]? = try? await tmdb?.searchPeople(q)
        do { ff = try await movies } catch { movieError = error }
        do { ss = try await series } catch { seriesError = error }
        let pp = (await found) ?? []
        if Task.isCancelled { return }
        films = ff
        shows = ss
        people = pp
        if let e = movieError, seriesError != nil, pp.isEmpty { searchError = "Search is unavailable right now. \(e.localizedDescription)" }
        searching = false
    }
}

/// One of the four filter pills: they share the row; a dimmed one is inactive or unavailable.
private struct FilterPill: View {
    let text: String
    var active = true
    @Environment(\.isEnabled) private var enabled

    var body: some View {
        HStack(spacing: 2) {
            Text(text).lineLimit(1).truncationMode(.tail)
                .foregroundStyle(active ? Theme.text : Theme.secondary)
            Image(systemName: "chevron.down").font(.caption2.weight(.bold)).foregroundStyle(Theme.secondary)
        }
        .font(.subheadline.weight(.medium))
        .padding(.horizontal, 10)
        .frame(maxWidth: .infinity, minHeight: 38)
        .background(Theme.surfaceHigh, in: Capsule())
        .opacity(enabled ? 1 : 0.45)
    }
}
