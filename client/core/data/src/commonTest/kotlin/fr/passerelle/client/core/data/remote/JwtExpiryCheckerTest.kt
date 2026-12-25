package fr.passerelle.client.core.data.remote

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JwtExpiryCheckerTest {

    @OptIn(ExperimentalEncodingApi::class)
    private fun jwtWithPayload(payloadJson: String): String {
        val encoder = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
        val header = encoder.encode("""{"alg":"HS256","typ":"JWT"}""".encodeToByteArray())
        val payload = encoder.encode(payloadJson.encodeToByteArray())
        return "$header.$payload.sig"
    }

    @Test
    fun `token expiring exactly at now plus leeway is treated as expired`() {
        val now = 1_000L
        val leeway = 30L
        val token = jwtWithPayload("""{"exp":${now + leeway}}""")

        assertTrue(
            JwtExpiryChecker.isExpired(token, nowEpochSeconds = now, leewaySeconds = leeway),
            "Expected token with exp == now + leeway to be expired",
        )
    }

    @Test
    fun `token expiring inside future leeway window is treated as expired`() {
        val now = 1_000L
        val token = jwtWithPayload("""{"exp":${now + 10L}}""")

        assertTrue(
            JwtExpiryChecker.isExpired(token, nowEpochSeconds = now, leewaySeconds = 30L),
            "Expected token with exp == now + 10 and leeway == 30 to be expired",
        )
        assertTrue(
            JwtExpiryChecker.isExpired(token, nowEpochSeconds = now),
            "Expected token with exp == now + 10 to be expired with default leeway",
        )
    }

    @Test
    fun `token expiring after now plus leeway is not expired`() {
        val now = 1_000L
        val leeway = 30L
        val token = jwtWithPayload("""{"exp":${now + leeway + 1L}}""")

        assertFalse(
            JwtExpiryChecker.isExpired(token, nowEpochSeconds = now, leewaySeconds = leeway),
            "Expected token with exp == now + leeway + 1 not to be expired",
        )
    }

    @Test
    fun `token expired well in the past is treated as expired`() {
        val now = 1_000L
        val token = jwtWithPayload("""{"exp":${now - 60L}}""")

        assertTrue(
            JwtExpiryChecker.isExpired(token, nowEpochSeconds = now),
            "Expected token with exp == now - 60 to be expired",
        )
    }

    @Test
    fun `malformed jwt structures are treated as not expired`() {
        val now = 1_000L

        assertFalse(JwtExpiryChecker.isExpired("not-a-jwt", nowEpochSeconds = now))
        assertFalse(JwtExpiryChecker.isExpired("a.b", nowEpochSeconds = now))
        assertFalse(JwtExpiryChecker.isExpired("a.b.c.d", nowEpochSeconds = now))
        assertFalse(JwtExpiryChecker.isExpired("a..c", nowEpochSeconds = now))
    }

    @Test
    fun `invalid base64 payload or missing exp claim is treated as not expired`() {
        val now = 1_000L

        assertFalse(JwtExpiryChecker.isExpired("header.!!!invalid-base64!!!.sig", nowEpochSeconds = now))
        assertFalse(JwtExpiryChecker.isExpired(jwtWithPayload("""{"sub":"u"}"""), nowEpochSeconds = now))
        assertFalse(JwtExpiryChecker.isExpired(jwtWithPayload("""{"exp":"not-a-number"}"""), nowEpochSeconds = now))
    }
}
