import SwiftUI

/*
 * Beyond the Frame on Apple TV (Cinema Journal only): a film's other story as a magazine feature for the sofa. The same
 * material and chapters as the phone page (Core: FrameStore, FramePlan), laid out for the Siri Remote: "In this issue"
 * jumps to a chapter, each story's opening line shows large and Full story opens a full-screen reader, the figures,
 * Director's Signature, the timeline, and After the Credits (locked until watched, then a warning, then REVEAL).
 * People, films, studios, keywords and the year's biggest earners open TV pages. Outside links (Wikipedia, YouTube,
 * Spotify, Apple Music, MusicBrainz, Open Library, maps) are left out on TV; their credit lines stay.
 * Looked up only when a Journal title page or this page opens for an IMDb title; cached as on phones.
 * Android TV: the TV parts of feature/frame/BeyondTheFrame.kt.
 */

/// Opens Beyond the Frame on TV.
struct TVFrameLink: Hashable { let title: Title }

/// Opens a TMDB list from Beyond the Frame: a studio's films, a keyword's films, or a year's biggest earners.
struct TVFrameListLink: Hashable {
    enum Kind: Hashable {
        case company(Int, String, TitleType)
        case keyword(Int, String, TitleType)
        case earners(Int)
    }
    let kind: Kind

    var title: String {
        switch kind {
        case .company(_, let n, _): return "From \(n)"
        case .keyword(_, let n, _): return "“\(n)”"
        case .earners(let y): return "Biggest earners of \(String(y))"
        }
    }
    var type: TitleType {
        switch kind {
        case .company(_, _, let t), .keyword(_, _, let t): return t
        case .earners: return .movie
        }
    }
    /// The same TMDB discover query as the phone's list.
    var params: [String: String] {
        var p = ["include_adult": "false", "page": "1", "sort_by": "popularity.desc"]
        switch kind {
        case .company(let id, _, _): p["with_companies"] = String(id)
        case .keyword(let id, _, _): p["with_keywords"] = String(id)
        case .earners(let y): p["sort_by"] = "revenue.desc"; p["primary_release_year"] = String(y)
        }
        return p
    }
}

/// Finished, or 90% played (After the Credits may open; Before You Watch is no longer shown).
@MainActor func tvFrameWatched(_ app: AppModel, _ title: Title) -> Bool {
    guard let p = app.library.progress[title.id] else { return false }
    return p.finished || p.fraction >= 0.9
}

/// What Beyond the Frame and the Journal title page load: the same requests as the phone's (cached there too).
@MainActor
final class TVFrameModel: ObservableObject {
    @Published var loading = true
    @Published var article: FrameArticle?
    @Published var error: String?
    @Published var tmdb: TmdbFrame?
    @Published var signature: DirectorSignature?
    @Published var composer: Person?
    @Published var links: [FrameNextLink] = []
    @Published var ratings: [ExternalRating] = []
    @Published var collection: TitleCollection?
    private var loadedFor: String?

    /// `full`: the whole page (Director's Signature in full, the composer and "where to go next"); otherwise only what
    /// the title page's Before You Watch and Beyond the Frame entry need.
    func load(_ t: Title, app: AppModel, full: Bool, force: Bool = false) async {
        let key = "\(t.id)|\(full)"
        guard force || loadedFor != key else { return }
        loadedFor = key
        loading = true
        error = nil
        async let w: Void = loadArticle(t)
        async let m: Void = loadTmdb(t, app: app, full: full)
        async let s: Void = loadScores(t, app: app)
        _ = await (w, m, s)
        if full { await resolveComposer(app) }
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

    private func loadTmdb(_ t: Title, app: AppModel, full: Bool) async {
        guard app.tmdbConnected, t.isImdb else { return }
        guard let f = try? await app.tmdb.frame(imdb: t.id, type: t.type) else { return }
        tmdb = f
        if let cid = f.collectionId { collection = try? await app.tmdb.frameCollection(cid) }
        if t.type == .movie, let d = f.directors.first {
            signature = try? await app.tmdb.directorSignature(personId: d.id, name: d.name, full: full)
        }
        if full { links = await nextLinks(t, frame: f, app: app) }
    }

    private func loadScores(_ t: Title, app: AppModel) async {
        guard app.mdbListConnected, t.isImdb, let r = try? await app.mdbList.ratings(t.type, t.id) else { return }
        ratings = r
    }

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

    var stills: [String] { tmdb?.backdrops ?? [] }
}

/// The Beyond the Frame page on TV.
struct TVFrameView: View {
    let link: TVFrameLink
    @EnvironmentObject var app: AppModel
    @StateObject private var model = TVFrameModel()
    @State private var reading: TVJReading?
    @State private var revealed = false

