import Foundation
#if canImport(Security)
import Security
#endif

/// Where sign-in keys live. On iPhone: the Keychain, this device only, never in backups or logs.
protocol SecretStore: AnyObject {
    func get(_ key: String) -> String?
    func put(_ key: String, _ value: String)
    func remove(_ key: String)
}

final class MemorySecretStore: SecretStore {
    private var values: [String: String] = [:]
    func get(_ key: String) -> String? { values[key] }
    func put(_ key: String, _ value: String) { values[key] = value }
    func remove(_ key: String) { values[key] = nil }
}

#if canImport(Security) && !os(Linux)
final class KeychainSecretStore: SecretStore {
    private let service = "com.dipash.app.secrets"

    private func query(_ key: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: key]
    }

    func get(_ key: String) -> String? {
        var q = query(key)
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var out: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let data = out as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    func put(_ key: String, _ value: String) {
        remove(key)
        var q = query(key)
        q[kSecValueData as String] = Data(value.utf8)
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(q as CFDictionary, nil)
    }

    func remove(_ key: String) { SecItemDelete(query(key) as CFDictionary) }
}
#endif
