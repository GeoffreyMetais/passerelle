package fr.passerelle.client.core.data.demo

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.ApiTokenInfo
import fr.passerelle.client.core.domain.model.ApiTokenScope
import fr.passerelle.client.core.domain.model.AuditPage
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.AuthStatus
import fr.passerelle.client.core.domain.model.CreateCollectionShareParams
import fr.passerelle.client.core.domain.model.CreateFileRequestParams
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.CreateWebhookParams
import fr.passerelle.client.core.domain.model.CreatedApiToken
import fr.passerelle.client.core.domain.model.CreatedInvite
import fr.passerelle.client.core.domain.model.CurrentUser
import fr.passerelle.client.core.domain.model.DirectoryContent
import fr.passerelle.client.core.domain.model.EncryptionMode
import fr.passerelle.client.core.domain.model.FileCategory
import fr.passerelle.client.core.domain.model.FileDeletePreview
import fr.passerelle.client.core.domain.model.FileDeleteResult
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.FileMoveResult
import fr.passerelle.client.core.domain.model.FileRenameResult
import fr.passerelle.client.core.domain.model.FileRequest
import fr.passerelle.client.core.domain.model.FileTextContent
import fr.passerelle.client.core.domain.model.InvitePreview
import fr.passerelle.client.core.domain.model.LoginResult
import fr.passerelle.client.core.domain.model.OnboardingTwoFactorResult
import fr.passerelle.client.core.domain.model.RegisterSecurityKeyResult
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.model.SearchResult
import fr.passerelle.client.core.domain.model.SecurityPolicy
import fr.passerelle.client.core.domain.model.Share
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.domain.model.StorageCleanupRequest
import fr.passerelle.client.core.domain.model.StorageCleanupResult
import fr.passerelle.client.core.domain.model.StorageStats
import fr.passerelle.client.core.domain.model.TotpSetupData
import fr.passerelle.client.core.domain.model.TwoFactorMethod
import fr.passerelle.client.core.domain.model.TwoFactorStatus
import fr.passerelle.client.core.domain.model.UpdateFileRequestParams
import fr.passerelle.client.core.domain.model.UpdateShareParams
import fr.passerelle.client.core.domain.model.UpdateWebhookParams
import fr.passerelle.client.core.domain.model.UploadFilePayload
import fr.passerelle.client.core.domain.model.UploadProgress
import fr.passerelle.client.core.domain.model.UserAccount
import fr.passerelle.client.core.domain.model.UserInvite
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.core.domain.model.UserRootPermission
import fr.passerelle.client.core.domain.model.UserSessionInfo
import fr.passerelle.client.core.domain.model.WebAuthnAssertionChallenge
import fr.passerelle.client.core.domain.model.WebAuthnCreationChallenge
import fr.passerelle.client.core.domain.model.Webhook
import fr.passerelle.client.core.domain.model.WebhookTestResult
import fr.passerelle.client.core.domain.repository.AdminOpsRepository
import fr.passerelle.client.core.domain.repository.ApiTokenRepository
import fr.passerelle.client.core.domain.repository.AuthRepository
import fr.passerelle.client.core.domain.repository.FileRepository
import fr.passerelle.client.core.domain.repository.FileRequestRepository
import fr.passerelle.client.core.domain.repository.RootFolderRepository
import fr.passerelle.client.core.domain.repository.ShareRepository
import fr.passerelle.client.core.domain.repository.TwoFactorRepository
import fr.passerelle.client.core.domain.repository.UserManagementRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Instant

