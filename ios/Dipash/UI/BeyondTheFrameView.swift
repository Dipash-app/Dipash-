import SwiftUI

/*
 * Beyond the Frame (Cinema Journal, iPhone and iPad): a film's other story as a picture-led magazine feature, plus the two
 * pieces the Journal title page embeds (the teaser and Before You Watch). Words are the film's own Wikipedia article;
 * pictures and facts come from TMDB, Wikidata, Wikimedia Commons, Open Library and the Cover Art Archive. Looked up
 * only when a Journal title page or this page opens for an IMDb title; cached (Core/BeyondTheFrame.swift).
 * Android: feature/frame/BeyondTheFrame.kt and the Journal parts of feature/details/Details.kt.
 *
 * iPad (`journalWide`): a wide opening picture, the chapters in a centred column (text kept to a readable measure,
 * casting, music and the director's signature in two columns), and stills and photo moments across the whole screen.
 */

/// Opens Beyond the Frame for a title (navigation value; destination in TitleDestinations).
struct FrameLink: Hashable { let title: Title }

/// Finished, or 90% played (After the Credits may open; Before You Watch is no longer shown).
@MainActor func frameWatched(_ app: AppModel, _ title: Title) -> Bool {
    guard let p = app.library.progress[title.id] else { return false }
    return p.finished || p.fraction >= 0.9
}

/// The cached Beyond the Frame material (read off the main thread), else one lookup.
func frameArticle(_ imdbId: String) async -> FrameArticle? {
    if let hit = await Task.detached(priority: .userInitiated, operation: { FrameStore.cached(imdbId) }).value { return hit }
    return try? await FrameStore.load(imdbId)
}

/// Everything the page loads, published as it arrives.
@MainActor
final class FrameModel: ObservableObject {
    @Published var loading = true
    @Published var article: FrameArticle?
    @Published var error: String?
    @Published var tmdb: TmdbFrame?
    @Published var signature: DirectorSignature?
    @Published var composer: Person?
    @Published var links: [FrameNextLink] = []
    @Published var ratings: [ExternalRating] = []
    @Published var collection: TitleCollection?
    @Published var glow: ArtworkGlow?
    private var loadedFor: String?

    func load(_ t: Title, app: AppModel, force: Bool = false) async {
        guard force || loadedFor != t.id else { return }
        loadedFor = t.id
        loading = true
        error = nil
        async let w: Void = loadArticle(t)
        async let m: Void = loadTmdb(t, app: app)
        async let s: Void = loadScores(t, app: app)
        _ = await (w, m, s)
        await resolveComposer(app)
    }

    private func loadArticle(_ t: Title) async {
        guard t.isImdb else { loading = false; return }
        let id = t.id
        if let hit = await Task.detached(priority: .userInitiated, operation: { FrameStore.cached(id) }).value {
            article = hit
        } else {
            do { article = try await FrameStore.load(id) } catch { self.error = error.localizedDescription }
        }
        loading = false
    }

    private func loadTmdb(_ t: Title, app: AppModel) async {
        guard app.tmdbConnected, t.isImdb else { return }
        guard let f = try? await app.tmdb.frame(imdb: t.id, type: t.type) else { return }
        tmdb = f
        if let cid = f.collectionId { collection = try? await app.tmdb.frameCollection(cid) }
        if t.type == .movie, let d = f.directors.first {
            signature = try? await app.tmdb.directorSignature(personId: d.id, name: d.name, full: true)
        }
        links = await nextLinks(t, frame: f, app: app)
    }

    private func loadScores(_ t: Title, app: AppModel) async {
        guard app.mdbListConnected, t.isImdb, let r = try? await app.mdbList.ratings(t.type, t.id) else { return }
        ratings = r
    }

    /// The music card's composer: TMDB's full credits, else the crew, else Wikidata; a photo from wherever there is one.
    private func resolveComposer(_ app: AppModel) async {
        let wd = article?.facts.composers.first
        guard let base = FrameComposer.pick(tmdb, crew: tmdb?.crew ?? [], wikidata: wd) else { return }
        let api = app.tmdb
        let connected = app.tmdbConnected
        var c = base
        c.photo = await FrameComposer.photo(base, wikidata: wd) { id in
            guard connected, let p = try? await api.person(id) else { return nil }
            return p.person.photo
        }
        composer = c
    }

