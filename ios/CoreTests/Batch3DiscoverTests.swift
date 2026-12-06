import Foundation

private func jobj(_ s: String) -> JSONObject { (try! JSONSerialization.jsonObject(with: Data(s.utf8))) as! JSONObject }

private final class Calls: @unchecked Sendable {
    var urls: [String] = []
    var tmdb: [(TmdbQuery, Int)] = []
}

private func t(_ id: String, rating: Double? = nil, genres: [String] = []) -> Title {
    Title(id: id, type: .movie, name: id, rating: rating, genres: genres)
}

@MainActor
func runBatch3DiscoverTests() async {
    // ---------- Add-on addresses ----------
    check(Addons.normalise("https://x.io/manifest.json?key=1") == "https://x.io/manifest.json?key=1", "normalise keeps query after manifest")
    check(Addons.normalise("https://x.io/abc/#frag") == "https://x.io/abc/manifest.json", "normalise strips fragment")
    check(Addons.normalise("https://x.io/manifest.json#x") == "https://x.io/manifest.json", "normalise fragment after manifest")
    check(Addons.normalise("x.io/abc//") == "https://x.io/abc/manifest.json", "normalise bare host")

    // ---------- Best of ----------
    check(BestOf.parse("2010s", now: 2026) == BestOf(key: "2010s", from: 2010, to: 2019, genre: nil), "best of decade")
    check(BestOf.parse("2020s", now: 2026)?.to == 2026, "best of current decade ends this year")
    check(BestOf.parse("2025", genre: "Action")?.label == "Best of 2025", "best of year label")
    check(BestOf.parse("2015s") == nil && BestOf.parse("abc") == nil, "best of bad keys")
    let yc = BestOf.choices(now: 2026)
    check(yc.first == "2026" && yc.contains("2000") && !yc.contains("1999") && yc.contains("2010s") && yc.last == "1950s" && !yc.contains("2020s"), "year menu \(yc.suffix(8))")

    // ---------- Spec titles and genre rules ----------
    let pop = CatalogChoice.popular(.movie)
    check(BrowseSpec(type: .movie, choice: pop, genre: "Action", best: nil, region: "US").title == "Popular Action Movies", "popular title")
    check(BrowseSpec(type: .series, choice: .topRated(.series), genre: nil, best: nil, region: "US").title == "Top Rated Series", "top rated title")
    let best = BrowseSpec(type: .movie, choice: pop, genre: "Action", best: BestOf.parse("2025"), region: "US")
    check(best.title == "Best Action Movies of 2025", "best of title \(best.title)")
    check(BrowseSpec(type: .movie, choice: pop, genre: nil, best: BestOf.parse("2010s", now: 2026), region: "US").title == "Best Movies of the 2010s", "best decade title")
    let moodSpec = BrowseSpec(type: .movie, choice: CatalogChoice(source: .mood(.funny), label: Mood.funny.title, genres: []), genre: "Action", best: nil, region: "US")
    check(!moodSpec.genreEnabled && moodSpec.appliedGenre == nil && moodSpec.title == "Something funny · Movies", "mood ignores genre")
    let prov = BrowseSpec(type: .movie, choice: CatalogChoice(source: .provider(id: 8, name: "Netflix"), label: "Netflix", genres: Browse.movieGenres), genre: "Comedy", best: nil, region: "IN")
    check(prov.genreEnabled && prov.title == "Netflix Comedy Movies", "provider title")

    // ---------- Menu ----------
    let secs = Browse.sections(.movie, addons: [], providers: [WatchProvider(id: 8, name: "Netflix")], region: "IN", tmdb: true)
    check(secs.map(\.title) == [nil, "Streaming services · India", "Moods", "Decades", "Languages"], "sections \(secs.map(\.title))")
    check(secs[0].choices.map(\.label) == ["Popular", "Top Rated", "New this year"], "first section")
    check(Browse.sections(.movie, addons: [], providers: [], region: "US", tmdb: false).map(\.title) == [nil, "Moods", "Decades"], "sections without tmdb")
    check(Browse.region(saved: "", localeRegion: "gb") == "GB" && Browse.region(saved: "IN", localeRegion: "GB") == "IN" && Browse.region(saved: "", localeRegion: nil) == "US", "region default")
    check(Browse.choices(.movie, addons: [])[0].id == "cinemeta:top", "genre pages keep popular first")

    // ---------- TMDB requests ----------
    let r1 = TmdbQuery.provider(type: .movie, id: 8, region: "IN", genre: "Comedy").request(page: 2)
    check(r1.path == "discover/movie" && r1.query["with_watch_providers"] == "8" && r1.query["watch_region"] == "IN" && r1.query["with_genres"] == "35" && r1.query["page"] == "2", "provider query")
    let r2 = TmdbQuery.best(type: .series, from: 2010, to: 2019, genre: "Sci-Fi").request(page: 1)
    check(r2.path == "discover/tv" && r2.query["first_air_date.gte"] == "2010-01-01" && r2.query["first_air_date.lte"] == "2019-12-31" && r2.query["vote_count.gte"] == "100" && r2.query["with_genres"] == "10765" && r2.query["sort_by"] == "vote_average.desc", "best query \(r2.query)")
    check(TmdbQuery.mood(type: .series, genres: ["Sci-Fi", "Fantasy"]).request(page: 1).query["with_genres"] == "10765", "mood query dedupes genres")
    check(TmdbQuery.best(type: .movie, from: 2025, to: 2025, genre: "Biography").request(page: 1).query["with_genres"] == nil, "unmapped genre not sent")
    check(TmdbQuery.language(type: .movie, code: "hi").request(page: 1).query["with_original_language"] == "hi", "language query")

    // ---------- TMDB parsing ----------
    let provs = Tmdb.parseProviders([jobj(#"{"provider_id":2,"provider_name":"Apple TV","display_priorities":{"IN":5}}"#),
                                     jobj(#"{"provider_id":8,"provider_name":"Netflix","display_priorities":{"IN":1},"logo_path":"/n.png"}"#),
                                     jobj(#"{"provider_id":9,"provider_name":"Netflix","display_priority":0}"#)], region: "IN")
    check(provs.map(\.id) == [9, 2] || provs.map(\.id) == [8, 2], "providers sorted and deduped \(provs.map(\.id))")
    let disc = Tmdb.parseDiscover([jobj(#"{"id":603,"title":"The Matrix","release_date":"1999-03-31","vote_average":8.2,"poster_path":"/m.jpg"}"#)], .movie)
    check(disc.first?.id == "tmdb:movie:603" && disc.first?.year == "1999" && disc.first?.rating == 8.2, "discover parse")
    check(Browse.tmdbRef(disc[0]) == TmdbRef(tmdbId: 603, type: .movie, name: "The Matrix", poster: "https://image.tmdb.org/t/p/w342/m.jpg", year: "1999", role: nil), "tmdb ref")
    check(Browse.tmdbRef(t("tt0133093")) == nil, "imdb titles are not refs")

    // ---------- Pager ----------
    let calls = Calls()
    var fake = BrowseSources(catalog: { url, _ in
        calls.urls.append(url.absoluteString)
        if url.absoluteString.contains("skip=") { return [] }
        if url.absoluteString.contains("genre=2019") { return [t("tt1", rating: 8), t("tt2", rating: 6.9), t("tt3", rating: 7.5, genres: ["Drama"])] }
        if url.absoluteString.contains("genre=Comedy") { return [t("tt4", rating: 6.0), t("tt5"), t("tt6", rating: 7)] }
        return [t("tt7"), t("tt1")]
    }, tmdb: nil, seen: ["tt6"])
    let decade = BrowsePager(spec: BrowseSpec(type: .movie, choice: CatalogChoice(source: .decade(2020), label: "2020s", genres: []), genre: nil, best: nil, region: "US"), tmdbConnected: false, now: 2026)
    check(decade.feeds.count == 7, "decade feeds up to now \(decade.feeds.count)")
    let fallback = BrowsePager(spec: BrowseSpec(type: .movie, choice: pop, genre: "Drama", best: BestOf.parse("2019"), region: "US"), tmdbConnected: false)
    let fb = try? await fallback.next(fake)
    check(fb?.map(\.id) == ["tt3"], "best fallback keeps 7.0+ in genre \(fb?.map(\.id) ?? [])")
    let mood = BrowsePager(spec: BrowseSpec(type: .movie, choice: CatalogChoice(source: .mood(.funny), label: "", genres: []), genre: nil, best: nil, region: "US"), tmdbConnected: false)
    let mp = try? await mood.next(fake)
    check(mp?.map(\.id) == ["tt5"], "mood fallback filters rating and seen \(mp?.map(\.id) ?? [])")
    _ = try? await mood.next(fake)
    check(mood.ended, "pager ends on empty page")
    check(calls.urls.contains { $0.hasSuffix("/catalog/movie/top/genre=Comedy&skip=3.json") }, "second page skips \(calls.urls)")
    let tmdbProv = BrowsePager(spec: prov, tmdbConnected: true)
    var noKey = fake
    noKey.tmdb = nil
    var threw = false
    do { _ = try await tmdbProv.next(noKey) } catch { threw = true }
    check(threw, "provider without key throws")
    fake.tmdb = { q, page in calls.tmdb.append((q, page)); return page < 3 ? [t("tmdb:movie:\(page)")] : [] }
    let tp = BrowsePager(spec: prov, tmdbConnected: true)
    _ = try? await tp.next(fake); _ = try? await tp.next(fake); _ = try? await tp.next(fake)
    check(calls.tmdb.map { $0.1 } == [1, 2, 3] && tp.items.count == 2 && tp.ended, "tmdb pages count up")
    let moodTmdb = BrowsePager(spec: BrowseSpec(type: .movie, choice: CatalogChoice(source: .mood(.thrilling), label: "", genres: []), genre: nil, best: nil, region: "US"), tmdbConnected: true)
    check(moodTmdb.feeds == [.tmdb(.mood(type: .movie, genres: ["Thriller", "Action"]))], "mood with tmdb is one query")
    check(Browse.interleave([[t("a"), t("b")], [t("c")]]).map(\.id) == ["a", "c", "b"], "interleave")

    // ---------- Stream info: new facts ----------
    var i = StreamInfo.parse(name: "Torrentio 4k", description: "Show.S01E01.2160p.NF.WEB-DL.DDP5.1.Atmos.DV.HEVC 8.1 GB")
    check(i.service == "Netflix" && i.channels == "5.1" && i.dvOnly && !i.dvProfile7, "service channels dv-only \(String(describing: i.channels))")
    i = StreamInfo.parse(name: "x", description: "Film.2160p.UHD.BluRay.REMUX.DV.HDR.TrueHD.7.1 60 GB")
    check(i.dvProfile7 && !i.dvOnly && i.channels == "7.1", "dv p7")
    let badges = i.badgeList(dolbyVisionSupported: false)
    check(badges.contains(Badge(text: "DV P7", kind: .dolbyVision)) && badges.contains(Badge(text: "Plays as HDR10", kind: .info)), "p7 badges")
    check(badges.contains(Badge(text: "60 GB", kind: .sizeLarge)), "large size badge")
    i = StreamInfo.parse(name: "x", description: "Film.1080p.DV.WEB 2 GB")
    check(i.badgeList(dolbyVisionSupported: false).contains(Badge(text: "DV only · colours may be off", kind: .warning)) && !i.badgeList(dolbyVisionSupported: true).contains { $0.kind == .warning }, "dv only warning")
    check(StreamInfo.parse(name: "[RD+] T", description: "Film.1080p.WEB-DL 2 GB").badgeList(dolbyVisionSupported: true).contains(Badge(text: "Blocked on Real-Debrid", kind: .warning)), "rd blocked badge")
    check(StreamInfo.parse(name: "x", description: "Film.HDCAM").badgeList(dolbyVisionSupported: true).contains(Badge(text: "Low quality", kind: .warning)), "low quality")
    i = StreamInfo.parse(name: "x", description: "Clip.VP9.Opus 300 MB")
    check(i.codec == "VP9" && i.audio == ["Opus"], "vp9 opus")
    check(StreamInfo.parse(name: "x", description: "a.FLAC").audio == ["FLAC"], "flac")
    check(StreamInfo.parse(name: "x", description: "Movie 5.1 GB").channels == nil, "5.1 GB is a size")
    check(StreamInfo.parse(name: "x", description: "Movie.AMZN.WEB-DL").service == "Prime Video" && StreamInfo.parse(name: "x", description: "Movie.DSNP").service == "Disney+", "services")

    // ---------- Language order ----------
    let en = StreamInfo.parse(name: "x", description: "Film 1080p")
    let hi = StreamInfo.parse(name: "x", description: "Film 1080p Hindi")
    let both = StreamInfo.parse(name: "x", description: "Film 1080p Hindi English")
    check(en.languageRank(["hi", "en"]) == 1 && hi.languageRank(["hi", "en"]) == 0 && both.languageRank(["hi", "en"]) < 0, "language rank")
    check(StreamInfo.parse(name: "x", description: "Multi").languageRank(["en"]) == 0.4 && en.languageRank([]) == 0, "rank multi and empty")
    let sa = AddonStream(addonName: "A", name: "1", description: "Film English", url: "https://a")
    let sb = AddonStream(addonName: "A", name: "2", description: "Film Hindi", url: "https://b")
    let sync = AddonStream(addonName: "A", name: "Sync library", description: "Sync your library.\nmore", url: "https://c")
    check(StreamList.ordered([sa, sb, sync], languages: ["hi"]).map(\.name) == ["2", "1"], "ordered by language, actions dropped")
    check(StreamList.ordered([sa, sb], languages: []).map(\.name) == ["1", "2"], "no preference keeps order")
    check(StreamList.actionLabel(sync) == "Sync your library" && StreamList.actions([sa, sync]).count == 1, "action label")

    // ---------- Source list rules ----------
    let tor = AddonStream(addonName: "T", name: "T\n1080p", description: "Film.1080p", infoHash: "abc")
    let groups = [AddonStreams(addonUrl: "u1", addonName: "T", loading: false, streams: [tor, sync]), AddonStreams(addonUrl: "u2", addonName: "B", loading: true)]
    check(StreamList.chips(groups).map { "\($0.name)=\($0.count)" } == ["T=1", "B=0"], "chips count")
    check(StreamList.chipLabel("T", 1) == "T  1" && StreamList.chipLabel("B", 0) == "B", "chip label")
    check(StreamList.needsDebrid(groups, debridConnected: false) && !StreamList.needsDebrid(groups, debridConnected: true), "needs debrid banner")
    check(StreamList.heading(tor, info: tor.info, debridName: nil, cacheName: nil, cached: nil) == "1080p · Torrent · needs a debrid account", "heading no debrid")
    check(StreamList.heading(tor, info: tor.info, debridName: "TorBox", cacheName: "TorBox", cached: ["abc"]) == "1080p · TorBox ⚡ Instant", "heading cached")
    check(StreamList.heading(tor, info: tor.info, debridName: "TorBox", cacheName: "TorBox", cached: []) == "1080p · TorBox · not cached", "heading not cached")
    check(StreamList.heading(tor, info: tor.info, debridName: "Real-Debrid", cacheName: nil, cached: nil) == "1080p · Real-Debrid", "heading unknown")
    let direct = AddonStream(addonName: "T", name: "[TB+] T 720p", description: "x", url: "https://x")
    check(StreamList.heading(direct, info: direct.info, debridName: nil, cacheName: nil, cached: nil) == "720p · TorBox ⚡ Instant", "heading tagged link")
    let yt = AddonStream(addonName: "T", name: "Trailer", ytId: "abc")
    check(StreamList.heading(yt, info: yt.info, debridName: nil, cacheName: nil, cached: nil) == "YouTube", "heading youtube")
    check(StreamList.tap(yt) == .open(URL(string: "https://www.youtube.com/watch?v=abc")!) && StreamList.tap(sync) == .action && StreamList.tap(tor) == .resolve && StreamList.tap(direct) == .play, "tap kinds")
    check(StreamList.tap(AddonStream(addonName: "T", externalUrl: "javascript:x")) == .unsupported, "unsafe external link ignored")
    check(StreamList.details(AddonStream(addonName: "T", name: "A\nB")) == "A B", "details falls back to name")
    check(StreamList.whyNothing([AddonStreams(addonUrl: "u", addonName: "T", loading: false)], debridConnected: true) == "No streams were found for this title.", "why: none")
    check(StreamList.whyNothing(groups, debridConnected: false)?.hasPrefix("These streams need a debrid account") == true, "why: debrid")
    check(StreamList.whyNothing(groups, debridConnected: true, hasStreamAddons: false) == nil, "why: no add-ons")
    let log = StreamList.SyncLog()
    let t0 = Date(timeIntervalSince1970: 0)
    check(log.claim("Comet", now: t0) && !log.claim("Comet", now: t0.addingTimeInterval(600)) && log.claim("Other", now: t0) && log.claim("Comet", now: t0.addingTimeInterval(1801)), "sync at most every 30 min")

    // ---------- Debrid choice ----------
    check(DebridChoice.active(preferred: "", connected: ["RD", "TB"]) == "TB", "default TorBox first")
    check(DebridChoice.active(preferred: "rd", connected: ["RD", "TB"]) == "RD", "chosen Real-Debrid")
    check(DebridChoice.active(preferred: "pm", connected: ["RD", "TB"]) == "TB" && DebridChoice.active(preferred: "", connected: []) == nil, "chosen but not connected")
    check(DebridChoice.cacheChecker(preferred: "rd", connected: ["RD", "TB"]) == nil, "RD chosen: no cache check")
    check(DebridChoice.cacheChecker(preferred: "pm", connected: ["PM", "TB"]) == "PM" && DebridChoice.cacheChecker(preferred: "", connected: ["RD", "PM"]) == "PM", "cache checker")

    // ---------- Real-Debrid device sign-in ----------
    let now = Date(timeIntervalSince1970: 1_000)
    let dc = try? RealDebrid.parseDeviceCode(jobj(#"{"device_code":"D","user_code":"ABCD","interval":1,"expires_in":120,"verification_url":"https://real-debrid.com/device"}"#), now: now)
    check(dc?.userCode == "ABCD" && dc?.interval == 2 && dc?.expiresAt == now.addingTimeInterval(120), "device code parse")
    check((try? RealDebrid.parseDeviceCode(jobj(#"{"user_code":"A"}"#), now: now)) == nil, "device code needs both codes")
    let rs = MemorySecretStore()
    let rd = RealDebrid(secrets: rs)
    rs.put("rd_access", "a"); rs.put("rd_refresh", "r")
    check(rd.isConnected && !rd.signedInWithToken, "device sign-in from Android")
    rs.remove("rd_refresh")
    check(rd.signedInWithToken, "token sign-in")
    if let code = dc {
        var expired = false
        do { _ = try await rd.checkDeviceLogin(code, now: now.addingTimeInterval(600)) } catch { expired = true }
        check(expired, "expired code stops polling")
    }

    // ---------- Settings ----------
    let old = try? JSONDecoder().decode(AppSettings.self, from: Data(#"{"oneTap":false}"#.utf8))
    check(old?.watchRegion == "" && old?.preferredDebrid == "" && old?.oneTap == false, "old settings load")
    var st = AppSettings()
    st.apply(portable: ["region": "in", "debrid": "RD"])
    check(st.watchRegion == "IN" && st.preferredDebrid == "rd", "portable region and debrid in")
    let out = st.portable(base: [:])
    check(out["region"] as? String == "IN" && out["debrid"] as? String == "rd", "portable region and debrid out")
}
