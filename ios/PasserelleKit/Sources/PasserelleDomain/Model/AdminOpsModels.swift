import Foundation

public enum KnownAuditEventTypes: Sendable {
    public static let all: [String] = [
        "auth.login",
        "auth.login_failed",
        "share.created",
        "share.downloaded",
        "share.revealed",
        "request.created",
        "request.uploaded",
        "user.created",
        "user.deleted",
        "file.deleted",
        "file.uploaded",
    ]
}

public struct AuditEvent: Equatable, Sendable, Identifiable {
    public let id: String
    public let createdAt: Date
    public let eventType: String
    public let actorUserId: String?
    public let actorUsername: String?
    public let targetType: String?
    public let targetId: String?
    public let summary: String
    public let ipRedacted: String?
    public let metadata: [String: String]

    public init(
        id: String,
        createdAt: Date,
        eventType: String,
        actorUserId: String? = nil,
        actorUsername: String? = nil,
        targetType: String? = nil,
        targetId: String? = nil,
        summary: String,
        ipRedacted: String? = nil,
        metadata: [String: String] = [:]
    ) {
        self.id = id
        self.createdAt = createdAt
        self.eventType = eventType
        self.actorUserId = actorUserId
        self.actorUsername = actorUsername
        self.targetType = targetType
        self.targetId = targetId
        self.summary = summary
        self.ipRedacted = ipRedacted
        self.metadata = metadata
    }
}

public struct AuditPage: Equatable, Sendable {
    public let events: [AuditEvent]
    public let nextCursor: String?

    public init(events: [AuditEvent], nextCursor: String? = nil) {
        self.events = events
        self.nextCursor = nextCursor
    }
}

public enum WebhookPreset: String, Equatable, Sendable, CaseIterable {
    case generic = "generic"
    case ntfy = "ntfy"
    case gotify = "gotify"
    case discord = "discord"

    public static func fromWireValue(_ value: String) -> WebhookPreset {
        allCases.first { $0.rawValue.caseInsensitiveCompare(value) == .orderedSame } ?? .generic
    }
}

public struct Webhook: Equatable, Sendable, Identifiable {
    public let id: String
    public let name: String
    public let preset: WebhookPreset
    public let url: String
    public let hasSecret: Bool
    public let events: [String]
    public let isEnabled: Bool
    public let lastStatus: Int?
    public let lastError: String?
    public let lastTriggeredAt: Date?
    public let createdAt: Date

    public init(
        id: String,
        name: String,
        preset: WebhookPreset,
        url: String,
        hasSecret: Bool = false,
        events: [String] = [],
        isEnabled: Bool = true,
        lastStatus: Int? = nil,
        lastError: String? = nil,
        lastTriggeredAt: Date? = nil,
        createdAt: Date
    ) {
        self.id = id
        self.name = name
        self.preset = preset
        self.url = url
        self.hasSecret = hasSecret
        self.events = events
        self.isEnabled = isEnabled
        self.lastStatus = lastStatus
        self.lastError = lastError
        self.lastTriggeredAt = lastTriggeredAt
        self.createdAt = createdAt
    }
}

public struct CreateWebhookParams: Equatable, Sendable {
    public let name: String
    public let preset: WebhookPreset
    public let url: String
    public let secret: String?
    public let events: [String]
    public let isEnabled: Bool

    public init(
        name: String,
        preset: WebhookPreset,
        url: String,
        secret: String? = nil,
        events: [String],
        isEnabled: Bool = true
    ) {
        self.name = name
        self.preset = preset
        self.url = url
        self.secret = secret
        self.events = events
        self.isEnabled = isEnabled
    }
}

public struct UpdateWebhookParams: Equatable, Sendable {
    public let id: String
    public let name: String?
    public let preset: WebhookPreset?
    public let url: String?
    public let secret: String?
    public let clearSecret: Bool
    public let events: [String]?
    public let isEnabled: Bool?

    public init(
        id: String,
        name: String? = nil,
        preset: WebhookPreset? = nil,
        url: String? = nil,
        secret: String? = nil,
        clearSecret: Bool = false,
        events: [String]? = nil,
        isEnabled: Bool? = nil
    ) {
        self.id = id
        self.name = name
        self.preset = preset
        self.url = url
        self.secret = secret
        self.clearSecret = clearSecret
        self.events = events
        self.isEnabled = isEnabled
    }
}

public struct WebhookTestResult: Equatable, Sendable {
    public let ok: Bool
    public let statusCode: Int?
    public let error: String?

    public init(ok: Bool, statusCode: Int? = nil, error: String? = nil) {
        self.ok = ok
        self.statusCode = statusCode
        self.error = error
    }
}

public struct StorageStats: Equatable, Sendable {
    public let dbBytes: Int64
    public let uploadsBytes: Int64
    public let thumbnailsBytes: Int64
    public let expiredOrRevokedSharesCount: Int64
    public let orphanUploadsCount: Int64
    public let orphanUploadsBytes: Int64

    public init(
        dbBytes: Int64,
        uploadsBytes: Int64,
        thumbnailsBytes: Int64,
        expiredOrRevokedSharesCount: Int64,
        orphanUploadsCount: Int64,
        orphanUploadsBytes: Int64
    ) {
        self.dbBytes = dbBytes
        self.uploadsBytes = uploadsBytes
        self.thumbnailsBytes = thumbnailsBytes
        self.expiredOrRevokedSharesCount = expiredOrRevokedSharesCount
        self.orphanUploadsCount = orphanUploadsCount
        self.orphanUploadsBytes = orphanUploadsBytes
    }
}

public struct StorageCleanupRequest: Equatable, Sendable {
    public let purgeExpiredShares: Bool
    public let purgeOrphanUploads: Bool
    public let clearThumbnailCache: Bool

    public init(
        purgeExpiredShares: Bool = false,
        purgeOrphanUploads: Bool = false,
        clearThumbnailCache: Bool = false
    ) {
        self.purgeExpiredShares = purgeExpiredShares
        self.purgeOrphanUploads = purgeOrphanUploads
        self.clearThumbnailCache = clearThumbnailCache
    }
}

public struct StorageCleanupResult: Equatable, Sendable {
    public let freedBytes: Int64
    public let removedItems: Int64

    public init(freedBytes: Int64, removedItems: Int64) {
        self.freedBytes = freedBytes
        self.removedItems = removedItems
    }
}
