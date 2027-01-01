import Foundation

public enum ApiTokenScope: String, Equatable, Sendable, CaseIterable {
    case filesRead = "files:read"
    case filesWrite = "files:write"
    case sharesRead = "shares:read"
    case sharesWrite = "shares:write"
    case requestsWrite = "requests:write"

    public static func fromWireValue(_ value: String) -> ApiTokenScope? {
        allCases.first { $0.rawValue == value }
    }
}

public struct ApiTokenInfo: Equatable, Sendable, Identifiable {
    public let id: String
    public let name: String
    public let tokenPrefix: String
    public let scopes: [ApiTokenScope]
    public let expiresAt: Date?
    public let lastUsedAt: Date?
    public let createdAt: Date

    public init(
        id: String,
        name: String,
        tokenPrefix: String,
        scopes: [ApiTokenScope],
        expiresAt: Date? = nil,
        lastUsedAt: Date? = nil,
        createdAt: Date
    ) {
        self.id = id
        self.name = name
        self.tokenPrefix = tokenPrefix
        self.scopes = scopes
        self.expiresAt = expiresAt
        self.lastUsedAt = lastUsedAt
        self.createdAt = createdAt
    }
}

public struct CreatedApiToken: Equatable, Sendable {
    public let token: ApiTokenInfo
    public let secret: String

    public init(token: ApiTokenInfo, secret: String) {
        self.token = token
        self.secret = secret
    }
}
