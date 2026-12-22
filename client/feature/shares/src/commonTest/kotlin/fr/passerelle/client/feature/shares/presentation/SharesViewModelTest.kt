package fr.passerelle.client.feature.shares.presentation

import app.cash.turbine.test
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.EncryptionMode
import fr.passerelle.client.core.domain.model.ShareKind
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.UpdateShareParams
import fr.passerelle.client.core.domain.repository.ShareRepository
import fr.passerelle.client.core.domain.usecase.CreateTextShareUseCase
import fr.passerelle.client.core.domain.usecase.DeleteShareUseCase
import fr.passerelle.client.core.domain.usecase.GetShareQrSvgUseCase
import fr.passerelle.client.core.domain.usecase.GetSharesUseCase
import fr.passerelle.client.core.domain.usecase.ObserveSharesUseCase
import fr.passerelle.client.core.domain.usecase.UpdateShareUseCase
import fr.passerelle.client.core.domain.usecase.UploadAndShareFileUseCase
import fr.passerelle.client.core.platform.PickedFile
import fr.passerelle.client.core.platform.PlatformActions
import fr.passerelle.client.core.platform.ShareOutcome
import fr.passerelle.client.core.platform.TextCryptoProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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

private val NOW = Instant.parse("2026-11-27T09:00:00Z")

private class FakeShareRepositoryForSharesVm : ShareRepository {
    val items = mutableListOf(
        ShareLink(
            id = "s-1",
            slug = "vacances",
            publicUrl = "https://s.domaine.fr/vacances",
            directDownloadUrl = "https://s.domaine.fr/d/vacances",
            targetName = "Vacances",
            relativePath = "Photos/Vacances",
            isDirectory = true,
            hasPassword = true,
            expiresAt = null,
            maxDownloads = 10,
            downloadCount = 2,
            isRevoked = false,
            isActive = true,
            createdAt = NOW,
            lastAccessedAt = null,
        ),
        ShareLink(
            id = "s-2",
            slug = "ancien",
            publicUrl = "https://s.domaine.fr/ancien",
            directDownloadUrl = "https://s.domaine.fr/d/ancien",
            targetName = "notes.txt",
            relativePath = "Docs/notes.txt",
            isDirectory = false,
            hasPassword = false,
            expiresAt = null,
            maxDownloads = 1,
            downloadCount = 1,
            isRevoked = true,
            isActive = false,
            createdAt = NOW,
            lastAccessedAt = NOW,
        ),
    )
    private val itemsFlow = MutableStateFlow(items.toList())

    var lastCreatedTextContent: String? = null
    var lastCreatedTextIsEncrypted: Boolean = false
    var lastCreatedTextEncryptionMode: EncryptionMode? = null
    var lastCreatedTextMaxDownloads: Long? = null

    override fun observeShares(): Flow<List<ShareLink>> = itemsFlow

    override suspend fun createShare(params: CreateShareParams): Resource<ShareLink> {
        val slug = params.customSlug ?: "nouveau"
        val created = ShareLink(
            id = "s-${items.size + 1}",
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
            createdAt = NOW,
            lastAccessedAt = null,
        )
        items.add(0, created)
        itemsFlow.value = items.toList()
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
    ): Resource<ShareLink> {
        lastCreatedTextContent = content
        lastCreatedTextIsEncrypted = isEncrypted
        lastCreatedTextEncryptionMode = encryptionMode
        lastCreatedTextMaxDownloads = maxDownloads
        val slug = customSlug ?: "texte"
        val created = ShareLink(
            id = "s-${items.size + 1}",
            slug = slug,
            publicUrl = "https://s.domaine.fr/$slug",
            directDownloadUrl = "https://s.domaine.fr/d/$slug",
            targetName = title ?: "Texte partagé",
            relativePath = "text:$slug",
            isDirectory = false,
            kind = ShareKind.TEXT,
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
            createdAt = NOW,
            lastAccessedAt = null,
        )
        items.add(0, created)
        itemsFlow.value = items.toList()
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
    ): Resource<ShareLink> {
        val slug = customSlug ?: "fichier"
        val created = ShareLink(
            id = "s-${items.size + 1}",
            slug = slug,
            publicUrl = "https://s.domaine.fr/$slug",
            directDownloadUrl = "https://s.domaine.fr/d/$slug",
            targetName = fileName,
            relativePath = fileName,
            isDirectory = false,
            kind = ShareKind.UPLOADED_FILE,
            fileSizeBytes = fileBytes.size.toLong(),
            mimeType = mimeType,
            hasPassword = !password.isNullOrEmpty(),
            expiresAt = null,
            maxDownloads = maxDownloads?.toInt(),
            downloadCount = 0,
            isRevoked = false,
            isActive = true,
            createdAt = NOW,
            lastAccessedAt = null,
        )
        items.add(0, created)
        itemsFlow.value = items.toList()
        return Resource.Success(created)
    }

