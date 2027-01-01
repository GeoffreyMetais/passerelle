import Foundation
import PasserelleDomain

public final class FileRequestRepositoryImpl: FileRequestRepository, @unchecked Sendable {
    private let apiClient: PasserelleAPIClient
    private let requestsBroadcaster = StateBroadcaster<[FileRequest]>([])

    public init(apiClient: PasserelleAPIClient) {
        self.apiClient = apiClient
    }

    public var currentFileRequests: [FileRequest] {
        requestsBroadcaster.value
    }

    public func observeFileRequests() -> AsyncStream<[FileRequest]> {
        requestsBroadcaster.stream()
    }

    public func getFileRequests() async -> Resource<[FileRequest]> {
        let response: Resource<[FileRequestDto]> = await apiClient.get(path: APIEndpoints.fileRequests)
        return response.tryMap { try $0.map { try $0.toDomain() } }.onSuccess { list in
            requestsBroadcaster.set(list)
        }
    }

    public func createFileRequest(params: CreateFileRequestParams) async -> Resource<FileRequest> {
        let response: Resource<FileRequestDto> = await apiClient.post(
            path: APIEndpoints.fileRequests,
            body: params.toDto()
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { created in
            requestsBroadcaster.update { current in
                [created] + current.filter { $0.id != created.id }
            }
        }
    }

    public func updateFileRequest(params: UpdateFileRequestParams) async -> Resource<FileRequest> {
        let response: Resource<FileRequestDto> = await apiClient.patch(
            path: APIEndpoints.fileRequest(id: params.id),
            body: params.toDto()
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { updated in
            requestsBroadcaster.update { current in
                current.map { $0.id == updated.id ? updated : $0 }
            }
        }
    }

    public func deleteFileRequest(id: String) async -> Resource<Void> {
        let response = await apiClient.deleteVoid(path: APIEndpoints.fileRequest(id: id))
        return response.onSuccess {
            requestsBroadcaster.update { current in
                current.filter { $0.id != id }
            }
        }
    }

    public func getFileRequestQrSvg(id: String) async -> Resource<String> {
        await apiClient.getText(path: APIEndpoints.fileRequestQr(id: id))
    }
}
