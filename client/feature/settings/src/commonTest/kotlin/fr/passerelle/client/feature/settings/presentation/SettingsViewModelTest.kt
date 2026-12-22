package fr.passerelle.client.feature.settings.presentation

import app.cash.turbine.test
import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.LoginResult
import fr.passerelle.client.core.domain.model.OnboardingTwoFactorResult
import fr.passerelle.client.core.domain.model.RegisterSecurityKeyResult
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.model.SecurityKeyInfo
import fr.passerelle.client.core.domain.model.SecurityPolicy
import fr.passerelle.client.core.domain.model.TotpSetupData
import fr.passerelle.client.core.domain.model.TwoFactorMethod
import fr.passerelle.client.core.domain.model.TwoFactorStatus
import fr.passerelle.client.core.domain.model.WebAuthnAssertionChallenge
import fr.passerelle.client.core.domain.model.WebAuthnCreationChallenge
import fr.passerelle.client.core.domain.repository.AuthRepository
import fr.passerelle.client.core.domain.repository.RootFolderRepository
import fr.passerelle.client.core.domain.repository.TwoFactorRepository
import fr.passerelle.client.core.domain.usecase.AddRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.ConfirmTotpUseCase
import fr.passerelle.client.core.domain.usecase.DeleteRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.DeleteSecurityKeyUseCase
import fr.passerelle.client.core.domain.usecase.DisableTotpUseCase
import fr.passerelle.client.core.domain.usecase.FinishWebAuthnRegistrationUseCase
import fr.passerelle.client.core.domain.usecase.GetRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.GetSecurityPolicyUseCase
import fr.passerelle.client.core.domain.usecase.GetTwoFactorStatusUseCase
import fr.passerelle.client.core.domain.usecase.LogoutUseCase
import fr.passerelle.client.core.domain.usecase.ObserveRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.ObserveSecurityPolicyUseCase
import fr.passerelle.client.core.domain.usecase.ObserveTwoFactorStatusUseCase
import fr.passerelle.client.core.domain.usecase.RegenerateRecoveryCodesUseCase
import fr.passerelle.client.core.domain.usecase.ResetUserTwoFactorUseCase
import fr.passerelle.client.core.domain.usecase.SetupTotpUseCase
import fr.passerelle.client.core.domain.usecase.StartWebAuthnRegistrationUseCase
import fr.passerelle.client.core.domain.usecase.UpdateRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.UpdateSecurityPolicyUseCase
import fr.passerelle.client.core.platform.SecurityKeyProvider
import fr.passerelle.client.core.platform.ThemeMode
import fr.passerelle.client.core.platform.ThemePreferenceStore
import fr.passerelle.client.core.platform.WebAuthnAssertionResult
import fr.passerelle.client.core.platform.WebAuthnRegistrationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val NOW = Instant.parse("2026-12-06T10:00:00Z")

private class FakeRootFolderRepositoryForSettingsVm : RootFolderRepository {
    private val items = mutableListOf(
        RootFolder(
            id = null,
            name = "Config",
            path = "/data",
            isStatic = true,
            isReadOnly = true,
            isOsReadOnly = true,
        ),
        RootFolder(
            id = "r-1",
            name = "Photos",
            path = "/mnt/photos",
            isStatic = false,
            createdAt = NOW,
            isReadOnly = false,
            isOsReadOnly = false,
        ),
        RootFolder(
            id = "r-2",
            name = "ReadOnlyMount",
            path = "/mnt/ro",
            isStatic = false,
            createdAt = NOW,
            isReadOnly = true,
            isOsReadOnly = true,
        ),
    )
    private val itemsFlow = MutableStateFlow(items.toList())
    var nextUpdateError: AppError? = null
    var nextDeleteError: AppError? = null
    var loadDelayMs: Long = 0L

    override fun observeRoots(): StateFlow<List<RootFolder>> = itemsFlow

    override suspend fun getRoots(): Resource<List<RootFolder>> {
        if (loadDelayMs > 0L) kotlinx.coroutines.delay(loadDelayMs)
        itemsFlow.value = items.toList()
        return Resource.Success(items.toList())
    }

    override suspend fun addRoot(
        name: String?,
        path: String,
        isReadOnly: Boolean,
    ): Resource<RootFolder> {
        val resolvedName = name ?: path.trimEnd('/').substringAfterLast('/').ifEmpty { "root" }
        if (items.any { it.name.equals(resolvedName, ignoreCase = true) || it.path == path }) {
            return Resource.Error(AppError.RootAlreadyExists)
        }
        val created = RootFolder(
            id = "r-${items.size + 1}",
            name = resolvedName,
            path = path,
            isStatic = false,
            createdAt = NOW,
            isReadOnly = isReadOnly,
            isOsReadOnly = false,
        )
        items.add(created)
        itemsFlow.value = items.toList()
        return Resource.Success(created)
    }

    override suspend fun updateRootReadOnly(id: String, isReadOnly: Boolean): Resource<RootFolder> {
        nextUpdateError?.let { return Resource.Error(it) }
        val index = items.indexOfFirst { it.id == id && !it.isStatic }
        if (index < 0) return Resource.Error(AppError.NotFound)
        val current = items[index]
        if (current.isOsReadOnly && !isReadOnly) return Resource.Error(AppError.ReadOnly())
        val updated = current.copy(isReadOnly = isReadOnly || current.isOsReadOnly)
        items[index] = updated
        itemsFlow.value = items.toList()
        return Resource.Success(updated)
    }

    override suspend fun deleteRoot(id: String): Resource<Unit> {
        nextDeleteError?.let { return Resource.Error(it) }
        val removed = items.removeAll { it.id == id && !it.isStatic }
        if (removed) itemsFlow.value = items.toList()
        return if (removed) Resource.Success(Unit) else Resource.Error(AppError.NotFound)
    }
}

private class FakeAuthRepositoryForSettingsVm : AuthRepository {
    private val authenticated = MutableStateFlow(true)
    val currentUser = MutableStateFlow<fr.passerelle.client.core.domain.model.CurrentUser?>(
        fr.passerelle.client.core.domain.model.CurrentUser(
            id = "admin-1",
            username = "admin",
            role = fr.passerelle.client.core.domain.model.UserRole.ADMIN,
            rootPermissions = emptyList(),
            createdAt = NOW,
        )
    )
    var logoutCalled = false
    var nextLogoutResult: Resource<Unit> = Resource.Success(Unit)

    override fun observeIsAuthenticated(): StateFlow<Boolean> = authenticated
    override fun observeCurrentUser(): StateFlow<fr.passerelle.client.core.domain.model.CurrentUser?> = currentUser
    override suspend fun refreshCurrentUser(): Resource<fr.passerelle.client.core.domain.model.CurrentUser> =
        Resource.Success(currentUser.value!!)

    override suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<LoginResult> = error("Not used in SettingsViewModelTest")

    var sessions = mutableListOf(
        fr.passerelle.client.core.domain.model.UserSessionInfo(
            id = "s-current",
            deviceName = "Desktop",
            createdAt = NOW,
            expiresAt = NOW,
            isCurrent = true,
        ),
        fr.passerelle.client.core.domain.model.UserSessionInfo(
            id = "s-mobile",
            deviceName = "Mobile",
            createdAt = NOW,
            expiresAt = NOW,
            isCurrent = false,
        ),
        fr.passerelle.client.core.domain.model.UserSessionInfo(
            id = "s-tablet",
            deviceName = "Tablet",
            createdAt = NOW,
            expiresAt = NOW,
            isCurrent = false,
        ),
    )
    var revokeOtherSessionsCalled = false
    var loadDelayMs: Long = 0L

    override suspend fun getSessions(): Resource<List<fr.passerelle.client.core.domain.model.UserSessionInfo>> {
        if (loadDelayMs > 0L) kotlinx.coroutines.delay(loadDelayMs)
        return Resource.Success(sessions.toList())
    }

    override suspend fun revokeOtherSessions(): Resource<Unit> {
        revokeOtherSessionsCalled = true
        sessions.removeAll { !it.isCurrent }
        return Resource.Success(Unit)
    }

    override suspend fun logout(): Resource<Unit> {
        logoutCalled = true
        if (nextLogoutResult is Resource.Success) {
            authenticated.value = false
        }
        return nextLogoutResult
    }
}

