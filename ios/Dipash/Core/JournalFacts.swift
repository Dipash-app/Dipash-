import Foundation

/*
 * Cinema Journal facts built only from data already fetched (Wikidata, Wikipedia, TMDB): Beyond the Frame's timeline,
 * Director's Signature, After the Credits and the title page's Before You Watch. Nothing is guessed: a line with no
 * real value is left out. Android: core/data/metadata/JournalFacts.kt and Tmdb.signature.
 */

/// One dated point in a film's life. `date` is yyyy-MM-dd (Jan 1 or Dec 31 when only the year is known; `dateText`
/// is then the year).
struct Milestone: Hashable, Identifiable {
    var date: String
    var dateText: String
    var label: String
    /// The magazine section whose passage opens under it, if the article has one.
    var category: FrameCategory? = nil
    var image: String? = nil
    var link: String? = nil
    var year: Int { Int(date.prefix(4)) ?? 0 }
    var id: String { label }
}

enum Timeline {
    /// The smallest number of dated points worth a timeline.
    static let minPoints = 3

    /// A year with no day sorts at its start, or at its end for things that come after a release (awards, sequels).
    private static func yearOnly(_ y: Int, late: Bool = false) -> String { String(format: late ? "%04d-12-31" : "%04d-01-01", y) }

    static func country(_ code: String) -> String {
        let n = Locale(identifier: "en").localizedString(forRegionCode: code) ?? ""
        return n.isEmpty ? code : n
    }

    /// The film's dated milestones, oldest first, or empty when there are fewer than `minPoints`.
    static func build(_ a: FrameArticle?, releases: [TmdbRelease], still: (Int) -> String? = { _ in nil }) -> [Milestone] {
        let f = a?.facts
        var out: [Milestone] = []
        if let w = f?.basedOn.first, let y = w.year {
            out.append(Milestone(date: yearOnly(y), dateText: String(y), label: "\(w.name) is published" + (w.authors.first.map { " (\($0.name))" } ?? ""),
                                 category: nil, image: w.cover ?? w.image, link: w.openLibraryUrl ?? w.wiki))
        }
        if let d = f?.filmingStart { out.append(Milestone(date: d, dateText: FrameParsing.dateLabel(d), label: "Filming begins", category: .behindTheScenes)) }
        if let d = f?.filmingEnd { out.append(Milestone(date: d, dateText: FrameParsing.dateLabel(d), label: "Filming wraps", category: .behindTheScenes)) }
        // Premieres: TMDB's festival notes first, else Wikidata's first dated release with its place.
        func earliest(_ list: [TmdbRelease]) -> TmdbRelease? { list.enumerated().min { $0.element.date != $1.element.date ? $0.element.date < $1.element.date : $0.offset < $1.offset }?.element }
        let premiere = earliest(releases.filter { $0.type == 1 })
        let cinemas = earliest(releases.filter { $0.type == 3 || $0.type == 2 })
        if let p = premiere {
            out.append(Milestone(date: p.date, dateText: FrameParsing.longDate(p.date), label: p.note.map { "Premieres at \($0)" } ?? "World premiere in \(country(p.country))", category: .legacy))
        }
        if let c = cinemas, premiere == nil || c.date != premiere!.date {
            out.append(Milestone(date: c.date, dateText: FrameParsing.longDate(c.date), label: "Opens in cinemas in \(country(c.country))", category: .legacy))
        }
        if premiere == nil && cinemas == nil, let r = f?.releases.first {
            out.append(Milestone(date: r.date, dateText: FrameParsing.dateLabel(r.date), label: "First released" + (r.place.map { " in \($0)" } ?? ""), category: .legacy))
        }
        if let s = f?.soundtrack, let y = s.year {
            out.append(Milestone(date: yearOnly(y, late: true), dateText: String(y), label: "The soundtrack album \(s.name) is released", category: .soundAndVision, image: s.cover, link: s.page))
        }
        // Awards: one point per ceremony, with how many it won there.
        var order: [String] = []
        var groups: [String: [FrameAward]] = [:]
        for aw in (f?.awards ?? []) where aw.year != nil {
            let k = aw.ceremony ?? String(aw.year!)
            if groups[k] == nil { order.append(k) }
            groups[k, default: []].append(aw)
        }
        let ceremonies = order.compactMap { groups[$0] }.enumerated()
            .sorted { ($0.element[0].year ?? 0, $0.offset) < ($1.element[0].year ?? 0, $1.offset) }.map(\.element).prefix(4)
        for g in ceremonies {
            let aw = g[0]
            let what = g.count == 1 ? "Wins the \(aw.name)" : "Wins \(g.count) awards, including the \(aw.name)"
            out.append(Milestone(date: yearOnly(aw.year!, late: true), dateText: String(aw.year!), label: what + (aw.ceremony.map { " at the \($0)" } ?? ""),
                                 category: .legacy, image: nil, link: aw.wiki))
        }
        for n in f?.followedBy ?? [] {
            if let y = n.year { out.append(Milestone(date: yearOnly(y, late: true), dateText: String(y), label: "Followed by \(n.name)", category: nil, image: nil, link: n.wiki)) }
        }
        var seen = Set<String>()
        let sorted = out.filter { seen.insert($0.label).inserted }.enumerated()
            .sorted { $0.element.date != $1.element.date ? $0.element.date < $1.element.date : $0.offset < $1.offset }.map(\.element)
        let withStills = sorted.enumerated().map { i, m -> Milestone in
            var m = m
            if m.image == nil && m.category != nil { m.image = still(i) }
            return m
        }
        return withStills.count >= minPoints ? withStills : []
    }
}

