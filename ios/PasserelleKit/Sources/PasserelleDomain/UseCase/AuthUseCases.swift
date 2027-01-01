import Foundation

public struct LoginUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public func callAsFunction(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<LoginResult> {
        guard let normalizedUrl = Self.normalizeServerUrl(serverUrl) else {
            return .error(.validationError(field: "serverUrl", reason: "Invalid URL scheme"))
        }
        let normalizedUser = username.trimmingCharacters(in: .whitespacesAndNewlines)
        if normalizedUser.isEmpty {
            return .error(.validationError(field: "username", reason: "Username is required"))
        }
        if password.isEmpty {
            return .error(.validationError(field: "password", reason: "Password is required"))
        }
        return await authRepository.login(
            serverUrl: normalizedUrl,
            username: normalizedUser,
            password: password,
            deviceName: deviceName
        )
    }

    public static func normalizeServerUrl(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || trimmed.contains(where: \.isWhitespace) {
            return nil
        }

        let lower = trimmed.lowercased()
        let withScheme: String
        if lower.hasPrefix("https://") {
            let suffix = trimmed.dropFirst("https://".count)
            withScheme = "https://" + suffix
        } else if lower.hasPrefix("http://") {
            let suffix = trimmed.dropFirst("http://".count)
            withScheme = "http://" + suffix
        } else if trimmed.contains("://") {
            return nil
        } else if trimmed.hasPrefix("/") || trimmed.hasPrefix(":") {
            return nil
        } else {
            withScheme = "https://\(trimmed)"
        }

        var normalized = withScheme
        while normalized.hasSuffix("/") {
            normalized.removeLast()
        }

        guard let range = normalized.range(of: "://") else {
            return nil
        }
        let hostPart = String(normalized[range.upperBound...])
        if hostPart.isEmpty || hostPart.hasPrefix("/") {
            return nil
        }
        return normalized
    }
}

public struct LogoutUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public func callAsFunction() async -> Resource<Void> {
        await authRepository.logout()
    }
}

public struct ObserveAuthStateUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public var currentValue: Bool {
        authRepository.currentIsAuthenticated
    }

    public func callAsFunction() -> AsyncStream<Bool> {
        authRepository.observeIsAuthenticated()
    }
}
