package fr.passerelle.client.core.data.demo

import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@Serializable
internal data class DemoPersistedState(
    val nextId: Long = 100L,
    val isAuthenticated: Boolean = true,
    val roots: List<DemoRootDto> = emptyList(),
    val nodes: List<DemoNodeDto> = emptyList(),
    val shares: List<DemoShareDto> = emptyList(),
    val fileRequests: List<DemoFileRequestDto> = emptyList(),
    val users: List<DemoUserDto> = emptyList(),
    val invites: List<DemoInviteDto> = emptyList(),
    val sessions: List<DemoSessionDto> = emptyList(),
    val webhooks: List<DemoWebhookDto> = emptyList(),
    val apiTokens: List<DemoApiTokenDto> = emptyList(),
    val auditEvents: List<DemoAuditEventDto> = emptyList(),
    val totpEnabled: Boolean = false,
    val recoveryCodesRemaining: Int = 0,
    val globalRequireTwoFactor: Boolean = false,
    val storageThumbnailsBytes: Long = 14_680_064L,
    val storageOrphanUploadsCount: Long = 2L,
    val storageOrphanUploadsBytes: Long = 9_437_184L,
)

@Serializable
internal data class DemoRootDto(
    val id: String? = null,
    val name: String,
    val path: String,
    val isStatic: Boolean,
    val createdAtEpochMs: Long? = null,
    val isReadOnly: Boolean = false,
    val isOsReadOnly: Boolean = false,
)

@Serializable
internal data class DemoNodeDto(
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long? = null,
    val modifiedAtEpochMs: Long,
    val mimeType: String? = null,
    val hasThumbnail: Boolean = false,
    val textContent: String? = null,
    val sceneKey: String? = null,
    val base64Bytes: String? = null,
)

@Serializable
internal data class DemoShareDto(
    val id: String,
    val slug: String,
    val targetName: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val kind: String,
    val allowFolderBrowse: Boolean = true,
    val collectionItemCount: Int = 0,
    val fileSizeBytes: Long? = null,
    val mimeType: String? = null,
    val isMarkdown: Boolean = false,
    val isEncrypted: Boolean = false,
    val encryptionMode: String? = null,
    val encryptionIv: String? = null,
    val encryptionSalt: String? = null,
    val hasPassword: Boolean = false,
    val expiresAtEpochMs: Long? = null,
    val maxDownloads: Int? = null,
    val downloadCount: Int = 0,
    val isRevoked: Boolean = false,
    val createdAtEpochMs: Long,
    val lastAccessedAtEpochMs: Long? = null,
    val createdByUsername: String? = "demo",
)

@Serializable
internal data class DemoFileRequestDto(
    val id: String,
    val slug: String,
    val title: String,
    val description: String? = null,
    val destinationPath: String,
    val hasPassword: Boolean = false,
    val expiresAtEpochMs: Long? = null,
    val maxFiles: Long? = null,
    val uploadedFilesCount: Long = 0L,
    val maxFileSizeBytes: Long? = null,
    val maxTotalBytes: Long? = null,
    val uploadedTotalBytes: Long = 0L,
    val allowedExtensions: List<String> = emptyList(),
    val isRevoked: Boolean = false,
    val createdAtEpochMs: Long,
    val lastUploadAtEpochMs: Long? = null,
    val createdByUsername: String? = "demo",
)

@Serializable
internal data class DemoUserRootPermissionDto(
    val rootName: String,
    val canWrite: Boolean,
)

@Serializable
internal data class DemoUserDto(
    val id: String,
    val username: String,
    val role: String,
    val isActive: Boolean = true,
    val rootPermissions: List<DemoUserRootPermissionDto> = emptyList(),
    val createdAtEpochMs: Long,
    val twoFactorEnabled: Boolean = false,
    val requireTwoFactor: Boolean = false,
)

@Serializable
internal data class DemoInviteDto(
    val id: String,
    val role: String,
    val rootPermissions: List<DemoUserRootPermissionDto> = emptyList(),
    val expiresAtEpochMs: Long,
    val createdAtEpochMs: Long,
)

@Serializable
internal data class DemoSessionDto(
    val id: String,
    val deviceName: String,
    val createdAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val isCurrent: Boolean,
)

