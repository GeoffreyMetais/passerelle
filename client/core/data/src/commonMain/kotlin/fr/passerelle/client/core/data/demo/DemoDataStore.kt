@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package fr.passerelle.client.core.data.demo

import fr.passerelle.client.core.data.remote.PasserelleJson
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.ApiTokenInfo
import fr.passerelle.client.core.domain.model.ApiTokenScope
import fr.passerelle.client.core.domain.model.AuditEvent
import fr.passerelle.client.core.domain.model.AuditPage
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.Breadcrumb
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
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.model.SearchResult
import fr.passerelle.client.core.domain.model.SecurityPolicy
import fr.passerelle.client.core.domain.model.ShareKind
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.domain.model.StorageCleanupRequest
import fr.passerelle.client.core.domain.model.StorageCleanupResult
import fr.passerelle.client.core.domain.model.StorageStats
import fr.passerelle.client.core.domain.model.TotpSetupData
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
import fr.passerelle.client.core.domain.model.UserSummary
import fr.passerelle.client.core.domain.model.Webhook
import fr.passerelle.client.core.domain.model.WebhookPreset
import fr.passerelle.client.core.domain.model.WebhookTestResult
import fr.passerelle.client.core.platform.LocalKeyValueStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * In-memory reactive store backed by [LocalKeyValueStore] (`localStorage` on Web)
 * powering all mocked repositories in Demo Mode.
 */
