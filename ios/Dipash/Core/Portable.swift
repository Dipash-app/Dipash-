import Foundation

/// Which Keychain secrets move between the user's own devices, with the same names as Dipash for Android. Keys this
/// iPhone doesn't use yet (Trakt, Plex, …) are still kept and passed on, so nothing is lost on the way through.
enum PortableSecrets {
    static let vault: [String] = [
        "tb_key", "ad_key", "pm_key",
        "rd_access", "rd_refresh", "rd_client_id", "rd_client_secret", "rd_expires",
        "tmdb_key", "mdblist_key", "os_key",
        "trakt_client_id", "trakt_client_secret", "trakt_access", "trakt_refresh", "trakt_expires", "trakt_user",
        "plex_token", "plex_name", "plex_servers", "plex_client",
        "dav_base", "dav_user", "dav_pass", "dav_locations",
        "smb_host", "smb_share", "smb_user", "smb_pass", "smb_domain", "smb_locations",
        "m3u_playlists",
    ] + ["jf", "emby"].flatMap { p in ["server", "token", "user", "username", "device"].map { "\(p)_\($0)" } }

    /// How a device reaches the sync file: sent by a setup transfer, never written into the file.
    static let setupOnly: [String] = [
        "syncfile_url", "syncfile_user", "syncfile_pass", "syncfile_phrase", "syncfile_kind", "syncfile_keys",
        "dropbox_app_key", "dropbox_refresh",
    ]

    static func read(_ s: SecretStore, _ names: [String]) -> [String: String] {
        var out: [String: String] = [:]
        for n in names { if let v = s.get(n) { out[n] = v } }
        return out
    }

    /// Older iPhone builds used other names for two keys.
    static func migrate(_ s: SecretStore) {
        for (old, new) in [("rd_token", "rd_access"), ("tmdb.key", "tmdb_key")] {
            if let v = s.get(old) { if s.get(new) == nil { s.put(new, v) }; s.remove(old) }
        }
    }
}

/// JSON with sorted keys, so the same content always gives the same bytes.
enum StableJSON {
    static func data(_ o: Any) -> Data { (try? JSONSerialization.data(withJSONObject: o, options: [.sortedKeys])) ?? Data() }
    static func string(_ o: Any) -> String { String(data: data(o), encoding: .utf8) ?? "" }
    static func hash(_ o: Any) -> String { ConnectCrypto.sha256(data(o)).map { String(format: "%02x", $0) }.joined() }
    static func parse(_ s: String) -> JSONObject? { (try? JSONSerialization.jsonObject(with: Data(s.utf8))) as? JSONObject }
}

private func ms(_ d: Date) -> Int64 { Int64((d.timeIntervalSince1970 * 1000).rounded()) }
private func date(_ ms: Int64) -> Date { Date(timeIntervalSince1970: Double(ms) / 1000) }

/// The library and history in the format Dipash for Android writes (backups, Connect and the sync file).
extension LibraryData {
    func portableLibrary() -> [JSONObject] {
        var out: [JSONObject] = []
        var seen = Set<String>()
        for t in watchlist + favourites where seen.insert(t.id).inserted {
            var o: JSONObject = ["id": t.id, "type": t.type.rawValue, "name": t.name, "watchlist": inWatchlist(t.id), "favourite": isFavourite(t.id),
                                 "updatedAt": watchlistAt[t.id].map(ms) ?? 1]
            if let p = t.poster { o["poster"] = p }
            if let b = t.background { o["background"] = b }
            if let y = t.year { o["year"] = y }
            if let r = t.rating { o["rating"] = r }
            out.append(o)
        }
        // Titles taken off both lists, so the removal reaches other devices.
        for (id, at) in watchlistAt where !seen.contains(id) {
            out.append(["id": id, "type": "movie", "name": id, "watchlist": false, "favourite": false, "updatedAt": ms(at)])
        }
        return out
    }

    func portableHistory() -> [JSONObject] {
        progress.values.filter { $0.key.hasPrefix("tt") }.map { p in
            ["key": p.key, "title": p.title.name + (p.episodeLine.map { " · \($0)" } ?? ""), "positionMs": p.positionMs,
             "durationMs": p.durationMs, "finished": p.finished, "updatedAt": ms(p.updatedAt)]
        }
    }

