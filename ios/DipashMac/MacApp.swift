import SwiftUI
import AppKit

/// Dipash for Mac, a test version: the iPhone's models (AppModel: add-ons, debrid accounts in the Keychain, library and
/// resume places; PlayCoordinator: one-tap Play and the source list; ConnectService: Send my setup) with simple Mac
/// screens and a VLC player window. Native macOS (not Catalyst), macOS 13 or later, Intel and Apple silicon.
@main
struct DipashMacApp: App {
    @NSApplicationDelegateAdaptor(MacAppDelegate.self) private var delegate
    @StateObject private var app = AppModel()
    @StateObject private var play = PlayCoordinator()

    init() {
        CrashLog.install()
        Theme.registerFonts()
    }

    var body: some Scene {
        Window("Dipash", id: "main") {
            MacRootView()
                .environmentObject(app)
                .environmentObject(play)
                .frame(minWidth: 900, minHeight: 600)
                .preferredColorScheme(.dark)
                .tint(Theme.gold)
        }
        .defaultSize(width: 1180, height: 760)
    }
}

final class MacAppDelegate: NSObject, NSApplicationDelegate {
    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }

    /// Cmd-Q, logging out, or the last window closing: the player saves its place first.
    func applicationWillTerminate(_ notification: Notification) {
        MainActor.assumeIsolated { MacPlayerWindows.shared.appWillQuit() }
    }
}

enum MacPage: String, Hashable, CaseIterable {
    case search, continueWatching, setup, settings

    var name: String {
        switch self {
        case .search: return "Search"
        case .continueWatching: return "Continue watching"
        case .setup: return "Set up"
        case .settings: return "Settings"
        }
    }

    var icon: String {
        switch self {
        case .search: return "magnifyingglass"
        case .continueWatching: return "play.circle"
        case .setup: return "square.and.arrow.down"
        case .settings: return "gearshape"
        }
    }
}

struct MacRootView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @State private var page: MacPage? = .search
    @State private var path = NavigationPath()
    /// One-tap's 4K rule on this Mac (off: 1080p). Kept on this Mac only, so a backup or setup doesn't change it.
    @AppStorage("mac.allow4K") private var allow4K = false
    @State private var firstLook = true

    var body: some View {
        NavigationSplitView {
            List(MacPage.allCases, id: \.self, selection: $page) { p in
                Label(p.name, systemImage: p.icon).tag(p)
            }
            .navigationSplitViewColumnWidth(min: 180, ideal: 200, max: 260)
        } detail: {
            NavigationStack(path: $path) {
                pageView
                    .navigationDestination(for: Title.self) { MacDetailsView(title: $0) }
            }
        }
        .background(Theme.background)
        .onChange(of: page) { _ in path = NavigationPath() }
        .overlay {
            if let f = play.finding, play.showProgress { FindingOverlay(target: f) }
        }
        .overlay(alignment: .bottom) {
            // One-tap: while add-ons are asked, a small line at the bottom (no spinner, nothing moving).
            if play.finding != nil && !play.showProgress {
                Text(StartStep.looking.text(.video)).font(Theme.ui(13, .medium)).foregroundStyle(Theme.secondary)
                    .padding(.horizontal, 14).padding(.vertical, 8)
                    .background(Theme.surface, in: Capsule())
                    .padding(.bottom, 24)
            }
        }
        .sheet(item: $play.sourcesFor) { MacSourcesView(target: $0).environmentObject(app).environmentObject(play) }
        .onReceive(app.$settings) { s in
            guard DesktopQuality.applied(s, allow4K: allow4K) != nil else { return }
            // After the change has landed (the publisher fires before it does).
            DispatchQueue.main.async { if let c = DesktopQuality.applied(app.settings, allow4K: allow4K) { app.settings = c } }
        }
        .onChange(of: allow4K) { on in if let c = DesktopQuality.applied(app.settings, allow4K: on) { app.settings = c } }
        .onChange(of: app.settings.dns) { EncryptedDns.apply($0) }
        .task {
            MacPlayerWindows.shared.attach(app: app, play: play)
            EncryptedDns.apply(app.settings.dns)
            if firstLook {
                firstLook = false
                // Nothing to play with yet: start on Set up.
                if app.addons.isEmpty && app.connectedDebrid.isEmpty { page = .setup }
            }
            #if DEBUG
            await MacAutotest.run(app: app, play: play, page: $page, path: $path)
            #endif
        }
        .alert("Dipash", isPresented: Binding(get: { app.alert != nil }, set: { if !$0 { app.alert = nil } })) {
            Button("OK", role: .cancel) { app.alert = nil }
        } message: { Text(app.alert ?? "") }
    }

    @ViewBuilder private var pageView: some View {
        switch page ?? .search {
        case .search: MacSearchView()
        case .continueWatching: MacContinueView()
        case .setup: MacSetupView()
        case .settings: MacSettingsView()
        }
    }
}

