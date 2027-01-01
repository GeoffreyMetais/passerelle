import Foundation
import PasserelleDomain
#if canImport(AuthenticationServices)
import AuthenticationServices
#endif
#if canImport(UIKit)
import UIKit
#endif

/// `SecurityKeyProvider` implementation backed by Apple `AuthenticationServices` WebAuthn / Passkeys APIs.
final class IOSWebAuthnSecurityKeyProvider: SecurityKeyProvider, @unchecked Sendable {
    var isSupported: Bool {
        #if canImport(AuthenticationServices)
        return true
        #else
        return false
        #endif
    }

    func createCredential(
        challenge: WebAuthnCreationChallenge
    ) async -> Result<WebAuthnRegistrationResult, SecurityKeyError> {
        #if canImport(AuthenticationServices)
        guard let challengeData = Base64UrlCodec.decode(challenge.challenge),
              let userIdData = Base64UrlCodec.decode(challenge.userId) else {
            return .failure(
                SecurityKeyError(code: .invalidState, message: "Invalid WebAuthn creation challenge")
            )
        }

        return await MainActor.run {
            performCreation(
                challenge: challenge,
                challengeData: challengeData,
                userIdData: userIdData
            )
        }
        #else
        _ = challenge
        return .failure(
            SecurityKeyError(code: .unsupported, message: "AuthenticationServices is unavailable")
        )
        #endif
    }

    func getAssertion(
        challenge: WebAuthnAssertionChallenge
    ) async -> Result<WebAuthnAssertionResult, SecurityKeyError> {
        #if canImport(AuthenticationServices)
        guard let challengeData = Base64UrlCodec.decode(challenge.challenge) else {
            return .failure(
                SecurityKeyError(code: .invalidState, message: "Invalid WebAuthn assertion challenge")
            )
        }

        return await MainActor.run {
            performAssertion(challenge: challenge, challengeData: challengeData)
        }
        #else
        _ = challenge
        return .failure(
            SecurityKeyError(code: .unsupported, message: "AuthenticationServices is unavailable")
        )
        #endif
    }

    #if canImport(AuthenticationServices)
    @MainActor
    private func performCreation(
        challenge: WebAuthnCreationChallenge,
        challengeData: Data,
        userIdData: Data
    ) async -> Result<WebAuthnRegistrationResult, SecurityKeyError> {
        let platformProvider = ASAuthorizationPlatformPublicKeyCredentialProvider(
            relyingPartyIdentifier: challenge.rpId
        )
        let platformRequest = platformProvider.createCredentialRegistrationRequest(
            challenge: challengeData,
            name: challenge.userName,
            userID: userIdData
        )
        platformRequest.userVerificationPreference = Self.userVerification(from: challenge.userVerification)

        let securityKeyProvider = ASAuthorizationSecurityKeyPublicKeyCredentialProvider(
            relyingPartyIdentifier: challenge.rpId
        )
        let securityKeyRequest = securityKeyProvider.createCredentialRegistrationRequest(
            challenge: challengeData,
            displayName: challenge.userDisplayName,
            name: challenge.userName,
            userID: userIdData
        )
        securityKeyRequest.userVerificationPreference = Self.userVerification(from: challenge.userVerification)
        securityKeyRequest.attestationPreference = Self.attestationPreference(from: challenge.attestation)
        let params = challenge.pubKeyCredParams.map {
            ASAuthorizationPublicKeyCredentialParameters(algorithm: ASCOSEAlgorithmIdentifier($0.alg))
        }
        if !params.isEmpty {
            securityKeyRequest.credentialParameters = params
        }

        let excludedIds = challenge.excludeCredentials.compactMap { descriptor in
            Base64UrlCodec.decode(descriptor.id)
        }
        if !excludedIds.isEmpty {
            platformRequest.excludedCredentials = excludedIds.map {
                ASAuthorizationPlatformPublicKeyCredentialDescriptor(credentialID: $0)
            }
            securityKeyRequest.excludedCredentials = excludedIds.map {
                ASAuthorizationSecurityKeyPublicKeyCredentialDescriptor(
                    credentialID: $0,
                    transports: ASAuthorizationSecurityKeyPublicKeyCredentialDescriptor.Transport.allSupported
                )
            }
        }

        let coordinator = WebAuthnCoordinator()
        let authResult = await coordinator.perform(requests: [securityKeyRequest, platformRequest])
        switch authResult {
        case .failure(let error):
            return .failure(error)
        case .success(let authorization):
            if let reg = authorization.credential as? ASAuthorizationSecurityKeyPublicKeyCredentialRegistration {
                guard let attestation = reg.rawAttestationObject else {
                    return .failure(SecurityKeyError(code: .failed, message: "Missing attestation object"))
                }
                return .success(
                    WebAuthnRegistrationResult(
                        credentialId: Base64UrlCodec.encode(reg.credentialID),
                        clientDataJson: Base64UrlCodec.encode(reg.rawClientDataJSON),
                        attestationObject: Base64UrlCodec.encode(attestation),
                        transports: ["usb", "nfc", "ble"]
                    )
                )
            }
            if let reg = authorization.credential as? ASAuthorizationPlatformPublicKeyCredentialRegistration {
                guard let attestation = reg.rawAttestationObject else {
                    return .failure(SecurityKeyError(code: .failed, message: "Missing attestation object"))
                }
                return .success(
                    WebAuthnRegistrationResult(
                        credentialId: Base64UrlCodec.encode(reg.credentialID),
                        clientDataJson: Base64UrlCodec.encode(reg.rawClientDataJSON),
                        attestationObject: Base64UrlCodec.encode(attestation),
                        transports: ["internal"]
                    )
                )
            }
            return .failure(SecurityKeyError(code: .failed, message: "Unexpected credential response"))
        }
    }

