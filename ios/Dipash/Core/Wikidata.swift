import Foundation

/// One line of "Behind the film": "Filmed in" and its values.
struct FilmFactLine: Codable, Hashable {
    var label: String
    var values: [String]
    /// "Filmed in: Wadi Rum, Budapest"
    var text: String { "\(label): \(values.joined(separator: ", "))" }
}

/// What Wikidata records about a title (Batch E Film Archaeologist).
struct FilmFacts: Codable, Hashable {
    var lines: [FilmFactLine] = []
    /// The English Wikipedia article, when there is one.
    var wikipedia: String?
    var isEmpty: Bool { lines.isEmpty && wikipedia == nil }
}

/// Wikidata's SPARQL service: queries, parsers and cache rules (pure), plus a small client. Free, no key; the
/// request carries only the IMDb or TMDB ids being looked up and a descriptive User-Agent.
enum WikidataQuery {
    static let endpoint = "https://query.wikidata.org/sparql"
    static let factsMaxAge: TimeInterval = 7 * 86_400
    static let photoMaxAge: TimeInterval = 30 * 86_400
    static let maxPhotoIds = 30
    static let maxValues = 5
    static let nothing = "Nothing recorded for this title yet."
    static let photoCredit = "Photo: Wikimedia Commons"

    /// The properties shown, in the order the lines appear.
    static let properties: [(id: String, label: String)] = [
        ("P144", "Based on"), ("P941", "Inspired by"), ("P915", "Filmed in"), ("P840", "Set in"),
        ("P921", "About"), ("P364", "Original language"),
    ]
    /// English first; then other languages a title's own name is likely to be recorded in ("mul" is Wikidata's
    /// default for names written the same in every language). Unlabelled items are dropped by the parser.
    static let languages = "en,mul,en-gb,fr,de,es,it,pt,nl,sv,da,no,fi,pl,cs,hu,ru,uk,tr,el,ar,he,fa,hi,ta,te,bn,ja,ko,zh,th,id"

    static func userAgent(version: String) -> String { "Dipash/\(version) (movie app)" }

    static func isImdbId(_ s: String) -> Bool {
        s.count > 2 && s.hasPrefix("tt") && s.dropFirst(2).allSatisfy { $0.isASCII && $0.isNumber }
    }

    /// The one query for a title by IMDb id (P345), or nil when the id isn't "tt" and digits.
    static func factsQuery(imdb: String) -> String? {
        guard isImdbId(imdb) else { return nil }
        var parts = properties.map { p -> String in
            if p.id == "P144" { return "{ ?film wdt:P144 ?val . BIND(\"P144\" AS ?prop) OPTIONAL { ?val wdt:P50 ?author . } }" }
            return "{ ?film wdt:\(p.id) ?val . BIND(\"\(p.id)\" AS ?prop) }"
        }
        parts.append("{ ?article schema:about ?film ; schema:isPartOf <https://en.wikipedia.org/> . BIND(\"wiki\" AS ?prop) }")
        return """
        SELECT ?prop ?val ?valLabel ?authorLabel ?article WHERE {
          ?film wdt:P345 "\(imdb)" .
          \(parts.joined(separator: "\n  UNION "))
          SERVICE wikibase:label { bd:serviceParam wikibase:language "\(languages)" . }
        }
        LIMIT 300
        """
    }

