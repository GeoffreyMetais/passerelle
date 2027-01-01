import Foundation
import PasserelleDomain

public final class RootFolderRepositoryImpl: RootFolderRepository, @unchecked Sendable {
    private let apiClient: PasserelleAPIClient
    private let localCache: (any LocalKeyValueStore)?
    private let rootsBroadcaster = StateBroadcaster<[RootFolder]>([])

    public init(apiClient: PasserelleAPIClient, localCache: (any LocalKeyValueStore)? = nil) {
        self.apiClient = apiClient
        self.localCache = localCache
    }

    public var currentRoots: [RootFolder] {
        rootsBroadcaster.value
    }

    public func observeRoots() -> AsyncStream<[RootFolder]> {
        rootsBroadcaster.stream()
    }

    public func getRoots() async -> Resource<[RootFolder]> {
        let response: Resource<RootFoldersResponseDto> = await apiClient.get(path: APIEndpoints.roots)
        return response.tryMap { try $0.roots.map { try $0.toDomain() } }.onSuccess { roots in
            rootsBroadcaster.set(roots)
        }
    }

    public func addRoot(name: String?, path: String, isReadOnly: Bool) async -> Resource<RootFolder> {
        let response: Resource<RootFolderDto> = await apiClient.post(
            path: APIEndpoints.roots,
            body: CreateRootFolderRequestDto(name: name, path: path, isReadOnly: isReadOnly)
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { created in
            localCache?.remove(key: rootDirectoryCacheKey)
            rootsBroadcaster.update { current in
                current.filter { !($0.id != nil && $0.id == created.id) } + [created]
            }
        }
    }

    public func updateRootReadOnly(id: String, isReadOnly: Bool) async -> Resource<RootFolder> {
        let response: Resource<RootFolderDto> = await apiClient.patch(
            path: APIEndpoints.root(id: id),
            body: UpdateRootFolderRequestDto(isReadOnly: isReadOnly)
        )
        return response.tryMap { try $0.toDomain() }.onSuccess { updated in
            localCache?.remove(key: rootDirectoryCacheKey)
            rootsBroadcaster.update { current in
                current.map { $0.id == updated.id ? updated : $0 }
            }
        }
    }

    public func deleteRoot(id: String) async -> Resource<Void> {
        let response = await apiClient.deleteVoid(path: APIEndpoints.root(id: id))
        return response.onSuccess {
            localCache?.remove(key: rootDirectoryCacheKey)
            rootsBroadcaster.update { current in
                current.filter { $0.id != id }
            }
        }
    }
}
