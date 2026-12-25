import SwiftUI

struct HomeView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @StateObject private var model = HomeModel()
    @State private var heroArt: String?
    @State private var glow: ArtworkGlow?

    /// Top padding for the DIPASH mark (16 pt tall). When the safe area reaches well below the status bar, the tab bar
    /// is up there (iPad): centre the mark in that band so it shares the row with Home / Discover / Watch.
    @MainActor static func brandTop(safeTop: CGFloat) -> CGFloat {
        let bar = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
            .first?.statusBarManager?.statusBarFrame.height ?? 0
        let band = safeTop - bar
        guard band >= 30 else { return safeTop + 12 }
        return bar + (band - 16) / 2
    }

    var body: some View {
        if Theme.journal {
            // Cinema Journal (iPhone and iPad): the same data, laid out as the day's edition (JournalHomeView.swift).
            NavigationStack { JournalHomeView(model: model).titleDestinations() }
        } else {
            classic
        }
    }

    private var classic: some View {
        NavigationStack {
          GeometryReader { geo in
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    ZStack(alignment: .topLeading) {
                        if !model.featured.isEmpty {
                            HeroCarousel(titles: model.filled(model.featured), width: geo.size.width, topInset: geo.safeAreaInsets.top) { heroArt = $0 }
                        } else if model.loading {
                            HeroPlaceholder(height: HeroCarousel.height(geo.size.width) + geo.safeAreaInsets.top)
                        } else {
                            Color.clear.frame(height: geo.safeAreaInsets.top + 44)
                        }
                        // Brand mark, small and spaced like Android's. On iPad the tab bar sits at the top, inside the
                        // safe area: the mark is centred on that row. On iPhone (tabs at the bottom) it sits just under
                        // the status bar.
                        Text("DIPASH").font(.caption.weight(.semibold)).kerning(4).foregroundStyle(Color.white.opacity(0.85))
                            .shadow(color: .black.opacity(0.4), radius: 4)
                            .frame(height: 16)
                            .padding(.leading, 20).padding(.top, Self.brandTop(safeTop: geo.safeAreaInsets.top))
                            .accessibilityAddTraits(.isHeader)
                    }
                    if let e = model.error, model.featured.isEmpty {
                        ErrorState(message: e) { Task { await model.load(app) } }.padding(.top, 40)
                    } else {
                        rows
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.bottom, 32)
            }
            .background {
                ZStack {
                    Theme.background
                    AmbientGlow(glow: glow)
                }
                .ignoresSafeArea()
            }
            .ignoresSafeArea(edges: .top)
            .noTopScrollEdgeEffect()
          }
            .titleDestinations()
            .task { if model.needsLoad { await model.load(app) } }
            .task(id: progressKey) { await model.refreshUpNext(app) }
            .task(id: "\(app.tmdbConnected)|\(progressKey)|\(app.library.watchlist.count)|\(app.homeLayout.fetchRecommendations)") { await model.refreshBecause(app) }
            .task(id: "\(app.addons.map(\.url).joined(separator: ","))|\(app.homeLayout.encode())") { await model.refreshAddons(app) }
            .task(id: heroArt) { if let a = heroArt { glow = await ArtworkTint.glow(a) } }
            .modifier(HomeFollows(model: model))
            .refreshable { await model.load(app) }
            .toolbar(.hidden, for: .navigationBar)
        }
    }

    /// Changes when something is watched, so Continue Series and the recommendations follow.
    private var progressKey: String {
        let p = app.library.progress.values
        return "\(p.count)|\(p.filter(\.finished).count)|\(p.map(\.updatedAt).max()?.timeIntervalSince1970 ?? 0)"
    }

    @ViewBuilder private var rows: some View {
        let layout = app.homeLayout
        // Rows in the order the user chose (Organise Home rows); hidden ones are skipped (and weren't fetched).
        let order = layout.arrange(HomeModel.available(app)).filter { !$0.hidden }
        let readyTitles = ReadyRows.titles(order: order.map(\.id), ready: model.ready, shown: model.shownKeys(app))
        // Lazy, so a ready-made row is asked for only once it comes near the screen.
        LazyVStack(alignment: .leading, spacing: 36) {
            // Batch F: only when something was finished on this day in an earlier year; closable for the day.
            if !app.onThisDayHiddenToday, let otd = MuseumMath.onThisDay(Array(app.library.progress.values)) {
                OnThisDayCard(day: otd) { app.hideOnThisDay() }.padding(.horizontal, 20)
            }
            ForEach(order) { r in row(r, readyTitles: readyTitles) }
            if !model.loading {
                OrganiseLink(hiddenNow: Set(layout.readyAdded.filter { ReadyRows.hiddenByRepeats($0, ready: model.ready, titles: readyTitles) }))
            }
        }
        .padding(.top, 24)
    }

    @ViewBuilder private func row(_ r: ArrangedRow, readyTitles: [String: [Title]]) -> some View {
        switch r.id {
        case HomeLayout.continueRow:
            let cont = app.library.continueWatching
            if !cont.isEmpty { ContinueRow(items: cont, title: r.title) }
        case HomeLayout.scenes:
            // Batch G: saved moments, newest first, only when there are any.
            if !app.momentList.isEmpty { ScenesRow(moments: Array(app.momentList.prefix(20)), title: r.title) }
        case HomeLayout.year:
            // Your Year in Film (December and January).
            YearHomeRow()
        case HomeLayout.upNext:
            if !model.upNext.isEmpty { upNextRow(r.title) }
        case HomeLayout.pick:
            if let t = model.tonight { OneFilmTonightCard(film: t, heading: r.title) { model.anotherTonight(app) } }
        case HomeLayout.picked:
            ForEach(model.becauseRows(picked: true)) { b in PosterRow(title: r.title, titles: b.items) }
        case HomeLayout.because:
            ForEach(model.becauseRows(picked: false)) { b in PosterRow(title: b.heading, titles: b.items) }
        case HomeLayout.watchlist:
            if !app.library.watchlist.isEmpty { PosterRow(title: r.title, titles: model.filled(app.library.watchlist)) }
        case HomeLayout.movies:
            if !model.movies.isEmpty { PosterRow(title: r.title, titles: model.filled(model.movies)) } else if model.loading { PosterRowPlaceholder() }
        case HomeLayout.series:
            if !model.series.isEmpty { PosterRow(title: r.title, titles: model.filled(model.series)) } else if model.loading { PosterRowPlaceholder() }
        case HomeLayout.new:
            if !model.newThisYear.isEmpty { PosterRow(title: r.title, titles: model.filled(model.newThisYear)) } else if model.loading { PosterRowPlaceholder() }
        case HomeLayout.top:
            if !model.topRated.isEmpty { PosterRow(title: r.title, titles: model.filled(model.topRated), subtitle: "The highest rated films") }
            else if model.loading { PosterRowPlaceholder() }
        default:
            if ReadyRows.isReady(r.id) {
                if !ReadyRows.hiddenByRepeats(r.id, ready: model.ready, titles: readyTitles) {
                    ReadyRowPlace(model: model, id: r.id, title: r.title, titles: readyTitles[r.id]) { titles in
                        let spec = app.homeLayout.readyRow(r.id)
                        PosterRow(title: r.title, titles: titles,
                                  subtitle: spec.map { $0.id == ReadyRows.region ? $0.line : "\($0.line) From \($0.source.label)." })
                    }
                }
            } else if let a = model.addonRows.first(where: { $0.row.rowId == r.id }) {
                PosterRow(title: r.title, titles: model.filled(a.items), subtitle: "From \(a.row.addonName)")
            }
        }
    }

    private func upNextRow(_ heading: String) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionTitle(text: heading)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(model.upNext) { u in
                        let starting = play.finding?.key == u.target.key
                        Button {
                            if starting { play.cancel() } else { play.play(u.target, app: app) }
                        } label: {
                            ProgressPosterCard(poster: u.show.poster, name: u.show.name, tag: "Next · S\(u.episode.season) E\(u.episode.number)",
                                               detail: u.episode.name, starting: starting)
                        }
                        .buttonStyle(PressableStyle())
                    }
                }
                .padding(.horizontal, 20)
            }
        }
    }
}

