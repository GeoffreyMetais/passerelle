import Foundation
import PasserelleDomain

/// Authentication screen modes synchronized 1:1 with KMP `AuthMode`.
public enum AuthMode: String, Equatable, Hashable, Sendable, CaseIterable {
    case login
    case setup
    case invite
    case twoFactorVerify
    case twoFactorSetupRequired
}

/// Immutable UI state for the Authentication feature.
public struct AuthUiState: Equatable, Sendable {
    public var mode: AuthMode
    public var serverUrl: String
    public var isServerUrlEditable: Bool
    public var username: String
    public var password: String
    public var confirmPassword: String
    public var inviteTokenInput: String
    public var invitePreview: InvitePreview?
    public var isPasswordVisible: Bool
    public var isLoading: Bool
    public var isCheckingStatus: Bool
    public var error: UiError?
    public var twoFactorChallengeToken: String?
    public var twoFactorAvailableMethods: [TwoFactorMethod]
    public var useRecoveryCode: Bool
    public var twoFactorCodeInput: String
    public var isSecurityKeySupported: Bool
    public var onboardingTotpSetup: TotpSetupData?
    public var onboardingUseSecurityKey: Bool
    public var onboardingKeyName: String
    public var onboardingResult: OnboardingTwoFactorResult?

    public init(
        mode: AuthMode = .login,
        serverUrl: String = "",
        isServerUrlEditable: Bool = true,
        username: String = "",
        password: String = "",
        confirmPassword: String = "",
        inviteTokenInput: String = "",
        invitePreview: InvitePreview? = nil,
        isPasswordVisible: Bool = false,
        isLoading: Bool = false,
        isCheckingStatus: Bool = false,
        error: UiError? = nil,
        twoFactorChallengeToken: String? = nil,
        twoFactorAvailableMethods: [TwoFactorMethod] = [],
        useRecoveryCode: Bool = false,
        twoFactorCodeInput: String = "",
        isSecurityKeySupported: Bool = false,
        onboardingTotpSetup: TotpSetupData? = nil,
        onboardingUseSecurityKey: Bool = false,
        onboardingKeyName: String = "",
        onboardingResult: OnboardingTwoFactorResult? = nil
    ) {
        self.mode = mode
        self.serverUrl = serverUrl
        self.isServerUrlEditable = isServerUrlEditable
        self.username = username
        self.password = password
        self.confirmPassword = confirmPassword
        self.inviteTokenInput = inviteTokenInput
        self.invitePreview = invitePreview
        self.isPasswordVisible = isPasswordVisible
        self.isLoading = isLoading
        self.isCheckingStatus = isCheckingStatus
        self.error = error
        self.twoFactorChallengeToken = twoFactorChallengeToken
        self.twoFactorAvailableMethods = twoFactorAvailableMethods
        self.useRecoveryCode = useRecoveryCode
        self.twoFactorCodeInput = twoFactorCodeInput
        self.isSecurityKeySupported = isSecurityKeySupported
        self.onboardingTotpSetup = onboardingTotpSetup
        self.onboardingUseSecurityKey = onboardingUseSecurityKey
        self.onboardingKeyName = onboardingKeyName
        self.onboardingResult = onboardingResult
    }
}

/// One-off navigation/feedback events emitted by `AuthViewModel`.
public enum AuthEvent: Equatable, Sendable {
    case loginSucceeded
}
