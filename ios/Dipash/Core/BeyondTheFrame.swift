import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/*
 * Beyond the Frame (Cinema Journal, iPhone): a magazine page per film built only from real, openly licensed sources.
 * Android: core/data/metadata/BeyondTheFrame.kt (same rules, same parsing).
 * - Wikipedia (English), through the official Action API: the film article's own sections (Production, Music,
 *   Reception, Themes …), quoted or trimmed at sentence ends, each linked back to its exact section. CC BY-SA 4.0.
 * - Wikidata (CC0): filming locations (coordinates, country, photo), awards won (year, ceremony) and nominations,
 *   the work it's based on (Open Library id, author, photos), composer and cinematographer (photos, TMDB ids), the
 *   soundtrack album (MusicBrainz id), budget and box office, what it is about (P921) and where it is set (P840).
 * - Wikimedia Commons: the photos Wikidata names (each file under its own licence; credited on the page).
 * - Open Library: the book's cover. Cover Art Archive: the soundtrack's cover (from the MusicBrainz id).
 * - MusicBrainz and Apple's public iTunes Search: exact album pages for the Listen links.
 * - TMDB pictures, studios, money, keywords, clips and reviews come from Tmdb.frame (TmdbFrame.swift), not from here.
 * Nothing is written for a film: a category with no real material isn't shown. Only the IMDb id being viewed (and the
 * ids and names the answers give) are sent: no account, nothing about the user. Raw answers are cached for a week.
 */

/// Album pages that open on the album itself in the music apps (nil: only a search is possible).
struct FrameListen: Hashable, Codable {
    var spotify: String? = nil
    var apple: String? = nil
}

/// One listen link: its label and the addresses to try in order (an app's own address first, then the web).
struct ListenLink: Hashable {
    var label: String
    var uris: [String]
    var exact: Bool
}

/// One of the magazine's sections, in the order they appear.
enum FrameCategory: String, CaseIterable, Hashable {
    case behindTheScenes, people, worldOfTheFilm, soundAndVision, factOrFiction, hiddenInPlainSight, lookAgain, legacy

    var title: String {
        switch self {
        case .behindTheScenes: return "Behind the scenes"
        case .people: return "The people behind it"
        case .worldOfTheFilm: return "The world of the film"
        case .soundAndVision: return "Sound & vision"
        case .factOrFiction: return "Fact or fiction?"
        case .hiddenInPlainSight: return "Hidden in plain sight"
        case .lookAgain: return "Look again"
        case .legacy: return "The legacy"
        }
    }

    var kicker: String {
        switch self {
        case .behindTheScenes: return "How it was made"
        case .people: return "Casting and crew"
        case .worldOfTheFilm: return "Places and design"
        case .soundAndVision: return "Music, pictures, effects"
        case .factOrFiction: return "The real story behind it"
        case .hiddenInPlainSight: return "References and homages"
        case .lookAgain: return "A reading, not a confirmed fact"
        case .legacy: return "Reception and influence"
        }
    }
}

/// A story: a section of the article, trimmed at a sentence end, with the heading it came from. `hook` is its first
/// sentence or two, shown first; the rest opens in place.
struct FrameStory: Hashable {
    var category: FrameCategory
    var heading: String
    var text: String
    var anchor: String
    var hook: String { FrameParsing.hook(text) }
    var hasMore: Bool { text.count > hook.count + 20 }
}

/// A filming location: its Commons photo, its place on the map, its country (ISO code, for the flag), its article
/// and its Wikidata id.
struct FramePlace: Hashable {
    var name: String
    var image: String?
    var lat: Double?
    var lon: Double?
    var country: String?
    var wiki: String?
    var qid: String? = nil

    /// 🇬🇧 from "GB".
    var flag: String? {
        guard let cc = country, cc.count == 2, cc.unicodeScalars.allSatisfy({ $0.value >= 65 && $0.value <= 90 }) else { return nil }
        var s = ""
        for u in cc.unicodeScalars { if let r = Unicode.Scalar(0x1F1E6 + u.value - 65) { s.unicodeScalars.append(r) } }
        return s
    }

    /// Apple Maps at the place: "https://maps.apple.com/?ll=59.0,-3.0&q=Orkney".
    var maps: String? {
        guard let la = lat, let lo = lon else { return nil }
        return "https://maps.apple.com/?ll=\(la),\(lo)&q=\(FrameParsing.queryEncode(name))"
    }
}

/// An award won: the award, the year, the ceremony, and the Wikipedia page to open (the ceremony's when known).
struct FrameAward: Hashable {
    var name: String
    var year: Int?
    var ceremony: String?
    var wiki: String?
    var qid: String? = nil
}

/// A person from Wikidata (composer, cinematographer, author): Commons photo and TMDB id when Wikidata has them.
struct FramePerson: Hashable {
    var name: String
    var image: String?
    var tmdbId: Int?
}

/// What the film is based on: the work, its authors, when it came out, its Open Library id and cover.
struct FrameWork: Hashable {
    var name: String
    var authors: [FramePerson]
    var year: Int?
    var openLibrary: String?
    var cover: String?
    var image: String?
    var wiki: String?
    var openLibraryUrl: String? {
        guard let id = openLibrary else { return nil }
        return id.hasSuffix("W") ? "https://openlibrary.org/works/\(id)" : "https://openlibrary.org/books/\(id)"
    }
}

/// The soundtrack album: MusicBrainz release group (for the Cover Art Archive picture and the page).
struct FrameAlbum: Hashable {
    var name: String
    var musicBrainz: String?
    var year: Int?
    var cover: String? { musicBrainz.map { "https://coverartarchive.org/release-group/\($0)/front-250" } }
    var page: String? { musicBrainz.map { "https://musicbrainz.org/release-group/\($0)" } }
}

/// A film Wikidata links to this one (the one it follows or the one that follows it).
struct FrameFilm: Hashable {
    var name: String
    var year: Int?
    var tmdbId: Int?
    var wiki: String?
}

/// What a film is about (P921 main subject) or where its story is set (P840), with its Wikidata id: Rabbit Hole doors.
struct FrameTopic: Hashable {
    var label: String
    var qid: String
    var setting: Bool
}

