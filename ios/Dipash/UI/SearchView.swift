import SwiftUI

struct SearchView: View {
    @State private var query = ""
    @State private var type: TitleType = .movie
    @State private var results: [Title] = []
    @State private var searching = false
    @State private var error: String?

    private let columns = [GridItem(.adaptive(minimum: 108), spacing: 12)]

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Picker("Type", selection: $type) {
                        Text("Films").tag(TitleType.movie)
                        Text("Series").tag(TitleType.series)
                    }
                    .pickerStyle(.segmented)
                    .padding(.horizontal, 20)

                    if searching { ProgressView().frame(maxWidth: .infinity).padding(.top, 40) }
                    else if let e = error { Text(e).foregroundStyle(Theme.secondary).padding(20) }
                    else if results.isEmpty && !query.isEmpty { Text("Nothing found").foregroundStyle(Theme.secondary).padding(20) }
                    else if query.isEmpty { Text("Search films and series by name").foregroundStyle(Theme.secondary).padding(20) }

                    LazyVGrid(columns: columns, spacing: 18) {
                        ForEach(results) { t in
                            NavigationLink(value: t) { PosterCard(title: t, width: 108) }.buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 20)
                }
                .padding(.top, 8)
            }
            .background(Theme.background)
            .navigationTitle("Search")
            .searchable(text: $query, prompt: "Films and series")
            .titleDestinations()
            .task(id: "\(type.rawValue)|\(query)") { await search() }
        }
    }

    private func search() async {
        let q = query.trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { results = []; error = nil; return }
        // Wait for typing to pause; a newer keystroke cancels this one.
        try? await Task.sleep(nanoseconds: 350_000_000)
        if Task.isCancelled { return }
        searching = true
        defer { searching = false }
        do {
            let r = try await Cinemeta.search(type, q)
            if !Task.isCancelled { results = r; error = nil }
        } catch {
            if !Task.isCancelled { self.error = error.localizedDescription }
        }
    }
}
