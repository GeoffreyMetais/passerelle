@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package fr.passerelle.client.core.platform

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64

actual class TextCryptoProvider actual constructor() {
    private val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
    private val secureRandom = SecureRandom()

    actual suspend fun encryptWithRandomKey(plaintext: String): EncryptedPayload {
        val keyBytes = ByteArray(32).also { secureRandom.nextBytes(it) }
        val ivBytes = ByteArray(12).also { secureRandom.nextBytes(it) }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val gcmSpec = GCMParameterSpec(128, ivBytes)
        val secretKey = SecretKeySpec(keyBytes, "AES")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, gcmSpec)

        val ciphertext = cipher.doFinal(plaintext.encodeToByteArray())

        return EncryptedPayload(
            ciphertextBase64Url = b64.encode(ciphertext),
            ivBase64Url = b64.encode(ivBytes),
            keyBase64Url = b64.encode(keyBytes),
            saltBase64Url = null,
        )
    }

    actual suspend fun encryptWithPassphrase(plaintext: String, passphrase: String): EncryptedPayload {
        val saltBytes = ByteArray(16).also { secureRandom.nextBytes(it) }
        val ivBytes = ByteArray(12).also { secureRandom.nextBytes(it) }

        val aesKeyBytes = deriveKeyFromPassphrase(passphrase, saltBytes)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val gcmSpec = GCMParameterSpec(128, ivBytes)
        val secretKey = SecretKeySpec(aesKeyBytes, "AES")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, gcmSpec)

        val ciphertext = cipher.doFinal(plaintext.encodeToByteArray())

        return EncryptedPayload(
            ciphertextBase64Url = b64.encode(ciphertext),
            ivBase64Url = b64.encode(ivBytes),
            keyBase64Url = null,
            saltBase64Url = b64.encode(saltBytes),
        )
    }

    actual suspend fun decryptWithKey(
        ciphertextBase64Url: String,
        ivBase64Url: String,
        keyBase64Url: String,
    ): String {
        val ciphertext = b64.decode(ciphertextBase64Url)
        val ivBytes = b64.decode(ivBase64Url)
        val keyBytes = b64.decode(keyBase64Url)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val gcmSpec = GCMParameterSpec(128, ivBytes)
        val secretKey = SecretKeySpec(keyBytes, "AES")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, gcmSpec)

        val decrypted = cipher.doFinal(ciphertext)
        return decrypted.decodeToString()
    }

    actual suspend fun decryptWithPassphrase(
        ciphertextBase64Url: String,
        ivBase64Url: String,
        saltBase64Url: String,
        passphrase: String,
    ): String {
        val ciphertext = b64.decode(ciphertextBase64Url)
        val ivBytes = b64.decode(ivBase64Url)
        val saltBytes = b64.decode(saltBase64Url)

        val aesKeyBytes = deriveKeyFromPassphrase(passphrase, saltBytes)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val gcmSpec = GCMParameterSpec(128, ivBytes)
        val secretKey = SecretKeySpec(aesKeyBytes, "AES")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, gcmSpec)

        val decrypted = cipher.doFinal(ciphertext)
        return decrypted.decodeToString()
    }

    private fun deriveKeyFromPassphrase(passphrase: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, 100_000, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val secret = factory.generateSecret(spec)
        return secret.encoded
    }
}
