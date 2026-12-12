package fr.passerelle.client.core.data.repository

import fr.passerelle.client.core.data.mapper.toDomain
import fr.passerelle.client.core.data.remote.clearCachedBearerTokens
import fr.passerelle.client.core.data.remote.dto.AuthSessionDto
import fr.passerelle.client.core.data.remote.dto.ChallengeTokenRequestDto
import fr.passerelle.client.core.data.remote.dto.ConfirmTotpRequestDto
import fr.passerelle.client.core.data.remote.dto.OnboardingCompleteDto
import fr.passerelle.client.core.data.remote.dto.OnboardingTotpConfirmRequestDto
import fr.passerelle.client.core.data.remote.dto.OnboardingWebAuthnFinishRequestDto
import fr.passerelle.client.core.data.remote.dto.PasswordConfirmRequestDto
import fr.passerelle.client.core.data.remote.dto.RecoveryCodesResponseDto
import fr.passerelle.client.core.data.remote.dto.RegisterSecurityKeyResultDto
import fr.passerelle.client.core.data.remote.dto.SecurityPolicyDto
import fr.passerelle.client.core.data.remote.dto.TotpSetupDto
import fr.passerelle.client.core.data.remote.dto.TwoFactorStatusDto
import fr.passerelle.client.core.data.remote.dto.VerifyTwoFactorRequestDto
import fr.passerelle.client.core.data.remote.dto.WebAuthnAuthenticateFinishRequestDto
import fr.passerelle.client.core.data.remote.dto.WebAuthnAuthenticateStartDto
import fr.passerelle.client.core.data.remote.dto.WebAuthnRegisterFinishRequestDto
import fr.passerelle.client.core.data.remote.dto.WebAuthnRegisterStartDto
import fr.passerelle.client.core.data.remote.safeApiCall
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.OnboardingTwoFactorResult
import fr.passerelle.client.core.domain.model.RegisterSecurityKeyResult
import fr.passerelle.client.core.domain.model.SecurityPolicy
import fr.passerelle.client.core.domain.model.TotpSetupData
import fr.passerelle.client.core.domain.model.TwoFactorMethod
import fr.passerelle.client.core.domain.model.TwoFactorStatus
import fr.passerelle.client.core.domain.model.WebAuthnAssertionChallenge
import fr.passerelle.client.core.domain.model.WebAuthnCreationChallenge
import fr.passerelle.client.core.domain.repository.TwoFactorRepository
import fr.passerelle.client.core.platform.ServerUrlProvider
import fr.passerelle.client.core.platform.SessionStore
import fr.passerelle.client.core.platform.StoredSession
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class TwoFactorRepositoryImpl(
    private val httpClient: HttpClient,
    private val serverUrlProvider: ServerUrlProvider,
    private val sessionStore: SessionStore,
) : TwoFactorRepository {

    private val _twoFactorStatus = MutableStateFlow<TwoFactorStatus?>(null)
    private val _securityPolicy = MutableStateFlow<SecurityPolicy?>(null)

    override fun observeTwoFactorStatus(): StateFlow<TwoFactorStatus?> =
        _twoFactorStatus.asStateFlow()

    override fun observeSecurityPolicy(): StateFlow<SecurityPolicy?> =
        _securityPolicy.asStateFlow()

    override suspend fun verifyLoginCode(
        serverUrl: String,
        challengeToken: String,
        method: TwoFactorMethod,
        code: String,
    ): Resource<AuthSession> {
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        serverUrlProvider.setServerUrl(normalizedUrl)
        return safeApiCall {
            httpClient.post("$normalizedUrl/api/v1/auth/2fa/verify") {
                contentType(ContentType.Application.Json)
                setBody(
                    VerifyTwoFactorRequestDto(
                        challengeToken = challengeToken,
                        method = method.apiValue,
                        code = code,
                    ),
                )
            }.body<AuthSessionDto>().toDomain()
        }.onSuccess { session ->
            persistSession(session)
        }
    }

    override suspend fun startLoginWebAuthn(
        serverUrl: String,
        challengeToken: String,
    ): Resource<WebAuthnAssertionChallenge> {
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        return safeApiCall {
            httpClient.post("$normalizedUrl/api/v1/auth/2fa/webauthn/authenticate/start") {
                contentType(ContentType.Application.Json)
                setBody(ChallengeTokenRequestDto(challengeToken = challengeToken))
            }.body<WebAuthnAuthenticateStartDto>().toDomain()
        }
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
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        serverUrlProvider.setServerUrl(normalizedUrl)
        return safeApiCall {
            httpClient.post("$normalizedUrl/api/v1/auth/2fa/webauthn/authenticate/finish") {
                contentType(ContentType.Application.Json)
                setBody(
                    WebAuthnAuthenticateFinishRequestDto(
                        challengeToken = challengeToken,
                        challengeId = challengeId,
                        credentialId = credentialId,
                        clientDataJson = clientDataJson,
                        authenticatorData = authenticatorData,
                        signature = signature,
                    ),
                )
            }.body<AuthSessionDto>().toDomain()
        }.onSuccess { session ->
            persistSession(session)
        }
    }

    override suspend fun onboardingSetupTotp(
        serverUrl: String,
        challengeToken: String,
    ): Resource<TotpSetupData> {
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        return safeApiCall {
            httpClient.post("$normalizedUrl/api/v1/auth/2fa/onboarding/totp/setup") {
                contentType(ContentType.Application.Json)
                setBody(ChallengeTokenRequestDto(challengeToken = challengeToken))
            }.body<TotpSetupDto>().toDomain()
        }
    }

    override suspend fun onboardingConfirmTotp(
        serverUrl: String,
        challengeToken: String,
        code: String,
    ): Resource<OnboardingTwoFactorResult> {
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        serverUrlProvider.setServerUrl(normalizedUrl)
        return safeApiCall {
            httpClient.post("$normalizedUrl/api/v1/auth/2fa/onboarding/totp/confirm") {
                contentType(ContentType.Application.Json)
                setBody(
                    OnboardingTotpConfirmRequestDto(
                        challengeToken = challengeToken,
                        code = code,
                    ),
                )
            }.body<OnboardingCompleteDto>().toDomain()
        }
    }

    override suspend fun onboardingStartWebAuthn(
        serverUrl: String,
        challengeToken: String,
    ): Resource<WebAuthnCreationChallenge> {
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        return safeApiCall {
            httpClient.post("$normalizedUrl/api/v1/auth/2fa/onboarding/webauthn/register/start") {
                contentType(ContentType.Application.Json)
                setBody(ChallengeTokenRequestDto(challengeToken = challengeToken))
            }.body<WebAuthnRegisterStartDto>().toDomain()
        }
    }

    override suspend fun onboardingFinishWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: List<String>,
    ): Resource<OnboardingTwoFactorResult> {
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        serverUrlProvider.setServerUrl(normalizedUrl)
        return safeApiCall {
            httpClient.post("$normalizedUrl/api/v1/auth/2fa/onboarding/webauthn/register/finish") {
                contentType(ContentType.Application.Json)
                setBody(
                    OnboardingWebAuthnFinishRequestDto(
                        challengeToken = challengeToken,
                        challengeId = challengeId,
                        name = name,
                        credentialId = credentialId,
                        clientDataJson = clientDataJson,
                        attestationObject = attestationObject,
                        transports = transports,
                    ),
                )
            }.body<OnboardingCompleteDto>().toDomain()
        }
    }

    override suspend fun completeOnboardingSession(session: AuthSession) {
        persistSession(session)
    }

    override suspend fun getTwoFactorStatus(): Resource<TwoFactorStatus> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/auth/2fa/status")
                .body<TwoFactorStatusDto>()
                .toDomain()
        }.onSuccess { status ->
            _twoFactorStatus.value = status
        }
    }

    override suspend fun setupTotp(): Resource<TotpSetupData> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/auth/2fa/totp/setup")
                .body<TotpSetupDto>()
                .toDomain()
        }
    }

    override suspend fun confirmTotp(code: String): Resource<List<String>> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/auth/2fa/totp/confirm") {
                contentType(ContentType.Application.Json)
                setBody(ConfirmTotpRequestDto(code = code))
            }.body<RecoveryCodesResponseDto>().recoveryCodes
        }.onSuccess {
            getTwoFactorStatus()
        }
    }

    override suspend fun disableTotp(currentPassword: String): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/auth/2fa/totp/disable") {
                contentType(ContentType.Application.Json)
                setBody(PasswordConfirmRequestDto(currentPassword = currentPassword))
            }
            Unit
        }.onSuccess {
            getTwoFactorStatus()
        }
    }

    override suspend fun regenerateRecoveryCodes(currentPassword: String): Resource<List<String>> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/auth/2fa/recovery-codes/regenerate") {
                contentType(ContentType.Application.Json)
                setBody(PasswordConfirmRequestDto(currentPassword = currentPassword))
            }.body<RecoveryCodesResponseDto>().recoveryCodes
        }.onSuccess {
            getTwoFactorStatus()
        }
    }

    override suspend fun startWebAuthnRegistration(): Resource<WebAuthnCreationChallenge> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/auth/2fa/webauthn/register/start")
                .body<WebAuthnRegisterStartDto>()
                .toDomain()
        }
    }

    override suspend fun finishWebAuthnRegistration(
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: List<String>,
    ): Resource<RegisterSecurityKeyResult> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/auth/2fa/webauthn/register/finish") {
                contentType(ContentType.Application.Json)
                setBody(
                    WebAuthnRegisterFinishRequestDto(
                        challengeId = challengeId,
                        name = name,
                        credentialId = credentialId,
                        clientDataJson = clientDataJson,
                        attestationObject = attestationObject,
                        transports = transports,
                    ),
                )
            }.body<RegisterSecurityKeyResultDto>().toDomain()
        }.onSuccess {
            getTwoFactorStatus()
        }
    }

    override suspend fun deleteSecurityKey(id: String): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.delete("$baseUrl/api/v1/auth/2fa/webauthn/$id")
            Unit
        }.onSuccess {
            getTwoFactorStatus()
        }
    }

    override suspend fun getSecurityPolicy(): Resource<SecurityPolicy> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/security/policy")
                .body<SecurityPolicyDto>()
                .toDomain()
        }.onSuccess { policy ->
            _securityPolicy.value = policy
        }
    }

    override suspend fun updateSecurityPolicy(requireTwoFactorGlobal: Boolean): Resource<SecurityPolicy> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.patch("$baseUrl/api/v1/security/policy") {
                contentType(ContentType.Application.Json)
                setBody(SecurityPolicyDto(requireTwoFactorGlobal = requireTwoFactorGlobal))
            }.body<SecurityPolicyDto>().toDomain()
        }.onSuccess { policy ->
            _securityPolicy.value = policy
            getTwoFactorStatus()
        }
    }

    private fun persistSession(session: AuthSession) {
        sessionStore.save(
            StoredSession(
                accessToken = session.accessToken,
                refreshToken = session.refreshToken,
                publicBaseUrl = session.publicBaseUrl,
            ),
        )
        httpClient.clearCachedBearerTokens()
    }
}
