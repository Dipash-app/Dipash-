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
            .task { if model.featured.isEmpty { await model.load(app) } }
            .task(id: progressKey) { await model.refreshUpNext(app) }
            .task(id: "\(app.tmdbConnected)|\(progressKey)|\(app.library.watchlist.count)") { await model.refreshBecause(app) }
            .task(id: app.addons.map(\.url).joined(separator: ",")) { await model.refreshAddons(app) }
            .task(id: heroArt) { if let a = heroArt { glow = await ArtworkTint.glow(a) } }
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
        VStack(alignment: .leading, spacing: 36) {
            // Batch F: only when something was finished on this day in an earlier year; closable for the day.
            if !app.onThisDayHiddenToday, let otd = MuseumMath.onThisDay(Array(app.library.progress.values)) {
                OnThisDayCard(day: otd) { app.hideOnThisDay() }.padding(.horizontal, 20)
            }
            let cont = app.library.continueWatching
            if !cont.isEmpty { ContinueRow(items: cont) }
            if !model.upNext.isEmpty { upNextRow }
            if let p = model.pick {
                TitleLink(title: p) { BackdropCard(title: model.filled(p), label: "Tonight’s pick") }
                    .padding(.horizontal, 20)
            }
            ForEach(model.because) { b in PosterRow(title: b.heading, titles: b.items) }
            if !app.library.watchlist.isEmpty { PosterRow(title: "Your Watchlist", titles: model.filled(app.library.watchlist)) }
            if model.loading && model.movies.isEmpty {
                ForEach(0..<3, id: \.self) { _ in PosterRowPlaceholder() }
            }
            if !model.movies.isEmpty { PosterRow(title: "Trending Movies", titles: model.filled(model.movies)) }
            if !model.series.isEmpty { PosterRow(title: "Trending Series", titles: model.filled(model.series)) }
            if !model.newThisYear.isEmpty { PosterRow(title: "New This Year", titles: model.filled(model.newThisYear)) }
            if !model.topRated.isEmpty { PosterRow(title: "All-Time Greats", titles: model.filled(model.topRated), subtitle: "The highest rated films") }
            ForEach(model.addonRows) { r in PosterRow(title: r.row.name, titles: model.filled(r.items), subtitle: "From \(r.row.addonName)") }
        }
        .padding(.top, 24)
    }

    private var upNextRow: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionTitle(text: "Continue Series")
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
    static func height(_ width: CGFloat) -> CGFloat {
        width > 600 ? min(560, max(380, width * 0.5)) : 36 + (width - 40) * 9 / 16 + 250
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

    /// Phones: the whole picture, rounded, then the logo, one line of facts and the buttons, centred.
    private var phone: some View {
        VStack(spacing: 0) {
            NavigationLink(value: title) {
                Color.clear
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .overlay { Artwork(url: title.background, alt: title.poster, fallback: "", requestWidth: ImageUrls.backdrop, maxPixels: 1600) }
                    .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            }
            .buttonStyle(PressableStyle())
            .padding(.horizontal, 20)
            HeroLogo(title: title, maxWidth: 240, maxHeight: 72)
                .padding(.top, 18)
            Text(meta).font(.footnote.weight(.medium)).foregroundStyle(Theme.text.opacity(0.75))
                .lineLimit(1).padding(.top, 12)
            buttons.padding(.top, 16)
            Spacer(minLength: 0)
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
            RemoteImage(url: logo, contentMode: .fit, alignment: alignment == .leading ? .bottomLeading : .bottom, maxPixels: 700, keepPlaceholder: false) { name }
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

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionTitle(text: "Continue Watching")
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
