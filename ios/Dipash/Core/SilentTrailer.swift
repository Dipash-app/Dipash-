import Foundation

/// Settings → Appearance → "Silent trailer on title pages" (Android 2.13.18; iPhone and iPad here, never Apple TV).
/// Kept on this device only, like the Journal switch next to it: Portable lists settings keys one by one and leaves
/// this one out, so backups, Send my setup and the sync file never carry it. Wi-Fi only by default. Stored by
/// Android's names ("Off", "WifiOnly", "Always").
enum SilentTrailerMode: String, CaseIterable, Identifiable, Codable {
    case off = "Off", wifiOnly = "WifiOnly", always = "Always"
    var id: String { rawValue }
    var label: String {
        switch self { case .off: return "Off"; case .wifiOnly: return "Wi-Fi only"; case .always: return "Always" }
    }
    static let defaultMode = SilentTrailerMode.wifiOnly
    static func parse(_ s: String?) -> SilentTrailerMode { SilentTrailerMode(rawValue: s ?? "") ?? defaultMode }
}

/// The silent trailer at the top of a title page (Android `SilentTrailer`, 2.13.18 and 2.13.19): the studio's official
/// trailer from TMDB in YouTube's own embedded player, muted, once. These are the pure rules; the web view is in
/// UI/SilentTrailerView.swift (iPhone and iPad only: Apple TV has no web view).
///
/// YouTube's rules it follows (Required Minimum Functionality, Developer Policies, Player Parameters):
/// - the official IFrame player in the system's web view, identified by the Referer (the page is loaded with
///   `origin` as its base URL) and the `origin` player parameter with `enablejsapi=1`;
/// - YouTube's own controls, links and branding stay (no `controls=0`); nothing of ours is drawn over the player;
/// - playback starts only once the player is on screen and more than half of it is visible (`mayPlay`);
/// - at least 200 by 200 points (`bigEnough`).
///
/// Android's opt-in "Zoomed trailer" (which knowingly departs from those rules) is not here: the owner kept it Android only.
enum SilentTrailer {
    /// The page's base URL and the `origin` parameter: the app's id as a fully qualified URL, as YouTube suggests.
    static let origin = "https://com.dipash.app"
    /// The base URL the page is loaded with (the Referer YouTube reads), as Android's loadDataWithBaseURL.
    static let baseURL = origin + "/"

    /// The page settles (Play's sources are already being fetched) before the hidden player starts loading.
    static let settle: TimeInterval = 1.5
    /// The cover shows for this long after the page comes to the front; only then does the player take over.
    static let showAfter: TimeInterval = 5.0
    /// The back button leaves the top left this long before the player is shown there (it must never be over it).
    static let backOut: TimeInterval = 0.2
    /// The top back button's fade-out, shorter than `backOut`, so it is gone before the player shows.
    static let backFadeOut: TimeInterval = 0.15
    /// The cover easing into its blurred, darker copy (and back).
    static let blurEase: TimeInterval = 0.7
    /// No "ready" from YouTube in this time: the cover stays.
    static let loadTimeout: TimeInterval = 15
    /// Ready but not playing in this time (e.g. YouTube held it back): the cover comes back.
    static let startTimeout: TimeInterval = 10

    /// YouTube video ids are 11 URL-safe characters; anything else never reaches the page.
    static func validId(_ id: String?) -> Bool {
        guard let id, id.count == 11 else { return false }
        return id.unicodeScalars.allSatisfy { s in
            (s >= "A" && s <= "Z") || (s >= "a" && s <= "z") || (s >= "0" && s <= "9") || s == "_" || s == "-"
        }
    }

    /// Which video: the studio's trailer from TMDB (the first "Trailer", else the first video), as Android's
    /// `officialTrailer(videos, null)`. The catalogue's trailer is not used. Nil without a valid id.
    static func pick(_ videos: [(key: String, type: String)]) -> String? {
        let key = videos.first(where: { $0.type == "Trailer" })?.key ?? videos.first?.key
        return validId(key) ? key : nil
    }

