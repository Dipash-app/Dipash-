import SwiftUI

struct HomeView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @State private var movies: [Title] = []
    @State private var series: [Title] = []
    @State private var topRated: [Title] = []
    @State private var error: String?
    @State private var loaded = false

    var body: some View {
        NavigationStack {
          GeometryReader { geo in
            ScrollView {
                VStack(alignment: .leading, spacing: 28) {
                    ZStack(alignment: .topLeading) {
                        if !movies.isEmpty { HeroCarousel(titles: Array(movies.prefix(8)), topInset: geo.safeAreaInsets.top) }
                        else if !loaded { heroPlaceholder.frame(height: HeroCarousel.height + geo.safeAreaInsets.top) }
                        // The name at the top, over the picture (the picture runs under the status bar and tab bar).
                        Text("Dipash").font(Theme.display(28)).foregroundStyle(Theme.gold)
                            .shadow(color: .black.opacity(0.6), radius: 6)
                            .padding(.leading, 20).padding(.top, geo.safeAreaInsets.top + 4)
                            .accessibilityAddTraits(.isHeader)
                    }
                    if let e = error, movies.isEmpty {
                        VStack(spacing: 10) {
                            Text("Couldn't load the catalog").font(.headline).foregroundStyle(Theme.text)
                            Text(e).font(.footnote).foregroundStyle(Theme.secondary)
                            Button("Try again") { Task { await load() } }.buttonStyle(.borderedProminent)
                        }
                        .frame(maxWidth: .infinity).padding(.top, 80)
                    }
                    let cont = app.library.continueWatching
                    if !cont.isEmpty { ContinueRow(items: cont) }
                    if !app.library.watchlist.isEmpty { PosterRow(title: "Your watchlist", titles: app.library.watchlist) }
                    if movies.count > 8 { PosterRow(title: "Popular films", titles: Array(movies.dropFirst(8))) }
                    if !series.isEmpty { PosterRow(title: "Popular series", titles: series) }
                    if !topRated.isEmpty { PosterRow(title: "All-time greats", titles: topRated) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.bottom, 32)
            }
            .background(Theme.background)
            .ignoresSafeArea(edges: .top)
          }
            .titleDestinations()
            .task { if !loaded { await load() } }
            .refreshable { await load() }
            .toolbar(.hidden, for: .navigationBar)
        }
    }

    private var heroPlaceholder: some View {
        Rectangle().fill(Theme.surface)
    }

    private func load() async {
        error = nil
        async let m = Cinemeta.catalog(.movie)
        async let s = Cinemeta.catalog(.series)
        async let r = Cinemeta.catalog(.movie, .imdbRating)
        do {
            let (mm, ss) = try await (m, s)
            movies = mm; series = ss
            topRated = (try? await r) ?? []
        } catch {
            self.error = error.localizedDescription
        }
        loaded = true
    }
}

/// The top of Home: eight films that slide by themselves every 7 seconds (unless turned off) and can be swiped.
/// It stops while a film plays or the app is in the background.
struct HeroCarousel: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.scenePhase) private var phase
    let titles: [Title]
    /// Status bar (and iPad tab bar) height: the picture runs under it, the words stay below it.
    var topInset: CGFloat = 0
    @State private var index = 0

    static var height: CGFloat { UIDevice.current.userInterfaceIdiom == .pad ? 600 : 540 }

    var body: some View {
        TabView(selection: $index) {
            ForEach(Array(titles.enumerated()), id: \.element.id) { i, t in
                Hero(title: t).tag(i).ignoresSafeArea()
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .always))
        .indexViewStyle(.page(backgroundDisplayMode: .never))
        .ignoresSafeArea(edges: .top)
        .frame(height: Self.height + topInset)
        .frame(maxWidth: .infinity)
        .task(id: "\(index)|\(phase == .active)|\(play.playing == nil)|\(app.settings.carouselAutoSlide)") {
            guard app.settings.carouselAutoSlide, phase == .active, play.playing == nil, titles.count > 1 else { return }
            try? await Task.sleep(nanoseconds: 7_000_000_000)
            if Task.isCancelled { return }
            withAnimation(.easeInOut(duration: 0.6)) { index = (index + 1) % titles.count }
        }
    }
}

