import SwiftUI

/*
 * Home in the Cinema Journal design on Apple TV (TV Settings → Appearance → Cinema Journal design). Read like an
 * edition of a film journal, laid out for the Siri Remote: a masthead with today's date, the day's one feature with
 * its own buttons, then one block under another (Core/TVJournalPlan.swift). Each block's heading comes to the top as
 * the remote enters it, and moving up to the feature always brings the whole top of the page, masthead included,
 * back into view. Same data as the classic TV Home and the phone Journal: nothing invented, every block hides when
 * it has nothing real, and everything that takes focus does something. No moving glow and no carousel: the page tint
 * is the artwork glow held still (its two pools at rest), from the feature's colours. Android TV: feature/tv/TvJournalHome.kt.
 */
struct TVJournalHome: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @ObservedObject var home: HomeModel
    @State private var extras: JournalExtras?
    @State private var glow: ArtworkGlow?
    @FocusState private var focus: String?
    /// The block the remote was last in, so its heading is brought up once per entry (never on every move).
    @State private var lastBlock: String?
    /// "Not now" on the Year card (read here so the edition drops the block at once).
    @AppStorage(tvYearDismissedKey) private var yearDismissed = ""

    private var feature: Title? { TVJournalPlan.feature(pick: nil, featured: home.featured) }

    var body: some View {
        let f = feature.map { home.filled($0) }
        let blocks = TVJournalPlan.blocks(planInput(f))
        ScrollViewReader { proxy in
            ScrollView(.vertical) {
                LazyVStack(alignment: .leading, spacing: TVJ.gap) {
                    ForEach(blocks, id: \.key) { b in
                        block(b, feature: f)
                            .padding(.top, b == .top ? 0 : 20)
                            .id(b.key)
                    }
                }
                .padding(.bottom, 240)
            }
            .scrollClipDisabled()
            .onChange(of: focus) { _, id in bringUp(id, proxy) }
        }
        .background {
            ZStack {
                Theme.background
                // The phone's glow (Core's colours and guard), painted once and never moving on TV.
                AmbientGlow(glow: glow, editorial: true, moving: false)
            }
            .ignoresSafeArea()
        }
        .defaultFocus($focus, "top|watch")
        .task(id: f.flatMap { $0.background ?? $0.poster } ?? "") {
            let src = f.flatMap { $0.background ?? $0.poster }
            glow = src == nil ? nil : await ArtworkTint.glow(src)
        }
        // Once a day per watchlist size and feature (as the phone Journal); kept in memory, facts cached on disk.
        // Asked for the edition's day (the banner's), so its blocks change with the day's film.
        .task(id: "\(app.library.watchlist.count)|\(f?.id ?? "")|\(home.loading)|\(home.day ?? 0)") { await loadEditions(f) }
    }

    /// The block the remote enters comes up to the top, heading and all, so the eye never chases the focus. The
    /// feature's block always goes right back to the top of the page, so the masthead is never left cut off.
    private func bringUp(_ id: String?, _ proxy: ScrollViewProxy) {
        guard let id else { lastBlock = nil; return }
        let b = TVJournalPlan.block(ofFocus: id)
        guard b != lastBlock || b == "top" else { return }
        lastBlock = b
        // A moment after the move, so the focus engine's own "scroll just enough" doesn't undo it.
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.06) {
            withAnimation(.easeOut(duration: 0.3)) { proxy.scrollTo(b, anchor: .top) }
        }
    }

    private func planInput(_ f: Title?) -> TVJournalPlan.Input {
        let layout = app.homeLayout
        // Organise Home rows: the edition's pieces leave out what the user hid; the rows below follow their order.
        let order = layout.arrange(HomeModel.availableTV(app)).filter { !$0.hidden }
        let shown = Set(order.map(\.id))
        var i = TVJournalPlan.Input(year: Browse.currentYear())
        i.feature = f
        i.failed = home.error != nil && !home.loading
        i.anniversary = extras?.anniversaries.first != nil
        i.going = (shown.contains(HomeLayout.continueRow) && !app.library.continueWatching.isEmpty)
            || (shown.contains(HomeLayout.upNext) && !home.upNext.isEmpty)
        i.scenes = shown.contains(HomeLayout.scenes) && !app.momentList.isEmpty
        // Only the recommendation rows the user shows (Picked for you and Because you watched are hidden apart).
        let because = home.because.filter { shown.contains($0.heading == HomeModel.pickedHeading ? HomeLayout.picked : HomeLayout.because) }
        i.because = because.map { BecauseRow(seed: $0.seed, items: home.filled($0.items), heading: $0.heading) }
        i.topRated = home.filled(home.topRated)
        i.newThisYear = home.filled(home.newThisYear)
        i.movies = home.filled(home.movies)
        i.series = home.filled(home.series)
        i.watchlist = app.library.watchlist
        i.double = extras?.doubleFeature != nil
        i.unexpectedId = extras?.unexpected?.title.id
        i.reasons = extras?.reasons != nil
        i.earth = !(extras?.places.isEmpty ?? true)
        i.tonightId = home.tonight?.title.id
        i.hideTop = layout.isHidden(HomeLayout.top)
        i.hideNew = layout.isHidden(HomeLayout.new)
        i.organise = !home.loading || f != nil
        // Ready-made rows leave out what the edition already shows, The Unexpected Pick and the day's feature included.
        let readyTitles = ReadyRows.titles(order: order.map(\.id), ready: home.ready,
                                           shown: home.shownKeys(app, also: [extras?.unexpected?.title, f].compactMap { $0 }))
        i.slots = TVJournalPlan.slots(order: order, layout: layout, movies: i.movies, series: i.series, watchlist: i.watchlist,
                                      newThisYear: i.newThisYear, topRated: i.topRated, because: i.because, pickedHeading: HomeModel.pickedHeading,
                                      addonRows: home.addonRows.map { (rowId: $0.row.rowId, addonName: $0.row.addonName, items: home.filled($0.items)) },
                                      tonight: home.tonight != nil, ready: home.ready, readyTitles: readyTitles.mapValues { home.filled($0) },
                                      yearCard: TVYearCard.offered(app, dismissed: yearDismissed) != nil)
        return i
    }

    private func loadEditions(_ f: Title?) async {
        // Wait for the day's feature while the page is still loading, so the blocks are worked out once.
        if f == nil && home.loading { return }
        let sources = JournalEditionsSources.live(tmdb: app.tmdbConnected ? app.tmdb : nil)
        let found = await JournalEditions.shared.load(watched: app.finishedTitles, listed: app.library.watchlist, feature: f,
                                                      sources: sources, today: JournalDay(home.editionDate))
        if !Task.isCancelled { extras = found }
    }

    // ---------- Blocks ----------

    @ViewBuilder private func block(_ b: TVJournalBlock, feature f: Title?) -> some View {
        switch b {
        case .top:
            VStack(alignment: .leading, spacing: 0) {
                TVJMasthead(now: home.editionDate)
                if let f {
                    TVJFeature(title: f, focus: $focus)
                } else {
                    Text(home.loading ? "Loading today's edition…" : home.error ?? "Nothing to show yet. Add a catalogue in Settings → Add-ons.")
                        .font(Theme.ui(28)).foregroundStyle(Theme.text.opacity(0.7))
                        .padding(.horizontal, TVJ.edge).padding(.top, 30)
                    if home.error != nil && !home.loading {
                        Button("TRY AGAIN") { Task { await home.load(app) } }
                            .buttonStyle(TVJButtonStyle(kind: .plain))
                            .focused($focus, equals: "top|watch")
                            .padding(.horizontal, TVJ.edge).padding(.top, 20)
                    }
                }
            }
            .focusSection()
        case .special:
            if let a = extras?.anniversaries.first { TVJSpecialEdition(anniversary: a, focus: $focus) }
        case .going:
            goingRow
        case .scenes:
            scenesRow
        case .shelf(let title, let items):
            TVJRow(kicker: "The curator's shelf", title: title) { posters("shelf", items) }
        case .double:
            if let d = extras?.doubleFeature { TVJDoubleFeature(feature: d, focus: $focus) }
        case .archive(let items):
            TVJRow(kicker: "From the archive", title: "Films that have earned their place", sub: "Highly rated, and at least fifteen years old") {
                posters("archive", items)
            }
        case .unexpected:
            if let g = extras?.unexpected { TVJUnexpectedPick(gem: g, focus: $focus) }
        case .fresh(let items):
            TVJFresh(films: items, focus: $focus)
        case .reasons:
            if let r = extras?.reasons { TVJThreeReasons(reasons: r, focus: $focus) }
        case .earth:
            if let p = extras?.places, !p.isEmpty { TVJSomewhereOnEarth(spots: p, focus: $focus) }
        case .row(let r):
            TVJRow(kicker: r.kicker, title: r.title, sub: r.sub) { posters("row-" + r.key, r.items) }
        case .tonight(let title):
            if let t = home.tonight { TVJTonight(film: t, heading: title, focus: $focus) { home.anotherTonight(app) } }
        case .note(let key, let kicker, let title):
            TVJReadyNote(model: home, id: key, kicker: kicker, title: title, focus: $focus)
        case .year(let title):
            TVJYear(heading: title, focus: $focus)
        case .organise:
            TVJOrganise(focus: $focus)
        case .end:
            Text("— End of today's edition —")
                .font(Theme.ui(18, .medium)).tracking(2)
                .foregroundStyle(Theme.secondary.opacity(0.6))
                .frame(maxWidth: .infinity)
        }
    }

    @ViewBuilder private func posters(_ block: String, _ items: [Title]) -> some View {
        ForEach(Array(items.enumerated()), id: \.element.id) { i, t in
            TVJPosterFocus(title: t, focus: $focus, id: "\(block)|\(i)")
        }
    }

    private var goingRow: some View {
        // Continue Watching and Continue Series hidden in Organise Home rows leave this block too.
        let cont = app.homeLayout.isHidden(HomeLayout.continueRow) ? [] : app.library.continueWatching
        let next = app.homeLayout.isHidden(HomeLayout.upNext) ? [] : home.upNext
        return TVJRow(kicker: "Continue your story", title: "Where you left off") {
            ForEach(Array(cont.enumerated()), id: \.element.id) { i, p in
                TVJWideCard(image: p.title.background ?? p.title.poster, name: p.title.name, line: p.episodeLine, fraction: p.fraction,
                            focus: $focus, id: "going|p\(i)") {
                    play.play(TVFormat.target(p), app: app)
                }
            }
            ForEach(Array(next.enumerated()), id: \.element.id) { i, u in
                TVJWideCard(image: u.episode.thumbnail ?? u.show.background, name: u.show.name, line: "\(u.episode.label) · \(u.episode.name)",
                            fraction: nil, focus: $focus, id: "going|u\(i)") {
                    play.play(u.target, app: app)
                }
            }
        }
    }

    private var scenesRow: some View {
        VStack(alignment: .leading, spacing: 6) {
            TVJHeading(kicker: "Your scenes", title: app.homeLayout.nameOf(HomeLayout.scenes, "Moments you saved"), sub: "Select plays from that place; hold for more")
            NavigationLink(value: ScenesLink()) { Text("SEE ALL  →") }
                .buttonStyle(TVJButtonStyle(kind: .link))
                .focused($focus, equals: "scenes|all")
                .padding(.horizontal, TVJ.edge - 30)
            ScrollView(.horizontal) {
                LazyHStack(alignment: .top, spacing: 40) {
                    ForEach(Array(app.momentList.prefix(20))) { m in TVSceneCard(moment: m) }
                }
                .padding(.horizontal, TVJ.edge)
                .padding(.vertical, 24)
            }
            .scrollClipDisabled()
        }
        .focusSection()
    }
}