    /// Real connections only: other films by the same director and the same composer (TMDB credits).
    private func nextLinks(_ t: Title, frame f: TmdbFrame, app: AppModel) async -> [FrameNextLink] {
        var seen: Set<String> = [t.id, Tmdb.tmdbTitleId(t.type, f.tmdbId)]
        for p in collection?.parts ?? [] { seen.insert(p.id) }
        var people: [(Person, String, [String])] = []
        if let d = f.directors.first { people.append((d, "Also directed by", ["Director"])) }
        if let c = f.composers.first { people.append((c, "Also scored by", Tmdb.composerJobs)) }
        var out: [FrameNextLink] = []
        for (p, words, jobs) in people {
            guard let full = try? await app.tmdb.personFull(p.id) else { continue }
            let picks = full.filmography.filter { c in
                let roles = (c.role ?? "").components(separatedBy: " · ")
                return roles.contains { jobs.contains($0) } && c.title.poster != nil && c.title.rating != nil && !seen.contains(c.title.id)
            }
            .sorted { $0.popularity > $1.popularity }.prefix(3)
            for c in picks {
                seen.insert(c.title.id)
                out.append(FrameNextLink(title: c.title, reason: "\(words) \(p.name)"))
            }
        }
        return out
    }
}

/// The Beyond the Frame page (Journal).
struct BeyondTheFrameView: View {
    let link: FrameLink
    @EnvironmentObject var app: AppModel
    @Environment(\.journalWide) private var wide
    @StateObject private var model = FrameModel()
    @State private var progress = FrameReadingProgress()
    /// The page is being scrolled (iOS 18): the glow holds still meanwhile.
    @State private var scrolling = false

    private var title: Title { link.title }
    private var stills: [String] {
        let b = model.tmdb?.backdrops ?? []
        return b.isEmpty ? [title.background].compactMap { $0 } : b
    }

    var body: some View {
        GeometryReader { geo in
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    FrameHero(name: title.name, still: stills.first ?? title.poster)
                    content(viewport: geo.size.height)
                }
                .padding(.bottom, 40)
                .frame(width: geo.size.width)
                .clipped()
                .background(GeometryReader { g in Color.clear.preference(key: FrameScrollKey.self, value: g.frame(in: .named("frameScroll"))) })
            }
            .coordinateSpace(name: "frameScroll")
            .onPreferenceChange(FrameScrollKey.self) { r in
                progress.update(contentTop: r.minY, contentHeight: r.height, viewport: geo.size.height)
            }
            .background {
                ZStack {
                    Theme.background
                    AmbientGlow(glow: model.glow, editorial: true, moving: !scrolling)
                }
                .ignoresSafeArea()
            }
            .glowScrollWatch($scrolling)
            .ignoresSafeArea(edges: .top)
        }
        // Over a glow the second text and brass words lean toward the main text (GlowInkStyle).
        .environment(\.glowLean, model.glow != nil)
        .overlay(alignment: .top) { FrameReadingLine(progress: progress) }
        .floatingBackButton()
        .toolbar(.hidden, for: .tabBar)
        .task(id: title.id) { await model.load(title, app: app) }
        .task(id: stills.first ?? title.poster ?? "") { model.glow = await ArtworkTint.glow(stills.first ?? title.poster) }
    }

    @ViewBuilder private func content(viewport: CGFloat) -> some View {
        if model.loading && model.article == nil {
            VStack(alignment: .leading, spacing: 10) {
                ForEach(0..<5, id: \.self) { _ in Shimmer(corner: 3).frame(height: 14) }
            }
            .padding(JournalEdge)
            .modifier(FrameColumn(on: wide))
        } else if model.article == nil, let e = model.error {
            ErrorState(message: e) { Task { await model.load(title, app: app, force: true) } }
        } else if let a = model.article, a.worthShowing {
            let items = plan(a)
            ForEach(items) { item in
                // Cinema Journal phase 2: the Rabbit Hole, numbered as the next chapter, just before the sources.
                if item.id == "credit", Theme.journal {
                    FrameRabbitTeaser(title: title, chapter: (items.compactMap(\.chapter).max() ?? 0) + 1)
                        .modifier(FrameColumn(on: wide))
                }
                // iPad: stills and photo moments keep the whole width; every other chapter sits in the column.
                block(item, a, viewport: viewport)
                    .modifier(FrameColumn(on: wide && !Self.fullWidth(item)))
            }
        } else {
            Text("There isn't enough reliable material about this film yet. Beyond the Frame only shows what its Wikipedia article, Wikidata and TMDB really say.")
                .font(Theme.ui(14)).foregroundStyle(GlowInkStyle.quiet).fixedSize(horizontal: false, vertical: true)
                .padding(JournalEdge)
                .modifier(FrameColumn(on: wide))
        }
    }

    /// The chapters drawn across the whole screen on an iPad: stills and photo moments.
    private static func fullWidth(_ item: FramePlanItem) -> Bool {
        switch item.block {
        case .still, .moment: return true
        default: return false
        }
    }

    private func plan(_ a: FrameArticle) -> [FramePlanItem] {
        FramePlan.build(FramePlan.Input(article: a, tmdb: model.tmdb, stills: stills, signature: model.signature, composer: model.composer,
                                        ratings: model.ratings, collection: model.collection, links: model.links, name: title.name,
                                        year: model.tmdb?.year ?? title.year.flatMap { Int($0.prefix(4)) }))
    }

    @ViewBuilder private func block(_ item: FramePlanItem, _ a: FrameArticle, viewport: CGFloat) -> some View {
        let n = item.chapter
        switch item.block {
        case .contents(let names):
            FrameContents(chapters: names)
        case .lead(let s):
            FrameLead(story: s, url: a.section(s.anchor), chapter: n)
        case .still(let img):
            FullBleed(img: img, caption: "From \(title.name) · TMDB")
        case .money(let budget, let gross, let year):
            FrameMoneySpread(budget: budget, gross: gross, year: year, isMovie: title.type == .movie, chapter: n)
        case .people(let s, let crew):
            FramePeopleBlock(story: s, crew: crew, url: s.flatMap { a.section($0.anchor) }, chapter: n)
        case .signature(let sig):
            FrameSignatureSpread(sig: sig, currentTmdbId: model.tmdb?.tmdbId, chapter: n)
        case .sound(let s, let composer, let album, let listen):
            FrameSoundBlock(story: s, url: s.flatMap { a.section($0.anchor) }, composer: composer, album: album, listen: listen, chapter: n)
        case .book(let w):
            FrameBookBlock(work: w, chapter: n)
        case .world(let s, let places):
            FrameWorldBlock(story: s, url: s.flatMap { a.section($0.anchor) }, places: places, chapter: n)
        case .timeline(let points):
            FrameTimelineBlock(points: points, article: a, chapter: n)
        case .story(let s, let panel):
            FrameStoryBlock(story: s, url: a.section(s.anchor), panel: panel, chapter: n)
        case .making(let clips):
            FrameMakingOf(clips: clips, chapter: n)
        case .moment(let img, let q):
            FramePhotoMoment(img: img, quote: q, url: a.section(q.anchor), height: min(wide ? 900 : 820, max(420, viewport * (wide ? 0.8 : 0.86))))
        case .quote(let q):
            FramePullQuote(text: q.text, credit: "Quoted in Wikipedia · “\(q.heading)”", url: a.section(q.anchor))
        case .verdict(let r):
            FrameVerdict(ratings: r, chapter: n)
        case .review(let r):
            FramePullQuote(text: FrameParsing.hook(r.text), credit: "\(r.author), reviewing on TMDB", url: r.url, small: true)
        case .honours(let awards, let nominations):
            FrameHonours(awards: awards, nominations: nominations, chapter: n)
        case .after(let af):
            FrameAfterTheCredits(after: af, watched: frameWatched(app, title), name: title.name, article: a, collection: model.collection,
                                 selfTmdbId: model.tmdb?.tmdbId, chapter: n)
        case .collection(let col):
            FrameCollectionBlock(collection: col)
        case .companies(let list):
            FrameCompanies(list: list, type: title.type, chapter: n)
        case .keywords(let list):
            FrameKeywords(list: list, type: title.type, chapter: n)
        case .links(let list):
            FrameIfYouLoved(links: list, chapter: n)
        case .credit:
            FrameCredit(article: a, tmdb: model.tmdb != nil)
        }
    }
}

