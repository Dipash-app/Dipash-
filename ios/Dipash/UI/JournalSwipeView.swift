import SwiftUI
import UIKit

/// Journal design, iPhone and iPad (Android `Modifier.journalSwipe`, owner: "cant go swiping from journal to discover to
/// collection and settings"): a sideways swipe on a section page moves to the neighbouring section, and on Collection
/// to the neighbouring tab. The rules are in Core/JournalSwipe.swift; this is the touch handling.
///
/// It never fights the page:
/// - A touch that starts on anything that scrolls sideways (poster rows, carousels, chips) or on a control (a slider,
///   a switch, a text field) is left alone until the finger lifts. So a row that reaches its end stays a row: changing
///   the page takes a new swipe that starts off the row.
/// - Pages opened from a section (a title, a person, a setting's page) don't react, nor do sheets or the player.
/// - Touches that start in the 24 pt strips at the left and right edges are left to the system.
/// - Only a clearly sideways drag is claimed (at least twice as wide as tall); a mostly up-and-down drag is the page's.
/// - The page changes only after 72 pt or a fling (700 pt/s the same way).
/// UIKit's recogniser rather than a SwiftUI gesture: only UIKit can tell which view a touch began on.
struct JournalSwipeCatcher: UIViewRepresentable {
    /// Where the Journal is now; nil turns the swipe off.
    var stop: () -> JournalStop?
    /// A finished swipe: the stop to show.
    var onGo: (JournalStop) -> Void

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> CatcherView {
        let v = CatcherView()
        v.backgroundColor = .clear
        v.isUserInteractionEnabled = false
        v.coordinator = context.coordinator
        context.coordinator.catcher = v
        return v
    }

    func updateUIView(_ uiView: CatcherView, context: Context) {
        context.coordinator.stop = stop
        context.coordinator.onGo = onGo
    }

    static func dismantleUIView(_ uiView: CatcherView, coordinator: Coordinator) { coordinator.detach() }

    /// Sits behind the Journal and puts the recogniser on the screen's own view, which holds every section's page.
    final class CatcherView: UIView {
        weak var coordinator: Coordinator?
        override func didMoveToWindow() {
            super.didMoveToWindow()
            if window == nil { coordinator?.detach() } else { coordinator?.attach() }
        }
    }

    @MainActor
    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var stop: () -> JournalStop? = { nil }
        var onGo: (JournalStop) -> Void = { _ in }
        weak var catcher: UIView?
        private weak var host: UIView?
        private lazy var pan: UIPanGestureRecognizer = {
            let p = UIPanGestureRecognizer(target: self, action: #selector(onPan(_:)))
            p.maximumNumberOfTouches = 1
            p.delegate = self
            return p
        }()

        func attach() {
            guard let c = catcher else { return }
            // The nearest view controller's view: an ancestor of all four sections, but not of sheets or the player.
            var r: UIResponder? = c.next
            while let x = r, !(x is UIViewController) { r = x.next }
            guard let view = (r as? UIViewController)?.view, view !== host else { return }
            detach()
            view.addGestureRecognizer(pan)
            host = view
        }

        func detach() {
            host?.removeGestureRecognizer(pan)
            host = nil
        }

        func gestureRecognizer(_ g: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            guard let c = catcher, c.window != nil, stop() != nil else { return false }
            let p = touch.location(in: c)
            guard c.bounds.contains(p), !JournalSwipe.inEdge(x: Double(p.x), width: Double(c.bounds.width)) else { return false }
            // Walk from the touched view outwards: sideways scrollers and controls keep their touches, and a page
            // pushed on a section's stack (more than one page in its navigation controller) doesn't swipe.
            var r: UIResponder? = touch.view
            while let x = r {
                if let s = x as? UIScrollView, s.isScrollEnabled,
                   s.contentSize.width > s.bounds.width + 1 || s.alwaysBounceHorizontal { return false }
                if x is UIControl || x is UITextView { return false }
                if let n = x as? UINavigationController, n.viewControllers.count > 1 { return false }
                if x === host { break }
                r = x.next
            }
            return true
        }

        func gestureRecognizerShouldBegin(_ g: UIGestureRecognizer) -> Bool {
            guard g === pan, let c = catcher else { return false }
            let t = pan.translation(in: c)
            switch JournalSwipe.claim(dx: Double(t.x), dy: Double(t.y), slop: 0) {
            case .swipe: return true
            case .page: return false
            case .undecided:
                let v = pan.velocity(in: c)
                return JournalSwipe.claim(dx: Double(v.x), dy: Double(v.y), slop: 0) == .swipe
            }
        }

        // The page's own vertical scrolling may run alongside; sideways scrollers never got the touch (above).
        func gestureRecognizer(_ g: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }

        @objc private func onPan(_ g: UIPanGestureRecognizer) {
            guard g.state == .ended, let c = catcher else { return }
            let rtl = c.effectiveUserInterfaceLayoutDirection == .rightToLeft
            let dx = Double(g.translation(in: c).x), vx = Double(g.velocity(in: c).x)
            if let to = JournalSwipe.target(from: stop(), dx: dx, vx: vx, rtl: rtl) { onGo(to) }
        }
    }
}