/// A poster whose focus the page follows (so its block comes up to the top).
private struct TVJPosterFocus: View {
    let title: Title
    var focus: FocusState<String?>.Binding
    let id: String

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            NavigationLink(value: title) {
                Artwork(url: title.poster, alt: title.background, fallback: title.name, requestWidth: ImageUrls.poster, maxPixels: 600)
                    .frame(width: 220, height: 330)
            }
            .buttonStyle(.card)
            .focused(focus, equals: id)
            .accessibilityLabel(title.name)
            Text(title.name).font(Theme.ui(22, .semibold)).foregroundStyle(focus.wrappedValue == id ? Theme.text : Theme.secondary).lineLimit(1)
        }
        .frame(width: 220, alignment: .leading)
    }
}

/// A wide card (Continue your story): the picture, how far along, the name and a line.
struct TVJWideCard: View {
    let image: String?
    let name: String
    let line: String?
    let fraction: Double?
    var focus: FocusState<String?>.Binding
    let id: String
    let action: () -> Void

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
            .focused(focus, equals: id)
            Text(name).font(Theme.display(28)).foregroundStyle(Theme.text).lineLimit(1)
            if let l = line { Text(l.uppercased()).font(Theme.ui(16, .semibold)).tracking(1.4).foregroundStyle(Theme.secondary).lineLimit(1) }
        }
        .frame(width: 440, alignment: .leading)
    }
}

