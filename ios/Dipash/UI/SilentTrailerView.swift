#if os(iOS)
import Network
import SwiftUI
import WebKit

// The tall cover and the silent trailer on an iPhone's title page (Android 2.13.18 and 2.13.19). The rules are in
// Core/TallCover.swift and Core/SilentTrailer.swift; this is the drawing, the web view and the timing. iPhone and iPad
// only: Apple TV has no web view, and its title page is unchanged.

/// Wi-Fi and Low Data Mode for "Wi-Fi only", from one path monitor started when the first title page opens (the system
/// reports only changes; nothing runs in between).
final class TrailerNetwork: @unchecked Sendable {
    static let shared = TrailerNetwork()
    private let lock = NSLock()
    private var monitor: NWPathMonitor?
    private var known: (unmeteredWifi: Bool, lowData: Bool)?

    func start() {
        lock.lock(); defer { lock.unlock() }
        guard monitor == nil else { return }
        let m = NWPathMonitor()
        m.pathUpdateHandler = { [weak self] p in
            // Wi-Fi or Ethernet that isn't marked expensive (a phone's hotspot is); Low Data Mode is "constrained".
            let wifi = p.status == .satisfied && (p.usesInterfaceType(.wifi) || p.usesInterfaceType(.wiredEthernet)) && !p.isExpensive
            self?.set((wifi, p.isConstrained))
        }
        m.start(queue: DispatchQueue(label: "dipash.trailer.path"))
        monitor = m
    }

    private func set(_ v: (Bool, Bool)) { lock.lock(); known = v; lock.unlock() }

    /// Nil until the first report.
    var current: (unmeteredWifi: Bool, lowData: Bool)? { lock.lock(); defer { lock.unlock() }; return known }

    /// Read once as a page opens (the first report comes within moments of starting).
    @MainActor static func conditions() async -> (unmeteredWifi: Bool, lowData: Bool) {
        shared.start()
        for _ in 0..<10 {
            if let c = shared.current { return c }
            try? await Task.sleep(nanoseconds: 100_000_000)
        }
        return shared.current ?? (false, false)
    }
}

/// How far the page has scrolled (0 at rest, negative going up). Only the cover layer watches it, so scrolling
/// redraws nothing else.
final class CoverScroll: ObservableObject {
    @Published private(set) var y: CGFloat = 0
    /// More than half of the player's place is inside the page's viewport (under the status bar, above the bottom).
    @Published private(set) var playerVisible = true
    private var inset: CGFloat = 0
    private var player: CGFloat = 0
    private var bottom: CGFloat = 0

    func measure(inset: CGFloat, player: CGFloat, bottom: CGFloat) {
        self.inset = inset; self.player = player; self.bottom = bottom
        update()
    }

    func set(_ v: CGFloat) {
        if v != y { y = v }
        update()
    }

    private func update() {
        guard player > 0 else { return }
        let f = SilentTrailer.visibleFraction(top: Double(inset + y), height: Double(player), viewportTop: Double(inset), viewportBottom: Double(bottom))
        let v = SilentTrailer.mayPlay(f)
        if v != playerVisible { playerVisible = v }
    }
}

/// The trailer on one title page: its phase (a finished trailer stays finished when coming back to the page), sound,
/// and what drives it (Android `TrailerState` and `TrailerDriver`).
@MainActor
final class TrailerController: ObservableObject {
    @Published private(set) var phase: TrailerPhase = .waiting
    @Published private(set) var muted = true
    /// The player is about to be shown: the back button at the top left fades out first.
    @Published private(set) var showing = false
    /// The page is on screen, in front, with the app active.
    @Published private(set) var front = false
    /// More than half of the player's place is visible (at rest it is).
    @Published private(set) var visible = true
    private var appeared = false
    private var active = false
    /// When the page came to the front (the cover's 5 seconds count from here).
    private var frontSince: Date?
    weak var webView: WKWebView?

    /// What the driver waits on; it starts again whenever one of these changes.
    var key: String { "\(phase.rawValue)|\(front)|\(visible)" }
    var backOnTop: Bool { TrailerMachine.backOnTop(phase, showing: showing) }
    var playerShown: Bool { TrailerMachine.playerShown(phase) }

    func send(_ e: TrailerEvent) {
        let n = TrailerMachine.next(phase, e)
        guard n != phase else { return }
        phase = n
        if n == .done { muted = true; showing = false; webView = nil }
    }