// ---------- Search ----------

struct MacSearchView: View {
    @State private var query = ""
    @State private var movies: [Title] = []
    @State private var series: [Title] = []
    @State private var searching = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 28) {
                Text("Search").font(Theme.display(34)).foregroundStyle(Theme.text)
                TextField("Films and series", text: $query)
                    .textFieldStyle(.roundedBorder)
                    .font(Theme.ui(15))
                    .frame(maxWidth: 520)
                if searching && movies.isEmpty && series.isEmpty { ProgressView() }
                if !movies.isEmpty { MacTitleGrid(heading: "Films", titles: movies) }
                if !series.isEmpty { MacTitleGrid(heading: "Series", titles: series) }
                if !searching && movies.isEmpty && series.isEmpty && query.trimmingCharacters(in: .whitespaces).count >= 2 {
                    Text("Nothing found for \u{201C}\(query)\u{201D}").foregroundStyle(Theme.secondary)
                }
            }
            .padding(32)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(Theme.background)
        #if DEBUG
        .onAppear { if let q = MacAutotest.searchQuery, query.isEmpty { query = q } }
        #endif
        .task(id: query) {
            let q = query.trimmingCharacters(in: .whitespaces)
            guard q.count >= 2 else { movies = []; series = []; return }
            // Once typing pauses, so a search runs once per word rather than per letter.
            try? await Task.sleep(nanoseconds: 450_000_000)
            guard !Task.isCancelled else { return }
            searching = true
            async let m = try? Cinemeta.search(.movie, q)
            async let s = try? Cinemeta.search(.series, q)
            let (fm, fs) = await (m, s)
            guard !Task.isCancelled else { return }
            movies = fm ?? []
            series = fs ?? []
            searching = false
        }
    }
}

