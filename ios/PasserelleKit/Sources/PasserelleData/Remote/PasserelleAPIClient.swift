import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
import PasserelleDomain

/// Lightweight client-side JWT expiration checker avoiding unnecessary 401 round-trips.
/// Non-JWT or malformed tokens are treated as non-expired so server validation applies.
internal enum JwtExpiryChecker {
    static let defaultLeewaySeconds: Int64 = 30

    static func isExpired(
        _ token: String,
        nowEpochSeconds: Int64,
        leewaySeconds: Int64 = defaultLeewaySeconds
    ) -> Bool {
        let parts = token.split(separator: ".", omittingEmptySubsequences: false)
        guard parts.count == 3, !parts[1].isEmpty else {
            return false
        }
        guard let payloadData = decodeBase64Url(String(parts[1])) else {
            return false
        }
        guard let jsonObject = try? JSONSerialization.jsonObject(with: payloadData) as? [String: Any],
              let expValue = jsonObject["exp"] else {
            return false
        }
        let expSeconds: Int64
        if let intVal = expValue as? Int64 {
            expSeconds = intVal
        } else if let intVal = expValue as? Int {
            expSeconds = Int64(intVal)
        } else if let doubleVal = expValue as? Double {
            expSeconds = Int64(doubleVal)
        } else if let number = expValue as? NSNumber {
            expSeconds = number.int64Value
        } else {
            return false
        }
        return expSeconds <= nowEpochSeconds + leewaySeconds
    }

    private static func decodeBase64Url(_ input: String) -> Data? {
        var base64 = input
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        let remainder = base64.count % 4
        if remainder != 0 {
            base64 += String(repeating: "=", count: 4 - remainder)
        }
        return Data(base64Encoded: base64)
    }
}

/// Thread-safe ISO-8601 UTC date parser and formatter handling optional fractional seconds.
internal enum PasserelleDateCodec {
    static func parse(_ raw: String) -> Date? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }

        let normalized = normalizeFractionalSeconds(trimmed)
        let fractionalFormatter = makeFormatter(withFractionalSeconds: true)
        if let date = fractionalFormatter.date(from: normalized) {
            return date
        }
        let plainFormatter = makeFormatter(withFractionalSeconds: false)
        return plainFormatter.date(from: trimmed)
    }

    static func parseRequired(_ raw: String) throws -> Date {
        guard let date = parse(raw) else {
            throw MappingError.invalidDate(raw)
        }
        return date
    }

    static func format(_ date: Date) -> String {
        makeFormatter(withFractionalSeconds: true).string(from: date)
    }

    private static func makeFormatter(withFractionalSeconds: Bool) -> ISO8601DateFormatter {
        let formatter = ISO8601DateFormatter()
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.formatOptions = withFractionalSeconds
            ? [.withInternetDateTime, .withFractionalSeconds]
            : [.withInternetDateTime]
        return formatter
    }

    /// Normalizes arbitrary-precision fractional seconds (e.g. `.5` or `.123456789`) to 3-digit milliseconds
    /// so `ISO8601DateFormatter` behaves identically across Apple platforms and Linux.
    private static func normalizeFractionalSeconds(_ value: String) -> String {
        guard let dotIndex = value.firstIndex(of: ".") else {
            return value
        }
        let afterDot = value.index(after: dotIndex)
        var tzStart = value.endIndex
        var cursor = afterDot
        while cursor < value.endIndex {
            let ch = value[cursor]
            if ch == "Z" || ch == "z" || ch == "+" || ch == "-" {
                tzStart = cursor
                break
            }
            if !ch.isASCII || !ch.isNumber {
                return value
            }
            cursor = value.index(after: cursor)
        }
        let fraction = String(value[afterDot..<tzStart])
        let padded = fraction.padding(toLength: 3, withPad: "0", startingAt: 0)
        let millis = String(padded.prefix(3))
        let prefix = value[..<dotIndex]
        let suffix = value[tzStart..<value.endIndex]
        return "\(prefix).\(millis)\(suffix)"
    }
}

internal enum MappingError: Error, Sendable {
    case invalidDate(String)
    case missingRequiredField(String)
}

public struct MultipartFilePart: Sendable {
    public let fieldName: String
    public let fileName: String
    public let mimeType: String?
    public let data: Data

    public init(fieldName: String = "file", fileName: String, mimeType: String?, data: Data) {
        self.fieldName = fieldName
        self.fileName = fileName
        self.mimeType = mimeType
        self.data = data
    }
}

