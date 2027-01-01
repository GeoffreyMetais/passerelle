import Foundation
import Testing
@testable import PasserelleDomain

@Suite("FileSizeUnit")
struct FileSizeUnitTests {
    @Test("Default unit is GB")
    func defaultUnitIsGB() {
        #expect(FileSizeUnit.defaultUnit == .gb)
    }

    @Test("parseToBytes converts integer values using binary 1024 multiples")
    func parseToBytesInteger() {
        #expect(FileSizeUnit.gb.parseToBytes("2") == Int64(2 * 1024 * 1024 * 1024))
        #expect(FileSizeUnit.mb.parseToBytes("500") == Int64(500 * 1024 * 1024))
        #expect(FileSizeUnit.kb.parseToBytes("256") == Int64(256 * 1024))
    }

    @Test("parseToBytes supports dot and comma decimals")
    func parseToBytesDecimals() {
        let expected: Int64 = 1536 * 1024 * 1024
        #expect(FileSizeUnit.gb.parseToBytes("1.5") == expected)
        #expect(FileSizeUnit.gb.parseToBytes("1,5") == expected)
    }

    @Test("parseToBytes handles blank, invalid, zero, negative, and overflow inputs")
    func parseToBytesEdgeCases() {
        #expect(FileSizeUnit.gb.parseToBytes("") == nil)
        #expect(FileSizeUnit.gb.parseToBytes("   ") == nil)
        #expect(FileSizeUnit.gb.parseToBytes("abc") == nil)
        #expect(FileSizeUnit.gb.parseToBytes("0") == 0)
        #expect(FileSizeUnit.mb.parseToBytes("-5") == -5)
        #expect(FileSizeUnit.gb.parseToBytes("-1.5") == 0)
        #expect(FileSizeUnit.gb.parseToBytes("99999999999999999") == nil)
    }

    @Test("fromBytes picks largest exact binary unit")
    func fromBytesExact() {
        let gbResult = FileSizeUnit.fromBytes(2 * 1024 * 1024 * 1024)
        #expect(gbResult.0 == "2" && gbResult.1 == .gb)
        let mbResult = FileSizeUnit.fromBytes(500 * 1024 * 1024)
        #expect(mbResult.0 == "500" && mbResult.1 == .mb)
        let kbResult = FileSizeUnit.fromBytes(512 * 1024)
        #expect(kbResult.0 == "512" && kbResult.1 == .kb)
    }

    @Test("fromBytes formats non-exact values cleanly and handles non-positive")
    func fromBytesNonExact() {
        let approx = FileSizeUnit.fromBytes(1_500_000_000)
        #expect(approx.0 == "1.4" && approx.1 == .gb)
        let zero = FileSizeUnit.fromBytes(0)
        #expect(zero.0 == "" && zero.1 == .gb)
        let negative = FileSizeUnit.fromBytes(-1024)
        #expect(negative.0 == "" && negative.1 == .gb)
    }

    @Test("parseToBytes allows exact max unit boundary and rejects one above")
    func parseToBytesBoundary() {
        let maxUnits = Int64.max / FileSizeUnit.gb.bytesPerUnit
        #expect(FileSizeUnit.gb.parseToBytes(String(maxUnits)) == maxUnits * FileSizeUnit.gb.bytesPerUnit)
        #expect(FileSizeUnit.gb.parseToBytes(String(maxUnits + 1)) == nil)
    }

    @Test("parseToBytes rejects non-finite and oversized decimal inputs")
    func parseToBytesNonFinite() {
        #expect(FileSizeUnit.gb.parseToBytes("NaN") == nil)
        #expect(FileSizeUnit.gb.parseToBytes("Infinity") == nil)
        #expect(FileSizeUnit.gb.parseToBytes("-Infinity") == nil)
        #expect(FileSizeUnit.gb.parseToBytes("1e30") == nil)
    }

    @Test("parseToBytes handles zero decimal and tiny positive decimals")
    func parseToBytesTinyDecimals() {
        #expect(FileSizeUnit.gb.parseToBytes("0.0") == 0)
        #expect(FileSizeUnit.kb.parseToBytes("0.0001") == 1)
    }