    /// Keeps the newest change of each title. Returns (library, history) entries taken.
    @discardableResult
    func merge(library: [JSONObject], history: [JSONObject]) -> (Int, Int) {
        var lib = 0, hist = 0
        for o in library {
            guard let id = o.str("id") else { continue }
            let at = o.int64("updatedAt") ?? 0
            let mine = watchlistAt[id].map(ms) ?? 0
            guard at > mine else { continue }
            let want = o.bool("watchlist") ?? false
            let fav = o.bool("favourite") ?? false
            let type = TitleType(rawValue: o.str("type") ?? "movie") ?? .movie
            let title = Title(id: id, type: type, name: o.str("name") ?? id, poster: o.str("poster"), background: o.str("background"),
                              year: o.str("year"), rating: o.double("rating"))
            if want && !inWatchlist(id) { watchlist.insert(title, at: 0) }
            else if !want, let i = watchlist.firstIndex(where: { $0.id == id }) { watchlist.remove(at: i) }
            if fav && !isFavourite(id) { favourites.insert(title, at: 0) }
            else if !fav, let i = favourites.firstIndex(where: { $0.id == id }) { favourites.remove(at: i) }
            watchlistAt[id] = date(at)
            lib += 1
        }
        for o in history {
            guard let key = o.str("key"), key.hasPrefix("tt") else { continue }
            let at = o.int64("updatedAt") ?? 0
            if let p = progress[key], ms(p.updatedAt) >= at { continue }
            let id = String(key.split(separator: ":").first ?? Substring(key))
            let full = o.str("title") ?? id
            let parts = full.components(separatedBy: " · ")
            let isEpisode = key.contains(":")
            let title = Title(id: id, type: isEpisode ? .series : .movie, name: parts.first ?? full,
                              poster: "https://images.metahub.space/poster/medium/\(id)/img",
                              background: "https://images.metahub.space/background/medium/\(id)/img")
            progress[key] = Progress(key: key, title: title, episodeLine: parts.count > 1 ? parts.dropFirst().joined(separator: " · ") : nil,
                                     positionMs: o.int64("positionMs") ?? 0, durationMs: o.int64("durationMs") ?? 0,
                                     finished: o.bool("finished") ?? false, updatedAt: date(at))
            hist += 1
        }
        return (lib, hist)
    }
}

/// Settings in Android's names. Values this iPhone has no setting for are kept from what came in and passed on.
extension AppSettings {
    func portable(base: JSONObject) -> JSONObject {
        var o = base
        o["subSize"] = ["small": "Small", "normal": "Medium", "large": "Large", "huge": "Huge"][subSize.rawValue]
        if subColor != .green || o["subColor"] == nil { o["subColor"] = subColor.rawValue.capitalized }
        // Android's edge has Box as one choice; here the box is its own setting. An Android value this iPhone
        // shows the same way (Raised looks like Shadow here) is kept as it came.
        var mine = self
        if let incoming = base.str("subEdge") { mine.apply(portable: ["subEdge": incoming]) }
        if base.str("subEdge") == nil || mine.subEdge != subEdge || mine.subBox != subBox {
            o["subEdge"] = subBox != .off ? "Box" : subEdge.android
        }
        o["languages"] = [preferredAudio, fallbackAudio].filter { !$0.isEmpty }.joined(separator: ",")
        o["autoSubtitles"] = subtitlesAuto
        // "theme" stays the older four, the nearest to the look, for older versions; the look itself travels in three
        // more keys, the same as Android's backups (lookMode, paletteDark, paletteLight). An Android name meaning the
        // same theme ("Light" for Lumière) is passed on as it came.
        let nearest = look.legacy()
        if base["theme"] == nil || ThemeMode.parse(base.str("theme")) != nearest { o["theme"] = nearest.rawValue }
        o["lookMode"] = look.mode.rawValue
        o["paletteDark"] = look.dark.rawValue
        o["paletteLight"] = look.light.rawValue
        if base["accent"] == nil || AccentChoice.parse(base.str("accent")) != accent { o["accent"] = accent.rawValue }
        if !watchRegion.isEmpty { o["region"] = watchRegion }
        if !preferredDebrid.isEmpty { o["debrid"] = preferredDebrid }
        // One-tap order and its rules, under the same names Android uses (an empty order means the default).
        o["oneTapOrder"] = oneTapOrder
        o["oneTapRemux"] = oneTapRemux
        o["oneTap4K"] = oneTap4K
        o["oneTapWebOnRd"] = oneTapWebOnRd
        o["whoCards"] = whoCards.rawValue
        return o
    }

