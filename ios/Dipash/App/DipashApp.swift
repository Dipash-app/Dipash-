import SwiftUI
import AVFoundation

@main
struct DipashApp: App {
    @UIApplicationDelegateAdaptor(DipashAppDelegate.self) private var appDelegate
    @StateObject private var app = AppModel()
    @StateObject private var play = PlayCoordinator()
    @Environment(\.scenePhase) private var phase

    init() {
        CrashLog.install()
        // Sound keeps playing with the silent switch on, like any video app.
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(app)
                .environmentObject(play)
                .environmentObject(app.downloads)
                .preferredColorScheme(app.settings.forcedDark(phone: Theme.journalDevice).map { $0 ? ColorScheme.dark : ColorScheme.light })
                .tint(Theme.gold)
                .onChange(of: phase) { _, p in
                    if p == .active { Task { await app.syncIfDue() } }
                    else if p == .background { app.connect.appBackground() }
                }
                .onChange(of: app.settings.connectOn) { _, _ in app.connect.enabledChanged() }
                .onChange(of: app.settings.dns, initial: true) { _, d in EncryptedDns.apply(d) }
                // An add-on page's Install button: ask before adding (InstallLink).
                .onOpenURL { url in
                    if let m = InstallLink.manifestUrl(url.absoluteString) { app.installLink = m }
                }
                .sheet(isPresented: Binding(get: { app.installLink != nil }, set: { if !$0 { app.installLink = nil } })) {
                    if let m = app.installLink { InstallLinkSheet(url: m).environmentObject(app) }
                }
        }
    }
}
