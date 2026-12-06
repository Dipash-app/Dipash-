import SwiftUI

/// App-wide state: add-ons, debrid accounts, library. Everything stays on the phone; keys in the Keychain.
@MainActor
final class AppModel: ObservableObject, PortableHost {
    let secrets: SecretStore
    let torBox: TorBox
    let realDebrid: RealDebrid
    let tmdb: Tmdb
    let allDebrid: AllDebrid
    let premiumize: Premiumize
    let mdbList: MdbList
    let trakt: Trakt
    let openSubtitles: OpenSubtitles
    let moments: MomentStore

    @Published private(set) var addons: [Addon] = []
    @Published private(set) var library: LibraryData
    @Published var torBoxConnected = false
    @Published var realDebridConnected = false
    @Published var tmdbConnected = false
    @Published var allDebridConnected = false
    @Published var premiumizeConnected = false
    @Published var mdbListConnected = false
    @Published var traktUser: String?
    @Published var openSubtitlesConnected = false
    @Published private(set) var momentList: [Moment] = []
    @Published var traktNote: String?
    private var lastTraktImport = Date.distantPast
    @Published var settings: AppSettings { didSet { if settings != oldValue { settings.save(settingsFile) } } }
    @Published var alert: String?

    private let dir: URL
    private var libraryFile: URL { dir.appendingPathComponent("library.json") }
    private var addonsFile: URL { dir.appendingPathComponent("addons.json") }
    private var settingsFile: URL { dir.appendingPathComponent("settings.json") }
    /// Add-ons switched off on another device: kept (not installed) so they're passed on as they were.
    private var addonsOffFile: URL { dir.appendingPathComponent("addons-off.json") }
    /// Settings from Android that this app has no control for (theme, accent, …), passed on unchanged.
    private var settingsExtrasFile: URL { dir.appendingPathComponent("settings-portable.json") }
    private var addonsOff: [String] = []
    private var settingsExtras: JSONObject = [:]
    private(set) lazy var connect = ConnectService(model: self)
    private(set) lazy var syncFile = SyncFile(host: self)
    @Published var syncNote: String?

    init() {
        let base = (FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory)
            .appendingPathComponent("Dipash", isDirectory: true)
        try? FileManager.default.createDirectory(at: base, withIntermediateDirectories: true)
        let store = KeychainSecretStore()
        PortableSecrets.migrate(store)
        let tb = TorBox(secrets: store)
        let rd = RealDebrid(secrets: store)
        let md = Tmdb(secrets: store)
        dir = base
        secrets = store
        torBox = tb
        realDebrid = rd
        tmdb = md
        allDebrid = AllDebrid(secrets: store)
        premiumize = Premiumize(secrets: store)
        let caches = (FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory)
        mdbList = MdbList(secrets: store, dir: caches.appendingPathComponent("ratings", isDirectory: true))
        trakt = Trakt(secrets: store)
        openSubtitles = OpenSubtitles(secrets: store)
        moments = MomentStore(dir: base.appendingPathComponent("moments", isDirectory: true))
        settings = AppSettings.load(base.appendingPathComponent("settings.json"))
        library = LibraryData.load(base.appendingPathComponent("library.json"))
        if let d = try? Data(contentsOf: base.appendingPathComponent("addons.json")) { addons = Addons.decodeList(d) }
        torBoxConnected = tb.isConnected
        realDebridConnected = rd.isConnected
        tmdbConnected = md.isConnected
        allDebridConnected = allDebrid.isConnected
        premiumizeConnected = premiumize.isConnected
        mdbListConnected = mdbList.isConnected
        traktUser = trakt.user
        openSubtitlesConnected = openSubtitles.isConnected
        momentList = moments.all
        if let d = try? Data(contentsOf: base.appendingPathComponent("addons-off.json")), let a = try? JSONDecoder().decode([String].self, from: d) { addonsOff = a }
        if let d = try? Data(contentsOf: base.appendingPathComponent("settings-portable.json")), let o = (try? JSONSerialization.jsonObject(with: d)) as? JSONObject { settingsExtras = o }
    }

    // ---------- Moving between devices (PortableHost) ----------

