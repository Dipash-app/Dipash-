import Foundation

@MainActor
func runDownloadsTests() {
    // ---------- What can be downloaded ----------
    let torrent = AddonStream(addonName: "Torrentio", name: "1080p", description: "Film.2021.1080p.BluRay 4 GB", infoHash: "abc", fileIdx: 1, filename: "Film.2021.1080p.BluRay.mkv")
    check(Downloads.check(torrent, debridConnected: true) == .ok, "torrent with debrid downloads")
    check(Downloads.check(torrent, debridConnected: false) == .needsDebrid, "torrent without debrid needs one")
    let rdLink = AddonStream(addonName: "Torrentio", name: "[RD+] Torrentio\n1080p", description: "Film.1080p.BluRay 4 GB", url: "https://torrentio/resolve/rd/abc")
    check(Downloads.check(rdLink, debridConnected: true) == .ok, "debrid link downloads")
    let plain = AddonStream(addonName: "Free", name: "1080p", description: "Film 2 GB", url: "https://free.example/film.mp4")
    check(Downloads.check(plain, debridConnected: true) == .notDebrid, "plain add-on link refused")
    check(Downloads.check(AddonStream(addonName: "YT", ytId: "x"), debridConnected: true) == .notAFile, "youtube refused")
    check(DownloadCheck.notDebrid.message?.contains("debrid") == true, "refusal says why")

    // Pick: the best downloadable stream, never a plain link even when it ranks higher.
    let groups = [AddonStreams(addonUrl: "a", addonName: "T", loading: false, streams: [plain, rdLink])]
    let p = Downloads.pick(groups, cached: nil, debridConnected: true, torrentService: "RD", prefs: StreamPicker.Prefs())
    check(p?.stream.url == rdLink.url, "pick skips plain links")
    check(Downloads.pick([AddonStreams(addonUrl: "a", addonName: "T", loading: false, streams: [plain])], cached: nil, debridConnected: true, torrentService: "RD", prefs: StreamPicker.Prefs()) == nil, "nothing to pick")

    // ---------- File names ----------
    let film = Title(id: "tt1", type: .movie, name: "Venom: Let There Be Carnage", year: "2021")
    let src = Downloads.source(torrent)
    check(Downloads.fileName(title: film, episode: nil, source: src, url: nil) == "Venom_ Let There Be Carnage (2021).mkv", "film file name \(Downloads.fileName(title: film, episode: nil, source: src, url: nil))")
    let show = Title(id: "tt2", type: .series, name: "Andor")
    let ep = Episode(id: "tt2:1:2", season: 1, number: 2, name: "That Would Be Me")
    var mp4 = src; mp4.filename = nil
    check(Downloads.fileName(title: show, episode: ep, source: mp4, url: URL(string: "https://cdn/x/file.MP4?token=1")) == "Andor S01E02.mp4", "episode file name, extension from link")
    check(Downloads.fileExtension(source: DownloadSource(addonName: "x"), url: URL(string: "https://cdn/download")) == "mkv", "default extension")
    check(Downloads.fileName(title: Title(id: "x", type: .movie, name: "a/b\\c"), episode: nil, source: mp4, url: nil).hasPrefix("a_b_c"), "slashes cleaned")

    // ---------- Links, sizes, status ----------
    check(Downloads.needsFreshLink(status: 403) && Downloads.needsFreshLink(status: 410) && !Downloads.needsFreshLink(status: 500), "expired link statuses")
    check(Downloads.bytes(4_509_715_660) == "4.2 GB" && Downloads.bytes(5_242_880) == "5 MB", "byte labels")
    var d = DownloadItem(id: "tt1", title: film, line: "TorBox 1080p", source: src)
    d.state = .downloading; d.bytesTotal = 1000; d.bytesDone = 250
    check(Downloads.status(d).contains("25%"), "progress line")
    var done = d; done.state = .done; done.bytesDone = 1000
    check(Downloads.storageUsed([d, done]) == 1000, "storage counts finished only")

    // ---------- Store ----------
    let dir = FileManager.default.temporaryDirectory.appendingPathComponent("dl-test-\(UUID().uuidString)")
    try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    let file = dir.appendingPathComponent("downloads.json")
    let store = DownloadStore(file: file)
    store.upsert(d)
    store.update("tt1") { $0.bytesDone = 600 }
    let again = DownloadStore(file: file)
    check(again.items.count == 1 && again.item("tt1")?.bytesDone == 600, "store saves and loads")
    check(again.item("tt1")?.state == .queued, "mid-transfer becomes queued after restart")
    again.remove("tt1")
    check(DownloadStore(file: file).items.isEmpty, "store removes")
    try? FileManager.default.removeItem(at: dir)

    // ---------- Start timing ----------
    var t = StartTiming(streams: 2.6, link: 1.1, video: 3.4)
    t.addons = StartTiming.sortedAddons(["Comet": (1.0, false), "Torrentio": (4.2, true)])
    check(t.line == "Streams 2.6 s · Link 1.1 s · Video 3.4 s · Total 7.1 s", "timing line \(t.line)")
    check(t.slowest == "Most of the wait: the player opening the video (3.4 s)", "slowest step \(t.slowest ?? "nil")")
    check(t.addonLine == "Torrentio 4.2 s ✕, Comet 1.0 s", "add-on line \(t.addonLine ?? "nil")")
    var t2 = StartTiming(streams: 6, link: 0.5, video: 1)
    t2.addons = t.addons
    check(t2.slowest?.contains("slowest add-on Torrentio 4.2 s, no answer") == true, "slow add-on named")
    check(StartTiming(streams: 0.5, video: nil).line == "Streams 0.5 s · Video …", "timing before the picture")
    check(StartTiming(streams: 1, link: 1, video: 1).slowest == nil, "fast start: nothing to blame")

    // ---------- DNS fallback order ----------
    check(DnsChoice.openDns.tryOrder == [.openDns, .cloudflare, .google], "OpenDNS then Cloudflare then Google")
    check(DnsChoice.google.tryOrder == [.google, .cloudflare, .openDns], "Google first when chosen")
    check(DnsChoice.system.tryOrder.isEmpty, "phone's own tries nothing")
}
