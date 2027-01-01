import Foundation
import PasserelleDomain

public final class AuthRepositoryImpl: AuthRepository, @unchecked Sendable {
    private let apiClient: PasserelleAPIClient
    private let serverUrlProvider: any ServerUrlProvider
    private let sessionStore: any SessionStore
    private let localCache: (any LocalKeyValueStore)?
    private let currentUserBroadcaster = StateBroadcaster<CurrentUser?>(nil)

    public init(
        apiClient: PasserelleAPIClient,
        serverUrlProvider: any ServerUrlProvider,
        sessionStore: any SessionStore,
        localCache: (any LocalKeyValueStore)? = nil
    ) {
        self.apiClient = apiClient
        self.serverUrlProvider = serverUrlProvider
        self.sessionStore = sessionStore
        self.localCache = localCache
    }

    public var currentIsAuthenticated: Bool {
        sessionStore.currentSession != nil
    }

    public var currentUser: CurrentUser? {
        currentUserBroadcaster.value
    }

    public func observeIsAuthenticated() -> AsyncStream<Bool> {
        AsyncStream { continuation in
            let task = Task { [sessionStore] in
                var lastEmitted: Bool?
                for await session in sessionStore.observeSession() {
                    if Task.isCancelled { break }
                    let isAuth = session != nil
                    if lastEmitted != isAuth {
                        lastEmitted = isAuth
                        continuation.yield(isAuth)
                    }
                }
                continuation.finish()
            }
            continuation.onTermination = { _ in
                task.cancel()
            }
        }
    }

    public func observeCurrentUser() -> AsyncStream<CurrentUser?> {
        currentUserBroadcaster.stream()
    }

    public func getAuthStatus(serverUrl: String) async -> Resource<AuthStatus> {
        let normalizedUrl = Self.normalizeServerUrl(serverUrl)
        let response: Resource<AuthStatusDto> = await apiClient.get(
            path: APIEndpoints.authStatus,
            baseUrlOverride: normalizedUrl
        )
        return response.map { AuthStatus(needsSetup: $0.needsSetup) }
    }

    public func setupFirstAdmin(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<AuthSession> {
        let normalizedUrl = Self.normalizeServerUrl(serverUrl)
        await serverUrlProvider.setServerUrl(normalizedUrl)
        let response: Resource<AuthSessionDto> = await apiClient.post(
            path: APIEndpoints.authSetup,
            body: LoginRequestDto(username: username, password: password, deviceName: deviceName),
            baseUrlOverride: normalizedUrl
        )
        return response.map { $0.toDomain() }.onSuccess { session in
            persistSession(session)
        }
    }

    public func login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<LoginResult> {
        let normalizedUrl = Self.normalizeServerUrl(serverUrl)
        await serverUrlProvider.setServerUrl(normalizedUrl)
        let response: Resource<LoginResponseDto> = await apiClient.post(
            path: APIEndpoints.authLogin,
            body: LoginRequestDto(username: username, password: password, deviceName: deviceName),
            baseUrlOverride: normalizedUrl
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { result in
            if case .authenticated(let session) = result {
                persistSession(session)
            }
        }
    }

    public func logout() async -> Resource<Void> {
        let baseUrl = await apiClient.resolvedBaseUrl()
        let result: Resource<Void>
        if !baseUrl.isEmpty && sessionStore.currentSession != nil {
            result = await apiClient.deleteVoid(path: APIEndpoints.authLogout)
        } else {
            result = .success(())
        }
        sessionStore.clear()
        currentUserBroadcaster.set(nil)
        localCache?.remove(key: rootDirectoryCacheKey)

        switch result {
        case .success:
            return .success(())
        case .error(let err):
            if err == .unauthorized || err == .tokenExpired {
                return .success(())
            }
            return .error(err)
        }
    }

    public func refreshCurrentUser() async -> Resource<CurrentUser> {
        let response: Resource<CurrentUserDto> = await apiClient.get(path: APIEndpoints.authMe)
        return response.tryMap { try $0.toDomain() }.onSuccess { user in
            currentUserBroadcaster.set(user)
        }
    }

    public func changePassword(currentPassword: String, newPassword: String) async -> Resource<Void> {
        await apiClient.postVoid(
            path: APIEndpoints.authPassword,
            body: ChangePasswordRequestDto(currentPassword: currentPassword, newPassword: newPassword)
        )
    }

    public func getSessions() async -> Resource<[UserSessionInfo]> {
        let response: Resource<SessionsResponseDto> = await apiClient.get(path: APIEndpoints.authSessions)
        return response.tryMap { try $0.sessions.map { try $0.toDomain() } }
    }

    public func revokeSession(sessionId: String) async -> Resource<Void> {
        await apiClient.deleteVoid(path: APIEndpoints.authSession(id: sessionId))
    }

    public func revokeOtherSessions() async -> Resource<Void> {
        await apiClient.deleteVoid(path: APIEndpoints.authSessions)
    }

    public func previewInvite(serverUrl: String, token: String) async -> Resource<InvitePreview> {
        let normalizedUrl = Self.normalizeServerUrl(serverUrl)
        let response: Resource<InvitePreviewDto> = await apiClient.get(
            path: APIEndpoints.invitePreview(token: token),
            baseUrlOverride: normalizedUrl
        )
        return response.tryMap { try $0.toDomain() }
    }

    public func acceptInvite(
        serverUrl: String,
        token: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<LoginResult> {
        let normalizedUrl = Self.normalizeServerUrl(serverUrl)
        await serverUrlProvider.setServerUrl(normalizedUrl)
        let response: Resource<LoginResponseDto> = await apiClient.post(
            path: APIEndpoints.inviteAccept(token: token),
            body: LoginRequestDto(username: username, password: password, deviceName: deviceName),
            baseUrlOverride: normalizedUrl
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { result in
            if case .authenticated(let session) = result {
                persistSession(session)
            }
        }
    }

    private func persistSession(_ session: AuthSession) {
        sessionStore.save(
            StoredSession(
                accessToken: session.accessToken,
                refreshToken: session.refreshToken,
                publicBaseUrl: session.publicBaseUrl
            )
        )
        if let summary = session.user {
            currentUserBroadcaster.set(
                CurrentUser(
                    id: summary.id,
                    username: summary.username,
                    role: summary.role,
                    rootPermissions: [],
                    createdAt: Date()
                )
            )
        }
    }

    private static func normalizeServerUrl(_ url: String) -> String {
        var trimmed = url.trimmingCharacters(in: .whitespacesAndNewlines)
        while trimmed.hasSuffix("/") {
            trimmed.removeLast()
        }
        return trimmed
    }
}
