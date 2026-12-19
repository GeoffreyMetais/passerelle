package fr.passerelle.client.core.domain.fake

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.Breadcrumb
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.DirectoryContent
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.EncryptionMode
import fr.passerelle.client.core.domain.model.LoginResult
import fr.passerelle.client.core.domain.model.OnboardingTwoFactorResult
import fr.passerelle.client.core.domain.model.RegisterSecurityKeyResult
import fr.passerelle.client.core.domain.model.SecurityKeyInfo
import fr.passerelle.client.core.domain.model.SecurityPolicy
import fr.passerelle.client.core.domain.model.Share
import fr.passerelle.client.core.domain.model.ShareKind
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.domain.model.TotpSetupData
import fr.passerelle.client.core.domain.model.TwoFactorMethod
import fr.passerelle.client.core.domain.model.TwoFactorStatus
import fr.passerelle.client.core.domain.model.UpdateShareParams
import fr.passerelle.client.core.domain.model.UserAccount
import fr.passerelle.client.core.domain.model.UserInvite
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.core.domain.model.UserRootPermission
import fr.passerelle.client.core.domain.model.WebAuthnAssertionChallenge
import fr.passerelle.client.core.domain.model.WebAuthnCreationChallenge
import fr.passerelle.client.core.domain.repository.AuthRepository
import fr.passerelle.client.core.domain.repository.FileRepository
import fr.passerelle.client.core.domain.repository.ShareRepository
import fr.passerelle.client.core.domain.repository.TwoFactorRepository
import fr.passerelle.client.core.domain.repository.UserManagementRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Instant

class FakeAuthRepository : AuthRepository {
    private val authState = MutableStateFlow(false)
    private val defaultSession = AuthSession(
        accessToken = "access-token",
        refreshToken = "refresh-token",
        expiresInSeconds = 900L,
        publicBaseUrl = "https://s.domaine.fr",
    )
    var nextSetupResult: Resource<AuthSession> = Resource.Success(defaultSession)
    var nextLoginResult: Resource<LoginResult> = Resource.Success(
        LoginResult.Authenticated(defaultSession)
    )
    var nextLogoutResult: Resource<Unit> = Resource.Success(Unit)
    var lastLoginCall: LoginCall? = null
    var logoutCalled = false

    data class LoginCall(
        val serverUrl: String,
        val username: String,
        val password: String,
        val deviceName: String,
    )

    fun setAuthenticated(authenticated: Boolean) {
        authState.value = authenticated
    }

    override fun observeIsAuthenticated(): StateFlow<Boolean> = authState

    override suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<LoginResult> {
        lastLoginCall = LoginCall(serverUrl, username, password, deviceName)
        if (nextLoginResult is Resource.Success &&
            (nextLoginResult as Resource.Success<LoginResult>).data is LoginResult.Authenticated
        ) {
            authState.value = true
        }
        return nextLoginResult
    }

    override suspend fun logout(): Resource<Unit> {
        logoutCalled = true
        authState.value = false
        return nextLogoutResult
    }