// ---------- Masthead and feature ----------

/// "Dipash." and the edition's date over a thin rule; the edition number is the day of the year. `now`: the
/// edition's day (HomeModel.editionDate), so the date and number change only with the day's film.
private struct TVJMasthead: View {
    let now: Date
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .lastTextBaseline, spacing: 0) {
                Text("Dipash").font(Theme.display(58)).foregroundStyle(Theme.text)
                Text(".").font(Theme.display(58)).foregroundStyle(Theme.gold)
                Spacer(minLength: 20)
                TVJKicker(JournalMasthead.date(now), color: Theme.secondary)
            }
            Rectangle().fill(Theme.divider).frame(height: 1).padding(.top, 12)
            TVJKicker(JournalMasthead.edition(now)).padding(.top, 12)
        }
        .padding(.horizontal, TVJ.edge)
        .padding(.top, 20)
        .padding(.bottom, 10)
        .accessibilityElement(children: .combine)
    }
}

/// The day's one feature: its picture on the right melting into the page, the kicker, the title in the display face,
/// its meta and the start of its own story, and three buttons (watch, save, its whole story).
private struct TVJFeature: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let title: Title
    var focus: FocusState<String?>.Binding

    var body: some View {
        let t = title
        ZStack(alignment: .topTrailing) {
            Artwork(url: t.background ?? t.poster, fallback: "", requestWidth: ImageUrls.backdrop, maxPixels: 1920)
                .frame(width: 1180, height: 664)
                .mask(LinearGradient(stops: [.init(color: .clear, location: 0), .init(color: .black.opacity(0.5), location: 0.35), .init(color: .black, location: 0.7)],
                                     startPoint: .leading, endPoint: .trailing))
                .mask(LinearGradient(stops: [.init(color: .clear, location: 0), .init(color: .black, location: 0.18), .init(color: .black, location: 0.6), .init(color: .clear, location: 1)],
                                     startPoint: .top, endPoint: .bottom))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 0) {
                TVJKicker(TVJ.kicker(series: t.type == .series))
                Text(t.name).font(Theme.display(76)).foregroundStyle(Theme.text).lineLimit(2).minimumScaleFactor(0.7).padding(.top, 10)
                if let m = TVJ.meta(t) { TVJKicker(m, color: Theme.secondary, size: 18).padding(.top, 14) }
                if let o = t.overview, !o.isEmpty {
                    Text(o).font(Theme.ui(26)).foregroundStyle(Theme.text.opacity(0.86)).lineLimit(3).padding(.top, 18)
                }
                buttons(t).padding(.top, 30)
            }
            .frame(maxWidth: 860, alignment: .leading)
            .padding(.leading, TVJ.edge)
            .padding(.top, 70)
            .frame(maxWidth: .infinity, alignment: .topLeading)
        }
        .frame(maxWidth: .infinity, minHeight: 620, alignment: .topLeading)
    }

    private func buttons(_ t: Title) -> some View {
        HStack(spacing: 22) {
            if t.type == .movie && t.tmdbRef == nil {
                Button { play.play(PlayTarget(title: t, episode: nil), app: app) } label: {
                    Text(app.resumeMs(t.id) > 0 ? "RESUME FILM" : "WATCH FILM")
                }
                .buttonStyle(TVJButtonStyle(kind: .filled))
                .focused(focus, equals: "top|watch")
            } else {
                NavigationLink(value: t) { Text(t.type == .series ? "SEE EPISODES" : "OPEN") }
                    .buttonStyle(TVJButtonStyle(kind: .filled))
                    .focused(focus, equals: "top|watch")
            }
            if t.tmdbRef == nil {
                Button { app.toggleWatchlist(t) } label: { Text(app.inWatchlist(t) ? "SAVED ✓" : "SAVE") }
                    .buttonStyle(TVJButtonStyle(kind: .plain))
                    .focused(focus, equals: "top|save")
            }
            // The title's own page: its whole story, cast and Beyond the Frame.
            NavigationLink(value: t) { Text("FULL STORY  →") }
                .buttonStyle(TVJButtonStyle(kind: .link))
                .focused(focus, equals: "top|story")
        }
    }
}

