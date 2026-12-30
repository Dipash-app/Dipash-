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
    /// Batch F: Memory Capsules (capsules.json, synced) and the prompts already shown (local only).
    let capsules: CapsuleStore
    /// Offline downloads (background transfers; files kept on this device only).
    let downloads: DownloadManager
    /// Batch E: people's TMDB credits for Connections (Caches, 14 days).
    let personWorks: PersonWorksStore
    /// The last Home that loaded, shown at once on the next launch (catalogue data only, this device's cache folder).
    let homeFeeds: HomeFeedCache
    /// Ready-made Home rows, each kept for a day (Caches/home/ready-rows).
    let readyRows: ReadyRowsStore
    /// One film tonight's choice for the evening (one small file on this device; not in backups, setup or sync).
    let tonightStore: TonightStore
    /// The Daily Edition's recent leads (dates and title ids; home/leads.json, this device only, never sent anywhere).
    let dailyLeads: DailyLeadStore
    /// Organise Home rows: the order, names and hidden rows (stored in settings.json as `homeRows`).
    @Published private(set) var homeLayout: HomeLayout
    /// Batch E: keywords of finished titles for Déjà vu (kept for good).
    let keywords: KeywordStore
    /// Batch E: Behind the film and photo fallback (Caches; 7 and 30 days).
    let wikidata: Wikidata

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
    @Published private(set) var capsuleList: [MemoryCapsule] = []
    /// Batch F: a title just finished in the player that may get the "Save a memory of …?" card (iPhone, iPad).
    @Published var capsuleCandidate: CapsuleCandidate?
    /// The lines of the last video whose subtitle file was read in the player, kept while the app runs, so the
    /// capsule editor's "Find the line" can search them without going online.
    private(set) var lastCues: (showKey: String, cues: [Cue])?
    @Published var traktNote: String?
    private var lastTraktImport = Date.distantPast
    @Published var settings: AppSettings { didSet { if settings != oldValue { settings.save(settingsFile) } } }
    /// The theme dice's look from before the last roll (Undo and long press), kept while the app runs, as on Android.
    private(set) var themeDice = ThemeDice()
    /// Settings' open page. Kept here because a look change redraws every screen (RootView's `.id(Theme.key)`), and
    /// Settings → Appearance has to be open again afterwards instead of falling back to the Settings list.
    @Published var settingsPath: [SettingsRoute] = []
    /// The part of Appearance last used and when, so the page scrolls back to it after that redraw.
    var appearanceAnchor: (id: String, at: Date)?
    /// The dice's message ("Plum · Emerald", with Undo), kept through the redraw; it goes after six seconds.
    @Published var diceNote: DiceNote?
    @Published var alert: String?
    /// An add-on's install link that opened the app, waiting for the user's yes or no (InstallLink).
    @Published var installLink: String?

    private let dir: URL
    private var libraryFile: URL { dir.appendingPathComponent("library.json") }
    private var addonsFile: URL { dir.appendingPathComponent("addons.json") }
    private var settingsFile: URL { dir.appendingPathComponent("settings.json") }
    /// Add-ons switched off on another device: kept (not installed) so they're passed on as they were.
    private var addonsOffFile: URL { dir.appendingPathComponent("addons-off.json") }
    /// Settings from Android that this app has no control for (theme, accent, …), passed on unchanged.
    private var settingsExtrasFile: URL { dir.appendingPathComponent("settings-portable.json") }
    /// Addresses of switched-off add-ons (shown on the Add-ons page so they can be turned back on).
    @Published private(set) var addonsOff: [String] = []
    /// The manifests of switched-off add-ons, when known, for their name, logo and description.
    @Published private(set) var offAddons: [Addon] = []
    private var offAddonsFile: URL { dir.appendingPathComponent("addons-off-manifests.json") }
    private var settingsExtras: JSONObject = [:]
    private(set) lazy var connect = ConnectService(model: self)
    private(set) lazy var syncFile = SyncFile(host: self)
    /// The Watch tab's own sources (Jellyfin, Emby, Plex, WebDAV) and M3U playlists; logins in the Keychain.
    private(set) lazy var sources = MediaSources(secrets: secrets, version: (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1")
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
        personWorks = PersonWorksStore(dir: caches.appendingPathComponent("connections", isDirectory: true))
        homeFeeds = HomeFeedCache(file: caches.appendingPathComponent("home", isDirectory: true).appendingPathComponent("feeds.json"))
        readyRows = ReadyRowsStore(dir: caches.appendingPathComponent("home", isDirectory: true).appendingPathComponent("ready-rows", isDirectory: true))
        tonightStore = TonightStore(file: base.appendingPathComponent("tonight.json"))
        dailyLeads = DailyLeadStore(file: base.appendingPathComponent("home", isDirectory: true).appendingPathComponent("leads.json"))
        keywords = KeywordStore(file: base.appendingPathComponent("keywords.json"))
        wikidata = Wikidata(dir: caches.appendingPathComponent("wikidata", isDirectory: true),
                            version: (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1")
        openSubtitles = OpenSubtitles(secrets: store)
        moments = MomentStore(dir: base.appendingPathComponent("moments", isDirectory: true))
        capsules = CapsuleStore(dir: base.appendingPathComponent("capsules", isDirectory: true))
        downloads = DownloadManager(dir: base)
        let loadedSettings = AppSettings.load(base.appendingPathComponent("settings.json"))
        settings = loadedSettings
        homeLayout = HomeLayout.decode(loadedSettings.homeRows)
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
        capsuleList = capsules.all
        if let d = try? Data(contentsOf: base.appendingPathComponent("addons-off.json")), let a = try? JSONDecoder().decode([String].self, from: d) { addonsOff = a }
        if let d = try? Data(contentsOf: base.appendingPathComponent("addons-off-manifests.json")) { offAddons = Addons.decodeList(d) }
        if let d = try? Data(contentsOf: base.appendingPathComponent("settings-portable.json")), let o = (try? JSONSerialization.jsonObject(with: d)) as? JSONObject { settingsExtras = o }
        downloads.attach(self)
        // Your Year in Film: the record of finishes starts from the finished history already here (once).
        if library.seedFinishesIfNeeded() { library.save(base.appendingPathComponent("library.json")) }
        convertOldMomentPictures()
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
                offAddons.removeAll { $0.url == url }
            } else {
                if let a = addons.first(where: { $0.url == url }), !offAddons.contains(where: { $0.url == url }) { offAddons.append(a) }
                addons.removeAll { $0.url == url }
                if !addonsOff.contains(url) { addonsOff.append(url) }
            }
        }
        if removeOthers {
            let keep = Set(wanted.map { $0.0 })
            addons.removeAll { !keep.contains($0.url) }
            addonsOff.removeAll { !keep.contains($0) }
            offAddons.removeAll { !keep.contains($0.url) }
        }
        saveAddons()
    }

    func portableSettings() -> JSONObject { settings.portable(base: settingsExtras) }

    // ---------- Organise Home rows ----------

    /// A new Home layout from Organise Home rows (Reset gives the default, stored as nothing).
    func setHomeLayout(_ l: HomeLayout) {
        guard l != homeLayout else { return }
        homeLayout = l
        settings.homeRows = l.isDefault ? "" : l.encode()
    }

    func portableHomeRows() -> [JSONObject]? { homeLayout.isDefault ? nil : homeLayout.json() }

    func applyHomeRows(_ list: [Any]) { setHomeLayout(HomeLayout.decode(list)) }

    func portableCapsules() -> [JSONObject] { capsules.portable() }

    @discardableResult
    func mergeCapsules(_ list: [JSONObject]) -> Int {
        let n = capsules.merge(list)
        if n > 0 { capsuleList = capsules.all }
        return n
    }

    // ---------- Appearance (Android SettingsViewModel) ----------
    // The user's own choices: with the Journal on, they also switch its colours to "Your theme", in the same settings
    // write (LookPick.chosen). Restores and sync never do (applyPortableSettings).

    /// A new look (mode and palettes), with the accent that comes with it when there is one.
    func chooseLook(_ look: Look, accent: AccentChoice? = nil) {
        settings.setLook(look, accent: accent, pick: .chosen)
    }

    func chooseAccent(_ accent: AccentChoice) {
        settings.setAccent(accent, pick: .chosen)
    }

    /// Rolls the dice and shows the look at once, named in a message with Undo.
    func rollThemeDice(systemDark: Bool) {
        let s = settings
        let roll = themeDice.roll(look: s.look, accent: s.accent, systemDark: systemDark, journal: s.journal ? s.journalPalette : nil)
        diceNote = DiceNote(text: roll.name, undoable: true)
        chooseLook(roll.look, accent: roll.accent)
    }

    /// Back to the look, accent and Journal colours from before the last roll (Undo or a long press).
    func themeDiceBack() {
        guard let saved = themeDice.previous else { return }
        diceNote = DiceNote(text: "Back to your previous look", undoable: false)
        settings.restore(saved)
    }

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
        do {
            if let note = try await syncFile.syncIfDue() {
                syncNote = note
                secretsChanged()
            }
        } catch {
            syncNote = "Sync file didn't sync: \(error.localizedDescription)"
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
                       position: s.positionMs, duration: s.durationMs, countsFinish: false)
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

    /// Switches an add-on off (kept, not asked for anything) or back on (at the end of the list).
    func setEnabled(_ url: String, _ on: Bool) async throws {
        if on {
            if let a = offAddons.first(where: { $0.url == url }) {
                if !addons.contains(where: { $0.url == url }) { addons.append(a) }
            } else {
                _ = try await install(url)
            }
            addonsOff.removeAll { $0 == url }
            offAddons.removeAll { $0.url == url }
        } else {
            guard let a = addons.first(where: { $0.url == url }) else { return }
            addons.removeAll { $0.url == url }
            if !addonsOff.contains(url) { addonsOff.append(url) }
            offAddons.removeAll { $0.url == url }
            offAddons.append(a)
        }
        saveAddons()
    }

    /// Forgets a switched-off add-on.
    func removeOff(_ url: String) {
        addonsOff.removeAll { $0 == url }
        offAddons.removeAll { $0.url == url }
        saveAddons()
    }

    private func saveAddons() {
        try? Addons.encodeList(addons).write(to: addonsFile, options: .atomic)
        if let d = try? JSONEncoder().encode(addonsOff) { try? d.write(to: addonsOffFile, options: .atomic) }
        try? Addons.encodeList(offAddons).write(to: offAddonsFile, options: .atomic)
    }

    func streamAddons(type: TitleType, videoId: String) -> [Addon] {
        addons.filter { $0.manifest.serves("stream", type: type.rawValue, id: videoId) }
    }

    // ---------- Debrid ----------

    /// Tags of the connected debrid services ("TB", "RD", "AD", "PM").
    var connectedDebrid: [String] {
        [("TB", torBoxConnected), ("RD", realDebridConnected), ("AD", allDebridConnected), ("PM", premiumizeConnected)].filter { $0.1 }.map { $0.0 }
    }

    /// The service that turns torrents into links: the one chosen under "Use for torrents" when connected,
    /// else TorBox first, then Real-Debrid, then AllDebrid, then Premiumize.
    var torrentService: DebridService? {
        guard let tag = DebridChoice.active(preferred: settings.preferredDebrid, connected: connectedDebrid) else { return nil }
        return service(for: tag)
    }

    /// A connected service that can say which torrents it already holds: the chosen one if it can (TorBox,
    /// Premiumize), else none; with no choice made, TorBox, else Premiumize.
    var cacheService: DebridService? {
        guard let tag = DebridChoice.cacheChecker(preferred: settings.preferredDebrid, connected: connectedDebrid) else { return nil }
        return service(for: tag)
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
        StreamPicker.Prefs(maxGb: settings.effectiveMaxGb, languages: [settings.preferredAudio, settings.fallbackAudio].filter { !$0.isEmpty },
                           order: StreamPicker.order(from: settings.oneTapOrder), allowRemux: settings.oneTapRemux,
                           allow4K: settings.oneTap4K, webOnRealDebrid: settings.oneTapWebOnRd,
                           filter: settings.streamFilter)
    }

    /// One-tap's rules for a title: the stream filters' words match the release text without the title's own words.
    func pickerPrefs(for target: PlayTarget) -> StreamPicker.Prefs {
        var p = pickerPrefs
        p.title = target.title.name
        return p
    }

    // ---------- Library ----------

    func inWatchlist(_ t: Title) -> Bool { library.inWatchlist(t.id) }

    func toggleWatchlist(_ t: Title) {
        library.toggleWatchlist(t)
        objectWillChange.send()
        library.save(libraryFile)
        let listed = library.inWatchlist(t.id)
        if trakt.isConnected, t.isImdb { Task { do { try await trakt.setWatchlisted(imdbId: t.id, type: t.type, listed: listed) } catch { traktFailed(error) } } }
    }

    func isFavourite(_ t: Title) -> Bool { library.isFavourite(t.id) }

    func toggleFavourite(_ t: Title) {
        library.toggleFavourite(t)
        objectWillChange.send()
        library.save(libraryFile)
    }

    /// Marks a film or episode watched or not, by hand; Trakt hears about it when signed in.
    func setWatched(key: String, title: Title, episodeLine: String?, watched: Bool) {
        let before = library.progress[key]?.finished == true
        library.setWatched(key: key, title: title, episodeLine: episodeLine, watched: watched)
        noteFinished(key: key, type: title.type, before: before)
        objectWillChange.send()
        library.save(libraryFile)
        if trakt.isConnected { Task { do { try await trakt.setWatched(keys: [key], watched: watched) } catch { traktFailed(error) } } }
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
        do { _ = try await importTrakt() } catch { traktFailed(error) }
    }

    /// A Trakt call failed: if Trakt signed this device out, Settings must stop saying "Signed in".
    func traktFailed(_ error: Error) {
        traktUser = trakt.user
        if !trakt.isConnected { traktNote = error.localizedDescription }
    }

    /// Scrobbling from the player: start, pause and stop with the percentage watched.
    func scrobble(key: String, _ action: Trakt.Scrobble, positionMs: Int64, durationMs: Int64) {
        // Videos from the user's own Jellyfin, Emby or Plex server: the server hears start, pause and stop too.
        if MediaSources.isSourceKey(key) { sources.report(key, scrobble: action, positionMs: positionMs, durationMs: durationMs) }
        guard trakt.isConnected, durationMs > 0, key.hasPrefix("tt") else { return }
        let pct = Double(positionMs) / Double(durationMs) * 100
        Task {
            do { try await trakt.scrobble(key: key, action, progress: pct) } catch { traktFailed(error) }
        }
    }

    // ---------- Moments ----------

    var momentStore: MomentStore? { moments }
    func momentsChanged() { momentList = moments.all }

    /// A moment's picture for a backup or setup: JPEG only, as Android reads them (`MomentStore.isJpeg`).
    func momentPictureData(_ id: String) -> Data? {
        guard let d = try? Data(contentsOf: moments.picture(id)) else { return nil }
        return MomentStore.isJpeg(d) ? d : AppModel.jpeg(d)
    }

    /// VLC writes its frame pictures as PNG whatever the name says. Moments keep a small JPEG instead (480 px, about
    /// 30 KB, like Android's), so backups and other devices can carry it.
    nonisolated static func jpeg(_ data: Data) -> Data? {
        guard let img = ImageLoader.decode(data, maxPixels: 480) else { return nil }
        guard let out = img.jpegData(compressionQuality: 0.8), MomentStore.isJpeg(out) else { return nil }
        return out
    }

    /// After Moment: once VLC has written the frame (shortly after), it is turned into a small JPEG off the main thread.
    func momentPictureTaken(_ id: String) {
        let file = moments.picture(id)
        Task.detached(priority: .utility) {
            for _ in 0..<20 {
                try? await Task.sleep(nanoseconds: 150_000_000)
                guard let d = try? Data(contentsOf: file), !d.isEmpty else { continue }
                if !MomentStore.isJpeg(d), let j = AppModel.jpeg(d) { try? j.write(to: file, options: .atomic) }
                return
            }
        }
    }

    /// Once: pictures saved before this version (VLC's PNG) become small JPEGs, off the main thread.
    private func convertOldMomentPictures() {
        let flag = "moment_pictures_jpeg"
        guard !UserDefaults.standard.bool(forKey: flag) else { return }
        let files = moments.all.map { moments.picture($0.id) }
        Task.detached(priority: .background) {
            for f in files {
                guard let d = try? Data(contentsOf: f), !MomentStore.isJpeg(d), let j = AppModel.jpeg(d) else { continue }
                try? j.write(to: f, options: .atomic)
            }
            UserDefaults.standard.set(true, forKey: flag)
        }
    }

    /// What the moments' pictures add to a backup (before base64), and how many moments a backup leaves out.
    var momentPictureBytes: Int { PortableMemories.pictureBytes(moments) }
    var momentsLeftOut: Int { PortableMemories.leftOut(moments) }

    /// Your Year in Film's genres and people, looked up once per title (Application Support/year/facts.json).
    private(set) lazy var yearFacts = YearFactsStore(file: dir.appendingPathComponent("year", isDirectory: true).appendingPathComponent("facts.json"))

    @discardableResult
    func addMoment(_ m: Moment) -> Moment { let r = moments.add(m); momentList = moments.all; return r }
    func setMomentNote(_ id: String, _ note: String) { moments.setNote(id, note); momentList = moments.all }
    func deleteMoment(_ id: String) { moments.delete(id); momentList = moments.all }

    // ---------- Memory Capsules (Batch F) ----------

    func capsule(_ key: String) -> MemoryCapsule? { capsuleList.first { $0.key == CapsuleMath.showKey(key) } }

    @discardableResult
    func saveCapsule(_ c: MemoryCapsule) -> MemoryCapsule? {
        let r = capsules.save(c)
        capsuleList = capsules.all
        if capsuleCandidate?.showKey == c.key { capsuleCandidate = nil }
        return r
    }

    func deleteCapsule(_ key: String) { capsules.delete(key); capsuleList = capsules.all }

    /// "Not now": never offered again for this title.
    func dismissCapsulePrompt(_ key: String) {
        capsules.dismissPrompt(key)
        if capsuleCandidate?.showKey == CapsuleMath.showKey(key) { capsuleCandidate = nil }
        objectWillChange.send()
    }

    /// Home's "On this day" card, closed until tomorrow.
    var onThisDayHiddenToday: Bool { capsules.onThisDayHidden == MuseumMath.dayKey() }
    func hideOnThisDay() { capsules.hideOnThisDay(MuseumMath.dayKey()); objectWillChange.send() }

    /// The card has been shown once: it stays up now, but won't come back another time.
    func capsulePromptShown(_ key: String) { capsules.dismissPrompt(key) }

    func rememberCues(_ cues: [Cue], key: String) {
        guard !cues.isEmpty else { return }
        lastCues = (CapsuleMath.showKey(key), cues)
    }

    func cues(for showKey: String) -> [Cue] { lastCues?.showKey == showKey ? lastCues?.cues ?? [] : [] }

    /// A film or episode just finished while playing: remember it for the "Save a memory" card. Whether an episode
    /// is the series' last (latest season) is decided on the title page, which has the episode list.
    private func noteCapsuleCandidate(key: String, title: Title, before: Bool) {
        #if os(iOS)
        guard !before, library.progress[key]?.finished == true else { return }
        let show = title.id.isEmpty ? CapsuleMath.showKey(key) : title.id
        guard CapsuleMath.shouldPrompt(show, capsules: capsuleList, dismissed: capsules.dismissed) else { return }
        let p = key.split(separator: ":")
        let ep: (Int, Int)? = title.type == .series && p.count >= 3 ? Int(p[p.count - 2]).flatMap { s in Int(p[p.count - 1]).map { (s, $0) } } : nil
        if title.type == .series && ep == nil { return }
        capsuleCandidate = CapsuleCandidate(showKey: show, season: ep?.0, episode: ep?.1)
        #endif
    }

    func record(key: String, title: Title, episodeLine: String?, position: Int64, duration: Int64) {
        guard duration > 0, position > 0 else { return }
        if Self.isWatchKey(key) {
            library.recordRecent(key: key, position: position, duration: duration)
            if MediaSources.isSourceKey(key) { sources.tick(key, positionMs: position, durationMs: duration) }
            objectWillChange.send()
            library.save(libraryFile)
            return
        }
        let before = library.progress[key]?.finished == true
        library.record(key: key, title: title, episodeLine: episodeLine, position: position, duration: duration)
        objectWillChange.send()
        library.save(libraryFile)
        noteFinished(key: key, type: title.type, before: before)
        noteCapsuleCandidate(key: key, title: title, before: before)
    }

    /// Finished films, and series with a finished episode, newest first (as the Cinema passport counts them).
    var finishedTitles: [PassportWatched] { PassportMath.watched(Array(library.progress.values)) }

    /// Finished titles for Connections' "From your history" (this title left out): TMDB id when Déjà vu already
    /// looked it up, else matched by name, type and year.
    func finishedRefs(excluding imdb: String?) -> [FinishedRef] {
        var years: [String: String] = [:]
        for p in library.progress.values where p.finished {
            let k = String(p.key.split(separator: ":").first ?? "")
            if years[k] == nil, let y = p.title.year { years[k] = y }
        }
        return finishedTitles.filter { $0.imdbId != imdb }
            .map { FinishedRef(name: $0.name, type: $0.type, year: years[$0.imdbId], tmdbId: keywords.entry($0.imdbId)?.tmdbId) }
    }

    /// Déjà vu: a title's TMDB keywords the moment it is finished, once per title (TMDB key needed). Only the
    /// iPhone and iPad show the reason line, so the TV doesn't spend requests on it.
    private func noteFinished(key: String, type: TitleType, before: Bool) {
        #if os(iOS)
        guard !before, library.progress[key]?.finished == true, tmdbConnected else { return }
        let imdb = String(key.split(separator: ":").first ?? "")
        guard imdb.hasPrefix("tt"), keywords.entry(imdb) == nil else { return }
        let store = keywords, tmdb = self.tmdb
        Task { await store.fetch(imdb: imdb, type: type, tmdb: tmdb) }
        #endif
    }

    static func isWatchKey(_ key: String) -> Bool { key.hasPrefix("link:") || key.hasPrefix("file:") || MediaSources.isSourceKey(key) }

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
        library.finishes = []
        objectWillChange.send()
        library.save(libraryFile)
    }

    /// Watchlist and favourites, like Android's Clear library. Removals are dated so paired devices follow.
    func clearWatchlist() {
        let now = Date()
        library.watchlist.forEach { library.watchlistAt[$0.id] = now }
        library.favourites.forEach { library.watchlistAt[$0.id] = now }
        library.watchlist = []
        library.favourites = []
        objectWillChange.send()
        library.save(libraryFile)
    }

    func forgetTracks() {
        settings.showAudio = [:]
        settings.showSubtitle = [:]
    }

    func clearCache() { HTTP.config.urlCache?.removeAllCachedResponses(); homeFeeds.drop(); readyRows.drop() }

    var cacheBytes: Int { HTTP.config.urlCache?.currentDiskUsage ?? 0 }

    /// Library, watch history and settings in Android's backup format, so either app can restore it.
    /// Keys are never included; add-on addresses only when asked, because they can hold their own keys.
    /// `pictures`: the saved moments' pictures go in too (Settings shows how much they add).
    func backupFile(includeAddresses: Bool, pictures: Bool = false) -> URL? {
        var out = PortableBackup.exportFull(self, pictureBudget: pictures ? Int.max : 0)
        if !includeAddresses { out["addons"] = nil }
        // Like Android: M3U playlist addresses go in only with the add-on addresses (they can hold a login).
        if includeAddresses { out["playlists"] = sources.playlists.playlists.map { ["name": $0.name, "url": $0.url] } }
        guard let data = try? JSONSerialization.data(withJSONObject: out, options: [.prettyPrinted, .sortedKeys]) else { return nil }
        let f = FileManager.default.temporaryDirectory.appendingPathComponent("Dipash backup.json")
        do { try data.write(to: f, options: .atomic); return f } catch { return nil }
    }

    /// Restores a backup made above. Add-ons are reinstalled from their addresses.
    func restore(from url: URL) async -> String {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        // As Android: far above any real backup (200 moments with pictures are about 8 MB), so a wrong file can't fill memory.
        let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
        if size > 64 * 1024 * 1024 { return "That file is over 64 MB, too large to be a Dipash backup." }
        guard let data = try? Data(contentsOf: url), let o = (try? JSONSerialization.jsonObject(with: data)) as? JSONObject, ["Dipash", "Cinemora"].contains(o.str("app") ?? "") else {
            return "That file isn't a Dipash backup"
        }
        // A backup from Dipash for Android.
        if o["library"] is [Any] {
            do { return try await PortableBackup.restore(self, o) + "." } catch { return error.localizedDescription }
        }
        // An older iPhone backup: merged into the library like any other, never replacing it.
        if let l = o["library"], let d = try? JSONSerialization.data(withJSONObject: l), let lib = try? JSONDecoder().decode(LibraryData.self, from: d) {
            _ = library.merge(library: lib.portableLibrary(), history: lib.portableHistory())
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
        library.forgetFinishes(key)
        objectWillChange.send()
        library.save(libraryFile)
    }
}

/// A title just finished in the player (Batch F): the show key, and the episode for a series.
struct CapsuleCandidate: Equatable {
    var showKey: String
    var season: Int?
    var episode: Int?
}

/// Settings pages kept in `AppModel.settingsPath` (see there).
enum SettingsRoute: Hashable {
    case appearance
}

/// The theme dice's message: the look's name (or "Back to your previous look") and whether Undo is offered.
struct DiceNote: Equatable {
    let text: String
    let undoable: Bool
    var shown = Date()
}
