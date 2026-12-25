import Foundation

// Organise Home rows (Android 2.13.14, core/data/home/HomeLayout.kt): the order, names and hidden rows the user chose.
// Kept on this device, in backups and in Send my setup ("homeRows", outside "settings", never in the sync file). Rows
// not mentioned yet (a new add-on, a new kind of row) come at the end; rows that are gone (a removed add-on) are
// skipped without disturbing the rest, and keep their place in case they return. Unknown row ids are kept as they came.

/// One Home row as the user arranged it: its place is its position in `HomeLayout.rows`.
struct RowPref: Hashable {
    var id: String
    var hidden = false
    var name: String? = nil
    /// A row's own setting (the country of "Popular films from …").
    var arg: String? = nil
}

/// A row Home can show now: built in, ready-made, or an installed add-on's catalogue.
struct RowInfo: Hashable {
    var id: String
    var defaultName: String
    /// Where it comes from ("From <add-on>", "From TMDB").
    var from: String? = nil
    var isAddon: Bool { id.hasPrefix(HomeLayout.addon) }
}

/// A row in its place, with what the user set for it.
struct ArrangedRow: Hashable, Identifiable {
    var info: RowInfo
    var hidden: Bool
    var name: String?
    var id: String { info.id }
    var title: String {
        if let n = name, !n.trimmingCharacters(in: .whitespaces).isEmpty { return n }
        return info.defaultName
    }
}

struct HomeLayout: Equatable {
    var rows: [RowPref] = []

    var isDefault: Bool { rows.isEmpty }

    func isHidden(_ id: String) -> Bool { rows.contains { $0.id == id && $0.hidden } }

    /// `available` (in the default order) in the user's order, hidden ones included.
    func arrange(_ available: [RowInfo]) -> [ArrangedRow] {
        var byId: [String: RowInfo] = [:]
        for a in available where byId[a.id] == nil { byId[a.id] = a }
        let saved = rows.compactMap { p in byId[p.id].map { ArrangedRow(info: $0, hidden: p.hidden, name: p.name) } }
        let known = Set(rows.map(\.id))
        var seen = Set<String>()
        let rest = available.filter { !known.contains($0.id) && seen.insert($0.id).inserted }.map { ArrangedRow(info: $0, hidden: false, name: nil) }
        return saved + rest
    }

    /// The shown rows' ids, in order.
    func shown(_ available: [RowInfo]) -> [String] { arrange(available).filter { !$0.hidden }.map(\.id) }

    /// Moves `id` by `by` places among the rows in `available` (gone rows keep their stored place).
    func move(_ available: [RowInfo], _ id: String, by: Int) -> HomeLayout {
        var list = arrange(available)
        guard let i = list.firstIndex(where: { $0.id == id }) else { return self }
        let j = min(max(i + by, 0), list.count - 1)
        if i == j { return self }
        let r = list.remove(at: i)
        list.insert(r, at: j)
        return from(list)
    }

    func hide(_ available: [RowInfo], _ id: String, _ hidden: Bool) -> HomeLayout {
        from(arrange(available).map { a in var c = a; if c.id == id { c.hidden = hidden }; return c })
    }

    /// A blank or default name goes back to the row's own name; 40 characters at most.
    func rename(_ available: [RowInfo], _ id: String, _ name: String?) -> HomeLayout {
        from(arrange(available).map { r in
            guard r.id == id else { return r }
            var c = r
            let t = String((name ?? "").trimmingCharacters(in: .whitespacesAndNewlines).prefix(HomeLayout.maxName))
            c.name = t.isEmpty || t == r.info.defaultName ? nil : t
            return c
        })
    }

    /// A row's name as the user set it, else `fallback` (the Journal's own heading for that row).
    func nameOf(_ id: String, _ fallback: String) -> String {
        if let n = rows.first(where: { $0.id == id })?.name, !n.trimmingCharacters(in: .whitespaces).isEmpty { return n }
        return fallback
    }

    /// A row's setting (the country of "Popular films from …"); nil puts it back to the default.
    func argOf(_ id: String) -> String? { rows.first { $0.id == id }?.arg }
    func withArg(_ id: String, _ arg: String?) -> HomeLayout {
        HomeLayout(rows: rows.map { r in var c = r; if c.id == id { c.arg = arg }; return c })
    }

    /// Adds `id` after every row Home shows now (`available`), keeping their order: a new row goes at the end.
    func append(_ available: [RowInfo], _ id: String) -> HomeLayout {
        if rows.contains(where: { $0.id == id }) { return self }
        return from(arrange(available).filter { $0.id != id } + [ArrangedRow(info: RowInfo(id: id, defaultName: id), hidden: false, name: nil)])
    }

    /// Rows that are gone now (a removed add-on, a row only another device shows) keep their stored place.
    private func from(_ arranged: [ArrangedRow]) -> HomeLayout {
        let now = Set(arranged.map(\.id))
        var out = arranged.map { a in RowPref(id: a.id, hidden: a.hidden, name: a.name, arg: rows.first { $0.id == a.id }?.arg) }
        for (i, p) in rows.enumerated() where !now.contains(p.id) { out.insert(p, at: min(i, out.count)) }
        return HomeLayout(rows: out)
    }

    // ---------- JSON (the same shape as Android: [{"id":"top","hidden":true,"name":"…","arg":"…"}]) ----------

