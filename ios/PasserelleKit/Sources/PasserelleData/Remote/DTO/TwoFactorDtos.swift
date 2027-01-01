import Foundation

internal struct LoginResponseDto: Codable, Sendable {
    let status: String
    let accessToken: String?
    let refreshToken: String?
    let expiresInSeconds: Int64?
    let publicBaseUrl: String?
    let user: UserSummaryDto?
    let challengeToken: String?
    let availableMethods: [String]

    enum CodingKeys: String, CodingKey {
        case status, accessToken, refreshToken, expiresInSeconds
        case publicBaseUrl, user, challengeToken, availableMethods
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        status = try container.decodeIfPresent(String.self, forKey: .status) ?? "authenticated"
        accessToken = try container.decodeIfPresent(String.self, forKey: .accessToken)
        refreshToken = try container.decodeIfPresent(String.self, forKey: .refreshToken)
        expiresInSeconds = try container.decodeIfPresent(Int64.self, forKey: .expiresInSeconds)
        publicBaseUrl = try container.decodeIfPresent(String.self, forKey: .publicBaseUrl)
        user = try container.decodeIfPresent(UserSummaryDto.self, forKey: .user)
        challengeToken = try container.decodeIfPresent(String.self, forKey: .challengeToken)
        availableMethods = try container.decodeIfPresent([String].self, forKey: .availableMethods) ?? []
    }
}

internal struct SecurityKeyDto: Codable, Sendable {
    let id: String
    let name: String
    let createdAt: String
    let lastUsedAt: String?
}

internal struct TwoFactorStatusDto: Codable, Sendable {
    let twoFactorEnabled: Bool
    let totpEnabled: Bool
    let recoveryCodesRemaining: Int
    let requireTwoFactor: Bool
    let globalRequireTwoFactor: Bool
    let securityKeys: [SecurityKeyDto]

    enum CodingKeys: String, CodingKey {
        case twoFactorEnabled, totpEnabled, recoveryCodesRemaining
        case requireTwoFactor, globalRequireTwoFactor, securityKeys
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        twoFactorEnabled = try container.decode(Bool.self, forKey: .twoFactorEnabled)
        totpEnabled = try container.decode(Bool.self, forKey: .totpEnabled)
        recoveryCodesRemaining = try container.decode(Int.self, forKey: .recoveryCodesRemaining)
        requireTwoFactor = try container.decode(Bool.self, forKey: .requireTwoFactor)
        globalRequireTwoFactor = try container.decode(Bool.self, forKey: .globalRequireTwoFactor)
        securityKeys = try container.decodeIfPresent([SecurityKeyDto].self, forKey: .securityKeys) ?? []
    }
}

internal struct TotpSetupDto: Codable, Sendable {
    let secret: String
    let otpauthUri: String
    let qrSvg: String
}

internal struct ConfirmTotpRequestDto: Codable, Sendable {
    let code: String
}

internal struct PasswordConfirmRequestDto: Codable, Sendable {
    let currentPassword: String
}

internal struct RecoveryCodesResponseDto: Codable, Sendable {
    let recoveryCodes: [String]
}

internal struct VerifyTwoFactorRequestDto: Codable, Sendable {
    let challengeToken: String
    let method: String
    let code: String
}

internal struct ChallengeTokenRequestDto: Codable, Sendable {
    let challengeToken: String
}

internal struct OnboardingTotpConfirmRequestDto: Codable, Sendable {
    let challengeToken: String
    let code: String
}

internal struct OnboardingCompleteDto: Codable, Sendable {
    let auth: AuthSessionDto
    let recoveryCodes: [String]

    enum CodingKeys: String, CodingKey {
        case auth, recoveryCodes
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        auth = try container.decode(AuthSessionDto.self, forKey: .auth)
        recoveryCodes = try container.decodeIfPresent([String].self, forKey: .recoveryCodes) ?? []
    }
}

internal struct RegisterSecurityKeyResultDto: Codable, Sendable {
    let securityKey: SecurityKeyDto
    let recoveryCodes: [String]

    enum CodingKeys: String, CodingKey {
        case securityKey, recoveryCodes
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        securityKey = try container.decode(SecurityKeyDto.self, forKey: .securityKey)
        recoveryCodes = try container.decodeIfPresent([String].self, forKey: .recoveryCodes) ?? []
    }
}

internal struct SecurityPolicyDto: Codable, Sendable {
    let requireTwoFactorGlobal: Bool
}

internal struct WebAuthnRpDto: Codable, Sendable {
    let name: String
    let id: String
}

internal struct WebAuthnUserDto: Codable, Sendable {
    let id: String
    let name: String
    let displayName: String
}

