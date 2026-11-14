#!/bin/sh
set -eu
valkey_secret="$(cat /run/secrets/MES_VALKEY_PASSWORD)"
case "$valkey_secret" in
  ''|*[!A-Za-z0-9_-]*) printf '%s\n' 'Invalid generated Valkey secret format' >&2; exit 1 ;;
esac
# Stdin survives the official entrypoint's privilege drop; the secret is not an argument.
exec /usr/local/bin/docker-entrypoint.sh valkey-server - <<EOF
appendonly yes
maxmemory 96mb
maxmemory-policy noeviction
requirepass $valkey_secret
EOF