    private var title: Title { link.title }
    private var stills: [String] {
        let b = model.stills
        return b.isEmpty ? [title.background].compactMap { $0 } : b
    }

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView(.vertical) {
                LazyVStack(alignment: .leading, spacing: 0) {
                    hero
                    content(proxy)
                }
                .padding(.bottom, 200)
            }
            .scrollClipDisabled()
        }
        .background(Theme.background.ignoresSafeArea())
        .task(id: title.id) { await model.load(title, app: app, full: true) }
        .fullScreenCover(item: $reading) { r in TVJReader(kicker: r.kicker, title: r.title, text: r.text, credit: r.credit) }
    }

    private var hero: some View {
        ZStack(alignment: .bottomLeading) {
            Artwork(url: stills.first ?? title.poster, fallback: "", requestWidth: ImageUrls.backdrop, maxPixels: 1920)
                .frame(maxWidth: .infinity).frame(height: 620)
                .clipped()
                .overlay(LinearGradient(colors: [.clear, Theme.background.opacity(0.7), Theme.background], startPoint: .center, endPoint: .bottom))
                .overlay(LinearGradient(colors: [Theme.background.opacity(0.8), .clear], startPoint: .leading, endPoint: .center))
            VStack(alignment: .leading, spacing: 10) {
                TVJKicker("Beyond the Frame")
                Text(title.name).font(Theme.display(84)).foregroundStyle(Theme.text).lineLimit(2).minimumScaleFactor(0.7)
                Text("Every film has another story.").font(Theme.display(34)).italic().foregroundStyle(Theme.secondary)
            }
            .padding(.horizontal, TVJ.edge).padding(.bottom, 30)
        }
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private func content(_ proxy: ScrollViewProxy) -> some View {
        if model.loading && model.article == nil {
            ProgressView().frame(maxWidth: .infinity).padding(.top, 60)
        } else if model.article == nil, let e = model.error {
            VStack(alignment: .leading, spacing: 20) {
                Text(e).font(Theme.ui(26)).foregroundStyle(Theme.secondary)
                Button("TRY AGAIN") { Task { await model.load(title, app: app, full: true, force: true) } }
                    .buttonStyle(TVJButtonStyle(kind: .plain))
            }
            .padding(.horizontal, TVJ.edge).padding(.top, 30)
        } else if let a = model.article, a.worthShowing {
            let items = TVFramePage.items(plan(a))
            ForEach(items) { item in
                block(item, a, items: items, proxy: proxy)
                    .id(item.id)
            }
        } else {
            Text("There isn't enough reliable material about this film yet. Beyond the Frame only shows what its Wikipedia article, Wikidata and TMDB really say.")
                .font(Theme.ui(26)).foregroundStyle(Theme.secondary)
                .frame(maxWidth: 1300, alignment: .leading)
                .tvjReadingStop()
                .padding(.horizontal, TVJ.edge - 22).padding(.top, 30)
        }
    }

    private func plan(_ a: FrameArticle) -> [FramePlanItem] {
        FramePlan.build(FramePlan.Input(article: a, tmdb: model.tmdb, stills: stills, signature: model.signature, composer: model.composer,
                                        ratings: model.ratings, collection: model.collection, links: model.links, name: title.name,
                                        year: model.tmdb?.year ?? title.year.flatMap { Int($0.prefix(4)) }))
    }

    private func read(_ s: FrameStory) {
        reading = TVJReading(kicker: s.category.title, title: s.heading, text: s.text, credit: "From the Wikipedia article (CC BY-SA 4.0)")
    }

    @ViewBuilder private func block(_ item: FramePlanItem, _ a: FrameArticle, items: [FramePlanItem], proxy: ScrollViewProxy) -> some View {
        let n = item.chapter
        switch item.block {
        case .contents:
            TVFrameContents(items: items) { id in withAnimation(.easeOut(duration: 0.35)) { proxy.scrollTo(id, anchor: .top) } }
        case .lead(let s):
            TVFrameStory(story: s, chapter: n, large: true) { read(s) }
        case .still(let img):
            TVFrameStill(img: img, caption: "From \(title.name) · TMDB")
        case .money(let budget, let gross, let year):
            TVFrameMoney(budget: budget, gross: gross, year: year, isMovie: title.type == .movie, chapter: n)
        case .people(let s, let crew):
            TVFramePeople(story: s, crew: crew, chapter: n) { if let s { read(s) } }
        case .signature(let sig):
            TVFrameSignature(sig: sig, currentTmdbId: model.tmdb?.tmdbId, chapter: n)
        case .sound(let s, let composer, let album, _):
            TVFrameSound(story: s, composer: composer, album: album, chapter: n) { if let s { read(s) } }
        case .book(let w):
            TVFrameBook(work: w, chapter: n)
        case .world(let s, let places):
            TVFrameWorld(story: s, places: places, chapter: n) { if let s { read(s) } }
        case .timeline(let points):
            TVFrameTimeline(points: points, chapter: n)
        case .story(let s, _):
            TVFrameStory(story: s, chapter: n, large: false) { read(s) }
        case .making:
            EmptyView()   // YouTube clips: no browser or YouTube player on TV.
        case .moment(let img, let q):
            TVFrameMoment(img: img, quote: q)
        case .quote(let q):
            TVFrameQuote(text: q.text, credit: "Quoted in Wikipedia · “\(q.heading)”")
        case .verdict(let r):
            TVFrameVerdict(ratings: r, chapter: n)
        case .review(let r):
            TVFrameQuote(text: FrameParsing.hook(r.text), credit: "\(r.author), reviewing on TMDB")
        case .honours(let awards, let nominations):
            TVFrameHonours(awards: awards, nominations: nominations, chapter: n)
        case .after(let af):
            TVFrameAfter(after: af, watched: tvFrameWatched(app, title), revealed: $revealed, chapter: n) { read($0) }
        case .collection(let col):
            TVFramePosters(kicker: "The collection", title: col.name, titles: col.parts, lines: [:])
        case .companies(let list):
            TVFrameCompanies(list: list, type: title.type, chapter: n)
        case .keywords(let list):
            TVFrameKeywords(list: list, type: title.type, chapter: n)
        case .links(let list):
            TVFramePosters(kicker: TVFramePage.head(n, "If you loved this"), title: "Where to go next", titles: list.map(\.title),
                           lines: Dictionary(list.map { ($0.title.id, $0.reason) }, uniquingKeysWith: { a, _ in a }))
        case .credit:
            VStack(alignment: .leading, spacing: 0) {
                TVFrameRabbit(title: title)
                TVFrameCredit(article: a, tmdb: model.tmdb != nil)
            }
        }
    }
}