    /// Whether a trailer may play on this page now. Never on Apple TV or outside the tall cover (`phone` false), never
    /// in Low Power Mode (Android: battery saver) or Low Data Mode (iOS only: the user asked apps to use less data).
    /// "Wi-Fi only" means Wi-Fi or Ethernet that isn't marked expensive (a phone's hotspot counts as mobile data).
    static func allowed(_ mode: SilentTrailerMode, tv: Bool, phone: Bool, powerSave: Bool, unmeteredWifi: Bool, lowData: Bool = false) -> Bool {
        if tv || !phone || powerSave || lowData { return false }
        switch mode {
        case .off: return false
        case .wifiOnly: return unmeteredWifi
        case .always: return true
        }
    }

    /// How much of a player `height` tall at `top` is inside the viewport, 0 to 1.
    static func visibleFraction(top: Double, height: Double, viewportTop: Double, viewportBottom: Double) -> Double {
        guard height > 0 else { return 0 }
        let shown = min(height, max(0, min(top + height, viewportBottom) - max(top, viewportTop)))
        return shown / height
    }

    /// YouTube: no automatic playback until more than half of the player is visible. Half or less hidden stops it.
    static func mayPlay(_ fraction: Double) -> Bool { fraction > 0.5 }

    /// YouTube: the player's viewport must be at least 200 by 200 (CSS pixels, which are points on iPhone and iPad).
    static func bigEnough(width: Double, height: Double) -> Bool { width >= 200 && height >= 200 }

    /// The player parameters, as JavaScript values (Android's, normal mode). No `controls=0`: YouTube's controls stay.
    /// `fs=0` (YouTube's own parameter) leaves out the full-screen button, which the embedded page can't honour.
    static let playerVars: [(String, String)] = [
        ("autoplay", "0"), ("mute", "1"), ("playsinline", "1"), ("enablejsapi", "1"),
        ("origin", "'\(origin)'"), ("fs", "0"), ("rel", "0"),
    ]

    /// The page the web view loads (with `baseURL`, which sets the Referer), the same page as Android's. The IFrame API
    /// builds the player at the page's full size; it starts muted and doesn't autoplay by itself: the app calls
    /// `dipashPlay()` once the player is visible. Nil for a bad id.
    static func page(_ videoId: String) -> String? {
        guard validId(videoId) else { return nil }
        let vars = playerVars.map { "\($0.0):\($0.1)" }.joined(separator: ",")
        return """
<!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body{margin:0;padding:0;width:100%;height:100%;overflow:hidden;background:#000}#player{display:block;width:100%;height:100%;border:0}</style>
</head><body><div id="player"></div>
<script>
var player=null,ready=false,lastMuted=true;
function onYouTubeIframeAPIReady(){
 player=new YT.Player('player',{width:'100%',height:'100%',videoId:'\(videoId)',
  playerVars:{\(vars)},
  events:{
   onReady:function(){ready=true;player.mute();Dipash.ready();},
   onStateChange:function(e){Dipash.state(e.data);},
   onError:function(e){Dipash.failed(String(e.data));}
  }});
 setInterval(function(){if(!ready)return;var m=player.isMuted();if(m!==lastMuted){lastMuted=m;Dipash.muted(m);}},700);
}
function dipashPlay(){if(ready){player.playVideo();}}
function dipashMute(m){if(!ready)return;if(m){player.mute();}else{player.unMute();}lastMuted=m;}
function dipashStop(){if(ready){player.stopVideo();}}
</script>
<script src="https://www.youtube.com/iframe_api" onerror="Dipash.failed('load')"></script>
</body></html>
"""
    }

    /// The name of the web view's message handler.
    static let handler = "dipash"

    /// Run before the page (WKUserScript at document start): Android's `Dipash` JavaScript interface, posting to the
    /// app's message handler. Only numbers, YouTube's error codes and true/false come back; nothing goes out.
    static let bridgeScript = """
window.Dipash={
 ready:function(){window.webkit.messageHandlers.\(handler).postMessage({e:'ready'});},
 state:function(c){window.webkit.messageHandlers.\(handler).postMessage({e:'state',c:Number(c)});},
 failed:function(c){window.webkit.messageHandlers.\(handler).postMessage({e:'failed',c:String(c)});},
 muted:function(m){window.webkit.messageHandlers.\(handler).postMessage({e:'muted',m:!!m});}
};
"""

    /// What the page reported, from a message's body.
    enum Message: Equatable {
        case event(TrailerEvent)
        case muted(Bool)
    }

