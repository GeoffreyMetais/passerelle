import Foundation
import PasserelleDomain

/// Thread-safe reactive state broadcaster exposing a synchronous snapshot and `AsyncStream` updates.
public final class StateBroadcaster<Value: Sendable>: @unchecked Sendable {
    private let lock = NSLock()
    private var _value: Value
    private var continuations: [UUID: AsyncStream<Value>.Continuation] = [:]

    public init(_ initialValue: Value) {
        self._value = initialValue
    }

    public var value: Value {
        lock.lock()
        defer { lock.unlock() }
        return _value
    }

    public func stream() -> AsyncStream<Value> {
        let id = UUID()
        return AsyncStream { continuation in
            let snapshot: Value = lock.withLock {
                continuations[id] = continuation
                return _value
            }
            continuation.yield(snapshot)
            continuation.onTermination = { [weak self] _ in
                self?.removeContinuation(id: id)
            }
        }
    }

    public func set(_ newValue: Value) {
        let activeContinuations: [AsyncStream<Value>.Continuation] = lock.withLock {
            _value = newValue
            return Array(continuations.values)
        }
        for continuation in activeContinuations {
            continuation.yield(newValue)
        }
    }

    public func update(_ transform: (Value) -> Value) {
        let (nextValue, activeContinuations): (Value, [AsyncStream<Value>.Continuation]) = lock.withLock {
            let next = transform(_value)
            _value = next
            return (next, Array(continuations.values))
        }
        for continuation in activeContinuations {
            continuation.yield(nextValue)
        }
    }

    private func removeContinuation(id: UUID) {
        lock.lock()
        continuations.removeValue(forKey: id)
        lock.unlock()
    }
}

public extension StateBroadcaster where Value: Equatable {
    func setIfChanged(_ newValue: Value) {
        let activeContinuations: [AsyncStream<Value>.Continuation]? = lock.withLock {
            guard _value != newValue else { return nil }
            _value = newValue
            return Array(continuations.values)
        }
        guard let activeContinuations else { return }
        for continuation in activeContinuations {
            continuation.yield(newValue)
        }
    }
}

private extension NSLock {
    func withLock<T>(_ body: () -> T) -> T {
        lock()
        defer { unlock() }
        return body()
    }
}

/// Key-value persistence abstraction mirroring KMP `LocalKeyValueStore`.
public protocol LocalKeyValueStore: Sendable {
    func getString(key: String) -> String?
    func putString(key: String, value: String)
    func remove(key: String)
}

/// Thread-safe in-memory key-value store for unit tests and ephemeral contexts.
public final class InMemoryKeyValueStore: LocalKeyValueStore, @unchecked Sendable {
    private let lock = NSLock()
    private var storage: [String: String] = [:]

    public init() {}

    public func getString(key: String) -> String? {
        lock.withLock { storage[key] }
    }

    public func putString(key: String, value: String) {
        lock.withLock { storage[key] = value }
    }

    public func remove(key: String) {
        lock.withLock { _ = storage.removeValue(forKey: key) }
    }
}

/// `UserDefaults`-backed key-value store for persistent client preferences and caches.
public final class UserDefaultsKeyValueStore: LocalKeyValueStore, @unchecked Sendable {
    private let defaults: UserDefaults

    public init(userDefaults: UserDefaults = .standard) {
        self.defaults = userDefaults
    }

    public func getString(key: String) -> String? {
        defaults.string(forKey: key)
    }

    public func putString(key: String, value: String) {
        defaults.set(value, forKey: key)
    }

    public func remove(key: String) {
        defaults.removeObject(forKey: key)
    }
}

/// In-memory reactive `SessionStore` suitable for tests and non-persistent contexts.
public final class InMemorySessionStore: SessionStore, @unchecked Sendable {
    private let broadcaster: StateBroadcaster<StoredSession?>

    public init(initialSession: StoredSession? = nil) {
        self.broadcaster = StateBroadcaster(initialSession)
    }

    public var currentSession: StoredSession? {
        broadcaster.value
    }

    public func observeSession() -> AsyncStream<StoredSession?> {
        broadcaster.stream()
    }

    public func save(_ session: StoredSession) {
        broadcaster.set(session)
    }

    public func clear() {
        broadcaster.set(nil)
    }
}

