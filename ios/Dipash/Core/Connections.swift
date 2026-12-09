import Foundation

/// One title in a person's TMDB combined_credits, kept small so it can be cached on disk (Connections).
struct PersonWork: Codable, Hashable {
    var type: TitleType
    var tmdbId: Int
    var name: String
    var poster: String?
    var year: String?
    var popularity: Double
    var votes: Int
    /// Character(s) or job(s), joined with " · ".
    var role: String?

    var key: String { "\(type.rawValue):\(tmdbId)" }
    /// Opens through `TitleLink` / the TV title page ("tmdb:movie:603").
    var title: Title {
        Title(id: Tmdb.tmdbTitleId(type, tmdbId), type: type, name: name, poster: poster, year: year)
    }
}

/// A title where at least two of this title's people worked together.
struct TogetherItem: Hashable {
    var work: PersonWork
    /// The people, in the order they were picked (director first).
    var people: [Person]
    /// "Christopher Nolan · Michael Caine"
    var line: String { people.map(\.name).joined(separator: " · ") }
}

/// A finished title from the local history, for "From your history".
struct FinishedRef: Hashable {
    var name: String
    var type: TitleType
    var year: String?
    /// Known once its keywords were fetched (KeywordStore); otherwise matched by name, type and year.
    var tmdbId: Int?
}

/// A person who is in both titles, with their part in each.
struct SharedPerson: Hashable {
    var person: Person
    var roleA: String?
    var roleB: String?
}

/// A person from A and a person from B who were both in a third title.
struct OneStepLink: Hashable {
    var a: Person
    var b: Person
    var via: PersonWork
}

/// The answer to "How are these two connected?".
struct ConnectionAnswer: Hashable {
    var shared: [SharedPerson] = []
    var links: [OneStepLink] = []
}

/// Batch E Connections: pure functions over credits lists (tests in CoreTests/BatchETests.swift).
enum Connections {
    /// TMDB genres of talk shows and news: never a "together" title.
    static let talkGenres: Set<Int> = [10767, 10763]
    static let maxPeople = 8
    static let maxCards = 10
    static let maxHistoryLines = 5
    static let writerJobs: Set<String> = ["Screenplay", "Writer", "Novel"]

    /// The director (or creator), the top 6 cast, then a writer, the composer and the cinematographer; at most 8,
    /// one entry per person, TMDB people only.
    static func pickPeople(cast: [Person], crew: [Person]) -> [Person] {
        var out: [Person] = []
        var seen = Set<Int>()
        func add(_ p: Person?) {
            guard let p, p.id >= 0, out.count < maxPeople, seen.insert(p.id).inserted else { return }
            out.append(p)
        }
        add(crew.first { PeopleOrder.isDirector($0.role) } ?? crew.first { $0.role == "Creator" })
        cast.prefix(6).forEach { add($0) }
        add(crew.first { writerJobs.contains($0.role ?? "") })
        add(crew.first { $0.role == "Original Music Composer" })
        add(crew.first { $0.role == "Director of Photography" })
        return out
    }

    /// "Self", "Himself", "Herself (archive footage)", "Self - Host"…: appearances as themselves.
    static func isSelf(_ character: String?) -> Bool {
        guard let c = character?.trimmingCharacters(in: .whitespaces).lowercased(), !c.isEmpty else { return false }
        let first = c.prefix { $0.isLetter }
        return ["self", "himself", "herself", "themselves", "themself"].contains(String(first))
    }

    /// A person's combined_credits answer ("cast" and "crew"), without talk shows, news and "Self" credits; one
    /// entry per title with the roles joined.
    static func parseWorks(_ root: JSONObject) -> [PersonWork] {
        var order: [String] = []
        var byKey: [String: PersonWork] = [:]
        let entries = root.objs("cast").map { ($0, $0.str("character")) } + root.objs("crew").map { ($0, $0.str("job")) }
        for (c, role) in entries {
            guard let id = c.int("id"), let type = Tmdb.mediaType(c.str("media_type")),
                  let name = c.str("title") ?? c.str("name") else { continue }
            let genres = (c["genre_ids"] as? [Any] ?? []).compactMap { ($0 as? NSNumber)?.intValue ?? Int("\($0)") }
            if genres.contains(where: { talkGenres.contains($0) }) { continue }
            if c["character"] != nil, isSelf(c.str("character")) { continue }
            let date = c.str("release_date") ?? c.str("first_air_date")
            let w = PersonWork(type: type, tmdbId: id, name: name, poster: Tmdb.image(c.str("poster_path"), "w342"),
                               year: date.map { String($0.prefix(4)) }.flatMap { $0.isEmpty ? nil : $0 },
                               popularity: c.double("popularity") ?? 0, votes: c.int("vote_count") ?? 0,
                               role: role.flatMap { $0.isEmpty ? nil : $0 })
            if var have = byKey[w.key] {
                if let r = w.role, !(have.role ?? "").components(separatedBy: " · ").contains(r) {
                    have.role = [have.role, r].compactMap { $0 }.joined(separator: " · ")
                }
                byKey[w.key] = have
            } else {
                byKey[w.key] = w
                order.append(w.key)
            }
        }
        return order.compactMap { byKey[$0] }
    }