// ---------- The Journal's blocks ----------

/// A film of yours released on this day: the journal prints a special edition for it, in a double brass rule.
private struct TVJSpecialEdition: View {
    let anniversary: Anniversary
    var focus: FocusState<String?>.Binding

    var body: some View {
        let a = anniversary
        let t = a.film.title
        NavigationLink(value: t) {
            HStack(alignment: .center, spacing: 36) {
                Artwork(url: t.background ?? t.poster, fallback: t.name, requestWidth: 780, maxPixels: 900)
                    .frame(width: 480, height: 270)
                    .clipShape(RoundedRectangle(cornerRadius: 3))
                VStack(alignment: .leading, spacing: 8) {
                    TVJKicker("Special edition  ·  \(a.years) \(a.years == 1 ? "year" : "years")")
                    Text(a.years == 1 ? "A year ago today" : "\(a.years) years ago today").font(Theme.display(50)).foregroundStyle(Theme.gold)
                    Text(t.name).font(Theme.display(40)).foregroundStyle(Theme.text).lineLimit(2)
                    Text("Released \(a.releasedText) · \(a.film.watched ? "You've watched it" : "On your list")")
                        .font(Theme.ui(24)).foregroundStyle(Theme.secondary)
                    Text("Release date from TMDB").font(Theme.ui(18)).foregroundStyle(Theme.secondary.opacity(0.7))
                }
                Spacer(minLength: 0)
            }
            .padding(24)
            .overlay(RoundedRectangle(cornerRadius: 2).stroke(Theme.gold.opacity(0.6), lineWidth: 1).padding(8))
            .overlay(RoundedRectangle(cornerRadius: 3).stroke(Theme.gold, lineWidth: 2))
            .padding(10)
        }
        .buttonStyle(TVJBlockStyle())
        .focused(focus, equals: "special|0")
        .padding(.horizontal, TVJ.edge - 10)
        .focusSection()
    }
}

/// Two films and the real link between them, as a programme for the evening, and the director's page.
private struct TVJDoubleFeature: View {
    let feature: DoubleFeature
    var focus: FocusState<String?>.Binding