    var loadDelayMs: Long = 0L
    var nextGetError: AppError? = null

    override suspend fun getShares(path: String?, activeOnly: Boolean): Resource<List<ShareLink>> {
        if (loadDelayMs > 0L) kotlinx.coroutines.delay(loadDelayMs)
        nextGetError?.let { err ->
            nextGetError = null
            return Resource.Error(err)
        }
        val list = items.toList()
        itemsFlow.value = list
        return Resource.Success(list)
    }

    var lastUpdateParams: UpdateShareParams? = null

    override suspend fun updateShare(params: UpdateShareParams): Resource<ShareLink> {
        lastUpdateParams = params
        val index = items.indexOfFirst { it.id == params.id }
        if (index < 0) return Resource.Error(AppError.NotFound)
        val old = items[index]
        val updated = old.copy(
            isRevoked = params.isRevoked ?: old.isRevoked,
            isActive = !(params.isRevoked ?: old.isRevoked),
            maxDownloads = if (params.clearMaxDownloads) null else params.maxDownloads ?: old.maxDownloads,
            allowFolderBrowse = params.allowFolderBrowse ?: old.allowFolderBrowse,
        )
        items[index] = updated
        itemsFlow.value = items.toList()
        return Resource.Success(updated)
    }

    override suspend fun deleteShare(id: String): Resource<Unit> {
        items.removeAll { it.id == id }
        itemsFlow.value = items.toList()
        return Resource.Success(Unit)
    }

    override suspend fun getShareQrSvg(id: String): Resource<String> =
        Resource.Success("<svg viewBox=\"0 0 21 21\"><rect x=\"0\" y=\"0\" width=\"1\" height=\"1\"/></svg>")
}

private class FakePlatformActionsForSharesVm : PlatformActions {
    override val deviceName: String = "Test"
    var copied: String? = null
    override fun copyToClipboard(text: String) { copied = text }
    override suspend fun shareLink(url: String, title: String): ShareOutcome = ShareOutcome.OPENED_NATIVE_SHEET
    override fun openExternalUrl(url: String) {}
}

@OptIn(ExperimentalCoroutinesApi::class)
class SharesViewModelTest {