    /// Titles where at least two of `people` worked, this title left out. Most shared people first, then the most
    /// popular, then the most voted; at most 10.
    static func togetherIn(people: [Person], works: [Int: [PersonWork]], excludeKey: String, limit: Int = maxCards) -> [TogetherItem] {
        var order: [String] = []
        var found: [String: (PersonWork, [Person])] = [:]
        for p in people {
            guard let list = works[p.id] else { continue }
            var mine = Set<String>()
            for w in list where w.key != excludeKey && mine.insert(w.key).inserted {
                if var have = found[w.key] {
                    if !have.1.contains(where: { $0.id == p.id }) { have.1.append(p) }
                    found[w.key] = have
                } else {
                    found[w.key] = (w, [p])
                    order.append(w.key)
                }
            }
        }
        let items = order.compactMap { found[$0] }.filter { $0.1.count >= 2 }
        let sorted = items.sorted { a, b in
            if a.1.count != b.1.count { return a.1.count > b.1.count }
            if a.0.popularity != b.0.popularity { return a.0.popularity > b.0.popularity }
            return a.0.votes > b.0.votes
        }
        return sorted.prefix(limit).map { TogetherItem(work: $0.0, people: $0.1) }
    }

    static func norm(_ s: String) -> String {
        s.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil)
            .filter { $0.isLetter || $0.isNumber }
    }

    /// Whether a person's credit is this finished title: the same TMDB id, or the same name, type and year.
    static func matches(_ w: PersonWork, _ f: FinishedRef) -> Bool {
        guard w.type == f.type else { return false }
        if let id = f.tmdbId { return id == w.tmdbId }
        guard let y = f.year, let wy = w.year, y.prefix(4) == wy.prefix(4) else { return false }
        let a = norm(w.name), b = norm(f.name)
        return !a.isEmpty && a == b
    }

    /// "Cillian Murphy was also in Peaky Blinders, which you finished": people of this title in titles the user
    /// finished (this title left out). One line per person (naming up to two titles), at most 5.
    static func fromHistory(people: [Person], works: [Int: [PersonWork]], finished: [FinishedRef], excludeKey: String,
                            limit: Int = maxHistoryLines) -> [String] {
        var lines: [String] = []
        for p in people {
            guard lines.count < limit, let list = works[p.id] else { continue }
            var names: [String] = []
            for f in finished {
                guard names.count < 2, !names.contains(f.name) else { continue }
                if list.contains(where: { $0.key != excludeKey && matches($0, f) }) { names.append(f.name) }
            }
            guard !names.isEmpty else { continue }
            lines.append("\(p.name) was also in \(names.joined(separator: " and ")), which you finished")
        }
        return lines
    }

    /// People in both titles' credits (cast and crew), with their part in each; A's order.
    static func shared(a: [Person], b: [Person]) -> [SharedPerson] {
        func roles(_ list: [Person], _ id: Int) -> String? {
            var out: [String] = []
            for p in list where p.id == id {
                for r in (p.role ?? "").components(separatedBy: " · ") where !r.isEmpty && !out.contains(r) { out.append(r) }
            }
            return out.isEmpty ? nil : out.joined(separator: " · ")
        }
        let bIds = Set(b.map(\.id).filter { $0 >= 0 })
        var seen = Set<Int>()
        return a.filter { $0.id >= 0 && bIds.contains($0.id) && seen.insert($0.id).inserted }
            .map { SharedPerson(person: $0, roleA: roles(a, $0.id), roleB: roles(b, $0.id)) }
    }

    /// A person from A and a person from B (different people) who were both in a third title (neither A nor B).
    /// Most popular third titles first; one link per third title; at most `limit`.
    static func oneStep(aPeople: [Person], bPeople: [Person], works: [Int: [PersonWork]], excludeKeys: Set<String>, limit: Int = 5) -> [OneStepLink] {
        var best: [String: OneStepLink] = [:]
        for a in aPeople {
            guard let aw = works[a.id] else { continue }
            let aKeys = Dictionary(aw.map { ($0.key, $0) }, uniquingKeysWith: { x, _ in x })
            for b in bPeople where b.id != a.id {
                guard let bw = works[b.id] else { continue }
                for w in bw where !excludeKeys.contains(w.key) {
                    guard let shared = aKeys[w.key], best[w.key] == nil else { continue }
                    best[w.key] = OneStepLink(a: a, b: b, via: shared)
                }
            }
        }
        return best.values.sorted { x, y in
            if x.via.popularity != y.via.popularity { return x.via.popularity > y.via.popularity }
            if x.via.votes != y.via.votes { return x.via.votes > y.via.votes }
            return x.via.key < y.via.key
        }.prefix(limit).map { $0 }
    }

    /// "Michael Caine was in both"
    static func sharedLine(_ s: SharedPerson) -> String { "\(s.person.name) was in both" }

    /// "Alfred in Batman Begins · Miles in Inception"
    static func sharedRoles(_ s: SharedPerson, aName: String, bName: String) -> String? {
        let parts = [s.roleA.map { "\($0) in \(aName)" }, s.roleB.map { "\($0) in \(bName)" }].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    /// "Tom Hardy (Inception) and Charlize Theron (Mad Max: Fury Road) were both in The Italian Job"
    static func linkLine(_ l: OneStepLink, aName: String, bName: String) -> String {
        "\(l.a.name) (\(aName)) and \(l.b.name) (\(bName)) were both in \(l.via.name)"
    }

    static let noLink = "No direct link found between these two."
}

