import SwiftUI

/// A title's page on the TV: artwork, what it is, Play (or Resume) and Sources; seasons and episodes for series.
struct TVDetailsView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let title: Title
    @State private var details: TitleDetails?
    @State private var error: String?
    @State private var season = 1
    @FocusState private var playFocused: Bool

    private var t: Title { details?.title ?? title }

    var body: some View {
        ZStack(alignment: .topLeading) {
            Artwork(url: t.background ?? t.poster, fallback: t.name, requestWidth: ImageUrls.backdrop, maxPixels: 1920)
                .ignoresSafeArea()
                .overlay(LinearGradient(colors: [Theme.background.opacity(0.95), Theme.background.opacity(0.55), .clear], startPoint: .leading, endPoint: .trailing).ignoresSafeArea())
                .overlay(LinearGradient(colors: [.clear, Theme.background], startPoint: .center, endPoint: .bottom).ignoresSafeArea())
            ScrollView(.vertical) {
                VStack(alignment: .leading, spacing: 40) {
                    header
                    if let d = details, t.type == .series, !d.episodes.isEmpty { episodes(d) }
                    if let e = error, details == nil { Text(e).foregroundStyle(Theme.secondary) }
                }
                .padding(.horizontal, 80)
                .padding(.vertical, 60)
            }
        }
        .task { await load() }
        .onAppear { playFocused = true }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 20) {
            if let logo = t.logo {
                Artwork(url: logo, fallback: t.name, contentMode: .fit, alignment: .leading)
                    .background(Color.clear)
                    .frame(maxWidth: 560, maxHeight: 170, alignment: .leading)
            } else {
                Text(t.name).font(Theme.display(66)).foregroundStyle(Theme.text).lineLimit(2)
            }
            Text(meta).font(.callout).foregroundStyle(Theme.secondary)
            if let o = t.overview {
                Text(o).font(.callout).foregroundStyle(Theme.text.opacity(0.9)).lineLimit(5).frame(maxWidth: 1000, alignment: .leading)
            }
            if let d = details, !d.cast.isEmpty {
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
                Button { app.toggleWatchlist(t) } label: {
                    Label(app.inWatchlist(t) ? "In Watchlist" : "Watchlist", systemImage: app.inWatchlist(t) ? "checkmark" : "plus")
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

    /// Films play themselves; for a series, the next episode to watch (or the first).
    private var playTarget: PlayTarget? {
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
        return VStack(alignment: .leading, spacing: 24) {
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
                        TVWideCard(image: e.thumbnail ?? t.background, name: "\(e.number). \(e.name)",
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

    private func progressFraction(_ key: String) -> Double? {
        guard let p = app.library.progress[key], !p.finished, p.positionMs > 30_000 else { return nil }
        return p.fraction
    }

    /// Cinemeta knows IMDb ids; titles from add-on catalogs get details from the add-on itself (as on iPhone).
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
            else if let first = d.seasons.first { season = first }
        } catch {
            self.error = error.localizedDescription
        }
    }
}