    mutating func apply(portable o: JSONObject) {
        if let s = o.str("subSize"), let v = ["Small": SubSize.small, "Medium": .normal, "Large": .large, "Huge": .huge][s] { subSize = v }
        if let c = o.str("subColor"), let v = SubColor(rawValue: c.lowercased()) { subColor = v }
        if let e = o.str("subEdge") {
            if e == "Box" { if subBox == .off { subBox = .dark } }
            else if let v = SubEdge.allCases.first(where: { $0.android == e }) { subEdge = v; subBox = .off }
            else if e == "Raised" { subEdge = .shadow; subBox = .off }
        }
        if let l = o.str("languages") {
            let codes = l.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
            if let first = codes.first { preferredAudio = first; fallbackAudio = codes.count > 1 ? codes[1] : "" }
        }
        if let a = o.bool("autoSubtitles") { subtitlesAuto = a }
        // A restore or sync never switches the Journal's colours (LookPick.keep). With the new keys: the look as sent
        // (unknown names fall back to "theme"'s look); without them (older versions): the older choice, keeping the
        // other side's palette chosen here.
        if o.str("lookMode") != nil {
            setLook(Look.read(mode: o.str("lookMode"), dark: o.str("paletteDark"), light: o.str("paletteLight"), theme: ThemeMode.parse(o.str("theme"))))
        } else if let t = o.str("theme") {
            setLook(Look.fromLegacy(ThemeMode.parse(t), current: look))
        }
        if let ac = o.str("accent") { accent = AccentChoice.parse(ac) }
        if let r = o.str("region"), r.count == 2 { watchRegion = r.uppercased() }
        if let d = o.str("debrid"), ["tb", "rd", "ad", "pm"].contains(d.lowercased()) { preferredDebrid = d.lowercased() }
        // One-tap: a list of step codes ("TB:1080p"), or the same comma-separated; unknown codes are dropped.
        if o["oneTapOrder"] != nil {
            let raw: [String] = (o["oneTapOrder"] as? [Any])?.compactMap { $0 as? String }
                ?? o.str("oneTapOrder").map { $0.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) } } ?? []
            let codes = raw.compactMap(StreamPicker.Step.init(code:)).map(\.code)
            oneTapOrder = codes.isEmpty || codes == StreamPicker.defaultOrder.map(\.code) ? [] : codes
        }
        if let v = o.bool("oneTapRemux") { oneTapRemux = v }
        if let v = o.bool("oneTap4K") { oneTap4K = v }
        if let v = o.bool("oneTapWebOnRd") { oneTapWebOnRd = v }
        if let w = o.str("whoCards"), let v = WhoCards(rawValue: w.lowercased()) { whoCards = v }
    }
}

/// What the vault and setup transfer need from the app.
@MainActor
protocol PortableHost: AnyObject {
    var secretStore: SecretStore { get }
    var libraryData: LibraryData { get }
    func libraryChanged()
    /// (manifest address, enabled), in order.
    func addonList() -> [(String, Bool)]
    func setAddons(_ wanted: [(String, Bool)], removeOthers: Bool) async
    /// Settings in Android's names (see AppSettings.portable).
    func portableSettings() -> JSONObject
    func applyPortableSettings(_ o: JSONObject)
    /// Batch F: Memory Capsules in the shared format (the top-level "capsules" array).
    func portableCapsules() -> [JSONObject]
    /// Merges capsules by key, the newer `updatedAt` winning. Returns how many came in or changed.
    @discardableResult func mergeCapsules(_ list: [JSONObject]) -> Int
    /// Saved moments, for backups and Send my setup (nil: this host keeps none).
    var momentStore: MomentStore? { get }
    /// A moment's picture as JPEG bytes for a file (the iPhone converts VLC's PNG frames), or nil.
    func momentPictureData(_ id: String) -> Data?
    /// Moments came in from a restore or setup.
    func momentsChanged()
    /// Organise Home rows as a backup's "homeRows" (nil: the default order, which isn't written, as on Android).
    func portableHomeRows() -> [JSONObject]?
    /// "homeRows" from a backup or setup (Android's shape; unknown row ids kept).
    func applyHomeRows(_ list: [Any])
}

