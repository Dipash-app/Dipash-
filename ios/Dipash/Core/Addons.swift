import Foundation

/// A Stremio add-on manifest: what it serves and for which ids.
struct AddonManifest: Hashable {
    struct Resource: Hashable { var name: String; var types: [String]?; var idPrefixes: [String]? }
    /// A list the add-on offers. Lists that need an extra value we can't give (other than genre or skip) are left out of Discover.
    struct Catalog: Hashable { var type: String; var id: String; var name: String; var genres: [String]; var browsable: Bool }
    var id: String
    var name: String
    var version: String
    var description: String?
    var logo: String?
    var types: [String]
    var idPrefixes: [String]?
    var resources: [Resource]
    var catalogs: [Catalog] = []

    func serves(_ resource: String, type: String, id: String) -> Bool {
        guard let r = resources.first(where: { $0.name == resource }) else { return false }
        let types = r.types ?? self.types
        if !types.isEmpty && !types.contains(type) { return false }
        let prefixes = r.idPrefixes ?? idPrefixes
        if let p = prefixes, !p.isEmpty { return p.contains { id.hasPrefix($0) } }
        return true
    }

    static func parse(_ data: Data) throws -> AddonManifest {
        guard let o = try JSONSerialization.jsonObject(with: data) as? JSONObject, let id = o.str("id"), let name = o.str("name") else {
            throw DipashError.message("That address isn't a Stremio add-on manifest")
        }
        let resources: [Resource] = o.arr("resources").compactMap { r in
            if let s = r as? String { return Resource(name: s, types: nil, idPrefixes: nil) }
            if let d = r as? JSONObject, let n = d.str("name") {
                return Resource(name: n, types: d["types"] == nil ? nil : d.strings("types"), idPrefixes: d["idPrefixes"] == nil ? nil : d.strings("idPrefixes"))
            }
            return nil
        }
        let catalogs: [Catalog] = o.objs("catalogs").compactMap { c in
            guard let type = c.str("type"), let cid = c.str("id") else { return nil }
            let extras = c.objs("extra")
            let required = extras.filter { $0.bool("isRequired") == true }.compactMap { $0.str("name") } + c.strings("extraRequired")
            let genres = extras.first { $0.str("name") == "genre" }?.strings("options") ?? c.strings("genres")
            let browsable = required.allSatisfy { $0 == "genre" && !genres.isEmpty }
            return Catalog(type: type, id: cid, name: c.str("name") ?? cid, genres: genres, browsable: browsable)
        }
        return AddonManifest(
            id: id, name: name, version: o.str("version") ?? "", description: o.str("description"), logo: o.str("logo"),
            types: o.strings("types"), idPrefixes: o["idPrefixes"] == nil ? nil : o.strings("idPrefixes"), resources: resources,
            catalogs: catalogs
        )
    }
}

struct Addon: Identifiable, Hashable {
    var url: String          // the manifest URL as installed
    var manifest: AddonManifest
    /// The manifest as downloaded, kept so the add-on list loads offline.
    var raw = Data()
    var id: String { url }
    var base: String { url.hasSuffix("/manifest.json") ? String(url.dropLast("/manifest.json".count)) : url.trimmingCharacters(in: CharacterSet(charactersIn: "/")) }
}

/// A subtitle file an add-on sends with a stream (`subtitles: [{url, lang}]`), offered in the player's subtitle list.
struct StreamSubtitle: Hashable {
    var url: String
    var lang: String?
}

/// One playable option from an add-on.
struct AddonStream: Identifiable, Hashable {
    var id = UUID()
    var addonName: String
    var name: String?
    var description: String?
    var url: String?
    var infoHash: String?
    var fileIdx: Int?
    var filename: String?
    var externalUrl: String?
    var ytId: String?
    var headers: [String: String] = [:]
    var videoSize: Int64?
    var subtitles: [StreamSubtitle] = []

    var info: StreamInfo { StreamInfo.parse(name: name, description: description, filename: filename, addonName: addonName, videoSize: videoSize) }
    var label: String {
        let n = (name ?? "").replacingOccurrences(of: "\n", with: " ").trimmingCharacters(in: .whitespaces)
        return n.isEmpty ? addonName : n
    }
    /// Some add-ons list an action ("Sync library") as if it were a stream.
    var isAction: Bool {
        guard url != nil else { return false }
        let t = "\(name ?? "") \(description ?? "")".lowercased()
        return t.range(of: #"\bsync\b.{0,40}\b(library|account)\b|\b(library|account)\b.{0,40}\bsync"#, options: .regularExpression) != nil
    }
}

struct AddonStreams: Identifiable {
    var id: String { addonUrl }
    var addonUrl: String
    var addonName: String
    var loading: Bool
    var streams: [AddonStream] = []
    var error: String?
}

enum Addons {
    /// Accepts stremio:// links, bare hosts and URLs with or without /manifest.json.
    static func normalise(_ input: String) -> String {
        var u = input.trimmingCharacters(in: .whitespacesAndNewlines)
        if u.lowercased().hasPrefix("stremio://") { u = "https://" + u.dropFirst("stremio://".count) }
        if !u.lowercased().hasPrefix("http://") && !u.lowercased().hasPrefix("https://") { u = "https://" + u }
        // A #fragment is never sent to the server; a ?query (keys, config) stays after manifest.json.
        if let hash = u.firstIndex(of: "#") { u = String(u[..<hash]) }
        let path = u.split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false).first.map(String.init) ?? u
        if !path.hasSuffix("/manifest.json") {
            var trimmed = u
            while trimmed.hasSuffix("/") { trimmed.removeLast() }
            u = trimmed + "/manifest.json"
        }
        return u
    }