    @Test("fromBytes handles sub-hundredth rounding and leading-zero hundredths")
    func fromBytesSubHundredth() {
        let oneByte = FileSizeUnit.fromBytes(1)
        #expect(oneByte.0 == "1" && oneByte.1 == .kb)
        let mbPlusOne = FileSizeUnit.fromBytes(1024 * 1024 + 1)
        #expect(mbPlusOne.0 == "1" && mbPlusOne.1 == .mb)
        let mbFraction = FileSizeUnit.fromBytes(1024 * 1024 + 52_000)
        #expect(mbFraction.0 == "1.05" && mbFraction.1 == .mb)
    }
}

@Suite("ResourceAndAppError")
struct ResourceAndAppErrorTests {
    @Test("Resource helpers map, onSuccess, and onError behave as expected")
    func resourceHelpers() {
        var successValue: Int?
        var errorValue: AppError?

        let mapped = Resource<Int>.success(21)
            .onSuccess { successValue = $0 }
            .onError { errorValue = $0 }
            .map { $0 * 2 }

        #expect(successValue == 21)
        #expect(errorValue == nil)
        #expect(mapped == .success(42))

        var mappedError: AppError?
        let failed = Resource<Int>.error(.invalidSlugFormat)
            .onSuccess { _ in Issue.record("Unexpected onSuccess") }
            .onError { mappedError = $0 }
            .map { $0 * 2 }

        #expect(mappedError == .invalidSlugFormat)
        #expect(failed == .error(.invalidSlugFormat))
    }

    @Test("SecurityKeyError maps all codes to AppError")
    func securityKeyErrorMapping() {
        #expect(SecurityKeyError(code: .unsupported, message: "n/a").toAppError() == .securityKeyUnsupported)
        #expect(SecurityKeyError(code: .cancelled, message: "cancel").toAppError() == .securityKeyCancelled)
        #expect(SecurityKeyError(code: .invalidState, message: "state").toAppError() == .securityKeyFailed)
        #expect(SecurityKeyError(code: .failed, message: "fail").toAppError() == .securityKeyFailed)
        let genericError: Error = NSError(domain: "test", code: 1)
        #expect(genericError.toSecurityKeyAppError() == .securityKeyFailed)
    }
}

@Suite("AuthAndMultiUserUseCases")
struct AuthAndMultiUserUseCasesTests {
    @Test("LoginUseCase normalizes URL and validates username/password")
    func loginValidation() async {
        let repo = FakeAuthRepository()
        let useCase = LoginUseCase(authRepository: repo)

        let blankUrl = await useCase(serverUrl: "   ", username: "admin", password: "secret", deviceName: "iPhone")
        #expect(blankUrl == .error(.validationError(field: "serverUrl", reason: "Invalid URL scheme")))
        #expect(repo.lastLoginCall == nil)

        let badScheme = await useCase(serverUrl: "ftp://s.domaine.fr", username: "admin", password: "secret", deviceName: "iPhone")
        #expect(badScheme == .error(.validationError(field: "serverUrl", reason: "Invalid URL scheme")))

        let valid = await useCase(serverUrl: " s.domaine.fr/ ", username: " admin ", password: "secret", deviceName: "iPhone")
        if case .success = valid {} else {
            Issue.record("Expected success for valid login")
        }
        #expect(repo.lastLoginCall?.serverUrl == "https://s.domaine.fr")
        #expect(repo.lastLoginCall?.username == "admin")
        #expect(LoginUseCase.normalizeServerUrl(":8080") == nil)
        #expect(LoginUseCase.normalizeServerUrl("https:///path") == nil)
        #expect(LoginUseCase.normalizeServerUrl("http://localhost:8080/") == "http://localhost:8080")
    }

