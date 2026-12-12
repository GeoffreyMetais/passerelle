package fr.passerelle.client.feature.auth.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.onError
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.model.LoginResult
import fr.passerelle.client.core.domain.model.TwoFactorMethod
import fr.passerelle.client.core.domain.model.WebAuthnAssertionChallenge
import fr.passerelle.client.core.domain.model.WebAuthnCreationChallenge
import fr.passerelle.client.core.domain.usecase.AcceptInviteUseCase
import fr.passerelle.client.core.domain.usecase.CompleteOnboardingSessionUseCase
import fr.passerelle.client.core.domain.usecase.FinishWebAuthnLoginUseCase
import fr.passerelle.client.core.domain.usecase.GetAuthStatusUseCase
import fr.passerelle.client.core.domain.usecase.LoginUseCase
import fr.passerelle.client.core.domain.usecase.OnboardingConfirmTotpUseCase
import fr.passerelle.client.core.domain.usecase.OnboardingFinishWebAuthnUseCase
import fr.passerelle.client.core.domain.usecase.OnboardingSetupTotpUseCase
import fr.passerelle.client.core.domain.usecase.OnboardingStartWebAuthnUseCase
import fr.passerelle.client.core.domain.usecase.PreviewInviteUseCase
import fr.passerelle.client.core.domain.usecase.SetupFirstAdminUseCase
import fr.passerelle.client.core.domain.usecase.StartWebAuthnLoginUseCase
import fr.passerelle.client.core.domain.usecase.VerifyTwoFactorLoginUseCase
import fr.passerelle.client.core.platform.PlatformActions
import fr.passerelle.client.core.platform.SecurityKeyErrorCode
import fr.passerelle.client.core.platform.SecurityKeyException
import fr.passerelle.client.core.platform.SecurityKeyProvider
import fr.passerelle.client.core.platform.ServerUrlProvider
import fr.passerelle.client.core.platform.WebAuthnAuthenticatorSelection
import fr.passerelle.client.core.platform.WebAuthnCreationOptions
import fr.passerelle.client.core.platform.WebAuthnCredentialDescriptor
import fr.passerelle.client.core.platform.WebAuthnPubKeyCredParam
import fr.passerelle.client.core.platform.WebAuthnRelyingParty
import fr.passerelle.client.core.platform.WebAuthnRequestOptions
import fr.passerelle.client.core.platform.WebAuthnUserEntity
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
    private val verifyTwoFactorLoginUseCase: VerifyTwoFactorLoginUseCase,
    private val startWebAuthnLoginUseCase: StartWebAuthnLoginUseCase,
    private val finishWebAuthnLoginUseCase: FinishWebAuthnLoginUseCase,
    private val onboardingSetupTotpUseCase: OnboardingSetupTotpUseCase,
    private val onboardingConfirmTotpUseCase: OnboardingConfirmTotpUseCase,
    private val onboardingStartWebAuthnUseCase: OnboardingStartWebAuthnUseCase,
    private val onboardingFinishWebAuthnUseCase: OnboardingFinishWebAuthnUseCase,
    private val completeOnboardingSessionUseCase: CompleteOnboardingSessionUseCase,
    private val securityKeyProvider: SecurityKeyProvider,
    private val serverUrlProvider: ServerUrlProvider,
    private val platformActions: PlatformActions,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AuthUiState(
            isServerUrlEditable = serverUrlProvider.isServerUrlConfigurable,
            isSecurityKeySupported = securityKeyProvider.isSupported,
        )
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
                    isSecurityKeySupported = securityKeyProvider.isSupported,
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

    fun onTogglePasswordVisibility() {
        _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
    }

    fun onTwoFactorCodeChanged(value: String) {
        _uiState.update { it.copy(twoFactorCodeInput = value, error = null) }
    }

    fun onToggleRecoveryCodeMode() {
        _uiState.update {
            it.copy(
                useRecoveryCode = !it.useRecoveryCode,
                twoFactorCodeInput = "",
                error = null,
            )
        }
    }

    fun onOnboardingTabChanged(useSecurityKey: Boolean) {
        _uiState.update {
            it.copy(
                onboardingUseSecurityKey = useSecurityKey,
                error = null,
            )
        }
        val current = _uiState.value
        if (!useSecurityKey && current.onboardingTotpSetup == null && !current.isLoading) {
            viewModelScope.launch {
                val resolvedUrl = current.serverUrl.ifBlank { serverUrlProvider.getServerUrl() }
                val challengeToken = current.twoFactorChallengeToken ?: return@launch
                loadOnboardingTotpSetup(
                    serverUrl = LoginUseCase.normalizeServerUrl(resolvedUrl) ?: resolvedUrl,
                    challengeToken = challengeToken,
                )
            }
        }
    }

    fun onOnboardingKeyNameChanged(value: String) {
        _uiState.update { it.copy(onboardingKeyName = value, error = null) }
    }

    fun copyOnboardingSecret() {
        val secret = _uiState.value.onboardingTotpSetup?.secret ?: return
        platformActions.copyToClipboard(secret)
    }

    fun copyOnboardingRecoveryCodes() {
        val codes = _uiState.value.onboardingResult?.recoveryCodes ?: return
        if (codes.isNotEmpty()) {
            platformActions.copyToClipboard(codes.joinToString("\n"))
        }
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

    fun cancelTwoFactor() {
        _uiState.update {
            it.copy(
                mode = AuthMode.LOGIN,
                twoFactorChallengeToken = null,
                twoFactorAvailableMethods = emptyList(),
                useRecoveryCode = false,
                twoFactorCodeInput = "",
                onboardingTotpSetup = null,
                onboardingUseSecurityKey = false,
                onboardingKeyName = "",
                onboardingResult = null,
                isLoading = false,
                error = null,
            )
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
            AuthMode.TWO_FACTOR_VERIFY -> submitTwoFactorVerify(current)
            AuthMode.TWO_FACTOR_SETUP_REQUIRED -> {
                if (current.onboardingResult != null) {
                    finishOnboarding()
                } else if (current.onboardingUseSecurityKey) {
                    registerOnboardingSecurityKey()
                } else {
                    submitOnboardingConfirmTotp(current)
                }
            }
        }
    }

    fun authenticateWithSecurityKey() {
        val current = _uiState.value
        if (current.isLoading) return
        val challengeToken = current.twoFactorChallengeToken ?: return
        if (!securityKeyProvider.isSupported) {
            _uiState.update { it.copy(error = AppError.SecurityKeyUnsupported.toAuthUiError()) }
            return
        }

        viewModelScope.launch {
            val resolvedUrl = current.serverUrl.ifBlank { serverUrlProvider.getServerUrl() }
            val targetUrl = LoginUseCase.normalizeServerUrl(resolvedUrl) ?: resolvedUrl
            _uiState.update { it.copy(isLoading = true, error = null) }

            var challenge: WebAuthnAssertionChallenge? = null
            startWebAuthnLoginUseCase(
                serverUrl = targetUrl,
                challengeToken = challengeToken,
            ).onSuccess {
                challenge = it
            }.onError { err ->
                _uiState.update { it.copy(isLoading = false, error = err.toAuthUiError()) }
            }
            val started = challenge ?: return@launch

            val assertionResult = securityKeyProvider.getAssertion(started.toRequestOptions())
            val assertion = assertionResult.getOrElse { throwable ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = throwable.toSecurityKeyAppError().toAuthUiError(),
                    )
                }
                return@launch
            }

            finishWebAuthnLoginUseCase(
                serverUrl = targetUrl,
                challengeToken = challengeToken,
                challengeId = started.challengeId,
                credentialId = assertion.credentialId,
                clientDataJson = assertion.clientDataJson,
                authenticatorData = assertion.authenticatorData,
                signature = assertion.signature,
            ).onSuccess {
                _uiState.update { it.copy(isLoading = false, error = null) }
                _events.emit(AuthEvent.LoginSucceeded)
            }.onError { err ->
                _uiState.update { it.copy(isLoading = false, error = err.toAuthUiError()) }
            }
        }
    }

    fun registerOnboardingSecurityKey() {
        val current = _uiState.value
        if (current.isLoading) return
        val challengeToken = current.twoFactorChallengeToken ?: return
        if (!securityKeyProvider.isSupported) {
            _uiState.update { it.copy(error = AppError.SecurityKeyUnsupported.toAuthUiError()) }
            return
        }
        val trimmedName = current.onboardingKeyName.trim()
        if (trimmedName.isEmpty() || trimmedName.length > MAX_SECURITY_KEY_NAME_LENGTH) {
            _uiState.update { it.copy(error = UiError(ErrorMessageKey.REQUIRED_FIELDS)) }
            return
        }

        viewModelScope.launch {
            val resolvedUrl = current.serverUrl.ifBlank { serverUrlProvider.getServerUrl() }
            val targetUrl = LoginUseCase.normalizeServerUrl(resolvedUrl) ?: resolvedUrl
            _uiState.update { it.copy(isLoading = true, error = null) }

            var challenge: WebAuthnCreationChallenge? = null
            onboardingStartWebAuthnUseCase(
                serverUrl = targetUrl,
                challengeToken = challengeToken,
            ).onSuccess {
                challenge = it
            }.onError { err ->
                _uiState.update { it.copy(isLoading = false, error = err.toAuthUiError()) }
            }
            val started = challenge ?: return@launch

            val registrationResult = securityKeyProvider.createCredential(started.toCreationOptions())
            val registration = registrationResult.getOrElse { throwable ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = throwable.toSecurityKeyAppError().toAuthUiError(),
                    )
                }
                return@launch
            }

            onboardingFinishWebAuthnUseCase(
                serverUrl = targetUrl,
                challengeToken = challengeToken,
                challengeId = started.challengeId,
                name = trimmedName,
                credentialId = registration.credentialId,
                clientDataJson = registration.clientDataJson,
                attestationObject = registration.attestationObject,
                transports = registration.transports,
            ).onSuccess { result ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        onboardingResult = result,
                        error = null,
                    )
                }
            }.onError { err ->
                _uiState.update { it.copy(isLoading = false, error = err.toAuthUiError()) }
            }
        }
    }

    fun finishOnboarding() {
        val current = _uiState.value
        val result = current.onboardingResult ?: return
        if (current.isLoading) return
        viewModelScope.launch {
            completeOnboardingSessionUseCase(result.session)
            _events.emit(AuthEvent.LoginSucceeded)
        }
    }

    private fun submitLogin(current: AuthUiState) {
        viewModelScope.launch {
            val resolvedUrl = current.serverUrl.ifBlank { serverUrlProvider.getServerUrl() }
            val normalizedUrl = LoginUseCase.normalizeServerUrl(resolvedUrl)
            val targetUrl = normalizedUrl ?: resolvedUrl
            _uiState.update {
                it.copy(
                    serverUrl = normalizedUrl ?: it.serverUrl,
                    isLoading = true,
                    error = null,
                )
            }
            loginUseCase(
                serverUrl = targetUrl,
                username = current.username,
                password = current.password,
                deviceName = platformActions.deviceName,
            ).onSuccess { result ->
                handleLoginResult(result = result, serverUrl = targetUrl)
            }.onError { appError ->
                _uiState.update { it.copy(isLoading = false, error = appError.toAuthUiError()) }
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
            val targetUrl = normalizedUrl ?: resolvedUrl
            _uiState.update {
                it.copy(
                    serverUrl = normalizedUrl ?: it.serverUrl,
                    isLoading = true,
                    error = null,
                )
            }
            acceptInviteUseCase(
                serverUrl = targetUrl,
                rawTokenOrUrl = current.inviteTokenInput,
                username = current.username,
                password = current.password,
                deviceName = platformActions.deviceName,
            ).onSuccess { result ->
                _uiState.update {
                    it.copy(
                        inviteTokenInput = "",
                        invitePreview = null,
                    )
                }
                handleLoginResult(result = result, serverUrl = targetUrl)
            }.onError { appError ->
                _uiState.update { it.copy(isLoading = false, error = appError.toAuthUiError()) }
            }
        }
    }

    private suspend fun handleLoginResult(result: LoginResult, serverUrl: String) {
        when (result) {
            is LoginResult.Authenticated -> {
                _uiState.update { it.copy(isLoading = false, error = null) }
                _events.emit(AuthEvent.LoginSucceeded)
            }
            is LoginResult.TwoFactorRequired -> {
                val defaultToRecovery = TwoFactorMethod.TOTP !in result.availableMethods &&
                    (TwoFactorMethod.WEBAUTHN !in result.availableMethods || !securityKeyProvider.isSupported)
                _uiState.update {
                    it.copy(
                        mode = AuthMode.TWO_FACTOR_VERIFY,
                        twoFactorChallengeToken = result.challengeToken,
                        twoFactorAvailableMethods = result.availableMethods,
                        useRecoveryCode = defaultToRecovery,
                        twoFactorCodeInput = "",
                        isLoading = false,
                        error = null,
                    )
                }
            }
            is LoginResult.TwoFactorSetupRequired -> {
                _uiState.update {
                    it.copy(
                        mode = AuthMode.TWO_FACTOR_SETUP_REQUIRED,
                        twoFactorChallengeToken = result.challengeToken,
                        twoFactorAvailableMethods = emptyList(),
                        useRecoveryCode = false,
                        twoFactorCodeInput = "",
                        onboardingTotpSetup = null,
                        onboardingUseSecurityKey = false,
                        onboardingKeyName = "",
                        onboardingResult = null,
                        isLoading = false,
                        error = null,
                    )
                }
                loadOnboardingTotpSetup(
                    serverUrl = serverUrl,
                    challengeToken = result.challengeToken,
                )
            }
        }
    }

    private suspend fun loadOnboardingTotpSetup(
        serverUrl: String,
        challengeToken: String,
    ) {
        _uiState.update { it.copy(isLoading = true, error = null) }
        onboardingSetupTotpUseCase(
            serverUrl = serverUrl,
            challengeToken = challengeToken,
        ).onSuccess { setup ->
            _uiState.update {
                it.copy(
                    isLoading = false,
                    onboardingTotpSetup = setup,
                    error = null,
                )
            }
        }.onError { err ->
            _uiState.update {
                it.copy(
                    isLoading = false,
                    error = err.toAuthUiError(),
                )
            }
        }
    }

    private fun submitTwoFactorVerify(current: AuthUiState) {
        if (current.useRecoveryCode || TwoFactorMethod.TOTP in current.twoFactorAvailableMethods) {
            val challengeToken = current.twoFactorChallengeToken ?: return
            val method = if (current.useRecoveryCode) {
                TwoFactorMethod.RECOVERY_CODE
            } else {
                TwoFactorMethod.TOTP
            }
            viewModelScope.launch {
                val resolvedUrl = current.serverUrl.ifBlank { serverUrlProvider.getServerUrl() }
                val targetUrl = LoginUseCase.normalizeServerUrl(resolvedUrl) ?: resolvedUrl
                _uiState.update { it.copy(isLoading = true, error = null) }
                verifyTwoFactorLoginUseCase(
                    serverUrl = targetUrl,
                    challengeToken = challengeToken,
                    method = method,
                    code = current.twoFactorCodeInput,
                ).onSuccess {
                    _uiState.update { it.copy(isLoading = false, error = null) }
                    _events.emit(AuthEvent.LoginSucceeded)
                }.onError { err ->
                    _uiState.update { it.copy(isLoading = false, error = err.toAuthUiError()) }
                }
            }
        } else if (TwoFactorMethod.WEBAUTHN in current.twoFactorAvailableMethods && securityKeyProvider.isSupported) {
            authenticateWithSecurityKey()
        }
    }

    private fun submitOnboardingConfirmTotp(current: AuthUiState) {
        val challengeToken = current.twoFactorChallengeToken ?: return
        viewModelScope.launch {
            val resolvedUrl = current.serverUrl.ifBlank { serverUrlProvider.getServerUrl() }
            val targetUrl = LoginUseCase.normalizeServerUrl(resolvedUrl) ?: resolvedUrl
            _uiState.update { it.copy(isLoading = true, error = null) }
            onboardingConfirmTotpUseCase(
                serverUrl = targetUrl,
                challengeToken = challengeToken,
                code = current.twoFactorCodeInput,
            ).onSuccess { result ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        onboardingResult = result,
                        error = null,
                    )
                }
            }.onError { err ->
                _uiState.update { it.copy(isLoading = false, error = err.toAuthUiError()) }
            }
        }
    }

    private companion object {
        const val MAX_SECURITY_KEY_NAME_LENGTH = 64
    }
}

