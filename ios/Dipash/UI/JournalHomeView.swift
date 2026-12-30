import SwiftUI
import UIKit

/*
 * Home in the Cinema Journal design (iPhone and iPad, while Theme.journal is on): read like an edition of a film journal
 * rather than rows of posters. A masthead with today's date, the day's one feature, your stories in progress, your
 * scenes, a curated shelf, three films laid out like a magazine spread, older greats, this year's films as an
 * editorial list, and plain rows only where a row is the natural shape. Same data as the classic Home (HomeModel):
 * no invented reviews or ratings; the headings are the journal's voice, the words under films are their own stories.
 * Android: feature/home/JournalHome.kt and YourScenes.kt.
 *
 * iPad (`journalWide`): the same blocks on a page centred at JournalPage.width, with text kept to a readable column,
 * the day's feature beside its picture, the shelf's contents beside its posters, the spread side by side, the archive
 * in four columns, the year's films in two, and larger cards in the rows. The phone path is unchanged.
 */

/// Space above each section (Android `Gap`, 44 dp).
private let jhGap: CGFloat = 44

struct JournalHomeView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @ObservedObject var model: HomeModel
    @State private var glow: ArtworkGlow?
    /// Phase 2 blocks made from your own films (JournalEditions.swift); nil until loaded.
    @State private var extras: JournalExtras?

    var body: some View {
        let plan = currentPlan
        GeometryReader { geo in
            ScrollView {
                JHPage(model: model, plan: plan, screen: geo.size.width, extras: extras)
            }
            .background {
                ZStack {
                    Theme.background
                    JournalGlow(glow: glow)
                }
                .ignoresSafeArea()
            }
        }
        // The same loading as the classic Home (HomeView): nothing new runs in the background.
        .task { if model.needsLoad { await model.load(app) } }
        .task(id: progressKey) { await model.refreshUpNext(app) }
        .task(id: "\(app.tmdbConnected)|\(progressKey)|\(app.library.watchlist.count)|\(app.homeLayout.fetchRecommendations)") { await model.refreshBecause(app) }
        .task(id: "\(app.addons.map(\.url).joined(separator: ","))|\(app.homeLayout.encode())") { await model.refreshAddons(app) }
        .modifier(HomeFollows(model: model))
        // The page takes its colour from the day's feature.
        .task(id: glowSource(plan)) { if let a = glowSource(plan) { glow = await ArtworkTint.glow(a) } else { glow = nil } }
        // Once a day per watchlist size and feature (as Android's produceState); kept in memory, facts cached on disk.
        // Asked for the edition's day (the banner's), so its blocks change with the day's film.
        .task(id: "\(app.library.watchlist.count)|\(plan.feature?.id ?? "")|\(model.loading)|\(model.day ?? 0)") { await loadEditions(plan.feature) }
        .refreshable { await model.load(app) }
        .toolbar(.hidden, for: .navigationBar)
    }

    private var currentPlan: JournalHomePlan {
        JournalHomePlan.make(tonight: model.tonight?.title, featured: model.featured, because: model.because, topRated: model.topRated,
                             trendingMovies: model.movies, newThisYear: model.newThisYear, year: Browse.currentYear(), layout: app.homeLayout)
    }

    private func loadEditions(_ feature: Title?) async {
        // Wait for the day's feature while the page is still loading, so the blocks are worked out once.
        if feature == nil && model.loading { return }
        let sources = JournalEditionsSources.live(tmdb: app.tmdbConnected ? app.tmdb : nil)
        let found = await JournalEditions.shared.load(watched: app.finishedTitles, listed: app.library.watchlist, feature: feature,
                                                      sources: sources, today: JournalDay(model.editionDate))
        if !Task.isCancelled { extras = found }
    }

    private func glowSource(_ plan: JournalHomePlan) -> String? {
        plan.feature.flatMap { $0.background ?? $0.poster }
    }

    /// Changes when something is watched, so Continue and the recommendations follow (as HomeView's).
    private var progressKey: String {
        let p = app.library.progress.values
        return "\(p.count)|\(p.filter(\.finished).count)|\(p.map(\.updatedAt).max()?.timeIntervalSince1970 ?? 0)"
    }
}