/// Key-value backed reactive `SessionStore` persisting `StoredSession` JSON across launches.
public final class KeyValueSessionStore: SessionStore, @unchecked Sendable {
    private enum Keys {
        static let session = "passerelle_stored_session_v1"
    }

    private struct CodableSession: Codable {
        let accessToken: String
        let refreshToken: String
        let publicBaseUrl: String
    }

    private let keyValueStore: any LocalKeyValueStore
    private let broadcaster: StateBroadcaster<StoredSession?>

    public init(keyValueStore: any LocalKeyValueStore) {
        self.keyValueStore = keyValueStore
        let initial = Self.load(from: keyValueStore)
        self.broadcaster = StateBroadcaster(initial)
    }

    public var currentSession: StoredSession? {
        broadcaster.value
    }

    public func observeSession() -> AsyncStream<StoredSession?> {
        broadcaster.stream()
    }

    public func save(_ session: StoredSession) {
        let payload = CodableSession(
            accessToken: session.accessToken,
            refreshToken: session.refreshToken,
            publicBaseUrl: session.publicBaseUrl
        )
        if let data = try? JSONEncoder().encode(payload),
           let raw = String(data: data, encoding: .utf8) {
            keyValueStore.putString(key: Keys.session, value: raw)
        }
        broadcaster.set(session)
    }

    public func clear() {
        keyValueStore.remove(key: Keys.session)
        broadcaster.set(nil)
    }

    private static func load(from store: any LocalKeyValueStore) -> StoredSession? {
        guard let raw = store.getString(key: Keys.session),
              let data = raw.data(using: .utf8),
              let decoded = try? JSONDecoder().decode(CodableSession.self, from: data) else {
            return nil
        }
        return StoredSession(
            accessToken: decoded.accessToken,
            refreshToken: decoded.refreshToken,
            publicBaseUrl: decoded.publicBaseUrl
        )
    }
}

/// Reactive theme preference store backed by `LocalKeyValueStore`.
public final class KeyValueThemePreferenceStore: ThemePreferenceStore, @unchecked Sendable {
    private enum Keys {
        static let themeMode = "theme_mode"
    }

    private let keyValueStore: any LocalKeyValueStore
    private let broadcaster: StateBroadcaster<ThemeMode>

    public init(keyValueStore: any LocalKeyValueStore) {
        self.keyValueStore = keyValueStore
        let storedRaw = keyValueStore.getString(key: Keys.themeMode)
        let initial = storedRaw.flatMap { raw in
            ThemeMode.allCases.first { $0.rawValue.caseInsensitiveCompare(raw) == .orderedSame }
        } ?? .system
        self.broadcaster = StateBroadcaster(initial)
    }

    public var currentThemeMode: ThemeMode {
        broadcaster.value
    }

    public func observeThemeMode() -> AsyncStream<ThemeMode> {
        broadcaster.stream()
    }

    public func setThemeMode(_ mode: ThemeMode) {
        keyValueStore.putString(key: Keys.themeMode, value: mode.rawValue)
        broadcaster.set(mode)
    }
}

/// Configurable server URL provider persisted via `LocalKeyValueStore`.
public actor ConfigurableServerUrlProvider: ServerUrlProvider {
    private enum Keys {
        static let serverUrl = "passerelle_server_url_v1"
    }

    private let keyValueStore: any LocalKeyValueStore
    private let defaultUrl: String
    private var cachedUrl: String?

    public nonisolated var isServerUrlConfigurable: Bool { true }

    public init(keyValueStore: any LocalKeyValueStore, defaultUrl: String = "") {
        self.keyValueStore = keyValueStore
        self.defaultUrl = Self.normalize(defaultUrl)
    }

    public func getServerUrl() async -> String {
        if let cachedUrl {
            return cachedUrl
        }
        let resolved = keyValueStore.getString(key: Keys.serverUrl).map(Self.normalize) ?? defaultUrl
        cachedUrl = resolved
        return resolved
    }

    public func setServerUrl(_ url: String) async {
        let normalized = Self.normalize(url)
        cachedUrl = normalized
        if normalized.isEmpty {
            keyValueStore.remove(key: Keys.serverUrl)
        } else {
            keyValueStore.putString(key: Keys.serverUrl, value: normalized)
        }
    }

    private static func normalize(_ url: String) -> String {
        var trimmed = url.trimmingCharacters(in: .whitespacesAndNewlines)
        while trimmed.hasSuffix("/") {
            trimmed.removeLast()
        }
        return trimmed
    }
}
