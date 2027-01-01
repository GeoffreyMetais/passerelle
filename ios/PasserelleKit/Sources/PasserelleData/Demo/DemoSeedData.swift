import Foundation

internal struct DemoPersistedState: Codable, Sendable {
    var nextId: Int64
    var isAuthenticated: Bool
    var roots: [DemoRootDto]
    var nodes: [DemoNodeDto]
    var shares: [DemoShareDto]
    var fileRequests: [DemoFileRequestDto]
    var users: [DemoUserDto]
    var invites: [DemoInviteDto]
    var sessions: [DemoSessionDto]
    var webhooks: [DemoWebhookDto]
    var apiTokens: [DemoApiTokenDto]
    var auditEvents: [DemoAuditEventDto]
    var totpEnabled: Bool
    var recoveryCodesRemaining: Int
    var globalRequireTwoFactor: Bool
    var storageThumbnailsBytes: Int64
    var storageOrphanUploadsCount: Int64
    var storageOrphanUploadsBytes: Int64
}

internal struct DemoRootDto: Codable, Sendable {
    var id: String?
    var name: String
    var path: String
    var isStatic: Bool
    var createdAtEpochMs: Int64?
    var isReadOnly: Bool
    var isOsReadOnly: Bool
}

internal struct DemoNodeDto: Codable, Sendable {
    var path: String
    var isDirectory: Bool
    var sizeBytes: Int64?
    var modifiedAtEpochMs: Int64
    var mimeType: String?
    var hasThumbnail: Bool
    var textContent: String?
    var sceneKey: String?
    var base64Bytes: String?
}

internal struct DemoShareDto: Codable, Sendable {
    var id: String
    var slug: String
    var targetName: String
    var relativePath: String
    var isDirectory: Bool
    var kind: String
    var allowFolderBrowse: Bool
    var collectionItemCount: Int
    var fileSizeBytes: Int64?
    var mimeType: String?
    var isMarkdown: Bool
    var isEncrypted: Bool
    var encryptionMode: String?
    var encryptionIv: String?
    var encryptionSalt: String?
    var hasPassword: Bool
    var expiresAtEpochMs: Int64?
    var maxDownloads: Int?
    var downloadCount: Int
    var isRevoked: Bool
    var createdAtEpochMs: Int64
    var lastAccessedAtEpochMs: Int64?
    var createdByUsername: String?
}

internal struct DemoFileRequestDto: Codable, Sendable {
    var id: String
    var slug: String
    var title: String
    var description: String?
    var destinationPath: String
    var hasPassword: Bool
    var expiresAtEpochMs: Int64?
    var maxFiles: Int64?
    var uploadedFilesCount: Int64
    var maxFileSizeBytes: Int64?
    var maxTotalBytes: Int64?
    var uploadedTotalBytes: Int64
    var allowedExtensions: [String]
    var isRevoked: Bool
    var createdAtEpochMs: Int64
    var lastUploadAtEpochMs: Int64?
    var createdByUsername: String?
}

internal struct DemoUserRootPermissionDto: Codable, Sendable {
    var rootName: String
    var canWrite: Bool
}

internal struct DemoUserDto: Codable, Sendable {
    var id: String
    var username: String
    var role: String
    var isActive: Bool
    var rootPermissions: [DemoUserRootPermissionDto]
    var createdAtEpochMs: Int64
    var twoFactorEnabled: Bool
    var requireTwoFactor: Bool
}

internal struct DemoInviteDto: Codable, Sendable {
    var id: String
    var role: String
    var rootPermissions: [DemoUserRootPermissionDto]
    var expiresAtEpochMs: Int64
    var createdAtEpochMs: Int64
}

internal struct DemoSessionDto: Codable, Sendable {
    var id: String
    var deviceName: String
    var createdAtEpochMs: Int64
    var expiresAtEpochMs: Int64
    var isCurrent: Bool
}

