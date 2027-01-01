import Foundation

internal enum AnyJsonValue: Codable, Sendable {
    case string(String)
    case int(Int64)
    case double(Double)
    case bool(Bool)
    case null
    case array([AnyJsonValue])
    case object([String: AnyJsonValue])

    init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() {
            self = .null
        } else if let boolVal = try? container.decode(Bool.self) {
            self = .bool(boolVal)
        } else if let intVal = try? container.decode(Int64.self) {
            self = .int(intVal)
        } else if let doubleVal = try? container.decode(Double.self) {
            self = .double(doubleVal)
        } else if let stringVal = try? container.decode(String.self) {
            self = .string(stringVal)
        } else if let arrayVal = try? container.decode([AnyJsonValue].self) {
            self = .array(arrayVal)
        } else if let dictVal = try? container.decode([String: AnyJsonValue].self) {
            self = .object(dictVal)
        } else {
            throw DecodingError.dataCorruptedError(
                in: container,
                debugDescription: "Unsupported JSON metadata value"
            )
        }
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .string(let val): try container.encode(val)
        case .int(let val): try container.encode(val)
        case .double(let val): try container.encode(val)
        case .bool(let val): try container.encode(val)
        case .null: try container.encodeNil()
        case .array(let val): try container.encode(val)
        case .object(let val): try container.encode(val)
        }
    }

    var stringRepresentation: String? {
        switch self {
        case .null: return nil
        case .string(let val): return val
        case .int(let val): return String(val)
        case .double(let val): return String(val)
        case .bool(let val): return val ? "true" : "false"
        case .array, .object:
            guard let data = try? JSONEncoder().encode(self) else { return nil }
            return String(data: data, encoding: .utf8)
        }
    }
}

internal struct AuditEventDto: Codable, Sendable {
    let id: String
    let createdAt: String
    let eventType: String
    let actorUserId: String?
    let actorUsername: String?
    let targetType: String?
    let targetId: String?
    let summary: String
    let ipRedacted: String?
    let metadata: [String: AnyJsonValue]?
}

internal struct AuditPageDto: Codable, Sendable {
    let events: [AuditEventDto]
    let nextCursor: String?

    enum CodingKeys: String, CodingKey {
        case events, nextCursor
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        events = try container.decodeIfPresent([AuditEventDto].self, forKey: .events) ?? []
        nextCursor = try container.decodeIfPresent(String.self, forKey: .nextCursor)
    }
}

internal struct WebhookDto: Codable, Sendable {
    let id: String
    let name: String
    let preset: String
    let url: String
    let hasSecret: Bool
    let events: [String]
    let isEnabled: Bool
    let lastStatus: Int?
    let lastError: String?
    let lastTriggeredAt: String?
    let createdAt: String

    enum CodingKeys: String, CodingKey {
        case id, name, preset, url, hasSecret, events, isEnabled, lastStatus, lastError, lastTriggeredAt, createdAt
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        name = try container.decode(String.self, forKey: .name)
        preset = try container.decode(String.self, forKey: .preset)
        url = try container.decode(String.self, forKey: .url)
        hasSecret = try container.decodeIfPresent(Bool.self, forKey: .hasSecret) ?? false
        events = try container.decodeIfPresent([String].self, forKey: .events) ?? []
        isEnabled = try container.decodeIfPresent(Bool.self, forKey: .isEnabled) ?? true
        lastStatus = try container.decodeIfPresent(Int.self, forKey: .lastStatus)
        lastError = try container.decodeIfPresent(String.self, forKey: .lastError)
        lastTriggeredAt = try container.decodeIfPresent(String.self, forKey: .lastTriggeredAt)
        createdAt = try container.decode(String.self, forKey: .createdAt)
    }
}

internal struct CreateWebhookBodyDto: Codable, Sendable {
    let name: String
    let preset: String
    let url: String
    let secret: String?
    let events: [String]
    let isEnabled: Bool
}

internal struct UpdateWebhookBodyDto: Codable, Sendable {
    let name: String?
    let preset: String?
    let url: String?
    let secret: String?
    let clearSecret: Bool
    let events: [String]?
    let isEnabled: Bool?
}

internal struct WebhookTestResultDto: Codable, Sendable {
    let ok: Bool
    let statusCode: Int?
    let error: String?
}

internal struct StorageStatsDto: Codable, Sendable {
    let dbBytes: Int64
    let uploadsBytes: Int64
    let thumbnailsBytes: Int64
    let expiredOrRevokedSharesCount: Int64
    let orphanUploadsCount: Int64
    let orphanUploadsBytes: Int64

    enum CodingKeys: String, CodingKey {
        case dbBytes, uploadsBytes, thumbnailsBytes
        case expiredOrRevokedSharesCount, orphanUploadsCount, orphanUploadsBytes
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        dbBytes = try container.decodeIfPresent(Int64.self, forKey: .dbBytes) ?? 0
        uploadsBytes = try container.decodeIfPresent(Int64.self, forKey: .uploadsBytes) ?? 0
        thumbnailsBytes = try container.decodeIfPresent(Int64.self, forKey: .thumbnailsBytes) ?? 0
        expiredOrRevokedSharesCount = try container.decodeIfPresent(Int64.self, forKey: .expiredOrRevokedSharesCount) ?? 0
        orphanUploadsCount = try container.decodeIfPresent(Int64.self, forKey: .orphanUploadsCount) ?? 0
        orphanUploadsBytes = try container.decodeIfPresent(Int64.self, forKey: .orphanUploadsBytes) ?? 0
    }
}

internal struct StorageCleanupBodyDto: Codable, Sendable {
    let purgeExpiredShares: Bool
    let purgeOrphanUploads: Bool
    let clearThumbnailCache: Bool
}

internal struct StorageCleanupResultDto: Codable, Sendable {
    let freedBytes: Int64
    let removedItems: Int64

    enum CodingKeys: String, CodingKey {
        case freedBytes, removedItems
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        freedBytes = try container.decodeIfPresent(Int64.self, forKey: .freedBytes) ?? 0
        removedItems = try container.decodeIfPresent(Int64.self, forKey: .removedItems) ?? 0
    }
}
