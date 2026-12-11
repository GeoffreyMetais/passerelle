package fr.passerelle.client.core.domain.fake

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.Breadcrumb
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.DirectoryContent
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.EncryptionMode
import fr.passerelle.client.core.domain.model.Share
import fr.passerelle.client.core.domain.model.ShareKind
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.domain.model.UpdateShareParams
import fr.passerelle.client.core.domain.repository.AuthRepository
import fr.passerelle.client.core.domain.repository.FileRepository
import fr.passerelle.client.core.domain.repository.ShareRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.Instant

class FakeAuthRepository : AuthRepository {
    private val authState = MutableStateFlow(false)
    var nextLoginResult: Resource<AuthSession> = Resource.Success(
        AuthSession(
            accessToken = "access-token",
            refreshToken = "refresh-token",
            expiresInSeconds = 900L,
            publicBaseUrl = "https://s.domaine.fr",
        )
    )
    var nextLogoutResult: Resource<Unit> = Resource.Success(Unit)
    var lastLoginCall: LoginCall? = null
    var logoutCalled = false

    data class LoginCall(
        val serverUrl: String,
        val username: String,
        val password: String,
        val deviceName: String,
        val totpCode: String? = null,
        val recoveryCode: String? = null,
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
        totpCode: String?,
        recoveryCode: String?,
    ): Resource<AuthSession> {
        lastLoginCall = LoginCall(serverUrl, username, password, deviceName, totpCode, recoveryCode)
        if (nextLoginResult is Resource.Success) {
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
        if (nextLoginResult is Resource.Success) {
            authState.value = true
        }
        return nextLoginResult
    }

    override suspend fun acceptInvite(
        serverUrl: String,
        token: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<AuthSession> {
        lastLoginCall = LoginCall(serverUrl, username, password, deviceName)
        if (nextLoginResult is Resource.Success) {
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

