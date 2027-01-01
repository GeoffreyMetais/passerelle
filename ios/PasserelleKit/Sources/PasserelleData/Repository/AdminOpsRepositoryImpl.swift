import Foundation
import PasserelleDomain

public final class AdminOpsRepositoryImpl: AdminOpsRepository, @unchecked Sendable {
    private let apiClient: PasserelleAPIClient
    private let webhooksBroadcaster = StateBroadcaster<[Webhook]>([])

    public init(apiClient: PasserelleAPIClient) {
        self.apiClient = apiClient
    }

    public var currentWebhooks: [Webhook] {
        webhooksBroadcaster.value
    }

    public func getAuditEvents(
        eventType: String?,
        actor: String?,
        limit: Int,
        cursor: String?
    ) async -> Resource<AuditPage> {
        var queryItems = [URLQueryItem(name: "limit", value: String(limit))]
        if let eventType {
            queryItems.append(URLQueryItem(name: "eventType", value: eventType))
        }
        if let actor {
            queryItems.append(URLQueryItem(name: "actor", value: actor))
        }
        if let cursor {
            queryItems.append(URLQueryItem(name: "cursor", value: cursor))
        }
        let response: Resource<AuditPageDto> = await apiClient.get(
            path: APIEndpoints.adminAudit,
            queryItems: queryItems
        )
        return response.tryMap { try $0.toDomain() }
    }

    public func observeWebhooks() -> AsyncStream<[Webhook]> {
        webhooksBroadcaster.stream()
    }

    public func getWebhooks() async -> Resource<[Webhook]> {
        let response: Resource<[WebhookDto]> = await apiClient.get(path: APIEndpoints.adminWebhooks)
        return response.tryMap { try $0.map { try $0.toDomain() } }.onSuccess { list in
            webhooksBroadcaster.set(list)
        }
    }

    public func createWebhook(params: CreateWebhookParams) async -> Resource<Webhook> {
        let response: Resource<WebhookDto> = await apiClient.post(
            path: APIEndpoints.adminWebhooks,
            body: params.toDto()
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { created in
            webhooksBroadcaster.update { current in
                [created] + current.filter { $0.id != created.id }
            }
        }
    }

    public func updateWebhook(params: UpdateWebhookParams) async -> Resource<Webhook> {
        let response: Resource<WebhookDto> = await apiClient.patch(
            path: APIEndpoints.adminWebhook(id: params.id),
            body: params.toDto()
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { updated in
            webhooksBroadcaster.update { current in
                current.map { $0.id == updated.id ? updated : $0 }
            }
        }
    }

    public func deleteWebhook(id: String) async -> Resource<Void> {
        let response = await apiClient.deleteVoid(path: APIEndpoints.adminWebhook(id: id))
        return response.onSuccess {
            webhooksBroadcaster.update { current in
                current.filter { $0.id != id }
            }
        }
    }

    public func testWebhook(id: String) async -> Resource<WebhookTestResult> {
        let response: Resource<WebhookTestResultDto> = await apiClient.postEmptyBody(
            path: APIEndpoints.adminWebhookTest(id: id)
        )
        return response.map { $0.toDomain() }
    }

    public func getStorageStats() async -> Resource<StorageStats> {
        let response: Resource<StorageStatsDto> = await apiClient.get(path: APIEndpoints.adminStorage)
        return response.map { $0.toDomain() }
    }

    public func runStorageCleanup(request: StorageCleanupRequest) async -> Resource<StorageCleanupResult> {
        let response: Resource<StorageCleanupResultDto> = await apiClient.post(
            path: APIEndpoints.adminStorageCleanup,
            body: request.toDto()
        )
        return response.map { $0.toDomain() }
    }
}
