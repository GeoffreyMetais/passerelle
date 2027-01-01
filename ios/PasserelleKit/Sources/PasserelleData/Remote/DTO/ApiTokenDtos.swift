import Foundation

internal struct ApiTokenDto: Codable, Sendable {
    let id: String
    let name: String
    let tokenPrefix: String
    let scopes: [String]
    let expiresAt: String?
    let lastUsedAt: String?
    let createdAt: String

    enum CodingKeys: String, CodingKey {
        case id, name, tokenPrefix, scopes, expiresAt, lastUsedAt, createdAt
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        name = try container.decode(String.self, forKey: .name)
        tokenPrefix = try container.decode(String.self, forKey: .tokenPrefix)
        scopes = try container.decodeIfPresent([String].self, forKey: .scopes) ?? []
        expiresAt = try container.decodeIfPresent(String.self, forKey: .expiresAt)
        lastUsedAt = try container.decodeIfPresent(String.self, forKey: .lastUsedAt)
        createdAt = try container.decode(String.self, forKey: .createdAt)
    }
}

internal struct CreateApiTokenBodyDto: Codable, Sendable {
    let name: String
    let scopes: [String]
    let expiresInSeconds: Int64?
}

internal struct CreatedApiTokenDto: Codable, Sendable {
    let token: ApiTokenDto
    let secret: String
}
