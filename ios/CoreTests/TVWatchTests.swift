import Foundation

/// Apple TV's Watch tab (WatchShelf) and the TV's Plex sign-in code (PlexSource.pinAddress).
@MainActor
func runTVWatchTests() {
    // ---------- WatchShelf: in progress and recently played ----------
    let t0 = Date(timeIntervalSince1970: 1_700_000_000)
    let recent = [
        RecentVideo(key: "jellyfin:a", name: "A", origin: "Jellyfin", url: "http://s/a", bookmark: nil, positionMs: 600_000, durationMs: 3_600_000, updatedAt: t0),
        RecentVideo(key: "file:b.mkv:10", name: "B", origin: "File", url: nil, bookmark: nil, positionMs: 900_000, durationMs: 3_600_000, updatedAt: t0.addingTimeInterval(60)),
        RecentVideo(key: "link:http://c", name: "C", origin: "Link", url: "http://c", bookmark: nil, positionMs: 10_000, durationMs: 3_600_000, updatedAt: t0.addingTimeInterval(120)),
        RecentVideo(key: "plex:9", name: "D", origin: "Plex", url: "http://p/9", bookmark: nil, positionMs: 120_000, durationMs: 0, updatedAt: t0.addingTimeInterval(30)),
        RecentVideo(key: "webdav:e", name: "E", origin: "WebDAV", url: "http://d/e", bookmark: nil, positionMs: 700_000, durationMs: 1_000_000, updatedAt: t0.addingTimeInterval(200)),
    ]
    let phone = WatchShelf.inProgress(recent)
    check(phone.map(\.key) == ["webdav:e", "file:b.mkv:10", "jellyfin:a"], "watch shelf in progress, newest first \(phone.map(\.key))")
    let tv = WatchShelf.inProgress(recent, openableFiles: false)
    check(tv.map(\.key) == ["webdav:e", "jellyfin:a"], "watch shelf leaves files out on TV \(tv.map(\.key))")
    let rest = WatchShelf.recentlyPlayed(recent, excluding: Set(tv.map(\.key)), openableFiles: false)
    check(rest.map(\.key) == ["link:http://c", "plex:9"], "watch shelf recently played \(rest.map(\.key))")
    check(WatchShelf.recentlyPlayed(recent, excluding: []).count == 5, "watch shelf keeps files on iPhone")
    check(WatchShelf.inProgress([]).isEmpty, "watch shelf empty")

    // ---------- WatchShelf: playlist groups and search ----------
    let entries = [
        PlaylistEntry(name: "BBC One", url: "http://1", group: "UK", logo: nil),
        PlaylistEntry(name: "BBC Two", url: "http://2", group: nil, logo: nil),
        PlaylistEntry(name: "Film 1", url: "http://3", group: "Films", logo: nil),
        PlaylistEntry(name: "ITV", url: "http://4", group: "UK", logo: nil),
    ]
    let g = WatchShelf.groups(entries)
    check(g.map(\.name) == ["UK", "Films", "UK"] && g.map { $0.items.count } == [2, 1, 1], "playlist groups consecutive \(g.map(\.name))")
    check(g[0].items.map(\.id) == [0, 1] && g[2].items.first?.id == 3 && g[2].id == 3, "playlist group ids are list places")
    check(WatchShelf.groups([PlaylistEntry(name: "X", url: "u", group: nil, logo: nil)]).first?.name == nil, "playlist entry without a group first")
    check(WatchShelf.search(entries, " bbc ").map(\.url) == ["http://1", "http://2"], "playlist search by name")
    check(WatchShelf.search(entries, "films").map(\.name) == ["Film 1"], "playlist search by group")
    check(WatchShelf.search(entries, "  ").count == 4, "playlist empty search")

    // ---------- WatchShelf: detail line ----------
    check(WatchShelf.detail(origin: "Jellyfin", positionMs: 600_000, durationMs: 3_600_000) == "Jellyfin · 50 min left", "watch detail with origin")
    check(WatchShelf.detail(origin: nil, positionMs: 3_590_000, durationMs: 3_600_000) == "1 min left", "watch detail at least a minute")
    check(WatchShelf.detail(origin: "Link", positionMs: 0, durationMs: 0) == "Link", "watch detail not started")

    // ---------- Plex: the TV's short code for plex.tv/link ----------
    check(PlexSource.pinAddress(account: "https://plex.tv", strong: true) == "https://plex.tv/api/v2/pins?strong=true", "plex strong pin address")
    check(PlexSource.pinAddress(account: "https://plex.tv", strong: false) == "https://plex.tv/api/v2/pins", "plex tv link pin address")
}
