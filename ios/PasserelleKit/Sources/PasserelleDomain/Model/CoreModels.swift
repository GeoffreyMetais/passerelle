import Foundation

public enum UserRole: String, Equatable, Sendable, CaseIterable {
    case admin = "admin"
    case user = "user"

    public var isAdmin: Bool { self == .admin }

    public static func fromApiValue(_ raw: String) -> UserRole {
        switch raw.lowercased() {
        case "admin":
            return .admin
        default:
            return .user
        }
    }
}

public struct UserRootPermission: Equatable, Sendable {
    public let rootName: String
    public let canWrite: Bool

    public init(rootName: String, canWrite: Bool) {
        self.rootName = rootName
        self.canWrite = canWrite
    }
}

public struct UserSummary: Equatable, Sendable, Identifiable {
    public let id: String
    public let username: String
    public let role: UserRole

    public init(id: String, username: String, role: UserRole) {
        self.id = id
        self.username = username
        self.role = role
    }
}

public struct CurrentUser: Equatable, Sendable, Identifiable {
    public let id: String
    public let username: String
    public let role: UserRole
    public let rootPermissions: [UserRootPermission]
    public let createdAt: Date
    public let twoFactorEnabled: Bool
    public let totpEnabled: Bool
    public let securityKeyCount: Int
    public let recoveryCodesRemaining: Int
    public let requireTwoFactor: Bool
    public let twoFactorEnforced: Bool

    public init(
        id: String,
        username: String,
        role: UserRole,
        rootPermissions: [UserRootPermission],
        createdAt: Date,
        twoFactorEnabled: Bool = false,
        totpEnabled: Bool = false,
        securityKeyCount: Int = 0,
        recoveryCodesRemaining: Int = 0,
        requireTwoFactor: Bool = false,
        twoFactorEnforced: Bool = false
    ) {
        self.id = id
        self.username = username
        self.role = role
        self.rootPermissions = rootPermissions
        self.createdAt = createdAt
        self.twoFactorEnabled = twoFactorEnabled
        self.totpEnabled = totpEnabled
        self.securityKeyCount = securityKeyCount
        self.recoveryCodesRemaining = recoveryCodesRemaining
        self.requireTwoFactor = requireTwoFactor
        self.twoFactorEnforced = twoFactorEnforced
    }
}

public struct AuthStatus: Equatable, Sendable {
    public let needsSetup: Bool

    public init(needsSetup: Bool) {
        self.needsSetup = needsSetup
    }
}

public struct UserAccount: Equatable, Sendable, Identifiable {
    public let id: String
    public let username: String
    public let role: UserRole
    public let isActive: Bool
    public let rootPermissions: [UserRootPermission]
    public let createdAt: Date
    public let twoFactorEnabled: Bool
    public let requireTwoFactor: Bool

    public init(
        id: String,
        username: String,
        role: UserRole,
        isActive: Bool,
        rootPermissions: [UserRootPermission],
        createdAt: Date,
        twoFactorEnabled: Bool = false,
        requireTwoFactor: Bool = false
    ) {
        self.id = id
        self.username = username
        self.role = role
        self.isActive = isActive
        self.rootPermissions = rootPermissions
        self.createdAt = createdAt
        self.twoFactorEnabled = twoFactorEnabled
        self.requireTwoFactor = requireTwoFactor
    }
}

public struct UserInvite: Equatable, Sendable, Identifiable {
    public let id: String
    public let role: UserRole
    public let rootPermissions: [UserRootPermission]
    public let expiresAt: Date
    public let createdAt: Date

    public init(
        id: String,
        role: UserRole,
        rootPermissions: [UserRootPermission],
        expiresAt: Date,
        createdAt: Date
    ) {
        self.id = id
        self.role = role
        self.rootPermissions = rootPermissions
        self.expiresAt = expiresAt
        self.createdAt = createdAt
    }
}

public struct CreatedInvite: Equatable, Sendable, Identifiable {
    public let id: String
    public let token: String
    public let role: UserRole
    public let rootPermissions: [UserRootPermission]
    public let expiresAt: Date
    public let createdAt: Date

    public init(
        id: String,
        token: String,
        role: UserRole,
        rootPermissions: [UserRootPermission],
        expiresAt: Date,
        createdAt: Date
    ) {
        self.id = id
        self.token = token
        self.role = role
        self.rootPermissions = rootPermissions
        self.expiresAt = expiresAt
        self.createdAt = createdAt
    }
}

