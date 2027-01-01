import Foundation
import PasserelleDomain

// MARK: - Auth & Users Mappers

internal extension AuthSessionDto {
    func toDomain() -> AuthSession {
        AuthSession(
            accessToken: accessToken,
            refreshToken: refreshToken,
            expiresInSeconds: expiresInSeconds,
            publicBaseUrl: publicBaseUrl,
            user: user?.toDomain()
        )
    }
}

internal extension UserSummaryDto {
    func toDomain() -> UserSummary {
        UserSummary(
            id: id,
            username: username,
            role: UserRole.fromApiValue(role)
        )
    }
}

internal extension UserRootPermissionDto {
    func toDomain() -> UserRootPermission {
        UserRootPermission(rootName: rootName, canWrite: canWrite)
    }
}

internal extension UserRootPermission {
    func toDto() -> UserRootPermissionDto {
        UserRootPermissionDto(rootName: rootName, canWrite: canWrite)
    }
}

internal extension LoginResponseDto {
    func toDomain() throws -> LoginResult {
        switch status {
        case "twoFactorRequired":
            guard let challengeToken else {
                throw MappingError.missingRequiredField("challengeToken")
            }
            return .twoFactorRequired(
                challengeToken: challengeToken,
                availableMethods: availableMethods.compactMap { TwoFactorMethod.fromApiValue($0) }
            )
        case "twoFactorSetupRequired":
            guard let challengeToken else {
                throw MappingError.missingRequiredField("challengeToken")
            }
            return .twoFactorSetupRequired(challengeToken: challengeToken)
        default:
            guard let accessToken else {
                throw MappingError.missingRequiredField("accessToken")
            }
            guard let refreshToken else {
                throw MappingError.missingRequiredField("refreshToken")
            }
            return .authenticated(
                session: AuthSession(
                    accessToken: accessToken,
                    refreshToken: refreshToken,
                    expiresInSeconds: expiresInSeconds ?? 900,
                    publicBaseUrl: publicBaseUrl ?? "",
                    user: user?.toDomain()
                )
            )
        }
    }
}

internal extension CurrentUserDto {
    func toDomain() throws -> CurrentUser {
        CurrentUser(
            id: id,
            username: username,
            role: UserRole.fromApiValue(role),
            rootPermissions: rootPermissions.map { $0.toDomain() },
            createdAt: try PasserelleDateCodec.parseRequired(createdAt),
            twoFactorEnabled: twoFactorEnabled,
            totpEnabled: totpEnabled,
            securityKeyCount: securityKeyCount,
            recoveryCodesRemaining: recoveryCodesRemaining,
            requireTwoFactor: requireTwoFactor,
            twoFactorEnforced: twoFactorEnforced
        )
    }
}

internal extension SessionDto {
    func toDomain() throws -> UserSessionInfo {
        UserSessionInfo(
            id: id,
            deviceName: deviceName,
            createdAt: try PasserelleDateCodec.parseRequired(createdAt),
            expiresAt: try PasserelleDateCodec.parseRequired(expiresAt),
            isCurrent: isCurrent
        )
    }
}

internal extension InvitePreviewDto {
    func toDomain() throws -> InvitePreview {
        InvitePreview(
            role: UserRole.fromApiValue(role),
            rootPermissions: rootPermissions.map { $0.toDomain() },
            expiresAt: try PasserelleDateCodec.parseRequired(expiresAt)
        )
    }
}

internal extension UserAccountDto {
    func toDomain() throws -> UserAccount {
        UserAccount(
            id: id,
            username: username,
            role: UserRole.fromApiValue(role),
            isActive: isActive,
            rootPermissions: rootPermissions.map { $0.toDomain() },
            createdAt: try PasserelleDateCodec.parseRequired(createdAt),
            twoFactorEnabled: twoFactorEnabled,
            requireTwoFactor: requireTwoFactor
        )
    }
}