/// The page itself, top to bottom.
private struct JHPage: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.journalWide) private var wide
    @ObservedObject var model: HomeModel
    let plan: JournalHomePlan
    /// The screen's (or Split View pane's) width.
    let screen: CGFloat
    var extras: JournalExtras? = nil

    /// The page's content width: the whole screen on a phone, centred and capped on an iPad.
    private var width: CGFloat { JournalPage.width(screen, wide: wide) }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JHMasthead(now: model.editionDate)
            topCards
            if let e = model.error, plan.feature == nil {
                ErrorState(message: e) { Task { await model.load(app) } }
            } else {
                lead
                sections
                rows
                colophon
            }
        }
        .journalPage(wide, width: screen)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.bottom, 32)
    }

    /// The same card the classic Home shows at its top (only when something was finished on this day in an earlier year).
    @ViewBuilder private var topCards: some View {
        if !app.onThisDayHiddenToday, let otd = MuseumMath.onThisDay(Array(app.library.progress.values)) {
            OnThisDayCard(day: otd) { app.hideOnThisDay() }
                .padding(.horizontal, JournalEdge).padding(.top, 8).padding(.bottom, 22)
                .journalColumn(wide)
        }
        // Your Year in Film (December and January): near the top, as an invitation (as Android's Journal Home); hiding
        // it in Organise Home rows hides it here too.
        if !app.homeLayout.isHidden(HomeLayout.year) {
            YearHomeRow(horizontal: JournalEdge, top: 12, bottom: 22, wideColumn: wide)
        }
    }

    @ViewBuilder private var lead: some View {
        if let f = plan.feature {
            JHFeature(title: model.filled(f), width: width)
        } else if model.loading {
            featurePlaceholder
        }
        // PHASE2: anniversary
        if let a = extras?.anniversaries.first {
            JournalSpecialEdition(anniversary: a).journalColumn(wide, 620, centred: true).padding(.top, jhGap)
        }
        // Organise Home rows: the edition's pieces leave out what the user hid; the plain rows below follow their order.
        let cont = app.homeLayout.isHidden(HomeLayout.continueRow) ? [] : app.library.continueWatching
        let next = app.homeLayout.isHidden(HomeLayout.upNext) ? [] : model.upNext
        if !cont.isEmpty || !next.isEmpty {
            JHContinue(items: cont, upNext: next).padding(.top, jhGap)
        }
        if !app.momentList.isEmpty && !app.homeLayout.isHidden(HomeLayout.scenes) {
            JHScenes(moments: Array(app.momentList.prefix(20))).padding(.top, jhGap)
        }
    }

    @ViewBuilder private var sections: some View {
        if let heading = plan.shelfTitle, !plan.shelf.isEmpty {
            JHShelf(heading: heading, items: model.filled(plan.shelf), width: width, topRated: plan.shelfIsTopRated)
                .padding(.top, jhGap)
        }
        if plan.spread.count == 3 {
            JHSpread(films: model.filled(plan.spread), width: width).padding(.top, jhGap)
        }
        // PHASE2: double
        if let d = extras?.doubleFeature {
            JournalDoubleFeature(feature: d).journalColumn(wide, 720).padding(.top, jhGap)
        }
        if !plan.archive.isEmpty {
            JHArchive(films: model.filled(plan.archive), width: width).padding(.top, jhGap)
        }
        // PHASE2: unexpected
        if let g = extras?.unexpected {
            JournalUnexpectedPick(gem: g).journalColumn(wide, 820).padding(.top, jhGap)
        }
        if !plan.fresh.isEmpty {
            JHFresh(films: model.filled(plan.fresh), width: width).padding(.top, jhGap)
        }
        // PHASE2: reasons
        if let r = extras?.reasons {
            JournalThreeReasons(reasons: r).journalColumn(wide).padding(.top, jhGap)
        }
        // PHASE2: earth
        if let p = extras?.places, !p.isEmpty {
            JournalSomewhereOnEarth(spots: p).padding(.top, jhGap)
        }
    }

    /// Rows only where a row is the natural shape, in the user's order (Organise Home rows): One film tonight, series,
    /// your saved titles, more recommendations, ready-made rows and add-on catalogues.
    @ViewBuilder private var rows: some View {
        let layout = app.homeLayout
        let order = layout.arrange(HomeModel.available(app)).filter { !$0.hidden }
        // Ready-made rows leave out what the edition already shows, The Unexpected Pick and the day's feature included.
        let readyTitles = ReadyRows.titles(order: order.map(\.id), ready: model.ready,
                                           shown: model.shownKeys(app, also: [extras?.unexpected?.title, plan.feature].compactMap { $0 }))
        let shelfRow = model.because.first?.heading
        LazyVStack(alignment: .leading, spacing: 0) {
            ForEach(order) { r in row(r, layout: layout, readyTitles: readyTitles, shelfRow: shelfRow) }
            if model.loading && plan.feature != nil {
                VStack(alignment: .leading, spacing: 12) {
                    Shimmer(corner: 4).frame(width: 180, height: 22)
                    Shimmer(corner: 4).frame(height: 160)
                }
                .padding(JournalEdge)
            }
            if !model.loading {
                OrganiseLink(hiddenNow: Set(layout.readyAdded.filter { ReadyRows.hiddenByRepeats($0, ready: model.ready, titles: readyTitles) }))
                    .padding(.top, jhGap)
            }
        }
    }

    @ViewBuilder private func row(_ r: ArrangedRow, layout: HomeLayout, readyTitles: [String: [Title]], shelfRow: String?) -> some View {
        switch r.id {
        case HomeLayout.pick:
            // One film tonight, where Tonight's pick's row stands in the user's order.
            if let t = model.tonight {
                OneFilmTonightCard(film: t, heading: r.title, journal: true, edge: JournalEdge) { model.anotherTonight(app) }
                    .journalColumn(wide, 720)
                    .padding(.top, jhGap)
            }
        case HomeLayout.series:
            if let s = plan.remaining(model.filled(model.series)) {
                JHRow(kicker: "Series people are watching now", title: layout.nameOf(r.id, "On the small screen"), titles: s)
            }
        case HomeLayout.watchlist:
            if let w = plan.remaining(model.filled(app.library.watchlist)) {
                JHRow(kicker: "From the collection", title: layout.nameOf(r.id, "Saved for later"), titles: w)
            }
        case HomeLayout.picked, HomeLayout.because:
            ForEach(model.becauseRows(picked: r.id == HomeLayout.picked).filter { $0.heading != shelfRow }) { b in
                if let items = plan.remaining(b.items) {
                    JHRow(kicker: "From the collection", title: r.id == HomeLayout.picked ? r.title : b.heading, titles: items)
                }
            }
        default:
            if ReadyRows.isReady(r.id) {
                if !ReadyRows.hiddenByRepeats(r.id, ready: model.ready, titles: readyTitles) {
                    ReadyRowPlace(model: model, id: r.id, title: r.title, titles: readyTitles[r.id], journal: true) { titles in
                        let spec = layout.readyRow(r.id)
                        // The country row's line already names TMDB, so its kicker doesn't say it again.
                        JHRow(kicker: spec.map { $0.id == ReadyRows.region ? "Ready-made row" : "From \($0.source.label)" } ?? "From the collection",
                              title: r.title, titles: titles, sub: spec?.line, topPad: 0)
                    }
                    .padding(.top, jhGap)
                }
            } else if let a = model.addonRows.first(where: { $0.row.rowId == r.id }), let items = plan.remaining(model.filled(a.items)) {
                JHRow(kicker: "From \(a.row.addonName)", title: r.title, titles: items)
            }
        }
    }

    private var featurePlaceholder: some View {
        VStack(alignment: .leading, spacing: 16) {
            Shimmer(corner: 4).frame(height: max(0, width - JournalEdge * 2) * 10 / 16)
            Shimmer(corner: 4).frame(width: 220, height: 28)
        }
        .padding(.horizontal, JournalEdge)
        .journalColumn(wide, 900)
    }

    private var colophon: some View {
        Text("— End of today's edition —")
            .font(Theme.ui(11, .medium, relativeTo: .caption2)).tracking(1.4)
            .foregroundStyle(Theme.secondary.opacity(0.55))
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
            .padding(.top, jhGap)
    }
}