/// The page's chapters renumbered for TV (the blocks TV leaves out take no number), and the head's words.
enum TVFramePage {
    static func items(_ plan: [FramePlanItem]) -> [FramePlanItem] {
        var n = 0
        return plan.compactMap { item in
            if case .making = item.block { return nil }
            var i = item
            if i.chapter != nil { n += 1; i.chapter = n }
            return i
        }
    }

    static func head(_ chapter: Int?, _ kicker: String) -> String {
        guard let c = chapter else { return kicker }
        return String(format: "%02d", c) + "  ·  " + kicker
    }

    /// A chapter's name for "In this issue".
    static func name(_ item: FramePlanItem) -> String? {
        guard item.chapter != nil else { return nil }
        switch item.block {
        case .lead(let s), .story(let s, _): return s.category.title
        case .money: return "The money"
        case .people: return "The people behind it"
        case .signature: return "Director's signature"
        case .sound: return "Sound & vision"
        case .book: return "The book"
        case .world: return "The world of the film"
        case .timeline: return "The timeline"
        case .verdict: return "The verdict"
        case .honours: return "Honours"
        case .after: return "After the credits"
        case .companies: return "The studios"
        case .keywords: return "In the same vein"
        case .links: return "Where to go next"
        default: return nil
        }
    }
}

/// A chapter's head: a rule, the number and kicker in brass small capitals, the heading in the display face.
private struct TVFrameHead: View {
    let kicker: String
    let title: String
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Rectangle().fill(Theme.divider).frame(height: 1).padding(.bottom, 12)
            TVJKicker(TVFramePage.head(chapter, kicker))
            Text(title).font(Theme.display(52)).foregroundStyle(Theme.text).lineLimit(2)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, TVJ.edge)
        .padding(.top, 70)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }
}

/// "In this issue": each chapter, numbered; OK jumps to it.
private struct TVFrameContents: View {
    let items: [FramePlanItem]
    let jump: (String) -> Void
    var body: some View {
        let chapters = items.compactMap { i in TVFramePage.name(i).map { (i.id, i.chapter ?? 0, $0) } }
        VStack(alignment: .leading, spacing: 10) {
            TVJKicker("In this issue").padding(.horizontal, TVJ.edge)
            ScrollView(.horizontal) {
                HStack(spacing: 16) {
                    ForEach(chapters, id: \.0) { c in
                        Button { jump(c.0) } label: {
                            HStack(alignment: .firstTextBaseline, spacing: 12) {
                                Text(String(format: "%02d", c.1)).font(Theme.display(30)).foregroundStyle(Theme.gold)
                                Text(c.2).font(Theme.ui(24, .medium)).foregroundStyle(Theme.text)
                            }
                            .padding(.horizontal, 18).padding(.vertical, 12)
                        }
                        .buttonStyle(TVJBlockStyle())
                    }
                }
                .padding(.horizontal, TVJ.edge - 18).padding(.vertical, 10)
            }
            .scrollClipDisabled()
        }
        .padding(.top, 30)
        .focusSection()
    }
}

/// A story: its opening line large, the next lines, and Full story (the whole passage in the reader).
private struct TVFrameStory: View {
    let story: FrameStory
    let chapter: Int?
    var large = false
    let read: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: story.category.kicker, title: story.category.title, chapter: chapter)
            TVFrameStoryBody(story: story, large: large, read: read)
        }
        .focusSection()
    }
}

