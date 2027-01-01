import Foundation

internal struct FileRequestDto: Codable, Sendable {
    let id: String
    let slug: String
    let publicUrl: String
    let title: String
    let description: String?
    let destinationPath: String
    let hasPassword: Bool
    let expiresAt: String?
    let maxFiles: Int64?
    let uploadedFilesCount: Int64
    let maxFileSizeBytes: Int64?
    let maxTotalBytes: Int64?
    let uploadedTotalBytes: Int64
    let allowedExtensions: [String]
    let isRevoked: Bool
    let isActive: Bool
    let createdAt: String
    let lastUploadAt: String?
    let createdByUsername: String?

    enum CodingKeys: String, CodingKey {
        case id, slug, publicUrl, title, description, destinationPath, hasPassword
        case expiresAt, maxFiles, uploadedFilesCount, maxFileSizeBytes, maxTotalBytes
        case uploadedTotalBytes, allowedExtensions, isRevoked, isActive, createdAt
        case lastUploadAt, createdByUsername
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        slug = try container.decode(String.self, forKey: .slug)
        publicUrl = try container.decode(String.self, forKey: .publicUrl)
        title = try container.decode(String.self, forKey: .title)
        description = try container.decodeIfPresent(String.self, forKey: .description)
        destinationPath = try container.decode(String.self, forKey: .destinationPath)
        hasPassword = try container.decodeIfPresent(Bool.self, forKey: .hasPassword) ?? false
        expiresAt = try container.decodeIfPresent(String.self, forKey: .expiresAt)
        maxFiles = try container.decodeIfPresent(Int64.self, forKey: .maxFiles)
        uploadedFilesCount = try container.decodeIfPresent(Int64.self, forKey: .uploadedFilesCount) ?? 0
        maxFileSizeBytes = try container.decodeIfPresent(Int64.self, forKey: .maxFileSizeBytes)
        maxTotalBytes = try container.decodeIfPresent(Int64.self, forKey: .maxTotalBytes)
        uploadedTotalBytes = try container.decodeIfPresent(Int64.self, forKey: .uploadedTotalBytes) ?? 0
        allowedExtensions = try container.decodeIfPresent([String].self, forKey: .allowedExtensions) ?? []
        isRevoked = try container.decodeIfPresent(Bool.self, forKey: .isRevoked) ?? false
        isActive = try container.decodeIfPresent(Bool.self, forKey: .isActive) ?? true
        createdAt = try container.decode(String.self, forKey: .createdAt)
        lastUploadAt = try container.decodeIfPresent(String.self, forKey: .lastUploadAt)
        createdByUsername = try container.decodeIfPresent(String.self, forKey: .createdByUsername)
    }
}

internal struct CreateFileRequestBodyDto: Codable, Sendable {
    let destinationPath: String
    let title: String
    let description: String?
    let customSlug: String?
    let password: String?
    let expiresInSeconds: Int64?
    let maxFiles: Int64?
    let maxFileSizeBytes: Int64?
    let maxTotalBytes: Int64?
    let allowedExtensions: [String]?
}

internal struct UpdateFileRequestBodyDto: Codable, Sendable {
    let title: String?
    let description: String?
    let clearDescription: Bool
    let isRevoked: Bool?
    let expiresAt: String?
    let clearExpiration: Bool
    let maxFiles: Int64?
    let clearMaxFiles: Bool
    let maxFileSizeBytes: Int64?
    let clearMaxFileSizeBytes: Bool
    let maxTotalBytes: Int64?
    let clearMaxTotalBytes: Bool
    let allowedExtensions: [String]?
    let clearAllowedExtensions: Bool
    let newPassword: String?
    let clearPassword: Bool
}