/// What both Home looks follow besides loading: Organise Home rows changes, One film tonight's facts (the lists, what's
/// watched), a key added, and Home coming back to the front (a new evening may have begun; rows that couldn't load ask
/// again).
struct HomeFollows: ViewModifier {
    @EnvironmentObject var app: AppModel
    @ObservedObject var model: HomeModel
    @Environment(\.scenePhase) private var phase

    func body(content: Content) -> some View {
        content
            .onChange(of: app.homeLayout) { before, after in Task { await model.layoutChanged(from: before, to: after, app: app) } }
            .onChange(of: tonightKey) { _, _ in model.updateTonight(app) }
            .onChange(of: app.tmdbConnected) { _, _ in model.retryReady() }
            .onChange(of: phase) { _, p in if p == .active { model.updateTonight(app); model.retryReady() } }
    }

    private var tonightKey: String {
        let l = app.library
        return "\(l.watchlist.count)|\(l.favourites.count)|\(l.finishes.count)|\(l.progress.count)|\(l.progress.values.filter(\.finished).count)|\(l.continueWatching.count)|\(model.topRated.count)"
    }
}

/// Shimmer blocks where the hero's logo, meta line and button will be.
struct HeroPlaceholder: View {
    let height: CGFloat
    var body: some View {
        VStack(spacing: 12) {
            Spacer()
            Shimmer(corner: 12).frame(width: 220, height: 56)
            Shimmer(corner: 6).frame(width: 180, height: 14)
            Shimmer(corner: 22).frame(width: 240, height: 44).padding(.top, 6)
        }
        .frame(maxWidth: .infinity)
        .padding(.bottom, 30)
        .frame(height: height)
    }
}