/// The opening line, a few lines more and Full story; the whole entry takes focus and opens the reader.
private struct TVFrameStoryBody: View {
    let story: FrameStory
    var large = false
    let read: () -> Void
    var body: some View {
        Button(action: read) {
            VStack(alignment: .leading, spacing: 14) {
                Text(story.hook).font(Theme.display(large ? 44 : 36)).foregroundStyle(Theme.text).lineSpacing(4)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.leading, 20)
                    .overlay(alignment: .leading) { Rectangle().fill(Theme.gold).frame(width: 3) }
                if story.hasMore {
                    let rest = story.text.hasPrefix(story.hook) ? String(story.text.dropFirst(story.hook.count)).trimmingCharacters(in: .whitespacesAndNewlines) : ""
                    if !rest.isEmpty {
                        Text(rest).font(Theme.ui(26)).foregroundStyle(Theme.text.opacity(0.85)).lineLimit(4)
                    }
                    TVJKicker("Full story  →")
                }
            }
            .frame(maxWidth: 1400, alignment: .leading)
            .padding(18)
        }
        .buttonStyle(TVJBlockStyle())
        .padding(.horizontal, TVJ.edge - 18).padding(.top, 20)
    }
}

private struct TVFrameStill: View {
    let img: String
    let caption: String
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Artwork(url: img, fallback: "", requestWidth: ImageUrls.backdrop, maxPixels: 1920)
                .frame(width: 1700, height: 720)
                .clipShape(RoundedRectangle(cornerRadius: 3))
            Text(caption).font(Theme.ui(18)).foregroundStyle(Theme.secondary)
        }
        .tvjReadingStop()
        .padding(.horizontal, TVJ.edge - 22).padding(.top, 70)
    }
}

/// The money, as big numerals; a film's year opens that year's biggest earners.
private struct TVFrameMoney: View {
    let budget: FrameFigure?
    let gross: FrameFigure?
    let year: Int?
    let isMovie: Bool
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: "By the numbers", title: "The money", chapter: chapter)
            HStack(alignment: .top, spacing: 80) {
                if let b = budget { figure("Budget", b) }
                if let g = gross { figure(isMovie ? "Box office" : "Earned", g) }
            }
            .padding(.horizontal, TVJ.edge - 22).padding(.top, 24)
            if isMovie, let y = year {
                NavigationLink(value: TVFrameListLink(kind: .earners(y))) { Text("THE BIGGEST EARNERS OF \(String(y))  →") }
                    .buttonStyle(TVJButtonStyle(kind: .link))
                    .padding(.horizontal, TVJ.edge - 30).padding(.top, 14)
            }
        }
        .focusSection()
    }

    private func figure(_ label: String, _ f: FrameFigure) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            TVJKicker(label, color: Theme.secondary)
            Text(f.money.label).font(Theme.display(96)).foregroundStyle(Theme.text)
            Text("Source: \(f.source)").font(Theme.ui(18)).foregroundStyle(Theme.secondary)
        }
        .tvjReadingStop()
    }
}

/// A person's face card that opens their page (when TMDB knows them).
private struct TVFrameFace: View {
    let person: Person
    var body: some View {
        if person.id > 0 {
            NavigationLink(value: person) { face }.buttonStyle(.card)
        } else {
            face
        }
    }
    private var face: some View {
        VStack(alignment: .leading, spacing: 6) {
            Artwork(url: person.photo, fallback: ImageUrls.initials(person.name), alignment: .top, requestWidth: 300, maxPixels: 500)
                .frame(width: 200, height: 260)
            Text(person.name).font(Theme.ui(22, .semibold)).foregroundStyle(Theme.text).lineLimit(1).padding(.horizontal, 8)
            if let r = person.role { Text(r).font(Theme.ui(18)).foregroundStyle(Theme.secondary).lineLimit(1).padding(.horizontal, 8).padding(.bottom, 8) }
        }
        .frame(width: 200, alignment: .leading)
    }
}

private struct TVFramePeople: View {
    let story: FrameStory?
    let crew: [Person]
    let chapter: Int?
    let read: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: "Casting and crew", title: "The people behind it", chapter: chapter)
            if let s = story { TVFrameStoryBody(story: s, read: read) }
            if !crew.isEmpty {
                ScrollView(.horizontal) {
                    LazyHStack(alignment: .top, spacing: 36) {
                        ForEach(Array(crew.prefix(14).enumerated()), id: \.offset) { _, p in TVFrameFace(person: p) }
                    }
                    .padding(.horizontal, TVJ.edge).padding(.vertical, 24)
                }
                .scrollClipDisabled()
            }
        }
        .focusSection()
    }
}

