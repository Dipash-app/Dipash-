import Foundation

/// One-tap install links from add-on setup pages: the page's "Install" button opens Dipash with the add-on's address,
/// and Dipash asks before adding it (never silently). Same rules as Android (`InstallLink.kt`):
/// stremio://host/path/manifest.json, dipash://install?url=<encoded>, dipash://addon?url=…, dipash://install/host/path.
enum InstallLink {
    /// The add-on's https manifest address, or nil when the link isn't an install link.
    static func manifestUrl(_ link: String?) -> String? {
        guard let l = link?.trimmingCharacters(in: .whitespacesAndNewlines), !l.isEmpty, let sep = l.range(of: "://") else { return nil }
        let scheme = l[..<sep.lowerBound].lowercased()
        let rest = String(l[sep.upperBound...])
        var raw: String
        switch scheme {
        case "stremio":
            raw = "https://" + rest
        case "dipash":
            let host = String(rest.prefix { $0 != "/" && $0 != "?" }).lowercased()
            guard host == "install" || host == "addon" else { return nil }
            let query = rest.split(separator: "?", maxSplits: 1).dropFirst().first.map(String.init) ?? ""
            let param = query.split(separator: "&").first { $0.split(separator: "=", maxSplits: 1).first?.lowercased() == "url" }
                .flatMap { kv -> String? in
                    let v = kv.split(separator: "=", maxSplits: 1).dropFirst().first.map(String.init) ?? ""
                    return v.replacingOccurrences(of: "+", with: " ").removingPercentEncoding ?? v
                }
            if let p = param { raw = p }
            else if let slash = rest.firstIndex(of: "/") {
                raw = "https://" + (rest[rest.index(after: slash)...].split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false).first.map(String.init) ?? "")
            } else { return nil }
        default:
            return nil
        }
        raw = raw.trimmingCharacters(in: .whitespaces)
        if raw.lowercased().hasPrefix("stremio://") { raw = "https://" + raw.dropFirst("stremio://".count) }
        let lower = raw.lowercased()
        guard lower.hasPrefix("https://") || lower.hasPrefix("http://") else { return nil }
        let h = host(raw).split(separator: ":").first.map(String.init) ?? ""
        guard !h.isEmpty, h.contains(".") || h == "localhost" else { return nil }
        return Addons.normalise(raw)
    }

    /// "comet.example.com", for the confirmation: who the add-on talks to.
    static func host(_ url: String) -> String {
        let after = url.range(of: "://").map { String(url[$0.upperBound...]) } ?? url
        return String(after.prefix { $0 != "/" && $0 != "?" })
    }
}
