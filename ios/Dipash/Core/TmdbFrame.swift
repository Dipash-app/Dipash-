import Foundation

/// One release from TMDB's release_dates: type 1 premiere, 2 limited, 3 cinemas, 4 digital, 5 physical, 6 TV.
struct TmdbRelease: Hashable {
    var country: String
    var type: Int
    var date: String
    var note: String?
}

/// A production company, with its logo when TMDB has one.
struct TmdbCompany: Hashable, Identifiable {
    var id: Int
    var name: String
    var logo: String?
}

/// A making-of clip on YouTube (TMDB video types "Featurette" and "Behind the Scenes").
struct TmdbMakingOf: Hashable, Identifiable {
    var key: String
    var name: String
    var type: String
    var id: String { key }
    var thumbnail: String { "https://i.ytimg.com/vi/\(key)/hqdefault.jpg" }
    var url: String { "https://www.youtube.com/watch?v=\(key)" }
}

/// A review posted on TMDB, credited to its author.
struct TmdbReview: Hashable {
    var author: String
    var text: String
    var url: String?
    var rating: Double?
}

/// Beyond the Frame's share of TMDB (one request): pictures, companies, money (films only), keywords, making-of clips,
/// reviews, the composer from the full credits, and what Before You Watch and the timeline need (crew, release dates,
/// age rating, original language, collection id).
struct TmdbFrame: Hashable {
    var tmdbId: Int = 0
    var backdrops: [String] = []
    var posters: [String] = []
    var companies: [TmdbCompany] = []
    var budget: Int64? = nil
    var revenue: Int64? = nil
    var keywords: [TmdbKeyword] = []
    var makingOf: [TmdbMakingOf] = []
    var reviews: [TmdbReview] = []
    var year: Int? = nil
    /// Who wrote the music, from the full credits whatever TMDB calls the job ("Original Music Composer", "Music" …).
    var composers: [Person] = []
    /// Creators and key crew (Tmdb.parseCrew), for the people row.
    var crew: [Person] = []
    var directors: [Person] = []
    var releases: [TmdbRelease] = []
    var rating: ContentRating? = nil
    /// ISO 639-1 ("ko").
    var originalLanguage: String? = nil
    var collectionId: Int? = nil
}

/// Per-session memory of what Beyond the Frame and Before You Watch asked TMDB (not kept on disk).
private final class FrameTmdbMemo {
    static let shared = FrameTmdbMemo()
    private let lock = NSLock()
    private var frames: [String: TmdbFrame] = [:]
    private var signatures: [String: DirectorSignature] = [:]
    private var collections: [Int: TitleCollection] = [:]
    func frame(_ k: String) -> TmdbFrame? { lock.lock(); defer { lock.unlock() }; return frames[k] }
    func setFrame(_ k: String, _ v: TmdbFrame) { lock.lock(); if frames.count > 200 { frames.removeAll() }; frames[k] = v; lock.unlock() }
    func signature(_ k: String) -> DirectorSignature? { lock.lock(); defer { lock.unlock() }; return signatures[k] }
    func setSignature(_ k: String, _ v: DirectorSignature) { lock.lock(); if signatures.count > 200 { signatures.removeAll() }; signatures[k] = v; lock.unlock() }
    func collection(_ k: Int) -> TitleCollection? { lock.lock(); defer { lock.unlock() }; return collections[k] }
    func setCollection(_ k: Int, _ v: TitleCollection) { lock.lock(); if collections.count > 200 { collections.removeAll() }; collections[k] = v; lock.unlock() }
}

extension Tmdb {
    static let composerJobs = ["Original Music Composer", "Composer", "Music", "Music Director"]

