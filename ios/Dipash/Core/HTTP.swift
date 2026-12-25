import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// One shared session with a large cache, so artwork and catalogs come back instantly the second time.
enum HTTP {
    static let userAgent = "Dipash/1.0 (iOS)"
    /// Wikimedia (Wikidata, Commons photos) asks for a descriptive agent: "Dipash/0.9.0 (movie app)", nothing personal.
    static let wikimediaUserAgent = WikidataQuery.userAgent(version: (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1")

    static func isWikimedia(_ url: URL) -> Bool {
        let h = (url.host ?? "").lowercased()
        return ["wikidata.org", "wikimedia.org", "wikipedia.org"].contains { h == $0 || h.hasSuffix("." + $0) }
    }

    static let config: URLSessionConfiguration = {
        let c = URLSessionConfiguration.default
        c.timeoutIntervalForRequest = 20
        c.httpMaximumConnectionsPerHost = 8
        c.urlCache = URLCache(memoryCapacity: 32 * 1024 * 1024, diskCapacity: 256 * 1024 * 1024, diskPath: "dipash-http")
        c.requestCachePolicy = .useProtocolCachePolicy
        return c
    }()
    static let shared = URLSession(configuration: config)

    struct Response {
        let code: Int
        let data: Data
        var headers: [String: String] = [:]
        /// A response header, any letter case.
        func header(_ name: String) -> String? { headers[name.lowercased()] }
    }

    static func send(_ url: URL, method: String = "GET", headers: [String: String] = [:], body: Data? = nil, timeout: TimeInterval = 20, noCache: Bool = false) async throws -> Response {
        var r = URLRequest(url: url, cachePolicy: method == "GET" && !noCache ? .useProtocolCachePolicy : .reloadIgnoringLocalCacheData, timeoutInterval: timeout)
        r.httpMethod = method
        r.setValue(isWikimedia(url) ? wikimediaUserAgent : userAgent, forHTTPHeaderField: "User-Agent")
        headers.forEach { r.setValue($0.value, forHTTPHeaderField: $0.key) }
        r.httpBody = body
        return try await withCheckedThrowingContinuation { cont in
            shared.dataTask(with: r) { data, resp, err in
                if let err = err { cont.resume(throwing: DipashError.message(friendly(err))); return }
                let http = resp as? HTTPURLResponse
                var h: [String: String] = [:]
                http?.allHeaderFields.forEach { k, v in if let k = k as? String { h[k.lowercased()] = "\(v)" } }
                cont.resume(returning: Response(code: http?.statusCode ?? 0, data: data ?? Data(), headers: h))
            }.resume()
        }
    }

    static func json(_ url: URL, headers: [String: String] = [:], timeout: TimeInterval = 20) async throws -> Any {
        let r = try await send(url, headers: headers, timeout: timeout)
        guard (200...299).contains(r.code) else { throw DipashError.http(r.code, "The server answered \(r.code)") }
        return try JSONSerialization.jsonObject(with: r.data, options: [.fragmentsAllowed])
    }

    static func object(_ url: URL, headers: [String: String] = [:], timeout: TimeInterval = 20) async throws -> JSONObject {
        guard let o = try await json(url, headers: headers, timeout: timeout) as? JSONObject else { throw DipashError.message("Unexpected answer from the server") }
        return o
    }

    /// Path segment encoding that keeps ":" (Stremio ids like tt123:1:2 must stay readable).
    static func enc(_ s: String) -> String {
        var allowed = CharacterSet.urlPathAllowed
        allowed.remove(charactersIn: "/?#&=+")
        return s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s
    }

    static func form(_ fields: [(String, String)]) -> Data {
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        return fields.map { "\($0.0)=\($0.1.addingPercentEncoding(withAllowedCharacters: allowed) ?? $0.1)" }
            .joined(separator: "&").data(using: .utf8) ?? Data()
    }

    /// The message a timed-out request throws (so callers can tell a timeout from other failures).
    static let timedOut = "The server took too long to answer"

    private static func friendly(_ e: Error) -> String {
        let ns = e as NSError
        if ns.domain == NSURLErrorDomain {
            switch ns.code {
            case NSURLErrorNotConnectedToInternet: return "You're offline"
            case NSURLErrorTimedOut: return timedOut
            case NSURLErrorCannotFindHost, NSURLErrorDNSLookupFailed: return "Couldn't find the server"
            default: break
            }
        }
        return ns.localizedDescription
    }
}