internal struct WebAuthnPubKeyCredParamDto: Codable, Sendable {
    let type: String
    let alg: Int

    enum CodingKeys: String, CodingKey {
        case type, alg
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        type = try container.decodeIfPresent(String.self, forKey: .type) ?? "public-key"
        alg = try container.decode(Int.self, forKey: .alg)
    }
}

internal struct WebAuthnCredentialDescriptorDto: Codable, Sendable {
    let type: String
    let id: String
    let transports: [String]

    enum CodingKeys: String, CodingKey {
        case type, id, transports
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        type = try container.decodeIfPresent(String.self, forKey: .type) ?? "public-key"
        id = try container.decode(String.self, forKey: .id)
        transports = try container.decodeIfPresent([String].self, forKey: .transports) ?? []
    }
}

internal struct WebAuthnAuthenticatorSelectionDto: Codable, Sendable {
    let residentKey: String
    let userVerification: String

    init(residentKey: String = "discouraged", userVerification: String = "preferred") {
        self.residentKey = residentKey
        self.userVerification = userVerification
    }

    enum CodingKeys: String, CodingKey {
        case residentKey, userVerification
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        residentKey = try container.decodeIfPresent(String.self, forKey: .residentKey) ?? "discouraged"
        userVerification = try container.decodeIfPresent(String.self, forKey: .userVerification) ?? "preferred"
    }
}

internal struct WebAuthnCreationOptionsDto: Codable, Sendable {
    let challenge: String
    let rp: WebAuthnRpDto
    let user: WebAuthnUserDto
    let pubKeyCredParams: [WebAuthnPubKeyCredParamDto]
    let excludeCredentials: [WebAuthnCredentialDescriptorDto]
    let authenticatorSelection: WebAuthnAuthenticatorSelectionDto
    let timeout: Int64
    let attestation: String

    enum CodingKeys: String, CodingKey {
        case challenge, rp, user, pubKeyCredParams, excludeCredentials, authenticatorSelection, timeout, attestation
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        challenge = try container.decode(String.self, forKey: .challenge)
        rp = try container.decode(WebAuthnRpDto.self, forKey: .rp)
        user = try container.decode(WebAuthnUserDto.self, forKey: .user)
        pubKeyCredParams = try container.decode([WebAuthnPubKeyCredParamDto].self, forKey: .pubKeyCredParams)
        excludeCredentials = try container.decodeIfPresent([WebAuthnCredentialDescriptorDto].self, forKey: .excludeCredentials) ?? []
        authenticatorSelection = try container.decodeIfPresent(WebAuthnAuthenticatorSelectionDto.self, forKey: .authenticatorSelection)
            ?? WebAuthnAuthenticatorSelectionDto()
        timeout = try container.decodeIfPresent(Int64.self, forKey: .timeout) ?? 60_000
        attestation = try container.decodeIfPresent(String.self, forKey: .attestation) ?? "none"
    }
}

internal struct WebAuthnRegisterStartDto: Codable, Sendable {
    let challengeId: String
    let options: WebAuthnCreationOptionsDto
}

internal struct WebAuthnRegisterFinishRequestDto: Codable, Sendable {
    let challengeId: String
    let name: String
    let credentialId: String
    let clientDataJson: String
    let attestationObject: String
    let transports: [String]
}

internal struct OnboardingWebAuthnFinishRequestDto: Codable, Sendable {
    let challengeToken: String
    let challengeId: String
    let name: String
    let credentialId: String
    let clientDataJson: String
    let attestationObject: String
    let transports: [String]
}

internal struct WebAuthnRequestOptionsDto: Codable, Sendable {
    let challenge: String
    let rpId: String
    let allowCredentials: [WebAuthnCredentialDescriptorDto]
    let timeout: Int64
    let userVerification: String

    enum CodingKeys: String, CodingKey {
        case challenge, rpId, allowCredentials, timeout, userVerification
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        challenge = try container.decode(String.self, forKey: .challenge)
        rpId = try container.decode(String.self, forKey: .rpId)
        allowCredentials = try container.decodeIfPresent([WebAuthnCredentialDescriptorDto].self, forKey: .allowCredentials) ?? []
        timeout = try container.decodeIfPresent(Int64.self, forKey: .timeout) ?? 60_000
        userVerification = try container.decodeIfPresent(String.self, forKey: .userVerification) ?? "preferred"
    }
}

internal struct WebAuthnAuthenticateStartDto: Codable, Sendable {
    let challengeId: String
    let options: WebAuthnRequestOptionsDto
}

internal struct WebAuthnAuthenticateFinishRequestDto: Codable, Sendable {
    let challengeToken: String
    let challengeId: String
    let credentialId: String
    let clientDataJson: String
    let authenticatorData: String
    let signature: String
}
