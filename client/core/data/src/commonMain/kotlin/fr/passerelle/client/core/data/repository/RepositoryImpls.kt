package fr.passerelle.client.core.data.repository

import fr.passerelle.client.core.data.mapper.toDomain
import fr.passerelle.client.core.data.mapper.toDto
import fr.passerelle.client.core.data.remote.clearCachedBearerTokens
import fr.passerelle.client.core.data.remote.dto.AuthSessionDto
import fr.passerelle.client.core.data.remote.dto.DirectoryContentDto
import fr.passerelle.client.core.data.remote.dto.LoginRequestDto
import fr.passerelle.client.core.data.remote.dto.SearchResponseDto
import fr.passerelle.client.core.data.remote.dto.CreateTextShareRequestDto
import fr.passerelle.client.core.data.remote.dto.ShareDto
import fr.passerelle.client.core.data.remote.dto.SharesResponseDto
import fr.passerelle.client.core.data.remote.PasserelleJson
import fr.passerelle.client.core.data.remote.safeApiCall
import io.ktor.client.plugins.onUpload
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.forms.formData
import io.ktor.http.HttpHeaders
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.DirectoryContent
import fr.passerelle.client.core.domain.model.EncryptionMode
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.Share
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.domain.model.UpdateShareParams
import fr.passerelle.client.core.domain.repository.AuthRepository
import fr.passerelle.client.core.domain.repository.FileRepository
import fr.passerelle.client.core.domain.repository.ShareRepository
import fr.passerelle.client.core.platform.LocalKeyValueStore
import fr.passerelle.client.core.platform.ServerUrlProvider
import fr.passerelle.client.core.platform.SessionStore
import fr.passerelle.client.core.platform.StoredSession
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.URLBuilder
import io.ktor.http.contentType
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString

internal const val ROOT_DIRECTORY_CACHE_KEY = "passerelle_root_directory_cache_v1"

private object UnsetSentinel

@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class MappedStateFlow<T, R>(
    private val source: StateFlow<T>,
    private val transform: (T) -> R,
) : StateFlow<R> {
    override val value: R
        get() = transform(source.value)

    override val replayCache: List<R>
        get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<R>): Nothing {
        var lastEmitted: Any? = UnsetSentinel
        source.collect { upstream ->
            val mapped = transform(upstream)
            if (lastEmitted !== UnsetSentinel && lastEmitted == mapped) {
                return@collect
            }
            lastEmitted = mapped
            collector.emit(mapped)
        }
    }
}

