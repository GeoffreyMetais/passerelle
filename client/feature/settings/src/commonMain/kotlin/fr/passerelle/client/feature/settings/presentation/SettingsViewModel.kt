package fr.passerelle.client.feature.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.error.onError
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.error.toSecurityKeyAppError
import fr.passerelle.client.core.domain.model.ApiTokenInfo
import fr.passerelle.client.core.domain.model.ApiTokenScope
import fr.passerelle.client.core.domain.model.CreateWebhookParams
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.model.StorageCleanupRequest
import fr.passerelle.client.core.domain.model.UpdateWebhookParams
import fr.passerelle.client.core.domain.model.UserAccount
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.core.domain.model.UserRootPermission
import fr.passerelle.client.core.domain.model.Webhook
import fr.passerelle.client.core.domain.model.WebhookPreset
import fr.passerelle.client.core.domain.usecase.AddRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.ChangePasswordUseCase
import fr.passerelle.client.core.domain.usecase.ConfirmTotpUseCase
import fr.passerelle.client.core.domain.usecase.CreateApiTokenUseCase
import fr.passerelle.client.core.domain.usecase.CreateInviteUseCase
import fr.passerelle.client.core.domain.usecase.CreateUserUseCase
import fr.passerelle.client.core.domain.usecase.CreateWebhookUseCase
import fr.passerelle.client.core.domain.usecase.DeleteApiTokenUseCase
import fr.passerelle.client.core.domain.usecase.DeleteInviteUseCase
import fr.passerelle.client.core.domain.usecase.DeleteRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.DeleteSecurityKeyUseCase
import fr.passerelle.client.core.domain.usecase.DeleteUserUseCase
import fr.passerelle.client.core.domain.usecase.DeleteWebhookUseCase
import fr.passerelle.client.core.domain.usecase.DisableTotpUseCase
import fr.passerelle.client.core.domain.usecase.FinishWebAuthnRegistrationUseCase
import fr.passerelle.client.core.domain.usecase.GetAuditEventsUseCase
import fr.passerelle.client.core.domain.usecase.GetInvitesUseCase
import fr.passerelle.client.core.domain.usecase.GetRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.GetSecurityPolicyUseCase
import fr.passerelle.client.core.domain.usecase.GetSessionsUseCase
import fr.passerelle.client.core.domain.usecase.GetStorageStatsUseCase
import fr.passerelle.client.core.domain.usecase.GetTwoFactorStatusUseCase
import fr.passerelle.client.core.domain.usecase.GetUsersUseCase
import fr.passerelle.client.core.domain.usecase.LogoutUseCase
import fr.passerelle.client.core.domain.usecase.ObserveApiTokensUseCase
import fr.passerelle.client.core.domain.usecase.ObserveCurrentUserUseCase
import fr.passerelle.client.core.domain.usecase.ObserveInvitesUseCase
import fr.passerelle.client.core.domain.usecase.ObserveRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.ObserveSecurityPolicyUseCase
import fr.passerelle.client.core.domain.usecase.ObserveTwoFactorStatusUseCase
import fr.passerelle.client.core.domain.usecase.ObserveUsersUseCase
import fr.passerelle.client.core.domain.usecase.ObserveWebhooksUseCase
import fr.passerelle.client.core.domain.usecase.RefreshApiTokensUseCase
import fr.passerelle.client.core.domain.usecase.RefreshCurrentUserUseCase
import fr.passerelle.client.core.domain.usecase.RefreshWebhooksUseCase
import fr.passerelle.client.core.domain.usecase.RegenerateRecoveryCodesUseCase
import fr.passerelle.client.core.domain.usecase.ResetUserPasswordUseCase
import fr.passerelle.client.core.domain.usecase.ResetUserTwoFactorUseCase
import fr.passerelle.client.core.domain.usecase.RevokeOtherSessionsUseCase
import fr.passerelle.client.core.domain.usecase.RevokeSessionUseCase
import fr.passerelle.client.core.domain.usecase.RunStorageCleanupUseCase
import fr.passerelle.client.core.domain.usecase.SetupTotpUseCase
import fr.passerelle.client.core.domain.usecase.StartWebAuthnRegistrationUseCase
import fr.passerelle.client.core.domain.usecase.TestWebhookUseCase
import fr.passerelle.client.core.domain.usecase.UpdateRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.UpdateSecurityPolicyUseCase
import fr.passerelle.client.core.domain.usecase.UpdateUserUseCase
import fr.passerelle.client.core.domain.usecase.UpdateWebhookUseCase
import fr.passerelle.client.core.domain.usecase.normalizeSecurityKeyName
import fr.passerelle.client.core.platform.PlatformActions
import fr.passerelle.client.core.platform.SecurityKeyProvider
import fr.passerelle.client.core.platform.ThemeMode
import fr.passerelle.client.core.platform.ThemePreferenceStore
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
    private val revokeOtherSessionsUseCase: RevokeOtherSessionsUseCase,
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
    private val observeTwoFactorStatusUseCase: ObserveTwoFactorStatusUseCase,
    private val getTwoFactorStatusUseCase: GetTwoFactorStatusUseCase,
    private val observeSecurityPolicyUseCase: ObserveSecurityPolicyUseCase,
    private val getSecurityPolicyUseCase: GetSecurityPolicyUseCase,
    private val updateSecurityPolicyUseCase: UpdateSecurityPolicyUseCase,
    private val setupTotpUseCase: SetupTotpUseCase,
    private val confirmTotpUseCase: ConfirmTotpUseCase,
    private val disableTotpUseCase: DisableTotpUseCase,
    private val regenerateRecoveryCodesUseCase: RegenerateRecoveryCodesUseCase,
    private val startWebAuthnRegistrationUseCase: StartWebAuthnRegistrationUseCase,
    private val finishWebAuthnRegistrationUseCase: FinishWebAuthnRegistrationUseCase,
    private val deleteSecurityKeyUseCase: DeleteSecurityKeyUseCase,
    private val resetUserTwoFactorUseCase: ResetUserTwoFactorUseCase,
    private val getAuditEventsUseCase: GetAuditEventsUseCase,
    private val observeWebhooksUseCase: ObserveWebhooksUseCase,
    private val refreshWebhooksUseCase: RefreshWebhooksUseCase,
    private val createWebhookUseCase: CreateWebhookUseCase,
    private val updateWebhookUseCase: UpdateWebhookUseCase,
    private val deleteWebhookUseCase: DeleteWebhookUseCase,
    private val testWebhookUseCase: TestWebhookUseCase,
    private val getStorageStatsUseCase: GetStorageStatsUseCase,
    private val runStorageCleanupUseCase: RunStorageCleanupUseCase,
    private val observeApiTokensUseCase: ObserveApiTokensUseCase,
    private val refreshApiTokensUseCase: RefreshApiTokensUseCase,
    private val createApiTokenUseCase: CreateApiTokenUseCase,
    private val deleteApiTokenUseCase: DeleteApiTokenUseCase,
    private val securityKeyProvider: SecurityKeyProvider,
    private val themePreferenceStore: ThemePreferenceStore,
    private val platformActions: PlatformActions,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            themeMode = themePreferenceStore.themeMode.value,
            isSecurityKeySupported = securityKeyProvider.isSupported,
        )
    )
    private val localStateAndTheme = combine(
        _uiState,
        themePreferenceStore.themeMode,
    ) { local, themeMode -> local to themeMode }

    private val usersAndInvites = combine(
        observeUsersUseCase(),
        observeInvitesUseCase(),
    ) { users, invites -> users to invites }

    private val webhooksAndApiTokens = combine(
        observeWebhooksUseCase(),
        observeApiTokensUseCase(),
    ) { webhooks, apiTokens -> webhooks to apiTokens }

    private val twoFactorPolicyWebhooksAndTokens = combine(
        observeTwoFactorStatusUseCase(),
        observeSecurityPolicyUseCase(),
        webhooksAndApiTokens,
    ) { status, policy, (webhooks, apiTokens) ->
        Triple(status, policy, webhooks to apiTokens)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        localStateAndTheme,
        observeCurrentUserUseCase(),
        observeRootFoldersUseCase(),
        usersAndInvites,
        twoFactorPolicyWebhooksAndTokens,
    ) { (local, themeMode), currentUser, roots, (users, invites), (twoFactorStatus, securityPolicy, webhooksAndTokens) ->
        val (webhooks, apiTokens) = webhooksAndTokens
        val isAdmin = currentUser?.role == UserRole.ADMIN
        val sections = availableSettingsSections(isAdmin)
        val effectiveSection = if (local.selectedSection in sections) {
            local.selectedSection
        } else {
            SettingsSection.CONNECTION
        }
        val effectiveCompactDetailOpen = local.isCompactDetailOpen && sections.size > 1
        local.copy(
            selectedSection = effectiveSection,
            isCompactDetailOpen = effectiveCompactDetailOpen,
            themeMode = themeMode,
            currentUser = currentUser,
            rootFolders = roots,
            users = users,
            invites = invites,
            twoFactorStatus = twoFactorStatus,
            securityPolicy = securityPolicy,
            webhooks = webhooks,
            apiTokens = apiTokens,
            isSecurityKeySupported = securityKeyProvider.isSupported,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SettingsUiState(
            themeMode = themePreferenceStore.themeMode.value,
            currentUser = observeCurrentUserUseCase().value,
            rootFolders = observeRootFoldersUseCase().value,
            users = observeUsersUseCase().value,
            invites = observeInvitesUseCase().value,
            twoFactorStatus = observeTwoFactorStatusUseCase().value,
            securityPolicy = observeSecurityPolicyUseCase().value,
            webhooks = observeWebhooksUseCase().value,
            apiTokens = observeApiTokensUseCase().value,
            isSecurityKeySupported = securityKeyProvider.isSupported,
        ),
    )

    private val _events = MutableSharedFlow<SettingsUiEvent>(replay = 0, extraBufferCapacity = 16)
    val events: SharedFlow<SettingsUiEvent> = _events.asSharedFlow()

    private var refreshJob: Job? = null
    private var refreshUsersJob: Job? = null
    private var refreshAuditJob: Job? = null
    private var pullToRefreshJob: Job? = null
    private var pullToRefreshGeneration: Long = 0L
    private var loadedAdminData = false

    init {
        viewModelScope.launch {
            observeCurrentUserUseCase().collect { user ->
                if (user == null || user.role != UserRole.ADMIN) {
                    loadedAdminData = false
                    val allowedSections = availableSettingsSections(isAdmin = false)
                    _uiState.update {
                        val nextSection = if (it.selectedSection in allowedSections) {
                            it.selectedSection
                        } else {
                            SettingsSection.CONNECTION
                        }
                        it.copy(
                            selectedSection = nextSection,
                            isCompactDetailOpen = it.isCompactDetailOpen && it.selectedSection in allowedSections,
                        )
                    }
                } else if (!loadedAdminData) {
                    loadedAdminData = true
                    refreshRoots()
                    refreshUsersAndInvites()
                    refreshSecurityPolicy()
                    refreshAuditEvents()
                    refreshWebhooks()
                    refreshStorageStats()
                }
            }
        }
        viewModelScope.launch {
            refreshCurrentUserUseCase()
        }
        refreshSessions()
        refreshTwoFactorStatus()
        refreshApiTokens()
    }

    fun setThemeMode(mode: ThemeMode) {
        themePreferenceStore.setThemeMode(mode)
    }

    fun selectSection(section: SettingsSection) {
        if (section !in uiState.value.availableSections) return
        _uiState.update {
            it.copy(
                selectedSection = section,
                isCompactDetailOpen = uiState.value.availableSections.size > 1,
            )
        }
    }

    fun closeCompactDetail() {
        _uiState.update { it.copy(isCompactDetailOpen = false) }
    }

    fun refreshAll(fromPullToRefresh: Boolean = false) {
        val jobs = buildList {
            add(launchRefreshSessions())
            add(launchRefreshTwoFactorStatus())
            add(launchRefreshApiTokens())
            if (uiState.value.isAdmin) {
                add(launchRefreshRoots())
                add(launchRefreshUsersAndInvites(silent = false))
                add(launchRefreshSecurityPolicy())
                add(launchRefreshAuditEvents())
                add(launchRefreshWebhooks())
                add(launchRefreshStorageStats())
            }
        }
        if (fromPullToRefresh) {
            val generation = ++pullToRefreshGeneration
            pullToRefreshJob?.cancel()
            _uiState.update { it.copy(isPullToRefreshVisible = true) }
            pullToRefreshJob = viewModelScope.launch {
                try {
                    jobs.forEach { it.join() }
                } finally {
                    if (pullToRefreshGeneration == generation) {
                        _uiState.update { it.copy(isPullToRefreshVisible = false) }
                    }
                }
            }
        }
    }

    fun refreshTwoFactorStatus() {
        launchRefreshTwoFactorStatus()
    }

    private fun launchRefreshTwoFactorStatus(): Job = viewModelScope.launch {
        _uiState.update { it.copy(isLoadingTwoFactor = true) }
        getTwoFactorStatusUseCase()
        _uiState.update { it.copy(isLoadingTwoFactor = false) }
    }

    fun refreshSecurityPolicy() {
        launchRefreshSecurityPolicy()
    }

    private fun launchRefreshSecurityPolicy(): Job = viewModelScope.launch {
        getSecurityPolicyUseCase()
    }

    fun refreshRoots() {
        launchRefreshRoots()
    }

    private fun launchRefreshRoots(): Job {
        refreshJob?.cancel()
        val job = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingRoots = true, rootsError = null) }
            getRootFoldersUseCase()
                .onSuccess {
                    _uiState.update { it.copy(isLoadingRoots = false, rootsError = null) }
                }
                .onError { err ->
                    _uiState.update { it.copy(isLoadingRoots = false, rootsError = err.toSettingsUiError()) }
                }
        }
        refreshJob = job
        return job
    }

    fun refreshSessions() {
        launchRefreshSessions()
    }

    private fun launchRefreshSessions(): Job = viewModelScope.launch {
        _uiState.update { it.copy(isLoadingSessions = true) }
        getSessionsUseCase()
            .onSuccess { sessions ->
                _uiState.update { it.copy(isLoadingSessions = false, sessions = sessions) }
            }
            .onError {
                _uiState.update { it.copy(isLoadingSessions = false) }
            }
    }

    fun refreshUsersAndInvites(silent: Boolean = false) {
        launchRefreshUsersAndInvites(silent = silent)
    }

    private fun launchRefreshUsersAndInvites(silent: Boolean = false): Job {
        refreshUsersJob?.cancel()
        val job = viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isLoadingUsers = true) }
            }
            getUsersUseCase()
            getInvitesUseCase()
            if (!silent) {
                _uiState.update { it.copy(isLoadingUsers = false) }
            }
        }
        refreshUsersJob = job
        return job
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

    // --- Two-Factor Authentication ---

    fun openTotpSetup() {
        if (_uiState.value.isSubmittingTwoFactor) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingTwoFactor = true) }
            setupTotpUseCase()
                .onSuccess { data ->
                    _uiState.update { it.copy(isSubmittingTwoFactor = false, pendingTotpSetup = data) }
                }
                .onError { err ->
                    _uiState.update { it.copy(isSubmittingTwoFactor = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun dismissTotpSetup() {
        if (_uiState.value.isSubmittingTwoFactor) return
        _uiState.update { it.copy(pendingTotpSetup = null) }
    }

    fun confirmTotpSetup(code: String) {
        if (_uiState.value.isSubmittingTwoFactor) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingTwoFactor = true) }
            confirmTotpUseCase(code)
                .onSuccess { recoveryCodes ->
                    _uiState.update {
                        it.copy(
                            isSubmittingTwoFactor = false,
                            pendingTotpSetup = null,
                            generatedRecoveryCodes = recoveryCodes.takeIf { codes -> codes.isNotEmpty() },
                        )
                    }
                    getTwoFactorStatusUseCase()
                    refreshCurrentUserUseCase()
                    _events.emit(SettingsUiEvent.TotpEnabled)
                }
                .onError { err ->
                    _uiState.update { it.copy(isSubmittingTwoFactor = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun copyTotpSecret(secret: String) {
        platformActions.copyToClipboard(secret)
        viewModelScope.launch {
            _events.emit(SettingsUiEvent.TotpSecretCopied)
        }
    }

    fun openDisableTotp() {
        _uiState.update { it.copy(isDisableTotpOpen = true) }
    }

    fun dismissDisableTotp() {
        if (_uiState.value.isSubmittingTwoFactor) return
        _uiState.update { it.copy(isDisableTotpOpen = false) }
    }

    fun submitDisableTotp(currentPassword: String) {
        if (_uiState.value.isSubmittingTwoFactor) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingTwoFactor = true) }
            disableTotpUseCase(currentPassword)
                .onSuccess {
                    _uiState.update { it.copy(isSubmittingTwoFactor = false, isDisableTotpOpen = false) }
                    getTwoFactorStatusUseCase()
                    refreshCurrentUserUseCase()
                    _events.emit(SettingsUiEvent.TotpDisabled)
                }
                .onError { err ->
                    _uiState.update { it.copy(isSubmittingTwoFactor = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun openRegenerateRecoveryCodes() {
        _uiState.update { it.copy(isRegenerateRecoveryOpen = true) }
    }

    fun dismissRegenerateRecoveryCodes() {
        if (_uiState.value.isSubmittingTwoFactor) return
        _uiState.update { it.copy(isRegenerateRecoveryOpen = false) }
    }

    fun submitRegenerateRecoveryCodes(currentPassword: String) {
        if (_uiState.value.isSubmittingTwoFactor) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingTwoFactor = true) }
            regenerateRecoveryCodesUseCase(currentPassword)
                .onSuccess { codes ->
                    _uiState.update {
                        it.copy(
                            isSubmittingTwoFactor = false,
                            isRegenerateRecoveryOpen = false,
                            generatedRecoveryCodes = codes,
                        )
                    }
                    getTwoFactorStatusUseCase()
                    refreshCurrentUserUseCase()
                }
                .onError { err ->
                    _uiState.update { it.copy(isSubmittingTwoFactor = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun dismissGeneratedRecoveryCodes() {
        _uiState.update { it.copy(generatedRecoveryCodes = null) }
    }

    fun copyRecoveryCodes(codes: List<String>) {
        platformActions.copyToClipboard(codes.joinToString("\n"))
        viewModelScope.launch {
            _events.emit(SettingsUiEvent.RecoveryCodesCopied)
        }
    }

    fun openAddSecurityKey() {
        _uiState.update { it.copy(isAddSecurityKeyOpen = true) }
    }

    fun dismissAddSecurityKey() {
        if (_uiState.value.isSubmittingTwoFactor) return
        _uiState.update { it.copy(isAddSecurityKeyOpen = false) }
    }

    fun submitAddSecurityKey(name: String) {
        if (_uiState.value.isSubmittingTwoFactor) return
        val normalizedName = normalizeSecurityKeyName(name)
        if (normalizedName == null) {
            viewModelScope.launch {
                _events.emit(SettingsUiEvent.Error(UiError(ErrorMessageKey.REQUIRED_FIELDS)))
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingTwoFactor = true) }
            val challenge = when (val result = startWebAuthnRegistrationUseCase()) {
                is Resource.Success -> result.data
                is Resource.Error -> {
                    failSecurityKeyRegistration(result.error)
                    return@launch
                }
            }
            val credential = securityKeyProvider.createCredential(challenge).getOrElse { throwable ->
                failSecurityKeyRegistration(throwable.toSecurityKeyAppError())
                return@launch
            }
            when (val result = finishWebAuthnRegistrationUseCase(
                challengeId = challenge.challengeId,
                name = normalizedName,
                credentialId = credential.credentialId,
                clientDataJson = credential.clientDataJson,
                attestationObject = credential.attestationObject,
                transports = credential.transports,
            )) {
                is Resource.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmittingTwoFactor = false,
                            isAddSecurityKeyOpen = false,
                            generatedRecoveryCodes = result.data.recoveryCodes.takeIf { codes -> codes.isNotEmpty() },
                        )
                    }
                    getTwoFactorStatusUseCase()
                    refreshCurrentUserUseCase()
                    _events.emit(SettingsUiEvent.SecurityKeyAdded)
                }
                is Resource.Error -> failSecurityKeyRegistration(result.error)
            }
        }
    }

    private suspend fun failSecurityKeyRegistration(error: AppError) {
        _uiState.update { it.copy(isSubmittingTwoFactor = false) }
        _events.emit(SettingsUiEvent.Error(error.toSettingsUiError()))
    }

    fun deleteSecurityKey(id: String) {
        if (id in _uiState.value.deletingSecurityKeyIds) return
        viewModelScope.launch {
            _uiState.update { it.copy(deletingSecurityKeyIds = it.deletingSecurityKeyIds + id) }
            deleteSecurityKeyUseCase(id)
                .onSuccess {
                    _uiState.update { it.copy(deletingSecurityKeyIds = it.deletingSecurityKeyIds - id) }
                    getTwoFactorStatusUseCase()
                    refreshCurrentUserUseCase()
                    _events.emit(SettingsUiEvent.SecurityKeyDeleted)
                }
                .onError { err ->
                    _uiState.update { it.copy(deletingSecurityKeyIds = it.deletingSecurityKeyIds - id) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun toggleGlobalRequireTwoFactor(enabled: Boolean) {
        if (_uiState.value.isUpdatingSecurityPolicy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingSecurityPolicy = true) }
            updateSecurityPolicyUseCase(enabled)
                .onSuccess {
                    _uiState.update { it.copy(isUpdatingSecurityPolicy = false) }
                    getTwoFactorStatusUseCase()
                    refreshCurrentUserUseCase()
                    _events.emit(SettingsUiEvent.SecurityPolicyUpdated)
                }
                .onError { err ->
                    _uiState.update { it.copy(isUpdatingSecurityPolicy = false) }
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
        requireTwoFactor: Boolean = false,
    ) {
        if (_uiState.value.isSubmittingUserAction) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingUserAction = true) }
            createUserUseCase(username, password, role, permissions, requireTwoFactor = requireTwoFactor)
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
        requireTwoFactor: Boolean? = null,
    ) {
        if (_uiState.value.isSubmittingUserAction) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingUserAction = true) }
            updateUserUseCase(
                id = userId,
                role = role,
                isActive = isActive,
                rootPermissions = permissions,
                requireTwoFactor = requireTwoFactor,
            )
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

    fun requestResetUserTwoFactor(user: UserAccount) {
        _uiState.update { it.copy(pendingResetTwoFactorUser = user) }
    }

    fun dismissResetUserTwoFactor() {
        if (_uiState.value.isSubmittingUserAction) return
        _uiState.update { it.copy(pendingResetTwoFactorUser = null) }
    }

    fun confirmResetUserTwoFactor() {
        val target = _uiState.value.pendingResetTwoFactorUser ?: return
        if (_uiState.value.isSubmittingUserAction) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingUserAction = true, pendingResetTwoFactorUser = null) }
            resetUserTwoFactorUseCase(target.id)
                .onSuccess {
                    _uiState.update { it.copy(isSubmittingUserAction = false) }
                    _events.emit(SettingsUiEvent.UserTwoFactorReset)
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

    // --- Admin Audit Log ---

    fun selectAuditEventTypeFilter(eventType: String?) {
        if (_uiState.value.auditEventTypeFilter == eventType) return
        _uiState.update { it.copy(auditEventTypeFilter = eventType) }
        refreshAuditEvents()
    }

    fun refreshAuditEvents() {
        launchRefreshAuditEvents()
    }

    private fun launchRefreshAuditEvents(): Job {
        refreshAuditJob?.cancel()
        val eventType = _uiState.value.auditEventTypeFilter
        val job = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingAudit = true, auditError = null) }
            getAuditEventsUseCase(eventType = eventType, limit = AUDIT_PAGE_SIZE, cursor = null)
                .onSuccess { page ->
                    _uiState.update {
                        it.copy(
                            isLoadingAudit = false,
                            auditEvents = page.events,
                            auditNextCursor = page.nextCursor,
                            auditError = null,
                        )
                    }
                }
                .onError { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingAudit = false,
                            auditError = err.toSettingsUiError(),
                        )
                    }
                }
        }
        refreshAuditJob = job
        return job
    }

    fun loadMoreAuditEvents() {
        val state = _uiState.value
        val cursor = state.auditNextCursor ?: return
        if (state.isLoadingAudit || state.isLoadingMoreAudit) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreAudit = true) }
            getAuditEventsUseCase(
                eventType = state.auditEventTypeFilter,
                limit = AUDIT_PAGE_SIZE,
                cursor = cursor,
            ).onSuccess { page ->
                _uiState.update { current ->
                    val existingIds = current.auditEvents.mapTo(HashSet()) { it.id }
                    val merged = current.auditEvents + page.events.filterNot { it.id in existingIds }
                    current.copy(
                        isLoadingMoreAudit = false,
                        auditEvents = merged,
                        auditNextCursor = page.nextCursor,
                        auditError = null,
                    )
                }
            }.onError { err ->
                _uiState.update { it.copy(isLoadingMoreAudit = false) }
                _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
            }
        }
    }

    // --- Admin Webhooks ---

    fun refreshWebhooks() {
        launchRefreshWebhooks()
    }

    private fun launchRefreshWebhooks(): Job = viewModelScope.launch {
        _uiState.update { it.copy(isLoadingWebhooks = true) }
        refreshWebhooksUseCase()
        _uiState.update { it.copy(isLoadingWebhooks = false) }
    }

    fun openCreateWebhook() {
        _uiState.update { it.copy(isWebhookDialogOpen = true, editingWebhook = null) }
    }

    fun openEditWebhook(webhook: Webhook) {
        _uiState.update { it.copy(isWebhookDialogOpen = true, editingWebhook = webhook) }
    }

    fun dismissWebhookDialog() {
        if (_uiState.value.isSubmittingWebhook) return
        _uiState.update { it.copy(isWebhookDialogOpen = false, editingWebhook = null) }
    }

    fun submitWebhook(
        name: String,
        preset: WebhookPreset,
        url: String,
        secret: String,
        clearSecret: Boolean,
        events: List<String>,
        isEnabled: Boolean,
    ) {
        if (_uiState.value.isSubmittingWebhook) return
        val editing = _uiState.value.editingWebhook
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingWebhook = true) }
            if (editing == null) {
                createWebhookUseCase(
                    CreateWebhookParams(
                        name = name,
                        preset = preset,
                        url = url,
                        secret = secret.takeIf { it.isNotBlank() },
                        events = events,
                        isEnabled = isEnabled,
                    )
                ).onSuccess {
                    _uiState.update {
                        it.copy(
                            isSubmittingWebhook = false,
                            isWebhookDialogOpen = false,
                            editingWebhook = null,
                        )
                    }
                    _events.emit(SettingsUiEvent.WebhookCreated)
                }.onError { err ->
                    _uiState.update { it.copy(isSubmittingWebhook = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
            } else {
                updateWebhookUseCase(
                    UpdateWebhookParams(
                        id = editing.id,
                        name = name,
                        preset = preset,
                        url = url,
                        secret = if (clearSecret) null else secret.takeIf { it.isNotBlank() },
                        clearSecret = clearSecret,
                        events = events,
                        isEnabled = isEnabled,
                    )
                ).onSuccess {
                    _uiState.update {
                        it.copy(
                            isSubmittingWebhook = false,
                            isWebhookDialogOpen = false,
                            editingWebhook = null,
                        )
                    }
                    _events.emit(SettingsUiEvent.WebhookUpdated)
                }.onError { err ->
                    _uiState.update { it.copy(isSubmittingWebhook = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
            }
        }
    }

    fun toggleWebhookEnabled(webhook: Webhook) {
        if (webhook.id in _uiState.value.togglingWebhookIds) return
        viewModelScope.launch {
            _uiState.update { it.copy(togglingWebhookIds = it.togglingWebhookIds + webhook.id) }
            updateWebhookUseCase(
                UpdateWebhookParams(
                    id = webhook.id,
                    isEnabled = !webhook.isEnabled,
                )
            ).onSuccess {
                _uiState.update { it.copy(togglingWebhookIds = it.togglingWebhookIds - webhook.id) }
                _events.emit(SettingsUiEvent.WebhookUpdated)
            }.onError { err ->
                _uiState.update { it.copy(togglingWebhookIds = it.togglingWebhookIds - webhook.id) }
                _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
            }
        }
    }

    fun testWebhook(webhook: Webhook) {
        if (webhook.id in _uiState.value.testingWebhookIds) return
        viewModelScope.launch {
            _uiState.update { it.copy(testingWebhookIds = it.testingWebhookIds + webhook.id) }
            testWebhookUseCase(webhook.id)
                .onSuccess { result ->
                    _uiState.update { it.copy(testingWebhookIds = it.testingWebhookIds - webhook.id) }
                    if (result.ok) {
                        _events.emit(SettingsUiEvent.WebhookTestSucceeded(result.statusCode))
                    } else {
                        _events.emit(SettingsUiEvent.WebhookTestFailed(result.statusCode, result.error))
                    }
                    refreshWebhooksUseCase()
                }
                .onError { err ->
                    _uiState.update { it.copy(testingWebhookIds = it.testingWebhookIds - webhook.id) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun requestDeleteWebhook(webhook: Webhook) {
        _uiState.update { it.copy(pendingDeleteWebhook = webhook) }
    }

    fun dismissDeleteWebhook() {
        _uiState.update { it.copy(pendingDeleteWebhook = null) }
    }

    fun confirmDeleteWebhook() {
        val target = _uiState.value.pendingDeleteWebhook ?: return
        if (target.id in _uiState.value.deletingWebhookIds) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pendingDeleteWebhook = null,
                    deletingWebhookIds = it.deletingWebhookIds + target.id,
                )
            }
            deleteWebhookUseCase(target.id)
                .onSuccess {
                    _uiState.update { it.copy(deletingWebhookIds = it.deletingWebhookIds - target.id) }
                    _events.emit(SettingsUiEvent.WebhookDeleted)
                }
                .onError { err ->
                    _uiState.update { it.copy(deletingWebhookIds = it.deletingWebhookIds - target.id) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    // --- Admin Storage & Maintenance ---

    fun refreshStorageStats() {
        launchRefreshStorageStats()
    }

    private fun launchRefreshStorageStats(): Job = viewModelScope.launch {
        _uiState.update { it.copy(isLoadingStorage = true, storageError = null) }
        getStorageStatsUseCase()
            .onSuccess { stats ->
                _uiState.update {
                    it.copy(
                        isLoadingStorage = false,
                        storageStats = stats,
                        storageError = null,
                    )
                }
            }
            .onError { err ->
                _uiState.update {
                    it.copy(
                        isLoadingStorage = false,
                        storageError = err.toSettingsUiError(),
                    )
                }
            }
    }

    fun setCleanupPurgeExpiredShares(checked: Boolean) {
        _uiState.update { it.copy(cleanupPurgeExpiredShares = checked) }
    }

    fun setCleanupPurgeOrphanUploads(checked: Boolean) {
        _uiState.update { it.copy(cleanupPurgeOrphanUploads = checked) }
    }

    fun setCleanupClearThumbnailCache(checked: Boolean) {
        _uiState.update { it.copy(cleanupClearThumbnailCache = checked) }
    }

    fun requestStorageCleanup() {
        val state = _uiState.value
        if (state.isCleaningStorage) return
        if (
            !state.cleanupPurgeExpiredShares &&
            !state.cleanupPurgeOrphanUploads &&
            !state.cleanupClearThumbnailCache
        ) {
            return
        }
        _uiState.update { it.copy(isStorageCleanupConfirmOpen = true) }
    }

    fun dismissStorageCleanupConfirm() {
        if (_uiState.value.isCleaningStorage) return
        _uiState.update { it.copy(isStorageCleanupConfirmOpen = false) }
    }

    fun confirmStorageCleanup() {
        val state = _uiState.value
        if (state.isCleaningStorage) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCleaningStorage = true, isStorageCleanupConfirmOpen = false) }
            runStorageCleanupUseCase(
                StorageCleanupRequest(
                    purgeExpiredShares = state.cleanupPurgeExpiredShares,
                    purgeOrphanUploads = state.cleanupPurgeOrphanUploads,
                    clearThumbnailCache = state.cleanupClearThumbnailCache,
                )
            ).onSuccess { result ->
                _uiState.update { it.copy(isCleaningStorage = false) }
                refreshStorageStats()
                _events.emit(SettingsUiEvent.StorageCleaned(result.freedBytes, result.removedItems))
            }.onError { err ->
                _uiState.update { it.copy(isCleaningStorage = false) }
                _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
            }
        }
    }

    // --- Personal Access Tokens (PAT) ---

    fun refreshApiTokens() {
        launchRefreshApiTokens()
    }

    private fun launchRefreshApiTokens(): Job = viewModelScope.launch {
        _uiState.update { it.copy(isLoadingApiTokens = true) }
        refreshApiTokensUseCase()
        _uiState.update { it.copy(isLoadingApiTokens = false) }
    }

    fun openCreateApiToken() {
        _uiState.update { it.copy(isCreateApiTokenOpen = true) }
    }

    fun dismissCreateApiToken() {
        if (_uiState.value.isSubmittingApiToken) return
        _uiState.update { it.copy(isCreateApiTokenOpen = false) }
    }

    fun submitCreateApiToken(
        name: String,
        scopes: List<ApiTokenScope>,
        expiresInSeconds: Long?,
    ) {
        if (_uiState.value.isSubmittingApiToken) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingApiToken = true) }
            createApiTokenUseCase(
                name = name,
                scopes = scopes,
                expiresInSeconds = expiresInSeconds,
            ).onSuccess { created ->
                _uiState.update {
                    it.copy(
                        isSubmittingApiToken = false,
                        isCreateApiTokenOpen = false,
                        createdApiToken = created,
                    )
                }
                _events.emit(SettingsUiEvent.ApiTokenCreated)
            }.onError { err ->
                _uiState.update { it.copy(isSubmittingApiToken = false) }
                _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
            }
        }
    }

    fun dismissCreatedApiToken() {
        _uiState.update { it.copy(createdApiToken = null) }
    }

    fun copyApiTokenSecret(secret: String) {
        platformActions.copyToClipboard(secret)
        viewModelScope.launch {
            _events.emit(SettingsUiEvent.ApiTokenSecretCopied)
        }
    }

    fun requestDeleteApiToken(token: ApiTokenInfo) {
        _uiState.update { it.copy(pendingDeleteApiToken = token) }
    }

    fun dismissDeleteApiToken() {
        _uiState.update { it.copy(pendingDeleteApiToken = null) }
    }

    fun confirmDeleteApiToken() {
        val target = _uiState.value.pendingDeleteApiToken ?: return
        if (target.id in _uiState.value.deletingApiTokenIds) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pendingDeleteApiToken = null,
                    deletingApiTokenIds = it.deletingApiTokenIds + target.id,
                )
            }
            deleteApiTokenUseCase(target.id)
                .onSuccess {
                    _uiState.update { it.copy(deletingApiTokenIds = it.deletingApiTokenIds - target.id) }
                    _events.emit(SettingsUiEvent.ApiTokenRevoked)
                }
                .onError { err ->
                    _uiState.update { it.copy(deletingApiTokenIds = it.deletingApiTokenIds - target.id) }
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

    private companion object {
        const val AUDIT_PAGE_SIZE = 50
    }
}
