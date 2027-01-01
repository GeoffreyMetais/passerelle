# Canonical API Contract — Passerelle (`v1`)

This document is authoritative for the integration between the **Rust API** container (`backend/`, served at the root `https://s.domaine.fr` or under a configurable prefix `API_BASE_PATH`, e.g. `https://partage.exemple.fr/passerelle-api`), the **KMP Web PWA & Android** clients (`client/`), and the **native iOS Swift** client (`ios/`).

All dates use the **ISO-8601 UTC** format (`"2026-11-27T09:30:00Z"`). All JSON fields use **`camelCase`**.

---

## 1. PWA Runtime Configuration (`GET ./config.json` on Nginx)

```json
{
  "apiBaseUrl": "https://partage.exemple.fr/passerelle-api"
}
```
- On **Web (`wasmJs`)**: the app fetches `./config.json` (relative to its hosting subdirectory, e.g. `/passerelle/config.json` or `/config.json`) at startup (with a fallback to `http://localhost:8080` in local dev) to initialize the API server URL.
- On **Android**: the user enters the server URL (`https://partage.exemple.fr/passerelle-api` or `https://s.domaine.fr`) on the login screen (persisted locally).

---

## 2. Normalized JSON Error Format

Any API error (`4xx` / `5xx`) returns:
```json
{
  "code": "INVALID_CREDENTIALS",
  "message": "Identifiants administrateur invalides."
}
```
Standard codes: `INVALID_CREDENTIALS`, `UNAUTHORIZED`, `TOKEN_EXPIRED`, `FORBIDDEN`, `FORBIDDEN_PATH`, `READ_ONLY`, `NOT_FOUND`, `ALREADY_EXISTS`, `CONFLICT`, `INVALID_OPERATION`, `SLUG_ALREADY_EXISTS`, `RESERVED_SLUG`, `ROOT_ALREADY_EXISTS`, `USER_ALREADY_EXISTS`, `SETUP_ALREADY_COMPLETED`, `INVALID_INVITE`, `INVITE_EXPIRED`, `INVITE_ALREADY_USED`, `ACCOUNT_DISABLED`, `LAST_ADMIN_PROTECTED`, `PAYLOAD_TOO_LARGE`, `SHARE_EXPIRED`, `SHARE_REVOKED`, `QUOTA_EXCEEDED`, `INVALID_PASSWORD`, `INVALID_TWO_FACTOR_CODE`, `TWO_FACTOR_REQUIRED`, `TWO_FACTOR_CHALLENGE_EXPIRED`, `SECURITY_KEY_NOT_FOUND`, `VALIDATION_ERROR`, `RATE_LIMITED`, `INTERNAL_ERROR`.

> Note: `message` is the literal human-readable string returned by the server (currently in French); only `code` is part of the machine-readable contract.

---

## 3. Health, First-Run Setup & Authentication

> **Configurable prefix (`API_BASE_PATH`)**: when `API_BASE_PATH` is set (e.g. `/passerelle-api`), all the routes below (`/api/v1/*`, `/{slug}`, `/{slug}/unlock`, `/d/{slug}`, `/health`) are mounted under this prefix. `GET /health` also remains accessible at the root `/` for local Docker probes.

### `GET /health` (Public)
`200 OK` response:
```json
{
  "status": "ok",
  "version": "0.1.0"
}
```

### `GET /api/v1/auth/status` (Public)
Checks whether the instance requires initial administrator registration (0 users in database).
`200 OK` response:
```json
{
  "needsSetup": true
}
```

### `POST /api/v1/auth/setup` (Public, Rate-limited)
Registers the first administrator account when `needsSetup` is `true` and immediately logs them in. Attributes any pre-existing legacy shares (`created_by_user_id IS NULL`) to this administrator.
Request:
```json
{
  "username": "admin",
  "password": "secret-password",
  "deviceName": "PWA Web"
}
```
- `username`: 3..=32 ASCII alphanumeric characters plus `.`, `_`, or `-`.
- `password`: 8..=128 characters.
- Returns `409 Conflict` (`SETUP_ALREADY_COMPLETED`) if at least one user already exists.
`201 Created` response: same structure as `POST /api/v1/auth/login`.

### `POST /api/v1/auth/login` (Public, Rate-limited)
Request:
```json
{
  "username": "admin",
  "password": "secret-password",
  "deviceName": "PWA Web"
}
```
`200 OK` response when 2FA is not enabled and not enforced (`status: "authenticated"`):
```json
{
  "status": "authenticated",
  "accessToken": "eyJ...",
  "refreshToken": "rt_...",
  "expiresInSeconds": 900,
  "publicBaseUrl": "https://s.domaine.fr",
  "user": {
    "id": "01936d8a-7c10-7000-8000-000000000001",
    "username": "admin",
    "role": "admin"
  }
}
```
`200 OK` response when the user has 2FA enabled:
```json
{
  "status": "twoFactorRequired",
  "challengeToken": "eyJ...",
  "availableMethods": ["totp", "webauthn", "recoveryCode"]
}
```
`200 OK` response when the user has no 2FA enabled yet, but 2FA is enforced (per-user or globally):
```json
{
  "status": "twoFactorSetupRequired",
  "challengeToken": "eyJ..."
}
```
*(Returns `403 Forbidden` (`ACCOUNT_DISABLED`) if the user account has been disabled.)*

### `POST /api/v1/auth/refresh` (Public)
Request:
```json
{
  "refreshToken": "rt_..."
}
```
`200 OK` response: same authenticated structure as `/api/v1/auth/login`.

### `DELETE /api/v1/auth/logout` (Authenticated — Header `Authorization: Bearer <accessToken>`)
`204 No Content` response.

### `GET /api/v1/auth/me` (Authenticated)
`200 OK` response:
```json
{
  "id": "01936d8a-7c10-7000-8000-000000000001",
  "username": "alice",
  "role": "user",
  "rootPermissions": [
    { "rootName": "Photos", "canWrite": false },
    { "rootName": "Shared", "canWrite": true }
  ],
  "twoFactorEnabled": true,
  "totpEnabled": true,
  "securityKeyCount": 1,
  "recoveryCodesRemaining": 8,
  "requireTwoFactor": false,
  "twoFactorEnforced": false,
  "createdAt": "2026-11-27T09:30:00Z"
}
```

### `POST /api/v1/auth/password` (Authenticated)
Changes the current user's password and revokes all other active sessions of this user.
Request:
```json
{
  "currentPassword": "old-password",
  "newPassword": "new-secure-password"
}
```
`204 No Content` response. Returns `401 Unauthorized` (`INVALID_PASSWORD`) if `currentPassword` does not match.

### `GET /api/v1/auth/sessions` (Authenticated)
Lists active sessions (connected devices) for the current user.
`200 OK` response:
```json
{
  "sessions": [
    {
      "id": "01936d8a-7c10-7000-8000-000000000002",
      "deviceName": "PWA Web",
      "createdAt": "2026-11-27T09:30:00Z",
      "expiresAt": "2026-12-27T09:30:00Z",
      "isCurrent": true
    }
  ]
}
```

