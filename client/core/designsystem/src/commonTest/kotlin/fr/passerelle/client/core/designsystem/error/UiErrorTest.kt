package fr.passerelle.client.core.designsystem.error

import kotlin.test.Test
import kotlin.test.assertEquals

class UiErrorTest {

    @Test
    fun `mapErrorCodeToUiError maps ReadOnly, AlreadyExists, and InvalidOperation`() {
        assertEquals(ErrorMessageKey.READ_ONLY, mapErrorCodeToUiError("ReadOnly").key)
        assertEquals(ErrorMessageKey.ALREADY_EXISTS, mapErrorCodeToUiError("AlreadyExists").key)
        assertEquals(ErrorMessageKey.INVALID_OPERATION, mapErrorCodeToUiError("InvalidOperation").key)
    }

    @Test
    fun `mapErrorCodeToUiError maps 2FA and security key error codes`() {
        assertEquals(ErrorMessageKey.INVALID_TWO_FACTOR_CODE, mapErrorCodeToUiError("InvalidTwoFactorCode").key)
        assertEquals(ErrorMessageKey.TWO_FACTOR_REQUIRED, mapErrorCodeToUiError("TwoFactorRequired").key)
        assertEquals(ErrorMessageKey.TWO_FACTOR_CHALLENGE_EXPIRED, mapErrorCodeToUiError("TwoFactorChallengeExpired").key)
        assertEquals(ErrorMessageKey.SECURITY_KEY_NOT_FOUND, mapErrorCodeToUiError("SecurityKeyNotFound").key)
        assertEquals(ErrorMessageKey.SECURITY_KEY_CANCELLED, mapErrorCodeToUiError("SecurityKeyCancelled").key)
        assertEquals(ErrorMessageKey.SECURITY_KEY_UNSUPPORTED, mapErrorCodeToUiError("SecurityKeyUnsupported").key)
        assertEquals(ErrorMessageKey.SECURITY_KEY_FAILED, mapErrorCodeToUiError("SecurityKeyFailed").key)
    }
}
