import SwiftUI

/// The same five tabs as the Android app.
struct RootView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator

    var body: some View {
        TabView {
            HomeView().tabItem { Label("Home", systemImage: "house.fill") }
            DiscoverView().tabItem { Label("Discover", systemImage: "magnifyingglass") }
            WatchView().tabItem { Label("Watch", systemImage: "play.fill") }
            LibraryView().tabItem { Label("Library", systemImage: "list.bullet") }
            SettingsView().tabItem { Label("Settings", systemImage: "gearshape.fill") }
        }
        .overlay {
            if let f = play.finding { FindingOverlay(target: f) }
        }
        .sheet(item: $play.sourcesFor) { t in SourcesView(target: t) }
        .fullScreenCover(item: $play.playing) { item in PlayerScreen(item: item, settings: app.settings) }
        .alert("Dipash", isPresented: Binding(get: { app.alert != nil }, set: { if !$0 { app.alert = nil } })) {
            Button("OK", role: .cancel) { app.alert = nil }
        } message: { Text(app.alert ?? "") }
    }
}

/// The destinations for titles, people and TMDB credits, shared by all tabs.
struct TitleDestinations: ViewModifier {
    func body(content: Content) -> some View {
        content
            .navigationDestination(for: Title.self) { DetailsView(title: $0) }
            .navigationDestination(for: Person.self) { PersonView(person: $0) }
            .navigationDestination(for: TmdbRef.self) { RefDetailsView(ref: $0) }
    }
}

extension View {
    func titleDestinations() -> some View { modifier(TitleDestinations()) }
}
