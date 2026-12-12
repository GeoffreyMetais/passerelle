package fr.passerelle.client.feature.auth.presentation

import app.cash.turbine.test
import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.LoginResult
import fr.passerelle.client.core.domain.model.OnboardingTwoFactorResult
import fr.passerelle.client.core.domain.model.RegisterSecurityKeyResult
import fr.passerelle.client.core.domain.model.SecurityKeyInfo
import fr.passerelle.client.core.domain.model.SecurityPolicy
import fr.passerelle.client.core.domain.model.TotpSetupData
import fr.passerelle.client.core.domain.model.TwoFactorMethod
import fr.passerelle.client.core.domain.model.TwoFactorStatus
import fr.passerelle.client.core.domain.model.WebAuthnAssertionChallenge
import fr.passerelle.client.core.domain.model.WebAuthnCreationChallenge
import fr.passerelle.client.core.domain.repository.AuthRepository
import fr.passerelle.client.core.domain.repository.TwoFactorRepository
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
import fr.passerelle.client.core.platform.ShareOutcome
import fr.passerelle.client.core.platform.WebAuthnAssertionResult
import fr.passerelle.client.core.platform.WebAuthnCreationOptions
import fr.passerelle.client.core.platform.WebAuthnRegistrationResult
import fr.passerelle.client.core.platform.WebAuthnRequestOptions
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

private class FakeAuthRepositoryForVm : AuthRepository {
    private val defaultSession = AuthSession("acc", "ref", 900, "https://s.domaine.fr")
    var result: Resource<LoginResult> = Resource.Success(LoginResult.Authenticated(defaultSession))
    var lastLoginServerUrl: String? = null
    var lastLoginUsername: String? = null

    override fun observeIsAuthenticated(): StateFlow<Boolean> = MutableStateFlow(false)

    override suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<LoginResult> {
        lastLoginServerUrl = serverUrl
        lastLoginUsername = username
        return result
    }

    override suspend fun logout(): Resource<Unit> = Resource.Success(Unit)
}

private class FakeTwoFactorRepositoryForVm : TwoFactorRepository {
    private val defaultSession = AuthSession("2fa-acc", "2fa-ref", 900, "https://s.domaine.fr")
    private val statusFlow = MutableStateFlow<TwoFactorStatus?>(null)
    private val policyFlow = MutableStateFlow<SecurityPolicy?>(null)

    var lastVerifyServerUrl: String? = null
    var lastVerifyChallengeToken: String? = null
    var lastVerifyMethod: TwoFactorMethod? = null
    var lastVerifyCode: String? = null
    var verifyLoginResult: Resource<AuthSession> = Resource.Success(defaultSession)

    var startWebAuthnLoginCalls = 0
    var finishWebAuthnLoginCalls = 0
    var lastFinishAssertionCredentialId: String? = null
    var finishWebAuthnResult: Resource<AuthSession> = Resource.Success(defaultSession)

    var onboardingSetupTotpCalls = 0
    var onboardingTotpSetupData = TotpSetupData(
        secret = "JBSWY3DPEHPK3PXP",
        otpauthUri = "otpauth://totp/Passerelle:admin?secret=JBSWY3DPEHPK3PXP",
        qrSvg = "<svg viewBox=\"0 0 21 21\"><rect x=\"0\" y=\"0\" width=\"1\" height=\"1\"/></svg>",
    )
    var lastOnboardingConfirmCode: String? = null
    var onboardingConfirmResult: Resource<OnboardingTwoFactorResult> = Resource.Success(
        OnboardingTwoFactorResult(
            session = defaultSession,
            recoveryCodes = listOf("AAAA-BBBB", "CCCC-DDDD"),
        )
    )
    var completedOnboardingSession: AuthSession? = null

    override fun observeTwoFactorStatus(): StateFlow<TwoFactorStatus?> = statusFlow
    override fun observeSecurityPolicy(): StateFlow<SecurityPolicy?> = policyFlow