    static func fetchManifest(_ input: String) async throws -> Addon {
        let u = normalise(input)
        guard let url = URL(string: u) else { throw DipashError.message("That isn't a valid address") }
        let r = try await HTTP.send(url)
        guard (200...299).contains(r.code) else { throw DipashError.message("The add-on answered \(r.code)") }
        return Addon(url: u, manifest: try AddonManifest.parse(r.data), raw: r.data)
    }

    /// The installed list, saved as [{url, manifest}] JSON.
    static func encodeList(_ list: [Addon]) -> Data {
        let arr: [[String: Any]] = list.map { ["url": $0.url, "manifest": (try? JSONSerialization.jsonObject(with: $0.raw)) ?? [:]] }
        return (try? JSONSerialization.data(withJSONObject: arr)) ?? Data()
    }

    static func decodeList(_ data: Data) -> [Addon] {
        guard let arr = (try? JSONSerialization.jsonObject(with: data)) as? [JSONObject] else { return [] }
        return arr.compactMap { o in
            guard let url = o.str("url"), let mo = o["manifest"], let raw = try? JSONSerialization.data(withJSONObject: mo),
                  let m = try? AddonManifest.parse(raw) else { return nil }
            return Addon(url: url, manifest: m, raw: raw)
        }
    }

    static func parseStreams(addonName: String, data: Data) -> [AddonStream] {
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? JSONObject else { return [] }
        return root.objs("streams").compactMap { s in
            let hints = s.obj("behaviorHints")
            let headers = (hints?.obj("proxyHeaders")?.obj("request") ?? [:]).compactMapValues { $0 as? String }
            let hash = s.str("infoHash")?.lowercased()
            let st = AddonStream(
                addonName: addonName,
                name: s.str("name"),
                description: s.str("description") ?? s.str("title"),
                url: s.str("url").flatMap { $0.lowercased().hasPrefix("http") ? $0 : nil },
                infoHash: hash.flatMap { $0.count == 40 && $0.allSatisfy({ $0.isHexDigit }) ? $0 : nil },
                fileIdx: s.int("fileIdx"),
                filename: hints?.str("filename"),
                externalUrl: s.str("externalUrl"),
                ytId: s.str("ytId"),
                headers: headers,
                videoSize: hints?.int64("videoSize").flatMap { $0 > 0 ? $0 : nil },
                subtitles: parseStreamSubtitles(s)
            )
            return (st.url != nil || st.infoHash != nil || st.externalUrl != nil || st.ytId != nil) ? st : nil
        }
    }

    /// A stream's own subtitles (Android Addons.kt): web links only, at most 30, the language as the add-on wrote it.
    static func parseStreamSubtitles(_ s: JSONObject) -> [StreamSubtitle] {
        var seen = Set<String>()
        return Array(s.objs("subtitles").compactMap { o -> StreamSubtitle? in
            guard let u = o.str("url")?.trimmingCharacters(in: .whitespaces), u.lowercased().hasPrefix("http"), seen.insert(u).inserted else { return nil }
            let lang = (o.str("lang") ?? o.str("language"))?.trimmingCharacters(in: .whitespaces)
            return StreamSubtitle(url: u, lang: lang?.isEmpty == true ? nil : lang)
        }.prefix(30))
    }

    static func streams(from addon: Addon, type: TitleType, videoId: String) async -> AddonStreams {
        let name = addon.manifest.name
        guard let url = URL(string: "\(addon.base)/stream/\(type.rawValue)/\(HTTP.enc(videoId)).json") else {
            return AddonStreams(addonUrl: addon.url, addonName: name, loading: false, error: "Bad address")
        }
        do {
            let r = try await HTTP.send(url, timeout: 20)
            guard (200...299).contains(r.code) else { return AddonStreams(addonUrl: addon.url, addonName: name, loading: false, error: "Answered \(r.code)") }
            return AddonStreams(addonUrl: addon.url, addonName: name, loading: false, streams: parseStreams(addonName: name, data: r.data))
        } catch {
            return AddonStreams(addonUrl: addon.url, addonName: name, loading: false, error: error.localizedDescription)
        }
    }
}