    @Test("AcceptInviteUseCase extracts token from URL or raw string and SetupFirstAdmin validates password")
    func inviteAndSetupValidation() async {
        let repo = FakeAuthRepository()
        let setup = SetupFirstAdminUseCase(authRepository: repo)
        let accept = AcceptInviteUseCase(authRepository: repo)

        let shortPass = await setup(serverUrl: "https://s.domaine.fr", username: "admin", password: "123", deviceName: "iPhone")
        if case .error(.validationError(field: "password", _)) = shortPass {} else {
            Issue.record("Expected password validation error")
        }

        #expect(AcceptInviteUseCase.extractInviteToken("https://partage.exemple.fr/?invite=inv_abc123&foo=bar") == "inv_abc123")
        #expect(AcceptInviteUseCase.extractInviteToken("  inv_raw999  ") == "inv_raw999")

        let accepted = await accept(
            serverUrl: "https://s.domaine.fr",
            rawTokenOrUrl: "https://partage.exemple.fr/?invite=inv_abc123",
            username: "alice",
            password: "AlicePassword123!",
            deviceName: "iPhone"
        )
        if case .success = accepted {} else {
            Issue.record("Expected invite acceptance success")
        }
        #expect(repo.lastAcceptInviteCall?.token == "inv_abc123")
    }
}

@Suite("ShareAndFileRequestUseCases")
struct ShareAndFileRequestUseCasesTests {
    @Test("CreateShareUseCase validates custom slug, reserved slugs, and positive limits")
    func createShareValidation() async {
        let repo = FakeShareRepository()
        let useCase = CreateShareUseCase(shareRepository: repo)

        let tooShort = await useCase(CreateShareParams(relativePath: "file.jpg", customSlug: "ab"))
        #expect(tooShort == .error(.invalidSlugFormat))

        let reserved = await useCase(CreateShareParams(relativePath: "file.jpg", customSlug: "API"))
        #expect(reserved == .error(.reservedSlug))

        let zeroExpiry = await useCase(CreateShareParams(relativePath: "file.jpg", expiresInSeconds: 0))
        if case .error(.validationError(field: "expiresInSeconds", _)) = zeroExpiry {} else {
            Issue.record("Expected expiresInSeconds validation error")
        }

        let created = await useCase(
            CreateShareParams(
                relativePath: "/Photos/Vacances/",
                customSlug: "   ",
                password: "",
                expiresInSeconds: 3600,
                maxDownloads: 5
            )
        )
        if case .success = created {} else {
            Issue.record("Expected share creation success")
        }
        #expect(repo.lastCreateParams?.relativePath == "Photos/Vacances")
        #expect(repo.lastCreateParams?.customSlug == nil)
        #expect(repo.lastCreateParams?.password == nil)
    }

    @Test("CreateTextShareUseCase rejects content exceeding 1MB and CreateFileRequestUseCase normalizes extensions")
    func textShareAndFileRequest() async {
        let shareRepo = FakeShareRepository()
        let createText = CreateTextShareUseCase(shareRepository: shareRepo)
        let huge = String(repeating: "a", count: 1024 * 1024 + 1)
        let hugeRes = await createText(content: huge)
        #expect(hugeRes == .error(.payloadTooLarge))

        let requestRepo = FakeFileRequestRepository()
        let createRequest = CreateFileRequestUseCase(repository: requestRepo)
        let ok = await createRequest(
            CreateFileRequestParams(
                destinationPath: "/rw/Inbox/",
                title: "  Wedding Photos  ",
                maxFiles: 10,
                allowedExtensions: [".JPG", "png", "jpg"]
            )
        )
        if case .success(let req) = ok {
            #expect(req.destinationPath == "rw/Inbox")
            #expect(req.title == "Wedding Photos")
            #expect(req.allowedExtensions == ["jpg", "png"])
        } else {
            Issue.record("Expected file request creation success")
        }
    }
}

