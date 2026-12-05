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
            ScrollView {
                VStack(alignment: .leading, spacing: 28) {
                    if let hero = movies.first { Hero(title: hero) } else if !loaded { heroPlaceholder }
                    if let e = error, movies.isEmpty {
                        VStack(spacing: 10) {
                            Text("Couldn't load the catalog").font(.headline).foregroundStyle(Theme.text)
                            Text(e).font(.footnote).foregroundStyle(Theme.secondary)
                            Button("Try again") { Task { await load() } }.buttonStyle(.borderedProminent)
                        }.frame(maxWidth: .infinity).padding(.top, 80)
                    }
                    let cont = app.library.continueWatching
                    if !cont.isEmpty { ContinueRow(items: cont) }
                    if !app.library.watchlist.isEmpty { PosterRow(title: "Your watchlist", titles: app.library.watchlist) }
                    if !movies.isEmpty { PosterRow(title: "Popular films", titles: Array(movies.dropFirst())) }
                    if !series.isEmpty { PosterRow(title: "Popular series", titles: series) }
                    if !topRated.isEmpty { PosterRow(title: "All-time greats", titles: topRated) }
                }
                .padding(.bottom, 32)
            }
            .background(Theme.background)
            .ignoresSafeArea(edges: .top)
            .titleDestinations()
            .task { if !loaded { await load() } }
            .refreshable { await load() }
            .toolbar(.hidden, for: .navigationBar)
        }
    }

    private var heroPlaceholder: some View {
        Rectangle().fill(Theme.surface).frame(height: 520)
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

struct Hero: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let title: Title

    var body: some View {
        ZStack(alignment: .bottom) {
            Artwork(url: title.background ?? title.poster, fallback: "")
                .frame(height: 540)
                .frame(maxWidth: .infinity)
            LinearGradient(colors: [.clear, Theme.background.opacity(0.6), Theme.background], startPoint: .center, endPoint: .bottom)
            VStack(spacing: 12) {
                if let logo = title.logo, let u = URL(string: logo) {
                    AsyncImage(url: u) { img in img.resizable().scaledToFit() } placeholder: { Text(title.name).font(Theme.display(34)).foregroundStyle(Theme.text) }
                        .frame(maxWidth: 260, maxHeight: 110)
                } else {
                    Text(title.name).font(Theme.display(34)).foregroundStyle(Theme.text).multilineTextAlignment(.center)
                }
                Text([title.year, title.rating.map { String(format: "★ %.1f", $0) }, title.genres.prefix(2).joined(separator: " · ")]
                        .compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: "  ·  "))
                    .font(.footnote).foregroundStyle(Theme.secondary)
                HStack(spacing: 12) {
                    Button { play.play(PlayTarget(title: title, episode: nil), app: app) } label: {
                        Label("Play", systemImage: "play.fill").font(.headline).padding(.horizontal, 26).padding(.vertical, 12)
                            .background(Theme.gold, in: Capsule()).foregroundStyle(.black)
                    }
                    NavigationLink(value: title) {
                        Label("Details", systemImage: "info.circle").font(.headline).padding(.horizontal, 20).padding(.vertical, 12)
                            .background(Theme.surfaceHigh.opacity(0.9), in: Capsule()).foregroundStyle(Theme.text)
                    }
                }
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 8)
        }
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
                                    Artwork(url: p.title.background ?? p.title.poster, fallback: p.title.name)
                                        .frame(width: 240, height: 135)
                                    GeometryReader { g in
                                        Rectangle().fill(Theme.gold).frame(width: g.size.width * p.fraction, height: 3)
                                            .frame(maxHeight: .infinity, alignment: .bottom)
                                    }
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
