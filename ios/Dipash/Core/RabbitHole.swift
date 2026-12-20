import Foundation

/*
 * The Rabbit Hole (Cinema Journal phase 2, part of the Universe Navigator): a chain of real connections,
 * film → person → film → subject → film. Every link is something TMDB or Wikidata records (a credit, a collection,
 * a keyword, a main subject or story setting), and says why. Android: core/data/metadata/RabbitHole.kt.
 */

/// One place in the chain: a film, a person, a subject or setting, a collection or a TMDB keyword.
enum RabbitNode: Hashable {
    case film(Title)
    /// A TMDB person; `job` is the credit that made them a door ("Director", "Novel" …).
    case person(id: Int, name: String, photo: String?, job: String)
    case topic(FrameTopic)
    case collection(TitleCollection)
    case tag(TmdbKeyword)

    /// Identity in the chain (a film by its TMDB id when known, else its own id).
    var key: String {
        switch self {
        case .film(let t): return "film:" + (Tmdb.parseTitleId(t.id).map { "tmdb\($0.1)" } ?? t.id)
        case .person(let id, _, _, _): return "person:\(id)"
        case .topic(let t): return "topic:\(t.qid):\(t.setting)"
        case .collection(let c): return "collection:\(c.id)"
        case .tag(let k): return "keyword:\(k.id)"
        }
    }

    var label: String {
        switch self {
        case .film(let t): return t.name
        case .person(_, let name, _, _): return name
        case .topic(let t): return t.label
        case .collection(let c): return c.name
        case .tag(let k): return k.name
        }
    }
}

/// A way onward from the current step, and the real reason it's connected.
struct RabbitDoor: Hashable {
    var node: RabbitNode
    var why: String
}

/// One step of the chain: where you are, and why you came here (nil for the first film).
struct RabbitStep: Hashable {
    var node: RabbitNode
    var why: String?
}

/// The doors out of each kind of step (pure, tested).
enum RabbitDoors {
    /// TMDB keywords too common to say anything about a film.
    static let common: Set<String> = [
        "based on novel or book", "woman director", "duringcreditsstinger", "aftercreditsstinger", "sequel", "remake",
        "based on comic", "biography", "independent film", "anime", "short film", "live action remake", "based on true story",
    ]

    /// Jobs that make someone a door, in the order the doors are listed.
    static let jobs: [(job: String, verb: String)] = [
        ("Director", "directed"), ("Original Music Composer", "scored"), ("Composer", "scored"), ("Music", "scored"),
        ("Director of Photography", "shot"), ("Screenplay", "wrote"), ("Writer", "wrote"), ("Novel", "wrote the book behind"),
    ]

    /// A crew entry's jobs: one job, or several joined with ", " or " · ".
    static func jobsOf(_ role: String?) -> [String] {
        guard let r = role else { return [] }
        return r.components(separatedBy: " · ").flatMap { $0.components(separatedBy: ", ") }
    }

    /// Doors out of a film: its makers, the author of its source, its subject and setting, collection, rarer keywords.
    static func fromFilm(_ name: String, crew: [Person], collection: TitleCollection?, frame: FrameArticle?, keywords: [TmdbKeyword]) -> [RabbitDoor] {
        var out: [RabbitDoor] = []
        for (job, verb) in jobs {
            for p in crew where jobsOf(p.role).contains(job) {
                out.append(RabbitDoor(node: .person(id: p.id, name: p.name, photo: p.photo, job: job), why: "\(p.name) \(verb) \(name)"))
            }
        }
        if let w = frame?.facts.basedOn.first {
            for a in w.authors {
                guard let id = a.tmdbId else { continue }
                out.append(RabbitDoor(node: .person(id: id, name: a.name, photo: a.image, job: "Novel"), why: "\(a.name) wrote \(w.name), which \(name) is based on"))
            }
        }
        for t in frame?.facts.topics ?? [] {
            out.append(RabbitDoor(node: .topic(t), why: t.setting ? "\(name) is set in \(t.label)" : "\(name) is about \(t.label)"))
        }
        if let c = collection, c.parts.count > 1 {
            out.append(RabbitDoor(node: .collection(c), why: "\(name) is part of \(c.name)"))
        }
        for k in keywords.filter({ !common.contains($0.name.lowercased()) }).prefix(3) {
            out.append(RabbitDoor(node: .tag(k), why: "\(name) is tagged “\(k.name)” on TMDB"))
        }
        return distinct(out)
    }

