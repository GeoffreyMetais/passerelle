#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEPLOY_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
REPO_ROOT="$(cd "${DEPLOY_DIR}/.." && pwd)"

ENTRYPOINT="${DEPLOY_DIR}/entrypoint.sh"
DOCKERFILE_BACKEND="${DEPLOY_DIR}/Dockerfile.backend"
DOCKERIGNORE="${REPO_ROOT}/.dockerignore"

fail() {
    echo "FAIL: $*" >&2
    exit 1
}

# 1. Entrypoint existence, permissions, and POSIX syntax
[[ -x "${ENTRYPOINT}" ]] || fail "${ENTRYPOINT} does not exist or is not executable"
sh -n "${ENTRYPOINT}" || fail "${ENTRYPOINT} failed POSIX sh syntax check"

# 2. Non-root execution passthrough (must work when started via Docker user: directive)
if [[ "$(id -u)" -ne 0 ]]; then
    "${ENTRYPOINT}" true || fail "entrypoint failed when executing 'true' as non-root"

    out="$("${ENTRYPOINT}" echo "hello passerelle")"
    [[ "${out}" == "hello passerelle" ]] || fail "expected 'hello passerelle', got '${out}'"

    # Should still succeed even if STATE_DIR points to a non-existent path when non-root
    STATE_DIR="/nonexistent/passerelle-test-dir" "${ENTRYPOINT}" true \
        || fail "non-root entrypoint should bypass root setup and exec directly"
fi

# 3. Structural checks on deploy/entrypoint.sh
head -n 1 "${ENTRYPOINT}" | grep -qx '#!/bin/sh' \
    || fail "${ENTRYPOINT} must start with #!/bin/sh"
grep -qE '^set -eu\b' "${ENTRYPOINT}" \
    || fail "${ENTRYPOINT} must enable 'set -eu'"

grep -q 'PUID="${PUID:-1000}"' "${ENTRYPOINT}" \
    || fail "${ENTRYPOINT} must default PUID to 1000"
grep -q 'PGID="${PGID:-1000}"' "${ENTRYPOINT}" \
    || fail "${ENTRYPOINT} must default PGID to 1000"
grep -q 'STATE_DIR="${STATE_DIR:-/config}"' "${ENTRYPOINT}" \
    || fail "${ENTRYPOINT} must default STATE_DIR to /config"

grep -q 'groupmod -o -g' "${ENTRYPOINT}" \
    || fail "${ENTRYPOINT} must update passerelle group GID via groupmod -o -g"
grep -q 'usermod -o -u' "${ENTRYPOINT}" \
    || fail "${ENTRYPOINT} must update passerelle user UID/GID via usermod -o -u"
grep -qE 'exec gosu "\$\{?PUID\}?:\$\{?PGID\}?" "\$@"' "${ENTRYPOINT}" \
    || fail "${ENTRYPOINT} must drop privileges via exec gosu \"\${PUID}:\${PGID}\" \"\$@\""

# Must validate numeric PUID/PGID
grep -q '\*\[!0-9\]\*' "${ENTRYPOINT}" \
    || fail "${ENTRYPOINT} must validate that PUID/PGID are non-negative integers"

# Must manage STATE_DIR ownership and NEVER touch /data
grep -q 'mkdir -p "\$STATE_DIR"' "${ENTRYPOINT}" \
    || fail "${ENTRYPOINT} must ensure STATE_DIR exists"
grep -q 'chown .*\$STATE_DIR' "${ENTRYPOINT}" \
    || fail "${ENTRYPOINT} must fix ownership on STATE_DIR"
grep -q 'find "\$STATE_DIR"' "${ENTRYPOINT}" \
    || fail "${ENTRYPOINT} must update mismatched ownership inside STATE_DIR"

if grep -E '(^|[[:space:]])(chown|chmod|find)[[:space:]].*/data\b' "${ENTRYPOINT}"; then
    fail "${ENTRYPOINT} must NEVER run chown, chmod, or find on /data"
fi

