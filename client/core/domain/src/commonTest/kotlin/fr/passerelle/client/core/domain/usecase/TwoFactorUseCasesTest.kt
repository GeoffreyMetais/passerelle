package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.fake.FakeAuthRepository
import fr.passerelle.client.core.domain.fake.FakeTwoFactorRepository
import fr.passerelle.client.core.domain.fake.FakeUserManagementRepository
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.LoginResult
import fr.passerelle.client.core.domain.model.SecurityKeyInfo
import fr.passerelle.client.core.domain.model.SecurityPolicy
import fr.passerelle.client.core.domain.model.TwoFactorMethod
import fr.passerelle.client.core.domain.model.TwoFactorStatus
import fr.passerelle.client.core.domain.model.UserRole
import kotlinx.coroutines.test.runTest
import kotlin.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TwoFactorUseCasesTest {

    private val authRepository = FakeAuthRepository()
    private val userManagementRepository = FakeUserManagementRepository()
    private val twoFactorRepository = FakeTwoFactorRepository()

    @Test
    fun `verify two factor login validates totp code and normalizes whitespace and server url`() = runTest {
        val useCase = VerifyTwoFactorLoginUseCase(twoFactorRepository)

        val invalidLength = useCase("https://s.domaine.fr", "chg-1", TwoFactorMethod.TOTP, "12345")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(invalidLength).error)

        val nonAscii = useCase("https://s.domaine.fr", "chg-1", TwoFactorMethod.TOTP, "12345\u0666")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(nonAscii).error)

        val invalidUrl = useCase("ftp://s.domaine.fr", "chg-1", TwoFactorMethod.TOTP, "123456")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(invalidUrl).error)

        val blankChallenge = useCase("https://s.domaine.fr", "  ", TwoFactorMethod.TOTP, "123456")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(blankChallenge).error)
        assertNull(twoFactorRepository.lastVerifyLoginCall)

        val ok = useCase(" s.domaine.fr/ ", " chg-1 ", TwoFactorMethod.TOTP, " 123 456 ")
        assertIs<Resource.Success<AuthSession>>(ok)
        assertEquals("https://s.domaine.fr", twoFactorRepository.lastVerifyLoginCall?.serverUrl)
        assertEquals("chg-1", twoFactorRepository.lastVerifyLoginCall?.challengeToken)
        assertEquals(TwoFactorMethod.TOTP, twoFactorRepository.lastVerifyLoginCall?.method)
        assertEquals("123456", twoFactorRepository.lastVerifyLoginCall?.code)
    }

    @Test
    fun `verify two factor login validates recovery code and rejects webauthn method`() = runTest {
        val useCase = VerifyTwoFactorLoginUseCase(twoFactorRepository)

        val webauthnRejected = useCase("https://s.domaine.fr", "chg-1", TwoFactorMethod.WEBAUTHN, "123456")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(webauthnRejected).error)

        val blankRecovery = useCase("https://s.domaine.fr", "chg-1", TwoFactorMethod.RECOVERY_CODE, "   ")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(blankRecovery).error)
        assertNull(twoFactorRepository.lastVerifyLoginCall)

        val ok = useCase("https://s.domaine.fr", "chg-1", TwoFactorMethod.RECOVERY_CODE, "  ABCD-EFGH  ")
        assertIs<Resource.Success<AuthSession>>(ok)
        assertEquals(TwoFactorMethod.RECOVERY_CODE, twoFactorRepository.lastVerifyLoginCall?.method)
        assertEquals("ABCD-EFGH", twoFactorRepository.lastVerifyLoginCall?.code)
    }

    @Test
    fun `confirm totp and onboarding confirm totp validate 6 digit code`() = runTest {
        val confirmTotp = ConfirmTotpUseCase(twoFactorRepository)
        val onboardingConfirmTotp = OnboardingConfirmTotpUseCase(twoFactorRepository)

        val badConfirm = confirmTotp("12ab56")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(badConfirm).error)
        assertNull(twoFactorRepository.lastConfirmTotpCode)

        val okConfirm = confirmTotp(" 654 321 ")
        assertIs<Resource.Success<List<String>>>(okConfirm)
        assertEquals("654321", twoFactorRepository.lastConfirmTotpCode)

        val badOnboarding = onboardingConfirmTotp("https://s.domaine.fr", "chg-1", "123")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(badOnboarding).error)
        assertNull(twoFactorRepository.lastOnboardingConfirmTotpCall)

        val okOnboarding = onboardingConfirmTotp("s.domaine.fr/", " chg-1 ", " 000 111 ")
        assertIs<Resource.Success<*>>(okOnboarding)
        assertEquals("https://s.domaine.fr", twoFactorRepository.lastOnboardingConfirmTotpCall?.serverUrl)
        assertEquals("chg-1", twoFactorRepository.lastOnboardingConfirmTotpCall?.challengeToken)
        assertEquals("000111", twoFactorRepository.lastOnboardingConfirmTotpCall?.code)
    }

    @Test
    fun `security key registration and onboarding finish validate key name`() = runTest {
        val finishReg = FinishWebAuthnRegistrationUseCase(twoFactorRepository)
        val onboardingFinish = OnboardingFinishWebAuthnUseCase(twoFactorRepository)

        val blankName = finishReg("cid", "   ", "cred", "cdj", "att", listOf("usb"))
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(blankName).error)

        val tooLongName = finishReg("cid", "a".repeat(65), "cred", "cdj", "att", emptyList())
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(tooLongName).error)
        assertNull(twoFactorRepository.lastFinishRegistrationName)

        assertEquals("k".repeat(64), normalizeSecurityKeyName("k".repeat(64)))
        assertNull(normalizeSecurityKeyName("k".repeat(65)))

        val okReg = finishReg("cid", "  YubiKey 5  ", "cred", "cdj", "att", listOf("nfc"))
        assertIs<Resource.Success<*>>(okReg)
        assertEquals("YubiKey 5", twoFactorRepository.lastFinishRegistrationName)

        val badOnboardingName = onboardingFinish(
            "https://s.domaine.fr",
            "chg-1",
            "cid",
            " ".repeat(5),
            "cred",
            "cdj",
            "att",
            emptyList(),
        )
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(badOnboardingName).error)
        assertNull(twoFactorRepository.lastOnboardingFinishWebAuthnName)

        val okOnboarding = onboardingFinish(
            "s.domaine.fr",
            " chg-1 ",
            "cid",
            "  Passkey  ",
            "cred",
            "cdj",
            "att",
            listOf("internal"),
        )
        assertIs<Resource.Success<*>>(okOnboarding)
        assertEquals("Passkey", twoFactorRepository.lastOnboardingFinishWebAuthnName)
    }

    @Test
    fun `disable totp and regenerate recovery codes validate current password`() = runTest {
        val disableTotp = DisableTotpUseCase(twoFactorRepository)
        val regenerate = RegenerateRecoveryCodesUseCase(twoFactorRepository)

        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(disableTotp("")).error)
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(regenerate("")).error)
        assertNull(twoFactorRepository.lastDisableTotpPassword)
        assertNull(twoFactorRepository.lastRegenerateCodesPassword)

        assertIs<Resource.Success<Unit>>(disableTotp("Secret123!"))
        assertEquals("Secret123!", twoFactorRepository.lastDisableTotpPassword)

        assertIs<Resource.Success<List<String>>>(regenerate("Secret123!"))
        assertEquals("Secret123!", twoFactorRepository.lastRegenerateCodesPassword)
    }

    @Test
    fun `login use case supports all LoginResult variants`() = runTest {
        val loginUseCase = LoginUseCase(authRepository)

        authRepository.nextLoginResult = Resource.Success(
            LoginResult.TwoFactorRequired(
                challengeToken = "chg-totp",
                availableMethods = listOf(TwoFactorMethod.TOTP, TwoFactorMethod.RECOVERY_CODE),
            )
        )
        val challengeRes = assertIs<Resource.Success<LoginResult>>(
            loginUseCase("https://s.domaine.fr", "admin", "secret", "Android")
        )
        val required = assertIs<LoginResult.TwoFactorRequired>(challengeRes.data)
        assertEquals("chg-totp", required.challengeToken)
        assertEquals(listOf(TwoFactorMethod.TOTP, TwoFactorMethod.RECOVERY_CODE), required.availableMethods)
        assertFalse(authRepository.observeIsAuthenticated().value)

        authRepository.nextLoginResult = Resource.Success(
            LoginResult.TwoFactorSetupRequired(challengeToken = "chg-setup")
        )
        val setupRes = assertIs<Resource.Success<LoginResult>>(
            loginUseCase("https://s.domaine.fr", "admin", "secret", "Android")
        )
        assertEquals("chg-setup", assertIs<LoginResult.TwoFactorSetupRequired>(setupRes.data).challengeToken)
        assertFalse(authRepository.observeIsAuthenticated().value)

        authRepository.nextLoginResult = Resource.Success(
            LoginResult.Authenticated(
                AuthSession("a", "r", 900L, "https://s.domaine.fr")
            )
        )
        val authRes = assertIs<Resource.Success<LoginResult>>(
            loginUseCase("https://s.domaine.fr", "admin", "secret", "Android")
        )
        assertIs<LoginResult.Authenticated>(authRes.data)
        assertTrue(authRepository.observeIsAuthenticated().value)
    }

    @Test
    fun `admin user management supports requireTwoFactor and resetUserTwoFactor`() = runTest {
        val createUser = CreateUserUseCase(userManagementRepository)
        val updateUser = UpdateUserUseCase(userManagementRepository)
        val resetTwoFactor = ResetUserTwoFactorUseCase(userManagementRepository)

        val created = assertIs<Resource.Success<*>>(
            createUser(
                username = "alice",
                password = "AlicePassword123!",
                role = UserRole.USER,
                rootPermissions = emptyList(),
                requireTwoFactor = true,
            )
        )
        assertTrue(userManagementRepository.lastCreateRequireTwoFactor == true)
        val createdAccount = userManagementRepository.observeUsers().value.first()
        assertTrue(createdAccount.requireTwoFactor)

        assertIs<Resource.Success<*>>(
            updateUser(id = createdAccount.id, requireTwoFactor = false)
        )
        assertFalse(userManagementRepository.observeUsers().value.first().requireTwoFactor)

        val blankReset = resetTwoFactor("  ")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(blankReset).error)

        assertIs<Resource.Success<Unit>>(resetTwoFactor(createdAccount.id))
        assertEquals(createdAccount.id, userManagementRepository.lastResetTwoFactorUserId)
    }

    @Test
    fun `security policy, status observation, and webauthn onboarding delegation`() = runTest {
        val observeStatus = ObserveTwoFactorStatusUseCase(twoFactorRepository)
        val getStatus = GetTwoFactorStatusUseCase(twoFactorRepository)
        val observePolicy = ObserveSecurityPolicyUseCase(twoFactorRepository)
        val getPolicy = GetSecurityPolicyUseCase(twoFactorRepository)
        val updatePolicy = UpdateSecurityPolicyUseCase(twoFactorRepository)
        val startWebAuthnLogin = StartWebAuthnLoginUseCase(twoFactorRepository)
        val finishWebAuthnLogin = FinishWebAuthnLoginUseCase(twoFactorRepository)
        val onboardingSetupTotp = OnboardingSetupTotpUseCase(twoFactorRepository)
        val onboardingStartWebAuthn = OnboardingStartWebAuthnUseCase(twoFactorRepository)
        val completeOnboarding = CompleteOnboardingSessionUseCase(twoFactorRepository)
        val setupTotp = SetupTotpUseCase(twoFactorRepository)
        val startReg = StartWebAuthnRegistrationUseCase(twoFactorRepository)
        val deleteKey = DeleteSecurityKeyUseCase(twoFactorRepository)

        assertNull(observeStatus().value)
        val statusRes = assertIs<Resource.Success<TwoFactorStatus>>(getStatus())
        assertTrue(statusRes.data.isEnforced)
        assertEquals(statusRes.data, observeStatus().value)

        assertNull(observePolicy().value)
        assertEquals(SecurityPolicy(requireTwoFactorGlobal = false), assertIs<Resource.Success<SecurityPolicy>>(getPolicy()).data)
        val updatedPolicy = assertIs<Resource.Success<SecurityPolicy>>(updatePolicy(true)).data
        assertTrue(updatedPolicy.requireTwoFactorGlobal)
        assertTrue(observePolicy().value?.requireTwoFactorGlobal == true)

        assertIs<Resource.Success<*>>(startWebAuthnLogin("s.domaine.fr", "chg-1"))
        assertIs<Resource.Success<*>>(finishWebAuthnLogin("s.domaine.fr", "chg-1", "cid", "cred", "cdj", "auth", "sig"))
        assertIs<Resource.Success<*>>(onboardingSetupTotp("s.domaine.fr", "chg-1"))
        assertIs<Resource.Success<*>>(onboardingStartWebAuthn("s.domaine.fr", "chg-1"))
        val session = AuthSession("acc", "ref", 900L, "https://s.domaine.fr")
        completeOnboarding(session)
        assertEquals(session, twoFactorRepository.lastCompletedOnboardingSession)

        assertIs<Resource.Success<*>>(setupTotp())
        assertIs<Resource.Success<*>>(startReg())
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(deleteKey("  ")).error)
        assertIs<Resource.Success<Unit>>(deleteKey("key-1"))
        assertEquals("key-1", twoFactorRepository.lastDeletedKeyId)

        assertEquals(TwoFactorMethod.TOTP, TwoFactorMethod.fromApiValue("totp"))
        assertEquals(TwoFactorMethod.RECOVERY_CODE, TwoFactorMethod.fromApiValue("recoveryCode"))
        assertNull(TwoFactorMethod.fromApiValue("unknown"))

        val enforcedByUser = TwoFactorStatus(
            twoFactorEnabled = false,
            totpEnabled = false,
            recoveryCodesRemaining = 0,
            requireTwoFactor = true,
            globalRequireTwoFactor = false,
            securityKeys = listOf(SecurityKeyInfo("k1", "Key", Instant.parse("2026-12-01T00:00:00Z"))),
        )
        assertTrue(enforcedByUser.isEnforced)
    }
}
