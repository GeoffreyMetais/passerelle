package fr.passerelle.client.core.platform

import fr.passerelle.client.core.domain.error.SecurityKeyErrorCode
import fr.passerelle.client.core.domain.error.SecurityKeyException
import fr.passerelle.client.core.domain.model.WebAuthnAssertionChallenge
import fr.passerelle.client.core.domain.model.WebAuthnCreationChallenge

private object UnsupportedSecurityKeyProvider : SecurityKeyProvider {
    override val isSupported: Boolean = false

    override suspend fun createCredential(
        challenge: WebAuthnCreationChallenge,
    ): Result<WebAuthnRegistrationResult> = Result.failure(
        SecurityKeyException(
            code = SecurityKeyErrorCode.UNSUPPORTED,
            message = "Security keys are not supported on Android",
        ),
    )

    override suspend fun getAssertion(
        challenge: WebAuthnAssertionChallenge,
    ): Result<WebAuthnAssertionResult> = Result.failure(
        SecurityKeyException(
            code = SecurityKeyErrorCode.UNSUPPORTED,
            message = "Security keys are not supported on Android",
        ),
    )
}

actual fun createSecurityKeyProvider(): SecurityKeyProvider = UnsupportedSecurityKeyProvider