// ---------- Masthead ----------

/// "Dipash." with the edition's date, its number (the day of the year) and the line under it. `now`: the edition's
/// day (HomeModel.editionDate), so the date and number change only with the day's film.
private struct JHMasthead: View {
    @Environment(\.journalWide) private var wide
    let now: Date
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .lastTextBaseline, spacing: 0) {
                Text("Dipash").font(Theme.display(wide ? 42 : 34)).foregroundStyle(Theme.text)
                Text(".").font(Theme.display(wide ? 42 : 34)).foregroundStyle(Theme.gold)
                Spacer(minLength: 8)
                JournalKicker(JournalMasthead.date(now), color: Theme.secondary)
                    .lineLimit(1).minimumScaleFactor(0.8)
            }
            Rectangle().fill(Theme.divider).frame(height: 0.5).padding(.top, 12)
            JournalKicker(JournalMasthead.edition(now)).padding(.top, 12)
            Text("Tonight deserves\na good story.")
                .font(Theme.display(wide ? 46 : 32)).foregroundStyle(Theme.text)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 10)
        }
        .padding(.horizontal, JournalEdge)
        .padding(.top, wide ? 28 : 18)
        .padding(.bottom, wide ? 30 : 22)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }
}

// ---------- The day's feature ----------

/// The day's one feature: the whole picture fading into the page, the title in the display face, its own story,
/// Watch film (or See episodes) and Save, and "Read the full story →" to the title's page.
private struct JHFeature: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.journalWide) private var wide
    let title: Title
    let width: CGFloat

    /// iPad with room (landscape, or a big iPad upright): the picture on the left, its words beside it.
    private var sideBySide: Bool { wide && width >= 900 }
    private var inner: CGFloat { max(0, width - JournalEdge * 2) }
    private var sidePicture: CGFloat { (inner - 32) * 0.6 }

    var body: some View {
        Group {
            if sideBySide {
                HStack(alignment: .center, spacing: 32) {
                    TitleLink(title: title) { sidePictureView }
                    words.frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(.horizontal, JournalEdge)
            } else {
                VStack(alignment: .leading, spacing: 0) {
                    TitleLink(title: title) { picture }
                    words.padding(.horizontal, JournalEdge).journalColumn(wide)
                }
            }
        }
        // As the classic Home's first banner: streams for the film are looked up ahead (never played or downloaded).
        .onAppear(perform: prefetch)
    }

    /// iPad: the whole picture at 16:10 with softly rounded corners, beside the words.
    private var sidePictureView: some View {
        Artwork(url: title.background ?? title.poster, alt: title.poster, fallback: title.name,
                requestWidth: ImageUrls.backdrop, maxPixels: 1600)
            .frame(width: sidePicture, height: sidePicture * 10 / 16)
            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
            .contentShape(Rectangle())
            .accessibilityLabel(title.name)
    }

    private var picture: some View {
        Artwork(url: title.background ?? title.poster, alt: title.poster, fallback: title.name,
                requestWidth: ImageUrls.backdrop, maxPixels: 1600)
            .frame(width: width, height: width * 10 / 16)
            .fadeToBottom([(0, 1), (0.55, 1), (1, 0)])
            .contentShape(Rectangle())
            .accessibilityLabel(title.name)
    }

    private var words: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalKicker(title.type == .series ? "The feature series" : "The feature presentation")
            Text(title.name).font(Theme.display(wide ? 46 : 38)).foregroundStyle(Theme.text)
                .lineLimit(3).fixedSize(horizontal: false, vertical: true)
                .padding(.top, 8)
                .accessibilityAddTraits(.isHeader)
            if let m = journalMeta(title) {
                Text(m).font(Theme.kicker).tracking(1.2).foregroundStyle(Theme.secondary).padding(.top, 10)
            }
            if let o = story {
                Text(o).font(Theme.ui(wide ? 17 : 16)).foregroundStyle(Theme.text.opacity(0.86))
                    .lineLimit(wide ? 6 : 4).fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 14)
            }
            actions.padding(.top, 18)
            TitleLink(title: title) { JHLinkLabel(text: "Read the full story") }
                .padding(.top, 10)
        }
    }

    private var story: String? {
        guard let o = title.overview?.trimmingCharacters(in: .whitespacesAndNewlines), !o.isEmpty else { return nil }
        return o
    }

    private var actions: some View {
        HStack(spacing: 10) {
            if title.type == .series {
                TitleLink(title: title) { JHButtonFace(text: "See episodes", filled: true) }
            } else {
                watchButton
            }
            saveButton
        }
    }

    /// One tap plays through the usual flow; tapping again while it starts stops it (as the classic Watch now).
    private var watchButton: some View {
        let starting = play.finding?.title.id == title.id && play.finding?.episode == nil
        return JournalButton(text: starting ? "Starting…" : "Watch film") {
            if starting { play.cancel() } else { play.play(PlayTarget(title: title, episode: nil), app: app) }
        }
    }

    private var saveButton: some View {
        let saved = app.inWatchlist(title)
        return JournalButton(text: saved ? "Saved ✓" : "Save", filled: false) {
            Haptics.tap()
            app.toggleWatchlist(title)
        }
        .accessibilityLabel(saved ? "Remove from watchlist" : "Add to watchlist")
    }

    private func prefetch() {
        guard title.type == .movie, title.isImdb else { return }
        play.prefetch(PlayTarget(title: title, episode: nil), app: app)
    }
}