private class FakeUserManagementRepositoryForSettingsVm :
    fr.passerelle.client.core.domain.repository.UserManagementRepository {
    val usersFlow = MutableStateFlow<List<fr.passerelle.client.core.domain.model.UserAccount>>(emptyList())
    val invitesFlow = MutableStateFlow<List<fr.passerelle.client.core.domain.model.UserInvite>>(emptyList())
    var getUsersCalls = 0
    var getInvitesCalls = 0
    var lastResetTwoFactorUserId: String? = null
    override fun observeUsers() = usersFlow
    override fun observeInvites() = invitesFlow
    override suspend fun getUsers(): Resource<List<fr.passerelle.client.core.domain.model.UserAccount>> {
        getUsersCalls++
        return Resource.Success(usersFlow.value)
    }
    override suspend fun createUser(
        username: String,
        password: String,
        role: fr.passerelle.client.core.domain.model.UserRole,
        rootPermissions: List<fr.passerelle.client.core.domain.model.UserRootPermission>,
        requireTwoFactor: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.UserAccount> {
        val created = fr.passerelle.client.core.domain.model.UserAccount(
            id = "u-${usersFlow.value.size + 1}",
            username = username,
            role = role,
            isActive = true,
            rootPermissions = rootPermissions,
            createdAt = NOW,
            twoFactorEnabled = false,
            requireTwoFactor = requireTwoFactor,
        )
        usersFlow.value = usersFlow.value + created
        return Resource.Success(created)
    }
    override suspend fun updateUser(
        id: String,
        role: fr.passerelle.client.core.domain.model.UserRole?,
        isActive: Boolean?,
        rootPermissions: List<fr.passerelle.client.core.domain.model.UserRootPermission>?,
        requireTwoFactor: Boolean?,
    ): Resource<fr.passerelle.client.core.domain.model.UserAccount> {
        val existing = usersFlow.value.firstOrNull { it.id == id } ?: return Resource.Error(AppError.NotFound)
        val updated = existing.copy(
            role = role ?: existing.role,
            isActive = isActive ?: existing.isActive,
            rootPermissions = rootPermissions ?: existing.rootPermissions,
            requireTwoFactor = requireTwoFactor ?: existing.requireTwoFactor,
        )
        usersFlow.value = usersFlow.value.map { if (it.id == id) updated else it }
        return Resource.Success(updated)
    }
    override suspend fun resetUserPassword(id: String, newPassword: String) = Resource.Success(Unit)
    override suspend fun resetUserTwoFactor(id: String): Resource<Unit> {
        lastResetTwoFactorUserId = id
        val existing = usersFlow.value.firstOrNull { it.id == id } ?: return Resource.Error(AppError.NotFound)
        usersFlow.value = usersFlow.value.map {
            if (it.id == id) existing.copy(twoFactorEnabled = false) else it
        }
        return Resource.Success(Unit)
    }
    override suspend fun deleteUser(id: String): Resource<Unit> {
        usersFlow.value = usersFlow.value.filterNot { it.id == id }
        return Resource.Success(Unit)
    }
    override suspend fun getInvites(): Resource<List<fr.passerelle.client.core.domain.model.UserInvite>> {
        getInvitesCalls++
        return Resource.Success(invitesFlow.value)
    }
    override suspend fun createInvite(
        role: fr.passerelle.client.core.domain.model.UserRole,
        rootPermissions: List<fr.passerelle.client.core.domain.model.UserRootPermission>,
        expiresInSeconds: Long?,
    ) = Resource.Error(AppError.UnexpectedError())
    override suspend fun deleteInvite(id: String): Resource<Unit> {
        invitesFlow.value = invitesFlow.value.filterNot { it.id == id }
        return Resource.Success(Unit)
    }
}

private class FakeTwoFactorRepositoryForSettingsVm : TwoFactorRepository {
    val statusFlow = MutableStateFlow<TwoFactorStatus?>(null)
    val policyFlow = MutableStateFlow<SecurityPolicy?>(null)

    var currentStatus = TwoFactorStatus(
        twoFactorEnabled = false,
        totpEnabled = false,
        recoveryCodesRemaining = 0,
        requireTwoFactor = false,
        globalRequireTwoFactor = false,
        securityKeys = emptyList(),
    )
    var currentPolicy = SecurityPolicy(requireTwoFactorGlobal = false)
    var getTwoFactorStatusCalls = 0
    var getSecurityPolicyCalls = 0
    var nextDisableTotpError: AppError? = null
    var lastCopiedCodes = listOf("REC-11111", "REC-22222", "REC-33333")

    override fun observeTwoFactorStatus(): StateFlow<TwoFactorStatus?> = statusFlow
    override fun observeSecurityPolicy(): StateFlow<SecurityPolicy?> = policyFlow

    override suspend fun verifyLoginCode(
        serverUrl: String,
        challengeToken: String,
        method: TwoFactorMethod,
        code: String,
    ): Resource<AuthSession> = error("Not used")

    override suspend fun startLoginWebAuthn(
        serverUrl: String,
        challengeToken: String,
    ): Resource<WebAuthnAssertionChallenge> = error("Not used")

    override suspend fun finishLoginWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        credentialId: String,
        clientDataJson: String,
        authenticatorData: String,
        signature: String,
    ): Resource<AuthSession> = error("Not used")

    override suspend fun onboardingSetupTotp(
        serverUrl: String,
        challengeToken: String,
    ): Resource<TotpSetupData> = error("Not used")

    override suspend fun onboardingConfirmTotp(
        serverUrl: String,
        challengeToken: String,
        code: String,
    ): Resource<OnboardingTwoFactorResult> = error("Not used")

    override suspend fun onboardingStartWebAuthn(
        serverUrl: String,
        challengeToken: String,
    ): Resource<WebAuthnCreationChallenge> = error("Not used")

    override suspend fun onboardingFinishWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: List<String>,
    ): Resource<OnboardingTwoFactorResult> = error("Not used")

    override suspend fun completeOnboardingSession(session: AuthSession) {}

    override suspend fun getTwoFactorStatus(): Resource<TwoFactorStatus> {
        getTwoFactorStatusCalls++
        statusFlow.value = currentStatus
        return Resource.Success(currentStatus)
    }

    override suspend fun setupTotp(): Resource<TotpSetupData> = Resource.Success(
        TotpSetupData(
            secret = "JBSWY3DPEHPK3PXP",
            otpauthUri = "otpauth://totp/Passerelle:admin?secret=JBSWY3DPEHPK3PXP",
            qrSvg = "<svg viewBox=\"0 0 21 21\"><rect x=\"0\" y=\"0\" width=\"1\" height=\"1\"/></svg>",
        )
    )

    override suspend fun confirmTotp(code: String): Resource<List<String>> {
        currentStatus = currentStatus.copy(
            twoFactorEnabled = true,
            totpEnabled = true,
            recoveryCodesRemaining = lastCopiedCodes.size,
        )
        statusFlow.value = currentStatus
        return Resource.Success(lastCopiedCodes)
    }

    override suspend fun disableTotp(currentPassword: String): Resource<Unit> {
        nextDisableTotpError?.let { return Resource.Error(it) }
        val keysRemaining = currentStatus.securityKeys.isNotEmpty()
        currentStatus = currentStatus.copy(
            totpEnabled = false,
            twoFactorEnabled = keysRemaining,
            recoveryCodesRemaining = if (keysRemaining) currentStatus.recoveryCodesRemaining else 0,
        )
        statusFlow.value = currentStatus
        return Resource.Success(Unit)
    }

    override suspend fun regenerateRecoveryCodes(currentPassword: String): Resource<List<String>> {
        val regenerated = listOf("NEW-AAAAA", "NEW-BBBBB", "NEW-CCCCC")
        currentStatus = currentStatus.copy(recoveryCodesRemaining = regenerated.size)
        statusFlow.value = currentStatus
        return Resource.Success(regenerated)
    }

    override suspend fun startWebAuthnRegistration(): Resource<WebAuthnCreationChallenge> = Resource.Success(
        WebAuthnCreationChallenge(
            challengeId = "ch-reg-1",
            challenge = "challenge-b64",
            rpName = "Passerelle",
            rpId = "files.example.org",
            userId = "admin-1",
            userName = "admin",
            userDisplayName = "admin",
            pubKeyCredParams = emptyList(),
            excludeCredentials = emptyList(),
            residentKey = "preferred",
            userVerification = "preferred",
            timeout = 60_000L,
            attestation = "none",
        )
    )

    override suspend fun finishWebAuthnRegistration(
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: List<String>,
    ): Resource<RegisterSecurityKeyResult> {
        val newKey = SecurityKeyInfo(id = "key-1", name = name, createdAt = NOW)
        val codes = if (!currentStatus.twoFactorEnabled) listOf("KEY-11111", "KEY-22222") else emptyList()
        currentStatus = currentStatus.copy(
            twoFactorEnabled = true,
            securityKeys = currentStatus.securityKeys + newKey,
            recoveryCodesRemaining = if (codes.isNotEmpty()) codes.size else currentStatus.recoveryCodesRemaining,
        )
        statusFlow.value = currentStatus
        return Resource.Success(RegisterSecurityKeyResult(newKey, codes))
    }

    override suspend fun deleteSecurityKey(id: String): Resource<Unit> {
        val remainingKeys = currentStatus.securityKeys.filterNot { it.id == id }
        val enabled = currentStatus.totpEnabled || remainingKeys.isNotEmpty()
        currentStatus = currentStatus.copy(
            securityKeys = remainingKeys,
            twoFactorEnabled = enabled,
            recoveryCodesRemaining = if (enabled) currentStatus.recoveryCodesRemaining else 0,
        )
        statusFlow.value = currentStatus
        return Resource.Success(Unit)
    }

    override suspend fun getSecurityPolicy(): Resource<SecurityPolicy> {
        getSecurityPolicyCalls++
        policyFlow.value = currentPolicy
        return Resource.Success(currentPolicy)
    }

    override suspend fun updateSecurityPolicy(requireTwoFactorGlobal: Boolean): Resource<SecurityPolicy> {
        currentPolicy = SecurityPolicy(requireTwoFactorGlobal = requireTwoFactorGlobal)
        currentStatus = currentStatus.copy(globalRequireTwoFactor = requireTwoFactorGlobal)
        policyFlow.value = currentPolicy
        statusFlow.value = currentStatus
        return Resource.Success(currentPolicy)
    }
}