/// The top of Home: seven titles (two of them series) that slide by themselves every 7 seconds (unless turned off)
/// and can be swiped. It stops while something plays or starts, or the app is in the background.
struct HeroCarousel: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.scenePhase) private var phase
    let titles: [Title]
    var width: CGFloat
    /// Status bar height: the picture runs under it, the words stay below it.
    var topInset: CGFloat = 0
    var onArtwork: (String?) -> Void = { _ in }
    /// The slide showing (a paging scroll view, not a page TabView: that one kept its pictures out of the top
    /// safe area on iPad, leaving a dark band under the tab bar).
    @State private var pos: Int? = 0
    @State private var autoMoved = false
    private var index: Int { pos ?? 0 }

    /// Wide screens 0.5 × width (380–560). Phones: the whole 16:9 picture, then the logo, facts and buttons under
    /// it (owner: the tall crop showed only a slice of the picture), as on Android.
    /// Phones: the poster, whole and as large as fits (2:3, at most 620 pt tall).
    static func posterHeight(_ width: CGFloat) -> CGFloat { min(620, (width - 40) * 1.5) }

    static func height(_ width: CGFloat) -> CGFloat {
        width > 600 ? min(560, max(380, width * 0.5)) : 36 + posterHeight(width) + 20
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(spacing: 0) {
                    ForEach(Array(titles.enumerated()), id: \.element.id) { i, t in
                        Hero(title: t, wide: width > 600, top: topInset)
                            .frame(width: width, height: Self.height(width) + topInset)
                            .id(i)
                    }
                }
                .scrollTargetLayout()
            }
            .scrollTargetBehavior(.paging)
            .scrollPosition(id: $pos)
            .scrollBounceBehavior(.basedOnSize, axes: .horizontal)
            .ignoresSafeArea(edges: .top)
            if titles.count > 1 {
                HStack(spacing: 5) {
                    ForEach(titles.indices, id: \.self) { i in
                        Capsule().fill(i == index ? Theme.gold : Theme.text.opacity(0.25))
                            .frame(width: i == index ? 16 : 5, height: 3)
                    }
                }
                .animation(.easeOut(duration: 0.25), value: index)
                .padding(.bottom, 4)
                .accessibilityHidden(true)
            }
        }
        .ignoresSafeArea(edges: .top)
        .frame(height: Self.height(width) + topInset)
        .frame(maxWidth: .infinity)
        .onAppear {
            onArtwork(titles.first?.background)
            prefetch(index)
        }
        .onChange(of: pos) { _, p in
            let i = p ?? 0
            onArtwork(titles.indices.contains(i) ? titles[i].background : nil)
            // Streams are looked up ahead only for the first slide and for slides the user swipes to, one at a time.
            if autoMoved { autoMoved = false } else { prefetch(i) }
        }
        .task(id: "\(index)|\(phase == .active)|\(play.playing == nil)|\(play.finding == nil)|\(app.settings.carouselAutoSlide)") {
            guard app.settings.carouselAutoSlide, phase == .active, play.playing == nil, play.finding == nil, titles.count > 1 else { return }
            try? await Task.sleep(nanoseconds: 7_000_000_000)
            if Task.isCancelled { return }
            autoMoved = true
            withAnimation(.easeInOut(duration: 0.6)) { pos = (index + 1) % titles.count }
        }
    }

    private func prefetch(_ i: Int) {
        guard titles.indices.contains(i), titles[i].type == .movie, titles[i].isImdb else { return }
        play.prefetch(PlayTarget(title: titles[i], episode: nil), app: app)
    }
}

