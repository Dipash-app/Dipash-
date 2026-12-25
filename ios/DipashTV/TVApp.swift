import SwiftUI
import AVFoundation

/// Dipash for Apple TV. The same models as the iPhone app (add-ons, accounts, library, one-tap Play, VLC);
/// the screens are made for the Siri Remote and a TV across the room.
@main
struct DipashTVApp: App {
    @StateObject private var app = AppModel()
    @StateObject private var play = PlayCoordinator()
    @Environment(\.scenePhase) private var phase

    init() {
        CrashLog.install()
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        Theme.registerFonts()
    }

    var body: some Scene {
        WindowGroup {
            TVRootView()
                .environmentObject(app)
                .environmentObject(play)
                .onChange(of: phase) { _, p in
                    if p == .active { Task { await app.syncIfDue() } }
                    else if p == .background { app.connect.appBackground() }
                }
                .onChange(of: app.settings.connectOn) { _, _ in app.connect.enabledChanged() }
                .onChange(of: app.settings.dns, initial: true) { _, d in EncryptedDns.apply(d) }
        }
    }
}

/// Tabs along the top, as Apple TV apps have them.
struct TVRootView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @State private var tab = 0
    @State private var homePath = NavigationPath()
    /// Kept here, outside the tabs that a look change draws again, so Settings → Theme stays open while choosing.
    @State private var settingsPath = NavigationPath()

    var body: some View {
        let _ = Theme.apply(app.settings, systemDark: true)
        TabView(selection: $tab) {
            NavigationStack(path: $homePath) { TVHomeView() }.tabItem { Text(label("Home")) }.tag(0)
            NavigationStack { TVDiscoverView() }.tabItem { Text(label("Discover")) }.tag(1)
            NavigationStack { TVSearchView() }.tabItem { Label(label("Search"), systemImage: "magnifyingglass") }.tag(2)
            NavigationStack { TVWatchView() }.tabItem { Text(label("Watch")) }.tag(3)
            NavigationStack { TVLibraryView() }.tabItem { Text(label("Library")) }.tag(4)
            NavigationStack(path: $settingsPath) { TVSettingsView() }.tabItem { Label(label("Settings"), systemImage: "gearshape") }.tag(5)
        }
        // A new theme, accent or mode (Settings → Appearance → Theme), or the Cinema Journal turned on or off or its
        // colours changed, redraws every screen in it (as on the iPhone). The selected tab, Home's place and an open
        // Settings → Theme page are kept above, so they stay.
        .id(Theme.key)
        .tint(Theme.gold)
        // Library's "Find something" opens Discover.
        .environment(\.tvOpenTab) { tab = $0 }
        // Light palettes (Settings → Appearance → Theme, or the Journal's Paper) draw the system's parts light too;
        // everything else dark, as before.
        .preferredColorScheme(Theme.isDark ? .dark : .light)
        .background(Theme.background.ignoresSafeArea())
        .overlay {
            if let f = play.finding, play.showProgress { FindingOverlay(target: f) }
            // One-tap: while add-ons are asked, a small line at the lower centre (StartStep.looking).
            StartLabel(text: play.finding != nil && !play.showProgress ? StartStep.looking.text(.video) : nil, large: true)
                .frame(maxHeight: .infinity, alignment: .bottom).padding(.bottom, 90)
        }
        .fullScreenCover(item: $play.sourcesFor) { t in TVSourcesView(target: t) }
        // The player stays dark whatever the theme (as the iPhone's).
        .fullScreenCover(item: $play.playing) { item in TVPlayerScreen(item: item, settings: app.settings).environment(\.colorScheme, .dark) }
        .modifier(TVHandoffPrompt(connect: app.connect))
        .task {
            if CrashLog.crashedLastTime { app.alert = "Dipash closed unexpectedly last time. Settings → Last crash shows where; a photo of it helps fix it." }
        }
        #if DEBUG
        .task { await TVAutotest.run(app: app, play: play, path: $homePath) }
        #endif
        .alert("Dipash", isPresented: Binding(get: { app.alert != nil }, set: { if !$0 { app.alert = nil } })) {
            Button("OK", role: .cancel) { app.alert = nil }
        } message: { Text(app.alert ?? "") }
    }
}

extension TVRootView {
    /// The tabs' names: the classic ones, or in the Cinema Journal the Journal's words in small capitals.
    func label(_ classic: String) -> String { Theme.journal ? TVJournalPlan.tabLabel(classic) : classic }
}

/// Another device moved what it was playing here: offer to carry on (the same as the iPhone's prompt).
struct TVHandoffPrompt: ViewModifier {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @ObservedObject var connect: ConnectService

    func body(content: Content) -> some View {
        content.alert(connect.incoming.map { "Continue from \($0.fromName)?" } ?? "", isPresented: Binding(get: { connect.incoming != nil }, set: { if !$0 { connect.incoming = nil } })) {
            Button("Continue here") { if let h = connect.incoming { start(h.session) }; connect.incoming = nil }
            Button("Not now", role: .cancel) { connect.incoming = nil }
        } message: {
            Text(connect.incoming.map { "\($0.session.title), at \(TVFormat.clock($0.session.positionMs))." } ?? "")
        }
    }

