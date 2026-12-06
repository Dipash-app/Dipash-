import Foundation

/// A subtitle found online. Either `url` is ready, or `fileId` is exchanged for one (OpenSubtitles).
struct SubtitleResult: Hashable, Identifiable {
    var label: String
    var lang: String?
    var source: String
    var url: String?
    var fileId: Int64?
    var downloads = 0
    var id: String { "\(source)|\(url ?? "")|\(fileId ?? 0)|\(label)" }
}

enum SubLang {
    static let three: [String: String] = [
        "eng": "en", "hin": "hi", "tam": "ta", "tel": "te", "mal": "ml", "kan": "kn", "ben": "bn", "mar": "mr", "guj": "gu", "pan": "pa",
        "urd": "ur", "spa": "es", "fre": "fr", "fra": "fr", "ger": "de", "deu": "de", "ita": "it", "por": "pt", "pob": "pt", "rus": "ru",
        "jpn": "ja", "kor": "ko", "chi": "zh", "zho": "zh", "ara": "ar", "tur": "tr", "dut": "nl", "nld": "nl", "pol": "pl", "swe": "sv",
        "ind": "id", "tha": "th", "vie": "vi",
    ]
    static let names: [String: String] = [
        "en": "English", "hi": "Hindi", "ta": "Tamil", "te": "Telugu", "ml": "Malayalam", "kn": "Kannada", "bn": "Bengali", "mr": "Marathi",
        "gu": "Gujarati", "pa": "Punjabi", "ur": "Urdu", "es": "Spanish", "fr": "French", "de": "German", "it": "Italian", "pt": "Portuguese",
        "ru": "Russian", "ja": "Japanese", "ko": "Korean", "zh": "Chinese", "ar": "Arabic", "tr": "Turkish", "nl": "Dutch", "pl": "Polish",
        "sv": "Swedish", "id": "Indonesian", "th": "Thai", "vi": "Vietnamese",
    ]

    /// "eng", "en", "en-US", "pt-BR", "English" → "en", "pt".
    static func norm(_ code: String?) -> String? {
        guard let c = code?.trimmingCharacters(in: .whitespaces).lowercased(), !c.isEmpty else { return nil }
        let base = String(c.split(whereSeparator: { $0 == "-" || $0 == "_" }).first ?? Substring(c))
        if base.count == 2 { return base }
        if let t = three[base] { return t }
        return names.first { $0.value.lowercased() == c }?.key ?? base
    }

    static func name(_ code: String?) -> String { norm(code).map { names[$0] ?? $0.uppercased() } ?? "Unknown language" }
}

/// What a playback key ("tt0133093" or "tt0944947:1:2") means for subtitle searches.
struct SubtitleQuery: Equatable {
    var type: TitleType
    var videoId: String
    var imdbId: String
    var season: Int?
    var episode: Int?

    static func from(key: String) -> SubtitleQuery? {
        guard let t = TraktItem.from(key: key) else { return nil }
        if let s = t.season, let e = t.episode { return SubtitleQuery(type: .series, videoId: key, imdbId: t.imdbId, season: s, episode: e) }
        return SubtitleQuery(type: .movie, videoId: t.imdbId, imdbId: t.imdbId)
    }
}

/// OpenSubtitles.com with the user's own API key (Keychain "os_key", the same as Android), sent as a header.
final class OpenSubtitles {
    static let keyName = "os_key"
    let base: String
    private let secrets: SecretStore
    init(secrets: SecretStore, base: String = "https://api.opensubtitles.com/api/v1") { self.secrets = secrets; self.base = base }

    var isConnected: Bool { (secrets.get(OpenSubtitles.keyName) ?? "").isEmpty == false }

    func connect(_ key: String) async throws {
        let k = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard k.count >= 16, !k.contains(where: { $0.isWhitespace }) else { throw DipashError.message("That doesn't look like an OpenSubtitles API key") }
        _ = try await call("GET", "infos/formats", key: k)
        secrets.put(OpenSubtitles.keyName, k)
    }

    func signOut() { secrets.remove(OpenSubtitles.keyName) }

    func search(_ q: SubtitleQuery, languages: [String]) async throws -> [SubtitleResult] {
        var items: [URLQueryItem] = []
        let num = String(q.imdbId.dropFirst(2).drop(while: { $0 == "0" }))
        if let s = q.season, let e = q.episode {
            items += [URLQueryItem(name: "parent_imdb_id", value: num), URLQueryItem(name: "season_number", value: "\(s)"), URLQueryItem(name: "episode_number", value: "\(e)")]
        } else { items.append(URLQueryItem(name: "imdb_id", value: num)) }
        if !languages.isEmpty { items.append(URLQueryItem(name: "languages", value: Set(languages.map { $0.lowercased() }).sorted().joined(separator: ","))) }
        items.append(URLQueryItem(name: "order_by", value: "download_count"))
        return OpenSubtitles.parse(try await call("GET", "subtitles", query: items))
    }