/// Director's Signature: the numbers of their career, their films (each opens), and who keeps working with them.
private struct TVFrameSignature: View {
    let sig: DirectorSignature
    let currentTmdbId: Int?
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: "Director's signature", title: sig.name, chapter: chapter)
            HStack(alignment: .top, spacing: 70) {
                numeral("\(sig.films.count)", "Films as director")
                if let f = sig.firstYear, let l = sig.lastYear { numeral(f == l ? String(f) : "\(f)–\(l)", "Years") }
                if let r = sig.averageRating { numeral(String(format: "%.1f", r), "Average on TMDB") }
            }
            .padding(.horizontal, TVJ.edge - 22).padding(.top, 24)
            if let line = sig.styleLine(currentTmdbId) {
                Text(line).font(Theme.display(30)).italic().foregroundStyle(Theme.secondary)
                    .tvjReadingStop().padding(.horizontal, TVJ.edge - 22).padding(.top, 18)
            }
            ScrollView(.horizontal) {
                LazyHStack(alignment: .top, spacing: 36) {
                    ForEach(sig.films) { t in TVJPoster(title: t, width: 200, line: t.year.map { String($0.prefix(4)) }) }
                }
                .padding(.horizontal, TVJ.edge).padding(.vertical, 24)
            }
            .scrollClipDisabled()
            if !sig.collaborators.isEmpty {
                TVJKicker("Who keeps coming back", color: Theme.secondary).padding(.horizontal, TVJ.edge).padding(.top, 10)
                ScrollView(.horizontal) {
                    LazyHStack(alignment: .top, spacing: 36) {
                        ForEach(sig.collaborators.prefix(10)) { c in
                            TVFrameFace(person: Person(id: c.id, name: c.name, role: "\(c.role) · \(c.films) films", photo: c.photo))
                        }
                    }
                    .padding(.horizontal, TVJ.edge).padding(.vertical, 24)
                }
                .scrollClipDisabled()
            }
            Text("Counted from TMDB credits").font(Theme.ui(18)).foregroundStyle(Theme.secondary).padding(.horizontal, TVJ.edge)
        }
        .focusSection()
    }

    private func numeral(_ value: String, _ label: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(value).font(Theme.display(84)).foregroundStyle(Theme.text)
            TVJKicker(label, color: Theme.secondary, size: 17)
        }
        .tvjReadingStop()
    }
}

private struct TVFrameSound: View {
    let story: FrameStory?
    let composer: Person?
    let album: FrameAlbum?
    let chapter: Int?
    let read: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: "Music, pictures, effects", title: "Sound & vision", chapter: chapter)
            if let s = story { TVFrameStoryBody(story: s, read: read) }
            HStack(alignment: .top, spacing: 50) {
                if let c = composer {
                    TVFrameFace(person: Person(id: c.id, name: c.name, role: "Music", photo: c.photo))
                }
                if let a = album {
                    HStack(alignment: .top, spacing: 24) {
                        if let cover = a.cover {
                            Artwork(url: cover, fallback: a.name, requestWidth: 250, maxPixels: 400)
                                .frame(width: 220, height: 220).clipShape(RoundedRectangle(cornerRadius: 3))
                        }
                        VStack(alignment: .leading, spacing: 6) {
                            TVJKicker("The soundtrack album", color: Theme.secondary)
                            Text(a.name).font(Theme.display(36)).foregroundStyle(Theme.text).lineLimit(2)
                            if let y = a.year { Text(String(y)).font(Theme.ui(22)).foregroundStyle(Theme.secondary) }
                        }
                    }
                    .tvjReadingStop()
                }
            }
            .padding(.horizontal, TVJ.edge - 22).padding(.top, 24)
        }
        .focusSection()
    }
}

/// The source work: its cover, name, author (their page when TMDB knows them) and year.
private struct TVFrameBook: View {
    let work: FrameWork
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: "Where it began", title: "The book", chapter: chapter)
            HStack(alignment: .top, spacing: 40) {
                if let c = work.cover ?? work.image {
                    Artwork(url: c, fallback: work.name, requestWidth: 300, maxPixels: 500)
                        .frame(width: 220, height: 330).clipShape(RoundedRectangle(cornerRadius: 3))
                }
                VStack(alignment: .leading, spacing: 10) {
                    Text(work.name).font(Theme.display(48)).foregroundStyle(Theme.text).lineLimit(3)
                    if !work.authors.isEmpty {
                        Text("by " + work.authors.map(\.name).joined(separator: ", ")).font(Theme.display(30)).italic().foregroundStyle(Theme.secondary)
                    }
                    if let y = work.year { Text("Published \(String(y))").font(Theme.ui(22)).foregroundStyle(Theme.secondary) }
                }
            }
            .tvjReadingStop()
            .padding(.horizontal, TVJ.edge - 22).padding(.top, 24)
            let people = work.authors.filter { $0.tmdbId != nil }
            if !people.isEmpty {
                HStack(spacing: 36) {
                    ForEach(people, id: \.name) { a in
                        TVFrameFace(person: Person(id: a.tmdbId ?? 0, name: a.name, role: "Author", photo: a.image))
                    }
                }
                .padding(.horizontal, TVJ.edge).padding(.top, 24)
            }
        }
        .focusSection()
    }
}