    override suspend fun setupFirstAdmin(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<AuthSession> {
        lastLoginCall = LoginCall(serverUrl, username, password, deviceName)
        if (nextSetupResult is Resource.Success) {
            authState.value = true
        }
        return nextSetupResult
    }

    override suspend fun acceptInvite(
        serverUrl: String,
        token: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<LoginResult> {
        lastLoginCall = LoginCall(serverUrl, username, password, deviceName)
        if (nextLoginResult is Resource.Success &&
            (nextLoginResult as Resource.Success<LoginResult>).data is LoginResult.Authenticated
        ) {
            authState.value = true
        }
        return nextLoginResult
    }

    override suspend fun changePassword(
        currentPassword: String,
        newPassword: String,
    ): Resource<Unit> = Resource.Success(Unit)

    override suspend fun revokeOtherSessions(): Resource<Unit> = Resource.Success(Unit)
}

class FakeFileRepository : FileRepository {
    var nextBrowseResult: Resource<DirectoryContent> = Resource.Success(
        DirectoryContent(
            currentPath = "",
            parentPath = null,
            breadcrumbs = listOf(Breadcrumb("Racine", "")),
            entries = emptyList(),
        )
    )
    var nextSearchResult: Resource<fr.passerelle.client.core.domain.model.SearchResult> =
        Resource.Success(
            fr.passerelle.client.core.domain.model.SearchResult(
                query = "",
                entries = emptyList(),
                totalCount = 0,
                truncated = false,
            )
        )
    var lastBrowseQuery: BrowseQuery? = null
    var lastSearchQuery: SearchQuery? = null
    var lastRenameCall: RenameCall? = null
    var lastPreviewDeletePaths: List<String>? = null
    var lastDeletePaths: List<String>? = null
    var lastCopyCall: TransferCall? = null
    var lastMoveCall: TransferCall? = null
    var lastCreateDirCall: CreateDirCall? = null
    var lastUploadCall: UploadCall? = null
    var lastReadTextPath: String? = null
    var lastWriteTextCall: WriteTextCall? = null
    var nextCreateDirError: AppError? = null
    var nextUploadError: AppError? = null
    var nextReadTextResult: Resource<fr.passerelle.client.core.domain.model.FileTextContent>? = null
    var nextWriteTextResult: Resource<FileItem>? = null

    data class CreateDirCall(
        val parentPath: String,
        val name: String,
    )

    data class UploadCall(
        val destinationDir: String,
        val files: List<fr.passerelle.client.core.domain.model.UploadFilePayload>,
        val overwrite: Boolean,
    )

    data class WriteTextCall(
        val path: String,
        val content: String,
        val expectedModifiedAt: Instant?,
    )

    data class BrowseQuery(
        val path: String,
        val sortBy: SortOption,
        val sortOrder: SortDirection,
        val showHidden: Boolean,
    )

    data class SearchQuery(
        val query: String,
        val path: String,
        val showHidden: Boolean,
        val category: fr.passerelle.client.core.domain.model.FileCategory?,
        val sortBy: SortOption,
        val sortOrder: SortDirection,
        val limit: Int?,
        val refresh: Boolean,
    )

    data class RenameCall(
        val path: String,
        val newName: String,
        val overwrite: Boolean,
    )

    data class TransferCall(
        val paths: List<String>,
        val destinationDir: String,
        val overwrite: Boolean,
    )

    override suspend fun browse(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Boolean,
    ): Resource<DirectoryContent> {
        lastBrowseQuery = BrowseQuery(path, sortBy, sortOrder, showHidden)
        return nextBrowseResult
    }

    override suspend fun search(
        query: String,
        path: String,
        showHidden: Boolean,
        category: fr.passerelle.client.core.domain.model.FileCategory?,
        sortBy: SortOption,
        sortOrder: SortDirection,
        limit: Int?,
        refresh: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.SearchResult> {
        lastSearchQuery = SearchQuery(query, path, showHidden, category, sortBy, sortOrder, limit, refresh)
        return nextSearchResult
    }

    override suspend fun getThumbnail(path: String): Resource<ByteArray> =
        Resource.Error(AppError.NotFound)

    override suspend fun getDirectDownloadUrl(path: String, inline: Boolean): Resource<String> =
        Resource.Success("http://localhost:8080/api/v1/files/download?path=$path&ticket=fake-ticket")

    override suspend fun renameFile(
        path: String,
        newName: String,
        overwrite: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.FileRenameResult> {
        lastRenameCall = RenameCall(path, newName, overwrite)
        val parent = path.substringBeforeLast('/', missingDelimiterValue = "")
        val newPath = if (parent.isEmpty()) newName else "$parent/$newName"
        return Resource.Success(
            fr.passerelle.client.core.domain.model.FileRenameResult(
                entry = FileItem(
                    name = newName,
                    path = newPath,
                    isDirectory = false,
                    sizeBytes = 123L,
                    modifiedAt = Instant.parse("2026-11-27T09:30:00Z"),
                    mimeType = "image/jpeg",
                    hasThumbnail = false,
                    activeShareCount = 0,
                ),
                updatedShareCount = 0L,
            )
        )
    }

    override suspend fun previewDelete(
        paths: List<String>,
    ): Resource<fr.passerelle.client.core.domain.model.FileDeletePreview> {
        lastPreviewDeletePaths = paths
        return Resource.Success(fr.passerelle.client.core.domain.model.FileDeletePreview(affectedShareCount = 1L))
    }

    override suspend fun deleteFiles(
        paths: List<String>,
    ): Resource<fr.passerelle.client.core.domain.model.FileDeleteResult> {
        lastDeletePaths = paths
        return Resource.Success(
            fr.passerelle.client.core.domain.model.FileDeleteResult(
                deletedCount = paths.size.toLong(),
                revokedShareCount = 1L,
            )
        )
    }

    override suspend fun copyFiles(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean,
    ): Resource<List<FileItem>> {
        lastCopyCall = TransferCall(paths, destinationDir, overwrite)
        return Resource.Success(
            paths.map { src ->
                val name = src.substringAfterLast('/')
                val destPath = if (destinationDir.isEmpty()) name else "$destinationDir/$name"
                FileItem(
                    name = name,
                    path = destPath,
                    isDirectory = false,
                    sizeBytes = 123L,
                    modifiedAt = Instant.parse("2026-11-27T09:30:00Z"),
                    mimeType = null,
                    hasThumbnail = false,
                    activeShareCount = 0,
                )
            }
        )
    }

    override suspend fun moveFiles(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.FileMoveResult> {
        lastMoveCall = TransferCall(paths, destinationDir, overwrite)
        val moved = paths.map { src ->
            val name = src.substringAfterLast('/')
            val destPath = if (destinationDir.isEmpty()) name else "$destinationDir/$name"
            FileItem(
                name = name,
                path = destPath,
                isDirectory = false,
                sizeBytes = 123L,
                modifiedAt = Instant.parse("2026-11-27T09:30:00Z"),
                mimeType = null,
                hasThumbnail = false,
                activeShareCount = 0,
            )
        }
        return Resource.Success(
            fr.passerelle.client.core.domain.model.FileMoveResult(
                entries = moved,
                updatedShareCount = 0L,
            )
        )
    }

    override suspend fun createDirectory(
        parentPath: String,
        name: String,
    ): Resource<FileItem> {
        lastCreateDirCall = CreateDirCall(parentPath, name)
        nextCreateDirError?.let { return Resource.Error(it) }
        val newPath = if (parentPath.isEmpty()) name else "$parentPath/$name"
        return Resource.Success(
            FileItem(
                name = name,
                path = newPath,
                isDirectory = true,
                sizeBytes = null,
                modifiedAt = Instant.parse("2026-11-27T09:30:00Z"),
                mimeType = null,
                hasThumbnail = false,
                activeShareCount = 0,
                isWritable = true,
            )
        )
    }

    override suspend fun uploadFiles(
        destinationDir: String,
        files: List<fr.passerelle.client.core.domain.model.UploadFilePayload>,
        overwrite: Boolean,
        onProgress: (fr.passerelle.client.core.domain.model.UploadProgress) -> Unit,
    ): Resource<List<FileItem>> {
        lastUploadCall = UploadCall(destinationDir, files, overwrite)
        nextUploadError?.let { return Resource.Error(it) }
        val totalBytes = files.sumOf { it.bytes.size.toLong() }
        var sentBytes = 0L
        val entries = files.mapIndexed { index, file ->
            sentBytes += file.bytes.size.toLong()
            onProgress(
                fr.passerelle.client.core.domain.model.UploadProgress(
                    completedFiles = index + 1,
                    totalFiles = files.size,
                    currentFileName = file.name,
                    bytesSent = sentBytes,
                    totalBytes = totalBytes,
                )
            )
            val destPath = if (destinationDir.isEmpty()) file.name else "$destinationDir/${file.name}"
            FileItem(
                name = file.name,
                path = destPath,
                isDirectory = false,
                sizeBytes = file.bytes.size.toLong(),
                modifiedAt = Instant.parse("2026-11-27T09:30:00Z"),
                mimeType = file.mimeType,
                hasThumbnail = false,
                activeShareCount = 0,
                isWritable = true,
            )
        }
        return Resource.Success(entries)
    }

    override suspend fun readTextFile(
        path: String,
    ): Resource<fr.passerelle.client.core.domain.model.FileTextContent> {
        lastReadTextPath = path
        nextReadTextResult?.let { return it }
        return Resource.Success(
            fr.passerelle.client.core.domain.model.FileTextContent(
                path = path,
                name = path.substringAfterLast('/'),
                content = "initial",
                sizeBytes = 7L,
                modifiedAt = Instant.parse("2026-11-27T09:30:00Z"),
                isWritable = true,
            )
        )
    }

    override suspend fun writeTextFile(
        path: String,
        content: String,
        expectedModifiedAt: Instant?,
    ): Resource<FileItem> {
        lastWriteTextCall = WriteTextCall(path, content, expectedModifiedAt)
        nextWriteTextResult?.let { return it }
        return Resource.Success(
            FileItem(
                name = path.substringAfterLast('/'),
                path = path,
                isDirectory = false,
                sizeBytes = content.encodeToByteArray().size.toLong(),
                modifiedAt = Instant.parse("2026-11-27T09:35:00Z"),
                mimeType = "text/plain",
                hasThumbnail = false,
                activeShareCount = 0,
                isWritable = true,
            )
        )
    }
}

class FakeShareRepository : ShareRepository {
    val shares = mutableListOf<ShareLink>()
    private val sharesFlow = MutableStateFlow<List<ShareLink>>(emptyList())
    var nextCreateError: AppError? = null
    var nextUploadError: AppError? = null
    var lastCreateParams: CreateShareParams? = null
    var lastUpdateParams: UpdateShareParams? = null
    var lastDeletedId: String? = null

    override fun observeShares(): Flow<List<ShareLink>> = sharesFlow

    var lastCollectionParams: fr.passerelle.client.core.domain.model.CreateCollectionShareParams? = null

    override suspend fun createShare(params: CreateShareParams): Resource<ShareLink> {
        lastCreateParams = params
        nextCreateError?.let { return Resource.Error(it) }
        val slug = params.customSlug ?: "abc12345"
        val created = ShareLink(
            id = "share-${shares.size + 1}",
            slug = slug,
            publicUrl = "https://s.domaine.fr/$slug",
            directDownloadUrl = "https://s.domaine.fr/d/$slug",
            targetName = params.relativePath.substringAfterLast('/').ifEmpty { "Racine" },
            relativePath = params.relativePath,
            isDirectory = false,
            allowFolderBrowse = params.allowFolderBrowse,
            hasPassword = !params.password.isNullOrEmpty(),
            expiresAt = null,
            maxDownloads = params.maxDownloads,
            downloadCount = 0,
            isRevoked = false,
            isActive = true,
            createdAt = Instant.parse("2026-11-27T09:30:00Z"),
            lastAccessedAt = null,
        )
        shares.add(0, created)
        sharesFlow.value = shares.toList()
        return Resource.Success(created)
    }

    override suspend fun createCollectionShare(
        params: fr.passerelle.client.core.domain.model.CreateCollectionShareParams,
    ): Resource<ShareLink> {
        lastCollectionParams = params
        nextCreateError?.let { return Resource.Error(it) }
        val slug = params.customSlug ?: "col12345"
        val created = ShareLink(
            id = "share-${shares.size + 1}",
            slug = slug,
            publicUrl = "https://s.domaine.fr/$slug",
            directDownloadUrl = "https://s.domaine.fr/d/$slug",
            targetName = params.title ?: "Collection (${params.paths.size})",
            relativePath = "",
            isDirectory = true,
            kind = ShareKind.COLLECTION,
            allowFolderBrowse = true,
            collectionItemCount = params.paths.size,
            hasPassword = !params.password.isNullOrEmpty(),
            expiresAt = null,
            maxDownloads = params.maxDownloads,
            downloadCount = 0,
            isRevoked = false,
            isActive = true,
            createdAt = Instant.parse("2026-11-27T09:30:00Z"),
            lastAccessedAt = null,
        )
        shares.add(0, created)
        sharesFlow.value = shares.toList()
        return Resource.Success(created)
    }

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
    ): Resource<Share> {
        nextCreateError?.let { return Resource.Error(it) }
        val slug = customSlug ?: "txt12345"
        val created = ShareLink(
            id = "share-${shares.size + 1}",
            slug = slug,
            publicUrl = "https://s.domaine.fr/$slug",
            directDownloadUrl = "https://s.domaine.fr/d/$slug",
            targetName = title ?: "Text",
            relativePath = "",
            isDirectory = false,
            kind = ShareKind.TEXT,
            fileSizeBytes = content.encodeToByteArray().size.toLong(),
            mimeType = "text/plain",
            isMarkdown = isMarkdown,
            isEncrypted = isEncrypted,
            encryptionMode = encryptionMode,
            encryptionIv = encryptionIv,
            encryptionSalt = encryptionSalt,
            hasPassword = !password.isNullOrEmpty(),
            expiresAt = null,
            maxDownloads = maxDownloads?.toInt(),
            downloadCount = 0,
            isRevoked = false,
            isActive = true,
            createdAt = Instant.parse("2026-11-27T09:30:00Z"),
            lastAccessedAt = null,
        )
        shares.add(0, created)
        sharesFlow.value = shares.toList()
        return Resource.Success(created)
    }

    override suspend fun uploadAndShareFile(
        fileName: String,
        mimeType: String?,
        fileBytes: ByteArray,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Long?,
        maxDownloads: Long?,
    ): Resource<Share> {
        nextUploadError?.let { return Resource.Error(it) }
        nextCreateError?.let { return Resource.Error(it) }
        val slug = customSlug ?: "up12345"
        val created = ShareLink(
            id = "share-${shares.size + 1}",
            slug = slug,
            publicUrl = "https://s.domaine.fr/$slug",
            directDownloadUrl = "https://s.domaine.fr/d/$slug",
            targetName = fileName,
            relativePath = fileName,
            isDirectory = false,
            kind = ShareKind.UPLOADED_FILE,
            fileSizeBytes = fileBytes.size.toLong(),
            mimeType = mimeType ?: "application/octet-stream",
            isMarkdown = false,
            isEncrypted = false,
            encryptionMode = null,
            encryptionIv = null,
            encryptionSalt = null,
            hasPassword = !password.isNullOrEmpty(),
            expiresAt = null,
            maxDownloads = maxDownloads?.toInt(),
            downloadCount = 0,
            isRevoked = false,
            isActive = true,
            createdAt = Instant.parse("2026-11-27T09:30:00Z"),
            lastAccessedAt = null,
        )
        shares.add(0, created)
        sharesFlow.value = shares.toList()
        return Resource.Success(created)
    }

    override suspend fun getShares(path: String?, activeOnly: Boolean): Resource<List<ShareLink>> {
        val filtered = shares.filter { share ->
            (path == null || share.relativePath == path) &&
                (!activeOnly || share.isActive)
        }
        return Resource.Success(filtered)
    }

    override suspend fun updateShare(params: UpdateShareParams): Resource<ShareLink> {
        lastUpdateParams = params
        val index = shares.indexOfFirst { it.id == params.id }
        if (index == -1) return Resource.Error(AppError.NotFound)
        val existing = shares[index]
        val updated = existing.copy(
            isRevoked = params.isRevoked ?: existing.isRevoked,
            isActive = !(params.isRevoked ?: existing.isRevoked),
            expiresAt = if (params.clearExpiration) null else params.expiresAt ?: existing.expiresAt,
            maxDownloads = if (params.clearMaxDownloads) null else params.maxDownloads ?: existing.maxDownloads,
            hasPassword = if (params.clearPassword) false else if (params.newPassword != null) true else existing.hasPassword,
        )
        shares[index] = updated
        sharesFlow.value = shares.toList()
        return Resource.Success(updated)
    }

    override suspend fun deleteShare(id: String): Resource<Unit> {
        lastDeletedId = id
        val removed = shares.removeAll { it.id == id }
        if (removed) {
            sharesFlow.value = shares.toList()
        }
        return if (removed) Resource.Success(Unit) else Resource.Error(AppError.NotFound)
    }

    override suspend fun getShareQrSvg(id: String): Resource<String> =
        Resource.Success("<svg viewBox=\"0 0 21 21\"><rect x=\"0\" y=\"0\" width=\"1\" height=\"1\"/></svg>")
}

class FakeRootFolderRepository(
    initialRoots: List<fr.passerelle.client.core.domain.model.RootFolder> = emptyList(),
) : fr.passerelle.client.core.domain.repository.RootFolderRepository {
    private val roots = initialRoots.toMutableList()
    private val rootsFlow = MutableStateFlow(roots.toList())
    private var nextId = 1

    override fun observeRoots(): StateFlow<List<fr.passerelle.client.core.domain.model.RootFolder>> =
        rootsFlow

    override suspend fun getRoots(): Resource<List<fr.passerelle.client.core.domain.model.RootFolder>> {
        rootsFlow.value = roots.toList()
        return Resource.Success(roots.toList())
    }

    override suspend fun addRoot(
        name: String?,
        path: String,
        isReadOnly: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.RootFolder> {
        val resolvedName = name ?: path.trimEnd('/').substringAfterLast('/').ifEmpty { "root" }
        if (roots.any { it.name.equals(resolvedName, ignoreCase = true) || it.path == path }) {
            return Resource.Error(AppError.RootAlreadyExists)
        }
        val created = fr.passerelle.client.core.domain.model.RootFolder(
            id = "root-${nextId++}",
            name = resolvedName,
            path = path,
            isStatic = false,
            createdAt = Instant.parse("2026-11-27T09:30:00Z"),
            isReadOnly = isReadOnly,
            isOsReadOnly = false,
        )
        roots.add(created)
        rootsFlow.value = roots.toList()
        return Resource.Success(created)
    }

    override suspend fun updateRootReadOnly(
        id: String,
        isReadOnly: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.RootFolder> {
        val index = roots.indexOfFirst { it.id == id && !it.isStatic }
        if (index == -1) return Resource.Error(AppError.NotFound)
        val existing = roots[index]
        if (existing.isOsReadOnly && !isReadOnly) {
            return Resource.Error(AppError.ReadOnly())
        }
        val updated = existing.copy(isReadOnly = isReadOnly || existing.isOsReadOnly)
        roots[index] = updated
        rootsFlow.value = roots.toList()
        return Resource.Success(updated)
    }

    override suspend fun deleteRoot(id: String): Resource<Unit> {
        val removed = roots.removeAll { it.id == id && !it.isStatic }
        if (removed) {
            rootsFlow.value = roots.toList()
        }
        return if (removed) Resource.Success(Unit) else Resource.Error(AppError.NotFound)
    }
}

class FakeUserManagementRepository : UserManagementRepository {
    private val users = mutableListOf<UserAccount>()
    private val usersFlow = MutableStateFlow<List<UserAccount>>(emptyList())
    private val invitesFlow = MutableStateFlow<List<UserInvite>>(emptyList())
    private var nextId = 1

    var lastCreateRequireTwoFactor: Boolean? = null
    var lastResetTwoFactorUserId: String? = null

    override fun observeUsers(): StateFlow<List<UserAccount>> = usersFlow
    override fun observeInvites(): StateFlow<List<UserInvite>> = invitesFlow

    override suspend fun getUsers(): Resource<List<UserAccount>> =
        Resource.Success(users.toList())

    override suspend fun createUser(
        username: String,
        password: String,
        role: UserRole,
        rootPermissions: List<UserRootPermission>,
        requireTwoFactor: Boolean,
    ): Resource<UserAccount> {
        lastCreateRequireTwoFactor = requireTwoFactor
        val created = UserAccount(
            id = "user-${nextId++}",
            username = username,
            role = role,
            isActive = true,
            rootPermissions = rootPermissions,
            createdAt = Instant.parse("2026-12-01T00:00:00Z"),
            twoFactorEnabled = false,
            requireTwoFactor = requireTwoFactor,
        )
        users.add(created)
        usersFlow.value = users.toList()
        return Resource.Success(created)
    }

    override suspend fun updateUser(
        id: String,
        role: UserRole?,
        isActive: Boolean?,
        rootPermissions: List<UserRootPermission>?,
        requireTwoFactor: Boolean?,
    ): Resource<UserAccount> {
        val index = users.indexOfFirst { it.id == id }
        if (index == -1) return Resource.Error(AppError.NotFound)
        val existing = users[index]
        val updated = existing.copy(
            role = role ?: existing.role,
            isActive = isActive ?: existing.isActive,
            rootPermissions = rootPermissions ?: existing.rootPermissions,
            requireTwoFactor = requireTwoFactor ?: existing.requireTwoFactor,
        )
        users[index] = updated
        usersFlow.value = users.toList()
        return Resource.Success(updated)
    }

    override suspend fun resetUserPassword(id: String, newPassword: String): Resource<Unit> =
        Resource.Success(Unit)

    override suspend fun resetUserTwoFactor(id: String): Resource<Unit> {
        lastResetTwoFactorUserId = id
        val index = users.indexOfFirst { it.id == id }
        if (index == -1) return Resource.Error(AppError.NotFound)
        users[index] = users[index].copy(twoFactorEnabled = false)
        usersFlow.value = users.toList()
        return Resource.Success(Unit)
    }

    override suspend fun deleteUser(id: String): Resource<Unit> {
        val removed = users.removeAll { it.id == id }
        usersFlow.value = users.toList()
        return if (removed) Resource.Success(Unit) else Resource.Error(AppError.NotFound)
    }

    override suspend fun getInvites(): Resource<List<UserInvite>> =
        Resource.Success(invitesFlow.value)

    override suspend fun createInvite(
        role: UserRole,
        rootPermissions: List<UserRootPermission>,
        expiresInSeconds: Long?,
    ): Resource<fr.passerelle.client.core.domain.model.CreatedInvite> =
        Resource.Error(AppError.UnexpectedError("Not used in tests"))

    override suspend fun deleteInvite(id: String): Resource<Unit> = Resource.Success(Unit)
}

class FakeTwoFactorRepository : TwoFactorRepository {
    private val statusFlow = MutableStateFlow<TwoFactorStatus?>(null)
    private val policyFlow = MutableStateFlow<SecurityPolicy?>(null)

    private val defaultSession = AuthSession(
        accessToken = "2fa-access",
        refreshToken = "2fa-refresh",
        expiresInSeconds = 900L,
        publicBaseUrl = "https://s.domaine.fr",
    )

    data class VerifyLoginCall(
        val serverUrl: String,
        val challengeToken: String,
        val method: TwoFactorMethod,
        val code: String,
    )

    data class OnboardingConfirmTotpCall(
        val serverUrl: String,
        val challengeToken: String,
        val code: String,
    )

    var lastVerifyLoginCall: VerifyLoginCall? = null
    var lastConfirmTotpCode: String? = null
    var lastOnboardingConfirmTotpCall: OnboardingConfirmTotpCall? = null
    var lastFinishRegistrationName: String? = null
    var lastOnboardingFinishWebAuthnName: String? = null
    var lastDisableTotpPassword: String? = null
    var lastRegenerateCodesPassword: String? = null
    var lastCompletedOnboardingSession: AuthSession? = null
    var lastDeletedKeyId: String? = null

    override fun observeTwoFactorStatus(): StateFlow<TwoFactorStatus?> = statusFlow
    override fun observeSecurityPolicy(): StateFlow<SecurityPolicy?> = policyFlow

    override suspend fun verifyLoginCode(
        serverUrl: String,
        challengeToken: String,
        method: TwoFactorMethod,
        code: String,
    ): Resource<AuthSession> {
        lastVerifyLoginCall = VerifyLoginCall(serverUrl, challengeToken, method, code)
        return Resource.Success(defaultSession)
    }

    override suspend fun startLoginWebAuthn(
        serverUrl: String,
        challengeToken: String,
    ): Resource<WebAuthnAssertionChallenge> = Resource.Success(
        WebAuthnAssertionChallenge(
            challengeId = "cid-login",
            challenge = "chg",
            rpId = "s.domaine.fr",
            allowCredentials = emptyList(),
            timeout = 60000L,
            userVerification = "preferred",
        )
    )

    override suspend fun finishLoginWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        credentialId: String,
        clientDataJson: String,
        authenticatorData: String,
        signature: String,
    ): Resource<AuthSession> = Resource.Success(defaultSession)

    override suspend fun onboardingSetupTotp(
        serverUrl: String,
        challengeToken: String,
    ): Resource<TotpSetupData> = Resource.Success(
        TotpSetupData("SECRET", "otpauth://totp/Passerelle", "<svg/>")
    )

    override suspend fun onboardingConfirmTotp(
        serverUrl: String,
        challengeToken: String,
        code: String,
    ): Resource<OnboardingTwoFactorResult> {
        lastOnboardingConfirmTotpCall = OnboardingConfirmTotpCall(serverUrl, challengeToken, code)
        return Resource.Success(OnboardingTwoFactorResult(defaultSession, listOf("CODE-1", "CODE-2")))
    }

    override suspend fun onboardingStartWebAuthn(
        serverUrl: String,
        challengeToken: String,
    ): Resource<WebAuthnCreationChallenge> = Resource.Success(
        WebAuthnCreationChallenge(
            challengeId = "cid-onboard",
            challenge = "chg",
            rpName = "Passerelle",
            rpId = "s.domaine.fr",
            userId = "u1",
            userName = "admin",
            userDisplayName = "admin",
            pubKeyCredParams = emptyList(),
            excludeCredentials = emptyList(),
            residentKey = "preferred",
            userVerification = "preferred",
            timeout = 60000L,
            attestation = "none",
        )
    )

    override suspend fun onboardingFinishWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: List<String>,
    ): Resource<OnboardingTwoFactorResult> {
        lastOnboardingFinishWebAuthnName = name
        return Resource.Success(OnboardingTwoFactorResult(defaultSession, listOf("CODE-1")))
    }

    override suspend fun completeOnboardingSession(session: AuthSession) {
        lastCompletedOnboardingSession = session
    }

    override suspend fun getTwoFactorStatus(): Resource<TwoFactorStatus> {
        val status = TwoFactorStatus(
            twoFactorEnabled = true,
            totpEnabled = true,
            recoveryCodesRemaining = 8,
            requireTwoFactor = false,
            globalRequireTwoFactor = true,
            securityKeys = listOf(
                SecurityKeyInfo("k1", "YubiKey", Instant.parse("2026-12-01T00:00:00Z"))
            ),
        )
        statusFlow.value = status
        return Resource.Success(status)
    }

    override suspend fun setupTotp(): Resource<TotpSetupData> = Resource.Success(
        TotpSetupData("SECRET", "otpauth://totp/Passerelle", "<svg/>")
    )

    override suspend fun confirmTotp(code: String): Resource<List<String>> {
        lastConfirmTotpCode = code
        return Resource.Success(listOf("RC-1", "RC-2"))
    }

    override suspend fun disableTotp(currentPassword: String): Resource<Unit> {
        lastDisableTotpPassword = currentPassword
        return Resource.Success(Unit)
    }

    override suspend fun regenerateRecoveryCodes(currentPassword: String): Resource<List<String>> {
        lastRegenerateCodesPassword = currentPassword
        return Resource.Success(listOf("NEW-1", "NEW-2"))
    }

    override suspend fun startWebAuthnRegistration(): Resource<WebAuthnCreationChallenge> =
        onboardingStartWebAuthn("https://s.domaine.fr", "session")

    override suspend fun finishWebAuthnRegistration(
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: List<String>,
    ): Resource<RegisterSecurityKeyResult> {
        lastFinishRegistrationName = name
        val key = SecurityKeyInfo("k-new", name, Instant.parse("2026-12-01T00:00:00Z"))
        return Resource.Success(RegisterSecurityKeyResult(key, listOf("RC-1")))
    }

    override suspend fun deleteSecurityKey(id: String): Resource<Unit> {
        lastDeletedKeyId = id
        return Resource.Success(Unit)
    }

    override suspend fun getSecurityPolicy(): Resource<SecurityPolicy> {
        val policy = policyFlow.value ?: SecurityPolicy(requireTwoFactorGlobal = false)
        policyFlow.value = policy
        return Resource.Success(policy)
    }

    override suspend fun updateSecurityPolicy(requireTwoFactorGlobal: Boolean): Resource<SecurityPolicy> {
        val policy = SecurityPolicy(requireTwoFactorGlobal = requireTwoFactorGlobal)
        policyFlow.value = policy
        return Resource.Success(policy)
    }
}

class FakeFileRequestRepository : fr.passerelle.client.core.domain.repository.FileRequestRepository {
    private val requestsFlow = MutableStateFlow<List<fr.passerelle.client.core.domain.model.FileRequest>>(emptyList())
    var lastCreateParams: fr.passerelle.client.core.domain.model.CreateFileRequestParams? = null
    var lastUpdateParams: fr.passerelle.client.core.domain.model.UpdateFileRequestParams? = null
    var lastDeletedId: String? = null
    var nextError: AppError? = null
    private var idCounter = 1

    override fun observeFileRequests(): StateFlow<List<fr.passerelle.client.core.domain.model.FileRequest>> =
        requestsFlow.asStateFlow()

    override suspend fun getFileRequests(): Resource<List<fr.passerelle.client.core.domain.model.FileRequest>> {
        nextError?.let { return Resource.Error(it) }
        return Resource.Success(requestsFlow.value)
    }

    override suspend fun createFileRequest(
        params: fr.passerelle.client.core.domain.model.CreateFileRequestParams,
    ): Resource<fr.passerelle.client.core.domain.model.FileRequest> {
        lastCreateParams = params
        nextError?.let { return Resource.Error(it) }
        val id = "req-${idCounter++}"
        val slug = params.customSlug ?: "slug-$id"
        val created = fr.passerelle.client.core.domain.model.FileRequest(
            id = id,
            slug = slug,
            publicUrl = "https://s.domaine.fr/r/$slug",
            title = params.title,
            description = params.description,
            destinationPath = params.destinationPath,
            hasPassword = !params.password.isNullOrEmpty(),
            maxFiles = params.maxFiles,
            maxFileSizeBytes = params.maxFileSizeBytes,
            maxTotalBytes = params.maxTotalBytes,
            allowedExtensions = params.allowedExtensions,
            isRevoked = false,
            isActive = true,
            createdAt = Instant.parse("2026-12-19T10:00:00Z"),
        )
        requestsFlow.update { listOf(created) + it }
        return Resource.Success(created)
    }

    override suspend fun updateFileRequest(
        params: fr.passerelle.client.core.domain.model.UpdateFileRequestParams,
    ): Resource<fr.passerelle.client.core.domain.model.FileRequest> {
        lastUpdateParams = params
        nextError?.let { return Resource.Error(it) }
        val existing = requestsFlow.value.firstOrNull { it.id == params.id }
            ?: return Resource.Error(AppError.NotFound)
        val isRevoked = params.isRevoked ?: existing.isRevoked
        val updated = existing.copy(
            title = params.title ?: existing.title,
            description = if (params.clearDescription) null else (params.description ?: existing.description),
            isRevoked = isRevoked,
            isActive = !isRevoked,
            hasPassword = when {
                params.clearPassword -> false
                !params.newPassword.isNullOrEmpty() -> true
                else -> existing.hasPassword
            },
        )
        requestsFlow.update { list -> list.map { if (it.id == updated.id) updated else it } }
        return Resource.Success(updated)
    }

    override suspend fun deleteFileRequest(id: String): Resource<Unit> {
        lastDeletedId = id
        nextError?.let { return Resource.Error(it) }
        requestsFlow.update { list -> list.filterNot { it.id == id } }
        return Resource.Success(Unit)
    }

    override suspend fun getFileRequestQrSvg(id: String): Resource<String> {
        nextError?.let { return Resource.Error(it) }
        return Resource.Success("<svg>req-$id</svg>")
    }
}