internal class DemoDataStore(
    private val keyValueStore: LocalKeyValueStore? = null,
    private val clock: () -> Instant = { Clock.System.now() },
    private val uploadStepDelayMs: Long = 160L,
) : DemoModeController {

    private var state: DemoPersistedState = loadOrSeed()
    private val generatedImages = mutableMapOf<String, ByteArray>()

    private val _resetVersion = MutableStateFlow(0)
    override val resetVersion: StateFlow<Int> = _resetVersion.asStateFlow()

    private val _isAuthenticated = MutableStateFlow(state.isAuthenticated)
    val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()

    private val _currentUser = MutableStateFlow<CurrentUser?>(buildCurrentUser())
    val currentUser: StateFlow<CurrentUser?> = _currentUser.asStateFlow()

    private val _roots = MutableStateFlow(state.roots.map { it.toDomain() })
    val roots: StateFlow<List<RootFolder>> = _roots.asStateFlow()

    private val _shares = MutableStateFlow(state.shares.map { it.toDomain(clock()) })
    val shares: StateFlow<List<ShareLink>> = _shares.asStateFlow()

    private val _fileRequests = MutableStateFlow(state.fileRequests.map { it.toDomain(clock()) })
    val fileRequests: StateFlow<List<FileRequest>> = _fileRequests.asStateFlow()

    private val _users = MutableStateFlow(state.users.map { it.toDomain() })
    val users: StateFlow<List<UserAccount>> = _users.asStateFlow()

    private val _invites = MutableStateFlow(state.invites.map { it.toDomain() })
    val invites: StateFlow<List<UserInvite>> = _invites.asStateFlow()

    private val _twoFactorStatus = MutableStateFlow<TwoFactorStatus?>(buildTwoFactorStatus())
    val twoFactorStatus: StateFlow<TwoFactorStatus?> = _twoFactorStatus.asStateFlow()

    private val _securityPolicy = MutableStateFlow<SecurityPolicy?>(SecurityPolicy(state.globalRequireTwoFactor))
    val securityPolicy: StateFlow<SecurityPolicy?> = _securityPolicy.asStateFlow()

    private val _webhooks = MutableStateFlow(state.webhooks.map { it.toDomain() })
    val webhooks: StateFlow<List<Webhook>> = _webhooks.asStateFlow()

    private val _apiTokens = MutableStateFlow(state.apiTokens.map { it.toDomain() })
    val apiTokens: StateFlow<List<ApiTokenInfo>> = _apiTokens.asStateFlow()

    private fun loadOrSeed(): DemoPersistedState {
        val raw = keyValueStore?.getString(STORAGE_KEY)
        if (!raw.isNullOrBlank()) {
            val decoded = runCatching { PasserelleJson.decodeFromString<DemoPersistedState>(raw) }.getOrNull()
            if (decoded != null && decoded.roots.isNotEmpty()) {
                return decoded
            }
        }
        return DemoSeedData.createInitialState(clock())
    }

    private fun persistAndSync(next: DemoPersistedState) {
        state = next
        try {
            keyValueStore?.putString(STORAGE_KEY, PasserelleJson.encodeToString(next))
        } catch (_: Throwable) {
            // Ignore local storage quota or serialization errors in demo mode
        }
        val now = clock()
        _isAuthenticated.value = next.isAuthenticated
        _currentUser.value = buildCurrentUser()
        _roots.value = next.roots.map { it.toDomain() }
        _shares.value = next.shares.map { it.toDomain(now) }
        _fileRequests.value = next.fileRequests.map { it.toDomain(now) }
        _users.value = next.users.map { it.toDomain() }
        _invites.value = next.invites.map { it.toDomain() }
        _twoFactorStatus.value = buildTwoFactorStatus()
        _securityPolicy.value = SecurityPolicy(next.globalRequireTwoFactor)
        _webhooks.value = next.webhooks.map { it.toDomain() }
        _apiTokens.value = next.apiTokens.map { it.toDomain() }
    }

    private fun nextId(prefix: String): Pair<String, Long> {
        val id = state.nextId
        return "$prefix-$id" to (id + 1L)
    }

    private fun appendAudit(
        current: DemoPersistedState,
        eventType: String,
        summary: String,
        targetType: String? = null,
        targetId: String? = null,
    ): DemoPersistedState {
        val id = current.nextId
        val event = DemoAuditEventDto(
            id = "aud-$id",
            createdAtEpochMs = clock().toEpochMilliseconds(),
            eventType = eventType,
            actorUserId = "user-demo",
            actorUsername = "demo",
            targetType = targetType,
            targetId = targetId,
            summary = summary,
            ipRedacted = "198.51.100.x",
        )
        return current.copy(
            nextId = id + 1L,
            auditEvents = (listOf(event) + current.auditEvents).take(100),
        )
    }

    override fun resetDemo() {
        try {
            keyValueStore?.remove(STORAGE_KEY)
        } catch (_: Throwable) {
            // Ignore storage removal errors in demo mode
        }
        val fresh = DemoSeedData.createInitialState(clock())
        persistAndSync(fresh)
        _resetVersion.value = _resetVersion.value + 1
    }

    // --- Auth & Sessions ---

    fun login(username: String, deviceName: String): Resource<AuthSession> {
        val cleanName = username.trim().ifEmpty { "demo" }
        val now = clock()
        val sessionId = "sess-${state.nextId}"
        val newSession = DemoSessionDto(
            id = sessionId,
            deviceName = deviceName.ifBlank { "PWA Web (Demo)" },
            createdAtEpochMs = now.toEpochMilliseconds(),
            expiresAtEpochMs = (now + 30.days).toEpochMilliseconds(),
            isCurrent = true,
        )
        val updatedSessions = listOf(newSession) + state.sessions.map { it.copy(isCurrent = false) }
        val next = appendAudit(
            state.copy(
                nextId = state.nextId + 1L,
                isAuthenticated = true,
                sessions = updatedSessions,
            ),
            eventType = "auth.login",
            summary = "Signed in as $cleanName in Demo Mode",
        )
        persistAndSync(next)
        return Resource.Success(
            AuthSession(
                accessToken = "demo-access-token",
                refreshToken = "demo-refresh-token",
                expiresInSeconds = 3600L,
                publicBaseUrl = DemoSeedData.PUBLIC_BASE_URL,
                user = UserSummary(id = "user-demo", username = "demo", role = UserRole.ADMIN),
            ),
        )
    }

    fun logout(): Resource<Unit> {
        persistAndSync(state.copy(isAuthenticated = false))
        return Resource.Success(Unit)
    }

    fun refreshCurrentUser(): Resource<CurrentUser> {
        val user = buildCurrentUser() ?: return Resource.Error(AppError.Unauthorized)
        _currentUser.value = user
        return Resource.Success(user)
    }

    fun getSessions(): Resource<List<UserSessionInfo>> =
        Resource.Success(state.sessions.map { it.toDomain() })

    fun revokeSession(sessionId: String): Resource<Unit> {
        val remaining = state.sessions.filterNot { it.id == sessionId }
        persistAndSync(state.copy(sessions = remaining))
        return Resource.Success(Unit)
    }

    fun revokeOtherSessions(): Resource<Unit> {
        val remaining = state.sessions.filter { it.isCurrent }
        persistAndSync(state.copy(sessions = remaining))
        return Resource.Success(Unit)
    }

    private fun buildCurrentUser(): CurrentUser? {
        if (!state.isAuthenticated) return null
        val admin = state.users.firstOrNull { it.role == "admin" } ?: state.users.firstOrNull()
        val permissions = state.roots.map { UserRootPermission(it.name, !it.isReadOnly) }
        return CurrentUser(
            id = admin?.id ?: "user-demo",
            username = admin?.username ?: "demo",
            role = UserRole.ADMIN,
            rootPermissions = permissions,
            createdAt = Instant.fromEpochMilliseconds(admin?.createdAtEpochMs ?: clock().toEpochMilliseconds()),
            twoFactorEnabled = state.totpEnabled,
            totpEnabled = state.totpEnabled,
            securityKeyCount = 0,
            recoveryCodesRemaining = state.recoveryCodesRemaining,
            requireTwoFactor = admin?.requireTwoFactor ?: false,
            twoFactorEnforced = state.globalRequireTwoFactor || (admin?.requireTwoFactor ?: false),
        )
    }

    private fun buildTwoFactorStatus(): TwoFactorStatus = TwoFactorStatus(
        twoFactorEnabled = state.totpEnabled,
        totpEnabled = state.totpEnabled,
        recoveryCodesRemaining = state.recoveryCodesRemaining,
        requireTwoFactor = false,
        globalRequireTwoFactor = state.globalRequireTwoFactor,
        securityKeys = emptyList(),
    )

    // --- Virtual Filesystem ---

    private fun normalizePath(path: String): String = path.trim().trim('/')

    private fun rootForPath(normalizedPath: String): DemoRootDto? {
        if (normalizedPath.isEmpty()) return null
        val rootName = normalizedPath.substringBefore('/')
        return state.roots.firstOrNull { it.name == rootName }
    }

    private fun isPathWritable(normalizedPath: String): Boolean {
        if (normalizedPath.isEmpty()) return false
        val root = rootForPath(normalizedPath) ?: return false
        return !root.isReadOnly
    }

    private fun activeShareCountFor(path: String, now: Instant): Int =
        state.shares.count { it.relativePath == path && it.isActiveAt(now) }

    private fun buildBreadcrumbs(normalizedPath: String): List<Breadcrumb> {
        if (normalizedPath.isEmpty()) return emptyList()
        val parts = normalizedPath.split('/').filter { it.isNotEmpty() }
        val result = mutableListOf<Breadcrumb>()
        var acc = ""
        for (part in parts) {
            acc = if (acc.isEmpty()) part else "$acc/$part"
            result.add(Breadcrumb(name = part, path = acc))
        }
        return result
    }

    private fun sortEntries(
        entries: List<FileItem>,
        sortBy: SortOption,
        sortOrder: SortDirection,
    ): List<FileItem> {
        val comparator = Comparator<FileItem> { a, b ->
            if (a.isDirectory != b.isDirectory) {
                return@Comparator if (a.isDirectory) -1 else 1
            }
            val cmp = when (sortBy) {
                SortOption.NAME -> a.name.lowercase().compareTo(b.name.lowercase())
                SortOption.SIZE -> (a.sizeBytes ?: 0L).compareTo(b.sizeBytes ?: 0L)
                SortOption.MODIFIED_AT -> a.modifiedAt.compareTo(b.modifiedAt)
            }
            if (sortOrder == SortDirection.DESC) -cmp else cmp
        }
        return entries.sortedWith(comparator)
    }

    fun browse(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Boolean,
    ): Resource<DirectoryContent> {
        val normalized = normalizePath(path)
        val now = clock()
        if (normalized.isEmpty()) {
            val rootItems = state.roots.map { root ->
                FileItem(
                    name = root.name,
                    path = root.name,
                    isDirectory = true,
                    sizeBytes = null,
                    modifiedAt = Instant.fromEpochMilliseconds(root.createdAtEpochMs ?: now.toEpochMilliseconds()),
                    mimeType = null,
                    hasThumbnail = false,
                    activeShareCount = activeShareCountFor(root.name, now),
                    isWritable = !root.isReadOnly,
                )
            }
            return Resource.Success(
                DirectoryContent(
                    currentPath = "",
                    parentPath = null,
                    breadcrumbs = emptyList(),
                    entries = sortEntries(rootItems, sortBy, sortOrder),
                    isWritable = false,
                ),
            )
        }

        val root = rootForPath(normalized) ?: return Resource.Error(AppError.NotFound)
        val isRootItself = normalized == root.name
        if (!isRootItself) {
            val dirNode = state.nodes.firstOrNull { it.path == normalized && it.isDirectory }
                ?: return Resource.Error(AppError.NotFound)
            check(dirNode.isDirectory)
        }

        val prefix = "$normalized/"
        val children = state.nodes.filter { node ->
            node.path.startsWith(prefix) && !node.path.removePrefix(prefix).contains('/')
        }.filter { node ->
            val name = node.path.substringAfterLast('/')
            showHidden || !name.startsWith('.')
        }.map { node ->
            node.toFileItem(
                activeShareCount = activeShareCountFor(node.path, now),
                isWritable = !root.isReadOnly,
            )
        }

        val parentPath = if (normalized.contains('/')) normalized.substringBeforeLast('/') else ""
        return Resource.Success(
            DirectoryContent(
                currentPath = normalized,
                parentPath = parentPath,
                breadcrumbs = buildBreadcrumbs(normalized),
                entries = sortEntries(children, sortBy, sortOrder),
                isWritable = !root.isReadOnly,
            ),
        )
    }

    fun search(
        query: String,
        path: String,
        showHidden: Boolean,
        category: FileCategory?,
        sortBy: SortOption,
        sortOrder: SortDirection,
        limit: Int?,
    ): Resource<SearchResult> {
        val normalizedScope = normalizePath(path)
        val q = query.trim().lowercase()
        val now = clock()
        val matched = state.nodes.filter { node ->
            val inScope = normalizedScope.isEmpty() ||
                node.path.startsWith("$normalizedScope/")
            val name = node.path.substringAfterLast('/')
            val hiddenOk = showHidden || !name.startsWith('.')
            val queryOk = q.isEmpty() || name.lowercase().contains(q) || node.path.lowercase().contains(q)
            val categoryOk = category == null || matchesCategory(node, category)
            inScope && hiddenOk && queryOk && categoryOk
        }.map { node ->
            node.toFileItem(
                activeShareCount = activeShareCountFor(node.path, now),
                isWritable = isPathWritable(node.path),
            )
        }
        val sorted = sortEntries(matched, sortBy, sortOrder)
        val limited = if (limit != null && sorted.size > limit) sorted.take(limit) else sorted
        return Resource.Success(
            SearchResult(
                query = query,
                entries = limited,
                totalCount = sorted.size,
                truncated = limited.size < sorted.size,
            ),
        )
    }

    private fun matchesCategory(node: DemoNodeDto, category: FileCategory): Boolean {
        if (category == FileCategory.FOLDER) return node.isDirectory
        if (node.isDirectory) return false
        val mime = node.mimeType?.lowercase().orEmpty()
        val ext = node.path.substringAfterLast('.', "").lowercase()
        return when (category) {
            FileCategory.FOLDER -> false
            FileCategory.IMAGE -> mime.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp", "gif")
            FileCategory.VIDEO -> mime.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "mov")
            FileCategory.AUDIO -> mime.startsWith("audio/") || ext in setOf("mp3", "wav", "flac", "ogg")
            FileCategory.ARCHIVE -> ext in setOf("zip", "gz", "tar", "7z", "rar") || mime.contains("zip") || mime.contains("gzip")
            FileCategory.DOCUMENT -> mime.startsWith("text/") || mime == "application/pdf" || ext in setOf("md", "txt", "pdf", "csv", "yml", "yaml", "json")
        }
    }

    fun getFileBytes(path: String): Resource<ByteArray> {
        val normalized = normalizePath(path)
        val node = state.nodes.firstOrNull { it.path == normalized && !it.isDirectory }
            ?: return Resource.Error(AppError.NotFound)

        node.base64Bytes?.let { b64 ->
            return runCatching { Base64.decode(b64) }
                .fold(onSuccess = { Resource.Success(it) }, onFailure = { Resource.Error(AppError.NotFound) })
        }
        node.sceneKey?.let { key ->
            val bytes = generatedImages.getOrPut(key) {
                val scene = DemoImageGenerator.Scene.entries.firstOrNull { it.name == key }
                    ?: DemoImageGenerator.Scene.ALPS
                DemoImageGenerator.generatePng(scene)
            }
            return Resource.Success(bytes)
        }
        node.textContent?.let { text ->
            return Resource.Success(text.encodeToByteArray())
        }
        return Resource.Error(AppError.NotFound)
    }

    fun getDirectDownloadUrl(path: String): Resource<String> {
        val normalized = normalizePath(path)
        val node = state.nodes.firstOrNull { it.path == normalized }
            ?: return Resource.Error(AppError.NotFound)
        if (!node.isDirectory) {
            val bytesRes = getFileBytes(normalized)
            if (bytesRes is Resource.Success) {
                val mime = node.mimeType ?: "application/octet-stream"
                val encoded = Base64.encode(bytesRes.data)
                return Resource.Success("data:$mime;base64,$encoded")
            }
        }
        return Resource.Success("${DemoSeedData.PUBLIC_BASE_URL}/d/$normalized")
    }

    fun readTextFile(path: String): Resource<FileTextContent> {
        val normalized = normalizePath(path)
        val node = state.nodes.firstOrNull { it.path == normalized && !it.isDirectory }
            ?: return Resource.Error(AppError.NotFound)
        val content = node.textContent
            ?: node.base64Bytes?.let { runCatching { Base64.decode(it).decodeToString() }.getOrNull() }
            ?: return Resource.Error(AppError.ValidationError("file", "Preview is unavailable for binary demo files."))
        return Resource.Success(
            FileTextContent(
                path = node.path,
                name = node.path.substringAfterLast('/'),
                content = content,
                sizeBytes = content.encodeToByteArray().size.toLong(),
                modifiedAt = Instant.fromEpochMilliseconds(node.modifiedAtEpochMs),
                isWritable = isPathWritable(node.path),
            ),
        )
    }

    fun writeTextFile(path: String, content: String): Resource<FileItem> {
        val normalized = normalizePath(path)
        if (!isPathWritable(normalized)) return Resource.Error(AppError.Forbidden)
        val idx = state.nodes.indexOfFirst { it.path == normalized && !it.isDirectory }
        if (idx == -1) return Resource.Error(AppError.NotFound)
        val now = clock()
        val updated = state.nodes[idx].copy(
            textContent = content,
            sizeBytes = content.encodeToByteArray().size.toLong(),
            modifiedAtEpochMs = now.toEpochMilliseconds(),
        )
        val updatedNodes = state.nodes.toMutableList().also { it[idx] = updated }
        persistAndSync(state.copy(nodes = updatedNodes))
        return Resource.Success(
            updated.toFileItem(
                activeShareCount = activeShareCountFor(updated.path, now),
                isWritable = true,
            ),
        )
    }

    fun createDirectory(parentPath: String, name: String): Resource<FileItem> {
        val cleanParent = normalizePath(parentPath)
        val cleanName = name.trim().trim('/')
        if (cleanName.isEmpty() || cleanName.contains('/')) {
            return Resource.Error(AppError.ValidationError("name", "Invalid folder name"))
        }
        if (!isPathWritable(cleanParent)) return Resource.Error(AppError.Forbidden)
        val fullPath = "$cleanParent/$cleanName"
        if (state.nodes.any { it.path.equals(fullPath, ignoreCase = true) }) {
            return Resource.Error(AppError.AlreadyExists("A file or folder named '$cleanName' already exists."))
        }
        val now = clock()
        val newNode = DemoNodeDto(
            path = fullPath,
            isDirectory = true,
            modifiedAtEpochMs = now.toEpochMilliseconds(),
        )
        persistAndSync(state.copy(nodes = state.nodes + newNode))
        return Resource.Success(newNode.toFileItem(activeShareCount = 0, isWritable = true))
    }

    suspend fun uploadFiles(
        destinationDir: String,
        files: List<UploadFilePayload>,
        overwrite: Boolean,
        onProgress: (UploadProgress) -> Unit,
    ): Resource<List<FileItem>> {
        val cleanDir = normalizePath(destinationDir)
        if (!isPathWritable(cleanDir)) return Resource.Error(AppError.Forbidden)
        if (files.isEmpty()) return Resource.Success(emptyList())

        val totalBytes = files.sumOf { it.bytes.size.toLong().coerceAtLeast(1L) }
        if (!overwrite) {
            val conflict = files.firstOrNull { payload ->
                val target = "$cleanDir/${payload.name.trim()}"
                state.nodes.any { it.path == target }
            }
            if (conflict != null) {
                return Resource.Error(AppError.AlreadyExists("File '${conflict.name}' already exists."))
            }
        }

        val now = clock()
        var completedBytes = 0L
        val createdItems = mutableListOf<FileItem>()
        val updatedNodes = state.nodes.toMutableList()

        files.forEachIndexed { index, payload ->
            val fileSize = payload.bytes.size.toLong().coerceAtLeast(1L)
            val steps = 3
            for (step in 1..steps) {
                val stepBytes = (fileSize * step) / steps
                onProgress(
                    UploadProgress(
                        completedFiles = if (step == steps) index + 1 else index,
                        totalFiles = files.size,
                        currentFileName = payload.name,
                        bytesSent = (completedBytes + stepBytes).coerceAtMost(totalBytes),
                        totalBytes = totalBytes,
                    ),
                )
                if (uploadStepDelayMs > 0L) {
                    delay(uploadStepDelayMs)
                }
            }
            completedBytes += fileSize

            val targetPath = "$cleanDir/${payload.name.trim()}"
            val inferredMime = payload.mimeType?.takeIf { it.isNotBlank() } ?: inferMimeType(payload.name)
            val isText = inferredMime.startsWith("text/") ||
                inferredMime == "application/json" ||
                payload.name.substringAfterLast('.', "").lowercase() in setOf("md", "txt", "csv", "yml", "yaml", "json", "xml")
            val isImage = inferredMime.startsWith("image/")
            val textContent = if (isText && payload.bytes.size <= 256_000) {
                runCatching { payload.bytes.decodeToString() }.getOrNull()
            } else {
                null
            }
            val b64Bytes = if (isImage && payload.bytes.size <= 512_000) {
                Base64.encode(payload.bytes)
            } else {
                null
            }

            val node = DemoNodeDto(
                path = targetPath,
                isDirectory = false,
                sizeBytes = payload.bytes.size.toLong(),
                modifiedAtEpochMs = now.toEpochMilliseconds(),
                mimeType = inferredMime,
                hasThumbnail = isImage && b64Bytes != null,
                textContent = textContent,
                base64Bytes = b64Bytes,
            )
            updatedNodes.removeAll { it.path == targetPath }
            updatedNodes.add(node)
            createdItems.add(
                node.toFileItem(
                    activeShareCount = activeShareCountFor(targetPath, now),
                    isWritable = true,
                ),
            )
        }

        val next = appendAudit(
            state.copy(nodes = updatedNodes),
            eventType = "file.uploaded",
            summary = "Uploaded ${files.size} file(s) to $cleanDir",
            targetType = "folder",
            targetId = cleanDir,
        )
        persistAndSync(next)
        return Resource.Success(createdItems)
    }

    fun renameFile(path: String, newName: String, overwrite: Boolean): Resource<FileRenameResult> {
        val normalized = normalizePath(path)
        val cleanName = newName.trim().trim('/')
        if (cleanName.isEmpty() || cleanName.contains('/')) {
            return Resource.Error(AppError.ValidationError("name", "Invalid name"))
        }
        if (!isPathWritable(normalized)) return Resource.Error(AppError.Forbidden)
        val target = state.nodes.firstOrNull { it.path == normalized }
            ?: return Resource.Error(AppError.NotFound)

        val parent = normalized.substringBeforeLast('/', "")
        val newPath = if (parent.isEmpty()) cleanName else "$parent/$cleanName"
        if (newPath != normalized && !overwrite && state.nodes.any { it.path == newPath }) {
            return Resource.Error(AppError.AlreadyExists("'$cleanName' already exists."))
        }

        val now = clock()
        val updatedNodes = state.nodes
            .filterNot { overwrite && newPath != normalized && (it.path == newPath || it.path.startsWith("$newPath/")) }
            .map { node ->
                when {
                    node.path == normalized -> node.copy(
                        path = newPath,
                        modifiedAtEpochMs = now.toEpochMilliseconds(),
                    )
                    node.path.startsWith("$normalized/") -> node.copy(
                        path = newPath + node.path.removePrefix(normalized),
                    )
                    else -> node
                }
            }

        var updatedSharesCount = 0L
        val updatedShares = state.shares.map { share ->
            when {
                share.relativePath == normalized -> {
                    updatedSharesCount++
                    share.copy(relativePath = newPath, targetName = cleanName)
                }
                share.relativePath.startsWith("$normalized/") -> {
                    updatedSharesCount++
                    share.copy(relativePath = newPath + share.relativePath.removePrefix(normalized))
                }
                else -> share
            }
        }

        persistAndSync(state.copy(nodes = updatedNodes, shares = updatedShares))
        val renamedNode = updatedNodes.first { it.path == newPath }
        return Resource.Success(
            FileRenameResult(
                entry = renamedNode.toFileItem(
                    activeShareCount = activeShareCountFor(newPath, now),
                    isWritable = true,
                ),
                updatedShareCount = updatedSharesCount,
            ),
        )
    }

    fun previewDelete(paths: List<String>): Resource<FileDeletePreview> {
        val normalized = paths.map(::normalizePath)
        val now = clock()
        val affected = state.shares.count { share ->
            share.isActiveAt(now) && normalized.any { p ->
                share.relativePath == p || share.relativePath.startsWith("$p/")
            }
        }
        return Resource.Success(FileDeletePreview(affectedShareCount = affected.toLong()))
    }

    fun deleteFiles(paths: List<String>): Resource<FileDeleteResult> {
        val normalized = paths.map(::normalizePath)
        if (normalized.any { !isPathWritable(it) }) {
            return Resource.Error(AppError.Forbidden)
        }
        val toRemove = state.nodes.filter { node ->
            normalized.any { p -> node.path == p || node.path.startsWith("$p/") }
        }
        if (toRemove.isEmpty()) return Resource.Error(AppError.NotFound)

        val remainingNodes = state.nodes.filterNot { node ->
            normalized.any { p -> node.path == p || node.path.startsWith("$p/") }
        }
        val now = clock()
        var revoked = 0L
        val updatedShares = state.shares.map { share ->
            val impacted = share.isActiveAt(now) && normalized.any { p ->
                share.relativePath == p || share.relativePath.startsWith("$p/")
            }
            if (impacted) {
                revoked++
                share.copy(isRevoked = true)
            } else {
                share
            }
        }

        val next = appendAudit(
            state.copy(nodes = remainingNodes, shares = updatedShares),
            eventType = "file.deleted",
            summary = "Deleted ${normalized.size} item(s) in Demo Mode",
        )
        persistAndSync(next)
        return Resource.Success(
            FileDeleteResult(
                deletedCount = normalized.size.toLong(),
                revokedShareCount = revoked,
            ),
        )
    }

    fun copyFiles(paths: List<String>, destinationDir: String, overwrite: Boolean): Resource<List<FileItem>> {
        val dest = normalizePath(destinationDir)
        if (!isPathWritable(dest)) return Resource.Error(AppError.Forbidden)
        val normalized = paths.map(::normalizePath)
        val now = clock()
        val updatedNodes = state.nodes.toMutableList()
        val created = mutableListOf<FileItem>()

        for (src in normalized) {
            val srcNode = state.nodes.firstOrNull { it.path == src } ?: return Resource.Error(AppError.NotFound)
            val name = src.substringAfterLast('/')
            val targetPath = "$dest/$name"
            if (!overwrite && updatedNodes.any { it.path == targetPath }) {
                return Resource.Error(AppError.AlreadyExists("'$name' already exists in destination."))
            }
            if (overwrite) {
                updatedNodes.removeAll { it.path == targetPath || it.path.startsWith("$targetPath/") }
            }
            val copiedTop = srcNode.copy(path = targetPath, modifiedAtEpochMs = now.toEpochMilliseconds())
            updatedNodes.add(copiedTop)
            created.add(copiedTop.toFileItem(activeShareCount = 0, isWritable = true))
            if (srcNode.isDirectory) {
                state.nodes.filter { it.path.startsWith("$src/") }.forEach { child ->
                    updatedNodes.add(child.copy(path = targetPath + child.path.removePrefix(src)))
                }
            }
        }

        persistAndSync(state.copy(nodes = updatedNodes))
        return Resource.Success(created)
    }

    fun moveFiles(paths: List<String>, destinationDir: String, overwrite: Boolean): Resource<FileMoveResult> {
        val dest = normalizePath(destinationDir)
        if (!isPathWritable(dest)) return Resource.Error(AppError.Forbidden)
        val normalized = paths.map(::normalizePath)
        if (normalized.any { !isPathWritable(it) }) return Resource.Error(AppError.Forbidden)

        val now = clock()
        var currentNodes = state.nodes
        var currentShares = state.shares
        var updatedShareCount = 0L
        val movedItems = mutableListOf<FileItem>()

        for (src in normalized) {
            val srcNode = currentNodes.firstOrNull { it.path == src } ?: return Resource.Error(AppError.NotFound)
            val name = src.substringAfterLast('/')
            val targetPath = "$dest/$name"
            if (targetPath == src) continue
            if (!overwrite && currentNodes.any { it.path == targetPath }) {
                return Resource.Error(AppError.AlreadyExists("'$name' already exists in destination."))
            }
            currentNodes = currentNodes
                .filterNot { overwrite && (it.path == targetPath || it.path.startsWith("$targetPath/")) }
                .map { node ->
                    when {
                        node.path == src -> node.copy(path = targetPath, modifiedAtEpochMs = now.toEpochMilliseconds())
                        node.path.startsWith("$src/") -> node.copy(path = targetPath + node.path.removePrefix(src))
                        else -> node
                    }
                }
            currentShares = currentShares.map { share ->
                when {
                    share.relativePath == src -> {
                        updatedShareCount++
                        share.copy(relativePath = targetPath)
                    }
                    share.relativePath.startsWith("$src/") -> {
                        updatedShareCount++
                        share.copy(relativePath = targetPath + share.relativePath.removePrefix(src))
                    }
                    else -> share
                }
            }
            val moved = currentNodes.first { it.path == targetPath }
            movedItems.add(
                moved.toFileItem(
                    activeShareCount = activeShareCountFor(targetPath, now),
                    isWritable = true,
                ),
            )
        }

        persistAndSync(state.copy(nodes = currentNodes, shares = currentShares))
        return Resource.Success(FileMoveResult(entries = movedItems, updatedShareCount = updatedShareCount))
    }

    // --- Shares ---

    fun getShares(path: String?, activeOnly: Boolean): Resource<List<ShareLink>> {
        val now = clock()
        val normalizedPath = path?.let(::normalizePath)?.takeIf { it.isNotEmpty() }
        val filtered = state.shares.map { it.toDomain(now) }.filter { share ->
            val pathOk = normalizedPath == null || share.relativePath == normalizedPath
            val activeOk = !activeOnly || share.isActive
            pathOk && activeOk
        }
        return Resource.Success(filtered)
    }

    fun createShare(params: CreateShareParams): Resource<ShareLink> {
        val normalized = normalizePath(params.relativePath)
        val root = state.roots.firstOrNull { it.name == normalized }
        val node = state.nodes.firstOrNull { it.path == normalized }
        if (root == null && node == null) return Resource.Error(AppError.NotFound)

        val slug = sanitizeSlug(params.customSlug) ?: "share-${state.nextId}"
        if (state.shares.any { it.slug.equals(slug, ignoreCase = true) }) {
            return Resource.Error(AppError.SlugAlreadyExists)
        }
        val now = clock()
        val (id, nextId) = nextId("share")
        val targetName = normalized.substringAfterLast('/')
        val dto = DemoShareDto(
            id = id,
            slug = slug,
            targetName = targetName,
            relativePath = normalized,
            isDirectory = root != null || (node?.isDirectory == true),
            kind = ShareKind.FILE.apiValue,
            allowFolderBrowse = params.allowFolderBrowse,
            fileSizeBytes = node?.sizeBytes,
            mimeType = node?.mimeType,
            hasPassword = !params.password.isNullOrBlank(),
            expiresAtEpochMs = params.expiresInSeconds?.let { (now + it.seconds).toEpochMilliseconds() },
            maxDownloads = params.maxDownloads,
            createdAtEpochMs = now.toEpochMilliseconds(),
        )
        val next = appendAudit(
            state.copy(nextId = nextId, shares = listOf(dto) + state.shares),
            eventType = "share.created",
            summary = "Shared $normalized as /$slug",
            targetType = "share",
            targetId = slug,
        )
        persistAndSync(next)
        return Resource.Success(dto.toDomain(now))
    }

    fun createCollectionShare(params: CreateCollectionShareParams): Resource<ShareLink> {
        if (params.paths.isEmpty()) return Resource.Error(AppError.ValidationError("paths", "Select at least one item."))
        val slug = sanitizeSlug(params.customSlug) ?: "col-${state.nextId}"
        if (state.shares.any { it.slug.equals(slug, ignoreCase = true) }) {
            return Resource.Error(AppError.SlugAlreadyExists)
        }
        val now = clock()
        val (id, nextId) = nextId("share")
        val title = params.title?.trim()?.takeIf { it.isNotEmpty() } ?: "Collection (${params.paths.size})"
        val dto = DemoShareDto(
            id = id,
            slug = slug,
            targetName = title,
            relativePath = normalizePath(params.paths.first()),
            isDirectory = false,
            kind = ShareKind.COLLECTION.apiValue,
            collectionItemCount = params.paths.size,
            hasPassword = !params.password.isNullOrBlank(),
            expiresAtEpochMs = params.expiresInSeconds?.let { (now + it.seconds).toEpochMilliseconds() },
            maxDownloads = params.maxDownloads,
            createdAtEpochMs = now.toEpochMilliseconds(),
        )
        val next = appendAudit(
            state.copy(nextId = nextId, shares = listOf(dto) + state.shares),
            eventType = "share.created",
            summary = "Created collection '$title' (${params.paths.size} items)",
            targetType = "share",
            targetId = slug,
        )
        persistAndSync(next)
        return Resource.Success(dto.toDomain(now))
    }

    fun createTextShare(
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
    ): Resource<ShareLink> {
        val slug = sanitizeSlug(customSlug) ?: "note-${state.nextId}"
        if (state.shares.any { it.slug.equals(slug, ignoreCase = true) }) {
            return Resource.Error(AppError.SlugAlreadyExists)
        }
        val now = clock()
        val (id, nextId) = nextId("share")
        val displayName = title?.trim()?.takeIf { it.isNotEmpty() } ?: "Secret note"
        val dto = DemoShareDto(
            id = id,
            slug = slug,
            targetName = displayName,
            relativePath = "",
            isDirectory = false,
            kind = ShareKind.TEXT.apiValue,
            fileSizeBytes = content.encodeToByteArray().size.toLong(),
            mimeType = if (isMarkdown) "text/markdown" else "text/plain",
            isMarkdown = isMarkdown,
            isEncrypted = isEncrypted,
            encryptionMode = encryptionMode?.apiValue,
            encryptionIv = encryptionIv,
            encryptionSalt = encryptionSalt,
            hasPassword = !password.isNullOrBlank(),
            expiresAtEpochMs = expiresInSeconds?.let { (now + it.seconds).toEpochMilliseconds() },
            maxDownloads = maxDownloads?.toInt(),
            createdAtEpochMs = now.toEpochMilliseconds(),
        )
        val next = appendAudit(
            state.copy(nextId = nextId, shares = listOf(dto) + state.shares),
            eventType = "share.created",
            summary = "Created text share '$displayName' (/$slug)",
            targetType = "share",
            targetId = slug,
        )
        persistAndSync(next)
        return Resource.Success(dto.toDomain(now))
    }

    fun uploadAndShareFile(
        fileName: String,
        mimeType: String?,
        fileBytes: ByteArray,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Long?,
        maxDownloads: Long?,
    ): Resource<ShareLink> {
        val slug = sanitizeSlug(customSlug) ?: "up-${state.nextId}"
        if (state.shares.any { it.slug.equals(slug, ignoreCase = true) }) {
            return Resource.Error(AppError.SlugAlreadyExists)
        }
        val now = clock()
        val (id, nextId) = nextId("share")
        val dto = DemoShareDto(
            id = id,
            slug = slug,
            targetName = fileName.trim().ifEmpty { "uploaded-file" },
            relativePath = "",
            isDirectory = false,
            kind = ShareKind.UPLOADED_FILE.apiValue,
            fileSizeBytes = fileBytes.size.toLong(),
            mimeType = mimeType ?: inferMimeType(fileName),
            hasPassword = !password.isNullOrBlank(),
            expiresAtEpochMs = expiresInSeconds?.let { (now + it.seconds).toEpochMilliseconds() },
            maxDownloads = maxDownloads?.toInt(),
            createdAtEpochMs = now.toEpochMilliseconds(),
        )
        val next = appendAudit(
            state.copy(nextId = nextId, shares = listOf(dto) + state.shares),
            eventType = "share.created",
            summary = "Uploaded and shared ${dto.targetName} (/$slug)",
            targetType = "share",
            targetId = slug,
        )
        persistAndSync(next)
        return Resource.Success(dto.toDomain(now))
    }

    fun updateShare(params: UpdateShareParams): Resource<ShareLink> {
        val idx = state.shares.indexOfFirst { it.id == params.id }
        if (idx == -1) return Resource.Error(AppError.NotFound)
        val existing = state.shares[idx]
        val requestedExpiresAt = params.expiresAt
        val updated = existing.copy(
            isRevoked = params.isRevoked ?: existing.isRevoked,
            expiresAtEpochMs = when {
                params.clearExpiration -> null
                requestedExpiresAt != null -> requestedExpiresAt.toEpochMilliseconds()
                else -> existing.expiresAtEpochMs
            },
            maxDownloads = when {
                params.clearMaxDownloads -> null
                params.maxDownloads != null -> params.maxDownloads
                else -> existing.maxDownloads
            },
            hasPassword = when {
                params.clearPassword -> false
                !params.newPassword.isNullOrBlank() -> true
                else -> existing.hasPassword
            },
            allowFolderBrowse = params.allowFolderBrowse ?: existing.allowFolderBrowse,
        )
        val list = state.shares.toMutableList().also { it[idx] = updated }
        persistAndSync(state.copy(shares = list))
        return Resource.Success(updated.toDomain(clock()))
    }

    fun deleteShare(id: String): Resource<Unit> {
        val remaining = state.shares.filterNot { it.id == id }
        persistAndSync(state.copy(shares = remaining))
        return Resource.Success(Unit)
    }

    fun getShareQrSvg(id: String): Resource<String> {
        val share = state.shares.firstOrNull { it.id == id } ?: return Resource.Error(AppError.NotFound)
        return Resource.Success(DemoQrGenerator.generateSvg("${DemoSeedData.PUBLIC_BASE_URL}/${share.slug}"))
    }

    // --- Root Folders ---

    fun addRoot(name: String?, path: String, isReadOnly: Boolean): Resource<RootFolder> {
        val cleanPath = path.trim().ifEmpty { return Resource.Error(AppError.ValidationError("path", "Path is required")) }
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
            ?: cleanPath.trimEnd('/').substringAfterLast('/').ifEmpty { "root-${state.nextId}" }
        if (state.roots.any { it.name.equals(cleanName, ignoreCase = true) }) {
            return Resource.Error(AppError.AlreadyExists("Root '$cleanName' already exists."))
        }
        val (id, nextId) = nextId("root")
        val now = clock()
        val dto = DemoRootDto(
            id = id,
            name = cleanName,
            path = cleanPath,
            isStatic = false,
            createdAtEpochMs = now.toEpochMilliseconds(),
            isReadOnly = isReadOnly,
            isOsReadOnly = false,
        )
        persistAndSync(state.copy(nextId = nextId, roots = state.roots + dto))
        return Resource.Success(dto.toDomain())
    }

    fun updateRootReadOnly(id: String, isReadOnly: Boolean): Resource<RootFolder> {
        val idx = state.roots.indexOfFirst { it.id == id }
        if (idx == -1) return Resource.Error(AppError.NotFound)
        val updated = state.roots[idx].copy(isReadOnly = isReadOnly)
        val list = state.roots.toMutableList().also { it[idx] = updated }
        persistAndSync(state.copy(roots = list))
        return Resource.Success(updated.toDomain())
    }

    fun deleteRoot(id: String): Resource<Unit> {
        val target = state.roots.firstOrNull { it.id == id } ?: return Resource.Error(AppError.NotFound)
        if (target.isStatic) return Resource.Error(AppError.Forbidden)
        val remainingRoots = state.roots.filterNot { it.id == id }
        val remainingNodes = state.nodes.filterNot { it.path == target.name || it.path.startsWith("${target.name}/") }
        persistAndSync(state.copy(roots = remainingRoots, nodes = remainingNodes))
        return Resource.Success(Unit)
    }

    // --- File Requests ---

    fun createFileRequest(params: CreateFileRequestParams): Resource<FileRequest> {
        val slug = sanitizeSlug(params.customSlug) ?: "req-${state.nextId}"
        if (state.fileRequests.any { it.slug.equals(slug, ignoreCase = true) }) {
            return Resource.Error(AppError.SlugAlreadyExists)
        }
        val (id, nextId) = nextId("req")
        val now = clock()
        val dto = DemoFileRequestDto(
            id = id,
            slug = slug,
            title = params.title.trim().ifEmpty { "File request" },
            description = params.description?.trim()?.takeIf { it.isNotEmpty() },
            destinationPath = normalizePath(params.destinationPath),
            hasPassword = !params.password.isNullOrBlank(),
            expiresAtEpochMs = params.expiresInSeconds?.let { (now + it.seconds).toEpochMilliseconds() },
            maxFiles = params.maxFiles,
            maxFileSizeBytes = params.maxFileSizeBytes,
            maxTotalBytes = params.maxTotalBytes,
            allowedExtensions = params.allowedExtensions,
            createdAtEpochMs = now.toEpochMilliseconds(),
        )
        val next = appendAudit(
            state.copy(nextId = nextId, fileRequests = listOf(dto) + state.fileRequests),
            eventType = "request.created",
            summary = "Created file request '${dto.title}' (/r/$slug)",
            targetType = "request",
            targetId = slug,
        )
        persistAndSync(next)
        return Resource.Success(dto.toDomain(now))
    }

    fun updateFileRequest(params: UpdateFileRequestParams): Resource<FileRequest> {
        val idx = state.fileRequests.indexOfFirst { it.id == params.id }
        if (idx == -1) return Resource.Error(AppError.NotFound)
        val existing = state.fileRequests[idx]
        val requestedExpiresAt = params.expiresAt
        val requestedExtensions = params.allowedExtensions
        val updated = existing.copy(
            title = params.title ?: existing.title,
            description = when {
                params.clearDescription -> null
                params.description != null -> params.description
                else -> existing.description
            },
            isRevoked = params.isRevoked ?: existing.isRevoked,
            expiresAtEpochMs = when {
                params.clearExpiration -> null
                requestedExpiresAt != null -> requestedExpiresAt.toEpochMilliseconds()
                else -> existing.expiresAtEpochMs
            },
            maxFiles = when {
                params.clearMaxFiles -> null
                params.maxFiles != null -> params.maxFiles
                else -> existing.maxFiles
            },
            maxFileSizeBytes = when {
                params.clearMaxFileSizeBytes -> null
                params.maxFileSizeBytes != null -> params.maxFileSizeBytes
                else -> existing.maxFileSizeBytes
            },
            maxTotalBytes = when {
                params.clearMaxTotalBytes -> null
                params.maxTotalBytes != null -> params.maxTotalBytes
                else -> existing.maxTotalBytes
            },
            allowedExtensions = when {
                params.clearAllowedExtensions -> emptyList()
                requestedExtensions != null -> requestedExtensions
                else -> existing.allowedExtensions
            },
            hasPassword = when {
                params.clearPassword -> false
                !params.newPassword.isNullOrBlank() -> true
                else -> existing.hasPassword
            },
        )
        val list = state.fileRequests.toMutableList().also { it[idx] = updated }
        persistAndSync(state.copy(fileRequests = list))
        return Resource.Success(updated.toDomain(clock()))
    }

    fun deleteFileRequest(id: String): Resource<Unit> {
        persistAndSync(state.copy(fileRequests = state.fileRequests.filterNot { it.id == id }))
        return Resource.Success(Unit)
    }

    fun getFileRequestQrSvg(id: String): Resource<String> {
        val req = state.fileRequests.firstOrNull { it.id == id } ?: return Resource.Error(AppError.NotFound)
        return Resource.Success(DemoQrGenerator.generateSvg("${DemoSeedData.PUBLIC_BASE_URL}/r/${req.slug}"))
    }

    // --- Users & Invites ---

    fun createUser(
        username: String,
        role: UserRole,
        rootPermissions: List<UserRootPermission>,
        requireTwoFactor: Boolean,
    ): Resource<UserAccount> {
        val cleanName = username.trim()
        if (cleanName.isEmpty()) return Resource.Error(AppError.ValidationError("username", "Username is required"))
        if (state.users.any { it.username.equals(cleanName, ignoreCase = true) }) {
            return Resource.Error(AppError.AlreadyExists("User '$cleanName' already exists."))
        }
        val (id, nextId) = nextId("user")
        val now = clock()
        val dto = DemoUserDto(
            id = id,
            username = cleanName,
            role = role.apiValue,
            isActive = true,
            rootPermissions = rootPermissions.map { DemoUserRootPermissionDto(it.rootName, it.canWrite) },
            createdAtEpochMs = now.toEpochMilliseconds(),
            requireTwoFactor = requireTwoFactor,
        )
        val next = appendAudit(
            state.copy(nextId = nextId, users = state.users + dto),
            eventType = "user.created",
            summary = "Created user account $cleanName",
            targetType = "user",
            targetId = id,
        )
        persistAndSync(next)
        return Resource.Success(dto.toDomain())
    }

    fun updateUser(
        id: String,
        role: UserRole?,
        isActive: Boolean?,
        rootPermissions: List<UserRootPermission>?,
        requireTwoFactor: Boolean?,
    ): Resource<UserAccount> {
        val idx = state.users.indexOfFirst { it.id == id }
        if (idx == -1) return Resource.Error(AppError.NotFound)
        val existing = state.users[idx]
        val updated = existing.copy(
            role = role?.apiValue ?: existing.role,
            isActive = isActive ?: existing.isActive,
            rootPermissions = rootPermissions?.map { DemoUserRootPermissionDto(it.rootName, it.canWrite) }
                ?: existing.rootPermissions,
            requireTwoFactor = requireTwoFactor ?: existing.requireTwoFactor,
        )
        val list = state.users.toMutableList().also { it[idx] = updated }
        persistAndSync(state.copy(users = list))
        return Resource.Success(updated.toDomain())
    }

    fun deleteUser(id: String): Resource<Unit> {
        val target = state.users.firstOrNull { it.id == id } ?: return Resource.Error(AppError.NotFound)
        if (target.id == "user-demo") return Resource.Error(AppError.Forbidden)
        val next = appendAudit(
            state.copy(users = state.users.filterNot { it.id == id }),
            eventType = "user.deleted",
            summary = "Deleted user account ${target.username}",
            targetType = "user",
            targetId = id,
        )
        persistAndSync(next)
        return Resource.Success(Unit)
    }

    fun createInvite(
        role: UserRole,
        rootPermissions: List<UserRootPermission>,
        expiresInSeconds: Long?,
    ): Resource<CreatedInvite> {
        val (id, nextId) = nextId("invite")
        val now = clock()
        val expiresAt = now + (expiresInSeconds ?: (7 * 86400L)).seconds
        val dto = DemoInviteDto(
            id = id,
            role = role.apiValue,
            rootPermissions = rootPermissions.map { DemoUserRootPermissionDto(it.rootName, it.canWrite) },
            expiresAtEpochMs = expiresAt.toEpochMilliseconds(),
            createdAtEpochMs = now.toEpochMilliseconds(),
        )
        persistAndSync(state.copy(nextId = nextId, invites = listOf(dto) + state.invites))
        return Resource.Success(
            CreatedInvite(
                id = id,
                token = "demo-invite-$id",
                role = role,
                rootPermissions = rootPermissions,
                expiresAt = expiresAt,
                createdAt = now,
            ),
        )
    }

    fun deleteInvite(id: String): Resource<Unit> {
        persistAndSync(state.copy(invites = state.invites.filterNot { it.id == id }))
        return Resource.Success(Unit)
    }

    // --- Two-Factor ---

    fun setupTotp(): Resource<TotpSetupData> {
        val secret = "JBSWY3DPEHPK3PXP"
        val uri = "otpauth://totp/Passerelle%20Demo:demo?secret=$secret&issuer=Passerelle%20Demo"
        return Resource.Success(
            TotpSetupData(
                secret = secret,
                otpauthUri = uri,
                qrSvg = DemoQrGenerator.generateSvg(uri),
            ),
        )
    }

    fun confirmTotp(): Resource<List<String>> {
        val codes = (1..8).map { "DEMO-${1000 + it * 111}-${2000 + it * 73}" }
        persistAndSync(state.copy(totpEnabled = true, recoveryCodesRemaining = codes.size))
        return Resource.Success(codes)
    }

    fun disableTotp(): Resource<Unit> {
        persistAndSync(state.copy(totpEnabled = false, recoveryCodesRemaining = 0))
        return Resource.Success(Unit)
    }

    fun regenerateRecoveryCodes(): Resource<List<String>> {
        val codes = (1..8).map { "REC-${3000 + it * 123}-${4000 + it * 91}" }
        persistAndSync(state.copy(recoveryCodesRemaining = codes.size))
        return Resource.Success(codes)
    }

    fun updateSecurityPolicy(requireTwoFactorGlobal: Boolean): Resource<SecurityPolicy> {
        persistAndSync(state.copy(globalRequireTwoFactor = requireTwoFactorGlobal))
        return Resource.Success(SecurityPolicy(requireTwoFactorGlobal))
    }

    // --- Admin Ops & API Tokens ---

    fun getAuditEvents(eventType: String?, actor: String?, limit: Int): Resource<AuditPage> {
        val filtered = state.auditEvents.filter { ev ->
            val typeOk = eventType.isNullOrBlank() || ev.eventType == eventType
            val actorOk = actor.isNullOrBlank() ||
                ev.actorUsername?.contains(actor, ignoreCase = true) == true
            typeOk && actorOk
        }.take(limit).map { it.toDomain() }
        return Resource.Success(AuditPage(events = filtered, nextCursor = null))
    }

    fun createWebhook(params: CreateWebhookParams): Resource<Webhook> {
        val (id, nextId) = nextId("wh")
        val now = clock()
        val dto = DemoWebhookDto(
            id = id,
            name = params.name.trim(),
            preset = params.preset.wireValue,
            url = params.url.trim(),
            hasSecret = !params.secret.isNullOrBlank(),
            events = params.events,
            isEnabled = params.isEnabled,
            createdAtEpochMs = now.toEpochMilliseconds(),
        )
        persistAndSync(state.copy(nextId = nextId, webhooks = listOf(dto) + state.webhooks))
        return Resource.Success(dto.toDomain())
    }

    fun updateWebhook(params: UpdateWebhookParams): Resource<Webhook> {
        val idx = state.webhooks.indexOfFirst { it.id == params.id }
        if (idx == -1) return Resource.Error(AppError.NotFound)
        val existing = state.webhooks[idx]
        val updated = existing.copy(
            name = params.name ?: existing.name,
            preset = params.preset?.wireValue ?: existing.preset,
            url = params.url ?: existing.url,
            hasSecret = when {
                params.clearSecret -> false
                !params.secret.isNullOrBlank() -> true
                else -> existing.hasSecret
            },
            events = params.events ?: existing.events,
            isEnabled = params.isEnabled ?: existing.isEnabled,
        )
        val list = state.webhooks.toMutableList().also { it[idx] = updated }
        persistAndSync(state.copy(webhooks = list))
        return Resource.Success(updated.toDomain())
    }

    fun deleteWebhook(id: String): Resource<Unit> {
        persistAndSync(state.copy(webhooks = state.webhooks.filterNot { it.id == id }))
        return Resource.Success(Unit)
    }

    fun testWebhook(id: String): Resource<WebhookTestResult> {
        val idx = state.webhooks.indexOfFirst { it.id == id }
        if (idx == -1) return Resource.Error(AppError.NotFound)
        val updated = state.webhooks[idx].copy(
            lastStatus = 200,
            lastError = null,
            lastTriggeredAtEpochMs = clock().toEpochMilliseconds(),
        )
        val list = state.webhooks.toMutableList().also { it[idx] = updated }
        persistAndSync(state.copy(webhooks = list))
        return Resource.Success(WebhookTestResult(ok = true, statusCode = 200))
    }

    fun getStorageStats(): Resource<StorageStats> {
        val now = clock()
        val expiredOrRevoked = state.shares.count { !it.isActiveAt(now) }.toLong()
        val uploadsBytes = state.shares
            .filter { it.kind == ShareKind.UPLOADED_FILE.apiValue }
            .sumOf { it.fileSizeBytes ?: 0L } + state.storageOrphanUploadsBytes
        return Resource.Success(
            StorageStats(
                dbBytes = 412_672L,
                uploadsBytes = uploadsBytes,
                thumbnailsBytes = state.storageThumbnailsBytes,
                expiredOrRevokedSharesCount = expiredOrRevoked,
                orphanUploadsCount = state.storageOrphanUploadsCount,
                orphanUploadsBytes = state.storageOrphanUploadsBytes,
            ),
        )
    }

    fun runStorageCleanup(request: StorageCleanupRequest): Resource<StorageCleanupResult> {
        val now = clock()
        var freed = 0L
        var removed = 0L
        var nextShares = state.shares
        var nextThumbBytes = state.storageThumbnailsBytes
        var nextOrphanCount = state.storageOrphanUploadsCount
        var nextOrphanBytes = state.storageOrphanUploadsBytes

        if (request.purgeExpiredShares) {
            val inactive = nextShares.filterNot { it.isActiveAt(now) }
            removed += inactive.size
            freed += inactive.size * 4_096L
            nextShares = nextShares.filter { it.isActiveAt(now) }
        }
        if (request.purgeOrphanUploads) {
            removed += nextOrphanCount
            freed += nextOrphanBytes
            nextOrphanCount = 0L
            nextOrphanBytes = 0L
        }
        if (request.clearThumbnailCache) {
            freed += nextThumbBytes
            if (nextThumbBytes > 0L) removed += 1L
            nextThumbBytes = 0L
        }

        persistAndSync(
            state.copy(
                shares = nextShares,
                storageThumbnailsBytes = nextThumbBytes,
                storageOrphanUploadsCount = nextOrphanCount,
                storageOrphanUploadsBytes = nextOrphanBytes,
            ),
        )
        return Resource.Success(StorageCleanupResult(freedBytes = freed, removedItems = removed))
    }

    fun createApiToken(
        name: String,
        scopes: List<ApiTokenScope>,
        expiresInSeconds: Long?,
    ): Resource<CreatedApiToken> {
        val (id, nextId) = nextId("tok")
        val now = clock()
        val prefix = "psr_demo_${id.substringAfter('-')}"
        val secret = "${prefix}_mocked_secret_token_value"
        val dto = DemoApiTokenDto(
            id = id,
            name = name.trim().ifEmpty { "Demo Token" },
            tokenPrefix = prefix,
            scopes = scopes.map { it.wireValue },
            expiresAtEpochMs = expiresInSeconds?.let { (now + it.seconds).toEpochMilliseconds() },
            createdAtEpochMs = now.toEpochMilliseconds(),
        )
        persistAndSync(state.copy(nextId = nextId, apiTokens = listOf(dto) + state.apiTokens))
        return Resource.Success(CreatedApiToken(token = dto.toDomain(), secret = secret))
    }

    fun deleteApiToken(id: String): Resource<Unit> {
        persistAndSync(state.copy(apiTokens = state.apiTokens.filterNot { it.id == id }))
        return Resource.Success(Unit)
    }

    private fun sanitizeSlug(raw: String?): String? =
        raw?.trim()?.lowercase()?.replace(Regex("[^a-z0-9-_]"), "-")?.trim('-')?.takeIf { it.isNotEmpty() }

    private fun inferMimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "md" -> "text/markdown"
        "txt" -> "text/plain"
        "csv" -> "text/csv"
        "json" -> "application/json"
        "yml", "yaml" -> "text/yaml"
        "pdf" -> "application/pdf"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "zip" -> "application/zip"
        "gz", "tgz" -> "application/gzip"
        else -> "application/octet-stream"
    }

    companion object {
        internal const val STORAGE_KEY = "passerelle_demo_state_v1"
    }
}