/// A dated release from Wikidata (P577), with the country or place when given.
struct FrameDate: Hashable {
    var date: String
    var place: String?
}

/// Money is kept with its ISO currency code, never assumed.
struct FrameMoney: Hashable {
    var amount: Double
    var currency: String

    /// "$165 million", "₹2.5 billion", "€900,000", "1,200 SEK".
    var label: String {
        let sign: String
        switch currency {
        case "USD": sign = "$"
        case "EUR": sign = "€"
        case "GBP": sign = "£"
        case "INR": sign = "₹"
        case "JPY": sign = "¥"
        default: sign = ""
        }
        let num: String
        if amount >= 1e9 { num = FrameMoney.trim(amount / 1e9) + " billion" }
        else if amount >= 1e6 { num = FrameMoney.trim(amount / 1e6) + " million" }
        else {
            let f = NumberFormatter()
            f.locale = Locale(identifier: "en_US_POSIX")
            f.numberStyle = .decimal
            f.usesGroupingSeparator = true
            f.groupingSeparator = ","
            f.groupingSize = 3
            f.maximumFractionDigits = 0
            num = f.string(from: NSNumber(value: amount.rounded())) ?? String(Int(amount))
        }
        return sign.isEmpty ? "\(num) \(currency)" : sign + num
    }

    private static func trim(_ v: Double) -> String {
        let s = String(format: "%.1f", v)
        return s.hasSuffix(".0") ? String(s.dropLast(2)) : s
    }
}

/// Facts from Wikidata.
struct FrameFacts: Hashable {
    var article: String? = nil
    var places: [FramePlace] = []
    var awards: [FrameAward] = []
    var nominations: Int = 0
    var basedOn: [FrameWork] = []
    var composers: [FramePerson] = []
    var cinematographers: [FramePerson] = []
    var soundtrack: FrameAlbum? = nil
    var budget: FrameMoney? = nil
    var boxOffice: FrameMoney? = nil
    var follows: [FrameFilm] = []
    var followedBy: [FrameFilm] = []
    /// Main subjects (P921): the real event, person or idea it's about.
    var subjects: [String] = []
    /// Subjects and story settings with their ids (subjects first).
    var topics: [FrameTopic] = []
    var releases: [FrameDate] = []
    /// Filming began / ended (P580/P582 on the film or on its filming locations).
    var filmingStart: String? = nil
    var filmingEnd: String? = nil

    var locations: [String] { places.map(\.name) }
}

/// The page's material from Wikipedia and Wikidata. `quote` is a real sentence from the article quoting a critic.
struct FrameArticle: Hashable {
    var articleTitle: String?
    var articleUrl: String?
    var stories: [FrameStory]
    var quote: FrameStory?
    var facts: FrameFacts
    /// Exact album pages on Spotify and Apple Music, when MusicBrainz or Apple's own search found them.
    var listen: FrameListen = FrameListen()
    /// After the Credits: the last paragraphs of the article's Plot section (a spoiler, shown only on request).
    var ending: FrameStory? = nil
    /// Every Themes / Analysis / Interpretation section, each one interpretation as the article reports it.
    var interpretations: [FrameStory] = []
    /// The article's Sequel / Future / Follow-up section.
    var sequel: FrameStory? = nil

    static let minItems = 3

    /// The film's name without Wikipedia's "(film)" / "(2005 film)".
    var filmName: String? {
        guard let t = articleTitle else { return nil }
        let s = FrameParsing.replace(t, #"\s*\([^)]*\)$"#, with: "")
        return s.trimmingCharacters(in: .whitespaces).isEmpty ? nil : s
    }

    /// The article's address at a section: "…/Interstellar_(film)#Development".
    func section(_ anchor: String?) -> String? {
        guard let u = articleUrl else { return nil }
        guard let a = anchor, !a.isEmpty else { return u }
        let allowed = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~!$'()*,;:@/?")
        return u + "#" + (a.addingPercentEncoding(withAllowedCharacters: allowed) ?? a)
    }

    /// Fact cards worth showing (each a real Wikidata value).
    var factCards: [(String, String)] {
        var out: [(String, String)] = []
        if let b = facts.budget { out.append(("Budget", b.label)) }
        if let b = facts.boxOffice { out.append(("Box office", b.label)) }
        if !facts.awards.isEmpty { out.append(("Awards won", "\(facts.awards.count)")) }
        if facts.nominations > 0 { out.append(("Nominations", "\(facts.nominations)")) }
        if let w = facts.basedOn.first { out.append(("Based on", w.name)) }
        if let c = facts.composers.first { out.append(("Music by", c.name)) }
        if let c = facts.cinematographers.first { out.append(("Shot by", c.name)) }
        if !facts.places.isEmpty { out.append(("Filmed in", facts.places.prefix(3).map(\.name).joined(separator: ", "))) }
        return out
    }

    /// Real items on the page: stories, the facts block (at least two facts), the honours, the places, the book, the album.
    var items: Int {
        stories.count + (factCards.count >= 2 ? 1 : 0) + (facts.awards.isEmpty ? 0 : 1) + (facts.places.isEmpty ? 0 : 1)
            + (facts.basedOn.isEmpty ? 0 : 1) + (facts.soundtrack == nil ? 0 : 1)
    }

    /// "Beyond the Frame" is offered only with enough real material: at least three items, two of them stories.
    var worthShowing: Bool { items >= FrameArticle.minItems && stories.count >= 2 }
}

/// Queries and parsing: pure and tested.
enum FrameParsing {
    static let wikipediaApi = "https://en.wikipedia.org/w/api.php"

    // ---------- small regex helpers (Foundation only, so it runs on Linux) ----------

    private static var memo: [String: NSRegularExpression] = [:]
    private static let memoLock = NSLock()

    static func rx(_ pattern: String) -> NSRegularExpression? {
        memoLock.lock(); defer { memoLock.unlock() }
        if let r = memo[pattern] { return r }
        guard let r = try? NSRegularExpression(pattern: pattern) else { return nil }
        memo[pattern] = r
        return r
    }

    static func matches(_ s: String, _ pattern: String) -> Bool {
        guard let r = rx("^(?:" + pattern + ")$") else { return false }
        return r.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil
    }

