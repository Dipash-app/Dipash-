import SwiftUI

/// A person's page on the TV (the iPhone's PersonView, from the same TMDB call): photo, job, dates, a facts line,
/// the biography, what they're known for, then their filmography as rows, one per department.
struct TVPersonView: View {
    @EnvironmentObject var app: AppModel
    let person: Person
    @State private var details: PersonFull?
    @State private var error: String?
    @State private var reading = false
    /// Batch E: a Wikidata photo already looked up on a title page (no request here).
    @State private var wikiPhoto: String?

    private var thisYear: Int { Calendar(identifier: .gregorian).component(.year, from: Date()) }

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 48) {
                header.padding(.horizontal, 80)
                if let d = details {
                    if !d.knownFor.isEmpty {
                        TVRow(heading: "Known for") { ForEach(d.knownFor) { TVPosterLink(title: $0) } }
                    }
                    let tabs = PersonFacts.tabs(d.filmography, main: d.department)
                    ForEach(tabs, id: \.0) { tab in
                        TVRow(heading: "\(tab.0) · \(PersonFacts.count(tab.1.count, "title"))") {
                            ForEach(Array(tab.1.enumerated()), id: \.offset) { _, c in TVCreditCard(credit: c, thisYear: thisYear) }
                        }
                    }
                    if d.filmography.isEmpty {
                        Text("No titles listed on TMDB.").foregroundStyle(Theme.secondary).padding(.horizontal, 80)
                    }
                } else if let e = error {
                    VStack(alignment: .leading, spacing: 20) {
                        Text(e).foregroundStyle(Theme.secondary)
                        Button("Try again") { error = nil; Task { await load() } }
                    }
                    .padding(.horizontal, 80)
                } else {
                    ProgressView().frame(maxWidth: .infinity)
                }
            }
            .padding(.vertical, 60)
        }
        .background(Theme.background.ignoresSafeArea())
        .task { await load() }
        .sheet(isPresented: $reading) {
            if Theme.journal {
                TVJReader(kicker: "Biography", title: details?.name ?? person.name, text: details?.biography ?? "", credit: "Biography: TMDB")
            } else {
                TVLongTextView(title: details?.name ?? person.name, text: details?.biography ?? "")
            }
        }
    }

    private var header: some View {
        HStack(alignment: .top, spacing: 60) {
            let photo = details?.photo ?? person.photo ?? wikiPhoto
            VStack(alignment: .leading, spacing: 10) {
                Artwork(url: photo, fallback: ImageUrls.initials(person.name), alignment: .top, requestWidth: 500, maxPixels: 700)
                    .frame(width: 300, height: 450)
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                if details?.photo == nil, photo?.hasPrefix("https://commons.wikimedia.org/") == true {
                    Text(WikidataQuery.photoCredit).font(.caption2).foregroundStyle(Theme.secondary)
                }
            }
            VStack(alignment: .leading, spacing: 16) {
                // Cinema Journal on TV: the job in brass small capitals over the name.
                if Theme.journal, let j = PersonFacts.job(details?.department) { TVJKicker(j) }
                Text(details?.name ?? person.name).font(Theme.display(64)).foregroundStyle(Theme.text).lineLimit(2)
                if !Theme.journal, let j = PersonFacts.job(details?.department) {
                    Text(j.uppercased()).font(.callout.weight(.semibold)).tracking(1.5).foregroundStyle(Theme.gold)
                }
                if let d = details, let l = PersonFacts.lifeLine(d.birthday, d.deathday, today: NextUp.today()) {
                    Text(l).font(.callout).foregroundStyle(Theme.secondary)
                }
                if let p = details?.place, !p.isEmpty {
                    Text(p).font(.callout).foregroundStyle(Theme.secondary)
                }
                if let d = details { Text(facts(d)).font(.callout).foregroundStyle(Theme.text.opacity(0.85)) }
                if let bio = details?.biography, !bio.isEmpty {
                    if Theme.journal {
                        journalBio(bio)
                    } else {
                        Text(bio).font(.callout).foregroundStyle(Theme.text.opacity(0.9)).lineLimit(6).frame(maxWidth: 1100, alignment: .leading)
                        if bio.count > 300 {
                            Button("Read more") { reading = true }
                        }
                    }
                }
            }
        }
        .focusSection()
    }

    /// Cinema Journal: BIOGRAPHY, the first sentence as a serif pull quote beside a brass rule, a few lines of the
    /// rest, and FULL STORY (with more than shows) opening the whole text in the reader.
    private func journalBio(_ bio: String) -> some View {
        let parts = tvjSplit(bio)
        return VStack(alignment: .leading, spacing: 12) {
            TVJKicker("Biography").padding(.top, 6)
            Text(parts.quote).font(Theme.display(30)).foregroundStyle(Theme.text).lineLimit(3)
                .padding(.leading, 20)
                .overlay(alignment: .leading) { Rectangle().fill(Theme.gold).frame(width: 3) }
            if !parts.rest.isEmpty {
                Text(parts.rest).font(Theme.ui(24)).foregroundStyle(Theme.text.opacity(0.84)).lineLimit(3)
            }
            if bio.count > 300 {
                Button { reading = true } label: { Text("FULL STORY  →") }
                    .buttonStyle(TVJButtonStyle(kind: .link))
                    .padding(.leading, -30)
            }
        }
        .frame(maxWidth: 1100, alignment: .leading)
    }

    private func facts(_ d: PersonFull) -> String {
        let films = Set(d.filmography.filter { $0.title.type == .movie }.map(\.title.id)).count
        let series = Set(d.filmography.filter { $0.title.type == .series }.map(\.title.id)).count
        var parts = [PersonFacts.count(films, "film"), PersonFacts.count(series, "series", "series")]
        if let a = PersonFacts.yearsActive(d.filmography, deathday: d.deathday, thisYear: thisYear) { parts.append("Active \(a)") }
        return parts.joined(separator: "  ·  ")
    }

    private func load() async {
        if person.photo == nil, person.id > 0 { wikiPhoto = app.wikidata.cachedPhoto(person.id) }
        guard details == nil, person.id > 0 else {
            if person.id <= 0 { error = "No page for this person." }
            return
        }
        do { details = try await app.tmdb.personFull(person.id) }
        catch { if !(error is CancellationError) { self.error = error.localizedDescription } }
    }
}