    /// Beyond the Frame: one request for a title's pictures, companies, money, keywords, making-of clips, reviews and
    /// credits. Kept for the session, so the title page's card and the page share it.
    func frame(type: TitleType, tmdbId: Int) async throws -> TmdbFrame {
        let key = "\(type.rawValue):\(tmdbId)"
        if let hit = FrameTmdbMemo.shared.frame(key) { return hit }
        let more = type == .movie ? "images,keywords,videos,reviews,credits,release_dates" : "images,keywords,videos,reviews,credits,content_ratings"
        let root = try await query("\(type == .movie ? "movie" : "tv")/\(tmdbId)",
                                   ["append_to_response": more, "include_image_language": "en,null", "include_video_language": "en,null"])
        var f = Tmdb.parseFrame(root, type)
        f.tmdbId = tmdbId
        FrameTmdbMemo.shared.setFrame(key, f)
        return f
    }

    /// The same by IMDb id; nil when TMDB doesn't know the title.
    func frame(imdb: String, type: TitleType) async throws -> TmdbFrame? {
        guard let id = try await tmdbId(imdb: imdb, type: type) else { return nil }
        return try await frame(type: type, tmdbId: id)
    }

    /// A collection, kept for the session.
    func frameCollection(_ id: Int) async throws -> TitleCollection {
        if let hit = FrameTmdbMemo.shared.collection(id) { return hit }
        let c = try await collection(id)
        FrameTmdbMemo.shared.setCollection(id, c)
        return c
    }