/// The "BEYOND THE FRAME" block on a Journal title page; shows only with enough real material.
struct FrameTeaser: View {
    let title: Title
    @EnvironmentObject var app: AppModel
    @State private var article: FrameArticle?

    var body: some View {
        Group {
            if Theme.journal, let a = article, a.worthShowing {
                NavigationLink(value: FrameLink(title: title)) { label(a) }
                    .buttonStyle(.plain)
                    .accessibilityHint("Opens Beyond the Frame")
            }
        }
        .task(id: title.id) {
            guard Theme.journal, title.isImdb else { article = nil; return }
            article = await frameArticle(title.id)
        }
    }

    private func label(_ a: FrameArticle) -> some View {
        let n = a.stories.count
        let after = frameWatched(app, title) && (a.ending != nil || !a.interpretations.isEmpty)
        return VStack(alignment: .leading, spacing: 0) {
            Rectangle().fill(Theme.divider).frame(height: 0.5)
            JournalKicker("Beyond the Frame").padding(.top, 14)
            Text("Every film has another story.").font(Theme.display(22)).foregroundStyle(Theme.text).padding(.top, 4)
            HStack(spacing: 6) {
                Text(after ? "Now you've seen it: After the Credits" : "\(n) \(n == 1 ? "story" : "stories"), facts and more")
                Text("→")
            }
            .font(Theme.ui(14, .medium)).foregroundStyle(GlowInkStyle.brassInk).padding(.vertical, 6)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
        .padding(.top, 24)
    }
}

/// Phase 1 "Before You Watch" card on a Journal title page (spoiler-free; hidden when empty). Films not yet watched.
struct BeforeYouWatchCard: View {
    let title: Title
    @EnvironmentObject var app: AppModel
    @State private var runtime: String?
    @State private var frame: FrameArticle?
    @State private var tmdb: TmdbFrame?
    @State private var collection: TitleCollection?
    @State private var signature: DirectorSignature?
    @State private var ratings: [ExternalRating] = []