private fun DemoRootDto.toDomain(): RootFolder = RootFolder(
    id = id,
    name = name,
    path = path,
    isStatic = isStatic,
    createdAt = createdAtEpochMs?.let(Instant::fromEpochMilliseconds),
    isReadOnly = isReadOnly,
    isOsReadOnly = isOsReadOnly,
)

private fun DemoNodeDto.toFileItem(activeShareCount: Int, isWritable: Boolean): FileItem = FileItem(
    name = path.substringAfterLast('/'),
    path = path,
    isDirectory = isDirectory,
    sizeBytes = sizeBytes,
    modifiedAt = Instant.fromEpochMilliseconds(modifiedAtEpochMs),
    mimeType = mimeType,
    hasThumbnail = hasThumbnail,
    activeShareCount = activeShareCount,
    isWritable = isWritable,
)

private fun DemoShareDto.isActiveAt(now: Instant): Boolean {
    if (isRevoked) return false
    if (expiresAtEpochMs != null && now.toEpochMilliseconds() >= expiresAtEpochMs) return false
    if (maxDownloads != null && downloadCount >= maxDownloads) return false
    return true
}

private fun DemoShareDto.toDomain(now: Instant): ShareLink = ShareLink(
    id = id,
    slug = slug,
    publicUrl = "${DemoSeedData.PUBLIC_BASE_URL}/$slug",
    directDownloadUrl = "${DemoSeedData.PUBLIC_BASE_URL}/d/$slug",
    targetName = targetName,
    relativePath = relativePath,
    isDirectory = isDirectory,
    kind = ShareKind.entries.firstOrNull { it.apiValue == kind } ?: ShareKind.FILE,
    allowFolderBrowse = allowFolderBrowse,
    collectionItemCount = collectionItemCount,
    fileSizeBytes = fileSizeBytes,
    mimeType = mimeType,
    isMarkdown = isMarkdown,
    isEncrypted = isEncrypted,
    encryptionMode = encryptionMode?.let { mode -> EncryptionMode.entries.firstOrNull { it.apiValue == mode } },
    encryptionIv = encryptionIv,
    encryptionSalt = encryptionSalt,
    hasPassword = hasPassword,
    expiresAt = expiresAtEpochMs?.let(Instant::fromEpochMilliseconds),
    maxDownloads = maxDownloads,
    downloadCount = downloadCount,
    isRevoked = isRevoked,
    isActive = isActiveAt(now),
    createdAt = Instant.fromEpochMilliseconds(createdAtEpochMs),
    lastAccessedAt = lastAccessedAtEpochMs?.let(Instant::fromEpochMilliseconds),
    createdByUsername = createdByUsername,
)

