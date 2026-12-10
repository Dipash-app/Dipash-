import SwiftUI

/// Batch E on the title page (iPhone and iPad): Connections, "How are these two connected?" and Behind the film.

/// "Connections" under Cast: "Also together in…" (TMDB credits of up to 8 people, fetched by themselves when the
/// section appears, owner: no tap needed; the button stays for a retry) and "From your history" (worked out on the phone from those same credits).
struct ConnectionsSection: View {
    @EnvironmentObject var app: AppModel
    let people: [Person]
    /// This title as a PersonWork key ("movie:27205"), left out of the results.
    let excludeKey: String
    let finished: [FinishedRef]
    @State private var together: [TogetherItem]?
    @State private var history: [String] = []
    @State private var loading = false
    @State private var note: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionTitle(text: "Connections")
                .task { if together == nil, !loading, note == nil { await load() } }
            VStack(alignment: .leading, spacing: 8) {
                Text("Also together in…").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                if let list = together {
                    if list.isEmpty {
                        Text("No other titles where two of these people worked together.").font(.footnote).foregroundStyle(Theme.secondary)
                    }
                } else {
                    Button { Task { await load() } } label: {
                        HStack(spacing: 8) {
                            if loading { ProgressView().controlSize(.small) } else { Image(systemName: "point.3.connected.trianglepath.dotted") }
                            Text(loading ? "Finding connections…" : "Show connections")
                        }
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 16).frame(height: 40)
                        .background(Theme.text.opacity(0.12), in: Capsule())
                        .foregroundStyle(Theme.text)
                    }
                    .buttonStyle(PressableStyle())
                    .disabled(loading)
                    if let n = note { Text(n).font(.footnote).foregroundStyle(Theme.secondary) }
                }
            }
            .padding(.horizontal, 20)
            if let list = together, !list.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    LazyHStack(alignment: .top, spacing: 12) {
                        ForEach(list, id: \.work.key) { item in
                            TitleLink(title: item.work.title) { TogetherCard(item: item) }
                        }
                    }
                    .padding(.horizontal, 20)
                }
            }
            if !history.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Text("From your history").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                    ForEach(history, id: \.self) { line in
                        Text(line).font(.footnote).foregroundStyle(Theme.secondary).fixedSize(horizontal: false, vertical: true)
                    }
                }
                .padding(.horizontal, 20)
            }
        }
        // Credits already on the phone (from an earlier tap here or elsewhere) give the history lines without a request.
        .task(id: excludeKey) { history = Connections.fromHistory(people: people, works: app.personWorks.cachedMap(people), finished: finished, excludeKey: excludeKey) }
    }

    private func load() async {
        loading = true
        note = nil
        let map = await app.personWorks.works(people, tmdb: app.tmdb)
        loading = false
        guard !map.isEmpty else { note = "Couldn’t get credits from TMDB. Try again."; return }
        together = Connections.togetherIn(people: people, works: map, excludeKey: excludeKey)
        history = Connections.fromHistory(people: people, works: map, finished: finished, excludeKey: excludeKey)
    }
}

/// Poster, title, year and the people who were in it together.
struct TogetherCard: View {
    let item: TogetherItem
    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            Artwork(url: item.work.poster, fallback: item.work.name, requestWidth: ImageUrls.poster, maxPixels: 520)
                .frame(width: 120, height: 180)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .padding(.bottom, 4)
            Text(item.work.name).font(.subheadline.weight(.medium)).foregroundStyle(Theme.text).lineLimit(1)
            if let y = item.work.year { Text(y).font(.caption).foregroundStyle(Theme.secondary) }
            Text(item.line).font(.caption2.weight(.medium)).foregroundStyle(Theme.gold).lineLimit(3).multilineTextAlignment(.leading)
        }
        .frame(width: 120, alignment: .leading)
    }
}

