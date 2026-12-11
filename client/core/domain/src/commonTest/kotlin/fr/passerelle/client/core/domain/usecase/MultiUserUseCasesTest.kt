package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.fake.FakeAuthRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class MultiUserUseCasesTest {

    private val authRepository = FakeAuthRepository()
    private val setupUseCase = SetupFirstAdminUseCase(authRepository)
    private val acceptInviteUseCase = AcceptInviteUseCase(authRepository)
    private val changePasswordUseCase = ChangePasswordUseCase(authRepository)

    @Test
    fun `setup rejects short password and invalid username`() = runTest {
        val shortPass = setupUseCase("https://s.domaine.fr", "admin", "1234567", "Web")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(shortPass).error)

        val shortUser = setupUseCase("https://s.domaine.fr", "ab", "12345678", "Web")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(shortUser).error)

        val ok = setupUseCase("https://s.domaine.fr/", " admin ", "Password123!", "Web")
        assertIs<Resource.Success<*>>(ok)
    }

    @Test
    fun `accept invite extracts token from full url or raw token`() = runTest {
        assertEquals(
            "inv_abc123",
            AcceptInviteUseCase.extractInviteToken("https://partage.exemple.fr/passerelle/?invite=inv_abc123&foo=bar"),
        )
        assertEquals(
            "inv_raw999",
            AcceptInviteUseCase.extractInviteToken("  inv_raw999  "),
        )

        val ok = acceptInviteUseCase(
            serverUrl = "https://s.domaine.fr",
            rawTokenOrUrl = "https://partage.exemple.fr/?invite=inv_abc123",
            username = "alice",
            password = "AlicePassword123!",
            deviceName = "Android",
        )
        assertIs<Resource.Success<*>>(ok)
    }

    @Test
    fun `change password validates minimum length`() = runTest {
        val shortNew = changePasswordUseCase("old-pass", "short")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(shortNew).error)

        val ok = changePasswordUseCase("old-pass", "NewSecurePass123!")
        assertIs<Resource.Success<*>>(ok)
    }

    @Test
    fun `revoke other sessions delegates to repository`() = runTest {
        val revokeOtherSessionsUseCase = RevokeOtherSessionsUseCase(authRepository)
        val ok = revokeOtherSessionsUseCase()
        assertIs<Resource.Success<*>>(ok)
    }
}