    @MainActor
    private func performAssertion(
        challenge: WebAuthnAssertionChallenge,
        challengeData: Data
    ) async -> Result<WebAuthnAssertionResult, SecurityKeyError> {
        let platformProvider = ASAuthorizationPlatformPublicKeyCredentialProvider(
            relyingPartyIdentifier: challenge.rpId
        )
        let platformRequest = platformProvider.createCredentialAssertionRequest(challenge: challengeData)
        platformRequest.userVerificationPreference = Self.userVerification(from: challenge.userVerification)

        let securityKeyProvider = ASAuthorizationSecurityKeyPublicKeyCredentialProvider(
            relyingPartyIdentifier: challenge.rpId
        )
        let securityKeyRequest = securityKeyProvider.createCredentialAssertionRequest(challenge: challengeData)
        securityKeyRequest.userVerificationPreference = Self.userVerification(from: challenge.userVerification)

        let allowedIds = challenge.allowCredentials.compactMap { Base64UrlCodec.decode($0.id) }
        if !allowedIds.isEmpty {
            platformRequest.allowedCredentials = allowedIds.map {
                ASAuthorizationPlatformPublicKeyCredentialDescriptor(credentialID: $0)
            }
            securityKeyRequest.allowedCredentials = allowedIds.map {
                ASAuthorizationSecurityKeyPublicKeyCredentialDescriptor(
                    credentialID: $0,
                    transports: ASAuthorizationSecurityKeyPublicKeyCredentialDescriptor.Transport.allSupported
                )
            }
        }

        let coordinator = WebAuthnCoordinator()
        let authResult = await coordinator.perform(requests: [securityKeyRequest, platformRequest])
        switch authResult {
        case .failure(let error):
            return .failure(error)
        case .success(let authorization):
            if let assertion = authorization.credential as? ASAuthorizationSecurityKeyPublicKeyCredentialAssertion {
                return .success(
                    WebAuthnAssertionResult(
                        credentialId: Base64UrlCodec.encode(assertion.credentialID),
                        clientDataJson: Base64UrlCodec.encode(assertion.rawClientDataJSON),
                        authenticatorData: Base64UrlCodec.encode(assertion.rawAuthenticatorData),
                        signature: Base64UrlCodec.encode(assertion.signature)
                    )
                )
            }
            if let assertion = authorization.credential as? ASAuthorizationPlatformPublicKeyCredentialAssertion {
                return .success(
                    WebAuthnAssertionResult(
                        credentialId: Base64UrlCodec.encode(assertion.credentialID),
                        clientDataJson: Base64UrlCodec.encode(assertion.rawClientDataJSON),
                        authenticatorData: Base64UrlCodec.encode(assertion.rawAuthenticatorData),
                        signature: Base64UrlCodec.encode(assertion.signature)
                    )
                )
            }
            return .failure(SecurityKeyError(code: .failed, message: "Unexpected assertion response"))
        }
    }

