import UIKit
import VLCKit

func log(_ s: String) {
    print("PROBE " + s)
    fflush(stdout)
    NSLog("PROBE %@", s)
    let url = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("probe.txt")
    let data = ("PROBE " + s + "\n").data(using: .utf8)!
    if let h = try? FileHandle(forWritingTo: url) { h.seekToEndOfFile(); h.write(data); try? h.close() }
    else { try? data.write(to: url) }
}

@main
class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    let url = URL(string: "https://download.blender.org/durian/trailer/sintel_trailer-480p.mp4")!

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        let w = UIWindow(frame: UIScreen.main.bounds)
        let vc = UIViewController()
        vc.view.backgroundColor = .black
        w.rootViewController = vc
        w.makeKeyAndVisible()
        window = w
        let drawable = UIView(frame: vc.view.bounds)
        drawable.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        vc.view.addSubview(drawable)
        log("launched")
        Task { @MainActor in
            await self.run(label: "START20", drawable: drawable, startTime: true, seek: false)
            await self.run(label: "CONTROL_SEEK20", drawable: drawable, startTime: false, seek: true)
            log("DONE")
            exit(0)
        }
        return true
    }

    func line(_ label: String, _ i: Int, _ p: VLCMediaPlayer, _ m: VLCMedia) -> String {
        "\(label) t=\(i)s time=\(p.time.intValue) length=\(m.length.intValue) playerMediaLength=\(p.media?.length.intValue ?? -1) position=\(p.position) state=\(p.state.rawValue) playing=\(p.isPlaying)"
    }

    @MainActor
    func run(label: String, drawable: UIView, startTime: Bool, seek: Bool) async {
        let player = VLCMediaPlayer()
        player.drawable = drawable
        guard let media = VLCMedia(url: url) else { log("\(label) media nil"); return }
        media.addOption(":network-caching=1500")
        if startTime { media.addOption(":start-time=20") }
        player.media = media
        player.play()
        log("\(label) play() called")
        if seek {
            var waited = 0
            while !(player.isPlaying && player.time.intValue > 0) && waited < 150 {
                try? await Task.sleep(nanoseconds: 100_000_000)
                waited += 1
            }
            log("\(label) before seek: " + line(label, 0, player, media))
            player.time = VLCTime(int: 20000)
            log("\(label) set player.time = 20000")
        }
        for i in 0...12 {
            log(line(label, i, player, media))
            if i < 12 { try? await Task.sleep(nanoseconds: 1_000_000_000) }
        }
        player.stop()
        try? await Task.sleep(nanoseconds: 1_000_000_000)
    }
}
