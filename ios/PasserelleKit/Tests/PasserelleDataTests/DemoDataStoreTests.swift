import Foundation
import Testing
@testable import PasserelleData
@testable import PasserelleDomain

@Suite("DemoDataStoreAndRepositories")
struct DemoDataStoreTests {
    @Test("DemoFileRepository browses roots, searches files, and generates demo thumbnails")
    func demoBrowseSearchAndImage() async {
        let store = DemoDataStore(
            keyValueStore: InMemoryKeyValueStore(),
            uploadStepDelayNanoseconds: 0
        )
        let fileRepo = DemoFileRepository(store: store)

        let rootRes = await fileRepo.browse(path: "", sortBy: .name, sortOrder: .asc, showHidden: false)
        if case .success(let listing) = rootRes {
            #expect(listing.entries.map(\.name) == ["documents", "media"])
            #expect(listing.isWritable == false)
        } else {
            Issue.record("Expected demo root browse success")
        }

        let searchRes = await fileRepo.search(
            query: "architecture",
            path: "",
            showHidden: false,
            category: nil,
            sortBy: .name,
            sortOrder: .asc,
            limit: 20,
            refresh: false
        )
        if case .success(let found) = searchRes {
            #expect(found.totalCount >= 2)
        } else {
            Issue.record("Expected demo search success")
        }

        let thumbRes = await fileRepo.getThumbnail(path: "media/Photos/alpes-panorama.png")
        if case .success(let bytes) = thumbRes {
            #expect(bytes.starts(with: [0x89, 0x50, 0x4E, 0x47]))
        } else {
            Issue.record("Expected valid PNG bytes for demo image")
        }
    }

    @Test("DemoShareRepository creates shares reactively and resetDemo restores initial dataset")
    func demoShareAndReset() async {
        let store = DemoDataStore(
            keyValueStore: InMemoryKeyValueStore(),
            uploadStepDelayNanoseconds: 0
        )
        let shareRepo = DemoShareRepository(store: store)
        let initialCount = shareRepo.currentShares.count
        #expect(initialCount == 6)

        var resetIter = store.observeResetVersion().makeAsyncIterator()
        #expect(await resetIter.next() == 0)

        let created = await shareRepo.createShare(
            params: CreateShareParams(
                relativePath: "documents/README.md",
                customSlug: "demo-readme"
            )
        )
        if case .success(let link) = created {
            #expect(link.slug == "demo-readme")
        } else {
            Issue.record("Expected demo share creation")
        }
        #expect(shareRepo.currentShares.count == initialCount + 1)

        store.resetDemo()
        #expect(await resetIter.next() == 1)
        #expect(shareRepo.currentShares.count == initialCount)
    }

    @Test("AppleTextCryptoProvider round-trips on Apple or returns clean error without CryptoKit")
    func textCryptoProviderBehavior() async throws {
        let provider = AppleTextCryptoProvider()
        #if canImport(CryptoKit)
        let payload = try await provider.encryptWithRandomKey(plaintext: "Hello Passerelle!")
        #expect(payload.keyBase64Url != nil)
        let decrypted = try await provider.decryptWithKey(
            ciphertextBase64Url: payload.ciphertextBase64Url,
            ivBase64Url: payload.ivBase64Url,
            keyBase64Url: payload.keyBase64Url ?? ""
        )
        #expect(decrypted == "Hello Passerelle!")

        let passPayload = try await provider.encryptWithPassphrase(
            plaintext: "Secret note",
            passphrase: "correct-horse-battery-staple"
        )
        #expect(passPayload.saltBase64Url != nil)
        let passDecrypted = try await provider.decryptWithPassphrase(
            ciphertextBase64Url: passPayload.ciphertextBase64Url,
            ivBase64Url: passPayload.ivBase64Url,
            saltBase64Url: passPayload.saltBase64Url ?? "",
            passphrase: "correct-horse-battery-staple"
        )
        #expect(passDecrypted == "Secret note")
        #else
        do {
            _ = try await provider.encryptWithRandomKey(plaintext: "Hello")
            Issue.record("Expected unsupportedPlatform error when CryptoKit is unavailable")
        } catch let error as AppError {
            #expect(error == .unexpectedError(details: "CryptoKit is unavailable on this platform."))
        }
        #endif
    }
}
