#!/usr/bin/env bash
# One-time: write deploy/.env with the server settings and a strong random password.
#
#   ./deploy/configure.sh <vm-public-ip> <cloudflare-pages-project-name>
#   e.g. ./deploy/configure.sh 152.67.10.20 stock-tracker
#
# deploy/.env holds your password: it is git-ignored and only copied to your VM.
set -euo pipefail
cd "$(dirname "$0")"

ip="${1:?usage: configure.sh <vm-public-ip> <pages-project-name>}"
project="${2:?usage: configure.sh <vm-public-ip> <pages-project-name>}"
[[ "$ip" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "Not an IPv4 address: $ip" >&2; exit 1; }

if [[ -f .env ]]; then
  echo "deploy/.env already exists; delete it first to start over." >&2
  exit 1
fi

password="$(openssl rand -base64 18 | tr -d '/+=' | cut -c1-20)"
site_host="${ip//./-}.sslip.io"

umask 077
cat > .env <<EOF
# Server settings for the Oracle VM. Keep this file private.
SITE_HOST=${site_host}
APP_PASSWORD=${password}
ALLOWED_ORIGINS=https://${project}.pages.dev,https://*.${project}.pages.dev
MARKETDATA_PROVIDER=yahoo
EOF

echo "Wrote deploy/.env"
echo "  Backend URL : https://${site_host}"
echo "  Frontend URL: https://${project}.pages.dev"
echo "  Password    : ${password}"
echo "Save the password somewhere safe (a password manager). You type it once per browser."
