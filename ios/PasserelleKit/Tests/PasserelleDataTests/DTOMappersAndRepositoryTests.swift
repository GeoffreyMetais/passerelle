import Foundation
import Testing
@testable import PasserelleData
@testable import PasserelleDomain

@Suite("DTOMappersAndRepositories")
struct DTOMappersAndRepositoryTests {
    @Test("DTO to Domain mappers preserve fields and defaults")
    func dtoMappersFidelity() throws {
        let shareJson = """
        {
          "id": "sh-1",
          "slug": "my-share",
          "publicUrl": "https://s.example.com/my-share",
          "directDownloadUrl": "https://s.example.com/d/my-share",
          "targetName": "secret.md",
          "relativePath": "",
          "isDirectory": false,
          "kind": "text",
          "isMarkdown": true,
          "isEncrypted": true,
          "encryptionMode": "fragmentKey",
          "encryptionIv": "iv123",
          "hasPassword": false,
          "downloadCount": 0,
          "isRevoked": false,
          "isActive": true,
          "createdAt": "2026-11-27T09:30:00Z"
        }
        """
        let shareDto = try JSONDecoder().decode(ShareDto.self, from: Data(shareJson.utf8))
        let share = try shareDto.toDomain()
        #expect(share.id == "sh-1")
        #expect(share.kind == .text)
        #expect(share.isMarkdown == true)
        #expect(share.isEncrypted == true)
        #expect(share.encryptionMode == .fragmentKey)
        #expect(share.encryptionIv == "iv123")
        #expect(share.allowFolderBrowse == true)

        let auditJson = """
        {
          "events": [
            {
              "id": "aud-1",
              "createdAt": "2026-12-19T12:00:00.250Z",
              "eventType": "share.created",
              "summary": "Created share",
              "metadata": {
                "slug": "my-share",
                "count": 3,
                "enabled": true,
                "ignored": null
              }
            }
          ],
          "nextCursor": "cur-2"
        }
        """
        let auditDto = try JSONDecoder().decode(AuditPageDto.self, from: Data(auditJson.utf8))
        let audit = try auditDto.toDomain()
        #expect(audit.nextCursor == "cur-2")
        #expect(audit.events.count == 1)
        #expect(audit.events.first?.metadata["slug"] == "my-share")
        #expect(audit.events.first?.metadata["count"] == "3")
        #expect(audit.events.first?.metadata["enabled"] == "true")
        #expect(audit.events.first?.metadata["ignored"] == nil)
    }

    @Test("ShareRepositoryImpl acts as reactive SSOT across create, update, and delete")
    func shareRepositorySsot() async {
        let transport = FakeHTTPTransport()
        let sessionStore = InMemorySessionStore()
        sessionStore.save(StoredSession(accessToken: "tok", refreshToken: "rt", publicBaseUrl: "https://s.example.com"))
        let urlProvider = ConfigurableServerUrlProvider(
            keyValueStore: InMemoryKeyValueStore(),
            defaultUrl: "https://s.example.com"
        )
        let client = PasserelleAPIClient(
            transport: transport,
            serverUrlProvider: urlProvider,
            sessionStore: sessionStore
        )
        let repo = ShareRepositoryImpl(apiClient: client)

        var iterator = repo.observeShares().makeAsyncIterator()
        let initial = await iterator.next()
        #expect(initial?.isEmpty == true)

        transport.enqueue(
            statusCode: 201,
            json: """
            {
              "id": "sh-1",
              "slug": "docs",
              "publicUrl": "https://s.example.com/docs",
              "directDownloadUrl": "https://s.example.com/d/docs",
              "targetName": "Docs",
              "relativePath": "Docs",
              "isDirectory": true,
              "hasPassword": false,
              "downloadCount": 0,
              "isRevoked": false,
              "isActive": true,
              "createdAt": "2026-11-27T09:30:00Z"
            }
            """
        )

        let created = await repo.createShare(params: CreateShareParams(relativePath: "Docs"))
        if case .success(let link) = created {
            #expect(link.id == "sh-1")
        } else {
            Issue.record("Expected share creation success")
        }
        let afterCreate = await iterator.next()
        #expect(afterCreate?.map(\.id) == ["sh-1"])

        transport.enqueue(statusCode: 204, data: Data())
        let deleted = await repo.deleteShare(id: "sh-1")
        if case .success = deleted {} else {
            Issue.record("Expected delete success")
        }
        let afterDelete = await iterator.next()
        #expect(afterDelete?.isEmpty == true)
    }