@Suite("FileAndTokenAndAdminUseCases")
struct FileAndTokenAndAdminUseCasesTests {
    @Test("File use cases normalize paths and reject invalid folder or file names")
    func fileUseCasesValidation() async {
        let repo = FakeFileRepository()
        let rename = RenameFileUseCase(fileRepository: repo)
        let createFolder = CreateFolderUseCase(fileRepository: repo)
        let search = SearchFilesUseCase(fileRepository: repo)

        let badRename = await rename(path: "Photos/a.jpg", newName: "../evil")
        if case .error(.validationError(field: "newName", _)) = badRename {} else {
            Issue.record("Expected invalid newName error")
        }

        let badSearch = await search(query: "   ")
        if case .error(.validationError(field: "query", _)) = badSearch {} else {
            Issue.record("Expected blank query error")
        }

        let folder = await createFolder(parentPath: "/Photos/Trips/", name: " 2026 ")
        if case .success(let item) = folder {
            #expect(item.path == "Photos/Trips/2026")
        } else {
            Issue.record("Expected folder creation success")
        }
    }

    @Test("ApiToken, TwoFactor, and AdminOps use cases enforce invariants")
    func tokenTwoFactorAdminUseCases() async {
        let tokenRepo = FakeApiTokenRepository()
        let createToken = CreateApiTokenUseCase(repository: tokenRepo)
        let badToken = await createToken(name: "  ", scopes: [.filesRead], expiresInSeconds: nil)
        if case .error(.validationError(field: "name", _)) = badToken {} else {
            Issue.record("Expected blank token name error")
        }
        let okToken = await createToken(
            name: "  iOS CLI  ",
            scopes: [.filesRead, .sharesWrite, .filesRead],
            expiresInSeconds: 3600
        )
        if case .success = okToken {
            #expect(tokenRepo.lastCreateName == "iOS CLI")
            #expect(tokenRepo.lastCreateScopes == [.filesRead, .sharesWrite])
        } else {
            Issue.record("Expected token creation success")
        }

        let twoFactorRepo = FakeTwoFactorRepository()
        let verifyTwoFactor = VerifyTwoFactorLoginUseCase(twoFactorRepository: twoFactorRepo)
        let badTotp = await verifyTwoFactor(serverUrl: "https://s.domaine.fr", challengeToken: "chg", method: .totp, code: "12ab56")
        if case .error(.validationError(field: "code", _)) = badTotp {} else {
            Issue.record("Expected invalid TOTP validation error")
        }
        let okTotp = await verifyTwoFactor(serverUrl: "s.domaine.fr/", challengeToken: " chg ", method: .totp, code: " 123 456 ")
        if case .success = okTotp {
            #expect(twoFactorRepo.lastVerifyLoginCall?.code == "123456")
        } else {
            Issue.record("Expected TOTP verification success")
        }

        let adminRepo = FakeAdminOpsRepository()
        let cleanup = RunStorageCleanupUseCase(repository: adminRepo)
        let emptyCleanup = await cleanup(StorageCleanupRequest())
        if case .error(.validationError(field: "cleanup", _)) = emptyCleanup {} else {
            Issue.record("Expected empty cleanup validation error")
        }
        let getAudit = GetAuditEventsUseCase(repository: adminRepo)
        _ = await getAudit(eventType: "  ", actor: " admin ", limit: 999, cursor: "")
        #expect(adminRepo.lastAuditQuery?.eventType == nil)
        #expect(adminRepo.lastAuditQuery?.actor == "admin")
        #expect(adminRepo.lastAuditQuery?.limit == 200)

        let createWebhook = CreateWebhookUseCase(repository: adminRepo)
        let badWebhookUrl = await createWebhook(
            CreateWebhookParams(name: "Alert", preset: .ntfy, url: "ftp://bad.example.com", events: ["share.created"])
        )
        if case .error(.validationError(field: "url", _)) = badWebhookUrl {} else {
            Issue.record("Expected invalid webhook URL error")
        }
        let okWebhook = await createWebhook(
            CreateWebhookParams(
                name: "  Ntfy  ",
                preset: .ntfy,
                url: " https://ntfy.example.com/topic ",
                secret: "  ",
                events: ["share.created", " share.created ", "file.uploaded"]
            )
        )
        if case .success = okWebhook {
            #expect(adminRepo.lastCreateWebhookParams?.name == "Ntfy")
            #expect(adminRepo.lastCreateWebhookParams?.secret == nil)
            #expect(adminRepo.lastCreateWebhookParams?.events == ["share.created", "file.uploaded"])
        } else {
            Issue.record("Expected webhook creation success")
        }
    }

