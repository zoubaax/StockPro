#!/bin/sh
# The template defines public defaults and the list of generated secrets.
set -eu
umask 077
cd "$(dirname "$0")/../.."
touch .env
chmod 600 .env
tmp=$(mktemp .env.XXXXXXXX)
trap 'rm -f "$tmp"' EXIT
# Preserve configured values, including credentials for existing volumes.
awk '!/^STOCKPRO_DB_PASSWORD=replace-me$/ && !/^[A-Z0-9_]+=$/' .env > "$tmp"
while IFS='=' read -r key default; do
    case "$key" in ''|'#'*) continue ;; esac
    if ! grep -q "^$key=" "$tmp"; then
        value=$default
        if [ -z "$value" ]; then
            value=$(openssl rand -hex 24)
        fi
        printf '%s=%s\n' "$key" "$value" >> "$tmp"
    fi
done < .env.example
mv "$tmp" .env