    private func start(_ s: PlaybackSession) {
        guard let imdb = s.imdbId else { return }
        let parts = s.title.components(separatedBy: " · ")
        let isEp = s.season != nil
        let t = Title(id: imdb, type: isEp ? .series : .movie, name: parts.first ?? s.title,
                      poster: "https://images.metahub.space/poster/medium/\(imdb)/img",
                      background: "https://images.metahub.space/background/medium/\(imdb)/img")
        let ep = isEp ? Episode(id: s.contentId, season: s.season ?? 1, number: s.episode ?? 1, name: parts.count > 2 ? parts[2] : "Episode \(s.episode ?? 1)") : nil
        play.play(PlayTarget(title: t, episode: ep), app: app)
    }
}

/// Title and person pages, pushed from any tab's rows (registered once at each tab's root).
struct TVDestinations: ViewModifier {
    func body(content: Content) -> some View {
        content
            .navigationDestination(for: Title.self) { TVDetailsView(title: $0) }
            .navigationDestination(for: Person.self) { TVPersonView(person: $0) }
            .navigationDestination(for: CapsuleLink.self) { CapsulePage(key: $0.key) }
            .navigationDestination(for: MuseumYearLink.self) { YearInFilmView(year: $0.year) }
            .navigationDestination(for: YearLink.self) { TVYearInFilmPage(year: $0.year) }
            .navigationDestination(for: ScenesLink.self) { _ in TVScenesPage() }
            .navigationDestination(for: TVOrganiseLink.self) { _ in TVOrganiseRowsView() }
            .navigationDestination(for: TVTmdbLink.self) { _ in TVTmdbAccountView() }
            // Cinema Journal on TV (only reached with the Journal on).
            .navigationDestination(for: TVFrameLink.self) { TVFrameView(link: $0) }
            .navigationDestination(for: TVFrameListLink.self) { TVFrameListView(link: $0) }
            .navigationDestination(for: TVRabbitLink.self) { TVRabbitHoleView(link: $0) }
            .navigationDestination(for: TVPassportLink.self) { _ in TVPassportView() }
    }
}

extension View {
    func tvDestinations() -> some View { modifier(TVDestinations()) }
}

enum TVFormat {
    static func clock(_ ms: Int64) -> String {
        let s = Int(max(0, ms / 1000))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }

    /// A Continue Watching entry as something to play: "tt123:1:2" keys are episodes.
    static func target(_ p: Progress) -> PlayTarget {
        let parts = p.key.split(separator: ":")
        if parts.count == 3, let s = Int(parts[1]), let e = Int(parts[2]) {
            let name = p.episodeLine?.components(separatedBy: " · ").dropFirst().joined(separator: " · ")
            return PlayTarget(title: p.title, episode: Episode(id: p.key, season: s, number: e, name: (name?.isEmpty == false ? name : nil) ?? "Episode \(e)"))
        }
        return PlayTarget(title: p.title, episode: nil)
    }
}

#if DEBUG
/// Simulator checks only (Debug builds; Codemagic's tvos-look workflow): launch arguments open a title page or play a
/// link, so screenshots show what the TV shows. Never in TestFlight or App Store builds (Release).
@MainActor
enum TVAutotest {
    static func run(app: AppModel, play: PlayCoordinator, path: Binding<NavigationPath>) async {
        let args = ProcessInfo.processInfo.arguments
        func value(_ k: String) -> String? { args.firstIndex(of: k).flatMap { args.indices.contains($0 + 1) ? args[$0 + 1] : nil } }
        if let addon = value("-autotest-addon") { _ = try? await app.install(addon); print("AUTOTEST addon installed: \(app.addons.count)") }
        if let id = value("-autotest-open") {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            let isSeries = args.contains("-autotest-series")
            path.wrappedValue.append(Title(id: id, type: isSeries ? .series : .movie, name: id,
                                           poster: "https://images.metahub.space/poster/medium/\(id)/img",
                                           background: "https://images.metahub.space/background/medium/\(id)/img",
                                           logo: "https://images.metahub.space/logo/medium/\(id)/img"))
            print("AUTOTEST opened \(id)")
        }
        if let link = value("-autotest-play"), let url = URL(string: link) {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            play.playLocal(key: "autotest", name: "Autotest", url: url, origin: "Autotest", app: app,
                           startMs: Int64(value("-autotest-start") ?? "") ?? nil)
            print("AUTOTEST playing \(link)")
        }
        if args.contains("-autotest-crash") {
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            CrashLog.note("Autotest: crashing on purpose")
            let none: Int? = nil
            print(none!)
        }
        if let id = value("-autotest-oneTap") {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            play.play(PlayTarget(title: Title(id: id, type: .movie, name: id), episode: nil), app: app)
            print("AUTOTEST one-tap \(id)")
        }
    }
}
#endif