extension PortableHost {
    func portableCapsules() -> [JSONObject] { [] }
    @discardableResult func mergeCapsules(_ list: [JSONObject]) -> Int { 0 }
    var momentStore: MomentStore? { nil }
    func momentPictureData(_ id: String) -> Data? { momentStore.flatMap { try? Data(contentsOf: $0.picture(id)) } }
    func momentsChanged() {}
    func portableHomeRows() -> [JSONObject]? { nil }
    func applyHomeRows(_ list: [Any]) {}
}

/// Saved moments and the record of finishes in Android's shapes ("moments" and "finishes"). Moments travel in backups
/// and Send my setup only (never the sync file or the key vault); finishes in every kind of file, as on Android.
enum PortableMemories {
    /// Send my setup adds the moments' pictures while they fit easily in one Connect message (Android's 4 MB).
    static let setupPictures = 4 * 1024 * 1024

    /// Finishes of IMDb titles (never links or files): {key, at, title, minutes}.
    static func finishes(_ lib: LibraryData) -> [JSONObject] {
        lib.finishes.filter { $0.key.hasPrefix("tt") }.map { ["key": $0.key, "at": $0.at, "title": $0.title, "minutes": $0.minutes] }
    }

    /// The finishes a file carries. A file from before they existed: its finished, dated history entries with a
    /// running time stand in (marked by hand without one never counted), as on Android.
    static func readFinishes(_ root: JSONObject) -> [Finish] {
        if let list = root["finishes"] as? [Any] {
            return list.compactMap { $0 as? JSONObject }.compactMap { o in
                guard let key = o.str("key"), key.hasPrefix("tt"), let at = o.int64("at"), at > 0 else { return nil }
                return Finish(key: key, at: at, title: String((o.str("title") ?? key).prefix(300)), minutes: min(100_000, max(0, o.int("minutes") ?? 0)))
            }
        }
        return root.objs("history").compactMap { o in
            guard let key = o.str("key"), key.hasPrefix("tt"), o.bool("finished") == true else { return nil }
            let at = o.int64("updatedAt") ?? 0, dur = o.int64("durationMs") ?? 0
            guard at > 0, dur > 0 else { return nil }
            return Finish(key: key, at: at, title: String((o.str("title") ?? key).prefix(300)), minutes: Int(dur / 60_000))
        }
    }

    /// Moments of titles with an IMDb id, newest first, without their link or add-on; pictures (JPEG only) while
    /// `budget` bytes last.
    static func moments(_ store: MomentStore, budget: Int, picture: (String) -> Data?) -> [JSONObject] {
        var left = budget
        return store.all.filter { $0.imdbId != nil }.map { m in
            var o = m.json()
            o["uri"] = nil
            o["origin"] = nil
            if left > 0, let pic = picture(m.id), pic.count <= left, MomentStore.isJpeg(pic) {
                left -= pic.count
                o["picture"] = pic.base64EncodedString()
            }
            return o
        }
    }

    /// One moment from a file, or nil (broken, or not an IMDb title). Nothing from a file is trusted as a link: the
    /// moment plays again from its title, like a fresh search.
    static func readMoment(_ o: JSONObject) -> (Moment, Data?)? {
        var body = o
        body["picture"] = nil
        guard var m = Moment.from(body), m.imdbId != nil else { return nil }
        m.uri = ""
        m.origin = "Backup"
        let pic = o.str("picture").flatMap { Data(base64Encoded: $0, options: .ignoreUnknownCharacters) }
        return (m, pic)
    }

    /// Moments of the user's own files and links, which a backup leaves out (their addresses can carry keys).
    static func leftOut(_ store: MomentStore) -> Int { store.all.filter { $0.imdbId == nil }.count }

    /// What the pictures of the moments a backup carries add, before base64.
    static func pictureBytes(_ store: MomentStore) -> Int { store.pictureBytes(store.all.filter { $0.imdbId != nil }.map(\.id)) }

    /// "adds about 1.2 MB" (Android's backupSize).
    static func size(_ bytes: Int) -> String {
        bytes < 1_000_000 ? "\(max(1, (bytes + 999) / 1000)) KB" : String(format: "%.1f MB", Double(bytes) / 1_000_000)
    }

