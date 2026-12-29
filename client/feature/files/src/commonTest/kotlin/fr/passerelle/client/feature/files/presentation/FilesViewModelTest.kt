package fr.passerelle.client.feature.files.presentation

import app.cash.turbine.test
import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.Breadcrumb
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.DirectoryContent
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.domain.model.UpdateShareParams
import fr.passerelle.client.core.domain.repository.FileRepository
import fr.passerelle.client.core.domain.repository.ShareRepository
import fr.passerelle.client.core.domain.usecase.BrowseDirectoryUseCase
import fr.passerelle.client.core.domain.usecase.CreateShareUseCase
import fr.passerelle.client.core.domain.usecase.GetShareQrSvgUseCase
import fr.passerelle.client.core.domain.usecase.GetSharesUseCase
import fr.passerelle.client.core.domain.usecase.ObserveSharesUseCase
import fr.passerelle.client.core.domain.usecase.SearchFilesUseCase
import fr.passerelle.client.core.platform.PlatformActions
import fr.passerelle.client.core.platform.ShareOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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

private val SAMPLE_DATE = Instant.parse("2026-11-27T09:00:00Z")

private class FakeFileRepositoryForVm : FileRepository {
    val dir = FileItem("Photos", "Photos", true, null, SAMPLE_DATE, null, false, 1, isWritable = true)
    val file = FileItem("plage.jpg", "Photos/plage.jpg", false, 1024L, SAMPLE_DATE, "image/jpeg", true, 0, isWritable = true)
    val readOnlyFile = FileItem("archive.zip", "ReadOnly/archive.zip", false, 2048L, SAMPLE_DATE, "application/zip", false, 0, isWritable = false)

    var lastPath: String = ""
    var browseCallCount: Int = 0
    var lastSortBy: SortOption = SortOption.NAME
    var lastSortOrder: SortDirection = SortDirection.ASC
    var lastShowHidden: Boolean = false
    var browseResultsByPath: MutableMap<String, DirectoryContent> = mutableMapOf()

    override suspend fun browse(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Boolean,
    ): Resource<DirectoryContent> {
        browseCallCount += 1
        lastPath = path
        lastSortBy = sortBy
        lastSortOrder = sortOrder
        lastShowHidden = showHidden
        browseResultsByPath[path]?.let { return Resource.Success(it) }
        return Resource.Success(
            DirectoryContent(
                currentPath = path,
                parentPath = null,
                breadcrumbs = listOf(Breadcrumb("Racine", "")),
                entries = listOf(dir, file),
                isWritable = true,
            )
        )
    }

