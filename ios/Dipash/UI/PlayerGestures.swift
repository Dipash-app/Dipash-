import SwiftUI
import UIKit

/// What the gesture layer asks of the player.
@MainActor
protocol PlayerGestureHandler: AnyObject {
    var gestureConfig: PlayerGestureConfig { get }
    var isLocked: Bool { get }
    func gestureTap()
    func gestureDoubleTap(forward: Bool)
    /// `delta` is a fraction of the screen height; positive means up.
    func gestureBrightness(_ delta: Double)
    func gestureVolume(_ delta: Double)
    func gestureEnd()
    /// The whole swipe so far, as a fraction of the width (negative = back).
    func gestureSeekDrag(_ dxFraction: Double)
    func gestureSeekCommit(_ commit: Bool)
    func gestureHold(_ start: Bool)
    func gesturePinch(scale: Double, panX: Double, panY: Double)
    func gesturePinchEnd()
    func gestureTwoFingerTap()
    func gestureThreeFingerTap()
    func gestureSwipeDown()
}

/// Which gestures are on (Settings → Player). Tap is always on.
struct PlayerGestureConfig {
    var doubleTap = true
    var swipeSeek = true
    var holdBoost = true
    var brightnessVolume = true
    var pinchZoom = true
    var twoFingerTap = true
    var threeFingerTap = true
    var swipeDown = false
}

#if os(iOS)
/// The touch layer under the controls, as on Android (GestureLayer.kt): tap shows the controls, double-tap left/right
/// seeks (more taps keep seeking), a sideways swipe scrubs, holding plays at 2×, vertical swipes on the left/right
/// half change brightness/volume, pinch zooms and pans the picture, a two-finger tap pauses, a three-finger tap
/// turns subtitles on or off, and a downward swipe in the middle third does the chosen action.
/// UIKit recognisers rather than SwiftUI gestures: they tell taps, holds, swipes and pinches apart reliably.
struct PlayerGestureLayer: UIViewRepresentable {
    let handler: PlayerGestureHandler

    func makeCoordinator() -> Coordinator { Coordinator(handler: handler) }

    func makeUIView(context: Context) -> UIView {
        let v = UIView()
        v.backgroundColor = .clear
        v.isMultipleTouchEnabled = true
        context.coordinator.install(on: v)
        return v
    }

    func updateUIView(_ uiView: UIView, context: Context) { context.coordinator.handler = handler }

    static func dismantleUIView(_ uiView: UIView, coordinator: Coordinator) { coordinator.cancelPendingTap() }

    @MainActor
    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        weak var handler: PlayerGestureHandler?
        private weak var view: UIView?
        private var taps = TapTracker()
        private var pendingTap: Task<Void, Never>?
        private var longPress: UILongPressGestureRecognizer?

        private enum Mode { case none, brightness, volume, seek, swipeDown, ignored }
        private var mode = Mode.none
        private var lastPan = CGPoint.zero
        private var holding = false
        private var lastPinchCentre = CGPoint.zero
        private var pinching = false

        init(handler: PlayerGestureHandler) { self.handler = handler }

