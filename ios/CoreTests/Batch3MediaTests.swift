import Foundation

private func mobj(_ s: String) -> JSONObject { (try! JSONSerialization.jsonObject(with: Data(s.utf8))) as! JSONObject }
private func marr(_ s: String) -> [Any] { (try! JSONSerialization.jsonObject(with: Data(s.utf8))) as! [Any] }

@MainActor
func runBatch3MediaTests() {
    // ---------- M3U ----------
    let m3u = """
    \u{FEFF}#EXTM3U url-tvg="ftp://x, https://epg.example/guide.xml.gz"
    #EXTINF:-1 tvg-id="bbc1.uk" tvg-logo="https://logo/bbc.png" group-title="UK, News",BBC One
    https://tv.example/bbc1.m3u8
    #EXTINF:-1 tvg-name="Fallback Name" group-title="",
    #EXTGRP:Films
    http://tv.example/films/movie.ts?token=1

    # a comment
    not a link
    rtsp://cam.local/stream
    """
    let pl = M3U.parse(m3u)
    check(pl.guideUrl == "https://epg.example/guide.xml.gz", "m3u guide url \(String(describing: pl.guideUrl))")
    check(pl.entries.count == 3, "m3u entries \(pl.entries.count)")
    check(pl.entries[0] == PlaylistEntry(name: "BBC One", url: "https://tv.example/bbc1.m3u8", group: "UK, News", logo: "https://logo/bbc.png", tvgId: "bbc1.uk"), "m3u full entry \(pl.entries[0])")
    check(pl.entries[1].name == "Fallback Name" && pl.entries[1].group == "Films" && pl.entries[1].logo == nil, "m3u tvg-name and EXTGRP")
    check(pl.entries[2].name == "stream" && pl.entries[2].group == nil, "m3u plain link name")
    check(M3U.parse("https://a/b/c.mp4\nhttps://a/d.mkv").entries.map(\.name) == ["c", "d"], "m3u plain list")

    let store = MemorySecretStore()
    let playlists = PlaylistStore(secrets: store)
    store.put("m3u_playlists", #"[{"name":"Home","url":"https://a/list.m3u"},{"url":"https://b/x.m3u"},{"name":"bad"}]"#)
    check(playlists.playlists == [SavedPlaylist(name: "Home", url: "https://a/list.m3u"), SavedPlaylist(name: "Playlist", url: "https://b/x.m3u")], "android playlists read")
    check(playlists.merge([["name": "New", "url": "https://c/y.m3u"], ["url": "https://a/list.m3u"]]) == 1 && playlists.playlists.count == 3, "playlists merge")
    check(store.get("m3u_playlists")?.contains(#""url":"https://c/y.m3u""#) == true, "playlists saved with Android keys")
    playlists.remove("https://b/x.m3u")
    check(playlists.playlists.map(\.name) == ["Home", "New"], "playlist removed")
    check(PlaylistStore.label(name: " ", url: "http://me:secret@iptv.example:8080/get.php?x=1") == "iptv.example:8080", "playlist label hides login")

    // ---------- TV guide ----------
    check(EPG.time("20261205183000 +0530") == 1_796_475_600_000, "epg time with offset \(EPG.time("20261205183000 +0530"))")
    check(EPG.time("20261205130000") == EPG.time("20261205183000 +0530"), "epg utc equals offset")
    check(EPG.time("19700101000100") == 60_000 && EPG.time("garbage") == 0 && EPG.time(nil) == 0, "epg time edge cases")
    let now = EPG.time("20261205120000")
    let xml = """
    <?xml version="1.0" encoding="UTF-8"?>
    <tv>
      <channel id="bbc1.uk"><display-name>BBC One</display-name></channel>
      <programme start="20261205110000 +0000" stop="20261205113000 +0000" channel="bbc1.uk"><title>Over</title></programme>
      <programme start="20261205113000 +0000" stop="20261205123000 +0000" channel="bbc1.uk"><title lang="en">News &amp; Weather</title><title>Second</title></programme>
      <programme start="20261205123000 +0000" stop="20261205130000 +0000" channel="bbc1.uk"><title>Quiz</title></programme>
      <programme start="20261205190000 +0000" stop="20261205200000 +0000" channel="bbc1.uk"><title>Too late</title></programme>
      <programme start="20261205113000 +0000" stop="20261205123000 +0000" channel="other"><title>Not ours</title></programme>
    </tv>
    """
    let guide = try? EPG.parse(Data(xml.utf8), channels: ["bbc1.uk"], now: now)
    check(guide?.keys.sorted() == ["bbc1.uk"] && guide?["bbc1.uk"]?.map(\.title) == ["News & Weather", "Quiz"], "epg parse window \(String(describing: guide))")
    let nn = EPG.nowNext(guide?["bbc1.uk"], now: now)
    check(nn.now?.title == "News & Weather" && nn.next?.title == "Quiz", "epg now next")
    check(EPG.nowNext(guide?["bbc1.uk"], now: now - 3_600_000).now == nil && EPG.nowNext(guide?["bbc1.uk"], now: now - 3_600_000).next?.title == "News & Weather", "epg nothing on now")
    let gz: [UInt8] = [0x1f, 0x8b, 8, 8, 0, 0, 0, 0, 0, 3] + Array("a.xml".utf8) + [0] + [1, 2, 3, 4, 5] + [9, 9, 9, 9, 9, 9, 9, 9]
    check(EPG.isGzip(Data(gz)) && EPG.gzipPayload(Data(gz)) == Data([1, 2, 3, 4, 5]), "gzip payload")

    // ---------- Jellyfin / Emby ----------
    check(JellyfinSource.normalise(" 192.168.1.10:8096/ ") == "http://192.168.1.10:8096", "jellyfin normalise")
    check(JellyfinSource.normalise("https://jf.example.com") == "https://jf.example.com" && JellyfinSource.normalise("") == nil, "jellyfin normalise https")
    let jfItem = mobj(#"{"Id":"ep1","Name":"Pilot","Type":"Episode","ParentIndexNumber":1,"IndexNumber":2,"SeriesName":"Show","Overview":"o","ImageTags":{"Primary":"t1"}}"#)
    let jn = JellyfinSource.node(jfItem, base: "http://s:8096", apiRoot: "")
    check(jn?.style == .episode && jn?.label == "S1 E2" && jn?.folder == false && jn?.poster == "http://s:8096/Items/ep1/Images/Primary?maxWidth=400&tag=t1", "jellyfin episode node")
    check(jn?.playTitle == "Show · S1 E2 · Pilot", "episode play title")
    let series = JellyfinSource.node(mobj(#"{"Id":"s","Name":"Show","Type":"Series","ProductionYear":2019}"#), base: "http://e", apiRoot: "emby/")
    check(series?.folder == true && series?.detail == "2019 · Series" && series?.style == .poster, "jellyfin series node")
    let js = MemorySecretStore()
    let jf = JellyfinSource(kind: .jellyfin, secrets: js)
    let emby = JellyfinSource(kind: .emby, secrets: js)
    check(jf.status == nil && !jf.owns("jellyfin:1"), "jellyfin signed out")
    js.put("jf_server", "http://s:8096"); js.put("jf_token", "TOK"); js.put("jf_user", "u1"); js.put("jf_username", "dilip")
    check(jf.status == "dilip · s:8096" && emby.status == nil, "jellyfin session from Android names")
    check(jf.streamUrl("abc") == "http://s:8096/Videos/abc/stream?static=true", "jellyfin stream url has no token")
    let jh = jf.headersFor("http://s:8096/Videos/abc/stream?static=true")
    check(jh["X-Emby-Token"] == "TOK" && jh["Authorization"]?.contains("Token=\"TOK\"") == true, "jellyfin headers")
    check(jf.headersFor("http://elsewhere/x").isEmpty, "jellyfin headers only for its server")
    check(js.get("jf_device") != nil, "jellyfin device id kept")
    js.put("emby_server", "http://e:8096"); js.put("emby_token", "ET"); js.put("emby_user", "u2")
    check(emby.streamUrl("x") == "http://e:8096/emby/Videos/x/stream?static=true" && emby.headersFor("http://e:8096/emby/Videos/x/stream")["X-Emby-Authorization"] != nil, "emby api root and header")
    check(jf.owns("jellyfin:1") && !jf.owns("emby:1") && emby.owns("emby:1"), "owns keys")
    jf.signOut()
    check(jf.status == nil && js.get("jf_device") != nil && js.get("jf_token") == nil, "jellyfin sign out keeps device id")

    // ---------- Resume ----------
    let r1 = ResumeParsing.jellyfin(mobj(#"{"UserData":{"PlaybackPositionTicks":6000000000,"LastPlayedDate":"2026-12-01T10:00:00.1234567Z","Played":false}}"#))
    check(r1?.positionMs == 600_000 && r1?.playedAtMs == 1_796_119_200_123, "jellyfin resume \(String(describing: r1))")
    check(ResumeParsing.jellyfin(mobj(#"{"UserData":{"PlaybackPositionTicks":0,"Played":true}}"#)) == nil, "watched has no resume")
    check(ResumeParsing.plex(mobj(#"{"viewOffset":120000,"lastViewedAt":1700000000}"#)) == ServerResume(positionMs: 120_000, playedAtMs: 1_700_000_000_000), "plex resume")
    check(ResumeChoice.pick(explicit: 5, ownPositionMs: 100_000, ownFinished: false, ownUpdatedAt: 0, server: nil).positionMs == 5, "explicit wins")
    check(ResumeChoice.pick(explicit: nil, ownPositionMs: nil, ownFinished: false, ownUpdatedAt: nil, server: ServerResume(positionMs: 90_000, playedAtMs: nil)) == .init(positionMs: 90_000, fromServer: true), "server when nothing own")
    check(ResumeChoice.pick(explicit: nil, ownPositionMs: 200_000, ownFinished: false, ownUpdatedAt: 1_000_000, server: ServerResume(positionMs: 90_000, playedAtMs: 1_000_000 + 120_000)).fromServer, "newer server wins")
    check(!ResumeChoice.pick(explicit: nil, ownPositionMs: 200_000, ownFinished: false, ownUpdatedAt: 1_000_000, server: ServerResume(positionMs: 90_000, playedAtMs: 1_000_000 + 30_000)).fromServer, "own wins within a minute")
    check(ResumeChoice.pick(explicit: nil, ownPositionMs: nil, ownFinished: true, ownUpdatedAt: 2_000, server: ServerResume(positionMs: 90_000, playedAtMs: 1_000)).positionMs == 0, "finished here after server")
    check(ResumeChoice.pick(explicit: nil, ownPositionMs: 10_000, ownFinished: false, ownUpdatedAt: 1, server: ServerResume(positionMs: 20_000, playedAtMs: 9)).positionMs == 0, "under 30 s is the start")

    // ---------- Markers ----------
    let segs = MarkerParsing.jellyfinSegments(mobj(#"{"Items":[{"Type":"Intro","StartTicks":100000000,"EndTicks":900000000},{"Type":"Outro","StartTicks":20000000000,"EndTicks":21000000000},{"Type":"Commercial","StartTicks":1,"EndTicks":2},{"Type":"Recap","StartTicks":5,"EndTicks":5}]}"#))
    check(segs == [Segment(kind: .intro, startMs: 10_000, endMs: 90_000), Segment(kind: .credits, startMs: 2_000_000, endMs: 2_100_000)], "jellyfin segments \(segs)")
    let ch = MarkerParsing.jellyfinChapters(mobj(#"{"RunTimeTicks":30000000000,"Chapters":[{"StartPositionTicks":0,"Name":""},{"StartPositionTicks":600000000,"Name":"Act 2"},{"StartPositionTicks":50000000,"MarkerType":"IntroStart"},{"StartPositionTicks":400000000,"MarkerType":"IntroEnd"},{"StartPositionTicks":28000000000,"MarkerType":"CreditsStart"}]}"#))
    check(ch.chapters.map(\.title) == ["Chapter 1", "Act 2"] && ch.segments == [Segment(kind: .intro, startMs: 5_000, endMs: 40_000), Segment(kind: .credits, startMs: 2_800_000, endMs: 3_000_000)], "emby chapters \(ch)")
    check(MarkerParsing.merge(segs, ch.segments).count == 2 && MarkerParsing.merge([], ch.segments).count == 2, "segments merge")
    let pm = MarkerParsing.plex(mobj(#"{"duration":3000000,"Marker":[{"type":"intro","startTimeOffset":1000,"endTimeOffset":60000},{"type":"credits","startTimeOffset":2900000},{"type":"ad","startTimeOffset":1,"endTimeOffset":2}],"Chapter":[{"startTimeOffset":0,"tag":"Start","index":1},{"startTimeOffset":5000,"index":2}]}"#))
    check(pm.segments == [Segment(kind: .intro, startMs: 1_000, endMs: 60_000), Segment(kind: .credits, startMs: 2_900_000, endMs: 3_000_000)] && pm.chapters.map(\.title) == ["Start", "Chapter 2"], "plex markers \(pm)")

    // ---------- Plex ----------
    let res = marr(#"[{"name":"NAS","clientIdentifier":"abc","provides":"server","accessToken":"srvtok","connections":[{"uri":"https://relay","relay":true},{"uri":"https://remote:32400","local":false},{"uri":"http://192.168.1.5:32400","local":true}]},{"name":"Phone","clientIdentifier":"p","provides":"player"}]"#)
    let servers = PlexSource.parseServers(res, accountToken: "acct")
    check(servers == [PlexSource.Server(id: "abc", name: "NAS", token: "srvtok", uris: ["http://192.168.1.5:32400", "https://remote:32400", "https://relay"])], "plex servers local first")
    check(PlexSource.decodeServers(PlexSource.encodeServers(servers)) == servers, "plex servers round trip")
    let ps = MemorySecretStore()
    let plex = PlexSource(secrets: ps)
    check(plex.status == nil && plex.headersFor("http://192.168.1.5:32400/library/parts/1/file.mkv").isEmpty, "plex signed out")
    ps.put("plex_token", "acct"); ps.put("plex_name", "dilip"); ps.put("plex_servers", PlexSource.encodeServers(servers))
    check(plex.status == "dilip", "plex status from Android names")
    let ph = plex.headersFor("http://192.168.1.5:32400/library/parts/1/file.mkv")
    check(ph["X-Plex-Token"] == "srvtok" && ph["X-Plex-Client-Identifier"] == ps.get("plex_client"), "plex headers use the server token")
    check(plex.headersFor("http://other/x").isEmpty && plex.owns("plex:12") && !plex.owns("jellyfin:1"), "plex headers only for its servers")
    let ep = PlexSource.node(mobj(#"{"ratingKey":"9","type":"episode","title":"Pilot","parentIndex":1,"index":1,"grandparentTitle":"Show","thumb":"/library/metadata/9/thumb/1"}"#), base: "http://p:32400")
    check(ep?.label == "S1 E1" && ep?.group == "Show" && ep?.poster == "http://p:32400/photo/:/transcode?width=400&height=600&minSize=1&upscale=1&url=%2Flibrary%2Fmetadata%2F9%2Fthumb%2F1", "plex episode node")
    check(PlexSource.node(mobj(#"{"ratingKey":"1","type":"season","title":"Season 1","leafCount":10}"#), base: "b")?.detail == "10 episodes", "plex season")
    check(PlexSource.node(mobj(#"{"ratingKey":"1","type":"photo"}"#), base: "b") == nil, "plex skips other types")
    plex.signOut()
    check(plex.status == nil && ps.get("plex_client") != nil && ps.get("plex_servers") == nil, "plex sign out")

    // ---------- WebDAV ----------
    check(WebDavSource.normalise("nas.local/webdav/My Films") == "https://nas.local/webdav/My%20Films/", "webdav normalise \(String(describing: WebDavSource.normalise("nas.local/webdav/My Films")))")
    check(WebDavSource.basic("me", "pässword") == "Basic " + Data("me:pässword".utf8).base64EncodedString() && WebDavSource.basic(" ", "x") == nil, "webdav basic auth")
    let dav = """
    <?xml version="1.0" encoding="utf-8"?>
    <D:multistatus xmlns:D="DAV:">
      <D:response><D:href>/dav/Films/</D:href><D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat></D:response>
      <D:response><D:href>/dav/Films/Season%201/</D:href><D:propstat><D:prop><D:displayname></D:displayname><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat></D:response>
      <D:response><D:href>/dav/Films/b%20film.mkv</D:href><D:propstat><D:prop><D:getcontentlength>1503238554</D:getcontentlength><D:resourcetype/></D:prop></D:propstat></D:response>
      <D:response><D:href>/dav/Films/A.mp4</D:href><D:propstat><D:prop><D:displayname>A.mp4</D:displayname><D:getcontentlength>2048</D:getcontentlength><D:resourcetype/></D:prop></D:propstat></D:response>
      <D:response><D:href>/dav/Films/book.epub</D:href><D:propstat><D:prop><D:resourcetype/></D:prop></D:propstat></D:response>
    </D:multistatus>
    """
    let raw = (try? WebDavSource.parse(Data(dav.utf8))) ?? []
    check(raw.count == 5 && raw[1].name == "Season 1" && raw[1].folder && raw[2].name == "b film.mkv" && raw[2].bytes == 1_503_238_554, "propfind parse \(raw)")
    let entries = WebDavSource.entries(raw, in: "https://nas.local/dav/Films/")
    check(entries.map(\.name) == ["Season 1", "A.mp4", "b film.mkv"], "webdav folders first, videos only \(entries.map(\.name))")
    check(entries[0].href == "https://nas.local/dav/Films/Season%201/" && entries[2].href == "https://nas.local/dav/Films/b%20film.mkv", "webdav hrefs resolved")
    check(WebDavSource.node(entries[2]).detail == "1.4 GB" && SourceText.bytes(2048) == "2 KB", "file sizes")
    let ds = MemorySecretStore()
    ds.put("dav_base", "https://nas.local/dav/"); ds.put("dav_user", "me"); ds.put("dav_pass", "pw")
    let wd = WebDavSource(secrets: ds)
    check(wd.locations == [WebDavSource.Location(base: "https://nas.local/dav/", user: "me", password: "pw")] && ds.get("dav_base") == nil && ds.get("dav_locations") != nil, "webdav old login moved into the list")
    ds.put("dav_locations", #"[{"b":"https://nas.local/dav/","u":"me","p":"pw"},{"b":"https://cloud.example/remote.php/dav/files/x/","u":"","p":""}]"#)
    check(wd.status == "2 folders" && wd.labels == ["me · nas.local/dav", "cloud.example/remote.php/dav/files/x"], "webdav labels \(wd.labels)")
    check(wd.headersFor("https://nas.local/dav/Films/a.mkv")["Authorization"] == WebDavSource.basic("me", "pw"), "webdav login sent to its server")
    check(wd.headersFor("https://cloud.example/remote.php/dav/files/x/a.mkv").isEmpty && wd.headersFor("https://evil.example/a.mkv").isEmpty, "webdav login never sent elsewhere")
    wd.removeLocation(0)
    check(wd.locations.count == 1 && wd.status == "cloud.example/remote.php/dav/files/x", "webdav remove folder")

    // ---------- Registry ----------
    let rs = MemorySecretStore()
    let sources = MediaSources(secrets: rs)
    check(sources.all.map(\.id) == ["jellyfin", "emby", "plex", "webdav"], "sources order")
    check(MediaSources.isSourceKey("plex:1") && MediaSources.isSourceKey("webdav:https://x/a.mkv") && !MediaSources.isSourceKey("tt123") && !MediaSources.isSourceKey("link:x"), "source keys")
    rs.put("jf_server", "http://s:8096"); rs.put("jf_token", "T"); rs.put("jf_user", "u")
    check(sources.headersFor("http://s:8096/Videos/1/stream")["X-Emby-Token"] == "T" && sources.headersFor("https://other/x").isEmpty, "registry headers")
    let oldRecent = try? JSONDecoder().decode(RecentVideo.self, from: Data(#"{"key":"link:a","name":"A","origin":"Link","url":"https://a","positionMs":0,"durationMs":0,"updatedAt":0}"#.utf8))
    check(oldRecent != nil && oldRecent?.poster == nil, "recent video without a poster still loads")
    let lib = LibraryData()
    lib.touchRecent(RecentVideo(key: "plex:1", name: "Film", origin: "Plex", url: "http://p/f.mkv", bookmark: nil, updatedAt: Date(), poster: "http://p/poster"))
    lib.touchRecent(RecentVideo(key: "plex:1", name: "Film", origin: "Plex", url: "http://p/f.mkv", bookmark: nil, updatedAt: Date()))
    check(lib.recent.first?.poster == "http://p/poster", "recent keeps its poster")
    let jfUrl = SourceLoginURL.embedded(URL(string: "http://s:8096/Videos/1/stream?static=true")!, headers: ["X-Emby-Token": "T", "Authorization": "MediaBrowser x"])
    check(jfUrl.absoluteString == "http://s:8096/Videos/1/stream?static=true&api_key=T", "jellyfin login in address \(jfUrl)")
    check(SourceLoginURL.embedded(URL(string: "http://p:32400/library/parts/1/f.mkv")!, headers: ["X-Plex-Token": "P"]).absoluteString == "http://p:32400/library/parts/1/f.mkv?X-Plex-Token=P", "plex login in address")
    let davUrl = SourceLoginURL.embedded(URL(string: "https://nas/dav/a%20b.mkv")!, headers: ["Authorization": WebDavSource.basic("me", "p@ss:w")!])
    let davC = URLComponents(url: davUrl, resolvingAgainstBaseURL: false)
    check(davUrl.absoluteString == "https://me:p%40ss%3Aw@nas/dav/a%20b.mkv" && davC?.user == "me" && davC?.password == "p@ss:w", "webdav login in address \(davUrl)")
    check(SourceLoginURL.embedded(URL(string: "https://x/a")!, headers: [:]).absoluteString == "https://x/a", "no login, same address")
    check(SourceText.isVideoFile("a.MKV") && !SourceText.isVideoFile("a.mp3") && !SourceText.isVideoFile("mkv"), "video files")
}