    private val shareRepo = FakeShareRepositoryForSharesVm()
    private val platform = FakePlatformActionsForSharesVm()
    private val crypto = TextCryptoProvider()
    private lateinit var viewModel: SharesViewModel

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = SharesViewModel(
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            updateShareUseCase = UpdateShareUseCase(shareRepo),
            deleteShareUseCase = DeleteShareUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            createTextShareUseCase = CreateTextShareUseCase(shareRepo),
            uploadAndShareFileUseCase = UploadAndShareFileUseCase(shareRepo),
            textCryptoProvider = crypto,
            platformActions = platform,
        )
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial load populates shares and filter chips filter correctly`() = runTest {
        assertEquals(2, viewModel.uiState.value.filteredShares.size)

        viewModel.onFilterChanged(ShareFilter.ACTIVE)
        assertEquals(1, viewModel.uiState.value.filteredShares.size)
        assertEquals("vacances", viewModel.uiState.value.filteredShares.first().slug)

        viewModel.onFilterChanged(ShareFilter.INACTIVE)
        assertEquals(1, viewModel.uiState.value.filteredShares.size)
        assertEquals("ancien", viewModel.uiState.value.filteredShares.first().slug)

        viewModel.onFilterChanged(ShareFilter.ALL)
        viewModel.onSearchQueryChanged("Docs")
        assertEquals(1, viewModel.uiState.value.filteredShares.size)
    }

    @Test
    fun `createTextShare plaintext succeeds`() = runTest {
        viewModel.updateTextContent("Hello plaintext")
        viewModel.updateTextTitle("My Note")
        viewModel.createTextShare()

        assertEquals("Hello plaintext", shareRepo.lastCreatedTextContent)
        assertFalse(shareRepo.lastCreatedTextIsEncrypted)
        assertEquals(3, viewModel.uiState.value.allShares.size)
    }

    @Test
    fun `createTextShare E2EE fragment key encrypts and appends key fragment`() = runTest {
        viewModel.updateTextContent("Secret content")
        viewModel.updateTextEncrypted(true)
        viewModel.updateTextEncryptionMode(EncryptionMode.FRAGMENT_KEY)
        viewModel.createTextShare()

        assertNotNull(shareRepo.lastCreatedTextContent)
        assertTrue(shareRepo.lastCreatedTextIsEncrypted)
        assertEquals(EncryptionMode.FRAGMENT_KEY, shareRepo.lastCreatedTextEncryptionMode)
        assertNotNull(viewModel.uiState.value.createdSecretUrl)
        assertTrue(viewModel.uiState.value.createdSecretUrl!!.contains("#key="))
        assertEquals(viewModel.uiState.value.createdSecretUrl, platform.copied)
    }

    @Test
    fun `createTextShare E2EE passphrase encrypts successfully`() = runTest {
        viewModel.updateTextContent("Secret passphrase content")
        viewModel.updateTextEncrypted(true)
        viewModel.updateTextEncryptionMode(EncryptionMode.PASSPHRASE)
        viewModel.updateTextPassphrase("secret123")
        viewModel.createTextShare()

        assertNotNull(shareRepo.lastCreatedTextContent)
        assertTrue(shareRepo.lastCreatedTextIsEncrypted)
        assertEquals(EncryptionMode.PASSPHRASE, shareRepo.lastCreatedTextEncryptionMode)
    }

    @Test
    fun `createTextShare burn after reading sets max downloads to 1`() = runTest {
        viewModel.updateTextContent("Burn me")
        viewModel.updateTextBurnAfterReading(true)
        viewModel.createTextShare()

        assertEquals(1L, shareRepo.lastCreatedTextMaxDownloads)
    }

    @Test
    fun `uploadAndShareFile succeeds`() = runTest {
        val file = PickedFile(name = "doc.pdf", mimeType = "application/pdf", bytes = "pdfdata".encodeToByteArray())
        viewModel.uploadAndShareFile(file)

        assertEquals(3, viewModel.uiState.value.allShares.size)
        assertEquals("doc.pdf", viewModel.uiState.value.allShares.first().targetName)
        assertEquals(ShareKind.UPLOADED_FILE, viewModel.uiState.value.allShares.first().kind)
    }

    @Test
    fun `onIncomingShare populates text and file dialogs`() = runTest {
        viewModel.onIncomingShare(IncomingSharePayload.Text("Incoming note", "Note Title"))
        assertTrue(viewModel.uiState.value.showCreateTextDialog)
        assertEquals("Incoming note", viewModel.uiState.value.textContentInput)
        assertEquals("Note Title", viewModel.uiState.value.textTitleInput)

        viewModel.dismissCreateTextDialog()
        assertFalse(viewModel.uiState.value.showCreateTextDialog)

        val file = PickedFile("photo.png", "image/png", byteArrayOf(1, 2, 3))
        viewModel.onIncomingShare(IncomingSharePayload.File(file))
        assertTrue(viewModel.uiState.value.showUploadFileDialog)
        assertEquals(file, viewModel.uiState.value.uploadFile)
    }

    @Test
    fun `editing directory share updates allowFolderBrowse flag`() = runTest {
        val dirShare = ShareLink(
            id = "dir-1",
            slug = "album",
            publicUrl = "https://s.domaine.fr/album",
            directDownloadUrl = "https://s.domaine.fr/d/album",
            targetName = "Album",
            relativePath = "Photos/Album",
            isDirectory = true,
            kind = ShareKind.FILE,
            allowFolderBrowse = true,
            hasPassword = false,
            expiresAt = null,
            maxDownloads = null,
            downloadCount = 0,
            isRevoked = false,
            isActive = true,
            createdAt = kotlin.time.Instant.parse("2026-11-27T09:30:00Z"),
            lastAccessedAt = null,
        )
        shareRepo.items.add(dirShare)
        viewModel.openEditDialog(dirShare)
        viewModel.onEditAllowFolderBrowseChanged(false)
        viewModel.submitEdit()
        testScheduler.advanceUntilIdle()

        assertEquals(false, shareRepo.lastUpdateParams?.allowFolderBrowse)
    }

    @Test
    fun `file requests tab observes SSOT updates and edits or deletes requests`() = runTest {
        val reqRepo = FakeFileRequestRepositoryForSharesVm()
        val vm = SharesViewModel(
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            updateShareUseCase = UpdateShareUseCase(shareRepo),
            deleteShareUseCase = DeleteShareUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            createTextShareUseCase = CreateTextShareUseCase(shareRepo),
            uploadAndShareFileUseCase = UploadAndShareFileUseCase(shareRepo),
            textCryptoProvider = crypto,
            platformActions = platform,
            observeFileRequestsUseCase = fr.passerelle.client.core.domain.usecase.ObserveFileRequestsUseCase(reqRepo),
            refreshFileRequestsUseCase = fr.passerelle.client.core.domain.usecase.RefreshFileRequestsUseCase(reqRepo),
            updateFileRequestUseCase = fr.passerelle.client.core.domain.usecase.UpdateFileRequestUseCase(reqRepo),
            deleteFileRequestUseCase = fr.passerelle.client.core.domain.usecase.DeleteFileRequestUseCase(reqRepo),
            getFileRequestQrSvgUseCase = fr.passerelle.client.core.domain.usecase.GetFileRequestQrSvgUseCase(reqRepo),
        )

        // Simulate creation from :feature:files directly into the shared repository SSOT
        val created = (
            reqRepo.createFileRequest(
                fr.passerelle.client.core.domain.model.CreateFileRequestParams(
                    destinationPath = "rw/Inbox",
                    title = "Client Drop",
                )
            ) as Resource.Success
            ).data
        testScheduler.advanceUntilIdle()

        assertEquals(listOf(created), vm.uiState.value.fileRequests)

        vm.onTabSelected(SharesTab.REQUESTS)
        assertEquals(SharesTab.REQUESTS, vm.uiState.value.activeTab)

        vm.openEditRequestDialog(created)
        vm.updateEditRequestDialog(vm.uiState.value.editingRequest!!.copy(isRevoked = true))
        vm.submitEditRequest()
        testScheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value.fileRequests.first().isRevoked)

        vm.requestDeleteFileRequest(vm.uiState.value.fileRequests.first())
        vm.confirmDeleteFileRequest()
        testScheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value.fileRequests.isEmpty())
    }

    @Test
    fun `edit file request dialog initializes unit from bytes converts on submit and clears when blank`() = runTest {
        val reqRepo = FakeFileRequestRepositoryForSharesVm()
        val vm = SharesViewModel(
            observeSharesUseCase = ObserveSharesUseCase(shareRepo),
            getSharesUseCase = GetSharesUseCase(shareRepo),
            updateShareUseCase = UpdateShareUseCase(shareRepo),
            deleteShareUseCase = DeleteShareUseCase(shareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(shareRepo),
            createTextShareUseCase = CreateTextShareUseCase(shareRepo),
            uploadAndShareFileUseCase = UploadAndShareFileUseCase(shareRepo),
            textCryptoProvider = crypto,
            platformActions = platform,
            observeFileRequestsUseCase = fr.passerelle.client.core.domain.usecase.ObserveFileRequestsUseCase(reqRepo),
            refreshFileRequestsUseCase = fr.passerelle.client.core.domain.usecase.RefreshFileRequestsUseCase(reqRepo),
            updateFileRequestUseCase = fr.passerelle.client.core.domain.usecase.UpdateFileRequestUseCase(reqRepo),
            deleteFileRequestUseCase = fr.passerelle.client.core.domain.usecase.DeleteFileRequestUseCase(reqRepo),
            getFileRequestQrSvgUseCase = fr.passerelle.client.core.domain.usecase.GetFileRequestQrSvgUseCase(reqRepo),
        )

        val noLimit = (
            reqRepo.createFileRequest(
                fr.passerelle.client.core.domain.model.CreateFileRequestParams(
                    destinationPath = "rw/Inbox",
                    title = "No Limit",
                )
            ) as Resource.Success
            ).data
        vm.openEditRequestDialog(noLimit)
        assertEquals("", vm.uiState.value.editingRequest?.maxFileSizeText)
        assertEquals(fr.passerelle.client.core.domain.model.FileSizeUnit.GB, vm.uiState.value.editingRequest?.maxFileSizeUnit)

        val twoGb = 2L * 1024L * 1024L * 1024L
        val gbRequest = noLimit.copy(id = "req-gb", maxFileSizeBytes = twoGb)
        vm.openEditRequestDialog(gbRequest)
        assertEquals("2", vm.uiState.value.editingRequest?.maxFileSizeText)
        assertEquals(fr.passerelle.client.core.domain.model.FileSizeUnit.GB, vm.uiState.value.editingRequest?.maxFileSizeUnit)

        val fiveHundredMb = 500L * 1024L * 1024L
        val mbRequest = noLimit.copy(id = "req-mb", maxFileSizeBytes = fiveHundredMb)
        vm.openEditRequestDialog(mbRequest)
        assertEquals("500", vm.uiState.value.editingRequest?.maxFileSizeText)
        assertEquals(fr.passerelle.client.core.domain.model.FileSizeUnit.MB, vm.uiState.value.editingRequest?.maxFileSizeUnit)

        vm.openEditRequestDialog(noLimit)
        vm.updateEditRequestDialog(
            vm.uiState.value.editingRequest!!.copy(
                maxFileSizeText = "3",
                maxFileSizeUnit = fr.passerelle.client.core.domain.model.FileSizeUnit.GB,
            )
        )
        vm.submitEditRequest()
        testScheduler.advanceUntilIdle()
        assertEquals(3L * 1024L * 1024L * 1024L, reqRepo.lastUpdateParams?.maxFileSizeBytes)
        assertEquals(false, reqRepo.lastUpdateParams?.clearMaxFileSizeBytes)
        assertEquals(3L * 1024L * 1024L * 1024L, vm.uiState.value.fileRequests.first().maxFileSizeBytes)

        vm.openEditRequestDialog(vm.uiState.value.fileRequests.first())
        vm.updateEditRequestDialog(vm.uiState.value.editingRequest!!.copy(maxFileSizeText = "   "))
        vm.submitEditRequest()
        testScheduler.advanceUntilIdle()
        assertEquals(true, reqRepo.lastUpdateParams?.clearMaxFileSizeBytes)
        assertEquals(null, vm.uiState.value.fileRequests.first().maxFileSizeBytes)
    }

    @Test
    fun `pull-to-refresh indicator only appears on manual pull-to-refresh`() = runTest {
        val testDispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        val slowShareRepo = FakeShareRepositoryForSharesVm().apply { loadDelayMs = 200L }
        val slowReqRepo = FakeFileRequestRepositoryForSharesVm().apply { loadDelayMs = 200L }
        val vm = SharesViewModel(
            observeSharesUseCase = ObserveSharesUseCase(slowShareRepo),
            getSharesUseCase = GetSharesUseCase(slowShareRepo),
            updateShareUseCase = UpdateShareUseCase(slowShareRepo),
            deleteShareUseCase = DeleteShareUseCase(slowShareRepo),
            getShareQrSvgUseCase = GetShareQrSvgUseCase(slowShareRepo),
            createTextShareUseCase = CreateTextShareUseCase(slowShareRepo),
            uploadAndShareFileUseCase = UploadAndShareFileUseCase(slowShareRepo),
            textCryptoProvider = crypto,
            platformActions = platform,
            observeFileRequestsUseCase = fr.passerelle.client.core.domain.usecase.ObserveFileRequestsUseCase(slowReqRepo),
            refreshFileRequestsUseCase = fr.passerelle.client.core.domain.usecase.RefreshFileRequestsUseCase(slowReqRepo),
        )

        // Initial automatic load never shows pull-to-refresh
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoading)
        assertTrue(vm.uiState.value.isLoadingRequests)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)

        testScheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isLoadingRequests)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)

        // Programmatic refresh never shows pull-to-refresh
        vm.refresh(fromPullToRefresh = false)
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        testScheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)

        // Manual pull-to-refresh on Shares tab shows indicator until completion
        vm.refresh(fromPullToRefresh = true)
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoading)
        assertTrue(vm.uiState.value.isPullToRefreshVisible)
        testScheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)

        // Error on manual pull-to-refresh still resets indicator
        slowShareRepo.nextGetError = AppError.NetworkError
        vm.refresh(fromPullToRefresh = true)
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isPullToRefreshVisible)
        testScheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
        assertNotNull(vm.uiState.value.error)

        // Manual pull-to-refresh on Requests tab shows indicator until completion
        vm.onTabSelected(SharesTab.REQUESTS)
        testScheduler.advanceUntilIdle()
        vm.refresh(fromPullToRefresh = true)
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isLoadingRequests)
        assertTrue(vm.uiState.value.isPullToRefreshVisible)
        testScheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingRequests)
        assertFalse(vm.uiState.value.isPullToRefreshVisible)
    }
}

private class FakeFileRequestRepositoryForSharesVm :
    fr.passerelle.client.core.domain.repository.FileRequestRepository {
    private val flow = MutableStateFlow<List<fr.passerelle.client.core.domain.model.FileRequest>>(emptyList())
    var lastUpdateParams: fr.passerelle.client.core.domain.model.UpdateFileRequestParams? = null
    var loadDelayMs: Long = 0L

    override fun observeFileRequests() = flow

    override suspend fun getFileRequests(): Resource<List<fr.passerelle.client.core.domain.model.FileRequest>> {
        if (loadDelayMs > 0L) kotlinx.coroutines.delay(loadDelayMs)
        return Resource.Success(flow.value)
    }

    override suspend fun createFileRequest(
        params: fr.passerelle.client.core.domain.model.CreateFileRequestParams,
    ): Resource<fr.passerelle.client.core.domain.model.FileRequest> {
        val created = fr.passerelle.client.core.domain.model.FileRequest(
            id = "req-1",
            slug = params.customSlug ?: "client-drop",
            publicUrl = "https://s.domaine.fr/r/client-drop",
            title = params.title,
            description = params.description,
            destinationPath = params.destinationPath,
            maxFileSizeBytes = params.maxFileSizeBytes,
            createdAt = NOW,
        )
        flow.value = listOf(created) + flow.value
        return Resource.Success(created)
    }

    override suspend fun updateFileRequest(
        params: fr.passerelle.client.core.domain.model.UpdateFileRequestParams,
    ): Resource<fr.passerelle.client.core.domain.model.FileRequest> {
        lastUpdateParams = params
        val existing = flow.value.firstOrNull { it.id == params.id }
            ?: return Resource.Error(AppError.NotFound)
        val isRevoked = params.isRevoked ?: existing.isRevoked
        val maxFileSizeBytes = if (params.clearMaxFileSizeBytes) {
            null
        } else {
            params.maxFileSizeBytes ?: existing.maxFileSizeBytes
        }
        val updated = existing.copy(
            isRevoked = isRevoked,
            isActive = !isRevoked,
            maxFileSizeBytes = maxFileSizeBytes,
        )
        flow.value = flow.value.map { if (it.id == updated.id) updated else it }
        return Resource.Success(updated)
    }

    override suspend fun deleteFileRequest(id: String): Resource<Unit> {
        flow.value = flow.value.filterNot { it.id == id }
        return Resource.Success(Unit)
    }

    override suspend fun getFileRequestQrSvg(id: String) = Resource.Success("<svg/>")
}
