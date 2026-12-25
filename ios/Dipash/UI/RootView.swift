import SwiftUI

/// The same five tabs as the Android app.
struct RootView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.colorScheme) private var scheme
    @State private var tab = 0
    @State private var journalSection = 0

    var body: some View {
        // The chosen theme and accent (Settings → Appearance) are applied before anything draws; a change redraws
        // the tabs (the selected tab stays).
        let _ = Theme.apply(app.settings, systemDark: scheme == .dark)
        Group {
            if Theme.journal {
                // Cinema Journal (iPhone and iPad): four sections, Journal · Discover · Collection · Settings, as small-capital
                // words; the Watch page lives inside Collection. Each section keeps its place while another shows.
                JournalRoot(section: $journalSection)
            } else {
                TabView(selection: $tab) {
                    HomeView().tabItem { Label("Home", systemImage: "house.fill") }.tag(0)
                    DiscoverView().tabItem { Label("Discover", systemImage: "magnifyingglass") }.tag(1)
                    WatchView().tabItem { Label("Watch", systemImage: "play.fill") }.tag(2)
                    LibraryView().tabItem { Label("Library", systemImage: "list.bullet") }.tag(3)
                    SettingsView().tabItem { Label("Settings", systemImage: "gearshape.fill") }.tag(4)
                }
            }
        }
        .id(Theme.key)
        .tint(Theme.gold)
        // The Watch tab's empty state: "Browse titles" opens Discover.
        .onReceive(NotificationCenter.default.publisher(for: .dipashShowDiscover)) { _ in tab = 1; journalSection = 1 }
        .font(Theme.ui(17, relativeTo: .body))
        .overlay {
            if let f = play.finding, play.showProgress { FindingOverlay(target: f) }
            // One-tap: while add-ons are asked, a small line at the lower centre (StartStep.looking).
            StartLabel(text: play.finding != nil && !play.showProgress ? StartStep.looking.text(.video) : nil, large: false)
                .frame(maxHeight: .infinity, alignment: .bottom).padding(.bottom, 96)
        }
        #if canImport(GoogleCast)
        // While casting: a bar above the tabs (CastViews.swift).
        .overlay(alignment: .bottom) { CastMiniBar().padding(.bottom, 58) }
        #endif
        .sheet(item: $play.sourcesFor) { t in SourcesView(target: t) }
        .fullScreenCover(item: $play.playing) { item in PlayerScreen(item: item, settings: app.settings) }
        .modifier(HandoffPrompt(connect: app.connect))
        .alert("Dipash", isPresented: Binding(get: { app.alert != nil }, set: { if !$0 { app.alert = nil } })) {
            Button("OK", role: .cancel) { app.alert = nil }
        } message: { Text(app.alert ?? "") }
    }
}

/// The Cinema Journal's sections (iPhone and iPad). The pages stay alive underneath, so switching back keeps their
/// place. A sideways swipe on a section moves to the next one, and through Collection's tabs (JournalSwipeView.swift).
/// With an iPad's room (regular width and height) every page below gets `journalWide` and lays itself out wider;
/// narrow Split View and Slide Over keep the iPhone layouts.
struct JournalRoot: View {
    @Binding var section: Int
    @State private var collection: CollectionTab = .library

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                page(0) { HomeView() }
                page(1) { DiscoverView() }
                page(2) { CollectionView(tab: $collection) }
                page(3) { SettingsView() }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            JournalSectionBar(selected: $section)
        }
        .background(JournalSwipeCatcher(stop: { JournalStop.at(section: section, collection: collection) }, onGo: go))
        .background(Theme.background.ignoresSafeArea())
        .modifier(JournalWideReader())
    }

    /// A finished swipe: the section (and Collection's tab) it lands on, with a short cross-fade.
    private func go(_ to: JournalStop) {
        Haptics.tap()
        withAnimation(.easeOut(duration: 0.2)) {
            if let c = to.collection { collection = c }
            section = to.section
        }
    }

    private func page<V: View>(_ i: Int, @ViewBuilder _ v: () -> V) -> some View {
        v().opacity(section == i ? 1 : 0)
            .allowsHitTesting(section == i)
            .accessibilityHidden(section != i)
    }
}