    override suspend fun verifyLoginCode(
        serverUrl: String,
        challengeToken: String,
        method: TwoFactorMethod,
        code: String,
    ): Resource<AuthSession> {
        lastVerifyServerUrl = serverUrl
        lastVerifyChallengeToken = challengeToken
        lastVerifyMethod = method
        lastVerifyCode = code
        return verifyLoginResult
    }

    override suspend fun startLoginWebAuthn(
        serverUrl: String,
        challengeToken: String,
    ): Resource<WebAuthnAssertionChallenge> {
        startWebAuthnLoginCalls += 1
        return Resource.Success(
            WebAuthnAssertionChallenge(
                challengeId = "cid-1",
                challenge = "chg-base64",
                rpId = "s.domaine.fr",
                allowCredentials = emptyList(),
                timeout = 60_000L,
                userVerification = "preferred",
            )
        )
    }

    override suspend fun finishLoginWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        credentialId: String,
        clientDataJson: String,
        authenticatorData: String,
        signature: String,
    ): Resource<AuthSession> {
        finishWebAuthnLoginCalls += 1
        lastFinishAssertionCredentialId = credentialId
        return finishWebAuthnResult
    }

    override suspend fun onboardingSetupTotp(
        serverUrl: String,
        challengeToken: String,
    ): Resource<TotpSetupData> {
        onboardingSetupTotpCalls += 1
        return Resource.Success(onboardingTotpSetupData)
    }

    override suspend fun onboardingConfirmTotp(
        serverUrl: String,
        challengeToken: String,
        code: String,
    ): Resource<OnboardingTwoFactorResult> {
        lastOnboardingConfirmCode = code
        return onboardingConfirmResult
    }

    override suspend fun onboardingStartWebAuthn(
        serverUrl: String,
        challengeToken: String,
    ): Resource<WebAuthnCreationChallenge> = Resource.Success(
        WebAuthnCreationChallenge(
            challengeId = "cid-onboard",
            challenge = "chg-onboard",
            rpName = "Passerelle",
            rpId = "s.domaine.fr",
            userId = "u-1",
            userName = "admin",
            userDisplayName = "admin",
            pubKeyCredParams = emptyList(),
            excludeCredentials = emptyList(),
            residentKey = "preferred",
            userVerification = "preferred",
            timeout = 60_000L,
            attestation = "none",
        )
    )

    override suspend fun onboardingFinishWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: List<String>,
    ): Resource<OnboardingTwoFactorResult> = onboardingConfirmResult

    override suspend fun completeOnboardingSession(session: AuthSession) {
        completedOnboardingSession = session
    }

    override suspend fun getTwoFactorStatus(): Resource<TwoFactorStatus> =
        Resource.Error(AppError.UnexpectedError("Unused"))

    override suspend fun setupTotp(): Resource<TotpSetupData> =
        Resource.Error(AppError.UnexpectedError("Unused"))

    override suspend fun confirmTotp(code: String): Resource<List<String>> =
        Resource.Error(AppError.UnexpectedError("Unused"))

    override suspend fun disableTotp(currentPassword: String): Resource<Unit> =
        Resource.Error(AppError.UnexpectedError("Unused"))

    override suspend fun regenerateRecoveryCodes(currentPassword: String): Resource<List<String>> =
        Resource.Error(AppError.UnexpectedError("Unused"))

    override suspend fun startWebAuthnRegistration(): Resource<WebAuthnCreationChallenge> =
        Resource.Error(AppError.UnexpectedError("Unused"))

    override suspend fun finishWebAuthnRegistration(
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: List<String>,
    ): Resource<RegisterSecurityKeyResult> = Resource.Success(
        RegisterSecurityKeyResult(
            securityKey = SecurityKeyInfo("k1", name, Instant.parse("2026-12-01T00:00:00Z")),
            recoveryCodes = emptyList(),
        )
    )

    override suspend fun deleteSecurityKey(id: String): Resource<Unit> = Resource.Success(Unit)
    override suspend fun getSecurityPolicy(): Resource<SecurityPolicy> =
        Resource.Success(SecurityPolicy(false))

    override suspend fun updateSecurityPolicy(requireTwoFactorGlobal: Boolean): Resource<SecurityPolicy> =
        Resource.Success(SecurityPolicy(requireTwoFactorGlobal))
}