public struct InvitePreview: Equatable, Sendable {
    public let role: UserRole
    public let rootPermissions: [UserRootPermission]
    public let expiresAt: Date

    public init(
        role: UserRole,
        rootPermissions: [UserRootPermission],
        expiresAt: Date
    ) {
        self.role = role
        self.rootPermissions = rootPermissions
        self.expiresAt = expiresAt
    }
}

public struct UserSessionInfo: Equatable, Sendable, Identifiable {
    public let id: String
    public let deviceName: String
    public let createdAt: Date
    public let expiresAt: Date
    public let isCurrent: Bool

    public init(
        id: String,
        deviceName: String,
        createdAt: Date,
        expiresAt: Date,
        isCurrent: Bool
    ) {
        self.id = id
        self.deviceName = deviceName
        self.createdAt = createdAt
        self.expiresAt = expiresAt
        self.isCurrent = isCurrent
    }
}

public struct AuthSession: Equatable, Sendable {
    public let accessToken: String
    public let refreshToken: String
    public let expiresInSeconds: Int64
    public let publicBaseUrl: String
    public let user: UserSummary?

    public init(
        accessToken: String,
        refreshToken: String,
        expiresInSeconds: Int64,
        publicBaseUrl: String,
        user: UserSummary? = nil
    ) {
        self.accessToken = accessToken
        self.refreshToken = refreshToken
        self.expiresInSeconds = expiresInSeconds
        self.publicBaseUrl = publicBaseUrl
        self.user = user
    }
}

public enum SortOption: String, Equatable, Sendable, CaseIterable {
    case name = "name"
    case size = "size"
    case modifiedAt = "modifiedAt"
}

public enum SortDirection: String, Equatable, Sendable, CaseIterable {
    case asc = "asc"
    case desc = "desc"
}

public enum FileCategory: String, Equatable, Sendable, CaseIterable {
    case folder = "folder"
    case image = "image"
    case video = "video"
    case audio = "audio"
    case document = "document"
    case archive = "archive"
}

public struct Breadcrumb: Equatable, Sendable {
    public let name: String
    public let path: String

    public init(name: String, path: String) {
        self.name = name
        self.path = path
    }
}

public struct FileItem: Equatable, Sendable {
    public let name: String
    public let path: String
    public let isDirectory: Bool
    public let sizeBytes: Int64?
    public let modifiedAt: Date
    public let mimeType: String?
    public let hasThumbnail: Bool
    public let activeShareCount: Int
    public let isWritable: Bool

    public init(
        name: String,
        path: String,
        isDirectory: Bool,
        sizeBytes: Int64?,
        modifiedAt: Date,
        mimeType: String?,
        hasThumbnail: Bool,
        activeShareCount: Int,
        isWritable: Bool = true
    ) {
        self.name = name
        self.path = path
        self.isDirectory = isDirectory
        self.sizeBytes = sizeBytes
        self.modifiedAt = modifiedAt
        self.mimeType = mimeType
        self.hasThumbnail = hasThumbnail
        self.activeShareCount = activeShareCount
        self.isWritable = isWritable
    }
}

public struct DirectoryContent: Equatable, Sendable {
    public let currentPath: String
    public let parentPath: String?
    public let breadcrumbs: [Breadcrumb]
    public let entries: [FileItem]
    public let isWritable: Bool

    public init(
        currentPath: String,
        parentPath: String?,
        breadcrumbs: [Breadcrumb],
        entries: [FileItem],
        isWritable: Bool = true
    ) {
        self.currentPath = currentPath
        self.parentPath = parentPath
        self.breadcrumbs = breadcrumbs
        self.entries = entries
        self.isWritable = isWritable
    }
}

public struct FileRenameResult: Equatable, Sendable {
    public let entry: FileItem
    public let updatedShareCount: Int64

    public init(entry: FileItem, updatedShareCount: Int64) {
        self.entry = entry
        self.updatedShareCount = updatedShareCount
    }
}

public struct FileDeletePreview: Equatable, Sendable {
    public let affectedShareCount: Int64

    public init(affectedShareCount: Int64) {
        self.affectedShareCount = affectedShareCount
    }
}

public struct FileDeleteResult: Equatable, Sendable {
    public let deletedCount: Int64
    public let revokedShareCount: Int64

    public init(deletedCount: Int64, revokedShareCount: Int64) {
        self.deletedCount = deletedCount
        self.revokedShareCount = revokedShareCount
    }
}