/// JournalButton's face, for buttons that open a page (a NavigationLink can't hold a Button).
private struct JHButtonFace: View {
    let text: String
    var filled = true
    var body: some View {
        Text(text.uppercased())
            .font(Theme.ui(11, .bold, relativeTo: .caption)).tracking(1.6)
            .foregroundStyle(filled ? Theme.onGold : Theme.text)
            .padding(.horizontal, 16).padding(.vertical, 12)
            .background(filled ? Theme.gold : Theme.text.opacity(0.06), in: RoundedRectangle(cornerRadius: 2))
            .contentShape(RoundedRectangle(cornerRadius: 2))
    }
}

/// JournalLink's face, for links that open a page.
private struct JHLinkLabel: View {
    let text: String
    var arrow: String = "→"
    var body: some View {
        HStack(spacing: 6) {
            Text(text)
            Text(arrow)
        }
        .font(Theme.ui(14, .medium, relativeTo: .subheadline)).tracking(0.3)
        .foregroundStyle(Theme.gold)
        .padding(.vertical, 6)
        .contentShape(Rectangle())
    }
}

// ---------- Continue your story ----------

/// Your stories in progress: landscape pictures, a thin brass line for how far you are, then the next episodes.
private struct JHContinue: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let items: [Progress]
    let upNext: [UpNextItem]

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalHeading(kicker: "Continue your story", title: "Where you left off")
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 14) {
                    ForEach(items) { p in progressCard(p) }
                    ForEach(upNext) { u in nextCard(u) }
                }
                .padding(.horizontal, JournalEdge)
            }
        }
    }

    private func progressCard(_ p: Progress) -> some View {
        let starting = play.finding?.key == p.key
        let known = p.durationMs > 0
        return Button {
            if starting { play.cancel() } else { resume(p) }
        } label: {
            JHLandscape(art: p.title.background ?? p.title.poster, name: p.title.name, line: p.episodeLine,
                             kicker: known ? "\(Int(p.fraction * 100))% watched" : "Resume",
                             progress: known ? p.fraction : nil, starting: starting)
        }
        .buttonStyle(PressableStyle())
        .contextMenu {
            Button("Remove from Continue", role: .destructive) { app.forget(p.key) }
        }
    }

    private func nextCard(_ u: UpNextItem) -> some View {
        let target = u.target
        let starting = play.finding?.key == target.key
        return Button {
            if starting { play.cancel() } else { play.play(target, app: app) }
        } label: {
            JHLandscape(art: u.episode.thumbnail ?? u.show.background, name: u.show.name,
                             line: "Next · S\(u.episode.season) E\(u.episode.number) · \(u.episode.name)",
                             kicker: "Up next", progress: nil, starting: starting)
        }
        .buttonStyle(PressableStyle())
    }

    /// From where you stopped (as the classic Continue Watching).
    private func resume(_ p: Progress) {
        var ep: Episode?
        if let (s, n) = NextUp.parts(p.key) {
            ep = Episode(id: p.key, season: s, number: n, name: p.episodeLine?.components(separatedBy: " · ").dropFirst().joined(separator: " · ") ?? "Episode \(n)")
        }
        play.play(PlayTarget(title: p.title, episode: ep), app: app)
    }
}

