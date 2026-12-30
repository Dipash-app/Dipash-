import SwiftUI

/*
 * Beyond the Frame building blocks (Cinema Journal, iPhone and iPad). Android: feature/frame/BeyondTheFrame.kt.
 * Everything that looks tappable opens something real: a Wikipedia section, a person's page, a film's page, Apple
 * Maps, YouTube, MusicBrainz, Open Library, the music apps, or a TMDB list.
 */

/// Space between the page's blocks (Android `Gap`, 44 dp).
let FrameGap: CGFloat = 44

/// iPad: Beyond the Frame's chapters sit in a centred column this wide (plus their JournalEdge margins); the text in
/// them keeps to JournalPage.column.
let FrameColumnWidth: CGFloat = 960

/// iPad: puts a chapter in the page's centred column (`on` false: unchanged, as on a phone).
struct FrameColumn: ViewModifier {
    let on: Bool
    @ViewBuilder func body(content: Content) -> some View {
        if on {
            content.frame(maxWidth: FrameColumnWidth + JournalEdge * 2, alignment: .leading).frame(maxWidth: .infinity)
        } else {
            content
        }
    }
}

/// Opens an address given as text (nothing for nil or a bad address).
@MainActor
func frameOpen(_ openURL: OpenURLAction, _ s: String?) {
    guard let s, let u = URL(string: s) else { return }
    openURL(u)
}

/// A picture filling a box of a fixed shape, never widening the page.
struct FrameBox: View {
    let url: String?
    var ratio: CGFloat = 16.0 / 9.0
    var fallback: String = ""
    var width: Int = ImageUrls.backdrop
    var mode: ContentMode = .fill
    var body: some View {
        Color.clear
            .aspectRatio(ratio, contentMode: .fit)
            .overlay { Artwork(url: url, fallback: fallback, contentMode: mode, requestWidth: width) }
            .clipped()
    }
}

/// Brass kicker (with the chapter number) over a serif headline, under a thin rule.
struct FrameHead: View {
    let kicker: String
    let title: String
    var chapter: Int? = nil
    var rule = true
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if rule { Rectangle().fill(Theme.divider).frame(height: 0.5).padding(.bottom, 10) }
            JournalKicker(FrameHead.prefix(chapter) + kicker)
            Text(title).font(Theme.display(26)).foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, JournalEdge)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }

    /// "03 / " for chapter 3, nothing outside a numbered block.
    static func prefix(_ n: Int?) -> String { n.map { String(format: "%02d / ", $0) } ?? "" }
}

/// A small brass label inside a block ("THE ENDING", "WHAT THEY MAKE").
struct FrameLabel: View {
    let text: String
    var body: some View {
        Text(text.uppercased()).font(Theme.ui(10, .semibold, relativeTo: .caption2)).tracking(1.2).foregroundStyle(GlowInkStyle.brassInk)
    }
}

/// A small caption under a picture or block ("From The Quiet Year · TMDB").
struct FrameCaption: View {
    let text: String
    var body: some View {
        Text(text).font(Theme.ui(11)).foregroundStyle(Theme.secondary.opacity(0.75)).fixedSize(horizontal: false, vertical: true)
    }
}

/// A tappable source line: "Wikipedia · Production ↗" opens that exact section.
struct SourceLink: View {
    let label: String
    let url: String?
    var light = false
    @Environment(\.openURL) private var openURL
    var body: some View {
        let text = Text(url == nil ? label.uppercased() : label.uppercased() + "  ↗")
            .font(Theme.ui(10, .semibold, relativeTo: .caption2)).tracking(0.8)
            .foregroundStyle(light ? Color.white.opacity(0.78) : Theme.secondary)
        if let u = url {
            Button { frameOpen(openURL, u) } label: { text.padding(.vertical, 6).contentShape(Rectangle()) }.buttonStyle(.plain)
        } else {
            text.padding(.vertical, 6)
        }
    }
}

/// A story's opening line large, the rest behind "Full story", and its source.
struct StoryText: View {
    let story: FrameStory
    let url: String?
    var dropCap = false
    var big = false
    @State private var open = false
    @Environment(\.journalWide) private var wide

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            hookText
                .foregroundStyle(Theme.text).lineSpacing(5)
                .fixedSize(horizontal: false, vertical: true)
            if open {
                Text(rest).font(Theme.ui(15)).foregroundStyle(Theme.text.opacity(0.86)).lineSpacing(5)
                    .fixedSize(horizontal: false, vertical: true).padding(.top, 12)
            }
            HStack(alignment: .center, spacing: 8) {
                if story.hasMore {
                    JournalLink(text: open ? "Less" : "Full story", arrow: open ? "↑" : "↓") {
                        withAnimation(.easeInOut(duration: 0.25)) { open.toggle() }
                    }
                }
                Spacer(minLength: 8)
                SourceLink(label: "Wikipedia · \(story.heading)", url: url).lineLimit(1)
            }
            .padding(.top, 6)
        }
        // iPad: a readable measure, however wide the column.
        .frame(maxWidth: wide ? JournalPage.column : .infinity, alignment: .leading)
    }

    private var rest: String {
        let h = story.hook
        return story.text.hasPrefix(h) ? String(story.text.dropFirst(h.count)).trimmingCharacters(in: .whitespaces) : story.text
    }

    private var hookText: Text {
        let h = story.hook
        if dropCap, let first = h.first, h.count > 1 {
            return Text(String(first)).font(Theme.display(46)).foregroundColor(Theme.gold)
                + Text(String(h.dropFirst())).font(Theme.display(22))
        }
        return Text(h).font(Theme.display(big ? 22 : 19))
    }
}

