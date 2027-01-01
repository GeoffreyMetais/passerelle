<p align="center">
  <img src="docs/assets/passerelle-icon.png" alt="Passerelle" width="120" height="120" />
</p>

# Passerelle

**Passerelle** is a self-hosted secure file and folder sharing solution, built around per-root access control (`:ro` read-only mounts/suffixes or `:rw` writable directories), a high-performance **Rust** backend, a **Kotlin Multiplatform** client (native Android app + **Progressive Web App** `wasmJs` Material Design 3 Adaptive), and an official **Rust CLI** (`passerelle`).

> **Try it live:** **[Interactive Web Demo](https://geoffreymetais.github.io/passerelle/demo/)** — runs the real Kotlin/Wasm PWA directly in your browser with simulated local data (no backend required) and a one-click **Reset demo** button.  
> Also see the **[Project Showcase & Screenshots](https://geoffreymetais.github.io/passerelle/)**.

---

## Architecture: Single Domain in Subdirectories (or 2 Domains / Root)

Passerelle strictly separates the admin interface (PWA) from the API server and the public links, and can be hosted **either** on a **single domain in two configurable subdirectories** (e.g. `https://partage.exemple.fr/passerelle` and `https://partage.exemple.fr/passerelle-api`) or at the `/` root of two dedicated subdomains:

```text
                    ┌─────────────────────────────┐
                    │    TLS Reverse Proxy (Host) │
                    │     Caddy / Traefik / Nginx │
                    └──────────────┬──────────────┘
                           │                           │
       https://partage.exemple.fr/passerelle   https://partage.exemple.fr/passerelle-api
       (or https://app.domaine.fr/)            (or https://s.domaine.fr/)
                           │                           │
                           ▼                           ▼
             ┌─────────────────────────┐   ┌─────────────────────────┐
             │      passerelle-web     │   │      passerelle-api     │
             │   Nginx 1.27 Alpine PWA │   │    Backend Rust (Axum)  │
             │   (unprivileged :8080)  │   │                         │
             │ • Kotlin/Wasm bundle    │   │ • Admin API /api/v1/*   │
             │ • dynamic ./config.json │   │ • Public pages /{slug}  │
             │ • Service Worker & icons│   │ • Dropboxes /r/{slug}   │
             └─────────────────────────┘   │ • Range & ZIP64 stream  │
                                           └────────────┬────────────┘
                                                        │          │
                                          host storage  │          │ SQLite WAL
                                          (:ro / :rw)   │          │ + WebP thumbnails
                                                        ▼          ▼
                                                     /data      /config
```

- **`/passerelle` (`passerelle-web`, configurable via `WEB_BASE_PATH`)**: hosts the installable Kotlin/Wasm PWA with relative paths (`./manifest.webmanifest`, `./sw.js`, `./config.json`). At container startup, `40-generate-config.sh` generates `config.json` (from `API_BASE_URL`) and the Nginx configuration adapted to `WEB_BASE_PATH`.
- **`/passerelle-api` (`passerelle-api`, configurable via `API_BASE_PATH`)**: exposes the secured REST API (`POST /api/v1/auth/login`, `/api/v1/files/*`, `/api/v1/shares/*`, `/api/v1/requests/*`, `/api/v1/admin/*`), the lightweight public pages `GET /{slug}`, public file requests (dropboxes) `GET /r/{slug}` & `POST /r/{slug}/upload`, and downloads `GET /d/{slug}` (plus `/d/{slug}/item` & `/d/{slug}/thumb`) under the configured prefix. The local Docker health probe `GET /health` always remains available at the root.
- **Root mode (`/`)**: simply leave `WEB_BASE_PATH=""` and `API_BASE_PATH=""` to serve both services at the root (e.g. `https://app.domaine.fr` and `https://s.domaine.fr`).

---

## Key Features

- **Per-Root Access Control (`:ro` read-only / `:rw` File Explorer)**:
  - Each root can be locked read-only (via the `:ro` suffix in `DATA_DIRS`, a Docker `:ro` volume mount, or OS permissions), and every path is canonically validated (`PathGuard` with `canonicalize` + `starts_with`) to prevent any *path traversal*.
  - Writable (`:rw`) roots unlock multi-file upload, folder creation, rename, copy/move, delete with active-share impact preview, automatic share-path sync on rename/move and revocation on delete, plus an inline UTF-8 text/code/Markdown editor with optimistic concurrency (`expectedModifiedAt`).
- **On-the-fly ZIP64 streaming with no temporary storage**: folder shares are streamed directly over HTTP (`async_zip` in `Stored` mode) at constant memory usage, while skipping hidden NAS files and respecting the configurable `MAX_ZIP_SIZE_BYTES` limit.
- **Download resume (`Range` / `206 Partial Content`)**: individual files support byte-range requests. On shares **without** a download quota, resumes (`bytes=N-` with `N > 0`) are not double-counted; on shares **with** `maxDownloads`, every request counts (fail-closed) so a `Range` header cannot bypass the quota.
- **Full access control on links**:
  - Custom or short random slug (8 characters) with reserved-route protection (`api`, `d`, `r`, `health`, `assets`, `robots.txt`, `favicon.ico`).
  - UTC expiration date and maximum download quota decremented atomically in SQLite.
  - Optional **Argon2id**-hashed password, unlockable via HTML form (`POST /{slug}/unlock` with `HttpOnly; SameSite=Lax` cookie scoped to the subdirectory) or `Authorization: Basic` (`curl`/`wget` compatible; passwords are never accepted via the URL query string to avoid leaking into logs and browser history).
  - Instant revocation and vector **SVG QR Code** generation (`GET /api/v1/shares/{id}/qr`).
- **Public File Requests / Dropboxes (`/r/{slug}`)**:
  - Reverse share links that let external contributors **without a Passerelle account** upload files directly into a chosen writable (`:rw`) directory via a lightweight drag-and-drop web page (or QR code).
  - Configurable title, description, custom slug, optional **Argon2id** password, UTC expiration, max file count, max file size, max total volume, and allowed file extension whitelist.
  - Strict isolation: visitors can never list existing files in the destination folder and cannot overwrite existing files (uploaded filenames are sanitized and auto-deduplicated). Requests can be updated or revoked at any time from the **Shares** screen.
- **Browsable Folders, Inline Previews, Collections & Encrypted Pastes**:
  - Ultra-light Material 3 HTML/CSS public pages rendered server-side via Askama (`< 20 KB`), automatic light/dark theme, and OpenGraph tags (`og:title`, `og:description`, `og:type`).
  - Optional `allowFolderBrowse` to navigate shared subfolders with WebP thumbnails (`/d/{slug}/thumb`), inline preview (images, video, audio, PDF, text/Markdown), per-file download (`/d/{slug}/item`), or full ZIP64 archive download (`/d/{slug}`).
  - **Collection shares** (`POST /api/v1/shares/collection`) bundling multiple arbitrary files and folders under a single public link.
  - **Text & encrypted pastes** supporting Markdown, burn-after-reading (`maxDownloads = 1`), and optional client-side **AES-256-GCM** end-to-end encryption (`#key=` URL fragment is never sent to the server).
- **Audit Log, Webhooks & Storage Maintenance**:
  - **Audit log** (`GET /api/v1/admin/audit`) with configurable IP privacy (`AUDIT_IP_MODE`: `anonymized`, `full`, or `off`) and automatic retention pruning (`AUDIT_RETENTION_DAYS`).
  - **Real-time webhooks** (`/api/v1/admin/webhooks`) with presets for **Discord**, **ntfy**, **Gotify**, and **Generic JSON**, HMAC-SHA256 signing, SSRF protection (`WEBHOOK_ALLOW_PRIVATE_NETWORKS`), and test delivery.
  - **Storage dashboard & cleanup** (`/api/v1/admin/storage`, `EXPIRED_UPLOAD_GRACE_DAYS`) to inspect and reclaim disk space from WebP thumbnails, expired uploaded shares, and SQLite.
- **Personal Access Tokens & Official Rust CLI (`passerelle`)**:
  - Scoped `pat_...` tokens (`files:read`, `files:write`, `shares:read`, `shares:write`, `requests:write`) hashed with SHA-256 and managed in **Settings → API Tokens**.
  - Cross-platform CLI (`cli/`) supporting `login`, `ls`, `upload`, `share`, `paste`, `request create`, and terminal Unicode `--qr` rendering.
- **Kotlin Multiplatform Material 3 Adaptive client**:
  - **Web PWA (`wasmJs`)** installable (`manifest.webmanifest`, `192x192`, `512x512` & `maskable` icons, Service Worker with App Shell cache scoped to the subdirectory and excluding `config.json`, `/api/*` and `/d/*`).
  - **Native Android** with Dynamic Color (Android 12+), Edge-to-Edge, and the system Share Sheet (`Intent.ACTION_SEND` & `Intent.ACTION_SEND_MULTIPLE`).
  - Adaptive layout (`NavigationSuiteScaffold`, master-detail pane on large screens).

---

## Quick Deployment (Docker Compose)

Prebuilt multi-architecture Docker images (`linux/amd64`, `linux/arm64`) are published to GitHub Container Registry (GHCR):

- `ghcr.io/geoffreymetais/passerelle-api`
- `ghcr.io/geoffreymetais/passerelle-web`

Available tags:
- `latest` / `1.2.3` (`1.2`, `1`): stable releases (published from Git tags `v*.*.*`)
- `edge`: latest `main` branch builds

### Option 1 — Prebuilt GHCR Images (Recommended)

Copy the root [`docker-compose.yml`](docker-compose.yml) (or save the snippet below as `docker-compose.yml`), replace `JWT_SECRET` with a random key (`openssl rand -hex 32`), and start both containers:

```yaml
services:
  passerelle-api:
    image: ghcr.io/geoffreymetais/passerelle-api:latest
    container_name: passerelle-api
    restart: unless-stopped
    ports:
      - "8080:8080"
    environment:
      - PUID=1000
      - PGID=1000
      - TZ=Europe/Paris
      - JWT_SECRET=replace-with-openssl-rand-hex-32
      - DATA_DIRS=/data
      - PUBLIC_BASE_URL=http://localhost:8080
      - ALLOWED_ORIGINS=http://localhost:3000,http://localhost:8080
    volumes:
      - ./config:/config
      - ./data:/data:ro
    networks:
      - passerelle_net

  passerelle-web:
    image: ghcr.io/geoffreymetais/passerelle-web:latest
    container_name: passerelle-web
    restart: unless-stopped
    ports:
      - "3000:8080"
    environment:
      - TZ=Europe/Paris
      - API_BASE_URL=http://localhost:8080
    depends_on:
      passerelle-api:
        condition: service_healthy
    networks:
      - passerelle_net

networks:
  passerelle_net:
    driver: bridge
```

```bash
mkdir -p config data
docker compose up -d
```

### Option 2 — Build from Source (`deploy/docker-compose.yml`)

```bash
cp deploy/.env.example deploy/.env
```

Edit `deploy/.env` with your values. Example on a single domain (`partage.exemple.fr`):

```dotenv
PUID=1000
PGID=1000
TZ=Europe/Paris

API_PORT=8080
WEB_PORT=3000
# Host directory mounted into /data inside the container (append :ro in docker-compose.yml for read-only)
HOST_DATA_DIR=/absolute/path/to/your/files
# Single variable listing the exposed folder(s) inside the container (comma-separated, optional Alias=/path[:ro|:rw] syntax)
# Example for multiple subfolders: DATA_DIRS=Photos=/data/photos:ro,Inbox=/data/inbox:rw
DATA_DIRS=/data

APP_SCHEME=https
APP_DOMAIN=partage.exemple.fr
WEB_BASE_PATH=/passerelle
API_BASE_PATH=/passerelle-api
PUBLIC_BASE_URL=${APP_SCHEME}://${APP_DOMAIN}${API_BASE_PATH}
ALLOWED_ORIGINS=${APP_SCHEME}://${APP_DOMAIN}

ADMIN_USERNAME=admin
ADMIN_PASSWORD=a-very-strong-password
JWT_SECRET=generate-with-openssl-rand-hex-32
```

> [!TIP]
> For a root `/` deployment on two distinct domains (`https://app.domaine.fr` and `https://s.domaine.fr`), configure:
> ```dotenv
> WEB_BASE_PATH=
> API_BASE_PATH=
> PUBLIC_BASE_URL=https://s.domaine.fr
> ALLOWED_ORIGINS=https://app.domaine.fr,https://s.domaine.fr
> ```

> [!IMPORTANT]
> `JWT_SECRET` must contain at least **16 characters** (for example use `openssl rand -hex 32`), and `PUBLIC_BASE_URL` / `ALLOWED_ORIGINS` must not have a trailing slash.

> [!TIP]
> To change the administrator password once the backend is deployed, see [docs/ADMIN_PASSWORD.md](docs/ADMIN_PASSWORD.md).

Build and start the containers:

```bash
docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d --build
```

> [!TIP]
> To build the Docker images on one machine and deploy them to another server over SSH without a registry, see [docs/REMOTE_DEPLOYMENT.md](docs/REMOTE_DEPLOYMENT.md).

Check the health of both services:

```bash
docker compose ps
curl -fsS http://127.0.0.1:8080/health
curl -fsS http://127.0.0.1:3000/healthz
curl -fsS http://127.0.0.1:3000/config.json
# Or, when deployed under /passerelle-api and /passerelle subpaths:
curl -fsS http://127.0.0.1:8080/passerelle-api/health
curl -fsS http://127.0.0.1:3000/passerelle/config.json
```

### Environment Variables (`passerelle-api`)

| Variable | Default | Description |
| --- | --- | --- |
| `PUID` | `1000` | UID used to run the container process and own `/config` files (match your host user UID). |
| `PGID` | `1000` | GID used to run the container process and own `/config` files (match your host group GID). |
| `TZ` | `Etc/UTC` | Container timezone (e.g. `Europe/Paris`), used for log timestamps. |
| `JWT_SECRET` | *(required)* | HMAC-SHA256 signing key for auth tokens (minimum 16 characters, e.g. `openssl rand -hex 32`). |
| `DATA_DIRS` | `/data` | Comma-separated exposed roots inside the container with optional `Alias=/path[:ro\|:rw]` syntax. |
| `STATE_DIR` | `/config` | Directory inside the container for SQLite DB, WebP thumbnail cache, and temporary uploads. |
| `PUBLIC_BASE_URL` | `http://localhost:8080` | Public API URL used when generating share links and QR codes (no trailing slash). |
| `API_BASE_PATH` | `""` | Optional subpath prefix where the API is hosted (e.g. `/passerelle-api`). |
| `ALLOWED_ORIGINS` | `http://localhost:3000,http://localhost:8080` | Comma-separated allowed CORS origins (no path and no trailing slash). |
| `TRUSTED_PROXY_IPS` | `""` | Comma-separated reverse-proxy IPs allowed to set `X-Forwarded-For` / `X-Real-IP`. |
| `ADMIN_USERNAME` | `admin` | Username used when seeding the initial administrator account. |
| `ADMIN_PASSWORD` | `""` | Optional initial admin password (leave empty for interactive UI registration on first launch). |
| `MAX_ZIP_SIZE_BYTES` | `10737418240` | Maximum cumulative size in bytes for on-the-fly ZIP64 folder downloads (10 GiB). |
| `MAX_UPLOAD_SIZE_BYTES` | `1073741824` | Maximum single-file upload size in bytes (1 GiB). |
| `MAX_TEXT_SIZE_BYTES` | `1048576` | Maximum inline text/paste size in bytes (1 MiB). |
| `SEARCH_INDEX_MODE` | `memory` | Search index backend: `memory` (in-RAM arena) or `sqlite` (on-disk FTS5 in `STATE_DIR`). |
| `SEARCH_INDEX_REFRESH_SECS` | `300` | Background search index refresh interval in seconds (`0` disables periodic refresh). |
| `AUDIT_IP_MODE` | `anonymized` | Audit log IP storage mode: `anonymized` (IPv4 `/24`, IPv6 `/48`), `full`, or `off`. |
| `AUDIT_RETENTION_DAYS` | `90` | Number of days before old audit events are automatically pruned. |
| `WEBHOOK_ALLOW_PRIVATE_NETWORKS` | `false` | Set to `true` only to allow webhooks targeting private/LAN/loopback hosts (e.g., local ntfy/Gotify). |
| `EXPIRED_UPLOAD_GRACE_DAYS` | `7` | Days to wait before automatically removing uploaded files for expired/revoked shares. |
| `RUST_LOG` | `info` | Tracing/log verbosity filter (e.g. `info`, `debug`, `passerelle_backend=debug`). |

### Environment Variables (`passerelle-web`)

| Variable | Default | Description |
| --- | --- | --- |
| `TZ` | `Etc/UTC` | Container timezone (e.g. `Europe/Paris`). |
| `API_BASE_URL` | `http://localhost:8080` | Public API URL written to `./config.json` for the Web PWA (must match `PUBLIC_BASE_URL`). |
| `WEB_BASE_PATH` | `""` | Optional subpath prefix where the Web PWA is served (e.g. `/passerelle`). |

### Volumes (`passerelle-api`)

| Container Path | Description |
| --- | --- |
| `/config` | Persistent application state: SQLite database (`passerelle.db`), WebP thumbnail cache, and temporary uploads. |
| `/data` | Shared files directory (mount with `:ro` for read-only or `:rw` to allow uploads and file management). |

---

## Reverse-Proxy Configuration (TLS)

The snippets below route `https://partage.exemple.fr/passerelle` to `127.0.0.1:${WEB_PORT}` (`3000`) and `https://partage.exemple.fr/passerelle-api` to `127.0.0.1:${API_PORT}` (`8080`) without path rewriting (both services natively handle their respective subdirectory).

> **Client IP & rate limiting**: the API only trusts `X-Forwarded-For` / `X-Real-IP` when the direct peer is listed in `TRUSTED_PROXY_IPS` (e.g. `127.0.0.1,::1` for the snippets below). Otherwise these headers are ignored — otherwise anyone could spoof them to bypass login/unlock rate limiting. When the API is exposed directly (no proxy), leave `TRUSTED_PROXY_IPS` empty.

### Option A — Caddy (`Caddyfile`)

```caddyfile
partage.exemple.fr {
    handle /passerelle {
        redir /passerelle/ permanent
    }
    handle /passerelle/* {
        reverse_proxy 127.0.0.1:3000
    }
    handle /passerelle-api* {
        reverse_proxy 127.0.0.1:8080 {
            flush_interval -1
        }
    }
}
```

### Option B — Nginx (Host)

```nginx
server {
    listen 443 ssl http2;
    server_name partage.exemple.fr;

    # TLS certificates managed by Certbot / ACME
    location = /passerelle {
        return 301 /passerelle/;
    }

    location /passerelle/ {
        proxy_pass http://127.0.0.1:3000;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    location /passerelle-api/ {
        # Disable Nginx body size limit (Passerelle enforces MAX_UPLOAD_SIZE_BYTES)
        client_max_body_size 0;

        # Disable buffering for ZIP64 streaming and large files
        proxy_buffering off;
        proxy_request_buffering off;

        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
```

### Option C — Traefik (Docker Labels)

Add the Traefik labels on a single HTTPS router (`Host(\`partage.exemple.fr\`)`):
- On `passerelle-web` (`port 8080`): `traefik.http.routers.passerelle-web.rule=Host(\`partage.exemple.fr\`) && PathPrefix(\`/passerelle\`)`
- On `passerelle-api` (`port 8080`): `traefik.http.routers.passerelle-api.rule=Host(\`partage.exemple.fr\`) && PathPrefix(\`/passerelle-api\`)`

*(In root mode with two distinct domains, use `Host(\`app.domaine.fr\`)` on `passerelle-web` and `Host(\`s.domaine.fr\`)` on `passerelle-api`.)*

---

## Local Development

### Rust Backend (`backend/`)

Prerequisites: Rust `>= 1.85` (edition 2024).

```bash
cd backend
cargo fmt --all -- --check
cargo clippy --all-targets -- -D warnings
cargo test

# Run the server locally
mkdir -p /tmp/passerelle-data /tmp/passerelle-state
BIND_ADDR=127.0.0.1:8080 \
DATA_DIRS=/tmp/passerelle-data \
STATE_DIR=/tmp/passerelle-state \
ADMIN_USERNAME=admin \
ADMIN_PASSWORD=dev-password-123 \
JWT_SECRET=dev-jwt-secret-minimum-16-chars \
PUBLIC_BASE_URL=http://localhost:8080 \
ALLOWED_ORIGINS=http://localhost:3000,http://localhost:8080 \
cargo run
```

### KMP Android & PWA Client (`client/`)

Prerequisites: JDK 21 and Android SDK (`platforms;android-35`).

```bash
cd client
./gradlew :core:domain:jvmTest testAndroidHostTest --no-daemon
./gradlew :androidApp:assembleDebug --no-daemon
./gradlew :composeApp:wasmJsBrowserDistribution --no-daemon
```

The production PWA bundle is generated in `client/composeApp/build/dist/wasmJs/productionExecutable/`.

**Android cleartext policy**: release builds block cleartext HTTP (the Android default since `targetSdk 28`); only `debug` builds allow `http://` server URLs (see `androidApp/src/debug/res/xml/network_security_config.xml`). Point the Android app at an `https://` origin (e.g. behind the Caddy/Nginx reverse proxy above) for release usage.

### Tests for the Nginx entrypoint script (`deploy/`)

```bash
./deploy/tests/test_generate_config.sh
```

---

## Architecture & Engineering

Passerelle strictly applies the **Clean Architecture** and **TDD (Red → Green → Refactor)** defined in [AGENTS.md](AGENTS.md) as well as the canonical contract described in [docs/API_CONTRACT.md](docs/API_CONTRACT.md):

- **Backend (`backend/`)**:
  - `src/domain/`: entities, Value Objects (`Slug`, `RelativeFilePath`), typed `thiserror` errors, and abstract ports (zero I/O).
  - `src/application/`: use cases (`AuthUseCases`, `FileUseCases`, `ShareUseCases`, `FileRequestUseCases`, `AuditUseCases`, `WebhookUseCases`, `StorageUseCases`, `ApiTokenUseCases`) testable in memory.
  - `src/infrastructure/`: SQLite (`sqlx`), per-root disk guard (`PathGuard`), ZIP64 streaming (`async_zip`), WebP thumbnails, security (`argon2`, `jsonwebtoken`), `axum` router & `askama` templates.
- **KMP Client (`client/`)**:
  - `:core:domain` ← `:core:data` / `:core:platform` / `:core:designsystem` ← `:feature:auth`, `:feature:files`, `:feature:shares`, `:feature:settings` ← `:composeApp`.
  - Strict unidirectional MVI flow (`StateFlow<UiState>` + `SharedFlow<UiEvent>`).
- **Official CLI (`cli/`)**:
  - `passerelle-cli` (`passerelle`) Rust crate consuming the REST API with Personal Access Tokens.

### Official CLI (`cli/` — `passerelle`)

Build and run the Rust CLI using a Personal Access Token created in **Settings → API Tokens**. If you pass the web frontend URL to `passerelle login`, it automatically detects the API endpoint via `/config.json`.

```bash
cd cli
cargo build --release

# Save credentials in ~/.config/passerelle/config.toml (chmod 0600)
passerelle login --url https://s.domaine.fr --token pat_...

# Or override via environment variables: PASSERELLE_URL / PASSERELLE_TOKEN
passerelle ls Photos/Holidays
# Replace `Inbox` with a writable root/folder listed by `passerelle ls`
passerelle upload ./report.pdf Inbox
passerelle share Photos/Holidays/beach.jpg --ttl 24h --max-downloads 3 --qr
passerelle share ./archive.tar.gz --upload --ttl 7d
echo "top secret" | passerelle paste --burn --e2ee --qr
passerelle request create Inbox --title "Client Uploads" --max-files 10 --ext pdf,png --qr
```
