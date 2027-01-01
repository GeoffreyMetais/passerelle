import Foundation

internal struct ApiErrorDto: Codable, Sendable {
    let code: String
    let message: String
}

internal struct LoginRequestDto: Codable, Sendable {
    let username: String
    let password: String
    let deviceName: String
}

internal struct RefreshRequestDto: Codable, Sendable {
    let refreshToken: String
}

internal struct AuthStatusDto: Codable, Sendable {
    let needsSetup: Bool
}

internal struct UserSummaryDto: Codable, Sendable {
    let id: String
    let username: String
    let role: String
}

internal struct UserRootPermissionDto: Codable, Sendable {
    let rootName: String
    let canWrite: Bool
}

internal struct CurrentUserDto: Codable, Sendable {
    let id: String
    let username: String
    let role: String
    let rootPermissions: [UserRootPermissionDto]
    let twoFactorEnabled: Bool
    let totpEnabled: Bool
    let securityKeyCount: Int
    let recoveryCodesRemaining: Int
    let requireTwoFactor: Bool
    let twoFactorEnforced: Bool
    let createdAt: String

    enum CodingKeys: String, CodingKey {
        case id, username, role, rootPermissions, twoFactorEnabled, totpEnabled
        case securityKeyCount, recoveryCodesRemaining, requireTwoFactor, twoFactorEnforced, createdAt
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        username = try container.decode(String.self, forKey: .username)
        role = try container.decode(String.self, forKey: .role)
        rootPermissions = try container.decodeIfPresent([UserRootPermissionDto].self, forKey: .rootPermissions) ?? []
        twoFactorEnabled = try container.decodeIfPresent(Bool.self, forKey: .twoFactorEnabled) ?? false
        totpEnabled = try container.decodeIfPresent(Bool.self, forKey: .totpEnabled) ?? false
        securityKeyCount = try container.decodeIfPresent(Int.self, forKey: .securityKeyCount) ?? 0
        recoveryCodesRemaining = try container.decodeIfPresent(Int.self, forKey: .recoveryCodesRemaining) ?? 0
        requireTwoFactor = try container.decodeIfPresent(Bool.self, forKey: .requireTwoFactor) ?? false
        twoFactorEnforced = try container.decodeIfPresent(Bool.self, forKey: .twoFactorEnforced) ?? false
        createdAt = try container.decode(String.self, forKey: .createdAt)
    }
}

internal struct ChangePasswordRequestDto: Codable, Sendable {
    let currentPassword: String
    let newPassword: String
}

internal struct SessionDto: Codable, Sendable {
    let id: String
    let deviceName: String
    let createdAt: String
    let expiresAt: String
    let isCurrent: Bool
}

internal struct SessionsResponseDto: Codable, Sendable {
    let sessions: [SessionDto]
}

internal struct InvitePreviewDto: Codable, Sendable {
    let role: String
    let rootPermissions: [UserRootPermissionDto]
    let expiresAt: String

    enum CodingKeys: String, CodingKey {
        case role, rootPermissions, expiresAt
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        role = try container.decode(String.self, forKey: .role)
        rootPermissions = try container.decodeIfPresent([UserRootPermissionDto].self, forKey: .rootPermissions) ?? []
        expiresAt = try container.decode(String.self, forKey: .expiresAt)
    }
}

internal struct UserAccountDto: Codable, Sendable {
    let id: String
    let username: String
    let role: String
    let isActive: Bool
    let twoFactorEnabled: Bool
    let requireTwoFactor: Bool
    let rootPermissions: [UserRootPermissionDto]
    let createdAt: String

    enum CodingKeys: String, CodingKey {
        case id, username, role, isActive, twoFactorEnabled, requireTwoFactor, rootPermissions, createdAt
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        username = try container.decode(String.self, forKey: .username)
        role = try container.decode(String.self, forKey: .role)
        isActive = try container.decode(Bool.self, forKey: .isActive)
        twoFactorEnabled = try container.decodeIfPresent(Bool.self, forKey: .twoFactorEnabled) ?? false
        requireTwoFactor = try container.decodeIfPresent(Bool.self, forKey: .requireTwoFactor) ?? false
        rootPermissions = try container.decodeIfPresent([UserRootPermissionDto].self, forKey: .rootPermissions) ?? []
        createdAt = try container.decode(String.self, forKey: .createdAt)
    }
}

internal struct UsersResponseDto: Codable, Sendable {
    let users: [UserAccountDto]
}

