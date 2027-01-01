import Foundation
import PasserelleData
import PasserelleDomain
#if canImport(Security)
import Security
#endif

/// Keychain-backed `SessionStore` with reactive `AsyncStream<StoredSession?>` updates.
final class KeychainSessionStore: SessionStore, @unchecked Sendable {
    private enum Constants {
        static let service = "fr.passerelle.ios.session"
        static let account = "active_session_v1"
    }

    private struct CodableSession: Codable {
        let accessToken: String
        let refreshToken: String
        let publicBaseUrl: String
    }

    private let lock = NSLock()
    private let broadcaster: StateBroadcaster<StoredSession?>

    init() {
        let initial = Self.readFromKeychain()
        self.broadcaster = StateBroadcaster(initial)
    }

    var currentSession: StoredSession? {
        broadcaster.value
    }

    func observeSession() -> AsyncStream<StoredSession?> {
        broadcaster.stream()
    }

    func save(_ session: StoredSession) {
        lock.withLock {
            Self.writeToKeychain(session)
        }
        broadcaster.set(session)
    }

    func clear() {
        lock.withLock {
            Self.deleteFromKeychain()
        }
        broadcaster.set(nil)
    }

    private static func readFromKeychain() -> StoredSession? {
        #if canImport(Security)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Constants.service,
            kSecAttrAccount as String: Constants.account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var result: AnyObject?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        guard status == errSecSuccess,
              let data = result as? Data,
              let decoded = try? JSONDecoder().decode(CodableSession.self, from: data) else {
            return nil
        }
        return StoredSession(
            accessToken: decoded.accessToken,
            refreshToken: decoded.refreshToken,
            publicBaseUrl: decoded.publicBaseUrl
        )
        #else
        return nil
        #endif
    }

    private static func writeToKeychain(_ session: StoredSession) {
        #if canImport(Security)
        let payload = CodableSession(
            accessToken: session.accessToken,
            refreshToken: session.refreshToken,
            publicBaseUrl: session.publicBaseUrl
        )
        guard let data = try? JSONEncoder().encode(payload) else { return }

        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Constants.service,
            kSecAttrAccount as String: Constants.account,
        ]
        let attributes: [String: Any] = [
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
        ]

        let status = SecItemUpdate(query as CFDictionary, attributes as CFDictionary)
        if status == errSecItemNotFound {
            var addQuery = query
            addQuery[kSecValueData as String] = data
            addQuery[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
            SecItemAdd(addQuery as CFDictionary, nil)
        }
        #else
        _ = session
        #endif
    }

    private static func deleteFromKeychain() {
        #if canImport(Security)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Constants.service,
            kSecAttrAccount as String: Constants.account,
        ]
        SecItemDelete(query as CFDictionary)
        #endif
    }
}

private extension NSLock {
    func withLock<T>(_ body: () -> T) -> T {
        lock()
        defer { unlock() }
        return body()
    }
}