/// A still across the whole width, with a small caption.
struct FullBleed: View {
    let img: String
    let caption: String
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            FrameBox(url: img)
            FrameCaption(text: caption).padding(.leading, JournalEdge)
        }
        .padding(.top, FrameGap)
    }
}

/// The page's opening picture, the film's name and the line under it.
struct FrameHero: View {
    let name: String
    let still: String?
    @Environment(\.journalWide) private var wide
    var body: some View {
        Color.clear
            // iPad: a wide opening picture (a phone's 4:5 would be taller than the screen).
            .aspectRatio(wide ? 16.0 / 9.0 : 4.0 / 5.0, contentMode: .fit)
            .overlay {
                Artwork(url: still, fallback: "", requestWidth: ImageUrls.backdrop)
                    .fadeToBottom([(0.3, 1), (0.72, 0.25), (1, 0)])
            }
            .clipped()
            .overlay(alignment: .bottomLeading) {
                VStack(alignment: .leading, spacing: 8) {
                    JournalKicker("Beyond the Frame")
                    Text(name).font(Theme.display(wide ? 54 : 38)).foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
                    Text("Every film has another story.").font(Theme.display(wide ? 24 : 20)).foregroundStyle(GlowInkStyle.quiet)
                }
                .frame(maxWidth: wide ? 760 : nil, alignment: .leading)
                .padding(.horizontal, wide ? JournalEdge * 2 : JournalEdge).padding(.bottom, wide ? 20 : 8)
            }
    }
}

/// "In this issue": the chapters this film actually has.
struct FrameContents: View {
    let chapters: [String]
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Rectangle().fill(Theme.divider).frame(height: 0.5)
            JournalKicker("In this issue").padding(.top, 12)
            Text(chapters.joined(separator: "  ·  ")).font(Theme.ui(14)).foregroundStyle(GlowInkStyle.quiet)
                .fixedSize(horizontal: false, vertical: true).padding(.top, 6).padding(.bottom, 12)
            Rectangle().fill(Theme.divider).frame(height: 0.5)
        }
        .padding(.horizontal, JournalEdge).padding(.top, 20)
    }
}

/// The lead story with a drop cap.
struct FrameLead: View {
    let story: FrameStory
    let url: String?
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            FrameHead(kicker: story.category.kicker, title: story.category.title, chapter: chapter, rule: false)
            StoryText(story: story, url: url, dropCap: true).padding(.horizontal, JournalEdge)
        }
        .padding(.top, 28)
    }
}

/// Budget and box office as big numbers, how many times over it earned back, and where the figures come from.
struct FrameMoneySpread: View {
    let budget: FrameFigure?
    let gross: FrameFigure?
    let year: Int?
    let isMovie: Bool
    let chapter: Int?
    @EnvironmentObject var app: AppModel

    private var multiple: Double? {
        guard let b = budget?.money, let g = gross?.money, b.currency == g.currency, b.amount > 0 else { return nil }
        let m = g.amount / b.amount
        return m >= 0.1 ? m : nil
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: "By the numbers", title: "The money", chapter: chapter)
            HStack(alignment: .top, spacing: 16) {
                if let b = budget { FrameFigureView(label: "Budget", value: b.money.label) }
                if let g = gross { FrameFigureView(label: "Box office", value: g.money.label) }
            }
            .padding(.horizontal, JournalEdge).padding(.top, 16)
            if let m = multiple {
                HStack(alignment: .lastTextBaseline, spacing: 12) {
                    Text("×" + String(format: "%.1f", m)).font(Theme.display(54)).foregroundStyle(GlowInkStyle.brassInk)
                    Text(m >= 1 ? "its budget back at the box office" : "of its budget back at the box office")
                        .font(Theme.ui(14)).foregroundStyle(GlowInkStyle.quiet).fixedSize(horizontal: false, vertical: true)
                }
                .padding(.horizontal, JournalEdge).padding(.top, 14)
            }
            FrameCaption(text: "Figures from " + sources).padding(.horizontal, JournalEdge).padding(.top, 8)
            if isMovie, let y = year, app.tmdbConnected {
                NavigationLink {
                    FrameDiscoverList(kind: .earners(y))
                } label: {
                    HStack(spacing: 6) { Text("The biggest earners of \(String(y))"); Text("→") }
                        .font(Theme.ui(14, .medium)).foregroundStyle(GlowInkStyle.brassInk).padding(.vertical, 6)
                }
                .buttonStyle(.plain)
                .padding(.horizontal, JournalEdge)
            }
        }
        .padding(.top, FrameGap)
    }

    private var sources: String {
        var s: [String] = []
        for x in [budget?.source, gross?.source].compactMap({ $0 }) where !s.contains(x) { s.append(x) }
        return s.joined(separator: " and ")
    }
}