    private var card: BeforeYouWatch? {
        guard Theme.journal, title.isImdb, title.type == .movie, !frameWatched(app, title) else { return nil }
        let b = BeforeYouWatch.build(title: title, runtime: runtime, certification: tmdb?.rating, keywords: tmdb?.keywords ?? [],
                                     originalLanguage: tmdb?.originalLanguage, collection: collection, selfTmdbId: tmdb?.tmdbId,
                                     ratings: ratings, frame: frame, signature: signature)
        return b.worthShowing ? b : nil
    }

    var body: some View {
        Group {
            if let b = card { BeforeYouWatchBody(b: b) }
        }
        .task(id: title.id) { await load() }
    }

    private func load() async {
        guard Theme.journal, title.isImdb, title.type == .movie, !frameWatched(app, title) else { return }
        let t = title
        async let a: Void = loadRuntime(t)
        async let b: Void = loadFrame(t)
        async let c: Void = loadTmdb(t)
        async let d: Void = loadScores(t)
        _ = await (a, b, c, d)
    }

    // The title page has just asked Cinemeta for the same details, so this is usually answered from the HTTP cache.
    private func loadRuntime(_ t: Title) async {
        guard let d = try? await Cinemeta.details(t.type, t.id) else { return }
        runtime = d.runtime
    }

    private func loadFrame(_ t: Title) async {
        frame = await frameArticle(t.id)
    }

    private func loadTmdb(_ t: Title) async {
        guard app.tmdbConnected else { return }
        guard let f = try? await app.tmdb.frame(imdb: t.id, type: t.type) else { return }
        tmdb = f
        if let cid = f.collectionId { collection = try? await app.tmdb.frameCollection(cid) }
        if let d = f.directors.first { signature = try? await app.tmdb.directorSignature(personId: d.id, name: d.name, full: false) }
    }

    private func loadScores(_ t: Title) async {
        guard app.mdbListConnected, let r = try? await app.mdbList.ratings(t.type, t.id) else { return }
        ratings = r
    }
}

/// The card itself: facts only, each line left out when it has no real value.
struct BeforeYouWatchBody: View {
    let b: BeforeYouWatch

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Rectangle().fill(Theme.divider).frame(height: 0.5)
            JournalKicker("Before you watch").padding(.top, 14)
            Text("Spoiler-free. Facts only.").font(Theme.display(22)).foregroundStyle(Theme.text).padding(.top, 4).padding(.bottom, 6)
            if let m = b.runtimeMinutes {
                line("Running time", (m >= 60 ? "\(m / 60) h \(m % 60) min" : "\(m) min") + (b.endsAround.map { " · over around \($0) if you start now" } ?? ""))
            }
            if let c = b.certification { line("Certificate", c + (b.advice.map { " · \($0)" } ?? "")) }
            if !b.mood.isEmpty {
                row("Mood") { Text(b.mood.joined(separator: "  ·  ")).font(Theme.display(17)).italic().foregroundStyle(Theme.text) }
            }
            if let r = b.ratings { line("Ratings", r) }
            if let c = b.collection { series(c) }
            if let x = b.basedOn { line("Based on", x) }
            if let x = b.subject { line("About", x.prefix(1).uppercased() + x.dropFirst()) }
            if let x = b.language { line("Original language", x) }
            if let x = b.style { line("Director", x) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.top, 24)
    }

    private func series(_ c: String) -> some View {
        row("Series") {
            VStack(alignment: .leading, spacing: 0) {
                Text(c).font(Theme.ui(14)).foregroundStyle(Theme.text)
                if let first = b.startWith {
                    TitleLink(title: first) {
                        HStack(spacing: 6) { Text("It begins with \(first.name)"); Text("→") }
                            .font(Theme.ui(14, .medium)).foregroundStyle(GlowInkStyle.brassInk).padding(.vertical, 6)
                    }
                }
            }
        }
    }

    private func line(_ label: String, _ value: String) -> some View {
        row(label) { Text(value).font(Theme.ui(14)).foregroundStyle(Theme.text) }
    }

    private func row<V: View>(_ label: String, @ViewBuilder _ value: () -> V) -> some View {
        HStack(alignment: .top, spacing: 0) {
            Text(label.uppercased()).font(Theme.ui(9, .semibold)).tracking(1).foregroundStyle(GlowInkStyle.quiet)
                .frame(width: 104, alignment: .leading).padding(.top, 3)
            value().fixedSize(horizontal: false, vertical: true).frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.top, 10)
    }
}