    func setAppeared(_ on: Bool) { appeared = on; updateFront() }
    func setActive(_ on: Bool) { active = on; updateFront() }

    private func updateFront() {
        let now = appeared && active
        guard now != front else { return }
        front = now
        if now { if phase == .waiting { frontSince = Date() } } else { send(.leave) }
    }

    func setVisible(_ v: Bool) {
        guard v != visible else { return }
        visible = v
        if !v { send(.hidden) }
    }

    func receive(_ m: SilentTrailer.Message) {
        switch m {
        case .event(let e): send(e)
        case .muted(let v): if phase == .playing { muted = v }
        }
    }

    /// The mute button: YouTube's own mute() / unMute(); the phone's volume still applies.
    func toggleSound() {
        guard phase == .playing else { return }
        muted.toggle()
        js(SilentTrailer.muteScript(muted))
    }

    private func js(_ code: String) { webView?.evaluateJavaScript(code, completionHandler: nil) }

    private func sleep(_ s: TimeInterval) async -> Bool {
        if s > 0 { try? await Task.sleep(nanoseconds: UInt64(s * 1_000_000_000)) }
        return !Task.isCancelled
    }

    /// One step of the timing, run again on every change of `key` (and cancelled by it).
    func drive() async {
        switch phase {
        case .waiting:
            // Off the critical path: only once the page is in front and has settled, and only while visible enough.
            guard front, visible, let since = frontSince else { return }
            guard await sleep(SilentTrailer.settle - Date().timeIntervalSince(since)) else { return }
            send(.load)
        case .loading:
            guard await sleep(SilentTrailer.loadTimeout) else { return }
            send(.failed)
        case .cued:
            // Ready and hidden: the cover keeps its 5 seconds in front, then the back button leaves the top left
            // before the player is shown there.
            guard front, visible, let since = frontSince else { return }
            guard await sleep(SilentTrailer.showAfter - Date().timeIntervalSince(since)) else { return }
            withAnimation(.easeOut(duration: SilentTrailer.backFadeOut)) { showing = true }
            guard await sleep(SilentTrailer.backOut) else { return }
            send(.show)
        case .starting:
            // Shown from this frame; playback is asked for only once it is on screen and more than half visible.
            guard await sleep(0.1) else { return }
            if visible { js("dipashPlay()") } else { send(.hidden); return }
            guard await sleep(SilentTrailer.startTimeout) else { return }
            send(.failed)
        case .playing, .done:
            break
        }
    }
}

/// YouTube's embedded player in the system web view, a fixed size, with nothing drawn over it. While loading it is in
/// place but hidden; YouTube is asked to play only once it is shown. Torn down when it leaves the page.
struct TrailerWebView: UIViewRepresentable {
    let controller: TrailerController
    let videoId: String
    let shown: Bool