struct FrameFigureView: View {
    let label: String
    let value: String
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label.uppercased()).font(Theme.ui(10, .semibold)).tracking(1.4).foregroundStyle(GlowInkStyle.quiet)
            Text(value).font(Theme.display(30)).foregroundStyle(Theme.text).minimumScaleFactor(0.6).lineLimit(2)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// A round photo; with none, the person's initials on the accent colour, never an empty circle.
struct FrameAvatar: View {
    let name: String
    let photo: String?
    var size: CGFloat = 88
    var body: some View {
        ZStack {
            Circle().fill(Theme.gold)
            Text(FrameComposer.initials(name)).font(Theme.display(size * 0.36)).foregroundStyle(Theme.onGold)
            if let p = photo {
                Artwork(url: p, fallback: "", alignment: .top, requestWidth: 342)
            }
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
        .accessibilityHidden(true)
    }
}

/// A round photo with a name and a role under it; opens the person's page when TMDB knows them.
struct FrameFace: View {
    let name: String
    let role: String?
    let photo: String?
    let personId: Int?
    var size: CGFloat = 88

    var body: some View {
        if let id = personId, id > 0 {
            NavigationLink(value: Person(id: id, name: name, role: role, photo: photo)) { face }.buttonStyle(PressableStyle())
        } else {
            face
        }
    }

    private var face: some View {
        VStack(spacing: 0) {
            FrameAvatar(name: name, photo: photo, size: size)
            Text(name).font(Theme.ui(13, .semibold)).foregroundStyle(Theme.text).lineLimit(2).multilineTextAlignment(.center).padding(.top, 8)
            if let r = role {
                Text(r.uppercased()).font(Theme.ui(9, .semibold)).tracking(1).foregroundStyle(GlowInkStyle.brassInk)
                    .lineLimit(2).multilineTextAlignment(.center).padding(.top, 2)
            }
        }
        .frame(width: size + 16)
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }
}

/// Casting and crew: the people with their photos (each opens their page) and the casting story.
struct FramePeopleBlock: View {
    let story: FrameStory?
    let crew: [Person]
    let url: String?
    let chapter: Int?
    @Environment(\.journalWide) private var wide
    var body: some View {
        if wide && !crew.isEmpty && story != nil {
            // iPad: the faces on the left, the casting story beside them.
            VStack(alignment: .leading, spacing: 0) {
                FrameHead(kicker: FrameCategory.people.kicker, title: FrameCategory.people.title, chapter: chapter)
                HStack(alignment: .top, spacing: 32) {
                    FrameFlow(spacing: 4) {
                        ForEach(crew, id: \.id) { p in
                            FrameFace(name: p.name, role: FramePeopleBlock.role(p.role), photo: p.photo, personId: p.id)
                        }
                    }
                    .frame(width: 360, alignment: .leading)
                    .padding(.leading, -8)
                    if let s = story { StoryText(story: s, url: url).frame(maxWidth: .infinity, alignment: .leading) }
                }
                .padding(.horizontal, JournalEdge).padding(.top, 16)
            }
            .padding(.top, FrameGap)
        } else {
            phone
        }
    }

    private var phone: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: FrameCategory.people.kicker, title: FrameCategory.people.title, chapter: chapter)
            if !crew.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(alignment: .top, spacing: 4) {
                        ForEach(crew, id: \.id) { p in
                            FrameFace(name: p.name, role: FramePeopleBlock.role(p.role), photo: p.photo, personId: p.id)
                        }
                    }
                    .padding(.horizontal, JournalEdge - 8)
                }
                .padding(.top, 14)
            }
            if let s = story { StoryText(story: s, url: url).padding(.horizontal, JournalEdge).padding(.top, 16) }
        }
        .padding(.top, FrameGap)
    }

    static func role(_ r: String?) -> String? {
        r?.replacingOccurrences(of: "Original Music Composer", with: "Music").replacingOccurrences(of: "Director of Photography", with: "Cinematography")
    }
}

/// Music: the composer (photo, their page), the soundtrack album (Cover Art Archive, MusicBrainz) and where to listen.
struct FrameSoundBlock: View {
    let story: FrameStory?
    let url: String?
    let composer: Person?
    let album: FrameAlbum?
    let listen: [ListenLink]
    let chapter: Int?
    @Environment(\.openURL) private var openURL

    @Environment(\.journalWide) private var wide