    static func message(_ body: Any) -> Message? {
        guard let o = body as? [String: Any], let e = o["e"] as? String else { return nil }
        switch e {
        case "ready": return .event(.ready)
        case "failed": return .event(.failed)
        case "state":
            if let n = o["c"] as? Int { return .event(.state(n)) }
            if let d = o["c"] as? Double { return .event(.state(Int(d))) }
            if let n = o["c"] as? NSNumber { return .event(.state(n.intValue)) }
            return nil
        case "muted":
            if let b = o["m"] as? Bool { return .muted(b) }
            if let n = o["m"] as? NSNumber { return .muted(n.boolValue) }
            return nil
        default: return nil
        }
    }

    /// The mute button's call: YouTube's own mute() / unMute().
    static func muteScript(_ muted: Bool) -> String { "dipashMute(\(muted))" }

    /// Links in the player (title, logo, "Watch on YouTube") open outside the app; only the page itself and the frames
    /// inside it load here. `mainFrame`: the navigation is for the page itself (not YouTube's frame inside it).
    static func opensOutside(_ url: String, mainFrame: Bool) -> Bool {
        guard mainFrame else { return false }
        if url.hasPrefix(origin) || url == "about:blank" { return false }
        return true
    }

    /// The Settings text, as Android's (battery saver is Low Power Mode on iPhone and iPad; Low Data Mode also counts
    /// as Off here).
    static func note(device: String) -> String {
        "Plays the studio's official trailer once, without sound, at the top of a title page, in YouTube's own player. "
            + "A button under it turns the sound on. When a trailer plays by itself, YouTube receives viewing data as the page opens. "
            + "Never in Low Power Mode or Low Data Mode. Wi-Fi only skips mobile data and hotspots. Kept on this \(device) only."
    }
}

/// Where the trailer is on the page. `loading` and `cued` have a hidden player (laid out, not drawn) while the cover
/// shows; `cued` waits for the cover's 5 seconds. Only `playing` shows the mute button; `done` lasts for this visit.
enum TrailerPhase: String, Equatable { case waiting, loading, cued, starting, playing, done }

enum TrailerEvent: Equatable {
    /// Settled, allowed, and more than half of the player visible: build the (hidden) player.
    case load
    /// YouTube's onReady.
    case ready
    /// The cover's 5 seconds are over (and more than half of the player is visible): show the player.
    case show
    /// YouTube's onStateChange: -1 unstarted, 0 ended, 1 playing, 2 paused, 3 buffering, 5 cued.
    case state(Int)
    /// YouTube's onError (region block, embedding off, removed…), the page failing to load, or a timeout.
    case failed
    /// Half or more of the player scrolled out of view.
    case hidden
    /// The page went to the background or another screen opened on top.
    case leave
    /// Watch (one-tap Play) was pressed.
    case watch
}

/// Android's `TrailerMachine`.
enum TrailerMachine {
    static func next(_ p: TrailerPhase, _ e: TrailerEvent) -> TrailerPhase {
        if p == .done { return .done }
        switch e {
        case .watch, .failed: return .done
        // Not started yet: nothing to stop; it may still start once the page is back and settled.
        case .leave, .hidden: return p == .waiting ? p : .done
        case .load: return p == .waiting ? .loading : p
        case .ready: return p == .loading ? .cued : p
        case .show: return p == .cued ? .starting : p
        case .state(let c):
            if c == 0 { return .done }
            if c == 1 { return p == .starting ? .playing : p }
            return p
        }
    }

    /// The cover shows sharp, with nothing over it but the back button (no player is shown).
    static func showsStill(_ p: TrailerPhase) -> Bool { !playerShown(p) }
    /// A web view exists (it is torn down in every other phase).
    static func hasPlayer(_ p: TrailerPhase) -> Bool { p == .loading || p == .cued || p == .starting || p == .playing }
    /// The cover behind is blurred and darker: exactly while the player is shown.
    static func blursCover(_ p: TrailerPhase) -> Bool { playerShown(p) }
    /// The web view is shown (in loading and cued it is laid out but hidden, under nothing).
    static func playerShown(_ p: TrailerPhase) -> Bool { p == .starting || p == .playing }
    static func showsMute(_ p: TrailerPhase) -> Bool { p == .playing }
    /// The back button may float at the top left: no player is shown there and none is about to be.
    static func backOnTop(_ p: TrailerPhase, showing: Bool) -> Bool { !showing && !playerShown(p) }
}
