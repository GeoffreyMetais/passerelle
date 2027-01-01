import Foundation
import PasserelleDomain

public final class ShareRepositoryImpl: ShareRepository, @unchecked Sendable {
    private let apiClient: PasserelleAPIClient
    private let sharesBroadcaster = StateBroadcaster<[ShareLink]>([])

    public init(apiClient: PasserelleAPIClient) {
        self.apiClient = apiClient
    }

    public var currentShares: [ShareLink] {
        sharesBroadcaster.value
    }

    public func observeShares() -> AsyncStream<[ShareLink]> {
        sharesBroadcaster.stream()
    }

    public func createShare(params: CreateShareParams) async -> Resource<ShareLink> {
        let response: Resource<ShareDto> = await apiClient.post(
            path: APIEndpoints.shares,
            body: params.toDto()
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { created in
            sharesBroadcaster.update { current in
                [created] + current.filter { $0.id != created.id }
            }
        }
    }

    public func createCollectionShare(params: CreateCollectionShareParams) async -> Resource<ShareLink> {
        let response: Resource<ShareDto> = await apiClient.post(
            path: APIEndpoints.sharesCollection,
            body: params.toDto()
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { created in
            sharesBroadcaster.update { current in
                [created] + current.filter { $0.id != created.id }
            }
        }
    }

    public func createTextShare(
        content: String,
        title: String?,
        isMarkdown: Bool,
        isEncrypted: Bool,
        encryptionMode: EncryptionMode?,
        encryptionIv: String?,
        encryptionSalt: String?,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Int64?,
        maxDownloads: Int64?
    ) async -> Resource<Share> {
        let response: Resource<ShareDto> = await apiClient.post(
            path: APIEndpoints.sharesText,
            body: CreateTextShareRequestDto(
                content: content,
                title: title,
                isMarkdown: isMarkdown,
                isEncrypted: isEncrypted,
                encryptionMode: encryptionMode?.rawValue,
                encryptionIv: encryptionIv,
                encryptionSalt: encryptionSalt,
                customSlug: customSlug,
                password: password,
                expiresInSeconds: expiresInSeconds,
                maxDownloads: maxDownloads
            )
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { created in
            sharesBroadcaster.update { current in
                [created] + current.filter { $0.id != created.id }
            }
        }
    }

    public func uploadAndShareFile(
        fileName: String,
        mimeType: String?,
        fileBytes: Data,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Int64?,
        maxDownloads: Int64?
    ) async -> Resource<Share> {
        var fields: [(String, String)] = []
        if let customSlug { fields.append(("customSlug", customSlug)) }
        if let password { fields.append(("password", password)) }
        if let expiresInSeconds { fields.append(("expiresInSeconds", String(expiresInSeconds))) }
        if let maxDownloads { fields.append(("maxDownloads", String(maxDownloads))) }

        let response: Resource<ShareDto> = await apiClient.uploadMultipart(
            path: APIEndpoints.sharesUpload,
            fields: fields,
            files: [
                MultipartFilePart(
                    fieldName: "file",
                    fileName: fileName,
                    mimeType: mimeType,
                    data: fileBytes
                ),
            ]
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { created in
            sharesBroadcaster.update { current in
                [created] + current.filter { $0.id != created.id }
            }
        }
    }

    public func getShares(path: String?, activeOnly: Bool) async -> Resource<[ShareLink]> {
        var queryItems = [URLQueryItem(name: "activeOnly", value: activeOnly ? "true" : "false")]
        if let path {
            queryItems.append(URLQueryItem(name: "path", value: path))
        }
        let response: Resource<SharesResponseDto> = await apiClient.get(
            path: APIEndpoints.shares,
            queryItems: queryItems
        )
        return response.tryMap { try $0.shares.map { try $0.toDomain() } }.onSuccess { shares in
            if path == nil && !activeOnly {
                sharesBroadcaster.set(shares)
            }
        }
    }

    public func updateShare(params: UpdateShareParams) async -> Resource<ShareLink> {
        let response: Resource<ShareDto> = await apiClient.patch(
            path: APIEndpoints.share(id: params.id),
            body: params.toDto()
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { updated in
            sharesBroadcaster.update { current in
                current.map { $0.id == updated.id ? updated : $0 }
            }
        }
    }

    public func deleteShare(id: String) async -> Resource<Void> {
        let response = await apiClient.deleteVoid(path: APIEndpoints.share(id: id))
        return response.onSuccess {
            sharesBroadcaster.update { current in
                current.filter { $0.id != id }
            }
        }
    }

    public func getShareQrSvg(id: String) async -> Resource<String> {
        await apiClient.getText(path: APIEndpoints.shareQr(id: id))
    }
}