    var body: some View {
        if wide && (composer != nil || album != nil) {
            // iPad: the composer and album cards on the left; where to listen and the story beside them.
            VStack(alignment: .leading, spacing: 0) {
                FrameHead(kicker: FrameCategory.soundAndVision.kicker, title: FrameCategory.soundAndVision.title, chapter: chapter)
                HStack(alignment: .top, spacing: 32) {
                    HStack(alignment: .top, spacing: 14) {
                        if let c = composer { composerCard(c) }
                        if let a = album { albumCard(a) }
                    }
                    .frame(width: composer != nil && album != nil ? 400 : 210)
                    VStack(alignment: .leading, spacing: 10) {
                        listenRow
                        if let s = story { StoryText(story: s, url: url) }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(.horizontal, JournalEdge).padding(.top, 16)
            }
            .padding(.top, FrameGap)
        } else {
            phone
        }
    }

    private var phone: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: FrameCategory.soundAndVision.kicker, title: FrameCategory.soundAndVision.title, chapter: chapter)
            if composer != nil || album != nil {
                HStack(alignment: .top, spacing: 14) {
                    if let c = composer { composerCard(c) }
                    if let a = album { albumCard(a) }
                }
                .padding(.horizontal, JournalEdge).padding(.top, 16)
            }
            listenRow.padding(.horizontal, JournalEdge).padding(.top, 10)
            if let s = story { StoryText(story: s, url: url).padding(.horizontal, JournalEdge).padding(.top, 10) }
        }
        .padding(.top, FrameGap)
    }

    @ViewBuilder private func composerCard(_ c: Person) -> some View {
        let inner = VStack(spacing: 2) {
            FrameAvatar(name: c.name, photo: c.photo, size: 96)
            FrameLabel(text: "Music by").padding(.top, 10)
            Text(c.name).font(Theme.display(19)).foregroundStyle(Theme.text).multilineTextAlignment(.center)
            if c.id > 0 { Text("Their films  →").font(Theme.ui(12, .medium)).foregroundStyle(GlowInkStyle.brassInk).padding(.top, 6) }
        }
        .frame(maxWidth: .infinity).padding(14)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 4))
        if c.id > 0 {
            NavigationLink(value: c) { inner }.buttonStyle(PressableStyle())
        } else { inner }
    }

    private func albumCard(_ a: FrameAlbum) -> some View {
        Button { frameOpen(openURL, a.page) } label: {
            VStack(spacing: 2) {
                Artwork(url: a.cover, fallback: a.name, requestWidth: 250).frame(width: 96, height: 96).clipShape(RoundedRectangle(cornerRadius: 3))
                FrameLabel(text: "The soundtrack").padding(.top, 10)
                Text(a.name).font(Theme.display(17)).foregroundStyle(Theme.text).lineLimit(3).multilineTextAlignment(.center)
                if let y = a.year { Text(String(y)).font(Theme.ui(12)).foregroundStyle(GlowInkStyle.quiet) }
                if a.page != nil { Text("MusicBrainz  ↗").font(Theme.ui(12, .medium)).foregroundStyle(GlowInkStyle.brassInk).padding(.top, 6) }
            }
            .frame(maxWidth: .infinity).padding(14)
            .background(Theme.surface, in: RoundedRectangle(cornerRadius: 4))
        }
        .buttonStyle(PressableStyle())
        .disabled(a.page == nil)
    }

    // Exact album pages when MusicBrainz or Apple's search found them; otherwise a search, and the label says so.
    private var listenRow: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 14) {
                Text("LISTEN").font(Theme.ui(10, .semibold)).tracking(1.4).foregroundStyle(GlowInkStyle.quiet)
                ForEach(listen, id: \.label) { l in
                    JournalLink(text: l.label, arrow: "↗") { openFirst(l.uris) }
                }
            }
        }
    }

    /// The first address the phone can open: the app's own address, else the web one.
    private func openFirst(_ uris: [String]) {
        guard let first = uris.first, let u = URL(string: first) else { return }
        let rest = Array(uris.dropFirst())
        openURL(u) { ok in if !ok { openFirst(rest) } }
    }
}

/// The book (or other work) it's based on: cover, author, year; opens Open Library or the work's Wikipedia page.
struct FrameBookBlock: View {
    let work: FrameWork
    let chapter: Int?
    @Environment(\.openURL) private var openURL

