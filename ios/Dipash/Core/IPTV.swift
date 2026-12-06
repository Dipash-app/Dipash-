import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
#if canImport(FoundationXML)
import FoundationXML
#endif

// M3U / M3U8 playlists and XMLTV TV guides, like Dipash for Android (core/data/sources/M3u.kt and Epg.kt).

/// One entry of an M3U / M3U8 playlist.
struct PlaylistEntry: Hashable {
    var name: String
    var url: String
    var group: String?
    var logo: String?
    var tvgId: String? = nil
}

/// A parsed playlist, with the TV guide address its header names (url-tvg / x-tvg-url), if any.
struct Playlist: Hashable {
    var entries: [PlaylistEntry]
    var guideUrl: String?
}

/// A playlist the user added. Its address can include a login, so the list is kept in the Keychain.
struct SavedPlaylist: Hashable, Identifiable {
    var name: String
    var url: String
    var id: String { url }
}

enum M3U {
    /// key="value" pairs in an #EXTM3U or #EXTINF line; keys lower-cased.
    static func attributes(_ s: String) -> [String: String] {
        var out: [String: String] = [:]
        let re = try! NSRegularExpression(pattern: #"([a-zA-Z0-9-]+)="([^"]*)""#)
        let ns = s as NSString
        for m in re.matches(in: s, range: NSRange(location: 0, length: ns.length)) {
            out[ns.substring(with: m.range(at: 1)).lowercased()] = ns.substring(with: m.range(at: 2))
        }
        return out
    }

    private static func isLink(_ line: String) -> Bool {
        let l = line.lowercased()
        return l.hasPrefix("http://") || l.hasPrefix("https://") || l.hasPrefix("rtsp://")
    }

    /// The index of the first comma outside quotes (where the channel name starts), if any.
    private static func nameComma(_ line: String) -> String.Index? {
        var quoted = false
        var i = line.startIndex
        while i < line.endIndex {
            let c = line[i]
            if c == "\"" { quoted.toggle() } else if c == "," && !quoted { return i }
            i = line.index(after: i)
        }
        return nil
    }

    /// Reads #EXTINF entries (with tvg-logo, group-title and tvg-id); plain lists of links work too.
    static func parse(_ text: String) -> Playlist {
        var out: [PlaylistEntry] = []
        var guide: String?
        var pendingName: String?
        var pendingAttrs: [String: String] = [:]
        var pendingGroup: String?
        text.enumerateLines { raw, _ in
            var line = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            if line.hasPrefix("\u{FEFF}") { line.removeFirst() }
            let upper = line.uppercased()
            if line.isEmpty { return }
            if upper.hasPrefix("#EXTM3U") {
                let a = attributes(line)
                guide = (a["url-tvg"] ?? a["x-tvg-url"])?.split(separator: ",")
                    .map { $0.trimmingCharacters(in: .whitespaces) }
                    .first { $0.lowercased().hasPrefix("http") }
            } else if upper.hasPrefix("#EXTINF") {
                let comma = nameComma(line)
                let head = comma.map { String(line[..<$0]) } ?? line
                pendingAttrs = attributes(head)
                let name = comma.map { String(line[line.index(after: $0)...]).trimmingCharacters(in: .whitespaces) } ?? ""
                pendingName = name.isEmpty ? pendingAttrs["tvg-name"].flatMap { $0.isEmpty ? nil : $0 } : name
            } else if upper.hasPrefix("#EXTGRP:") {
                let g = String(line.dropFirst(8)).trimmingCharacters(in: .whitespaces)
                pendingGroup = g.isEmpty ? nil : g
            } else if line.hasPrefix("#") {
                return
            } else if isLink(line) {
                var fallback = String(line.split(separator: "/").last ?? Substring(line))
                if let q = fallback.firstIndex(of: "?") { fallback = String(fallback[..<q]) }
                if let dot = fallback.lastIndex(of: ".") { fallback = String(fallback[..<dot]) }
                if fallback.isEmpty { fallback = line }
                func nonBlank(_ s: String?) -> String? { s.flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 } }
                out.append(PlaylistEntry(name: pendingName ?? fallback, url: line,
                                         group: nonBlank(pendingAttrs["group-title"]) ?? pendingGroup,
                                         logo: nonBlank(pendingAttrs["tvg-logo"]), tvgId: nonBlank(pendingAttrs["tvg-id"])))
                pendingName = nil; pendingAttrs = [:]; pendingGroup = nil
            }
        }
        return Playlist(entries: out, guideUrl: guide)
    }
}