public struct FileMoveResult: Equatable, Sendable {
    public let entries: [FileItem]
    public let updatedShareCount: Int64

    public init(entries: [FileItem], updatedShareCount: Int64) {
        self.entries = entries
        self.updatedShareCount = updatedShareCount
    }
}

public struct FileTextContent: Equatable, Sendable {
    public let path: String
    public let name: String
    public let content: String
    public let sizeBytes: Int64
    public let modifiedAt: Date
    public let isWritable: Bool

    public init(
        path: String,
        name: String,
        content: String,
        sizeBytes: Int64,
        modifiedAt: Date,
        isWritable: Bool
    ) {
        self.path = path
        self.name = name
        self.content = content
        self.sizeBytes = sizeBytes
        self.modifiedAt = modifiedAt
        self.isWritable = isWritable
    }
}

public struct UploadFilePayload: Equatable, Sendable {
    public let name: String
    public let mimeType: String?
    public let bytes: Data

    public init(name: String, mimeType: String?, bytes: Data) {
        self.name = name
        self.mimeType = mimeType
        self.bytes = bytes
    }
}

public struct UploadProgress: Equatable, Sendable {
    public let completedFiles: Int
    public let totalFiles: Int
    public let currentFileName: String
    public let bytesSent: Int64
    public let totalBytes: Int64

    public init(
        completedFiles: Int,
        totalFiles: Int,
        currentFileName: String,
        bytesSent: Int64 = 0,
        totalBytes: Int64 = 0
    ) {
        self.completedFiles = completedFiles
        self.totalFiles = totalFiles
        self.currentFileName = currentFileName
        self.bytesSent = bytesSent
        self.totalBytes = totalBytes
    }

    public var fraction: Double {
        if totalBytes > 0 {
            return min(max(Double(bytesSent) / Double(totalBytes), 0.0), 1.0)
        } else if totalFiles > 0 {
            return min(max(Double(completedFiles) / Double(totalFiles), 0.0), 1.0)
        } else {
            return 0.0
        }
    }
}

public struct SearchResult: Equatable, Sendable {
    public let query: String
    public let entries: [FileItem]
    public let totalCount: Int
    public let truncated: Bool

    public init(query: String, entries: [FileItem], totalCount: Int, truncated: Bool) {
        self.query = query
        self.entries = entries
        self.totalCount = totalCount
        self.truncated = truncated
    }
}

public enum ShareKind: String, Equatable, Sendable, CaseIterable {
    case file = "file"
    case uploadedFile = "uploadedFile"
    case text = "text"
    case collection = "collection"
}

public enum EncryptionMode: String, Equatable, Sendable, CaseIterable {
    case fragmentKey = "fragmentKey"
    case passphrase = "passphrase"
}

public struct ShareLink: Equatable, Sendable, Identifiable {
    public let id: String
    public let slug: String
    public let publicUrl: String
    public let directDownloadUrl: String
    public let targetName: String
    public let relativePath: String
    public let isDirectory: Bool
    public let kind: ShareKind
    public let allowFolderBrowse: Bool
    public let collectionItemCount: Int
    public let fileSizeBytes: Int64?
    public let mimeType: String?
    public let isMarkdown: Bool
    public let isEncrypted: Bool
    public let encryptionMode: EncryptionMode?
    public let encryptionIv: String?
    public let encryptionSalt: String?
    public let hasPassword: Bool
    public let expiresAt: Date?
    public let maxDownloads: Int?
    public let downloadCount: Int
    public let isRevoked: Bool
    public let isActive: Bool
    public let createdAt: Date
    public let lastAccessedAt: Date?
    public let createdByUsername: String?

