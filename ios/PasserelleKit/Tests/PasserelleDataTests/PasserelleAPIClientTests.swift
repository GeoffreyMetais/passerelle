import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
import Testing
@testable import PasserelleData
@testable import PasserelleDomain

@Suite("PasserelleAPIClient")
struct PasserelleAPIClientTests {
    @Test("All 32 API contract error codes map to expected AppError cases")
    func errorCodeMappingParity() {
        let cases: [(String, Int, AppError)] = [
            ("INVALID_CREDENTIALS", 401, .invalidCredentials),
            ("UNAUTHORIZED", 401, .unauthorized),
            ("TOKEN_EXPIRED", 401, .tokenExpired),
            ("FORBIDDEN", 403, .forbidden),
            ("FORBIDDEN_PATH", 403, .forbiddenPath),
            ("READ_ONLY", 403, .readOnly(message: "msg")),
            ("NOT_FOUND", 404, .notFound),
            ("ALREADY_EXISTS", 409, .alreadyExists(message: "msg")),
            ("CONFLICT", 409, .conflict(message: "msg")),
            ("INVALID_OPERATION", 400, .invalidOperation(message: "msg")),
            ("SLUG_ALREADY_EXISTS", 409, .slugAlreadyExists),
            ("RESERVED_SLUG", 400, .reservedSlug),
            ("ROOT_ALREADY_EXISTS", 409, .rootAlreadyExists),
            ("USER_ALREADY_EXISTS", 409, .userAlreadyExists),
            ("SETUP_ALREADY_COMPLETED", 409, .setupAlreadyCompleted),
            ("INVALID_INVITE", 400, .invalidInvite),
            ("INVITE_EXPIRED", 410, .inviteExpired),
            ("INVITE_ALREADY_USED", 410, .inviteAlreadyUsed),
            ("ACCOUNT_DISABLED", 403, .accountDisabled),
            ("LAST_ADMIN_PROTECTED", 409, .lastAdminProtected),
            ("VALIDATION_ERROR", 400, .validationError(field: "server", reason: "msg")),
            ("PAYLOAD_TOO_LARGE", 413, .payloadTooLarge),
            ("SHARE_EXPIRED", 410, .shareExpired),
            ("SHARE_REVOKED", 410, .shareRevoked),
            ("QUOTA_EXCEEDED", 410, .quotaExceeded),
            ("INVALID_PASSWORD", 401, .invalidPassword),
            ("INVALID_TWO_FACTOR_CODE", 401, .invalidTwoFactorCode),
            ("TWO_FACTOR_REQUIRED", 403, .twoFactorRequired),
            ("TWO_FACTOR_CHALLENGE_EXPIRED", 401, .twoFactorChallengeExpired),
            ("SECURITY_KEY_NOT_FOUND", 404, .securityKeyNotFound),
            ("RATE_LIMITED", 429, .rateLimited),
            ("INTERNAL_ERROR", 500, .serverError(statusCode: 500, serverMessage: "msg")),
        ]

        for (code, status, expected) in cases {
            let mapped = PasserelleAPIClient.mapApiError(
                statusCode: status,
                dto: ApiErrorDto(code: code, message: "msg")
            )
            #expect(mapped == expected, "Mismatch for error code \(code)")
        }

        #expect(PasserelleAPIClient.mapApiError(statusCode: 401, dto: nil) == .unauthorized)
        #expect(PasserelleAPIClient.mapApiError(statusCode: 403, dto: nil) == .forbiddenPath)
        #expect(PasserelleAPIClient.mapApiError(statusCode: 404, dto: nil) == .notFound)
        #expect(PasserelleAPIClient.mapApiError(statusCode: 409, dto: nil) == .slugAlreadyExists)
        #expect(PasserelleAPIClient.mapApiError(statusCode: 413, dto: nil) == .payloadTooLarge)
        #expect(PasserelleAPIClient.mapApiError(statusCode: 429, dto: nil) == .rateLimited)
    }

    @Test("ISO-8601 UTC date parser handles Z, fractional seconds, and timezone offsets")
    func isoDateParsing() {
        let plain = PasserelleDateCodec.parse("2026-11-27T09:30:00Z")
        let millis = PasserelleDateCodec.parse("2026-11-27T09:30:00.123Z")
        let nanos = PasserelleDateCodec.parse("2026-11-27T09:30:00.123456789Z")
        let offset = PasserelleDateCodec.parse("2026-11-27T09:30:00+00:00")

        #expect(plain != nil)
        #expect(millis != nil)
        #expect(nanos != nil)
        #expect(offset != nil)
        #expect(plain == offset)
        if let plain, let millis {
            #expect(abs(millis.timeIntervalSince(plain) - 0.123) < 0.001)
        }
        #expect(PasserelleDateCodec.parse("not-a-date") == nil)
    }

