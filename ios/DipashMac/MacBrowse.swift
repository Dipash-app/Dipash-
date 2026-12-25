import SwiftUI

/// A film or series page: artwork, what it is, Play (or Resume) and Sources; seasons and episodes for series.
/// Nothing plays until Play or an episode's Play is clicked.
struct MacDetailsView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let title: Title
    @State private var details: TitleDetails?
    @State private var error: String?
    @State private var season = 1

    private var t: Title { details?.title ?? title }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 28) {
                header
                if let d = details, t.type == .series, !d.episodes.isEmpty { episodes(d) }
                if details == nil && error == nil { ProgressView() }
                if let e = error, details == nil { Text(e).foregroundStyle(Theme.secondary) }
            }
            .padding(32)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(alignment: .top) {
            AsyncImage(url: (t.background ?? t.poster).flatMap(URL.init(string:))) { phase in
                if let image = phase.image { image.resizable().aspectRatio(contentMode: .fill) } else { Color.clear }
            }
            .frame(height: 420)
            .clipped()
            .overlay(LinearGradient(colors: [Theme.background.opacity(0.55), Theme.background], startPoint: .top, endPoint: .bottom))
        }
        .background(Theme.background)
        .navigationTitle(t.name)
        .task(id: title.id) { await load() }
    }

    private var header: some View {
        HStack(alignment: .top, spacing: 28) {
            MacPoster(url: t.poster, width: 200)
            VStack(alignment: .leading, spacing: 12) {
                Text(t.name).font(Theme.display(40)).foregroundStyle(Theme.text).lineLimit(2)
                if !meta.isEmpty { Text(meta).font(Theme.ui(14, .medium)).foregroundStyle(Theme.secondary) }
                if let o = t.overview, !o.isEmpty {
                    Text(o).font(Theme.ui(14)).foregroundStyle(Theme.text.opacity(0.9)).frame(maxWidth: 640, alignment: .leading)
                }
                if let d = details, !d.directors.isEmpty {
                    Text("Directed by " + d.directors.prefix(3).joined(separator: ", ")).font(Theme.ui(13)).foregroundStyle(Theme.secondary)
                }
                HStack(spacing: 12) {
                    if let target = playTarget {
                        let resume = app.resumeMs(target.key)
                        Button { play.play(target, app: app) } label: {
                            Label(playLabel(target, resume: resume), systemImage: "play.fill").padding(.horizontal, 6)
                        }
                        .buttonStyle(.borderedProminent)
                        .controlSize(.large)
                        .disabled(play.finding != nil)
                        Button { play.showSources(target, app: app) } label: { Label("Sources", systemImage: "list.bullet") }
                            .controlSize(.large)
                    }
                    if t.isImdb {
                        Button { app.toggleWatchlist(t) } label: {
                            Label(app.inWatchlist(t) ? "In Watchlist" : "Watchlist", systemImage: app.inWatchlist(t) ? "checkmark" : "plus")
                        }
                        .controlSize(.large)
                    }
                }
                .padding(.top, 8)
            }
        }
    }

    private var meta: String {
        let seasons = details?.seasons.filter { $0 > 0 }.count ?? 0
        return [t.year, details?.runtime, t.type == .series && seasons > 0 ? "\(seasons) season\(seasons == 1 ? "" : "s")" : nil,
                t.rating.map { String(format: "★ %.1f", $0) }, t.genres.prefix(3).joined(separator: ", ")]
            .compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: "  ·  ")
    }

    /// Films: the film. Series: the next episode to watch (or the first).
    private var playTarget: PlayTarget? {
        if t.type == .movie { return PlayTarget(title: t, episode: nil) }
        guard let d = details, !d.episodes.isEmpty else { return nil }
        let entries = app.library.progress.values.filter { $0.key.hasPrefix(d.title.id + ":") }
        let ep = NextUp.pick(d.episodes, Array(entries), today: NextUp.today())?.episode ?? d.episodes.first { $0.season > 0 } ?? d.episodes[0]
        return PlayTarget(title: t, episode: ep)
    }

    private func playLabel(_ target: PlayTarget, resume: Int64) -> String {
        (resume > 0 ? "Resume" : "Play") + (target.episode.map { " \($0.label)" } ?? "")
    }

    private func episodes(_ d: TitleDetails) -> some View {
        let watched = app.library.watchedEpisodes(d.title.id)
        return VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 14) {
                Text("Episodes").font(Theme.ui(18, .bold)).foregroundStyle(Theme.text)
                Picker("Season", selection: $season) {
                    ForEach(d.seasons, id: \.self) { s in Text(s == 0 ? "Specials" : "Season \(s)").tag(s) }
                }
                .labelsHidden()
                .frame(width: 160)
            }
            LazyVStack(alignment: .leading, spacing: 8) {
                ForEach(d.episodes.filter { $0.season == season }) { e in
                    let target = PlayTarget(title: t, episode: e)
                    let resume = app.resumeMs(target.key)
                    HStack(spacing: 14) {
                        AsyncImage(url: (e.thumbnail ?? t.background).flatMap(URL.init(string:))) { phase in
                            if let image = phase.image { image.resizable().aspectRatio(contentMode: .fill) } else { Theme.surfaceHigh }
                        }
                        .frame(width: 160, height: 90)
                        .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                        VStack(alignment: .leading, spacing: 4) {
                            Text("\(e.number). \(e.name)").font(Theme.ui(14, .semibold)).foregroundStyle(Theme.text).lineLimit(1)
                            let line = watched.contains(target.key) ? "Watched" : (resume > 0 ? "Stopped at \(PlayerMath.clock(resume))" : e.released.map { String($0.prefix(10)) })
                            if let l = line { Text(l).font(Theme.ui(12)).foregroundStyle(Theme.secondary) }
                            if let o = e.overview, !o.isEmpty { Text(o).font(Theme.ui(12)).foregroundStyle(Theme.secondary).lineLimit(2) }
                        }
                        Spacer(minLength: 12)
                        Button { play.play(target, app: app) } label: { Label(resume > 0 ? "Resume" : "Play", systemImage: "play.fill") }
                            .disabled(play.finding != nil)
                        Button("Sources") { play.showSources(target, app: app) }
                    }
                    .padding(10)
                    .background(Theme.surface, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
            }
        }
    }

    private func load() async {
        guard details == nil else { return }
        do {
            let d: TitleDetails
            if title.isImdb {
                do { d = try await Cinemeta.details(title.type, title.id) }
                catch {
                    guard let a = try? await AddonCatalogs.details(app.addons, type: title.type, id: title.id) else { throw error }
                    d = a
                }
            } else {
                d = try await AddonCatalogs.details(app.addons, type: title.type, id: title.id)
            }
            details = d
            let entries = app.library.progress.values.filter { $0.key.hasPrefix(d.title.id + ":") }
            if let n = NextUp.pick(d.episodes, Array(entries), today: NextUp.today())?.episode.season { season = n }
            else if let first = d.seasons.first(where: { $0 > 0 }) ?? d.seasons.first { season = first }
        } catch {
            self.error = error.localizedDescription
        }
    }
}