### `DELETE /api/v1/auth/sessions/{id}` (Authenticated)
Revokes a specific session belonging to the current user.
`204 No Content` response.

### `DELETE /api/v1/auth/sessions` (Authenticated)
Revokes all active sessions belonging to the current user except the current session.
`204 No Content` response.

---

## 3a. Two-Factor Authentication (TOTP, Recovery Codes & WebAuthn Security Keys)

### Login Verification (Public, Rate-limited, using `challengeToken` from `twoFactorRequired`)

> **Security notes**:
> - `challengeToken` JWTs carry a unique `jti` and are **single-use** on successful completion (failed verification attempts do not consume the token so the user can retry until TTL expiry).
> - WebAuthn ceremonies are used strictly as a **second factor** after password verification: the server requests `userVerification: "preferred"` and enforces the **User Present (`UP`)** flag rather than `UV`, so basic U2F/FIDO2 keys without PIN or biometrics remain usable (known trade-off: an attacker with both the user's password and physical possession of an unlocked key does not face an additional on-key PIN/biometric gate).
> - WebAuthn `Origin` headers must match `PUBLIC_BASE_URL` or `ALLOWED_ORIGINS` (arbitrary `localhost` / `127.0.0.1` origins are rejected in production unless `WEBAUTHN_ALLOW_LOCALHOST_ORIGINS=true` is explicitly set for local development).

#### `POST /api/v1/auth/2fa/verify`
Verifies a TOTP 6-digit code or single-use recovery code (`XXXXX-XXXXX`) and issues full session tokens.
Request:
```json
{
  "challengeToken": "eyJ...",
  "method": "totp",
  "code": "123456"
}
```
*(Supported `method`: `"totp"` | `"recoveryCode"`.)*
`200 OK` response: authenticated `AuthTokensResult`. Returns `401` (`INVALID_TWO_FACTOR_CODE` or `TWO_FACTOR_CHALLENGE_EXPIRED`) on failure.

#### `POST /api/v1/auth/2fa/webauthn/authenticate/start`
Generates a WebAuthn assertion challenge for the user's registered security keys.
Request: `{ "challengeToken": "eyJ..." }`
`200 OK` response:
```json
{
  "challengeId": "01936d8a-...",
  "options": {
    "challenge": "base64url...",
    "rpId": "partage.exemple.fr",
    "timeout": 60000,
    "userVerification": "preferred",
    "allowCredentials": [
      { "type": "public-key", "id": "base64url...", "transports": ["usb", "nfc"] }
    ]
  }
}
```

#### `POST /api/v1/auth/2fa/webauthn/authenticate/finish`
Verifies a WebAuthn assertion signature and issues full session tokens.
Request:
```json
{
  "challengeToken": "eyJ...",
  "challengeId": "01936d8a-...",
  "credentialId": "base64url...",
  "clientDataJson": "base64url...",
  "authenticatorData": "base64url...",
  "signature": "base64url..."
}
```
`200 OK` response: authenticated `AuthTokensResult`.

### Mandatory 2FA Onboarding (Public, Rate-limited, using `challengeToken` from `twoFactorSetupRequired`)

- **`POST /api/v1/auth/2fa/onboarding/totp/setup`**: `{ "challengeToken": "..." }` → `200 OK` `{ "secret": "...", "otpauthUri": "otpauth://...", "qrSvg": "<svg...>" }`.
- **`POST /api/v1/auth/2fa/onboarding/totp/confirm`**: `{ "challengeToken": "...", "code": "123456" }` → `200 OK` `{ "auth": { /* AuthTokensResult */ }, "recoveryCodes": ["XXXXX-XXXXX", ...] }`.
- **`POST /api/v1/auth/2fa/onboarding/webauthn/register/start`**: `{ "challengeToken": "..." }` → `200 OK` `{ "challengeId": "...", "options": { /* PublicKeyCredentialCreationOptions */ } }`.
- **`POST /api/v1/auth/2fa/onboarding/webauthn/register/finish`**: `{ "challengeToken": "...", "challengeId": "...", "name": "YubiKey 5", "credentialId": "...", "clientDataJson": "...", "attestationObject": "...", "transports": [...] }` → `200 OK` `{ "auth": { /* AuthTokensResult */ }, "recoveryCodes": ["XXXXX-XXXXX", ...] }`.

### Account 2FA Management (Authenticated)

- **`GET /api/v1/auth/2fa/status`**:
  Returns `{ "twoFactorEnabled": bool, "totpEnabled": bool, "recoveryCodesRemaining": 8, "requireTwoFactor": bool, "globalRequireTwoFactor": bool, "securityKeys": [{ "id": "...", "name": "YubiKey 5", "createdAt": "...", "lastUsedAt": null }] }`.
- **`POST /api/v1/auth/2fa/totp/setup`**:
  Initiates TOTP enrollment (generates pending secret). Returns `{ "secret": "BASE32...", "otpauthUri": "otpauth://...", "qrSvg": "<svg...>" }`.
- **`POST /api/v1/auth/2fa/totp/confirm`**:
  Request: `{ "code": "123456" }`. Activates TOTP; returns `{ "recoveryCodes": ["XXXXX-XXXXX", ...] }` (generated on first 2FA activation, empty if recovery codes already exist).
- **`POST /api/v1/auth/2fa/totp/disable`**:
  Request: `{ "currentPassword": "..." }`. Disables TOTP (`204 No Content`). Returns `403` (`TWO_FACTOR_REQUIRED`) if 2FA is enforced and no security keys remain.
- **`POST /api/v1/auth/2fa/recovery-codes/regenerate`**:
  Request: `{ "currentPassword": "..." }`. Replaces recovery codes and returns `{ "recoveryCodes": ["XXXXX-XXXXX", ...] }`.
- **`POST /api/v1/auth/2fa/webauthn/register/start`**:
  Returns `{ "challengeId": "...", "options": { /* PublicKeyCredentialCreationOptions */ } }`.
- **`POST /api/v1/auth/2fa/webauthn/register/finish`**:
  Request: `{ "challengeId": "...", "name": "YubiKey 5", "credentialId": "...", "clientDataJson": "...", "attestationObject": "...", "transports": [...] }`.
  Returns `{ "securityKey": { "id", "name", "createdAt", "lastUsedAt" }, "recoveryCodes": [...] }`.
- **`DELETE /api/v1/auth/2fa/webauthn/{id}`**:
  Removes a registered security key (`204 No Content`). Returns `403` (`TWO_FACTOR_REQUIRED`) if 2FA is enforced and removing this key would leave 0 active 2FA methods.

### Global 2FA Security Policy (Admin only)

- **`GET /api/v1/security/policy`**:
  Returns `{ "requireTwoFactorGlobal": bool }`.
- **`PATCH /api/v1/security/policy`**:
  Request: `{ "requireTwoFactorGlobal": bool }`.
  Enabling global 2FA requires the requesting administrator to already have 2FA enabled (otherwise `403 TWO_FACTOR_REQUIRED`).
  Returns `{ "requireTwoFactorGlobal": bool }`.

---

## 3b. User Invitations & User Management

### `GET /api/v1/invites/{token}` (Public)
Validates a one-time invite token and returns its pre-configured role and root folder permissions.
`200 OK` response:
```json
{
  "role": "user",
  "rootPermissions": [
    { "rootName": "Photos", "canWrite": false }
  ],
  "expiresAt": "2026-12-04T09:30:00Z"
}
```
*(Returns `400 INVALID_INVITE`, `410 INVITE_EXPIRED`, or `410 INVITE_ALREADY_USED` if invalid/expired/used.)*

### `POST /api/v1/invites/{token}/accept` (Public, Rate-limited)
Creates the invited user account, consumes the invite atomically, and logs the user in.
Request:
```json
{
  "username": "alice",
  "password": "secret-password",
  "deviceName": "Android Pixel"
}
```
`201 Created` response: same structure as `POST /api/v1/auth/login`.

### `GET /api/v1/users` (Admin only)
`200 OK` response:
```json
{
  "users": [
    {
      "id": "01936d8a-7c10-7000-8000-000000000001",
      "username": "admin",
      "role": "admin",
      "isActive": true,
      "twoFactorEnabled": true,
      "requireTwoFactor": false,
      "rootPermissions": [],
      "createdAt": "2026-11-27T09:30:00Z"
    }
  ]
}
```

### `POST /api/v1/users` (Admin only)
Creates a user account directly with an initial password.
Request:
```json
{
  "username": "bob",
  "password": "temp-password",
  "role": "user",
  "requireTwoFactor": false,
  "rootPermissions": [
    { "rootName": "Photos", "canWrite": false }
  ]
}
```
`201 Created` response: `UserDto`.

### `PATCH /api/v1/users/{id}` (Admin only)
Updates a user's role, active status, 2FA requirement, and/or root folder permissions. Disabling a user (`isActive: false`) immediately revokes all their sessions while keeping their shares active. Demoting or disabling the last active admin returns `409 Conflict` (`LAST_ADMIN_PROTECTED`).
Request:
```json
{
  "role": "user",
  "isActive": true,
  "requireTwoFactor": true,
  "rootPermissions": [
    { "rootName": "Photos", "canWrite": true }
  ]
}
```
`200 OK` response: `UserDto`.

### `POST /api/v1/users/{id}/reset-password` (Admin only)
Sets a new password for the target user and revokes all their active sessions.
Request:
```json
{
  "newPassword": "new-temp-password"
}
```
`204 No Content` response.

### `POST /api/v1/users/{id}/reset-2fa` (Admin only)
Disables TOTP, deletes all WebAuthn security keys and recovery codes for the target user, and revokes all their active sessions so they can log in (and re-enroll if 2FA is enforced).
`204 No Content` response.

### `DELETE /api/v1/users/{id}` (Admin only)
Permanently deletes the user, revokes all their sessions, and deletes all shares created by them. Deleting oneself or the last active admin returns `409 Conflict` (`LAST_ADMIN_PROTECTED` / `INVALID_OPERATION`).
`204 No Content` response.

### `GET /api/v1/users/invites` (Admin only)
Lists all pending (unused, non-expired) invitations.
`200 OK` response:
```json
{
  "invites": [
    {
      "id": "01936d8a-7c10-7000-8000-000000000005",
      "role": "user",
      "rootPermissions": [
        { "rootName": "Photos", "canWrite": false }
      ],
      "expiresAt": "2026-12-04T09:30:00Z",
      "createdAt": "2026-11-27T09:30:00Z"
    }
  ]
}
```

### `POST /api/v1/users/invites` (Admin only)
Generates a one-time invite token (returned only once in the creation response).
Request:
```json
{
  "role": "user",
  "rootPermissions": [
    { "rootName": "Photos", "canWrite": false }
  ],
  "expiresInSeconds": 604800
}
```
*(Default `expiresInSeconds` is `604800` = 7 days.)*
`201 Created` response:
```json
{
  "id": "01936d8a-7c10-7000-8000-000000000005",
  "token": "inv_...",
  "role": "user",
  "rootPermissions": [
    { "rootName": "Photos", "canWrite": false }
  ],
  "expiresAt": "2026-12-04T09:30:00Z",
  "createdAt": "2026-11-27T09:30:00Z"
}
```

### `DELETE /api/v1/users/invites/{id}` (Admin only)
Revokes an unused invitation. `204 No Content` response.

---

## 4. File Explorer (`Authorization: Bearer <accessToken>`)
*(Access is scoped to the user's allowed root folders and write permissions; administrators have access to all roots.)*

### `GET /api/v1/files`
Query params:
- `path` (optional, default `""` = `/data` root, e.g. `"Photos/Holidays"`)
- `sortBy` (optional: `"name"` | `"size"` | `"modifiedAt"`, default `"name"`)
- `sortOrder` (optional: `"asc"` | `"desc"`, default `"asc"`; directories are always grouped before files)
- `showHidden` (optional: `true` | `false`, default `false`)

`200 OK` response:
```json
{
  "currentPath": "Photos/Holidays",
  "parentPath": "Photos",
  "isWritable": true,
  "breadcrumbs": [
    { "name": "Racine", "path": "" },
    { "name": "Photos", "path": "Photos" },
    { "name": "Holidays", "path": "Photos/Holidays" }
  ],
  "entries": [
    {
      "name": "Japan",
      "path": "Photos/Holidays/Japan",
      "isDirectory": true,
      "sizeBytes": null,
      "modifiedAt": "2026-10-12T14:20:00Z",
      "mimeType": null,
      "hasThumbnail": false,
      "activeShareCount": 1,
      "isWritable": true
    },
    {
      "name": "beach.jpg",
      "path": "Photos/Holidays/beach.jpg",
      "isDirectory": false,
      "sizeBytes": 3450120,
      "modifiedAt": "2026-10-14T08:15:30Z",
      "mimeType": "image/jpeg",
      "hasThumbnail": true,
      "activeShareCount": 0,
      "isWritable": true
    }
  ]
}
```
*(Note: at the root, `currentPath = ""`, `parentPath = null` and `breadcrumbs = [{ "name": "Racine", "path": "" }]` — the root breadcrumb name `"Racine"` is a literal server-side label. `isWritable` is `true` when the root owning the directory/entry allows write operations and is not OS-mounted read-only; at the multi-root virtual root, `DirectoryListing.isWritable` is `false` while each root entry reflects its own `isWritable`.)*

### `GET /api/v1/files/search`
Query params:
- `q` (required, multi-token AND search, case-insensitive and accent/diacritic-insensitive; matches filename, or full relative path when any token contains `/`)
- `path` (optional, starting subdirectory, default `""` = all configured roots)
- `showHidden` (optional, default `false`)
- `type` (optional category filter: `folder` | `image` | `video` | `audio` | `document` | `archive`)
- `sortBy` (optional: `name` | `size` | `modifiedAt`, default `name`)
- `sortOrder` (optional: `asc` | `desc`, default `asc`)
- `limit` (optional, default `200`, clamped to `1..=500`)
- `refresh` (optional, default `false`; forces an immediate rebuild of the in-memory search index before querying)

`200 OK` response:
```json
{
  "query": "beach",
  "totalCount": 1,
  "truncated": false,
  "results": [
    {
      "name": "beach.jpg",
      "path": "Photos/Holidays/beach.jpg",
      "isDirectory": false,
      "sizeBytes": 3450120,
      "modifiedAt": "2026-10-14T08:15:30Z",
      "mimeType": "image/jpeg",
      "hasThumbnail": true,
      "activeShareCount": 0,
      "isWritable": true
    }
  ]
}
```

### `GET /api/v1/files/thumbnail?path=...`
- Returns `200 OK` with `Content-Type: image/webp` (thumbnail max 256x256) + `Cache-Control: private, max-age=86400` + `ETag`.
- Accepts `Authorization: Bearer <token>` header authentication (supported by Coil 3 via a Ktor interceptor).

### `POST /api/v1/files/download-ticket`
Issues a short-lived (60s), path-scoped HMAC download ticket so browser-initiated downloads (Web PWA / Android `ACTION_VIEW`) can stream `/api/v1/files/download` without exposing the admin Bearer JWT in query parameters.

Request:
```json
{
  "path": "Photos/Holidays/beach.jpg"
}
```
Response (`200 OK`):
```json
{
  "ticket": "1732700060.a1b2c3...",
  "expiresInSeconds": 60
}
```

### `GET /api/v1/files/download?path=...`
- Direct file download for the administrator (`Content-Disposition: attachment`, or `inline` if `?inline=true`).
- Accepts either `Authorization: Bearer <accessToken>` header or a valid `?ticket=<ticket>` issued by `POST /api/v1/files/download-ticket` for the same `path`.

### `POST /api/v1/files/rename`
Renames a file or directory within its parent directory. Automatically updates `relativePath` (and `targetName` when directly targeted) for all share links matching the item or its descendants, and invalidates the search index and thumbnail cache.

Request:
```json
{
  "path": "Photos/Holidays/beach.jpg",
  "newName": "sunset.jpg",
  "overwrite": false
}
```
- `newName`: single path segment (no `/`, `\`, `\0`, not empty, `.` or `..`).
- `overwrite` (optional, default `false`): when `false` and target already exists, returns `409 Conflict` (`ALREADY_EXISTS`). When `true`, overwrites an existing target of the same type (file over file, or dir over dir; mismatched types return `400 Bad Request` `INVALID_OPERATION`).
- Returns `403 Forbidden` (`READ_ONLY`) if the owning root is read-only.
- Cannot rename a root folder itself (`400 INVALID_OPERATION`).

Response (`200 OK`):
```json
{
  "entry": { /* FileEntry */ },
  "updatedShareCount": 1
}
```

### `POST /api/v1/files/delete-preview`
Returns the number of active share links that would be revoked by deleting the given paths (exact matches and descendants).

Request:
```json
{
  "paths": ["Photos/Holidays/beach.jpg", "Photos/OldTrip"]
}
```
Response (`200 OK`):
```json
{
  "affectedShareCount": 2
}
```

### `POST /api/v1/files/delete`
Deletes one or more files or directories (recursively for directories). Automatically revokes all share links matching any deleted path or its descendants, and invalidates the search index and thumbnail cache.

Request:
```json
{
  "paths": ["Photos/Holidays/beach.jpg", "Photos/OldTrip"]
}
```
- Returns `403 Forbidden` (`READ_ONLY`) if any target's owning root is read-only.
- Cannot delete a root folder itself (`400 INVALID_OPERATION`).

Response (`200 OK`):
```json
{
  "deletedCount": 2,
  "revokedShareCount": 2
}
```

### `POST /api/v1/files/copy`
Copies one or more files or directories (recursively) into `destinationDir` (cross-root copy is supported as long as `destinationDir` is writable; source root may be read-only).

Request:
```json
{
  "paths": ["Photos/Holidays/beach.jpg"],
  "destinationDir": "Archives/2026",
  "overwrite": false
}
```
- Returns `403 Forbidden` (`READ_ONLY`) if `destinationDir` is not writable (including virtual multi-root top level).
- Returns `409 Conflict` (`ALREADY_EXISTS`) if `overwrite` is `false` and any target already exists in `destinationDir`.
- Returns `400 Bad Request` (`INVALID_OPERATION`) if copying a directory into itself or its own descendant, or overwriting across mismatched types (file vs directory).

Response (`200 OK`):
```json
{
  "entries": [ /* FileEntry[] */ ]
}
```

### `POST /api/v1/files/move`
Moves one or more files or directories into `destinationDir` (supports cross-root / cross-filesystem moves with copy+delete fallback). Automatically updates `relativePath` (and `targetName`) for all share links matching moved items or their descendants, and invalidates the search index and thumbnail cache.

Request:
```json
{
  "paths": ["Photos/Holidays/beach.jpg"],
  "destinationDir": "Archives/2026",
  "overwrite": false
}
```
- Returns `403 Forbidden` (`READ_ONLY`) if any source root OR `destinationDir` is read-only.
- Returns `409 Conflict` (`ALREADY_EXISTS`) if `overwrite` is `false` and any target already exists in `destinationDir`.
- Returns `400 Bad Request` (`INVALID_OPERATION`) if moving a root folder itself, moving a directory into itself or its own descendant, or overwriting across mismatched types.

Response (`200 OK`):
```json
{
  "entries": [ /* FileEntry[] */ ],
  "updatedShareCount": 1
}
```

### `POST /api/v1/files/mkdir`
Creates a new subdirectory inside `parentPath` on a writable root folder.

Request:
```json
{
  "parentPath": "Photos",
  "name": "2026"
}
```
- `name`: single path segment (no `/`, `\`, `\0`, not empty, `.` or `..`).
- Returns `403 Forbidden` (`READ_ONLY`) if `parentPath` is read-only or refers to the virtual multi-root top level.
- Returns `409 Conflict` (`ALREADY_EXISTS`) if an entry with `name` already exists in `parentPath`.
- Returns `400 Bad Request` (`VALIDATION_ERROR`) if `name` is invalid, or `INVALID_OPERATION` if `parentPath` is not an existing directory.

Response (`201 Created`):
```json
{
  "entry": { /* FileEntry */ }
}
```

### `POST /api/v1/files/upload`
Streams one or more files directly into `destinationDir` via `multipart/form-data` using atomic temp-file writes (temp file renamed into place on completion, cleaned up on error or cancellation).

- Optional query parameters: `?destinationDir=Photos/2026&overwrite=false`
- Optional leading multipart form fields (parsed before `file` parts if query parameters are omitted): `destinationDir`, `overwrite` (`"true"` | `"false"`, default `false`).
- One or more `file` parts containing the uploaded binary payload and filename.
- Validates each file size `<= MAX_UPLOAD_SIZE_BYTES` (`413 Payload Too Large` `PAYLOAD_TOO_LARGE`).
- Returns `403 Forbidden` (`READ_ONLY`) if `destinationDir` is read-only or refers to the virtual multi-root top level.
- Returns `409 Conflict` (`ALREADY_EXISTS`) if a target file already exists and `overwrite` is `false`.
- Returns `400 Bad Request` (`INVALID_OPERATION`) if a target is a directory or symlink, or `VALIDATION_ERROR` if filename is invalid or no `file` part is provided.

Response (`201 Created`):
```json
{
  "entries": [ /* FileEntry[] */ ]
}
```

### `GET /api/v1/files/content?path=...`
Reads the UTF-8 text content of a file for in-app viewing or editing.

- Enforces size `<= MAX_TEXT_SIZE_BYTES` (`413 Payload Too Large` `PAYLOAD_TOO_LARGE`).
- Rejects directories and non-UTF-8 / binary files with `400 Bad Request` (`INVALID_OPERATION`).

Response (`200 OK`):
```json
{
  "path": "Notes/todo.md",
  "name": "todo.md",
  "content": "# Todo\n- Item 1\n",
  "sizeBytes": 16,
  "modifiedAt": "2026-10-14T08:15:30Z",
  "isWritable": true
}
```

### `PUT /api/v1/files/content`
Replaces the UTF-8 content of an existing file atomically via temp-file write + rename.

Request:
```json
{
  "path": "Notes/todo.md",
  "content": "# Todo\n- Updated\n",
  "expectedModifiedAt": "2026-10-14T08:15:30Z"
}
```
- `expectedModifiedAt` (optional ISO-8601 UTC): when provided, checks millisecond equality against the current file's modification timestamp; returns `409 Conflict` (`CONFLICT`) if the file was modified concurrently.
- Enforces size `<= MAX_TEXT_SIZE_BYTES` (`413 Payload Too Large` `PAYLOAD_TOO_LARGE`).
- Returns `403 Forbidden` (`READ_ONLY`) if the owning root is read-only or the user lacks write permission.
- Rejects directories and symlinks with `400 Bad Request` (`INVALID_OPERATION`).

Response (`200 OK`):
```json
{
  "entry": { /* FileEntry */ }
}
```

---

## 5. Share Link Management (`Authorization: Bearer <accessToken>`)

### `ShareDto` JSON Model
```json
{
  "id": "01936d8a-7c10-7000-8000-000000000001",
  "slug": "summer-holidays",
  "publicUrl": "https://s.domaine.fr/summer-holidays",
  "directDownloadUrl": "https://s.domaine.fr/d/summer-holidays",
  "targetName": "Holidays",
  "relativePath": "Photos/Holidays",
  "isDirectory": true,
  "kind": "file",
  "allowFolderBrowse": true,
  "collectionItemCount": 0,
  "fileSizeBytes": null,
  "mimeType": null,
  "isMarkdown": false,
  "isEncrypted": false,
  "encryptionMode": null,
  "encryptionIv": null,
  "encryptionSalt": null,
  "hasPassword": true,
  "expiresAt": "2026-12-04T09:30:00Z",
  "maxDownloads": 10,
  "downloadCount": 2,
  "isRevoked": false,
  "isActive": true,
  "createdAt": "2026-11-27T09:30:00Z",
  "lastAccessedAt": "2026-11-27T10:00:00Z",
  "createdByUsername": "admin"
}
```
*(Where `isActive` is `true` iff `!isRevoked && !expired && (maxDownloads == null || downloadCount < maxDownloads)`. `kind` can be `"file"`, `"uploadedFile"`, `"text"`, or `"collection"` (default `"file"` for existing file/folder shares). `allowFolderBrowse` controls whether recipients can browse a directory share on `/{slug}` (always `true` for collections, default `true` for directories). `collectionItemCount` is the number of selected items for `"collection"` shares (`0` otherwise). `fileSizeBytes` is `number | null` for uploaded files or files. `mimeType` is `string | null`. `isMarkdown` is boolean (`false` for non-text). `isEncrypted` is boolean (`false` for non-text or plaintext). `encryptionMode` can be `"fragmentKey"`, `"passphrase"`, or `null`. `encryptionIv` is `string | null` (base64url). `encryptionSalt` is `string | null` (base64url, set when `encryptionMode == "passphrase"`). Standard users only see and manage their own shares; administrators see and manage all shares.)*

### `POST /api/v1/shares` (File or Folder Share)
Request:
```json
{
  "relativePath": "Photos/Holidays",
  "customSlug": "summer-holidays",
  "password": null,
  "expiresInSeconds": 604800,
  "maxDownloads": 10,
  "allowFolderBrowse": true
}
```
- `customSlug`: `null` or a string `[a-zA-Z0-9_-]{3,64}` excluding reserved words (`api`, `d`, `r`, `health`, `assets`, `robots.txt`, `favicon.ico`). If `null`, generates a short random slug of 8 alphanumeric characters.
- `expiresInSeconds`: `null` (permanent) or a positive integer (`> 0`).
- `maxDownloads`: `null` (unlimited) or a positive integer (`> 0`).
- `password`: `null` or a non-empty string (Argon2id-hashed).
- `allowFolderBrowse`: optional boolean (default `true`). When `false` on a directory share, `/{slug}` displays only the ZIP download card and `/d/{slug}/item` & `/d/{slug}/thumb` return `403`.

`201 Created` response: `ShareDto`.

### `POST /api/v1/shares/collection` (Multi-File Collection Share)
Request:
```json
{
  "paths": ["Photos/a.jpg", "Docs/guide.pdf", "Trips/2026"],
  "title": "Selection",
  "customSlug": "selection-2026",
  "password": null,
  "expiresInSeconds": 604800,
  "maxDownloads": 10
}
```
- `paths`: non-empty list (max 200) of relative paths under accessible roots; root paths are rejected. Duplicates are removed.
- Every path is validated against the caller's read permissions (`access_scope.check_read`) and existence.
- Total recursive size must not exceed `MAX_ZIP_SIZE_BYTES` (`413 PAYLOAD_TOO_LARGE`).
- `201 Created` response: `ShareDto` with `kind: "collection"`, `isDirectory: true`, `allowFolderBrowse: true`, and `collectionItemCount`.

### `POST /api/v1/shares/text` (Text or Secret Share)
Request:
```json
{
  "content": "Secret note or markdown text (plaintext or base64url ciphertext)",
  "title": "Notes",
  "isMarkdown": true,
  "isEncrypted": false,
  "encryptionMode": null,
  "encryptionIv": null,
  "encryptionSalt": null,
  "customSlug": "secret-notes",
  "password": null,
  "expiresInSeconds": 86400,
  "maxDownloads": 1
}
```
- Validates size (`content.len()`) <= `MAX_TEXT_SIZE_BYTES` (default 1 MiB). Returns `413 Payload Too Large` (`PAYLOAD_TOO_LARGE`) if exceeded.
- `201 Created` response: `ShareDto`.

### `POST /api/v1/shares/upload` (Uploaded File Share)
Request: `multipart/form-data` containing:
- `file`: binary file part spooled to disk (`STATE_DIR/spool/`) with the size limit enforced **during streaming** (constant memory, any multipart field order), then streamed into `STATE_DIR/uploads/`; the spool file is always cleaned up.
- Optional form fields: `customSlug`, `password`, `expiresInSeconds`, `maxDownloads` (each capped at 64 KiB, `413` if exceeded).
- Validates size <= `MAX_UPLOAD_SIZE_BYTES` (default 1 GiB). Returns `413 Payload Too Large` (`PAYLOAD_TOO_LARGE`) if exceeded.
- `201 Created` response: `ShareDto`.

### `GET /api/v1/shares`
Optional query params:
- `path`: exact filter on `relativePath` (useful in the inspection panel of a file/folder!)
- `activeOnly`: `true` | `false` (default `false`)

`200 OK` response:
```json
{
  "shares": [ /* ShareDto[] */ ]
}
```

### `PATCH /api/v1/shares/{id}`
Request (optional fields for partial update):
```json
{
  "isRevoked": true,
  "expiresAt": "2026-12-31T23:59:59Z",
  "clearExpiration": false,
  "maxDownloads": 25,
  "clearMaxDownloads": false,
  "newPassword": null,
  "clearPassword": false,
  "allowFolderBrowse": false
}
```
`200 OK` response: `ShareDto`.

### `DELETE /api/v1/shares/{id}`
`204 No Content` response.

### `GET /api/v1/shares/{id}/qr`
`200 OK` response with `Content-Type: image/svg+xml` (vector QR code encoding `publicUrl`).

---

## 6. Admin Root Folders Management (`Authorization: Bearer <accessToken>`)

Passerelle supports configuring one or more accessible root directories via the single `DATA_DIRS` environment variable (a comma-separated list with optional `Alias=/path` and optional `:ro` / `:rw` suffix, defaulting to read-write unless OS-mounted read-only; legacy `DATA_DIR` is still accepted as fallback) as well as dynamically via this API (persisted in SQLite).

- When **1** root directory is configured, `GET /api/v1/files?path=` lists its contents directly (100% backward compatible).
- When **2 or more** root directories are configured, `GET /api/v1/files?path=` exposes a **virtual root** (`Racine`) listing each configured folder as a top-level directory identified by its alias (or folder basename).

### `RootFolderDto` JSON Model
```json
{
  "id": "01936d8a-7c10-7000-8000-000000000001",
  "name": "Videos",
  "path": "/mnt/nas/videos",
  "isStatic": false,
  "isReadOnly": false,
  "isOsReadOnly": false,
  "createdAt": "2026-11-27T09:30:00Z"
}
```
*(For static roots configured via `DATA_DIRS`, `id` is `null`, `isStatic` is `true`, and `createdAt` is `null`. Static roots cannot be deleted or patched via the API. `isReadOnly` is the effective read-only status (`true` if configured read-only OR `isOsReadOnly` is `true`). `isOsReadOnly` indicates that the underlying filesystem mount is read-only.)*

### `GET /api/v1/roots`
`200 OK` response:
```json
{
  "roots": [ /* RootFolderDto[] */ ]
}
```

### `POST /api/v1/roots`
Request:
```json
{
  "name": "Videos",
  "path": "/mnt/nas/videos",
  "isReadOnly": false
}
```
- `path` (required): directory path on the server filesystem (canonicalized and verified to exist as a readable directory).
- `name` (optional): display alias (`1..=64` characters, no `/`, `\`, `\0`, not `.` or `..`). If `null` or blank, defaults to the directory's basename.
- `isReadOnly` (optional, default `false`): if `true`, disables file mutations under this root. If the underlying OS mount is read-only, `isOsReadOnly` and `isReadOnly` are automatically `true`.
- Returns `409 Conflict` (`ROOT_ALREADY_EXISTS`) if the name (case-insensitive) or canonical path already exists.
- Returns `400 Bad Request` (`VALIDATION_ERROR`) if the path does not exist, is not a directory, or the name is invalid.
- `201 Created` response: `RootFolderDto`.

### `PATCH /api/v1/roots/{id}`
Updates a dynamically added root folder's configuration.
Request:
```json
{
  "isReadOnly": true
}
```
- `200 OK` response: updated `RootFolderDto`.
- `404 Not Found` if the ID does not match any dynamic root folder.
- `403 Forbidden` (`READ_ONLY`) if `isReadOnly: false` is requested on a folder whose underlying OS mount is read-only (`isOsReadOnly == true`).

### `DELETE /api/v1/roots/{id}`
Removes a dynamically added root folder by its UUID.
- `204 No Content` on success.
- `404 Not Found` if the ID does not match any dynamic root folder.

---

## 7. Public Recipient Routes (`https://s.domaine.fr`)

1. **`GET /{slug}`** (optional query param `?subpath=<rel>`):
   - Renders lightweight Material 3 HTML/CSS (`< 35 KB`, automatic light/dark theme via `@media (prefers-color-scheme: dark)`), OpenGraph tags (`og:title`, `og:description`, `og:type`).
   - If the link is expired, revoked, or its quota is reached: displays a clear status page (`410 Gone`).
   - If the link is password-protected and not unlocked: displays the password form (`POST /{slug}/unlock`).
   - **For `uploadedFile`**: renders the download page with inline preview when applicable (image, audio, video, PDF).
   - **For `text`**: renders the text viewer page **WITHOUT** incrementing `downloadCount` on page load (so OpenGraph bots don't burn 1-time secrets!). If `maxDownloads != null` (or burn-after-reading) or password-protected, shows a "Reveal" button or unlocks first; otherwise can fetch content via `POST /{slug}/reveal` (or `GET /d/{slug}`).
   - **For `isEncrypted == true`**: includes lightweight Web Crypto JS (`crypto.subtle`) to decrypt AES-256-GCM from `window.location.hash` (`#key=...`) or user-entered passphrase (PBKDF2-SHA256) and render plaintext/Markdown safely (XSS-safe).
   - **For single file**: displays file name, size, expiration date, optional inline preview (image / `<audio>` / `<video preload="metadata">` / PDF `<iframe>`), and **Download** button pointing to `/d/{slug}`.
   - **For folder (`allowFolderBrowse == true`) or `collection`**: displays relative breadcrumbs, visible entries (hidden files excluded), WebP thumbnails, vanilla JS lightbox gallery (`←`/`→`/`Esc`), inline media/PDF preview, per-file download links (`/d/{slug}/item`), and **Download all (.zip)** button pointing to `/d/{slug}`. Does **NOT** increment `downloadCount`.
   - **For folder (`allowFolderBrowse == false`)**: displays only the `.zip` archive download card.
2. **`POST /{slug}/unlock`** (`application/x-www-form-urlencoded` `password=...`, Rate-limited):
   - Verifies the Argon2id hash; if valid, sets a signed `HttpOnly; SameSite=Lax` cookie valid for 1 hour for this `slug` and redirects (`303 See Other`) to `/{slug}`.
3. **`POST /{slug}/reveal`** (Public, cookie/Basic auth if password-protected):
   - Atomically increments `downloadCount` and updates `lastAccessedAt` in SQLite.
   - Returns JSON:
     ```json
     {
       "content": "...",
       "isMarkdown": true,
       "isEncrypted": false,
       "encryptionMode": null,
       "encryptionIv": null,
       "encryptionSalt": null
     }
     ```
     (Returns `410 Gone` if expired, revoked, or quota reached).
4. **`GET /d/{slug}`**:
   - Allowed if there is no password, OR a valid unlock cookie, OR a valid `Authorization: Basic` (for `curl`/`wget`). Passing the password via the URL query string (`?password=...`) is **not supported**: it would leak into reverse proxy logs and browser history.
   - Increments `download_count` and updates `last_accessed_at` atomically in SQLite (`UPDATE share_links SET download_count = download_count + 1 ... WHERE id = ? AND is_revoked = 0 AND (max_downloads IS NULL OR download_count < max_downloads)`).
   - **If file or uploadedFile**: serves the file with `Range` support (`206 Partial Content`). Range requests only skip quota accounting when the share has **no** `maxDownloads` quota; with a quota set, every request counts (fail-closed) so a `Range` header (including suffix ranges `bytes=-N`) cannot bypass it.
   - **If text**: returns `text/plain; charset=utf-8` (or raw ciphertext) and increments quota.
   - **If folder or collection**: generates a continuous stream (`Content-Type: application/zip`, `Content-Disposition: attachment; filename="<name>.zip"`) of a **ZIP64** archive in `Stored` mode (constant memory) containing the folder's relative tree or collection items (deduplicating colliding names and skipping hidden NAS files).
5. **`GET /d/{slug}/item?path=<relpath>&inline=true|false`**:
   - Downloads or serves inline a single file from a browsable directory share (`allowFolderBrowse == true`) or a `collection` share, or serves a single-file share inline (`inline=true`).
   - Enforces the exact same unlock cookie / BasicAuth check and strict double-boundary `PathGuard` confinement (blocks `..`, sibling escapes, and escaping symlinks).
   - Supports `Range` / `206 Partial Content`.
   - Quota rule: increments `download_count` when `inline == false`, except for continuation `Range` requests (`bytes=N-` with `N > 0`) on shares **without** `maxDownloads`. With a quota set, range requests count too (fail-closed). Inline previews never consume the recipient's download quota.
6. **`GET /d/{slug}/thumb?path=<relpath>`**:
   - Serves a cached WebP thumbnail for an image scoped strictly to the share (single file, browsable directory subtree, or collection item/descendant).
   - Requires the same unlock cookie / BasicAuth if password-protected.
   - NEVER increments `download_count`.

---

## 8. File Requests / Dropboxes (`/api/v1/requests` & `/r/{slug}`)

Allows users with `canWrite == true` on a writable `:rw` folder to create public upload links so external recipients can deposit files directly into `destinationPath` without an account.

### `FileRequestDto` JSON Model
```json
{
  "id": "01936d8a-7c10-7000-8000-000000000099",
  "slug": "drop-photos",
  "publicUrl": "https://s.domaine.fr/r/drop-photos",
  "title": "Wedding Photos",
  "description": "Upload your photos here",
  "destinationPath": "Photos/Wedding",
  "hasPassword": false,
  "expiresAt": "2026-12-31T23:59:59Z",
  "maxFiles": 100,
  "uploadedFilesCount": 3,
  "maxFileSizeBytes": 104857600,
  "maxTotalBytes": 5368709120,
  "uploadedTotalBytes": 1245184,
  "allowedExtensions": ["jpg", "jpeg", "png", "heic"],
  "isRevoked": false,
  "isActive": true,
  "createdAt": "2026-11-27T09:30:00Z",
  "lastUploadAt": "2026-11-28T14:15:00Z",
  "createdByUsername": "admin"
}
```

### Admin Endpoints (`Authorization: Bearer <accessToken>`)
- **`POST /api/v1/requests`**: `{ "destinationPath", "title", "description"?, "customSlug"?, "password"?, "expiresInSeconds"?, "maxFiles"?, "maxFileSizeBytes"?, "maxTotalBytes"?, "allowedExtensions"? }` → `201 Created` (`FileRequestDto`). Requires `canWrite == true` on a writable `:rw` directory.
- **`GET /api/v1/requests`**: → `200 OK` `[FileRequestDto]` (standard users see only their own requests; admins see all).
- **`PATCH /api/v1/requests/{id}`**: partial update (`title`?, `description`?, `isRevoked`?, `expiresAt`?, `clearExpiration`?, `maxFiles`?, `clearMaxFiles`?, `maxFileSizeBytes`?, `clearMaxFileSizeBytes`?, `maxTotalBytes`?, `clearMaxTotalBytes`?, `allowedExtensions`?, `clearAllowedExtensions`?, `newPassword`?, `clearPassword`?) → `200 OK` (`FileRequestDto`).
- **`DELETE /api/v1/requests/{id}`**: → `204 No Content` (does not delete files already deposited in `/data`).
- **`GET /api/v1/requests/{id}/qr`**: → `200 OK` (`image/svg+xml`).

### Public Deposit Routes
- **`GET /r/{slug}`**: lightweight Material 3 HTML page (`< 20 KB`, drag & drop, XHR progress bar, limits summary, unlock form if password-protected, `410 Gone` if expired/revoked/quota reached).
- **`POST /r/{slug}/unlock`**: form `password=...` (rate-limited), sets `passerelle_req_unlock_{slug}` cookie (`HttpOnly; SameSite=Lax`) and redirects (`303`) to `/r/{slug}`.
- **`POST /r/{slug}/upload`**: `multipart/form-data` with one or more `file` parts (rate-limited, streaming, **never overwrites** existing files — auto-renames `photo (1).jpg`, sanitizes filenames, rejects hidden dotfiles, enforces `allowedExtensions`, per-file size limit, and atomic `maxFiles`/`maxTotalBytes` quotas). Returns `201 Created` `{ "uploaded": [{ "originalName", "storedName", "sizeBytes" }] }`.

---

## 9. Admin Operations — Audit Log, Webhooks & Storage Maintenance

All endpoints in this section require an active administrator (`role == "admin"`); non-admins receive `403 Forbidden`.

### 9.1 Audit Log
- **`GET /api/v1/admin/audit?eventType=&actor=&limit=&cursor=`** → `200 OK`:
  ```json
  {
    "events": [
      {
        "id": "01936d8a-7c10-7000-8000-000000000101",
        "createdAt": "2026-12-19T12:00:00Z",
        "eventType": "share.created",
        "actorUserId": "01936d8a-7c10-7000-8000-000000000001",
        "actorUsername": "admin",
        "targetType": "share",
        "targetId": "01936d8a-7c10-7000-8000-000000000042",
        "summary": "Created share 'my-slug' for Photos/beach.jpg",
        "ipRedacted": "203.0.113.0",
        "metadata": { "slug": "my-slug" }
      }
    ],
    "nextCursor": "2026-12-19T12:00:00Z|01936d8a-7c10-7000-8000-000000000101"
  }
  ```
- Event types include: `auth.login`, `auth.login_failed`, `share.created`, `share.downloaded`, `share.revealed`, `request.created`, `request.uploaded`, `user.created`, `user.deleted`, `file.deleted`, `file.uploaded`.
- `AUDIT_IP_MODE`: `anonymized` (default — IPv4 `/24`, IPv6 `/48`), `full`, or `off`.

### 9.2 Webhooks / Notifications
- Presets: `"generic"`, `"ntfy"`, `"gotify"`, `"discord"`.
- **`WebhookDto`**:
  ```json
  {
    "id": "01936d8a-7c10-7000-8000-000000000201",
    "name": "Homelab ntfy",
    "preset": "ntfy",
    "url": "https://ntfy.example.com/passerelle",
    "hasSecret": true,
    "events": ["share.downloaded", "request.uploaded"],
    "isEnabled": true,
    "lastStatus": 200,
    "lastError": null,
    "lastTriggeredAt": "2026-12-19T12:05:00Z",
    "createdAt": "2026-12-19T10:00:00Z"
  }
  ```
  (Note: the raw `secret` is never returned in API responses.)
- **`GET /api/v1/admin/webhooks`** → `200 OK` `[WebhookDto]`
- **`POST /api/v1/admin/webhooks`**: `{ "name", "preset", "url", "secret"?, "events": string[], "isEnabled"? }` → `201 Created` (`WebhookDto`). Enforces SSRF protection (blocks private/loopback/link-local/CGNAT/ULA/multicast/unspecified IPs unless `WEBHOOK_ALLOW_PRIVATE_NETWORKS=true`).
- **`PATCH /api/v1/admin/webhooks/{id}`**: `{ "name"?, "preset"?, "url"?, "secret"?, "clearSecret"?, "events"?, "isEnabled"? }` → `200 OK` (`WebhookDto`).
- **`DELETE /api/v1/admin/webhooks/{id}`** → `204 No Content`.
- **`POST /api/v1/admin/webhooks/{id}/test`** → `200 OK`: `{ "ok": true, "statusCode": 200, "error": null }`.
- For `"generic"` webhooks with a `secret`, outgoing requests include `X-Passerelle-Signature: sha256=<hmac-sha256-hex>`.

### 9.3 Storage & Maintenance
- **`GET /api/v1/admin/storage`** → `200 OK`:
  ```json
  {
    "dbBytes": 524288,
    "uploadsBytes": 10485760,
    "thumbnailsBytes": 2097152,
    "expiredOrRevokedSharesCount": 4,
    "orphanUploadsCount": 2,
    "orphanUploadsBytes": 1048576
  }
  ```
- **`POST /api/v1/admin/storage/cleanup`**:
  ```json
  {
    "purgeExpiredShares": true,
    "purgeOrphanUploads": true,
    "clearThumbnailCache": false
  }
  ```
  → `200 OK`: `{ "freedBytes": 1048576, "removedItems": 3 }`. Never deletes files in `/data` roots or uploads still referenced by active shares.

---

## 10. Personal Access Tokens (PAT) & CLI Automation

Allows authenticated users to create scoped, revocable Personal Access Tokens (`pat_...`) for scripts, CI pipelines, and the official `passerelle-cli` binary.

### Allowed Scopes
- `"files:read"` — browse, search, thumbnails, download, read text files, list roots (`GET /api/v1/roots`).
- `"files:write"` — rename, delete, delete-preview, copy, move, mkdir, upload, edit text files.
- `"shares:read"` — list shares (`GET /api/v1/shares`), download share QR SVG.
- `"shares:write"` — create/collection/text/upload/update/delete shares.
- `"requests:write"` — create/list/update/delete/QR file requests.

### Management Endpoints (Interactive Session JWT Only — PATs receive `403 Forbidden`)
- **`GET /api/v1/auth/tokens`** → `200 OK` `[ApiTokenDto]`:
  ```json
  [
    {
      "id": "01936d8a-7c10-7000-8000-000000000301",
      "name": "Laptop CLI",
      "tokenPrefix": "pat_a1b2c3d4",
      "scopes": ["files:read", "shares:write", "requests:write"],
      "expiresAt": "2027-01-19T12:00:00Z",
      "lastUsedAt": "2026-12-19T12:05:00Z",
      "createdAt": "2026-12-19T12:00:00Z"
    }
  ]
  ```
  (Raw token secret is **never** returned by `GET`.)
- **`POST /api/v1/auth/tokens`**:
  ```json
  {
    "name": "Laptop CLI",
    "scopes": ["files:read", "files:write", "shares:read", "shares:write", "requests:write"],
    "expiresInSeconds": 2592000
  }
  ```
  (`expiresInSeconds` is optional; omit or `null` for non-expiring token.)
  → `201 Created`:
  ```json
  {
    "token": { /* ApiTokenDto */ },
    "secret": "pat_..."
  }
  ```
  The raw `secret` is returned **exactly once**.
- **`DELETE /api/v1/auth/tokens/{id}`** → `204 No Content` (immediate revocation; subsequent requests with the token return `401 Unauthorized`).

### Authentication & Session-Only Matrix
- Send `Authorization: Bearer pat_...` on API calls.
- Backend resolves SHA-256 hash in SQLite `api_tokens`, verifies expiration (`401 TOKEN_EXPIRED` if expired), verifies owning user is active (`403 ACCOUNT_DISABLED` or `401`), and updates `last_used_at`.
- `GET /api/v1/auth/me` is **allowed** for any valid PAT.
- **Session-only endpoints** (return `403 Forbidden` when called with a PAT):
  - `POST /api/v1/auth/password`, `GET/DELETE /api/v1/auth/sessions*`, `GET/POST/DELETE /api/v1/auth/tokens*`
  - All `/api/v1/auth/2fa/*` and `/api/v1/security/policy` endpoints
  - All `/api/v1/users*` endpoints
  - All `/api/v1/admin/*` endpoints (audit, webhooks, storage)
  - Root mutations (`POST /api/v1/roots`, `PATCH/DELETE /api/v1/roots/{id}`)
  - `DELETE /api/v1/auth/logout`
