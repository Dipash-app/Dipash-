import SwiftUI

struct RootView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator

    var body: some View {
        TabView {
            HomeView().tabItem { Label("Home", systemImage: "house.fill") }
            SearchView().tabItem { Label("Search", systemImage: "magnifyingglass") }
            LibraryView().tabItem { Label("Library", systemImage: "bookmark.fill") }
            SettingsView().tabItem { Label("Settings", systemImage: "gearshape.fill") }
        }
        .overlay {
            if let f = play.finding { FindingOverlay(target: f) }
        }
        .sheet(item: $play.sourcesFor) { t in SourcesView(target: t) }
        .fullScreenCover(item: $play.playing) { item in PlayerScreen(item: item) }
        .alert("Dipash", isPresented: Binding(get: { app.alert != nil }, set: { if !$0 { app.alert = nil } })) {
            Button("OK", role: .cancel) { app.alert = nil }
        } message: { Text(app.alert ?? "") }
    }
}

/// The destination for every title link, shared by all tabs.
struct TitleDestinations: ViewModifier {
    func body(content: Content) -> some View {
        content.navigationDestination(for: Title.self) { DetailsView(title: $0) }
    }
}

extension View {
    func titleDestinations() -> some View { modifier(TitleDestinations()) }
}
