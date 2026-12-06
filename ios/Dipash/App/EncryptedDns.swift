import Foundation
import Network

/// Encrypted DNS for the whole app (iOS 16+ privacy context): every URLSession and Network connection
/// Dipash makes looks names up through the chosen DNS-over-HTTPS resolver instead of plain DNS.
/// If the phone already has an encrypted DNS profile, iOS keeps using that one.
/// VLC's own video connections don't go through Apple's networking, so they may still use the phone's DNS.
///
/// If the chosen resolver doesn't answer, Cloudflare, Google and OpenDNS are tried in turn (all encrypted) before
/// the phone's own DNS.
///
/// Check first, then switch: the app keeps the phone's own DNS while the resolver is tested with a real DNS
/// question, and only turns encrypted DNS on once it answers. So a resolver the network blocks never holds up
/// add-ons, debrid or artwork (before, every lookup waited on it during the check). The check runs again when
/// the network changes (Wi-Fi ↔ mobile data, another Wi-Fi). Names only your home network knows (like
/// "nas.lan") can't be found through a public resolver: use the server's IP address, or choose "Phone's own".
@MainActor
enum EncryptedDns {
    /// Shown in Settings → Network when the phone's own DNS is in use instead of the chosen resolver.
    static var note: String?
    /// The encrypted resolver in use right now (nil: the phone's own DNS).
    static var inUse: DnsChoice?
    private static var generation = 0
    private static var choice: DnsChoice = .system
    private static var monitor: NWPathMonitor?
    private static var lastNetwork: String?

    static func apply(_ next: DnsChoice) {
        choice = next
        watchNetwork()
        check()
    }

    private static func check() {
        generation += 1
        let mine = generation
        let ctx = NWParameters.PrivacyContext.default
        // The phone's own DNS while checking, so nothing waits on a resolver that may not answer.
        ctx.requireEncryptedNameResolution(false, fallbackResolver: nil)
        let wanted = choice
        let order = wanted.tryOrder
        guard !order.isEmpty else { note = nil; inUse = nil; return }
        Task {
            // The chosen resolver first, then the other encrypted ones, so lookups stay encrypted on a network that
            // blocks just one of them. The phone's own DNS only when none answers.
            for candidate in order {
                guard let s = candidate.url, let url = URL(string: s) else { continue }
                let ok = await answers(url)
                guard mine == generation else { return }
                if ok {
                    let servers = candidate.servers.map { NWEndpoint.hostPort(host: NWEndpoint.Host($0), port: 443) }
                    ctx.requireEncryptedNameResolution(true, fallbackResolver: .https(url, serverAddresses: servers))
                    inUse = candidate
                    note = candidate == wanted ? nil
                        : "\(wanted.label) couldn't be reached on this network, so Dipash is using \(candidate.label) (also encrypted). It tries \(wanted.label) again when the network changes."
                    return
                }
            }
            inUse = nil
            note = "None of the encrypted DNS services could be reached on this network, so Dipash is using the phone's own DNS. It tries again when the network changes."
        }
    }

    /// Checks again when the phone moves to another network; the first report (the network at launch) is skipped.
    private static func watchNetwork() {
        guard monitor == nil else { return }
        let m = NWPathMonitor()
        m.pathUpdateHandler = { path in
            let key = path.status == .satisfied ? path.availableInterfaces.map { "\($0.type)-\($0.name)" }.joined(separator: ",") : "offline"
            Task { @MainActor in
                defer { lastNetwork = key }
                guard let last = lastNetwork, last != key, key != "offline" else { return }
                check()
            }
        }
        m.start(queue: DispatchQueue(label: "dipash.dns.path"))
        monitor = m
    }

    /// Asks the resolver a real DNS question (example.com, type A) over HTTPS. Only a proper DNS answer counts.
    private static func answers(_ url: URL) async -> Bool {
        guard var parts = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return false }
        parts.queryItems = [URLQueryItem(name: "dns", value: question)]
        guard let probe = parts.url else { return false }
        var req = URLRequest(url: probe, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 4)
        req.setValue("application/dns-message", forHTTPHeaderField: "Accept")
        let session = URLSession(configuration: .ephemeral)
        defer { session.finishTasksAndInvalidate() }
        for attempt in 0..<2 {
            if let (data, resp) = try? await session.data(for: req),
               let http = resp as? HTTPURLResponse, http.statusCode == 200, data.count >= 12 {
                return true
            }
            if attempt == 0 { try? await Task.sleep(nanoseconds: 1_000_000_000) }
        }
        return false
    }

    /// The DNS wire query for example.com A, base64url without padding (RFC 8484 GET).
    private static let question: String = {
        var b: [UInt8] = [0, 0, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0]
        for label in ["example", "com"] { b.append(UInt8(label.utf8.count)); b.append(contentsOf: label.utf8) }
        b.append(contentsOf: [0, 0, 1, 0, 1])
        return Data(b).base64EncodedString()
            .replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
    }()
}
