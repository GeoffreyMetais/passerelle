import Foundation

public struct ObserveFileRequestsUseCase: Sendable {
    private let repository: FileRequestRepository

    public init(repository: FileRequestRepository) {
        self.repository = repository
    }

    public var currentValue: [FileRequest] {
        repository.currentFileRequests
    }

    public func callAsFunction() -> AsyncStream<[FileRequest]> {
        repository.observeFileRequests()
    }
}

public struct RefreshFileRequestsUseCase: Sendable {
    private let repository: FileRequestRepository

    public init(repository: FileRequestRepository) {
        self.repository = repository
    }

    public func callAsFunction() async -> Resource<[FileRequest]> {
        await repository.getFileRequests()
    }
}

public struct CreateFileRequestUseCase: Sendable {
    private let repository: FileRequestRepository

    public init(repository: FileRequestRepository) {
        self.repository = repository
    }

    public func callAsFunction(_ params: CreateFileRequestParams) async -> Resource<FileRequest> {
        let trimmedTitle = params.title.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedTitle.isEmpty || trimmedTitle.count > 120 {
            return .error(.validationError(field: "title", reason: "Title must be between 1 and 120 characters"))
        }
        let dest = PathNormalizer.normalize(params.destinationPath)
        if dest.isEmpty {
            return .error(.validationError(field: "destinationPath", reason: "Destination folder is required"))
        }

        let trimmedSlug = params.customSlug?.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedSlug = (trimmedSlug?.isEmpty == false) ? trimmedSlug : nil
        if let normalizedSlug {
            if ShareValidation.reservedSlugs.contains(normalizedSlug.lowercased()) {
                return .error(.reservedSlug)
            }
            if !ShareValidation.isValidSlugFormat(normalizedSlug) {
                return .error(.invalidSlugFormat)
            }
        }
        if let expiresInSeconds = params.expiresInSeconds, expiresInSeconds <= 0 {
            return .error(.validationError(field: "expiresInSeconds", reason: "Must be positive"))
        }
        if let maxFiles = params.maxFiles, maxFiles <= 0 {
            return .error(.validationError(field: "maxFiles", reason: "Must be positive"))
        }
        if let maxFileSizeBytes = params.maxFileSizeBytes, maxFileSizeBytes <= 0 {
            return .error(.validationError(field: "maxFileSizeBytes", reason: "Must be positive"))
        }
        if let maxTotalBytes = params.maxTotalBytes, maxTotalBytes <= 0 {
            return .error(.validationError(field: "maxTotalBytes", reason: "Must be positive"))
        }

        var seenExtensions = Set<String>()
        var normalizedExtensions: [String] = []
        for rawExt in params.allowedExtensions {
            var ext = rawExt.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            while ext.hasPrefix(".") {
                ext.removeFirst()
            }
            if !ext.isEmpty && seenExtensions.insert(ext).inserted {
                normalizedExtensions.append(ext)
            }
        }

        let trimmedDesc = params.description?.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedDesc = (trimmedDesc?.isEmpty == false) ? trimmedDesc : nil
        let normalizedPassword = (params.password?.isEmpty == false) ? params.password : nil

        return await repository.createFileRequest(
            params: CreateFileRequestParams(
                destinationPath: dest,
                title: trimmedTitle,
                description: normalizedDesc,
                customSlug: normalizedSlug,
                password: normalizedPassword,
                expiresInSeconds: params.expiresInSeconds,
                maxFiles: params.maxFiles,
                maxFileSizeBytes: params.maxFileSizeBytes,
                maxTotalBytes: params.maxTotalBytes,
                allowedExtensions: normalizedExtensions
            )
        )
    }
}

public struct UpdateFileRequestUseCase: Sendable {
    private let repository: FileRequestRepository

    public init(repository: FileRequestRepository) {
        self.repository = repository
    }

    public func callAsFunction(_ params: UpdateFileRequestParams) async -> Resource<FileRequest> {
        await repository.updateFileRequest(params: params)
    }
}

public struct DeleteFileRequestUseCase: Sendable {
    private let repository: FileRequestRepository

    public init(repository: FileRequestRepository) {
        self.repository = repository
    }

    public func callAsFunction(id: String) async -> Resource<Void> {
        await repository.deleteFileRequest(id: id)
    }
}

public struct GetFileRequestQrSvgUseCase: Sendable {
    private let repository: FileRequestRepository

    public init(repository: FileRequestRepository) {
        self.repository = repository
    }

    public func callAsFunction(id: String) async -> Resource<String> {
        await repository.getFileRequestQrSvg(id: id)
    }
}
