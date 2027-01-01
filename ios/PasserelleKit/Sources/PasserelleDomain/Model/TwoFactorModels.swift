import Foundation

public enum TwoFactorMethod: String, Equatable, Sendable, CaseIterable {
    case totp = "totp"
    case webauthn = "webauthn"
    case recoveryCode = "recoveryCode"

    public static func fromApiValue(_ raw: String) -> TwoFactorMethod? {
        allCases.first { $0.rawValue.caseInsensitiveCompare(raw) == .orderedSame }
    }
}

public enum LoginResult: Equatable, Sendable {
    case authenticated(session: AuthSession)
    case twoFactorRequired(challengeToken: String, availableMethods: [TwoFactorMethod])
    case twoFactorSetupRequired(challengeToken: String)
}

public struct SecurityKeyInfo: Equatable, Sendable, Identifiable {
    public let id: String
    public let name: String
    public let createdAt: Date
    public let lastUsedAt: Date?

    public init(id: String, name: String, createdAt: Date, lastUsedAt: Date? = nil) {
        self.id = id
        self.name = name
        self.createdAt = createdAt
        self.lastUsedAt = lastUsedAt
    }
}

public struct TwoFactorStatus: Equatable, Sendable {
    public let twoFactorEnabled: Bool
    public let totpEnabled: Bool
    public let recoveryCodesRemaining: Int
    public let requireTwoFactor: Bool
    public let globalRequireTwoFactor: Bool
    public let securityKeys: [SecurityKeyInfo]

    public var isEnforced: Bool {
        requireTwoFactor || globalRequireTwoFactor
    }

    public init(
        twoFactorEnabled: Bool,
        totpEnabled: Bool,
        recoveryCodesRemaining: Int,
        requireTwoFactor: Bool,
        globalRequireTwoFactor: Bool,
        securityKeys: [SecurityKeyInfo]
    ) {
        self.twoFactorEnabled = twoFactorEnabled
        self.totpEnabled = totpEnabled
        self.recoveryCodesRemaining = recoveryCodesRemaining
        self.requireTwoFactor = requireTwoFactor
        self.globalRequireTwoFactor = globalRequireTwoFactor
        self.securityKeys = securityKeys
    }
}

public struct TotpSetupData: Equatable, Sendable {
    public let secret: String
    public let otpauthUri: String
    public let qrSvg: String

    public init(secret: String, otpauthUri: String, qrSvg: String) {
        self.secret = secret
        self.otpauthUri = otpauthUri
        self.qrSvg = qrSvg
    }
}

public struct SecurityPolicy: Equatable, Sendable {
    public let requireTwoFactorGlobal: Bool

    public init(requireTwoFactorGlobal: Bool) {
        self.requireTwoFactorGlobal = requireTwoFactorGlobal
    }
}

public struct RegisterSecurityKeyResult: Equatable, Sendable {
    public let securityKey: SecurityKeyInfo
    public let recoveryCodes: [String]

    public init(securityKey: SecurityKeyInfo, recoveryCodes: [String]) {
        self.securityKey = securityKey
        self.recoveryCodes = recoveryCodes
    }
}

public struct OnboardingTwoFactorResult: Equatable, Sendable {
    public let session: AuthSession
    public let recoveryCodes: [String]

    public init(session: AuthSession, recoveryCodes: [String]) {
        self.session = session
        self.recoveryCodes = recoveryCodes
    }
}

public struct WebAuthnCredentialDescriptorModel: Equatable, Sendable, Identifiable {
    public let type: String
    public let id: String
    public let transports: [String]

    public init(type: String = "public-key", id: String, transports: [String] = []) {
        self.type = type
        self.id = id
        self.transports = transports
    }
}

public struct WebAuthnPubKeyCredParamModel: Equatable, Sendable {
    public let type: String
    public let alg: Int

    public init(type: String = "public-key", alg: Int) {
        self.type = type
        self.alg = alg
    }
}

public struct WebAuthnCreationChallenge: Equatable, Sendable {
    public let challengeId: String
    public let challenge: String
    public let rpName: String
    public let rpId: String
    public let userId: String
    public let userName: String
    public let userDisplayName: String
    public let pubKeyCredParams: [WebAuthnPubKeyCredParamModel]
    public let excludeCredentials: [WebAuthnCredentialDescriptorModel]
    public let residentKey: String
    public let userVerification: String
    public let timeout: Int64
    public let attestation: String

    public init(
        challengeId: String,
        challenge: String,
        rpName: String,
        rpId: String,
        userId: String,
        userName: String,
        userDisplayName: String,
        pubKeyCredParams: [WebAuthnPubKeyCredParamModel],
        excludeCredentials: [WebAuthnCredentialDescriptorModel],
        residentKey: String,
        userVerification: String,
        timeout: Int64,
        attestation: String
    ) {
        self.challengeId = challengeId
        self.challenge = challenge
        self.rpName = rpName
        self.rpId = rpId
        self.userId = userId
        self.userName = userName
        self.userDisplayName = userDisplayName
        self.pubKeyCredParams = pubKeyCredParams
        self.excludeCredentials = excludeCredentials
        self.residentKey = residentKey
        self.userVerification = userVerification
        self.timeout = timeout
        self.attestation = attestation
    }
}

public struct WebAuthnAssertionChallenge: Equatable, Sendable {
    public let challengeId: String
    public let challenge: String
    public let rpId: String
    public let allowCredentials: [WebAuthnCredentialDescriptorModel]
    public let timeout: Int64
    public let userVerification: String

    public init(
        challengeId: String,
        challenge: String,
        rpId: String,
        allowCredentials: [WebAuthnCredentialDescriptorModel],
        timeout: Int64,
        userVerification: String
    ) {
        self.challengeId = challengeId
        self.challenge = challenge
        self.rpId = rpId
        self.allowCredentials = allowCredentials
        self.timeout = timeout
        self.userVerification = userVerification
    }
}