    /// Doors out of a person: their best-known other work (films first), each saying what they did.
    static func fromPerson(name: String, works: [PersonWork], visited: Set<String>) -> [RabbitDoor] {
        let sorted = works.filter { $0.votes >= 20 }.enumerated().sorted { a, b in
            let fa = a.element.type == .movie, fb = b.element.type == .movie
            if fa != fb { return fa }
            if a.element.popularity != b.element.popularity { return a.element.popularity > b.element.popularity }
            return a.offset < b.offset
        }.map(\.element)
        let doors = sorted.map { RabbitDoor(node: .film($0.title), why: personWhy(name, $0.role)) }.filter { !visited.contains($0.node.key) }
        return Array(distinct(doors).prefix(8))
    }

    /// What the person did on that film. With several roles, the first one TMDB lists says it.
    static func personWhy(_ name: String, _ role: String?) -> String {
        guard let full = role, !full.isEmpty else { return "Also with \(name)" }
        let r = full.components(separatedBy: " · ").first ?? full
        switch r {
        case "Director": return "Also directed by \(name)"
        case "Original Music Composer", "Composer", "Music": return "Also scored by \(name)"
        case "Director of Photography": return "Also shot by \(name)"
        case "Screenplay", "Writer", "Novel", "Author": return "Also written by \(name)"
        case "Producer", "Editor", "Executive Producer": return "\(name) was its \(r.lowercased())"
        default: return "\(name) plays \(r)"
        }
    }

    static func fromTopic(_ t: FrameTopic, films: [Title], visited: Set<String>) -> [RabbitDoor] {
        let doors = films.map { RabbitDoor(node: .film($0), why: t.setting ? "Also set in \(t.label)" : "Also about \(t.label)") }
        return Array(doors.filter { !visited.contains($0.node.key) }.prefix(10))
    }

    static func fromCollection(_ c: TitleCollection, visited: Set<String>) -> [RabbitDoor] {
        c.parts.enumerated().map { i, p in RabbitDoor(node: .film(p), why: "Part \(i + 1) of \(c.name)") }.filter { !visited.contains($0.node.key) }
    }

    static func fromTag(_ k: TmdbKeyword, films: [Title], visited: Set<String>) -> [RabbitDoor] {
        let doors = films.map { RabbitDoor(node: .film($0), why: "Also tagged “\(k.name)” on TMDB") }
        return Array(doors.filter { !visited.contains($0.node.key) }.prefix(10))
    }

    /// The first door for each node.
    static func distinct(_ doors: [RabbitDoor]) -> [RabbitDoor] {
        var seen = Set<String>()
        return doors.filter { seen.insert($0.node.key).inserted }
    }

    /// The line under a node's name.
    static func line(_ n: RabbitNode) -> String? {
        switch n {
        case .film(let t): return [t.year.map { String($0.prefix(4)) }, t.type == .series ? "Series" : "Film"].compactMap { $0 }.joined(separator: " · ")
        case .person(_, _, _, let job):
            switch job {
            case "Director": return "Director"
            case "Director of Photography": return "Cinematographer"
            case "Novel": return "Author"
            case "Screenplay", "Writer": return "Writer"
            default: return "Composer"
            }
        case .topic(let t): return t.setting ? "A place stories are set · Wikidata" : "A subject · Wikidata"
        case .collection(let c): return "\(c.parts.count) films · TMDB collection"
        case .tag: return "A TMDB keyword"
        }
    }

