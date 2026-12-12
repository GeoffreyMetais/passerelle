package fr.passerelle.client.core.data

import fr.passerelle.client.core.data.remote.createPasserelleHttpClient
import fr.passerelle.client.core.data.repository.AuthRepositoryImpl
import fr.passerelle.client.core.data.repository.TwoFactorRepositoryImpl
import fr.passerelle.client.core.data.repository.UserManagementRepositoryImpl
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.LoginResult
import fr.passerelle.client.core.domain.model.TwoFactorMethod
import fr.passerelle.client.core.platform.ServerUrlProvider
import fr.passerelle.client.core.platform.SessionStore
import fr.passerelle.client.core.platform.StoredSession
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class TestSessionStore(initial: StoredSession? = null) : SessionStore {
    private val _session = MutableStateFlow(initial)
    override val session: StateFlow<StoredSession?> = _session.asStateFlow()
    override fun current(): StoredSession? = _session.value
    override fun save(session: StoredSession) { _session.value = session }
    override fun clear() { _session.value = null }
}

private class TestServerUrlProvider(private var url: String = "https://s.domaine.fr") : ServerUrlProvider {
    override val isServerUrlConfigurable: Boolean = true
    override suspend fun getServerUrl(): String = url
    override suspend fun setServerUrl(url: String) { this.url = url }
}

class TwoFactorRepositoryTest {

    @Test
    fun `login parses twoFactorRequired and twoFactorSetupRequired without storing session`() = runTest {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith("/api/v1/auth/login") -> respond(
                    content = """
                        {
                          "status": "twoFactorRequired",
                          "challengeToken": "chal_123",
                          "availableMethods": ["totp", "webauthn", "recoveryCode"]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = TestSessionStore()
        val urlProvider = TestServerUrlProvider()
        val client = createPasserelleHttpClient(engine, urlProvider, sessionStore)
        val authRepo = AuthRepositoryImpl(client, urlProvider, sessionStore)

        val result = authRepo.login("https://s.domaine.fr", "alice", "secret123", "PWA Web")
        val success = assertIs<Resource.Success<LoginResult>>(result)
        val required = assertIs<LoginResult.TwoFactorRequired>(success.data)
        assertEquals("chal_123", required.challengeToken)
        assertEquals(
            listOf(TwoFactorMethod.TOTP, TwoFactorMethod.WEBAUTHN, TwoFactorMethod.RECOVERY_CODE),
            required.availableMethods,
        )
        assertNull(sessionStore.current())
    }

    @Test
    fun `verifyLoginCode stores session while onboarding waits for completeOnboardingSession`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/2fa/verify" -> respond(
                    content = """
                        {
                          "accessToken": "acc_verified",
                          "refreshToken": "rt_verified",
                          "expiresInSeconds": 900,
                          "publicBaseUrl": "https://s.domaine.fr"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/auth/2fa/onboarding/totp/confirm" -> respond(
                    content = """
                        {
                          "auth": {
                            "accessToken": "acc_onboard",
                            "refreshToken": "rt_onboard",
                            "expiresInSeconds": 900,
                            "publicBaseUrl": "https://s.domaine.fr"
                          },
                          "recoveryCodes": ["AAAAA-BBBBB", "CCCCC-DDDDD"]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = TestSessionStore()
        val urlProvider = TestServerUrlProvider()
        val client = createPasserelleHttpClient(engine, urlProvider, sessionStore)
        val repo = TwoFactorRepositoryImpl(client, urlProvider, sessionStore)

        val onboarding = repo.onboardingConfirmTotp("https://s.domaine.fr", "setup_tok", "123456")
        val onboardingData = assertIs<Resource.Success<*>>(onboarding).data as fr.passerelle.client.core.domain.model.OnboardingTwoFactorResult
        assertEquals(2, onboardingData.recoveryCodes.size)
        // Session must NOT be persisted yet so recovery codes screen remains visible
        assertNull(sessionStore.current())

        repo.completeOnboardingSession(onboardingData.session)
        assertEquals("acc_onboard", sessionStore.current()?.accessToken)

        val verified = repo.verifyLoginCode("https://s.domaine.fr", "verify_tok", TwoFactorMethod.TOTP, "654321")
        assertIs<Resource.Success<*>>(verified)
        assertEquals("acc_verified", sessionStore.current()?.accessToken)
    }

    @Test
    fun `401 on 2FA credential check endpoints does not wipe active session`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/2fa/totp/confirm" -> respond(
                    content = """{"code":"INVALID_TWO_FACTOR_CODE","message":"Invalid code"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/auth/2fa/totp/disable" -> respond(
                    content = """{"code":"INVALID_PASSWORD","message":"Invalid password"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = TestSessionStore(
            StoredSession("valid_access", "valid_refresh", "https://s.domaine.fr"),
        )
        val urlProvider = TestServerUrlProvider()
        val client = createPasserelleHttpClient(engine, urlProvider, sessionStore)
        val repo = TwoFactorRepositoryImpl(client, urlProvider, sessionStore)

        val confirmRes = repo.confirmTotp("000000")
        assertEquals(AppError.InvalidTwoFactorCode, assertIs<Resource.Error>(confirmRes).error)
        assertNotNull(sessionStore.current())

        val disableRes = repo.disableTotp("wrong-password")
        assertEquals(AppError.InvalidPassword, assertIs<Resource.Error>(disableRes).error)
        assertNotNull(sessionStore.current())
    }

    @Test
    fun `resetUserTwoFactor updates users SSOT flow and policy updates securityPolicy flow`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/users" -> respond(
                    content = """
                        {
                          "users": [
                            {
                              "id": "u1",
                              "username": "bob",
                              "role": "user",
                              "isActive": true,
                              "twoFactorEnabled": true,
                              "requireTwoFactor": true,
                              "rootPermissions": [],
                              "createdAt": "2026-11-27T09:30:00Z"
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/users/u1/reset-2fa" -> respond("", HttpStatusCode.NoContent)
                "/api/v1/security/policy" -> respond(
                    content = """{"requireTwoFactorGlobal": true}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/auth/2fa/status" -> respond(
                    content = """
                        {
                          "twoFactorEnabled": true,
                          "totpEnabled": true,
                          "recoveryCodesRemaining": 8,
                          "requireTwoFactor": false,
                          "globalRequireTwoFactor": true,
                          "securityKeys": []
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = TestSessionStore(
            StoredSession("valid_access", "valid_refresh", "https://s.domaine.fr"),
        )
        val urlProvider = TestServerUrlProvider()
        val client = createPasserelleHttpClient(engine, urlProvider, sessionStore)
        val usersRepo = UserManagementRepositoryImpl(client, urlProvider)
        val twoFactorRepo = TwoFactorRepositoryImpl(client, urlProvider, sessionStore)

        assertIs<Resource.Success<*>>(usersRepo.getUsers())
        assertTrue(usersRepo.observeUsers().value.first().twoFactorEnabled)
        assertTrue(usersRepo.observeUsers().value.first().requireTwoFactor)

        assertIs<Resource.Success<*>>(usersRepo.resetUserTwoFactor("u1"))
        assertFalse(usersRepo.observeUsers().value.first().twoFactorEnabled)

        assertIs<Resource.Success<*>>(twoFactorRepo.updateSecurityPolicy(true))
        assertEquals(true, twoFactorRepo.observeSecurityPolicy().value?.requireTwoFactorGlobal)
        assertEquals(true, twoFactorRepo.observeTwoFactorStatus().value?.globalRequireTwoFactor)
    }
}
