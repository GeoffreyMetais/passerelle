import Foundation

enum ShareValidation {
    static let reservedSlugs: Set<String> = [
        "api", "d", "r", "health", "assets", "robots.txt", "favicon.ico",
    ]

    static func isValidSlugFormat(_ slug: String) -> Bool {
        let count = slug.count
        guard count >= 3 && count <= 64 else {
            return false
        }
        return slug.unicodeScalars.allSatisfy { scalar in
            (scalar.value >= 48 && scalar.value <= 57) // 0-9
                || (scalar.value >= 65 && scalar.value <= 90) // A-Z
                || (scalar.value >= 97 && scalar.value <= 122) // a-z
                || scalar == "_"
                || scalar == "-"
        }
    }

    static func validateFields(
        customSlug: String?,
        expiresInSeconds: Int64?,
        maxDownloads: Int64?
    ) -> Result<String?, AppError> {
        let trimmedSlug = customSlug?.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedSlug = (trimmedSlug?.isEmpty == false) ? trimmedSlug : nil
        if let normalizedSlug {
            if reservedSlugs.contains(normalizedSlug.lowercased()) {
                return .failure(.reservedSlug)
            }
            if !isValidSlugFormat(normalizedSlug) {
                return .failure(.invalidSlugFormat)
            }
        }
        if let expiresInSeconds, expiresInSeconds <= 0 {
            return .failure(.validationError(field: "expiresInSeconds", reason: "Must be positive"))
        }
        if let maxDownloads, maxDownloads <= 0 {
            return .failure(.validationError(field: "maxDownloads", reason: "Must be positive"))
        }
        return .success(normalizedSlug)
    }
}

public struct CreateShareUseCase: Sendable {
    public static let reservedSlugs: Set<String> = ShareValidation.reservedSlugs

    private let shareRepository: ShareRepository

    public init(shareRepository: ShareRepository) {
        self.shareRepository = shareRepository
    }

    public func callAsFunction(_ params: CreateShareParams) async -> Resource<ShareLink> {
        let normalizedPath = PathNormalizer.normalize(params.relativePath)
        let normalizedSlug: String?
        switch ShareValidation.validateFields(
            customSlug: params.customSlug,
            expiresInSeconds: params.expiresInSeconds,
            maxDownloads: params.maxDownloads.map { Int64($0) }
        ) {
        case .failure(let error):
            return .error(error)
        case .success(let slug):
            normalizedSlug = slug
        }
        let normalizedPassword = (params.password?.isEmpty == false) ? params.password : nil
        return await shareRepository.createShare(
            params: CreateShareParams(
                relativePath: normalizedPath,
                customSlug: normalizedSlug,
                password: normalizedPassword,
                expiresInSeconds: params.expiresInSeconds,
                maxDownloads: params.maxDownloads,
                allowFolderBrowse: params.allowFolderBrowse
            )
        )
    }
}

public struct CreateCollectionShareUseCase: Sendable {
    private let shareRepository: ShareRepository

    public init(shareRepository: ShareRepository) {
        self.shareRepository = shareRepository
    }

    public func callAsFunction(_ params: CreateCollectionShareParams) async -> Resource<ShareLink> {
        var seen = Set<String>()
        var normalizedPaths: [String] = []
        for rawPath in params.paths {
            let normalized = PathNormalizer.normalize(rawPath)
            if !normalized.isEmpty && seen.insert(normalized).inserted {
                normalizedPaths.append(normalized)
            }
        }
        if normalizedPaths.isEmpty {
            return .error(.validationError(field: "paths", reason: "Select at least one item"))
        }

        let normalizedSlug: String?
        switch ShareValidation.validateFields(
            customSlug: params.customSlug,
            expiresInSeconds: params.expiresInSeconds,
            maxDownloads: params.maxDownloads.map { Int64($0) }
        ) {
        case .failure(let error):
            return .error(error)
        case .success(let slug):
            normalizedSlug = slug
        }

        let trimmedTitle = params.title?.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedTitle = (trimmedTitle?.isEmpty == false) ? trimmedTitle : nil
        let normalizedPassword = (params.password?.isEmpty == false) ? params.password : nil
        return await shareRepository.createCollectionShare(
            params: CreateCollectionShareParams(
                paths: normalizedPaths,
                title: normalizedTitle,
                customSlug: normalizedSlug,
                password: normalizedPassword,
                expiresInSeconds: params.expiresInSeconds,
                maxDownloads: params.maxDownloads
            )
        )
    }
}

public struct CreateTextShareUseCase: Sendable {
    private let shareRepository: ShareRepository

    public init(shareRepository: ShareRepository) {
        self.shareRepository = shareRepository
    }