    private static func userVerification(from raw: String) -> ASAuthorizationPublicKeyCredentialUserVerificationPreference {
        switch raw.lowercased() {
        case "required":
            return .required
        case "discouraged":
            return .discouraged
        default:
            return .preferred
        }
    }

    private static func attestationPreference(from raw: String) -> ASAuthorizationPublicKeyCredentialAttestationKind {
        switch raw.lowercased() {
        case "direct":
            return .direct
        case "indirect":
            return .indirect
        case "enterprise":
            return .enterprise
        default:
            return .none
        }
    }
    #endif
}

#if canImport(AuthenticationServices)
@MainActor
private final class WebAuthnCoordinator: NSObject, ASAuthorizationControllerDelegate, ASAuthorizationControllerPresentationContextProviding {
    private var continuation: CheckedContinuation<Result<ASAuthorization, SecurityKeyError>, Never>?
    private var controller: ASAuthorizationController?

    func perform(requests: [ASAuthorizationRequest]) async -> Result<ASAuthorization, SecurityKeyError> {
        await withCheckedContinuation { continuation in
            self.continuation = continuation
            let controller = ASAuthorizationController(authorizationRequests: requests)
            controller.delegate = self
            controller.presentationContextProvider = self
            self.controller = controller
            controller.performRequests()
        }
    }

    func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor {
        #if canImport(UIKit)
        let scenes = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
        let window = scenes.flatMap(\.windows).first(where: \.isKeyWindow)
            ?? scenes.flatMap(\.windows).first
        if let window {
            return window
        }
        return UIWindow()
        #else
        return ASPresentationAnchor()
        #endif
    }

    func authorizationController(
        controller: ASAuthorizationController,
        didCompleteWithAuthorization authorization: ASAuthorization
    ) {
        resumeOnce(.success(authorization))
    }

    func authorizationController(
        controller: ASAuthorizationController,
        didCompleteWithError error: Error
    ) {
        let mapped: SecurityKeyError
        if let authError = error as? ASAuthorizationError {
            switch authError.code {
            case .canceled:
                mapped = SecurityKeyError(code: .cancelled, message: authError.localizedDescription)
            case .notHandled, .unknown, .failed, .invalidResponse, .notInteractive, .matchedExcludedCredential:
                mapped = SecurityKeyError(code: .failed, message: authError.localizedDescription)
            @unknown default:
                mapped = SecurityKeyError(code: .failed, message: authError.localizedDescription)
            }
        } else {
            mapped = SecurityKeyError(code: .failed, message: error.localizedDescription)
        }
        resumeOnce(.failure(mapped))
    }

    private func resumeOnce(_ result: Result<ASAuthorization, SecurityKeyError>) {
        guard let continuation else { return }
        self.continuation = nil
        self.controller = nil
        continuation.resume(returning: result)
    }
}

private enum Base64UrlCodec {
    static func encode(_ data: Data) -> String {
        data.base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    static func decode(_ string: String) -> Data? {
        var base64 = string
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        let remainder = base64.count % 4
        if remainder != 0 {
            base64 += String(repeating: "=", count: 4 - remainder)
        }
        return Data(base64Encoded: base64)
    }
}
#endif
