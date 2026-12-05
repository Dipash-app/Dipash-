import SwiftUI

struct DetailsView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let title: Title
    @State private var details: TitleDetails?
    @State private var error: String?
    @State private var season = 1

    private var t: Title { details?.title ?? title }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                header
                actions.padding(.horizontal, 20)
                if let o = t.overview { Text(o).font(.body).foregroundStyle(Theme.text.opacity(0.9)).padding(.horizontal, 20) }
                if !t.genres.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack { ForEach(t.genres, id: \.self) { Chip(text: $0) } }.padding(.horizontal, 20)
                    }
                }
                if let d = details {
                    if !d.directors.isEmpty { credit("Director", d.directors.joined(separator: ", ")) }
                    if !d.cast.isEmpty { credit("Cast", d.cast.joined(separator: ", ")) }
                    if !d.episodes.isEmpty { episodes(d) }
                } else if let e = error {
                    Text(e).foregroundStyle(Theme.secondary).padding(.horizontal, 20)
                } else {
                    ProgressView().frame(maxWidth: .infinity).padding(.top, 20)
                }
            }
            .padding(.bottom, 40)
        }
        .background(Theme.background)
        .ignoresSafeArea(edges: .top)
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
    }

    private var header: some View {
        ZStack(alignment: .bottom) {
            Artwork(url: t.background ?? t.poster, fallback: "").frame(height: 420).frame(maxWidth: .infinity)
            LinearGradient(colors: [.clear, Theme.background], startPoint: .center, endPoint: .bottom)
            VStack(spacing: 8) {
                if let logo = t.logo, let u = URL(string: logo) {
                    AsyncImage(url: u) { img in img.resizable().scaledToFit() } placeholder: { Text(t.name).font(Theme.display(30)).foregroundStyle(Theme.text) }
                        .frame(maxWidth: 260, maxHeight: 100)
                } else {
                    Text(t.name).font(Theme.display(30)).foregroundStyle(Theme.text).multilineTextAlignment(.center)
                }
                Text([t.year, details?.runtime, t.rating.map { String(format: "★ %.1f", $0) }].compactMap { $0 }.joined(separator: "  ·  "))
                    .font(.footnote).foregroundStyle(Theme.secondary)
            }
            .padding(.horizontal, 20)
        }
    }

    /// For a series: resume an unfinished episode, else the one after the last watched, else the first.
    private var nextEpisode: Episode? {
        guard let eps = details?.episodes.filter({ $0.season > 0 }), !eps.isEmpty else { return nil }
        let keyOf: (Episode) -> String = { "\(t.id):\($0.season):\($0.number)" }
        if let p = app.library.progress.values.filter({ $0.key.hasPrefix(t.id + ":") }).max(by: { $0.updatedAt < $1.updatedAt }),
           let i = eps.firstIndex(where: { keyOf($0) == p.key }) {
            return p.finished ? (i + 1 < eps.count ? eps[i + 1] : eps[i]) : eps[i]
        }
        return eps.first
    }

    private var actions: some View {
        HStack(spacing: 10) {
            let ep = t.type == .series ? nextEpisode : nil
            let resuming = app.library.resumeMs(PlayTarget(title: t, episode: ep).key) != nil
            Button {
                play.play(PlayTarget(title: t, episode: ep), app: app)
            } label: {
                Label(ep.map { (resuming ? "Resume " : "Play ") + $0.label } ?? (resuming ? "Resume" : "Play"), systemImage: "play.fill")
                    .font(.headline).frame(maxWidth: .infinity).padding(.vertical, 13)
                    .background(Theme.gold, in: RoundedRectangle(cornerRadius: 14, style: .continuous)).foregroundStyle(.black)
            }
            .disabled(t.type == .series && ep == nil)
            Button { play.showSources(PlayTarget(title: t, episode: ep), app: app) } label: {
                Image(systemName: "list.bullet").font(.headline).frame(width: 50, height: 48)
                    .background(Theme.surfaceHigh, in: RoundedRectangle(cornerRadius: 14, style: .continuous)).foregroundStyle(Theme.text)
            }
            .accessibilityLabel("Sources")
            .disabled(t.type == .series && ep == nil)
            Button { app.toggleWatchlist(t) } label: {
                Image(systemName: app.inWatchlist(t) ? "bookmark.fill" : "bookmark").font(.headline).frame(width: 50, height: 48)
                    .background(Theme.surfaceHigh, in: RoundedRectangle(cornerRadius: 14, style: .continuous)).foregroundStyle(Theme.gold)
            }
            .accessibilityLabel(app.inWatchlist(t) ? "Remove from watchlist" : "Add to watchlist")
        }
    }

    private func credit(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label).font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
            Text(value).font(.subheadline).foregroundStyle(Theme.text)
        }
        .padding(.horizontal, 20)
    }

    private func episodes(_ d: TitleDetails) -> some View {
        let watched = app.library.watchedEpisodes(t.id)
        return VStack(alignment: .leading, spacing: 12) {
            Text("Episodes").font(.title3.weight(.semibold)).foregroundStyle(Theme.text).padding(.horizontal, 20)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack {
                    ForEach(d.seasons, id: \.self) { n in
                        Button { season = n } label: { Chip(text: n == 0 ? "Specials" : "Season \(n)", selected: n == season) }.buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 20)
            }
            LazyVStack(spacing: 12) {
                ForEach(d.episodes.filter { $0.season == season }) { e in
                    let key = "\(t.id):\(e.season):\(e.number)"
                    Button { play.play(PlayTarget(title: t, episode: e), app: app) } label: {
                        EpisodeRow(episode: e, watched: watched.contains(key), progress: app.library.progress[key]?.fraction)
                    }
                    .buttonStyle(.plain)
                    .contextMenu {
                        Button { play.showSources(PlayTarget(title: t, episode: e), app: app) } label: { Label("Choose a source", systemImage: "list.bullet") }
                        Button { play.play(PlayTarget(title: t, episode: e), app: app) } label: { Label("Play", systemImage: "play.fill") }
                    }
                }
            }
            .padding(.horizontal, 20)
        }
    }

    private func load() async {
        guard details == nil else { return }
        do {
            let d = try await Cinemeta.details(title.type, title.id)
            details = d
            if let n = nextEpisode?.season { season = n } else if let first = d.seasons.first { season = first }
        } catch {
            self.error = error.localizedDescription
        }
    }
}

struct EpisodeRow: View {
    let episode: Episode
    let watched: Bool
    let progress: Double?

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            ZStack(alignment: .bottomLeading) {
                Artwork(url: episode.thumbnail, fallback: episode.label).frame(width: 140, height: 79)
                if let p = progress, p > 0, !watched {
                    GeometryReader { g in
                        Rectangle().fill(Theme.gold).frame(width: g.size.width * p, height: 3).frame(maxHeight: .infinity, alignment: .bottom)
                    }
                }
                if watched {
                    Image(systemName: "checkmark.circle.fill").foregroundStyle(Theme.gold).padding(6)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                }
            }
            .frame(width: 140, height: 79)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            VStack(alignment: .leading, spacing: 3) {
                Text("\(episode.number). \(episode.name)").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(2)
                if let r = episode.released { Text(r).font(.caption).foregroundStyle(Theme.secondary) }
                if let o = episode.overview { Text(o).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2) }
            }
            Spacer(minLength: 0)
        }
        .contentShape(Rectangle())
    }
}
