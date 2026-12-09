import Foundation

/// Cinema Tools on Apple TV: left/right steps and getting an online subtitle into a file.
@MainActor
func runTVToolsTests() {
    // ---------- Steps ----------
    check(RemoteStep.int(0, by: 5, in: -50...50) == 5 && RemoteStep.int(0, by: -5, in: -50...50) == -5, "step from 0")
    check(RemoteStep.int(50, by: 5, in: -50...50) == 50 && RemoteStep.int(-50, by: -5, in: -50...50) == -50, "step clamps")
    check(RemoteStep.int(7, by: 5, in: -50...50) == 10 && RemoteStep.int(7, by: -5, in: -50...50) == 5, "step snaps to grid")
    check(RemoteStep.int(-7, by: 5, in: -50...50) == -5 && RemoteStep.int(-7, by: -5, in: -50...50) == -10, "step snaps negative")
    check(RemoteStep.int(95, by: 5, in: 0...100) == 100 && RemoteStep.int(0, by: -5, in: 0...100) == 0, "bass range")
    check(RemoteStep.int(120, by: 0, in: 0...100) == 100, "step zero clamps")

    check(RemoteStep.pick(SubSize.normal, 1, in: SubSize.allCases) == .large && RemoteStep.pick(SubSize.huge, 1, in: SubSize.allCases) == .huge, "pick up")
    check(RemoteStep.pick(SubSize.small, -1, in: SubSize.allCases) == .small && RemoteStep.pick(SubSize.normal, -1, in: SubSize.allCases) == .small, "pick down")
    check(RemoteStep.pick(30, 1, in: AppSettings.boostChoices) == 0 && RemoteStep.pick(50, 1, in: AppSettings.boostChoices) == 100, "pick boost")
    check(RemoteStep.pick(EqPreset.voice, 1, in: EqPreset.allCases) == .voice && RemoteStep.pick(EqPreset.flat, 1, in: EqPreset.allCases) == .movie, "pick eq")

    check(RemoteStep.speed(1, 1) == 1.05 && RemoteStep.speed(1, -1) == 0.95, "speed step")
    check(RemoteStep.speed(PlayerSpeed.max, 1) == PlayerSpeed.max && RemoteStep.speed(PlayerSpeed.min, -1) == PlayerSpeed.min, "speed step clamps")

    check(!RemoteStep.pictureModes(current: .fit).contains(.custom) && RemoteStep.pictureModes(current: .custom).contains(.custom), "picture modes")
    check(RemoteStep.pictureModes(current: .zoom).first == .fit, "picture modes order")

    check(RemoteStep.signed(5) == "+5" && RemoteStep.signed(0) == "0" && RemoteStep.signed(-5) == "-5", "signed")
    check(RemoteStep.bassLabel(0) == "Off" && RemoteStep.bassLabel(100) == "+8 dB" && RemoteStep.bassLabel(50) == "+4 dB", "bass label")
    check(RemoteStep.boostLabel(0) == "Off" && RemoteStep.boostLabel(25) == "+25%", "boost label")
    check(RemoteStep.audioDelayLabel(0) == "In sync" && RemoteStep.audioDelayLabel(300) == "+0.3 s later" && RemoteStep.audioDelayLabel(-500) == "-0.5 s earlier", "audio delay label")

    // ---------- Online subtitles ----------
    check(SubtitleFetch.languages(["en", "", "hi", "en"]) == ["en", "hi"], "subtitle languages")
    check(SubtitleFetch.fileExtension("https://x/a.VTT?x=1") == "vtt" && SubtitleFetch.fileExtension("https://x/dl/123") == "srt"
          && SubtitleFetch.fileExtension("https://x/Film.ass") == "ass", "subtitle extension")
}

/// The online part that needs no network: a ready address is used as it is; one with neither fails.
@MainActor
func runTVToolsAsyncTests() async {
    let os = OpenSubtitles(secrets: MemorySecretStore())
    let ready = SubtitleResult(label: "A", lang: "en", source: "Addon", url: "https://x/a.srt")
    check((try? await SubtitleFetch.link(ready, os: os)) == "https://x/a.srt", "subtitle ready link")
    let none = SubtitleResult(label: "B", lang: "en", source: "Addon")
    check((try? await SubtitleFetch.link(none, os: os)) == nil, "subtitle without download")
    // An OpenSubtitles result without a key stops before any request, with the same message as the iPhone.
    let osOnly = SubtitleResult(label: "C", lang: "en", source: "OpenSubtitles", fileId: 42)
    do { _ = try await SubtitleFetch.link(osOnly, os: os); check(false, "subtitle needs key") }
    catch { check(error.localizedDescription.contains("OpenSubtitles API key"), "subtitle needs key: \(error.localizedDescription)") }
}