    public init(
        id: String,
        slug: String,
        publicUrl: String,
        directDownloadUrl: String,
        targetName: String,
        relativePath: String,
        isDirectory: Bool,
        kind: ShareKind = .file,
        allowFolderBrowse: Bool = true,
        collectionItemCount: Int = 0,
        fileSizeBytes: Int64? = nil,
        mimeType: String? = nil,
        isMarkdown: Bool = false,
        isEncrypted: Bool = false,
        encryptionMode: EncryptionMode? = nil,
        encryptionIv: String? = nil,
        encryptionSalt: String? = nil,
        hasPassword: Bool,
        expiresAt: Date?,
        maxDownloads: Int?,
        downloadCount: Int,
        isRevoked: Bool,
        isActive: Bool,
        createdAt: Date,
        lastAccessedAt: Date?,
        createdByUsername: String? = nil
    ) {
        self.id = id
        self.slug = slug
        self.publicUrl = publicUrl
        self.directDownloadUrl = directDownloadUrl
        self.targetName = targetName
        self.relativePath = relativePath
        self.isDirectory = isDirectory
        self.kind = kind
        self.allowFolderBrowse = allowFolderBrowse
        self.collectionItemCount = collectionItemCount
        self.fileSizeBytes = fileSizeBytes
        self.mimeType = mimeType
        self.isMarkdown = isMarkdown
        self.isEncrypted = isEncrypted
        self.encryptionMode = encryptionMode
        self.encryptionIv = encryptionIv
        self.encryptionSalt = encryptionSalt
        self.hasPassword = hasPassword
        self.expiresAt = expiresAt
        self.maxDownloads = maxDownloads
        self.downloadCount = downloadCount
        self.isRevoked = isRevoked
        self.isActive = isActive
        self.createdAt = createdAt
        self.lastAccessedAt = lastAccessedAt
        self.createdByUsername = createdByUsername
    }
}

public typealias Share = ShareLink

public struct CreateShareParams: Equatable, Sendable {
    public let relativePath: String
    public let customSlug: String?
    public let password: String?
    public let expiresInSeconds: Int64?
    public let maxDownloads: Int?
    public let allowFolderBrowse: Bool

    public init(
        relativePath: String,
        customSlug: String? = nil,
        password: String? = nil,
        expiresInSeconds: Int64? = nil,
        maxDownloads: Int? = nil,
        allowFolderBrowse: Bool = true
    ) {
        self.relativePath = relativePath
        self.customSlug = customSlug
        self.password = password
        self.expiresInSeconds = expiresInSeconds
        self.maxDownloads = maxDownloads
        self.allowFolderBrowse = allowFolderBrowse
    }
}

public struct CreateCollectionShareParams: Equatable, Sendable {
    public let paths: [String]
    public let title: String?
    public let customSlug: String?
    public let password: String?
    public let expiresInSeconds: Int64?
    public let maxDownloads: Int?

    public init(
        paths: [String],
        title: String? = nil,
        customSlug: String? = nil,
        password: String? = nil,
        expiresInSeconds: Int64? = nil,
        maxDownloads: Int? = nil
    ) {
        self.paths = paths
        self.title = title
        self.customSlug = customSlug
        self.password = password
        self.expiresInSeconds = expiresInSeconds
        self.maxDownloads = maxDownloads
    }
}

public struct UpdateShareParams: Equatable, Sendable {
    public let id: String
    public let isRevoked: Bool?
    public let expiresAt: Date?
    public let clearExpiration: Bool
    public let maxDownloads: Int?
    public let clearMaxDownloads: Bool
    public let newPassword: String?
    public let clearPassword: Bool
    public let allowFolderBrowse: Bool?

    public init(
        id: String,
        isRevoked: Bool? = nil,
        expiresAt: Date? = nil,
        clearExpiration: Bool = false,
        maxDownloads: Int? = nil,
        clearMaxDownloads: Bool = false,
        newPassword: String? = nil,
        clearPassword: Bool = false,
        allowFolderBrowse: Bool? = nil
    ) {
        self.id = id
        self.isRevoked = isRevoked
        self.expiresAt = expiresAt
        self.clearExpiration = clearExpiration
        self.maxDownloads = maxDownloads
        self.clearMaxDownloads = clearMaxDownloads
        self.newPassword = newPassword
        self.clearPassword = clearPassword
        self.allowFolderBrowse = allowFolderBrowse
    }
}

public struct RootFolder: Equatable, Sendable, Identifiable {
    public let id: String?
    public let name: String
    public let path: String
    public let isStatic: Bool
    public let createdAt: Date?
    public let isReadOnly: Bool
    public let isOsReadOnly: Bool

    public init(
        id: String?,
        name: String,
        path: String,
        isStatic: Bool,
        createdAt: Date? = nil,
        isReadOnly: Bool = false,
        isOsReadOnly: Bool = false
    ) {
        self.id = id
        self.name = name
        self.path = path
        self.isStatic = isStatic
        self.createdAt = createdAt
        self.isReadOnly = isReadOnly
        self.isOsReadOnly = isOsReadOnly
    }
}