    var body: some View {
        let d = feature
        VStack(alignment: .leading, spacing: 6) {
            TVJHeading(kicker: "The double feature", title: d.link.replacingOccurrences(of: DoubleFeature.prefix, with: "Two by "),
                       sub: "\(d.link). Watch them in the order they were made.")
            HStack(alignment: .center, spacing: 0) {
                bill("I", d.first)
                Text("&").font(Theme.display(90)).foregroundStyle(Theme.gold).padding(.horizontal, 44)
                bill("II", d.second)
                if let id = d.personId {
                    NavigationLink(value: Person(id: id, name: d.director, role: "Director", photo: nil)) { Text("\(d.director)'s page  →") }
                        .buttonStyle(TVJButtonStyle(kind: .link))
                        .focused(focus, equals: "double|person")
                        .padding(.leading, 60)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, TVJ.edge)
            .padding(.vertical, 24)
        }
        .focusSection()
    }

    private func bill(_ n: String, _ t: Title) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            NavigationLink(value: t) {
                Artwork(url: t.poster, alt: t.background, fallback: t.name, requestWidth: ImageUrls.poster, maxPixels: 600)
                    .frame(width: 240, height: 360)
            }
            .buttonStyle(.card)
            .focused(focus, equals: "double|\(n)")
            .accessibilityLabel(t.name)
            Text(t.name).font(Theme.ui(22, .semibold)).foregroundStyle(Theme.text).lineLimit(1)
            TVJKicker("\(n).  \(t.year.map { String($0.prefix(4)) } ?? "")", size: 18)
        }
        .frame(width: 240, alignment: .leading)
    }
}