internal extension InviteDto {
    func toDomain() throws -> UserInvite {
        UserInvite(
            id: id,
            role: UserRole.fromApiValue(role),
            rootPermissions: rootPermissions.map { $0.toDomain() },
            expiresAt: try PasserelleDateCodec.parseRequired(expiresAt),
            createdAt: try PasserelleDateCodec.parseRequired(createdAt)
        )
    }
}

internal extension CreatedInviteDto {
    func toDomain() throws -> CreatedInvite {
        CreatedInvite(
            id: id,
            token: token,
            role: UserRole.fromApiValue(role),
            rootPermissions: rootPermissions.map { $0.toDomain() },
            expiresAt: try PasserelleDateCodec.parseRequired(expiresAt),
            createdAt: try PasserelleDateCodec.parseRequired(createdAt)
        )
    }
}

// MARK: - Two-Factor & WebAuthn Mappers

internal extension SecurityKeyDto {
    func toDomain() throws -> SecurityKeyInfo {
        SecurityKeyInfo(
            id: id,
            name: name,
            createdAt: try PasserelleDateCodec.parseRequired(createdAt),
            lastUsedAt: try lastUsedAt.map(PasserelleDateCodec.parseRequired)
        )
    }
}

internal extension TwoFactorStatusDto {
    func toDomain() throws -> TwoFactorStatus {
        TwoFactorStatus(
            twoFactorEnabled: twoFactorEnabled,
            totpEnabled: totpEnabled,
            recoveryCodesRemaining: recoveryCodesRemaining,
            requireTwoFactor: requireTwoFactor,
            globalRequireTwoFactor: globalRequireTwoFactor,
            securityKeys: try securityKeys.map { try $0.toDomain() }
        )
    }
}

internal extension TotpSetupDto {
    func toDomain() -> TotpSetupData {
        TotpSetupData(secret: secret, otpauthUri: otpauthUri, qrSvg: qrSvg)
    }
}

internal extension OnboardingCompleteDto {
    func toDomain() -> OnboardingTwoFactorResult {
        OnboardingTwoFactorResult(session: auth.toDomain(), recoveryCodes: recoveryCodes)
    }
}

internal extension RegisterSecurityKeyResultDto {
    func toDomain() throws -> RegisterSecurityKeyResult {
        RegisterSecurityKeyResult(
            securityKey: try securityKey.toDomain(),
            recoveryCodes: recoveryCodes
        )
    }
}

internal extension SecurityPolicyDto {
    func toDomain() -> SecurityPolicy {
        SecurityPolicy(requireTwoFactorGlobal: requireTwoFactorGlobal)
    }
}

internal extension WebAuthnRegisterStartDto {
    func toDomain() -> WebAuthnCreationChallenge {
        WebAuthnCreationChallenge(
            challengeId: challengeId,
            challenge: options.challenge,
            rpName: options.rp.name,
            rpId: options.rp.id,
            userId: options.user.id,
            userName: options.user.name,
            userDisplayName: options.user.displayName,
            pubKeyCredParams: options.pubKeyCredParams.map {
                WebAuthnPubKeyCredParamModel(type: $0.type, alg: $0.alg)
            },
            excludeCredentials: options.excludeCredentials.map {
                WebAuthnCredentialDescriptorModel(type: $0.type, id: $0.id, transports: $0.transports)
            },
            residentKey: options.authenticatorSelection.residentKey,
            userVerification: options.authenticatorSelection.userVerification,
            timeout: options.timeout,
            attestation: options.attestation
        )
    }
}

internal extension WebAuthnAuthenticateStartDto {
    func toDomain() -> WebAuthnAssertionChallenge {
        WebAuthnAssertionChallenge(
            challengeId: challengeId,
            challenge: options.challenge,
            rpId: options.rpId,
            allowCredentials: options.allowCredentials.map {
                WebAuthnCredentialDescriptorModel(type: $0.type, id: $0.id, transports: $0.transports)
            },
            timeout: options.timeout,
            userVerification: options.userVerification
        )
    }
}

// MARK: - Files & Roots Mappers

internal extension BreadcrumbDto {
    func toDomain() -> Breadcrumb {
        Breadcrumb(name: name, path: path)
    }
}

