import Foundation

/// A season as TMDB describes it (season info card on the title page).
struct SeasonInfo: Hashable {
    var number: Int
    var name: String
    var poster: String?
    var overview: String?
    var episodeCount: Int
    var airDate: String?
}

/// A franchise (TMDB collection). Parts carry "tmdb:movie:603" ids until resolved.
struct TitleCollection: Hashable {
    var id: Int
    var name: String
    var parts: [Title]
}

/// Where a title comes from, for the Cinema passport.
struct TitleFacts: Hashable, Codable {
    var countries: [String]
    var language: String?
    var year: Int?
}

/// Everything the title page takes from TMDB in one request (Android `TmdbExtras`).
struct TmdbTitleExtras {
    var tmdbId: Int
    var cast: [Person] = []
    /// Creators and key crew; one entry per person and job (see `Tmdb.makers`).
    var crew: [Person] = []
    var recommendations: [Title] = []
    var similar: [Title] = []
    var collection: TitleCollection?
    var seasons: [SeasonInfo] = []
    /// TMDB's audience score, 0–10 (ignored under 10 votes).
    var score: Double?
    var rating: ContentRating?
    var creditScenes: CreditScenes?
    /// YouTube trailers and teasers (see `Tmdb.parseVideos`).
    var videos: [TmdbVideo] = []
    /// TMDB keywords (Déjà vu); asked for in the same request.
    var keywords: [TmdbKeyword] = []
    /// A poster with no words on it (TMDB language none or "xx"), for the tall cover; nil if TMDB has none. Asked for in
    /// the same request (TallCover).
    var textlessPoster: String? = nil
}

/// A trailer or teaser on YouTube.
struct TmdbVideo: Hashable, Identifiable {
    var key: String
    var name: String
    var type: String
    var official: Bool
    var published: String?
    var id: String { key }
    /// 16:9 picture from YouTube (no black bars).
    var thumbnail: String { "https://i.ytimg.com/vi/\(key)/mqdefault.jpg" }
    var url: URL? { URL(string: "https://www.youtube.com/watch?v=\(key)") }
}

/// One credit on a person's page.
struct PersonCredit: Hashable {
    var title: Title
    var role: String?
    var department: String
    var year: String?
    var popularity: Double
}

struct PersonFull: Hashable {
    var id: Int
    var name: String
    var photo: String?
    var department: String?
    var biography: String?
    var birthday: String?
    var deathday: String?
    var place: String?
    /// Every credit, newest first (undated first), one per title and department.
    var filmography: [PersonCredit]
    /// Their most popular titles.
    var knownFor: [Title]
}

extension Title {
    /// For titles that only TMDB knows yet ("tmdb:movie:603"): the reference the title page resolves.
    var tmdbRef: TmdbRef? {
        guard let (type, id) = Tmdb.parseTitleId(self.id) else { return nil }
        return TmdbRef(tmdbId: id, type: type, name: name, poster: poster, year: year, role: nil)
    }
}

private final class TmdbMemo {
    static let shared = TmdbMemo()
    private let lock = NSLock()
    private var scores: [String: Double?] = [:]
    private var imdb: [String: String] = [:]
    func score(_ k: String) -> Double?? { lock.lock(); defer { lock.unlock() }; return scores[k] }
    func setScore(_ k: String, _ v: Double?) { lock.lock(); if scores.count < 4000 { scores[k] = v }; lock.unlock() }
    func imdbId(_ k: String) -> String? { lock.lock(); defer { lock.unlock() }; return imdb[k] }
    func setImdb(_ k: String, _ v: String) { lock.lock(); if imdb.count < 4000 { imdb[k] = v }; lock.unlock() }
}

extension Tmdb {
    static let keyJobs = ["Director", "Screenplay", "Writer", "Novel", "Original Music Composer", "Director of Photography"]

    private static func kind(_ t: TitleType) -> String { t == .movie ? "movie" : "tv" }

    static func tmdbTitleId(_ type: TitleType, _ id: Int) -> String { "tmdb:\(type.rawValue):\(id)" }

    /// (type, TMDB id) from "tmdb:movie:603", or nil for other ids.
    static func parseTitleId(_ id: String) -> (TitleType, Int)? {
        let p = id.split(separator: ":")
        guard p.count == 3, p[0] == "tmdb", let n = Int(p[2]), let t = TitleType.from(String(p[1])) else { return nil }
        return (t, n)
    }

