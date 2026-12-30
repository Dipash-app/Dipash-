import Foundation

/// The tall cover and the silent trailer (iPhone, iPad): the same cases as Android's SilentTrailerTest and TallCoverTest
/// (2.13.18 and 2.13.19), less the zoomed trailer (Android only, owner's decision).
func runTallTrailerTests() {
    func near(_ a: Double, _ b: Double, _ eps: Double = 0.001) -> Bool { abs(a - b) <= eps }

    // ---------- SilentTrailerTest ----------

    // Default is Wi-Fi only; Android's stored names.
    check(SilentTrailerMode.defaultMode == .wifiOnly, "default Wi-Fi only")
    check(SilentTrailerMode.parse(nil) == .wifiOnly && SilentTrailerMode.parse("nonsense") == .wifiOnly, "unknown is the default")
    check(SilentTrailerMode.parse("Always") == .always && SilentTrailerMode.parse("Off") == .off && SilentTrailerMode.parse("WifiOnly") == .wifiOnly, "Android's names")
    check(SilentTrailerMode.allCases.map(\.label) == ["Off", "Wi-Fi only", "Always"], "labels")
    check(AppSettings().silentTrailer == .wifiOnly, "settings default")

    // Stored on this device, never in backups, Send my setup or the sync file.
    do {
        var s = AppSettings(); s.silentTrailer = .always
        let data = try JSONEncoder().encode(s)
        let back = try JSONDecoder().decode(AppSettings.self, from: data)
        check(back.silentTrailer == .always, "kept in settings.json")
        let json = String(data: data, encoding: .utf8) ?? ""
        check(json.contains("\"silentTrailer\":\"Always\""), "stored by Android's name")
        let old = try JSONDecoder().decode(AppSettings.self, from: Data("{}".utf8))
        check(old.silentTrailer == .wifiOnly, "older file: default")
        let bad = try JSONDecoder().decode(AppSettings.self, from: Data("{\"silentTrailer\":\"Sometimes\"}".utf8))
        check(bad.silentTrailer == .wifiOnly, "unknown value: default")
        let portable = s.portable(base: [:])
        check(!portable.keys.contains { $0.lowercased().contains("trailer") }, "not in backups or Send my setup: \(portable.keys.sorted())")
    } catch { check(false, "settings round trip: \(error)") }

    func allowed(_ m: SilentTrailerMode, tv: Bool = false, phone: Bool = true, powerSave: Bool = false, wifi: Bool = false, lowData: Bool = false) -> Bool {
        SilentTrailer.allowed(m, tv: tv, phone: phone, powerSave: powerSave, unmeteredWifi: wifi, lowData: lowData)
    }
    check(!allowed(.off, wifi: true), "Off")
    check(allowed(.wifiOnly, wifi: true) && !allowed(.wifiOnly, wifi: false), "Wi-Fi only")
    check(allowed(.always, wifi: false), "Always")
    check(!allowed(.always, powerSave: true) && !allowed(.wifiOnly, powerSave: true, wifi: true), "Low Power Mode counts as Off")
    check(!allowed(.always, lowData: true) && !allowed(.wifiOnly, wifi: true, lowData: true), "Low Data Mode counts as Off")
    check(!allowed(.always, tv: true) && !allowed(.always, phone: false), "never on Apple TV or wide layouts")

    // A 200 point player in a 1000 point viewport.
    check(near(SilentTrailer.visibleFraction(top: 56, height: 200, viewportTop: 0, viewportBottom: 1000), 1), "fully visible")
    check(near(SilentTrailer.visibleFraction(top: -100, height: 200, viewportTop: 0, viewportBottom: 1000), 0.5), "half above")
    check(near(SilentTrailer.visibleFraction(top: -150, height: 200, viewportTop: 0, viewportBottom: 1000), 0.25), "quarter")
    check(near(SilentTrailer.visibleFraction(top: -300, height: 200, viewportTop: 0, viewportBottom: 1000), 0), "gone")
    check(near(SilentTrailer.visibleFraction(top: 900, height: 200, viewportTop: 0, viewportBottom: 1000), 0.5), "half below")
    check(near(SilentTrailer.visibleFraction(top: 0, height: 0, viewportTop: 0, viewportBottom: 1000), 0), "no height")
    // Under the status bar counts as hidden (the page starts below it).
    check(near(SilentTrailer.visibleFraction(top: 59 - 110, height: 220, viewportTop: 59, viewportBottom: 852), 0.5), "status bar is outside the viewport")

    check(SilentTrailer.mayPlay(1) && SilentTrailer.mayPlay(0.51), "more than half plays")
    check(!SilentTrailer.mayPlay(0.5) && !SilentTrailer.mayPlay(0), "half or less doesn't")
    check(SilentTrailer.bigEnough(width: 393, height: 221) && !SilentTrailer.bigEnough(width: 320, height: 180), "200 by 200")

    if let html = SilentTrailer.page("dQw4w9WgXcQ") {
        check(SilentTrailer.origin == "https://com.dipash.app" && SilentTrailer.baseURL == "https://com.dipash.app/", "origin")
        check(html.contains("https://www.youtube.com/iframe_api"), "official IFrame API")
        check(html.contains("videoId:'dQw4w9WgXcQ'"), "video id")
        check(html.contains("enablejsapi:1") && html.contains("origin:'https://com.dipash.app'"), "identifies the app")
        check(html.contains("mute:1") && html.contains("autoplay:0") && html.contains("playsinline:1"), "muted, no autoplay, inline")
        check(!html.contains("controls"), "YouTube's controls stay")
        check(!html.contains("pointer-events") && !html.contains("opacity") && !html.contains("transform"), "nothing altered")
        check(html.contains("player.unMute()") && html.contains("player.mute()"), "YouTube's own mute")
        check(html.contains("strict-origin-when-cross-origin"), "referrer policy")
    } else { check(false, "page for a good id") }
    check(SilentTrailer.page("x'});alert(1)//") == nil && SilentTrailer.page("short") == nil, "bad ids never reach the page")
    check(!SilentTrailer.validId(nil) && SilentTrailer.validId("a-b_c123XYZ") && !SilentTrailer.validId("a-b_c123XY!"), "ids")

    // Which video: TMDB's trailer first, else its first video; nothing without a valid id.
    check(SilentTrailer.pick([("aaaaaaaaaaa", "Teaser"), ("bbbbbbbbbbb", "Trailer")]) == "bbbbbbbbbbb", "the trailer")
    check(SilentTrailer.pick([("aaaaaaaaaaa", "Teaser")]) == "aaaaaaaaaaa", "else the first video")
    check(SilentTrailer.pick([]) == nil && SilentTrailer.pick([("bad", "Trailer")]) == nil, "none")

    // The bridge: only events and true/false come in.
    check(SilentTrailer.bridgeScript.contains("window.webkit.messageHandlers.dipash.postMessage"), "bridge posts to the handler")
    check(SilentTrailer.message(["e": "ready"]) == .event(.ready), "ready")
    check(SilentTrailer.message(["e": "state", "c": 1]) == .event(.state(1)), "state")
    check(SilentTrailer.message(["e": "state", "c": NSNumber(value: 0)]) == .event(.state(0)), "state as a number")
    check(SilentTrailer.message(["e": "failed", "c": "150"]) == .event(.failed), "failed")
    check(SilentTrailer.message(["e": "muted", "m": false]) == .muted(false), "muted")
    check(SilentTrailer.message("nonsense") == nil && SilentTrailer.message(["e": "other"]) == nil, "anything else is ignored")
    check(SilentTrailer.muteScript(false) == "dipashMute(false)", "unmute")
    check(SilentTrailer.opensOutside("https://www.youtube.com/watch?v=abc", mainFrame: true), "links open outside")
    check(!SilentTrailer.opensOutside("https://www.youtube.com/embed/abc", mainFrame: false), "YouTube's frame loads inside")
    check(!SilentTrailer.opensOutside("https://com.dipash.app/", mainFrame: true), "the page itself loads")
    let note = SilentTrailer.note(device: "iPhone")
    check(note.contains("YouTube receives viewing data as the page opens") && note.contains("Kept on this iPhone only"), "the setting says what YouTube receives")

    func run(_ events: [TrailerEvent]) -> TrailerPhase { events.reduce(TrailerPhase.waiting) { TrailerMachine.next($0, $1) } }
    // Still, then playing, then ended back to the still.
    check(run([.load]) == .loading && TrailerMachine.showsStill(.loading) && !TrailerMachine.playerShown(.loading), "loading hidden")
    check(run([.load, .ready]) == .cued && TrailerMachine.hasPlayer(.cued) && !TrailerMachine.playerShown(.cued) && !TrailerMachine.blursCover(.cued), "cued waits")
    check(run([.load, .ready, .state(1)]) == .cued, "playing before Show is ignored")
    check(run([.load, .ready, .show]) == .starting && TrailerMachine.blursCover(.starting), "shown")
    check(run([.show]) == .waiting, "Show alone does nothing")
    check(run([.load, .ready, .show, .state(3)]) == .starting, "buffering")
    let playing = run([.load, .ready, .show, .state(1)])
    check(playing == .playing && TrailerMachine.showsMute(playing) && !TrailerMachine.showsStill(playing), "playing")
    let ended = TrailerMachine.next(playing, .state(0))
    check(ended == .done && TrailerMachine.showsStill(ended) && !TrailerMachine.hasPlayer(ended), "ended")
    check(TrailerMachine.next(ended, .load) == .done, "once")
    // Errors leave the still.
    check(run([.load, .failed]) == .done && run([.load, .ready, .failed]) == .done && run([.load, .ready, .show, .state(1), .failed]) == .done, "errors")
    // Scrolling away or leaving stops it.
    check(TrailerMachine.next(playing, .hidden) == .done && run([.load, .ready, .hidden]) == .done && run([.load, .ready, .leave]) == .done, "hidden or left")
    check(TrailerMachine.next(playing, .leave) == .done && TrailerMachine.next(playing, .watch) == .done && run([.load, .hidden]) == .done, "watch")
    check(run([.hidden]) == .waiting && run([.leave]) == .waiting && run([.watch]) == .done, "not started yet: waits; Watch cancels")
    check(run([.load, .ready, .show, .state(1), .state(2)]) == .playing, "a pause keeps the player")
    // The back button is never over the player: it leaves before the player shows and comes back after it goes.
    check(TrailerMachine.backOnTop(.cued, showing: false) && !TrailerMachine.backOnTop(.cued, showing: true), "back leaves first")
    check(!TrailerMachine.backOnTop(.playing, showing: false) && TrailerMachine.backOnTop(.done, showing: false), "back returns after")
    check(SilentTrailer.settle == 1.5 && SilentTrailer.showAfter == 5 && SilentTrailer.backOut == 0.2 && SilentTrailer.backFadeOut < SilentTrailer.backOut, "timings")
    check(SilentTrailer.loadTimeout == 15 && SilentTrailer.startTimeout == 10, "timeouts")

    // ---------- TallCoverTest ----------

    check(TallCover.applies(tv: false, width: 393, height: 852) && TallCover.applies(tv: false, width: 360, height: 640), "upright phones")
    check(!TallCover.applies(tv: true, width: 411, height: 891), "not on TV")
    check(!TallCover.applies(tv: false, width: 820, height: 1180), "not on a full iPad")
    check(!TallCover.applies(tv: false, width: 852, height: 393) && !TallCover.applies(tv: false, width: 560, height: 500), "not landscape")
    check(TallCover.applies(tv: false, width: 320, height: 1180), "an iPad's narrow Slide Over window")

    for w in [360.0, 393, 411, 600] {
        for bar in [0.0, 20, 24, 47, 54, 59, 120] {
            let l = TallCover.layout(width: w, statusBar: bar)
            check(near(l.cover, w * TallCover.height, 0.01) && (1.0...1.1).contains(l.cover / w), "cover height \(w)")
            check(near(l.playerTop, bar, 0.01) && near(l.player, w * 9 / 16, 0.01), "player under the status bar \(w)/\(bar)")
            check(l.item >= l.player + TallCover.buttonRow - 0.01, "player and buttons fit \(w)/\(bar)")
            check(l.textFrom >= TallCover.textFromMin - 0.001, "title on the end of the fade \(w)/\(bar)")
        }
    }
    check(near(TallCover.layout(width: 411, statusBar: 48).textFrom, 0.80), "a normal phone: 80%")

    check(TallCover.pick(textless: "t", backdrop: "b", poster: "p") == TallCover.Pick(url: "t", poster: true), "textless first")
    check(TallCover.pick(textless: nil, backdrop: "b", poster: "p") == TallCover.Pick(url: "b", poster: false), "then backdrop")
    check(TallCover.pick(textless: nil, backdrop: nil, poster: "p") == TallCover.Pick(url: "p", poster: true), "then poster")
    check(TallCover.pick(textless: nil, backdrop: nil, poster: nil) == TallCover.Pick(url: nil, poster: true), "none")
    check(TallCover.Pick(url: "p", poster: true).biasY == -0.5 && TallCover.Pick(url: "b", poster: false).biasY == 0, "posters keep their top")

    let p = TallCover.window(imgW: 200, imgH: 300, boxW: 1, boxH: 1.08, biasY: TallCover.posterBias)
    check(near(p[0], 0) && near(p[2], 1) && near(p[3] - p[1], 0.72) && near(p[1], 0.07), "poster crop \(p)")
    let b = TallCover.window(imgW: 1280, imgH: 720, boxW: 1, boxH: 1.08, biasY: 0)
    check(near(b[1], 0) && near(b[3], 1) && near((b[0] + b[2]) / 2, 0.5) && near(b[2] - b[0], 0.5208), "backdrop crop \(b)")

    check(TallCover.alpha(0.2, end: 1) == 1 && TallCover.alpha(1, end: 1) == 0, "fade ends")
    check(near(TallCover.alpha(1 - TallCover.fadeLength / 2, end: 1), 0.5), "fade midpoint")
    let stops = TallCover.stops(end: 1)
    check(zip(stops, stops.dropFirst()).allSatisfy { $0.opacity - $1.opacity < 0.08 && $0.location <= $1.location }, "no step in the fade")
    check(TallCover.fadeLength >= 0.5, "long fade")
    check(stops.first?.opacity == 1 && stops.last?.opacity == 0, "stops start whole and end clear")

    func solid(_ c: UInt32, _ w: Int = 6, _ h: Int = 7) -> [UInt32] { Array(repeating: c, count: w * h) }
    // Every look's page and words, with the cover's brightest or darkest colours on the end of the fade.
    var looks: [(String, UInt32, [UInt32])] = [("classic dark", 0x0B0B0F, [0xFFFFFF, 0xB3B3B3])]
    for pal in JournalPalette.allCases { if let v = pal.values { looks.append((pal.rawValue, v.background, [v.text, Glow.ink(v.textSecondary, text: v.text)])) } }
    let covers: [UInt32] = [0xFFFFFF, 0x000000, 0xFFE45C, 0x1478C8, 0xC62828]
    for (name, bg, inks) in looks {
        let behindAll = [bg, ColorMath.mix(bg, 0x7A3AC8, 0.18)].filter { b in inks.allSatisfy { ColorMath.contrast($0, b) >= 4.5 } }
        let behind = behindAll.isEmpty ? [bg] : behindAll
        for cover in covers {
            for bar in [24.0, 48] {
                let l = TallCover.layout(width: 411, statusBar: bar)
                let fade = TallCover.guardFade(pixels: solid(cover), w: 6, h: 7, textFrom: l.textFrom, behind: behind, inks: inks)
                var need = 4.5
                for bb in behind { for i in inks { need = min(need, ColorMath.contrast(i, bb)) } }
                check(fade.worstContrast >= need - 1e-6, "\(name) on \(String(cover, radix: 16)): \(fade.worstContrast)")
                check(fade.end >= l.textFrom - 1e-9 && fade.end <= 1, "fade end in range")
                // Checked independently, row by row, sharp and darker (to the nearest step of 8 bits).
                for row in 0..<7 {
                    let y = (Double(row) + 0.5) / 7
                    if y < l.textFrom { continue }
                    let a = TallCover.alpha(y, end: fade.end)
                    for c in [cover, TallCover.darker(cover)] { for bb in behind { for i in inks {
                        check(ColorMath.contrast(i, ColorMath.mix(bb, c, a)) >= need - 1e-6, "\(name) ink on \(String(c, radix: 16)) at \(y)")
                    } } }
                }
            }
        }
    }
    let dark = TallCover.guardFade(pixels: solid(0x101014), w: 6, h: 7, textFrom: TallCover.layout(width: 411, statusBar: 48).textFrom,
                                   behind: [0x0B0B0F], inks: [0xFFFFFF])
    check(near(dark.end, 1), "a dark cover keeps the whole fade on a dark page")

    // Status bar: icons follow the cover's top.
    let sky = (0..<40).map { $0 < 8 ? UInt32(0xF4F1E8) : 0x101010 }
    if let top = TallCover.topColour(pixels: sky, w: 4, h: 10, until: 0.2, dimmed: false) {
        check(!TallCover.lightIcons(top), "a bright sky gets dark icons")
    } else { check(false, "top colour") }
    check(TallCover.lightIcons(TallCover.topColour(pixels: solid(0x203040, 4, 10), w: 4, h: 10, until: 0.2, dimmed: false) ?? 0xFFFFFF), "dark top: light icons")
    check(!TallCover.lightIcons(0xB0B0B0) && TallCover.lightIcons(0x606060), "mid grey: whichever reads better")
    let bright = TallCover.topColour(pixels: solid(0x999999, 4, 10), w: 4, h: 10, until: 0.2, dimmed: false) ?? 0
    let veiled = TallCover.topColour(pixels: solid(0x999999, 4, 10), w: 4, h: 10, until: 0.2, dimmed: true) ?? 0
    check(!TallCover.lightIcons(bright) && TallCover.lightIcons(veiled), "the trailer's veil can turn them light")
    check(TallCover.topColour(pixels: [], w: 0, h: 0, until: 0.2, dimmed: false) == nil, "no picture")
    // iOS: the status bar keeps the app's colours, so a shade behind it makes them read where the cover wants the other colour.
    check(TallCover.statusShade(top: 0x101418, iconsLight: true) == 0, "white icons on a dark top: no shade")
    check(TallCover.statusShade(top: 0xF4F1E8, iconsLight: false) == 0, "dark icons on a bright top: no shade")
    let shade = TallCover.statusShade(top: 0xF4F1E8, iconsLight: true)
    check(shade > 0 && shade <= 0.6 && ColorMath.contrast(0xFFFFFF, ColorMath.mix(0xF4F1E8, 0x000000, shade)) >= 3, "white icons on a bright sky get a dark shade (\(shade))")
    let light = TallCover.statusShade(top: 0x101418, iconsLight: false)
    check(light > 0 && ColorMath.contrast(0x000000, ColorMath.mix(0x101418, 0xFFFFFF, light)) >= 3, "dark icons on a dark top get a light shade (\(light))")

    // The glow's spots and the page, as the words see them.
    let behind = TallCover.glowBehind(bg: 0x09090D, glow: (0xC62828, 0x1478C8), dark: true, editorial: false, themeColour: nil, inks: [0xFFFFFF])
    check(behind.last == 0x09090D && behind.count > 1, "glow spots plus the page")
    check(TallCover.glowBehind(bg: 0x09090D, glow: nil, dark: true, editorial: false, themeColour: nil, inks: [0xFFFFFF]) == [0x09090D], "no glow: the page")

    // The blur: smooth, edges clamped, a flat picture stays flat.
    let flat = [UInt8](repeating: 100, count: 4 * 4 * 4)
    check(TallCover.boxBlur(rgba: flat, w: 4, h: 4) == flat, "flat stays flat")
    var dot = [UInt8](repeating: 0, count: 3 * 3 * 4); dot[4 * 4] = 225
    let blurred = TallCover.boxBlur(rgba: dot, w: 3, h: 3)
    check(blurred[0] == 25 && blurred[4 * 4] == 25, "a dot spreads evenly")
    check(TallCover.pixels(rgba: [1, 2, 3, 255], w: 1, h: 1) == [0x010203], "bytes to colours")

    // The textless poster rides in the extras request.
    let root: JSONObject = ["images": ["posters": [
        ["file_path": "/en.jpg", "iso_639_1": "en", "vote_average": 9.0, "vote_count": 50],
        ["file_path": "/none.jpg", "iso_639_1": NSNull(), "vote_average": 5.2, "vote_count": 3],
        ["file_path": "/xx.jpg", "iso_639_1": "xx", "vote_average": 5.6, "vote_count": 2],
        ["file_path": "/none2.jpg", "vote_average": 5.6, "vote_count": 9],
    ] as [Any]] as JSONObject]
    check(Tmdb.textlessPoster(root) == "https://image.tmdb.org/t/p/w780/none2.jpg", "best textless poster: \(Tmdb.textlessPoster(root) ?? "nil")")
    check(Tmdb.textlessPoster(["images": ["posters": [["file_path": "/en.jpg", "iso_639_1": "en"]] as [Any]] as JSONObject]) == nil, "only lettered posters")
    check(Tmdb.textlessPoster([:]) == nil, "no images")
}
