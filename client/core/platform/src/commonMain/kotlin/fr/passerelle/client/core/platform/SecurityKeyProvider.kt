package fr.passerelle.client.core.platform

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

enum class SecurityKeyErrorCode {
    UNSUPPORTED,
    CANCELLED,
    INVALID_STATE,
    FAILED,
}

class SecurityKeyException(
    val code: SecurityKeyErrorCode,
    message: String,
) : Exception(message)

interface SecurityKeyProvider {
    val isSupported: Boolean
    suspend fun createCredential(options: WebAuthnCreationOptions): Result<WebAuthnRegistrationResult>
    suspend fun getAssertion(options: WebAuthnRequestOptions): Result<WebAuthnAssertionResult>
}

expect fun createSecurityKeyProvider(): SecurityKeyProvider

internal val WebAuthnJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun parseRegistrationResultJson(rawJson: String): WebAuthnRegistrationResult =
    WebAuthnJson.decodeFromString(rawJson)

internal fun parseAssertionResultJson(rawJson: String): WebAuthnAssertionResult =
    WebAuthnJson.decodeFromString(rawJson)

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
