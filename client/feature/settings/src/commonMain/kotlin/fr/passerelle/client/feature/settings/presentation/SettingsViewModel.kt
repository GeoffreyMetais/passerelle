package fr.passerelle.client.feature.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.domain.error.map
import fr.passerelle.client.core.domain.error.onError
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.model.UserAccount
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.core.domain.model.UserRootPermission
import fr.passerelle.client.core.domain.usecase.AddRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.ChangePasswordUseCase
import fr.passerelle.client.core.domain.usecase.ConfirmTotpSetupUseCase
import fr.passerelle.client.core.domain.usecase.DisableTotpUseCase
import fr.passerelle.client.core.domain.usecase.GetTotpStatusUseCase
import fr.passerelle.client.core.domain.usecase.RegenerateRecoveryCodesUseCase
import fr.passerelle.client.core.domain.usecase.StartTotpSetupUseCase
import fr.passerelle.client.core.domain.usecase.CreateInviteUseCase
import fr.passerelle.client.core.domain.usecase.CreateUserUseCase
import fr.passerelle.client.core.domain.usecase.DeleteInviteUseCase
import fr.passerelle.client.core.domain.usecase.DeleteRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.DeleteUserUseCase
import fr.passerelle.client.core.domain.usecase.GetInvitesUseCase
import fr.passerelle.client.core.domain.usecase.GetRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.GetSessionsUseCase
import fr.passerelle.client.core.domain.usecase.GetUsersUseCase
import fr.passerelle.client.core.domain.usecase.LogoutUseCase
import fr.passerelle.client.core.domain.usecase.ObserveCurrentUserUseCase
import fr.passerelle.client.core.domain.usecase.ObserveInvitesUseCase
import fr.passerelle.client.core.domain.usecase.ObserveRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.ObserveUsersUseCase
import fr.passerelle.client.core.domain.usecase.RefreshCurrentUserUseCase
import fr.passerelle.client.core.domain.usecase.ResetUserPasswordUseCase
import fr.passerelle.client.core.domain.usecase.RevokeSessionUseCase
import fr.passerelle.client.core.domain.usecase.UpdateRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.UpdateUserUseCase
import fr.passerelle.client.core.platform.PlatformActions
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val observeRootFoldersUseCase: ObserveRootFoldersUseCase,
    private val getRootFoldersUseCase: GetRootFoldersUseCase,
    private val addRootFolderUseCase: AddRootFolderUseCase,
    private val updateRootFolderUseCase: UpdateRootFolderUseCase,
    private val deleteRootFolderUseCase: DeleteRootFolderUseCase,
    private val logoutUseCase: LogoutUseCase,
    private val observeCurrentUserUseCase: ObserveCurrentUserUseCase,
    private val refreshCurrentUserUseCase: RefreshCurrentUserUseCase,
    private val changePasswordUseCase: ChangePasswordUseCase,
    private val getSessionsUseCase: GetSessionsUseCase,
    private val revokeSessionUseCase: RevokeSessionUseCase,
    private val revokeOtherSessionsUseCase: fr.passerelle.client.core.domain.usecase.RevokeOtherSessionsUseCase,
    private val observeUsersUseCase: ObserveUsersUseCase,
    private val getUsersUseCase: GetUsersUseCase,
    private val createUserUseCase: CreateUserUseCase,
    private val updateUserUseCase: UpdateUserUseCase,
    private val resetUserPasswordUseCase: ResetUserPasswordUseCase,
    private val deleteUserUseCase: DeleteUserUseCase,
    private val observeInvitesUseCase: ObserveInvitesUseCase,
    private val getInvitesUseCase: GetInvitesUseCase,
    private val createInviteUseCase: CreateInviteUseCase,
    private val deleteInviteUseCase: DeleteInviteUseCase,
    private val getTotpStatusUseCase: GetTotpStatusUseCase,
    private val startTotpSetupUseCase: StartTotpSetupUseCase,
    private val confirmTotpSetupUseCase: ConfirmTotpSetupUseCase,
    private val disableTotpUseCase: DisableTotpUseCase,
    private val regenerateRecoveryCodesUseCase: RegenerateRecoveryCodesUseCase,
    private val platformActions: PlatformActions,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = combine(
        _uiState,
        observeCurrentUserUseCase(),
        observeRootFoldersUseCase(),
        observeUsersUseCase(),
        observeInvitesUseCase(),
    ) { local, currentUser, roots, users, invites ->
        local.copy(
            currentUser = currentUser,
            rootFolders = roots,
            users = users,
            invites = invites,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SettingsUiState(
            currentUser = observeCurrentUserUseCase().value,
            rootFolders = observeRootFoldersUseCase().value,
            users = observeUsersUseCase().value,
            invites = observeInvitesUseCase().value,
        ),
    )

    private val _events = MutableSharedFlow<SettingsUiEvent>(replay = 0, extraBufferCapacity = 16)
    val events: SharedFlow<SettingsUiEvent> = _events.asSharedFlow()

    private var refreshJob: Job? = null
    private var refreshUsersJob: Job? = null
    private var loadedAdminData = false

    init {
        viewModelScope.launch {
            observeCurrentUserUseCase().collect { user ->
                if (user == null) {
                    loadedAdminData = false
                } else if (user.role == UserRole.ADMIN && !loadedAdminData) {
                    loadedAdminData = true
                    refreshRoots()
                    refreshUsersAndInvites()
                }
            }
        }
        viewModelScope.launch {
            refreshCurrentUserUseCase()
        }
        refreshSessions()
        refreshTotpStatus()
    }

    fun refreshAll() {
        refreshSessions()
        refreshTotpStatus()
        if (uiState.value.isAdmin) {
            refreshRoots()
            refreshUsersAndInvites()
        }
    }

    fun refreshRoots() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingRoots = true, rootsError = null) }
            getRootFoldersUseCase()
                .onSuccess {
                    _uiState.update { it.copy(isLoadingRoots = false, rootsError = null) }
                }
                .onError { err ->
                    _uiState.update { it.copy(isLoadingRoots = false, rootsError = err.toSettingsUiError()) }
                }
        }
    }

    fun refreshSessions() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSessions = true) }
            getSessionsUseCase()
                .onSuccess { sessions ->
                    _uiState.update { it.copy(isLoadingSessions = false, sessions = sessions) }
                }
                .onError {
                    _uiState.update { it.copy(isLoadingSessions = false) }
                }
        }
    }

    fun refreshUsersAndInvites(silent: Boolean = false) {
        refreshUsersJob?.cancel()
        refreshUsersJob = viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isLoadingUsers = true) }
            }
            getUsersUseCase()
            getInvitesUseCase()
            if (!silent) {
                _uiState.update { it.copy(isLoadingUsers = false) }
            }
        }
    }

    fun openChangePassword() {
        _uiState.update { it.copy(isChangePasswordOpen = true) }
    }

    fun dismissChangePassword() {
        if (_uiState.value.isChangingPassword) return
        _uiState.update { it.copy(isChangePasswordOpen = false) }
    }

    fun submitChangePassword(currentPassword: String, newPassword: String, confirmPassword: String) {
        if (_uiState.value.isChangingPassword) return
        if (newPassword != confirmPassword) {
            viewModelScope.launch {
                _events.emit(SettingsUiEvent.Error(UiError(ErrorMessageKey.PASSWORD_MISMATCH)))
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isChangingPassword = true) }
            changePasswordUseCase(currentPassword, newPassword)
                .onSuccess {
                    _uiState.update { it.copy(isChangingPassword = false, isChangePasswordOpen = false) }
                    _events.emit(SettingsUiEvent.PasswordChanged)
                    refreshSessions()
                }
                .onError { err ->
                    _uiState.update { it.copy(isChangingPassword = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun revokeSession(sessionId: String) {
        if (sessionId in _uiState.value.revokingSessionIds) return
        viewModelScope.launch {
            _uiState.update { it.copy(revokingSessionIds = it.revokingSessionIds + sessionId) }
            revokeSessionUseCase(sessionId)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            revokingSessionIds = it.revokingSessionIds - sessionId,
                            sessions = it.sessions.filterNot { s -> s.id == sessionId },
                        )
                    }
                    _events.emit(SettingsUiEvent.SessionRevoked)
                }
                .onError { err ->
                    _uiState.update { it.copy(revokingSessionIds = it.revokingSessionIds - sessionId) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun revokeOtherSessions() {
        if (_uiState.value.isRevokingOtherSessions) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRevokingOtherSessions = true) }
            revokeOtherSessionsUseCase()
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isRevokingOtherSessions = false,
                            sessions = it.sessions.filter { s -> s.isCurrent },
                        )
                    }
                    _events.emit(SettingsUiEvent.OtherSessionsRevoked)
                }
                .onError { err ->
                    _uiState.update { it.copy(isRevokingOtherSessions = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    // --- Admin User Management ---

    fun openCreateUser() {
        _uiState.update { it.copy(isCreateUserOpen = true) }
    }

    fun dismissCreateUser() {
        if (_uiState.value.isSubmittingUserAction) return
        _uiState.update { it.copy(isCreateUserOpen = false) }
    }

    fun submitCreateUser(
        username: String,
        password: String,
        role: UserRole,
        permissions: List<UserRootPermission>,
    ) {
        if (_uiState.value.isSubmittingUserAction) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingUserAction = true) }
            createUserUseCase(username, password, role, permissions)
                .onSuccess {
                    _uiState.update { it.copy(isSubmittingUserAction = false, isCreateUserOpen = false) }
                    _events.emit(SettingsUiEvent.UserCreated)
                }
                .onError { err ->
                    _uiState.update { it.copy(isSubmittingUserAction = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun openEditUser(user: UserAccount) {
        _uiState.update { it.copy(editingUser = user) }
    }

    fun dismissEditUser() {
        if (_uiState.value.isSubmittingUserAction) return
        _uiState.update { it.copy(editingUser = null) }
    }

    fun submitEditUser(
        userId: String,
        role: UserRole,
        isActive: Boolean,
        permissions: List<UserRootPermission>,
    ) {
        if (_uiState.value.isSubmittingUserAction) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingUserAction = true) }
            updateUserUseCase(userId, role = role, isActive = isActive, rootPermissions = permissions)
                .onSuccess {
                    _uiState.update { it.copy(isSubmittingUserAction = false, editingUser = null) }
                    _events.emit(SettingsUiEvent.UserUpdated)
                }
                .onError { err ->
                    _uiState.update { it.copy(isSubmittingUserAction = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun openResetPassword(user: UserAccount) {
        _uiState.update { it.copy(resetPasswordUser = user) }
    }

    fun dismissResetPassword() {
        if (_uiState.value.isSubmittingUserAction) return
        _uiState.update { it.copy(resetPasswordUser = null) }
    }

    fun submitResetPassword(userId: String, newPassword: String) {
        if (_uiState.value.isSubmittingUserAction) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingUserAction = true) }
            resetUserPasswordUseCase(userId, newPassword)
                .onSuccess {
                    _uiState.update { it.copy(isSubmittingUserAction = false, resetPasswordUser = null) }
                    _events.emit(SettingsUiEvent.UserPasswordReset)
                }
                .onError { err ->
                    _uiState.update { it.copy(isSubmittingUserAction = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun requestDeleteUser(user: UserAccount) {
        _uiState.update { it.copy(pendingDeleteUser = user) }
    }

    fun dismissDeleteUser() {
        if (_uiState.value.isSubmittingUserAction) return
        _uiState.update { it.copy(pendingDeleteUser = null) }
    }

    fun confirmDeleteUser() {
        val target = _uiState.value.pendingDeleteUser ?: return
        if (_uiState.value.isSubmittingUserAction) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingUserAction = true, pendingDeleteUser = null) }
            deleteUserUseCase(target.id)
                .onSuccess {
                    _uiState.update { it.copy(isSubmittingUserAction = false) }
                    _events.emit(SettingsUiEvent.UserDeleted)
                }
                .onError { err ->
                    _uiState.update { it.copy(isSubmittingUserAction = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    // --- Admin Invitations ---

    fun openCreateInvite() {
        _uiState.update { it.copy(isCreateInviteOpen = true) }
    }

    fun dismissCreateInvite() {
        if (_uiState.value.isSubmittingUserAction) return
        _uiState.update { it.copy(isCreateInviteOpen = false) }
    }

    fun submitCreateInvite(
        role: UserRole,
        permissions: List<UserRootPermission>,
        expiresInSeconds: Long,
    ) {
        if (_uiState.value.isSubmittingUserAction) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingUserAction = true) }
            createInviteUseCase(role, permissions, expiresInSeconds)
                .onSuccess { created ->
                    _uiState.update {
                        it.copy(
                            isSubmittingUserAction = false,
                            isCreateInviteOpen = false,
                            createdInvite = created,
                        )
                    }
                }
                .onError { err ->
                    _uiState.update { it.copy(isSubmittingUserAction = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun dismissCreatedInvite() {
        _uiState.update { it.copy(createdInvite = null) }
    }

    fun buildInviteLink(token: String): String = platformActions.buildInviteUrl(token)

    fun copyInviteLink(token: String) {
        platformActions.copyToClipboard(platformActions.buildInviteUrl(token))
        viewModelScope.launch {
            _events.emit(SettingsUiEvent.InviteCopied)
        }
    }

    fun shareInviteLink(token: String, title: String) {
        val url = platformActions.buildInviteUrl(token)
        viewModelScope.launch {
            platformActions.shareLink(url, title)
            _events.emit(SettingsUiEvent.InviteCopied)
        }
    }

    fun revokeInvite(id: String) {
        viewModelScope.launch {
            deleteInviteUseCase(id)
                .onSuccess { _events.emit(SettingsUiEvent.InviteRevoked) }
                .onError { err -> _events.emit(SettingsUiEvent.Error(err.toSettingsUiError())) }
        }
    }

    // --- Root Folders ---

    fun onNewRootNameChange(name: String) {
        _uiState.update { it.copy(newRootName = name, rootsError = null) }
    }

    fun onNewRootPathChange(path: String) {
        _uiState.update { it.copy(newRootPath = path, rootsError = null) }
    }

    fun onNewRootReadOnlyChange(readOnly: Boolean) {
        _uiState.update { it.copy(newRootReadOnly = readOnly, rootsError = null) }
    }

    fun addRoot() {
        val state = _uiState.value
        if (state.isSubmittingRoot) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingRoot = true, rootsError = null) }
            addRootFolderUseCase(
                name = state.newRootName.trim().takeIf { it.isNotEmpty() },
                path = state.newRootPath,
                isReadOnly = state.newRootReadOnly,
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        isSubmittingRoot = false,
                        newRootName = "",
                        newRootPath = "",
                        newRootReadOnly = false,
                        rootsError = null,
                    )
                }
                _events.emit(SettingsUiEvent.RootAdded)
            }.onError { err ->
                _uiState.update {
                    it.copy(isSubmittingRoot = false, rootsError = err.toSettingsUiError())
                }
            }
        }
    }

    fun toggleRootReadOnly(root: RootFolder) {
        if (root.isStatic || root.isOsReadOnly) return
        val id = root.id ?: return
        if (id in _uiState.value.updatingRootIds || id in _uiState.value.deletingRootIds) return

        viewModelScope.launch {
            _uiState.update { it.copy(updatingRootIds = it.updatingRootIds + id) }
            updateRootFolderUseCase(id = id, isReadOnly = !root.isReadOnly)
                .onSuccess {
                    _uiState.update { it.copy(updatingRootIds = it.updatingRootIds - id) }
                    _events.emit(SettingsUiEvent.RootUpdated)
                }
                .onError { err ->
                    _uiState.update { it.copy(updatingRootIds = it.updatingRootIds - id) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun requestDeleteRoot(root: RootFolder) {
        if (root.isStatic || root.id == null) return
        _uiState.update { it.copy(pendingDeleteRoot = root) }
    }

    fun dismissDeleteRoot() {
        _uiState.update { it.copy(pendingDeleteRoot = null) }
    }

    fun confirmDeleteRoot() {
        val target = _uiState.value.pendingDeleteRoot ?: return
        val id = target.id ?: return
        if (id in _uiState.value.deletingRootIds) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pendingDeleteRoot = null,
                    deletingRootIds = it.deletingRootIds + id,
                )
            }
            deleteRootFolderUseCase(id)
                .onSuccess {
                    _uiState.update { it.copy(deletingRootIds = it.deletingRootIds - id) }
                    _events.emit(SettingsUiEvent.RootDeleted)
                }
                .onError { err ->
                    _uiState.update { it.copy(deletingRootIds = it.deletingRootIds - id) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun requestLogout() {
        _uiState.update { it.copy(isLogoutConfirmOpen = true) }
    }

    fun dismissLogout() {
        if (_uiState.value.isLoggingOut) return
        _uiState.update { it.copy(isLogoutConfirmOpen = false) }
    }

    fun confirmLogout() {
        if (_uiState.value.isLoggingOut) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoggingOut = true) }
            logoutUseCase()
                .onSuccess {
                    _uiState.update { it.copy(isLoggingOut = false, isLogoutConfirmOpen = false) }
                }
                .onError { err ->
                    _uiState.update { it.copy(isLoggingOut = false, isLogoutConfirmOpen = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun refreshTotpStatus() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingTotp = true) }
            getTotpStatusUseCase()
                .onSuccess { status ->
                    _uiState.update { it.copy(isLoadingTotp = false, totpStatus = status) }
                }
                .onError {
                    _uiState.update { it.copy(isLoadingTotp = false) }
                }
        }
    }

    fun openTotpSetup() {
        if (_uiState.value.isTotpBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isTotpBusy = true) }
            startTotpSetupUseCase()
                .onSuccess { setup ->
                    _uiState.update {
                        it.copy(
                            isTotpBusy = false,
                            isTotpSetupOpen = true,
                            totpSetup = setup,
                            totpConfirmCode = "",
                        )
                    }
                }
                .onError { err ->
                    _uiState.update { it.copy(isTotpBusy = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun dismissTotpSetup() {
        if (_uiState.value.isTotpBusy) return
        _uiState.update { it.copy(isTotpSetupOpen = false, totpSetup = null, totpConfirmCode = "") }
    }

    fun onTotpConfirmCodeChanged(value: String) {
        _uiState.update { it.copy(totpConfirmCode = value) }
    }

    fun submitTotpSetup() {
        val current = _uiState.value
        if (current.isTotpBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isTotpBusy = true) }
            confirmTotpSetupUseCase(current.totpConfirmCode)
                .onSuccess { codes ->
                    _uiState.update {
                        it.copy(
                            isTotpBusy = false,
                            isTotpSetupOpen = false,
                            totpSetup = null,
                            totpConfirmCode = "",
                            recoveryCodes = codes,
                        )
                    }
                    refreshTotpStatus()
                    _events.emit(SettingsUiEvent.TotpSetupCompleted)
                }
                .onError { err ->
                    _uiState.update { it.copy(isTotpBusy = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun openTotpAction(action: TotpAction) {
        _uiState.update { it.copy(totpAction = action, totpActionPassword = "", totpActionCode = "") }
    }

    fun dismissTotpAction() {
        if (_uiState.value.isTotpBusy) return
        _uiState.update { it.copy(totpAction = null, totpActionPassword = "", totpActionCode = "") }
    }

    fun onTotpActionPasswordChanged(value: String) {
        _uiState.update { it.copy(totpActionPassword = value) }
    }

    fun onTotpActionCodeChanged(value: String) {
        _uiState.update { it.copy(totpActionCode = value) }
    }

    fun submitTotpAction() {
        val current = _uiState.value
        if (current.isTotpBusy || current.totpAction == null) return
        val action = current.totpAction
        viewModelScope.launch {
            _uiState.update { it.copy(isTotpBusy = true) }
            val result = if (action == TotpAction.DISABLE) {
                disableTotpUseCase(
                    password = current.totpActionPassword,
                    totpCode = current.totpActionCode,
                ).map { emptyList<String>() }
            } else {
                regenerateRecoveryCodesUseCase(
                    password = current.totpActionPassword,
                    totpCode = current.totpActionCode,
                )
            }
            result
                .onSuccess { codes ->
                    _uiState.update {
                        it.copy(
                            isTotpBusy = false,
                            totpAction = null,
                            totpActionPassword = "",
                            totpActionCode = "",
                            recoveryCodes = codes.ifEmpty { null },
                        )
                    }
                    refreshTotpStatus()
                    _events.emit(
                        if (action == TotpAction.DISABLE) {
                            SettingsUiEvent.TotpDisabled
                        } else {
                            SettingsUiEvent.RecoveryCodesRegenerated
                        }
                    )
                }
                .onError { err ->
                    _uiState.update { it.copy(isTotpBusy = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun dismissRecoveryCodes() {
        _uiState.update { it.copy(recoveryCodes = null) }
    }
}
