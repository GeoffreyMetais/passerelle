package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.AuthStatus
import fr.passerelle.client.core.domain.model.CreatedInvite
import fr.passerelle.client.core.domain.model.CurrentUser
import fr.passerelle.client.core.domain.model.InvitePreview
import fr.passerelle.client.core.domain.model.LoginResult
import fr.passerelle.client.core.domain.model.UserAccount
import fr.passerelle.client.core.domain.model.UserInvite
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.core.domain.model.UserRootPermission
import fr.passerelle.client.core.domain.model.UserSessionInfo
import fr.passerelle.client.core.domain.repository.AuthRepository
import fr.passerelle.client.core.domain.repository.UserManagementRepository
import kotlinx.coroutines.flow.StateFlow

private val USERNAME_REGEX = Regex("^[a-zA-Z0-9._-]{3,32}$")
private const val MIN_PASSWORD_LENGTH = 8
private const val MAX_PASSWORD_LENGTH = 128

internal fun validateUsernameField(raw: String): String? {
    val trimmed = raw.trim()
    return trimmed.takeIf { USERNAME_REGEX.matches(it) }
}

internal fun isValidPasswordLength(password: String): Boolean =
    password.length in MIN_PASSWORD_LENGTH..MAX_PASSWORD_LENGTH

class GetAuthStatusUseCase(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(serverUrl: String): Resource<AuthStatus> {
        val normalized = LoginUseCase.normalizeServerUrl(serverUrl)
            ?: return Resource.Error(AppError.ValidationError("serverUrl", "Invalid URL"))
        return authRepository.getAuthStatus(normalized)
    }
}

class SetupFirstAdminUseCase(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<AuthSession> {
        val normalizedUrl = LoginUseCase.normalizeServerUrl(serverUrl)
            ?: return Resource.Error(AppError.ValidationError("serverUrl", "Invalid URL"))
        val validUsername = validateUsernameField(username)
            ?: return Resource.Error(AppError.ValidationError("username", "Invalid username"))
        if (!isValidPasswordLength(password)) {
            return Resource.Error(AppError.ValidationError("password", "Password too short"))
        }
        return authRepository.setupFirstAdmin(normalizedUrl, validUsername, password, deviceName)
    }
}

class ObserveCurrentUserUseCase(
    private val authRepository: AuthRepository,
) {
    operator fun invoke(): StateFlow<CurrentUser?> = authRepository.observeCurrentUser()
}

class RefreshCurrentUserUseCase(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(): Resource<CurrentUser> = authRepository.refreshCurrentUser()
}

class ChangePasswordUseCase(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(
        currentPassword: String,
        newPassword: String,
    ): Resource<Unit> {
        if (currentPassword.isEmpty()) {
            return Resource.Error(AppError.ValidationError("password", "Current password required"))
        }
        if (!isValidPasswordLength(newPassword)) {
            return Resource.Error(AppError.ValidationError("newPassword", "Password too short"))
        }
        return authRepository.changePassword(currentPassword, newPassword)
    }
}

class GetSessionsUseCase(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(): Resource<List<UserSessionInfo>> = authRepository.getSessions()
}

class RevokeSessionUseCase(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(sessionId: String): Resource<Unit> =
        authRepository.revokeSession(sessionId)
}

class RevokeOtherSessionsUseCase(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(): Resource<Unit> =
        authRepository.revokeOtherSessions()
}

class PreviewInviteUseCase(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(
        serverUrl: String,
        rawTokenOrUrl: String,
    ): Resource<InvitePreview> {
        val normalizedUrl = LoginUseCase.normalizeServerUrl(serverUrl)
            ?: return Resource.Error(AppError.ValidationError("serverUrl", "Invalid URL"))
        val token = AcceptInviteUseCase.extractInviteToken(rawTokenOrUrl)
            ?: return Resource.Error(AppError.ValidationError("token", "Invite token is required"))
        return authRepository.previewInvite(normalizedUrl, token)
    }
}

