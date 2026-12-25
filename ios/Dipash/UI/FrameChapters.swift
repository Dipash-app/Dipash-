import SwiftUI

/*
 * Cinema Journal phase 1 chapters of Beyond the Frame (iPhone and iPad): the photo moment, Director's Signature, the timeline, After
 * the Credits, and the reading line. Android: feature/frame/FrameChapters.kt.
 */

/// A photo filling most of the screen with a real headline over it: words quoted in the film's Wikipedia article,
/// credited and linked to their section.
struct FramePhotoMoment: View {
    let img: String
    let quote: FrameStory
    let url: String?
    var height: CGFloat = 640
    @Environment(\.journalWide) private var wide

    var body: some View {
        Color.clear
            .frame(height: height)
            .frame(maxWidth: .infinity)
            .overlay { Artwork(url: img, fallback: "", requestWidth: ImageUrls.backdrop) }
            .clipped()
            .overlay {
                LinearGradient(stops: [.init(color: .black.opacity(0.15), location: 0), .init(color: .black.opacity(0.2), location: 0.45),
                                       .init(color: .black.opacity(0.86), location: 1)], startPoint: .top, endPoint: .bottom)
            }
            .overlay(alignment: .bottomLeading) {
                VStack(alignment: .leading, spacing: 0) {
                    Text("“").font(Theme.display(64)).foregroundStyle(Theme.gold).frame(height: 44, alignment: .top)
                    Text(quote.text).font(Theme.display(28)).foregroundStyle(.white).lineSpacing(4).fixedSize(horizontal: false, vertical: true)
                    SourceLink(label: "— Quoted in Wikipedia · “\(quote.heading)”", url: url, light: true).padding(.top, 12)
                }
                // iPad: the headline keeps a readable measure across the wide photo.
                .frame(maxWidth: wide ? 760 : nil, alignment: .leading)
                .padding(.horizontal, wide ? JournalEdge * 2 : JournalEdge).padding(.vertical, wide ? 44 : 30)
            }
            .padding(.top, FrameGap)
    }
}