    /// Page wording (as Android).
    static let lookupFailed = "Couldn't look up the next connections. Check your connection."
    static let endOfLine = "No recorded connections lead on from here. Step back up the chain and take another door."
    static let noTmdb = "Add your TMDB key (Settings → Metadata) to follow people and keywords. Without it, only Wikidata's subjects and settings lead on."
    static let credit = "Connections from TMDB (credits, collections, keywords) and Wikidata (main subjects, story settings, source works). This product uses the TMDB API but is not endorsed or certified by TMDB."
}

// ---------- Wikidata: other films about a subject or set in a place ----------

/// Per-session memory of the films asked for each subject or setting (not kept on disk).
private final class RabbitWikidataMemo: @unchecked Sendable {
    static let shared = RabbitWikidataMemo()
    private let lock = NSLock()
    private var films: [String: [Title]] = [:]
    func get(_ k: String) -> [Title]? { lock.lock(); defer { lock.unlock() }; return films[k] }
    func put(_ k: String, _ v: [Title]) { lock.lock(); if films.count > 200 { films.removeAll() }; films[k] = v; lock.unlock() }
}

enum WikidataAbout {
    /// Films (Q11424) with this main subject (P921) or story setting (P840) and an IMDb id; nil for a bad id.
    static func filmsAboutQuery(qid: String, setting: Bool) -> String? {
        guard FrameParsing.matches(qid, #"Q\d+"#) else { return nil }
        let prop = setting ? "P840" : "P921"
        return "SELECT ?film ?filmLabel ?imdb (MIN(?d) AS ?date) WHERE { ?film wdt:\(prop) wd:\(qid) ; wdt:P31 wd:Q11424 ; wdt:P345 ?imdb . " +
            "OPTIONAL { ?film wdt:P577 ?d } SERVICE wikibase:label { bd:serviceParam wikibase:language \"en\". } } GROUP BY ?film ?filmLabel ?imdb LIMIT 24"
    }

    /// The films query's answer → titles (IMDb ids, artwork from Cinemeta's image host), oldest first. Nil when the
    /// body isn't SPARQL JSON.
    static func parseFilmsAbout(_ body: String) -> [Title]? {
        guard let d = body.data(using: .utf8), let root = (try? JSONSerialization.jsonObject(with: d)) as? JSONObject,
              let results = root.obj("results"), results["bindings"] is [Any] else { return nil }
        var seen = Set<String>()
        let films = WikidataQuery.rows(root).compactMap { r -> Title? in
            guard let imdb = r["imdb"], FrameParsing.matches(imdb, #"tt\d{5,}"#),
                  let name = r["filmLabel"]?.trimmingCharacters(in: .whitespacesAndNewlines), !name.isEmpty,
                  !FrameParsing.matches(name, #"Q\d+"#), seen.insert(imdb).inserted else { return nil }
            var date = r["date"] ?? ""
            if date.hasPrefix("+") { date.removeFirst() }
            let year = date.isEmpty ? nil : String(date.prefix(4))
            return Title(id: imdb, type: .movie, name: name, poster: "https://images.metahub.space/poster/medium/\(imdb)/img",
                         background: "https://images.metahub.space/background/medium/\(imdb)/img", year: year)
        }
        return films.enumerated().sorted { a, b in
            let ya = a.element.year ?? "9999", yb = b.element.year ?? "9999"
            return ya != yb ? ya < yb : a.offset < b.offset
        }.map(\.element)
    }

    /// One Wikidata query per subject or setting, kept for the session.
    static func filmsAbout(qid: String, setting: Bool) async throws -> [Title] {
        let key = "\(qid):\(setting)"
        if let hit = RabbitWikidataMemo.shared.get(key) { return hit }
        guard let q = filmsAboutQuery(qid: qid, setting: setting), let url = WikidataQuery.url(q) else { return [] }
        let r: HTTP.Response
        do {
            r = try await HTTP.send(url, headers: ["Accept": "application/sparql-results+json"], timeout: 30)
        } catch {
            throw DipashError.message("Couldn't reach Wikidata. Check your connection.")
        }
        if r.code == 429 { throw DipashError.message("Wikidata is busy. Try again in a moment.") }
        guard (200...299).contains(r.code) else { throw DipashError.message("Wikidata error (\(r.code))") }
        guard let list = parseFilmsAbout(String(decoding: r.data, as: UTF8.self)) else {
            throw DipashError.message("Wikidata gave an answer Dipash can't read.")
        }
        RabbitWikidataMemo.shared.put(key, list)
        return list
    }
}

// ---------- Looking up a step's doors (only when tapped) ----------

/// Finds the doors out of a step. Only ids go out: TMDB ids, IMDb ids and Wikidata ids.
/// A film costs one TMDB request (plus its collection, kept for the session) and Beyond the Frame (cached);
/// a person costs their credits (cached 14 days); a subject or setting one Wikidata query (kept for the session);
/// a keyword one TMDB request (kept for the session).
final class RabbitLookup {
    /// Nil without a TMDB key: only Wikidata's subjects and settings lead anywhere.
    let tmdb: Tmdb?
    let works: PersonWorksStore?
    private let frame: (String) async throws -> FrameArticle?
    private let filmsAbout: (FrameTopic) async throws -> [Title]

    init(tmdb: Tmdb?, works: PersonWorksStore?,
         frame: @escaping (String) async throws -> FrameArticle? = { try await FrameStore.load($0) },
         filmsAbout: @escaping (FrameTopic) async throws -> [Title] = { try await WikidataAbout.filmsAbout(qid: $0.qid, setting: $0.setting) }) {
        self.tmdb = tmdb
        self.works = works
        self.frame = frame
        self.filmsAbout = filmsAbout
    }

    var hasTmdb: Bool { tmdb != nil }

    func doors(of node: RabbitNode, visited: Set<String>) async throws -> [RabbitDoor] {
        switch node {
        case .film(let t):
            return await filmDoors(t).filter { !visited.contains($0.node.key) }
        case .person(let id, let name, _, _):
            return RabbitDoors.fromPerson(name: name, works: try await personWorks(id), visited: visited)
        case .topic(let topic):
            return RabbitDoors.fromTopic(topic, films: try await filmsAbout(topic), visited: visited)
        case .collection(let c):
            return RabbitDoors.fromCollection(c, visited: visited)
        case .tag(let k):
            guard let api = tmdb else { return [] }
            return RabbitDoors.fromTag(k, films: try await api.rabbitKeywordFilms(k.id), visited: visited)
        }
    }

    /// TMDB and Beyond the Frame failures leave their doors out (as Android), so a film always shows what it can.
    private func filmDoors(_ t: Title) async -> [RabbitDoor] {
        var tmdbId = Tmdb.parseTitleId(t.id)?.1
        if tmdbId == nil, t.isImdb, let api = tmdb { tmdbId = (try? await api.tmdbId(imdb: t.id, type: t.type)) ?? nil }
        var facts: RabbitFilmFacts?
        if let api = tmdb, let id = tmdbId { facts = try? await api.rabbitFilm(type: t.type, tmdbId: id) }
        var collection: TitleCollection?
        if let api = tmdb, let cid = facts?.collectionId { collection = try? await api.frameCollection(cid) }
        let imdb = t.isImdb ? t.id : facts?.imdb
        var article: FrameArticle?
        if t.type == .movie, let im = imdb { article = (try? await frame(im)) ?? nil }
        return RabbitDoors.fromFilm(t.name, crew: facts?.crew ?? [], collection: collection, frame: article, keywords: facts?.keywords ?? [])
    }

    private func personWorks(_ id: Int) async throws -> [PersonWork] {
        guard let api = tmdb else { return [] }
        if let hit = works?.cached(id) { return hit }
        let list = Connections.parseWorks(try await api.query("person/\(id)/combined_credits", [:]))
        works?.store(id, list)
        return list
    }
}
