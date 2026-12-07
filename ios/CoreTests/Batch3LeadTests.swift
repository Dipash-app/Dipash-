import Foundation

@MainActor
func runBatch3LeadTests() {
    // ---------- One-tap order ----------
    func s(_ name: String, _ desc: String) -> AddonStream { AddonStream(addonName: "T", name: name, description: desc, url: "https://x") }
    let g = [AddonStreams(addonUrl: "a", addonName: "T", loading: false, streams: [
        s("[RD+] 1080p", "X.1080p.BluRay 5 GB"),
        s("[TB+] 720p", "X.720p.BluRay 2 GB"),
        s("[AD+] 1080p", "X.1080p.BluRay 4 GB"),
        s("[TB+] 4k", "X.2160p.BluRay 8 GB"),
        s("[TB+] 1080p", "X.1080p.BluRay.REMUX 9 GB"),
        s("[RD+] 1080p", "X.1080p.WEB-DL 3 GB"),
    ])]
    check(StreamPicker.order(from: []) == StreamPicker.defaultOrder, "empty order is the default")
    check(StreamPicker.order(from: ["RD:1080p", "bad", "RD:1080p", "XX:720p", "TB:720p"]).map(\.code) == ["RD:1080p", "TB:720p"], "order drops bad and repeated steps")
    check(StreamPicker.Step(code: "ANY:2160p")?.label == "Any source 4K", "step label")
    // Default: TorBox 720p beats Real-Debrid 1080p.
    check(StreamPicker.best(g, cached: nil, debridConnected: true)?.info.resolution == "720p", "default order TB 720p first")
    // Prepare links: the top choices in Play's order; the first is the one Play would pick.
    let top = StreamPicker.top(2, g, cached: nil, debridConnected: true)
    check(top.count == 2 && top.first?.stream.name == StreamPicker.best(g, cached: nil, debridConnected: true)?.stream.name, "top starts with best")
    check(StreamPicker.top(0, g, cached: nil, debridConnected: true).isEmpty, "top 0 is empty")
    let fresh = try! JSONDecoder().decode(AppSettings.self, from: Data("{}".utf8))
    check(fresh.prepareLinks && fresh.prepareCount == 2, "prepare links on, 2 links, for older settings")
    let silly = try! JSONDecoder().decode(AppSettings.self, from: Data(#"{"prepareCount": 9}"#.utf8))
    check(silly.prepareCount == 3, "prepare count capped at 3")
    // Owner puts Real-Debrid first.
    var p = StreamPicker.Prefs(); p.order = StreamPicker.order(from: ["RD:1080p", "TB:720p"])
    let rd = StreamPicker.best(g, cached: nil, debridConnected: true, prefs: p)
    check(rd?.info.debrid == "RD" && rd?.info.source != "WEB-DL", "custom order RD 1080p first, no WEB")
    check(StreamPicker.ideal(g, cached: nil, debridConnected: true, prefs: p)?.info.debrid == "RD", "ideal follows first step")
    // WEB on RD only when allowed.
    p.webOnRealDebrid = true
    check(StreamPicker.rank(StreamInfo.parse(name: "[RD+] 1080p", description: "X.1080p.WEB-DL 3 GB"), service: "RD", prefs: p) == 0, "WEB on RD allowed")
    // REMUX and 4K are off by default and on when allowed.
    let remux = StreamInfo.parse(name: "[TB+] 1080p", description: "X.1080p.BluRay.REMUX 9 GB")
    let uhd = StreamInfo.parse(name: "[TB+] 4k", description: "X.2160p.BluRay 8 GB")
    check(StreamPicker.rank(remux, service: "TB") == nil && StreamPicker.rank(uhd, service: "TB") == nil, "REMUX and 4K skipped by default")
    var q = StreamPicker.Prefs(); q.allowRemux = true; q.allow4K = true; q.order = [StreamPicker.Step("TB", "2160p")]
    check(StreamPicker.rank(remux, service: "TB", prefs: q) == 1 && StreamPicker.rank(uhd, service: "TB", prefs: q) == 0, "REMUX and 4K when allowed")
    check(StreamPicker.rank(StreamInfo.parse(name: "[TB+] 1080p", description: "X.1080p.BluRay 12 GB"), service: "TB", prefs: q) == nil, "never over 10 GB")
    // "Any source" step.
    var a = StreamPicker.Prefs(); a.order = [StreamPicker.Step("ANY", "1080p")]
    check(StreamPicker.rank(StreamInfo.parse(name: "[AD+] 1080p", description: "X.1080p.BluRay 4 GB"), service: "AD", prefs: a) == 0, "any-source step")
    // Settings: old files load with the default order.
    let old = try! JSONDecoder().decode(AppSettings.self, from: Data(#"{"oneTap":true}"#.utf8))
    check(old.oneTapOrder.isEmpty && !old.oneTapRemux && !old.oneTap4K && !old.oneTapWebOnRd, "old settings: default one-tap rules")

    // ---------- Cream subtitles travel both ways ----------
    var cs = AppSettings()
    cs.apply(portable: ["subColor": "Cream"])
    check(cs.subColor == .cream, "Android Cream arrives as Cream")
    check(cs.portable(base: ["subColor": "Cream"]).str("subColor") == "Cream", "Cream goes back to Android unchanged")
    var gr = AppSettings(); gr.subColor = .green
    check(gr.portable(base: ["subColor": "Cream"]).str("subColor") == "Cream", "iPhone-only green never overwrites Android's colour")
}
