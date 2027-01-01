import Foundation
import PasserelleDomain

/// Settings sections synchronized 1:1 with KMP `SettingsSection`.
public enum SettingsSection: String, Equatable, Hashable, Sendable, CaseIterable {
    case connection
    case appearance
    case apiTokens
    case folders
    case users
    case audit
    case webhooks
    case storage
}

/// Returns the sections visible for the current user's role (8 for admin, 3 for regular user).
public func availableSettingsSections(isAdmin: Bool) -> [SettingsSection] {
    if isAdmin {
        return [
            .connection,
            .appearance,
            .apiTokens,
            .folders,
            .users,
            .audit,
            .webhooks,
            .storage,
        ]
    }
    return [
        .connection,
        .appearance,
        .apiTokens,
    ]
}

/// Immutable UI state for Settings, Account Security, and Admin Operations.
public struct SettingsUiState: Equatable, Sendable {
    public var selectedSection: SettingsSection
    public var isCompactDetailOpen: Bool
    public var themeMode: ThemeMode
    public var currentUser: CurrentUser?
    public var sessions: [UserSessionInfo]
    public var isLoadingSessions: Bool
    public var revokingSessionIds: Set<String>
    public var isRevokingOtherSessions: Bool
    public var isChangePasswordOpen: Bool
    public var isChangingPassword: Bool
    public var twoFactorStatus: TwoFactorStatus?
    public var isLoadingTwoFactor: Bool
    public var isSecurityKeySupported: Bool
    public var isSubmittingTwoFactor: Bool
    public var pendingTotpSetup: TotpSetupData?
    public var isDisableTotpOpen: Bool
    public var isRegenerateRecoveryOpen: Bool
    public var generatedRecoveryCodes: [String]?
    public var isAddSecurityKeyOpen: Bool
    public var deletingSecurityKeyIds: Set<String>
    public var securityPolicy: SecurityPolicy?
    public var isUpdatingSecurityPolicy: Bool
    public var apiTokens: [ApiTokenInfo]
    public var isLoadingApiTokens: Bool
    public var isSubmittingApiToken: Bool
    public var isCreateApiTokenOpen: Bool
    public var createdApiToken: CreatedApiToken?
    public var pendingDeleteApiToken: ApiTokenInfo?
    public var deletingApiTokenIds: Set<String>
    public var rootFolders: [RootFolder]
    public var isLoadingRoots: Bool
    public var isSubmittingRoot: Bool
    public var updatingRootIds: Set<String>
    public var deletingRootIds: Set<String>
    public var newRootName: String
    public var newRootPath: String
    public var newRootReadOnly: Bool
    public var rootsError: UiError?
    public var pendingDeleteRoot: RootFolder?
    public var users: [UserAccount]
    public var invites: [UserInvite]
    public var isLoadingUsers: Bool
    public var isSubmittingUserAction: Bool
    public var isCreateUserOpen: Bool
    public var editingUser: UserAccount?
    public var resetPasswordUser: UserAccount?
    public var pendingResetTwoFactorUser: UserAccount?
    public var pendingDeleteUser: UserAccount?
    public var isCreateInviteOpen: Bool
    public var createdInvite: CreatedInvite?
    public var auditEvents: [AuditEvent]
    public var auditNextCursor: String?
    public var auditEventTypeFilter: String?
    public var isLoadingAudit: Bool
    public var isLoadingMoreAudit: Bool
    public var auditError: UiError?
    public var webhooks: [Webhook]
    public var isLoadingWebhooks: Bool
    public var isSubmittingWebhook: Bool
    public var testingWebhookIds: Set<String>
    public var togglingWebhookIds: Set<String>
    public var deletingWebhookIds: Set<String>
    public var isWebhookDialogOpen: Bool
    public var editingWebhook: Webhook?
    public var pendingDeleteWebhook: Webhook?
    public var storageStats: StorageStats?
    public var isLoadingStorage: Bool
    public var isCleaningStorage: Bool
    public var cleanupPurgeExpiredShares: Bool
    public var cleanupPurgeOrphanUploads: Bool
    public var cleanupClearThumbnailCache: Bool
    public var isStorageCleanupConfirmOpen: Bool
    public var storageError: UiError?
    public var isLogoutConfirmOpen: Bool
    public var isLoggingOut: Bool
    public var isPullToRefreshVisible: Bool

    public var isAdmin: Bool {
        currentUser?.role == .admin
    }

    public var availableSections: [SettingsSection] {
        availableSettingsSections(isAdmin: isAdmin)
    }

