#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEPLOY_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
TARGET_SCRIPT="${DEPLOY_DIR}/40-generate-config.sh"

TMP_DIR="$(mktemp -d)"
cleanup() {
    rm -rf "${TMP_DIR}"
}
trap cleanup EXIT

assert_json_api_url() {
    local json_file="$1"
    local expected="$2"
    python3 - "${json_file}" "${expected}" <<'PY'
import json
import sys

path, expected = sys.argv[1], sys.argv[2]
with open(path, "r", encoding="utf-8") as f:
    data = json.load(f)

assert isinstance(data, dict), f"JSON root must be an object, got {type(data)}"
assert list(data.keys()) == ["apiBaseUrl"], f"Unexpected keys: {list(data.keys())}"
actual = data["apiBaseUrl"]
assert actual == expected, f"Expected apiBaseUrl={expected!r}, got {actual!r}"
PY
}

if [[ ! -x "${TARGET_SCRIPT}" ]]; then
    echo "FAIL: ${TARGET_SCRIPT} does not exist or is not executable" >&2
    exit 1
fi

# 1. Default API_BASE_URL when unset
OUT_DEFAULT="${TMP_DIR}/default.json"
env -u API_BASE_URL OUTPUT_PATH="${OUT_DEFAULT}" NGINX_CONF_OUT="${TMP_DIR}/default.conf" "${TARGET_SCRIPT}"
assert_json_api_url "${OUT_DEFAULT}" "http://localhost:8080"

# 2. Trailing slashes stripped
OUT_SLASH="${TMP_DIR}/slash.json"
API_BASE_URL="https://s.domaine.fr///" OUTPUT_PATH="${OUT_SLASH}" NGINX_CONF_OUT="${TMP_DIR}/slash.conf" "${TARGET_SCRIPT}"
assert_json_api_url "${OUT_SLASH}" "https://s.domaine.fr"

# 3. Special JSON characters escaped properly (quotes, backslashes, control chars, whitespace trimmed)
OUT_SPECIAL="${TMP_DIR}/special.json"
API_BASE_URL='  https://s.domaine.fr/path?a="1"&b=\test  ' OUTPUT_PATH="${OUT_SPECIAL}" NGINX_CONF_OUT="${TMP_DIR}/special.conf" "${TARGET_SCRIPT}"
assert_json_api_url "${OUT_SPECIAL}" 'https://s.domaine.fr/path?a="1"&b=\test'

# 4. Empty API_BASE_URL falls back to default
OUT_EMPTY="${TMP_DIR}/empty.json"
API_BASE_URL="" OUTPUT_PATH="${OUT_EMPTY}" NGINX_CONF_OUT="${TMP_DIR}/empty.conf" "${TARGET_SCRIPT}"
assert_json_api_url "${OUT_EMPTY}" "http://localhost:8080"

# 5. Root mode nginx config (WEB_BASE_PATH="" or "/")
NGINX_ROOT="${TMP_DIR}/nginx-root.conf"
OUT_ROOT="${TMP_DIR}/root.json"
API_BASE_URL="https://s.domaine.fr" WEB_BASE_PATH="" OUTPUT_PATH="${OUT_ROOT}" NGINX_CONF_OUT="${NGINX_ROOT}" "${TARGET_SCRIPT}"
assert_json_api_url "${OUT_ROOT}" "https://s.domaine.fr"
if [[ ! -f "${NGINX_ROOT}" ]]; then
    echo "FAIL: expected ${NGINX_ROOT} to be generated" >&2
    exit 1
fi
grep -q "location = /healthz" "${NGINX_ROOT}"
grep -q "location = /config.json" "${NGINX_ROOT}"
grep -q "location / {" "${NGINX_ROOT}"
if grep -q "/passerelle" "${NGINX_ROOT}"; then
    echo "FAIL: root nginx config must not contain /passerelle" >&2
    exit 1
fi

# 6. Subpath mode nginx config (WEB_BASE_PATH="/passerelle" or "passerelle/")
NGINX_SUB="${TMP_DIR}/nginx-sub.conf"
OUT_SUB="${TMP_DIR}/sub.json"
API_BASE_URL="https://partage.exemple.fr/passerelle-api/" WEB_BASE_PATH="/passerelle/" OUTPUT_PATH="${OUT_SUB}" NGINX_CONF_OUT="${NGINX_SUB}" "${TARGET_SCRIPT}"
assert_json_api_url "${OUT_SUB}" "https://partage.exemple.fr/passerelle-api"
if [[ ! -f "${NGINX_SUB}" ]]; then
    echo "FAIL: expected ${NGINX_SUB} to be generated" >&2
    exit 1