/// Before You Watch: spoiler-free facts for a film not watched yet.
struct BeforeYouWatch: Hashable {
    var runtimeMinutes: Int?
    /// "10:42 pm" if started now.
    var endsAround: String?
    var certification: String?
    var advice: String?
    var mood: [String]
    var ratings: String?
    /// "Part 2 of 3 in The Island Trilogy" and the film it begins with (to open), when it isn't the first.
    var collection: String?
    var startWith: Title?
    var basedOn: String?
    var subject: String?
    var language: String?
    var style: String?

    /// Worth a card only with a few real lines.
    var worthShowing: Bool {
        let lines: [Any?] = [runtimeMinutes, certification, ratings, collection, basedOn, subject, language, style]
        return lines.compactMap { $0 }.count + (mood.isEmpty ? 0 : 1) >= 3
    }

    /// "2h 4m", "124 min", "1 h" → minutes.
    static func minutes(_ runtime: String?) -> Int? {
        guard let r = runtime?.trimmingCharacters(in: .whitespaces).lowercased(), !r.isEmpty else { return nil }
        if let g = FrameParsing.groups(r, #"^(\d+)\s*min"#), let m = g[1].flatMap({ Int($0) }) { return m > 0 ? m : nil }
        guard let g = FrameParsing.groups(r, #"^(?:(\d+)\s*h)?\s*(?:(\d+)\s*m)?$"#) else { return nil }
        let total = (g[1].flatMap { Int($0) } ?? 0) * 60 + (g[2].flatMap { Int($0) } ?? 0)
        return total > 0 ? total : nil
    }

    /// The language's English name ("Scottish Gaelic" for "gd"); nil for none, "xx" (no language) or an unknown code.
    static func languageName(_ code: String?) -> String? {
        guard let c = code?.trimmingCharacters(in: .whitespaces), !c.isEmpty, c != "xx",
              let n = Locale(identifier: "en").localizedString(forLanguageCode: c), !n.isEmpty, n != c else { return nil }
        return n
    }

    static func build(
        title: Title,
        runtime: String?,
        certification: ContentRating?,
        keywords: [TmdbKeyword],
        originalLanguage: String?,
        collection: TitleCollection?,
        selfTmdbId: Int?,
        ratings: [ExternalRating],
        frame: FrameArticle?,
        signature: DirectorSignature?,
        now: Date = Date(),
        timeZone: TimeZone = .current
    ) -> BeforeYouWatch {
        let mins = minutes(runtime)
        var ends: String?
        if let m = mins {
            let f = DateFormatter()
            f.locale = Locale(identifier: "en_US_POSIX")
            f.timeZone = timeZone
            f.dateFormat = "h:mm a"
            ends = f.string(from: now.addingTimeInterval(TimeInterval(m * 60))).lowercased()
        }
        let col = collection.flatMap { $0.parts.count > 1 ? $0 : nil }
        let parts = col?.parts ?? []
        let index = parts.firstIndex { p in (selfTmdbId != nil && Tmdb.parseTitleId(p.id)?.1 == selfTmdbId) || p.id == title.id }
        let colLine = (col != nil && index != nil) ? "Part \(index! + 1) of \(parts.count) in \(col!.name)" : nil
        let startWith = (index ?? 0) > 0 ? parts.first : nil
        let work = frame?.facts.basedOn.first
        let basedOn = work.map { w in w.name + (w.year.map { " (\($0))" } ?? "") + (w.authors.first.map { " by \($0.name)" } ?? "") }
        var seen = Set<String>()
        let mood = (title.genres + keywords.map(\.name)).map { $0.lowercased() }.filter { seen.insert($0).inserted }.prefix(8).map { $0 }
        var scores: String? = ratings.prefix(3).map { "\($0.source.label) \($0.display)" }.joined(separator: " · ")
        if scores?.isEmpty ?? true { scores = title.rating.map { String(format: "%.1f", $0) + " on Cinemeta" } }
        let reasons = certification?.reasons ?? []
        return BeforeYouWatch(
            runtimeMinutes: mins, endsAround: ends, certification: certification?.code,
            advice: reasons.isEmpty ? nil : reasons.joined(separator: " · "),
            mood: mood, ratings: scores, collection: colLine, startWith: startWith, basedOn: basedOn,
            subject: frame?.facts.subjects.first, language: languageName(originalLanguage), style: signature?.styleLine(selfTmdbId)
        )
    }
}

/// A count of something ("Drama", 3).
struct NameCount: Hashable {
    var name: String
    var count: Int
}

/// A person who worked with a director on two or more of their films.
struct Collaborator: Hashable, Identifiable {
    var id: Int
    var name: String
    var role: String
    var photo: String?
    var films: Int
}

/// A director's signature, counted from TMDB: their films as director (released ones), the years, the genres and
/// keywords that come back most, who keeps working with them, and the average TMDB score. Statistics only, no prose.
struct DirectorSignature: Hashable {
    var id: Int
    var name: String
    var films: [Title]
    var firstYear: Int?
    var lastYear: Int?
    var genres: [NameCount]
    var keywords: [NameCount]
    var collaborators: [Collaborator]
    var averageRating: Double?
    var stills: [String]

    /// The surname (the last word), or the whole name.
    var surname: String {
        let last = name.split(separator: " ").last.map(String.init) ?? ""
        return last.isEmpty ? name : last
    }

    /// "Mara Quinn's 7th film · mostly drama and thriller · since 2009": only what the numbers say.
    func styleLine(_ currentTmdbId: Int?) -> String? {
        guard films.count >= 2 else { return nil }
        let sorted = films.enumerated().sorted { ($0.element.year ?? "9999", $0.offset) < ($1.element.year ?? "9999", $1.offset) }.map(\.element)
        let index = currentTmdbId.flatMap { id in sorted.firstIndex { Tmdb.parseTitleId($0.id)?.1 == id } }
        let nth = index.map { "\(surname)'s \(DirectorSignature.ordinal($0 + 1)) film" } ?? "\(films.count) films as director"
        let g = genres.prefix(2).map { $0.name.lowercased() }
        let parts = [nth, g.isEmpty ? nil : "mostly " + g.joined(separator: " and "), firstYear.map { "since \($0)" }].compactMap { $0 }
        return parts.joined(separator: " · ")
    }

    static func ordinal(_ n: Int) -> String {
        let suffix: String
        if (11...13).contains(n % 100) { suffix = "th" }
        else {
            switch n % 10 { case 1: suffix = "st"; case 2: suffix = "nd"; case 3: suffix = "rd"; default: suffix = "th" }
        }
        return "\(n)\(suffix)"
    }

    private static func s(_ o: JSONObject, _ k: String) -> String? {
        guard let v = o.str(k)?.trimmingCharacters(in: .whitespaces), !v.isEmpty, v != "null" else { return nil }
        return v
    }

    /// Films they directed that are already out (a person's combined_credits).
    static func directedFilms(_ credits: JSONObject, today: String) -> [JSONObject] {
        var seen = Set<String>()
        return credits.objs("crew").filter { c in
            s(c, "job") == "Director" && s(c, "media_type") == "movie" && (s(c, "release_date") ?? "9999") <= today && seen.insert(s(c, "id") ?? "").inserted
        }
    }

    /// Counts, most first; ties keep the order they were first seen in.
    private static func counted(_ names: [String]) -> [NameCount] {
        var order: [String] = []
        var n: [String: Int] = [:]
        for x in names { if n[x] == nil { order.append(x) }; n[x, default: 0] += 1 }
        return order.enumerated().map { (i: $0.offset, c: NameCount(name: $0.element, count: n[$0.element] ?? 0)) }
            .sorted { $0.c.count != $1.c.count ? $0.c.count > $1.c.count : $0.i < $1.i }.map(\.c)
    }

    /// The signature from a person's combined_credits and, optionally, some of their films' details (pure, tested).
    static func build(personId: Int, name: String, credits: JSONObject, details: [JSONObject], today: String) -> DirectorSignature {
        let films = directedFilms(credits, today: today)
        var genreNames: [Int: String] = [:]
        for (n, id) in Browse.tmdbGenres(.movie) where genreNames[id] == nil { genreNames[id] = n }
        let genres = counted(films.flatMap { f in (f["genre_ids"] as? [Any] ?? []).compactMap { ($0 as? NSNumber)?.intValue }.compactMap { genreNames[$0] } })
        let years = films.compactMap { s($0, "release_date").flatMap { Int($0.prefix(4)) } }
        let rated = films.filter { ($0.int("vote_count") ?? 0) >= 50 }.compactMap { $0.double("vote_average") }
        let keywords = counted(details.flatMap { d -> [String] in
            var seen = Set<String>()
            return DejaVu.parseKeywords(d).map(\.name).filter { seen.insert($0).inserted }
        }).filter { $0.count >= 2 }.prefix(8).map { $0 }
        // Who keeps coming back: top-billed actors and the composer, cinematographer, editor and writers.
        struct Credit { var id: Int; var name: String; var role: String; var photo: String? }
        let perFilm: [[Credit]] = details.map { d in
            let c = d.obj("credits") ?? [:]
            let cast = c.objs("cast").prefix(10).compactMap { o -> Credit? in
                guard let id = o.int("id"), let n = s(o, "name") else { return nil }
                return Credit(id: id, name: n, role: "Actor", photo: Tmdb.image(s(o, "profile_path"), "w185"))
            }
            let crew = c.objs("crew").compactMap { o -> Credit? in
                let role: String
                switch s(o, "job") {
                case "Original Music Composer", "Music": role = "Music"
                case "Director of Photography": role = "Cinematography"
                case "Editor": role = "Editing"
                case "Screenplay", "Writer": role = "Writing"
                default: return nil
                }
                guard let id = o.int("id"), let n = s(o, "name") else { return nil }
                return Credit(id: id, name: n, role: role, photo: Tmdb.image(s(o, "profile_path"), "w185"))
            }
            var seen = Set<String>()
            return (cast + crew).filter { $0.id != personId && seen.insert("\($0.id)|\($0.role)").inserted }
        }
        var order: [String] = []
        var byKey: [String: [Credit]] = [:]
        for c in perFilm.flatMap({ $0 }) {
            let k = "\(c.id)|\(c.role)"
            if byKey[k] == nil { order.append(k) }
            byKey[k, default: []].append(c)
        }
        var seenPerson = Set<Int>()
        let collaborators = order.compactMap { k -> Collaborator? in
            guard let list = byKey[k], list.count >= 2 else { return nil }
            return Collaborator(id: list[0].id, name: list[0].name, role: list[0].role, photo: list.lazy.compactMap(\.photo).first, films: list.count)
        }.enumerated().sorted { a, b in
            if a.element.films != b.element.films { return a.element.films > b.element.films }
            let aa = a.element.role != "Actor", ba = b.element.role != "Actor"
            if aa != ba { return !aa }
            return a.offset < b.offset
        }.map(\.element).filter { seenPerson.insert($0.id).inserted }.prefix(10).map { $0 }
        let titles = films.enumerated().sorted { (s($0.element, "release_date") ?? "", $0.offset) < (s($1.element, "release_date") ?? "", $1.offset) }
            .map(\.element).compactMap { f -> Title? in
                guard let id = f.int("id"), let n = s(f, "title") else { return nil }
                return Title(id: Tmdb.tmdbTitleId(.movie, id), type: .movie, name: n, poster: Tmdb.image(s(f, "poster_path"), "w342"),
                             background: Tmdb.image(s(f, "backdrop_path"), "w1280"), year: s(f, "release_date").map { String($0.prefix(4)) },
                             rating: f.double("vote_average"))
            }
        let stills = films.enumerated().sorted { ($0.element.double("popularity") ?? 0, -$0.offset) > ($1.element.double("popularity") ?? 0, -$1.offset) }
            .map(\.element).compactMap { Tmdb.image(s($0, "backdrop_path"), "w1280") }.prefix(6).map { $0 }
        return DirectorSignature(
            id: personId, name: name, films: titles, firstYear: years.min(), lastYear: years.max(), genres: Array(genres.prefix(5)),
            keywords: keywords, collaborators: collaborators, averageRating: rated.isEmpty ? nil : rated.reduce(0, +) / Double(rated.count), stills: stills
        )
    }
}

/// What After the Credits has to show for a film: the ending, interpretations, what came next.
struct AfterCredits: Hashable {
    var ending: FrameStory?
    var interpretations: [FrameStory]
    var sequel: FrameStory?
    var follows: [FrameFilm]
    var followedBy: [FrameFilm]

    /// Nil when there is nothing. A sequel section already shown as the legacy story is not repeated.
    static func from(_ a: FrameArticle, legacyAnchor: String?) -> AfterCredits? {
        let sequel = a.sequel.flatMap { $0.anchor == legacyAnchor ? nil : $0 }
        let after = AfterCredits(ending: a.ending, interpretations: a.interpretations, sequel: sequel, follows: a.facts.follows, followedBy: a.facts.followedBy)
        let any = after.ending != nil || !after.interpretations.isEmpty || after.sequel != nil || !after.follows.isEmpty || !after.followedBy.isEmpty
        return any ? after : nil
    }

    /// "How it ends, 2 readings of it, what came next." for the spoiler warning.
    var teaser: String {
        var bits: [String] = []
        if ending != nil { bits.append("how it ends") }
        if !interpretations.isEmpty { bits.append("\(interpretations.count) reading\(interpretations.count == 1 ? "" : "s") of it") }
        if sequel != nil || !followedBy.isEmpty { bits.append("what came next") }
        let s = bits.joined(separator: ", ")
        guard let f = s.first else { return "Where the story goes." }
        return f.uppercased() + s.dropFirst() + "."
    }
}

/// The composer for the music card: TMDB's full credits first, then the page's crew, then Wikidata (id or 0).
enum FrameComposer {
    static func pick(_ t: TmdbFrame?, crew: [Person], wikidata: FramePerson?) -> Person? {
        if let p = t?.composers.first { return p }
        if let p = crew.first(where: { ($0.role ?? "").contains("Composer") || $0.role == "Music" }) { return p }
        return wikidata.map { Person(id: $0.tmdbId ?? 0, name: $0.name, role: "Music", photo: $0.image) }
    }

    /// The credit's own picture, else the person's TMDB profile (asked once, by id), else the matching Commons photo.
    static func photo(_ base: Person, wikidata: FramePerson?, profile: (Int) async -> String?) async -> String? {
        if let p = base.photo { return p }
        if base.id > 0, let p = await profile(base.id) { return p }
        guard let w = wikidata, w.name.lowercased() == base.name.lowercased() || (w.tmdbId != nil && w.tmdbId == base.id) else { return nil }
        return w.image
    }

    /// "Dario Marianelli" → "DM"; one name → its first letter.
    static func initials(_ name: String) -> String {
        let w = name.split(whereSeparator: { $0 == " " || $0 == "-" }).filter { $0.first?.isLetter == true }
        if w.count >= 2 { return "\(w.first!.first!)\(w.last!.first!)".uppercased() }
        return w.first.map { String($0.prefix(1)).uppercased() } ?? ""
    }
}

// ---------- Beyond the Frame: what the page shows, in order, with chapter numbers ----------

/// A money figure and where it comes from ("TMDB" or "Wikidata").
struct FrameFigure: Hashable {
    var money: FrameMoney
    var source: String
}

/// A film worth seeing next, with the real reason it's here ("Also directed by …").
struct FrameNextLink: Hashable {
    var title: Title
    var reason: String
}

/// One block of the Beyond the Frame page.
enum FrameBlock {
    case contents([String])
    case lead(FrameStory)
    case still(String)
    case money(budget: FrameFigure?, gross: FrameFigure?, year: Int?)
    case people(FrameStory?, [Person])
    case signature(DirectorSignature)
    case sound(FrameStory?, composer: Person?, album: FrameAlbum?, listen: [ListenLink])
    case book(FrameWork)
    case world(FrameStory?, [FramePlace])
    case timeline([Milestone])
    case story(FrameStory, panel: Bool)
    case making([TmdbMakingOf])
    case moment(still: String, quote: FrameStory)
    case quote(FrameStory)
    case verdict([ExternalRating])
    case review(TmdbReview)
    case honours([FrameAward], nominations: Int)
    case after(AfterCredits)
    case collection(TitleCollection)
    case companies([TmdbCompany])
    case keywords([TmdbKeyword])
    case links([FrameNextLink])
    case credit
}

struct FramePlanItem: Identifiable {
    var id: String
    /// "03 / THE MONEY": the chapter number of a numbered block.
    var chapter: Int?
    var block: FrameBlock
}

/// The page's blocks in Android's order; a block with nothing real is left out, and chapters are numbered as they come.
enum FramePlan {
    struct Input {
        var article: FrameArticle
        var tmdb: TmdbFrame? = nil
        var stills: [String] = []
        var signature: DirectorSignature? = nil
        var composer: Person? = nil
        var ratings: [ExternalRating] = []
        var collection: TitleCollection? = nil
        var links: [FrameNextLink] = []
        var name: String
        var year: Int? = nil
    }

    static func build(_ i: Input) -> [FramePlanItem] {
        let a = i.article
        let f = a.facts
        let t = i.tmdb
        var out: [FramePlanItem] = []
        var chapter = 0
        func add(_ id: String, _ b: FrameBlock, numbered: Bool = true) {
            if numbered { chapter += 1 }
            out.append(FramePlanItem(id: id, chapter: numbered ? chapter : nil, block: b))
        }
        var story: [FrameCategory: FrameStory] = [:]
        for s in a.stories where story[s.category] == nil { story[s.category] = s }
        var used = Set<FrameCategory>()
        func take(_ c: FrameCategory) -> FrameStory? { if let s = story[c] { used.insert(c); return s }; return nil }
        var still = 1
        func nextStill() -> String? { defer { still += 1 }; return still < i.stills.count ? i.stills[still] : nil }
        let after = AfterCredits.from(a, legacyAnchor: story[.legacy]?.anchor)
        // Interpretations can give the ending away, so with After the Credits they live only there.
        if let af = after, !af.interpretations.isEmpty { used.insert(.lookAgain) }
        add("contents", .contents(a.stories.filter { !used.contains($0.category) }.map(\.category.title) + (after != nil ? ["After the credits"] : [])), numbered: false)
        if let s = take(.behindTheScenes) ?? a.stories.first { used.insert(s.category); add("lead", .lead(s)) }
        if let img = nextStill() { add("still1", .still(img), numbered: false) }
        let budget = t?.budget.map { FrameFigure(money: FrameMoney(amount: Double($0), currency: "USD"), source: "TMDB") } ?? f.budget.map { FrameFigure(money: $0, source: "Wikidata") }
        let gross = t?.revenue.map { FrameFigure(money: FrameMoney(amount: Double($0), currency: "USD"), source: "TMDB") } ?? f.boxOffice.map { FrameFigure(money: $0, source: "Wikidata") }
        if budget != nil || gross != nil { add("money", .money(budget: budget, gross: gross, year: t?.year ?? i.year)) }
        let crew = Tmdb.makers((t?.crew ?? []).filter { $0.photo != nil || $0.role != nil })
        if !crew.isEmpty || story[.people] != nil { add("people", .people(take(.people), crew)) }
        if let sig = i.signature, sig.films.count >= 2 { add("signature", .signature(sig)) }
        if story[.soundAndVision] != nil || f.soundtrack != nil || i.composer != nil {
            add("sound", .sound(take(.soundAndVision), composer: i.composer, album: f.soundtrack,
                                listen: FrameParsing.listenLinks(a.listen, query: f.soundtrack?.name ?? "\(i.name) soundtrack")))
        }
        if let img = nextStill() { add("still2", .still(img), numbered: false) }
        if let w = f.basedOn.first { add("book", .book(w)) }
        if !f.places.isEmpty || story[.worldOfTheFilm] != nil { add("world", .world(take(.worldOfTheFilm), f.places)) }
        let rest = Array(i.stills.dropFirst())
        let timeline = Timeline.build(a, releases: t?.releases ?? []) { n in rest.isEmpty ? nil : rest[n % rest.count] }
        if !timeline.isEmpty { add("timeline", .timeline(timeline)) }
        for (n, c) in [FrameCategory.factOrFiction, .hiddenInPlainSight, .lookAgain].enumerated() where !used.contains(c) {
            if let s = take(c) { add("story-\(c.rawValue)", .story(s, panel: n % 2 == 0)) }
        }
        if let m = t?.makingOf, !m.isEmpty { add("making", .making(m)) }
        let moment = nextStill()
        if let q = a.quote {
            if let img = moment { add("moment", .moment(still: img, quote: q), numbered: false) } else { add("quote", .quote(q), numbered: false) }
        } else if let img = moment { add("still3", .still(img), numbered: false) }
        if let s = take(.legacy) { add("legacy", .story(s, panel: false)) }
        if !i.ratings.isEmpty { add("verdict", .verdict(i.ratings)) }
        if let r = t?.reviews.first { add("review", .review(r), numbered: false) }
        if !f.awards.isEmpty { add("honours", .honours(f.awards, nominations: f.nominations)) }
        if let af = after { add("after", .after(af)) }
        if let col = i.collection, col.parts.count > 1 { add("collection", .collection(col), numbered: false) }
        if let c = t?.companies, !c.isEmpty { add("companies", .companies(c)) }
        if let k = t?.keywords, !k.isEmpty { add("keywords", .keywords(k)) }
        if !i.links.isEmpty { add("links", .links(i.links)) }
        add("credit", .credit, numbered: false)
        return out
    }
}