    var lastSearchQuery: String? = null
    var lastSearchPath: String? = null
    var lastSearchCategory: fr.passerelle.client.core.domain.model.FileCategory? = null
    var lastSearchRefresh: Boolean = false
    var nextSearchTotalCount: Int? = null
    var nextSearchTruncated: Boolean = false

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
        lastSearchQuery = query
        lastSearchPath = path
        lastSearchCategory = category
        lastSearchRefresh = refresh
        val matches = listOf(file).filter { it.name.contains(query, ignoreCase = true) }
        return Resource.Success(
            fr.passerelle.client.core.domain.model.SearchResult(
                query = query,
                entries = matches,
                totalCount = nextSearchTotalCount ?: matches.size,
                truncated = nextSearchTruncated,
            )
        )
    }

    val thumbnailCalls = mutableListOf<String>()
    var nextThumbnailResult: ((String) -> Resource<ByteArray>)? = null
    val fileBytesCalls = mutableListOf<String>()
    var nextFileBytesResult: (suspend (String) -> Resource<ByteArray>)? = null

    override suspend fun getThumbnail(path: String): Resource<ByteArray> {
        thumbnailCalls.add(path)
        return nextThumbnailResult?.invoke(path) ?: Resource.Success(byteArrayOf(7, 8, 9))
    }

    override suspend fun getFileBytes(path: String): Resource<ByteArray> {
        fileBytesCalls.add(path)
        return nextFileBytesResult?.invoke(path) ?: Resource.Success(byteArrayOf(11, 12, 13, 14))
    }

    override suspend fun getDirectDownloadUrl(path: String, inline: Boolean): Resource<String> =
        Resource.Success("https://s.domaine.fr/api/v1/files/download?path=$path&ticket=test-ticket")

    var renameCalls = mutableListOf<Triple<String, String, Boolean>>()
    var nextRenameResult: ((String, String, Boolean) -> Resource<fr.passerelle.client.core.domain.model.FileRenameResult>)? = null

    override suspend fun renameFile(
        path: String,
        newName: String,
        overwrite: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.FileRenameResult> {
        renameCalls.add(Triple(path, newName, overwrite))
        nextRenameResult?.let { return it(path, newName, overwrite) }
        val parent = path.substringBeforeLast('/', missingDelimiterValue = "")
        val newPath = if (parent.isEmpty()) newName else "$parent/$newName"
        return Resource.Success(
            fr.passerelle.client.core.domain.model.FileRenameResult(
                entry = file.copy(name = newName, path = newPath),
                updatedShareCount = 0L,
            )
        )
    }

    var previewDeleteCalls = mutableListOf<List<String>>()
    var nextPreviewDeleteResult: Resource<fr.passerelle.client.core.domain.model.FileDeletePreview> =
        Resource.Success(fr.passerelle.client.core.domain.model.FileDeletePreview(affectedShareCount = 0L))

    override suspend fun previewDelete(
        paths: List<String>,
    ): Resource<fr.passerelle.client.core.domain.model.FileDeletePreview> {
        previewDeleteCalls.add(paths)
        return nextPreviewDeleteResult
    }

    var deleteCalls = mutableListOf<List<String>>()
    var nextDeleteResult: Resource<fr.passerelle.client.core.domain.model.FileDeleteResult> =
        Resource.Success(fr.passerelle.client.core.domain.model.FileDeleteResult(deletedCount = 1L, revokedShareCount = 0L))

    override suspend fun deleteFiles(
        paths: List<String>,
    ): Resource<fr.passerelle.client.core.domain.model.FileDeleteResult> {
        deleteCalls.add(paths)
        return nextDeleteResult
    }

    var copyCalls = mutableListOf<Triple<List<String>, String, Boolean>>()
    var nextCopyResult: ((List<String>, String, Boolean) -> Resource<List<FileItem>>)? = null

    override suspend fun copyFiles(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean,
    ): Resource<List<FileItem>> {
        copyCalls.add(Triple(paths, destinationDir, overwrite))
        nextCopyResult?.let { return it(paths, destinationDir, overwrite) }
        return Resource.Success(
            paths.map { p ->
                val name = p.substringAfterLast('/')
                val destPath = if (destinationDir.isEmpty()) name else "$destinationDir/$name"
                file.copy(name = name, path = destPath)
            }
        )
    }

    var moveCalls = mutableListOf<Triple<List<String>, String, Boolean>>()
    var nextMoveResult: ((List<String>, String, Boolean) -> Resource<fr.passerelle.client.core.domain.model.FileMoveResult>)? = null

    override suspend fun moveFiles(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.FileMoveResult> {
        moveCalls.add(Triple(paths, destinationDir, overwrite))
        nextMoveResult?.let { return it(paths, destinationDir, overwrite) }
        return Resource.Success(
            fr.passerelle.client.core.domain.model.FileMoveResult(
                entries = paths.map { p ->
                    val name = p.substringAfterLast('/')
                    val destPath = if (destinationDir.isEmpty()) name else "$destinationDir/$name"
                    file.copy(name = name, path = destPath)
                },
                updatedShareCount = 0L,
            )
        )
    }

    var createDirCalls = mutableListOf<Pair<String, String>>()
    var nextCreateDirResult: ((String, String) -> Resource<FileItem>)? = null

    override suspend fun createDirectory(
        parentPath: String,
        name: String,
    ): Resource<FileItem> {
        createDirCalls.add(parentPath to name)
        nextCreateDirResult?.let { return it(parentPath, name) }
        val path = if (parentPath.isEmpty()) name else "$parentPath/$name"
        return Resource.Success(file.copy(name = name, path = path, isDirectory = true, sizeBytes = null, mimeType = null))
    }

    var uploadCalls = mutableListOf<Triple<String, List<fr.passerelle.client.core.domain.model.UploadFilePayload>, Boolean>>()
    var nextUploadResult: ((String, List<fr.passerelle.client.core.domain.model.UploadFilePayload>, Boolean) -> Resource<List<FileItem>>)? = null

    override suspend fun uploadFiles(
        destinationDir: String,
        files: List<fr.passerelle.client.core.domain.model.UploadFilePayload>,
        overwrite: Boolean,
        onProgress: (fr.passerelle.client.core.domain.model.UploadProgress) -> Unit,
    ): Resource<List<FileItem>> {
        uploadCalls.add(Triple(destinationDir, files, overwrite))
        nextUploadResult?.let { return it(destinationDir, files, overwrite) }
        return Resource.Success(
            files.map { f ->
                val p = if (destinationDir.isEmpty()) f.name else "$destinationDir/${f.name}"
                file.copy(name = f.name, path = p, sizeBytes = f.bytes.size.toLong(), mimeType = f.mimeType)
            }
        )
    }

    var readTextCalls = mutableListOf<String>()
    var nextReadTextResult: ((String) -> Resource<fr.passerelle.client.core.domain.model.FileTextContent>)? = null

    override suspend fun readTextFile(
        path: String,
    ): Resource<fr.passerelle.client.core.domain.model.FileTextContent> {
        readTextCalls.add(path)
        nextReadTextResult?.let { return it(path) }
        return Resource.Success(
            fr.passerelle.client.core.domain.model.FileTextContent(
                path = path,
                name = path.substringAfterLast('/'),
                content = "# Hello",
                sizeBytes = 7L,
                modifiedAt = SAMPLE_DATE,
                isWritable = true,
            )
        )
    }

    var writeTextCalls = mutableListOf<Triple<String, String, kotlin.time.Instant?>>()
    var nextWriteTextResult: ((String, String, kotlin.time.Instant?) -> Resource<FileItem>)? = null

    override suspend fun writeTextFile(
        path: String,
        content: String,
        expectedModifiedAt: kotlin.time.Instant?,
    ): Resource<FileItem> {
        writeTextCalls.add(Triple(path, content, expectedModifiedAt))
        nextWriteTextResult?.let { return it(path, content, expectedModifiedAt) }
        return Resource.Success(
            file.copy(
                name = path.substringAfterLast('/'),
                path = path,
                sizeBytes = content.encodeToByteArray().size.toLong(),
                modifiedAt = SAMPLE_DATE,
                mimeType = "text/markdown",
            )
        )
    }
}

private class FakeRootFolderRepositoryForVm(
    initialRoots: List<fr.passerelle.client.core.domain.model.RootFolder> = emptyList(),
) : fr.passerelle.client.core.domain.repository.RootFolderRepository {
    val rootsFlow = kotlinx.coroutines.flow.MutableStateFlow(initialRoots)

    override fun observeRoots(): kotlinx.coroutines.flow.StateFlow<List<fr.passerelle.client.core.domain.model.RootFolder>> =
        rootsFlow

    override suspend fun getRoots(): Resource<List<fr.passerelle.client.core.domain.model.RootFolder>> =
        Resource.Success(rootsFlow.value)

    override suspend fun addRoot(
        name: String?,
        path: String,
        isReadOnly: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.RootFolder> =
        Resource.Error(AppError.UnexpectedError("Not used"))

    override suspend fun deleteRoot(id: String): Resource<Unit> =
        Resource.Error(AppError.UnexpectedError("Not used"))
}

private class FakeShareRepositoryForFilesVm : ShareRepository {
    val shares = mutableListOf<ShareLink>()
    private val sharesFlow = kotlinx.coroutines.flow.MutableStateFlow<List<ShareLink>>(emptyList())
    var nextError: AppError? = null

    override fun observeShares(): kotlinx.coroutines.flow.Flow<List<ShareLink>> = sharesFlow

    override suspend fun createShare(params: CreateShareParams): Resource<ShareLink> {
        nextError?.let { return Resource.Error(it) }
        val link = ShareLink(
            id = "s-${shares.size + 1}",
            slug = params.customSlug ?: "rand1234",
            publicUrl = "https://s.domaine.fr/${params.customSlug ?: "rand1234"}",
            directDownloadUrl = "https://s.domaine.fr/d/${params.customSlug ?: "rand1234"}",
            targetName = params.relativePath.substringAfterLast('/'),
            relativePath = params.relativePath,
            isDirectory = false,
            hasPassword = !params.password.isNullOrEmpty(),
            expiresAt = null,
            maxDownloads = params.maxDownloads,
            downloadCount = 0,
            isRevoked = false,
            isActive = true,
            createdAt = SAMPLE_DATE,
            lastAccessedAt = null,
        )
        shares.add(0, link)
        sharesFlow.value = shares.toList()
        return Resource.Success(link)
    }

    override suspend fun getShares(path: String?, activeOnly: Boolean): Resource<List<ShareLink>> =
        Resource.Success(shares.filter { (path == null || it.relativePath == path) && (!activeOnly || it.isActive) })

    override suspend fun updateShare(params: UpdateShareParams): Resource<ShareLink> =
        Resource.Error(AppError.NotFound)

    override suspend fun deleteShare(id: String): Resource<Unit> {
        shares.removeAll { it.id == id }
        sharesFlow.value = shares.toList()
        return Resource.Success(Unit)
    }

    override suspend fun getShareQrSvg(id: String): Resource<String> =
        Resource.Success("<svg viewBox=\"0 0 21 21\"><rect x=\"0\" y=\"0\" width=\"1\" height=\"1\"/></svg>")

    override suspend fun createTextShare(
        content: String,
        title: String?,
        isMarkdown: Boolean,
        isEncrypted: Boolean,
        encryptionMode: fr.passerelle.client.core.domain.model.EncryptionMode?,
        encryptionIv: String?,
        encryptionSalt: String?,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Long?,
        maxDownloads: Long?,
    ): Resource<ShareLink> = Resource.Error(AppError.UnexpectedError("Not used"))

    override suspend fun uploadAndShareFile(
        fileName: String,
        mimeType: String?,
        fileBytes: ByteArray,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Long?,
        maxDownloads: Long?,
    ): Resource<ShareLink> = Resource.Error(AppError.UnexpectedError("Not used"))

    override suspend fun createCollectionShare(
        params: fr.passerelle.client.core.domain.model.CreateCollectionShareParams,
    ): Resource<ShareLink> {
        val created = ShareLink(
            id = "col-${shares.size + 1}",
            slug = params.customSlug ?: "col12345",
            publicUrl = "https://s.domaine.fr/${params.customSlug ?: "col12345"}",
            directDownloadUrl = "https://s.domaine.fr/d/${params.customSlug ?: "col12345"}",
            targetName = params.title ?: "Collection (${params.paths.size})",
            relativePath = "",
            isDirectory = true,
            kind = fr.passerelle.client.core.domain.model.ShareKind.COLLECTION,
            allowFolderBrowse = true,
            collectionItemCount = params.paths.size,
            hasPassword = !params.password.isNullOrEmpty(),
            expiresAt = null,
            maxDownloads = params.maxDownloads,
            downloadCount = 0,
            isRevoked = false,
            isActive = true,
            createdAt = SAMPLE_DATE,
            lastAccessedAt = null,
        )
        shares.add(0, created)
        sharesFlow.value = shares.toList()
        return Resource.Success(created)
    }
}

private class FakePlatformActionsForFilesVm : PlatformActions {
    override val deviceName: String = "Test"
    var copiedText: String? = null
    var sharedUrl: String? = null
    var shareOutcome: ShareOutcome = ShareOutcome.COPIED_TO_CLIPBOARD

    override fun copyToClipboard(text: String) { copiedText = text }
    override suspend fun shareLink(url: String, title: String): ShareOutcome {
        sharedUrl = url
        return shareOutcome
    }
    override fun openExternalUrl(url: String) {}
}

@OptIn(ExperimentalCoroutinesApi::class)
class FilesViewModelTest {

    private val fileRepo = FakeFileRepositoryForVm()
    private val shareRepo = FakeShareRepositoryForFilesVm()
    private val rootRepo = FakeRootFolderRepositoryForVm()
    private val platform = FakePlatformActionsForFilesVm()
    private lateinit var viewModel: FilesViewModel

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(fileRepo),
            searchFilesUseCase = SearchFilesUseCase(fileRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = fileRepo,
            platformActions = platform,
            observeRootFoldersUseCase = fr.passerelle.client.core.domain.usecase.ObserveRootFoldersUseCase(rootRepo),
            getRootFoldersUseCase = fr.passerelle.client.core.domain.usecase.GetRootFoldersUseCase(rootRepo),
            renameFileUseCase = fr.passerelle.client.core.domain.usecase.RenameFileUseCase(fileRepo),
            previewDeleteFilesUseCase = fr.passerelle.client.core.domain.usecase.PreviewDeleteFilesUseCase(fileRepo),
            deleteFilesUseCase = fr.passerelle.client.core.domain.usecase.DeleteFilesUseCase(fileRepo),
            copyFilesUseCase = fr.passerelle.client.core.domain.usecase.CopyFilesUseCase(fileRepo),
            moveFilesUseCase = fr.passerelle.client.core.domain.usecase.MoveFilesUseCase(fileRepo),
            createFolderUseCase = fr.passerelle.client.core.domain.usecase.CreateFolderUseCase(fileRepo),
            uploadFilesToFolderUseCase = fr.passerelle.client.core.domain.usecase.UploadFilesToFolderUseCase(fileRepo),
            readTextFileUseCase = fr.passerelle.client.core.domain.usecase.ReadTextFileUseCase(fileRepo),
            saveTextFileUseCase = fr.passerelle.client.core.domain.usecase.SaveTextFileUseCase(fileRepo),
        )
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial load populates entries and thumbnails`() = runTest {
        val state = viewModel.uiState.value
        assertEquals(2, state.entries.size)
        assertTrue(state.thumbnails.containsKey("Photos/plage.jpg"))
    }

    @Test
    fun `sort toggles direction when selecting same option and changes option otherwise`() = runTest {
        viewModel.onSortSelected(SortOption.NAME)
        assertEquals(SortDirection.DESC, viewModel.uiState.value.sortDirection)

        viewModel.onSortSelected(SortOption.SIZE)
        assertEquals(SortOption.SIZE, viewModel.uiState.value.sortOption)
        assertEquals(SortDirection.ASC, viewModel.uiState.value.sortDirection)
    }

    @Test
    fun `search switches to search results and clear restores directory`() = runTest {
        viewModel.onSearchQueryChanged("plage")
        assertTrue(viewModel.uiState.value.isSearchActive)
        assertEquals(1, viewModel.uiState.value.entries.size)

        viewModel.onClearSearch()
        assertFalse(viewModel.uiState.value.isSearchActive)
        assertEquals("", viewModel.uiState.value.searchQuery)
        assertEquals(2, viewModel.uiState.value.entries.size)
    }

    @Test
    fun `createShare validates slug locally and creates share on valid input`() = runTest {
        viewModel.onInspectItem(fileRepo.file)
        viewModel.onCustomSlugChanged("ab")
        viewModel.createShare()
        assertEquals(ErrorMessageKey.INVALID_SLUG_FORMAT, viewModel.uiState.value.createShareForm.error?.key)

        viewModel.onCustomSlugChanged("plage-ete")
        viewModel.onQuotaPresetChanged(QuotaPreset.FIVE)
        viewModel.onExpiryPresetChanged(ExpiryPreset.ONE_DAY)

        viewModel.events.test {
            viewModel.createShare()
            val created = viewModel.uiState.value.lastCreatedShare
            assertNotNull(created)
            assertEquals("plage-ete", created.slug)
            assertEquals(1, viewModel.uiState.value.selectedItemShares.size)
            assertNull(viewModel.uiState.value.createShareForm.error)
            assertEquals(FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.SHARE_CREATED), awaitItem())
        }
    }

    @Test
    fun `createQuickShare triggers native share or copies with snackbar`() = runTest {
        platform.shareOutcome = ShareOutcome.COPIED_TO_CLIPBOARD
        viewModel.events.test {
            viewModel.createQuickShareAndTriggerNativeShare(fileRepo.file)
            assertNotNull(platform.sharedUrl)
            assertEquals(FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.LINK_COPIED), awaitItem())
        }
    }

    @Test
    fun `natural load delays loading indicator by 300ms without showing pull-to-refresh`() = runTest {
        val testDispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        val slowRepo = SlowFileRepositoryForVm(delayMs = 500L)
        val vm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(slowRepo),
            searchFilesUseCase = SearchFilesUseCase(slowRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = slowRepo,
            platformActions = platform,
        )

        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        assertFalse(vm.uiState.value.isLoadingIndicatorVisible)

        testScheduler.advanceTimeBy(299L)
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        assertFalse(vm.uiState.value.isLoadingIndicatorVisible)

        testScheduler.advanceTimeBy(1L)
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        assertTrue(vm.uiState.value.isLoadingIndicatorVisible)

        testScheduler.advanceTimeBy(200L)
        testScheduler.runCurrent()
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        assertFalse(vm.uiState.value.isLoadingIndicatorVisible)
    }

    @Test
    fun `fast natural load under 300ms never shows pull-to-refresh spinner`() = runTest {
        val testDispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        val fastRepo = SlowFileRepositoryForVm(delayMs = 150L)
        val vm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(fastRepo),
            searchFilesUseCase = SearchFilesUseCase(fastRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = fastRepo,
            platformActions = platform,
        )

        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        assertFalse(vm.uiState.value.isLoadingIndicatorVisible)

        testScheduler.advanceTimeBy(150L)
        testScheduler.runCurrent()
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        assertFalse(vm.uiState.value.isLoadingIndicatorVisible)
    }

    @Test
    fun `pull-to-refresh shows spinner immediately without 300ms delay`() = runTest {
        val testDispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        val slowRepo = SlowFileRepositoryForVm(delayMs = 500L)
        val vm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(slowRepo),
            searchFilesUseCase = SearchFilesUseCase(slowRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = slowRepo,
            platformActions = platform,
        )

        // Finish initial load
        testScheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)

        // Trigger pull-to-refresh
        vm.refresh(fromPullToRefresh = true)
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoading)
        assertTrue(vm.uiState.value.isPullToRefreshVisible)

        // Finish pull-to-refresh
        testScheduler.advanceTimeBy(500L)
        testScheduler.runCurrent()
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
    }

    @Test
    fun `pull-to-refresh during active search shows spinner immediately`() = runTest {
        val testDispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        val slowRepo = SlowFileRepositoryForVm(delayMs = 500L)
        val vm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(slowRepo),
            searchFilesUseCase = SearchFilesUseCase(slowRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = slowRepo,
            platformActions = platform,
        )

        testScheduler.advanceUntilIdle()

        // Natural search: linear loading indicator delayed by 300ms, never pull-to-refresh
        vm.onSearchQueryChanged("plage")
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        assertFalse(vm.uiState.value.isLoadingIndicatorVisible)

        testScheduler.advanceTimeBy(300L)
        testScheduler.runCurrent()
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        assertTrue(vm.uiState.value.isLoadingIndicatorVisible)

        testScheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        assertFalse(vm.uiState.value.isLoadingIndicatorVisible)

        // Pull-to-refresh during search: spinner immediate
        vm.refresh(fromPullToRefresh = true)
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoading)
        assertTrue(vm.uiState.value.isPullToRefreshVisible)
        assertFalse(vm.uiState.value.isLoadingIndicatorVisible)

        testScheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        assertFalse(vm.uiState.value.isLoadingIndicatorVisible)
    }

    @Test
    fun `external share deletion immediately updates activeShareCount and selectedItemShares`() = runTest {
        viewModel.onInspectItem(fileRepo.file)
        viewModel.onCustomSlugChanged("plage-ete")
        viewModel.createShare()

        val createdId = viewModel.uiState.value.lastCreatedShare?.id
        assertNotNull(createdId)
        assertEquals(1, viewModel.uiState.value.selectedItemShares.size)
        assertEquals(1, viewModel.uiState.value.entries.first { it.path == fileRepo.file.path }.activeShareCount)

        shareRepo.deleteShare(createdId)

        assertTrue(viewModel.uiState.value.selectedItemShares.isEmpty())
        assertEquals(0, viewModel.uiState.value.entries.first { it.path == fileRepo.file.path }.activeShareCount)
        assertEquals(0, viewModel.uiState.value.selectedItem?.activeShareCount)
    }

    @Test
    fun `navigateUp at root returns false and does not reload`() = runTest {
        val initialCalls = fileRepo.browseCallCount
        assertEquals("", viewModel.uiState.value.currentPath)
        assertEquals(0, viewModel.uiState.value.backDepth)
        assertFalse(viewModel.uiState.value.canHandleBack)

        val handled = viewModel.navigateUp()

        assertFalse(handled)
        assertEquals(initialCalls, fileRepo.browseCallCount)
    }

    @Test
    fun `navigateUp from nested folder navigates to parent step-by-step and updates backDepth`() = runTest {
        viewModel.loadDirectory("Photos/2025")
        assertEquals("Photos/2025", viewModel.uiState.value.currentPath)
        assertEquals(2, viewModel.uiState.value.backDepth)
        assertTrue(viewModel.uiState.value.canHandleBack)

        assertTrue(viewModel.navigateUp())
        assertEquals("Photos", viewModel.uiState.value.currentPath)
        assertEquals(1, viewModel.uiState.value.backDepth)
        assertTrue(viewModel.uiState.value.canHandleBack)

        assertTrue(viewModel.navigateUp())
        assertEquals("", viewModel.uiState.value.currentPath)
        assertEquals(0, viewModel.uiState.value.backDepth)
        assertFalse(viewModel.uiState.value.canHandleBack)

        assertFalse(viewModel.navigateUp())
    }

    @Test
    fun `navigateUp when search is active clears search first without leaving current folder`() = runTest {
        viewModel.loadDirectory("Photos")
        viewModel.onSearchQueryChanged("plage")
        assertTrue(viewModel.uiState.value.isSearchActive)
        assertEquals(2, viewModel.uiState.value.backDepth)

        assertTrue(viewModel.navigateUp())

        assertFalse(viewModel.uiState.value.isSearchActive)
        assertEquals("", viewModel.uiState.value.searchQuery)
        assertEquals("Photos", viewModel.uiState.value.currentPath)
        assertEquals(1, viewModel.uiState.value.backDepth)
    }

    @Test
    fun `navigateUp when QR modal is open dismisses QR modal first without leaving current folder`() = runTest {
        viewModel.loadDirectory("Photos")
        val share = ShareLink(
            id = "s-1",
            slug = "plage",
            publicUrl = "https://s.domaine.fr/plage",
            directDownloadUrl = "https://s.domaine.fr/d/plage",
            targetName = "plage.jpg",
            relativePath = "Photos/plage.jpg",
            isDirectory = false,
            hasPassword = false,
            expiresAt = null,
            maxDownloads = null,
            downloadCount = 0,
            isRevoked = false,
            isActive = true,
            createdAt = SAMPLE_DATE,
            lastAccessedAt = null,
        )
        viewModel.openQrModal(share)
        assertNotNull(viewModel.uiState.value.qrSvgForModal)
        assertEquals(2, viewModel.uiState.value.backDepth)

        assertTrue(viewModel.navigateUp())

        assertNull(viewModel.uiState.value.qrSvgForModal)
        assertEquals("Photos", viewModel.uiState.value.currentPath)
        assertEquals(1, viewModel.uiState.value.backDepth)
    }

    @Test
    fun `initialPath loads requested directory immediately for NavHost destination`() = runTest {
        val nestedVm = FilesViewModel(
            initialPath = "Photos/2025",
            browseDirectoryUseCase = BrowseDirectoryUseCase(fileRepo),
            searchFilesUseCase = SearchFilesUseCase(fileRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = fileRepo,
            platformActions = platform,
        )

        assertEquals("Photos/2025", nestedVm.uiState.value.currentPath)
        assertEquals("Photos/2025", fileRepo.lastPath)
        assertFalse(nestedVm.uiState.value.hasLocalBackHandler)
        assertEquals(0, nestedVm.uiState.value.localBackDepth)
    }

    @Test
    fun `dismissLocalBackOverlay clears search without leaving current folder`() = runTest {
        viewModel.loadDirectory("Photos/2025")
        assertFalse(viewModel.uiState.value.hasLocalBackHandler)
        assertFalse(viewModel.dismissLocalBackOverlay())

        viewModel.onSearchQueryChanged("plage")
        assertTrue(viewModel.uiState.value.hasLocalBackHandler)
        assertEquals(1, viewModel.uiState.value.localBackDepth)

        assertTrue(viewModel.dismissLocalBackOverlay())
        assertFalse(viewModel.uiState.value.isSearchActive)
        assertFalse(viewModel.uiState.value.hasLocalBackHandler)
        assertEquals("Photos/2025", viewModel.uiState.value.currentPath)
    }

    @Test
    fun `cached root directory renders immediately while fresh listing loads in background`() = runTest {
        val cachedItem = FileItem("CachedDoc.pdf", "CachedDoc.pdf", false, 512L, SAMPLE_DATE, "application/pdf", false, 0)
        val freshItem = FileItem("FreshDoc.pdf", "FreshDoc.pdf", false, 1024L, SAMPLE_DATE, "application/pdf", false, 0)
        val networkGate = kotlinx.coroutines.CompletableDeferred<Resource<DirectoryContent>>()
        val cachedRepo = object : FileRepository {
            override fun getCachedRootDirectory(): DirectoryContent = DirectoryContent(
                currentPath = "",
                parentPath = null,
                breadcrumbs = listOf(Breadcrumb("Racine", "")),
                entries = listOf(cachedItem),
            )
            override suspend fun browse(
                path: String,
                sortBy: SortOption,
                sortOrder: SortDirection,
                showHidden: Boolean,
            ): Resource<DirectoryContent> = networkGate.await()
            override suspend fun search(
                query: String,
                path: String,
                showHidden: Boolean,
                category: fr.passerelle.client.core.domain.model.FileCategory?,
                sortBy: SortOption,
                sortOrder: SortDirection,
                limit: Int?,
                refresh: Boolean,
            ): Resource<fr.passerelle.client.core.domain.model.SearchResult> =
                Resource.Success(
                    fr.passerelle.client.core.domain.model.SearchResult(query, emptyList(), 0, false)
                )
            override suspend fun getThumbnail(path: String): Resource<ByteArray> = Resource.Error(AppError.NotFound)
            override suspend fun getDirectDownloadUrl(path: String, inline: Boolean): Resource<String> =
                Resource.Success("")
        }

        val swrVm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(cachedRepo),
            searchFilesUseCase = SearchFilesUseCase(cachedRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = cachedRepo,
            platformActions = platform,
            getCachedRootDirectoryUseCase = fr.passerelle.client.core.domain.usecase.GetCachedRootDirectoryUseCase(cachedRepo),
        )

        // Immediately visible from cache without blocking loading state
        assertEquals(listOf("CachedDoc.pdf"), swrVm.uiState.value.entries.map { it.name })
        assertFalse(swrVm.uiState.value.isLoading)

        // Fresh network response replaces cached entries seamlessly
        networkGate.complete(
            Resource.Success(
                DirectoryContent(
                    currentPath = "",
                    parentPath = null,
                    breadcrumbs = listOf(Breadcrumb("Racine", "")),
                    entries = listOf(freshItem),
                )
            )
        )
        assertEquals(listOf("FreshDoc.pdf"), swrVm.uiState.value.entries.map { it.name })
        assertFalse(swrVm.uiState.value.isLoading)
    }

    @Test
    fun `thumbnail prefetch limits concurrent requests to at most 4`() = runTest {
        var inFlight = 0
        var maxInFlight = 0
        val entries = (1..10).map { idx ->
            FileItem("img_$idx.jpg", "img_$idx.jpg", false, 1024L, SAMPLE_DATE, "image/jpeg", true, 0)
        }
        val throttledRepo = object : FileRepository {
            override suspend fun browse(
                path: String,
                sortBy: SortOption,
                sortOrder: SortDirection,
                showHidden: Boolean,
            ): Resource<DirectoryContent> = Resource.Success(
                DirectoryContent(
                    currentPath = path,
                    parentPath = null,
                    breadcrumbs = listOf(Breadcrumb("Racine", "")),
                    entries = entries,
                )
            )
            override suspend fun search(
                query: String,
                path: String,
                showHidden: Boolean,
                category: fr.passerelle.client.core.domain.model.FileCategory?,
                sortBy: SortOption,
                sortOrder: SortDirection,
                limit: Int?,
                refresh: Boolean,
            ): Resource<fr.passerelle.client.core.domain.model.SearchResult> =
                Resource.Success(
                    fr.passerelle.client.core.domain.model.SearchResult(query, emptyList(), 0, false)
                )
            override suspend fun getThumbnail(path: String): Resource<ByteArray> {
                inFlight += 1
                if (inFlight > maxInFlight) maxInFlight = inFlight
                kotlinx.coroutines.delay(50)
                inFlight -= 1
                return Resource.Success(byteArrayOf(1, 2, 3))
            }
            override suspend fun getDirectDownloadUrl(path: String, inline: Boolean): Resource<String> =
                Resource.Success("")
        }

        val vm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(throttledRepo),
            searchFilesUseCase = SearchFilesUseCase(throttledRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = throttledRepo,
            platformActions = platform,
        )

        advanceUntilIdle()
        assertEquals(10, vm.uiState.value.thumbnails.size)
        assertTrue(maxInFlight <= 4, "Expected at most 4 concurrent thumbnail fetches, observed $maxInFlight")
    }

    @Test
    fun `cached subdirectory renders immediately from memory without showing progress bar`() = runTest {
        val cachedPhoto = FileItem("vacances.jpg", "Photos/vacances.jpg", false, 2048L, SAMPLE_DATE, "image/jpeg", false, 0)
        val freshPhoto = FileItem("nouveau.jpg", "Photos/nouveau.jpg", false, 4096L, SAMPLE_DATE, "image/jpeg", false, 0)
        val networkGate = kotlinx.coroutines.CompletableDeferred<Resource<DirectoryContent>>()
        val cachedRepo = object : FileRepository {
            override fun getCachedDirectory(
                path: String,
                sortBy: SortOption,
                sortOrder: SortDirection,
                showHidden: Boolean,
            ): DirectoryContent? = if (path == "Photos") {
                DirectoryContent(
                    currentPath = "Photos",
                    parentPath = "",
                    breadcrumbs = listOf(Breadcrumb("Racine", ""), Breadcrumb("Photos", "Photos")),
                    entries = listOf(cachedPhoto),
                )
            } else {
                null
            }

            override suspend fun browse(
                path: String,
                sortBy: SortOption,
                sortOrder: SortDirection,
                showHidden: Boolean,
            ): Resource<DirectoryContent> = networkGate.await()

            override suspend fun search(
                query: String,
                path: String,
                showHidden: Boolean,
                category: fr.passerelle.client.core.domain.model.FileCategory?,
                sortBy: SortOption,
                sortOrder: SortDirection,
                limit: Int?,
                refresh: Boolean,
            ): Resource<fr.passerelle.client.core.domain.model.SearchResult> =
                Resource.Success(
                    fr.passerelle.client.core.domain.model.SearchResult(query, emptyList(), 0, false)
                )

            override suspend fun getThumbnail(path: String): Resource<ByteArray> = Resource.Error(AppError.NotFound)

            override suspend fun getDirectDownloadUrl(path: String, inline: Boolean): Resource<String> =
                Resource.Success("")
        }

        val vm = FilesViewModel(
            initialPath = "Photos",
            browseDirectoryUseCase = BrowseDirectoryUseCase(cachedRepo),
            searchFilesUseCase = SearchFilesUseCase(cachedRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = cachedRepo,
            platformActions = platform,
            getCachedDirectoryUseCase = fr.passerelle.client.core.domain.usecase.GetCachedDirectoryUseCase(cachedRepo),
        )

        assertEquals(listOf("vacances.jpg"), vm.uiState.value.entries.map { it.name })
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isLoadingIndicatorVisible)

        networkGate.complete(
            Resource.Success(
                DirectoryContent(
                    currentPath = "Photos",
                    parentPath = "",
                    breadcrumbs = listOf(Breadcrumb("Racine", ""), Breadcrumb("Photos", "Photos")),
                    entries = listOf(freshPhoto),
                )
            )
        )
        assertEquals(listOf("nouveau.jpg"), vm.uiState.value.entries.map { it.name })
        assertFalse(vm.uiState.value.isLoadingIndicatorVisible)
    }

    @Test
    fun `search supports scope toggle, category filter, forced refresh, and open parent folder`() = runTest {
        viewModel.loadDirectory("Photos/Vacances")
        fileRepo.nextSearchTotalCount = 350
        fileRepo.nextSearchTruncated = true

        viewModel.onSearchQueryChanged("plage")
        assertEquals("Photos/Vacances", fileRepo.lastSearchPath)
        assertEquals(350, viewModel.uiState.value.searchTotalCount)
        assertTrue(viewModel.uiState.value.searchTruncated)
        assertFalse(fileRepo.lastSearchRefresh)

        viewModel.onToggleSearchScope()
        assertTrue(viewModel.uiState.value.searchAllRoots)
        assertEquals("", fileRepo.lastSearchPath)

        viewModel.onSearchCategorySelected(fr.passerelle.client.core.domain.model.FileCategory.IMAGE)
        assertEquals(fr.passerelle.client.core.domain.model.FileCategory.IMAGE, fileRepo.lastSearchCategory)

        viewModel.refresh()
        assertTrue(fileRepo.lastSearchRefresh)

        viewModel.openParentFolder(fileRepo.file)
        assertFalse(viewModel.uiState.value.isSearchActive)
        assertEquals("Photos", fileRepo.lastPath)
    }

    @Test
    fun `search conflates rapid intermediate queries while a request is in flight`() = runTest {
        val firstGate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val executedQueries = mutableListOf<String>()
        val gatingRepo = object : FileRepository {
            override suspend fun browse(
                path: String,
                sortBy: SortOption,
                sortOrder: SortDirection,
                showHidden: Boolean,
            ): Resource<DirectoryContent> = Resource.Success(
                DirectoryContent(path, null, listOf(Breadcrumb("Racine", "")), emptyList())
            )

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
                executedQueries.add(query)
                if (query == "p") {
                    firstGate.await()
                }
                return Resource.Success(
                    fr.passerelle.client.core.domain.model.SearchResult(query, emptyList(), 0, false)
                )
            }

            override suspend fun getThumbnail(path: String): Resource<ByteArray> = Resource.Error(AppError.NotFound)
            override suspend fun getDirectDownloadUrl(path: String, inline: Boolean): Resource<String> =
                Resource.Success("")
        }

        val vm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(gatingRepo),
            searchFilesUseCase = SearchFilesUseCase(gatingRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = gatingRepo,
            platformActions = platform,
        )

        // First query starts immediately; subsequent rapid keystrokes while in-flight are conflated
        vm.onSearchQueryChanged("p")
        vm.onSearchQueryChanged("pl")
        vm.onSearchQueryChanged("pla")
        vm.onSearchQueryChanged("plage")
        firstGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("p", "plage"), executedQueries)
    }

    @Test
    fun `rename validates name locally, updates inspected item, refreshes directory, and emits snackbar`() = runTest {
        viewModel.onInspectItem(fileRepo.file)
        viewModel.openRenameDialog(fileRepo.file)
        assertEquals("plage.jpg", viewModel.uiState.value.renameDialog?.newName)

        viewModel.onRenameNameChanged("bad/name.jpg")
        viewModel.confirmRename()
        assertEquals(true, viewModel.uiState.value.renameDialog?.validationError)
        assertTrue(fileRepo.renameCalls.isEmpty())

        viewModel.onRenameNameChanged("soleil.jpg")
        val browseCountBefore = fileRepo.browseCallCount
        viewModel.events.test {
            viewModel.confirmRename()
            assertEquals(listOf(Triple("Photos/plage.jpg", "soleil.jpg", false)), fileRepo.renameCalls)
            assertNull(viewModel.uiState.value.renameDialog)
            assertEquals("soleil.jpg", viewModel.uiState.value.selectedItem?.name)
            assertEquals("Photos/soleil.jpg", viewModel.uiState.value.selectedItem?.path)
            assertTrue(fileRepo.browseCallCount > browseCountBefore)
            assertEquals(
                FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.FILE_RENAMED, count = 1, secondaryCount = 0),
                awaitItem(),
            )
        }
    }

    @Test
    fun `rename conflict opens overwrite dialog and confirm retries with overwrite true`() = runTest {
        fileRepo.nextRenameResult = { path, newName, overwrite ->
            if (!overwrite) {
                Resource.Error(AppError.AlreadyExists())
            } else {
                Resource.Success(
                    fr.passerelle.client.core.domain.model.FileRenameResult(
                        entry = fileRepo.file.copy(name = newName, path = "Photos/$newName"),
                        updatedShareCount = 2L,
                    )
                )
            }
        }

        viewModel.openRenameDialog(fileRepo.file)
        viewModel.onRenameNameChanged("existing.jpg")
        viewModel.confirmRename()

        assertNotNull(viewModel.uiState.value.renameDialog)
        assertNotNull(viewModel.uiState.value.overwriteConfirm)

        viewModel.events.test {
            viewModel.confirmOverwrite()
            assertEquals(
                listOf(
                    Triple("Photos/plage.jpg", "existing.jpg", false),
                    Triple("Photos/plage.jpg", "existing.jpg", true),
                ),
                fileRepo.renameCalls,
            )
            assertNull(viewModel.uiState.value.overwriteConfirm)
            assertNull(viewModel.uiState.value.renameDialog)
            assertEquals(
                FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.FILE_RENAMED, count = 1, secondaryCount = 2),
                awaitItem(),
            )
        }
    }

    @Test
    fun `delete preview loads affected shares and confirm deletes, clears selection and inspector, and emits snackbar`() = runTest {
        fileRepo.nextPreviewDeleteResult = Resource.Success(
            fr.passerelle.client.core.domain.model.FileDeletePreview(affectedShareCount = 3L)
        )
        fileRepo.nextDeleteResult = Resource.Success(
            fr.passerelle.client.core.domain.model.FileDeleteResult(deletedCount = 2L, revokedShareCount = 3L)
        )

        viewModel.onInspectItem(fileRepo.file)
        viewModel.enterSelectionMode(fileRepo.file)
        viewModel.toggleItemSelection(fileRepo.dir)

        viewModel.openDeleteDialog(listOf(fileRepo.file, fileRepo.dir))
        assertEquals(listOf(listOf("Photos/plage.jpg", "Photos")), fileRepo.previewDeleteCalls)
        assertEquals(3L, viewModel.uiState.value.deleteDialog?.affectedShareCount)
        assertEquals(true, viewModel.uiState.value.deleteDialog?.hasDirectory)

        viewModel.events.test {
            viewModel.confirmDelete()
            assertEquals(listOf(listOf("Photos/plage.jpg", "Photos")), fileRepo.deleteCalls)
            assertNull(viewModel.uiState.value.deleteDialog)
            assertFalse(viewModel.uiState.value.isSelectionMode)
            assertTrue(viewModel.uiState.value.selectedPaths.isEmpty())
            assertNull(viewModel.uiState.value.selectedItem)
            assertEquals(
                FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.FILES_DELETED, count = 2, secondaryCount = 3),
                awaitItem(),
            )
        }
    }

    @Test
    fun `copy destination picker browses directories, checks writable state, and handles overwrite conflict`() = runTest {
        val roSubdir = FileItem("ReadOnlySub", "ReadOnlySub", true, null, SAMPLE_DATE, null, false, 0, isWritable = false)
        val rwSubdir = FileItem("Dest", "Dest", true, null, SAMPLE_DATE, null, false, 0, isWritable = true)
        fileRepo.browseResultsByPath[""] = DirectoryContent(
            currentPath = "",
            parentPath = null,
            breadcrumbs = listOf(Breadcrumb("Racine", "")),
            entries = listOf(roSubdir, rwSubdir, fileRepo.file),
            isWritable = false,
        )
        fileRepo.browseResultsByPath["ReadOnlySub"] = DirectoryContent(
            currentPath = "ReadOnlySub",
            parentPath = "",
            breadcrumbs = listOf(Breadcrumb("Racine", ""), Breadcrumb("ReadOnlySub", "ReadOnlySub")),
            entries = emptyList(),
            isWritable = false,
        )
        fileRepo.browseResultsByPath["Dest"] = DirectoryContent(
            currentPath = "Dest",
            parentPath = "",
            breadcrumbs = listOf(Breadcrumb("Racine", ""), Breadcrumb("Dest", "Dest")),
            entries = emptyList(),
            isWritable = true,
        )
        rootRepo.rootsFlow.value = listOf(
            fr.passerelle.client.core.domain.model.RootFolder("r1", "ReadOnlySub", "/ro", false, isReadOnly = true),
            fr.passerelle.client.core.domain.model.RootFolder("r2", "Dest", "/rw", false, isReadOnly = false),
        )
        fileRepo.nextCopyResult = { paths, dest, overwrite ->
            if (!overwrite) {
                Resource.Error(AppError.AlreadyExists())
            } else {
                Resource.Success(paths.map { fileRepo.file.copy(path = "$dest/${it.substringAfterLast('/')}") })
            }
        }

        viewModel.loadDirectory("ReadOnlySub")
        assertTrue(viewModel.uiState.value.hasWritableRoot)
        assertFalse(viewModel.uiState.value.isCurrentDirectoryWritable)

        viewModel.openCopyPicker(listOf(fileRepo.readOnlyFile))
        val rootPicker = viewModel.uiState.value.destinationPicker
        assertNotNull(rootPicker)
        assertEquals("", rootPicker.currentPath)
        assertEquals(listOf("Dest"), rootPicker.directories.map { it.name })
        assertFalse(rootPicker.isCurrentDirWritable)

        viewModel.navigateDestinationPicker("Dest")
        assertTrue(viewModel.uiState.value.destinationPicker!!.isCurrentDirWritable)

        viewModel.navigateDestinationPickerUp()
        assertEquals("", viewModel.uiState.value.destinationPicker!!.currentPath)

        viewModel.navigateDestinationPicker("Dest")

        viewModel.confirmDestinationPicker()
        assertNotNull(viewModel.uiState.value.overwriteConfirm)

        viewModel.events.test {
            viewModel.confirmOverwrite()
            assertEquals(
                listOf(
                    Triple(listOf("ReadOnly/archive.zip"), "Dest", false),
                    Triple(listOf("ReadOnly/archive.zip"), "Dest", true),
                ),
                fileRepo.copyCalls,
            )
            assertNull(viewModel.uiState.value.overwriteConfirm)
            assertNull(viewModel.uiState.value.destinationPicker)
            assertEquals(
                FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.FILES_COPIED, count = 1, secondaryCount = 0),
                awaitItem(),
            )
        }
    }

    @Test
    fun `move destination picker moves selected items, clears selection, and emits snackbar`() = runTest {
        fileRepo.browseResultsByPath["Dest"] = DirectoryContent(
            currentPath = "Dest",
            parentPath = "",
            breadcrumbs = listOf(Breadcrumb("Racine", ""), Breadcrumb("Dest", "Dest")),
            entries = emptyList(),
            isWritable = true,
        )
        fileRepo.nextMoveResult = { paths, dest, _ ->
            Resource.Success(
                fr.passerelle.client.core.domain.model.FileMoveResult(
                    entries = paths.map { fileRepo.file.copy(path = "$dest/${it.substringAfterLast('/')}") },
                    updatedShareCount = 1L,
                )
            )
        }

        viewModel.enterSelectionMode(fileRepo.file)
        viewModel.openMovePicker(listOf(fileRepo.file))
        viewModel.navigateDestinationPicker("Dest")

        viewModel.events.test {
            viewModel.confirmDestinationPicker()
            assertEquals(listOf(Triple(listOf("Photos/plage.jpg"), "Dest", false)), fileRepo.moveCalls)
            assertNull(viewModel.uiState.value.destinationPicker)
            assertFalse(viewModel.uiState.value.isSelectionMode)
            assertTrue(viewModel.uiState.value.selectedPaths.isEmpty())
            assertEquals(
                FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.FILES_MOVED, count = 1, secondaryCount = 1),
                awaitItem(),
            )
        }
    }

    @Test
    fun `multi-selection toggles, selects all, disables move and delete for read-only items, and navigateUp clears selection first`() = runTest {
        val roItem = FileItem("notes.txt", "Photos/notes.txt", false, 100L, SAMPLE_DATE, "text/plain", false, 0, isWritable = false)
        fileRepo.browseResultsByPath["Photos"] = DirectoryContent(
            currentPath = "Photos",
            parentPath = "",
            breadcrumbs = listOf(Breadcrumb("Racine", ""), Breadcrumb("Photos", "Photos")),
            entries = listOf(fileRepo.file, roItem),
            isWritable = true,
        )
        rootRepo.rootsFlow.value = listOf(
            fr.passerelle.client.core.domain.model.RootFolder("r1", "Photos", "/photos", false, isReadOnly = false)
        )

        viewModel.loadDirectory("Photos")
        viewModel.enterSelectionMode(fileRepo.file)
        assertTrue(viewModel.uiState.value.isSelectionMode)
        assertEquals(setOf("Photos/plage.jpg"), viewModel.uiState.value.selectedPaths)
        assertTrue(viewModel.uiState.value.canCopySelected)
        assertTrue(viewModel.uiState.value.canMoveSelected)
        assertTrue(viewModel.uiState.value.canDeleteSelected)

        viewModel.selectAll()
        assertEquals(setOf("Photos/plage.jpg", "Photos/notes.txt"), viewModel.uiState.value.selectedPaths)
        assertTrue(viewModel.uiState.value.canCopySelected)
        assertFalse(viewModel.uiState.value.canMoveSelected)
        assertFalse(viewModel.uiState.value.canDeleteSelected)

        assertTrue(viewModel.navigateUp())
        assertFalse(viewModel.uiState.value.isSelectionMode)
        assertTrue(viewModel.uiState.value.selectedPaths.isEmpty())
        assertEquals("Photos", viewModel.uiState.value.currentPath)
    }

    @Test
    fun `virtual multi-root top level allows copy when writable root exists but disallows rename move and delete of root entries`() = runTest {
        val rootOne = FileItem("Photos", "Photos", true, null, SAMPLE_DATE, null, false, 0, isWritable = true)
        val rootTwo = FileItem("Archives", "Archives", true, null, SAMPLE_DATE, null, false, 0, isWritable = false)
        fileRepo.browseResultsByPath[""] = DirectoryContent(
            currentPath = "",
            parentPath = null,
            breadcrumbs = listOf(Breadcrumb("Racine", "")),
            entries = listOf(rootOne, rootTwo),
            isWritable = false,
        )
        rootRepo.rootsFlow.value = listOf(
            fr.passerelle.client.core.domain.model.RootFolder("r1", "Photos", "/photos", false, isReadOnly = false),
            fr.passerelle.client.core.domain.model.RootFolder("r2", "Archives", "/archives", false, isReadOnly = true),
        )

        viewModel.loadDirectory("")
        val state = viewModel.uiState.value
        assertTrue(state.isVirtualMultiRootTopLevel())
        assertFalse(state.canRenameItem(rootOne))
        assertFalse(state.canMoveItem(rootOne))
        assertFalse(state.canDeleteItem(rootOne))
        assertTrue(state.canCopyItem(rootOne))
        assertTrue(state.canCopyItem(rootTwo))
    }

    @Test
    fun `createFolder dialog validates name, creates folder in current dir, and emits snackbar`() = runTest {
        viewModel.openCreateFolderDialog()
        assertNotNull(viewModel.uiState.value.createFolderDialog)

        viewModel.onCreateFolderNameChanged("bad/name")
        viewModel.confirmCreateFolder()
        assertTrue(viewModel.uiState.value.createFolderDialog?.validationError == true)
        assertTrue(fileRepo.createDirCalls.isEmpty())

        viewModel.onCreateFolderNameChanged("2026")
        viewModel.events.test {
            viewModel.confirmCreateFolder()
            assertEquals(listOf("" to "2026"), fileRepo.createDirCalls)
            assertNull(viewModel.uiState.value.createFolderDialog)
            assertEquals(
                FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.FOLDER_CREATED),
                awaitItem(),
            )
        }
    }

    @Test
    fun `uploadFiles handles overwrite confirmation on AlreadyExists and emits snackbar`() = runTest {
        val picked = listOf(
            fr.passerelle.client.core.platform.PickedFile("note.txt", "text/plain", "hello".encodeToByteArray())
        )
        fileRepo.nextUploadResult = { _, files, overwrite ->
            if (!overwrite) {
                Resource.Error(AppError.AlreadyExists())
            } else {
                Resource.Success(files.map { fileRepo.file.copy(name = it.name, path = it.name) })
            }
        }

        viewModel.uploadFiles(picked)
        val confirm = viewModel.uiState.value.overwriteConfirm
        assertNotNull(confirm)
        assertTrue(confirm.action is PendingOverwriteAction.Upload)

        viewModel.events.test {
            viewModel.confirmOverwrite()
            assertEquals(2, fileRepo.uploadCalls.size)
            assertFalse(fileRepo.uploadCalls[0].third)
            assertTrue(fileRepo.uploadCalls[1].third)
            assertNull(viewModel.uiState.value.overwriteConfirm)
            assertNull(viewModel.uiState.value.uploadProgress)
            assertEquals(
                FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.FILES_UPLOADED, count = 1),
                awaitItem(),
            )
        }
    }

    @Test
    fun `text editor tracks dirty state, detects conflict, and supports reload or force overwrite`() = runTest {
        val mdItem = FileItem("todo.md", "todo.md", false, 7L, SAMPLE_DATE, "text/markdown", false, 0, isWritable = true)
        assertTrue(isEditableTextFile(mdItem))
        assertFalse(isEditableTextFile(fileRepo.file))

        viewModel.openTextEditor(mdItem)
        val opened = viewModel.uiState.value.textEditor
        assertNotNull(opened)
        assertEquals("# Hello", opened.content)
        assertFalse(opened.isDirty)

        viewModel.onTextEditorContentChanged("# Updated")
        assertTrue(viewModel.uiState.value.textEditor!!.isDirty)

        // Closing while dirty prompts discard confirmation
        viewModel.requestCloseTextEditor()
        assertTrue(viewModel.uiState.value.textEditor!!.showDiscardConfirm)
        viewModel.dismissDiscardTextEditorConfirm()
        assertFalse(viewModel.uiState.value.textEditor!!.showDiscardConfirm)

        // Save conflict surfaces conflict banner
        fileRepo.nextWriteTextResult = { _, _, expected ->
            if (expected != null) Resource.Error(AppError.Conflict()) else Resource.Success(mdItem)
        }
        viewModel.saveTextEditor()
        assertTrue(viewModel.uiState.value.textEditor!!.hasConflict)

        // Force overwrite passes expectedModifiedAt = null and clears conflict
        viewModel.events.test {
            viewModel.saveTextEditor(forceOverwrite = true)
            assertEquals(2, fileRepo.writeTextCalls.size)
            assertEquals(SAMPLE_DATE, fileRepo.writeTextCalls[0].third)
            assertNull(fileRepo.writeTextCalls[1].third)
            assertFalse(viewModel.uiState.value.textEditor!!.hasConflict)
            assertFalse(viewModel.uiState.value.textEditor!!.isDirty)
            assertEquals(
                FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.FILE_SAVED),
                awaitItem(),
            )
        }
    }

    @Test
    fun `markdown files open in preview mode by default and toggle to edit while plain text stays in edit mode`() = runTest {
        val mdItem = FileItem("notes.md", "notes.md", false, 12L, SAMPLE_DATE, "text/markdown", false, 0, isWritable = true)
        val txtItem = FileItem("notes.txt", "notes.txt", false, 12L, SAMPLE_DATE, "text/plain", false, 0, isWritable = true)

        assertTrue(isMarkdownFile(mdItem))
        assertFalse(isMarkdownFile(txtItem))

        viewModel.openTextEditor(mdItem)
        val mdEditor = viewModel.uiState.value.textEditor
        assertNotNull(mdEditor)
        assertTrue(mdEditor.isMarkdown)
        assertEquals(TextEditorViewMode.PREVIEW, mdEditor.viewMode)

        viewModel.setTextEditorViewMode(TextEditorViewMode.EDIT)
        assertEquals(TextEditorViewMode.EDIT, viewModel.uiState.value.textEditor?.viewMode)

        viewModel.setTextEditorViewMode(TextEditorViewMode.PREVIEW)
        assertEquals(TextEditorViewMode.PREVIEW, viewModel.uiState.value.textEditor?.viewMode)

        viewModel.openTextEditor(txtItem)
        val txtEditor = viewModel.uiState.value.textEditor
        assertNotNull(txtEditor)
        assertFalse(txtEditor.isMarkdown)
        assertEquals(TextEditorViewMode.EDIT, txtEditor.viewMode)

        // Non-markdown files ignore switching to preview mode
        viewModel.setTextEditorViewMode(TextEditorViewMode.PREVIEW)
        assertEquals(TextEditorViewMode.EDIT, viewModel.uiState.value.textEditor?.viewMode)
    }

    @Test
    fun `confirmCollectionShare creates collection from multi-selection and clears selection`() = runTest {
        val shareRepo = FakeShareRepositoryForFilesVm()
        val fileRepo = FakeFileRepositoryForVm()
        val vm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(fileRepo),
            searchFilesUseCase = SearchFilesUseCase(fileRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = fileRepo,
            platformActions = FakePlatformActionsForFilesVm(),
            createCollectionShareUseCase = fr.passerelle.client.core.domain.usecase.CreateCollectionShareUseCase(shareRepo),
        )
        vm.enterSelectionMode(fileRepo.file)
        vm.openCollectionShareDialog()
        vm.onCollectionTitleChanged("My Bundle")
        vm.events.test {
            vm.confirmCollectionShare()
            assertEquals(
                FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.COLLECTION_CREATED),
                awaitItem(),
            )
        }
        assertFalse(vm.uiState.value.isSelectionMode)
        assertEquals(1, shareRepo.shares.size)
        assertEquals("My Bundle", shareRepo.shares.first().targetName)
        assertEquals(
            fr.passerelle.client.core.domain.model.ShareKind.COLLECTION,
            shareRepo.shares.first().kind,
        )
        assertNotNull(vm.uiState.value.createdCollectionUrl)
    }

    @Test
    fun `openFilePreview shows cached thumbnail then loads full resolution image bytes`() = runTest {
        val shareRepo = FakeShareRepositoryForFilesVm()
        val fileRepo = FakeFileRepositoryForVm()
        val deferredFull = kotlinx.coroutines.CompletableDeferred<Resource<ByteArray>>()
        val cachedThumb = byteArrayOf(7, 8, 9)
        val fullImage = byteArrayOf(42, 43, 44, 45, 46)
        fileRepo.nextThumbnailResult = { Resource.Success(cachedThumb) }
        fileRepo.nextFileBytesResult = { deferredFull.await() }

        val vm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(fileRepo),
            searchFilesUseCase = SearchFilesUseCase(fileRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = fileRepo,
            platformActions = FakePlatformActionsForFilesVm(),
        )
        advanceUntilIdle()
        // Wait for thumbnail prefetch from initial browse to populate thumbnailCache
        assertTrue(fileRepo.file.path in vm.uiState.value.thumbnails)

        vm.openFilePreview(fileRepo.file)
        val loadingState = vm.uiState.value.filePreviewDialog
        assertNotNull(loadingState)
        assertTrue(loadingState.isLoading)
        assertEquals(cachedThumb.toList(), loadingState.thumbnailBytes?.toList())
        assertNull(loadingState.imageBytes)

        deferredFull.complete(Resource.Success(fullImage))
        advanceUntilIdle()

        val loadedState = vm.uiState.value.filePreviewDialog
        assertNotNull(loadedState)
        assertFalse(loadedState.isLoading)
        assertEquals(fullImage.toList(), loadedState.imageBytes?.toList())
        assertEquals(cachedThumb.toList(), loadedState.thumbnailBytes?.toList())
        assertNull(loadedState.error)
        assertEquals(listOf(fileRepo.file.path), fileRepo.fileBytesCalls)
    }

    @Test
    fun `openFilePreview falls back to thumbnail when getFileBytes fails`() = runTest {
        val shareRepo = FakeShareRepositoryForFilesVm()
        val fileRepo = FakeFileRepositoryForVm()
        val fallbackThumb = byteArrayOf(1, 2, 3)
        fileRepo.nextThumbnailResult = { Resource.Success(fallbackThumb) }
        fileRepo.nextFileBytesResult = { Resource.Error(AppError.NetworkError) }

        val vm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(fileRepo),
            searchFilesUseCase = SearchFilesUseCase(fileRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = fileRepo,
            platformActions = FakePlatformActionsForFilesVm(),
        )
        val uncachedImage = fileRepo.file.copy(name = "other.jpg", path = "Photos/other.jpg", hasThumbnail = false)
        vm.openFilePreview(uncachedImage)
        advanceUntilIdle()

        val preview = vm.uiState.value.filePreviewDialog
        assertNotNull(preview)
        assertFalse(preview.isLoading)
        assertNull(preview.imageBytes)
        assertEquals(fallbackThumb.toList(), preview.thumbnailBytes?.toList())
        assertTrue(uncachedImage.path in fileRepo.thumbnailCalls)
    }

    @Test
    fun `openFilePreview skips getFileBytes and uses thumbnail for images over 20 MiB`() = runTest {
        val shareRepo = FakeShareRepositoryForFilesVm()
        val fileRepo = FakeFileRepositoryForVm()
        val thumb = byteArrayOf(5, 6, 7)
        fileRepo.nextThumbnailResult = { Resource.Success(thumb) }

        val vm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(fileRepo),
            searchFilesUseCase = SearchFilesUseCase(fileRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = fileRepo,
            platformActions = FakePlatformActionsForFilesVm(),
        )
        val hugeImage = fileRepo.file.copy(
            name = "panorama.jpg",
            path = "Photos/panorama.jpg",
            sizeBytes = 25L * 1024L * 1024L,
            hasThumbnail = false,
        )
        vm.openFilePreview(hugeImage)
        advanceUntilIdle()

        val preview = vm.uiState.value.filePreviewDialog
        assertNotNull(preview)
        assertFalse(preview.isLoading)
        assertNull(preview.imageBytes)
        assertEquals(thumb.toList(), preview.thumbnailBytes?.toList())
        assertTrue(fileRepo.fileBytesCalls.isEmpty())
        assertEquals(listOf(hugeImage.path), fileRepo.thumbnailCalls.filter { it == hugeImage.path })
    }

    @Test
    fun `openFilePreview ignores stale response after dismissFilePreview`() = runTest {
        val shareRepo = FakeShareRepositoryForFilesVm()
        val fileRepo = FakeFileRepositoryForVm()
        val deferredFull = kotlinx.coroutines.CompletableDeferred<Resource<ByteArray>>()
        fileRepo.nextFileBytesResult = { deferredFull.await() }

        val vm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(fileRepo),
            searchFilesUseCase = SearchFilesUseCase(fileRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = fileRepo,
            platformActions = FakePlatformActionsForFilesVm(),
        )
        vm.openFilePreview(fileRepo.file)
        assertNotNull(vm.uiState.value.filePreviewDialog)

        vm.dismissFilePreview()
        assertNull(vm.uiState.value.filePreviewDialog)

        deferredFull.complete(Resource.Success(byteArrayOf(99, 100)))
        advanceUntilIdle()

        assertNull(vm.uiState.value.filePreviewDialog)
    }

    @Test
    fun `file request dialog defaults to GB and submits bytes for selected unit`() = runTest {
        val shareRepo = FakeShareRepositoryForFilesVm()
        val fileRepo = FakeFileRepositoryForVm()
        val reqRepo = FakeFileRequestRepositoryForFilesVm()
        val vm = FilesViewModel(
            browseDirectoryUseCase = BrowseDirectoryUseCase(fileRepo),
            searchFilesUseCase = SearchFilesUseCase(fileRepo),
            createShareUseCase = CreateShareUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            fileRepository = fileRepo,
            platformActions = FakePlatformActionsForFilesVm(),
            createFileRequestUseCase = fr.passerelle.client.core.domain.usecase.CreateFileRequestUseCase(reqRepo),
        )

        vm.openFileRequestDialog(fileRepo.dir)
        val initialDialog = vm.uiState.value.fileRequestDialog
        assertNotNull(initialDialog)
        assertEquals(fr.passerelle.client.core.domain.model.FileSizeUnit.GB, initialDialog.maxFileSizeUnit)

        vm.updateFileRequestDialog(initialDialog.copy(maxFileSizeText = "2"))
        vm.submitFileRequest()
        advanceUntilIdle()
        assertEquals(2L * 1024L * 1024L * 1024L, reqRepo.lastCreateParams?.maxFileSizeBytes)

        vm.openFileRequestDialog(fileRepo.dir)
        val secondDialog = vm.uiState.value.fileRequestDialog!!
        vm.updateFileRequestDialog(
            secondDialog.copy(
                maxFileSizeText = "250",
                maxFileSizeUnit = fr.passerelle.client.core.domain.model.FileSizeUnit.MB,
            )
        )
        vm.submitFileRequest()
        advanceUntilIdle()
        assertEquals(250L * 1024L * 1024L, reqRepo.lastCreateParams?.maxFileSizeBytes)
    }
}

private class FakeFileRequestRepositoryForFilesVm :
    fr.passerelle.client.core.domain.repository.FileRequestRepository {
    private val flow = kotlinx.coroutines.flow.MutableStateFlow<List<fr.passerelle.client.core.domain.model.FileRequest>>(emptyList())
    var lastCreateParams: fr.passerelle.client.core.domain.model.CreateFileRequestParams? = null

    override fun observeFileRequests() = flow

    override suspend fun getFileRequests() = Resource.Success(flow.value)

    override suspend fun createFileRequest(
        params: fr.passerelle.client.core.domain.model.CreateFileRequestParams,
    ): Resource<fr.passerelle.client.core.domain.model.FileRequest> {
        lastCreateParams = params
        val created = fr.passerelle.client.core.domain.model.FileRequest(
            id = "req-1",
            slug = params.customSlug ?: "photos",
            publicUrl = "https://s.domaine.fr/r/photos",
            title = params.title,
            description = params.description,
            destinationPath = params.destinationPath,
            maxFileSizeBytes = params.maxFileSizeBytes,
            createdAt = SAMPLE_DATE,
        )
        flow.value = listOf(created) + flow.value
        return Resource.Success(created)
    }

    override suspend fun updateFileRequest(
        params: fr.passerelle.client.core.domain.model.UpdateFileRequestParams,
    ): Resource<fr.passerelle.client.core.domain.model.FileRequest> = Resource.Error(AppError.NotFound)

    override suspend fun deleteFileRequest(id: String): Resource<Unit> = Resource.Success(Unit)

    override suspend fun getFileRequestQrSvg(id: String): Resource<String> = Resource.Success("<svg/>")
}

private class SlowFileRepositoryForVm(
    private val delayMs: Long,
) : FileRepository {
    val file = FileItem("plage.jpg", "Photos/plage.jpg", false, 1024L, SAMPLE_DATE, "image/jpeg", false, 0)

    override suspend fun browse(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Boolean,
    ): Resource<DirectoryContent> {
        kotlinx.coroutines.delay(delayMs)
        return Resource.Success(
            DirectoryContent(
                currentPath = path,
                parentPath = null,
                breadcrumbs = listOf(Breadcrumb("Racine", "")),
                entries = listOf(file),
            )
        )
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
        kotlinx.coroutines.delay(delayMs)
        return Resource.Success(
            fr.passerelle.client.core.domain.model.SearchResult(query, listOf(file), 1, false)
        )
    }

    override suspend fun getThumbnail(path: String): Resource<ByteArray> =
        Resource.Success(byteArrayOf(7, 8, 9))

    override suspend fun getDirectDownloadUrl(path: String, inline: Boolean): Resource<String> =
        Resource.Success("https://s.domaine.fr/api/v1/files/download?path=$path&ticket=test-ticket")
}