/// The destinations for titles, people and TMDB credits, shared by all tabs.
struct TitleDestinations: ViewModifier {
    func body(content: Content) -> some View {
        content
            .navigationDestination(for: Title.self) { DetailsView(title: $0) }
            .navigationDestination(for: Person.self) { PersonView(person: $0) }
            .navigationDestination(for: TmdbRef.self) { RefDetailsView(ref: $0) }
            .navigationDestination(for: GenreLink.self) { GenreView(link: $0) }
            .navigationDestination(for: CapsuleLink.self) { CapsulePage(key: $0.key) }
            .navigationDestination(for: MuseumYearLink.self) { YearInFilmView(year: $0.year) }
            .navigationDestination(for: YearLink.self) { YearInFilmPage(year: $0.year) }
            // Cinema Journal.
            .navigationDestination(for: FrameLink.self) { BeyondTheFrameView(link: $0) }
            .navigationDestination(for: RabbitLink.self) { RabbitHoleView(link: $0) }
    }
}

extension View {
    func titleDestinations() -> some View { modifier(TitleDestinations()) }
}

/// Another device moved what it was playing here: offer to carry on from the same place.
struct HandoffPrompt: ViewModifier {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @ObservedObject var connect: ConnectService

    func body(content: Content) -> some View {
        content.alert(connect.incoming.map { "Continue from \($0.fromName)?" } ?? "", isPresented: Binding(get: { connect.incoming != nil }, set: { if !$0 { connect.incoming = nil } })) {
            Button("Continue here") { if let h = connect.incoming { start(h.session) }; connect.incoming = nil }
            Button("Not now", role: .cancel) { connect.incoming = nil }
        } message: {
            Text(connect.incoming.map { "\($0.session.title), at \(clock($0.session.positionMs)). Dipash finds its own stream with this device's accounts." } ?? "")
        }
    }

    private func start(_ s: PlaybackSession) {
        guard let imdb = s.imdbId else { return }
        let parts = s.title.components(separatedBy: " · ")
        let isEp = s.season != nil
        let t = Title(id: imdb, type: isEp ? .series : .movie, name: parts.first ?? s.title,
                      poster: "https://images.metahub.space/poster/medium/\(imdb)/img",
                      background: "https://images.metahub.space/background/medium/\(imdb)/img")
        let ep = isEp ? Episode(id: s.contentId, season: s.season ?? 1, number: s.episode ?? 1, name: parts.count > 2 ? parts[2] : "Episode \(s.episode ?? 1)") : nil
        play.play(PlayTarget(title: t, episode: ep), app: app)
    }

    private func clock(_ ms: Int64) -> String {
        let s = Int(max(0, ms / 1000))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }
}

/// A genre chip on a title page opens this: the most popular films or series in that genre.
struct GenreLink: Hashable { let type: TitleType; let genre: String }

struct GenreView: View {
    let link: GenreLink
    @State private var items: [Title] = []
    @State private var loading = false
    @State private var more = true
    @State private var error: String?
    private let columns = [GridItem(.adaptive(minimum: 108), spacing: 12)]

    private var choice: CatalogChoice { Browse.choices(link.type, addons: [])[0] }

    var body: some View {
        ScrollView {
            LazyVGrid(columns: columns, spacing: 18) {
                ForEach(items) { t in
                    NavigationLink(value: t) { PosterCard(title: t, width: 108) }.buttonStyle(.plain)
                        .onAppear { if t.id == items.last?.id { Task { await load() } } }
                }
            }
            .padding(20)
            if loading { ProgressView().padding() }
            if let e = error, items.isEmpty { Text(e).foregroundStyle(Theme.secondary).padding() }
        }
        .background(Theme.background)
        .navigationTitle("\(link.genre) \(link.type == .movie ? "films" : "series")")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        .task { if items.isEmpty { await load() } }
    }

    private func load() async {
        guard !loading, more else { return }
        loading = true
        defer { loading = false }
        do {
            let page = try await Browse.page(choice, type: link.type, genre: link.genre, year: nil, skip: items.count)
            let known = Set(items.map(\.id))
            let fresh = page.filter { !known.contains($0.id) }
            items += fresh
            more = !fresh.isEmpty
        } catch { self.error = error.localizedDescription; more = false }
    }
}