        func install(on v: UIView) {
            view = v
            let tap = UITapGestureRecognizer(target: self, action: #selector(onTap(_:)))
            tap.numberOfTouchesRequired = 1
            tap.delegate = self
            v.addGestureRecognizer(tap)

            let two = UITapGestureRecognizer(target: self, action: #selector(onTwoFingerTap(_:)))
            two.numberOfTouchesRequired = 2
            v.addGestureRecognizer(two)

            let three = UITapGestureRecognizer(target: self, action: #selector(onThreeFingerTap(_:)))
            three.numberOfTouchesRequired = 3
            v.addGestureRecognizer(three)

            let pan = UIPanGestureRecognizer(target: self, action: #selector(onPan(_:)))
            pan.maximumNumberOfTouches = 1
            pan.delegate = self
            v.addGestureRecognizer(pan)

            let hold = UILongPressGestureRecognizer(target: self, action: #selector(onHold(_:)))
            hold.minimumPressDuration = 0.5
            hold.allowableMovement = 12
            hold.delegate = self
            v.addGestureRecognizer(hold)
            longPress = hold

            let pinch = UIPinchGestureRecognizer(target: self, action: #selector(onPinch(_:)))
            pinch.delegate = self
            v.addGestureRecognizer(pinch)
        }

        func cancelPendingTap() { pendingTap?.cancel(); pendingTap = nil }

        private var now: Int64 { Int64(ProcessInfo.processInfo.systemUptime * 1000) }

        // While seeking in a row, a hold must not start 2× between taps; nothing but taps while locked.
        func gestureRecognizerShouldBegin(_ g: UIGestureRecognizer) -> Bool {
            guard let h = handler else { return false }
            if g is UITapGestureRecognizer { return true }
            if h.isLocked { return false }
            let c = h.gestureConfig
            if g === longPress { return c.holdBoost && !taps.streaking(now) }
            if g is UIPinchGestureRecognizer { return c.pinchZoom }
            return true
        }

        @objc private func onTap(_ g: UITapGestureRecognizer) {
            guard let h = handler, let v = view, g.state == .ended else { return }
            if h.isLocked || !h.gestureConfig.doubleTap { taps.reset(); cancelPendingTap(); h.gestureTap(); return }
            let forward = g.location(in: v).x > v.bounds.width / 2
            switch taps.onTap(now, forward: forward) {
            case .wait:
                cancelPendingTap()
                pendingTap = Task { @MainActor [weak self] in
                    try? await Task.sleep(nanoseconds: UInt64(TapTracker.doubleMs) * 1_000_000)
                    // Still here means the wait is over with no second tap.
                    guard let self, !Task.isCancelled else { return }
                    if self.taps.confirmSingle(Int64.max) { self.handler?.gestureTap() }
                }
            case .seek(let f):
                cancelPendingTap()
                h.gestureDoubleTap(forward: f)
            }
        }

        @objc private func onTwoFingerTap(_ g: UITapGestureRecognizer) {
            guard let h = handler, g.state == .ended, !h.isLocked, h.gestureConfig.twoFingerTap else { return }
            h.gestureTwoFingerTap()
        }

        @objc private func onThreeFingerTap(_ g: UITapGestureRecognizer) {
            guard let h = handler, g.state == .ended, !h.isLocked, h.gestureConfig.threeFingerTap else { return }
            h.gestureThreeFingerTap()
        }

        @objc private func onPan(_ g: UIPanGestureRecognizer) {
            guard let h = handler, let v = view else { return }
            let size = v.bounds.size
            guard size.width > 0, size.height > 0 else { return }
            let t = g.translation(in: v)
            switch g.state {
            case .began:
                let start = CGPoint(x: g.location(in: v).x - t.x, y: g.location(in: v).y - t.y)
                let c = h.gestureConfig
                // Swipes from the very edges belong to the system (Control Centre, Home, notifications).
                let edgeY = start.y < size.height * 0.08 || start.y > size.height * 0.92
                let edgeX = start.x < size.width * 0.04 || start.x > size.width * 0.96
                let middle = start.x > size.width / 3 && start.x < size.width * 2 / 3
                if edgeY || edgeX || holding { mode = .ignored }
                else if abs(t.x) > abs(t.y) { mode = c.swipeSeek ? .seek : .ignored }
                else if c.swipeDown && middle { mode = t.y > 0 ? .swipeDown : .ignored }
                else if !c.brightnessVolume { mode = .ignored }
                else { mode = start.x < size.width / 2 ? .brightness : .volume }
                lastPan = .zero
                fallthrough
            case .changed:
                let dy = Double(lastPan.y - t.y) / Double(size.height) * 1.4
                lastPan = t
                switch mode {
                case .brightness: h.gestureBrightness(dy)
                case .volume: h.gestureVolume(dy)
                case .seek: h.gestureSeekDrag(Double(t.x / size.width))
                default: break
                }
            case .ended, .cancelled, .failed:
                let commit = g.state == .ended
                switch mode {
                case .brightness, .volume: h.gestureEnd()
                case .seek: h.gestureSeekCommit(commit)
                case .swipeDown: if commit && SwipeDownAction.counts(dy: Double(t.y), height: Double(size.height)) { h.gestureSwipeDown() }
                default: break
                }
                mode = .none
            default: break
            }
        }

        @objc private func onHold(_ g: UILongPressGestureRecognizer) {
            guard let h = handler else { return }
            switch g.state {
            case .began: holding = true; h.gestureHold(true)
            case .ended, .cancelled, .failed: if holding { holding = false; h.gestureHold(false) }
            default: break
            }
        }

        @objc private func onPinch(_ g: UIPinchGestureRecognizer) {
            guard let h = handler, let v = view else { return }
            let centre = g.location(in: v)
            switch g.state {
            case .began:
                lastPinchCentre = centre
                pinching = true
            case .changed:
                // Two fingers: the centre moving pans, the spread zooms.
                let panX = Double(centre.x - lastPinchCentre.x), panY = Double(centre.y - lastPinchCentre.y)
                lastPinchCentre = centre
                h.gesturePinch(scale: Double(g.scale), panX: g.numberOfTouches >= 2 ? panX : 0, panY: g.numberOfTouches >= 2 ? panY : 0)
                g.scale = 1
            case .ended, .cancelled, .failed:
                if pinching { pinching = false; h.gesturePinchEnd() }
            default: break
            }
        }
    }
}
#endif