    public init(
        selectedSection: SettingsSection = .connection,
        isCompactDetailOpen: Bool = false,
        themeMode: ThemeMode = .system,
        currentUser: CurrentUser? = nil,
        sessions: [UserSessionInfo] = [],
        isLoadingSessions: Bool = false,
        revokingSessionIds: Set<String> = [],
        isRevokingOtherSessions: Bool = false,
        isChangePasswordOpen: Bool = false,
        isChangingPassword: Bool = false,
        twoFactorStatus: TwoFactorStatus? = nil,
        isLoadingTwoFactor: Bool = false,
        isSecurityKeySupported: Bool = false,
        isSubmittingTwoFactor: Bool = false,
        pendingTotpSetup: TotpSetupData? = nil,
        isDisableTotpOpen: Bool = false,
        isRegenerateRecoveryOpen: Bool = false,
        generatedRecoveryCodes: [String]? = nil,
        isAddSecurityKeyOpen: Bool = false,
        deletingSecurityKeyIds: Set<String> = [],
        securityPolicy: SecurityPolicy? = nil,
        isUpdatingSecurityPolicy: Bool = false,
        apiTokens: [ApiTokenInfo] = [],
        isLoadingApiTokens: Bool = false,
        isSubmittingApiToken: Bool = false,
        isCreateApiTokenOpen: Bool = false,
        createdApiToken: CreatedApiToken? = nil,
        pendingDeleteApiToken: ApiTokenInfo? = nil,
        deletingApiTokenIds: Set<String> = [],
        rootFolders: [RootFolder] = [],
        isLoadingRoots: Bool = false,
        isSubmittingRoot: Bool = false,
        updatingRootIds: Set<String> = [],
        deletingRootIds: Set<String> = [],
        newRootName: String = "",
        newRootPath: String = "",
        newRootReadOnly: Bool = false,
        rootsError: UiError? = nil,
        pendingDeleteRoot: RootFolder? = nil,
        users: [UserAccount] = [],
        invites: [UserInvite] = [],
        isLoadingUsers: Bool = false,
        isSubmittingUserAction: Bool = false,
        isCreateUserOpen: Bool = false,
        editingUser: UserAccount? = nil,
        resetPasswordUser: UserAccount? = nil,
        pendingResetTwoFactorUser: UserAccount? = nil,
        pendingDeleteUser: UserAccount? = nil,
        isCreateInviteOpen: Bool = false,
        createdInvite: CreatedInvite? = nil,
        auditEvents: [AuditEvent] = [],
        auditNextCursor: String? = nil,
        auditEventTypeFilter: String? = nil,
        isLoadingAudit: Bool = false,
        isLoadingMoreAudit: Bool = false,
        auditError: UiError? = nil,
        webhooks: [Webhook] = [],
        isLoadingWebhooks: Bool = false,
        isSubmittingWebhook: Bool = false,
        testingWebhookIds: Set<String> = [],
        togglingWebhookIds: Set<String> = [],
        deletingWebhookIds: Set<String> = [],
        isWebhookDialogOpen: Bool = false,
        editingWebhook: Webhook? = nil,
        pendingDeleteWebhook: Webhook? = nil,
        storageStats: StorageStats? = nil,
        isLoadingStorage: Bool = false,
        isCleaningStorage: Bool = false,
        cleanupPurgeExpiredShares: Bool = true,
        cleanupPurgeOrphanUploads: Bool = true,
        cleanupClearThumbnailCache: Bool = false,
        isStorageCleanupConfirmOpen: Bool = false,
        storageError: UiError? = nil,
        isLogoutConfirmOpen: Bool = false,
        isLoggingOut: Bool = false,
        isPullToRefreshVisible: Bool = false
    ) {
        self.selectedSection = selectedSection
        self.isCompactDetailOpen = isCompactDetailOpen
        self.themeMode = themeMode
        self.currentUser = currentUser
        self.sessions = sessions
        self.isLoadingSessions = isLoadingSessions
        self.revokingSessionIds = revokingSessionIds
        self.isRevokingOtherSessions = isRevokingOtherSessions
        self.isChangePasswordOpen = isChangePasswordOpen
        self.isChangingPassword = isChangingPassword
        self.twoFactorStatus = twoFactorStatus
        self.isLoadingTwoFactor = isLoadingTwoFactor
        self.isSecurityKeySupported = isSecurityKeySupported
        self.isSubmittingTwoFactor = isSubmittingTwoFactor
        self.pendingTotpSetup = pendingTotpSetup
        self.isDisableTotpOpen = isDisableTotpOpen
        self.isRegenerateRecoveryOpen = isRegenerateRecoveryOpen
        self.generatedRecoveryCodes = generatedRecoveryCodes
        self.isAddSecurityKeyOpen = isAddSecurityKeyOpen
        self.deletingSecurityKeyIds = deletingSecurityKeyIds
        self.securityPolicy = securityPolicy
        self.isUpdatingSecurityPolicy = isUpdatingSecurityPolicy
        self.apiTokens = apiTokens
        self.isLoadingApiTokens = isLoadingApiTokens
        self.isSubmittingApiToken = isSubmittingApiToken
        self.isCreateApiTokenOpen = isCreateApiTokenOpen
        self.createdApiToken = createdApiToken
        self.pendingDeleteApiToken = pendingDeleteApiToken
        self.deletingApiTokenIds = deletingApiTokenIds
        self.rootFolders = rootFolders
        self.isLoadingRoots = isLoadingRoots
        self.isSubmittingRoot = isSubmittingRoot
        self.updatingRootIds = updatingRootIds
        self.deletingRootIds = deletingRootIds
        self.newRootName = newRootName
        self.newRootPath = newRootPath
        self.newRootReadOnly = newRootReadOnly
        self.rootsError = rootsError
        self.pendingDeleteRoot = pendingDeleteRoot
        self.users = users
        self.invites = invites
        self.isLoadingUsers = isLoadingUsers
        self.isSubmittingUserAction = isSubmittingUserAction
        self.isCreateUserOpen = isCreateUserOpen
        self.editingUser = editingUser
        self.resetPasswordUser = resetPasswordUser
        self.pendingResetTwoFactorUser = pendingResetTwoFactorUser
        self.pendingDeleteUser = pendingDeleteUser
        self.isCreateInviteOpen = isCreateInviteOpen
        self.createdInvite = createdInvite
        self.auditEvents = auditEvents
        self.auditNextCursor = auditNextCursor
        self.auditEventTypeFilter = auditEventTypeFilter
        self.isLoadingAudit = isLoadingAudit
        self.isLoadingMoreAudit = isLoadingMoreAudit
        self.auditError = auditError
        self.webhooks = webhooks
        self.isLoadingWebhooks = isLoadingWebhooks
        self.isSubmittingWebhook = isSubmittingWebhook
        self.testingWebhookIds = testingWebhookIds
        self.togglingWebhookIds = togglingWebhookIds
        self.deletingWebhookIds = deletingWebhookIds
        self.isWebhookDialogOpen = isWebhookDialogOpen
        self.editingWebhook = editingWebhook
        self.pendingDeleteWebhook = pendingDeleteWebhook
        self.storageStats = storageStats
        self.isLoadingStorage = isLoadingStorage
        self.isCleaningStorage = isCleaningStorage
        self.cleanupPurgeExpiredShares = cleanupPurgeExpiredShares
        self.cleanupPurgeOrphanUploads = cleanupPurgeOrphanUploads
        self.cleanupClearThumbnailCache = cleanupClearThumbnailCache
        self.isStorageCleanupConfirmOpen = isStorageCleanupConfirmOpen
        self.storageError = storageError
        self.isLogoutConfirmOpen = isLogoutConfirmOpen
        self.isLoggingOut = isLoggingOut
        self.isPullToRefreshVisible = isPullToRefreshVisible
    }
}

/// One-off UI feedback events emitted by `SettingsViewModel`.
public enum SettingsUiEvent: Equatable, Sendable {
    case rootAdded
    case rootUpdated
    case rootDeleted
    case passwordChanged
    case sessionRevoked
    case otherSessionsRevoked
    case totpEnabled
    case totpDisabled
    case totpSecretCopied
    case recoveryCodesCopied
    case securityKeyAdded
    case securityKeyDeleted
    case securityPolicyUpdated
    case userCreated
    case userUpdated
    case userDeleted
    case userPasswordReset
    case userTwoFactorReset
    case inviteRevoked
    case inviteCopied
    case webhookCreated
    case webhookUpdated
    case webhookDeleted
    case webhookTestSucceeded(statusCode: Int?)
    case webhookTestFailed(statusCode: Int?, errorMessage: String?)
    case storageCleaned(freedBytes: Int64, removedItems: Int64)
    case apiTokenCreated
    case apiTokenRevoked
    case apiTokenSecretCopied
    case error(UiError)
}
