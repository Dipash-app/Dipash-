import SwiftUI

/// Home on the TV: a big hero, then rows of posters. Focus moves with the remote; the focused poster lifts.
struct TVHomeView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @StateObject private var home = HomeModel()
    @State private var heroIndex = 0

    var body: some View {
        Group {
            // Cinema Journal on TV (TV Settings → Appearance): the same data, set as a film journal's edition.
            if Theme.journal { TVJournalHome(home: home) } else { classic }
        }
        .tvDestinations()
        .task { await home.load(app) }
        // The same follow-ups as the iPhone's Home: what's watched, a key, the recommendations' rows shown or hidden,
        // add-ons and Organise Home rows (moving a row doesn't fetch it again).
        .task(id: progressKey) { await home.refreshUpNext(app) }
        .task(id: "\(app.tmdbConnected)|\(progressKey)|\(app.library.watchlist.count)|\(app.homeLayout.fetchRecommendations)") { await home.refreshBecause(app) }
        .task(id: "\(app.addons.map(\.url).joined(separator: ","))|\(app.homeLayout.encode())") { await home.refreshAddons(app) }
        .modifier(HomeFollows(model: home))
        // A new day's lead (left on past midnight): the hero starts again from it; the other slides keep their order.
        .onChange(of: home.featured.first?.id) { _, _ in heroIndex = 0 }
    }

    /// Changes when something is watched, so Continue Series and the recommendations follow.
    private var progressKey: String {
        let p = app.library.progress.values
        return "\(p.count)|\(p.filter(\.finished).count)|\(p.map(\.updatedAt).max()?.timeIntervalSince1970 ?? 0)"
    }

    private var classic: some View {
        let layout = app.homeLayout
        // Rows in the order the user chose (Organise Home rows); hidden ones are skipped (and weren't fetched).
        let order = layout.arrange(HomeModel.availableTV(app)).filter { !$0.hidden }
        let readyTitles = ReadyRows.titles(order: order.map(\.id), ready: home.ready, shown: home.shownKeys(app))
        return ScrollView(.vertical) {
            // Lazy, so a ready-made row is asked for only once it comes near the screen.
            LazyVStack(alignment: .leading, spacing: 48) {
                if let hero = home.featured[safe: heroIndex] ?? home.featured.first {
                    TVHero(title: home.filled(hero), count: home.featured.count, index: heroIndex) { heroIndex = ($0 + home.featured.count) % max(1, home.featured.count) }
                } else if home.loading {
                    ProgressView().frame(maxWidth: .infinity, minHeight: 400)
                } else if let e = home.error {
                    VStack(spacing: 20) {
                        Text(e).foregroundStyle(Theme.secondary)
                        Button("Try again") { Task { await home.load(app) } }
                    }
                    .frame(maxWidth: .infinity, minHeight: 400)
                }
                // Batch F: only when something was finished on this day in an earlier year; hidden for the day on request.
                if !app.onThisDayHiddenToday, let otd = MuseumMath.onThisDay(Array(app.library.progress.values)) {
                    TVOnThisDayCard(day: otd) { app.hideOnThisDay() }.padding(.horizontal, 80).focusSection()
                }
                ForEach(order) { r in row(r, readyTitles: readyTitles) }
                // Organise Home rows from Home itself (also in Settings → Appearance), reachable with the remote.
                if !home.featured.isEmpty || !home.loading { TVOrganiseRow() }
            }
            .padding(.bottom, 60)
        }
        .scrollClipDisabled()
    }

    @ViewBuilder private func row(_ r: ArrangedRow, readyTitles: [String: [Title]]) -> some View {
        switch r.id {
        case HomeLayout.continueRow:
            let progress = app.library.continueWatching
            if !progress.isEmpty {
                TVRow(heading: r.title) {
                    ForEach(progress) { p in
                        TVWideCard(image: p.title.background ?? p.title.poster, name: p.title.name, line: p.episodeLine, fraction: p.fraction) {
                            play.play(TVFormat.target(p), app: app)
                        }
                    }
                }
            }
        case HomeLayout.scenes:
            // Batch G: saved moments, newest first, only when there are any.
            if !app.momentList.isEmpty { TVScenesRow(moments: Array(app.momentList.prefix(20)), heading: r.title) }
        case HomeLayout.upNext:
            if !home.upNext.isEmpty {
                TVRow(heading: r.title) {
                    ForEach(home.upNext) { u in
                        TVWideCard(image: u.episode.thumbnail ?? u.show.background, name: u.show.name, line: "\(u.episode.label) · \(u.episode.name)", fraction: nil) {
                            play.play(u.target, app: app)
                        }
                    }
                }
            }
        case HomeLayout.year:
            // Your Year in Film (December and January, until Not now for that year).
            TVYearRow(heading: r.title)
        case HomeLayout.pick:
            if let t = home.tonight { TVTonightRow(film: t, heading: r.title) { home.anotherTonight(app) } }
        case HomeLayout.watchlist:
            posterRow(r.title, app.library.watchlist)
        case HomeLayout.picked:
            ForEach(home.becauseRows(picked: true)) { b in posterRow(r.title, b.items) }
        case HomeLayout.because:
            ForEach(home.becauseRows(picked: false)) { b in posterRow(b.heading, b.items) }
        case HomeLayout.movies:
            posterRow(r.title, home.movies)
        case HomeLayout.series:
            posterRow(r.title, home.series)
        case HomeLayout.new:
            posterRow(r.title, home.newThisYear)
        case HomeLayout.top:
            posterRow(r.title, home.topRated, sub: "The highest rated films")
        default:
            if ReadyRows.isReady(r.id) {
                if !ReadyRows.hiddenByRepeats(r.id, ready: home.ready, titles: readyTitles) {
                    TVReadyRowPlace(model: home, id: r.id, title: r.title, titles: readyTitles[r.id])
                }
            } else if let a = home.addonRows.first(where: { $0.row.rowId == r.id }) {
                posterRow(r.title, a.items, sub: "From \(a.row.addonName)")
            }
        }
    }

    @ViewBuilder private func posterRow(_ heading: String, _ items: [Title], sub: String? = nil) -> some View {
        if !items.isEmpty {
            TVRow(heading: heading, sub: sub) {
                ForEach(home.filled(items)) { t in TVPosterLink(title: t) }
            }
        }
    }
}

