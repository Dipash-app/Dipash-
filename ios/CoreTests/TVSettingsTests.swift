import Foundation

/// Apple TV catch-up, batch 5: older settings (Theme page notes, One-tap order moved with buttons, the TV's subtitle
/// and DNS wording).
func runTVSettingsTests() {
    // ---------- Accent note (shared by the iPhone's Appearance and the TV's Theme page) ----------
    let ivory = Look(mode: .dark, dark: .ivory, light: .lumiere)
    check(Look.accentNote(look: ivory, accent: .signature, systemDark: true)?.hasPrefix("Ivory & Gold keeps its own accent") == true,
          "accent note: a palette with its own accent")
    check(Look.accentNote(look: Look(), accent: .signature, systemDark: true) == nil, "accent note: nothing on Obsidian")
    let light = Look(mode: .light, dark: .obsidian, light: .lumiere)
    let lightNote = Look.accentNote(look: light, accent: .signature, systemDark: true) ?? ""
    check(lightNote.hasPrefix("On light palettes") && lightNote.hasSuffix("dark palettes."), "accent note: light, accent offered \(lightNote)")
    if let notOffered = AccentChoice.allCases.first(where: { !$0.offeredOn(PaletteValues.lumiere) }) {
        check(Look.accentNote(look: light, accent: notOffered, systemDark: true)?.hasSuffix("the palette's own accent is used.") == true,
              "accent note: light, accent not offered")
    }
    let autoLook = Look(mode: .auto, dark: .plum, light: .sepia)
    check(Look.accentNote(look: autoLook, accent: .signature, systemDark: true) == nil, "accent note: Auto on the TV is the dark palette")

    // ---------- Mode line on the TV ----------
    check(autoLook.tvModeLine() == "Follows your phone; on this Apple TV that is Plum, your dark palette.", "TV mode line: Auto \(autoLook.tvModeLine())")
    check(light.tvModeLine() == "Your light palette: Lumière.", "TV mode line: Light \(light.tvModeLine())")
    check(Look(mode: .black, dark: .nord, light: .lumiere).tvModeLine().hasSuffix(": Nord."), "TV mode line: Black")

    // ---------- One-tap order with buttons ----------
    let d = StreamPicker.defaultOrder
    check(StreamPicker.stored(d).isEmpty, "order: the default is stored as empty")
    let up = StreamPicker.moved(d, at: 2, by: -1)
    check(up.map(\.code) == ["TB:1080p", "RD:1080p", "TB:720p", "RD:720p"], "order: move up \(up.map(\.code))")
    check(StreamPicker.stored(up) == up.map(\.code), "order: a changed order is stored")
    check(StreamPicker.moved(d, at: 0, by: -1) == d, "order: the first can't move up")
    check(StreamPicker.moved(d, at: 3, by: 1) == d, "order: the last can't move down")
    check(StreamPicker.moved(d, at: 9, by: 1) == d, "order: out of range is ignored")
    check(StreamPicker.moved(d, at: 0, by: 1).first == StreamPicker.Step("TB", "720p"), "order: move down")
    check(StreamPicker.removing(d, at: 1).count == 3, "order: remove")
    check(StreamPicker.removing([StreamPicker.Step("AD", "1080p")], at: 0) == d, "order: removing the last brings back the default")
    check(StreamPicker.canAdd(StreamPicker.Step("AD", "1080p"), to: d, allow4K: false), "order: add a new step")
    check(!StreamPicker.canAdd(StreamPicker.Step("TB", "1080p"), to: d, allow4K: true), "order: not a step already there")
    check(!StreamPicker.canAdd(StreamPicker.Step("TB", "2160p"), to: d, allow4K: false), "order: 4K needs Allow 4K")
    check(StreamPicker.canAdd(StreamPicker.Step("TB", "2160p"), to: d, allow4K: true), "order: 4K with Allow 4K")

    // ---------- Subtitle and DNS wording on the TV ----------
    check(SubtitleFinder.onTV(SubtitleFinder.noSources) == SubtitleFinder.noSourcesTV, "subtitles: the TV's no-source message")
    check(SubtitleFinder.noSourcesTV.contains("Settings → Accounts → OpenSubtitles") && !SubtitleFinder.noSourcesTV.contains("Settings → Subtitles"),
          "subtitles: names the TV's place")
    check(SubtitleFinder.onTV("Add your OpenSubtitles API key in Settings → Subtitles") == "Add your OpenSubtitles API key in Settings → Accounts → OpenSubtitles",
          "subtitles: the key message")
    check(SubtitleFinder.onTV(SubtitleFinder.noImdb) == SubtitleFinder.noImdb, "subtitles: other problems unchanged")
    check(DnsChoice.system.tvLabel == "This TV's own" && DnsChoice.cloudflare.tvLabel == "Cloudflare", "DNS: TV labels")
    check(DnsChoice.onTV("so Dipash is using the phone's own DNS.") == "so Dipash is using this Apple TV's own DNS.", "DNS: TV note")
}