private struct JHLandscape: View {
    let art: String?
    let name: String
    let line: String?
    let kicker: String
    let progress: Double?
    var starting = false
    @Environment(\.journalWide) private var wide
    private var width: CGFloat { wide ? 320 : 250 }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Artwork(url: art, fallback: name, requestWidth: 780, maxPixels: 700)
                .frame(width: width, height: width * 9 / 16)
                .overlay {
                    if starting {
                        ZStack {
                            Color.black.opacity(0.35)
                            ProgressView().tint(.white)
                        }
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            if let p = progress {
                ZStack(alignment: .leading) {
                    Rectangle().fill(Theme.text.opacity(0.12))
                    Rectangle().fill(Theme.gold).frame(width: width * CGFloat(min(1, max(0.02, p))))
                }
                .frame(width: width, height: 1.5)
                .padding(.top, 8)
            }
            Text(kicker.uppercased()).font(Theme.ui(10, .semibold, relativeTo: .caption2)).tracking(1.6)
                .foregroundStyle(Theme.gold).padding(.top, 8)
            Text(name).font(Theme.ui(16, .medium)).foregroundStyle(Theme.text).lineLimit(1).padding(.top, 2)
            if let l = line {
                Text(l).font(Theme.ui(12)).foregroundStyle(Theme.secondary).lineLimit(1)
            }
        }
        .frame(width: width, alignment: .leading)
        .contentShape(Rectangle())
    }
}

// ---------- Your scenes ----------

/// Saved moments, newest first (up to 20), as split covers: the title's poster beside the saved frame.
private struct JHScenes: View {
    let moments: [Moment]

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Rectangle().fill(Theme.divider).frame(height: 0.5)
                .padding(.horizontal, JournalEdge).padding(.bottom, 14)
            HStack(alignment: .firstTextBaseline) {
                Text("Your scenes").font(Theme.display(24)).foregroundStyle(Theme.text)
                    .accessibilityAddTraits(.isHeader)
                Spacer()
                NavigationLink { MomentsListView() } label: { JHLinkLabel(text: "See all") }
                    .buttonStyle(.plain)
            }
            .padding(.horizontal, JournalEdge)
            .padding(.bottom, 6)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 14) {
                    ForEach(moments) { m in JHSceneCard(moment: m) }
                }
                .padding(.horizontal, JournalEdge)
                .padding(.vertical, 8)
            }
        }
    }
}

/// One saved moment. Tap plays from that place; long-press: Play from here, Show the scene, a note, Delete
/// (the same as the classic scene card).
private struct JHSceneCard: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let moment: Moment
    @State private var showScene = false
    @State private var confirmDelete = false
    @State private var editing = false
    @State private var note = ""
    @Environment(\.journalWide) private var wide
    private var width: CGFloat { wide ? 340 : 280 }

    var body: some View {
        Button { play.play(moment: moment, app: app) } label: { face }
            .buttonStyle(PressableStyle())
            .contextMenu { menu }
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

    private var face: some View {
        VStack(alignment: .leading, spacing: 0) {
            JHSplitCover(moment: moment, picture: app.moments.picture(moment.id).absoluteString, width: width, height: wide ? 182 : 150)
            Text(moment.cardTitle).font(Theme.ui(14, .semibold)).foregroundStyle(Theme.text)
                .lineLimit(2).multilineTextAlignment(.leading)
                .padding(.top, 10)
            Text(subline).font(Theme.ui(12)).foregroundStyle(Theme.secondary).lineLimit(1)
        }
        .frame(width: width, alignment: .leading)
    }

    /// "Name · S1 E2" (the episode part only for episodes).
    private var subline: String {
        moment.displayName + (moment.episode.map { " · S\($0.0) E\($0.1)" } ?? "")
    }

    @ViewBuilder private var menu: some View {
        Button { play.play(moment: moment, app: app) } label: { Label("Play from here", systemImage: "play.fill") }
        if !moment.scene.isEmpty {
            Button { showScene = true } label: { Label("Show the scene", systemImage: "text.quote") }
        }
        Button { note = moment.note; editing = true } label: {
            Label(moment.note.isEmpty ? "Add a note" : "Edit note", systemImage: "square.and.pencil")
        }
        Button(role: .destructive) { confirmDelete = true } label: { Label("Delete", systemImage: "trash") }
    }
}

/// The split cover (Android `SplitCover`): the title's poster (about a third) beside the scene itself (the saved frame,
/// else the backdrop), a thin seam, rounded outer corners, a soft shadow and the time as a small accent tag. Without a
/// poster (files that aren't from a catalogue) the scene fills the card.
private struct JHSplitCover: View {
    let moment: Moment
    let picture: String
    let width: CGFloat
    let height: CGFloat

    private var poster: String? { moment.imdbId.map { "https://images.metahub.space/poster/medium/\($0)/img" } }

    var body: some View {
        HStack(spacing: 0) {
            if let p = poster {
                Artwork(url: p, fallback: "", requestWidth: ImageUrls.poster, maxPixels: 400)
                    .frame(width: height * 2 / 3, height: height)
                Theme.background.frame(width: 2, height: height)
            }
            scene
        }
        .frame(width: width, height: height)
        .background(Theme.surface)
        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
        .shadow(color: Color.black.opacity(0.28), radius: 6, y: 3)
    }

    private var scene: some View {
        Artwork(url: picture, alt: moment.backdrop, fallback: poster == nil ? moment.displayName : "", requestWidth: 780, maxPixels: 640)
            .frame(maxWidth: .infinity)
            .frame(height: height)
            .overlay(alignment: .bottomTrailing) {
                Text(Moment.clock(moment.positionMs))
                    .font(Theme.ui(11, .semibold, relativeTo: .caption2).monospacedDigit())
                    .foregroundStyle(Theme.onGold)
                    .padding(.horizontal, 6).padding(.vertical, 2)
                    .background(Theme.gold, in: RoundedRectangle(cornerRadius: 2))
                    .padding(8)
            }
    }
}

