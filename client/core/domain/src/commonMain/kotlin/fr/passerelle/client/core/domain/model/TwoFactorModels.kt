package fr.passerelle.client.core.domain.model

import kotlinx.datetime.Instant

enum class TwoFactorMethod(val apiValue: String) {
    TOTP("totp"),
    WEBAUTHN("webauthn"),
    RECOVERY_CODE("recoveryCode"),
    ;

    companion object {
        fun fromApiValue(raw: String): TwoFactorMethod? =
            entries.firstOrNull { it.apiValue.equals(raw, ignoreCase = true) }
    }
}

sealed interface LoginResult {
    data class Authenticated(val session: AuthSession) : LoginResult
    data class TwoFactorRequired(
        val challengeToken: String,
        val availableMethods: List<TwoFactorMethod>,
    ) : LoginResult

    data class TwoFactorSetupRequired(val challengeToken: String) : LoginResult
}

data class SecurityKeyInfo(
    val id: String,
    val name: String,
    val createdAt: Instant,
    val lastUsedAt: Instant? = null,
)

data class TwoFactorStatus(
    val twoFactorEnabled: Boolean,
    val totpEnabled: Boolean,
    val recoveryCodesRemaining: Int,
    val requireTwoFactor: Boolean,
    val globalRequireTwoFactor: Boolean,
    val securityKeys: List<SecurityKeyInfo>,
) {
    val isEnforced: Boolean get() = requireTwoFactor || globalRequireTwoFactor
}

data class TotpSetupData(
    val secret: String,
    val otpauthUri: String,
    val qrSvg: String,
)

data class SecurityPolicy(
    val requireTwoFactorGlobal: Boolean,
)

data class RegisterSecurityKeyResult(
    val securityKey: SecurityKeyInfo,
    val recoveryCodes: List<String>,
)

data class OnboardingTwoFactorResult(
    val session: AuthSession,
    val recoveryCodes: List<String>,
)

data class WebAuthnCredentialDescriptorModel(
    val type: String = "public-key",
    val id: String,
    val transports: List<String> = emptyList(),
)

data class WebAuthnPubKeyCredParamModel(
    val type: String = "public-key",
    val alg: Int,
)

data class WebAuthnCreationChallenge(
    val challengeId: String,
    val challenge: String,
    val rpName: String,
    val rpId: String,
    val userId: String,
    val userName: String,
    val userDisplayName: String,
    val pubKeyCredParams: List<WebAuthnPubKeyCredParamModel>,
    val excludeCredentials: List<WebAuthnCredentialDescriptorModel>,
    val residentKey: String,
    val userVerification: String,
    val timeout: Long,
    val attestation: String,
)

data class WebAuthnAssertionChallenge(
    val challengeId: String,
    val challenge: String,
    val rpId: String,
    val allowCredentials: List<WebAuthnCredentialDescriptorModel>,
    val timeout: Long,
    val userVerification: String,
)