internal let rootDirectoryCacheKey = "passerelle_root_directory_cache_v1"

/// Core HTTP API client managing Bearer token injection, proactive & reactive 401 single-flight refresh,
/// multipart uploads, and normalized API error translation.
public actor PasserelleAPIClient {
    private enum RefreshOutcome: Sendable {
        case refreshed(StoredSession)
        case permanentFailure(AppError?)
        case transientFailure
    }

    private let transport: any HTTPTransport
    private let serverUrlProvider: any ServerUrlProvider
    private let sessionStore: any SessionStore
    private let localCache: (any LocalKeyValueStore)?
    private let nowEpochSeconds: @Sendable () -> Int64
    private let decoder: JSONDecoder
    private let encoder: JSONEncoder

    private var activeRefreshTask: Task<RefreshOutcome, Never>?
    private var transientRefreshFailedAccessToken: String?

    public init(
        transport: any HTTPTransport = URLSessionHTTPTransport(),
        serverUrlProvider: any ServerUrlProvider,
        sessionStore: any SessionStore,
        localCache: (any LocalKeyValueStore)? = nil,
        nowEpochSeconds: @escaping @Sendable () -> Int64 = { Int64(Date().timeIntervalSince1970) }
    ) {
        self.transport = transport
        self.serverUrlProvider = serverUrlProvider
        self.sessionStore = sessionStore
        self.localCache = localCache
        self.nowEpochSeconds = nowEpochSeconds
        self.decoder = JSONDecoder()
        self.encoder = JSONEncoder()
    }

    func resolvedBaseUrl() async -> String {
        trimTrailingSlashes(await serverUrlProvider.getServerUrl())
    }

    func get<Response: Decodable & Sendable>(
        path: String,
        queryItems: [URLQueryItem] = [],
        baseUrlOverride: String? = nil
    ) async -> Resource<Response> {
        await performJSON(
            method: "GET",
            path: path,
            queryItems: queryItems,
            bodyData: nil,
            baseUrlOverride: baseUrlOverride
        )
    }

    func post<Body: Encodable & Sendable, Response: Decodable & Sendable>(
        path: String,
        body: Body,
        queryItems: [URLQueryItem] = [],
        baseUrlOverride: String? = nil
    ) async -> Resource<Response> {
        do {
            let encoded = try encoder.encode(body)
            return await performJSON(
                method: "POST",
                path: path,
                queryItems: queryItems,
                bodyData: encoded,
                baseUrlOverride: baseUrlOverride
            )
        } catch {
            return .error(.unexpectedError(details: error.localizedDescription))
        }
    }

    func postEmptyBody<Response: Decodable & Sendable>(
        path: String,
        baseUrlOverride: String? = nil
    ) async -> Resource<Response> {
        await performJSON(
            method: "POST",
            path: path,
            queryItems: [],
            bodyData: nil,
            baseUrlOverride: baseUrlOverride
        )
    }

    func postVoid<Body: Encodable & Sendable>(
        path: String,
        body: Body,
        baseUrlOverride: String? = nil
    ) async -> Resource<Void> {
        do {
            let encoded = try encoder.encode(body)
            return await performVoid(
                method: "POST",
                path: path,
                bodyData: encoded,
                baseUrlOverride: baseUrlOverride
            )
        } catch {
            return .error(.unexpectedError(details: error.localizedDescription))
        }
    }

    func postEmptyVoid(path: String, baseUrlOverride: String? = nil) async -> Resource<Void> {
        await performVoid(
            method: "POST",
            path: path,
            bodyData: nil,
            baseUrlOverride: baseUrlOverride
        )
    }

    func patch<Body: Encodable & Sendable, Response: Decodable & Sendable>(
        path: String,
        body: Body,
        baseUrlOverride: String? = nil
    ) async -> Resource<Response> {
        do {
            let encoded = try encoder.encode(body)
            return await performJSON(
                method: "PATCH",
                path: path,
                queryItems: [],
                bodyData: encoded,
                baseUrlOverride: baseUrlOverride
            )
        } catch {
            return .error(.unexpectedError(details: error.localizedDescription))
        }
    }

    func put<Body: Encodable & Sendable, Response: Decodable & Sendable>(
        path: String,
        body: Body,
        baseUrlOverride: String? = nil
    ) async -> Resource<Response> {
        do {
            let encoded = try encoder.encode(body)
            return await performJSON(
                method: "PUT",
                path: path,
                queryItems: [],
                bodyData: encoded,
                baseUrlOverride: baseUrlOverride
            )
        } catch {
            return .error(.unexpectedError(details: error.localizedDescription))
        }
    }

    func deleteVoid(path: String, baseUrlOverride: String? = nil) async -> Resource<Void> {
        await performVoid(
            method: "DELETE",
            path: path,
            bodyData: nil,
            baseUrlOverride: baseUrlOverride
        )
    }

    func getData(
        path: String,
        queryItems: [URLQueryItem] = [],
        baseUrlOverride: String? = nil
    ) async -> Resource<Data> {
        await execute(
            method: "GET",
            path: path,
            queryItems: queryItems,
            bodyData: nil,
            contentType: nil,
            baseUrlOverride: baseUrlOverride
        ) { data in
            data
        }
    }

    func getText(
        path: String,
        queryItems: [URLQueryItem] = [],
        baseUrlOverride: String? = nil
    ) async -> Resource<String> {
        await execute(
            method: "GET",
            path: path,
            queryItems: queryItems,
            bodyData: nil,
            contentType: nil,
            baseUrlOverride: baseUrlOverride
        ) { data in
            String(data: data, encoding: .utf8) ?? ""
        }
    }

    func uploadMultipart<Response: Decodable & Sendable>(
        path: String,
        fields: [(String, String)],
        files: [MultipartFilePart],
        baseUrlOverride: String? = nil
    ) async -> Resource<Response> {
        let boundary = "Passerelle-\(UUID().uuidString)"
        let body = buildMultipartBody(boundary: boundary, fields: fields, files: files)
        return await execute(
            method: "POST",
            path: path,
            queryItems: [],
            bodyData: body,
            contentType: "multipart/form-data; boundary=\(boundary)",
            baseUrlOverride: baseUrlOverride
        ) { data in
            try self.decoder.decode(Response.self, from: data)
        }
    }

    // MARK: - Core Execution & Token Refresh

    private func performJSON<Response: Decodable & Sendable>(
        method: String,
        path: String,
        queryItems: [URLQueryItem],
        bodyData: Data?,
        baseUrlOverride: String?
    ) async -> Resource<Response> {
        await execute(
            method: method,
            path: path,
            queryItems: queryItems,
            bodyData: bodyData,
            contentType: bodyData != nil ? "application/json" : nil,
            baseUrlOverride: baseUrlOverride
        ) { data in
            try self.decoder.decode(Response.self, from: data)
        }
    }

    private func performVoid(
        method: String,
        path: String,
        bodyData: Data?,
        baseUrlOverride: String?
    ) async -> Resource<Void> {
        await execute(
            method: method,
            path: path,
            queryItems: [],
            bodyData: bodyData,
            contentType: bodyData != nil ? "application/json" : nil,
            baseUrlOverride: baseUrlOverride
        ) { _ in
            ()
        }
    }

    private func execute<T: Sendable>(
        method: String,
        path: String,
        queryItems: [URLQueryItem],
        bodyData: Data?,
        contentType: String?,
        baseUrlOverride: String?,
        decode: @Sendable (Data) throws -> T
    ) async -> Resource<T> {
        let baseUrl: String
        if let baseUrlOverride {
            baseUrl = trimTrailingSlashes(baseUrlOverride)
        } else {
            baseUrl = await resolvedBaseUrl()
        }

        guard let url = buildURL(baseUrl: baseUrl, path: path, queryItems: queryItems) else {
            return .error(.validationError(field: "serverUrl", reason: "Invalid URL"))
        }

        let isProtected = Self.isProtectedApiPath(path)
        let isCredentialCheck = Self.isCredentialCheckEndpoint(path)
        var sentAccessToken: String?

        if isProtected, let stored = sessionStore.currentSession {
            if !stored.refreshToken.isEmpty &&
                JwtExpiryChecker.isExpired(stored.accessToken, nowEpochSeconds: nowEpochSeconds()) {
                let refreshResult = await performTokenRefresh(
                    baseUrl: baseUrl,
                    failedAccessToken: stored.accessToken,
                    fallbackRefreshToken: stored.refreshToken
                )
                switch refreshResult {
                case .refreshed(let updated):
                    sentAccessToken = updated.accessToken
                case .permanentFailure(let refreshError):
                    if let refreshError {
                        return .error(refreshError)
                    }
                    sentAccessToken = sessionStore.currentSession?.accessToken
                case .transientFailure:
                    sentAccessToken = sessionStore.currentSession?.accessToken ?? stored.accessToken
                }
            } else {
                sentAccessToken = stored.accessToken
            }
        }

        let firstResult = await sendSingleRequest(
            method: method,
            url: url,
            accessToken: isProtected ? sentAccessToken : nil,
            bodyData: bodyData,
            contentType: contentType
        )

        switch firstResult {
        case .success(let (data, response)):
            if response.statusCode == 401 && isProtected && !isCredentialCheck {
                let fallbackRefresh = sessionStore.currentSession?.refreshToken
                let refreshOutcome = await performTokenRefresh(
                    baseUrl: baseUrl,
                    failedAccessToken: sentAccessToken,
                    fallbackRefreshToken: fallbackRefresh
                )
                switch refreshOutcome {
                case .refreshed(let updated):
                    let retryResult = await sendSingleRequest(
                        method: method,
                        url: url,
                        accessToken: updated.accessToken,
                        bodyData: bodyData,
                        contentType: contentType
                    )
                    return processAttempt(
                        retryResult,
                        isProtected: isProtected,
                        isCredentialCheck: isCredentialCheck,
                        sentAccessToken: updated.accessToken,
                        decode: decode
                    )
                case .permanentFailure(let refreshError):
                    if let refreshError {
                        return .error(refreshError)
                    }
                    return processAttempt(
                        firstResult,
                        isProtected: isProtected,
                        isCredentialCheck: isCredentialCheck,
                        sentAccessToken: sentAccessToken,
                        decode: decode
                    )
                case .transientFailure:
                    return processAttempt(
                        firstResult,
                        isProtected: isProtected,
                        isCredentialCheck: isCredentialCheck,
                        sentAccessToken: sentAccessToken,
                        decode: decode
                    )
                }
            }
            return processAttempt(
                firstResult,
                isProtected: isProtected,
                isCredentialCheck: isCredentialCheck,
                sentAccessToken: sentAccessToken,
                decode: decode
            )

        case .failure(let appError):
            return .error(appError)
        }
    }

    private func processAttempt<T: Sendable>(
        _ attempt: Result<(Data, HTTPURLResponse), AppError>,
        isProtected: Bool,
        isCredentialCheck: Bool,
        sentAccessToken: String?,
        decode: (Data) throws -> T
    ) -> Resource<T> {
        switch attempt {
        case .failure(let error):
            return .error(error)
        case .success(let (data, response)):
            if (200..<300).contains(response.statusCode) {
                do {
                    return .success(try decode(data))
                } catch {
                    return .error(.unexpectedError(details: error.localizedDescription))
                }
            }

            if response.statusCode == 401 && isProtected && !isCredentialCheck {
                let failedTransiently = sentAccessToken != nil && sentAccessToken == transientRefreshFailedAccessToken
                if !failedTransiently {
                    transientRefreshFailedAccessToken = nil
                    invalidateSession()
                }
            }

            let errorDto = try? decoder.decode(ApiErrorDto.self, from: data)
            return .error(Self.mapApiError(statusCode: response.statusCode, dto: errorDto))
        }
    }

    private func sendSingleRequest(
        method: String,
        url: URL,
        accessToken: String?,
        bodyData: Data?,
        contentType: String?
    ) async -> Result<(Data, HTTPURLResponse), AppError> {
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.timeoutInterval = 30
        if let contentType {
            request.setValue(contentType, forHTTPHeaderField: "Content-Type")
        }
        if let accessToken, !accessToken.isEmpty {
            request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
        }
        request.httpBody = bodyData

        do {
            let (data, response) = try await transport.send(request)
            return .success((data, response))
        } catch let urlError as URLError {
            if urlError.code == .timedOut {
                return .failure(.timeoutError)
            }
            return .failure(.networkError)
        } catch {
            return .failure(.networkError)
        }
    }

    private func performTokenRefresh(
        baseUrl: String,
        failedAccessToken: String?,
        fallbackRefreshToken: String?
    ) async -> RefreshOutcome {
        if let existingTask = activeRefreshTask {
            return await existingTask.value
        }

        let task = Task<RefreshOutcome, Never> { [self] in
            await self.executeSingleFlightRefresh(
                baseUrl: baseUrl,
                failedAccessToken: failedAccessToken,
                fallbackRefreshToken: fallbackRefreshToken
            )
        }
        activeRefreshTask = task
        let outcome = await task.value
        activeRefreshTask = nil
        return outcome
    }

    private func executeSingleFlightRefresh(
        baseUrl: String,
        failedAccessToken: String?,
        fallbackRefreshToken: String?
    ) async -> RefreshOutcome {
        let currentSession = sessionStore.currentSession
        if let currentSession,
           let failedAccessToken,
           currentSession.accessToken != failedAccessToken,
           !JwtExpiryChecker.isExpired(currentSession.accessToken, nowEpochSeconds: nowEpochSeconds()) {
            return .refreshed(currentSession)
        }

        let currentAccessToken = currentSession?.accessToken ?? failedAccessToken
        let candidateRefresh = currentSession?.refreshToken ?? fallbackRefreshToken
        guard let refreshToken = candidateRefresh?.trimmingCharacters(in: .whitespacesAndNewlines),
              !refreshToken.isEmpty else {
            transientRefreshFailedAccessToken = nullSessionToken()
            invalidateSession()
            return .permanentFailure(nil)
        }

        guard !baseUrl.isEmpty,
              let refreshUrl = buildURL(baseUrl: baseUrl, path: APIEndpoints.authRefresh, queryItems: []) else {
            transientRefreshFailedAccessToken = currentAccessToken
            return .transientFailure
        }

        guard let payload = try? encoder.encode(RefreshRequestDto(refreshToken: refreshToken)) else {
            transientRefreshFailedAccessToken = currentAccessToken
            return .transientFailure
        }

        let attempt = await sendSingleRequest(
            method: "POST",
            url: refreshUrl,
            accessToken: nil,
            bodyData: payload,
            contentType: "application/json"
        )

        switch attempt {
        case .success(let (data, response)):
            if (200..<300).contains(response.statusCode),
               let sessionDto = try? decoder.decode(AuthSessionDto.self, from: data) {
                transientRefreshFailedAccessToken = nil
                let next = StoredSession(
                    accessToken: sessionDto.accessToken,
                    refreshToken: sessionDto.refreshToken,
                    publicBaseUrl: sessionDto.publicBaseUrl
                )
                sessionStore.save(next)
                return .refreshed(next)
            }

            if response.statusCode == 408 || response.statusCode == 429 || response.statusCode >= 500 {
                transientRefreshFailedAccessToken = currentAccessToken
                return .transientFailure
            }

            transientRefreshFailedAccessToken = nil
            invalidateSession()
            let dto = try? decoder.decode(ApiErrorDto.self, from: data)
            return .permanentFailure(Self.mapApiError(statusCode: response.statusCode, dto: dto))

        case .failure:
            transientRefreshFailedAccessToken = currentAccessToken
            return .transientFailure
        }
    }

    private func nullSessionToken() -> String? { nil }

    private func invalidateSession() {
        sessionStore.clear()
        localCache?.remove(key: rootDirectoryCacheKey)
    }

    // MARK: - Path & URL Helpers

    static func isProtectedApiPath(_ path: String) -> Bool {
        !path.hasSuffix(APIEndpoints.authLogin) &&
            !path.hasSuffix(APIEndpoints.authRefresh) &&
            !path.hasSuffix(APIEndpoints.authStatus) &&
            !path.hasSuffix(APIEndpoints.authSetup) &&
            !path.hasSuffix(APIEndpoints.twoFactorVerify) &&
            !path.contains("/api/v1/auth/2fa/webauthn/authenticate/") &&
            !path.contains("/api/v1/auth/2fa/onboarding/") &&
            !path.contains("/api/v1/invites/") &&
            !path.hasSuffix(APIEndpoints.health)
    }

    static func isCredentialCheckEndpoint(_ path: String) -> Bool {
        path.hasSuffix(APIEndpoints.authPassword) ||
            path.hasSuffix(APIEndpoints.twoFactorTotpConfirm) ||
            path.hasSuffix(APIEndpoints.twoFactorTotpDisable) ||
            path.hasSuffix(APIEndpoints.twoFactorRecoveryCodesRegenerate) ||
            path.hasSuffix(APIEndpoints.twoFactorWebAuthnRegisterFinish)
    }

    private func buildURL(baseUrl: String, path: String, queryItems: [URLQueryItem]) -> URL? {
        let normalizedBase = trimTrailingSlashes(baseUrl)
        guard !normalizedBase.isEmpty else { return nil }
        let normalizedPath = path.hasPrefix("/") ? path : "/\(path)"
        guard var components = URLComponents(string: "\(normalizedBase)\(normalizedPath)") else {
            return nil
        }
        if !queryItems.isEmpty {
            components.queryItems = queryItems
        }
        return components.url
    }

    private func trimTrailingSlashes(_ value: String) -> String {
        var trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        while trimmed.hasSuffix("/") {
            trimmed.removeLast()
        }
        return trimmed
    }

    private func buildMultipartBody(
        boundary: String,
        fields: [(String, String)],
        files: [MultipartFilePart]
    ) -> Data {
        var data = Data()
        let lineBreak = "\r\n"

        for (name, value) in fields {
            data.append(Data("--\(boundary)\(lineBreak)".utf8))
            data.append(Data("Content-Disposition: form-data; name=\"\(name)\"\(lineBreak)\(lineBreak)".utf8))
            data.append(Data("\(value)\(lineBreak)".utf8))
        }

        for file in files {
            let safeName = file.fileName.replacingOccurrences(of: "\"", with: "_")
            let mime = (file.mimeType?.isEmpty == false ? file.mimeType : nil) ?? "application/octet-stream"
            data.append(Data("--\(boundary)\(lineBreak)".utf8))
            data.append(Data("Content-Disposition: form-data; name=\"\(file.fieldName)\"; filename=\"\(safeName)\"\(lineBreak)".utf8))
            data.append(Data("Content-Type: \(mime)\(lineBreak)\(lineBreak)".utf8))
            data.append(file.data)
            data.append(Data(lineBreak.utf8))
        }

        data.append(Data("--\(boundary)--\(lineBreak)".utf8))
        return data
    }

    // MARK: - Canonical API Error Mapping

    static func mapApiError(statusCode: Int, dto: ApiErrorDto?) -> AppError {
        if let dto {
            switch dto.code {
            case "INVALID_CREDENTIALS": return .invalidCredentials
            case "UNAUTHORIZED": return .unauthorized
            case "TOKEN_EXPIRED": return .tokenExpired
            case "FORBIDDEN": return .forbidden
            case "FORBIDDEN_PATH": return .forbiddenPath
            case "READ_ONLY": return .readOnly(message: dto.message)
            case "NOT_FOUND": return .notFound
            case "ALREADY_EXISTS": return .alreadyExists(message: dto.message)
            case "CONFLICT": return .conflict(message: dto.message)
            case "INVALID_OPERATION": return .invalidOperation(message: dto.message)
            case "SLUG_ALREADY_EXISTS": return .slugAlreadyExists
            case "RESERVED_SLUG": return .reservedSlug
            case "ROOT_ALREADY_EXISTS": return .rootAlreadyExists
            case "USER_ALREADY_EXISTS": return .userAlreadyExists
            case "SETUP_ALREADY_COMPLETED": return .setupAlreadyCompleted
            case "INVALID_INVITE": return .invalidInvite
            case "INVITE_EXPIRED": return .inviteExpired
            case "INVITE_ALREADY_USED": return .inviteAlreadyUsed
            case "ACCOUNT_DISABLED": return .accountDisabled
            case "LAST_ADMIN_PROTECTED": return .lastAdminProtected
            case "VALIDATION_ERROR": return .validationError(field: "server", reason: dto.message)
            case "PAYLOAD_TOO_LARGE": return .payloadTooLarge
            case "SHARE_EXPIRED": return .shareExpired
            case "SHARE_REVOKED": return .shareRevoked
            case "QUOTA_EXCEEDED": return .quotaExceeded
            case "INVALID_PASSWORD": return .invalidPassword
            case "INVALID_TWO_FACTOR_CODE": return .invalidTwoFactorCode
            case "TWO_FACTOR_REQUIRED": return .twoFactorRequired
            case "TWO_FACTOR_CHALLENGE_EXPIRED": return .twoFactorChallengeExpired
            case "SECURITY_KEY_NOT_FOUND": return .securityKeyNotFound
            case "RATE_LIMITED": return .rateLimited
            case "INTERNAL_ERROR": return .serverError(statusCode: statusCode, serverMessage: dto.message)
            default: break
            }
        }

        switch statusCode {
        case 401: return .unauthorized
        case 403: return .forbiddenPath
        case 404: return .notFound
        case 409: return .slugAlreadyExists
        case 413: return .payloadTooLarge
        case 429: return .rateLimited
        default: return .serverError(statusCode: statusCode, serverMessage: dto?.message)
        }
    }
}
