import SwiftUI

struct DetailsView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let title: Title
    @State private var details: TitleDetails?
    @State private var error: String?
    @State private var season = 1
    @State private var cast: [Person] = []
    @State private var directors: [Person] = []
    @State private var ageRating: ContentRating?
    @State private var creditScenes: CreditScenes?
    @State private var scores: [ExternalRating] = []
    @State private var scoreNote: String?
    @State private var recommendations: [TmdbRef] = []
    @State private var similar: [TmdbRef] = []

    private var t: Title { details?.title ?? title }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                header
                actions.padding(.horizontal, 20)
                if !scores.isEmpty { scoreRow }
                else if let n = scoreNote { Text(n).font(.caption).foregroundStyle(Theme.secondary).padding(.horizontal, 20) }
                if let r = ageRating { ageLine(r).padding(.horizontal, 20) }
                if let cs = creditScenes, t.type == .movie {
                    Label(cs.line, systemImage: "star.fill").font(.footnote.weight(.semibold)).foregroundStyle(Theme.gold).padding(.horizontal, 20)
                }
                if let o = t.overview { Text(o).font(.body).foregroundStyle(Theme.text.opacity(0.9)).padding(.horizontal, 20) }
                if !t.genres.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack {
                            ForEach(t.genres, id: \.self) { g in
                                // Only genres the catalog can list open a page; others stay plain labels.
                                if Browse.choices(t.type, addons: [])[0].genres.contains(g) {
                                    NavigationLink(value: GenreLink(type: t.type, genre: g)) { Chip(text: g) }.buttonStyle(.plain)
                                } else { Chip(text: g) }
                            }
                        }.padding(.horizontal, 20)
                    }
                }
                if let d = details {
                    let crew = !directors.isEmpty ? directors : d.directors.enumerated().map { Person(id: -1 - $0.offset, name: $0.element, role: t.type == .series ? "Creator" : "Director", photo: nil) }
                    let actors = !cast.isEmpty ? cast : d.cast.enumerated().map { Person(id: -100 - $0.offset, name: $0.element, role: nil, photo: nil) }
                    // Directors and makers in one row, the cast in another.
                    if !crew.isEmpty { people("Directors & makers", crew, hint: true) }
                    if !actors.isEmpty { people("Cast", actors, hint: crew.isEmpty) }
                    if !d.episodes.isEmpty { episodes(d) }
                    if !recommendations.isEmpty { refRow("Recommended", recommendations) }
                    if !similar.isEmpty { refRow("More like this", similar) }
                } else if let e = error {
                    Text(e).foregroundStyle(Theme.secondary).padding(.horizontal, 20)
                } else {
                    ProgressView().frame(maxWidth: .infinity).padding(.top, 20)
                }
            }
            .padding(.bottom, 40)
            // Exactly as wide as the screen: a wide picture or row can never push text off the right edge.
            .containerRelativeFrame(.horizontal)
            .clipped()
        }
        .background(Theme.background)
        .ignoresSafeArea(edges: .top)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        .task { await load() }
        .task(id: app.tmdbConnected) { await loadPeople() }
        .task(id: app.mdbListConnected) { await loadScores() }
    }

    private var header: some View {
        ZStack(alignment: .bottom) {
            Artwork(url: t.background, alt: t.poster, fallback: "", alignment: .top)
                .frame(height: UIDevice.current.userInterfaceIdiom == .pad ? 560 : 440)
                .frame(maxWidth: .infinity)
            LinearGradient(colors: [.clear, Theme.background], startPoint: .center, endPoint: .bottom)
            VStack(spacing: 8) {
                if let logo = t.logo, let u = URL(string: logo) {
                    AsyncImage(url: u) { phase in
                        if case .success(let img) = phase { img.resizable().scaledToFit() }
                        else { Text(t.name).font(Theme.display(30)).foregroundStyle(Theme.text).multilineTextAlignment(.center) }
                    }
                    .frame(maxWidth: 280, maxHeight: 100)
                } else {
                    Text(t.name).font(Theme.display(30)).foregroundStyle(Theme.text).multilineTextAlignment(.center)
                }
                Text([t.year, details?.runtime, t.rating.map { String(format: "★ %.1f", $0) }].compactMap { $0 }.joined(separator: "  ·  "))
                    .font(.footnote).foregroundStyle(Theme.secondary)
            }
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 20)
            .padding(.bottom, 6)
        }
        .clipped()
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
            Menu {
                Button { app.toggleFavourite(t) } label: {
                    Label(app.isFavourite(t) ? "Remove from favourites" : "Add to favourites", systemImage: app.isFavourite(t) ? "heart.slash" : "heart")
                }
                if t.type == .movie && t.isImdb {
                    let watched = app.library.progress[t.id]?.finished == true
                    Button { app.setWatched(key: t.id, title: t, episodeLine: nil, watched: !watched) } label: {
                        Label(watched ? "Mark as not watched" : "Mark as watched", systemImage: watched ? "eye.slash" : "checkmark.circle")
                    }
                }
            } label: {
                Image(systemName: app.isFavourite(t) ? "heart.fill" : "ellipsis").font(.headline).frame(width: 50, height: 48)
                    .background(Theme.surfaceHigh, in: RoundedRectangle(cornerRadius: 14, style: .continuous)).foregroundStyle(Theme.gold)
            }
            .accessibilityLabel("More: favourite, watched")
        }
    }

    /// TMDB recommendations or similar titles; tapping opens their page.
    private func refRow(_ heading: String, _ list: [TmdbRef]) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(heading).font(.title3.weight(.semibold)).foregroundStyle(Theme.text).padding(.horizontal, 20)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(list) { r in NavigationLink(value: r) { RefPosterCard(ref: r, width: 108) }.buttonStyle(.plain) }
                }
                .padding(.horizontal, 20)
            }
        }
    }

    /// People as boxes in a row that swipes sideways, with photos when a TMDB key is added. Boxes open the
    /// person's page only then.
    private func people(_ heading: String, _ list: [Person], hint: Bool) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(heading).font(.title3.weight(.semibold)).foregroundStyle(Theme.text)
                Spacer()
                if hint && !app.tmdbConnected { Text("Photos: add a TMDB key in Settings").font(.caption).foregroundStyle(Theme.secondary) }
            }
            .padding(.horizontal, 20)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 10) {
                    ForEach(Array(list.enumerated()), id: \.offset) { _, p in
                        if p.id >= 0 && app.tmdbConnected {
                            NavigationLink(value: p) { PersonCard(person: p) }.buttonStyle(.plain)
                        } else {
                            PersonCard(person: p)
                        }
                    }
                }
                .padding(.horizontal, 20)
            }
        }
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
                    HStack(alignment: .center, spacing: 6) {
                        Button { play.play(PlayTarget(title: t, episode: e), app: app) } label: {
                            EpisodeRow(episode: e, watched: watched.contains(key), progress: app.library.progress[key]?.fraction,
                                       hidden: spoiler(e, in: d, watched: watched))
                        }
                        .buttonStyle(.plain)
                        Button { play.showSources(PlayTarget(title: t, episode: e), app: app) } label: {
                            Image(systemName: "list.bullet").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                                .frame(width: 40, height: 40)
                                .background(Theme.surfaceHigh, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Sources for \(e.label)")
                    }
                    .contextMenu {
                        Button { play.showSources(PlayTarget(title: t, episode: e), app: app) } label: { Label("Choose a source", systemImage: "list.bullet") }
                        Button { play.play(PlayTarget(title: t, episode: e), app: app) } label: { Label("Play", systemImage: "play.fill") }
                        let seen = watched.contains(key)
                        Button { app.setWatched(key: key, title: t, episodeLine: "\(e.label) · \(e.name)", watched: !seen) } label: {
                            Label(seen ? "Mark as not watched" : "Mark as watched", systemImage: seen ? "eye.slash" : "checkmark.circle")
                        }
                    }
                }
            }
            .padding(.horizontal, 20)
        }
    }

    /// Safe Story Mode: episodes after the one you're up to keep their names, pictures and descriptions hidden.
    private func spoiler(_ e: Episode, in d: TitleDetails, watched: Set<String>) -> Bool {
        guard app.settings.safeStory, e.season > 0 else { return false }
        if watched.contains("\(t.id):\(e.season):\(e.number)") { return false }
        guard let next = nextEpisode else { return false }
        return (e.season, e.number) > (next.season, next.number)
    }

    private func loadPeople() async {
        guard app.tmdbConnected, title.isImdb, cast.isEmpty else { return }
        if let e = try? await app.tmdb.extras(imdb: title.id, type: title.type) {
            cast = e.cast
            directors = e.directors
            ageRating = e.rating
            creditScenes = e.creditScenes
            recommendations = e.recommendations
            similar = e.similar
        }
    }

    private func loadScores() async {
        guard app.mdbListConnected, title.isImdb, scores.isEmpty else { return }
        do { scores = try await app.mdbList.ratings(title.type, title.id); scoreNote = nil }
        catch { scoreNote = error.localizedDescription.contains("daily limit") ? error.localizedDescription : nil }
    }

    /// Scores from the rating sites, one row that swipes sideways.
    private var scoreRow: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(scores, id: \.source) { r in
                    VStack(spacing: 2) {
                        Text(r.display).font(.subheadline.weight(.bold)).foregroundStyle(Theme.text)
                        Text(r.source.short).font(.caption2).foregroundStyle(Theme.secondary)
                    }
                    .padding(.horizontal, 12).padding(.vertical, 7)
                    .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(Theme.secondary.opacity(0.35), lineWidth: 1))
                    .accessibilityElement(children: .combine)
                    .accessibilityLabel("\(r.source.label) \(r.display)")
                }
            }
            .padding(.horizontal, 20)
        }
    }

    private func ageLine(_ r: ContentRating) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            Text(r.code).font(.caption.weight(.heavy)).foregroundStyle(Theme.text)
                .padding(.horizontal, 7).padding(.vertical, 3)
                .overlay(RoundedRectangle(cornerRadius: 5).stroke(Theme.text.opacity(0.7), lineWidth: 1.2))
            Text([r.country, r.reasonLine].compactMap { $0 }.joined(separator: " · ")).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel("Rated \(r.code) in \(r.country)" + (r.reasonLine.map { ", \($0)" } ?? ""))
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
    var hidden = false

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            ZStack(alignment: .bottomLeading) {
                Artwork(url: episode.thumbnail, fallback: episode.label).frame(width: 140, height: 79)
                    .blur(radius: hidden ? 18 : 0)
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
                Text(hidden ? "Episode \(episode.number)" : "\(episode.number). \(episode.name)").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(2)
                if let r = episode.released { Text(r).font(.caption).foregroundStyle(Theme.secondary) }
                if hidden { Text("Hidden until you get here (Safe Story Mode)").font(.caption).foregroundStyle(Theme.secondary) }
                else if let o = episode.overview { Text(o).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2) }
            }
            Spacer(minLength: 0)
        }
        .contentShape(Rectangle())
    }
}