    @Test("Reactive 401 triggers single-flight token refresh and retries protected request")
    func reactiveRefreshAndRetryOn401() async {
        let transport = FakeHTTPTransport()
        let sessionStore = InMemorySessionStore()
        let urlProvider = ConfigurableServerUrlProvider(
            keyValueStore: InMemoryKeyValueStore(),
            defaultUrl: "https://share.example.com"
        )
        let now: Int64 = 1_700_000_000
        let initialToken = makeTestJWT(exp: now + 600)
        let refreshedToken = makeTestJWT(exp: now + 1800)

        sessionStore.save(
            StoredSession(
                accessToken: initialToken,
                refreshToken: "rt_initial",
                publicBaseUrl: "https://share.example.com"
            )
        )

        // 1) Initial protected call returns 401
        transport.enqueue(
            statusCode: 401,
            json: "{\"code\":\"TOKEN_EXPIRED\",\"message\":\"Expired\"}"
        )
        // 2) Refresh endpoint returns new tokens
        transport.enqueue(
            statusCode: 200,
            json: """
            {
              "accessToken": "\(refreshedToken)",
              "refreshToken": "rt_next",
              "expiresInSeconds": 900,
              "publicBaseUrl": "https://share.example.com"
            }
            """
        )
        // 3) Retried protected call succeeds
        transport.enqueue(
            statusCode: 200,
            json: "{\"roots\":[]}"
        )

        let client = PasserelleAPIClient(
            transport: transport,
            serverUrlProvider: urlProvider,
            sessionStore: sessionStore,
            nowEpochSeconds: { now }
        )

        let result: Resource<RootFoldersResponseDto> = await client.get(path: APIEndpoints.roots)
        if case .success(let response) = result {
            #expect(response.roots.isEmpty)
        } else {
            Issue.record("Expected success after token refresh, got \(result)")
        }

        let requests = transport.recordedRequests
        #expect(requests.count == 3)
        #expect(requests[0].value(forHTTPHeaderField: "Authorization") == "Bearer \(initialToken)")
        #expect(requests[1].url?.path == "/api/v1/auth/refresh")
        #expect(requests[1].value(forHTTPHeaderField: "Authorization") == nil)
        #expect(requests[2].value(forHTTPHeaderField: "Authorization") == "Bearer \(refreshedToken)")
        #expect(sessionStore.currentSession?.refreshToken == "rt_next")
    }

    @Test("Proactive refresh triggers before request when stored JWT is within expiry leeway")
    func proactiveRefreshWhenJwtExpired() async {
        let transport = FakeHTTPTransport()
        let sessionStore = InMemorySessionStore()
        let urlProvider = ConfigurableServerUrlProvider(
            keyValueStore: InMemoryKeyValueStore(),
            defaultUrl: "https://share.example.com"
        )
        let now: Int64 = 1_700_000_000
        let almostExpiredToken = makeTestJWT(exp: now + 10)
        let freshToken = makeTestJWT(exp: now + 900)

        sessionStore.save(
            StoredSession(
                accessToken: almostExpiredToken,
                refreshToken: "rt_1",
                publicBaseUrl: "https://share.example.com"
            )
        )

        transport.enqueue(
            statusCode: 200,
            json: """
            {
              "accessToken": "\(freshToken)",
              "refreshToken": "rt_2",
              "expiresInSeconds": 900,
              "publicBaseUrl": "https://share.example.com"
            }
            """
        )
        transport.enqueue(statusCode: 200, json: "{\"roots\":[]}")

        let client = PasserelleAPIClient(
            transport: transport,
            serverUrlProvider: urlProvider,
            sessionStore: sessionStore,
            nowEpochSeconds: { now }
        )

        let result: Resource<RootFoldersResponseDto> = await client.get(path: APIEndpoints.roots)
        if case .success = result {} else {
            Issue.record("Expected success after proactive refresh")
        }

        let requests = transport.recordedRequests
        #expect(requests.count == 2)
        #expect(requests[0].url?.path == "/api/v1/auth/refresh")
        #expect(requests[1].value(forHTTPHeaderField: "Authorization") == "Bearer \(freshToken)")
    }