    public func callAsFunction(
        content: String,
        title: String? = nil,
        isMarkdown: Bool = false,
        isEncrypted: Bool = false,
        encryptionMode: EncryptionMode? = nil,
        encryptionIv: String? = nil,
        encryptionSalt: String? = nil,
        customSlug: String? = nil,
        password: String? = nil,
        expiresInSeconds: Int64? = nil,
        maxDownloads: Int64? = nil
    ) async -> Resource<Share> {
        if content.utf8.count > 1024 * 1024 {
            return .error(.payloadTooLarge)
        }
        let normalizedSlug: String?
        switch ShareValidation.validateFields(
            customSlug: customSlug,
            expiresInSeconds: expiresInSeconds,
            maxDownloads: maxDownloads
        ) {
        case .failure(let error):
            return .error(error)
        case .success(let slug):
            normalizedSlug = slug
        }
        let trimmedTitle = title?.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedTitle = (trimmedTitle?.isEmpty == false) ? trimmedTitle : nil
        let normalizedPassword = (password?.isEmpty == false) ? password : nil
        return await shareRepository.createTextShare(
            content: content,
            title: normalizedTitle,
            isMarkdown: isMarkdown,
            isEncrypted: isEncrypted,
            encryptionMode: encryptionMode,
            encryptionIv: encryptionIv,
            encryptionSalt: encryptionSalt,
            customSlug: normalizedSlug,
            password: normalizedPassword,
            expiresInSeconds: expiresInSeconds,
            maxDownloads: maxDownloads
        )
    }
}

public struct UploadAndShareFileUseCase: Sendable {
    private let shareRepository: ShareRepository

    public init(shareRepository: ShareRepository) {
        self.shareRepository = shareRepository
    }

    public func callAsFunction(
        fileName: String,
        mimeType: String? = nil,
        fileBytes: Data,
        customSlug: String? = nil,
        password: String? = nil,
        expiresInSeconds: Int64? = nil,
        maxDownloads: Int64? = nil
    ) async -> Resource<Share> {
        let trimmedFileName = fileName.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedFileName.isEmpty {
            return .error(.validationError(field: "fileName", reason: "File name is required"))
        }
        if Int64(fileBytes.count) > 1024 * 1024 * 1024 {
            return .error(.payloadTooLarge)
        }
        let normalizedSlug: String?
        switch ShareValidation.validateFields(
            customSlug: customSlug,
            expiresInSeconds: expiresInSeconds,
            maxDownloads: maxDownloads
        ) {
        case .failure(let error):
            return .error(error)
        case .success(let slug):
            normalizedSlug = slug
        }
        let trimmedMime = mimeType?.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedMime = (trimmedMime?.isEmpty == false) ? trimmedMime : nil
        let normalizedPassword = (password?.isEmpty == false) ? password : nil
        return await shareRepository.uploadAndShareFile(
            fileName: trimmedFileName,
            mimeType: normalizedMime,
            fileBytes: fileBytes,
            customSlug: normalizedSlug,
            password: normalizedPassword,
            expiresInSeconds: expiresInSeconds,
            maxDownloads: maxDownloads
        )
    }
}

public struct GetSharesUseCase: Sendable {
    private let shareRepository: ShareRepository

    public init(shareRepository: ShareRepository) {
        self.shareRepository = shareRepository
    }

    public func callAsFunction(path: String? = nil, activeOnly: Bool = false) async -> Resource<[ShareLink]> {
        await shareRepository.getShares(
            path: path.map { PathNormalizer.normalize($0) },
            activeOnly: activeOnly
        )
    }
}

public struct ObserveSharesUseCase: Sendable {
    private let shareRepository: ShareRepository

    public init(shareRepository: ShareRepository) {
        self.shareRepository = shareRepository
    }

    public var currentValue: [ShareLink] {
        shareRepository.currentShares
    }

    public func callAsFunction() -> AsyncStream<[ShareLink]> {
        shareRepository.observeShares()
    }
}

public struct UpdateShareUseCase: Sendable {
    private let shareRepository: ShareRepository

    public init(shareRepository: ShareRepository) {
        self.shareRepository = shareRepository
    }

    public func callAsFunction(_ params: UpdateShareParams) async -> Resource<ShareLink> {
        if let maxDownloads = params.maxDownloads, maxDownloads <= 0 {
            return .error(.validationError(field: "maxDownloads", reason: "Must be positive"))
        }
        return await shareRepository.updateShare(params: params)
    }
}

public struct DeleteShareUseCase: Sendable {
    private let shareRepository: ShareRepository

    public init(shareRepository: ShareRepository) {
        self.shareRepository = shareRepository
    }

    public func callAsFunction(id: String) async -> Resource<Void> {
        await shareRepository.deleteShare(id: id)
    }
}

public struct GetShareQrSvgUseCase: Sendable {
    private let shareRepository: ShareRepository

    public init(shareRepository: ShareRepository) {
        self.shareRepository = shareRepository
    }

    public func callAsFunction(id: String) async -> Resource<String> {
        await shareRepository.getShareQrSvg(id: id)
    }
}