// ---------- The curator's shelf ----------

/// One large poster with two beside it (offset), then the rest of the shelf as numbered lines, like a contents page.
private struct JHShelf: View {
    @Environment(\.journalWide) private var wide
    let heading: String
    let items: [Title]
    let width: CGFloat
    /// Only the top-rated shelf has a full page behind "Discover more".
    let topRated: Bool

    private var inner: CGFloat { max(0, width - JournalEdge * 2) }
    /// iPad: the contents list sits beside the posters, which take a little over half the page.
    private var hasList: Bool { items.count > 3 || topRated }
    private var postersWidth: CGFloat {
        guard wide else { return inner }
        return hasList ? min(inner * 0.56, 620) : min(inner, 720)
    }
    private var leftWidth: CGFloat { max(0, (postersWidth - 12) * 1.35 / 2.35) }
    private var rightWidth: CGFloat { max(0, postersWidth - 12 - leftWidth) }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalHeading(kicker: "The curator's shelf", title: heading)
            if wide {
                HStack(alignment: .top, spacing: 36) {
                    posters
                    if hasList {
                        VStack(alignment: .leading, spacing: 0) { list(edge: 0) }
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .padding(.horizontal, JournalEdge)
            } else {
                posters.padding(.horizontal, JournalEdge)
                list(edge: JournalEdge)
            }
        }
    }

    private var posters: some View {
        HStack(alignment: .top, spacing: 12) {
            leftColumn
            rightColumn
        }
    }

    /// The rest of the shelf as numbered lines, then "Discover more" for the top-rated shelf.
    @ViewBuilder private func list(edge: CGFloat) -> some View {
        ForEach(Array(items.dropFirst(3).enumerated()), id: \.offset) { i, t in
            numbered(i + 4, t, edge: edge)
        }
        if topRated {
            NavigationLink { JHTopRatedPage() } label: { JHLinkLabel(text: "Discover more") }
                .buttonStyle(.plain)
                .padding(.leading, edge).padding(.top, 4)
        }
    }

    private var leftColumn: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let first = items.first {
                JHPoster(title: first, width: leftWidth)
                if let o = first.overview?.trimmingCharacters(in: .whitespacesAndNewlines), !o.isEmpty {
                    Text(o).font(Theme.ui(12)).foregroundStyle(Theme.secondary)
                        .lineLimit(6).fixedSize(horizontal: false, vertical: true)
                        .padding(.top, 4)
                }
            }
        }
        .frame(width: leftWidth, alignment: .leading)
    }

    private var rightColumn: some View {
        VStack(alignment: .leading, spacing: 12) {
            if items.count > 1 { JHPoster(title: items[1], width: max(0, rightWidth - 18)) }
            if items.count > 2 { JHPoster(title: items[2], width: max(0, rightWidth - 18)).padding(.leading, 18) }
        }
        .frame(width: rightWidth, alignment: .leading)
    }

    private func numbered(_ n: Int, _ t: Title, edge: CGFloat) -> some View {
        TitleLink(title: t) {
            HStack(alignment: .top, spacing: 0) {
                Text(String(format: "%02d", n)).font(Theme.display(22)).foregroundStyle(Theme.gold)
                    .frame(width: 40, alignment: .leading)
                VStack(alignment: .leading, spacing: 4) {
                    Text(t.name).font(Theme.display(20)).foregroundStyle(Theme.text)
                        .lineLimit(2).multilineTextAlignment(.leading)
                    if let m = journalMeta(t) {
                        Text(m).font(Theme.ui(10, .semibold, relativeTo: .caption2)).tracking(1.6).foregroundStyle(Theme.secondary)
                    }
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, edge)
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
    }
}

/// A poster without a card around it: the picture, then its name beneath. Long-press gives the usual title menu.
private struct JHPoster: View {
    let title: Title
    let width: CGFloat

    var body: some View {
        TitleLink(title: title) {
            VStack(alignment: .leading, spacing: 0) {
                Artwork(url: title.poster, alt: title.background, fallback: title.name, requestWidth: ImageUrls.poster, maxPixels: 700)
                    .frame(width: width, height: width * 1.5)
                    .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                Text(title.name).font(Theme.ui(16, .medium)).foregroundStyle(Theme.text)
                    .lineLimit(1).padding(.top, 8)
            }
            .frame(width: width, alignment: .leading)
            .contentShape(Rectangle())
            .contentShape(.contextMenuPreview, RoundedRectangle(cornerRadius: 6, style: .continuous))
            .titleMenu(title)
        }
    }
}

/// "Discover more" under the top-rated shelf: the whole Top Rated Movies catalogue, page by page as it scrolls.
private struct JHTopRatedPage: View {
    @Environment(\.journalWide) private var wide
    @State private var items: [Title] = []
    @State private var loading = false
    @State private var more = true
    @State private var error: String?
    private var card: CGFloat { wide ? 140 : 108 }
    private var columns: [GridItem] { [GridItem(.adaptive(minimum: card), spacing: wide ? 18 : 12)] }

    var body: some View {
        ScrollView {
            LazyVGrid(columns: columns, spacing: 18) {
                ForEach(items) { t in
                    TitleLink(title: t) { PosterCard(title: t, width: card) }
                        .onAppear { if t.id == items.last?.id { Task { await load() } } }
                }
            }
            .padding(wide ? 40 : 20)
            if loading { ProgressView().padding() }
            if let e = error, items.isEmpty {
                ErrorState(message: e) { error = nil; more = true; Task { await load() } }
            }
        }
        .background(Theme.background)
        .navigationTitle("Top Rated Movies")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.visible, for: .navigationBar)
        .task { if items.isEmpty { await load() } }
    }

    private func load() async {
        guard !loading, more else { return }
        loading = true
        defer { loading = false }
        do {
            let page = try await Browse.page(CatalogChoice.topRated(.movie), type: .movie, genre: nil, year: nil, skip: items.count)
            let known = Set(items.map(\.id))
            var seen = Set<String>()
            let fresh = page.filter { !known.contains($0.id) && seen.insert($0.id).inserted }
            items += fresh
            more = !fresh.isEmpty
        } catch {
            self.error = error.localizedDescription
            more = false
        }
    }
}