/// A film scored well by enough people that few have found; the facts say so, nothing more.
private struct TVJUnexpectedPick: View {
    let gem: HiddenGem
    var focus: FocusState<String?>.Binding

    var body: some View {
        let t = gem.title
        VStack(alignment: .leading, spacing: 6) {
            TVJHeading(kicker: "The unexpected pick", title: t.name + (t.year.map { " (\($0.prefix(4)))" } ?? ""))
            NavigationLink(value: t) {
                HStack(alignment: .center, spacing: 36) {
                    Artwork(url: t.background ?? t.poster, fallback: t.name, requestWidth: 780, maxPixels: 1000)
                        .frame(width: 640, height: 360)
                        .overlay(LinearGradient(stops: [.init(color: .clear, location: 0.55), .init(color: .black.opacity(0.7), location: 1)], startPoint: .top, endPoint: .bottom))
                        .overlay(alignment: .bottomLeading) {
                            HStack(alignment: .lastTextBaseline, spacing: 12) {
                                if let r = t.rating { Text(String(format: "%.1f", r)).font(Theme.display(60)).foregroundStyle(.white) }
                                Text("on TMDB from \(JournalEditionsMath.grouped(gem.votes)) votes").font(Theme.ui(20)).foregroundStyle(.white.opacity(0.85))
                            }
                            .padding(20)
                        }
                        .clipShape(RoundedRectangle(cornerRadius: 3))
                    VStack(alignment: .leading, spacing: 14) {
                        if let o = t.overview, !o.isEmpty {
                            Text(FrameParsing.hook(o)).font(Theme.display(32)).foregroundStyle(Theme.text).lineLimit(5)
                        }
                        Text("Picked for a high TMDB rating from relatively few voters; not on your list or watched")
                            .font(Theme.ui(18)).foregroundStyle(Theme.secondary.opacity(0.8))
                    }
                    Spacer(minLength: 0)
                }
                .padding(14)
            }
            .buttonStyle(TVJBlockStyle())
            .focused(focus, equals: "unexpected|0")
            .padding(.horizontal, TVJ.edge - 14)
        }
        .focusSection()
    }
}

/// This year's films as editorial entries along a row: a small poster, the name, its meta, the first lines of its story.
private struct TVJFresh: View {
    let films: [Title]
    var focus: FocusState<String?>.Binding

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            TVJHeading(kicker: "Recently released", title: "New this year")
            ScrollView(.horizontal) {
                LazyHStack(alignment: .top, spacing: 24) {
                    ForEach(Array(films.enumerated()), id: \.element.id) { i, t in entry(i, t) }
                }
                .padding(.horizontal, TVJ.edge - 12)
                .padding(.vertical, 16)
            }
            .scrollClipDisabled()
        }
        .focusSection()
    }

    private func entry(_ i: Int, _ t: Title) -> some View {
        NavigationLink(value: t) {
            HStack(alignment: .top, spacing: 22) {
                Artwork(url: t.poster, fallback: t.name, requestWidth: ImageUrls.poster, maxPixels: 400)
                    .frame(width: 130, height: 195)
                    .clipShape(RoundedRectangle(cornerRadius: 3))
                VStack(alignment: .leading, spacing: 8) {
                    Text(t.name).font(Theme.display(32)).foregroundStyle(Theme.text).lineLimit(2)
                    if let m = TVJ.meta(t) { TVJKicker(m, color: Theme.secondary, size: 16) }
                    if let o = t.overview { Text(o).font(Theme.ui(20)).foregroundStyle(Theme.text.opacity(0.75)).lineLimit(3) }
                }
                Spacer(minLength: 0)
            }
            .padding(12)
            .frame(width: 660, alignment: .leading)
        }
        .buttonStyle(TVJBlockStyle())
        .focused(focus, equals: "fresh|\(i)")
    }
}

