import Foundation

enum WebhookValidation {
    static func isValidUrl(_ url: String) -> Bool {
        let lower = url.lowercased()
        return lower.hasPrefix("https://") || lower.hasPrefix("http://")
    }

    static func normalizeEvents(_ events: [String]) -> [String] {
        var seen = Set<String>()
        var result: [String] = []
        for raw in events {
            let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty && seen.insert(trimmed).inserted {
                result.append(trimmed)
            }
        }
        return result
    }
}

public struct GetAuditEventsUseCase: Sendable {
    private let repository: AdminOpsRepository

    public init(repository: AdminOpsRepository) {
        self.repository = repository
    }

    public func callAsFunction(
        eventType: String? = nil,
        actor: String? = nil,
        limit: Int = 50,
        cursor: String? = nil
    ) async -> Resource<AuditPage> {
        let trimmedEventType = eventType?.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedEventType = (trimmedEventType?.isEmpty == false) ? trimmedEventType : nil
        let trimmedActor = actor?.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedActor = (trimmedActor?.isEmpty == false) ? trimmedActor : nil
        let trimmedCursor = cursor?.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedCursor = (trimmedCursor?.isEmpty == false) ? trimmedCursor : nil
        let clampedLimit = min(max(limit, 1), 200)
        return await repository.getAuditEvents(
            eventType: normalizedEventType,
            actor: normalizedActor,
            limit: clampedLimit,
            cursor: normalizedCursor
        )
    }
}

public struct ObserveWebhooksUseCase: Sendable {
    private let repository: AdminOpsRepository

    public init(repository: AdminOpsRepository) {
        self.repository = repository
    }

    public var currentValue: [Webhook] {
        repository.currentWebhooks
    }

    public func callAsFunction() -> AsyncStream<[Webhook]> {
        repository.observeWebhooks()
    }
}

public struct RefreshWebhooksUseCase: Sendable {
    private let repository: AdminOpsRepository

    public init(repository: AdminOpsRepository) {
        self.repository = repository
    }

    public func callAsFunction() async -> Resource<[Webhook]> {
        await repository.getWebhooks()
    }
}

public struct CreateWebhookUseCase: Sendable {
    private let repository: AdminOpsRepository

    public init(repository: AdminOpsRepository) {
        self.repository = repository
    }

    public func callAsFunction(_ params: CreateWebhookParams) async -> Resource<Webhook> {
        let trimmedName = params.name.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedName.isEmpty || trimmedName.count > 100 {
            return .error(.validationError(field: "name", reason: "Webhook name must be between 1 and 100 characters"))
        }
        let trimmedUrl = params.url.trimmingCharacters(in: .whitespacesAndNewlines)
        if !WebhookValidation.isValidUrl(trimmedUrl) {
            return .error(.validationError(field: "url", reason: "Webhook URL must start with http:// or https://"))
        }
        let normalizedEvents = WebhookValidation.normalizeEvents(params.events)
        if normalizedEvents.isEmpty {
            return .error(.validationError(field: "events", reason: "Select at least one event"))
        }
        let trimmedSecret = params.secret?.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedSecret = (trimmedSecret?.isEmpty == false) ? trimmedSecret : nil
        return await repository.createWebhook(
            params: CreateWebhookParams(
                name: trimmedName,
                preset: params.preset,
                url: trimmedUrl,
                secret: normalizedSecret,
                events: normalizedEvents,
                isEnabled: params.isEnabled
            )
        )
    }
}

public struct UpdateWebhookUseCase: Sendable {
    private let repository: AdminOpsRepository

    public init(repository: AdminOpsRepository) {
        self.repository = repository
    }

    public func callAsFunction(_ params: UpdateWebhookParams) async -> Resource<Webhook> {
        let trimmedName = params.name?.trimmingCharacters(in: .whitespacesAndNewlines)
        if let trimmedName, trimmedName.isEmpty || trimmedName.count > 100 {
            return .error(.validationError(field: "name", reason: "Webhook name must be between 1 and 100 characters"))
        }
        let trimmedUrl = params.url?.trimmingCharacters(in: .whitespacesAndNewlines)
        if let trimmedUrl, !WebhookValidation.isValidUrl(trimmedUrl) {
            return .error(.validationError(field: "url", reason: "Webhook URL must start with http:// or https://"))
        }
        let normalizedEvents = params.events.map { WebhookValidation.normalizeEvents($0) }
        if let normalizedEvents, normalizedEvents.isEmpty {
            return .error(.validationError(field: "events", reason: "Select at least one event"))
        }
        let trimmedSecret = params.secret?.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedSecret = (trimmedSecret?.isEmpty == false) ? trimmedSecret : nil
        return await repository.updateWebhook(
            params: UpdateWebhookParams(
                id: params.id,
                name: trimmedName,
                preset: params.preset,
                url: trimmedUrl,
                secret: normalizedSecret,
                clearSecret: params.clearSecret,
                events: normalizedEvents,
                isEnabled: params.isEnabled
            )
        )
    }
}

public struct DeleteWebhookUseCase: Sendable {
    private let repository: AdminOpsRepository

    public init(repository: AdminOpsRepository) {
        self.repository = repository
    }

    public func callAsFunction(id: String) async -> Resource<Void> {
        await repository.deleteWebhook(id: id)
    }
}

public struct TestWebhookUseCase: Sendable {
    private let repository: AdminOpsRepository

    public init(repository: AdminOpsRepository) {
        self.repository = repository
    }

    public func callAsFunction(id: String) async -> Resource<WebhookTestResult> {
        await repository.testWebhook(id: id)
    }
}

public struct GetStorageStatsUseCase: Sendable {
    private let repository: AdminOpsRepository

    public init(repository: AdminOpsRepository) {
        self.repository = repository
    }

    public func callAsFunction() async -> Resource<StorageStats> {
        await repository.getStorageStats()
    }
}

public struct RunStorageCleanupUseCase: Sendable {
    private let repository: AdminOpsRepository

    public init(repository: AdminOpsRepository) {
        self.repository = repository
    }

    public func callAsFunction(_ request: StorageCleanupRequest) async -> Resource<StorageCleanupResult> {
        if !request.purgeExpiredShares && !request.purgeOrphanUploads && !request.clearThumbnailCache {
            return .error(.validationError(field: "cleanup", reason: "Select at least one cleanup option"))
        }
        return await repository.runStorageCleanup(request: request)
    }
}
