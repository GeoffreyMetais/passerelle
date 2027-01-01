#!/bin/sh
set -eu

# Support Docker `user:` directive cleanly without failing on root-only setup
if [ "$(id -u)" -ne 0 ]; then
    exec "$@"
fi

PUID="${PUID:-1000}"
PGID="${PGID:-1000}"
STATE_DIR="${STATE_DIR:-/config}"

case "$PUID" in
    ''|*[!0-9]*)
        echo "ERROR: PUID must be a non-negative integer, got '$PUID'" >&2
        exit 1
        ;;
esac

case "$PGID" in
    ''|*[!0-9]*)
        echo "ERROR: PGID must be a non-negative integer, got '$PGID'" >&2
        exit 1
        ;;
esac

CURRENT_GID="$(id -g passerelle)"
if [ "$CURRENT_GID" -ne "$PGID" ]; then
    groupmod -o -g "$PGID" passerelle
fi

CURRENT_UID="$(id -u passerelle)"
CURRENT_GID="$(id -g passerelle)"
if [ "$CURRENT_UID" -ne "$PUID" ] || [ "$CURRENT_GID" -ne "$PGID" ]; then
    usermod -o -u "$PUID" -g "$PGID" passerelle
fi

mkdir -p "$STATE_DIR"

# Fix ownership only on STATE_DIR; never touch /data (may be :ro or a large NAS volume)
chown "${PUID}:${PGID}" "$STATE_DIR"
find "$STATE_DIR" \( ! -user "$PUID" -o ! -group "$PGID" \) -exec chown "${PUID}:${PGID}" {} +

exec gosu "${PUID}:${PGID}" "$@"