private class FakeSecurityKeyProviderForVm(
    override var isSupported: Boolean = true,
) : SecurityKeyProvider {
    var getAssertionCalls = 0
    var nextAssertionResult: Result<WebAuthnAssertionResult> = Result.success(
        WebAuthnAssertionResult(
            credentialId = "cred-1",
            clientDataJson = "cdj-1",
            authenticatorData = "auth-1",
            signature = "sig-1",
        )
    )
    var nextRegistrationResult: Result<WebAuthnRegistrationResult> = Result.success(
        WebAuthnRegistrationResult(
            credentialId = "cred-reg-1",
            clientDataJson = "cdj-reg-1",
            attestationObject = "att-reg-1",
            transports = listOf("usb"),
        )
    )

    override suspend fun createCredential(options: WebAuthnCreationOptions): Result<WebAuthnRegistrationResult> =
        nextRegistrationResult

    override suspend fun getAssertion(options: WebAuthnRequestOptions): Result<WebAuthnAssertionResult> {
        getAssertionCalls += 1
        return nextAssertionResult
    }
}

private class FakeServerUrlProviderForAuth(
    private var url: String = "https://s.domaine.fr",
    override val isServerUrlConfigurable: Boolean = true,
) : ServerUrlProvider {
    override suspend fun getServerUrl(): String = url
    override suspend fun setServerUrl(url: String) { this.url = url }
}

