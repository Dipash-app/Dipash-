import SwiftUI

/// A person's page, laid out like Android's: centred photo on a soft accent wash, job, age or dates, a facts strip,
/// the biography, what they're known for, and a dated filmography split by department.
struct PersonView: View {
    @EnvironmentObject var app: AppModel
    let person: Person
    @State private var details: PersonFull?
    @State private var error: String?
    @State private var reload = 0
    @State private var bioOpen = false
    @State private var tab: String?
    /// Batch E: a Wikidata photo already looked up on a title page (no request here).
    @State private var wikiPhoto: String?

    /// Cinema Journal with an iPad's room (JournalRoot sets it; false on the classic page).
    @Environment(\.journalWide) private var journalWide

    private var thisYear: Int { Calendar(identifier: .gregorian).component(.year, from: Date()) }

    var body: some View {
        // Width read live from the screen (follows rotation), like Home.
        GeometryReader { geo in
        ScrollView {
            VStack(spacing: 0) {
                header
                if let d = details {
                    content(d)
                } else if let e = error {
                    ErrorState(message: e) { error = nil; reload += 1 }
                } else {
                    VStack(spacing: 10) { ForEach(0..<4, id: \.self) { _ in Shimmer(corner: 6).frame(height: 14) } }
                        .padding(.horizontal, 20).padding(.top, 24)
                }
            }
            .padding(.bottom, 40)
            .frame(width: geo.size.width)
        }
        .background(Theme.background.ignoresSafeArea())
        }
        .floatingBackButton()
        .toolbar(.hidden, for: .tabBar)
        .task(id: reload) {
            guard details == nil else { return }
            if person.photo == nil { wikiPhoto = app.wikidata.cachedPhoto(person.id) }
            do { details = try await app.tmdb.personFull(person.id) } catch { self.error = error.localizedDescription }
        }
    }

    private var header: some View {
        VStack(spacing: 8) {
            let photo = details?.photo ?? person.photo ?? wikiPhoto
            Artwork(url: photo, fallback: ImageUrls.initials(person.name), alignment: .top, requestWidth: 342, maxPixels: 500)
                .frame(width: 164, height: 164)
                .clipShape(Circle())
                .overlay(Circle().stroke(Theme.gold.opacity(0.7), lineWidth: 2))
                .padding(.bottom, 8)
            if details?.photo == nil, photo?.hasPrefix("https://commons.wikimedia.org/") == true {
                Text(WikidataQuery.photoCredit).font(.caption2).foregroundStyle(Theme.secondary).padding(.top, -4)
            }
            Text(details?.name ?? person.name).font(Theme.display(30)).foregroundStyle(Theme.text).multilineTextAlignment(.center)
            if let j = PersonFacts.job(details?.department) {
                Text(j.uppercased()).font(.caption.weight(.semibold)).tracking(1.2).foregroundStyle(Theme.gold)
            }
            if let d = details, let l = PersonFacts.lifeLine(d.birthday, d.deathday, today: NextUp.today()) {
                Text(l).font(.subheadline).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
            }
            if let p = details?.place, !p.isEmpty {
                Text(p).font(.footnote).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
            }
        }
        .padding(.horizontal, 24)
        // Room for the floating back button (there's no system top bar on this page).
        .padding(.top, 64)
        .padding(.bottom, 20)
        .frame(maxWidth: .infinity)
        .background(LinearGradient(colors: [Theme.gold.opacity(0.16), .clear], startPoint: .top, endPoint: .bottom).ignoresSafeArea(edges: .top))
    }

    @ViewBuilder private func content(_ d: PersonFull) -> some View {
        let films = Set(d.filmography.filter { $0.title.type == .movie }.map(\.title.id)).count
        let series = Set(d.filmography.filter { $0.title.type == .series }.map(\.title.id)).count
        let active = PersonFacts.yearsActive(d.filmography, deathday: d.deathday, thisYear: thisYear)
        VStack(alignment: .leading, spacing: 28) {
            HStack(spacing: 0) {
                fact("\(films)", "Films")
                fact("\(series)", "Series")
                if let a = active { fact(a, "Active") }
                if let k = d.department { fact(PersonFacts.job(k) ?? k, "Known for") }
            }
            .padding(.vertical, 12)
            .background(Theme.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .padding(.horizontal, 20)

            if let bio = d.biography, !bio.isEmpty, Theme.journal {
                // Cinema Journal: the biography opens in place, with the link only when it is cut off.
                JournalExpandableText(text: bio, lines: journalWide ? 7 : 5, font: Theme.ui(journalWide ? 16 : 15), color: Theme.text.opacity(0.9), more: "Show complete biography")
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 20)
                    // iPad: a readable column rather than a line across the whole screen.
                    .journalColumn(journalWide, 720)
            } else if let bio = d.biography, !bio.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Text(bio).font(.callout).foregroundStyle(Theme.text.opacity(0.9)).lineLimit(bioOpen ? nil : 4)
                    if bio.count > 220 {
                        Button(bioOpen ? "Less" : "Read more") { withAnimation { bioOpen.toggle() } }
                            .font(.footnote.weight(.semibold)).tint(Theme.gold)
                    }
                }
                .padding(.horizontal, 20)
            }