    /// Photos (P18) of people by TMDB person id (P4985, as strings). Numeric ids only, each once, at most 30.
    static func photoQuery(ids: [Int]) -> String? {
        var seen = Set<Int>()
        let list = ids.filter { $0 > 0 && seen.insert($0).inserted }.prefix(maxPhotoIds)
        guard !list.isEmpty else { return nil }
        return "SELECT ?tmdb ?img WHERE { VALUES ?tmdb { \(list.map { "\"\($0)\"" }.joined(separator: " ")) } ?p wdt:P4985 ?tmdb ; wdt:P18 ?img . }"
    }

    /// GET address: the query in the URL, every reserved character escaped.
    static func url(_ query: String) -> URL? {
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        guard let q = query.addingPercentEncoding(withAllowedCharacters: allowed) else { return nil }
        return URL(string: "\(endpoint)?query=\(q)&format=json")
    }

    static func headers(version: String) -> [String: String] {
        ["Accept": "application/sparql-results+json", "User-Agent": userAgent(version: version)]
    }

    /// The rows of a SPARQL JSON answer: variable → value.
    static func rows(_ root: JSONObject) -> [[String: String]] {
        (root.obj("results") ?? [:]).objs("bindings").map { b in
            var row: [String: String] = [:]
            for (k, v) in b { if let o = v as? JSONObject, let s = o.str("value") { row[k] = s } }
            return row
        }
    }

    /// "http://www.wikidata.org/entity/Q42" → "Q42".
    static func entityId(_ uri: String?) -> String? {
        guard let u = uri, let last = u.split(separator: "/").last, last.hasPrefix("Q") else { return nil }
        return String(last)
    }

    /// A label the label service made up from the id ("Q12345") is no label.
    static func realLabel(_ s: String?) -> String? {
        guard let t = s?.trimmingCharacters(in: .whitespacesAndNewlines), !t.isEmpty else { return nil }
        if t.hasPrefix("Q"), t.count > 1, t.dropFirst().allSatisfy({ $0.isASCII && $0.isNumber }) { return nil }
        return t
    }

    /// Lines in the fixed order, values deduped in the order Wikidata gave them, at most 5 each; "Based on" adds
    /// the work's author(s) ("Dune by Frank Herbert"). Only lines with data.
    static func parseFacts(_ root: JSONObject) -> FilmFacts {
        var values: [String: [String]] = [:]       // prop → value ids in order
        var labels: [String: String] = [:]
        var authors: [String: [String]] = [:]
        var wiki: String?
        for r in rows(root) {
            guard let prop = r["prop"] else { continue }
            if prop == "wiki" {
                if wiki == nil, let a = r["article"], a.hasPrefix("https://en.wikipedia.org/wiki/") { wiki = a }
                continue
            }
            guard properties.contains(where: { $0.id == prop }) else { continue }
            let vid = entityId(r["val"]) ?? r["val"] ?? ""
            guard !vid.isEmpty, let label = realLabel(r["valLabel"]) else { continue }
            if !(values[prop] ?? []).contains(vid) { values[prop, default: []].append(vid) }
            if labels[vid] == nil { labels[vid] = label }
            if prop == "P144", let a = realLabel(r["authorLabel"]), !(authors[vid] ?? []).contains(a) { authors[vid, default: []].append(a) }
        }
        var lines: [FilmFactLine] = []
        for p in properties {
            let shown = (values[p.id] ?? []).compactMap { v -> String? in
                guard let l = labels[v] else { return nil }
                if p.id == "P144", let a = authors[v], !a.isEmpty { return "\(l) by \(a.prefix(2).joined(separator: " and "))" }
                return l
            }
            var seen = Set<String>()
            let unique = shown.filter { seen.insert($0).inserted }.prefix(maxValues)
            if !unique.isEmpty { lines.append(FilmFactLine(label: p.label, values: Array(unique))) }
        }
        return FilmFacts(lines: lines, wikipedia: wiki)
    }

    /// "http://commons.wikimedia.org/wiki/Special:FilePath/A%20b.jpg" → the file served 300 px wide.
    static func commonsThumb(_ value: String) -> String? {
        var name = value
        if let r = value.range(of: "Special:FilePath/") { name = String(value[r.upperBound...]) }
        else if let r = value.range(of: "/File:") { name = String(value[r.upperBound...]) }
        else if value.contains("/") { return nil }
        name = (name.removingPercentEncoding ?? name).trimmingCharacters(in: .whitespaces)
        guard !name.isEmpty else { return nil }
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        guard let enc = name.addingPercentEncoding(withAllowedCharacters: allowed) else { return nil }
        return "https://commons.wikimedia.org/wiki/Special:FilePath/\(enc)?width=300"
    }

    /// TMDB person id → photo address; the first photo for each person.
    static func parsePhotos(_ root: JSONObject) -> [Int: String] {
        var out: [Int: String] = [:]
        for r in rows(root) {
            guard let s = r["tmdb"], let id = Int(s), id > 0, out[id] == nil, let img = r["img"], let u = commonsThumb(img) else { continue }
            out[id] = u
        }
        return out
    }

    /// The cache key of a person's photo lookup.
    static func photoKey(_ id: Int) -> String { "tmdb-person:\(id)" }
    /// The cache key of a title's facts.
    static func factsKey(_ imdb: String) -> String { "imdb:\(imdb)" }

    /// The people still to ask about: TMDB ids (positive) without a photo whose cached answer (photo or "none") is
    /// missing or older than 30 days. At most 30, each once.
    static func photoIdsToAsk(_ ids: [Int], cache: [String: TimedValue<String>], now: Date) -> [Int] {
        var seen = Set<Int>()
        return ids.filter { id in
            guard id > 0, seen.insert(id).inserted else { return false }
            guard let c = cache[photoKey(id)] else { return true }
            return now.timeIntervalSince(c.at) >= photoMaxAge
        }.prefix(maxPhotoIds).map { $0 }
    }
}