private struct TVFrameWorld: View {
    let story: FrameStory?
    let places: [FramePlace]
    let chapter: Int?
    let read: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: "Places and design", title: "The world of the film", chapter: chapter)
            if let s = story { TVFrameStoryBody(story: s, read: read) }
            if !places.isEmpty {
                ScrollView(.horizontal) {
                    LazyHStack(alignment: .top, spacing: 30) {
                        ForEach(Array(places.prefix(10).enumerated()), id: \.offset) { _, p in place(p) }
                    }
                    .padding(.horizontal, TVJ.edge - 22).padding(.vertical, 20)
                }
                .scrollClipDisabled()
                Text("Places: Wikidata · Photos: Wikimedia Commons, under each file's own licence")
                    .font(Theme.ui(18)).foregroundStyle(Theme.secondary).padding(.horizontal, TVJ.edge)
            }
        }
        .focusSection()
    }

    private func place(_ p: FramePlace) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if p.image != nil {
                Artwork(url: p.image, fallback: p.name, requestWidth: 500, maxPixels: 700)
                    .frame(width: 420, height: 280).clipShape(RoundedRectangle(cornerRadius: 3))
            }
            Text((p.flag.map { "\($0)  " } ?? "") + p.name).font(Theme.display(30)).foregroundStyle(Theme.text).lineLimit(2)
            if let c = p.country { Text(c).font(Theme.ui(20)).foregroundStyle(Theme.secondary) }
        }
        .frame(width: 420, alignment: .leading)
        .tvjReadingStop()
    }
}

/// The film's life in dated points; each is a reading stop.
private struct TVFrameTimeline: View {
    let points: [Milestone]
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: "From page to premiere", title: "The timeline", chapter: chapter)
            VStack(alignment: .leading, spacing: 4) {
                ForEach(points) { m in
                    HStack(alignment: .firstTextBaseline, spacing: 30) {
                        Text(m.dateText).font(Theme.display(30)).foregroundStyle(Theme.gold).frame(width: 300, alignment: .leading)
                        Text(m.label).font(Theme.ui(26)).foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
                        Spacer(minLength: 0)
                    }
                    .padding(.vertical, 12)
                    .tvjReadingStop()
                }
            }
            .frame(maxWidth: 1500, alignment: .leading)
            .padding(.horizontal, TVJ.edge - 22).padding(.top, 20)
            Text("Dates: Wikidata and TMDB").font(Theme.ui(18)).foregroundStyle(Theme.secondary).padding(.horizontal, TVJ.edge).padding(.top, 10)
        }
        .focusSection()
    }
}

private struct TVFrameMoment: View {
    let img: String
    let quote: FrameStory
    var body: some View {
        ZStack(alignment: .bottomLeading) {
            Artwork(url: img, fallback: "", requestWidth: ImageUrls.backdrop, maxPixels: 1920)
                .frame(width: 1700, height: 760)
                .overlay(LinearGradient(colors: [.clear, .black.opacity(0.8)], startPoint: .center, endPoint: .bottom))
                .clipShape(RoundedRectangle(cornerRadius: 3))
            VStack(alignment: .leading, spacing: 10) {
                Text("“\(FrameParsing.hook(quote.text))”").font(Theme.display(44)).foregroundStyle(.white).lineLimit(4)
                Text("Quoted in Wikipedia · “\(quote.heading)”").font(Theme.ui(18)).foregroundStyle(.white.opacity(0.8))
            }
            .padding(40)
            .frame(maxWidth: 1400, alignment: .leading)
        }
        .tvjReadingStop()
        .padding(.horizontal, TVJ.edge - 22).padding(.top, 70)
    }
}

private struct TVFrameQuote: View {
    let text: String
    let credit: String
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("“\(text)”").font(Theme.display(42)).foregroundStyle(Theme.text).lineSpacing(4).fixedSize(horizontal: false, vertical: true)
            Text(credit).font(Theme.ui(20)).foregroundStyle(Theme.secondary)
        }
        .frame(maxWidth: 1400, alignment: .leading)
        .tvjReadingStop()
        .padding(.horizontal, TVJ.edge - 22).padding(.top, 70)
    }
}

private struct TVFrameVerdict: View {
    let ratings: [ExternalRating]
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: "What they said", title: "The verdict", chapter: chapter)
            HStack(alignment: .top, spacing: 60) {
                ForEach(Array(ratings.prefix(6).enumerated()), id: \.offset) { _, r in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(r.display).font(Theme.display(70)).foregroundStyle(Theme.text)
                        TVJKicker(r.source.label, color: Theme.secondary, size: 17)
                    }
                    .tvjReadingStop()
                }
            }
            .padding(.horizontal, TVJ.edge - 22).padding(.top, 24)
            Text("Scores: MDBList").font(Theme.ui(18)).foregroundStyle(Theme.secondary).padding(.horizontal, TVJ.edge).padding(.top, 10)
        }
        .focusSection()
    }
}

private struct TVFrameHonours: View {
    let awards: [FrameAward]
    let nominations: Int
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: "Awards won", title: "Honours", chapter: chapter)
            VStack(alignment: .leading, spacing: 4) {
                ForEach(Array(awards.prefix(12).enumerated()), id: \.offset) { _, a in
                    HStack(alignment: .firstTextBaseline, spacing: 30) {
                        Text(a.year.map(String.init) ?? "").font(Theme.display(30)).foregroundStyle(Theme.gold).frame(width: 120, alignment: .leading)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(a.name).font(Theme.ui(26)).foregroundStyle(Theme.text)
                            if let c = a.ceremony { Text(c).font(Theme.ui(20)).foregroundStyle(Theme.secondary) }
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(.vertical, 10)
                    .tvjReadingStop()
                }
            }
            .frame(maxWidth: 1500, alignment: .leading)
            .padding(.horizontal, TVJ.edge - 22).padding(.top, 20)
            if nominations > 0 {
                Text("And \(nominations) more nomination\(nominations == 1 ? "" : "s") · Wikidata").font(Theme.ui(20)).foregroundStyle(Theme.secondary)
                    .padding(.horizontal, TVJ.edge).padding(.top, 10)
            }
        }
        .focusSection()
    }
}