// ---------- A world worth exploring ----------

/// Three films: one wide picture across the page with its story, two posters under it, off-centre.
private struct JHSpread: View {
    @Environment(\.journalWide) private var wide
    let films: [Title]
    let width: CGFloat

    private var inner: CGFloat { max(0, width - JournalEdge * 2) }
    /// iPad with room: the wide picture on the left, the two posters beside it.
    private var sideBySide: Bool { wide && width >= 900 }
    private var leftWidth: CGFloat { max(0, (inner - 28) * 0.58) }
    private var posterWidth: CGFloat { max(0, (inner - 28 - leftWidth - 14) / 2) }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalHeading(kicker: "A world worth exploring", title: "Three films. Three different worlds.")
            if sideBySide {
                HStack(alignment: .top, spacing: 28) {
                    TitleLink(title: films[0]) { widePicture(films[0], width: leftWidth) }
                    HStack(alignment: .top, spacing: 14) {
                        JHPoster(title: films[1], width: posterWidth)
                        JHPoster(title: films[2], width: posterWidth).padding(.top, 36)
                    }
                }
                .padding(.horizontal, JournalEdge)
            } else {
                TitleLink(title: films[0]) { widePicture(films[0], width: wide ? min(inner, 760) : inner) }
                    .padding(.horizontal, JournalEdge)
                HStack(alignment: .top, spacing: 14) {
                    JHPoster(title: films[1], width: max(0, (inner - 14) / 2))
                    JHPoster(title: films[2], width: max(0, (inner - 14) / 2)).padding(.top, 36)
                }
                .padding(.horizontal, JournalEdge)
                .padding(.top, 18)
            }
        }
    }

    private func widePicture(_ t: Title, width inner: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Artwork(url: t.background ?? t.poster, alt: t.poster, fallback: t.name, requestWidth: ImageUrls.backdrop, maxPixels: 1200)
                .frame(width: inner, height: inner * 9 / 16)
                .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
            Text(t.name).font(Theme.display(20)).foregroundStyle(Theme.text)
                .multilineTextAlignment(.leading).padding(.top, 10)
            if let o = t.overview?.trimmingCharacters(in: .whitespacesAndNewlines), !o.isEmpty {
                Text(o).font(Theme.ui(14)).foregroundStyle(Theme.secondary)
                    .lineLimit(sideBySide ? 3 : 2).multilineTextAlignment(.leading)
                    .padding(.top, 4)
            }
        }
        .frame(width: inner, alignment: .leading)
        .contentShape(Rectangle())
    }
}

// ---------- From the archive ----------

/// Older greats in two staggered columns, the right one set lower, like a gallery wall.
private struct JHArchive: View {
    @Environment(\.journalWide) private var wide
    let films: [Title]
    let width: CGFloat

    /// Two columns on a phone; on an iPad three, or four with room, every other one set lower.
    private var count: Int { wide ? (width >= 900 ? 4 : 3) : 2 }
    private var column: CGFloat { max(0, (width - JournalEdge * 2 - 14 * CGFloat(count - 1)) / CGFloat(count)) }
    private func columnFilms(_ c: Int) -> [Title] {
        films.enumerated().filter { $0.offset % count == c }.map { $0.element }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalHeading(kicker: "From the archive", title: "Films that have earned their place",
                           sub: "Highly rated, and at least fifteen years old")
            HStack(alignment: .top, spacing: 14) {
                ForEach(0..<count, id: \.self) { c in
                    columnView(columnFilms(c)).padding(.top, c % 2 == 1 ? 48 : 0)
                }
            }
            .padding(.horizontal, JournalEdge)
        }
    }

    private func columnView(_ list: [Title]) -> some View {
        VStack(alignment: .leading, spacing: 18) {
            ForEach(Array(list.enumerated()), id: \.offset) { _, t in
                JHPoster(title: t, width: column)
            }
        }
        .frame(width: column, alignment: .leading)
    }
}

// ---------- Recently released ----------