internal struct CreateUserRequestDto: Codable, Sendable {
    let username: String
    let password: String
    let role: String
    let requireTwoFactor: Bool
    let rootPermissions: [UserRootPermissionDto]
}

internal struct UpdateUserRequestDto: Codable, Sendable {
    let role: String?
    let isActive: Bool?
    let requireTwoFactor: Bool?
    let rootPermissions: [UserRootPermissionDto]?
}

internal struct ResetPasswordRequestDto: Codable, Sendable {
    let newPassword: String
}

internal struct InviteDto: Codable, Sendable {
    let id: String
    let role: String
    let rootPermissions: [UserRootPermissionDto]
    let expiresAt: String
    let createdAt: String

    enum CodingKeys: String, CodingKey {
        case id, role, rootPermissions, expiresAt, createdAt
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        role = try container.decode(String.self, forKey: .role)
        rootPermissions = try container.decodeIfPresent([UserRootPermissionDto].self, forKey: .rootPermissions) ?? []
        expiresAt = try container.decode(String.self, forKey: .expiresAt)
        createdAt = try container.decode(String.self, forKey: .createdAt)
    }
}

internal struct InvitesResponseDto: Codable, Sendable {
    let invites: [InviteDto]
}

internal struct CreateInviteRequestDto: Codable, Sendable {
    let role: String
    let rootPermissions: [UserRootPermissionDto]
    let expiresInSeconds: Int64?
}

internal struct CreatedInviteDto: Codable, Sendable {
    let id: String
    let token: String
    let role: String
    let rootPermissions: [UserRootPermissionDto]
    let expiresAt: String
    let createdAt: String

    enum CodingKeys: String, CodingKey {
        case id, token, role, rootPermissions, expiresAt, createdAt
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        token = try container.decode(String.self, forKey: .token)
        role = try container.decode(String.self, forKey: .role)
        rootPermissions = try container.decodeIfPresent([UserRootPermissionDto].self, forKey: .rootPermissions) ?? []
        expiresAt = try container.decode(String.self, forKey: .expiresAt)
        createdAt = try container.decode(String.self, forKey: .createdAt)
    }
}

internal struct AuthSessionDto: Codable, Sendable {
    let accessToken: String
    let refreshToken: String
    let expiresInSeconds: Int64
    let publicBaseUrl: String
    let user: UserSummaryDto?
}

internal struct BreadcrumbDto: Codable, Sendable {
    let name: String
    let path: String
}

internal struct FileItemDto: Codable, Sendable {
    let name: String
    let path: String
    let isDirectory: Bool
    let sizeBytes: Int64?
    let modifiedAt: String
    let mimeType: String?
    let hasThumbnail: Bool
    let activeShareCount: Int
    let isWritable: Bool

    enum CodingKeys: String, CodingKey {
        case name, path, isDirectory, sizeBytes, modifiedAt, mimeType, hasThumbnail, activeShareCount, isWritable
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        name = try container.decode(String.self, forKey: .name)
        path = try container.decode(String.self, forKey: .path)
        isDirectory = try container.decode(Bool.self, forKey: .isDirectory)
        sizeBytes = try container.decodeIfPresent(Int64.self, forKey: .sizeBytes)
        modifiedAt = try container.decode(String.self, forKey: .modifiedAt)
        mimeType = try container.decodeIfPresent(String.self, forKey: .mimeType)
        hasThumbnail = try container.decode(Bool.self, forKey: .hasThumbnail)
        activeShareCount = try container.decode(Int.self, forKey: .activeShareCount)
        isWritable = try container.decodeIfPresent(Bool.self, forKey: .isWritable) ?? true
    }
}

internal struct DirectoryContentDto: Codable, Sendable {
    let currentPath: String
    let parentPath: String?
    let isWritable: Bool
    let breadcrumbs: [BreadcrumbDto]
    let entries: [FileItemDto]

    enum CodingKeys: String, CodingKey {
        case currentPath, parentPath, isWritable, breadcrumbs, entries
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        currentPath = try container.decode(String.self, forKey: .currentPath)
        parentPath = try container.decodeIfPresent(String.self, forKey: .parentPath)
        isWritable = try container.decodeIfPresent(Bool.self, forKey: .isWritable) ?? true
        breadcrumbs = try container.decode([BreadcrumbDto].self, forKey: .breadcrumbs)
        entries = try container.decode([FileItemDto].self, forKey: .entries)
    }
}

internal struct RenameFileRequestDto: Codable, Sendable {
    let path: String
    let newName: String
    let overwrite: Bool
}