    /// A TMDB result as a Title keyed "tmdb:type:id" (or its IMDb id when the result has one).
    static func parseTitle(_ o: JSONObject, _ fallback: TitleType) -> Title? {
        guard let id = o.int("id"), let name = o.str("title") ?? o.str("name") else { return nil }
        let type = mediaType(o.str("media_type")) ?? fallback
        let imdb = o.str("imdb_id").flatMap { $0.hasPrefix("tt") ? $0 : nil }
        let date = o.str("release_date") ?? o.str("first_air_date")
        let votes = o.int("vote_count") ?? 1
        return Title(id: imdb ?? tmdbTitleId(type, id), type: type, name: name,
                     poster: image(o.str("poster_path"), "w342"), background: image(o.str("backdrop_path"), "w1280"),
                     year: date.map { String($0.prefix(4)) }.flatMap { $0.isEmpty ? nil : $0 },
                     rating: o.double("vote_average").flatMap { $0 > 0 && votes > 0 ? $0 : nil },
                     genres: o.objs("genres").compactMap { $0.str("name") }, overview: o.str("overview"))
    }

    /// Creators, then the key crew in Android's job order; one entry per person and job, at most 12.
    static func parseCrew(_ root: JSONObject) -> [Person] {
        let creators = root.objs("created_by").compactMap { c -> Person? in
            guard let id = c.int("id"), let n = c.str("name") else { return nil }
            return Person(id: id, name: n, role: "Creator", photo: image(c.str("profile_path"), "w185"))
        }
        let crew = (root.obj("credits") ?? [:]).objs("crew").filter { keyJobs.contains($0.str("job") ?? "") }
            .enumerated().sorted { a, b in
                let ia = keyJobs.firstIndex(of: a.element.str("job") ?? "") ?? 99, ib = keyJobs.firstIndex(of: b.element.str("job") ?? "") ?? 99
                return ia != ib ? ia < ib : a.offset < b.offset
            }
            .compactMap { c -> Person? in
                guard let id = c.element.int("id"), let n = c.element.str("name") else { return nil }
                return Person(id: id, name: n, role: c.element.str("job"), photo: image(c.element.str("profile_path"), "w185"))
            }
        var seen = Set<String>()
        return (creators + crew).filter { seen.insert("\($0.id)|\($0.role ?? "")").inserted }.prefix(12).map { $0 }
    }

    /// One box per person with every job joined: "Director · Screenplay".
    static func makers(_ crew: [Person]) -> [Person] {
        var order: [Int] = []
        var byId: [Int: Person] = [:]
        for p in crew {
            if var have = byId[p.id] {
                if let r = p.role, !(have.role ?? "").components(separatedBy: " · ").contains(r) { have.role = [have.role, r].compactMap { $0 }.joined(separator: " · ") }
                if have.photo == nil { have.photo = p.photo }
                byId[p.id] = have
            } else { byId[p.id] = p; order.append(p.id) }
        }
        return order.compactMap { byId[$0] }
    }

    /// The studio's own trailers and teasers on YouTube from a "videos" answer (TMDB's "official"; fan uploads and
    /// re-cuts are left out, owner): trailers first, then newest; at most 20. None official: none shown.
    static func parseVideos(_ root: JSONObject) -> [TmdbVideo] {
        var seen = Set<String>()
        let list = (root.obj("videos") ?? [:]).objs("results").compactMap { v -> TmdbVideo? in
            guard v.str("site") == "YouTube", v.bool("official") == true, let key = v.str("key"), !key.isEmpty, let type = v.str("type"),
                  type == "Trailer" || type == "Teaser", seen.insert(key).inserted else { return nil }
            return TmdbVideo(key: key, name: v.str("name") ?? type, type: type, official: v.bool("official") ?? false, published: v.str("published_at"))
        }
        let sorted = list.sorted { a, b in
            if (a.type == "Trailer") != (b.type == "Trailer") { return a.type == "Trailer" }
            if a.official != b.official { return a.official }
            return (a.published ?? "") > (b.published ?? "")
        }
        return Array(sorted.prefix(20))
    }

    static func parseSeasons(_ root: JSONObject) -> [SeasonInfo] {
        root.objs("seasons").map { s in
            SeasonInfo(number: s.int("season_number") ?? 0, name: s.str("name") ?? "Season", poster: image(s.str("poster_path"), "w342"),
                       overview: s.str("overview"), episodeCount: s.int("episode_count") ?? 0, airDate: s.str("air_date"))
        }
    }