    func makeCoordinator() -> TrailerWebCoordinator { TrailerWebCoordinator(controller: controller) }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        config.allowsPictureInPictureMediaPlayback = false
        config.userContentController.addUserScript(WKUserScript(source: SilentTrailer.bridgeScript, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        config.userContentController.add(context.coordinator, name: SilentTrailer.handler)
        let web = WKWebView(frame: .zero, configuration: config)
        web.isOpaque = true
        web.backgroundColor = .black
        web.scrollView.backgroundColor = .black
        web.scrollView.isScrollEnabled = false
        web.scrollView.bounces = false
        web.scrollView.contentInsetAdjustmentBehavior = .never
        web.navigationDelegate = context.coordinator
        web.uiDelegate = context.coordinator
        web.isHidden = !shown
        controller.webView = web
        if let html = SilentTrailer.page(videoId), let base = URL(string: SilentTrailer.baseURL) {
            // The base URL sets the Referer YouTube asks for (Android's loadDataWithBaseURL).
            web.loadHTMLString(html, baseURL: base)
        } else {
            Task { @MainActor in controller.send(.failed) }
        }
        return web
    }

    func updateUIView(_ web: WKWebView, context: Context) {
        if web.isHidden == shown { web.isHidden = !shown }
    }

    static func dismantleUIView(_ web: WKWebView, coordinator: TrailerWebCoordinator) {
        web.evaluateJavaScript("dipashStop()", completionHandler: nil)
        web.stopLoading()
        web.configuration.userContentController.removeScriptMessageHandler(forName: SilentTrailer.handler)
        web.configuration.userContentController.removeAllUserScripts()
        web.navigationDelegate = nil
        web.uiDelegate = nil
        web.loadHTMLString("", baseURL: nil)
    }
}

/// What the page reports back, and links: YouTube's links open outside the app, never inside the player.
@MainActor
final class TrailerWebCoordinator: NSObject, WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandler {
    weak var controller: TrailerController?
    init(controller: TrailerController) { self.controller = controller }

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let m = SilentTrailer.message(message.body) else { return }
        controller?.receive(m)
    }

    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction) async -> WKNavigationActionPolicy {
        let main = navigationAction.targetFrame?.isMainFrame ?? true
        if let u = navigationAction.request.url, SilentTrailer.opensOutside(u.absoluteString, mainFrame: main) {
            if u.scheme == "https" || u.scheme == "http" { _ = await UIApplication.shared.open(u) }
            return .cancel
        }
        return .allow
    }

    /// Links that ask for a new window ("Watch on YouTube") open outside the app.
    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                 for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if let u = navigationAction.request.url, u.scheme == "https" || u.scheme == "http" { UIApplication.shared.open(u) }
        return nil
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { controller?.send(.failed) }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { controller?.send(.failed) }
    /// The web view's content process ending must not take the page with it: back to the cover.
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { controller?.send(.failed) }
}

/// The page's first item over the tall cover. It keeps one height in every state, so the title and buttons under it
/// never move. With the silent trailer, YouTube's player sits at its top (directly under the status bar, full width,
/// 16:9) and the row under it holds the back button (left) and the mute button (right), on the blurred cover. Nothing
/// is drawn over any part of the player.
struct TallHeader: View {
    let layout: TallCover.Layout
    @ObservedObject var trailer: TrailerController
    let videoId: String?
    let back: () -> Void

    var body: some View {
        ZStack(alignment: .top) {
            Color.clear
            if let id = videoId, TrailerMachine.hasPlayer(trailer.phase) {
                TrailerWebView(controller: trailer, videoId: id, shown: trailer.playerShown)
                    .frame(height: layout.player)
                    .frame(maxWidth: .infinity)
                    .accessibilityLabel("Trailer")
            }
            HStack {
                // The back button comes here only while the player is shown; it leaves when the cover comes back.
                if trailer.playerShown {
                    roundButton(systemImage: "chevron.left", label: "Back", action: back)
                        .transition(.opacity)
                }
                Spacer()
                if TrailerMachine.showsMute(trailer.phase) {
                    roundButton(systemImage: trailer.muted ? "speaker.slash.fill" : "speaker.wave.2.fill",
                                label: trailer.muted ? "Turn trailer sound on" : "Turn trailer sound off") {
                        Haptics.tap()
                        trailer.toggleSound()
                    }
                }
            }
            .animation(.easeOut(duration: 0.22), value: trailer.playerShown)
            .frame(height: TallCover.buttonRow)
            .padding(.horizontal, 16)
            .padding(.top, layout.player)
        }
        .frame(maxWidth: .infinity)
        .frame(height: layout.item)
    }