internal class AuthRepositoryImpl(
    private val httpClient: HttpClient,
    private val serverUrlProvider: ServerUrlProvider,
    private val sessionStore: SessionStore,
    private val localCache: LocalKeyValueStore? = null,
) : AuthRepository {

    private val isAuthenticatedState: StateFlow<Boolean> =
        MappedStateFlow(sessionStore.session) { it != null }

    private val _currentUser = MutableStateFlow<fr.passerelle.client.core.domain.model.CurrentUser?>(null)

    override fun observeIsAuthenticated(): StateFlow<Boolean> = isAuthenticatedState

    override fun observeCurrentUser(): StateFlow<fr.passerelle.client.core.domain.model.CurrentUser?> =
        _currentUser.asStateFlow()

    override suspend fun getAuthStatus(serverUrl: String): Resource<fr.passerelle.client.core.domain.model.AuthStatus> {
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        return safeApiCall {
            val dto = httpClient.get("$normalizedUrl/api/v1/auth/status")
                .body<fr.passerelle.client.core.data.remote.dto.AuthStatusDto>()
            fr.passerelle.client.core.domain.model.AuthStatus(needsSetup = dto.needsSetup)
        }
    }

    override suspend fun setupFirstAdmin(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<AuthSession> {
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        serverUrlProvider.setServerUrl(normalizedUrl)
        return safeApiCall {
            httpClient.post("$normalizedUrl/api/v1/auth/setup") {
                contentType(ContentType.Application.Json)
                setBody(
                    LoginRequestDto(
                        username = username,
                        password = password,
                        deviceName = deviceName,
                    )
                )
            }.body<AuthSessionDto>().toDomain()
        }.onSuccess { session ->
            persistSession(session)
        }
    }

    override suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<fr.passerelle.client.core.domain.model.LoginResult> {
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        serverUrlProvider.setServerUrl(normalizedUrl)
        return safeApiCall {
            httpClient.post("$normalizedUrl/api/v1/auth/login") {
                contentType(ContentType.Application.Json)
                setBody(
                    LoginRequestDto(
                        username = username,
                        password = password,
                        deviceName = deviceName,
                    )
                )
            }.body<fr.passerelle.client.core.data.remote.dto.LoginResponseDto>().toDomain()
        }.onSuccess { result ->
            if (result is fr.passerelle.client.core.domain.model.LoginResult.Authenticated) {
                persistSession(result.session)
            }
        }
    }

    override suspend fun logout(): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        val result = if (baseUrl.isNotEmpty() && sessionStore.current() != null) {
            safeApiCall<Unit> {
                httpClient.delete("$baseUrl/api/v1/auth/logout")
            }
        } else {
            Resource.Success(Unit)
        }
        sessionStore.clear()
        _currentUser.value = null
        localCache?.remove(ROOT_DIRECTORY_CACHE_KEY)
        httpClient.clearCachedBearerTokens()
        return when (result) {
            is Resource.Success -> Resource.Success(Unit)
            is Resource.Error -> if (result.error is AppError.Unauthorized || result.error is AppError.TokenExpired) {
                Resource.Success(Unit)
            } else {
                result
            }
        }
    }

    override suspend fun refreshCurrentUser(): Resource<fr.passerelle.client.core.domain.model.CurrentUser> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/auth/me")
                .body<fr.passerelle.client.core.data.remote.dto.CurrentUserDto>()
                .toDomain()
        }.onSuccess { user ->
            _currentUser.value = user
        }
    }

    override suspend fun changePassword(
        currentPassword: String,
        newPassword: String,
    ): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/auth/password") {
                contentType(ContentType.Application.Json)
                setBody(
                    fr.passerelle.client.core.data.remote.dto.ChangePasswordRequestDto(
                        currentPassword = currentPassword,
                        newPassword = newPassword,
                    )
                )
            }
            Unit
        }
    }

    override suspend fun getSessions(): Resource<List<fr.passerelle.client.core.domain.model.UserSessionInfo>> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/auth/sessions")
                .body<fr.passerelle.client.core.data.remote.dto.SessionsResponseDto>()
                .sessions
                .map { it.toDomain() }
        }
    }

    override suspend fun revokeSession(sessionId: String): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.delete("$baseUrl/api/v1/auth/sessions/$sessionId")
            Unit
        }
    }

    override suspend fun revokeOtherSessions(): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.delete("$baseUrl/api/v1/auth/sessions")
            Unit
        }
    }

    override suspend fun previewInvite(
        serverUrl: String,
        token: String,
    ): Resource<fr.passerelle.client.core.domain.model.InvitePreview> {
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        return safeApiCall {
            httpClient.get("$normalizedUrl/api/v1/invites/$token")
                .body<fr.passerelle.client.core.data.remote.dto.InvitePreviewDto>()
                .toDomain()
        }
    }

    override suspend fun acceptInvite(
        serverUrl: String,
        token: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<fr.passerelle.client.core.domain.model.LoginResult> {
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        serverUrlProvider.setServerUrl(normalizedUrl)
        return safeApiCall {
            httpClient.post("$normalizedUrl/api/v1/invites/$token/accept") {
                contentType(ContentType.Application.Json)
                setBody(
                    LoginRequestDto(
                        username = username,
                        password = password,
                        deviceName = deviceName,
                    )
                )
            }.body<fr.passerelle.client.core.data.remote.dto.LoginResponseDto>().toDomain()
        }.onSuccess { result ->
            if (result is fr.passerelle.client.core.domain.model.LoginResult.Authenticated) {
                persistSession(result.session)
            }
        }
    }

    private fun persistSession(session: AuthSession) {
        sessionStore.save(
            StoredSession(
                accessToken = session.accessToken,
                refreshToken = session.refreshToken,
                publicBaseUrl = session.publicBaseUrl,
            )
        )
        httpClient.clearCachedBearerTokens()
        session.user?.let { summary ->
            _currentUser.value = fr.passerelle.client.core.domain.model.CurrentUser(
                id = summary.id,
                username = summary.username,
                role = summary.role,
                rootPermissions = emptyList(),
                createdAt = kotlin.time.Clock.System.now(),
            )
        }
    }
}