    /// Said in the Back up section, so nothing is left out silently (Android's wording).
    static func leftOutText(_ n: Int) -> String {
        (n == 1 ? "1 moment from your own files or playlists can't be included" : "\(n) moments from your own files or playlists can't be included")
            + ": their addresses can contain your keys."
    }
}

/// Everything in Android's backup format: what Connect and the sync file exchange.
@MainActor
enum PortableBackup {
    static func exportSync(_ host: PortableHost) -> JSONObject {
        var o: JSONObject = ["app": "Dipash", "format": 1, "exportedAt": ms(Date()), "library": host.libraryData.portableLibrary(),
                             "history": host.libraryData.portableHistory(), "capsules": host.portableCapsules()]
        // Your Year in Film: each time a title was played to the end (history keeps only the last). Like Android,
        // only when there are some.
        let fin = PortableMemories.finishes(host.libraryData)
        if !fin.isEmpty { o["finishes"] = fin }
        return o
    }

    /// Library, history and capsules from a sync (Connect or the sync file): (titles, history entries, capsules).
    @discardableResult
    static func mergeSync(_ host: PortableHost, _ o: JSONObject) -> (Int, Int, Int) {
        let (lib, hist) = host.libraryData.merge(library: o.objs("library"), history: o.objs("history"))
        host.libraryData.importFinishes(PortableMemories.readFinishes(o))
        let caps = host.mergeCapsules(o.objs("capsules"))
        host.libraryChanged()
        return (lib, hist, caps)
    }

    /// `pictureBudget`: bytes of the moments' pictures to add, newest moments first (0: none).
    static func exportFull(_ host: PortableHost, pictureBudget: Int = 0) -> JSONObject {
        var o = exportSync(host)
        o["settings"] = host.portableSettings()
        o["addons"] = host.addonList().map { ["url": $0.0, "enabled": $0.1] }
        if let store = host.momentStore {
            let list = PortableMemories.moments(store, budget: pictureBudget, picture: host.momentPictureData)
            if !list.isEmpty { o["moments"] = list }
        }
        // Organise Home rows: in backups and Send my setup, outside "settings" (which the sync file copies to every
        // device): each device keeps its own order once set up.
        if let rows = host.portableHomeRows() { o["homeRows"] = rows }
        return o
    }

    /// Library, history, settings and add-ons from `o`. Returns a summary.
    static func restore(_ host: PortableHost, _ o: JSONObject) async throws -> String {
        guard ["Dipash", "Cinemora"].contains(o.str("app") ?? "") else { throw ConnectError.message("That isn't a Dipash backup") }
        guard (o.int64("format") ?? 0) <= 1 else { throw ConnectError.message("This came from a newer Dipash. Update the app first.") }
        let (lib, hist) = host.libraryData.merge(library: o.objs("library"), history: o.objs("history"))
        // Finishes merge without duplicates (same title, same moment).
        host.libraryData.importFinishes(PortableMemories.readFinishes(o))
        host.libraryChanged()
        // Organise Home rows (older files without it leave this device's order alone).
        if let rows = o["homeRows"] as? [Any] { host.applyHomeRows(rows) }
        var parts = ["\(lib) library titles", "\(hist) watch-history entries"]
        // Saved moments: added, never replacing or removing one already here; a bad entry or picture is skipped alone.
        if let store = host.momentStore {
            let moms = store.importMoments(o.objs("moments").compactMap(PortableMemories.readMoment))
            if moms > 0 { host.momentsChanged(); parts.append("\(moms) saved moment\(moms == 1 ? "" : "s")") }
        }
        let caps = host.mergeCapsules(o.objs("capsules"))
        if caps > 0 { parts.append("\(caps) memory capsule\(caps == 1 ? "" : "s")") }
        if let s = o["settings"] as? JSONObject { host.applyPortableSettings(s); parts.append("your settings") }
        let addons = o.objs("addons").compactMap { a in a.str("url").map { ($0, a.bool("enabled") ?? true) } }
        if !addons.isEmpty { await host.setAddons(addons, removeOthers: false); parts.append("\(addons.count) add-ons") }
        // Android backups made with addresses carry the M3U playlists (name and address).
        let lists = PlaylistStore(secrets: host.secretStore).merge(o.objs("playlists"))
        if lists > 0 { parts.append("\(lists) playlists") }
        return "Restored " + parts.joined(separator: ", ")
    }
}