    static func score(_ o: JSONObject) -> Double? {
        guard let v = o.double("vote_average"), v > 0, (o.int("vote_count") ?? 0) >= 10 else { return nil }
        return v
    }

    func titleExtras(imdb: String, type: TitleType) async throws -> TmdbTitleExtras? {
        guard let id = try await tmdbId(imdb: imdb, type: type) else { return nil }
        return try await titleExtras(type: type, tmdbId: id)
    }

    func titleExtras(type: TitleType, tmdbId: Int) async throws -> TmdbTitleExtras {
        let more = type == .movie ? "credits,recommendations,similar,videos,release_dates,keywords,images" : "credits,recommendations,similar,videos,content_ratings,keywords,images"
        // Trailers in English, Hindi or with no language set (TMDB otherwise lists only the request language's).
        // Textless posters ride along too (images limited to pictures without a language), for the tall cover.
        let root = try await query("\(Tmdb.kind(type))/\(tmdbId)", ["append_to_response": more, "include_video_language": "en,hi,null",
                                                                    "include_image_language": "xx,null"])
        let cast = Tmdb.parseCredits(root, type).cast
        let recs = (root.obj("recommendations") ?? [:]).objs("results").compactMap { Tmdb.parseTitle($0, type) }.filter { $0.poster != nil }
        let recIds = Set(recs.map(\.id))
        let sim = (root.obj("similar") ?? [:]).objs("results").compactMap { Tmdb.parseTitle($0, type) }.filter { $0.poster != nil && !recIds.contains($0.id) }
        var col: TitleCollection?
        if type == .movie, let cid = root.obj("belongs_to_collection")?.int("id") { col = try? await collection(cid) }
        return TmdbTitleExtras(tmdbId: tmdbId, cast: cast, crew: Tmdb.parseCrew(root), recommendations: Array(recs.prefix(20)), similar: Array(sim.prefix(20)),
                               collection: col, seasons: Tmdb.parseSeasons(root), score: Tmdb.score(root),
                               rating: Tmdb.contentRating(root), creditScenes: type == .movie ? Tmdb.creditScenes(root) : nil,
                               videos: Tmdb.parseVideos(root), keywords: DejaVu.parseKeywords(root),
                               textlessPoster: Tmdb.textlessPoster(root))
    }

    func collection(_ id: Int) async throws -> TitleCollection {
        let root = try await query("collection/\(id)", [:])
        let parts = root.objs("parts").compactMap { Tmdb.parseTitle($0, .movie) }.sorted { ($0.year ?? "9999") < ($1.year ?? "9999") }
        return TitleCollection(id: id, name: root.str("name") ?? "Collection", parts: parts)
    }

    /// One season's episodes, to fill in names, pictures, descriptions and dates Cinemeta lacks.
    func season(tvId: Int, number: Int) async throws -> [Episode] {
        let root = try await query("tv/\(tvId)/season/\(number)", [:])
        return Tmdb.parseSeason(root, number: number)
    }

    static func parseSeason(_ root: JSONObject, number: Int) -> [Episode] {
        root.objs("episodes").map { e in
            let n = e.int("episode_number") ?? 0
            return Episode(id: "", season: e.int("season_number") ?? number, number: n, name: e.str("name") ?? "Episode \(n)",
                           overview: e.str("overview"), thumbnail: image(e.str("still_path"), "w300"), released: e.str("air_date"))
        }
    }

    /// Cinemeta's episodes with TMDB's details where Cinemeta has none.
    static func merge(_ episodes: [Episode], with tmdb: [Episode]) -> [Episode] {
        var by: [EpisodeKey: Episode] = [:]
        for e in tmdb { by[EpisodeKey(season: e.season, number: e.number)] = e }
        return episodes.map { e in
            guard let t = by[EpisodeKey(season: e.season, number: e.number)] else { return e }
            var m = e
            if e.name.trimmingCharacters(in: .whitespaces).isEmpty || e.name.hasPrefix("Episode ") { m.name = t.name }
            if (e.overview ?? "").trimmingCharacters(in: .whitespaces).isEmpty { m.overview = t.overview }
            if e.thumbnail == nil { m.thumbnail = t.thumbnail }
            if e.released == nil { m.released = t.released }
            return m
        }
    }