    var body: some View {
        let target = work.openLibraryUrl ?? work.wiki
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: "From the page", title: "Based on", chapter: chapter)
            Button { frameOpen(openURL, target) } label: {
                HStack(alignment: .top, spacing: 16) {
                    FrameBox(url: work.cover ?? work.image, ratio: 2.0 / 3.0, fallback: work.name, width: 342).frame(width: 104)
                        .clipShape(RoundedRectangle(cornerRadius: 2))
                    VStack(alignment: .leading, spacing: 4) {
                        Text(work.name).font(Theme.display(22)).foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
                        let by = work.authors.map(\.name).joined(separator: ", ")
                        if !by.isEmpty { Text("by \(by)").font(Theme.ui(14)).foregroundStyle(GlowInkStyle.quiet) }
                        if let y = work.year { Text("First published \(String(y))").font(Theme.ui(12)).foregroundStyle(GlowInkStyle.quiet) }
                        if target != nil {
                            Text(work.openLibraryUrl != nil ? "Open Library  ↗" : "Wikipedia  ↗").font(Theme.ui(14, .medium)).foregroundStyle(GlowInkStyle.brassInk).padding(.top, 6)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(14)
                .background(Theme.surface, in: RoundedRectangle(cornerRadius: 4))
            }
            .buttonStyle(PressableStyle())
            .disabled(target == nil)
            .padding(.horizontal, JournalEdge).padding(.top, 16)
            let authors = work.authors.filter { $0.image != nil || $0.tmdbId != nil }
            if !authors.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 4) {
                        ForEach(authors, id: \.name) { p in FrameFace(name: p.name, role: "Author", photo: p.image, personId: p.tmdbId, size: 64) }
                    }
                    .padding(.horizontal, JournalEdge - 8)
                }
                .padding(.top, 10)
            }
        }
        .padding(.top, FrameGap)
    }
}

/// Where it was filmed: a card per place with its photo and flag; tapping opens Apple Maps there (else Wikipedia).
struct FrameWorldBlock: View {
    let story: FrameStory?
    let url: String?
    let places: [FramePlace]
    let chapter: Int?
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: FrameCategory.worldOfTheFilm.kicker, title: FrameCategory.worldOfTheFilm.title, chapter: chapter)
            if !places.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(alignment: .top, spacing: 12) {
                        ForEach(places, id: \.name) { p in placeCard(p) }
                    }
                    .padding(.horizontal, JournalEdge)
                }
                .padding(.top, 16)
            }
            if let s = story { StoryText(story: s, url: url).padding(.horizontal, JournalEdge).padding(.top, 16) }
        }
        .padding(.top, FrameGap)
    }

    private func placeCard(_ p: FramePlace) -> some View {
        let target = p.maps ?? p.wiki
        return Button { frameOpen(openURL, target) } label: {
            VStack(alignment: .leading, spacing: 2) {
                ZStack {
                    Theme.surface
                    if p.image != nil { Artwork(url: p.image, fallback: p.name, requestWidth: 800) }
                    else { Text(p.flag ?? "").font(.system(size: 48)) }
                }
                .frame(width: 220, height: 165)
                .clipShape(RoundedRectangle(cornerRadius: 4))
                Text([p.flag, p.name].compactMap { $0 }.joined(separator: "  ")).font(Theme.display(18)).foregroundStyle(Theme.text)
                    .lineLimit(2).padding(.top, 8)
                if target != nil {
                    Text(p.maps != nil ? "Open in Maps  ↗" : "Wikipedia  ↗").font(Theme.ui(12, .medium)).foregroundStyle(GlowInkStyle.brassInk)
                }
                if p.image != nil { Text(WikidataQuery.photoCredit).font(Theme.ui(10)).foregroundStyle(Theme.secondary.opacity(0.7)) }
            }
            .frame(width: 220, alignment: .leading)
        }
        .buttonStyle(PressableStyle())
        .disabled(target == nil)
    }
}

/// A further chapter. Alternate ones sit on a panel so the page doesn't repeat one shape.
struct FrameStoryBlock: View {
    let story: FrameStory
    let url: String?
    let panel: Bool
    let chapter: Int?

    var body: some View {
        if panel {
            inner.padding(.horizontal, JournalEdge).padding(.vertical, 26)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Theme.surface)
                .padding(.top, FrameGap)
        } else {
            VStack(alignment: .leading, spacing: 0) {
                Rectangle().fill(Theme.divider).frame(height: 0.5).padding(.bottom, 16)
                inner
            }
            .padding(.horizontal, JournalEdge).padding(.top, FrameGap)
        }
    }

    private var inner: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalKicker(FrameHead.prefix(chapter) + story.category.kicker)
            Text(story.category.title).font(Theme.display(26)).foregroundStyle(Theme.text).padding(.top, 6).padding(.bottom, 12)
            if story.category == .lookAgain {
                Text("An interpretation from critics and writers, as the article reports it; not confirmed by the filmmakers.")
                    .font(Theme.ui(12)).foregroundStyle(Theme.gold.opacity(0.9)).fixedSize(horizontal: false, vertical: true).padding(.bottom, 10)
            }
            StoryText(story: story, url: url)
        }
    }
}