/// Director's Signature: the director's films counted from TMDB, set as an editorial spread. Numbers, the genres they
/// return to, recurring keywords, the people they keep working with, and the filmography. No opinions, only counts.
struct FrameSignatureSpread: View {
    let sig: DirectorSignature
    let currentTmdbId: Int?
    let chapter: Int?
    @Environment(\.journalWide) private var wide

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: "Director's signature", title: sig.name, chapter: chapter)
            if let line = sig.styleLine(currentTmdbId) {
                Text(line).font(Theme.display(19)).italic().foregroundStyle(Theme.secondary).fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, JournalEdge).padding(.top, 8)
            }
            numerals.padding(.horizontal, JournalEdge).padding(.top, 18)
            if !sig.stills.isEmpty { stills.padding(.top, 22) }
            if !sig.genres.isEmpty { genres.frame(maxWidth: wide ? 620 : .infinity, alignment: .leading).padding(.horizontal, JournalEdge).padding(.top, 22) }
            if !sig.keywords.isEmpty {
                FrameLabel(text: "Ideas they return to").padding(.horizontal, JournalEdge).padding(.top, 22)
                Text(sig.keywords.prefix(6).map(\.name).joined(separator: "  ·  ")).font(Theme.display(18)).italic().foregroundStyle(Theme.text)
                    .fixedSize(horizontal: false, vertical: true).padding(.horizontal, JournalEdge).padding(.top, 6)
            }
            if !sig.collaborators.isEmpty { company.padding(.top, 22) }
            if sig.films.count > 1 { filmography.padding(.top, 18) }
            FrameCaption(text: "Counted from TMDB: films as director, their genres, keywords and credits").padding(.horizontal, JournalEdge).padding(.top, 10)
        }
        .padding(.top, FrameGap)
    }

    private var years: String? {
        guard let a = sig.firstYear else { return nil }
        guard let b = sig.lastYear, b != a else { return String(a) }
        return "\(a)–\(String(String(b).suffix(2)))"
    }

    private var numerals: some View {
        HStack(alignment: .top, spacing: 14) {
            FrameNumeral(value: "\(sig.films.count)", label: sig.films.count == 1 ? "Film" : "Films")
            if let y = years { FrameNumeral(value: y, label: "Years") }
            if let r = sig.averageRating { FrameNumeral(value: String(format: "%.1f", r), label: "Average · TMDB") }
        }
    }

    private var stills: some View {
        VStack(alignment: .leading, spacing: 6) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Array(sig.stills.enumerated()), id: \.offset) { i, s in
                        FrameBox(url: s).frame(width: i == 0 ? 300 : 220).clipShape(RoundedRectangle(cornerRadius: 2))
                    }
                }
                .padding(.horizontal, JournalEdge)
            }
            FrameCaption(text: "Stills from \(sig.surname)'s films · TMDB").padding(.horizontal, JournalEdge)
        }
    }

    private var genres: some View {
        let total = max(1, sig.films.count)
        return VStack(alignment: .leading, spacing: 10) {
            FrameLabel(text: "What they make")
            ForEach(sig.genres.prefix(4), id: \.name) { g in
                HStack(spacing: 10) {
                    Text(g.name).font(Theme.ui(14)).foregroundStyle(Theme.text).lineLimit(1).frame(width: 112, alignment: .leading)
                    GeometryReader { geo in
                        ZStack(alignment: .leading) {
                            Capsule().fill(Theme.divider.opacity(0.6))
                            Capsule().fill(Theme.gold).frame(width: geo.size.width * min(1, max(0.04, CGFloat(g.count) / CGFloat(total))))
                        }
                    }
                    .frame(height: 6)
                    Text("\(g.count) of \(total)").font(Theme.ui(11)).foregroundStyle(Theme.secondary).frame(width: 52, alignment: .leading)
                }
            }
        }
    }

    private var company: some View {
        VStack(alignment: .leading, spacing: 8) {
            FrameLabel(text: "The company they keep").padding(.horizontal, JournalEdge)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 2) {
                    ForEach(sig.collaborators) { p in
                        FrameFace(name: p.name, role: "\(p.role.replacingOccurrences(of: "Cinematography", with: "Camera"))\n\(p.films) films", photo: p.photo, personId: p.id, size: 72)
                    }
                }
                .padding(.horizontal, JournalEdge - 8)
            }
        }
    }

    private var filmography: some View {
        let films = sig.films.enumerated().sorted { ($0.element.year ?? "9999", $0.offset) < ($1.element.year ?? "9999", $1.offset) }.map(\.element)
        return VStack(alignment: .leading, spacing: 10) {
            FrameLabel(text: "The filmography").padding(.horizontal, JournalEdge)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 10) {
                    ForEach(films) { f in filmCard(f) }
                }
                .padding(.horizontal, JournalEdge)
            }
        }
    }

    @ViewBuilder private func filmCard(_ f: Title) -> some View {
        let here = currentTmdbId != nil && Tmdb.parseTitleId(f.id)?.1 == currentTmdbId
        let card = VStack(alignment: .leading, spacing: 2) {
            FrameBox(url: f.poster, ratio: 2.0 / 3.0, fallback: f.name, width: ImageUrls.poster)
                .clipShape(RoundedRectangle(cornerRadius: 2))
                .overlay(RoundedRectangle(cornerRadius: 2).stroke(here ? Theme.gold : Color.clear, lineWidth: 2))
            Text(String((f.year ?? "").prefix(4)) + (here ? "  · THIS" : "")).font(Theme.ui(9, .semibold)).tracking(1).foregroundStyle(Theme.gold).padding(.top, 5)
            Text(f.name).font(Theme.ui(12, .medium)).foregroundStyle(Theme.text).lineLimit(2)
        }
        .frame(width: 92, alignment: .leading)
        if here { card } else { TitleLink(title: f) { card } }
    }
}

/// A big brass number with a small label under it.
struct FrameNumeral: View {
    let value: String
    let label: String
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value).font(Theme.display(value.count <= 4 ? 44 : 32)).foregroundStyle(Theme.gold).lineLimit(1).minimumScaleFactor(0.6)
            Text(label.uppercased()).font(Theme.ui(9, .semibold)).tracking(1).foregroundStyle(Theme.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// The film's life in real dates (Wikidata and TMDB). A point with a matching article passage or a picture opens to
/// show it; the others are plain lines, never pretend buttons.
struct FrameTimelineBlock: View {
    let points: [Milestone]
    let article: FrameArticle
    let chapter: Int?

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: "A life in dates", title: "The timeline", chapter: chapter)
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(points.enumerated()), id: \.element.id) { i, m in
                    FrameMilestoneRow(m: m, story: m.category.flatMap { c in article.stories.first { $0.category == c } }, article: article, last: i == points.count - 1)
                }
            }
            .padding(.top, 16)
            FrameCaption(text: "Dates from Wikidata and TMDB").padding(.horizontal, JournalEdge)
        }
        .padding(.top, FrameGap)
    }
}