/// The featured title: artwork across the screen, its logo or name, a line about it and Play.
struct TVHero: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let title: Title
    let count: Int
    let index: Int
    let move: (Int) -> Void

    var body: some View {
        ZStack(alignment: .bottomLeading) {
            Artwork(url: title.background ?? title.poster, fallback: title.name, requestWidth: ImageUrls.backdrop, maxPixels: 1920)
                .frame(height: 620)
                .clipped()
                .overlay(LinearGradient(colors: [.clear, Theme.background.opacity(0.65), Theme.background], startPoint: .center, endPoint: .bottom))
                .overlay(LinearGradient(colors: [Theme.background.opacity(0.85), .clear], startPoint: .leading, endPoint: .center))
            VStack(alignment: .leading, spacing: 18) {
                TVLogo(title: title, width: 520, height: 160, size: 64)
                Text([title.year, title.rating.map { String(format: "★ %.1f", $0) }, title.genres.prefix(3).joined(separator: ", ")].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: "  ·  "))
                    .font(.callout).foregroundStyle(Theme.secondary)
                if let o = title.overview {
                    Text(o).font(.callout).foregroundStyle(Theme.text.opacity(0.85)).lineLimit(3).frame(maxWidth: 900, alignment: .leading)
                }
                HStack(spacing: 24) {
                    if title.type == .movie {
                        Button { play.play(PlayTarget(title: title, episode: nil), app: app) } label: {
                            Label(app.resumeMs(title.id) > 0 ? "Resume" : "Play", systemImage: "play.fill")
                        }
                    }
                    NavigationLink(value: title) { Label(title.type == .series ? "Episodes" : "Details", systemImage: title.type == .series ? "list.bullet" : "info.circle") }
                    if count > 1 {
                        Button { move(index + 1) } label: { Label("Next", systemImage: "chevron.right") }
                        Text("\(index + 1) of \(count)").font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
                .padding(.top, 8)
            }
            .padding(.horizontal, 80)
            .padding(.bottom, 30)
        }
        .frame(maxWidth: .infinity)
        .focusSection()
    }
}

