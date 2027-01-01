import Foundation
import PasserelleDomain

public final class ApiTokenRepositoryImpl: ApiTokenRepository, @unchecked Sendable {
    private let apiClient: PasserelleAPIClient
    private let tokensBroadcaster = StateBroadcaster<[ApiTokenInfo]>([])

    public init(apiClient: PasserelleAPIClient) {
        self.apiClient = apiClient
    }

    public var currentTokens: [ApiTokenInfo] {
        tokensBroadcaster.value
    }

    public func observeTokens() -> AsyncStream<[ApiTokenInfo]> {
        tokensBroadcaster.stream()
    }

    public func getTokens() async -> Resource<[ApiTokenInfo]> {
        let response: Resource<[ApiTokenDto]> = await apiClient.get(path: APIEndpoints.apiTokens)
        return response.tryMap { try $0.map { try $0.toDomain() } }.onSuccess { list in
            tokensBroadcaster.set(list)
        }
    }

    public func createToken(
        name: String,
        scopes: [ApiTokenScope],
        expiresInSeconds: Int64?
    ) async -> Resource<CreatedApiToken> {
        let response: Resource<CreatedApiTokenDto> = await apiClient.post(
            path: APIEndpoints.apiTokens,
            body: CreateApiTokenBodyDto(
                name: name,
                scopes: scopes.map(\.rawValue),
                expiresInSeconds: expiresInSeconds
            )
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { created in
            tokensBroadcaster.update { current in
                [created.token] + current.filter { $0.id != created.token.id }
            }
        }
    }

    public func deleteToken(id: String) async -> Resource<Void> {
        let response = await apiClient.deleteVoid(path: APIEndpoints.apiToken(id: id))
        return response.onSuccess {
            tokensBroadcaster.update { current in
                current.filter { $0.id != id }
            }
        }
    }
}