private fun DemoFileRequestDto.toDomain(now: Instant): FileRequest {
    val active = !isRevoked &&
        (expiresAtEpochMs == null || now.toEpochMilliseconds() < expiresAtEpochMs) &&
        (maxFiles == null || uploadedFilesCount < maxFiles)
    return FileRequest(
        id = id,
        slug = slug,
        publicUrl = "${DemoSeedData.PUBLIC_BASE_URL}/r/$slug",
        title = title,
        description = description,
        destinationPath = destinationPath,
        hasPassword = hasPassword,
        expiresAt = expiresAtEpochMs?.let(Instant::fromEpochMilliseconds),
        maxFiles = maxFiles,
        uploadedFilesCount = uploadedFilesCount,
        maxFileSizeBytes = maxFileSizeBytes,
        maxTotalBytes = maxTotalBytes,
        uploadedTotalBytes = uploadedTotalBytes,
        allowedExtensions = allowedExtensions,
        isRevoked = isRevoked,
        isActive = active,
        createdAt = Instant.fromEpochMilliseconds(createdAtEpochMs),
        lastUploadAt = lastUploadAtEpochMs?.let(Instant::fromEpochMilliseconds),
        createdByUsername = createdByUsername,
    )
}

private fun DemoUserDto.toDomain(): UserAccount = UserAccount(
    id = id,
    username = username,
    role = UserRole.fromApiValue(role),
    isActive = isActive,
    rootPermissions = rootPermissions.map { UserRootPermission(it.rootName, it.canWrite) },
    createdAt = Instant.fromEpochMilliseconds(createdAtEpochMs),
    twoFactorEnabled = twoFactorEnabled,
    requireTwoFactor = requireTwoFactor,
)

