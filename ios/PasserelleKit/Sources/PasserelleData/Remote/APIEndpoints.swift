import Foundation

/// Canonical API v1 route definitions synchronized with KMP client and `docs/API_CONTRACT.md`.
public enum APIEndpoints {
    // MARK: - Health & Auth
    public static let health = "/health"
    public static let authStatus = "/api/v1/auth/status"
    public static let authSetup = "/api/v1/auth/setup"
    public static let authLogin = "/api/v1/auth/login"
    public static let authRefresh = "/api/v1/auth/refresh"
    public static let authLogout = "/api/v1/auth/logout"
    public static let authMe = "/api/v1/auth/me"
    public static let authPassword = "/api/v1/auth/password"
    public static let authSessions = "/api/v1/auth/sessions"

    public static func authSession(id: String) -> String {
        "/api/v1/auth/sessions/\(encodePathSegment(id))"
    }

    // MARK: - Invites
    public static func invitePreview(token: String) -> String {
        "/api/v1/invites/\(encodePathSegment(token))"
    }

    public static func inviteAccept(token: String) -> String {
        "/api/v1/invites/\(encodePathSegment(token))/accept"
    }

    // MARK: - Two-Factor Authentication
    public static let twoFactorVerify = "/api/v1/auth/2fa/verify"
    public static let twoFactorWebAuthnAuthenticateStart = "/api/v1/auth/2fa/webauthn/authenticate/start"
    public static let twoFactorWebAuthnAuthenticateFinish = "/api/v1/auth/2fa/webauthn/authenticate/finish"
    public static let twoFactorOnboardingTotpSetup = "/api/v1/auth/2fa/onboarding/totp/setup"
    public static let twoFactorOnboardingTotpConfirm = "/api/v1/auth/2fa/onboarding/totp/confirm"
    public static let twoFactorOnboardingWebAuthnStart = "/api/v1/auth/2fa/onboarding/webauthn/register/start"
    public static let twoFactorOnboardingWebAuthnFinish = "/api/v1/auth/2fa/onboarding/webauthn/register/finish"
    public static let twoFactorStatus = "/api/v1/auth/2fa/status"
    public static let twoFactorTotpSetup = "/api/v1/auth/2fa/totp/setup"
    public static let twoFactorTotpConfirm = "/api/v1/auth/2fa/totp/confirm"
    public static let twoFactorTotpDisable = "/api/v1/auth/2fa/totp/disable"
    public static let twoFactorRecoveryCodesRegenerate = "/api/v1/auth/2fa/recovery-codes/regenerate"
    public static let twoFactorWebAuthnRegisterStart = "/api/v1/auth/2fa/webauthn/register/start"
    public static let twoFactorWebAuthnRegisterFinish = "/api/v1/auth/2fa/webauthn/register/finish"

    public static func twoFactorSecurityKey(id: String) -> String {
        "/api/v1/auth/2fa/webauthn/\(encodePathSegment(id))"
    }

    public static let securityPolicy = "/api/v1/security/policy"

    // MARK: - Files
    public static let files = "/api/v1/files"
    public static let filesSearch = "/api/v1/files/search"
    public static let filesThumbnail = "/api/v1/files/thumbnail"
    public static let filesContent = "/api/v1/files/content"
    public static let filesDownloadTicket = "/api/v1/files/download-ticket"
    public static let filesDownload = "/api/v1/files/download"
    public static let filesRename = "/api/v1/files/rename"
    public static let filesDeletePreview = "/api/v1/files/delete-preview"
    public static let filesDelete = "/api/v1/files/delete"
    public static let filesCopy = "/api/v1/files/copy"
    public static let filesMove = "/api/v1/files/move"
    public static let filesMkdir = "/api/v1/files/mkdir"
    public static let filesUpload = "/api/v1/files/upload"

    // MARK: - Shares
    public static let shares = "/api/v1/shares"
    public static let sharesCollection = "/api/v1/shares/collection"
    public static let sharesText = "/api/v1/shares/text"
    public static let sharesUpload = "/api/v1/shares/upload"

    public static func share(id: String) -> String {
        "/api/v1/shares/\(encodePathSegment(id))"
    }

    public static func shareQr(id: String) -> String {
        "/api/v1/shares/\(encodePathSegment(id))/qr"
    }

    // MARK: - File Requests
    public static let fileRequests = "/api/v1/requests"

    public static func fileRequest(id: String) -> String {
        "/api/v1/requests/\(encodePathSegment(id))"
    }

    public static func fileRequestQr(id: String) -> String {
        "/api/v1/requests/\(encodePathSegment(id))/qr"
    }

    // MARK: - Root Folders
    public static let roots = "/api/v1/roots"

    public static func root(id: String) -> String {
        "/api/v1/roots/\(encodePathSegment(id))"
    }

    // MARK: - Users & Invites
    public static let users = "/api/v1/users"
    public static let userInvites = "/api/v1/users/invites"

    public static func user(id: String) -> String {
        "/api/v1/users/\(encodePathSegment(id))"
    }

    public static func userResetPassword(id: String) -> String {
        "/api/v1/users/\(encodePathSegment(id))/reset-password"
    }

    public static func userResetTwoFactor(id: String) -> String {
        "/api/v1/users/\(encodePathSegment(id))/reset-2fa"
    }

    public static func userInvite(id: String) -> String {
        "/api/v1/users/invites/\(encodePathSegment(id))"
    }

    // MARK: - API Tokens
    public static let apiTokens = "/api/v1/auth/tokens"

    public static func apiToken(id: String) -> String {
        "/api/v1/auth/tokens/\(encodePathSegment(id))"
    }

    // MARK: - Admin Ops
    public static let adminAudit = "/api/v1/admin/audit"
    public static let adminWebhooks = "/api/v1/admin/webhooks"
    public static let adminStorage = "/api/v1/admin/storage"
    public static let adminStorageCleanup = "/api/v1/admin/storage/cleanup"

    public static func adminWebhook(id: String) -> String {
        "/api/v1/admin/webhooks/\(encodePathSegment(id))"
    }

    public static func adminWebhookTest(id: String) -> String {
        "/api/v1/admin/webhooks/\(encodePathSegment(id))/test"
    }

    private static func encodePathSegment(_ segment: String) -> String {
        var allowed = CharacterSet.urlPathAllowed
        allowed.remove(charactersIn: "/")
        return segment.addingPercentEncoding(withAllowedCharacters: allowed) ?? segment
    }
}