            if !d.knownFor.isEmpty {
                VStack(alignment: .leading, spacing: 12) {
                    SectionTitle(text: "Known for")
                    ScrollView(.horizontal, showsIndicators: false) {
                        LazyHStack(alignment: .top, spacing: 12) {
                            ForEach(d.knownFor) { t in TitleLink(title: t) { PosterCard(title: t, width: 106) } }
                        }
                        .padding(.horizontal, 20)
                    }
                }
            }
            filmography(d)
        }
    }

    private func fact(_ value: String, _ label: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.headline).foregroundStyle(Theme.text).lineLimit(1).minimumScaleFactor(0.7)
            Text(label).font(.caption2).foregroundStyle(Theme.secondary)
        }
        .frame(maxWidth: .infinity)
    }

    @ViewBuilder private func filmography(_ d: PersonFull) -> some View {
        let tabs = PersonFacts.tabs(d.filmography, main: d.department)
        let current = tabs.first { $0.0 == tab } ?? tabs.first
        VStack(alignment: .leading, spacing: 12) {
            SectionTitle(text: "Filmography", subtitle: PersonFacts.count(d.filmography.count, "title"))
            if tabs.count > 1 {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack {
                        ForEach(tabs, id: \.0) { t in
                            Button { tab = t.0 } label: { Chip(text: "\(t.0) · \(t.1.count)", selected: t.0 == current?.0) }.buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 20)
                }
            }
            if let list = current?.1, !list.isEmpty {
                LazyVStack(spacing: 2) {
                    ForEach(Array(list.enumerated()), id: \.offset) { _, c in
                        TitleLink(title: c.title) { CreditRow(credit: c, thisYear: thisYear) }
                    }
                }
                .padding(.horizontal, 20)
            } else {
                Text("No titles listed on TMDB.").font(.subheadline).foregroundStyle(Theme.secondary).padding(.horizontal, 20)
            }
        }
    }
}

/// One filmography line: year in the accent colour ("Soon" for what's coming), a small cover, title and role.
struct CreditRow: View {
    let credit: PersonCredit
    let thisYear: Int
    var body: some View {
        HStack(spacing: 12) {
            // One line, and as wide as the widest label ("2026" / "Soon") at the current text size, so years line up.
            ZStack(alignment: .leading) {
                Text("0000").hidden()
                Text("Soon").hidden()
                Text(PersonFacts.yearLabel(credit.year, thisYear: thisYear)).foregroundStyle(Theme.gold)
            }
            .font(.subheadline.weight(.semibold).monospacedDigit())
            .lineLimit(1)
            .fixedSize()
            Artwork(url: credit.title.poster, fallback: credit.title.name, requestWidth: 154, maxPixels: 120)
                .frame(width: 40, height: 60)
                .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(credit.title.name).font(.subheadline.weight(.medium)).foregroundStyle(Theme.text).lineLimit(2)
                let sub = [credit.role, credit.title.type == .series ? "Series" : nil].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
                if !sub.isEmpty { Text(sub).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, 6)
        .contentShape(Rectangle())
    }
}

/// Opens a TMDB film or series: finds its IMDb id, then shows the normal details page.
struct RefDetailsView: View {
    @EnvironmentObject var app: AppModel
    let ref: TmdbRef
    @State private var title: Title?
    @State private var failed = false

    var body: some View {
        Group {
            if let t = title {
                DetailsView(title: t)
            } else if failed {
                VStack(spacing: 10) {
                    Text(ref.name).font(Theme.display(24)).foregroundStyle(Theme.text)
                    Text("This one isn't in the catalog yet, so it can't be opened or played.").foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                }
                .padding(30)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Theme.background)
            } else {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity).background(Theme.background)
            }
        }
        .toolbar(.hidden, for: .tabBar)
        .task {
            guard title == nil else { return }
            if let imdb = try? await app.tmdb.imdbId(ref), imdb.hasPrefix("tt") {
                title = Title(id: imdb, type: ref.type, name: ref.name, poster: ref.poster ?? "https://images.metahub.space/poster/medium/\(imdb)/img",
                              background: "https://images.metahub.space/background/medium/\(imdb)/img",
                              logo: "https://images.metahub.space/logo/medium/\(imdb)/img", year: ref.year)
            } else {
                failed = true
            }
        }
    }
}