private fun WebAuthnAssertionChallenge.toRequestOptions(): WebAuthnRequestOptions =
    WebAuthnRequestOptions(
        challenge = challenge,
        rpId = rpId,
        allowCredentials = allowCredentials.map {
            WebAuthnCredentialDescriptor(type = it.type, id = it.id, transports = it.transports)
        },
        timeout = timeout,
        userVerification = userVerification,
    )

private fun WebAuthnCreationChallenge.toCreationOptions(): WebAuthnCreationOptions =
    WebAuthnCreationOptions(
        challenge = challenge,
        rp = WebAuthnRelyingParty(name = rpName, id = rpId),
        user = WebAuthnUserEntity(id = userId, name = userName, displayName = userDisplayName),
        pubKeyCredParams = pubKeyCredParams.map {
            WebAuthnPubKeyCredParam(type = it.type, alg = it.alg)
        },
        excludeCredentials = excludeCredentials.map {
            WebAuthnCredentialDescriptor(type = it.type, id = it.id, transports = it.transports)
        },
        authenticatorSelection = WebAuthnAuthenticatorSelection(
            residentKey = residentKey,
            userVerification = userVerification,
        ),
        timeout = timeout,
        attestation = attestation,
    )

private fun Throwable.toSecurityKeyAppError(): AppError = when (this) {
    is SecurityKeyException -> when (code) {
        SecurityKeyErrorCode.CANCELLED -> AppError.SecurityKeyCancelled
        SecurityKeyErrorCode.UNSUPPORTED -> AppError.SecurityKeyUnsupported
        SecurityKeyErrorCode.INVALID_STATE, SecurityKeyErrorCode.FAILED -> AppError.SecurityKeyFailed
    }
    else -> AppError.SecurityKeyFailed
}