fi
grep -q "location = /healthz" "${NGINX_SUB}"
grep -q "location = /passerelle {" "${NGINX_SUB}"
grep -q "return 301 /passerelle/;" "${NGINX_SUB}"
grep -q "location = /passerelle/config.json" "${NGINX_SUB}"
grep -q "location = /passerelle/sw.js" "${NGINX_SUB}"
grep -q "location = /passerelle/index.html" "${NGINX_SUB}"
grep -q "location = /passerelle/manifest.webmanifest" "${NGINX_SUB}"
grep -q "location /passerelle/ {" "${NGINX_SUB}"
grep -Fq 'location ~ ^/passerelle/(.+\.wasm)$ {' "${NGINX_SUB}"
grep -q "alias /usr/share/nginx/html/;" "${NGINX_SUB}"

# 7. Generated files must remain world-readable for nginx workers even under a restrictive umask,
# and Dockerfile.web must normalize permissions on copied static assets.
OUT_UMASK="${TMP_DIR}/umask.json"
NGINX_UMASK="${TMP_DIR}/umask.conf"
(umask 077 && API_BASE_URL="https://s.domaine.fr" OUTPUT_PATH="${OUT_UMASK}" NGINX_CONF_OUT="${NGINX_UMASK}" "${TARGET_SCRIPT}")
for generated in "${OUT_UMASK}" "${NGINX_UMASK}"; do
    mode="$(stat -c '%a' "${generated}")"
    if [[ "${mode}" != "644" ]]; then
        echo "FAIL: expected mode 644 for ${generated} under umask 077, got ${mode}" >&2
        exit 1
    fi
done

if ! grep -Fq "chmod -R a+rX /usr/share/nginx/html" "${DEPLOY_DIR}/Dockerfile.web"; then
    echo "FAIL: deploy/Dockerfile.web must normalize permissions on /usr/share/nginx/html with 'chmod -R a+rX /usr/share/nginx/html'" >&2
    exit 1
fi


# 8. CSP header is generated in report-only mode by default, allows Wasm
#    compilation and the API origin, in root mode.
if ! grep -q 'add_header Content-Security-Policy-Report-Only "' "${NGINX_ROOT}"; then
    echo "FAIL: root config must carry a Content-Security-Policy-Report-Only header by default" >&2
    exit 1
fi
if ! grep -q "script-src 'self' 'wasm-unsafe-eval'" "${NGINX_ROOT}"; then
    echo "FAIL: CSP must allow Wasm compilation (script-src 'self' 'wasm-unsafe-eval')" >&2
    exit 1
fi
if ! grep -q "connect-src 'self' https://s.domaine.fr;" "${NGINX_ROOT}"; then
    echo "FAIL: CSP connect-src must include the API origin https://s.domaine.fr" >&2
    exit 1
fi
# The header must also be present inside the = /index.html location, which
# defines its own add_header directives and therefore does not inherit the
# server-level ones.
csp_count="$(grep -c 'Content-Security-Policy-Report-Only' "${NGINX_ROOT}")"
if [[ "${csp_count}" -lt 2 ]]; then
    echo "FAIL: expected CSP header at server level AND in the index.html location, got ${csp_count} occurrence(s)" >&2
    exit 1
fi

# 9. Subpath mode: connect-src uses the API origin without its path prefix.
if ! grep -q "connect-src 'self' https://partage.exemple.fr;" "${NGINX_SUB}"; then
    echo "FAIL: subpath CSP connect-src must include https://partage.exemple.fr (origin of the API URL)" >&2
    exit 1
fi
csp_count_sub="$(grep -c 'Content-Security-Policy-Report-Only' "${NGINX_SUB}")"
if [[ "${csp_count_sub}" -lt 3 ]]; then
    echo "FAIL: expected CSP header at server level AND in both index.html locations (subpath + fallback), got ${csp_count_sub}" >&2
    exit 1
fi

# 10. CSP_MODE=enforce switches to the enforcing header name.
NGINX_ENFORCE="${TMP_DIR}/nginx-enforce.conf"
OUT_ENFORCE="${TMP_DIR}/enforce.json"
CSP_MODE=enforce API_BASE_URL="https://s.domaine.fr" OUTPUT_PATH="${OUT_ENFORCE}" NGINX_CONF_OUT="${NGINX_ENFORCE}" "${TARGET_SCRIPT}"
if ! grep -q 'add_header Content-Security-Policy "' "${NGINX_ENFORCE}"; then
    echo "FAIL: CSP_MODE=enforce must emit an enforcing Content-Security-Policy header" >&2
    exit 1
fi
if grep -q 'Content-Security-Policy-Report-Only' "${NGINX_ENFORCE}"; then
    echo "FAIL: CSP_MODE=enforce must not emit the report-only header" >&2
    exit 1
fi

# 11. Invalid CSP_MODE is rejected.
NGINX_BOGUS="${TMP_DIR}/nginx-bogus.conf"
OUT_BOGUS="${TMP_DIR}/bogus.json"
if CSP_MODE=bogus API_BASE_URL="https://s.domaine.fr" OUTPUT_PATH="${OUT_BOGUS}" NGINX_CONF_OUT="${NGINX_BOGUS}" "${TARGET_SCRIPT}" 2>/dev/null; then
    echo "FAIL: invalid CSP_MODE must be rejected" >&2
    exit 1
fi

echo "PASS: all 40-generate-config.sh tests succeeded"
