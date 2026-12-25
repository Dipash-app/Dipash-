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
                if Theme.journal {
                    TVJPaneHeading(kicker: "Search", title: "Find your next obsession.", sub: "A film or a series by its name; or begin with a mood in Discover.")
                        .padding(.horizontal, 80)
                }
                if searching && movies.isEmpty && series.isEmpty { ProgressView().frame(maxWidth: .infinity) }
                if Theme.journal {
                    // Cinema Journal: the results as an editorial list, each under its heading with the number of matches.
                    TVJResults(heading: "Films", titles: movies)
                    TVJResults(heading: "Series", titles: series)
                } else {
                    if !movies.isEmpty { TVRow(heading: "Films") { ForEach(movies) { TVPosterLink(title: $0) } } }
                    if !series.isEmpty { TVRow(heading: "Series") { ForEach(series) { TVPosterLink(title: $0) } } }
                }
                if !searching && movies.isEmpty && series.isEmpty && query.count >= 2 {
                    Text("Nothing found for \u{201C}\(query)\u{201D}").foregroundStyle(Theme.secondary).padding(.horizontal, 80)
                }
            }
            .padding(.vertical, 30)
        }
        .searchable(text: $query, prompt: "Films and series")
        .tvDestinations()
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

/// Your Year in Film, what's in progress, the watchlist, favourites, moments and the Museum.
struct TVLibraryView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 40) {
                if Theme.journal {
                    TVJPaneHeading(kicker: "The collection", title: "Library", sub: "What you're watching, what you saved, what you loved")
                        .padding(.horizontal, 80)
                    // The cinema passport (Cinema Journal on TV): countries, languages, decades and stamps.
                    NavigationLink(value: TVPassportLink()) {
                        HStack(spacing: 24) {
                            Image(systemName: "globe.europe.africa").font(.system(size: 44)).foregroundStyle(Theme.gold)
                            VStack(alignment: .leading, spacing: 4) {
                                TVJKicker("Your travels")
                                Text("Cinema passport").font(Theme.display(36)).foregroundStyle(Theme.text)
                                Text("\(app.finishedTitles.count) watched · countries, languages, decades and stamps").font(Theme.ui(20)).foregroundStyle(Theme.secondary)
                            }
                            Spacer(minLength: 0)
                            Text("→").font(Theme.ui(30)).foregroundStyle(Theme.gold)
                        }
                        .padding(.horizontal, 22).padding(.vertical, 18)
                        .frame(maxWidth: 900, alignment: .leading)
                    }
                    .buttonStyle(TVJBlockStyle())
                    .padding(.horizontal, 58)
                    .focusSection()
                }
                // Your Year in Film, all year (both looks).
                TVYearEntry()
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
                // Each shelf says what it's for when it's empty (Android TV's Library, the iPhone's ShelfEmpty).
                if !app.library.watchlist.isEmpty {
                    TVRow(heading: "Watchlist") { ForEach(app.library.watchlist) { TVPosterLink(title: $0) } }
                } else {
                    TVShelfEmpty(heading: "Watchlist", title: "Your watchlist is empty",
                                 line: Theme.journal ? "Choose Save on any title's page to keep it here." : "Choose Watchlist on any title's page to keep it here.",
                                 discover: true)
                }
                if !app.library.favourites.isEmpty {
                    TVRow(heading: "Favourites") { ForEach(app.library.favourites) { TVPosterLink(title: $0) } }
                } else {
                    // Android TV's words: the heart is on every title page (Favourite in the Journal).
                    TVShelfEmpty(heading: "Favourites", title: "No favourites yet",
                                 line: Theme.journal ? "Choose Favourite on a title you love." : "Press the heart on a title you love.",
                                 discover: true)
                }
                if !app.momentList.isEmpty {
                    TVScenesRow(moments: Array(app.momentList.prefix(20)), heading: "Moments")
                } else {
                    TVShelfEmpty(heading: "Moments", title: "No moments yet",
                                 line: "While watching, open Tools → Time Machine → Save this moment: a line you love, a beautiful shot, something to show someone.")
                }
                // Batch F: the Cinema Museum (read-only here; capsules are made on iPhone or iPad).
                TVMuseumShelf()
            }
            .padding(.vertical, 30)
        }
        .tvDestinations()
    }
}

