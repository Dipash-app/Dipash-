import SwiftUI

/*
 * Cinema Journal phase 2 blocks for the Journal's Home (iPhone and iPad, while Theme.journal is on): the special edition,
 * the double feature, the unexpected pick, one film with three reasons and Somewhere on Earth. Each shows only real
 * facts with where they come from, and JournalHomeView leaves it out when there's nothing. Every link opens
 * something real: a title page, a person's page, Maps or Wikipedia. Android: feature/home/JournalEditionsUi.kt.
 * iPad: JournalHomeView keeps most of these to a column; Somewhere on Earth sets its photo beside the places.
 */

/// A link's face inside a NavigationLink (warm brass words and an arrow, like JournalLink).
private struct EditionLinkFace: View {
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

/// A picture of a fixed shape across the width it's given.
private struct EditionPicture: View {
    let url: String?
    var alt: String? = nil
    let name: String
    let ratio: CGFloat
    var requestWidth: Int = ImageUrls.backdrop
    var body: some View {
        Color.clear
            .aspectRatio(ratio, contentMode: .fit)
            .overlay { Artwork(url: url, alt: alt, fallback: name, requestWidth: requestWidth, maxPixels: 1200) }
            .clipped()
    }
}

/// The quiet line saying where a block's facts come from.
private struct EditionCredit: View {
    let text: String
    var body: some View {
        Text(text).font(Theme.ui(11)).foregroundStyle(Theme.secondary.opacity(0.75))
            .fixedSize(horizontal: false, vertical: true)
    }
}

private func editionYear(_ t: Title) -> String { t.year.map { " (\(String($0.prefix(4))))" } ?? "" }

// ---------- Special edition ----------

/// A film of yours released on this day: the journal prints a special edition for it.
struct JournalSpecialEdition: View {
    let anniversary: Anniversary

    private var t: Title { anniversary.film.title }
    private var years: Int { anniversary.years }

    var body: some View {
        TitleLink(title: t) {
            card
                .overlay(RoundedRectangle(cornerRadius: 1).stroke(Theme.gold.opacity(0.6), lineWidth: 0.5))
                .padding(4)
                .overlay(RoundedRectangle(cornerRadius: 2).stroke(Theme.gold, lineWidth: 1))
                .contentShape(Rectangle())
        }
        .padding(.horizontal, JournalEdge)
    }

    private var card: some View {
        VStack(spacing: 0) {
            Text("SPECIAL EDITION  ·  \(years) \(years == 1 ? "YEAR" : "YEARS")")
                .font(Theme.kicker).tracking(1.6).foregroundStyle(Theme.gold)
                .frame(maxWidth: .infinity).padding(.vertical, 12)
            EditionPicture(url: t.background ?? t.poster, alt: t.poster, name: "", ratio: 16.0 / 9.0)
            VStack(spacing: 6) {
                Text(years == 1 ? "A year ago today" : "\(years) years ago today")
                    .font(Theme.display(34)).foregroundStyle(Theme.gold)
                Text(t.name).font(Theme.display(26)).foregroundStyle(Theme.text)
                Text("Released \(anniversary.releasedText) · \(anniversary.film.watched ? "You've watched it" : "On your list")")
                    .font(Theme.ui(14)).foregroundStyle(Theme.secondary)
                EditionLinkFace(text: "Open the film")
                EditionCredit(text: "Release date from TMDB")
            }
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
            .padding(18)
        }
    }
}

// ---------- The double feature ----------

/// Two films and the real link between them, shown as a programme for the evening.
struct JournalDoubleFeature: View {
    let feature: DoubleFeature

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalHeading(kicker: "The double feature", title: "Two by \(feature.director)",
                           sub: "\(feature.link). Watch them in the order they were made.")
            HStack(alignment: .center, spacing: 12) {
                bill("I", feature.first)
                Text("&").font(Theme.display(40)).foregroundStyle(Theme.gold)
                bill("II", feature.second)
            }
            .padding(.horizontal, JournalEdge)
            if let id = feature.personId, id > 0 {
                NavigationLink(value: Person(id: id, name: feature.director, role: "Director", photo: nil)) {
                    EditionLinkFace(text: "\(feature.director)'s page")
                }
                .buttonStyle(.plain)
                .padding(.leading, JournalEdge).padding(.top, 10)
            }
        }
    }