    @Test("Reactive SSOT streams emit updates for Auth, Shares, and RootFolders")
    func reactiveSsotStreamsAndUserRootValidation() async {
        let authRepo = FakeAuthRepository()
        let login = LoginUseCase(authRepository: authRepo)
        let logout = LogoutUseCase(authRepository: authRepo)
        let observeAuth = ObserveAuthStateUseCase(authRepository: authRepo)

        var authIterator = observeAuth().makeAsyncIterator()
        let initialAuth = await authIterator.next()
        #expect(initialAuth == false)
        _ = await login(serverUrl: "https://s.domaine.fr", username: "admin", password: "secret", deviceName: "iPhone")
        let afterLogin = await authIterator.next()
        #expect(afterLogin == true)
        _ = await logout()
        let afterLogout = await authIterator.next()
        #expect(afterLogout == false)

        let shareRepo = FakeShareRepository()
        let observeShares = ObserveSharesUseCase(shareRepository: shareRepo)
        let createCollection = CreateCollectionShareUseCase(shareRepository: shareRepo)
        var shareIterator = observeShares().makeAsyncIterator()
        let initialShares = await shareIterator.next()
        #expect(initialShares?.isEmpty == true)

        let badCollection = await createCollection(CreateCollectionShareParams(paths: ["  ", "/"]))
        if case .error(.validationError(field: "paths", _)) = badCollection {} else {
            Issue.record("Expected empty paths validation error")
        }
        let okCollection = await createCollection(
            CreateCollectionShareParams(
                paths: ["/Photos/a.jpg/", "Photos/a.jpg", "Docs/b.pdf"],
                title: "  Trip  "
            )
        )
        if case .success(let link) = okCollection {
            #expect(link.kind == .collection)
            #expect(link.collectionItemCount == 2)
        } else {
            Issue.record("Expected collection share creation success")
        }
        let updatedShares = await shareIterator.next()
        #expect(updatedShares?.count == 1)

        let rootRepo = FakeRootFolderRepository()
        let addRoot = AddRootFolderUseCase(rootFolderRepository: rootRepo)
        let updateRoot = UpdateRootFolderUseCase(rootFolderRepository: rootRepo)
        let observeRoots = ObserveRootFoldersUseCase(rootFolderRepository: rootRepo)
        let badRoot = await addRoot(name: "Bad/Alias", path: "/mnt/data")
        if case .error(.validationError(field: "name", _)) = badRoot {} else {
            Issue.record("Expected invalid root alias error")
        }
        let okRoot = await addRoot(name: "  Archive  ", path: "  /mnt/archive  ", isReadOnly: true)
        if case .success(let root) = okRoot, let rootId = root.id {
            #expect(observeRoots.currentValue.count == 1)
            let updatedRoot = await updateRoot(id: rootId, isReadOnly: false)
            if case .success(let next) = updatedRoot {
                #expect(next.isReadOnly == false)
            } else {
                Issue.record("Expected root update success")
            }
        } else {
            Issue.record("Expected root creation success")
        }

        let userRepo = FakeUserManagementRepository()
        let createUser = CreateUserUseCase(userManagementRepository: userRepo)
        let reset2fa = ResetUserTwoFactorUseCase(userManagementRepository: userRepo)
        let badUser = await createUser(username: "ab", password: "ValidPassword123", role: .user, rootPermissions: [])
        if case .error(.validationError(field: "username", _)) = badUser {} else {
            Issue.record("Expected invalid username error")
        }
        let badReset2fa = await reset2fa(id: "   ")
        if case .error(.validationError(field: "id", _)) = badReset2fa {} else {
            Issue.record("Expected blank id error")
        }
    }
}
