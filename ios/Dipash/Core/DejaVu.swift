import Foundation

/// A TMDB keyword ("time travel"), names lower case as TMDB gives them.
struct TmdbKeyword: Codable, Hashable {
    var id: Int
    var name: String
}

/// A finished title and its keywords, for the reason line.
struct FinishedKeywords: Hashable {
    var key: String
    var name: String
    var keywords: [TmdbKeyword]
}

/// Batch E Déjà vu: "why you'll like this" from keywords shared with titles the user finished. Pure.
enum DejaVu {
    /// Keywords too common to mean anything (extendable).
    static let stopList: Set<String> = ["based on novel or book", "sequel", "duringcreditsstinger", "aftercreditsstinger",
                                        "woman director", "remake", "biography", "3d", "anime", "live action"]
    static let backfillCount = 20

    static func isGeneric(_ k: TmdbKeyword) -> Bool {
        stopList.contains(k.name.trimmingCharacters(in: .whitespaces).lowercased())
    }

    /// Movie answers list keywords under "keywords", series under "results"; either the /keywords answer itself or
    /// an appended "keywords" object.
    static func parseKeywords(_ root: JSONObject) -> [TmdbKeyword] {
        let o = root.obj("keywords") ?? root
        var seen = Set<Int>()
        return (o.objs("keywords") + o.objs("results")).compactMap { k in
            guard let id = k.int("id"), let n = k.str("name"), seen.insert(id).inserted else { return nil }
            return TmdbKeyword(id: id, name: n)
        }
    }

    /// "Shares time travel and black hole with Interstellar and Tenet, which you finished", or nil when there is no
    /// real overlap. Needs at least 2 shared (non-generic) keywords with one finished title. The 2 rarest shared
    /// keywords (fewest finished titles having them) that one finished title has both of are named, with up to 2
    /// finished titles that have both, those sharing the most first. `finished` is newest first.
    static func reason(candidateKey: String, keywords: [TmdbKeyword], finished: [FinishedKeywords]) -> String? {
        let cand = keywords.filter { !isGeneric($0) }
        var candOrder: [Int] = []
        var names: [Int: String] = [:]
        for k in cand where names[k.id] == nil { names[k.id] = k.name; candOrder.append(k.id) }
        let candIds = Set(candOrder)
        let others = finished.filter { $0.key != candidateKey }
        let sets = others.map { Set($0.keywords.filter { !isGeneric($0) }.map(\.id)) }
        var rarity: [Int: Int] = [:]
        for s in sets { for id in s where candIds.contains(id) { rarity[id, default: 0] += 1 } }
        let qualifying = sets.indices.filter { sets[$0].intersection(candIds).count >= 2 }
        guard !qualifying.isEmpty else { return nil }
        let sharedIds = candOrder.filter { id in qualifying.contains { sets[$0].contains(id) } }
        let byRarity = sharedIds.enumerated().sorted { a, b in
            let ra = rarity[a.element] ?? 0, rb = rarity[b.element] ?? 0
            return ra != rb ? ra < rb : a.offset < b.offset
        }.map(\.element)
        var pick: (Int, Int)?
        outer: for i in byRarity.indices {
            for j in byRarity.indices where j > i {
                let x = byRarity[i], y = byRarity[j]
                if qualifying.contains(where: { sets[$0].contains(x) && sets[$0].contains(y) }) { pick = (x, y); break outer }
            }
        }
        guard let (k1, k2) = pick, let n1 = names[k1], let n2 = names[k2] else { return nil }
        let titles = qualifying.filter { sets[$0].contains(k1) && sets[$0].contains(k2) }
            .enumerated().sorted { a, b in
                let ca = sets[a.element].intersection(candIds).count, cb = sets[b.element].intersection(candIds).count
                return ca != cb ? ca > cb : a.offset < b.offset
            }
            .map { others[$0.element].name }
        var named: [String] = []
        for t in titles where !named.contains(t) && named.count < 2 { named.append(t) }
        guard !named.isEmpty else { return nil }
        return "Shares \(n1) and \(n2) with \(named.joined(separator: " and ")), which you finished"
    }