    /// What's trending this week, for the home carousel. Ids are TMDB ids until resolved.
    func trending(_ type: TitleType) async throws -> [Title] {
        try await query("trending/\(Tmdb.kind(type))/week", [:]).objs("results").compactMap { Tmdb.parseTitle($0, type) }
    }

    /// Recommendations for an IMDb-keyed title ("Because you watched").
    func recommendationsFor(_ type: TitleType, imdb: String) async throws -> [Title] {
        guard let id = try await tmdbId(imdb: imdb, type: type) else { return [] }
        return try await query("\(Tmdb.kind(type))/\(id)/recommendations", [:]).objs("results").compactMap { Tmdb.parseTitle($0, type) }.filter { $0.poster != nil }
    }

    /// TMDB's score for an IMDb id, for cards Cinemeta left unrated. Remembered for the session.
    func score(_ type: TitleType, imdb: String) async throws -> Double? {
        let k = "\(type.rawValue):\(imdb)"
        if let hit = TmdbMemo.shared.score(k) { return hit }
        let root = try await query("find/\(HTTP.enc(imdb))", ["external_source": "imdb_id"])
        let first = root.objs(type == .movie ? "movie_results" : "tv_results").first
        let v = first.flatMap { Tmdb.score($0) }
        TmdbMemo.shared.setScore(k, v)
        return v
    }

    /// TMDB's poster or backdrop for an IMDb id (films first, then series), for covers Cinemeta has none of.
    func artwork(imdb: String, kind: String) async -> String? {
        guard isConnected, let root = try? await query("find/\(HTTP.enc(imdb))", ["external_source": "imdb_id"]) else { return nil }
        return Tmdb.artwork(root, kind: kind)
    }

    static func artwork(_ findRoot: JSONObject, kind: String) -> String? {
        for k in ["movie_results", "tv_results"] {
            if let o = findRoot.objs(k).first, let p = image(o.str(kind == "poster" ? "poster_path" : "backdrop_path"), kind == "poster" ? "w500" : "w1280") { return p }
        }
        return nil
    }

    /// The IMDb id of a TMDB title, remembered for the session.
    func imdbId(_ type: TitleType, tmdbId: Int) async throws -> String? {
        let k = "\(type.rawValue):\(tmdbId)"
        if let hit = TmdbMemo.shared.imdbId(k) { return hit }
        let s = try await query("\(Tmdb.kind(type))/\(tmdbId)/external_ids", [:]).str("imdb_id")
        guard let v = s, v.hasPrefix("tt") else { return nil }
        TmdbMemo.shared.setImdb(k, v)
        return v
    }

    /// Countries, original language and year (Cinema passport).
    func factsFor(_ type: TitleType, imdb: String) async throws -> TitleFacts? {
        guard let id = try await tmdbId(imdb: imdb, type: type) else { return nil }
        return Tmdb.parseFacts(try await query("\(Tmdb.kind(type))/\(id)", [:]), type)
    }

    static func parseFacts(_ root: JSONObject, _ type: TitleType) -> TitleFacts {
        let countries = type == .movie ? root.objs("production_countries").compactMap { $0.str("iso_3166_1") } : root.strings("origin_country")
        var seen = Set<String>()
        let date = root.str(type == .movie ? "release_date" : "first_air_date")
        return TitleFacts(countries: countries.filter { seen.insert($0).inserted }, language: root.str("original_language"),
                          year: date.flatMap { Int($0.prefix(4)) })
    }

    func personFull(_ id: Int) async throws -> PersonFull {
        let root = try await query("person/\(id)", ["append_to_response": "combined_credits"])
        guard let p = Tmdb.parsePersonFull(root) else { throw DipashError.message("No details for this person") }
        return p
    }

    static func parsePersonFull(_ o: JSONObject) -> PersonFull? {
        guard let id = o.int("id"), let name = o.str("name") else { return nil }
        let cc = o.obj("combined_credits") ?? [:]
        let all = cc.objs("cast").map { ($0, "Acting") } + cc.objs("crew").map { ($0, $0.str("department") ?? "Crew") }
        let credited = all.compactMap { (c, dept) -> PersonCredit? in
            let genres = (c["genre_ids"] as? [Any] ?? []).compactMap { ($0 as? NSNumber)?.intValue ?? Int("\($0)") }
            guard PersonFilter.keep(mediaType: c.str("media_type"), genreIds: genres, character: c.str("character")),
                  let t = parseTitle(c, c.str("media_type") == "tv" ? .series : .movie) else { return nil }
            return PersonCredit(title: t, role: c.str("character") ?? c.str("job"), department: dept, year: t.year, popularity: c.double("popularity") ?? 0)
        }
        var seen = Set<String>()
        let known = credited.sorted { $0.popularity > $1.popularity }.map(\.title).filter { seen.insert($0.id).inserted }.prefix(12)
        return PersonFull(id: id, name: name, photo: image(o.str("profile_path"), "h632"), department: o.str("known_for_department"),
                          biography: o.str("biography"), birthday: o.str("birthday"), deathday: o.str("deathday"), place: o.str("place_of_birth"),
                          filmography: PersonFilter.merge(credited), knownFor: Array(known))
    }
}