/// One film from your list and three real facts about it, each with its source.
private struct TVJThreeReasons: View {
    let reasons: ThreeReasons
    var focus: FocusState<String?>.Binding

    var body: some View {
        let r = reasons
        VStack(alignment: .leading, spacing: 6) {
            TVJHeading(kicker: "One film, three reasons", title: r.film.name, sub: "From your list")
            NavigationLink(value: r.film) {
                HStack(alignment: .top, spacing: 36) {
                    Artwork(url: r.film.poster, fallback: r.film.name, requestWidth: ImageUrls.poster, maxPixels: 500)
                        .frame(width: 200, height: 300)
                        .clipShape(RoundedRectangle(cornerRadius: 3))
                    VStack(alignment: .leading, spacing: 22) {
                        ForEach(Array(r.reasons.enumerated()), id: \.offset) { i, reason in
                            HStack(alignment: .firstTextBaseline, spacing: 18) {
                                Text("\(i + 1)").font(Theme.display(46)).foregroundStyle(Theme.gold).frame(width: 46, alignment: .leading)
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(reason.text).font(Theme.display(30)).foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
                                    TVJKicker(reason.source, color: Theme.secondary, size: 15)
                                }
                            }
                        }
                    }
                    .frame(maxWidth: 1000, alignment: .leading)
                    Spacer(minLength: 0)
                }
                .padding(14)
            }
            .buttonStyle(TVJBlockStyle())
            .focused(focus, equals: "reasons|0")
            .padding(.horizontal, TVJ.edge - 14)
        }
        .focusSection()
    }
}

/// Where your films were made: a photo from Wikimedia Commons, the place and the film. On TV there is nowhere to open
/// a map or a web page, so each place opens its film instead.
private struct TVJSomewhereOnEarth: View {
    let spots: [PlaceSpot]
    var focus: FocusState<String?>.Binding

    var body: some View {
        let lead = spots[0]
        VStack(alignment: .leading, spacing: 6) {
            TVJHeading(kicker: "Somewhere on Earth", title: "Where your films were made")
            HStack(alignment: .top, spacing: 40) {
                NavigationLink(value: lead.film) {
                    VStack(alignment: .leading, spacing: 8) {
                        Artwork(url: lead.place.image, fallback: lead.place.name, requestWidth: 780, maxPixels: 900)
                            .frame(width: 600, height: 450)
                            .clipShape(RoundedRectangle(cornerRadius: 3))
                        Text((lead.place.flag.map { "\($0)  " } ?? "") + lead.place.name).font(Theme.display(42)).foregroundStyle(Theme.text).lineLimit(2)
                        Text("A filming location of \(lead.film.name)" + (lead.film.year.map { " (\($0.prefix(4)))" } ?? ""))
                            .font(Theme.display(26)).italic().foregroundStyle(Theme.secondary).lineLimit(2)
                    }
                    .padding(12)
                    .frame(width: 624, alignment: .leading)
                }
                .buttonStyle(TVJBlockStyle())
                .focused(focus, equals: "earth|lead")
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(Array(spots.dropFirst().enumerated()), id: \.offset) { i, s in
                        if i > 0 { Rectangle().fill(Theme.divider).frame(height: 1) }
                        NavigationLink(value: s.film) {
                            HStack(spacing: 20) {
                                Text((s.place.flag.map { "\($0)  " } ?? "") + s.place.name).font(Theme.ui(26)).foregroundStyle(Theme.text).lineLimit(1)
                                Spacer(minLength: 10)
                                Text(s.film.name).font(Theme.ui(20, .semibold)).foregroundStyle(Theme.gold).lineLimit(1).frame(maxWidth: 320, alignment: .trailing)
                            }
                            .padding(.horizontal, 16).padding(.vertical, 18)
                        }
                        .buttonStyle(TVJBlockStyle())
                        .focused(focus, equals: "earth|\(i)")
                    }
                    Text("Places: Wikidata · Photos: Wikimedia Commons, under each file's own licence")
                        .font(Theme.ui(18)).foregroundStyle(Theme.secondary.opacity(0.8)).padding(.top, 14).padding(.leading, 16)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .focusSection()
            }
            .padding(.horizontal, TVJ.edge - 12)
        }
        .focusSection()
    }
}
