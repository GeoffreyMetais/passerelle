import Foundation
import PasserelleDomain

public final class UserManagementRepositoryImpl: UserManagementRepository, @unchecked Sendable {
    private let apiClient: PasserelleAPIClient
    private let usersBroadcaster = StateBroadcaster<[UserAccount]>([])
    private let invitesBroadcaster = StateBroadcaster<[UserInvite]>([])

    public init(apiClient: PasserelleAPIClient) {
        self.apiClient = apiClient
    }

    public var currentUsers: [UserAccount] {
        usersBroadcaster.value
    }

    public var currentInvites: [UserInvite] {
        invitesBroadcaster.value
    }

    public func observeUsers() -> AsyncStream<[UserAccount]> {
        usersBroadcaster.stream()
    }

    public func observeInvites() -> AsyncStream<[UserInvite]> {
        invitesBroadcaster.stream()
    }

    public func getUsers() async -> Resource<[UserAccount]> {
        let response: Resource<UsersResponseDto> = await apiClient.get(path: APIEndpoints.users)
        return response.tryMap { try $0.users.map { try $0.toDomain() } }.onSuccess { users in
            usersBroadcaster.set(users)
        }
    }

    public func createUser(
        username: String,
        password: String,
        role: UserRole,
        rootPermissions: [UserRootPermission],
        requireTwoFactor: Bool
    ) async -> Resource<UserAccount> {
        let response: Resource<UserAccountDto> = await apiClient.post(
            path: APIEndpoints.users,
            body: CreateUserRequestDto(
                username: username,
                password: password,
                role: role.rawValue,
                requireTwoFactor: requireTwoFactor,
                rootPermissions: rootPermissions.map { $0.toDto() }
            )
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { created in
            usersBroadcaster.update { $0 + [created] }
        }
    }

    public func updateUser(
        id: String,
        role: UserRole?,
        isActive: Bool?,
        rootPermissions: [UserRootPermission]?,
        requireTwoFactor: Bool?
    ) async -> Resource<UserAccount> {
        let response: Resource<UserAccountDto> = await apiClient.patch(
            path: APIEndpoints.user(id: id),
            body: UpdateUserRequestDto(
                role: role?.rawValue,
                isActive: isActive,
                requireTwoFactor: requireTwoFactor,
                rootPermissions: rootPermissions?.map { $0.toDto() }
            )
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { updated in
            usersBroadcaster.update { current in
                current.map { $0.id == updated.id ? updated : $0 }
            }
        }
    }

    public func resetUserPassword(id: String, newPassword: String) async -> Resource<Void> {
        await apiClient.postVoid(
            path: APIEndpoints.userResetPassword(id: id),
            body: ResetPasswordRequestDto(newPassword: newPassword)
        )
    }

    public func resetUserTwoFactor(id: String) async -> Resource<Void> {
        let response = await apiClient.postEmptyVoid(path: APIEndpoints.userResetTwoFactor(id: id))
        return response.onSuccess {
            usersBroadcaster.update { current in
                current.map { user in
                    guard user.id == id else { return user }
                    return UserAccount(
                        id: user.id,
                        username: user.username,
                        role: user.role,
                        isActive: user.isActive,
                        rootPermissions: user.rootPermissions,
                        createdAt: user.createdAt,
                        twoFactorEnabled: false,
                        requireTwoFactor: user.requireTwoFactor
                    )
                }
            }
        }
    }

    public func deleteUser(id: String) async -> Resource<Void> {
        let response = await apiClient.deleteVoid(path: APIEndpoints.user(id: id))
        return response.onSuccess {
            usersBroadcaster.update { current in
                current.filter { $0.id != id }
            }
        }
    }

    public func getInvites() async -> Resource<[UserInvite]> {
        let response: Resource<InvitesResponseDto> = await apiClient.get(path: APIEndpoints.userInvites)
        return response.tryMap { try $0.invites.map { try $0.toDomain() } }.onSuccess { invites in
            invitesBroadcaster.set(invites)
        }
    }

    public func createInvite(
        role: UserRole,
        rootPermissions: [UserRootPermission],
        expiresInSeconds: Int64?
    ) async -> Resource<CreatedInvite> {
        let response: Resource<CreatedInviteDto> = await apiClient.post(
            path: APIEndpoints.userInvites,
            body: CreateInviteRequestDto(
                role: role.rawValue,
                rootPermissions: rootPermissions.map { $0.toDto() },
                expiresInSeconds: expiresInSeconds
            )
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { created in
            let summary = UserInvite(
                id: created.id,
                role: created.role,
                rootPermissions: created.rootPermissions,
                expiresAt: created.expiresAt,
                createdAt: created.createdAt
            )
            invitesBroadcaster.update { current in
                [summary] + current
            }
        }
    }

    public func deleteInvite(id: String) async -> Resource<Void> {
        let response = await apiClient.deleteVoid(path: APIEndpoints.userInvite(id: id))
        return response.onSuccess {
            invitesBroadcaster.update { current in
                current.filter { $0.id != id }
            }
        }
    }
}