internal struct FileRenameResultDto: Codable, Sendable {
    let entry: FileItemDto
    let updatedShareCount: Int64
}

internal struct FilePathsRequestDto: Codable, Sendable {
    let paths: [String]
}

internal struct FileDeletePreviewDto: Codable, Sendable {
    let affectedShareCount: Int64
}

internal struct FileDeleteResultDto: Codable, Sendable {
    let deletedCount: Int64
    let revokedShareCount: Int64
}

internal struct TransferFilesRequestDto: Codable, Sendable {
    let paths: [String]
    let destinationDir: String
    let overwrite: Bool
}

internal struct FileCopyResultDto: Codable, Sendable {
    let entries: [FileItemDto]
}

internal struct FileMoveResultDto: Codable, Sendable {
    let entries: [FileItemDto]
    let updatedShareCount: Int64
}

internal struct CreateDirectoryRequestDto: Codable, Sendable {
    let parentPath: String
    let name: String
}

internal struct SingleEntryResponseDto: Codable, Sendable {
    let entry: FileItemDto
}

internal struct UploadFilesResponseDto: Codable, Sendable {
    let entries: [FileItemDto]
}

internal struct FileTextContentDto: Codable, Sendable {
    let path: String
    let name: String
    let content: String
    let sizeBytes: Int64
    let modifiedAt: String
    let isWritable: Bool

    enum CodingKeys: String, CodingKey {
        case path, name, content, sizeBytes, modifiedAt, isWritable
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        path = try container.decode(String.self, forKey: .path)
        name = try container.decode(String.self, forKey: .name)
        content = try container.decode(String.self, forKey: .content)
        sizeBytes = try container.decode(Int64.self, forKey: .sizeBytes)
        modifiedAt = try container.decode(String.self, forKey: .modifiedAt)
        isWritable = try container.decodeIfPresent(Bool.self, forKey: .isWritable) ?? true
    }
}

internal struct WriteTextFileRequestDto: Codable, Sendable {
    let path: String
    let content: String
    let expectedModifiedAt: String?
}

internal struct SearchResponseDto: Codable, Sendable {
    let query: String
    let results: [FileItemDto]
    let totalCount: Int
    let truncated: Bool

    enum CodingKeys: String, CodingKey {
        case query, results, totalCount, truncated
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        query = try container.decode(String.self, forKey: .query)
        let decodedResults = try container.decode([FileItemDto].self, forKey: .results)
        results = decodedResults
        totalCount = try container.decodeIfPresent(Int.self, forKey: .totalCount) ?? decodedResults.count
        truncated = try container.decodeIfPresent(Bool.self, forKey: .truncated) ?? false
    }
}

internal struct DownloadTicketRequestDto: Codable, Sendable {
    let path: String
}

internal struct DownloadTicketResponseDto: Codable, Sendable {
    let ticket: String
    let expiresInSeconds: Int64
}

internal struct ShareDto: Codable, Sendable {
    let id: String
    let slug: String
    let publicUrl: String
    let directDownloadUrl: String
    let targetName: String
    let relativePath: String
    let isDirectory: Bool
    let kind: String
    let allowFolderBrowse: Bool
    let collectionItemCount: Int
    let fileSizeBytes: Int64?
    let mimeType: String?
    let isMarkdown: Bool
    let isEncrypted: Bool
    let encryptionMode: String?
    let encryptionIv: String?
    let encryptionSalt: String?
    let hasPassword: Bool
    let expiresAt: String?
    let maxDownloads: Int?
    let downloadCount: Int
    let isRevoked: Bool
    let isActive: Bool
    let createdAt: String
    let lastAccessedAt: String?
    let createdByUsername: String?

