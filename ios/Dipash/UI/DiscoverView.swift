import SwiftUI

/// Like Android's Discover: search on top (films, series and, with a TMDB key, people), then a poster grid
/// that shows a list straight away, narrowed by Films/Series, list, genre and year.
struct DiscoverView: View {
    @EnvironmentObject var app: AppModel
    @State private var query = ""
    @State private var type: TitleType = .movie
    @State private var choiceId = "cinemeta:top"
    @State private var genre: String?
    @State private var year: Int?

    @State private var items: [Title] = []
    @State private var loading = false
    @State private var more = true
    @State private var error: String?

    @State private var people: [Person] = []
    @State private var films: [Title] = []
    @State private var shows: [Title] = []
    @State private var searching = false

    private var columns: [GridItem] { [GridItem(.adaptive(minimum: UIDevice.current.userInterfaceIdiom == .pad ? 128 : 104), spacing: 12)] }
    private var choices: [CatalogChoice] { Browse.choices(type, addons: app.addons) }
    private var choice: CatalogChoice { choices.first { $0.id == choiceId } ?? choices[0] }
    private var browseKey: String { "\(type.rawValue)|\(choiceId)|\(genre ?? "")|\(year ?? 0)|\(app.addons.count)" }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    if query.trimmingCharacters(in: .whitespaces).isEmpty { browse } else { searchResults }
                }
                .padding(.top, 8).padding(.bottom, 32)
            }
            .background(Theme.background)
            .navigationTitle("Discover")
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: app.tmdbConnected ? "Movies, series, people…" : "Movies and series…")
            .titleDestinations()
            .task(id: browseKey) { await reload() }
            .task(id: query) { await search() }
        }
    }

    // ---------- Browsing ----------

    private var browse: some View {
        VStack(alignment: .leading, spacing: 16) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    Menu {
                        Button { setType(.movie) } label: { check("Films", type == .movie) }
                        Button { setType(.series) } label: { check("Series", type == .series) }
                    } label: { MenuLabel(title: "Type", value: type == .movie ? "Films" : "Series") }

                    Menu {
                        ForEach(choices) { c in Button { choiceId = c.id; genre = nil; year = nil } label: { check(c.label, c.id == choiceId && year == nil) } }
                    } label: { MenuLabel(title: "List", value: year == nil ? choice.label : "By year") }

                    Menu {
                        Button { genre = nil } label: { check("All genres", genre == nil) }
                        ForEach(choice.genres, id: \.self) { g in Button { genre = g; year = nil } label: { check(g, genre == g) } }
                    } label: { MenuLabel(title: "Genre", value: genre ?? "All") }
                    .disabled(choice.genres.isEmpty)

                    Menu {
                        Button { year = nil } label: { check("Any year", year == nil) }
                        ForEach(Browse.years(), id: \.self) { y in Button { year = y; genre = nil } label: { check(String(y), year == y) } }
                    } label: { MenuLabel(title: "Year", value: year.map(String.init) ?? "Any") }
                }
                .padding(.horizontal, 20)
            }
            if let y = year { Text("\(type == .movie ? "Films" : "Series") from \(String(y)), most popular first. Year can't be combined with a list or genre.").font(.caption).foregroundStyle(Theme.secondary).padding(.horizontal, 20) }

            if let e = error, items.isEmpty {
                VStack(spacing: 10) {
                    Text(e).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                    Button("Try again") { Task { await reload() } }.buttonStyle(.bordered)
                }
                .frame(maxWidth: .infinity).padding(.top, 40)
            } else if items.isEmpty && loading {
                ProgressView().frame(maxWidth: .infinity).padding(.top, 60)
            } else if items.isEmpty {
                Text("Nothing in this list").foregroundStyle(Theme.secondary).frame(maxWidth: .infinity).padding(.top, 60)
            }

            LazyVGrid(columns: columns, spacing: 18) {
                ForEach(items) { t in
                    NavigationLink(value: t) { PosterCard(title: t, width: UIDevice.current.userInterfaceIdiom == .pad ? 128 : 104) }
                        .buttonStyle(.plain)
                        .onAppear { if t.id == items.last?.id { Task { await loadMore() } } }
                }
            }
            .padding(.horizontal, 20)
            if loading && !items.isEmpty { ProgressView().frame(maxWidth: .infinity).padding() }
        }
    }

    private func check(_ label: String, _ on: Bool) -> some View {
        Group { if on { Label(label, systemImage: "checkmark") } else { Text(label) } }
    }

    private func setType(_ t: TitleType) {
        guard t != type else { return }
        type = t
        choiceId = "cinemeta:top"
        genre = nil
    }

    private func reload() async {
        items = []; more = true; error = nil
        await loadMore()
    }

    private func loadMore() async {
        guard more, !loading else { return }
        loading = true
        defer { loading = false }
        let key = browseKey
        do {
            let page = try await Browse.page(choice, type: type, genre: genre, year: year, skip: items.count)
            guard key == browseKey, !Task.isCancelled else { return }
            let seen = Set(items.map { $0.id })
            let fresh = page.filter { !seen.contains($0.id) }
            items += fresh
            more = !fresh.isEmpty
        } catch {
            if key == browseKey && !Task.isCancelled { self.error = error.localizedDescription }
            more = false
        }
    }

    // ---------- Search ----------

    private var searchResults: some View {
        VStack(alignment: .leading, spacing: 22) {
            if searching && films.isEmpty && shows.isEmpty && people.isEmpty { ProgressView().frame(maxWidth: .infinity).padding(.top, 40) }
            else if !searching && films.isEmpty && shows.isEmpty && people.isEmpty {
                Text("Nothing found for “\(query)”").foregroundStyle(Theme.secondary).frame(maxWidth: .infinity).padding(.top, 40)
            }
            if !people.isEmpty {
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
            if !films.isEmpty { grid("Films", films) }
            if !shows.isEmpty { grid("Series", shows) }
        }
    }

    private func grid(_ label: String, _ list: [Title]) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionTitle(text: label)
            LazyVGrid(columns: columns, spacing: 18) {
                ForEach(list) { t in
                    NavigationLink(value: t) { PosterCard(title: t, width: UIDevice.current.userInterfaceIdiom == .pad ? 128 : 104) }.buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 20)
        }
    }

    private func search() async {
        let q = query.trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { films = []; shows = []; people = []; return }
        // Wait for typing to pause; a newer keystroke cancels this one.
        try? await Task.sleep(nanoseconds: 350_000_000)
        if Task.isCancelled { return }
        searching = true
        defer { searching = false }
        async let f = try? Cinemeta.search(.movie, q)
        async let s = try? Cinemeta.search(.series, q)
        let tmdb = app.tmdbConnected ? app.tmdb : nil
        async let p: [Person]? = tmdb == nil ? nil : (try? await tmdb!.searchPeople(q))
        let (ff, ss, pp) = await (f, s, p)
        if Task.isCancelled { return }
        films = ff ?? []; shows = ss ?? []; people = pp ?? []
    }
}