/// ⋯ → "How are these two connected?": pick a second title (Cinemeta search), then the people in both, or else
/// one-step links through a third title.
struct ConnectTwoSheet: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    let a: Title
    let aCast: [Person]
    let aCrew: [Person]
    let aKey: String
    @State private var query = ""
    @State private var results: [Title] = []
    @State private var searching = false
    @State private var picked: Title?
    @State private var answer: ConnectionAnswer?
    @State private var working = false
    @State private var note: String?

    var body: some View {
        NavigationStack {
            List {
                if let b = picked {
                    Section {
                        HStack(spacing: 12) {
                            Artwork(url: b.poster, fallback: b.name, requestWidth: 154, maxPixels: 160)
                                .frame(width: 44, height: 66).clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                            VStack(alignment: .leading, spacing: 2) {
                                Text("\(a.name) and \(b.name)").font(.headline)
                                if let y = b.year { Text(y).font(.caption).foregroundStyle(.secondary) }
                            }
                        }
                        Button("Pick another title") { picked = nil; answer = nil; note = nil }
                    }
                    Section {
                        if working {
                            HStack(spacing: 10) { ProgressView(); Text("Looking for a link…").foregroundStyle(.secondary) }
                        } else if let n = note {
                            Text(n).foregroundStyle(.secondary)
                        } else if let ans = answer {
                            if !ans.shared.isEmpty {
                                ForEach(ans.shared, id: \.person.id) { s in
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(Connections.sharedLine(s)).font(.body.weight(.medium))
                                        if let r = Connections.sharedRoles(s, aName: a.name, bName: b.name) {
                                            Text(r).font(.footnote).foregroundStyle(.secondary)
                                        }
                                    }
                                }
                            } else if !ans.links.isEmpty {
                                ForEach(ans.links, id: \.via.key) { l in
                                    Text(Connections.linkLine(l, aName: a.name, bName: b.name))
                                }
                            } else {
                                Text(Connections.noLink).foregroundStyle(.secondary)
                            }
                        }
                    }
                } else {
                    if searching { HStack(spacing: 10) { ProgressView(); Text("Searching…").foregroundStyle(.secondary) } }
                    ForEach(results) { r in
                        Button { pick(r) } label: {
                            HStack(spacing: 12) {
                                Artwork(url: r.poster, fallback: r.name, requestWidth: 154, maxPixels: 160)
                                    .frame(width: 40, height: 60).clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(r.name).foregroundStyle(.primary)
                                    Text([r.year, r.type == .series ? "Series" : "Film"].compactMap { $0 }.joined(separator: " · "))
                                        .font(.caption).foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                    if query.trimmingCharacters(in: .whitespaces).isEmpty {
                        Text("Search for a second title to see how it connects to \(a.name).").foregroundStyle(.secondary)
                    }
                }
            }
            .searchable(text: $query, prompt: "Second title")
            .navigationTitle("How are these two connected?")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .task(id: query) { await search() }
        }
    }

    private func search() async {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard q.count >= 2 else { results = []; return }
        try? await Task.sleep(nanoseconds: 350_000_000)
        if Task.isCancelled { return }
        searching = true
        async let films = Cinemeta.search(.movie, q)
        async let shows = Cinemeta.search(.series, q)
        let f = (try? await films) ?? [], s = (try? await shows) ?? []
        if Task.isCancelled { return }
        searching = false
        var mixed: [Title] = []
        for i in 0..<max(f.count, s.count) {
            if i < f.count { mixed.append(f[i]) }
            if i < s.count { mixed.append(s[i]) }
        }
        var seen = Set<String>()
        results = mixed.filter { $0.isImdb && $0.id != a.id && seen.insert($0.id).inserted }.prefix(20).map { $0 }
    }

    private func pick(_ b: Title) {
        picked = b
        answer = nil
        note = nil
        working = true
        Task {
            defer { working = false }
            do {
                guard let bid = try await app.tmdb.tmdbId(imdb: b.id, type: b.type) else { note = "TMDB doesn’t list this title."; return }
                let bc = try await app.tmdb.titleCredits(type: b.type, tmdbId: bid)
                let shared = Connections.shared(a: aCast + aCrew, b: bc.cast + bc.crew)
                if !shared.isEmpty { answer = ConnectionAnswer(shared: shared); return }
                // No one in both: the top 8 of each (at most 16 credit lists, cached).
                let ap = Connections.pickPeople(cast: aCast, crew: aCrew), bp = Connections.pickPeople(cast: bc.cast, crew: bc.crew)
                let works = await app.personWorks.works(ap + bp, tmdb: app.tmdb)
                answer = ConnectionAnswer(links: Connections.oneStep(aPeople: ap, bPeople: bp, works: works,
                                                                     excludeKeys: [aKey, "\(b.type.rawValue):\(bid)"]))
            } catch {
                note = "Couldn’t get credits from TMDB: \(error.localizedDescription)"
            }
        }
    }
}

/// "Behind the film": a collapsed row; one Wikidata request when it is first opened (cached 7 days).
struct BehindTheFilmRow: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.openURL) private var openURL
    let imdb: String
    @State private var open = false
    @State private var facts: FilmFacts?
    @State private var loading = false
    @State private var failed: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button { toggle() } label: {
                HStack {
                    Text("Behind the film").font(.title3.weight(.semibold)).foregroundStyle(Theme.text)
                    Spacer()
                    if loading { ProgressView().controlSize(.small) }
                    else { Image(systemName: open ? "chevron.up" : "chevron.down").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.secondary) }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if open {
                if let f = facts {
                    if f.isEmpty {
                        Text(WikidataQuery.nothing).font(.subheadline).foregroundStyle(Theme.secondary)
                    } else {
                        ForEach(f.lines, id: \.label) { l in
                            (Text(l.label + ": ").foregroundStyle(Theme.text.opacity(0.6)) + Text(l.values.joined(separator: ", ")).foregroundStyle(Theme.text))
                                .font(.subheadline).fixedSize(horizontal: false, vertical: true)
                        }
                        HStack(spacing: 16) {
                            Text("From Wikidata").font(.caption).foregroundStyle(Theme.secondary)
                            if let w = f.wikipedia, let u = URL(string: w) {
                                Button("Read on Wikipedia") { openURL(u) }.font(.caption.weight(.semibold)).tint(Theme.gold)
                            }
                        }
                        .padding(.top, 2)
                    }
                } else if let e = failed {
                    Text("Couldn’t reach Wikidata: \(e)").font(.footnote).foregroundStyle(Theme.secondary)
                    Button("Try again") { Task { await load() } }.font(.footnote.weight(.semibold)).tint(Theme.gold)
                }
            }
        }
        .padding(.horizontal, 20)
    }

    private func toggle() {
        let opening = !open
        withAnimation(.easeOut(duration: 0.2)) { open = opening }
        if opening, facts == nil, !loading { Task { await load() } }
    }

    private func load() async {
        loading = true
        failed = nil
        do { facts = try await app.wikidata.facts(imdb: imdb) } catch { failed = error.localizedDescription }
        loading = false
    }
}
