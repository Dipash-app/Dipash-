import Foundation
#if canImport(CryptoKit)
import CryptoKit
#else
import Crypto
#endif

/// The cryptography behind Dipash Connect, byte for byte the same as Dipash for Android, so iPhones, iPads and
/// Android devices pair with each other.
///
/// Pairing: both devices make a fresh P-256 key and agree a secret (ECDH). The device that starts sends only a hash
/// of its key first (a commitment) and reveals it after seeing the other's, so nobody in the middle can try keys
/// until the 6-digit codes match. A mismatch ends the attempt. Every later connection derives fresh session keys from
/// the pairing key and two random nonces; every message is AES-256-GCM with a counter.
enum ConnectCrypto {
    static func random(_ n: Int = 16) -> Data {
        var g = SystemRandomNumberGenerator()
        return Data((0..<n).map { _ in UInt8.random(in: 0...255, using: &g) })
    }

    static func sha256(_ parts: Data...) -> Data {
        var h = SHA256()
        parts.forEach { h.update(data: $0) }
        return Data(h.finalize())
    }

    static func hmac(_ key: Data, _ parts: Data...) -> Data { hmac(key, parts) }

    static func hmac(_ key: Data, _ parts: [Data]) -> Data {
        var m = HMAC<SHA256>(key: SymmetricKey(data: key))
        parts.forEach { m.update(data: $0) }
        return Data(m.finalize())
    }

    /// HKDF-SHA256 (RFC 5869), one 32-byte block, as Android does it.
    static func hkdf(_ secret: Data, _ info: String, salt: Data = Data(count: 32)) -> Data {
        let prk = hmac(salt, secret)
        return hmac(prk, Data(info.utf8), Data([1]))
    }

    static func newKey() -> P256.KeyAgreement.PrivateKey { P256.KeyAgreement.PrivateKey() }

    /// X.509 SubjectPublicKeyInfo DER: what Java's `PublicKey.getEncoded()` gives.
    static func publicBytes(_ k: P256.KeyAgreement.PrivateKey) -> Data { k.publicKey.derRepresentation }

    /// The ECDH secret (the shared point's x-coordinate), as Java's KeyAgreement gives it.
    static func agree(_ own: P256.KeyAgreement.PrivateKey, _ peerPublic: Data) throws -> Data {
        let peer = try P256.KeyAgreement.PublicKey(derRepresentation: peerPublic)
        let s = try own.sharedSecretFromKeyAgreement(with: peer)
        return s.withUnsafeBytes { Data($0) }
    }

    /// The 6-digit code both screens work out.
    static func code(_ secret: Data, _ initiatorPublic: Data, _ responderPublic: Data) -> String {
        let h = [UInt8](hmac(secret, Data("dipash-code".utf8), initiatorPublic, responderPublic))
        let v = (UInt32(h[0]) << 24 | UInt32(h[1]) << 16 | UInt32(h[2]) << 8 | UInt32(h[3])) & 0x7fff_ffff
        let s = String(v % 1_000_000)
        return String(repeating: "0", count: 6 - s.count) + s
    }

    static func pairKey(_ secret: Data, _ initiatorPublic: Data, _ responderPublic: Data) -> Data {
        hkdf(secret, "dipash-pair", salt: sha256(initiatorPublic, responderPublic))
    }

    /// Session keys for one connection; `initiator` is the device that connected.
    static func channel(_ pairKey: Data, initiatorNonce: Data, responderNonce: Data, initiator: Bool) -> SecureChannel {
        let salt = sha256(initiatorNonce, responderNonce)
        let toResponder = hkdf(pairKey, "dipash-i2r", salt: salt)
        let toInitiator = hkdf(pairKey, "dipash-r2i", salt: salt)
        return initiator ? SecureChannel(send: toResponder, receive: toInitiator) : SecureChannel(send: toInitiator, receive: toResponder)
    }

    static func constantTimeEquals(_ a: String, _ b: String) -> Bool {
        let x = [UInt8](a.utf8), y = [UInt8](b.utf8)
        guard x.count == y.count else { return false }
        var d: UInt8 = 0
        for i in 0..<x.count { d |= x[i] ^ y[i] }
        return d == 0
    }

