import SwiftUI

/// A person's page from TMDB: photo, short biography and everything they're known for.
struct PersonView: View {
    @EnvironmentObject var app: AppModel
    let person: Person
    @State private var details: PersonDetails?
    @State private var error: String?
    @State private var showAll = false
    @State private var kind = 0   // 0 all, 1 films, 2 series

    private var columns: [GridItem] { [GridItem(.adaptive(minimum: UIDevice.current.userInterfaceIdiom == .pad ? 128 : 104), spacing: 12)] }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                HStack(alignment: .top, spacing: 16) {
                    Artwork(url: details?.person.photo ?? person.photo, fallback: person.name)
                        .frame(width: 120, height: 170)
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    VStack(alignment: .leading, spacing: 6) {
                        Text(person.name).font(Theme.display(26)).foregroundStyle(Theme.text)
                        if let k = details?.knownFor { Text(k).font(.subheadline).foregroundStyle(Theme.gold) }
                        if let b = details?.born { Text("Born \(b)").font(.footnote).foregroundStyle(Theme.secondary) }
                        if let p = details?.place { Text(p).font(.footnote).foregroundStyle(Theme.secondary) }
                    }
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 20)

                if let bio = details?.biography, !bio.isEmpty {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(bio).font(.callout).foregroundStyle(Theme.text.opacity(0.9)).lineLimit(showAll ? nil : 5)
                        Button(showAll ? "Less" : "More") { withAnimation { showAll.toggle() } }.font(.footnote.weight(.semibold))
                    }
                    .padding(.horizontal, 20)
                }

                if let d = details {
                    Picker("Show", selection: $kind) {
                        Text("All (\(d.credits.count))").tag(0)
                        Text("Films").tag(1)
                        Text("Series").tag(2)
                    }
                    .pickerStyle(.segmented)
                    .padding(.horizontal, 20)
                    let list = d.credits.filter { kind == 0 || (kind == 1 ? $0.type == .movie : $0.type == .series) }
                    LazyVGrid(columns: columns, spacing: 18) {
                        ForEach(list) { r in
                            NavigationLink(value: r) { RefPosterCard(ref: r, width: UIDevice.current.userInterfaceIdiom == .pad ? 128 : 104) }.buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 20)
                } else if let e = error {
                    Text(e).foregroundStyle(Theme.secondary).padding(.horizontal, 20)
                } else {
                    ProgressView().frame(maxWidth: .infinity).padding(.top, 30)
                }
            }
            .padding(.vertical, 16)
        }
        .background(Theme.background)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        .task {
            guard details == nil else { return }
            do { details = try await app.tmdb.person(person.id) } catch { self.error = error.localizedDescription }
        }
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