    static func contains(_ s: String, _ pattern: String) -> Bool {
        guard let r = rx(pattern) else { return false }
        return r.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil
    }

    /// The capture groups of the first match (index 0 is the whole match); nil when there is none.
    static func groups(_ s: String, _ pattern: String) -> [String?]? {
        guard let r = rx(pattern), let m = r.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) else { return nil }
        return (0..<m.numberOfRanges).map { i in Range(m.range(at: i), in: s).map { String(s[$0]) } }
    }

    static func replace(_ s: String, _ pattern: String, with t: String) -> String {
        guard let r = rx(pattern) else { return s }
        return r.stringByReplacingMatches(in: s, range: NSRange(s.startIndex..., in: s), withTemplate: NSRegularExpression.escapedTemplate(for: t))
    }

    static func split(_ s: String, _ pattern: String) -> [String] {
        guard let r = rx(pattern) else { return [s] }
        var out: [String] = []
        var start = s.startIndex
        for m in r.matches(in: s, range: NSRange(s.startIndex..., in: s)) {
            guard let range = Range(m.range, in: s) else { continue }
            out.append(String(s[start..<range.lowerBound]))
            start = range.upperBound
        }
        out.append(String(s[start...]))
        return out
    }

    /// Form encoding as Java's URLEncoder: letters, digits and ".-*_" kept, a space as "+", the rest as UTF-8 %XX.
    static func formEncode(_ s: String) -> String {
        let allowed = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.-*_ ")
        let e = s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s
        return e.replacingOccurrences(of: " ", with: "+")
    }

    /// Strict query-value encoding (every reserved character escaped, a space as %20).
    static func queryEncode(_ s: String) -> String {
        let allowed = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~")
        return s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s
    }

    static func url(_ base: String, _ query: [(String, String)]) -> URL? {
        URL(string: base + "?" + query.map { "\(queryEncode($0.0))=\(queryEncode($0.1))" }.joined(separator: "&"))
    }

    static func object(_ body: String?) -> JSONObject? {
        guard let b = body, let d = b.data(using: .utf8) else { return nil }
        return (try? JSONSerialization.jsonObject(with: d)) as? JSONObject
    }

    // ---------- Wikidata ----------