    enum CodingKeys: String, CodingKey {
        case id, slug, publicUrl, directDownloadUrl, targetName, relativePath, isDirectory
        case kind, allowFolderBrowse, collectionItemCount, fileSizeBytes, mimeType
        case isMarkdown, isEncrypted, encryptionMode, encryptionIv, encryptionSalt
        case hasPassword, expiresAt, maxDownloads, downloadCount, isRevoked, isActive
        case createdAt, lastAccessedAt, createdByUsername
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        slug = try container.decode(String.self, forKey: .slug)
        publicUrl = try container.decode(String.self, forKey: .publicUrl)
        directDownloadUrl = try container.decode(String.self, forKey: .directDownloadUrl)
        targetName = try container.decode(String.self, forKey: .targetName)
        relativePath = try container.decode(String.self, forKey: .relativePath)
        isDirectory = try container.decode(Bool.self, forKey: .isDirectory)
        kind = try container.decodeIfPresent(String.self, forKey: .kind) ?? "file"
        allowFolderBrowse = try container.decodeIfPresent(Bool.self, forKey: .allowFolderBrowse) ?? true
        collectionItemCount = try container.decodeIfPresent(Int.self, forKey: .collectionItemCount) ?? 0
        fileSizeBytes = try container.decodeIfPresent(Int64.self, forKey: .fileSizeBytes)
        mimeType = try container.decodeIfPresent(String.self, forKey: .mimeType)
        isMarkdown = try container.decodeIfPresent(Bool.self, forKey: .isMarkdown) ?? false
        isEncrypted = try container.decodeIfPresent(Bool.self, forKey: .isEncrypted) ?? false
        encryptionMode = try container.decodeIfPresent(String.self, forKey: .encryptionMode)
        encryptionIv = try container.decodeIfPresent(String.self, forKey: .encryptionIv)
        encryptionSalt = try container.decodeIfPresent(String.self, forKey: .encryptionSalt)
        hasPassword = try container.decode(Bool.self, forKey: .hasPassword)
        expiresAt = try container.decodeIfPresent(String.self, forKey: .expiresAt)
        maxDownloads = try container.decodeIfPresent(Int.self, forKey: .maxDownloads)
        downloadCount = try container.decode(Int.self, forKey: .downloadCount)
        isRevoked = try container.decode(Bool.self, forKey: .isRevoked)
        isActive = try container.decode(Bool.self, forKey: .isActive)
        createdAt = try container.decode(String.self, forKey: .createdAt)
        lastAccessedAt = try container.decodeIfPresent(String.self, forKey: .lastAccessedAt)
        createdByUsername = try container.decodeIfPresent(String.self, forKey: .createdByUsername)
    }
}

internal struct SharesResponseDto: Codable, Sendable {
    let shares: [ShareDto]
}

internal struct CreateShareRequestDto: Codable, Sendable {
    let relativePath: String
    let customSlug: String?
    let password: String?
    let expiresInSeconds: Int64?
    let maxDownloads: Int?
    let allowFolderBrowse: Bool
}

internal struct CreateCollectionShareRequestDto: Codable, Sendable {
    let paths: [String]
    let title: String?
    let customSlug: String?
    let password: String?
    let expiresInSeconds: Int64?
    let maxDownloads: Int?
}

internal struct CreateTextShareRequestDto: Codable, Sendable {
    let content: String
    let title: String?
    let isMarkdown: Bool
    let isEncrypted: Bool
    let encryptionMode: String?
    let encryptionIv: String?
    let encryptionSalt: String?
    let customSlug: String?
    let password: String?
    let expiresInSeconds: Int64?
    let maxDownloads: Int64?
}

internal struct UpdateShareRequestDto: Codable, Sendable {
    let isRevoked: Bool?
    let expiresAt: String?
    let clearExpiration: Bool
    let maxDownloads: Int?
    let clearMaxDownloads: Bool
    let newPassword: String?
    let clearPassword: Bool
    let allowFolderBrowse: Bool?
}

internal struct RootFolderDto: Codable, Sendable {
    let id: String?
    let name: String
    let path: String
    let isStatic: Bool
    let isReadOnly: Bool
    let isOsReadOnly: Bool
    let createdAt: String?

    enum CodingKeys: String, CodingKey {
        case id, name, path, isStatic, isReadOnly, isOsReadOnly, createdAt
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decodeIfPresent(String.self, forKey: .id)
        name = try container.decode(String.self, forKey: .name)
        path = try container.decode(String.self, forKey: .path)
        isStatic = try container.decode(Bool.self, forKey: .isStatic)
        isReadOnly = try container.decodeIfPresent(Bool.self, forKey: .isReadOnly) ?? false
        isOsReadOnly = try container.decodeIfPresent(Bool.self, forKey: .isOsReadOnly) ?? false
        createdAt = try container.decodeIfPresent(String.self, forKey: .createdAt)
    }
}

internal struct RootFoldersResponseDto: Codable, Sendable {
    let roots: [RootFolderDto]
}

internal struct CreateRootFolderRequestDto: Codable, Sendable {
    let name: String?
    let path: String
    let isReadOnly: Bool
}

internal struct UpdateRootFolderRequestDto: Codable, Sendable {
    let isReadOnly: Bool
}