    var secretStore: SecretStore { secrets }
    var libraryData: LibraryData { library }

    func libraryChanged() {
        objectWillChange.send()
        library.save(libraryFile)
    }

    /// Keys changed (setup transfer or key vault): every service reads them afresh.
    func secretsChanged() { refreshAccounts() }

    func addonList() -> [(String, Bool)] { addons.map { ($0.url, true) } + addonsOff.map { ($0, false) } }

    func setAddons(_ wanted: [(String, Bool)], removeOthers: Bool) async {
        for (url, on) in wanted {
            if on {
                addonsOff.removeAll { $0 == url }
                if !addons.contains(where: { $0.url == url }) { _ = try? await install(url) }
            } else {
                addons.removeAll { $0.url == url }
                if !addonsOff.contains(url) { addonsOff.append(url) }
            }
        }
        if removeOthers {
            let keep = Set(wanted.map { $0.0 })
            addons.removeAll { !keep.contains($0.url) }
            addonsOff.removeAll { !keep.contains($0) }
        }
        saveAddons()
    }

    func portableSettings() -> JSONObject { settings.portable(base: settingsExtras) }

    func applyPortableSettings(_ o: JSONObject) {
        settingsExtras = o
        if let d = try? JSONSerialization.data(withJSONObject: o) { try? d.write(to: settingsExtrasFile, options: .atomic) }
        var s = settings
        s.apply(portable: o)
        settings = s
    }

    /// When the app opens: the sync file, at most every 15 minutes.
    func syncIfDue() async {
        connect.appActive()
        async let trakt: Void = importTraktIfDue()
        if let note = await syncFile.syncIfDue() {
            syncNote = note
            secretsChanged()
        }
        await trakt
    }