/// A heading and a horizontal row of cards; the row is its own focus section so up/down jumps between rows.
struct TVRow<Content: View>: View {
    let heading: String
    /// A line under the heading (where an add-on or ready-made row comes from).
    var sub: String? = nil
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            // The classic bold line; with the Cinema Journal on, brass small capitals.
            TVSectionHeading(text: heading, sub: sub)
            ScrollView(.horizontal) {
                LazyHStack(alignment: .top, spacing: 40) { content }
                    .padding(.horizontal, 80)
                    .padding(.vertical, 24)
            }
            .scrollClipDisabled()
        }
        .focusSection()
    }
}

/// A poster that opens the title page. The system card style lifts and lights it when focused.
struct TVPosterLink: View {
    let title: Title
    var width: CGFloat = 240

    var body: some View {
        NavigationLink(value: title) {
            Artwork(url: title.poster, alt: title.background, fallback: title.name, requestWidth: ImageUrls.poster, maxPixels: 600)
                .frame(width: width, height: width * 1.5)
                .overlay(alignment: .bottomLeading) {
                    if title.poster == nil {
                        Text(title.name).font(.headline).padding(12)
                    }
                }
        }
        .buttonStyle(.card)
        .accessibilityLabel(title.name)
    }
}

/// A wide card (Continue Watching, Up Next): artwork, name, line and how far along.
struct TVWideCard: View {
    let image: String?
    let name: String
    let line: String?
    let fraction: Double?
    let action: () -> Void
    @FocusState private var focused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button(action: action) {
                Artwork(url: image, fallback: name, requestWidth: 780, maxPixels: 900)
                    .frame(width: 440, height: 248)
                    .overlay(alignment: .bottom) {
                        if let f = fraction {
                            GeometryReader { g in
                                ZStack(alignment: .leading) {
                                    Rectangle().fill(.black.opacity(0.5))
                                    Rectangle().fill(Theme.gold).frame(width: g.size.width * f)
                                }
                            }
                            .frame(height: 6)
                        }
                    }
            }
            .buttonStyle(.card)
            .focused($focused)
            Text(name).font(.callout.weight(.semibold)).foregroundStyle(focused ? Theme.text : Theme.secondary).lineLimit(1)
            if let l = line { Text(l).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
        }
        .frame(width: 440, alignment: .leading)
    }
}

extension Array {
    subscript(safe i: Int) -> Element? { indices.contains(i) ? self[i] : nil }
}

/// A title's logo at a fixed size (inside a vertical ScrollView a flexible frame collapsed to a sliver, which cut
/// the logo off on the title page). See-through, with no box behind it; the name in display type until it loads
/// or when there is none.
struct TVLogo: View {
    let title: Title
    var width: CGFloat = 560
    var height: CGFloat = 160
    var size: CGFloat = 64

    var body: some View {
        Group {
            if let logo = title.logo {
                // Tinted in the page's ink when the logo is too dark (or light) for the page (Android's LogoContrast).
                RemoteImage(url: logo, contentMode: .fit, alignment: .leading, maxPixels: 1200, keepPlaceholder: false,
                            contrastInk: Theme.text) { name }
            } else {
                name
            }
        }
        .frame(width: width, height: height, alignment: .bottomLeading)
    }

    private var name: some View {
        Text(title.name).font(Theme.display(size)).foregroundStyle(Theme.text).lineLimit(2).minimumScaleFactor(0.6)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
    }
}

/// Batch G: "Your scenes" on the TV's Home — saved moments, newest first, up to 20. Select plays from that place;
/// a long select offers Play from here, Show the scene, Show as a card and Delete. "See all" opens every moment.
struct TVScenesRow: View {
    let moments: [Moment]
    var heading = "Your scenes"

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack(alignment: .firstTextBaseline, spacing: 30) {
                Text(heading).font(Theme.ui(34, .semibold)).foregroundStyle(Theme.text)
                NavigationLink(value: ScenesLink()) { Text("See all").font(.callout) }
            }
            .padding(.horizontal, 80)
            ScrollView(.horizontal) {
                LazyHStack(alignment: .top, spacing: 40) {
                    ForEach(moments) { m in TVSceneCard(moment: m) }
                }
                .padding(.horizontal, 80)
                .padding(.vertical, 24)
            }
            .scrollClipDisabled()
        }
        .focusSection()
    }
}

