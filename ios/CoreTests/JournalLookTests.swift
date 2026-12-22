import Foundation

/// Cinema Journal look (iPhone): the switch, the palettes and what stays on this device.
func runJournalLookTests() async {
    var s = AppSettings()
    check(!s.journal && s.journalPalette == .ink, "journal off by default, Ink")
    check(s.palette(systemDark: true, phone: true) == .obsidian, "off: the theme's palette")
    s.journal = true
    check(s.palette(systemDark: true, phone: true) == .journalInk, "on, phone: Ink")
    check(s.palette(systemDark: true, phone: false) == .obsidian, "on, iPad or TV: unchanged")
    check(s.accentHex(systemDark: true, phone: true) == 0xB98B64, "Ink brass accent")
    s.journalPalette = .paper
    check(s.forcedDark(phone: true) == false && s.palette(systemDark: true, phone: true) == .journalPaper, "Paper is light")
    s.journalPalette = .yours
    s.look = Look.fromLegacy(.lumiere)
    check(s.palette(systemDark: true, phone: true) == .lumiere && s.forcedDark(phone: true) == false, "Your theme follows the app theme")
    s.accent = .rose
    check(s.accentHex(systemDark: true, phone: true) == AccentChoice.rose.on(.lumiere), "Your theme keeps the accent")
    let data = try! JSONEncoder().encode(s)
    let back = try! JSONDecoder().decode(AppSettings.self, from: data)
    check(back.journal && back.journalPalette == .yours, "journal settings saved in settings.json")
    let old = try! JSONDecoder().decode(AppSettings.self, from: Data(#"{"theme":"Midnight"}"#.utf8))
    check(!old.journal && old.journalPalette == .ink, "older settings files load with the Journal off")
    check(JournalPalette.parse("Nope") == .ink && JournalPalette.parse("Noir") == .noir, "palette names as Android's")
}