/// This year's films as an editorial list: a small poster, the name, the first lines of its story.
private struct JHFresh: View {
    @Environment(\.journalWide) private var wide
    let films: [Title]
    let width: CGFloat

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalHeading(kicker: "Recently released", title: "New this year")
            if wide && width >= 760 {
                // iPad: the list in two columns, read across.
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 0, alignment: .top), GridItem(.flexible(), spacing: 0, alignment: .top)],
                          alignment: .leading, spacing: 4) {
                    ForEach(Array(films.enumerated()), id: \.offset) { _, t in
                        TitleLink(title: t) { line(t) }
                    }
                }
            } else {
                ForEach(Array(films.enumerated()), id: \.offset) { _, t in
                    TitleLink(title: t) { line(t) }
                }
            }
        }
    }

    private func line(_ t: Title) -> some View {
        HStack(alignment: .top, spacing: 14) {
            Artwork(url: t.poster, alt: t.background, fallback: t.name, requestWidth: ImageUrls.poster, maxPixels: 300)
                .frame(width: 72, height: 108)
                .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
            VStack(alignment: .leading, spacing: 0) {
                Text(t.name).font(Theme.display(20)).foregroundStyle(Theme.text)
                    .lineLimit(2).multilineTextAlignment(.leading)
                if let m = journalMeta(t) {
                    Text(m).font(Theme.ui(10, .semibold, relativeTo: .caption2)).tracking(1.6)
                        .foregroundStyle(Theme.secondary).padding(.top, 4)
                }
                if let o = t.overview?.trimmingCharacters(in: .whitespacesAndNewlines), !o.isEmpty {
                    Text(o).font(Theme.ui(13)).foregroundStyle(Theme.text.opacity(0.75))
                        .lineLimit(3).multilineTextAlignment(.leading)
                        .padding(.top, 6)
                }
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, JournalEdge)
        .padding(.vertical, 10)
        .contentShape(Rectangle())
    }
}

// ---------- Rows ----------

/// Where a row is the natural shape: posters, quietly, under a journal heading.
private struct JHRow: View {
    @Environment(\.journalWide) private var wide
    let kicker: String
    let title: String
    let titles: [Title]
    var sub: String? = nil
    var topPad: CGFloat = jhGap

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalHeading(kicker: kicker, title: title, sub: sub)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 14) {
                    ForEach(titles) { t in TitleLink(title: t) { PosterCard(title: t, width: wide ? 148 : 116) } }
                }
                .padding(.horizontal, JournalEdge)
            }
        }
        .padding(.top, topPad)
    }
}

// ---------- The glow ----------

/// The day feature's colours behind the whole page, in the Journal's "editorial" strength (Android AmbientGlow with
/// editorial = true, 2.13.9 / 2.13.10). Dark palettes (Ink, Noir, dark themes): the wash leans 80% of the way from
/// the page colour toward the artwork's (the lower colour 68%), its light pools at 85%. Light palettes (Paper,
/// Lumière): a clear tint of the cover under the head of the page (22%, gone by 80% of the height) with two large
/// pools of its colours (28% / 22%). Still: it holds the drift's resting position and only eases (0.9 s) when the
/// feature changes, so once drawn it costs nothing.
struct JournalGlow: View {
    let glow: ArtworkGlow?

    var body: some View {
        GeometryReader { g in
            ZStack {
                if let c = glow {
                    if Theme.isDark { dark(c, g.size) } else { light(c, g.size) }
                }
            }
            .animation(.easeInOut(duration: 0.9), value: glow)
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    /// The pools' resting centres (Android's still positions), within the first 2.4 widths of the page.
    private func centres(_ size: CGSize) -> (UnitPoint, UnitPoint) {
        let h = min(size.height, size.width * 2.4)
        let full = max(1, size.height)
        return (UnitPoint(x: 0.4, y: h * 0.307 / full), UnitPoint(x: 0.78, y: h * 0.569 / full))
    }

    @ViewBuilder private func dark(_ c: ArtworkGlow, _ size: CGSize) -> some View {
        // Core's washTargets: page 80% / 68% toward the cover's deep shade; in "Your theme" that shade is mixed
        // half-and-half with the palette's own colour, so two dark themes differ under one cover. Ink and Noir as before.
        let wash = Glow.washTargets(bg: Theme.palette.background, glow: c.hexes, dark: true, editorial: true, themeColour: Theme.glowTheme)
        let top = Color(hex: wash.top)
        let bottom = Color(hex: wash.bottom)
        let lightPool = c.top.shade(sat: 0.4...0.75, bri: 0.5...0.65)
        let ab = centres(size)
        LinearGradient(stops: [.init(color: top, location: 0), .init(color: top.opacity(0.85), location: 0.35),
                               .init(color: bottom.opacity(0.8), location: 0.75), .init(color: bottom.opacity(0.6), location: 1)],
                       startPoint: .top, endPoint: .bottom)
        RadialGradient(colors: [lightPool.opacity(0.32 * 0.85), .clear], center: ab.0, startRadius: 0, endRadius: size.width)
        RadialGradient(colors: [bottom.opacity(0.5 * 0.85), .clear], center: ab.1, startRadius: 0, endRadius: size.width * 0.85)
    }

    @ViewBuilder private func light(_ c: ArtworkGlow, _ size: CGSize) -> some View {
        let top = Color(uiColor: c.top)
        let bottom = Color(uiColor: c.bottom)
        let h = min(size.height, size.width * 2.4)
        let ab = centres(size)
        LinearGradient(stops: [.init(color: top.opacity(0.22), location: 0), .init(color: bottom.opacity(0.1), location: 0.45),
                               .init(color: .clear, location: 0.8)],
                       startPoint: .top, endPoint: .bottom)
            .frame(height: h)
            .frame(maxHeight: .infinity, alignment: .top)
        RadialGradient(colors: [top.opacity(0.28), .clear], center: ab.0, startRadius: 0, endRadius: size.width * 1.15)
        RadialGradient(colors: [bottom.opacity(0.22), .clear], center: ab.1, startRadius: 0, endRadius: size.width * 0.85 * 1.15)
    }
}
