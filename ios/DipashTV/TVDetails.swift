import SwiftUI

/// A title's page on the TV: artwork, what it is, Play (or Resume) and Sources; seasons and episodes for series.
struct TVDetailsView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let title: Title
    @State private var details: TitleDetails?
    /// A title only TMDB knows ("tmdb:movie:603", from Discover or a person's page), opened through its IMDb id.
    @State private var resolved: Title?
    /// A TMDB-only title with no IMDb id: shown from TMDB's details, and said plainly why it can't play.
    @State private var tmdbOnlyNote: String?
    /// With a TMDB key: cast with photos (each opens their page) and titles like this one.
    @State private var extras: TmdbTitleExtras?
    @State private var error: String?
    @State private var season = 1
    @FocusState private var playFocused: Bool
    /// Batch E: Wikidata photos for people TMDB has none for; Connections; Behind the film.
    @State private var wikiPhotos: [Int: String] = [:]
    @State private var together: [TogetherItem]?
    @State private var connLoading = false
    @State private var connNote: String?
    @State private var behindOpen = false
    @State private var behind: FilmFacts?
    @State private var behindLoading = false
    @State private var behindError: String?
    /// Cinema Journal on TV: Beyond the Frame material and Before You Watch's facts (the phone Journal's requests).
    @StateObject private var frame = TVFrameModel()

    private var t: Title { details?.title ?? resolved ?? title }

    var body: some View {
        ZStack(alignment: .topLeading) {
            Artwork(url: t.background ?? t.poster, fallback: t.name, requestWidth: ImageUrls.backdrop, maxPixels: 1920)
                .ignoresSafeArea()
                .overlay(LinearGradient(colors: [Theme.background.opacity(0.95), Theme.background.opacity(0.55), .clear], startPoint: .leading, endPoint: .trailing).ignoresSafeArea())
                .overlay(LinearGradient(colors: [.clear, Theme.background], startPoint: .center, endPoint: .bottom).ignoresSafeArea())
            ScrollView(.vertical) {
                VStack(alignment: .leading, spacing: 40) {
                    Group {
                        if Theme.journal {
                            // Cinema Journal on TV: the same page, buttons and rows, set like a film journal.
                            journalHeader
                            if let d = details { journalArticle(d) }
                        } else {
                            header
                        }
                        if let d = details, t.type == .series, !d.episodes.isEmpty { episodes(d) }
                        if let e = error, details == nil { Text(e).foregroundStyle(Theme.secondary) }
                        if let n = tmdbOnlyNote { Text(n).font(.callout).foregroundStyle(Theme.secondary) }
                        if t.isImdb, details != nil { behindTheFilm }
                    }
                    .padding(.horizontal, 80)
                    if let ex = extras { more(ex) }
                }
                .padding(.vertical, 60)
            }
        }
        .task { await load() }
        .task(id: "\(Theme.journal)|\(t.id)") {
            if Theme.journal && t.isImdb { await frame.load(t, app: app, full: false) }
        }
        .onAppear { playFocused = true }
    }

    // ---------- Cinema Journal on TV ----------

    /// The kicker, the title in the display face (no logo), genres in small capitals, the facts and the brass buttons.
    private var journalHeader: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVJKicker(TVJ.kicker(series: t.type == .series))
            Text(t.name).font(Theme.display(80)).foregroundStyle(Theme.text).lineLimit(2).minimumScaleFactor(0.6)
                .frame(maxWidth: 1300, alignment: .leading).padding(.top, 10)
            let genres = t.genres.prefix(3).joined(separator: " · ")
            if !genres.isEmpty { TVJKicker(genres, color: Theme.secondary, size: 18).padding(.top, 14) }
            HStack(spacing: 18) {
                if !journalFacts.isEmpty { Text(journalFacts).font(Theme.ui(24, .medium)).foregroundStyle(Theme.text.opacity(0.85)) }
                if let c = frame.tmdb?.rating?.code ?? extras?.rating?.code {
                    Text(c).font(Theme.ui(20, .bold)).foregroundStyle(Theme.text)
                        .padding(.horizontal, 10).padding(.vertical, 4)
                        .overlay(RoundedRectangle(cornerRadius: 3).stroke(Theme.text.opacity(0.6), lineWidth: 1.5))
                }
            }
            .padding(.top, 12)
            HStack(spacing: 22) {
                if let target = playTarget {
                    let resume = app.resumeMs(target.key)
                    Button { play.play(target, app: app) } label: {
                        Text(TVJournalPlan.playLabel(movie: t.type == .movie, episode: target.episode, resume: resume > 0))
                    }
                    .buttonStyle(TVJButtonStyle(kind: .filled))
                    .focused($playFocused)
                    Button { play.showSources(target, app: app) } label: { Text("SOURCES") }
                        .buttonStyle(TVJButtonStyle(kind: .plain))
                }
                if t.tmdbRef == nil {
                    Button { app.toggleWatchlist(t) } label: { Text(app.inWatchlist(t) ? "SAVED ✓" : "SAVE") }
                        .buttonStyle(TVJButtonStyle(kind: .plain))
                    // Favourites (Android TV's heart; the same store as the iPhone's, in backups and Send my setup).
                    Button { app.toggleFavourite(t) } label: { Text(app.isFavourite(t) ? "FAVOURITE ♥" : "FAVOURITE ♡") }
                        .buttonStyle(TVJButtonStyle(kind: .plain))
                        .accessibilityLabel(app.isFavourite(t) ? "Favourite" : "Add to favourites")
                }
            }
            .padding(.top, 30)
            .focusSection()
        }
        .padding(.top, 60)
    }

    private var journalFacts: String {
        let seasons = details?.seasons.filter { $0 > 0 }.count ?? 0
        return [t.year, details?.runtime, t.type == .series && seasons > 0 ? "\(seasons) season\(seasons == 1 ? "" : "s")" : nil]
            .compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: "  ·  ")
    }

    /// Before You Watch for a film not watched yet (only with a few real lines).
    private var beforeYouWatch: BeforeYouWatch? {
        guard t.isImdb, t.type == .movie, !tvFrameWatched(app, t) else { return nil }
        let b = BeforeYouWatch.build(title: t, runtime: details?.runtime, certification: frame.tmdb?.rating, keywords: frame.tmdb?.keywords ?? [],
                                     originalLanguage: frame.tmdb?.originalLanguage, collection: frame.collection, selfTmdbId: frame.tmdb?.tmdbId,
                                     ratings: frame.ratings, frame: frame.article, signature: frame.signature)
        return b.worthShowing ? b : nil
    }

    /// Under the buttons: the story as an article's opening, DIRECTED BY, and on the right Before You Watch and the
    /// way into Beyond the Frame; then the Rabbit Hole. Each part shows only with real material.
    @ViewBuilder private func journalArticle(_ d: TitleDetails) -> some View {
        let before = beforeYouWatch
        let article = frame.article.flatMap { $0.worthShowing ? $0 : nil }
        HStack(alignment: .top, spacing: 70) {
            VStack(alignment: .leading, spacing: 0) {
                if let o = t.overview, !o.isEmpty { TVJIntro(overview: o) }
                journalDirectors(d)
                if t.isImdb {
                    NavigationLink(value: TVRabbitLink(title: t)) { Text("DOWN THE RABBIT HOLE  →") }
                        .buttonStyle(TVJButtonStyle(kind: .link))
                        .padding(.leading, -30).padding(.top, 24)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if before != nil || article != nil {
                VStack(alignment: .leading, spacing: 30) {
                    if let b = before { TVBeforeYouWatch(b: b) }
                    if let a = article { TVFrameEntry(title: t, article: a, watched: tvFrameWatched(app, t)) }
                }
                .frame(width: 680, alignment: .leading)
            }
        }
        .focusSection()
    }

    /// DIRECTED BY over the names; a name opens the person's page when TMDB knows who they are.
    @ViewBuilder private func journalDirectors(_ d: TitleDetails) -> some View {
        let names = Array(d.directors.prefix(3))
        if !names.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                TVJKicker("Directed by", color: Theme.secondary)
                HStack(spacing: 10) {
                    ForEach(names, id: \.self) { name in
                        if let p = extras?.crew.first(where: { $0.id > 0 && $0.name == name && ($0.role ?? "").contains("Director") }) {
                            NavigationLink(value: Person(id: p.id, name: p.name, role: "Director", photo: p.photo)) {
                                Text(name).font(Theme.display(36)).foregroundStyle(Theme.text).padding(.horizontal, 12).padding(.vertical, 6)
                            }
                            .buttonStyle(TVJBlockStyle(corner: 4))
                        } else {
                            Text(name).font(Theme.display(36)).foregroundStyle(Theme.text).padding(.horizontal, 12).padding(.vertical, 6)
                        }
                    }
                }
                .padding(.leading, -12)
            }
            .padding(.top, 30)
        }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 20) {
            TVLogo(title: t, width: 560, height: 170, size: 66)
            Text(meta).font(.callout).foregroundStyle(Theme.secondary)
            if let o = t.overview {
                Text(o).font(.callout).foregroundStyle(Theme.text.opacity(0.9)).lineLimit(5).frame(maxWidth: 1000, alignment: .leading)
            }
            if let d = details, !d.cast.isEmpty, (extras?.cast ?? []).isEmpty {
                Text("With " + d.cast.prefix(4).joined(separator: ", ")).font(.caption).foregroundStyle(Theme.secondary)
            }
            HStack(spacing: 24) {
                if let target = playTarget {
                    let resume = app.resumeMs(target.key)
                    Button { play.play(target, app: app) } label: {
                        Label(playLabel(target, resume: resume), systemImage: "play.fill")
                    }
                    .focused($playFocused)
                    Button { play.showSources(target, app: app) } label: { Label("Sources", systemImage: "list.bullet") }
                }
                if t.tmdbRef == nil {
                    Button { app.toggleWatchlist(t) } label: {
                        Label(app.inWatchlist(t) ? "In Watchlist" : "Watchlist", systemImage: app.inWatchlist(t) ? "checkmark" : "plus")
                    }
                    // Favourites: Android TV's heart and words, the same store as the iPhone's.
                    Button { app.toggleFavourite(t) } label: {
                        Label(app.isFavourite(t) ? "Favourite" : "Add to favourites", systemImage: app.isFavourite(t) ? "heart.fill" : "heart")
                    }
                }
            }
            .padding(.top, 10)
            .focusSection()
        }
    }

    private var meta: String {
        let seasons = details?.seasons.filter { $0 > 0 }.count ?? 0
        return [t.year, details?.runtime, t.type == .series && seasons > 0 ? "\(seasons) season\(seasons == 1 ? "" : "s")" : nil,
                t.rating.map { String(format: "★ %.1f", $0) }, t.genres.prefix(3).joined(separator: ", ")]
            .compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: "  ·  ")
    }

    /// Films play themselves; for a series, the next episode to watch (or the first). Nothing until a TMDB-only
    /// title has its IMDb id (add-ons don't know TMDB ids).
    private var playTarget: PlayTarget? {
        if t.tmdbRef != nil { return nil }
        if t.type == .movie { return PlayTarget(title: t, episode: nil) }
        guard let d = details, !d.episodes.isEmpty else { return nil }
        let entries = app.library.progress.values.filter { $0.key.hasPrefix(d.title.id + ":") }
        let ep = NextUp.pick(d.episodes, Array(entries), today: NextUp.today())?.episode ?? d.episodes.first { $0.season > 0 } ?? d.episodes[0]
        return PlayTarget(title: t, episode: ep)
    }

    private func playLabel(_ target: PlayTarget, resume: Int64) -> String {
        let what = target.episode.map { " \($0.label)" } ?? ""
        return (resume > 0 ? "Resume" : "Play") + what
    }

    private func episodes(_ d: TitleDetails) -> some View {
        let watched = app.library.watchedEpisodes(d.title.id)
        // Cinema Journal: Safe Story Mode hides later episodes' pictures and names (as on the phone).
        let hidden = Theme.journal ? safeHidden(d, watched: watched) : []
        return VStack(alignment: .leading, spacing: 24) {
            if Theme.journal { TVJHeading(kicker: "The episodes", title: season == 0 ? "Specials" : "Season \(season)", edge: 0) }
            ScrollView(.horizontal) {
                HStack(spacing: 20) {
                    ForEach(d.seasons, id: \.self) { s in
                        Button { season = s } label: {
                            Text(s == 0 ? "Specials" : "Season \(s)").fontWeight(season == s ? .bold : .regular)
                        }
                        .tint(season == s ? Theme.gold : nil)
                    }
                }
                .padding(.vertical, 16)
            }
            .scrollClipDisabled()
            .focusSection()
            ScrollView(.horizontal) {
                LazyHStack(alignment: .top, spacing: 40) {
                    ForEach(d.episodes.filter { $0.season == season }) { e in
                        let target = PlayTarget(title: t, episode: e)
                        let veiled = hidden.contains(EpisodeKey(season: e.season, number: e.number))
                        TVWideCard(image: veiled ? t.background : (e.thumbnail ?? t.background), name: veiled ? "Episode \(e.number)" : "\(e.number). \(e.name)",
                                   line: watched.contains(target.key) ? "Watched" : e.released.map { String($0.prefix(10)) },
                                   fraction: progressFraction(target.key)) {
                            play.play(target, app: app)
                        }
                    }
                }
                .padding(.vertical, 24)
            }
            .scrollClipDisabled()
            .focusSection()
        }
    }

    private func safeHidden(_ d: TitleDetails, watched: Set<String>) -> Set<EpisodeKey> {
        guard app.settings.safeStory else { return [] }
        let keys = Set(watched.compactMap { NextUp.parts($0).map { EpisodeKey(season: $0.0, number: $0.1) } })
        return SafeStory.hidden(d.episodes, watched: keys)
    }

    private func progressFraction(_ key: String) -> Double? {
        guard let p = app.library.progress[key], !p.finished, p.positionMs > 30_000 else { return nil }
        return p.fraction
    }

    /// Cinemeta knows IMDb ids; titles from add-on catalogs get details from the add-on itself (as on iPhone).
    /// TMDB-only titles find their IMDb id first (RefDetailsView on iPhone).
    private func load() async {
        guard details == nil else { return }
        do {
            var base = title
            if let ref = title.tmdbRef {
                guard app.tmdbConnected else { throw DipashError.message("Add your TMDB key in Settings to open this title.") }
                if let imdb = try? await app.tmdb.imdbId(ref), imdb.hasPrefix("tt") {
                    base = Title(id: imdb, type: ref.type, name: ref.name, poster: ref.poster ?? "https://images.metahub.space/poster/medium/\(imdb)/img",
                                 background: "https://images.metahub.space/background/medium/\(imdb)/img",
                                 logo: "https://images.metahub.space/logo/medium/\(imdb)/img", year: ref.year)
                    resolved = base
                } else {
                    // No IMDb id on TMDB (as Android's Details): TMDB's own details, so the page opens instead of
                    // dead-ending. The add-ons look streams up by IMDb id, so it can't be played from here.
                    let d = try await app.tmdb.details(ref.type, tmdbId: ref.tmdbId)
                    details = d
                    tmdbOnlyNote = "TMDB has no IMDb id for this title, so your add-ons can't look up streams for it."
                    if extras == nil { extras = try? await app.tmdb.titleExtras(type: ref.type, tmdbId: ref.tmdbId) }
                    return
                }
            }
            let d: TitleDetails
            if base.isImdb {
                do { d = try await Cinemeta.details(base.type, base.id) }
                catch {
                    guard let a = try? await AddonCatalogs.details(app.addons, type: base.type, id: base.id) else { throw error }
                    d = a
                }
            } else {
                d = try await AddonCatalogs.details(app.addons, type: base.type, id: base.id)
            }
            details = d
            let entries = app.library.progress.values.filter { $0.key.hasPrefix(d.title.id + ":") }
            if let n = NextUp.pick(d.episodes, Array(entries), today: NextUp.today())?.episode.season { season = n }
            else if let first = d.seasons.first { season = first }
            // The same TMDB request the iPhone's title page makes.
            if app.tmdbConnected, base.isImdb, extras == nil {
                extras = try? await app.tmdb.titleExtras(imdb: base.id, type: base.type)
                if let ex = extras {
                    // One Wikidata request for the people without a TMDB photo (cached 30 days).
                    let missing = (ex.cast.prefix(20) + ex.crew).filter { $0.photo == nil && $0.id > 0 }.map(\.id)
                    if !missing.isEmpty { wikiPhotos = await app.wikidata.photos(for: missing) }
                }
            }
        } catch {
            self.error = error.localizedDescription
        }
    }

    /// Cast (each opens their page), then recommendations and similar titles.
    @ViewBuilder private func more(_ ex: TmdbTitleExtras) -> some View {
        if !ex.cast.isEmpty {
            TVRow(heading: "Cast") {
                ForEach(Array(withWikiPhotos(Array(ex.cast.prefix(20))).enumerated()), id: \.offset) { _, p in TVPersonCard(person: p) }
            }
        }
        let makers = Tmdb.makers(withWikiPhotos(ex.crew))
        if !makers.isEmpty {
            TVRow(heading: "Made by") {
                ForEach(Array(makers.prefix(12).enumerated()), id: \.offset) { _, p in TVPersonCard(person: p) }
            }
        }
        connections(ex)
        if !ex.recommendations.isEmpty {
            TVRow(heading: "Recommendations") { ForEach(ex.recommendations) { TVPosterLink(title: $0) } }
        }
        if !ex.similar.isEmpty {
            TVRow(heading: "More like this") { ForEach(ex.similar) { TVPosterLink(title: $0) } }
        }
    }

    // ---------- Batch E ----------

    private func withWikiPhotos(_ list: [Person]) -> [Person] {
        guard !wikiPhotos.isEmpty else { return list }
        return list.map { p in
            guard p.photo == nil, let w = wikiPhotos[p.id] else { return p }
            var c = p; c.photo = w; return c
        }
    }

    /// "Also together in…": TMDB credits of up to 8 people, fetched only when "Show connections" is clicked.
    @ViewBuilder private func connections(_ ex: TmdbTitleExtras) -> some View {
        let picked = Connections.pickPeople(cast: ex.cast, crew: ex.crew)
        let key = "\(t.type.rawValue):\(ex.tmdbId)"
        if picked.count >= 2 {
            if let list = together, !list.isEmpty {
                TVRow(heading: "Connections · Also together in…") {
                    ForEach(list, id: \.work.key) { TVTogetherCard(item: $0) }
                }
            } else {
                VStack(alignment: .leading, spacing: 16) {
                    Text("Connections").font(Theme.ui(34, .semibold)).foregroundStyle(Theme.text)
                    if together != nil {
                        Text("No other titles where two of these people worked together.").font(.callout).foregroundStyle(Theme.secondary)
                    } else {
                        Button {
                            Task {
                                connLoading = true
                                connNote = nil
                                let map = await app.personWorks.works(picked, tmdb: app.tmdb)
                                connLoading = false
                                if map.isEmpty { connNote = "Couldn’t get credits from TMDB. Try again."; return }
                                together = Connections.togetherIn(people: picked, works: map, excludeKey: key)
                            }
                        } label: {
                            Label(connLoading ? "Finding connections…" : "Show connections", systemImage: "point.3.connected.trianglepath.dotted")
                        }
                        .disabled(connLoading)
                        if let n = connNote { Text(n).font(.callout).foregroundStyle(Theme.secondary) }
                    }
                }
                .padding(.horizontal, 80)
                .focusSection()
            }
        }
    }

    /// "Behind the film": one Wikidata request when first opened (cached 7 days). No Wikipedia link: tvOS has no
    /// browser.
    private var behindTheFilm: some View {
        VStack(alignment: .leading, spacing: 14) {
            Button {
                let opening = !behindOpen
                behindOpen = opening
                if opening, behind == nil, !behindLoading { Task { await loadBehind() } }
            } label: {
                Label("Behind the film", systemImage: behindOpen ? "chevron.up" : "chevron.down")
            }
            if behindOpen {
                if behindLoading {
                    ProgressView()
                } else if let f = behind {
                    if f.lines.isEmpty {
                        Text(WikidataQuery.nothing).font(.callout).foregroundStyle(Theme.secondary)
                    } else {
                        ForEach(f.lines, id: \.label) { l in
                            Text(l.text).font(.callout).foregroundStyle(Theme.text.opacity(0.9)).frame(maxWidth: 1200, alignment: .leading)
                        }
                        Text("From Wikidata").font(.caption).foregroundStyle(Theme.secondary)
                    }
                } else if let e = behindError {
                    Text("Couldn’t reach Wikidata: \(e)").font(.callout).foregroundStyle(Theme.secondary)
                }
            }
        }
        .focusSection()
    }

    private func loadBehind() async {
        behindLoading = true
        behindError = nil
        do { behind = try await app.wikidata.facts(imdb: t.id) } catch { behindError = error.localizedDescription }
        behindLoading = false
    }
}

/// A title two or more of this title's people were in: poster (opens it), name, year and who.
struct TVTogetherCard: View {
    let item: TogetherItem

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            TVPosterLink(title: item.work.title, width: 200)
            Text(item.work.name).font(.callout.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(1)
            if let y = item.work.year { Text(y).font(.caption).foregroundStyle(Theme.secondary) }
            Text(item.line).font(.caption).foregroundStyle(Theme.gold).lineLimit(2)
        }
        .frame(width: 200, alignment: .leading)
    }
}
