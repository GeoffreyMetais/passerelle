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
import fr.passerelle.client.core.domain.usecase.ConfirmTotpSetupUseCase
import fr.passerelle.client.core.domain.usecase.DisableTotpUseCase
import fr.passerelle.client.core.domain.usecase.GetTotpStatusUseCase
import fr.passerelle.client.core.domain.usecase.RegenerateRecoveryCodesUseCase
import fr.passerelle.client.core.domain.usecase.StartTotpSetupUseCase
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
        totpCode: String?,
        recoveryCode: String?,
    ): Resource<AuthSession> = error("Not used in SettingsViewModelTest")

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

    override suspend fun getSessions(): Resource<List<fr.passerelle.client.core.domain.model.UserSessionInfo>> =
        Resource.Success(sessions.toList())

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
    ): Resource<fr.passerelle.client.core.domain.model.UserAccount> {
        val created = fr.passerelle.client.core.domain.model.UserAccount(
            id = "u-${usersFlow.value.size + 1}",
            username = username,
            role = role,
            isActive = true,
            rootPermissions = rootPermissions,
            createdAt = NOW,
        )
        usersFlow.value = usersFlow.value + created
        return Resource.Success(created)
    }
    override suspend fun updateUser(
        id: String,
        role: fr.passerelle.client.core.domain.model.UserRole?,
        isActive: Boolean?,
        rootPermissions: List<fr.passerelle.client.core.domain.model.UserRootPermission>?,
    ): Resource<fr.passerelle.client.core.domain.model.UserAccount> {
        val existing = usersFlow.value.firstOrNull { it.id == id } ?: return Resource.Error(AppError.NotFound)
        val updated = existing.copy(
            role = role ?: existing.role,
            isActive = isActive ?: existing.isActive,
            rootPermissions = rootPermissions ?: existing.rootPermissions,
        )
        usersFlow.value = usersFlow.value.map { if (it.id == id) updated else it }
        return Resource.Success(updated)
    }
    override suspend fun resetUserPassword(id: String, newPassword: String) = Resource.Success(Unit)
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

private class FakePlatformActionsForSettingsVm : fr.passerelle.client.core.platform.PlatformActions {
    override val deviceName: String = "Test"
    override fun copyToClipboard(text: String) {}
    override suspend fun shareLink(url: String, title: String) =
        fr.passerelle.client.core.platform.ShareOutcome.COPIED_TO_CLIPBOARD
    override fun openExternalUrl(url: String) {}
}

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private lateinit var rootRepo: FakeRootFolderRepositoryForSettingsVm
    private lateinit var authRepo: FakeAuthRepositoryForSettingsVm
    private lateinit var userRepo: FakeUserManagementRepositoryForSettingsVm
    private lateinit var viewModel: SettingsViewModel

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        rootRepo = FakeRootFolderRepositoryForSettingsVm()
        authRepo = FakeAuthRepositoryForSettingsVm()
        userRepo = FakeUserManagementRepositoryForSettingsVm()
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
            getTotpStatusUseCase = GetTotpStatusUseCase(authRepo),
            startTotpSetupUseCase = StartTotpSetupUseCase(authRepo),
            confirmTotpSetupUseCase = ConfirmTotpSetupUseCase(authRepo),
            disableTotpUseCase = DisableTotpUseCase(authRepo),
            regenerateRecoveryCodesUseCase = RegenerateRecoveryCodesUseCase(authRepo),
            platformActions = FakePlatformActionsForSettingsVm(),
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
}
