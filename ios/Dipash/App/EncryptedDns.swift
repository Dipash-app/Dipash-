import Foundation
import Network

/// Encrypted DNS for the whole app (iOS 16+ privacy context): every URLSession and Network connection
/// Dipash makes looks names up through the chosen DNS-over-HTTPS resolver instead of plain DNS.
/// If the phone already has an encrypted DNS profile, iOS keeps using that one.
/// VLC's own video connections don't go through Apple's networking, so they may still use the phone's DNS.
///
/// Fallback: right after it is turned on, the resolver is checked once. If it can't be reached (a network that
/// blocks it, a captive portal), the app goes back to the phone's own DNS until the next launch or change,
/// so nothing stops working. Names only your home network knows (like "nas.lan") can't be found through a
/// public resolver: use the server's IP address, or choose "Phone's own".
@MainActor
enum EncryptedDns {
    /// Shown in Settings → Network when the fallback is in use.
    static var note: String?
    private static var generation = 0

    static func apply(_ choice: DnsChoice) {
        generation += 1
        let mine = generation
        note = nil
        let ctx = NWParameters.PrivacyContext.default
        guard let s = choice.url, let url = URL(string: s) else {
            ctx.requireEncryptedNameResolution(false, fallbackResolver: nil)
            return
        }
        let servers = choice.servers.map { NWEndpoint.hostPort(host: NWEndpoint.Host($0), port: 443) }
        ctx.requireEncryptedNameResolution(true, fallbackResolver: .https(url, serverAddresses: servers))
        Task {
            let ok = await reachable(url)
            guard mine == generation, !ok else { return }
            ctx.requireEncryptedNameResolution(false, fallbackResolver: nil)
            note = "\(choice.label) couldn't be reached on this network, so Dipash is using the phone's own DNS for now."
        }
    }

    /// Any HTTP answer from the resolver means it works; only a network failure counts as unreachable.
    private static func reachable(_ url: URL) async -> Bool {
        var req = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 6)
        req.httpMethod = "HEAD"
        let session = URLSession(configuration: .ephemeral)
        defer { session.finishTasksAndInvalidate() }
        for attempt in 0..<2 {
            if (try? await session.data(for: req)) != nil { return true }
            if attempt == 0 { try? await Task.sleep(nanoseconds: 1_500_000_000) }
        }
        return false
    }
}