/// Opens every saved moment (TVScenesPage).
struct ScenesLink: Hashable {}

/// A saved moment: its frame picture (else the backdrop) with the name small over the bottom, then the line in
/// quotes (else the note, else the time) and "1:42:10 · S1 E2".
struct TVSceneCard: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let moment: Moment
    @State private var showScene = false
    @State private var showCard = false
    @State private var confirmDelete = false
    @FocusState private var focused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button { play.play(moment: moment, app: app) } label: {
                Artwork(url: app.moments.picture(moment.id).absoluteString, alt: moment.backdrop, fallback: moment.displayName,
                        requestWidth: 780, maxPixels: 900)
                    .frame(width: 440, height: 248)
                    .overlay(alignment: .bottomLeading) {
                        Text(moment.displayName).font(.caption.weight(.semibold)).foregroundStyle(Color.white).lineLimit(1)
                            .padding(.horizontal, 16).padding(.top, 24).padding(.bottom, 10)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(LinearGradient(colors: [Color.black.opacity(0), Color.black.opacity(0.75)], startPoint: .top, endPoint: .bottom))
                    }
            }
            .buttonStyle(.card)
            .focused($focused)
            .contextMenu {
                Button { play.play(moment: moment, app: app) } label: { Label("Play from here", systemImage: "play.fill") }
                if !moment.scene.isEmpty {
                    Button { showScene = true } label: { Label("Show the scene", systemImage: "text.quote") }
                }
                Button { showCard = true } label: { Label("Show as a card", systemImage: "rectangle.portrait.on.rectangle.portrait") }
                Button(role: .destructive) { confirmDelete = true } label: { Label("Delete", systemImage: "trash") }
            }
            Text(moment.cardTitle).font(.callout.weight(.semibold)).foregroundStyle(focused ? Theme.text : Theme.secondary).lineLimit(2)
            Text(moment.cardDetail).font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary).lineLimit(1)
        }
        .frame(width: 440, alignment: .leading)
        .sheet(isPresented: $showScene) { TVSceneSheet(moment: moment) }
        .fullScreenCover(isPresented: $showCard) { TVMomentCardScreen(moment: moment) }
        .confirmationDialog("Delete this moment?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) { app.deleteMoment(moment.id) }
            Button("Cancel", role: .cancel) {}
        } message: { Text("\(moment.displayName) at \(Moment.clock(moment.positionMs))") }
    }
}

/// The lines saved with a moment, with their times; select one to play from there.
struct TVSceneSheet: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.dismiss) private var dismiss
    let moment: Moment

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            Text(moment.displayName).font(.title2.bold())
            Text("Saved from the subtitles at \(Moment.clock(moment.positionMs)). Select a line to play from there.")
                .font(.callout).foregroundStyle(Theme.secondary)
            List {
                ForEach(Array(moment.scene.enumerated()), id: \.offset) { _, l in
                    Button { start(l.ms) } label: {
                        HStack(alignment: .firstTextBaseline, spacing: 30) {
                            Text(Moment.clock(l.ms)).font(.callout.monospacedDigit()).foregroundStyle(.secondary).frame(width: 140, alignment: .leading)
                            Text(l.text).foregroundStyle(l.text == moment.line ? Theme.gold : Theme.text).lineLimit(3)
                        }
                    }
                }
            }
        }
        .padding(60)
        .frame(maxWidth: 1300)
    }

    private func start(_ ms: Int64) {
        dismiss()
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 400_000_000)
            play.play(moment: moment, app: app, at: ms)
        }
    }
}

/// Every saved moment ("See all" from Your scenes).
struct TVScenesPage: View {
    @EnvironmentObject var app: AppModel
    private let columns = [GridItem(.adaptive(minimum: 440), spacing: 40)]

    var body: some View {
        ScrollView(.vertical) {
            if app.momentList.isEmpty {
                Text("Save a moment while watching (Tools → Time Machine → Save this moment) and it will appear here.")
                    .foregroundStyle(Theme.secondary).padding(80)
            }
            LazyVGrid(columns: columns, alignment: .leading, spacing: 50) {
                ForEach(app.momentList) { m in TVSceneCard(moment: m) }
            }
            .padding(80)
        }
        .scrollClipDisabled()
        .navigationTitle("Your scenes")
    }
}
