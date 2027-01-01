import Foundation

public struct FileRequest: Equatable, Sendable, Identifiable {
    public let id: String
    public let slug: String
    public let publicUrl: String
    public let title: String
    public let description: String?
    public let destinationPath: String
    public let hasPassword: Bool
    public let expiresAt: Date?
    public let maxFiles: Int64?
    public let uploadedFilesCount: Int64
    public let maxFileSizeBytes: Int64?
    public let maxTotalBytes: Int64?
    public let uploadedTotalBytes: Int64
    public let allowedExtensions: [String]
    public let isRevoked: Bool
    public let isActive: Bool
    public let createdAt: Date
    public let lastUploadAt: Date?
    public let createdByUsername: String?

    public init(
        id: String,
        slug: String,
        publicUrl: String,
        title: String,
        description: String? = nil,
        destinationPath: String,
        hasPassword: Bool = false,
        expiresAt: Date? = nil,
        maxFiles: Int64? = nil,
        uploadedFilesCount: Int64 = 0,
        maxFileSizeBytes: Int64? = nil,
        maxTotalBytes: Int64? = nil,
        uploadedTotalBytes: Int64 = 0,
        allowedExtensions: [String] = [],
        isRevoked: Bool = false,
        isActive: Bool = true,
        createdAt: Date,
        lastUploadAt: Date? = nil,
        createdByUsername: String? = nil
    ) {
        self.id = id
        self.slug = slug
        self.publicUrl = publicUrl
        self.title = title
        self.description = description
        self.destinationPath = destinationPath
        self.hasPassword = hasPassword
        self.expiresAt = expiresAt
        self.maxFiles = maxFiles
        self.uploadedFilesCount = uploadedFilesCount
        self.maxFileSizeBytes = maxFileSizeBytes
        self.maxTotalBytes = maxTotalBytes
        self.uploadedTotalBytes = uploadedTotalBytes
        self.allowedExtensions = allowedExtensions
        self.isRevoked = isRevoked
        self.isActive = isActive
        self.createdAt = createdAt
        self.lastUploadAt = lastUploadAt
        self.createdByUsername = createdByUsername
    }
}

public struct CreateFileRequestParams: Equatable, Sendable {
    public let destinationPath: String
    public let title: String
    public let description: String?
    public let customSlug: String?
    public let password: String?
    public let expiresInSeconds: Int64?
    public let maxFiles: Int64?
    public let maxFileSizeBytes: Int64?
    public let maxTotalBytes: Int64?
    public let allowedExtensions: [String]

    public init(
        destinationPath: String,
        title: String,
        description: String? = nil,
        customSlug: String? = nil,
        password: String? = nil,
        expiresInSeconds: Int64? = nil,
        maxFiles: Int64? = nil,
        maxFileSizeBytes: Int64? = nil,
        maxTotalBytes: Int64? = nil,
        allowedExtensions: [String] = []
    ) {
        self.destinationPath = destinationPath
        self.title = title
        self.description = description
        self.customSlug = customSlug
        self.password = password
        self.expiresInSeconds = expiresInSeconds
        self.maxFiles = maxFiles
        self.maxFileSizeBytes = maxFileSizeBytes
        self.maxTotalBytes = maxTotalBytes
        self.allowedExtensions = allowedExtensions
    }
}

public struct UpdateFileRequestParams: Equatable, Sendable {
    public let id: String
    public let title: String?
    public let description: String?
    public let clearDescription: Bool
    public let isRevoked: Bool?
    public let expiresAt: Date?
    public let clearExpiration: Bool
    public let maxFiles: Int64?
    public let clearMaxFiles: Bool
    public let maxFileSizeBytes: Int64?
    public let clearMaxFileSizeBytes: Bool
    public let maxTotalBytes: Int64?
    public let clearMaxTotalBytes: Bool
    public let allowedExtensions: [String]?
    public let clearAllowedExtensions: Bool
    public let newPassword: String?
    public let clearPassword: Bool

    public init(
        id: String,
        title: String? = nil,
        description: String? = nil,
        clearDescription: Bool = false,
        isRevoked: Bool? = nil,
        expiresAt: Date? = nil,
        clearExpiration: Bool = false,
        maxFiles: Int64? = nil,
        clearMaxFiles: Bool = false,
        maxFileSizeBytes: Int64? = nil,
        clearMaxFileSizeBytes: Bool = false,
        maxTotalBytes: Int64? = nil,
        clearMaxTotalBytes: Bool = false,
        allowedExtensions: [String]? = nil,
        clearAllowedExtensions: Bool = false,
        newPassword: String? = nil,
        clearPassword: Bool = false
    ) {
        self.id = id
        self.title = title
        self.description = description
        self.clearDescription = clearDescription
        self.isRevoked = isRevoked
        self.expiresAt = expiresAt
        self.clearExpiration = clearExpiration
        self.maxFiles = maxFiles
        self.clearMaxFiles = clearMaxFiles
        self.maxFileSizeBytes = maxFileSizeBytes
        self.clearMaxFileSizeBytes = clearMaxFileSizeBytes
        self.maxTotalBytes = maxTotalBytes
        self.clearMaxTotalBytes = clearMaxTotalBytes
        self.allowedExtensions = allowedExtensions
        self.clearAllowedExtensions = clearAllowedExtensions
        self.newPassword = newPassword
        self.clearPassword = clearPassword
    }
}
