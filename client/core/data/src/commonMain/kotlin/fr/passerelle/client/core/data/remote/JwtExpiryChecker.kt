package fr.passerelle.client.core.data.remote

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Lightweight client-side JWT expiration checker used to avoid an unnecessary 401 round-trip
 * when resuming an already-authenticated session whose access token has expired.
 * Non-JWT or malformed tokens are treated as non-expired so normal server validation applies.
 */
internal object JwtExpiryChecker {
    private const val DEFAULT_LEEWAY_SECONDS = 30L

    @OptIn(ExperimentalEncodingApi::class)
    fun isExpired(
        token: String,
        nowEpochSeconds: Long,
        leewaySeconds: Long = DEFAULT_LEEWAY_SECONDS,
    ): Boolean {
        val parts = token.split('.')
        if (parts.size != 3 || parts[1].isEmpty()) return false
        val payloadJson = runCatching {
            val decoded = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)
                .decode(parts[1])
            decoded.decodeToString()
        }.getOrNull() ?: return false
        val exp = runCatching {
            PasserelleJson.parseToJsonElement(payloadJson)
                .jsonObject["exp"]
                ?.jsonPrimitive
                ?.longOrNull
        }.getOrNull() ?: return false
        return exp <= nowEpochSeconds + leewaySeconds
    }
}