internal class DemoAuthRepository(
    private val store: DemoDataStore,
) : AuthRepository {

    override fun observeIsAuthenticated(): StateFlow<Boolean> = store.isAuthenticated

    override fun observeCurrentUser(): StateFlow<CurrentUser?> = store.currentUser

    override suspend fun getAuthStatus(serverUrl: String): Resource<AuthStatus> =
        Resource.Success(AuthStatus(needsSetup = false))

    override suspend fun setupFirstAdmin(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<AuthSession> = store.login(username, deviceName)

    override suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<LoginResult> = when (val res = store.login(username, deviceName)) {
        is Resource.Success -> Resource.Success(LoginResult.Authenticated(res.data))
        is Resource.Error -> res
    }

    override suspend fun logout(): Resource<Unit> = store.logout()

    override suspend fun refreshCurrentUser(): Resource<CurrentUser> = store.refreshCurrentUser()

    override suspend fun changePassword(currentPassword: String, newPassword: String): Resource<Unit> =
        Resource.Success(Unit)

    override suspend fun getSessions(): Resource<List<UserSessionInfo>> = store.getSessions()

    override suspend fun revokeSession(sessionId: String): Resource<Unit> = store.revokeSession(sessionId)

    override suspend fun revokeOtherSessions(): Resource<Unit> = store.revokeOtherSessions()

    override suspend fun previewInvite(serverUrl: String, token: String): Resource<InvitePreview> =
        Resource.Error(AppError.NotFound)

    override suspend fun acceptInvite(
        serverUrl: String,
        token: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<LoginResult> = login(serverUrl, username, password, deviceName)
}

internal class DemoFileRepository(
    private val store: DemoDataStore,
) : FileRepository {

    override fun getCachedRootDirectory(): DirectoryContent? =
        (store.browse("", SortOption.NAME, SortDirection.ASC, false) as? Resource.Success)?.data

    override fun getCachedDirectory(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Boolean,
    ): DirectoryContent? =
        (store.browse(path, sortBy, sortOrder, showHidden) as? Resource.Success)?.data

    override suspend fun browse(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Boolean,
    ): Resource<DirectoryContent> = store.browse(path, sortBy, sortOrder, showHidden)

    override suspend fun search(
        query: String,
        path: String,
        showHidden: Boolean,
        category: FileCategory?,
        sortBy: SortOption,
        sortOrder: SortDirection,
        limit: Int?,
        refresh: Boolean,
    ): Resource<SearchResult> = store.search(query, path, showHidden, category, sortBy, sortOrder, limit)

    override suspend fun getThumbnail(path: String): Resource<ByteArray> = store.getFileBytes(path)

    override suspend fun getFileBytes(path: String): Resource<ByteArray> = store.getFileBytes(path)

    override suspend fun getDirectDownloadUrl(path: String, inline: Boolean): Resource<String> =
        store.getDirectDownloadUrl(path)

    override suspend fun renameFile(
        path: String,
        newName: String,
        overwrite: Boolean,
    ): Resource<FileRenameResult> = store.renameFile(path, newName, overwrite)

    override suspend fun previewDelete(paths: List<String>): Resource<FileDeletePreview> =
        store.previewDelete(paths)

    override suspend fun deleteFiles(paths: List<String>): Resource<FileDeleteResult> =
        store.deleteFiles(paths)

    override suspend fun copyFiles(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean,
    ): Resource<List<FileItem>> = store.copyFiles(paths, destinationDir, overwrite)

    override suspend fun moveFiles(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean,
    ): Resource<FileMoveResult> = store.moveFiles(paths, destinationDir, overwrite)

    override suspend fun createDirectory(parentPath: String, name: String): Resource<FileItem> =
        store.createDirectory(parentPath, name)

    override suspend fun uploadFiles(
        destinationDir: String,
        files: List<UploadFilePayload>,
        overwrite: Boolean,
        onProgress: (UploadProgress) -> Unit,
    ): Resource<List<FileItem>> = store.uploadFiles(destinationDir, files, overwrite, onProgress)

    override suspend fun readTextFile(path: String): Resource<FileTextContent> = store.readTextFile(path)

    override suspend fun writeTextFile(
        path: String,
        content: String,
        expectedModifiedAt: Instant?,
    ): Resource<FileItem> = store.writeTextFile(path, content)
}

internal class DemoShareRepository(
    private val store: DemoDataStore,
) : ShareRepository {

    override fun observeShares(): Flow<List<ShareLink>> = store.shares

    override suspend fun createShare(params: CreateShareParams): Resource<ShareLink> =
        store.createShare(params)

    override suspend fun createCollectionShare(params: CreateCollectionShareParams): Resource<ShareLink> =
        store.createCollectionShare(params)

    override suspend fun createTextShare(
        content: String,
        title: String?,
        isMarkdown: Boolean,
        isEncrypted: Boolean,
        encryptionMode: EncryptionMode?,
        encryptionIv: String?,
        encryptionSalt: String?,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Long?,
        maxDownloads: Long?,
    ): Resource<Share> = store.createTextShare(
        content = content,
        title = title,
        isMarkdown = isMarkdown,
        isEncrypted = isEncrypted,
        encryptionMode = encryptionMode,
        encryptionIv = encryptionIv,
        encryptionSalt = encryptionSalt,
        customSlug = customSlug,
        password = password,
        expiresInSeconds = expiresInSeconds,
        maxDownloads = maxDownloads,
    )

    override suspend fun uploadAndShareFile(
        fileName: String,
        mimeType: String?,
        fileBytes: ByteArray,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Long?,
        maxDownloads: Long?,
    ): Resource<Share> = store.uploadAndShareFile(
        fileName = fileName,
        mimeType = mimeType,
        fileBytes = fileBytes,
        customSlug = customSlug,
        password = password,
        expiresInSeconds = expiresInSeconds,
        maxDownloads = maxDownloads,
    )

    override suspend fun getShares(path: String?, activeOnly: Boolean): Resource<List<ShareLink>> =
        store.getShares(path, activeOnly)

    override suspend fun updateShare(params: UpdateShareParams): Resource<ShareLink> =
        store.updateShare(params)

    override suspend fun deleteShare(id: String): Resource<Unit> = store.deleteShare(id)

    override suspend fun getShareQrSvg(id: String): Resource<String> = store.getShareQrSvg(id)
}

internal class DemoRootFolderRepository(
    private val store: DemoDataStore,
) : RootFolderRepository {

    override fun observeRoots(): StateFlow<List<RootFolder>> = store.roots

    override suspend fun getRoots(): Resource<List<RootFolder>> = Resource.Success(store.roots.value)

    override suspend fun addRoot(name: String?, path: String, isReadOnly: Boolean): Resource<RootFolder> =
        store.addRoot(name, path, isReadOnly)

    override suspend fun updateRootReadOnly(id: String, isReadOnly: Boolean): Resource<RootFolder> =
        store.updateRootReadOnly(id, isReadOnly)

    override suspend fun deleteRoot(id: String): Resource<Unit> = store.deleteRoot(id)
}

internal class DemoFileRequestRepository(
    private val store: DemoDataStore,
) : FileRequestRepository {

    override fun observeFileRequests(): StateFlow<List<FileRequest>> = store.fileRequests

    override suspend fun getFileRequests(): Resource<List<FileRequest>> =
        Resource.Success(store.fileRequests.value)

    override suspend fun createFileRequest(params: CreateFileRequestParams): Resource<FileRequest> =
        store.createFileRequest(params)

    override suspend fun updateFileRequest(params: UpdateFileRequestParams): Resource<FileRequest> =
        store.updateFileRequest(params)

    override suspend fun deleteFileRequest(id: String): Resource<Unit> = store.deleteFileRequest(id)

    override suspend fun getFileRequestQrSvg(id: String): Resource<String> =
        store.getFileRequestQrSvg(id)
}

internal class DemoUserManagementRepository(
    private val store: DemoDataStore,
) : UserManagementRepository {

    override fun observeUsers(): StateFlow<List<UserAccount>> = store.users

    override fun observeInvites(): StateFlow<List<UserInvite>> = store.invites

    override suspend fun getUsers(): Resource<List<UserAccount>> = Resource.Success(store.users.value)

    override suspend fun createUser(
        username: String,
        password: String,
        role: UserRole,
        rootPermissions: List<UserRootPermission>,
        requireTwoFactor: Boolean,
    ): Resource<UserAccount> = store.createUser(username, role, rootPermissions, requireTwoFactor)

    override suspend fun updateUser(
        id: String,
        role: UserRole?,
        isActive: Boolean?,
        rootPermissions: List<UserRootPermission>?,
        requireTwoFactor: Boolean?,
    ): Resource<UserAccount> = store.updateUser(id, role, isActive, rootPermissions, requireTwoFactor)

    override suspend fun resetUserPassword(id: String, newPassword: String): Resource<Unit> =
        Resource.Success(Unit)

    override suspend fun resetUserTwoFactor(id: String): Resource<Unit> = Resource.Success(Unit)

    override suspend fun deleteUser(id: String): Resource<Unit> = store.deleteUser(id)

    override suspend fun getInvites(): Resource<List<UserInvite>> = Resource.Success(store.invites.value)

    override suspend fun createInvite(
        role: UserRole,
        rootPermissions: List<UserRootPermission>,
        expiresInSeconds: Long?,
    ): Resource<CreatedInvite> = store.createInvite(role, rootPermissions, expiresInSeconds)

    override suspend fun deleteInvite(id: String): Resource<Unit> = store.deleteInvite(id)
}

internal class DemoTwoFactorRepository(
    private val store: DemoDataStore,
) : TwoFactorRepository {

    override fun observeTwoFactorStatus(): StateFlow<TwoFactorStatus?> = store.twoFactorStatus

    override fun observeSecurityPolicy(): StateFlow<SecurityPolicy?> = store.securityPolicy

    override suspend fun verifyLoginCode(
        serverUrl: String,
        challengeToken: String,
        method: TwoFactorMethod,
        code: String,
    ): Resource<AuthSession> = store.login("demo", "PWA Web (Demo)")

    override suspend fun startLoginWebAuthn(
        serverUrl: String,
        challengeToken: String,
    ): Resource<WebAuthnAssertionChallenge> = Resource.Error(AppError.SecurityKeyUnsupported)

    override suspend fun finishLoginWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        credentialId: String,
        clientDataJson: String,
        authenticatorData: String,
        signature: String,
    ): Resource<AuthSession> = store.login("demo", "PWA Web (Demo)")

    override suspend fun onboardingSetupTotp(
        serverUrl: String,
        challengeToken: String,
    ): Resource<TotpSetupData> = store.setupTotp()

    override suspend fun onboardingConfirmTotp(
        serverUrl: String,
        challengeToken: String,
        code: String,
    ): Resource<OnboardingTwoFactorResult> {
        val codes = (store.confirmTotp() as Resource.Success).data
        val session = (store.login("demo", "PWA Web (Demo)") as Resource.Success).data
        return Resource.Success(OnboardingTwoFactorResult(session = session, recoveryCodes = codes))
    }

    override suspend fun onboardingStartWebAuthn(
        serverUrl: String,
        challengeToken: String,
    ): Resource<WebAuthnCreationChallenge> = Resource.Error(AppError.SecurityKeyUnsupported)

    override suspend fun onboardingFinishWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: List<String>,
    ): Resource<OnboardingTwoFactorResult> = Resource.Error(AppError.SecurityKeyUnsupported)

    override suspend fun completeOnboardingSession(session: AuthSession) = Unit

    override suspend fun getTwoFactorStatus(): Resource<TwoFactorStatus> =
        Resource.Success(store.twoFactorStatus.value ?: TwoFactorStatus(false, false, 0, false, false, emptyList()))

    override suspend fun setupTotp(): Resource<TotpSetupData> = store.setupTotp()

    override suspend fun confirmTotp(code: String): Resource<List<String>> = store.confirmTotp()

    override suspend fun disableTotp(currentPassword: String): Resource<Unit> = store.disableTotp()

    override suspend fun regenerateRecoveryCodes(currentPassword: String): Resource<List<String>> =
        store.regenerateRecoveryCodes()

    override suspend fun startWebAuthnRegistration(): Resource<WebAuthnCreationChallenge> =
        Resource.Error(AppError.SecurityKeyUnsupported)

    override suspend fun finishWebAuthnRegistration(
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: List<String>,
    ): Resource<RegisterSecurityKeyResult> = Resource.Error(AppError.SecurityKeyUnsupported)

    override suspend fun deleteSecurityKey(id: String): Resource<Unit> = Resource.Success(Unit)

    override suspend fun getSecurityPolicy(): Resource<SecurityPolicy> =
        Resource.Success(store.securityPolicy.value ?: SecurityPolicy(false))

    override suspend fun updateSecurityPolicy(requireTwoFactorGlobal: Boolean): Resource<SecurityPolicy> =
        store.updateSecurityPolicy(requireTwoFactorGlobal)
}