    static func parse(_ root: JSONObject) -> [SubtitleResult] {
        root.objs("data").compactMap { e in
            guard let a = e.obj("attributes"), let file = a.objs("files").first, let fid = file.int64("file_id") else { return nil }
            let release = a.str("release").flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 }
            return SubtitleResult(label: release ?? file.str("file_name") ?? "Subtitle", lang: SubLang.norm(a.str("language")), source: "OpenSubtitles",
                                  fileId: fid, downloads: a.int("download_count") ?? 0)
        }
    }

    /// Exchanges a file id for a temporary download address.
    func link(_ fileId: Int64) async throws -> String {
        let o = try await call("POST", "download", body: ["file_id": fileId])
        guard let l = o.str("link") else { throw DipashError.message(o.str("message") ?? "OpenSubtitles didn't give a download") }
        return l
    }

    private func call(_ method: String, _ path: String, query: [URLQueryItem] = [], body: JSONObject? = nil, key: String? = nil) async throws -> JSONObject {
        guard let k = key ?? secrets.get(OpenSubtitles.keyName), !k.isEmpty else { throw DipashError.message("Add your OpenSubtitles API key in Settings → Subtitles") }
        guard var c = URLComponents(string: "\(base)/\(path)") else { throw DipashError.message("Bad address") }
        if !query.isEmpty { c.queryItems = query }
        guard let url = c.url else { throw DipashError.message("Bad address") }
        var headers = ["Api-Key": k, "Accept": "application/json", "User-Agent": "Dipash v1"]
        if body != nil { headers["Content-Type"] = "application/json" }
        let r: HTTP.Response
        do { r = try await HTTP.send(url, method: method, headers: headers, body: try body.map { try JSONSerialization.data(withJSONObject: $0) }, noCache: true) }
        catch { throw DipashError.message("Couldn't reach OpenSubtitles") }
        let o = (try? JSONSerialization.jsonObject(with: r.data)) as? JSONObject
        switch r.code {
        case 401, 403: throw DipashError.message("OpenSubtitles rejected the API key")
        case 406, 429: throw DipashError.message(o?.str("message") ?? "OpenSubtitles' daily download limit is reached. Try again tomorrow.")
        case 200...299: break
        default: throw DipashError.message(o?.str("message") ?? "OpenSubtitles answered \(r.code)")
        }
        guard let obj = o else { throw DipashError.message("OpenSubtitles' answer wasn't readable") }
        return obj
    }
}

extension Addons {
    static func parseSubtitles(addonName: String, data: Data) -> [SubtitleResult] {
        guard let o = (try? JSONSerialization.jsonObject(with: data)) as? JSONObject else { return [] }
        return o.objs("subtitles").compactMap { s in
            guard let url = s.str("url"), url.lowercased().hasPrefix("http") else { return nil }
            let lang = SubLang.norm(s.str("lang"))
            return SubtitleResult(label: SubLang.name(lang), lang: lang, source: addonName, url: url)
        }
    }

    static func subtitles(from addon: Addon, type: TitleType, videoId: String) async -> [SubtitleResult] {
        guard let url = URL(string: "\(addon.base)/subtitles/\(type.rawValue)/\(HTTP.enc(videoId)).json"),
              let r = try? await HTTP.send(url, timeout: 15), (200...299).contains(r.code) else { return [] }
        return parseSubtitles(addonName: addon.manifest.name, data: r.data)
    }
}

/// Subtitle add-ons and, with a key, OpenSubtitles; preferred languages first.
enum SubtitleFinder {
    static func find(_ q: SubtitleQuery, addons: [Addon], os: OpenSubtitles, languages: [String], release: String?) async -> [SubtitleResult] {
        await withTaskGroup(of: [SubtitleResult].self) { g in
            for a in addons where a.manifest.serves("subtitles", type: q.type.rawValue, id: q.videoId) {
                g.addTask { await Addons.subtitles(from: a, type: q.type, videoId: q.videoId) }
            }
            if os.isConnected { g.addTask { (try? await os.search(q, languages: languages)) ?? [] } }
            var all: [SubtitleResult] = []
            for await r in g { all += r }
            return rank(all, languages: languages, release: release)
        }
    }

    /// Preferred languages first; within one, subtitles made for the same release (usually in sync), then most downloaded.
    static func rank(_ list: [SubtitleResult], languages: [String], release: String?) -> [SubtitleResult] {
        let pref = languages.map { SubLang.norm($0) }
        func li(_ r: SubtitleResult) -> Int { pref.firstIndex(of: r.lang) ?? pref.count }
        return list.enumerated().sorted { a, b in
            let (x, y) = (a.element, b.element)
            if li(x) != li(y) { return li(x) < li(y) }
            let (mx, my) = (releaseMatch(x.label, release), releaseMatch(y.label, release))
            if mx != my { return mx > my }
            if x.downloads != y.downloads { return x.downloads > y.downloads }
            return a.offset < b.offset
        }.map { $0.element }
    }

    static let sources = ["remux", "bluray|blu-ray|bdrip|brrip", "web-dl|webdl", "webrip|web-rip", "hdtv", "dvdrip"]
    static let resolutions = ["2160p", "1080p", "720p", "480p"]

    /// Group 3, source 2, resolution 1.
    static func releaseMatch(_ label: String, _ release: String?) -> Int {
        guard let rel = release, !rel.trimmingCharacters(in: .whitespaces).isEmpty else { return 0 }
        let a = label.lowercased(), b = rel.lowercased()
        func has(_ pattern: String, _ s: String) -> Bool { s.range(of: pattern, options: .regularExpression) != nil }
        var score = 0
        let firstLine = String(b.split(separator: "\n").first ?? "").trimmingCharacters(in: .whitespaces)
        if let m = firstLine.range(of: "-([a-z0-9]{2,12})(\\.[a-z0-9]{2,4})?$", options: .regularExpression) {
            var g = String(firstLine[m].dropFirst())
            if let dot = g.firstIndex(of: ".") { g = String(g[..<dot]) }
            if has("(?<![a-z0-9])\(NSRegularExpression.escapedPattern(for: g))(?![a-z0-9])", a) { score += 3 }
        }
        if let s = sources.first(where: { has($0, b) }), has(s, a) { score += 2 }
        if let r = resolutions.first(where: { b.contains($0) }), a.contains(r) { score += 1 }
        return score
    }
}
