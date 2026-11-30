# Remote Deployment (Build Locally, Deploy via SSH)

This guide explains how to build the Passerelle Docker images on one machine (the **build host**) and deploy them to another machine (the **target server**) without setting up a Docker registry or copying the source code onto the server.

---

## 1. Build the Docker images (Build Host)

From the root of the repository, build both `passerelle-api` and `passerelle-web`:

```bash
# Same CPU architecture as the target server
docker build -f deploy/Dockerfile.backend -t passerelle-api:latest .
docker build -f deploy/Dockerfile.web     -t passerelle-web:latest .
```

If the build host and the target server have **different CPU architectures** (for example, building on Apple Silicon `arm64` for an `x86_64` Linux server, or vice versa), use `docker buildx`:

```bash
# Replace linux/amd64 with linux/arm64 for ARM servers (e.g. Raspberry Pi)
docker buildx build --platform linux/amd64 -f deploy/Dockerfile.backend -t passerelle-api:latest --load .
docker buildx build --platform linux/amd64 -f deploy/Dockerfile.web     -t passerelle-web:latest --load .
```

> [!NOTE]
> If you get a `permission denied` error on `/var/run/docker.sock`, prefix the commands with `sudo` or add your user to the `docker` group (`sudo usermod -aG docker "$USER" && newgrp docker`).

---

## 2. Transfer the images over SSH

Stream both images compressed directly to the target server without creating an intermediate archive on disk:

```bash
docker save passerelle-api:latest passerelle-web:latest | gzip | ssh user@server 'gunzip | docker load'
```

On the target server, verify that both images were loaded:

```bash
docker images | grep passerelle
```

You should see both `passerelle-api` and `passerelle-web` tagged `latest`.

---

## 3. Prepare the deployment directory (Target Server)

You do **not** need the repository source code on the target server. Create a deployment directory (for example `~/passerelle`) containing only two files:

1. **`.env`**: copy `deploy/.env.example` and fill in your environment values (`ADMIN_PASSWORD`, `JWT_SECRET`, `HOST_DATA_DIR`, `PUBLIC_BASE_URL`, `ALLOWED_ORIGINS`, etc.). Restrict permissions on the file:

   ```bash
   chmod 600 .env
   ```

2. **`docker-compose.yml`**: copy `deploy/docker-compose.yml` and replace each `build:` block with an `image:` entry so Docker Compose uses the prebuilt images instead of attempting to rebuild from source:

   ```yaml
   services:
     passerelle-api:
       image: passerelle-api:latest
       # Remove the build: section; keep all other settings as-is

     passerelle-web:
       image: passerelle-web:latest
       # Remove the build: section; keep all other settings as-is
   ```

---

## 4. Start and verify the stack (Target Server)

From the deployment directory (`~/passerelle`):

```bash
docker compose up -d
```

Check container status, logs, and health endpoints:

```bash
docker compose ps
docker compose logs -f
curl -fsS http://127.0.0.1:8080/health
curl -fsS http://127.0.0.1:3000/healthz
```

---

## 5. Updating an existing deployment

To deploy a new build:

1. Rebuild the images on the build host (step 1).
2. Re-transfer them over SSH (step 2):

   ```bash
   docker save passerelle-api:latest passerelle-web:latest | gzip | ssh user@server 'gunzip | docker load'
   ```

3. Recreate the containers on the target server so they pick up the updated `latest` images:

   ```bash
   docker compose up -d --force-recreate
   ```
