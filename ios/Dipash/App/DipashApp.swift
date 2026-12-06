import SwiftUI
import AVFoundation

@main
struct DipashApp: App {
    @StateObject private var app = AppModel()
    @StateObject private var play = PlayCoordinator()
    @Environment(\.scenePhase) private var phase

    init() {
        // Sound keeps playing with the silent switch on, like any video app.
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(app)
                .environmentObject(play)
                .preferredColorScheme(.dark)
                .tint(Theme.gold)
                .onChange(of: phase) { _, p in if p == .active { Task { await app.syncIfDue() } } }
                .onChange(of: app.settings.dns, initial: true) { _, d in EncryptedDns.apply(d) }
        }
    }
}