    private func roundButton(systemImage: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 44, height: 44)
                .background(Color.black.opacity(0.35), in: Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

/// A small copy of the cover as the box shows it: `pixels` (`w` by `h`) for the checks, `blur` for the blurred layer.
struct CoverSample {
    let pixels: [UInt32]
    let w: Int
    let h: Int
    let blur: UIImage

    /// Cuts the picture as the box shows it (TallCover.window), 24 pixels wide; the blur is a 10-pixel copy brought up
    /// to 40 and smoothed twice (Android's coverSample), so stretching it shows no creases. Nothing is computed per frame.
    static func make(_ picture: UIImage, biasY: Double) -> CoverSample? {
        guard let cg = picture.cgImage, cg.width > 0, cg.height > 0 else { return nil }
        let win = TallCover.window(imgW: cg.width, imgH: cg.height, boxW: 1, boxH: TallCover.height, biasY: biasY)
        let rect = CGRect(x: win[0] * Double(cg.width), y: win[1] * Double(cg.height),
                          width: max(1, (win[2] - win[0]) * Double(cg.width)), height: max(1, (win[3] - win[1]) * Double(cg.height))).integral
        guard let crop = cg.cropping(to: rect) else { return nil }
        let w = TallCover.samplePx, h = Int(Double(w) * TallCover.height)
        guard let small = draw(crop, w, h) else { return nil }
        let bw = TallCover.blurPx, bh = Int(Double(bw) * TallCover.height)
        guard let tinyImage = image(draw(crop, bw, bh), bw, bh), let up = draw(tinyImage, bw * 4, bh * 4) else { return nil }
        var px = up
        for _ in 0..<2 { px = TallCover.boxBlur(rgba: px, w: bw * 4, h: bh * 4) }
        guard let blurred = image(px, bw * 4, bh * 4) else { return nil }
        return CoverSample(pixels: TallCover.pixels(rgba: small, w: w, h: h), w: w, h: h, blur: UIImage(cgImage: blurred))
    }

    /// RGBA bytes of `cg` drawn at `w` by `h` (row 0 at the top).
    private static func draw(_ cg: CGImage, _ w: Int, _ h: Int) -> [UInt8]? {
        var bytes = [UInt8](repeating: 0, count: w * h * 4)
        let ok: Bool = bytes.withUnsafeMutableBytes { buf in
            guard let ctx = CGContext(data: buf.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                                      space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            ctx.interpolationQuality = .medium
            ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
            return true
        }
        return ok ? bytes : nil
    }

    private static func image(_ bytes: [UInt8]?, _ w: Int, _ h: Int) -> CGImage? {
        guard let bytes, bytes.count >= w * h * 4, let provider = CGDataProvider(data: Data(bytes) as CFData) else { return nil }
        return CGImage(width: w, height: h, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: w * 4, space: CGColorSpaceCreateDeviceRGB(),
                       bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue), provider: provider,
                       decode: nil, shouldInterpolate: true, intent: .defaultIntent)
    }
}

/// The tall cover, a layer behind the page (never around YouTube's player): the picture cropped to fill the width and
/// the cover's height, fading into the glow with a long cosine fade, moved with the page as it scrolls. A textless
/// poster takes over (crossfading) only once its picture has loaded. While the trailer plays (`blurred`) a blurred
/// copy and a 30% black veil ease in over it. The fade's end is guarded for 4.5:1 (until checked it ends where the
/// title starts), and a soft shade behind the status bar keeps the clock readable where the cover's top needs it.
struct TallCoverLayer: View {
    let textless: String?
    let backdrop: String?
    let poster: String?
    let width: CGFloat
    let layout: TallCover.Layout
    let blurred: Bool
    /// The glow's strongest spots and the page, and the words' colours (TallCover.guardFade).
    let behind: [UInt32]
    let inks: [UInt32]
    /// The status bar's icons are white (the app's dark look).
    let iconsLight: Bool
    @ObservedObject var scroll: CoverScroll

    var body: some View {
        // Only the offset follows the scroll; the picture itself is drawn once into one layer.
        CoverPicture(textless: textless, backdrop: backdrop, poster: poster, width: width, layout: layout, blurred: blurred,
                     behind: behind, inks: inks, iconsLight: iconsLight)
            .offset(y: scroll.y)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }
}

private struct CoverPicture: View {
    let textless: String?
    let backdrop: String?
    let poster: String?
    let width: CGFloat
    let layout: TallCover.Layout
    let blurred: Bool
    let behind: [UInt32]
    let inks: [UInt32]
    let iconsLight: Bool
    @State private var base: (url: String, image: UIImage)?
    @State private var plain: (url: String, image: UIImage)?
    @State private var sample: CoverSample?
    @State private var sampledFor: String?
    @State private var fadeEnd: Double?

    private var basePick: TallCover.Pick { TallCover.pick(textless: nil, backdrop: backdrop, poster: poster) }
    private var shown: (pick: TallCover.Pick, image: UIImage)? {
        if let b = base { return (TallCover.pick(textless: b.url, backdrop: nil, poster: nil), b.image) }
        if let p = plain, p.url == basePick.url { return (basePick, p.image) }
        return nil
    }

    var body: some View {
        let height = CGFloat(layout.cover)
        let end = fadeEnd ?? min(1, layout.textFrom)
        let current = shown
        let sampleOK = sample != nil && sampledFor == current?.pick.url
        ZStack(alignment: .top) {
            if let c = current {
                cropped(c.image, biasY: c.pick.biasY, size: CGSize(width: width, height: height))
                    .id(c.pick.url ?? "")
                    .transition(.opacity)
            }
            if let s = sample, sampleOK {
                Image(uiImage: s.blur).resizable().interpolation(.high)
                    .frame(width: width, height: height)
                    .opacity(blurred ? 1 : 0)
            }
            Color.black.opacity(blurred ? TallCover.dim : 0)
            if let s = sample, sampleOK { statusShade(s) }
        }
        .frame(width: width, height: height)
        .clipped()
        .mask(LinearGradient(stops: TallCover.stops(end: end).map { Gradient.Stop(color: .black.opacity($0.opacity), location: CGFloat($0.location)) },
                             startPoint: .top, endPoint: .bottom))
        // One layer, drawn again only while something in it changes (not as the page scrolls or the video plays).
        .drawingGroup()
        .animation(.easeInOut(duration: SilentTrailer.blurEase), value: blurred)
        .animation(.easeInOut(duration: 0.6), value: fadeEnd)
        .animation(.easeInOut(duration: 0.45), value: current?.pick.url)
        .task(id: basePick.url ?? "") { await loadPlain() }
        .task(id: textless ?? "") { await loadTextless() }
        .task(id: "\(current?.pick.url ?? "")|\(behind)|\(inks)|\(layout.textFrom)") { await check(current) }
    }

    private func cropped(_ img: UIImage, biasY: Double, size: CGSize) -> some View {
        let iw = img.size.width, ih = img.size.height
        let win = TallCover.window(imgW: Int(iw * img.scale), imgH: Int(ih * img.scale), boxW: size.width, boxH: size.height, biasY: biasY)
        let scale = size.width / max(1, CGFloat(win[2] - win[0]) * iw)
        let dw = iw * scale, dh = ih * scale
        return Image(uiImage: img).resizable()
            .frame(width: dw, height: dh)
            .offset(x: -CGFloat(win[0]) * dw, y: -CGFloat(win[1]) * dh)
            .frame(width: size.width, height: size.height, alignment: .topLeading)
            .clipped()
    }

    @ViewBuilder private func statusShade(_ s: CoverSample) -> some View {
        let until = layout.statusBar > 0 ? layout.statusBar / layout.cover : 0.06
        if let top = TallCover.topColour(pixels: s.pixels, w: s.w, h: s.h, until: until, dimmed: blurred) {
            let a = TallCover.statusShade(top: top, iconsLight: iconsLight)
            if a > 0 {
                let veil: Color = iconsLight ? .black : .white
                let bar = CGFloat(max(layout.statusBar, 20))
                LinearGradient(stops: [.init(color: veil.opacity(a), location: 0), .init(color: veil.opacity(a), location: 0.6), .init(color: veil.opacity(0), location: 1)],
                               startPoint: .top, endPoint: .bottom)
                    .frame(height: bar + 20)
            }
        }
    }

    private func load(_ url: String, width: Int) async -> UIImage? {
        await ImageLoader.load(url, alt: nil, requestWidth: width, maxPixels: 1600)
    }

    private func loadPlain() async {
        guard let u = basePick.url else { plain = nil; return }
        if plain?.url == u { return }
        if let img = await load(u, width: basePick.poster ? 780 : ImageUrls.backdrop), !Task.isCancelled { plain = (u, img) }
    }

    private func loadTextless() async {
        guard let u = textless else { return }
        if base?.url == u { return }
        if let img = await load(u, width: 780), !Task.isCancelled { base = (u, img) }
    }

    /// The small copy for the blur and the checks, then where the fade may end (off the main thread).
    private func check(_ current: (pick: TallCover.Pick, image: UIImage)?) async {
        guard let c = current else { return }
        guard let s = CoverSample.make(c.image, biasY: c.pick.biasY) else { return }
        sample = s
        sampledFor = c.pick.url
        let px = s.pixels, w = s.w, h = s.h, from = layout.textFrom, spots = self.behind, words = self.inks
        let fade = await Task.detached(priority: .utility) {
            TallCover.guardFade(pixels: px, w: w, h: h, textFrom: from, behind: spots, inks: words)
        }.value
        if !Task.isCancelled { fadeEnd = fade.end }
    }
}
#endif
