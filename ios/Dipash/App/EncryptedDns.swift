import Foundation
import Network

/// Encrypted DNS for the whole app (iOS 16+ privacy context): every URLSession and Network connection
/// Dipash makes looks names up through the chosen DNS-over-HTTPS resolver instead of plain DNS.
/// If the phone already has an encrypted DNS profile, iOS keeps using that one.
/// VLC's own video connections don't go through Apple's networking, so they may still use the phone's DNS.
enum EncryptedDns {
    static func apply(_ choice: DnsChoice) {
        let ctx = NWParameters.PrivacyContext.default
        guard let s = choice.url, let url = URL(string: s) else {
            ctx.requireEncryptedNameResolution(false, fallbackResolver: nil)
            return
        }
        let servers = choice.servers.map { NWEndpoint.hostPort(host: NWEndpoint.Host($0), port: 443) }
        ctx.requireEncryptedNameResolution(true, fallbackResolver: .https(url, serverAddresses: servers))
    }
}
