import Foundation

// Core logic tests, run on Linux with the Swift toolchain (the app itself is built on Codemagic's Macs).
var failures = 0
var count = 0
func check(_ ok: Bool, _ what: String, file: String = #file, line: Int = #line) {
    count += 1
    if !ok { failures += 1; print("FAIL \(what) (line \(line))") }
}

// ---------- StreamInfo ----------
var i = StreamInfo.parse(name: "[TB+] Torrentio\n1080p", description: "Interstellar.2014.1080p.BluRay.x265.10bit.DDP5.1-GRP\n💾 7.9 GB 👤 120")
check(i.resolution == "1080p", "1080p")
check(i.source == "BluRay", "BluRay")
check(i.codec == "HEVC", "HEVC")
check(i.size == "7.9 GB", "size \(String(describing: i.size))")
check(i.debrid == "TB" && i.cached, "TB cached")
check(i.audio == ["DD+"], "DD+ \(i.audio)")
i = StreamInfo.parse(name: "[RD download] Torrentio 4k", description: "Movie.2160p.UHD.BluRay.REMUX.DV.HDR.TrueHD.Atmos 58.2 GB")
check(i.resolution == "2160p" && i.source == "REMUX" && i.dolbyVision && i.debrid == "RD" && !i.cached, "4K remux RD")
check(i.audio.contains("Atmos") && i.audio.contains("TrueHD"), "atmos truehd")
i = StreamInfo.parse(name: "TorBox", description: "Film.720p.WEB-DL.Hindi.Eng 1.2 GB", addonName: "TorBox")
check(i.debrid == "TB" && i.source == "WEB-DL" && i.languages == ["en", "hi"], "torbox addon, langs \(i.languages)")
check(i.languageLabel == "Eng + Hin", "label \(String(describing: i.languageLabel))")
i = StreamInfo.parse(name: "x", description: "y", videoSize: 1_610_612_736)
check(i.size == "1.5 GB", "videoSize")
check(StreamInfo.gigabytes("830 MB")! < 1, "MB to GB")
check(StreamInfo.parse(name: "HDCAM", description: nil).source == "CAM", "cam")

// ---------- Add-ons ----------
check(Addons.normalise("stremio://torrentio.strem.fun/abc") == "https://torrentio.strem.fun/abc/manifest.json", "normalise stremio")
check(Addons.normalise("https://x.io/manifest.json") == "https://x.io/manifest.json", "normalise full")
let manifest = """
{"id":"org.x","name":"Torrentio","version":"0.0.14","types":["movie","series"],"idPrefixes":["tt"],
 "resources":["stream",{"name":"meta","types":["movie"],"idPrefixes":["kitsu"]}],"catalogs":[]}
"""
let m = try! AddonManifest.parse(Data(manifest.utf8))
check(m.serves("stream", type: "movie", id: "tt123") && !m.serves("stream", type: "movie", id: "kitsu:1"), "serves stream")
check(m.serves("meta", type: "movie", id: "kitsu:1") && !m.serves("meta", type: "series", id: "kitsu:1"), "serves meta")
check(Addon(url: "https://a.b/c/manifest.json", manifest: m).base == "https://a.b/c", "base")
let streamsJson = """
{"streams":[
 {"name":"[TB+] Torrentio\\n1080p","title":"A.1080p.BluRay 4.1 GB","url":"https://tb/1.mkv"},
 {"name":"Torrentio\\n720p","title":"B.720p.WEB-DL 1.1 GB","infoHash":"ABCDEF0123456789ABCDEF0123456789ABCDEF01","fileIdx":2,
  "behaviorHints":{"filename":"B.mkv","videoSize":1181116006}},
 {"name":"Trailer","ytId":"xyz"},
 {"name":"bad","infoHash":"nothex"}
]}
"""
let ss = Addons.parseStreams(addonName: "Torrentio", data: Data(streamsJson.utf8))
check(ss.count == 3, "stream count \(ss.count)")
check(ss[1].infoHash == "abcdef0123456789abcdef0123456789abcdef01" && ss[1].fileIdx == 2 && ss[1].filename == "B.mkv" && ss[1].videoSize == 1181116006, "torrent fields")
check(AddonStream(addonName: "C", name: "Sync library", description: "Sync your account library", url: "https://c").isAction, "action")