    /// Films only: each country's release dates (premieres with their festival note, cinemas, digital …).
    static func parseReleases(_ root: JSONObject) -> [TmdbRelease] {
        (root.obj("release_dates") ?? [:]).objs("results").flatMap { c -> [TmdbRelease] in
            guard let country = c.str("iso_3166_1") else { return [] }
            return c.objs("release_dates").compactMap { o -> TmdbRelease? in
                guard let raw = o.str("release_date"), raw.count >= 10 else { return nil }
                let date = String(raw.prefix(10))
                guard FrameParsing.matches(date, #"\d{4}-\d{2}-\d{2}"#) else { return nil }
                let note = o.str("note")?.trimmingCharacters(in: .whitespaces)
                return TmdbRelease(country: country, type: o.int("type") ?? 0, date: date, note: (note?.isEmpty ?? true) ? nil : note)
            }
        }
    }

    /// TMDB's answer for `frame` → its parts (pure, tested).
    static func parseFrame(_ root: JSONObject, _ type: TitleType = .movie) -> TmdbFrame {
        func s(_ o: JSONObject, _ k: String) -> String? {
            guard let v = o.str(k)?.trimmingCharacters(in: .whitespaces), !v.isEmpty, v != "null" else { return nil }
            return v
        }
        let images = root.obj("images") ?? [:]
        // Pictures without text first (language null), then the best rated; a handful is plenty for a page.
        let backdropRows = images.objs("backdrops").enumerated().sorted { a, b in
            let ta = s(a.element, "iso_639_1") != nil, tb = s(b.element, "iso_639_1") != nil
            if ta != tb { return !ta }
            let va = a.element.double("vote_average") ?? 0, vb = b.element.double("vote_average") ?? 0
            return va != vb ? va > vb : a.offset < b.offset
        }.map(\.element)
        var seen = Set<String>()
        let backdrops = backdropRows.compactMap { image(s($0, "file_path"), "w1280") }.filter { seen.insert($0).inserted }.prefix(8).map { $0 }
        let posterRows = images.objs("posters").enumerated().sorted { a, b in
            let va = a.element.double("vote_average") ?? 0, vb = b.element.double("vote_average") ?? 0
            return va != vb ? va > vb : a.offset < b.offset
        }.map(\.element)
        let posters = posterRows.compactMap { image(s($0, "file_path"), "w500") }.filter { seen.insert($0).inserted }.prefix(4).map { $0 }
        let companies = root.objs("production_companies").compactMap { c -> TmdbCompany? in
            guard let id = c.int("id"), let n = s(c, "name") else { return nil }
            return TmdbCompany(id: id, name: n, logo: image(s(c, "logo_path"), "w300"))
        }
        let making = (root.obj("videos") ?? [:]).objs("results").compactMap { v -> TmdbMakingOf? in
            guard s(v, "site") == "YouTube", let t = s(v, "type"), t == "Featurette" || t == "Behind the Scenes", let k = s(v, "key") else { return nil }
            return TmdbMakingOf(key: k, name: s(v, "name") ?? "Featurette", type: t)
        }.prefix(6).map { $0 }
        let reviews = (root.obj("reviews") ?? [:]).objs("results").compactMap { r -> TmdbReview? in
            guard let raw = s(r, "content"), let author = s(r, "author") else { return nil }
            let text = FrameParsing.replace(raw, #"\s+"#, with: " ")
            guard text.count >= 80 else { return nil }
            return TmdbReview(author: author, text: text, url: s(r, "url"), rating: r.obj("author_details")?.double("rating"))
        }
        func money(_ k: String) -> Int64? { root.int64(k).flatMap { $0 > 0 ? $0 : nil } }
        var seenComposer = Set<Int>()
        let crewRows = (root.obj("credits") ?? [:]).objs("crew")
        let composers = crewRows.filter { composerJobs.contains(s($0, "job") ?? "") }
            .enumerated().sorted { a, b in
                let ia = composerJobs.firstIndex(of: s(a.element, "job") ?? "") ?? 99, ib = composerJobs.firstIndex(of: s(b.element, "job") ?? "") ?? 99
                return ia != ib ? ia < ib : a.offset < b.offset
            }
            .compactMap { c -> Person? in
                guard let id = c.element.int("id"), let n = s(c.element, "name") else { return nil }
                return Person(id: id, name: n, role: "Music", photo: image(s(c.element, "profile_path"), "w185"))
            }
            .filter { seenComposer.insert($0.id).inserted }
        let directors = parseCredits(root, type).directors
        let date = s(root, "release_date") ?? s(root, "first_air_date")
        return TmdbFrame(
            tmdbId: root.int("id") ?? 0, backdrops: backdrops, posters: posters, companies: companies,
            budget: money("budget"), revenue: money("revenue"), keywords: DejaVu.parseKeywords(root), makingOf: making, reviews: reviews,
            year: date.flatMap { Int($0.prefix(4)) }, composers: composers, crew: parseCrew(root), directors: directors,
            releases: parseReleases(root), rating: contentRating(root),
            originalLanguage: s(root, "original_language"), collectionId: root.obj("belongs_to_collection")?.int("id")
        )
    }

    /// A director's signature. `full` also reads up to eight of their best-known films (credits and keywords in one
    /// request each) for collaborators and keywords; without it, one request (their credits) gives films, years,
    /// genres and the average score. Kept for the session.
    func directorSignature(personId: Int, name: String, full: Bool) async throws -> DirectorSignature {
        let key = "\(personId):\(full)"
        if let hit = FrameTmdbMemo.shared.signature(key) { return hit }
        let credits = try await query("person/\(personId)/combined_credits", [:])
        let today = PersonFacts.todayIso()
        var details: [JSONObject] = []
        if full {
            let ids = DirectorSignature.directedFilms(credits, today: today)
                .sorted { ($0.double("popularity") ?? 0) > ($1.double("popularity") ?? 0) }
                .prefix(8).compactMap { $0.int("id") }
            details = await withTaskGroup(of: (Int, JSONObject?).self) { g -> [JSONObject] in
                for (i, id) in ids.enumerated() {
                    g.addTask { (i, try? await self.query("movie/\(id)", ["append_to_response": "credits,keywords"])) }
                }
                var got: [(Int, JSONObject)] = []
                for await (i, o) in g { if let o { got.append((i, o)) } }
                return got.sorted { $0.0 < $1.0 }.map(\.1)
            }
        }
        let sig = DirectorSignature.build(personId: personId, name: name, credits: credits, details: details, today: today)
        FrameTmdbMemo.shared.setSignature(key, sig)
        return sig
    }
}

extension PersonFacts {
    /// Today as "yyyy-MM-dd" (the phone's calendar day).
    static func todayIso(_ now: Date = Date()) -> String {
        let c = Calendar(identifier: .gregorian).dateComponents([.year, .month, .day], from: now)
        return String(format: "%04d-%02d-%02d", c.year ?? 1970, c.month ?? 1, c.day ?? 1)
    }
}
