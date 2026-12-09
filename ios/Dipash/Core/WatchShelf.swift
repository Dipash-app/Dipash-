import Foundation

/// The Watch tab's lists, worked out the same way on iPhone and Apple TV: videos in progress, recently played,
/// and a playlist's entries under their group headers.
enum WatchShelf {
    /// Watch-tab videos still in progress (over 30 seconds in, length known), newest first. Files picked from the
    /// device can't be reopened where there is no Files app (Apple TV): `openableFiles: false` leaves them out.
    static func inProgress(_ recent: [RecentVideo], openableFiles: Bool = true) -> [RecentVideo] {
        recent.filter { $0.positionMs > 30_000 && $0.durationMs > 0 && (openableFiles || !$0.key.hasPrefix("file:")) }
            .sorted { $0.updatedAt > $1.updatedAt }
    }

    /// Everything else played from the Watch tab, newest first.
    static func recentlyPlayed(_ recent: [RecentVideo], excluding: Set<String>, openableFiles: Bool = true) -> [RecentVideo] {
        recent.filter { !excluding.contains($0.key) && (openableFiles || !$0.key.hasPrefix("file:")) }
            .sorted { $0.updatedAt > $1.updatedAt }
    }

    /// One playlist entry with its place in the list (entries can repeat, so the place is the identity).
    struct Item: Identifiable, Hashable {
        let id: Int
        let entry: PlaylistEntry
    }

    /// Consecutive entries of the same group under one header, as Android shows them; an entry without a group
    /// stays under the header before it.
    struct Group: Identifiable, Hashable {
        let id: Int
        let name: String?
        var items: [Item]
    }

    static func groups(_ list: [PlaylistEntry]) -> [Group] {
        var out: [Group] = []
        for (i, e) in list.enumerated() {
            if let last = out.last, last.name == e.group || e.group == nil {
                out[out.count - 1].items.append(Item(id: i, entry: e))
            } else {
                out.append(Group(id: i, name: e.group, items: [Item(id: i, entry: e)]))
            }
        }
        return out
    }

    /// Entries whose name or group contains the search (any case); all of them for an empty search.
    static func search(_ list: [PlaylistEntry], _ query: String) -> [PlaylistEntry] {
        let q = query.trimmingCharacters(in: .whitespaces)
        if q.isEmpty { return list }
        return list.filter { $0.name.localizedCaseInsensitiveContains(q) || ($0.group?.localizedCaseInsensitiveContains(q) ?? false) }
    }

    /// "42 min left" for a video in progress, after where it came from when known.
    static func detail(origin: String?, positionMs: Int64, durationMs: Int64) -> String {
        if durationMs > 0 && positionMs > 0 {
            let left = "\(max(1, (durationMs - positionMs) / 60_000)) min left"
            if let o = origin, !o.isEmpty { return "\(o) · \(left)" }
            return left
        }
        return origin ?? ""
    }
}