/// Featurettes and behind-the-scenes clips (TMDB), opening on YouTube.
struct FrameMakingOf: View {
    let clips: [TmdbMakingOf]
    let chapter: Int?
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: "On set", title: "Watch the making-of", chapter: chapter)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 12) {
                    ForEach(clips) { v in clip(v) }
                }
                .padding(.horizontal, JournalEdge)
            }
            .padding(.top, 16)
        }
        .padding(.top, FrameGap)
    }

    private func clip(_ v: TmdbMakingOf) -> some View {
        Button { frameOpen(openURL, v.url) } label: {
            VStack(alignment: .leading, spacing: 2) {
                FrameBox(url: v.thumbnail, fallback: v.name, width: 0)
                    .clipShape(RoundedRectangle(cornerRadius: 4))
                    .overlay {
                        Image(systemName: "play.fill").font(.system(size: 16)).foregroundStyle(.white)
                            .frame(width: 44, height: 44).background(Color.black.opacity(0.55), in: Circle())
                    }
                Text(v.name).font(Theme.ui(13, .semibold)).foregroundStyle(Theme.text).lineLimit(2).padding(.top, 8)
                Text("\(v.type) · YouTube  ↗").font(Theme.ui(11)).foregroundStyle(GlowInkStyle.quiet)
            }
            .frame(width: 250, alignment: .leading)
        }
        .buttonStyle(PressableStyle())
        .accessibilityLabel("\(v.name), play on YouTube")
    }
}

/// Words set large under a brass quotation mark, credited and linked to where they appear.
struct FramePullQuote: View {
    let text: String
    let credit: String
    let url: String?
    var small = false
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("“").font(Theme.display(72)).foregroundStyle(GlowInkStyle.brassInk).frame(height: 50, alignment: .top)
            Text(text).font(Theme.display(small ? 21 : 26)).foregroundStyle(Theme.text).lineSpacing(4).fixedSize(horizontal: false, vertical: true)
            SourceLink(label: "— \(credit)", url: url).padding(.top, 8)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, JournalEdge).padding(.top, FrameGap)
    }
}

/// The scores the title page shows (MDBList), as big numbers.
struct FrameVerdict: View {
    let ratings: [ExternalRating]
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: "The verdict", title: "What audiences and critics say", chapter: chapter)
            HStack(alignment: .top, spacing: 16) {
                ForEach(Array(ratings.prefix(4).enumerated()), id: \.offset) { _, r in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(r.display).font(Theme.display(30)).foregroundStyle(Theme.text).lineLimit(1).minimumScaleFactor(0.6)
                        Text(r.source.label.uppercased()).font(Theme.ui(9, .semibold)).tracking(1).foregroundStyle(GlowInkStyle.quiet).lineLimit(2)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .padding(.horizontal, JournalEdge).padding(.top, 16)
        }
        .padding(.top, FrameGap)
    }
}

/// Awards won, numbered, with year and ceremony; each opens its Wikipedia page.
struct FrameHonours: View {
    let awards: [FrameAward]
    let nominations: Int
    let chapter: Int?
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: "The honours", title: nominations > 0 ? "\(awards.count) won, \(nominations) nominated" : "\(awards.count) won", chapter: chapter)
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(awards.prefix(10).enumerated()), id: \.offset) { i, aw in row(i, aw) }
            }
            .padding(.top, 10)
            if awards.count > 10 {
                Text("and \(awards.count - 10) more").font(Theme.ui(12)).foregroundStyle(GlowInkStyle.quiet).padding(.leading, JournalEdge + 44)
            }
            FrameCaption(text: "From Wikidata").padding(.horizontal, JournalEdge).padding(.top, 6)
        }
        .padding(.top, FrameGap)
    }

    private func row(_ i: Int, _ aw: FrameAward) -> some View {
        Button { frameOpen(openURL, aw.wiki) } label: {
            HStack(alignment: .top, spacing: 0) {
                Text(String(format: "%02d", i + 1)).font(Theme.display(22)).foregroundStyle(GlowInkStyle.brassInk).frame(width: 44, alignment: .leading)
                VStack(alignment: .leading, spacing: 2) {
                    Text(aw.name).font(Theme.ui(16)).foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
                    let line = [aw.ceremony, aw.year.map { String($0) }].compactMap { $0 }.joined(separator: " · ")
                    if !line.isEmpty { Text(line).font(Theme.ui(12)).foregroundStyle(GlowInkStyle.quiet) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                if aw.wiki != nil { Text("↗").font(Theme.ui(14)).foregroundStyle(GlowInkStyle.brassInk).padding(.leading, 8) }
            }
            .padding(.horizontal, JournalEdge).padding(.vertical, 9)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(aw.wiki == nil)
    }
}

/// The film's collection: the films in order, each opening its page.
struct FrameCollectionBlock: View {
    let collection: TitleCollection
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Color.clear
                .aspectRatio(16.0 / 7.0, contentMode: .fit)
                .overlay { Artwork(url: collection.parts.first(where: { $0.background != nil })?.background, fallback: "", requestWidth: ImageUrls.backdrop) }
                .clipped()
                .overlay { LinearGradient(stops: [.init(color: .clear, location: 0.2), .init(color: Theme.background, location: 1)], startPoint: .top, endPoint: .bottom) }
                .overlay(alignment: .bottomLeading) {
                    VStack(alignment: .leading, spacing: 2) {
                        JournalKicker("The series")
                        Text(collection.name).font(Theme.display(26)).foregroundStyle(Theme.text)
                    }
                    .padding(.horizontal, JournalEdge)
                }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 12) {
                    ForEach(Array(collection.parts.enumerated()), id: \.offset) { i, p in part(i, p) }
                }
                .padding(.horizontal, JournalEdge)
            }
            .padding(.top, 14)
        }
        .padding(.top, FrameGap)
    }

    private func part(_ i: Int, _ p: Title) -> some View {
        TitleLink(title: p) {
            VStack(alignment: .leading, spacing: 2) {
                FrameBox(url: p.poster, ratio: 2.0 / 3.0, fallback: p.name, width: ImageUrls.poster).clipShape(RoundedRectangle(cornerRadius: 4))
                Text(String(format: "%02d", i + 1) + "  " + String((p.year ?? "").prefix(4))).font(Theme.ui(10, .semibold)).tracking(1).foregroundStyle(GlowInkStyle.brassInk).padding(.top, 6)
                Text(p.name).font(Theme.ui(13, .semibold)).foregroundStyle(Theme.text).lineLimit(2)
            }
            .frame(width: 112, alignment: .leading)
        }
    }
}

