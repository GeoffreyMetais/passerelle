package fr.passerelle.client.core.platform

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SecurityKeyProviderTest {

    @Test
    fun `creation options serialize with defaults and deserialize cleanly`() {
        val options = WebAuthnCreationOptions(
            challenge = "Y2hhbGxlbmdl",
            rp = WebAuthnRelyingParty(name = "Passerelle", id = "passerelle.example.com"),
            user = WebAuthnUserEntity(id = "dXNlcg", name = "alice", displayName = "Alice"),
            pubKeyCredParams = listOf(WebAuthnPubKeyCredParam(alg = -7)),
            excludeCredentials = listOf(
                WebAuthnCredentialDescriptor(id = "Y3JlZDE", transports = listOf("usb", "nfc")),
            ),
        )

        val encoded = WebAuthnJson.encodeToString(options)
        val decoded = WebAuthnJson.decodeFromString<WebAuthnCreationOptions>(encoded)

        assertEquals(options, decoded)
        assertTrue(encoded.contains("\"residentKey\":\"discouraged\""))
        assertTrue(encoded.contains("\"userVerification\":\"preferred\""))
        assertTrue(encoded.contains("\"attestation\":\"none\""))
        assertTrue(encoded.contains("\"timeout\":60000"))
    }

    @Test
    fun `request options serialize with defaults and deserialize cleanly`() {
        val options = WebAuthnRequestOptions(
            challenge = "Y2hhbGxlbmdlMg",
            rpId = "passerelle.example.com",
            allowCredentials = listOf(WebAuthnCredentialDescriptor(id = "Y3JlZDE")),
        )

        val encoded = WebAuthnJson.encodeToString(options)
        val decoded = WebAuthnJson.decodeFromString<WebAuthnRequestOptions>(encoded)

        assertEquals(options, decoded)
        assertTrue(encoded.contains("\"type\":\"public-key\""))
        assertTrue(encoded.contains("\"userVerification\":\"preferred\""))
        assertTrue(encoded.contains("\"timeout\":60000"))
    }

    @Test
    fun `parseRegistrationResultJson parses payload and ignores unknown fields`() {
        val raw = """
            {
              "credentialId": "Y3JlZF9pZA",
              "clientDataJson": "Y2xpZW50X2RhdGE",
              "attestationObject": "YXR0ZXN0YXRpb24",
              "transports": ["usb", "internal"],
              "extraField": "ignored"
            }
        """.trimIndent()

        val parsed = parseRegistrationResultJson(raw)

        assertEquals(
            WebAuthnRegistrationResult(
                credentialId = "Y3JlZF9pZA",
                clientDataJson = "Y2xpZW50X2RhdGE",
                attestationObject = "YXR0ZXN0YXRpb24",
                transports = listOf("usb", "internal"),
            ),
            parsed,
        )
    }

    @Test
    fun `parseAssertionResultJson parses payload and ignores unknown fields`() {
        val raw = """
            {
              "credentialId": "Y3JlZF9pZA",
              "clientDataJson": "Y2xpZW50X2RhdGE",
              "authenticatorData": "YXV0aF9kYXRh",
              "signature": "c2lnbmF0dXJl",
              "userHandle": null
            }
        """.trimIndent()

        val parsed = parseAssertionResultJson(raw)

        assertEquals(
            WebAuthnAssertionResult(
                credentialId = "Y3JlZF9pZA",
                clientDataJson = "Y2xpZW50X2RhdGE",
                authenticatorData = "YXV0aF9kYXRh",
                signature = "c2lnbmF0dXJl",
            ),
            parsed,
        )
    }

    @Test
    fun `mapWebAuthnErrorName maps DOMException names to SecurityKeyErrorCode`() {
        val notAllowed = mapWebAuthnErrorName("NotAllowedError", "User cancelled")
        assertEquals(SecurityKeyErrorCode.CANCELLED, notAllowed.code)
        assertEquals("User cancelled", notAllowed.message)

        val aborted = mapWebAuthnErrorName("AbortError", "Aborted")
        assertEquals(SecurityKeyErrorCode.CANCELLED, aborted.code)

        val invalidState = mapWebAuthnErrorName("InvalidStateError", "Already registered")
        assertEquals(SecurityKeyErrorCode.INVALID_STATE, invalidState.code)

        val notSupported = mapWebAuthnErrorName("NotSupportedError", "Unsupported")
        assertEquals(SecurityKeyErrorCode.UNSUPPORTED, notSupported.code)

        val unknown = mapWebAuthnErrorName("SecurityError", "Origin mismatch")
        assertEquals(SecurityKeyErrorCode.FAILED, unknown.code)
        assertEquals("Origin mismatch", unknown.message)

        val fallbackMessage = mapWebAuthnErrorName(null, null)
        assertEquals(SecurityKeyErrorCode.FAILED, fallbackMessage.code)
        assertTrue(fallbackMessage.message?.isNotBlank() == true)
    }

    @Test
    fun `createSecurityKeyProvider returns unsupported implementation on JVM test target`() = runTest {
        val provider = createSecurityKeyProvider()
        assertFalse(provider.isSupported)

        val creationOptions = WebAuthnCreationOptions(
            challenge = "Y2hhbGxlbmdl",
            rp = WebAuthnRelyingParty(name = "Passerelle", id = "passerelle.example.com"),
            user = WebAuthnUserEntity(id = "dXNlcg", name = "alice", displayName = "Alice"),
            pubKeyCredParams = listOf(WebAuthnPubKeyCredParam(alg = -7)),
        )
        val createResult = provider.createCredential(creationOptions)
        assertTrue(createResult.isFailure)
        val createEx = assertIs<SecurityKeyException>(createResult.exceptionOrNull())
        assertEquals(SecurityKeyErrorCode.UNSUPPORTED, createEx.code)

        val requestOptions = WebAuthnRequestOptions(
            challenge = "Y2hhbGxlbmdl",
            rpId = "passerelle.example.com",
        )
        val assertionResult = provider.getAssertion(requestOptions)
        assertTrue(assertionResult.isFailure)
        val assertionEx = assertIs<SecurityKeyException>(assertionResult.exceptionOrNull())
        assertEquals(SecurityKeyErrorCode.UNSUPPORTED, assertionEx.code)
    }
}