/// Which of a person's credits belong on their page (Android `PersonFilter`).
enum PersonFilter {
    /// TMDB TV genres that aren't the person's work: Talk, News, Reality.
    static let notWork: Set<Int> = [10767, 10763, 10764]

    static func keep(mediaType: String?, genreIds: [Int], character: String?) -> Bool {
        guard mediaType == "movie" || mediaType == "tv" else { return false }
        if mediaType == "tv" && genreIds.contains(where: { notWork.contains($0) }) { return false }
        if let ch = character?.trimmingCharacters(in: .whitespaces), !ch.lowercased().contains("voice"),
           ch.range(of: #"^(self|himself|herself|themselves|narrator \(voice\)|host|guest)\b"#, options: [.regularExpression, .caseInsensitive]) != nil {
            return false
        }
        return true
    }

    static func isAwardShow(_ name: String) -> Bool {
        name.range(of: "award|oscars|filmfare|ceremony|academy awards|golden globe", options: [.regularExpression, .caseInsensitive]) != nil
    }

    /// One entry per title and department, roles joined, newest first; undated titles first ("upcoming").
    static func merge(_ credits: [PersonCredit]) -> [PersonCredit] {
        var order: [String] = []
        var groups: [String: [PersonCredit]] = [:]
        for c in credits where !isAwardShow(c.title.name) {
            let k = c.title.id + "|" + c.department
            if groups[k] == nil { order.append(k) }
            groups[k, default: []].append(c)
        }
        let merged = order.compactMap { k -> PersonCredit? in
            guard let same = groups[k], var first = same.first else { return nil }
            var roles: [String] = []
            for r in same.compactMap({ $0.role?.trimmingCharacters(in: .whitespaces) }) where !r.isEmpty && !roles.contains(r) { roles.append(r) }
            first.role = roles.isEmpty ? nil : roles.joined(separator: " · ")
            first.popularity = same.map(\.popularity).max() ?? 0
            return first
        }
        return merged.enumerated().sorted { a, b in
            let ya = a.element.year ?? "9999", yb = b.element.year ?? "9999"
            if ya != yb { return ya > yb }
            if a.element.popularity != b.element.popularity { return a.element.popularity > b.element.popularity }
            return a.offset < b.offset
        }.map { $0.element }
    }
}