# 4. Structural checks on deploy/Dockerfile.backend
for pkg in ca-certificates curl gosu tzdata; do
    grep -qE "\b${pkg}\b" "${DOCKERFILE_BACKEND}" \
        || fail "${DOCKERFILE_BACKEND} must install ${pkg}"
done

grep -q -- '--no-install-recommends' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} must install apt packages with --no-install-recommends"
grep -q '/var/lib/apt/lists/\*' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} must clean /var/lib/apt/lists/*"

grep -q -- '--home-dir /config' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} must configure passerelle user home as /config"
grep -q '/config' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} must create /config"
grep -q 'COPY deploy/entrypoint.sh /usr/local/bin/entrypoint.sh' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} must copy deploy/entrypoint.sh to /usr/local/bin/entrypoint.sh"
grep -q 'chmod 0755 /usr/local/bin/entrypoint.sh' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} must chmod 0755 /usr/local/bin/entrypoint.sh"

# OCI labels
grep -q 'org.opencontainers.image.source="https://github.com/GeoffreyMetais/passerelle"' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} missing org.opencontainers.image.source OCI label"
grep -q 'org.opencontainers.image.url="https://github.com/GeoffreyMetais/passerelle"' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} missing org.opencontainers.image.url OCI label"
grep -q 'org.opencontainers.image.title="passerelle-api"' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} missing org.opencontainers.image.title OCI label"
grep -q 'org.opencontainers.image.description=' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} missing org.opencontainers.image.description OCI label"
grep -q 'org.opencontainers.image.licenses="GPL-3.0-or-later"' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} missing org.opencontainers.image.licenses OCI label"

# Must NOT hardcode USER passerelle so entrypoint can apply PUID/PGID as root before gosu
if grep -qE '^[[:space:]]*USER[[:space:]]+' "${DOCKERFILE_BACKEND}"; then
    fail "${DOCKERFILE_BACKEND} must not hardcode USER; entrypoint.sh drops privileges via gosu"
fi

# ENV, VOLUME, EXPOSE, HEALTHCHECK, ENTRYPOINT, CMD
for env_kv in \
    'BIND_ADDR=0.0.0.0:8080' \
    'DATA_DIRS=/data' \
    'STATE_DIR=/config' \
    'PUID=1000' \
    'PGID=1000' \
    'TZ=Etc/UTC' \
    'RUST_LOG=info' \
    'MALLOC_ARENA_MAX=2'; do
    grep -qF "${env_kv}" "${DOCKERFILE_BACKEND}" \
        || fail "${DOCKERFILE_BACKEND} missing ENV ${env_kv}"
done

grep -qF 'VOLUME ["/config", "/data"]' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} missing VOLUME [\"/config\", \"/data\"]"
grep -qE '^EXPOSE 8080$' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} missing EXPOSE 8080"
grep -qE '^HEALTHCHECK ' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} missing HEALTHCHECK"
grep -qF 'ENTRYPOINT ["/usr/local/bin/entrypoint.sh"]' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} missing ENTRYPOINT [\"/usr/local/bin/entrypoint.sh\"]"
grep -qF 'CMD ["/usr/local/bin/passerelle-backend"]' "${DOCKERFILE_BACKEND}" \
    || fail "${DOCKERFILE_BACKEND} missing CMD [\"/usr/local/bin/passerelle-backend\"]"

# 5. Structural checks on .dockerignore
[[ -f "${DOCKERIGNORE}" ]] || fail "${DOCKERIGNORE} does not exist"

for pattern in '.git' '**/target' 'client/.gradle' 'client/build' 'client/**/build' 'cli' 'site' 'docs' 'deploy/.env' 'deploy/sample-data' '*.md'; do
    grep -qxF "${pattern}" "${DOCKERIGNORE}" \
        || fail "${DOCKERIGNORE} missing exclusion pattern: ${pattern}"
done

for required in 'backend' 'deploy/entrypoint.sh' 'deploy/nginx.conf' 'deploy/40-generate-config.sh' 'client'; do
    if grep -qxF "${required}" "${DOCKERIGNORE}"; then
        fail "${DOCKERIGNORE} must not exclude ${required}"
    fi
done

echo "PASS: all entrypoint, Dockerfile.backend, and .dockerignore tests succeeded"