struct FrameMilestoneRow: View {
    let m: Milestone
    let story: FrameStory?
    let article: FrameArticle
    let last: Bool
    @State private var open = false

    private var expandable: Bool { story != nil || m.image != nil }

    var body: some View {
        HStack(alignment: .top, spacing: 0) {
            Text(String(m.year)).font(Theme.display(22)).foregroundStyle(Theme.gold).frame(width: 56, alignment: .leading)
            Circle().fill(Theme.gold).frame(width: 8, height: 8).padding(.top, 9).frame(width: 22, alignment: .center)
            details.padding(.bottom, 18)
        }
        // The line down to the next point, drawn behind the row so it runs its whole height.
        .background(alignment: .topLeading) {
            if !last { Rectangle().fill(Theme.divider).frame(width: 1).padding(.top, 17).padding(.leading, 66.5) }
        }
        .padding(.horizontal, JournalEdge)
        .contentShape(Rectangle())
        .onTapGesture { if expandable { withAnimation(.easeInOut(duration: 0.25)) { open.toggle() } } }
        .accessibilityAddTraits(expandable ? .isButton : [])
    }

    private var details: some View {
        VStack(alignment: .leading, spacing: 0) {
            if m.dateText != String(m.year) {
                Text(m.dateText.uppercased()).font(Theme.ui(9, .semibold)).tracking(1).foregroundStyle(Theme.secondary)
            }
            HStack(alignment: .top, spacing: 8) {
                Text(m.label).font(Theme.ui(16)).foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if expandable { Text(open ? "↑" : "↓").font(Theme.ui(14)).foregroundStyle(Theme.gold) }
            }
            if open { opened }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder private var opened: some View {
        if let img = m.image {
            FrameBox(url: img).clipShape(RoundedRectangle(cornerRadius: 2)).padding(.top, 10)
        }
        if let s = story {
            Text(s.hook).font(Theme.display(17)).foregroundStyle(Theme.text.opacity(0.9)).fixedSize(horizontal: false, vertical: true).padding(.top, 10)
            SourceLink(label: "Wikipedia · \(s.heading)", url: article.section(s.anchor))
        } else if let l = m.link {
            SourceLink(label: "Read more", url: l)
        }
    }
}

/// After the Credits: the ending, interpretations and what came next. Shut until the film is watched (finished, or
/// 90% played), then opened only by a tap past a spoiler warning.
struct FrameAfterTheCredits: View {
    let after: AfterCredits
    let watched: Bool
    let name: String
    let article: FrameArticle
    let collection: TitleCollection?
    let selfTmdbId: Int?
    let chapter: Int?
    @State private var revealed = false
    @Environment(\.journalWide) private var wide

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FrameHead(kicker: "After the credits", title: watched ? "The ending, and what it means" : "Opens once you've seen it", chapter: chapter)
            Group {
                if !watched {
                    Text("This chapter holds the ending of \(name). It opens after you finish the film (or play 90% of it) in Dipash, so nothing here can spoil it.")
                        .font(Theme.ui(14)).foregroundStyle(Theme.secondary).fixedSize(horizontal: false, vertical: true).padding(.top, 10)
                } else if !revealed {
                    warning.padding(.top, 14)
                } else {
                    content
                }
            }
            // iPad: a readable measure.
            .frame(maxWidth: wide ? JournalPage.column : .infinity, alignment: .leading)
            .padding(.horizontal, JournalEdge)
        }
        .padding(.top, FrameGap)
    }