private fun DemoInviteDto.toDomain(): UserInvite = UserInvite(
    id = id,
    role = UserRole.fromApiValue(role),
    rootPermissions = rootPermissions.map { UserRootPermission(it.rootName, it.canWrite) },
    expiresAt = Instant.fromEpochMilliseconds(expiresAtEpochMs),
    createdAt = Instant.fromEpochMilliseconds(createdAtEpochMs),
)

private fun DemoSessionDto.toDomain(): UserSessionInfo = UserSessionInfo(
    id = id,
    deviceName = deviceName,
    createdAt = Instant.fromEpochMilliseconds(createdAtEpochMs),
    expiresAt = Instant.fromEpochMilliseconds(expiresAtEpochMs),
    isCurrent = isCurrent,
)

private fun DemoWebhookDto.toDomain(): Webhook = Webhook(
    id = id,
    name = name,
    preset = WebhookPreset.fromWireValue(preset),
    url = url,
    hasSecret = hasSecret,
    events = events,
    isEnabled = isEnabled,
    lastStatus = lastStatus,
    lastError = lastError,
    lastTriggeredAt = lastTriggeredAtEpochMs?.let(Instant::fromEpochMilliseconds),
    createdAt = Instant.fromEpochMilliseconds(createdAtEpochMs),
)

private fun DemoApiTokenDto.toDomain(): ApiTokenInfo = ApiTokenInfo(
    id = id,
    name = name,
    tokenPrefix = tokenPrefix,
    scopes = scopes.mapNotNull(ApiTokenScope::fromWireValue),
    expiresAt = expiresAtEpochMs?.let(Instant::fromEpochMilliseconds),
    lastUsedAt = lastUsedAtEpochMs?.let(Instant::fromEpochMilliseconds),
    createdAt = Instant.fromEpochMilliseconds(createdAtEpochMs),
)

private fun DemoAuditEventDto.toDomain(): AuditEvent = AuditEvent(
    id = id,
    createdAt = Instant.fromEpochMilliseconds(createdAtEpochMs),
    eventType = eventType,
    actorUserId = actorUserId,
    actorUsername = actorUsername,
    targetType = targetType,
    targetId = targetId,
    summary = summary,
    ipRedacted = ipRedacted,
)