internal extension FileItemDto {
    func toDomain() throws -> FileItem {
        FileItem(
            name: name,
            path: path,
            isDirectory: isDirectory,
            sizeBytes: sizeBytes,
            modifiedAt: try PasserelleDateCodec.parseRequired(modifiedAt),
            mimeType: mimeType,
            hasThumbnail: hasThumbnail,
            activeShareCount: activeShareCount,
            isWritable: isWritable
        )
    }
}

internal extension DirectoryContentDto {
    func toDomain() throws -> DirectoryContent {
        DirectoryContent(
            currentPath: currentPath,
            parentPath: parentPath,
            breadcrumbs: breadcrumbs.map { $0.toDomain() },
            entries: try entries.map { try $0.toDomain() },
            isWritable: isWritable
        )
    }
}

internal extension FileRenameResultDto {
    func toDomain() throws -> FileRenameResult {
        FileRenameResult(entry: try entry.toDomain(), updatedShareCount: updatedShareCount)
    }
}

internal extension FileDeletePreviewDto {
    func toDomain() -> FileDeletePreview {
        FileDeletePreview(affectedShareCount: affectedShareCount)
    }
}

internal extension FileDeleteResultDto {
    func toDomain() -> FileDeleteResult {
        FileDeleteResult(deletedCount: deletedCount, revokedShareCount: revokedShareCount)
    }
}

internal extension FileMoveResultDto {
    func toDomain() throws -> FileMoveResult {
        FileMoveResult(entries: try entries.map { try $0.toDomain() }, updatedShareCount: updatedShareCount)
    }
}

internal extension FileTextContentDto {
    func toDomain() throws -> FileTextContent {
        FileTextContent(
            path: path,
            name: name,
            content: content,
            sizeBytes: sizeBytes,
            modifiedAt: try PasserelleDateCodec.parseRequired(modifiedAt),
            isWritable: isWritable
        )
    }
}

internal extension SearchResponseDto {
    func toDomain() throws -> SearchResult {
        SearchResult(
            query: query,
            entries: try results.map { try $0.toDomain() },
            totalCount: totalCount,
            truncated: truncated
        )
    }
}

internal extension RootFolderDto {
    func toDomain() throws -> RootFolder {
        RootFolder(
            id: id,
            name: name,
            path: path,
            isStatic: isStatic,
            createdAt: try createdAt.map(PasserelleDateCodec.parseRequired),
            isReadOnly: isReadOnly,
            isOsReadOnly: isOsReadOnly
        )
    }
}

// MARK: - Shares Mappers

internal extension ShareDto {
    func toDomain() throws -> ShareLink {
        let parsedKind: ShareKind
        switch kind.lowercased() {
        case "uploadedfile", "uploaded_file":
            parsedKind = .uploadedFile
        case "text":
            parsedKind = .text
        case "collection":
            parsedKind = .collection
        default:
            parsedKind = .file
        }

        let parsedEncryptionMode = encryptionMode.flatMap { mode in
            EncryptionMode.allCases.first { $0.rawValue.caseInsensitiveCompare(mode) == .orderedSame }
        }

        return ShareLink(
            id: id,
            slug: slug,
            publicUrl: publicUrl,
            directDownloadUrl: directDownloadUrl,
            targetName: targetName,
            relativePath: relativePath,
            isDirectory: isDirectory,
            kind: parsedKind,
            allowFolderBrowse: allowFolderBrowse,
            collectionItemCount: collectionItemCount,
            fileSizeBytes: fileSizeBytes,
            mimeType: mimeType,
            isMarkdown: isMarkdown,
            isEncrypted: isEncrypted,
            encryptionMode: parsedEncryptionMode,
            encryptionIv: encryptionIv,
            encryptionSalt: encryptionSalt,
            hasPassword: hasPassword,
            expiresAt: try expiresAt.map(PasserelleDateCodec.parseRequired),
            maxDownloads: maxDownloads,
            downloadCount: downloadCount,
            isRevoked: isRevoked,
            isActive: isActive,
            createdAt: try PasserelleDateCodec.parseRequired(createdAt),
            lastAccessedAt: try lastAccessedAt.map(PasserelleDateCodec.parseRequired),
            createdByUsername: createdByUsername
        )
    }
}