/// The source list: every add-on's streams, the likely matches first. Clicking one plays it.
struct MacSourcesView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let target: PlayTarget

    var body: some View {
        let langs = [app.settings.preferredAudio, app.settings.fallbackAudio].filter { !$0.isEmpty }
        let match = StreamMatch.expected(title: target.title, episode: target.episode != nil)
        let noStreamAddons = app.streamAddons(type: target.title.type, videoId: target.videoId).isEmpty
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Text(target.title.name + (target.episode.map { " · \($0.label)" } ?? "")).font(Theme.ui(17, .bold)).foregroundStyle(Theme.text)
                Spacer()
                Button("Close") { close() }.keyboardShortcut(.cancelAction)
            }
            .padding(16)
            Divider()
            if noStreamAddons {
                VStack(alignment: .leading, spacing: 12) {
                    Text("No add-on can play this yet").font(Theme.ui(16, .bold)).foregroundStyle(Theme.text)
                    Text(app.addons.isEmpty
                         ? "Dipash finds streams through add-ons, and this Mac has none. Import a backup, receive your setup from your phone, or add one by its link under Set up."
                         : "Your add-ons here only list titles. Add one that gives streams under Set up.")
                        .foregroundStyle(Theme.secondary)
                }
                .padding(24)
                Spacer()
            } else {
                List {
                    if let n = play.listNotice { Section { Text(n).foregroundStyle(Theme.secondary) } }
                    if play.groups.isEmpty {
                        Section { HStack(spacing: 10) { ProgressView().controlSize(.small); Text("Asking your add-ons…").foregroundStyle(Theme.secondary) } }
                    }
                    ForEach(play.groups) { g in
                        Section {
                            let playable = StreamList.ordered(g.streams, languages: langs).filter { !$0.isAction }
                                .enumerated()
                                .sorted { ((StreamMatch.mismatch($0.element, match) == nil ? 0 : 1), $0.offset) < ((StreamMatch.mismatch($1.element, match) == nil ? 0 : 1), $1.offset) }
                                .map(\.element)
                            ForEach(playable) { s in row(s, mismatch: StreamMatch.mismatch(s, match)) }
                            if g.loading && g.streams.isEmpty { HStack(spacing: 10) { ProgressView().controlSize(.small); Text("Loading…").foregroundStyle(Theme.secondary) } }
                            if let e = g.error { Text(e).foregroundStyle(Theme.secondary) }
                            else if !g.loading && playable.isEmpty { Text("No streams").foregroundStyle(Theme.secondary) }
                        } header: { Text(g.addonName) }
                    }
                }
            }
        }
        .frame(minWidth: 680, idealWidth: 760, minHeight: 480, idealHeight: 620)
        .background(Theme.background)
    }

    private func close() { play.sourcesFor = nil; play.cancel() }

    private func row(_ s: AddonStream, mismatch: String?) -> some View {
        let info = s.info
        return Button {
            switch StreamList.tap(s) {
            case .play, .resolve: play.choose(s, target: target, app: app)
            case .open, .action, .unsupported: app.alert = "This source can't be played in Dipash for Mac."
            }
        } label: {
            VStack(alignment: .leading, spacing: 4) {
                Text(StreamList.heading(s, info: info, debridName: app.torrentService?.name, cacheName: app.cacheService?.name, cached: play.cached))
                    .font(Theme.ui(14, .semibold)).foregroundStyle(Theme.text).lineLimit(1)
                if let why = mismatch { Text("Probably another title · \(why)").font(Theme.ui(12, .semibold)).foregroundStyle(.orange) }
                if let d = StreamList.details(s) { Text(d).font(Theme.ui(12)).foregroundStyle(Theme.secondary).lineLimit(3) }
            }
            .padding(.vertical, 4)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