/// Every add-on's streams for one title, best first; choosing one plays it (debrid links are fetched as usual).
struct TVSourcesView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.dismiss) private var dismiss
    let target: PlayTarget
    /// Stream filters: "Show them" brings the hidden sources back for this list (as on iPhone and Android).
    @State private var showFiltered = false

    var body: some View {
        let langs = [app.settings.preferredAudio, app.settings.fallbackAudio].filter { !$0.isEmpty }
        let match = StreamMatch.expected(title: target.title, episode: target.episode != nil)
        let noStreamAddons = app.streamAddons(type: target.title.type, videoId: target.videoId).isEmpty
        let filter = app.settings.streamFilter
        let filtered = filter.apply(play.groups, title: target.title.name)
        NavigationStack {
            if noStreamAddons { noSources } else {
            List {
                if let n = play.listNotice { Section { Text(n).foregroundStyle(Theme.secondary) } }
                if filtered.hidden > 0 { filteredLine(filtered) }
                if play.groups.isEmpty {
                    Section { HStack(spacing: 16) { ProgressView(); Text("Asking your add-ons…").foregroundStyle(Theme.secondary) } }
                }
                ForEach(showFiltered ? play.groups : filtered.groups) { g in
                    Section {
                        let playable = StreamList.ordered(g.streams, languages: langs, filter: filter, title: target.title.name).filter { !$0.isAction }
                            .enumerated()
                            .sorted { ((StreamMatch.mismatch($0.element, match) == nil ? 0 : 1), $0.offset) < ((StreamMatch.mismatch($1.element, match) == nil ? 0 : 1), $1.offset) }
                            .map(\.element)
                        ForEach(playable) { s in row(s, mismatch: StreamMatch.mismatch(s, match)) }
                        if g.loading && g.streams.isEmpty { HStack(spacing: 16) { ProgressView(); Text("Loading…").foregroundStyle(Theme.secondary) } }
                        if let e = g.error { Text(e).foregroundStyle(Theme.secondary) }
                        else if !g.loading && playable.isEmpty { Text("No streams").foregroundStyle(Theme.secondary) }
                    } header: { Text(g.addonName) }
                }
            }
            .navigationTitle(target.title.name + (target.episode.map { " · \($0.label)" } ?? ""))
            }
        }
        // Opaque: a full-screen cover is see-through on tvOS, which drew the list over the page underneath.
        .background(Theme.background.ignoresSafeArea())
        .onExitCommand { play.sourcesFor = nil; play.cancel() }
    }

    /// "3 sources hidden by your filters · Show them", or that the filters hide every source found (Settings →
    /// Streaming → Stream filters on this TV).
    private func filteredLine(_ f: (groups: [AddonStreams], hidden: Int)) -> some View {
        let all = StreamList.filtersHideAll(shown: f.groups, all: play.groups)
        return Section {
            Button { showFiltered.toggle() } label: {
                HStack(spacing: 24) {
                    Text(StreamList.filteredLine(hidden: f.hidden, all: all, showing: showFiltered))
                        .foregroundStyle(all && !showFiltered ? Color.orange : Theme.secondary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Text(showFiltered ? "Hide them" : "Show them").fontWeight(.semibold).foregroundStyle(Theme.gold)
                }
            }
        }
    }

    /// No add-on gives streams for this (none at all, or only catalogue add-ons like Cinemeta): one clear message
    /// instead of a spinner that never ends (owner: "weird").
    private var noSources: some View {
        VStack(spacing: 28) {
            Image(systemName: "puzzlepiece.extension").font(.system(size: 70)).foregroundStyle(Theme.gold)
            Text("No add-on can play this yet").font(.title2.bold())
            Text(app.addons.isEmpty
                 ? "Dipash finds streams through add-ons, and this TV has none. Bring yours from your phone, or add one by its address in Settings."
                 : "Your add-ons here only list titles. Add one that gives streams, or bring yours from your phone.")
                .multilineTextAlignment(.center).foregroundStyle(Theme.secondary).frame(maxWidth: 1000)
            HStack(spacing: 30) {
                NavigationLink("Set up from your phone") { TVReceiveSetupView(connect: app.connect) }
                NavigationLink("Add an add-on") { TVAddAddonView() }
                Button("Close") { play.sourcesFor = nil; play.cancel() }
            }
        }
        .padding(80)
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

/// Cinema Journal on TV: search results as the Journal prints them, in two columns: a small poster, the name in the
/// display face, the year and genres in small capitals and the first lines of its own story. Each entry opens its page.
struct TVJResults: View {
    let heading: String
    let titles: [Title]
    private let columns = [GridItem(.flexible(), spacing: 30, alignment: .top), GridItem(.flexible(), spacing: 30, alignment: .top)]

    var body: some View {
        if !titles.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                TVJHeading(kicker: heading, title: JournalText.matches(titles.count))
                LazyVGrid(columns: columns, alignment: .leading, spacing: 18) {
                    ForEach(titles) { t in entry(t) }
                }
                .padding(.horizontal, 68)
            }
            .focusSection()
        }
    }

    private func entry(_ t: Title) -> some View {
        NavigationLink(value: t) {
            HStack(alignment: .top, spacing: 22) {
                Artwork(url: t.poster, fallback: t.name, requestWidth: ImageUrls.poster, maxPixels: 400)
                    .frame(width: 120, height: 180)
                    .clipShape(RoundedRectangle(cornerRadius: 3))
                VStack(alignment: .leading, spacing: 8) {
                    Text(t.name).font(Theme.display(34)).foregroundStyle(Theme.text).lineLimit(2)
                    if let m = TVJ.meta(t) { TVJKicker(m, color: Theme.secondary, size: 16) }
                    if let o = t.overview, !o.isEmpty { Text(o).font(Theme.ui(20)).foregroundStyle(Theme.text.opacity(0.78)).lineLimit(2) }
                }
                Spacer(minLength: 0)
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .buttonStyle(TVJBlockStyle())
    }
}