struct Hero: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let title: Title
    var wide = false
    /// Status bar height (phones put the picture below it).
    var top: CGFloat = 0

    var body: some View {
        if wide { cover } else { phone }
    }

    /// Phones: the title's whole poster, large and uncropped (owner: the wide picture cropped to a tall box showed a
    /// slice; shrunk to 16:9 it was too small). The poster carries the title, so no logo; the facts and buttons sit
    /// over its lower edge on a soft shade.
    private var phone: some View {
        GeometryReader { g in
            let h = HeroCarousel.posterHeight(g.size.width)
            ZStack(alignment: .bottom) {
                NavigationLink(value: title) {
                    Artwork(url: title.poster ?? title.background, fallback: title.name, requestWidth: ImageUrls.backdrop, maxPixels: 1600)
                }
                .buttonStyle(.plain)
                LinearGradient(stops: [.init(color: .clear, location: 0.6), .init(color: .black.opacity(0.82), location: 1)], startPoint: .top, endPoint: .bottom)
                    .allowsHitTesting(false)
                VStack(spacing: 12) {
                    Text(meta).font(.footnote.weight(.medium)).foregroundStyle(.white.opacity(0.85)).lineLimit(1)
                    buttons
                }
                .padding(.horizontal, 12)
                .padding(.bottom, 18)
            }
            .frame(width: h / 1.5, height: h)
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .frame(maxWidth: .infinity)
        }
        .padding(.top, top + 36)
    }

    private var cover: some View {
        ZStack(alignment: .bottom) {
            Artwork(url: title.background, alt: title.poster, fallback: "", alignment: .top, requestWidth: ImageUrls.backdrop, maxPixels: 1600)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .mask(LinearGradient(stops: [.init(color: .black, location: 0), .init(color: .black, location: 0.6), .init(color: .clear, location: 1)],
                                     startPoint: .top, endPoint: .bottom))
            // A light shade under the status bar / tab bar so they stay readable on bright pictures.
            LinearGradient(stops: [.init(color: .black.opacity(0.45), location: 0), .init(color: .clear, location: 0.22)], startPoint: .top, endPoint: .bottom)
            // Black, not the page colour, so the shade melts into the coloured wash behind instead of greying it.
            LinearGradient(stops: [.init(color: .clear, location: 0.5), .init(color: .black.opacity(0.4), location: 1)], startPoint: .top, endPoint: .bottom)
            // Kept simple, as on Android: the logo, one line of facts and the buttons, centred. No story on the cover.
            VStack(spacing: 0) {
                HeroLogo(title: title, maxWidth: wide ? 320 : 240, maxHeight: wide ? 96 : 72)
                    .shadow(color: .black.opacity(0.35), radius: 10, y: 2)
                Text(meta).font(.footnote.weight(.medium)).foregroundStyle(Theme.text.opacity(0.75))
                    .lineLimit(1).padding(.top, 12)
                buttons.padding(.top, 16)
            }
            .frame(maxWidth: wide ? 560 : .infinity)
            .padding(.horizontal, 20)
            .padding(.bottom, wide ? 30 : 24)
        }
        .clipped()
    }

    private var meta: String {
        [title.year, title.genres.prefix(2).joined(separator: " · "), title.type == .series ? "Series" : nil, title.rating.map { String(format: "★ %.1f", $0) }]
            .compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: "   ·   ")
    }

    /// Watch now (films: one-tap, tap again to stop) or Episodes (series: opens the page), then + and ⓘ, as on Android.
    private var buttons: some View {
        HStack(spacing: 10) {
            if title.type == .movie {
                let starting = play.finding?.title.id == title.id && play.finding?.episode == nil
                Button {
                    if starting { play.cancel() } else { play.play(PlayTarget(title: title, episode: nil), app: app) }
                } label: {
                    mainLabel(starting ? "Starting…" : "Watch now", spinning: starting)
                }
                .buttonStyle(PressableStyle())
            } else {
                NavigationLink(value: title) { mainLabel("Episodes", spinning: false) }.buttonStyle(PressableStyle())
            }
            let listed = app.inWatchlist(title)
            Button { Haptics.tap(); app.toggleWatchlist(title) } label: { RoundIcon(systemImage: listed ? "checkmark" : "plus") }
                .buttonStyle(.plain)
                .accessibilityLabel(listed ? "Remove from watchlist" : "Add to watchlist")
            NavigationLink(value: title) { RoundIcon(systemImage: "info.circle") }
                .buttonStyle(.plain)
                .accessibilityLabel("Details")
        }
    }

    private func mainLabel(_ text: String, spinning: Bool) -> some View {
        HStack(spacing: 6) {
            if spinning { ProgressView().tint(.black).controlSize(.small) }
            else { Image(systemName: "play.fill").font(.system(size: 16, weight: .semibold)) }
            Text(text).font(.headline)
        }
        .padding(.horizontal, 26).frame(height: 50)
        .background(Color.white, in: Capsule())
        .foregroundStyle(Color.black)
    }
}