/// A whole setup for another device: backup plus keys. Only sent over an encrypted, code-paired Connect link.
@MainActor
enum SetupBundle {
    static func export(_ host: PortableHost) -> JSONObject {
        // Moments come with their pictures while they fit in one Connect message (Android's 4 MB).
        var o = PortableBackup.exportFull(host, pictureBudget: PortableMemories.setupPictures)
        o["secrets"] = PortableSecrets.read(host.secretStore, PortableSecrets.vault + PortableSecrets.setupOnly)
        return o
    }

    static func apply(_ host: PortableHost, _ o: JSONObject) async throws -> String {
        let allowed = Set(PortableSecrets.vault + PortableSecrets.setupOnly)
        var n = 0
        for (k, v) in (o["secrets"] as? JSONObject) ?? [:] { if allowed.contains(k), let s = v as? String { host.secretStore.put(k, s); n += 1 } }
        var rest = o
        rest["secrets"] = nil
        let summary = try await PortableBackup.restore(host, rest)
        return summary + ", \(n) keys and logins."
    }
}

/// The key vault inside the sync file: keys, add-ons and settings. Whole set, newest wins, like Android.
@MainActor
final class Vault {
    struct Step { let out: JSONObject; let keysChanged: Bool; let applied: Bool }
    private let host: PortableHost
    private let clock: () -> Date
    private var secrets: SecretStore { host.secretStore }
    private static let kHash = "syncfile_vault_hash", kAt = "syncfile_vault_at"

    init(host: PortableHost, clock: @escaping () -> Date = Date.init) { self.host = host; self.clock = clock }

    func current() -> JSONObject {
        ["secrets": PortableSecrets.read(secrets, PortableSecrets.vault),
         "addons": host.addonList().map { ["url": $0.0, "enabled": $0.1] },
         "settings": host.portableSettings()]
    }

    func step(_ remote: JSONObject?) async -> Step {
        let local = current()
        let h = StableJSON.hash(local)
        let lastHash = secrets.get(Vault.kHash)
        var at = Int64(secrets.get(Vault.kAt) ?? "") ?? 0
        let remoteAt = remote?.int64("at") ?? 0
        var remoteBody = remote
        remoteBody?["at"] = nil
        let localSecrets = local["secrets"] as? [String: String] ?? [:]

        if lastHash == nil {
            guard let body = remoteBody else { at = ms(clock()); save(h, at); return Step(out: stamp(local, at), keysChanged: false, applied: false) }
            await apply(body, replace: false)
            let after = current()
            let ha = StableJSON.hash(after)
            at = ha == StableJSON.hash(body) ? remoteAt : ms(clock())
            save(ha, at)
            return Step(out: stamp(after, at), keysChanged: (after["secrets"] as? [String: String] ?? [:]) != localSecrets, applied: true)
        }
        if h != lastHash { at = ms(clock()); save(h, at) }
        if let body = remoteBody, remoteAt > at {
            await apply(body, replace: true)
            let after = current()
            save(StableJSON.hash(after), remoteAt)
            return Step(out: stamp(after, remoteAt), keysChanged: (after["secrets"] as? [String: String] ?? [:]) != localSecrets, applied: true)
        }
        return Step(out: stamp(local, at), keysChanged: false, applied: false)
    }

    func reset() { secrets.remove(Vault.kHash); secrets.remove(Vault.kAt) }

    private func apply(_ body: JSONObject, replace: Bool) async {
        let incoming = body["secrets"] as? JSONObject ?? [:]
        for name in PortableSecrets.vault {
            if let v = incoming[name] as? String { if secrets.get(name) != v { secrets.put(name, v) } }
            else if replace && secrets.get(name) != nil { secrets.remove(name) }
        }
        if let list = body["addons"] as? [JSONObject] {
            await host.setAddons(list.compactMap { a in a.str("url").map { ($0, a.bool("enabled") ?? true) } }, removeOthers: replace)
        }
        if let s = body["settings"] as? JSONObject { host.applyPortableSettings(s) }
    }

    private func stamp(_ o: JSONObject, _ at: Int64) -> JSONObject { var x = o; x["at"] = at; return x }
    private func save(_ hash: String, _ at: Int64) { secrets.put(Vault.kHash, hash); secrets.put(Vault.kAt, String(at)) }
}
