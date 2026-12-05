import SwiftUI
import AVFoundation

@main
struct DipashApp: App {
    @StateObject private var app = AppModel()
    @StateObject private var play = PlayCoordinator()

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
        }
    }
}