/// The title's logo when there is one (its name shows until the logo loads), otherwise its name in display type.
struct HeroLogo: View {
    let title: Title
    var size: CGFloat = 34
    var alignment: HorizontalAlignment = .center
    var maxWidth: CGFloat = 280
    var maxHeight: CGFloat = 84
    var body: some View {
        if let logo = title.logo {
            RemoteImage(url: logo, contentMode: .fit, alignment: alignment == .leading ? .bottomLeading : .bottom, maxPixels: 700, keepPlaceholder: false,
                        contrastInk: Theme.text) { name }
                .frame(maxWidth: maxWidth, maxHeight: maxHeight, alignment: alignment == .leading ? .bottomLeading : .bottom)
                .accessibilityLabel(title.name)
        } else {
            name
        }
    }

    private var name: some View {
        Text(title.name).font(Theme.display(size)).foregroundStyle(Theme.text)
            .multilineTextAlignment(alignment == .leading ? .leading : .center).lineLimit(2).minimumScaleFactor(0.7)
            .frame(maxWidth: .infinity, alignment: alignment == .leading ? .leading : .center)
    }
}

/// Continue Watching (Android `ContinueCard`): portrait posters with an "S1 E2" tag, a progress line and
/// "1h 28m left". Tap plays from where you stopped (tap again while it starts to stop).
struct ContinueRow: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let items: [Progress]
    var title = "Continue Watching"

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionTitle(text: title)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(items) { p in
                        let starting = play.finding?.key == p.key
                        Button { if starting { play.cancel() } else { resume(p) } } label: {
                            ProgressPosterCard(poster: p.title.poster ?? p.title.background, name: p.title.name,
                                               tag: NextUp.parts(p.key).map { "S\($0.0) E\($0.1)" },
                                               progress: p.durationMs > 0 ? p.fraction : nil,
                                               detail: p.durationMs > 0 ? remainingLabel(p.durationMs - p.positionMs) : p.episodeLine,
                                               starting: starting)
                        }
                        .buttonStyle(PressableStyle())
                        .contextMenu {
                            Button("Remove from Continue", role: .destructive) { app.forget(p.key) }
                        }
                    }
                }
                .padding(.horizontal, 20)
            }
        }
    }

    private func resume(_ p: Progress) {
        var ep: Episode?
        if let (s, n) = NextUp.parts(p.key) {
            ep = Episode(id: p.key, season: s, number: n, name: p.episodeLine?.components(separatedBy: " · ").dropFirst().joined(separator: " · ") ?? "Episode \(n)")
        }
        play.play(PlayTarget(title: p.title, episode: ep), app: app)
    }
}

/// Batch G: "Your scenes" on Home — saved moments (Player → Moment, under the timeline), newest first, up to 20.
/// Tap plays from that place; long-press: Play from here, Show the scene, a note, Delete. "See all" opens every moment.
struct ScenesRow: View {
    let moments: [Moment]
    var title = "Your scenes"

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .firstTextBaseline) {
                Text(title).font(.title3.weight(.semibold)).foregroundStyle(Theme.text)
                Spacer()
                NavigationLink { MomentsListView() } label: {
                    Text("See all").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.gold)
                }
            }
            .padding(.horizontal, 20)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(moments) { m in SceneCard(moment: m) }
                }
                .padding(.horizontal, 20)
            }
        }
    }
}

