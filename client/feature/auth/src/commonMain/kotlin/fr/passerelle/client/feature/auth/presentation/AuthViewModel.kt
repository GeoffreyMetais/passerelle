package fr.passerelle.client.feature.auth.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.onError
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.usecase.AcceptInviteUseCase
import fr.passerelle.client.core.domain.usecase.GetAuthStatusUseCase
import fr.passerelle.client.core.domain.usecase.LoginUseCase
import fr.passerelle.client.core.domain.usecase.PreviewInviteUseCase
import fr.passerelle.client.core.domain.usecase.SetupFirstAdminUseCase
import fr.passerelle.client.core.platform.PlatformActions
import fr.passerelle.client.core.platform.ServerUrlProvider
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AuthViewModel(
    private val loginUseCase: LoginUseCase,
    private val getAuthStatusUseCase: GetAuthStatusUseCase,
    private val setupFirstAdminUseCase: SetupFirstAdminUseCase,
    private val previewInviteUseCase: PreviewInviteUseCase,
    private val acceptInviteUseCase: AcceptInviteUseCase,
    private val serverUrlProvider: ServerUrlProvider,
    private val platformActions: PlatformActions,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AuthUiState(isServerUrlEditable = serverUrlProvider.isServerUrlConfigurable)
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<AuthEvent>(replay = 0, extraBufferCapacity = 16)
    val events: SharedFlow<AuthEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            val savedUrl = serverUrlProvider.getServerUrl()
            val initialInvite = platformActions.initialInviteToken
            _uiState.update {
                it.copy(
                    serverUrl = savedUrl,
                    isServerUrlEditable = serverUrlProvider.isServerUrlConfigurable,
                    mode = if (initialInvite != null) AuthMode.INVITE else AuthMode.LOGIN,
                    inviteTokenInput = initialInvite.orEmpty(),
                )
            }
            if (savedUrl.isNotBlank()) {
                if (initialInvite != null) {
                    verifyInvite()
                } else {
                    checkServerStatus(savedUrl)
                }
            }
        }
    }

    fun checkServerStatus(urlOverride: String? = null) {
        val targetUrl = (urlOverride ?: _uiState.value.serverUrl).trim()
        if (targetUrl.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingStatus = true) }
            getAuthStatusUseCase(targetUrl)
                .onSuccess { status ->
                    _uiState.update { current ->
                        val nextMode = if (status.needsSetup) {
                            AuthMode.SETUP
                        } else if (current.mode == AuthMode.SETUP) {
                            AuthMode.LOGIN
                        } else {
                            current.mode
                        }
                        current.copy(isCheckingStatus = false, mode = nextMode)
                    }
                }
                .onError {
                    _uiState.update { it.copy(isCheckingStatus = false) }
                }
        }
    }

    fun onServerUrlChanged(value: String) {
        _uiState.update { it.copy(serverUrl = value, error = null) }
    }

    fun onUsernameChanged(value: String) {
        _uiState.update { it.copy(username = value, error = null) }
    }

    fun onPasswordChanged(value: String) {
        _uiState.update { it.copy(password = value, error = null) }
    }

    fun onConfirmPasswordChanged(value: String) {
        _uiState.update { it.copy(confirmPassword = value, error = null) }
    }

    fun onInviteTokenChanged(value: String) {
        _uiState.update { it.copy(inviteTokenInput = value, invitePreview = null, error = null) }
    }

    fun onTotpCodeChanged(value: String) {
        _uiState.update { it.copy(totpCode = value, error = null) }
    }

    fun onToggleUseRecoveryCode() {
        _uiState.update {
            it.copy(useRecoveryCode = !it.useRecoveryCode, totpCode = "", error = null)
        }
    }

    fun onTogglePasswordVisibility() {
        _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
    }

    fun switchToInviteMode() {
        _uiState.update {
            it.copy(
                mode = AuthMode.INVITE,
                password = "",
                confirmPassword = "",
                error = null,
            )
        }
    }

    fun switchToLoginMode() {
        _uiState.update {
            it.copy(
                mode = AuthMode.LOGIN,
                password = "",
                confirmPassword = "",
                invitePreview = null,
                error = null,
            )
        }
        val url = _uiState.value.serverUrl
        if (url.isNotBlank()) {
            checkServerStatus(url)
        }
    }

    fun verifyInvite() {
        val current = _uiState.value
        if (current.isLoading) return
        viewModelScope.launch {
            val resolvedUrl = current.serverUrl.ifBlank { serverUrlProvider.getServerUrl() }
            val normalizedUrl = LoginUseCase.normalizeServerUrl(resolvedUrl)
            _uiState.update {
                it.copy(
                    serverUrl = normalizedUrl ?: it.serverUrl,
                    isLoading = true,
                    error = null,
                )
            }
            previewInviteUseCase(
                serverUrl = normalizedUrl ?: resolvedUrl,
                rawTokenOrUrl = current.inviteTokenInput,
            ).onSuccess { preview ->
                _uiState.update {
                    it.copy(isLoading = false, invitePreview = preview, error = null)
                }
            }.onError { err ->
                _uiState.update {
                    it.copy(isLoading = false, invitePreview = null, error = err.toAuthUiError())
                }
            }
        }
    }

    fun submit() {
        val current = _uiState.value
        if (current.isLoading) return

        when (current.mode) {
            AuthMode.LOGIN -> submitLogin(current)
            AuthMode.SETUP -> submitSetup(current)
            AuthMode.INVITE -> {
                if (current.invitePreview == null) {
                    verifyInvite()
                } else {
                    submitAcceptInvite(current)
                }
            }
        }
    }

    private fun submitLogin(current: AuthUiState) {
        viewModelScope.launch {
            val resolvedUrl = current.serverUrl.ifBlank { serverUrlProvider.getServerUrl() }
            val normalizedUrl = LoginUseCase.normalizeServerUrl(resolvedUrl)
            _uiState.update {
                it.copy(
                    serverUrl = normalizedUrl ?: it.serverUrl,
                    isLoading = true,
                    error = null,
                )
            }
            loginUseCase(
                serverUrl = normalizedUrl ?: resolvedUrl,
                username = current.username,
                password = current.password,
                deviceName = platformActions.deviceName,
                totpCode = current.totpCode,
                recoveryCode = if (current.useRecoveryCode) current.totpCode else null,
            ).onSuccess {
                _uiState.update {
                    it.copy(isLoading = false, error = null, requiresTotp = false, totpCode = "")
                }
                _events.emit(AuthEvent.LoginSucceeded)
            }.onError { appError ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        requiresTotp = appError is AppError.TotpRequired,
                        error = appError.toAuthUiError(),
                    )
                }
            }
        }
    }

    private fun submitSetup(current: AuthUiState) {
        if (current.password != current.confirmPassword) {
            _uiState.update { it.copy(error = UiError(ErrorMessageKey.PASSWORD_MISMATCH)) }
            return
        }
        viewModelScope.launch {
            val resolvedUrl = current.serverUrl.ifBlank { serverUrlProvider.getServerUrl() }
            val normalizedUrl = LoginUseCase.normalizeServerUrl(resolvedUrl)
            _uiState.update {
                it.copy(
                    serverUrl = normalizedUrl ?: it.serverUrl,
                    isLoading = true,
                    error = null,
                )
            }
            setupFirstAdminUseCase(
                serverUrl = normalizedUrl ?: resolvedUrl,
                username = current.username,
                password = current.password,
                deviceName = platformActions.deviceName,
            ).onSuccess {
                _uiState.update {
                    it.copy(isLoading = false, error = null)
                }
                _events.emit(AuthEvent.LoginSucceeded)
            }.onError { appError ->
                _uiState.update { it.copy(isLoading = false, error = appError.toAuthUiError()) }
            }
        }
    }

    private fun submitAcceptInvite(current: AuthUiState) {
        if (current.password != current.confirmPassword) {
            _uiState.update { it.copy(error = UiError(ErrorMessageKey.PASSWORD_MISMATCH)) }
            return
        }
        viewModelScope.launch {
            val resolvedUrl = current.serverUrl.ifBlank { serverUrlProvider.getServerUrl() }
            val normalizedUrl = LoginUseCase.normalizeServerUrl(resolvedUrl)
            _uiState.update {
                it.copy(
                    serverUrl = normalizedUrl ?: it.serverUrl,
                    isLoading = true,
                    error = null,
                )
            }
            acceptInviteUseCase(
                serverUrl = normalizedUrl ?: resolvedUrl,
                rawTokenOrUrl = current.inviteTokenInput,
                username = current.username,
                password = current.password,
                deviceName = platformActions.deviceName,
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        inviteTokenInput = "",
                        invitePreview = null,
                        error = null,
                    )
                }
                _events.emit(AuthEvent.LoginSucceeded)
            }.onError { appError ->
                _uiState.update { it.copy(isLoading = false, error = appError.toAuthUiError()) }
            }
        }
    }
}