    @Test("RootFolderRepositoryImpl and FileRepositoryImpl synchronize caches and SSOT")
    func rootFolderAndFileRepositoryCaching() async {
        let transport = FakeHTTPTransport()
        let sessionStore = InMemorySessionStore()
        sessionStore.save(StoredSession(accessToken: "tok", refreshToken: "rt-1", publicBaseUrl: "https://s.example.com"))
        let cache = InMemoryKeyValueStore()
        let urlProvider = ConfigurableServerUrlProvider(
            keyValueStore: InMemoryKeyValueStore(),
            defaultUrl: "https://s.example.com"
        )
        let client = PasserelleAPIClient(
            transport: transport,
            serverUrlProvider: urlProvider,
            sessionStore: sessionStore,
            localCache: cache
        )

        let shareRepo = ShareRepositoryImpl(apiClient: client)
        let rootRepo = RootFolderRepositoryImpl(apiClient: client, localCache: cache)
        let fileRepo = FileRepositoryImpl(
            apiClient: client,
            localCache: cache,
            sessionStore: sessionStore,
            shareRepository: shareRepo
        )

        transport.enqueue(
            statusCode: 200,
            json: """
            {
              "currentPath": "",
              "parentPath": null,
              "isWritable": false,
              "breadcrumbs": [{"name": "Racine", "path": ""}],
              "entries": []
            }
            """
        )

        let browseRes = await fileRepo.browse(path: "", sortBy: .name, sortOrder: .asc, showHidden: false)
        if case .success = browseRes {} else {
            Issue.record("Expected browse success")
        }
        #expect(fileRepo.getCachedRootDirectory() != nil)
        #expect(fileRepo.getCachedDirectory(path: "", sortBy: .name, sortOrder: .asc, showHidden: false) != nil)

        transport.enqueue(
            statusCode: 201,
            json: """
            {
              "id": "root-2",
              "name": "Videos",
              "path": "/srv/videos",
              "isStatic": false,
              "isReadOnly": false,
              "isOsReadOnly": false,
              "createdAt": "2026-11-27T09:30:00Z"
            }
            """
        )
        let addRes = await rootRepo.addRoot(name: "Videos", path: "/srv/videos", isReadOnly: false)
        if case .success(let added) = addRes {
            #expect(added.id == "root-2")
        } else {
            Issue.record("Expected root addition success")
        }
        #expect(rootRepo.currentRoots.count == 1)
        #expect(fileRepo.getCachedRootDirectory() == nil)
    }

    @Test("AuthRepositoryImpl persists session and emits reactive auth state")
    func authRepositoryLoginAndLogout() async {
        let transport = FakeHTTPTransport()
        let sessionStore = InMemorySessionStore()
        let urlProvider = ConfigurableServerUrlProvider(
            keyValueStore: InMemoryKeyValueStore(),
            defaultUrl: ""
        )
        let client = PasserelleAPIClient(
            transport: transport,
            serverUrlProvider: urlProvider,
            sessionStore: sessionStore
        )
        let authRepo = AuthRepositoryImpl(
            apiClient: client,
            serverUrlProvider: urlProvider,
            sessionStore: sessionStore
        )

        var authIter = authRepo.observeIsAuthenticated().makeAsyncIterator()
        #expect(await authIter.next() == false)

        transport.enqueue(
            statusCode: 200,
            json: """
            {
              "status": "authenticated",
              "accessToken": "jwt-1",
              "refreshToken": "rt-1",
              "expiresInSeconds": 900,
              "publicBaseUrl": "https://share.example.com",
              "user": { "id": "u-1", "username": "admin", "role": "admin" }
            }
            """
        )
        let loginRes = await authRepo.login(
            serverUrl: "https://share.example.com/",
            username: "admin",
            password: "password123",
            deviceName: "iPhone"
        )
        if case .success(.authenticated(let session)) = loginRes {
            #expect(session.accessToken == "jwt-1")
        } else {
            Issue.record("Expected authenticated login")
        }
        #expect(await authIter.next() == true)
        #expect(await urlProvider.getServerUrl() == "https://share.example.com")

        transport.enqueue(statusCode: 204, data: Data())
        _ = await authRepo.logout()
        #expect(await authIter.next() == false)
        #expect(authRepo.currentUser == nil)
    }
}