// ---------- Picker ----------
func st(_ name: String, _ desc: String, url: String? = "https://x", hash: String? = nil) -> AddonStream {
    AddonStream(addonName: "Torrentio", name: name, description: desc, url: url, infoHash: hash)
}
let groups = [AddonStreams(addonUrl: "a", addonName: "Torrentio", loading: false, streams: [
    st("[RD+] 1080p", "X.1080p.BluRay 5 GB"),
    st("[TB+] 4k", "X.2160p.BluRay 20 GB"),
    st("[TB+] 720p", "X.720p.BluRay 2 GB"),
    st("[TB+] 1080p", "X.1080p.BluRay.REMUX 9 GB"),
    st("[TB+] 1080p", "X.1080p.BluRay 12 GB"),
    st("[RD+] 1080p", "X.1080p.WEB-DL 3 GB"),
])]
check(StreamPicker.ideal(groups, cached: nil, debridConnected: true) == nil, "no ideal")
let best = StreamPicker.best(groups, cached: nil, debridConnected: true)
check(best?.stream.description == "X.720p.BluRay 2 GB", "TorBox 720p beats RD 1080p: \(String(describing: best?.stream.description))")
let g2 = [AddonStreams(addonUrl: "a", addonName: "T", loading: false, streams: [st("[RD+] 1080p", "Y.1080p.WEB-DL 3 GB"), st("[RD+] 720p", "Y.720p.BluRay 1 GB")])]
check(StreamPicker.best(g2, cached: nil, debridConnected: true)?.info.resolution == "720p", "RD skips WEB")
let g3 = [AddonStreams(addonUrl: "a", addonName: "T", loading: false, streams: [st("T 1080p", "Z.1080p.BluRay 4 GB", url: nil, hash: "aa"), st("T 1080p", "Z.1080p.BluRay 6 GB", url: nil, hash: "bb")])]
let tbPick = StreamPicker.ideal(g3, cached: ["bb"], debridConnected: true, torrentService: "TB")
check(tbPick?.stream.infoHash == "bb", "cached torrent on TorBox is ideal")
check(StreamPicker.best(g3, cached: [], debridConnected: true, torrentService: "TB") == nil, "uncached torrents skipped when service reports")
check(StreamPicker.best(g3, cached: nil, debridConnected: true, torrentService: "RD")?.stream.infoHash == "aa", "RD unknown: last resort, add-on order")
check(StreamPicker.describe(StreamInfo.parse(name: "[TB+] 1080p", description: "A.1080p.BluRay 4.2 GB"), addonName: "T") == "1080p · BluRay · 4.2 GB · TorBox", "describe")

// ---------- Debrid files ----------
let files = [DebridFile(id: 0, path: "Show/S01E01.mkv", bytes: 10), DebridFile(id: 1, path: "Show/Show.S01E02.1080p.mkv", bytes: 20),
             DebridFile(id: 2, path: "Show/sample.mkv", bytes: 1), DebridFile(id: 3, path: "Show/info.nfo", bytes: 100)]
check(DebridFiles.pick(files, fileIdx: nil, filename: nil, episode: (1, 2), idForIndex: { $0 })?.id == 1, "episode match")
check(DebridFiles.pick(files, fileIdx: 0, filename: nil, episode: nil, idForIndex: { $0 })?.id == 0, "index")
check(DebridFiles.pick(files, fileIdx: nil, filename: "s01e01.MKV", episode: nil, idForIndex: { $0 })?.id == 0, "filename")
check(DebridFiles.pick(files, fileIdx: nil, filename: nil, episode: nil, idForIndex: { $0 })?.id == 1, "largest video")

// ---------- Cinemeta parsing ----------
let meta: JSONObject = ["id": "tt0903747", "name": "Breaking Bad", "type": "series", "releaseInfo": "2008–2013", "imdbRating": "9.5",
    "genres": ["Drama"], "cast": ["Bryan Cranston"], "videos": [
        ["id": "tt0903747:2:1", "season": 2, "episode": 1, "name": "Seven Thirty-Seven"],
        ["id": "tt0903747:1:1", "season": 1, "episode": 1, "title": "Pilot", "released": "2008-01-20T00:00:00.000Z"],
        ["id": "tt0903747:0:1", "season": 0, "episode": 1, "name": "Special"],
    ]]
let d = Cinemeta.parseDetails(meta, .movie)!
check(d.title.type == .series && d.title.rating == 9.5 && d.title.poster?.contains("tt0903747") == true, "title")
check(d.episodes.first?.name == "Special" && d.episodes[1].name == "Pilot" && d.episodes[1].released == "2008-01-20", "episodes")
check(d.seasons == [1, 2, 0], "seasons \(d.seasons)")

// ---------- Library ----------
let dir = FileManager.default.temporaryDirectory.appendingPathComponent("dipash-test-\(UUID().uuidString)")
let file = dir.appendingPathComponent("library.json")
let lib = LibraryData()
let t = Title(id: "tt1", type: .movie, name: "One")
lib.toggleWatchlist(t)
lib.record(key: "tt1", title: t, episodeLine: nil, position: 600_000, duration: 6_000_000)
lib.record(key: "tt2:1:1", title: Title(id: "tt2", type: .series, name: "Two"), episodeLine: "S1 E1", position: 2_900_000, duration: 3_000_000)
lib.save(file)
let again = LibraryData.load(file)
check(again.inWatchlist("tt1") && again.continueWatching.map { $0.key } == ["tt1"], "library persisted")
check(again.resumeMs("tt1") == 597_000, "resume")
check(again.watchedEpisodes("tt2") == ["tt2:1:1"], "watched episode")
again.toggleWatchlist(t)
check(!again.inWatchlist("tt1"), "toggle off")

// ---------- Secrets ----------
let sec = MemorySecretStore()
let tb = TorBox(secrets: sec)
check(!tb.isConnected, "torbox signed out")
sec.put(TorBox.keyName, "k")
check(tb.isConnected, "torbox key")

// ---------- Add-on list round trip ----------
let saved = Addons.encodeList([Addon(url: "https://a/manifest.json", manifest: m, raw: Data(manifest.utf8))])
let loaded = Addons.decodeList(saved)
check(loaded.count == 1 && loaded[0].manifest.name == "Torrentio" && loaded[0].url == "https://a/manifest.json", "add-on list round trip")

print("\(count - failures)/\(count) passed")
exit(failures == 0 ? 0 : 1)