    /// Finished titles that still need keywords for the one-time backfill: newest first, at most 20, and only
    /// while fewer than 20 finished titles have keywords.
    static func backfillTargets(finished: [PassportWatched], have: Set<String>, limit: Int = backfillCount) -> [PassportWatched] {
        let withKeywords = finished.filter { have.contains($0.imdbId) }.count
        guard withKeywords < limit else { return [] }
        return Array(finished.filter { !have.contains($0.imdbId) }.prefix(limit))
    }
}

/// Keywords (and the TMDB id) of finished titles, kept forever in one small file (Application Support).
final class KeywordStore {
    struct Entry: Codable, Hashable {
        var type: TitleType
        var tmdbId: Int?
        var keywords: [TmdbKeyword]
    }
    private struct Saved: Codable { var entries: [String: Entry] = [:]; var backfilled = false }

    private let file: URL
    private let lock = NSLock()
    private var saved: Saved
    private var running = Set<String>()

    init(file: URL) {
        self.file = file
        if let d = try? Data(contentsOf: file), let s = try? JSONDecoder().decode(Saved.self, from: d) { saved = s } else { saved = Saved() }
    }

    func entry(_ imdb: String) -> Entry? { lock.lock(); defer { lock.unlock() }; return saved.entries[imdb] }
    var keys: Set<String> { lock.lock(); defer { lock.unlock() }; return Set(saved.entries.keys) }
    var backfilled: Bool { lock.lock(); defer { lock.unlock() }; return saved.backfilled }

    func put(_ imdb: String, _ e: Entry) {
        lock.lock(); saved.entries[imdb] = e; let s = saved; lock.unlock()
        write(s)
    }

    func markBackfilled() {
        lock.lock(); saved.backfilled = true; let s = saved; lock.unlock()
        write(s)
    }

    private func write(_ s: Saved) {
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let d = try? JSONEncoder().encode(s) { try? d.write(to: file, options: .atomic) }
    }

    private func begin(_ imdb: String) -> Bool { lock.lock(); defer { lock.unlock() }; return running.insert(imdb).inserted }
    private func end(_ imdb: String) { lock.lock(); running.remove(imdb); lock.unlock() }

    /// Two TMDB requests (find, keywords) the first time a title is seen; nothing after that.
    @discardableResult
    func fetch(imdb: String, type: TitleType, tmdb: Tmdb) async -> Bool {
        guard imdb.hasPrefix("tt"), entry(imdb) == nil else { return true }
        guard begin(imdb) else { return true }
        defer { end(imdb) }
        guard let id = try? await tmdb.tmdbId(imdb: imdb, type: type) else { return false }
        guard let root = try? await tmdb.query("\(type == .movie ? "movie" : "tv")/\(id)/keywords", [:]) else { return false }
        put(imdb, Entry(type: type, tmdbId: id, keywords: DejaVu.parseKeywords(root)))
        return true
    }

    /// Once ever: keywords for up to 20 most recently finished titles, while fewer than 20 have them.
    func backfillIfNeeded(finished: [PassportWatched], tmdb: Tmdb) async {
        guard !backfilled else { return }
        let targets = DejaVu.backfillTargets(finished: finished, have: keys)
        let results = await withTaskGroup(of: Bool.self) { g -> [Bool] in
            for t in targets { g.addTask { await self.fetch(imdb: t.imdbId, type: t.type, tmdb: tmdb) } }
            var all: [Bool] = []
            for await r in g { all.append(r) }
            return all
        }
        // Offline: try again next time rather than never.
        if targets.isEmpty || results.contains(true) { markBackfilled() }
    }

    /// Finished titles with their keywords, newest first.
    func finishedKeywords(_ finished: [PassportWatched]) -> [FinishedKeywords] {
        finished.compactMap { f in entry(f.imdbId).map { FinishedKeywords(key: f.imdbId, name: f.name, keywords: $0.keywords) } }
    }
}
