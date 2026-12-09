package fr.passerelle.client.core.platform

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull

class TextCryptoProviderTest {

    private val cryptoProvider = TextCryptoProvider()

    @Test
    fun `encrypt and decrypt with random key roundtrip`() = runTest {
        val plaintext = "Hello Zero-Knowledge E2EE World! 🚀"
        val payload = cryptoProvider.encryptWithRandomKey(plaintext)

        assertNotNull(payload.keyBase64Url)
        val decrypted = cryptoProvider.decryptWithKey(
            ciphertextBase64Url = payload.ciphertextBase64Url,
            ivBase64Url = payload.ivBase64Url,
            keyBase64Url = payload.keyBase64Url!!
        )
        assertEquals(plaintext, decrypted)
    }

    @Test
    fun `encrypt and decrypt with passphrase roundtrip`() = runTest {
        val plaintext = "Secret message protected by passphrase."
        val passphrase = "correct-horse-battery-staple"
        val payload = cryptoProvider.encryptWithPassphrase(plaintext, passphrase)

        assertNotNull(payload.saltBase64Url)
        val decrypted = cryptoProvider.decryptWithPassphrase(
            ciphertextBase64Url = payload.ciphertextBase64Url,
            ivBase64Url = payload.ivBase64Url,
            saltBase64Url = payload.saltBase64Url!!,
            passphrase = passphrase
        )
        assertEquals(plaintext, decrypted)
    }

    @Test
    fun `decrypt with wrong key fails`() = runTest {
        val plaintext = "Sensitive data"
        val payload = cryptoProvider.encryptWithRandomKey(plaintext)
        val wrongKey = cryptoProvider.encryptWithRandomKey("other").keyBase64Url!!

        assertFails {
            cryptoProvider.decryptWithKey(
                payload.ciphertextBase64Url,
                payload.ivBase64Url,
                wrongKey
            )
        }
    }

    @Test
    fun `decrypt with wrong passphrase fails`() = runTest {
        val plaintext = "Sensitive data"
        val payload = cryptoProvider.encryptWithPassphrase(plaintext, "password123")

        assertFails {
            cryptoProvider.decryptWithPassphrase(
                payload.ciphertextBase64Url,
                payload.ivBase64Url,
                payload.saltBase64Url!!,
                "wrongpassword"
            )
        }
    }
}
