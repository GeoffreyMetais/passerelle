package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.OnboardingTwoFactorResult
import fr.passerelle.client.core.domain.model.RegisterSecurityKeyResult
import fr.passerelle.client.core.domain.model.SecurityPolicy
import fr.passerelle.client.core.domain.model.TotpSetupData
import fr.passerelle.client.core.domain.model.TwoFactorMethod
import fr.passerelle.client.core.domain.model.TwoFactorStatus
import fr.passerelle.client.core.domain.model.WebAuthnAssertionChallenge
import fr.passerelle.client.core.domain.model.WebAuthnCreationChallenge
import fr.passerelle.client.core.domain.repository.TwoFactorRepository
import kotlinx.coroutines.flow.StateFlow

private const val MAX_SECURITY_KEY_NAME_LENGTH = 64

private data class ValidatedChallengeRequest(
    val serverUrl: String,
    val challengeToken: String,
)

private inline fun validateChallengeRequest(
    serverUrl: String,
    challengeToken: String,
    onError: (AppError) -> Nothing,
): ValidatedChallengeRequest {
    val normalizedUrl = LoginUseCase.normalizeServerUrl(serverUrl)
        ?: onError(AppError.ValidationError("serverUrl", "Invalid URL scheme"))
    val normalizedToken = challengeToken.trim()
    if (normalizedToken.isEmpty()) {
        onError(AppError.ValidationError("challengeToken", "Challenge token is required"))
    }
    return ValidatedChallengeRequest(normalizedUrl, normalizedToken)
}

private fun normalizeTotpCode(raw: String): String? {
    val stripped = raw.filterNot { it.isWhitespace() }
    return stripped.takeIf { it.length == 6 && it.all { ch -> ch in '0'..'9' } }
}

private fun normalizeSecurityKeyName(raw: String): String? {
    val trimmed = raw.trim()
    return trimmed.takeIf { it.isNotEmpty() && it.length <= MAX_SECURITY_KEY_NAME_LENGTH }
}

class ObserveTwoFactorStatusUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    operator fun invoke(): StateFlow<TwoFactorStatus?> =
        twoFactorRepository.observeTwoFactorStatus()
}

class GetTwoFactorStatusUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(): Resource<TwoFactorStatus> =
        twoFactorRepository.getTwoFactorStatus()
}

class ObserveSecurityPolicyUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    operator fun invoke(): StateFlow<SecurityPolicy?> =
        twoFactorRepository.observeSecurityPolicy()
}

class GetSecurityPolicyUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(): Resource<SecurityPolicy> =
        twoFactorRepository.getSecurityPolicy()
}

class UpdateSecurityPolicyUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(requireTwoFactorGlobal: Boolean): Resource<SecurityPolicy> =
        twoFactorRepository.updateSecurityPolicy(requireTwoFactorGlobal)
}

class VerifyTwoFactorLoginUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(
        serverUrl: String,
        challengeToken: String,
        method: TwoFactorMethod,
        code: String,
    ): Resource<AuthSession> {
        val request = validateChallengeRequest(serverUrl, challengeToken) {
            return Resource.Error(it)
        }
        val normalizedCode = when (method) {
            TwoFactorMethod.TOTP -> normalizeTotpCode(code)
                ?: return Resource.Error(AppError.ValidationError("code", "Invalid 6-digit TOTP code"))
            TwoFactorMethod.RECOVERY_CODE -> code.trim().takeIf { it.isNotEmpty() }
                ?: return Resource.Error(AppError.ValidationError("code", "Recovery code is required"))
            TwoFactorMethod.WEBAUTHN ->
                return Resource.Error(AppError.ValidationError("method", "WebAuthn requires assertion flow"))
        }
        return twoFactorRepository.verifyLoginCode(
            serverUrl = request.serverUrl,
            challengeToken = request.challengeToken,
            method = method,
            code = normalizedCode,
        )
    }
}

class StartWebAuthnLoginUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(
        serverUrl: String,
        challengeToken: String,
    ): Resource<WebAuthnAssertionChallenge> {
        val request = validateChallengeRequest(serverUrl, challengeToken) {
            return Resource.Error(it)
        }
        return twoFactorRepository.startLoginWebAuthn(
            serverUrl = request.serverUrl,
            challengeToken = request.challengeToken,
        )
    }
}

class FinishWebAuthnLoginUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        credentialId: String,
        clientDataJson: String,
        authenticatorData: String,
        signature: String,
    ): Resource<AuthSession> {
        val request = validateChallengeRequest(serverUrl, challengeToken) {
            return Resource.Error(it)
        }
        return twoFactorRepository.finishLoginWebAuthn(
            serverUrl = request.serverUrl,
            challengeToken = request.challengeToken,
            challengeId = challengeId,
            credentialId = credentialId,
            clientDataJson = clientDataJson,
            authenticatorData = authenticatorData,
            signature = signature,
        )
    }
}

class OnboardingSetupTotpUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(
        serverUrl: String,
        challengeToken: String,
    ): Resource<TotpSetupData> {
        val request = validateChallengeRequest(serverUrl, challengeToken) {
            return Resource.Error(it)
        }
        return twoFactorRepository.onboardingSetupTotp(
            serverUrl = request.serverUrl,
            challengeToken = request.challengeToken,
        )
    }
}

class OnboardingConfirmTotpUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(
        serverUrl: String,
        challengeToken: String,
        code: String,
    ): Resource<OnboardingTwoFactorResult> {
        val request = validateChallengeRequest(serverUrl, challengeToken) {
            return Resource.Error(it)
        }
        val normalizedCode = normalizeTotpCode(code)
            ?: return Resource.Error(AppError.ValidationError("code", "Invalid 6-digit TOTP code"))
        return twoFactorRepository.onboardingConfirmTotp(
            serverUrl = request.serverUrl,
            challengeToken = request.challengeToken,
            code = normalizedCode,
        )
    }
}

class OnboardingStartWebAuthnUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(
        serverUrl: String,
        challengeToken: String,
    ): Resource<WebAuthnCreationChallenge> {
        val request = validateChallengeRequest(serverUrl, challengeToken) {
            return Resource.Error(it)
        }
        return twoFactorRepository.onboardingStartWebAuthn(
            serverUrl = request.serverUrl,
            challengeToken = request.challengeToken,
        )
    }
}

class OnboardingFinishWebAuthnUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: List<String>,
    ): Resource<OnboardingTwoFactorResult> {
        val request = validateChallengeRequest(serverUrl, challengeToken) {
            return Resource.Error(it)
        }
        val normalizedName = normalizeSecurityKeyName(name)
            ?: return Resource.Error(AppError.ValidationError("name", "Invalid security key name"))
        return twoFactorRepository.onboardingFinishWebAuthn(
            serverUrl = request.serverUrl,
            challengeToken = request.challengeToken,
            challengeId = challengeId,
            name = normalizedName,
            credentialId = credentialId,
            clientDataJson = clientDataJson,
            attestationObject = attestationObject,
            transports = transports,
        )
    }
}

class CompleteOnboardingSessionUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(session: AuthSession) {
        twoFactorRepository.completeOnboardingSession(session)
    }
}

class SetupTotpUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(): Resource<TotpSetupData> =
        twoFactorRepository.setupTotp()
}

class ConfirmTotpUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(code: String): Resource<List<String>> {
        val normalizedCode = normalizeTotpCode(code)
            ?: return Resource.Error(AppError.ValidationError("code", "Invalid 6-digit TOTP code"))
        return twoFactorRepository.confirmTotp(normalizedCode)
    }
}

class DisableTotpUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(currentPassword: String): Resource<Unit> {
        if (currentPassword.isEmpty()) {
            return Resource.Error(AppError.ValidationError("password", "Current password is required"))
        }
        return twoFactorRepository.disableTotp(currentPassword)
    }
}

class RegenerateRecoveryCodesUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(currentPassword: String): Resource<List<String>> {
        if (currentPassword.isEmpty()) {
            return Resource.Error(AppError.ValidationError("password", "Current password is required"))
        }
        return twoFactorRepository.regenerateRecoveryCodes(currentPassword)
    }
}

class StartWebAuthnRegistrationUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(): Resource<WebAuthnCreationChallenge> =
        twoFactorRepository.startWebAuthnRegistration()
}

class FinishWebAuthnRegistrationUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: List<String>,
    ): Resource<RegisterSecurityKeyResult> {
        val normalizedName = normalizeSecurityKeyName(name)
            ?: return Resource.Error(AppError.ValidationError("name", "Invalid security key name"))
        return twoFactorRepository.finishWebAuthnRegistration(
            challengeId = challengeId,
            name = normalizedName,
            credentialId = credentialId,
            clientDataJson = clientDataJson,
            attestationObject = attestationObject,
            transports = transports,
        )
    }
}

class DeleteSecurityKeyUseCase(
    private val twoFactorRepository: TwoFactorRepository,
) {
    suspend operator fun invoke(id: String): Resource<Unit> {
        val trimmedId = id.trim()
        if (trimmedId.isEmpty()) {
            return Resource.Error(AppError.ValidationError("id", "Security key ID is required"))
        }
        return twoFactorRepository.deleteSecurityKey(trimmedId)
    }
}