private class FakeSecurityKeyProviderForSettingsVm : SecurityKeyProvider {
    override var isSupported: Boolean = true
    var lastCreationChallenge: WebAuthnCreationChallenge? = null
    var nextCreateResult: Result<WebAuthnRegistrationResult> = Result.success(
        WebAuthnRegistrationResult(
            credentialId = "cred-id-1",
            clientDataJson = "client-data-1",
            attestationObject = "attestation-1",
            transports = listOf("usb"),
        )
    )

    override suspend fun createCredential(challenge: WebAuthnCreationChallenge): Result<WebAuthnRegistrationResult> {
        lastCreationChallenge = challenge
        return nextCreateResult
    }

    override suspend fun getAssertion(challenge: WebAuthnAssertionChallenge): Result<WebAuthnAssertionResult> =
        error("Not used in SettingsViewModelTest")
}

private class FakePlatformActionsForSettingsVm : fr.passerelle.client.core.platform.PlatformActions {
    override val deviceName: String = "Test"
    var lastCopiedText: String? = null
    override fun copyToClipboard(text: String) {
        lastCopiedText = text
    }
    override suspend fun shareLink(url: String, title: String) =
        fr.passerelle.client.core.platform.ShareOutcome.COPIED_TO_CLIPBOARD
    override fun openExternalUrl(url: String) {}
}

private class FakeApiTokenRepositoryForSettingsVm :
    fr.passerelle.client.core.domain.repository.ApiTokenRepository {
    val tokensFlow = MutableStateFlow<List<fr.passerelle.client.core.domain.model.ApiTokenInfo>>(emptyList())
    var getTokensCalls = 0
    var lastCreatedExpiresInSeconds: Long? = null
    var nextDeleteError: AppError? = null

    override fun observeTokens(): StateFlow<List<fr.passerelle.client.core.domain.model.ApiTokenInfo>> =
        tokensFlow

    override suspend fun getTokens(): Resource<List<fr.passerelle.client.core.domain.model.ApiTokenInfo>> {
        getTokensCalls++
        return Resource.Success(tokensFlow.value)
    }

    override suspend fun createToken(
        name: String,
        scopes: List<fr.passerelle.client.core.domain.model.ApiTokenScope>,
        expiresInSeconds: Long?,
    ): Resource<fr.passerelle.client.core.domain.model.CreatedApiToken> {
        lastCreatedExpiresInSeconds = expiresInSeconds
        val created = fr.passerelle.client.core.domain.model.ApiTokenInfo(
            id = "pat-${tokensFlow.value.size + 1}",
            name = name,
            tokenPrefix = "pat_deadbeef",
            scopes = scopes,
            expiresAt = expiresInSeconds?.let { NOW },
            lastUsedAt = null,
            createdAt = NOW,
        )
        tokensFlow.value = listOf(created) + tokensFlow.value
        return Resource.Success(
            fr.passerelle.client.core.domain.model.CreatedApiToken(
                token = created,
                secret = "pat_deadbeef_secret_value",
            )
        )
    }

    override suspend fun deleteToken(id: String): Resource<Unit> {
        nextDeleteError?.let { return Resource.Error(it) }
        tokensFlow.value = tokensFlow.value.filterNot { it.id == id }
        return Resource.Success(Unit)
    }
}

private class FakeAdminOpsRepositoryForSettingsVm :
    fr.passerelle.client.core.domain.repository.AdminOpsRepository {
    val webhooksFlow = MutableStateFlow<List<fr.passerelle.client.core.domain.model.Webhook>>(emptyList())
    var auditPagesByCursor = mutableMapOf<String?, fr.passerelle.client.core.domain.model.AuditPage>()
    var lastAuditEventType: String? = null
    var lastAuditCursor: String? = null
    var nextTestResult = fr.passerelle.client.core.domain.model.WebhookTestResult(ok = true, statusCode = 200)
    var nextStorageStats = fr.passerelle.client.core.domain.model.StorageStats(
        dbBytes = 100_000L,
        uploadsBytes = 500_000L,
        thumbnailsBytes = 200_000L,
        expiredOrRevokedSharesCount = 3L,
        orphanUploadsCount = 2L,
        orphanUploadsBytes = 150_000L,
    )
    var nextCleanupResult = fr.passerelle.client.core.domain.model.StorageCleanupResult(
        freedBytes = 150_000L,
        removedItems = 5L,
    )
    var lastCleanupRequest: fr.passerelle.client.core.domain.model.StorageCleanupRequest? = null
    var getAuditCalls = 0
    var getWebhooksCalls = 0
    var getStorageCalls = 0

    override suspend fun getAuditEvents(
        eventType: String?,
        actor: String?,
        limit: Int,
        cursor: String?,
    ): Resource<fr.passerelle.client.core.domain.model.AuditPage> {
        getAuditCalls++
        lastAuditEventType = eventType
        lastAuditCursor = cursor
        val page = auditPagesByCursor[cursor]
            ?: fr.passerelle.client.core.domain.model.AuditPage(emptyList(), null)
        val filtered = if (eventType == null) page else page.copy(
            events = page.events.filter { it.eventType == eventType }
        )
        return Resource.Success(filtered)
    }

    override fun observeWebhooks(): StateFlow<List<fr.passerelle.client.core.domain.model.Webhook>> = webhooksFlow

    override suspend fun getWebhooks(): Resource<List<fr.passerelle.client.core.domain.model.Webhook>> {
        getWebhooksCalls++
        return Resource.Success(webhooksFlow.value)
    }

    override suspend fun createWebhook(
        params: fr.passerelle.client.core.domain.model.CreateWebhookParams,
    ): Resource<fr.passerelle.client.core.domain.model.Webhook> {
        val created = fr.passerelle.client.core.domain.model.Webhook(
            id = "wh-${webhooksFlow.value.size + 1}",
            name = params.name,
            preset = params.preset,
            url = params.url,
            hasSecret = !params.secret.isNullOrEmpty(),
            events = params.events,
            isEnabled = params.isEnabled,
            createdAt = NOW,
        )
        webhooksFlow.value = listOf(created) + webhooksFlow.value
        return Resource.Success(created)
    }

    override suspend fun updateWebhook(
        params: fr.passerelle.client.core.domain.model.UpdateWebhookParams,
    ): Resource<fr.passerelle.client.core.domain.model.Webhook> {
        val existing = webhooksFlow.value.firstOrNull { it.id == params.id }
            ?: return Resource.Error(AppError.NotFound)
        val updated = existing.copy(
            name = params.name ?: existing.name,
            preset = params.preset ?: existing.preset,
            url = params.url ?: existing.url,
            hasSecret = when {
                params.clearSecret -> false
                !params.secret.isNullOrEmpty() -> true
                else -> existing.hasSecret
            },
            events = params.events ?: existing.events,
            isEnabled = params.isEnabled ?: existing.isEnabled,
        )
        webhooksFlow.value = webhooksFlow.value.map { if (it.id == params.id) updated else it }
        return Resource.Success(updated)
    }

    override suspend fun deleteWebhook(id: String): Resource<Unit> {
        webhooksFlow.value = webhooksFlow.value.filterNot { it.id == id }
        return Resource.Success(Unit)
    }

    override suspend fun testWebhook(
        id: String,
    ): Resource<fr.passerelle.client.core.domain.model.WebhookTestResult> = Resource.Success(nextTestResult)

    override suspend fun getStorageStats(): Resource<fr.passerelle.client.core.domain.model.StorageStats> {
        getStorageCalls++
        return Resource.Success(nextStorageStats)
    }

    override suspend fun runStorageCleanup(
        request: fr.passerelle.client.core.domain.model.StorageCleanupRequest,
    ): Resource<fr.passerelle.client.core.domain.model.StorageCleanupResult> {
        lastCleanupRequest = request
        nextStorageStats = nextStorageStats.copy(
            expiredOrRevokedSharesCount = if (request.purgeExpiredShares) 0L else nextStorageStats.expiredOrRevokedSharesCount,
            orphanUploadsCount = if (request.purgeOrphanUploads) 0L else nextStorageStats.orphanUploadsCount,
            orphanUploadsBytes = if (request.purgeOrphanUploads) 0L else nextStorageStats.orphanUploadsBytes,
            thumbnailsBytes = if (request.clearThumbnailCache) 0L else nextStorageStats.thumbnailsBytes,
        )
        return Resource.Success(nextCleanupResult)
    }
}