    static func isImdb(_ s: String) -> Bool { matches(s, #"tt\d{5,10}"#) }

    /// One SPARQL query for the film with this IMDb id; nil when the id isn't an IMDb id (nothing else goes in).
    static func factsQuery(_ imdbId: String) -> String? {
        guard isImdb(imdbId) else { return nil }
        let enwiki = "schema:isPartOf <https://en.wikipedia.org/>"
        return """
        SELECT ?kind ?val ?valLabel ?cur ?img ?coord ?iso ?tmdb ?olid ?date ?wiki ?mbid ?author ?authorLabel ?authorImg ?authorTmdb ?cerLabel ?cwiki WHERE {
          ?film wdt:P345 "\(imdbId)" .
          { ?val schema:about ?film ; \(enwiki) . BIND("article" AS ?kind) }
          UNION { ?film wdt:P915 ?val . BIND("location" AS ?kind)
            OPTIONAL { ?val wdt:P18 ?img } OPTIONAL { ?val wdt:P625 ?coord } OPTIONAL { ?val wdt:P17/wdt:P297 ?iso }
            OPTIONAL { ?wiki schema:about ?val ; \(enwiki) } }
          UNION { ?film p:P166 ?st . ?st ps:P166 ?val . BIND("award" AS ?kind)
            OPTIONAL { ?st pq:P585 ?date } OPTIONAL { ?wiki schema:about ?val ; \(enwiki) }
            OPTIONAL { ?st pq:P805 ?cer . OPTIONAL { ?cwiki schema:about ?cer ; \(enwiki) } } }
          UNION { ?film wdt:P1411 ?val . BIND("nominated" AS ?kind) }
          UNION { ?film wdt:P144 ?val . BIND("basedOn" AS ?kind)
            OPTIONAL { ?val wdt:P648 ?olid } OPTIONAL { ?val wdt:P577 ?date } OPTIONAL { ?val wdt:P18 ?img }
            OPTIONAL { ?wiki schema:about ?val ; \(enwiki) }
            OPTIONAL { ?val wdt:P50 ?author . OPTIONAL { ?author wdt:P18 ?authorImg } OPTIONAL { ?author wdt:P4985 ?authorTmdb } } }
          UNION { ?film wdt:P86 ?val . BIND("composer" AS ?kind) OPTIONAL { ?val wdt:P18 ?img } OPTIONAL { ?val wdt:P4985 ?tmdb } }
          UNION { ?film wdt:P344 ?val . BIND("cinematographer" AS ?kind) OPTIONAL { ?val wdt:P18 ?img } OPTIONAL { ?val wdt:P4985 ?tmdb } }
          UNION { ?film wdt:P406 ?val . BIND("soundtrack" AS ?kind) OPTIONAL { ?val wdt:P436 ?mbid } OPTIONAL { ?val wdt:P577 ?date } }
          UNION { ?film wdt:P155 ?val . BIND("follows" AS ?kind) OPTIONAL { ?val wdt:P577 ?date } OPTIONAL { ?val wdt:P4947 ?tmdb } OPTIONAL { ?wiki schema:about ?val ; \(enwiki) } }
          UNION { ?film wdt:P156 ?val . BIND("followedBy" AS ?kind) OPTIONAL { ?val wdt:P577 ?date } OPTIONAL { ?val wdt:P4947 ?tmdb } OPTIONAL { ?wiki schema:about ?val ; \(enwiki) } }
          UNION { ?film wdt:P921 ?val . BIND("subject" AS ?kind) }
          UNION { ?film wdt:P840 ?val . BIND("setIn" AS ?kind) }
          UNION { ?film p:P577 ?st . ?st ps:P577 ?date . BIND("release" AS ?kind) OPTIONAL { ?st pq:P291 ?cer } }
          UNION { { ?film wdt:P580 ?date } UNION { ?film p:P915/pq:P580 ?date } BIND("filmStart" AS ?kind) }
          UNION { { ?film wdt:P582 ?date } UNION { ?film p:P915/pq:P582 ?date } BIND("filmEnd" AS ?kind) }
          UNION { ?film p:P2130/psv:P2130 [ wikibase:quantityAmount ?val ; wikibase:quantityUnit ?u ] . ?u wdt:P498 ?cur . BIND("budget" AS ?kind) }
          UNION { ?film p:P2142/psv:P2142 [ wikibase:quantityAmount ?val ; wikibase:quantityUnit ?u ] . ?u wdt:P498 ?cur . BIND("boxOffice" AS ?kind) }
          SERVICE wikibase:label { bd:serviceParam wikibase:language "en". ?val rdfs:label ?valLabel . ?author rdfs:label ?authorLabel . ?cer rdfs:label ?cerLabel . }
        } LIMIT 800
        """
    }

    private static func label(_ l: String?) -> String? { WikidataQuery.realLabel(l) }
    private static func year(_ d: String?) -> Int? {
        guard let d = d, let g = groups(d, #"^\+?(\d{4})"#), let y = g[1] else { return nil }
        return Int(y)
    }
    private static func day(_ d: String?) -> String? {
        guard let d = d, let g = groups(d, #"^\+?(\d{4}-\d{2}-\d{2})"#) else { return nil }
        return g[1]
    }
    /// A Commons file served as a thumbnail of `width` pixels.
    static func commons(_ img: String?, _ width: Int) -> String? {
        guard let i = img, let u = WikidataQuery.commonsThumb(i) else { return nil }
        return u.replacingOccurrences(of: "?width=300", with: "?width=\(width)")
    }
    private static func wiki(_ u: String?) -> String? { u.flatMap { $0.hasPrefix("https://en.wikipedia.org/wiki/") ? $0 : nil } }
    private static func qid(_ u: String?) -> String? {
        guard let last = u?.split(separator: "/").last.map(String.init), matches(last, #"Q\d+"#) else { return nil }
        return last
    }

    /// Rows grouped by value, in the order Wikidata gave them.
    private static func grouped(_ rows: [[String: String]], by key: ([String: String]) -> String) -> [[[String: String]]] {
        var order: [String] = []
        var map: [String: [[String: String]]] = [:]
        for r in rows {
            let k = key(r)
            if map[k] == nil { order.append(k) }
            map[k, default: []].append(r)
        }
        return order.compactMap { map[$0] }
    }

    private static func first(_ g: [[String: String]], _ k: String) -> String? { g.lazy.compactMap { $0[k] }.first }

    /// Wikidata's answer → facts. Items with no English label are left out; each item once, with its first picture.
    static func parseFacts(_ body: String) -> FrameFacts? {
        guard let root = object(body), root.obj("results") != nil else { return nil }
        let rows = WikidataQuery.rows(root)
        func of(_ kind: String) -> [[[String: String]]] {
            grouped(rows.filter { $0["kind"] == kind }, by: { $0["val"] ?? "" }).filter { label($0[0]["valLabel"]) != nil }
        }
        func people(_ kind: String) -> [FramePerson] {
            of(kind).map { g in FramePerson(name: label(g[0]["valLabel"])!, image: commons(first(g, "img"), 400), tmdbId: first(g, "tmdb").flatMap { Int($0) }) }
        }
        func money(_ kind: String) -> FrameMoney? {
            let list = rows.filter { $0["kind"] == kind }.compactMap { r -> FrameMoney? in
                guard let v = r["val"].flatMap({ Double($0) }), v > 0, let c = r["cur"], matches(c, "[A-Z]{3}") else { return nil }
                return FrameMoney(amount: v, currency: c)
            }
            let usd = list.filter { $0.currency == "USD" }
            return (usd.isEmpty ? list : usd).max { $0.amount < $1.amount }
        }
        let places = of("location").map { g -> FramePlace in
            let p = first(g, "coord").flatMap { groups($0, #"Point\(([-\d.]+) ([-\d.]+)\)"#) }
            return FramePlace(name: label(g[0]["valLabel"])!, image: commons(first(g, "img"), 800),
                              lat: p?[2].flatMap { Double($0) }, lon: p?[1].flatMap { Double($0) },
                              country: first(g, "iso"), wiki: wiki(first(g, "wiki")), qid: qid(g[0]["val"]))
        }
        let awardRows = rows.filter { $0["kind"] == "award" && label($0["valLabel"]) != nil }
        let awards = grouped(awardRows, by: { "\($0["val"] ?? "")|\(year($0["date"]).map(String.init) ?? "")" }).map { g in
            FrameAward(name: label(g[0]["valLabel"])!, year: year(first(g, "date")), ceremony: label(first(g, "cerLabel")),
                       wiki: wiki(first(g, "cwiki")) ?? wiki(first(g, "wiki")), qid: qid(g[0]["val"]))
        }.enumerated().sorted { a, b in
            let ya = a.element.year ?? 9999, yb = b.element.year ?? 9999
            if ya != yb { return ya < yb }
            if a.element.name != b.element.name { return a.element.name < b.element.name }
            return a.offset < b.offset
        }.map(\.element)
        let works = of("basedOn").map { g -> FrameWork in
            let authors = grouped(g.filter { label($0["authorLabel"]) != nil }, by: { $0["author"] ?? "" }).map { a in
                FramePerson(name: label(a[0]["authorLabel"])!, image: commons(first(a, "authorImg"), 400), tmdbId: first(a, "authorTmdb").flatMap { Int($0) })
            }
            return FrameWork(name: label(g[0]["valLabel"])!, authors: authors, year: g.compactMap { year($0["date"]) }.min(),
                             openLibrary: first(g, "olid").flatMap { matches($0, #"OL\d+[WM]"#) ? $0 : nil }, cover: nil,
                             image: commons(first(g, "img"), 500), wiki: wiki(first(g, "wiki")))
        }
        let album = of("soundtrack").first.map { g in
            FrameAlbum(name: label(g[0]["valLabel"])!, musicBrainz: first(g, "mbid").flatMap { matches($0, "[0-9a-f-]{36}") ? $0 : nil },
                       year: g.compactMap { year($0["date"]) }.min())
        }
        let article = wiki(rows.first { $0["kind"] == "article" }?["val"])
        func films(_ kind: String) -> [FrameFilm] {
            of(kind).map { g in
                FrameFilm(name: label(g[0]["valLabel"])!, year: g.compactMap { year($0["date"]) }.min(),
                          tmdbId: first(g, "tmdb").flatMap { Int($0) }, wiki: wiki(first(g, "wiki")))
            }
        }
        var seenRelease = Set<FrameDate>()
        let releases = rows.filter { $0["kind"] == "release" }
            .compactMap { r in day(r["date"]).map { FrameDate(date: $0, place: label(r["cerLabel"])) } }
            .filter { seenRelease.insert($0).inserted }
            .enumerated().sorted { $0.element.date != $1.element.date ? $0.element.date < $1.element.date : $0.offset < $1.offset }.map(\.element)
        var topics: [FrameTopic] = []
        for (k, setting) in [("subject", false), ("setIn", true)] {
            for g in of(k) { if let q = qid(g[0]["val"]) { topics.append(FrameTopic(label: label(g[0]["valLabel"])!, qid: q, setting: setting)) } }
        }
        var nominated = Set<String>()
        for r in rows where r["kind"] == "nominated" { if let v = r["val"] { nominated.insert(v) } }
        return FrameFacts(
            article: article, places: places, awards: awards, nominations: nominated.count, basedOn: works,
            composers: people("composer"), cinematographers: people("cinematographer"), soundtrack: album,
            budget: money("budget"), boxOffice: money("boxOffice"), follows: films("follows"), followedBy: films("followedBy"),
            subjects: of("subject").map { label($0[0]["valLabel"])! }, topics: topics, releases: releases,
            filmingStart: rows.filter { $0["kind"] == "filmStart" }.compactMap { day($0["date"]) }.min(),
            filmingEnd: rows.filter { $0["kind"] == "filmEnd" }.compactMap { day($0["date"]) }.max()
        )
    }

    // ---------- music links ----------

    private static let spotifyAlbum = #"^https://open\.spotify\.com/(?:intl-[a-z]{2}/)?album/([A-Za-z0-9]{10,})"#
    private static let appleAlbum = #"^https://(?:music|itunes)\.apple\.com/[a-z]{2}/album/[^?#\s]+"#

    /// MusicBrainz releases (browsed by release group with inc=url-rels) → the first exact Spotify and Apple Music album
    /// pages among their links ("streaming", "free streaming", "purchase for download" …).
    static func musicBrainzListen(_ body: String?) -> FrameListen {
        guard let root = object(body) else { return FrameListen() }
        let holders = [root] + root.objs("releases")
        let urls = holders.flatMap { h in h.objs("relations").compactMap { $0.obj("url")?.str("resource") } }
        let spotify = urls.lazy.compactMap { u in groups(u, spotifyAlbum).flatMap { $0[1] }.map { "https://open.spotify.com/album/\($0)" } }.first
        let apple = urls.lazy.compactMap { u in groups(u, appleAlbum).flatMap { $0[0] }.map { $0.replacingOccurrences(of: "://itunes.apple.com/", with: "://music.apple.com/") } }.first
        return FrameListen(spotify: spotify, apple: apple)
    }

    private static func words(_ s: String) -> String {
        replace(s.lowercased(), #"[^\p{L}\p{N}]+"#, with: " ").trimmingCharacters(in: .whitespaces)
    }

    /// Apple's own search (iTunes Search API, entity=album) → the album page for this film's soundtrack, or nil. The
    /// album must carry the film's name (or the soundtrack's exact name); soundtrack/score albums and the right year win.
    static func itunesAlbum(_ body: String?, film: String?, album: String?, year: Int?) -> String? {
        guard let root = object(body) else { return nil }
        let f = film.map(words).flatMap { $0.isEmpty ? nil : $0 }
        let a = album.map(words).flatMap { $0.isEmpty ? nil : $0 }
        var best: (Int, String)?
        for r in root.objs("results") {
            guard let name = r.str("collectionName").map(words), let url = r.str("collectionViewUrl"), contains(url, appleAlbum) else { continue }
            let exact = a != nil && name == a
            guard exact || (f != nil && " \(name) ".contains(" \(f!) ")) else { continue }
            var score = 0
            if exact { score += 4 }
            if contains(name, "soundtrack|score|motion picture|music from") { score += 2 }
            if let y = year, let d = r.str("releaseDate"), Int(d.prefix(4)) == y { score += 1 }
            let clean = String(url.split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false)[0])
                .replacingOccurrences(of: "://itunes.apple.com/", with: "://music.apple.com/")
            if best == nil || score > best!.0 { best = (score, clean) }
        }
        return best?.1
    }

    /// What the Listen links open: exact album pages when known. Otherwise Spotify's own search address (its app lands on
    /// the results, unlike a web search address), then the web search; Apple Music's web search; YouTube Music's search.
    static func listenLinks(_ listen: FrameListen, query: String) -> [ListenLink] {
        let web = formEncode(query)
        let app = web.replacingOccurrences(of: "+", with: "%20")
        return [
            listen.spotify.map { ListenLink(label: "Spotify", uris: [$0], exact: true) }
                ?? ListenLink(label: "Spotify (search)", uris: ["spotify:search:\(app)", "https://open.spotify.com/search/\(app)"], exact: false),
            ListenLink(label: "YouTube Music", uris: ["https://music.youtube.com/search?q=\(web)"], exact: false),
            listen.apple.map { ListenLink(label: "Apple Music", uris: [$0], exact: true) }
                ?? ListenLink(label: "Apple Music (search)", uris: ["https://music.apple.com/search?term=\(web)"], exact: false),
        ]
    }

    /// Open Library: a work's JSON → its first cover picture (edition ids go straight to the cover service).
    static func openLibraryCover(_ olid: String, workJson: String?) -> String? {
        if olid.hasSuffix("M") { return "https://covers.openlibrary.org/b/olid/\(olid)-L.jpg" }
        guard let root = object(workJson), let first = root.arr("covers").first else { return nil }
        let id: Int64? = (first as? NSNumber)?.int64Value ?? (first as? String).flatMap { Int64($0) }
        guard let n = id, n > 0 else { return nil }
        return "https://covers.openlibrary.org/b/id/\(n)-L.jpg"
    }

    // ---------- Wikipedia ----------

    /// "https://en.wikipedia.org/wiki/Interstellar_(film)" → "Interstellar (film)".
    static func articleTitle(_ url: String) -> String? {
        guard let r = url.range(of: "/wiki/") else { return nil }
        let raw = String(url[r.upperBound...])
        guard !raw.isEmpty, let decoded = raw.removingPercentEncoding else { return nil }
        return decoded.replacingOccurrences(of: "_", with: " ")
    }

    /// The Action API's plain-text extract from its JSON answer (formatversion 2).
    static func extract(_ body: String) -> String? {
        guard let root = object(body), let page = root.obj("query")?.objs("pages").first, let x = page["extract"] as? String,
              !x.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        return x
    }

    /// The extract request for an article title.
    static func extractUrl(_ title: String, api: String = wikipediaApi) -> URL? {
        url(api, [("action", "query"), ("prop", "extracts"), ("explaintext", "1"), ("exsectionformat", "wiki"), ("redirects", "1"),
                  ("titles", title), ("format", "json"), ("formatversion", "2")])
    }

    /// A heading path and the text under it.
    struct Section: Hashable {
        var h2: String
        var h3: String?
        var text: String
    }

    /// Splits a plain-text extract ("== Production ==" headings) into sections with their text.
    static func sections(_ extract: String) -> [Section] {
        var out: [Section] = []
        var h2 = ""
        var h3: String?
        var buf = ""
        func flush() {
            let t = buf.trimmingCharacters(in: .whitespacesAndNewlines)
            if !t.isEmpty && !h2.isEmpty { out.append(Section(h2: h2, h3: h3, text: t)) }
            buf = ""
        }
        for line in extract.components(separatedBy: "\n") {
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            if let g = groups(trimmed, #"^(={2,4})\s*(.+?)\s*\1\s*$"#), let eq = g[1], let name = g[2] {
                flush()
                if eq.count == 2 { h2 = name; h3 = nil } else { h3 = name }
            } else {
                buf += line + "\n"
            }
        }
        flush()
        return out
    }

    private static let skip: Set<String> = ["plot", "synopsis", "premise", "cast", "see also", "references", "notes", "external links",
                                            "further reading", "bibliography", "sources", "citations", "footnotes", "episodes"]

    /// Which magazine section a heading belongs to (the subheading first, then its section); nil to leave it out.
    static func categoryOf(_ h2: String, _ h3: String?) -> FrameCategory? {
        func of(_ h: String) -> FrameCategory? {
            let s = h.lowercased()
            func any(_ words: [String]) -> Bool { words.contains { s.contains($0) } }
            if skip.contains(s) { return nil }
            if any(["historical accuracy", "scientific accuracy", "accuracy", "historical basis", "historical context", "real-life", "real life", "factual basis", "science"]) { return .factOrFiction }
            if any(["easter egg", "homage", "allusion", "cultural reference", "in-joke", "intertextual"]) { return .hiddenInPlainSight }
            if any(["theme", "analysis", "interpretation", "symbolism", "style", "motif"]) { return .lookAgain }
            if any(["music", "soundtrack", "score", "visual effect", "special effect", "effects", "cinematography", "sound design", "animation"]) { return .soundAndVision }
            if any(["location", "setting", "production design", "set design", "costume", "design"]) { return .worldOfTheFilm }
            if any(["casting"]) { return .people }
            if any(["reception", "critical response", "box office", "accolade", "award", "legacy", "influence", "impact", "audience response"]) { return .legacy }
            if any(["development", "production", "filming", "photography", "writing", "screenplay", "pre-production", "post-production", "conception", "origins"]) { return .behindTheScenes }
            return nil
        }
        if skip.contains(h2.lowercased()) { return nil }
        if let h = h3, let c = of(h) { return c }
        return of(h2)
    }

    private static let sentenceEnd = #"(?<=[.!?]["”’)]?)\s+(?=[A-Z“"(])"#

    private static func clean(_ s: String) -> String { replace(s, #"\s+"#, with: " ").trimmingCharacters(in: .whitespaces) }

    /// The first sentences of `text` up to about `max` characters, ending at a sentence end (never mid-sentence).
    static func trimToSentences(_ text: String, max: Int = 620) -> String {
        let para = text.components(separatedBy: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.joined(separator: " ")
        if para.count <= max { return para }
        var sb = ""
        for p in split(para, sentenceEnd) {
            if !sb.isEmpty && sb.count + p.count + 1 > max { break }
            if !sb.isEmpty { sb += " " }
            sb += p
        }
        return sb
    }

    /// The first sentence, or the first two when the first is short: the story's opening line.
    static func hook(_ text: String) -> String {
        let parts = split(text, sentenceEnd)
        let one = parts[0]
        if one.count < 80 && parts.count > 1 && one.count + parts[1].count < 240 { return "\(one) \(parts[1])" }
        return one
    }

    private static func anchor(_ h: String) -> String { h.replacingOccurrences(of: " ", with: "_") }

    /// The Plot section's last one or two paragraphs: how it ends, in the article's words.
    static func ending(_ sections: [Section]) -> FrameStory? {
        let plot = sections.filter { ["plot", "synopsis", "plot summary", "story"].contains($0.h2.lowercased()) }
        let paras = plot.flatMap { $0.text.components(separatedBy: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.filter { $0.count > 40 } }
        guard let head = plot.first, let last = paras.last else { return nil }
        let two = paras.suffix(2).joined(separator: "\n")
        let text = two.count <= 1400 ? two : (last.count <= 1400 ? last : trimToSentences(last, max: 1400))
        return FrameStory(category: .legacy, heading: head.h2, text: text, anchor: anchor(head.h2))
    }

    /// Each Themes / Analysis / Interpretation section (not only the fullest), for After the Credits.
    static func interpretations(_ sections: [Section]) -> [FrameStory] {
        sections.filter { categoryOf($0.h2, $0.h3) == .lookAgain && replace($0.text, #"\s+"#, with: " ").count >= 200 }
            .map { s -> FrameStory in let h = s.h3 ?? s.h2; return FrameStory(category: .lookAgain, heading: h, text: trimToSentences(s.text, max: 1400), anchor: anchor(h)) }
            .prefix(4).map { $0 }
    }

    /// A Sequel / Prequel / Future / Follow-up section.
    static func sequel(_ sections: [Section]) -> FrameStory? {
        guard let s = sections.first(where: { s in
            let h = (s.h3 ?? s.h2).lowercased()
            return ["sequel", "prequel", "follow-up", "future", "franchise", "spin-off"].contains { h.contains($0) } && s.text.count >= 120
        }) else { return nil }
        let h = s.h3 ?? s.h2
        return FrameStory(category: .legacy, heading: h, text: trimToSentences(s.text, max: 1400), anchor: anchor(h))
    }

    private static func ymd(_ iso: String) -> (Int, Int, Int)? {
        let p = iso.prefix(10).split(separator: "-")
        guard p.count == 3, let y = Int(p[0]), let m = Int(p[1]), let d = Int(p[2]), (1...12).contains(m), (1...31).contains(d) else { return nil }
        return (y, m, d)
    }

    static let months = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]

    /// "3 September 2021" from "2021-09-03"; the year alone when it can't be read.
    static func longDate(_ iso: String) -> String {
        guard let (y, m, d) = ymd(iso) else { return String(iso.prefix(4)) }
        return "\(d) \(months[m - 1]) \(y)"
    }

    /// A Wikidata date for people: "16 September 2005", or only the year when Wikidata gives 1 January (year precision).
    static func dateLabel(_ iso: String) -> String {
        guard let (y, m, d) = ymd(iso) else { return String(iso.prefix(4)) }
        if m == 1 && d == 1 { return String(y) }
        return longDate(iso)
    }

    /// One story per section kind, the fullest one; at least `minChars` of real text.
    static func stories(_ sections: [Section], minChars: Int = 220) -> [FrameStory] {
        var byCat: [FrameCategory: FrameStory] = [:]
        for s in sections {
            guard let cat = categoryOf(s.h2, s.h3), clean(s.text).count >= minChars else { continue }
            let heading = s.h3 ?? s.h2
            let story = FrameStory(category: cat, heading: heading, text: trimToSentences(s.text, max: 1400), anchor: anchor(heading))
            if let have = byCat[cat] {
                if have.text.count < 300 && story.text.count > have.text.count { byCat[cat] = story }
            } else { byCat[cat] = story }
        }
        return FrameCategory.allCases.compactMap { byCat[$0] }
    }

    /// A critic's words in quotation marks from Reception/Legacy, as the whole real sentence they appear in.
    static func pullQuote(_ sections: [Section]) -> FrameStory? {
        for s in sections where categoryOf(s.h2, s.h3) == .legacy {
            let text = s.text.components(separatedBy: "\n").joined(separator: " ")
            for sentence in split(text, sentenceEnd) {
                if (50...260).contains(sentence.count) && contains(sentence, #"[“"]([^”"]{25,200})[”"]"#) {
                    let heading = s.h3 ?? s.h2
                    return FrameStory(category: .legacy, heading: heading, text: sentence.trimmingCharacters(in: .whitespaces), anchor: anchor(heading))
                }
            }
        }
        return nil
    }

    static func article(_ facts: FrameFacts, extract: String?, cover: String? = nil, musicBrainz: String? = nil, itunes: String? = nil) -> FrameArticle {
        let secs = extract.map(sections) ?? []
        let title = facts.article.flatMap(articleTitle)
        var f = facts
        if let c = cover, !f.basedOn.isEmpty { f.basedOn[0].cover = c }
        var a = FrameArticle(articleTitle: title, articleUrl: facts.article, stories: stories(secs), quote: pullQuote(secs), facts: f,
                             ending: ending(secs), interpretations: interpretations(secs), sequel: sequel(secs))
        var mb = musicBrainzListen(musicBrainz)
        if mb.apple == nil { mb.apple = itunesAlbum(itunes, film: a.filmName, album: f.soundtrack?.name, year: f.soundtrack?.year) }
        a.listen = mb
        return a
    }

    // ---------- the cache file: the services' own answers, parsed again on reading ----------

    static func encode(sparql: String, extract: String?, cover: String?, savedAt: Double, musicBrainz: String? = nil, itunes: String? = nil) -> Data {
        var o: [String: Any] = ["t": savedAt, "s": sparql]
        if let x = extract { o["x"] = x }
        if let c = cover { o["c"] = c }
        if let m = musicBrainz { o["m"] = m }
        if let i = itunes { o["i"] = i }
        return (try? JSONSerialization.data(withJSONObject: o)) ?? Data()
    }

    static func decode(_ data: Data) -> (FrameArticle, Double)? {
        guard let o = (try? JSONSerialization.jsonObject(with: data)) as? JSONObject, let s = o["s"] as? String, let facts = parseFacts(s) else { return nil }
        let a = article(facts, extract: o["x"] as? String, cover: o["c"] as? String, musicBrainz: o["m"] as? String, itunes: o["i"] as? String)
        return (a, o.double("t") ?? 0)
    }
}

/// Fetches and caches Beyond the Frame material: one Wikidata query and, when there is an English article, one
/// Wikipedia request for its plain text (plus, when Wikidata names them, one Open Library and one or two music
/// lookups). Cached a week per IMDb id, so opening a film again costs nothing. Looked up only when a Journal title
/// page or Beyond the Frame opens for an IMDb title; nothing runs in the background.
final class FrameStore {
    static let maxAge: TimeInterval = 7 * 86_400

    /// The app's store (Caches/frame).
    static let shared: FrameStore = {
        let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory
        return FrameStore(dir: caches.appendingPathComponent("frame", isDirectory: true))
    }()

    /// Already-known material for this IMDb id (memory or a fresh disk copy), without the network.
    static func cached(_ imdbId: String) -> FrameArticle? { shared.cached(imdbId) }
    /// The material for this IMDb id: from the cache, else fetched. Nil for ids that aren't IMDb ids.
    static func load(_ imdbId: String) async throws -> FrameArticle? { try await shared.load(imdbId) }

    typealias Fetch = (URL, [String: String]) async throws -> (code: Int, data: Data)

    private let dir: URL?
    private let sparqlEndpoint: String
    private let wikipediaApi: String
    private let openLibrary: String
    private let musicBrainz: String
    private let itunes: String
    private let clock: () -> Date
    private let fetch: Fetch
    private let lock = NSLock()
    private var memory: [String: FrameArticle] = [:]
    private var running: [String: Task<FrameArticle?, Error>] = [:]

    init(dir: URL?, sparqlEndpoint: String = WikidataQuery.endpoint, wikipediaApi: String = FrameParsing.wikipediaApi,
         openLibrary: String = "https://openlibrary.org", musicBrainz: String = "https://musicbrainz.org", itunes: String = "https://itunes.apple.com",
         clock: @escaping () -> Date = { Date() }, fetch: Fetch? = nil) {
        self.dir = dir
        self.sparqlEndpoint = sparqlEndpoint
        self.wikipediaApi = wikipediaApi
        self.openLibrary = openLibrary
        self.musicBrainz = musicBrainz
        self.itunes = itunes
        self.clock = clock
        if let f = fetch {
            self.fetch = f
        } else {
            // Wikimedia hosts get the descriptive agent from HTTP.send; MusicBrainz asks for one too (set per request).
            self.fetch = { url, headers in
                let r = try await HTTP.send(url, headers: headers, timeout: 30)
                return (code: r.code, data: r.data)
            }
        }
    }

    // "frame3_": the same version as Android's cache files (connections, subjects, settings, releases, filming dates).
    private func file(_ id: String) -> URL? { dir?.appendingPathComponent("frame3_\(id).json") }

    func cached(_ imdbId: String) -> FrameArticle? {
        lock.lock()
        if let m = memory[imdbId] { lock.unlock(); return m }
        lock.unlock()
        guard FrameParsing.isImdb(imdbId), let f = file(imdbId), let d = try? Data(contentsOf: f), let (a, t) = FrameParsing.decode(d) else { return nil }
        let age = clock().timeIntervalSince1970 - t
        guard age >= 0 && age < FrameStore.maxAge else { return nil }
        lock.lock(); memory[imdbId] = a; lock.unlock()
        return a
    }

    func load(_ imdbId: String) async throws -> FrameArticle? {
        if let c = cached(imdbId) { return c }
        guard FrameParsing.isImdb(imdbId) else { return nil }
        // The title page's teaser, Before You Watch and the page itself may ask at once: one lookup serves them all.
        let (task, mine) = runningTask(imdbId)
        defer { if mine { finished(imdbId) } }
        return try await task.value
    }

    /// The lookup already running for this id, or a new one (true when this call started it).
    private func runningTask(_ imdbId: String) -> (Task<FrameArticle?, Error>, Bool) {
        lock.lock(); defer { lock.unlock() }
        if let t = running[imdbId] { return (t, false) }
        let task = Task.detached(priority: .userInitiated) { try await self.fetchAll(imdbId) }
        running[imdbId] = task
        return (task, true)
    }

    private func finished(_ imdbId: String) { lock.lock(); running[imdbId] = nil; lock.unlock() }

    private func remember(_ imdbId: String, _ a: FrameArticle) { lock.lock(); memory[imdbId] = a; lock.unlock() }

    private func get(_ url: URL, _ accept: String, extra: [String: String] = [:]) async throws -> String {
        var headers = extra
        headers["Accept"] = accept
        let r = try await fetch(url, headers)
        guard (200...299).contains(r.code) else { throw DipashError.message("Wikipedia error (\(r.code))") }
        return String(decoding: r.data, as: UTF8.self)
    }

    private func fetchAll(_ imdbId: String) async throws -> FrameArticle? {
        guard let query = FrameParsing.factsQuery(imdbId), let qurl = FrameParsing.url(sparqlEndpoint, [("query", query), ("format", "json")]) else { return nil }
        let sparql = try await get(qurl, "application/sparql-results+json")
        guard let facts = FrameParsing.parseFacts(sparql) else { throw DipashError.message("Wikidata gave an answer Dipash can't read.") }
        var extract: String?
        if let title = facts.article.flatMap(FrameParsing.articleTitle), let u = FrameParsing.extractUrl(title, api: wikipediaApi) {
            extract = (try? await get(u, "application/json")).flatMap(FrameParsing.extract)
        }
        // The book's cover from Open Library (open, no key): one small request for a work id, none for an edition id.
        var cover: String?
        if let olid = facts.basedOn.first?.openLibrary {
            var json: String?
            if olid.hasSuffix("W"), let u = URL(string: "\(openLibrary)/works/\(olid).json") { json = try? await get(u, "application/json") }
            cover = FrameParsing.openLibraryCover(olid, workJson: json)
        }
        // Exact album pages for the Listen links: MusicBrainz's own links for the soundtrack (open, no key), then Apple's
        // public search for the album when MusicBrainz has no Apple Music link. Only the album's or film's name is sent.
        var mb: String?
        if let id = facts.soundtrack?.musicBrainz,
           let u = URL(string: "\(musicBrainz)/ws/2/release?release-group=\(id)&inc=url-rels&fmt=json&limit=25") {
            mb = try? await get(u, "application/json", extra: ["User-Agent": HTTP.wikimediaUserAgent])
        }
        var it: String?
        let film = FrameParsing.article(facts, extract: nil).filmName
        if FrameParsing.musicBrainzListen(mb).apple == nil, let term = facts.soundtrack?.name ?? film.map({ "\($0) soundtrack" }),
           let u = FrameParsing.url("\(itunes)/search", [("term", term), ("entity", "album"), ("media", "music"), ("limit", "10")]) {
            it = try? await get(u, "application/json")
        }
        let article = FrameParsing.article(facts, extract: extract, cover: cover, musicBrainz: mb, itunes: it)
        remember(imdbId, article)
        if let f = file(imdbId) {
            try? FileManager.default.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true)
            try? FrameParsing.encode(sparql: sparql, extract: extract, cover: cover, savedAt: clock().timeIntervalSince1970, musicBrainz: mb, itunes: it)
                .write(to: f, options: .atomic)
        }
        return article
    }
}
