package fr.passerelle.client.core.domain.repository

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.DirectoryContent
import fr.passerelle.client.core.domain.model.FileDeletePreview
import fr.passerelle.client.core.domain.model.FileDeleteResult
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.FileMoveResult
import fr.passerelle.client.core.domain.model.EncryptionMode
import fr.passerelle.client.core.domain.model.FileRenameResult
import fr.passerelle.client.core.domain.model.Share
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.domain.model.UpdateShareParams
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    fun observeIsAuthenticated(): StateFlow<Boolean>
    fun observeCurrentUser(): StateFlow<fr.passerelle.client.core.domain.model.CurrentUser?> =
        kotlinx.coroutines.flow.MutableStateFlow(null)

    suspend fun getAuthStatus(serverUrl: String): Resource<fr.passerelle.client.core.domain.model.AuthStatus> =
        Resource.Success(fr.passerelle.client.core.domain.model.AuthStatus(needsSetup = false))

    suspend fun setupFirstAdmin(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<AuthSession> = Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
        totpCode: String? = null,
        recoveryCode: String? = null,
    ): Resource<AuthSession>

    suspend fun logout(): Resource<Unit>

    suspend fun refreshCurrentUser(): Resource<fr.passerelle.client.core.domain.model.CurrentUser> =
        Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun changePassword(
        currentPassword: String,
        newPassword: String,
    ): Resource<Unit> = Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun getSessions(): Resource<List<fr.passerelle.client.core.domain.model.UserSessionInfo>> =
        Resource.Success(emptyList())

    suspend fun revokeSession(sessionId: String): Resource<Unit> =
        Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun revokeOtherSessions(): Resource<Unit> =
        Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun previewInvite(
        serverUrl: String,
        token: String,
    ): Resource<fr.passerelle.client.core.domain.model.InvitePreview> =
        Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun acceptInvite(
        serverUrl: String,
        token: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<AuthSession> = Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun getTotpStatus(): Resource<fr.passerelle.client.core.domain.model.TotpStatus> =
        Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun startTotpSetup(): Resource<fr.passerelle.client.core.domain.model.TotpSetup> =
        Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun confirmTotpSetup(code: String): Resource<List<String>> =
        Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun disableTotp(
        password: String,
        totpCode: String? = null,
        recoveryCode: String? = null,
    ): Resource<Unit> = Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun regenerateRecoveryCodes(
        password: String,
        totpCode: String? = null,
        recoveryCode: String? = null,
    ): Resource<List<String>> = Resource.Error(AppError.UnexpectedError("Not implemented"))
}

interface UserManagementRepository {
    fun observeUsers(): StateFlow<List<fr.passerelle.client.core.domain.model.UserAccount>>
    fun observeInvites(): StateFlow<List<fr.passerelle.client.core.domain.model.UserInvite>>

    suspend fun getUsers(): Resource<List<fr.passerelle.client.core.domain.model.UserAccount>>
    suspend fun createUser(
        username: String,
        password: String,
        role: fr.passerelle.client.core.domain.model.UserRole,
        rootPermissions: List<fr.passerelle.client.core.domain.model.UserRootPermission>,
    ): Resource<fr.passerelle.client.core.domain.model.UserAccount>

    suspend fun updateUser(
        id: String,
        role: fr.passerelle.client.core.domain.model.UserRole? = null,
        isActive: Boolean? = null,
        rootPermissions: List<fr.passerelle.client.core.domain.model.UserRootPermission>? = null,
    ): Resource<fr.passerelle.client.core.domain.model.UserAccount>

    suspend fun resetUserPassword(id: String, newPassword: String): Resource<Unit>
    suspend fun deleteUser(id: String): Resource<Unit>

    suspend fun getInvites(): Resource<List<fr.passerelle.client.core.domain.model.UserInvite>>
    suspend fun createInvite(
        role: fr.passerelle.client.core.domain.model.UserRole,
        rootPermissions: List<fr.passerelle.client.core.domain.model.UserRootPermission>,
        expiresInSeconds: Long? = null,
    ): Resource<fr.passerelle.client.core.domain.model.CreatedInvite>

    suspend fun deleteInvite(id: String): Resource<Unit>
}

interface FileRepository {
    fun getCachedRootDirectory(): DirectoryContent? = null

    fun getCachedDirectory(
        path: String = "",
        sortBy: SortOption = SortOption.NAME,
        sortOrder: SortDirection = SortDirection.ASC,
        showHidden: Boolean = false,
    ): DirectoryContent? = if (
        path.isEmpty() &&
        sortBy == SortOption.NAME &&
        sortOrder == SortDirection.ASC &&
        !showHidden
    ) {
        getCachedRootDirectory()
    } else {
        null
    }

    suspend fun browse(
        path: String = "",
        sortBy: SortOption = SortOption.NAME,
        sortOrder: SortDirection = SortDirection.ASC,
        showHidden: Boolean = false,
    ): Resource<DirectoryContent>

    suspend fun search(
        query: String,
        path: String = "",
        showHidden: Boolean = false,
        category: fr.passerelle.client.core.domain.model.FileCategory? = null,
        sortBy: SortOption = SortOption.NAME,
        sortOrder: SortDirection = SortDirection.ASC,
        limit: Int? = null,
        refresh: Boolean = false,
    ): Resource<fr.passerelle.client.core.domain.model.SearchResult>

    suspend fun getThumbnail(path: String): Resource<ByteArray>

    suspend fun getDirectDownloadUrl(path: String, inline: Boolean = false): Resource<String>

    suspend fun renameFile(
        path: String,
        newName: String,
        overwrite: Boolean = false,
    ): Resource<FileRenameResult> = Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun previewDelete(paths: List<String>): Resource<FileDeletePreview> =
        Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun deleteFiles(paths: List<String>): Resource<FileDeleteResult> =
        Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun copyFiles(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean = false,
    ): Resource<List<FileItem>> = Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun moveFiles(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean = false,
    ): Resource<FileMoveResult> = Resource.Error(AppError.UnexpectedError("Not implemented"))
}

interface ShareRepository {
    fun observeShares(): Flow<List<ShareLink>>

    suspend fun createShare(params: CreateShareParams): Resource<ShareLink>

    suspend fun createTextShare(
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
    ): Resource<Share>

    suspend fun uploadAndShareFile(
        fileName: String,
        mimeType: String?,
        fileBytes: ByteArray,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Long?,
        maxDownloads: Long?,
    ): Resource<Share>

    suspend fun getShares(
        path: String? = null,
        activeOnly: Boolean = false,
    ): Resource<List<ShareLink>>

    suspend fun updateShare(params: UpdateShareParams): Resource<ShareLink>

    suspend fun deleteShare(id: String): Resource<Unit>

    suspend fun getShareQrSvg(id: String): Resource<String>
}

interface RootFolderRepository {
    fun observeRoots(): StateFlow<List<fr.passerelle.client.core.domain.model.RootFolder>>

    suspend fun getRoots(): Resource<List<fr.passerelle.client.core.domain.model.RootFolder>>

    suspend fun addRoot(
        name: String? = null,
        path: String,
        isReadOnly: Boolean = false,
    ): Resource<fr.passerelle.client.core.domain.model.RootFolder>

    suspend fun updateRootReadOnly(
        id: String,
        isReadOnly: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.RootFolder> =
        Resource.Error(AppError.UnexpectedError("Not implemented"))

    suspend fun deleteRoot(id: String): Resource<Unit>
}

