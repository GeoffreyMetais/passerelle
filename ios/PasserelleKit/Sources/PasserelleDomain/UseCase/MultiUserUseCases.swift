import Foundation

enum UserValidation {
    static let minPasswordLength = 8
    static let maxPasswordLength = 128

    static func validateUsername(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.count >= 3 && trimmed.count <= 32 else {
            return nil
        }
        let valid = trimmed.unicodeScalars.allSatisfy { scalar in
            (scalar.value >= 48 && scalar.value <= 57) // 0-9
                || (scalar.value >= 65 && scalar.value <= 90) // A-Z
                || (scalar.value >= 97 && scalar.value <= 122) // a-z
                || scalar == "."
                || scalar == "_"
                || scalar == "-"
        }
        return valid ? trimmed : nil
    }

    static func isValidPasswordLength(_ password: String) -> Bool {
        password.count >= minPasswordLength && password.count <= maxPasswordLength
    }
}

public struct GetAuthStatusUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public func callAsFunction(serverUrl: String) async -> Resource<AuthStatus> {
        guard let normalized = LoginUseCase.normalizeServerUrl(serverUrl) else {
            return .error(.validationError(field: "serverUrl", reason: "Invalid URL"))
        }
        return await authRepository.getAuthStatus(serverUrl: normalized)
    }
}

public struct SetupFirstAdminUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public func callAsFunction(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<AuthSession> {
        guard let normalizedUrl = LoginUseCase.normalizeServerUrl(serverUrl) else {
            return .error(.validationError(field: "serverUrl", reason: "Invalid URL"))
        }
        guard let validUsername = UserValidation.validateUsername(username) else {
            return .error(.validationError(field: "username", reason: "Invalid username"))
        }
        if !UserValidation.isValidPasswordLength(password) {
            return .error(.validationError(field: "password", reason: "Password too short"))
        }
        return await authRepository.setupFirstAdmin(
            serverUrl: normalizedUrl,
            username: validUsername,
            password: password,
            deviceName: deviceName
        )
    }
}

public struct ObserveCurrentUserUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public var currentValue: CurrentUser? {
        authRepository.currentUser
    }

    public func callAsFunction() -> AsyncStream<CurrentUser?> {
        authRepository.observeCurrentUser()
    }
}

public struct RefreshCurrentUserUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public func callAsFunction() async -> Resource<CurrentUser> {
        await authRepository.refreshCurrentUser()
    }
}

public struct ChangePasswordUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public func callAsFunction(currentPassword: String, newPassword: String) async -> Resource<Void> {
        if currentPassword.isEmpty {
            return .error(.validationError(field: "password", reason: "Current password required"))
        }
        if !UserValidation.isValidPasswordLength(newPassword) {
            return .error(.validationError(field: "newPassword", reason: "Password too short"))
        }
        return await authRepository.changePassword(currentPassword: currentPassword, newPassword: newPassword)
    }
}

public struct GetSessionsUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public func callAsFunction() async -> Resource<[UserSessionInfo]> {
        await authRepository.getSessions()
    }
}

public struct RevokeSessionUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public func callAsFunction(sessionId: String) async -> Resource<Void> {
        await authRepository.revokeSession(sessionId: sessionId)
    }
}

public struct RevokeOtherSessionsUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public func callAsFunction() async -> Resource<Void> {
        await authRepository.revokeOtherSessions()
    }
}

public struct PreviewInviteUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public func callAsFunction(serverUrl: String, rawTokenOrUrl: String) async -> Resource<InvitePreview> {
        guard let normalizedUrl = LoginUseCase.normalizeServerUrl(serverUrl) else {
            return .error(.validationError(field: "serverUrl", reason: "Invalid URL"))
        }
        guard let token = AcceptInviteUseCase.extractInviteToken(rawTokenOrUrl) else {
            return .error(.validationError(field: "token", reason: "Invite token is required"))
        }
        return await authRepository.previewInvite(serverUrl: normalizedUrl, token: token)
    }
}

public struct AcceptInviteUseCase: Sendable {
    private let authRepository: AuthRepository

    public init(authRepository: AuthRepository) {
        self.authRepository = authRepository
    }

    public func callAsFunction(
        serverUrl: String,
        rawTokenOrUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<LoginResult> {
        guard let normalizedUrl = LoginUseCase.normalizeServerUrl(serverUrl) else {
            return .error(.validationError(field: "serverUrl", reason: "Invalid URL"))
        }
        guard let token = Self.extractInviteToken(rawTokenOrUrl) else {
            return .error(.validationError(field: "token", reason: "Invite token is required"))
        }
        guard let validUsername = UserValidation.validateUsername(username) else {
            return .error(.validationError(field: "username", reason: "Invalid username"))
        }
        if !UserValidation.isValidPasswordLength(password) {
            return .error(.validationError(field: "password", reason: "Password too short"))
        }
        return await authRepository.acceptInvite(
            serverUrl: normalizedUrl,
            token: token,
            username: validUsername,
            password: password,
            deviceName: deviceName
        )
    }

    public static func extractInviteToken(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty {
            return nil
        }
        if let range = trimmed.range(of: "invite=") {
            let after = trimmed[range.upperBound...]
            let beforeAmp = after.split(separator: "&", maxSplits: 1, omittingEmptySubsequences: false).first ?? after
            let beforeHash = beforeAmp.split(separator: "#", maxSplits: 1, omittingEmptySubsequences: false).first ?? beforeAmp
            let token = String(beforeHash).trimmingCharacters(in: .whitespacesAndNewlines)
            return token.isEmpty ? nil : token
        }
        return trimmed
    }
}

public struct ObserveUsersUseCase: Sendable {
    private let userManagementRepository: UserManagementRepository

