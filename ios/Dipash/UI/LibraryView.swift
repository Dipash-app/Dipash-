import SwiftUI

struct LibraryView: View {
    @EnvironmentObject var app: AppModel
    private let columns = [GridItem(.adaptive(minimum: 108), spacing: 12)]

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 24) {
                    let cont = app.library.continueWatching
                    if !cont.isEmpty { ContinueRow(items: cont) }
                    SectionTitle(text: "Watchlist", subtitle: app.library.watchlist.isEmpty ? "Tap the bookmark on a title to keep it here" : nil)
                    LazyVGrid(columns: columns, spacing: 18) {
                        ForEach(app.library.watchlist) { t in
                            NavigationLink(value: t) { PosterCard(title: t, width: 108) }
                                .buttonStyle(.plain)
                                .contextMenu { Button("Remove from watchlist", role: .destructive) { app.toggleWatchlist(t) } }
                        }
                    }
                    .padding(.horizontal, 20)
                }
                .padding(.vertical, 12)
            }
            .background(Theme.background)
            .navigationTitle("Library")
            .titleDestinations()
        }
    }
}