internal class DemoAdminOpsRepository(
    private val store: DemoDataStore,
) : AdminOpsRepository {

    override suspend fun getAuditEvents(
        eventType: String?,
        actor: String?,
        limit: Int,
        cursor: String?,
    ): Resource<AuditPage> = store.getAuditEvents(eventType, actor, limit)

    override fun observeWebhooks(): StateFlow<List<Webhook>> = store.webhooks

    override suspend fun getWebhooks(): Resource<List<Webhook>> = Resource.Success(store.webhooks.value)

    override suspend fun createWebhook(params: CreateWebhookParams): Resource<Webhook> =
        store.createWebhook(params)

    override suspend fun updateWebhook(params: UpdateWebhookParams): Resource<Webhook> =
        store.updateWebhook(params)

    override suspend fun deleteWebhook(id: String): Resource<Unit> = store.deleteWebhook(id)

    override suspend fun testWebhook(id: String): Resource<WebhookTestResult> = store.testWebhook(id)

    override suspend fun getStorageStats(): Resource<StorageStats> = store.getStorageStats()

    override suspend fun runStorageCleanup(request: StorageCleanupRequest): Resource<StorageCleanupResult> =
        store.runStorageCleanup(request)
}

internal class DemoApiTokenRepository(
    private val store: DemoDataStore,
) : ApiTokenRepository {

    override fun observeTokens(): StateFlow<List<ApiTokenInfo>> = store.apiTokens

    override suspend fun getTokens(): Resource<List<ApiTokenInfo>> = Resource.Success(store.apiTokens.value)

    override suspend fun createToken(
        name: String,
        scopes: List<ApiTokenScope>,
        expiresInSeconds: Long?,
    ): Resource<CreatedApiToken> = store.createApiToken(name, scopes, expiresInSeconds)

    override suspend fun deleteToken(id: String): Resource<Unit> = store.deleteApiToken(id)
}