@Serializable
internal data class DemoWebhookDto(
    val id: String,
    val name: String,
    val preset: String,
    val url: String,
    val hasSecret: Boolean = false,
    val events: List<String> = emptyList(),
    val isEnabled: Boolean = true,
    val lastStatus: Int? = null,
    val lastError: String? = null,
    val lastTriggeredAtEpochMs: Long? = null,
    val createdAtEpochMs: Long,
)

@Serializable
internal data class DemoApiTokenDto(
    val id: String,
    val name: String,
    val tokenPrefix: String,
    val scopes: List<String>,
    val expiresAtEpochMs: Long? = null,
    val lastUsedAtEpochMs: Long? = null,
    val createdAtEpochMs: Long,
)

@Serializable
internal data class DemoAuditEventDto(
    val id: String,
    val createdAtEpochMs: Long,
    val eventType: String,
    val actorUserId: String? = null,
    val actorUsername: String? = null,
    val targetType: String? = null,
    val targetId: String? = null,
    val summary: String,
    val ipRedacted: String? = null,
)

internal object DemoSeedData {
    const val PUBLIC_BASE_URL = "https://demo.passerelle.app"

    fun createInitialState(now: Instant): DemoPersistedState {
        val nowMs = now.toEpochMilliseconds()
        val readmeContent = """
            # Welcome to the Passerelle Interactive Demo

            This browser demo runs the real **Kotlin Multiplatform + Compose Multiplatform (Wasm)** client backed by an in-browser mocked API and `localStorage`.

            ## What you can try right now

            - **Browse roots**: `documents` is writable (`:rw`), while `media` is mounted read-only (`:ro`).
            - **Upload files**: Drop files onto the explorer or click **Upload** to see simulated progress.
            - **Edit Markdown & text**: Open any `.md` or `.txt` file to preview or edit it live.
            - **Preview images**: Open `media/Photos/` to inspect generated thumbnails and full previews.
            - **Create share links**: Share a file, folder, multi-item collection, or encrypted Markdown secret, and display its QR code.
            - **Explore Settings**: Manage root folders, file requests, API tokens, webhooks, audit logs, and storage cleanup.

            ```mermaid
            flowchart LR
              Client["KMP PWA (Wasm)"] --> Demo["In-Browser Mock Store"]
              Demo --> Local["localStorage Snapshot"]
            ```

            Use the **Reset Demo** button in the top banner at any time to restore the initial sample dataset.
        """.trimIndent()

        val archContent = """
            # Passerelle Architecture Notes

            Passerelle splits responsibilities across three clean layers:

            1. **Rust Backend (`axum` + `sqlx`)** — Read-only path guards, on-the-fly ZIP64 streaming, Argon2id auth, TOTP & WebAuthn 2FA.
            2. **KMP Client (Android + Web PWA)** — Shared `:core:domain`, `:core:data`, and Material 3 adaptive feature modules.
            3. **Official CLI (`passerelle-cli`)** — Scriptable uploads and shares using scoped Personal Access Tokens.

            | Root | Mode | Typical Use |
            | --- | --- | --- |
            | `documents` | `:rw` | Team collaboration, uploads & file requests |
            | `media` | `:ro` | Immutable photo galleries & release archives |
        """.trimIndent()

        val notesContent = """
            Meeting Notes — Q4 Infrastructure Review
            ========================================

            - Enable read-only mount on /data/media
            - Share Q4-2026-Summary.pdf with finance (7-day expiry, password required)
            - Create dropbox request for client invoices in documents/Rapports
            - Rotate CI release API token every 90 days
        """.trimIndent()

        val specsApiContent = """
            # API Highlights

            - `GET /api/v1/files?path=...` — Browse directories with sorting and hidden-file toggle.
            - `POST /api/v1/shares` — Create links with custom slugs, expiry, download quotas, and passwords.
            - `POST /api/v1/file-requests` — Create account-free upload dropboxes.
            - `GET /d/{slug}` — Stream files with `Range` support or folders as ZIP64 on the fly.
        """.trimIndent()

        val checklistContent = """
            # Deployment Checklist

            - [x] Mount static folders with `:ro` where writes are not needed
            - [x] Configure HTTPS reverse proxy & `PUBLIC_BASE_URL`
            - [x] Enable 2FA (TOTP or security key) for admin accounts
            - [ ] Schedule weekly cleanup of expired shares
        """.trimIndent()

        val composeExample = """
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
        """.trimIndent()

        val csvBudget = """
            Category,Q1,Q2,Q3,Q4
            Hosting,420,420,450,450
            Backups,180,190,195,210
            Domains,60,0,0,60
            Total,660,610,645,720
        """.trimIndent()

        val roots = listOf(
            DemoRootDto(
                id = "root-documents",
                name = "documents",
                path = "/data/documents",
                isStatic = true,
                createdAtEpochMs = (now - 45.days).toEpochMilliseconds(),
                isReadOnly = false,
                isOsReadOnly = false,
            ),
            DemoRootDto(
                id = "root-media",
                name = "media",
                path = "/data/media",
                isStatic = true,
                createdAtEpochMs = (now - 45.days).toEpochMilliseconds(),
                isReadOnly = true,
                isOsReadOnly = true,
            ),
        )

        val nodes = listOf(
            // documents root contents
            DemoNodeDto(
                path = "documents/Rapports",
                isDirectory = true,
                modifiedAtEpochMs = (now - 2.hours).toEpochMilliseconds(),
            ),
            DemoNodeDto(
                path = "documents/Templates",
                isDirectory = true,
                modifiedAtEpochMs = (now - 1.days).toEpochMilliseconds(),
            ),
            DemoNodeDto(
                path = "documents/README.md",
                isDirectory = false,
                sizeBytes = readmeContent.encodeToByteArray().size.toLong(),
                modifiedAtEpochMs = (now - 25.minutes).toEpochMilliseconds(),
                mimeType = "text/markdown",
                textContent = readmeContent,
            ),
            DemoNodeDto(
                path = "documents/Architecture-Passerelle.md",
                isDirectory = false,
                sizeBytes = archContent.encodeToByteArray().size.toLong(),
                modifiedAtEpochMs = (now - 4.hours).toEpochMilliseconds(),
                mimeType = "text/markdown",
                textContent = archContent,
            ),
            DemoNodeDto(
                path = "documents/Notes-Reunion.txt",
                isDirectory = false,
                sizeBytes = notesContent.encodeToByteArray().size.toLong(),
                modifiedAtEpochMs = (now - 6.hours).toEpochMilliseconds(),
                mimeType = "text/plain",
                textContent = notesContent,
            ),
            DemoNodeDto(
                path = "documents/.passerelle-meta",
                isDirectory = false,
                sizeBytes = 64L,
                modifiedAtEpochMs = (now - 10.days).toEpochMilliseconds(),
                mimeType = "text/plain",
                textContent = "workspace=demo\nversion=1\n",
            ),
            // documents/Rapports
            DemoNodeDto(
                path = "documents/Rapports/Q4-2026-Summary.pdf",
                isDirectory = false,
                sizeBytes = 2_486_210L,
                modifiedAtEpochMs = (now - 3.hours).toEpochMilliseconds(),
                mimeType = "application/pdf",
            ),
            DemoNodeDto(
                path = "documents/Rapports/Budget-2026.csv",
                isDirectory = false,
                sizeBytes = csvBudget.encodeToByteArray().size.toLong(),
                modifiedAtEpochMs = (now - 18.hours).toEpochMilliseconds(),
                mimeType = "text/csv",
                textContent = csvBudget,
            ),
            DemoNodeDto(
                path = "documents/Rapports/Specs-API.md",
                isDirectory = false,
                sizeBytes = specsApiContent.encodeToByteArray().size.toLong(),
                modifiedAtEpochMs = (now - 2.days).toEpochMilliseconds(),
                mimeType = "text/markdown",
                textContent = specsApiContent,
            ),
            // documents/Templates
            DemoNodeDto(
                path = "documents/Templates/Checklist-Deploiement.md",
                isDirectory = false,
                sizeBytes = checklistContent.encodeToByteArray().size.toLong(),
                modifiedAtEpochMs = (now - 3.days).toEpochMilliseconds(),
                mimeType = "text/markdown",
                textContent = checklistContent,
            ),
            DemoNodeDto(
                path = "documents/Templates/docker-compose.yml",
                isDirectory = false,
                sizeBytes = composeExample.encodeToByteArray().size.toLong(),
                modifiedAtEpochMs = (now - 5.days).toEpochMilliseconds(),
                mimeType = "text/yaml",
                textContent = composeExample,
            ),
            // media (:ro) root contents
            DemoNodeDto(
                path = "media/Photos",
                isDirectory = true,
                modifiedAtEpochMs = (now - 1.days).toEpochMilliseconds(),
            ),
            DemoNodeDto(
                path = "media/Archives",
                isDirectory = true,
                modifiedAtEpochMs = (now - 12.days).toEpochMilliseconds(),
            ),
            DemoNodeDto(
                path = "media/Photos/alpes-panorama.png",
                isDirectory = false,
                sizeBytes = 50_112L,
                modifiedAtEpochMs = (now - 2.days).toEpochMilliseconds(),
                mimeType = "image/png",
                hasThumbnail = true,
                sceneKey = DemoImageGenerator.Scene.ALPS.name,
            ),
            DemoNodeDto(
                path = "media/Photos/atelier-serveur.png",
                isDirectory = false,
                sizeBytes = 50_112L,
                modifiedAtEpochMs = (now - 4.days).toEpochMilliseconds(),
                mimeType = "image/png",
                hasThumbnail = true,
                sceneKey = DemoImageGenerator.Scene.SERVER_RACK.name,
            ),
            DemoNodeDto(
                path = "media/Photos/architecture-board.png",
                isDirectory = false,
                sizeBytes = 50_112L,
                modifiedAtEpochMs = (now - 7.days).toEpochMilliseconds(),
                mimeType = "image/png",
                hasThumbnail = true,
                sceneKey = DemoImageGenerator.Scene.ARCHITECTURE_BOARD.name,
            ),
            DemoNodeDto(
                path = "media/Archives/passerelle-v1.4-release.tar.gz",
                isDirectory = false,
                sizeBytes = 18_432_000L,
                modifiedAtEpochMs = (now - 12.days).toEpochMilliseconds(),
                mimeType = "application/gzip",
            ),
        )

        val shares = listOf(
            DemoShareDto(
                id = "share-1",
                slug = "architecture-notes",
                targetName = "Architecture-Passerelle.md",
                relativePath = "documents/Architecture-Passerelle.md",
                isDirectory = false,
                kind = "file",
                fileSizeBytes = archContent.encodeToByteArray().size.toLong(),
                mimeType = "text/markdown",
                hasPassword = true,
                expiresAtEpochMs = (now + 14.days).toEpochMilliseconds(),
                maxDownloads = 50,
                downloadCount = 12,
                createdAtEpochMs = (now - 3.days).toEpochMilliseconds(),
                lastAccessedAtEpochMs = (now - 2.hours).toEpochMilliseconds(),
            ),
            DemoShareDto(
                id = "share-2",
                slug = "rapports-q4",
                targetName = "Rapports",
                relativePath = "documents/Rapports",
                isDirectory = true,
                kind = "file",
                allowFolderBrowse = true,
                expiresAtEpochMs = (now + 7.days).toEpochMilliseconds(),
                downloadCount = 5,
                createdAtEpochMs = (now - 2.days).toEpochMilliseconds(),
                lastAccessedAtEpochMs = (now - 45.minutes).toEpochMilliseconds(),
            ),
            DemoShareDto(
                id = "share-3",
                slug = "kit-demo",
                targetName = "Kit de démonstration",
                relativePath = "documents/README.md",
                isDirectory = false,
                kind = "collection",
                collectionItemCount = 3,
                downloadCount = 4,
                createdAtEpochMs = (now - 1.days).toEpochMilliseconds(),
                lastAccessedAtEpochMs = (now - 3.hours).toEpochMilliseconds(),
            ),
            DemoShareDto(
                id = "share-4",
                slug = "secret-deploy",
                targetName = "Notes de déploiement",
                relativePath = "",
                isDirectory = false,
                kind = "text",
                isMarkdown = true,
                isEncrypted = true,
                encryptionMode = "fragmentKey",
                maxDownloads = 1,
                downloadCount = 0,
                expiresAtEpochMs = (now + 24.hours).toEpochMilliseconds(),
                createdAtEpochMs = (now - 5.hours).toEpochMilliseconds(),
            ),
            DemoShareDto(
                id = "share-5",
                slug = "brochure-pdf",
                targetName = "brochure-passerelle.pdf",
                relativePath = "",
                isDirectory = false,
                kind = "uploadedFile",
                fileSizeBytes = 1_640_960L,
                mimeType = "application/pdf",
                downloadCount = 8,
                createdAtEpochMs = (now - 4.days).toEpochMilliseconds(),
                lastAccessedAtEpochMs = (now - 1.days).toEpochMilliseconds(),
            ),
            DemoShareDto(
                id = "share-6",
                slug = "ancien-export",
                targetName = "passerelle-v1.4-release.tar.gz",
                relativePath = "media/Archives/passerelle-v1.4-release.tar.gz",
                isDirectory = false,
                kind = "file",
                fileSizeBytes = 18_432_000L,
                mimeType = "application/gzip",
                downloadCount = 3,
                isRevoked = true,
                createdAtEpochMs = (now - 11.days).toEpochMilliseconds(),
                lastAccessedAtEpochMs = (now - 9.days).toEpochMilliseconds(),
            ),
        )

        val fileRequests = listOf(
            DemoFileRequestDto(
                id = "req-1",
                slug = "depot-justificatifs",
                title = "Dépôt justificatifs clients",
                description = "Déposez vos factures et pièces jointes au format PDF ou PNG.",
                destinationPath = "documents/Rapports",
                hasPassword = false,
                expiresAtEpochMs = (now + 10.days).toEpochMilliseconds(),
                maxFiles = 10L,
                uploadedFilesCount = 2L,
                maxFileSizeBytes = 50L * 1024L * 1024L,
                maxTotalBytes = 500L * 1024L * 1024L,
                uploadedTotalBytes = 19_293_798L,
                allowedExtensions = listOf("pdf", "png", "jpg", "csv"),
                createdAtEpochMs = (now - 4.days).toEpochMilliseconds(),
                lastUploadAtEpochMs = (now - 6.hours).toEpochMilliseconds(),
            ),
            DemoFileRequestDto(
                id = "req-2",
                slug = "photos-evenement",
                title = "Photos événement 2026",
                description = "Envoyez vos clichés haute résolution.",
                destinationPath = "documents/Templates",
                hasPassword = true,
                expiresAtEpochMs = (now + 30.days).toEpochMilliseconds(),
                maxFiles = 25L,
                uploadedFilesCount = 0L,
                maxFileSizeBytes = 25L * 1024L * 1024L,
                allowedExtensions = listOf("png", "jpg", "webp"),
                createdAtEpochMs = (now - 1.days).toEpochMilliseconds(),
            ),
        )

        val users = listOf(
            DemoUserDto(
                id = "user-demo",
                username = "demo",
                role = "admin",
                isActive = true,
                rootPermissions = listOf(
                    DemoUserRootPermissionDto("documents", true),
                    DemoUserRootPermissionDto("media", false),
                ),
                createdAtEpochMs = (now - 45.days).toEpochMilliseconds(),
            ),
            DemoUserDto(
                id = "user-alice",
                username = "alice",
                role = "user",
                isActive = true,
                rootPermissions = listOf(
                    DemoUserRootPermissionDto("documents", true),
                    DemoUserRootPermissionDto("media", false),
                ),
                createdAtEpochMs = (now - 15.days).toEpochMilliseconds(),
                twoFactorEnabled = true,
            ),
        )

        val invites = listOf(
            DemoInviteDto(
                id = "invite-1",
                role = "user",
                rootPermissions = listOf(DemoUserRootPermissionDto("documents", false)),
                expiresAtEpochMs = (now + 5.days).toEpochMilliseconds(),
                createdAtEpochMs = (now - 1.days).toEpochMilliseconds(),
            ),
        )

        val sessions = listOf(
            DemoSessionDto(
                id = "sess-current",
                deviceName = "PWA Web (Demo)",
                createdAtEpochMs = (now - 15.minutes).toEpochMilliseconds(),
                expiresAtEpochMs = (now + 30.days).toEpochMilliseconds(),
                isCurrent = true,
            ),
            DemoSessionDto(
                id = "sess-android",
                deviceName = "Pixel 9 Pro (Android)",
                createdAtEpochMs = (now - 3.days).toEpochMilliseconds(),
                expiresAtEpochMs = (now + 27.days).toEpochMilliseconds(),
                isCurrent = false,
            ),
        )

        val webhooks = listOf(
            DemoWebhookDto(
                id = "wh-1",
                name = "ntfy — Équipe Infra",
                preset = "ntfy",
                url = "https://ntfy.sh/passerelle-demo-alerts",
                hasSecret = true,
                events = listOf("share.created", "request.uploaded"),
                isEnabled = true,
                lastStatus = 200,
                lastTriggeredAtEpochMs = (now - 2.hours).toEpochMilliseconds(),
                createdAtEpochMs = (now - 20.days).toEpochMilliseconds(),
            ),
            DemoWebhookDto(
                id = "wh-2",
                name = "Discord — Activité partages",
                preset = "discord",
                url = "https://discord.com/api/webhooks/demo/token",
                hasSecret = false,
                events = listOf("share.downloaded", "auth.login_failed"),
                isEnabled = false,
                createdAtEpochMs = (now - 12.days).toEpochMilliseconds(),
            ),
        )

        val apiTokens = listOf(
            DemoApiTokenDto(
                id = "tok-1",
                name = "CLI workstation",
                tokenPrefix = "psr_demo_8a2f",
                scopes = listOf("files:read", "shares:read", "shares:write"),
                expiresAtEpochMs = (now + 60.days).toEpochMilliseconds(),
                lastUsedAtEpochMs = (now - 5.hours).toEpochMilliseconds(),
                createdAtEpochMs = (now - 30.days).toEpochMilliseconds(),
            ),
            DemoApiTokenDto(
                id = "tok-2",
                name = "CI Release Pipeline",
                tokenPrefix = "psr_demo_4c91",
                scopes = listOf("files:read", "files:write", "shares:write"),
                expiresAtEpochMs = (now + 120.days).toEpochMilliseconds(),
                lastUsedAtEpochMs = (now - 2.days).toEpochMilliseconds(),
                createdAtEpochMs = (now - 14.days).toEpochMilliseconds(),
            ),
        )

        val auditEvents = listOf(
            DemoAuditEventDto(
                id = "aud-6",
                createdAtEpochMs = (now - 25.minutes).toEpochMilliseconds(),
                eventType = "auth.login",
                actorUserId = "user-demo",
                actorUsername = "demo",
                summary = "Interactive demo session started (PWA Web)",
                ipRedacted = "198.51.100.x",
            ),
            DemoAuditEventDto(
                id = "aud-5",
                createdAtEpochMs = (now - 45.minutes).toEpochMilliseconds(),
                eventType = "share.downloaded",
                targetType = "share",
                targetId = "rapports-q4",
                summary = "ZIP archive streamed for /rapports-q4",
                ipRedacted = "203.0.113.x",
            ),
            DemoAuditEventDto(
                id = "aud-4",
                createdAtEpochMs = (now - 5.hours).toEpochMilliseconds(),
                eventType = "share.created",
                actorUserId = "user-demo",
                actorUsername = "demo",
                targetType = "share",
                targetId = "secret-deploy",
                summary = "Created encrypted Markdown secret /secret-deploy",
                ipRedacted = "198.51.100.x",
            ),
            DemoAuditEventDto(
                id = "aud-3",
                createdAtEpochMs = (now - 6.hours).toEpochMilliseconds(),
                eventType = "request.uploaded",
                targetType = "request",
                targetId = "depot-justificatifs",
                summary = "Received Q4-2026-Summary.pdf via file request",
                ipRedacted = "203.0.113.x",
            ),
            DemoAuditEventDto(
                id = "aud-2",
                createdAtEpochMs = (now - 2.days).toEpochMilliseconds(),
                eventType = "share.created",
                actorUserId = "user-alice",
                actorUsername = "alice",
                targetType = "share",
                targetId = "rapports-q4",
                summary = "Shared folder documents/Rapports",
                ipRedacted = "192.0.2.x",
            ),
            DemoAuditEventDto(
                id = "aud-1",
                createdAtEpochMs = (now - 15.days).toEpochMilliseconds(),
                eventType = "user.created",
                actorUserId = "user-demo",
                actorUsername = "demo",
                targetType = "user",
                targetId = "user-alice",
                summary = "Created user account alice",
                ipRedacted = "198.51.100.x",
            ),
        )

        return DemoPersistedState(
            nextId = 100L,
            isAuthenticated = true,
            roots = roots,
            nodes = nodes,
            shares = shares,
            fileRequests = fileRequests,
            users = users,
            invites = invites,
            sessions = sessions,
            webhooks = webhooks,
            apiTokens = apiTokens,
            auditEvents = auditEvents,
            totpEnabled = false,
            recoveryCodesRemaining = 0,
            globalRequireTwoFactor = false,
            storageThumbnailsBytes = 14_680_064L,
            storageOrphanUploadsCount = 2L,
            storageOrphanUploadsBytes = 9_437_184L,
        )
    }
}
