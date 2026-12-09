package fr.passerelle.client.core.platform

import kotlinx.serialization.Serializable

@Serializable
data class EncryptedPayload(
    val ciphertextBase64Url: String,
    val ivBase64Url: String,
    val keyBase64Url: String? = null,
    val saltBase64Url: String? = null,
)

expect class TextCryptoProvider() {
    suspend fun encryptWithRandomKey(plaintext: String): EncryptedPayload
    suspend fun encryptWithPassphrase(plaintext: String, passphrase: String): EncryptedPayload
    suspend fun decryptWithKey(ciphertextBase64Url: String, ivBase64Url: String, keyBase64Url: String): String
    suspend fun decryptWithPassphrase(
        ciphertextBase64Url: String,
        ivBase64Url: String,
        saltBase64Url: String,
        passphrase: String,
    ): String
}