/// The user's saved playlists, under the same Keychain name and format as Android ("m3u_playlists"), so the key
/// vault and setup transfer carry them between devices.
@MainActor
final class PlaylistStore {
    static let key = "m3u_playlists"
    private let secrets: SecretStore

    init(secrets: SecretStore) { self.secrets = secrets }

    var playlists: [SavedPlaylist] { PlaylistStore.decode(secrets.get(PlaylistStore.key)) }

    static func decode(_ raw: String?) -> [SavedPlaylist] {
        guard let raw, let arr = (try? JSONSerialization.jsonObject(with: Data(raw.utf8))) as? [Any] else { return [] }
        return arr.compactMap { e in
            guard let o = e as? JSONObject, let url = o.str("url") else { return nil }
            return SavedPlaylist(name: o.str("name") ?? "Playlist", url: url)
        }
    }

    static func encode(_ list: [SavedPlaylist]) -> String {
        SourceJSON.string(list.map { ["name": $0.name, "url": $0.url] })
    }

    private func save(_ list: [SavedPlaylist]) {
        if list.isEmpty { secrets.remove(PlaylistStore.key) } else { secrets.put(PlaylistStore.key, PlaylistStore.encode(list)) }
    }

    static func label(name: String, url: String) -> String {
        let n = name.trimmingCharacters(in: .whitespacesAndNewlines)
        if !n.isEmpty { return n }
        var rest = url
        if let r = url.range(of: "://") { rest = String(url[r.upperBound...]) }
        // Never show a login that sits in the address.
        if let at = rest.firstIndex(of: "@"), rest[..<at].firstIndex(of: "/") == nil { rest = String(rest[rest.index(after: at)...]) }
        return String(rest.split(separator: "/", omittingEmptySubsequences: false).first ?? Substring(rest))
    }

    /// Checks the address gives a playlist, then keeps it. Returns the number of entries.
    func add(name: String, url: String) async throws -> Int {
        let clean = url.trimmingCharacters(in: .whitespacesAndNewlines)
        let lower = clean.lowercased()
        guard lower.hasPrefix("http://") || lower.hasPrefix("https://") else { throw DipashError.message("Enter an http(s) address") }
        let entries = try await fetch(clean).entries
        if entries.isEmpty { throw DipashError.message("That address didn't return any playlist entries") }
        save(playlists.filter { $0.url != clean } + [SavedPlaylist(name: PlaylistStore.label(name: name, url: clean), url: clean)])
        return entries.count
    }

    func remove(_ url: String) { save(playlists.filter { $0.url != url }) }

    /// Playlists from an Android backup file ({name, url} rows), added without checking. Returns how many were new.
    @discardableResult
    func merge(_ rows: [JSONObject]) -> Int {
        var list = playlists
        var n = 0
        for o in rows {
            guard let url = o.str("url"), !list.contains(where: { $0.url == url }) else { continue }
            list.append(SavedPlaylist(name: PlaylistStore.label(name: o.str("name") ?? "", url: url), url: url))
            n += 1
        }
        if n > 0 { save(list) }
        return n
    }

    func fetch(_ url: String) async throws -> Playlist {
        guard let u = URL(string: url) else { throw DipashError.message("Couldn't load the playlist. Check the address and your connection.") }
        let r: HTTP.Response
        do { r = try await HTTP.send(u, timeout: 30, noCache: true) } catch {
            // The address may hold a login: never repeat it in the message.
            throw DipashError.message("Couldn't load the playlist. Check the address and your connection.")
        }
        guard (200...299).contains(r.code) else { throw DipashError.message("The playlist server answered \(r.code)") }
        let text = String(data: r.data, encoding: .utf8) ?? String(decoding: r.data, as: UTF8.self)
        return M3U.parse(text)
    }
}