    /// PBKDF2-HMAC-SHA256, as Java's PBKDF2WithHmacSHA256 (used by the sync file).
    static func pbkdf2(_ password: String, salt: Data, rounds: Int, length: Int = 32) -> Data {
        let key = SymmetricKey(data: Data(password.utf8))
        var out = Data()
        var block: UInt32 = 1
        while out.count < length {
            var m = HMAC<SHA256>(key: key)
            m.update(data: salt)
            m.update(data: Data([UInt8(block >> 24 & 0xff), UInt8(block >> 16 & 0xff), UInt8(block >> 8 & 0xff), UInt8(block & 0xff)]))
            var u = [UInt8](Data(m.finalize()))
            var t = u
            if rounds > 1 {
                for _ in 1..<rounds {
                    u = [UInt8](Data(HMAC<SHA256>.authenticationCode(for: u, using: key)))
                    for i in 0..<t.count { t[i] ^= u[i] }
                }
            }
            out.append(contentsOf: t)
            block += 1
        }
        return out.prefix(length)
    }
}

enum ConnectError: Error, LocalizedError {
    case message(String)
    case security(String)
    var errorDescription: String? { switch self { case .message(let m), .security(let m): return m } }
}

/// AES-256-GCM in both directions with message counters: a replayed, dropped or reordered message fails to open.
final class SecureChannel {
    private let sendKey: SymmetricKey
    private let receiveKey: SymmetricKey
    private var sent: UInt64 = 0
    private var received: UInt64 = 0
    private let lock = NSLock()

    init(send: Data, receive: Data) { sendKey = SymmetricKey(data: send); receiveKey = SymmetricKey(data: receive) }

    private static func be(_ n: UInt64) -> Data { Data((0..<8).map { UInt8(n >> (56 - 8 * $0) & 0xff) }) }
    private static func iv(_ n: UInt64) -> Data { Data(count: 4) + be(n) }

    func seal(_ plain: Data) throws -> Data {
        lock.lock(); defer { lock.unlock() }
        let n = sent
        let box = try AES.GCM.seal(plain, using: sendKey, nonce: try AES.GCM.Nonce(data: SecureChannel.iv(n)))
        sent += 1
        return SecureChannel.be(n) + box.ciphertext + box.tag
    }

    func open(_ data: Data) throws -> Data {
        lock.lock(); defer { lock.unlock() }
        let b = [UInt8](data)
        guard b.count >= 24 else { throw ConnectError.security("Message too short") }
        let n = b[0..<8].reduce(UInt64(0)) { $0 << 8 | UInt64($1) }
        guard n == received else { throw ConnectError.security("Message out of order") }
        do {
            let box = try AES.GCM.SealedBox(nonce: try AES.GCM.Nonce(data: SecureChannel.iv(n)), ciphertext: Data(b[8..<(b.count - 16)]), tag: Data(b[(b.count - 16)...]))
            let plain = try AES.GCM.open(box, using: receiveKey)
            received += 1
            return plain
        } catch { throw ConnectError.security("Message could not be verified") }
    }
}

/// The sync file: MAGIC · salt(16) · iv(12) · AES-256-GCM(data), the header authenticated too; the key is
/// PBKDF2-SHA256 (210,000 rounds) of the user's passphrase. Same format as Dipash for Android.
enum SyncCodec {
    static let magic = Data("DIPASH-SYNC-1".utf8)
    static let rounds = 210_000
    static let minPassphrase = 8
    private static var cache: [String: Data] = [:]
    private static let lock = NSLock()

    static func key(_ passphrase: String, _ salt: Data) -> Data {
        let k = passphrase + "\u{0}" + salt.base64EncodedString()
        lock.lock()
        if let hit = cache[k] { lock.unlock(); return hit }
        lock.unlock()
        let v = ConnectCrypto.pbkdf2(passphrase, salt: salt, rounds: rounds)
        lock.lock(); cache[k] = v; lock.unlock()
        return v
    }

    static func encrypt(_ data: Data, passphrase: String) throws -> Data {
        let salt = ConnectCrypto.random(16), iv = ConnectCrypto.random(12)
        let header = magic + salt + iv
        let box = try AES.GCM.seal(data, using: SymmetricKey(data: key(passphrase, salt)), nonce: try AES.GCM.Nonce(data: iv), authenticating: header)
        return header + box.ciphertext + box.tag
    }

    static func decrypt(_ file: Data, passphrase: String) throws -> Data {
        let b = [UInt8](file)
        let h = magic.count + 28
        guard b.count >= h + 16, Data(b[0..<magic.count]) == magic else { throw ConnectError.message("That isn't a Dipash sync file") }
        let salt = Data(b[magic.count..<(magic.count + 16)]), iv = Data(b[(magic.count + 16)..<h])
        do {
            let box = try AES.GCM.SealedBox(nonce: try AES.GCM.Nonce(data: iv), ciphertext: Data(b[h..<(b.count - 16)]), tag: Data(b[(b.count - 16)...]))
            return try AES.GCM.open(box, using: SymmetricKey(data: key(passphrase, salt)), authenticating: Data(b[0..<h]))
        } catch { throw ConnectError.message("Wrong passphrase, or the file was changed") }
    }
}
