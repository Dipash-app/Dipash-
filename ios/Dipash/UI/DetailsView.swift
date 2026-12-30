import SwiftUI

/// A title's page, laid out like Android's: artwork, logo, meta line, age plate, coloured score badges, Play with
/// round buttons, story, makers and cast, episodes, the franchise and recommendations.
struct DetailsView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.openURL) private var openURL
    let title: Title
    @State private var details: TitleDetails?
    @State private var error: String?
    @State private var reload = 0
    @State private var season = 1
    @State private var extras: TmdbTitleExtras?
    @State private var extrasFor: String?
    /// Why TMDB couldn't add photos and more (shown, never swallowed).
    @State private var tmdbNote: String?
    @State private var universe: Universe?
    @State private var scores: [ExternalRating] = []
    @State private var scoreNote: String?
    @State private var glow: ArtworkGlow?
    /// The page is being scrolled (iOS 18): the glow holds still meanwhile.
    @State private var scrolling = false
    /// The page has scrolled past the picture: a slim bar with the logo shows at the top.
    @State private var collapsed = false
    @State private var storyOpen = false
    /// Batch E: photos from Wikidata for people TMDB has none for (TMDB person id → Commons address).
    @State private var wikiPhotos: [Int: String] = [:]
    /// Batch E Déjà vu: "Shares … with …, which you finished" (only with real overlap).
    @State private var dejaVu: String?
    @State private var connectTwo = false
    /// Batch F: the capsule editor, and the capsule page.
    @State private var editingCapsule = false
    @State private var showCapsule = false
    /// The tall cover (upright iPhone) and its silent trailer (TallCover, SilentTrailer).
    @StateObject private var trailer = TrailerController()
    @State private var coverScroll = CoverScroll()
    /// The page's window is upright and narrow (TallCover.applies), and how wide it is.
    @State private var tallNow = false
    @State private var coverWidth: CGFloat = 0
    /// The setting, Low Power Mode, Low Data Mode, Wi-Fi and TMDB, read once as the page opens.
    @State private var trailerOK = false
    /// The glow's strongest spots and the page, for the cover's fade guard.
    @State private var coverBehind: [UInt32] = []
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.colorScheme) private var colorScheme

    private var t: Title { details?.title ?? title }
    /// Cinema Journal with an iPad's room (JournalRoot sets it; false on the classic page and in narrow Split View).
    @Environment(\.journalWide) private var journalWide
    /// The phone layout: on a phone; in the Journal, also an iPad in narrow Split View or Slide Over (size classes, not
    /// the device, so the Journal follows the room it has). The classic page keeps its device rule.
    private var phone: Bool {
        if Theme.journal { return !journalWide }
        return UIDevice.current.userInterfaceIdiom != .pad
    }
    /// Journal on an iPad with room: the title, actions and story keep to a readable column with wider margins.
    private var journalPad: Bool { Theme.journal && journalWide }

    var body: some View {
        // No system top bar here (it left a dark band above the picture); a round back button floats instead.
        trailerWiring(GeometryReader { geo in page(geo) }
        // Over a glow the second text and brass words lean toward the main text (GlowInkStyle).
        .environment(\.glowLean, glow != nil)
        // With the tall cover the back button leaves the top left before the trailer's player shows there.
        .floatingBackButton(shown: !tallNow || trailer.backOnTop)
        .toolbar(.hidden, for: .tabBar)
        .task(id: reload) { await load() }
        .task(id: "\(reload)|\(app.tmdbConnected)|\(details != nil)") { await loadExtras() }
        .task(id: "\(app.mdbListConnected)") { await loadScores() }
        .task(id: playTarget?.key ?? "") {
            // Streams are looked up as soon as the Play target is known, so Play starts at once.
            if let p = playTarget { play.prefetch(p, app: app) }
        }
        .task(id: t.background ?? t.poster ?? "") { glow = await ArtworkTint.glow(t.background ?? t.poster) })
        .sheet(isPresented: $editingCapsule) { CapsuleEditor(title: t, existing: app.capsule(t.id)).environmentObject(app) }
        .navigationDestination(isPresented: $showCapsule) { CapsulePage(key: CapsuleMath.showKey(t.id)) }
        .sheet(isPresented: $connectTwo) {
            if let ex = extras {
                ConnectTwoSheet(a: t, aCast: ex.cast, aCrew: ex.crew, aKey: "\(t.type.rawValue):\(ex.tmdbId)").environmentObject(app)
            }
        }
    }

    /// The page inside the window's geometry (the status bar's height, the width, upright or not).
    @ViewBuilder private func page(_ geo: GeometryProxy) -> some View {
        let inset = geo.safeAreaInsets.top
        // Upright iPhone (or as narrow an iPad window): the tall cover from the very top, behind the status bar.
        let tall = TallCover.applies(tv: false, width: geo.size.width, height: geo.size.height)
        let cover = TallCover.layout(width: geo.size.width, statusBar: inset)
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                if tall {
                    // The page starts under the status bar (nothing in it, the player included, ever goes under the
                    // clock); the cover behind it runs up under the bar.
                    TallHeader(layout: cover, trailer: trailer, videoId: trailerId, back: { dismiss() })
                        .background(GeometryReader { g in Color.clear.preference(key: DetailScrollKey.self, value: g.frame(in: .named("detailScroll")).minY - inset) })
                } else {
                    // The status bar height, read live outside the scroll view (like Home): the picture reaches up under it.
                    backdrop(top: inset)
                }
                if let e = error, details == nil {
                    ErrorState(message: e) { error = nil; reload += 1 }
                } else if let d = details {
                    head(d)
                    sections(d)
                } else {
                    placeholder
                }
            }
            .padding(.bottom, 40)
            // Exactly as wide as the screen, read live (follows rotation): a wide picture or row can never push text
            // off the right edge, and the page never stays portrait-width in landscape.
            .frame(width: geo.size.width)
            .clipped()
        }
        .padding(.top, tall ? inset : 0)
        .background { pageBackground(tall ? cover : nil, width: geo.size.width) }
        .glowScrollWatch($scrolling)
        .ignoresSafeArea(edges: .top)
        .coordinateSpace(name: "detailScroll")
        .onPreferenceChange(DetailScrollKey.self) { y in
            coverScroll.set(y)
            let now = y < -(phone ? 180 : 440)
            if now != collapsed { withAnimation(.easeOut(duration: 0.2)) { collapsed = now } }
        }
        .overlay(alignment: .top) { if collapsed { slimBar(top: geo.safeAreaInsets.top).transition(.opacity) } }
        .onChange(of: "\(tall)|\(geo.size.width)|\(geo.size.height)|\(inset)", initial: true) {
            tallNow = tall
            coverWidth = geo.size.width
            coverScroll.measure(inset: inset, player: cover.player, bottom: inset + geo.size.height + geo.safeAreaInsets.bottom)
        }
    }

    /// The page's colour and glow, and the tall cover over them (`cover` nil: no tall cover).
    private func pageBackground(_ cover: TallCover.Layout?, width: CGFloat) -> some View {
        let behind: [UInt32] = coverBehind.isEmpty ? [Theme.palette.background] : coverBehind
        let moving: Bool = !scrolling && play.playing == nil && !trailer.playerShown
        return ZStack {
            Theme.background
            // The Journal's glow is the editorial one (clearer on paper, "Your theme" mixed in); still behind the player
            // and the trailer.
            AmbientGlow(glow: glow, editorial: Theme.journal, moving: moving)
            if let c = cover {
                TallCoverLayer(textless: extras?.textlessPoster, backdrop: t.background, poster: t.poster, width: width,
                               layout: c, blurred: trailer.playerShown, behind: behind,
                               inks: coverInks, iconsLight: colorScheme == .dark, scroll: coverScroll)
            }
        }
        .ignoresSafeArea()
    }

    /// The tall cover's fade guard and the silent trailer: when it may play, what drives it and what stops it.
    private func trailerWiring<V: View>(_ content: V) -> some View {
        content
        .task(id: "\(glow?.top ?? 0)|\(glow?.bottom ?? 0)|\(Theme.key)|\(Theme.journal)") { coverBehind = behindCover() }
        // The silent trailer: the setting, Low Power Mode, Low Data Mode and Wi-Fi are read once as the page opens, so
        // nothing changes under the reader. Needs TMDB (the official-trailer rule).
        .task(id: "\(t.id)|\(app.settings.silentTrailer.rawValue)|\(app.tmdbConnected)") {
            let mode = app.settings.silentTrailer
            guard mode != .off, app.tmdbConnected else { trailerOK = false; return }
            let net = await TrailerNetwork.conditions()
            trailerOK = SilentTrailer.allowed(mode, tv: false, phone: true, powerSave: ProcessInfo.processInfo.isLowPowerModeEnabled,
                                              unmeteredWifi: net.unmeteredWifi, lowData: net.lowData)
        }
        .task(id: trailerId.map { "\($0)|\(trailer.key)" } ?? "none") { if trailerId != nil { await trailer.drive() } }
        .onReceive(coverScroll.$playerVisible.removeDuplicates()) { trailer.setVisible($0) }
        .onChange(of: trailerId) { _, id in if id == nil { trailer.send(.leave) } }
        .onAppear { trailer.setAppeared(true) }
        .onDisappear { trailer.setAppeared(false) }
        .onChange(of: scenePhase, initial: true) { _, p in trailer.setActive(p == .active) }
        // Watch stops the trailer for good; another screen over the page stops it too.
        .onChange(of: play.finding != nil || play.playing != nil) { _, busy in if busy { trailer.send(.watch) } }
        .onChange(of: play.sourcesFor != nil) { _, open in if open { trailer.send(.leave) } }
    }

    // ---------- Header ----------

    /// The silent trailer's video: TMDB's official trailer, on the tall cover, with the trailer allowed and room for
    /// YouTube's 200 by 200 minimum.
    private var trailerId: String? {
        guard tallNow, trailerOK, SilentTrailer.bigEnough(width: coverWidth, height: coverWidth * 9 / 16) else { return nil }
        return SilentTrailer.pick((extras?.videos ?? []).map { (key: $0.key, type: $0.type) })
    }

    /// The words that sit on the end of the cover's fade, as the page shows them (leaned over a glow).
    private var coverInks: [UInt32] {
        let p = Theme.palette
        let lean = glow != nil
        return [p.text, lean ? Glow.ink(p.textSecondary, text: p.text) : p.textSecondary, lean ? Glow.ink(Theme.accentHex, text: p.text) : Theme.accentHex]
    }

    /// The glow's strongest spots (as AmbientGlow paints them) and the page.
    private func behindCover() -> [UInt32] {
        let p = Theme.palette
        return TallCover.glowBehind(bg: p.background, glow: glow?.hexes, dark: p.dark, editorial: Theme.journal,
                                    themeColour: Theme.journal ? Theme.glowTheme : nil, inks: [p.text, Glow.ink(p.textSecondary, text: p.text)])
    }

    /// Shown once the picture has scrolled away: the logo in the middle, My List on the right, over a blurred band
    /// in the page's colour. The floating back button sits on its left.
    private func slimBar(top: CGFloat) -> some View {
        let listed = app.inWatchlist(t)
        return HStack {
            Spacer(minLength: 72)
            HeroLogo(title: t, size: 18, maxWidth: 160, maxHeight: 34)
            Spacer(minLength: 72)
        }
        .overlay(alignment: .trailing) {
            Button { Haptics.tap(); app.toggleWatchlist(t) } label: {
                Image(systemName: listed ? "checkmark" : "plus").font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(listed ? Theme.gold : .white).frame(width: 44, height: 44)
            }
            .buttonStyle(.plain).padding(.trailing, 12)
            .accessibilityLabel(listed ? "Remove from Watchlist" : "Add to Watchlist")
        }
        .frame(height: 56)
        .padding(.top, top)
        .background {
            ZStack {
                Rectangle().fill(.ultraThinMaterial).environment(\.colorScheme, .dark)
                (glow.map { Color(hex: Glow.shade($0.top, sat: 0.45...0.8, val: 0.22...0.34)) } ?? Theme.background).opacity(0.75)
            }
            .ignoresSafeArea(edges: .top)
        }
    }

    @ViewBuilder private func backdrop(top topInset: CGFloat) -> some View {
        if phone {
            // Phones: the whole 16:9 picture under the status bar (owner: the tall crop showed only a slice), as on Android.
            Color.clear
                .aspectRatio(16 / 9, contentMode: .fit)
                .overlay { Artwork(url: t.background, alt: t.poster, fallback: "", requestWidth: ImageUrls.backdrop, maxPixels: 1600) }
                .clipped()
                .mask(LinearGradient(stops: [.init(color: .black, location: 0), .init(color: .black, location: 0.75), .init(color: .clear, location: 1)],
                                     startPoint: .top, endPoint: .bottom))
                .padding(.top, topInset)
                .frame(maxWidth: .infinity)
                .background(GeometryReader { g in Color.clear.preference(key: DetailScrollKey.self, value: g.frame(in: .named("detailScroll")).minY) })
                .padding(.bottom, -20)
        } else {
            tallBackdrop(top: topInset)
        }
    }

    private func tallBackdrop(top topInset: CGFloat) -> some View {
        Artwork(url: t.background, alt: t.poster, fallback: "", alignment: .top, requestWidth: ImageUrls.backdrop, maxPixels: 1600)
            .frame(height: 540 + topInset)
            .frame(maxWidth: .infinity)
            .mask(LinearGradient(stops: [.init(color: .black, location: 0), .init(color: .black, location: 0.5), .init(color: .clear, location: 1)],
                                 startPoint: .top, endPoint: .bottom))
            .overlay(LinearGradient(stops: [.init(color: .black.opacity(0.5), location: 0), .init(color: .clear, location: 0.25)], startPoint: .top, endPoint: .bottom))
            // Where the picture is now, to show the slim logo bar once it has scrolled away.
            .background(GeometryReader { g in Color.clear.preference(key: DetailScrollKey.self, value: g.frame(in: .named("detailScroll")).minY) })
            .padding(.bottom, -90)
    }

    /// Cinemeta's score is IMDb's; TMDB's comes from the extras. MDBList, with a key, gives every site.
    private var badges: [ExternalRating] {
        if !scores.isEmpty { return scores }
        var out: [ExternalRating] = []
        if let r = t.rating, t.isImdb { out.append(ExternalRating(source: .imdb, value: r, display: String(format: "%.1f", r))) }
        if let s = extras?.score ?? (t.isImdb ? nil : t.rating) { out.append(ExternalRating(source: .tmdb, value: s, display: "\(Int((s * 10).rounded()))%")) }
        return out
    }

    /// Logo and genres over the bottom of the picture, a wide Play button with ⋯ beside it, a row of labelled
    /// actions, then the facts (year, length, age rating), the scores, the director and the story.
    private func head(_ d: TitleDetails) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            // Cinema Journal: a brass kicker and the title in the display face instead of the logo.
            if Theme.journal { JournalTitleBlock(title: t) } else { classicTitle }
            actions(d).padding(.top, 18)
            if capsulePrompt {
                CapsulePromptCard(name: t.name, save: { editingCapsule = true }, notNow: { app.dismissCapsulePrompt(t.id) })
                    .padding(.top, 18)
                    .onAppear { app.capsulePromptShown(t.id) }
                    .transition(.opacity)
            }
            facts.padding(.top, 22)
            if let r = dejaVu {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Why you might like it").font(.caption.weight(.semibold)).foregroundStyle(GlowInkStyle.brassInk)
                    Text(r).font(.subheadline).foregroundStyle(Theme.text.opacity(0.85)).fixedSize(horizontal: false, vertical: true)
                }
                .padding(.top, 12)
            }
            if !badges.isEmpty { RatingBadges(scores: badges, behind: RatingInk.behind(page: Theme.palette.background, glow: glow?.hexes, dark: Theme.isDark)).padding(.top, 12) }
            else if let n = scoreNote { Text(n).font(.caption).foregroundStyle(GlowInkStyle.quiet).padding(.top, 12) }
            if Theme.journal {
                journalStory(d)
            } else {
                classicStory(d)
            }
            if let n = tmdbNote {
                Text(n).font(.caption).foregroundStyle(GlowInkStyle.quiet).padding(.top, 10)
            }
        }
        .frame(maxWidth: journalPad ? 720 : .infinity, alignment: .leading)
        .padding(.horizontal, 20)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// The logo with the genres under it, centred (the classic page).
    private var classicTitle: some View {
        VStack(spacing: 0) {
            HeroLogo(title: t, size: 34, maxWidth: 300, maxHeight: 100)
                .shadow(color: .black.opacity(0.35), radius: 12, y: 2)
            if !genreLine.isEmpty {
                Text(genreLine).font(.subheadline.weight(.medium)).foregroundStyle(Theme.text.opacity(0.7)).lineLimit(1)
                    .padding(.top, 12)
            }
        }
        .frame(maxWidth: .infinity)
    }

    /// Cinema Journal: the story as an article, Before You Watch, Beyond the Frame, then "DIRECTED BY".
    @ViewBuilder private func journalStory(_ d: TitleDetails) -> some View {
        if let o = t.overview, !o.isEmpty { JournalIntro(overview: o) }
        BeforeYouWatchCard(title: t)
        FrameTeaser(title: t)
        if !d.directors.isEmpty {
            JournalDirector(directors: d.directors, person: app.tmdbConnected ? JournalDirector.person(directors: d.directors, crew: extras?.crew) : nil)
        }
    }

    /// The director line and the story that opens on a tap (the classic page).
    @ViewBuilder private func classicStory(_ d: TitleDetails) -> some View {
        if !d.directors.isEmpty {
            (Text(d.directors.count > 1 ? "Directors  " : "Director  ").foregroundStyle(Theme.text.opacity(0.55))
             + Text(d.directors.prefix(3).joined(separator: ", ")).foregroundStyle(Theme.text.opacity(0.9)))
                .font(.subheadline.weight(.medium)).lineLimit(2).padding(.top, 14)
        }
        if let o = t.overview, !o.isEmpty {
            VStack(alignment: .leading, spacing: 4) {
                Text(o).font(.body).foregroundStyle(Theme.text.opacity(0.9))
                    .lineLimit(storyOpen ? nil : 3)
                if o.count > 160 {
                    Text(storyOpen ? "Show less" : "Show more").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text.opacity(0.6))
                }
            }
            .contentShape(Rectangle())
            .onTapGesture { withAnimation(.easeOut(duration: 0.2)) { storyOpen.toggle() } }
            .padding(.top, 12)
        }
    }

    private var genreLine: String { t.genres.prefix(3).joined(separator: "  •  ") }

    /// "2026   1h 43m   [PG]": bold, left-aligned.
    private var facts: some View {
        let seasons = details?.seasons.filter { $0 > 0 }.count ?? 0
        let parts = [t.year, details?.runtime, t.type == .series && seasons > 0 ? "\(seasons) season\(seasons == 1 ? "" : "s")" : nil]
            .compactMap { $0 }.filter { !$0.isEmpty }
        return HStack(spacing: 16) {
            ForEach(parts, id: \.self) { Text($0).font(.headline).foregroundStyle(Theme.text) }
            if let r = extras?.rating { AgeBadge(rating: r) }
        }
    }

    /// What Play plays: the film, or for a series the episode to resume, the next one, or the first.
    private var nextUp: NextUp.Pick? {
        guard let eps = details?.episodes, !eps.isEmpty else { return nil }
        let entries = app.library.progress.values.filter { $0.key.hasPrefix(t.id + ":") }
        return NextUp.pick(eps, Array(entries), today: NextUp.today())
    }

    private var playTarget: PlayTarget? {
        guard details != nil else { return nil }
        if t.type == .movie { return PlayTarget(title: t, episode: nil) }
        return nextUp.map { PlayTarget(title: t, episode: $0.episode) }
    }

    private func playLabel(_ target: PlayTarget, _ up: NextUp.Pick?) -> String {
        if t.type == .series, let up { return "\(up.resume ? "Resume" : "Play") \(up.episode.label)" }
        return app.library.resumeMs(target.key) != nil ? "Resume" : "Watch now"
    }

    /// The Play button's face: white and round (classic), or brass with square corners and small capitals ("WATCH FILM",
    /// "RESUME S1 E2", "PLAY S1 E2") in the Cinema Journal. Same spinner either way.
    @ViewBuilder private func playFace(_ target: PlayTarget, _ up: NextUp.Pick?, _ starting: Bool) -> some View {
        if Theme.journal {
            let label = t.type == .movie ? "Watch film" : playLabel(target, up)
            JournalPlayFace(text: starting ? "Starting…" : label, starting: starting)
        } else {
            HStack(spacing: 8) {
                if starting { ProgressView().tint(.black).controlSize(.small) }
                else { Image(systemName: "play.fill").font(.system(size: 18, weight: .semibold)) }
                Text(starting ? "Starting…" : playLabel(target, up)).lineLimit(1).minimumScaleFactor(0.75)
            }
            .font(.headline)
            .frame(maxWidth: .infinity).frame(height: 54)
            .background(Color.white, in: Capsule())
            .foregroundStyle(Color.black)
        }
    }

    private func actions(_ d: TitleDetails) -> some View {
        let listed = app.inWatchlist(t)
        let fav = app.isFavourite(t)
        // The studio's own trailer from TMDB when there is one, else the catalogue's.
        let official = extras?.videos.first(where: { $0.type == "Trailer" })?.key ?? extras?.videos.first?.key
        let trailer = (official ?? d.trailerYoutubeId).flatMap { URL(string: "https://www.youtube.com/watch?v=\(HTTP.enc($0))") }
        return VStack(spacing: 18) {
            HStack(spacing: 12) {
                if let target = playTarget {
                    let starting = play.finding?.key == target.key
                    let up = nextUp
                    Button {
                        self.trailer.send(.watch)
                        if starting { play.cancel() } else { play.play(target, app: app) }
                    } label: {
                        playFace(target, up, starting)
                    }
                    .buttonStyle(PressableStyle())
                } else {
                    Capsule().fill(Theme.text.opacity(0.12)).frame(height: 54).frame(maxWidth: .infinity)
                }
                Menu {
                    if let target = playTarget {
                        Button { play.showSources(target, app: app) } label: { Label("All sources", systemImage: "list.bullet") }
                    }
                    Button { Haptics.tap(); app.toggleFavourite(t) } label: {
                        Label(fav ? "Remove from favourites" : "Add to favourites", systemImage: fav ? "heart.slash" : "heart")
                    }
                    if t.type == .movie && t.isImdb {
                        let watched = app.library.progress[t.id]?.finished == true
                        Button { app.setWatched(key: t.id, title: t, episodeLine: nil, watched: !watched) } label: {
                            Label(watched ? "Mark as not watched" : "Mark as watched", systemImage: watched ? "eye.slash" : "checkmark.circle")
                        }
                    }
                    if let u = trailer { Button { openURL(u) } label: { Label("Trailer", systemImage: "play.rectangle") } }
                    if hasCapsuleMenu {
                        Button { openCapsule() } label: { Label("Memory capsule", systemImage: "sparkles") }
                    }
                    if app.tmdbConnected, extras != nil {
                        Button { connectTwo = true } label: { Label("How are these two connected?", systemImage: "point.3.connected.trianglepath.dotted") }
                    }
                } label: {
                    Image(systemName: "ellipsis").font(.system(size: 20, weight: .bold)).foregroundStyle(Theme.text)
                        .frame(width: 54, height: 54).background(Theme.text.opacity(0.14), in: Circle())
                }
                .accessibilityLabel("More")
            }
            .frame(maxWidth: phone ? .infinity : 520)
            HStack(alignment: .top, spacing: 0) {
                labelled(listed ? "In My List" : "My List") {
                    Button { Haptics.tap(); app.toggleWatchlist(t) } label: { RoundIcon(systemImage: listed ? "checkmark" : "plus", tint: listed ? Theme.gold : nil) }
                        .buttonStyle(.plain).accessibilityLabel(listed ? "Remove from Watchlist" : "Add to Watchlist")
                }
                if let target = playTarget {
                    labelled("Download") { DownloadButton(target: target) }
                    labelled("Sources") {
                        Button { play.showSources(target, app: app) } label: { RoundIcon(systemImage: "list.bullet") }
                            .buttonStyle(.plain).accessibilityLabel("All sources")
                    }
                }
                if let u = trailer {
                    labelled("Trailer") {
                        Button { openURL(u) } label: { RoundIcon(systemImage: "play.rectangle") }.buttonStyle(.plain).accessibilityLabel("Trailer")
                    }
                }
                labelled("Favourite") {
                    Button { Haptics.tap(); app.toggleFavourite(t) } label: { RoundIcon(systemImage: fav ? "heart.fill" : "heart", tint: fav ? Theme.gold : nil) }
                        .buttonStyle(.plain).accessibilityLabel(fav ? "Remove from favourites" : "Add to favourites")
                }
            }
            .frame(maxWidth: phone ? .infinity : 520)
        }
        // The Journal on an iPad sets its column to the left, like the title above it.
        .frame(maxWidth: .infinity, alignment: journalPad ? .leading : .center)
    }

    // ---------- Memory capsule (Batch F) ----------

    /// "Save a memory of …?": right after this film, or the last episode of the latest season, finished playing.
    private var capsulePrompt: Bool {
        guard let c = app.capsuleCandidate, c.showKey == t.id, app.capsule(t.id) == nil else { return false }
        if t.type == .movie { return true }
        guard let s = c.season, let e = c.episode, let eps = details?.episodes, !eps.isEmpty else { return false }
        return CapsuleMath.isSeriesFinale(season: s, episode: e, episodes: eps.map { (season: $0.season, number: $0.number) })
    }

    /// The ⋯ menu offers the capsule for titles with a capsule, finished, or with any watch history.
    private var hasCapsuleMenu: Bool {
        app.capsule(t.id) != nil || CapsuleMath.hasHistory(t.id, progress: Array(app.library.progress.values))
    }

    private func openCapsule() {
        if app.capsule(t.id) != nil { showCapsule = true } else { editingCapsule = true }
    }

    private func labelled<C: View>(_ text: String, @ViewBuilder _ content: () -> C) -> some View {
        VStack(spacing: 6) {
            content()
            Text(text).font(.caption2.weight(.medium)).foregroundStyle(Theme.text.opacity(0.65)).lineLimit(1)
        }
        .frame(maxWidth: .infinity)
    }

    // ---------- Sections ----------

    @ViewBuilder private func sections(_ d: TitleDetails) -> some View {
        VStack(alignment: .leading, spacing: 36) {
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
                .padding(.bottom, -20)
            }
            let makers = makersList(d)
            let cast = castList(d)
            if !makers.isEmpty { people("Directors & makers", makers, crew: true, hint: true) }
            if !cast.isEmpty { people("Cast", cast, crew: false, hint: makers.isEmpty) }
            if app.tmdbConnected, let ex = extras {
                let picked = Connections.pickPeople(cast: ex.cast, crew: ex.crew)
                if picked.count >= 2 {
                    ConnectionsSection(people: picked, excludeKey: "\(t.type.rawValue):\(ex.tmdbId)", finished: app.finishedRefs(excluding: t.id))
                }
            }
            if !d.episodes.isEmpty { episodes(d) }
            if let v = extras?.videos, !v.isEmpty { videos(v) }
            if let u = universe { UniverseRow(universe: u) }
            else if let col = extras?.collection, col.parts.count > 1 { PosterRow(title: col.name, titles: col.parts, subtitle: "\(col.parts.count) films") }
            if let r = extras?.recommendations, !r.isEmpty { PosterRow(title: "Recommendations", titles: r) }
            if let s = extras?.similar, !s.isEmpty { PosterRow(title: "More like this", titles: s) }
            // Cinema Journal: under the similar films, the genre's own page.
            if Theme.journal, let ex = extras, !ex.similar.isEmpty || !ex.recommendations.isEmpty {
                JournalDiscoverMore(type: t.type, genres: t.genres)
            }
            if t.isImdb { BehindTheFilmRow(imdb: t.id) }
        }
        .padding(.top, 20)
    }

    /// TMDB crew (one box per person, jobs joined); without TMDB, the catalog's directors and four writers.
    private func makersList(_ d: TitleDetails) -> [Person] {
        if let crew = extras?.crew, !crew.isEmpty { return Tmdb.makers(withWikiPhotos(crew)) }
        let dirs = d.directors.enumerated().map { Person(id: -1 - $0.offset, name: $0.element, role: "Director", photo: nil) }
        let writers = d.writers.prefix(4).enumerated().map { Person(id: -50 - $0.offset, name: $0.element, role: "Writer", photo: nil) }
        return dirs + writers
    }

    /// TMDB people without a photo get Wikidata's, when it has one (they then sort with the photos, PeopleOrder).
    private func withWikiPhotos(_ list: [Person]) -> [Person] {
        guard !wikiPhotos.isEmpty else { return list }
        return list.map { p in
            guard p.photo == nil, let w = wikiPhotos[p.id] else { return p }
            var c = p; c.photo = w; return c
        }
    }

    private func castList(_ d: TitleDetails) -> [Person] {
        if let c = extras?.cast, !c.isEmpty { return withWikiPhotos(Array(c.prefix(20))) }
        return d.cast.prefix(8).enumerated().map { Person(id: -100 - $0.offset, name: $0.element, role: nil, photo: nil) }
    }

    /// Trailers and teasers as 16:9 pictures with a play mark; a tap opens the video on YouTube.
    private func videos(_ list: [TmdbVideo]) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionTitle(text: "Trailers & teasers", subtitle: list.count > 1 ? "\(list.count) videos" : nil)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(list) { v in
                        Button { if let u = v.url { openURL(u) } } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                ZStack {
                                    Artwork(url: v.thumbnail, fallback: v.name, maxPixels: 480)
                                    LinearGradient(colors: [.clear, .black.opacity(0.45)], startPoint: .top, endPoint: .bottom)
                                    Image(systemName: "play.fill").font(.title3).foregroundStyle(.white)
                                        .frame(width: 44, height: 44).background(.black.opacity(0.5), in: Circle())
                                }
                                .frame(width: 236, height: 133)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .overlay(alignment: .topLeading) {
                                    let trailer = v.type == "Trailer"
                                    Text(v.type.uppercased()).font(.caption2.weight(.bold)).foregroundStyle(trailer ? Theme.onGold : .white)
                                        .padding(.horizontal, 7).padding(.vertical, 2)
                                        .background(trailer ? Theme.gold : Color.black.opacity(0.55), in: Capsule())
                                        .padding(8)
                                }
                                Text(v.name).font(.caption.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(2)
                                    .multilineTextAlignment(.leading).frame(width: 236, alignment: .leading)
                                if let y = v.published?.prefix(4) { Text(String(y)).font(.caption2).foregroundStyle(GlowInkStyle.quiet) }
                            }
                        }
                        .buttonStyle(PressableStyle())
                        .accessibilityLabel("Play \(v.type.lowercased()): \(v.name)")
                    }
                }
                .padding(.horizontal, 20)
            }
        }
    }

    /// People in a row that swipes sideways; with a TMDB key they have photos and open the person's page. Anyone
    /// without a photo goes last; the director leads the crew row (PeopleOrder).
    private func people(_ heading: String, _ all: [Person], crew: Bool, hint: Bool) -> some View {
        let list = PeopleOrder.sorted(all, crew: crew, role: { $0.role }, hasPhoto: { $0.photo != nil })
        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text(heading).font(.title3.weight(.semibold)).foregroundStyle(Theme.text)
                Spacer()
                if hint && !app.tmdbConnected { Text("Photos: add a TMDB key in Settings").font(.caption).foregroundStyle(GlowInkStyle.quiet) }
            }
            .padding(.horizontal, 20)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 10) {
                    ForEach(Array(list.enumerated()), id: \.offset) { _, p in
                        if p.id >= 0 && app.tmdbConnected {
                            NavigationLink(value: p) { PersonCard(person: p, crew: crew) }.buttonStyle(PressableStyle())
                        } else {
                            PersonCard(person: p, crew: crew)
                        }
                    }
                }
                .padding(.horizontal, 20)
            }
        }
    }

    private func episodes(_ d: TitleDetails) -> some View {
        let watchedKeys = app.library.watchedEpisodes(t.id)
        let watched = Set(watchedKeys.compactMap { NextUp.parts($0).map { EpisodeKey(season: $0.0, number: $0.1) } })
        let hidden = app.settings.safeStory ? SafeStory.hidden(d.episodes, watched: watched) : []
        let list = d.episodes.filter { $0.season == season }
        return VStack(alignment: .leading, spacing: 12) {
            if Theme.journal {
                // Cinema Journal: "THE EPISODES / Season 1", the seasons as small-capital words.
                JournalSeasonPicker(seasons: d.seasons, season: $season)
            } else {
                Text("Episodes").font(.title3.weight(.semibold)).foregroundStyle(Theme.text).padding(.horizontal, 20)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack {
                        ForEach(d.seasons, id: \.self) { n in
                            Button { season = n } label: { Chip(text: n == 0 ? "Specials" : "Season \(n)", selected: n == season) }.buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 20)
                }
            }
            if let info = extras?.seasons.first(where: { $0.number == season }), info.poster != nil || !(info.overview ?? "").isEmpty {
                SeasonCard(info: info, episodes: list.count, watched: list.filter { watched.contains(EpisodeKey(season: $0.season, number: $0.number)) }.count)
                    .padding(.horizontal, 20).padding(.top, 4)
            }
            Text("Tap to play · list button for all files · hold to mark watched.").font(.caption).foregroundStyle(GlowInkStyle.quiet)
                .padding(.horizontal, 20).padding(.top, 4)
            if journalPad {
                // Journal on an iPad with room: the episodes in two columns.
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 28, alignment: .top), GridItem(.flexible(), alignment: .top)],
                          alignment: .leading, spacing: 4) {
                    ForEach(list) { e in episodeItem(e, watchedKeys: watchedKeys, hidden: hidden) }
                }
                .padding(.horizontal, 20)
            } else {
                LazyVStack(spacing: 4) {
                    ForEach(list) { e in episodeItem(e, watchedKeys: watchedKeys, hidden: hidden) }
                }
                .padding(.horizontal, 20)
            }
        }
    }

    /// One episode: the Journal's row or the classic one, with the hold menu (source, play, download, watched).
    @ViewBuilder private func episodeItem(_ e: Episode, watchedKeys: Set<String>, hidden: Set<EpisodeKey>) -> some View {
        let key = "\(t.id):\(e.season):\(e.number)"
        let target = PlayTarget(title: t, episode: e)
        let starting = play.finding?.key == key
        let seen = watchedKeys.contains(key)
        let isHidden = hidden.contains(EpisodeKey(season: e.season, number: e.number))
        Group {
            if Theme.journal {
                JournalEpisodeRow(episode: e, watched: seen, progress: app.library.progress[key]?.fraction, hidden: isHidden, starting: starting,
                                  onPlay: { if starting { play.cancel() } else { play.play(target, app: app) } },
                                  onFiles: { play.showSources(target, app: app) })
            } else {
                classicEpisode(e, target: target, seen: seen, hidden: isHidden, starting: starting)
            }
        }
        .padding(.vertical, 4)
        .contextMenu {
            Button { play.showSources(target, app: app) } label: { Label("Choose a source", systemImage: "list.bullet") }
            Button { play.play(target, app: app) } label: { Label("Play", systemImage: "play.fill") }
            if let d = app.downloads.item(key) {
                Label(Downloads.status(d), systemImage: "arrow.down.circle")
            } else {
                Button { play.download(target, app: app) } label: { Label("Download", systemImage: "arrow.down.circle") }
            }
            Button { app.setWatched(key: key, title: t, episodeLine: "\(e.label) · \(e.name)", watched: !seen) } label: {
                Label(seen ? "Mark as not watched" : "Mark as watched", systemImage: seen ? "eye.slash" : "checkmark.circle")
            }
        }
    }

    /// One episode on the classic page: the row plays it, the list button shows every file.
    private func classicEpisode(_ e: Episode, target: PlayTarget, seen: Bool, hidden: Bool, starting: Bool) -> some View {
        HStack(alignment: .center, spacing: 6) {
            Button { if starting { play.cancel() } else { play.play(target, app: app) } } label: {
                EpisodeRow(episode: e, watched: seen, progress: app.library.progress[target.key]?.fraction,
                           hidden: hidden, starting: starting)
            }
            .buttonStyle(.plain)
            Button { play.showSources(target, app: app) } label: {
                Image(systemName: "list.bullet").font(.system(size: 16, weight: .semibold)).foregroundStyle(Theme.text)
                    .frame(width: 40, height: 40)
                    .background(Theme.surfaceHigh.opacity(0.7), in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Files for episode \(e.number)")
        }
    }

    private var placeholder: some View {
        VStack(alignment: .center, spacing: 14) {
            Shimmer(corner: 12).frame(width: 240, height: 56)
            Shimmer(corner: 6).frame(width: 200, height: 14)
            Shimmer(corner: 23).frame(width: 260, height: 46).padding(.top, 6)
            VStack(spacing: 8) { ForEach(0..<4, id: \.self) { _ in Shimmer(corner: 6).frame(height: 14) } }.padding(.top, 6)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 20)
    }

    // ---------- Loading ----------

    /// Cinemeta knows IMDb ids; titles from add-on catalogs (kitsu:… and others) get details from the add-on itself.
    private func load() async {
        guard details == nil else { return }
        do {
            let d: TitleDetails
            if let (type, tmdbId) = Tmdb.parseTitleId(title.id) {
                // A title only TMDB knows (no IMDb id): TMDB's own details, as Android's Details.kt does, so a ready-made
                // TMDB row or a person's credit doesn't dead-end.
                guard app.tmdbConnected else { throw DipashError.message("Add your TMDB key in Settings → Metadata to open this title") }
                d = try await app.tmdb.details(type, tmdbId: tmdbId)
            } else if title.isImdb {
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

    /// With a TMDB key: photos, makers, age rating, scores, the franchise, season info and episode details.
    private func loadExtras() async {
        let tmdbOnly = Tmdb.parseTitleId(title.id)
        guard app.tmdbConnected, title.isImdb || tmdbOnly != nil, let d = details, extrasFor != title.id else { return }
        let ex: TmdbTitleExtras
        do {
            if let (type, id) = tmdbOnly {
                ex = try await app.tmdb.titleExtras(type: type, tmdbId: id)
            } else {
                guard let found = try await app.tmdb.titleExtras(imdb: title.id, type: title.type) else {
                    tmdbNote = nil; extrasFor = title.id; return
                }
                ex = found
            }
        } catch {
            if Task.isCancelled { return }
            tmdbNote = "Couldn’t get photos and more from TMDB: \(error.localizedDescription)"
            return
        }
        // One assignment, so the page redraws once.
        extras = ex
        extrasFor = title.id
        tmdbNote = nil
        await loadWikiPhotos(ex)
        if title.type == .movie, let col = ex.collection, col.parts.count > 1 { await loadUniverse(col, tmdbId: ex.tmdbId) }
        if title.type == .series, !d.episodes.isEmpty { await mergeSeasons(d, tvId: ex.tmdbId) }
        await loadDejaVu(ex)
    }

    /// Batch E: one Wikidata request for the people in Cast and Makers without a TMDB photo (answers cached 30 days).
    private func loadWikiPhotos(_ ex: TmdbTitleExtras) async {
        let missing = (ex.cast.prefix(20) + ex.crew).filter { $0.photo == nil && $0.id > 0 }.map(\.id)
        guard !missing.isEmpty else { return }
        let found = await app.wikidata.photos(for: missing)
        if !found.isEmpty { wikiPhotos = found }
    }

    /// Batch E Déjà vu. A finished title keeps its keywords (from this same TMDB answer, no request). For any other
    /// title: the reason line when it shares 2+ keywords with something finished. The first time, keywords of up to
    /// 20 recently finished titles are fetched once (KeywordStore.backfillIfNeeded).
    private func loadDejaVu(_ ex: TmdbTitleExtras) async {
        guard title.isImdb else { return }
        let finished = app.finishedTitles
        let store = app.keywords
        if finished.contains(where: { $0.imdbId == title.id }) {
            if store.entry(title.id) == nil, !ex.keywords.isEmpty {
                store.put(title.id, KeywordStore.Entry(type: title.type, tmdbId: ex.tmdbId, keywords: ex.keywords))
            }
            return
        }
        guard !ex.keywords.isEmpty, !finished.isEmpty else { return }
        if !store.backfilled { await store.backfillIfNeeded(finished: finished, tmdb: app.tmdb) }
        dejaVu = DejaVu.reason(candidateKey: title.id, keywords: ex.keywords, finished: store.finishedKeywords(finished))
    }

    /// Shown at once in release order; watched ticks follow once each film's IMDb id is known.
    private func loadUniverse(_ col: TitleCollection, tmdbId: Int) async {
        let year = Calendar(identifier: .gregorian).component(.year, from: Date())
        let current: Set<String> = [Tmdb.tmdbTitleId(.movie, tmdbId), title.id]
        universe = Universe.build(col, imdbOf: [:], watchedImdb: [], currentIds: current, thisYear: year)
        let tmdb = app.tmdb
        let imdbOf = await withTaskGroup(of: (String, String?).self) { g -> [String: String] in
            for p in col.parts.prefix(30) {
                g.addTask {
                    if p.isImdb { return (p.id, p.id) }
                    guard let ref = Tmdb.parseTitleId(p.id) else { return (p.id, nil) }
                    return (p.id, (try? await tmdb.imdbId(ref.0, tmdbId: ref.1)) ?? nil)
                }
            }
            var out: [String: String] = [:]
            for await (k, v) in g { if let v { out[k] = v } }
            return out
        }
        let watched = Set(imdbOf.values.filter { app.library.progress[$0]?.finished == true })
        universe = Universe.build(col, imdbOf: imdbOf, watchedImdb: watched, currentIds: current, thisYear: year)
    }

    /// TMDB fills in episode names, descriptions, pictures and dates Cinemeta lacks.
    private func mergeSeasons(_ d: TitleDetails, tvId: Int) async {
        let numbers = Array(Set(d.episodes.map(\.season)).filter { $0 > 0 }).sorted().prefix(40)
        let tmdb = app.tmdb
        let found = await withTaskGroup(of: [Episode].self) { g -> [Episode] in
            for n in numbers { g.addTask { (try? await tmdb.season(tvId: tvId, number: n)) ?? [] } }
            var all: [Episode] = []
            for await e in g { all += e }
            return all
        }
        guard !found.isEmpty, let current = details else { return }
        var merged = current
        merged.episodes = Tmdb.merge(current.episodes, with: found)
        if merged != current { details = merged }
    }

    private func loadScores() async {
        guard app.mdbListConnected, title.isImdb, scores.isEmpty else { return }
        do { scores = try await app.mdbList.ratings(title.type, title.id); scoreNote = nil }
        catch { scoreNote = error.localizedDescription.contains("daily limit") ? error.localizedDescription : nil }
    }
}

/// The official age rating as an outlined plate, with the board's reasons beside it.
struct AgeBadge: View {
    let rating: ContentRating
    var body: some View {
        HStack(spacing: 10) {
            Text(rating.code).font(.subheadline.weight(.bold)).foregroundStyle(Theme.text)
                .padding(.horizontal, 7).padding(.vertical, 2)
                .overlay(RoundedRectangle(cornerRadius: 4).stroke(Theme.text.opacity(0.55), lineWidth: 1))
            if let r = rating.reasonLine {
                Text(r).font(.caption.weight(.medium)).foregroundStyle(GlowInkStyle.quiet).lineLimit(2).multilineTextAlignment(.center)
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel("Rated \(rating.code) in \(rating.country)" + (rating.reasonLine.map { ", \($0)" } ?? ""))
    }
}

/// Each rating site's score in that site's own colours (Android `RatingBadges` / `ratingStyle`). One centred line;
/// when there are more scores than fit, it scrolls sideways.
struct RatingBadges: View {
    let scores: [ExternalRating]
    /// What the numbers sit on (the page, with the cover's tint on light pages: RatingInk.behind). On light pages a
    /// number too faint there (IMDb's yellow) darkens until it reads at 4.5:1; the badges keep their brand colours.
    var behind: UInt32? = nil

    var body: some View {
        ViewThatFits(in: .horizontal) {
            line
            ScrollView(.horizontal, showsIndicators: false) { line.padding(.horizontal, 2) }
        }
    }

    private var line: some View {
        HStack(spacing: 12) {
            ForEach(scores, id: \.source) { r in
                let st = RatingStyle.of(r)
                HStack(spacing: 6) {
                    Text(st.label).font(.caption.weight(.heavy)).foregroundStyle(Color(hex: st.labelInk))
                        .padding(.horizontal, 5).padding(.vertical, 1)
                        .background(Color(hex: st.labelBg), in: RoundedRectangle(cornerRadius: 4))
                    Text(r.display).font(.subheadline.weight(.bold)).foregroundStyle(Color(hex: RatingInk.readable(st.valueInk, behind: behind ?? Theme.palette.background)))
                }
                .fixedSize()
                .accessibilityElement(children: .combine)
                .accessibilityLabel("\(r.source.label) \(r.display)")
            }
        }
    }
}

/// Season poster, name, "2019 · 8 episodes · 3 watched" and the season's story (TMDB).
struct SeasonCard: View {
    let info: SeasonInfo
    let episodes: Int
    let watched: Int
    var body: some View {
        HStack(alignment: .top, spacing: 14) {
            if let p = info.poster {
                Artwork(url: p, fallback: info.name, requestWidth: 342, maxPixels: 300)
                    .frame(width: 72, height: 108)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(info.name).font(.subheadline.weight(.medium)).foregroundStyle(Theme.text)
                Text([info.airDate.map { String($0.prefix(4)) }, "\(episodes) episodes", watched > 0 ? "\(watched) watched" : nil].compactMap { $0 }.joined(separator: " · "))
                    .font(.caption).foregroundStyle(GlowInkStyle.quiet)
                if let o = info.overview, !o.isEmpty {
                    Text(o).font(.caption).foregroundStyle(GlowInkStyle.quiet).lineLimit(4).padding(.top, 4)
                }
            }
            Spacer(minLength: 0)
        }
    }
}

struct EpisodeRow: View {
    let episode: Episode
    let watched: Bool
    let progress: Double?
    var hidden = false
    var starting = false

    var body: some View {
        HStack(alignment: .top, spacing: 14) {
            ZStack {
                if hidden {
                    // Safe Story Mode: the picture is withheld, not blurred, so nothing leaks.
                    Theme.surfaceHigh
                    Text("E\(episode.number)").font(.headline).foregroundStyle(GlowInkStyle.quiet)
                } else {
                    Artwork(url: episode.thumbnail, fallback: "E\(episode.number)", requestWidth: 300, maxPixels: 400)
                }
                if let p = progress, p > 0, !watched {
                    GeometryReader { g in
                        Rectangle().fill(Theme.gold).frame(width: g.size.width * p, height: 3).frame(maxHeight: .infinity, alignment: .bottom)
                    }
                }
                if watched {
                    Color.black.opacity(0.45)
                    Image(systemName: "checkmark").font(.system(size: 11, weight: .bold)).foregroundStyle(Theme.onGold)
                        .frame(width: 20, height: 20).background(Theme.gold, in: Circle())
                        .padding(5)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                        .accessibilityLabel("Watched")
                }
                if starting {
                    Color.black.opacity(0.35)
                    ProgressView().tint(.white)
                }
            }
            .frame(width: 132, height: 74)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(hidden ? "Episode \(episode.number)" : "\(episode.number). \(episode.name)").font(.subheadline.weight(.medium))
                    .foregroundStyle(watched ? Theme.secondary : Theme.text).lineLimit(2)
                let line = [episode.released, watched ? "Watched" : nil, starting ? "Starting…" : nil].compactMap { $0 }.joined(separator: " · ")
                if !line.isEmpty { Text(line).font(.caption).foregroundStyle(watched || starting ? Theme.gold : Theme.secondary) }
                if hidden { Text("Hidden until you get here").font(.caption).foregroundStyle(GlowInkStyle.quiet).padding(.top, 2) }
                else if let o = episode.overview, !o.isEmpty { Text(o).font(.caption).foregroundStyle(GlowInkStyle.quiet).lineLimit(2).padding(.top, 2) }
            }
            Spacer(minLength: 0)
        }
        .contentShape(Rectangle())
    }
}

/// Universe Navigator (Android `UniverseNavigator`): the franchise in release order, watched ticks, the next film
/// to watch outlined, and films still to come dimmed.
struct UniverseRow: View {
    let universe: Universe

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            VStack(alignment: .leading, spacing: 6) {
                SectionTitle(text: universe.name, subtitle: universe.line)
                if universe.released > 0 {
                    GeometryReader { g in
                        ZStack(alignment: .leading) {
                            Capsule().fill(Theme.text.opacity(0.12))
                            Capsule().fill(Theme.gold).frame(width: g.size.width * Double(universe.watched) / Double(universe.released))
                        }
                    }
                    .frame(height: 3)
                    .padding(.horizontal, 20)
                }
            }
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(universe.items, id: \.number) { item in
                        TitleLink(title: item.title) { card(item) }
                    }
                }
                .padding(.horizontal, 20)
            }
            // Cinema Journal: from this franchise, out along every other real connection.
            if Theme.journal, let here = universe.items.first(where: { $0.current })?.title {
                RabbitUniverseLink(title: here)
            }
        }
    }

    private func card(_ item: UniverseItem) -> some View {
        let isNext = universe.next?.title.id == item.title.id
        return VStack(alignment: .leading, spacing: 6) {
            Artwork(url: item.title.poster, fallback: item.title.name, requestWidth: ImageUrls.poster)
                .frame(width: 112, height: 168)
                .overlay(alignment: .topLeading) {
                    Text("\(item.number)").font(.caption.weight(.bold)).foregroundStyle(.white)
                        .frame(minWidth: 22, minHeight: 22).background(.black.opacity(0.6), in: Circle()).padding(6)
                }
                .overlay(alignment: .topTrailing) {
                    if item.watched {
                        Image(systemName: "checkmark").font(.system(size: 11, weight: .bold)).foregroundStyle(Theme.onGold)
                            .frame(width: 22, height: 22).background(Theme.gold, in: Circle()).padding(6)
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .stroke(Theme.gold, lineWidth: isNext || item.current ? 2 : 0))
            Text(item.title.name).font(.caption.weight(.medium)).foregroundStyle(Theme.text).lineLimit(1)
            Text(line(item, isNext)).font(.caption2).foregroundStyle(isNext || item.current ? Theme.gold : Theme.secondary).lineLimit(1)
        }
        .frame(width: 112)
        .opacity(item.released ? 1 : 0.45)
    }

    private func line(_ item: UniverseItem, _ isNext: Bool) -> String {
        if item.current { return isNext ? "This film · next" : "This film" }
        if isNext { return "Next to watch" }
        if !item.released { return item.title.year.map { "Coming \($0.prefix(4))" } ?? "Coming" }
        if item.watched { return "Watched" }
        return item.title.year.map { String($0.prefix(4)) } ?? ""
    }
}

private struct DetailScrollKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) { value = nextValue() }
}
