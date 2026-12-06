import SwiftUI

/// App-wide state: add-ons, debrid accounts, library. Everything stays on the phone; keys in the Keychain.
@MainActor
final class AppModel: ObservableObject {
    let secrets: SecretStore
    let torBox: TorBox
    let realDebrid: RealDebrid
    let tmdb: Tmdb

    @Published private(set) var addons: [Addon] = []
    @Published private(set) var library: LibraryData
    @Published var torBoxConnected = false
    @Published var realDebridConnected = false
    @Published var tmdbConnected = false
    @Published var settings: AppSettings { didSet { if settings != oldValue { settings.save(settingsFile) } } }
    @Published var alert: String?

    private let dir: URL
    private var libraryFile: URL { dir.appendingPathComponent("library.json") }
    private var addonsFile: URL { dir.appendingPathComponent("addons.json") }
    private var settingsFile: URL { dir.appendingPathComponent("settings.json") }

    init() {
        let base = (FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory)
            .appendingPathComponent("Dipash", isDirectory: true)
        try? FileManager.default.createDirectory(at: base, withIntermediateDirectories: true)
        let store = KeychainSecretStore()
        let tb = TorBox(secrets: store)
        let rd = RealDebrid(secrets: store)
        let md = Tmdb(secrets: store)
        dir = base
        secrets = store
        torBox = tb
        realDebrid = rd
        tmdb = md
        settings = AppSettings.load(base.appendingPathComponent("settings.json"))
        library = LibraryData.load(base.appendingPathComponent("library.json"))
        if let d = try? Data(contentsOf: base.appendingPathComponent("addons.json")) { addons = Addons.decodeList(d) }
        torBoxConnected = tb.isConnected
        realDebridConnected = rd.isConnected
        tmdbConnected = md.isConnected
    }

    // ---------- Add-ons ----------

    func install(_ input: String) async throws -> Addon {
        let a = try await Addons.fetchManifest(input)
        if let i = addons.firstIndex(where: { $0.url == a.url }) { addons[i] = a } else { addons.append(a) }
        saveAddons()
        return a
    }

    func remove(_ addon: Addon) {
        addons.removeAll { $0.url == addon.url }
        saveAddons()
    }

    func move(from: IndexSet, to: Int) {
        addons.move(fromOffsets: from, toOffset: to)
        saveAddons()
    }

    private func saveAddons() { try? Addons.encodeList(addons).write(to: addonsFile, options: .atomic) }

    func streamAddons(type: TitleType, videoId: String) -> [Addon] {
        addons.filter { $0.manifest.serves("stream", type: type.rawValue, id: videoId) }
    }

    // ---------- Debrid ----------

    /// The service that turns torrents into links: TorBox first (the user's order), then Real-Debrid.
    var torrentService: DebridService? {
        if torBoxConnected { return torBox }
        if realDebridConnected { return realDebrid }
        return nil
    }

    func service(for tag: String?) -> DebridService? {
        switch tag {
        case "TB": return torBoxConnected ? torBox : nil
        case "RD": return realDebridConnected ? realDebrid : nil
        default: return torrentService
        }
    }

    func refreshAccounts() {
        torBoxConnected = torBox.isConnected
        realDebridConnected = realDebrid.isConnected
        tmdbConnected = tmdb.isConnected
    }

    /// One-tap's size limit and language order, from Settings.
    var pickerPrefs: StreamPicker.Prefs {
        StreamPicker.Prefs(maxGb: settings.effectiveMaxGb, languages: [settings.preferredAudio, settings.fallbackAudio].filter { !$0.isEmpty })
    }

    // ---------- Library ----------

    func inWatchlist(_ t: Title) -> Bool { library.inWatchlist(t.id) }

    func toggleWatchlist(_ t: Title) {
        library.toggleWatchlist(t)
        objectWillChange.send()
        library.save(libraryFile)
    }

    func record(key: String, title: Title, episodeLine: String?, position: Int64, duration: Int64) {
        guard duration > 0, position > 0 else { return }
        if Self.isWatchKey(key) {
            library.recordRecent(key: key, position: position, duration: duration)
            objectWillChange.send()
            library.save(libraryFile)
            return
        }
        library.record(key: key, title: title, episodeLine: episodeLine, position: position, duration: duration)
        objectWillChange.send()
        library.save(libraryFile)
    }

    static func isWatchKey(_ key: String) -> Bool { key.hasPrefix("link:") || key.hasPrefix("file:") }

    /// Where to start: nothing when Resume is off in Settings.
    func resumeMs(_ key: String) -> Int64 {
        guard settings.resume else { return 0 }
        return (Self.isWatchKey(key) ? library.recentResumeMs(key) : library.resumeMs(key)) ?? 0
    }

    func touchRecent(_ v: RecentVideo) {
        library.touchRecent(v)
        objectWillChange.send()
        library.save(libraryFile)
    }

    func removeRecent(_ key: String) {
        library.recent.removeAll { $0.key == key }
        objectWillChange.send()
        library.save(libraryFile)
    }

    // ---------- Privacy, backup ----------

    func clearHistory() {
        library.progress = [:]
        library.recent = []
        objectWillChange.send()
        library.save(libraryFile)
    }

    func clearWatchlist() {
        library.watchlist = []
        objectWillChange.send()
        library.save(libraryFile)
    }

    func forgetTracks() {
        settings.showAudio = [:]
        settings.showSubtitle = [:]
    }

    func clearCache() { HTTP.config.urlCache?.removeAllCachedResponses() }

    var cacheBytes: Int { HTTP.config.urlCache?.currentDiskUsage ?? 0 }

    /// Library, add-on addresses and settings in one file. Keys are never included.
    func backupFile() -> URL? {
        let out: [String: Any] = [
            "app": "Dipash", "version": 1,
            "library": (try? JSONSerialization.jsonObject(with: JSONEncoder().encode(library))) ?? [:],
            "addons": app_addonUrls(),
            "settings": (try? JSONSerialization.jsonObject(with: JSONEncoder().encode(settings))) ?? [:],
        ]
        guard let data = try? JSONSerialization.data(withJSONObject: out, options: [.prettyPrinted]) else { return nil }
        let f = FileManager.default.temporaryDirectory.appendingPathComponent("Dipash backup.json")
        do { try data.write(to: f, options: .atomic); return f } catch { return nil }
    }

    private func app_addonUrls() -> [String] { addons.map { $0.url } }

    /// Restores a backup made above. Add-ons are reinstalled from their addresses.
    func restore(from url: URL) async -> String {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url), let o = (try? JSONSerialization.jsonObject(with: data)) as? JSONObject, o.str("app") == "Dipash" else {
            return "That file isn't a Dipash backup"
        }
        if let l = o["library"], let d = try? JSONSerialization.data(withJSONObject: l), let lib = try? JSONDecoder().decode(LibraryData.self, from: d) {
            library = lib
            library.save(libraryFile)
        }
        if let st = o["settings"], let d = try? JSONSerialization.data(withJSONObject: st), let s = try? JSONDecoder().decode(AppSettings.self, from: d) {
            settings = s
        }
        var failed = 0
        for u in o.strings("addons") where !addons.contains(where: { $0.url == u }) {
            if (try? await install(u)) == nil { failed += 1 }
        }
        objectWillChange.send()
        return failed == 0 ? "Restored" : "Restored. \(failed) add-on(s) couldn't be reached and were skipped."
    }

    func forget(_ key: String) {
        library.progress[key] = nil
        objectWillChange.send()
        library.save(libraryFile)
    }
}