internal class FileRepositoryImpl(
    private val httpClient: HttpClient,
    private val serverUrlProvider: ServerUrlProvider,
    private val localCache: LocalKeyValueStore? = null,
    private val sessionStore: SessionStore? = null,
    private val shareRepository: ShareRepository? = null,
) : FileRepository {

    private data class DirectoryCacheKey(
        val path: String,
        val sortBy: SortOption,
        val sortOrder: SortDirection,
        val showHidden: Boolean,
    )

    private val memoryDirectoryCache = LinkedHashMap<DirectoryCacheKey, DirectoryContent>()
    private var cachedSessionRefreshToken: String? = null

    private fun syncMemoryCacheWithSession() {
        val store = sessionStore ?: return
        val currentRefreshToken = store.current()?.refreshToken
        if (currentRefreshToken == null || currentRefreshToken != cachedSessionRefreshToken) {
            memoryDirectoryCache.clear()
            cachedSessionRefreshToken = currentRefreshToken
        }
    }

    private fun invalidateDirectoryCaches() {
        memoryDirectoryCache.clear()
        localCache?.remove(ROOT_DIRECTORY_CACHE_KEY)
    }

    override fun getCachedRootDirectory(): DirectoryContent? {
        val raw = localCache?.getString(ROOT_DIRECTORY_CACHE_KEY) ?: return null
        return runCatching {
            PasserelleJson.decodeFromString<DirectoryContentDto>(raw).toDomain()
        }.getOrNull()
    }

    override fun getCachedDirectory(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Boolean,
    ): DirectoryContent? {
        syncMemoryCacheWithSession()
        val normalizedPath = path.trim().trim('/')
        val key = DirectoryCacheKey(normalizedPath, sortBy, sortOrder, showHidden)
        memoryDirectoryCache[key]?.let { return it }
        return if (
            normalizedPath.isEmpty() &&
            sortBy == SortOption.NAME &&
            sortOrder == SortDirection.ASC &&
            !showHidden
        ) {
            getCachedRootDirectory()
        } else {
            null
        }
    }

    override suspend fun browse(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Boolean,
    ): Resource<DirectoryContent> {
        val normalizedPath = path.trim().trim('/')
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            val dto = httpClient.get("$baseUrl/api/v1/files") {
                parameter("path", normalizedPath)
                parameter("sortBy", sortBy.apiValue)
                parameter("sortOrder", sortOrder.apiValue)
                parameter("showHidden", showHidden)
            }.body<DirectoryContentDto>()
            val domain = dto.toDomain()
            cacheDirectoryInMemory(
                key = DirectoryCacheKey(normalizedPath, sortBy, sortOrder, showHidden),
                content = domain,
            )
            if (
                localCache != null &&
                normalizedPath.isEmpty() &&
                sortBy == SortOption.NAME &&
                sortOrder == SortDirection.ASC &&
                !showHidden
            ) {
                runCatching {
                    localCache?.putString(ROOT_DIRECTORY_CACHE_KEY, PasserelleJson.encodeToString(dto))
                }
            }
            domain
        }
    }

    private fun cacheDirectoryInMemory(key: DirectoryCacheKey, content: DirectoryContent) {
        syncMemoryCacheWithSession()
        if (sessionStore != null && sessionStore.current() == null) return
        memoryDirectoryCache.remove(key)
        memoryDirectoryCache[key] = content
        if (memoryDirectoryCache.size > MAX_MEMORY_DIRECTORY_CACHE_ENTRIES) {
            val eldestKey = memoryDirectoryCache.keys.firstOrNull()
            if (eldestKey != null) {
                memoryDirectoryCache.remove(eldestKey)
            }
        }
    }

    companion object {
        private const val MAX_MEMORY_DIRECTORY_CACHE_ENTRIES = 64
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
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/files/search") {
                parameter("q", query)
                parameter("path", path)
                parameter("showHidden", showHidden)
                if (category != null) {
                    parameter("type", category.apiValue)
                }
                parameter("sortBy", sortBy.apiValue)
                parameter("sortOrder", sortOrder.apiValue)
                if (limit != null) {
                    parameter("limit", limit)
                }
                if (refresh) {
                    parameter("refresh", true)
                }
            }.body<SearchResponseDto>().toDomain()
        }
    }

    override suspend fun getThumbnail(path: String): Resource<ByteArray> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/files/thumbnail") {
                parameter("path", path)
            }.bodyAsBytes()
        }
    }

    override suspend fun getFileBytes(path: String): Resource<ByteArray> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/files/download") {
                parameter("path", path)
                parameter("inline", "true")
            }.bodyAsBytes()
        }
    }

    override suspend fun getDirectDownloadUrl(path: String, inline: Boolean): Resource<String> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            val ticketResponse = httpClient.post("$baseUrl/api/v1/files/download-ticket") {
                contentType(ContentType.Application.Json)
                setBody(
                    fr.passerelle.client.core.data.remote.dto.DownloadTicketRequestDto(
                        path = path,
                    )
                )
            }.body<fr.passerelle.client.core.data.remote.dto.DownloadTicketResponseDto>()

            URLBuilder("$baseUrl/api/v1/files/download").apply {
                parameters.append("path", path)
                parameters.append("ticket", ticketResponse.ticket)
                if (inline) {
                    parameters.append("inline", "true")
                }
            }.buildString()
        }
    }

    override suspend fun renameFile(
        path: String,
        newName: String,
        overwrite: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.FileRenameResult> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        val result = safeApiCall {
            httpClient.post("$baseUrl/api/v1/files/rename") {
                contentType(ContentType.Application.Json)
                setBody(
                    fr.passerelle.client.core.data.remote.dto.RenameFileRequestDto(
                        path = path,
                        newName = newName,
                        overwrite = overwrite,
                    )
                )
            }.body<fr.passerelle.client.core.data.remote.dto.FileRenameResultDto>().toDomain()
        }
        if (result is Resource.Success) {
            invalidateDirectoryCaches()
            if (result.data.updatedShareCount > 0L) {
                shareRepository?.getShares()
            }
        }
        return result
    }

    override suspend fun previewDelete(
        paths: List<String>,
    ): Resource<fr.passerelle.client.core.domain.model.FileDeletePreview> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/files/delete-preview") {
                contentType(ContentType.Application.Json)
                setBody(fr.passerelle.client.core.data.remote.dto.FilePathsRequestDto(paths = paths))
            }.body<fr.passerelle.client.core.data.remote.dto.FileDeletePreviewDto>().toDomain()
        }
    }

    override suspend fun deleteFiles(
        paths: List<String>,
    ): Resource<fr.passerelle.client.core.domain.model.FileDeleteResult> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        val result = safeApiCall {
            httpClient.post("$baseUrl/api/v1/files/delete") {
                contentType(ContentType.Application.Json)
                setBody(fr.passerelle.client.core.data.remote.dto.FilePathsRequestDto(paths = paths))
            }.body<fr.passerelle.client.core.data.remote.dto.FileDeleteResultDto>().toDomain()
        }
        if (result is Resource.Success) {
            invalidateDirectoryCaches()
            if (result.data.revokedShareCount > 0L) {
                shareRepository?.getShares()
            }
        }
        return result
    }

    override suspend fun copyFiles(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean,
    ): Resource<List<FileItem>> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        val result = safeApiCall {
            httpClient.post("$baseUrl/api/v1/files/copy") {
                contentType(ContentType.Application.Json)
                setBody(
                    fr.passerelle.client.core.data.remote.dto.TransferFilesRequestDto(
                        paths = paths,
                        destinationDir = destinationDir,
                        overwrite = overwrite,
                    )
                )
            }.body<fr.passerelle.client.core.data.remote.dto.FileCopyResultDto>().entries.map { it.toDomain() }
        }
        if (result is Resource.Success) {
            invalidateDirectoryCaches()
        }
        return result
    }

    override suspend fun moveFiles(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.FileMoveResult> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        val result = safeApiCall {
            httpClient.post("$baseUrl/api/v1/files/move") {
                contentType(ContentType.Application.Json)
                setBody(
                    fr.passerelle.client.core.data.remote.dto.TransferFilesRequestDto(
                        paths = paths,
                        destinationDir = destinationDir,
                        overwrite = overwrite,
                    )
                )
            }.body<fr.passerelle.client.core.data.remote.dto.FileMoveResultDto>().toDomain()
        }
        if (result is Resource.Success) {
            invalidateDirectoryCaches()
            if (result.data.updatedShareCount > 0L) {
                shareRepository?.getShares()
            }
        }
        return result
    }

    override suspend fun createDirectory(
        parentPath: String,
        name: String,
    ): Resource<FileItem> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        val result = safeApiCall {
            httpClient.post("$baseUrl/api/v1/files/mkdir") {
                contentType(ContentType.Application.Json)
                setBody(
                    fr.passerelle.client.core.data.remote.dto.CreateDirectoryRequestDto(
                        parentPath = parentPath,
                        name = name,
                    )
                )
            }.body<fr.passerelle.client.core.data.remote.dto.SingleEntryResponseDto>().entry.toDomain()
        }
        if (result is Resource.Success) {
            invalidateDirectoryCaches()
        }
        return result
    }

    override suspend fun uploadFiles(
        destinationDir: String,
        files: List<fr.passerelle.client.core.domain.model.UploadFilePayload>,
        overwrite: Boolean,
        onProgress: (fr.passerelle.client.core.domain.model.UploadProgress) -> Unit,
    ): Resource<List<FileItem>> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        val totalBytes = files.sumOf { it.bytes.size.toLong() }
        val firstName = files.firstOrNull()?.name.orEmpty()
        onProgress(
            fr.passerelle.client.core.domain.model.UploadProgress(
                completedFiles = 0,
                totalFiles = files.size,
                currentFileName = firstName,
                bytesSent = 0L,
                totalBytes = totalBytes,
            )
        )
        val result = safeApiCall {
            httpClient.submitFormWithBinaryData(
                url = "$baseUrl/api/v1/files/upload",
                formData = formData {
                    append("destinationDir", destinationDir)
                    append("overwrite", overwrite.toString())
                    files.forEach { file ->
                        val safeName = file.name.replace("\"", "_")
                        append("file", file.bytes, io.ktor.http.Headers.build {
                            append(HttpHeaders.ContentType, file.mimeType ?: "application/octet-stream")
                            append(HttpHeaders.ContentDisposition, "filename=\"$safeName\"")
                        })
                    }
                },
            ) {
                onUpload { bytesSentTotal, contentLength ->
                    val effectiveTotal = contentLength ?: totalBytes
                    val done = if (effectiveTotal > 0L && bytesSentTotal >= effectiveTotal) files.size else 0
                    onProgress(
                        fr.passerelle.client.core.domain.model.UploadProgress(
                            completedFiles = done,
                            totalFiles = files.size,
                            currentFileName = firstName,
                            bytesSent = bytesSentTotal,
                            totalBytes = effectiveTotal,
                        )
                    )
                }
            }.body<fr.passerelle.client.core.data.remote.dto.UploadFilesResponseDto>().entries.map { it.toDomain() }
        }
        if (result is Resource.Success) {
            onProgress(
                fr.passerelle.client.core.domain.model.UploadProgress(
                    completedFiles = files.size,
                    totalFiles = files.size,
                    currentFileName = files.lastOrNull()?.name.orEmpty(),
                    bytesSent = totalBytes,
                    totalBytes = totalBytes,
                )
            )
            invalidateDirectoryCaches()
        }
        return result
    }

    override suspend fun readTextFile(
        path: String,
    ): Resource<fr.passerelle.client.core.domain.model.FileTextContent> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/files/content") {
                parameter("path", path)
            }.body<fr.passerelle.client.core.data.remote.dto.FileTextContentDto>().toDomain()
        }
    }

    override suspend fun writeTextFile(
        path: String,
        content: String,
        expectedModifiedAt: kotlin.time.Instant?,
    ): Resource<FileItem> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        val result = safeApiCall {
            httpClient.put("$baseUrl/api/v1/files/content") {
                contentType(ContentType.Application.Json)
                setBody(
                    fr.passerelle.client.core.data.remote.dto.WriteTextFileRequestDto(
                        path = path,
                        content = content,
                        expectedModifiedAt = expectedModifiedAt?.toString(),
                    )
                )
            }.body<fr.passerelle.client.core.data.remote.dto.SingleEntryResponseDto>().entry.toDomain()
        }
        if (result is Resource.Success) {
            invalidateDirectoryCaches()
        }
        return result
    }
}