struct Hero: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let title: Title

    var body: some View {
        ZStack(alignment: .bottom) {
            Artwork(url: title.background, alt: title.poster, fallback: "", alignment: .top)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            LinearGradient(colors: [.clear, Theme.background.opacity(0.6), Theme.background], startPoint: .center, endPoint: .bottom)
            VStack(spacing: 12) {
                if let logo = title.logo, let u = URL(string: logo) {
                    AsyncImage(url: u) { phase in
                        if case .success(let img) = phase { img.resizable().scaledToFit() } else { name }
                    }
                    .frame(maxWidth: 300, maxHeight: 110)
                } else {
                    name
                }
                Text([title.year, title.rating.map { String(format: "★ %.1f", $0) }, title.genres.prefix(2).joined(separator: " · ")]
                        .compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: "  ·  "))
                    .font(.footnote).foregroundStyle(Theme.secondary)
                    .multilineTextAlignment(.center)
                HStack(spacing: 12) {
                    Button { play.play(PlayTarget(title: title, episode: nil), app: app) } label: {
                        Label("Play", systemImage: "play.fill").font(.headline).padding(.horizontal, 26).padding(.vertical, 12)
                            .background(Theme.gold, in: Capsule()).foregroundStyle(.black)
                    }
                    NavigationLink(value: title) {
                        Label("Details", systemImage: "info.circle").font(.headline).padding(.horizontal, 20).padding(.vertical, 12)
                            .background(Theme.surfaceHigh.opacity(0.9), in: Capsule()).foregroundStyle(Theme.text)
                    }
                    Button { app.toggleWatchlist(title) } label: {
                        Image(systemName: app.inWatchlist(title) ? "checkmark" : "plus").font(.headline)
                            .frame(width: 46, height: 46)
                            .background(Theme.surfaceHigh.opacity(0.9), in: Circle()).foregroundStyle(Theme.text)
                    }
                    .accessibilityLabel(app.inWatchlist(title) ? "Remove from library" : "Add to library")
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 24)
            .padding(.bottom, 44)
        }
        .clipped()
    }

    private var name: some View {
        Text(title.name).font(Theme.display(34)).foregroundStyle(Theme.text)
            .multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.7)
            .frame(maxWidth: .infinity)
    }
}

struct ContinueRow: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let items: [Progress]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionTitle(text: "Continue watching")
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(spacing: 12) {
                    ForEach(items) { p in
                        Button { resume(p) } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                ZStack(alignment: .bottomLeading) {
                                    Artwork(url: p.title.background, alt: p.title.poster, fallback: p.title.name, alignment: .top)
                                        .frame(width: 240, height: 135)
                                    Rectangle().fill(Theme.gold).frame(width: 240 * p.fraction, height: 3)
                                }
                                .frame(width: 240, height: 135)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                Text(p.title.name).font(.footnote.weight(.medium)).foregroundStyle(Theme.text).lineLimit(1)
                                Text(p.episodeLine ?? "\(max(1, (p.durationMs - p.positionMs) / 60_000)) min left")
                                    .font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
                            }
                            .frame(width: 240, alignment: .leading)
                        }
                        .buttonStyle(.plain)
                        .contextMenu { Button("Remove from Continue", role: .destructive) { app.forget(p.key) } }
                    }
                }
                .padding(.horizontal, 20)
            }
        }
    }

    private func resume(_ p: Progress) {
        let parts = p.key.split(separator: ":")
        var ep: Episode?
        if parts.count == 3, let s = Int(parts[1]), let n = Int(parts[2]) {
            ep = Episode(id: p.key, season: s, number: n, name: p.episodeLine?.components(separatedBy: " · ").dropFirst().joined(separator: " · ") ?? "Episode \(n)")
        }
        play.play(PlayTarget(title: p.title, episode: ep), app: app)
    }
}
