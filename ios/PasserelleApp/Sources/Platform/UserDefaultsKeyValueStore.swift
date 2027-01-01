import Foundation
import PasserelleData

/// App-scoped `UserDefaults`-backed `LocalKeyValueStore` wrapper supporting standard or App Group suites.
final class AppUserDefaultsKeyValueStore: LocalKeyValueStore, @unchecked Sendable {
    private let defaults: UserDefaults

    init(userDefaults: UserDefaults = .standard) {
        self.defaults = userDefaults
    }

    convenience init(suiteName: String?) {
        if let suiteName, let suiteDefaults = UserDefaults(suiteName: suiteName) {
            self.init(userDefaults: suiteDefaults)
        } else {
            self.init(userDefaults: .standard)
        }
    }

    func getString(key: String) -> String? {
        defaults.string(forKey: key)
    }

    func putString(key: String, value: String) {
        defaults.set(value, forKey: key)
    }

    func remove(key: String) {
        defaults.removeObject(forKey: key)
    }
}