/// Lays its children out in rows, wrapping to the next row when one is full (chips, logo walls).
struct FrameFlow: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 320
        var x: CGFloat = 0, y: CGFloat = 0, row: CGFloat = 0, widest: CGFloat = 0
        for s in subviews {
            let size = s.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > width { x = 0; y += row + spacing; row = 0 }
            x += size.width + spacing
            widest = max(widest, x - spacing)
            row = max(row, size.height)
        }
        return CGSize(width: min(width, widest), height: y + row)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX, y = bounds.minY, row: CGFloat = 0
        for s in subviews {
            let size = s.sizeThatFits(.unspecified)
            if x > bounds.minX && x + size.width > bounds.maxX { x = bounds.minX; y += row + spacing; row = 0 }
            s.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(size))
            x += size.width + spacing
            row = max(row, size.height)
        }
    }
}

/// Production companies as a logo wall (logos on light tiles so they read on any palette); each opens their films.
struct FrameCompanies: View {
    let list: [TmdbCompany]
    let type: TitleType
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: "Made by", title: "The studios", chapter: chapter)
            FrameFlow(spacing: 10) {
                ForEach(list.prefix(8)) { co in
                    NavigationLink { FrameDiscoverList(kind: .company(co.id, co.name, type)) } label: { tile(co) }.buttonStyle(PressableStyle())
                }
            }
            .padding(.horizontal, JournalEdge).padding(.top, 16)
            FrameCaption(text: "Tap a studio for its other films · TMDB").padding(.horizontal, JournalEdge).padding(.top, 8)
        }
        .padding(.top, FrameGap)
    }

    private func tile(_ co: TmdbCompany) -> some View {
        ZStack {
            Color(hex: 0xF4F1EA)
            if co.logo != nil {
                Artwork(url: co.logo, fallback: "", contentMode: .fit, requestWidth: 300).padding(12)
            } else {
                Text(co.name).font(Theme.ui(13, .semibold)).foregroundStyle(Color(hex: 0x2A2420)).multilineTextAlignment(.center).lineLimit(2).padding(12)
            }
        }
        .frame(width: 150, height: 72)
        .clipShape(RoundedRectangle(cornerRadius: 4))
        .overlay(RoundedRectangle(cornerRadius: 4).stroke(Theme.divider, lineWidth: 0.5))
        .accessibilityLabel(co.name)
    }
}

/// TMDB keywords as chips; each opens the films with that keyword.
struct FrameKeywords: View {
    let list: [TmdbKeyword]
    let type: TitleType
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: "Discover more", title: "In the same vein", chapter: chapter)
            FrameFlow(spacing: 8) {
                ForEach(list.prefix(14), id: \.id) { k in
                    NavigationLink { FrameDiscoverList(kind: .keyword(k.id, k.name, type)) } label: {
                        Text(k.name).font(Theme.ui(13, .medium)).foregroundStyle(Theme.text)
                            .padding(.horizontal, 12).padding(.vertical, 8)
                            .overlay(RoundedRectangle(cornerRadius: 2).stroke(Theme.gold.opacity(0.6), lineWidth: 0.5))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, JournalEdge).padding(.top, 16)
        }
        .padding(.top, FrameGap)
    }
}

/// "If you loved this…": films linked by something real (the same director or composer).
struct FrameIfYouLoved: View {
    let links: [FrameNextLink]
    let chapter: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: "If you loved this", title: "Where to go next", chapter: chapter)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 12) {
                    ForEach(links, id: \.title.id) { l in
                        TitleLink(title: l.title) {
                            VStack(alignment: .leading, spacing: 2) {
                                FrameBox(url: l.title.poster, ratio: 2.0 / 3.0, fallback: l.title.name, width: ImageUrls.poster).clipShape(RoundedRectangle(cornerRadius: 4))
                                Text(l.title.name).font(Theme.ui(13, .semibold)).foregroundStyle(Theme.text).lineLimit(2).padding(.top, 8)
                                Text(l.reason).font(Theme.ui(11)).foregroundStyle(GlowInkStyle.brassInk).lineLimit(2)
                            }
                            .frame(width: 132, alignment: .leading)
                        }
                    }
                }
                .padding(.horizontal, JournalEdge)
            }
            .padding(.top, 16)
        }
        .padding(.top, FrameGap)
    }
}