private class FakeThemePreferenceStoreForSettingsVm : ThemePreferenceStore {
    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    override val themeMode: StateFlow<ThemeMode> = _themeMode

    override fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private lateinit var rootRepo: FakeRootFolderRepositoryForSettingsVm
    private lateinit var authRepo: FakeAuthRepositoryForSettingsVm
    private lateinit var userRepo: FakeUserManagementRepositoryForSettingsVm
    private lateinit var twoFactorRepo: FakeTwoFactorRepositoryForSettingsVm
    private lateinit var adminOpsRepo: FakeAdminOpsRepositoryForSettingsVm
    private lateinit var apiTokenRepo: FakeApiTokenRepositoryForSettingsVm
    private lateinit var securityKeyProvider: FakeSecurityKeyProviderForSettingsVm
    private lateinit var themePreferenceStore: FakeThemePreferenceStoreForSettingsVm
    private lateinit var platformActions: FakePlatformActionsForSettingsVm
    private lateinit var viewModel: SettingsViewModel

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        rootRepo = FakeRootFolderRepositoryForSettingsVm()
        authRepo = FakeAuthRepositoryForSettingsVm()
        userRepo = FakeUserManagementRepositoryForSettingsVm()
        twoFactorRepo = FakeTwoFactorRepositoryForSettingsVm()
        adminOpsRepo = FakeAdminOpsRepositoryForSettingsVm()
        apiTokenRepo = FakeApiTokenRepositoryForSettingsVm()
        securityKeyProvider = FakeSecurityKeyProviderForSettingsVm()
        themePreferenceStore = FakeThemePreferenceStoreForSettingsVm()
        platformActions = FakePlatformActionsForSettingsVm()
        viewModel = SettingsViewModel(
            observeRootFoldersUseCase = ObserveRootFoldersUseCase(rootRepo),
            getRootFoldersUseCase = GetRootFoldersUseCase(rootRepo),
            addRootFolderUseCase = AddRootFolderUseCase(rootRepo),
            updateRootFolderUseCase = UpdateRootFolderUseCase(rootRepo),
            deleteRootFolderUseCase = DeleteRootFolderUseCase(rootRepo),
            logoutUseCase = LogoutUseCase(authRepo),
            observeCurrentUserUseCase = fr.passerelle.client.core.domain.usecase.ObserveCurrentUserUseCase(authRepo),
            refreshCurrentUserUseCase = fr.passerelle.client.core.domain.usecase.RefreshCurrentUserUseCase(authRepo),
            changePasswordUseCase = fr.passerelle.client.core.domain.usecase.ChangePasswordUseCase(authRepo),
            getSessionsUseCase = fr.passerelle.client.core.domain.usecase.GetSessionsUseCase(authRepo),
            revokeSessionUseCase = fr.passerelle.client.core.domain.usecase.RevokeSessionUseCase(authRepo),
            revokeOtherSessionsUseCase = fr.passerelle.client.core.domain.usecase.RevokeOtherSessionsUseCase(authRepo),
            observeUsersUseCase = fr.passerelle.client.core.domain.usecase.ObserveUsersUseCase(userRepo),
            getUsersUseCase = fr.passerelle.client.core.domain.usecase.GetUsersUseCase(userRepo),
            createUserUseCase = fr.passerelle.client.core.domain.usecase.CreateUserUseCase(userRepo),
            updateUserUseCase = fr.passerelle.client.core.domain.usecase.UpdateUserUseCase(userRepo),
            resetUserPasswordUseCase = fr.passerelle.client.core.domain.usecase.ResetUserPasswordUseCase(userRepo),
            deleteUserUseCase = fr.passerelle.client.core.domain.usecase.DeleteUserUseCase(userRepo),
            observeInvitesUseCase = fr.passerelle.client.core.domain.usecase.ObserveInvitesUseCase(userRepo),
            getInvitesUseCase = fr.passerelle.client.core.domain.usecase.GetInvitesUseCase(userRepo),
            createInviteUseCase = fr.passerelle.client.core.domain.usecase.CreateInviteUseCase(userRepo),
            deleteInviteUseCase = fr.passerelle.client.core.domain.usecase.DeleteInviteUseCase(userRepo),
            observeTwoFactorStatusUseCase = ObserveTwoFactorStatusUseCase(twoFactorRepo),
            getTwoFactorStatusUseCase = GetTwoFactorStatusUseCase(twoFactorRepo),
            observeSecurityPolicyUseCase = ObserveSecurityPolicyUseCase(twoFactorRepo),
            getSecurityPolicyUseCase = GetSecurityPolicyUseCase(twoFactorRepo),
            updateSecurityPolicyUseCase = UpdateSecurityPolicyUseCase(twoFactorRepo),
            setupTotpUseCase = SetupTotpUseCase(twoFactorRepo),
            confirmTotpUseCase = ConfirmTotpUseCase(twoFactorRepo),
            disableTotpUseCase = DisableTotpUseCase(twoFactorRepo),
            regenerateRecoveryCodesUseCase = RegenerateRecoveryCodesUseCase(twoFactorRepo),
            startWebAuthnRegistrationUseCase = StartWebAuthnRegistrationUseCase(twoFactorRepo),
            finishWebAuthnRegistrationUseCase = FinishWebAuthnRegistrationUseCase(twoFactorRepo),
            deleteSecurityKeyUseCase = DeleteSecurityKeyUseCase(twoFactorRepo),
            resetUserTwoFactorUseCase = ResetUserTwoFactorUseCase(userRepo),
            getAuditEventsUseCase = fr.passerelle.client.core.domain.usecase.GetAuditEventsUseCase(adminOpsRepo),
            observeWebhooksUseCase = fr.passerelle.client.core.domain.usecase.ObserveWebhooksUseCase(adminOpsRepo),
            refreshWebhooksUseCase = fr.passerelle.client.core.domain.usecase.RefreshWebhooksUseCase(adminOpsRepo),
            createWebhookUseCase = fr.passerelle.client.core.domain.usecase.CreateWebhookUseCase(adminOpsRepo),
            updateWebhookUseCase = fr.passerelle.client.core.domain.usecase.UpdateWebhookUseCase(adminOpsRepo),
            deleteWebhookUseCase = fr.passerelle.client.core.domain.usecase.DeleteWebhookUseCase(adminOpsRepo),
            testWebhookUseCase = fr.passerelle.client.core.domain.usecase.TestWebhookUseCase(adminOpsRepo),
            getStorageStatsUseCase = fr.passerelle.client.core.domain.usecase.GetStorageStatsUseCase(adminOpsRepo),
            runStorageCleanupUseCase = fr.passerelle.client.core.domain.usecase.RunStorageCleanupUseCase(adminOpsRepo),
            observeApiTokensUseCase = fr.passerelle.client.core.domain.usecase.ObserveApiTokensUseCase(apiTokenRepo),
            refreshApiTokensUseCase = fr.passerelle.client.core.domain.usecase.RefreshApiTokensUseCase(apiTokenRepo),
            createApiTokenUseCase = fr.passerelle.client.core.domain.usecase.CreateApiTokenUseCase(apiTokenRepo),
            deleteApiTokenUseCase = fr.passerelle.client.core.domain.usecase.DeleteApiTokenUseCase(apiTokenRepo),
            securityKeyProvider = securityKeyProvider,
            themePreferenceStore = themePreferenceStore,
            platformActions = platformActions,
        )
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial load populates root folders and finishes loading`() = runTest {
        val state = viewModel.uiState.value
        assertFalse(state.isLoadingRoots)
        assertNull(state.rootsError)
        assertEquals(3, state.rootFolders.size)
        assertEquals("Config", state.rootFolders[0].name)
        assertEquals("Photos", state.rootFolders[1].name)
    }

    @Test
    fun `addRoot validates input and adds root with readOnly flag`() = runTest {
        viewModel.onNewRootPathChange("   ")
        viewModel.addRoot()
        assertEquals(ErrorMessageKey.REQUIRED_FIELDS, viewModel.uiState.value.rootsError?.key)

        viewModel.onNewRootPathChange("/mnt/videos")
        viewModel.onNewRootNameChange("Videos")
        viewModel.onNewRootReadOnlyChange(true)

        viewModel.events.test {
            viewModel.addRoot()
            val state = viewModel.uiState.value
            assertFalse(state.isSubmittingRoot)
            assertNull(state.rootsError)
            assertEquals("", state.newRootPath)
            assertEquals("", state.newRootName)
            assertFalse(state.newRootReadOnly)
            assertEquals(4, state.rootFolders.size)
            assertTrue(state.rootFolders.last().isReadOnly)
            assertEquals("Videos", state.rootFolders.last().name)
            assertEquals(SettingsUiEvent.RootAdded, awaitItem())
        }
    }

    @Test
    fun `toggleRootReadOnly updates dynamic writable root and ignores static or osReadOnly roots`() = runTest {
        val staticRoot = viewModel.uiState.value.rootFolders.first { it.isStatic }
        val osReadOnlyRoot = viewModel.uiState.value.rootFolders.first { it.isOsReadOnly && !it.isStatic }
        val writableRoot = viewModel.uiState.value.rootFolders.first { it.id == "r-1" }

        viewModel.toggleRootReadOnly(staticRoot)
        viewModel.toggleRootReadOnly(osReadOnlyRoot)
        assertTrue(viewModel.uiState.value.updatingRootIds.isEmpty())

        viewModel.events.test {
            viewModel.toggleRootReadOnly(writableRoot)
            val updated = viewModel.uiState.value.rootFolders.first { it.id == "r-1" }
            assertTrue(updated.isReadOnly)
            assertTrue(viewModel.uiState.value.updatingRootIds.isEmpty())
            assertEquals(SettingsUiEvent.RootUpdated, awaitItem())
        }

        rootRepo.nextUpdateError = AppError.NetworkError
        viewModel.events.test {
            viewModel.toggleRootReadOnly(viewModel.uiState.value.rootFolders.first { it.id == "r-1" })
            val event = awaitItem()
            assertTrue(event is SettingsUiEvent.Error)
            assertEquals(ErrorMessageKey.NETWORK_ERROR, event.error.key)
            assertTrue(viewModel.uiState.value.updatingRootIds.isEmpty())
        }
    }

    @Test
    fun `requestDeleteRoot and confirmDeleteRoot removes dynamic root`() = runTest {
        val dynamicRoot = viewModel.uiState.value.rootFolders.first { it.id == "r-1" }
        val staticRoot = viewModel.uiState.value.rootFolders.first { it.isStatic }

        viewModel.requestDeleteRoot(staticRoot)
        assertNull(viewModel.uiState.value.pendingDeleteRoot)

        viewModel.requestDeleteRoot(dynamicRoot)
        assertEquals("r-1", viewModel.uiState.value.pendingDeleteRoot?.id)

        viewModel.dismissDeleteRoot()
        assertNull(viewModel.uiState.value.pendingDeleteRoot)

        viewModel.requestDeleteRoot(dynamicRoot)
        viewModel.events.test {
            viewModel.confirmDeleteRoot()
            assertNull(viewModel.uiState.value.pendingDeleteRoot)
            assertTrue(viewModel.uiState.value.deletingRootIds.isEmpty())
            assertFalse(viewModel.uiState.value.rootFolders.any { it.id == "r-1" })
            assertEquals(SettingsUiEvent.RootDeleted, awaitItem())
        }
    }

    @Test
    fun `logout confirmation modal opens dismisses and executes logout`() = runTest {
        assertFalse(viewModel.uiState.value.isLogoutConfirmOpen)

        viewModel.requestLogout()
        assertTrue(viewModel.uiState.value.isLogoutConfirmOpen)

        viewModel.dismissLogout()
        assertFalse(viewModel.uiState.value.isLogoutConfirmOpen)

        viewModel.requestLogout()
        viewModel.confirmLogout()
        assertTrue(authRepo.logoutCalled)
        assertFalse(viewModel.uiState.value.isLogoutConfirmOpen)
        assertFalse(viewModel.uiState.value.isLoggingOut)
        assertFalse(authRepo.observeIsAuthenticated().value)
    }

    @Test
    fun `revokeOtherSessions removes non-current sessions and emits event`() = runTest {
        assertEquals(3, viewModel.uiState.value.sessions.size)

        viewModel.events.test {
            viewModel.revokeOtherSessions()
            assertTrue(authRepo.revokeOtherSessionsCalled)
            assertFalse(viewModel.uiState.value.isRevokingOtherSessions)
            assertEquals(1, viewModel.uiState.value.sessions.size)
            assertTrue(viewModel.uiState.value.sessions.single().isCurrent)
            assertEquals(SettingsUiEvent.OtherSessionsRevoked, awaitItem())
        }
    }

    @Test
    fun `users list updates reactively on create edit delete and reloads after re-login`() = runTest {
        val initialCalls = userRepo.getUsersCalls

        // Create, edit, and delete propagate reactively through observeUsers()
        viewModel.submitCreateUser(
            username = "alice",
            password = "AlicePassword123!",
            role = fr.passerelle.client.core.domain.model.UserRole.USER,
            permissions = emptyList(),
        )
        assertEquals(listOf("alice"), viewModel.uiState.value.users.map { it.username })

        val aliceId = viewModel.uiState.value.users.single().id
        viewModel.submitEditUser(
            userId = aliceId,
            role = fr.passerelle.client.core.domain.model.UserRole.ADMIN,
            isActive = false,
            permissions = emptyList(),
        )
        assertEquals(fr.passerelle.client.core.domain.model.UserRole.ADMIN, viewModel.uiState.value.users.single().role)
        assertFalse(viewModel.uiState.value.users.single().isActive)

        viewModel.requestDeleteUser(viewModel.uiState.value.users.single())
        viewModel.confirmDeleteUser()
        assertTrue(viewModel.uiState.value.users.isEmpty())

        // Logout then re-login as admin triggers fresh users & invites fetch
        val admin = authRepo.currentUser.value
        authRepo.currentUser.value = null
        authRepo.currentUser.value = admin
        assertTrue(
            userRepo.getUsersCalls > initialCalls,
            "Expected getUsers() to be re-fetched after logout and re-login",
        )
    }

    @Test
    fun `silent refresh updates users and invites without toggling loading indicator`() = runTest {
        val beforeUsers = userRepo.getUsersCalls
        val beforeInvites = userRepo.getInvitesCalls

        viewModel.refreshUsersAndInvites(silent = true)

        assertFalse(viewModel.uiState.value.isLoadingUsers)
        assertEquals(beforeUsers + 1, userRepo.getUsersCalls)
        assertEquals(beforeInvites + 1, userRepo.getInvitesCalls)
    }

    @Test
    fun `initial load fetches 2FA status and admin global security policy`() = runTest {
        val state = viewModel.uiState.value
        assertTrue(twoFactorRepo.getTwoFactorStatusCalls >= 1)
        assertTrue(twoFactorRepo.getSecurityPolicyCalls >= 1)
        assertNotNull(state.twoFactorStatus)
        assertFalse(state.twoFactorStatus!!.twoFactorEnabled)
        assertNotNull(state.securityPolicy)
        assertFalse(state.securityPolicy!!.requireTwoFactorGlobal)
        assertTrue(state.isSecurityKeySupported)
    }

    @Test
    fun `TOTP enrollment flow opens setup confirms code emits TotpEnabled and shows recovery codes`() = runTest {
        viewModel.openTotpSetup()
        val pendingSetup = viewModel.uiState.value.pendingTotpSetup
        assertNotNull(pendingSetup)
        assertEquals("JBSWY3DPEHPK3PXP", pendingSetup.secret)

        viewModel.events.test {
            viewModel.confirmTotpSetup("123456")
            assertEquals(SettingsUiEvent.TotpEnabled, awaitItem())
        }

        val state = viewModel.uiState.value
        assertNull(state.pendingTotpSetup)
        assertEquals(listOf("REC-11111", "REC-22222", "REC-33333"), state.generatedRecoveryCodes)
        assertTrue(state.twoFactorStatus?.totpEnabled == true)
        assertTrue(state.twoFactorStatus?.twoFactorEnabled == true)

        viewModel.dismissGeneratedRecoveryCodes()
        assertNull(viewModel.uiState.value.generatedRecoveryCodes)
    }

    @Test
    fun `disable TOTP emits TotpDisabled on success and surfaces TwoFactorRequired error when rejected`() = runTest {
        viewModel.openTotpSetup()
        viewModel.confirmTotpSetup("123456")
        viewModel.dismissGeneratedRecoveryCodes()

        twoFactorRepo.nextDisableTotpError = AppError.TwoFactorRequired
        viewModel.openDisableTotp()
        assertTrue(viewModel.uiState.value.isDisableTotpOpen)

        viewModel.events.test {
            viewModel.submitDisableTotp("AdminPass123!")
            val event = awaitItem()
            assertTrue(event is SettingsUiEvent.Error)
            assertEquals(ErrorMessageKey.TWO_FACTOR_REQUIRED, event.error.key)
        }
        assertTrue(viewModel.uiState.value.twoFactorStatus?.totpEnabled == true)

        twoFactorRepo.nextDisableTotpError = null
        viewModel.events.test {
            viewModel.submitDisableTotp("AdminPass123!")
            assertEquals(SettingsUiEvent.TotpDisabled, awaitItem())
        }
        assertFalse(viewModel.uiState.value.isDisableTotpOpen)
        assertFalse(viewModel.uiState.value.twoFactorStatus?.totpEnabled == true)
    }

    @Test
    fun `regenerate recovery codes updates generatedRecoveryCodes dialog state`() = runTest {
        viewModel.openRegenerateRecoveryCodes()
        assertTrue(viewModel.uiState.value.isRegenerateRecoveryOpen)

        viewModel.submitRegenerateRecoveryCodes("AdminPass123!")

        val state = viewModel.uiState.value
        assertFalse(state.isRegenerateRecoveryOpen)
        assertEquals(listOf("NEW-AAAAA", "NEW-BBBBB", "NEW-CCCCC"), state.generatedRecoveryCodes)
        assertEquals(3, state.twoFactorStatus?.recoveryCodesRemaining)
    }

    @Test
    fun `register and delete WebAuthn security key updates status and emits events`() = runTest {
        viewModel.openAddSecurityKey()
        assertTrue(viewModel.uiState.value.isAddSecurityKeyOpen)

        viewModel.events.test {
            viewModel.submitAddSecurityKey("YubiKey 5C")
            assertEquals(SettingsUiEvent.SecurityKeyAdded, awaitItem())
        }

        val afterAdd = viewModel.uiState.value
        assertFalse(afterAdd.isAddSecurityKeyOpen)
        assertNotNull(securityKeyProvider.lastCreationChallenge)
        assertEquals("files.example.org", securityKeyProvider.lastCreationChallenge?.rpId)
        assertEquals(listOf("KEY-11111", "KEY-22222"), afterAdd.generatedRecoveryCodes)
        assertEquals(1, afterAdd.twoFactorStatus?.securityKeys?.size)
        assertEquals("YubiKey 5C", afterAdd.twoFactorStatus?.securityKeys?.single()?.name)

        viewModel.dismissGeneratedRecoveryCodes()

        viewModel.events.test {
            viewModel.deleteSecurityKey("key-1")
            assertEquals(SettingsUiEvent.SecurityKeyDeleted, awaitItem())
        }

        val afterDelete = viewModel.uiState.value
        assertTrue(afterDelete.twoFactorStatus?.securityKeys?.isEmpty() == true)
        assertTrue(afterDelete.deletingSecurityKeyIds.isEmpty())
    }

    @Test
    fun `admin toggles global 2FA policy and resets user 2FA`() = runTest {
        viewModel.events.test {
            viewModel.toggleGlobalRequireTwoFactor(true)
            assertEquals(SettingsUiEvent.SecurityPolicyUpdated, awaitItem())
        }
        assertTrue(viewModel.uiState.value.securityPolicy?.requireTwoFactorGlobal == true)

        val userWith2Fa = fr.passerelle.client.core.domain.model.UserAccount(
            id = "u-2fa",
            username = "bob",
            role = fr.passerelle.client.core.domain.model.UserRole.USER,
            isActive = true,
            rootPermissions = emptyList(),
            createdAt = NOW,
            twoFactorEnabled = true,
            requireTwoFactor = true,
        )
        userRepo.usersFlow.value = listOf(userWith2Fa)

        viewModel.requestResetUserTwoFactor(userWith2Fa)
        assertEquals("u-2fa", viewModel.uiState.value.pendingResetTwoFactorUser?.id)

        viewModel.events.test {
            viewModel.confirmResetUserTwoFactor()
            assertEquals(SettingsUiEvent.UserTwoFactorReset, awaitItem())
        }

        assertNull(viewModel.uiState.value.pendingResetTwoFactorUser)
        assertEquals("u-2fa", userRepo.lastResetTwoFactorUserId)
        assertFalse(viewModel.uiState.value.users.single().twoFactorEnabled)
    }

    @Test
    fun `admin sees all eight settings sections in order and navigates compact detail`() = runTest {
        val initial = viewModel.uiState.value
        assertEquals(
            listOf(
                SettingsSection.CONNECTION,
                SettingsSection.APPEARANCE,
                SettingsSection.API_TOKENS,
                SettingsSection.FOLDERS,
                SettingsSection.USERS,
                SettingsSection.AUDIT,
                SettingsSection.WEBHOOKS,
                SettingsSection.STORAGE,
            ),
            initial.availableSections,
        )
        assertEquals(SettingsSection.CONNECTION, initial.selectedSection)
        assertFalse(initial.isCompactDetailOpen)

        viewModel.selectSection(SettingsSection.APPEARANCE)
        assertEquals(SettingsSection.APPEARANCE, viewModel.uiState.value.selectedSection)
        assertTrue(viewModel.uiState.value.isCompactDetailOpen)

        viewModel.selectSection(SettingsSection.API_TOKENS)
        assertEquals(SettingsSection.API_TOKENS, viewModel.uiState.value.selectedSection)
        assertTrue(viewModel.uiState.value.isCompactDetailOpen)

        viewModel.selectSection(SettingsSection.FOLDERS)
        assertEquals(SettingsSection.FOLDERS, viewModel.uiState.value.selectedSection)
        assertTrue(viewModel.uiState.value.isCompactDetailOpen)

        viewModel.closeCompactDetail()
        assertEquals(SettingsSection.FOLDERS, viewModel.uiState.value.selectedSection)
        assertFalse(viewModel.uiState.value.isCompactDetailOpen)

        viewModel.selectSection(SettingsSection.USERS)
        assertEquals(SettingsSection.USERS, viewModel.uiState.value.selectedSection)
        assertTrue(viewModel.uiState.value.isCompactDetailOpen)

        viewModel.selectSection(SettingsSection.AUDIT)
        assertEquals(SettingsSection.AUDIT, viewModel.uiState.value.selectedSection)
        viewModel.selectSection(SettingsSection.WEBHOOKS)
        assertEquals(SettingsSection.WEBHOOKS, viewModel.uiState.value.selectedSection)
        viewModel.selectSection(SettingsSection.STORAGE)
        assertEquals(SettingsSection.STORAGE, viewModel.uiState.value.selectedSection)
    }

    @Test
    fun `non-admin user sees connection, appearance, and api tokens sections and cannot select admin-only sections`() = runTest {
        authRepo.currentUser.value = fr.passerelle.client.core.domain.model.CurrentUser(
            id = "user-1",
            username = "alice",
            role = fr.passerelle.client.core.domain.model.UserRole.USER,
            rootPermissions = emptyList(),
            createdAt = NOW,
        )

        val state = viewModel.uiState.value
        assertEquals(
            listOf(SettingsSection.CONNECTION, SettingsSection.APPEARANCE, SettingsSection.API_TOKENS),
            state.availableSections,
        )
        assertEquals(SettingsSection.CONNECTION, state.selectedSection)

        viewModel.selectSection(SettingsSection.APPEARANCE)
        assertEquals(SettingsSection.APPEARANCE, viewModel.uiState.value.selectedSection)
        assertTrue(viewModel.uiState.value.isCompactDetailOpen)

        viewModel.selectSection(SettingsSection.API_TOKENS)
        assertEquals(SettingsSection.API_TOKENS, viewModel.uiState.value.selectedSection)
        assertTrue(viewModel.uiState.value.isCompactDetailOpen)

        viewModel.selectSection(SettingsSection.CONNECTION)
        viewModel.closeCompactDetail()

        listOf(
            SettingsSection.FOLDERS,
            SettingsSection.USERS,
            SettingsSection.AUDIT,
            SettingsSection.WEBHOOKS,
            SettingsSection.STORAGE,
        ).forEach { section ->
            viewModel.selectSection(section)
            assertEquals(SettingsSection.CONNECTION, viewModel.uiState.value.selectedSection)
            assertFalse(viewModel.uiState.value.isCompactDetailOpen)
        }
    }

    @Test
    fun `role downgrade from admin to user resets selected section to connection`() = runTest {
        viewModel.selectSection(SettingsSection.USERS)
        assertEquals(SettingsSection.USERS, viewModel.uiState.value.selectedSection)
        assertTrue(viewModel.uiState.value.isCompactDetailOpen)

        authRepo.currentUser.value = fr.passerelle.client.core.domain.model.CurrentUser(
            id = "user-1",
            username = "alice",
            role = fr.passerelle.client.core.domain.model.UserRole.USER,
            rootPermissions = emptyList(),
            createdAt = NOW,
        )

        val downgraded = viewModel.uiState.value
        assertEquals(
            listOf(SettingsSection.CONNECTION, SettingsSection.APPEARANCE, SettingsSection.API_TOKENS),
            downgraded.availableSections,
        )
        assertEquals(SettingsSection.CONNECTION, downgraded.selectedSection)
        assertFalse(downgraded.isCompactDetailOpen)
    }

    @Test
    fun `setThemeMode updates uiState and persists via themePreferenceStore`() = runTest {
        assertEquals(ThemeMode.SYSTEM, viewModel.uiState.value.themeMode)

        viewModel.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, themePreferenceStore.themeMode.value)
        assertEquals(ThemeMode.DARK, viewModel.uiState.value.themeMode)

        viewModel.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, themePreferenceStore.themeMode.value)
        assertEquals(ThemeMode.LIGHT, viewModel.uiState.value.themeMode)
    }

    @Test
    fun `audit filter and loadMore append paginated events cleanly`() = runTest {
        val evt1 = fr.passerelle.client.core.domain.model.AuditEvent(
            id = "e-1",
            createdAt = NOW,
            eventType = "share.created",
            actorUsername = "admin",
            summary = "Share 1 created",
        )
        val evt2 = fr.passerelle.client.core.domain.model.AuditEvent(
            id = "e-2",
            createdAt = NOW,
            eventType = "share.downloaded",
            actorUsername = "guest",
            summary = "Share 1 downloaded",
        )
        adminOpsRepo.auditPagesByCursor[null] = fr.passerelle.client.core.domain.model.AuditPage(
            events = listOf(evt1),
            nextCursor = "cursor-1",
        )
        adminOpsRepo.auditPagesByCursor["cursor-1"] = fr.passerelle.client.core.domain.model.AuditPage(
            events = listOf(evt2),
            nextCursor = null,
        )

        viewModel.refreshAuditEvents()
        assertEquals(listOf("e-1"), viewModel.uiState.value.auditEvents.map { it.id })
        assertEquals("cursor-1", viewModel.uiState.value.auditNextCursor)

        viewModel.loadMoreAuditEvents()
        assertEquals(listOf("e-1", "e-2"), viewModel.uiState.value.auditEvents.map { it.id })
        assertNull(viewModel.uiState.value.auditNextCursor)

        viewModel.selectAuditEventTypeFilter("share.created")
        assertEquals("share.created", viewModel.uiState.value.auditEventTypeFilter)
        assertEquals(listOf("e-1"), viewModel.uiState.value.auditEvents.map { it.id })
    }

    @Test
    fun `webhook create toggle test and delete update reactive state and emit events`() = runTest {
        viewModel.openCreateWebhook()
        assertTrue(viewModel.uiState.value.isWebhookDialogOpen)

        viewModel.events.test {
            viewModel.submitWebhook(
                name = "Homelab ntfy",
                preset = fr.passerelle.client.core.domain.model.WebhookPreset.NTFY,
                url = "https://ntfy.example.com/passerelle",
                secret = "secret123",
                clearSecret = false,
                events = listOf("share.downloaded"),
                isEnabled = true,
            )
            assertEquals(SettingsUiEvent.WebhookCreated, awaitItem())

            val created = viewModel.uiState.value.webhooks.single()
            assertFalse(viewModel.uiState.value.isWebhookDialogOpen)
            assertTrue(created.isEnabled)
            assertTrue(created.hasSecret)

            viewModel.toggleWebhookEnabled(created)
            assertEquals(SettingsUiEvent.WebhookUpdated, awaitItem())
            assertFalse(viewModel.uiState.value.webhooks.single().isEnabled)

            adminOpsRepo.nextTestResult = fr.passerelle.client.core.domain.model.WebhookTestResult(
                ok = true,
                statusCode = 200,
            )
            viewModel.testWebhook(viewModel.uiState.value.webhooks.single())
            assertEquals(SettingsUiEvent.WebhookTestSucceeded(200), awaitItem())

            adminOpsRepo.nextTestResult = fr.passerelle.client.core.domain.model.WebhookTestResult(
                ok = false,
                statusCode = 502,
                error = "Bad Gateway",
            )
            viewModel.testWebhook(viewModel.uiState.value.webhooks.single())
            assertEquals(SettingsUiEvent.WebhookTestFailed(502, "Bad Gateway"), awaitItem())

            viewModel.requestDeleteWebhook(viewModel.uiState.value.webhooks.single())
            viewModel.confirmDeleteWebhook()
            assertEquals(SettingsUiEvent.WebhookDeleted, awaitItem())
            assertTrue(viewModel.uiState.value.webhooks.isEmpty())
        }
    }

    @Test
    fun `storage cleanup validates selection confirms and refreshes stats`() = runTest {
        assertNotNull(viewModel.uiState.value.storageStats)
        assertEquals(3L, viewModel.uiState.value.storageStats?.expiredOrRevokedSharesCount)

        viewModel.setCleanupPurgeExpiredShares(false)
        viewModel.setCleanupPurgeOrphanUploads(false)
        viewModel.setCleanupClearThumbnailCache(false)
        viewModel.requestStorageCleanup()
        assertFalse(viewModel.uiState.value.isStorageCleanupConfirmOpen)

        viewModel.setCleanupPurgeExpiredShares(true)
        viewModel.setCleanupPurgeOrphanUploads(true)
        viewModel.requestStorageCleanup()
        assertTrue(viewModel.uiState.value.isStorageCleanupConfirmOpen)

        viewModel.events.test {
            viewModel.confirmStorageCleanup()
            assertEquals(SettingsUiEvent.StorageCleaned(150_000L, 5L), awaitItem())
        }
        assertFalse(viewModel.uiState.value.isStorageCleanupConfirmOpen)
        assertEquals(0L, viewModel.uiState.value.storageStats?.expiredOrRevokedSharesCount)
        assertEquals(0L, viewModel.uiState.value.storageStats?.orphanUploadsCount)
    }

    @Test
    fun `api token create shows one-time secret copies dismisses updates SSOT and revokes`() = runTest {
        assertTrue(apiTokenRepo.getTokensCalls >= 1)

        viewModel.openCreateApiToken()
        assertTrue(viewModel.uiState.value.isCreateApiTokenOpen)

        viewModel.events.test {
            viewModel.submitCreateApiToken(
                name = "Laptop CLI",
                scopes = listOf(
                    fr.passerelle.client.core.domain.model.ApiTokenScope.FILES_READ,
                    fr.passerelle.client.core.domain.model.ApiTokenScope.SHARES_WRITE,
                ),
                expiresInSeconds = 2_592_000L,
            )
            assertEquals(SettingsUiEvent.ApiTokenCreated, awaitItem())

            val stateAfterCreate = viewModel.uiState.value
            assertFalse(stateAfterCreate.isCreateApiTokenOpen)
            assertEquals(2_592_000L, apiTokenRepo.lastCreatedExpiresInSeconds)
            assertEquals("pat_deadbeef_secret_value", stateAfterCreate.createdApiToken?.secret)
            assertEquals(1, stateAfterCreate.apiTokens.size)
            assertEquals("Laptop CLI", stateAfterCreate.apiTokens.single().name)

            viewModel.copyApiTokenSecret("pat_deadbeef_secret_value")
            assertEquals("pat_deadbeef_secret_value", platformActions.lastCopiedText)
            assertEquals(SettingsUiEvent.ApiTokenSecretCopied, awaitItem())

            viewModel.dismissCreatedApiToken()
            assertNull(viewModel.uiState.value.createdApiToken)

            val token = viewModel.uiState.value.apiTokens.single()
            viewModel.requestDeleteApiToken(token)
            assertEquals(token.id, viewModel.uiState.value.pendingDeleteApiToken?.id)

            viewModel.confirmDeleteApiToken()
            assertEquals(SettingsUiEvent.ApiTokenRevoked, awaitItem())
            assertNull(viewModel.uiState.value.pendingDeleteApiToken)
            assertTrue(viewModel.uiState.value.apiTokens.isEmpty())
            assertTrue(viewModel.uiState.value.deletingApiTokenIds.isEmpty())
        }
    }

    @Test
    fun `api token create rejects invalid input and emits error event`() = runTest {
        viewModel.openCreateApiToken()
        viewModel.events.test {
            viewModel.submitCreateApiToken(
                name = "   ",
                scopes = listOf(fr.passerelle.client.core.domain.model.ApiTokenScope.FILES_READ),
                expiresInSeconds = null,
            )
            val event = awaitItem()
            assertTrue(event is SettingsUiEvent.Error)
            assertEquals(ErrorMessageKey.REQUIRED_FIELDS, event.error.key)
        }
        assertTrue(viewModel.uiState.value.isCreateApiTokenOpen)
        assertNull(viewModel.uiState.value.createdApiToken)
        assertTrue(viewModel.uiState.value.apiTokens.isEmpty())
    }

    @Test
    fun `pull-to-refresh indicator only appears on manual pull-to-refresh`() = runTest {
        val testDispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        val slowRootRepo = FakeRootFolderRepositoryForSettingsVm().apply { loadDelayMs = 200L }
        val slowAuthRepo = FakeAuthRepositoryForSettingsVm().apply { loadDelayMs = 200L }
        val vm = SettingsViewModel(
            observeRootFoldersUseCase = ObserveRootFoldersUseCase(slowRootRepo),
            getRootFoldersUseCase = GetRootFoldersUseCase(slowRootRepo),
            addRootFolderUseCase = AddRootFolderUseCase(slowRootRepo),
            updateRootFolderUseCase = UpdateRootFolderUseCase(slowRootRepo),
            deleteRootFolderUseCase = DeleteRootFolderUseCase(slowRootRepo),
            logoutUseCase = LogoutUseCase(slowAuthRepo),
            observeCurrentUserUseCase = fr.passerelle.client.core.domain.usecase.ObserveCurrentUserUseCase(slowAuthRepo),
            refreshCurrentUserUseCase = fr.passerelle.client.core.domain.usecase.RefreshCurrentUserUseCase(slowAuthRepo),
            changePasswordUseCase = fr.passerelle.client.core.domain.usecase.ChangePasswordUseCase(slowAuthRepo),
            getSessionsUseCase = fr.passerelle.client.core.domain.usecase.GetSessionsUseCase(slowAuthRepo),
            revokeSessionUseCase = fr.passerelle.client.core.domain.usecase.RevokeSessionUseCase(slowAuthRepo),
            revokeOtherSessionsUseCase = fr.passerelle.client.core.domain.usecase.RevokeOtherSessionsUseCase(slowAuthRepo),
            observeUsersUseCase = fr.passerelle.client.core.domain.usecase.ObserveUsersUseCase(userRepo),
            getUsersUseCase = fr.passerelle.client.core.domain.usecase.GetUsersUseCase(userRepo),
            createUserUseCase = fr.passerelle.client.core.domain.usecase.CreateUserUseCase(userRepo),
            updateUserUseCase = fr.passerelle.client.core.domain.usecase.UpdateUserUseCase(userRepo),
            resetUserPasswordUseCase = fr.passerelle.client.core.domain.usecase.ResetUserPasswordUseCase(userRepo),
            deleteUserUseCase = fr.passerelle.client.core.domain.usecase.DeleteUserUseCase(userRepo),
            observeInvitesUseCase = fr.passerelle.client.core.domain.usecase.ObserveInvitesUseCase(userRepo),
            getInvitesUseCase = fr.passerelle.client.core.domain.usecase.GetInvitesUseCase(userRepo),
            createInviteUseCase = fr.passerelle.client.core.domain.usecase.CreateInviteUseCase(userRepo),
            deleteInviteUseCase = fr.passerelle.client.core.domain.usecase.DeleteInviteUseCase(userRepo),
            observeTwoFactorStatusUseCase = ObserveTwoFactorStatusUseCase(twoFactorRepo),
            getTwoFactorStatusUseCase = GetTwoFactorStatusUseCase(twoFactorRepo),
            observeSecurityPolicyUseCase = ObserveSecurityPolicyUseCase(twoFactorRepo),
            getSecurityPolicyUseCase = GetSecurityPolicyUseCase(twoFactorRepo),
            updateSecurityPolicyUseCase = UpdateSecurityPolicyUseCase(twoFactorRepo),
            setupTotpUseCase = SetupTotpUseCase(twoFactorRepo),
            confirmTotpUseCase = ConfirmTotpUseCase(twoFactorRepo),
            disableTotpUseCase = DisableTotpUseCase(twoFactorRepo),
            regenerateRecoveryCodesUseCase = RegenerateRecoveryCodesUseCase(twoFactorRepo),
            startWebAuthnRegistrationUseCase = StartWebAuthnRegistrationUseCase(twoFactorRepo),
            finishWebAuthnRegistrationUseCase = FinishWebAuthnRegistrationUseCase(twoFactorRepo),
            deleteSecurityKeyUseCase = DeleteSecurityKeyUseCase(twoFactorRepo),
            resetUserTwoFactorUseCase = ResetUserTwoFactorUseCase(userRepo),
            getAuditEventsUseCase = fr.passerelle.client.core.domain.usecase.GetAuditEventsUseCase(adminOpsRepo),
            observeWebhooksUseCase = fr.passerelle.client.core.domain.usecase.ObserveWebhooksUseCase(adminOpsRepo),
            refreshWebhooksUseCase = fr.passerelle.client.core.domain.usecase.RefreshWebhooksUseCase(adminOpsRepo),
            createWebhookUseCase = fr.passerelle.client.core.domain.usecase.CreateWebhookUseCase(adminOpsRepo),
            updateWebhookUseCase = fr.passerelle.client.core.domain.usecase.UpdateWebhookUseCase(adminOpsRepo),
            deleteWebhookUseCase = fr.passerelle.client.core.domain.usecase.DeleteWebhookUseCase(adminOpsRepo),
            testWebhookUseCase = fr.passerelle.client.core.domain.usecase.TestWebhookUseCase(adminOpsRepo),
            getStorageStatsUseCase = fr.passerelle.client.core.domain.usecase.GetStorageStatsUseCase(adminOpsRepo),
            runStorageCleanupUseCase = fr.passerelle.client.core.domain.usecase.RunStorageCleanupUseCase(adminOpsRepo),
            observeApiTokensUseCase = fr.passerelle.client.core.domain.usecase.ObserveApiTokensUseCase(apiTokenRepo),
            refreshApiTokensUseCase = fr.passerelle.client.core.domain.usecase.RefreshApiTokensUseCase(apiTokenRepo),
            createApiTokenUseCase = fr.passerelle.client.core.domain.usecase.CreateApiTokenUseCase(apiTokenRepo),
            deleteApiTokenUseCase = fr.passerelle.client.core.domain.usecase.DeleteApiTokenUseCase(apiTokenRepo),
            securityKeyProvider = securityKeyProvider,
            themePreferenceStore = themePreferenceStore,
            platformActions = platformActions,
        )

        // Initial load never shows pull-to-refresh
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoadingSessions)
        assertTrue(vm.uiState.value.isLoadingRoots)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)

        testScheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingSessions)
        assertFalse(vm.uiState.value.isLoadingRoots)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)

        // Programmatic refreshAll() (e.g., repeatOnLifecycle STARTED) never shows pull-to-refresh
        vm.refreshAll()
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoadingSessions)
        assertTrue(vm.uiState.value.isLoadingRoots)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        testScheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.isPullToRefreshVisible)

        // Individual refreshRoots() never shows pull-to-refresh
        vm.refreshRoots()
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoadingRoots)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        testScheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.isPullToRefreshVisible)

        // Manual pull-to-refresh shows indicator until all refresh jobs complete
        vm.refreshAll(fromPullToRefresh = true)
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isPullToRefreshVisible)
        testScheduler.advanceTimeBy(100L)
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isPullToRefreshVisible)
        testScheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingSessions)
        assertFalse(vm.uiState.value.isLoadingRoots)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
    }
}