// ---------------------------------------------------------------- TV guide (XMLTV)

/// One programme in a TV guide. Times are epoch milliseconds.
struct Programme: Hashable {
    var channel: String
    var start: Int64
    var stop: Int64
    var title: String
}

struct NowNext: Hashable {
    var now: Programme?
    var next: Programme?
}

enum EPG {
    /// Programmes starting within this window are kept.
    static let windowMs: Int64 = 6 * 60 * 60_000

    /// "20261205183000 +0530" → epoch ms (no offset means UTC). 0 when unreadable.
    static func time(_ v: String?) -> Int64 {
        guard let v else { return 0 }
        let t = v.trimmingCharacters(in: .whitespaces)
        let digits = Array(t.prefix(14))
        guard digits.count == 14, digits.allSatisfy({ $0.isASCII && $0.isNumber }) else { return 0 }
        func num(_ a: Int, _ b: Int) -> Int { Int(String(digits[a..<b])) ?? 0 }
        let y = num(0, 4), mo = num(4, 6), d = num(6, 8), h = num(8, 10), mi = num(10, 12), s = num(12, 14)
        guard (1...12).contains(mo), (1...31).contains(d) else { return 0 }
        var seconds = Int64(daysFromCivil(y, mo, d)) * 86_400 + Int64(h * 3600 + mi * 60 + s)
        let rest = t.dropFirst(14).trimmingCharacters(in: .whitespaces)
        if let sign = rest.first, sign == "+" || sign == "-" {
            let off = Array(rest.dropFirst())
            if off.count >= 4, let oh = Int(String(off[0..<2])), let om = Int(String(off[2..<4])) {
                let delta = Int64(oh * 3600 + om * 60)
                seconds += sign == "+" ? -delta : delta
            }
        }
        return seconds * 1000
    }

    /// Days since 1970-01-01 for a proleptic Gregorian date (Howard Hinnant's algorithm).
    private static func daysFromCivil(_ y0: Int, _ m: Int, _ d: Int) -> Int {
        let y = m <= 2 ? y0 - 1 : y0
        let era = (y >= 0 ? y : y - 399) / 400
        let yoe = y - era * 400
        let mp = (m + 9) % 12
        let doy = (153 * mp + 2) / 5 + d - 1
        let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }

    static func nowNext(_ list: [Programme]?, now: Int64) -> NowNext {
        guard let list, !list.isEmpty else { return NowNext() }
        if let i = list.firstIndex(where: { $0.start <= now && $0.stop > now }) {
            return NowNext(now: list[i], next: i + 1 < list.count ? list[i + 1] : nil)
        }
        return NowNext(now: nil, next: list.first { $0.start > now })
    }

    /// Whether the bytes are gzipped (guides are often .xml.gz).
    static func isGzip(_ d: Data) -> Bool { d.count > 18 && d[d.startIndex] == 0x1f && d[d.startIndex + 1] == 0x8b }

    /// The raw DEFLATE stream inside a single-member gzip file (header and trailer removed), or nil.
    static func gzipPayload(_ d: Data) -> Data? {
        let b = [UInt8](d)
        guard b.count > 18, b[0] == 0x1f, b[1] == 0x8b, b[2] == 8 else { return nil }
        let flags = b[3]
        var i = 10
        if flags & 4 != 0 { guard i + 2 <= b.count else { return nil }; i += 2 + Int(b[i]) | (Int(b[i + 1]) << 8) }
        if flags & 8 != 0 { while i < b.count && b[i] != 0 { i += 1 }; i += 1 }
        if flags & 16 != 0 { while i < b.count && b[i] != 0 { i += 1 }; i += 1 }
        if flags & 2 != 0 { i += 2 }
        guard i < b.count - 8 else { return nil }
        return Data(b[i..<(b.count - 8)])
    }