/// A person in a cast row: a portrait card that opens their page, name and role under it.
struct TVPersonCard: View {
    let person: Person
    @FocusState private var focused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            NavigationLink(value: person) {
                Artwork(url: person.photo, fallback: ImageUrls.initials(person.name), alignment: .top, requestWidth: 342, maxPixels: 500)
                    .frame(width: 200, height: 280)
            }
            .buttonStyle(.card)
            .focused($focused)
            .accessibilityLabel(person.name)
            Text(person.name).font(.callout.weight(.semibold)).foregroundStyle(focused ? Theme.text : Theme.secondary).lineLimit(1)
            if let r = person.role, !r.isEmpty { Text(r).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
        }
        .frame(width: 200, alignment: .leading)
    }
}

/// One filmography entry: the poster (opens the title), then the year and role.
struct TVCreditCard: View {
    let credit: PersonCredit
    let thisYear: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            TVPosterLink(title: credit.title, width: 200)
            Text(credit.title.name).font(.callout.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(1)
            let line = [PersonFacts.yearLabel(credit.year, thisYear: thisYear), credit.role].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
            if !line.isEmpty { Text(line).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
        }
        .frame(width: 200, alignment: .leading)
    }
}

/// Long text (a biography) to read with the remote: each paragraph takes focus in turn, so the page scrolls.
struct TVLongTextView: View {
    let title: String
    let text: String

    private var paragraphs: [String] {
        text.components(separatedBy: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
    }

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 28) {
                Text(title).font(Theme.display(52)).foregroundStyle(Theme.text)
                ForEach(Array(paragraphs.enumerated()), id: \.offset) { _, p in
                    TVParagraph(text: p)
                }
            }
            .frame(maxWidth: 1300, alignment: .leading)
            .padding(80)
        }
    }
}

private struct TVParagraph: View {
    let text: String
    @FocusState private var focused: Bool

    var body: some View {
        Text(text).font(.body).foregroundStyle(Theme.text.opacity(focused ? 1 : 0.8))
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(focused ? Theme.surface : Color.clear, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .focusable()
            .focused($focused)
    }
}