internal struct DemoWebhookDto: Codable, Sendable {
    var id: String
    var name: String
    var preset: String
    var url: String
    var hasSecret: Bool
    var events: [String]
    var isEnabled: Bool
    var lastStatus: Int?
    var lastError: String?
    var lastTriggeredAtEpochMs: Int64?
    var createdAtEpochMs: Int64
}

internal struct DemoApiTokenDto: Codable, Sendable {
    var id: String
    var name: String
    var tokenPrefix: String
    var scopes: [String]
    var expiresAtEpochMs: Int64?
    var lastUsedAtEpochMs: Int64?
    var createdAtEpochMs: Int64
}

internal struct DemoAuditEventDto: Codable, Sendable {
    var id: String
    var createdAtEpochMs: Int64
    var eventType: String
    var actorUserId: String?
    var actorUsername: String?
    var targetType: String?
    var targetId: String?
    var summary: String
    var ipRedacted: String?
}

internal enum DemoSeedData {
    static let publicBaseUrl = "https://demo.passerelle.app"

    private static let minuteMs: Int64 = 60_000
    private static let hourMs: Int64 = 3_600_000
    private static let dayMs: Int64 = 86_400_000

    static func createInitialState(now: Date) -> DemoPersistedState {
        let nowMs = Int64(now.timeIntervalSince1970 * 1000)

        let readmeContent = """
        # Welcome to the Passerelle Interactive Demo

        This interactive demo runs the real **Passerelle iOS** client backed by an in-memory store.

        ## What you can try right now

        - **Browse roots**: `documents` is writable (`:rw`), while `media` is mounted read-only (`:ro`).
        - **Upload files**: Import files into `documents` to see progress and instant listings.
        - **Edit Markdown & text**: Open any `.md` or `.txt` file to preview or edit it live.
        - **Preview images**: Open `media/Photos/` to inspect generated thumbnails and full previews.
        - **Create share links**: Share a file, folder, multi-item collection, or encrypted Markdown secret, and display its QR code.
        - **Explore Settings**: Manage root folders, file requests, API tokens, webhooks, audit logs, and storage cleanup.

        Use the **Reset Demo** action at any time to restore the initial sample dataset.
        """

        let archContent = """
        # Passerelle Architecture Notes

        Passerelle splits responsibilities across three clean layers:

        1. **Rust Backend (`axum` + `sqlx`)** — Read-only path guards, on-the-fly ZIP64 streaming, Argon2id auth, TOTP & WebAuthn 2FA.
        2. **Native Mobile & Web Clients** — Shared clean domain contracts, reactive repositories,
           and Material 3 / Liquid Glass adaptive UI.
        3. **Official CLI (`passerelle-cli`)** — Scriptable uploads and shares using scoped Personal Access Tokens.

        | Root | Mode | Typical Use |
        | --- | --- | --- |
        | `documents` | `:rw` | Team collaboration, uploads & file requests |
        | `media` | `:ro` | Immutable photo galleries & release archives |
        """

        let notesContent = """
        Meeting Notes — Q4 Infrastructure Review
        ========================================

        - Enable read-only mount on /data/media
        - Share Q4-2026-Summary.pdf with finance (7-day expiry, password required)
        - Create dropbox request for client invoices in documents/Rapports
        - Rotate CI release API token every 90 days
        """

        let specsApiContent = """
        # API Highlights

        - `GET /api/v1/files?path=...` — Browse directories with sorting and hidden-file toggle.
        - `POST /api/v1/shares` — Create links with custom slugs, expiry, download quotas, and passwords.
        - `POST /api/v1/requests` — Create account-free upload dropboxes.
        - `GET /d/{slug}` — Stream files with `Range` support or folders as ZIP64 on the fly.
        """

        let checklistContent = """
        # Deployment Checklist

        - [x] Mount static folders with `:ro` where writes are not needed
        - [x] Configure HTTPS reverse proxy & `PUBLIC_BASE_URL`
        - [x] Enable 2FA (TOTP or security key) for admin accounts
        - [ ] Schedule weekly cleanup of expired shares
        """

        let composeExample = """
        services:
          backend:
            image: ghcr.io/geoffreymetais/passerelle-backend:latest
            volumes:
              - /srv/documents:/data/documents:rw
              - /srv/media:/data/media:ro
          web:
            image: ghcr.io/geoffreymetais/passerelle-web:latest
            environment:
              - PASSERELLE_API_URL=https://share.example.org
        """

        let csvBudget = """
        Category,Q1,Q2,Q3,Q4
        Hosting,420,420,450,450
        Backups,180,190,195,210
        Domains,60,0,0,60
        Total,660,610,645,720
        """

        let roots = [
            DemoRootDto(
                id: "root-documents",
                name: "documents",
                path: "/data/documents",
                isStatic: true,
                createdAtEpochMs: nowMs - 45 * dayMs,
                isReadOnly: false,
                isOsReadOnly: false
            ),
            DemoRootDto(
                id: "root-media",
                name: "media",
                path: "/data/media",
                isStatic: true,
                createdAtEpochMs: nowMs - 45 * dayMs,
                isReadOnly: true,
                isOsReadOnly: true
            ),
        ]

        let nodes = [
            DemoNodeDto(
                path: "documents/Rapports",
                isDirectory: true,
                sizeBytes: nil,
                modifiedAtEpochMs: nowMs - 2 * hourMs,
                mimeType: nil,
                hasThumbnail: false,
                textContent: nil,
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "documents/Templates",
                isDirectory: true,
                sizeBytes: nil,
                modifiedAtEpochMs: nowMs - 1 * dayMs,
                mimeType: nil,
                hasThumbnail: false,
                textContent: nil,
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "documents/README.md",
                isDirectory: false,
                sizeBytes: Int64(readmeContent.utf8.count),
                modifiedAtEpochMs: nowMs - 25 * minuteMs,
                mimeType: "text/markdown",
                hasThumbnail: false,
                textContent: readmeContent,
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "documents/Architecture-Passerelle.md",
                isDirectory: false,
                sizeBytes: Int64(archContent.utf8.count),
                modifiedAtEpochMs: nowMs - 4 * hourMs,
                mimeType: "text/markdown",
                hasThumbnail: false,
                textContent: archContent,
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "documents/Notes-Reunion.txt",
                isDirectory: false,
                sizeBytes: Int64(notesContent.utf8.count),
                modifiedAtEpochMs: nowMs - 6 * hourMs,
                mimeType: "text/plain",
                hasThumbnail: false,
                textContent: notesContent,
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "documents/.passerelle-meta",
                isDirectory: false,
                sizeBytes: 64,
                modifiedAtEpochMs: nowMs - 10 * dayMs,
                mimeType: "text/plain",
                hasThumbnail: false,
                textContent: "workspace=demo\nversion=1\n",
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "documents/Rapports/Q4-2026-Summary.pdf",
                isDirectory: false,
                sizeBytes: 2_486_210,
                modifiedAtEpochMs: nowMs - 3 * hourMs,
                mimeType: "application/pdf",
                hasThumbnail: false,
                textContent: nil,
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "documents/Rapports/Budget-2026.csv",
                isDirectory: false,
                sizeBytes: Int64(csvBudget.utf8.count),
                modifiedAtEpochMs: nowMs - 18 * hourMs,
                mimeType: "text/csv",
                hasThumbnail: false,
                textContent: csvBudget,
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "documents/Rapports/Specs-API.md",
                isDirectory: false,
                sizeBytes: Int64(specsApiContent.utf8.count),
                modifiedAtEpochMs: nowMs - 2 * dayMs,
                mimeType: "text/markdown",
                hasThumbnail: false,
                textContent: specsApiContent,
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "documents/Templates/Checklist-Deploiement.md",
                isDirectory: false,
                sizeBytes: Int64(checklistContent.utf8.count),
                modifiedAtEpochMs: nowMs - 3 * dayMs,
                mimeType: "text/markdown",
                hasThumbnail: false,
                textContent: checklistContent,
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "documents/Templates/docker-compose.yml",
                isDirectory: false,
                sizeBytes: Int64(composeExample.utf8.count),
                modifiedAtEpochMs: nowMs - 5 * dayMs,
                mimeType: "text/yaml",
                hasThumbnail: false,
                textContent: composeExample,
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "media/Photos",
                isDirectory: true,
                sizeBytes: nil,
                modifiedAtEpochMs: nowMs - 1 * dayMs,
                mimeType: nil,
                hasThumbnail: false,
                textContent: nil,
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "media/Archives",
                isDirectory: true,
                sizeBytes: nil,
                modifiedAtEpochMs: nowMs - 12 * dayMs,
                mimeType: nil,
                hasThumbnail: false,
                textContent: nil,
                sceneKey: nil,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "media/Photos/alpes-panorama.png",
                isDirectory: false,
                sizeBytes: 50_112,
                modifiedAtEpochMs: nowMs - 2 * dayMs,
                mimeType: "image/png",
                hasThumbnail: true,
                textContent: nil,
                sceneKey: DemoImageGenerator.Scene.alps.rawValue,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "media/Photos/atelier-serveur.png",
                isDirectory: false,
                sizeBytes: 50_112,
                modifiedAtEpochMs: nowMs - 4 * dayMs,
                mimeType: "image/png",
                hasThumbnail: true,
                textContent: nil,
                sceneKey: DemoImageGenerator.Scene.serverRack.rawValue,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "media/Photos/architecture-board.png",
                isDirectory: false,
                sizeBytes: 50_112,
                modifiedAtEpochMs: nowMs - 7 * dayMs,
                mimeType: "image/png",
                hasThumbnail: true,
                textContent: nil,
                sceneKey: DemoImageGenerator.Scene.architectureBoard.rawValue,
                base64Bytes: nil
            ),
            DemoNodeDto(
                path: "media/Archives/passerelle-v1.4-release.tar.gz",
                isDirectory: false,
                sizeBytes: 18_432_000,
                modifiedAtEpochMs: nowMs - 12 * dayMs,
                mimeType: "application/gzip",
                hasThumbnail: false,
                textContent: nil,
                sceneKey: nil,
                base64Bytes: nil
            ),
        ]

        let shares = [
            DemoShareDto(
                id: "share-1",
                slug: "architecture-notes",
                targetName: "Architecture-Passerelle.md",
                relativePath: "documents/Architecture-Passerelle.md",
                isDirectory: false,
                kind: "file",
                allowFolderBrowse: true,
                collectionItemCount: 0,
                fileSizeBytes: Int64(archContent.utf8.count),
                mimeType: "text/markdown",
                isMarkdown: false,
                isEncrypted: false,
                encryptionMode: nil,
                encryptionIv: nil,
                encryptionSalt: nil,
                hasPassword: true,
                expiresAtEpochMs: nowMs + 14 * dayMs,
                maxDownloads: 50,
                downloadCount: 12,
                isRevoked: false,
                createdAtEpochMs: nowMs - 3 * dayMs,
                lastAccessedAtEpochMs: nowMs - 2 * hourMs,
                createdByUsername: "demo"
            ),
            DemoShareDto(
                id: "share-2",
                slug: "rapports-q4",
                targetName: "Rapports",
                relativePath: "documents/Rapports",
                isDirectory: true,
                kind: "file",
                allowFolderBrowse: true,
                collectionItemCount: 0,
                fileSizeBytes: nil,
                mimeType: nil,
                isMarkdown: false,
                isEncrypted: false,
                encryptionMode: nil,
                encryptionIv: nil,
                encryptionSalt: nil,
                hasPassword: false,
                expiresAtEpochMs: nowMs + 7 * dayMs,
                maxDownloads: nil,
                downloadCount: 5,
                isRevoked: false,
                createdAtEpochMs: nowMs - 2 * dayMs,
                lastAccessedAtEpochMs: nowMs - 45 * minuteMs,
                createdByUsername: "demo"
            ),
            DemoShareDto(
                id: "share-3",
                slug: "kit-demo",
                targetName: "Demo Kit",
                relativePath: "documents/README.md",
                isDirectory: false,
                kind: "collection",
                allowFolderBrowse: true,
                collectionItemCount: 3,
                fileSizeBytes: nil,
                mimeType: nil,
                isMarkdown: false,
                isEncrypted: false,
                encryptionMode: nil,
                encryptionIv: nil,
                encryptionSalt: nil,
                hasPassword: false,
                expiresAtEpochMs: nil,
                maxDownloads: nil,
                downloadCount: 4,
                isRevoked: false,
                createdAtEpochMs: nowMs - 1 * dayMs,
                lastAccessedAtEpochMs: nowMs - 3 * hourMs,
                createdByUsername: "demo"
            ),
            DemoShareDto(
                id: "share-4",
                slug: "secret-deploy",
                targetName: "Deployment Notes",
                relativePath: "",
                isDirectory: false,
                kind: "text",
                allowFolderBrowse: true,
                collectionItemCount: 0,
                fileSizeBytes: nil,
                mimeType: nil,
                isMarkdown: true,
                isEncrypted: true,
                encryptionMode: "fragmentKey",
                encryptionIv: nil,
                encryptionSalt: nil,
                hasPassword: false,
                expiresAtEpochMs: nowMs + 24 * hourMs,
                maxDownloads: 1,
                downloadCount: 0,
                isRevoked: false,
                createdAtEpochMs: nowMs - 5 * hourMs,
                lastAccessedAtEpochMs: nil,
                createdByUsername: "demo"
            ),
            DemoShareDto(
                id: "share-5",
                slug: "brochure-pdf",
                targetName: "brochure-passerelle.pdf",
                relativePath: "",
                isDirectory: false,
                kind: "uploadedFile",
                allowFolderBrowse: true,
                collectionItemCount: 0,
                fileSizeBytes: 1_640_960,
                mimeType: "application/pdf",
                isMarkdown: false,
                isEncrypted: false,
                encryptionMode: nil,
                encryptionIv: nil,
                encryptionSalt: nil,
                hasPassword: false,
                expiresAtEpochMs: nil,
                maxDownloads: nil,
                downloadCount: 8,
                isRevoked: false,
                createdAtEpochMs: nowMs - 4 * dayMs,
                lastAccessedAtEpochMs: nowMs - 1 * dayMs,
                createdByUsername: "demo"
            ),
            DemoShareDto(
                id: "share-6",
                slug: "ancien-export",
                targetName: "passerelle-v1.4-release.tar.gz",
                relativePath: "media/Archives/passerelle-v1.4-release.tar.gz",
                isDirectory: false,
                kind: "file",
                allowFolderBrowse: true,
                collectionItemCount: 0,
                fileSizeBytes: 18_432_000,
                mimeType: "application/gzip",
                isMarkdown: false,
                isEncrypted: false,
                encryptionMode: nil,
                encryptionIv: nil,
                encryptionSalt: nil,
                hasPassword: false,
                expiresAtEpochMs: nil,
                maxDownloads: nil,
                downloadCount: 3,
                isRevoked: true,
                createdAtEpochMs: nowMs - 11 * dayMs,
                lastAccessedAtEpochMs: nowMs - 9 * dayMs,
                createdByUsername: "demo"
            ),
        ]

        let fileRequests = [
            DemoFileRequestDto(
                id: "req-1",
                slug: "depot-justificatifs",
                title: "Client Invoices Dropbox",
                description: "Upload PDF or PNG receipts here.",
                destinationPath: "documents/Rapports",
                hasPassword: false,
                expiresAtEpochMs: nowMs + 10 * dayMs,
                maxFiles: 10,
                uploadedFilesCount: 2,
                maxFileSizeBytes: 50 * 1024 * 1024,
                maxTotalBytes: 500 * 1024 * 1024,
                uploadedTotalBytes: 19_293_798,
                allowedExtensions: ["pdf", "png", "jpg", "csv"],
                isRevoked: false,
                createdAtEpochMs: nowMs - 4 * dayMs,
                lastUploadAtEpochMs: nowMs - 6 * hourMs,
                createdByUsername: "demo"
            ),
            DemoFileRequestDto(
                id: "req-2",
                slug: "photos-evenement",
                title: "Event Photos 2026",
                description: "Send high-resolution shots.",
                destinationPath: "documents/Templates",
                hasPassword: true,
                expiresAtEpochMs: nowMs + 30 * dayMs,
                maxFiles: 25,
                uploadedFilesCount: 0,
                maxFileSizeBytes: 25 * 1024 * 1024,
                maxTotalBytes: nil,
                uploadedTotalBytes: 0,
                allowedExtensions: ["png", "jpg", "webp"],
                isRevoked: false,
                createdAtEpochMs: nowMs - 1 * dayMs,
                lastUploadAtEpochMs: nil,
                createdByUsername: "demo"
            ),
        ]

        let users = [
            DemoUserDto(
                id: "user-demo",
                username: "demo",
                role: "admin",
                isActive: true,
                rootPermissions: [
                    DemoUserRootPermissionDto(rootName: "documents", canWrite: true),
                    DemoUserRootPermissionDto(rootName: "media", canWrite: false),
                ],
                createdAtEpochMs: nowMs - 45 * dayMs,
                twoFactorEnabled: false,
                requireTwoFactor: false
            ),
            DemoUserDto(
                id: "user-alice",
                username: "alice",
                role: "user",
                isActive: true,
                rootPermissions: [
                    DemoUserRootPermissionDto(rootName: "documents", canWrite: true),
                    DemoUserRootPermissionDto(rootName: "media", canWrite: false),
                ],
                createdAtEpochMs: nowMs - 15 * dayMs,
                twoFactorEnabled: true,
                requireTwoFactor: false
            ),
        ]

        let invites = [
            DemoInviteDto(
                id: "invite-1",
                role: "user",
                rootPermissions: [DemoUserRootPermissionDto(rootName: "documents", canWrite: false)],
                expiresAtEpochMs: nowMs + 5 * dayMs,
                createdAtEpochMs: nowMs - 1 * dayMs
            ),
        ]

        let sessions = [
            DemoSessionDto(
                id: "sess-current",
                deviceName: "iPhone (Demo)",
                createdAtEpochMs: nowMs - 15 * minuteMs,
                expiresAtEpochMs: nowMs + 30 * dayMs,
                isCurrent: true
            ),
            DemoSessionDto(
                id: "sess-android",
                deviceName: "Pixel 9 Pro (Android)",
                createdAtEpochMs: nowMs - 3 * dayMs,
                expiresAtEpochMs: nowMs + 27 * dayMs,
                isCurrent: false
            ),
        ]

        let webhooks = [
            DemoWebhookDto(
                id: "wh-1",
                name: "ntfy — Infra Team",
                preset: "ntfy",
                url: "https://ntfy.sh/passerelle-demo-alerts",
                hasSecret: true,
                events: ["share.created", "request.uploaded"],
                isEnabled: true,
                lastStatus: 200,
                lastError: nil,
                lastTriggeredAtEpochMs: nowMs - 2 * hourMs,
                createdAtEpochMs: nowMs - 20 * dayMs
            ),
            DemoWebhookDto(
                id: "wh-2",
                name: "Discord — Share Activity",
                preset: "discord",
                url: "https://discord.com/api/webhooks/demo/token",
                hasSecret: false,
                events: ["share.downloaded", "auth.login_failed"],
                isEnabled: false,
                lastStatus: nil,
                lastError: nil,
                lastTriggeredAtEpochMs: nil,
                createdAtEpochMs: nowMs - 12 * dayMs
            ),
        ]

        let apiTokens = [
            DemoApiTokenDto(
                id: "tok-1",
                name: "CLI workstation",
                tokenPrefix: "psr_demo_8a2f",
                scopes: ["files:read", "shares:read", "shares:write"],
                expiresAtEpochMs: nowMs + 60 * dayMs,
                lastUsedAtEpochMs: nowMs - 5 * hourMs,
                createdAtEpochMs: nowMs - 30 * dayMs
            ),
            DemoApiTokenDto(
                id: "tok-2",
                name: "CI Release Pipeline",
                tokenPrefix: "psr_demo_4c91",
                scopes: ["files:read", "files:write", "shares:write"],
                expiresAtEpochMs: nowMs + 120 * dayMs,
                lastUsedAtEpochMs: nowMs - 2 * dayMs,
                createdAtEpochMs: nowMs - 14 * dayMs
            ),
        ]

        let auditEvents = [
            DemoAuditEventDto(
                id: "aud-6",
                createdAtEpochMs: nowMs - 25 * minuteMs,
                eventType: "auth.login",
                actorUserId: "user-demo",
                actorUsername: "demo",
                targetType: nil,
                targetId: nil,
                summary: "Interactive demo session started (iOS)",
                ipRedacted: "198.51.100.x"
            ),
            DemoAuditEventDto(
                id: "aud-5",
                createdAtEpochMs: nowMs - 45 * minuteMs,
                eventType: "share.downloaded",
                actorUserId: nil,
                actorUsername: nil,
                targetType: "share",
                targetId: "rapports-q4",
                summary: "ZIP archive streamed for /rapports-q4",
                ipRedacted: "203.0.113.x"
            ),
            DemoAuditEventDto(
                id: "aud-4",
                createdAtEpochMs: nowMs - 5 * hourMs,
                eventType: "share.created",
                actorUserId: "user-demo",
                actorUsername: "demo",
                targetType: "share",
                targetId: "secret-deploy",
                summary: "Created encrypted Markdown secret /secret-deploy",
                ipRedacted: "198.51.100.x"
            ),
            DemoAuditEventDto(
                id: "aud-3",
                createdAtEpochMs: nowMs - 6 * hourMs,
                eventType: "request.uploaded",
                actorUserId: nil,
                actorUsername: nil,
                targetType: "request",
                targetId: "depot-justificatifs",
                summary: "Received Q4-2026-Summary.pdf via file request",
                ipRedacted: "203.0.113.x"
            ),
            DemoAuditEventDto(
                id: "aud-2",
                createdAtEpochMs: nowMs - 2 * dayMs,
                eventType: "share.created",
                actorUserId: "user-alice",
                actorUsername: "alice",
                targetType: "share",
                targetId: "rapports-q4",
                summary: "Shared folder documents/Rapports",
                ipRedacted: "192.0.2.x"
            ),
            DemoAuditEventDto(
                id: "aud-1",
                createdAtEpochMs: nowMs - 15 * dayMs,
                eventType: "user.created",
                actorUserId: "user-demo",
                actorUsername: "demo",
                targetType: "user",
                targetId: "user-alice",
                summary: "Created user account alice",
                ipRedacted: "198.51.100.x"
            ),
        ]

        return DemoPersistedState(
            nextId: 100,
            isAuthenticated: true,
            roots: roots,
            nodes: nodes,
            shares: shares,
            fileRequests: fileRequests,
            users: users,
            invites: invites,
            sessions: sessions,
            webhooks: webhooks,
            apiTokens: apiTokens,
            auditEvents: auditEvents,
            totpEnabled: false,
            recoveryCodesRemaining: 0,
            globalRequireTwoFactor: false,
            storageThumbnailsBytes: 14_680_064,
            storageOrphanUploadsCount: 2,
            storageOrphanUploadsBytes: 9_437_184
        )
    }
}