internal extension CreateShareParams {
    func toDto() -> CreateShareRequestDto {
        CreateShareRequestDto(
            relativePath: relativePath,
            customSlug: customSlug,
            password: password,
            expiresInSeconds: expiresInSeconds,
            maxDownloads: maxDownloads,
            allowFolderBrowse: allowFolderBrowse
        )
    }
}

internal extension CreateCollectionShareParams {
    func toDto() -> CreateCollectionShareRequestDto {
        CreateCollectionShareRequestDto(
            paths: paths,
            title: title,
            customSlug: customSlug,
            password: password,
            expiresInSeconds: expiresInSeconds,
            maxDownloads: maxDownloads
        )
    }
}

internal extension UpdateShareParams {
    func toDto() -> UpdateShareRequestDto {
        UpdateShareRequestDto(
            isRevoked: isRevoked,
            expiresAt: expiresAt.map(PasserelleDateCodec.format),
            clearExpiration: clearExpiration,
            maxDownloads: maxDownloads,
            clearMaxDownloads: clearMaxDownloads,
            newPassword: newPassword,
            clearPassword: clearPassword,
            allowFolderBrowse: allowFolderBrowse
        )
    }
}

// MARK: - File Requests Mappers

internal extension FileRequestDto {
    func toDomain() throws -> FileRequest {
        FileRequest(
            id: id,
            slug: slug,
            publicUrl: publicUrl,
            title: title,
            description: description,
            destinationPath: destinationPath,
            hasPassword: hasPassword,
            expiresAt: try expiresAt.map(PasserelleDateCodec.parseRequired),
            maxFiles: maxFiles,
            uploadedFilesCount: uploadedFilesCount,
            maxFileSizeBytes: maxFileSizeBytes,
            maxTotalBytes: maxTotalBytes,
            uploadedTotalBytes: uploadedTotalBytes,
            allowedExtensions: allowedExtensions,
            isRevoked: isRevoked,
            isActive: isActive,
            createdAt: try PasserelleDateCodec.parseRequired(createdAt),
            lastUploadAt: try lastUploadAt.map(PasserelleDateCodec.parseRequired),
            createdByUsername: createdByUsername
        )
    }
}

internal extension CreateFileRequestParams {
    func toDto() -> CreateFileRequestBodyDto {
        CreateFileRequestBodyDto(
            destinationPath: destinationPath,
            title: title,
            description: description,
            customSlug: customSlug,
            password: password,
            expiresInSeconds: expiresInSeconds,
            maxFiles: maxFiles,
            maxFileSizeBytes: maxFileSizeBytes,
            maxTotalBytes: maxTotalBytes,
            allowedExtensions: allowedExtensions.isEmpty ? nil : allowedExtensions
        )
    }
}

internal extension UpdateFileRequestParams {
    func toDto() -> UpdateFileRequestBodyDto {
        UpdateFileRequestBodyDto(
            title: title,
            description: description,
            clearDescription: clearDescription,
            isRevoked: isRevoked,
            expiresAt: expiresAt.map(PasserelleDateCodec.format),
            clearExpiration: clearExpiration,
            maxFiles: maxFiles,
            clearMaxFiles: clearMaxFiles,
            maxFileSizeBytes: maxFileSizeBytes,
            clearMaxFileSizeBytes: clearMaxFileSizeBytes,
            maxTotalBytes: maxTotalBytes,
            clearMaxTotalBytes: clearMaxTotalBytes,
            allowedExtensions: allowedExtensions,
            clearAllowedExtensions: clearAllowedExtensions,
            newPassword: newPassword,
            clearPassword: clearPassword
        )
    }
}

// MARK: - API Tokens Mappers