internal class ShareRepositoryImpl(
    private val httpClient: HttpClient,
    private val serverUrlProvider: ServerUrlProvider,
) : ShareRepository {

    private val _shares = MutableStateFlow<List<ShareLink>>(emptyList())

    override fun observeShares(): Flow<List<ShareLink>> = _shares.asStateFlow()

    override suspend fun createShare(params: CreateShareParams): Resource<ShareLink> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/shares") {
                contentType(ContentType.Application.Json)
                setBody(params.toDto())
            }.body<ShareDto>().toDomain()
        }.onSuccess { created ->
            _shares.update { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
        }
    }

    override suspend fun createCollectionShare(
        params: fr.passerelle.client.core.domain.model.CreateCollectionShareParams,
    ): Resource<ShareLink> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/shares/collection") {
                contentType(ContentType.Application.Json)
                setBody(params.toDto())
            }.body<ShareDto>().toDomain()
        }.onSuccess { created ->
            _shares.update { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
        }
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
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/shares/text") {
                contentType(ContentType.Application.Json)
                setBody(
                    CreateTextShareRequestDto(
                        content = content,
                        title = title,
                        isMarkdown = isMarkdown,
                        isEncrypted = isEncrypted,
                        encryptionMode = encryptionMode?.apiValue,
                        encryptionIv = encryptionIv,
                        encryptionSalt = encryptionSalt,
                        customSlug = customSlug,
                        password = password,
                        expiresInSeconds = expiresInSeconds,
                        maxDownloads = maxDownloads,
                    )
                )
            }.body<ShareDto>().toDomain()
        }.onSuccess { created ->
            _shares.update { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
        }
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
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.submitFormWithBinaryData(
                url = "$baseUrl/api/v1/shares/upload",
                formData = formData {
                    append("file", fileBytes, io.ktor.http.Headers.build {
                        append(HttpHeaders.ContentType, mimeType ?: "application/octet-stream")
                        append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
                    })
                    customSlug?.let { append("customSlug", it) }
                    password?.let { append("password", it) }
                    expiresInSeconds?.let { append("expiresInSeconds", it.toString()) }
                    maxDownloads?.let { append("maxDownloads", it.toString()) }
                }
            ).body<ShareDto>().toDomain()
        }.onSuccess { created ->
            _shares.update { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
        }
    }

    override suspend fun getShares(path: String?, activeOnly: Boolean): Resource<List<ShareLink>> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/shares") {
                if (path != null) parameter("path", path)
                parameter("activeOnly", activeOnly)
            }.body<SharesResponseDto>().shares.map { it.toDomain() }
        }.onSuccess { shares ->
            if (path == null && !activeOnly) {
                _shares.value = shares
            }
        }
    }

    override suspend fun updateShare(params: UpdateShareParams): Resource<ShareLink> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.patch("$baseUrl/api/v1/shares/${params.id}") {
                contentType(ContentType.Application.Json)
                setBody(params.toDto())
            }.body<ShareDto>().toDomain()
        }.onSuccess { updated ->
            _shares.update { current ->
                current.map { if (it.id == updated.id) updated else it }
            }
        }
    }

    override suspend fun deleteShare(id: String): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.delete("$baseUrl/api/v1/shares/$id")
            Unit
        }.onSuccess {
            _shares.update { current -> current.filterNot { it.id == id } }
        }
    }

    override suspend fun getShareQrSvg(id: String): Resource<String> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/shares/$id/qr").bodyAsText()
        }
    }
}