/// Where everything came from, with each source's licence or notice, and a link to the article.
struct FrameCredit: View {
    let article: FrameArticle
    let tmdb: Bool
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Rectangle().fill(Theme.divider).frame(height: 0.5).padding(.bottom, 8)
            JournalKicker("Sources")
            ForEach(lines, id: \.self) { l in
                Text(l).font(Theme.ui(12)).foregroundStyle(GlowInkStyle.quiet).fixedSize(horizontal: false, vertical: true)
            }
            if let u = article.articleUrl {
                JournalLink(text: "Read the whole article on Wikipedia", arrow: "↗") { frameOpen(openURL, u) }
            }
        }
        .padding(.horizontal, JournalEdge).padding(.top, 52)
    }

    private var lines: [String] {
        var out: [String] = []
        if let t = article.articleTitle { out.append("Text: the Wikipedia article “\(t)” (CC BY-SA 4.0), quoted and trimmed at sentence ends.") }
        out.append("Facts: Wikidata (CC0). Place, author and composer photos: Wikimedia Commons, under each file's own licence.")
        if article.facts.basedOn.contains(where: { $0.cover != nil }) { out.append("Book cover: Open Library.") }
        if article.facts.soundtrack?.cover != nil { out.append("Album art: Cover Art Archive and MusicBrainz.") }
        if article.listen.spotify != nil || article.listen.apple != nil { out.append("Album links: MusicBrainz and Apple's iTunes Search.") }
        if tmdb { out.append("Pictures, studios, figures, keywords, clips and reviews: TMDB. This product uses the TMDB API but is not endorsed or certified by TMDB.") }
        return out
    }
}

/// A TMDB list opened from Beyond the Frame: a studio's films, a keyword's films, or a year's biggest earners.
struct FrameDiscoverList: View {
    enum Kind: Hashable {
        case company(Int, String, TitleType)
        case keyword(Int, String, TitleType)
        case earners(Int)

        var title: String {
            switch self {
            case .company(_, let n, _): return "From \(n)"
            case .keyword(_, let n, _): return "“\(n)”"
            case .earners(let y): return "Biggest earners of \(String(y))"
            }
        }
        var type: TitleType {
            switch self {
            case .company(_, _, let t), .keyword(_, _, let t): return t
            case .earners: return .movie
            }
        }
        var params: [String: String] {
            var p = ["include_adult": "false", "page": "1", "sort_by": "popularity.desc"]
            switch self {
            case .company(let id, _, _): p["with_companies"] = String(id)
            case .keyword(let id, _, _): p["with_keywords"] = String(id)
            case .earners(let y): p["sort_by"] = "revenue.desc"; p["primary_release_year"] = String(y)
            }
            return p
        }
    }

    let kind: Kind
    @EnvironmentObject var app: AppModel
    @State private var titles: [Title]?
    @State private var error: String?
    @Environment(\.journalWide) private var wide
    /// Larger posters on an iPad with room.
    private var card: CGFloat { wide ? 140 : 104 }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                JournalKicker("From TMDB").padding(.horizontal, JournalEdge).padding(.top, 12)
                Text(kind.title).font(Theme.display(30)).foregroundStyle(Theme.text).padding(.horizontal, JournalEdge).padding(.top, 6)
                content.padding(.top, 18)
                FrameCaption(text: "This product uses the TMDB API but is not endorsed or certified by TMDB.").padding(.horizontal, JournalEdge).padding(.top, 24)
            }
            .padding(.bottom, 40)
            .journalPageCap(wide)
        }
        .background(Theme.background.ignoresSafeArea())
        .navigationTitle(kind.title)
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
    }

    @ViewBuilder private var content: some View {
        if let e = error {
            ErrorState(message: e) { error = nil; Task { await load() } }
        } else if let list = titles {
            if list.isEmpty {
                Text("TMDB lists nothing here yet.").font(Theme.ui(14)).foregroundStyle(GlowInkStyle.quiet).padding(.horizontal, JournalEdge)
            } else {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: card), spacing: wide ? 18 : 12, alignment: .top)], spacing: wide ? 22 : 16) {
                    ForEach(list) { t in TitleLink(title: t) { PosterCard(title: t, width: card) } }
                }
                .padding(.horizontal, JournalEdge)
            }
        } else {
            ProgressView().frame(maxWidth: .infinity).padding(.top, 30)
        }
    }

    private func load() async {
        guard titles == nil, app.tmdbConnected else { return }
        do {
            let root = try await app.tmdb.query("discover/\(kind.type == .movie ? "movie" : "tv")", kind.params)
            titles = root.objs("results").compactMap { Tmdb.parseTitle($0, kind.type) }.filter { $0.poster != nil }
        } catch {
            self.error = error.localizedDescription
        }
    }
}
