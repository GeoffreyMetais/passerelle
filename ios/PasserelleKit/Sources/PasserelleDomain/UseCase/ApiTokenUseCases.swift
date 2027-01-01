import Foundation

public struct ObserveApiTokensUseCase: Sendable {
    private let repository: ApiTokenRepository

    public init(repository: ApiTokenRepository) {
        self.repository = repository
    }

    public var currentValue: [ApiTokenInfo] {
        repository.currentTokens
    }

    public func callAsFunction() -> AsyncStream<[ApiTokenInfo]> {
        repository.observeTokens()
    }
}

public struct RefreshApiTokensUseCase: Sendable {
    private let repository: ApiTokenRepository

    public init(repository: ApiTokenRepository) {
        self.repository = repository
    }

    public func callAsFunction() async -> Resource<[ApiTokenInfo]> {
        await repository.getTokens()
    }
}

public struct CreateApiTokenUseCase: Sendable {
    private let repository: ApiTokenRepository

    public init(repository: ApiTokenRepository) {
        self.repository = repository
    }

    public func callAsFunction(
        name: String,
        scopes: [ApiTokenScope],
        expiresInSeconds: Int64?
    ) async -> Resource<CreatedApiToken> {
        let trimmedName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedName.isEmpty {
            return .error(.validationError(field: "name", reason: "Token name must not be blank"))
        }
        var seen = Set<ApiTokenScope>()
        var distinctScopes: [ApiTokenScope] = []
        for scope in scopes where seen.insert(scope).inserted {
            distinctScopes.append(scope)
        }
        if distinctScopes.isEmpty {
            return .error(.validationError(field: "scopes", reason: "Select at least one scope"))
        }
        if let expiresInSeconds, expiresInSeconds <= 0 {
            return .error(.validationError(field: "expiresInSeconds", reason: "Expiration duration must be positive"))
        }
        return await repository.createToken(
            name: trimmedName,
            scopes: distinctScopes,
            expiresInSeconds: expiresInSeconds
        )
    }
}

public struct DeleteApiTokenUseCase: Sendable {
    private let repository: ApiTokenRepository

    public init(repository: ApiTokenRepository) {
        self.repository = repository
    }

    public func callAsFunction(id: String) async -> Resource<Void> {
        await repository.deleteToken(id: id)
    }
}
