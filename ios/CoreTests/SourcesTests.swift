import Foundation

// Catch-up batch 3: stream filters, Smaller file, the stall prompt, the "not available" clip and stream subtitles
// (Android 2.13.14 StreamFilterTest, LighterFileTest; 2.13.2 OneTapClipTest).
func runSourcesTests() {
    func s(_ name: String, _ desc: String, url: String? = "https://x/1", hash: String? = nil, file: String? = nil, size: Int64? = nil, addon: String = "Torrentio") -> AddonStream {
        AddonStream(addonName: addon, name: name, description: desc, url: url, infoHash: hash, filename: file, videoSize: size)
    }
    func group(_ streams: [AddonStream], _ name: String = "Torrentio") -> AddonStreams {
        AddonStreams(addonUrl: "https://\(name)/manifest.json", addonName: name, loading: false, streams: streams)
    }

    // ---------- Words ----------
    check(StreamFilter.parseWords("CAM, HDTS ,hdts,, ") == ["CAM", "HDTS"], "parse words: trimmed, duplicates and empties dropped")
    check(StreamFilter.parseWords("a\nb") == ["a", "b"], "parse words: new lines separate too")
    check(StreamFilter.parseWords((1...30).map { "w\($0)" }.joined(separator: ",")).count == 20, "parse words: at most 20")
    check(StreamFilter.parseWords(String(repeating: "x", count: 50)).first?.count == 30, "parse words: 30 characters")
    check(StreamFilter.words("Amélie.2001.1080p") == ["amelie", "2001", "1080p"], "words: accents off, split on dots")

    // ---------- Hide ----------
    let cam = s("Torrentio\n1080p", "Film.2024.HDCAM.x264 1.4 GB")
    let hdts = s("Torrentio\n720p", "Film 2024 HDTS 900 MB")
    let good = s("Torrentio\n1080p", "Film.2024.1080p.BluRay 6 GB")
    let f = StreamFilter(hide: ["HDCAM", "HDTS"])
    check(f.hides(cam, title: "Film") == "HDCAM" && f.hides(hdts, title: "Film") == "HDTS" && f.hides(good, title: "Film") == nil, "hide: whole words")
    check(StreamFilter(hide: ["CAM"]).hides(cam, title: "Film") == nil, "hide: CAM is not part of HDCAM (whole words)")
    let medium = s("Torrentio\n1080p", "Hindi.Medium.2017.1080p.WEB 2 GB")
    let dubbed = s("Torrentio\n1080p", "Some.Film.2017.1080p.Hindi.WEB 2 GB")
    let hideHindi = StreamFilter(hide: ["Hindi"])
    check(hideHindi.hides(medium, title: "Hindi Medium") == nil, "hide: the title's own words taken out first")
    check(hideHindi.hides(dubbed, title: "Some Film") == "Hindi", "hide: a word outside the title hides")
    check(StreamFilter(hide: ["blu ray"]).hides(s("x", "Film.Blu.Ray.1080p"), title: "Film") == "blu ray", "hide: a phrase of whole words")
    let actionStream = AddonStream(addonName: "C", name: "Sync library HDTS", description: "Sync your account library", url: "https://c")
    let applied = f.apply([group([cam, good, hdts, actionStream])], title: "Film")
    check(applied.hidden == 2 && applied.groups[0].streams.count == 2, "apply: hidden counted, actions kept \(applied.hidden)")
    check(StreamFilter().apply([group([cam])], title: nil).hidden == 0, "apply: no filter hides nothing")

    // ---------- Prefer ----------
    let amzn = s("Torrentio\n1080p", "Film.2024.1080p.AMZN.WEB-DL 3 GB")
    let hindiFlag = s("Torrentio\n1080p", "Film.2024.1080p.WEB 🇮🇳 3 GB")
    let pf = StreamFilter(prefer: ["Hindi", "AMZN"])
    check(pf.preferRank(hindiFlag, title: "Film") == 0, "prefer: a language flag matches its word")
    check(pf.preferRank(amzn, title: "Film") == 1 && pf.preferRank(good, title: "Film") == 2, "prefer: order of words; none = count")
    check(StreamFilter(prefer: ["hi"]).preferRank(hindiFlag, title: "Film") == 1, "prefer: a code word isn't a language name")
    check(StreamFilter(prefer: ["Amazon"]).preferRank(s("x", "Amazon.2024.1080p"), title: "Amazon") == 1, "prefer: the title's own word doesn't count")
    let ordered = pf.apply([group([good, amzn, hindiFlag])], title: "Film").groups[0].streams
    check(ordered.map(\.description) == [hindiFlag.description, amzn.description, good.description], "apply: put-first order within the add-on")
    check(StreamList.ordered([good, amzn], languages: ["en"], filter: pf, title: "Film").first?.description == amzn.description, "list order: words put first ahead")

    // ---------- Size ----------
    let big = s("Torrentio\n1080p", "Film.2024.1080p 9.5 GB")
    let exact = s("Torrentio\n1080p", "Film.2024.1080p 3 GB", size: 6 * 1_073_741_824)
    let unsized = s("Torrentio\n1080p", "Film.2024.1080p")
    let cap = StreamFilter(maxGb: 4)
    check(cap.hides(big, title: "Film") == "over 4 GB", "size: over the limit hides")
    check(cap.hides(exact, title: "Film") == "over 4 GB", "size: the add-on's exact size counts")
    check(cap.hides(unsized, title: "Film") == nil, "size: no size shown is kept")
    let pack = s("Torrentio\n1080p", "Show.S01.1080p.WEB 40 GB")
    let packSmall = s("Torrentio\n1080p", "Show.S01.1080p.WEB 3 GB")
    let episode = s("Torrentio\n1080p", "Show.S01E02.1080p.WEB 9 GB")
    check(StreamFilter.packListed(pack) && !StreamFilter.packListed(episode), "pack: S01 is a pack, S01E02 isn't")
    check(StreamFilter.packListed(s("x", "Show Complete 1080p")) && StreamFilter.packListed(s("x", "Show S01-S03 1080p")) && StreamFilter.packListed(s("x", "Show Season 2 1080p")), "pack: Complete, S01-S03, Season 2")
    check(StreamFilter.over(pack, 8) == nil && cap.hides(pack, title: "Show") == nil, "pack: a pack size over the limit is unknown, kept")
    check(StreamFilter.over(packSmall, 4) == false, "pack: a pack size within the limit is within it")
    check(StreamFilter.over(episode, 8) == true, "pack: an episode's own size over the limit is over")
    check(StreamFilter.fileGb(pack) == nil && StreamFilter.fileGb(episode) == 9, "fileGb: pack unknown, episode known")
    check(StreamFilter.sizes.count == 5 && StreamFilter.gb(15) == "15 GB" && StreamFilter.gb(2.5) == "2.5 GB", "sizes and labels")
    check(StreamFilter().summary.hasPrefix("Off") && StreamFilter(hide: ["CAM"], prefer: ["Hindi"], maxGb: 4).summary == "Hide CAM · First Hindi · Up to 4 GB", "summary line")
    check(StreamList.filteredLine(hidden: 3, all: false, showing: false) == "3 sources hidden by your filters", "filtered line")
    check(StreamList.filteredLine(hidden: 1, all: false, showing: true) == "Showing 1 source your filters hide", "filtered line shown")
    check(StreamList.filteredLine(hidden: 2, all: true, showing: false).hasPrefix("Your stream filters hide every source found (2)"), "filtered line all")

    // ---------- One-tap with filters ----------
    func tb(_ desc: String, size: Int64? = nil) -> AddonStream { s("[TB+] Torrentio\n1080p", desc, size: size) }
    let camTb = tb("Film.2024.1080p.HDCAM 2 GB")
    let blurayTb = tb("Film.2024.1080p.BluRay 5 GB")
    var prefs = StreamPicker.Prefs()
    prefs.filter = StreamFilter(hide: ["HDCAM"])
    prefs.title = "Film"
    check(StreamPicker.best([group([camTb, blurayTb])], cached: nil, debridConnected: true, prefs: prefs)?.stream.description == blurayTb.description, "one-tap: hidden files never picked")
    check(StreamPicker.best([group([camTb])], cached: nil, debridConnected: true, prefs: prefs) == nil, "one-tap: nothing when all hidden")
    var amznPrefs = StreamPicker.Prefs()
    amznPrefs.filter = StreamFilter(hide: ["AMZN"])
    let why = StreamList.whyNothing([group([tb("Film.2024.1080p.AMZN.WEB-DL 2 GB")])], debridConnected: true, match: StreamMatch.Expected(name: "Film", year: nil, imdbId: nil, movie: true), prefs: amznPrefs)
    check(why?.hasPrefix("Your stream filters hide every file for this film") == true, "why nothing names the filters: \(why ?? "")")
    var hindiPrefs = StreamPicker.Prefs()
    hindiPrefs.filter = StreamFilter(prefer: ["Hindi"])
    hindiPrefs.title = "Film"
    let hindiTb = tb("Film.2024.1080p.Hindi.WEB-DL 3 GB")
    let engTb = tb("Film.2024.1080p.BluRay 4 GB")
    check(StreamPicker.best([group([engTb, hindiTb])], cached: nil, debridConnected: true, prefs: hindiPrefs)?.stream.description == hindiTb.description, "one-tap: a put-first file beats the usual order, non-English allowed")
    check(StreamPicker.ideal([group([engTb, hindiTb])], cached: nil, debridConnected: true, prefs: hindiPrefs)?.stream.description == hindiTb.description, "one-tap: ideal is a put-first one")
    check(StreamPicker.ideal([group([engTb])], cached: nil, debridConnected: true, prefs: hindiPrefs) == nil, "one-tap: with words put first, a file without them isn't taken at once")
    var capPrefs = StreamPicker.Prefs()
    capPrefs.filter = StreamFilter(maxGb: 4)
    check(StreamPicker.best([group([blurayTb, engTb])], cached: nil, debridConnected: true, prefs: capPrefs)?.stream.description == engTb.description, "one-tap: largest file applies")
    check(Downloads.pick([group([blurayTb, engTb])], cached: nil, debridConnected: true, torrentService: nil, prefs: capPrefs)?.stream.description == engTb.description, "downloads: largest file applies")
    check(StreamPicker.top(5, [group([camTb, blurayTb])], cached: nil, debridConnected: true, prefs: prefs).count == 1, "prepared links: hidden files left out")

    // ---------- One-tap: pack sizes, ready marks ----------
    let packBig = s("[TB+] Torrentio\n1080p", "Show.S01.1080p.WEB 40 GB")
    let epKnown = s("[TB+] Torrentio\n720p", "Show.S01E02.720p.WEB 1 GB")
    let showPrefs = StreamPicker.Prefs()
    check(StreamPicker.best([group([packBig])], cached: nil, debridConnected: true, prefs: showPrefs) != nil, "pack over 10 GB is no longer skipped")
    check(StreamPicker.ideal([group([packBig])], cached: nil, debridConnected: true, prefs: showPrefs) == nil, "pack over 10 GB is never taken at once")
    check(StreamPicker.best([group([packBig, epKnown])], cached: nil, debridConnected: true, prefs: showPrefs)?.stream.description == epKnown.description, "pack over 10 GB comes after known files")
    let marked = s("[RD⚡] Comet\n1080p", "Film.2024.1080p.BluRay 4 GB", addon: "Comet")
    let unmarked = s("[RD] Comet\n1080p", "Film.2024.1080p.WEB 3 GB", addon: "Comet")
    let top = StreamPicker.top(5, [group([unmarked, marked], "Comet")], cached: nil, debridConnected: true, prefs: StreamPicker.Prefs(webOnRealDebrid: true))
    check(top.first?.stream.description == marked.description && top.count == 1, "an add-on that marks ready links leaves unmarked ones not ready")
    check(!StreamInfo.parse(name: "[RD] Comet uncached 1080p", description: nil).cached, "uncached isn't cached")
    check(!StreamInfo.parse(name: "[TB] not cached", description: nil).cached, "not cached isn't cached")
    check(StreamInfo.parse(name: "[TB] cached", description: nil).cached, "cached is cached")

    // ---------- Settings ----------
    var st = AppSettings()
    st.streamFilter = StreamFilter(hide: ["CAM"], prefer: ["Hindi"], maxGb: 8)
    let data = try! JSONEncoder().encode(st)
    let back = try! JSONDecoder().decode(AppSettings.self, from: data)
    check(back.streamFilter == StreamFilter(hide: ["CAM"], prefer: ["Hindi"], maxGb: 8), "settings: filters saved and read")
    let old5 = try! JSONDecoder().decode(AppSettings.self, from: Data(#"{"maxSizeGb":5}"#.utf8))
    check(old5.streamFilterMaxGb == 4 && old5.maxSizeGb == 10, "settings: old 5 GB one-tap limit becomes 4 GB")
    let old8 = try! JSONDecoder().decode(AppSettings.self, from: Data(#"{"maxSizeGb":8}"#.utf8))
    check(old8.streamFilterMaxGb == 8, "settings: old 8 GB limit becomes 8 GB")
    let old10 = try! JSONDecoder().decode(AppSettings.self, from: Data(#"{"maxSizeGb":10}"#.utf8))
    check(old10.streamFilterMaxGb == nil, "settings: 10 GB needs no filter")
    let both = try! JSONDecoder().decode(AppSettings.self, from: Data(#"{"maxSizeGb":5,"streamFilterMaxGb":15}"#.utf8))
    check(both.streamFilterMaxGb == 15, "settings: a saved filter wins over the old limit")

    // ---------- Smaller file ----------
    func ready(_ st: AddonStream) -> StreamPicker.Choice { StreamPicker.Choice(stream: st, info: st.info, instant: true) }
    let playing = s("[TB+] Torrentio\n1080p", "Film.2024.1080p.BluRay 8 GB")
    let l7 = s("[TB+] Torrentio\n1080p", "Film.2024.1080p.WEB 7 GB", url: "https://x/7")
    let l5 = s("[TB+] Torrentio\n1080p", "Film.2024.1080p.WEB 5 GB", url: "https://x/5")
    let l3 = s("[TB+] Torrentio\n720p", "Film.2024.720p.WEB 3 GB", url: "https://x/3")
    let l2 = s("[TB+] Torrentio\n720p", "Film.2024.720p.WEB 2 GB", url: "https://x/2")
    let l1h = s("[TB+] Torrentio\n720p", "Film.2024.720p.WEB.Hindi 1.5 GB", url: "https://x/1h")
    let l1 = s("[TB+] Torrentio\n720p", "Film.2024.720p.WEB 1 GB", url: "https://x/1g")
    let tiny = s("[TB+] Torrentio\n480p", "Film.2024.480p 100 MB", url: "https://x/t")
    let opts = LighterFile.options(playing, ready: [l7, l5, l3, l1h, l2, l1, tiny].map(ready))
    check(opts.map(\.gb) == [5, 3, 2], "smaller: a quarter smaller, largest first, at most 3: \(opts.map(\.gb))")
    check(opts.first?.label == "1080p · 5.0 GB", "smaller: label")
    let otherLang = LighterFile.options(playing, ready: [l1h, l1].map(ready))
    check(otherLang.map(\.gb) == [1, 1.5] && otherLang[1].languageNote == "Hindi", "smaller: same language first; another named")
    check(LighterFile.options(unsized, ready: [l1].map(ready)).isEmpty, "smaller: nothing when the playing file's size is unknown")
    check(LighterFile.options(playing, ready: [StreamPicker.Choice(stream: l3, info: l3.info, instant: false)]).isEmpty, "smaller: only ready files")
    check(LighterFile.options(playing, ready: [l3].map(ready), refused: [StreamPicker.sourceKey(l3)]).isEmpty, "smaller: a file that failed isn't offered again")
    var withHeaders = l3
    withHeaders.headers = ["Referer": "https://a"]
    check(LighterFile.options(playing, ready: [withHeaders].map(ready)).isEmpty, "smaller: the same request headers")
    let match = StreamMatch.Expected(name: "The Film", year: 2024, imdbId: nil, movie: true)
    let unnamed = s("[TB+] Torrentio\n720p", "720p WEB 2 GB", url: "https://x/u")
    let fourK = s("[TB+] Torrentio\n4k", "Film.2024.2160p.WEB 4 GB", url: "https://x/4k")
    let other = s("[TB+] Torrentio\n720p", "Another.Story.2019.720p 2 GB", url: "https://x/o")
    let readyList = LighterFile.ready([group([l3, unnamed, fourK, other, camTb])], match: match, cached: nil, debridConnected: true, torrentService: nil, prefs: prefs)
    check(readyList.map(\.stream.description) == [l3.description], "smaller: names the title, no 4K, no unnamed file, filters apply: \(readyList.map { $0.stream.description ?? "" })")

    // ---------- Stalls ----------
    var stalls = LighterFile.StallCounter()
    check(!stalls.stall(0) && !stalls.stall(30), "stalls: two aren't enough")
    check(stalls.stall(100), "stalls: three within 2 minutes")
    stalls.shown()
    check(!stalls.stall(101), "stalls: once per file")
    stalls.reset()
    check(!stalls.stall(0) && !stalls.stall(100) && !stalls.stall(200), "stalls: spread over more than 2 minutes don't count")

    // ---------- The "not available" clip ----------
    check(StartWatchdog.isPlaceholder(durationMs: 12_000, expectedMs: 0), "clip: 12 s with no length known")
    check(StartWatchdog.isPlaceholder(durationMs: 30_000, expectedMs: 6_000_000), "clip: 30 s for a film")
    check(!StartWatchdog.isPlaceholder(durationMs: 61_000, expectedMs: 0), "clip: over a minute is a video")
    check(!StartWatchdog.isPlaceholder(durationMs: 0, expectedMs: 0), "clip: unknown length isn't a clip")
    check(!StartWatchdog.isPlaceholder(durationMs: 40_000, expectedMs: 120_000), "clip: a short video expected short")
    check(StartWatchdog.placeholderNote(addon: "Comet", next: "1080p").hasPrefix("Comet sent a short \"not available\" clip"), "clip note")

    // ---------- Stream subtitles ----------
    let subsJson = """
    {"streams":[{"name":"A","url":"https://a/1.mkv","subtitles":[{"url":"https://a/en.srt","lang":"eng"},{"url":"https://a/en.srt","lang":"eng"},
     {"url":"ftp://a/x.srt","lang":"fre"},{"url":"https://a/x.vtt","lang":""},{"lang":"spa"}]}]}
    """
    let parsed = Addons.parseStreams(addonName: "A", data: Data(subsJson.utf8))
    check(parsed.first?.subtitles == [StreamSubtitle(url: "https://a/en.srt", lang: "eng"), StreamSubtitle(url: "https://a/x.vtt", lang: nil)], "stream subtitles: web links, no repeats, empty language nil")
    check(Addons.parseStreams(addonName: "A", data: Data(#"{"streams":[{"url":"https://a/1"}]}"#.utf8)).first?.subtitles.isEmpty == true, "stream subtitles: none")

    // ---------- Download notice ----------
    check(Downloads.notice(name: "Dune", finished: true) == ("Downloaded", "Dune is ready to watch offline. It's in Library → Downloads."), "download notice: finished")
    check(Downloads.notice(name: "Dune", finished: false).title == "Download stopped", "download notice: stopped")
}