/// After the Credits: locked until you've watched the film; then a spoiler warning, and REVEAL opens it.
private struct TVFrameAfter: View {
    let after: AfterCredits
    let watched: Bool
    @Binding var revealed: Bool
    let chapter: Int?
    let read: (FrameStory) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: "Spoilers", title: "After the credits", chapter: chapter)
            if !watched {
                Text("This chapter opens once you've watched the film: how it ends, readings of it, what came next.")
                    .font(Theme.display(30)).italic().foregroundStyle(Theme.secondary)
                    .frame(maxWidth: 1300, alignment: .leading)
                    .tvjReadingStop()
                    .padding(.horizontal, TVJ.edge - 22).padding(.top, 24)
            } else if !revealed {
                VStack(alignment: .leading, spacing: 18) {
                    Text("Spoilers ahead. \(after.teaser)").font(Theme.display(32)).foregroundStyle(Theme.text)
                    Button { revealed = true } label: { Text("REVEAL") }
                        .buttonStyle(TVJButtonStyle(kind: .filled))
                }
                .padding(.horizontal, TVJ.edge).padding(.top, 24)
            } else {
                if let e = after.ending { TVFrameStoryBody(story: e, read: { read(e) }) }
                ForEach(Array(after.interpretations.enumerated()), id: \.offset) { _, s in
                    TVFrameStoryBody(story: s, read: { read(s) })
                }
                if let s = after.sequel { TVFrameStoryBody(story: s, read: { read(s) }) }
                let next = (after.follows.map { "Follows \($0.name)" + ($0.year.map { " (\($0))" } ?? "") }
                            + after.followedBy.map { "Followed by \($0.name)" + ($0.year.map { " (\($0))" } ?? "") })
                ForEach(next, id: \.self) { line in
                    Text(line).font(Theme.ui(26)).foregroundStyle(Theme.text).tvjReadingStop()
                        .padding(.horizontal, TVJ.edge - 22).padding(.top, 12)
                }
            }
        }
        .focusSection()
    }
}

/// A row of posters (the collection, where to go next) with an optional line under each.
private struct TVFramePosters: View {
    let kicker: String
    let title: String
    let titles: [Title]
    let lines: [String: String]
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Rectangle().fill(Theme.divider).frame(height: 1).padding(.horizontal, TVJ.edge).padding(.top, 70).padding(.bottom, 12)
            TVJKicker(kicker).padding(.horizontal, TVJ.edge)
            Text(title).font(Theme.display(52)).foregroundStyle(Theme.text).lineLimit(2).padding(.horizontal, TVJ.edge).padding(.top, 8)
            ScrollView(.horizontal) {
                LazyHStack(alignment: .top, spacing: 36) {
                    ForEach(titles) { t in TVJPoster(title: t, width: 200, line: lines[t.id]) }
                }
                .padding(.horizontal, TVJ.edge).padding(.vertical, 24)
            }
            .scrollClipDisabled()
        }
        .focusSection()
    }
}

private struct TVFrameCompanies: View {
    let list: [TmdbCompany]
    let type: TitleType
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: "Made by", title: "The studios", chapter: chapter)
            ScrollView(.horizontal) {
                HStack(spacing: 24) {
                    ForEach(list.prefix(8)) { co in
                        NavigationLink(value: TVFrameListLink(kind: .company(co.id, co.name, type))) { tile(co) }
                            .buttonStyle(.card)
                    }
                }
                .padding(.horizontal, TVJ.edge).padding(.vertical, 24)
            }
            .scrollClipDisabled()
            Text("Select a studio for its other films · TMDB").font(Theme.ui(18)).foregroundStyle(Theme.secondary).padding(.horizontal, TVJ.edge)
        }
        .focusSection()
    }

    private func tile(_ co: TmdbCompany) -> some View {
        ZStack {
            Color(hex: 0xF4F1EA)
            if co.logo != nil {
                Artwork(url: co.logo, fallback: "", contentMode: .fit, requestWidth: 300).padding(20)
            } else {
                Text(co.name).font(Theme.ui(22, .semibold)).foregroundStyle(Color(hex: 0x2A2420)).multilineTextAlignment(.center).lineLimit(2).padding(16)
            }
        }
        .frame(width: 300, height: 140)
    }
}