    static func gunzip(_ d: Data) -> Data? {
        #if os(Linux)
        return nil
        #else
        guard let payload = gzipPayload(d) else { return nil }
        // Apple's zlib algorithm is raw DEFLATE, which is what a gzip file holds.
        return try? (payload as NSData).decompressed(using: .zlib) as Data
        #endif
    }

    /// Reads XMLTV (plain or gzipped); keeps programmes on `channels` that haven't ended and start within six hours.
    static func parse(_ data: Data, channels: Set<String>, now: Int64) throws -> [String: [Programme]] {
        var bytes = data
        if isGzip(data) {
            guard let plain = gunzip(data) else { throw DipashError.message("The TV guide wasn't readable") }
            bytes = plain
        }
        let handler = XMLTVHandler(channels: channels, now: now)
        let parser = XMLParser(data: bytes)
        parser.shouldResolveExternalEntities = false
        parser.delegate = handler
        if !parser.parse() && handler.found.isEmpty { throw DipashError.message("The TV guide wasn't readable") }
        return handler.found.mapValues { $0.sorted { $0.start < $1.start } }
    }
}

private final class XMLTVHandler: NSObject, XMLParserDelegate {
    let channels: Set<String>
    let now: Int64
    var found: [String: [Programme]] = [:]
    private var channel: String?
    private var start: Int64 = 0
    private var stop: Int64 = 0
    private var inTitle = false
    private var title: String?
    private var text = ""

    init(channels: Set<String>, now: Int64) { self.channels = channels; self.now = now }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?, qualifiedName qName: String?, attributes a: [String: String] = [:]) {
        switch elementName {
        case "programme":
            channel = a["channel"].flatMap { channels.contains($0) ? $0 : nil }
            start = EPG.time(a["start"]); stop = EPG.time(a["stop"]); title = nil
        case "title":
            if channel != nil && title == nil { inTitle = true; text = "" }
        default: break
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) { if inTitle { text += string } }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?) {
        switch elementName {
        case "title":
            if inTitle { inTitle = false; title = text.trimmingCharacters(in: .whitespacesAndNewlines) }
        case "programme":
            if let c = channel, let t = title, stop > now, start < now + EPG.windowMs {
                found[c, default: []].append(Programme(channel: c, start: start, stop: stop, title: t))
            }
            channel = nil
        default: break
        }
    }
}

/// Loads TV guides on request (they can be large), keeping each for an hour.
@MainActor
final class EpgLoader {
    private var cache: [String: (at: Date, guide: [String: [Programme]])] = [:]

    func load(_ url: String, channels: Set<String>, now: Date = Date()) async throws -> [String: [Programme]] {
        if let c = cache[url], now.timeIntervalSince(c.at) < 3600 { return c.guide }
        guard let u = URL(string: url) else { throw DipashError.message("Couldn't load the TV guide") }
        let r: HTTP.Response
        do { r = try await HTTP.send(u, timeout: 60, noCache: true) } catch {
            // The guide address may contain a login: never repeat it.
            throw DipashError.message("Couldn't load the TV guide")
        }
        guard (200...299).contains(r.code) else { throw DipashError.message("The TV guide server answered \(r.code)") }
        let ms = Int64(now.timeIntervalSince1970 * 1000)
        let data = r.data
        // Parsing a big guide takes a moment: off the main thread.
        let guide = try await Task.detached(priority: .userInitiated) { try EPG.parse(data, channels: channels, now: ms) }.value
        cache[url] = (now, guide)
        return guide
    }
}

/// Compact JSON for values kept in the Keychain (slashes unescaped, like Android writes them).
enum SourceJSON {
    static func string(_ o: Any) -> String {
        guard let d = try? JSONSerialization.data(withJSONObject: o, options: [.sortedKeys, .withoutEscapingSlashes]) else { return "[]" }
        return String(data: d, encoding: .utf8) ?? "[]"
    }
}
