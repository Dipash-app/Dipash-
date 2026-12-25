import Foundation

// Catch-up batch 4: the player when things go wrong, and subtitle tools (Android PlayerErrorsTest, HoldSeekTest,
// repeatLine, showPlaying, autoAddOnline, SubtitleFinder.explain/forPanel, StreamPicker.why, WATCHED_FRACTION).
func runBatch4PlayerTests() {
    // ---------- Retry schedule ----------
    check((0...4).map { PlayerErrors.retryDelayMs($0) } == [2_000, 4_000, 8_000, 16_000, 30_000], "retry: 2, 4, 8, 16, 30 s")
    check(PlayerErrors.retryDelayMs(5) == nil && PlayerErrors.retryDelayMs(9) == nil, "retry: stops after five")
    check(PlayerErrors.retryDelayMs(-1) == nil, "retry: nonsense count")

    // ---------- Problems from the link check ----------
    check(PlayerErrors.forHttp(403).relink && PlayerErrors.forHttp(403).title == "The link has expired", "403 expired, relink")
    check(PlayerErrors.forHttp(404).message.contains("(404)") && PlayerErrors.forHttp(410).relink, "404/410 expired")
    check(PlayerErrors.forHttp(400).relink && PlayerErrors.forHttp(400).title == "The link was refused", "400 refused, relink")
    check(!PlayerErrors.forHttp(401).relink && !PlayerErrors.forHttp(401).transient && PlayerErrors.forHttp(401).title == "Sign-in needed", "401 sign-in")
    check(PlayerErrors.forHttp(429).transient && PlayerErrors.forHttp(503).transient && PlayerErrors.forHttp(503).message.contains("503"), "429, 5xx passing")
    check(PlayerErrors.forHttp(418).title == "Can't play this" && !PlayerErrors.forHttp(418).transient, "other codes shown")
    check(PlayerErrors.problem(.unreachable, played: false) == PlayerErrors.connectionLost, "no answer = connection lost")
    check(PlayerErrors.problem(.http(206), played: true) == PlayerErrors.connectionLost, "link answers, had played = dropped")
    check(PlayerErrors.problem(.http(200), played: false) == PlayerErrors.cantRead, "link answers, never played = can't read")
    check(PlayerErrors.problem(.local, played: true) == PlayerErrors.localFile, "a file on the phone")

    // ---------- What to do ----------
    check(PlayerErrors.decide(.unreachable, played: true, retries: 0, canSwitch: true) == .retry(afterMs: 2_000, PlayerErrors.connectionLost), "drop: retry in 2 s")
    check(PlayerErrors.decide(.unreachable, played: true, retries: 4, canSwitch: true) == .retry(afterMs: 30_000, PlayerErrors.connectionLost), "drop: fifth retry 30 s")
    check(PlayerErrors.decide(.unreachable, played: true, retries: 5, canSwitch: true) == .show(PlayerErrors.connectionLost), "drop: then ask, the source isn't burnt")
    check(PlayerErrors.decide(.http(503), played: true, retries: 1, canSwitch: true) == .retry(afterMs: 4_000, PlayerErrors.forHttp(503)), "5xx retried")
    check(PlayerErrors.decide(.http(403), played: true, retries: 0, canSwitch: true) == .relink, "dead link: relink")
    check(PlayerErrors.decide(.http(403), played: true, retries: 0, canSwitch: false) == .show(PlayerErrors.forHttp(403)), "dead link, no source: shown")
    check(PlayerErrors.decide(.http(200), played: false, retries: 0, canSwitch: true) == .show(PlayerErrors.cantRead), "can't read: shown, not relinked")
    check(PlayerErrors.decide(.local, played: false, retries: 0, canSwitch: false) == .show(PlayerErrors.localFile), "local: shown")

    // ---------- Early stop and recovery ----------
    check(PlayerErrors.endedEarly(positionMs: 600_000, lengthMs: 6_000_000), "stopped mid-film: a drop")
    check(!PlayerErrors.endedEarly(positionMs: 5_950_000, lengthMs: 6_000_000), "stopped at the end: the end")
    check(!PlayerErrors.endedEarly(positionMs: 10_000, lengthMs: 0), "unknown length (live): the end")
    check(PlayerErrors.recovered(positionMs: 105_000, reopenedAtMs: 100_000, playing: true), "recovered after 5 s of play")
    check(!PlayerErrors.recovered(positionMs: 103_000, reopenedAtMs: 100_000, playing: true), "not yet recovered")
    check(!PlayerErrors.recovered(positionMs: 200_000, reopenedAtMs: 100_000, playing: false), "paused isn't recovered")

    // ---------- Hold to seek ----------
    check(HoldSeek.tick(heldMs: 500, stepMs: 10_000) == 5_000, "hold: 2 steps a second at first")
    check(HoldSeek.tick(heldMs: 3_000, stepMs: 10_000) == 15_000, "hold: 6 steps a second after 2 s")
    check(HoldSeek.tick(heldMs: 6_000, stepMs: 10_000) == 45_000, "hold: 18 steps a second after 5 s")
    check(HoldSeek.next(4_000, heldMs: 500, stepMs: 10_000, forward: false, lengthMs: 60_000) == 0, "hold back: stops at 0")
    check(HoldSeek.next(58_000, heldMs: 6_000, stepMs: 10_000, forward: true, lengthMs: 60_000) == 59_000, "hold forward: stops before the end")
    check(HoldSeek.next(10_000, heldMs: 500, stepMs: 10_000, forward: true, lengthMs: 0) == 15_000, "hold forward: unknown length")
    // Four seconds of holding = 16 ticks: 7 × 0.5 steps, then 9 × 1.5 steps = 17 steps.
    var t: Int64 = 0
    for i in 1...16 { t = HoldSeek.next(t, heldMs: Int64(i) * HoldSeek.tickMs, stepMs: 10_000, forward: true, lengthMs: 10_000_000) }
    check(t == 170_000, "hold: 4 s held moves 17 steps \(t)")

    // ---------- Repeat last line ----------
    let starts: [Int64] = [10_000, 14_000, 20_000, 26_000]
    check(RepeatLine.target(starts: starts, positionMs: 21_000, depth: 0) == 19_750, "repeat: the line that started last")
    check(RepeatLine.target(starts: starts, positionMs: 20_200, depth: 0) == 13_750, "repeat: a line just starting isn't the last one")
    check(RepeatLine.target(starts: starts, positionMs: 21_000, depth: 1) == 13_750, "repeat again: one more line back")
    check(RepeatLine.target(starts: starts, positionMs: 9_000, depth: 0) == nil, "repeat: no line yet")
    check(RepeatLine.target(starts: [], positionMs: 9_000, depth: 0) == nil && RepeatLine.fallback(9_000) == 4_000 && RepeatLine.fallback(3_000) == 0, "repeat: else back 5 s")
    check(RepeatLine.depth(previous: 0, sinceLastMs: 2_000) == 1 && RepeatLine.depth(previous: 1, sinceLastMs: 3_999) == 2, "repeat: again within 4 s")
    check(RepeatLine.depth(previous: 2, sinceLastMs: 4_000) == 0, "repeat: after 4 s starts over")

    // ---------- Chapter ticks ----------
    let ch = [Chapter(startMs: 0, title: "A"), Chapter(startMs: 30_000, title: "B"), Chapter(startMs: 30_000, title: "B2"), Chapter(startMs: 90_000, title: "C"), Chapter(startMs: 150_000, title: "late")]
    check(ChapterTicks.fractions(ch, durationMs: 120_000) == [0.25, 0.75], "ticks: not the first, no repeats, inside the video")
    check(ChapterTicks.fractions(ch, durationMs: 0).isEmpty, "ticks: unknown length")

    // ---------- The line under the title ----------
    check(PlayingLine.resolution(width: 3840, height: 1600) == "4K" && PlayingLine.resolution(width: 1920, height: 800) == "1080p", "resolution: wide films")
    check(PlayingLine.resolution(width: 1280, height: 534) == "720p" && PlayingLine.resolution(width: 720, height: 480) == "480p", "resolution: smaller")
    check(PlayingLine.resolution(width: 0, height: 0) == nil, "resolution: unknown")
    check(PlayingLine.playing(width: 1920, height: 1080, codec: "HEVC", bitsPerSecond: 12_400_000) == "playing 1080p HEVC 12 Mbps", "playing line")
    check(PlayingLine.playing(width: 0, height: 0, codec: "—", bitsPerSecond: 0) == nil, "playing: nothing known yet")
    check(PlayingLine.line(note: "1080p · WEB-DL · TorBox", playing: "playing 1080p HEVC") == "1080p · WEB-DL · TorBox  ·  playing 1080p HEVC", "stream line joined")
    check(PlayingLine.line(note: "", playing: nil) == nil, "stream line: nothing")
    check(PlayingLine.resuming(754_000) == "Resuming at 12:34" && PlayingLine.resuming(0) == nil, "resuming note")

    // ---------- Open in another player ----------
    let link = URL(string: "https://dl.example.com/f/Film.2024.mkv?token=a&b=c")!
    let vlc = ExternalPlayers.all.first { $0.name == "VLC" }!
    let vlcLink = ExternalPlayers.link(vlc, video: link)?.absoluteString ?? ""
    check(vlcLink.hasPrefix("vlc-x-callback://x-callback-url/stream?url=https") && vlcLink.contains("%3Ftoken%3Da%26b%3Dc"), "VLC: link encoded \(vlcLink)")
    let infuse = ExternalPlayers.all.first { $0.name == "Infuse" }!
    check(ExternalPlayers.link(infuse, video: link)?.absoluteString.hasPrefix("infuse://x-callback-url/play?url=https%3A") == true, "Infuse link")
    let np = ExternalPlayers.all.first { $0.name == "nPlayer" }!
    check(ExternalPlayers.link(np, video: link)?.absoluteString.hasPrefix("nplayer-https://dl.example.com") == true, "nPlayer link")
    check(ExternalPlayers.schemes.contains("vlc-x-callback") && ExternalPlayers.schemes.contains("nplayer-http") && ExternalPlayers.all.count <= 5, "short list of schemes")
    check(ExternalPlayers.allowed(link, headers: ["User-Agent": "x"], sourceKey: false, localFile: false), "a plain link may go")
    check(!ExternalPlayers.allowed(link, headers: ["X-Emby-Token": "t"], sourceKey: false, localFile: false), "never with a sign-in header")
    check(!ExternalPlayers.allowed(link, headers: [:], sourceKey: true, localFile: false), "never the user's own server")
    check(!ExternalPlayers.allowed(URL(fileURLWithPath: "/tmp/a.mkv"), headers: [:], sourceKey: false, localFile: true), "never a local file")
    check(!ExternalPlayers.allowed(URL(string: "https://u:p@host/a.mkv")!, headers: [:], sourceKey: false, localFile: false), "never a link with a login")

    // ---------- Chosen ----------
    let rd = AddonStream(addonName: "Torrentio", name: "Torrentio\n[RD+] 1080p", description: "Film.1080p.WEB 2 GB", url: "https://x/1")
    check(StreamPicker.why(rd, oneTap: true).hasPrefix("Chosen by Dipash · Torrentio · link marked ready"), "why: one-tap, ready \(StreamPicker.why(rd, oneTap: true))")
    let torrent = AddonStream(addonName: "Torrentio", name: "Torrentio 1080p", description: "x", url: nil, infoHash: "abc")
    check(StreamPicker.why(torrent, oneTap: false) == "Picked by you · Torrentio · torrent through the service · Torrentio 1080p", "why: by hand, torrent")

    // ---------- Online subtitles ----------
    func r(_ l: String, _ src: String = "OpenSubtitles v3") -> SubtitleResult { SubtitleResult(label: l, lang: l, source: src, url: "https://s/\(l)\(src)") }
    let ranked = [r("en"), r("en", "A"), r("en", "B"), r("en", "C"), r("hi"), r("fr")]
    let panel = SubtitleFinder.forPanel(ranked, languages: ["en", "hin", "en"])
    check(panel.shown.count == 4 && panel.more == 2 && panel.shown.last?.lang == "hi", "panel: 3 per language, the rest behind More")
    check(SubtitleFinder.explain([]) == SubtitleFinder.noSources, "explain: no sources")
    let e = SubtitleFinder.explain([SubtitleAnswer(addon: "Subs A", results: [], error: "didn't answer within 15 s"),
                                    SubtitleAnswer(addon: "Subs B", results: [], error: nil)])
    check(e == "Subs A didn't answer within 15 s. Subs B has no subtitles for this title.", "explain: plain reasons \(e)")
    check(SubtitleFinder.explain([SubtitleAnswer(addon: "OpenSubtitles", results: [], error: "OpenSubtitles rejected the API key")]) == "OpenSubtitles rejected the API key.", "explain: no doubled name")
    check(Addons.subtitleAnswer(addonName: "A", code: 500, data: Data()).error == "answered with an error (500)", "answer: server error")
    check(Addons.subtitleAnswer(addonName: "A", code: 200, data: Data("<html>".utf8)).error == "sent an answer Dipash couldn't read", "answer: unreadable")
    let ok = Addons.subtitleAnswer(addonName: "A", code: 200, data: Data(#"{"subtitles":[{"url":"https://s/1.srt","lang":"eng"}]}"#.utf8))
    check(ok.error == nil && ok.results.first?.lang == "en", "answer: subtitles read")
    check(Addons.subtitleAnswer(addonName: "A", code: 200, data: Data(#"{"subtitles":[]}"#.utf8)).results.isEmpty, "answer: none, no error")

    // ---------- Best online subtitle added quietly ----------
    let online = [r("fr"), r("hi"), r("en")]
    check(AutoSubtitle.pick(remembered: nil, autoOn: true, languages: ["en", "hi"], trackLanguages: ["fr"], results: online)?.lang == "en", "auto: first preferred language")
    check(AutoSubtitle.pick(remembered: nil, autoOn: true, languages: ["en"], trackLanguages: ["eng"], results: online) == nil, "auto: a track already in English")
    check(AutoSubtitle.pick(remembered: nil, autoOn: false, languages: ["en"], trackLanguages: [], results: online) == nil, "auto: subtitles not on by preference")
    check(AutoSubtitle.pick(remembered: "off", autoOn: true, languages: ["en"], trackLanguages: [], results: online) == nil, "auto: this title's subtitles were off")
    check(AutoSubtitle.pick(remembered: "hi", autoOn: false, languages: ["en"], trackLanguages: [], results: online)?.lang == "hi", "auto: this title's last language first")
    check(AutoSubtitle.pick(remembered: nil, autoOn: true, languages: ["ja"], trackLanguages: [], results: online) == nil, "auto: none in the language")

    // ---------- Watched at 90 % (Android WATCHED_FRACTION) ----------
    check(LibraryData.isFinished(position: 5_400_000, duration: 6_000_000), "watched at 90 %")
    check(!LibraryData.isFinished(position: 5_399_999, duration: 6_000_000), "not watched just under 90 %")
    check(!LibraryData.isFinished(position: 9_990_000, duration: 0), "no length: not watched")
    check(LibraryData.isFinished(position: 10_200_000, duration: 10_800_000), "a 3-hour film 10 min from the end is watched")
}