internal class RootFolderRepositoryImpl(
    private val httpClient: HttpClient,
    private val serverUrlProvider: ServerUrlProvider,
    private val localCache: LocalKeyValueStore? = null,
) : fr.passerelle.client.core.domain.repository.RootFolderRepository {

    private val _roots = MutableStateFlow<List<fr.passerelle.client.core.domain.model.RootFolder>>(emptyList())

    override fun observeRoots(): StateFlow<List<fr.passerelle.client.core.domain.model.RootFolder>> =
        _roots.asStateFlow()

    override suspend fun getRoots(): Resource<List<fr.passerelle.client.core.domain.model.RootFolder>> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/roots")
                .body<fr.passerelle.client.core.data.remote.dto.RootFoldersResponseDto>()
                .roots
                .map { it.toDomain() }
        }.onSuccess { roots ->
            _roots.value = roots
        }
    }

    override suspend fun addRoot(
        name: String?,
        path: String,
        isReadOnly: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.RootFolder> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/roots") {
                contentType(ContentType.Application.Json)
                setBody(
                    fr.passerelle.client.core.data.remote.dto.CreateRootFolderRequestDto(
                        name = name,
                        path = path,
                        isReadOnly = isReadOnly,
                    )
                )
            }.body<fr.passerelle.client.core.data.remote.dto.RootFolderDto>().toDomain()
        }.onSuccess { created ->
            localCache?.remove(ROOT_DIRECTORY_CACHE_KEY)
            _roots.update { current ->
                current.filterNot { it.id != null && it.id == created.id } + created
            }
        }
    }

    override suspend fun updateRootReadOnly(
        id: String,
        isReadOnly: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.RootFolder> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.patch("$baseUrl/api/v1/roots/$id") {
                contentType(ContentType.Application.Json)
                setBody(
                    fr.passerelle.client.core.data.remote.dto.UpdateRootFolderRequestDto(
                        isReadOnly = isReadOnly,
                    )
                )
            }.body<fr.passerelle.client.core.data.remote.dto.RootFolderDto>().toDomain()
        }.onSuccess { updated ->
            localCache?.remove(ROOT_DIRECTORY_CACHE_KEY)
            _roots.update { current ->
                current.map { if (it.id == updated.id) updated else it }
            }
        }
    }

    override suspend fun deleteRoot(id: String): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.delete("$baseUrl/api/v1/roots/$id")
            Unit
        }.onSuccess {
            localCache?.remove(ROOT_DIRECTORY_CACHE_KEY)
            _roots.update { current -> current.filterNot { it.id == id } }
        }
    }
}

