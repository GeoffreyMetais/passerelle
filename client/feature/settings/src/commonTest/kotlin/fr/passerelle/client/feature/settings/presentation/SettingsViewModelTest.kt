package fr.passerelle.client.feature.settings.presentation

import app.cash.turbine.test
import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.repository.AuthRepository
import fr.passerelle.client.core.domain.repository.RootFolderRepository
import fr.passerelle.client.core.domain.usecase.AddRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.DeleteRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.GetRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.LogoutUseCase
import fr.passerelle.client.core.domain.usecase.ObserveRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.UpdateRootFolderUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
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

    override fun observeRoots(): StateFlow<List<RootFolder>> = itemsFlow

    override suspend fun getRoots(): Resource<List<RootFolder>> {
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
    var logoutCalled = false
    var nextLogoutResult: Resource<Unit> = Resource.Success(Unit)

    override fun observeIsAuthenticated(): StateFlow<Boolean> = authenticated

    override suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<AuthSession> = error("Not used in SettingsViewModelTest")

    override suspend fun logout(): Resource<Unit> {
        logoutCalled = true
        if (nextLogoutResult is Resource.Success) {
            authenticated.value = false
        }
        return nextLogoutResult
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private lateinit var rootRepo: FakeRootFolderRepositoryForSettingsVm
    private lateinit var authRepo: FakeAuthRepositoryForSettingsVm
    private lateinit var viewModel: SettingsViewModel

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        rootRepo = FakeRootFolderRepositoryForSettingsVm()
        authRepo = FakeAuthRepositoryForSettingsVm()
        viewModel = SettingsViewModel(
            observeRootFoldersUseCase = ObserveRootFoldersUseCase(rootRepo),
            getRootFoldersUseCase = GetRootFoldersUseCase(rootRepo),
            addRootFolderUseCase = AddRootFolderUseCase(rootRepo),
            updateRootFolderUseCase = UpdateRootFolderUseCase(rootRepo),
            deleteRootFolderUseCase = DeleteRootFolderUseCase(rootRepo),
            logoutUseCase = LogoutUseCase(authRepo),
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
}
