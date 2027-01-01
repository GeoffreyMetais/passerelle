import Foundation

public enum ThemeMode: String, Equatable, Sendable, CaseIterable {
    case system = "system"
    case light = "light"
    case dark = "dark"
}

public enum ShareOutcome: Equatable, Sendable {
    case openedNativeSheet
    case copiedToClipboard
}

public struct StoredSession: Equatable, Sendable {
    public let accessToken: String
    public let refreshToken: String
    public let publicBaseUrl: String

    public init(accessToken: String, refreshToken: String, publicBaseUrl: String) {
        self.accessToken = accessToken
        self.refreshToken = refreshToken
        self.publicBaseUrl = publicBaseUrl
    }
}

public struct PickedFile: Equatable, Sendable {
    public let name: String
    public let mimeType: String?
    public let bytes: Data

    public init(name: String, mimeType: String?, bytes: Data) {
        self.name = name
        self.mimeType = mimeType
        self.bytes = bytes
    }
}

public struct EncryptedPayload: Equatable, Sendable {
    public let ciphertextBase64Url: String
    public let ivBase64Url: String
    public let keyBase64Url: String?
    public let saltBase64Url: String?

    public init(
        ciphertextBase64Url: String,
        ivBase64Url: String,
        keyBase64Url: String? = nil,
        saltBase64Url: String? = nil
    ) {
        self.ciphertextBase64Url = ciphertextBase64Url
        self.ivBase64Url = ivBase64Url
        self.keyBase64Url = keyBase64Url
        self.saltBase64Url = saltBase64Url
    }
}

public struct WebAuthnRegistrationResult: Equatable, Sendable {
    public let credentialId: String
    public let clientDataJson: String
    public let attestationObject: String
    public let transports: [String]

    public init(
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: [String] = []
    ) {
        self.credentialId = credentialId
        self.clientDataJson = clientDataJson
        self.attestationObject = attestationObject
        self.transports = transports
    }
}

public struct WebAuthnAssertionResult: Equatable, Sendable {
    public let credentialId: String
    public let clientDataJson: String
    public let authenticatorData: String
    public let signature: String

    public init(
        credentialId: String,
        clientDataJson: String,
        authenticatorData: String,
        signature: String
    ) {
        self.credentialId = credentialId
        self.clientDataJson = clientDataJson
        self.authenticatorData = authenticatorData
        self.signature = signature
    }
}