private struct TVFrameKeywords: View {
    let list: [TmdbKeyword]
    let type: TitleType
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TVFrameHead(kicker: "Discover more", title: "In the same vein", chapter: chapter)
            ScrollView(.horizontal) {
                HStack(spacing: 16) {
                    ForEach(list.prefix(14), id: \.id) { k in
                        NavigationLink(value: TVFrameListLink(kind: .keyword(k.id, k.name, type))) {
                            Text(k.name).font(Theme.ui(24, .medium)).foregroundStyle(Theme.text)
                                .padding(.horizontal, 22).padding(.vertical, 14)
                                .overlay(RoundedRectangle(cornerRadius: 3).stroke(Theme.gold.opacity(0.6), lineWidth: 1))
                        }
                        .buttonStyle(TVJBlockStyle(corner: 3))
                    }
                }
                .padding(.horizontal, TVJ.edge).padding(.vertical, 20)
            }
            .scrollClipDisabled()
        }
        .focusSection()
    }
}

/// The way into the Rabbit Hole at the end of the page.
private struct TVFrameRabbit: View {
    let title: Title
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Rectangle().fill(Theme.divider).frame(height: 1).padding(.horizontal, TVJ.edge).padding(.top, 70).padding(.bottom, 12)
            TVJKicker("Keep going").padding(.horizontal, TVJ.edge)
            Text("Down the rabbit hole").font(Theme.display(52)).foregroundStyle(Theme.text).padding(.horizontal, TVJ.edge).padding(.top, 8)
            Text("From \(title.name) to its makers, to their other films, to what those films are about, one real connection at a time.")
                .font(Theme.display(28)).foregroundStyle(Theme.secondary).frame(maxWidth: 1300, alignment: .leading)
                .padding(.horizontal, TVJ.edge).padding(.top, 10)
            NavigationLink(value: TVRabbitLink(title: title)) { Text("START WITH \(title.name.uppercased())  →") }
                .buttonStyle(TVJButtonStyle(kind: .link))
                .padding(.horizontal, TVJ.edge - 30).padding(.top, 10)
        }
        .focusSection()
    }
}

/// Where everything came from, with each source's licence or notice (no outside links on TV).
private struct TVFrameCredit: View {
    let article: FrameArticle
    let tmdb: Bool
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Rectangle().fill(Theme.divider).frame(height: 1).padding(.bottom, 10)
            TVJKicker("Sources")
            ForEach(lines, id: \.self) { l in
                Text(l).font(Theme.ui(18)).foregroundStyle(Theme.secondary).fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: 1500, alignment: .leading)
        .tvjReadingStop()
        .padding(.horizontal, TVJ.edge - 22).padding(.top, 70)
    }

    private var lines: [String] {
        var out: [String] = []
        if let t = article.articleTitle { out.append("Text: the Wikipedia article “\(t)” (CC BY-SA 4.0), quoted and trimmed at sentence ends.") }
        out.append("Facts: Wikidata (CC0). Place, author and composer photos: Wikimedia Commons, under each file's own licence.")
        if article.facts.basedOn.contains(where: { $0.cover != nil }) { out.append("Book cover: Open Library.") }
        if article.facts.soundtrack?.cover != nil { out.append("Album art: Cover Art Archive and MusicBrainz.") }
        if tmdb { out.append("Pictures, studios, figures, keywords and reviews: TMDB. This product uses the TMDB API but is not endorsed or certified by TMDB.") }
        return out
    }
}

/// A TMDB list opened from Beyond the Frame, as a poster grid.
struct TVFrameListView: View {
    let link: TVFrameListLink
    @EnvironmentObject var app: AppModel
    @State private var titles: [Title]?
    @State private var error: String?
    private let columns = [GridItem(.adaptive(minimum: 220), spacing: 40, alignment: .top)]

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 30) {
                TVJPaneHeading(kicker: "From TMDB", title: link.title)
                if let e = error {
                    Text(e).font(Theme.ui(26)).foregroundStyle(Theme.secondary)
                    Button("TRY AGAIN") { error = nil; Task { await load() } }.buttonStyle(TVJButtonStyle(kind: .plain))
                } else if let list = titles {
                    if list.isEmpty {
                        Text("TMDB lists nothing here yet.").font(Theme.ui(26)).foregroundStyle(Theme.secondary)
                    } else {
                        LazyVGrid(columns: columns, alignment: .leading, spacing: 50) {
                            ForEach(list) { t in TVJPoster(title: t, width: 220) }
                        }
                    }
                } else if !app.tmdbConnected {
                    Text("Add your TMDB key in Settings → Accounts to see this list.").font(Theme.ui(26)).foregroundStyle(Theme.secondary)
                } else {
                    ProgressView().frame(maxWidth: .infinity)
                }
                Text("This product uses the TMDB API but is not endorsed or certified by TMDB.").font(Theme.ui(18)).foregroundStyle(Theme.secondary)
            }
            .padding(.horizontal, TVJ.edge).padding(.vertical, 50)
        }
        .scrollClipDisabled()
        .background(Theme.background.ignoresSafeArea())
        .task { await load() }
    }

    private func load() async {
        guard titles == nil, app.tmdbConnected else { return }
        do {
            let root = try await app.tmdb.query("discover/\(link.type == .movie ? "movie" : "tv")", link.params)
            titles = root.objs("results").compactMap { Tmdb.parseTitle($0, link.type) }.filter { $0.poster != nil }
        } catch {
            self.error = error.localizedDescription
        }
    }
}