internal extension ApiTokenDto {
    func toDomain() throws -> ApiTokenInfo {
        ApiTokenInfo(
            id: id,
            name: name,
            tokenPrefix: tokenPrefix,
            scopes: scopes.compactMap { ApiTokenScope.fromWireValue($0) },
            expiresAt: try expiresAt.map(PasserelleDateCodec.parseRequired),
            lastUsedAt: try lastUsedAt.map(PasserelleDateCodec.parseRequired),
            createdAt: try PasserelleDateCodec.parseRequired(createdAt)
        )
    }
}

internal extension CreatedApiTokenDto {
    func toDomain() throws -> CreatedApiToken {
        CreatedApiToken(token: try token.toDomain(), secret: secret)
    }
}

// MARK: - Admin Ops Mappers

internal extension AuditEventDto {
    func toDomain() throws -> AuditEvent {
        var mappedMetadata: [String: String] = [:]
        if let metadata {
            for (key, value) in metadata {
                if let str = value.stringRepresentation {
                    mappedMetadata[key] = str
                }
            }
        }
        return AuditEvent(
            id: id,
            createdAt: try PasserelleDateCodec.parseRequired(createdAt),
            eventType: eventType,
            actorUserId: actorUserId,
            actorUsername: actorUsername,
            targetType: targetType,
            targetId: targetId,
            summary: summary,
            ipRedacted: ipRedacted,
            metadata: mappedMetadata
        )
    }
}

internal extension AuditPageDto {
    func toDomain() throws -> AuditPage {
        AuditPage(
            events: try events.map { try $0.toDomain() },
            nextCursor: nextCursor
        )
    }
}

internal extension WebhookDto {
    func toDomain() throws -> Webhook {
        Webhook(
            id: id,
            name: name,
            preset: WebhookPreset.fromWireValue(preset),
            url: url,
            hasSecret: hasSecret,
            events: events,
            isEnabled: isEnabled,
            lastStatus: lastStatus,
            lastError: lastError,
            lastTriggeredAt: try lastTriggeredAt.map(PasserelleDateCodec.parseRequired),
            createdAt: try PasserelleDateCodec.parseRequired(createdAt)
        )
    }
}

internal extension CreateWebhookParams {
    func toDto() -> CreateWebhookBodyDto {
        CreateWebhookBodyDto(
            name: name,
            preset: preset.rawValue,
            url: url,
            secret: secret,
            events: events,
            isEnabled: isEnabled
        )
    }
}

internal extension UpdateWebhookParams {
    func toDto() -> UpdateWebhookBodyDto {
        UpdateWebhookBodyDto(
            name: name,
            preset: preset?.rawValue,
            url: url,
            secret: secret,
            clearSecret: clearSecret,
            events: events,
            isEnabled: isEnabled
        )
    }
}

internal extension WebhookTestResultDto {
    func toDomain() -> WebhookTestResult {
        WebhookTestResult(ok: ok, statusCode: statusCode, error: error)
    }
}

internal extension StorageStatsDto {
    func toDomain() -> StorageStats {
        StorageStats(
            dbBytes: dbBytes,
            uploadsBytes: uploadsBytes,
            thumbnailsBytes: thumbnailsBytes,
            expiredOrRevokedSharesCount: expiredOrRevokedSharesCount,
            orphanUploadsCount: orphanUploadsCount,
            orphanUploadsBytes: orphanUploadsBytes
        )
    }
}

internal extension StorageCleanupRequest {
    func toDto() -> StorageCleanupBodyDto {
        StorageCleanupBodyDto(
            purgeExpiredShares: purgeExpiredShares,
            purgeOrphanUploads: purgeOrphanUploads,
            clearThumbnailCache: clearThumbnailCache
        )
    }
}

internal extension StorageCleanupResultDto {
    func toDomain() -> StorageCleanupResult {
        StorageCleanupResult(freedBytes: freedBytes, removedItems: removedItems)
    }
}

internal extension Resource {
    func tryMap<R: Sendable>(_ transform: (T) throws -> R) -> Resource<R> {
        switch self {
        case .success(let value):
            do {
                return .success(try transform(value))
            } catch {
                return .error(.unexpectedError(details: error.localizedDescription))
            }
        case .error(let err):
            return .error(err)
        }
    }
}