    private var warning: some View {
        VStack(alignment: .leading, spacing: 6) {
            FrameLabel(text: "Spoiler warning")
            Text(after.teaser).font(Theme.display(19)).foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
            JournalLink(text: "Reveal", arrow: "↓") { withAnimation(.easeInOut(duration: 0.25)) { revealed = true } }
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .overlay(RoundedRectangle(cornerRadius: 2).stroke(Theme.gold.opacity(0.7), lineWidth: 0.5))
    }

    private var content: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let s = after.ending {
                FrameLabel(text: "The ending").padding(.top, 16)
                Text(s.text).font(Theme.ui(15)).foregroundStyle(Theme.text.opacity(0.9)).lineSpacing(5).fixedSize(horizontal: false, vertical: true).padding(.top, 6)
                SourceLink(label: "Wikipedia · \(s.heading) (its last paragraphs)", url: article.section(s.anchor))
            }
            ForEach(after.interpretations, id: \.anchor) { s in
                Rectangle().fill(Theme.divider).frame(height: 0.5).padding(.top, 14)
                FrameLabel(text: "Interpretation · \(s.heading)").padding(.top, 14)
                Text("How critics and writers read it, as the article reports; not confirmed by the filmmakers.")
                    .font(Theme.ui(12)).foregroundStyle(Theme.gold.opacity(0.9)).fixedSize(horizontal: false, vertical: true).padding(.top, 4).padding(.bottom, 6)
                StoryText(story: s, url: article.section(s.anchor))
            }
            if let s = after.sequel {
                Rectangle().fill(Theme.divider).frame(height: 0.5).padding(.top, 14)
                FrameLabel(text: "What came next").padding(.top, 14)
                StoryText(story: s, url: article.section(s.anchor))
            }
            connections
            if let line = partLine {
                Text(line).font(Theme.ui(12)).foregroundStyle(Theme.secondary).padding(.top, 8)
            }
            FrameCaption(text: "From the film's Wikipedia article (CC BY-SA 4.0) and Wikidata").padding(.top, 10)
        }
    }

    @ViewBuilder private var connections: some View {
        let links = after.follows.map { ("Comes after", $0) } + after.followedBy.map { ("Followed by", $0) }
        if !links.isEmpty {
            Rectangle().fill(Theme.divider).frame(height: 0.5).padding(.top, 14)
            FrameLabel(text: "The connections").padding(.top, 14)
            ForEach(Array(links.enumerated()), id: \.offset) { _, l in FrameConnectionRow(relation: l.0, film: l.1) }
        }
    }

    private var partLine: String? {
        guard let col = collection, col.parts.count > 1, let id = selfTmdbId,
              let i = col.parts.firstIndex(where: { Tmdb.parseTitleId($0.id)?.1 == id }) else { return nil }
        return "Part \(i + 1) of \(col.parts.count) in \(col.name)"
    }
}

/// "Followed by The Long Shore (2019)": opens its title page by TMDB id, else its Wikipedia page, else just reads.
struct FrameConnectionRow: View {
    let relation: String
    let film: FrameFilm
    @Environment(\.openURL) private var openURL

    var body: some View {
        if let id = film.tmdbId {
            TitleLink(title: Title(id: Tmdb.tmdbTitleId(.movie, id), type: .movie, name: film.name, year: film.year.map { String($0) })) { row("→") }
        } else if let w = film.wiki {
            Button { frameOpen(openURL, w) } label: { row("↗") }.buttonStyle(.plain)
        } else {
            row(nil)
        }
    }

    private func row(_ arrow: String?) -> some View {
        HStack(spacing: 0) {
            Text(relation.uppercased()).font(Theme.ui(9, .semibold)).tracking(1).foregroundStyle(Theme.secondary).frame(width: 96, alignment: .leading)
            Text(film.name + (film.year.map { " (\(String($0)))" } ?? "")).font(Theme.display(19)).foregroundStyle(Theme.text)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let a = arrow { Text(a).foregroundStyle(Theme.gold) }
        }
        .padding(.vertical, 8)
        .contentShape(Rectangle())
    }
}

/// How far down the page the reader is (0…1). Only the reading line watches it, so scrolling never redraws the page.
final class FrameReadingProgress: ObservableObject {
    @Published private(set) var value: CGFloat = 0
    func update(contentTop: CGFloat, contentHeight: CGFloat, viewport: CGFloat) {
        let scrollable = contentHeight - viewport
        let p: CGFloat = scrollable > 1 ? min(1, max(0, -contentTop / scrollable)) : 0
        if abs(p - value) > 0.004 || (p == 1 && value != 1) || (p == 0 && value != 0) { value = p }
    }
}

/// A thin brass line along the top that grows as the page is read.
struct FrameReadingLine: View {
    @ObservedObject var progress: FrameReadingProgress
    var body: some View {
        GeometryReader { g in
            Rectangle().fill(Theme.gold).frame(width: g.size.width * progress.value, height: 2)
        }
        .frame(height: 2)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

/// The scroll content's frame in the page's scroll space.
struct FrameScrollKey: PreferenceKey {
    static var defaultValue: CGRect = .zero
    static func reduce(value: inout CGRect, nextValue: () -> CGRect) { value = nextValue() }
}
