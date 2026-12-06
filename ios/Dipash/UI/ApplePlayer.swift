import SwiftUI
import AVKit

/// Apple's own player for links it can open: it brings picture-in-picture (also when you leave the app)
/// and full AirPlay video. Opened from the VLC player at the same spot; closing it hands the spot back.
struct ApplePlayerView: UIViewControllerRepresentable {
    let url: URL
    let startMs: Int64
    /// The add-on's request headers (Referer, User-Agent…), sent with every request for the video.
    var headers: [String: String] = [:]
    let onClose: @MainActor (Int64) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onClose: onClose) }

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let vc = AVPlayerViewController()
        let asset = headers.isEmpty ? AVURLAsset(url: url) : AVURLAsset(url: url, options: ["AVURLAssetHTTPHeaderFieldsKey": headers])
        let player = AVPlayer(playerItem: AVPlayerItem(asset: asset))
        player.allowsExternalPlayback = true
        vc.player = player
        vc.allowsPictureInPicturePlayback = true
        vc.canStartPictureInPictureAutomaticallyFromInline = true
        vc.delegate = context.coordinator
        context.coordinator.player = player
        if startMs > 0 { player.seek(to: CMTime(value: startMs, timescale: 1000), toleranceBefore: .zero, toleranceAfter: .zero) }
        player.play()
        return vc
    }

    func updateUIViewController(_ vc: AVPlayerViewController, context: Context) {}

    static func dismantleUIViewController(_ vc: AVPlayerViewController, coordinator: Coordinator) {
        coordinator.finish()
        vc.player?.pause()
    }

    @MainActor
    final class Coordinator: NSObject, AVPlayerViewControllerDelegate {
        let onClose: @MainActor (Int64) -> Void
        weak var player: AVPlayer?
        private var done = false
        init(onClose: @escaping @MainActor (Int64) -> Void) { self.onClose = onClose }

        func finish() {
            guard !done else { return }
            done = true
            let t = player?.currentTime().seconds ?? 0
            onClose(t.isFinite ? Int64(t * 1000) : 0)
        }

        // Keep this screen while the small window floats, so tapping it brings the video back here.
        func playerViewControllerShouldAutomaticallyDismissAtPictureInPictureStart(_ vc: AVPlayerViewController) -> Bool { false }

        func playerViewController(_ vc: AVPlayerViewController, restoreUserInterfaceForPictureInPictureStopWithCompletionHandler completion: @escaping (Bool) -> Void) {
            completion(true)
        }
    }
}

/// The AirPlay button: sends the sound to AirPlay speakers and TVs. (For the picture on a TV, use Apple's player.)
struct AirPlayButton: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let v = AVRoutePickerView()
        v.tintColor = .white
        v.activeTintColor = UIColor(Theme.gold)
        v.prioritizesVideoDevices = true
        return v
    }
    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {}
}