/// Plain facts from a person's TMDB record (Android `PersonFacts`).
enum PersonFacts {
    static let months = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]

    /// "1940-11-12" → "12 Nov 1940"; anything else as it is.
    static func date(_ iso: String) -> String {
        let p = iso.split(separator: "-").map(String.init)
        guard p.count == 3, let m = Int(p[1]), (1...12).contains(m), let d = Int(p[2]) else { return iso }
        return "\(d) \(months[m - 1]) \(p[0])"
    }

    private static func ymd(_ s: String?) -> (Int, Int, Int)? {
        guard let p = s?.split(separator: "-"), p.count == 3, let y = Int(p[0]), let m = Int(p[1]), let d = Int(p[2].prefix(2)) else { return nil }
        return (y, m, d)
    }

    /// Age today, or at death. `today` is "yyyy-MM-dd".
    static func age(_ birthday: String?, _ deathday: String?, today: String) -> Int? {
        guard let b = ymd(birthday), let e = ymd(deathday) ?? ymd(today) else { return nil }
        var a = e.0 - b.0
        if (e.1, e.2) < (b.1, b.2) { a -= 1 }
        return a >= 0 ? a : nil
    }

    /// "Age 63 · Born 12 Nov 1960" or "Born 12 Nov 1940 · Died 27 Jul 1992, aged 51".
    static func lifeLine(_ birthday: String?, _ deathday: String?, today: String) -> String? {
        let a = age(birthday, deathday, today: today)
        guard let b = birthday else { return deathday.map { "Died \(date($0))" } }
        if let d = deathday { return "Born \(date(b)) · Died \(date(d))" + (a.map { ", aged \($0)" } ?? "") }
        return [a.map { "Age \($0)" }, "Born \(date(b))"].compactMap { $0 }.joined(separator: " · ")
    }

    /// "1973–1992", "2019–now" or one year.
    static func yearsActive(_ credits: [PersonCredit], deathday: String?, thisYear: Int) -> String? {
        let years = credits.compactMap { $0.year.flatMap { Int($0.prefix(4)) } }.filter { $0 <= thisYear }
        guard let first = years.min(), let last = years.max() else { return nil }
        if first == last { return "\(first)" }
        if deathday == nil && last >= thisYear - 1 { return "\(first)–now" }
        return "\(first)–\(last)"
    }

    static func job(_ department: String?) -> String? {
        switch department {
        case nil: return nil
        case "Acting": return "Actor"
        case "Directing": return "Director"
        case "Writing": return "Writer"
        case "Production": return "Producer"
        case "Sound": return "Music"
        case "Camera": return "Cinematography"
        default: return department
        }
    }

    static func count(_ n: Int, _ one: String, _ many: String? = nil) -> String { "\(n) \(n == 1 ? one : (many ?? one + "s"))" }

    /// Filmography tabs: the main department first, then the others by size.
    static func tabs(_ credits: [PersonCredit], main: String?) -> [(String, [PersonCredit])] {
        var order: [String] = []
        var groups: [String: [PersonCredit]] = [:]
        for c in credits {
            if groups[c.department] == nil { order.append(c.department) }
            groups[c.department, default: []].append(c)
        }
        return order.enumerated().sorted { a, b in
            let am = a.element == main, bm = b.element == main
            if am != bm { return am }
            let ca = groups[a.element]?.count ?? 0, cb = groups[b.element]?.count ?? 0
            return ca != cb ? ca > cb : a.offset < b.offset
        }.map { ($0.element, groups[$0.element] ?? []) }
    }

    /// The year column: blank or future dates read "Soon".
    static func yearLabel(_ year: String?, thisYear: Int) -> String {
        guard let y = year.flatMap({ Int($0.prefix(4)) }) else { return "Soon" }
        return y > thisYear ? "Soon" : "\(y)"
    }
}

/// Universe Navigator: a TMDB collection in release order with what's been watched (Android `Universe`).
struct UniverseItem: Hashable {
    var title: Title
    var number: Int
    var watched: Bool
    var current: Bool
    var released: Bool
}

struct Universe: Hashable {
    var name: String
    var items: [UniverseItem]

    var released: Int { items.filter(\.released).count }
    var watched: Int { items.filter(\.watched).count }
    /// The first released film not finished yet.
    var next: UniverseItem? { items.first { $0.released && !$0.watched } }
    var line: String {
        if watched == 0 { return "Release order · \(items.count) films" }
        if next == nil { return "Release order · all \(released) watched" }
        return "Release order · \(watched) of \(released) watched"
    }

    /// `imdbOf` maps a part's id to its IMDb id where known; `currentIds` are the page's own ids.
    static func build(_ col: TitleCollection, imdbOf: [String: String], watchedImdb: Set<String>, currentIds: Set<String>, thisYear: Int) -> Universe {
        let sorted = col.parts.enumerated().sorted { a, b in
            let ya = a.element.year.flatMap { Int($0.prefix(4)) } ?? 9999, yb = b.element.year.flatMap { Int($0.prefix(4)) } ?? 9999
            return ya != yb ? ya < yb : a.offset < b.offset
        }.map(\.element)
        let items = sorted.enumerated().map { i, t -> UniverseItem in
            let imdb = imdbOf[t.id] ?? (t.isImdb ? t.id : nil)
            var title = t
            if let im = imdb {
                title.id = im
                title.logo = "https://images.metahub.space/logo/medium/\(im)/img"
            }
            let year = t.year.flatMap { Int($0.prefix(4)) }
            return UniverseItem(title: title, number: i + 1, watched: imdb.map { watchedImdb.contains($0) } ?? false,
                                current: currentIds.contains(t.id) || (imdb.map { currentIds.contains($0) } ?? false),
                                released: year.map { $0 <= thisYear } ?? false)
        }
        return Universe(name: col.name, items: items)
    }
}