    public init(userManagementRepository: UserManagementRepository) {
        self.userManagementRepository = userManagementRepository
    }

    public var currentValue: [UserAccount] {
        userManagementRepository.currentUsers
    }

    public func callAsFunction() -> AsyncStream<[UserAccount]> {
        userManagementRepository.observeUsers()
    }
}

public struct GetUsersUseCase: Sendable {
    private let userManagementRepository: UserManagementRepository

    public init(userManagementRepository: UserManagementRepository) {
        self.userManagementRepository = userManagementRepository
    }

    public func callAsFunction() async -> Resource<[UserAccount]> {
        await userManagementRepository.getUsers()
    }
}

public struct CreateUserUseCase: Sendable {
    private let userManagementRepository: UserManagementRepository

    public init(userManagementRepository: UserManagementRepository) {
        self.userManagementRepository = userManagementRepository
    }

    public func callAsFunction(
        username: String,
        password: String,
        role: UserRole,
        rootPermissions: [UserRootPermission],
        requireTwoFactor: Bool = false
    ) async -> Resource<UserAccount> {
        guard let validUsername = UserValidation.validateUsername(username) else {
            return .error(.validationError(field: "username", reason: "Invalid username"))
        }
        if !UserValidation.isValidPasswordLength(password) {
            return .error(.validationError(field: "password", reason: "Password too short"))
        }
        return await userManagementRepository.createUser(
            username: validUsername,
            password: password,
            role: role,
            rootPermissions: rootPermissions,
            requireTwoFactor: requireTwoFactor
        )
    }
}

public struct UpdateUserUseCase: Sendable {
    private let userManagementRepository: UserManagementRepository

    public init(userManagementRepository: UserManagementRepository) {
        self.userManagementRepository = userManagementRepository
    }

    public func callAsFunction(
        id: String,
        role: UserRole? = nil,
        isActive: Bool? = nil,
        rootPermissions: [UserRootPermission]? = nil,
        requireTwoFactor: Bool? = nil
    ) async -> Resource<UserAccount> {
        await userManagementRepository.updateUser(
            id: id,
            role: role,
            isActive: isActive,
            rootPermissions: rootPermissions,
            requireTwoFactor: requireTwoFactor
        )
    }
}

public struct ResetUserPasswordUseCase: Sendable {
    private let userManagementRepository: UserManagementRepository

    public init(userManagementRepository: UserManagementRepository) {
        self.userManagementRepository = userManagementRepository
    }

    public func callAsFunction(id: String, newPassword: String) async -> Resource<Void> {
        if !UserValidation.isValidPasswordLength(newPassword) {
            return .error(.validationError(field: "newPassword", reason: "Password too short"))
        }
        return await userManagementRepository.resetUserPassword(id: id, newPassword: newPassword)
    }
}

public struct ResetUserTwoFactorUseCase: Sendable {
    private let userManagementRepository: UserManagementRepository

    public init(userManagementRepository: UserManagementRepository) {
        self.userManagementRepository = userManagementRepository
    }

    public func callAsFunction(id: String) async -> Resource<Void> {
        let trimmedId = id.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedId.isEmpty {
            return .error(.validationError(field: "id", reason: "User ID is required"))
        }
        return await userManagementRepository.resetUserTwoFactor(id: trimmedId)
    }
}

public struct DeleteUserUseCase: Sendable {
    private let userManagementRepository: UserManagementRepository

    public init(userManagementRepository: UserManagementRepository) {
        self.userManagementRepository = userManagementRepository
    }

    public func callAsFunction(id: String) async -> Resource<Void> {
        await userManagementRepository.deleteUser(id: id)
    }
}

public struct ObserveInvitesUseCase: Sendable {
    private let userManagementRepository: UserManagementRepository

    public init(userManagementRepository: UserManagementRepository) {
        self.userManagementRepository = userManagementRepository
    }

    public var currentValue: [UserInvite] {
        userManagementRepository.currentInvites
    }

    public func callAsFunction() -> AsyncStream<[UserInvite]> {
        userManagementRepository.observeInvites()
    }
}

public struct GetInvitesUseCase: Sendable {
    private let userManagementRepository: UserManagementRepository

    public init(userManagementRepository: UserManagementRepository) {
        self.userManagementRepository = userManagementRepository
    }

    public func callAsFunction() async -> Resource<[UserInvite]> {
        await userManagementRepository.getInvites()
    }
}

public struct CreateInviteUseCase: Sendable {
    private let userManagementRepository: UserManagementRepository

    public init(userManagementRepository: UserManagementRepository) {
        self.userManagementRepository = userManagementRepository
    }

    public func callAsFunction(
        role: UserRole,
        rootPermissions: [UserRootPermission],
        expiresInSeconds: Int64? = nil
    ) async -> Resource<CreatedInvite> {
        await userManagementRepository.createInvite(
            role: role,
            rootPermissions: rootPermissions,
            expiresInSeconds: expiresInSeconds
        )
    }
}

public struct DeleteInviteUseCase: Sendable {
    private let userManagementRepository: UserManagementRepository

    public init(userManagementRepository: UserManagementRepository) {
        self.userManagementRepository = userManagementRepository
    }

    public func callAsFunction(id: String) async -> Resource<Void> {
        await userManagementRepository.deleteInvite(id: id)
    }
}