    /// Another device handed over what it was playing: keep its place as this device's own, so Play resumes there.
    func acceptHandoff(_ s: PlaybackSession) {
        guard let imdb = s.imdbId, s.durationMs > 0 else { return }
        let parts = s.title.components(separatedBy: " · ")
        let t = Title(id: imdb, type: s.season != nil ? .series : .movie, name: parts.first ?? s.title,
                      poster: "https://images.metahub.space/poster/medium/\(imdb)/img",
                      background: "https://images.metahub.space/background/medium/\(imdb)/img")
        library.record(key: s.contentId, title: t, episodeLine: parts.count > 1 ? parts.dropFirst().joined(separator: " · ") : nil,
                       position: s.positionMs, duration: s.durationMs)
        libraryChanged()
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

    private func saveAddons() {
        try? Addons.encodeList(addons).write(to: addonsFile, options: .atomic)
        if let d = try? JSONEncoder().encode(addonsOff) { try? d.write(to: addonsOffFile, options: .atomic) }
    }

    func streamAddons(type: TitleType, videoId: String) -> [Addon] {
        addons.filter { $0.manifest.serves("stream", type: type.rawValue, id: videoId) }
    }

    // ---------- Debrid ----------

    /// The service that turns torrents into links: TorBox first (the user's order), then Real-Debrid,
    /// then AllDebrid, then Premiumize.
    var torrentService: DebridService? {
        if torBoxConnected { return torBox }
        if realDebridConnected { return realDebrid }
        if allDebridConnected { return allDebrid }
        if premiumizeConnected { return premiumize }
        return nil
    }

    /// A connected service that can say which torrents it already holds (TorBox, else Premiumize).
    var cacheService: DebridService? {
        if torBoxConnected { return torBox }
        if premiumizeConnected { return premiumize }
        return nil
    }

    var debridConnected: Bool { torrentService != nil }

    func service(for tag: String?) -> DebridService? {
        switch tag {
        case "TB": return torBoxConnected ? torBox : nil
        case "RD": return realDebridConnected ? realDebrid : nil
        case "AD": return allDebridConnected ? allDebrid : nil
        case "PM": return premiumizeConnected ? premiumize : nil
        default: return torrentService
        }
    }

    func refreshAccounts() {
        torBoxConnected = torBox.isConnected
        realDebridConnected = realDebrid.isConnected
        tmdbConnected = tmdb.isConnected
        allDebridConnected = allDebrid.isConnected
        premiumizeConnected = premiumize.isConnected
        mdbListConnected = mdbList.isConnected
        traktUser = trakt.user
        openSubtitlesConnected = openSubtitles.isConnected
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
        let listed = library.inWatchlist(t.id)
        if trakt.isConnected, t.isImdb { Task { try? await trakt.setWatchlisted(imdbId: t.id, type: t.type, listed: listed) } }
    }

    func isFavourite(_ t: Title) -> Bool { library.isFavourite(t.id) }

    func toggleFavourite(_ t: Title) {
        library.toggleFavourite(t)
        objectWillChange.send()
        library.save(libraryFile)
    }

    /// Marks a film or episode watched or not, by hand; Trakt hears about it when signed in.
    func setWatched(key: String, title: Title, episodeLine: String?, watched: Bool) {
        library.setWatched(key: key, title: title, episodeLine: episodeLine, watched: watched)
        objectWillChange.send()
        library.save(libraryFile)
        if trakt.isConnected { Task { try? await trakt.setWatched(keys: [key], watched: watched) } }
    }

    // ---------- Trakt ----------

    /// Brings Trakt's watched history and watchlist in. Returns a summary line.
    @discardableResult
    func importTrakt() async throws -> String {
        let watched = try await trakt.watched()
        let list = try await trakt.watchlist()
        var w = 0, l = 0
        for item in watched where library.progress[item.key]?.finished != true {
            let id = String(item.key.split(separator: ":").first ?? "")
            let parts = item.title.components(separatedBy: " · ")
            let t = Title(id: id, type: item.type, name: parts.first ?? item.title,
                          poster: "https://images.metahub.space/poster/medium/\(id)/img",
                          background: "https://images.metahub.space/background/medium/\(id)/img")
            library.setWatched(key: item.key, title: t, episodeLine: parts.count > 1 ? parts[1] : nil, watched: true)
            w += 1
        }
        for t in list where !library.inWatchlist(t.imdbId) {
            library.toggleWatchlist(Title(id: t.imdbId, type: t.type, name: t.title,
                                          poster: "https://images.metahub.space/poster/medium/\(t.imdbId)/img",
                                          background: "https://images.metahub.space/background/medium/\(t.imdbId)/img", year: t.year))
            l += 1
        }
        objectWillChange.send()
        library.save(libraryFile)
        lastTraktImport = Date()
        let note = "Imported \(w) watched and \(l) watchlist titles from Trakt."
        traktNote = note
        return note
    }

    /// When the app opens: at most every six hours.
    func importTraktIfDue() async {
        guard trakt.isConnected, Date().timeIntervalSince(lastTraktImport) > 6 * 3600 else { return }
        lastTraktImport = Date()
        _ = try? await importTrakt()
    }

    /// Scrobbling from the player: start, pause and stop with the percentage watched.
    func scrobble(key: String, _ action: Trakt.Scrobble, positionMs: Int64, durationMs: Int64) {
        guard trakt.isConnected, durationMs > 0, key.hasPrefix("tt") else { return }
        let pct = Double(positionMs) / Double(durationMs) * 100
        Task { try? await trakt.scrobble(key: key, action, progress: pct) }
    }

    // ---------- Moments ----------

    @discardableResult
    func addMoment(_ m: Moment) -> Moment { let r = moments.add(m); momentList = moments.all; return r }
    func setMomentNote(_ id: String, _ note: String) { moments.setNote(id, note); momentList = moments.all }
    func deleteMoment(_ id: String) { moments.delete(id); momentList = moments.all }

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
        let now = Date()
        library.watchlist.forEach { library.watchlistAt[$0.id] = now }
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
        guard let data = try? Data(contentsOf: url), let o = (try? JSONSerialization.jsonObject(with: data)) as? JSONObject, ["Dipash", "Cinemora"].contains(o.str("app") ?? "") else {
            return "That file isn't a Dipash backup"
        }
        // A backup from Dipash for Android.
        if o["library"] is [Any] {
            do { return try await PortableBackup.restore(self, o) + "." } catch { return error.localizedDescription }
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
