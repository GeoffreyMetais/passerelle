package fr.passerelle.client.core.platform

import fr.passerelle.client.core.domain.error.SecurityKeyErrorCode
import fr.passerelle.client.core.domain.error.SecurityKeyException
import fr.passerelle.client.core.domain.model.WebAuthnAssertionChallenge
import fr.passerelle.client.core.domain.model.WebAuthnCreationChallenge
import fr.passerelle.client.core.domain.model.WebAuthnCredentialDescriptorModel
import fr.passerelle.client.core.domain.model.WebAuthnPubKeyCredParamModel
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
    fun `registration result JSON parses payload and ignores unknown fields`() {
        val raw = """
            {
              "credentialId": "Y3JlZF9pZA",
              "clientDataJson": "Y2xpZW50X2RhdGE",
              "attestationObject": "YXR0ZXN0YXRpb24",
              "transports": ["usb", "internal"],
              "extraField": "ignored"
            }
        """.trimIndent()

        val parsed = WebAuthnJson.decodeFromString<WebAuthnRegistrationResult>(raw)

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
    fun `assertion result JSON parses payload and ignores unknown fields`() {
        val raw = """
            {
              "credentialId": "Y3JlZF9pZA",
              "clientDataJson": "Y2xpZW50X2RhdGE",
              "authenticatorData": "YXV0aF9kYXRh",
              "signature": "c2lnbmF0dXJl",
              "userHandle": null
            }
        """.trimIndent()

        val parsed = WebAuthnJson.decodeFromString<WebAuthnAssertionResult>(raw)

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
    fun `creation challenge maps to web options`() {
        val options = creationChallenge().toCreationOptions()

        assertEquals("Y2hhbGxlbmdl", options.challenge)
        assertEquals(WebAuthnRelyingParty("Passerelle", "passerelle.example.com"), options.rp)
        assertEquals(WebAuthnUserEntity("dXNlcg", "alice", "Alice"), options.user)
        assertEquals(listOf(WebAuthnPubKeyCredParam(alg = -7)), options.pubKeyCredParams)
        assertEquals(
            listOf(WebAuthnCredentialDescriptor(id = "Y3JlZDE", transports = listOf("usb", "nfc"))),
            options.excludeCredentials,
        )
        assertEquals(
            WebAuthnAuthenticatorSelection(residentKey = "required", userVerification = "required"),
            options.authenticatorSelection,
        )
        assertEquals(30_000L, options.timeout)
        assertEquals("direct", options.attestation)
    }

    @Test
    fun `assertion challenge maps to web options`() {
        val options = assertionChallenge().toRequestOptions()

        assertEquals(
            WebAuthnRequestOptions(
                challenge = "Y2hhbGxlbmdlMg",
                rpId = "passerelle.example.com",
                allowCredentials = listOf(WebAuthnCredentialDescriptor(id = "Y3JlZDE")),
                timeout = 30_000L,
                userVerification = "required",
            ),
            options,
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

        val createResult = provider.createCredential(creationChallenge())
        assertTrue(createResult.isFailure)
        val createEx = assertIs<SecurityKeyException>(createResult.exceptionOrNull())
        assertEquals(SecurityKeyErrorCode.UNSUPPORTED, createEx.code)

        val assertionResult = provider.getAssertion(assertionChallenge())
        assertTrue(assertionResult.isFailure)
        val assertionEx = assertIs<SecurityKeyException>(assertionResult.exceptionOrNull())
        assertEquals(SecurityKeyErrorCode.UNSUPPORTED, assertionEx.code)
    }
}

private fun creationChallenge() = WebAuthnCreationChallenge(
    challengeId = "challenge-id",
    challenge = "Y2hhbGxlbmdl",
    rpName = "Passerelle",
    rpId = "passerelle.example.com",
    userId = "dXNlcg",
    userName = "alice",
    userDisplayName = "Alice",
    pubKeyCredParams = listOf(WebAuthnPubKeyCredParamModel(alg = -7)),
    excludeCredentials = listOf(
        WebAuthnCredentialDescriptorModel(id = "Y3JlZDE", transports = listOf("usb", "nfc")),
    ),
    residentKey = "required",
    userVerification = "required",
    timeout = 30_000L,
    attestation = "direct",
)

private fun assertionChallenge() = WebAuthnAssertionChallenge(
    challengeId = "challenge-id",
    challenge = "Y2hhbGxlbmdlMg",
    rpId = "passerelle.example.com",
    allowCredentials = listOf(WebAuthnCredentialDescriptorModel(id = "Y3JlZDE")),
    timeout = 30_000L,
    userVerification = "required",
)
