package fr.passerelle.client.core.platform

import fr.passerelle.client.core.domain.error.SecurityKeyErrorCode
import fr.passerelle.client.core.domain.error.SecurityKeyException
import fr.passerelle.client.core.domain.model.WebAuthnAssertionChallenge
import fr.passerelle.client.core.domain.model.WebAuthnCreationChallenge
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class WebAuthnRelyingParty(
    val name: String,
    val id: String,
)

@Serializable
data class WebAuthnUserEntity(
    val id: String,
    val name: String,
    val displayName: String,
)

@Serializable
data class WebAuthnPubKeyCredParam(
    val type: String = "public-key",
    val alg: Int,
)

@Serializable
data class WebAuthnCredentialDescriptor(
    val type: String = "public-key",
    val id: String,
    val transports: List<String> = emptyList(),
)

@Serializable
data class WebAuthnAuthenticatorSelection(
    val residentKey: String = "discouraged",
    val userVerification: String = "preferred",
)

@Serializable
data class WebAuthnCreationOptions(
    val challenge: String,
    val rp: WebAuthnRelyingParty,
    val user: WebAuthnUserEntity,
    val pubKeyCredParams: List<WebAuthnPubKeyCredParam>,
    val excludeCredentials: List<WebAuthnCredentialDescriptor> = emptyList(),
    val authenticatorSelection: WebAuthnAuthenticatorSelection = WebAuthnAuthenticatorSelection(),
    val timeout: Long = 60_000L,
    val attestation: String = "none",
)

@Serializable
data class WebAuthnRegistrationResult(
    val credentialId: String,
    val clientDataJson: String,
    val attestationObject: String,
    val transports: List<String> = emptyList(),
)

@Serializable
data class WebAuthnRequestOptions(
    val challenge: String,
    val rpId: String,
    val allowCredentials: List<WebAuthnCredentialDescriptor> = emptyList(),
    val timeout: Long = 60_000L,
    val userVerification: String = "preferred",
)

@Serializable
data class WebAuthnAssertionResult(
    val credentialId: String,
    val clientDataJson: String,
    val authenticatorData: String,
    val signature: String,
)

interface SecurityKeyProvider {
    val isSupported: Boolean
    suspend fun createCredential(challenge: WebAuthnCreationChallenge): Result<WebAuthnRegistrationResult>
    suspend fun getAssertion(challenge: WebAuthnAssertionChallenge): Result<WebAuthnAssertionResult>
}

expect fun createSecurityKeyProvider(): SecurityKeyProvider

internal fun WebAuthnCreationChallenge.toCreationOptions(): WebAuthnCreationOptions =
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

internal fun WebAuthnAssertionChallenge.toRequestOptions(): WebAuthnRequestOptions =
    WebAuthnRequestOptions(
        challenge = challenge,
        rpId = rpId,
        allowCredentials = allowCredentials.map {
            WebAuthnCredentialDescriptor(type = it.type, id = it.id, transports = it.transports)
        },
        timeout = timeout,
        userVerification = userVerification,
    )

internal val WebAuthnJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun mapWebAuthnErrorName(errorName: String?, message: String?): SecurityKeyException {
    val code = when (errorName) {
        "NotAllowedError", "AbortError" -> SecurityKeyErrorCode.CANCELLED
        "InvalidStateError" -> SecurityKeyErrorCode.INVALID_STATE
        "NotSupportedError" -> SecurityKeyErrorCode.UNSUPPORTED
        else -> SecurityKeyErrorCode.FAILED
    }
    val fallbackMessage = when (code) {
        SecurityKeyErrorCode.UNSUPPORTED -> "Security keys are not supported"
        SecurityKeyErrorCode.CANCELLED -> "Security key operation was cancelled"
        SecurityKeyErrorCode.INVALID_STATE -> "Security key is already registered or in an invalid state"
        SecurityKeyErrorCode.FAILED -> "Security key operation failed"
    }
    val resolvedMessage = message?.takeIf { it.isNotBlank() } ?: fallbackMessage
    return SecurityKeyException(code = code, message = resolvedMessage)
}