    @Test("Transient network failure during refresh preserves session while permanent 401 clears it")
    func refreshFailureSessionInvalidationRules() async {
        let transport = FakeHTTPTransport()
        let sessionStore = InMemorySessionStore()
        let cache = InMemoryKeyValueStore()
        cache.putString(key: "passerelle_root_directory_cache_v1", value: "{}")
        let urlProvider = ConfigurableServerUrlProvider(
            keyValueStore: InMemoryKeyValueStore(),
            defaultUrl: "https://share.example.com"
        )
        let now: Int64 = 1_700_000_000
        let expiredToken = makeTestJWT(exp: now - 10)

        sessionStore.save(
            StoredSession(
                accessToken: expiredToken,
                refreshToken: "rt_1",
                publicBaseUrl: "https://share.example.com"
            )
        )

        // 1) Transient timeout on refresh, then 401 on protected request -> session MUST remain
        transport.enqueueError(URLError(.timedOut))
        transport.enqueue(statusCode: 401, json: "{\"code\":\"TOKEN_EXPIRED\",\"message\":\"Expired\"}")

        let client = PasserelleAPIClient(
            transport: transport,
            serverUrlProvider: urlProvider,
            sessionStore: sessionStore,
            localCache: cache,
            nowEpochSeconds: { now }
        )

        let transientRes: Resource<RootFoldersResponseDto> = await client.get(path: APIEndpoints.roots)
        if case .error(let err) = transientRes {
            #expect(err == .tokenExpired)
        } else {
            Issue.record("Expected tokenExpired error")
        }
        #expect(sessionStore.currentSession != nil)

        // 2) Permanent 401 on refresh -> session MUST be cleared and cache removed
        transport.enqueue(statusCode: 401, json: "{\"code\":\"UNAUTHORIZED\",\"message\":\"Invalid refresh\"}")
        let permanentRes: Resource<RootFoldersResponseDto> = await client.get(path: APIEndpoints.roots)
        if case .error(let err) = permanentRes {
            #expect(err == .unauthorized)
        } else {
            Issue.record("Expected unauthorized error")
        }
        #expect(sessionStore.currentSession == nil)
        #expect(cache.getString(key: "passerelle_root_directory_cache_v1") == nil)
    }

    @Test("Multipart upload constructs boundary, fields, and file part")
    func multipartUploadBodyEncoding() async {
        let transport = FakeHTTPTransport()
        let sessionStore = InMemorySessionStore()
        let urlProvider = ConfigurableServerUrlProvider(
            keyValueStore: InMemoryKeyValueStore(),
            defaultUrl: "https://share.example.com"
        )
        sessionStore.save(
            StoredSession(
                accessToken: "pat_token",
                refreshToken: "",
                publicBaseUrl: "https://share.example.com"
            )
        )
        transport.enqueue(statusCode: 201, json: "{\"entries\":[]}")

        let client = PasserelleAPIClient(
            transport: transport,
            serverUrlProvider: urlProvider,
            sessionStore: sessionStore
        )

        let res: Resource<UploadFilesResponseDto> = await client.uploadMultipart(
            path: APIEndpoints.filesUpload,
            fields: [
                ("destinationDir", "documents/Rapports"),
                ("overwrite", "true"),
            ],
            files: [
                MultipartFilePart(
                    fieldName: "file",
                    fileName: "hello.txt",
                    mimeType: "text/plain",
                    data: Data("hello world".utf8)
                ),
            ]
        )

        if case .success = res {} else {
            Issue.record("Expected upload success")
        }

        let req = transport.recordedRequests.first
        #expect(req?.httpMethod == "POST")
        let contentType = req?.value(forHTTPHeaderField: "Content-Type") ?? ""
        #expect(contentType.hasPrefix("multipart/form-data; boundary="))
        let bodyString = req?.httpBody.flatMap { String(data: $0, encoding: .utf8) } ?? ""
        #expect(bodyString.contains("name=\"destinationDir\""))
        #expect(bodyString.contains("documents/Rapports"))
        #expect(bodyString.contains("filename=\"hello.txt\""))
        #expect(bodyString.contains("Content-Type: text/plain"))
        #expect(bodyString.contains("hello world"))
    }
}