/// Each person's combined_credits, fetched only when asked, kept in memory and on disk (Caches) for 14 days.
final class PersonWorksStore {
    private let dir: URL
    private let lock = NSLock()
    private var memory: [Int: [PersonWork]] = [:]
    static let maxAge: TimeInterval = 14 * 86_400

    init(dir: URL) { self.dir = dir }

    private struct Saved: Codable { var at: Date; var works: [PersonWork] }

    private func file(_ id: Int) -> URL { dir.appendingPathComponent("person-\(id).json") }

    /// Memory or disk only; no network.
    func cached(_ id: Int, now: Date = Date()) -> [PersonWork]? {
        lock.lock()
        if let m = memory[id] { lock.unlock(); return m }
        lock.unlock()
        guard let d = try? Data(contentsOf: file(id)), let s = try? JSONDecoder().decode(Saved.self, from: d),
              now.timeIntervalSince(s.at) < PersonWorksStore.maxAge else { return nil }
        lock.lock(); memory[id] = s.works; lock.unlock()
        return s.works
    }

    func store(_ id: Int, _ works: [PersonWork], now: Date = Date()) {
        lock.lock(); memory[id] = works; lock.unlock()
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        if let d = try? JSONEncoder().encode(Saved(at: now, works: works)) { try? d.write(to: file(id), options: .atomic) }
    }

    /// Cached works for these people (no network).
    func cachedMap(_ people: [Person]) -> [Int: [PersonWork]] {
        var out: [Int: [PersonWork]] = [:]
        for p in people { if let w = cached(p.id) { out[p.id] = w } }
        return out
    }

    /// One TMDB request per person not cached yet, all in parallel. People whose request fails are left out.
    func works(_ people: [Person], tmdb: Tmdb) async -> [Int: [PersonWork]] {
        var out = cachedMap(people)
        let missing = people.map(\.id).filter { $0 >= 0 && out[$0] == nil }
        guard !missing.isEmpty else { return out }
        let fetched = await withTaskGroup(of: (Int, [PersonWork]?).self) { g -> [(Int, [PersonWork]?)] in
            for id in Set(missing) {
                g.addTask {
                    guard let root = try? await tmdb.query("person/\(id)/combined_credits", [:]) else { return (id, nil) }
                    return (id, Connections.parseWorks(root))
                }
            }
            var all: [(Int, [PersonWork]?)] = []
            for await r in g { all.append(r) }
            return all
        }
        for (id, w) in fetched { if let w { store(id, w); out[id] = w } }
        return out
    }
}

extension Tmdb {
    /// Cast and key crew of a title by TMDB id, in one request ("How are these two connected?").
    func titleCredits(type: TitleType, tmdbId: Int) async throws -> (cast: [Person], crew: [Person]) {
        let root = try await query("\(type == .movie ? "movie" : "tv")/\(tmdbId)", ["append_to_response": "credits"])
        return (Tmdb.parseCredits(root, type).cast, Tmdb.parseCrew(root))
    }
}