struct MacTitleGrid: View {
    let heading: String
    let titles: [Title]
    private let columns = [GridItem(.adaptive(minimum: 150, maximum: 170), spacing: 18, alignment: .top)]

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(heading).font(Theme.ui(18, .bold)).foregroundStyle(Theme.text)
            LazyVGrid(columns: columns, alignment: .leading, spacing: 22) {
                ForEach(titles) { t in
                    NavigationLink(value: t) {
                        VStack(alignment: .leading, spacing: 6) {
                            MacPoster(url: t.poster)
                            Text(t.name).font(Theme.ui(13, .semibold)).foregroundStyle(Theme.text).lineLimit(2)
                            if let y = t.year { Text(y).font(Theme.ui(12)).foregroundStyle(Theme.secondary) }
                        }
                        .frame(width: 150, alignment: .leading)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

// ---------- Continue watching ----------

struct MacContinueView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator

    var body: some View {
        let list = app.library.continueWatching
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Continue watching").font(Theme.display(34)).foregroundStyle(Theme.text)
                if list.isEmpty {
                    Text("Films and episodes you start show here, with the place you stopped. The place is shared with your other devices through backups and Send my setup.")
                        .foregroundStyle(Theme.secondary).frame(maxWidth: 560, alignment: .leading)
                }
                ForEach(list) { p in
                    HStack(spacing: 16) {
                        MacPoster(url: p.title.poster, width: 60)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(p.title.name).font(Theme.ui(15, .semibold)).foregroundStyle(Theme.text)
                            if let e = p.episodeLine { Text(e).font(Theme.ui(13)).foregroundStyle(Theme.secondary) }
                            ProgressView(value: p.fraction).tint(Theme.gold).frame(width: 220)
                            Text("\(PlayerMath.clock(p.positionMs)) of \(PlayerMath.clock(p.durationMs))").font(Theme.ui(12)).foregroundStyle(Theme.secondary)
                        }
                        Spacer()
                        Button { play.play(MacFormat.target(p), app: app) } label: { Label("Resume", systemImage: "play.fill") }
                            .buttonStyle(.borderedProminent)
                        Button("Sources") { play.showSources(MacFormat.target(p), app: app) }
                        NavigationLink(value: p.title) { Text("Page") }
                    }
                    .padding(12)
                    .background(Theme.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
            }
            .padding(32)
            .frame(maxWidth: 900, alignment: .leading)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(Theme.background)
    }
}

enum MacFormat {
    /// A Continue watching entry as something to play: "tt123:1:2" keys are episodes.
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
/// Screenshot runs only (Debug builds, the mac-check workflow): a launch argument opens a page, or plays a public test
/// video. Never in Release builds.
@MainActor
enum MacAutotest {
    /// Typed into Search when it opens (-mac-search).
    static var searchQuery: String? {
        let args = ProcessInfo.processInfo.arguments
        return args.firstIndex(of: "-mac-search").flatMap { args.indices.contains($0 + 1) ? args[$0 + 1] : nil }
    }

    static func run(app: AppModel, play: PlayCoordinator, page: Binding<MacPage?>, path: Binding<NavigationPath>) async {
        let args = ProcessInfo.processInfo.arguments
        func value(_ k: String) -> String? { args.firstIndex(of: k).flatMap { args.indices.contains($0 + 1) ? args[$0 + 1] : nil } }
        if let a = value("-mac-addon") { _ = try? await app.install(a) }
        if let p = value("-mac-page"), let wanted = MacPage(rawValue: p) { page.wrappedValue = wanted }
        // A title page (-mac-open tt…), and its source list (-mac-sources tt…): the add-ons answer as they do for anyone.
        if let id = value("-mac-open") ?? value("-mac-sources") {
            page.wrappedValue = .search
            try? await Task.sleep(nanoseconds: 500_000_000)
            let t = Title(id: id, type: .movie, name: value("-mac-name") ?? id,
                          poster: "https://images.metahub.space/poster/medium/\(id)/img",
                          background: "https://images.metahub.space/background/medium/\(id)/img")
            path.wrappedValue.append(t)
            if args.contains("-mac-sources") {
                try? await Task.sleep(nanoseconds: 3_000_000_000)
                play.showSources(PlayTarget(title: t, episode: nil), app: app)
            }
        }
        if let link = value("-mac-play"), let url = URL(string: link) {
            try? await Task.sleep(nanoseconds: 2_000_000_000)
            play.playLocal(key: "link:autotest", name: "Test video", url: url, origin: "Public test video", app: app, startMs: 20_000)
            // Paused with the controls showing for the first screenshot, what VLC reports written for the log, then
            // full screen and playing for the second.
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            MacPlayerWindows.shared.autotestSnapshot("/tmp/dipash-snapshot.png")
            try? await Task.sleep(nanoseconds: 1_000_000_000)
            MacPlayerWindows.shared.autotestPause()
            try? await Task.sleep(nanoseconds: 2_000_000_000)
            try? MacPlayerWindows.shared.autotestFacts().write(toFile: "/tmp/dipash-autotest.txt", atomically: true, encoding: .utf8)
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            MacPlayerWindows.shared.autotestFullScreenAndPlay()
        }
    }
}
#endif