class AcceptInviteUseCase(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(
        serverUrl: String,
        rawTokenOrUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<LoginResult> {
        val normalizedUrl = LoginUseCase.normalizeServerUrl(serverUrl)
            ?: return Resource.Error(AppError.ValidationError("serverUrl", "Invalid URL"))
        val token = extractInviteToken(rawTokenOrUrl)
            ?: return Resource.Error(AppError.ValidationError("token", "Invite token is required"))
        val validUsername = validateUsernameField(username)
            ?: return Resource.Error(AppError.ValidationError("username", "Invalid username"))
        if (!isValidPasswordLength(password)) {
            return Resource.Error(AppError.ValidationError("password", "Password too short"))
        }
        return authRepository.acceptInvite(
            serverUrl = normalizedUrl,
            token = token,
            username = validUsername,
            password = password,
            deviceName = deviceName,
        )
    }

    companion object {
        fun extractInviteToken(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val queryIdx = trimmed.indexOf("invite=")
            if (queryIdx >= 0) {
                val after = trimmed.substring(queryIdx + "invite=".length)
                val token = after.substringBefore('&').substringBefore('#').trim()
                return token.takeIf { it.isNotEmpty() }
            }
            return trimmed
        }
    }
}

class ObserveUsersUseCase(
    private val userManagementRepository: UserManagementRepository,
) {
    operator fun invoke(): StateFlow<List<UserAccount>> = userManagementRepository.observeUsers()
}

class GetUsersUseCase(
    private val userManagementRepository: UserManagementRepository,
) {
    suspend operator fun invoke(): Resource<List<UserAccount>> = userManagementRepository.getUsers()
}

class CreateUserUseCase(
    private val userManagementRepository: UserManagementRepository,
) {
    suspend operator fun invoke(
        username: String,
        password: String,
        role: UserRole,
        rootPermissions: List<UserRootPermission>,
        requireTwoFactor: Boolean = false,
    ): Resource<UserAccount> {
        val validUsername = validateUsernameField(username)
            ?: return Resource.Error(AppError.ValidationError("username", "Invalid username"))
        if (!isValidPasswordLength(password)) {
            return Resource.Error(AppError.ValidationError("password", "Password too short"))
        }
        return userManagementRepository.createUser(
            username = validUsername,
            password = password,
            role = role,
            rootPermissions = rootPermissions,
            requireTwoFactor = requireTwoFactor,
        )
    }
}

class UpdateUserUseCase(
    private val userManagementRepository: UserManagementRepository,
) {
    suspend operator fun invoke(
        id: String,
        role: UserRole? = null,
        isActive: Boolean? = null,
        rootPermissions: List<UserRootPermission>? = null,
        requireTwoFactor: Boolean? = null,
    ): Resource<UserAccount> = userManagementRepository.updateUser(
        id = id,
        role = role,
        isActive = isActive,
        rootPermissions = rootPermissions,
        requireTwoFactor = requireTwoFactor,
    )
}

class ResetUserPasswordUseCase(
    private val userManagementRepository: UserManagementRepository,
) {
    suspend operator fun invoke(id: String, newPassword: String): Resource<Unit> {
        if (!isValidPasswordLength(newPassword)) {
            return Resource.Error(AppError.ValidationError("newPassword", "Password too short"))
        }
        return userManagementRepository.resetUserPassword(id, newPassword)
    }
}

class ResetUserTwoFactorUseCase(
    private val userManagementRepository: UserManagementRepository,
) {
    suspend operator fun invoke(id: String): Resource<Unit> {
        val trimmedId = id.trim()
        if (trimmedId.isEmpty()) {
            return Resource.Error(AppError.ValidationError("id", "User ID is required"))
        }
        return userManagementRepository.resetUserTwoFactor(trimmedId)
    }
}

class DeleteUserUseCase(
    private val userManagementRepository: UserManagementRepository,
) {
    suspend operator fun invoke(id: String): Resource<Unit> = userManagementRepository.deleteUser(id)
}

class ObserveInvitesUseCase(
    private val userManagementRepository: UserManagementRepository,
) {
    operator fun invoke(): StateFlow<List<UserInvite>> = userManagementRepository.observeInvites()
}

class GetInvitesUseCase(
    private val userManagementRepository: UserManagementRepository,
) {
    suspend operator fun invoke(): Resource<List<UserInvite>> = userManagementRepository.getInvites()
}

class CreateInviteUseCase(
    private val userManagementRepository: UserManagementRepository,
) {
    suspend operator fun invoke(
        role: UserRole,
        rootPermissions: List<UserRootPermission>,
        expiresInSeconds: Long? = null,
    ): Resource<CreatedInvite> =
        userManagementRepository.createInvite(role, rootPermissions, expiresInSeconds)
}

class DeleteInviteUseCase(
    private val userManagementRepository: UserManagementRepository,
) {
    suspend operator fun invoke(id: String): Resource<Unit> =
        userManagementRepository.deleteInvite(id)
}
