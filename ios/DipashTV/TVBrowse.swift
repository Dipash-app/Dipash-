import SwiftUI

/// Search with the TV keyboard (or dictation, or the iPhone's keyboard): films and series from Cinemeta.
struct TVSearchView: View {
    @State private var query = ""
    @State private var movies: [Title] = []
    @State private var series: [Title] = []
    @State private var searching = false

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 40) {
                if searching && movies.isEmpty && series.isEmpty { ProgressView().frame(maxWidth: .infinity) }
                if !movies.isEmpty { TVRow(heading: "Films") { ForEach(movies) { TVPosterLink(title: $0) } } }
                if !series.isEmpty { TVRow(heading: "Series") { ForEach(series) { TVPosterLink(title: $0) } } }
                if !searching && movies.isEmpty && series.isEmpty && query.count >= 2 {
                    Text("Nothing found for \u{201C}\(query)\u{201D}").foregroundStyle(Theme.secondary).padding(.horizontal, 80)
                }
            }
            .padding(.vertical, 30)
        }
        .searchable(text: $query, prompt: "Films and series")
        .navigationDestination(for: Title.self) { TVDetailsView(title: $0) }
        .task(id: query) {
            let q = query.trimmingCharacters(in: .whitespaces)
            guard q.count >= 2 else { movies = []; series = []; return }
            // Wait for typing to pause, so a search runs once per word rather than per letter.
            try? await Task.sleep(nanoseconds: 450_000_000)
            guard !Task.isCancelled else { return }
            searching = true
            async let m = try? Cinemeta.search(.movie, q)
            async let s = try? Cinemeta.search(.series, q)
            let (fm, fs) = await (m, s)
            guard !Task.isCancelled else { return }
            movies = fm ?? []
            series = fs ?? []
            searching = false
        }
    }
}

/// Watchlist, favourites and what's in progress.
struct TVLibraryView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 40) {
                let progress = app.library.continueWatching
                if !progress.isEmpty {
                    TVRow(heading: "Continue Watching") {
                        ForEach(progress) { p in
                            TVWideCard(image: p.title.background ?? p.title.poster, name: p.title.name, line: p.episodeLine, fraction: p.fraction) {
                                play.play(TVFormat.target(p), app: app)
                            }
                        }
                    }
                }
                if !app.library.watchlist.isEmpty {
                    TVRow(heading: "Watchlist") { ForEach(app.library.watchlist) { TVPosterLink(title: $0) } }
                }
                if !app.library.favourites.isEmpty {
                    TVRow(heading: "Favourites") { ForEach(app.library.favourites) { TVPosterLink(title: $0) } }
                }
                if progress.isEmpty && app.library.watchlist.isEmpty && app.library.favourites.isEmpty {
                    VStack(alignment: .leading, spacing: 14) {
                        Text("Nothing here yet").font(.title3.bold())
                        Text("Add titles to your Watchlist from their page, or bring your library from your phone in Settings → Set up from your phone.")
                            .foregroundStyle(Theme.secondary).frame(maxWidth: 1000, alignment: .leading)
                    }
                    .padding(.horizontal, 80)
                }
            }
            .padding(.vertical, 30)
        }
        .navigationDestination(for: Title.self) { TVDetailsView(title: $0) }
    }
}

/// Every add-on's streams for one title, best first; choosing one plays it (debrid links are fetched as usual).
struct TVSourcesView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.dismiss) private var dismiss
    let target: PlayTarget

    var body: some View {
        let langs = [app.settings.preferredAudio, app.settings.fallbackAudio].filter { !$0.isEmpty }
        let match = StreamMatch.expected(title: target.title, episode: target.episode != nil)
        NavigationStack {
            List {
                if let n = play.listNotice { Section { Text(n).foregroundStyle(Theme.secondary) } }
                if play.groups.isEmpty {
                    Section { HStack(spacing: 16) { ProgressView(); Text("Asking your add-ons…").foregroundStyle(Theme.secondary) } }
                }
                ForEach(play.groups) { g in
                    Section {
                        let playable = StreamList.ordered(g.streams, languages: langs).filter { !$0.isAction }
                            .enumerated()
                            .sorted { ((StreamMatch.mismatch($0.element, match) == nil ? 0 : 1), $0.offset) < ((StreamMatch.mismatch($1.element, match) == nil ? 0 : 1), $1.offset) }
                            .map(\.element)
                        ForEach(playable) { s in row(s, mismatch: StreamMatch.mismatch(s, match)) }
                        if g.loading && g.streams.isEmpty { HStack(spacing: 16) { ProgressView(); Text("Loading…").foregroundStyle(Theme.secondary) } }
                        if let e = g.error { Text(e).foregroundStyle(Theme.secondary) }
                        else if !g.loading && playable.isEmpty { Text("No streams").foregroundStyle(Theme.secondary) }
                    } header: { Text(g.addonName) }
                }
                if app.addons.isEmpty {
                    Section { Text("No add-ons yet. Add one in Settings, or bring yours from your phone with Settings → Set up from your phone.").foregroundStyle(Theme.secondary) }
                }
            }
            .navigationTitle(target.title.name + (target.episode.map { " · \($0.label)" } ?? ""))
        }
        .onExitCommand { play.sourcesFor = nil; play.cancel() }
    }

    private func row(_ s: AddonStream, mismatch: String?) -> some View {
        let info = s.info
        return Button {
            switch StreamList.tap(s) {
            case .play, .resolve: play.choose(s, target: target, app: app)
            case .open, .action, .unsupported: app.alert = "This source can't be played on Apple TV."
            }
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                Text(StreamList.heading(s, info: info, debridName: app.torrentService?.name, cacheName: app.cacheService?.name, cached: play.cached))
                    .font(.headline).lineLimit(1)
                if let why = mismatch { Text("Probably another title · \(why)").font(.caption.weight(.semibold)).foregroundStyle(.orange) }
                if let d = StreamList.details(s) { Text(d).font(.caption).foregroundStyle(Theme.secondary).lineLimit(3) }
            }
            .padding(.vertical, 6)
        }
    }
}