/// A cached answer with the time it came; `value` nil means "none".
struct TimedValue<V: Codable & Hashable>: Codable, Hashable {
    var at: Date
    var value: V?
}

/// A dictionary of timed answers kept in one JSON file.
final class TimedFile<V: Codable & Hashable> {
    private let file: URL
    private let lock = NSLock()
    private var map: [String: TimedValue<V>]?

    init(file: URL) { self.file = file }

    private func loaded() -> [String: TimedValue<V>] {
        if let m = map { return m }
        let m = (try? Data(contentsOf: file)).flatMap { try? JSONDecoder().decode([String: TimedValue<V>].self, from: $0) } ?? [:]
        map = m
        return m
    }

    var all: [String: TimedValue<V>] { lock.lock(); defer { lock.unlock() }; return loaded() }

    func get(_ key: String, maxAge: TimeInterval, now: Date = Date()) -> TimedValue<V>? {
        lock.lock(); defer { lock.unlock() }
        guard let v = loaded()[key], now.timeIntervalSince(v.at) < maxAge else { return nil }
        return v
    }

    func set(_ values: [String: V?], now: Date = Date()) {
        lock.lock()
        var m = loaded()
        for (k, v) in values { m[k] = TimedValue(at: now, value: v) }
        // Keep the file small: drop the oldest beyond 3,000 entries.
        if m.count > 3000 { for k in m.sorted(by: { $0.value.at < $1.value.at }).prefix(m.count - 3000).map(\.key) { m.removeValue(forKey: k) } }
        map = m
        lock.unlock()
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let d = try? JSONEncoder().encode(m) { try? d.write(to: file, options: .atomic) }
    }
}

/// Wikidata requests with the caches above (Caches folder).
final class Wikidata {
    private let version: String
    private let facts: TimedFile<FilmFacts>
    private let photos: TimedFile<String>

    init(dir: URL, version: String) {
        self.version = version
        facts = TimedFile(file: dir.appendingPathComponent("wikidata-facts.json"))
        photos = TimedFile(file: dir.appendingPathComponent("wikidata-photos.json"))
    }

    private func get(_ query: String) async throws -> JSONObject {
        guard let url = WikidataQuery.url(query) else { throw DipashError.message("Bad address") }
        let r = try await HTTP.send(url, headers: WikidataQuery.headers(version: version), timeout: 30)
        guard (200...299).contains(r.code) else { throw DipashError.message("Wikidata answered \(r.code)") }
        guard let o = (try? JSONSerialization.jsonObject(with: r.data)) as? JSONObject else { throw DipashError.message("Unexpected answer from Wikidata") }
        return o
    }

    /// Cached for 7 days per IMDb id; one request otherwise.
    func facts(imdb: String) async throws -> FilmFacts {
        let key = WikidataQuery.factsKey(imdb)
        if let hit = facts.get(key, maxAge: WikidataQuery.factsMaxAge) { return hit.value ?? FilmFacts() }
        guard let q = WikidataQuery.factsQuery(imdb: imdb) else { return FilmFacts() }
        let f = WikidataQuery.parseFacts(try await get(q))
        facts.set([key: f])
        return f
    }

    /// A cached photo for a person (no network).
    func cachedPhoto(_ id: Int) -> String? {
        photos.get(WikidataQuery.photoKey(id), maxAge: WikidataQuery.photoMaxAge)?.value
    }

    /// Photos for people TMDB has none for: cached answers first, then ONE request for the rest (at most 30).
    /// Answers, including "none", are kept 30 days. A failed request is not cached.
    func photos(for ids: [Int]) async -> [Int: String] {
        let now = Date()
        let ask = WikidataQuery.photoIdsToAsk(ids, cache: photos.all, now: now)
        if !ask.isEmpty, let q = WikidataQuery.photoQuery(ids: ask), let root = try? await get(q) {
            let found = WikidataQuery.parsePhotos(root)
            var update: [String: String?] = [:]
            for id in ask { update[WikidataQuery.photoKey(id)] = .some(found[id]) }
            photos.set(update, now: now)
        }
        var out: [Int: String] = [:]
        for id in ids { if let p = cachedPhoto(id) { out[id] = p } }
        return out
    }
}