    /// As JSON values, for a backup's "homeRows".
    func json() -> [JSONObject] {
        rows.map { r in
            var o: JSONObject = ["id": r.id]
            if r.hidden { o["hidden"] = true }
            if let n = r.name { o["name"] = n }
            if let a = r.arg { o["arg"] = a }
            return o
        }
    }

    /// As JSON text (kept in settings.json on this device).
    func encode() -> String {
        guard let d = try? JSONSerialization.data(withJSONObject: json(), options: [.sortedKeys]) else { return "[]" }
        return String(data: d, encoding: .utf8) ?? "[]"
    }

    static func decode(_ text: String?) -> HomeLayout {
        guard let t = text, !t.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
              let any = try? JSONSerialization.jsonObject(with: Data(t.utf8)), let list = any as? [Any] else { return HomeLayout() }
        return decode(list)
    }

    /// From JSON values; broken entries are skipped alone, a repeated id keeps its first place.
    static func decode(_ list: [Any]) -> HomeLayout {
        var seen = Set<String>()
        var out: [RowPref] = []
        for e in list {
            guard let o = e as? JSONObject, let id = o.str("id"), !id.trimmingCharacters(in: .whitespaces).isEmpty, seen.insert(id).inserted else { continue }
            out.append(RowPref(id: id, hidden: o.bool("hidden") ?? false, name: o["name"] as? String, arg: (o["arg"] as? String).map { String($0.prefix(maxName)) }))
        }
        return HomeLayout(rows: out)
    }

    // ---------- Row ids (the same as Android's) ----------

    static let addon = "addon:"
    static let maxName = 40
    static let continueRow = "continue"
    static let scenes = "scenes"
    static let upNext = "upnext"
    static let pick = "pick"
    static let featured = "featured"
    static let picked = "picked"
    static let because = "because"
    static let watchlist = "watchlist"
    static let movies = "movies"
    static let series = "series"
    static let new = "new"
    static let top = "top"
    /// Your Year in Film: a card shown in December and January only.
    static let year = "year"

    static func addonId(_ catalogKey: String) -> String { addon + catalogKey }

    /// Every built-in row this device's Home can show (`tv`: the TV's rows), in Home's default order.
    static func builtIn(tv: Bool) -> [RowInfo] {
        var out = [RowInfo(id: continueRow, defaultName: "Continue Watching")]
        if !tv { out.append(RowInfo(id: scenes, defaultName: "Your scenes")) }
        out += [RowInfo(id: year, defaultName: "Your Year in Film"), RowInfo(id: upNext, defaultName: "Continue Series"),
                RowInfo(id: pick, defaultName: "One film tonight")]
        if tv { out += [RowInfo(id: featured, defaultName: "Featured"), RowInfo(id: watchlist, defaultName: "Your Watchlist")] }
        out += [RowInfo(id: picked, defaultName: "Picked for you"), RowInfo(id: because, defaultName: "Because you watched…")]
        if !tv { out.append(RowInfo(id: watchlist, defaultName: "Your Watchlist")) }
        out += [RowInfo(id: movies, defaultName: "Trending Movies"), RowInfo(id: series, defaultName: "Trending Series"),
                RowInfo(id: new, defaultName: "New This Year"), RowInfo(id: top, defaultName: "All-Time Greats")]
        return out
    }

    /// The Apple TV's built-in rows, in its default order: Android's TV rows, with Your scenes (the Apple TV Home has
    /// always had it) and without Featured (on Apple TV those titles are the banner at the top of Home, not a row) or
    /// Your Year in Film (no Year card on Apple TV yet). Rows left out keep their stored place for other devices.
    static func appleTV() -> [RowInfo] {
        var out = builtIn(tv: true).filter { $0.id != featured && $0.id != year }
        out.insert(RowInfo(id: scenes, defaultName: "Your scenes"), at: min(1, out.count))
        return out
    }

    /// Add-on rows loaded at most: the first ones the user shows, in the user's order (Android MAX_ADDON_ROWS).
    static let maxAddonRows = 12

    /// The add-on rows to load: shown ones in the user's order, at most 12. Hidden ones never load.
    func addonsToLoad(builtIn: [RowInfo], addons: [RowInfo]) -> [String] {
        let ids = Set(addons.map(\.id))
        return Array(shown(builtIn + addons).filter { ids.contains($0) }.prefix(HomeLayout.maxAddonRows))
    }

    /// Shown add-on rows past the limit (Organise says so).
    func addonsOverLimit(_ available: [RowInfo]) -> Int {
        max(0, arrange(available).filter { $0.info.isAddon && !$0.hidden }.count - HomeLayout.maxAddonRows)
    }

    /// Catalogues Home fetches. Trending films and series always (the banner is built from them); New This Year only
    /// while shown; the top-rated films while All-Time Greats or One film tonight is shown (a new user's tonight falls
    /// back on them).
    var fetchNew: Bool { !isHidden(HomeLayout.new) }
    var fetchTop: Bool { !(isHidden(HomeLayout.top) && isHidden(HomeLayout.pick)) }
    var fetchRecommendations: Bool { !(isHidden(HomeLayout.picked) && isHidden(HomeLayout.because)) }

    /// A catalogue that was hidden (and so never fetched) is shown again: Home loads again, quietly.
    static func needsReload(before: HomeLayout, after: HomeLayout) -> Bool {
        (!before.fetchNew && after.fetchNew) || (!before.fetchTop && after.fetchTop)
    }
}