    private func bill(_ n: String, _ t: Title) -> some View {
        TitleLink(title: t) {
            VStack(alignment: .leading, spacing: 0) {
                EditionPicture(url: t.poster, alt: t.background, name: t.name, ratio: 2.0 / 3.0, requestWidth: ImageUrls.poster)
                    .clipShape(RoundedRectangle(cornerRadius: 2))
                Text("\(n).  \(t.year.map { String($0.prefix(4)) } ?? "")")
                    .font(Theme.ui(10, .semibold, relativeTo: .caption2)).tracking(1.6).foregroundStyle(Theme.gold)
                    .padding(.top, 8)
                Text(t.name).font(Theme.ui(16, .medium)).foregroundStyle(Theme.text)
                    .lineLimit(2).multilineTextAlignment(.leading)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
    }
}

// ---------- The unexpected pick ----------

/// A film scored well by enough people that few have found; the facts say so, nothing more.
struct JournalUnexpectedPick: View {
    let gem: HiddenGem

    private var t: Title { gem.title }

    var body: some View {
        TitleLink(title: t) {
            VStack(alignment: .leading, spacing: 0) {
                JournalHeading(kicker: "The unexpected pick", title: t.name + editionYear(t))
                picture
                if let o = t.overview?.trimmingCharacters(in: .whitespacesAndNewlines), !o.isEmpty {
                    Text(FrameParsing.hook(o)).font(Theme.display(18)).foregroundStyle(Theme.text)
                        .multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                        .padding(.horizontal, JournalEdge).padding(.top, 12)
                }
                EditionCredit(text: "Picked for a high TMDB rating from relatively few voters; not on your list or watched")
                    .padding(.horizontal, JournalEdge).padding(.top, 6)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
    }

    private var picture: some View {
        EditionPicture(url: t.background, name: "", ratio: 16.0 / 9.0)
            .overlay {
                LinearGradient(stops: [.init(color: .clear, location: 0.55), .init(color: .black.opacity(0.7), location: 1)],
                               startPoint: .top, endPoint: .bottom)
            }
            .overlay(alignment: .bottomLeading) {
                HStack(alignment: .lastTextBaseline, spacing: 12) {
                    if let r = t.rating {
                        Text(String(format: "%.1f", r)).font(Theme.display(44)).foregroundStyle(.white)
                    }
                    Text("on TMDB from \(JournalEditionsMath.grouped(gem.votes)) votes")
                        .font(Theme.ui(12)).foregroundStyle(.white.opacity(0.85))
                }
                .padding(.horizontal, JournalEdge).padding(.vertical, 14)
            }
    }
}

// ---------- One film, three reasons ----------

/// One film from your list and three real facts about it, each with its source.
struct JournalThreeReasons: View {
    let reasons: ThreeReasons

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalHeading(kicker: "One film, three reasons", title: reasons.film.name, sub: "From your list")
            TitleLink(title: reasons.film) {
                HStack(alignment: .top, spacing: 16) {
                    EditionPicture(url: reasons.film.poster, alt: reasons.film.background, name: reasons.film.name, ratio: 2.0 / 3.0,
                                   requestWidth: ImageUrls.poster)
                        .frame(width: 112)
                        .clipShape(RoundedRectangle(cornerRadius: 2))
                    VStack(alignment: .leading, spacing: 12) {
                        ForEach(Array(reasons.reasons.enumerated()), id: \.offset) { i, r in row(i + 1, r) }
                    }
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, JournalEdge)
                .contentShape(Rectangle())
            }
        }
    }

    private func row(_ n: Int, _ r: Reason) -> some View {
        HStack(alignment: .top, spacing: 0) {
            Text("\(n)").font(Theme.display(26)).foregroundStyle(Theme.gold).frame(width: 24, alignment: .leading)
            VStack(alignment: .leading, spacing: 2) {
                Text(r.text).font(Theme.display(16)).foregroundStyle(Theme.text)
                    .multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                Text(r.source.uppercased()).font(Theme.ui(9, .semibold, relativeTo: .caption2)).tracking(1).foregroundStyle(Theme.secondary)
            }
        }
    }
}

// ---------- Somewhere on Earth ----------

/// Where your films were made: a photo from Wikimedia Commons, the place, the film, and a map.
struct JournalSomewhereOnEarth: View {
    let spots: [PlaceSpot]
    @Environment(\.openURL) private var openURL
    @Environment(\.journalWide) private var wide

    var body: some View {
        if let lead = spots.first {
            VStack(alignment: .leading, spacing: 0) {
                JournalHeading(kicker: "Somewhere on Earth", title: "Where your films were made")
                if wide {
                    // iPad: the photo on the left, the place and the other places beside it.
                    HStack(alignment: .top, spacing: 28) {
                        EditionPicture(url: lead.place.image, name: "", ratio: 4.0 / 3.0, requestWidth: 1000)
                            .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
                            .frame(maxWidth: .infinity)
                        words(lead).frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .padding(.horizontal, JournalEdge)
                } else {
                    EditionPicture(url: lead.place.image, name: "", ratio: 4.0 / 3.0, requestWidth: 1000)
                    words(lead).padding(.horizontal, JournalEdge).padding(.top, 14)
                }
            }
        }
    }

    private func words(_ lead: PlaceSpot) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            leadText(lead)
            ForEach(Array(spots.dropFirst().enumerated()), id: \.offset) { _, s in
                Rectangle().fill(Theme.divider).frame(height: 0.5).padding(.top, 10)
                other(s)
            }
            EditionCredit(text: "Places: Wikidata · Photos: Wikimedia Commons, under each file's own licence")
                .padding(.top, 8)
        }
    }

    @ViewBuilder private func leadText(_ lead: PlaceSpot) -> some View {
        Text([lead.place.flag, lead.place.name].compactMap { $0 }.joined(separator: "  "))
            .font(Theme.display(30)).foregroundStyle(Theme.text)
            .fixedSize(horizontal: false, vertical: true)
        TitleLink(title: lead.film) {
            Text("A filming location of \(lead.film.name)\(editionYear(lead.film))")
                .font(Theme.display(17)).italic().foregroundStyle(Theme.secondary)
                .multilineTextAlignment(.leading).padding(.top, 4)
        }
        HStack(spacing: 16) {
            if let m = lead.place.maps { JournalLink(text: "Open in Maps", arrow: "↗") { frameOpen(openURL, m) } }
            if let w = lead.place.wiki { JournalLink(text: "Wikipedia", arrow: "↗") { frameOpen(openURL, w) } }
        }
        .padding(.top, 4)
    }

    @ViewBuilder private func other(_ s: PlaceSpot) -> some View {
        if let m = s.place.maps {
            Button { frameOpen(openURL, m) } label: { otherRow(s) }.buttonStyle(.plain)
        } else {
            TitleLink(title: s.film) { otherRow(s) }
        }
    }

    private func otherRow(_ s: PlaceSpot) -> some View {
        HStack(alignment: .center, spacing: 8) {
            Text([s.place.flag, s.place.name].compactMap { $0 }.joined(separator: "  "))
                .font(Theme.ui(16)).foregroundStyle(Theme.text).lineLimit(2)
            Spacer(minLength: 8)
            Text(s.film.name).font(Theme.ui(12, .medium)).foregroundStyle(Theme.gold).lineLimit(1)
                .frame(maxWidth: 140, alignment: .trailing)
        }
        .padding(.vertical, 10)
        .contentShape(Rectangle())
    }
}
