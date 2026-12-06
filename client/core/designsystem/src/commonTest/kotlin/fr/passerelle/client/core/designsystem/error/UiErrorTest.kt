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
}