private class FakePlatformActionsForAuth : PlatformActions {
    override val deviceName: String = "Test Device"
    var lastCopiedText: String? = null
    override fun copyToClipboard(text: String) { lastCopiedText = text }
    override suspend fun shareLink(url: String, title: String): ShareOutcome = ShareOutcome.COPIED_TO_CLIPBOARD
    override fun openExternalUrl(url: String) {}
}

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val authRepo = FakeAuthRepositoryForVm()
    private val twoFactorRepo = FakeTwoFactorRepositoryForVm()
    private val securityKeyProvider = FakeSecurityKeyProviderForVm()
    private val serverUrlProvider = FakeServerUrlProviderForAuth()
    private val platformActions = FakePlatformActionsForAuth()
    private lateinit var viewModel: AuthViewModel

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = createViewModel()
    }

    private fun createViewModel(): AuthViewModel = AuthViewModel(
        loginUseCase = LoginUseCase(authRepo),
        getAuthStatusUseCase = GetAuthStatusUseCase(authRepo),
        setupFirstAdminUseCase = SetupFirstAdminUseCase(authRepo),
        previewInviteUseCase = PreviewInviteUseCase(authRepo),
        acceptInviteUseCase = AcceptInviteUseCase(authRepo),
        verifyTwoFactorLoginUseCase = VerifyTwoFactorLoginUseCase(twoFactorRepo),
        startWebAuthnLoginUseCase = StartWebAuthnLoginUseCase(twoFactorRepo),
        finishWebAuthnLoginUseCase = FinishWebAuthnLoginUseCase(twoFactorRepo),
        onboardingSetupTotpUseCase = OnboardingSetupTotpUseCase(twoFactorRepo),
        onboardingConfirmTotpUseCase = OnboardingConfirmTotpUseCase(twoFactorRepo),
        onboardingStartWebAuthnUseCase = OnboardingStartWebAuthnUseCase(twoFactorRepo),
        onboardingFinishWebAuthnUseCase = OnboardingFinishWebAuthnUseCase(twoFactorRepo),
        completeOnboardingSessionUseCase = CompleteOnboardingSessionUseCase(twoFactorRepo),
        securityKeyProvider = securityKeyProvider,
        serverUrlProvider = serverUrlProvider,
        platformActions = platformActions,
    )

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initializes serverUrl from ServerUrlProvider`() = runTest {
        assertEquals("https://s.domaine.fr", viewModel.uiState.value.serverUrl)
        assertTrue(viewModel.uiState.value.isServerUrlEditable)
    }

    @Test
    fun `toggle password visibility flips flag`() = runTest {
        assertFalse(viewModel.uiState.value.isPasswordVisible)
        viewModel.onTogglePasswordVisibility()
        assertTrue(viewModel.uiState.value.isPasswordVisible)
    }

    @Test
    fun `submit with valid credentials emits LoginSucceeded`() = runTest {
        viewModel.onUsernameChanged("admin")
        viewModel.onPasswordChanged("secret")

        viewModel.events.test {
            viewModel.submit()
            assertEquals(AuthEvent.LoginSucceeded, awaitItem())
            assertFalse(viewModel.uiState.value.isLoading)
            assertNull(viewModel.uiState.value.error)
            assertEquals("admin", authRepo.lastLoginUsername)
            assertEquals("secret", viewModel.uiState.value.password)
        }
    }

    @Test
    fun `submit normalizes domain-only serverUrl with https prefix`() = runTest {
        viewModel.onServerUrlChanged("passerelle.example.com")
        viewModel.onUsernameChanged("admin")
        viewModel.onPasswordChanged("secret")

        viewModel.events.test {
            viewModel.submit()
            assertEquals(AuthEvent.LoginSucceeded, awaitItem())
            assertEquals("https://passerelle.example.com", viewModel.uiState.value.serverUrl)
            assertEquals("https://passerelle.example.com", authRepo.lastLoginServerUrl)
        }
    }

    @Test
    fun `submit surfaces INVALID_CREDENTIALS and RATE_LIMITED errors`() = runTest {
        authRepo.result = Resource.Error(AppError.InvalidCredentials)
        viewModel.onUsernameChanged("admin")
        viewModel.onPasswordChanged("wrong")

        viewModel.submit()
        assertEquals(ErrorMessageKey.INVALID_CREDENTIALS, viewModel.uiState.value.error?.key)

        authRepo.result = Resource.Error(AppError.RateLimited)
        viewModel.submit()
        assertEquals(ErrorMessageKey.RATE_LIMITED, viewModel.uiState.value.error?.key)
    }

    @Test
    fun `login returning TwoFactorRequired transitions to TWO_FACTOR_VERIFY without emitting LoginSucceeded`() = runTest {
        val methods = listOf(TwoFactorMethod.TOTP, TwoFactorMethod.WEBAUTHN, TwoFactorMethod.RECOVERY_CODE)
        authRepo.result = Resource.Success(
            LoginResult.TwoFactorRequired(
                challengeToken = "chg-token-123",
                availableMethods = methods,
            )
        )
        viewModel.onUsernameChanged("admin")
        viewModel.onPasswordChanged("secret")

        viewModel.events.test {
            viewModel.submit()
            expectNoEvents()
        }

        val state = viewModel.uiState.value
        assertEquals(AuthMode.TWO_FACTOR_VERIFY, state.mode)
        assertEquals("chg-token-123", state.twoFactorChallengeToken)
        assertEquals(methods, state.twoFactorAvailableMethods)
        assertFalse(state.useRecoveryCode)
        assertFalse(state.isLoading)
    }

    @Test
    fun `submitting 6-digit TOTP code calls verifyTwoFactorLogin and emits LoginSucceeded`() = runTest {
        authRepo.result = Resource.Success(
            LoginResult.TwoFactorRequired(
                challengeToken = "chg-totp",
                availableMethods = listOf(TwoFactorMethod.TOTP, TwoFactorMethod.RECOVERY_CODE),
            )
        )
        viewModel.onUsernameChanged("admin")
        viewModel.onPasswordChanged("secret")
        viewModel.submit()

        viewModel.onTwoFactorCodeChanged("123456")

        viewModel.events.test {
            viewModel.submit()
            assertEquals(AuthEvent.LoginSucceeded, awaitItem())
        }

        assertEquals("chg-totp", twoFactorRepo.lastVerifyChallengeToken)
        assertEquals(TwoFactorMethod.TOTP, twoFactorRepo.lastVerifyMethod)
        assertEquals("123456", twoFactorRepo.lastVerifyCode)
    }

    @Test
    fun `switching to recovery code mode and submitting calls verifyTwoFactorLogin with RECOVERY_CODE`() = runTest {
        authRepo.result = Resource.Success(
            LoginResult.TwoFactorRequired(
                challengeToken = "chg-rec",
                availableMethods = listOf(TwoFactorMethod.TOTP, TwoFactorMethod.RECOVERY_CODE),
            )
        )
        viewModel.onUsernameChanged("admin")
        viewModel.onPasswordChanged("secret")
        viewModel.submit()

        viewModel.onToggleRecoveryCodeMode()
        assertTrue(viewModel.uiState.value.useRecoveryCode)

        viewModel.onTwoFactorCodeChanged("ABCDE-FGHIJ")

        viewModel.events.test {
            viewModel.submit()
            assertEquals(AuthEvent.LoginSucceeded, awaitItem())
        }

        assertEquals("chg-rec", twoFactorRepo.lastVerifyChallengeToken)
        assertEquals(TwoFactorMethod.RECOVERY_CODE, twoFactorRepo.lastVerifyMethod)
        assertEquals("ABCDE-FGHIJ", twoFactorRepo.lastVerifyCode)
    }

    @Test
    fun `authenticateWithSecurityKey runs start, getAssertion, finish and handles cancellation`() = runTest {
        authRepo.result = Resource.Success(
            LoginResult.TwoFactorRequired(
                challengeToken = "chg-webauthn",
                availableMethods = listOf(TwoFactorMethod.WEBAUTHN, TwoFactorMethod.TOTP),
            )
        )
        viewModel.onUsernameChanged("admin")
        viewModel.onPasswordChanged("secret")
        viewModel.submit()

        // Cancellation case first
        securityKeyProvider.nextAssertionResult = Result.failure(
            SecurityKeyException(SecurityKeyErrorCode.CANCELLED, "User cancelled")
        )
        viewModel.events.test {
            viewModel.authenticateWithSecurityKey()
            expectNoEvents()
        }
        assertEquals(1, twoFactorRepo.startWebAuthnLoginCalls)
        assertEquals(1, securityKeyProvider.getAssertionCalls)
        assertEquals(0, twoFactorRepo.finishWebAuthnLoginCalls)
        assertEquals(ErrorMessageKey.SECURITY_KEY_CANCELLED, viewModel.uiState.value.error?.key)
        assertFalse(viewModel.uiState.value.isLoading)

        // Success case
        securityKeyProvider.nextAssertionResult = Result.success(
            WebAuthnAssertionResult(
                credentialId = "cred-ok",
                clientDataJson = "cdj-ok",
                authenticatorData = "auth-ok",
                signature = "sig-ok",
            )
        )
        viewModel.events.test {
            viewModel.authenticateWithSecurityKey()
            assertEquals(AuthEvent.LoginSucceeded, awaitItem())
        }
        assertEquals(2, twoFactorRepo.startWebAuthnLoginCalls)
        assertEquals(2, securityKeyProvider.getAssertionCalls)
        assertEquals(1, twoFactorRepo.finishWebAuthnLoginCalls)
        assertEquals("cred-ok", twoFactorRepo.lastFinishAssertionCredentialId)
    }

    @Test
    fun `login returning TwoFactorSetupRequired loads TOTP setup, confirms code, and completes session on finishOnboarding`() = runTest {
        authRepo.result = Resource.Success(
            LoginResult.TwoFactorSetupRequired(challengeToken = "chg-setup-1")
        )
        viewModel.onUsernameChanged("admin")
        viewModel.onPasswordChanged("secret")

        viewModel.events.test {
            viewModel.submit()
            expectNoEvents()
        }

        val setupState = viewModel.uiState.value
        assertEquals(AuthMode.TWO_FACTOR_SETUP_REQUIRED, setupState.mode)
        assertEquals("chg-setup-1", setupState.twoFactorChallengeToken)
        assertEquals(1, twoFactorRepo.onboardingSetupTotpCalls)
        assertEquals(twoFactorRepo.onboardingTotpSetupData, setupState.onboardingTotpSetup)

        viewModel.onTwoFactorCodeChanged("654321")
        viewModel.events.test {
            viewModel.submit()
            expectNoEvents()
        }

        val confirmedState = viewModel.uiState.value
        assertEquals("654321", twoFactorRepo.lastOnboardingConfirmCode)
        assertNotNull(confirmedState.onboardingResult)
        assertEquals(listOf("AAAA-BBBB", "CCCC-DDDD"), confirmedState.onboardingResult?.recoveryCodes)
        assertNull(twoFactorRepo.completedOnboardingSession)

        viewModel.events.test {
            viewModel.finishOnboarding()
            assertEquals(AuthEvent.LoginSucceeded, awaitItem())
        }

        assertEquals(confirmedState.onboardingResult?.session, twoFactorRepo.completedOnboardingSession)
    }

    @Test
    fun `onboarding security key registration and clipboard copy actions work and cancelTwoFactor resets state`() = runTest {
        authRepo.result = Resource.Success(
            LoginResult.TwoFactorSetupRequired(challengeToken = "chg-setup-key")
        )
        viewModel.onUsernameChanged("admin")
        viewModel.onPasswordChanged("secret")
        viewModel.submit()

        viewModel.copyOnboardingSecret()
        assertEquals("JBSWY3DPEHPK3PXP", platformActions.lastCopiedText)

        viewModel.onOnboardingTabChanged(true)
        assertTrue(viewModel.uiState.value.onboardingUseSecurityKey)

        // Blank key name shows REQUIRED_FIELDS without calling WebAuthn
        viewModel.submit()
        assertEquals(ErrorMessageKey.REQUIRED_FIELDS, viewModel.uiState.value.error?.key)
        assertNull(viewModel.uiState.value.onboardingResult)

        viewModel.onOnboardingKeyNameChanged("YubiKey 5")
        viewModel.submit()

        val result = viewModel.uiState.value.onboardingResult
        assertNotNull(result)
        assertEquals(listOf("AAAA-BBBB", "CCCC-DDDD"), result.recoveryCodes)

        viewModel.copyOnboardingRecoveryCodes()
        assertEquals("AAAA-BBBB\nCCCC-DDDD", platformActions.lastCopiedText)

        viewModel.cancelTwoFactor()
        val reset = viewModel.uiState.value
        assertEquals(AuthMode.LOGIN, reset.mode)
        assertNull(reset.twoFactorChallengeToken)
        assertNull(reset.onboardingTotpSetup)
        assertNull(reset.onboardingResult)
        assertEquals("", reset.twoFactorCodeInput)
        assertEquals("", reset.onboardingKeyName)
    }

    @Test
    fun `TwoFactorRequired defaults to recovery mode when TOTP absent and security keys unsupported`() = runTest {
        securityKeyProvider.isSupported = false
        val unsupportedVm = createViewModel()
        assertFalse(unsupportedVm.uiState.value.isSecurityKeySupported)

        authRepo.result = Resource.Success(
            LoginResult.TwoFactorRequired(
                challengeToken = "chg-key-only",
                availableMethods = listOf(TwoFactorMethod.WEBAUTHN, TwoFactorMethod.RECOVERY_CODE),
            )
        )
        unsupportedVm.onUsernameChanged("admin")
        unsupportedVm.onPasswordChanged("secret")
        unsupportedVm.submit()

        assertEquals(AuthMode.TWO_FACTOR_VERIFY, unsupportedVm.uiState.value.mode)
        assertTrue(unsupportedVm.uiState.value.useRecoveryCode)
    }
}
