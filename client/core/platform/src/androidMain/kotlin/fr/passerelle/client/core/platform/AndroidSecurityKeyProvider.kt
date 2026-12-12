package fr.passerelle.client.core.platform

private object UnsupportedSecurityKeyProvider : SecurityKeyProvider {
    override val isSupported: Boolean = false

    override suspend fun createCredential(
        options: WebAuthnCreationOptions,
    ): Result<WebAuthnRegistrationResult> = Result.failure(
        SecurityKeyException(
            code = SecurityKeyErrorCode.UNSUPPORTED,
            message = "Security keys are not supported on Android",
        ),
    )

    override suspend fun getAssertion(
        options: WebAuthnRequestOptions,
    ): Result<WebAuthnAssertionResult> = Result.failure(
        SecurityKeyException(
            code = SecurityKeyErrorCode.UNSUPPORTED,
            message = "Security keys are not supported on Android",
        ),
    )
}

actual fun createSecurityKeyProvider(): SecurityKeyProvider = UnsupportedSecurityKeyProvider
