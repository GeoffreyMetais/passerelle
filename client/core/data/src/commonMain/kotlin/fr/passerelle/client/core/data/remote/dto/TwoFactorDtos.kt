package fr.passerelle.client.core.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class LoginResponseDto(
    val status: String = "authenticated",
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiresInSeconds: Long? = null,
    val publicBaseUrl: String? = null,
    val user: UserSummaryDto? = null,
    val challengeToken: String? = null,
    val availableMethods: List<String> = emptyList(),
)

@Serializable
internal data class SecurityKeyDto(
    val id: String,
    val name: String,
    val createdAt: String,
    val lastUsedAt: String? = null,
)

@Serializable
internal data class TwoFactorStatusDto(
    val twoFactorEnabled: Boolean,
    val totpEnabled: Boolean,
    val recoveryCodesRemaining: Int,
    val requireTwoFactor: Boolean,
    val globalRequireTwoFactor: Boolean,
    val securityKeys: List<SecurityKeyDto> = emptyList(),
)

@Serializable
internal data class TotpSetupDto(
    val secret: String,
    val otpauthUri: String,
    val qrSvg: String,
)

@Serializable
internal data class ConfirmTotpRequestDto(
    val code: String,
)

@Serializable
internal data class PasswordConfirmRequestDto(
    val currentPassword: String,
)

@Serializable
internal data class RecoveryCodesResponseDto(
    val recoveryCodes: List<String>,
)

@Serializable
internal data class VerifyTwoFactorRequestDto(
    val challengeToken: String,
    val method: String,
    val code: String,
)

@Serializable
internal data class ChallengeTokenRequestDto(
    val challengeToken: String,
)

@Serializable
internal data class OnboardingTotpConfirmRequestDto(
    val challengeToken: String,
    val code: String,
)

@Serializable
internal data class OnboardingCompleteDto(
    val auth: AuthSessionDto,
    val recoveryCodes: List<String> = emptyList(),
)

@Serializable
internal data class RegisterSecurityKeyResultDto(
    val securityKey: SecurityKeyDto,
    val recoveryCodes: List<String> = emptyList(),
)

@Serializable
internal data class SecurityPolicyDto(
    val requireTwoFactorGlobal: Boolean,
)

@Serializable
internal data class WebAuthnRpDto(
    val name: String,
    val id: String,
)

@Serializable
internal data class WebAuthnUserDto(
    val id: String,
    val name: String,
    val displayName: String,
)

@Serializable
internal data class WebAuthnPubKeyCredParamDto(
    val type: String = "public-key",
    val alg: Int,
)

@Serializable
internal data class WebAuthnCredentialDescriptorDto(
    val type: String = "public-key",
    val id: String,
    val transports: List<String> = emptyList(),
)

@Serializable
internal data class WebAuthnAuthenticatorSelectionDto(
    val residentKey: String = "discouraged",
    val userVerification: String = "preferred",
)

@Serializable
internal data class WebAuthnCreationOptionsDto(
    val challenge: String,
    val rp: WebAuthnRpDto,
    val user: WebAuthnUserDto,
    val pubKeyCredParams: List<WebAuthnPubKeyCredParamDto>,
    val excludeCredentials: List<WebAuthnCredentialDescriptorDto> = emptyList(),
    val authenticatorSelection: WebAuthnAuthenticatorSelectionDto = WebAuthnAuthenticatorSelectionDto(),
    val timeout: Long = 60_000L,
    val attestation: String = "none",
)

@Serializable
internal data class WebAuthnRegisterStartDto(
    val challengeId: String,
    val options: WebAuthnCreationOptionsDto,
)

@Serializable
internal data class WebAuthnRegisterFinishRequestDto(
    val challengeId: String,
    val name: String,
    val credentialId: String,
    val clientDataJson: String,
    val attestationObject: String,
    val transports: List<String> = emptyList(),
)

@Serializable
internal data class OnboardingWebAuthnFinishRequestDto(
    val challengeToken: String,
    val challengeId: String,
    val name: String,
    val credentialId: String,
    val clientDataJson: String,
    val attestationObject: String,
    val transports: List<String> = emptyList(),
)

@Serializable
internal data class WebAuthnRequestOptionsDto(
    val challenge: String,
    val rpId: String,
    val allowCredentials: List<WebAuthnCredentialDescriptorDto> = emptyList(),
    val timeout: Long = 60_000L,
    val userVerification: String = "preferred",
)

@Serializable
internal data class WebAuthnAuthenticateStartDto(
    val challengeId: String,
    val options: WebAuthnRequestOptionsDto,
)

@Serializable
internal data class WebAuthnAuthenticateFinishRequestDto(
    val challengeToken: String,
    val challengeId: String,
    val credentialId: String,
    val clientDataJson: String,
    val authenticatorData: String,
    val signature: String,
)