/// A saved moment as a 16:9 card: its frame picture (else the title's backdrop) with the name small over the bottom,
/// then the line in quotes (else the note, else the time) and "1:42:10 · S1 E2".
struct SceneCard: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let moment: Moment
    var width: CGFloat = 240
    @State private var showScene = false
    @State private var confirmDelete = false
    @State private var editing = false
    @State private var note = ""

    var body: some View {
        Button { play.play(moment: moment, app: app) } label: {
            VStack(alignment: .leading, spacing: 6) {
                Artwork(url: app.moments.picture(moment.id).absoluteString, alt: moment.backdrop, fallback: moment.displayName,
                        requestWidth: 780, maxPixels: 640)
                    .frame(width: width, height: width * 9 / 16)
                    .overlay(alignment: .bottomLeading) {
                        Text(moment.displayName).font(.caption2.weight(.semibold)).foregroundStyle(Color.white).lineLimit(1)
                            .padding(.horizontal, 8).padding(.top, 14).padding(.bottom, 6)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(LinearGradient(colors: [Color.black.opacity(0), Color.black.opacity(0.7)], startPoint: .top, endPoint: .bottom))
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                Text(moment.cardTitle).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                    .lineLimit(2).multilineTextAlignment(.leading)
                Text(moment.cardDetail).font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary).lineLimit(1)
            }
            .frame(width: width, alignment: .leading)
        }
        .buttonStyle(PressableStyle())
        .contextMenu {
            Button { play.play(moment: moment, app: app) } label: { Label("Play from here", systemImage: "play.fill") }
            if !moment.scene.isEmpty {
                Button { showScene = true } label: { Label("Show the scene", systemImage: "text.quote") }
            }
            Button { note = moment.note; editing = true } label: { Label(moment.note.isEmpty ? "Add a note" : "Edit note", systemImage: "square.and.pencil") }
            Button(role: .destructive) { confirmDelete = true } label: { Label("Delete", systemImage: "trash") }
        }
        .sheet(isPresented: $showScene) { SceneSheet(moment: moment) }
        .confirmationDialog("Delete this moment?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) { app.deleteMoment(moment.id) }
            Button("Cancel", role: .cancel) {}
        } message: { Text("\(moment.displayName) at \(Moment.clock(moment.positionMs))") }
        .alert("Note", isPresented: $editing) {
            TextField("Favourite dialogue…", text: $note)
            Button("Save") { app.setMomentNote(moment.id, note) }
            Button("Cancel", role: .cancel) {}
        } message: { Text("Up to \(Moment.noteMax) characters.") }
        .accessibilityLabel("\(moment.displayName), \(moment.cardTitle), \(moment.cardDetail)")
    }
}

/// The lines saved with a moment (10 seconds either side), with their times; tap one to play from there.
struct SceneSheet: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.dismiss) private var dismiss
    let moment: Moment

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(Array(moment.scene.enumerated()), id: \.offset) { _, l in
                        Button { start(l.ms) } label: {
                            HStack(alignment: .firstTextBaseline, spacing: 12) {
                                Text(Moment.clock(l.ms)).font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary)
                                    .frame(width: 64, alignment: .leading)
                                Text(l.text).foregroundStyle(l.text == moment.line ? Theme.gold : Theme.text)
                                    .multilineTextAlignment(.leading)
                            }
                        }
                    }
                } footer: { Text("Saved from the subtitles at \(Moment.clock(moment.positionMs)). Tap a line to play from there.") }
            }
            .navigationTitle(moment.displayName)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
    }

    private func start(_ ms: Int64) {
        dismiss()
        // After the sheet has gone, so the player can come up.
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 400_000_000)
            play.play(moment: moment, app: app, at: ms)
        }
    }
}

/// Every saved moment ("See all" from Your scenes): the same cards as Library → Moments.
struct MomentsListView: View {
    @EnvironmentObject var app: AppModel
    private let columns = [GridItem(.adaptive(minimum: 200), spacing: 12)]

    var body: some View {
        ScrollView {
            if app.momentList.isEmpty {
                Text("While watching, tap Moment under the timeline in the player to save a moment, and it will appear here.")
                    .font(.subheadline).foregroundStyle(Theme.secondary).padding(20)
            }
            LazyVGrid(columns: columns, alignment: .leading, spacing: 18) {
                ForEach(app.momentList) { m in MomentCard(moment: m) }
            }
            .padding(20)
        }
        .background(Theme.background)
        .navigationTitle("Moments")
        .toolbar(.visible, for: .navigationBar)
    }
}
