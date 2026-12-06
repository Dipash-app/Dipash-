import UIKit
import AVFoundation
import MediaPlayer

/// The lock screen, Control Centre, Bluetooth buttons, AirPods and CarPlay-style remotes (Android's PlaybackService
/// and SessionPlayer). Video has no "tracks", so Next and Previous skip forward and back by the seek step, as on
/// Android. Also watches the audio route: headphones going away pause the video (VLC doesn't do this itself), and a
/// phone call pauses and resumes it.
@MainActor
final class NowPlayingBridge {
    struct Actions {
        var play: () -> Void
        var pause: () -> Void
        var toggle: () -> Void
        var skip: (_ forward: Bool) -> Void
        var seekTo: (_ ms: Int64) -> Void
        /// Headphones (or a Bluetooth speaker) went away.
        var routeLost: () -> Void
        /// Headphones came back.
        var headphonesBack: () -> Void
        var interrupted: (_ began: Bool, _ shouldResume: Bool) -> Void
    }

    private let actions: Actions
    private var targets: [(MPRemoteCommand, Any)] = []
    private var observers: [NSObjectProtocol] = []
    private var info: [String: Any] = [:]
    private var artworkTask: Task<Void, Never>?

    init(actions: Actions) { self.actions = actions }

    /// Sound keeps going with the screen locked or the silent switch on.
    func activate(seekStep: Int) {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .moviePlayback)
        try? session.setActive(true)
        let cc = MPRemoteCommandCenter.shared()
        add(cc.playCommand) { [weak self] in self?.actions.play() }
        add(cc.pauseCommand) { [weak self] in self?.actions.pause() }
        add(cc.togglePlayPauseCommand) { [weak self] in self?.actions.toggle() }
        cc.skipForwardCommand.preferredIntervals = [NSNumber(value: seekStep)]
        cc.skipBackwardCommand.preferredIntervals = [NSNumber(value: seekStep)]
        add(cc.skipForwardCommand) { [weak self] in self?.actions.skip(true) }
        add(cc.skipBackwardCommand) { [weak self] in self?.actions.skip(false) }
        add(cc.nextTrackCommand) { [weak self] in self?.actions.skip(true) }
        add(cc.previousTrackCommand) { [weak self] in self?.actions.skip(false) }
        cc.changePlaybackPositionCommand.isEnabled = true
        let seekToken = cc.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let e = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            let ms = Int64(e.positionTime * 1000)
            Task { @MainActor in self?.actions.seekTo(ms) }
            return .success
        }
        targets.append((cc.changePlaybackPositionCommand, seekToken))

        let nc = NotificationCenter.default
        observers.append(nc.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { [weak self] n in
            let raw = (n.userInfo?[AVAudioSessionRouteChangeReasonKey] as? NSNumber)?.uintValue ?? 0
            let reason = AVAudioSession.RouteChangeReason(rawValue: raw)
            let headphones = NowPlayingBridge.headphonesConnected()
            Task { @MainActor in
                if reason == .oldDeviceUnavailable { self?.actions.routeLost() }
                else if reason == .newDeviceAvailable && headphones { self?.actions.headphonesBack() }
            }
        })
        observers.append(nc.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] n in
            let raw = (n.userInfo?[AVAudioSessionInterruptionTypeKey] as? NSNumber)?.uintValue ?? 0
            let opts = (n.userInfo?[AVAudioSessionInterruptionOptionKey] as? NSNumber)?.uintValue ?? 0
            let began = AVAudioSession.InterruptionType(rawValue: raw) == .began
            let resume = AVAudioSession.InterruptionOptions(rawValue: opts).contains(.shouldResume)
            Task { @MainActor in self?.actions.interrupted(began, resume) }
        })
    }

    private func add(_ command: MPRemoteCommand, _ run: @escaping () -> Void) {
        command.isEnabled = true
        let token = command.addTarget { _ in
            Task { @MainActor in run() }
            return .success
        }
        targets.append((command, token))
    }

    nonisolated static func headphonesConnected() -> Bool {
        let kinds: [AVAudioSession.Port] = [.headphones, .bluetoothA2DP, .bluetoothHFP, .bluetoothLE, .usbAudio]
        return AVAudioSession.sharedInstance().currentRoute.outputs.contains { kinds.contains($0.portType) }
    }

    /// Title, episode line, length, place and speed. iOS moves the place along by itself from the speed.
    func update(title: String, subtitle: String?, durationMs: Int64, positionMs: Int64, rate: Double, playing: Bool) {
        info[MPMediaItemPropertyTitle] = title
        info[MPMediaItemPropertyArtist] = subtitle ?? ""
        info[MPNowPlayingInfoPropertyMediaType] = NSNumber(value: MPNowPlayingInfoMediaType.video.rawValue)
        if durationMs > 0 { info[MPMediaItemPropertyPlaybackDuration] = NSNumber(value: Double(durationMs) / 1000) }
        info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = NSNumber(value: Double(max(0, positionMs)) / 1000)
        info[MPNowPlayingInfoPropertyPlaybackRate] = NSNumber(value: playing ? rate : 0)
        info[MPNowPlayingInfoPropertyDefaultPlaybackRate] = NSNumber(value: 1.0)
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    /// The poster, once, in the background.
    func loadArtwork(_ url: URL?) {
        guard let url, artworkTask == nil else { return }
        artworkTask = Task { [weak self] in
            guard let r = try? await HTTP.send(url, timeout: 15), (200...299).contains(r.code), let image = UIImage(data: r.data) else { return }
            let art = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
            guard let self, !Task.isCancelled else { return }
            self.info[MPMediaItemPropertyArtwork] = art
            MPNowPlayingInfoCenter.default().nowPlayingInfo = self.info
        }
    }

    func deactivate() {
        artworkTask?.cancel()
        for (c, t) in targets { c.removeTarget(t) }
        targets = []
        let cc = MPRemoteCommandCenter.shared()
        let all: [MPRemoteCommand] = [cc.playCommand, cc.pauseCommand, cc.togglePlayPauseCommand, cc.skipForwardCommand, cc.skipBackwardCommand,
                                      cc.nextTrackCommand, cc.previousTrackCommand, cc.changePlaybackPositionCommand]
        for c in all { c.isEnabled = false }
        for o in observers { NotificationCenter.default.removeObserver(o) }
        observers = []
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}
